// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.editor.math

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import org.freeelite.model.Ease

data class EasingPreset(
    val id: String,
    val label: String,
    val shortLabel: String,
    val ease: Ease,
)

enum class HandleMirrorMode(val label: String) {
    ALIGNED("Aligned"),
    MIRRORED("Mirrored"),
    FREE("Free"),
}

object EasingPresets {
    val hold = EasingPreset("hold", "Hold", "Hold", Ease.Hold)
    val linear = EasingPreset("linear", "Linear", "Linear", Ease.Linear)
    // After Effects Easy Ease: 0 speed / 33.33% influence
    val easyEase = EasingPreset(
        id = "easy_ease",
        label = "Easy Ease",
        shortLabel = "Easy Ease",
        ease = Ease.Bezier(0.3333, 0.0, 0.6667, 1.0),
    )
    val easeIn = EasingPreset(
        id = "ease_in",
        label = "Ease In",
        shortLabel = "Ease In",
        ease = Ease.Bezier(0.42, 0.0, 1.0, 1.0),
    )
    val easeOut = EasingPreset(
        id = "ease_out",
        label = "Ease Out",
        shortLabel = "Ease Out",
        ease = Ease.Bezier(0.0, 0.0, 0.58, 1.0),
    )
    val easeInOut = EasingPreset(
        id = "ease_in_out",
        label = "Ease In-Out",
        shortLabel = "In-Out",
        ease = Ease.Bezier(0.42, 0.0, 0.58, 1.0),
    )
    val snapPunch = EasingPreset(
        id = "snap_punch",
        label = "Snap Punch",
        shortLabel = "Snap",
        ease = Ease.Bezier(0.2, 0.8, 0.2, 1.0),
    )
    val overshoot = EasingPreset(
        id = "overshoot",
        label = "Back Out",
        shortLabel = "Overshoot",
        ease = Ease.Bezier(0.34, 1.56, 0.64, 1.0),
    )

    val chipStripPresets = listOf(
        hold,
        linear,
        easyEase,
        easeIn,
        easeOut,
        easeInOut,
        snapPunch,
        overshoot,
    )

    fun matchPreset(ease: Ease): EasingPreset? = chipStripPresets.firstOrNull { preset ->
        when {
            preset.ease == ease -> true
            preset.ease is Ease.Bezier && ease is Ease.Bezier -> {
                kotlin.math.abs(preset.ease.x1 - ease.x1) < 0.005 &&
                    kotlin.math.abs(preset.ease.y1 - ease.y1) < 0.005 &&
                    kotlin.math.abs(preset.ease.x2 - ease.x2) < 0.005 &&
                    kotlin.math.abs(preset.ease.y2 - ease.y2) < 0.005
            }
            else -> false
        }
    }

    /** Normalized algebraic easing previews (following classic Penner / d3-ease equations). */
    fun backOut(t: Double, overshootAmount: Double = 1.70158): Double {
        val u = t.coerceIn(0.0, 1.0) - 1.0
        return 1.0 + (overshootAmount + 1.0) * u * u * u + overshootAmount * u * u
    }

    fun elasticOut(t: Double): Double {
        val p = t.coerceIn(0.0, 1.0)
        if (p == 0.0 || p == 1.0) return p
        val c4 = (2.0 * PI) / 3.0
        return 2.0.pow(-10.0 * p) * sin((p * 10.0 - 0.75) * c4) + 1.0
    }

    fun bounceOut(t: Double): Double {
        var x = t.coerceIn(0.0, 1.0)
        val n1 = 7.5625
        val d1 = 2.75
        return when {
            x < 1.0 / d1 -> n1 * x * x
            x < 2.0 / d1 -> {
                x -= 1.5 / d1
                n1 * x * x + 0.75
            }
            x < 2.5 / d1 -> {
                x -= 2.25 / d1
                n1 * x * x + 0.9375
            }
            else -> {
                x -= 2.625 / d1
                n1 * x * x + 0.984375
            }
        }
    }

    fun quadInOut(t: Double): Double {
        val x = t.coerceIn(0.0, 1.0)
        return if (x < 0.5) 2.0 * x * x else 1.0 - (-2.0 * x + 2.0).pow(2.0) / 2.0
    }

    fun sineInOut(t: Double): Double = -(cos(PI * t.coerceIn(0.0, 1.0)) - 1.0) / 2.0
}

fun Ease.toDisplayLabel(): String = EasingPresets.matchPreset(this)?.shortLabel ?: when (this) {
    Ease.Linear -> "Linear"
    Ease.Hold -> "Hold"
    is Ease.Bezier -> "Bezier"
}

fun Ease.promoteToEditableBezier(): Ease.Bezier = when (this) {
    is Ease.Bezier -> this
    Ease.Linear -> Ease.Bezier(0.3333, 0.3333, 0.6667, 0.6667)
    Ease.Hold -> Ease.Bezier(0.3333, 0.0, 0.6667, 1.0)
}
