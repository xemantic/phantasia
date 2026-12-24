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
import kotlin.math.asin
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertFailsWith

class SceneTest {

    @Test
    fun `should be empty and black but lit and looked at by default`() {
        // when
        val scene = scene {}

        // then
        assert(scene.background == Color.BLACK)
        assert(scene.parts.isEmpty())
        assert(scene.sun == Sun())
        assert(scene.camera.target == Vector3.ZERO)
    }

    @Test
    fun `should have what is described with the DSL`() {
        // given
        val ball = sphere(radius = 1.0)
        val red = Material(Color(0xE0263C), roughness = 0.2)

        // when
        val scene = scene {
            background = Color(0x3366CC)
            camera = Camera(eye = Vector3(0.0, 2.0, 6.0))
            sun = null
            part("ball", ball) {
                material = red
                position = Vector3(0.0, 1.0, 0.0)
            }
            part("other ball", ball)
        }

        // then
        assert(scene.background == Color(0x3366CC))
        assert(scene.camera == Camera(eye = Vector3(0.0, 2.0, 6.0)))
        assert(scene.sun == null)
        assert(scene.parts.map { it.name } == listOf("ball", "other ball"))
        assert(scene.parts.all { it.shape === ball })
        assert(scene.parts[0].material == red)
        assert(scene.parts[0].position == Vector3(0.0, 1.0, 0.0))
        assert(scene.parts[1].position == Vector3.ZERO)
    }

    @Test
    fun `should look at all the parts unless told where to look from`() {
        // when
        val scene = scene {
            part("left", sphere(radius = 1.0)) { position = Vector3(-4.0, 0.0, 0.0) }
            part("right", sphere(radius = 2.0)) { position = Vector3(5.0, 1.0, 0.0) }
        }

        // then
        val camera = scene.camera
        val ahead = (camera.target - camera.eye).normalized
        val directions = scene.parts.flatMap { part ->
            part.shape.positions.map { (it + part.position - camera.eye).normalized }
        }
        val widest = directions.maxOf { asin((it cross ahead).length) * 180 / PI }
        val allAhead = directions.all { it dot ahead > 0 }
        assert(allAhead)
        // nor is it needlessly far away
        assert(widest < camera.fieldOfView / 2 && widest > camera.fieldOfView / 4)
    }

    @Test
    fun `should refuse parts which cannot be told apart`() {
        // when
        val failure = assertFailsWith<IllegalArgumentException> {
            scene {
                part("ball", sphere(1.0))
                part("ball", sphere(2.0))
            }
        }

        // then
        assert(failure.message == "There is a part 'ball' already")
    }

    @Test
    fun `should refuse what cannot be rendered`() {
        // when
        val failures = listOf(
            assertFailsWith<IllegalArgumentException> { scene { part("ball", sphere(1.0)) { position = Vector3(Double.NaN, 0.0, 0.0) } } },
            assertFailsWith<IllegalArgumentException> { Camera(eye = Vector3.ZERO) },
            assertFailsWith<IllegalArgumentException> { Camera(eye = Vector3.UNIT_X, fieldOfView = 180.0) },
            assertFailsWith<IllegalArgumentException> { Sun(from = Vector3.ZERO) },
            assertFailsWith<IllegalArgumentException> { Material(Color.WHITE, roughness = 1.5) },
            assertFailsWith<IllegalArgumentException> { Color(0x1000000) },
            assertFailsWith<IllegalArgumentException> { Color(0x1000000) }
        )

        // then
        assert(failures.all { it.message != null })
    }

    @Test
    fun `should have a color as in a style sheet`() {
        // when
        val color = Color(0xFF8000)

        // then
        val [red, green, blue] = color.srgb
        assert(red == 1.0)
        assert(abs(green - 0.502) < 0.001)
        assert(blue == 0.0)
    }

    private infix fun Vector3.isAt(other: Vector3) = (this - other).length < 1e-9

    @Test
    fun `should turn a part counterclockwise when the axis points at the viewer`() {
        // when
        val turned = around(Vector3.UNIT_Z, degrees = 90.0) * Vector3.UNIT_X
        val twice = around(Vector3.UNIT_Y, degrees = 90.0) * around(Vector3.UNIT_Z, degrees = 90.0) * Vector3.UNIT_X

        // then
        assert(turned isAt Vector3.UNIT_Y)
        // the one on the right first
        assert(twice isAt Vector3.UNIT_Y)
        assert(around(Vector3.UNIT_Y, degrees = 90.0) * Vector3.UNIT_X isAt -Vector3.UNIT_Z)
    }

    @Test
    fun `should place the parts of a group together`() {
        // when
        val scene = scene {
            group("tree") {
                position = Vector3(10.0, 0.0, 0.0)
                rotation = around(Vector3.UNIT_Z, degrees = 90.0)
                scale = 2.0
                part("trunk", sphere(1.0)) {
                    position = Vector3(1.0, 0.0, 0.0)
                    scale = Vector3(1.0, 3.0, 1.0)
                }
                group("branch") {
                    position = Vector3(0.0, 1.0, 0.0)
                    part("apple", sphere(1.0)) { position = Vector3(0.0, 1.0, 0.0) }
                }
            }
            part("trunk", sphere(1.0))
        }

        // then
        val [trunk, apple, other] = scene.parts
        assert(scene.parts.map { it.name } == listOf("tree/trunk", "tree/branch/apple", "trunk"))
        assert(trunk.position isAt Vector3(10.0, 2.0, 0.0))
        assert(trunk.rotation * Vector3.UNIT_X isAt Vector3.UNIT_Y)
        assert(trunk.scale == Vector3(2.0, 6.0, 2.0))
        assert(apple.position isAt Vector3(6.0, 0.0, 0.0))
        assert(other.position == Vector3.ZERO)
        assert(other.scale == Vector3.ONE)
    }

    @Test
    fun `should look at the parts as they are turned and scaled`() {
        // when
        val scene = scene {
            part("pole", box(1.0, 1.0, 1.0)) {
                scale = Vector3(10.0, 1.0, 1.0)
                rotation = around(Vector3.UNIT_Z, degrees = 90.0)
                position = Vector3(0.0, 5.0, 0.0)
            }
        }
        val small = scene { part("cube", box(1.0, 1.0, 1.0)) { position = Vector3(0.0, 5.0, 0.0) } }

        // then
        assert(scene.camera.target isAt Vector3(0.0, 5.0, 0.0))
        assert((scene.camera.eye - scene.camera.target).length > 4 * (small.camera.eye - small.camera.target).length)
    }

    @Test
    fun `should refuse groups which cannot be told apart or rendered`() {
        // when
        val same = assertFailsWith<IllegalArgumentException> {
            scene {
                group("tree") { part("trunk", sphere(1.0)) }
                group("tree") { part("trunk", sphere(1.0)) }
            }
        }
        val failures = listOf(
            assertFailsWith<IllegalArgumentException> { scene { group(" ") {} } },
            assertFailsWith<IllegalArgumentException> { scene { group("tree") { scale = 0.0 } } },
            assertFailsWith<IllegalArgumentException> { scene { group("tree") { position = Vector3(Double.NaN, 0.0, 0.0) } } },
            assertFailsWith<IllegalArgumentException> { scene { part("ball", sphere(1.0)) { scale = Vector3(1.0, -1.0, 1.0) } } },
            assertFailsWith<IllegalArgumentException> { scene { part("ball", sphere(1.0)) { rotation = Quaternion(0.0, 0.0, 0.0, 0.0) } } }
        )

        // then
        assert(same.message == "There is a part 'tree/trunk' already")
        assert(failures.all { it.message != null })
    }

}
