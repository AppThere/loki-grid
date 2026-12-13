package com.appthere.loki.grid

import com.appthere.loki.kit.DefaultsSource

/** Read by the engine binding (`ffi/src/forms.rs`): the selection's and its sheet's values, as their commands take them. */
private const val FORM_VALUES = "loki.formValues"

private fun from(vararg fields: Pair<String, String>, valueMap: Map<String, Map<String, String>> = emptyMap()) =
    DefaultsSource(FORM_VALUES, mapOf(*fields), valueMap)

/**
 * The commands whose forms start with what the workbook has now: the active cell's formatting, its row and column, and
 * the active sheet's settings. Only listed commands do, each with the field its value goes in. Left out for now:
 * Number Format, whose `code` wins over the `format` picked from the list, so a code filled in would undo the person's
 * choice; and Row Height, Column Width and Margins, whose generated forms send their numbers as text, which the engine
 * ignores. `loki.formValues` reports those values already.
 */
internal val FORM_DEFAULTS: Map<String, DefaultsSource> = mapOf(
    "home.fontName" to from("name" to "fontName"),
    "home.fontSize" to from("size" to "fontSize"),
    "home.fontColor" to from("color" to "fontColor"),
    "home.fillColor" to from("color" to "fillColor"),
    // Stacked text is stored as 255; the command takes it as "vertical".
    "home.orientation" to from("angle" to "angle", valueMap = mapOf("angle" to mapOf("255" to "vertical"))),
    "sheet.rename" to from("name" to "sheetName"),
    "sheet.tabColor" to from("color" to "tabColor"),
    "view.zoom" to from("percent" to "zoom"),
    "pageLayout.orientation" to from("orientation" to "orientation"),
    "pageLayout.size" to from("paper" to "paper"),
)
