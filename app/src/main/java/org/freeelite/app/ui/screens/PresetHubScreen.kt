// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.freeelite.app.editor.model.PresetCatalog
import org.freeelite.app.editor.model.PresetDocument
import org.freeelite.app.editor.state.TimelineEngine
import org.freeelite.app.ui.theme.FreeEliteColors
import org.freeelite.model.EffectSpec
import org.freeelite.model.ParamSpec
import org.freeelite.model.PresetError
import org.freeelite.model.SlotType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PresetHubScreen(
    library: List<PresetDocument>,
    effectsSpec: Map<String, EffectSpec>,
    onOpenPlayer: (PresetDocument) -> Unit,
    onOpenEditor: (PresetDocument) -> Unit,
    onCreateProject: (name: String, width: Int, height: Int, fps: Int, durationMs: Int) -> Unit,
    onImportJson: (String) -> List<PresetError>,
) {
    var showNewDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showShadersSheet by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = FreeEliteColors.BgCanvas,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Free Elite",
                            style = MaterialTheme.typography.titleLarge,
                            color = FreeEliteColors.TextPrimary,
                        )
                        Text(
                            text = "Open Preset Editor · free-elite/preset@1",
                            style = MaterialTheme.typography.bodySmall,
                            color = FreeEliteColors.TextMuted,
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = { showShadersSheet = true },
                        modifier = Modifier.height(48.dp),
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Shaders (${effectsSpec.size})")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = FreeEliteColors.SurfaceDark),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = { showNewDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = FreeEliteColors.AccentCyan),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = Color(0xFF06131D))
                        Spacer(Modifier.width(6.dp))
                        Text("New Project", color = Color(0xFF06131D), fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = { showImportDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        border = BorderStroke(1.dp, FreeEliteColors.BorderStrong),
                    ) {
                        Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import JSON")
                    }
                }
            }

            item {
                Text(
                    text = "PRESETS & TEMPLATES",
                    style = MaterialTheme.typography.labelMedium,
                    color = FreeEliteColors.TextMuted,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            items(library, key = { it.id }) { doc ->
                PresetCard(
                    document = doc,
                    onQuickPlay = { onOpenPlayer(doc) },
                    onOpenStudio = { onOpenEditor(doc) },
                )
            }
        }
    }

    if (showNewDialog) {
        NewProjectDialog(
            onDismiss = { showNewDialog = false },
            onCreate = { name, w, h, fps, dur ->
                showNewDialog = false
                onCreateProject(name, w, h, fps, dur)
            },
        )
    }

    if (showImportDialog) {
        ImportPresetDialog(
            onDismiss = { showImportDialog = false },
            onImport = { raw ->
                val errors = onImportJson(raw)
                if (errors.isEmpty()) showImportDialog = false
                errors
            },
        )
    }

    if (showShadersSheet) {
        ModalBottomSheet(
            onDismissRequest = { showShadersSheet = false },
            containerColor = FreeEliteColors.SurfaceDark,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Installed Shader Plugins",
                    style = MaterialTheme.typography.titleMedium,
                    color = FreeEliteColors.TextPrimary,
                )
                effectsSpec.values.sortedBy { it.key }.forEach { spec ->
                    Surface(
                        color = FreeEliteColors.SurfaceElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, FreeEliteColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = spec.key,
                                style = MaterialTheme.typography.titleSmall,
                                color = FreeEliteColors.AccentCyan,
                                fontFamily = FontFamily.Monospace,
                            )
                            Spacer(Modifier.height(4.dp))
                            spec.params.forEach { (paramName, paramSpec) ->
                                val detail = when (paramSpec) {
                                    is ParamSpec.Number -> "float [${paramSpec.min}..${paramSpec.max}], default ${paramSpec.default}"
                                    is ParamSpec.Flag -> "bool, default ${paramSpec.default}"
                                }
                                Text(
                                    text = "• $paramName: $detail",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FreeEliteColors.TextSecondary,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun PresetCard(
    document: PresetDocument,
    onQuickPlay: () -> Unit,
    onOpenStudio: () -> Unit,
) {
    val preset = document.preset
    val imageSlots = preset.slots.count { it.type == SlotType.IMAGE }
    val beatCount = preset.audio?.beatsMs?.size ?: 0

    Card(
        colors = CardDefaults.cardColors(containerColor = FreeEliteColors.SurfaceElevated),
        border = BorderStroke(1.dp, FreeEliteColors.BorderSubtle),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = preset.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = FreeEliteColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "by ${preset.author ?: "Community"} · ${preset.license ?: "Open"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = FreeEliteColors.TextMuted,
                    )
                }
                Surface(
                    color = FreeEliteColors.SurfaceCard,
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        text = "${preset.canvas.width}×${preset.canvas.height} · ${preset.canvas.fps}fps",
                        style = MaterialTheme.typography.labelSmall,
                        color = FreeEliteColors.AccentCyan,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatChip("${TimelineEngine.formatTimeShort(preset.canvas.durationMs)}")
                StatChip("${preset.layers.size} layers")
                StatChip("$imageSlots photo slots")
                if (beatCount > 0) StatChip("$beatCount beats", highlight = FreeEliteColors.BeatGold)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onQuickPlay,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    border = BorderStroke(1.dp, FreeEliteColors.BorderStrong),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("One-Tap Play")
                }
                Button(
                    onClick = onOpenStudio,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = FreeEliteColors.SurfaceCard),
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = FreeEliteColors.AccentCyan)
                    Spacer(Modifier.width(6.dp))
                    Text("Curve Studio", color = FreeEliteColors.TextPrimary)
                }
            }
        }
    }
}

