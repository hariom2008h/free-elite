// SPDX-License-Identifier: Apache-2.0
package org.freeelite.model

import kotlinx.serialization.json.*

data class PresetError(val path: String, val message: String) {
    override fun toString() = "$path: $message"
}

sealed interface ParseResult {
    data class Ok(val preset: Preset) : ParseResult
    data class Failed(val errors: List<PresetError>) : ParseResult
}

/**
 * Strict parser for community (untrusted) preset files.
 * Error paths are JSON pointers so that a person or an LLM can fix the file.
 */
class PresetParser(
    private val effects: Map<String, EffectSpec>,
    /** editor projects may be empty; shared presets may not */
    private val allowEmpty: Boolean = false,
) {

    fun parse(text: String): ParseResult {
        if (text.length > MAX_CHARS) return fail("", "file is larger than $MAX_CHARS characters")
        if (tooDeep(text)) return fail("", "JSON is nested deeper than $MAX_DEPTH")
        val root = try {
            Json.parseToJsonElement(text)
        } catch (e: IllegalArgumentException) {
            return fail("", "not valid JSON: ${e.message?.lineSequence()?.first()}")
        }
        val run = Run()
        val preset = run.preset(root)
        return if (preset != null && run.errors.isEmpty()) ParseResult.Ok(preset) else ParseResult.Failed(run.errors)
    }

    private fun fail(path: String, message: String) = ParseResult.Failed(listOf(PresetError(path, message)))

    private fun tooDeep(text: String): Boolean {
        var depth = 0
        var inString = false
        var escaped = false
        for (c in text) {
            if (inString) {
                if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') inString = false
                continue
            }
            when (c) {
                '"' -> inString = true
                '{', '[' -> if (++depth > MAX_DEPTH) return true
                '}', ']' -> depth--
            }
        }
        return false
    }

    private inner class Run {
        val errors = mutableListOf<PresetError>()

        fun err(path: String, message: String): Nothing? {
            errors += PresetError(path, message)
            return null
        }

        fun obj(e: JsonElement?, path: String, vararg allowed: String): JsonObject? {
            val o = e as? JsonObject ?: return err(path, "expected an object")
            for (k in o.keys) if (k !in allowed && !k.startsWith("x-")) err("$path/$k", "unknown key")
            return o
        }

        fun array(e: JsonElement?, path: String, max: Int): JsonArray? {
            val a = e as? JsonArray ?: return err(path, "expected an array")
            return if (a.size > max) err(path, "at most $max items") else a
        }

        fun string(e: JsonElement?, path: String): String? {
            val p = e as? JsonPrimitive
            return if (p != null && p.isString) p.content else err(path, "expected a string")
        }

        fun number(e: JsonElement?, path: String, min: Double, max: Double): Double? {
            val d = (e as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull
            if (d == null || !d.isFinite()) return err(path, "expected a number")
            return if (d < min || d > max) err(path, "must be between $min and $max") else d
        }

        fun int(e: JsonElement?, path: String, min: Int, max: Int): Int? {
            val d = number(e, path, min.toDouble(), max.toDouble()) ?: return null
            return if (d % 1.0 != 0.0) err(path, "expected a whole number") else d.toInt()
        }

        fun preset(root: JsonElement): Preset? {
            val o = obj(root, "", "schema", "meta", "canvas", "slots", "audio", "layers") ?: return null
            if (string(o["schema"], "/schema")?.let { it != SCHEMA_ID } == true) err("/schema", "must be \"$SCHEMA_ID\"")
            val meta = obj(o["meta"], "/meta", "name", "author", "license")
            val name = meta?.let { string(it["name"], "/meta/name") }
            val author = meta?.get("author")?.let { string(it, "/meta/author") }
            val license = meta?.get("license")?.let { string(it, "/meta/license") }
            val canvas = canvas(o["canvas"]) ?: return null
            val slots = slots(o["slots"]) ?: return null
            val audio = o["audio"]?.let { audio(it, canvas, slots) }
            val raw = array(o["layers"], "/layers", MAX_LAYERS) ?: return null
            if (raw.isEmpty() && !allowEmpty) err("/layers", "needs at least one layer")
            var keyCount = 0
            val ids = mutableSetOf<String>()
            val layers = raw.mapIndexedNotNull { i, e ->
                val layer = layer(e, "/layers/$i", canvas, slots, audio) ?: return@mapIndexedNotNull null
                if (!ids.add(layer.id)) err("/layers/$i/id", "duplicate id \"${layer.id}\"")
                val all = listOf(layer.x, layer.y, layer.scale, layer.rotation, layer.opacity) +
                    layer.effects.flatMap { it.numbers.values }
                keyCount += all.sumOf { (it as? Property.Animated)?.keys?.size ?: 0 }
                layer
            }
            if (keyCount > MAX_KEYS) err("/layers", "more than $MAX_KEYS keyframes in total")
            return Preset(name ?: return null, author, license, canvas, slots, audio, layers)
        }

        fun canvas(e: JsonElement?): Canvas? {
            val o = obj(e, "/canvas", "width", "height", "fps", "durationMs", "background") ?: return null
            val width = int(o["width"], "/canvas/width", 16, 1920)
            val height = int(o["height"], "/canvas/height", 16, 1920)
            val fps = int(o["fps"], "/canvas/fps", 1, 60)
            val duration = int(o["durationMs"], "/canvas/durationMs", 1, MAX_DURATION_MS)
            if (width != null && width % 2 != 0) err("/canvas/width", "must be even")
            if (height != null && height % 2 != 0) err("/canvas/height", "must be even")
            val bg = o["background"]?.let { string(it, "/canvas/background") } ?: "#000000"
            if (!COLOR.matches(bg)) err("/canvas/background", "expected #RRGGBB")
            return Canvas(width ?: return null, height ?: return null, fps ?: return null, duration ?: return null, bg)
        }

        fun slots(e: JsonElement?): List<Slot>? {
            val ids = mutableSetOf<String>()
            return array(e, "/slots", MAX_SLOTS)?.mapIndexedNotNull { i, s ->
                val o = obj(s, "/slots/$i", "id", "type") ?: return@mapIndexedNotNull null
                val id = string(o["id"], "/slots/$i/id")
                val type = when (string(o["type"], "/slots/$i/type")) {
                    "image" -> SlotType.IMAGE
                    "audio" -> SlotType.AUDIO
                    "video" -> SlotType.VIDEO
                    null -> null
                    else -> err("/slots/$i/type", "expected \"image\", \"video\" or \"audio\"")
                }
                if (id != null && !ids.add(id)) err("/slots/$i/id", "duplicate id \"$id\"")
                if (id == null || type == null) null else Slot(id, type)
            }
        }

        fun audio(e: JsonElement, canvas: Canvas, slots: List<Slot>): Audio? {
            val o = obj(e, "/audio", "slot", "sourceStartMs", "beatsMs") ?: return null
            val slot = string(o["slot"], "/audio/slot")
            if (slot != null && slots.none { it.id == slot && it.type == SlotType.AUDIO }) {
                err("/audio/slot", "no audio slot named \"$slot\"")
            }
            val start = o["sourceStartMs"]?.let { int(it, "/audio/sourceStartMs", 0, Int.MAX_VALUE) } ?: 0
            var previous = -1
            val beats = o["beatsMs"]?.let { array(it, "/audio/beatsMs", MAX_BEATS) }?.mapIndexedNotNull { i, b ->
                int(b, "/audio/beatsMs/$i", 0, canvas.durationMs)?.also {
                    if (it <= previous) err("/audio/beatsMs/$i", "beats must be in ascending order")
                    previous = it
                }
            } ?: emptyList()
            return Audio(slot ?: return null, start, beats)
        }

        fun layer(e: JsonElement, path: String, canvas: Canvas, slots: List<Slot>, audio: Audio?): Layer? {
            val o = obj(e, path, "id", "type", "slot", "startMs", "endMs", "sourceStartMs", "fit", "transform", "opacity", "effects")
                ?: return null
            val id = string(o["id"], "$path/id")
            val type = string(o["type"], "$path/type")
            if (type != null && type != "image" && type != "video") err("$path/type", "expected \"image\" or \"video\"")
            val video = type == "video"
            if (!video && "sourceStartMs" in o) err("$path/sourceStartMs", "only video layers have a source offset")
            val sourceStart = o["sourceStartMs"]?.let { int(it, "$path/sourceStartMs", 0, Int.MAX_VALUE) } ?: 0
            val slot = string(o["slot"], "$path/slot")
            if (slot != null && slots.none { it.id == slot && it.type == if (video) SlotType.VIDEO else SlotType.IMAGE }) {
                err("$path/slot", "no ${if (video) "video" else "image"} slot named \"$slot\"")
            }
            val start = int(o["startMs"], "$path/startMs", 0, canvas.durationMs)
            val end = int(o["endMs"], "$path/endMs", 0, canvas.durationMs)
            if (start != null && end != null && end <= start) err("$path/endMs", "must be greater than startMs")
            val fit = when (o["fit"]?.let { string(it, "$path/fit") }) {
                null, "cover" -> Fit.COVER
                "contain" -> Fit.CONTAIN
                else -> err("$path/fit", "expected \"cover\" or \"contain\"") ?: Fit.COVER
            }
            val t = o["transform"]?.let { obj(it, "$path/transform", "x", "y", "scale", "rotation") }
            val ctx = Timing(start ?: 0, audio)
            fun prop(src: JsonObject?, key: String, p: String, default: Double, min: Double, max: Double) =
                src?.get(key)?.let { property(it, "$p/$key", min, max, ctx) } ?: Property.Constant(default)
            val x = prop(t, "x", "$path/transform", 0.0, -100_000.0, 100_000.0)
            val y = prop(t, "y", "$path/transform", 0.0, -100_000.0, 100_000.0)
            val scale = prop(t, "scale", "$path/transform", 1.0, 0.0, 100.0)
            val rotation = prop(t, "rotation", "$path/transform", 0.0, -36_000.0, 36_000.0)
            val opacity = prop(o, "opacity", path, 1.0, 0.0, 1.0)
            val fx = o["effects"]?.let { array(it, "$path/effects", MAX_EFFECTS) }
                ?.mapIndexedNotNull { i, f -> effect(f, "$path/effects/$i", ctx) } ?: emptyList()
            return Layer(
                id ?: return null, slot ?: return null, start ?: return null, end ?: return null,
                fit, x, y, scale, rotation, opacity, fx, video, sourceStart,
            )
        }

        fun effect(e: JsonElement, path: String, ctx: Timing): Effect? {
            val o = obj(e, path, "use", "params") ?: return null
            val use = string(o["use"], "$path/use") ?: return null
            val spec = effects[use] ?: return err("$path/use", "unknown effect \"$use\"; known: ${effects.keys.sorted()}")
            val given = o["params"]?.let { it as? JsonObject ?: err("$path/params", "expected an object") }
            val numbers = mutableMapOf<String, Property>()
            val flags = mutableMapOf<String, Boolean>()
            for (key in given?.keys.orEmpty()) {
                if (key !in spec.params) err("$path/params/$key", "unknown param; known: ${spec.params.keys.sorted()}")
            }
            for ((name, p) in spec.params) {
                val v = given?.get(name)
                val at = "$path/params/$name"
                when (p) {
                    is ParamSpec.Number -> numbers[name] =
                        v?.let { property(it, at, p.min, p.max, ctx) } ?: Property.Constant(p.default)
                    is ParamSpec.Flag -> flags[name] = if (v == null) p.default else {
                        (v as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
                            ?: err(at, "expected true or false") ?: p.default
                    }
                }
            }
            return Effect(use, numbers, flags)
        }

        fun property(e: JsonElement, path: String, min: Double, max: Double, ctx: Timing): Property? {
            if (e !is JsonObject) return number(e, path, min, max)?.let { Property.Constant(it) }
            val o = obj(e, path, "keys") ?: return null
            val raw = array(o["keys"], "$path/keys", MAX_KEYS) ?: return null
            if (raw.isEmpty()) return err("$path/keys", "needs at least one keyframe")
            val keys = raw.mapIndexedNotNull { i, k -> key(k, "$path/keys/$i", min, max, ctx) }.sortedBy { it.timeMs }
            if (keys.size != raw.size) return null
            if (keys.zipWithNext().any { (a, b) -> a.timeMs == b.timeMs }) {
                return err("$path/keys", "two keyframes have the same time")
            }
            return Property.Animated(keys)
        }

        fun key(e: JsonElement, path: String, min: Double, max: Double, ctx: Timing): Key? {
            val o = obj(e, path, "t", "beat", "v", "ease") ?: return null
            if (("t" in o) == ("beat" in o)) return err(path, "needs exactly one of \"t\" or \"beat\"")
            val time = if ("t" in o) {
                int(o["t"], "$path/t", -MAX_DURATION_MS, MAX_DURATION_MS)
            } else {
                val beats = ctx.audio?.beatsMs.orEmpty()
                if (beats.isEmpty()) return err("$path/beat", "audio.beatsMs is missing or empty")
                int(o["beat"], "$path/beat", 0, beats.lastIndex)?.let { beats[it] - ctx.layerStartMs }
            }
            val value = number(o["v"], "$path/v", min, max)
            val ease = o["ease"]?.let { ease(it, "$path/ease") } ?: Ease.Linear
            return Key(time ?: return null, value ?: return null, ease)
        }

        fun ease(e: JsonElement, path: String): Ease? {
            if (e is JsonArray) {
                if (e.size != 4) return err(path, "bezier needs 4 numbers [x1,y1,x2,y2]")
                val x1 = number(e[0], "$path/0", 0.0, 1.0)
                val y1 = number(e[1], "$path/1", -10.0, 10.0)
                val x2 = number(e[2], "$path/2", 0.0, 1.0)
                val y2 = number(e[3], "$path/3", -10.0, 10.0)
                return Ease.Bezier(x1 ?: return null, y1 ?: return null, x2 ?: return null, y2 ?: return null)
            }
            return when (string(e, path)) {
                "linear" -> Ease.Linear
                "hold" -> Ease.Hold
                null -> null
                else -> err(path, "expected \"linear\", \"hold\" or [x1,y1,x2,y2]")
            }
        }
    }

    private class Timing(val layerStartMs: Int, val audio: Audio?)

    companion object {
        const val SCHEMA_ID = "free-elite/preset@1"
        const val MAX_CHARS = 1_000_000
        const val MAX_DEPTH = 16
        const val MAX_LAYERS = 50
        const val MAX_SLOTS = 60
        const val MAX_EFFECTS = 16
        const val MAX_KEYS = 2000
        const val MAX_BEATS = 2000
        const val MAX_DURATION_MS = 600_000
        private val COLOR = Regex("#[0-9a-fA-F]{6}")
    }
}
