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

import org.openrndr.color.ColorRGBa
import org.openrndr.color.ConvertibleToColorRGBa

/**
 * The color of OPENRNDR, so all which is there for colors can be used, e.g. the perceptual `ColorOKLCHa`, or the palettes, of `orx-color`.
 *
 * `Color(0x3366CC)`, `rgb(51, 102, 204)` and `rgb("3366CC")` of `org.openrndr.color` are the same one, as in a style sheet.
 * Mind that fractions, as in `rgb(0.2, 0.4, 0.8)`, or `Color(0.2, 0.4, 0.8)`, are of linear light, which is another, brighter color.
 * The alpha means nothing for a scene, and what a screen cannot show is replaced by the closest it can, component by component.
 */
public typealias Color = ColorRGBa

/** The color as in a style sheet: `0xRRGGBB`. */
public fun Color(rgb: Int): Color {
    require(rgb in 0..0xFFFFFF) { "Not a color of the form 0xRRGGBB: 0x${rgb.toString(16)}" }
    return ColorRGBa.fromHex(rgb)
}

/** The amounts of red, green and blue light, from 0 to 1, which is not what the components of sRGB are. */
public val ConvertibleToColorRGBa.linear: List<Double>
    get() = toRGBa().toLinear().clip().let { listOf(it.r, it.g, it.b) }

/** The components of sRGB, from 0 to 1. */
public val ConvertibleToColorRGBa.srgb: List<Double>
    get() = toRGBa().toSRGB().clip().let { listOf(it.r, it.g, it.b) }

internal fun requireFinite(name: String, color: Color) =
    require(color.r.isFinite() && color.g.isFinite() && color.b.isFinite()) { "The $name is not finite: $color" }
