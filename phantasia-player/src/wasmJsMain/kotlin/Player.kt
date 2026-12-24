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

@file:OptIn(ExperimentalWasmJsInterop::class)

package com.xemantic.phantasia.player

import com.xemantic.phantasia.Motion
import com.xemantic.phantasia.Navigation
import com.xemantic.phantasia.Scene
import com.xemantic.phantasia.filament.CompiledShaders
import com.xemantic.phantasia.filament.FilamentRenderer
import io.github.erkko68.filament.Engine
import io.github.erkko68.filament.Filament
import io.github.erkko68.filament.NativeSurface
import kotlinx.browser.document
import kotlinx.browser.window
import org.openrndr.math.Vector2
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.KeyboardEvent
import org.w3c.dom.events.WheelEvent
import org.w3c.dom.pointerevents.PointerEvent
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.time.DurationUnit
import kotlin.time.TimeSource
import kotlin.time.measureTimedValue

/** The JSON of [CompiledShaders], put there by the page. */
private external val phantasiaShaders: String

/** Displays what the [scene] gives in the page, once Filament is loaded. */
fun play(scene: () -> Scene) {
    Filament.initJs {
        try {
            val [built, time] = measureTimedValue(scene)
            println("The scene took $time")
            show(built, CompiledShaders.fromJson(phantasiaShaders))
        } catch (e: Throwable) {
            tell("The scene cannot be shown: $e")
            throw e
        }
    }
}

private fun tell(message: String?) {
    val element = document.getElementById("message") as HTMLElement
    element.textContent = message.orEmpty()
}

private fun show(scene: Scene, shaders: CompiledShaders) {
    val canvas = document.getElementById("scene") as HTMLCanvasElement
    val engine = checkNotNull(Engine.create(sharedContext = canvas)) { "No WebGL available for Filament" }
    val renderer = FilamentRenderer(engine, engine.createSwapChain(NativeSurface(canvas)), shaders)
    val navigation = Navigation(scene.camera).also(canvas::navigatedBy)
    val start = TimeSource.Monotonic.markNow()
    var last = start
    var told = false

    fun frame() {
        val now = TimeSource.Monotonic.markNow()
        // a page in the background has no frames, which is not a long walk
        navigation.advance((now - last).toDouble(DurationUnit.SECONDS).coerceAtMost(0.1))
        last = now
        val width = (canvas.clientWidth * window.devicePixelRatio).roundToInt()
        val height = (canvas.clientHeight * window.devicePixelRatio).roundToInt()
        if (width > 0 && height > 0) {
            // setting the size clears the canvas, even to the same one
            if (canvas.width != width) canvas.width = width
            if (canvas.height != height) canvas.height = height
            val rendered = try {
                renderer.render(scene, width, height, navigation.camera, start.elapsedNow())
            } catch (e: IllegalArgumentException) {
                // of a movement, which can work again at another time
                tell(e.message)
                told = false
                false
            }
            if (rendered && !told) {
                tell(null)
                told = true
            }
        }
        window.requestAnimationFrame { frame() }
    }

    frame()
}

private const val RADIANS_PER_PIXEL = 0.006

// by where the keys are, and not by what is printed on them, which on many keyboards is something else than W, A, S and D
private val MOTIONS = mapOf(
    "KeyW" to Motion.AHEAD, "ArrowUp" to Motion.AHEAD,
    "KeyS" to Motion.BACK, "ArrowDown" to Motion.BACK,
    "KeyA" to Motion.LEFT, "ArrowLeft" to Motion.LEFT,
    "KeyD" to Motion.RIGHT, "ArrowRight" to Motion.RIGHT,
    "KeyE" to Motion.UP, "PageUp" to Motion.UP,
    "KeyQ" to Motion.DOWN, "PageDown" to Motion.DOWN,
    "ShiftLeft" to Motion.FASTER, "ShiftRight" to Motion.FASTER
)

private fun HTMLCanvasElement.navigatedBy(navigation: Navigation) {

    // the fingers, or the mouse, with where they are
    val pointers = mutableMapOf<Int, Vector2>()
    fun PointerEvent.place() = Vector2(clientX.toDouble(), clientY.toDouble())
    fun apart() = pointers.values.toList().let { [first, second] -> (first - second).length }

    addEventListener("pointerdown") {
        it as PointerEvent
        // to be told also what happens outside of the canvas
        setPointerCapture(it.pointerId)
        pointers[it.pointerId] = it.place()
    }
    listOf("pointerup", "pointercancel").forEach { type ->
        addEventListener(type) { pointers.remove((it as PointerEvent).pointerId) }
    }
    addEventListener("pointermove") {
        it as PointerEvent
        val before = pointers[it.pointerId] ?: return@addEventListener
        val place = it.place()
        when (pointers.size) {
            1 -> {
                pointers[it.pointerId] = place
                val [right, down] = (place - before) * RADIANS_PER_PIXEL
                // on a Mac without a right button it is the left one with Control
                val secondary = it.buttons.toInt() and 2 != 0 || it.ctrlKey
                // the scene follows the pointer, so the eye goes the other way
                if (secondary) navigation.turn(right, -down) else navigation.orbit(-right, down)
            }
            2 -> {
                val apart = apart()
                pointers[it.pointerId] = place
                // fingers at the same place tell nothing
                if (apart > 1 && apart() > 1) navigation.zoom(apart / apart())
            }
        }
    }
    addEventListener("contextmenu") { it.preventDefault() }

    addEventListener("wheel") {
        it as WheelEvent
        it.preventDefault() // the page would scroll, or be enlarged
        // a browser tells pinching a trackpad as turning the wheel by little with Control
        navigation.zoom(exp(it.deltaY * if (it.ctrlKey) 0.01 else 0.001))
    }

    window.addEventListener("keydown") {
        it as KeyboardEvent
        val motion = MOTIONS[it.code]
        when {
            // a shortcut of the browser, and macOS does not tell when a key pressed together with Command is released
            it.metaKey || it.ctrlKey || it.altKey -> navigation.releaseAll()
            it.code == "KeyR" -> navigation.returnHome()
            motion != null -> {
                it.preventDefault() // the arrows would scroll the page
                navigation.press(it.code, motion)
            }
        }
    }
    window.addEventListener("keyup") { navigation.release((it as KeyboardEvent).code) }
    window.addEventListener("blur") { navigation.releaseAll() }

}
