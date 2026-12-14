package com.appthere.loki.grid

import com.appthere.loki.kit.FileSettingsStore
import com.appthere.loki.kit.SettingsStore
import com.appthere.loki.kit.desktopConfigDir
import java.io.File

/** `settings.json` in the desktop's config folder for `loki-grid` (see [desktopConfigDir]). */
actual val settingsStore: SettingsStore = FileSettingsStore { File(desktopConfigDir("loki-grid"), "settings.json") }
