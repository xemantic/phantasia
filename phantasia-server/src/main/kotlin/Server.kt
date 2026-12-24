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

import com.xemantic.phantasia.api.ExecuteRequest
import com.xemantic.phantasia.api.ExportRequest
import com.xemantic.phantasia.api.KeepRequest
import com.xemantic.phantasia.api.LookUpRequest
import com.xemantic.phantasia.api.Phantasia
import com.xemantic.phantasia.api.RenderRequest
import com.xemantic.phantasia.api.RenderViewsRequest
import com.xemantic.phantasia.api.SceneRequest
import com.xemantic.phantasia.api.ShowRequest
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.cio.unixConnector
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.concurrent.thread
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists

/**
 * Serves the [phantasia] on a Unix domain [socket], which only the user can connect to, and no web page:
 * whoever connects can execute any code.
 *
 * @param stop called when asked to end, once this is answered
 * @throws IllegalStateException if another server is there already.
 */
internal fun phantasiaServer(
    phantasia: Phantasia,
    socket: Path,
    stop: () -> Unit = {}
): EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration> {
    socket.prepare()
    return embeddedServer(CIO, configure = { unixConnector(socket.toString()) }) {
        routing {
            operation<ExecuteRequest, _>("execute") { phantasia.execute(it.script, it.scene, it.session) }
            operation<KeepRequest, _>("keep") { phantasia.keep(it.name, it.from) }
            operation<Unit, _>("scenes") { phantasia.scenes() }
            operation<SceneRequest, _>("scripts") { phantasia.scripts(it.scene) }
            operation<RenderRequest, _>("render") { phantasia.render(it.scene, it.viewpoint, it.time, it.width, it.height) }
            operation<RenderViewsRequest, _>("renderViews") { phantasia.renderViews(it.viewpoints, it.scene, it.time, it.width, it.height) }
            operation<LookUpRequest, _>("lookUp") { phantasia.lookUp(it.query, it.page) }
            operation<ShowRequest, _>("show") { phantasia.show(it.scene, it.viewpoint) }
            operation<ExportRequest, _>("export") { phantasia.export(it.scene, it.title) }
            operation<Unit, _>("look") { phantasia.look() }
            // of the server, and not of Phantasia
            post("/stop") {
                call.respondText("{}", ContentType.Application.Json)
                // the answer has still to leave
                thread {
                    Thread.sleep(100)
                    stop()
                }
            }
        }
    }
}

private inline fun <reified Q, reified R> Route.operation(name: String, crossinline execute: suspend (Q) -> R) {
    post("/$name") {
        val [status, body] = try {
            val request = Json.decodeFromString<Q>(call.receiveText().ifEmpty { "{}" })
            HttpStatusCode.OK to Json.encodeToString(execute(request))
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalArgumentException) {
            HttpStatusCode.BadRequest to (e.message ?: e.toString())
        } catch (e: Exception) {
            call.application.environment.log.error("$name failed", e)
            HttpStatusCode.InternalServerError to e.toString()
        }
        call.respondText(body, if (status == HttpStatusCode.OK) ContentType.Application.Json else ContentType.Text.Plain, status)
    }
}

private fun Path.prepare() {
    if (!parent.exists()) {
        parent.createDirectories()
        // Windows has no such permissions, while the home directory of a user is their own there
        if ("posix" in fileSystem.supportedFileAttributeViews()) {
            Files.setPosixFilePermissions(parent, PosixFilePermissions.fromString("rwx------"))
        }
    }
    if (exists()) {
        val served = try {
            SocketChannel.open(StandardProtocolFamily.UNIX).use { it.connect(UnixDomainSocketAddress.of(this)) }
        } catch (_: java.io.IOException) {
            false
        }
        check(!served) { "Another server is listening on $this" }
        // left by a server which did not stop on its own
        deleteIfExists()
    }
}
