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

package com.xemantic.phantasia.cli

import com.github.ajalt.clikt.command.test
import com.github.ajalt.clikt.core.CliktError
import com.xemantic.kotlin.test.assert
import com.xemantic.phantasia.api.Annotation
import com.xemantic.phantasia.api.Area
import com.xemantic.phantasia.api.Execution
import com.xemantic.phantasia.api.Image
import com.xemantic.phantasia.api.Look
import com.xemantic.phantasia.api.Phantasia
import com.xemantic.phantasia.api.Point
import com.xemantic.phantasia.api.SceneInfo
import com.xemantic.phantasia.api.Viewpoint
import kotlinx.coroutines.runBlocking
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readByteArray
import kotlinx.io.writeString
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

class CommandsTest {

    private val calls = mutableListOf<String>()

    private var execution: Execution = Execution.Success(value = "Scene", scene = "draft")

    private var look: Look? = null

    private val phantasia = object : Phantasia {

        override suspend fun execute(script: String, scene: String, session: String?): Execution {
            calls += "execute $script|$scene|$session"
            return execution
        }

        override suspend fun keep(name: String, from: String) {
            calls += "keep $name|$from"
        }

        override suspend fun scenes() = listOf(
            SceneInfo("tree", Clock.System.now(), shown = false), SceneInfo("draft", Clock.System.now(), shown = true)
        )

        override suspend fun scripts(scene: String): List<String> =
            if (scene == "draft") listOf("import kotlin.math.*\nval a = 1", "import kotlin.math.*\nscene {}")
            else throw ServerException("No scene '$scene'")

        override suspend fun render(scene: String, viewpoint: Viewpoint?, time: Duration, width: Int, height: Int): Image {
            calls += "render $scene|$viewpoint|$time|$width|$height"
            return Image(byteArrayOf(1, 2, 3), width, height)
        }

        override suspend fun renderViews(viewpoints: List<Viewpoint>, scene: String, time: Duration, width: Int, height: Int): Image {
            calls += "views $scene|$viewpoints|$time|$width|$height"
            return Image(byteArrayOf(4, 5), width, height)
        }

        override suspend fun show(scene: String, viewpoint: Viewpoint?) {
            calls += "show $scene|$viewpoint"
        }

        override suspend fun lookUp(query: String, page: Int): String {
            calls += "lookUp $query|$page"
            return "fun $query()\n"
        }

        override suspend fun export(scene: String, title: String): String {
            calls += "export $scene|$title"
            return "<html>ż</html>"
        }

        override suspend fun look() = look

    }

    /** What happens between the looks at the watched files, the watching ending after the last one. */
    private val meanwhile = ArrayDeque<() -> Unit>()

    private val command = PhantasiaCommand(object : Outside {
        override fun phantasia(socket: String) = phantasia
        override suspend fun start(socket: String) = true.also { calls += "start $socket" }
        override suspend fun stop(socket: String) { calls += "stop $socket" }
        override val defaultSocket = "/default.sock"
        override fun input() = "from input"
        override suspend fun pause() = (meanwhile.removeFirstOrNull() ?: throw CliktError("enough"))()
    })

    private val file = Path(SystemTemporaryDirectory, "phantasia-cli-test-${Random.nextLong()}")

    private val directory = Path(SystemTemporaryDirectory, "phantasia-cli-test-${Random.nextLong()}")

    private fun Path.write(text: String) = SystemFileSystem.sink(this).buffered().use { it.writeString(text) }

    @AfterTest
    fun delete() {
        SystemFileSystem.delete(file, mustExist = false)
        if (SystemFileSystem.exists(directory)) {
            SystemFileSystem.list(directory).forEach { SystemFileSystem.delete(it) }
            SystemFileSystem.delete(directory)
        }
    }

    @Test
    fun `should execute a file on its own and an expression in the session`() = runBlocking {
        // given
        SystemFileSystem.sink(file).buffered().use { it.writeString("scene {} // ż") }

        // when
        val result = command.test(listOf("execute", "$file", "--scene", "tree"))
        command.test(listOf("execute", "-"))
        command.test(listOf("execute", "-e", "val a = 1"))
        command.test(listOf("execute", "-", "--session", "mine"))

        // then
        assert(result.statusCode == 0)
        assert(result.stdout == "Scene kept as 'draft'\n")
        assert(calls == listOf(
            "execute scene {} // ż|tree|null",
            "execute from input|draft|null",
            "execute val a = 1|draft|default",
            "execute from input|draft|mine"
        ))
    }

