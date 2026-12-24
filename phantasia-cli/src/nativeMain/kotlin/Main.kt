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

@file:OptIn(ExperimentalForeignApi::class)

package com.xemantic.phantasia.cli

import com.github.ajalt.clikt.command.main
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.posix.getenv
import platform.posix.system
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

fun main(args: Array<String>): Unit = runBlocking { PhantasiaCommand(Machine).main(args) }

private object Machine : Outside {

    // a script can take long, e.g. resolving its dependencies
    private val client by lazy { HttpClient(CIO) { engine { requestTimeout = 0 } } }

    override val defaultSocket = "${getenv("HOME")?.toKString().orEmpty()}/.phantasia/server.sock"

    override fun phantasia(socket: String): RemotePhantasia {
        if (!SystemFileSystem.exists(Path(socket))) throw NoServerException()
        return RemotePhantasia(client, socket)
    }

    private suspend fun isRunning(socket: String): Boolean = SystemFileSystem.exists(Path(socket)) && try {
        RemotePhantasia(client, socket).scenes()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    override suspend fun start(socket: String): Boolean {
        if (isRunning(socket)) return false
        if (system("command -v phantasia-server > /dev/null") != 0) throw NoServerException("There is no phantasia-server on the PATH")
        val directory = Path(socket).parent ?: Path(".")
        SystemFileSystem.createDirectories(directory)
        val log = Path(directory, "server.log").toString()
        system("nohup phantasia-server --socket ${socket.quoted()} > ${log.quoted()} 2>&1 < /dev/null &")
        val begin = TimeSource.Monotonic.markNow()
        while (!isRunning(socket)) {
            if (begin.elapsedNow() > 30.seconds) throw NoServerException("The server did not start, see $log")
            delay(100.milliseconds)
        }
        return true
    }

    override suspend fun stop(socket: String) {
        phantasia(socket).stop()
        val begin = TimeSource.Monotonic.markNow()
        while (SystemFileSystem.exists(Path(socket))) {
            if (begin.elapsedNow() > 10.seconds) throw ServerException("The server is still there")
            delay(50.milliseconds)
        }
    }

    override fun input() = generateSequence(::readlnOrNull).joinToString("\n")

    override suspend fun pause() = delay(200.milliseconds)

}

// for the shell
private fun String.quoted() = "'" + replace("'", "'\\''") + "'"
