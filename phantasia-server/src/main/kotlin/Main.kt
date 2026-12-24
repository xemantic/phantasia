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

import io.github.erkko68.filament.Engine
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.deleteIfExists
import kotlin.system.exitProcess

private const val USAGE = "Usage: phantasia-server [--backend metal|vulkan|opengl] [--socket <path>]"

internal data class Options(
    val backend: Engine.Backend? = null,
    val socket: Path = Path(System.getProperty("user.home"), ".phantasia", "server.sock")
)

/** @throws IllegalArgumentException telling what is wrong. */
internal fun options(args: Array<String>): Options {
    require(args.size % 2 == 0) { "A value is missing" }
    return args.toList().chunked(2).fold(Options()) { options, (name, value) ->
        when (name) {
            "--backend" -> options.copy(
                backend = requireNotNull(Engine.Backend.entries.find { it.name.equals(value, ignoreCase = true) }) {
                    "Unknown backend: $value"
                }
            )
            "--socket" -> options.copy(socket = Path(value).toAbsolutePath())
            else -> throw IllegalArgumentException("Unknown option: $name")
        }
    }
}

fun main(args: Array<String>) {
    val options = try {
        options(args)
    } catch (e: IllegalArgumentException) {
        System.err.println("${e.message}\n$USAGE")
        exitProcess(2)
    }
    val phantasia = ScriptedPhantasia(FilamentStage(options.backend))
    val server = try {
        phantasiaServer(phantasia, options.socket, stop = { exitProcess(0) })
    } catch (e: IllegalStateException) {
        System.err.println(e.message)
        exitProcess(1)
    }
    Runtime.getRuntime().addShutdownHook(Thread {
        server.stop()
        phantasia.close()
        options.socket.deleteIfExists()
    })
    server.start(wait = true)
}