    @Test
    fun `should fail telling why when the script does`() = runBlocking {
        // given
        execution = Execution.Failure("unresolved reference: spher")

        // when
        val result = command.test(listOf("execute", "-"))

        // then
        assert(result.statusCode == 1)
        assert(result.stdout == "")
        assert("unresolved reference: spher" in result.stderr)
    }

    @Test
    fun `should print the value and the warnings apart`() = runBlocking {
        // given
        execution = Execution.Success(value = "42", warnings = "careful")

        // when
        val result = command.test(listOf("execute", "-e", "6 * 7"))

        // then
        assert(result.stdout == "42\n")
        assert(result.stderr == "careful\n")
    }

    @Test
    fun `should render to a file from where told`() = runBlocking {
        // when
        val result = command.test(listOf(
            "render", "tree", "-o", "$file", "--eye=-1,2,3.5", "--target", "0,1,0", "--fov", "30", "--time", "1.5s", "--size", "20x10"
        ))
        command.test(listOf("render", "-o", "$file"))

        // then
        assert(result.stdout == "$file\n")
        assert(calls == listOf(
            "render tree|${Viewpoint(Point(-1.0, 2.0, 3.5), Point(0.0, 1.0, 0.0), 30.0)}|1.5s|20|10",
            "render draft|null|0s|1024|768"
        ))
        val written = SystemFileSystem.source(file).buffered().use { it.readByteArray() }
        assert(written.toList() == listOf<Byte>(1, 2, 3))
    }

    @Test
    fun `should execute and render the scene from where told at once`() = runBlocking {
        // given
        execution = Execution.Success(value = "Scene", scene = "tree")

        // when
        val result = command.test(listOf(
            "execute", "-", "--scene", "tree", "-o", "$file", "--eye=-1,2,3.5", "--target", "0,1,0", "--fov", "30", "--time", "1.5s", "--size", "20x10"
        ))
        command.test(listOf("execute", "-", "--scene", "tree", "-o", "$file"))

        // then
        assert(result.statusCode == 0)
        assert(result.stdout == "Scene kept as 'tree'\n$file\n")
        assert(calls == listOf(
            "execute from input|tree|null",
            "render tree|${Viewpoint(Point(-1.0, 2.0, 3.5), Point(0.0, 1.0, 0.0), 30.0)}|1.5s|20|10",
            "execute from input|tree|null",
            "render tree|null|0s|1024|768"
        ))
        val written = SystemFileSystem.source(file).buffered().use { it.readByteArray() }
        assert(written.toList() == listOf<Byte>(1, 2, 3))
    }

    @Test
    fun `should not render when the script fails or evaluates to no scene`() = runBlocking {
        // when
        execution = Execution.Failure("unresolved reference: spher")
        val failed = command.test(listOf("execute", "-", "-o", "$file"))
        execution = Execution.Success(value = "42")
        val noScene = command.test(listOf("execute", "-", "-o", "$file"))

        // then
        assert(failed.statusCode == 1)
        assert(noScene.statusCode == 1)
        assert(noScene.stdout == "42\n")
        assert("no scene" in noScene.stderr)
        assert(calls.none { it.startsWith("render") })
        assert(!SystemFileSystem.exists(file))
    }

    @Test
    fun `should tell what the user sees as options to render the same`() = runBlocking {
        // given
        look = Look(
            scene = "tree",
            viewpoint = Viewpoint(Point(-1.23456789, 2.0, 3.0), Point(0.0, 1.0, 0.0), 40.0),
            time = 1500.milliseconds,
            image = Image(byteArrayOf(1), 1, 1),
            annotations = listOf(Annotation(Area(1, 2, 30, 40), parts = listOf("tree/apple 1"), comment = "bigger"))
        )

        // when
        val result = command.test(listOf("look", "-o", "$file"))
        val options = result.stdout.lines()[1].removePrefix("viewpoint: ").split(' ')
        val rendered = command.test(listOf("render", "-o", "$file") + options)

        // then
        assert(result.stdout == """
            scene: tree
            viewpoint: --eye=-1.2346,2.0,3.0 --target=0.0,1.0,0.0 --fov=40.0
            time: --time=1.5s
            marked: 30x40 at 1,2, parts: tree/apple 1, comment: bigger
            image: $file

        """.trimIndent())
        assert(rendered.statusCode == 0)
    }

