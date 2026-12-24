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

import com.xemantic.phantasia.Camera
import com.xemantic.phantasia.Motion
import com.xemantic.phantasia.Navigation
import com.xemantic.phantasia.Scene
import com.xemantic.phantasia.ShaderMaterial
import com.xemantic.phantasia.api.Image
import com.xemantic.phantasia.filament.CompiledShaders
import com.xemantic.phantasia.filament.FilamentRenderer
import com.xemantic.phantasia.filament.MaterialCompiler
import com.xemantic.phantasia.filament.renderOffscreen
import io.github.erkko68.filament.Engine
import io.github.erkko68.filament.NativeSurface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.awt.Canvas
import java.awt.Dimension
import java.awt.EventQueue
import java.awt.Frame
import java.awt.Toolkit
import java.awt.event.FocusAdapter
import java.awt.event.FocusEvent
import java.awt.event.InputEvent
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.awt.image.BufferedImage
import java.util.concurrent.Executors
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.DurationUnit
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Renders with Filament, on a thread of its own, as an engine is to be used only from the one it was created on.
 *
 * @param backend `null` for the one Filament chooses, which is Metal on macOS.
 */
internal class FilamentStage(
    private val backend: Engine.Backend? = null
) : Stage {

    private val dispatcher = Executors.newSingleThreadExecutor { Thread(it, "filament").apply { isDaemon = true } }
        .asCoroutineDispatcher()

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    // created with the first scene to be seen, so the server starts also without graphics.
    // Used only on the thread, like all the below
    private val engine = lazy {
        checkNotNull(if (backend == null) Engine.create() else Engine.create(backend)) { "No graphics API available for Filament" }
    }

    private val materials = lazy { MaterialCompiler(engine.value.backend) }

    private var window: Window? = null

    @Volatile
    override var visible: Boolean = false
        private set

    override suspend fun check(scene: Scene) {
        // so that a scene of no shaders can be described without graphics
        if (scene.parts.any { it.material is ShaderMaterial }) withContext(dispatcher) { materials.value.compile(scene) }
    }

    // needs no engine, but the native compiler is used only from this thread
    override suspend fun compileForWeb(scene: Scene): CompiledShaders = withContext(dispatcher) {
        MaterialCompiler.forWeb().compiled(scene)
    }

    override suspend fun render(scene: Scene, width: Int, height: Int, camera: Camera, time: Duration): Image = withContext(dispatcher) {
        Image(png(engine.value.renderOffscreen(scene, width, height, camera, materials.value, time), width, height), width, height)
    }

    override suspend fun show(scene: Scene, title: String, since: TimeMark, camera: Camera?, glide: Boolean) = withContext(dispatcher) {
        val window = window ?: Window(scene, since).also { window = it }
        window.scene = scene
        window.since = since
        window.navigation { show(scene.camera, camera, glide && visible) }
        visible = true
        EventQueue.invokeLater {
            window.frame.title = "$title - Phantasia"
            window.frame.isVisible = true
        }
    }

    override suspend fun update(scene: Scene, since: TimeMark): Unit = withContext(dispatcher) {
        window?.let {
            it.scene = scene
            it.since = since
            it.navigation { update(scene.camera) }
        }
    }

    override suspend fun look(scene: Scene): Sight? = withContext(dispatcher) {
        val window = window
        if (window == null || !visible) return@withContext null
        while (window.navigation { gliding }) delay(16) // it goes on meanwhile, being rendered in another coroutine
        val canvas = window.canvas
        val camera = window.navigation { this.camera }
        // in points, as the pixels of a Retina display would only make the image bigger
        val time = window.since.elapsedNow()
        Sight(render(scene, canvas.width.coerceAtLeast(1), canvas.height.coerceAtLeast(1), camera, time), camera, time)
    }

    override fun close() {
        runBlocking(dispatcher) {
            window?.destroy()
            if (engine.isInitialized()) Engine.destroy(engine.value)
        }
        scope.cancel()
        dispatcher.close()
    }

    /** The only window, hidden when the user closes it, so that waiting for its surface happens once. */
    private inner class Window(var scene: Scene, var since: TimeMark) {

        val navigation = SharedNavigation(scene.camera)

        val canvas = Canvas().apply {
            preferredSize = Dimension(1024, 768)
            navigatedBy(navigation)
        }

        lateinit var frame: Frame

        init {
            EventQueue.invokeAndWait {
                frame = Frame("Phantasia").apply {
                    // an agent opens it while the user might be typing somewhere else
                    isAutoRequestFocus = false
                    add(canvas)
                    pack()
                    setLocationRelativeTo(null)
                    addWindowListener(object : WindowAdapter() {
                        override fun windowClosing(e: WindowEvent) {
                            visible = false
                            e.window.isVisible = false
                        }
                    })
                    // only the canvas of a visible frame is a surface to render on
                    isVisible = true
                }
            }
        }

        private val swapChain = engine.value.createSwapChain(NativeSurface(canvas).also { awaitAttached() })

        private val renderer = FilamentRenderer(engine.value, swapChain, materials.value)

        private val rendering = scope.launch {
            var last = TimeSource.Monotonic.markNow()
            while (true) {
                val now = TimeSource.Monotonic.markNow()
                // a long pause, e.g. for compiling a shader, is not a long walk
                val seconds = (now - last).toDouble(DurationUnit.SECONDS).coerceAtMost(0.1)
                navigation { advance(seconds) }
                last = now
                if (visible) renderFrame()
                delay(16)
            }
        }

        // the last scene whose movement failed, for it to be told only once
        private var failed: Scene? = null

        private fun renderFrame() {
            // the canvas tells its size in points, two pixels each on a Retina display
            val scale = canvas.graphicsConfiguration?.defaultTransform ?: return
            val width = (canvas.width * scale.scaleX).roundToInt()
            val height = (canvas.height * scale.scaleY).roundToInt()
            if (width <= 0 || height <= 0) return
            try {
                renderer.render(scene, width, height, navigation { camera }, since.elapsedNow())
            } catch (e: IllegalArgumentException) {
                // the last frame stays in the window, until there is another scene
                if (failed !== scene) System.err.println(e.message)
                failed = scene
            }
        }

        fun destroy() {
            rendering.cancel()
            renderer.close()
            // before the canvas loses its native window
            engine.value.destroy(swapChain)
            engine.value.flushAndWait()
            EventQueue.invokeAndWait { frame.dispose() }
        }

    }

}

