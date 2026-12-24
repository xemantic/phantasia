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

import com.xemantic.kotlin.test.assert
import org.openrndr.math.Quaternion
import org.openrndr.math.Vector3
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertFailsWith

class MovementTest {

    private infix fun Vector3.isAt(other: Vector3) = (this - other).length < 1e-9

    @Test
    fun `should spin a part around its own middle`() {
        // given
        val part = scene {
            part("wheel", box(1.0, 1.0, 1.0)) {
                position = Vector3(3.0, 0.0, 0.0)
                movement = spinning(turns = 0.25)
            }
        }.parts.single()

        // when
        val pose = part.at(1.0)

        // then
        assert(part.isMoving)
        assert(pose.position isAt Vector3(3.0, 0.0, 0.0))
        assert(pose.rotation * Vector3.UNIT_X isAt -Vector3.UNIT_Z)
        assert(part.at(0.0).rotation * Vector3.UNIT_X isAt Vector3.UNIT_X)
    }

    @Test
    fun `should spin as exactly after days`() {
        // given
        val movement = spinning(turns = 0.5, axis = Vector3.UNIT_Z)

        // when
        val later = movement.at(1_000_000.5).rotation * Vector3.UNIT_X

        // then
        assert(later isAt Vector3.UNIT_Y)
    }

    @Test
    fun `should move the parts of a group together with what moves within`() {
        // given
        val scene = scene {
            group("planet") {
                position = Vector3(10.0, 0.0, 0.0)
                scale = 2.0
                rotation = around(Vector3.UNIT_Z, degrees = 90.0)
                movement = Movement { seconds -> Pose(position = Vector3(seconds, 0.0, 0.0)) }
                part("moon", sphere(radius = 1.0)) {
                    position = Vector3(1.0, 0.0, 0.0)
                    movement = Movement { seconds -> Pose(position = Vector3(0.0, seconds, 0.0)) }
                }
            }
        }
        val moon = scene.parts.single()

        // when
        val start = moon.at(0.0)
        val later = moon.at(3.0)

        // then
        assert(start.position isAt Vector3(10.0, 2.0, 0.0))
        assert(start.position isAt moon.position)
        // the group goes along its own x axis, being up, and the moon along its own y, being to the left, twice as far
        assert(later.position isAt Vector3(10.0 - 6.0, 2.0 + 3.0, 0.0))
        assert(moon.scale == Vector3(2.0, 2.0, 2.0))
    }

    @Test
    fun `should have a part resting unless it or its group moves`() {
        // when
        val parts = scene {
            part("still", sphere(1.0)) { position = Vector3.UNIT_X }
            group("moving") {
                movement = spinning(turns = 1.0)
                part("carried", sphere(1.0))
            }
        }.parts

        // then
        assert(parts.map { it.isMoving } == listOf(false, true))
        assert(parts[0].at(5.0) == Pose(Vector3.UNIT_X))
    }

    @Test
    fun `should tell which movement fails`() {
        // when
        val atOnce = assertFailsWith<IllegalArgumentException> {
            scene { part("ball", sphere(1.0)) { movement = Movement { error("boom") } } }
        }
        val group = scene {
            group("late") {
                movement = Movement { Pose(position = Vector3.UNIT_X / (1.0 - it)) }
                part("ball", sphere(1.0))
            }
        }
        val later = assertFailsWith<IllegalArgumentException> { group.parts.single().at(1.0) }

        // then
        assert("The movement of the part 'ball' fails" in atOnce.message!! && "boom" in atOnce.message!!)
        assert("The movement of the group 'late' fails" in later.message!!)
        assertFailsWith<IllegalArgumentException> { spinning(turns = 1.0, axis = Vector3.ZERO) }
        assertFailsWith<IllegalArgumentException> { spinning(turns = Double.NaN) }
    }

    @Test
    fun `should have the rotation of the length of 1 whatever the movement tells`() {
        // given
        val part = scene {
            part("ball", sphere(1.0)) { movement = Movement { Pose(rotation = Quaternion(0.0, 3.0, 0.0, 3.0)) } }
        }.parts.single()

        // then
        assert(abs(part.at(1.0).rotation.length - 1) < 1e-9)
    }

}
