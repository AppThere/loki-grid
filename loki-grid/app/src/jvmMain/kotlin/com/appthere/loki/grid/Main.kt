package com.appthere.loki.grid

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.appthere.loki.kit.LocalWindowFrame
import com.appthere.loki.kit.IS_MAC
import com.appthere.loki.kit.LokiMenuBar
import com.appthere.loki.kit.MENU_MINIMIZE
import com.appthere.loki.kit.MENU_ZOOM
import com.appthere.loki.kit.MenuBridge
import com.appthere.loki.kit.nameMacApplication
import com.appthere.loki.kit.ribbonMenus
import com.appthere.loki.kit.toggleMaximized
import com.appthere.loki.kit.OwnFrame
import com.appthere.loki.kit.useOwnFrame
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.appthere.loki.kit.RecentDocument
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

/** The desktop's files: a native file dialog gives a real path, so the engine writes the person's file itself. */
object DesktopFiles : UsersFiles {
    override fun pick(save: Boolean, suggestedName: String, failed: (String) -> Unit): String? {
        val dialog = FileDialog(null as Frame?, if (save) "Save As" else "Open", if (save) FileDialog.SAVE else FileDialog.LOAD)
        if (save) dialog.file = suggestedName
        dialog.isVisible = true
        return dialog.file?.let { File(dialog.directory, it).path }
    }

    override fun available(r: RecentDocument): Boolean = File(r.path).isFile

    override fun reopen(r: RecentDocument): String? = r.path.takeIf { File(it).isFile }
}

// The engine through the FFI crate (ffi/, built by scripts/build-desktop.sh). Without the native
// library the UI still opens, on the recorded command list (FixtureTransport): nothing executes.
fun main() = application {
    nameMacApplication(APP_NAME)
    val native = remember { NativeEngine.open() }
    // Where the JVM cannot give the app a custom title bar (Linux, no JBR support) the window is undecorated and the kit's
    // OwnFrame draws the bar, caption buttons and resize edges inside the app's theme. LOKI_FRAME=own|native overrides.
    val ownFrame = remember { useOwnFrame() }
    val windowState = rememberWindowState(size = DpSize(1200.dp, 800.dp))
    Window(onCloseRequest = ::exitApplication, title = APP_NAME, state = windowState, undecorated = ownFrame) {
        val bridge = remember { MenuBridge() }
        if (IS_MAC) LokiMenuBar(bridge, mac = true, menus = { b, mac -> ribbonMenus(b.ribbon, mac) }) { id ->
            when (id) {
                MENU_MINIMIZE -> windowState.isMinimized = true
                MENU_ZOOM -> windowState.toggleMaximized()
                else -> bridge.run(id)
            }
        }
        val frame: (@Composable (@Composable () -> Unit) -> Unit)? = if (ownFrame) { content -> OwnFrame(window, windowState, APP_NAME, ::exitApplication, content) } else null
        CompositionLocalProvider(LocalWindowFrame provides frame) {
            if (native != null) {
                // Edits the surface makes itself (typing into a cell) re-read it too.
                var own by remember { mutableIntStateOf(0) }
                App(native, files = DesktopFiles, surface = { revision, modifier -> EngineSurface(native, revision + own, modifier, scale = 1f, onChanged = { own++ }) }, menuBridge = if (IS_MAC) bridge else null)
            } else {
                val commands = object {}.javaClass.getResource("/engine-commands.json")?.readText() ?: "[]"
                App(FixtureTransport(commands), files = DesktopFiles, menuBridge = if (IS_MAC) bridge else null)
            }
        }
    }
}
