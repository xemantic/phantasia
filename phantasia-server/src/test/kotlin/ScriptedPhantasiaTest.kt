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
import com.xemantic.phantasia.Scene
import com.xemantic.phantasia.api.Execution
import com.xemantic.phantasia.api.Image
import com.xemantic.phantasia.api.Point
import com.xemantic.phantasia.api.Viewpoint
import com.xemantic.phantasia.filament.CompiledShaders
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.openrndr.math.Vector3
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlin.time.TimeMark

private class FakeStage : Stage {

    var inWindow: Scene? = null
    var rendered: Scene? = null
    var camera: Camera? = null
    val cameras = mutableListOf<Camera>()

    // a PNG, all of the color of the number
    private fun picture(width: Int, height: Int, number: Int) = ByteArrayOutputStream().also {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        image.setRGB(0, 0, width, height, IntArray(width * height) { number }, 0, width)
        ImageIO.write(image, "png", it)
    }.toByteArray()

    // where the user went, null for the camera of the scene
    var moved: Camera? = null

    override val visible get() = inWindow != null

    override suspend fun check(scene: Scene) {
        require(scene.parts.none { it.name == "broken" }) { "It is broken" }
    }

    override suspend fun compileForWeb(scene: Scene): CompiledShaders {
        rendered = scene
        return CompiledShaders.fromJson("{}")
    }

    override suspend fun render(scene: Scene, width: Int, height: Int, camera: Camera, time: Duration): Image {
        this.time = time
        rendered = scene
        this.camera = camera
        cameras += camera
        return Image(picture(width, height, cameras.size), width, height)
    }

    var glided = false
    var time: Duration? = null
    var since: TimeMark? = null

    override suspend fun show(scene: Scene, title: String, since: TimeMark, camera: Camera?, glide: Boolean) {
        this.since = since
        inWindow = scene
        moved = camera
        glided = glide
    }

    override suspend fun update(scene: Scene, since: TimeMark) {
        this.since = since
        inWindow = scene
    }

    override suspend fun look(scene: Scene): Sight? =
        if (visible) Sight(Image(byteArrayOf(), 4, 3), moved ?: scene.camera, since!!.elapsedNow()) else null

    override fun close() {}

}

class ScriptedPhantasiaTest {

    private val red = "scene { background = Color(0xFF0000) }"
    private val blue = "scene { background = Color(0x0000FF) }"

    private val stage = FakeStage()

    private val phantasia = ScriptedPhantasia(stage)

    @AfterTest
    fun close() = phantasia.close()

    @Test
    fun `should export the scripts of a scene as one with the title given`() = runBlocking {
        // given
        val phantasia = ScriptedPhantasia(stage, toWeb = { title, script, shaders -> "$title|$script|$shaders" })
        phantasia.execute("import kotlin.math.*\nval size = abs(-1.0)")
        phantasia.execute("scene { part(\"ball\", sphere(size)) }", scene = "ball")

        // when
        val page = phantasia.export("ball", title = "A ball")
        val missing = assertFailsWith<IllegalArgumentException> { phantasia.export("missing") }
        phantasia.close()

        // then
        assert(page == "A ball|import kotlin.math.*\nval size = abs(-1.0)\nscene { part(\"ball\", sphere(size)) }|{}")
        assert("No scene 'missing'" in missing.message!!)
    }

    @Test
    fun `should start with an empty draft shown to no one`() = runBlocking {
        // when
        val scenes = phantasia.scenes()
        phantasia.render()

        // then
        assert(scenes.map { it.name } == listOf("draft"))
        assert(!scenes[0].shown)
        assert(phantasia.look() == null)
        assert(stage.rendered!!.background == Color.BLACK)
    }

    @Test
    fun `should keep the scene a script evaluates to`() = runBlocking {
        // when
        val execution = phantasia.execute(red)
        phantasia.render()

        // then
        assert(execution == Execution.Success(value = "Scene", scene = "draft"))
        assert(stage.rendered!!.background == Color(0xFF0000))
    }

