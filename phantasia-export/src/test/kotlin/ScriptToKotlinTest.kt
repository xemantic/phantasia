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

package com.xemantic.phantasia.export

import com.xemantic.kotlin.test.assert
import kotlin.test.Test
import kotlin.test.assertFailsWith

class ScriptToKotlinTest {

    private fun converted(script: String) = scriptToKotlin(script).lines()

    private fun failure(script: String) = assertFailsWith<IllegalArgumentException> { scriptToKotlin(script) }.message!!

    @Test
    fun `should keep declarations and the order of what is executed between them`() {
        // when
        val lines = converted(
            """
            val shapes = mutableListOf<Mesh>()
            shapes.add(sphere(1.0)); shapes.add(box(1.0, 1.0, 1.0)) // both
            for (i in 1..3) {
                shapes += sphere(i * 1.0)
            }
            class Tree(val height: Double)
            scene { part("all", shapes.joined()) }
            """.trimIndent()
        )

        // then
        assert(lines[0].endsWith("; val shapes = mutableListOf<Mesh>()"))
        assert(
            lines.drop(1) == listOf(
                "private val statement1 = kotlin.run<Unit> { shapes.add(sphere(1.0)) }; " +
                    "private val statement2 = kotlin.run<Unit> { shapes.add(box(1.0, 1.0, 1.0)) } // both",
                "private val statement3 = kotlin.run<Unit> { for (i in 1..3) {",
                "    shapes += sphere(i * 1.0)",
                "} }",
                "class Tree(val height: Double)",
                "internal fun exportedScene(): com.xemantic.phantasia.Scene = scene { part(\"all\", shapes.joined()) }"
            )
        )
    }

    @Test
    fun `should not touch what only looks like a statement within a string`() {
        // given
        val shader = "val glsl = \"\"\"\nscene {\nnoise(p)\n\"\"\""

        // when
        val lines = converted("$shader\nscene {}")

        // then
        assert(lines.subList(1, 4) == listOf("scene {", "noise(p)", "\"\"\""))
    }

    @Test
    fun `should have a property for each name of a destructuring declaration`() {
        // when
        val lines = converted("\nval [a, _, b: Int] = listOf(1, 2, 3)\nvar (c, d) = 1 to\n    2\nscene {}")

        // then
        assert(
            lines.drop(1) == listOf(
                "private val destructured1 = listOf(1, 2, 3); " +
                    "val a = kotlin.run { val [a, _, b: Int] = destructured1; a }; " +
                    "val b = kotlin.run { val [a, _, b: Int] = destructured1; b }",
                "private val destructured2 = 1 to",
                "    2; var c = kotlin.run { var (c, d) = destructured2; c }; var d = kotlin.run { var (c, d) = destructured2; d }",
                "internal fun exportedScene(): com.xemantic.phantasia.Scene = scene {}"
            )
        )
    }

    @Test
    fun `should have file annotations first and imports after the ones every script has`() {
        // when
        val lines = converted("// mine\n@file:OptIn(ExperimentalStdlibApi::class)\nimport kotlin.math.*\n\nscene {}")

        // then
        assert(
            lines == listOf(
                "@file:OptIn(ExperimentalStdlibApi::class) package exported; import com.xemantic.phantasia.*; import org.openrndr.math.*; // mine",
                "",
                "import kotlin.math.*",
                "",
                "internal fun exportedScene(): com.xemantic.phantasia.Scene = scene {}"
            )
        )
    }

    @Test
    fun `should tell in which line the syntax is wrong`() {
        // when
        val message = failure("val a = 1\nval b = (2\nscene {}")

        // then
        assert(message.startsWith("The script is not valid Kotlin:\n"))
        assert(Regex("\n[23]:\\d+: .+\n  \\| ").containsMatchIn(message))
    }

    @Test
    fun `should refuse a script not ending with a scene`() {
        assert("does not end with a scene" in failure("scene {}\nval a = 1"))
        assert("does not end with a scene" in failure("// nothing"))
    }

    @Test
    fun `should refuse a script with dependencies as they might be only for the JVM`() {
        assert("1: @file:DependsOn" in failure("@file:DependsOn(\"a:b:1\")\nscene {}"))
    }

}
