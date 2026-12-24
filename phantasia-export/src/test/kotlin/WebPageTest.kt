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

class WebPageTest {

    private val module = mapOf(
        "filament-kmp.js" to byteArrayOf(1),
        "filament-kmp.wasm" to ByteArray(1000) { it.toByte() },
        "shaders.json" to "{}".encodeToByteArray(),
        "scene.mjs" to "'</script>'".encodeToByteArray()
    )

    @Test
    fun `should have all the files within the page`() {
        // when
        val page = webPage(title = "a <b> & c", main = "scene.mjs", files = module)

        // then
        assert("<title>a &lt;b&gt; &amp; c</title>" in page)
        assert("load('scene.mjs')" in page)
        val files = Regex("<script type=\"application/gzip\" data-file=\"(.+?)\">(.+?)</script>").findAll(page).associate {
            val [_, name, content] = it.groupValues
            name to GZIPInputStream(Base64.decode(content).inputStream()).readBytes().toList()
        }
        assert(files == module.mapValues { it.value.toList() })
        // nothing is left of the template
        assert("{{" !in page)
    }

    @Test
    fun `should tell which file is missing`() {
        // when
        val message = assertFailsWith<IllegalArgumentException> {
            webPage(title = "", main = "scene.mjs", files = module - "shaders.json")
        }.message!!

        // then
        assert("shaders.json" in message)
    }

}
