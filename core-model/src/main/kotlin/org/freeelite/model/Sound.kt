// SPDX-License-Identifier: Apache-2.0
package org.freeelite.model

import java.nio.ShortBuffer
import kotlin.math.ceil
import kotlin.math.floor

/** A stretch of one file's sound on the timeline. */
data class SoundPart(val slot: String, val startMs: Int, val endMs: Int, val sourceStartMs: Int)

/** The sound of every video layer, plus the music track for the whole timeline. */
fun Preset.soundParts(): List<SoundPart> =
    layers.filter { it.video }.map { SoundPart(it.slot, it.startMs, it.endMs, it.sourceStartMs) } +
        listOfNotNull(audio?.let { SoundPart(it.slot, 0, canvas.durationMs, it.sourceStartMs) })

fun Preset.setMusic(slot: String): Preset {
    val without = removeMusic()
    return without.copy(slots = without.slots + Slot(slot, SlotType.AUDIO), audio = Audio(slot, 0, emptyList()))
}

fun Preset.removeMusic(): Preset {
    val old = audio ?: return this
    return copy(slots = slots.filter { it.id != old.slot }, audio = null)
}

const val MIX_RATE = 44_100

/**
 * Adds decoded PCM of one part into a stereo 16-bit mix at MIX_RATE, resampling on the way.
 * Feed the decoder's chunks in order, each with the source time of its first frame.
 */
class Mixer(private val mix: ShortBuffer, private val part: SoundPart) {
    private val first = frameOf(part.startMs)
    private val last = minOf(frameOf(part.endMs), mix.capacity() / 2)

    fun add(chunk: ShortArray, frames: Int, channels: Int, rate: Int, chunkStartUs: Long) {
        if (frames <= 0 || channels <= 0 || rate <= 0) return
        // output frame n plays source time sourceStart + (n - first) / MIX_RATE
        val offset = chunkStartUs / 1e6 - part.sourceStartMs / 1000.0
        val from = maxOf(first, first + ceil(offset * MIX_RATE).toInt())
        val to = minOf(last, first + ceil((offset + frames.toDouble() / rate) * MIX_RATE).toInt())
        for (n in from until to) {
            val position = ((n - first).toDouble() / MIX_RATE - offset) * rate
            val i = floor(position).toInt().coerceIn(0, frames - 1)
            val j = minOf(i + 1, frames - 1)
            val f = (position - i).coerceIn(0.0, 1.0)
            for (side in 0..1) {
                val c = minOf(side, channels - 1)
                val value = chunk[i * channels + c] * (1 - f) + chunk[j * channels + c] * f
                val at = n * 2 + side
                mix.put(at, (mix.get(at) + value.toInt()).coerceIn(-32768, 32767).toShort())
            }
        }
    }

    companion object {
        fun frameOf(ms: Int): Int = (ms.toLong() * MIX_RATE / 1000).toInt()
    }
}
