// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.editor.model

import org.freeelite.model.EffectSpec
import org.freeelite.model.ParseResult
import org.freeelite.model.PresetParser
import org.freeelite.model.parseEffectManifest

/**
 * Loads shader specs and built-in/community JSON presets cleanly through [PresetParser].
 */
object PresetCatalog {

    val fallbackExposureManifestJson = """
        {
          "id": "exposure",
          "major": 1,
          "name": "Exposure / Gamma",
          "license": "Apache-2.0",
          "passes": ["effect.frag"],
          "preview": "full",
          "params": {
            "exposure": { "type": "float", "min": -5.0, "max": 5.0, "default": 0.0 },
            "gamma": { "type": "float", "min": 0.1, "max": 5.0, "default": 1.0 },
            "offset": { "type": "float", "min": -1.0, "max": 1.0, "default": 0.0 }
          }
        }
    """.trimIndent()

    val builtInPresetTemplates: List<Pair<String, String>> = listOf(
        "three_photo_beat_zoom" to """
            {
              "schema": "free-elite/preset@1",
              "meta": { "name": "3 Photo Beat Zoom", "author": "Free Elite", "license": "CC0-1.0" },
              "canvas": { "width": 1080, "height": 1920, "fps": 60, "durationMs": 6000, "background": "#000000" },
              "slots": [
                { "id": "photo1", "type": "image" },
                { "id": "photo2", "type": "image" },
                { "id": "photo3", "type": "image" },
                { "id": "music", "type": "audio" }
              ],
              "audio": { "slot": "music", "sourceStartMs": 0, "beatsMs": [0, 2000, 4000] },
              "layers": [
                {
                  "id": "l1", "type": "image", "slot": "photo1", "startMs": 0, "endMs": 2000, "fit": "cover",
                  "transform": { "scale": { "keys": [ { "t": 0, "v": 1.3, "ease": [0.2, 0.8, 0.2, 1] }, { "t": 600, "v": 1.0 } ] } },
                  "effects": [ { "use": "exposure@1", "params": { "exposure": 0.1 } } ]
                },
                {
                  "id": "l2", "type": "image", "slot": "photo2", "startMs": 2000, "endMs": 4000,
                  "transform": { "scale": { "keys": [
                      { "beat": 1, "v": 1.2, "ease": [0.2, 0.8, 0.2, 1] },
                      { "t": 600, "v": 1.0 }
                  ] } }
                },
                {
                  "id": "l3", "type": "image", "slot": "photo3", "startMs": 4000, "endMs": 6000,
                  "opacity": { "keys": [ { "t": 0, "v": 0 }, { "t": 300, "v": 1 } ] }
                }
              ]
            }
        """.trimIndent(),
        "kinetic_slide_overshoot" to """
            {
              "schema": "free-elite/preset@1",
              "meta": { "name": "Kinetic Slide & Overshoot", "author": "Free Elite", "license": "CC0-1.0" },
              "canvas": { "width": 1080, "height": 1920, "fps": 60, "durationMs": 4800, "background": "#0E1117" },
              "slots": [
                { "id": "hero", "type": "image" },
                { "id": "accent", "type": "image" },
                { "id": "track", "type": "audio" }
              ],
              "audio": { "slot": "track", "sourceStartMs": 500, "beatsMs": [0, 800, 1600, 2400, 3200, 4000] },
              "layers": [
                {
                  "id": "bg_card", "type": "image", "slot": "hero", "startMs": 0, "endMs": 4800, "fit": "cover",
                  "transform": {
                    "x": { "keys": [
                      { "t": 0, "v": -680, "ease": [0.34, 1.56, 0.64, 1] },
                      { "beat": 1, "v": 0, "ease": [0.3333, 0, 0.6667, 1] },
                      { "beat": 3, "v": 60, "ease": [0.42, 0, 0.58, 1] },
                      { "t": 4400, "v": 0 }
                    ] },
                    "y": { "keys": [
                      { "t": 0, "v": 120, "ease": [0.2, 0.8, 0.2, 1] },
                      { "beat": 1, "v": 0 }
                    ] },
                    "scale": { "keys": [
                      { "t": 0, "v": 1.18, "ease": [0.3333, 0, 0.6667, 1] },
                      { "beat": 2, "v": 1.0, "ease": [0.2, 0.8, 0.2, 1] },
                      { "beat": 3, "v": 1.12, "ease": [0.3333, 0, 0.6667, 1] },
                      { "t": 3400, "v": 1.0 }
                    ] },
                    "rotation": { "keys": [
                      { "t": 0, "v": -8, "ease": [0.2, 0.8, 0.2, 1] },
                      { "beat": 1, "v": 0 }
                    ] }
                  },
                  "effects": [
                    { "use": "exposure@1", "params": {
                      "exposure": { "keys": [
                        { "beat": 2, "v": 0.0, "ease": [0.2, 0.8, 0.2, 1] },
                        { "t": 1850, "v": 1.1, "ease": [0.3333, 0, 0.6667, 1] },
                        { "beat": 3, "v": 0.0 }
                      ] },
                      "gamma": 1.0,
                      "offset": 0.0
                    } }
                  ]
                },
                {
                  "id": "fg_overlay", "type": "image", "slot": "accent", "startMs": 1600, "endMs": 4800, "fit": "contain",
                  "transform": {
                    "scale": { "keys": [
                      { "t": 0, "v": 0.55, "ease": [0.34, 1.56, 0.64, 1] },
                      { "t": 450, "v": 0.82 }
                    ] },
                    "rotation": { "keys": [
                      { "t": 0, "v": 12, "ease": [0.3333, 0, 0.6667, 1] },
                      { "t": 900, "v": -3 }
                    ] }
                  },
                  "opacity": { "keys": [
                    { "t": 0, "v": 0, "ease": [0.2, 0.8, 0.2, 1] },
                    { "t": 250, "v": 0.95 },
                    { "t": 2800, "v": 0.95, "ease": "hold" },
                    { "t": 3100, "v": 0 }
                  ] }
                }
              ]
            }
        """.trimIndent(),
        "beat_flash_reel" to """
            {
              "schema": "free-elite/preset@1",
              "meta": { "name": "Beat Flash Reel (120 BPM)", "author": "Free Elite", "license": "CC0-1.0" },
              "canvas": { "width": 1080, "height": 1920, "fps": 60, "durationMs": 4000, "background": "#05070B" },
              "slots": [
                { "id": "shot_a", "type": "image" },
                { "id": "shot_b", "type": "image" },
                { "id": "beat_audio", "type": "audio" }
              ],
              "audio": { "slot": "beat_audio", "sourceStartMs": 0, "beatsMs": [0, 500, 1000, 1500, 2000, 2500, 3000, 3500] },
              "layers": [
                {
                  "id": "clip_1", "type": "image", "slot": "shot_a", "startMs": 0, "endMs": 2000, "fit": "cover",
                  "transform": {
                    "scale": { "keys": [
                      { "beat": 0, "v": 1.25, "ease": [0.2, 0.8, 0.2, 1] },
                      { "beat": 1, "v": 1.0, "ease": [0.3333, 0, 0.6667, 1] },
                      { "beat": 2, "v": 1.2, "ease": [0.2, 0.8, 0.2, 1] },
                      { "beat": 3, "v": 1.02 }
                    ] }
                  },
                  "effects": [
                    { "use": "exposure@1", "params": {
                      "exposure": { "keys": [
                        { "beat": 0, "v": 1.35, "ease": [0.0, 0.0, 0.58, 1.0] },
                        { "t": 350, "v": 0.0 },
                        { "beat": 2, "v": 1.15, "ease": [0.0, 0.0, 0.58, 1.0] },
                        { "t": 1350, "v": 0.0 }
                      ] }
                    } }
                  ]
                },
                {
                  "id": "clip_2", "type": "image", "slot": "shot_b", "startMs": 2000, "endMs": 4000, "fit": "cover",
                  "transform": {
                    "scale": { "keys": [
                      { "beat": 4, "v": 1.32, "ease": [0.2, 0.8, 0.2, 1] },
                      { "beat": 5, "v": 1.0 }
                    ] },
                    "rotation": { "keys": [
                      { "beat": 4, "v": -6, "ease": [0.34, 1.56, 0.64, 1] },
                      { "beat": 5, "v": 0 }
                    ] }
                  }
                }
              ]
            }
        """.trimIndent(),
    )

