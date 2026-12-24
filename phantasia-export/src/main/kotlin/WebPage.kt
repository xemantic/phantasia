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

import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import kotlin.io.encoding.Base64

/**
 * A page of a single file, needing nothing else, not even a web server.
 *
 * @param main the module to start, one of the files.
 * @param files by the names they refer to each other by: the runtime of Filament, `shaders.json`, and what Kotlin was compiled to.
 */
fun webPage(title: String, main: String, files: Map<String, ByteArray>): String {
    val missing = (REQUIRED + main) - files.keys
    require(missing.isEmpty()) { "The page cannot be without: ${missing.joinToString()}" }
    val content = files.entries.joinToString("\n") { [name, bytes] ->
        "<script type=\"application/gzip\" data-file=\"${name.escaped}\">${Base64.encode(bytes.gzipped)}</script>"
    }
    val template = checkNotNull(object {}.javaClass.getResource("/com/xemantic/phantasia/export/page.html")).readText()
    // each once and at once, as what is put there could have a placeholder in itself
    return Regex("\\{\\{(\\w+)}}").replace(template) {
        when (val name = it.groupValues[1]) {
            "title" -> title.escaped
            "main" -> main
            "files" -> content
            else -> error("Nothing for {{$name}}")
        }
    }
}

private val REQUIRED = setOf("filament-kmp.js", "filament-kmp.wasm", "shaders.json")

private val String.escaped get() = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

private val ByteArray.gzipped: ByteArray
    get() = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(this) } }.toByteArray()
