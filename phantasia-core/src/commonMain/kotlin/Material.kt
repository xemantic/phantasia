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

package com.xemantic.phantasia

import org.openrndr.color.ConvertibleToColorRGBa
import org.openrndr.math.Vector2
import org.openrndr.math.Vector3
import org.openrndr.math.Vector4

/** What a part is made of. */
public sealed interface Material

/** Something of a [color], see the other [Material]. */
public data class PlainMaterial(
    public val color: Color,
    public val roughness: Double,
    public val metallic: Double = 0.0,
    public val emissive: Double = 0.0
) : Material {
    init {
        requireFinite("color", color)
        require(roughness in 0.0..1.0) { "The roughness is not from 0 to 1: $roughness" }
        require(metallic in 0.0..1.0) { "The metallic is not from 0 to 1: $metallic" }
        require(emissive >= 0 && emissive.isFinite()) { "The emissive is negative, or not finite: $emissive" }
    }
}

/**
 * Something of a [color].
 *
 * @param roughness from 0 of what is polished to 1 of chalk.
 * @param metallic 1 of a metal, whose color is the one of what it reflects, so it needs [Surroundings] with something to be seen in it.
 * @param emissive how much light of its [color] it gives off by itself, like a lamp, or a screen, 1 being the color itself in the dark,
 *   to which the light it reflects is added. It lights nothing around.
 */
public fun Material(color: ConvertibleToColorRGBa, roughness: Double = 0.5, metallic: Double = 0.0, emissive: Double = 0.0): Material =
    PlainMaterial(color.toRGBa(), roughness, metallic, emissive)

/**
 * A material written in the shading language of Filament, see [Materials](https://google.github.io/filament/Materials.md.html),
 * for full control over how a part looks:
 *
 * ```kotlin
 * material = ShaderMaterial(
 *     parameters = mapOf("tint" to Color(0xE0263C), "stripes" to 8.0),
 *     variables = listOf("local"),
 *     vertex = """
 *         void materialVertex(inout MaterialVertexInputs material) {
 *             material.local = getPosition(); // within the part, whatever its place in the scene
 *         }
 *     """,
 *     fragment = """
 *         void material(inout MaterialInputs material) {
 *             prepareMaterial(material);
 *             float stripe = step(0.5, fract(variable_local.y * materialParams.stripes));
 *             material.baseColor.rgb = mix(vec3(1.0), materialParams.tint, stripe);
 *             material.roughness = 0.3;
 *         }
 *     """
 * )
 * ```
 *
 * @property fragment the `material` function, what the surface is like at a point of it.
 * @property parameters the fields of `materialParams`, of the type of the value: `Double` a `float`, `Int` an `int`, `Boolean` a `bool`,
 *   [Vector2], [Vector3], [Vector4] a `float2`, `float3`, `float4`, and a color, also of another model, a `float3` of linear light.
 *   Changing only the values needs no compilation.
 *   There is always also `materialParams.time`, a `float` of the seconds since the scene started, for what moves.
 * @property variables names of at most 4 `float4`, set by the [vertex] function as `material.name`, read in the [fragment] one as `variable_name`.
 * @property vertex the `materialVertex` function, e.g. moving the points of the surface by `material.worldPosition`.
 */
public data class ShaderMaterial(
    public val fragment: String,
    public val parameters: Map<String, Any> = emptyMap(),
    public val variables: List<String> = emptyList(),
    public val vertex: String? = null,
    public val shading: Shading = Shading.LIT,
    public val blending: Blending = Blending.OPAQUE,
    public val doubleSided: Boolean = false
) : Material {

    /** How the light is worked out, `UNLIT` having only the `baseColor` and the `emissive` one. */
    public enum class Shading { LIT, UNLIT, CLOTH, SUBSURFACE }

    /**
     * What happens to what is behind, by the alpha of the `baseColor`, whose color has to be given multiplied by the alpha:
     * `TRANSPARENT` fades the color, but no highlights, like glass, `FADE` fades all, `ADD` adds light.
     */
    public enum class Blending { OPAQUE, TRANSPARENT, FADE, ADD }

    init {
        require("time" !in parameters) { "The parameter 'time' is there already, being the time since the scene started" }
        require(variables.size <= 4) { "There are more than 4 variables: $variables" }
        require(variables.distinct().size == variables.size) { "There are variables of the same name: $variables" }
        (parameters.keys + variables).forEach {
            require(it.isIdentifier()) { "Not a name in the shading language: '$it'" }
        }
        parameters.forEach { (name, value) ->
            require(value is Double || value is Int || value is Boolean || value is ConvertibleToColorRGBa ||
                    value is Vector2 || value is Vector3 || value is Vector4) {
                "The parameter '$name' is of a type a shader cannot be given: ${value::class.simpleName}"
            }
        }
    }

}

private fun String.isIdentifier() =
    isNotEmpty() && first() !in '0'..'9' && all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' }
