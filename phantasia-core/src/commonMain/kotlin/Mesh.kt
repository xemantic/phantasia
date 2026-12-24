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
 * A shape: a surface of triangles, three of the [indices] each, counterclockwise when seen from the outside.
 *
 * It is around its own middle, and of no material: a [Part] of a scene tells where it is, and what it is made of.
 *
 * @property normals the direction the surface faces at each of the [positions], of the length of 1.
 */
public class Mesh(
    public val positions: List<Vector3>,
    public val normals: List<Vector3>,
    public val indices: List<Int>
) {

    // a renderer might end the whole process on a broken one
    init {
        require(positions.size == normals.size) { "There are ${positions.size} positions, but ${normals.size} normals" }
        require(indices.isNotEmpty() && indices.size % 3 == 0) { "The number of indices is not one of triangles: ${indices.size}" }
        require(indices.all { it in positions.indices }) { "An index is not one of the ${positions.size} positions" }
        require(positions.all { it.isFinite }) { "A position is not finite" }
        require(normals.all { it.isFinite }) { "A normal is not finite" }
    }

    /** What is probably wrong with it, `null` when nothing is. */
    internal fun problem(): String? {
        val middle = positions.fold(Vector3.ZERO, Vector3::plus) / positions.size.toDouble()
        var area = 0.0
        var astray = 0.0 // the area whose normals point to where it is not seen from
        var volume = 0.0
        var open = Vector3.ZERO // of a closed surface the areas add up to nothing
        for (index in indices.indices step 3) {
            val [a, b, c] = List(3) { indices[index + it] }
            val outside = (positions[b] - positions[a]) cross (positions[c] - positions[a])
            area += outside.length
            if (outside dot (normals[a] + normals[b] + normals[c]) < 0) astray += outside.length
            volume += (positions[a] - middle) dot outside
            open += outside
        }
        return when {
            astray > area / 2 -> "Shapes with normals pointing to the other side than their triangles are seen from, so lit wrongly"
            open.length < area * 0.01 && volume < 0 ->
                "Shapes turned inside out, as the indices of a triangle go counterclockwise seen from the outside"
            else -> null
        }
    }

}

/** Shapes as a single one, e.g. to be of one part. */
public fun Iterable<Mesh>.joined(): Mesh {
    val shapes = toList()
    require(shapes.isNotEmpty()) { "There are no shapes to be joined" }
    val starts = shapes.runningFold(0) { start, shape -> start + shape.positions.size }
    return Mesh(
        shapes.flatMap { it.positions },
        shapes.flatMap { it.normals },
        shapes.flatMapIndexed { index, shape -> shape.indices.map { it + starts[index] } }
    )
}

public operator fun Mesh.plus(other: Mesh): Mesh = listOf(this, other).joined()

/** The shape with its middle elsewhere, e.g. to be [joined] with others. */
public fun Mesh.moved(by: Vector3): Mesh = Mesh(positions.map { it + by }, normals, indices)

/** The shape turned, see [around]. */
public fun Mesh.rotated(rotation: Quaternion): Mesh =
    rotation.normalized.let { turn -> Mesh(positions.map { turn * it }, normals.map { turn * it }, indices) }

/**
 * The shape as seen in a mirror at `0, 0, 0`, facing along the [axis], e.g. the left side of something made of its right one:
 * `side + side.mirrored(Vector3.UNIT_X)`. Letters are mirrored as well, so turn them instead.
 */
public fun Mesh.mirrored(axis: Vector3): Mesh {
    requireDirection("axis of a mirror", axis)
    val across = axis.normalized
    fun Vector3.reflected() = this - across * (2 * (this dot across))
    // what went counterclockwise goes clockwise in a mirror
    return Mesh(positions.map { it.reflected() }, normals.map { it.reflected() }, indices.chunked(3).flatMap { [a, b, c] -> listOf(a, c, b) })
}

/** The shape stretched along each axis. */
public fun Mesh.scaled(scale: Vector3): Mesh {
    require(scale.isPositive) { "The scale is not positive: $scale" }
    return Mesh(
        positions.map { it.times(scale) },
        normals.map { Vector3(it.x / scale.x, it.y / scale.y, it.z / scale.z).normalized },
        indices
    )
}

internal val Vector3.isPositive: Boolean get() = isFinite && x > 0 && y > 0 && z > 0

internal val Vector3.isFinite: Boolean get() = x.isFinite() && y.isFinite() && z.isFinite()

/**
 * A surface stretched over a grid of points, each given with its normal by [at].
 * The last row, and the last column, is the first one once more where the surface is closed.
 */
internal fun surface(
    rows: Int,
    columns: Int,
    at: (row: Int, column: Int) -> Pair<Vector3, Vector3>
): Mesh {
    val points = List((rows + 1) * (columns + 1)) { at(it / (columns + 1), it % (columns + 1)) }
    val indices = mutableListOf<Int>()
    fun triangle(first: Int, second: Int, third: Int) {
        // many points are one, like the ones of the pole of a sphere: no triangle is there
        val [a, b, c] = listOf(first, second, third).map { points[it].first }
        // not told by ==, to which 0.0 and -0.0 are not the same
        if ((b - a).length == 0.0 || (c - b).length == 0.0 || (a - c).length == 0.0) return
        val outside = (b - a) cross (c - a)
        val seen = outside dot (points[first].second + points[second].second + points[third].second) > 0
        indices += if (seen) listOf(first, second, third) else listOf(first, third, second)
    }
    for (row in 0..<rows) {
        for (column in 0..<columns) {
            val here = row * (columns + 1) + column
            val next = here + columns + 1
            triangle(here, next, here + 1)
            triangle(next, next + 1, here + 1)
        }
    }
    return Mesh(points.map { it.first }, points.map { it.second }, indices)
}
