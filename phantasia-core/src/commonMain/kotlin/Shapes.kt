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

import org.openrndr.math.Vector2
import org.openrndr.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** A ball, of so many flat [sides] around: more of them for one filling the picture, fewer for one of hundreds. */
public fun sphere(radius: Double, sides: Int = SIDES): Mesh {
    require(radius > 0 && radius.isFinite()) { "The radius of a sphere is not positive: $radius" }
    requireSides("sphere", sides)
    val rows = maxOf(sides * 3 / 4, 2)
    val columns = sides
    return surface(rows, columns) { row, column ->
        val around = 2 * PI * (column % columns) / columns
        val down = PI * row / rows
        val normal = when (row) {
            // all the points of a pole are exactly one
            0 -> Vector3.UNIT_Y
            rows -> -Vector3.UNIT_Y
            else -> Vector3(sin(down) * cos(around), cos(down), sin(down) * sin(around))
        }
        normal * radius to normal
    }
}

/** A box with its sides along the axes. */
public fun box(width: Double, height: Double, depth: Double): Mesh {
    requirePositive("box", "width" to width, "height" to height, "depth" to depth)
    val half = Vector3(width / 2, height / 2, depth / 2)
    val axes = listOf(Vector3.UNIT_X, Vector3.UNIT_Y, Vector3.UNIT_Z)
    return axes.indices.flatMap { index ->
        val [normal, right, up] = List(3) { axes[(index + it) % 3] }
        listOf(1.0, -1.0).map { side ->
            // seen from the other side, right is left
            val corners = listOf(-1.0 to -1.0, 1.0 to -1.0, 1.0 to 1.0, -1.0 to 1.0).map { [x, y] ->
                (normal * side + right * x * side + up * y).times(half)
            }
            Mesh(corners, List(4) { normal * side }, listOf(0, 1, 2, 0, 2, 3))
        }
    }.joined()
}

/** Standing upright, or lying along another [axis], of so many flat [sides] around, which the light rounds. */
public fun cylinder(radius: Double, height: Double, sides: Int = SIDES, axis: Vector3 = Vector3.UNIT_Y): Mesh {
    requirePositive("cylinder", "radius" to radius, "height" to height)
    requireDirection("axis of a cylinder", axis)
    val upright = cone(radius, height, top = radius, sides = sides)
    return if (axis == Vector3.UNIT_Y) upright else upright.along(axis.normalized)
}

/** Standing upright, on the [radius], with a tip, or cut off where its radius is [top]. */
public fun cone(radius: Double, height: Double, top: Double = 0.0, sides: Int = SIDES): Mesh {
    requirePositive("cone", "radius" to radius, "height" to height)
    require(top >= 0 && top.isFinite()) { "The top of a cone is negative, or not finite: $top" }
    return lathe(
        Vector2(0.0, -height / 2), Vector2(radius, -height / 2),
        *(if (top > 0) arrayOf(Vector2(top, height / 2)) else emptyArray()),
        Vector2(0.0, height / 2),
        sides = sides
    )
}

/** A ring lying flat, the [radius] being the one of the middle of what is as thick as the [thickness]. */
public fun torus(radius: Double, thickness: Double, sides: Int = SIDES): Mesh {
    requirePositive("torus", "radius" to radius, "thickness" to thickness)
    require(thickness <= 2 * radius) { "The thickness of a torus leaves no hole of the radius $radius: $thickness" }
    requireSides("torus", sides)
    val rows = 32
    return surface(rows, sides) { row, column ->
        val along = 2 * PI * (column % sides) / sides
        val around = 2 * PI * (row % rows) / rows
        val outside = Vector3(cos(along), 0.0, sin(along))
        val normal = outside * cos(around) + Vector3.UNIT_Y * sin(around)
        outside * radius + normal * (thickness / 2) to normal
    }
}

