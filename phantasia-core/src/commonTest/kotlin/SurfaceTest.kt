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
import org.openrndr.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertFailsWith

class SurfaceTest {

    @Test
    fun `should be a sheet as thick as told around the points given`() {
        // when
        val sheet = surface(4, 3, thickness = 0.1) { u, v -> Vector3(2 * u, 3 * v, 0.0) }

        // then
        assert(sheet.isClosed())
        assert(sheet.isLitFromOutside())
        assert(abs(sheet.volume() - 0.6) < 1e-9)
        assert(sheet.positions.maxOf { it.z } == 0.05 && sheet.positions.minOf { it.z } == -0.05)
    }

    @Test
    fun `should bend and be the same told in either direction`() {
        listOf<(Double) -> Double>({ it }, { 1 - it }).forEach { direction ->
            // when
            val roof = surface(48, 2, thickness = 0.1) { u, v ->
                val angle = PI * direction(u)
                Vector3(2 * cos(angle), 2 * sin(angle), 3 * v)
            }

            // then
            assert(roof.isClosed())
            assert(roof.isLitFromOutside())
            assert(roof.volume() isAbout PI * 2 * 0.1 * 3)
        }
    }

    @Test
    fun `should ask only for points from 0 to 1`() {
        // given
        val asked = mutableListOf<Double>()

        // when
        val sail = surface(5, 5, thickness = 0.01) { u, v ->
            asked += listOf(u, v)
            // not a number beyond its edges
            Vector3(u, v, sqrt(u) * sqrt(1 - v))
        }

        // then
        assert(asked.all { it in 0.0..1.0 })
        assert(sail.isClosed())
    }

    @Test
    fun `should have no edge where it returns to where it started`() {
        // when
        val pipe = surface(64, 2, thickness = 0.2) { u, v -> Vector3(cos(2 * PI * u), v, sin(2 * PI * u)) }

        // then
        assert(pipe.isClosed())
        assert(pipe.isLitFromOutside())
        assert(pipe.volume() isAbout 2 * PI * 0.2)
        // the edges of the two ends only
        assert(pipe.normals.none { abs(it.y) < 0.5 && abs(Vector3(it.x, 0.0, it.z).length - 1) > 1e-6 })
    }

    @Test
    fun `should come together in a point`() {
        // when
        val fan = surface(8, 8, thickness = 0.1) { u, v -> Vector3(v * cos(u), v * sin(u), 0.0) }
        val tent = surface(32, 8, thickness = 0.05) { u, v -> Vector3(v * cos(2 * PI * u), 1 - v, v * sin(2 * PI * u)) }

        // then
        assert(fan.isClosed() && tent.isClosed())
        assert(fan.volume() isAbout 0.5 * 0.1)
    }

    @Test
    fun `should refuse what is no surface`() {
        // when
        val failures = listOf(
            assertFailsWith<IllegalArgumentException> { surface(0, 1, thickness = 0.1) { u, v -> Vector3(u, v, 0.0) } },
            assertFailsWith<IllegalArgumentException> { surface(1, 1, thickness = 0.0) { u, v -> Vector3(u, v, 0.0) } },
            assertFailsWith<IllegalArgumentException> { surface(2, 2, thickness = 0.1) { u, v -> Vector3(u, sqrt(v - 0.5), 0.0) } },
            assertFailsWith<IllegalArgumentException> { surface(2, 2, thickness = 0.1) { u, _ -> Vector3(u, 0.0, 0.0) } }
        ).map { it.message!! }

        // then
        assert("from 1 to" in failures[0])
        assert("thickness" in failures[1])
        assert("not finite" in failures[2])
        assert("a line" in failures[3])
    }

}
