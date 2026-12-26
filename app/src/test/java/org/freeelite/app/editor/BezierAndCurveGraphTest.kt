// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.editor

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.freeelite.app.editor.math.BezierEasingSolver
import org.freeelite.app.editor.math.EasingPresets
import org.freeelite.app.editor.math.HandleMirrorMode
import org.freeelite.app.editor.math.evaluateSlopeNormalized
import org.freeelite.app.editor.model.GraphMode
import org.freeelite.app.editor.state.CurveGraphEngine
import org.freeelite.app.editor.state.CurveHitTarget
import org.freeelite.app.editor.state.CurveViewport
import org.freeelite.app.editor.state.SnapGuide
import org.freeelite.model.Ease
import org.freeelite.model.Key

class BezierAndCurveGraphTest {

    @Test
    fun solverMatchesCoreModelEaseApplyWithinTolerance() {
        val curves = listOf(
            EasingPresets.easyEase.ease as Ease.Bezier,
            EasingPresets.easeIn.ease as Ease.Bezier,
            EasingPresets.easeOut.ease as Ease.Bezier,
            EasingPresets.snapPunch.ease as Ease.Bezier,
            EasingPresets.overshoot.ease as Ease.Bezier,
        )
        for (ease in curves) {
            val solver = BezierEasingSolver(ease.x1, ease.y1, ease.x2, ease.y2)
            for (step in 0..20) {
                val p = step / 20.0
                val expected = ease.apply(p)
                val actual = solver.solveY(p)
                assertTrue(
                    abs(expected - actual) < 1e-3,
                    "Mismatch at p=$p for $ease: expected=$expected actual=$actual",
                )
            }
        }
    }

    @Test
    fun speedSlopeIsZeroAtEasyEaseEndpointsAndFiniteAtVerticalTangents() {
        val easyEase = EasingPresets.easyEase.ease as Ease.Bezier
        assertTrue(abs(easyEase.evaluateSlopeNormalized(0.0)) < 1e-4)
        assertTrue(abs(easyEase.evaluateSlopeNormalized(1.0)) < 1e-4)
        assertTrue(easyEase.evaluateSlopeNormalized(0.5) > 1.2)

        val steep = BezierEasingSolver(0.0, 1.0, 0.0, 1.0)
        for (i in 0..10) {
            val slope = steep.solveSlope(i / 10.0)
            assertTrue(slope.isFinite(), "Slope must remain finite at p=${i / 10.0}")
        }
    }

    @Test
    fun autoValueBoundsIncludesBezierOvershoot() {
        val keys = listOf(
            Key(0, 0.0, Ease.Bezier(0.34, 1.56, 0.64, 1.0)),
            Key(500, 1.0, Ease.Linear),
        )
        val (minV, maxV) = CurveGraphEngine.computeAutoValueBounds(
            keysList = listOf(keys),
            mode = GraphMode.VALUE,
            visibleMinTimeMs = 0.0,
            visibleMaxTimeMs = 500.0,
        )
        assertTrue(maxV > 1.08, "Auto bounds must expand to cover overshoot peak, got maxV=$maxV")
        assertTrue(minV < 0.0)
    }

    @Test
    fun hitTestPrioritizes48dpHandleOverKeyframeAndFindsNodes() {
        val keys = listOf(
            Key(0, 0.0, Ease.Bezier(0.35, 0.0, 0.65, 1.0)),
            Key(1000, 1.0, Ease.Linear),
        )
        val vp = CurveViewport(-100.0, 1100.0, -0.2, 1.2)
        val w = 1000f
        val h = 400f
        val handles = CurveGraphEngine.segmentHandles(keys, 0, GraphMode.VALUE)!!
        val outX = vp.timeToPx(handles.outTimeMs, w)
        val outY = vp.valueToPx(handles.outValue, h)

        val handleHit = CurveGraphEngine.hitTest(
            tapX = outX + 12f,
            tapY = outY - 10f,
            keys = keys,
            selectedKeyIndex = 0,
            selectedSegmentIndex = 0,
            playheadLayerMs = 500.0,
            viewport = vp,
            mode = GraphMode.VALUE,
            widthPx = w,
            heightPx = h,
            hitRadiusPx = 48f,
        )
        assertIs<CurveHitTarget.OutgoingHandle>(handleHit)
        assertEquals(0, handleHit.segmentStartKeyIndex)

        val k1X = vp.timeToPx(1000.0, w)
        val k1Y = vp.valueToPx(1.0, h)
        val nodeHit = CurveGraphEngine.hitTest(
            tapX = k1X - 10f,
            tapY = k1Y + 8f,
            keys = keys,
            selectedKeyIndex = 0,
            selectedSegmentIndex = 0,
            playheadLayerMs = 500.0,
            viewport = vp,
            mode = GraphMode.VALUE,
            widthPx = w,
            heightPx = h,
            hitRadiusPx = 48f,
        )
        assertIs<CurveHitTarget.KeyframeNode>(nodeHit)
        assertEquals(1, nodeHit.keyIndex)
    }

    @Test
    fun snapKeyframeDragSnapsToBeatAndMaintainsKeyOrder() {
        val keys = listOf(
            Key(0, 1.0, Ease.Linear),
            Key(520, 1.2, Ease.Linear),
            Key(1000, 1.0, Ease.Linear),
        )
        val vp = CurveViewport(0.0, 1200.0, 0.5, 1.5)
        val snap = CurveGraphEngine.snapKeyframeDrag(
            rawTimeMs = 492.0,
            rawValue = 1.01,
            keyIndex = 1,
            keys = keys,
            playheadLayerMs = 100.0,
            beatLayerTimesMs = listOf(0, 500, 1000),
            layerDurationMs = 1200,
            defaultValue = 1.0,
            minVal = 0.0,
            maxVal = 10.0,
            viewport = vp,
            widthPx = 1000f,
            heightPx = 400f,
            snapThresholdPx = 24f,
            snapEnabled = true,
        )
        assertEquals(500, snap.timeMs)
        assertEquals(1.0, snap.value, 1e-6)
        assertTrue(snap.guides.any { it is SnapGuide.VerticalTime })
        assertTrue(snap.guides.any { it is SnapGuide.HorizontalValue })
    }

    @Test
    fun alignedHandleMirroringUpdatesAdjacentSegmentSmoothly() {
        val keys = listOf(
            Key(0, 0.0, Ease.Bezier(0.2, 0.0, 0.8, 0.8)),
            Key(500, 1.0, Ease.Bezier(0.2, 0.2, 0.8, 1.0)),
            Key(1000, 2.0, Ease.Linear),
        )
        val vp = CurveViewport(0.0, 1000.0, 0.0, 2.0)
        val updated = CurveGraphEngine.updateBezierHandle(
            keys = keys,
            segmentIdx = 1,
            isOutgoingHandle = true,
            dragTimeMs = 680.0,
            dragValue = 1.65,
            mode = GraphMode.VALUE,
            mirrorMode = HandleMirrorMode.ALIGNED,
            viewport = vp,
            widthPx = 1000f,
            heightPx = 500f,
        )
        val seg0Ease = assertIs<Ease.Bezier>(updated[0].ease)
        val seg1Ease = assertIs<Ease.Bezier>(updated[1].ease)
        assertTrue(seg1Ease.y1 > 0.5)
        // Incoming handle on segment 0 mirrors opposite to outgoing handle going upward -> y2 should adjust upward below 1.0
        assertTrue(seg0Ease.y2 != 0.8 || seg0Ease.x2 != 0.8)
    }
}