    fun defaultEffectsMap(): Map<String, EffectSpec> {
        val exposure = parseEffectManifest(fallbackExposureManifestJson)
        return mapOf(exposure.key to exposure)
    }

    fun parsePresetDocument(
        id: String,
        rawJson: String,
        effects: Map<String, EffectSpec>,
        isBuiltIn: Boolean = false,
    ): Pair<PresetDocument?, List<org.freeelite.model.PresetError>> {
        val parser = PresetParser(effects)
        return when (val result = parser.parse(rawJson)) {
            is ParseResult.Ok -> {
                val beats = PresetJsonCodec.extractBeatLinks(rawJson, result.preset.audio)
                PresetDocument(
                    id = id,
                    preset = result.preset,
                    beatLinks = beats,
                    isBuiltIn = isBuiltIn,
                ) to emptyList()
            }
            is ParseResult.Failed -> null to result.errors
        }
    }

    fun createBlankPresetJson(
        name: String,
        width: Int,
        height: Int,
        fps: Int,
        durationMs: Int,
        background: String = "#0E1117",
    ): String = """
        {
          "schema": "free-elite/preset@1",
          "meta": { "name": "${name.replace("\"", "\\\"")}", "author": "You", "license": "CC0-1.0" },
          "canvas": { "width": $width, "height": $height, "fps": $fps, "durationMs": $durationMs, "background": "$background" },
          "slots": [
            { "id": "photo1", "type": "image" },
            { "id": "music", "type": "audio" }
          ],
          "audio": { "slot": "music", "sourceStartMs": 0, "beatsMs": [0, ${durationMs / 2}] },
          "layers": [
            {
              "id": "layer1", "type": "image", "slot": "photo1", "startMs": 0, "endMs": $durationMs, "fit": "cover",
              "transform": {
                "scale": { "keys": [ { "t": 0, "v": 1.15, "ease": [0.3333, 0, 0.6667, 1] }, { "t": ${durationMs / 2}, "v": 1.0 } ] }
              }
            }
          ]
        }
    """.trimIndent()
}