    @Test
    fun `should tell that there is no window to look at`() = runBlocking {
        // when
        val result = command.test(listOf("look", "-o", "$file"))

        // then
        assert(result.statusCode == 1)
        assert("no window" in result.stderr)
        assert(!SystemFileSystem.exists(file))
    }

    @Test
    fun `should have an exit status of its own when there is no server`() = runBlocking {
        // given
        val command = PhantasiaCommand(object : Outside {
            override fun phantasia(socket: String) = throw NoServerException()
            override suspend fun start(socket: String) = throw NoServerException()
            override suspend fun stop(socket: String) = throw NoServerException()
            override val defaultSocket = "/default.sock"
            override fun input() = ""
            override suspend fun pause() = Unit
        })

        // when
        val results = listOf("scenes", "start", "stop", "watch $SystemTemporaryDirectory").map { command.test(it.split(' ')) }

        // then
        assert(results.all { it.statusCode == 3 && "phantasia start" in it.stderr })
    }

    @Test
    fun `should call the other operations`() = runBlocking {
        // when
        command.test(listOf("start"))
        command.test(listOf("--socket", "/other.sock", "stop"))
        command.test(listOf("show"))
        command.test(listOf("show", "tree", "--eye", "1,2,3"))
        command.test(listOf("keep", "good"))
        val api = command.test(listOf("api", "simplex"))
        command.test(listOf("api", "simplex", "--page", "2"))
        val scenes = command.test(listOf("scenes"))
        val scripts = command.test(listOf("scripts"))
        val missing = command.test(listOf("scripts", "missing"))

        // then
        assert(calls == listOf(
            "start /default.sock", "stop /other.sock", "show draft|null",
            "show tree|${Viewpoint(Point(1.0, 2.0, 3.0))}", "keep good|draft",
            "lookUp simplex|1", "lookUp simplex|2"
        ))
        assert(api.stdout == "fun simplex()\n")
        assert(scenes.stdout == "tree\ndraft (shown)\n")
        assert(scripts.stdout == "import kotlin.math.*\nval a = 1\nscene {}\n")
        assert(missing.statusCode == 1)
        assert("No scene 'missing'" in missing.stderr)
    }

    @Test
    fun `should write a page titled as its file unless told otherwise`() = runBlocking {
        // when
        val result = command.test(listOf("export", "tree", "-o", "$file.html"))
        command.test(listOf("export", "-o", "$file.html", "--title", "A tree"))

        // then
        val page = SystemFileSystem.source(Path("$file.html")).buffered().use { it.readByteArray().decodeToString() }
        SystemFileSystem.delete(Path("$file.html"))
        assert(result.stdout == "$file.html\n")
        assert(page == "<html>ż</html>")
        assert(calls == listOf("export tree|${file.name}", "export draft|A tree"))
    }

    @Test
    fun `should execute a watched file at once and after each change of it`() = runBlocking {
        // given
        file.write("first")
        meanwhile += listOf({ }, { file.write("second") }, { }, { file.write("second") }, { }, { })

        // when
        val result = command.test(listOf("watch", "$file", "--scene", "tree"))

        // then
        assert(calls == listOf("execute first|tree|null", "execute second|tree|null"))
        assert(result.stdout == "${file.name}: Scene kept as 'draft'\n".repeat(2))
    }

    @Test
    fun `should execute only the scripts changed or added in a watched directory`() = runBlocking {
        // given
        SystemFileSystem.createDirectories(directory)
        Path(directory, "same.kts").write("same")
        Path(directory, "changed.kts").write("before")
        meanwhile += listOf(
            { Path(directory, "changed.kts").write("after") }, { },
            { Path(directory, "added.kts").write("added") }, { },
            { Path(directory, "notes.txt").write("notes") }, { }
        )

        // when
        command.test(listOf("watch", "$directory"))

        // then
        assert(calls == listOf("execute after|draft|null", "execute added|draft|null"))
    }

