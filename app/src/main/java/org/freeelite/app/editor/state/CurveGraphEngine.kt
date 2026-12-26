// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.editor.state

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import org.freeelite.app.editor.math.BezierEasingSolver
import org.freeelite.app.editor.math.HandleMirrorMode
import org.freeelite.app.editor.math.evaluateNormalized
import org.freeelite.app.editor.math.evaluateSlopeNormalized
import org.freeelite.app.editor.math.promoteToEditableBezier
import org.freeelite.app.editor.model.GraphMode
import org.freeelite.model.Ease
import org.freeelite.model.Key
import org.freeelite.model.Property

data class CurvePoint(val timeMs: Double, val value: Double)

data class CurveViewport(
    val minTimeMs: Double = -200.0,
    val maxTimeMs: Double = 2200.0,
    val minValue: Double = -0.2,
    val maxValue: Double = 1.6,
) {
    val timeSpanMs: Double get() = (maxTimeMs - minTimeMs).coerceAtLeast(10.0)
    val valueSpan: Double get() = (maxValue - minValue).coerceAtLeast(1e-3)

    fun timeToPx(timeMs: Double, widthPx: Float): Float =
        (((timeMs - minTimeMs) / timeSpanMs) * widthPx).toFloat()

    fun pxToTime(px: Float, widthPx: Float): Double {
        if (widthPx <= 0f) return minTimeMs
        return minTimeMs + (px / widthPx) * timeSpanMs
    }

    fun valueToPx(value: Double, heightPx: Float): Float {
        val norm = (value - minValue) / valueSpan
        return (heightPx - norm * heightPx).toFloat()
    }

    fun pxToValue(px: Float, heightPx: Float): Double {
        if (heightPx <= 0f) return minValue
        val norm = 1.0 - (px / heightPx)
        return minValue + norm * valueSpan
    }

    fun zoomAt(
        focalPxX: Float,
        focalPxY: Float,
        zoomX: Float,
        zoomY: Float,
        widthPx: Float,
        heightPx: Float,
        autoZoomHeight: Boolean,
    ): CurveViewport {
        val clampedZoomX = zoomX.coerceIn(0.5f, 2.0f)
        val clampedZoomY = zoomY.coerceIn(0.5f, 2.0f)
        val anchorTime = pxToTime(focalPxX, widthPx)
        val newTimeSpan = (timeSpanMs / clampedZoomX).coerceIn(50.0, 600_000.0)
        val ratioX = if (widthPx > 0f) (focalPxX / widthPx).toDouble() else 0.5
        val newMinT = anchorTime - ratioX * newTimeSpan
        val newMaxT = newMinT + newTimeSpan

        if (autoZoomHeight) {
            return copy(minTimeMs = newMinT, maxTimeMs = newMaxT)
        }

        val anchorVal = pxToValue(focalPxY, heightPx)
        val newValSpan = (valueSpan / clampedZoomY).coerceIn(0.05, 200_000.0)
        val ratioY = if (heightPx > 0f) (1.0 - focalPxY / heightPx) else 0.5
        val newMinV = anchorVal - ratioY * newValSpan
        val newMaxV = newMinV + newValSpan
        return CurveViewport(newMinT, newMaxT, newMinV, newMaxV)
    }

    fun panBy(
        dxPx: Float,
        dyPx: Float,
        widthPx: Float,
        heightPx: Float,
        autoZoomHeight: Boolean,
    ): CurveViewport {
        val dt = if (widthPx > 0f) -(dxPx / widthPx) * timeSpanMs else 0.0
        val dv = if (!autoZoomHeight && heightPx > 0f) (dyPx / heightPx) * valueSpan else 0.0
        return CurveViewport(
            minTimeMs = minTimeMs + dt,
            maxTimeMs = maxTimeMs + dt,
            minValue = minValue + dv,
            maxValue = maxValue + dv,
        )
    }
}

sealed interface CurveHitTarget {
    data class OutgoingHandle(val segmentStartKeyIndex: Int) : CurveHitTarget
    data class IncomingHandle(val segmentStartKeyIndex: Int) : CurveHitTarget
    data class KeyframeNode(val keyIndex: Int) : CurveHitTarget
    data object Playhead : CurveHitTarget
    data class SegmentBody(val segmentStartKeyIndex: Int) : CurveHitTarget
}

