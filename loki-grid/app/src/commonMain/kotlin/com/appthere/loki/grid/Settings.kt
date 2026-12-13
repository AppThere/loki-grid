package com.appthere.loki.grid

import com.appthere.loki.kit.KeptSettings
import com.appthere.loki.kit.RecentDocument
import com.appthere.loki.kit.SettingsStore
import com.appthere.loki.kit.parseRecents
import com.appthere.loki.kit.recentsToJson
import com.appthere.loki.kit.withRecent
import com.appthere.loki.kit.withoutRecent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** Where this app's settings are kept: `settings.json` in the platform's folder for the app. */
expect val settingsStore: SettingsStore

/**
 * What Loki Grid keeps between launches: the interface theme, the recent workbooks, and whether the formula bar shows
 * (the rest of the View options belong to each sheet and are saved in its file).
 */
data class Settings(
    val theme: String = "system",
    val recents: List<RecentDocument> = emptyList(),
    val formulaBar: Boolean = true,
) {
    /** These settings with [path] first in the recent list (once, whatever it was before). */
    fun withRecent(path: String, at: Long, uri: String? = null): Settings = copy(recents = recents.withRecent(path, at, uri, MAX_RECENTS))

    /** These settings without [r] in the recent list. */
    fun withoutRecent(r: RecentDocument): Settings = copy(recents = recents.withoutRecent(r))

    fun toJson(): String = buildJsonObject {
        put("theme", theme)
        put("recents", recentsToJson(recents))
        if (!formulaBar) put("formulaBar", false)
    }.toString()

    companion object {
        const val MAX_RECENTS = 20

        /** Settings from [text]; anything unreadable or out of range falls back to the default, so a damaged file never stops the app. */
        fun parse(text: String?): Settings {
            val o = runCatching { Json.parseToJsonElement(text ?: return Settings()) as? JsonObject }.getOrNull() ?: return Settings()
            val theme = (o["theme"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            return Settings(
                theme = theme?.takeIf { it in setOf("system", "light", "dark") } ?: "system",
                recents = parseRecents(o["recents"], MAX_RECENTS),
                formulaBar = (o["formulaBar"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: true,
            )
        }
    }
}

/** The settings of this run: changing them writes them to [settingsStore]. */
object AppSettings : KeptSettings<Settings>(settingsStore, { Settings.parse(it) }, { it.toJson() })
