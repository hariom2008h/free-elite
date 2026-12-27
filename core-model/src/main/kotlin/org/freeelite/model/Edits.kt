// SPDX-License-Identifier: Apache-2.0
package org.freeelite.model

import kotlin.math.abs

/*
 * Timeline editing as pure functions: each returns a new Preset. Times are composition
 * milliseconds unless a name says otherwise; keyframe times stay relative to the layer.
 */

const val MIN_LAYER_MS = 100
private const val KEY_SNAP_MS = 20

enum class Prop(val min: Double, val max: Double) {
    X(-100_000.0, 100_000.0),
    Y(-100_000.0, 100_000.0),
    SCALE(0.0, 100.0),
    ROTATION(-36_000.0, 36_000.0),
    OPACITY(0.0, 1.0),
}

/** Points at one animatable value of a layer. */
sealed interface Ref {
    data class Transform(val prop: Prop) : Ref
    data class Param(val effect: Int, val name: String) : Ref
}

fun Layer.property(ref: Ref): Property = when (ref) {
    is Ref.Transform -> when (ref.prop) {
        Prop.X -> x
        Prop.Y -> y
        Prop.SCALE -> scale
        Prop.ROTATION -> rotation
        Prop.OPACITY -> opacity
    }
    is Ref.Param -> effects[ref.effect].numbers.getValue(ref.name)
}

fun Layer.with(ref: Ref, value: Property): Layer = when (ref) {
    is Ref.Transform -> when (ref.prop) {
        Prop.X -> copy(x = value)
        Prop.Y -> copy(y = value)
        Prop.SCALE -> copy(scale = value)
        Prop.ROTATION -> copy(rotation = value)
        Prop.OPACITY -> copy(opacity = value)
    }
    is Ref.Param -> copy(
        effects = effects.mapIndexed { i, e ->
            if (i == ref.effect) e.copy(numbers = e.numbers + (ref.name to value)) else e
        },
    )
}

fun Property.keyNear(t: Int): Key? =
    (this as? Property.Animated)?.keys?.minByOrNull { abs(it.timeMs - t) }?.takeIf { abs(it.timeMs - t) <= KEY_SNAP_MS }

/** Changing an animated value writes a keyframe at t, changing a constant keeps it constant. */
fun Property.set(t: Int, value: Double): Property = when (this) {
    is Property.Constant -> Property.Constant(value)
    is Property.Animated -> {
        val old = keyNear(t)
        val key = old?.copy(value = value) ?: Key(t, value, Ease.Linear)
        Property.Animated((keys.filter { it != old } + key).sortedBy { it.timeMs })
    }
}

fun Property.toggleKey(t: Int): Property {
    val now = at(t.toDouble())
    val old = keyNear(t)
    if (this is Property.Animated && old != null) {
        val rest = keys.filter { it != old }
        return if (rest.isEmpty()) Property.Constant(now) else Property.Animated(rest)
    }
    val keys = (this as? Property.Animated)?.keys.orEmpty()
    return Property.Animated((keys + Key(t, now, Ease.Linear)).sortedBy { it.timeMs })
}

/** The keyframe whose easing shapes the motion at time t. */
fun Property.segmentKey(t: Int): Key? {
    val keys = (this as? Property.Animated)?.keys ?: return null
    if (keys.size < 2) return null
    return keys.dropLast(1).lastOrNull { it.timeMs <= t } ?: keys.first()
}

fun Property.setEase(t: Int, ease: Ease): Property {
    val key = segmentKey(t) ?: return this
    return Property.Animated((this as Property.Animated).keys.map { if (it == key) it.copy(ease = ease) else it })
}

private fun Property.shift(by: Int): Property =
    if (this is Property.Animated) Property.Animated(keys.map { it.copy(timeMs = it.timeMs + by) }) else this

private fun Layer.shiftKeys(by: Int) = copy(
    x = x.shift(by), y = y.shift(by), scale = scale.shift(by),
    rotation = rotation.shift(by), opacity = opacity.shift(by),
    effects = effects.map { e -> e.copy(numbers = e.numbers.mapValues { it.value.shift(by) }) },
)

fun Preset.layer(id: String?): Layer? = layers.firstOrNull { it.id == id }

/** The timeline ends where the last layer ends. */
fun Preset.fitDuration(): Preset =
    copy(canvas = canvas.copy(durationMs = maxOf(1000, layers.maxOfOrNull { it.endMs } ?: 0)))

fun Preset.update(id: String, change: (Layer) -> Layer): Preset =
    copy(layers = layers.map { if (it.id == id) change(it) else it }).fitDuration()

private fun unused(prefix: String, taken: Collection<String>): String {
    var n = 1
    while ("$prefix$n" in taken) n++
    return "$prefix$n"
}

fun Preset.newLayerId() = unused("l", layers.map { it.id })

