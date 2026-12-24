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

/**
 * Simple letters without serifs, facing the viewer, the middle of the whole line being at `0, 0, 0`: see [Mesh.lying] for ones on a dial, or on the ground.
 *
 * There are the capital letters from A to Z, the lowercase ones being smaller capitals, the digits, and `. , : ; ! ? ' - + / ( ) & = * % #`.
 *
 * @param height of a capital letter.
 * @param depth how thick they are from the front to the back.
 * @param weight how thick their strokes are.
 * @param around the radius of a circle around `0, 0, 0` the line goes along: over the top of it, the letters standing on it,
 *   or along the bottom, the letters looking into the middle, when it is negative.
 * @throws IllegalArgumentException telling the characters there are not.
 */
public fun text(
    text: String,
    height: Double,
    depth: Double = height * 0.1,
    weight: Double = height * 0.13,
    around: Double? = null
): Mesh {
    requirePositive("text", "height" to height, "depth" to depth, "weight" to weight)
    require(weight <= height * 0.3) { "The weight of a text is more than 0.3 of its height, so the letters would be filled: $weight" }
    require(around == null || abs(around) > height && around.isFinite()) { "The circle of a text is smaller than its letters: $around" }
    val missing = text.filter { it != ' ' && it.uppercaseChar() !in GLYPHS }.toSet()
    require(missing.isEmpty()) { "There are no letters for: ${missing.joinToString(" ")}" }
    require(text.isNotBlank()) { "The text is blank" }

    val sizes = text.map { if (it.uppercaseChar() != it) height * 0.76 else height }
    val glyphs = text.map { GLYPHS[it.uppercaseChar()] }
    val widths = glyphs.zip(sizes) { glyph, size -> (glyph?.width ?: 0.3) * size }
    val gap = weight + height * 0.12
    val starts = widths.runningFold(0.0) { start, width -> start + width + gap }
    val whole = starts.last() - gap

    return text.indices.flatMap { index ->
        val middle = starts[index] + widths[index] / 2 - whole / 2
        fun placed(point: Vector2): Vector2 {
            val x = (point.x * sizes[index]) - widths[index] / 2
            val y = point.y * sizes[index] - height / 2
            if (around == null) return Vector2(middle + x, y)
            val angle = middle / around
            // at the top, then turned clockwise, or at the bottom, counterclockwise
            val up = Vector2(sin(angle), cos(angle))
            return up * (around + y) - up.left * x
        }
        glyphs[index]?.strokes.orEmpty().flatMap { it.withoutCorners() }.map { stroke ->
            plate(band(stroke.map(::placed), weight), depth)
        }
    }.joined()
}

/** Of strokes as high as 1, starting at the lower left corner. */
private class Glyph(val width: Double, vararg val strokes: List<Vector2>)

private fun line(vararg numbers: Double): List<Vector2> = numbers.toList().chunked(2).map { [x, y] -> Vector2(x, y) }

/** Of an ellipse, in degrees counterclockwise from the right. */
private fun bow(x: Double, y: Double, width: Double, height: Double, from: Double, to: Double): List<Vector2> = List(17) {
    val angle = (from + (to - from) * it / 16) * PI / 180
    Vector2(x + width * cos(angle), y + height * sin(angle))
}

/** A band has round ends, but no sharp corners, and does not cross itself, so there it is one of two. */
private fun List<Vector2>.withoutCorners(): List<List<Vector2>> {
    val points = filterIndexed { index, it -> index == 0 || (it - this[index - 1]).length > 1e-9 }
    val corners = (1..<points.lastIndex).filter {
        (points[it] - points[it - 1]).normalized dot (points[it + 1] - points[it]).normalized < 0.85
    }
    val halves = if ((points.first() - points.last()).length < 1e-9) listOf(points.size / 2) else emptyList()
    return (listOf(0) + (corners + halves).distinct().sorted() + points.lastIndex).zipWithNext { from, to -> points.subList(from, to + 1) }
}

private val ZERO = bow(0.32, 0.5, 0.32, 0.5, 90.0, 450.0)

