package com.appthere.loki.grid

import com.appthere.loki.kit.parseCommands
import com.appthere.loki.kit.parseRibbon
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RibbonTest {
    private val raw = Json.parseToJsonElement(File("src/jvmTest/resources/engine-commands.json").readText())
    private val catalog = parseCommands(raw, PROFILE)
    private val ribbon = parseRibbon(raw, PROFILE)

    @Test
    fun everyTabCanBeReachedByItsOwnKeytip() {
        // The menu's letter, Search's Q and the Quick Access Toolbar's numbers sit beside the tab letters.
        val others = listOf(MENU_KEYTIP, SEARCH_KEYTIP) + (1..9).map { "$it" }
        val codes = TABS.map { TAB_KEYTIPS[it] ?: "" }
        assertTrue(codes.none { it.isEmpty() }, "a tab without a keytip: ${TABS.filter { it !in TAB_KEYTIPS }}")
        // Typing a keytip acts at once, so none may be the start of another.
        val all = codes + others
        for ((i, a) in all.withIndex()) for ((j, b) in all.withIndex()) if (i != j) assertTrue(!b.startsWith(a), "$a is the start of $b")
    }

    @Test
    fun thePersonsRibbonToolbarAndKeysComeBackAfterARestart() {
        val k = keptCustomization(ribbon, catalog, null, null)
        assertEquals(DEFAULT_QAT, k.layout.qat, "the engine has every default toolbar command")
        k.customizeRibbon(Json.parseToJsonElement("""{"newTab":{"name":"Mine"},"hide":"${ribbon.last().name}","qatRemove":"file.save"}""") as JsonObject)
        k.customizeKeyboard(Json.parseToJsonElement("""{"assign":{"command":"data.sortAscending","key":"Mod+Shift+M"}}""") as JsonObject)
        val saved = Settings.parse(Settings(formulaBar = false, ribbon = k.ribbonToSave(), keys = k.keysToSave()).toJson())
        val again = keptCustomization(ribbon, catalog, saved.ribbon, saved.keys)
        assertEquals(k.layout, again.layout)
        assertEquals(k.keys, again.keys)
        // Keeping the ribbon and keys doesn't lose what was kept before them.
        assertTrue(!saved.formulaBar)
    }
}
