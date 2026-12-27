// SPDX-License-Identifier: Apache-2.0
package org.freeelite.model

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Everything a renderer needs to draw one layer at one instant. */
data class LayerFrame(
    val slot: String,
    val fit: Fit,
    val x: Double,
    val y: Double,
    val scale: Double,
    val rotation: Double,
    val opacity: Double,
    val effects: List<EffectFrame>,
    val layerId: String = "",
    val video: Boolean = false,
    /** position inside the source file, video layers only */
    val sourceMs: Double = 0.0,
) {
    /** images are shared per slot, every video layer needs its own decoder */
    val pictureKey: String get() = if (video) "v:$layerId" else slot
}

data class EffectFrame(val use: String, val numbers: Map<String, Double>, val flags: Map<String, Boolean>)

/** Visible layers at a composition time, bottom first. A layer is visible for startMs <= t < endMs. */
fun Preset.frameAt(timeMs: Double): List<LayerFrame> =
    layers.filter { timeMs >= it.startMs && timeMs < it.endMs }.map { layer ->
        val t = timeMs - layer.startMs
        LayerFrame(
            slot = layer.slot,
            fit = layer.fit,
            x = layer.x.at(t),
            y = layer.y.at(t),
            scale = layer.scale.at(t),
            rotation = layer.rotation.at(t),
            opacity = layer.opacity.at(t).coerceIn(0.0, 1.0),
            effects = layer.effects.map { e ->
                EffectFrame(e.use, e.numbers.mapValues { it.value.at(t) }, e.flags)
            },
            layerId = layer.id,
            video = layer.video,
            sourceMs = if (layer.video) layer.sourceStartMs + t else 0.0,
        )
    }

/**
 * Corners of a layer's image in clip space, ordered top-left, top-right, bottom-left, bottom-right
 * (a triangle strip). Canvas pixels have the origin at the centre with +y down, rotation is clockwise.
 */
fun LayerFrame.quad(canvasWidth: Int, canvasHeight: Int, imageWidth: Int, imageHeight: Int): FloatArray {
    val sx = canvasWidth.toDouble() / imageWidth
    val sy = canvasHeight.toDouble() / imageHeight
    val fitted = if (fit == Fit.COVER) max(sx, sy) else min(sx, sy)
    val halfW = imageWidth * fitted * scale / 2
    val halfH = imageHeight * fitted * scale / 2
    val angle = rotation * PI / 180
    val c = cos(angle)
    val s = sin(angle)
    val corners = arrayOf(-halfW to -halfH, halfW to -halfH, -halfW to halfH, halfW to halfH)
    val out = FloatArray(8)
    corners.forEachIndexed { i, (dx, dy) ->
        val px = x + c * dx - s * dy
        val py = y + s * dx + c * dy
        out[i * 2] = (px / (canvasWidth / 2.0)).toFloat()
        out[i * 2 + 1] = (-py / (canvasHeight / 2.0)).toFloat()
    }
    return out
}
