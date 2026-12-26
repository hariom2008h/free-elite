// SPDX-License-Identifier: Apache-2.0
package org.freeelite.model

import kotlinx.serialization.json.*

sealed interface ParamSpec {
    data class Number(val min: Double, val max: Double, val default: Double) : ParamSpec
    data class Flag(val default: Boolean) : ParamSpec
}

data class EffectSpec(val key: String, val params: Map<String, ParamSpec>)

/** Reads shaders/<id>/manifest.json. Manifests are repo files, so errors throw. */
fun parseEffectManifest(text: String): EffectSpec {
    val o = Json.parseToJsonElement(text).jsonObject
    val key = "${o.getValue("id").jsonPrimitive.content}@${o.getValue("major").jsonPrimitive.int}"
    val params = o.getValue("params").jsonObject.mapValues { (name, v) ->
        val p = v.jsonObject
        when (val type = p.getValue("type").jsonPrimitive.content) {
            "float" -> ParamSpec.Number(
                p.getValue("min").jsonPrimitive.double,
                p.getValue("max").jsonPrimitive.double,
                p.getValue("default").jsonPrimitive.double,
            )
            "bool" -> ParamSpec.Flag(p.getValue("default").jsonPrimitive.boolean)
            else -> error("$key: unknown type '$type' for param '$name'")
        }
    }
    return EffectSpec(key, params)
}
