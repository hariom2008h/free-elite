// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.editor.state

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import org.freeelite.model.Audio
import org.freeelite.model.Layer
import org.freeelite.model.Preset
import org.freeelite.model.Property

data class TimelineViewport(
    val scrollTimeMs: Double = 0.0,
    val pixelsPerMs: Double = 0.12, // 120 px/sec default
) {
    fun timeToPx(timeMs: Double): Float = ((timeMs - scrollTimeMs) * pixelsPerMs).toFloat()

    fun pxToTime(px: Float): Double = scrollTimeMs + (px / pixelsPerMs)

    fun zoomAt(
        focalPx: Float,
        zoomFactor: Float,
        minPixelsPerMs: Double = 0.015,
        maxPixelsPerMs: Double = 2.5,
    ): TimelineViewport {
        val anchorTime = pxToTime(focalPx)
        val newScale = (pixelsPerMs * zoomFactor).coerceIn(minPixelsPerMs, maxPixelsPerMs)
        val newScroll = (anchorTime - focalPx / newScale).coerceAtLeast(-200.0)
        return TimelineViewport(scrollTimeMs = newScroll, pixelsPerMs = newScale)
    }

    fun panBy(dxPx: Float, durationMs: Int, viewportWidthPx: Float): TimelineViewport {
        val dt = -(dxPx / pixelsPerMs)
        val maxScroll = max(0.0, durationMs.toDouble() - (viewportWidthPx / pixelsPerMs) * 0.4)
        val next = (scrollTimeMs + dt).coerceIn(-150.0, maxScroll)
        return copy(scrollTimeMs = next)
    }

    fun fitComposition(durationMs: Int, viewportWidthPx: Float): TimelineViewport {
        if (viewportWidthPx <= 0f || durationMs <= 0) return this
        val targetScale = (viewportWidthPx * 0.92) / durationMs.toDouble()
        return TimelineViewport(
            scrollTimeMs = -(durationMs * 0.04),
            pixelsPerMs = targetScale.coerceIn(0.015, 2.5),
        )
    }
}

data class RulerTick(
    val timeMs: Int,
    val isMajor: Boolean,
    val label: String?,
)

sealed interface TimelineHitTarget {
    data object Playhead : TimelineHitTarget
    data class ClipTrimLeft(val layerIndex: Int) : TimelineHitTarget
    data class ClipTrimRight(val layerIndex: Int) : TimelineHitTarget
    data class ClipBody(val layerIndex: Int) : TimelineHitTarget
    data object AudioTrack : TimelineHitTarget
}

object TimelineEngine {

    private val candidateMajorStepsMs = listOf(
        100, 200, 250, 500, 1000, 2000, 5000, 10_000, 15_000, 30_000, 60_000, 120_000,
    )

    fun computeRulerTicks(
        visibleStartMs: Double,
        visibleEndMs: Double,
        pixelsPerMs: Double,
        minMajorLabelSpacingPx: Float = 84f,
    ): List<RulerTick> {
        val majorStepMs = candidateMajorStepsMs.firstOrNull { step ->
            step * pixelsPerMs >= minMajorLabelSpacingPx
        } ?: candidateMajorStepsMs.last()
        val minorStepMs = (majorStepMs / 5).coerceAtLeast(20)

        val startTick = (floor(visibleStartMs / minorStepMs) * minorStepMs).toInt().coerceAtLeast(0)
        val endTick = ceil(visibleEndMs / minorStepMs).toInt() * minorStepMs
        val ticks = mutableListOf<RulerTick>()

        var t = startTick
        while (t <= endTick) {
            val isMajor = t % majorStepMs == 0
            ticks += RulerTick(
                timeMs = t,
                isMajor = isMajor,
                label = if (isMajor) formatTimeShort(t) else null,
            )
            t += minorStepMs
        }
        return ticks
    }

    fun formatTimeShort(timeMs: Int): String {
        val clamped = timeMs.coerceAtLeast(0)
        val totalSec = clamped / 1000
        val mins = totalSec / 60
        val secs = totalSec % 60
        val tenths = (clamped % 1000) / 100
        return if (mins > 0) {
            "%d:%02d".format(mins, secs)
        } else if (tenths != 0 && totalSec < 10) {
            "%d.%ds".format(secs, tenths)
        } else {
            "%ds".format(secs)
        }
    }

    fun formatTimecode(timeMs: Int, fps: Int): String {
        val clamped = timeMs.coerceAtLeast(0)
        val mins = clamped / 60_000
        val secs = (clamped % 60_000) / 1000
        val ms = clamped % 1000
        val frame = ((ms * fps) / 1000).coerceIn(0, (fps - 1).coerceAtLeast(0))
        return "%02d:%02d.%02d · f%02d".format(mins, secs, ms / 10, frame)
    }

