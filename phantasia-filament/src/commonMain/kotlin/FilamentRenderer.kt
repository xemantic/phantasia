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

import com.xemantic.phantasia.Scene
import io.github.erkko68.filament.BlendMode
import io.github.erkko68.filament.Engine
import io.github.erkko68.filament.Renderer
import io.github.erkko68.filament.SwapChain
import io.github.erkko68.filament.Viewport

/**
 * Renders a [Scene] with Filament.
 *
 * All of it, [close] included, is to be called from the thread the [engine] was created on.
 *
 * @param engine what renders, still the caller's to destroy, once this renderer is closed.
 * @param swapChain where to render, still the caller's to destroy as well.
 */
public class FilamentRenderer(
    private val engine: Engine,
    private val swapChain: SwapChain
) : AutoCloseable {

    private val renderer = engine.createRenderer()

    private val filamentScene = engine.createScene()

    private val cameraEntity = engine.entityManager.create()

    private val view = engine.createView().apply {
        scene = filamentScene
        camera = engine.createCamera(cameraEntity)
        // blended over the background, which an opaque view would tone map together with the scene
        blendMode = BlendMode.TRANSLUCENT
    }

    /**
     * Renders a frame of the given size, in pixels.
     *
     * @return `false` if the frame was skipped, as the engine is still busy with the ones before.
     */
    public fun render(scene: Scene, width: Int, height: Int): Boolean =
        render(scene, width, height, beforeEnd = {})

    // the pixels of a frame can be read only before it ends
    internal fun render(
        scene: Scene,
        width: Int,
        height: Int,
        beforeEnd: (Renderer) -> Unit
    ): Boolean {
        view.viewport = Viewport(0, 0, width, height)
        renderer.clearOptions = Renderer.ClearOptions().apply {
            clear = true
            clearColor = with(scene.background) {
                doubleArrayOf(red.toDouble(), green.toDouble(), blue.toDouble(), 1.0)
            }
        }
        if (!renderer.beginFrame(swapChain)) return false
        renderer.render(view)
        beforeEnd(renderer)
        renderer.endFrame()
        return true
    }

    override fun close() {
        engine.destroy(view)
        engine.destroy(filamentScene)
        engine.destroyCameraComponent(cameraEntity)
        engine.entityManager.destroy(cameraEntity)
        engine.destroy(renderer)
    }

}
