// SPDX-License-Identifier: Apache-2.0
package org.freeelite.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EditsTest {
    private val empty = Preset("p", null, null, Canvas(1080, 1920, 30, 1000, "#000000"), emptyList(), null, emptyList())
    private val video = empty.addMedia("m1", true, 0, 4000)

    @Test
    fun splitKeepsAnimationAndSource() {
        val animated = video.update("l1") {
            it.copy(scale = Property.Animated(listOf(Key(0, 1.0, Ease.Linear), Key(4000, 2.0, Ease.Linear))))
        }
        val (a, b) = animated.split("l1", 1000).layers
        assertEquals(1000, a.endMs)
        assertEquals(1000, b.sourceStartMs)
        assertEquals(animated.layers[0].scale.at(1500.0), b.scale.at(500.0))
    }

    @Test
    fun trimRespectsVideoMaterial() {
        assertEquals(4000, video.trimEnd("l1", 9000, 4000).layers[0].endMs)
        val trimmed = video.trimStart("l1", 500)
        assertEquals(500, trimmed.layers[0].sourceStartMs)
        assertEquals(0, trimmed.trimStart("l1", -900).layers[0].startMs)
    }

    @Test
    fun keysToggleAndEase() {
        var p: Property = Property.Constant(5.0)
        p = p.toggleKey(0).toggleKey(1000).set(1000, 15.0).setEase(500, Ease.Hold)
        assertEquals(5.0, p.at(999.0))
        assertEquals(15.0, p.at(1000.0))
        assertEquals(Property.Constant(5.0), p.toggleKey(1000).toggleKey(0))
    }

    @Test
    fun deleteDropsUnusedSlotAndJsonRoundTrips() {
        val two = video.addMedia("m2", false, 4000, 2000).duplicate("l2")
        assertEquals(listOf("m1", "m2"), two.delete("l3").slots.map { it.id })
        assertEquals(listOf("m2"), two.delete("l1").slots.map { it.id })
        val parsed = PresetParser(emptyMap()).parse(two.toJson())
        assertTrue(parsed is ParseResult.Ok, "$parsed")
        assertEquals(two, (parsed as ParseResult.Ok).preset)
        assertTrue(PresetParser(emptyMap(), allowEmpty = true).parse(empty.toJson()) is ParseResult.Ok)
    }
}
