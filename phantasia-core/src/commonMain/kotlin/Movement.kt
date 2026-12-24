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

import org.openrndr.math.Quaternion
import org.openrndr.math.Vector3

/**
 * Where something is, and how it is turned, relative to the place it was given.
 *
 * @property rotation around the middle of it, before it goes to the [position], see [around].
 */
public data class Pose(
    public val position: Vector3 = Vector3.ZERO,
    public val rotation: Quaternion = Quaternion.IDENTITY
) {
    init {
        require(position.isFinite) { "The position of a pose is not finite: $position" }
        require(rotation.length > 0 && rotation.length.isFinite()) { "The rotation of a pose is none: $rotation" }
    }
}

/**
 * How a part, or a group, moves:
 *
 * ```kotlin
 * movement = Movement { seconds -> Pose(position = Vector3(0.0, 0.1 * sin(seconds), 0.0)) }
 * ```
 *
 * It is asked for each frame, and tells the same whenever it is asked for the same time.
 */
public fun interface Movement {

    /** @param seconds since the scene started. */
    public fun at(seconds: Double): Pose

}

/**
 * Turning steadily around the [axis], counterclockwise when it points at the viewer, or clockwise when [turns] is negative.
 *
 * @param turns how many times in a second.
 */
public fun spinning(turns: Double, axis: Vector3 = Vector3.UNIT_Y): Movement {
    require(turns.isFinite()) { "The turns are not finite: $turns" }
    around(axis, degrees = 0.0) // refuses what is no axis
    // of a whole turn nothing is left, so it is as exact after a day
    return Movement { seconds -> Pose(rotation = around(axis, degrees = (turns * seconds).mod(1.0) * 360)) }
}
