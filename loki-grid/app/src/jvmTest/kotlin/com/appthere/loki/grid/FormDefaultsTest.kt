package com.appthere.loki.grid

import com.appthere.loki.kit.EngineClient
import com.appthere.loki.kit.buildParams
import com.appthere.loki.kit.formDefaults
import com.appthere.loki.kit.parseParamForm
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** The forms that start with the workbook's values, on the real engine. */
class FormDefaultsTest {
    private fun withEngine(block: (EngineClient) -> Unit) {
        val native = assertNotNull(NativeEngine.open(), "the engine library did not load")
        try {
            block(EngineClient(native))
        } finally {
            native.close()
        }
    }

    private fun obj(vararg p: Pair<String, Any>) = JsonObject(p.associate { (k, v) -> k to if (v is Number) JsonPrimitive(v) else JsonPrimitive(v.toString()) })

    /**
     * A form opened on a cell and sheet with settings of their own starts with every one of them, and OK on it as it
     * opened changes nothing: each value is read into a field the command documents, in a shape it takes back.
     */
    @Test
    fun aFormLeftAsItOpenedSetsWhatIsAlreadyThere() = withEngine { engine ->
        engine.execute("home.fontName", obj("name" to "Georgia"))
        engine.execute("home.fontSize", obj("size" to 14.5))
        engine.execute("home.fontColor", obj("color" to "#C00000"))
        engine.execute("home.fillColor", obj("color" to "#00B050"))
        engine.execute("home.orientation", obj("angle" to "vertical"))
        engine.execute("sheet.rename", obj("name" to "Budget"))
        engine.execute("sheet.tabColor", obj("color" to "#7030A0"))
        engine.execute("view.zoom", obj("percent" to 150))
        engine.execute("pageLayout.orientation", obj("orientation" to "landscape"))
        engine.execute("pageLayout.size", obj("paper" to "B4 (ISO)"))
        val docs: Map<String, String> = engine.commands().jsonArray.associate { it.jsonObject["id"]!!.jsonPrimitive.content to it.jsonObject["params"]!!.jsonPrimitive.content }
        val before: JsonElement = engine.execute("loki.formValues")
        for ((id, source) in FORM_DEFAULTS) {
            val form = parseParamForm(assertNotNull(docs[id], "$id is not an engine command"))
            assertEquals(emptySet(), source.fields.keys - form.fields.map { it.name }.toSet(), "$id: fields its params doc doesn't name")
            val start = formDefaults(source, engine.execute(source.reader))
            assertEquals(source.fields.keys, start.keys, "$id starts with every value")
            engine.execute(id, buildParams(form, start).getOrThrow())
        }
        assertEquals(before, engine.execute("loki.formValues"), "OK on the forms as they opened changed a value")
    }
}
