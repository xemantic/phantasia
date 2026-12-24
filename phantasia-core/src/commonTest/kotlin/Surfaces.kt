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

import kotlin.math.abs
import kotlin.math.roundToLong

// each edge of a closed surface is of two triangles, going the opposite ways.
// Points at the same place count as one, and an edge is a number, as a set of vectors is slow on JS and Wasm
internal fun Mesh.isClosed(): Boolean {
    val triangles = indices.chunked(3)
    val count = positions.size
    val places = mutableMapOf<Triple<Long, Long, Long>, Int>()
    val size = positions.maxOf { it.length }
    // what is computed in two ways differs by the last digits
    fun Double.rounded() = (this / size * 1e9).roundToLong()
    val ids = positions.map { places.getOrPut(Triple(it.x.rounded(), it.y.rounded(), it.z.rounded())) { places.size } }
    val edges = triangles.flatMap { [a, b, c] -> listOf(a to b, b to c, c to a) }
        .map { [from, to] -> ids[from] * count + ids[to] }.toSet()
    return edges.size == triangles.size * 3 && edges.all { it % count * count + it / count in edges }
}

// negative for a surface turned inside out
internal fun Mesh.volume() = indices.chunked(3).sumOf { [a, b, c] ->
    (positions[a] cross positions[b]) dot positions[c]
} / 6

// the round shapes have flat sides, so are slightly smaller
internal infix fun Double.isAbout(other: Double) = this in other * 0.98..other * 1.0001

// the normals are of the length of 1, and on the side the triangles are seen from
internal fun Mesh.isLitFromOutside() = normals.all { abs(it.length - 1.0) < 1e-9 } && indices.chunked(3).all { [a, b, c] ->
    val outside = (positions[b] - positions[a]) cross (positions[c] - positions[a])
    // the triangulation of a plate has some with all the corners in a line
    outside.length < 1e-12 || listOf(a, b, c).all { normals[it] dot outside > 0 }
}
