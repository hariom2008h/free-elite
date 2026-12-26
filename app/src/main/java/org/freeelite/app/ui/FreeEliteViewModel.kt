// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.freeelite.app.editor.model.EditorToolSheet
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
import org.freeelite.model.SlotType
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
    private var mediaPlayer: MediaPlayer? = null
    private var preparedAudioReady = false
    private var currentAudioUri: Uri? = null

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

    fun openInEditor(document: PresetDocument) {
        stopPlaybackLoop()
        releaseAudioPlayer()
        _slotBitmaps.value = emptyMap()
        store.openDocument(document, studioMode = StudioMode.EDITOR)
        _currentScreen.value = AppScreen.STUDIO_EDITOR
        syncState()
    }

    fun createProjectFromPickedPhotos(
        uris: List<Uri>,
        name: String = "My Video",
        width: Int = 1080,
        height: Int = 1920,
        fps: Int = 60,
    ) {
        if (uris.isEmpty()) return
        stopPlaybackLoop()
        releaseAudioPlayer()
        _slotBitmaps.value = emptyMap()
        val slotIds = store.createProjectFromPhotos(
            projectId = "proj_${System.currentTimeMillis()}",
            name = name,
            photoCount = uris.size,
            width = width,
            height = height,
            fps = fps,
        )
        _currentScreen.value = AppScreen.STUDIO_EDITOR
        syncState()
        decodeAndBindSlotUris(slotIds.zip(uris))
    }

    fun appendPhotosToTimeline(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val newSlotIds = store.appendPhotoLayers(uris.size)
        syncState()
        if (newSlotIds.isNotEmpty()) {
            decodeAndBindSlotUris(newSlotIds.zip(uris))
        }
    }

    fun fillTemplateWithPickedPhotos(document: PresetDocument, uris: List<Uri>) {
        openInEditor(document)
        if (uris.isEmpty()) return
        val imageSlots = document.preset.slots.filter { it.type == SlotType.IMAGE }.map { it.id }
        val pairs = imageSlots.zip(uris)
        if (pairs.isNotEmpty()) {
            decodeAndBindSlotUris(pairs)
        }
    }

    fun assignMultiplePhotosToCurrentSlots(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val imageSlots = store.state.preset.slots.filter { it.type == SlotType.IMAGE }.map { it.id }
        val pairs = imageSlots.zip(uris)
        if (pairs.isNotEmpty()) {
            decodeAndBindSlotUris(pairs)
        }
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
        stopPlaybackLoop()
        releaseAudioPlayer()
        _slotBitmaps.value = emptyMap()
        val raw = PresetCatalog.createBlankPresetJson(name, width, height, fps, durationMs, background)
        val errors = store.importPresetJson("project_${System.currentTimeMillis()}", raw)
        if (errors.isEmpty()) {
            _currentScreen.value = AppScreen.STUDIO_EDITOR
        }
        syncState()
        return errors
    }

    fun importJsonPreset(rawJson: String): List<PresetError> {
        stopPlaybackLoop()
        releaseAudioPlayer()
        _slotBitmaps.value = emptyMap()
        val errors = store.importPresetJson("import_${System.currentTimeMillis()}", rawJson)
        if (errors.isEmpty()) {
            _currentScreen.value = AppScreen.STUDIO_EDITOR
        }
        syncState()
        return errors
    }

    fun assignImageToSlot(slotId: String, uri: Uri?) {
        if (uri == null) return
        decodeAndBindSlotUris(listOf(slotId to uri))
    }

    private fun decodeAndBindSlotUris(assignments: List<Pair<String, Uri>>) {
        if (assignments.isEmpty()) return
        viewModelScope.launch {
            val decodedPairs = withContext(Dispatchers.IO) {
                assignments.map { (slotId, uri) ->
                    async {
                        val bmp = decodeBitmapFromUri(uri)
                        val label = queryDisplayName(uri) ?: "Photo"
                        Triple(slotId, bmp?.asImageBitmap(), uri.toString() to label)
                    }
                }.awaitAll()
            }
            val newBitmaps = _slotBitmaps.value.toMutableMap()
            for ((slotId, imgBmp, uriMeta) in decodedPairs) {
                if (imgBmp != null) {
                    newBitmaps[slotId] = imgBmp
                    store.setMediaSlotOverride(slotId, uriMeta.first, uriMeta.second)
                }
            }
            _slotBitmaps.value = newBitmaps
            syncState()
        }
    }

    private fun decodeBitmapFromUri(uri: Uri): Bitmap? = runCatching {
        val resolver = getApplication<Application>().contentResolver
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
        var sampleSize = 1
        val maxTarget = 1280
        while (boundsOpts.outWidth / sampleSize > maxTarget * 2 ||
            boundsOpts.outHeight / sampleSize > maxTarget * 2
        ) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
            ?: return null
        scaleDownIfOversized(decoded, maxTarget)
    }.getOrNull()

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        getApplication<Application>().contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIdx >= 0 && cursor.moveToFirst()) cursor.getString(nameIdx) else null
        } ?: uri.lastPathSegment
    }.getOrNull()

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

    fun assignAudioFile(uri: Uri?) {
        if (uri == null) return
        val label = queryDisplayName(uri) ?: "Audio Track"
        currentAudioUri = uri
        preparedAudioReady = false
        mediaPlayer?.release()
        val player = MediaPlayer()
        mediaPlayer = player
        runCatching {
            player.setDataSource(getApplication(), uri)
            player.setOnPreparedListener {
                preparedAudioReady = true
                if (store.state.isPlaying) {
                    seekAudioToPlayhead()
                    it.start()
                }
            }
            player.prepareAsync()
        }.onFailure {
            preparedAudioReady = false
        }
        store.setAudioDisplayLabel(label)
        syncState()
    }

    private fun seekAudioToPlayhead() {
        val player = mediaPlayer ?: return
        if (!preparedAudioReady) return
        val sourceStart = store.state.preset.audio?.sourceStartMs ?: 0
        val targetMs = (sourceStart + store.state.playheadMs).coerceAtLeast(0)
        runCatching {
            val dur = player.duration
            if (dur > 0) player.seekTo(targetMs.coerceAtMost(dur - 50).coerceAtLeast(0))
        }
    }

    private fun releaseAudioPlayer() {
        preparedAudioReady = false
        currentAudioUri = null
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
    }

    fun togglePlayback() {
        store.togglePlayback()
        syncState()
        if (store.state.isPlaying) {
            seekAudioToPlayhead()
            if (preparedAudioReady) runCatching { mediaPlayer?.start() }
            startPlaybackLoop()
        } else {
            if (preparedAudioReady) runCatching { if (mediaPlayer?.isPlaying == true) mediaPlayer?.pause() }
            stopPlaybackLoop()
        }
    }

    private fun startPlaybackLoop() {
        playbackJob?.cancel()
        playbackJob = viewModelScope.launch {
            var lastNs = System.nanoTime()
            var prevPlayhead = store.state.playheadMs
            while (isActive && store.state.isPlaying) {
                val intervalMs = (1000L / store.state.preset.canvas.fps.coerceIn(1, 60)).coerceAtLeast(16L)
                delay(intervalMs)
                val nowNs = System.nanoTime()
                val elapsedMs = ((nowNs - lastNs) / 1_000_000L).toInt().coerceIn(1, 100)
                lastNs = nowNs
                store.stepPlayheadBy(elapsedMs)
                val nextPlayhead = store.state.playheadMs
                if (nextPlayhead < prevPlayhead) {
                    // Looped back to start
                    seekAudioToPlayhead()
                }
                prevPlayhead = nextPlayhead
                syncState()
                if (!store.state.isPlaying) {
                    if (preparedAudioReady) runCatching { if (mediaPlayer?.isPlaying == true) mediaPlayer?.pause() }
                    break
                }
            }
        }
    }

    private fun stopPlaybackLoop() {
        playbackJob?.cancel()
        playbackJob = null
    }

    fun setToolSheet(sheet: EditorToolSheet) { store.setToolSheet(sheet); syncState() }
    fun setStudioMode(mode: StudioMode) { store.setStudioMode(mode); syncState() }
    fun setWorkspaceTab(tab: WorkspaceTab) { store.setWorkspaceTab(tab); syncState() }
    fun toggleLooping() { store.toggleLooping(); syncState() }
    fun setPlayheadMs(ms: Int) { store.setPlayheadMs(ms); seekAudioToPlayhead(); syncState() }
    fun jumpToAdjacentBeat(forward: Boolean) { stopPlaybackLoop(); store.jumpToAdjacentBeat(forward); seekAudioToPlayhead(); syncState() }
    fun jumpToAdjacentKeyframe(forward: Boolean) { stopPlaybackLoop(); store.jumpToAdjacentKeyframe(forward); seekAudioToPlayhead(); syncState() }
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
    fun scrubTimelinePlayhead(rawMs: Double, snapPx: Float) {
        stopPlaybackLoop()
        if (preparedAudioReady) runCatching { if (mediaPlayer?.isPlaying == true) mediaPlayer?.pause() }
        store.scrubTimelinePlayhead(rawMs, snapPx)
        seekAudioToPlayhead()
        syncState()
    }
    fun dragTimelineClip(idx: Int, startMs: Double, snapPx: Float) { store.dragTimelineClip(idx, startMs, snapPx); syncState() }
    fun trimTimelineClipStart(idx: Int, startMs: Double, snapPx: Float) { store.trimTimelineClipStart(idx, startMs, snapPx); syncState() }
    fun trimTimelineClipEnd(idx: Int, endMs: Double, snapPx: Float) { store.trimTimelineClipEnd(idx, endMs, snapPx); syncState() }

    fun setLayerFit(fit: Fit) { store.setLayerFit(fit); syncState() }
    fun setLayerSlot(slotId: String) { store.setLayerSlot(slotId); syncState() }
    fun addNewLayer() { store.addNewLayer(); syncState() }
    fun splitSelectedLayerAtPlayhead() { store.splitSelectedLayerAtPlayhead(); syncState() }
    fun applyMotionPreset(presetId: String) { store.applyMotionPreset(presetId); syncState() }
    fun setSelectedLayerDuration(durationMs: Int) { store.setSelectedLayerDuration(durationMs); syncState() }
    fun moveSelectedLayerOnCanvas(dxCanvasPx: Double, dyCanvasPx: Double) { store.moveSelectedLayerOnCanvas(dxCanvasPx, dyCanvasPx); syncState() }
    fun scaleSelectedLayerOnCanvas(scaleMultiplier: Double) { store.scaleSelectedLayerOnCanvas(scaleMultiplier); syncState() }
    fun renameProject(name: String) { store.renameProject(name); syncState() }
    fun duplicateSelectedLayer() { store.duplicateSelectedLayer(); syncState() }
    fun deleteSelectedLayer() { store.deleteSelectedLayer(); syncState() }
    fun addEffectToSelectedLayer(use: String) { store.addEffectToSelectedLayer(use); syncState() }
    fun removeEffectFromSelectedLayer(idx: Int) { store.removeEffectFromSelectedLayer(idx); syncState() }
    fun toggleEffectFlag(idx: Int, flagName: String) { store.toggleEffectFlag(idx, flagName); syncState() }
    fun addImageSlot(slotId: String) { store.addImageSlot(slotId); syncState() }
    fun updateAudioSourceStart(ms: Int) { store.updateAudioSourceStart(ms); seekAudioToPlayhead(); syncState() }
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
        releaseAudioPlayer()
        super.onCleared()
    }
}
