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
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertFailsWith

class ShapesTest {

    @Test
    fun `should have all the points of a sphere as far from the middle as its radius`() {
        // when
        val sphere = sphere(radius = 2.0)

        // then
        assert(sphere.positions.all { abs(it.length - 2.0) < 1e-9 })
        assert(sphere.normals.all { abs(it.length - 1.0) < 1e-9 })
    }

    @Test
    fun `should have the triangles of a sphere of any size turned to the outside and leaving no hole`() {
        listOf(1e-6, 1.0, 1e6).forEach { radius ->
            // when
            val sphere = sphere(radius)

            // then
            assert(sphere.isClosed())
            assert(sphere.volume() isAbout 4.0 / 3 * PI * radius * radius * radius)
        }
    }

    @Test
    fun `should have closed shapes of the size told and turned to the outside`() {
        // given
        val shapes = mapOf(
            box(2.0, 3.0, 4.0) to 24.0,
            cylinder(radius = 2.0, height = 3.0) to PI * 4 * 3,
            cone(radius = 2.0, height = 3.0) to PI * 4,
            cone(radius = 2.0, height = 3.0, top = 1.0) to PI * (4 + 2 + 1),
            torus(radius = 3.0, thickness = 1.0) to 2 * PI * 3 * PI / 4,
            beam(Vector3(1.0, 2.0, 3.0), Vector3(1.0, 5.0, 7.0), thickness = 0.5) to 5 * 0.25,
            beam(Vector3.ZERO, Vector3(0.0, -2.0, 0.0), thickness = 0.5) to 2 * 0.25,
            lathe(Vector2(0.0, 0.0), Vector2(1.0, 0.0), Vector2(1.0, 1.0), Vector2(0.0, 1.0)) to PI,
            lathe(Vector2(0.0, -1.0), Vector2(1.0, 0.0), Vector2(0.0, 1.0), smooth = true) to PI * 2 / 3
        )

        // then
        shapes.forEach { (shape, volume) ->
            assert(shape.isClosed())
            assert(shape.volume() isAbout volume)
            assert(shape.isLitFromOutside())
        }
    }

    @Test
    fun `should have a beam from one point to another`() {
        // given
        val from = Vector3(1.0, 2.0, 3.0)
        val to = Vector3(-2.0, 0.0, 5.0)

        // when
        val beam = beam(from, to, thickness = 0.1)

        // then
        val atFrom = beam.positions.count { (it - from).length < 0.1 }
        val atTo = beam.positions.count { (it - to).length < 0.1 }
        assert(atFrom == 12)
        assert(atTo == 12)
    }

    @Test
    fun `should have several shapes as one`() {
        // given
        val shapes = List(3) { box(1.0, 1.0, 1.0).moved(Vector3(2.0 * it, 0.0, 0.0)) }

        // when
        val joined = shapes.joined()

        // then
        assert(joined.isClosed())
        assert(joined.volume() isAbout 3.0)
        assert(joined.positions.maxOf { it.x } == 4.5)
        assert((shapes[0] + shapes[1]).positions == shapes.take(2).joined().positions)
        assertFailsWith<IllegalArgumentException> { emptyList<Mesh>().joined() }
    }

    @Test
    fun `should stay turned to the outside when moved turned and scaled`() {
        // when
        val shape = cone(radius = 1.0, height = 2.0)
            .scaled(Vector3(3.0, 1.0, 0.5))
            .rotated(around(Vector3(1.0, 1.0, 0.0), degrees = 50.0))
            .moved(Vector3(5.0, 0.0, 0.0))

        // then
        assert(shape.isClosed())
        assert(shape.volume() isAbout PI * 2 / 3 * 1.5)
        assert(shape.isLitFromOutside())
    }

    @Test
    fun `should refuse shapes of no size`() {
        // when
        val failures = listOf(
            assertFailsWith<IllegalArgumentException> { box(1.0, 0.0, 1.0) },
            assertFailsWith<IllegalArgumentException> { cylinder(radius = -1.0, height = 1.0) },
            assertFailsWith<IllegalArgumentException> { cone(radius = 1.0, height = 1.0, top = -1.0) },
            assertFailsWith<IllegalArgumentException> { torus(radius = 1.0, thickness = Double.NaN) },
            assertFailsWith<IllegalArgumentException> { beam(Vector3.UNIT_X, Vector3.UNIT_X, thickness = 1.0) },
            assertFailsWith<IllegalArgumentException> { lathe(Vector2(1.0, 0.0)) },
            assertFailsWith<IllegalArgumentException> { lathe(Vector2(-1.0, 0.0), Vector2(1.0, 0.0)) },
            assertFailsWith<IllegalArgumentException> { box(1.0, 1.0, 1.0).scaled(Vector3(1.0, 0.0, 1.0)) },
            assertFailsWith<IllegalArgumentException> { around(Vector3.ZERO, degrees = 1.0) }
        )

        // then
        assert(failures.all { it.message != null })
    }

