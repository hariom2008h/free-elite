// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.editor.model

import kotlin.math.abs
import kotlin.math.roundToLong
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.freeelite.model.Audio
import org.freeelite.model.Ease
import org.freeelite.model.Fit
import org.freeelite.model.Key
import org.freeelite.model.Layer
import org.freeelite.model.Preset
import org.freeelite.model.PresetParser
import org.freeelite.model.Property
import org.freeelite.model.SlotType

/**
 * Serializes Free Elite [Preset] instances back to canonical `free-elite/preset@1` JSON,
 * preserving beat-linked keyframe references where tracked.
 */
object PresetJsonCodec {
    @OptIn(ExperimentalSerializationApi::class)
    private val prettyJson = Json { prettyPrint = true; prettyPrintIndent = "  " }

    fun serialize(preset: Preset, beatLinks: Map<KeyBeatRef, Int> = emptyMap()): String {
        val root = buildJsonObject {
            put("schema", PresetParser.SCHEMA_ID)
            put("meta", buildJsonObject {
                put("name", preset.name)
                preset.author?.let { put("author", it) }
                preset.license?.let { put("license", it) }
            })
            put("canvas", buildJsonObject {
                put("width", preset.canvas.width)
                put("height", preset.canvas.height)
                put("fps", preset.canvas.fps)
                put("durationMs", preset.canvas.durationMs)
                put("background", preset.canvas.background)
            })
            put("slots", buildJsonArray {
                preset.slots.forEach { slot ->
                    add(buildJsonObject {
                        put("id", slot.id)
                        put("type", if (slot.type == SlotType.IMAGE) "image" else "audio")
                    })
                }
            })
            preset.audio?.let { audio ->
                put("audio", buildJsonObject {
                    put("slot", audio.slot)
                    put("sourceStartMs", audio.sourceStartMs)
                    put("beatsMs", buildJsonArray {
                        audio.beatsMs.forEach { add(JsonPrimitive(it)) }
                    })
                })
            }
            put("layers", buildJsonArray {
                preset.layers.forEach { layer ->
                    add(serializeLayer(layer, preset.audio, beatLinks))
                }
            })
        }
        return prettyJson.encodeToString(JsonObject.serializer(), root) + "\n"
    }