    @Test
    fun `should change no scene by a script failing or evaluating to something else`() = runBlocking {
        // given
        phantasia.execute(red)

        // when
        val notCompiled = phantasia.execute("scene { backgroud = Color.BLACK }")
        val thrown = phantasia.execute("""error("boom")""")
        val number = phantasia.execute("6 * 7")
        phantasia.render()

        // then
        assert("backgroud" in (notCompiled as Execution.Failure).message)
        assert("boom" in (thrown as Execution.Failure).message)
        assert(number == Execution.Success(value = "42"))
        assert(stage.rendered!!.background == Color(0xFF0000))
    }

    @Test
    fun `should change no scene by one which cannot be rendered`() = runBlocking {
        // given
        phantasia.execute(red)

        // when
        val execution = phantasia.execute("""scene { part("broken", sphere(radius = 1.0)) }""")
        phantasia.render()

        // then
        assert(execution == Execution.Failure("It is broken"))
        assert(stage.rendered!!.background == Color(0xFF0000))
    }

    @Test
    fun `should keep the declarations within a session only`() = runBlocking {
        // given
        phantasia.execute("val shade = 0.5")

        // when
        val same = phantasia.execute("scene { background = Color(shade, shade, shade) }")
        val other = phantasia.execute("shade", session = "other")
        val fresh = phantasia.execute("shade", session = null)

        // then
        assert(same is Execution.Success)
        assert(other is Execution.Failure)
        assert(fresh is Execution.Failure)
    }

    @Test
    fun `should reproduce a scene in a fresh session by its scripts`() = runBlocking {
        // given
        phantasia.execute("val shade = 0.5")
        phantasia.execute("nonsense")
        phantasia.execute("scene { background = Color(shade, 0.0, 0.0) }")

        // when
        val scripts = phantasia.scripts()
        phantasia.execute(scripts.joinToString("\n"), scene = "again", session = null)
        phantasia.render("again")

        // then
        assert(scripts == listOf("val shade = 0.5", "scene { background = Color(shade, 0.0, 0.0) }"))
        assert(stage.rendered!!.background == Color(0.5, 0.0, 0.0))
    }

    @Test
    fun `should keep a version while the draft changes`() = runBlocking {
        // given
        phantasia.execute(red)
        phantasia.keep("red")

        // when
        phantasia.execute(blue)
        phantasia.render("red")

        // then
        assert(stage.rendered!!.background == Color(0xFF0000))
        assert(phantasia.scripts("red") == listOf(red))
        assert(phantasia.scenes().map { it.name } == listOf("red", "draft"))
    }

    @Test
    fun `should update the window only by the scene shown`() = runBlocking {
        // given
        phantasia.execute(red)
        phantasia.show()

        // when
        phantasia.execute(blue, scene = "other")
        val afterOther = stage.inWindow!!.background
        phantasia.execute(blue)
        val afterShown = stage.inWindow!!.background

        // then
        assert(afterOther == Color(0xFF0000))
        assert(afterShown == Color(0x0000FF))
        assert(phantasia.look()!!.scene == "draft")
        assert(phantasia.scenes().single { it.shown }.name == "draft")
    }

    @Test
    fun `should not open again the window closed by the user when the scene changes`() = runBlocking {
        // given
        phantasia.show()
        stage.inWindow = null

        // when
        phantasia.execute(red)

        // then
        assert(stage.inWindow == null)
        assert(phantasia.look() == null)
        assert(phantasia.scenes().none { it.shown })
    }

    @Test
    fun `should look from the camera of the scene unless told where from`() = runBlocking {
        // given
        phantasia.execute(
            """
            scene {
                camera = Camera(eye = Vector3(0.0, 2.0, 6.0))
                part("ball", sphere(radius = 1.0)) { material = Material(Color(0xE0263C), roughness = 0.2) }
            }
            """
        )
        phantasia.show()

        // when
        phantasia.render()
        val own = stage.camera
        phantasia.render(viewpoint = Viewpoint(eye = Point(1.0, 2.0, 3.0), fieldOfView = 30.0))
        val told = stage.camera
        val look = phantasia.look()!!

        // then
        assert(own == Camera(eye = Vector3(0.0, 2.0, 6.0)))
        assert(told == Camera(eye = Vector3(1.0, 2.0, 3.0), fieldOfView = 30.0))
        assert(look.viewpoint == Viewpoint(eye = Point(0.0, 2.0, 6.0)))
    }

