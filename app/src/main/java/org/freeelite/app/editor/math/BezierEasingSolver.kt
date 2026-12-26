// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.editor.math

import kotlin.math.abs
import org.freeelite.model.Ease

/**
 * Cubic-Bezier easing evaluator and derivative solver for Value and Speed graphs.
 *
 * Uses a 11-sample lookup table combined with Newton-Raphson refinement and binary
 * subdivision fallback, keeping curve evaluation and velocity graphs smooth and
 * deterministic on 60-120fps Canvas redraws.
 */
class BezierEasingSolver(
    val x1: Double,
    val y1: Double,
    val x2: Double,
    val y2: Double,
) {
    private val sampleValues = DoubleArray(SPLINE_TABLE_SIZE) { i ->
        calcBezier(i * SAMPLE_STEP_SIZE, x1, x2)
    }

    private val isLinear = (x1 == y1 && x2 == y2)

    fun solveY(x: Double): Double {
        if (x <= 0.0) return 0.0
        if (x >= 1.0) return 1.0
        if (isLinear) return x
        val t = solveTForX(x)
        return calcBezier(t, y1, y2)
    }

    /**
     * Returns normalized slope dy/dx at normalized progress x in [0, 1].
     * Used by the Speed Graph to calculate instantaneous velocity (dv/dt).
     */
    fun solveSlope(x: Double): Double {
        val clampedX = x.coerceIn(0.0, 1.0)
        if (isLinear) return 1.0
        val t = solveTForX(clampedX)
        val dx = getSlope(t, x1, x2)
        val dy = getSlope(t, y1, y2)
        return if (abs(dx) < MIN_DERIVATIVE) {
            if (dy == 0.0) 0.0 else (dy / MIN_DERIVATIVE).coerceIn(-MAX_SLOPE, MAX_SLOPE)
        } else {
            (dy / dx).coerceIn(-MAX_SLOPE, MAX_SLOPE)
        }
    }

    private fun solveTForX(x: Double): Double {
        var intervalStart = 0.0
        var currentSample = 1
        val lastSample = SPLINE_TABLE_SIZE - 1

        while (currentSample != lastSample && sampleValues[currentSample] <= x) {
            intervalStart += SAMPLE_STEP_SIZE
            currentSample++
        }
        currentSample--

        val dist = (x - sampleValues[currentSample]) /
            (sampleValues[currentSample + 1] - sampleValues[currentSample]).coerceAtLeast(1e-12)
        val guessForT = intervalStart + dist * SAMPLE_STEP_SIZE
        val initialSlope = getSlope(guessForT, x1, x2)

        return when {
            initialSlope >= NEWTON_MIN_SLOPE -> newtonRaphsonIterate(x, guessForT)
            initialSlope == 0.0 -> guessForT
            else -> binarySubdivide(x, intervalStart, intervalStart + SAMPLE_STEP_SIZE)
        }
    }

    private fun newtonRaphsonIterate(x: Double, guessT: Double): Double {
        var t = guessT
        repeat(NEWTON_ITERATIONS) {
            val currentSlope = getSlope(t, x1, x2)
            if (abs(currentSlope) < 1e-12) return t
            val currentX = calcBezier(t, x1, x2) - x
            t -= currentX / currentSlope
        }
        return t.coerceIn(0.0, 1.0)
    }

    private fun binarySubdivide(x: Double, startA: Double, startB: Double): Double {
        var a = startA
        var b = startB
        var currentT = a
        var i = 0
        while (i < SUBDIVISION_MAX_ITERATIONS) {
            currentT = a + (b - a) * 0.5
            val currentX = calcBezier(currentT, x1, x2) - x
            if (currentX > 0.0) {
                b = currentT
            } else {
                a = currentT
            }
            if (abs(currentX) <= SUBDIVISION_PRECISION) break
            i++
        }
        return currentT
    }

    companion object {
        private const val SPLINE_TABLE_SIZE = 11
        private const val SAMPLE_STEP_SIZE = 1.0 / (SPLINE_TABLE_SIZE - 1)
        private const val NEWTON_ITERATIONS = 4
        private const val NEWTON_MIN_SLOPE = 0.001
        private const val SUBDIVISION_PRECISION = 1e-7
        private const val SUBDIVISION_MAX_ITERATIONS = 16
        private const val MIN_DERIVATIVE = 1e-4
        private const val MAX_SLOPE = 40.0

        private fun a(a1: Double, a2: Double) = 1.0 - 3.0 * a2 + 3.0 * a1
        private fun b(a1: Double, a2: Double) = 3.0 * a2 - 6.0 * a1
        private fun c(a1: Double) = 3.0 * a1

        fun calcBezier(t: Double, a1: Double, a2: Double): Double =
            ((a(a1, a2) * t + b(a1, a2)) * t + c(a1)) * t

        fun getSlope(t: Double, a1: Double, a2: Double): Double =
            3.0 * a(a1, a2) * t * t + 2.0 * b(a1, a2) * t + c(a1)

        fun forEase(ease: Ease): BezierEasingSolver? = when (ease) {
            Ease.Linear -> BezierEasingSolver(0.0, 0.0, 1.0, 1.0)
            Ease.Hold -> null
            is Ease.Bezier -> BezierEasingSolver(ease.x1, ease.y1, ease.x2, ease.y2)
        }
    }
}

fun Ease.evaluateNormalized(p: Double): Double = when (this) {
    Ease.Linear -> p.coerceIn(0.0, 1.0)
    Ease.Hold -> if (p >= 1.0) 1.0 else 0.0
    is Ease.Bezier -> BezierEasingSolver(x1, y1, x2, y2).solveY(p)
}

fun Ease.evaluateSlopeNormalized(p: Double): Double = when (this) {
    Ease.Linear -> 1.0
    Ease.Hold -> 0.0
    is Ease.Bezier -> BezierEasingSolver(x1, y1, x2, y2).solveSlope(p)
}