    @Test
    fun `should not execute a file which is still being written`() = runBlocking {
        // given
        file.write("scene {}")
        meanwhile += listOf(
            { file.write("") }, { }, { file.write("scene { pa") }, { file.write("scene { part }") }, { },
            // some editors replace the file instead of writing to it
            { SystemFileSystem.delete(file) }, { }, { file.write("scene { part }") }, { }
        )

        // when
        command.test(listOf("watch", "$file"))

        // then
        assert(calls == listOf("execute scene {}|draft|null", "execute scene { part }|draft|null"))
    }

    @Test
    fun `should keep watching after a script failed`() = runBlocking {
        // given
        file.write("spher")
        execution = Execution.Failure("unresolved reference: spher")
        meanwhile += listOf({ execution = Execution.Success("Scene", "draft"); file.write("sphere") }, { })

        // when
        val result = command.test(listOf("watch", "$file"))

        // then
        assert("${file.name}: unresolved reference: spher" in result.stderr)
        assert(result.stdout == "${file.name}: Scene kept as 'draft'\n")
    }

    @Test
    fun `should refuse what makes no sense`() = runBlocking {
        // when
        val results = listOf(
            listOf("execute"), listOf("execute", "-", "-e", "1"), listOf("execute", "/no/such/file.kts"), listOf("render"),
            listOf("watch"), listOf("watch", "/no/such/file.kts"),
            listOf("execute", "-", "--eye", "1,2,3"), listOf("execute", "-", "--time", "1s"), listOf("execute", "-", "--size", "20x10"),
            listOf("execute", "-", "-o", "$file", "--eye", "0,0,0"),
            listOf("render", "-o", "$file", "--eye", "1,2,3", "--target", "0,0,0", "--target", "0,1,0"),
            listOf("render", "-o", "$file", "--eye", "1,2,3", "--eye", "1,2,4", "--eye", "1,2,5", "--target", "0,0,0", "--target", "0,1,0"),
            listOf("show", "--eye", "1,2,3", "--eye", "3,2,1"),
            listOf("api"), listOf("api", "simplex", "--page", "0"),
            listOf("render", "-o", "$file", "--eye", "1,2"), listOf("render", "-o", "$file", "--target", "1,2,3"),
            listOf("show", "--eye", "0,0,0"), listOf("render", "-o", "$file", "--size", "big"), listOf("render", "-o", "$file", "--time", "soon")
        ).map { command.test(it) }

        // then
        assert(results.all { it.statusCode != 0 && it.stderr.isNotBlank() })
        assert(calls.isEmpty())
    }

    @Test
    fun `should render from several places at once`() = runBlocking {
        // given
        val eyes = listOf("--eye", "1,2,3", "--eye", "4,5,6")
        fun views(vararg targets: Point) =
            listOf(Point(1.0, 2.0, 3.0), Point(4.0, 5.0, 6.0)).zip(targets.toList()) { eye, target -> Viewpoint(eye, target, 30.0) }

        // when
        val result = command.test(listOf("render", "tree", "-o", "$file", "--fov", "30") + eyes)
        command.test(listOf("render", "-o", "$file", "--fov", "30", "--target", "0,1,0", "--size", "20x10", "--time", "1s") + eyes)
        command.test(listOf("execute", "-", "-o", "$file", "--fov", "30", "--target", "0,1,0", "--target", "0,2,0") + eyes)

        // then
        assert(result.stdout == "$file\n")
        val zero = Point(0.0, 0.0, 0.0)
        val one = Point(0.0, 1.0, 0.0)
        assert(calls == listOf(
            "views tree|${views(zero, zero)}|0s|768|576",
            "views draft|${views(one, one)}|1s|20|10",
            "execute from input|draft|null",
            "views draft|${views(one, Point(0.0, 2.0, 0.0))}|0s|768|576"
        ))
        val written = SystemFileSystem.source(file).buffered().use { it.readByteArray() }
        assert(written.toList() == listOf<Byte>(4, 5))
    }

}
