// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.ui.components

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import org.freeelite.app.editor.model.PropertyChannel
import org.freeelite.app.editor.model.availableChannels
import org.freeelite.app.editor.model.propertyFor
import org.freeelite.app.editor.state.EditorUiState
import org.freeelite.app.editor.state.TimelineEngine
import org.freeelite.app.ui.theme.FreeEliteColors
import org.freeelite.model.Fit
import org.freeelite.model.ParamSpec
import org.freeelite.model.Property
import org.freeelite.model.SlotType

@Composable
fun InspectorPanel(
    state: EditorUiState,
    onSetFit: (Fit) -> Unit,
    onSetSlot: (String) -> Unit,
    onPickPhotoForSlot: (String) -> Unit,
    onSelectChannelAndEditValue: (PropertyChannel, Double) -> Unit,
    onToggleChannelKeyframe: (PropertyChannel) -> Unit,
    onJumpToCurve: (PropertyChannel) -> Unit,
    onAddEffect: (String) -> Unit,
    onRemoveEffect: (Int) -> Unit,
    onToggleEffectFlag: (Int, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val layer = state.selectedLayer
    val relMs = state.layerRelativePlayheadMs
    val imageSlots = remember(state.preset.slots) {
        state.preset.slots.filter { it.type == SlotType.IMAGE }
    }
    val channels = remember(layer, state.effectsSpec) {
        layer.availableChannels(state.effectsSpec)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(FreeEliteColors.SurfaceDark)
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Layer summary + Fit + Slot Assignment
        Surface(
            color = FreeEliteColors.SurfaceElevated,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, FreeEliteColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Layer ${layer.id} · ${TimelineEngine.formatTimeShort(layer.startMs)} → ${TimelineEngine.formatTimeShort(layer.endMs)}",
                        style = MaterialTheme.typography.titleSmall,
                        color = FreeEliteColors.TextPrimary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Fit.entries.forEach { fit ->
                            FilterChip(
                                selected = layer.fit == fit,
                                onClick = { onSetFit(fit) },
                                label = { Text(fit.name.lowercase()) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = FreeEliteColors.AccentCyan.copy(alpha = 0.2f),
                                    selectedLabelColor = FreeEliteColors.AccentCyan,
                                ),
                            )
                        }
                    }
                }

                Text(
                    text = "Image Slot",
                    style = MaterialTheme.typography.labelMedium,
                    color = FreeEliteColors.TextMuted,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    imageSlots.forEach { slot ->
                        val active = layer.slot == slot.id
                        FilterChip(
                            selected = active,
                            onClick = { onSetSlot(slot.id) },
                            label = { Text(slot.id) },
                        )
                    }
                    OutlinedButton(
                        onClick = { onPickPhotoForSlot(layer.slot) },
                        modifier = Modifier.height(40.dp),
                        border = BorderStroke(1.dp, FreeEliteColors.AccentCyan),
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp), tint = FreeEliteColors.AccentCyan)
                        Spacer(Modifier.width(6.dp))
                        Text("Pick Photo (${layer.slot})", color = FreeEliteColors.AccentCyan)
                    }
                }
            }
        }

        // Transform & Effect Properties
        Surface(
            color = FreeEliteColors.SurfaceElevated,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, FreeEliteColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Transform & Opacity",
                    style = MaterialTheme.typography.titleSmall,
                    color = FreeEliteColors.TextPrimary,
                )
                channels.filter { it !is PropertyChannel.EffectNumber }.forEach { ch ->
                    val prop = layer.propertyFor(ch)
                    val value = prop.at(relMs)
                    val (sliderMin, sliderMax) = sliderRangeFor(ch, value)
                    PropertySliderRow(
                        label = ch.label,
                        valueText = "%.2f%s".format(value, ch.unit),
                        value = value.toFloat(),
                        valueRange = sliderMin..sliderMax,
                        isAnimated = prop is Property.Animated,
                        accent = channelColor(ch),
                        onValueChange = { next -> onSelectChannelAndEditValue(ch, next.toDouble()) },
                        onToggleKey = { onToggleChannelKeyframe(ch) },
                        onOpenCurve = { onJumpToCurve(ch) },
                    )
                }
            }
        }

        // Effects Stack
        Surface(
            color = FreeEliteColors.SurfaceElevated,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, FreeEliteColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Shader Effects (${layer.effects.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = FreeEliteColors.TextPrimary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.effectsSpec.keys.sorted().forEach { useKey ->
                            OutlinedButton(
                                onClick = { onAddEffect(useKey) },
                                modifier = Modifier.height(38.dp),
                                border = BorderStroke(1.dp, FreeEliteColors.CurveEffect),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, tint = FreeEliteColors.CurveEffect, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(useKey, style = MaterialTheme.typography.labelSmall, color = FreeEliteColors.CurveEffect)
                            }
                        }
                    }
                }

                if (layer.effects.isEmpty()) {
                    Text(
                        text = "No shader effects on this layer yet. Tap + exposure@1 to add one.",
                        style = MaterialTheme.typography.bodySmall,
                        color = FreeEliteColors.TextMuted,
                    )
                }

                layer.effects.forEachIndexed { fxIdx, effect ->
                    val spec = state.effectsSpec[effect.use]
                    Surface(
                        color = FreeEliteColors.SurfaceCard,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = FreeEliteColors.CurveEffect, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = effect.use,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = FreeEliteColors.CurveEffect,
                                    )
                                }
                                IconButton(
                                    onClick = { onRemoveEffect(fxIdx) },
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove Effect", tint = FreeEliteColors.AccentCoral)
                                }
                            }

                            effect.numbers.keys.sorted().forEach { paramName ->
                                val numSpec = spec?.params?.get(paramName) as? ParamSpec.Number
                                val ch = PropertyChannel.EffectNumber(
                                    effectIndex = fxIdx,
                                    effectUse = effect.use,
                                    paramName = paramName,
                                    min = numSpec?.min ?: -10.0,
                                    max = numSpec?.max ?: 10.0,
                                    defaultValue = numSpec?.default ?: 0.0,
                                )
                                val prop = effect.numbers.getValue(paramName)
                                val valNow = prop.at(relMs)
                                PropertySliderRow(
                                    label = paramName,
                                    valueText = "%.2f".format(valNow),
                                    value = valNow.toFloat(),
                                    valueRange = ch.min.toFloat()..ch.max.toFloat(),
                                    isAnimated = prop is Property.Animated,
                                    accent = FreeEliteColors.CurveEffect,
                                    onValueChange = { next -> onSelectChannelAndEditValue(ch, next.toDouble()) },
                                    onToggleKey = { onToggleChannelKeyframe(ch) },
                                    onOpenCurve = { onJumpToCurve(ch) },
                                )
                            }

                            effect.flags.keys.sorted().forEach { flagName ->
                                val checked = effect.flags[flagName] == true
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(flagName, style = MaterialTheme.typography.bodySmall, color = FreeEliteColors.TextSecondary)
                                    Switch(
                                        checked = checked,
                                        onCheckedChange = { onToggleEffectFlag(fxIdx, flagName) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PropertySliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    isAnimated: Boolean,
    accent: Color,
    onValueChange: (Float) -> Unit,
    onToggleKey: () -> Unit,
    onOpenCurve: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = FreeEliteColors.TextSecondary,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                )
                Spacer(Modifier.width(6.dp))
                Surface(
                    onClick = onToggleKey,
                    shape = RoundedCornerShape(8.dp),
                    color = if (isAnimated) accent.copy(alpha = 0.22f) else FreeEliteColors.BgCanvas,
                    border = BorderStroke(1.dp, if (isAnimated) accent else FreeEliteColors.BorderSubtle),
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("◆", color = if (isAnimated) accent else FreeEliteColors.TextMuted, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.width(4.dp))
                Surface(
                    onClick = onOpenCurve,
                    shape = RoundedCornerShape(8.dp),
                    color = FreeEliteColors.BgCanvas,
                    border = BorderStroke(1.dp, FreeEliteColors.BorderSubtle),
                    modifier = Modifier.height(36.dp),
                ) {
                    Box(modifier = Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                        Text("Curve", style = MaterialTheme.typography.labelSmall, color = FreeEliteColors.TextPrimary)
                    }
                }
            }
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = FreeEliteColors.BorderSubtle,
            ),
        )
    }
}

