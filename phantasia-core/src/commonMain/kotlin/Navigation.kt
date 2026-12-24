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
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/** How a key moves the user, as long as it is pressed. */
public enum class Motion { AHEAD, BACK, LEFT, RIGHT, UP, DOWN, FASTER }

/**
 * Where the user looks at a scene from: the camera of the scene, called home, until they move, or are taken elsewhere.
 *
 * The same in a window and in a web page, which tell what the user does. The angles are in radians.
 * It is not safe to use from many threads.
 */
public class Navigation(private var home: Camera) {

    // null at home, so that a scene can still change what is seen by its camera
    private var moved: Camera? = null

    private var glide: Glide? = null

    private val pressed = mutableMapOf<Any, Motion>()

    /** On the way there, while [gliding]. */
    public val camera: Camera get() = (moved ?: home).let { glide?.towards(it) ?: it }

    public val gliding: Boolean get() = glide != null

    /** The scene has another camera now, which does not take the user away from where they went. */
    public fun update(home: Camera) {
        this.home = home
    }

    /**
     * Takes the user [to] a place, wherever they were.
     * @param to `null` for [home]
     * @param glide whether they see the way there, which tells them where they are
     */
    public fun show(home: Camera, to: Camera? = null, glide: Boolean = false) {
        this.glide = if (glide) Glide(camera) else null
        this.home = home
        moved = to
    }

    // the user takes over, from where the glide got to
    private fun move(to: Camera) {
        moved = to
        glide = null
    }

    /** Moves the eye around what is looked at. */
    public fun orbit(right: Double, up: Double) {
        val ahead = camera.turned(-right, -up)
        move(camera.copy(eye = camera.target - ahead))
    }

    /** Turns the head. */
    public fun turn(right: Double, up: Double) {
        val ahead = camera.turned(right, up)
        move(camera.copy(target = camera.eye + ahead))
    }

    /** Has the distance to what is looked at multiplied by the [factor]. */
    public fun zoom(factor: Double) {
        val ahead = camera.ahead
        val distance = (ahead.length * factor).coerceIn(home.ahead.length * CLOSEST, home.ahead.length * FARTHEST)
        move(camera.copy(eye = camera.target - ahead.normalized * distance))
    }

    /** @param key any identity of it, as many of them can mean the same [motion]. */
    public fun press(key: Any, motion: Motion) {
        pressed[key] = motion
    }

    public fun release(key: Any) {
        pressed.remove(key)
    }

    /** Takes the user back to the camera of the scene, seeing the way there. */
    public fun returnHome(): Unit = show(home, glide = true)

    /** What is released while the window has no focus is never told. */
    public fun releaseAll(): Unit = pressed.clear()

    /** Glides, or walks, as far as the [seconds] take. */
    public fun advance(seconds: Double) {
        glide = glide?.after(seconds)
        fun along(forth: Motion, back: Motion) =
            (if (forth in pressed.values) 1.0 else 0.0) - (if (back in pressed.values) 1.0 else 0.0)
        val yaw = camera.yaw
        // on the level, as a person walks also while looking down
        val direction = Vector3(sin(yaw), 0.0, -cos(yaw)) * along(Motion.AHEAD, Motion.BACK) +
                Vector3(cos(yaw), 0.0, sin(yaw)) * along(Motion.RIGHT, Motion.LEFT) +
                Vector3.UNIT_Y * along(Motion.UP, Motion.DOWN)
        if (direction.length == 0.0) return
        // a scene can be a ring as well as a city, and how far it is looked at from tells which
        val speed = home.ahead.length * SPEED * if (Motion.FASTER in pressed.values) FASTER else 1.0
        val step = direction.normalized * (speed * seconds)
        move(camera.copy(eye = camera.eye + step, target = camera.target + step))
    }

}

/** The way [from] a camera, having taken the [elapsed] seconds. */
private class Glide(private val from: Camera, private val elapsed: Double = 0.0) {

    /** `null` once there. */
    fun after(seconds: Double) = Glide(from, elapsed + seconds).takeIf { it.elapsed < DURATION }

    /** Turning around what is looked at, as a straight way could lead through it. */
    fun towards(to: Camera): Camera {
        val time = elapsed / DURATION
        val done = time * time * (3 - 2 * time) // gently at both ends
        fun between(a: Double, b: Double) = a + (b - a) * done
        val turn = (to.yaw - from.yaw).shorterWay()
        val distance = from.ahead.length * (to.ahead.length / from.ahead.length).pow(done)
        val target = from.target + (to.target - from.target) * done
        return Camera(
            eye = target - direction(from.yaw + turn * done, between(from.pitch, to.pitch)) * distance,
            target = target,
            fieldOfView = between(from.fieldOfView, to.fieldOfView)
        )
    }

    private companion object {
        const val DURATION = 1.2
    }

}

// of the distance home looks from
private const val CLOSEST = 0.01
private const val FARTHEST = 20.0
private const val SPEED = 0.3 // per second

private const val FASTER = 3.0

// straight up, or down, there is no direction to turn from
private const val STEEPEST = 89 * PI / 180

private val Camera.ahead: Vector3 get() = target - eye

/** To the right from looking along `-z`. Straight up, or down, it is told by the top of the picture, see `FilamentRenderer`. */
private val Camera.yaw: Double
    get() = with(ahead.normalized) {
        if (hypot(x, z) < 1e-6) (if (y > 0) PI else 0.0) else atan2(x, -z)
    }

private val Camera.pitch: Double get() = asin(ahead.normalized.y.coerceIn(-1.0, 1.0))

private fun direction(yaw: Double, pitch: Double) = Vector3(sin(yaw) * cos(pitch), sin(pitch), -cos(yaw) * cos(pitch))

/** What is [ahead] after turning. */
private fun Camera.turned(right: Double, up: Double): Vector3 =
    direction(yaw + right, (pitch + up).coerceIn(-STEEPEST, STEEPEST)) * ahead.length

/** The same angle, but at most half a turn either way. */
private fun Double.shorterWay() = (this + PI).mod(2 * PI) - PI
