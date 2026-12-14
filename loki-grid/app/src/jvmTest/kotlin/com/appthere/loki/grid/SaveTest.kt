package com.appthere.loki.grid

import com.appthere.loki.kit.EngineClient
import com.appthere.loki.kit.SaveOutcome
import com.appthere.loki.kit.saveToUsersFile
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The kit's save flow on the real engine: what Android does, with a folder standing in for the person's file. */
class SaveTest {
    private fun withEngine(block: suspend (EngineClient) -> Unit) = runBlocking {
        val native = assertNotNull(NativeEngine.open(), "the engine library did not load")
        try {
            val engine = EngineClient(native)
            engine.execute("cell.set", JsonObject(mapOf("cell" to JsonPrimitive("A1"), "input" to JsonPrimitive("7"))))
            block(engine)
        } finally {
            native.close()
        }
    }

    private fun EngineClient.dirty() = ((execute("file.info") as? JsonObject)?.get("dirty") as? JsonPrimitive)?.booleanOrNull

    private fun saveAs(path: File) = JsonObject(mapOf("path" to JsonPrimitive(path.path)))

    @Test
    fun aSaveThatReachesThePersonsFileLeavesTheWorkbookSaved() = withEngine { engine ->
        val dir = Files.createTempDirectory("loki-grid-save").toFile()
        val copy = File(dir, "copy.xlsx")
        val theirs = File(dir, "theirs.xlsx")
        val outcome = saveToUsersFile(engine, Mutex(), "file.saveAs", saveAs(copy), prepare = { {} }) { path, _ ->
            File(path).copyTo(theirs, overwrite = true)
            null
        }
        assertIs<SaveOutcome.Saved>(outcome)
        assertTrue(outcome.upToDate && outcome.keepsAll)
        assertTrue(theirs.length() > 0, "the person's file holds the workbook")
        assertEquals(false, engine.dirty())
    }

    @Test
    fun aCopyThatFailsLeavesTheWorkbookUnsaved() = withEngine { engine ->
        val copy = File(Files.createTempDirectory("loki-grid-save").toFile(), "copy.xlsx")
        val outcome = saveToUsersFile(engine, Mutex(), "file.saveAs", saveAs(copy), prepare = { {} }) { _, _ -> "the provider went away" }
        assertIs<SaveOutcome.CopyFailed>(outcome)
        assertEquals(true, engine.dirty(), "closing still asks")
    }
}
