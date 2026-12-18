package com.appthere.loki.grid

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.appthere.loki.kit.EngineClient
import com.appthere.loki.kit.EngineException
import com.appthere.loki.kit.NativeSession
import com.appthere.loki.kit.nativeSession
import com.appthere.loki.kit.oneCallAtATime
import com.appthere.loki.kit.rgbaToImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * The engine through the FFI crate's library, taking one call at a time (the app's commands and the surface's renders
 * reach it from different threads); null, with why on the console, when the library can't be loaded.
 */
fun openEngine(): NativeSession? = runCatching { nativeSession("loki_ffi").oneCallAtATime() }
    .onFailure { println("$APP_NAME: the engine library did not load (${it.message}); build it with scripts/build-desktop.sh") }
    .getOrNull()

/** Most pages drawn at once; the rest are listed by number until paging is built. */
private const val PAGE_CAP = 30

/** What `loki.surface` says the engine draws: `kind` (`slides`, `artboards`, `documents`, `cells`), page count, current page. */
data class SurfaceInfo(val kind: String, val pages: Int, val current: Int)

fun parseSurface(e: JsonElement?): SurfaceInfo {
    val o = e as? JsonObject ?: return SurfaceInfo("", 0, 0)
    return SurfaceInfo(
        (o["kind"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
        (o["pages"] as? JsonPrimitive)?.intOrNull?.coerceAtLeast(0) ?: 0,
        (o["current"] as? JsonPrimitive)?.intOrNull ?: 0,
    )
}

/**
 * The document surface on the real engine: every page the engine renders (slides, artboards, open
 * documents) in a scrolling column fitted to the width, or for `cells` a grid drawn from `sheet.read`.
 * Re-reads after every command ([revision]). Pointer editing on the page is not built yet: the
 * playbook's phase 5, and the coverage test's pointer gaps.
 */
@Composable
fun EngineSurface(native: NativeSession, revision: Int, modifier: Modifier, scale: Float = 1.5f, onChanged: () -> Unit = {}) {
    val client = remember(native) { EngineClient(native) }
    var info by remember { mutableStateOf(SurfaceInfo("", 0, 0)) }
    var pages by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(revision) {
        withContext(Dispatchers.Default) {
            val i = parseSurface(runCatching { client.call("loki.surface") }.getOrNull())
            val imgs = if (i.kind == "cells") emptyList() else (0 until minOf(i.pages, PAGE_CAP)).mapNotNull { p ->
                native.renderPage(p, scale)?.let { rgbaToImageBitmap(it.width, it.height, it.rgba) }
            }
            info = i
            pages = imgs
            error = if (i.kind != "cells" && i.pages > 0 && imgs.isEmpty()) "the engine rendered nothing" else null
        }
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        when {
            info.kind == "cells" -> SheetGrid(client, revision, onChanged, Modifier.fillMaxSize())
            pages.isEmpty() -> Text(
                error ?: if (info.pages == 0) "No document open: File › New." else "",
                Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                val pageWidth = (maxWidth - 32.dp).coerceAtMost(1100.dp)
                LazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    itemsIndexed(pages) { i, img ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = if (i == 0) 16.dp else 0.dp)) {
                            Image(
                                img, contentDescription = "Page ${i + 1}", contentScale = ContentScale.Fit,
                                modifier = Modifier.width(pageWidth).aspectRatio(img.width.toFloat() / img.height.coerceAtLeast(1))
                                    .border(if (i == info.current && pages.size > 1) 2.dp else 1.dp, if (i == info.current && pages.size > 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                            )
                            if (pages.size > 1) Text("${i + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (info.pages > pages.size) item { Text("…and ${info.pages - pages.size} more", Modifier.padding(16.dp)) }
                }
            }
        }
    }
}

/** `sheet.read`'s rows of values (`{"range": "A1:D3", "values": [[…]]}`), as text, never throwing. */
fun parseSheetValues(e: JsonElement?): List<List<String>> =
    ((e as? JsonObject)?.get("values") as? JsonArray).orEmpty().map { row ->
        (row as? JsonArray).orEmpty().map { v -> (v as? JsonPrimitive)?.contentOrNull ?: "" }
    }
