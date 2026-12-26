// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.editor.state

import kotlin.math.abs
import kotlin.math.roundToInt
import org.freeelite.app.editor.math.HandleMirrorMode
import org.freeelite.app.editor.math.MotionPresets
import org.freeelite.app.editor.model.EditorToolSheet
import org.freeelite.app.editor.model.GraphMode
import org.freeelite.app.editor.model.KeyBeatRef
import org.freeelite.app.editor.model.MediaSlotOverride
import org.freeelite.app.editor.model.PresetCatalog
import org.freeelite.app.editor.model.PresetDocument
import org.freeelite.app.editor.model.PresetJsonCodec
import org.freeelite.app.editor.model.PropertyChannel
import org.freeelite.app.editor.model.StudioMode
import org.freeelite.app.editor.model.WorkspaceTab
import org.freeelite.app.editor.model.asKeyList
import org.freeelite.app.editor.model.availableChannels
import org.freeelite.app.editor.model.propertyFor
import org.freeelite.app.editor.model.withProperty
import org.freeelite.model.Audio
import org.freeelite.model.Canvas as PresetCanvas
import org.freeelite.model.Ease
import org.freeelite.model.Effect
import org.freeelite.model.EffectSpec
import org.freeelite.model.Fit
import org.freeelite.model.Key
import org.freeelite.model.Layer
import org.freeelite.model.ParamSpec
import org.freeelite.model.ParseResult
import org.freeelite.model.Preset
import org.freeelite.model.PresetError
import org.freeelite.model.PresetParser
import org.freeelite.model.Property
import org.freeelite.model.Slot
import org.freeelite.model.SlotType

data class EditorUiState(
    val library: List<PresetDocument>,
    val activeDocument: PresetDocument,
    val effectsSpec: Map<String, EffectSpec>,
    val studioMode: StudioMode = StudioMode.EDITOR,
    val workspaceTab: WorkspaceTab = WorkspaceTab.TIMELINE,
    val activeToolSheet: org.freeelite.app.editor.model.EditorToolSheet = org.freeelite.app.editor.model.EditorToolSheet.NONE,
    val selectedLayerIndex: Int = 0,
    val selectedChannel: PropertyChannel = PropertyChannel.TransformScale,
    val separateDimensions: Boolean = true,
    val graphMode: GraphMode = GraphMode.VALUE,
    val showReferenceGraph: Boolean = false,
    val autoZoomHeight: Boolean = true,
    val snapEnabled: Boolean = true,
    val handleMirrorMode: HandleMirrorMode = HandleMirrorMode.ALIGNED,
    val selectedKeyIndex: Int? = 0,
    val selectedSegmentIndex: Int? = 0,
    val curveViewport: CurveViewport = CurveViewport(),
    val timelineViewport: TimelineViewport = TimelineViewport(),
    val activeSnapGuides: List<SnapGuide> = emptyList(),
    val playheadMs: Int = 0,
    val isPlaying: Boolean = false,
    val isLooping: Boolean = true,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val validationErrors: List<PresetError> = emptyList(),
    val mediaSlots: Map<String, MediaSlotOverride> = emptyMap(),
    val audioDisplayLabel: String? = null,
    val waveformBars: FloatArray = FloatArray(0),
    val statusBanner: String? = null,
) {
    val preset: Preset get() = activeDocument.preset
    val selectedLayer: Layer get() = preset.layers[selectedLayerIndex.coerceIn(0, preset.layers.lastIndex)]
    val selectedProperty: Property get() = selectedLayer.propertyFor(selectedChannel)
    val selectedKeys: List<Key>
        get() = when (val p = selectedProperty) {
            is Property.Constant -> emptyList()
            is Property.Animated -> p.keys
        }
    val layerRelativePlayheadMs: Double
        get() = (playheadMs - selectedLayer.startMs).toDouble()
}

/**
 * Pure Kotlin state engine for Free Elite's Curve Editor, Timeline, Inspector, and Player.
 * Keeps all editing math, validation, snapping, and undo transactions unit-testable on the JVM.
 */