private const val RADIANS_PER_POINT = 0.006

/** Told what the user does on the thread of the window, and asked for the camera on the one rendering. */
private class SharedNavigation(home: Camera) {

    private val navigation = Navigation(home)

    @Synchronized
    operator fun <T> invoke(use: Navigation.() -> T): T = navigation.use()

}

private val MOTIONS = mapOf(
    KeyEvent.VK_W to Motion.AHEAD, KeyEvent.VK_UP to Motion.AHEAD,
    KeyEvent.VK_S to Motion.BACK, KeyEvent.VK_DOWN to Motion.BACK,
    KeyEvent.VK_A to Motion.LEFT, KeyEvent.VK_LEFT to Motion.LEFT,
    KeyEvent.VK_D to Motion.RIGHT, KeyEvent.VK_RIGHT to Motion.RIGHT,
    KeyEvent.VK_E to Motion.UP, KeyEvent.VK_PAGE_UP to Motion.UP,
    KeyEvent.VK_Q to Motion.DOWN, KeyEvent.VK_PAGE_DOWN to Motion.DOWN,
    KeyEvent.VK_SHIFT to Motion.FASTER
)

private fun Canvas.navigatedBy(navigation: SharedNavigation) {
    val mouse = object : MouseAdapter() {

        private var x = 0
        private var y = 0

        override fun mousePressed(e: MouseEvent) {
            // the keys are told only to what has the focus
            requestFocusInWindow()
            x = e.x
            y = e.y
        }

        override fun mouseDragged(e: MouseEvent) {
            val right = (e.x - x) * RADIANS_PER_POINT
            val down = (e.y - y) * RADIANS_PER_POINT
            x = e.x
            y = e.y
            // on a Mac without a right button it is the left one with Control
            val secondary = e.modifiersEx and (InputEvent.BUTTON3_DOWN_MASK or InputEvent.CTRL_DOWN_MASK) != 0
            // the scene follows the mouse, so the eye goes the other way
            navigation { if (secondary) turn(right, -down) else orbit(-right, down) }
        }

        override fun mouseWheelMoved(e: MouseWheelEvent) = navigation { zoom(exp(e.preciseWheelRotation * 0.05)) }

    }
    addMouseListener(mouse)
    addMouseMotionListener(mouse)
    addMouseWheelListener(mouse)
    addKeyListener(object : KeyAdapter() {
        // macOS does not tell when a key pressed together with Command is released
        override fun keyPressed(e: KeyEvent) = navigation {
            when {
                e.isMetaDown -> releaseAll()
                e.keyCode == KeyEvent.VK_R -> returnHome()
                else -> MOTIONS[e.keyCode]?.let { press(e.keyCode, it) } ?: Unit
            }
        }
        override fun keyReleased(e: KeyEvent) = navigation { release(e.keyCode) }
    })
    addFocusListener(object : FocusAdapter() {
        override fun focusLost(e: FocusEvent) = navigation { releaseAll() }
    })
}

/**
 * On macOS filament-kmp attaches the Metal layer of a surface later, on the thread of AppKit, telling no one when it is done,
 * while Filament aborts the process on a frame rendered before, with `Could not obtain drawable`.
 * Each `sync` is a round trip to that thread, though not always behind the attaching, hence several of them, and a margin.
 */
private fun awaitAttached() {
    repeat(5) { Toolkit.getDefaultToolkit().sync() }
    Thread.sleep(250)
}

private fun png(pixels: ByteArray, width: Int, height: Int): ByteArray {
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    val colors = IntArray(width * height) {
        fun channel(index: Int) = pixels[it * 4 + index].toInt() and 0xff
        (channel(0) shl 16) or (channel(1) shl 8) or channel(2)
    }
    image.setRGB(0, 0, width, height, colors, 0, width)
    return image.toPng()
}
