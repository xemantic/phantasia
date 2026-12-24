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
import org.openrndr.shape.Shape
import org.openrndr.shape.triangulate
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * A flat plate cut out along an [outline], facing the viewer, its middle being at `z = 0`: see [Mesh.lying] for one lying flat.
 *
 * The outline may be of any shape not crossing itself, told in either direction, and so may each of the [holes],
 * all of them being within the outline, and none touching another one.
 *
 * @param bevel how much of the edges, also the ones of the holes, is taken away at the front and at the back, which makes them catch the light.
 * @throws IllegalArgumentException if the outline and the holes, wider by the [bevel], cross themselves or each other.
 */
public fun plate(
    outline: List<Vector2>,
    depth: Double,
    holes: List<List<Vector2>> = emptyList(),
    bevel: Double = 0.0
): Mesh {
    requirePositive("plate", "depth" to depth)
    require(bevel >= 0 && bevel <= depth / 2) { "The bevel of a plate is not from 0 to half of its depth: $bevel" }
    // what is outside of a hole is the plate, so it is told the other way round
    val edges = listOf(outline.turning(1)) + holes.map { it.turning(-1) }
    val rims = if (bevel == 0.0) edges else edges.map { edge -> edge.indices.map { edge.inset(it, bevel) } }
    val points = rims.flatten()
    val face = triangulate(rims, FillRule.ODD)
    // lines crossing each other have no triangles of their own, but wrong ones
    val area = rims.sumOf { it.area }
    val covered = face.chunked(3).sumOf { corners -> corners.map(points::get).area }
    require(rims.first().area > 0 && rims.drop(1).all { it.area < 0 } && abs(covered - area) <= area * 1e-6) {
        "The outline of a plate and its holes cross themselves or each other" +
                (if (bevel > 0) ", the bevel of $bevel being taken away" else "") +
                crossing(rims)?.let { ": $it" }.orEmpty()
    }

    val positions = mutableListOf<Vector3>()
    val normals = mutableListOf<Vector3>()
    val indices = mutableListOf<Int>()

    listOf(1.0, -1.0).forEach { side ->
        val first = positions.size
        points.forEach {
            positions += Vector3(it.x, it.y, side * depth / 2)
            normals += Vector3.UNIT_Z * side
        }
        (if (side > 0) face else face.reversed()).mapTo(indices) { first + it }
    }

    fun strip(edge: List<Vector2>, low: List<Vector2>, bottom: Double, high: List<Vector2>, top: Double, facing: Double) {
        // away from the plate
        val sides = edge.indices.map { index ->
            val [x, y] = -(edge[(index + 1) % edge.size] - edge[index]).normalized.left
            Vector3(x, y, facing).normalized
        }
        edge.indices.forEach { index ->
            val next = (index + 1) % edge.size
            val first = positions.size
            fun vertex(at: Vector2, z: Double, normal: Vector3) {
                positions += Vector3(at.x, at.y, z)
                normals += normal
            }
            val from = smoothly(sides[index], sides[(index + edge.size - 1) % edge.size])
            val to = smoothly(sides[index], sides[next])
            vertex(low[index], bottom, from)
            vertex(low[next], bottom, to)
            vertex(high[next], top, to)
            vertex(high[index], top, from)
            listOf(0, 1, 2, 0, 2, 3).mapTo(indices) { first + it }
        }
    }

    val straight = depth / 2 - bevel
    edges.zip(rims).forEach { [edge, rim] ->
        if (straight > 0) strip(edge, edge, -straight, edge, straight, facing = 0.0)
        if (bevel > 0) {
            strip(edge, edge, straight, rim, depth / 2, facing = 1.0)
            strip(edge, rim, -depth / 2, edge, -straight, facing = -1.0)
        }
    }
    return Mesh(positions, normals, indices)
}

/** A plate cut out along the [outline] around the middle, with a round hole of the radius [hole] there, like a cog on its axis. */
public fun plate(outline: List<Vector2>, depth: Double, hole: Double, bevel: Double = 0.0): Mesh =
    plate(outline, depth, listOf(circle(hole)), bevel)

/**
 * A plate cut out along a `Shape` of `org.openrndr.shape`, which can have holes, several separate pieces, and curves,
 * e.g. the `union`, or the `difference`, of outlines, see [shape].
 */
