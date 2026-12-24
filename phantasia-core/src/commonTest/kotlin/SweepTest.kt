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
import org.openrndr.math.Vector2
import org.openrndr.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertFailsWith

class SweepTest {

    private val straight = listOf(Vector3.ZERO, Vector3(0.0, 0.0, 2.0), Vector3(0.0, 0.0, 5.0))

    private fun round(radius: Double) = circle(radius).map { it.lying() }

    @Test
    fun `should leave an outline behind along a line with flat ends`() {
        // when
        val rail = sweep(rectangle(2.0, 1.0), straight)

        // then
        assert(rail.isClosed())
        assert(rail.isLitFromOutside())
        assert(abs(rail.volume() - 10.0) < 1e-9)
        assert(rail.positions.maxOf { it.y } == 0.5 && rail.positions.maxOf { it.x } == 1.0)
    }

    @Test
    fun `should have the section as seen by whoever goes along the path`() {
        // given
        val corner = listOf(Vector2(0.0, 0.0), Vector2(1.0, 0.0), Vector2(0.0, 3.0))

        // when
        val away = sweep(corner, listOf(Vector3.ZERO, Vector3(0.0, 0.0, -1.0)))

        // then
        assert(away.positions.maxOf { it.x } == 1.0)
        assert(away.positions.minOf { it.x } == 0.0)
        assert(away.positions.maxOf { it.y } == 3.0)
    }

    @Test
    fun `should return to where it started`() {
        // when
        val frame = sweep(rectangle(0.2, 0.2), round(2.0), closed = true)
        val ring = wire(round(2.0), thickness = 0.2, closed = true)

        // then
        assert(frame.isClosed() && ring.isClosed())
        assert(frame.isLitFromOutside() && ring.isLitFromOutside())
        assert(abs(frame.volume() / (2 * PI * 2 * 0.04) - 1) < 0.01)
        assert(abs(ring.volume() / (2 * PI * 2 * PI * 0.01) - 1) < 0.03)
    }

    @Test
    fun `should be narrower towards the end`() {
        // when
        val strap = sweep(rectangle(2.0, 1.0), straight, scale = { Vector2(1.0 - it / 2, 1.0) })

        // then
        assert(strap.isClosed())
        assert(strap.positions.filter { it.z == 5.0 }.maxOf { it.x } == 0.5)
        assert(strap.positions.filter { it.z == 2.0 }.maxOf { it.x } == 0.8)
    }

    @Test
    fun `should have a wire in any direction and returning not in a plane`() {
        // given
        val upright = listOf(Vector3.ZERO, Vector3(0.0, 1.0, 0.0), Vector3(0.0, 3.0, 0.0))
        val knot = curve(
            listOf(Vector3(2.0, 0.0, 0.0), Vector3(0.0, 1.0, 2.0), Vector3(-2.0, 0.0, 0.0), Vector3(0.0, 2.0, -2.0)), closed = true, steps = 24
        )

        // when
        val pole = wire(upright, thickness = 0.2, sides = 48)
        val loop = wire(knot, closed = true) { 0.1 + 0.05 * it * (1 - it) }

        // then
        assert(pole.isClosed() && loop.isClosed())
        assert(pole.isLitFromOutside() && loop.isLitFromOutside())
        assert(abs(pole.positions.maxOf { it.y } - 3.1) < 1e-9)
        assert(abs(pole.volume() / (PI * 0.01 * 3 + 4.0 / 3 * PI * 0.001) - 1) < 0.02)
    }

    @Test
    fun `should have a spiral as a spring`() {
        // when
        val spring = sweep(rectangle(0.005, 0.03), spiral(inner = 0.05, outer = 0.25, turns = 9.0, points = 400), up = Vector3.UNIT_Z)

        // then
        assert(spring.isClosed())
        assert(spring.volume() > 0)
        assert(spring.positions.maxOf { abs(it.z) } < 0.0151)
    }

    @Test
    fun `should refuse a path which cannot be followed`() {
        // when
        val failures = listOf(
            assertFailsWith<IllegalArgumentException> { sweep(rectangle(1.0, 1.0), listOf(Vector3.ZERO, Vector3.UNIT_Y)) },
            assertFailsWith<IllegalArgumentException> { wire(listOf(Vector3.ZERO, Vector3.ZERO), thickness = 1.0) },
            assertFailsWith<IllegalArgumentException> { wire(listOf(Vector3.ZERO, Vector3.UNIT_X, Vector3.ZERO), thickness = 0.1) },
            assertFailsWith<IllegalArgumentException> { wire(straight) { 0.5 - it } }
        )

        // then
        assert("up" in failures[0].message!!)
        assert("2 different points" in failures[1].message!!)
        assert("turns back" in failures[2].message!!)
        assert("thickness" in failures[3].message!!)
    }

}
