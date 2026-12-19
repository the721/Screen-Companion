package com.screencompanions.app.characters.dogpack.filament

import android.content.Context
import android.opengl.Matrix
import android.util.Log
import android.view.Surface
import android.view.TextureView
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Colors
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.Texture
import com.google.android.filament.ToneMapper
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.utils.IBLPrefilterContext
import com.google.android.filament.utils.Utils
import com.screencompanions.app.model.ScreenMetrics
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import com.google.android.filament.View as FilamentView

/**
 * Production Google Filament 1.82.0 translucent TextureView renderer implementing [DogPack3DRenderBridge].
 *
 * Key design choices:
 * - Translucent OpenGL swap chain composited cleanly over Android Home / App screens via TextureView.
 * - Procedural Warm Sunlit Pixar Studio IBL (64x32 RGBA16F equirectangular -> IBLPrefilterContext)
 *   plus 2 directional lights (shadow-casting Warm Key Sun + Warm Rim Backlight) and AgX tone mapping.
 * - Pixel-exact perspective framing where world Y = 0 aligns to screen floorY = heightPx - bottomInsetPx,
 *   using Filament's exact view & projection matrices for bi-directional screen/world math.
 * - Lazy GLB loading with an LRU cache (max 4 simultaneous dogs), smooth skeletal cross-fading via
 *   asset.instance.animator, live bone-attached jaw props, two-dog spanning tug rope, and grounded
 *   contact shadow discs.
 */
