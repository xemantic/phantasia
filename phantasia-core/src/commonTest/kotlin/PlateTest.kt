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
import org.openrndr.shape.difference
import org.openrndr.shape.union
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertFailsWith

class PlateTest {

    private val ell = listOf(Vector2(0.0, 0.0), Vector2(3.0, 0.0), Vector2(3.0, 1.0), Vector2(1.0, 1.0), Vector2(1.0, 3.0), Vector2(0.0, 3.0))

    private infix fun Double.isNear(other: Double) = abs(this - other) < 1e-6

    @Test
    fun `should cut out an outline told in either direction`() {
        listOf(ell, ell.reversed()).forEach { outline ->
            // when
            val plate = plate(outline, depth = 0.5)

            // then
            assert(plate.isClosed())
            assert(plate.isLitFromOutside())
            assert(plate.volume() isNear 5 * 0.5)
            assert(plate.positions.maxOf { it.z } == 0.25)
        }
    }

    @Test
    fun `should have holes and edges taken away`() {
        // given
        val holes = listOf(circle(0.2, points = 32).map { it + Vector2(0.5, 0.5) }, rectangle(0.4, 0.4).map { it + Vector2(0.5, 2.0) })

        // when
        val sharp = plate(ell, depth = 0.4, holes)
        val beveled = plate(ell, depth = 0.4, holes, bevel = 0.05)

        // then
        assert(sharp.isClosed() && beveled.isClosed())
        assert(sharp.isLitFromOutside() && beveled.isLitFromOutside())
        val hole = circle(0.2, points = 32).area + 0.16
        assert(sharp.volume() isNear (5 - hole) * 0.4)
        assert(beveled.volume() < sharp.volume() * 0.99 && beveled.volume() > sharp.volume() * 0.9)
    }

    @Test
    fun `should be beveled to a knife edge`() {
        // when
        val plate = plate(rectangle(1.0, 1.0), depth = 0.2, bevel = 0.1)

        // then
        assert(plate.isClosed())
        assert(plate.isLitFromOutside())
    }

    @Test
    fun `should refuse what crosses itself or is no outline`() {
        // when
        val failures = listOf(
            assertFailsWith<IllegalArgumentException> { plate(listOf(Vector2(0.0, 0.0), Vector2(1.0, 1.0), Vector2(1.0, 0.0), Vector2(0.0, 1.2)), depth = 1.0) },
            assertFailsWith<IllegalArgumentException> { plate(rectangle(1.0, 1.0), depth = 0.1, hole = 0.6) },
            assertFailsWith<IllegalArgumentException> { plate(rectangle(0.1, 5.0), depth = 0.4, bevel = 0.2) },
            assertFailsWith<IllegalArgumentException> { plate(listOf(Vector2.ZERO, Vector2.UNIT_X, Vector2.UNIT_X), depth = 1.0) },
            assertFailsWith<IllegalArgumentException> { plate(rectangle(1.0, 1.0), depth = 0.1, bevel = 0.2) }
        )

        // then
        assert(failures.map { it.message!!.substringBefore(" ", "").isNotEmpty() }.all { it })
        assert("cross" in failures[0].message!! && "cross" in failures[1].message!! && "cross" in failures[2].message!!)
        assert("3 different points" in failures[3].message!!)
        assert("bevel" in failures[4].message!!)
    }

    @Test
    fun `should cut out what openrndr joined and took away at any size`() {
        listOf(0.01, 1.0, 100.0).forEach { size ->
            // given
            val square = rectangle(2 * size, 2 * size)
            val moved = square.map { it + Vector2(size, size) }
            val hole = rectangle(0.5 * size, 0.5 * size)

            // when
            val plate = plate(square.shape.union(moved.shape).difference(hole.shape), depth = size)

            // then
            assert(plate.isClosed())
            assert(abs(plate.volume() / (size * size * size) - (7 - 0.25)) < 1e-3)
        }
    }

    @Test
    fun `should have separate pieces and a piece within a hole`() {
        // given
        val ring = circle(2.0).shape.difference(circle(1.5).shape)
        val shape = ring.union(circle(1.0).shape).union(rectangle(1.0, 1.0).map { it + Vector2(5.0, 0.0) }.shape)

        // when
        val plate = plate(shape, depth = 1.0)

        // then
        assert(plate.isClosed())
        assert(abs(plate.volume() - (circle(2.0).area - circle(1.5).area + circle(1.0).area + 1)) < 1e-3)
    }

    @Test
    fun `should lie with its front up and its top away from the viewer`() {
        // when
        val lying = plate(ell, depth = 0.5).lying()

        // then
        assert(lying.isClosed())
        assert(lying.volume() isNear 2.5)
        assert(lying.positions.maxOf { it.y } == 0.25)
        assert(lying.positions.minOf { it.z } == -3.0)
        assert(Vector2(1.0, 2.0).lying(y = 5.0) == Vector3(1.0, 5.0, -2.0))
    }

