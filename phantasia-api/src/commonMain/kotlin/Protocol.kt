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

package com.xemantic.phantasia.api

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlin.io.encoding.Base64
import kotlin.time.Duration

// What a client posts to the server, as JSON, to the path of the name of the operation of Phantasia

@Serializable
public data class ExecuteRequest(
    val script: String,
    val scene: String = "draft",
    val session: String? = "default"
)

@Serializable
public data class KeepRequest(
    val name: String,
    val from: String = "draft"
)

/** Of [Phantasia.scripts]. */
@Serializable
public data class SceneRequest(
    val scene: String = "draft"
)

@Serializable
public data class ShowRequest(
    val scene: String = "draft",
    val viewpoint: Viewpoint? = null
)

@Serializable
public data class RenderRequest(
    val scene: String = "draft",
    val viewpoint: Viewpoint? = null,
    val time: Duration = Duration.ZERO,
    val width: Int = 1024,
    val height: Int = 768
)

@Serializable
public data class RenderViewsRequest(
    val viewpoints: List<Viewpoint>,
    val scene: String = "draft",
    val time: Duration = Duration.ZERO,
    val width: Int = 768,
    val height: Int = 576
)

@Serializable
public data class LookUpRequest(
    val query: String,
    val page: Int = 1
)

@Serializable
public data class ExportRequest(
    val scene: String = "draft",
    val title: String = scene
)

// JSON would have an array of numbers otherwise, several times longer
internal object Base64Serializer : KSerializer<ByteArray> {

    override val descriptor = PrimitiveSerialDescriptor("com.xemantic.phantasia.api.Base64", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: ByteArray) = encoder.encodeString(Base64.encode(value))

    override fun deserialize(decoder: Decoder): ByteArray = Base64.decode(decoder.decodeString())

}