private val GLYPHS: Map<Char, Glyph> = mapOf(
    'A' to Glyph(0.76, line(0.0, 0.0, 0.38, 1.0, 0.76, 0.0), line(0.13, 0.34, 0.63, 0.34)),
    'B' to Glyph(
        0.62, line(0.34, 0.53, 0.0, 0.53, 0.0, 1.0, 0.34, 1.0) + bow(0.34, 0.765, 0.235, 0.235, 90.0, -90.0),
        line(0.34, 0.0, 0.0, 0.0, 0.0, 0.53, 0.34, 0.53) + bow(0.34, 0.265, 0.28, 0.265, 90.0, -90.0)
    ),
    'C' to Glyph(0.72, bow(0.44, 0.5, 0.44, 0.5, 50.0, 310.0)),
    'D' to Glyph(0.70, line(0.24, 0.0, 0.0, 0.0, 0.0, 1.0, 0.24, 1.0) + bow(0.24, 0.5, 0.46, 0.5, 90.0, -90.0)),
    'E' to Glyph(0.56, line(0.56, 1.0, 0.0, 1.0, 0.0, 0.0, 0.56, 0.0), line(0.0, 0.52, 0.48, 0.52)),
    'F' to Glyph(0.54, line(0.54, 1.0, 0.0, 1.0, 0.0, 0.0), line(0.0, 0.52, 0.46, 0.52)),
    'G' to Glyph(0.76, bow(0.44, 0.5, 0.44, 0.5, 50.0, 320.0) + line(0.77, 0.45, 0.46, 0.45)),
    'H' to Glyph(0.68, line(0.0, 0.0, 0.0, 1.0), line(0.68, 0.0, 0.68, 1.0), line(0.0, 0.52, 0.68, 0.52)),
    'I' to Glyph(0.0, line(0.0, 0.0, 0.0, 1.0)),
    'J' to Glyph(0.46, line(0.46, 1.0, 0.46, 0.24) + bow(0.23, 0.24, 0.23, 0.24, 0.0, -170.0)),
    'K' to Glyph(0.64, line(0.0, 0.0, 0.0, 1.0), line(0.60, 1.0, 0.0, 0.40), line(0.20, 0.60, 0.64, 0.0)),
    'L' to Glyph(0.52, line(0.0, 1.0, 0.0, 0.0, 0.52, 0.0)),
    'M' to Glyph(0.84, line(0.0, 0.0, 0.0, 1.0, 0.42, 0.30, 0.84, 1.0, 0.84, 0.0)),
    'N' to Glyph(0.68, line(0.0, 0.0, 0.0, 1.0, 0.68, 0.0, 0.68, 1.0)),
    'O' to Glyph(0.84, bow(0.42, 0.5, 0.42, 0.5, 90.0, 450.0)),
    'P' to Glyph(0.60, line(0.0, 0.0, 0.0, 1.0, 0.32, 1.0) + bow(0.32, 0.73, 0.28, 0.27, 90.0, -90.0) + line(0.0, 0.46)),
    'Q' to Glyph(0.84, bow(0.42, 0.5, 0.42, 0.5, 90.0, 450.0), line(0.52, 0.26, 0.82, -0.04)),
    'R' to Glyph(0.62, line(0.0, 0.0, 0.0, 1.0, 0.32, 1.0) + bow(0.32, 0.73, 0.28, 0.27, 90.0, -90.0) + line(0.0, 0.46), line(0.32, 0.46, 0.62, 0.0)),
    'S' to Glyph(0.60, bow(0.31, 0.755, 0.27, 0.245, 35.0, 250.0).dropLast(1) + bow(0.29, 0.265, 0.30, 0.265, 70.0, -145.0)),
    'T' to Glyph(0.68, line(0.0, 1.0, 0.68, 1.0), line(0.34, 1.0, 0.34, 0.0)),
    'U' to Glyph(0.66, line(0.0, 1.0) + bow(0.33, 0.33, 0.33, 0.33, -180.0, 0.0) + line(0.66, 1.0)),
    'V' to Glyph(0.74, line(0.0, 1.0, 0.37, 0.0, 0.74, 1.0)),
    'W' to Glyph(1.06, line(0.0, 1.0, 0.27, 0.0, 0.53, 0.86, 0.79, 0.0, 1.06, 1.0)),
    'X' to Glyph(0.68, line(0.0, 0.0, 0.68, 1.0), line(0.0, 1.0, 0.68, 0.0)),
    'Y' to Glyph(0.70, line(0.0, 1.0, 0.35, 0.46, 0.70, 1.0), line(0.35, 0.46, 0.35, 0.0)),
    'Z' to Glyph(0.62, line(0.0, 1.0, 0.62, 1.0, 0.0, 0.0, 0.62, 0.0)),
    '0' to Glyph(0.64, ZERO),
    '1' to Glyph(0.30, line(0.0, 0.80, 0.30, 1.0, 0.30, 0.0)),
    '2' to Glyph(0.60, bow(0.30, 0.71, 0.29, 0.29, 165.0, -35.0) + line(0.0, 0.0, 0.60, 0.0)),
    '3' to Glyph(0.60, bow(0.29, 0.76, 0.25, 0.24, 150.0, -90.0), bow(0.29, 0.26, 0.30, 0.26, 90.0, -150.0)),
    '4' to Glyph(0.66, line(0.48, 0.0, 0.48, 1.0, 0.0, 0.28, 0.66, 0.28)),
    '5' to Glyph(0.60, line(0.54, 1.0, 0.10, 1.0, 0.05, 0.54) + bow(0.28, 0.32, 0.31, 0.32, 135.0, -145.0)),
    '6' to Glyph(0.62, bow(0.31, 0.31, 0.31, 0.31, 0.0, 360.0), curve(Vector2(0.50, 1.0), Vector2(0.16, 0.66), Vector2(0.0, 0.31))),
    '7' to Glyph(0.58, line(0.0, 1.0, 0.58, 1.0, 0.18, 0.0)),
    '8' to Glyph(0.62, bow(0.31, 0.765, 0.25, 0.235, 0.0, 360.0), bow(0.31, 0.265, 0.31, 0.265, 0.0, 360.0)),
    '9' to Glyph(0.62, bow(0.31, 0.69, 0.31, 0.31, 0.0, 360.0), curve(Vector2(0.12, 0.0), Vector2(0.46, 0.34), Vector2(0.62, 0.69))),
    '.' to Glyph(0.02, line(0.0, 0.0, 0.02, 0.0)),
    ',' to Glyph(0.06, line(0.06, 0.02, 0.0, -0.14)),
    ':' to Glyph(0.02, line(0.0, 0.08, 0.02, 0.08), line(0.0, 0.56, 0.02, 0.56)),
    ';' to Glyph(0.06, line(0.06, 0.04, 0.0, -0.12), line(0.04, 0.56, 0.06, 0.56)),
    '!' to Glyph(0.02, line(0.01, 1.0, 0.01, 0.30), line(0.0, 0.0, 0.02, 0.0)),
    '?' to Glyph(0.50, bow(0.25, 0.75, 0.25, 0.25, 170.0, -60.0) + line(0.25, 0.42, 0.25, 0.28), line(0.24, 0.0, 0.26, 0.0)),
    '\'' to Glyph(0.0, line(0.0, 1.0, 0.0, 0.76)),
    '-' to Glyph(0.34, line(0.0, 0.46, 0.34, 0.46)),
    '+' to Glyph(0.52, line(0.0, 0.46, 0.52, 0.46), line(0.26, 0.20, 0.26, 0.72)),
    '=' to Glyph(0.52, line(0.0, 0.34, 0.52, 0.34), line(0.0, 0.60, 0.52, 0.60)),
    '/' to Glyph(0.44, line(0.0, -0.06, 0.44, 1.06)),
    '(' to Glyph(0.20, bow(0.36, 0.5, 0.36, 0.64, 118.0, 242.0)),
    ')' to Glyph(0.20, bow(-0.16, 0.5, 0.36, 0.64, 62.0, -62.0)),
    '&' to Glyph(0.76, *curve(
        Vector2(0.76, 0.0), Vector2(0.42, 0.40), Vector2(0.14, 0.80), Vector2(0.32, 1.0), Vector2(0.48, 0.80), Vector2(0.26, 0.56),
        Vector2(0.0, 0.26), Vector2(0.28, 0.0), Vector2(0.56, 0.16), Vector2(0.70, 0.46)
    ).windowed(37, step = 36).toTypedArray()),
    '*' to Glyph(0.40, line(0.20, 1.0, 0.20, 0.54), line(0.0, 0.885, 0.40, 0.655), line(0.0, 0.655, 0.40, 0.885)),
    '%' to Glyph(0.84, bow(0.17, 0.80, 0.17, 0.20, 0.0, 360.0), bow(0.67, 0.20, 0.17, 0.20, 0.0, 360.0), line(0.14, 0.0, 0.70, 1.0)),
    '#' to Glyph(0.70, line(0.16, 0.0, 0.26, 1.0), line(0.44, 0.0, 0.54, 1.0), line(0.0, 0.32, 0.66, 0.32), line(0.04, 0.68, 0.70, 0.68))
)
