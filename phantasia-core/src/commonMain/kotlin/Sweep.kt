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
import org.openrndr.shape.FillRule
import org.openrndr.shape.triangulate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * What an outline leaves behind when it goes along a [path], like a rail, a frame, or a strap.
 *
 * @param section the outline, seen by whoever goes along the path: its `x` is to the right, and its `y` towards [up].
 * @param closed whether the path returns to its first point, which is not repeated at the end. The ends are flat otherwise.
 * @param up a direction the path never goes in.
 * @param scale how many times wider, and higher, the section is at a part of the length of the path from 0 to 1.
 */
public fun sweep(
    section: List<Vector2>,
    path: List<Vector3>,
    closed: Boolean = false,
    up: Vector3 = Vector3.UNIT_Y,
    scale: (part: Double) -> Vector2 = { Vector2.ONE }
): Mesh {
    val outline = section.turning(1)
    val line = path.checked(closed)
    val parts = line.parts(closed)
    val rings = line.indices.map { index ->
        val ahead = line.ahead(index, closed)
        val across = ahead cross up
        require(across.length > up.length * 1e-6) { "The path of a sweep goes in the direction told to be up, at ${line[index]}: tell another one" }
        val right = across.normalized
        val high = right cross ahead
        val factor = scale(parts[index])
        require(factor.x > 0 && factor.y > 0 && factor.x.isFinite() && factor.y.isFinite()) { "The scale of a sweep is not positive: $factor" }
        outline.map { line[index] + right * (it.x * factor.x) + high * (it.y * factor.y) }
    }
    fun ring(index: Int) = rings[if (closed) index.mod(rings.size) else index.coerceIn(rings.indices)]
    // for each ring, and each side of the section: away from what is within
    val facing = rings.indices.map { index ->
        outline.indices.map { corner ->
            val next = (corner + 1) % outline.size
            val along = (ring(index + 1)[corner] - ring(index - 1)[corner]) + (ring(index + 1)[next] - ring(index - 1)[next])
            (along cross (rings[index][next] - rings[index][corner])).normalized
        }
    }
    val sides = outline.indices.map { corner ->
        val next = (corner + 1) % outline.size
        surface(rows = if (closed) rings.size else rings.lastIndex, columns = 1) { row, column ->
            val index = row % rings.size
            val own = facing[index][corner]
            val other = facing[index][if (column == 0) (corner + outline.size - 1) % outline.size else next]
            rings[index][if (column == 0) corner else next] to smoothly(own, other)
        }
    }
    if (closed) return sides.joined()
    val face = triangulate(listOf(outline), FillRule.ODD)
    fun end(ring: List<Vector3>, normal: Vector3, indices: List<Int>) = Mesh(ring, List(ring.size) { normal }, indices)
    return (sides + end(rings.first(), -line.ahead(0, false), face) +
            end(rings.last(), line.ahead(line.lastIndex, false), face.reversed())).joined()
}

/**
 * A round wire along the [path], like a cable, a handle, or a branch, round also at its ends.
 *
 * @param closed whether the path returns to its first point, which is not repeated at the end.
 * @param sides how many flat sides it has around.
 * @param thickness of it at a part of its length from 0 to 1.
 */
public fun wire(path: List<Vector3>, closed: Boolean = false, sides: Int = 20, thickness: (part: Double) -> Double): Mesh {
    requireSides("wire", sides)
    val line = path.checked(closed)
    val parts = line.parts(closed)
    val radii = parts.map { thickness(it) / 2 }
    require(radii.all { it > 0 && it.isFinite() }) { "The thickness of a wire is not positive everywhere" }
    val ahead = line.indices.map { line.ahead(it, closed) }
    fun Vector3.across(direction: Vector3) = (this - direction * (this dot direction)).normalized
    // each side goes on in the direction it had before, so that the wire is not twisted, whichever way it goes
    val start = listOf(Vector3.UNIT_X, Vector3.UNIT_Y, Vector3.UNIT_Z).minBy { abs(it dot ahead[0]) }.across(ahead[0])
    val right = ahead.drop(1).runningFold(start) { side, direction -> side.across(direction) }
    // the angle by which it does not meet its beginning is shared by all of it
    val twist = if (!closed) 0.0 else right.last().across(ahead[0]).let { atan2((it cross start) dot ahead[0], it dot start) }
    val caps = if (closed) 0 else 6
    val last = if (closed) line.size else line.lastIndex
    return surface(rows = last + 2 * caps, columns = sides) { row, column ->
        val index = (row - caps).coerceIn(0, last) % line.size
        val around = 2 * PI * (column % sides) / sides + twist * index / line.size
        val outwards = right[index] * cos(around) + (ahead[index] cross right[index]) * sin(around)
        // over the round end, from its tip to where the wire begins, and the same way back
        val over = when {
            row < caps -> -PI / 2 * (caps - row) / caps
            row > last + caps -> PI / 2 * (row - last - caps) / caps
            else -> 0.0
        }
        val normal = when (row) {
            // all the points of a tip are exactly one
            0 if (!closed) -> -ahead[index]
            last + 2 * caps if (!closed) -> ahead[index]
            else -> outwards * cos(over) + ahead[index] * sin(over)
        }
        line[index] + normal * radii[index] to normal
    }
}

/** A round wire along the [path], of the same [thickness] everywhere. */
public fun wire(path: List<Vector3>, thickness: Double, closed: Boolean = false, sides: Int = 20): Mesh =
    wire(path, closed, sides) { thickness }

private fun List<Vector3>.checked(closed: Boolean): List<Vector3> {
    require(all { it.isFinite }) { "A point of the path is not finite" }
    val line = filterIndexed { index, it -> index == 0 || (it - this[index - 1]).length > 0 }
    require(line.size > if (closed) 2 else 1) { "The path is not of at least ${if (closed) 3 else 2} different points" }
    return line
}

/** The direction at a point, between the ones before and after it. */
private fun List<Vector3>.ahead(index: Int, closed: Boolean): Vector3 {
    fun at(index: Int) = this[if (closed) index.mod(size) else index.coerceIn(indices)]
    val direction = (at(index + 1) - at(index)).unit + (at(index) - at(index - 1)).unit
    require(direction.length > 1e-6) { "The path turns back at ${this[index]}" }
    return direction.normalized
}

private val Vector3.unit: Vector3 get() = if (length == 0.0) this else normalized

/** Which part of the length of the path is before each point. */
private fun List<Vector3>.parts(closed: Boolean): List<Double> {
    val lengths = zipWithNext { a, b -> (b - a).length }.runningFold(0.0, Double::plus)
    val whole = lengths.last() + if (closed) (first() - last()).length else 0.0
    return lengths.map { it / whole }
}
