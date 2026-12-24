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
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertFailsWith

class LetteringTest {

    @Test
    fun `should have all the letters lit from the outside`() {
        "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.,:;!?'-+/()&=*%#".forEach { letter ->
            // when
            val shape = text("$letter", height = 1.0)

            // then
            assert(shape.isLitFromOutside())
            assert(shape.positions.maxOf { it.z } == 0.05)
        }
    }

    @Test
    fun `should have its middle in the middle and lowercase letters smaller`() {
        // when
        val high = text("HaH", height = 2.0)
        val small = text("h", height = 2.0)

        // then
        assert(abs(high.positions.maxOf { it.x } + high.positions.minOf { it.x }) < 1e-9)
        assert(high.positions.maxOf { it.y } in 1.0..1.2)
        assert(small.positions.maxOf { it.y } < 0.8)
    }

    @Test
    fun `should go around a circle over the top or along the bottom`() {
        // when
        val over = text("I O I", height = 0.2, around = 2.0)
        val along = text("I O I", height = 0.2, around = -2.0)

        // then
        assert(over.positions.all { it.y > 1.5 && it.copy(z = 0.0).length in 1.85..2.15 })
        assert(along.positions.all { it.y < -1.5 && it.copy(z = 0.0).length in 1.85..2.15 })
    }

    @Test
    fun `should have the first letter on the left also around a circle`() {
        // given
        val dot = text(".", height = 0.2).positions.size

        listOf(null, 2.0, -2.0).forEach { around ->
            // when
            val shape = text(".HHHHH", height = 0.2, around = around)

            // then
            assert(shape.positions.take(dot).all { it.x < -0.2 })
        }
    }

    @Test
    fun `should tell what there is no letter for`() {
        // when
        val failure = assertFailsWith<IllegalArgumentException> { text("a\u20ACb\u03A9", height = 1.0) }

        // then
        assert("\u20AC \u03A9" in failure.message!!)
        assertFailsWith<IllegalArgumentException> { text(" ", height = 1.0) }
        assertFailsWith<IllegalArgumentException> { text("a", height = 1.0, weight = 0.5) }
        assertFailsWith<IllegalArgumentException> { text("a", height = 1.0, around = 0.5) }
    }

}
