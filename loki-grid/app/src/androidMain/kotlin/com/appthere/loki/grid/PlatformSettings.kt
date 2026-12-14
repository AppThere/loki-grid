package com.appthere.loki.grid

import com.appthere.loki.kit.FileSettingsStore
import com.appthere.loki.kit.SettingsStore
import java.io.File

/** The app's private files folder, which outlives the cache; null until the activity has started. */
internal var appFilesDir: File? = null

/** `settings.json` in the app's private files folder. */
actual val settingsStore: SettingsStore = FileSettingsStore { appFilesDir?.let { File(it, "settings.json") } }
