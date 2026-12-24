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

import com.xemantic.phantasia.Camera
import com.xemantic.phantasia.Scene
import io.github.erkko68.filament.Engine
import io.github.erkko68.filament.Texture
import kotlin.time.Duration

/**
 * Renders the scene without a window, waiting until it is done.
 *
 * @param time since the scene started, moving what moves
 * @return the pixels, 4 bytes each: red, green, blue, and alpha, row by row from the top.
 * @throws IllegalArgumentException if the size is not one a graphics card can render, on which Filament would abort the process.
 */
public fun Engine.renderOffscreen(
    scene: Scene,
    width: Int,
    height: Int,
    camera: Camera = scene.camera,
    materials: Shaders = MaterialCompiler(backend),
    time: Duration = Duration.ZERO
): ByteArray {
    require(width in 1..MAX_SIZE && height in 1..MAX_SIZE) {
        "The size ${width}x$height is not between 1x1 and ${MAX_SIZE}x$MAX_SIZE"
    }
    val pixels = ByteArray(width * height * 4)
    var read = false
    val swapChain = createSwapChain(width, height, CONFIG_READABLE)
    val renderer = FilamentRenderer(this, swapChain, materials)
    try {
        var rendered = false
        repeat(ATTEMPTS) {
            if (rendered) return@repeat
            rendered = renderer.render(scene, width, height, camera, time) {
                it.readPixels(
                    0, 0, width, height,
                    Texture.PixelBufferDescriptor(
                        pixels, pixels.size, Texture.Format.RGBA, Texture.Type.UBYTE
                    ) { read = true }
                )
            }
            if (!rendered) flushAndWait()
        }
        check(rendered) { "Filament skipped every frame" }
        repeat(ATTEMPTS) { if (!read) flushAndWait() }
        check(read) { "Filament did not deliver the pixels" }
    } finally {
        renderer.close()
        destroy(swapChain)
        flushAndWait()
    }
    // OpenGL alone has the rows from the bottom
    return if (backend == Engine.Backend.OPENGL) pixels.flipped(rowSize = width * 4) else pixels
}

internal fun ByteArray.flipped(rowSize: Int): ByteArray = ByteArray(size) {
    this[size - rowSize - it / rowSize * rowSize + it % rowSize]
}

// SwapChain::CONFIG_READABLE, no constant of filament-kmp
private const val CONFIG_READABLE = 0x2L

private const val MAX_SIZE = 8192

private const val ATTEMPTS = 100