sealed interface SnapGuide {
    data class VerticalTime(val timeMs: Double, val label: String) : SnapGuide
    data class HorizontalValue(val value: Double, val label: String) : SnapGuide
}

data class SnapResult(
    val timeMs: Int,
    val value: Double,
    val guides: List<SnapGuide>,
)

data class HandleCoordinates(
    val segmentStartKeyIndex: Int,
    val outTimeMs: Double,
    val outValue: Double,
    val inTimeMs: Double,
    val inValue: Double,
    val isFlatSegment: Boolean,
)

object CurveGraphEngine {

    /**
     * Evaluates instantaneous property speed (units per second) at layer-relative [timeMs].
     */
    fun evaluateSpeedAt(keys: List<Key>, timeMs: Double): Double {
        if (keys.size < 2) return 0.0
        if (timeMs <= keys.first().timeMs || timeMs >= keys.last().timeMs) return 0.0
        val idx = keys.indexOfLast { it.timeMs <= timeMs }.coerceIn(0, keys.lastIndex - 1)
        val a = keys[idx]
        val b = keys[idx + 1]
        val dtMs = (b.timeMs - a.timeMs).toDouble()
        if (dtMs <= 0.0) return 0.0
        val dtSec = dtMs / 1000.0
        val dv = b.value - a.value
        val p = ((timeMs - a.timeMs) / dtMs).coerceIn(0.0, 1.0)
        return (dv / dtSec) * a.ease.evaluateSlopeNormalized(p)
    }

    /**
     * Samples curve polylines across all segments for either VALUE or SPEED mode.
     * Returns one list of points per segment (plus pre-first / post-last flat tails in VALUE mode).
     */
    fun sampleCurve(
        keys: List<Key>,
        mode: GraphMode,
        minTimeMs: Double,
        maxTimeMs: Double,
        stepsPerSegment: Int = 28,
    ): List<CurvePoint> {
        if (keys.isEmpty()) return emptyList()
        if (keys.size == 1) {
            val v = if (mode == GraphMode.VALUE) keys[0].value else 0.0
            return listOf(
                CurvePoint(min(minTimeMs, keys[0].timeMs.toDouble()), v),
                CurvePoint(max(maxTimeMs, keys[0].timeMs.toDouble()), v),
            )
        }

        val points = mutableListOf<CurvePoint>()
        val first = keys.first()
        val last = keys.last()
        val tailStart = min(minTimeMs, first.timeMs.toDouble() - 50.0)
        val tailEnd = max(maxTimeMs, last.timeMs.toDouble() + 50.0)

        if (tailStart < first.timeMs) {
            val startVal = if (mode == GraphMode.VALUE) first.value else 0.0
            points += CurvePoint(tailStart, startVal)
            points += CurvePoint(first.timeMs.toDouble(), startVal)
        }

        for (i in 0 until keys.lastIndex) {
            val a = keys[i]
            val b = keys[i + 1]
            val dtMs = (b.timeMs - a.timeMs).toDouble()
            if (dtMs <= 0.0) continue

            if (a.ease == Ease.Hold) {
                if (mode == GraphMode.VALUE) {
                    points += CurvePoint(a.timeMs.toDouble(), a.value)
                    points += CurvePoint(b.timeMs.toDouble(), a.value)
                    points += CurvePoint(b.timeMs.toDouble(), b.value)
                } else {
                    points += CurvePoint(a.timeMs.toDouble(), 0.0)
                    points += CurvePoint(b.timeMs.toDouble(), 0.0)
                }
                continue
            }

            val dv = b.value - a.value
            val dtSec = dtMs / 1000.0
            val steps = if (a.ease == Ease.Linear) 2 else stepsPerSegment
            for (s in 0..steps) {
                val p = s.toDouble() / steps
                val t = a.timeMs + p * dtMs
                val y = if (mode == GraphMode.VALUE) {
                    a.value + dv * a.ease.evaluateNormalized(p)
                } else {
                    (dv / dtSec) * a.ease.evaluateSlopeNormalized(p)
                }
                points += CurvePoint(t, y)
            }
        }

        if (tailEnd > last.timeMs) {
            val endVal = if (mode == GraphMode.VALUE) last.value else 0.0
            if (mode == GraphMode.SPEED) {
                points += CurvePoint(last.timeMs.toDouble(), 0.0)
            }
            points += CurvePoint(tailEnd, endVal)
        }

        return points
    }

