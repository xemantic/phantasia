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
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64

/** Where a renderer has the compiled shaders of a scene from: a [MaterialCompiler], or [CompiledShaders] where there is none. */
public sealed class Shaders {

    /** @throws IllegalArgumentException telling why there is no such shader. */
    internal abstract fun of(source: ShaderSource): ByteArray

}

/**
 * The shaders of a scene [compiled][MaterialCompiler.compiled] ahead, e.g. for a web page, which can then do without the compiler.
 * The values of their parameters are free to change.
 */
public class CompiledShaders internal constructor(
    private val shaders: Map<String, ByteArray>
) : Shaders() {

    override fun of(source: ShaderSource): ByteArray =
        requireNotNull(shaders[source.key]) { "the shader is not among the ones compiled ahead" }

    public fun toJson(): String = Json.encodeToString(format, shaders.mapValues { Base64.encode(it.value) })

    public companion object {

        private val format = MapSerializer(String.serializer(), String.serializer())

        public fun fromJson(json: String): CompiledShaders =
            CompiledShaders(Json.decodeFromString(format, json).mapValues { Base64.decode(it.value) })

    }

}

/** The same on every platform, as the shaders are compiled on another one than they are used on. */
internal val ShaderSource.key: String get() = toString()

/** The compiled shaders of all the parts which have one. */
internal fun Shaders.of(scene: Scene): Map<ShaderSource, ByteArray> = buildMap {
    scene.parts.forEach { part ->
        val source = (part.material as? ShaderMaterial)?.source() ?: return@forEach
        try {
            put(source, of(source))
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("The material of the part '${part.name}' does not compile:\n${e.message}", e)
        }
    }
}
