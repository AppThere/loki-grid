package com.appthere.loki.grid

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.appthere.loki.kit.CopyTarget
import com.appthere.loki.kit.PublishResult
import com.appthere.loki.kit.RecentDocument
import com.appthere.loki.kit.Staging
import com.appthere.loki.kit.fileKeptAsItWas
import com.appthere.loki.kit.fileMayBeDamaged
import com.appthere.loki.kit.pickedFileNotReady
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

actual fun rgbaToImageBitmap(width: Int, height: Int, rgba: ByteArray): ImageBitmap {
    val px = IntArray(width * height) { i ->
        val o = i * 4
        val r = rgba[o].toInt() and 0xFF
        val g = rgba[o + 1].toInt() and 0xFF
        val b = rgba[o + 2].toInt() and 0xFF
        val a = rgba[o + 3].toInt() and 0xFF
        (a shl 24) or (r shl 16) or (g shl 8) or b
    }
    return Bitmap.createBitmap(px, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** The engine for the whole process: the open document lives in it, so the activity never owns it. */
private val engine: NativeEngine? by lazy { NativeEngine.open() }

/** File names from a picker are the user's; keep only what is safe as a single path segment. */
private fun safeName(name: String?, fallback: String) =
    name.orEmpty().substringAfterLast('/').replace(Regex("[^\\w. -]"), "_").trim().ifEmpty { fallback }

/** The application's context, which lasts as long as the process: saving a file doesn't wait on a window. */
private var app: Context? = null

/** The copies of the person's files, in files Android doesn't clear away as it may the cache. */
private val staging: Staging? by lazy {
    // The folders here are the ones the backup rules (res/xml) leave out.
    app?.let { Staging(File(it.filesDir, "documents"), listOf(File(it.cacheDir, "open"), File(it.cacheDir, "save")), File(it.filesDir, "save-backups")) }
        ?.also { copies -> thread(name = "loki-tidy", isDaemon = true) { copies.tidy(System.currentTimeMillis()) } }
}

/** The documents picked in this run: writable now, even from a provider that gives no access that lasts. */
private val picked: MutableSet<String> = ConcurrentHashMap.newKeySet()

private const val XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

/** The media type of a file to create, from its extension; a workbook when it has none this app writes. */
private fun mimeFor(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "pdf" -> "application/pdf"
    "csv" -> "text/csv"
    "tsv" -> "text/tab-separated-values"
    "json" -> "application/json"
    "html", "htm" -> "text/html"
    else -> XLSX
}

private fun ContentResolver.displayName(uri: Uri): String? =
    query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }

/** The person's document behind [uri], as the kit's safe copy reads and writes it. */
private class UriTarget(private val resolver: ContentResolver, private val uri: Uri) : CopyTarget {
    override fun read() = resolver.openInputStream(uri)

    // "wt": a plain "w" leaves a longer earlier version's tail behind with some providers.
    override fun overwrite() = resolver.openOutputStream(uri, "wt")
}

/** Can the app still write the file at [uri]: picked in this run, or with a permission that lasts? */
private fun canWrite(uri: String): Boolean =
    uri in picked || app?.contentResolver?.persistedUriPermissions.orEmpty().any { it.uri.toString() == uri && it.isWritePermission }

/**
 * Android's files. The engine reads and writes paths, and the Storage Access Framework hands out content URIs. So Open
 * copies the chosen workbook into app storage and gives that path; Save As gives a path in app storage, and [publish]
 * copies what the engine wrote there to the chosen place. The rules are the kit's (Staging, saveToUsersFile).
 */
private class AndroidFiles(private val host: ComponentActivity) : UsersFiles {
    override fun pick(save: Boolean, suggestedName: String, failed: (String) -> Unit): String? {
        val result = CompletableFuture<Uri?>()
        host.runOnUiThread {
            val registry = host.activityResultRegistry
            val key = "loki-pick-${System.nanoTime()}"
            if (save) {
                // The picker names and types the new file from what is being written (a workbook, a CSV, a PDF).
                val name = safeName(suggestedName, "Book.xlsx")
                registry.register(key, ActivityResultContracts.CreateDocument(mimeFor(name))) { uri: Uri? -> result.complete(uri) }.launch(name)
            } else {
                registry.register(key, ActivityResultContracts.OpenDocument()) { uri: Uri? -> result.complete(uri) }.launch(arrayOf("*/*"))
            }
        }
        val uri = runCatching { result.get() }.getOrNull() ?: return null
        keepAccess(uri)
        picked += uri.toString()
        return stage(uri, save, suggestedName) ?: run {
            failed(pickedFileNotReady(save))
            null
        }
    }

    /** Asks Android to keep the grant on [uri] across restarts (read and write; read only when the provider won't give write). */
    private fun keepAccess(uri: Uri) {
        val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
        runCatching { host.contentResolver.takePersistableUriPermission(uri, read or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            .onFailure { runCatching { host.contentResolver.takePersistableUriPermission(uri, read) } }
    }

    /** Puts what [uri] names where the engine can reach it: for Open the app's copy, for Save a path that [publish] later copies to [uri]. */
    private fun stage(uri: Uri, save: Boolean, suggestedName: String): String? {
        val copies = staging ?: return null
        val resolver = host.contentResolver
        var name = safeName(runCatching { resolver.displayName(uri) }.getOrNull(), "Book.xlsx")
        // A provider may drop the extension; the engine picks the format from it.
        if (save && '.' !in name) name += "." + suggestedName.substringAfterLast('.', "xlsx").ifEmpty { "xlsx" }
        val file = if (save) copies.forSave(uri.toString(), name) else copies.open(uri.toString(), name) { resolver.openInputStream(uri) }
        return file?.path
    }

    override fun prepare(path: String): (() -> Unit)? = staging?.prepare(path)

    override fun isUnsent(path: String): Boolean = staging?.isUnsent(path) == true

    override fun destination(path: String): String = staging?.sourceOf(path) ?: path

    override fun source(path: String): String? = staging?.sourceOf(path)

    /** A document from a provider is there while the app may still read it (or has an unsent version of it here). */
    override fun available(r: RecentDocument): Boolean {
        val uri = r.uri ?: return File(r.path).isFile
        if (uri in picked || staging?.hasUnsent(uri) == true) return true
        return host.contentResolver.persistedUriPermissions.any { it.uri.toString() == uri && it.isReadPermission }
    }

    /** A new copy of the document (an older copy never stands in for it), or a file of the app's own. */
    override fun reopen(r: RecentDocument): String? {
        val uri = r.uri ?: return r.path.takeIf { File(it).isFile }
        return stage(Uri.parse(uri), save = false, suggestedName = "")
    }

    /** Copies a file the engine wrote in app storage over to the file the person picked, and checks that it got there. */
    override fun publish(path: String, document: Boolean): String? {
        val copies = staging ?: return fileKeptAsItWas()
        val resolver = app?.contentResolver ?: return fileKeptAsItWas()
        return when (copies.publish(path, document) { UriTarget(resolver, Uri.parse(it)) }) {
            PublishResult.Done -> null
            PublishResult.LinkLost -> fileLinkLost()
            // Trying again can't help a file the app may no longer use: the person has to choose it again.
            PublishResult.EarlierVersionKept -> if (copies.sourceOf(path)?.let(::canWrite) == false) fileAccessLost() else fileKeptAsItWas()
            PublishResult.FileMayBeDamaged -> fileMayBeDamaged()
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = applicationContext
        appFilesDir = filesDir
        val files = AndroidFiles(this)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT))
        val native = engine
        setContent {
            if (native != null) {
                var own by remember { mutableIntStateOf(0) }
                App(native.borrowed(), files = files, surface = { revision, modifier -> EngineSurface(native, revision + own, modifier, scale = 1f, onChanged = { own++ }) })
            } else {
                val commands = assets.open("engine-commands.json").bufferedReader().use { it.readText() }
                App(FixtureTransport(commands), files = files)
            }
        }
    }
}
