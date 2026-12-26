// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.editor.math

import org.freeelite.model.Ease
import org.freeelite.model.Key
import org.freeelite.model.Layer
import org.freeelite.model.Property

data class MotionPresetItem(
    val id: String,
    val label: String,
    val tag: String,
)

object MotionPresets {
    val all = listOf(
        MotionPresetItem("none", "None", "Reset"),
        MotionPresetItem("zoom_in", "Zoom In", "In"),
        MotionPresetItem("zoom_out", "Beat Zoom", "In"),
        MotionPresetItem("slide_left", "Slide Left", "In"),
        MotionPresetItem("slide_up", "Slide Up", "In"),
        MotionPresetItem("pop_bounce", "Pop Bounce", "In"),
        MotionPresetItem("tilt_spin", "Tilt Swing", "Combo"),
        MotionPresetItem("fade_in", "Fade Smooth", "In"),
    )

    fun applyToLayer(layer: Layer, presetId: String): Layer {
        val dur = (layer.endMs - layer.startMs).coerceAtLeast(200)
        val inDur = (dur * 0.45).toInt().coerceIn(200, 700).coerceAtMost(dur)
        val snapEase = Ease.Bezier(0.2, 0.8, 0.2, 1.0)
        val smoothEase = Ease.Bezier(0.3333, 0.0, 0.6667, 1.0)
        val overshootEase = Ease.Bezier(0.34, 1.56, 0.64, 1.0)

        return when (presetId) {
            "none" -> layer.copy(
                x = Property.Constant(0.0),
                y = Property.Constant(0.0),
                scale = Property.Constant(1.0),
                rotation = Property.Constant(0.0),
                opacity = Property.Constant(1.0),
            )
            "zoom_in" -> layer.copy(
                x = Property.Constant(0.0),
                y = Property.Constant(0.0),
                rotation = Property.Constant(0.0),
                opacity = Property.Constant(1.0),
                scale = Property.Animated(
                    listOf(
                        Key(0, 1.0, smoothEase),
                        Key(dur, 1.24, Ease.Linear),
                    ),
                ),
            )
            "zoom_out" -> layer.copy(
                x = Property.Constant(0.0),
                y = Property.Constant(0.0),
                rotation = Property.Constant(0.0),
                opacity = Property.Constant(1.0),
                scale = Property.Animated(
                    listOf(
                        Key(0, 1.32, snapEase),
                        Key(inDur, 1.0, Ease.Linear),
                    ),
                ),
            )
            "slide_left" -> layer.copy(
                y = Property.Constant(0.0),
                scale = Property.Constant(1.05),
                rotation = Property.Constant(0.0),
                opacity = Property.Constant(1.0),
                x = Property.Animated(
                    listOf(
                        Key(0, 820.0, snapEase),
                        Key(inDur, 0.0, Ease.Linear),
                    ),
                ),
            )
            "slide_up" -> layer.copy(
                x = Property.Constant(0.0),
                scale = Property.Constant(1.05),
                rotation = Property.Constant(0.0),
                opacity = Property.Constant(1.0),
                y = Property.Animated(
                    listOf(
                        Key(0, 950.0, snapEase),
                        Key(inDur, 0.0, Ease.Linear),
                    ),
                ),
            )
            "pop_bounce" -> layer.copy(
                x = Property.Constant(0.0),
                y = Property.Constant(0.0),
                rotation = Property.Constant(0.0),
                scale = Property.Animated(
                    listOf(
                        Key(0, 0.45, overshootEase),
                        Key(inDur, 1.0, Ease.Linear),
                    ),
                ),
                opacity = Property.Animated(
                    listOf(
                        Key(0, 0.0, smoothEase),
                        Key((inDur * 0.5).toInt().coerceAtLeast(80), 1.0, Ease.Linear),
                    ),
                ),
            )
            "tilt_spin" -> layer.copy(
                x = Property.Constant(0.0),
                y = Property.Constant(0.0),
                opacity = Property.Constant(1.0),
                scale = Property.Animated(
                    listOf(
                        Key(0, 1.24, snapEase),
                        Key(inDur, 1.0, Ease.Linear),
                    ),
                ),
                rotation = Property.Animated(
                    listOf(
                        Key(0, -12.0, overshootEase),
                        Key(inDur, 0.0, Ease.Linear),
                    ),
                ),
            )
            "fade_in" -> layer.copy(
                opacity = Property.Animated(
                    listOf(
                        Key(0, 0.0, smoothEase),
                        Key(inDur, 1.0, Ease.Linear),
                    ),
                ),
            )
            else -> layer
        }
    }
}
