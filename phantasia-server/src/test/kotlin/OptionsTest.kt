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

package com.xemantic.phantasia.server

import com.xemantic.kotlin.test.assert
import io.github.erkko68.filament.Engine
import kotlin.test.Test
import kotlin.test.assertFailsWith

class OptionsTest {

    @Test
    fun `should choose the backend and the socket`() {
        // when
        val options = options(arrayOf("--backend", "metal", "--socket", "/tmp/p.sock"))

        // then
        assert(options.backend == Engine.Backend.METAL)
        assert(options.socket.endsWith("p.sock"))
    }

    @Test
    fun `should refuse what it does not know`() {
        // when
        val failures = listOf(arrayOf("--backend", "metall"), arrayOf("--backend"), arrayOf("--port", "80"))
            .map { assertFailsWith<IllegalArgumentException> { options(it) } }

        // then
        assert(failures.map { it.message } == listOf("Unknown backend: metall", "A value is missing", "Unknown option: --port"))
    }

}
