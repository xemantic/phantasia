/*
 * Copyright 2026 Kazimierz Pogoda / Xemantic
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.xemantic.phantasia

import org.openrndr.math.Vector3
import kotlin.math.abs
import kotlin.math.max

/**
 * The light coming from everywhere around a scene, which is what polished things, and metal, reflect. It is not seen itself.
 *
 * ```kotlin
 * surroundings = Surroundings.STUDIO.copy(strength = 0.5)
 * surroundings = Surroundings { direction -> Vector3(0.2, 0.2, 0.3) + Vector3.ONE * panel(direction, from = Vector3(-1.0, 1.0, 0.0), width = 0.8, height = 0.3) }
 * ```
 *
 * @property strength how many times stronger the light is.
 * @property light the amounts of red, green and blue light coming from a direction, which is of the length of 1:
 *   when it is 1 everywhere, it lights about as much as an overcast sky, and a lamp is some 10 to 30.
 */
public data class Surroundings(
    public val strength: Double = 1.0,
    public val light: (direction: Vector3) -> Vector3
) {

    init {
        require(strength >= 0 && strength.isFinite()) { "The strength of the surroundings is negative, or not finite: $strength" }
        listOf(Vector3.UNIT_X, Vector3.UNIT_Y, Vector3.UNIT_Z).flatMap { listOf(it, -it) }.forEach {
            val amounts = light(it)
            require(amounts.isFinite && amounts.x >= 0 && amounts.y >= 0 && amounts.z >= 0) {
                "The light of the surroundings is negative, or not finite, from $it: $amounts"
            }
        }
    }

    public companion object {

        /** Soft light, a bit more of it from above, with nothing special to be reflected. */
        public val SOFT: Surroundings = Surroundings { Vector3.ONE * (0.8 + 0.3 * it.y) }

        /** A dark room with bright panels, as for a photo of a product: what makes metal, and glass, look like it. */
        public val STUDIO: Surroundings = Surroundings {
            val room = 0.15 + 1.25 * smooth(-0.3, 1.0, it.y)
            Vector3(0.95, 0.98, 1.05) * room +
                    Vector3(1.0, 0.96, 0.90) * (10.0 * panel(it, from = Vector3(-0.75, 0.62, 0.15), width = 1.5, height = 0.64)) +
                    Vector3(0.88, 0.96, 1.12) * (6.0 * panel(it, from = Vector3(0.88, 0.45, -0.25), width = 1.8, height = 0.28)) +
                    Vector3(1.0, 1.0, 1.0) * (4.5 * panel(it, from = Vector3(0.1, 0.35, -0.95), width = 1.6, height = 0.24)) +
                    Vector3(1.0, 0.97, 0.93) * (2.7 * panel(it, from = Vector3(-0.1, 0.55, 0.85), width = 1.2, height = 0.2))
        }

        /** A clear day outside: a blue sky, brighter at the horizon, and the ground below. The sun is told on its own. */
        public val SKY: Surroundings = Surroundings {
            val above = Vector3(1.05, 1.15, 1.3) + (Vector3(0.28, 0.55, 1.15) - Vector3(1.05, 1.15, 1.3)) * smooth(0.0, 0.6, it.y)
            above + (Vector3(0.30, 0.28, 0.24) - above) * smooth(0.02, -0.04, it.y)
        }

    }

}

/**
 * How much of a bright rectangle, like a window, or a lamp of a photographer, is seen in the [direction]: from 0 beside it to 1.
 *
 * @param from where it is, facing the middle of the scene, 1 away from it.
 * @param width of it, being horizontal.
 * @param softness how wide its edge is.
 */
public fun panel(direction: Vector3, from: Vector3, width: Double, height: Double, softness: Double = 0.05): Double {
    val middle = from.normalized
    val ahead = direction dot middle
    if (ahead <= 0) return 0.0
    // one right above, or below, is along the x axis
    val right = (if (abs(middle.y) > 0.999) Vector3.UNIT_X else Vector3.UNIT_Y cross middle).normalized
    val up = middle cross right
    fun side(axis: Vector3, size: Double) = smooth(size / 2 + softness / 2, size / 2 - softness / 2, abs(direction dot axis) / ahead)
    return side(right, width) * side(up, height)
}

/** From 0 at [from] to 1 at [to], which may be the lower one. */
private fun smooth(from: Double, to: Double, value: Double): Double {
    if (from == to) return if (value < from) 1.0 else 0.0
    val part = ((value - from) / (to - from)).coerceIn(0.0, 1.0)
    return max(0.0, part * part * (3 - 2 * part))
}
