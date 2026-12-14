package com.appthere.loki.grid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsTest {
    @Test
    fun whatIsKeptComesBackAfterARestart() {
        val kept = Settings().copy(theme = "dark", formulaBar = false).withRecent("/home/a/Budget.xlsx", 1_000L).withRecent("/home/a/Sales.xlsx", 2_000L)
        val back = Settings.parse(kept.toJson())
        assertEquals("dark", back.theme)
        assertFalse(back.formulaBar)
        assertEquals(listOf("Sales.xlsx", "Budget.xlsx"), back.recents.map { it.name }, "newest first")
    }

    @Test
    fun aDamagedSettingsFileNeverStopsTheApp() {
        for (text in listOf(null, "", "not json", "[]", """{"theme": 3, "recents": {}, "formulaBar": "no"}""", """{"theme": "neon"}""")) {
            val s = Settings.parse(text)
            assertEquals("system", s.theme, "$text")
            assertTrue(s.formulaBar, "$text")
            assertTrue(s.recents.isEmpty(), "$text")
        }
    }
}
