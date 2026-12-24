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

import com.xemantic.phantasia.Surroundings
import io.github.erkko68.filament.Engine
import io.github.erkko68.filament.IndirectLight
import io.github.erkko68.filament.Texture
import io.github.erkko68.filament.utils.IBLPrefilterContext
import org.openrndr.math.Vector3
import kotlin.math.PI
import kotlin.math.sqrt
import io.github.erkko68.filament.Scene as FilamentScene

/** Has the [Surroundings] of a scene shining, and reflected, in a scene of Filament. */
internal class Reflections(
    private val engine: Engine,
    private val filamentScene: FilamentScene
) : AutoCloseable {

    private val context = IBLPrefilterContext(engine)

    private val blur = IBLPrefilterContext.SpecularFilter(context, IBLPrefilterContext.SpecularFilter.Config(sampleCount = 256))

    private var shown: Surroundings? = null

    private var light: IndirectLight? = null

    private var texture: Texture? = null

    fun show(surroundings: Surroundings) {
        // another strength needs nothing to be worked out again
        if (shown?.light !== surroundings.light) {
            val painted = paint(surroundings.light)
            clear()
            val reflected = blurred(painted)
            texture = reflected
            light = IndirectLight.Builder()
                .reflections(reflected)
                .irradiance(3, painted.irradiance)
                .build(engine)
                .also { filamentScene.indirectLight = it }
        }
        light!!.intensity = (INTENSITY * surroundings.strength).toFloat()
        shown = surroundings
    }

    private fun blurred(painted: Painted): Texture {
        val sharp = Texture.Builder()
            .width(SIDE)
            .height(SIDE)
            .levels(SIDE.countTrailingZeroBits() + 1)
            .sampler(Texture.Sampler.SAMPLER_CUBEMAP)
            // each browser with WebGL 2 Filament runs in renders to it, as making the smaller levels needs
            .format(Texture.InternalFormat.R11F_G11F_B10F)
            .usage(
                Texture.Usage.DEFAULT or Texture.Usage.COLOR_ATTACHMENT or
                        Texture.Usage.BLIT_SRC or Texture.Usage.BLIT_DST or Texture.Usage.GEN_MIPMAPPABLE
            )
            .build(engine)
        sharp.setImage(
            engine, 0, 0, 0, 0, SIDE, SIDE, 6,
            Texture.PixelBufferDescriptor(painted.pixels, painted.pixels.size, Texture.Format.RGB, Texture.Type.FLOAT)
        )
        return blur(sharp).also { engine.destroy(sharp) }
    }

    private fun clear() {
        filamentScene.indirectLight = null
        light?.let(engine::destroy)
        light = null
        texture?.let(engine::destroy)
        texture = null
        shown = null
    }

    override fun close() {
        clear()
        blur.destroy()
        context.destroy()
    }

}

/** The faces of a cube one after another, of 3 floats for a pixel, and the light coming to a surface, as Filament takes it. */
internal class Painted(val pixels: ByteArray, val irradiance: FloatArray)

internal fun paint(light: (Vector3) -> Vector3): Painted {
    val pixels = ByteArray(6 * SIDE * SIDE * 3 * 4)
    var at = 0
    fun write(value: Double) {
        val bits = value.toFloat().toRawBits()
        repeat(4) { pixels[at++] = (bits shr (8 * it)).toByte() }
    }
    val sums = Array(9) { DoubleArray(3) }
    for (face in 0..<6) for (row in 0..<SIDE) for (column in 0..<SIDE) {
        val right = (column + 0.5) / SIDE * 2 - 1
        val down = (row + 0.5) / SIDE * 2 - 1
        val length = sqrt(1 + right * right + down * down)
        // as OpenGL has the faces of a cube
        val direction = when (face) {
            0 -> Vector3(1.0, -down, -right)
            1 -> Vector3(-1.0, -down, right)
            2 -> Vector3(right, 1.0, down)
            3 -> Vector3(right, -1.0, -down)
            4 -> Vector3(right, -down, 1.0)
            else -> Vector3(-right, -down, -1.0)
        } / length
        val [red, green, blue] = light(direction)
        // brighter than the format of the texture takes, or not a number
        fun Double.checked() = if (this > 0) coerceAtMost(BRIGHTEST) else 0.0
        val amounts = doubleArrayOf(red.checked(), green.checked(), blue.checked())
        amounts.forEach(::write)
        // the closer to a corner of the cube, the less of the ball around a pixel covers
        val solid = 4.0 / (SIDE * SIDE) / (length * length * length)
        val [x, y, z] = direction
        for (channel in 0..<3) {
            val amount = amounts[channel] * solid
            sums[0][channel] += amount
            sums[1][channel] += amount * y
            sums[2][channel] += amount * z
            sums[3][channel] += amount * x
            sums[4][channel] += amount * x * y
            sums[5][channel] += amount * y * z
            sums[6][channel] += amount * (3 * z * z - 1)
            sums[7][channel] += amount * z * x
            sums[8][channel] += amount * (x * x - y * y)
        }
    }
    return Painted(pixels, FloatArray(27) { (sums[it / 3][it % 3] * FACTORS[it / 3]).toFloat() })
}

// spherical harmonics, the ones of the light turned into the ones of what a surface gets of it, divided by PI
private val FACTORS = doubleArrayOf(
    1 / (4 * PI), 1 / (2 * PI), 1 / (2 * PI), 1 / (2 * PI),
    15 / (16 * PI), 15 / (16 * PI), 5 / (64 * PI), 15 / (16 * PI), 15 / (64 * PI)
)

/** How many pixels each side of the cube has, a power of two. */
private const val SIDE = 256

/** What a light of 1 is in lux, the sun being 100 000. */
private const val INTENSITY = 12_000

private const val BRIGHTEST = 60_000.0
