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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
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
import org.freeelite.app.editor.math.MotionPresets
import org.freeelite.app.editor.model.PropertyChannel
import org.freeelite.app.editor.model.availableChannels
import org.freeelite.app.editor.model.propertyFor
import org.freeelite.app.editor.state.EditorUiState
import org.freeelite.app.editor.state.TimelineEngine
import org.freeelite.app.ui.theme.FreeEliteColors
import org.freeelite.model.ParamSpec
import org.freeelite.model.Property

@Composable
private fun SheetHeader(title: String, onDone: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(FreeEliteColors.SurfaceElevated)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = FreeEliteColors.TextPrimary,
        )
        Surface(
            onClick = onDone,
            shape = RoundedCornerShape(8.dp),
            color = FreeEliteColors.AccentCyan,
            modifier = Modifier.height(32.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(Icons.Rounded.Check, contentDescription = "Done", tint = Color(0xFF06131D), modifier = Modifier.size(16.dp))
                Text("Done", style = MaterialTheme.typography.labelMedium, color = Color(0xFF06131D))
            }
        }
    }
}

/**
 * CapCut / Alight Motion style Motion panel:
 * 1-tap animations + simple Scale, X, Y, Rotation, Opacity sliders & Clip Duration selector.
 */
@Composable
fun MotionToolPanel(
    state: EditorUiState,
    onDone: () -> Unit,
    onApplyMotionPreset: (String) -> Unit,
    onSetDurationMs: (Int) -> Unit,
    onSelectChannelAndEditValue: (PropertyChannel, Double) -> Unit,
    onToggleChannelKeyframe: (PropertyChannel) -> Unit,
    onOpenCurve: (PropertyChannel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val layer = state.selectedLayer
    val relMs = state.layerRelativePlayheadMs
    val currentClipDurMs = (layer.endMs - layer.startMs).coerceAtLeast(200)
    val channels = remember(layer, state.effectsSpec) {
        layer.availableChannels(state.effectsSpec).filter { it !is PropertyChannel.EffectNumber }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(FreeEliteColors.SurfaceDark),
    ) {
        SheetHeader(title = "Motion & Transform", onDone = onDone)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "One-Tap Animation",
                style = MaterialTheme.typography.labelMedium,
                color = FreeEliteColors.TextSecondary,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MotionPresets.all.forEach { preset ->
                    Surface(
                        onClick = { onApplyMotionPreset(preset.id) },
                        shape = RoundedCornerShape(12.dp),
                        color = FreeEliteColors.SurfaceElevated,
                        border = BorderStroke(1.dp, FreeEliteColors.BorderStrong),
                        modifier = Modifier.height(56.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = FreeEliteColors.TextPrimary,
                            )
                            Text(
                                text = preset.tag,
                                style = MaterialTheme.typography.labelSmall,
                                color = FreeEliteColors.AccentCyan,
                            )
                        }
                    }
                }
            }

            // Clip Duration selector
            Text(
                text = "Clip Duration (${TimelineEngine.formatTimeShort(currentClipDurMs)})",
                style = MaterialTheme.typography.labelMedium,
                color = FreeEliteColors.TextSecondary,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(1000, 1500, 2000, 3000, 4000, 5000).forEach { durMs ->
                    FilterChip(
                        selected = abs(currentClipDurMs - durMs) < 50,
                        onClick = { onSetDurationMs(durMs) },
                        label = { Text(TimelineEngine.formatTimeShort(durMs)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = FreeEliteColors.AccentCyan.copy(alpha = 0.2f),
                            selectedLabelColor = FreeEliteColors.AccentCyan,
                        ),
                    )
                }
            }

            // Transform Sliders
            Surface(
                color = FreeEliteColors.SurfaceElevated,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, FreeEliteColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    channels.forEach { ch ->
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
                            onOpenCurve = { onOpenCurve(ch) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EffectsToolPanel(
    state: EditorUiState,
    onDone: () -> Unit,
    onSelectChannelAndEditValue: (PropertyChannel, Double) -> Unit,
    onToggleChannelKeyframe: (PropertyChannel) -> Unit,
    onOpenCurve: (PropertyChannel) -> Unit,
    onAddEffect: (String) -> Unit,
    onRemoveEffect: (Int) -> Unit,
    onToggleEffectFlag: (Int, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val layer = state.selectedLayer
    val relMs = state.layerRelativePlayheadMs

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(FreeEliteColors.SurfaceDark),
    ) {
        SheetHeader(title = "Effects & Color", onDone = onDone)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.effectsSpec.keys.sorted().forEach { useKey ->
                    val displayName = state.effectsSpec[useKey]?.let { useKey.substringBefore('@').replaceFirstChar { c -> c.uppercase() } } ?: useKey
                    Button(
                        onClick = { onAddEffect(useKey) },
                        colors = ButtonDefaults.buttonColors(containerColor = FreeEliteColors.CurveEffect),
                        modifier = Modifier.height(42.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = Color(0xFF041D1A), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add $displayName", color = Color(0xFF041D1A), fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (layer.effects.isEmpty()) {
                Surface(
                    color = FreeEliteColors.SurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "No effects on this clip yet. Tap '+ Add Exposure' above to adjust brightness, gamma & beat flash!",
                        style = MaterialTheme.typography.bodySmall,
                        color = FreeEliteColors.TextSecondary,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }

            layer.effects.forEachIndexed { fxIdx, effect ->
                val spec = state.effectsSpec[effect.use]
                Surface(
                    color = FreeEliteColors.SurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, FreeEliteColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = FreeEliteColors.CurveEffect, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = effect.use.substringBefore('@').replaceFirstChar { it.uppercase() },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = FreeEliteColors.CurveEffect,
                                )
                            }
                            IconButton(onClick = { onRemoveEffect(fxIdx) }, modifier = Modifier.size(38.dp)) {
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
                                label = paramName.replaceFirstChar { it.uppercase() },
                                valueText = "%.2f".format(valNow),
                                value = valNow.toFloat(),
                                valueRange = ch.min.toFloat()..ch.max.toFloat(),
                                isAnimated = prop is Property.Animated,
                                accent = FreeEliteColors.CurveEffect,
                                onValueChange = { next -> onSelectChannelAndEditValue(ch, next.toDouble()) },
                                onToggleKey = { onToggleChannelKeyframe(ch) },
                                onOpenCurve = { onOpenCurve(ch) },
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
                                Switch(checked = checked, onCheckedChange = { onToggleEffectFlag(fxIdx, flagName) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AudioBeatsPanel(
    state: EditorUiState,
    onDone: () -> Unit,
    onPickAudioFile: () -> Unit,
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
            .background(FreeEliteColors.SurfaceDark),
    ) {
        SheetHeader(title = "Music & Beats", onDone = onDone)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(
                onClick = onPickAudioFile,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = FreeEliteColors.AccentGreen),
            ) {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color(0xFF041C0C))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = state.audioDisplayLabel?.let { "Track: $it (Change)" } ?: "Pick Music from Phone",
                    color = Color(0xFF041C0C),
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Surface(
                color = FreeEliteColors.SurfaceElevated,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, FreeEliteColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Audio Trim Start", style = MaterialTheme.typography.bodySmall, color = FreeEliteColors.TextSecondary)
                        Text(
                            text = TimelineEngine.formatTimeShort(audio?.sourceStartMs ?: 0),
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
                            .height(46.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = FreeEliteColors.BeatGold),
                    ) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = Color(0xFF141002))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Add Beat Here (${TimelineEngine.formatTimeShort(state.playheadMs)})",
                            color = Color(0xFF141002),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    Text("Auto Beat Grid (BPM)", style = MaterialTheme.typography.labelSmall, color = FreeEliteColors.TextMuted)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(90, 120, 128, 140).forEach { bpm ->
                            OutlinedButton(
                                onClick = { onGenerateBpmBeats(bpm) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp),
                                border = BorderStroke(1.dp, FreeEliteColors.BorderStrong),
                            ) {
                                Text("$bpm", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }

            if (audio != null && audio.beatsMs.isNotEmpty()) {
                Surface(
                    color = FreeEliteColors.SurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, FreeEliteColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Beats (${audio.beatsMs.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = FreeEliteColors.TextPrimary,
                        )
                        audio.beatsMs.forEachIndexed { idx, beatMs ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(FreeEliteColors.SurfaceCard, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    onClick = { onSeekToMs(beatMs) },
                                    color = Color.Transparent,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = "Beat ${idx + 1} · ${TimelineEngine.formatTimeShort(beatMs)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = FreeEliteColors.BeatGold,
                                        modifier = Modifier.padding(vertical = 8.dp),
                                    )
                                }
                                IconButton(onClick = { onRemoveBeatAt(idx) }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Beat", tint = FreeEliteColors.AccentCoral)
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
            Text(label, style = MaterialTheme.typography.bodyMedium, color = FreeEliteColors.TextSecondary)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(valueText, style = MaterialTheme.typography.labelMedium, color = accent)
                Spacer(Modifier.width(6.dp))
                Surface(
                    onClick = onToggleKey,
                    shape = RoundedCornerShape(8.dp),
                    color = if (isAnimated) accent.copy(alpha = 0.22f) else FreeEliteColors.BgCanvas,
                    border = BorderStroke(1.dp, if (isAnimated) accent else FreeEliteColors.BorderSubtle),
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("◆", color = if (isAnimated) accent else FreeEliteColors.TextMuted, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.width(4.dp))
                Surface(
                    onClick = onOpenCurve,
                    shape = RoundedCornerShape(8.dp),
                    color = FreeEliteColors.BgCanvas,
                    border = BorderStroke(1.dp, FreeEliteColors.BorderSubtle),
                    modifier = Modifier.height(34.dp),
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
    PropertyChannel.TransformScale -> 0.1f to maxOf(3f, currentVal.toFloat() + 0.5f)
    PropertyChannel.TransformRotation -> -360f to 360f
    PropertyChannel.Opacity -> 0f to 1f
    is PropertyChannel.EffectNumber -> channel.min.toFloat() to channel.max.toFloat()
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
                    text = if (validationErrors.isEmpty()) "Preset JSON Valid" else "${validationErrors.size} validation issue(s)",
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