private fun sliderRangeFor(channel: PropertyChannel, currentVal: Double): Pair<Float, Float> = when (channel) {
    PropertyChannel.TransformX, PropertyChannel.TransformY -> {
        val bound = maxOf(1080f, abs(currentVal.toFloat()) + 100f)
        -bound to bound
    }
    PropertyChannel.TransformScale -> 0f to maxOf(3f, currentVal.toFloat() + 0.5f)
    PropertyChannel.TransformRotation -> -360f to 360f
    PropertyChannel.Opacity -> 0f to 1f
    is PropertyChannel.EffectNumber -> channel.min.toFloat() to channel.max.toFloat()
}

@Composable
fun AudioBeatsPanel(
    state: EditorUiState,
    onUpdateSourceStart: (Int) -> Unit,
    onAddBeatAtPlayhead: () -> Unit,
    onRemoveBeatAt: (Int) -> Unit,
    onGenerateBpmBeats: (Int) -> Unit,
    onSeekToMs: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val audio = state.preset.audio

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(FreeEliteColors.SurfaceDark)
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            color = FreeEliteColors.SurfaceElevated,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, FreeEliteColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = FreeEliteColors.AccentGreen, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Audio Slot: ${audio?.slot ?: "none"}",
                            style = MaterialTheme.typography.titleSmall,
                            color = FreeEliteColors.TextPrimary,
                        )
                    }
                    Text(
                        text = "sourceStartMs: ${audio?.sourceStartMs ?: 0}ms",
                        style = MaterialTheme.typography.labelMedium,
                        color = FreeEliteColors.AccentGreen,
                    )
                }

                Slider(
                    value = (audio?.sourceStartMs ?: 0).toFloat(),
                    onValueChange = { onUpdateSourceStart(it.toInt()) },
                    valueRange = 0f..30_000f,
                    colors = SliderDefaults.colors(
                        thumbColor = FreeEliteColors.AccentGreen,
                        activeTrackColor = FreeEliteColors.AccentGreen,
                    ),
                )

                Button(
                    onClick = onAddBeatAtPlayhead,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = FreeEliteColors.BeatGold),
                ) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = Color(0xFF141002))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Mark Beat at Playhead (${state.playheadMs}ms)",
                        color = Color(0xFF141002),
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Text("Quick BPM Grid", style = MaterialTheme.typography.labelMedium, color = FreeEliteColors.TextMuted)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(90, 120, 128, 140).forEach { bpm ->
                        OutlinedButton(
                            onClick = { onGenerateBpmBeats(bpm) },
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp),
                            border = BorderStroke(1.dp, FreeEliteColors.BorderStrong),
                        ) {
                            Text("$bpm", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        Surface(
            color = FreeEliteColors.SurfaceElevated,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, FreeEliteColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Beat Markers (${audio?.beatsMs?.size ?: 0})",
                    style = MaterialTheme.typography.titleSmall,
                    color = FreeEliteColors.TextPrimary,
                )
                if (audio == null || audio.beatsMs.isEmpty()) {
                    Text(
                        text = "No beat markers yet. Tap 'Mark Beat at Playhead' or pick a BPM grid above.",
                        style = MaterialTheme.typography.bodySmall,
                        color = FreeEliteColors.TextMuted,
                    )
                } else {
                    audio.beatsMs.forEachIndexed { idx, beatMs ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(FreeEliteColors.SurfaceCard, RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                onClick = { onSeekToMs(beatMs) },
                                color = Color.Transparent,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "Beat ${idx + 1} · ${beatMs}ms (${TimelineEngine.formatTimeShort(beatMs)})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = FreeEliteColors.BeatGold,
                                    modifier = Modifier.padding(vertical = 8.dp),
                                )
                            }
                            IconButton(
                                onClick = { onRemoveBeatAt(idx) },
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Beat", tint = FreeEliteColors.AccentCoral)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PresetJsonSheetContent(
    jsonText: String,
    validationErrors: List<org.freeelite.model.PresetError>,
    onCopyJson: () -> Unit,
    onShareJson: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    imageVector = if (validationErrors.isEmpty()) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = if (validationErrors.isEmpty()) FreeEliteColors.AccentGreen else FreeEliteColors.AccentCoral,
                )
                Text(
                    text = if (validationErrors.isEmpty()) "Valid free-elite/preset@1" else "${validationErrors.size} validation error(s)",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (validationErrors.isEmpty()) FreeEliteColors.AccentGreen else FreeEliteColors.AccentCoral,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = onCopyJson, modifier = Modifier.height(40.dp)) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copy")
                }
                Button(onClick = onShareJson, modifier = Modifier.height(40.dp)) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Share")
                }
            }
        }

        if (validationErrors.isNotEmpty()) {
            validationErrors.forEach { err ->
                Text(
                    text = "${err.path.ifEmpty { "/" }}: ${err.message}",
                    style = MaterialTheme.typography.labelSmall,
                    color = FreeEliteColors.AccentCoral,
                )
            }
        }

        Surface(
            color = FreeEliteColors.BgCanvas,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, FreeEliteColors.BorderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp),
        ) {
            Text(
                text = jsonText,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = FreeEliteColors.TextSecondary,
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}
