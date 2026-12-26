// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.freeelite.app.editor.state.EditorUiState
import org.freeelite.app.editor.state.SnapGuide
import org.freeelite.app.editor.state.TimelineEngine
import org.freeelite.app.editor.state.TimelineHitTarget
import org.freeelite.app.ui.theme.FreeEliteColors
import org.freeelite.model.Layer

private enum class TimelineGestureMode {
    NONE,
    SCRUB_PLAYHEAD,
    DRAG_CLIP,
    TRIM_LEFT,
    TRIM_RIGHT,
    PAN_OR_ZOOM,
}

private data class TrackAssignedClip(
    val layerIndex: Int,
    val layer: Layer,
    val rowIndex: Int,
)

/**
 * CapCut / VN style visual timeline built on pure Compose Canvas + awaitEachGesture:
 * - Non-overlapping clips pack cleanly onto the main horizontal strip with photo thumbnails
 * - Big `+` button right after the last clip opens the multi-photo gallery picker
 * - White selection frame with left/right trim ears, beat markers, and audio track bar
 */
@Composable
fun TimelineCanvasPanel(
    state: EditorUiState,
    slotBitmaps: Map<String, ImageBitmap>,
    onSelectLayer: (Int) -> Unit,
    onAddPhotosFromGallery: () -> Unit,
    onZoomTimeline: (focalPx: Float, zoom: Float) -> Unit,
    onPanTimeline: (dxPx: Float, viewportWidthPx: Float) -> Unit,
    onScrubPlayhead: (rawMs: Double, snapThresholdPx: Float) -> Unit,
    onBeginDrag: () -> Unit,
    onCommitDrag: () -> Unit,
    onCancelDrag: () -> Unit,
    onDragClip: (layerIdx: Int, newStartMs: Double, snapThresholdPx: Float) -> Unit,
    onTrimClipStart: (layerIdx: Int, newStartMs: Double, snapThresholdPx: Float) -> Unit,
    onTrimClipEnd: (layerIdx: Int, newEndMs: Double, snapThresholdPx: Float) -> Unit,
    onOpenAudioSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val textMeasurer = rememberTextMeasurer()

    var canvasWidthPx by remember { mutableFloatStateOf(1f) }
    var verticalScrollPx by remember { mutableFloatStateOf(0f) }

    // Pack non-overlapping layers onto row 0 (like CapCut/VN main track); overlapping layers get extra rows
    val packedClips = remember(state.preset.layers) {
        packLayersIntoRows(state.preset.layers)
    }
    val rowCount = remember(packedClips) {
        (packedClips.maxOfOrNull { it.rowIndex } ?: 0) + 1
    }
    val row0EndMs = remember(packedClips) {
        packedClips.filter { it.rowIndex == 0 }.maxOfOrNull { it.layer.endMs } ?: state.preset.canvas.durationMs
    }

    val latestState by rememberUpdatedState(state)
    val latestPacked by rememberUpdatedState(packedClips)
    val latestRow0EndMs by rememberUpdatedState(row0EndMs)

    val rulerHeightPx = with(density) { 26.dp.toPx() }
    val mainTrackHeightPx = with(density) { 58.dp.toPx() }
    val subTrackHeightPx = with(density) { 44.dp.toPx() }
    val audioTrackHeightPx = with(density) { 36.dp.toPx() }
    val trackGapPx = with(density) { 8.dp.toPx() }
    val addBtnSizePx = with(density) { 48.dp.toPx() }
    val addBtnGapPx = with(density) { 10.dp.toPx() }
    val hitRadiusPx = with(density) { 24.dp.toPx() } // 48dp touch diameter
    val snapThresholdPx = with(density) { 10.dp.toPx() }

    fun rowTopPx(rowIdx: Int): Float {
        var y = rulerHeightPx + trackGapPx - verticalScrollPx
        for (r in 0 until rowIdx) {
            y += (if (r == 0) mainTrackHeightPx else subTrackHeightPx) + trackGapPx
        }
        return y
    }

    fun rowHeightPx(rowIdx: Int): Float = if (rowIdx == 0) mainTrackHeightPx else subTrackHeightPx

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(FreeEliteColors.SurfaceDark)
            .onSizeChanged { canvasWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .clipToBounds()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    val downPos = firstDown.position
                    val st = latestState
                    val vp = st.timelineViewport
                    val clips = latestPacked

                    var mode = TimelineGestureMode.NONE
                    var activeLayerIdx = -1
                    var initialStartMs = 0
                    var initialEndMs = 0
                    var totalDx = 0f
                    var hasMoved = false
                    var isAudioTap = false
                    var isAddPhotosTap = false
                    var activePointerId: PointerId = firstDown.id
                    var lastSnapTime: Double? = null

                    val playheadX = vp.timeToPx(st.playheadMs.toDouble())
                    val audioTopY = rowTopPx(rowCount)
                    val audioBottomY = audioTopY + audioTrackHeightPx

                    // Check `+` add media button at the end of row 0
                    val row0Top = rowTopPx(0)
                    val addBtnLeft = vp.timeToPx(latestRow0EndMs.toDouble()) + addBtnGapPx
                    val addBtnRight = addBtnLeft + addBtnSizePx
                    if (downPos.x in (addBtnLeft - 8f)..(addBtnRight + 8f) &&
                        downPos.y in row0Top..(row0Top + mainTrackHeightPx)
                    ) {
                        isAddPhotosTap = true
                        mode = TimelineGestureMode.PAN_OR_ZOOM
                    } else if (downPos.y <= rulerHeightPx + 10f ||
                        (abs(downPos.x - playheadX) <= hitRadiusPx * 0.65f && downPos.y <= rulerHeightPx + 22f)
                    ) {
                        mode = TimelineGestureMode.SCRUB_PLAYHEAD
                        onScrubPlayhead(vp.pxToTime(downPos.x), snapThresholdPx)
                    } else if (downPos.y in audioTopY..audioBottomY) {
                        isAudioTap = true
                        mode = TimelineGestureMode.PAN_OR_ZOOM
                    } else {
                        var hit: TimelineHitTarget? = null
                        for (item in clips) {
                            val top = rowTopPx(item.rowIndex)
                            val bottom = top + rowHeightPx(item.rowIndex)
                            if (downPos.y in top..bottom) {
                                val sx = vp.timeToPx(item.layer.startMs.toDouble())
                                val ex = vp.timeToPx(item.layer.endMs.toDouble())
                                val leftDist = abs(downPos.x - sx)
                                val rightDist = abs(downPos.x - ex)
                                val handleTol = min(hitRadiusPx, max(16f, (ex - sx) * 0.25f))
                                val found = when {
                                    leftDist <= handleTol && leftDist <= rightDist ->
                                        TimelineHitTarget.ClipTrimLeft(item.layerIndex)
                                    rightDist <= handleTol ->
                                        TimelineHitTarget.ClipTrimRight(item.layerIndex)
                                    downPos.x in (sx - 6f)..(ex + 6f) ->
                                        TimelineHitTarget.ClipBody(item.layerIndex)
                                    else -> null
                                }
                                if (found != null) {
                                    hit = found
                                    if (item.layerIndex == st.selectedLayerIndex) break
                                }
                            }
                        }

                        when (hit) {
                            is TimelineHitTarget.ClipTrimLeft -> {
                                activeLayerIdx = hit.layerIndex
                                onSelectLayer(activeLayerIdx)
                                initialStartMs = st.preset.layers[activeLayerIdx].startMs
                                mode = TimelineGestureMode.TRIM_LEFT
                                onBeginDrag()
                            }
                            is TimelineHitTarget.ClipTrimRight -> {
                                activeLayerIdx = hit.layerIndex
                                onSelectLayer(activeLayerIdx)
                                initialEndMs = st.preset.layers[activeLayerIdx].endMs
                                mode = TimelineGestureMode.TRIM_RIGHT
                                onBeginDrag()
                            }
                            is TimelineHitTarget.ClipBody -> {
                                activeLayerIdx = hit.layerIndex
                                onSelectLayer(activeLayerIdx)
                                initialStartMs = st.preset.layers[activeLayerIdx].startMs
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
                            isAddPhotosTap = false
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
                            if (abs(delta.x) > 3f || abs(delta.y) > 3f) {
                                hasMoved = true
                                isAudioTap = false
                                isAddPhotosTap = false
                            }

                            val curState = latestState
                            val vpNow = curState.timelineViewport
                            when (mode) {
                                TimelineGestureMode.SCRUB_PLAYHEAD -> {
                                    onScrubPlayhead(vpNow.pxToTime(change.position.x), snapThresholdPx)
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
                                    if (abs(delta.x) > 0.25f) {
                                        onPanTimeline(delta.x, canvasWidthPx)
                                    }
                                    if (abs(delta.y) > 0.25f) {
                                        val contentH = rowTopPx(rowCount) + verticalScrollPx + audioTrackHeightPx + 24f
                                        val maxScrollY = max(0f, contentH - size.height)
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

                    if (isAddPhotosTap && !hasMoved) {
                        onAddPhotosFromGallery()
                    } else if (isAudioTap && !hasMoved) {
                        onOpenAudioSheet()
                    }

                    if (mode == TimelineGestureMode.DRAG_CLIP ||
                        mode == TimelineGestureMode.TRIM_LEFT ||
                        mode == TimelineGestureMode.TRIM_RIGHT ||
                        mode == TimelineGestureMode.SCRUB_PLAYHEAD
                    ) {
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

            // Beat vertical dashed lines behind tracks
            state.preset.audio?.beatsMs?.forEach { beatMs ->
                val bx = vp.timeToPx(beatMs.toDouble())
                if (bx in -8f..(size.width + 8f)) {
                    drawLine(
                        color = FreeEliteColors.BeatGold.copy(alpha = 0.2f),
                        start = Offset(bx, rulerHeightPx),
                        end = Offset(bx, size.height),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f),
                    )
                }
            }

            clipRect(top = rulerHeightPx) {
                // Draw Video/Photo Clips with Thumbnails
                packedClips.forEach { item ->
                    val top = rowTopPx(item.rowIndex)
                    val h = rowHeightPx(item.rowIndex)
                    if (top + h < rulerHeightPx || top > size.height) return@forEach

                    val isSelected = item.layerIndex == state.selectedLayerIndex
                    val startX = vp.timeToPx(item.layer.startMs.toDouble())
                    val endX = vp.timeToPx(item.layer.endMs.toDouble())
                    val clipW = (endX - startX).coerceAtLeast(16f)
                    val radius = CornerRadius(10.dp.toPx())
                    val clipPath = Path().apply {
                        addRoundRect(RoundRect(startX, top, startX + clipW, top + h, radius))
                    }

                    val bmp = slotBitmaps[item.layer.slot]
                    clipPath(clipPath) {
                        if (bmp != null) {
                            // Tile square photo thumbnails across clip width (CapCut / VN style)
                            val tileSize = h
                            val tileCount = ceil(clipW / tileSize).toInt().coerceIn(1, 24)
                            for (t in 0 until tileCount) {
                                val tileLeft = startX + t * tileSize
                                if (tileLeft > size.width || tileLeft + tileSize < 0f) continue
                                val srcMin = min(bmp.width, bmp.height)
                                val srcOffX = (bmp.width - srcMin) / 2
                                val srcOffY = (bmp.height - srcMin) / 2
                                drawImage(
                                    image = bmp,
                                    srcOffset = IntOffset(srcOffX, srcOffY),
                                    srcSize = IntSize(srcMin, srcMin),
                                    dstOffset = IntOffset(tileLeft.roundToInt(), top.roundToInt()),
                                    dstSize = IntSize(tileSize.roundToInt() + 1, tileSize.roundToInt()),
                                )
                            }
                            // Subtle dark bottom gradient so duration & keyframes stay crisp
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(Color.Black.copy(alpha = 0.28f), Color.Transparent, Color.Black.copy(alpha = 0.55f)),
                                    startY = top,
                                    endY = top + h,
                                ),
                                topLeft = Offset(startX, top),
                                size = Size(clipW, h),
                            )
                        } else {
                            drawRect(
                                color = if (isSelected) Color(0xFF1D3B56) else FreeEliteColors.SurfaceCard,
                                topLeft = Offset(startX, top),
                                size = Size(clipW, h),
                            )
                        }
                    }

                    // Selection frame + white CapCut-style trim ears
                    if (isSelected) {
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(startX, top),
                            size = Size(clipW, h),
                            cornerRadius = radius,
                            style = Stroke(width = 2.4.dp.toPx()),
                        )
                        val earW = 10.dp.toPx()
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(startX, top),
                            size = Size(earW, h),
                            cornerRadius = CornerRadius(4.dp.toPx()),
                        )
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(startX + clipW - earW, top),
                            size = Size(earW, h),
                            cornerRadius = CornerRadius(4.dp.toPx()),
                        )
                        // Small vertical grip lines inside trim ears
                        drawLine(
                            color = Color.Black,
                            start = Offset(startX + earW * 0.5f, top + h * 0.32f),
                            end = Offset(startX + earW * 0.5f, top + h * 0.68f),
                            strokeWidth = 1.6.dp.toPx(),
                        )
                        drawLine(
                            color = Color.Black,
                            start = Offset(startX + clipW - earW * 0.5f, top + h * 0.32f),
                            end = Offset(startX + clipW - earW * 0.5f, top + h * 0.68f),
                            strokeWidth = 1.6.dp.toPx(),
                        )
                    } else {
                        drawRoundRect(
                            color = FreeEliteColors.BorderStrong,
                            topLeft = Offset(startX, top),
                            size = Size(clipW, h),
                            cornerRadius = radius,
                            style = Stroke(width = 1.dp.toPx()),
                        )
                    }

                    // Clip duration badge
                    val clipDurText = TimelineEngine.formatTimeShort(item.layer.endMs - item.layer.startMs)
                    val labelLayout = textMeasurer.measure(
                        text = clipDurText,
                        style = TextStyle(
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                        ),
                    )
                    val badgeX = max(4f, startX + (if (isSelected) 13.dp.toPx() else 6.dp.toPx()))
                    if (clipW > labelLayout.size.width + 20f) {
                        drawRoundRect(
                            color = Color.Black.copy(alpha = 0.58f),
                            topLeft = Offset(badgeX, top + 4.dp.toPx()),
                            size = Size(labelLayout.size.width + 8.dp.toPx(), labelLayout.size.height + 3.dp.toPx()),
                            cornerRadius = CornerRadius(4.dp.toPx()),
                        )
                        drawText(
                            textLayoutResult = labelLayout,
                            topLeft = Offset(badgeX + 4.dp.toPx(), top + 5.5.dp.toPx()),
                        )
                    }

                    // Keyframe diamonds along bottom of clip
                    val keyTimes = TimelineEngine.layerKeyframeCompositionTimes(item.layer)
                    val diamondY = top + h - 9.dp.toPx()
                    val dR = 4.dp.toPx()
                    keyTimes.forEach { compMs ->
                        val kx = vp.timeToPx(compMs.toDouble())
                        if (kx in (startX + 4f)..(startX + clipW - 4f)) {
                            val d = Path().apply {
                                moveTo(kx, diamondY - dR)
                                lineTo(kx + dR, diamondY)
                                lineTo(kx, diamondY + dR)
                                lineTo(kx - dR, diamondY)
                                close()
                            }
                            drawPath(d, color = FreeEliteColors.AccentAmber)
                        }
                    }
                }

                // CapCut / VN "+" Add Photos tile right after last clip on row 0
                val row0Top = rowTopPx(0)
                val addBtnLeft = vp.timeToPx(row0EndMs.toDouble()) + addBtnGapPx
                val addBtnTop = row0Top + (mainTrackHeightPx - addBtnSizePx) * 0.5f
                if (addBtnLeft < size.width + 10f && addBtnLeft + addBtnSizePx > -10f) {
                    drawRoundRect(
                        color = FreeEliteColors.AccentCyan.copy(alpha = 0.16f),
                        topLeft = Offset(addBtnLeft, addBtnTop),
                        size = Size(addBtnSizePx, addBtnSizePx),
                        cornerRadius = CornerRadius(12.dp.toPx()),
                    )
                    drawRoundRect(
                        color = FreeEliteColors.AccentCyan,
                        topLeft = Offset(addBtnLeft, addBtnTop),
                        size = Size(addBtnSizePx, addBtnSizePx),
                        cornerRadius = CornerRadius(12.dp.toPx()),
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                    val cx = addBtnLeft + addBtnSizePx * 0.5f
                    val cy = addBtnTop + addBtnSizePx * 0.5f
                    val arm = 8.dp.toPx()
                    drawLine(
                        color = FreeEliteColors.AccentCyan,
                        start = Offset(cx - arm, cy),
                        end = Offset(cx + arm, cy),
                        strokeWidth = 2.4.dp.toPx(),
                    )
                    drawLine(
                        color = FreeEliteColors.AccentCyan,
                        start = Offset(cx, cy - arm),
                        end = Offset(cx, cy + arm),
                        strokeWidth = 2.4.dp.toPx(),
                    )
                }

                // Audio Track Bar below clips
                val audioTop = rowTopPx(rowCount)
                val compStartX = vp.timeToPx(0.0)
                val compEndX = vp.timeToPx(durationMs.toDouble())
                val audioW = max(140.dp.toPx(), compEndX - compStartX)
                drawRoundRect(
                    color = Color(0xFF102A23),
                    topLeft = Offset(compStartX, audioTop),
                    size = Size(audioW, audioTrackHeightPx),
                    cornerRadius = CornerRadius(9.dp.toPx()),
                )
                drawRoundRect(
                    color = FreeEliteColors.AccentGreen.copy(alpha = 0.45f),
                    topLeft = Offset(compStartX, audioTop),
                    size = Size(audioW, audioTrackHeightPx),
                    cornerRadius = CornerRadius(9.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx()),
                )
                val bars = state.waveformBars
                if (bars.isNotEmpty() && durationMs > 0) {
                    val midY = audioTop + audioTrackHeightPx * 0.6f
                    val maxHalf = audioTrackHeightPx * 0.28f
                    bars.forEachIndexed { idx, amp ->
                        val barMs = (idx.toDouble() / bars.size) * durationMs
                        val bx = vp.timeToPx(barMs)
                        if (bx in -4f..(size.width + 4f)) {
                            val isBeat = state.preset.audio?.beatsMs?.any { abs(it - barMs) < 55.0 } == true
                            drawLine(
                                color = if (isBeat) FreeEliteColors.BeatGold else FreeEliteColors.AccentGreen.copy(alpha = 0.6f),
                                start = Offset(bx, midY - maxHalf * amp),
                                end = Offset(bx, midY + maxHalf * amp),
                                strokeWidth = 2.dp.toPx(),
                            )
                        }
                    }
                }
                val audioTitle = state.audioDisplayLabel?.let { "♪ $it" }
                    ?: "♪ Add Music / Beats (${state.preset.audio?.beatsMs?.size ?: 0})"
                val audioText = textMeasurer.measure(
                    text = audioTitle,
                    style = TextStyle(
                        color = FreeEliteColors.AccentGreen,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
                drawText(
                    textLayoutResult = audioText,
                    topLeft = Offset(max(10f, compStartX + 10.dp.toPx()), audioTop + 4.dp.toPx()),
                )
            }

            // Sticky Top Time Ruler
            drawRect(color = FreeEliteColors.BgCanvas, topLeft = Offset.Zero, size = Size(size.width, rulerHeightPx))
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
                    val h = if (tick.isMajor) 8.dp.toPx() else 4.dp.toPx()
                    drawLine(
                        color = if (tick.isMajor) FreeEliteColors.TextSecondary else FreeEliteColors.TextMuted,
                        start = Offset(tx, rulerHeightPx - h),
                        end = Offset(tx, rulerHeightPx),
                        strokeWidth = 1.dp.toPx(),
                    )
                    tick.label?.let { lbl ->
                        val layout = textMeasurer.measure(
                            text = lbl,
                            style = TextStyle(color = FreeEliteColors.TextSecondary, fontSize = 10.sp, fontFamily = FontFamily.Monospace),
                        )
                        drawText(layout, topLeft = Offset(tx + 3.dp.toPx(), 3.dp.toPx()))
                    }
                }
            }

            // Snap guides
            state.activeSnapGuides.filterIsInstance<SnapGuide.VerticalTime>().forEach { guide ->
                val gx = vp.timeToPx(guide.timeMs)
                drawLine(
                    color = FreeEliteColors.SnapGuide,
                    start = Offset(gx, 0f),
                    end = Offset(gx, size.height),
                    strokeWidth = 1.5.dp.toPx(),
                )
            }

            // Playhead line
            val playX = vp.timeToPx(state.playheadMs.toDouble())
            drawLine(
                color = Color.White,
                start = Offset(playX, 0f),
                end = Offset(playX, size.height),
                strokeWidth = 2.dp.toPx(),
            )
            drawCircle(
                color = Color.White,
                radius = 5.dp.toPx(),
                center = Offset(playX, 8.dp.toPx()),
            )
        }
    }
}

private fun packLayersIntoRows(layers: List<Layer>): List<TrackAssignedClip> {
    val rowEnds = mutableListOf<Int>()
    val result = mutableListOf<TrackAssignedClip>()
    layers.forEachIndexed { idx, layer ->
        var assignedRow = rowEnds.indexOfFirst { endMs -> endMs <= layer.startMs }
        if (assignedRow == -1) {
            assignedRow = rowEnds.size
            rowEnds += layer.endMs
        } else {
            rowEnds[assignedRow] = layer.endMs
        }
        result += TrackAssignedClip(layerIndex = idx, layer = layer, rowIndex = assignedRow)
    }
    return result
}
