// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.freeelite.app.editor.model.PresetCatalog
import org.freeelite.app.editor.model.PresetDocument
import org.freeelite.app.editor.model.PropertyChannel
import org.freeelite.app.editor.model.StudioMode
import org.freeelite.app.editor.model.WorkspaceTab
import org.freeelite.app.editor.state.EditorStateStore
import org.freeelite.app.editor.state.EditorUiState
import org.freeelite.model.Ease
import org.freeelite.model.EffectSpec
import org.freeelite.model.Fit
import org.freeelite.model.PresetError
import org.freeelite.model.parseEffectManifest

enum class AppScreen {
    PRESET_HUB,
    STUDIO_EDITOR,
}

class FreeEliteViewModel(application: Application) : AndroidViewModel(application) {
    private val store: EditorStateStore
    private val _uiState: MutableStateFlow<EditorUiState>
    val uiState: StateFlow<EditorUiState>

    private val _currentScreen = MutableStateFlow(AppScreen.PRESET_HUB)
    val currentScreen: StateFlow<AppScreen> = _currentScreen.asStateFlow()

    private val _slotBitmaps = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())
    val slotBitmaps: StateFlow<Map<String, ImageBitmap>> = _slotBitmaps.asStateFlow()

    private var playbackJob: Job? = null

    init {
        val effects = loadShaderSpecs()
        val library = loadLibrary(effects)
        store = EditorStateStore(library, effects)
        _uiState = MutableStateFlow(store.state)
        uiState = _uiState.asStateFlow()
    }

    private fun loadShaderSpecs(): Map<String, EffectSpec> {
        val assets = getApplication<Application>().assets
        val map = mutableMapOf<String, EffectSpec>()
        runCatching {
            val shaderDirs = assets.list("shaders").orEmpty()
            for (dir in shaderDirs) {
                val manifestPath = "shaders/$dir/manifest.json"
                runCatching {
                    val text = assets.open(manifestPath).bufferedReader().use { it.readText() }
                    val spec = parseEffectManifest(text)
                    map[spec.key] = spec
                }
            }
        }
        if (map.isEmpty()) {
            map.putAll(PresetCatalog.defaultEffectsMap())
        }
        return map
    }

    private fun loadLibrary(effects: Map<String, EffectSpec>): List<PresetDocument> {
        val docs = mutableListOf<PresetDocument>()
        val seenNames = mutableSetOf<String>()
        val assets = getApplication<Application>().assets
        runCatching {
            val exampleFiles = assets.list("examples").orEmpty().filter { it.endsWith(".json") }
            for (file in exampleFiles) {
                val raw = assets.open("examples/$file").bufferedReader().use { it.readText() }
                val (doc, _) = PresetCatalog.parsePresetDocument("asset_$file", raw, effects, isBuiltIn = true)
                if (doc != null && seenNames.add(doc.preset.name)) {
                    docs += doc
                }
            }
        }
        for ((id, raw) in PresetCatalog.builtInPresetTemplates) {
            val (doc, _) = PresetCatalog.parsePresetDocument(id, raw, effects, isBuiltIn = true)
            if (doc != null && seenNames.add(doc.preset.name)) {
                docs += doc
            }
        }
        if (docs.isEmpty()) {
            val (fallbackId, fallbackRaw) = PresetCatalog.builtInPresetTemplates.first()
            val (doc, _) = PresetCatalog.parsePresetDocument(fallbackId, fallbackRaw, effects, isBuiltIn = true)
            if (doc != null) docs += doc
        }
        return docs
    }

    fun openInPlayer(document: PresetDocument) {
        stopPlaybackLoop()
        store.openDocument(document, studioMode = StudioMode.PLAYER)
        _currentScreen.value = AppScreen.STUDIO_EDITOR
        syncState()
    }

    fun openInEditor(document: PresetDocument) {
        stopPlaybackLoop()
        store.openDocument(document, studioMode = StudioMode.EDITOR)
        _currentScreen.value = AppScreen.STUDIO_EDITOR
        syncState()
    }

    fun navigateToHub() {
        stopPlaybackLoop()
        store.setPlaying(false)
        _currentScreen.value = AppScreen.PRESET_HUB
        syncState()
    }

    fun createNewProject(
        name: String,
        width: Int,
        height: Int,
        fps: Int,
        durationMs: Int,
        background: String,
    ): List<PresetError> {
        val raw = PresetCatalog.createBlankPresetJson(name, width, height, fps, durationMs, background)
        val errors = store.importPresetJson("project_${System.currentTimeMillis()}", raw)
        if (errors.isEmpty()) {
            _currentScreen.value = AppScreen.STUDIO_EDITOR
        }
        syncState()
        return errors
    }

    fun importJsonPreset(rawJson: String): List<PresetError> {
        val errors = store.importPresetJson("import_${System.currentTimeMillis()}", rawJson)
        if (errors.isEmpty()) {
            _currentScreen.value = AppScreen.STUDIO_EDITOR
        }
        syncState()
        return errors
    }

    fun assignImageToSlot(slotId: String, uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            val decoded = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { stream ->
                        val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
                        val bmp = BitmapFactory.decodeStream(stream, null, options) ?: return@use null
                        scaleDownIfOversized(bmp, 1600)
                    }
                }.getOrNull()
            }
            if (decoded != null) {
                _slotBitmaps.value = _slotBitmaps.value + (slotId to decoded.asImageBitmap())
                store.setMediaSlotOverride(slotId, uri.toString(), uri.lastPathSegment ?: "Picked Photo")
                syncState()
            }
        }
    }

    private fun scaleDownIfOversized(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxEdge && h <= maxEdge) return bitmap
        val ratio = maxEdge.toFloat() / maxOf(w, h).toFloat()
        return Bitmap.createScaledBitmap(
            bitmap,
            (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1),
            true,
        )
    }

    fun togglePlayback() {
        store.togglePlayback()
        syncState()
        if (store.state.isPlaying) startPlaybackLoop() else stopPlaybackLoop()
    }

    private fun startPlaybackLoop() {
        playbackJob?.cancel()
        playbackJob = viewModelScope.launch {
            var lastNs = System.nanoTime()
            while (isActive && store.state.isPlaying) {
                val intervalMs = (1000L / store.state.preset.canvas.fps.coerceIn(1, 60)).coerceAtLeast(16L)
                delay(intervalMs)
                val nowNs = System.nanoTime()
                val elapsedMs = ((nowNs - lastNs) / 1_000_000L).toInt().coerceIn(1, 100)
                lastNs = nowNs
                store.stepPlayheadBy(elapsedMs)
                syncState()
                if (!store.state.isPlaying) break
            }
        }
    }

    private fun stopPlaybackLoop() {
        playbackJob?.cancel()
        playbackJob = null
    }

    fun setStudioMode(mode: StudioMode) { store.setStudioMode(mode); syncState() }
    fun setWorkspaceTab(tab: WorkspaceTab) { store.setWorkspaceTab(tab); syncState() }
    fun toggleLooping() { store.toggleLooping(); syncState() }
    fun setPlayheadMs(ms: Int) { store.setPlayheadMs(ms); syncState() }
    fun jumpToAdjacentBeat(forward: Boolean) { stopPlaybackLoop(); store.jumpToAdjacentBeat(forward); syncState() }
    fun jumpToAdjacentKeyframe(forward: Boolean) { stopPlaybackLoop(); store.jumpToAdjacentKeyframe(forward); syncState() }
    fun selectLayer(index: Int, jumpIfOutside: Boolean = false) { store.selectLayer(index, jumpIfOutside); syncState() }
    fun selectChannel(channel: PropertyChannel) { store.selectChannel(channel); syncState() }
    fun toggleSeparateDimensions() { store.toggleSeparateDimensions(); syncState() }
    fun toggleGraphMode() { store.toggleGraphMode(); syncState() }
    fun toggleReferenceGraph() { store.toggleReferenceGraph(); syncState() }
    fun toggleAutoZoomHeight() { store.toggleAutoZoomHeight(); syncState() }
    fun toggleSnap() { store.toggleSnap(); syncState() }
    fun cycleHandleMirrorMode() { store.cycleHandleMirrorMode(); syncState() }
    fun fitCurveAll() { store.fitCurveAll(); syncState() }
    fun fitCurveSelection() { store.fitCurveSelection(); syncState() }
    fun zoomCurveAt(fx: Float, fy: Float, zx: Float, zy: Float, w: Float, h: Float) { store.zoomCurveAt(fx, fy, zx, zy, w, h); syncState() }
    fun panCurveBy(dx: Float, dy: Float, w: Float, h: Float) { store.panCurveBy(dx, dy, w, h); syncState() }
    fun selectKeyAndSegment(k: Int?, s: Int?) { store.selectKeyAndSegment(k, s); syncState() }
    fun beginDragTransaction() { store.beginDragTransaction(); syncState() }
    fun commitDragTransaction() { store.commitDragTransaction(); syncState() }
    fun cancelDragTransaction() { store.cancelDragTransaction(); syncState() }
    fun undo() { store.undo(); syncState() }
    fun redo() { store.redo(); syncState() }

    fun dragSelectedKeyframe(keyIndex: Int, rawTimeMs: Double, rawValue: Double, w: Float, h: Float, snapPx: Float): Boolean {
        val snapped = store.dragSelectedKeyframe(keyIndex, rawTimeMs, rawValue, w, h, snapPx)
        syncState()
        return snapped
    }

    fun dragBezierHandle(segIdx: Int, isOut: Boolean, timeMs: Double, value: Double, w: Float, h: Float) {
        store.dragBezierHandle(segIdx, isOut, timeMs, value, w, h)
        syncState()
    }

    fun applyEaseChip(ease: Ease) { store.applyEaseChip(ease); syncState() }
    fun addOrToggleKeyframeAtPlayhead() { store.addOrToggleKeyframeAtPlayhead(); syncState() }
    fun deleteSelectedKeyframe() { store.deleteSelectedKeyframe(); syncState() }
    fun toggleBeatLockOnSelectedKey() { store.toggleBeatLockOnSelectedKey(); syncState() }
    fun updateSelectedPropertyConstant(v: Double) { store.updateSelectedPropertyConstant(v); syncState() }

    fun zoomTimelineAt(focalPx: Float, zoom: Float) { store.zoomTimelineAt(focalPx, zoom); syncState() }
    fun panTimelineBy(dxPx: Float, w: Float) { store.panTimelineBy(dxPx, w); syncState() }
    fun fitTimeline(w: Float) { store.fitTimeline(w); syncState() }
    fun scrubTimelinePlayhead(rawMs: Double, snapPx: Float) { stopPlaybackLoop(); store.scrubTimelinePlayhead(rawMs, snapPx); syncState() }
    fun dragTimelineClip(idx: Int, startMs: Double, snapPx: Float) { store.dragTimelineClip(idx, startMs, snapPx); syncState() }
    fun trimTimelineClipStart(idx: Int, startMs: Double, snapPx: Float) { store.trimTimelineClipStart(idx, startMs, snapPx); syncState() }
    fun trimTimelineClipEnd(idx: Int, endMs: Double, snapPx: Float) { store.trimTimelineClipEnd(idx, endMs, snapPx); syncState() }

    fun setLayerFit(fit: Fit) { store.setLayerFit(fit); syncState() }
    fun setLayerSlot(slotId: String) { store.setLayerSlot(slotId); syncState() }
    fun addNewLayer() { store.addNewLayer(); syncState() }
    fun duplicateSelectedLayer() { store.duplicateSelectedLayer(); syncState() }
    fun deleteSelectedLayer() { store.deleteSelectedLayer(); syncState() }
    fun addEffectToSelectedLayer(use: String) { store.addEffectToSelectedLayer(use); syncState() }
    fun removeEffectFromSelectedLayer(idx: Int) { store.removeEffectFromSelectedLayer(idx); syncState() }
    fun toggleEffectFlag(idx: Int, flagName: String) { store.toggleEffectFlag(idx, flagName); syncState() }
    fun addImageSlot(slotId: String) { store.addImageSlot(slotId); syncState() }
    fun updateAudioSourceStart(ms: Int) { store.updateAudioSourceStart(ms); syncState() }
    fun addBeatAtPlayhead() { store.addBeatAtPlayhead(); syncState() }
    fun removeBeatAt(idx: Int) { store.removeBeatAt(idx); syncState() }
    fun generateBpmBeats(bpm: Int) { store.generateBpmBeats(bpm); syncState() }
    fun exportCurrentJson(): String = store.exportCurrentJson()
    fun clearBanner() { store.clearBanner(); syncState() }

    private fun syncState() {
        _uiState.value = store.state
    }

    override fun onCleared() {
        stopPlaybackLoop()
        super.onCleared()
    }
}
