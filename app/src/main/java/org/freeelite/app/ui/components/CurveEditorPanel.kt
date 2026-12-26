// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Height
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import org.freeelite.app.editor.math.EasingPresets
import org.freeelite.app.editor.math.evaluateNormalized
import org.freeelite.app.editor.model.GraphMode
import org.freeelite.app.editor.model.KeyBeatRef
import org.freeelite.app.editor.model.PropertyChannel
import org.freeelite.app.editor.model.asKeyList
import org.freeelite.app.editor.model.availableChannels
import org.freeelite.app.editor.state.CurveGraphEngine
import org.freeelite.app.editor.state.CurveHitTarget
import org.freeelite.app.editor.state.EditorUiState
import org.freeelite.app.editor.state.SnapGuide
import org.freeelite.app.ui.theme.FreeEliteColors
import org.freeelite.app.ui.theme.TouchTarget
import org.freeelite.model.Ease
import org.freeelite.model.Property

private enum class CurveDragMode {
    NONE,
    OUTGOING_HANDLE,
    INCOMING_HANDLE,
    KEYFRAME_NODE,
    PLAYHEAD,
    PAN_OR_ZOOM,
}

private data class DragHudReadout(
    val xPx: Float,
    val yPx: Float,
    val title: String,
    val subtitle: String,
)

/**
 * Alight Motion-inspired visual Curve Editor:
 * - Clean channel pills + Keyframe stepper (`< ◆ >`) + `Done`
 * - Big tactile 2-handle curve graph with 48dp hit targets & finger-offset HUD
 * - Bottom visual curve thumbnail cards (`Linear`, `Ease In`, `Ease Out`, `Smooth`, `Overshoot`, `Hold`)
 * - Optional `Pro` toggle revealing Speed Graph, Reference Overlay, Auto Height, Fit, Snap & Beat Lock
 */