    @Test
    fun `should refuse a sphere of no size`() {
        listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY).forEach {
            // when
            val failure = assertFailsWith<IllegalArgumentException> { sphere(radius = it) }

            // then
            assert("radius" in failure.message!!)
        }
    }

    @Test
    fun `should refuse a mesh which cannot be rendered`() {
        // given
        val corners = listOf(Vector3.ZERO, Vector3.UNIT_X, Vector3.UNIT_Y)
        val normals = List(3) { Vector3.UNIT_Z }

        // when
        val failures = listOf(
            assertFailsWith<IllegalArgumentException> { Mesh(corners, normals.drop(1), listOf(0, 1, 2)) },
            assertFailsWith<IllegalArgumentException> { Mesh(corners, normals, listOf(0, 1)) },
            assertFailsWith<IllegalArgumentException> { Mesh(corners, normals, emptyList()) },
            assertFailsWith<IllegalArgumentException> { Mesh(corners, normals, listOf(0, 1, 3)) },
            assertFailsWith<IllegalArgumentException> { Mesh(corners.map { it / 0.0 }, normals, listOf(0, 1, 2)) }
        )

        // then
        assert(failures.map { it.message } == listOf(
            "There are 3 positions, but 2 normals",
            "The number of indices is not one of triangles: 2",
            "The number of indices is not one of triangles: 0",
            "An index is not one of the 3 positions",
            "A position is not finite"
        ))
    }

    @Test
    fun `should have as many sides as told`() {
        // given
        val shapes = listOf(
            sphere(1.0, sides = 8), cylinder(1.0, 1.0, sides = 8), cone(1.0, 1.0, sides = 8), torus(1.0, 0.2, sides = 8),
            lathe(Vector2(0.0, 0.0), Vector2(1.0, 0.0), Vector2(0.0, 1.0), sides = 8)
        )

        // then
        shapes.forEach { shape ->
            assert(shape.isClosed())
            assert(shape.isLitFromOutside())
            assert(shape.positions.size < 1000)
        }
        assert(abs(cylinder(1.0, 1.0, sides = 256).volume() / PI - 1) < 1e-3)
        assertFailsWith<IllegalArgumentException> { cylinder(1.0, 1.0, sides = 2) }
    }

    @Test
    fun `should warn about a shape turned inside out or with its normals the other way`() {
        // given
        val box = box(1.0, 1.0, 1.0)
        val scene = scene {
            part("fine", box)
            part("open", lathe(Vector2(1.0, 0.0), Vector2(1.0, 1.0)))
            part("inside out", Mesh(box.positions, box.normals.map { -it }, box.indices.reversed()))
            part("astray", Mesh(box.positions, box.normals.map { -it }, box.indices))
            part("another", Mesh(box.positions, box.normals.map { -it }, box.indices))
            part("on purpose", Mesh(box.positions, box.normals.map { -it }, box.indices)) { material = ShaderMaterial("", doubleSided = true) }
            part("mirrored", Mesh(box.positions, box.normals.map { -it }, box.indices)) {
                material = ShaderMaterial("", vertex = "material.worldPosition.y *= -1.0;")
            }
        }

        // when
        val warnings = scene.warnings()

        // then
        assert(warnings.size == 2)
        assert("inside out" in warnings[0] && warnings[0].endsWith("of: 'inside out'"))
        assert("normals" in warnings[1] && warnings[1].endsWith("of: 'astray', 'another'"))
    }

    @Test
    fun `should have a cylinder along any axis`() {
        listOf(Vector3.UNIT_X, Vector3.UNIT_Z, -Vector3.UNIT_Y, Vector3(3.0, 4.0, 0.0)).forEach { axis ->
            // when
            val cylinder = cylinder(radius = 0.5, height = 4.0, axis = axis)

            // then
            assert(cylinder.isClosed())
            assert(cylinder.isLitFromOutside())
            assert(cylinder.volume() isAbout PI)
            val along = cylinder.positions.map { it dot axis.normalized }
            assert(abs(along.max() - 2.0) < 1e-9 && abs(along.min() + 2.0) < 1e-9)
        }
        assertFailsWith<IllegalArgumentException> { cylinder(1.0, 1.0, axis = Vector3.ZERO) }
    }

    @Test
    fun `should mirror a shape leaving its outside the outside`() {
        // given
        val shape = cone(radius = 0.5, height = 1.0).moved(Vector3(1.0, 2.0, 3.0))

        // when
        val mirrored = shape.mirrored(Vector3.UNIT_Z)
        val both = shape + mirrored
        val slanted = shape.mirrored(Vector3(2.0, 2.0, 0.0))

        // then
        assert(mirrored.isClosed() && mirrored.isLitFromOutside())
        assert(slanted.isClosed() && slanted.isLitFromOutside())
        assert(abs(mirrored.volume() - shape.volume()) < 1e-9)
        assert(mirrored.positions.zip(shape.positions).all { [a, b] -> a.x == b.x && a.y == b.y && a.z == -b.z })
        assert(both.positions.maxOf { it.z } == -both.positions.minOf { it.z })
        // x and y change places
        assert((slanted.positions[0] - shape.positions[0].let { Vector3(-it.y, -it.x, it.z) }).length < 1e-9)
        assertFailsWith<IllegalArgumentException> { shape.mirrored(Vector3.ZERO) }
    }

}
