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

import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.convert
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.options.convert
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.options.versionOption
import com.xemantic.phantasia.api.Execution
import com.xemantic.phantasia.api.Image
import com.xemantic.phantasia.api.Phantasia
import com.xemantic.phantasia.api.Point
import com.xemantic.phantasia.api.Viewpoint
import com.xemantic.phantasia.api.asOneScript
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlin.math.roundToLong
import kotlin.time.Duration

/** What the commands need of the outside. */
internal interface Outside {

    /** @throws NoServerException when there is none on the [socket]. */
    fun phantasia(socket: String): Phantasia

    /** Returns once the server is listening, `false` if it was already. */
    suspend fun start(socket: String): Boolean

    /** Returns once the server is gone. */
    suspend fun stop(socket: String)

    val defaultSocket: String

    fun input(): String

    /** Waits before looking at the watched files again. */
    suspend fun pause()

}

internal class PhantasiaCommand(val outside: Outside) : SuspendingCliktCommand(name = "phantasia") {

    override fun help(context: Context) = "Model 3D scenes with Kotlin scripts, and show them to the user in a window"

    val socket: String by option(help = "the Unix domain socket the server listens on, ~/.phantasia/server.sock by default", metavar = "path")
        .default(outside.defaultSocket, defaultForHelp = "")

    init {
        versionOption(VERSION)
        subcommands(
            StartCommand(this), StopCommand(this), ExecuteCommand(this), WatchCommand(this), RenderCommand(this), ShowCommand(this),
            LookCommand(this), KeepCommand(this), ScenesCommand(this), ScriptsCommand(this),
            ExportCommand(this), ApiCommand(this)
        )
    }

    override suspend fun run() = Unit

}

internal sealed class Command(
    private val root: PhantasiaCommand,
    name: String,
    private val help: String
) : SuspendingCliktCommand(name) {

    override fun help(context: Context) = help

    protected val outside: Outside get() = root.outside

    protected val socket: String get() = root.socket

    protected val phantasia: Phantasia get() = outside.phantasia(socket)

    final override suspend fun run() = try {
        execute()
    } catch (e: NoServerException) {
        throw CliktError(e.message, statusCode = 3)
    } catch (e: ServerException) {
        throw CliktError(e.message)
    } catch (e: IOException) {
        throw CliktError(e.message ?: e.toString())
    }

    protected abstract suspend fun execute()

    protected fun write(image: Image, output: String) =
        SystemFileSystem.sink(Path(output)).buffered().use { it.write(image.bytes) }

}

private class StartCommand(root: PhantasiaCommand) : Command(root, "start", "Start the server, unless it is running, and wait until it is ready") {

    override suspend fun execute() = echo(if (outside.start(socket)) "Started" else "Running already")

}

private class StopCommand(root: PhantasiaCommand) : Command(root, "stop", "End the server, its window, and all the scenes it keeps") {

    override suspend fun execute() {
        outside.stop(socket)
        echo("Stopped")
    }

}

private class ExecuteCommand(root: PhantasiaCommand) : RenderingCommand(
    root, "execute", "Execute a Kotlin script, keeping the scene it evaluates to, which updates the window, if shown there, and render it, if given an --output"
) {

    private val file by argument(help = "the script, - for the standard input: it has to work on its own, unless given a --session").optional()

    private val expression by option("-e", "--expression", help = "a script given here, in the session 'default' unless told otherwise", metavar = "script")

    private val scene by sceneOption("the name to keep the scene as")

    private val session by option(help = "the REPL to execute in, seeing the declarations of the earlier scripts of it", metavar = "name")

    private val output by option("-o", "--output", help = "the PNG file to render the scene to, for you only, like the render command does", metavar = "file")

    override suspend fun execute() {
        val output = output
        if (output == null && rendersSpecifically) throw UsageError("There is no --output to render to")
        // refused before anything is executed
        viewpoints()
        val file = file
        val expression = expression
        val execution = when {
            expression != null && file == null -> phantasia.execute(expression, scene, session ?: "default")
            file != null && expression == null -> phantasia.execute(
                if (file == "-") outside.input() else Path(file).read(),
                scene, session
            )
            else -> throw UsageError("Give either a file, or an --expression")
        }
        when (execution) {
            is Execution.Failure -> throw CliktError(execution.message)
            is Execution.Success -> {
                execution.warnings?.let { echo(it, err = true) }
                echo(execution.outcome())
                if (output != null) {
                    render(execution.scene ?: throw CliktError("The script evaluates to no scene, so there is nothing to render"), output)
                }
            }
        }
    }

}