@Composable
fun CurveEditorPanel(
    state: EditorUiState,
    onDone: () -> Unit,
    onSelectChannel: (PropertyChannel) -> Unit,
    onPrevKey: () -> Unit,
    onNextKey: () -> Unit,
    onToggleSeparateDimensions: () -> Unit,
    onToggleGraphMode: () -> Unit,
    onToggleReferenceGraph: () -> Unit,
    onToggleAutoZoomHeight: () -> Unit,
    onToggleSnap: () -> Unit,
    onFitAll: () -> Unit,
    onFitSelection: () -> Unit,
    onZoomCurve: (fx: Float, fy: Float, zx: Float, zy: Float, w: Float, h: Float) -> Unit,
    onPanCurve: (dx: Float, dy: Float, w: Float, h: Float) -> Unit,
    onSelectKeyAndSegment: (keyIdx: Int?, segIdx: Int?) -> Unit,
    onBeginDrag: () -> Unit,
    onCommitDrag: () -> Unit,
    onCancelDrag: () -> Unit,
    onDragKeyframe: (keyIdx: Int, rawTimeMs: Double, rawValue: Double, w: Float, h: Float, snapPx: Float) -> Boolean,
    onDragBezierHandle: (segIdx: Int, isOutgoing: Boolean, dragTimeMs: Double, dragValue: Double, w: Float, h: Float) -> Unit,
    onScrubPlayheadMs: (Int) -> Unit,
    onApplyEase: (Ease) -> Unit,
    onCycleMirrorMode: () -> Unit,
    onAddOrToggleKey: () -> Unit,
    onDeleteSelectedKey: () -> Unit,
    onToggleBeatLock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val textMeasurer = rememberTextMeasurer()

    var canvasW by remember { mutableFloatStateOf(1f) }
    var canvasH by remember { mutableFloatStateOf(1f) }
    var dragHud by remember { mutableStateOf<DragHudReadout?>(null) }
    var showAdvancedBar by remember { mutableStateOf(false) }

    val latestState by rememberUpdatedState(state)
    val hitRadiusPx = with(density) { 24.dp.toPx() } // 48dp invisible touch target
    val snapThresholdPx = with(density) { 10.dp.toPx() }

    val channels = remember(state.selectedLayer, state.effectsSpec) {
        state.selectedLayer.availableChannels(state.effectsSpec)
    }

    val activeColor = channelColor(state.selectedChannel)
    val activeKeys = remember(state.selectedProperty) {
        state.selectedProperty.asKeyList()
    }
    val selectedSegmentEase = remember(activeKeys, state.selectedSegmentIndex, state.selectedKeyIndex) {
        val segIdx = state.selectedSegmentIndex ?: state.selectedKeyIndex
        if (segIdx != null && segIdx in 0 until activeKeys.lastIndex) activeKeys[segIdx].ease else null
    }
    val selectedKeyBeatLocked = remember(state.activeDocument.beatLinks, state.selectedLayer.id, state.selectedChannel.id, activeKeys, state.selectedKeyIndex) {
        val idx = state.selectedKeyIndex ?: return@remember false
        val k = activeKeys.getOrNull(idx) ?: return@remember false
        KeyBeatRef(state.selectedLayer.id, state.selectedChannel.id, k.timeMs) in state.activeDocument.beatLinks
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(FreeEliteColors.SurfaceDark),
    ) {
        // Top Header: Channel pills + Keyframe stepper + Pro + Done
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .background(FreeEliteColors.SurfaceElevated)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                channels.forEach { ch ->
                    val isSelected = ch.id == state.selectedChannel.id
                    val chColor = channelColor(ch)
                    Surface(
                        onClick = { onSelectChannel(ch) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) chColor.copy(alpha = 0.2f) else FreeEliteColors.SurfaceCard,
                        border = BorderStroke(1.dp, if (isSelected) chColor else FreeEliteColors.BorderSubtle),
                        modifier = Modifier.height(32.dp),
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 9.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = ch.shortLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSelected) chColor else FreeEliteColors.TextSecondary,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.width(4.dp))

            // Keyframe stepper `< ◆ >`
            IconButton(onClick = onPrevKey, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous Keyframe", tint = FreeEliteColors.TextSecondary)
            }
            Surface(
                onClick = onAddOrToggleKey,
                shape = RoundedCornerShape(8.dp),
                color = FreeEliteColors.AccentAmber.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, FreeEliteColors.AccentAmber),
                modifier = Modifier.height(32.dp),
            ) {
                Box(modifier = Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    Text("◆", color = FreeEliteColors.AccentAmber, fontSize = 12.sp)
                }
            }
            IconButton(onClick = onNextKey, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.ChevronRight, contentDescription = "Next Keyframe", tint = FreeEliteColors.TextSecondary)
            }

            Surface(
                onClick = { showAdvancedBar = !showAdvancedBar },
                shape = RoundedCornerShape(8.dp),
                color = if (showAdvancedBar) FreeEliteColors.AccentViolet.copy(alpha = 0.2f) else FreeEliteColors.SurfaceCard,
                border = BorderStroke(1.dp, if (showAdvancedBar) FreeEliteColors.AccentViolet else FreeEliteColors.BorderSubtle),
                modifier = Modifier.height(32.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = "Pro Controls", tint = FreeEliteColors.AccentViolet, modifier = Modifier.size(13.dp))
                    Text("Pro", style = MaterialTheme.typography.labelSmall, color = FreeEliteColors.AccentViolet)
                }
            }

            Spacer(Modifier.width(4.dp))

            Surface(
                onClick = onDone,
                shape = RoundedCornerShape(8.dp),
                color = FreeEliteColors.AccentCyan,
                modifier = Modifier.height(32.dp),
            ) {
                Box(modifier = Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, contentDescription = "Done", tint = Color(0xFF06131D), modifier = Modifier.size(18.dp))
                }
            }
        }

        // Optional Pro Controls Row (Value/Speed, Ref, Auto Y, Fit, Snap, Beat Lock, Handle Mirror)
        if (showAdvancedBar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .background(FreeEliteColors.SurfaceDark)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                GraphMiniPill(
                    label = if (state.graphMode == GraphMode.VALUE) "Value" else "Speed",
                    icon = Icons.Rounded.AutoGraph,
                    active = true,
                    tint = FreeEliteColors.AccentViolet,
                    onClick = onToggleGraphMode,
                )
                GraphMiniPill(
                    label = "Ref",
                    icon = Icons.Rounded.Visibility,
                    active = state.showReferenceGraph,
                    tint = FreeEliteColors.ReferenceOverlay,
                    onClick = onToggleReferenceGraph,
                )
                GraphMiniPill(
                    label = "Auto Y",
                    icon = Icons.Rounded.Height,
                    active = state.autoZoomHeight,
                    tint = FreeEliteColors.AccentCyan,
                    onClick = onToggleAutoZoomHeight,
                )
                GraphMiniPill(
                    label = "Fit",
                    icon = Icons.Rounded.FitScreen,
                    active = false,
                    tint = FreeEliteColors.TextSecondary,
                    onClick = onFitAll,
                )
                GraphMiniPill(
                    label = "Fit Sel",
                    active = false,
                    tint = FreeEliteColors.TextSecondary,
                    onClick = onFitSelection,
                )
                GraphMiniPill(
                    label = "Snap",
                    icon = Icons.Rounded.CenterFocusStrong,
                    active = state.snapEnabled,
                    tint = FreeEliteColors.SnapGuide,
                    onClick = onToggleSnap,
                )
                GraphMiniPill(
                    label = state.handleMirrorMode.label,
                    icon = Icons.Rounded.Link,
                    active = true,
                    tint = FreeEliteColors.AccentAmber,
                    onClick = onCycleMirrorMode,
                )
                GraphMiniPill(
                    label = if (selectedKeyBeatLocked) "Beat Locked" else "Beat Lock",
                    icon = Icons.Rounded.MusicNote,
                    active = selectedKeyBeatLocked,
                    tint = FreeEliteColors.BeatGold,
                    onClick = onToggleBeatLock,
                )
                if (state.selectedChannel == PropertyChannel.TransformX || state.selectedChannel == PropertyChannel.TransformY) {
                    GraphMiniPill(
                        label = if (state.separateDimensions) "Sep X/Y" else "X+Y",
                        active = !state.separateDimensions,
                        tint = FreeEliteColors.AccentGreen,
                        onClick = onToggleSeparateDimensions,
                    )
                }
                if (state.selectedKeyIndex != null && state.selectedProperty is Property.Animated) {
                    GraphMiniPill(
                        label = "Del Key",
                        icon = Icons.Rounded.DeleteOutline,
                        active = true,
                        tint = FreeEliteColors.AccentCoral,
                        onClick = onDeleteSelectedKey,
                    )
                }
            }
        }

        // Pure Compose Canvas Curve Graph
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .background(FreeEliteColors.BgCanvas, RoundedCornerShape(12.dp))
                .onSizeChanged {
                    canvasW = it.width.toFloat().coerceAtLeast(1f)
                    canvasH = it.height.toFloat().coerceAtLeast(1f)
                }
                .clipToBounds()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val downPos = firstDown.position
                        val st = latestState
                        val keys = st.selectedProperty.asKeyList()
                        val vp = st.curveViewport

                        var dragMode = CurveDragMode.NONE
                        var activeKeyIdx = -1
                        var activeSegIdx = -1
                        var activePointerId: PointerId = firstDown.id
                        var lastSnapKey: String? = null

                        val hit = CurveGraphEngine.hitTest(
                            tapX = downPos.x,
                            tapY = downPos.y,
                            keys = keys,
                            selectedKeyIndex = st.selectedKeyIndex,
                            selectedSegmentIndex = st.selectedSegmentIndex,
                            playheadLayerMs = st.layerRelativePlayheadMs,
                            viewport = vp,
                            mode = st.graphMode,
                            widthPx = canvasW,
                            heightPx = canvasH,
                            hitRadiusPx = hitRadiusPx,
                        )

                        when (hit) {
                            is CurveHitTarget.OutgoingHandle -> {
                                activeSegIdx = hit.segmentStartKeyIndex
                                onSelectKeyAndSegment(activeSegIdx, activeSegIdx)
                                onBeginDrag()
                                dragMode = CurveDragMode.OUTGOING_HANDLE
                            }
                            is CurveHitTarget.IncomingHandle -> {
                                activeSegIdx = hit.segmentStartKeyIndex
                                onSelectKeyAndSegment(activeSegIdx + 1, activeSegIdx)
                                onBeginDrag()
                                dragMode = CurveDragMode.INCOMING_HANDLE
                            }
                            is CurveHitTarget.KeyframeNode -> {
                                activeKeyIdx = hit.keyIndex
                                val seg = if (keys.size >= 2) activeKeyIdx.coerceAtMost(keys.lastIndex - 1) else null
                                onSelectKeyAndSegment(activeKeyIdx, seg)
                                onBeginDrag()
                                dragMode = CurveDragMode.KEYFRAME_NODE
                            }
                            CurveHitTarget.Playhead -> {
                                dragMode = CurveDragMode.PLAYHEAD
                            }
                            is CurveHitTarget.SegmentBody -> {
                                onSelectKeyAndSegment(hit.segmentStartKeyIndex, hit.segmentStartKeyIndex)
                                dragMode = CurveDragMode.PAN_OR_ZOOM
                            }
                            null -> {
                                dragMode = CurveDragMode.PAN_OR_ZOOM
                            }
                        }

                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break

                            if (pressed.size >= 2) {
                                if (dragMode == CurveDragMode.KEYFRAME_NODE ||
                                    dragMode == CurveDragMode.OUTGOING_HANDLE ||
                                    dragMode == CurveDragMode.INCOMING_HANDLE
                                ) {
                                    onCancelDrag()
                                }
                                dragHud = null
                                dragMode = CurveDragMode.PAN_OR_ZOOM
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = false)
                                if (abs(zoom - 1f) > 0.002f) {
                                    onZoomCurve(centroid.x, centroid.y, zoom, zoom, canvasW, canvasH)
                                }
                                if (abs(pan.x) > 0.5f || abs(pan.y) > 0.5f) {
                                    onPanCurve(pan.x, pan.y, canvasW, canvasH)
                                }
                                event.changes.forEach { it.consume() }
                            } else {
                                val change = pressed.firstOrNull { it.id == activePointerId } ?: pressed.first()
                                activePointerId = change.id
                                val pos = change.position
                                val cur = latestState
                                val curVp = cur.curveViewport

                                when (dragMode) {
                                    CurveDragMode.KEYFRAME_NODE -> {
                                        val rawT = curVp.pxToTime(pos.x, canvasW)
                                        val rawV = curVp.pxToValue(pos.y, canvasH)
                                        val snappedNew = onDragKeyframe(activeKeyIdx, rawT, rawV, canvasW, canvasH, snapThresholdPx)
                                        val updatedKey = latestState.selectedKeys.getOrNull(activeKeyIdx)
                                        if (snappedNew) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        if (updatedKey != null) {
                                            dragHud = DragHudReadout(
                                                xPx = curVp.timeToPx(updatedKey.timeMs.toDouble(), canvasW),
                                                yPx = curVp.valueToPx(
                                                    if (cur.graphMode == GraphMode.VALUE) updatedKey.value else 0.0,
                                                    canvasH,
                                                ),
                                                title = "${updatedKey.timeMs}ms · ${formatCompactNum(updatedKey.value)}",
                                                subtitle = cur.selectedChannel.shortLabel,
                                            )
                                        }
                                        change.consume()
                                    }
                                    CurveDragMode.OUTGOING_HANDLE, CurveDragMode.INCOMING_HANDLE -> {
                                        val isOut = dragMode == CurveDragMode.OUTGOING_HANDLE
                                        val dragT = curVp.pxToTime(pos.x, canvasW)
                                        val dragV = curVp.pxToValue(pos.y, canvasH)
                                        onDragBezierHandle(activeSegIdx, isOut, dragT, dragV, canvasW, canvasH)
                                        val segEase = latestState.selectedKeys.getOrNull(activeSegIdx)?.ease as? Ease.Bezier
                                        val handles = CurveGraphEngine.segmentHandles(latestState.selectedKeys, activeSegIdx, cur.graphMode)
                                        val hx = handles?.let { curVp.timeToPx(if (isOut) it.outTimeMs else it.inTimeMs, canvasW) } ?: pos.x
                                        val hy = handles?.let { curVp.valueToPx(if (isOut) it.outValue else it.inValue, canvasH) } ?: pos.y
                                        if (segEase != null) {
                                            dragHud = DragHudReadout(
                                                xPx = hx,
                                                yPx = hy,
                                                title = "Curve [%.2f, %.2f]".format(
                                                    if (isOut) segEase.x1 else segEase.x2,
                                                    if (isOut) segEase.y1 else segEase.y2,
                                                ),
                                                subtitle = if (handles?.isFlatSegment == true) "Same start & end value" else "Drag to shape curve",
                                            )
                                        }
                                        change.consume()
                                    }
                                    CurveDragMode.PLAYHEAD -> {
                                        val relMs = curVp.pxToTime(pos.x, canvasW)
                                        val compMs = (cur.selectedLayer.startMs + relMs).roundToInt()
                                        onScrubPlayheadMs(compMs)
                                        change.consume()
                                    }
                                    CurveDragMode.PAN_OR_ZOOM -> {
                                        val delta = change.position - change.previousPosition
                                        if (abs(delta.x) > 0.25f || abs(delta.y) > 0.25f) {
                                            onPanCurve(delta.x, delta.y, canvasW, canvasH)
                                        }
                                        change.consume()
                                    }
                                    CurveDragMode.NONE -> Unit
                                }
                                val snapKey = latestState.activeSnapGuides.firstOrNull()?.toString()
                                if (snapKey != null && snapKey != lastSnapKey && dragMode == CurveDragMode.KEYFRAME_NODE) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                lastSnapKey = snapKey
                            }
                        } while (event.changes.any { it.pressed })

                        dragHud = null
                        if (dragMode == CurveDragMode.KEYFRAME_NODE ||
                            dragMode == CurveDragMode.OUTGOING_HANDLE ||
                            dragMode == CurveDragMode.INCOMING_HANDLE
                        ) {
                            onCommitDrag()
                        }
                    }
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val vp = state.curveViewport
                val layer = state.selectedLayer
                val layerDuration = (layer.endMs - layer.startMs).coerceAtLeast(1)

                // Shade outside clip bounds
                val layerStartX = vp.timeToPx(0.0, size.width)
                val layerEndX = vp.timeToPx(layerDuration.toDouble(), size.width)
                if (layerStartX > 0f) {
                    drawRect(
                        color = Color.Black.copy(alpha = 0.35f),
                        topLeft = Offset.Zero,
                        size = Size(layerStartX.coerceAtMost(size.width), size.height),
                    )
                }
                if (layerEndX < size.width) {
                    val left = layerEndX.coerceAtLeast(0f)
                    drawRect(
                        color = Color.Black.copy(alpha = 0.35f),
                        topLeft = Offset(left, 0f),
                        size = Size(size.width - left, size.height),
                    )
                }

                // Clean grid lines
                val gridRows = 4
                for (r in 1 until gridRows) {
                    val frac = r.toFloat() / gridRows
                    val gy = frac * size.height
                    drawLine(
                        color = FreeEliteColors.BorderSubtle.copy(alpha = 0.4f),
                        start = Offset(0f, gy),
                        end = Offset(size.width, gy),
                        strokeWidth = 1.dp.toPx(),
                    )
                    if (showAdvancedBar) {
                        val valAtLine = vp.minValue + (1f - frac) * vp.valueSpan
                        val label = textMeasurer.measure(
                            text = formatCompactNum(valAtLine),
                            style = TextStyle(color = FreeEliteColors.TextMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace),
                        )
                        drawText(label, topLeft = Offset(6.dp.toPx(), gy - label.size.height - 2.dp.toPx()))
                    }
                }

                // Reference Graph Overlay when toggled in Pro
                if (state.showReferenceGraph && activeKeys.size >= 2) {
                    val refMode = if (state.graphMode == GraphMode.VALUE) GraphMode.SPEED else GraphMode.VALUE
                    val refSamples = CurveGraphEngine.sampleCurve(activeKeys, refMode, vp.minTimeMs, vp.maxTimeMs, 24)
                    val (refMin, refMax) = CurveGraphEngine.computeAutoValueBounds(listOf(activeKeys), refMode, vp.minTimeMs, vp.maxTimeMs, 0.4)
                    val refSpan = (refMax - refMin).coerceAtLeast(1e-3)
                    if (refSamples.size >= 2) {
                        val refPath = Path()
                        refSamples.forEachIndexed { idx, pt ->
                            val rx = vp.timeToPx(pt.timeMs, size.width)
                            val ry = (size.height - ((pt.value - refMin) / refSpan) * size.height).toFloat()
                            if (idx == 0) refPath.moveTo(rx, ry) else refPath.lineTo(rx, ry)
                        }
                        drawPath(
                            path = refPath,
                            color = FreeEliteColors.ReferenceOverlay.copy(alpha = 0.3f),
                            style = Stroke(width = 1.6.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f)),
                        )
                    }
                }

                // Active curve polyline
                val curvePts = CurveGraphEngine.sampleCurve(activeKeys, state.graphMode, vp.minTimeMs, vp.maxTimeMs, 28)
                if (curvePts.size >= 2) {
                    val mainPath = Path()
                    curvePts.forEachIndexed { idx, pt ->
                        val px = vp.timeToPx(pt.timeMs, size.width)
                        val py = vp.valueToPx(pt.value, size.height)
                        if (idx == 0) mainPath.moveTo(px, py) else mainPath.lineTo(px, py)
                    }
                    drawPath(
                        path = mainPath,
                        color = activeColor,
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                    )
                }

                // Bezier tangent handles
                val candidateSegments = buildSet {
                    state.selectedSegmentIndex?.takeIf { it in 0 until activeKeys.lastIndex }?.let { add(it) }
                    state.selectedKeyIndex?.let { kIdx ->
                        if (kIdx in 0 until activeKeys.lastIndex) add(kIdx)
                        if (kIdx - 1 in 0 until activeKeys.lastIndex) add(kIdx - 1)
                    }
                }
                for (segIdx in candidateSegments) {
                    val handles = CurveGraphEngine.segmentHandles(activeKeys, segIdx, state.graphMode) ?: continue
                    val a = activeKeys[segIdx]
                    val b = activeKeys[segIdx + 1]
                    val ax = vp.timeToPx(a.timeMs.toDouble(), size.width)
                    val ay = vp.valueToPx(if (state.graphMode == GraphMode.VALUE) a.value else 0.0, size.height)
                    val bx = vp.timeToPx(b.timeMs.toDouble(), size.width)
                    val by = vp.valueToPx(if (state.graphMode == GraphMode.VALUE) b.value else 0.0, size.height)
                    val outX = vp.timeToPx(handles.outTimeMs, size.width)
                    val outY = vp.valueToPx(handles.outValue, size.height)
                    val inX = vp.timeToPx(handles.inTimeMs, size.width)
                    val inY = vp.valueToPx(handles.inValue, size.height)

                    drawLine(
                        color = Color.White.copy(alpha = 0.65f),
                        start = Offset(ax, ay),
                        end = Offset(outX, outY),
                        strokeWidth = 1.8.dp.toPx(),
                    )
                    drawLine(
                        color = Color.White.copy(alpha = 0.65f),
                        start = Offset(bx, by),
                        end = Offset(inX, inY),
                        strokeWidth = 1.8.dp.toPx(),
                    )

                    val handleR = 7.dp.toPx()
                    drawCircle(color = FreeEliteColors.AccentAmber.copy(alpha = 0.25f), radius = handleR + 5f, center = Offset(outX, outY))
                    drawCircle(color = FreeEliteColors.AccentAmber, radius = handleR, center = Offset(outX, outY))
                    drawCircle(color = FreeEliteColors.AccentAmber.copy(alpha = 0.25f), radius = handleR + 5f, center = Offset(inX, inY))
                    drawCircle(color = FreeEliteColors.AccentAmber, radius = handleR, center = Offset(inX, inY))
                }

                // Keyframe diamonds
                val nodeR = TouchTarget.KeyNodeVisualRadius.toPx()
                activeKeys.forEachIndexed { idx, key ->
                    val kx = vp.timeToPx(key.timeMs.toDouble(), size.width)
                    val ky = vp.valueToPx(if (state.graphMode == GraphMode.VALUE) key.value else 0.0, size.height)
                    val isSelected = idx == state.selectedKeyIndex
                    val diamond = Path().apply {
                        val r = if (isSelected) nodeR * 1.35f else nodeR
                        moveTo(kx, ky - r)
                        lineTo(kx + r, ky)
                        lineTo(kx, ky + r)
                        lineTo(kx - r, ky)
                        close()
                    }
                    drawPath(path = diamond, color = if (isSelected) Color.White else activeColor)
                    drawPath(path = diamond, color = activeColor, style = Stroke(width = 1.8.dp.toPx()))
                }

                // Snap guides
                state.activeSnapGuides.forEach { guide ->
                    when (guide) {
                        is SnapGuide.VerticalTime -> {
                            val gx = vp.timeToPx(guide.timeMs, size.width)
                            drawLine(FreeEliteColors.SnapGuide, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1.4.dp.toPx())
                        }
                        is SnapGuide.HorizontalValue -> {
                            val gy = vp.valueToPx(guide.value, size.height)
                            drawLine(FreeEliteColors.SnapGuide, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1.4.dp.toPx())
                        }
                    }
                }

                // Playhead line
                val playX = vp.timeToPx(state.layerRelativePlayheadMs, size.width)
                drawLine(Color.White.copy(alpha = 0.85f), Offset(playX, 0f), Offset(playX, size.height), strokeWidth = 1.6.dp.toPx())
            }

            if (activeKeys.size < 2) {
                Surface(
                    color = FreeEliteColors.SurfaceCard.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.align(Alignment.Center),
                ) {
                    Text(
                        text = "Tap any curve card below to animate",
                        style = MaterialTheme.typography.bodySmall,
                        color = FreeEliteColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            dragHud?.let { hud ->
                val offsetX = (hud.xPx - with(density) { 75.dp.toPx() })
                    .coerceIn(8f, (canvasW - with(density) { 160.dp.toPx() }).coerceAtLeast(8f))
                val offsetY = (hud.yPx - with(density) { 64.dp.toPx() })
                    .coerceIn(8f, (canvasH - with(density) { 50.dp.toPx() }).coerceAtLeast(8f))
                Surface(
                    color = FreeEliteColors.SurfaceCard.copy(alpha = 0.95f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, FreeEliteColors.AccentCyan),
                    modifier = Modifier.offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) },
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)) {
                        Text(hud.title, style = MaterialTheme.typography.labelMedium, color = FreeEliteColors.TextPrimary)
                        Text(hud.subtitle, style = MaterialTheme.typography.labelSmall, color = FreeEliteColors.AccentCyan)
                    }
                }
            }
        }

        // Alight Motion-style Visual Curve Preset Cards (drawn curve icons!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .background(FreeEliteColors.SurfaceElevated)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EasingPresets.chipStripPresets.forEach { preset ->
                val isCurrent = selectedSegmentEase != null && EasingPresets.matchPreset(selectedSegmentEase)?.id == preset.id
                val borderColor = if (isCurrent) FreeEliteColors.AccentCyan else FreeEliteColors.BorderSubtle
                Surface(
                    onClick = { onApplyEase(preset.ease) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isCurrent) FreeEliteColors.AccentCyan.copy(alpha = 0.16f) else FreeEliteColors.SurfaceCard,
                    border = BorderStroke(if (isCurrent) 1.5.dp else 1.dp, borderColor),
                    modifier = Modifier
                        .width(66.dp)
                        .height(54.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        MiniCurveThumbnail(
                            ease = preset.ease,
                            color = if (isCurrent) FreeEliteColors.AccentCyan else FreeEliteColors.TextPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp),
                        )
                        Text(
                            text = preset.shortLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = if (isCurrent) FreeEliteColors.AccentCyan else FreeEliteColors.TextSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniCurveThumbnail(
    ease: Ease,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val pad = 4.dp.toPx()
        val w = (size.width - pad * 2f).coerceAtLeast(4f)
        val h = (size.height - pad * 2f).coerceAtLeast(4f)
        val path = Path()
        val steps = 16
        for (i in 0..steps) {
            val p = i.toDouble() / steps
            val yNorm = ease.evaluateNormalized(p).coerceIn(-0.35, 1.35)
            val x = pad + (p * w).toFloat()
            val y = pad + ((1.0 - yNorm) * h).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun GraphMiniPill(
    label: String,
    active: Boolean,
    tint: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (active) tint.copy(alpha = 0.18f) else FreeEliteColors.SurfaceCard,
        border = BorderStroke(1.dp, if (active) tint else FreeEliteColors.BorderSubtle),
        modifier = Modifier.height(30.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = if (active) tint else FreeEliteColors.TextSecondary, modifier = Modifier.size(13.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) tint else FreeEliteColors.TextSecondary,
            )
        }
    }
}

fun channelColor(channel: PropertyChannel): Color = when (channel) {
    PropertyChannel.TransformX -> FreeEliteColors.CurveX
    PropertyChannel.TransformY -> FreeEliteColors.CurveY
    PropertyChannel.TransformScale -> FreeEliteColors.CurveScale
    PropertyChannel.TransformRotation -> FreeEliteColors.CurveRotation
    PropertyChannel.Opacity -> FreeEliteColors.CurveOpacity
    is PropertyChannel.EffectNumber -> FreeEliteColors.CurveEffect
}

private fun formatCompactNum(v: Double): String {
    val a = abs(v)
    return when {
        a >= 100.0 -> "%.0f".format(v)
        a >= 10.0 -> "%.1f".format(v)
        else -> "%.2f".format(v)
    }
}