    fun computeAutoValueBounds(
        keysList: List<List<Key>>,
        mode: GraphMode,
        visibleMinTimeMs: Double,
        visibleMaxTimeMs: Double,
        minSpanFloor: Double = 0.4,
    ): Pair<Double, Double> {
        var minV = Double.POSITIVE_INFINITY
        var maxV = Double.NEGATIVE_INFINITY

        for (keys in keysList) {
            val samples = sampleCurve(keys, mode, visibleMinTimeMs, visibleMaxTimeMs, stepsPerSegment = 24)
            for (pt in samples) {
                if (pt.timeMs in visibleMinTimeMs..visibleMaxTimeMs || keys.size <= 1) {
                    if (pt.value.isFinite()) {
                        minV = min(minV, pt.value)
                        maxV = max(maxV, pt.value)
                    }
                }
            }
            for (k in keys) {
                if (mode == GraphMode.VALUE && k.timeMs.toDouble() in visibleMinTimeMs..visibleMaxTimeMs) {
                    minV = min(minV, k.value)
                    maxV = max(maxV, k.value)
                }
            }
        }

        if (!minV.isFinite() || !maxV.isFinite()) {
            return -0.5 to 1.5
        }
        if (mode == GraphMode.SPEED) {
            minV = min(minV, 0.0)
            maxV = max(maxV, 0.0)
        }
        val rawSpan = maxV - minV
        val span = max(rawSpan, minSpanFloor)
        val center = (minV + maxV) * 0.5
        val paddedHalf = (span * 0.5) * 1.22
        return (center - paddedHalf) to (center + paddedHalf)
    }

    fun fitAll(
        keysList: List<List<Key>>,
        layerDurationMs: Int,
        mode: GraphMode,
        minSpanFloor: Double = 0.4,
    ): CurveViewport {
        val allKeys = keysList.flatten()
        val minT = min(0.0, (allKeys.minOfOrNull { it.timeMs } ?: 0).toDouble())
        val maxT = max(layerDurationMs.coerceAtLeast(300).toDouble(), (allKeys.maxOfOrNull { it.timeMs } ?: 1000).toDouble())
        val spanT = (maxT - minT).coerceAtLeast(250.0)
        val padT = spanT * 0.12
        val viewMinT = minT - padT
        val viewMaxT = maxT + padT
        val (minV, maxV) = computeAutoValueBounds(keysList, mode, viewMinT, viewMaxT, minSpanFloor)
        return CurveViewport(viewMinT, viewMaxT, minV, maxV)
    }

    fun fitSelection(
        keys: List<Key>,
        selectedKeyIndex: Int?,
        layerDurationMs: Int,
        mode: GraphMode,
        minSpanFloor: Double = 0.4,
    ): CurveViewport {
        if (selectedKeyIndex == null || selectedKeyIndex !in keys.indices || keys.size < 2) {
            return fitAll(listOf(keys), layerDurationMs, mode, minSpanFloor)
        }
        val fromIdx = (selectedKeyIndex - 1).coerceAtLeast(0)
        val toIdx = (selectedKeyIndex + 1).coerceAtMost(keys.lastIndex)
        val minT = keys[fromIdx].timeMs.toDouble()
        val maxT = keys[toIdx].timeMs.toDouble()
        val spanT = (maxT - minT).coerceAtLeast(200.0)
        val padT = spanT * 0.18
        val viewMinT = minT - padT
        val viewMaxT = maxT + padT
        val (minV, maxV) = computeAutoValueBounds(listOf(keys), mode, viewMinT, viewMaxT, minSpanFloor)
        return CurveViewport(viewMinT, viewMaxT, minV, maxV)
    }

