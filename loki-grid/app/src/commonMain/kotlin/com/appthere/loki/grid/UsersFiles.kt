package com.appthere.loki.grid

import com.appthere.loki.kit.FilesConfig

// What stays with Loki Grid when the save flow and the platform's files are in the kit (see the kit's SaveFlow.kt and
// UsersFiles.kt): what the kit needs to know of the app's files, and the messages that name the app or its formats.

/** Loki Grid's files, for the kit's pickers (`usersFiles(GRID_FILES)`): each format it writes, and its media type. */
val GRID_FILES = FilesConfig(
    id = "com.appthere.loki.grid",
    defaultName = "Book.xlsx",
    unnamed = "Book.xlsx",
    mimeTypes = mapOf(
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "pdf" to "application/pdf",
        "csv" to "text/csv",
        "tsv" to "text/tab-separated-values",
        "json" to "application/json",
        "html" to "text/html",
        "htm" to "text/html",
    ),
    linkLost = ::fileLinkLost,
    accessLost = ::fileAccessLost,
)

/** Does [id] write a file that the person picked (Save, Save As, an export), rather than read one? */
fun writesFile(id: String): Boolean = id.startsWith("file.") && ("save" in id.lowercase() || "export" in id.lowercase())

/** The name a Save As picker offers for a workbook called [title]: the title, as a workbook file unless it names a format. */
fun suggestedFileName(title: String): String {
    val name = title.substringAfterLast('/').substringAfterLast('\\').trim().ifEmpty { "Book" }
    return if ('.' in name) name else "$name.xlsx"
}

internal fun keptLessThanAll(): String =
    "Saved as a copy: that format doesn't keep everything in the workbook, so it still counts as unsaved. To keep all of it, save it as an Excel workbook (.xlsx)."

internal fun fileAccessLost(): String =
    "Loki Grid may no longer change this file, so it still holds what it held before. Use Save As to choose the file again."

internal fun fileLinkLost(): String = "Loki Grid no longer knows which file this is a copy of. Use Save As to choose the file again."
