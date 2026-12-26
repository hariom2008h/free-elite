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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Height
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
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
import org.freeelite.app.editor.math.HandleMirrorMode
import org.freeelite.app.editor.math.toDisplayLabel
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

@Composable
fun CurveEditorPanel(
    state: EditorUiState,
    onSelectChannel: (PropertyChannel) -> Unit,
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
        // Row 1: Property Channels + Separate Dimensions + Value/Speed Toggle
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
            channels.forEach { ch ->
                val isSelected = ch.id == state.selectedChannel.id
                val chColor = channelColor(ch)
                val isAnimated = state.selectedLayer.let { l ->
                    when (ch) {
                        PropertyChannel.TransformX -> l.x is Property.Animated
                        PropertyChannel.TransformY -> l.y is Property.Animated
                        PropertyChannel.TransformScale -> l.scale is Property.Animated
                        PropertyChannel.TransformRotation -> l.rotation is Property.Animated
                        PropertyChannel.Opacity -> l.opacity is Property.Animated
                        is PropertyChannel.EffectNumber ->
                            l.effects.getOrNull(ch.effectIndex)?.numbers?.get(ch.paramName) is Property.Animated
                    }
                }
                Surface(
                    onClick = { onSelectChannel(ch) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) chColor.copy(alpha = 0.2f) else FreeEliteColors.SurfaceCard,
                    border = BorderStroke(1.dp, if (isSelected) chColor else FreeEliteColors.BorderSubtle),
                    modifier = Modifier.height(36.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isAnimated) {
                            Text("◆ ", color = chColor, fontSize = 9.sp)
                        }
                        Text(
                            text = ch.shortLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSelected) chColor else FreeEliteColors.TextSecondary,
                        )
                    }
                }
            }

            if (state.selectedChannel == PropertyChannel.TransformX || state.selectedChannel == PropertyChannel.TransformY) {
                Surface(
                    onClick = onToggleSeparateDimensions,
                    shape = RoundedCornerShape(10.dp),
                    color = if (state.separateDimensions) FreeEliteColors.SurfaceCard else FreeEliteColors.AccentGreen.copy(alpha = 0.16f),
                    border = BorderStroke(
                        1.dp,
                        if (state.separateDimensions) FreeEliteColors.BorderSubtle else FreeEliteColors.AccentGreen,
                    ),
                    modifier = Modifier.height(36.dp),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (state.separateDimensions) "Sep X/Y" else "X+Y View",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (state.separateDimensions) FreeEliteColors.TextSecondary else FreeEliteColors.AccentGreen,
                        )
                    }
                }
            }

            Spacer(Modifier.width(4.dp))

            // Value vs Speed single toggle (Section 4.1)
            Surface(
                onClick = onToggleGraphMode,
                shape = RoundedCornerShape(10.dp),
                color = FreeEliteColors.AccentViolet.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, FreeEliteColors.AccentViolet),
                modifier = Modifier.height(36.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoGraph,
                        contentDescription = null,
                        tint = FreeEliteColors.AccentViolet,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = if (state.graphMode == GraphMode.VALUE) "Value Graph" else "Speed Graph",
                        style = MaterialTheme.typography.labelMedium,
                        color = FreeEliteColors.AccentViolet,
                    )
                }
            }
        }

        // Row 2: Graph Viewport Controls (Ref Overlay, Auto-Zoom Height, Fit All/Sel, Snap, Key, Beat-Lock)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .background(FreeEliteColors.SurfaceDark)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GraphMiniPill(
                label = "Ref",
                icon = Icons.Rounded.Visibility,
                active = state.showReferenceGraph,
                tint = FreeEliteColors.ReferenceOverlay,
                onClick = onToggleReferenceGraph,
            )
            GraphMiniPill(
                label = "Auto H",
                icon = Icons.Rounded.Height,
                active = state.autoZoomHeight,
                tint = FreeEliteColors.AccentCyan,
                onClick = onToggleAutoZoomHeight,
            )
            GraphMiniPill(
                label = "Fit All",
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
                label = "◆ Key",
                active = false,
                tint = FreeEliteColors.AccentAmber,
                onClick = onAddOrToggleKey,
            )
            GraphMiniPill(
                label = if (selectedKeyBeatLocked) "Beat Locked" else "Beat Lock",
                icon = Icons.Rounded.MusicNote,
                active = selectedKeyBeatLocked,
                tint = FreeEliteColors.BeatGold,
                onClick = onToggleBeatLock,
            )
        }

        // Pure Compose Canvas Curve Graph
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(FreeEliteColors.BgCanvas)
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
                                            val snapTag = latestState.activeSnapGuides.joinToString(" · ") { guide ->
                                                when (guide) {
                                                    is SnapGuide.VerticalTime -> guide.label
                                                    is SnapGuide.HorizontalValue -> guide.label
                                                }
                                            }
                                            dragHud = DragHudReadout(
                                                xPx = curVp.timeToPx(updatedKey.timeMs.toDouble(), canvasW),
                                                yPx = curVp.valueToPx(
                                                    if (cur.graphMode == GraphMode.VALUE) updatedKey.value else 0.0,
                                                    canvasH,
                                                ),
                                                title = "t: ${updatedKey.timeMs}ms · v: ${formatCompactNum(updatedKey.value)}",
                                                subtitle = if (snapTag.isNotEmpty()) "Snap: $snapTag" else cur.selectedChannel.shortLabel,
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
                                                title = "[%.2f, %.2f, %.2f, %.2f]".format(segEase.x1, segEase.y1, segEase.x2, segEase.y2),
                                                subtitle = if (handles?.isFlatSegment == true) {
                                                    "Flat segment · ${cur.handleMirrorMode.label}"
                                                } else {
                                                    "${cur.graphMode.label} · ${cur.handleMirrorMode.label}"
                                                },
                                            )
                                        }
                                        change.consume()
                                    }
                                    CurveDragMode.PLAYHEAD -> {
                                        val relMs = curVp.pxToTime(pos.x, canvasW)
                                        val compMs = (cur.selectedLayer.startMs + relMs).roundToInt()
                                        onScrubPlayheadMs(compMs)
                                        dragHud = DragHudReadout(
                                            xPx = pos.x,
                                            yPx = 42f,
                                            title = "Playhead ${compMs}ms",
                                            subtitle = "Layer t = ${relMs.roundToInt()}ms",
                                        )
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

                // Shade outside active layer range [0..layerDuration]
                val layerStartX = vp.timeToPx(0.0, size.width)
                val layerEndX = vp.timeToPx(layerDuration.toDouble(), size.width)
                if (layerStartX > 0f) {
                    drawRect(
                        color = Color.Black.copy(alpha = 0.4f),
                        topLeft = Offset.Zero,
                        size = Size(layerStartX.coerceAtMost(size.width), size.height),
                    )
                }
                if (layerEndX < size.width) {
                    val left = layerEndX.coerceAtLeast(0f)
                    drawRect(
                        color = Color.Black.copy(alpha = 0.4f),
                        topLeft = Offset(left, 0f),
                        size = Size(size.width - left, size.height),
                    )
                }

                // Horizontal grid lines & left axis labels
                val gridRows = 4
                for (r in 0..gridRows) {
                    val frac = r.toFloat() / gridRows
                    val valAtLine = vp.minValue + (1f - frac) * vp.valueSpan
                    val gy = frac * size.height
                    drawLine(
                        color = if (abs(valAtLine) < vp.valueSpan * 0.03) {
                            FreeEliteColors.BorderStrong
                        } else {
                            FreeEliteColors.BorderSubtle.copy(alpha = 0.45f)
                        },
                        start = Offset(0f, gy),
                        end = Offset(size.width, gy),
                        strokeWidth = 1.dp.toPx(),
                    )
                    if (r in 1 until gridRows) {
                        val label = textMeasurer.measure(
                            text = formatCompactNum(valAtLine),
                            style = TextStyle(
                                color = FreeEliteColors.TextMuted,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                            ),
                        )
                        drawText(label, topLeft = Offset(6.dp.toPx(), gy - label.size.height - 2.dp.toPx()))
                    }
                }

                // Beat vertical lines (converted to layer-relative ms)
                state.preset.audio?.beatsMs?.forEachIndexed { idx, beatMs ->
                    val relBeat = (beatMs - layer.startMs).toDouble()
                    val bx = vp.timeToPx(relBeat, size.width)
                    if (bx in -8f..(size.width + 8f)) {
                        drawLine(
                            color = FreeEliteColors.BeatGold.copy(alpha = 0.28f),
                            start = Offset(bx, 0f),
                            end = Offset(bx, size.height),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
                        )
                        val bText = textMeasurer.measure(
                            text = "B${idx + 1}",
                            style = TextStyle(
                                color = FreeEliteColors.BeatGold.copy(alpha = 0.7f),
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                            ),
                        )
                        drawText(bText, topLeft = Offset(bx + 3.dp.toPx(), 4.dp.toPx()))
                    }
                }

                // Reference Graph Overlay (faint opposite graph + right-side gray scale, Section 4.1)
                if (state.showReferenceGraph && activeKeys.size >= 2) {
                    val refMode = if (state.graphMode == GraphMode.VALUE) GraphMode.SPEED else GraphMode.VALUE
                    val refSamples = CurveGraphEngine.sampleCurve(
                        keys = activeKeys,
                        mode = refMode,
                        minTimeMs = vp.minTimeMs,
                        maxTimeMs = vp.maxTimeMs,
                        stepsPerSegment = 24,
                    )
                    val (refMin, refMax) = CurveGraphEngine.computeAutoValueBounds(
                        keysList = listOf(activeKeys),
                        mode = refMode,
                        visibleMinTimeMs = vp.minTimeMs,
                        visibleMaxTimeMs = vp.maxTimeMs,
                        minSpanFloor = 0.4,
                    )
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
                            color = FreeEliteColors.ReferenceOverlay.copy(alpha = 0.28f),
                            style = Stroke(
                                width = 1.6.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f),
                            ),
                        )
                        // Right-side gray scale
                        val unitSuffix = if (refMode == GraphMode.SPEED) "/s" else ""
                        for (r in 1 until gridRows) {
                            val frac = r.toFloat() / gridRows
                            val refVal = refMin + (1f - frac) * refSpan
                            val gy = frac * size.height
                            val label = textMeasurer.measure(
                                text = "${formatCompactNum(refVal)}$unitSuffix",
                                style = TextStyle(
                                    color = FreeEliteColors.ReferenceOverlay.copy(alpha = 0.55f),
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace,
                                ),
                            )
                            drawText(
                                label,
                                topLeft = Offset(size.width - label.size.width - 6.dp.toPx(), gy - label.size.height - 2.dp.toPx()),
                            )
                        }
                    }
                }

                // Combined X+Y companion curve when Separate Dimensions is OFF
                if (!state.separateDimensions &&
                    (state.selectedChannel == PropertyChannel.TransformX || state.selectedChannel == PropertyChannel.TransformY)
                ) {
                    val siblingChannel = if (state.selectedChannel == PropertyChannel.TransformX) {
                        PropertyChannel.TransformY
                    } else {
                        PropertyChannel.TransformX
                    }
                    val siblingProp = if (siblingChannel == PropertyChannel.TransformY) layer.y else layer.x
                    val siblingKeys = siblingProp.asKeyList()
                    val siblingPts = CurveGraphEngine.sampleCurve(siblingKeys, state.graphMode, vp.minTimeMs, vp.maxTimeMs)
                    if (siblingPts.size >= 2) {
                        val sibPath = Path()
                        siblingPts.forEachIndexed { idx, pt ->
                            val sx = vp.timeToPx(pt.timeMs, size.width)
                            val sy = vp.valueToPx(pt.value, size.height)
                            if (idx == 0) sibPath.moveTo(sx, sy) else sibPath.lineTo(sx, sy)
                        }
                        drawPath(
                            path = sibPath,
                            color = channelColor(siblingChannel).copy(alpha = 0.42f),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                }

                // Active curve polyline
                val curvePts = CurveGraphEngine.sampleCurve(
                    keys = activeKeys,
                    mode = state.graphMode,
                    minTimeMs = vp.minTimeMs,
                    maxTimeMs = vp.maxTimeMs,
                    stepsPerSegment = 28,
                )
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
                        style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
                    )
                }

                // Highlight selected segment & draw Bezier tangent handles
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

                    // Tangent arms
                    drawLine(
                        color = FreeEliteColors.TextSecondary.copy(alpha = 0.7f),
                        start = Offset(ax, ay),
                        end = Offset(outX, outY),
                        strokeWidth = 1.6.dp.toPx(),
                    )
                    drawLine(
                        color = FreeEliteColors.TextSecondary.copy(alpha = 0.7f),
                        start = Offset(bx, by),
                        end = Offset(inX, inY),
                        strokeWidth = 1.6.dp.toPx(),
                    )

                    val handleR = TouchTarget.HandleVisualRadius.toPx()
                    drawCircle(color = FreeEliteColors.BgCanvas, radius = handleR + 1.5f, center = Offset(outX, outY))
                    drawCircle(color = FreeEliteColors.AccentAmber, radius = handleR, center = Offset(outX, outY))
                    drawCircle(color = FreeEliteColors.BgCanvas, radius = handleR + 1.5f, center = Offset(inX, inY))
                    drawCircle(color = FreeEliteColors.AccentAmber, radius = handleR, center = Offset(inX, inY))
                }

                // Keyframe diamond nodes
                val nodeR = TouchTarget.KeyNodeVisualRadius.toPx()
                activeKeys.forEachIndexed { idx, key ->
                    val kx = vp.timeToPx(key.timeMs.toDouble(), size.width)
                    val ky = vp.valueToPx(if (state.graphMode == GraphMode.VALUE) key.value else 0.0, size.height)
                    val isSelected = idx == state.selectedKeyIndex
                    val isBeat = KeyBeatRef(layer.id, state.selectedChannel.id, key.timeMs) in state.activeDocument.beatLinks
                    val fillColor = when {
                        isSelected -> Color.White
                        isBeat -> FreeEliteColors.BeatGold
                        else -> activeColor
                    }
                    val diamond = Path().apply {
                        val r = if (isSelected) nodeR * 1.25f else nodeR
                        moveTo(kx, ky - r)
                        lineTo(kx + r, ky)
                        lineTo(kx, ky + r)
                        lineTo(kx - r, ky)
                        close()
                    }
                    drawPath(path = diamond, color = fillColor)
                    drawPath(
                        path = diamond,
                        color = if (isSelected) activeColor else FreeEliteColors.BgCanvas,
                        style = Stroke(width = 1.6.dp.toPx()),
                    )
                }

                // Snap guide lines
                state.activeSnapGuides.forEach { guide ->
                    when (guide) {
                        is SnapGuide.VerticalTime -> {
                            val gx = vp.timeToPx(guide.timeMs, size.width)
                            drawLine(
                                color = FreeEliteColors.SnapGuide,
                                start = Offset(gx, 0f),
                                end = Offset(gx, size.height),
                                strokeWidth = 1.4.dp.toPx(),
                            )
                        }
                        is SnapGuide.HorizontalValue -> {
                            val gy = vp.valueToPx(guide.value, size.height)
                            drawLine(
                                color = FreeEliteColors.SnapGuide,
                                start = Offset(0f, gy),
                                end = Offset(size.width, gy),
                                strokeWidth = 1.4.dp.toPx(),
                            )
                        }
                    }
                }

                // Playhead line
                val playX = vp.timeToPx(state.layerRelativePlayheadMs, size.width)
                drawLine(
                    color = FreeEliteColors.PlayheadRed,
                    start = Offset(playX, 0f),
                    end = Offset(playX, size.height),
                    strokeWidth = 1.8.dp.toPx(),
                )
                drawCircle(
                    color = FreeEliteColors.PlayheadRed,
                    radius = 5.dp.toPx(),
                    center = Offset(playX, 7.dp.toPx()),
                )
            }

            // Finger-offset drag HUD above finger so user's thumb never blocks readout
            dragHud?.let { hud ->
                val offsetX = (hud.xPx - with(density) { 80.dp.toPx() })
                    .coerceIn(8f, (canvasW - with(density) { 170.dp.toPx() }).coerceAtLeast(8f))
                val offsetY = (hud.yPx - with(density) { 68.dp.toPx() })
                    .coerceIn(8f, (canvasH - with(density) { 52.dp.toPx() }).coerceAtLeast(8f))
                Surface(
                    color = FreeEliteColors.SurfaceCard.copy(alpha = 0.95f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, FreeEliteColors.AccentCyan),
                    modifier = Modifier.offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) },
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)) {
                        Text(
                            text = hud.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = FreeEliteColors.TextPrimary,
                        )
                        Text(
                            text = hud.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = FreeEliteColors.AccentCyan,
                        )
                    }
                }
            }
        }

        // 48dp Bottom Easing & Handle Chip Strip (Section 4.2)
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
            EasingPresets.chipStripPresets.forEach { preset ->
                val isCurrent = selectedSegmentEase != null && EasingPresets.matchPreset(selectedSegmentEase)?.id == preset.id
                Surface(
                    onClick = { onApplyEase(preset.ease) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isCurrent) FreeEliteColors.AccentCyan.copy(alpha = 0.2f) else FreeEliteColors.SurfaceCard,
                    border = BorderStroke(
                        1.dp,
                        if (isCurrent) FreeEliteColors.AccentCyan else FreeEliteColors.BorderSubtle,
                    ),
                    modifier = Modifier.height(38.dp),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = preset.shortLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isCurrent) FreeEliteColors.AccentCyan else FreeEliteColors.TextPrimary,
                        )
                    }
                }
            }

            // Handle lock/break toggle: Aligned / Mirrored / Free
            Surface(
                onClick = onCycleMirrorMode,
                shape = RoundedCornerShape(10.dp),
                color = FreeEliteColors.AccentAmber.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, FreeEliteColors.AccentAmber),
                modifier = Modifier.height(38.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Rounded.Link, contentDescription = null, tint = FreeEliteColors.AccentAmber, modifier = Modifier.size(15.dp))
                    Text(
                        text = state.handleMirrorMode.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = FreeEliteColors.AccentAmber,
                    )
                }
            }

            if (selectedSegmentEase != null) {
                Surface(
                    color = FreeEliteColors.BgCanvas,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.height(36.dp),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = selectedSegmentEase.toDisplayLabel(),
                            style = MaterialTheme.typography.labelSmall,
                            color = FreeEliteColors.TextMuted,
                        )
                    }
                }
            }

            if (state.selectedKeyIndex != null && state.selectedProperty is Property.Animated) {
                Surface(
                    onClick = onDeleteSelectedKey,
                    shape = RoundedCornerShape(10.dp),
                    color = FreeEliteColors.AccentCoral.copy(alpha = 0.15f),
                    border = BorderStroke(1.dp, FreeEliteColors.AccentCoral),
                    modifier = Modifier.height(38.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Key", tint = FreeEliteColors.AccentCoral, modifier = Modifier.size(15.dp))
                        Text(
                            text = "Del Key",
                            style = MaterialTheme.typography.labelMedium,
                            color = FreeEliteColors.AccentCoral,
                        )
                    }
                }
            }
        }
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
        modifier = Modifier.height(32.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = if (active) tint else FreeEliteColors.TextSecondary, modifier = Modifier.size(14.dp))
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
