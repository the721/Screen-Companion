package com.screencompanions.app.render3d

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.Matrix
import android.util.Log
import android.view.TextureView

/**
 * Transparent, hardware-accelerated OpenGL ES 3.0 view layered cleanly inside [CompanionStageView].
 * Uses EGL14 + 4x MSAA (with automatic 0x fallback) and premultiplied alpha blending so 3D dogs,
 * dog bed/bone, and the Cessna 177 Cardinal RG composite crisply over launcher icons and apps.
 */
class CompanionGL3DView(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {

    private val renderLock = Object()
    private var renderThread: GLRenderThread? = null
    private var surfaceWidth = 0
    private var surfaceHeight = 0

    @Volatile
    private var renderActive = false

    @Volatile
    private var destroyed = false

    init {
        isOpaque = false
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        surfaceTextureListener = this
    }

    fun setRenderActive(active: Boolean) {
        val changed = renderActive != active
        renderActive = active
        if (!active && !changed) return
        synchronized(renderLock) {
            renderThread?.requestDrawLocked()
        }
    }

    fun requestRenderFrame() {
        if (destroyed) return
        synchronized(renderLock) {
            renderThread?.requestDrawLocked()
        }
    }

    fun destroy() {
        destroyed = true
        Scene3DBridge.glReady = false
        stopThread()
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        if (destroyed) return
        surfaceWidth = width.coerceAtLeast(1)
        surfaceHeight = height.coerceAtLeast(1)
        startThread(surface, surfaceWidth, surfaceHeight)
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        surfaceWidth = width.coerceAtLeast(1)
        surfaceHeight = height.coerceAtLeast(1)
        synchronized(renderLock) {
            renderThread?.notifyResizeLocked(surfaceWidth, surfaceHeight)
        }
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        stopThread()
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
        // Frame presented directly by EGL swapBuffers
    }

    private fun startThread(surface: SurfaceTexture, width: Int, height: Int) {
        stopThread()
        val thread = GLRenderThread(surface, width, height)
        renderThread = thread
        thread.start()
    }

    private fun stopThread() {
        val thread = renderThread ?: return
        renderThread = null
        synchronized(renderLock) {
            thread.requestStopLocked()
        }
        try {
            thread.join(800L)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private inner class GLRenderThread(
        private val surfaceTexture: SurfaceTexture,
        initialWidth: Int,
        initialHeight: Int
    ) : Thread("CompanionGL3DThread") {

        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

        private var width = initialWidth
        private var height = initialHeight
        private var resizePending = true
        private var drawRequested = true
        private var shouldStop = false

        private val frameSnapshot = Scene3DFrame()
        private val projMatrix = FloatArray(16)
        private val viewMatrix = FloatArray(16)
        private val viewProjMatrix = FloatArray(16)

        private var shaders: Stage3DShaders? = null
        private var softDisc: SoftDiscMesh? = null
        private var cardinalModel: Cardinal3DModel? = null
        private var dogPackModel: Dog3DPackModel? = null

        fun requestDrawLocked() {
            drawRequested = true
            renderLock.notifyAll()
        }

        fun notifyResizeLocked(newW: Int, newH: Int) {
            width = newW.coerceAtLeast(1)
            height = newH.coerceAtLeast(1)
            resizePending = true
            drawRequested = true
            renderLock.notifyAll()
        }

        fun requestStopLocked() {
            shouldStop = true
            renderLock.notifyAll()
        }

        override fun run() {
            if (!initEgl()) {
                Scene3DBridge.glReady = false
                releaseEgl()
                return
            }

            if (!initScene()) {
                Scene3DBridge.glReady = false
                releaseScene()
                releaseEgl()
                return
            }

            Scene3DBridge.glReady = true

            try {
                while (true) {
                    var doResize = false
                    var curW = 1
                    var curH = 1

                    synchronized(renderLock) {
                        while (!shouldStop && !drawRequested) {
                            renderLock.wait()
                        }
                        if (shouldStop) return
                        drawRequested = false
                        doResize = resizePending
                        resizePending = false
                        curW = width
                        curH = height
                    }

                    if (doResize) {
                        GLES30.glViewport(0, 0, curW, curH)
                    }

                    renderFrame(curW, curH)
                    EGL14.eglSwapBuffers(eglDisplay, eglSurface)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "GL render loop aborted", t)
            } finally {
                Scene3DBridge.glReady = false
                releaseScene()
                releaseEgl()
            }
        }

        private fun renderFrame(viewW: Int, viewH: Int) {
            Scene3DBridge.acquireRenderFrame(frameSnapshot)

            GLES30.glDisable(GLES30.GL_CULL_FACE)
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            GLES30.glDepthFunc(GLES30.GL_LEQUAL)
            GLES30.glDepthMask(true)
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFuncSeparate(
                GLES30.GL_ONE,
                GLES30.GL_ONE_MINUS_SRC_ALPHA,
                GLES30.GL_ONE,
                GLES30.GL_ONE_MINUS_SRC_ALPHA
            )

            GLES30.glClearColor(0f, 0f, 0f, 0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

            if (!renderActive || !frameSnapshot.hasVisibleObjects()) {
                return
            }

            val s = shaders ?: return
            val disc = softDisc ?: return
            val planeModel = cardinalModel ?: return
            val dogPack = dogPackModel ?: return

            // Calibrate perspective frustum so 1 GL world unit at z = 0 == 1 screen pixel
            val halfW = viewW.coerceAtLeast(1) * 0.5f
            val halfH = viewH.coerceAtLeast(1) * 0.5f
            val camZ = halfH / 0.42f
            val nearRatio = 0.18f
            val near = camZ * nearRatio
            val far = camZ * 3.8f

            Matrix.frustumM(
                projMatrix, 0,
                -halfW * nearRatio, halfW * nearRatio,
                -halfH * nearRatio, halfH * nearRatio,
                near, far
            )
            Matrix.setLookAtM(
                viewMatrix, 0,
                0f, 0f, camZ,
                0f, 0f, 0f,
                0f, 1f, 0f
            )
            Matrix.multiplyMM(viewProjMatrix, 0, projMatrix, 0, viewMatrix, 0)

            val wF = viewW.toFloat()
            val hF = viewH.toFloat()
            val density = frameSnapshot.density.coerceAtLeast(1f)

            // 1. 3D Dog Bed & Bone
            dogPack.renderBedAndBone(
                shaders = s,
                softDisc = disc,
                viewProjMatrix = viewProjMatrix,
                camPosX = 0f,
                camPosY = 0f,
                camPosZ = camZ,
                screenW = wF,
                screenH = hF,
                density = density,
                bed = frameSnapshot.bed
            )

            // 2. Articulated 6-dog pack (hardware depth buffer handles overlapping depth automatically)
            for (i in 0 until frameSnapshot.dogCount) {
                dogPack.renderDog(
                    shaders = s,
                    softDisc = disc,
                    viewProjMatrix = viewProjMatrix,
                    camPosX = 0f,
                    camPosY = 0f,
                    camPosZ = camZ,
                    screenW = wF,
                    screenH = hF,
                    density = density,
                    dog = frameSnapshot.dogs[i]
                )
            }

            // 3. 3D 1973 Cessna 177 Cardinal RG + independent rotating propeller + smoke puffs
            planeModel.render(
                shaders = s,
                softDisc = disc,
                viewProjMatrix = viewProjMatrix,
                camPosX = 0f,
                camPosY = 0f,
                camPosZ = camZ,
                screenW = wF,
                screenH = hF,
                density = density,
                plane = frameSnapshot.plane,
                smokes = frameSnapshot.smokes,
                smokeCount = frameSnapshot.smokeCount
            )
        }

        private fun initEgl(): Boolean {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay === EGL14.EGL_NO_DISPLAY) {
                Log.e(TAG, "eglGetDisplay failed")
                return false
            }
            val version = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
                Log.e(TAG, "eglInitialize failed")
                return false
            }

            val config = chooseBestConfig(eglDisplay) ?: run {
                Log.e(TAG, "No suitable transparent EGLConfig found")
                return false
            }

            val ctxAttribs = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 3,
                EGL14.EGL_NONE
            )
            eglContext = EGL14.eglCreateContext(eglDisplay, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (eglContext === EGL14.EGL_NO_CONTEXT) {
                Log.e(TAG, "eglCreateContext ES3 failed: ${EGL14.eglGetError()}")
                return false
            }

            val surfAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, config, surfaceTexture, surfAttribs, 0)
            if (eglSurface === EGL14.EGL_NO_SURFACE) {
                Log.e(TAG, "eglCreateWindowSurface failed: ${EGL14.eglGetError()}")
                return false
            }

            if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                Log.e(TAG, "eglMakeCurrent failed: ${EGL14.eglGetError()}")
                return false
            }
            return true
        }

        private fun chooseBestConfig(display: EGLDisplay): EGLConfig? {
            val attempts = arrayOf(
                // 4x MSAA + 24-bit depth
                intArrayOf(
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_DEPTH_SIZE, 24,
                    EGL14.EGL_SAMPLE_BUFFERS, 1,
                    EGL14.EGL_SAMPLES, 4,
                    EGL14.EGL_NONE
                ),
                // Fallback: 0x MSAA + 24-bit depth
                intArrayOf(
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_DEPTH_SIZE, 24,
                    EGL14.EGL_NONE
                ),
                // Fallback: 0x MSAA + 16-bit depth
                intArrayOf(
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_DEPTH_SIZE, 16,
                    EGL14.EGL_NONE
                )
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            for (attribs in attempts) {
                if (EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, numConfigs, 0) &&
                    numConfigs[0] > 0 && configs[0] != null
                ) {
                    return configs[0]
                }
            }
            return null
        }

        private fun initScene(): Boolean {
            return try {
                val s = Stage3DShaders()
                if (s.litProgram == 0 || s.softDiscProgram == 0) {
                    s.release()
                    return false
                }
                shaders = s
                softDisc = SoftDiscMesh.build()
                cardinalModel = Cardinal3DModel()
                dogPackModel = Dog3DPackModel()
                true
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to initialize 3D scene resources", t)
                false
            }
        }

        private fun releaseScene() {
            dogPackModel?.release()
            dogPackModel = null
            cardinalModel?.release()
            cardinalModel = null
            softDisc?.release()
            softDisc = null
            shaders?.release()
            shaders = null
        }

        private fun releaseEgl() {
            if (eglDisplay !== EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(
                    eglDisplay,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_CONTEXT
                )
                if (eglSurface !== EGL14.EGL_NO_SURFACE) {
                    EGL14.eglDestroySurface(eglDisplay, eglSurface)
                    eglSurface = EGL14.EGL_NO_SURFACE
                }
                if (eglContext !== EGL14.EGL_NO_CONTEXT) {
                    EGL14.eglDestroyContext(eglDisplay, eglContext)
                    eglContext = EGL14.EGL_NO_CONTEXT
                }
                EGL14.eglTerminate(eglDisplay)
                eglDisplay = EGL14.EGL_NO_DISPLAY
            }
        }
    }

    companion object {
        private const val TAG = "CompanionGL3D"
    }
}