class EditorStateStore(
    initialLibrary: List<PresetDocument>,
    initialEffects: Map<String, EffectSpec>,
) {
    private val undoHistory = UndoHistory<PresetDocument>()
    private val parser = PresetParser(initialEffects)

    var state: EditorUiState
        private set

    init {
        val firstDoc = initialLibrary.first()
        val firstLayer = firstDoc.preset.layers.first()
        val defaultChannel = pickDefaultChannel(firstLayer, initialEffects)
        val initialKeys = firstLayer.propertyFor(defaultChannel).asKeyList()
        val initialViewport = CurveGraphEngine.fitAll(
            keysList = listOf(initialKeys),
            layerDurationMs = (firstLayer.endMs - firstLayer.startMs).coerceAtLeast(1),
            mode = GraphMode.VALUE,
            minSpanFloor = minSpanFloorFor(defaultChannel, GraphMode.VALUE),
        )
        state = EditorUiState(
            library = initialLibrary,
            activeDocument = firstDoc,
            effectsSpec = initialEffects,
            selectedLayerIndex = 0,
            selectedChannel = defaultChannel,
            selectedKeyIndex = if (initialKeys.isNotEmpty()) 0 else null,
            selectedSegmentIndex = if (initialKeys.size >= 2) 0 else null,
            curveViewport = initialViewport,
            timelineViewport = TimelineViewport(
                scrollTimeMs = -120.0,
                pixelsPerMs = (360.0 / firstDoc.preset.canvas.durationMs.coerceAtLeast(500)).coerceIn(0.03, 0.35),
            ),
            waveformBars = TimelineEngine.generateWaveformBars(firstDoc.preset.audio, firstDoc.preset.canvas.durationMs),
        )
    }

    fun openDocument(document: PresetDocument, studioMode: StudioMode = state.studioMode) {
        undoHistory.clear()
        val firstLayer = document.preset.layers.first()
        val channel = pickDefaultChannel(firstLayer, state.effectsSpec)
        val keys = firstLayer.propertyFor(channel).asKeyList()
        val fittedCurve = CurveGraphEngine.fitAll(
            keysList = listOf(keys),
            layerDurationMs = (firstLayer.endMs - firstLayer.startMs).coerceAtLeast(1),
            mode = state.graphMode,
            minSpanFloor = minSpanFloorFor(channel, state.graphMode),
        )
        val updatedLibrary = if (state.library.any { it.id == document.id }) {
            state.library.map { if (it.id == document.id) document else it }
        } else {
            listOf(document) + state.library
        }
        state = state.copy(
            library = updatedLibrary,
            activeDocument = document,
            studioMode = studioMode,
            activeToolSheet = EditorToolSheet.NONE,
            selectedLayerIndex = 0,
            selectedChannel = channel,
            selectedKeyIndex = if (keys.isNotEmpty()) 0 else null,
            selectedSegmentIndex = if (keys.size >= 2) 0 else null,
            curveViewport = fittedCurve,
            timelineViewport = TimelineViewport(
                scrollTimeMs = -120.0,
                pixelsPerMs = (360.0 / document.preset.canvas.durationMs.coerceAtLeast(500)).coerceIn(0.03, 0.35),
            ),
            playheadMs = 0,
            isPlaying = false,
            canUndo = false,
            canRedo = false,
            validationErrors = validatePreset(document.preset, document.beatLinks),
            waveformBars = TimelineEngine.generateWaveformBars(document.preset.audio, document.preset.canvas.durationMs),
            statusBanner = null,
        )
    }

    fun setStudioMode(mode: StudioMode) {
        state = state.copy(studioMode = mode)
    }

    fun setWorkspaceTab(tab: WorkspaceTab) {
        state = state.copy(workspaceTab = tab)
    }

    fun setToolSheet(sheet: EditorToolSheet) {
        state = state.copy(activeToolSheet = sheet)
    }

    fun togglePlayback() {
        val nextPlaying = !state.isPlaying
        val nextPlayhead = if (nextPlaying && state.playheadMs >= state.preset.canvas.durationMs) 0 else state.playheadMs
        state = state.copy(isPlaying = nextPlaying, playheadMs = nextPlayhead)
    }

    fun setPlaying(playing: Boolean) {
        state = state.copy(isPlaying = playing)
    }

    fun toggleLooping() {
        state = state.copy(isLooping = !state.isLooping)
    }

    fun stepPlayheadBy(deltaMs: Int) {
        val duration = state.preset.canvas.durationMs
        val target = if (state.isLooping && state.isPlaying) {
            ((state.playheadMs + deltaMs) % duration.coerceAtLeast(1)).coerceAtLeast(0)
        } else {
            (state.playheadMs + deltaMs).coerceIn(0, duration)
        }
        val stillPlaying = if (!state.isLooping && target >= duration) false else state.isPlaying
        state = state.copy(playheadMs = target, isPlaying = stillPlaying)
    }

    fun setPlayheadMs(ms: Int) {
        state = state.copy(playheadMs = ms.coerceIn(0, state.preset.canvas.durationMs))
    }

    fun jumpToAdjacentBeat(forward: Boolean) {
        val beats = state.preset.audio?.beatsMs.orEmpty()
        if (beats.isEmpty()) return
        val target = if (forward) {
            beats.firstOrNull { it > state.playheadMs } ?: beats.first()
        } else {
            beats.lastOrNull { it < state.playheadMs } ?: beats.last()
        }
        state = state.copy(playheadMs = target, isPlaying = false)
    }

    fun jumpToAdjacentKeyframe(forward: Boolean) {
        val layer = state.selectedLayer
        val keys = state.selectedKeys
        if (keys.isEmpty()) return
        val compTimes = keys.map { (layer.startMs + it.timeMs).coerceIn(0, state.preset.canvas.durationMs) }
        val target = if (forward) {
            compTimes.firstOrNull { it > state.playheadMs } ?: compTimes.first()
        } else {
            compTimes.lastOrNull { it < state.playheadMs } ?: compTimes.last()
        }
        val idx = compTimes.indexOf(target).takeIf { it >= 0 }
        state = state.copy(
            playheadMs = target,
            isPlaying = false,
            selectedKeyIndex = idx ?: state.selectedKeyIndex,
        )
    }

    fun selectLayer(index: Int, jumpToStartIfOutside: Boolean = false) {
        val clamped = index.coerceIn(0, state.preset.layers.lastIndex)
        val layer = state.preset.layers[clamped]
        val available = layer.availableChannels(state.effectsSpec)
        val nextChannel = available.firstOrNull { it.id == state.selectedChannel.id }
            ?: pickDefaultChannel(layer, state.effectsSpec)
        val keys = layer.propertyFor(nextChannel).asKeyList()
        val nextPlayhead = if (jumpToStartIfOutside && (state.playheadMs < layer.startMs || state.playheadMs >= layer.endMs)) {
            layer.startMs
        } else {
            state.playheadMs
        }
        val fitted = CurveGraphEngine.fitAll(
            keysList = listOf(keys),
            layerDurationMs = (layer.endMs - layer.startMs).coerceAtLeast(1),
            mode = state.graphMode,
            minSpanFloor = minSpanFloorFor(nextChannel, state.graphMode),
        )
        state = state.copy(
            selectedLayerIndex = clamped,
            selectedChannel = nextChannel,
            selectedKeyIndex = if (keys.isNotEmpty()) 0 else null,
            selectedSegmentIndex = if (keys.size >= 2) 0 else null,
            curveViewport = fitted,
            playheadMs = nextPlayhead,
        )
    }

    fun selectChannel(channel: PropertyChannel) {
        val layer = state.selectedLayer
        val keys = layer.propertyFor(channel).asKeyList()
        val keysList = if (!state.separateDimensions && (channel == PropertyChannel.TransformX || channel == PropertyChannel.TransformY)) {
            listOf(layer.x.asKeyList(), layer.y.asKeyList())
        } else {
            listOf(keys)
        }
        val fitted = CurveGraphEngine.fitAll(
            keysList = keysList,
            layerDurationMs = (layer.endMs - layer.startMs).coerceAtLeast(1),
            mode = state.graphMode,
            minSpanFloor = minSpanFloorFor(channel, state.graphMode),
        )
        state = state.copy(
            selectedChannel = channel,
            selectedKeyIndex = if (keys.isNotEmpty()) 0 else null,
            selectedSegmentIndex = if (keys.size >= 2) 0 else null,
            curveViewport = fitted,
        )
    }

    fun toggleSeparateDimensions() {
        val next = !state.separateDimensions
        val layer = state.selectedLayer
        val keysList = if (!next && (state.selectedChannel == PropertyChannel.TransformX || state.selectedChannel == PropertyChannel.TransformY)) {
            listOf(layer.x.asKeyList(), layer.y.asKeyList())
        } else {
            listOf(layer.propertyFor(state.selectedChannel).asKeyList())
        }
        val fitted = if (state.autoZoomHeight) {
            recomputeAutoHeightViewport(state.curveViewport, keysList, state.graphMode, state.selectedChannel)
        } else {
            state.curveViewport
        }
        state = state.copy(separateDimensions = next, curveViewport = fitted)
    }

    fun toggleGraphMode() {
        val nextMode = if (state.graphMode == GraphMode.VALUE) GraphMode.SPEED else GraphMode.VALUE
        val keysList = visibleKeysListForGraph(state.selectedLayer, state.selectedChannel, state.separateDimensions)
        val updatedViewport = recomputeAutoHeightViewport(state.curveViewport, keysList, nextMode, state.selectedChannel)
        state = state.copy(graphMode = nextMode, curveViewport = updatedViewport)
    }

    fun toggleReferenceGraph() {
        state = state.copy(showReferenceGraph = !state.showReferenceGraph)
    }

    fun toggleAutoZoomHeight() {
        val next = !state.autoZoomHeight
        val viewport = if (next) {
            recomputeAutoHeightViewport(
                state.curveViewport,
                visibleKeysListForGraph(state.selectedLayer, state.selectedChannel, state.separateDimensions),
                state.graphMode,
                state.selectedChannel,
            )
        } else {
            state.curveViewport
        }
        state = state.copy(autoZoomHeight = next, curveViewport = viewport)
    }

    fun toggleSnap() {
        state = state.copy(snapEnabled = !state.snapEnabled, activeSnapGuides = emptyList())
    }

    fun cycleHandleMirrorMode() {
        val modes = HandleMirrorMode.entries
        val next = modes[(state.handleMirrorMode.ordinal + 1) % modes.size]
        state = state.copy(handleMirrorMode = next)
    }

    fun fitCurveAll() {
        val layer = state.selectedLayer
        val fitted = CurveGraphEngine.fitAll(
            keysList = visibleKeysListForGraph(layer, state.selectedChannel, state.separateDimensions),
            layerDurationMs = (layer.endMs - layer.startMs).coerceAtLeast(1),
            mode = state.graphMode,
            minSpanFloor = minSpanFloorFor(state.selectedChannel, state.graphMode),
        )
        state = state.copy(curveViewport = fitted)
    }

    fun fitCurveSelection() {
        val layer = state.selectedLayer
        val keys = state.selectedProperty.asKeyList()
        val fitted = CurveGraphEngine.fitSelection(
            keys = keys,
            selectedKeyIndex = state.selectedKeyIndex,
            layerDurationMs = (layer.endMs - layer.startMs).coerceAtLeast(1),
            mode = state.graphMode,
            minSpanFloor = minSpanFloorFor(state.selectedChannel, state.graphMode),
        )
        state = state.copy(curveViewport = fitted)
    }

    fun zoomCurveAt(focalX: Float, focalY: Float, zoomX: Float, zoomY: Float, widthPx: Float, heightPx: Float) {
        var next = state.curveViewport.zoomAt(focalX, focalY, zoomX, zoomY, widthPx, heightPx, state.autoZoomHeight)
        if (state.autoZoomHeight) {
            next = recomputeAutoHeightViewport(
                next,
                visibleKeysListForGraph(state.selectedLayer, state.selectedChannel, state.separateDimensions),
                state.graphMode,
                state.selectedChannel,
            )
        }
        state = state.copy(curveViewport = next)
    }

    fun panCurveBy(dxPx: Float, dyPx: Float, widthPx: Float, heightPx: Float) {
        var next = state.curveViewport.panBy(dxPx, dyPx, widthPx, heightPx, state.autoZoomHeight)
        if (state.autoZoomHeight) {
            next = recomputeAutoHeightViewport(
                next,
                visibleKeysListForGraph(state.selectedLayer, state.selectedChannel, state.separateDimensions),
                state.graphMode,
                state.selectedChannel,
            )
        }
        state = state.copy(curveViewport = next)
    }

    fun selectKeyAndSegment(keyIndex: Int?, segmentIndex: Int?) {
        state = state.copy(selectedKeyIndex = keyIndex, selectedSegmentIndex = segmentIndex)
    }

    fun beginDragTransaction() {
        undoHistory.beginTransaction(state.activeDocument)
    }

    fun commitDragTransaction() {
        undoHistory.commitTransaction(state.activeDocument)
        state = state.copy(
            activeSnapGuides = emptyList(),
            canUndo = undoHistory.canUndo,
            canRedo = undoHistory.canRedo,
        )
    }

    fun cancelDragTransaction() {
        val snapshot = undoHistory.cancelTransaction() ?: return
        applyDocumentDirect(snapshot)
        state = state.copy(activeSnapGuides = emptyList())
    }

    fun undo() {
        val prev = undoHistory.undo(state.activeDocument) ?: return
        applyDocumentDirect(prev)
    }

    fun redo() {
        val next = undoHistory.redo(state.activeDocument) ?: return
        applyDocumentDirect(next)
    }

    fun dragSelectedKeyframe(
        keyIndex: Int,
        rawTimeMs: Double,
        rawValue: Double,
        widthPx: Float,
        heightPx: Float,
        snapThresholdPx: Float,
    ): Boolean {
        val layer = state.selectedLayer
        val prop = state.selectedProperty as? Property.Animated ?: return false
        if (keyIndex !in prop.keys.indices) return false
        val oldKey = prop.keys[keyIndex]
        val beatLayerTimes = state.preset.audio?.beatsMs.orEmpty().map { it - layer.startMs }
        val snap = CurveGraphEngine.snapKeyframeDrag(
            rawTimeMs = rawTimeMs,
            rawValue = rawValue,
            keyIndex = keyIndex,
            keys = prop.keys,
            playheadLayerMs = state.layerRelativePlayheadMs,
            beatLayerTimesMs = beatLayerTimes,
            layerDurationMs = layer.endMs - layer.startMs,
            defaultValue = state.selectedChannel.defaultValue,
            minVal = state.selectedChannel.min,
            maxVal = state.selectedChannel.max,
            viewport = state.curveViewport,
            widthPx = widthPx,
            heightPx = heightPx,
            snapThresholdPx = snapThresholdPx,
            snapEnabled = state.snapEnabled,
        )
        val newValue = if (state.graphMode == GraphMode.VALUE) snap.value else oldKey.value
        val updatedKeys = prop.keys.mapIndexed { idx, k ->
            if (idx == keyIndex) k.copy(timeMs = snap.timeMs, value = newValue) else k
        }
        val refOld = KeyBeatRef(layer.id, state.selectedChannel.id, oldKey.timeMs)
        val updatedBeats = state.activeDocument.beatLinks.toMutableMap()
        if (oldKey.timeMs != snap.timeMs) {
            updatedBeats.remove(refOld)
        }
        val newLayer = layer.withProperty(state.selectedChannel, Property.Animated(updatedKeys))
        val snappedChanged = snap.guides.isNotEmpty() && snap.guides != state.activeSnapGuides
        updateLayerInDocument(newLayer, updatedBeats, recordUndo = false, guides = snap.guides)
        return snappedChanged
    }

    fun dragBezierHandle(
        segmentIdx: Int,
        isOutgoing: Boolean,
        dragTimeMs: Double,
        dragValue: Double,
        widthPx: Float,
        heightPx: Float,
    ) {
        val layer = state.selectedLayer
        val prop = state.selectedProperty as? Property.Animated ?: return
        val updatedKeys = CurveGraphEngine.updateBezierHandle(
            keys = prop.keys,
            segmentIdx = segmentIdx,
            isOutgoingHandle = isOutgoing,
            dragTimeMs = dragTimeMs,
            dragValue = dragValue,
            mode = state.graphMode,
            mirrorMode = state.handleMirrorMode,
            viewport = state.curveViewport,
            widthPx = widthPx,
            heightPx = heightPx,
        )
        val newLayer = layer.withProperty(state.selectedChannel, Property.Animated(updatedKeys))
        updateLayerInDocument(newLayer, state.activeDocument.beatLinks, recordUndo = false)
    }

    fun applyEaseChip(ease: Ease) {
        val layer = state.selectedLayer
        val prop = state.selectedProperty
        if (prop is Property.Constant) {
            // Promote constant channel to a 2-key animated curve starting at playhead so one-tap ease works immediately
            val startT = (state.playheadMs - layer.startMs).coerceIn(0, (layer.endMs - layer.startMs - 100).coerceAtLeast(0))
            val endT = (startT + 500).coerceAtMost((layer.endMs - layer.startMs).coerceAtLeast(startT + 200))
            val promoted = Property.Animated(
                listOf(
                    Key(startT, prop.value, ease),
                    Key(endT, prop.value, Ease.Linear),
                ),
            )
            updateLayerInDocument(layer.withProperty(state.selectedChannel, promoted), state.activeDocument.beatLinks, recordUndo = true)
            state = state.copy(selectedKeyIndex = 0, selectedSegmentIndex = 0)
            return
        }
        val anim = prop as Property.Animated
        if (anim.keys.size < 2) {
            setBanner("Add a second keyframe to curve this segment")
            return
        }
        val updatedKeys = CurveGraphEngine.applyEaseToKeyOrSegment(
            keys = anim.keys,
            selectedKeyIndex = state.selectedKeyIndex,
            selectedSegmentIndex = state.selectedSegmentIndex,
            ease = ease,
        )
        updateLayerInDocument(
            layer.withProperty(state.selectedChannel, Property.Animated(updatedKeys)),
            state.activeDocument.beatLinks,
            recordUndo = true,
        )
    }

    fun addOrToggleKeyframeAtPlayhead() {
        val layer = state.selectedLayer
        val relTime = (state.playheadMs - layer.startMs).coerceIn(-600_000, 600_000)
        val prop = state.selectedProperty
        if (prop is Property.Animated) {
            val nearIdx = prop.keys.indexOfFirst { abs(it.timeMs - relTime) <= 15 }
            if (nearIdx >= 0) {
                val updated = CurveGraphEngine.removeKeyframeAt(prop, nearIdx)
                val beatLinks = state.activeDocument.beatLinks - KeyBeatRef(layer.id, state.selectedChannel.id, prop.keys[nearIdx].timeMs)
                updateLayerInDocument(layer.withProperty(state.selectedChannel, updated), beatLinks, recordUndo = true)
                val nextKeys = updated.asKeyList()
                state = state.copy(
                    selectedKeyIndex = if (updated is Property.Animated) 0 else null,
                    selectedSegmentIndex = if (nextKeys.size >= 2) 0 else null,
                )
                return
            }
        }
        val currentVal = prop.at(relTime.toDouble())
        val updated = CurveGraphEngine.upsertKeyframe(prop, relTime, currentVal)
        updateLayerInDocument(layer.withProperty(state.selectedChannel, updated), state.activeDocument.beatLinks, recordUndo = true)
        val newIdx = updated.keys.indexOfFirst { it.timeMs == relTime }.takeIf { it >= 0 } ?: 0
        state = state.copy(
            selectedKeyIndex = newIdx,
            selectedSegmentIndex = if (updated.keys.size >= 2) newIdx.coerceAtMost(updated.keys.lastIndex - 1) else null,
        )
    }

    fun deleteSelectedKeyframe() {
        val layer = state.selectedLayer
        val prop = state.selectedProperty as? Property.Animated ?: return
        val keyIdx = state.selectedKeyIndex ?: return
        if (keyIdx !in prop.keys.indices) return
        val removedTime = prop.keys[keyIdx].timeMs
        val updated = CurveGraphEngine.removeKeyframeAt(prop, keyIdx)
        val beatLinks = state.activeDocument.beatLinks - KeyBeatRef(layer.id, state.selectedChannel.id, removedTime)
        updateLayerInDocument(layer.withProperty(state.selectedChannel, updated), beatLinks, recordUndo = true)
        val nextKeys = (updated as? Property.Animated)?.keys.orEmpty()
        state = state.copy(
            selectedKeyIndex = if (nextKeys.isNotEmpty()) (keyIdx - 1).coerceIn(0, nextKeys.lastIndex) else null,
            selectedSegmentIndex = if (nextKeys.size >= 2) (keyIdx - 1).coerceIn(0, nextKeys.lastIndex - 1) else null,
        )
    }

    fun toggleBeatLockOnSelectedKey() {
        val beats = state.preset.audio?.beatsMs.orEmpty()
        if (beats.isEmpty()) {
            setBanner("Add beats in Audio tab first to lock keyframes to beats")
            return
        }
        val layer = state.selectedLayer
        val prop = state.selectedProperty as? Property.Animated ?: return
        val keyIdx = state.selectedKeyIndex ?: return
        if (keyIdx !in prop.keys.indices) return
        val key = prop.keys[keyIdx]
        val ref = KeyBeatRef(layer.id, state.selectedChannel.id, key.timeMs)
        val updatedLinks = state.activeDocument.beatLinks.toMutableMap()

        if (ref in updatedLinks) {
            updatedLinks.remove(ref)
            updateLayerInDocument(layer, updatedLinks, recordUndo = true)
            return
        }

        val compTime = layer.startMs + key.timeMs
        val nearestBeatIdx = beats.indices.minByOrNull { abs(beats[it] - compTime) } ?: return
        val targetRelTime = beats[nearestBeatIdx] - layer.startMs
        if (prop.keys.any { it.timeMs == targetRelTime && it !== key }) {
            setBanner("Another keyframe is already on Beat ${nearestBeatIdx + 1}")
            return
        }
        val updatedKeys = prop.keys.mapIndexed { i, k ->
            if (i == keyIdx) k.copy(timeMs = targetRelTime) else k
        }.sortedBy { it.timeMs }
        updatedLinks[KeyBeatRef(layer.id, state.selectedChannel.id, targetRelTime)] = nearestBeatIdx
        updateLayerInDocument(layer.withProperty(state.selectedChannel, Property.Animated(updatedKeys)), updatedLinks, recordUndo = true)
        val newIdx = updatedKeys.indexOfFirst { it.timeMs == targetRelTime }.takeIf { it >= 0 }
        state = state.copy(selectedKeyIndex = newIdx)
    }

    fun updateSelectedPropertyConstant(value: Double) {
        val layer = state.selectedLayer
        val clamped = value.coerceIn(state.selectedChannel.min, state.selectedChannel.max)
        val prop = state.selectedProperty
        val updatedProp = when (prop) {
            is Property.Constant -> Property.Constant(clamped)
            is Property.Animated -> {
                val rel = (state.playheadMs - layer.startMs)
                val exactIdx = prop.keys.indexOfFirst { abs(it.timeMs - rel) <= 15 }
                if (exactIdx >= 0) {
                    Property.Animated(prop.keys.mapIndexed { i, k -> if (i == exactIdx) k.copy(value = clamped) else k })
                } else {
                    CurveGraphEngine.upsertKeyframe(prop, rel, clamped)
                }
            }
        }
        updateLayerInDocument(layer.withProperty(state.selectedChannel, updatedProp), state.activeDocument.beatLinks, recordUndo = true)
    }

    // --- Timeline operations ---

    fun zoomTimelineAt(focalPx: Float, zoomFactor: Float) {
        state = state.copy(timelineViewport = state.timelineViewport.zoomAt(focalPx, zoomFactor))
    }

    fun panTimelineBy(dxPx: Float, viewportWidthPx: Float) {
        state = state.copy(timelineViewport = state.timelineViewport.panBy(dxPx, state.preset.canvas.durationMs, viewportWidthPx))
    }

    fun fitTimeline(viewportWidthPx: Float) {
        state = state.copy(timelineViewport = state.timelineViewport.fitComposition(state.preset.canvas.durationMs, viewportWidthPx))
    }

    fun scrubTimelinePlayhead(rawMs: Double, snapThresholdPx: Float) {
        val (snapped, guide) = TimelineEngine.snapTimelineTime(
            rawTimeMs = rawMs,
            preset = state.preset,
            ignoreLayerIndex = null,
            viewport = state.timelineViewport,
            snapThresholdPx = snapThresholdPx,
            snapEnabled = state.snapEnabled,
            includePlayhead = false,
        )
        state = state.copy(
            playheadMs = snapped,
            isPlaying = false,
            activeSnapGuides = listOfNotNull(guide),
        )
    }

    fun dragTimelineClip(layerIndex: Int, rawNewStartMs: Double, snapThresholdPx: Float) {
        val layer = state.preset.layers.getOrNull(layerIndex) ?: return
        val (snappedStart, guide) = TimelineEngine.snapTimelineTime(
            rawTimeMs = rawNewStartMs,
            preset = state.preset,
            ignoreLayerIndex = layerIndex,
            viewport = state.timelineViewport,
            snapThresholdPx = snapThresholdPx,
            snapEnabled = state.snapEnabled,
            playheadMs = state.playheadMs,
        )
        val moved = TimelineEngine.moveLayerClip(layer, snappedStart, state.preset.canvas.durationMs)
        replaceLayerAt(layerIndex, moved, recordUndo = false, guides = listOfNotNull(guide))
    }

    fun trimTimelineClipStart(layerIndex: Int, rawStartMs: Double, snapThresholdPx: Float) {
        val layer = state.preset.layers.getOrNull(layerIndex) ?: return
        val (snapped, guide) = TimelineEngine.snapTimelineTime(
            rawTimeMs = rawStartMs,
            preset = state.preset,
            ignoreLayerIndex = layerIndex,
            viewport = state.timelineViewport,
            snapThresholdPx = snapThresholdPx,
            snapEnabled = state.snapEnabled,
            playheadMs = state.playheadMs,
        )
        val trimmed = TimelineEngine.trimLayerStart(layer, snapped)
        replaceLayerAt(layerIndex, trimmed, recordUndo = false, guides = listOfNotNull(guide))
    }

    fun trimTimelineClipEnd(layerIndex: Int, rawEndMs: Double, snapThresholdPx: Float) {
        val layer = state.preset.layers.getOrNull(layerIndex) ?: return
        val (snapped, guide) = TimelineEngine.snapTimelineTime(
            rawTimeMs = rawEndMs,
            preset = state.preset,
            ignoreLayerIndex = layerIndex,
            viewport = state.timelineViewport,
            snapThresholdPx = snapThresholdPx,
            snapEnabled = state.snapEnabled,
            playheadMs = state.playheadMs,
        )
        val trimmed = TimelineEngine.trimLayerEnd(layer, snapped, state.preset.canvas.durationMs)
        replaceLayerAt(layerIndex, trimmed, recordUndo = false, guides = listOfNotNull(guide))
    }

    fun setLayerFit(fit: Fit) {
        updateLayerInDocument(state.selectedLayer.copy(fit = fit), state.activeDocument.beatLinks, recordUndo = true)
    }

    fun setLayerSlot(slotId: String) {
        updateLayerInDocument(state.selectedLayer.copy(slot = slotId), state.activeDocument.beatLinks, recordUndo = true)
    }

    fun addNewLayer() {
        val layers = state.preset.layers
        if (layers.size >= PresetParser.MAX_LAYERS) {
            setBanner("Maximum ${PresetParser.MAX_LAYERS} layers reached")
            return
        }
        val imageSlots = state.preset.slots.filter { it.type == SlotType.IMAGE }
        val newSlotId = if (imageSlots.isEmpty()) "photo${layers.size + 1}" else imageSlots[layers.size % imageSlots.size].id
        val updatedSlots = if (state.preset.slots.any { it.id == newSlotId }) {
            state.preset.slots
        } else {
            state.preset.slots + Slot(newSlotId, SlotType.IMAGE)
        }
        val uniqueId = generateUniqueLayerId(layers)
        val start = state.playheadMs.coerceIn(0, (state.preset.canvas.durationMs - 400).coerceAtLeast(0))
        val end = (start + 2000).coerceAtMost(state.preset.canvas.durationMs).coerceAtLeast(start + 100)
        val newLayer = Layer(
            id = uniqueId,
            slot = newSlotId,
            startMs = start,
            endMs = end,
            fit = Fit.COVER,
            x = Property.Constant(0.0),
            y = Property.Constant(0.0),
            scale = Property.Animated(listOf(Key(0, 1.15, Ease.Bezier(0.3333, 0.0, 0.6667, 1.0)), Key((end - start).coerceAtMost(500), 1.0, Ease.Linear))),
            rotation = Property.Constant(0.0),
            opacity = Property.Constant(1.0),
            effects = emptyList(),
        )
        val prev = state.activeDocument
        val updatedPreset = prev.preset.copy(slots = updatedSlots, layers = layers + newLayer)
        val nextDoc = prev.copy(preset = updatedPreset)
        commitDiscreteDocument(nextDoc)
        selectLayer(updatedPreset.layers.lastIndex)
    }

    fun duplicateSelectedLayer() {
        val layers = state.preset.layers
        if (layers.size >= PresetParser.MAX_LAYERS) {
            setBanner("Maximum ${PresetParser.MAX_LAYERS} layers reached")
            return
        }
        val source = state.selectedLayer
        val copyId = generateUniqueLayerId(layers)
        val duplicated = source.copy(id = copyId)
        val insertAt = (state.selectedLayerIndex + 1).coerceIn(0, layers.size)
        val updatedLayers = layers.toMutableList().apply { add(insertAt, duplicated) }
        commitDiscreteDocument(state.activeDocument.copy(preset = state.preset.copy(layers = updatedLayers)))
        selectLayer(insertAt)
    }

    fun deleteSelectedLayer() {
        val layers = state.preset.layers
        if (layers.size <= 1) {
            setBanner("At least 1 clip is required on timeline")
            return
        }
        val removeIdx = state.selectedLayerIndex
        val removed = layers[removeIdx]
        val updatedLayers = layers.filterIndexed { i, _ -> i != removeIdx }
        val updatedLinks = state.activeDocument.beatLinks.filterKeys { it.layerId != removed.id }
        commitDiscreteDocument(state.activeDocument.copy(preset = state.preset.copy(layers = updatedLayers), beatLinks = updatedLinks))
        selectLayer(removeIdx.coerceAtMost(updatedLayers.lastIndex))
    }

    /**
     * Creates a brand-new multi-photo project with sequential clips & slots (`photo1..photoN`).
     */
    fun createProjectFromPhotos(
        projectId: String,
        name: String,
        photoCount: Int,
        width: Int = 1080,
        height: Int = 1920,
        fps: Int = 60,
        clipDurationMs: Int = 2000,
    ): List<String> {
        val safeCount = photoCount.coerceIn(1, PresetParser.MAX_LAYERS)
        val perClip = clipDurationMs.coerceIn(500, PresetParser.MAX_DURATION_MS / safeCount)
        val totalDuration = (safeCount * perClip).coerceIn(1000, PresetParser.MAX_DURATION_MS)
        val slots = (1..safeCount).map { Slot("photo$it", SlotType.IMAGE) } + Slot("music", SlotType.AUDIO)
        val beats = (0 until safeCount).map { it * perClip }
        val snapEase = Ease.Bezier(0.2, 0.8, 0.2, 1.0)
        val layers = (0 until safeCount).map { idx ->
            val start = idx * perClip
            val end = ((idx + 1) * perClip).coerceAtMost(totalDuration)
            val animDur = (end - start).coerceAtMost(600)
            Layer(
                id = "l${idx + 1}",
                slot = "photo${idx + 1}",
                startMs = start,
                endMs = end,
                fit = Fit.COVER,
                x = Property.Constant(0.0),
                y = Property.Constant(0.0),
                scale = Property.Animated(listOf(Key(0, 1.18, snapEase), Key(animDur, 1.0, Ease.Linear))),
                rotation = Property.Constant(0.0),
                opacity = Property.Constant(1.0),
                effects = emptyList(),
            )
        }
        val preset = Preset(
            name = name.ifBlank { "My Edit" },
            author = "You",
            license = "CC0-1.0",
            canvas = PresetCanvas(width, height, fps, totalDuration, "#0A0D12"),
            slots = slots,
            audio = Audio("music", 0, beats),
            layers = layers,
        )
        val doc = PresetDocument(id = projectId, preset = preset, beatLinks = emptyMap(), isBuiltIn = false)
        openDocument(doc, studioMode = StudioMode.EDITOR)
        return (1..safeCount).map { "photo$it" }
    }

    /**
     * Appends [count] new photo clips sequentially to the end of the timeline, expanding
     * composition duration if needed, and returns the newly generated slot IDs.
     */
    fun appendPhotoLayers(count: Int, clipDurationMs: Int = 2000): List<String> {
        val currentLayers = state.preset.layers
        val availableLayerRoom = (PresetParser.MAX_LAYERS - currentLayers.size).coerceAtLeast(0)
        val existingImageSlots = state.preset.slots.count { it.type == SlotType.IMAGE }
        val availableSlotRoom = (PresetParser.MAX_SLOTS - state.preset.slots.size).coerceAtLeast(0)
        val addCount = minOf(count, availableLayerRoom, availableSlotRoom)
        if (addCount <= 0) {
            setBanner("Maximum clips or slots reached (${PresetParser.MAX_LAYERS} clips)")
            return emptyList()
        }

        val usedSlotIds = state.preset.slots.map { it.id }.toMutableSet()
        val usedLayerIds = currentLayers.map { it.id }.toMutableSet()
        val newSlots = mutableListOf<Slot>()
        val newLayers = mutableListOf<Layer>()
        val createdSlotIds = mutableListOf<String>()

        var cursorMs = currentLayers.maxOfOrNull { it.endMs } ?: 0
        var slotCounter = existingImageSlots + 1
        var layerCounter = currentLayers.size + 1
        val snapEase = Ease.Bezier(0.2, 0.8, 0.2, 1.0)

        repeat(addCount) {
            if (cursorMs + 200 > PresetParser.MAX_DURATION_MS) return@repeat
            while ("photo$slotCounter" in usedSlotIds) slotCounter++
            val slotId = "photo$slotCounter"
            usedSlotIds += slotId

            while ("l$layerCounter" in usedLayerIds) layerCounter++
            val layerId = "l$layerCounter"
            usedLayerIds += layerId

            val endMs = (cursorMs + clipDurationMs).coerceAtMost(PresetParser.MAX_DURATION_MS)
            val animDur = (endMs - cursorMs).coerceAtMost(600)
            newSlots += Slot(slotId, SlotType.IMAGE)
            newLayers += Layer(
                id = layerId,
                slot = slotId,
                startMs = cursorMs,
                endMs = endMs,
                fit = Fit.COVER,
                x = Property.Constant(0.0),
                y = Property.Constant(0.0),
                scale = Property.Animated(listOf(Key(0, 1.15, snapEase), Key(animDur, 1.0, Ease.Linear))),
                rotation = Property.Constant(0.0),
                opacity = Property.Constant(1.0),
                effects = emptyList(),
            )
            createdSlotIds += slotId
            cursorMs = endMs
        }

        if (newLayers.isEmpty()) {
            setBanner("Composition max length (10 min) reached")
            return emptyList()
        }

        val updatedDuration = maxOf(state.preset.canvas.durationMs, cursorMs)
        val updatedPreset = state.preset.copy(
            canvas = state.preset.canvas.copy(durationMs = updatedDuration),
            slots = state.preset.slots + newSlots,
            layers = currentLayers + newLayers,
        )
        val firstNewIndex = currentLayers.size
        commitDiscreteDocument(state.activeDocument.copy(preset = updatedPreset))
        selectLayer(firstNewIndex, jumpToStartIfOutside = true)
        return createdSlotIds
    }

    fun splitSelectedLayerAtPlayhead() {
        val layers = state.preset.layers
        if (layers.size >= PresetParser.MAX_LAYERS) {
            setBanner("Maximum ${PresetParser.MAX_LAYERS} clips reached")
            return
        }
        val idx = state.selectedLayerIndex
        val layer = state.selectedLayer
        val splitMs = state.playheadMs
        if (splitMs <= layer.startMs + 100 || splitMs >= layer.endMs - 100) {
            setBanner("Move playhead inside the selected clip to split")
            return
        }
        val offsetMs = splitMs - layer.startMs
        fun shiftPropForRight(prop: Property): Property = when (prop) {
            is Property.Constant -> prop
            is Property.Animated -> Property.Animated(
                prop.keys.map { it.copy(timeMs = (it.timeMs - offsetMs).coerceIn(-600_000, 600_000)) },
            )
        }
        val left = layer.copy(endMs = splitMs)
        val rightId = generateUniqueLayerId(layers)
        val right = layer.copy(
            id = rightId,
            startMs = splitMs,
            endMs = layer.endMs,
            x = shiftPropForRight(layer.x),
            y = shiftPropForRight(layer.y),
            scale = shiftPropForRight(layer.scale),
            rotation = shiftPropForRight(layer.rotation),
            opacity = shiftPropForRight(layer.opacity),
            effects = layer.effects.map { fx ->
                fx.copy(numbers = fx.numbers.mapValues { (_, p) -> shiftPropForRight(p) })
            },
        )
        val updatedLayers = layers.toMutableList().apply {
            set(idx, left)
            add(idx + 1, right)
        }
        commitDiscreteDocument(state.activeDocument.copy(preset = state.preset.copy(layers = updatedLayers)))
        selectLayer(idx + 1)
    }

    fun applyMotionPreset(presetId: String) {
        val updatedLayer = MotionPresets.applyToLayer(state.selectedLayer, presetId)
        updateLayerInDocument(updatedLayer, state.activeDocument.beatLinks, recordUndo = true)
        val focusChannel = when (presetId) {
            "slide_left" -> PropertyChannel.TransformX
            "slide_up" -> PropertyChannel.TransformY
            "tilt_spin" -> PropertyChannel.TransformRotation
            "fade_in" -> PropertyChannel.Opacity
            else -> PropertyChannel.TransformScale
        }
        selectChannel(focusChannel)
    }

    fun setSelectedLayerDuration(durationMs: Int) {
        val layer = state.selectedLayer
        val clampedDur = durationMs.coerceIn(200, 60_000)
        val newEnd = (layer.startMs + clampedDur).coerceAtMost(PresetParser.MAX_DURATION_MS)
        val updatedLayer = layer.copy(endMs = newEnd)
        val updatedDuration = maxOf(state.preset.canvas.durationMs, newEnd)
        val prev = state.activeDocument
        val updatedLayers = prev.preset.layers.mapIndexed { idx, l ->
            if (idx == state.selectedLayerIndex) updatedLayer else l
        }
        val nextDoc = prev.copy(
            preset = prev.preset.copy(
                canvas = prev.preset.canvas.copy(durationMs = updatedDuration),
                layers = updatedLayers,
            ),
        )
        commitDiscreteDocument(nextDoc)
    }

    fun moveSelectedLayerOnCanvas(dxCanvasPx: Double, dyCanvasPx: Double) {
        val layer = state.selectedLayer
        val rel = state.layerRelativePlayheadMs
        val newX = (layer.x.at(rel) + dxCanvasPx).coerceIn(-100_000.0, 100_000.0)
        val newY = (layer.y.at(rel) + dyCanvasPx).coerceIn(-100_000.0, 100_000.0)
        val updatedX = updatePropertyAtCurrentTime(layer.x, rel.roundToInt(), newX)
        val updatedY = updatePropertyAtCurrentTime(layer.y, rel.roundToInt(), newY)
        updateLayerInDocument(layer.copy(x = updatedX, y = updatedY), state.activeDocument.beatLinks, recordUndo = false)
    }

    fun scaleSelectedLayerOnCanvas(scaleMultiplier: Double) {
        val layer = state.selectedLayer
        val rel = state.layerRelativePlayheadMs
        val newScale = (layer.scale.at(rel) * scaleMultiplier).coerceIn(0.05, 100.0)
        val updatedScale = updatePropertyAtCurrentTime(layer.scale, rel.roundToInt(), newScale)
        updateLayerInDocument(layer.copy(scale = updatedScale), state.activeDocument.beatLinks, recordUndo = false)
    }

    fun setAudioDisplayLabel(label: String?) {
        ensureAudioPresent()
        state = state.copy(audioDisplayLabel = label)
    }

    fun renameProject(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        commitDiscreteDocument(state.activeDocument.copy(preset = state.preset.copy(name = clean)))
    }

    private fun updatePropertyAtCurrentTime(prop: Property, relTimeMs: Int, value: Double): Property =
        when (prop) {
            is Property.Constant -> Property.Constant(value)
            is Property.Animated -> {
                val nearIdx = prop.keys.indexOfFirst { abs(it.timeMs - relTimeMs) <= 25 }
                if (nearIdx >= 0) {
                    Property.Animated(prop.keys.mapIndexed { i, k -> if (i == nearIdx) k.copy(value = value) else k })
                } else {
                    CurveGraphEngine.upsertKeyframe(prop, relTimeMs, value)
                }
            }
        }

    fun addEffectToSelectedLayer(effectUse: String) {
        val spec = state.effectsSpec[effectUse] ?: return
        val layer = state.selectedLayer
        if (layer.effects.size >= PresetParser.MAX_EFFECTS) {
            setBanner("Maximum ${PresetParser.MAX_EFFECTS} effects per layer")
            return
        }
        val numbers = mutableMapOf<String, Property>()
        val flags = mutableMapOf<String, Boolean>()
        spec.params.forEach { (name, paramSpec) ->
            when (paramSpec) {
                is ParamSpec.Number -> numbers[name] = Property.Constant(paramSpec.default)
                is ParamSpec.Flag -> flags[name] = paramSpec.default
            }
        }
        val newEffect = Effect(use = effectUse, numbers = numbers, flags = flags)
        updateLayerInDocument(layer.copy(effects = layer.effects + newEffect), state.activeDocument.beatLinks, recordUndo = true)
    }

    fun removeEffectFromSelectedLayer(effectIndex: Int) {
        val layer = state.selectedLayer
        if (effectIndex !in layer.effects.indices) return
        val updatedEffects = layer.effects.filterIndexed { i, _ -> i != effectIndex }
        val updatedLayer = layer.copy(effects = updatedEffects)
        updateLayerInDocument(updatedLayer, state.activeDocument.beatLinks, recordUndo = true)
        if (state.selectedChannel is PropertyChannel.EffectNumber) {
            state = state.copy(selectedChannel = PropertyChannel.TransformScale)
        }
    }

    fun toggleEffectFlag(effectIndex: Int, flagName: String) {
        val layer = state.selectedLayer
        val fx = layer.effects.getOrNull(effectIndex) ?: return
        val current = fx.flags[flagName] ?: false
        val updatedEffects = layer.effects.mapIndexed { idx, item ->
            if (idx == effectIndex) item.copy(flags = item.flags + (flagName to !current)) else item
        }
        updateLayerInDocument(layer.copy(effects = updatedEffects), state.activeDocument.beatLinks, recordUndo = true)
    }

    fun addImageSlot(slotId: String) {
        val clean = slotId.trim()
        if (clean.isEmpty() || state.preset.slots.any { it.id == clean }) return
        if (state.preset.slots.size >= PresetParser.MAX_SLOTS) return
        val updated = state.preset.copy(slots = state.preset.slots + Slot(clean, SlotType.IMAGE))
        commitDiscreteDocument(state.activeDocument.copy(preset = updated))
    }

    fun setMediaSlotOverride(slotId: String, uriString: String?, displayLabel: String?) {
        state = state.copy(
            mediaSlots = state.mediaSlots + (slotId to MediaSlotOverride(uriString, displayLabel)),
        )
    }

    fun updateAudioSourceStart(sourceStartMs: Int) {
        val currentAudio = ensureAudioPresent()
        val updatedAudio = currentAudio.copy(sourceStartMs = sourceStartMs.coerceAtLeast(0))
        commitDiscreteDocument(state.activeDocument.copy(preset = state.preset.copy(audio = updatedAudio)))
    }

    fun addBeatAtPlayhead() {
        val currentAudio = ensureAudioPresent()
        val t = state.playheadMs.coerceIn(0, state.preset.canvas.durationMs)
        if (t in currentAudio.beatsMs) return
        val nextBeats = (currentAudio.beatsMs + t).sorted()
        commitDiscreteDocument(state.activeDocument.copy(preset = state.preset.copy(audio = currentAudio.copy(beatsMs = nextBeats))))
    }

    fun removeBeatAt(index: Int) {
        val currentAudio = state.preset.audio ?: return
        if (index !in currentAudio.beatsMs.indices) return
        val nextBeats = currentAudio.beatsMs.filterIndexed { i, _ -> i != index }
        commitDiscreteDocument(state.activeDocument.copy(preset = state.preset.copy(audio = currentAudio.copy(beatsMs = nextBeats))))
    }

    fun generateBpmBeats(bpm: Int, startOffsetMs: Int = 0) {
        val clampedBpm = bpm.coerceIn(40, 240)
        val intervalMs = (60_000.0 / clampedBpm).roundToInt().coerceAtLeast(250)
        val duration = state.preset.canvas.durationMs
        val beats = mutableListOf<Int>()
        var t = startOffsetMs.coerceIn(0, duration)
        while (t <= duration && beats.size < PresetParser.MAX_BEATS) {
            beats += t
            t += intervalMs
        }
        val currentAudio = ensureAudioPresent()
        commitDiscreteDocument(state.activeDocument.copy(preset = state.preset.copy(audio = currentAudio.copy(beatsMs = beats))))
    }

    fun exportCurrentJson(): String = PresetJsonCodec.serialize(state.preset, state.activeDocument.beatLinks)

    fun importPresetJson(nameId: String, rawJson: String): List<PresetError> {
        val (doc, errors) = PresetCatalog.parsePresetDocument(nameId, rawJson, state.effectsSpec, isBuiltIn = false)
        if (doc != null && errors.isEmpty()) {
            openDocument(doc, studioMode = StudioMode.EDITOR)
        }
        return errors
    }

    fun clearBanner() {
        state = state.copy(statusBanner = null)
    }

    private fun ensureAudioPresent(): Audio {
        state.preset.audio?.let { return it }
        val existingSlot = state.preset.slots.firstOrNull { it.type == SlotType.AUDIO }?.id
        val slotId = existingSlot ?: "music"
        if (existingSlot == null) {
            val updatedSlots = state.preset.slots + Slot(slotId, SlotType.AUDIO)
            commitDiscreteDocument(
                state.activeDocument.copy(
                    preset = state.preset.copy(slots = updatedSlots, audio = Audio(slotId, 0, emptyList())),
                ),
            )
        }
        return Audio(slotId, 0, emptyList())
    }

    private fun updateLayerInDocument(
        updatedLayer: Layer,
        beatLinks: Map<KeyBeatRef, Int>,
        recordUndo: Boolean,
        guides: List<SnapGuide> = emptyList(),
    ) {
        replaceLayerAt(state.selectedLayerIndex, updatedLayer, beatLinks, recordUndo, guides)
    }

    private fun replaceLayerAt(
        layerIndex: Int,
        updatedLayer: Layer,
        beatLinks: Map<KeyBeatRef, Int> = state.activeDocument.beatLinks,
        recordUndo: Boolean,
        guides: List<SnapGuide> = emptyList(),
    ) {
        val prevDoc = state.activeDocument
        val updatedLayers = prevDoc.preset.layers.mapIndexed { idx, l ->
            if (idx == layerIndex) updatedLayer else l
        }
        val nextDoc = prevDoc.copy(
            preset = prevDoc.preset.copy(layers = updatedLayers),
            beatLinks = beatLinks,
        )
        if (recordUndo) {
            undoHistory.recordDiscreteChange(prevDoc, nextDoc)
        }
        applyDocumentDirect(nextDoc, guides)
    }

    private fun commitDiscreteDocument(nextDoc: PresetDocument) {
        undoHistory.recordDiscreteChange(state.activeDocument, nextDoc)
        applyDocumentDirect(nextDoc)
    }

    private fun applyDocumentDirect(doc: PresetDocument, guides: List<SnapGuide> = emptyList()) {
        val safeLayerIdx = state.selectedLayerIndex.coerceIn(0, doc.preset.layers.lastIndex)
        val layer = doc.preset.layers[safeLayerIdx]
        val available = layer.availableChannels(state.effectsSpec)
        val safeChannel = available.firstOrNull { it.id == state.selectedChannel.id }
            ?: pickDefaultChannel(layer, state.effectsSpec)
        val keys = layer.propertyFor(safeChannel).asKeyList()
        val safeKeyIdx = state.selectedKeyIndex?.takeIf { it in keys.indices } ?: keys.indices.firstOrNull()
        val safeSegIdx = state.selectedSegmentIndex?.takeIf { it in 0 until keys.lastIndex }
            ?: if (keys.size >= 2) 0 else null
        val nextViewport = if (state.autoZoomHeight) {
            recomputeAutoHeightViewport(
                state.curveViewport,
                visibleKeysListForGraph(layer, safeChannel, state.separateDimensions),
                state.graphMode,
                safeChannel,
            )
        } else {
            state.curveViewport
        }
        val updatedLibrary = state.library.map { if (it.id == doc.id) doc else it }
        state = state.copy(
            library = updatedLibrary,
            activeDocument = doc,
            selectedLayerIndex = safeLayerIdx,
            selectedChannel = safeChannel,
            selectedKeyIndex = safeKeyIdx,
            selectedSegmentIndex = safeSegIdx,
            curveViewport = nextViewport,
            activeSnapGuides = guides,
            canUndo = undoHistory.canUndo,
            canRedo = undoHistory.canRedo,
            validationErrors = validatePreset(doc.preset, doc.beatLinks),
            waveformBars = TimelineEngine.generateWaveformBars(doc.preset.audio, doc.preset.canvas.durationMs),
        )
    }

    private fun validatePreset(preset: Preset, beatLinks: Map<KeyBeatRef, Int>): List<PresetError> {
        val json = PresetJsonCodec.serialize(preset, beatLinks)
        return when (val res = parser.parse(json)) {
            is ParseResult.Ok -> emptyList()
            is ParseResult.Failed -> res.errors
        }
    }

    private fun setBanner(message: String) {
        state = state.copy(statusBanner = message)
    }

    private fun generateUniqueLayerId(layers: List<Layer>): String {
        val used = layers.map { it.id }.toSet()
        var i = layers.size + 1
        while ("l$i" in used) i++
        return "l$i"
    }

    private fun pickDefaultChannel(layer: Layer, effectsSpec: Map<String, EffectSpec>): PropertyChannel {
        val channels = layer.availableChannels(effectsSpec)
        return channels.firstOrNull { layer.propertyFor(it) is Property.Animated }
            ?: PropertyChannel.TransformScale
    }

    private fun visibleKeysListForGraph(
        layer: Layer,
        channel: PropertyChannel,
        separateDimensions: Boolean,
    ): List<List<Key>> {
        return if (!separateDimensions && (channel == PropertyChannel.TransformX || channel == PropertyChannel.TransformY)) {
            listOf(layer.x.asKeyList(), layer.y.asKeyList())
        } else {
            listOf(layer.propertyFor(channel).asKeyList())
        }
    }

    private fun recomputeAutoHeightViewport(
        viewport: CurveViewport,
        keysList: List<List<Key>>,
        mode: GraphMode,
        channel: PropertyChannel,
    ): CurveViewport {
        val (minV, maxV) = CurveGraphEngine.computeAutoValueBounds(
            keysList = keysList,
            mode = mode,
            visibleMinTimeMs = viewport.minTimeMs,
            visibleMaxTimeMs = viewport.maxTimeMs,
            minSpanFloor = minSpanFloorFor(channel, mode),
        )
        return viewport.copy(minValue = minV, maxValue = maxV)
    }

    private fun minSpanFloorFor(channel: PropertyChannel, mode: GraphMode): Double {
        if (mode == GraphMode.SPEED) return 1.0
        return when (channel) {
            PropertyChannel.TransformX, PropertyChannel.TransformY -> 240.0
            PropertyChannel.TransformRotation -> 20.0
            PropertyChannel.Opacity -> 0.5
            PropertyChannel.TransformScale -> 0.45
            is PropertyChannel.EffectNumber -> ((channel.max - channel.min) * 0.12).coerceIn(0.4, 10.0)
        }
    }
}
