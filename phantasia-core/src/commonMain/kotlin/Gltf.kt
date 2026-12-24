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

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.openrndr.math.Vector3

/**
 * The parts of this scene as a [glTF](https://www.khronos.org/gltf/) binary, the content of a `.glb` file,
 * each part being a node of its name, a [ShaderMaterial] being plain grey, as there is no shader in glTF. What moves is where nothing moves it. The background, the camera, the sun and the surroundings are not in there.
 */
public fun Scene.toGlb(): ByteArray {
    val data = Bytes()
    val views = mutableListOf<JsonObject>()
    val accessors = mutableListOf<JsonObject>()
    val shapes = mutableListOf<Mesh>()
    val materials = parts.map { it.material.inGltf }.distinct()
    val meshes = parts.map { it.shape to it.material.inGltf }.distinct()

    fun accessor(target: Int, componentType: Int, count: Int, type: String, more: JsonObjectBuilder.() -> Unit = {}, write: () -> Unit) {
        val start = data.size
        write()
        views += buildJsonObject {
            put("buffer", 0)
            put("byteOffset", start)
            put("byteLength", data.size - start)
            put("target", target)
        }
        accessors += buildJsonObject {
            put("bufferView", views.lastIndex)
            put("componentType", componentType)
            put("count", count)
            put("type", type)
            more()
        }
    }

    fun add(shape: Mesh) {
        shapes += shape
        val count = shape.positions.size
        accessor(ARRAY_BUFFER, FLOAT, count, "VEC3", more = {
            fun corner(pick: (List<Double>) -> Double) = numbers(
                listOf(Vector3::x, Vector3::y, Vector3::z).map { axis -> pick(shape.positions.map(axis)).toFloat().toDouble() }
            )
            put("min", corner { it.min() })
            put("max", corner { it.max() })
        }) { shape.positions.forEach(data::vector) }
        accessor(ARRAY_BUFFER, FLOAT, count, "VEC3") { shape.normals.forEach(data::vector) }
        accessor(ELEMENT_ARRAY_BUFFER, UNSIGNED_INT, shape.indices.size, "SCALAR") { shape.indices.forEach(data::int) }
    }

    // a shape used by many parts is there once: a Mesh is equal only to itself
    parts.map { it.shape }.distinct().forEach(::add)

    val json = buildJsonObject {
        putJsonObject("asset") { put("version", "2.0") }
        if (materials.any { it.emissive > 0 }) putJsonArray("extensionsUsed") { add(JsonPrimitive(EMISSIVE_STRENGTH)) }
        put("scene", 0)
        // glTF knows no empty list
        if (parts.isEmpty()) {
            putJsonArray("scenes") { addJsonObject { } }
            return@buildJsonObject
        }
        putJsonArray("scenes") { addJsonObject { put("nodes", JsonArray(parts.indices.map { JsonPrimitive(it) })) } }
        putJsonArray("nodes") {
            parts.forEach {
                addJsonObject {
                    put("name", it.name)
                    put("mesh", meshes.indexOf(it.shape to it.material.inGltf))
                    put("translation", numbers(it.position))
                    put("rotation", with(it.rotation) { numbers(listOf(x, y, z, w)) })
                    put("scale", numbers(it.scale))
                }
            }
        }
        putJsonArray("meshes") {
            meshes.forEach { (shape, material) ->
                val first = shapes.indexOf(shape) * 3
                addJsonObject {
                    putJsonArray("primitives") {
                        addJsonObject {
                            putJsonObject("attributes") {
                                put("POSITION", first)
                                put("NORMAL", first + 1)
                            }
                            put("indices", first + 2)
                            put("material", materials.indexOf(material))
                        }
                    }
                }
            }
        }
        putJsonArray("materials") {
            materials.forEach {
                addJsonObject {
                    putJsonObject("pbrMetallicRoughness") {
                        put("baseColorFactor", numbers(it.color.linear + 1.0))
                        put("metallicFactor", it.metallic)
                        put("roughnessFactor", it.roughness)
                    }
                    if (it.emissive > 0) {
                        put("emissiveFactor", numbers(it.color.linear))
                        putJsonObject("extensions") {
                            putJsonObject(EMISSIVE_STRENGTH) { put("emissiveStrength", it.emissive) }
                        }
                    }
                }
            }
        }
        put("accessors", JsonArray(accessors))
        put("bufferViews", JsonArray(views))
        putJsonArray("buffers") { addJsonObject { put("byteLength", data.size) } }
    }

    val encoded = json.toString().encodeToByteArray()
    val text = encoded + ByteArray((4 - encoded.size % 4) % 4) { ' '.code.toByte() }
    val chunks = Bytes()
    chunks.int(text.size)
    chunks.int(0x4E4F534A) // JSON
    chunks.bytes(text)
    if (data.size > 0) {
        chunks.int(data.size)
        chunks.int(0x004E4942) // BIN
        chunks.bytes(data.toByteArray())
    }
    return Bytes().apply {
        int(0x46546C67) // glTF
        int(2) // the version
        int(12 + chunks.size)
        bytes(chunks.toByteArray())
    }.toByteArray()
}

private val Material.inGltf: PlainMaterial
    get() = when (this) {
        is PlainMaterial -> this
        is ShaderMaterial -> PlainMaterial(Color(0x808080), roughness = 0.5)
    }

// constants of glTF
private const val ARRAY_BUFFER = 34962
private const val ELEMENT_ARRAY_BUFFER = 34963
private const val FLOAT = 5126
private const val UNSIGNED_INT = 5125

// the factor alone is only from 0 to 1
private const val EMISSIVE_STRENGTH = "KHR_materials_emissive_strength"

private fun numbers(vector: Vector3) = numbers(listOf(vector.x, vector.y, vector.z))

private fun numbers(values: List<Double>) = buildJsonArray { values.forEach { add(JsonPrimitive(it)) } }

/** Numbers written one after another, the least significant byte first. */
private class Bytes {

    private var bytes = ByteArray(1024)

    var size = 0
        private set

    fun byte(value: Int) {
        if (size == bytes.size) bytes = bytes.copyOf(size * 2)
        bytes[size++] = value.toByte()
    }

    fun int(value: Int) = repeat(4) { byte(value shr (8 * it)) }

    fun vector(vector: Vector3) = listOf(vector.x, vector.y, vector.z).forEach { int(it.toFloat().toRawBits()) }

    fun bytes(values: ByteArray) = values.forEach { byte(it.toInt()) }

    fun toByteArray() = bytes.copyOf(size)

}