    @Test
    fun `should tell where the user went and leave them there until the scene is shown anew`() = runBlocking {
        // given
        phantasia.show()
        stage.moved = Camera(eye = Vector3(1.0, 2.0, 3.0), target = Vector3(0.0, 1.0, 0.0))

        // when
        phantasia.execute("scene { camera = Camera(eye = Vector3(0.0, 2.0, 6.0)) }")
        val updated = phantasia.look()!!.viewpoint
        phantasia.show()
        val shown = phantasia.look()!!.viewpoint

        // then
        assert(updated == Viewpoint(eye = Point(1.0, 2.0, 3.0), target = Point(0.0, 1.0, 0.0)))
        assert(shown == Viewpoint(eye = Point(0.0, 2.0, 6.0)))
    }

    @Test
    fun `should take the user to a viewpoint without changing the scene`() = runBlocking {
        // given
        val viewpoint = Viewpoint(eye = Point(1.0, 2.0, 3.0), fieldOfView = 30.0)
        phantasia.execute(red)
        val before = phantasia.scripts()

        // when
        phantasia.show(viewpoint = viewpoint)
        val look = phantasia.look()!!

        // then
        assert(look.viewpoint == viewpoint)
        assert(phantasia.scripts() == before)
    }

    @Test
    fun `should glide only within the scene the user sees already`() = runBlocking {
        // given
        phantasia.keep("other")

        // when
        phantasia.show()
        val opened = stage.glided
        phantasia.show()
        val again = stage.glided
        phantasia.show("other")
        val another = stage.glided

        // then
        assert(!opened)
        assert(again)
        assert(!another)
    }

    @Test
    fun `should not start the scene again by taking the user elsewhere in it`() = runBlocking {
        // given
        phantasia.show()
        delay(200)
        val before = phantasia.look()!!.time

        // when
        phantasia.show(viewpoint = Viewpoint(eye = Point(1.0, 2.0, 3.0)))
        val after = phantasia.look()!!.time

        // then
        assert(after > before)
    }

    @Test
    fun `should render the time asked for`() = runBlocking {
        // when
        phantasia.render(time = 3.seconds)

        // then
        assert(stage.time == 3.seconds)
    }

    @Test
    fun `should refuse a time before the scene started`() = runBlocking {
        // when
        val failure = assertFailsWith<IllegalArgumentException> { phantasia.render(time = (-1).seconds) }

        // then
        assert(failure.message == "The time is before the scene started: -1s")
    }

    @Test
    fun `should name the scenes there are when asked for another one`() = runBlocking {
        // when
        val failure = assertFailsWith<IllegalArgumentException> { phantasia.render("missing") }

        // then
        assert(failure.message == "No scene 'missing', there are: 'draft'")
    }

    @Test
    fun `should go on with the time when the scene changes unless it has been shown for hours`() = runBlocking {
        // given
        val clock = TestTimeSource()
        ScriptedPhantasia(stage, clock = clock).use { phantasia ->
            phantasia.show()

            // when
            clock += 10.minutes
            phantasia.execute(red)
            val soon = stage.since!!.elapsedNow()
            clock += 2.hours
            phantasia.execute(blue)
            val late = stage.since!!.elapsedNow()
            clock += 1.minutes
            phantasia.show()

            // then
            assert(soon == 10.minutes)
            assert(late == 0.minutes)
            assert(stage.since!!.elapsedNow() == 1.minutes)
        }
    }

    @Test
    fun `should warn about a shape turned inside out and keep the scene`() = runBlocking {
        // when
        val execution = phantasia.execute("""
            val box = box(1.0, 1.0, 1.0)
            scene { part("crate", Mesh(box.positions, box.normals.map { -it }, box.indices.reversed())) }
        """) as Execution.Success

        // then
        assert(execution.scene == "draft")
        assert(execution.warnings!!.startsWith("Shapes turned inside out") && "'crate'" in execution.warnings!!)
    }