    /**
     * Returns handle display coordinates for segment [segmentIdx -> segmentIdx + 1].
     */
    fun segmentHandles(keys: List<Key>, segmentIdx: Int, mode: GraphMode): HandleCoordinates? {
        if (segmentIdx < 0 || segmentIdx >= keys.lastIndex) return null
        val a = keys[segmentIdx]
        val b = keys[segmentIdx + 1]
        if (a.ease == Ease.Hold) return null
        val dtMs = (b.timeMs - a.timeMs).toDouble()
        if (dtMs <= 0.0) return null
        val bezier = a.ease.promoteToEditableBezier()
        val dv = b.value - a.value
        val outT = a.timeMs + bezier.x1 * dtMs
        val inT = a.timeMs + bezier.x2 * dtMs

        if (mode == GraphMode.VALUE) {
            val isFlat = abs(dv) < 1e-6
            return HandleCoordinates(
                segmentStartKeyIndex = segmentIdx,
                outTimeMs = outT,
                outValue = a.value + bezier.y1 * dv,
                inTimeMs = inT,
                inValue = a.value + bezier.y2 * dv,
                isFlatSegment = isFlat,
            )
        }

        // Speed mode: handles express outgoing/incoming instantaneous speeds
        val dtSec = dtMs / 1000.0
        val avgSpeed = dv / dtSec
        val slopeOut = if (bezier.x1 > 1e-4) (bezier.y1 / bezier.x1) else 0.0
        val slopeIn = if (1.0 - bezier.x2 > 1e-4) ((1.0 - bezier.y2) / (1.0 - bezier.x2)) else 0.0
        return HandleCoordinates(
            segmentStartKeyIndex = segmentIdx,
            outTimeMs = outT,
            outValue = avgSpeed * slopeOut,
            inTimeMs = inT,
            inValue = avgSpeed * slopeIn,
            isFlatSegment = abs(dv) < 1e-6,
        )
    }

    /**
     * Hit-tests Bezier handles (priority), keyframe nodes, playhead, and segments using a 48dp hit radius.
     */
    fun hitTest(
        tapX: Float,
        tapY: Float,
        keys: List<Key>,
        selectedKeyIndex: Int?,
        selectedSegmentIndex: Int?,
        playheadLayerMs: Double,
        viewport: CurveViewport,
        mode: GraphMode,
        widthPx: Float,
        heightPx: Float,
        hitRadiusPx: Float,
    ): CurveHitTarget? {
        // 1. Check Bezier handles of active key / active segment first
        val candidateSegments = buildSet {
            if (selectedSegmentIndex != null && selectedSegmentIndex in 0 until keys.lastIndex) {
                add(selectedSegmentIndex)
            }
            if (selectedKeyIndex != null) {
                if (selectedKeyIndex in 0 until keys.lastIndex) add(selectedKeyIndex)
                if (selectedKeyIndex - 1 in 0 until keys.lastIndex) add(selectedKeyIndex - 1)
            }
        }
        var bestHandleTarget: CurveHitTarget? = null
        var bestHandleDist = hitRadiusPx
        for (segIdx in candidateSegments) {
            val handles = segmentHandles(keys, segIdx, mode) ?: continue
            val outX = viewport.timeToPx(handles.outTimeMs, widthPx)
            val outY = viewport.valueToPx(handles.outValue, heightPx)
            val dOut = hypot((tapX - outX).toDouble(), (tapY - outY).toDouble()).toFloat()
            if (dOut <= bestHandleDist) {
                bestHandleDist = dOut
                bestHandleTarget = CurveHitTarget.OutgoingHandle(segIdx)
            }
            val inX = viewport.timeToPx(handles.inTimeMs, widthPx)
            val inY = viewport.valueToPx(handles.inValue, heightPx)
            val dIn = hypot((tapX - inX).toDouble(), (tapY - inY).toDouble()).toFloat()
            if (dIn <= bestHandleDist) {
                bestHandleDist = dIn
                bestHandleTarget = CurveHitTarget.IncomingHandle(segIdx)
            }
        }
        if (bestHandleTarget != null) return bestHandleTarget

        // 2. Check keyframe nodes
        var bestKeyIndex: Int? = null
        var bestKeyDist = hitRadiusPx
        keys.forEachIndexed { idx, key ->
            val kx = viewport.timeToPx(key.timeMs.toDouble(), widthPx)
            val ky = viewport.valueToPx(
                if (mode == GraphMode.VALUE) key.value else 0.0,
                heightPx,
            )
            val dist = hypot((tapX - kx).toDouble(), (tapY - ky).toDouble()).toFloat()
            if (dist <= bestKeyDist) {
                bestKeyDist = dist
                bestKeyIndex = idx
            }
        }
        if (bestKeyIndex != null) return CurveHitTarget.KeyframeNode(bestKeyIndex!!)

        // 3. Playhead scrubber near top band or close to playhead line
        val playX = viewport.timeToPx(playheadLayerMs, widthPx)
        if (abs(tapX - playX) <= hitRadiusPx * 0.65f && tapY <= hitRadiusPx * 1.4f) {
            return CurveHitTarget.Playhead
        }

        // 4. Segment body selection if near curve
        val tapTimeMs = viewport.pxToTime(tapX, widthPx)
        for (i in 0 until keys.lastIndex) {
            val a = keys[i]
            val b = keys[i + 1]
            if (tapTimeMs >= a.timeMs && tapTimeMs <= b.timeMs) {
                val p = ((tapTimeMs - a.timeMs) / (b.timeMs - a.timeMs).coerceAtLeast(1)).coerceIn(0.0, 1.0)
                val curveVal = if (mode == GraphMode.VALUE) {
                    a.value + (b.value - a.value) * a.ease.evaluateNormalized(p)
                } else {
                    evaluateSpeedAt(keys, tapTimeMs)
                }
                val curveY = viewport.valueToPx(curveVal, heightPx)
                if (abs(tapY - curveY) <= hitRadiusPx) {
                    return CurveHitTarget.SegmentBody(i)
                }
            }
        }

        return null
    }

