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
import java.util.zip.GZIPInputStream
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertFailsWith

class WebExportTest {

    @Test
    fun `should make a page of a script`() {
        // when
        val page = exportToWeb(
            title = "Ball",
            script = "val size = 1.0\nscene { part(\"ball\", sphere(size)) }",
            shaders = "{}"
        )

        // then
        assert("<title>Ball</title>" in page)
        listOf("page.mjs", "page.wasm", "page.import-object.mjs", "page.js-builtins.mjs", "shaders.json", "filament-kmp.wasm").forEach {
            assert("data-file=\"$it\"" in page)
        }
        val wasm = Regex("data-file=\"page.wasm\">(.+?)<").find(page)!!.groupValues[1]
        val size = GZIPInputStream(Base64.decode(wasm).inputStream()).readBytes().size
        // 3 times more without the optimizer
        assert(size < 700_000)
    }

    @Test
    fun `should have the extensions of OPENRNDR on the web`() {
        // when
        val page = exportToWeb(
            title = "Ball",
            script = """
                import org.openrndr.extra.color.spaces.*
                import org.openrndr.extra.easing.*
                import org.openrndr.extra.noise.*
                import org.openrndr.extra.shaderphrases.noise.*
                scene {
                    part("ball", sphere(1.0 + 0.1 * simplex(7, Vector3(0.1, 0.2, 0.3)) * easeCubicInOut(0.5))) {
                        material = ShaderMaterial(simplex13, mapOf("tint" to ColorOKLCHa(0.7, 0.1, 150.0)))
                    }
                }
            """.trimIndent(),
            shaders = "{}"
        )

        // then
        assert("data-file=\"page.wasm\"" in page)
    }

    @Test
    fun `should tell where a script uses what is only on the JVM`() {
        // when
        val message = assertFailsWith<IllegalArgumentException> {
            exportToWeb("", "val now = System.currentTimeMillis()\nprintln(now + java.lang.Long.SIZE)\nscene {}", "{}")
        }.message!!

        // then
        assert(message == "The script cannot be compiled for the web, where nothing of the JVM is:\n" +
            "1: Unresolved reference 'System'.\n  | val now = System.currentTimeMillis()\n" +
            "2: Unresolved reference 'java'.\n  | println(now + java.lang.Long.SIZE)")
    }

}
