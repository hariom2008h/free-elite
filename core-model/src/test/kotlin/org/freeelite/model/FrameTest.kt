// SPDX-License-Identifier: Apache-2.0
package org.freeelite.model

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FrameTest {
    private fun frame(fit: Fit = Fit.COVER, x: Double = 0.0, scale: Double = 1.0, rotation: Double = 0.0) =
        LayerFrame("a", fit, x, 0.0, scale, rotation, 1.0, emptyList())

    private fun assertQuad(expected: List<Double>, actual: FloatArray) =
        assertTrue(expected.indices.all { abs(expected[it] - actual[it]) < 1e-4 }, "got ${actual.toList()}")

    @Test
    fun containLetterboxesAndCoverOverflows() {
        // square image on a 100x200 canvas
        assertQuad(listOf(-1.0, 0.5, 1.0, 0.5, -1.0, -0.5, 1.0, -0.5), frame(Fit.CONTAIN).quad(100, 200, 10, 10))
        assertQuad(listOf(-2.0, 1.0, 2.0, 1.0, -2.0, -1.0, 2.0, -1.0), frame(Fit.COVER).quad(100, 200, 10, 10))
    }

    @Test
    fun rotationIsClockwise() {
        // after +90 degrees the image's top-left corner is at the top-right
        val q = frame(rotation = 90.0).quad(100, 100, 10, 10)
        assertQuad(listOf(1.0, 1.0, 1.0, -1.0, -1.0, 1.0, -1.0, -1.0), q)
    }

    @Test
    fun moveAndScale() {
        val q = frame(x = 50.0, scale = 0.5).quad(100, 100, 10, 10)
        assertQuad(listOf(0.5, 0.5, 1.5, 0.5, 0.5, -0.5, 1.5, -0.5), q)
    }

    @Test
    fun onlyVisibleLayersAreReturned() {
        val one = Property.Constant(1.0)
        val zero = Property.Constant(0.0)
        fun layer(slot: String, start: Int, end: Int) =
            Layer(slot, slot, start, end, Fit.COVER, zero, zero, one, zero, one, emptyList())
        val preset = Preset(
            "t", null, null, Canvas(100, 100, 30, 2000, "#000000"), emptyList(), null,
            listOf(layer("a", 0, 1000), layer("b", 1000, 2000)),
        )
        assertEquals(listOf("a"), preset.frameAt(999.0).map { it.slot })
        assertEquals(listOf("b"), preset.frameAt(1000.0).map { it.slot })
        assertTrue(preset.frameAt(2000.0).isEmpty())
    }
}
