// SPDX-License-Identifier: Apache-2.0
package org.freeelite.model

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PresetParserTest {
    private val root = File(System.getProperty("repoRoot") ?: ".")
    private val effects = root.resolve("shaders").listFiles()!!
        .map { it.resolve("manifest.json") }.filter { it.isFile }
        .map { parseEffectManifest(it.readText()) }.associateBy { it.key }
    private val parser = PresetParser(effects)
    private val example = root.resolve("preset-spec/examples/3-photo-beat-zoom.json").readText()

    private fun errorsOf(text: String) = assertIs<ParseResult.Failed>(parser.parse(text)).errors

    private fun assertErrorAt(path: String, text: String) {
        val errors = errorsOf(text)
        assertTrue(errors.any { it.path == path }, "expected an error at $path, got $errors")
    }

    private fun changed(old: String, new: String): String {
        assertTrue(old in example, "test is stale: $old")
        return example.replaceFirst(old, new)
    }

    @Test
    fun validExamplesParse() {
        val files = root.resolve("preset-spec/examples").listFiles()!!
        assertTrue(files.isNotEmpty())
        for (f in files) {
            val result = parser.parse(f.readText())
            assertIs<ParseResult.Ok>(result, "${f.name}: $result")
        }
    }

    @Test
    fun invalidExamplesFail() {
        for (f in root.resolve("preset-spec/examples-invalid").listFiles()!!) {
            assertIs<ParseResult.Failed>(parser.parse(f.readText()), f.name)
        }
    }

    @Test
    fun unknownKeyIsReportedWithPath() = assertErrorAt("/canvas/fpss", changed("\"fps\"", "\"fpss\": 1, \"fps\""))

    @Test
    fun extensionKeysAreAllowed() {
        assertIs<ParseResult.Ok>(parser.parse(changed("\"fps\"", "\"x-note\": 1, \"fps\"")))
    }

    @Test
    fun wrongSlotAndEffectAreReported() {
        assertErrorAt("/layers/0/slot", changed("\"slot\": \"photo1\"", "\"slot\": \"nope\""))
        assertErrorAt("/layers/0/effects/0/use", changed("exposure@1", "glow@9"))
    }

    @Test
    fun badNumbersAreRejected() {
        assertErrorAt("/canvas/fps", changed("\"fps\": 60", "\"fps\": \"60\""))
        assertErrorAt("/canvas/fps", changed("\"fps\": 60", "\"fps\": NaN"))
        assertErrorAt("/canvas/fps", changed("\"fps\": 60", "\"fps\": 29.5"))
    }

    @Test
    fun brokenAndHugeInputDoNotCrash() {
        assertEquals("", errorsOf("{").first().path)
        assertEquals("", errorsOf("[".repeat(100_000)).first().path)
        assertEquals("", errorsOf(" ".repeat(PresetParser.MAX_CHARS + 1)).first().path)
    }

    @Test
    fun keysAreSortedAndBeatsAreLayerRelative() {
        val text = changed(
            "{ \"beat\": 1, \"v\": 1.2, \"ease\": [0.2, 0.8, 0.2, 1] },\n          { \"t\": 600, \"v\": 1.0 }",
            "{ \"t\": 600, \"v\": 1.0 }, { \"beat\": 1, \"v\": 1.2 }, { \"t\": -100, \"v\": 2.0 }",
        )
        val preset = assertIs<ParseResult.Ok>(parser.parse(text)).preset
        val keys = assertIs<Property.Animated>(preset.layers[1].scale).keys
        assertEquals(listOf(-100, 0, 600), keys.map { it.timeMs })
    }

    @Test
    fun interpolationHoldsEndsAndFollowsEase() {
        val linear = Property.Animated(listOf(Key(0, 0.0, Ease.Linear), Key(100, 10.0, Ease.Linear)))
        assertEquals(0.0, linear.at(-50.0))
        assertEquals(5.0, linear.at(50.0))
        assertEquals(10.0, linear.at(500.0))
        val hold = Property.Animated(listOf(Key(0, 0.0, Ease.Hold), Key(100, 10.0, Ease.Linear)))
        assertEquals(0.0, hold.at(99.0))
        assertEquals(10.0, hold.at(100.0))
        assertTrue(Ease.Bezier(0.2, 0.8, 0.2, 1.0).apply(0.5) > 0.8)
        assertTrue(Ease.Bezier(0.42, 0.0, 0.58, 1.0).apply(0.5) in 0.499..0.501)
    }
}
