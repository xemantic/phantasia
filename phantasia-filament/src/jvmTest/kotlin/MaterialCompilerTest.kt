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
import com.xemantic.phantasia.Color
import com.xemantic.phantasia.Scene
import com.xemantic.phantasia.ShaderMaterial
import com.xemantic.phantasia.scene
import com.xemantic.phantasia.sphere
import io.github.erkko68.filament.Engine
import org.openrndr.math.Vector2
import org.openrndr.math.Vector3
import org.openrndr.math.Vector4
import kotlin.test.Test
import kotlin.test.assertFailsWith

class MaterialCompilerTest {

    private val compiler = MaterialCompiler(Engine.Backend.NOOP)

    private fun ball(shader: ShaderMaterial): Scene = scene { part("ball", sphere(radius = 1.0)) { material = shader } }

    private fun failure(shader: ShaderMaterial) =
        assertFailsWith<IllegalArgumentException> { compiler.compile(ball(shader)) }.message

    @Test
    fun `should compile and render a shader given parameters of all types`() {
        // given
        val scene = ball(
            ShaderMaterial(
                parameters = mapOf(
                    "a" to 1.0, "b" to 2, "c" to true, "d" to Color.WHITE,
                    "e" to Vector2.ZERO, "f" to Vector3.ZERO, "g" to Vector4.ZERO
                ),
                variables = listOf("local"),
                vertex = "void materialVertex(inout MaterialVertexInputs material) { material.local = getPosition(); }",
                fragment = """
                    void material(inout MaterialInputs material) {
                        prepareMaterial(material);
                        if (materialParams.c) material.baseColor.rgb = materialParams.d * materialParams.a * float(materialParams.b);
                        material.baseColor.rgb += materialParams.f + vec3(materialParams.e, materialParams.g.w) + variable_local.xyz;
                    }
                """
            )
        )
        val engine = Engine.create(Engine.Backend.NOOP)!!

        // when
        val pixels = engine.renderOffscreen(scene, width = 16, height = 16, materials = compiler)

        // then
        assert(pixels.size == 16 * 16 * 4)
        Engine.destroy(engine)
    }

    @Test
    fun `should compile once more only for another source but not for another value`() {
        // given
        fun shader(value: Any) = ShaderMaterial(
            "void material(inout MaterialInputs material) { prepareMaterial(material); material.roughness = float(materialParams.x); }",
            parameters = mapOf("x" to value)
        ).source()

        // when
        val first = compiler.of(shader(0.1))
        val otherValue = compiler.of(shader(0.2))
        val otherType = compiler.of(shader(1))

        // then
        assert(otherValue === first)
        assert(otherType !== first)
    }

    @Test
    fun `should tell what is wrong in which line of the fragment function`() {
        // when
        val message = failure(
            ShaderMaterial(
                "void material(inout MaterialInputs material) {\n" +
                    "    prepareMaterial(material);\n" +
                    "    material.roughness = materialParams.shine;\n" +
                    "}",
                parameters = mapOf("tint" to Color.WHITE)
            )
        )!!

        // then
        val lines = message.lines()
        assert(lines[0] == "The material of the part 'ball' does not compile:")
        assert(lines[1] == "fragment:3: 'shine' : no such field in structure 'materialParams'")
        assert(lines[2] == "  | material.roughness = materialParams.shine;")
        // the compiler tells the same once more for each variant of the shader
        val errors = lines.filter { it.startsWith("fragment:") }
        assert(errors.distinct() == errors)
        assert("compilation terminated" !in message)
    }

    @Test
    fun `should tell what is wrong in the vertex function`() {
        // when
        val message = failure(
            ShaderMaterial(
                "void material(inout MaterialInputs material) { prepareMaterial(material); }",
                vertex = "void materialVertex(inout MaterialVertexInputs material) {\n    material.wrldPosition.y += 1.0;\n}"
            )
        )!!

        // then
        assert("vertex:2: 'wrldPosition' : no such field in structure 'material'\n  | material.wrldPosition.y += 1.0;" in message)
    }

    @Test
    fun `should tell what is missing in no line at all`() {
        // when
        val message = failure(ShaderMaterial("void material(inout MaterialInputs material) { material.roughness = 1.0; }"))!!

        // then
        assert("fragment: prepareMaterial() is not called" in message)
    }

}
