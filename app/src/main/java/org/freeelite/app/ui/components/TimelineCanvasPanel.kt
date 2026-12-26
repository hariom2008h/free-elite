// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import org.freeelite.app.editor.state.EditorUiState
import org.freeelite.app.editor.state.SnapGuide
import org.freeelite.app.editor.state.TimelineEngine
import org.freeelite.app.editor.state.TimelineHitTarget
import org.freeelite.app.ui.theme.FreeEliteColors

private enum class TimelineGestureMode {
    NONE,
    SCRUB_PLAYHEAD,
    DRAG_CLIP,
    TRIM_LEFT,
    TRIM_RIGHT,
    PAN_OR_ZOOM,
}

@Composable
fun TimelineCanvasPanel(
    state: EditorUiState,
    onSelectLayer: (Int) -> Unit,
    onZoomTimeline: (focalPx: Float, zoom: Float) -> Unit,
    onPanTimeline: (dxPx: Float, viewportWidthPx: Float) -> Unit,
    onFitTimeline: (viewportWidthPx: Float) -> Unit,
    onScrubPlayhead: (rawMs: Double, snapThresholdPx: Float) -> Unit,
    onBeginDrag: () -> Unit,
    onCommitDrag: () -> Unit,
    onCancelDrag: () -> Unit,
    onDragClip: (layerIdx: Int, newStartMs: Double, snapThresholdPx: Float) -> Unit,
    onTrimClipStart: (layerIdx: Int, newStartMs: Double, snapThresholdPx: Float) -> Unit,
    onTrimClipEnd: (layerIdx: Int, newEndMs: Double, snapThresholdPx: Float) -> Unit,
    onToggleSnap: () -> Unit,
    onAddOrToggleKey: () -> Unit,
    onAddLayer: () -> Unit,
    onDuplicateLayer: () -> Unit,
    onDeleteLayer: () -> Unit,
    onOpenAudioTab: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val textMeasurer = rememberTextMeasurer()

    var canvasWidthPx by remember { mutableFloatStateOf(1f) }
    var verticalScrollPx by remember { mutableFloatStateOf(0f) }

    val latestState by rememberUpdatedState(state)
    val rulerHeightPx = with(density) { 30.dp.toPx() }
    val audioTrackHeightPx = with(density) { 40.dp.toPx() }
    val layerRowHeightPx = with(density) { 44.dp.toPx() }
    val trackGapPx = with(density) { 6.dp.toPx() }
    val hitRadiusPx = with(density) { 24.dp.toPx() } // 48dp touch diameter
    val snapThresholdPx = with(density) { 10.dp.toPx() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(FreeEliteColors.SurfaceDark),
    ) {
        // 48dp Action strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(FreeEliteColors.SurfaceElevated)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TimelineActionChip(
                label = "◆ Key",
                tint = FreeEliteColors.AccentCyan,
                onClick = onAddOrToggleKey,
            )
            TimelineActionChip(
                label = "Layer",
                icon = Icons.Rounded.Add,
                tint = FreeEliteColors.AccentGreen,
                onClick = onAddLayer,
            )
            TimelineActionChip(
                label = "Dup",
                icon = Icons.Rounded.ContentCopy,
                tint = FreeEliteColors.TextSecondary,
                onClick = onDuplicateLayer,
            )
            if (state.preset.layers.size > 1) {
                TimelineActionChip(
                    label = "Del",
                    icon = Icons.Rounded.DeleteOutline,
                    tint = FreeEliteColors.AccentCoral,
                    onClick = onDeleteLayer,
                )
            }
            TimelineActionChip(
                label = if (state.snapEnabled) "Snap ON" else "Snap",
                icon = Icons.Rounded.CenterFocusStrong,
                active = state.snapEnabled,
                tint = if (state.snapEnabled) FreeEliteColors.SnapGuide else FreeEliteColors.TextMuted,
                onClick = onToggleSnap,
            )
            TimelineActionChip(
                label = "Fit",
                icon = Icons.Rounded.FitScreen,
                tint = FreeEliteColors.TextSecondary,
                onClick = { onFitTimeline(canvasWidthPx) },
            )
        }

        // Pure Compose Canvas multi-track timeline (no LazyRow)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { canvasWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .clipToBounds()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val downPos = firstDown.position
                        val st = latestState
                        val vp = st.timelineViewport

                        var mode = TimelineGestureMode.NONE
                        var activeLayerIdx = -1
                        var initialStartMs = 0
                        var initialEndMs = 0
                        var totalDx = 0f
                        var hasMoved = false
                        var isAudioTap = false
                        var activePointerId: PointerId = firstDown.id
                        var lastSnapTime: Double? = null

                        val tracksTopY = rulerHeightPx + trackGapPx
                        val audioBottomY = tracksTopY + audioTrackHeightPx

                        val playheadX = vp.timeToPx(st.playheadMs.toDouble())
                        if (downPos.y <= rulerHeightPx + 10f ||
                            (abs(downPos.x - playheadX) <= hitRadiusPx * 0.7f && downPos.y <= rulerHeightPx + 24f)
                        ) {
                            mode = TimelineGestureMode.SCRUB_PLAYHEAD
                            onScrubPlayhead(vp.pxToTime(downPos.x), snapThresholdPx)
                        } else if (downPos.y in tracksTopY..audioBottomY) {
                            isAudioTap = true
                            mode = TimelineGestureMode.PAN_OR_ZOOM
                        } else {
                            // Hit test layers bottom-to-top or selected layer first
                            val layersTopY = audioBottomY + trackGapPx - verticalScrollPx
                            val layers = st.preset.layers
                            var hit: TimelineHitTarget? = null
                            for (idx in layers.indices) {
                                val rowTop = layersTopY + idx * (layerRowHeightPx + trackGapPx)
                                val rowBottom = rowTop + layerRowHeightPx
                                if (downPos.y in rowTop..rowBottom) {
                                    val l = layers[idx]
                                    val sx = vp.timeToPx(l.startMs.toDouble())
                                    val ex = vp.timeToPx(l.endMs.toDouble())
                                    val leftDist = abs(downPos.x - sx)
                                    val rightDist = abs(downPos.x - ex)
                                    val minHandleDist = min(hitRadiusPx, max(18f, (ex - sx) * 0.28f))
                                    hit = when {
                                        leftDist <= minHandleDist && leftDist <= rightDist ->
                                            TimelineHitTarget.ClipTrimLeft(idx)
                                        rightDist <= minHandleDist ->
                                            TimelineHitTarget.ClipTrimRight(idx)
                                        downPos.x in (sx - 8f)..(ex + 8f) ->
                                            TimelineHitTarget.ClipBody(idx)
                                        else -> null
                                    }
                                    break
                                }
                            }

                            when (hit) {
                                is TimelineHitTarget.ClipTrimLeft -> {
                                    activeLayerIdx = hit.layerIndex
                                    onSelectLayer(activeLayerIdx)
                                    initialStartMs = layers[activeLayerIdx].startMs
                                    mode = TimelineGestureMode.TRIM_LEFT
                                    onBeginDrag()
                                }
                                is TimelineHitTarget.ClipTrimRight -> {
                                    activeLayerIdx = hit.layerIndex
                                    onSelectLayer(activeLayerIdx)
                                    initialEndMs = layers[activeLayerIdx].endMs
                                    mode = TimelineGestureMode.TRIM_RIGHT
                                    onBeginDrag()
                                }
                                is TimelineHitTarget.ClipBody -> {
                                    activeLayerIdx = hit.layerIndex
                                    onSelectLayer(activeLayerIdx)
                                    initialStartMs = layers[activeLayerIdx].startMs
                                    mode = TimelineGestureMode.DRAG_CLIP
                                    onBeginDrag()
                                }
                                else -> {
                                    mode = TimelineGestureMode.PAN_OR_ZOOM
                                }
                            }
                        }

                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break

                            if (pressed.size >= 2) {
                                if (mode == TimelineGestureMode.DRAG_CLIP ||
                                    mode == TimelineGestureMode.TRIM_LEFT ||
                                    mode == TimelineGestureMode.TRIM_RIGHT
                                ) {
                                    onCancelDrag()
                                }
                                mode = TimelineGestureMode.PAN_OR_ZOOM
                                isAudioTap = false
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = false)
                                if (abs(zoom - 1f) > 0.002f) {
                                    onZoomTimeline(centroid.x, zoom)
                                }
                                if (abs(pan.x) > 0.5f) {
                                    onPanTimeline(pan.x, canvasWidthPx)
                                }
                                event.changes.forEach { it.consume() }
                            } else {
                                val change = pressed.firstOrNull { it.id == activePointerId } ?: pressed.first()
                                activePointerId = change.id
                                val delta = change.position - change.previousPosition
                                totalDx += delta.x
                                if (abs(delta.x) > 2f || abs(delta.y) > 2f) {
                                    hasMoved = true
                                    isAudioTap = false
                                }

                                val curState = latestState
                                val vpNow = curState.timelineViewport
                                when (mode) {
                                    TimelineGestureMode.SCRUB_PLAYHEAD -> {
                                        val tMs = vpNow.pxToTime(change.position.x)
                                        onScrubPlayhead(tMs, snapThresholdPx)
                                        change.consume()
                                    }
                                    TimelineGestureMode.DRAG_CLIP -> {
                                        val dtMs = totalDx / vpNow.pixelsPerMs
                                        onDragClip(activeLayerIdx, initialStartMs + dtMs, snapThresholdPx)
                                        change.consume()
                                    }
                                    TimelineGestureMode.TRIM_LEFT -> {
                                        val dtMs = totalDx / vpNow.pixelsPerMs
                                        onTrimClipStart(activeLayerIdx, initialStartMs + dtMs, snapThresholdPx)
                                        change.consume()
                                    }
                                    TimelineGestureMode.TRIM_RIGHT -> {
                                        val dtMs = totalDx / vpNow.pixelsPerMs
                                        onTrimClipEnd(activeLayerIdx, initialEndMs + dtMs, snapThresholdPx)
                                        change.consume()
                                    }
                                    TimelineGestureMode.PAN_OR_ZOOM -> {
                                        if (abs(delta.x) > 0.2f) {
                                            onPanTimeline(delta.x, canvasWidthPx)
                                        }
                                        if (abs(delta.y) > 0.2f) {
                                            val maxScrollY = max(
                                                0f,
                                                (curState.preset.layers.size * (layerRowHeightPx + trackGapPx)) -
                                                    (size.height - audioBottomY - trackGapPx) + 40f,
                                            )
                                            verticalScrollPx = (verticalScrollPx - delta.y).coerceIn(0f, maxScrollY)
                                        }
                                        change.consume()
                                    }
                                    TimelineGestureMode.NONE -> Unit
                                }

                                val currentGuide = (latestState.activeSnapGuides.firstOrNull() as? SnapGuide.VerticalTime)?.timeMs
                                if (currentGuide != null && currentGuide != lastSnapTime) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                lastSnapTime = currentGuide
                            }
                        } while (event.changes.any { it.pressed })

                        if (isAudioTap && !hasMoved) {
                            onOpenAudioTab()
                        }
                        if (mode == TimelineGestureMode.DRAG_CLIP ||
                            mode == TimelineGestureMode.TRIM_LEFT ||
                            mode == TimelineGestureMode.TRIM_RIGHT
                        ) {
                            onCommitDrag()
                        } else if (mode == TimelineGestureMode.SCRUB_PLAYHEAD) {
                            onCommitDrag()
                        }
                    }
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val vp = state.timelineViewport
                val visibleStartMs = vp.pxToTime(0f)
                val visibleEndMs = vp.pxToTime(size.width)
                val durationMs = state.preset.canvas.durationMs

                // Composition end background shading
                val compStartX = vp.timeToPx(0.0)
                val compEndX = vp.timeToPx(durationMs.toDouble())
                if (compStartX > 0f) {
                    drawRect(
                        color = Color.Black.copy(alpha = 0.35f),
                        topLeft = Offset.Zero,
                        size = Size(compStartX, size.height),
                    )
                }
                if (compEndX < size.width) {
                    drawRect(
                        color = Color.Black.copy(alpha = 0.35f),
                        topLeft = Offset(max(0f, compEndX), 0f),
                        size = Size(size.width - max(0f, compEndX), size.height),
                    )
                }

                // Beat grid lines behind tracks
                state.preset.audio?.beatsMs?.forEach { beatMs ->
                    val bx = vp.timeToPx(beatMs.toDouble())
                    if (bx in -10f..(size.width + 10f)) {
                        drawLine(
                            color = FreeEliteColors.BeatGold.copy(alpha = 0.25f),
                            start = Offset(bx, rulerHeightPx),
                            end = Offset(bx, size.height),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
                        )
                    }
                }

                // Clip tracks below ruler
                clipRect(top = rulerHeightPx) {
                    val audioTop = rulerHeightPx + trackGapPx
                    // Audio Waveform Track
                    val audioLeft = max(0f, compStartX)
                    val audioRight = min(size.width, compEndX)
                    if (audioRight > audioLeft) {
                        drawRoundRect(
                            color = Color(0xFF102A23),
                            topLeft = Offset(compStartX, audioTop),
                            size = Size((compEndX - compStartX).coerceAtLeast(4f), audioTrackHeightPx),
                            cornerRadius = CornerRadius(8.dp.toPx()),
                        )
                        drawRoundRect(
                            color = FreeEliteColors.AccentGreen.copy(alpha = 0.38f),
                            topLeft = Offset(compStartX, audioTop),
                            size = Size((compEndX - compStartX).coerceAtLeast(4f), audioTrackHeightPx),
                            cornerRadius = CornerRadius(8.dp.toPx()),
                            style = Stroke(width = 1.dp.toPx()),
                        )

                        val bars = state.waveformBars
                        if (bars.isNotEmpty() && durationMs > 0) {
                            val midY = audioTop + audioTrackHeightPx * 0.56f
                            val maxBarHalfH = audioTrackHeightPx * 0.34f
                            bars.forEachIndexed { idx, amp ->
                                val barMs = (idx.toDouble() / bars.size) * durationMs
                                val bx = vp.timeToPx(barMs)
                                if (bx in -4f..(size.width + 4f)) {
                                    val barH = maxBarHalfH * amp
                                    val isBeatPeak = state.preset.audio?.beatsMs?.any { abs(it - barMs) < 55.0 } == true
                                    drawLine(
                                        color = if (isBeatPeak) FreeEliteColors.BeatGold else FreeEliteColors.AccentGreen.copy(alpha = 0.72f),
                                        start = Offset(bx, midY - barH),
                                        end = Offset(bx, midY + barH),
                                        strokeWidth = 2.dp.toPx(),
                                    )
                                }
                            }
                        }

                        val audioLabel = state.preset.audio?.let {
                            "♪ ${it.slot} (+${it.sourceStartMs}ms · ${it.beatsMs.size} beats)"
                        } ?: "♪ Tap to add audio & beats"
                        val measuredAudio = textMeasurer.measure(
                            text = audioLabel,
                            style = TextStyle(
                                color = FreeEliteColors.AccentGreen,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                        drawText(
                            textLayoutResult = measuredAudio,
                            topLeft = Offset(max(8f, compStartX + 8.dp.toPx()), audioTop + 3.dp.toPx()),
                        )
                    }

                    // Layer Tracks
                    val layersStartY = audioTop + audioTrackHeightPx + trackGapPx - verticalScrollPx
                    state.preset.layers.forEachIndexed { idx, layer ->
                        val top = layersStartY + idx * (layerRowHeightPx + trackGapPx)
                        if (top + layerRowHeightPx < rulerHeightPx || top > size.height) return@forEachIndexed
                        val isSelected = idx == state.selectedLayerIndex
                        val startX = vp.timeToPx(layer.startMs.toDouble())
                        val endX = vp.timeToPx(layer.endMs.toDouble())
                        val clipW = (endX - startX).coerceAtLeast(18f)

                        val clipFill = if (isSelected) Color(0xFF1A324B) else FreeEliteColors.SurfaceCard
                        val clipBorder = if (isSelected) FreeEliteColors.AccentCyan else FreeEliteColors.BorderStrong

                        drawRoundRect(
                            color = clipFill,
                            topLeft = Offset(startX, top),
                            size = Size(clipW, layerRowHeightPx),
                            cornerRadius = CornerRadius(8.dp.toPx()),
                        )
                        drawRoundRect(
                            color = clipBorder,
                            topLeft = Offset(startX, top),
                            size = Size(clipW, layerRowHeightPx),
                            cornerRadius = CornerRadius(8.dp.toPx()),
                            style = Stroke(width = if (isSelected) 2.dp.toPx() else 1.dp.toPx()),
                        )

                        // Left & right trim grips
                        val gripColor = if (isSelected) FreeEliteColors.AccentCyan else FreeEliteColors.TextSecondary
                        drawRoundRect(
                            color = gripColor,
                            topLeft = Offset(startX + 3.dp.toPx(), top + 10.dp.toPx()),
                            size = Size(3.5.dp.toPx(), layerRowHeightPx - 20.dp.toPx()),
                            cornerRadius = CornerRadius(2.dp.toPx()),
                        )
                        drawRoundRect(
                            color = gripColor,
                            topLeft = Offset(startX + clipW - 6.5.dp.toPx(), top + 10.dp.toPx()),
                            size = Size(3.5.dp.toPx(), layerRowHeightPx - 20.dp.toPx()),
                            cornerRadius = CornerRadius(2.dp.toPx()),
                        )

                        // Layer title inside clip
                        val fxTag = if (layer.effects.isNotEmpty()) " · ${layer.effects.size}fx" else ""
                        val clipText = "${layer.id} · ${layer.slot}$fxTag"
                        val textLayout = textMeasurer.measure(
                            text = clipText,
                            style = TextStyle(
                                color = if (isSelected) FreeEliteColors.TextPrimary else FreeEliteColors.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                        clipRect(
                            left = startX + 8.dp.toPx(),
                            top = top,
                            right = startX + clipW - 8.dp.toPx(),
                            bottom = top + layerRowHeightPx,
                        ) {
                            drawText(
                                textLayoutResult = textLayout,
                                topLeft = Offset(max(8f, startX + 10.dp.toPx()), top + 5.dp.toPx()),
                            )
                        }

                        // Keyframe diamonds on track
                        val keyTimes = TimelineEngine.layerKeyframeCompositionTimes(layer)
                        val diamondY = top + layerRowHeightPx - 11.dp.toPx()
                        val dSize = 4.5.dp.toPx()
                        keyTimes.forEach { compKeyMs ->
                            val kx = vp.timeToPx(compKeyMs.toDouble())
                            if (kx in -12f..(size.width + 12f)) {
                                val diamond = Path().apply {
                                    moveTo(kx, diamondY - dSize)
                                    lineTo(kx + dSize, diamondY)
                                    lineTo(kx, diamondY + dSize)
                                    lineTo(kx - dSize, diamondY)
                                    close()
                                }
                                drawPath(
                                    path = diamond,
                                    color = if (isSelected) FreeEliteColors.AccentAmber else FreeEliteColors.TextSecondary,
                                )
                            }
                        }
                    }
                }

                // Top sticky Time Ruler
                drawRect(
                    color = FreeEliteColors.BgCanvas,
                    topLeft = Offset.Zero,
                    size = Size(size.width, rulerHeightPx),
                )
                drawLine(
                    color = FreeEliteColors.BorderSubtle,
                    start = Offset(0f, rulerHeightPx),
                    end = Offset(size.width, rulerHeightPx),
                    strokeWidth = 1.dp.toPx(),
                )

                val ticks = TimelineEngine.computeRulerTicks(
                    visibleStartMs = max(0.0, visibleStartMs),
                    visibleEndMs = min(durationMs.toDouble() + 2000.0, visibleEndMs),
                    pixelsPerMs = vp.pixelsPerMs,
                )
                ticks.forEach { tick ->
                    val tx = vp.timeToPx(tick.timeMs.toDouble())
                    if (tx in -20f..(size.width + 20f)) {
                        val tickH = if (tick.isMajor) 10.dp.toPx() else 5.dp.toPx()
                        drawLine(
                            color = if (tick.isMajor) FreeEliteColors.TextSecondary else FreeEliteColors.TextMuted,
                            start = Offset(tx, rulerHeightPx - tickH),
                            end = Offset(tx, rulerHeightPx),
                            strokeWidth = 1.dp.toPx(),
                        )
                        if (tick.label != null) {
                            val labelLayout = textMeasurer.measure(
                                text = tick.label,
                                style = TextStyle(
                                    color = FreeEliteColors.TextSecondary,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                ),
                            )
                            drawText(
                                textLayoutResult = labelLayout,
                                topLeft = Offset(tx + 3.dp.toPx(), 4.dp.toPx()),
                            )
                        }
                    }
                }

                // Beat markers on ruler
                state.preset.audio?.beatsMs?.forEach { beatMs ->
                    val bx = vp.timeToPx(beatMs.toDouble())
                    if (bx in -8f..(size.width + 8f)) {
                        drawCircle(
                            color = FreeEliteColors.BeatGold,
                            radius = 3.5.dp.toPx(),
                            center = Offset(bx, rulerHeightPx - 4.dp.toPx()),
                        )
                    }
                }

                // Active snap guide line
                state.activeSnapGuides.filterIsInstance<SnapGuide.VerticalTime>().forEach { guide ->
                    val gx = vp.timeToPx(guide.timeMs)
                    drawLine(
                        color = FreeEliteColors.SnapGuide,
                        start = Offset(gx, 0f),
                        end = Offset(gx, size.height),
                        strokeWidth = 1.5.dp.toPx(),
                    )
                }

                // Playhead line + handle
                val playX = vp.timeToPx(state.playheadMs.toDouble())
                drawLine(
                    color = FreeEliteColors.PlayheadRed,
                    start = Offset(playX, 0f),
                    end = Offset(playX, size.height),
                    strokeWidth = 2.dp.toPx(),
                )
                val capPath = Path().apply {
                    val half = 7.dp.toPx()
                    moveTo(playX - half, 2.dp.toPx())
                    lineTo(playX + half, 2.dp.toPx())
                    lineTo(playX + half, 13.dp.toPx())
                    lineTo(playX, 21.dp.toPx())
                    lineTo(playX - half, 13.dp.toPx())
                    close()
                }
                drawPath(path = capPath, color = FreeEliteColors.PlayheadRed)
            }
        }
    }
}

@Composable
private fun TimelineActionChip(
    label: String,
    tint: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (active) tint.copy(alpha = 0.16f) else FreeEliteColors.SurfaceCard,
        border = BorderStroke(1.dp, if (active) tint else FreeEliteColors.BorderSubtle),
        modifier = Modifier.height(36.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) tint else FreeEliteColors.TextPrimary,
            )
        }
    }
}
