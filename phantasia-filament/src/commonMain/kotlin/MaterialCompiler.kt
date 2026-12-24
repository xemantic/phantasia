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
import com.xemantic.phantasia.ShaderMaterial
import com.xemantic.phantasia.linear
import io.github.erkko68.filament.Engine
import io.github.erkko68.filament.MaterialInstance
import io.github.erkko68.filament.UserVariantFilterBit
import io.github.erkko68.filament.filamat.MaterialBuilder
import org.openrndr.color.ConvertibleToColorRGBa
import org.openrndr.math.Vector2
import org.openrndr.math.Vector3
import org.openrndr.math.Vector4

/**
 * Compiles each [ShaderMaterial], keeping the ones compiled last, so share one between the renderers of a [backend].
 * It is to be used from a single thread.
 */
public class MaterialCompiler private constructor(
    private val target: ShaderTarget
) : Shaders() {

    public constructor(backend: Engine.Backend) : this(
        when (backend) {
            Engine.Backend.METAL -> ShaderTarget.METAL
            Engine.Backend.VULKAN -> ShaderTarget.VULKAN
            else -> ShaderTarget.OPENGL
        }
    )

    public companion object {

        /** Compiles for WebGL, whatever this runs on, to have the shaders [compiled] ahead. */
        public fun forWeb(): MaterialCompiler = MaterialCompiler(ShaderTarget.WEB)

    }

    private val recent = LinkedHashMap<ShaderSource, ByteArray>()

    /**
     * Compiles all the shaders of the [scene], to know that it can be rendered.
     *
     * @throws IllegalArgumentException telling the part, and what is wrong in which line.
     */
    public fun compile(scene: Scene) {
        of(scene)
    }

    /**
     * Compiles all the shaders of the [scene], to render it where there is no compiler.
     *
     * @throws IllegalArgumentException telling the part, and what is wrong in which line.
     */
    public fun compiled(scene: Scene): CompiledShaders = CompiledShaders(of(scene).mapKeys { it.key.key })

    override fun of(source: ShaderSource): ByteArray {
        // the one used last goes to the end
        val known = recent.remove(source)
        val data = known ?: source.build(target).let {
            require(it.isValid) { source.explained(explain(source, target)) }
            it.data
        }
        recent[source] = data
        if (recent.size > CACHED) recent.remove(recent.keys.first())
        return data
    }
}

internal enum class ShaderTarget(
    val api: MaterialBuilder.TargetApi,
    val platform: MaterialBuilder.Platform = MaterialBuilder.Platform.DESKTOP
) {
    METAL(MaterialBuilder.TargetApi.METAL),
    VULKAN(MaterialBuilder.TargetApi.VULKAN),
    OPENGL(MaterialBuilder.TargetApi.OPENGL),
    // WebGL is the OpenGL of mobile devices
    WEB(MaterialBuilder.TargetApi.OPENGL, MaterialBuilder.Platform.MOBILE)
}

private const val CACHED = 100

