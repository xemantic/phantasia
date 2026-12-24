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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.openrndr.math.Vector3
import kotlin.math.abs
import kotlin.test.Test

class GltfTest {

    private fun ByteArray.int(at: Int): Int =
        (0..3).sumOf { (this[at + it].toInt() and 0xff) shl (8 * it) }

    private fun ByteArray.json(): JsonObject = Json.parseToJsonElement(decodeToString(20, 20 + int(12))).jsonObject

    private fun JsonObject.list(name: String) = getValue(name).jsonArray.map { it.jsonObject }

    @Test
    fun `should be a glTF binary of two chunks as long as they tell`() {
        // when
        val glb = scene { part("ball", sphere(radius = 1.0)) }.toGlb()

        // then
        val text = glb.int(12)
        val data = glb.int(20 + text)
        assert(glb.decodeToString(0, 4) == "glTF")
        assert(glb.int(4) == 2)
        assert(glb.int(8) == glb.size)
        assert(text % 4 == 0 && data % 4 == 0)
        assert(20 + text + 8 + data == glb.size)
        assert(glb.json().list("buffers").single().getValue("byteLength").jsonPrimitive.int == data)
    }

    @Test
    fun `should have a node for each part and what they share only once`() {
        // given
        val ball = sphere(radius = 1.0)
        val scene = scene {
            part("a \"quoted\" ball", ball)
            part("moved", ball) { position = Vector3(1.0, 2.0, 3.0) }
            part("red", ball) { material = Material(Color(0xFF0000)) }
        }

        // when
        val json = scene.toGlb().json()

        // then
        val nodes = json.list("nodes")
        assert(nodes.map { it.getValue("name").jsonPrimitive.content } == listOf("a \"quoted\" ball", "moved", "red"))
        assert(nodes.map { it.getValue("mesh").jsonPrimitive.int } == listOf(0, 0, 1))
        assert(json.list("materials").size == 2)
        // the positions, the normals, and the indices of the only shape
        assert(json.list("accessors").size == 3)
    }

    @Test
    fun `should have no empty list when there are no parts`() {
        // when
        val json = scene {}.toGlb().json()

        // then
        assert("nodes" !in json)
        assert("buffers" !in json)
    }

    @Test
    fun `should have a node turned and scaled like the part`() {
        // when
        val json = scene {
            part("box", box(1.0, 1.0, 1.0)) {
                rotation = around(Vector3.UNIT_Y, degrees = 180.0)
                scale = Vector3(1.0, 2.0, 3.0)
            }
        }.toGlb().json()

        // then
        val node = json.list("nodes").single()
        fun numbers(name: String) = node.getValue(name).jsonArray.map { it.jsonPrimitive.double }
        val rotation = numbers("rotation")
        // in the order of x, y, z, w
        assert(rotation.size == 4)
        assert(abs(rotation[1]) > 0.999 && abs(rotation[3]) < 1e-9)
        assert(numbers("scale") == listOf(1.0, 2.0, 3.0))
    }

    @Test
    fun `should tell what is of metal`() {
        // when
        val json = scene {
            part("ball", sphere(radius = 1.0)) { material = Material(Color.WHITE, roughness = 0.1, metallic = 1.0) }
        }.toGlb().json()

        // then
        val material = json.list("materials").single().getValue("pbrMetallicRoughness").jsonObject
        assert(material.getValue("metallicFactor").jsonPrimitive.double == 1.0)
    }

}