/** A square beam [from] a point [to] another one, so its middle is not the one of the part. */
public fun beam(from: Vector3, to: Vector3, thickness: Double): Mesh {
    val length = (to - from).length
    require(length > 0 && length.isFinite()) { "The beam is of no length: from $from to $to" }
    requirePositive("beam", "thickness" to thickness)
    return box(thickness, length, thickness).along((to - from).normalized).moved((from + to) * 0.5)
}

/** What was upright goes along the direction [up], of the length of 1. */
private fun Mesh.along(up: Vector3): Mesh {
    // what is upright has its sides along the axes
    val right = (if (abs(up.y) > 0.999) Vector3.UNIT_X else Vector3.UNIT_Y cross up).let { (it - up * (it dot up)).normalized }
    val front = right cross up
    fun turned(vector: Vector3) = right * vector.x + up * vector.y + front * vector.z
    return Mesh(positions.map(::turned), normals.map(::turned), indices)
}

/**
 * What is turned on a lathe, like a vase, or a chess piece.
 *
 * @param profile its outline, `x` being the distance from the upright axis, and `y` the height.
 *   It is closed when the outline starts and ends at the axis, or where it started.
 * @param smooth whether the edges between the points of the profile are rounded by the light.
 * @param sides how many flat sides it has around, which the light rounds, but not its edge: some 256 for what fills the picture.
 */
public fun lathe(vararg profile: Vector2, smooth: Boolean = false, sides: Int = SIDES): Mesh {
    requireSides("lathe", sides)
    require(profile.size > 1) { "The profile is not of at least 2 points: ${profile.size}" }
    require(profile.all { it.x >= 0 && it.x.isFinite() && it.y.isFinite() }) { "A point of the profile is not finite, or on the other side of the axis" }
    val sections = profile.toList().zipWithNext().filter { [a, b] -> a != b }
    require(sections.any { [a, b] -> a.x > 0 || b.x > 0 }) { "The profile is only on the axis" }
    // of the volume times 3 / PI: going down along the outside is as good as going up
    val upwards = sections.sumOf { [a, b] -> (a.x * a.x + a.x * b.x + b.x * b.x) * (b.y - a.y) } >= 0
    val ordered = if (upwards) sections else sections.map { [a, b] -> b to a }.reversed()
    val facing = ordered.map { [a, b] -> Vector2(b.y - a.y, a.x - b.x).normalized }
    val closed = ordered.first().first == ordered.last().second
    // seen from the axis, the other side of it goes on
    fun rounded(point: Vector2, index: Int, other: Int): Vector2 {
        val beside = facing.getOrNull(if (closed) other.mod(facing.size) else other)
        val sum = facing[index] + (beside ?: Vector2.ZERO)
        val normal = if (point.x == 0.0) Vector2(0.0, sum.y) else sum
        // a fold back has no direction in the middle
        return if (normal.length < 1e-9) facing[index] else normal.normalized
    }
    return ordered.mapIndexedNotNull { index, [a, b] ->
        if (a.x == 0.0 && b.x == 0.0) return@mapIndexedNotNull null
        val normals = if (smooth) rounded(a, index, index - 1) to rounded(b, index, index + 1) else facing[index] to facing[index]
        surface(1, sides) { row, column ->
            val around = 2 * PI * (column % sides) / sides
            fun turned(point: Vector2) = Vector3(point.x * cos(around), point.y, point.x * sin(around))
            if (row == 0) turned(a) to turned(normals.first) else turned(b) to turned(normals.second)
        }
    }.joined()
}

private const val SIDES = 64

internal fun requireSides(shape: String, sides: Int) = require(sides in 3..4096) { "The sides of a $shape are not from 3 to 4096: $sides" }

internal fun requireDirection(name: String, direction: Vector3) =
    require(direction.isFinite && direction.length > 0) { "The $name has no direction: $direction" }

internal fun requirePositive(shape: String, vararg sizes: Pair<String, Double>) = sizes.forEach { [name, size] ->
    require(size > 0 && size.isFinite()) { "The $name of a $shape is not positive: $size" }
}
