// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app

import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.freeelite.model.EffectSpec
import org.freeelite.model.Prop
import org.freeelite.model.Ref
import org.freeelite.model.delete
import org.freeelite.model.duplicate
import org.freeelite.model.layer
import org.freeelite.model.removeMusic
import org.freeelite.model.reorder
import org.freeelite.model.split

private enum class Panel { TIMELINE, TRANSFORM, EFFECTS, CURVE }

@Composable
fun EditorScreen(project: Project, store: Store, effects: Map<String, EffectSpec>, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember(project.id) { EditorState(project) }
    val view = remember { PreviewView(context, effects) { state.message = it } }
    var panel by remember { mutableStateOf(Panel.TIMELINE) }
    var focus by remember { mutableStateOf<Ref>(Ref.Transform(Prop.SCALE)) }
    var resumed by remember { mutableStateOf(0) }

    fun close() {
        store.save(state.project())
        onClose()
    }
    BackHandler { if (panel != Panel.TIMELINE) panel = Panel.TIMELINE else close() }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                state.playing = false
                store.save(state.project())
                view.releaseVideos()
                view.onPause()
            }
            if (event == Lifecycle.Event.ON_RESUME) {
                view.onResume()
                resumed++
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            view.releaseVideos()
        }
    }

    // autosave shortly after the last change
    LaunchedEffect(state.preset) {
        delay(800)
        store.save(state.project())
    }
    LaunchedEffect(state) {
        snapshotFlow { state.nearKey() to state.media }.collectLatest { state.loadPictures(context) }
    }
    LaunchedEffect(state, resumed) {
        snapshotFlow { state.scene() }.collect { view.show(it) }
    }
    LaunchedEffect(state.playing) {
        if (!state.playing) return@LaunchedEffect
        if (state.timeMs >= state.preset.canvas.durationMs - 1) state.timeMs = 0f
        var last = withFrameNanos { it }
        while (state.playing) {
            withFrameNanos { now ->
                val next = state.timeMs + (now - last) / 1_000_000f
                last = now
                if (next >= state.preset.canvas.durationMs) {
                    state.timeMs = state.preset.canvas.durationMs.toFloat()
                    state.playing = false
                } else {
                    state.timeMs = next
                }
            }
        }
    }

    // the music track follows the play button
    val music = state.preset.audio?.let { state.media[it.slot]?.uri }
    DisposableEffect(state.playing, music) {
        val player = if (state.playing && music != null) MediaPlayer() else null
        if (player != null && music != null) {
            runCatching {
                player.setDataSource(context, Uri.parse(music))
                player.setOnPreparedListener {
                    it.seekTo((state.preset.audio?.sourceStartMs ?: 0) + state.time)
                    it.start()
                }
                player.prepareAsync()
            }
        }
        onDispose { player?.release() }
    }

    var exporting by remember { mutableStateOf(false) }
    val musicPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch { state.addMusic(context, uri) }
    }

    var overlay by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
        if (uris.isNotEmpty()) scope.launch { state.addFiles(context, uris, overlay) }
    }
    val replacer = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { state.replace(context, uri) }
    }
    val anyMedia = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)

    val selected = state.preset.layer(state.selected)
    if (selected == null && panel != Panel.TIMELINE) panel = Panel.TIMELINE

    Column(Modifier.fillMaxSize().background(Background).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { close() }) { Text("‹ Back") }
            Text(state.preset.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton(onClick = { state.undo() }, enabled = state.canUndo) { Text("Undo") }
            TextButton(onClick = { state.redo() }, enabled = state.canRedo) { Text("Redo") }
            Chip("Export", active = true, enabled = state.preset.layers.isNotEmpty()) {
                state.playing = false
                view.releaseVideos()
                exporting = true
            }
        }

        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            val aspect = state.preset.canvas.width.toFloat() / state.preset.canvas.height
            val width = minOf(maxWidth, maxHeight * aspect)
            AndroidView(factory = { view }, modifier = Modifier.size(width, width / aspect))
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "%.1f / %.1f s".format(state.timeMs / 1000, state.preset.canvas.durationMs / 1000f),
                Modifier.weight(1f), color = Muted, fontSize = 13.sp,
            )
            Chip(if (state.playing) "❚❚ Pause" else "▶ Play", active = true) { state.playing = !state.playing }
            Text(
                if (music != null) "♪ Music" else "", Modifier.weight(1f).padding(start = 12.dp),
                color = Muted, fontSize = 12.sp,
            )
        }

        val area = Modifier.fillMaxWidth().height(230.dp).padding(horizontal = 8.dp, vertical = 6.dp)
        when (panel) {
            Panel.TIMELINE -> Timeline(state, area)
            Panel.TRANSFORM -> TransformPanel(state, area) { focus = it }
            Panel.EFFECTS -> EffectsPanel(state, effects, area) { focus = it }
            Panel.CURVE -> CurvePanel(state, focus, area)
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (panel != Panel.TIMELINE) Chip("Timeline") { panel = Panel.TIMELINE }
            Chip("+ Clip") { overlay = false; picker.launch(anyMedia) }
            Chip("+ Layer") { overlay = true; picker.launch(anyMedia) }
            Chip("+ Music") { musicPicker.launch(arrayOf("audio/*")) }
            if (music != null) Chip("Remove music") { state.edit { it.removeMusic() } }
            if (selected != null) {
                val id = selected.id
                Chip("Transform", active = panel == Panel.TRANSFORM) { panel = Panel.TRANSFORM }
                Chip("Effects", active = panel == Panel.EFFECTS) { panel = Panel.EFFECTS }
                Chip("Curve", active = panel == Panel.CURVE) { panel = Panel.CURVE }
                Chip("Split") { state.edit { it.split(id, state.time) } }
                Chip("Duplicate") { state.edit { it.duplicate(id) } }
                Chip("Bring up") { state.edit { it.reorder(id, 1) } }
                Chip("Send down") { state.edit { it.reorder(id, -1) } }
                Chip("Replace") { replacer.launch(anyMedia) }
                Chip("Delete") {
                    state.edit { it.delete(id) }
                    state.selected = null
                }
            }
        }
    }

    if (exporting) {
        ExportDialog(state.project()) {
            exporting = false
            resumed++
        }
    }

    state.message?.let { message ->
        AlertDialog(
            onDismissRequest = { state.message = null },
            confirmButton = { TextButton(onClick = { state.message = null }) { Text("OK") } },
            text = { Text(message) },
        )
    }
}
