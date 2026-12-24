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

import com.xemantic.kotlin.script.ScriptResult
import com.xemantic.kotlin.script.ScriptSession
import com.xemantic.phantasia.Camera
import com.xemantic.phantasia.Scene
import com.xemantic.phantasia.api.Execution
import com.xemantic.phantasia.api.Image
import com.xemantic.phantasia.api.Look
import com.xemantic.phantasia.api.Phantasia
import com.xemantic.phantasia.api.Point
import com.xemantic.phantasia.api.SceneInfo
import com.xemantic.phantasia.api.Viewpoint
import com.xemantic.phantasia.api.asOneScript
import com.xemantic.phantasia.export.exportToWeb
import com.xemantic.phantasia.scene
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.openrndr.math.Vector3
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Keeps the scenes its scripts evaluate to, and has them seen on the [stage].
 *
 * @param toWeb makes a page of a title, a script, and the shaders of its scene
 * @param clock tells how long a scene has been shown
 */
internal class ScriptedPhantasia(
    private val stage: Stage,
    private val toWeb: (title: String, script: String, shaders: String) -> String = ::exportToWeb,
    private val clock: TimeSource = TimeSource.Monotonic
) : Phantasia, AutoCloseable {

    private class Kept(val scene: Scene, val scripts: List<String>, val updated: Instant = Clock.System.now())

    private class Shown(val name: String, val since: TimeMark)

    private class Repl(private val check: suspend (Scene) -> Unit) : AutoCloseable {

        private val session = ScriptSession {}

        // the scripts which succeeded, also in describing a scene which cannot be rendered, as their declarations stay, so executing them again leads to where the session is
        private val scripts = mutableListOf<String>()

        private var imported = false

        // a script is recorded before the next one of the session is executed
        private val turn = Mutex()

        suspend fun execute(script: String, onScene: suspend (Kept) -> Unit): Execution = turn.withLock {
            if (!imported) {
                val imports = session.execute("import com.xemantic.phantasia.*\nimport org.openrndr.math.*")
                check(imports is ScriptResult.Value) { "Cannot import the DSL: ${(imports as ScriptResult.Error).message}" }
                imported = true
            }
            when (val result = session.execute(script)) {
                is ScriptResult.Error -> Execution.Failure(result.message)
                is ScriptResult.Value -> {
                    scripts += script
                    val scene = result.value as? Scene
                    if (scene != null) {
                        try {
                            check(scene)
                        } catch (e: IllegalArgumentException) {
                            return Execution.Failure(e.message ?: e.toString())
                        }
                        onScene(Kept(scene, scripts.toList()))
                    }
                    Execution.Success(
                        value = if (scene != null) "Scene" else result.value.text(),
                        warnings = (listOfNotNull(
                            result.warnings,
                            result.resolvedVersions.takeIf { it.isNotEmpty() }?.entries
                                ?.joinToString(prefix = "Resolved dependency versions: ") { "${it.key}:${it.value}" }
                        ) + scene?.warnings().orEmpty()).joinToString("\n").ifEmpty { null }
                    )
                }
            }
        }

        override fun close() = session.close()

    }

    private val lock = Mutex()

    private val exporting = Mutex()

    // guarded by the lock
    private val scenes = mutableMapOf("draft" to Kept(scene {}, listOf("scene {}")))
    private val repls = mutableMapOf<String, Repl>()
    private var shown: Shown? = null

    override suspend fun execute(script: String, scene: String, session: String?): Execution {
        requireName(scene)
        var kept = false
        val onScene: suspend (Kept) -> Unit = {
            keep(scene, it)
            kept = true
        }
        // executed outside the lock, so that a long script holds only its own session
        val execution = if (session == null) {
            Repl(stage::check).use { it.execute(script, onScene) }
        } else {
            lock.withLock { repls.getOrPut(session) { Repl(stage::check) } }.execute(script, onScene)
        }
        return if (kept && execution is Execution.Success) execution.copy(scene = scene) else execution
    }

    override suspend fun keep(name: String, from: String) {
        requireName(name)
        val kept = lock.withLock { find(from) }
        keep(name, Kept(kept.scene, kept.scripts))
    }

    private suspend fun keep(name: String, kept: Kept) = lock.withLock {
        scenes[name] = kept
        val shown = shown
        if (shown == null || !isShown(name)) return@withLock
        // what moves goes on when the scene changes, but shaders know the time less exactly the later it is, and after hours it would be seen
        val current = if (shown.since.elapsedNow() > LONGEST) Shown(name, clock.markNow()).also { this.shown = it } else shown
        stage.update(kept.scene, current.since)
    }

    override suspend fun scenes(): List<SceneInfo> = lock.withLock {
        scenes.map { (name, kept) -> SceneInfo(name, kept.updated, isShown(name)) }.sortedBy { it.updated }
    }

    override suspend fun scripts(scene: String): List<String> = lock.withLock { find(scene).scripts }

    override suspend fun render(
        scene: String,
        viewpoint: Viewpoint?,
        time: Duration,
        width: Int,
        height: Int
    ): Image {
        require(!time.isNegative()) { "The time is before the scene started: $time" }
        val kept = lock.withLock { find(scene) }
        return stage.render(kept.scene, width, height, viewpoint?.toCamera() ?: kept.scene.camera, time)
    }

    override suspend fun renderViews(viewpoints: List<Viewpoint>, scene: String, time: Duration, width: Int, height: Int): Image {
        require(viewpoints.size in 1..9) { "The viewpoints are not from 1 to 9: ${viewpoints.size}" }
        require(!time.isNegative()) { "The time is before the scene started: $time" }
        // the same scene in all of them, even if it changes meanwhile
        val kept = lock.withLock { find(scene) }
        return viewpoints.map { stage.render(kept.scene, width, height, it.toCamera(), time) }.inRows()
    }

    private val library = lazy(::Library)

    override suspend fun lookUp(query: String, page: Int): String = withContext(Dispatchers.IO) { library.value.lookUp(query, page) }

    override suspend fun show(scene: String, viewpoint: Viewpoint?): Unit = lock.withLock {
        val kept = find(scene)
        // the way from a place in another scene would tell nothing
        val already = isShown(scene)
        val shown = shown?.takeIf { already } ?: Shown(scene, clock.markNow())
        stage.show(kept.scene, scene, shown.since, viewpoint?.toCamera(), glide = already)
        this.shown = shown
    }

    override suspend fun export(scene: String, title: String): String {
        val kept = lock.withLock { find(scene) }
        val shaders = stage.compileForWeb(kept.scene).toJson()
        // a single script keeps its lines, which the messages tell
        val script = kept.scripts.singleOrNull() ?: kept.scripts.asOneScript()
        // the compiler takes a lot of memory, so one at a time, while everything else goes on
        return exporting.withLock { withContext(Dispatchers.IO) { toWeb(title, script, shaders) } }
    }

    override suspend fun look(): Look? = lock.withLock {
        val shown = shown ?: return null
        val scene = find(shown.name).scene
        val sight = stage.look(scene) ?: return null
        Look(shown.name, sight.camera.toViewpoint(), sight.time, sight.image)
    }

    override fun close() {
        repls.values.forEach { it.close() }
        stage.close()
    }

    private fun isShown(name: String) = stage.visible && shown?.name == name

    private fun find(name: String): Kept = requireNotNull(scenes[name]) {
        "No scene '$name', there are: ${scenes.keys.joinToString { "'$it'" }}"
    }

    private fun requireName(name: String) = require(name.isNotBlank()) { "The name of a scene is blank" }

}

/** After which a changed scene starts again. */
private val LONGEST = 1.hours

private fun Viewpoint.toCamera() = Camera(eye.toVector(), target.toVector(), fieldOfView)

private fun Camera.toViewpoint() = Viewpoint(eye.toPoint(), target.toPoint(), fieldOfView)

private fun Point.toVector() = Vector3(x, y, z)

private fun Vector3.toPoint() = Point(x, y, z)

// toString is code of the script, which can fail as well
private fun Any?.text(): String = try {
    toString()
} catch (e: Exception) {
    "a value whose toString failed: $e"
}