    /**
     * Applies snapping for a dragged keyframe time and value against beats, playhead,
     * layer boundaries, adjacent keyframes, and common baselines.
     */
    fun snapKeyframeDrag(
        rawTimeMs: Double,
        rawValue: Double,
        keyIndex: Int,
        keys: List<Key>,
        playheadLayerMs: Double,
        beatLayerTimesMs: List<Int>,
        layerDurationMs: Int,
        defaultValue: Double,
        minVal: Double,
        maxVal: Double,
        viewport: CurveViewport,
        widthPx: Float,
        heightPx: Float,
        snapThresholdPx: Float,
        snapEnabled: Boolean,
    ): SnapResult {
        val minAllowedT = if (keyIndex > 0) keys[keyIndex - 1].timeMs + 1 else -600_000
        val maxAllowedT = if (keyIndex < keys.lastIndex) keys[keyIndex + 1].timeMs - 1 else 600_000
        var finalTime = rawTimeMs.toInt().coerceIn(minAllowedT, maxAllowedT)
        var finalVal = rawValue.coerceIn(minVal, maxVal)
        val guides = mutableListOf<SnapGuide>()

        if (!snapEnabled || widthPx <= 0f || heightPx <= 0f) {
            return SnapResult(finalTime, finalVal, emptyList())
        }

        // Time snap candidates
        val timeCandidates = mutableListOf<Pair<Double, String>>()
        timeCandidates += playheadLayerMs to "Playhead"
        timeCandidates += 0.0 to "Start"
        timeCandidates += layerDurationMs.toDouble() to "End"
        beatLayerTimesMs.forEachIndexed { beatIdx, beatT ->
            timeCandidates += beatT.toDouble() to "Beat ${beatIdx + 1}"
        }
        keys.forEachIndexed { idx, k ->
            if (idx != keyIndex) timeCandidates += k.timeMs.toDouble() to "Key"
        }

        val rawX = viewport.timeToPx(rawTimeMs, widthPx)
        var bestTimeDiffPx = snapThresholdPx
        var bestTimeSnap: Pair<Double, String>? = null
        for ((candT, label) in timeCandidates) {
            val candInt = candT.toInt()
            if (candInt < minAllowedT || candInt > maxAllowedT) continue
            val candX = viewport.timeToPx(candT, widthPx)
            val dPx = abs(rawX - candX)
            if (dPx <= bestTimeDiffPx) {
                bestTimeDiffPx = dPx
                bestTimeSnap = candT to label
            }
        }
        if (bestTimeSnap != null) {
            finalTime = bestTimeSnap.first.toInt().coerceIn(minAllowedT, maxAllowedT)
            guides += SnapGuide.VerticalTime(finalTime.toDouble(), bestTimeSnap.second)
        }

        // Value snap candidates
        val valueCandidates = mutableListOf<Pair<Double, String>>()
        valueCandidates += defaultValue to "Default"
        if (0.0 in minVal..maxVal) valueCandidates += 0.0 to "0"
        if (1.0 in minVal..maxVal) valueCandidates += 1.0 to "1"
        keys.forEachIndexed { idx, k ->
            if (idx != keyIndex) valueCandidates += k.value to "Key val"
        }

        val rawY = viewport.valueToPx(rawValue, heightPx)
        var bestValDiffPx = snapThresholdPx
        var bestValSnap: Pair<Double, String>? = null
        for ((candV, label) in valueCandidates) {
            val candY = viewport.valueToPx(candV, heightPx)
            val dPx = abs(rawY - candY)
            if (dPx <= bestValDiffPx) {
                bestValDiffPx = dPx
                bestValSnap = candV to label
            }
        }
        if (bestValSnap != null) {
            finalVal = bestValSnap.first.coerceIn(minVal, maxVal)
            guides += SnapGuide.HorizontalValue(finalVal, bestValSnap.second)
        }

        return SnapResult(finalTime, finalVal, guides)
    }

