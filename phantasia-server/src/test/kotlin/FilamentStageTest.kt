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

package com.xemantic.phantasia.server

import com.xemantic.kotlin.test.assert
import com.xemantic.phantasia.Camera
import com.xemantic.phantasia.Color
import com.xemantic.phantasia.Movement
import com.xemantic.phantasia.Pose
import com.xemantic.phantasia.ShaderMaterial
import com.xemantic.phantasia.scene
import com.xemantic.phantasia.sphere
import io.github.erkko68.filament.Engine
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.openrndr.math.Vector3
import java.awt.EventQueue
import java.awt.Frame
import java.awt.event.InputEvent
import java.awt.event.MouseEvent
import java.awt.event.WindowEvent
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class FilamentStageTest {

    private fun now() = TimeSource.Monotonic.markNow()

    @Test
    fun `should render a PNG of the given size`() = runBlocking {
        FilamentStage(Engine.Backend.NOOP).use { stage ->
            // when
            val image = stage.render(scene {}, width = 40, height = 30)

            // then
            val decoded = ImageIO.read(ByteArrayInputStream(image.bytes))
            assert(decoded.width == 40)
            assert(decoded.height == 30)
            assert(!stage.visible)
        }
    }

    @Test
    fun `should refuse a size aborting the process and render on`() = runBlocking {
        FilamentStage(Engine.Backend.NOOP).use { stage ->
            // when
            assertFailsWith<IllegalArgumentException> { stage.render(scene {}, width = 0, height = 30) }
            assertFailsWith<IllegalArgumentException> { stage.render(scene {}, width = 40, height = 1_000_000) }
            val image = stage.render(scene {}, width = 40, height = 30)

            // then
            assert(image.width == 40)
        }
    }

    // on macOS only: without a graphics card the default backend aborts the process, and any Mac has one
    @Test
    fun `should render in the colors of the scene`() = runBlocking {
        if (!System.getProperty("os.name").startsWith("Mac")) return@runBlocking
        FilamentStage().use { stage ->
            // when
            val image = stage.render(scene { background = Color(0x3366CC) }, width = 16, height = 16)

            // then
            val color = java.awt.Color(ImageIO.read(ByteArrayInputStream(image.bytes)).getRGB(8, 8))
            // Filament dithers each frame in another way
            assert(color.red in 49..53)
            assert(color.green in 100..104)
            assert(color.blue in 202..206)
        }
    }

    // on macOS only, as above: it opens a window for a moment.
    // Rendering before the surface is attached aborts the process, which ends the test run
    @Test
    fun `should show the window again after the user closed it`() = runBlocking {
        if (!System.getProperty("os.name").startsWith("Mac")) return@runBlocking
        FilamentStage().use { stage ->
            repeat(3) {
                // when
                stage.show(scene {}, "test", now())
                val shown = stage.look(scene {})
                delay(200) // some frames
                EventQueue.invokeAndWait {
                    val frame = Frame.getFrames().single { it.isVisible }
                    frame.dispatchEvent(WindowEvent(frame, WindowEvent.WINDOW_CLOSING))
                }
                val closed = stage.look(scene {})

                // then
                assert(shown != null)
                assert(closed == null)
                assert(!stage.visible)
            }
        }
    }

    // on macOS only, as above
    @Test
    fun `should look from where the user dragged the scene to`() = runBlocking {
        if (!System.getProperty("os.name").startsWith("Mac")) return@runBlocking
        FilamentStage().use { stage ->
            // given
            val scene = scene {}
            stage.show(scene, "test", now())
            val before = stage.look(scene)!!.camera

            // when
            EventQueue.invokeAndWait {
                val canvas = Frame.getFrames().single { it.isVisible }.components.single()
                fun mouse(id: Int, x: Int) = canvas.dispatchEvent(
                    MouseEvent(canvas, id, 0, InputEvent.BUTTON1_DOWN_MASK, x, 50, 1, false, MouseEvent.BUTTON1)
                )
                mouse(MouseEvent.MOUSE_PRESSED, x = 50)
                mouse(MouseEvent.MOUSE_DRAGGED, x = 150)
            }
            val dragged = stage.look(scene)!!.camera
            val changed = scene { background = Color.WHITE }
            stage.update(changed, now())
            val updated = stage.look(changed)!!.camera
            stage.show(changed, "test", now())
            val shown = stage.look(changed)!!.camera

            // then
            assert(before == scene.camera)
            assert(dragged != before)
            assert(updated == dragged)
            assert(shown == changed.camera)
        }
    }

    // on macOS only, as above
    @Test
    fun `should look from where the user is taken once they are there`() = runBlocking {
        if (!System.getProperty("os.name").startsWith("Mac")) return@runBlocking
        FilamentStage().use { stage ->
            // given
            val scene = scene {}
            val there = Camera(eye = Vector3(3.0, 1.0, -2.0))
            stage.show(scene, "test", now())

            // when
            stage.show(scene, "test", now(), camera = there, glide = true)

            // then
            assert(stage.look(scene)!!.camera == there)
        }
    }

    // on macOS only, as above
    @Test
    fun `should look at the scene at the time it is in the window`() = runBlocking {
        if (!System.getProperty("os.name").startsWith("Mac")) return@runBlocking
        FilamentStage().use { stage ->
            // given
            val scene = scene {
                part("ball", sphere(radius = 1.0)) {
                    material = ShaderMaterial(
                        """
                        void material(inout MaterialInputs material) {
                            prepareMaterial(material);
                            material.baseColor.rgb = vec3(materialParams.time > 60.0 ? 1.0 : 0.0);
                        }
                        """,
                        shading = ShaderMaterial.Shading.UNLIT
                    )
                }
            }

            // when
            stage.show(scene, "test", since = now() - 100.seconds)
            val sight = stage.look(scene)!!

            // then
            val image = ImageIO.read(ByteArrayInputStream(sight.image.bytes))
            val middle = java.awt.Color(image.getRGB(image.width / 2, image.height / 2))
            assert(sight.time > 100.seconds)
            assert(middle.red > 200)
        }
    }

    // on macOS only, as above
    @Test
    fun `should show the next scene after a movement failed in the window`() = runBlocking {
        if (!System.getProperty("os.name").startsWith("Mac")) return@runBlocking
        FilamentStage().use { stage ->
            // given
            val failing = scene { part("ball", sphere(1.0)) { movement = Movement { require(it < 0.05) { "boom" }; Pose() } } }
            stage.show(failing, "test", now())
            delay(300) // some frames
            val failure = assertFailsWith<IllegalArgumentException> { stage.look(failing) }

            // when
            val fine = scene { background = Color.WHITE }
            stage.update(fine, now())
            delay(100)

            // then
            assert("boom" in failure.message!!)
            assert(stage.look(fine) != null)
        }
    }

}
