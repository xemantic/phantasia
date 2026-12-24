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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * What is to be displayed, told independently of the renderer displaying it.
 *
 * Its space is measured in meters: `x` to the right, `y` up, and `z` towards the viewer.
 *
 * @property background the color of what nothing in the scene covers.
 * @property camera where it is looked at from, unless told otherwise.
 * @property sun `null` for the soft light coming from everywhere alone.
 * @property surroundings the light coming from everywhere, and what is reflected.
 * @see scene
 */
public class Scene internal constructor(
    public val background: Color,
    public val camera: Camera,
    public val sun: Sun?,
    public val surroundings: Surroundings,
    public val parts: List<Part>
) {

    /** What is probably a mistake, although the scene can be displayed, like a shape turned inside out. */
    public fun warnings(): List<String> {
        val suspects = parts.filter { part ->
            when (val material = part.material) {
                is PlainMaterial -> true
                // seen from both sides, or turned to the other one by the shader, it is meant to be so
                is ShaderMaterial -> !material.doubleSided && "worldPosition" !in material.vertex.orEmpty()
            }
        }
        // a shape can be of many parts, and takes a while to check
        val problems = suspects.map { it.shape }.distinct().associateWith { it.problem() }
        return suspects.groupBy { problems.getValue(it.shape) }.mapNotNull { [problem, parts] ->
            problem?.let { "$it, of: ${parts.joinToString { "'${it.name}'" }}" }
        }
    }

}

/**
 * A thing in a scene.
 *
 * @property name what it is, told to whoever points at it, starting with the ones of the groups it is in: `tree/trunk`.
 * @property position where its middle is, when nothing moves it.
 * @property rotation around its middle, after the [scale], see [around].
 * @property scale how many times bigger than the [shape] it is, along each axis of the shape.
 * @property castsShadow whether it keeps the light of the sun from what is behind it.
 */
public class Part internal constructor(
    public val name: String,
    public val shape: Mesh,
    public val material: Material,
    public val position: Vector3,
    public val rotation: Quaternion,
    public val scale: Vector3,
    public val castsShadow: Boolean,
    // from the outermost group to the part itself
    private val steps: List<Step>
) {

    /** Whether the part, or a group it is in, has a [Movement]. */
    public val isMoving: Boolean get() = steps.any { it.movement != null }

    /**
     * Where the part is, and how it is turned, after so many [seconds], its [scale] being always the same.
     *
     * @throws IllegalArgumentException if a movement fails.
     */
    public fun at(seconds: Double): Pose {
        if (!isMoving) return Pose(position, rotation)
        var position = Vector3.ZERO
        var rotation = Quaternion.IDENTITY
        var scale = 1.0
        steps.forEach {
            val pose = it.poseAt(seconds)
            position += rotation * ((it.position + it.rotation * pose.position) * scale)
            rotation = (rotation * it.rotation * pose.rotation).normalized
            scale *= it.scale
        }
        return Pose(position, rotation)
    }

    /** Where a point of the [shape] is in the scene, when nothing moves it. */
    internal fun placed(point: Vector3): Vector3 = position + rotation * point.times(scale)

    /** This part as a thing within the group. */
    internal fun within(group: Step) = Part(
        name, shape, material,
        group.position + group.rotation * (position * group.scale), group.rotation * rotation, scale * group.scale,
        castsShadow, listOf(group) + steps
    )

    /** The place of a group, or of a part, within the group it is in. */
    internal class Step(
        val what: String,
        val position: Vector3,
        val rotation: Quaternion,
        val scale: Double,
        val movement: Movement?
    ) {

        fun poseAt(seconds: Double): Pose = try {
            movement?.at(seconds)?.let { it.copy(rotation = it.rotation.normalized) } ?: Pose()
        } catch (e: Exception) {
            // code of whoever describes the scene, which can fail in any way
            throw IllegalArgumentException("The movement of the $what fails after $seconds seconds: ${e.message ?: e}", e)
        }

    }

}

