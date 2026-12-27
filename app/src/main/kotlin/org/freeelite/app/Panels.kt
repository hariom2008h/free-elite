// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.freeelite.model.Ease
import org.freeelite.model.EffectSpec
import org.freeelite.model.ParamSpec
import org.freeelite.model.Prop
import org.freeelite.model.Ref
import org.freeelite.model.addEffect
import org.freeelite.model.keyNear
import org.freeelite.model.layer
import org.freeelite.model.property
import org.freeelite.model.removeEffect
import org.freeelite.model.segmentKey
import org.freeelite.model.set
import org.freeelite.model.setEase
import org.freeelite.model.toggleKey
import org.freeelite.model.update
import org.freeelite.model.with

/** A small rounded button, used all over the editor. */
@Composable
fun Chip(text: String, active: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text,
        Modifier.clip(RoundedCornerShape(10.dp))
            .background(if (active) Accent else Surface)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        color = if (active) OnAccent else if (enabled) Color.White else Color(0xFF5A5F6A),
        fontSize = 13.sp,
    )
}

/** Slider plus keyframe button for one animatable value. */
@Composable
private fun ValueRow(state: EditorState, ref: Ref, label: String, min: Float, max: Float, onFocus: (Ref) -> Unit) {
    val layer = state.preset.layer(state.selected) ?: return
    val local = state.time - layer.startMs
    val property = layer.property(ref)
    val value = property.at(local.toDouble()).toFloat()
    var dragging by remember(ref) { mutableStateOf(false) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(78.dp), color = Muted, fontSize = 12.sp)
        Slider(
            value = value.coerceIn(min, max),
            onValueChange = { next ->
                if (!dragging) {
                    dragging = true
                    state.checkpoint()
                    onFocus(ref)
                }
                val id = state.selected ?: return@Slider
                state.live(
                    state.preset.update(id) {
                        it.with(ref, it.property(ref).set(state.time - it.startMs, next.toDouble()))
                    },
                )
            },
            onValueChangeFinished = { dragging = false },
            valueRange = min..max,
            modifier = Modifier.weight(1f),
        )
        Text("%.2f".format(value), Modifier.width(52.dp).padding(start = 6.dp), fontSize = 12.sp)
        Chip("◆", active = property.keyNear(local) != null) {
            onFocus(ref)
            val id = state.selected
            if (id != null) state.edit { p -> p.update(id) { it.with(ref, it.property(ref).toggleKey(local)) } }
        }
    }
}

@Composable
fun TransformPanel(state: EditorState, modifier: Modifier, onFocus: (Ref) -> Unit) {
    val w = state.preset.canvas.width.toFloat()
    val h = state.preset.canvas.height.toFloat()
    Column(modifier.verticalScroll(rememberScrollState())) {
        ValueRow(state, Ref.Transform(Prop.X), "Move X", -w, w, onFocus)
        ValueRow(state, Ref.Transform(Prop.Y), "Move Y", -h, h, onFocus)
        ValueRow(state, Ref.Transform(Prop.SCALE), "Scale", 0f, 4f, onFocus)
        ValueRow(state, Ref.Transform(Prop.ROTATION), "Rotate", -360f, 360f, onFocus)
        ValueRow(state, Ref.Transform(Prop.OPACITY), "Opacity", 0f, 1f, onFocus)
    }
}

@Composable
fun EffectsPanel(state: EditorState, specs: Map<String, EffectSpec>, modifier: Modifier, onFocus: (Ref) -> Unit) {
    val layer = state.preset.layer(state.selected) ?: return
    Column(modifier.verticalScroll(rememberScrollState())) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            specs.keys.sorted().forEach { key ->
                Chip("+ " + key.substringBefore('@')) { state.edit { it.addEffect(layer.id, specs.getValue(key)) } }
            }
        }
        layer.effects.forEachIndexed { index, effect ->
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(effect.use, Modifier.weight(1f), color = Accent, fontSize = 13.sp)
                Chip("Remove") { state.edit { it.removeEffect(layer.id, index) } }
            }
            val spec = specs[effect.use]
            effect.numbers.keys.forEach { name ->
                val range = spec?.params?.get(name) as? ParamSpec.Number
                if (range != null) {
                    ValueRow(state, Ref.Param(index, name), name, range.min.toFloat(), range.max.toFloat(), onFocus)
                }
            }
        }
    }
}

