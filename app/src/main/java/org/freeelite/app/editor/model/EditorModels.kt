// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.editor.model

import org.freeelite.model.EffectSpec
import org.freeelite.model.Key
import org.freeelite.model.Layer
import org.freeelite.model.ParamSpec
import org.freeelite.model.Preset
import org.freeelite.model.Property

enum class WorkspaceTab(val label: String) {
    TIMELINE("Timeline"),
    CURVE("Curve"),
    INSPECTOR("Inspector"),
    AUDIO("Audio"),
}

enum class EditorToolSheet {
    NONE,
    MOTION,
    CURVE,
    EFFECTS,
    AUDIO,
}

enum class GraphMode(val label: String) {
    VALUE("Value"),
    SPEED("Speed"),
}

enum class StudioMode(val label: String) {
    PLAYER("Quick Play"),
    EDITOR("Studio"),
}

/**
 * Identifies a single animatable property channel on a layer.
 */
sealed interface PropertyChannel {
    val id: String
    val label: String
    val shortLabel: String
    val min: Double
    val max: Double
    val defaultValue: Double
    val unit: String

    data object TransformX : PropertyChannel {
        override val id = "transform.x"
        override val label = "Position X"
        override val shortLabel = "X"
        override val min = -100_000.0
        override val max = 100_000.0
        override val defaultValue = 0.0
        override val unit = "px"
    }

    data object TransformY : PropertyChannel {
        override val id = "transform.y"
        override val label = "Position Y"
        override val shortLabel = "Y"
        override val min = -100_000.0
        override val max = 100_000.0
        override val defaultValue = 0.0
        override val unit = "px"
    }

    data object TransformScale : PropertyChannel {
        override val id = "transform.scale"
        override val label = "Scale"
        override val shortLabel = "Scale"
        override val min = 0.0
        override val max = 100.0
        override val defaultValue = 1.0
        override val unit = "x"
    }

    data object TransformRotation : PropertyChannel {
        override val id = "transform.rotation"
        override val label = "Rotation"
        override val shortLabel = "Rot"
        override val min = -36_000.0
        override val max = 36_000.0
        override val defaultValue = 0.0
        override val unit = "°"
    }

    data object Opacity : PropertyChannel {
        override val id = "opacity"
        override val label = "Opacity"
        override val shortLabel = "Alpha"
        override val min = 0.0
        override val max = 1.0
        override val defaultValue = 1.0
        override val unit = ""
    }

    data class EffectNumber(
        val effectIndex: Int,
        val effectUse: String,
        val paramName: String,
        override val min: Double,
        override val max: Double,
        override val defaultValue: Double,
    ) : PropertyChannel {
        override val id = "effect.$effectIndex.$paramName"
        override val label = "${effectUse.substringBefore('@')} · $paramName"
        override val shortLabel = paramName.replaceFirstChar { it.uppercase() }
        override val unit = ""
    }
}

fun Layer.propertyFor(channel: PropertyChannel): Property = when (channel) {
    PropertyChannel.TransformX -> x
    PropertyChannel.TransformY -> y
    PropertyChannel.TransformScale -> scale
    PropertyChannel.TransformRotation -> rotation
    PropertyChannel.Opacity -> opacity
    is PropertyChannel.EffectNumber ->
        effects.getOrNull(channel.effectIndex)?.numbers?.get(channel.paramName)
            ?: Property.Constant(channel.defaultValue)
}

fun Layer.withProperty(channel: PropertyChannel, property: Property): Layer = when (channel) {
    PropertyChannel.TransformX -> copy(x = property)
    PropertyChannel.TransformY -> copy(y = property)
    PropertyChannel.TransformScale -> copy(scale = property)
    PropertyChannel.TransformRotation -> copy(rotation = property)
    PropertyChannel.Opacity -> copy(opacity = property)
    is PropertyChannel.EffectNumber -> {
        val updatedEffects = effects.mapIndexed { index, effect ->
            if (index != channel.effectIndex) {
                effect
            } else {
                effect.copy(numbers = effect.numbers + (channel.paramName to property))
            }
        }
        copy(effects = updatedEffects)
    }
}

fun Layer.availableChannels(effectsMap: Map<String, EffectSpec>): List<PropertyChannel> {
    val base = mutableListOf<PropertyChannel>(
        PropertyChannel.TransformScale,
        PropertyChannel.TransformX,
        PropertyChannel.TransformY,
        PropertyChannel.TransformRotation,
        PropertyChannel.Opacity,
    )
    effects.forEachIndexed { idx, effect ->
        val spec = effectsMap[effect.use]
        effect.numbers.keys.sorted().forEach { paramName ->
            val numSpec = spec?.params?.get(paramName) as? ParamSpec.Number
            base += PropertyChannel.EffectNumber(
                effectIndex = idx,
                effectUse = effect.use,
                paramName = paramName,
                min = numSpec?.min ?: -100.0,
                max = numSpec?.max ?: 100.0,
                defaultValue = numSpec?.default ?: 0.0,
            )
        }
    }
    return base
}

fun Property.asKeyList(fallbackTimeMs: Int = 0): List<Key> = when (this) {
    is Property.Constant -> listOf(Key(fallbackTimeMs, value, org.freeelite.model.Ease.Linear))
    is Property.Animated -> keys
}

data class KeyBeatRef(
    val layerId: String,
    val channelId: String,
    val timeMs: Int,
)

data class PresetDocument(
    val id: String,
    val preset: Preset,
    val beatLinks: Map<KeyBeatRef, Int> = emptyMap(),
    val isBuiltIn: Boolean = false,
)

data class MediaSlotOverride(
    val uriString: String? = null,
    val displayLabel: String? = null,
)
