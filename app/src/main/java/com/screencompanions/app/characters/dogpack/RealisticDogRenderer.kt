package com.screencompanions.app.characters.dogpack

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import com.screencompanions.app.R
import com.screencompanions.app.state.CompanionRuntimeBus
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class DogBreed(
    val displayName: String,
    val targetWithersU: Float,
    val athleticism: Float
) {
    GREY_GREAT_DANE("Grey Great Dane", 1.12f, 0.92f),
    BLACK_GREAT_DANE("Black Great Dane", 1.08f, 0.92f),
    KANGAL("Kangal", 1.01f, 0.88f),
    BLACK_PIT_LAB("Black Pit/Lab", 0.85f, 1.04f),
    TRICOLOR_BORDER_COLLIE("Tri-color Border Collie", 0.81f, 1.12f),
    SMOOTH_CHOW("Smooth Chow", 0.76f, 0.84f);

    val isGiant: Boolean get() = targetWithersU >= 1.00f
}

enum class DogAction {
    IDLE,
    SIT,
    LIE_DOWN,
    SNIFF,
    PICKUP_TOY,
    WALK,
    RUN,
    JUMP,
    PLAY_BOW,
    DRAG_BED,
    SLEEP,
    DIG,
    CHEW_BONE,
    PEE,
    BARK,
    TUG_WAR,
    CARRY_TOY
}

enum class ToyType {
    TENNIS_BALL,
    ROPE_TUG,
    SQUEAKY_PLUSH
}

class DogToyProp {
    var active: Boolean = false
    var type: ToyType = ToyType.TENNIS_BALL
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var rotationDeg: Float = 0f
    var holderIdxA: Int = -1
    var holderIdxB: Int = -1
    var endAx: Float = 0f
    var endAy: Float = 0f
    var endBx: Float = 0f
    var endBy: Float = 0f
    var squeakFlash: Float = 0f
    var tugPullPhase: Float = 0f
    var idleTimer: Float = 0f
}

class DogBedProp {
    var x: Float = -200f
    var y: Float = 0f
    var targetX: Float = 0f
    var targetY: Float = 0f
    var active: Boolean = false
    var inPosition: Boolean = false
}

class DirtHoleProp {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var depth: Float = 0f
    var hasBone: Boolean = false
    var boneRemaining: Float = 1f
    var alpha: Float = 1f
    var idleTimer: Float = 0f
}

class PeeMarkProp(val slotIndex: Int) {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var size: Float = 0f
    var alpha: Float = 0f
}

class DirtClodParticle {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var size: Float = 4f
    var age: Float = 0f
    var maxAge: Float = 0.5f
}

class DogRenderState {
    var breed: DogBreed = DogBreed.GREY_GREAT_DANE
    var action: DogAction = DogAction.IDLE
    var x: Float = 0f
    var y: Float = 0f
    var groundY: Float = 0f
    var facing: Float = 1f
    var smoothVx: Float = 0f

    // Displacement-locked stride progression (eliminates ice-skating!)
    var strideDistPx: Float = 0f
    var walkFrameIdx: Int = 0
    var runFrameIdx: Int = 0

    // 15-frame SOLID OPAQUE turnaround state (ZERO alpha fade!)
    var turnProgress: Float = 1f
    var turnStartFacing: Float = 1f
    // Optional discrete turn8 glance slot (0 = profile, 1..7 = looking toward user, 100% solid!)
    var glanceTurnSlot: Int = 0

    // Organic life clocks & pose modulators
    var breathPhase: Float = 0f
    var sleepBreathPhase: Float = 0f
    var zzzPhase: Float = 0f
    var digPhase: Float = 0f
    var chewPhase: Float = 0f
    var blinkAmount: Float = 0f
    var barkPulse: Float = 0f
    var landSquash: Float = 0f
    var jumpAnticipation: Float = 0f
    var jumpVyNorm: Float = 0f
    var bodyPitchDeg: Float = 0f

    // Pee stream state (originates cleanly underneath the belly!)
    var peeStreamProgress: Float = 0f

    // Bed state
    var inBed: Boolean = false
    var bedReferenceX: Float = 0f
    var bedPulling: Boolean = false
    var bedPullPhase: Float = 0f
    var bedSettlePhase: Float = 1f

    // Toy & bone holding state
    var holdingToy: Boolean = false
    var heldToyType: ToyType = ToyType.TENNIS_BALL
    var hasBoneInMouth: Boolean = false
    var mouthWorldX: Float = 0f
    var mouthWorldY: Float = 0f

    // Depth lane passing & home-screen icon perching
    var depthLayer: Float = 0f
    var laneOffsetY: Float = 0f
    var onIconLedge: Boolean = false
}

private data class BreedPixarSpec(
    val targetWithersU: Float,
    val withersCellFrac: Float,
    val bodyWidthCellFrac: Float,
    val biteCellX: Float,
    val biteCellY: Float,
    val dragBiteCellX: Float,
    val dragBiteCellY: Float,
    val peeCellX: Float,
    val peeCellY: Float,
    val walkHeadDx: FloatArray,
    val walkHeadDy: FloatArray,
    val runHeadDx: FloatArray,
    val runHeadDy: FloatArray
)

private class BreedPixarPack(
    val walk: Bitmap,
    val run: Bitmap,
    val turn: Bitmap,
    val poses: Bitmap,
    val extra: Bitmap,
    val holdmask: Bitmap
) {
    fun isValid(): Boolean =
        !walk.isRecycled && !run.isRecycled && !turn.isRecycled &&
            !poses.isRecycled && !extra.isRecycled && !holdmask.isRecycled

    fun recycleAll() {
        if (!walk.isRecycled) walk.recycle()
        if (!run.isRecycled) run.recycle()
        if (!turn.isRecycled) turn.recycle()
        if (!poses.isRecycled) poses.recycle()
        if (!extra.isRecycled) extra.recycle()
        if (!holdmask.isRecycled) holdmask.recycle()
    }
}

/**
 * V3 Pixar-3D Multi-Frame Sprite-Sheet Renderer for the 6-Breed Dog Pack.
 * - True 8-frame walk + 8-frame rotary gallop cycles locked to ground displacement
 * - 15-frame 100% SOLID OPAQUE 3D turnarounds (zero alpha fade or ghosting)
 * - Unified real-world withers-height normalization across all 6 breeds & all poses
 * - Genuine 3D jaw-clamped toy holds + template-tracked running hold overlays
 * - Anatomically accurate under-belly pee stream + dedicated Sit, Lie, Sniff, Dig & Play-Bow poses
 */
class RealisticDogRenderer {

    private val matrix = Matrix()
    private val rect = RectF()
    private val srcRect = Rect()
    private val dstRect = RectF()
    private val boneSrcRect = Rect()
    private val boneDstRect = RectF()
    private val streamPath = Path()
    private val ropeMeshVerts = FloatArray((ROPE_MESH_COLS + 1) * 2 * 2)

