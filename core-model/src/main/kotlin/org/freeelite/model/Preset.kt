// SPDX-License-Identifier: Apache-2.0
package org.freeelite.model

data class Preset(
    val name: String,
    val author: String?,
    val license: String?,
    val canvas: Canvas,
    val slots: List<Slot>,
    val audio: Audio?,
    val layers: List<Layer>,
)

data class Canvas(val width: Int, val height: Int, val fps: Int, val durationMs: Int, val background: String)

enum class SlotType { IMAGE, AUDIO, VIDEO }

data class Slot(val id: String, val type: SlotType)

/** beatsMs are composition times. sourceStartMs is the offset into the audio file. */
data class Audio(val slot: String, val sourceStartMs: Int, val beatsMs: List<Int>)

enum class Fit { COVER, CONTAIN }

data class Layer(
    val id: String,
    val slot: String,
    val startMs: Int,
    val endMs: Int,
    val fit: Fit,
    val x: Property,
    val y: Property,
    val scale: Property,
    val rotation: Property,
    val opacity: Property,
    val effects: List<Effect>,
    val video: Boolean = false,
    /** video layers only: offset into the source file at which the layer starts */
    val sourceStartMs: Int = 0,
)

data class Effect(val use: String, val numbers: Map<String, Property>, val flags: Map<String, Boolean>)
