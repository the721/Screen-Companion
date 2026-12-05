package com.screencompanions.app.characters.dogpack

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import com.screencompanions.app.R
import com.screencompanions.app.state.CompanionRuntimeBus
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class DogBreed(
    val displayName: String,
    val heightScale: Float,
    val lengthScale: Float,
    val bulkScale: Float
) {
    GREY_GREAT_DANE("Grey Great Dane", 1.38f, 1.32f, 1.00f),
    BLACK_GREAT_DANE("Black Great Dane", 1.30f, 1.26f, 0.99f),
    KANGAL("Kangal", 1.22f, 1.20f, 1.12f),
    BLACK_PIT_LAB("Black Pit/Lab", 0.94f, 0.98f, 1.08f),
    TRICOLOR_BORDER_COLLIE("Tri-color Border Collie", 0.88f, 0.96f, 0.90f),
    SMOOTH_CHOW("Smooth Chow", 0.84f, 0.88f, 1.16f)
}

enum class DogAction {
    IDLE,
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
    var spinDegPerSec: Float = 0f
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
    var stridePhase: Float = 0f
    var breathPhase: Float = 0f
    var tailPhase: Float = 0f
    var digPhase: Float = 0f
    var chewPhase: Float = 0f
    var sleepBreathPhase: Float = 0f
    var peeStreamProgress: Float = 0f
    var peeTargetX: Float = 0f
    var headPitchDeg: Float = 0f
    var bodyPitchDeg: Float = 0f
    var jawOpen: Float = 0f
    var blinkAmount: Float = 0f
    var zzzPhase: Float = 0f
    var hasBoneInMouth: Boolean = false
    var bedHandleOffset: Float = 0f

    // Smooth animation state driven by controller
    var renderFacing: Float = 1f
    var smoothVx: Float = 0f
    var currentPoseIdx: Int = 0
    var prevPoseIdx: Int = 0
    var poseBlend: Float = 1f
    var smoothPoseHeightMult: Float = 1f
    var smoothTiltDeg: Float = 0f
    var landSquash: Float = 0f

    // Smooth turnaround & realistic bed grip/nestle states
    var turnProgress: Float = 1f
    var turnStartFacing: Float = 1f
    var laneOffsetY: Float = 0f
    var inBed: Boolean = false
    var bedReferenceX: Float = 0f
    var bedPulling: Boolean = false
    var bedPullPhase: Float = 0f
    var bedSettlePhase: Float = 1f

    // 60-120 FPS Articulated Rig Kinematics & Expressive Bark / Toy Coupling
    var gaitBlend: Float = 0f
    var barkPulse: Float = 0f
    var stomachTuck: Float = 0f
    var crouchAmount: Float = 0f
    var brakeLean: Float = 0f
    var headLookPitchDeg: Float = 0f
    var mouthWorldX: Float = 0f
    var mouthWorldY: Float = 0f
    var holdingToy: Boolean = false
    var heldToyType: ToyType = ToyType.TENNIS_BALL
}

private data class BreedRigSpec(
    val aspect: Float,
    val tailX: Float, val tailY: Float,
    val nHipX: Float, val nHipY: Float, val nHockX: Float, val nHockY: Float,
    val fHipX: Float, val fHipY: Float, val fHockX: Float, val fHockY: Float,
    val nShX: Float, val nShY: Float, val nElbX: Float, val nElbY: Float,
    val fShX: Float, val fShY: Float, val fElbX: Float, val fElbY: Float,
    val neckX: Float, val neckY: Float,
    val jawX: Float, val jawY: Float, val jawTipX: Float, val jawTipY: Float,
    val earX: Float, val earY: Float
)

private class BreedRigBitmaps(
    val sheet: Bitmap,
    val torso: Bitmap
)

/**
 * Zero-allocation anatomical realistic renderer for the 6-breed dog pack and props.
 */
class RealisticDogRenderer {

