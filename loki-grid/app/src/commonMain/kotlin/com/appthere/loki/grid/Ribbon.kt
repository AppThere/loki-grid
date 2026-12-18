package com.appthere.loki.grid

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import com.appthere.loki.kit.CommandInfo
import com.appthere.loki.kit.KeptCustomization
import com.appthere.loki.kit.KeytipState
import com.appthere.loki.kit.RibbonParts
import com.appthere.loki.kit.RibbonTab
import com.appthere.loki.kit.builtInKeys
import kotlinx.serialization.json.JsonElement

/**
 * The tabs' letters after Alt, as a spreadsheet's ribbon has them: Home H, Insert N, Page Layout P, Formulas M, Data A,
 * Review R, View W, and File F and Edit E. Draw takes D, as in Loki Text and Loki Decks, and Automate U. Loki Grid shows
 * every tool tab all the time, so each has J and a letter of its own, as in Loki Decks.
 */
internal val TAB_KEYTIPS = mapOf(
    "Home" to "H", "Insert" to "N", "Draw" to "D", "Page Layout" to "P", "Formulas" to "M", "Data" to "A",
    "Review" to "R", "View" to "W", "Automate" to "U", "File" to "F", "Edit" to "E",
    "Window" to "JW", "Table" to "JT", "Chart Design" to "JC", "Format" to "JO", "Table Design" to "JG",
    "PivotTable Analyze" to "JA", "PivotTable Design" to "JP",
)

/** The search box's keytip beside the tab letters, as in Loki Text. */
internal const val SEARCH_KEYTIP = "Q"

/** The app menu's keytip: Formulas keeps M, as spreadsheets have it, so the menu takes O rather than Loki Decks' M. */
internal const val MENU_KEYTIP = "O"

/** The Quick Access Toolbar's commands until the person changes them. */
internal val DEFAULT_QAT = listOf("file.save", UNDO_COMMAND, REDO_COMMAND)

/** The window's keytips with Loki Grid's letters. */
internal fun keytipState(): KeytipState = KeytipState().apply {
    tabLetters = TAB_KEYTIPS
    searchKeytip = SEARCH_KEYTIP
}

/** What Loki Grid draws in the kit's ribbon: a command's icon, where it has one. */
internal object GridRibbonParts : RibbonParts {
    override fun hasIcon(id: String) = commandIcon(id) != null
}

/**
 * The person's ribbon, Quick Access Toolbar and keys, which the kit keeps for Loki Grid, as its engine has no commands
 * for them: [ribbon] is the ribbon as the engine's commands make it, [catalog] every command, and [savedRibbon] and
 * [savedKeys] what the settings kept.
 */
internal fun keptCustomization(ribbon: List<RibbonTab>, catalog: List<CommandInfo>, savedRibbon: JsonElement?, savedKeys: JsonElement?) =
    KeptCustomization(
        builtInTabs = ribbon.map { it.name },
        // Every tab Loki Grid has is always shown, so none is a tool tab that comes and goes.
        reservedTabs = emptySet(),
        defaultQat = DEFAULT_QAT.filter { id -> catalog.any { it.id == id } },
        known = catalog.map { it.id }.toSet(),
        builtInKeys = builtInKeys(catalog),
        savedRibbon = savedRibbon,
        savedKeys = savedKeys,
    )

/** [CommandIcon] as the kit's ribbon draws a command's icon ([com.appthere.loki.kit.LocalCommandIcon]). */
internal val drawCommandIcon: @Composable (id: String, size: Dp) -> Unit = { id, size -> CommandIcon(id, size) }

/**
 * The sheet's own keyboard focus, so that the keyboard goes back to the cells when keytips end (they take it to the
 * window while they show). Null outside the app (the tests).
 */
internal val LocalSheetFocus = staticCompositionLocalOf<FocusRequester?> { null }
