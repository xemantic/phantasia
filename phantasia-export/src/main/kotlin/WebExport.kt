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

package com.xemantic.phantasia.export

import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.parseCommandLineArguments
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.js.KotlinWasmCompiler
import org.jetbrains.kotlin.config.Services
import java.io.File
import java.util.zip.ZipInputStream
import kotlin.io.path.createTempDirectory

/**
 * Compiles a [script] describing a scene into a web page of a single file, which executes it in the browser. It takes several seconds.
 *
 * @param shaders of the scene, the JSON of `CompiledShaders`, as there is no compiler of them in the page.
 * @throws IllegalArgumentException telling the line of what cannot be compiled for the web.
 */
fun exportToWeb(title: String, script: String, shaders: String): String {
    val directory = createTempDirectory("phantasia-export").toFile()
    try {
        val scene = directory.resolve("Scene.kt").apply { writeText(scriptToKotlin(script)) }
        val main = directory.resolve("Main.kt").apply {
            writeText("fun main() = com.xemantic.phantasia.player.play { exported.exportedScene() }\n")
        }
        val library = directory.resolve("library")
        // the compiler makes a library of the code first, and then a program of a library
        compile(script, "-ir-output-dir", library.path, "-ir-output-name", "page", scene.path, main.path)
        val program = directory.resolve("program")
        compile(
            script, "-Xir-produce-js", "-Xir-dce", "-Xinclude=${library.resolve("page.klib")}",
            "-ir-output-dir", program.path, "-ir-output-name", "page"
        )
        optimize(program.resolve("page.wasm"))
        val files = program.listFiles().orEmpty().filter { it.extension == "mjs" || it.extension == "wasm" } +
                runtime.filter { it.name.startsWith("filament-kmp.") }
        return webPage(
            title, main = "page.mjs",
            files = files.associate { it.name to it.readBytes() } + ("shaders.json" to shaders.encodeToByteArray())
        )
    } finally {
        directory.deleteRecursively()
    }
}

/** What the build put into `web.zip`: the libraries to compile with, as files for the compiler, the optimizer, and Filament. */
private val runtime: List<File> by lazy {
    val directory = createTempDirectory("phantasia-web").toFile()
    Runtime.getRuntime().addShutdownHook(Thread { directory.deleteRecursively() })
    val resource = checkNotNull(object {}.javaClass.getResourceAsStream("/com/xemantic/phantasia/export/web.zip"))
    ZipInputStream(resource).use { zip ->
        generateSequence { zip.nextEntry }.filter { !it.isDirectory }.map { entry ->
            directory.resolve(entry.name).also { file ->
                file.parentFile.mkdirs()
                file.outputStream().use { zip.copyTo(it) }
            }
        }.toList()
    }
}

private fun compile(script: String, vararg arguments: String) {
    val compiler = KotlinWasmCompiler()
    val libraries = runtime.filter { it.extension == "klib" }.joinToString(File.pathSeparator)
    val parsed = compiler.createArguments()
    parseCommandLineArguments(listOf("-Xwasm-target=wasm-js", "-nowarn", "-libraries", libraries) + arguments, parsed)
    val errors = Errors(script.lines())
    val result = compiler.exec(errors, Services.EMPTY, parsed)
    require(result != ExitCode.COMPILATION_ERROR) {
        "The script cannot be compiled for the web, where nothing of the JVM is:\n${errors.messages.joinToString("\n")}"
    }
    check(result == ExitCode.OK) { "The compiler failed: $result\n${errors.messages.joinToString("\n")}" }
}

/** Makes the [wasm] several times smaller, by the program the build of Kotlin uses as well. */
private fun optimize(wasm: File) {
    val program = runtime.single { it.nameWithoutExtension == "wasm-opt" }
    program.setExecutable(true)
    val process = ProcessBuilder(listOf(program.path) + OPTIMIZATION + listOf(wasm.path, "-o", wasm.path))
        .redirectErrorStream(true).start()
    process.outputStream.close()
    val output = process.inputStream.bufferedReader().readText()
    val status = process.waitFor()
    check(status == 0) { "The optimizer failed: $status\n$output" }
}

// what the Kotlin Gradle plugin has, except for the last one: a function called once would become a part of its caller,
// and V8 never optimizes the code of a script, being executed once, so a simulation took 4 times longer
private val OPTIMIZATION = listOf(
    "--enable-gc", "--enable-reference-types", "--enable-exception-handling", "--enable-bulk-memory", "--enable-stack-switching",
    "--enable-multivalue", "--enable-tail-call", "--enable-nontrapping-float-to-int",
    "--no-inline=kotlin.wasm.internal.throwValue", "--no-inline=kotlin.wasm.internal.getKotlinException",
    "--no-inline=kotlin.wasm.internal.jsToKotlinStringAdapter",
    "--inline-functions-with-loops", "--traps-never-happen", "--fast-math", "--closed-world", "--type-ssa",
    "-O3", "-O3", "--gufa", "-O3", "--type-merging", "-O3", "-Oz",
    "--one-caller-inline-max-function-size=100"
)

/** Tells about the lines of the script, which stay in their places, but not all of them the same. */
private class Errors(private val lines: List<String>) : MessageCollector {

    val messages = mutableListOf<String>()

    override fun clear() = messages.clear()

    override fun hasErrors() = messages.isNotEmpty()

    override fun report(severity: CompilerMessageSeverity, message: String, location: CompilerMessageSourceLocation?) {
        if (!severity.isError) return
        messages += if (location == null) message
        else "${location.line}: $message" + lines.getOrNull(location.line - 1)?.let { "\n  | ${it.trim()}" }.orEmpty()
    }

}
