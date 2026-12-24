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

import com.xemantic.phantasia.Camera
import com.xemantic.phantasia.Scene
import com.xemantic.phantasia.api.Image
import com.xemantic.phantasia.filament.CompiledShaders
import kotlin.time.Duration
import kotlin.time.TimeMark

/** Where scenes are seen: offscreen, and in the window of the user. */
internal interface Stage : AutoCloseable {

    /** Whether there is a window, which the user can close at any time. */
    val visible: Boolean

    /** @throws IllegalArgumentException telling why the [scene] cannot be rendered. */
    suspend fun check(scene: Scene)

    /** @throws IllegalArgumentException telling which shader of the [scene] does not compile for the web. */
    suspend fun compileForWeb(scene: Scene): CompiledShaders

    suspend fun render(scene: Scene, width: Int, height: Int, camera: Camera = scene.camera, time: Duration = Duration.ZERO): Image

    /**
     * Has the [scene] in the window, opening it if there is none.
     * @param since when the scene started, what moves in it being where it is after that time
     * @param camera where the user is taken to, `null` for the one of the scene, also when an [update] changes it
     * @param glide whether they see the way there from where they are
     */
    suspend fun show(scene: Scene, title: String, since: TimeMark, camera: Camera? = null, glide: Boolean = false)

    /**
     * Has the [scene] in the window instead of an earlier version of it, the user staying where they went.
     * @param since when the scene started
     */
    suspend fun update(scene: Scene, since: TimeMark)

    /** The [scene] as it is seen in the window, once the user is where they are taken to, `null` if there is none. */
    suspend fun look(scene: Scene): Sight?

}

/** What the user sees, the [camera] they see it from, which they can move, and the [time] since the scene started. */
internal class Sight(val image: Image, val camera: Camera, val time: Duration)
