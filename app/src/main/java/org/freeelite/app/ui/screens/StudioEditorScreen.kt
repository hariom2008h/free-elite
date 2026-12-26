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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Tune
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
import org.freeelite.app.editor.model.StudioMode
import org.freeelite.app.editor.model.WorkspaceTab
import org.freeelite.app.editor.state.EditorUiState
import org.freeelite.app.ui.FreeEliteViewModel
import org.freeelite.app.ui.components.AudioBeatsPanel
import org.freeelite.app.ui.components.CurveEditorPanel
import org.freeelite.app.ui.components.InspectorPanel
import org.freeelite.app.ui.components.PresetCanvasViewport
import org.freeelite.app.ui.components.PresetJsonSheetContent
import org.freeelite.app.ui.components.TimelineCanvasPanel
import org.freeelite.app.ui.components.TransportControlBar
import org.freeelite.app.ui.theme.FreeEliteColors
import org.freeelite.model.SlotType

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

    var showJsonSheet by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var pendingPickSlotId by remember { mutableStateOf<String?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val slot = pendingPickSlotId
        pendingPickSlotId = null
        if (slot != null && uri != null) {
            viewModel.assignImageToSlot(slot, uri)
        }
    }

    val launchSlotPicker: (String) -> Unit = { slotId ->
        pendingPickSlotId = slotId
        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FreeEliteColors.BgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Compact 48dp Top Studio Toolbar
        Surface(color = FreeEliteColors.SurfaceDark, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = FreeEliteColors.TextPrimary)
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.preset.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = FreeEliteColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (state.validationErrors.isEmpty()) {
                            "${state.preset.canvas.width}×${state.preset.canvas.height} · ${state.preset.canvas.fps}fps"
                        } else {
                            "${state.validationErrors.size} schema warnings"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.validationErrors.isEmpty()) FreeEliteColors.AccentGreen else FreeEliteColors.AccentCoral,
                    )
                }

                if (state.studioMode == StudioMode.EDITOR) {
                    IconButton(
                        onClick = { viewModel.undo() },
                        enabled = state.canUndo,
                        modifier = Modifier.size(44.dp),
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
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Redo,
                            contentDescription = "Redo",
                            tint = if (state.canRedo) FreeEliteColors.TextPrimary else FreeEliteColors.TextMuted,
                        )
                    }
                }

                Surface(
                    onClick = {
                        val nextMode = if (state.studioMode == StudioMode.PLAYER) StudioMode.EDITOR else StudioMode.PLAYER
                        viewModel.setStudioMode(nextMode)
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = FreeEliteColors.SurfaceCard,
                    border = BorderStroke(1.dp, FreeEliteColors.BorderStrong),
                    modifier = Modifier.height(36.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = if (state.studioMode == StudioMode.PLAYER) Icons.Rounded.Edit else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = FreeEliteColors.AccentCyan,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = if (state.studioMode == StudioMode.PLAYER) "Studio" else "Player",
                            style = MaterialTheme.typography.labelSmall,
                            color = FreeEliteColors.AccentCyan,
                        )
                    }
                }

                IconButton(onClick = { showJsonSheet = true }, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Rounded.Code, contentDescription = "Preset JSON", tint = FreeEliteColors.TextSecondary)
                }
            }
        }

        // Optional status toast banner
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
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        if (state.studioMode == StudioMode.PLAYER) {
            // One-Tap Player Mode (large preview + photo slot replacement + quick export)
            PresetCanvasViewport(
                preset = state.preset,
                playheadMs = state.playheadMs,
                selectedLayerIndex = state.selectedLayerIndex,
                showSelectionOutline = false,
                slotBitmaps = slotBitmaps,
                modifier = Modifier
                    .weight(1.35f)
                    .fillMaxWidth(),
            )

            TransportControlBar(
                playheadMs = state.playheadMs,
                durationMs = state.preset.canvas.durationMs,
                fps = state.preset.canvas.fps,
                isPlaying = state.isPlaying,
                isLooping = state.isLooping,
                hasBeats = !state.preset.audio?.beatsMs.isNullOrEmpty(),
                onTogglePlay = { viewModel.togglePlayback() },
                onToggleLoop = { viewModel.toggleLooping() },
                onPrevBeat = { viewModel.jumpToAdjacentBeat(forward = false) },
                onNextBeat = { viewModel.jumpToAdjacentBeat(forward = true) },
                onPrevKey = { viewModel.jumpToAdjacentKeyframe(forward = false) },
                onNextKey = { viewModel.jumpToAdjacentKeyframe(forward = true) },
            )

            // Slot Replacer & Export Area
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(FreeEliteColors.SurfaceDark)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "ONE-TAP MEDIA SLOTS",
                    style = MaterialTheme.typography.labelMedium,
                    color = FreeEliteColors.TextMuted,
                )
                state.preset.slots.filter { it.type == SlotType.IMAGE }.forEach { slot ->
                    val override = state.mediaSlots[slot.id]
                    val hasPhoto = slotBitmaps[slot.id] != null
                    Surface(
                        onClick = { launchSlotPicker(slot.id) },
                        shape = RoundedCornerShape(12.dp),
                        color = FreeEliteColors.SurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            if (hasPhoto) FreeEliteColors.AccentGreen else FreeEliteColors.BorderSubtle,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(
                                    Icons.Rounded.PhotoLibrary,
                                    contentDescription = null,
                                    tint = if (hasPhoto) FreeEliteColors.AccentGreen else FreeEliteColors.AccentCyan,
                                )
                                Column {
                                    Text(
                                        text = slot.id,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = FreeEliteColors.TextPrimary,
                                    )
                                    Text(
                                        text = override?.displayLabel ?: "Tap to choose photo (using preview card)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = FreeEliteColors.TextMuted,
                                    )
                                }
                            }
                            Text(
                                text = if (hasPhoto) "Replace" else "Pick",
                                style = MaterialTheme.typography.labelMedium,
                                color = FreeEliteColors.AccentCyan,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { showJsonSheet = true },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        border = BorderStroke(1.dp, FreeEliteColors.BorderStrong),
                    ) {
                        Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export JSON")
                    }
                    Button(
                        onClick = { showExportDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = FreeEliteColors.AccentCyan),
                    ) {
                        Icon(Icons.Rounded.MovieCreation, contentDescription = null, tint = Color(0xFF06131D))
                        Spacer(Modifier.width(6.dp))
                        Text("Export MP4", color = Color(0xFF06131D), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            // Pro Curve & Timeline Studio Mode (390dp phone-first ergonomics)
            PresetCanvasViewport(
                preset = state.preset,
                playheadMs = state.playheadMs,
                selectedLayerIndex = state.selectedLayerIndex,
                showSelectionOutline = true,
                slotBitmaps = slotBitmaps,
                modifier = Modifier
                    .weight(0.37f)
                    .fillMaxWidth(),
            )

            TransportControlBar(
                playheadMs = state.playheadMs,
                durationMs = state.preset.canvas.durationMs,
                fps = state.preset.canvas.fps,
                isPlaying = state.isPlaying,
                isLooping = state.isLooping,
                hasBeats = !state.preset.audio?.beatsMs.isNullOrEmpty(),
                onTogglePlay = { viewModel.togglePlayback() },
                onToggleLoop = { viewModel.toggleLooping() },
                onPrevBeat = { viewModel.jumpToAdjacentBeat(forward = false) },
                onNextBeat = { viewModel.jumpToAdjacentBeat(forward = true) },
                onPrevKey = { viewModel.jumpToAdjacentKeyframe(forward = false) },
                onNextKey = { viewModel.jumpToAdjacentKeyframe(forward = true) },
            )

            // Active Layer Selector Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .background(FreeEliteColors.BgCanvas)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                state.preset.layers.forEachIndexed { idx, layer ->
                    val selected = idx == state.selectedLayerIndex
                    Surface(
                        onClick = { viewModel.selectLayer(idx, jumpIfOutside = true) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) FreeEliteColors.AccentCyan.copy(alpha = 0.2f) else FreeEliteColors.SurfaceElevated,
                        border = BorderStroke(1.dp, if (selected) FreeEliteColors.AccentCyan else FreeEliteColors.BorderSubtle),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = "${layer.id} (${layer.slot})",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) FreeEliteColors.AccentCyan else FreeEliteColors.TextSecondary,
                            )
                        }
                    }
                }
            }

            // Docked Workspace Content (Curve / Timeline / Inspector / Audio)
            Box(
                modifier = Modifier
                    .weight(0.63f)
                    .fillMaxWidth(),
            ) {
                when (state.workspaceTab) {
                    WorkspaceTab.CURVE -> CurveEditorPanel(
                        state = state,
                        onSelectChannel = { viewModel.selectChannel(it) },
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
                    WorkspaceTab.TIMELINE -> TimelineCanvasPanel(
                        state = state,
                        onSelectLayer = { viewModel.selectLayer(it) },
                        onZoomTimeline = { fx, zoom -> viewModel.zoomTimelineAt(fx, zoom) },
                        onPanTimeline = { dx, w -> viewModel.panTimelineBy(dx, w) },
                        onFitTimeline = { w -> viewModel.fitTimeline(w) },
                        onScrubPlayhead = { ms, snap -> viewModel.scrubTimelinePlayhead(ms, snap) },
                        onBeginDrag = { viewModel.beginDragTransaction() },
                        onCommitDrag = { viewModel.commitDragTransaction() },
                        onCancelDrag = { viewModel.cancelDragTransaction() },
                        onDragClip = { idx, start, snap -> viewModel.dragTimelineClip(idx, start, snap) },
                        onTrimClipStart = { idx, start, snap -> viewModel.trimTimelineClipStart(idx, start, snap) },
                        onTrimClipEnd = { idx, end, snap -> viewModel.trimTimelineClipEnd(idx, end, snap) },
                        onToggleSnap = { viewModel.toggleSnap() },
                        onAddOrToggleKey = { viewModel.addOrToggleKeyframeAtPlayhead() },
                        onAddLayer = { viewModel.addNewLayer() },
                        onDuplicateLayer = { viewModel.duplicateSelectedLayer() },
                        onDeleteLayer = { viewModel.deleteSelectedLayer() },
                        onOpenAudioTab = { viewModel.setWorkspaceTab(WorkspaceTab.AUDIO) },
                    )
                    WorkspaceTab.INSPECTOR -> InspectorPanel(
                        state = state,
                        onSetFit = { viewModel.setLayerFit(it) },
                        onSetSlot = { viewModel.setLayerSlot(it) },
                        onPickPhotoForSlot = launchSlotPicker,
                        onSelectChannelAndEditValue = { ch, v ->
                            viewModel.selectChannel(ch)
                            viewModel.updateSelectedPropertyConstant(v)
                        },
                        onToggleChannelKeyframe = { ch ->
                            viewModel.selectChannel(ch)
                            viewModel.addOrToggleKeyframeAtPlayhead()
                        },
                        onJumpToCurve = { ch ->
                            viewModel.selectChannel(ch)
                            viewModel.setWorkspaceTab(WorkspaceTab.CURVE)
                        },
                        onAddEffect = { viewModel.addEffectToSelectedLayer(it) },
                        onRemoveEffect = { viewModel.removeEffectFromSelectedLayer(it) },
                        onToggleEffectFlag = { idx, flag -> viewModel.toggleEffectFlag(idx, flag) },
                    )
                    WorkspaceTab.AUDIO -> AudioBeatsPanel(
                        state = state,
                        onUpdateSourceStart = { viewModel.updateAudioSourceStart(it) },
                        onAddBeatAtPlayhead = { viewModel.addBeatAtPlayhead() },
                        onRemoveBeatAt = { viewModel.removeBeatAt(it) },
                        onGenerateBpmBeats = { viewModel.generateBpmBeats(it) },
                        onSeekToMs = { viewModel.setPlayheadMs(it) },
                    )
                }
            }

            // Bottom 48dp Workspace Tab Strip
            Surface(color = FreeEliteColors.SurfaceDark, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WorkspaceBottomTab(
                        label = "Curve",
                        icon = Icons.AutoMirrored.Rounded.ShowChart,
                        selected = state.workspaceTab == WorkspaceTab.CURVE,
                        onClick = { viewModel.setWorkspaceTab(WorkspaceTab.CURVE) },
                        modifier = Modifier.weight(1f),
                    )
                    WorkspaceBottomTab(
                        label = "Timeline",
                        icon = Icons.Rounded.Timeline,
                        selected = state.workspaceTab == WorkspaceTab.TIMELINE,
                        onClick = { viewModel.setWorkspaceTab(WorkspaceTab.TIMELINE) },
                        modifier = Modifier.weight(1f),
                    )
                    WorkspaceBottomTab(
                        label = "Inspector",
                        icon = Icons.Rounded.Tune,
                        selected = state.workspaceTab == WorkspaceTab.INSPECTOR,
                        onClick = { viewModel.setWorkspaceTab(WorkspaceTab.INSPECTOR) },
                        modifier = Modifier.weight(1f),
                    )
                    WorkspaceBottomTab(
                        label = "Audio",
                        icon = Icons.Rounded.MusicNote,
                        selected = state.workspaceTab == WorkspaceTab.AUDIO,
                        onClick = { viewModel.setWorkspaceTab(WorkspaceTab.AUDIO) },
                        modifier = Modifier.weight(1f),
                    )
                }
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
                    context.startActivity(Intent.createChooser(intent, "Share Free Elite Preset"))
                },
            )
        }
    }

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            containerColor = FreeEliteColors.SurfaceDark,
            title = { Text("MP4 Video Export", color = FreeEliteColors.TextPrimary) },
            text = {
                Text(
                    text = "Preset JSON (${state.preset.canvas.width}×${state.preset.canvas.height} @ ${state.preset.canvas.fps}fps) is validated and ready. " +
                        "Hardware MP4 rendering will hook into core-engine (GLES 3.0 + Media3 Transformer / MediaCodec) in the next milestone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = FreeEliteColors.TextSecondary,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showExportDialog = false
                        showJsonSheet = true
                    },
                ) {
                    Text("Inspect JSON")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExportDialog = false }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun WorkspaceBottomTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        color = if (selected) FreeEliteColors.AccentCyan.copy(alpha = 0.14f) else Color.Transparent,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.height(42.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) FreeEliteColors.AccentCyan else FreeEliteColors.TextMuted,
                modifier = Modifier.size(17.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) FreeEliteColors.AccentCyan else FreeEliteColors.TextSecondary,
            )
        }
    }
}