@Composable
private fun StatChip(label: String, highlight: Color = FreeEliteColors.TextSecondary) {
    Surface(
        color = FreeEliteColors.BgCanvas.copy(alpha = 0.7f),
        shape = RoundedCornerShape(6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = highlight,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun NewProjectDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, width: Int, height: Int, fps: Int, durationMs: Int) -> Unit,
) {
    var name by remember { mutableStateOf("My Edit") }
    val aspects = listOf(
        Triple("9:16", 1080, 1920),
        Triple("16:9", 1920, 1080),
        Triple("1:1", 1080, 1080),
        Triple("4:5", 1080, 1350),
    )
    var aspectIndex by remember { mutableIntStateOf(0) }
    var fps by remember { mutableIntStateOf(60) }
    var durationSec by remember { mutableIntStateOf(6) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FreeEliteColors.SurfaceDark,
        title = { Text("New Preset Project", color = FreeEliteColors.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Project Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Aspect Ratio", style = MaterialTheme.typography.bodySmall, color = FreeEliteColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    aspects.forEachIndexed { idx, (label, _, _) ->
                        FilterChip(
                            selected = idx == aspectIndex,
                            onClick = { aspectIndex = idx },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = FreeEliteColors.AccentCyan.copy(alpha = 0.2f),
                                selectedLabelColor = FreeEliteColors.AccentCyan,
                            ),
                        )
                    }
                }
                Text("FPS & Duration", style = MaterialTheme.typography.bodySmall, color = FreeEliteColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(24, 30, 60).forEach { candidate ->
                        FilterChip(
                            selected = fps == candidate,
                            onClick = { fps = candidate },
                            label = { Text("${candidate}fps") },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(4, 6, 10, 15).forEach { sec ->
                        FilterChip(
                            selected = durationSec == sec,
                            onClick = { durationSec = sec },
                            label = { Text("${sec}s") },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val (_, w, h) = aspects[aspectIndex]
                    onCreate(name.ifBlank { "Untitled" }, w, h, fps, durationSec * 1000)
                },
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun ImportPresetDialog(
    onDismiss: () -> Unit,
    onImport: (String) -> List<PresetError>,
) {
    var jsonText by remember { mutableStateOf(PresetCatalog.builtInPresetTemplates.first().second) }
    var errors by remember { mutableStateOf<List<PresetError>>(emptyList()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FreeEliteColors.SurfaceDark,
        title = { Text("Import Preset JSON", color = FreeEliteColors.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Paste any free-elite/preset@1 JSON. Errors are pinpointed by JSON pointer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = FreeEliteColors.TextSecondary,
                )
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = {
                        jsonText = it
                        errors = emptyList()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    textStyle = MaterialTheme.typography.labelSmall.copy(color = FreeEliteColors.TextPrimary),
                )
                if (errors.isNotEmpty()) {
                    Surface(
                        color = FreeEliteColors.AccentCoral.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            errors.take(4).forEach { err ->
                                Text(
                                    text = "${err.path.ifEmpty { "/" }}: ${err.message}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = FreeEliteColors.AccentCoral,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { errors = onImport(jsonText) },
            ) {
                Text("Validate & Open")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