public fun plate(shape: Shape, depth: Double, bevel: Double = 0.0): Mesh {
    val contours = shape.closedContours.filter { it.segments.isNotEmpty() }.map { contour ->
        contour.segments.flatMap { segment ->
            if (segment.linear) listOf(segment.start) else List(CURVE_STEPS) { segment.position(it.toDouble() / CURVE_STEPS) }
        }.turning(1)
    }
    require(contours.isNotEmpty()) { "The shape of a plate has no closed contour" }
    fun around(contour: List<Vector2>) = contours.filter { it !== contour && it.surrounds(contour) }
    // what is within an even number of others is a piece, and the rest are holes of the ones right around them
    val [pieces, holes] = contours.partition { around(it).size % 2 == 0 }
    return pieces.map { piece ->
        val depthOfPiece = around(piece).size
        plate(piece, depth, holes.filter { piece.surrounds(it) && around(it).size == depthOfPiece + 1 }, bevel)
    }.joined()
}

private const val CURVE_STEPS = 12

/** Contours never cross, so one is around another one when it is around the middle of a side of it. */
private fun List<Vector2>.surrounds(other: List<Vector2>): Boolean = surrounds((other[0] + other[1]) / 2.0)

private fun List<Vector2>.surrounds(point: Vector2): Boolean = indices.count { index ->
    val [from, to] = side(index)
    (from.y > point.y) != (to.y > point.y) && point.x < from.x + (to.x - from.x) * (point.y - from.y) / (to.y - from.y)
} % 2 == 1

private fun List<Vector2>.side(index: Int): Pair<Vector2, Vector2> = this[index] to this[(index + 1) % size]

/** What crosses, and where, of the outline, being the first of the [rims], and the holes, `null` when it is not found. */
private fun crossing(rims: List<List<Vector2>>): String? {
    val outline = rims.first()
    val holes = rims.drop(1)
    val size = outline.maxOf { (it - outline[0]).length }
    // some 4 digits are enough to find the place
    val digits = 10.0.pow((4 - floor(log10(size))).coerceIn(0.0, 12.0))
    fun Double.short() = (this * digits).roundToLong() / digits
    fun Vector2.short() = "(${x.short()}, ${y.short()})"

    crossing(outline, outline)?.let { return "the outline crosses itself at ${it.short()}" }
    holes.forEachIndexed { index, hole ->
        crossing(hole, hole)?.let { return "holes[$index] crosses itself at ${it.short()}" }
        val [point, distance] = hole.filterNot { outline.surrounds(it) }.map { it to outline.distance(it) }.maxByOrNull { it.second } ?: (null to 0.0)
        if (point != null && distance > size * 1e-9) return "holes[$index] sticks out of the outline by ${distance.short()}, at ${point.short()}"
        crossing(outline, hole)?.let { return "holes[$index] sticks out of the outline at ${it.short()}" }
    }
    holes.forEachIndexed { index, hole ->
        holes.take(index).forEachIndexed { other, earlier ->
            crossing(earlier, hole)?.let { return "holes[$other] and holes[$index] cross at ${it.short()}" }
            if (earlier.surrounds(hole)) return "holes[$index] is within holes[$other]"
            if (hole.surrounds(earlier)) return "holes[$other] is within holes[$index]"
        }
    }
    return null
}

/** The first point where a side of the [one] crosses a side of the [other], which can be the same outline. */
private fun crossing(one: List<Vector2>, other: List<Vector2>): Vector2? {
    fun cross(a: Vector2, b: Vector2) = a.x * b.y - a.y * b.x
    one.indices.forEach { first ->
        val [a, b] = one.side(first)
        other.indices.forEach { second ->
            val [c, d] = other.side(second)
            val along = cross(b - a, d - c)
            val here = cross(c - a, d - c) / along
            val there = cross(c - a, b - a) / along
            // neither parallel, nor only touching, like the sides next to each other
            if (along != 0.0 && here > 1e-9 && here < 1 - 1e-9 && there > 1e-9 && there < 1 - 1e-9) return a + (b - a) * here
        }
    }
    return null
}

private fun List<Vector2>.distance(point: Vector2): Double = indices.minOf { index ->
    val [from, to] = side(index)
    val way = to - from
    val part = ((point - from) dot way) / (way dot way)
    (from + way * part.coerceIn(0.0, 1.0) - point).length
}

/** What faced the viewer now looks up, like a sign laid on the ground, its top being away from the viewer. */
public fun Mesh.lying(): Mesh {
    // not by a rotation, so that what is flat stays exactly so
    fun Vector3.laid() = Vector3(x, z, -y)
    return Mesh(positions.map { it.laid() }, normals.map { it.laid() }, indices)
}
