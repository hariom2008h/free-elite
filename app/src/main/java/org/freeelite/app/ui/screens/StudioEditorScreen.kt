// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.freeelite.app.editor.model.EditorToolSheet
import org.freeelite.app.editor.state.EditorUiState
import org.freeelite.app.editor.state.TimelineEngine
import org.freeelite.app.ui.FreeEliteViewModel
import org.freeelite.app.ui.components.AudioBeatsPanel
import org.freeelite.app.ui.components.CurveEditorPanel
import org.freeelite.app.ui.components.EffectsToolPanel
import org.freeelite.app.ui.components.MotionToolPanel
import org.freeelite.app.ui.components.PresetCanvasViewport
import org.freeelite.app.ui.components.PresetJsonSheetContent
import org.freeelite.app.ui.components.TimelineCanvasPanel
import org.freeelite.app.ui.components.TransportControlBar
import org.freeelite.app.ui.theme.FreeEliteColors
import org.freeelite.model.Fit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioEditorScreen(
    state: EditorUiState,
    slotBitmaps: Map<String, ImageBitmap>,
    viewModel: FreeEliteViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    var showExportDialog by remember { mutableStateOf(false) }
    var showJsonSheet by remember { mutableStateOf(false) }
    var pendingReplaceSlotId by remember { mutableStateOf<String?>(null) }

    // Multi-photo gallery picker to append new clips straight onto the timeline
    val multiPhotoAppendPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25),
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.appendPhotosToTimeline(uris)
        }
    }

    // Single photo replacement picker for replacing the selected clip's photo
    val replacePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val slot = pendingReplaceSlotId
        pendingReplaceSlotId = null
        if (slot != null && uri != null) {
            viewModel.assignImageToSlot(slot, uri)
        }
    }

    // Audio file picker from phone storage
    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.assignAudioFile(uri)
        }
    }

    val launchMultiPhotoAppend: () -> Unit = {
        multiPhotoAppendPicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
        )
    }

    val selectedLayer = state.selectedLayer
    val clipDurationText = TimelineEngine.formatTimeShort(selectedLayer.endMs - selectedLayer.startMs)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FreeEliteColors.BgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Minimal CapCut / VN Top Bar
        Surface(color = FreeEliteColors.BgCanvas, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = FreeEliteColors.TextPrimary)
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.preset.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = FreeEliteColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${state.preset.layers.size} clips · ${TimelineEngine.formatTimeShort(state.preset.canvas.durationMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = FreeEliteColors.TextMuted,
                    )
                }

                IconButton(
                    onClick = { viewModel.undo() },
                    enabled = state.canUndo,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = "Undo",
                        tint = if (state.canUndo) FreeEliteColors.TextPrimary else FreeEliteColors.TextMuted,
                    )
                }
                IconButton(
                    onClick = { viewModel.redo() },
                    enabled = state.canRedo,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Redo,
                        contentDescription = "Redo",
                        tint = if (state.canRedo) FreeEliteColors.TextPrimary else FreeEliteColors.TextMuted,
                    )
                }

                Spacer(Modifier.width(4.dp))

                Button(
                    onClick = { showExportDialog = true },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = FreeEliteColors.AccentCyan),
                    modifier = Modifier.height(36.dp),
                ) {
                    Text(
                        text = "Export",
                        color = Color(0xFF06131D),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }
        }

        // Helpful status toast
        state.statusBanner?.let { banner ->
            Surface(
                color = FreeEliteColors.AccentAmber.copy(alpha = 0.16f),
                modifier = Modifier.fillMaxWidth(),
                onClick = { viewModel.clearBanner() },
            ) {
                Text(
                    text = banner,
                    style = MaterialTheme.typography.bodySmall,
                    color = FreeEliteColors.AccentAmber,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }

        // Live Video Preview (Supports direct touch drag & pinch on selected photo!)
        PresetCanvasViewport(
            preset = state.preset,
            playheadMs = state.playheadMs,
            selectedLayerIndex = state.selectedLayerIndex,
            showSelectionOutline = true,
            slotBitmaps = slotBitmaps,
            onBeginPreviewDrag = { viewModel.beginDragTransaction() },
            onDragLayer = { dx, dy -> viewModel.moveSelectedLayerOnCanvas(dx, dy) },
            onScaleLayer = { factor -> viewModel.scaleSelectedLayerOnCanvas(factor) },
            onCommitPreviewDrag = { viewModel.commitDragTransaction() },
            modifier = Modifier
                .weight(0.46f)
                .fillMaxWidth(),
        )

        TransportControlBar(
            playheadMs = state.playheadMs,
            durationMs = state.preset.canvas.durationMs,
            isPlaying = state.isPlaying,
            isLooping = state.isLooping,
            hasBeats = !state.preset.audio?.beatsMs.isNullOrEmpty(),
            onTogglePlay = { viewModel.togglePlayback() },
            onToggleLoop = { viewModel.toggleLooping() },
            onPrevBeat = { viewModel.jumpToAdjacentBeat(forward = false) },
            onNextBeat = { viewModel.jumpToAdjacentBeat(forward = true) },
        )

        // Bottom Workspace: Either Timeline + Dock OR Focused Tool Sheet (Motion / Curve / Effects / Audio)
        Box(
            modifier = Modifier
                .weight(0.54f)
                .fillMaxWidth(),
        ) {
            when (state.activeToolSheet) {
                EditorToolSheet.NONE -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Visual Thumbnail Timeline with "+" Add Photos button
                        TimelineCanvasPanel(
                            state = state,
                            slotBitmaps = slotBitmaps,
                            onSelectLayer = { viewModel.selectLayer(it) },
                            onAddPhotosFromGallery = launchMultiPhotoAppend,
                            onZoomTimeline = { fx, zoom -> viewModel.zoomTimelineAt(fx, zoom) },
                            onPanTimeline = { dx, w -> viewModel.panTimelineBy(dx, w) },
                            onScrubPlayhead = { ms, snap -> viewModel.scrubTimelinePlayhead(ms, snap) },
                            onBeginDrag = { viewModel.beginDragTransaction() },
                            onCommitDrag = { viewModel.commitDragTransaction() },
                            onCancelDrag = { viewModel.cancelDragTransaction() },
                            onDragClip = { idx, start, snap -> viewModel.dragTimelineClip(idx, start, snap) },
                            onTrimClipStart = { idx, start, snap -> viewModel.trimTimelineClipStart(idx, start, snap) },
                            onTrimClipEnd = { idx, end, snap -> viewModel.trimTimelineClipEnd(idx, end, snap) },
                            onOpenAudioSheet = { viewModel.setToolSheet(EditorToolSheet.AUDIO) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )

                        // Quick Selected-Clip Bar (Replace Photo, Fill/Fit, Duplicate, Delete)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(38.dp)
                                .background(FreeEliteColors.BgCanvas)
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Clip ${state.selectedLayerIndex + 1} ($clipDurationText)",
                                style = MaterialTheme.typography.labelSmall,
                                color = FreeEliteColors.AccentCyan,
                            )
                            QuickClipPill(
                                label = "Replace",
                                icon = Icons.Rounded.PhotoLibrary,
                                onClick = {
                                    pendingReplaceSlotId = selectedLayer.slot
                                    replacePhotoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                            )
                            QuickClipPill(
                                label = if (selectedLayer.fit == Fit.COVER) "Fill" else "Fit",
                                icon = Icons.Rounded.AspectRatio,
                                onClick = {
                                    val nextFit = if (selectedLayer.fit == Fit.COVER) Fit.CONTAIN else Fit.COVER
                                    viewModel.setLayerFit(nextFit)
                                },
                            )
                            QuickClipPill(
                                label = "Copy",
                                icon = Icons.Rounded.ContentCopy,
                                onClick = { viewModel.duplicateSelectedLayer() },
                            )
                            if (state.preset.layers.size > 1) {
                                QuickClipPill(
                                    label = "Delete",
                                    icon = Icons.Rounded.DeleteOutline,
                                    tint = FreeEliteColors.AccentCoral,
                                    onClick = { viewModel.deleteSelectedLayer() },
                                )
                            }
                        }

                        // CapCut / VN Bottom Icon+Label Dock
                        Surface(color = FreeEliteColors.SurfaceDark, modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(64.dp)
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                DockToolButton(
                                    label = "Add",
                                    icon = Icons.Rounded.AddPhotoAlternate,
                                    tint = FreeEliteColors.AccentCyan,
                                    onClick = launchMultiPhotoAppend,
                                )
                                DockToolButton(
                                    label = "Split",
                                    icon = Icons.Rounded.ContentCut,
                                    tint = FreeEliteColors.TextPrimary,
                                    onClick = { viewModel.splitSelectedLayerAtPlayhead() },
                                )
                                DockToolButton(
                                    label = "Motion",
                                    icon = Icons.Rounded.Animation,
                                    tint = FreeEliteColors.TextPrimary,
                                    onClick = { viewModel.setToolSheet(EditorToolSheet.MOTION) },
                                )
                                DockToolButton(
                                    label = "Curve",
                                    icon = Icons.AutoMirrored.Rounded.ShowChart,
                                    tint = FreeEliteColors.AccentAmber,
                                    onClick = { viewModel.setToolSheet(EditorToolSheet.CURVE) },
                                )
                                DockToolButton(
                                    label = "Effects",
                                    icon = Icons.Rounded.AutoAwesome,
                                    tint = FreeEliteColors.CurveEffect,
                                    onClick = { viewModel.setToolSheet(EditorToolSheet.EFFECTS) },
                                )
                                DockToolButton(
                                    label = "Audio",
                                    icon = Icons.Rounded.MusicNote,
                                    tint = FreeEliteColors.AccentGreen,
                                    onClick = { viewModel.setToolSheet(EditorToolSheet.AUDIO) },
                                )
                            }
                        }
                    }
                }

                EditorToolSheet.MOTION -> MotionToolPanel(
                    state = state,
                    onDone = { viewModel.setToolSheet(EditorToolSheet.NONE) },
                    onApplyMotionPreset = { viewModel.applyMotionPreset(it) },
                    onSetDurationMs = { viewModel.setSelectedLayerDuration(it) },
                    onSelectChannelAndEditValue = { ch, v ->
                        viewModel.selectChannel(ch)
                        viewModel.updateSelectedPropertyConstant(v)
                    },
                    onToggleChannelKeyframe = { ch ->
                        viewModel.selectChannel(ch)
                        viewModel.addOrToggleKeyframeAtPlayhead()
                    },
                    onOpenCurve = { ch ->
                        viewModel.selectChannel(ch)
                        viewModel.setToolSheet(EditorToolSheet.CURVE)
                    },
                )

                EditorToolSheet.CURVE -> CurveEditorPanel(
                    state = state,
                    onDone = { viewModel.setToolSheet(EditorToolSheet.NONE) },
                    onSelectChannel = { viewModel.selectChannel(it) },
                    onPrevKey = { viewModel.jumpToAdjacentKeyframe(forward = false) },
                    onNextKey = { viewModel.jumpToAdjacentKeyframe(forward = true) },
                    onToggleSeparateDimensions = { viewModel.toggleSeparateDimensions() },
                    onToggleGraphMode = { viewModel.toggleGraphMode() },
                    onToggleReferenceGraph = { viewModel.toggleReferenceGraph() },
                    onToggleAutoZoomHeight = { viewModel.toggleAutoZoomHeight() },
                    onToggleSnap = { viewModel.toggleSnap() },
                    onFitAll = { viewModel.fitCurveAll() },
                    onFitSelection = { viewModel.fitCurveSelection() },
                    onZoomCurve = { fx, fy, zx, zy, w, h -> viewModel.zoomCurveAt(fx, fy, zx, zy, w, h) },
                    onPanCurve = { dx, dy, w, h -> viewModel.panCurveBy(dx, dy, w, h) },
                    onSelectKeyAndSegment = { k, s -> viewModel.selectKeyAndSegment(k, s) },
                    onBeginDrag = { viewModel.beginDragTransaction() },
                    onCommitDrag = { viewModel.commitDragTransaction() },
                    onCancelDrag = { viewModel.cancelDragTransaction() },
                    onDragKeyframe = { idx, t, v, w, h, snap -> viewModel.dragSelectedKeyframe(idx, t, v, w, h, snap) },
                    onDragBezierHandle = { seg, out, t, v, w, h -> viewModel.dragBezierHandle(seg, out, t, v, w, h) },
                    onScrubPlayheadMs = { viewModel.setPlayheadMs(it) },
                    onApplyEase = { viewModel.applyEaseChip(it) },
                    onCycleMirrorMode = { viewModel.cycleHandleMirrorMode() },
                    onAddOrToggleKey = { viewModel.addOrToggleKeyframeAtPlayhead() },
                    onDeleteSelectedKey = { viewModel.deleteSelectedKeyframe() },
                    onToggleBeatLock = { viewModel.toggleBeatLockOnSelectedKey() },
                )

                EditorToolSheet.EFFECTS -> EffectsToolPanel(
                    state = state,
                    onDone = { viewModel.setToolSheet(EditorToolSheet.NONE) },
                    onSelectChannelAndEditValue = { ch, v ->
                        viewModel.selectChannel(ch)
                        viewModel.updateSelectedPropertyConstant(v)
                    },
                    onToggleChannelKeyframe = { ch ->
                        viewModel.selectChannel(ch)
                        viewModel.addOrToggleKeyframeAtPlayhead()
                    },
                    onOpenCurve = { ch ->
                        viewModel.selectChannel(ch)
                        viewModel.setToolSheet(EditorToolSheet.CURVE)
                    },
                    onAddEffect = { viewModel.addEffectToSelectedLayer(it) },
                    onRemoveEffect = { viewModel.removeEffectFromSelectedLayer(it) },
                    onToggleEffectFlag = { idx, flag -> viewModel.toggleEffectFlag(idx, flag) },
                )

                EditorToolSheet.AUDIO -> AudioBeatsPanel(
                    state = state,
                    onDone = { viewModel.setToolSheet(EditorToolSheet.NONE) },
                    onPickAudioFile = { audioPicker.launch(arrayOf("audio/*")) },
                    onUpdateSourceStart = { viewModel.updateAudioSourceStart(it) },
                    onAddBeatAtPlayhead = { viewModel.addBeatAtPlayhead() },
                    onRemoveBeatAt = { viewModel.removeBeatAt(it) },
                    onGenerateBpmBeats = { viewModel.generateBpmBeats(it) },
                    onSeekToMs = { viewModel.setPlayheadMs(it) },
                )
            }
        }
    }

    if (showJsonSheet) {
        val jsonText = remember(state.activeDocument) { viewModel.exportCurrentJson() }
        ModalBottomSheet(
            onDismissRequest = { showJsonSheet = false },
            containerColor = FreeEliteColors.SurfaceDark,
        ) {
            PresetJsonSheetContent(
                jsonText = jsonText,
                validationErrors = state.validationErrors,
                onCopyJson = { clipboard.setText(AnnotatedString(jsonText)) },
                onShareJson = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/json"
                        putExtra(Intent.EXTRA_SUBJECT, "${state.preset.name}.freeelite.json")
                        putExtra(Intent.EXTRA_TEXT, jsonText)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share Preset"))
                },
            )
        }
    }

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            containerColor = FreeEliteColors.SurfaceDark,
            title = { Text("Export Video / Preset", color = FreeEliteColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${state.preset.canvas.width}×${state.preset.canvas.height} · ${state.preset.canvas.fps}fps · ${TimelineEngine.formatTimeShort(state.preset.canvas.durationMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = FreeEliteColors.AccentCyan,
                    )
                    Text(
                        text = "Preset JSON is validated and ready to share. Hardware MP4 video export (GLES 3.0 + Media3) will land in the next core-engine update.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = FreeEliteColors.TextSecondary,
                    )
                    OutlinedButton(
                        onClick = {
                            showExportDialog = false
                            showJsonSheet = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("View / Share Preset JSON")
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showExportDialog = false }) { Text("OK") }
            },
        )
    }
}

@Composable
private fun DockToolButton(
    label: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = FreeEliteColors.SurfaceElevated,
        modifier = Modifier
            .width(60.dp)
            .height(54.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = FreeEliteColors.TextPrimary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun QuickClipPill(
    label: String,
    icon: ImageVector,
    tint: Color = FreeEliteColors.TextSecondary,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = FreeEliteColors.SurfaceElevated,
        border = BorderStroke(1.dp, FreeEliteColors.BorderSubtle),
        modifier = Modifier.height(28.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(13.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = tint)
        }
    }
}