    private val matrix = Matrix()
    private val rect = RectF()
    private val path = Path()
    private val earPath = Path()
    private val tailPath = Path()
    private val blazePath = Path()
    private val streamPath = Path()

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val furPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val backLimbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val frontLimbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bellyShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val markingPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tanMarkingPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val nosePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val collarPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tonguePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bonePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val propPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val zzzPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }
    private val spritePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val mouthInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF4B141E.toInt()
    }
    private val mouthTonguePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFE87285.toInt()
    }
    private val toothPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFDFBF7.toInt()
    }
    private val barkWavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = 0xCCFFF6D6.toInt()
    }
    private val ballYellowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFD9F94C.toInt()
    }
    private val ballShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF9BC224.toInt()
    }
    private val ballSeamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = 0xFFF8FAFC.toInt()
    }
    private val ropeCreamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = 0xFFEAE0C8.toInt()
    }
    private val ropeOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = 0xFF4A3D2F.toInt()
    }
    private val ropeStrandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = 0xFFAE8D62.toInt()
    }
    private val ropeKnotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFD9C5A3.toInt()
    }
    private val ropeTasselPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = 0xFFF3EBDA.toInt()
    }
    private val ropeKnotStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xFF4A3D2F.toInt()
    }
    private val plushTealPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF2AA89B.toInt()
    }
    private val plushBellyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFCE3B4.toInt()
    }
    private val plushInkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = 0xFF1F242B.toInt()
    }
    private val srcRect = Rect()
    private val dstRect = RectF()
    private val boneSrcRect = Rect()
    private val boneDstRect = RectF()
    private val torsoMeshVerts = FloatArray((MESH_COLS + 1) * (MESH_ROWS + 1) * 2)
    private val rigCaches = arrayOfNulls<BreedRigBitmaps>(6)
    private val rigDecodeOpts = BitmapFactory.Options().apply { inScaled = false }
    private val rigResIds = intArrayOf(
        R.drawable.dog_grey_dane_rig,
        R.drawable.dog_black_dane_rig,
        R.drawable.dog_kangal_rig,
        R.drawable.dog_pit_lab_rig,
        R.drawable.dog_border_collie_rig,
        R.drawable.dog_chow_rig
    )
    private val rigSpecs = arrayOf(
        // 0: Grey Great Dane (316x320)
        BreedRigSpec(
            aspect = 316f / 320f,
            tailX = 0.21f, tailY = 0.42f,
            nHipX = 0.24f, nHipY = 0.50f, nHockX = 0.15f, nHockY = 0.75f,
            fHipX = 0.36f, fHipY = 0.54f, fHockX = 0.29f, fHockY = 0.75f,
            nShX = 0.66f, nShY = 0.52f, nElbX = 0.67f, nElbY = 0.75f,
            fShX = 0.78f, fShY = 0.55f, fElbX = 0.78f, fElbY = 0.75f,
            neckX = 0.73f, neckY = 0.34f,
            jawX = 0.83f, jawY = 0.21f, jawTipX = 0.96f, jawTipY = 0.21f,
            earX = 0.73f, earY = 0.07f
        ),
        // 1: Black Great Dane (291x320)
        BreedRigSpec(
            aspect = 291f / 320f,
            tailX = 0.19f, tailY = 0.44f,
            nHipX = 0.21f, nHipY = 0.50f, nHockX = 0.13f, nHockY = 0.75f,
            fHipX = 0.34f, fHipY = 0.55f, fHockX = 0.27f, fHockY = 0.75f,
            nShX = 0.66f, nShY = 0.54f, nElbX = 0.66f, nElbY = 0.76f,
            fShX = 0.78f, fShY = 0.56f, fElbX = 0.78f, fElbY = 0.76f,
            neckX = 0.74f, neckY = 0.34f,
            jawX = 0.83f, jawY = 0.20f, jawTipX = 0.96f, jawTipY = 0.20f,
            earX = 0.73f, earY = 0.06f
        ),
        // 2: Kangal (322x320)
        BreedRigSpec(
            aspect = 322f / 320f,
            tailX = 0.21f, tailY = 0.36f,
            nHipX = 0.21f, nHipY = 0.54f, nHockX = 0.15f, nHockY = 0.76f,
            fHipX = 0.35f, fHipY = 0.58f, fHockX = 0.31f, fHockY = 0.76f,
            nShX = 0.62f, nShY = 0.56f, nElbX = 0.63f, nElbY = 0.77f,
            fShX = 0.76f, fShY = 0.58f, fElbX = 0.76f, fElbY = 0.77f,
            neckX = 0.70f, neckY = 0.34f,
            jawX = 0.83f, jawY = 0.25f, jawTipX = 0.96f, jawTipY = 0.25f,
            earX = 0.69f, earY = 0.07f
        ),
        // 3: Black Pit/Lab (322x320)
        BreedRigSpec(
            aspect = 322f / 320f,
            tailX = 0.24f, tailY = 0.46f,
            nHipX = 0.26f, nHipY = 0.54f, nHockX = 0.20f, nHockY = 0.78f,
            fHipX = 0.40f, fHipY = 0.58f, fHockX = 0.36f, fHockY = 0.78f,
            nShX = 0.63f, nShY = 0.56f, nElbX = 0.64f, nElbY = 0.78f,
            fShX = 0.78f, fShY = 0.58f, fElbX = 0.78f, fElbY = 0.78f,
            neckX = 0.72f, neckY = 0.34f,
            jawX = 0.81f, jawY = 0.24f, jawTipX = 0.96f, jawTipY = 0.24f,
            earX = 0.69f, earY = 0.06f
        ),
        // 4: Tri-Color Border Collie (344x320)
        BreedRigSpec(
            aspect = 344f / 320f,
            tailX = 0.20f, tailY = 0.52f,
            nHipX = 0.28f, nHipY = 0.58f, nHockX = 0.24f, nHockY = 0.80f,
            fHipX = 0.41f, fHipY = 0.62f, fHockX = 0.37f, fHockY = 0.80f,
            nShX = 0.63f, nShY = 0.58f, nElbX = 0.65f, nElbY = 0.80f,
            fShX = 0.77f, fShY = 0.60f, fElbX = 0.78f, fElbY = 0.80f,
            neckX = 0.75f, neckY = 0.36f,
            jawX = 0.84f, jawY = 0.26f, jawTipX = 0.97f, jawTipY = 0.255f,
            earX = 0.72f, earY = 0.08f
        ),
        // 5: Smooth Chow (270x320)
        BreedRigSpec(
            aspect = 270f / 320f,
            tailX = 0.21f, tailY = 0.39f,
            nHipX = 0.16f, nHipY = 0.58f, nHockX = 0.09f, nHockY = 0.80f,
            fHipX = 0.30f, fHipY = 0.62f, fHockX = 0.25f, fHockY = 0.80f,
            nShX = 0.62f, nShY = 0.60f, nElbX = 0.65f, nElbY = 0.80f,
            fShX = 0.77f, fShY = 0.62f, fElbX = 0.78f, fElbY = 0.80f,
            neckX = 0.72f, neckY = 0.38f,
            jawX = 0.82f, jawY = 0.28f, jawTipX = 0.95f, jawTipY = 0.28f,
            earX = 0.72f, earY = 0.09f
        )
    )
    private var bedBitmap: Bitmap? = null
    private var bedFrontBitmap: Bitmap? = null
    private var boneBitmap: Bitmap? = null
    private var spritesAttempted = false

    private fun ensureSpritesLoaded() {
        if (spritesAttempted) return
        val ctx = CompanionRuntimeBus.appContext ?: return
        spritesAttempted = true
        val res = ctx.resources
        bedBitmap = try { BitmapFactory.decodeResource(res, R.drawable.prop_dog_bed) } catch (_: Throwable) { null }
        bedFrontBitmap = try { BitmapFactory.decodeResource(res, R.drawable.prop_dog_bed_front) } catch (_: Throwable) { null }
        boneBitmap = try { BitmapFactory.decodeResource(res, R.drawable.prop_dog_bone) } catch (_: Throwable) { null }
    }

    private fun getBreedRig(breedIdx: Int): BreedRigBitmaps? {
        val idx = breedIdx.coerceIn(0, 5)
        val existing = rigCaches[idx]
        if (existing != null && !existing.sheet.isRecycled && !existing.torso.isRecycled) {
            return existing
        }
        val ctx = CompanionRuntimeBus.appContext ?: return null
        val sheet = try {
            BitmapFactory.decodeResource(ctx.resources, rigResIds[idx], rigDecodeOpts)
        } catch (_: Throwable) {
            null
        } ?: return null
        val cs = (sheet.width / RIG_COLS).coerceAtLeast(1)
        val torso = Bitmap.createBitmap(sheet, (5 % RIG_COLS) * cs, (5 / RIG_COLS) * cs, cs, cs)
        val bundle = BreedRigBitmaps(sheet, torso)
        rigCaches[idx] = bundle
        return bundle
    }

    // Unit-space gradients keyed to the 6 photographed dogs (cached to avoid draw-loop allocations)
    // 1. Blue-grey & rust-tan Doberman-point Great Dane
    private val greyDaneShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFF5D626A.toInt(), 0xFF454950.toInt(), 0xFF2E3137.toInt()), floatArrayOf(0f, 0.58f, 1f), Shader.TileMode.CLAMP)
    private val greyDaneDarkShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFF474B53.toInt(), 0xFF282B31.toInt()), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)

    // 2. Glossy Black Great Dane w/ narrow white sternum stripe & red collar
    private val blackDaneShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFF353942.toInt(), 0xFF1A1D22.toInt(), 0xFF0C0E11.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    private val blackDaneDarkShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFF1E2127.toInt(), 0xFF090B0E.toInt()), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)

    // 3. Kangal w/ pale oatmeal-buff saddle & white collar/legs
    private val kangalShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFFE2D4B5.toInt(), 0xFFCBB894.toInt(), 0xFFA89470.toInt()), floatArrayOf(0f, 0.62f, 1f), Shader.TileMode.CLAMP)
    private val kangalDarkShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFFB39F7B.toInt(), 0xFF836F4F.toInt()), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)

    // 4. Compact Glossy Black Pit/Lab w/ small white chest tuft & blue tag
    private val pitLabShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFF343840.toInt(), 0xFF191C21.toInt(), 0xFF0D0F13.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    private val pitLabDarkShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFF1C1F25.toInt(), 0xFF0A0C0F.toInt()), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)

    // 5. Rich Chocolate/Red Tri-Color Border Collie (mahogany brown, copper tan points, white ruff/socks)
    private val collieShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFF7D4C30.toInt(), 0xFF59321D.toInt(), 0xFF3B2012.toInt()), floatArrayOf(0f, 0.58f, 1f), Shader.TileMode.CLAMP)
    private val collieDarkShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFF59331E.toInt(), 0xFF331B0E.toInt()), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)

    // 6. Golden-Fawn / Sable Chow Mix w/ bold black muzzle mask & silver tag
    private val chowShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFFDDB67A.toInt(), 0xFFBD8F52.toInt(), 0xFF8C6333.toInt()), floatArrayOf(0f, 0.60f, 1f), Shader.TileMode.CLAMP)
    private val chowDarkShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFFA97B42.toInt(), 0xFF775126.toInt()), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)

    private val shadowGradient = RadialGradient(0f, 0f, 1f, intArrayOf(0x88000000.toInt(), 0x33000000.toInt(), 0x00000000), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)

    private fun mainShader(breed: DogBreed): LinearGradient = when (breed) {
        DogBreed.GREY_GREAT_DANE -> greyDaneShader
        DogBreed.BLACK_GREAT_DANE -> blackDaneShader
        DogBreed.KANGAL -> kangalShader
        DogBreed.BLACK_PIT_LAB -> pitLabShader
        DogBreed.TRICOLOR_BORDER_COLLIE -> collieShader
        DogBreed.SMOOTH_CHOW -> chowShader
    }

    private fun darkShader(breed: DogBreed): LinearGradient = when (breed) {
        DogBreed.GREY_GREAT_DANE -> greyDaneDarkShader
        DogBreed.BLACK_GREAT_DANE -> blackDaneDarkShader
        DogBreed.KANGAL -> kangalDarkShader
        DogBreed.BLACK_PIT_LAB -> pitLabDarkShader
        DogBreed.TRICOLOR_BORDER_COLLIE -> collieDarkShader
        DogBreed.SMOOTH_CHOW -> chowDarkShader
    }

    fun drawDogBedBack(canvas: Canvas, bed: DogBedProp, baseUnit: Float) {
        if (!bed.active) return
        ensureSpritesLoaded()
        val w = baseUnit * 2.55f
        val h = baseUnit * 0.68f

        // Soft contact shadow
        matrix.reset()
        matrix.setScale(w * 0.56f, h * 0.28f)
        matrix.postTranslate(bed.x, bed.y + h * 0.05f)
        shadowGradient.setLocalMatrix(matrix)
        shadowPaint.shader = shadowGradient
        canvas.drawOval(bed.x - w * 0.56f, bed.y - h * 0.14f, bed.x + w * 0.56f, bed.y + h * 0.24f, shadowPaint)

        val bmp = bedBitmap
        if (bmp != null) {
            val drawW = baseUnit * 2.45f
            val drawH = drawW * (bmp.height.toFloat() / bmp.width.toFloat().coerceAtLeast(1f))
            srcRect.set(0, 0, bmp.width, bmp.height)
            dstRect.set(bed.x - drawW * 0.5f, bed.y - drawH * 0.92f, bed.x + drawW * 0.5f, bed.y + drawH * 0.08f)
            spritePaint.alpha = 255
            canvas.drawBitmap(bmp, srcRect, dstRect, spritePaint)
            return
        }

        // Outer bolsters (quilted slate-taupe canvas)
        propPaint.shader = null
        propPaint.color = 0xFF474E59.toInt()
        rect.set(bed.x - w * 0.5f, bed.y - h * 0.85f, bed.x + w * 0.5f, bed.y + h * 0.08f)
        canvas.drawRoundRect(rect, h * 0.42f, h * 0.42f, propPaint)

        // Side raised bolster rim
        propPaint.color = 0xFF5D6674.toInt()
        rect.set(bed.x - w * 0.48f, bed.y - h * 0.92f, bed.x + w * 0.48f, bed.y - h * 0.18f)
        canvas.drawRoundRect(rect, h * 0.45f, h * 0.45f, propPaint)

        // Inner plush cushion
        propPaint.color = 0xFFD9CDBA.toInt()
        rect.set(bed.x - w * 0.37f, bed.y - h * 0.72f, bed.x + w * 0.37f, bed.y - h * 0.16f)
        canvas.drawRoundRect(rect, h * 0.32f, h * 0.32f, propPaint)

        // Inner quilt seam lines
        propPaint.color = 0xFFBDAF9A.toInt()
        propPaint.strokeWidth = max(1.4f, baseUnit * 0.025f)
        propPaint.style = Paint.Style.STROKE
        canvas.drawLine(bed.x - w * 0.14f, bed.y - h * 0.65f, bed.x - w * 0.16f, bed.y - h * 0.22f, propPaint)
        canvas.drawLine(bed.x + w * 0.14f, bed.y - h * 0.65f, bed.x + w * 0.16f, bed.y - h * 0.22f, propPaint)
        propPaint.style = Paint.Style.FILL
    }

    fun drawDogBedFrontRim(canvas: Canvas, bed: DogBedProp, baseUnit: Float) {
        if (!bed.active) return
        ensureSpritesLoaded()
        val frontBmp = bedFrontBitmap ?: return
        val fullBmp = bedBitmap ?: frontBmp
        val drawW = baseUnit * 2.45f
        val drawH = drawW * (fullBmp.height.toFloat() / fullBmp.width.toFloat().coerceAtLeast(1f))
        srcRect.set(0, 0, frontBmp.width, frontBmp.height)
        dstRect.set(bed.x - drawW * 0.5f, bed.y - drawH * 0.92f, bed.x + drawW * 0.5f, bed.y + drawH * 0.08f)
        spritePaint.alpha = 255
        canvas.drawBitmap(frontBmp, srcRect, dstRect, spritePaint)
    }

    fun drawDogBed(canvas: Canvas, bed: DogBedProp, baseUnit: Float) {
        drawDogBedBack(canvas, bed, baseUnit)
        drawDogBedFrontRim(canvas, bed, baseUnit)
    }

    fun drawDirtHole(canvas: Canvas, hole: DirtHoleProp, clods: Array<DirtClodParticle>, baseUnit: Float) {
        if (!hole.active || hole.alpha <= 0.01f) return
        val a = (hole.alpha * 255f).toInt().coerceIn(0, 255)
        val rx = baseUnit * (0.42f + 0.36f * hole.depth)
        val ry = baseUnit * (0.14f + 0.09f * hole.depth)

        // Dark excavated pit
        propPaint.shader = null
        propPaint.color = Color.argb(a, 34, 24, 17)
        rect.set(hole.x - rx, hole.y - ry * 0.65f, hole.x + rx, hole.y + ry * 0.65f)
        canvas.drawOval(rect, propPaint)

        // Inner earth rim
        propPaint.color = Color.argb(a, 78, 54, 37)
        rect.set(hole.x - rx * 1.10f, hole.y + ry * 0.15f, hole.x + rx * 1.10f, hole.y + ry * 0.95f)
        canvas.drawOval(rect, propPaint)

        // Exposed bone resting inside if discovered
        if (hole.hasBone && hole.boneRemaining > 0.05f) {
            drawBone(canvas, hole.x + rx * 0.10f, hole.y - ry * 0.1f, -14f, baseUnit * 0.26f * hole.boneRemaining, hole.alpha)
        }

        // Flying dirt clods
        propPaint.color = Color.argb(a, 86, 58, 39)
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
        val rx = baseUnit * (0.34f * mark.size)
        val ry = baseUnit * (0.095f * mark.size)
        propPaint.shader = null
        propPaint.color = Color.argb(a, 224, 186, 48)
        rect.set(mark.x - rx, mark.y - ry, mark.x + rx, mark.y + ry)
        canvas.drawOval(rect, propPaint)
        propPaint.color = Color.argb((a * 0.55f).toInt().coerceIn(0, 255), 248, 225, 118)
        rect.set(mark.x - rx * 0.55f, mark.y - ry * 0.48f, mark.x + rx * 0.25f, mark.y + ry * 0.25f)
        canvas.drawOval(rect, propPaint)
    }

    fun drawDog(canvas: Canvas, dog: DogRenderState, baseUnit: Float) {
        ensureSpritesLoaded()
        val hScale = dog.breed.heightScale
        val lScale = dog.breed.lengthScale
        val bulk = dog.breed.bulkScale
        val legLen = baseUnit * 0.88f * hScale
        val bodyLen = baseUnit * 1.18f * lScale
        val chestR = baseUnit * 0.34f * bulk * hScale.coerceAtMost(1.24f)
        val hipR = baseUnit * 0.27f * bulk * hScale.coerceAtMost(1.22f)

        // Ground shadow projected under dog (nestled on bed cushion when inside bed)
        val shadowCenterY = if (dog.inBed) {
            dog.y - baseUnit * 0.22f
        } else {
            dog.groundY + dog.laneOffsetY + baseUnit * 0.04f
        }
        val airHeight = if (dog.inBed) 0f else max(0f, dog.groundY - dog.y)
        val shadowScale = (1f - airHeight / (baseUnit * 2.6f)).coerceIn(0.45f, 1f) * (if (dog.inBed) 0.72f else 1f)
        val shadowRx = bodyLen * 0.66f * shadowScale
        val shadowRy = baseUnit * 0.13f * shadowScale
        matrix.reset()
        matrix.setScale(shadowRx, shadowRy)
        matrix.postTranslate(dog.x, shadowCenterY)
        shadowGradient.setLocalMatrix(matrix)
        shadowPaint.shader = shadowGradient
        canvas.drawOval(
            dog.x - shadowRx,
            shadowCenterY - shadowRy,
            dog.x + shadowRx,
            shadowCenterY + shadowRy * 1.2f,
            shadowPaint
        )

        // Render 60-120 FPS articulated 2D cutout rig (with hinged jaw, flexible torso & alternating legs)
        val breedIdx = dog.breed.ordinal.coerceIn(0, 5)
        val rigBmp = getBreedRig(breedIdx)
        if (rigBmp != null) {
            drawArticulatedDog(canvas, dog, rigBmp, rigSpecs[breedIdx], baseUnit)
            return
        }

        if (dog.action == DogAction.SLEEP) {
            drawSleepingDog(canvas, dog, bodyLen, chestR, baseUnit)
            return
        }

        // Compute stance geometry
        val chestHOffset: Float
        val hipHOffset: Float
        when (dog.action) {
            DogAction.PLAY_BOW -> {
                chestHOffset = legLen * 0.36f
                hipHOffset = legLen * 0.96f
            }
            DogAction.DIG -> {
                chestHOffset = legLen * 0.62f
                hipHOffset = legLen * 0.96f
            }
            DogAction.CHEW_BONE -> {
                chestHOffset = legLen * 0.28f
                hipHOffset = legLen * 0.24f
            }
            else -> {
                val breath = sin(dog.breathPhase) * baseUnit * 0.015f
                chestHOffset = legLen + breath
                hipHOffset = legLen + breath * 0.7f
            }
        }

        canvas.save()
        canvas.translate(dog.x, dog.y)
        canvas.scale(dog.facing, 1f)
        if (abs(dog.bodyPitchDeg) > 0.2f) {
            canvas.rotate(dog.bodyPitchDeg, 0f, -legLen * 0.65f)
        }

        val shoulderX = bodyLen * 0.34f
        val shoulderY = -chestHOffset
        val hipX = -bodyLen * 0.38f
        val hipY = -hipHOffset

        // Configure gradient shaders in local torso bounds
        val mainSh = mainShader(dog.breed)
        val darkSh = darkShader(dog.breed)
        matrix.reset()
        matrix.setScale(bodyLen * 0.62f, chestR * 1.15f)
        matrix.postTranslate(0f, (shoulderY + hipY) * 0.5f)
        mainSh.setLocalMatrix(matrix)
        darkSh.setLocalMatrix(matrix)

        furPaint.shader = mainSh
        frontLimbPaint.shader = mainSh
        backLimbPaint.shader = darkSh

        val isLyingChew = dog.action == DogAction.CHEW_BONE
        // 1. Far-side legs (behind torso)
        val stride = dog.stridePhase
        if (isLyingChew) {
            drawLyingLegs(canvas, dog.breed, shoulderX, shoulderY, hipX, hipY, backLimbPaint, baseUnit, isFarSide = true)
        } else {
            val backLegSwing = strideAngleForAction(dog.action, stride + 3.14f, dog.digPhase, isFront = false, isFar = true, dog.peeStreamProgress)
            val frontLegSwing = strideAngleForAction(dog.action, stride, dog.digPhase, isFront = true, isFar = true, dog.peeStreamProgress)
            drawHindLeg(canvas, dog.breed, hipX, hipY, hipHOffset, backLegSwing, backLimbPaint, baseUnit, dog.action == DogAction.PEE)
            drawFrontLeg(canvas, dog.breed, shoulderX, shoulderY, chestHOffset, frontLegSwing, backLimbPaint, baseUnit, digLift = if (dog.action == DogAction.DIG) max(0f, -sin(dog.digPhase)) else 0f)
        }

        // 2. Tail
        drawTail(canvas, dog, hipX, hipY, bodyLen, chestR, furPaint, baseUnit)

        // 3. Pee stream if Chow is marking
        if (dog.action == DogAction.PEE && dog.peeStreamProgress > 0.05f) {
            drawPeeStream(canvas, hipX + bodyLen * 0.04f, hipY + chestR * 0.45f, dog.peeTargetX, 0f, dog.peeStreamProgress, baseUnit)
        }

        // 4. Anatomical Torso (deep ribcage -> tucked flank -> muscular croup)
        drawTorso(canvas, dog.breed, shoulderX, shoulderY, hipX, hipY, bodyLen, chestR, hipR)

        // 5. Head, Neck, Ears, Face, Markings, Mouth/Bone
        drawNeckAndHead(canvas, dog, shoulderX, shoulderY, bodyLen, chestR, mainSh, baseUnit)

        // 6. Near-side legs (in front of torso)
        if (isLyingChew) {
            drawLyingLegs(canvas, dog.breed, shoulderX, shoulderY, hipX, hipY, frontLimbPaint, baseUnit, isFarSide = false)
        } else {
            val backNearSwing = strideAngleForAction(dog.action, stride, dog.digPhase, isFront = false, isFar = false, dog.peeStreamProgress)
            val frontNearSwing = strideAngleForAction(dog.action, stride + 3.14f, dog.digPhase, isFront = true, isFar = false, dog.peeStreamProgress)
            val liftHindForPee = if (dog.action == DogAction.PEE) dog.peeStreamProgress.coerceIn(0f, 1f) else 0f
            drawHindLeg(canvas, dog.breed, hipX, hipY, hipHOffset, backNearSwing, frontLimbPaint, baseUnit, peeLift = liftHindForPee)
            drawFrontLeg(canvas, dog.breed, shoulderX, shoulderY, chestHOffset, frontNearSwing, frontLimbPaint, baseUnit, digLift = if (dog.action == DogAction.DIG) max(0f, sin(dog.digPhase)) else 0f)
        }

        canvas.restore()
    }

    fun computeMouthWorldPosition(dog: DogRenderState, baseUnit: Float) {
        val breedIdx = dog.breed.ordinal.coerceIn(0, 5)
        val spec = rigSpecs[breedIdx]
        val targetH = baseUnit * 1.40f * dog.breed.heightScale
        val drawH = targetH / 0.88f
        val drawW = drawH
        val fitH = if (spec.aspect >= 1f) 0.88f / spec.aspect else 0.88f
        val fitW = if (spec.aspect >= 1f) 0.88f else 0.88f * spec.aspect
        val fitX = (1f - fitW) * 0.5f
        val fitY = 0.94f - fitH
        val tipLocalX = -drawW * 0.5f + (fitX + spec.jawTipX * fitW) * drawW
        val tipLocalY = -drawH * 0.94f + (fitY + spec.jawTipY * fitH) * drawH + dog.crouchAmount * drawH * 0.05f
        val faceSign = if (dog.facing >= 0f) 1f else -1f
        dog.mouthWorldX = dog.x + faceSign * tipLocalX
        dog.mouthWorldY = dog.y + dog.laneOffsetY + tipLocalY
    }

    fun drawToy(canvas: Canvas, toy: DogToyProp, baseUnit: Float) {
        if (!toy.active) return
        ensureSpritesLoaded()
        when (toy.type) {
            ToyType.TENNIS_BALL -> {
                val r = baseUnit * 0.125f
                // Subtle shadow if close to floor
                canvas.save()
                canvas.translate(toy.x, toy.y)
                canvas.rotate(toy.rotationDeg)
                canvas.drawCircle(0f, 0f, r, ballYellowPaint)
                canvas.drawCircle(r * 0.14f, r * 0.16f, r * 0.82f, ballShadePaint)
                canvas.drawCircle(-r * 0.10f, -r * 0.12f, r * 0.78f, ballYellowPaint)
                ballSeamPaint.strokeWidth = max(1.4f, baseUnit * 0.032f)
                rect.set(-r * 0.95f, -r * 0.55f, r * 0.95f, r * 0.55f)
                canvas.drawArc(rect, -35f, 160f, false, ballSeamPaint)
                canvas.restore()
            }
            ToyType.ROPE_TUG -> {
                val ax = toy.endAx
                val ay = toy.endAy
                val bx = toy.endBx
                val by = toy.endBy
                val dx = bx - ax
                val dy = by - ay
                val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
                val midX = (ax + bx) * 0.5f
                val midY = (ay + by) * 0.5f + max(0f, baseUnit * 0.12f - abs(dx) * 0.04f)
                val thick = max(2.6f, baseUnit * 0.075f)

                ropeOutlinePaint.strokeWidth = thick * 1.48f
                ropeCreamPaint.strokeWidth = thick * 1.05f
                ropeStrandPaint.strokeWidth = max(1.3f, thick * 0.34f)
                ropeTasselPaint.strokeWidth = max(1.1f, thick * 0.24f)
                ropeKnotStrokePaint.strokeWidth = max(1.2f, thick * 0.28f)

                // Soft rope spline body + crisp outline
                path.reset()
                path.moveTo(ax, ay)
                path.quadTo(midX, midY, bx, by)
                canvas.drawPath(path, ropeOutlinePaint)
                canvas.drawPath(path, ropeCreamPaint)

                // Braided diagonal helix twists along the bezier curve
                val steps = 9
                for (i in 1 until steps) {
                    val t = i.toFloat() / steps.toFloat()
                    val omt = 1f - t
                    val cx = omt * omt * ax + 2f * omt * t * midX + t * t * bx
                    val cy = omt * omt * ay + 2f * omt * t * midY + t * t * by
                    val tx = (2f * omt * (midX - ax) + 2f * t * (bx - midX)) / len
                    val ty = (2f * omt * (midY - ay) + 2f * t * (by - midY)) / len
                    val nx = -ty
                    val ny = tx
                    val hw = thick * 0.44f
                    val sl = thick * 0.28f
                    canvas.drawLine(cx - nx * hw - tx * sl, cy - ny * hw - ty * sl, cx + nx * hw + tx * sl, cy + ny * hw + ty * sl, ropeStrandPaint)
                }

                // Frayed cotton tassels + double-loop knots at both ends
                val endDirAx = -(midX - ax) / hypot((midX - ax).toDouble(), (midY - ay).toDouble()).toFloat().coerceAtLeast(1f)
                val endDirAy = -(midY - ay) / hypot((midX - ax).toDouble(), (midY - ay).toDouble()).toFloat().coerceAtLeast(1f)
                val endDirBx = (bx - midX) / hypot((bx - midX).toDouble(), (by - midY).toDouble()).toFloat().coerceAtLeast(1f)
                val endDirBy = (by - midY) / hypot((bx - midX).toDouble(), (by - midY).toDouble()).toFloat().coerceAtLeast(1f)
                val knotR = thick * 0.78f
                val tLen = thick * 1.45f

                for (f in -1..1) {
                    val spread = f * 0.42f
                    val fax = ax + endDirAx * tLen - endDirAy * tLen * spread
                    val fay = ay + endDirAy * tLen + endDirAx * tLen * spread
                    canvas.drawLine(ax, ay, fax, fay, ropeOutlinePaint)
                    canvas.drawLine(ax, ay, fax, fay, ropeTasselPaint)
                    val fbx = bx + endDirBx * tLen - endDirBy * tLen * spread
                    val fby = by + endDirBy * tLen + endDirBx * tLen * spread
                    canvas.drawLine(bx, by, fbx, fby, ropeOutlinePaint)
                    canvas.drawLine(bx, by, fbx, fby, ropeTasselPaint)
                }

                canvas.drawCircle(ax, ay, knotR, ropeKnotPaint)
                canvas.drawCircle(ax, ay, knotR, ropeKnotStrokePaint)
                canvas.drawCircle(bx, by, knotR, ropeKnotPaint)
                canvas.drawCircle(bx, by, knotR, ropeKnotStrokePaint)
            }
            ToyType.SQUEAKY_PLUSH -> {
                val rx = baseUnit * 0.22f
                val ry = baseUnit * 0.12f
                val squash = 1f + sin(toy.tugPullPhase * 12f) * 0.12f
                plushInkPaint.strokeWidth = max(1.5f, baseUnit * 0.04f)
                canvas.save()
                canvas.translate(toy.x, toy.y)
                canvas.rotate(toy.rotationDeg)
                canvas.scale(squash, 1f / squash)
                // Cute squeaky plush bone-star bunny!
                rect.set(-rx, -ry, rx, ry)
                canvas.drawRoundRect(rect, ry * 0.9f, ry * 0.9f, plushTealPaint)
                canvas.drawRoundRect(rect, ry * 0.9f, ry * 0.9f, plushInkPaint)
                rect.set(-rx * 0.52f, -ry * 0.58f, rx * 0.52f, ry * 0.58f)
                canvas.drawOval(rect, plushBellyPaint)
                // Little plush ears on left end
                canvas.drawCircle(-rx * 0.65f, -ry * 0.78f, ry * 0.44f, plushTealPaint)
                canvas.drawCircle(-rx * 0.65f, -ry * 0.78f, ry * 0.44f, plushInkPaint)
                canvas.drawCircle(rx * 0.55f, -ry * 0.12f, ry * 0.18f, plushInkPaint)
                if (toy.squeakFlash > 0.08f) {
                    barkWavePaint.strokeWidth = max(1.4f, baseUnit * 0.045f)
                    barkWavePaint.alpha = (toy.squeakFlash * 220f).toInt().coerceIn(0, 255)
                    canvas.drawLine(0f, -ry * 1.4f, -rx * 0.3f, -ry * 2.1f, barkWavePaint)
                    canvas.drawLine(rx * 0.35f, -ry * 1.4f, rx * 0.75f, -ry * 2.0f, barkWavePaint)
                }
                canvas.restore()
            }
        }
    }

    private fun drawArticulatedDog(
        canvas: Canvas,
        dog: DogRenderState,
        rigBmp: BreedRigBitmaps,
        spec: BreedRigSpec,
        baseUnit: Float
    ) {
        val sheet = rigBmp.sheet
        val cellSize = (sheet.width / RIG_COLS).coerceAtLeast(1)

        // Sleeping pose: draw curled cell 13 smoothly nestled in open-screen dog bed
        if (dog.action == DogAction.SLEEP) {
            val bedFitScale = if (dog.inBed) 1f - dog.bedSettlePhase.coerceIn(0f, 1f) * 0.08f else 1f
            val breath = 1f + sin(dog.sleepBreathPhase) * 0.022f
            val targetH = min(baseUnit * 1.40f * dog.breed.heightScale * 0.82f * bedFitScale, baseUnit * 1.02f)
            val drawH = targetH / 0.88f
            val drawW = drawH
            val faceSign = if (dog.facing >= 0f) 1f else -1f
            val bedPocketOffsetY = if (dog.inBed) -baseUnit * 0.35f * dog.bedSettlePhase.coerceIn(0f, 1f) else dog.laneOffsetY

            canvas.save()
            canvas.translate(dog.x, dog.y + bedPocketOffsetY)
            canvas.scale(faceSign, breath)
            srcRect.set((13 % RIG_COLS) * cellSize, (13 / RIG_COLS) * cellSize, (13 % RIG_COLS + 1) * cellSize, (13 / RIG_COLS + 1) * cellSize)
            dstRect.set(-drawW * 0.5f, -drawH * 0.94f, drawW * 0.5f, drawH * 0.06f)
            spritePaint.alpha = 255
            canvas.drawBitmap(sheet, srcRect, dstRect, spritePaint)

            val zFaceSign = if (dog.facing >= 0f) 1f else -1f
            zzzPaint.textSize = baseUnit * 0.22f
            for (i in 0..2) {
                val t = ((dog.zzzPhase + i * 0.33f) % 1f)
                val a = ((1f - t) * 215f).toInt().coerceIn(0, 255)
                zzzPaint.color = Color.argb(a, 240, 246, 255)
                canvas.save()
                canvas.translate(drawW * 0.24f + baseUnit * t * 0.2f, -targetH * 0.72f - baseUnit * (0.18f + t * 0.55f))
                canvas.scale(zFaceSign, 1f)
                canvas.drawText("z", 0f, 0f, zzzPaint)
                canvas.restore()
            }
            canvas.restore()
            return
        }

        val targetH = baseUnit * 1.40f * dog.breed.heightScale
        val drawH = targetH / 0.88f
        val drawW = drawH
        val fitH = if (spec.aspect >= 1f) 0.88f / spec.aspect else 0.88f
        val fitW = if (spec.aspect >= 1f) 0.88f else 0.88f * spec.aspect
        val fitX = (1f - fitW) * 0.5f
        val fitY = 0.94f - fitH

        fun lx(u: Float): Float = -drawW * 0.5f + (fitX + u * fitW) * drawW
        fun ly(v: Float): Float = -drawH * 0.94f + (fitY + v * fitH) * drawH

        // Continuous 60-120 FPS inverse/forward joint kinematics driven smoothly by motion & state
        val sp = dog.stridePhase
        val gB = dog.gaitBlend.coerceIn(0f, 1f)
        val walkSwingAmp = 22f + gB * 18f
        val walkMoveAmt = if (dog.action == DogAction.WALK || dog.action == DogAction.RUN ||
            dog.action == DogAction.DRAG_BED || dog.action == DogAction.CARRY_TOY
        ) {
            min(1f, abs(dog.smoothVx) / (baseUnit * 0.55f).coerceAtLeast(1f))
        } else 0f

        var bodyPitchDeg = dog.smoothTiltDeg + dog.crouchAmount * 10f - dog.brakeLean * 7f
        var verticalBob = 0f
        var tailDeg = sin(dog.tailPhase) * 14f
        var neckDeg = dog.headLookPitchDeg * 0.55f - bodyPitchDeg * 0.4f
        var earDeg = sin(dog.tailPhase * 0.6f) * 4f
        var nHUp = 0f; var nHLo = 0f; var fHUp = 0f; var fHLo = 0f
        var nFUp = 0f; var nFLo = 0f; var fFUp = 0f; var fFLo = 0f

        when (dog.action) {
            DogAction.DIG -> {
                // Rapid alternating front-paw clawing strokes + forward shoulder crouch!
                val dA = sin(dog.digPhase)
                val dB = sin(dog.digPhase + 3.1415927f)
                bodyPitchDeg = 13f + dA * 2.2f
                verticalBob = baseUnit * 0.06f
                nFUp = -24f + dA * 26f
                nFLo = 26f + max(0f, -dA) * 34f
                fFUp = -24f + dB * 26f
                fFLo = 26f + max(0f, -dB) * 34f
                nHUp = 10f
                fHUp = 12f
                neckDeg = 16f + dA * 4f
                earDeg = 12f + dA * 6f
                tailDeg = 16f + sin(dog.digPhase * 0.5f) * 14f
            }
            DogAction.PLAY_BOW -> {
                bodyPitchDeg = 16f
                verticalBob = baseUnit * 0.05f
                nFUp = -30f; nFLo = 46f
                fFUp = -26f; fFLo = 44f
                nHUp = 14f; fHUp = 14f
                neckDeg = -10f
                tailDeg = 22f + sin(dog.tailPhase * 1.4f) * 16f
            }
            DogAction.TUG_WAR -> {
                // Braced lean-back tug stance + rhythmic head shakes!
                val pullWave = sin(dog.stridePhase * 1.8f + dog.tailPhase)
                bodyPitchDeg = -11f - abs(pullWave) * 4f
                verticalBob = baseUnit * 0.03f
                nFUp = -26f; nFLo = 18f; fFUp = -22f; fFLo = 16f
                nHUp = -16f; nHLo = 14f; fHUp = -12f; fHLo = 12f
                neckDeg = 6f + sin(dog.digPhase * 2.2f) * 10f
                earDeg = sin(dog.digPhase * 2.2f) * 14f
                tailDeg = 12f + sin(dog.tailPhase * 1.5f) * 14f
            }
            DogAction.JUMP -> {
                bodyPitchDeg = dog.bodyPitchDeg
                nFUp = -34f; nFLo = 22f; fFUp = -28f; fFLo = 26f
                nHUp = 36f; nHLo = 12f; fHUp = 30f; fHLo = 16f
                earDeg = -14f
            }
            else -> {
                if (walkMoveAmt > 0.05f) {
                    val fNear = sin(sp)
                    val fFar = sin(sp + if (gB > 0.55f) 0.55f else 3.1415927f)
                    val hNear = sin(sp + if (gB > 0.55f) 2.55f else 2.2f)
                    val hFar = sin(sp + if (gB > 0.55f) 3.10f else 5.34f)

                    nFUp = fNear * walkSwingAmp * walkMoveAmt
                    nFLo = (max(0f, -cos(sp)) * 34f - max(0f, fNear) * 12f) * walkMoveAmt
                    fFUp = fFar * walkSwingAmp * walkMoveAmt
                    fFLo = (max(0f, -cos(sp + 3.14f)) * 34f - max(0f, fFar) * 12f) * walkMoveAmt

                    nHUp = hNear * (walkSwingAmp * 0.92f) * walkMoveAmt
                    nHLo = (max(0f, cos(sp + 2.2f)) * 22f) * walkMoveAmt
                    fHUp = hFar * (walkSwingAmp * 0.92f) * walkMoveAmt
                    fHLo = (max(0f, cos(sp + 5.34f)) * 22f) * walkMoveAmt

                    verticalBob = -abs(sin(sp)) * baseUnit * (0.045f + gB * 0.055f) * walkMoveAmt
                    bodyPitchDeg += sin(sp) * (2.5f + gB * 4.5f) * walkMoveAmt
                    earDeg += cos(sp) * (5f + gB * 8f) * walkMoveAmt
                }
            }
        }

        // Expressive Barking overlay (works standalone OR excitedly mid-play!):
        // Opens hinged jaw, perks head & ears, pulls stomach sharply inward!
        val bp = dog.barkPulse.coerceIn(0f, 1f)
        val jawDeg = (dog.jawOpen.coerceIn(0f, 1f) * 32f).coerceIn(0f, 34f)
        if (bp > 0.02f) {
            neckDeg -= bp * 12f
            earDeg -= bp * 14f
            bodyPitchDeg -= bp * 4.5f
            tailDeg += sin(dog.tailPhase * 1.6f) * 10f * bp
        }

        // Turnaround smooth squash-flip without hard 1-frame snap
        val turnT = dog.turnProgress.coerceIn(0f, 1f)
        val rawTurnScaleX = if (turnT < 0.999f) {
            val cosV = cos(turnT * 3.1415927f)
            val sign = if (cosV >= 0f) 1f else -1f
            sign * max(0.30f, abs(cosV)) * (if (dog.turnStartFacing >= 0f) 1f else -1f)
        } else {
            if (dog.facing >= 0f) 1f else -1f
        }
        val hopY = if (turnT < 0.999f) -sin(turnT * 3.1415927f) * baseUnit * 0.14f else 0f

        val breathMult = if (dog.action == DogAction.IDLE) 1f + sin(dog.breathPhase) * 0.015f else 1f
        val squashY = ((1f - dog.landSquash * 0.10f) * breathMult).coerceIn(0.85f, 1.08f)
        val squashX = 1f / squashY.coerceAtLeast(0.78f)
        val crouchLiftY = dog.crouchAmount * drawH * 0.05f

        canvas.save()
        canvas.translate(dog.x, dog.y + dog.laneOffsetY + verticalBob + hopY + crouchLiftY)
        canvas.scale(rawTurnScaleX * squashX, squashY)
        canvas.rotate(bodyPitchDeg, 0f, ly(0.55f))

        dstRect.set(-drawW * 0.5f, -drawH * 0.94f, drawW * 0.5f, drawH * 0.06f)
        spritePaint.alpha = 255

        // Helper inline draw for sheet cell index rotated around pivot
        fun drawPart(cellIdx: Int, px: Float, py: Float, deg: Float) {
            canvas.save()
            if (abs(deg) > 0.15f) canvas.rotate(deg, px, py)
            val col = cellIdx % RIG_COLS
            val row = cellIdx / RIG_COLS
            srcRect.set(col * cellSize, row * cellSize, (col + 1) * cellSize, (row + 1) * cellSize)
            canvas.drawBitmap(sheet, srcRect, dstRect, spritePaint)
            canvas.restore()
        }

        // 1. Tail
        drawPart(0, lx(spec.tailX), ly(spec.tailY), tailDeg)

        // 2. Far Hind Leg (upper -> lower child)
        canvas.save()
        canvas.rotate(fHUp, lx(spec.fHipX), ly(spec.fHipY))
        drawPart(1, 0f, 0f, 0f)
        drawPart(2, lx(spec.fHockX), ly(spec.fHockY), fHLo)
        canvas.restore()

        // 3. Far Front Leg (upper -> lower child)
        canvas.save()
        canvas.rotate(fFUp, lx(spec.fShX), ly(spec.fShY))
        drawPart(3, 0f, 0f, 0f)
        drawPart(4, lx(spec.fElbX), ly(spec.fElbY), fFLo)
        canvas.restore()

        // 4. Flexible Torso Mesh (pulls lower stomach inward during barks + breathes!)
        val tuck = dog.stomachTuck.coerceIn(0f, 1f)
        val breathSwell = sin(dog.breathPhase) * 0.014f * drawH
        var vi = 0
        for (r in 0..MESH_ROWS) {
            val fy = r.toFloat() / MESH_ROWS.toFloat()
            val yBase = dstRect.top + fy * drawH
            for (c in 0..MESH_COLS) {
                val fx = c.toFloat() / MESH_COLS.toFloat()
                val xBase = dstRect.left + fx * drawW
                val bellySpan = sin(Math.PI.toFloat() * ((fx - 0.24f) / 0.52f).coerceIn(0f, 1f))
                val lowerWeight = ((fy - 0.36f) / 0.64f).coerceIn(0f, 1f)
                val stomachPull = bellySpan * lowerWeight * tuck * drawH * 0.095f
                torsoMeshVerts[vi++] = xBase + stomachPull * 0.14f
                torsoMeshVerts[vi++] = yBase - stomachPull + lowerWeight * bellySpan * breathSwell
            }
        }
        canvas.drawBitmapMesh(rigBmp.torso, MESH_COLS, MESH_ROWS, torsoMeshVerts, 0, null, 0, spritePaint)

        // 5. Near Hind Leg
        canvas.save()
        canvas.rotate(nHUp, lx(spec.nHipX), ly(spec.nHipY))
        drawPart(6, 0f, 0f, 0f)
        drawPart(7, lx(spec.nHockX), ly(spec.nHockY), nHLo)
        canvas.restore()

        // 6. Near Front Leg
        canvas.save()
        canvas.rotate(nFUp, lx(spec.nShX), ly(spec.nShY))
        drawPart(8, 0f, 0f, 0f)
        drawPart(9, lx(spec.nElbX), ly(spec.nElbY), nFLo)
        canvas.restore()

        // 7. Articulated Head, Hinged Jaw, Inner Mouth/Tongue, Held Toy/Bone, Ear & Bark Waves
        canvas.save()
        canvas.rotate(neckDeg, lx(spec.neckX), ly(spec.neckY))
        val jx = lx(spec.jawX)
        val jy = ly(spec.jawY)
        val tipX = lx(spec.jawTipX)
        val tipY = ly(spec.jawTipY)

        if (jawDeg > 3.5f) {
            val openFrac = (jawDeg / 32f).coerceIn(0f, 1f)
            val cavityW = (tipX - jx).coerceAtLeast(baseUnit * 0.18f) * 0.85f
            val cavityH = baseUnit * 0.13f * openFrac
            rect.set(jx, jy - cavityH * 0.25f, jx + cavityW, jy + cavityH * 1.15f)
            canvas.drawOval(rect, mouthInnerPaint)
            rect.set(jx + cavityW * 0.25f, jy + cavityH * 0.35f, jx + cavityW * 0.88f, jy + cavityH * 1.05f)
            canvas.drawOval(rect, mouthTonguePaint)
            // Small upper canine tip
            canvas.drawCircle(jx + cavityW * 0.72f, jy + cavityH * 0.12f, max(1.2f, baseUnit * 0.028f), toothPaint)
        }

        // Sandwiched toy / bone inside jaws!
        if (dog.hasBoneInMouth) {
            drawBone(canvas, tipX + baseUnit * 0.04f, tipY + baseUnit * 0.04f, 14f, baseUnit * 0.30f, 1f)
        } else if (dog.holdingToy) {
            if (dog.heldToyType == ToyType.TENNIS_BALL) {
                val br = baseUnit * 0.125f
                val bx = tipX - br * 0.15f
                val by = tipY + br * 0.25f
                canvas.drawCircle(bx, by, br, ballYellowPaint)
                ballSeamPaint.strokeWidth = max(1.3f, baseUnit * 0.030f)
                rect.set(bx - br * 0.9f, by - br * 0.5f, bx + br * 0.9f, by + br * 0.5f)
                canvas.drawArc(rect, -30f, 150f, false, ballSeamPaint)
            } else if (dog.heldToyType == ToyType.SQUEAKY_PLUSH) {
                val rx = baseUnit * 0.20f
                val ry = baseUnit * 0.11f
                canvas.save()
                canvas.translate(tipX + rx * 0.15f, tipY + ry * 0.25f)
                canvas.rotate(18f + sin(dog.digPhase * 2f) * 24f)
                rect.set(-rx, -ry, rx, ry)
                canvas.drawRoundRect(rect, ry * 0.9f, ry * 0.9f, plushTealPaint)
                canvas.restore()
            }
        }

        drawPart(11, jx, jy, jawDeg)
        drawPart(10, 0f, 0f, 0f)
        drawPart(12, lx(spec.earX), ly(spec.earY), earDeg)

        if (bp > 0.18f) {
            barkWavePaint.strokeWidth = max(1.5f, baseUnit * 0.048f)
            barkWavePaint.alpha = (bp * 225f).toInt().coerceIn(0, 255)
            val wx = tipX + baseUnit * 0.14f
            val wy = tipY - baseUnit * 0.04f
            for (k in 0..1) {
                val rW = baseUnit * (0.14f + k * 0.13f + (1f - bp) * 0.12f)
                rect.set(wx - rW * 0.4f, wy - rW, wx + rW, wy + rW)
                canvas.drawArc(rect, -42f, 84f, false, barkWavePaint)
            }
        }
        canvas.restore()

        canvas.restore()
    }

    companion object {
        private const val RIG_COLS = 4
        private const val MESH_COLS = 4
        private const val MESH_ROWS = 3
    }

    private fun strideAngleForAction(
        action: DogAction,
        phase: Float,
        digPhase: Float,
        isFront: Boolean,
        isFar: Boolean,
        peeAmt: Float
    ): Float = when (action) {
        DogAction.WALK -> sin(phase) * (if (isFront) 0.42f else 0.46f)
        DogAction.RUN -> sin(phase + if (isFront) 0f else 0.9f) * (if (isFront) 0.78f else 0.85f)
        DogAction.JUMP -> if (isFront) -0.58f else 0.64f
        DogAction.PLAY_BOW -> if (isFront) -0.65f else 0.14f
        DogAction.DIG -> if (isFront) (-0.42f + sin(digPhase + if (isFar) 0f else 2.8f) * 0.52f) else 0.08f
        DogAction.PEE -> if (!isFront && !isFar) -0.95f * peeAmt else 0.05f
        else -> 0.04f * (if (isFar) -1f else 1f)
    }

    private fun drawTorso(
        canvas: Canvas,
        breed: DogBreed,
        sx: Float,
        sy: Float,
        hx: Float,
        hy: Float,
        bodyLen: Float,
        chestR: Float,
        hipR: Float
    ) {
        val neckBaseY = sy - chestR * 0.55f
        val backMidY = (sy + hy) * 0.5f - chestR * 0.42f
        val croupY = hy - hipR * 0.52f
        val tuckRatio = when (breed) {
            DogBreed.GREY_GREAT_DANE, DogBreed.BLACK_GREAT_DANE -> 0.34f
            DogBreed.SMOOTH_CHOW -> 0.68f
            DogBreed.TRICOLOR_BORDER_COLLIE -> 0.48f
            else -> 0.50f
        }
        val waistY = (sy + hy) * 0.5f + chestR * tuckRatio
        val chestBottomY = sy + chestR * 0.88f

        path.reset()
        path.moveTo(sx + chestR * 0.58f, sy + chestR * 0.05f)
        // Top of shoulders and spine to croup
        path.cubicTo(
            sx + chestR * 0.25f, neckBaseY,
            (sx + hx) * 0.52f, backMidY,
            hx - hipR * 0.35f, croupY
        )
        // Curved rump down to rear flank
        path.cubicTo(
            hx - hipR * 0.98f, hy - hipR * 0.10f,
            hx - hipR * 0.88f, hy + hipR * 0.55f,
            hx + hipR * 0.15f, hy + hipR * 0.62f
        )
        // Tucked belly up into deep brisket/chest
        path.cubicTo(
            (sx + hx) * 0.45f, waistY,
            sx + chestR * 0.10f, chestBottomY + chestR * 0.12f,
            sx + chestR * 0.68f, sy + chestR * 0.42f
        )
        path.close()
        canvas.drawPath(path, furPaint)

        // Subtle underbelly rim shading for volume
        bellyShadowPaint.shader = null
        bellyShadowPaint.color = 0x2A000000
        canvas.save()
        canvas.clipPath(path)
        canvas.drawOval(hx - hipR, (sy + hy) * 0.5f + chestR * 0.22f, sx + chestR, chestBottomY + chestR * 0.55f, bellyShadowPaint)

        // Breed-specific torso & chest markings matching the 6 photographed dogs
        when (breed) {
            DogBreed.GREY_GREAT_DANE -> {
                // Warm fawn-rust tan breast patches below shoulders
                tanMarkingPaint.shader = null
                tanMarkingPaint.color = 0xFFC99056.toInt()
                canvas.drawOval(sx + chestR * 0.25f, sy + chestR * 0.16f, sx + chestR * 0.85f, sy + chestR * 0.78f, tanMarkingPaint)
            }
            DogBreed.BLACK_GREAT_DANE -> {
                // Slim vertical white sternum blaze matching photo
                markingPaint.shader = null
                markingPaint.color = 0xFFF3F2EE.toInt()
                blazePath.reset()
                blazePath.moveTo(sx + chestR * 0.68f, sy - chestR * 0.05f)
                blazePath.cubicTo(sx + chestR * 0.84f, sy + chestR * 0.25f, sx + chestR * 0.62f, sy + chestR * 0.78f, sx + chestR * 0.34f, sy + chestR * 0.82f)
                blazePath.cubicTo(sx + chestR * 0.50f, sy + chestR * 0.42f, sx + chestR * 0.48f, sy + chestR * 0.12f, sx + chestR * 0.68f, sy - chestR * 0.05f)
                blazePath.close()
                canvas.drawPath(blazePath, markingPaint)
            }
            DogBreed.BLACK_PIT_LAB -> {
                // Compact low white chest spot between front legs
                markingPaint.shader = null
                markingPaint.color = 0xFFF1F0EC.toInt()
                canvas.drawOval(sx + chestR * 0.28f, sy + chestR * 0.40f, sx + chestR * 0.68f, sy + chestR * 0.82f, markingPaint)
            }
            DogBreed.KANGAL -> {
                // Wide bright white collar & white chest/underbelly transition
                markingPaint.shader = null
                markingPaint.color = 0xFFF4F2EC.toInt()
                canvas.drawOval(sx - chestR * 0.18f, sy - chestR * 0.78f, sx + chestR * 0.96f, sy + chestR * 0.96f, markingPaint)
                canvas.drawOval(hx - hipR * 0.1f, (sy + hy) * 0.5f + chestR * 0.15f, sx + chestR * 0.6f, chestBottomY + chestR * 0.45f, markingPaint)
            }
            DogBreed.TRICOLOR_BORDER_COLLIE -> {
                // Lush feathered white neck ruff & chest apron + copper-tan trim
                markingPaint.shader = null
                markingPaint.color = 0xFFF6F5F1.toInt()
                canvas.drawOval(sx + chestR * 0.05f, sy - chestR * 0.64f, sx + chestR * 0.94f, sy + chestR * 0.96f, markingPaint)
                tanMarkingPaint.shader = null
                tanMarkingPaint.color = 0xFFC57B3A.toInt()
                canvas.drawOval(sx - chestR * 0.08f, sy + chestR * 0.32f, sx + chestR * 0.45f, sy + chestR * 0.82f, tanMarkingPaint)
                canvas.drawOval(hx - hipR * 0.36f, hy + hipR * 0.24f, hx + hipR * 0.24f, hy + hipR * 0.68f, tanMarkingPaint)
            }
            DogBreed.SMOOTH_CHOW -> {
                // Creamy pale-gold feathered chest ruff & feathery belly fringe
                markingPaint.shader = null
                markingPaint.color = 0xFFEAD2A6.toInt()
                canvas.drawOval(sx - chestR * 0.10f, sy - chestR * 0.58f, sx + chestR * 0.94f, sy + chestR * 0.88f, markingPaint)
                canvas.drawOval(hx - hipR * 0.2f, (sy + hy) * 0.5f + chestR * 0.25f, sx + chestR * 0.6f, chestBottomY + chestR * 0.40f, markingPaint)
            }
        }
        canvas.restore()
    }

    private fun drawFrontLeg(
        canvas: Canvas,
        breed: DogBreed,
        sx: Float,
        sy: Float,
        groundDist: Float,
        swingRad: Float,
        paint: Paint,
        baseUnit: Float,
        digLift: Float
    ) {
        val pawThickness = baseUnit * 0.12f * breed.bulkScale
        val upperLen = groundDist * 0.48f
        val lowerLen = groundDist * 0.48f - digLift * baseUnit * 0.28f
        val elbowX = sx - sin(swingRad) * upperLen * 0.35f + upperLen * 0.06f
        val elbowY = sy + cos(swingRad) * upperLen
        val wristX = elbowX + sin(swingRad * 1.15f) * lowerLen * 0.72f
        val wristY = min(0f - pawThickness * 0.35f, elbowY + cos(swingRad * 0.55f) * lowerLen)

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND

        // Upper arm / leg color transitions per breed (Kangal white legs, Grey Dane rust-tan forearms)
        paint.strokeWidth = pawThickness * 1.65f
        if (breed == DogBreed.KANGAL) {
            markingPaint.shader = null
            markingPaint.color = 0xFFEFECE4.toInt()
            markingPaint.style = Paint.Style.STROKE
            markingPaint.strokeCap = Paint.Cap.ROUND
            markingPaint.strokeWidth = pawThickness * 1.62f
            canvas.drawLine(sx - pawThickness * 0.25f, sy + pawThickness * 0.4f, elbowX, elbowY, markingPaint)
            markingPaint.strokeWidth = pawThickness * 1.12f
            canvas.drawLine(elbowX, elbowY, wristX, wristY, markingPaint)
            markingPaint.style = Paint.Style.FILL
            paint.style = Paint.Style.FILL
            drawPaw(canvas, breed, wristX, wristY, pawThickness, markingPaint, isFront = true)
            return
        }

        canvas.drawLine(sx - pawThickness * 0.25f, sy + pawThickness * 0.4f, elbowX, elbowY, paint)
        when (breed) {
            DogBreed.GREY_GREAT_DANE -> {
                tanMarkingPaint.shader = null
                tanMarkingPaint.color = 0xFFC99056.toInt()
                tanMarkingPaint.style = Paint.Style.STROKE
                tanMarkingPaint.strokeCap = Paint.Cap.ROUND
                tanMarkingPaint.strokeWidth = pawThickness * 1.14f
                canvas.drawLine(elbowX, elbowY, wristX, wristY, tanMarkingPaint)
                tanMarkingPaint.style = Paint.Style.FILL
                paint.style = Paint.Style.FILL
                drawPaw(canvas, breed, wristX, wristY, pawThickness, tanMarkingPaint, isFront = true)
                return
            }
            DogBreed.TRICOLOR_BORDER_COLLIE -> {
                markingPaint.shader = null
                markingPaint.color = 0xFFF5F4F0.toInt()
                markingPaint.style = Paint.Style.STROKE
                markingPaint.strokeCap = Paint.Cap.ROUND
                markingPaint.strokeWidth = pawThickness * 1.12f
                canvas.drawLine(elbowX, elbowY, wristX, wristY, markingPaint)
                markingPaint.style = Paint.Style.FILL
            }
            DogBreed.SMOOTH_CHOW -> {
                markingPaint.shader = null
                markingPaint.color = 0xFFE6CBA0.toInt()
                markingPaint.style = Paint.Style.STROKE
                markingPaint.strokeCap = Paint.Cap.ROUND
                markingPaint.strokeWidth = pawThickness * 1.16f
                canvas.drawLine(elbowX, elbowY, wristX, wristY, markingPaint)
                markingPaint.style = Paint.Style.FILL
            }
            else -> {
                paint.strokeWidth = pawThickness * 1.12f
                canvas.drawLine(elbowX, elbowY, wristX, wristY, paint)
            }
        }
        paint.style = Paint.Style.FILL

        // Paw pad & toes
        drawPaw(canvas, breed, wristX, wristY, pawThickness, paint, isFront = true)
    }

    private fun drawHindLeg(
        canvas: Canvas,
        breed: DogBreed,
        hx: Float,
        hy: Float,
        groundDist: Float,
        swingRad: Float,
        paint: Paint,
        baseUnit: Float,
        isFarPee: Boolean = false,
        peeLift: Float = 0f
    ) {
        val pawThickness = baseUnit * 0.125f * breed.bulkScale
        val thighLen = groundDist * 0.52f
        val hockLen = groundDist * 0.46f

        if (peeLift > 0.05f && !isFarPee) {
            // Cocked hind leg outward/upward for Chow territory marking
            val kneeX = hx + thighLen * 0.42f * peeLift
            val kneeY = hy + thighLen * 0.35f * (1f - 0.55f * peeLift)
            val pawX = kneeX - hockLen * 0.28f
            val pawY = kneeY + hockLen * 0.48f
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = pawThickness * 1.95f
            canvas.drawLine(hx, hy, kneeX, kneeY, paint)
            markingPaint.shader = null
            markingPaint.color = 0xFFE6CBA0.toInt()
            markingPaint.style = Paint.Style.STROKE
            markingPaint.strokeCap = Paint.Cap.ROUND
            markingPaint.strokeWidth = pawThickness * 1.12f
            canvas.drawLine(kneeX, kneeY, pawX, pawY, markingPaint)
            markingPaint.style = Paint.Style.FILL
            paint.style = Paint.Style.FILL
            drawPaw(canvas, breed, pawX, pawY, pawThickness, markingPaint, isFront = false)
            return
        }

        // Realistic dog stifle-to-hock S-angulation
        val stifleX = hx + thighLen * 0.26f + sin(swingRad) * thighLen * 0.42f
        val stifleY = hy + thighLen * 0.58f
        val hockX = stifleX - thighLen * 0.28f + sin(swingRad) * thighLen * 0.25f
        val hockY = stifleY + hockLen * 0.42f
        val pawX = hockX + thighLen * 0.12f + sin(swingRad) * hockLen * 0.45f
        val pawY = min(0f - pawThickness * 0.35f, hockY + hockLen * 0.52f)

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = pawThickness * 2.15f
        canvas.drawLine(hx - pawThickness * 0.25f, hy + pawThickness * 0.2f, stifleX, stifleY, paint)
        paint.strokeWidth = pawThickness * 1.45f
        canvas.drawLine(stifleX, stifleY, hockX, hockY, paint)

        when (breed) {
            DogBreed.GREY_GREAT_DANE -> {
                tanMarkingPaint.shader = null
                tanMarkingPaint.color = 0xFFC99056.toInt()
                tanMarkingPaint.style = Paint.Style.STROKE
                tanMarkingPaint.strokeCap = Paint.Cap.ROUND
                tanMarkingPaint.strokeWidth = pawThickness * 1.08f
                canvas.drawLine(hockX, hockY, pawX, pawY, tanMarkingPaint)
                tanMarkingPaint.style = Paint.Style.FILL
                paint.style = Paint.Style.FILL
                drawPaw(canvas, breed, pawX, pawY, pawThickness, tanMarkingPaint, isFront = false)
                return
            }
            DogBreed.KANGAL -> {
                markingPaint.shader = null
                markingPaint.color = 0xFFEFECE4.toInt()
                markingPaint.style = Paint.Style.STROKE
                markingPaint.strokeCap = Paint.Cap.ROUND
                markingPaint.strokeWidth = pawThickness * 1.08f
                canvas.drawLine(hockX, hockY, pawX, pawY, markingPaint)
                markingPaint.style = Paint.Style.FILL
                paint.style = Paint.Style.FILL
                drawPaw(canvas, breed, pawX, pawY, pawThickness, markingPaint, isFront = false)
                return
            }
            DogBreed.SMOOTH_CHOW -> {
                markingPaint.shader = null
                markingPaint.color = 0xFFE6CBA0.toInt()
                markingPaint.style = Paint.Style.STROKE
                markingPaint.strokeCap = Paint.Cap.ROUND
                markingPaint.strokeWidth = pawThickness * 1.08f
                canvas.drawLine(hockX, hockY, pawX, pawY, markingPaint)
                markingPaint.style = Paint.Style.FILL
                paint.style = Paint.Style.FILL
                drawPaw(canvas, breed, pawX, pawY, pawThickness, markingPaint, isFront = false)
                return
            }
            else -> {
                paint.strokeWidth = pawThickness * 1.05f
                canvas.drawLine(hockX, hockY, pawX, pawY, paint)
            }
        }
        paint.style = Paint.Style.FILL

        drawPaw(canvas, breed, pawX, pawY, pawThickness, paint, isFront = false)
    }

    private fun drawLyingLegs(
        canvas: Canvas,
        breed: DogBreed,
        sx: Float,
        sy: Float,
        hx: Float,
        hy: Float,
        paint: Paint,
        baseUnit: Float,
        isFarSide: Boolean
    ) {
        val pawThickness = baseUnit * 0.12f * breed.bulkScale
        val offset = if (isFarSide) baseUnit * 0.10f else 0f
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = pawThickness * 1.25f
        // Front leg extended forward holding bone
        canvas.drawLine(sx, sy + pawThickness * 0.6f, sx + baseUnit * 0.52f + offset, -pawThickness * 0.35f, paint)
        // Hind leg tucked back on ground
        canvas.drawLine(hx, hy + pawThickness * 0.4f, hx - baseUnit * 0.28f + offset, -pawThickness * 0.35f, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawPaw(
        canvas: Canvas,
        breed: DogBreed,
        px: Float,
        py: Float,
        pawThickness: Float,
        legPaint: Paint,
        isFront: Boolean
    ) {
        if (breed == DogBreed.TRICOLOR_BORDER_COLLIE) {
            // Crisp white Collie paws with tan upper hocks
            tanMarkingPaint.shader = null
            tanMarkingPaint.color = 0xFFC57B3A.toInt()
            canvas.drawCircle(px - pawThickness * 0.1f, py - pawThickness * 0.7f, pawThickness * 0.56f, tanMarkingPaint)
            markingPaint.shader = null
            markingPaint.color = 0xFFF4F3EE.toInt()
            rect.set(px - pawThickness * 0.45f, py - pawThickness * 0.22f, px + pawThickness * 1.05f, py + pawThickness * 0.52f)
            canvas.drawOval(rect, markingPaint)
        } else {
            rect.set(px - pawThickness * 0.42f, py - pawThickness * 0.20f, px + pawThickness * (if (isFront) 1.05f else 0.92f), py + pawThickness * 0.52f)
            canvas.drawOval(rect, legPaint)
        }
    }

    private fun drawTail(
        canvas: Canvas,
        dog: DogRenderState,
        hx: Float,
        hy: Float,
        bodyLen: Float,
        chestR: Float,
        paint: Paint,
        baseUnit: Float
    ) {
        val wag = sin(dog.tailPhase) * baseUnit * (if (dog.action == DogAction.PLAY_BOW || dog.action == DogAction.RUN) 0.26f else 0.14f)
        val startX = hx - bodyLen * 0.18f
        val startY = hy - chestR * 0.28f
        tailPath.reset()
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND

        when (dog.breed) {
            DogBreed.SMOOTH_CHOW -> {
                // High plumed golden-cream curled tail resting forward over back
                paint.shader = null
                paint.color = 0xFFE7CE9F.toInt()
                paint.strokeWidth = baseUnit * 0.18f
                tailPath.moveTo(startX, startY)
                tailPath.cubicTo(
                    startX - baseUnit * 0.26f, startY - baseUnit * 0.38f,
                    startX + baseUnit * 0.12f, startY - baseUnit * 0.52f + wag * 0.4f,
                    startX + baseUnit * 0.28f, startY - baseUnit * 0.28f + wag * 0.3f
                )
                canvas.drawPath(tailPath, paint)
            }
            DogBreed.KANGAL -> {
                // Pale oatmeal-cream crescent curled tail over croup
                paint.shader = null
                paint.color = 0xFFEADEC4.toInt()
                paint.strokeWidth = baseUnit * 0.135f
                tailPath.moveTo(startX, startY)
                tailPath.cubicTo(
                    startX - baseUnit * 0.35f, startY - baseUnit * 0.42f,
                    startX - baseUnit * 0.18f, startY - baseUnit * 0.72f + wag * 0.5f,
                    startX + baseUnit * 0.16f, startY - baseUnit * 0.58f + wag * 0.4f
                )
                canvas.drawPath(tailPath, paint)
            }
            DogBreed.TRICOLOR_BORDER_COLLIE -> {
                // Lush feathery chocolate-mahogany brush tail with cream-white plume underneath & tip
                paint.strokeWidth = baseUnit * 0.16f
                val tipX = startX - baseUnit * 0.66f
                val tipY = startY + baseUnit * 0.18f + wag
                tailPath.moveTo(startX, startY)
                tailPath.quadTo(startX - baseUnit * 0.36f, startY + baseUnit * 0.18f + wag * 0.4f, tipX, tipY)
                canvas.drawPath(tailPath, paint)
                markingPaint.shader = null
                markingPaint.color = 0xFFF5F4EF.toInt()
                markingPaint.style = Paint.Style.STROKE
                markingPaint.strokeCap = Paint.Cap.ROUND
                markingPaint.strokeWidth = baseUnit * 0.08f
                canvas.drawLine(startX - baseUnit * 0.14f, startY + baseUnit * 0.09f, tipX, tipY + baseUnit * 0.05f, markingPaint)
                markingPaint.style = Paint.Style.FILL
                canvas.drawCircle(tipX, tipY, baseUnit * 0.085f, markingPaint)
            }
            else -> {
                // Sleek tapered hound/lab whip tail
                paint.strokeWidth = baseUnit * 0.10f * dog.breed.heightScale.coerceAtMost(1.25f)
                val tipX = startX - baseUnit * 0.56f * dog.breed.lengthScale.coerceAtMost(1.25f)
                val tipY = startY - baseUnit * 0.22f + wag
                tailPath.moveTo(startX, startY)
                tailPath.quadTo(startX - baseUnit * 0.26f, startY - baseUnit * 0.08f + wag * 0.35f, tipX, tipY)
                canvas.drawPath(tailPath, paint)
            }
        }
        paint.style = Paint.Style.FILL
    }

    private fun drawNeckAndHead(
        canvas: Canvas,
        dog: DogRenderState,
        sx: Float,
        sy: Float,
        bodyLen: Float,
        chestR: Float,
        mainSh: LinearGradient,
        baseUnit: Float
    ) {
        val hScale = dog.breed.heightScale
        val neckLen = baseUnit * 0.46f * hScale.coerceAtMost(1.25f)
        val headPivotX = sx + chestR * 0.52f
        val headPivotY = sy - chestR * 0.22f

        val neckTopX = headPivotX + neckLen * 0.34f
        val neckTopY = headPivotY - neckLen * 0.72f

        // Muscular neck connecting chest to skull
        path.reset()
        path.moveTo(sx + chestR * 0.12f, sy - chestR * 0.58f)
        path.lineTo(neckTopX - chestR * 0.22f, neckTopY - chestR * 0.12f)
        path.lineTo(neckTopX + chestR * 0.34f, neckTopY + chestR * 0.30f)
        path.lineTo(sx + chestR * 0.78f, sy + chestR * 0.30f)
        path.close()
        furPaint.shader = mainSh
        canvas.drawPath(path, furPaint)

        // Wide neck collars / ruffs matching photographed dogs
        when (dog.breed) {
            DogBreed.KANGAL -> {
                markingPaint.shader = null
                markingPaint.color = 0xFFF4F2EC.toInt()
                canvas.drawOval(sx + chestR * 0.12f, neckTopY + chestR * 0.06f, sx + chestR * 0.96f, sy + chestR * 0.26f, markingPaint)
            }
            DogBreed.TRICOLOR_BORDER_COLLIE -> {
                markingPaint.shader = null
                markingPaint.color = 0xFFF6F5F1.toInt()
                canvas.drawOval(sx + chestR * 0.18f, neckTopY + chestR * 0.08f, sx + chestR * 0.94f, sy + chestR * 0.28f, markingPaint)
            }
            DogBreed.SMOOTH_CHOW -> {
                markingPaint.shader = null
                markingPaint.color = 0xFFE9CFA0.toInt()
                canvas.drawOval(neckTopX - chestR * 0.40f, neckTopY - chestR * 0.18f, neckTopX + chestR * 0.58f, sy + chestR * 0.24f, markingPaint)
            }
            else -> {}
        }

        // Authentic collars & tags from user photos (Red collar on Black Dane, green tracker on Grey Dane, blue tag on Pit/Lab, silver tag on Chow)
        drawCollarAndTag(canvas, dog.breed, sx, sy, neckTopX, neckTopY, chestR, baseUnit)

        // Head group with pitch rotation (for sniffing/digging/looking up)
        canvas.save()
        canvas.translate(neckTopX + chestR * 0.08f, neckTopY + chestR * 0.04f)
        canvas.rotate(dog.headPitchDeg)

        val craniumR = baseUnit * 0.24f * (0.85f + 0.20f * hScale) * dog.breed.bulkScale.coerceAtMost(1.12f)
        val muzzleLen = when (dog.breed) {
            DogBreed.GREY_GREAT_DANE, DogBreed.BLACK_GREAT_DANE -> craniumR * 1.48f
            DogBreed.KANGAL, DogBreed.BLACK_PIT_LAB -> craniumR * 1.18f
            DogBreed.TRICOLOR_BORDER_COLLIE -> craniumR * 1.24f
            DogBreed.SMOOTH_CHOW -> craniumR * 0.90f
        }
        val muzzleDepth = when (dog.breed) {
            DogBreed.GREY_GREAT_DANE, DogBreed.BLACK_GREAT_DANE -> craniumR * 0.72f
            DogBreed.KANGAL, DogBreed.BLACK_PIT_LAB -> craniumR * 0.74f
            DogBreed.SMOOTH_CHOW -> craniumR * 0.78f
            DogBreed.TRICOLOR_BORDER_COLLIE -> craniumR * 0.54f
        }

        // Far ear behind cranium
        drawEar(canvas, dog.breed, craniumR, isFar = true, stridePhase = dog.stridePhase, action = dog.action)

        // Cranium dome
        canvas.drawCircle(0f, 0f, craniumR, furPaint)

        // Anatomical muzzle & lower jaw
        val muzzleBaseY = -muzzleDepth * 0.14f
        rect.set(craniumR * 0.30f, muzzleBaseY, craniumR * 0.45f + muzzleLen, muzzleBaseY + muzzleDepth * 0.85f)
        canvas.drawRoundRect(rect, muzzleDepth * 0.35f, muzzleDepth * 0.35f, furPaint)

        // Hinged lower jaw (pants/chews/drags)
        val jawDrop = dog.jawOpen * craniumR * 0.34f
        canvas.save()
        canvas.translate(craniumR * 0.35f, muzzleBaseY + muzzleDepth * 0.65f)
        canvas.rotate(dog.jawOpen * 18f)
        rect.set(0f, -muzzleDepth * 0.16f, muzzleLen * 0.88f, muzzleDepth * 0.28f)
        canvas.drawRoundRect(rect, muzzleDepth * 0.15f, muzzleDepth * 0.15f, furPaint)
        if (dog.jawOpen > 0.22f && !dog.hasBoneInMouth) {
            tonguePaint.shader = null
            tonguePaint.color = if (dog.breed == DogBreed.SMOOTH_CHOW) 0xFF3E3556.toInt() else 0xFFE67782.toInt()
            canvas.drawOval(muzzleLen * 0.25f, muzzleDepth * 0.02f, muzzleLen * 0.82f, muzzleDepth * 0.44f, tonguePaint)
        }
        canvas.restore()

        // Authentic face & muzzle markings matching the 6 photographed dogs
        when (dog.breed) {
            DogBreed.GREY_GREAT_DANE -> {
                // Warm rust-tan eyebrow pips & warm tan lower muzzle/cheek trim
                tanMarkingPaint.shader = null
                tanMarkingPaint.color = 0xFFC99056.toInt()
                canvas.drawOval(craniumR * 0.24f, -craniumR * 0.48f, craniumR * 0.56f, -craniumR * 0.30f, tanMarkingPaint)
                canvas.drawOval(craniumR * 0.26f, muzzleBaseY + muzzleDepth * 0.38f, craniumR * 0.45f + muzzleLen * 0.85f, muzzleBaseY + muzzleDepth * 0.90f, tanMarkingPaint)
            }
            DogBreed.KANGAL -> {
                // Charcoal eye-mask smudge with frosted pale grey-white muzzle bridge
                maskPaint.shader = null
                maskPaint.color = 0xFF3A3532.toInt()
                rect.set(craniumR * 0.28f, -craniumR * 0.38f, craniumR * 0.72f, craniumR * 0.08f)
                canvas.drawOval(rect, maskPaint)
                markingPaint.shader = null
                markingPaint.color = 0xFFE8E4DC.toInt()
                rect.set(craniumR * 0.46f, muzzleBaseY - muzzleDepth * 0.02f, craniumR * 0.45f + muzzleLen, muzzleBaseY + muzzleDepth * 0.82f)
                canvas.drawRoundRect(rect, muzzleDepth * 0.32f, muzzleDepth * 0.32f, markingPaint)
            }
            DogBreed.TRICOLOR_BORDER_COLLIE -> {
                // Crisp white blaze & white muzzle + warm copper-tan cheek & eyebrow point
                markingPaint.shader = null
                markingPaint.color = 0xFFF6F5F1.toInt()
                canvas.drawOval(craniumR * 0.38f, muzzleBaseY + muzzleDepth * 0.05f, craniumR * 0.46f + muzzleLen, muzzleBaseY + muzzleDepth * 0.86f, markingPaint)
                canvas.drawOval(craniumR * 0.30f, -craniumR * 0.55f, craniumR * 0.70f, -craniumR * 0.10f, markingPaint)
                tanMarkingPaint.shader = null
                tanMarkingPaint.color = 0xFFC57B3A.toInt()
                canvas.drawOval(craniumR * 0.22f, -craniumR * 0.48f, craniumR * 0.54f, -craniumR * 0.30f, tanMarkingPaint)
                canvas.drawCircle(craniumR * 0.06f, craniumR * 0.28f, craniumR * 0.30f, tanMarkingPaint)
            }
            DogBreed.SMOOTH_CHOW -> {
                // Unmistakable jet-black muzzle mask + dark eye rim shadows + small white chin tuft
                maskPaint.shader = null
                maskPaint.color = 0xFF161515.toInt()
                rect.set(craniumR * 0.32f, muzzleBaseY - muzzleDepth * 0.14f, craniumR * 0.47f + muzzleLen, muzzleBaseY + muzzleDepth * 0.90f)
                canvas.drawRoundRect(rect, muzzleDepth * 0.38f, muzzleDepth * 0.38f, maskPaint)
                canvas.drawCircle(craniumR * 0.40f, -craniumR * 0.18f, craniumR * 0.26f, maskPaint)
                markingPaint.shader = null
                markingPaint.color = 0xFFF0EFEA.toInt()
                canvas.drawOval(craniumR * 0.30f, craniumR * 0.50f, craniumR * 0.65f, craniumR * 0.82f, markingPaint)
            }
            else -> {}
        }

        // Nose (warm liver-brown on the red Border Collie; wet glossy black on the other 5 dogs)
        val noseX = craniumR * 0.44f + muzzleLen * 0.95f
        val noseY = muzzleBaseY + muzzleDepth * 0.18f
        nosePaint.shader = null
        nosePaint.color = if (dog.breed == DogBreed.TRICOLOR_BORDER_COLLIE) 0xFF74443D.toInt() else 0xFF111316.toInt()
        canvas.drawOval(noseX - craniumR * 0.16f, noseY - craniumR * 0.12f, noseX + craniumR * 0.11f, noseY + craniumR * 0.13f, nosePaint)
        highlightPaint.shader = null
        highlightPaint.color = 0x88FFFFFF.toInt()
        canvas.drawCircle(noseX - craniumR * 0.04f, noseY - craniumR * 0.04f, craniumR * 0.045f, highlightPaint)

        // Bone held in mouth if carrying or chewing
        if (dog.hasBoneInMouth && jawDrop >= 0f) {
            drawBone(canvas, craniumR * 0.42f + muzzleLen * 0.72f, muzzleBaseY + muzzleDepth * 0.65f, 12f, craniumR * 1.45f, 1f)
        }

        // Realistic eye with iris (pale blue-grey on Grey Great Dane, warm amber-brown otherwise)
        val eyeX = craniumR * 0.40f
        val eyeY = -craniumR * 0.18f
        val eyeR = craniumR * 0.17f
        if (dog.blinkAmount > 0.75f) {
            eyePaint.shader = null
            eyePaint.color = 0xFF161618.toInt()
            eyePaint.strokeWidth = max(1.5f, craniumR * 0.08f)
            eyePaint.style = Paint.Style.STROKE
            canvas.drawLine(eyeX - eyeR, eyeY, eyeX + eyeR, eyeY, eyePaint)
            eyePaint.style = Paint.Style.FILL
        } else {
            eyePaint.shader = null
            eyePaint.color = when (dog.breed) {
                DogBreed.GREY_GREAT_DANE -> 0xFF9AAFC2.toInt()
                DogBreed.TRICOLOR_BORDER_COLLIE -> 0xFF7D4B24.toInt()
                else -> 0xFF4A2E14.toInt()
            }
            canvas.drawCircle(eyeX, eyeY, eyeR, eyePaint)
            eyePaint.color = 0xFF0E0F12.toInt()
            canvas.drawCircle(eyeX + eyeR * 0.10f, eyeY, eyeR * 0.58f, eyePaint)
            highlightPaint.color = 0xE8FFFFFF.toInt()
            canvas.drawCircle(eyeX - eyeR * 0.25f, eyeY - eyeR * 0.25f, eyeR * 0.30f, highlightPaint)
        }

        // Near ear in front
        drawEar(canvas, dog.breed, craniumR, isFar = false, stridePhase = dog.stridePhase, action = dog.action)

        canvas.restore()
    }

    private fun drawCollarAndTag(
        canvas: Canvas,
        breed: DogBreed,
        sx: Float,
        sy: Float,
        neckTopX: Float,
        neckTopY: Float,
        chestR: Float,
        baseUnit: Float
    ) {
        val midX = (sx + chestR * 0.46f + neckTopX) * 0.5f
        val midY = (sy - chestR * 0.14f + neckTopY + chestR * 0.12f) * 0.5f
        when (breed) {
            DogBreed.BLACK_GREAT_DANE -> {
                // Iconic crimson-red collar with metallic silver buckle loop
                collarPaint.shader = null
                collarPaint.color = 0xFFB82028.toInt()
                collarPaint.style = Paint.Style.STROKE
                collarPaint.strokeCap = Paint.Cap.ROUND
                collarPaint.strokeWidth = max(2.2f, chestR * 0.22f)
                canvas.drawLine(midX - chestR * 0.26f, midY - chestR * 0.16f, midX + chestR * 0.36f, midY + chestR * 0.22f, collarPaint)
                collarPaint.style = Paint.Style.FILL
                highlightPaint.shader = null
                highlightPaint.color = 0xFFD4DCE4.toInt()
                canvas.drawCircle(midX + chestR * 0.30f, midY + chestR * 0.20f, chestR * 0.11f, highlightPaint)
            }
            DogBreed.GREY_GREAT_DANE -> {
                // Dark collar with small mint-green GPS tag matching patio photo
                collarPaint.shader = null
                collarPaint.color = 0xFF1F242B.toInt()
                collarPaint.style = Paint.Style.STROKE
                collarPaint.strokeWidth = max(1.8f, chestR * 0.17f)
                canvas.drawLine(midX - chestR * 0.24f, midY - chestR * 0.14f, midX + chestR * 0.34f, midY + chestR * 0.20f, collarPaint)
                collarPaint.style = Paint.Style.FILL
                collarPaint.color = 0xFF5AC472.toInt()
                canvas.drawCircle(midX + chestR * 0.28f, midY + chestR * 0.26f, chestR * 0.12f, collarPaint)
            }
            DogBreed.BLACK_PIT_LAB -> {
                // Small cobalt-blue tag at front chest
                collarPaint.shader = null
                collarPaint.color = 0xFF3275D8.toInt()
                canvas.drawCircle(midX + chestR * 0.32f, midY + chestR * 0.26f, chestR * 0.12f, collarPaint)
            }
            DogBreed.SMOOTH_CHOW -> {
                // Small silver dog-bone/heart ID tag hanging under the chin
                highlightPaint.shader = null
                highlightPaint.color = 0xFFDADEE6.toInt()
                canvas.drawCircle(midX + chestR * 0.34f, midY + chestR * 0.34f, max(2f, baseUnit * 0.045f), highlightPaint)
            }
            else -> {}
        }
    }

    private fun drawEar(
        canvas: Canvas,
        breed: DogBreed,
        craniumR: Float,
        isFar: Boolean,
        stridePhase: Float,
        action: DogAction
    ) {
        val dx = if (isFar) craniumR * 0.16f else -craniumR * 0.18f
        val dy = if (isFar) -craniumR * 0.62f else -craniumR * 0.56f
        earPath.reset()
        maskPaint.shader = null
        maskPaint.color = when (breed) {
            DogBreed.KANGAL -> 0xFF28231F.toInt()
            DogBreed.GREY_GREAT_DANE -> if (isFar) 0xFF3B3F46.toInt() else 0xFF545962.toInt()
            DogBreed.BLACK_GREAT_DANE, DogBreed.BLACK_PIT_LAB -> if (isFar) 0xFF101216.toInt() else 0xFF20242B.toInt()
            DogBreed.TRICOLOR_BORDER_COLLIE -> if (isFar) 0xFF4B2917.toInt() else 0xFF6B3D24.toInt()
            DogBreed.SMOOTH_CHOW -> if (isFar) 0xFF8C6333.toInt() else 0xFFB8884A.toInt()
        }

        when (breed) {
            DogBreed.SMOOTH_CHOW -> {
                // Fluffy upright sable triangular ears with dark tips
                earPath.moveTo(dx - craniumR * 0.24f, dy + craniumR * 0.18f)
                earPath.lineTo(dx + craniumR * 0.04f, dy - craniumR * 0.56f)
                earPath.lineTo(dx + craniumR * 0.28f, dy + craniumR * 0.18f)
                earPath.close()
                canvas.drawPath(earPath, maskPaint)
                markingPaint.shader = null
                markingPaint.color = 0xFFF1E2C2.toInt()
                canvas.drawCircle(dx + craniumR * 0.05f, dy + craniumR * 0.02f, craniumR * 0.12f, markingPaint)
                return
            }
            DogBreed.TRICOLOR_BORDER_COLLIE -> {
                // Semi-prick mahogany ears with soft white feathering
                earPath.moveTo(dx - craniumR * 0.22f, dy + craniumR * 0.18f)
                earPath.lineTo(dx - craniumR * 0.04f, dy - craniumR * 0.58f)
                earPath.lineTo(dx + craniumR * 0.34f, dy - craniumR * 0.36f)
                earPath.lineTo(dx + craniumR * 0.22f, dy + craniumR * 0.16f)
                earPath.close()
                canvas.drawPath(earPath, maskPaint)
                markingPaint.shader = null
                markingPaint.color = 0xFFF5F3EC.toInt()
                canvas.drawCircle(dx + craniumR * 0.06f, dy - craniumR * 0.04f, craniumR * 0.11f, markingPaint)
                return
            }
            DogBreed.GREY_GREAT_DANE, DogBreed.BLACK_GREAT_DANE -> {
                // Large expressive floppy Dane ears (bounce outward slightly while running/jumping!)
                val earBounce = if (action == DogAction.RUN || action == DogAction.JUMP) {
                    (0.45f + 0.35f * sin(stridePhase)) * craniumR
                } else 0f
                earPath.moveTo(dx - craniumR * 0.20f, dy + craniumR * 0.08f)
                earPath.lineTo(dx + craniumR * 0.24f, dy + craniumR * 0.05f)
                earPath.lineTo(dx - craniumR * (0.06f + earBounce * 0.45f / craniumR), dy + craniumR * 1.16f - earBounce * 0.7f)
                earPath.close()
            }
            else -> {
                // Kangal / Pit-Lab drop rose/V-shaped ears
                earPath.moveTo(dx - craniumR * 0.18f, dy + craniumR * 0.05f)
                earPath.lineTo(dx + craniumR * 0.22f, dy + craniumR * 0.06f)
                earPath.lineTo(dx + craniumR * 0.06f, dy + craniumR * 0.88f)
                earPath.close()
            }
        }
        canvas.drawPath(earPath, maskPaint)
    }

    private fun drawSleepingDog(
        canvas: Canvas,
        dog: DogRenderState,
        bodyLen: Float,
        chestR: Float,
        baseUnit: Float
    ) {
        val curlW = bodyLen * 0.86f
        val curlH = chestR * 1.15f + sin(dog.sleepBreathPhase) * baseUnit * 0.025f
        val sh = mainShader(dog.breed)
        matrix.reset()
        matrix.setScale(curlW * 0.55f, curlH * 0.65f)
        matrix.postTranslate(dog.x, dog.y - curlH * 0.52f)
        sh.setLocalMatrix(matrix)
        furPaint.shader = sh

        // Curled torso loaf
        rect.set(dog.x - curlW * 0.5f, dog.y - curlH, dog.x + curlW * 0.5f, dog.y + curlH * 0.08f)
        canvas.drawRoundRect(rect, curlH * 0.52f, curlH * 0.52f, furPaint)

        // Curled sleeping collar/ruff detail
        when (dog.breed) {
            DogBreed.KANGAL, DogBreed.TRICOLOR_BORDER_COLLIE -> {
                markingPaint.shader = null
                markingPaint.color = 0xFFF4F2EC.toInt()
                canvas.drawCircle(dog.x + dog.facing * curlW * 0.16f, dog.y - curlH * 0.44f, chestR * 0.55f, markingPaint)
            }
            DogBreed.SMOOTH_CHOW -> {
                markingPaint.shader = null
                markingPaint.color = 0xFFE8CE9F.toInt()
                canvas.drawCircle(dog.x + dog.facing * curlW * 0.16f, dog.y - curlH * 0.44f, chestR * 0.58f, markingPaint)
            }
            DogBreed.BLACK_GREAT_DANE -> {
                collarPaint.shader = null
                collarPaint.color = 0xFFB82028.toInt()
                canvas.drawRect(dog.x + dog.facing * curlW * 0.15f - chestR * 0.1f, dog.y - curlH * 0.68f, dog.x + dog.facing * curlW * 0.15f + chestR * 0.1f, dog.y - curlH * 0.16f, collarPaint)
            }
            else -> {}
        }

        // Curled head resting on front paws
        val headX = dog.x + dog.facing * curlW * 0.28f
        val headY = dog.y - curlH * 0.42f
        val headR = chestR * 0.68f
        canvas.drawCircle(headX, headY, headR, furPaint)
        if (dog.breed == DogBreed.SMOOTH_CHOW) {
            maskPaint.shader = null
            maskPaint.color = 0xFF161515.toInt()
            canvas.drawCircle(headX + dog.facing * headR * 0.45f, headY + headR * 0.18f, headR * 0.36f, maskPaint)
        } else if (dog.breed == DogBreed.TRICOLOR_BORDER_COLLIE) {
            markingPaint.shader = null
            markingPaint.color = 0xFFF5F4F0.toInt()
            canvas.drawCircle(headX + dog.facing * headR * 0.45f, headY + headR * 0.18f, headR * 0.34f, markingPaint)
        }

        // Closed peaceful eyelid arc
        eyePaint.shader = null
        eyePaint.color = 0xFF151618.toInt()
        eyePaint.style = Paint.Style.STROKE
        eyePaint.strokeWidth = max(1.6f, baseUnit * 0.03f)
        canvas.drawArc(headX - headR * 0.2f, headY - headR * 0.2f, headX + headR * 0.5f, headY + headR * 0.3f, 15f, 140f, false, eyePaint)
        eyePaint.style = Paint.Style.FILL

        // Floating Z's when asleep
        zzzPaint.textSize = baseUnit * 0.24f
        for (i in 0..2) {
            val t = ((dog.zzzPhase + i * 0.33f) % 1f)
            val a = ((1f - t) * 210f).toInt().coerceIn(0, 255)
            zzzPaint.color = Color.argb(a, 240, 246, 255)
            canvas.drawText("z", headX + dog.facing * baseUnit * (0.24f + t * 0.18f), headY - baseUnit * (0.35f + t * 0.65f), zzzPaint)
        }
    }

    private fun drawBone(canvas: Canvas, x: Float, y: Float, angleDeg: Float, length: Float, alpha: Float) {
        val a = (alpha * 255f).toInt().coerceIn(0, 255)
        val bmp = boneBitmap
        if (bmp != null) {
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
        bonePaint.color = Color.argb((a * 0.45f).toInt().coerceIn(0, 255), 182, 166, 138)
        bonePaint.style = Paint.Style.STROKE
        bonePaint.strokeWidth = max(1f, length * 0.04f)
        canvas.drawLine(-half * 0.6f, knob * 0.22f, half * 0.6f, knob * 0.22f, bonePaint)
        bonePaint.style = Paint.Style.FILL
        canvas.restore()
    }

    private fun drawPeeStream(
        canvas: Canvas,
        sx: Float,
        sy: Float,
        targetXRel: Float,
        targetYRel: Float,
        progress: Float,
        baseUnit: Float
    ) {
        val ctrlX = (sx + targetXRel) * 0.52f
        val ctrlY = min(sy, targetYRel) - baseUnit * 0.14f
        val endX = sx + (targetXRel - sx) * progress
        val endY = sy + (targetYRel - sy) * progress
        streamPath.reset()
        streamPath.moveTo(sx, sy)
        streamPath.quadTo(ctrlX, ctrlY, endX, endY)
        propPaint.shader = null
        propPaint.color = 0xCCF2CA3C.toInt()
        propPaint.style = Paint.Style.STROKE
        propPaint.strokeCap = Paint.Cap.ROUND
        propPaint.strokeWidth = max(2f, baseUnit * 0.045f)
        canvas.drawPath(streamPath, propPaint)
        propPaint.style = Paint.Style.FILL
    }
}
