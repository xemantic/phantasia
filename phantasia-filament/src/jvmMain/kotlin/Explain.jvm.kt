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

import io.github.erkko68.filament.filamat.MaterialBuilder
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * In a process of its own, as what native code prints is seen only from the outside.
 * Only a shader which does not compile takes this long.
 */
internal actual fun explain(source: ShaderSource, target: ShaderTarget): Explanation {
    val process = ProcessBuilder(
        Path.of(System.getProperty("java.home"), "bin", "java").toString(),
        "--enable-native-access=ALL-UNNAMED",
        "-XX:TieredStopAtLevel=1",
        // no icon in the Dock of macOS
        "-Djava.awt.headless=true",
        "-cp", System.getProperty("java.class.path"),
        Explainer::class.java.name
    ).redirectErrorStream(true).start()
    val timeout = thread(isDaemon = true) {
        if (!process.waitFor(30, TimeUnit.SECONDS)) process.destroyForcibly()
    }
    val text = try {
        try {
            process.outputStream.use { it.write(source, target) }
        } catch (_: IOException) {
            // it ended already, telling why
        }
        process.inputStream.bufferedReader().readText()
    } finally {
        process.destroy()
        timeout.interrupt()
    }
    return Explanation(ofVertex = VERTEX in text, text)
}

private const val VERTEX = "The fragment function compiles"

internal object Explainer {

    @JvmStatic
    fun main(args: Array<String>) {
        val (source, target) = System.`in`.readSource()
        // the compiler does not tell which of the functions it is about
        if (source.copy(vertex = null).build(target).isValid) {
            println(VERTEX)
            source.build(target)
        }
    }

}

private fun OutputStream.write(source: ShaderSource, target: ShaderTarget) = DataOutputStream(this).run {
    fun text(value: String) = value.encodeToByteArray().let { writeInt(it.size); write(it) }
    text(source.fragment)
    writeBoolean(source.vertex != null)
    source.vertex?.let(::text)
    writeInt(source.parameters.size)
    source.parameters.forEach { (name, type) -> text(name); writeInt(type.ordinal) }
    writeInt(source.variables.size)
    source.variables.forEach(::text)
    writeInt(source.shading.ordinal)
    writeInt(source.blending.ordinal)
    writeBoolean(source.doubleSided)
    writeInt(target.ordinal)
    flush()
}

private fun InputStream.readSource(): Pair<ShaderSource, ShaderTarget> = DataInputStream(this).run {
    fun text() = readNBytes(readInt()).decodeToString()
    ShaderSource(
        fragment = text(),
        vertex = if (readBoolean()) text() else null,
        parameters = List(readInt()) { text() to MaterialBuilder.UniformType.entries[readInt()] }.toMap(),
        variables = List(readInt()) { text() },
        shading = MaterialBuilder.Shading.entries[readInt()],
        blending = MaterialBuilder.BlendingMode.entries[readInt()],
        doubleSided = readBoolean()
    ) to ShaderTarget.entries[readInt()]
}
