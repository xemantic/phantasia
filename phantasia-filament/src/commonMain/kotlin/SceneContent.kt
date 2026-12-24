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

import com.xemantic.phantasia.Part
import com.xemantic.phantasia.Pose
import com.xemantic.phantasia.Scene
import com.xemantic.phantasia.ShaderMaterial
import com.xemantic.phantasia.Sun
import com.xemantic.phantasia.linear
import com.xemantic.phantasia.toGlb
import io.github.erkko68.filament.Engine
import io.github.erkko68.filament.LightManager
import io.github.erkko68.filament.Material
import io.github.erkko68.filament.MaterialInstance
import io.github.erkko68.filament.gltfio.AssetConfiguration
import io.github.erkko68.filament.gltfio.AssetLoader
import io.github.erkko68.filament.gltfio.FilamentAsset
import io.github.erkko68.filament.gltfio.ResourceConfiguration
import io.github.erkko68.filament.gltfio.ResourceLoader
import io.github.erkko68.filament.gltfio.createUbershaderProvider
import org.openrndr.math.Vector3
import kotlin.time.Duration
import kotlin.time.DurationUnit
import io.github.erkko68.filament.Scene as FilamentScene

/** The parts of a [Scene], and the lights shining on them, put into a scene of Filament. */
internal class SceneContent(
    private val engine: Engine,
    private val filamentScene: FilamentScene,
    private val compiler: Shaders
) : AutoCloseable {

    private val materials = createUbershaderProvider(engine)

    private val loader = AssetLoader.create(AssetConfiguration(engine, materials, engine.entityManager))

    private val reflections = Reflections(engine, filamentScene)

    private val sunEntity = engine.entityManager.create()

    private var shown: Scene? = null

    private var asset: FilamentAsset? = null

    private val shaders = mutableMapOf<ShaderSource, Material>()

    private val shaderInstances = mutableListOf<MaterialInstance>()

    /** Has the [scene] there instead of the one before: a scene never changes, so the same one is there already. */
    fun show(scene: Scene) {
        if (scene === shown) return
        // before anything of the scene shown is gone, as this one might not compile
        val compiled = compiler.of(scene)
        clear()
        reflections.show(scene.surroundings)
        // a scene without parts is a glTF file without nodes, which there is no need to load
        if (scene.parts.isNotEmpty()) {
            val asset = checkNotNull(loader.createAsset(scene.toGlb())) { "Filament cannot load the parts of the scene" }
            this.asset = asset
            val resources = ResourceLoader(ResourceConfiguration(engine))
            resources.loadResources(asset)
            resources.destroy()
            scene.parts.forEach { part ->
                (part.material as? ShaderMaterial)?.let { paint(asset, part.name, it, compiled) }
                if (!part.castsShadow) {
                    val renderables = engine.renderableManager
                    renderables.setCastShadows(renderables.getInstance(asset.getFirstEntityByName(part.name)), false)
                }
            }
            filamentScene.addEntities(asset.entities)
        }
        scene.sun?.let(::shine)
        shown = scene
    }

    /**
     * Has what moves where it is at the [time] since the scene started, which the shaders know as well.
     *
     * @throws IllegalArgumentException if a movement fails, everything staying where it is.
     */
    fun tick(time: Duration) {
        val seconds = time.toDouble(DurationUnit.SECONDS)
        val poses = shown?.parts.orEmpty().filter { it.isMoving }.map { it to it.at(seconds) }
        val transforms = engine.transformManager
        poses.forEach { [part, pose] ->
            transforms.setTransform(transforms.getInstance(asset!!.getFirstEntityByName(part.name)), part.matrix(pose))
        }
        shaderInstances.forEach { it.setParameter(TIME, seconds.toFloat()) }
    }

    /** Column by column. */
    private fun Part.matrix(pose: Pose): DoubleArray {
        val x = pose.rotation * Vector3.UNIT_X * scale.x
        val y = pose.rotation * Vector3.UNIT_Y * scale.y
        val z = pose.rotation * Vector3.UNIT_Z * scale.z
        val at = pose.position
        return doubleArrayOf(x.x, x.y, x.z, 0.0, y.x, y.y, y.z, 0.0, z.x, z.y, z.z, 0.0, at.x, at.y, at.z, 1.0)
    }

    private fun paint(asset: FilamentAsset, part: String, material: ShaderMaterial, compiled: Map<ShaderSource, ByteArray>) {
        val source = material.source()
        val shader = shaders.getOrPut(source) {
            checkNotNull(Material.Builder().payload(compiled.getValue(source)).build(engine)) { "Filament cannot load the material of '$part'" }
        }
        val instance = shader.createInstance()
        shaderInstances += instance
        instance.set(material.parameters)
        val renderables = engine.renderableManager
        val renderable = renderables.getInstance(asset.getFirstEntityByName(part))
        renderables.setMaterialInstanceAt(renderable, 0, instance)
        // Filament knows only where the shape is before the shader moves it, and leaves out what is outside of the picture
        if (material.vertex != null) renderables.setCulling(renderable, false)
        // it would be as dark as the one of something opaque
        if (material.blending != ShaderMaterial.Blending.OPAQUE) renderables.setCastShadows(renderable, false)
    }

    private fun shine(sun: Sun) {
        val direction = -sun.from.normalized
        val [red, green, blue] = sun.color.linear.map { it.toFloat() }
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .direction(direction.x.toFloat(), direction.y.toFloat(), direction.z.toFloat())
            .color(red, green, blue)
            .intensity((100_000 * sun.strength).toFloat())
            .castShadows(true)
            .build(engine, sunEntity)
        filamentScene.addEntity(sunEntity)
    }

    private fun clear() {
        if (shown?.sun != null) {
            filamentScene.remove(sunEntity)
            engine.lightManager.destroy(sunEntity)
        }
        asset?.let {
            filamentScene.removeEntities(it.entities)
            loader.destroyAsset(it)
        }
        // after what is made of them
        shaderInstances.forEach(engine::destroy)
        shaderInstances.clear()
        shaders.values.forEach(engine::destroy)
        shaders.clear()
        asset = null
        shown = null
    }

    override fun close() {
        clear()
        engine.entityManager.destroy(sunEntity)
        reflections.close()
        materials.destroyMaterials()
        AssetLoader.destroy(loader)
        materials.destroy()
    }

}