private val EASES = listOf(
    "Linear" to Ease.Linear,
    "Hold" to Ease.Hold,
    "Easy" to Ease.Bezier(0.33, 0.0, 0.67, 1.0),
    "In" to Ease.Bezier(0.55, 0.0, 1.0, 1.0),
    "Out" to Ease.Bezier(0.0, 0.0, 0.45, 1.0),
    "Snap" to Ease.Bezier(0.2, 0.8, 0.2, 1.0),
    "Overshoot" to Ease.Bezier(0.34, 1.56, 0.64, 1.0),
)

/** Value curve of the keyframe segment under the playhead, with two draggable handles. */
@Composable
fun CurvePanel(state: EditorState, ref: Ref, modifier: Modifier) {
    val layer = state.preset.layer(state.selected) ?: return
    val valid = ref !is Ref.Param || layer.effects.getOrNull(ref.effect)?.numbers?.containsKey(ref.name) == true
    val local = state.time - layer.startMs
    val key = if (valid) layer.property(ref).segmentKey(local) else null
    if (key == null) {
        Column(modifier) {
            Text(
                "Add two keyframes (◆) on a value in Transform or Effects, then put the playhead between them.",
                color = Muted, fontSize = 13.sp,
            )
        }
        return
    }

    fun apply(ease: Ease) {
        val id = state.selected ?: return
        state.live(
            state.preset.update(id) {
                it.with(ref, it.property(ref).setEase(state.time - it.startMs, ease))
            },
        )
    }

    val ease by rememberUpdatedState(key.ease)
    Column(modifier) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EASES.forEach { (name, preset) ->
                Chip(name, active = key.ease == preset) {
                    state.checkpoint()
                    apply(preset)
                }
            }
        }
        Canvas(
            Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp).background(Surface)
                .pointerInput(ref, key.timeMs, layer.id) {
                    var first = true
                    var current = Ease.Bezier(0.33, 0.33, 0.67, 0.67)
                    detectDragGestures(
                        onDragStart = { at ->
                            state.checkpoint()
                            current = ease as? Ease.Bezier ?: Ease.Bezier(0.33, 0.33, 0.67, 0.67)
                            val x = at.x / size.width
                            val y = 1.5f - at.y / size.height * 2f
                            val d1 = (x - current.x1) * (x - current.x1) + (y - current.y1) * (y - current.y1)
                            val d2 = (x - current.x2) * (x - current.x2) + (y - current.y2) * (y - current.y2)
                            first = d1 <= d2
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val x = (change.position.x / size.width).toDouble().coerceIn(0.0, 1.0)
                            val y = (1.5 - change.position.y / size.height * 2.0).coerceIn(-0.5, 1.5)
                            current = if (first) current.copy(x1 = x, y1 = y) else current.copy(x2 = x, y2 = y)
                            apply(current)
                        },
                    )
                },
        ) {
            // x is time 0..1, y shows values -0.5..1.5 so that overshoot stays visible
            fun point(x: Double, y: Double) =
                Offset((x * size.width).toFloat(), ((1.5 - y) / 2.0 * size.height).toFloat())
            listOf(0.0, 1.0).forEach { drawLine(Muted, point(0.0, it), point(1.0, it), 1f) }
            val path = Path()
            path.moveTo(point(0.0, 0.0).x, point(0.0, 0.0).y)
            for (i in 1..80) {
                val x = i / 80.0
                val to = point(x, if (i == 80 && key.ease == Ease.Hold) 1.0 else key.ease.apply(x))
                path.lineTo(to.x, to.y)
            }
            drawPath(path, Accent, style = Stroke(3.dp.toPx()))
            (key.ease as? Ease.Bezier)?.let { b ->
                val a = point(b.x1, b.y1)
                val c = point(b.x2, b.y2)
                drawLine(Color.White, point(0.0, 0.0), a, 2f)
                drawLine(Color.White, point(1.0, 1.0), c, 2f)
                drawCircle(Color.White, 10.dp.toPx(), a)
                drawCircle(Color.White, 10.dp.toPx(), c)
            }
        }
    }
}
