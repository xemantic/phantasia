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

import com.xemantic.phantasia.Camera
import com.xemantic.phantasia.Scene
import com.xemantic.phantasia.srgb
import io.github.erkko68.filament.AntiAliasing
import io.github.erkko68.filament.BlendMode
import io.github.erkko68.filament.ColorGrading
import io.github.erkko68.filament.Engine
import io.github.erkko68.filament.MultiSampleAntiAliasingOptions
import io.github.erkko68.filament.Renderer
import io.github.erkko68.filament.SwapChain
import io.github.erkko68.filament.ToneMapper
import io.github.erkko68.filament.Viewport
import kotlin.time.Duration

/**
 * Renders a [Scene] of Phantasia with Filament.
 *
 * It is to be used only from the thread the [engine] was created on,
 * and closed before the [swapChain], and the [engine], are destroyed.
 */
public class FilamentRenderer(
    private val engine: Engine,
    private val swapChain: SwapChain,
    materials: Shaders = MaterialCompiler(engine.backend)
) : AutoCloseable {

    private val renderer = engine.createRenderer()

    private val filamentScene = engine.createScene()

    private val cameraEntity = engine.entityManager.create()

    private val filamentCamera = engine.createCamera(cameraEntity)

    // the default one turns a pure green into a yellowish one, while this one keeps the colors a scene tells
    private val toneMapping = ToneMapper.PBRNeutralToneMapper().let {
        // a lower quality leaves visible rings around a highlight
        val grading = ColorGrading.Builder().quality(ColorGrading.QualityLevel.ULTRA).toneMapper(it).build(engine)
        it.close()
        grading
    }

    private val view = engine.createView().apply {
        colorGrading = toneMapping
        scene = filamentScene
        camera = filamentCamera
        // blended over the background, which an opaque view would tone map together with the scene
        blendMode = BlendMode.TRANSLUCENT
        // the default FXAA leaves dots along the edges of what is over nothing
        antiAliasing = AntiAliasing.NONE
        multiSampleAntiAliasingOptions = MultiSampleAntiAliasingOptions().apply {
            enabled = true
            sampleCount = 4
        }
    }

    private val content = SceneContent(engine, filamentScene, materials)

    /**
     * Renders a frame of the given size, in pixels, as seen by the [camera].
     *
     * @param time since the scene started, moving what moves
     * @throws IllegalArgumentException if a material of the scene does not compile, the scene rendered before staying, or if a movement fails.
     * @return `false` if the frame was skipped, as the engine is still busy with the ones before.
     */
    public fun render(scene: Scene, width: Int, height: Int, camera: Camera = scene.camera, time: Duration = Duration.ZERO): Boolean =
        render(scene, width, height, camera, time, beforeEnd = {})

    // the pixels of a frame can be read only before it ends
    internal fun render(
        scene: Scene,
        width: Int,
        height: Int,
        camera: Camera,
        time: Duration,
        beforeEnd: (Renderer) -> Unit
    ): Boolean {
        content.show(scene)
        content.tick(time)
        look(camera, aspect = width.toDouble() / height)
        view.viewport = Viewport(0, 0, width, height)
        renderer.clearOptions = Renderer.ClearOptions().apply {
            clear = true
            clearColor = (scene.background.srgb + 1.0).toDoubleArray()
        }
        if (!renderer.beginFrame(swapChain)) return false
        renderer.render(view)
        beforeEnd(renderer)
        renderer.endFrame()
        return true
    }

    private fun look(camera: Camera, aspect: Double) {
        val [eye, target, fieldOfView] = camera
        val ahead = target - eye
        // relative to how far it looks, so that a scene of any size is seen
        filamentCamera.setProjection(fieldOfView, aspect, near = ahead.length * 0.01, far = ahead.length * 1000)
        // looking straight up, or down, no direction is up: the top of the picture is then what is farther away
        val vertical = ahead.normalized.let { it.x * it.x + it.z * it.z } < 1e-12
        filamentCamera.lookAt(
            eye.x, eye.y, eye.z,
            target.x, target.y, target.z,
            0.0, if (vertical) 0.0 else 1.0, if (vertical) -1.0 else 0.0
        )
    }

    override fun close() {
        content.close()
        engine.destroy(view)
        engine.destroy(toneMapping)
        engine.destroy(filamentScene)
        engine.destroyCameraComponent(cameraEntity)
        engine.entityManager.destroy(cameraEntity)
        engine.destroy(renderer)
    }

}