class DogPackFilamentEngine(
    private val context: Context,
    private val textureView: TextureView,
    private val onActiveStateChanged: ((Boolean) -> Unit)? = null
) : DogPack3DRenderBridge {

    private class LoadedDogAsset(
        val breedId: String,
        val asset: FilamentAsset,
        val clipIndexByName: Map<String, Int>,
        val clipIndexByLower: Map<String, Int>,
        val clipDurations: FloatArray,
        val boneEntities: HashMap<String, Int>,
        var inScene: Boolean = false,
        var lastUsedFrame: Long = 0L
    )

    private class LoadedPropAsset(
        val propId: String,
        val assetFile: String,
        val asset: FilamentAsset,
        val animDuration: Float,
        var inScene: Boolean = false
    )

    private class ContactShadowSlot(
        val asset: FilamentAsset,
        var inScene: Boolean = false
    )

    private var engine: Engine? = null
    private var renderer: Renderer? = null
    private var scene: Scene? = null
    private var view: FilamentView? = null
    private var camera: Camera? = null
    private var cameraEntity: Int = 0
    private var swapChain: SwapChain? = null
    private var uiHelper: UiHelper? = null
    private var colorGrading: ColorGrading? = null
    private var indirectLight: IndirectLight? = null
    private var iblReflectionTexture: Texture? = null
    private var keyLightEntity: Int = 0
    private var rimLightEntity: Int = 0

    private var ubershaderProvider: UbershaderProvider? = null
    private var assetLoader: AssetLoader? = null
    private var resourceLoader: ResourceLoader? = null

    private val dogCache = LinkedHashMap<String, LoadedDogAsset>(8, 0.75f, true)
    private val propCache = HashMap<String, LoadedPropAsset>()
    private val shadowPool = ArrayList<ContactShadowSlot>(MAX_SHADOW_SLOTS)
    private val missingAssets = HashSet<String>()

    private var isInitialized: Boolean = false
    private var isDestroyed: Boolean = false
    private var isActive: Boolean = false
    private var frameCounter: Long = 0L

    // Screen & camera framing state (kept synced even before surface attachment)
    private var screenMetrics: ScreenMetrics = ScreenMetrics()
    private var viewportWidth: Int = 1080
    private var viewportHeight: Int = 2340
    private var cameraY: Double = 1.35
    private var screenWorldHalfWidth: Float = 0.65f

    // Exact camera matrices (column-major 4x4) for pixel-accurate projection / unprojection
    private val camViewFloat = FloatArray(16)
    private val camProjDouble = DoubleArray(16)
    private val vpDouble = DoubleArray(16)
    private val invVpDouble = DoubleArray(16)
    private var matricesValid: Boolean = false

    // Scratch arrays reused across frames to avoid GC churn
    private val scratchMatA = FloatArray(16)
    private val scratchMatB = FloatArray(16)
    private val scratchMatC = FloatArray(16)
    private val scratchBoneMatA = FloatArray(16)
    private val scratchBoneMatB = FloatArray(16)
    private val activeDogIdsScratch = HashSet<String>(8)
    private val activePropIdsScratch = HashSet<String>(10)

    init {
        computeAnalyticalCameraMatrices()
        initFilament()
    }

    private fun initFilament() {
        runCatching {
            ensureNativeLibsLoaded()

            val eng = Engine.Builder()
                .backend(Engine.Backend.OPENGL)
                .build()
            engine = eng

            val rend = eng.createRenderer()
            rend.clearOptions = rend.clearOptions.apply {
                clear = true
                discard = true
                clearColor = floatArrayOf(0f, 0f, 0f, 0f)
            }
            renderer = rend

            val scn = eng.createScene()
            scn.skybox = null
            scene = scn

            val camEnt = EntityManager.get().create()
            cameraEntity = camEnt
            val cam = eng.createCamera(camEnt)
            cam.setExposure(16.0f, 1.0f / 125.0f, 100.0f)
            camera = cam

            val v = eng.createView()
            v.scene = scn
            v.camera = cam
            v.blendMode = FilamentView.BlendMode.TRANSLUCENT
            v.isPostProcessingEnabled = true
            v.setShadowingEnabled(true)
            v.antiAliasing = FilamentView.AntiAliasing.FXAA

            val cg = ColorGrading.Builder()
                .toneMapper(ToneMapper.Agx())
                .build(eng)
            colorGrading = cg
            v.colorGrading = cg
            view = v

            buildWarmPixarStudioIbl(eng, scn)
            buildDirectionalLights(eng, scn)

            val provider = UbershaderProvider(eng)
            ubershaderProvider = provider
            assetLoader = AssetLoader(eng, provider, EntityManager.get())
            resourceLoader = ResourceLoader(eng)

            val helper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK).apply {
                isOpaque = false
            }
            helper.renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    val activeEng = engine ?: return
                    if (isDestroyed) return
                    runCatching {
                        swapChain?.let { old ->
                            activeEng.destroySwapChain(old)
                            swapChain = null
                        }
                        swapChain = activeEng.createSwapChain(surface, helper.swapChainFlags)
                    }.onFailure { err ->
                        Log.w(TAG, "Failed creating Filament swapChain", err)
                    }
                }

                override fun onDetachedFromSurface() {
                    val activeEng = engine ?: return
                    runCatching {
                        swapChain?.let { old ->
                            activeEng.destroySwapChain(old)
                            activeEng.flushAndWait()
                            swapChain = null
                        }
                    }.onFailure { err ->
                        Log.w(TAG, "Error detaching Filament surface", err)
                    }
                }

                override fun onResized(width: Int, height: Int) {
                    if (width <= 0 || height <= 0 || isDestroyed) return
                    viewportWidth = width
                    viewportHeight = height
                    applyViewportAndCamera()
                }
            }
            uiHelper = helper

            textureView.isOpaque = false
            helper.attachTo(textureView)

            isInitialized = true
            applyViewportAndCamera()
        }.onFailure { err ->
            Log.e(TAG, "Filament 1.82.0 initialization failed; 3D dog pack disabled safely", err)
            isInitialized = false
        }
    }

    /**
     * Generates a procedural 64x32 RGBA16F warm sunlit Pixar studio equirectangular environment map
     * in memory, prefilters it on GPU via [IBLPrefilterContext], and computes matching 3-band SH
     * irradiance (27 floats) with zero external cmgen tooling required.
     */
    private fun buildWarmPixarStudioIbl(eng: Engine, scn: Scene) {
        runCatching {
            val width = IBL_EQUIRECT_WIDTH
            val height = IBL_EQUIRECT_HEIGHT
            val pixelBuf = ByteBuffer
                .allocateDirect(width * height * 4 * 2) // RGBA16F = 8 bytes/pixel
                .order(ByteOrder.nativeOrder())

            // Radiance SH accumulation (9 basis functions * 3 RGB channels = 27 floats)
            val shRad = DoubleArray(27)
            val dPhi = (2.0 * PI) / width.toDouble()
            val dTheta = PI / height.toDouble()

            // Overhead warm soft studio key direction (normalized)
            val keyLen = sqrt(0.35 * 0.35 + 0.85 * 0.85 + 0.42 * 0.42)
            val kx = 0.35 / keyLen
            val ky = 0.85 / keyLen
            val kz = 0.42 / keyLen

            // Secondary warm golden rim direction
            val rimLen = sqrt((-0.45) * (-0.45) + 0.30 * 0.30 + (-0.84) * (-0.84))
            val rx = -0.45 / rimLen
            val ry = 0.30 / rimLen
            val rz = -0.84 / rimLen

            for (y in 0 until height) {
                val v = (y + 0.5) / height.toDouble()
                val theta = v * PI // 0 = zenith (+Y), PI = nadir (-Y)
                val sinTheta = sin(theta)
                val cosTheta = cos(theta)
                val dOmega = sinTheta * dTheta * dPhi

                for (x in 0 until width) {
                    val u = (x + 0.5) / width.toDouble()
                    val phi = (u - 0.5) * 2.0 * PI
                    val dx = sinTheta * sin(phi)
                    val dy = cosTheta
                    val dz = sinTheta * cos(phi)

                    var r: Double
                    var g: Double
                    var b: Double

                    if (dy >= 0.0) {
                        // Warm sunlit sky-blue upper dome blending smoothly to golden horizon
                        val elev = dy.pow(0.65)
                        val horizonGlow = (1.0 - dy).pow(3.2)
                        r = 0.58 * elev + 1.05 * (1.0 - elev) + 0.55 * horizonGlow
                        g = 0.78 * elev + 0.96 * (1.0 - elev) + 0.38 * horizonGlow
                        b = 1.08 * elev + 0.86 * (1.0 - elev) + 0.14 * horizonGlow
                    } else {
                        // Gentle warm sunlit bounce floor (keeps fur underbellies rich & luminous)
                        val down = (-dy).coerceIn(0.0, 1.0)
                        val horizonFade = (1.0 - down).pow(2.2)
                        r = 0.52 + 0.48 * horizonFade
                        g = 0.45 + 0.42 * horizonFade
                        b = 0.38 + 0.32 * horizonFade
                    }

                    // Soft overhead Pixar studio key softbox glow
                    val keyDot = max(0.0, dx * kx + dy * ky + dz * kz)
                    val keySoft = keyDot.pow(6.0) * 1.9 + keyDot.pow(24.0) * 3.4
                    r += keySoft * 1.05
                    g += keySoft * 0.98
                    b += keySoft * 0.86

                    // Warm golden rim accent glow
                    val rimDot = max(0.0, dx * rx + dy * ry + dz * rz)
                    val rimSoft = rimDot.pow(10.0) * 1.35
                    r += rimSoft * 1.08
                    g += rimSoft * 0.86
                    b += rimSoft * 0.62

                    pixelBuf.putShort(floatToHalfBits(r.toFloat()))
                    pixelBuf.putShort(floatToHalfBits(g.toFloat()))
                    pixelBuf.putShort(floatToHalfBits(b.toFloat()))
                    pixelBuf.putShort(floatToHalfBits(1.0f))

                    // Project into 3-band real spherical harmonics
                    accumulateSh(shRad, dx, dy, dz, r * dOmega, g * dOmega, b * dOmega)
                }
            }
            pixelBuf.flip()

            val equirectTex = Texture.Builder()
                .width(width)
                .height(height)
                .levels(1)
                .sampler(Texture.Sampler.SAMPLER_2D)
                .format(Texture.InternalFormat.RGBA16F)
                .usage(Texture.Usage.DEFAULT)
                .build(eng)

            equirectTex.setImage(
                eng,
                0,
                Texture.PixelBufferDescriptor(
                    pixelBuf,
                    Texture.Format.RGBA,
                    Texture.Type.HALF
                )
            )

            val prefilterContext = IBLPrefilterContext(eng)
            val equirectToCubemap = IBLPrefilterContext.EquirectangularToCubemap(prefilterContext)
            val rawCubemap = equirectToCubemap.run(equirectTex)
            val specularFilter = IBLPrefilterContext.SpecularFilter(prefilterContext)
            val reflectionCubemap = specularFilter.run(rawCubemap)

            // Convert radiance SH to Filament's pre-convolved irradiance SH (divided by PI, band cosine weights)
            val shIr = FloatArray(27)
            val bandWeights = doubleArrayOf(
                1.0,              // L0: A0 / PI = PI / PI = 1.0
                2.0 / 3.0,        // L1: A1 / PI = (2*PI/3) / PI = 2/3
                2.0 / 3.0,
                2.0 / 3.0,
                0.25,             // L2: A2 / PI = (PI/4) / PI = 1/4
                0.25,
                0.25,
                0.25,
                0.25
            )
            for (k in 0 until 9) {
                val w = bandWeights[k]
                shIr[k * 3 + 0] = (shRad[k * 3 + 0] * w).toFloat()
                shIr[k * 3 + 1] = (shRad[k * 3 + 1] * w).toFloat()
                shIr[k * 3 + 2] = (shRad[k * 3 + 2] * w).toFloat()
            }

            val ibl = IndirectLight.Builder()
                .reflections(reflectionCubemap)
                .irradiance(3, shIr)
                .intensity(36_000f)
                .build(eng)

            iblReflectionTexture = reflectionCubemap
            indirectLight = ibl
            scn.indirectLight = ibl

            // Immediately destroy transient prefilter GPU objects
            specularFilter.destroy()
            equirectToCubemap.destroy()
            prefilterContext.destroy()
            eng.destroyTexture(rawCubemap)
            eng.destroyTexture(equirectTex)
        }.onFailure { err ->
            Log.w(TAG, "Procedural Pixar IBL failed; continuing with directional lights", err)
        }
    }

    private fun buildDirectionalLights(eng: Engine, scn: Scene) {
        val em = EntityManager.get()

        // Dominant Warm Daylight Key Sun with soft shadow mapping
        val keyEnt = em.create()
        keyLightEntity = keyEnt
        val shadowOptions = LightManager.ShadowOptions().apply {
            mapSize = 1024
            shadowCascades = 1
            constantBias = 0.002f
            normalBias = 0.6f
            shadowFar = 12f
            screenSpaceContactShadows = false
        }
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.96f, 0.90f)
            .intensity(95_000f)
            .direction(-0.38f, -0.82f, -0.43f)
            .castShadows(true)
            .shadowOptions(shadowOptions)
            .build(eng, keyEnt)
        scn.addEntity(keyEnt)

        // Warm Golden Rim Backlight (wide overhead-rear POINT light — works alongside key DIRECTIONAL in Filament 1.70!)
        val rimEnt = em.create()
        rimLightEntity = rimEnt
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.90f, 0.76f)
            .intensity(65_000f)
            .position(-2.4f, 3.2f, -3.5f)
            .falloff(14.0f)
            .castShadows(false)
            .build(eng, rimEnt)
        scn.addEntity(rimEnt)
    }

    fun updateScreenMetrics(metrics: ScreenMetrics) {
        screenMetrics = metrics
        if (metrics.widthPx > 0 && metrics.heightPx > 0) {
            if (viewportWidth <= 0 || viewportHeight <= 0 || swapChain == null) {
                viewportWidth = metrics.widthPx
                viewportHeight = metrics.heightPx
            }
        }
        applyViewportAndCamera()
    }

    private fun applyViewportAndCamera() {
        val w = viewportWidth.coerceAtLeast(1)
        val h = viewportHeight.coerceAtLeast(1)
        val aspect = w.toDouble() / h.toDouble()

        val tanHalfFov = tan(Math.toRadians(CAMERA_FOV_DEG * 0.5))
        val halfWorldHeight = CAMERA_Z * tanHalfFov
        val halfWorldWidth = halfWorldHeight * aspect
        screenWorldHalfWidth = halfWorldWidth.toFloat()

        // Align world Y = 0 (at Z = 0) pixel-accurately onto screen floorY = height - bottomInsetPx
        val effectiveFloorY = if (screenMetrics.heightPx > 0) {
            val ratio = (screenMetrics.floorY / screenMetrics.heightPx.toFloat()).coerceIn(0.5f, 1.0f)
            ratio.toDouble() * h.toDouble()
        } else {
            h.toDouble()
        }
        cameraY = halfWorldHeight * (2.0 * (effectiveFloorY / h.toDouble()) - 1.0)

        val v = view
        val cam = camera
        if (isInitialized && !isDestroyed && v != null && cam != null) {
            runCatching {
                v.viewport = Viewport(0, 0, w, h)
                cam.setProjection(CAMERA_FOV_DEG, aspect, CAMERA_NEAR, CAMERA_FAR, Camera.Fov.VERTICAL)
                cam.lookAt(
                    0.0, cameraY, CAMERA_Z,
                    0.0, cameraY, 0.0,
                    0.0, 1.0, 0.0
                )
                refreshCameraMatricesFromFilament(cam)
                return
            }.onFailure { err ->
                Log.w(TAG, "Camera update failed; falling back to analytical matrices", err)
            }
        }

        computeAnalyticalCameraMatrices()
    }

    private fun refreshCameraMatricesFromFilament(cam: Camera) {
        cam.getViewMatrix(camViewFloat)
        cam.getProjectionMatrix(camProjDouble)

        val viewD = DoubleArray(16) { idx -> camViewFloat[idx].toDouble() }
        multiplyMat4Double(vpDouble, camProjDouble, viewD)
        matricesValid = invertMat4Double(invVpDouble, vpDouble)
        if (!matricesValid) {
            computeAnalyticalCameraMatrices()
        }
    }

    private fun computeAnalyticalCameraMatrices() {
        val w = viewportWidth.coerceAtLeast(1).toDouble()
        val h = viewportHeight.coerceAtLeast(1).toDouble()
        val aspect = w / h
        val f = 1.0 / tan(Math.toRadians(CAMERA_FOV_DEG * 0.5))
        val halfWorldHeight = CAMERA_Z / f
        screenWorldHalfWidth = (halfWorldHeight * aspect).toFloat()

        val effectiveFloorY = if (screenMetrics.heightPx > 0) {
            val ratio = (screenMetrics.floorY / screenMetrics.heightPx.toFloat()).coerceIn(0.5f, 1.0f)
            ratio.toDouble() * h
        } else {
            h
        }
        cameraY = halfWorldHeight * (2.0 * (effectiveFloorY / h) - 1.0)

        // Analytical column-major OpenGL perspective matrix (matches Filament XY clip exactly)
        val proj = DoubleArray(16)
        proj[0] = f / aspect
        proj[5] = f
        proj[10] = (CAMERA_FAR + CAMERA_NEAR) / (CAMERA_NEAR - CAMERA_FAR)
        proj[11] = -1.0
        proj[14] = (2.0 * CAMERA_FAR * CAMERA_NEAR) / (CAMERA_NEAR - CAMERA_FAR)

        // Analytical view matrix: camera at (0, cameraY, CAMERA_Z) looking along -Z with up +Y
        val viewD = DoubleArray(16)
        viewD[0] = 1.0
        viewD[5] = 1.0
        viewD[10] = 1.0
        viewD[15] = 1.0
        viewD[12] = 0.0
        viewD[13] = -cameraY
        viewD[14] = -CAMERA_Z

        multiplyMat4Double(vpDouble, proj, viewD)
        matricesValid = invertMat4Double(invVpDouble, vpDouble)
    }

    // ---- DogPack3DRenderBridge IMPLEMENTATION ----

    override fun updateScene(
        dogs: List<Dog3DTransform>,
        props: List<Prop3DState>,
        floorWorldY: Float
    ) {
        if (!isInitialized || isDestroyed) return
        val eng = engine ?: return
        val scn = scene ?: return
        val tm = eng.transformManager

        frameCounter++
        activeDogIdsScratch.clear()
        activePropIdsScratch.clear()

        var shadowIndex = 0

        // 1. Update visible dogs: root transform + skeletal animation cross-fade + bone matrices
        for (i in dogs.indices) {
            val dog = dogs[i]
            if (!dog.visible) continue
            activeDogIdsScratch.add(dog.breedId)

            val loaded = getOrLoadDogAsset(dog.breedId) ?: continue
            loaded.lastUsedFrame = frameCounter

            if (!loaded.inScene) {
                scn.addEntities(loaded.asset.entities)
                loaded.inScene = true
            }

            // Set root TRS matrix (world position, Y-X-Z Euler rotation, uniform scale)
            buildTrsMatrix(
                out = scratchMatA,
                tx = dog.worldX,
                ty = dog.worldY,
                tz = dog.worldZ,
                yawDeg = dog.yawDeg,
                pitchDeg = dog.pitchDeg,
                rollDeg = dog.rollDeg,
                sx = dog.scale,
                sy = dog.scale,
                sz = dog.scale
            )
            val rootInst = tm.getInstance(loaded.asset.root)
            if (rootInst != 0) {
                tm.setTransform(rootInst, scratchMatA)
            }

            // Apply primary skeletal animation + optional native cross-fade
            val animator = loaded.asset.instance.animator
            if (animator.animationCount > 0) {
                val curIdx = resolveClipIndex(loaded, dog.clipName)
                if (curIdx >= 0) {
                    val curDur = loaded.clipDurations.getOrElse(curIdx) { 1f }
                    val curTime = normalizeClipTime(dog.clipTimeSec, curDur, dog.clipLoop)
                    animator.applyAnimation(curIdx, curTime)

                    val prevName = dog.prevClipName
                    if (!prevName.isNullOrBlank() && dog.crossFadeAlpha < 0.999f) {
                        val prevIdx = resolveClipIndex(loaded, prevName)
                        if (prevIdx >= 0 && prevIdx != curIdx) {
                            val prevDur = loaded.clipDurations.getOrElse(prevIdx) { 1f }
                            val prevTime = normalizeClipTime(dog.prevClipTimeSec, prevDur, true)
                            animator.applyCrossFade(
                                prevIdx,
                                prevTime,
                                dog.crossFadeAlpha.coerceIn(0f, 1f)
                            )
                        }
                    }
                    animator.updateBoneMatrices()
                }
            }

            // Place grounded contact shadow disc beneath dog
            if (dog.shadowAlpha > 0.02f && dog.shadowScale > 0.01f && shadowIndex < MAX_SHADOW_SLOTS) {
                val discRadius = (dog.shadowScale * dog.scale).coerceIn(0.08f, 2.4f)
                placeContactShadow(
                    slotIndex = shadowIndex++,
                    wx = dog.worldX,
                    wy = floorWorldY + SHADOW_Y_EPSILON,
                    wz = dog.worldZ,
                    scaleX = discRadius * 1.15f,
                    scaleZ = discRadius * 0.85f,
                    yawDeg = dog.yawDeg,
                    alpha = dog.shadowAlpha
                )
            }
        }

        // Hide dogs not visible this frame and evict LRU beyond MAX_CACHED_DOGS
        for (entry in dogCache.values) {
            if (entry.breedId !in activeDogIdsScratch && entry.inScene) {
                scn.removeEntities(entry.asset.entities)
                entry.inScene = false
            }
        }
        evictExcessDogsIfNeeded(scn)

        // 2. Update visible props (free world, jaw bone-attached, or two-dog tug-of-war spanning)
        for (i in props.indices) {
            val prop = props[i]
            if (!prop.visible || prop.assetFile.isBlank()) continue
            activePropIdsScratch.add(prop.id)

            val loaded = getOrLoadPropAsset(prop.id, prop.assetFile) ?: continue
            if (!loaded.inScene) {
                scn.addEntities(loaded.asset.entities)
                loaded.inScene = true
            }

            var resolvedWorldX = prop.worldX
            var resolvedWorldZ = prop.worldZ

            val spanFrom = prop.spanFromDogId?.takeIf { it.isNotBlank() }
            val spanTo = prop.spanToDogId?.takeIf { it.isNotBlank() }
            val attachDog = prop.attachToDogId?.takeIf { it.isNotBlank() }
            val attachBone = prop.attachBoneName?.takeIf { it.isNotBlank() }

            val placed = when {
                spanFrom != null && spanTo != null -> {
                    placeSpanningProp(loaded, prop, spanFrom, spanTo, tm)?.let { mid ->
                        resolvedWorldX = mid[0]
                        resolvedWorldZ = mid[2]
                        true
                    } ?: false
                }
                attachDog != null && attachBone != null -> {
                    placeBoneAttachedProp(loaded, prop, attachDog, attachBone, tm)?.let { pos ->
                        resolvedWorldX = pos[0]
                        resolvedWorldZ = pos[2]
                        true
                    } ?: false
                }
                else -> false
            }

            if (!placed) {
                buildTrsMatrix(
                    out = scratchMatA,
                    tx = prop.worldX,
                    ty = prop.worldY,
                    tz = prop.worldZ,
                    yawDeg = prop.yawDeg,
                    pitchDeg = prop.pitchDeg,
                    rollDeg = prop.rollDeg,
                    sx = prop.scaleX,
                    sy = prop.scaleY,
                    sz = prop.scaleZ
                )
                val rootInst = tm.getInstance(loaded.asset.root)
                if (rootInst != 0) {
                    tm.setTransform(rootInst, scratchMatA)
                }
            }

            // Drive animated props (e.g., prop_butterfly.glb "flap" clip)
            val propAnimator = loaded.asset.instance.animator
            if (propAnimator.animationCount > 0) {
                val dur = loaded.animDuration
                val t = if (dur > 0.001f) {
                    ((prop.animTimeSec % dur) + dur) % dur
                } else {
                    prop.animTimeSec.coerceAtLeast(0f)
                }
                propAnimator.applyAnimation(0, t)
                propAnimator.updateBoneMatrices()
            }

            // Grounded contact shadow disc beneath visible prop
            if (prop.shadowAlpha > 0.02f && prop.shadowScale > 0.01f && shadowIndex < MAX_SHADOW_SLOTS) {
                val sx = (prop.shadowScale * prop.scaleX).coerceIn(0.06f, 2.0f)
                val sz = (prop.shadowScale * prop.scaleZ).coerceIn(0.06f, 2.0f)
                placeContactShadow(
                    slotIndex = shadowIndex++,
                    wx = resolvedWorldX,
                    wy = floorWorldY + SHADOW_Y_EPSILON,
                    wz = resolvedWorldZ,
                    scaleX = sx,
                    scaleZ = sz,
                    yawDeg = prop.yawDeg,
                    alpha = prop.shadowAlpha
                )
            }
        }

        // Hide inactive props
        for (entry in propCache.values) {
            if (entry.propId !in activePropIdsScratch && entry.inScene) {
                scn.removeEntities(entry.asset.entities)
                entry.inScene = false
            }
        }

        // Hide unused contact shadow discs
        for (idx in shadowIndex until shadowPool.size) {
            val slot = shadowPool[idx]
            if (slot.inScene) {
                scn.removeEntities(slot.asset.entities)
                slot.inScene = false
            }
        }
    }

    override fun getProjectedBone(dogBreedId: String, boneName: String): ProjectedBonePoint {
        if (!isInitialized || isDestroyed || dogBreedId.isBlank() || boneName.isBlank()) {
            return INVALID_BONE_POINT
        }
        val eng = engine ?: return INVALID_BONE_POINT
        val loaded = dogCache[dogBreedId] ?: return INVALID_BONE_POINT
        if (!loaded.inScene) return INVALID_BONE_POINT

        val entity = resolveBoneEntity(loaded, boneName)
        if (entity == 0) return INVALID_BONE_POINT

        val tm = eng.transformManager
        val inst = tm.getInstance(entity)
        if (inst == 0) return INVALID_BONE_POINT

        tm.getWorldTransform(inst, scratchBoneMatA)
        val wx = scratchBoneMatA[12]
        val wy = scratchBoneMatA[13]
        val wz = scratchBoneMatA[14]
        val screen = worldToScreen(wx, wy, wz)
        val ok = screen.size >= 2 && screen[0].isFinite() && screen[1].isFinite()
        return if (ok) {
            ProjectedBonePoint(
                screenX = screen[0],
                screenY = screen[1],
                worldX = wx,
                worldY = wy,
                worldZ = wz,
                valid = true
            )
        } else {
            INVALID_BONE_POINT
        }
    }

    override fun screenToWorldFloor(screenX: Float, screenY: Float): FloatArray {
        val w = viewportWidth.coerceAtLeast(1).toDouble()
        val h = viewportHeight.coerceAtLeast(1).toDouble()
        val ndcX = (screenX.toDouble() / w) * 2.0 - 1.0
        val ndcY = 1.0 - (screenY.toDouble() / h) * 2.0

        if (matricesValid) {
            // Unproject two strictly finite NDC depths (works identically for Reverse-Z and standard-Z)
            val p1 = unprojectClipPoint(invVpDouble, ndcX, ndcY, 0.5)
            val p2 = unprojectClipPoint(invVpDouble, ndcX, ndcY, 0.25)
            if (p1 != null && p2 != null) {
                val dz = p2[2] - p1[2]
                if (abs(dz) > 1e-8) {
                    val t = (0.0 - p1[2]) / dz
                    val wx = (p1[0] + t * (p2[0] - p1[0])).toFloat()
                    val wy = (p1[1] + t * (p2[1] - p1[1])).toFloat()
                    if (wx.isFinite() && wy.isFinite()) {
                        return floatArrayOf(wx, wy, 0f)
                    }
                }
            }
        }

        // Exact analytical fallback on Z = 0 stage plane
        val halfH = CAMERA_Z * tan(Math.toRadians(CAMERA_FOV_DEG * 0.5))
        val halfW = halfH * (w / h)
        val wx = (ndcX * halfW).toFloat()
        val wy = (cameraY + ndcY * halfH).toFloat()
        return floatArrayOf(wx, wy, 0f)
    }

    override fun worldToScreen(wx: Float, wy: Float, wz: Float): FloatArray {
        val w = viewportWidth.coerceAtLeast(1).toDouble()
        val h = viewportHeight.coerceAtLeast(1).toDouble()

        if (matricesValid) {
            val x = wx.toDouble()
            val y = wy.toDouble()
            val z = wz.toDouble()
            val cx = vpDouble[0] * x + vpDouble[4] * y + vpDouble[8] * z + vpDouble[12]
            val cy = vpDouble[1] * x + vpDouble[5] * y + vpDouble[9] * z + vpDouble[13]
            val cw = vpDouble[3] * x + vpDouble[7] * y + vpDouble[11] * z + vpDouble[15]
            if (abs(cw) > 1e-6) {
                val ndcX = cx / cw
                val ndcY = cy / cw
                val sx = ((ndcX * 0.5 + 0.5) * w).toFloat()
                val sy = ((0.5 - ndcY * 0.5) * h).toFloat()
                if (sx.isFinite() && sy.isFinite()) {
                    return floatArrayOf(sx, sy)
                }
            }
        }

        val depth = (CAMERA_Z - wz.toDouble()).coerceAtLeast(0.05)
        val halfH = depth * tan(Math.toRadians(CAMERA_FOV_DEG * 0.5))
        val halfW = halfH * (w / h)
        val ndcX = wx.toDouble() / halfW
        val ndcY = (wy.toDouble() - cameraY) / halfH
        return floatArrayOf(
            ((ndcX * 0.5 + 0.5) * w).toFloat(),
            ((0.5 - ndcY * 0.5) * h).toFloat()
        )
    }

    override fun getScreenWorldHalfWidth(): Float = screenWorldHalfWidth

    override fun setActive(active: Boolean) {
        if (isDestroyed) return
        val wasActive = isActive
        isActive = active
        if (wasActive != active) {
            onActiveStateChanged?.invoke(active)
        }
        if (wasActive && !active) {
            reclaimMemoryWhenInactive()
        }
    }

    /**
     * Renders a single Filament frame synchronized with the Choreographer VSync tick.
     */
    fun renderFrame(frameTimeNanos: Long) {
        if (!isInitialized || isDestroyed || !isActive) return
        val helper = uiHelper ?: return
        if (!helper.isReadyToRender) return
        val chain = swapChain ?: return
        val rend = renderer ?: return
        val v = view ?: return

        runCatching {
            if (rend.beginFrame(chain, frameTimeNanos)) {
                rend.render(v)
                rend.endFrame()
            }
        }.onFailure { err ->
            Log.w(TAG, "Filament renderFrame error", err)
        }
    }

    fun reclaimMemoryWhenInactive() {
        val eng = engine ?: return
        val rend = renderer ?: return
        if (!isInitialized || isDestroyed) return
        runCatching {
            eng.flushAndWait()
            rend.skipFrame(0L)
            eng.flushAndWait()
        }.onFailure { err ->
            Log.w(TAG, "Filament memory reclaim warning", err)
        }
    }

    fun destroy() {
        if (isDestroyed) return
        isDestroyed = true
        isActive = false
        isInitialized = false

        runCatching { uiHelper?.detach() }
        uiHelper = null

        val eng = engine
        val scn = scene
        val loader = assetLoader

        if (eng != null) {
            runCatching { eng.flushAndWait() }

            for (entry in dogCache.values) {
                runCatching {
                    if (entry.inScene) scn?.removeEntities(entry.asset.entities)
                    loader?.destroyAsset(entry.asset)
                }
            }
            dogCache.clear()

            for (entry in propCache.values) {
                runCatching {
                    if (entry.inScene) scn?.removeEntities(entry.asset.entities)
                    loader?.destroyAsset(entry.asset)
                }
            }
            propCache.clear()

            for (slot in shadowPool) {
                runCatching {
                    if (slot.inScene) scn?.removeEntities(slot.asset.entities)
                    loader?.destroyAsset(slot.asset)
                }
            }
            shadowPool.clear()

            runCatching { resourceLoader?.destroy() }
            resourceLoader = null

            runCatching { loader?.destroy() }
            assetLoader = null

            runCatching {
                ubershaderProvider?.destroyMaterials()
                ubershaderProvider?.destroy()
            }
            ubershaderProvider = null

            if (keyLightEntity != 0) {
                runCatching {
                    scn?.removeEntities(intArrayOf(keyLightEntity))
                    eng.destroyEntity(keyLightEntity)
                    EntityManager.get().destroy(keyLightEntity)
                }
                keyLightEntity = 0
            }
            if (rimLightEntity != 0) {
                runCatching {
                    scn?.removeEntities(intArrayOf(rimLightEntity))
                    eng.destroyEntity(rimLightEntity)
                    EntityManager.get().destroy(rimLightEntity)
                }
                rimLightEntity = 0
            }

            indirectLight?.let { ibl ->
                runCatching {
                    scn?.indirectLight = null
                    eng.destroyIndirectLight(ibl)
                }
            }
            indirectLight = null

            iblReflectionTexture?.let { tex ->
                runCatching { eng.destroyTexture(tex) }
            }
            iblReflectionTexture = null

            colorGrading?.let { cg ->
                runCatching {
                    view?.colorGrading = null
                    eng.destroyColorGrading(cg)
                }
            }
            colorGrading = null

            swapChain?.let { sc ->
                runCatching { eng.destroySwapChain(sc) }
            }
            swapChain = null

            view?.let { v -> runCatching { eng.destroyView(v) } }
            view = null

            scn?.let { s -> runCatching { eng.destroyScene(s) } }
            scene = null

            renderer?.let { r -> runCatching { eng.destroyRenderer(r) } }
            renderer = null

            if (cameraEntity != 0) {
                runCatching {
                    eng.destroyCameraComponent(cameraEntity)
                    EntityManager.get().destroy(cameraEntity)
                }
                cameraEntity = 0
            }
            camera = null

            runCatching { eng.destroy() }
            engine = null
        }
    }

    // ---- PROP ATTACHMENT & SPANNING HELPERS ----

    private fun placeBoneAttachedProp(
        loadedProp: LoadedPropAsset,
        prop: Prop3DState,
        dogBreedId: String,
        boneName: String,
        tm: com.google.android.filament.TransformManager
    ): FloatArray? {
        val loadedDog = dogCache[dogBreedId] ?: return null
        if (!loadedDog.inScene) return null
        val boneEntity = resolveBoneEntity(loadedDog, boneName)
        if (boneEntity == 0) return null
        val boneInst = tm.getInstance(boneEntity)
        if (boneInst == 0) return null

        tm.getWorldTransform(boneInst, scratchBoneMatA)

        buildTrsMatrix(
            out = scratchMatB,
            tx = prop.localOffsetX,
            ty = prop.localOffsetY,
            tz = prop.localOffsetZ,
            yawDeg = prop.yawDeg,
            pitchDeg = prop.pitchDeg,
            rollDeg = prop.rollDeg,
            sx = prop.scaleX,
            sy = prop.scaleY,
            sz = prop.scaleZ
        )
        Matrix.multiplyMM(scratchMatC, 0, scratchBoneMatA, 0, scratchMatB, 0)

        val propRootInst = tm.getInstance(loadedProp.asset.root)
        if (propRootInst != 0) {
            tm.setTransform(propRootInst, scratchMatC)
        }
        return floatArrayOf(scratchMatC[12], scratchMatC[13], scratchMatC[14])
    }

    private fun placeSpanningProp(
        loadedProp: LoadedPropAsset,
        prop: Prop3DState,
        fromDogId: String,
        toDogId: String,
        tm: com.google.android.filament.TransformManager
    ): FloatArray? {
        val dogA = dogCache[fromDogId] ?: return null
        val dogB = dogCache[toDogId] ?: return null
        if (!dogA.inScene || !dogB.inScene) return null

        val entA = resolveBoneEntity(dogA, BONE_BITE_ANCHOR)
        val entB = resolveBoneEntity(dogB, BONE_BITE_ANCHOR)
        if (entA == 0 || entB == 0) return null

        val instA = tm.getInstance(entA)
        val instB = tm.getInstance(entB)
        if (instA == 0 || instB == 0) return null

        tm.getWorldTransform(instA, scratchBoneMatA)
        tm.getWorldTransform(instB, scratchBoneMatB)

        val ax = scratchBoneMatA[12]
        val ay = scratchBoneMatA[13]
        val az = scratchBoneMatA[14]
        val bx = scratchBoneMatB[12]
        val by = scratchBoneMatB[13]
        val bz = scratchBoneMatB[14]

        val mx = (ax + bx) * 0.5f
        val my = (ay + by) * 0.5f
        val mz = (az + bz) * 0.5f

        var dx = bx - ax
        var dy = by - ay
        var dz = bz - az
        val dist = sqrt(dx * dx + dy * dy + dz * dz)
        if (dist < 1e-4f) {
            dx = 1f
            dy = 0f
            dz = 0f
        } else {
            dx /= dist
            dy /= dist
            dz /= dist
        }

        // Build right-handed orthonormal basis with +X pointing from dogA jaw to dogB jaw
        var upX = 0f
        var upY = 1f
        var upZ = 0f
        if (abs(dy) > 0.95f) {
            upY = 0f
            upZ = 1f
        }

        // Z = normalize(X cross up)
        var zx = dy * upZ - dz * upY
        var zy = dz * upX - dx * upZ
        var zz = dx * upY - dy * upX
        val zLen = sqrt(zx * zx + zy * zy + zz * zz).coerceAtLeast(1e-5f)
        zx /= zLen
        zy /= zLen
        zz /= zLen

        // Y = Z cross X
        val yx = zy * dz - zz * dy
        val yy = zz * dx - zx * dz
        val yz = zx * dy - zy * dx

        val ropeScaleX = (dist / ROPE_REST_LENGTH_METERS).coerceIn(0.65f, 1.45f)
        val ropeScaleY = prop.scaleY.coerceIn(0.4f, 2.0f)
        val ropeScaleZ = prop.scaleZ.coerceIn(0.4f, 2.0f)

        // Column-major 4x4: [ X*sx, Y*sy, Z*sz, M ]
        scratchMatA[0] = dx * ropeScaleX
        scratchMatA[1] = dy * ropeScaleX
        scratchMatA[2] = dz * ropeScaleX
        scratchMatA[3] = 0f

        scratchMatA[4] = yx * ropeScaleY
        scratchMatA[5] = yy * ropeScaleY
        scratchMatA[6] = yz * ropeScaleY
        scratchMatA[7] = 0f

        scratchMatA[8] = zx * ropeScaleZ
        scratchMatA[9] = zy * ropeScaleZ
        scratchMatA[10] = zz * ropeScaleZ
        scratchMatA[11] = 0f

        scratchMatA[12] = mx
        scratchMatA[13] = my
        scratchMatA[14] = mz
        scratchMatA[15] = 1f

        val propRootInst = tm.getInstance(loadedProp.asset.root)
        if (propRootInst != 0) {
            tm.setTransform(propRootInst, scratchMatA)
        }
        return floatArrayOf(mx, my, mz)
    }

    private fun placeContactShadow(
        slotIndex: Int,
        wx: Float,
        wy: Float,
        wz: Float,
        scaleX: Float,
        scaleZ: Float,
        yawDeg: Float,
        alpha: Float
    ) {
        val eng = engine ?: return
        val scn = scene ?: return
        val slot = getOrCreateShadowSlot(slotIndex) ?: return

        if (!slot.inScene) {
            scn.addEntities(slot.asset.entities)
            slot.inScene = true
        }

        buildTrsMatrix(
            out = scratchMatA,
            tx = wx,
            ty = wy,
            tz = wz,
            yawDeg = yawDeg,
            pitchDeg = 0f,
            rollDeg = 0f,
            sx = scaleX,
            sy = 1f,
            sz = scaleZ
        )
        val tm = eng.transformManager
        val rootInst = tm.getInstance(slot.asset.root)
        if (rootInst != 0) {
            tm.setTransform(rootInst, scratchMatA)
        }

        val clampedAlpha = alpha.coerceIn(0f, 1f)
        runCatching {
            val materials = slot.asset.instance.materialInstances
            for (m in materials.indices) {
                materials[m].setParameter(
                    "baseColorFactor",
                    Colors.RgbaType.LINEAR,
                    1.0f,
                    1.0f,
                    1.0f,
                    clampedAlpha
                )
            }
        }
    }

    // ---- LAZY GLB LOADING & LRU ASSET CACHE ----

    private fun getOrLoadDogAsset(breedId: String): LoadedDogAsset? {
        dogCache[breedId]?.let { return it }

        val assetFile = "dog_$breedId.glb"
        val assetPath = "$MODELS_ASSET_DIR/$assetFile"
        if (assetPath in missingAssets) return null

        val asset = loadGlbAsset(assetPath) ?: return null
        val animator = asset.instance.animator
        val count = animator.animationCount
        val byName = HashMap<String, Int>(count * 2)
        val byLower = HashMap<String, Int>(count * 2)
        val durations = FloatArray(count)

        for (i in 0 until count) {
            val name = animator.getAnimationName(i)
            byName[name] = i
            byLower[name.lowercase()] = i
            durations[i] = animator.getAnimationDuration(i)
        }

        // Pre-cache standard @Entity int handles (never cache @EntityInstance int!)
        val boneEntities = HashMap<String, Int>(8)
        for (boneName in PRECACHE_BONE_NAMES) {
            val ent = asset.getFirstEntityByName(boneName)
            if (ent != 0) {
                boneEntities[boneName] = ent
            }
        }

        val loaded = LoadedDogAsset(
            breedId = breedId,
            asset = asset,
            clipIndexByName = byName,
            clipIndexByLower = byLower,
            clipDurations = durations,
            boneEntities = boneEntities,
            inScene = false,
            lastUsedFrame = frameCounter
        )
        dogCache[breedId] = loaded
        return loaded
    }

    private fun evictExcessDogsIfNeeded(scn: Scene) {
        if (dogCache.size <= MAX_CACHED_DOGS) return
        val loader = assetLoader ?: return
        val iter = dogCache.entries.iterator()
        while (dogCache.size > MAX_CACHED_DOGS && iter.hasNext()) {
            val entry = iter.next().value
            if (entry.breedId !in activeDogIdsScratch && !entry.inScene) {
                runCatching { loader.destroyAsset(entry.asset) }
                iter.remove()
            }
        }
    }

    private fun getOrLoadPropAsset(propId: String, assetFile: String): LoadedPropAsset? {
        propCache[propId]?.let { existing ->
            if (existing.assetFile == assetFile) return existing
        }
        val cleanFile = assetFile.removePrefix("$MODELS_ASSET_DIR/")
        val assetPath = "$MODELS_ASSET_DIR/$cleanFile"
        if (assetPath in missingAssets) return null

        val asset = loadGlbAsset(assetPath) ?: return null
        val animator = asset.instance.animator
        val dur = if (animator.animationCount > 0) animator.getAnimationDuration(0) else 0f

        val loaded = LoadedPropAsset(
            propId = propId,
            assetFile = assetFile,
            asset = asset,
            animDuration = dur,
            inScene = false
        )
        propCache[propId] = loaded
        return loaded
    }

    private fun getOrCreateShadowSlot(index: Int): ContactShadowSlot? {
        if (index < shadowPool.size) return shadowPool[index]
        if (index >= MAX_SHADOW_SLOTS) return null

        val assetPath = "$MODELS_ASSET_DIR/$CONTACT_SHADOW_ASSET"
        if (assetPath in missingAssets) return null

        val eng = engine ?: return null
        val rm = eng.renderableManager

        while (shadowPool.size <= index) {
            val asset = loadGlbAsset(assetPath) ?: return null
            // Contact shadow discs never cast or receive shadows
            val renderables = asset.renderableEntities
            for (r in renderables.indices) {
                val ri = rm.getInstance(renderables[r])
                if (ri != 0) {
                    rm.setCastShadows(ri, false)
                    rm.setReceiveShadows(ri, false)
                }
            }
            shadowPool.add(ContactShadowSlot(asset = asset, inScene = false))
        }
        return shadowPool[index]
    }

    private fun loadGlbAsset(assetPath: String): FilamentAsset? {
        val loader = assetLoader ?: return null
        val resLoader = resourceLoader ?: return null

        val buffer = readAssetToDirectByteBuffer(assetPath)
        if (buffer == null) {
            missingAssets.add(assetPath)
            return null
        }

        return runCatching {
            val asset = loader.createAsset(buffer) ?: return null
            resLoader.loadResources(asset)
            asset.releaseSourceData()
            asset
        }.onFailure { err ->
            Log.w(TAG, "Failed loading GLB $assetPath", err)
            missingAssets.add(assetPath)
        }.getOrNull()
    }

    private fun readAssetToDirectByteBuffer(assetPath: String): ByteBuffer? {
        return runCatching {
            context.assets.open(assetPath).use { stream ->
                val bytes = stream.readBytes()
                ByteBuffer.allocateDirect(bytes.size)
                    .order(ByteOrder.nativeOrder())
                    .apply {
                        put(bytes)
                        rewind()
                    }
            }
        }.getOrNull()
    }

    private fun resolveBoneEntity(loaded: LoadedDogAsset, boneName: String): Int {
        loaded.boneEntities[boneName]?.let { return it }
        val found = loaded.asset.getFirstEntityByName(boneName)
        loaded.boneEntities[boneName] = found
        return found
    }

    private fun resolveClipIndex(loaded: LoadedDogAsset, clipName: String): Int {
        if (loaded.clipDurations.isEmpty()) return -1
        loaded.clipIndexByName[clipName]?.let { return it }
        val lower = clipName.lowercase()
        loaded.clipIndexByLower[lower]?.let { return it }
        // Fallback: substring match or clip 0 (idle) so a dog never T-poses
        for ((k, idx) in loaded.clipIndexByLower) {
            if (k.contains(lower) || lower.contains(k)) return idx
        }
        return loaded.clipIndexByLower["idle"] ?: 0
    }

    private fun normalizeClipTime(timeSec: Float, duration: Float, loop: Boolean): Float {
        if (duration <= 0.0001f) return 0f
        return if (loop) {
            ((timeSec % duration) + duration) % duration
        } else {
            timeSec.coerceIn(0f, duration)
        }
    }

    // ---- MATH UTILITIES ----

    private fun buildTrsMatrix(
        out: FloatArray,
        tx: Float,
        ty: Float,
        tz: Float,
        yawDeg: Float,
        pitchDeg: Float,
        rollDeg: Float,
        sx: Float,
        sy: Float,
        sz: Float
    ) {
        val yaw = Math.toRadians(yawDeg.toDouble())
        val pitch = Math.toRadians(pitchDeg.toDouble())
        val roll = Math.toRadians(rollDeg.toDouble())

        val cy = cos(yaw).toFloat()
        val syR = sin(yaw).toFloat()
        val cp = cos(pitch).toFloat()
        val sp = sin(pitch).toFloat()
        val cr = cos(roll).toFloat()
        val sr = sin(roll).toFloat()

        // Intrinsic Y (yaw) -> X (pitch) -> Z (roll) rotation matrix R = Ry * Rx * Rz
        val r00 = cy * cr + syR * sp * sr
        val r01 = -cy * sr + syR * sp * cr
        val r02 = syR * cp

        val r10 = cp * sr
        val r11 = cp * cr
        val r12 = -sp

        val r20 = -syR * cr + cy * sp * sr
        val r21 = syR * sr + cy * sp * cr
        val r22 = cy * cp

        // Column-major T * R * S
        out[0] = r00 * sx
        out[1] = r10 * sx
        out[2] = r20 * sx
        out[3] = 0f

        out[4] = r01 * sy
        out[5] = r11 * sy
        out[6] = r21 * sy
        out[7] = 0f

        out[8] = r02 * sz
        out[9] = r12 * sz
        out[10] = r22 * sz
        out[11] = 0f

        out[12] = tx
        out[13] = ty
        out[14] = tz
        out[15] = 1f
    }

    private fun unprojectClipPoint(
        invVp: DoubleArray,
        ndcX: Double,
        ndcY: Double,
        ndcZ: Double
    ): DoubleArray? {
        val wx = invVp[0] * ndcX + invVp[4] * ndcY + invVp[8] * ndcZ + invVp[12]
        val wy = invVp[1] * ndcX + invVp[5] * ndcY + invVp[9] * ndcZ + invVp[13]
        val wz = invVp[2] * ndcX + invVp[6] * ndcY + invVp[10] * ndcZ + invVp[14]
        val ww = invVp[3] * ndcX + invVp[7] * ndcY + invVp[11] * ndcZ + invVp[15]
        if (abs(ww) < 1e-10) return null
        return doubleArrayOf(wx / ww, wy / ww, wz / ww)
    }

    private fun multiplyMat4Double(out: DoubleArray, a: DoubleArray, b: DoubleArray) {
        for (col in 0 until 4) {
            val c4 = col * 4
            val b0 = b[c4]
            val b1 = b[c4 + 1]
            val b2 = b[c4 + 2]
            val b3 = b[c4 + 3]
            for (row in 0 until 4) {
                out[c4 + row] =
                    a[row] * b0 +
                    a[4 + row] * b1 +
                    a[8 + row] * b2 +
                    a[12 + row] * b3
            }
        }
    }

    private fun invertMat4Double(out: DoubleArray, m: DoubleArray): Boolean {
        val inv = DoubleArray(16)
        inv[0] = m[5] * m[10] * m[15] - m[5] * m[11] * m[14] - m[9] * m[6] * m[15] +
            m[9] * m[7] * m[14] + m[13] * m[6] * m[11] - m[13] * m[7] * m[10]
        inv[4] = -m[4] * m[10] * m[15] + m[4] * m[11] * m[14] + m[8] * m[6] * m[15] -
            m[8] * m[7] * m[14] - m[12] * m[6] * m[11] + m[12] * m[7] * m[10]
        inv[8] = m[4] * m[9] * m[15] - m[4] * m[11] * m[13] - m[8] * m[5] * m[15] +
            m[8] * m[7] * m[13] + m[12] * m[5] * m[11] - m[12] * m[7] * m[9]
        inv[12] = -m[4] * m[9] * m[14] + m[4] * m[10] * m[13] + m[8] * m[5] * m[14] -
            m[8] * m[6] * m[13] - m[12] * m[5] * m[10] + m[12] * m[6] * m[9]

        inv[1] = -m[1] * m[10] * m[15] + m[1] * m[11] * m[14] + m[9] * m[2] * m[15] -
            m[9] * m[3] * m[14] - m[13] * m[2] * m[11] + m[13] * m[3] * m[10]
        inv[5] = m[0] * m[10] * m[15] - m[0] * m[11] * m[14] - m[8] * m[2] * m[15] +
            m[8] * m[3] * m[14] + m[12] * m[2] * m[11] - m[12] * m[3] * m[10]
        inv[9] = -m[0] * m[9] * m[15] + m[0] * m[11] * m[13] + m[8] * m[1] * m[15] -
            m[8] * m[3] * m[13] - m[12] * m[1] * m[11] + m[12] * m[3] * m[9]
        inv[13] = m[0] * m[9] * m[14] - m[0] * m[10] * m[13] - m[8] * m[1] * m[14] +
            m[8] * m[2] * m[13] + m[12] * m[1] * m[10] - m[12] * m[2] * m[9]

        inv[2] = m[1] * m[6] * m[15] - m[1] * m[7] * m[14] - m[5] * m[2] * m[15] +
            m[5] * m[3] * m[14] + m[13] * m[2] * m[7] - m[13] * m[3] * m[6]
        inv[6] = -m[0] * m[6] * m[15] + m[0] * m[7] * m[14] + m[4] * m[2] * m[15] -
            m[4] * m[3] * m[14] - m[12] * m[2] * m[7] + m[12] * m[3] * m[6]
        inv[10] = m[0] * m[5] * m[15] - m[0] * m[7] * m[13] - m[4] * m[1] * m[15] +
            m[4] * m[3] * m[13] + m[12] * m[1] * m[7] - m[12] * m[3] * m[5]
        inv[14] = -m[0] * m[5] * m[14] + m[0] * m[6] * m[13] + m[4] * m[1] * m[14] -
            m[4] * m[2] * m[13] - m[12] * m[1] * m[6] + m[12] * m[2] * m[5]

        inv[3] = -m[1] * m[6] * m[11] + m[1] * m[7] * m[10] + m[5] * m[2] * m[11] -
            m[5] * m[3] * m[10] - m[9] * m[2] * m[7] + m[9] * m[3] * m[6]
        inv[7] = m[0] * m[6] * m[11] - m[0] * m[7] * m[10] - m[4] * m[2] * m[11] +
            m[4] * m[3] * m[10] + m[8] * m[2] * m[7] - m[8] * m[3] * m[6]
        inv[11] = -m[0] * m[5] * m[11] + m[0] * m[7] * m[9] + m[4] * m[1] * m[11] -
            m[4] * m[3] * m[9] - m[8] * m[1] * m[7] + m[8] * m[3] * m[5]
        inv[15] = m[0] * m[5] * m[10] - m[0] * m[6] * m[9] - m[4] * m[1] * m[10] +
            m[4] * m[2] * m[9] + m[8] * m[1] * m[6] - m[8] * m[2] * m[5]

        val det = m[0] * inv[0] + m[1] * inv[4] + m[2] * inv[8] + m[3] * inv[12]
        if (abs(det) < 1e-12) return false
        val invDet = 1.0 / det
        for (i in 0 until 16) {
            out[i] = inv[i] * invDet
        }
        return true
    }

    private fun accumulateSh(
        sh: DoubleArray,
        x: Double,
        y: Double,
        z: Double,
        rW: Double,
        gW: Double,
        bW: Double
    ) {
        val b0 = 0.28209479177387814
        val b1 = -0.4886025119029199 * y
        val b2 = 0.4886025119029199 * z
        val b3 = -0.4886025119029199 * x
        val b4 = 1.0925484305920792 * x * y
        val b5 = -1.0925484305920792 * y * z
        val b6 = 0.31539156525252005 * (3.0 * z * z - 1.0)
        val b7 = -1.0925484305920792 * x * z
        val b8 = 0.5462742152960396 * (x * x - y * y)

        val basis = doubleArrayOf(b0, b1, b2, b3, b4, b5, b6, b7, b8)
        for (k in 0 until 9) {
            val w = basis[k]
            sh[k * 3 + 0] += rW * w
            sh[k * 3 + 1] += gW * w
            sh[k * 3 + 2] += bW * w
        }
    }

    private fun floatToHalfBits(value: Float): Short {
        val bits = java.lang.Float.floatToIntBits(value)
        val sign = (bits ushr 16) and 0x8000
        var exp = ((bits ushr 23) and 0xFF) - 127 + 15
        var mant = bits and 0x007FFFFF

        return when {
            exp <= 0 -> {
                if (exp < -10) {
                    sign.toShort()
                } else {
                    mant = (mant or 0x00800000) ushr (1 - exp)
                    (sign or ((mant + 0x00001000) ushr 13)).toShort()
                }
            }
            exp >= 31 -> (sign or 0x7BFF).toShort() // Clamp to max finite half (65504)
            else -> (sign or (exp shl 10) or ((mant + 0x00001000) ushr 13)).toShort()
        }
    }

    companion object {
        private const val TAG = "DogPackFilamentEngine"
        private const val MODELS_ASSET_DIR = "models"
        private const val CONTACT_SHADOW_ASSET = "contact_shadow_disc.glb"
        private const val BONE_BITE_ANCHOR = "BiteAnchor"

        private const val CAMERA_FOV_DEG = 34.0
        private const val CAMERA_NEAR = 0.15
        private const val CAMERA_FAR = 25.0
        private const val CAMERA_Z = 4.6

        private const val IBL_EQUIRECT_WIDTH = 64
        private const val IBL_EQUIRECT_HEIGHT = 32
        private const val MAX_CACHED_DOGS = 4
        private const val MAX_SHADOW_SLOTS = 12
        private const val SHADOW_Y_EPSILON = 0.002f
        private const val ROPE_REST_LENGTH_METERS = 0.42f

        private val PRECACHE_BONE_NAMES = arrayOf(
            "BiteAnchor",
            "PeeAnchor",
            "Head",
            "EyeL",
            "EyeR"
        )

        private val INVALID_BONE_POINT = ProjectedBonePoint(
            screenX = 0f,
            screenY = 0f,
            worldX = 0f,
            worldY = 0f,
            worldZ = 0f,
            valid = false
        )

        @Volatile
        private var nativeLibsInitialized = false

        @Synchronized
        fun ensureNativeLibsLoaded() {
            if (nativeLibsInitialized) return
            Filament.init()
            Gltfio.init()
            Utils.init()
            nativeLibsInitialized = true
        }
    }
}