    /**
     * Updates a Bezier handle position during drag, honoring Value vs Speed mode and
     * optional handle mirroring (`ALIGNED`, `MIRRORED`, `FREE`) across adjacent segments.
     */
    fun updateBezierHandle(
        keys: List<Key>,
        segmentIdx: Int,
        isOutgoingHandle: Boolean,
        dragTimeMs: Double,
        dragValue: Double,
        mode: GraphMode,
        mirrorMode: HandleMirrorMode,
        viewport: CurveViewport,
        widthPx: Float,
        heightPx: Float,
    ): List<Key> {
        if (segmentIdx !in 0 until keys.lastIndex) return keys
        val a = keys[segmentIdx]
        val b = keys[segmentIdx + 1]
        val dtMs = (b.timeMs - a.timeMs).toDouble()
        if (dtMs <= 0.0) return keys
        val dv = b.value - a.value
        val cur = a.ease.promoteToEditableBezier()

        val updatedSegmentBezier = if (mode == GraphMode.VALUE) {
            if (isOutgoingHandle) {
                val nx1 = ((dragTimeMs - a.timeMs) / dtMs).coerceIn(0.0, 1.0)
                val ny1 = if (abs(dv) > 1e-6) ((dragValue - a.value) / dv).coerceIn(-10.0, 10.0) else cur.y1
                cur.copy(x1 = nx1, y1 = ny1)
            } else {
                val nx2 = ((dragTimeMs - a.timeMs) / dtMs).coerceIn(0.0, 1.0)
                val ny2 = if (abs(dv) > 1e-6) ((dragValue - a.value) / dv).coerceIn(-10.0, 10.0) else cur.y2
                cur.copy(x2 = nx2, y2 = ny2)
            }
        } else {
            val dtSec = dtMs / 1000.0
            val avgSpeed = dv / dtSec
            if (isOutgoingHandle) {
                val nx1 = ((dragTimeMs - a.timeMs) / dtMs).coerceIn(0.04, 1.0)
                val ny1 = if (abs(avgSpeed) > 1e-6) {
                    ((dragValue / avgSpeed) * nx1).coerceIn(-10.0, 10.0)
                } else {
                    0.0
                }
                cur.copy(x1 = nx1, y1 = ny1)
            } else {
                val nx2 = ((dragTimeMs - a.timeMs) / dtMs).coerceIn(0.0, 0.96)
                val invX = (1.0 - nx2).coerceAtLeast(0.04)
                val ny2 = if (abs(avgSpeed) > 1e-6) {
                    (1.0 - (dragValue / avgSpeed) * invX).coerceIn(-10.0, 10.0)
                } else {
                    1.0
                }
                cur.copy(x2 = nx2, y2 = ny2)
            }
        }

        val mutableKeys = keys.toMutableList()
        mutableKeys[segmentIdx] = a.copy(ease = updatedSegmentBezier)

        if (mirrorMode == HandleMirrorMode.FREE || widthPx <= 0f || heightPx <= 0f) {
            return mutableKeys
        }

        // Mirror across shared keyframe node
        if (isOutgoingHandle && segmentIdx - 1 >= 0) {
            // Shared key is `a` (index = segmentIdx); mirror onto incoming handle of segment (segmentIdx - 1)
            val prev = mutableKeys[segmentIdx - 1]
            if (prev.ease != Ease.Hold) {
                val prevDt = (a.timeMs - prev.timeMs).toDouble()
                val prevDv = a.value - prev.value
                val prevBez = prev.ease.promoteToEditableBezier()
                if (prevDt > 0.0) {
                    val outPxX = viewport.timeToPx(a.timeMs + updatedSegmentBezier.x1 * dtMs, widthPx)
                    val outPxY = viewport.valueToPx(
                        if (mode == GraphMode.VALUE) a.value + updatedSegmentBezier.y1 * dv else dragValue,
                        heightPx,
                    )
                    val pivotPxX = viewport.timeToPx(a.timeMs.toDouble(), widthPx)
                    val pivotPxY = viewport.valueToPx(if (mode == GraphMode.VALUE) a.value else 0.0, heightPx)
                    val vecX = outPxX - pivotPxX
                    val vecY = outPxY - pivotPxY
                    val outLen = hypot(vecX.toDouble(), vecY.toDouble())
                    if (outLen > 2.0) {
                        val curInPxX = viewport.timeToPx(prev.timeMs + prevBez.x2 * prevDt, widthPx)
                        val curInPxY = viewport.valueToPx(
                            if (mode == GraphMode.VALUE) prev.value + prevBez.y2 * prevDv else 0.0,
                            heightPx,
                        )
                        val curInLen = hypot((curInPxX - pivotPxX).toDouble(), (curInPxY - pivotPxY).toDouble())
                            .coerceAtLeast(18.0)
                        val targetLen = if (mirrorMode == HandleMirrorMode.MIRRORED) outLen else curInLen
                        val angle = atan2(vecY.toDouble(), vecX.toDouble()) + kotlin.math.PI
                        val mirroredPxX = pivotPxX + (cos(angle) * targetLen).toFloat()
                        val mirroredPxY = pivotPxY + (sin(angle) * targetLen).toFloat()
                        val mirTime = viewport.pxToTime(mirroredPxX, widthPx)
                        val mirVal = viewport.pxToValue(mirroredPxY, heightPx)
                        val newX2 = ((mirTime - prev.timeMs) / prevDt).coerceIn(0.0, 1.0)
                        val newY2 = if (mode == GraphMode.VALUE) {
                            if (abs(prevDv) > 1e-6) ((mirVal - prev.value) / prevDv).coerceIn(-10.0, 10.0) else prevBez.y2
                        } else {
                            val avgPrev = prevDv / (prevDt / 1000.0)
                            val inv = (1.0 - newX2).coerceAtLeast(0.04)
                            if (abs(avgPrev) > 1e-6) (1.0 - (mirVal / avgPrev) * inv).coerceIn(-10.0, 10.0) else prevBez.y2
                        }
                        mutableKeys[segmentIdx - 1] = prev.copy(ease = prevBez.copy(x2 = newX2, y2 = newY2))
                    }
                }
            }
        } else if (!isOutgoingHandle && segmentIdx + 1 < mutableKeys.lastIndex) {
            // Shared key is `b` (index = segmentIdx + 1); mirror onto outgoing handle of segment (segmentIdx + 1)
            val nextSegIdx = segmentIdx + 1
            val c = mutableKeys[nextSegIdx + 1]
            if (b.ease != Ease.Hold) {
                val nextDt = (c.timeMs - b.timeMs).toDouble()
                val nextDv = c.value - b.value
                val nextBez = b.ease.promoteToEditableBezier()
                if (nextDt > 0.0) {
                    val inPxX = viewport.timeToPx(a.timeMs + updatedSegmentBezier.x2 * dtMs, widthPx)
                    val inPxY = viewport.valueToPx(
                        if (mode == GraphMode.VALUE) a.value + updatedSegmentBezier.y2 * dv else dragValue,
                        heightPx,
                    )
                    val pivotPxX = viewport.timeToPx(b.timeMs.toDouble(), widthPx)
                    val pivotPxY = viewport.valueToPx(if (mode == GraphMode.VALUE) b.value else 0.0, heightPx)
                    val vecX = inPxX - pivotPxX
                    val vecY = inPxY - pivotPxY
                    val inLen = hypot(vecX.toDouble(), vecY.toDouble())
                    if (inLen > 2.0) {
                        val curOutPxX = viewport.timeToPx(b.timeMs + nextBez.x1 * nextDt, widthPx)
                        val curOutPxY = viewport.valueToPx(
                            if (mode == GraphMode.VALUE) b.value + nextBez.y1 * nextDv else 0.0,
                            heightPx,
                        )
                        val curOutLen = hypot((curOutPxX - pivotPxX).toDouble(), (curOutPxY - pivotPxY).toDouble())
                            .coerceAtLeast(18.0)
                        val targetLen = if (mirrorMode == HandleMirrorMode.MIRRORED) inLen else curOutLen
                        val angle = atan2(vecY.toDouble(), vecX.toDouble()) + kotlin.math.PI
                        val mirroredPxX = pivotPxX + (cos(angle) * targetLen).toFloat()
                        val mirroredPxY = pivotPxY + (sin(angle) * targetLen).toFloat()
                        val mirTime = viewport.pxToTime(mirroredPxX, widthPx)
                        val mirVal = viewport.pxToValue(mirroredPxY, heightPx)
                        val newX1 = ((mirTime - b.timeMs) / nextDt).coerceIn(0.0, 1.0)
                        val newY1 = if (mode == GraphMode.VALUE) {
                            if (abs(nextDv) > 1e-6) ((mirVal - b.value) / nextDv).coerceIn(-10.0, 10.0) else nextBez.y1
                        } else {
                            val avgNext = nextDv / (nextDt / 1000.0)
                            if (abs(avgNext) > 1e-6) ((mirVal / avgNext) * newX1.coerceAtLeast(0.04)).coerceIn(-10.0, 10.0) else nextBez.y1
                        }
                        mutableKeys[nextSegIdx] = b.copy(ease = nextBez.copy(x1 = newX1, y1 = newY1))
                    }
                }
            }
        }

        return mutableKeys
    }

