// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.freeelite.model.Canvas
import org.freeelite.model.EffectSpec
import org.freeelite.model.ParseResult
import org.freeelite.model.Preset
import org.freeelite.model.PresetParser

private val SIZES = listOf("9:16" to (1080 to 1920), "1:1" to (1080 to 1080), "16:9" to (1920 to 1080), "4:5" to (1080 to 1350))
private const val EXAMPLE = "3-photo-beat-zoom.json"

@Composable
fun HomeScreen(store: Store, effects: Map<String, EffectSpec>, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var projects by remember { mutableStateOf(store.list()) }
    var renaming by remember { mutableStateOf<Project?>(null) }
    var deleting by remember { mutableStateOf<Project?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun create(preset: Preset) {
        val id = store.newId()
        store.save(Project(id, preset, emptyMap()))
        onOpen(id)
    }

    /** Presets come without files: their slots show numbered cards until replaced. */
    fun fromPreset(text: String) {
        when (val result = PresetParser(effects).parse(text)) {
            is ParseResult.Ok -> create(result.preset)
            is ParseResult.Failed -> message = result.errors.take(8).joinToString("\n")
        }
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val buffer = ByteArray(PresetParser.MAX_CHARS + 1)
                        var length = 0
                        while (length < buffer.size) {
                            val n = input.read(buffer, length, buffer.size - length)
                            if (n < 0) break
                            length += n
                        }
                        String(buffer, 0, length)
                    }
                }.getOrNull()
            }
            if (text == null) message = "The file could not be read." else fromPreset(text)
        }
    }

    Column(
        Modifier.fillMaxSize().background(Background).safeDrawingPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Free Elite", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("New project", color = Muted, fontSize = 13.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SIZES.forEach { (label, size) ->
                Chip(label, active = label == "9:16") {
                    val name = "Project ${projects.size + 1}"
                    val canvas = Canvas(size.first, size.second, 30, 1000, "#000000")
                    create(Preset(name, null, null, canvas, emptyList(), null, emptyList()))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Import preset") { importer.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }
            Chip("Try example") { fromPreset(context.assets.open(EXAMPLE).bufferedReader().use { it.readText() }) }
        }
        Text("Projects", color = Muted, fontSize = 13.sp)
        if (projects.isEmpty()) Text("Nothing yet. Pick a size above to start.", fontSize = 14.sp)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(projects, key = { it.id }) { project ->
                ProjectCard(
                    project,
                    onOpen = { onOpen(project.id) },
                    onRename = { renaming = project },
                    onCopy = {
                        store.save(project.copy(id = store.newId()))
                        projects = store.list()
                    },
                    onDelete = { deleting = project },
                )
            }
        }
    }

    renaming?.let { project ->
        var name by remember(project.id) { mutableStateOf(project.preset.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename") },
            text = { OutlinedTextField(name, { name = it.take(60) }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank()) store.save(project.copy(preset = project.preset.copy(name = name.trim())))
                    projects = store.list()
                    renaming = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }
    deleting?.let { project ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${project.preset.name}?") },
            text = { Text("Your photos and videos stay on the phone.") },
            confirmButton = {
                TextButton(onClick = {
                    store.delete(project.id)
                    projects = store.list()
                    deleting = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
    message?.let {
        AlertDialog(
            onDismissRequest = { message = null },
            confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } },
            text = { Text(it) },
        )
    }
}

@Composable
private fun ProjectCard(
    project: Project,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val cover = project.preset.layers.firstOrNull()?.let { project.media[it.slot] }
    val picture by produceState<android.graphics.Bitmap?>(null, cover) {
        value = cover?.let { withContext(Dispatchers.IO) { thumbnail(context, it) } }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface).padding(10.dp)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onOpen), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)).background(Background)) {
                picture?.let {
                    Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(project.preset.name, fontWeight = FontWeight.Bold)
                Text(
                    "%.1f s  ·  %d layers".format(project.preset.canvas.durationMs / 1000f, project.preset.layers.size),
                    color = Muted, fontSize = 12.sp,
                )
            }
        }
        Row {
            TextButton(onClick = onOpen) { Text("Open") }
            TextButton(onClick = onRename) { Text("Rename") }
            TextButton(onClick = onCopy) { Text("Copy") }
            TextButton(onClick = onDelete) { Text("Delete") }
        }
    }
}
