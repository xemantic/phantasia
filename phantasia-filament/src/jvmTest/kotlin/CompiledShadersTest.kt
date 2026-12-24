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

import com.xemantic.kotlin.test.assert
import com.xemantic.phantasia.Scene
import com.xemantic.phantasia.ShaderMaterial
import com.xemantic.phantasia.scene
import com.xemantic.phantasia.sphere
import io.github.erkko68.filament.Engine
import kotlin.test.Test
import kotlin.test.assertFailsWith

class CompiledShadersTest {

    private fun ball(roughness: Any): Scene = scene {
        part("ball", sphere(radius = 1.0)) {
            material = ShaderMaterial(
                "void material(inout MaterialInputs material) { prepareMaterial(material); material.roughness = float(materialParams.x); }",
                parameters = mapOf("x" to roughness)
            )
        }
    }

    @Test
    fun `should render a scene with shaders compiled ahead and stored`() {
        // given
        val stored = MaterialCompiler(Engine.Backend.NOOP).compiled(ball(0.1)).toJson()
        val engine = Engine.create(Engine.Backend.NOOP)!!

        // when
        // another value of a parameter needs no other shader
        val pixels = engine.renderOffscreen(ball(0.2), width = 16, height = 16, materials = CompiledShaders.fromJson(stored))

        // then
        assert(pixels.size == 16 * 16 * 4)
        Engine.destroy(engine)
    }

    @Test
    fun `should tell which part has a shader not compiled ahead`() {
        // given
        val shaders = MaterialCompiler(Engine.Backend.NOOP).compiled(ball(0.1))
        val engine = Engine.create(Engine.Backend.NOOP)!!

        // when
        val message = assertFailsWith<IllegalArgumentException> {
            engine.renderOffscreen(ball(1), width = 16, height = 16, materials = shaders)
        }.message!!

        // then
        assert("'ball'" in message)
        assert("not among the ones compiled ahead" in message)
        Engine.destroy(engine)
    }

    @Test
    fun `should compile shaders for the web`() {
        // when
        val web = MaterialCompiler.forWeb().compiled(ball(0.1)).toJson()

        // then
        assert(web != MaterialCompiler(Engine.Backend.NOOP).compiled(ball(0.1)).toJson())
    }

    @Test
    fun `should keep the keyword highp in a shader for the web with a parameter named high`() {
        // given
        val material = ShaderMaterial(
            "void material(inout MaterialInputs material) { prepareMaterial(material); material.roughness = materialParams.high; }",
            parameters = mapOf("high" to 0.5)
        )

        // when
        val shader = MaterialCompiler.forWeb().of(material.source()).toString(Charsets.ISO_8859_1)

        // then
        assert("highp float" in shader)
        // the name replaced by a letter also within the keyword
        assert(!Regex("[^a-z][a-z]p float").containsMatchIn(shader))
    }

}