/** What of a [ShaderMaterial] is compiled: all but the values of its parameters. */
internal data class ShaderSource(
    val fragment: String,
    val vertex: String?,
    val parameters: Map<String, MaterialBuilder.UniformType>,
    val variables: List<String>,
    val shading: MaterialBuilder.Shading,
    val blending: MaterialBuilder.BlendingMode,
    val doubleSided: Boolean
) {

    fun build(target: ShaderTarget) = run {
        MaterialBuilder.init()
        val builder = MaterialBuilder()
            .name("shader")
            .platform(target.platform)
            .targetApi(target.api)
            // keeps the names of the parameters, which Filament otherwise shortens in the text of a shader,
            // also within its keywords: a parameter `high` makes `dp` of `highp`
            .generateDebugInfo(target.api == MaterialBuilder.TargetApi.OPENGL)
            .shading(shading)
            .blending(blending)
            .doubleSided(doubleSided)
            // what no scene has: the fewer variants, the sooner it is compiled
            .variantFilter(
                UserVariantFilterBit.SKINNING or UserVariantFilterBit.FOG or UserVariantFilterBit.VSM or
                        UserVariantFilterBit.SSR or UserVariantFilterBit.STE
            )
            .material(fragment)
        vertex?.let { builder.materialVertex(it) }
        // the default is allowed to be of 16 bits, not telling a second from the next one after an hour
        parameters.forEach { (name, type) -> builder.parameter(name, type, MaterialBuilder.ParameterPrecision.HIGH) }
        variables.forEachIndexed { index, name -> builder.variable(MaterialBuilder.Variable.entries[index], name) }
        builder.build()
    }

    /** The [output] of the compiler, as `ERROR: 0:3: 'x' : no such field`, with the lines it is about. */
    fun explained(output: Explanation): String {
        val lines = (if (output.ofVertex) vertex.orEmpty() else fragment).lines()
        val function = if (output.ofVertex) "vertex" else "fragment"
        return output.text.lines()
            .filter { it.startsWith("ERROR: ") }
            .map { it.removePrefix("ERROR: ").trim() }
            // these tell nothing more
            .filterNot { it.endsWith("No code generated.") || it.endsWith("compilation terminated") }
            // told again for each use of what is wrong
            .distinct()
            .joinToString("\n") { error ->
                val number = error.removePrefix("0:").substringBefore(':').toIntOrNull()
                val message = if (number == null) error else error.removePrefix("0:$number:").trim().removePrefix("'' :").trim()
                val line = number?.let { lines.getOrNull(it - 1) }
                // a line which is not there is of the code Filament adds around
                if (line == null) "$function: $message" else "$function:$number: $message\n  | ${line.trim()}"
            }
            .ifEmpty { "$function: the compiler does not tell why" }
    }

}

/** What the compiler printed, and whether it is about the vertex function. */
internal class Explanation(val ofVertex: Boolean, val text: String)

/** Asks the compiler again what is wrong with the [source], as it only prints it, from native code. */
internal expect fun explain(source: ShaderSource, target: ShaderTarget): Explanation

/** The parameter each shader has, set for each frame. */
internal const val TIME = "time"

internal fun ShaderMaterial.source() = ShaderSource(
    fragment, vertex,
    parameters = parameters.mapValues { (_, value) ->
        when (value) {
            is Double -> MaterialBuilder.UniformType.FLOAT
            is Int -> MaterialBuilder.UniformType.INT
            is Boolean -> MaterialBuilder.UniformType.BOOL
            is Vector2 -> MaterialBuilder.UniformType.FLOAT2
            is Vector3, is ConvertibleToColorRGBa -> MaterialBuilder.UniformType.FLOAT3
            is Vector4 -> MaterialBuilder.UniformType.FLOAT4
            else -> error("Refused by ShaderMaterial: $value")
        }
    } + (TIME to MaterialBuilder.UniformType.FLOAT),
    variables,
    shading = when (shading) {
        ShaderMaterial.Shading.LIT -> MaterialBuilder.Shading.LIT
        ShaderMaterial.Shading.UNLIT -> MaterialBuilder.Shading.UNLIT
        ShaderMaterial.Shading.CLOTH -> MaterialBuilder.Shading.CLOTH
        ShaderMaterial.Shading.SUBSURFACE -> MaterialBuilder.Shading.SUBSURFACE
    },
    blending = when (blending) {
        ShaderMaterial.Blending.OPAQUE -> MaterialBuilder.BlendingMode.OPAQUE
        ShaderMaterial.Blending.TRANSPARENT -> MaterialBuilder.BlendingMode.TRANSPARENT
        ShaderMaterial.Blending.FADE -> MaterialBuilder.BlendingMode.FADE
        ShaderMaterial.Blending.ADD -> MaterialBuilder.BlendingMode.ADD
    },
    doubleSided
)

internal fun MaterialInstance.set(parameters: Map<String, Any>) = parameters.forEach { (name, value) ->
    when (value) {
        is Double -> setParameter(name, value.toFloat())
        is Int -> setParameter(name, value)
        is Boolean -> setParameter(name, value)
        is Vector2 -> setParameter(name, value.x.toFloat(), value.y.toFloat())
        is Vector3 -> setParameter(name, value.x.toFloat(), value.y.toFloat(), value.z.toFloat())
        is Vector4 -> setParameter(name, value.x.toFloat(), value.y.toFloat(), value.z.toFloat(), value.w.toFloat())
        is ConvertibleToColorRGBa -> {
            val [red, green, blue] = value.linear.map { it.toFloat() }
            setParameter(name, red, green, blue)
        }
    }
}
