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
import org.openrndr.shape.Shape
import org.openrndr.shape.ShapeContour
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// An outline is a list of its corners, the first one not being repeated at the end

/** The point this far from the middle, the angle being counterclockwise from the right. */
public fun polar(radius: Double, degrees: Double): Vector2 =
    Vector2(radius * cos(degrees * PI / 180), radius * sin(degrees * PI / 180))

/** A circle around the middle, its first point being on the right. */
public fun circle(radius: Double, points: Int = 64): List<Vector2> {
    requirePositive("circle", "radius" to radius)
    require(points > 2) { "A circle is not of at least 3 points: $points" }
    return List(points) { polar(radius, 360.0 * it / points) }
}

/** The points of a circle around the [center] from one angle to another one, both included, in degrees counterclockwise from the right. */
public fun arc(center: Vector2, radius: Double, from: Double, to: Double, points: Int = 17): List<Vector2> {
    require(points > 1) { "An arc is not of at least 2 points: $points" }
    return List(points) { center + polar(radius, from + (to - from) * it / (points - 1)) }
}

/** A rectangle with its middle at `0, 0`, its corners rounded by a circle of the radius [corner]. */
public fun rectangle(width: Double, height: Double, corner: Double = 0.0): List<Vector2> {
    requirePositive("rectangle", "width" to width, "height" to height)
    require(corner >= 0 && corner <= minOf(width, height) / 2) { "The corner of a rectangle is not from 0 to half of its shorter side: $corner" }
    val right = width / 2 - corner
    val top = height / 2 - corner
    val centers = listOf(Vector2(right, top), Vector2(-right, top), Vector2(-right, -top), Vector2(right, -top))
    return if (corner == 0.0) centers
    else centers.flatMapIndexed { index, center -> arc(center, corner, index * 90.0, index * 90.0 + 90, points = 9) }.withoutRepeated()
}

/** The outline with each of its corners rounded, starting this far from it. */
public fun List<Vector2>.rounded(by: Double): List<Vector2> = flatMapIndexed { index, corner ->
    val before = this[(index + size - 1) % size] - corner
    val after = this[(index + 1) % size] - corner
    // it goes on straight, or almost so, as within an arc
    if (before.normalized dot after.normalized < -0.95) return@flatMapIndexed listOf(corner)
    val from = corner + before.normalized * minOf(by, before.length * 0.45)
    val to = corner + after.normalized * minOf(by, after.length * 0.45)
    List(7) {
        val part = it / 6.0
        from * ((1 - part) * (1 - part)) + corner * (2 * part * (1 - part)) + to * (part * part)
    }
}

/** The outline this much wider everywhere, or narrower, [by] being negative. */
public fun List<Vector2>.grown(by: Double): List<Vector2> = turning(1).let { outline -> outline.indices.map { outline.inset(it, -by) } }

/** A smooth curve through all the [points], of so many [steps] between each two of them, [closed] when it returns to the first one. */
public fun curve(points: List<Vector3>, closed: Boolean = false, steps: Int = 12): List<Vector3> {
    require(points.size > 1) { "A curve is not through at least 2 points: ${points.size}" }
    require(steps > 0) { "The steps of a curve are not positive: $steps" }
    fun at(index: Int): Vector3 = when {
        closed -> points[index.mod(points.size)]
        // as if it went on in the same direction
        index < 0 -> points[0] * 2.0 - points[1]
        index > points.lastIndex -> points.last() * 2.0 - points[points.lastIndex - 1]
        else -> points[index]
    }
    val sections = if (closed) points.size else points.lastIndex
    val line = List(sections * steps) {
        val index = it / steps
        val t = (it % steps).toDouble() / steps
        val [a, b, c, d] = List(4) { near -> at(index - 1 + near) }
        // of Catmull and Rom
        (b * 2.0 + (c - a) * t + (a * 2.0 - b * 5.0 + c * 4.0 - d) * (t * t) + (b * 3.0 - a - c * 3.0 + d) * (t * t * t)) * 0.5
    }
    return if (closed) line else line + points.last()
}

/** A smooth curve through all the points, as a path, e.g. of a `wire`. */
public fun curve(vararg points: Vector3, closed: Boolean = false, steps: Int = 12): List<Vector3> = curve(points.toList(), closed, steps)

/** A smooth curve through all the points, also as an outline when it is [closed]. */
public fun curve(vararg points: Vector2, closed: Boolean = false, steps: Int = 12): List<Vector2> =
    curve(points.map { Vector3(it.x, it.y, 0.0) }, closed, steps).map { Vector2(it.x, it.y) }

/** The points of a flat spiral from the [inner] radius to the [outer] one, facing the viewer. */
public fun spiral(inner: Double, outer: Double, turns: Double, points: Int = 240): List<Vector3> {
    require(points > 1) { "A spiral is not of at least 2 points: $points" }
    return List(points) {
        val part = it.toDouble() / (points - 1)
        polar(inner + (outer - inner) * part, 360 * turns * part).let { [x, y] -> Vector3(x, y, 0.0) }
    }
}

