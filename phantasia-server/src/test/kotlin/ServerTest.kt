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
import com.xemantic.phantasia.api.ExecuteRequest
import com.xemantic.phantasia.api.Execution
import com.xemantic.phantasia.api.Image
import com.xemantic.phantasia.api.RenderRequest
import com.xemantic.phantasia.api.SceneInfo
import io.github.erkko68.filament.Engine
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.unixSocket
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.io.path.createFile
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFailsWith

class ServerTest {

    // a path of a socket is limited to some 100 characters
    private val directory: Path = createTempDirectory("ph")

    private val socket = directory.resolve("s")

    private val phantasia = ScriptedPhantasia(FilamentStage(Engine.Backend.NOOP))

    private val client = HttpClient(CIO) { engine { requestTimeout = 0 } } // the first script takes long on a busy machine

    private suspend fun post(path: String, body: String = "") = client.post("http://localhost/$path") {
        unixSocket(socket.toString())
        setBody(body)
    }

    @AfterTest
    fun close() {
        client.close()
        phantasia.close()
        directory.toFile().deleteRecursively()
    }

    @Test
    fun `should serve the operations`() = runBlocking {
        // given
        val server = phantasiaServer(phantasia, socket).start()

        // when
        val execution = post("execute", Json.encodeToString(ExecuteRequest("scene {}", scene = "mine"))).bodyAsText()
        val scenes = post("scenes").bodyAsText()
        val image = post("render", Json.encodeToString(RenderRequest("mine", width = 20, height = 10))).bodyAsText()
        val look = post("look").bodyAsText()
        server.stop()

        // then
        assert(Json.decodeFromString<Execution>(execution) == Execution.Success("Scene", scene = "mine"))
        assert(Json.decodeFromString<List<SceneInfo>>(scenes).map { it.name } == listOf("draft", "mine"))
        assert(Json.decodeFromString<Image>(image).bytes.decodeToString(1, 4) == "PNG")
        assert(look == "null")
    }

    @Test
    fun `should export a scene and execute scripts afterwards`() = runBlocking {
        // given
        val server = phantasiaServer(phantasia, socket).start()
        val shader = "void material(inout MaterialInputs material) { prepareMaterial(material); }"
        post("execute", Json.encodeToString(ExecuteRequest(
            "scene { part(\"ball\", sphere(1.0)) { material = ShaderMaterial(\"$shader\") } }", scene = "ball"
        )))

        // when
        val page = Json.decodeFromString<String>(post("export", """{"scene":"ball"}""").bodyAsText())
        val after = post("execute", Json.encodeToString(ExecuteRequest("1 + 1"))).bodyAsText()
        server.stop()

        // then
        assert("<title>ball</title>" in page)
        assert("data-file=\"page.wasm\"" in page)
        // the compilers of the scripts and of the page share a process
        assert(Json.decodeFromString<Execution>(after) == Execution.Success("2"))
    }

    @Test
    fun `should tell what is wrong with a request`() = runBlocking {
        // given
        val server = phantasiaServer(phantasia, socket).start()

        // when
        val missing = post("render", """{"scene":"missing"}""")
        val nowhere = post("show", """{"viewpoint":{"eye":{"x":0,"y":0,"z":0}}}""")
        val malformed = post("execute", "{}")
        server.stop()

        // then
        assert(missing.status.value == 400)
        assert("No scene 'missing'" in missing.bodyAsText())
        assert(nowhere.status.value == 400)
        assert("The eye is at the target" in nowhere.bodyAsText())
        assert(malformed.status.value == 400)
        assert("script" in malformed.bodyAsText())
    }

    @Test
    fun `should answer before it is stopped`() = runBlocking {
        // given
        val stopped = CountDownLatch(1)
        val server = phantasiaServer(phantasia, socket, stop = stopped::countDown).start()

        // when
        val response = post("stop")

        // then
        assert(response.status.value == 200)
        assert(stopped.await(10, TimeUnit.SECONDS))
        server.stop()
        Unit
    }

    @Test
    fun `should refuse to replace a running server but not the socket left by a dead one`() {
        // given
        socket.createFile()

        // when
        val server = phantasiaServer(phantasia, socket).start()
        val failure = assertFailsWith<IllegalStateException> { phantasiaServer(phantasia, socket) }
        server.stop()

        // then
        assert("Another server" in failure.message!!)
    }

    @Test
    fun `should keep the socket in a directory of the user only`() {
        if ("posix" !in directory.fileSystem.supportedFileAttributeViews()) return

        // when
        phantasiaServer(phantasia, directory.resolve("new").resolve("s"))

        // then
        val permissions = Files.getPosixFilePermissions(directory.resolve("new"))
        assert(permissions.all { it.name.startsWith("OWNER") })
    }

}
