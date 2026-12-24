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

import com.xemantic.kotlin.test.assert
import org.openrndr.math.Vector3
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertFailsWith

class MaterialTest {

    @Test
    fun `should refuse what a shader cannot be given`() {
        // when
        val failures = listOf(
            assertFailsWith<IllegalArgumentException> { ShaderMaterial("", parameters = mapOf("name" to "text")) },
            assertFailsWith<IllegalArgumentException> { ShaderMaterial("", parameters = mapOf("1 x" to 1.0)) },
            assertFailsWith<IllegalArgumentException> { ShaderMaterial("", parameters = mapOf("time" to 1.0)) },
            assertFailsWith<IllegalArgumentException> { ShaderMaterial("", variables = listOf("")) },
            assertFailsWith<IllegalArgumentException> { ShaderMaterial("", variables = listOf("a", "a")) },
            assertFailsWith<IllegalArgumentException> { ShaderMaterial("", variables = List(5) { "v$it" }) }
        )

        // then
        assert(failures.map { it.message } == listOf(
            "The parameter 'name' is of a type a shader cannot be given: String",
            "Not a name in the shading language: '1 x'",
            "The parameter 'time' is there already, being the time since the scene started",
            "Not a name in the shading language: ''",
            "There are variables of the same name: [a, a]",
            "There are more than 4 variables: [v0, v1, v2, v3, v4]"
        ))
    }

    @Test
    fun `should have a stand-in for a shader in a glTF file`() {
        // given
        val scene = scene {
            part("ball", sphere(radius = 1.0)) { material = ShaderMaterial("", mapOf("to" to Vector3.UNIT_X)) }
        }

        // when
        val glb = scene.toGlb()

        // then
        assert("baseColorFactor" in glb.decodeToString())
    }

    @Test
    fun `should have the light a material gives off in a glTF file`() {
        // given
        val scene = scene {
            part("lamp", sphere(radius = 1.0)) { material = Material(Color(0xFF0000), emissive = 2.5) }
            part("ball", sphere(radius = 1.0))
        }

        // when
        val glb = scene.toGlb().decodeToString()

        // then
        assert(Regex(""""emissiveFactor":\[1(\.0)?,0(\.0)?,0(\.0)?\]""").findAll(glb).count() == 1)
        assert(""""KHR_materials_emissive_strength":{"emissiveStrength":2.5}""" in glb)
        assert(""""extensionsUsed":["KHR_materials_emissive_strength"]""" in glb)
        assertFailsWith<IllegalArgumentException> { Material(Color.WHITE, emissive = -1.0) }
        assertFailsWith<IllegalArgumentException> { Material(Color.WHITE, emissive = Double.NaN) }
    }

    @Test
    fun `should take colors of any model and of more than a screen can show`() {
        // given
        val green = Color(0x376B52)

        // when
        val material = Material(green.toHSLa(), roughness = 0.2) as PlainMaterial
        val vivid = Material(Color(1.4, -0.2, 0.5)) as PlainMaterial

        // then
        assert(material.color.srgb.zip(green.srgb).all { [a, b] -> abs(a - b) < 1e-6 })
        assert(vivid.color.linear == listOf(1.0, 0.0, 0.5))
        assert(ShaderMaterial("", mapOf("tint" to green.toLCHUVa())).parameters.size == 1)
        assertFailsWith<IllegalArgumentException> { Material(Color(Double.NaN, 0.0, 0.0)) }
        assertFailsWith<IllegalArgumentException> { Color(0x1000000) }
    }

}