    private val shadowGradient = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(0x96040810.toInt(), 0x42040810.toInt(), 0x00040810),
        floatArrayOf(0f, 0.56f, 1f),
        Shader.TileMode.CLAMP
    )
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = shadowGradient
    }
    private val propPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bonePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val barkWavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = 0xCCFFF6D6.toInt()
    }
    private val zzzPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }
    private val spritePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bgLanePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(
            ColorMatrix(
                floatArrayOf(
                    0.87f, 0f, 0f, 0f, -3f,
                    0f, 0.89f, 0f, 0f, -2f,
                    0f, 0f, 0.94f, 0f, 3f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }

    private val decodeOpts = BitmapFactory.Options().apply { inScaled = false }
    private val packCaches = arrayOfNulls<BreedPixarPack>(6)
    private val packUseTick = LongArray(6)
    private var packTickCounter = 0L

    private val walkResIds = intArrayOf(
        R.drawable.dog_grey_dane_walk,
        R.drawable.dog_black_dane_walk,
        R.drawable.dog_kangal_walk,
        R.drawable.dog_pit_lab_walk,
        R.drawable.dog_border_collie_walk,
        R.drawable.dog_chow_walk
    )
    private val runResIds = intArrayOf(
        R.drawable.dog_grey_dane_run,
        R.drawable.dog_black_dane_run,
        R.drawable.dog_kangal_run,
        R.drawable.dog_pit_lab_run,
        R.drawable.dog_border_collie_run,
        R.drawable.dog_chow_run
    )
    private val turnResIds = intArrayOf(
        R.drawable.dog_grey_dane_turn,
        R.drawable.dog_black_dane_turn,
        R.drawable.dog_kangal_turn,
        R.drawable.dog_pit_lab_turn,
        R.drawable.dog_border_collie_turn,
        R.drawable.dog_chow_turn
    )
    private val posesResIds = intArrayOf(
        R.drawable.dog_grey_dane_poses,
        R.drawable.dog_black_dane_poses,
        R.drawable.dog_kangal_poses,
        R.drawable.dog_pit_lab_poses,
        R.drawable.dog_border_collie_poses,
        R.drawable.dog_chow_poses
    )
    private val extraResIds = intArrayOf(
        R.drawable.dog_grey_dane_extra,
        R.drawable.dog_black_dane_extra,
        R.drawable.dog_kangal_extra,
        R.drawable.dog_pit_lab_extra,
        R.drawable.dog_border_collie_extra,
        R.drawable.dog_chow_extra
    )
    private val holdmaskResIds = intArrayOf(
        R.drawable.dog_grey_dane_holdmask,
        R.drawable.dog_black_dane_holdmask,
        R.drawable.dog_kangal_holdmask,
        R.drawable.dog_pit_lab_holdmask,
        R.drawable.dog_border_collie_holdmask,
        R.drawable.dog_chow_holdmask
    )

    // Measured pixel-exact per-breed calibration from V3 Pixar WebP packer (kotlin_v3_specs.json)
    private val specs = arrayOf(
        // 0: Grey Great Dane
        BreedPixarSpec(
            targetWithersU = 1.12f,
            withersCellFrac = 0.4777f,
            bodyWidthCellFrac = 0.7143f,
            biteCellX = 0.7922f,
            biteCellY = 0.3779f,
            dragBiteCellX = 0.8142f,
            dragBiteCellY = 0.7937f,
            peeCellX = 0.3929f,
            peeCellY = 0.6179f,
            walkHeadDx = floatArrayOf(0.0429f, 0.0429f, 0.0429f, 0.0464f, 0.0357f, 0.0357f, 0.0429f, 0.0429f),
            walkHeadDy = floatArrayOf(0.0071f, 0.0036f, 0.0143f, 0.0071f, 0.0036f, 0.0036f, 0.0214f, 0.0071f),
            runHeadDx = floatArrayOf(0.1143f, 0.1071f, 0.0786f, 0.1071f, 0.1143f, 0.1071f, 0.1071f, 0.1071f),
            runHeadDy = floatArrayOf(0.1214f, 0.1036f, 0.1321f, 0.1286f, 0.1143f, 0.0857f, 0.0929f, 0.1179f)
        ),
        // 1: Black Great Dane
        BreedPixarSpec(
            targetWithersU = 1.08f,
            withersCellFrac = 0.4751f,
            bodyWidthCellFrac = 0.6571f,
            biteCellX = 0.7690f,
            biteCellY = 0.3742f,
            dragBiteCellX = 0.7907f,
            dragBiteCellY = 0.7499f,
            peeCellX = 0.4000f,
            peeCellY = 0.5714f,
            walkHeadDx = floatArrayOf(0.0143f, 0.0179f, 0.0250f, 0.0214f, 0.0143f, 0.0143f, 0.0250f, 0.0214f),
            walkHeadDy = floatArrayOf(-0.0071f, 0.0000f, 0.0179f, 0.0143f, -0.0036f, 0.0000f, 0.0214f, 0.0143f),
            runHeadDx = floatArrayOf(0.1107f, 0.1357f, 0.1214f, 0.1357f, 0.1393f, 0.1321f, 0.1321f, 0.1107f),
            runHeadDy = floatArrayOf(0.0750f, 0.0536f, 0.1000f, 0.0714f, 0.0643f, 0.0500f, 0.0536f, 0.0679f)
        ),
        // 2: Kangal
        BreedPixarSpec(
            targetWithersU = 1.01f,
            withersCellFrac = 0.5174f,
            bodyWidthCellFrac = 0.7357f,
            biteCellX = 0.8009f,
            biteCellY = 0.4252f,
            dragBiteCellX = 0.8309f,
            dragBiteCellY = 0.7248f,
            peeCellX = 0.4357f,
            peeCellY = 0.6571f,
            walkHeadDx = floatArrayOf(0.1179f, 0.1143f, 0.1179f, 0.1179f, 0.1107f, 0.1107f, 0.1179f, 0.1143f),
            walkHeadDy = floatArrayOf(0.0107f, 0.0107f, 0.0143f, 0.0107f, 0.0107f, 0.0036f, 0.0107f, 0.0107f),
            runHeadDx = floatArrayOf(0.0964f, 0.0964f, 0.1179f, 0.1036f, 0.1071f, 0.0964f, 0.0929f, 0.1036f),
            runHeadDy = floatArrayOf(0.0857f, 0.0786f, 0.0857f, 0.0929f, 0.0893f, 0.0607f, 0.0464f, 0.0821f)
        ),
        // 3: Black Pit/Lab
        BreedPixarSpec(
            targetWithersU = 0.85f,
            withersCellFrac = 0.4775f,
            bodyWidthCellFrac = 0.7321f,
            biteCellX = 0.7954f,
            biteCellY = 0.4325f,
            dragBiteCellX = 0.8276f,
            dragBiteCellY = 0.7888f,
            peeCellX = 0.4036f,
            peeCellY = 0.6464f,
            walkHeadDx = floatArrayOf(0.0179f, 0.0214f, 0.0179f, 0.0071f, 0.0179f, 0.0179f, 0.0143f, 0.0107f),
            walkHeadDy = floatArrayOf(0.0143f, 0.0071f, 0.0143f, 0.0179f, 0.0071f, 0.0071f, 0.0107f, 0.0071f),
            runHeadDx = floatArrayOf(0.1143f, 0.1214f, 0.0857f, 0.1179f, 0.1179f, 0.1214f, 0.1179f, 0.1107f),
            runHeadDy = floatArrayOf(0.1107f, 0.1000f, 0.1286f, 0.1250f, 0.1179f, 0.0893f, 0.0857f, 0.1143f)
        ),
        // 4: Tri-Color Border Collie
        BreedPixarSpec(
            targetWithersU = 0.81f,
            withersCellFrac = 0.4763f,
            bodyWidthCellFrac = 0.7821f,
            biteCellX = 0.8258f,
            biteCellY = 0.4493f,
            dragBiteCellX = 0.8439f,
            dragBiteCellY = 0.7538f,
            peeCellX = 0.4536f,
            peeCellY = 0.6857f,
            walkHeadDx = floatArrayOf(0.0893f, 0.0893f, 0.0857f, 0.0786f, 0.0857f, 0.0857f, 0.0857f, 0.0821f),
            walkHeadDy = floatArrayOf(0.0107f, 0.0107f, 0.0286f, 0.0071f, 0.0036f, 0.0036f, 0.0250f, 0.0071f),
            runHeadDx = floatArrayOf(0.0929f, 0.0964f, 0.0821f, 0.0893f, 0.0964f, 0.0964f, 0.0964f, 0.0893f),
            runHeadDy = floatArrayOf(0.0536f, 0.0786f, 0.1107f, 0.0964f, 0.0857f, 0.0643f, 0.0714f, 0.0821f)
        ),
        // 5: Smooth Chow
        BreedPixarSpec(
            targetWithersU = 0.76f,
            withersCellFrac = 0.4687f,
            bodyWidthCellFrac = 0.6214f,
            biteCellX = 0.7543f,
            biteCellY = 0.4595f,
            dragBiteCellX = 0.7859f,
            dragBiteCellY = 0.7365f,
            peeCellX = 0.4250f,
            peeCellY = 0.7143f,
            walkHeadDx = floatArrayOf(0.1036f, 0.1036f, 0.1036f, 0.1179f, 0.1071f, 0.1000f, 0.1036f, 0.1000f),
            walkHeadDy = floatArrayOf(0.0214f, 0.0214f, 0.0286f, 0.0214f, 0.0179f, 0.0214f, 0.0179f, 0.0179f),
            runHeadDx = floatArrayOf(0.1143f, 0.1321f, 0.1214f, 0.1250f, 0.1214f, 0.1179f, 0.1071f, 0.1107f),
            runHeadDy = floatArrayOf(0.1143f, 0.0714f, 0.0643f, 0.0786f, 0.0679f, 0.0250f, 0.0429f, 0.1071f)
        )
    )

    private var bedBitmap: Bitmap? = null
    private var bedFrontBitmap: Bitmap? = null
    private var boneBitmap: Bitmap? = null
    private var tennisBallBitmap: Bitmap? = null
    private var squeakyPlushBitmap: Bitmap? = null
    private var ropeTugBitmap: Bitmap? = null
    private var propsLoaded = false

    private fun ensurePropsLoaded() {
        if (propsLoaded) return
        val ctx = CompanionRuntimeBus.appContext ?: return
        propsLoaded = true
        val res = ctx.resources
        bedBitmap = decodeSafe(res, R.drawable.prop_dog_bed)
        bedFrontBitmap = decodeSafe(res, R.drawable.prop_dog_bed_front)
        boneBitmap = decodeSafe(res, R.drawable.prop_dog_bone)
        tennisBallBitmap = decodeSafe(res, R.drawable.prop_tennis_ball)
        squeakyPlushBitmap = decodeSafe(res, R.drawable.prop_squeaky_plush)
        ropeTugBitmap = decodeSafe(res, R.drawable.prop_rope_tug)
    }

    private fun decodeSafe(res: android.content.res.Resources, resId: Int): Bitmap? = try {
        BitmapFactory.decodeResource(res, resId, decodeOpts)
    } catch (_: Throwable) {
        null
    }

    private fun getBreedPack(breedIdx: Int): BreedPixarPack? {
        val idx = breedIdx.coerceIn(0, 5)
        packTickCounter++
        val existing = packCaches[idx]
        if (existing != null && existing.isValid()) {
            packUseTick[idx] = packTickCounter
            return existing
        }
        val ctx = CompanionRuntimeBus.appContext ?: return null

        // Keep at most 3 breeds decoded at once (~18MB RAM total) for ultra-lean background overlay
        var loadedCount = 0
        var oldestIdx = -1
        var oldestTick = Long.MAX_VALUE
        for (i in packCaches.indices) {
            val c = packCaches[i]
            if (c != null && c.isValid()) {
                loadedCount++
                if (packUseTick[i] < oldestTick) {
                    oldestTick = packUseTick[i]
                    oldestIdx = i
                }
            }
        }
        if (loadedCount >= MAX_CACHED_BREEDS && oldestIdx >= 0 && oldestIdx != idx) {
            packCaches[oldestIdx]?.recycleAll()
            packCaches[oldestIdx] = null
        }

        val res = ctx.resources
        val walk = decodeSafe(res, walkResIds[idx]) ?: return null
        val run = decodeSafe(res, runResIds[idx]) ?: run { walk.recycle(); return null }
        val turn = decodeSafe(res, turnResIds[idx]) ?: run { walk.recycle(); run.recycle(); return null }
        val poses = decodeSafe(res, posesResIds[idx]) ?: run { walk.recycle(); run.recycle(); turn.recycle(); return null }
        val extra = decodeSafe(res, extraResIds[idx]) ?: run { walk.recycle(); run.recycle(); turn.recycle(); poses.recycle(); return null }
        val holdmask = decodeSafe(res, holdmaskResIds[idx]) ?: run { walk.recycle(); run.recycle(); turn.recycle(); poses.recycle(); extra.recycle(); return null }

        val pack = BreedPixarPack(walk, run, turn, poses, extra, holdmask)
        packCaches[idx] = pack
        packUseTick[idx] = packTickCounter
        return pack
    }

    // ---- EXACT PROPORTIONAL GEOMETRY HELPERS (SHARED WITH CONTROLLER AI!) ----

    fun drawSizePx(breed: DogBreed, baseUnit: Float, depthLayer: Float = 0f): Float {
        val spec = specs[breed.ordinal.coerceIn(0, 5)]
        val depthScale = 1f + depthLayer.coerceIn(-1f, 1f) * 0.045f
        return (baseUnit * spec.targetWithersU / spec.withersCellFrac) * depthScale
    }

    fun getBreedBodyWidthPx(breed: DogBreed, baseUnit: Float): Float {
        val spec = specs[breed.ordinal.coerceIn(0, 5)]
        return drawSizePx(breed, baseUnit, 0f) * spec.bodyWidthCellFrac
    }

    fun getStrideCycleDistancePx(breed: DogBreed, baseUnit: Float, isRunning: Boolean): Float {
        val sz = drawSizePx(breed, baseUnit, 0f)
        return sz * (if (isRunning) 1.08f else 0.56f)
    }

    fun computeJawForwardReachPx(breed: DogBreed, baseUnit: Float, bracedForTug: Boolean = false): Float {
        val spec = specs[breed.ordinal.coerceIn(0, 5)]
        val sz = drawSizePx(breed, baseUnit, 0f)
        val cellX = if (bracedForTug) spec.dragBiteCellX else spec.biteCellX
        return (cellX - 0.5f) * sz
    }

    fun computeBedDragDogX(breed: DogBreed, bedX: Float, moveDir: Float, baseUnit: Float): Float {
        val bedDrawW = baseUnit * BED_WIDTH_U
        val biteOffX = computeJawForwardReachPx(breed, baseUnit, bracedForTug = true)
        // Lock dog's lowered open jaws cleanly onto the leading quilted bolster rim!
        return bedX + moveDir * (bedDrawW * 0.39f + biteOffX)
    }

    fun computePeePuddleWorldX(dog: DogRenderState, baseUnit: Float): Float {
        val spec = specs[dog.breed.ordinal.coerceIn(0, 5)]
        val sz = drawSizePx(dog.breed, baseUnit, dog.depthLayer)
        val faceSign = if (dog.facing >= 0f) 1f else -1f
        val localX = (spec.peeCellX - 0.5f + 0.042f) * sz
        return dog.x + localX * faceSign
    }

    fun computeMouthWorldPosition(dog: DogRenderState, baseUnit: Float) {
        val spec = specs[dog.breed.ordinal.coerceIn(0, 5)]
        val sz = drawSizePx(dog.breed, baseUnit, dog.depthLayer)
        val faceSign = if (dog.facing >= 0f) 1f else -1f

        val isTugOrDrag = dog.action == DogAction.TUG_WAR || dog.action == DogAction.DRAG_BED || dog.bedPulling
        val isRunFrame = dog.action == DogAction.RUN || dog.action == DogAction.JUMP ||
            (dog.action == DogAction.CARRY_TOY && abs(dog.smoothVx) > baseUnit * 1.35f)
        val isWalkFrame = dog.action == DogAction.WALK ||
            (dog.action == DogAction.CARRY_TOY && abs(dog.smoothVx) > baseUnit * 0.14f && !isRunFrame)

        val cellX: Float
        val cellY: Float
        when {
            isTugOrDrag -> {
                cellX = spec.dragBiteCellX
                cellY = spec.dragBiteCellY
            }
            dog.action == DogAction.SNIFF || dog.action == DogAction.PICKUP_TOY -> {
                cellX = spec.biteCellX + 0.04f
                cellY = BOTTOM_V - 0.08f
            }
            isRunFrame -> {
                val f = dog.runFrameIdx.coerceIn(0, 7)
                cellX = spec.biteCellX + spec.runHeadDx[f]
                cellY = spec.biteCellY + spec.runHeadDy[f]
            }
            isWalkFrame -> {
                val f = dog.walkFrameIdx.coerceIn(0, 7)
                cellX = spec.biteCellX + spec.walkHeadDx[f]
                cellY = spec.biteCellY + spec.walkHeadDy[f]
            }
            else -> {
                cellX = spec.biteCellX
                cellY = spec.biteCellY
            }
        }

        val localX = (cellX - 0.5f) * sz
        val localY = (cellY - BOTTOM_V) * sz
        dog.mouthWorldX = dog.x + localX * faceSign
        dog.mouthWorldY = dog.y + dog.laneOffsetY + localY
    }

    // ---- PROP RENDERING ----

    fun drawDogBedBack(canvas: Canvas, bed: DogBedProp, baseUnit: Float) {
        if (!bed.active) return
        ensurePropsLoaded()
        val drawW = baseUnit * BED_WIDTH_U
        val h = baseUnit * 0.68f

        // Soft contact shadow
        matrix.reset()
        matrix.setScale(drawW * 0.54f, h * 0.27f)
        matrix.postTranslate(bed.x, bed.y + h * 0.05f)
        shadowGradient.setLocalMatrix(matrix)
        shadowPaint.alpha = 205
        canvas.drawOval(bed.x - drawW * 0.54f, bed.y - h * 0.16f, bed.x + drawW * 0.54f, bed.y + h * 0.24f, shadowPaint)
        shadowPaint.alpha = 255

        val bmp = bedBitmap
        if (bmp != null && !bmp.isRecycled) {
            val drawH = drawW * (bmp.height.toFloat() / bmp.width.toFloat().coerceAtLeast(1f))
            srcRect.set(0, 0, bmp.width, bmp.height)
            dstRect.set(bed.x - drawW * 0.5f, bed.y - drawH * 0.92f, bed.x + drawW * 0.5f, bed.y + drawH * 0.08f)
            spritePaint.alpha = 255
            canvas.drawBitmap(bmp, srcRect, dstRect, spritePaint)
        }
    }

    fun drawDogBedFrontRim(canvas: Canvas, bed: DogBedProp, baseUnit: Float) {
        if (!bed.active) return
        ensurePropsLoaded()
        val frontBmp = bedFrontBitmap ?: return
        if (frontBmp.isRecycled) return
        val fullBmp = bedBitmap ?: frontBmp
        val drawW = baseUnit * BED_WIDTH_U
        val drawH = drawW * (fullBmp.height.toFloat() / fullBmp.width.toFloat().coerceAtLeast(1f))
        srcRect.set(0, 0, frontBmp.width, frontBmp.height)
        dstRect.set(bed.x - drawW * 0.5f, bed.y - drawH * 0.92f, bed.x + drawW * 0.5f, bed.y + drawH * 0.08f)
        spritePaint.alpha = 255
        canvas.drawBitmap(frontBmp, srcRect, dstRect, spritePaint)
    }

    fun drawDirtHole(canvas: Canvas, hole: DirtHoleProp, clods: Array<DirtClodParticle>, baseUnit: Float) {
        if (!hole.active || hole.alpha <= 0.01f) return
        val a = (hole.alpha * 255f).toInt().coerceIn(0, 255)
        val rx = baseUnit * (0.40f + 0.34f * hole.depth)
        val ry = baseUnit * (0.13f + 0.085f * hole.depth)

        propPaint.shader = null
        propPaint.style = Paint.Style.FILL
        propPaint.color = Color.argb(a, 34, 24, 17)
        rect.set(hole.x - rx, hole.y - ry * 0.65f, hole.x + rx, hole.y + ry * 0.65f)
        canvas.drawOval(rect, propPaint)

        propPaint.color = Color.argb(a, 78, 54, 37)
        rect.set(hole.x - rx * 1.10f, hole.y + ry * 0.15f, hole.x + rx * 1.10f, hole.y + ry * 0.95f)
        canvas.drawOval(rect, propPaint)

        if (hole.hasBone && hole.boneRemaining > 0.05f) {
            drawBone(canvas, hole.x + rx * 0.08f, hole.y - ry * 0.12f, -12f, baseUnit * 0.28f * hole.boneRemaining, hole.alpha)
        }

        for (i in clods.indices) {
            val c = clods[i]
            if (!c.active) continue
            val tAlpha = ((1f - c.age / c.maxAge) * a).toInt().coerceIn(0, 255)
            propPaint.color = Color.argb(tAlpha, 86, 58, 39)
            canvas.drawCircle(c.x, c.y, c.size, propPaint)
        }
    }

    fun drawPeeMark(canvas: Canvas, mark: PeeMarkProp, baseUnit: Float) {
        if (!mark.active || mark.alpha <= 0.01f) return
        val a = (mark.alpha * 195f).toInt().coerceIn(0, 255)
        val rx = baseUnit * (0.32f * mark.size)
        val ry = baseUnit * (0.088f * mark.size)
        propPaint.shader = null
        propPaint.style = Paint.Style.FILL
        propPaint.color = Color.argb(a, 224, 186, 48)
        rect.set(mark.x - rx, mark.y - ry, mark.x + rx, mark.y + ry)
        canvas.drawOval(rect, propPaint)
        propPaint.color = Color.argb((a * 0.55f).toInt().coerceIn(0, 255), 248, 225, 118)
        rect.set(mark.x - rx * 0.52f, mark.y - ry * 0.45f, mark.x + rx * 0.25f, mark.y + ry * 0.22f)
        canvas.drawOval(rect, propPaint)
    }

    fun drawToy(canvas: Canvas, toy: DogToyProp, baseUnit: Float) {
        if (!toy.active) return
        ensurePropsLoaded()
        when (toy.type) {
            ToyType.TENNIS_BALL -> {
                val r = baseUnit * 0.145f
                val bmp = tennisBallBitmap
                canvas.save()
                canvas.translate(toy.x, toy.y)
                canvas.rotate(toy.rotationDeg)
                if (bmp != null && !bmp.isRecycled) {
                    srcRect.set(0, 0, bmp.width, bmp.height)
                    dstRect.set(-r, -r, r, r)
                    spritePaint.alpha = 255
                    canvas.drawBitmap(bmp, srcRect, dstRect, spritePaint)
                }
                canvas.restore()
            }
            ToyType.ROPE_TUG -> {
                val bmp = ropeTugBitmap
                // Free resting rope on floor
                if (toy.holderIdxA < 0 && toy.holderIdxB < 0) {
                    val rw = baseUnit * 0.86f
                    val rh = if (bmp != null && bmp.width > 0) rw * (bmp.height.toFloat() / bmp.width.toFloat()) else baseUnit * 0.26f
                    canvas.save()
                    canvas.translate(toy.x, toy.y)
                    canvas.rotate(toy.rotationDeg * 0.22f)
                    if (bmp != null && !bmp.isRecycled) {
                        srcRect.set(0, 0, bmp.width, bmp.height)
                        dstRect.set(-rw * 0.5f, -rh * 0.5f, rw * 0.5f, rh * 0.5f)
                        spritePaint.alpha = 255
                        canvas.drawBitmap(bmp, srcRect, dstRect, spritePaint)
                    }
                    canvas.restore()
                    return
                }
                // Stretched 2-dog Tug-of-War 3D braided rope spanning tightly centered between both dogs' jaws!
                val ax = toy.endAx
                val ay = toy.endAy
                val bx = toy.endBx
                val by = toy.endBy
                val dx = bx - ax
                val dy = by - ay
                val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
                val midX = (ax + bx) * 0.5f
                val sag = max(0f, baseUnit * 0.09f - abs(dx) * 0.025f)
                val midY = (ay + by) * 0.5f + sag

                // Ensure rope left-to-right orientation is always upright so shading never flips upside down!
                val p0x: Float; val p0y: Float; val p2x: Float; val p2y: Float
                if (ax <= bx) {
                    p0x = ax; p0y = ay; p2x = bx; p2y = by
                } else {
                    p0x = bx; p0y = by; p2x = ax; p2y = ay
                }

                if (bmp != null && !bmp.isRecycled) {
                    val halfH = (baseUnit * 0.14f).coerceAtMost(len * 0.22f)
                    var vi = 0
                    for (row in 0..1) {
                        val sideSign = if (row == 0) -1f else 1f
                        for (c in 0..ROPE_MESH_COLS) {
                            val t = c.toFloat() / ROPE_MESH_COLS.toFloat()
                            val omt = 1f - t
                            val cx = omt * omt * p0x + 2f * omt * t * midX + t * t * p2x
                            val cy = omt * omt * p0y + 2f * omt * t * midY + t * t * p2y
                            val tx = 2f * omt * (midX - p0x) + 2f * t * (p2x - midX)
                            val ty = 2f * omt * (midY - p0y) + 2f * t * (p2y - midY)
                            val tLen = hypot(tx.toDouble(), ty.toDouble()).toFloat().coerceAtLeast(1f)
                            val nx = -ty / tLen
                            val ny = tx / tLen
                            ropeMeshVerts[vi++] = cx + nx * halfH * sideSign
                            ropeMeshVerts[vi++] = cy + ny * halfH * sideSign
                        }
                    }
                    spritePaint.alpha = 255
                    canvas.drawBitmapMesh(bmp, ROPE_MESH_COLS, 1, ropeMeshVerts, 0, null, 0, spritePaint)
                }
            }
            ToyType.SQUEAKY_PLUSH -> {
                val bmp = squeakyPlushBitmap
                val squash = 1f + sin(toy.tugPullPhase * 10f) * 0.08f
                val pw = baseUnit * 0.42f
                val ph = if (bmp != null && bmp.width > 0) pw * (bmp.height.toFloat() / bmp.width.toFloat()) else baseUnit * 0.26f
                canvas.save()
                canvas.translate(toy.x, toy.y)
                canvas.rotate(toy.rotationDeg * 0.30f)
                canvas.scale(squash, 1f / squash)
                if (bmp != null && !bmp.isRecycled) {
                    srcRect.set(0, 0, bmp.width, bmp.height)
                    dstRect.set(-pw * 0.5f, -ph * 0.5f, pw * 0.5f, ph * 0.5f)
                    spritePaint.alpha = 255
                    canvas.drawBitmap(bmp, srcRect, dstRect, spritePaint)
                }
                if (toy.squeakFlash > 0.08f) {
                    barkWavePaint.strokeWidth = max(1.4f, baseUnit * 0.042f)
                    barkWavePaint.alpha = (toy.squeakFlash * 220f).toInt().coerceIn(0, 255)
                    canvas.drawLine(0f, -ph * 0.65f, -pw * 0.14f, -ph * 0.96f, barkWavePaint)
                    canvas.drawLine(pw * 0.16f, -ph * 0.65f, pw * 0.32f, -ph * 0.92f, barkWavePaint)
                }
                canvas.restore()
            }
        }
    }

    // ---- MAIN PIXAR-3D DOG RENDERER ----

    fun drawDog(canvas: Canvas, dog: DogRenderState, baseUnit: Float) {
        ensurePropsLoaded()
        val breedIdx = dog.breed.ordinal.coerceIn(0, 5)
        val pack = getBreedPack(breedIdx) ?: return
        val spec = specs[breedIdx]

        val drawSize = drawSizePx(dog.breed, baseUnit, dog.depthLayer)
        val isBgLane = dog.depthLayer < -0.25f && !dog.inBed
        val mainPaint = if (isBgLane) bgLanePaint else spritePaint
        mainPaint.alpha = 255

        // 1. Soft grounded ambient-occlusion contact shadow
        drawGroundShadow(canvas, dog, spec, drawSize, baseUnit)

        // 2. SLEEPING POSE (snugly nestled in dog bed cushion, proportional to breed!)
        if (dog.action == DogAction.SLEEP) {
            val faceSign = if (dog.facing >= 0f) 1f else -1f
            val breathY = 1f + sin(dog.sleepBreathPhase) * 0.018f
            val bedPocketY = if (dog.inBed) -baseUnit * 0.25f * dog.bedSettlePhase.coerceIn(0f, 1f) else dog.laneOffsetY
            val settleScale = if (dog.inBed) 1f - dog.bedSettlePhase.coerceIn(0f, 1f) * 0.04f else 1f
            val sz = drawSize * settleScale

            canvas.save()
            canvas.translate(dog.x, dog.y + bedPocketY)
            canvas.scale(faceSign, breathY)
            drawGridCell(canvas, pack.extra, 4, 2, EXTRA_SLEEP, sz, spritePaint)
            canvas.restore()

            // Floating peaceful Z's
            zzzPaint.textSize = baseUnit * 0.21f
            for (i in 0..2) {
                val t = ((dog.zzzPhase + i * 0.33f) % 1f)
                val a = ((1f - t) * 215f).toInt().coerceIn(0, 255)
                zzzPaint.color = Color.argb(a, 240, 246, 255)
                val zx = dog.x + faceSign * (sz * 0.16f + baseUnit * t * 0.18f)
                val zy = dog.y + bedPocketY - sz * 0.38f - baseUnit * (0.14f + t * 0.54f)
                canvas.drawText("z", zx, zy, zzzPaint)
            }
            return
        }

        // 3. 15-FRAME 100% SOLID OPAQUE TURNAROUND (ZERO ALPHA FADE!)
        val turnT = dog.turnProgress.coerceIn(0f, 1f)
        if (turnT < 0.999f) {
            val startSign = if (dog.turnStartFacing >= 0f) 1f else -1f
            val k = (turnT * 14f).roundToInt().coerceIn(0, 14)
            val slot = if (k <= 7) k else 14 - k
            val flipSign = if (k <= 7) startSign else -startSign
            val breathY = 1f + sin(dog.breathPhase) * 0.008f
            val stepBobY = -abs(sin(turnT * 2f * PI.toFloat())) * baseUnit * 0.015f

            canvas.save()
            canvas.translate(dog.x, dog.y + dog.laneOffsetY + stepBobY)
            canvas.scale(flipSign, breathY)
            drawGridCell(canvas, pack.turn, 4, 2, slot, drawSize, mainPaint)
            canvas.restore()

            // If holding a toy or bone while turning, smoothly orbit the 3D prop around the muzzle!
            if (dog.holdingToy || dog.hasBoneInMouth) {
                drawToyDuringTurn(canvas, dog, spec, drawSize, slot, flipSign, stepBobY, baseUnit)
            }
            return
        }

        val faceSign = if (dog.facing >= 0f) 1f else -1f

        // 4. DEDICATED 3D BRACED BED-DRAG / 2-DOG TUG-OF-WAR STANCE
        if (dog.action == DogAction.DRAG_BED || dog.bedPulling || dog.action == DogAction.TUG_WAR) {
            val p = if (dog.action == DogAction.TUG_WAR) ((dog.digPhase * 0.25f) % 1f) else dog.bedPullPhase.coerceIn(0f, 1f)
            val heave = if (p < 0.58f) sin((p / 0.58f) * PI.toFloat()) else 0f
            val strainX = 1f + heave * 0.022f
            val strainY = 1f - heave * 0.014f
            val stepShiftY = -abs(sin(p * 2f * PI.toFloat())) * baseUnit * 0.012f

            canvas.save()
            canvas.translate(dog.x, dog.y + dog.laneOffsetY + stepShiftY)
            canvas.scale(faceSign * strainX, strainY)
            drawGridCell(canvas, pack.extra, 4, 2, EXTRA_BED_DRAG, drawSize, mainPaint)
            canvas.restore()
            return
        }

        // 5. FRIENDLY SOLID GLANCE TOWARD USER (uses solid turn8 frame, ZERO fade!)
        if (dog.action == DogAction.IDLE && dog.glanceTurnSlot in 1..7 && !dog.holdingToy && !dog.hasBoneInMouth) {
            val breathY = 1f + sin(dog.breathPhase) * 0.010f
            canvas.save()
            canvas.translate(dog.x, dog.y + dog.laneOffsetY)
            canvas.scale(faceSign, breathY)
            drawGridCell(canvas, pack.turn, 4, 2, dog.glanceTurnSlot, drawSize, mainPaint)
            canvas.restore()
            return
        }

        // 6. MAIN ACTION DISPATCH (ALL 100% SOLID PIXAR-3D SPRITES!)
        val breathScaleY = 1f + sin(dog.breathPhase) * 0.010f
        val landSq = dog.landSquash.coerceIn(0f, 1f)
        val squashY = ((1f - landSq * 0.055f) * breathScaleY).coerceIn(0.90f, 1.05f)
        val squashX = 1f / squashY.coerceAtLeast(0.86f)

        val originY = dog.y + dog.laneOffsetY

        // Draw under-belly pee stream BEHIND near lifted leg when peeing!
        if (dog.action == DogAction.PEE && dog.peeStreamProgress > 0.04f) {
            drawUnderBellyPeeStream(canvas, dog, spec, drawSize, faceSign, originY, baseUnit)
        }

        canvas.save()
        canvas.translate(dog.x, originY)
        canvas.scale(faceSign * squashX, squashY)
        if (dog.action == DogAction.JUMP && abs(dog.bodyPitchDeg) > 0.2f) {
            canvas.rotate(dog.bodyPitchDeg.coerceIn(-12f, 11f), 0f, -drawSize * 0.44f)
        }

        val toyMaskSlot = resolveHeldToyMaskSlot(dog)

        when (dog.action) {
            DogAction.SIT -> {
                drawGridCell(canvas, pack.poses, 4, 2, POSE_SIT, drawSize, mainPaint)
            }
            DogAction.LIE_DOWN -> {
                drawGridCell(canvas, pack.poses, 4, 2, POSE_LIE, drawSize, mainPaint)
            }
            DogAction.CHEW_BONE -> {
                val chewBob = sin(dog.chewPhase) * 0.014f
                canvas.scale(1f + chewBob, 1f - chewBob)
                drawGridCell(canvas, pack.poses, 4, 2, POSE_LIE, drawSize, mainPaint)
                // Draw realistic 3D bone tucked cleanly right between front paws & chin!
                val boneX = drawSize * 0.25f
                val boneY = -drawSize * 0.055f + sin(dog.chewPhase * 2f) * baseUnit * 0.012f
                drawBone(canvas, boneX, boneY, -8f + sin(dog.chewPhase) * 5f, baseUnit * 0.34f, 1f)
            }
            DogAction.SNIFF, DogAction.PICKUP_TOY -> {
                drawGridCell(canvas, pack.poses, 4, 2, POSE_SNIFF, drawSize, mainPaint)
            }
            DogAction.PEE -> {
                drawGridCell(canvas, pack.poses, 4, 2, POSE_PEE, drawSize, mainPaint)
            }
            DogAction.PLAY_BOW -> {
                drawGridCell(canvas, pack.poses, 4, 2, POSE_PLAY_BOW, drawSize, mainPaint)
            }
            DogAction.DIG -> {
                val digCell = if (sin(dog.digPhase) >= 0f) POSE_DIG_A else POSE_DIG_B
                drawGridCell(canvas, pack.poses, 4, 2, digCell, drawSize, mainPaint)
            }
            DogAction.BARK -> {
                val barkCell = if (dog.barkPulse > 0.25f) EXTRA_BARK else -1
                if (barkCell >= 0) {
                    val pulseSc = 1f + dog.barkPulse * 0.018f
                    canvas.scale(pulseSc, pulseSc)
                    drawGridCell(canvas, pack.extra, 4, 2, EXTRA_BARK, drawSize, mainPaint)
                } else {
                    drawGridCell(canvas, pack.poses, 4, 2, POSE_STAND, drawSize, mainPaint)
                    drawBlinkOverlay(canvas, pack, dog.blinkAmount, drawSize, 0f, 0f, mainPaint)
                }
            }
            DogAction.JUMP -> {
                val jFrame = when {
                    dog.jumpAnticipation > 0.06f -> 0
                    dog.jumpVyNorm < -0.30f -> 1
                    dog.jumpVyNorm <= 0.28f -> 2
                    else -> 3
                }
                drawGridCell(canvas, pack.run, 4, 2, jFrame, drawSize, mainPaint)
                if (toyMaskSlot >= 0) {
                    drawHoldMaskOverlay(
                        canvas, pack, toyMaskSlot, drawSize,
                        spec.runHeadDx[jFrame] * drawSize,
                        spec.runHeadDy[jFrame] * drawSize,
                        mainPaint
                    )
                }
            }
            DogAction.RUN -> {
                val f = dog.runFrameIdx.coerceIn(0, 7)
                drawGridCell(canvas, pack.run, 4, 2, f, drawSize, mainPaint)
                if (toyMaskSlot >= 0) {
                    drawHoldMaskOverlay(
                        canvas, pack, toyMaskSlot, drawSize,
                        spec.runHeadDx[f] * drawSize,
                        spec.runHeadDy[f] * drawSize,
                        mainPaint
                    )
                }
            }
            DogAction.WALK -> {
                val f = dog.walkFrameIdx.coerceIn(0, 7)
                drawGridCell(canvas, pack.walk, 4, 2, f, drawSize, mainPaint)
                drawBlinkOverlay(
                    canvas, pack, dog.blinkAmount, drawSize,
                    spec.walkHeadDx[f] * drawSize,
                    spec.walkHeadDy[f] * drawSize,
                    mainPaint
                )
                if (toyMaskSlot >= 0) {
                    drawHoldMaskOverlay(
                        canvas, pack, toyMaskSlot, drawSize,
                        spec.walkHeadDx[f] * drawSize,
                        spec.walkHeadDy[f] * drawSize,
                        mainPaint
                    )
                }
            }
            DogAction.CARRY_TOY -> {
                val speed = abs(dog.smoothVx)
                when {
                    speed > baseUnit * 1.35f -> {
                        val f = dog.runFrameIdx.coerceIn(0, 7)
                        drawGridCell(canvas, pack.run, 4, 2, f, drawSize, mainPaint)
                        if (toyMaskSlot >= 0) {
                            drawHoldMaskOverlay(
                                canvas, pack, toyMaskSlot, drawSize,
                                spec.runHeadDx[f] * drawSize,
                                spec.runHeadDy[f] * drawSize,
                                mainPaint
                            )
                        }
                    }
                    speed > baseUnit * 0.14f -> {
                        val f = dog.walkFrameIdx.coerceIn(0, 7)
                        drawGridCell(canvas, pack.walk, 4, 2, f, drawSize, mainPaint)
                        if (toyMaskSlot >= 0) {
                            drawHoldMaskOverlay(
                                canvas, pack, toyMaskSlot, drawSize,
                                spec.walkHeadDx[f] * drawSize,
                                spec.walkHeadDy[f] * drawSize,
                                mainPaint
                            )
                        }
                    }
                    else -> {
                        // Stationary holding -> use pure full-frame Pixar 3D hold pose!
                        val extraIdx = if (toyMaskSlot >= 0) EXTRA_HOLD_BALL + toyMaskSlot else POSE_STAND
                        if (toyMaskSlot >= 0) {
                            drawGridCell(canvas, pack.extra, 4, 2, extraIdx, drawSize, mainPaint)
                        } else {
                            drawGridCell(canvas, pack.poses, 4, 2, POSE_STAND, drawSize, mainPaint)
                        }
                    }
                }
            }
            DogAction.IDLE -> {
                if (toyMaskSlot >= 0) {
                    drawGridCell(canvas, pack.extra, 4, 2, EXTRA_HOLD_BALL + toyMaskSlot, drawSize, mainPaint)
                } else if (dog.barkPulse > 0.25f) {
                    drawGridCell(canvas, pack.extra, 4, 2, EXTRA_BARK, drawSize, mainPaint)
                } else {
                    drawGridCell(canvas, pack.poses, 4, 2, POSE_STAND, drawSize, mainPaint)
                    drawBlinkOverlay(canvas, pack, dog.blinkAmount, drawSize, 0f, 0f, mainPaint)
                }
            }
            DogAction.DRAG_BED, DogAction.TUG_WAR, DogAction.SLEEP -> Unit
        }

        // Crisp expressive bark wave arcs right in front of open snout
        if (dog.barkPulse > 0.28f && toyMaskSlot < 0) {
            val sx = (spec.biteCellX - 0.5f) * drawSize + baseUnit * 0.14f
            val sy = (spec.biteCellY - BOTTOM_V) * drawSize - baseUnit * 0.04f
            barkWavePaint.strokeWidth = max(1.6f, baseUnit * 0.036f)
            barkWavePaint.alpha = (dog.barkPulse * 225f).toInt().coerceIn(0, 255)
            val r1 = baseUnit * (0.14f + dog.barkPulse * 0.08f)
            val r2 = baseUnit * (0.25f + dog.barkPulse * 0.12f)
            rect.set(sx - r1, sy - r1, sx + r1, sy + r1)
            canvas.drawArc(rect, -36f, 72f, false, barkWavePaint)
            rect.set(sx - r2, sy - r2, sx + r2, sy + r2)
            canvas.drawArc(rect, -32f, 64f, false, barkWavePaint)
        }

        canvas.restore()
    }

    private fun resolveHeldToyMaskSlot(dog: DogRenderState): Int = when {
        dog.holdingToy -> when (dog.heldToyType) {
            ToyType.TENNIS_BALL -> 0
            ToyType.SQUEAKY_PLUSH -> 1
            ToyType.ROPE_TUG -> 3
        }
        dog.hasBoneInMouth -> 2
        else -> -1
    }

    private fun drawGridCell(
        canvas: Canvas,
        sheet: Bitmap,
        cols: Int,
        rows: Int,
        cellIdx: Int,
        drawSize: Float,
        paint: Paint
    ) {
        if (sheet.isRecycled) return
        val cw = (sheet.width / cols).coerceAtLeast(1)
        val ch = (sheet.height / rows).coerceAtLeast(1)
        val col = cellIdx % cols
        val row = cellIdx / cols
        srcRect.set(col * cw, row * ch, (col + 1) * cw, (row + 1) * ch)
        dstRect.set(-drawSize * 0.5f, -drawSize * BOTTOM_V, drawSize * 0.5f, drawSize * (1f - BOTTOM_V))
        paint.alpha = 255
        canvas.drawBitmap(sheet, srcRect, dstRect, paint)
    }

    private fun drawHoldMaskOverlay(
        canvas: Canvas,
        pack: BreedPixarPack,
        maskSlot: Int,
        drawSize: Float,
        dxPx: Float,
        dyPx: Float,
        paint: Paint
    ) {
        val sheet = pack.holdmask
        if (sheet.isRecycled) return
        val cw = (sheet.width / 4).coerceAtLeast(1)
        val slot = maskSlot.coerceIn(0, 3)
        srcRect.set(slot * cw, 0, (slot + 1) * cw, sheet.height)
        dstRect.set(
            -drawSize * 0.5f + dxPx,
            -drawSize * BOTTOM_V + dyPx,
            drawSize * 0.5f + dxPx,
            drawSize * (1f - BOTTOM_V) + dyPx
        )
        paint.alpha = 255
        canvas.drawBitmap(sheet, srcRect, dstRect, paint)
    }

    private fun drawBlinkOverlay(
        canvas: Canvas,
        pack: BreedPixarPack,
        blinkAmount: Float,
        drawSize: Float,
        dxPx: Float,
        dyPx: Float,
        paint: Paint
    ) {
        if (blinkAmount <= 0.25f) return
        val sheet = pack.extra
        if (sheet.isRecycled) return
        val cw = (sheet.width / 4).coerceAtLeast(1)
        val ch = (sheet.height / 2).coerceAtLeast(1)
        val col = EXTRA_BLINK % 4
        val row = EXTRA_BLINK / 4
        srcRect.set(col * cw, row * ch, (col + 1) * cw, (row + 1) * ch)
        dstRect.set(
            -drawSize * 0.5f + dxPx,
            -drawSize * BOTTOM_V + dyPx,
            drawSize * 0.5f + dxPx,
            drawSize * (1f - BOTTOM_V) + dyPx
        )
        paint.alpha = (blinkAmount * 255f).toInt().coerceIn(0, 255)
        canvas.drawBitmap(sheet, srcRect, dstRect, paint)
        paint.alpha = 255
    }

    private fun drawToyDuringTurn(
        canvas: Canvas,
        dog: DogRenderState,
        spec: BreedPixarSpec,
        drawSize: Float,
        turnSlot: Int,
        flipSign: Float,
        stepBobY: Float,
        baseUnit: Float
    ) {
        // turnSlot 0 = profile (+90 deg), 7 = dead-front (0 deg) -> project mouth X smoothly via sin(angle)
        val angleRad = ((7 - turnSlot.coerceIn(0, 7)) / 7f) * (PI.toFloat() * 0.5f)
        val reachFrac = (spec.biteCellX - 0.5f) * sin(angleRad)
        val mx = dog.x + flipSign * reachFrac * drawSize
        val my = dog.y + dog.laneOffsetY + stepBobY + (spec.biteCellY - BOTTOM_V + 0.015f) * drawSize

        canvas.save()
        canvas.translate(mx, my)
        when {
            dog.hasBoneInMouth -> {
                drawBone(canvas, 0f, 0f, 4f * flipSign, baseUnit * 0.34f, 1f)
            }
            dog.heldToyType == ToyType.TENNIS_BALL -> {
                val bmp = tennisBallBitmap
                if (bmp != null && !bmp.isRecycled) {
                    val r = baseUnit * 0.135f
                    srcRect.set(0, 0, bmp.width, bmp.height)
                    dstRect.set(-r, -r, r, r)
                    spritePaint.alpha = 255
                    canvas.drawBitmap(bmp, srcRect, dstRect, spritePaint)
                }
            }
            dog.heldToyType == ToyType.SQUEAKY_PLUSH -> {
                val bmp = squeakyPlushBitmap
                if (bmp != null && !bmp.isRecycled) {
                    val pw = baseUnit * 0.40f
                    val ph = pw * (bmp.height.toFloat() / bmp.width.toFloat().coerceAtLeast(1f))
                    canvas.scale(flipSign, 1f)
                    srcRect.set(0, 0, bmp.width, bmp.height)
                    dstRect.set(-pw * 0.5f, -ph * 0.5f, pw * 0.5f, ph * 0.5f)
                    spritePaint.alpha = 255
                    canvas.drawBitmap(bmp, srcRect, dstRect, spritePaint)
                }
            }
            dog.heldToyType == ToyType.ROPE_TUG -> {
                val bmp = ropeTugBitmap
                if (bmp != null && !bmp.isRecycled) {
                    val rw = baseUnit * 0.62f
                    val rh = rw * (bmp.height.toFloat() / bmp.width.toFloat().coerceAtLeast(1f))
                    canvas.rotate(84f * flipSign)
                    srcRect.set(0, 0, bmp.width, bmp.height)
                    dstRect.set(-rw * 0.18f, -rh * 0.5f, rw * 0.82f, rh * 0.5f)
                    spritePaint.alpha = 255
                    canvas.drawBitmap(bmp, srcRect, dstRect, spritePaint)
                }
            }
        }
        canvas.restore()
    }

    private fun drawUnderBellyPeeStream(
        canvas: Canvas,
        dog: DogRenderState,
        spec: BreedPixarSpec,
        drawSize: Float,
        faceSign: Float,
        originY: Float,
        baseUnit: Float
    ) {
        val progress = dog.peeStreamProgress.coerceIn(0f, 1f)
        // Starts directly UNDERNEATH the belly/groin and arcs cleanly downward onto the floor puddle!
        val sx = dog.x + (spec.peeCellX - 0.5f) * drawSize * faceSign
        val sy = originY + (spec.peeCellY - BOTTOM_V) * drawSize
        val targetX = sx + faceSign * drawSize * 0.042f
        val targetY = dog.groundY + dog.laneOffsetY
        val ctrlX = (sx + targetX) * 0.5f + faceSign * drawSize * 0.024f
        val ctrlY = sy + (targetY - sy) * 0.22f

        val endX = sx + (targetX - sx) * progress
        val endY = sy + (targetY - sy) * progress

        streamPath.reset()
        streamPath.moveTo(sx, sy)
        streamPath.quadTo(
            sx + (ctrlX - sx) * progress,
            sy + (ctrlY - sy) * progress,
            endX,
            endY
        )

        propPaint.shader = null
        propPaint.style = Paint.Style.STROKE
        propPaint.strokeCap = Paint.Cap.ROUND
        propPaint.color = 0xD4F0C83A.toInt()
        propPaint.strokeWidth = max(2.2f, baseUnit * 0.040f)
        canvas.drawPath(streamPath, propPaint)

        // Subtle bright specular core inside stream
        propPaint.color = 0x99FFF2A6.toInt()
        propPaint.strokeWidth = max(1.0f, baseUnit * 0.016f)
        canvas.drawPath(streamPath, propPaint)
        propPaint.style = Paint.Style.FILL
    }

    private fun drawGroundShadow(
        canvas: Canvas,
        dog: DogRenderState,
        spec: BreedPixarSpec,
        drawSize: Float,
        baseUnit: Float
    ) {
        val airHeight = if (dog.inBed) 0f else max(0f, dog.groundY - dog.y)
        val airScale = (1f - airHeight / (baseUnit * 2.2f)).coerceIn(0.38f, 1f)
        val shadowCenterY = when {
            dog.inBed -> dog.y - baseUnit * 0.20f
            dog.onIconLedge -> dog.groundY + baseUnit * 0.015f
            else -> dog.groundY + dog.laneOffsetY + baseUnit * 0.015f
        }
        val widthMult = when (dog.action) {
            DogAction.SIT -> 0.68f
            DogAction.LIE_DOWN, DogAction.CHEW_BONE -> 0.94f
            DogAction.SLEEP -> 0.72f
            else -> if (dog.turnProgress < 0.999f) 0.65f else 0.86f
        }
        val rx = drawSize * spec.bodyWidthCellFrac * 0.50f * widthMult * airScale
        val ry = baseUnit * (if (dog.onIconLedge) 0.085f else 0.115f) * airScale
        val cx = dog.x

        matrix.reset()
        matrix.setScale(rx.coerceAtLeast(1f), ry.coerceAtLeast(1f))
        matrix.postTranslate(cx, shadowCenterY)
        shadowGradient.setLocalMatrix(matrix)
        shadowPaint.alpha = (210f * airScale * (if (dog.inBed) 0.55f else 1f)).toInt().coerceIn(45, 215)
        canvas.drawOval(cx - rx, shadowCenterY - ry, cx + rx, shadowCenterY + ry, shadowPaint)
        shadowPaint.alpha = 255
    }

    private fun drawBone(canvas: Canvas, x: Float, y: Float, angleDeg: Float, length: Float, alpha: Float) {
        val a = (alpha * 255f).toInt().coerceIn(0, 255)
        val bmp = boneBitmap
        if (bmp != null && !bmp.isRecycled) {
            val aspect = bmp.height.toFloat() / bmp.width.toFloat().coerceAtLeast(1f)
            val bw = length * 1.15f
            val bh = bw * aspect
            canvas.save()
            canvas.translate(x, y)
            canvas.rotate(angleDeg)
            boneSrcRect.set(0, 0, bmp.width, bmp.height)
            boneDstRect.set(-bw * 0.5f, -bh * 0.5f, bw * 0.5f, bh * 0.5f)
            spritePaint.alpha = a
            canvas.drawBitmap(bmp, boneSrcRect, boneDstRect, spritePaint)
            spritePaint.alpha = 255
            canvas.restore()
            return
        }
        bonePaint.shader = null
        bonePaint.style = Paint.Style.FILL
        bonePaint.color = Color.argb(a, 242, 234, 214)
        val half = length * 0.5f
        val knob = length * 0.14f
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(angleDeg)
        rect.set(-half, -knob * 0.55f, half, knob * 0.55f)
        canvas.drawRect(rect, bonePaint)
        canvas.drawCircle(-half, -knob * 0.6f, knob, bonePaint)
        canvas.drawCircle(-half, knob * 0.6f, knob, bonePaint)
        canvas.drawCircle(half, -knob * 0.6f, knob, bonePaint)
        canvas.drawCircle(half, knob * 0.6f, knob, bonePaint)
        canvas.restore()
    }

    companion object {
        private const val BOTTOM_V = 0.96f
        private const val BED_WIDTH_U = 2.45f
        private const val MAX_CACHED_BREEDS = 3
        private const val ROPE_MESH_COLS = 14

        // dog_<breed>_poses.webp (4x2)
        private const val POSE_STAND = 0
        private const val POSE_SIT = 1
        private const val POSE_LIE = 2
        private const val POSE_SNIFF = 3
        private const val POSE_PEE = 4
        private const val POSE_PLAY_BOW = 5
        private const val POSE_DIG_A = 6
        private const val POSE_DIG_B = 7

        // dog_<breed>_extra.webp (4x2)
        private const val EXTRA_BARK = 0
        private const val EXTRA_BED_DRAG = 1
        private const val EXTRA_SLEEP = 2
        private const val EXTRA_BLINK = 3
        private const val EXTRA_HOLD_BALL = 4
        // 5 = PLUSH, 6 = BONE, 7 = ROPE
    }
}
