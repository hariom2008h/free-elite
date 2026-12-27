// SPDX-License-Identifier: Apache-2.0
package org.freeelite.model

import kotlinx.serialization.json.*

/** Serializes to the v1 preset format. Beat references were already resolved to times. */
fun Preset.toJson(): String = buildJsonObject {
    put("schema", PresetParser.SCHEMA_ID)
    putJsonObject("meta") {
        put("name", name)
        author?.let { put("author", it) }
        license?.let { put("license", it) }
    }
    putJsonObject("canvas") {
        put("width", canvas.width)
        put("height", canvas.height)
        put("fps", canvas.fps)
        put("durationMs", canvas.durationMs)
        put("background", canvas.background)
    }
    putJsonArray("slots") {
        slots.forEach { s ->
            addJsonObject {
                put("id", s.id)
                put("type", s.type.name.lowercase())
            }
        }
    }
    audio?.let { a ->
        putJsonObject("audio") {
            put("slot", a.slot)
            put("sourceStartMs", a.sourceStartMs)
            putJsonArray("beatsMs") { a.beatsMs.forEach { add(it) } }
        }
    }
    putJsonArray("layers") { layers.forEach { add(it.json()) } }
}.toString()

private fun Layer.json() = buildJsonObject {
    put("id", id)
    put("type", if (video) "video" else "image")
    put("slot", slot)
    put("startMs", startMs)
    put("endMs", endMs)
    if (video) put("sourceStartMs", sourceStartMs)
    put("fit", fit.name.lowercase())
    putJsonObject("transform") {
        put("x", x.json())
        put("y", y.json())
        put("scale", scale.json())
        put("rotation", rotation.json())
    }
    put("opacity", opacity.json())
    putJsonArray("effects") {
        effects.forEach { e ->
            addJsonObject {
                put("use", e.use)
                putJsonObject("params") {
                    e.numbers.forEach { (k, v) -> put(k, v.json()) }
                    e.flags.forEach { (k, v) -> put(k, v) }
                }
            }
        }
    }
}

private fun Property.json(): JsonElement = when (this) {
    is Property.Constant -> JsonPrimitive(value)
    is Property.Animated -> buildJsonObject {
        putJsonArray("keys") {
            keys.forEach { k ->
                addJsonObject {
                    put("t", k.timeMs)
                    put("v", k.value)
                    when (val e = k.ease) {
                        Ease.Linear -> Unit
                        Ease.Hold -> put("ease", "hold")
                        is Ease.Bezier -> putJsonArray("ease") { add(e.x1); add(e.y1); add(e.x2); add(e.y2) }
                    }
                }
            }
        }
    }
}