private class WatchCommand(root: PhantasiaCommand) : Command(
    root, "watch", "Execute Kotlin scripts each time they are saved, until interrupted, which updates the window, if shown there"
) {

    private val paths by argument(
        name = "path", help = "a script, executed also at once, or a directory, of which the scripts saved from now on are executed"
    ).convert { Path(it) }.multiple(required = true)

    private val scene by sceneOption("the name to keep the scene as, whichever script it comes from")

    override suspend fun execute() {
        paths.firstOrNull { !SystemFileSystem.exists(it) }?.let { throw UsageError("There is no $it") }
        // tells at once when there is no server
        phantasia.scenes()
        var seen = scripts()
        val executed = seen.filterKeys { it !in paths }.toMutableMap()
        echo("Watching ${paths.joinToString()}", err = true)
        while (true) {
            val current = scripts()
            current.forEach { (path, script) ->
                // the same twice, as it might have been seen while being written
                if (script == seen[path] && script != executed[path]) {
                    executed[path] = script
                    execute(path.name, script)
                }
            }
            seen = current
            outside.pause()
        }
    }

    private suspend fun execute(name: String, script: String) {
        val execution = try {
            phantasia.execute(script, scene, session = null)
        } catch (e: ServerException) {
            Execution.Failure(e.message ?: e.toString())
        }
        when (execution) {
            is Execution.Failure -> echo("$name: ${execution.message}", err = true)
            is Execution.Success -> {
                execution.warnings?.let { echo("$name: $it", err = true) }
                echo("$name: ${execution.outcome()}")
            }
        }
    }

    // compared by their text, as kotlinx-io does not tell when a file was modified
    private fun scripts(): Map<Path, String> = paths
        .flatMap { path ->
            if (SystemFileSystem.metadataOrNull(path)?.isDirectory == true) {
                unlessGone { SystemFileSystem.list(path) }.orEmpty().filter { it.name.endsWith(".kts") }.sortedBy { it.name }
            } else listOf(path)
        }
        .mapNotNull { path -> unlessGone { path.read() }?.takeIf { it.isNotBlank() }?.let { path to it } }
        .toMap()

    // a file might be replaced while being saved
    private fun <T> unlessGone(read: () -> T): T? = try {
        read()
    } catch (_: IOException) {
        null
    }

}

/** Of the commands told where to look from. */
private sealed class ViewpointCommand(root: PhantasiaCommand, name: String, help: String, eyes: String = "") : Command(root, name, help) {

    private val eye by option(help = "where to look from, in meters, instead of the camera of the scene; before a negative number: --eye=-1,2,3$eyes", metavar = "x,y,z")
        .convert { it.toPoint() ?: fail("not a point of the form x,y,z: $it") }.multiple()

    private val target by option(help = "what to look at, 0,0,0 by default", metavar = "x,y,z")
        .convert { it.toPoint() ?: fail("not a point of the form x,y,z: $it") }.multiple()

    private val fov by option(help = "the vertical field of view, 45 by default", metavar = "degrees")
        .convert { it.toDoubleOrNull() ?: fail("not a number: $it") }

    protected val hasViewpoint: Boolean get() = eye.isNotEmpty() || target.isNotEmpty() || fov != null

    /** Empty for the camera of the scene. */
    protected fun viewpoints(): List<Viewpoint> {
        if (eye.isEmpty() && hasViewpoint) throw UsageError("There is no --eye to look from")
        if (target.size > 1 && target.size != eye.size) {
            throw UsageError("Give a --target for each --eye, or one for all of them: there are ${target.size} for ${eye.size}")
        }
        return eye.mapIndexed { index, eye ->
            try {
                Viewpoint(eye, target.getOrNull(index) ?: target.firstOrNull() ?: Point(0.0, 0.0, 0.0), fov ?: 45.0)
            } catch (e: IllegalArgumentException) {
                throw UsageError(e.message ?: e.toString())
            }
        }
    }

}

/** Of the commands writing a picture of a scene. */
private sealed class RenderingCommand(root: PhantasiaCommand, name: String, help: String) : ViewpointCommand(
    root, name, help, eyes = "; several of them, each with its --target, or one for all, give a picture of all the views"
) {

    private val time by option(help = "since the scene started, moving what moves, like 1.5s, 0s by default", metavar = "duration")
        .convert { Duration.parseOrNull(it) ?: fail("not a duration like 1.5s: $it") }

    private val size by option(help = "in pixels, 1024x768 by default, or 768x576 of each view when there are several", metavar = "WxH")
        .convert { text ->
            val [width, height] = text.split('x').map { it.toIntOrNull() }.takeIf { it.size == 2 } ?: listOf(null, null)
            if (width == null || height == null) fail("not a size like 1024x768: $text")
            width to height
        }

    /** Whether told anything about the picture. */
    protected val rendersSpecifically: Boolean get() = hasViewpoint || time != null || size != null

    protected suspend fun render(scene: String, output: String) {
        val viewpoints = viewpoints()
        val time = time ?: Duration.ZERO
        val [width, height] = size ?: if (viewpoints.size > 1) 768 to 576 else 1024 to 768
        val image = if (viewpoints.size > 1) phantasia.renderViews(viewpoints, scene, time, width, height)
        else phantasia.render(scene, viewpoints.firstOrNull(), time, width, height)
        write(image, output)
        echo(output)
    }

}

