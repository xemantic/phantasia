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

import com.xemantic.phantasia.api.Image
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.math.ceil
import kotlin.math.sqrt

/** The images, all of the same size, as a single one, about as many of them beside each other as below. */
internal fun List<Image>.inRows(): Image {
    val [width, height] = first().let { it.width to it.height }
    val columns = ceil(sqrt(size.toDouble())).toInt()
    val rows = (size + columns - 1) / columns
    val whole = BufferedImage(
        columns * (width + GAP) - GAP, rows * (height + GAP) - GAP, BufferedImage.TYPE_INT_RGB
    )
    val graphics = whole.createGraphics()
    graphics.color = Color.GRAY
    graphics.fillRect(0, 0, whole.width, whole.height)
    forEachIndexed { index, image ->
        val picture = ImageIO.read(image.bytes.inputStream())
        graphics.drawImage(picture, index % columns * (width + GAP), index / columns * (height + GAP), null)
    }
    graphics.dispose()
    return Image(whole.toPng(), whole.width, whole.height)
}

internal fun BufferedImage.toPng(): ByteArray = ByteArrayOutputStream().also { ImageIO.write(this, "png", it) }.toByteArray()

/** Pixels between two views. */
private const val GAP = 4
