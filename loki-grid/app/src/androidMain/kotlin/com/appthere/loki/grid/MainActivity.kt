package com.appthere.loki.grid

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.appthere.loki.kit.HostActivity
import com.appthere.loki.kit.NativeSession
import com.appthere.loki.kit.UsersFiles
import com.appthere.loki.kit.borrowed
import com.appthere.loki.kit.usersFiles

/** The engine for the whole process: the open document lives in it, so the activity never owns it. */
private val engine: NativeSession? by lazy { openEngine() }

/** The person's files for the whole process, so a document picked in one window can still be saved from the next. */
private val files: UsersFiles by lazy { usersFiles(GRID_FILES) }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appFilesDir = filesDir
        // The kit's pickers open on this activity, and its copies of the person's files need the app's context.
        HostActivity.attach(this)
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

    // Pickers open on the window in front, not the one created last.
    override fun onResume() {
        super.onResume()
        HostActivity.attach(this)
    }

    override fun onDestroy() {
        HostActivity.detach(this)
        super.onDestroy()
    }
}
