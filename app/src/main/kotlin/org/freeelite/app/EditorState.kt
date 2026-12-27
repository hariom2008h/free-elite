// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.freeelite.model.Preset
import org.freeelite.model.addMedia
import org.freeelite.model.fitDuration
import org.freeelite.model.frameAt
import org.freeelite.model.layer
import org.freeelite.model.newSlotId
import org.freeelite.model.setMusic
import org.freeelite.model.update

private const val PHOTO_MS = 3000
private const val HISTORY = 60

/** What the editor screen shows and changes. */
class EditorState(project: Project) {
    val id = project.id
    var preset by mutableStateOf(project.preset)
        private set
    var media by mutableStateOf(project.media)
        private set
    var selected by mutableStateOf<String?>(null)
    var timeMs by mutableFloatStateOf(0f)
    var playing by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)

    private var past by mutableStateOf(emptyList<Preset>())
    private var future by mutableStateOf(emptyList<Preset>())

    val thumbnails = mutableStateMapOf<String, Bitmap>()
    private val photos = mutableStateMapOf<String, Bitmap>()

    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()
    val time get() = timeMs.toInt()

    fun project() = Project(id, preset, media.filterKeys { key -> preset.slots.any { it.id == key } })

    /** Remember the current state before a change. Drags call this once, then use live(). */
    fun checkpoint() {
        past = (past + preset).takeLast(HISTORY)
        future = emptyList()
    }

    fun live(next: Preset) {
        preset = next
        timeMs = timeMs.coerceIn(0f, next.canvas.durationMs.toFloat())
    }

    fun edit(change: (Preset) -> Preset) {
        val next = change(preset)
        if (next == preset) return
        checkpoint()
        live(next)
    }

    fun undo() {
        val last = past.lastOrNull() ?: return
        future = future + preset
        past = past.dropLast(1)
        live(last)
    }

    fun redo() {
        val next = future.lastOrNull() ?: return
        past = past + preset
        future = future.dropLast(1)
        live(next)
    }

    /**
     * Adds picked files. As a sequence they go one after another at the end,
     * as overlays they all start at the playhead on top of what is there.
     */
    suspend fun addFiles(context: Context, uris: List<Uri>, overlay: Boolean) {
        val picked = withContext(Dispatchers.IO) {
            uris.map { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val video = context.contentResolver.getType(uri)?.startsWith("video") == true
                Media(uri.toString(), video, if (video) videoDuration(context, uri) else 0)
            }
        }
        checkpoint()
        var next = preset
        var cursor = if (next.layers.isEmpty()) 0 else next.layers.maxOf { it.endMs }
        for (item in picked) {
            if (item.video && item.durationMs <= 0) {
                message = "One video could not be read and was skipped."
                continue
            }
            val slot = next.newSlotId()
            val length = if (item.video) item.durationMs else PHOTO_MS
            val added = next.addMedia(slot, item.video, if (overlay) time else cursor, length)
            if (added === next) {
                message = "Layer limit reached."
                break
            }
            next = added
            media = media + (slot to item)
            cursor = next.layers.last().endMs
            selected = next.layers.last().id
        }
        live(next)
    }

    /** Puts another file into the selected layer and keeps its timing, animation and effects. */
    suspend fun replace(context: Context, uri: Uri) {
        val layer = preset.layer(selected) ?: return
        val item = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val video = context.contentResolver.getType(uri)?.startsWith("video") == true
            Media(uri.toString(), video, if (video) videoDuration(context, uri) else 0)
        }
        if (item.video && item.durationMs <= 0) {
            message = "This video could not be read."
            return
        }
        checkpoint()
        val slot = preset.newSlotId()
        val type = if (item.video) org.freeelite.model.SlotType.VIDEO else org.freeelite.model.SlotType.IMAGE
        media = media + (slot to item)
        val end = if (item.video) minOf(layer.endMs, layer.startMs + item.durationMs) else layer.endMs
        val withSlot = preset.copy(slots = preset.slots + org.freeelite.model.Slot(slot, type))
        val changed = withSlot.update(layer.id) {
            it.copy(slot = slot, video = item.video, sourceStartMs = 0, endMs = end)
        }
        val used = changed.layers.map { it.slot }.toSet() + setOfNotNull(changed.audio?.slot)
        live(changed.copy(slots = changed.slots.filter { it.id in used }).fitDuration())
    }

    /** Sets the music track that plays under the whole timeline. */
    suspend fun addMusic(context: Context, uri: Uri) {
        val length = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            videoDuration(context, uri)
        }
        if (length <= 0) {
            message = "This audio file could not be read."
            return
        }
        checkpoint()
        val slot = preset.newSlotId()
        media = media + (slot to Media(uri.toString(), false, length))
        live(preset.setMusic(slot))
    }

    /** Loads photos for the layers around the playhead and thumbnails for everything. */
    suspend fun loadPictures(context: Context) {
        for ((slot, item) in media) {
            if (slot !in thumbnails && slot != preset.audio?.slot) {
                withContext(Dispatchers.IO) { thumbnail(context, item) }?.let { thumbnails[slot] = it }
            }
        }
        val near = preset.layers
            .filter { !it.video && time >= it.startMs - 2000 && time < it.endMs + 500 }
            .map { it.slot }.toSet()
        (photos.keys - near).toList().forEach { photos.remove(it) }
        for (slot in near) {
            val item = media[slot] ?: continue
            if (slot !in photos) {
                withContext(Dispatchers.IO) { decodePhoto(context.contentResolver, Uri.parse(item.uri)) }
                    ?.let { photos[slot] = it }
            }
        }
    }

    /** The slots that need photos near the playhead. A change means loadPictures has work. */
    fun nearKey(): String =
        preset.layers.filter { time >= it.startMs - 2000 && time < it.endMs + 500 }.joinToString { it.slot }

    fun scene(): Scene {
        val t = minOf(time, preset.canvas.durationMs - 1).toDouble()
        val frames = preset.frameAt(t)
        val pictures = HashMap<String, Bitmap>()
        for (frame in frames) {
            if (frame.video) continue
            val number = preset.slots.indexOfFirst { it.id == frame.slot } + 1
            pictures[frame.slot] = photos[frame.slot] ?: thumbnails[frame.slot] ?: placeholders.getOrPut(number) {
                placeholder(number)
            }
        }
        // visible videos plus the ones starting within a second, at most three decoders
        val videos = preset.layers
            .filter { it.video && t < it.endMs && t >= it.startMs - 1000 }
            .sortedBy { if (t >= it.startMs) 0 else 1 }
            .take(3)
            .mapNotNull { layer ->
                val item = media[layer.slot] ?: return@mapNotNull null
                val position = layer.sourceStartMs + maxOf(0.0, t - layer.startMs)
                VideoRequest("v:${layer.id}", item.uri, position.toInt(), t >= layer.startMs)
            }
        return Scene(preset.canvas, frames, pictures, videos, playing)
    }

    private val placeholders = HashMap<Int, Bitmap>()
}