fun Preset.newSlotId() = unused("m", slots.map { it.id })

/** Adds a media file as a new layer on top. Returns the preset unchanged when a limit is hit. */
fun Preset.addMedia(slot: String, video: Boolean, startMs: Int, lengthMs: Int): Preset {
    if (layers.size >= PresetParser.MAX_LAYERS || slots.size >= PresetParser.MAX_SLOTS) return this
    val start = startMs.coerceIn(0, PresetParser.MAX_DURATION_MS - MIN_LAYER_MS)
    val end = (start + maxOf(lengthMs, MIN_LAYER_MS)).coerceAtMost(PresetParser.MAX_DURATION_MS)
    val layer = Layer(
        newLayerId(), slot, start, end, Fit.COVER,
        Property.Constant(0.0), Property.Constant(0.0), Property.Constant(1.0),
        Property.Constant(0.0), Property.Constant(1.0), emptyList(), video,
    )
    val type = if (video) SlotType.VIDEO else SlotType.IMAGE
    return copy(slots = slots + Slot(slot, type), layers = layers + layer).fitDuration()
}

fun Preset.move(id: String, startMs: Int): Preset = update(id) {
    val length = it.endMs - it.startMs
    val start = startMs.coerceIn(0, PresetParser.MAX_DURATION_MS - length)
    it.copy(startMs = start, endMs = start + length)
}

/** Drags the left edge. Animation and video content stay where they are on the timeline. */
fun Preset.trimStart(id: String, startMs: Int): Preset = update(id) {
    val lowest = if (it.video) maxOf(0, it.startMs - it.sourceStartMs) else 0
    val start = startMs.coerceIn(lowest, maxOf(lowest, it.endMs - MIN_LAYER_MS))
    val delta = start - it.startMs
    it.shiftKeys(-delta).copy(startMs = start, sourceStartMs = if (it.video) it.sourceStartMs + delta else 0)
}

/** Drags the right edge. sourceLengthMs limits video layers to the material they have. */
fun Preset.trimEnd(id: String, endMs: Int, sourceLengthMs: Int? = null): Preset = update(id) {
    var highest = PresetParser.MAX_DURATION_MS
    if (it.video && sourceLengthMs != null) highest = minOf(highest, it.startMs + sourceLengthMs - it.sourceStartMs)
    val lowest = it.startMs + MIN_LAYER_MS
    it.copy(endMs = endMs.coerceIn(lowest, maxOf(lowest, highest)))
}

fun Preset.split(id: String, atMs: Int): Preset {
    val old = layer(id) ?: return this
    if (atMs < old.startMs + MIN_LAYER_MS || atMs > old.endMs - MIN_LAYER_MS) return this
    if (layers.size >= PresetParser.MAX_LAYERS) return this
    val offset = atMs - old.startMs
    val second = old.shiftKeys(-offset).copy(
        id = newLayerId(),
        startMs = atMs,
        sourceStartMs = if (old.video) old.sourceStartMs + offset else 0,
    )
    return copy(layers = layers.flatMap { if (it.id == id) listOf(it.copy(endMs = atMs), second) else listOf(it) })
}

fun Preset.duplicate(id: String): Preset {
    val old = layer(id) ?: return this
    if (layers.size >= PresetParser.MAX_LAYERS) return this
    val copy = old.copy(id = newLayerId())
    return copy(layers = layers.flatMap { if (it.id == id) listOf(it, copy) else listOf(it) })
}

fun Preset.delete(id: String): Preset {
    val rest = layers.filter { it.id != id }
    val used = rest.map { it.slot }.toSet() + setOfNotNull(audio?.slot)
    return copy(layers = rest, slots = slots.filter { it.id in used }).fitDuration()
}

/** by = +1 brings the layer forward, -1 sends it back. */
fun Preset.reorder(id: String, by: Int): Preset {
    val from = layers.indexOfFirst { it.id == id }
    if (from < 0) return this
    val to = (from + by).coerceIn(0, layers.lastIndex)
    val list = layers.toMutableList()
    list.add(to, list.removeAt(from))
    return copy(layers = list)
}

fun Preset.addEffect(id: String, spec: EffectSpec): Preset = update(id) { layer ->
    if (layer.effects.size >= PresetParser.MAX_EFFECTS) return@update layer
    val numbers = spec.params.mapNotNull { (k, p) ->
        (p as? ParamSpec.Number)?.let { k to Property.Constant(it.default) }
    }.toMap<String, Property>()
    val flags = spec.params.mapNotNull { (k, p) -> (p as? ParamSpec.Flag)?.let { k to it.default } }.toMap()
    layer.copy(effects = layer.effects + Effect(spec.key, numbers, flags))
}

fun Preset.removeEffect(id: String, index: Int): Preset =
    update(id) { it.copy(effects = it.effects.filterIndexed { i, _ -> i != index }) }
