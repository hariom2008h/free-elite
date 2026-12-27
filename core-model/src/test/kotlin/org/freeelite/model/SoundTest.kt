// SPDX-License-Identifier: Apache-2.0
package org.freeelite.model

import java.nio.ShortBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SoundTest {
    @Test
    fun monoIsResampledToStereoAtTheRightPlace() {
        val mix = ShortBuffer.allocate(MIX_RATE * 2)
        // 100 ms to 200 ms of the timeline, taken from 500 ms into a 22.05 kHz mono file
        val mixer = Mixer(mix, SoundPart("a", 100, 200, 500))
        val chunk = ShortArray(22_050) { 1000 }
        mixer.add(chunk, chunk.size, 1, 22_050, 0)
        mixer.add(chunk, chunk.size, 1, 22_050, 0)
        fun at(ms: Int, side: Int) = mix.get(Mixer.frameOf(ms) * 2 + side).toInt()
        assertEquals(0, at(99, 0))
        assertEquals(2000, at(150, 0))
        assertEquals(2000, at(150, 1))
        assertEquals(0, at(201, 0))
    }

    @Test
    fun musicRoundTripsAndPlaysUnderVideos() {
        val empty = Preset("p", null, null, Canvas(100, 100, 30, 1000, "#000000"), emptyList(), null, emptyList())
        val p = empty.addMedia("m1", true, 0, 3000).setMusic("m2")
        assertEquals(listOf("m1", "m2"), p.soundParts().map { it.slot })
        val parsed = PresetParser(emptyMap()).parse(p.toJson())
        assertTrue(parsed is ParseResult.Ok, "$parsed")
        assertEquals(listOf("m1"), p.removeMusic().slots.map { it.id })
    }
}
