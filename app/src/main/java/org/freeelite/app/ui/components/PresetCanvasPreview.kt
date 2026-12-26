// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import org.freeelite.app.editor.state.TimelineEngine
import org.freeelite.app.ui.theme.FreeEliteColors
import org.freeelite.model.Fit
import org.freeelite.model.Layer
import org.freeelite.model.Preset

@Composable
fun PresetCanvasViewport(
    preset: Preset,
    playheadMs: Int,
    selectedLayerIndex: Int,
    showSelectionOutline: Boolean,
    slotBitmaps: Map<String, ImageBitmap>,
    onBeginPreviewDrag: () -> Unit = {},
    onDragLayer: (dxCanvasPx: Double, dyCanvasPx: Double) -> Unit = { _, _ -> },
    onScaleLayer: (scaleMultiplier: Double) -> Unit = {},
    onCommitPreviewDrag: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val aspect = (preset.canvas.width.toFloat() / preset.canvas.height.coerceAtLeast(1).toFloat())
        .coerceIn(0.35f, 2.5f)
    val bgColor = remember(preset.canvas.background) {
        runCatching { Color(AndroidColor.parseColor(preset.canvas.background)) }
            .getOrDefault(Color.Black)
    }
    val textMeasurer = rememberTextMeasurer()
    val nearBeat = remember(playheadMs, preset.audio?.beatsMs) {
        preset.audio?.beatsMs?.any { abs(it - playheadMs) <= 75 } == true
    }

    var viewW by remember { mutableFloatStateOf(1f) }
    val latestPreset by rememberUpdatedState(preset)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF06080C))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        val maxAspect = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 1f
        val sizeModifier = if (aspect > maxAspect) {
            Modifier.fillMaxWidth().aspectRatio(aspect)
        } else {
            Modifier.fillMaxHeight().aspectRatio(aspect)
        }

        Box(
            modifier = sizeModifier
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, FreeEliteColors.BorderSubtle, RoundedCornerShape(10.dp))
                .clipToBounds()
                .onSizeChanged { viewW = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(showSelectionOutline) {
                    if (!showSelectionOutline) return@pointerInput
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var started = false
                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            val pan = event.calculatePan()
                            val zoom = event.calculateZoom()
                            if (abs(pan.x) > 1f || abs(pan.y) > 1f || abs(zoom - 1f) > 0.005f) {
                                if (!started) {
                                    started = true
                                    onBeginPreviewDrag()
                                }
                                val canvasScale = latestPreset.canvas.width.toDouble() / viewW.toDouble()
                                if (abs(pan.x) > 0.5f || abs(pan.y) > 0.5f) {
                                    onDragLayer(pan.x * canvasScale, pan.y * canvasScale)
                                }
                                if (pressed.size >= 2 && abs(zoom - 1f) > 0.005f) {
                                    onScaleLayer(zoom.toDouble())
                                }
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                        if (started) {
                            onCommitPreviewDrag()
                        }
                    }
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(color = bgColor)

                val scaleToViewX = size.width / preset.canvas.width.toFloat()
                val scaleToViewY = size.height / preset.canvas.height.toFloat()

                preset.layers.forEachIndexed { layerIdx, layer ->
                    if (playheadMs !in layer.startMs until layer.endMs) return@forEachIndexed
                    val relMs = (playheadMs - layer.startMs).toDouble()
                    val tx = (layer.x.at(relMs) * scaleToViewX).toFloat()
                    val ty = (layer.y.at(relMs) * scaleToViewY).toFloat()
                    val s = layer.scale.at(relMs).toFloat().coerceIn(0f, 100f)
                    val rot = layer.rotation.at(relMs).toFloat()
                    val alpha = layer.opacity.at(relMs).toFloat().coerceIn(0f, 1f)
                    if (alpha <= 0.001f || s <= 0.001f) return@forEachIndexed

                    val exposureFilter = computeExposureColorFilter(layer, relMs)
                    val bitmap = slotBitmaps[layer.slot]

                    withTransform({
                        translate(left = size.width * 0.5f + tx, top = size.height * 0.5f + ty)
                        rotate(degrees = rot, pivot = Offset.Zero)
                        scale(scaleX = s, scaleY = s, pivot = Offset.Zero)
                    }) {
                        if (bitmap != null) {
                            drawFittedBitmap(bitmap, size, layer.fit, alpha, exposureFilter)
                        } else {
                            drawProceduralSlotCard(
                                canvasSize = size,
                                layer = layer,
                                layerIdx = layerIdx,
                                alpha = alpha,
                                exposureBoost = computeExposureDisplayParams(layer, relMs),
                                textMeasurer = textMeasurer,
                            )
                        }

                        if (showSelectionOutline && layerIdx == selectedLayerIndex) {
                            drawRect(
                                color = Color.White.copy(alpha = 0.7f),
                                topLeft = Offset(-size.width * 0.5f, -size.height * 0.5f),
                                size = size,
                                style = Stroke(
                                    width = 1.6.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f),
                                ),
                            )
                        }
                    }
                }
            }

            if (nearBeat) {
                Surface(
                    color = FreeEliteColors.BeatGold.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = "Beat pulse",
                            tint = Color(0xFF141002),
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "BEAT",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color(0xFF141002),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TransportControlBar(
    playheadMs: Int,
    durationMs: Int,
    isPlaying: Boolean,
    isLooping: Boolean,
    hasBeats: Boolean,
    onTogglePlay: () -> Unit,
    onToggleLoop: () -> Unit,
    onPrevBeat: () -> Unit,
    onNextBeat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = FreeEliteColors.BgCanvas,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${TimelineEngine.formatTimeShort(playheadMs)} / ${TimelineEngine.formatTimeShort(durationMs)}",
                style = MaterialTheme.typography.labelMedium,
                color = FreeEliteColors.TextSecondary,
            )

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (hasBeats) {
                    IconButton(onClick = onPrevBeat, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous Beat", tint = FreeEliteColors.BeatGold, modifier = Modifier.size(20.dp))
                    }
                }
                Surface(
                    onClick = onTogglePlay,
                    shape = CircleShape,
                    color = Color.White,
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.Black,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                if (hasBeats) {
                    IconButton(onClick = onNextBeat, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next Beat", tint = FreeEliteColors.BeatGold, modifier = Modifier.size(20.dp))
                    }
                }
            }

            IconButton(
                onClick = onToggleLoop,
                modifier = Modifier.size(42.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Repeat,
                    contentDescription = "Repeat",
                    tint = if (isLooping) FreeEliteColors.AccentCyan else FreeEliteColors.TextMuted,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

private data class ExposureDisplayParams(
    val gain: Float,
    val offset: Float,
)

private fun computeExposureDisplayParams(layer: Layer, relMs: Double): ExposureDisplayParams {
    val exposureFx = layer.effects.firstOrNull { it.use.startsWith("exposure@") } ?: return ExposureDisplayParams(1f, 0f)
    val exposure = exposureFx.numbers["exposure"]?.at(relMs)?.toFloat() ?: 0f
    val gamma = (exposureFx.numbers["gamma"]?.at(relMs)?.toFloat() ?: 1f).coerceIn(0.1f, 5f)
    val offset = exposureFx.numbers["offset"]?.at(relMs)?.toFloat() ?: 0f
    val gain = (2.0.pow(exposure.toDouble()).toFloat()) / gamma.pow(0.45f)
    return ExposureDisplayParams(gain = gain.coerceIn(0.05f, 8f), offset = offset)
}

private fun computeExposureColorFilter(layer: Layer, relMs: Double): ColorFilter? {
    val p = computeExposureDisplayParams(layer, relMs)
    if (abs(p.gain - 1f) < 0.01f && abs(p.offset) < 0.005f) return null
    val add = p.offset * 255f
    val matrix = ColorMatrix(
        floatArrayOf(
            p.gain, 0f, 0f, 0f, add,
            0f, p.gain, 0f, 0f, add,
            0f, 0f, p.gain, 0f, add,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
    return ColorFilter.colorMatrix(matrix)
}

private fun DrawScope.drawFittedBitmap(
    bitmap: ImageBitmap,
    canvasSize: Size,
    fit: Fit,
    alpha: Float,
    colorFilter: ColorFilter?,
) {
    val bw = bitmap.width.toFloat().coerceAtLeast(1f)
    val bh = bitmap.height.toFloat().coerceAtLeast(1f)
    val scale = when (fit) {
        Fit.COVER -> max(canvasSize.width / bw, canvasSize.height / bh)
        Fit.CONTAIN -> min(canvasSize.width / bw, canvasSize.height / bh)
    }
    val dstW = (bw * scale).roundToInt()
    val dstH = (bh * scale).roundToInt()
    drawImage(
        image = bitmap,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(bitmap.width, bitmap.height),
        dstOffset = IntOffset(-dstW / 2, -dstH / 2),
        dstSize = IntSize(dstW, dstH),
        alpha = alpha,
        colorFilter = colorFilter,
    )
}

private val slotPalettes = listOf(
    Color(0xFF0F3D5E) to Color(0xFF38BDF8),
    Color(0xFF3B1D5E) to Color(0xFFA78BFA),
    Color(0xFF134E3A) to Color(0xFF4ADE80),
    Color(0xFF5A251B) to Color(0xFFFB7185),
    Color(0xFF52350B) to Color(0xFFF59E0B),
)

private fun DrawScope.drawProceduralSlotCard(
    canvasSize: Size,
    layer: Layer,
    layerIdx: Int,
    alpha: Float,
    exposureBoost: ExposureDisplayParams,
    textMeasurer: TextMeasurer,
) {
    val (c1, c2) = slotPalettes[(abs(layer.slot.hashCode()) + layerIdx) % slotPalettes.size]
    val drawW = if (layer.fit == Fit.CONTAIN) canvasSize.width * 0.82f else canvasSize.width
    val drawH = if (layer.fit == Fit.CONTAIN) canvasSize.height * 0.62f else canvasSize.height
    val topLeft = Offset(-drawW * 0.5f, -drawH * 0.5f)
    val cardSize = Size(drawW, drawH)

    fun boost(c: Color): Color {
        val g = exposureBoost.gain
        val o = exposureBoost.offset
        return Color(
            red = (c.red * g + o).coerceIn(0f, 1f),
            green = (c.green * g + o).coerceIn(0f, 1f),
            blue = (c.blue * g + o).coerceIn(0f, 1f),
            alpha = alpha,
        )
    }

    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(boost(c1), boost(c2)),
            start = topLeft,
            end = Offset(topLeft.x + drawW, topLeft.y + drawH),
        ),
        topLeft = topLeft,
        size = cardSize,
        cornerRadius = CornerRadius(if (layer.fit == Fit.CONTAIN) 18f else 0f),
    )

    val label = textMeasurer.measure(
        text = layer.slot.replaceFirstChar { it.uppercase() },
        style = TextStyle(
            color = Color.White.copy(alpha = (0.85f * alpha).coerceIn(0f, 1f)),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        ),
    )
    drawText(
        textLayoutResult = label,
        topLeft = Offset(-label.size.width * 0.5f, -label.size.height * 0.5f),
    )
}
