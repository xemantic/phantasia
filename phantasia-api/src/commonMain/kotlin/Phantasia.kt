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

package com.xemantic.phantasia.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * 3D scenes described with Kotlin scripts, to be seen by you, and by the user in a window.
 *
 * Scenes are kept by name. The one you work on is the `draft`, empty at first:
 * ```kotlin
 * phantasia.execute("""scene { part("ball", sphere(radius = 1.0)) }""")
 * val image = phantasia.render() // for you only
 * phantasia.keep("grey ball") // the draft can change now
 * phantasia.show("grey ball") // to the user
 * ```
 * An operation given the name of no scene fails, naming the scenes there are.
 */
// Each operation has to stay callable remotely: suspending, not overloaded, of serializable parameters and results,
// and a script is given as text, never as a path, as the server might not share the file system of the caller
public interface Phantasia {

    /**
     * Executes the [script]. When it evaluates to a scene, the scene is kept as [scene], replacing the one of this name,
     * also in the window, if shown there, the user staying where they went to look at it from. A failure changes no scene.
     * @param session the name of the REPL to execute in, its declarations staying visible to the later scripts of it,
     * `null` for a fresh one, e.g. for a script of a file, which has to work on its own
     */
    public suspend fun execute(
        script: String,
        scene: String = "draft",
        session: String? = "default"
    ): Execution

    /** Keeps the scene [from] also as [name], replacing the one of this name. */
    public suspend fun keep(name: String, from: String = "draft")

    /** The scenes kept, in the order of their [SceneInfo.updated]. */
    public suspend fun scenes(): List<SceneInfo>

    /** The scripts the [scene] is made by, executed in this order in a fresh session, e.g. to save it to a file,
     * without the ones of its session which failed. */
    public suspend fun scripts(scene: String = "draft"): List<String>

    /**
     * Renders the [scene] offscreen, the user not seeing it.
     * @param viewpoint `null` for the one of the scene
     * @param time since the scene started, moving what moves
     */
    public suspend fun render(
        scene: String = "draft",
        viewpoint: Viewpoint? = null,
        time: Duration = Duration.ZERO,
        width: Int = 1024,
        height: Int = 768
    ): Image

    /**
     * Renders the [scene] from each of the [viewpoints], up to 9 of them, into a single picture, in rows from the left to the right, for whom checks it at a glance.
     * @param width of each of the views, and so is the [height]
     */
    public suspend fun renderViews(
        viewpoints: List<Viewpoint>,
        scene: String = "draft",
        time: Duration = Duration.ZERO,
        width: Int = 768,
        height: Int = 576
    ): Image

    /**
     * What there is to be used by a script: the DSL, OPENRNDR, and its extensions.
     * @param query a full name, like `com.xemantic.phantasia.surface`, for its signature, or anything else to be found within the names
     * @param page from 1, as there might be a lot
     */
    public suspend fun lookUp(query: String, page: Int = 1): String

    /**
     * Shows the [scene] to the user, opening the window if there is none, and takes them to the [viewpoint], wherever they went before,
     * so call it to present something, or when they are lost, but not after each [execute], which updates the window on its own.
     * @param viewpoint `null` for the one of the scene, which they can return to on their own as well
     */
    public suspend fun show(scene: String = "draft", viewpoint: Viewpoint? = null)

    /**
     * The [scene] as a web page of a single file, for whoever has no phantasia, executing its scripts in the browser.
     * It fails when they use what is only on the JVM, or have dependencies. It takes several seconds.
     * @return the HTML
     */
    public suspend fun export(scene: String = "draft", title: String = scene): String

    /** What the user sees now, from where they went, with their annotations, `null` when there is no window. */
    public suspend fun look(): Look?

}

/** The [Phantasia.scripts] as a single one, as the imports of a script have to be at its beginning. */
public fun List<String>.asOneScript(): String {
    val [imports, others] = flatMap { it.trim().lines() }.partition { it.startsWith("import ") }
    return (imports.distinct() + others).joinToString("\n")
}

/** The outcome of [Phantasia.execute]. */
@Serializable
public sealed interface Execution {

    /**
     * @property value the last expression of the script, as text
     * @property scene the name of the scene it evaluated to, `null` if it did not evaluate to one
     */
    @Serializable
    @SerialName("success")
    public data class Success(
        val value: String,
        val scene: String? = null,
        val warnings: String? = null
    ) : Execution

    /** @property message pointing to what is wrong in the script, or in the scene, e.g. a mesh which cannot be rendered */
    @Serializable
    @SerialName("failure")
    public data class Failure(
        val message: String
    ) : Execution

}

/** @property shown whether the user sees it in the window */
@Serializable
public data class SceneInfo(
    val name: String,
    val updated: Instant,
    val shown: Boolean
)

/** In meters: [x] to the right, [y] up, [z] towards the viewer. */
@Serializable
public data class Point(
    val x: Double,
    val y: Double,
    val z: Double
) {
    init {
        require(x.isFinite() && y.isFinite() && z.isFinite()) { "Not a finite point: ($x, $y, $z)" }
    }
}

/**
 * Where a scene is looked at from.
 * @property fieldOfView vertical, in degrees
 */
@Serializable
public data class Viewpoint(
    val eye: Point,
    val target: Point = Point(0.0, 0.0, 0.0),
    val fieldOfView: Double = 45.0
) {
    init {
        require(eye != target) { "The eye is at the target: $eye" }
        require(fieldOfView > 0.0 && fieldOfView < 180.0) { "The fieldOfView is not between 0 and 180 degrees: $fieldOfView" }
    }
}

/** @property bytes of a PNG */
@Serializable
public class Image(
    @Serializable(with = Base64Serializer::class)
    public val bytes: ByteArray,
    public val width: Int,
    public val height: Int
)

/**
 * What the user sees.
 * @property time since the scene started
 * @property image with the [annotations] drawn on it
 */
@Serializable
public data class Look(
    val scene: String,
    val viewpoint: Viewpoint,
    val time: Duration,
    val image: Image,
    val annotations: List<Annotation> = emptyList()
)

/**
 * What the user marked.
 * @property parts the names of the parts of the scene under the mark, the closest one first
 */
@Serializable
public data class Annotation(
    val area: Area,
    val parts: List<String> = emptyList(),
    val comment: String? = null
)

/** In pixels of the [Look.image], from its top left corner. */
@Serializable
public data class Area(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int
)