    // the classes of a script are loaded when they are needed first, which is after its session is closed
    @Test
    fun `should have the movement and the surroundings of a script working after it ended`() = runBlocking {
        // given
        phantasia.execute("""
            fun wave(seconds: Double) = listOf(seconds).map { Vector3(0.0, it * 2, 0.0) }.single()
            scene {
                surroundings = Surroundings { listOf(it).map { up -> Vector3.ONE * up.length }.single() }
                part("ball", sphere(1.0)) { movement = Movement { if (it > 1) Pose(wave(it)) else Pose() } }
            }
        """)
        phantasia.render()

        // when
        val pose = stage.rendered!!.parts.single().at(3.0)

        // then
        assert(pose.position == Vector3(0.0, 6.0, 0.0))
        assert(stage.rendered!!.surroundings.light(Vector3.UNIT_X) == Vector3.ONE)
    }

    @Test
    fun `should render the views in rows of a single picture`() = runBlocking {
        // given
        val viewpoints = List(3) { Viewpoint(Point(it + 1.0, 0.0, 0.0)) }

        // when
        val image = phantasia.renderViews(viewpoints, time = 2.seconds, width = 20, height = 10)

        // then
        val picture = ImageIO.read(image.bytes.inputStream())
        assert(image.width == picture.width && image.height == picture.height)
        assert(image.width in 41..50 && image.height in 21..30)
        fun number(x: Int, y: Int) = picture.getRGB(x, y) and 0xffffff
        assert(number(0, 0) == 1 && number(image.width - 1, 0) == 2 && number(0, image.height - 1) == 3)
        assert(number(image.width - 1, image.height - 1) !in 1..3)
        assert(stage.cameras.map { it.eye.x } == listOf(1.0, 2.0, 3.0))
        assert(stage.time == 2.seconds)
    }

    @Test
    fun `should refuse no views or too many`() = runBlocking {
        // when
        val failures = listOf(0, 10).map { count ->
            assertFailsWith<IllegalArgumentException> { phantasia.renderViews(List(count) { Viewpoint(Point(1.0, 1.0, 1.0)) }) }
        }

        // then
        assert(failures.all { "from 1 to 9" in it.message!! })
        assert(stage.cameras.isEmpty())
    }

    @Test
    fun `should have the extensions of OPENRNDR for the scripts`() = runBlocking {
        // when
        val execution = phantasia.execute("""
            import org.openrndr.extra.color.spaces.*
            import org.openrndr.extra.easing.*
            import org.openrndr.extra.noise.*
            import org.openrndr.extra.shaderphrases.noise.*

            val height = simplex(7, Vector3(0.1, 0.2, 0.3)) + easeCubicInOut(0.5)
            scene {
                background = ColorOKLCHa(0.7, 0.1, 150.0).toRGBa()
                part("ball", sphere(1.0 + 0.1 * height)) {
                    material = ShaderMaterial(simplex13 + fhash12Phrase, mapOf("tint" to ColorOKLABa(0.5, 0.1, 0.1)))
                }
            }
        """.trimIndent())

        // then
        assert(execution is Execution.Success && execution.scene == "draft")
    }

    @Test
    fun `should tell the signatures of what a script can use`() = runBlocking {
        // when
        val surface = phantasia.lookUp("com.xemantic.phantasia.surface")
        val material = phantasia.lookUp("com.xemantic.phantasia.Material")
        val simplex = phantasia.lookUp("simplex")
        val similar = phantasia.lookUp("simple")
        val phrase = phantasia.lookUp("org.openrndr.extra.shaderphrases.noise.simplex13")
        val color = phantasia.lookUp("org.openrndr.color.ColorRGBa")
        val failures = listOf("ScriptedPhantasia", "KotlinCoreEnvironment", " ").map {
            assertFailsWith<IllegalArgumentException> { phantasia.lookUp(it) }
        }

        // then
        assert("fun surface(" in surface && "thickness: Double" in surface)
        assert("interface Material" in material && "fun Material(" in material && "emissive: Double" in material)
        assert("fun simplex(seed: Int, " in simplex)
        assert("org.openrndr.extra.noise.simplex\n" in similar && "org.openrndr.extra.shaderphrases.noise.simplex13\n" in similar)
        assert("val simplex13: String" in phrase)
        assert(surface.startsWith("// com.xemantic.phantasia.surface [page 1/1]\n") && "internal" !in surface)
        // its type parameter is reified, which hides it from Java
        assert("ColorRGBa.shiftHue(degrees: Double)" in phantasia.lookUp("shiftHue"))
        assert("fun toHSLa()" in color)
        assert("'ScriptedPhantasia'" in failures[0].message!!)
    }

}