    /**
     * Extracts `"beat": index` annotations from raw JSON so beat-anchored keyframes stay
     * marked as beat-locked when edited in the UI.
     */
    fun extractBeatLinks(rawJson: String, audio: Audio?): Map<KeyBeatRef, Int> {
        if (audio == null || audio.beatsMs.isEmpty()) return emptyMap()
        val root = runCatching { Json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return emptyMap()
        val layers = root["layers"] as? JsonArray ?: return emptyMap()
        val result = mutableMapOf<KeyBeatRef, Int>()

        for (layerEl in layers) {
            val layerObj = layerEl as? JsonObject ?: continue
            val layerId = layerObj["id"]?.jsonPrimitive?.content ?: continue
            val startMs = layerObj["startMs"]?.jsonPrimitive?.intOrNull ?: continue
            val transform = layerObj["transform"] as? JsonObject
            if (transform != null) {
                collectPropBeats(transform["x"], layerId, PropertyChannel.TransformX.id, startMs, audio, result)
                collectPropBeats(transform["y"], layerId, PropertyChannel.TransformY.id, startMs, audio, result)
                collectPropBeats(transform["scale"], layerId, PropertyChannel.TransformScale.id, startMs, audio, result)
                collectPropBeats(transform["rotation"], layerId, PropertyChannel.TransformRotation.id, startMs, audio, result)
            }
            collectPropBeats(layerObj["opacity"], layerId, PropertyChannel.Opacity.id, startMs, audio, result)
            val effects = layerObj["effects"] as? JsonArray
            effects?.forEachIndexed { fxIdx, fxEl ->
                val fxObj = fxEl as? JsonObject ?: return@forEachIndexed
                val params = fxObj["params"] as? JsonObject ?: return@forEachIndexed
                params.forEach { (paramName, paramEl) ->
                    collectPropBeats(paramEl, layerId, "effect.$fxIdx.$paramName", startMs, audio, result)
                }
            }
        }
        return result
    }

    private fun collectPropBeats(
        el: JsonElement?,
        layerId: String,
        channelId: String,
        layerStartMs: Int,
        audio: Audio,
        out: MutableMap<KeyBeatRef, Int>,
    ) {
        val obj = el as? JsonObject ?: return
        val keys = obj["keys"] as? JsonArray ?: return
        for (kEl in keys) {
            val kObj = kEl as? JsonObject ?: continue
            val beatIdx = kObj["beat"]?.jsonPrimitive?.intOrNull ?: continue
            val beatCompTime = audio.beatsMs.getOrNull(beatIdx) ?: continue
            val relTime = beatCompTime - layerStartMs
            out[KeyBeatRef(layerId, channelId, relTime)] = beatIdx
        }
    }

    private fun serializeLayer(
        layer: Layer,
        audio: Audio?,
        beatLinks: Map<KeyBeatRef, Int>,
    ): JsonObject = buildJsonObject {
        put("id", layer.id)
        put("type", "image")
        put("slot", layer.slot)
        put("startMs", layer.startMs)
        put("endMs", layer.endMs)
        put("fit", if (layer.fit == Fit.COVER) "cover" else "contain")

        val hasTransform = layer.x != Property.Constant(0.0) ||
            layer.y != Property.Constant(0.0) ||
            layer.scale != Property.Constant(1.0) ||
            layer.rotation != Property.Constant(0.0)

        if (hasTransform) {
            put("transform", buildJsonObject {
                if (layer.x != Property.Constant(0.0)) {
                    put("x", serializeProperty(layer.x, layer, PropertyChannel.TransformX.id, audio, beatLinks))
                }
                if (layer.y != Property.Constant(0.0)) {
                    put("y", serializeProperty(layer.y, layer, PropertyChannel.TransformY.id, audio, beatLinks))
                }
                if (layer.scale != Property.Constant(1.0)) {
                    put("scale", serializeProperty(layer.scale, layer, PropertyChannel.TransformScale.id, audio, beatLinks))
                }
                if (layer.rotation != Property.Constant(0.0)) {
                    put("rotation", serializeProperty(layer.rotation, layer, PropertyChannel.TransformRotation.id, audio, beatLinks))
                }
            })
        }

        if (layer.opacity != Property.Constant(1.0)) {
            put("opacity", serializeProperty(layer.opacity, layer, PropertyChannel.Opacity.id, audio, beatLinks))
        }

        if (layer.effects.isNotEmpty()) {
            put("effects", buildJsonArray {
                layer.effects.forEachIndexed { fxIdx, effect ->
                    add(buildJsonObject {
                        put("use", effect.use)
                        if (effect.numbers.isNotEmpty() || effect.flags.isNotEmpty()) {
                            put("params", buildJsonObject {
                                effect.numbers.toSortedMap().forEach { (paramName, prop) ->
                                    put(
                                        paramName,
                                        serializeProperty(prop, layer, "effect.$fxIdx.$paramName", audio, beatLinks),
                                    )
                                }
                                effect.flags.toSortedMap().forEach { (flagName, flagVal) ->
                                    put(flagName, flagVal)
                                }
                            })
                        }
                    })
                }
            })
        }
    }

    private fun serializeProperty(
        property: Property,
        layer: Layer,
        channelId: String,
        audio: Audio?,
        beatLinks: Map<KeyBeatRef, Int>,
    ): JsonElement = when (property) {
        is Property.Constant -> numberPrimitive(property.value)
        is Property.Animated -> buildJsonObject {
            put("keys", buildJsonArray {
                property.keys.forEach { key ->
                    add(serializeKey(key, layer, channelId, audio, beatLinks))
                }
            })
        }
    }

    private fun serializeKey(
        key: Key,
        layer: Layer,
        channelId: String,
        audio: Audio?,
        beatLinks: Map<KeyBeatRef, Int>,
    ): JsonObject = buildJsonObject {
        val beatIdx = beatLinks[KeyBeatRef(layer.id, channelId, key.timeMs)]
        val validBeat = beatIdx != null && audio != null && beatIdx in audio.beatsMs.indices &&
            (audio.beatsMs[beatIdx] - layer.startMs == key.timeMs)
        if (validBeat) {
            put("beat", beatIdx!!)
        } else {
            put("t", key.timeMs)
        }
        put("v", numberPrimitive(key.value))
        when (val ease = key.ease) {
            Ease.Linear -> Unit
            Ease.Hold -> put("ease", "hold")
            is Ease.Bezier -> put("ease", buildJsonArray {
                add(numberPrimitive(ease.x1))
                add(numberPrimitive(ease.y1))
                add(numberPrimitive(ease.x2))
                add(numberPrimitive(ease.y2))
            })
        }
    }

    private fun numberPrimitive(value: Double): JsonPrimitive {
        val rounded = (value * 10_000.0).roundToLong() / 10_000.0
        val asLong = rounded.toLong()
        return if (abs(rounded - asLong) < 1e-9) {
            JsonPrimitive(asLong)
        } else {
            JsonPrimitive(rounded)
        }
    }
}
