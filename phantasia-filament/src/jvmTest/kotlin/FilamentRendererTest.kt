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

package com.xemantic.phantasia.filament

import com.xemantic.kotlin.test.assert
import com.xemantic.phantasia.Camera
import com.xemantic.phantasia.Color
import com.xemantic.phantasia.Material
import com.xemantic.phantasia.Movement
import com.xemantic.phantasia.Pose
import com.xemantic.phantasia.Scene
import com.xemantic.phantasia.ShaderMaterial
import com.xemantic.phantasia.Sun
import com.xemantic.phantasia.Surroundings
import com.xemantic.phantasia.around
import com.xemantic.phantasia.box
import com.xemantic.phantasia.scene
import com.xemantic.phantasia.sphere
import com.xemantic.phantasia.spinning
import io.github.erkko68.filament.Engine
import org.openrndr.extra.shaderphrases.noise.fhash12Phrase
import org.openrndr.extra.shaderphrases.noise.fhash13Phrase
import org.openrndr.extra.shaderphrases.noise.simplex12
import org.openrndr.extra.shaderphrases.noise.simplex13
import org.openrndr.math.Vector3
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class FilamentRendererTest {

    // an engine drawing nothing: the machines of the workflows have no graphics card.
    // A failure of Filament aborts the process, so what is left undestroyed ends the test run
    @Test
    fun `should render a frame and release all it made with the engine`() {
        // given
        val engine = Engine.create(Engine.Backend.NOOP)!!
        val swapChain = engine.createSwapChain(64, 64)
        val renderer = FilamentRenderer(engine, swapChain)

        // when
        val rendered = renderer.render(scene {}, width = 64, height = 64)
        renderer.close()

        // then
        assert(rendered)
        engine.destroy(swapChain)
        Engine.destroy(engine)
    }

    @Test
    fun `should replace a scene by another one and release all it made with the engine`() {
        // given
        val engine = Engine.create(Engine.Backend.NOOP)!!
        val swapChain = engine.createSwapChain(64, 64)
        val renderer = FilamentRenderer(engine, swapChain)
        val scenes = listOf(
            scene { part("ball", sphere(radius = 1.0)) },
            scene { sun = null; part("ball", sphere(radius = 2.0)); part("other", sphere(radius = 1.0)) },
            scene {},
            scene { part("ball", sphere(radius = 1.0)) }
        )

        // when
        val rendered = scenes.flatMap { scene -> List(2) { renderer.render(scene, width = 64, height = 64) } }
        renderer.close()

        // then
        assert(rendered.all { it })
        engine.destroy(swapChain)
        Engine.destroy(engine)
    }

    @Test
    fun `should flip the rows`() {
        // when
        val flipped = byteArrayOf(1, 2, 3, 4, 5, 6).flipped(rowSize = 2)

        // then
        assert(flipped.toList() == listOf<Byte>(5, 6, 3, 4, 1, 2))
    }

    /** Asked for the average color of a square, as Filament dithers each frame in another way. */
    private class Picture(private val pixels: ByteArray, private val size: Int) {
        fun green(x: Int, y: Int) = pixels[(y * size + x) * 4 + 1].toUByte().toInt()

        fun at(x: Double, y: Double): List<Int> {
            val columns = (x * size).toInt().let { it - 2..it + 2 }
            val rows = (y * size).toInt().let { it - 2..it + 2 }
            return List(3) { channel ->
                rows.flatMap { row -> columns.map { pixels[(row * size + it) * 4 + channel].toUByte().toInt() } }.average().toInt()
            }
        }
    }

    private fun Picture.darkest() = (0..<100).minOf { y -> (0..<100).minOf { x -> green(x, y) } }

    // null anywhere but on macOS: without a graphics card the default backend aborts the process, and any Mac has one
    private fun picture(scene: Scene, camera: Camera = scene.camera, time: Duration = Duration.ZERO): Picture? {
        if (!System.getProperty("os.name").startsWith("Mac")) return null
        val size = 100
        val engine = Engine.create()!!
        val pixels = engine.renderOffscreen(scene, size, size, camera, time = time)
        Engine.destroy(engine)
        return Picture(pixels, size)
    }

    @Test
    fun `should draw the background in the color of the scene`() {
        // when
        val picture = picture(scene { background = Color(0x3366CC) }) ?: return

        // then
        val [red, green, blue] = picture.at(0.5, 0.5)
        assert(red in 49..53)
        assert(green in 100..104)
        assert(blue in 202..206)
    }

    @Test
    fun `should draw a sphere of its color over the background and lit from the side of the sun`() {
        // given
        val scene = scene {
            background = Color(0x0000FF)
            camera = Camera(eye = Vector3(0.0, 0.0, 4.0))
            sun = Sun(from = Vector3(-1.0, 0.0, 0.5))
            part("ball", sphere(radius = 1.0)) { material = Material(Color(0xFF0000)) }
        }

        // when
        val picture = picture(scene) ?: return

        // then
        val corner = picture.at(0.05, 0.05)
        val left = picture.at(0.3, 0.5)
        val right = picture.at(0.7, 0.5)
        assert(corner[2] > 250 && corner[0] < 5)
        assert(left[0] > 200 && left[2] < left[0] * 0.6)
        assert(right[0] > 20 && right[0] < left[0] * 0.7 && right[2] < right[0] * 0.5)
    }

    @Test
    fun `should have no pixel darker than both the sphere and the background along its edge`() {
        // given
        val scene = scene {
            background = Color.WHITE
            sun = Sun(from = Vector3(0.0, 0.0, 1.0))
            camera = Camera(eye = Vector3(0.0, 0.0, 4.0))
            part("ball", sphere(radius = 1.0)) { material = Material(Color.WHITE, roughness = 1.0) }
        }

        // when
        val picture = picture(scene) ?: return

        // then
        val inside = picture.at(0.5, 0.2)[1]
        assert(picture.darkest() > inside * 0.6)
    }

    @Test
    fun `should paint each part with its own shader and parameters`() {
        // given
        fun flat(color: Color) = ShaderMaterial(
            """
            void material(inout MaterialInputs material) {
                prepareMaterial(material);
                material.baseColor.rgb = materialParams.tint;
            }
            """,
            parameters = mapOf("tint" to color),
            shading = ShaderMaterial.Shading.UNLIT
        )
        val ball = sphere(radius = 1.0)
        val scene = scene {
            camera = Camera(eye = Vector3(0.0, 0.0, 6.0))
            part("red", ball) { material = flat(Color(0xFF0000)); position = Vector3(-1.2, 0.0, 0.0) }
            part("green", ball) { material = flat(Color(0x00FF00)); position = Vector3(1.2, 0.0, 0.0) }
        }

        // when
        val picture = picture(scene) ?: return

        // then
        val [red, green] = listOf(picture.at(0.26, 0.5), picture.at(0.74, 0.5))
        assert(red[0] > 200 && red[1] < 80 && red[2] < 80)
        assert(green[1] > 200 && green[0] < 80 && green[2] < 80)
    }

    @Test
    fun `should have what is higher at the top and what is to the right at the right`() {
        // given
        val scene = scene {
            camera = Camera(eye = Vector3(0.0, 0.0, 6.0))
            part("ball", sphere(radius = 0.5)) { position = Vector3(1.2, 1.2, 0.0) }
        }

        // when
        val picture = picture(scene) ?: return

        // then
        assert(picture.at(0.74, 0.26)[1] > 50)
        assert(picture.at(0.26, 0.26)[1] < 5)
        assert(picture.at(0.74, 0.74)[1] < 5)
    }

    @Test
    fun `should look straight down with what is farther away at the top`() {
        // given
        val scene = scene { part("ball", sphere(radius = 0.5)) { position = Vector3(0.0, 0.0, -1.2) } }

        // when
        val picture = picture(scene, Camera(eye = Vector3(0.0, 6.0, 0.0))) ?: return

        // then
        assert(picture.at(0.5, 0.26)[1] > 50)
        assert(picture.at(0.5, 0.74)[1] < 5)
    }

    @Test
    fun `should tell the shaders of both functions the time`() {
        // given
        val scene = scene {
            camera = Camera(eye = Vector3(0.0, 0.0, 6.0))
            part("ball", sphere(radius = 0.5)) {
                material = ShaderMaterial(
                    vertex = "void materialVertex(inout MaterialVertexInputs material) { material.worldPosition.x += materialParams.time; }",
                    fragment = """
                        void material(inout MaterialInputs material) {
                            prepareMaterial(material);
                            material.baseColor.rgb = materialParams.time > 1.0 ? vec3(1.0, 0.0, 0.0) : vec3(0.0, 1.0, 0.0);
                        }
                    """,
                    shading = ShaderMaterial.Shading.UNLIT
                )
            }
        }

        // when
        val before = picture(scene) ?: return
        val after = picture(scene, time = 1200.milliseconds)!!

        // then
        val [start, end] = listOf(before.at(0.5, 0.5), after.at(0.74, 0.5))
        assert(start[1] > 200 && start[0] < 80)
        assert(end[0] > 200 && end[1] < 80)
        assert(after.at(0.5, 0.5).max() < 5)
    }

    @Test
    fun `should draw a part turned and scaled`() {
        // given
        val scene = scene {
            camera = Camera(eye = Vector3(0.0, 0.0, 6.0))
            // long to the right, then turned to be long upwards
            part("pole", box(1.0, 1.0, 1.0)) {
                scale = Vector3(4.0, 0.4, 0.4)
                rotation = around(Vector3.UNIT_Z, degrees = 90.0)
            }
        }

        // when
        val picture = picture(scene) ?: return

        // then
        assert(picture.at(0.5, 0.2).max() > 50)
        assert(picture.at(0.5, 0.8).max() > 50)
        assert(picture.at(0.2, 0.5).max() < 5)
        assert(picture.at(0.8, 0.5).max() < 5)
    }

    @Test
    fun `should tell the shaders the time as exactly after an hour`() {
        // given
        val scene = scene {
            part("ball", sphere(radius = 1.0)) {
                material = ShaderMaterial(
                    """
                    void material(inout MaterialInputs material) {
                        prepareMaterial(material);
                        material.baseColor.rgb = vec3(abs(materialParams.time - 3601.02) < 0.005 ? 1.0 : 0.0);
                    }
                    """,
                    shading = ShaderMaterial.Shading.UNLIT
                )
            }
        }

        // when
        val picture = picture(scene, time = 3601.seconds + 20.milliseconds) ?: return

        // then
        assert(picture.at(0.5, 0.5).min() > 200)
    }

    @Test
    fun `should draw what a shader moves into the picture from outside of it`() {
        // given
        val scene = scene {
            camera = Camera(eye = Vector3(0.0, 0.0, 6.0))
            part("ball", sphere(radius = 1.0)) {
                position = Vector3(50.0, 0.0, 0.0)
                material = ShaderMaterial(
                    vertex = "void materialVertex(inout MaterialVertexInputs material) { material.worldPosition.x -= 50.0; }",
                    fragment = "void material(inout MaterialInputs material) { prepareMaterial(material); }",
                    shading = ShaderMaterial.Shading.UNLIT
                )
            }
        }

        // when
        val picture = picture(scene) ?: return

        // then
        assert(picture.at(0.5, 0.5).min() > 200)
    }

    @Test
    fun `should mix a color multiplied by its alpha with the part behind`() {
        ShaderMaterial.Shading.entries.filter { it == ShaderMaterial.Shading.LIT || it == ShaderMaterial.Shading.UNLIT }.forEach { shading ->
            // given
            fun red(alpha: Double) = ShaderMaterial(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    material.baseColor = vec4(1.0, 0.0, 0.0, 1.0) * materialParams.alpha;
                }
                """,
                parameters = mapOf("alpha" to alpha),
                shading = shading,
                blending = ShaderMaterial.Blending.FADE
            )
            val scene = scene {
                camera = Camera(eye = Vector3(0.0, 0.0, 6.0))
                part("wall", box(8.0, 8.0, 0.1)) { material = Material(Color(0x308030)); position = Vector3(0.0, 0.0, -1.0) }
                listOf(0.0, 0.25, 0.75).forEachIndexed { index, alpha ->
                    part("pane $index", box(1.0, 1.0, 0.1)) { material = red(alpha); position = Vector3(index * 1.5 - 1.5, 0.0, 0.0) }
                }
            }

            // when
            val picture = picture(scene) ?: return

            // then
            val [none, little, much] = listOf(0.2, 0.5, 0.8).map { picture.at(it, 0.5) }
            assert(none[1] > none[0])
            assert(little[0] > none[0] + 30 && little[1] < none[1])
            assert(much[0] > little[0] + 30 && much[1] < little[1] - 20)
        }
    }

    @Test
    fun `should reflect the surroundings in metal where they are`() {
        // given
        val scene = scene {
            sun = null
            camera = Camera(eye = Vector3(0.0, 0.0, 4.0))
            // red from the right, green from above, blue from behind the viewer
            surroundings = Surroundings { Vector3(maxOf(it.x, 0.0), maxOf(it.y, 0.0), maxOf(it.z, 0.0)) * 10.0 }
            part("ball", sphere(radius = 1.0)) { material = Material(Color.WHITE, roughness = 0.05, metallic = 1.0) }
        }

        // when
        val picture = picture(scene) ?: return

        // then
        val [middle, right, left, top] = listOf(picture.at(0.5, 0.5), picture.at(0.72, 0.5), picture.at(0.28, 0.5), picture.at(0.5, 0.28))
        assert(middle[2] > 150 && middle[2] > middle[0] + 50)
        assert(right[0] > 150 && right[0] > left[0] + 50)
        assert(top[1] > 150 && top[1] > middle[1] + 50)
    }

    @Test
    fun `should light what is not of metal from where the surroundings are bright`() {
        // given
        fun picture(strength: Double) = picture(scene {
            sun = null
            camera = Camera(eye = Vector3(0.0, 0.0, 4.0))
            surroundings = Surroundings(strength) { Vector3.ONE * maxOf(it.x, 0.0) * 4.0 }
            part("ball", sphere(radius = 1.0)) { material = Material(Color.WHITE, roughness = 1.0) }
        })

        // when
        val picture = picture(strength = 1.0) ?: return
        val dim = picture(strength = 0.2)!!

        // then
        val [right, left] = listOf(picture.at(0.7, 0.5)[1], picture.at(0.3, 0.5)[1])
        assert(right > left + 60)
        assert(dim.at(0.7, 0.5)[1] < right * 0.7)
    }

    @Test
    fun `should have what moves where it is at the time`() {
        // given
        val scene = scene {
            camera = Camera(eye = Vector3(0.0, 0.0, 6.0))
            group("arm") {
                movement = spinning(turns = 0.25, axis = Vector3.UNIT_Z)
                part("ball", sphere(radius = 0.4)) { position = Vector3(1.5, 0.0, 0.0) }
            }
        }

        // when
        val before = picture(scene) ?: return
        val after = picture(scene, time = 1.seconds)!!

        // then
        assert(before.at(0.8, 0.5)[1] > 50 && before.at(0.5, 0.2)[1] < 5)
        assert(after.at(0.8, 0.5)[1] < 5 && after.at(0.5, 0.2)[1] > 50)
    }

    @Test
    fun `should cast a shadow unless told not to`() {
        // given
        fun picture(casts: Boolean) = picture(scene {
            camera = Camera(eye = Vector3(0.0, 0.0, 8.0))
            sun = Sun(from = Vector3(1.0, 0.0, 1.0))
            part("wall", box(8.0, 8.0, 0.1)) { material = Material(Color.WHITE, roughness = 1.0) }
            part("ball", sphere(radius = 0.5)) { position = Vector3(0.0, 0.0, 1.5); castsShadow = casts }
        })

        // when
        val shadow = picture(casts = true) ?: return
        val none = picture(casts = false)!!

        // then
        val place = 0.5 - 1.5 / 6.6
        assert(shadow.at(place, 0.5)[1] < none.at(place, 0.5)[1] - 50)
    }

    @Test
    fun `should render on after a movement failed`() {
        // given
        val engine = Engine.create(Engine.Backend.NOOP)!!
        val swapChain = engine.createSwapChain(64, 64)
        val renderer = FilamentRenderer(engine, swapChain)
        val scene = scene { part("ball", sphere(1.0)) { movement = Movement { require(it != 1.0) { "boom" }; Pose() } } }

        // when
        val failure = assertFailsWith<IllegalArgumentException> { renderer.render(scene, 64, 64, time = 1.seconds) }
        val rendered = renderer.render(scene, 64, 64, time = 2.seconds)
        renderer.close()

        // then
        assert("boom" in failure.message!!)
        assert(rendered)
        engine.destroy(swapChain)
        Engine.destroy(engine)
    }

    @Test
    fun `should have the light of a surface as much as comes from the half of the surroundings it faces`() {
        // given
        fun FloatArray.on(normal: Vector3): Double {
            val [x, y, z] = normal
            val base = listOf(1.0, y, z, x, x * y, y * z, 3 * z * z - 1, z * x, x * x - y * y)
            return base.indices.sumOf { base[it] * this[it * 3] }
        }

        // when
        val even = paint { Vector3.ONE }.irradiance
        val above = paint { Vector3.ONE * maxOf(it.y, 0.0) }.irradiance

        // then
        assert(abs(even.on(Vector3.UNIT_X) - 1) < 1e-3)
        // of the cosine squared over the half of a ball, divided by PI
        assert(abs(above.on(Vector3.UNIT_Y) - 2.0 / 3) < 0.01)
        assert(abs(above.on(-Vector3.UNIT_Y)) < 0.01)
    }

    @Test
    fun `should have what is emissive bright without any light and as bright as told`() {
        // given
        fun lamp(emissive: Double) = scene {
            sun = null
            surroundings = Surroundings { Vector3.ZERO }
            camera = Camera(eye = Vector3(0.0, 0.0, 4.0))
            part("lamp", sphere(radius = 1.0)) { material = Material(Color(0x008000), emissive = emissive) }
        }

        // when
        val [dark, dim, bright] = listOf(0.0, 1.0, 3.0).map { picture(lamp(it))?.at(0.5, 0.5) ?: return }

        // then
        assert(dark.all { it < 5 })
        assert(dim[1] in 110..140 && dim[0] < 40)
        assert(bright[1] > dim[1] + 50)
    }

    // of orx-shader-phrases, which are written for the shaders of OPENRNDR
    @Test
    fun `should paint the noise of orx without steps`() {
        // given
        val scenes = listOf(simplex12 to "simplex12(p.xy)", simplex13 to "simplex13(p)").map { [phrase, noise] ->
            scene {
                camera = Camera(eye = Vector3(0.0, 0.0, 2.0))
                part("wall", box(4.0, 4.0, 0.1)) {
                    material = ShaderMaterial(
                        phrase + """
                        void material(inout MaterialInputs material) {
                            prepareMaterial(material);
                            vec3 p = getUserWorldPosition() * 2.0;
                            material.baseColor.rgb = vec3(0.5 + 0.5 * $noise);
                        }
                        """,
                        shading = ShaderMaterial.Shading.UNLIT
                    )
                }
            }
        }

        scenes.forEach { scene ->
            // when
            val picture = picture(scene) ?: return

            // then
            val greens = List(100) { y -> List(100) { x -> picture.green(x, y) } }
            val step = greens.maxOf { row -> row.zipWithNext { a, b -> abs(a - b) }.max() }
            assert(greens.flatten().max() - greens.flatten().min() > 90)
            assert(step < 60)
        }
    }

    @Test
    fun `should compile the phrases of orx for the web`() {
        // given
        val scene = scene {
            part("ball", sphere(radius = 1.0)) {
                material = ShaderMaterial(simplex12 + simplex13 + fhash12Phrase + fhash13Phrase + """
                    void material(inout MaterialInputs material) {
                        prepareMaterial(material);
                        vec3 p = getUserWorldPosition();
                        material.roughness = simplex12(p.xy) * simplex13(p) * fhash12(p.xy) * fhash13(p);
                    }
                """)
            }
        }

        // when
        val web = MaterialCompiler.forWeb().compiled(scene)

        // then
        assert(web.toJson().length > 1000)
    }

}
