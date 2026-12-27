// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.freeelite.model.Layer
import org.freeelite.model.Property
import org.freeelite.model.layer
import org.freeelite.model.move
import org.freeelite.model.trimEnd
import org.freeelite.model.trimStart
import kotlin.math.abs

private enum class Drag { NONE, SCRUB, ROWS, MOVE, TRIM_START, TRIM_END, ZOOM }

private val RULER = 22.dp
private val ROW = 44.dp
private val HANDLE = 24.dp

/**
 * One row per layer, the top layer first. The playhead stays in the middle and the content
 * moves under it. Drag to scrub, pinch to zoom, tap to select; a selected clip can be
 * dragged and has a handle at each end.
 */
@Composable
fun Timeline(state: EditorState, modifier: Modifier) {
    var dpPerSecond by remember { mutableFloatStateOf(60f) }
    var scrollY by remember { mutableFloatStateOf(0f) }

    Canvas(
        modifier.fillMaxWidth().pointerInput(state) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val startPos = down.position
                val pxPerMs = dpPerSecond.dp.toPx() / 1000f
                val startTime = state.timeMs
                val startScroll = scrollY
                val rows = state.preset.layers.asReversed()
                val index = ((startPos.y - RULER.toPx() + scrollY) / ROW.toPx()).toInt()
                val hit = if (startPos.y > RULER.toPx()) rows.getOrNull(index) else null
                fun xOf(ms: Int) = size.width / 2f + (ms - startTime) * pxPerMs
                val onHit = hit != null && startPos.x >= xOf(hit.startMs) - HANDLE.toPx() &&
                    startPos.x <= xOf(hit.endMs) + HANDLE.toPx()
                val selected = state.preset.layer(state.selected)
                val original = if (hit != null && hit.id == selected?.id && onHit) hit else null

                var drag = Drag.NONE
                var zoomStart = 0f
                var zoomValue = dpPerSecond
                var changed = false

                while (true) {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.isEmpty()) break
                    if (pressed.size >= 2) {
                        val spread = abs(pressed[0].position.x - pressed[1].position.x)
                        if (drag != Drag.ZOOM) {
                            drag = Drag.ZOOM
                            zoomStart = maxOf(1f, spread)
                            zoomValue = dpPerSecond
                        }
                        dpPerSecond = (zoomValue * spread / zoomStart).coerceIn(8f, 400f)
                        event.changes.forEach { it.consume() }
                        continue
                    }
                    if (drag == Drag.ZOOM) continue
                    val delta = pressed[0].position - startPos
                    if (drag == Drag.NONE) {
                        if (delta.getDistance() < viewConfiguration.touchSlop) continue
                        state.playing = false
                        drag = when {
                            abs(delta.y) > abs(delta.x) -> Drag.ROWS
                            original == null -> Drag.SCRUB
                            abs(startPos.x - xOf(original.startMs)) < HANDLE.toPx() -> Drag.TRIM_START
                            abs(startPos.x - xOf(original.endMs)) < HANDLE.toPx() -> Drag.TRIM_END
                            else -> Drag.MOVE
                        }
                    }
                    val deltaMs = (delta.x / pxPerMs).toInt()
                    when (drag) {
                        Drag.SCRUB -> state.timeMs =
                            (startTime - delta.x / pxPerMs).coerceIn(0f, state.preset.canvas.durationMs.toFloat())
                        Drag.ROWS -> {
                            val height = state.preset.layers.size * ROW.toPx()
                            val max = maxOf(0f, height - (size.height - RULER.toPx()))
                            scrollY = (startScroll - delta.y).coerceIn(0f, max)
                        }
                        Drag.MOVE, Drag.TRIM_START, Drag.TRIM_END -> if (original != null) {
                            if (!changed) {
                                state.checkpoint()
                                changed = true
                            }
                            val snap = (8.dp.toPx() / pxPerMs).toInt()
                            val edges = state.preset.layers.filter { it.id != original.id }
                                .flatMap { listOf(it.startMs, it.endMs) } + listOf(0, startTime.toInt())
                            fun snapped(ms: Int) =
                                edges.minByOrNull { abs(it - ms) }?.takeIf { abs(it - ms) <= snap } ?: ms
                            val length = original.endMs - original.startMs
                            val source = state.media[original.slot]?.durationMs
                            val current = state.preset.layer(original.id) ?: original
                            state.live(
                                when (drag) {
                                    Drag.MOVE -> {
                                        var start = snapped(original.startMs + deltaMs)
                                        if (start == original.startMs + deltaMs) {
                                            start = snapped(start + length) - length
                                        }
                                        state.preset.move(original.id, start)
                                    }
                                    // trim from the current layer, keyframes move with every step
                                    Drag.TRIM_START ->
                                        state.preset.trimStart(current.id, snapped(original.startMs + deltaMs))
                                    else -> state.preset.trimEnd(
                                        current.id, snapped(original.endMs + deltaMs), source,
                                    )
                                },
                            )
                        }
                        else -> Unit
                    }
                    event.changes.forEach { it.consume() }
                }
                if (drag == Drag.NONE) {
                    if (startPos.y <= RULER.toPx()) {
                        state.timeMs = (startTime + (startPos.x - size.width / 2f) / pxPerMs)
                            .coerceIn(0f, state.preset.canvas.durationMs.toFloat())
                    } else {
                        state.selected = if (onHit) hit?.id else null
                    }
                }
            }
        },
    ) {
        val pxPerMs = dpPerSecond.dp.toPx() / 1000f
        val middle = size.width / 2f
        fun xOf(ms: Int) = middle + (ms - state.timeMs) * pxPerMs
        val ruler = RULER.toPx()
        val rowHeight = ROW.toPx()

        val step = if (dpPerSecond > 150) 250 else if (dpPerSecond > 40) 1000 else 5000
        var mark = 0
        while (mark <= state.preset.canvas.durationMs) {
            val x = xOf(mark)
            if (x >= 0 && x <= size.width) {
                val tall = if (mark % (step * 5) == 0) ruler else ruler / 2
                drawLine(Muted, Offset(x, ruler - tall), Offset(x, ruler), 1.dp.toPx())
            }
            mark += step
        }

        clipRect(top = ruler) {
            state.preset.layers.asReversed().forEachIndexed { row, layer ->
                val top = ruler + row * rowHeight - scrollY + 2.dp.toPx()
                val left = xOf(layer.startMs)
                val right = xOf(layer.endMs)
                val height = rowHeight - 4.dp.toPx()
                if (right < 0 || left > size.width || top > size.height) return@forEachIndexed
                drawRoundRect(
                    if (layer.video) Color(0xFF2B4A6B) else Color(0xFF4A3466),
                    Offset(left, top), Size(right - left, height), CornerRadius(6.dp.toPx()),
                )
                state.thumbnails[layer.slot]?.let { bitmap ->
                    val width = height * bitmap.width / bitmap.height
                    clipRect(left = left, top = top, right = right, bottom = top + height) {
                        var x = left
                        var count = 0
                        while (x < minOf(right, size.width) && count < 200) {
                            if (x + width > 0) {
                                drawImage(
                                    bitmap.asImageBitmap(),
                                    dstOffset = IntOffset(x.toInt(), top.toInt()),
                                    dstSize = IntSize(width.toInt(), height.toInt()),
                                    alpha = 0.85f,
                                )
                            }
                            x += maxOf(width, 8f)
                            count++
                        }
                    }
                }
                keyTimes(layer).forEach {
                    val x = xOf(layer.startMs + it)
                    if (x >= left && x <= right) drawCircle(Accent, 3.dp.toPx(), Offset(x, top + height - 5.dp.toPx()))
                }
                if (layer.id == state.selected) {
                    drawRoundRect(
                        Accent, Offset(left, top), Size(right - left, height), CornerRadius(6.dp.toPx()),
                        style = Stroke(2.dp.toPx()),
                    )
                    val handle = Size(8.dp.toPx(), height)
                    drawRoundRect(Accent, Offset(left - handle.width / 2, top), handle, CornerRadius(3.dp.toPx()))
                    drawRoundRect(Accent, Offset(right - handle.width / 2, top), handle, CornerRadius(3.dp.toPx()))
                }
            }
        }
        drawLine(Color.White, Offset(middle, 0f), Offset(middle, size.height), 2.dp.toPx())
    }
}

private fun keyTimes(layer: Layer): Set<Int> =
    (listOf(layer.x, layer.y, layer.scale, layer.rotation, layer.opacity) +
        layer.effects.flatMap { it.numbers.values })
        .flatMap { (it as? Property.Animated)?.keys.orEmpty() }
        .map { it.timeMs }.toSet()
