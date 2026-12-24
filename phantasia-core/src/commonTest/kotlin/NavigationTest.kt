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

import com.xemantic.kotlin.test.assert
import org.openrndr.math.Vector3
import kotlin.math.PI
import kotlin.test.Test

class NavigationTest {

    private val home = Camera(eye = Vector3(0.0, 0.0, 10.0), fieldOfView = 30.0)

    private val navigation = Navigation(home)

    @Test
    fun `should look from the camera of the scene until moved`() {
        // given
        val other = Camera(eye = Vector3(0.0, 5.0, 5.0))

        // when
        navigation.update(other)

        // then
        assert(navigation.camera == other)
    }

    @Test
    fun `should stay where the user went when the scene changes and return when asked to`() {
        // given
        val other = Camera(eye = Vector3(0.0, 5.0, 5.0))
        navigation.orbit(right = 0.5, up = 0.2)
        val moved = navigation.camera

        // when
        navigation.update(other)
        val updated = navigation.camera
        navigation.returnHome()
        navigation.advance(seconds = 10.0)
        val returned = navigation.camera

        // then
        assert(moved != home)
        assert(updated == moved)
        assert(returned == other)
    }

    @Test
    fun `should look from the camera of a scene shown anew`() {
        // given
        val other = Camera(eye = Vector3(0.0, 5.0, 5.0))
        navigation.orbit(right = 0.5, up = 0.2)

        // when
        navigation.show(other)

        // then
        assert(navigation.camera == other)
    }

    @Test
    fun `should orbit around what is looked at`() {
        // when
        navigation.orbit(right = PI / 2, up = 0.0)

        // then
        assert(navigation.camera.eye isAt Vector3(10.0, 0.0, 0.0))
        assert(navigation.camera.target isAt Vector3.ZERO)
        assert(navigation.camera.fieldOfView == 30.0)
    }

    @Test
    fun `should not orbit over the top`() {
        // when
        navigation.orbit(right = 0.0, up = 100.0)

        // then
        val eye = navigation.camera.eye
        assert(eye.y > 9.9)
        assert(eye.z > 0.0)
    }

    @Test
    fun `should turn the head without moving`() {
        // when
        navigation.turn(right = PI / 2, up = 0.0)

        // then
        assert(navigation.camera.eye isAt Vector3(0.0, 0.0, 10.0))
        assert(navigation.camera.target isAt Vector3(10.0, 0.0, 10.0))
    }

    @Test
    fun `should zoom without ever reaching what is looked at`() {
        // when
        navigation.zoom(0.5)
        val closer = navigation.camera
        repeat(100) { navigation.zoom(0.5) }

        // then
        assert(closer.eye isAt Vector3(0.0, 0.0, 5.0))
        assert(navigation.camera.eye.z > 0.0)
    }

    @Test
    fun `should walk on the level where the user looks while the key is pressed`() {
        // given
        navigation.show(Camera(eye = Vector3(0.0, 10.0, 10.0)))

        // when
        navigation.press("W", Motion.AHEAD)
        navigation.advance(seconds = 0.1)
        val walked = navigation.camera
        navigation.release("W")
        navigation.advance(seconds = 0.1)

        // then
        assert(walked.eye.y == 10.0)
        assert(walked.eye.z < 10.0)
        assert((walked.target - walked.eye) isAt Vector3(0.0, -10.0, -10.0))
        assert(navigation.camera == walked)
    }

    @Test
    fun `should walk aside and up and not at all by opposite keys`() {
        // when
        navigation.press("D", Motion.RIGHT)
        navigation.press("E", Motion.UP)
        navigation.advance(seconds = 0.1)
        val walked = navigation.camera
        navigation.press("A", Motion.LEFT)
        navigation.press("Q", Motion.DOWN)
        navigation.advance(seconds = 0.1)

        // then
        assert(walked.eye.x > 0.0)
        assert(walked.eye.y > 0.0)
        assert(walked.eye.z == 10.0)
        assert(navigation.camera == walked)
    }

