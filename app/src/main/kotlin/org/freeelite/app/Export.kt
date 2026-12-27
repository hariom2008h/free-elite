// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.freeelite.engine.ExportSettings
import org.freeelite.engine.Exporter
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** Choice name, short side in pixels, frames per second, bit rate. */
private class Quality(val name: String, val side: Int, val fps: Int, val bitrate: Int)

private val QUALITIES = listOf(
    Quality("1080p  30 fps", 1080, 30, 10_000_000),
    Quality("1080p  60 fps", 1080, 60, 16_000_000),
    Quality("720p  30 fps (faster)", 720, 30, 6_000_000),
)

private fun settings(project: Project, quality: Quality): ExportSettings {
    val canvas = project.preset.canvas
    val scale = minOf(1f, quality.side.toFloat() / minOf(canvas.width, canvas.height))
    fun even(v: Int) = (v * scale).toInt() / 2 * 2
    return ExportSettings(even(canvas.width), even(canvas.height), quality.fps, quality.bitrate)
}

private fun render(
    context: Context,
    project: Project,
    quality: Quality,
    onProgress: (Float) -> Unit,
    cancelled: () -> Boolean,
): File {
    val target = settings(project, quality)
    val exporter = Exporter(context, project.preset, project.media.mapValues { it.value.uri }) { slot ->
        val item = project.media[slot]
        if (item == null) {
            placeholder(project.preset.slots.indexOfFirst { it.id == slot } + 1)
        } else {
            requireNotNull(
                decodePhoto(context.contentResolver, Uri.parse(item.uri), maxOf(target.width, target.height)),
            ) { "A photo could not be opened. Replace it and export again." }
        }
    }
    val file = File(context.cacheDir, "export.mp4")
    exporter.export(target, file, onProgress, cancelled)
    return file
}

/** Android 10 and newer: put the video where the gallery finds it, without any permission. */
@android.annotation.TargetApi(29)
private fun saveToGallery(context: Context, file: File, name: String): Uri {
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
        put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/FreeElite")
    }
    val resolver = context.contentResolver
    val uri = requireNotNull(resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values))
    copy(context, file, uri)
    return uri
}

private fun copy(context: Context, file: File, to: Uri) {
    requireNotNull(context.contentResolver.openOutputStream(to)).use { out ->
        file.inputStream().use { it.copyTo(out) }
    }
}

@Composable
fun ExportDialog(project: Project, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var result by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf<Uri?>(null) }
    val cancel = remember { AtomicBoolean(false) }
    val name = remember { "FreeElite_${System.currentTimeMillis()}.mp4" }

    // older Android asks the user where to save
    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { uri ->
        if (uri != null) scope.launch {
            result = withContext(Dispatchers.IO) {
                runCatching { copy(context, File(context.cacheDir, "export.mp4"), uri) }
                    .fold({ "Saved." }, { "Could not save: ${it.message}" })
            }
        }
    }

    val view = LocalView.current
    DisposableEffect(running) {
        view.keepScreenOn = running
        onDispose {
            view.keepScreenOn = false
        }
    }
    DisposableEffect(Unit) { onDispose { cancel.set(true) } }

    fun start(quality: Quality) {
        running = true
        cancel.set(false)
        scope.launch {
            val outcome = withContext(Dispatchers.Default) {
                runCatching {
                    val file = render(context, project, quality, { progress = it }, { cancel.get() })
                    if (Build.VERSION.SDK_INT >= 29) saveToGallery(context, file, name) else null
                }
            }
            running = false
            outcome.fold(
                { uri ->
                    saved = uri
                    if (uri != null) {
                        result = "Saved in Movies/FreeElite."
                    } else {
                        result = "Video is ready."
                        saveAs.launch(name)
                    }
                },
                { result = if (cancel.get()) "Export cancelled." else "Export failed: ${it.message ?: it}" },
            )
        }
    }

    AlertDialog(
        onDismissRequest = { if (!running) onClose() },
        title = { Text(if (running) "Exporting ${(progress * 100).toInt()}%" else "Export") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    running -> {
                        LinearProgressIndicator(progress = { progress })
                        Text("Keep the app open until this finishes.")
                    }
                    result != null -> Text(result.orEmpty())
                    else -> QUALITIES.forEach { quality ->
                        Chip(quality.name) { start(quality) }
                    }
                }
            }
        },
        confirmButton = {
            val video = saved
            if (!running && video != null) {
                TextButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND)
                        .setType("video/mp4")
                        .putExtra(Intent.EXTRA_STREAM, video)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(Intent.createChooser(send, "Share video"))
                }) { Text("Share") }
            }
        },
        dismissButton = {
            TextButton(onClick = { if (running) cancel.set(true) else onClose() }) {
                Text(if (running) "Cancel" else "Close")
            }
        },
    )
}
