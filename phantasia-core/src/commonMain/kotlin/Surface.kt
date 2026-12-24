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

import org.openrndr.math.Vector3

/**
 * A bent sheet, like a roof, a sail, a fender, or a leaf, as thick as the [thickness], half of it on each side of the points given by [at].
 *
 * ```kotlin
 * surface(32, 1, thickness = 0.05) { u, v -> // half of a pipe
 *     Vector3(cos(PI * u), sin(PI * u), 4 * v)
 * }
 * ```
 * Where it returns to where it started, being the same at `u`, or at `v`, of 0 and 1, it has no edge there.
 * Its whole edge can also come together in a point, like the tip of a tent. The light rounds all of it, but its edges.
 *
 * @param nu into how many flat pieces it is divided along `u`: 1 is enough where it is straight.
 * @param nv the same along `v`.
 * @param at the point of the middle of the sheet, `u` and `v` being from 0 to 1, and never beyond.
 * @throws IllegalArgumentException if it is not a surface, like when all the points are in a line.
 */
public fun surface(nu: Int, nv: Int, thickness: Double, at: (u: Double, v: Double) -> Vector3): Mesh {
    listOf("nu" to nu, "nv" to nv).forEach { [name, pieces] ->
        require(pieces in 1..4096) { "The $name of a surface is not from 1 to 4096: $pieces" }
    }
    requirePositive("surface", "thickness" to thickness)
    fun point(u: Double, v: Double) = at(u, v).also { require(it.isFinite) { "A point of a surface is not finite: $it at u = $u, v = $v" } }

    val middle = List(nu + 1) { row -> List(nv + 1) { column -> point(row.toDouble() / nu, column.toDouble() / nv) } }
    val size = middle.flatten().let { points -> points.maxOf { (it - points[0]).length } }
    val near = size * 1e-9
    val closedAlongU = middle.first().zip(middle.last()).all { [a, b] -> (a - b).length <= near } && nu > 1
    val closedAlongV = middle.all { (it.first() - it.last()).length <= near } && nv > 1

    // never beyond the edges, where there might be nothing, but around the place where it is closed
    fun slope(position: Double, closed: Boolean, at: (Double) -> Vector3): Vector3 {
        val before = position - STEP
        val after = position + STEP
        return if (closed && before < 0) (at(STEP) - at(0.0)) + (at(1.0) - at(1 - STEP))
        else if (closed && after > 1) slope(0.0, closed, at)
        else (at(after.coerceAtMost(1.0)) - at(before.coerceAtLeast(0.0))) * (if (before < 0 || after > 1) 2.0 else 1.0)
    }
    fun facing(u: Double, v: Double): Vector3? {
        val alongU = slope(u, closedAlongU) { point(it, v) }
        val alongV = slope(v, closedAlongV) { point(u, it) }
        val across = alongU cross alongV
        // of no length also where one of them is zero, or both have the same direction
        return if (across.length <= alongU.length * alongV.length * 1e-6 || across.length == 0.0) null else across.normalized
    }
    // where many points are one there is no direction, but right beside it there is
    fun inward(position: Double) = position + (0.5 - position) * 0.002
    fun normal(u: Double, v: Double): Vector3 = requireNotNull(facing(u, v) ?: facing(inward(u), inward(v))) {
        "The points of a surface are in a line, or at the same place, at u = $u, v = $v"
    }

    val normals = List(nu + 1) { row -> MutableList(nv + 1) { column -> normal(row.toDouble() / nu, column.toDouble() / nv) } }
    // an edge which is a single point faces a single direction, or there would be a hole
    fun gather(edge: List<Pair<Int, Int>>) {
        val first = edge.first().let { [row, column] -> middle[row][column] }
        if (edge.any { [row, column] -> (middle[row][column] - first).length > near }) return
        val sum = edge.fold(Vector3.ZERO) { sum, [row, column] -> sum + normals[row][column] }
        if (sum.length > 1e-6) edge.forEach { [row, column] -> normals[row][column] = sum.normalized }
    }
    val alongU = listOf(0, nv).map { column -> List(nu + 1) { it to column } }
    val alongV = listOf(0, nu).map { row -> List(nv + 1) { row to it } }
    (alongU + alongV).forEach(::gather)

    fun offset(place: Pair<Int, Int>, side: Double) = place.let { [row, column] -> middle[row][column] + normals[row][column] * (side * thickness / 2) }
    fun face(side: Double) = surface(nu, nv) { row, column ->
        // exactly the same where it is closed
        val place = (if (closedAlongU) row % nu else row) to (if (closedAlongV) column % nv else column)
        offset(place, side) to normals[place.first][place.second] * side
    }
    /** The strip between both sides, [inside] being the places next to the edge. */
    fun strip(edge: List<Pair<Int, Int>>, inside: List<Pair<Int, Int>>): Mesh? {
        val points = edge.map { [row, column] -> middle[row][column] }
        if (points.zipWithNext { a, b -> (b - a).length }.sum() <= near) return null
        val away = edge.indices.map { index ->
            val [row, column] = edge[index]
            (points[minOf(index + 1, points.lastIndex)] - points[maxOf(index - 1, 0)]) cross normals[row][column]
        }
        // told by the whole edge, as an end of it might be a tip, with nothing next to it
        val turned = edge.indices.sumOf { index ->
            away[index] dot (inside[index].let { [row, column] -> middle[row][column] } - points[index])
        } > 0
        val outward = away.map { (if (turned) -it else it).normalized }
        return surface(1, edge.lastIndex) { side, index -> offset(edge[index], if (side == 0) -1.0 else 1.0) to outward[index] }
    }
    val strips = buildList {
        if (!closedAlongV) {
            add(strip(alongU[0], List(nu + 1) { it to 1 }))
            add(strip(alongU[1], List(nu + 1) { it to nv - 1 }))
        }
        if (!closedAlongU) {
            add(strip(alongV[0], List(nv + 1) { 1 to it }))
            add(strip(alongV[1], List(nv + 1) { nu - 1 to it }))
        }
    }.filterNotNull()
    return (listOf(face(1.0), face(-1.0)) + strips).joined()
}

private const val STEP = 1e-4