private class RenderCommand(root: PhantasiaCommand) : RenderingCommand(root, "render", "Render a scene to a PNG file, for you only, the user not seeing it") {

    private val scene by sceneArgument()

    private val output by outputOption()

    override suspend fun execute() = render(scene, output)

}

private class ShowCommand(root: PhantasiaCommand) : ViewpointCommand(
    root, "show", "Show a scene to the user, opening the window if there is none, and take them to the viewpoint, or to the camera of the scene"
) {

    private val scene by sceneArgument()

    override suspend fun execute() {
        val viewpoints = viewpoints()
        if (viewpoints.size > 1) throw UsageError("The user can be at one place only, so give one --eye")
        phantasia.show(scene, viewpoints.firstOrNull())
        echo("Showing '$scene'")
    }

}

private class LookCommand(root: PhantasiaCommand) : Command(
    root, "look", "Write what the user sees now to a PNG file, and print where from, as the options of render and show"
) {

    private val output by outputOption()

    override suspend fun execute() {
        val look = phantasia.look() ?: throw CliktError("The user has no window open")
        write(look.image, output)
        with(look.viewpoint) {
            echo("scene: ${look.scene}")
            echo("viewpoint: --eye=${eye.text()} --target=${target.text()} --fov=${fieldOfView.text()}")
            echo("time: --time=${look.time}")
        }
        look.annotations.forEach {
            echo("marked: ${it.area.run { "${width}x$height at $left,$top" }}" +
                    it.parts.joinToString(prefix = ", parts: ").takeIf { _ -> it.parts.isNotEmpty() }.orEmpty() +
                    it.comment?.let { comment -> ", comment: $comment" }.orEmpty())
        }
        echo("image: $output")
    }

}

private class KeepCommand(root: PhantasiaCommand) : Command(root, "keep", "Keep a scene also under another name, to have it when the draft changes") {

    private val name by argument()

    private val from by option(help = "the scene to keep", metavar = "scene").default("draft")

    override suspend fun execute() {
        phantasia.keep(name, from)
        echo("Kept '$from' as '$name'")
    }

}

private class ScenesCommand(root: PhantasiaCommand) : Command(root, "scenes", "List the scenes, the one changed last being the last") {

    override suspend fun execute() = phantasia.scenes().forEach { echo(it.name + if (it.shown) " (shown)" else "") }

}

private class ScriptsCommand(root: PhantasiaCommand) : Command(root, "scripts", "Print what a scene is made by, as a single script") {

    private val scene by sceneArgument()

    override suspend fun execute() = echo(phantasia.scripts(scene).asOneScript())

}

private class ExportCommand(root: PhantasiaCommand) : Command(
    root, "export", "Write a scene as a web page of a single file, which opens in any recent browser, without phantasia"
) {

    private val scene by sceneArgument()

    private val output by option("-o", "--output", help = "the HTML file to write", metavar = "file").required()

    private val title by option(help = "of the page, the name of the file by default", metavar = "text")

    override suspend fun execute() {
        val page = phantasia.export(scene, title ?: Path(output).name.substringBeforeLast('.'))
        SystemFileSystem.sink(Path(output)).buffered().use { it.writeString(page) }
        echo(output)
    }

}

private class ApiCommand(root: PhantasiaCommand) : Command(
    root, "api", "Look up what a script can use, of phantasia, OPENRNDR and its extensions: a full name for its signature, anything else to search for"
) {

    private val query by argument()

    private val page by option(help = "the next ones, when there are more", metavar = "number")
        .convert { it.toIntOrNull()?.takeIf { page -> page > 0 } ?: fail("not a positive number: $it") }
        .default(1, defaultForHelp = "1")

    override suspend fun execute() = echo(phantasia.lookUp(query, page).trimEnd())

}

private fun Path.read(): String = SystemFileSystem.source(this).buffered().use { it.readString() }

private fun Execution.Success.outcome() = scene?.let { "Scene kept as '$it'" } ?: value

private fun SuspendingCliktCommand.sceneOption(help: String) =
    option("-s", "--scene", help = help, metavar = "name").default("draft")

private fun SuspendingCliktCommand.sceneArgument() = argument(name = "scene", help = "draft by default").default("draft")

private fun SuspendingCliktCommand.outputOption() =
    option("-o", "--output", help = "the PNG file to write", metavar = "file").required()

private fun String.toPoint(): Point? {
    val numbers = split(',').map { it.trim().toDoubleOrNull()?.takeIf(Double::isFinite) ?: return null }
    return if (numbers.size == 3) Point(numbers[0], numbers[1], numbers[2]) else null
}

private fun Point.text() = listOf(x, y, z).joinToString(",") { it.text() }

// a tenth of a millimeter is close enough, and shorter
private fun Double.text() = ((this * 10_000).roundToLong() / 10_000.0).toString()
