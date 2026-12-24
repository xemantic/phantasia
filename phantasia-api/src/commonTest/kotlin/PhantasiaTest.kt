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

import com.xemantic.kotlin.test.assert
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.seconds

class PhantasiaTest {

    @Test
    fun `should tell a success from a failure after serialization`() {
        // given
        val executions = listOf(
            Execution.Success(value = "Scene", scene = "draft", warnings = "unused variable"),
            Execution.Success(value = "42"),
            Execution.Failure("unresolved reference: spher")
        )

        // when
        val json = Json.encodeToString(executions)
        val decoded = Json.decodeFromString<List<Execution>>(json)

        // then
        assert(decoded == executions)
        assert("""{"type":"success","value":"42"}""" in json)
    }

    @Test
    fun `should keep what the user sees after serialization`() {
        // given
        val look = Look(
            scene = "thin-needle",
            viewpoint = Viewpoint(eye = Point(3.0, 2.0, 5.0), target = Point(0.0, 1.0, 0.0)),
            time = 1.5.seconds,
            image = Image(byteArrayOf(1, 2, 3), width = 800, height = 600),
            annotations = listOf(
                Annotation(
                    area = Area(left = 10, top = 20, width = 30, height = 40),
                    parts = listOf("needle"),
                    comment = "too thick"
                )
            )
        )

        // when
        val decoded = Json.decodeFromString<Look>(Json.encodeToString(look))

        // then
        assert(decoded.scene == look.scene)
        assert(decoded.viewpoint == look.viewpoint)
        assert(decoded.time == look.time)
        assert(decoded.annotations == look.annotations)
        assert(decoded.image.bytes.contentEquals(look.image.bytes))
        assert(decoded.image.width == 800)
        assert(decoded.image.height == 600)
    }

    @Test
    fun `should refuse a viewpoint nothing can be seen from`() {
        // given
        val eye = Point(1.0, 1.0, 1.0)

        // when
        val failures = listOf(
            assertFailsWith<IllegalArgumentException> { Viewpoint(eye, target = eye) },
            assertFailsWith<IllegalArgumentException> { Viewpoint(eye, fieldOfView = 0.0) },
            assertFailsWith<IllegalArgumentException> { Viewpoint(eye, fieldOfView = 180.0) },
            assertFailsWith<IllegalArgumentException> { Viewpoint(eye, fieldOfView = Double.NaN) },
            assertFailsWith<IllegalArgumentException> { Point(Double.NaN, 0.0, 0.0) },
            assertFailsWith<IllegalArgumentException> { Point(0.0, Double.POSITIVE_INFINITY, 0.0) }
        )

        // then
        assert(failures.all { it.message != null })
    }

    @Test
    fun `should refuse a serialized viewpoint nothing can be seen from`() {
        // given
        val json = """{"eye":{"x":1,"y":1,"z":1},"target":{"x":1,"y":1,"z":1}}"""

        // when
        val failure = assertFailsWith<IllegalArgumentException> { Json.decodeFromString<Viewpoint>(json) }

        // then
        assert("target" in failure.message!!)
    }

}
