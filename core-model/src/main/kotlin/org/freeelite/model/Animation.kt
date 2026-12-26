// SPDX-License-Identifier: Apache-2.0
package org.freeelite.model

sealed interface Ease {
    data object Linear : Ease
    data object Hold : Ease
    data class Bezier(val x1: Double, val y1: Double, val x2: Double, val y2: Double) : Ease

    /** Progress p in 0..1 to eased progress. Fixed iteration count keeps results repeatable. */
    fun apply(p: Double): Double = when (this) {
        Linear -> p
        Hold -> 0.0
        is Bezier -> {
            var lo = 0.0
            var hi = 1.0
            repeat(40) {
                val mid = (lo + hi) / 2
                if (curve(mid, x1, x2) < p) lo = mid else hi = mid
            }
            curve((lo + hi) / 2, y1, y2)
        }
    }

    private fun curve(s: Double, a: Double, b: Double): Double {
        val r = 1 - s
        return 3 * r * r * s * a + 3 * r * s * s * b + s * s * s
    }
}

/** timeMs is relative to the layer start. It may be negative or past the layer end. */
data class Key(val timeMs: Int, val value: Double, val ease: Ease)

sealed interface Property {
    fun at(timeMs: Double): Double

    data class Constant(val value: Double) : Property {
        override fun at(timeMs: Double) = value
    }

    /** keys must be non-empty, sorted by time, with unique times. A key's ease applies to the segment after it. */
    data class Animated(val keys: List<Key>) : Property {
        override fun at(timeMs: Double): Double {
            if (timeMs <= keys.first().timeMs) return keys.first().value
            if (timeMs >= keys.last().timeMs) return keys.last().value
            val i = keys.indexOfLast { it.timeMs <= timeMs }
            val a = keys[i]
            val b = keys[i + 1]
            val p = (timeMs - a.timeMs) / (b.timeMs - a.timeMs)
            return a.value + (b.value - a.value) * a.ease.apply(p)
        }
    }
}