    @Test
    fun `should have cogs with their teeth in the gaps of each other`() {
        // given
        val big = cog(teeth = 20, radius = 2.0)
        val small = cog(teeth = 8, radius = 0.8)
        listOf(0.0, 77.0).forEach { direction ->
            listOf(0.0, 3.0, 8.0).forEach { angle ->
                fun List<Vector2>.placed(degrees: Double, at: Vector2) = map { point ->
                    val turned = polar(1.0, degrees)
                    Vector2(point.x * turned.x - point.y * turned.y, point.x * turned.y + point.y * turned.x) + at
                }

                // when
                val one = big.placed(angle, Vector2.ZERO)
                val other = small.placed(meshed(angle, teeth = 20, own = 8, direction), polar(2.8, direction))

                // then
                val together = plate(one.shape.union(other.shape), depth = 1.0).volume()
                // they touch each other, but hardly overlap
                assert(together > (big.area + small.area) * 0.998)
            }
        }
    }

    @Test
    fun `should have outlines of the size told`() {
        assert(rectangle(2.0, 3.0).area isNear 6.0)
        assert(abs(rectangle(2.0, 3.0, corner = 0.5).area - (6 - (4 - PI) * 0.25)) < 0.01)
        assert(rectangle(1.0, 1.0, corner = 0.5).turning(1).size == 32)
        assert(rectangle(2.0, 2.0).grown(0.5).area isNear 9.0)
        assert(rectangle(2.0, 2.0).reversed().grown(-0.5).area isNear 1.0)
        assert(rectangle(2.0, 2.0).rounded(0.5).area in 3.7..3.99)
        assert(abs(band(listOf(Vector2.ZERO, Vector2(4.0, 0.0)), width = 1.0).area - (4 + PI / 4)) < 0.02)
        assertFailsWith<IllegalArgumentException> { rectangle(1.0, 1.0, corner = 0.6) }
        assertFailsWith<IllegalArgumentException> { band(listOf(Vector2.ZERO, Vector2.ZERO), width = 1.0) }
    }

    @Test
    fun `should have a curve through all the points`() {
        // given
        val points = listOf(Vector2(0.0, 0.0), Vector2(1.0, 2.0), Vector2(3.0, 1.0))

        // when
        val open = curve(*points.toTypedArray(), steps = 4)
        val closed = curve(*points.toTypedArray(), closed = true, steps = 4)

        // then
        assert(open.size == 9 && closed.size == 12)
        points.forEach { point ->
            assert(open.any { (it - point).length < 1e-9 })
            assert(closed.any { (it - point).length < 1e-9 })
        }
    }

    @Test
    fun `should have a curve through points in space told one after another`() {
        // given
        val points = listOf(Vector3(0.0, 0.0, 1.0), Vector3(1.0, 2.0, 3.0), Vector3(3.0, 1.0, 0.0))

        // when
        val curve = curve(points[0], points[1], points[2], steps = 4)

        // then
        assert(curve == curve(points, steps = 4))
    }

    @Test
    fun `should tell what of a plate crosses and where`() {
        // given
        val outline = rectangle(2.0, 2.0).map { it + Vector2(5.5, 5.5) }
        fun hole(x: Double, y: Double, size: Double = 0.5) = rectangle(size, size).map { it + Vector2(x, y) }
        fun failure(outline: List<Vector2>, vararg holes: List<Vector2>, bevel: Double = 0.0) =
            assertFailsWith<IllegalArgumentException> { plate(outline, depth = 0.5, holes.toList(), bevel) }.message!!

        // when
        val out = failure(outline, hole(5.5, 5.5), hole(6.5, 5.5))
        val corner = failure(outline, rectangle(1.0, 1.0).map { val [x, y] = it; Vector2(6.5 + x - y, 6.5 + x + y) }.map { it - Vector2(0.3, 0.3) })
        val crossing = failure(outline, hole(5.4, 5.5), hole(5.7, 5.7))
        val within = failure(outline, hole(5.5, 5.5, size = 1.5), hole(5.6, 5.5))
        val bow = failure(listOf(Vector2(0.5, 0.5), Vector2(1.5, 1.5), Vector2(1.5, 0.5), Vector2(0.5, 1.7)))
        val beveled = failure(outline, hole(6.2, 5.5), bevel = 0.1)

        // then
        val told = "The outline of a plate and its holes cross themselves or each other"
        assert(out.startsWith("$told: holes[1] sticks out of the outline by 0.25, at (6.75, "))
        assert("holes[0] sticks out of the outline by " in corner)
        assert("holes[0] and holes[1] cross at (" in crossing)
        assert(within == "$told: holes[1] is within holes[0]")
        assert(bow.startsWith("$told: the outline crosses itself at (1."))
        assert(beveled.startsWith("$told, the bevel of 0.1 being taken away: holes[0] sticks out of the outline by 0.15, at (6.55, "))
    }

}