/** The outline of a stripe along the [path], round at both ends, as wide as [width] tells at a part of its length from 0 to 1. */
public fun band(path: List<Vector2>, width: (part: Double) -> Double): List<Vector2> {
    val line = path.filterIndexed { index, it -> index == 0 || (it - path[index - 1]).length > 0 }
    require(line.size > 1) { "The path of a band is not of at least 2 different points" }
    val lengths = line.zipWithNext { a, b -> (b - a).length }.runningFold(0.0, Double::plus)
    val halves = lengths.map { width(it / lengths.last()) / 2 }
    require(halves.all { it > 0 && it.isFinite() }) { "The width of a band is not positive everywhere" }
    val ahead = line.zipWithNext { a, b -> (b - a).normalized }
    fun side(index: Int, sign: Double): Vector2 {
        val before = ahead[(index - 1).coerceAtLeast(0)]
        val between = (before + ahead[index.coerceAtMost(ahead.lastIndex)]).normalized
        // farther away at a bend, for the band to be as wide on both sides of it
        return line[index] + between.left * (sign * halves[index] / maxOf(between dot before, 0.5))
    }
    fun end(index: Int, direction: Vector2) = List(11) {
        val angle = PI * (it + 1) / 12
        line[index] + (direction * sin(angle) - direction.left * cos(angle)) * halves[index]
    }
    return line.indices.map { side(it, -1.0) } + end(line.lastIndex, ahead.last()) +
            line.indices.reversed().map { side(it, 1.0) } + end(0, -ahead.first())
}

/** The outline of a stripe along the [path], everywhere of the same [width]. */
public fun band(path: List<Vector2>, width: Double): List<Vector2> = band(path) { width }

/**
 * The outline of a cog, one of its teeth pointing to the right.
 *
 * Two cogs fit when their radii are as their numbers of teeth, and they are as far from each other as both radii together,
 * the other one being turned by the angle [meshed] tells.
 *
 * @param radius where its teeth meet the ones of another cog, which is about the middle of a tooth.
 */
public fun cog(teeth: Int, radius: Double): List<Vector2> {
    require(teeth > 2) { "A cog is not of at least 3 teeth: $teeth" }
    requirePositive("cog", "radius" to radius)
    val module = 2 * radius / teeth
    val root = radius - 1.15 * module
    val tip = radius + 0.85 * module
    return List(teeth) { tooth ->
        listOf(-0.36 to root, -0.24 to root, -0.2 to radius, -0.09 to tip, 0.09 to tip, 0.2 to radius, 0.24 to root, 0.36 to root)
            .map { [part, distance] -> polar(distance, 360.0 * (tooth + part) / teeth) }
    }.flatten()
}

/**
 * The angle, in degrees, of a cog turned by another one, so that the teeth of the one are in the gaps of the other.
 * When that one turns by an angle, this one turns by the angle times `-teeth / own`.
 *
 * @param angle of the one turning it, of so many [teeth].
 * @param own how many teeth it has itself.
 * @param direction where it is, seen from the one turning it, in degrees counterclockwise from the right.
 */
public fun meshed(angle: Double, teeth: Int, own: Int, direction: Double): Double =
    direction + 180 - (180 - (direction - angle) * teeth) / own

/** The outline as a `Shape` of `org.openrndr.shape`, for its `union`, `difference` and `intersection`, whose result can be given to [plate]. */
public val List<Vector2>.shape: Shape get() = Shape(listOf(ShapeContour.fromPoints(turning(1), closed = true)))

/** The point as seen from above, on what lies at the height [y]: its `x` stays, and what was up is away from the viewer. */
public fun Vector2.lying(y: Double = 0.0): Vector3 = Vector3(x, y, -this.y)

internal val Vector2.left: Vector2 get() = Vector2(-y, x)

/** How large the outline is, less than 0 if it goes clockwise. */
internal val List<Vector2>.area: Double
    get() = indices.sumOf {
        val from = this[it]
        val to = this[(it + 1) % size]
        from.x * to.y - to.x * from.y
    } / 2

private fun List<Vector2>.withoutRepeated(): List<Vector2> {
    val size = maxOf { it.length }
    return filterIndexed { index, it -> (it - this[(index + this.size - 1) % this.size]).length > size * 1e-9 }
}

/** The outline going counterclockwise, or clockwise, the [direction] being -1. */
internal fun List<Vector2>.turning(direction: Int): List<Vector2> {
    require(all { it.x.isFinite() && it.y.isFinite() }) { "A point of an outline is not finite" }
    val points = if (isEmpty()) this else withoutRepeated()
    require(points.size > 2) { "An outline is not of at least 3 different points" }
    return if (points.area * direction < 0) points.reversed() else points
}

/** The corner this far within what is on the left of the outline. */
internal fun List<Vector2>.inset(index: Int, by: Double): Vector2 {
    val corner = this[index]
    val before = (corner - this[(index + size - 1) % size]).normalized.left
    val after = (this[(index + 1) % size] - corner).normalized.left
    // the sharper the corner, the farther away it goes, but not without end
    return corner + (before + after) * (by / maxOf(1 + (before dot after), 0.3))
}

/** The sides of what is closed go over smoothly into each other, unless there is a corner. */
internal fun smoothly(own: Vector3, other: Vector3): Vector3 = if (own dot other > 0.85) (own + other).normalized else own