/**
 * Looks from the [eye] at the [target].
 *
 * @property fieldOfView how much it sees from the bottom to the top, in degrees.
 */
public data class Camera(
    public val eye: Vector3,
    public val target: Vector3 = Vector3.ZERO,
    public val fieldOfView: Double = 45.0
) {
    init {
        require(eye.isFinite && target.isFinite) { "The camera is not at a finite place: $eye, looking at $target" }
        require(eye != target) { "The camera is where it looks at: $eye" }
        require(fieldOfView > 0 && fieldOfView < 180) { "The fieldOfView is not between 0 and 180 degrees: $fieldOfView" }
    }
}

/**
 * The light of a sun, casting shadows.
 *
 * @property from where it shines from, seen from the middle of the scene: only the direction matters, not how far it is.
 * @property strength 1 of a clear day.
 */
public data class Sun(
    public val from: Vector3 = Vector3(-2.0, 4.0, 3.0),
    public val color: Color = Color.WHITE,
    public val strength: Double = 1.0
) {
    init {
        require(from.isFinite && from != Vector3.ZERO) { "The sun shines from no direction: $from" }
        require(strength >= 0 && strength.isFinite()) { "The strength of the sun is negative, or not finite: $strength" }
    }
}

@DslMarker
public annotation class SceneDsl

/**
 * Describes a [Scene], each line telling a single thing about it:
 *
 * ```kotlin
 * scene {
 *     background = Color(0x1E2430)
 *     camera = Camera(eye = Vector3(0.0, 2.0, 6.0))
 *
 *     part("ball", sphere(radius = 1.0)) {
 *         material = Material(Color(0xE0263C), roughness = 0.2)
 *         position = Vector3(0.0, 1.0, 0.0)
 *     }
 * }
 * ```
 *
 * What is left out has a sensible default, so `scene { part("ball", sphere(radius = 1.0)) }` is a ball in daylight, seen as a whole.
 */
public fun scene(
    block: SceneBuilder.() -> Unit
): Scene = SceneBuilder().apply(block).build()

/** What has parts: a scene, or a group of them. */
@SceneDsl
public sealed class PartsBuilder(private val path: String) {

    internal val parts = mutableListOf<Part>()

    /**
     * Adds a thing of the given [shape].
     *
     * @param name unique in the scene, or in the group.
     */
    public fun part(name: String, shape: Mesh, block: PartBuilder.() -> Unit = {}) {
        require(name.isNotBlank()) { "The name of a part is blank" }
        add(PartBuilder().apply(block).build(path + name, shape))
    }

    /**
     * Adds the parts, and the groups, of the [block], placed, turned and scaled together:
     *
     * ```kotlin
     * group("tree") {
     *     position = Vector3(2.0, 0.0, 0.0)
     *     part("trunk", cylinder(radius = 0.1, height = 1.0)) { position = Vector3(0.0, 0.5, 0.0) }
     *     part("crown", sphere(radius = 0.5)) { position = Vector3(0.0, 1.3, 0.0) }
     * }
     * ```
     * @param name the parts have in front of theirs: `tree/trunk`.
     */
    public fun group(name: String, block: GroupBuilder.() -> Unit) {
        require(name.isNotBlank()) { "The name of a group is blank" }
        GroupBuilder("$path$name/").apply(block).build().forEach(::add)
    }

    private fun add(part: Part) {
        require(parts.none { it.name == part.name }) { "There is a part '${part.name}' already" }
        parts += part
    }

}

/** Places the parts within the group, whose own middle is where `position` is. */
@SceneDsl
public class GroupBuilder internal constructor(private val path: String) : PartsBuilder(path) {

    public var position: Vector3 = Vector3.ZERO

    /** Around the [position], see [around]. */
    public var rotation: Quaternion = Quaternion.IDENTITY

    /** The same along each axis, as a part turned within the group would be skewed otherwise. */
    public var scale: Double = 1.0