    @Test
    fun `should walk on until the last key of the same motion is released`() {
        // given
        navigation.press("W", Motion.AHEAD)
        navigation.press("Up", Motion.AHEAD)

        // when
        navigation.release("W")
        navigation.advance(seconds = 0.1)
        val walked = navigation.camera
        navigation.release("Up")
        navigation.advance(seconds = 0.1)

        // then
        assert(walked.eye.z < 10.0)
        assert(navigation.camera == walked)
    }

    @Test
    fun `should walk faster but not start walking by it`() {
        // when
        navigation.press("Shift", Motion.FASTER)
        navigation.advance(seconds = 0.1)
        val standing = navigation.camera
        navigation.press("W", Motion.AHEAD)
        navigation.advance(seconds = 0.1)
        val fast = home.eye.z - navigation.camera.eye.z
        navigation.release("Shift")
        navigation.show(home)
        navigation.advance(seconds = 0.1)
        val slow = home.eye.z - navigation.camera.eye.z

        // then
        assert(standing == home)
        assert(fast > slow * 2)
    }

    @Test
    fun `should stop when no key can be told to be released anymore`() {
        // given
        navigation.press("W", Motion.AHEAD)

        // when
        navigation.releaseAll()
        navigation.advance(seconds = 0.1)

        // then
        assert(navigation.camera == home)
    }

    @Test
    fun `should move on from looking straight down or up as it is seen`() {
        // when
        navigation.show(Camera(eye = Vector3(0.0, 10.0, 0.0)))
        navigation.press("W", Motion.AHEAD)
        navigation.advance(seconds = 0.1)
        val down = navigation.camera.eye
        navigation.show(Camera(eye = Vector3(0.0, -10.0, 0.0)))
        navigation.advance(seconds = 0.1)
        val up = navigation.camera.eye

        // then
        // the top of the picture is away from the viewer in both, so ahead is its top looking down, and its bottom looking up
        assert(down.z < 0.0)
        assert(up.z > 0.0)
    }

    @Test
    fun `should look from where the user is taken and return home from there`() {
        // given
        val there = Camera(eye = Vector3(3.0, 1.0, 2.0), target = Vector3(0.0, 1.0, 0.0))

        // when
        navigation.show(home, to = there)
        val taken = navigation.camera
        navigation.returnHome()
        navigation.advance(seconds = 10.0)

        // then
        assert(taken == there)
        assert(navigation.camera == home)
    }

    @Test
    fun `should glide around what is looked at and not through it`() {
        // given
        val behind = Camera(eye = Vector3(0.0, 0.0, -10.0))

        // when
        navigation.show(home, to = behind, glide = true)
        val cameras = List(100) {
            navigation.camera.also { navigation.advance(seconds = 0.05) }
        }

        // then
        assert(cameras.first().eye isAt home.eye)
        assert(cameras.last() == behind)
        assert(cameras.all { it.eye.length in 9.999..10.001 })
        assert(cameras.zipWithNext().all { [a, b] -> (a.eye - b.eye).length < 3.0 })
        assert(!navigation.gliding)
    }

    @Test
    fun `should glide the shorter way around`() {
        // given
        // to the left and to the right of looking towards the viewer, where the angle jumps
        navigation.show(Camera(eye = Vector3(1.0, 0.0, -10.0)))

        // when
        navigation.show(home, to = Camera(eye = Vector3(-1.0, 0.0, -10.0)), glide = true)
        val cameras = List(100) {
            navigation.camera.also { navigation.advance(seconds = 0.05) }
        }

        // then
        assert(cameras.all { it.eye.z < -9.0 })
    }

    @Test
    fun `should let the user take over while gliding`() {
        // given
        navigation.show(home, to = Camera(eye = Vector3(10.0, 0.0, 0.0)), glide = true)
        navigation.advance(seconds = 0.5)
        val midway = navigation.camera

        // when
        navigation.zoom(0.5)
        val zoomed = navigation.camera
        navigation.advance(seconds = 10.0)

        // then
        assert(zoomed.eye isAt midway.eye * 0.5)
        assert(navigation.camera == zoomed)
        assert(!navigation.gliding)
    }

}

private infix fun Vector3.isAt(other: Vector3) = (this - other).length < 1e-9
