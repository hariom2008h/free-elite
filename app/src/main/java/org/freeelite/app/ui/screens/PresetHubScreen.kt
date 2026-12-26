// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
    onCreateFromPhotos: (uris: List<Uri>) -> Unit,
    onUseTemplateWithPhotos: (doc: PresetDocument, uris: List<Uri>) -> Unit,
    onOpenEditor: (PresetDocument) -> Unit,
    onCreateBlankProject: (name: String, width: Int, height: Int, fps: Int, durationMs: Int) -> Unit,
    onImportJson: (String) -> List<PresetError>,
) {
    var showNewBlankDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showShadersSheet by remember { mutableStateOf(false) }
    var pendingTemplateDoc by remember { mutableStateOf<PresetDocument?>(null) }

    val newProjectMultiPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25),
    ) { uris ->
        if (uris.isNotEmpty()) {
            onCreateFromPhotos(uris)
        }
    }

    val templateMultiPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 15),
    ) { uris ->
        val doc = pendingTemplateDoc
        pendingTemplateDoc = null
        if (doc != null && uris.isNotEmpty()) {
            onUseTemplateWithPhotos(doc, uris)
        }
    }

    Scaffold(
        containerColor = FreeEliteColors.BgCanvas,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Free Elite",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = FreeEliteColors.TextPrimary,
                    )
                },
                actions = {
                    TextButton(
                        onClick = { showShadersSheet = true },
                        modifier = Modifier.height(48.dp),
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Effects (${effectsSpec.size})")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = FreeEliteColors.BgCanvas),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // CapCut / VN style Hero "+ New Project" Card (Multi-Photo Picker!)
            item {
                Surface(
                    onClick = {
                        newProjectMultiPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp),
                    color = Color.Transparent,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF0EA5E9), Color(0xFF10B981)),
                                ),
                            )
                            .padding(18.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.22f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "New Project",
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                            Column {
                                Text(
                                    text = "New Project",
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                )
                                Text(
                                    text = "Pick multiple photos & edit on timeline",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.9f),
                                )
                            }
                        }
                    }
                }
            }

            // Secondary quick options row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { showNewBlankDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, FreeEliteColors.BorderStrong),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Blank Project")
                    }
                    OutlinedButton(
                        onClick = { showImportDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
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
                    text = "Templates",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = FreeEliteColors.TextPrimary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            items(library, key = { it.id }) { doc ->
                TemplateCard(
                    document = doc,
                    onUseTemplate = {
                        pendingTemplateDoc = doc
                        templateMultiPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    onPreviewDemo = { onOpenEditor(doc) },
                )
            }
        }
    }

    if (showNewBlankDialog) {
        NewBlankProjectDialog(
            onDismiss = { showNewBlankDialog = false },
            onCreate = { name, w, h, fps, dur ->
                showNewBlankDialog = false
                onCreateBlankProject(name, w, h, fps, dur)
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
                    text = "Installed Effects",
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
                                    is ParamSpec.Number -> "${paramSpec.min} .. ${paramSpec.max}"
                                    is ParamSpec.Flag -> "on / off"
                                }
                                Text(
                                    text = "• $paramName ($detail)",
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
private fun TemplateCard(
    document: PresetDocument,
    onUseTemplate: () -> Unit,
    onPreviewDemo: () -> Unit,
) {
    val preset = document.preset
    val imageSlots = preset.slots.count { it.type == SlotType.IMAGE }
    val aspectLabel = when {
        preset.canvas.width < preset.canvas.height -> "9:16"
        preset.canvas.width > preset.canvas.height -> "16:9"
        else -> "1:1"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = FreeEliteColors.SurfaceElevated),
        border = BorderStroke(1.dp, FreeEliteColors.BorderSubtle),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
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
                        text = "$imageSlots photos · ${TimelineEngine.formatTimeShort(preset.canvas.durationMs)} · $aspectLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = FreeEliteColors.TextSecondary,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onPreviewDemo,
                    modifier = Modifier
                        .weight(0.9f)
                        .height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, FreeEliteColors.BorderStrong),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Preview")
                }
                Button(
                    onClick = onUseTemplate,
                    modifier = Modifier
                        .weight(1.2f)
                        .height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = FreeEliteColors.AccentCyan),
                ) {
                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color(0xFF06131D))
                    Spacer(Modifier.width(6.dp))
                    Text("Use Template", color = Color(0xFF06131D), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun NewBlankProjectDialog(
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
        title = { Text("Blank Project", color = FreeEliteColors.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Project Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Frame Size", style = MaterialTheme.typography.bodySmall, color = FreeEliteColors.TextSecondary)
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
                Text("FPS & Length", style = MaterialTheme.typography.bodySmall, color = FreeEliteColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(30, 60).forEach { candidate ->
                        FilterChip(
                            selected = fps == candidate,
                            onClick = { fps = candidate },
                            label = { Text("${candidate}fps") },
                        )
                    }
                    listOf(4, 6, 10).forEach { sec ->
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
                    onCreate(name.ifBlank { "My Edit" }, w, h, fps, durationSec * 1000)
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
                    text = "Paste a free-elite/preset@1 JSON file.",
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
                Text("Open")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
