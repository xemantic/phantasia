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

import com.xemantic.kotlin.test.assert
import com.xemantic.phantasia.api.Execution
import com.xemantic.phantasia.api.Point
import com.xemantic.phantasia.api.Viewpoint
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertFailsWith

class RemotePhantasiaTest {

    private val requests = mutableListOf<String>()

    private fun answering(body: String, status: HttpStatusCode = HttpStatusCode.OK) = RemotePhantasia(
        HttpClient(MockEngine {
            requests += "${it.url.encodedPath} ${it.body.toByteArray().decodeToString()}"
            respond(body, status)
        })
    )

    @Test
    fun `should ask for a fresh session and not for the default one`() = runBlocking {
        // when
        val execution = answering("""{"type":"success","value":"42"}""").execute("6 * 7", session = null)

        // then
        assert(execution == Execution.Success("42"))
        assert(requests == listOf("""/execute {"script":"6 * 7","session":null}"""))
    }

    @Test
    fun `should show from the viewpoint and look at nothing`() = runBlocking {
        // when
        answering("{}").show("tree", Viewpoint(Point(1.0, 2.0, 3.0)))
        val look = answering("null").look()

        // then
        assert(look == null)
        assert(requests == listOf("""/show {"scene":"tree","viewpoint":{"eye":{"x":1.0,"y":2.0,"z":3.0}}}""", "/look {}"))
    }

    @Test
    fun `should tell a server which does not answer from one which refuses`() = runBlocking {
        // given
        val phantasia = RemotePhantasia(HttpClient(MockEngine { throw IOException("Failed to connect") }))

        // when
        val failure = assertFailsWith<NoServerException> { phantasia.scenes() }

        // then
        assert(failure.message == "The server is not running, start it with: phantasia start")
    }

    @Test
    fun `should tell what the server does`() = runBlocking {
        // when
        val refused = assertFailsWith<ServerException> { answering("No scene 'x'", HttpStatusCode.BadRequest).render("x") }
        val unknown = assertFailsWith<ServerException> { answering("", HttpStatusCode.NotFound).stop() }

        // then
        assert(refused.message == "No scene 'x'")
        assert("another version" in unknown.message!!)
    }

    @Test
    fun `should ask for the views of a scene`() = runBlocking {
        // when
        val image = answering("""{"bytes":"AQID","width":4,"height":2}""")
            .renderViews(listOf(Viewpoint(Point(1.0, 2.0, 3.0))), "tree", width = 2, height = 2)

        // then
        assert(image.bytes.toList() == listOf<Byte>(1, 2, 3))
        assert(requests == listOf(
            """/renderViews {"viewpoints":[{"eye":{"x":1.0,"y":2.0,"z":3.0}}],"scene":"tree","width":2,"height":2}"""
        ))
    }

}
