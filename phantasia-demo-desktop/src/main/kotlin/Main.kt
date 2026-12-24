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

package com.xemantic.phantasia.demo

import com.xemantic.phantasia.Color
import com.xemantic.phantasia.Material
import com.xemantic.phantasia.Scene
import com.xemantic.phantasia.filament.FilamentRenderer
import com.xemantic.phantasia.scene
import com.xemantic.phantasia.sphere
import io.github.erkko68.filament.Engine
import io.github.erkko68.filament.NativeSurface
import java.awt.Canvas
import java.awt.Dimension
import java.awt.EventQueue
import java.awt.Frame
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.swing.Timer
import kotlin.math.roundToInt

fun main() {
    val scene = scene {
        background = Color(0x1E2430)
        part("ball", sphere(radius = 1.0)) {
            material = Material(Color(0xE0263C), roughness = 0.2)
        }
    }
    // the thread the engine is created on is the one it is to be used from
    EventQueue.invokeLater { openWindow(scene) }
}

private fun openWindow(scene: Scene) {

    val canvas = Canvas().apply {
        preferredSize = Dimension(800, 600)
    }
    val frame = Frame("Phantasia").apply {
        add(canvas)
        pack()
        setLocationRelativeTo(null)
        // only the canvas of a visible frame is a surface to render on
        isVisible = true
    }

    val engine = checkNotNull(Engine.create()) { "No graphics API available for Filament" }
    val swapChain = engine.createSwapChain(NativeSurface(canvas))
    val renderer = FilamentRenderer(engine, swapChain)

    val timer = Timer(16) {
        // the canvas tells its size in points, two pixels each on a Retina display
        val scale = canvas.graphicsConfiguration.defaultTransform
        val width = (canvas.width * scale.scaleX).roundToInt()
        val height = (canvas.height * scale.scaleY).roundToInt()
        if (width > 0 && height > 0) renderer.render(scene, width, height)
    }

    frame.addWindowListener(object : WindowAdapter() {
        override fun windowClosing(e: WindowEvent) {
            timer.stop()
            renderer.close()
            // before the canvas loses its native window
            engine.destroy(swapChain)
            engine.flushAndWait()
            Engine.destroy(engine)
            frame.dispose()
        }
    })

    timer.start()

}