    fun applyEaseToKeyOrSegment(
        keys: List<Key>,
        selectedKeyIndex: Int?,
        selectedSegmentIndex: Int?,
        ease: Ease,
    ): List<Key> {
        val targetIdx = when {
            selectedSegmentIndex != null && selectedSegmentIndex in 0 until keys.lastIndex -> selectedSegmentIndex
            selectedKeyIndex != null && selectedKeyIndex in 0 until keys.lastIndex -> selectedKeyIndex
            selectedKeyIndex != null && selectedKeyIndex == keys.lastIndex && keys.size >= 2 -> selectedKeyIndex - 1
            else -> return keys
        }
        return keys.mapIndexed { idx, key ->
            if (idx == targetIdx) key.copy(ease = ease) else key
        }
    }

    fun upsertKeyframe(
        property: Property,
        layerRelativeTimeMs: Int,
        value: Double,
        ease: Ease = Ease.Linear,
    ): Property.Animated {
        val clampedT = layerRelativeTimeMs.coerceIn(-600_000, 600_000)
        return when (property) {
            is Property.Constant -> Property.Animated(listOf(Key(clampedT, value, ease)))
            is Property.Animated -> {
                val existingIdx = property.keys.indexOfFirst { it.timeMs == clampedT }
                val updated = if (existingIdx >= 0) {
                    property.keys.mapIndexed { i, k ->
                        if (i == existingIdx) k.copy(value = value) else k
                    }
                } else {
                    (property.keys + Key(clampedT, value, ease)).sortedBy { it.timeMs }
                }
                Property.Animated(updated)
            }
        }
    }

    fun removeKeyframeAt(property: Property, keyIndex: Int): Property {
        if (property !is Property.Animated || keyIndex !in property.keys.indices) return property
        if (property.keys.size <= 1) {
            return Property.Constant(property.keys[0].value)
        }
        return Property.Animated(property.keys.filterIndexed { idx, _ -> idx != keyIndex })
    }
}