    fun snapTimelineTime(
        rawTimeMs: Double,
        preset: Preset,
        ignoreLayerIndex: Int?,
        viewport: TimelineViewport,
        snapThresholdPx: Float,
        snapEnabled: Boolean,
        includePlayhead: Boolean = true,
        playheadMs: Int = 0,
    ): Pair<Int, SnapGuide.VerticalTime?> {
        val clamped = rawTimeMs.toInt().coerceIn(0, preset.canvas.durationMs)
        if (!snapEnabled) return clamped to null

        val candidates = mutableListOf<Pair<Int, String>>()
        candidates += 0 to "0s"
        candidates += preset.canvas.durationMs to "End"
        if (includePlayhead) candidates += playheadMs to "Playhead"
        preset.audio?.beatsMs?.forEachIndexed { i, b ->
            candidates += b to "Beat ${i + 1}"
        }
        preset.layers.forEachIndexed { idx, layer ->
            if (idx != ignoreLayerIndex) {
                candidates += layer.startMs to "${layer.id} start"
                candidates += layer.endMs to "${layer.id} end"
            }
        }

        val rawX = viewport.timeToPx(rawTimeMs)
        var bestDist = snapThresholdPx
        var best: Pair<Int, String>? = null
        for ((t, label) in candidates) {
            val d = abs(rawX - viewport.timeToPx(t.toDouble()))
            if (d <= bestDist) {
                bestDist = d
                best = t to label
            }
        }
        return if (best != null) {
            best.first to SnapGuide.VerticalTime(best.first.toDouble(), best.second)
        } else {
            clamped to null
        }
    }

    /**
     * Deterministic cached waveform bar amplitudes in [0.1f, 1f] for the audio track preview,
     * highlighting beat transients cleanly when no decoded PCM file is attached yet.
     */
    fun generateWaveformBars(audio: Audio?, durationMs: Int, barCount: Int = 180): FloatArray {
        val count = barCount.coerceIn(16, 1024)
        val bars = FloatArray(count)
        if (audio == null || durationMs <= 0) return bars
        val beats = audio.beatsMs
        val offset = audio.sourceStartMs

        for (i in 0 until count) {
            val tMs = (i.toDouble() / count) * durationMs
            val phase = (tMs + offset) * 0.017
            val baseEnergy = 0.28 + 0.22 * abs(sin(phase)) + 0.14 * abs(sin(phase * 2.71 + 1.1))
            var beatBoost = 0.0
            for (b in beats) {
                val dist = abs(tMs - b)
                if (dist < 140.0) {
                    beatBoost = max(beatBoost, 0.55 * (1.0 - dist / 140.0))
                }
            }
            bars[i] = (baseEnergy + beatBoost).toFloat().coerceIn(0.12f, 1.0f)
        }
        return bars
    }

    /**
     * Collects all unique layer-relative keyframe timestamps projected to composition ms
     * for rendering diamonds directly on layer timeline tracks.
     */
    fun layerKeyframeCompositionTimes(layer: Layer): List<Int> {
        val props = mutableListOf<Property>(
            layer.x,
            layer.y,
            layer.scale,
            layer.rotation,
            layer.opacity,
        )
        layer.effects.forEach { props += it.numbers.values }
        val result = sortedSetOf<Int>()
        for (prop in props) {
            if (prop is Property.Animated) {
                for (k in prop.keys) {
                    result += (layer.startMs + k.timeMs)
                }
            }
        }
        return result.toList()
    }

    fun moveLayerClip(layer: Layer, newStartMs: Int, durationMs: Int): Layer {
        val len = (layer.endMs - layer.startMs).coerceAtLeast(100)
        val clampedStart = newStartMs.coerceIn(0, (durationMs - len).coerceAtLeast(0))
        val clampedEnd = (clampedStart + len).coerceAtMost(durationMs)
        return layer.copy(startMs = clampedStart, endMs = clampedEnd)
    }

    fun trimLayerStart(layer: Layer, newStartMs: Int, minDurationMs: Int = 100): Layer {
        val clampedStart = newStartMs.coerceIn(0, (layer.endMs - minDurationMs).coerceAtLeast(0))
        return layer.copy(startMs = clampedStart)
    }

    fun trimLayerEnd(layer: Layer, newEndMs: Int, compositionDurationMs: Int, minDurationMs: Int = 100): Layer {
        val clampedEnd = newEndMs.coerceIn(
            (layer.startMs + minDurationMs).coerceAtMost(compositionDurationMs),
            compositionDurationMs,
        )
        return layer.copy(endMs = clampedEnd)
    }
}
