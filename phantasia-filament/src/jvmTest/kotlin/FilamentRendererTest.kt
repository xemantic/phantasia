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

import com.xemantic.kotlin.test.assert
import com.xemantic.phantasia.Color
import com.xemantic.phantasia.scene
import io.github.erkko68.filament.Engine
import io.github.erkko68.filament.Texture
import kotlin.test.Test

class FilamentRendererTest {

    // an engine drawing nothing: the machines of the workflows have no graphics card.
    // A failure of Filament aborts the process, so what is left undestroyed ends the test run
    @Test
    fun `should render a frame and release all it made with the engine`() {
        // given
        val engine = Engine.create(Engine.Backend.NOOP)!!
        val swapChain = engine.createSwapChain(64, 64)
        val renderer = FilamentRenderer(engine, swapChain)

        // when
        val rendered = renderer.render(scene {}, width = 64, height = 64)
        renderer.close()

        // then
        assert(rendered)
        engine.destroy(swapChain)
        Engine.destroy(engine)
    }

    // on macOS only: without a graphics card the default backend aborts the process, and any Mac has one
    @Test
    fun `should draw the background in the color of the scene`() {
        if (!System.getProperty("os.name").startsWith("Mac")) return

        // given
        val size = 16
        val configReadable = 0x2L // SwapChain::CONFIG_READABLE, no constant of filament-kmp
        val engine = Engine.create()!!
        val swapChain = engine.createSwapChain(size, size, configReadable)
        val renderer = FilamentRenderer(engine, swapChain)
        val scene = scene {
            background = Color(0.2f, 0.4f, 0.8f)
        }
        val pixels = ByteArray(size * size * 4)
        var read = false

        // when
        val rendered = renderer.render(scene, size, size) {
            it.readPixels(
                0, 0, size, size,
                Texture.PixelBufferDescriptor(
                    pixels, pixels.size, Texture.Format.RGBA, Texture.Type.UBYTE
                ) { read = true }
            )
        }
        repeat(100) { if (!read) engine.flushAndWait() }
        renderer.close()
        engine.destroy(swapChain)
        Engine.destroy(engine)

        // then
        val (red, green, blue) = pixels.take(3).map { it.toUByte().toInt() }
        assert(rendered)
        assert(read)
        // Filament dithers each frame in another way
        assert(red in 49..53)
        assert(green in 100..104)
        assert(blue in 202..206)
    }

}