    /** Of all the group, around its [position], and before its [rotation], `null` when it stays there. */
    public var movement: Movement? = null

    internal fun build(): List<Part> {
        val name = path.removeSuffix("/")
        require(position.isFinite) { "The position of the group '$name' is not finite: $position" }
        require(scale > 0 && scale.isFinite()) { "The scale of the group '$name' is not positive: $scale" }
        val turn = rotation.ofLengthOne { "The rotation of the group '$name'" }
        val step = Part.Step("group '$name'", position, turn, scale, movement)
        step.poseAt(0.0) // to fail while it is being described
        return parts.map { it.within(step) }
    }

}

@SceneDsl
public class SceneBuilder internal constructor() : PartsBuilder(path = "") {

    public var background: Color = Color.BLACK

    /** `null` for one seeing all the parts. */
    public var camera: Camera? = null

    public var sun: Sun? = Sun()

    /** What gives the soft light, and is reflected. */
    public var surroundings: Surroundings = Surroundings.SOFT

    internal fun build() = Scene(background, camera ?: parts.seenAsWhole(), sun, surroundings, parts.toList())

}

@SceneDsl
public class PartBuilder internal constructor() {

    public var material: Material = Material(Color(0xC8C8C8))

    /** Where the middle of the part is. */
    public var position: Vector3 = Vector3.ZERO

    /** Around the middle of the part, see [around]. */
    public var rotation: Quaternion = Quaternion.IDENTITY

    /** Along each axis of the shape, before it is turned. */
    public var scale: Vector3 = Vector3.ONE

    /** Around its [position], and before its [rotation], `null` when it stays there: see [spinning]. */
    public var movement: Movement? = null

    /** `false` for what is tiny, or is a light itself. What is seen through casts none anyway. */
    public var castsShadow: Boolean = true

    internal fun build(name: String, shape: Mesh): Part {
        require(position.isFinite) { "The position of the part '$name' is not finite: $position" }
        require(scale.isPositive) { "The scale of the part '$name' is not positive: $scale" }
        val turn = rotation.ofLengthOne { "The rotation of the part '$name'" }
        // the scale of a part is of its shape, having nothing within
        val step = Part.Step("part '$name'", position, turn, scale = 1.0, movement)
        step.poseAt(0.0) // to fail while it is being described
        return Part(name, shape, material, position, turn, scale, castsShadow, listOf(step))
    }

}

/**
 * The rotation around the [axis], counterclockwise when the axis points at the viewer.
 * Of `a * b` it is `b` which turns first.
 */
public fun around(axis: Vector3, degrees: Double): Quaternion {
    require(axis.isFinite && axis != Vector3.ZERO && degrees.isFinite()) { "Not a rotation: $degrees degrees around $axis" }
    val half = degrees / 2 * PI / 180
    val [x, y, z] = axis.normalized * sin(half)
    return Quaternion(x, y, z, cos(half))
}

private fun Quaternion.ofLengthOne(what: () -> String): Quaternion {
    require(length > 0 && length.isFinite()) { "${what()} is none: $this" }
    return normalized
}

/** The camera seeing all the parts, in a picture at least as wide as high, slightly from the right and from above. */
private fun List<Part>.seenAsWhole(): Camera {
    val points = flatMap { part -> part.shape.positions.map(part::placed) }
    val direction = Vector3(1.0, 0.7, 2.0).normalized
    if (points.isEmpty()) return Camera(eye = direction * 5.0)
    val low = Vector3(points.minOf { it.x }, points.minOf { it.y }, points.minOf { it.z })
    val high = Vector3(points.maxOf { it.x }, points.maxOf { it.y }, points.maxOf { it.z })
    val middle = (low + high) * 0.5
    val radius = points.maxOf { (it - middle).length }
    val camera = Camera(eye = direction, fieldOfView = 45.0)
    val margin = 1.15
    val distance = margin * radius / sin(camera.fieldOfView / 2 * PI / 180)
    return camera.copy(eye = middle + direction * distance, target = middle)
}
