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
import org.openrndr.math.Vector3
import kotlin.test.Test
import kotlin.test.assertFailsWith

class SurroundingsTest {

    @Test
    fun `should see a panel only in its direction and of its size`() {
        // given
        val from = Vector3(0.0, 0.0, 2.0)
        fun seen(x: Double, y: Double, z: Double) = panel(Vector3(x, y, z).normalized, from, width = 1.0, height = 0.2)

        // then
        assert(seen(0.0, 0.0, 1.0) == 1.0)
        assert(seen(0.4, 0.0, 1.0) == 1.0)
        assert(seen(0.6, 0.0, 1.0) == 0.0)
        assert(seen(0.0, 0.2, 1.0) == 0.0)
        assert(seen(0.0, 0.0, -1.0) == 0.0)
    }

    @Test
    fun `should have a panel right above and one of sharp edges`() {
        // when
        val above = panel(Vector3.UNIT_Y, from = Vector3.UNIT_Y, width = 1.0, height = 1.0, softness = 0.0)
        val beside = panel(Vector3(1.0, 1.0, 0.0).normalized, from = Vector3.UNIT_Y, width = 1.0, height = 1.0, softness = 0.0)

        // then
        assert(above == 1.0)
        assert(beside == 0.0)
    }

    @Test
    fun `should refuse light which is none`() {
        // when
        val failures = listOf(
            assertFailsWith<IllegalArgumentException> { Surroundings { Vector3(0.0, it.y, 0.0) } },
            assertFailsWith<IllegalArgumentException> { Surroundings { Vector3.ONE / 0.0 } },
            assertFailsWith<IllegalArgumentException> { Surroundings.SOFT.copy(strength = -1.0) }
        )

        // then
        assert(failures.all { "surroundings" in it.message!! })
    }

    @Test
    fun `should have the soft ones unless told otherwise`() {
        assert(scene {}.surroundings == Surroundings.SOFT)
        assert(scene { surroundings = Surroundings.STUDIO }.surroundings == Surroundings.STUDIO)
    }

}
