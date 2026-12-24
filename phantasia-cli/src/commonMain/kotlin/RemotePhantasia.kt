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

import com.xemantic.phantasia.api.ExecuteRequest
import com.xemantic.phantasia.api.Execution
import com.xemantic.phantasia.api.ExportRequest
import com.xemantic.phantasia.api.Image
import com.xemantic.phantasia.api.KeepRequest
import com.xemantic.phantasia.api.Look
import com.xemantic.phantasia.api.LookUpRequest
import com.xemantic.phantasia.api.Phantasia
import com.xemantic.phantasia.api.RenderRequest
import com.xemantic.phantasia.api.RenderViewsRequest
import com.xemantic.phantasia.api.SceneInfo
import com.xemantic.phantasia.api.SceneRequest
import com.xemantic.phantasia.api.ShowRequest
import com.xemantic.phantasia.api.Viewpoint
import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.unixSocket
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlin.time.Duration

/** Nothing is listening, or it is gone meanwhile. */
internal class NoServerException(message: String = "The server is not running, start it with: phantasia start") : Exception(message)

/** The server refused, or failed, telling why. */
internal class ServerException(message: String) : Exception(message)

/** The operations of the server listening on the Unix domain [socket], `null` for a [client] connected otherwise. */
internal class RemotePhantasia(
    private val client: HttpClient,
    private val socket: String? = null
) : Phantasia {

    override suspend fun execute(script: String, scene: String, session: String?): Execution =
        call("execute", ExecuteRequest(script, scene, session))

    override suspend fun keep(name: String, from: String): Unit = call("keep", KeepRequest(name, from))

    override suspend fun scenes(): List<SceneInfo> = call("scenes", Unit)

    override suspend fun scripts(scene: String): List<String> = call("scripts", SceneRequest(scene))

    override suspend fun render(scene: String, viewpoint: Viewpoint?, time: Duration, width: Int, height: Int): Image =
        call("render", RenderRequest(scene, viewpoint, time, width, height))

    override suspend fun renderViews(viewpoints: List<Viewpoint>, scene: String, time: Duration, width: Int, height: Int): Image =
        call("renderViews", RenderViewsRequest(viewpoints, scene, time, width, height))

    override suspend fun lookUp(query: String, page: Int): String = call("lookUp", LookUpRequest(query, page))

    override suspend fun show(scene: String, viewpoint: Viewpoint?): Unit = call("show", ShowRequest(scene, viewpoint))

    override suspend fun export(scene: String, title: String): String = call("export", ExportRequest(scene, title))

    override suspend fun look(): Look? = call("look", Unit)

    /** Ends the server, with all the scenes it keeps. */
    suspend fun stop(): Unit = call("stop", Unit)

    private suspend inline fun <reified Q, reified R> call(operation: String, request: Q): R {
        val response = try {
            client.post("http://localhost/$operation") {
                socket?.let { unixSocket(it) }
                setBody(json.encodeToString(request))
            }
        } catch (_: IOException) {
            throw NoServerException()
        }
        val body = response.bodyAsText()
        if (response.status == HttpStatusCode.NotFound) throw ServerException("The server knows no '$operation', being of another version")
        if (!response.status.isSuccess()) throw ServerException(body)
        return json.decodeFromString(body)
    }

}

private val json = Json { ignoreUnknownKeys = true }
