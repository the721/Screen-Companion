package com.screencompanions.app.characters.dogpack

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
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
import kotlin.math.PI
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

    // 60-120 FPS Articulated 3-Joint Rig Kinematics, Blinking, Mouth & 3D Depth Passing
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
    var jumpAnticipation: Float = 0f
    var jumpVyNorm: Float = 0f
    var depthLayer: Float = 0f
    var earBounceDeg: Float = 0f
    var frontLookBlend: Float = 0f
}

private data class BreedRigSpec(
    val aspect: Float,
    val tailX: Float, val tailY: Float,
    val nHipX: Float, val nHipY: Float, val nHockX: Float, val nHockY: Float, val nAnkX: Float, val nAnkY: Float,
    val fHipX: Float, val fHipY: Float, val fHockX: Float, val fHockY: Float, val fAnkX: Float, val fAnkY: Float,
    val nShX: Float, val nShY: Float, val nElbX: Float, val nElbY: Float, val nWriX: Float, val nWriY: Float,
    val fShX: Float, val fShY: Float, val fElbX: Float, val fElbY: Float, val fWriX: Float, val fWriY: Float,
    val neckX: Float, val neckY: Float,
    val jawX: Float, val jawY: Float, val jawTipX: Float, val jawTipY: Float,
    val biteX: Float, val biteY: Float,
    val earX: Float, val earY: Float,
    val eyeTopY: Float, val eyeBotY: Float,
    val dragBiteCellX: Float, val dragBiteCellY: Float
)

private class BreedRigBitmaps(
    val sheet: Bitmap,
    val torso: Bitmap,
    val turnStrip: Bitmap?
)

private class PoseSolveOut {
    var bodyPitchDeg: Float = 0f
    var bodyPivotX: Float = 0f
    var bodyPivotY: Float = 0f
    var verticalBob: Float = 0f
    var spineArch: Float = 0f
    var tailDeg: Float = 0f
    var neckDeg: Float = 0f
    var earDeg: Float = 0f
    var nHUp: Float = 0f; var nHLo: Float = 0f; var nHPaw: Float = 0f
    var fHUp: Float = 0f; var fHLo: Float = 0f; var fHPaw: Float = 0f
    var nFUp: Float = 0f; var nFLo: Float = 0f; var nFPaw: Float = 0f
    var fFUp: Float = 0f; var fFLo: Float = 0f; var fFPaw: Float = 0f
    var faceSign: Float = 1f
    var squashX: Float = 1f
    var squashY: Float = 1f
    var bodyOriginY: Float = 0f
}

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
    private val farLimbPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(
            ColorMatrix(
                floatArrayOf(
                    0.85f, 0f, 0f, 0f, -4f,
                    0f, 0.87f, 0f, 0f, -3f,
                    0f, 0f, 0.93f, 0f, 2f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }
    private val bgLanePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(
            ColorMatrix(
                floatArrayOf(
                    0.86f, 0f, 0f, 0f, -3f,
                    0f, 0.88f, 0f, 0f, -2f,
                    0f, 0f, 0.94f, 0f, 3f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }
    private val bgFarLimbPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(
            ColorMatrix(
                floatArrayOf(
                    0.74f, 0f, 0f, 0f, -6f,
                    0f, 0.77f, 0f, 0f, -4f,
                    0f, 0f, 0.86f, 0f, 4f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }
    private val pawShadowGradient = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(0xB4060A14.toInt(), 0x55060A14.toInt(), 0x00060A14),
        floatArrayOf(0f, 0.56f, 1f),
        Shader.TileMode.CLAMP
    )
    private val pawShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = pawShadowGradient
    }
    private val fkPoint = FloatArray(2)
    private val poseOut = PoseSolveOut()
    private val ropeMeshVerts = FloatArray((ROPE_MESH_COLS + 1) * 2 * 2)
    private val lipShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x7A090408
    }
    private val mouthInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xEC2E0D14.toInt()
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
    private val turnResIds = intArrayOf(
        R.drawable.dog_grey_dane_turn,
        R.drawable.dog_black_dane_turn,
        R.drawable.dog_kangal_turn,
        R.drawable.dog_pit_lab_turn,
        R.drawable.dog_border_collie_turn,
        R.drawable.dog_chow_turn
    )
    private val rigSpecs = arrayOf(
        // 0: Grey Great Dane (1600x1600 5x5 3-joint articulated Pixar-3D rig + 9-angle turn strip + bed-drag)
        BreedRigSpec(
            aspect = 0.9902f,
            tailX = 0.215f, tailY = 0.415f,
            nHipX = 0.255f, nHipY = 0.490f, nHockX = 0.160f, nHockY = 0.715f, nAnkX = 0.155f, nAnkY = 0.875f,
            fHipX = 0.390f, fHipY = 0.555f, fHockX = 0.295f, fHockY = 0.710f, fAnkX = 0.330f, fAnkY = 0.840f,
            nShX = 0.660f, nShY = 0.520f, nElbX = 0.665f, nElbY = 0.715f, nWriX = 0.675f, nWriY = 0.890f,
            fShX = 0.785f, fShY = 0.535f, fElbX = 0.775f, fElbY = 0.710f, fWriX = 0.785f, fWriY = 0.868f,
            neckX = 0.740f, neckY = 0.335f,
            jawX = 0.815f, jawY = 0.195f, jawTipX = 0.955f, jawTipY = 0.205f,
            biteX = 0.915f, biteY = 0.202f,
            earX = 0.705f, earY = 0.065f,
            eyeTopY = 0.035f, eyeBotY = 0.125f,
            dragBiteCellX = 0.8984f, dragBiteCellY = 0.7260f
        ),
        // 1: Black Great Dane
        BreedRigSpec(
            aspect = 0.9117f,
            tailX = 0.210f, tailY = 0.420f,
            nHipX = 0.250f, nHipY = 0.490f, nHockX = 0.145f, nHockY = 0.730f, nAnkX = 0.130f, nAnkY = 0.888f,
            fHipX = 0.400f, fHipY = 0.555f, fHockX = 0.275f, fHockY = 0.725f, fAnkX = 0.315f, fAnkY = 0.850f,
            nShX = 0.660f, nShY = 0.545f, nElbX = 0.665f, nElbY = 0.740f, nWriX = 0.675f, nWriY = 0.900f,
            fShX = 0.795f, fShY = 0.540f, fElbX = 0.790f, fElbY = 0.735f, fWriX = 0.800f, fWriY = 0.878f,
            neckX = 0.740f, neckY = 0.340f,
            jawX = 0.810f, jawY = 0.175f, jawTipX = 0.955f, jawTipY = 0.210f,
            biteX = 0.912f, biteY = 0.200f,
            earX = 0.715f, earY = 0.060f,
            eyeTopY = 0.010f, eyeBotY = 0.112f,
            dragBiteCellX = 0.9032f, dragBiteCellY = 0.6479f
        ),
        // 2: Kangal
        BreedRigSpec(
            aspect = 1.0213f,
            tailX = 0.215f, tailY = 0.335f,
            nHipX = 0.240f, nHipY = 0.535f, nHockX = 0.165f, nHockY = 0.740f, nAnkX = 0.145f, nAnkY = 0.880f,
            fHipX = 0.380f, fHipY = 0.585f, fHockX = 0.315f, fHockY = 0.740f, fAnkX = 0.345f, fAnkY = 0.855f,
            nShX = 0.600f, nShY = 0.575f, nElbX = 0.615f, nElbY = 0.755f, nWriX = 0.640f, nWriY = 0.895f,
            fShX = 0.755f, fShY = 0.585f, fElbX = 0.745f, fElbY = 0.750f, fWriX = 0.765f, fWriY = 0.878f,
            neckX = 0.710f, neckY = 0.345f,
            jawX = 0.790f, jawY = 0.245f, jawTipX = 0.955f, jawTipY = 0.275f,
            biteX = 0.910f, biteY = 0.268f,
            earX = 0.690f, earY = 0.095f,
            eyeTopY = 0.045f, eyeBotY = 0.155f,
            dragBiteCellX = 0.9080f, dragBiteCellY = 0.6487f
        ),
        // 3: Black Pit/Lab
        BreedRigSpec(
            aspect = 1.0132f,
            tailX = 0.245f, tailY = 0.450f,
            nHipX = 0.290f, nHipY = 0.520f, nHockX = 0.205f, nHockY = 0.735f, nAnkX = 0.195f, nAnkY = 0.880f,
            fHipX = 0.435f, fHipY = 0.580f, fHockX = 0.375f, fHockY = 0.745f, fAnkX = 0.400f, fAnkY = 0.855f,
            nShX = 0.640f, nShY = 0.560f, nElbX = 0.660f, nElbY = 0.755f, nWriX = 0.665f, nWriY = 0.895f,
            fShX = 0.795f, fShY = 0.570f, fElbX = 0.790f, fElbY = 0.750f, fWriX = 0.800f, fWriY = 0.878f,
            neckX = 0.740f, neckY = 0.350f,
            jawX = 0.785f, jawY = 0.255f, jawTipX = 0.960f, jawTipY = 0.285f,
            biteX = 0.908f, biteY = 0.278f,
            earX = 0.695f, earY = 0.080f,
            eyeTopY = 0.030f, eyeBotY = 0.175f,
            dragBiteCellX = 0.9080f, dragBiteCellY = 0.7293f
        ),
        // 4: Tri-Color Border Collie
        BreedRigSpec(
            aspect = 1.2178f,
            tailX = 0.295f, tailY = 0.545f,
            nHipX = 0.365f, nHipY = 0.565f, nHockX = 0.335f, nHockY = 0.765f, nAnkX = 0.335f, nAnkY = 0.865f,
            fHipX = 0.485f, fHipY = 0.625f, fHockX = 0.460f, fHockY = 0.765f, fAnkX = 0.475f, fAnkY = 0.850f,
            nShX = 0.695f, nShY = 0.585f, nElbX = 0.700f, nElbY = 0.750f, nWriX = 0.715f, nWriY = 0.895f,
            fShX = 0.795f, fShY = 0.600f, fElbX = 0.805f, fElbY = 0.755f, fWriX = 0.820f, fWriY = 0.875f,
            neckX = 0.770f, neckY = 0.370f,
            jawX = 0.820f, jawY = 0.285f, jawTipX = 0.960f, jawTipY = 0.305f,
            biteX = 0.922f, biteY = 0.300f,
            earX = 0.745f, earY = 0.115f,
            eyeTopY = 0.075f, eyeBotY = 0.215f,
            dragBiteCellX = 0.8984f, dragBiteCellY = 0.7030f
        ),
        // 5: Smooth Chow
        BreedRigSpec(
            aspect = 0.9515f,
            tailX = 0.255f, tailY = 0.390f,
            nHipX = 0.240f, nHipY = 0.595f, nHockX = 0.155f, nHockY = 0.775f, nAnkX = 0.155f, nAnkY = 0.888f,
            fHipX = 0.375f, fHipY = 0.635f, fHockX = 0.315f, fHockY = 0.770f, fAnkX = 0.345f, fAnkY = 0.868f,
            nShX = 0.605f, nShY = 0.620f, nElbX = 0.635f, nElbY = 0.775f, nWriX = 0.660f, nWriY = 0.895f,
            fShX = 0.760f, fShY = 0.625f, fElbX = 0.770f, fElbY = 0.772f, fWriX = 0.785f, fWriY = 0.880f,
            neckX = 0.740f, neckY = 0.400f,
            jawX = 0.775f, jawY = 0.295f, jawTipX = 0.955f, jawTipY = 0.325f,
            biteX = 0.905f, biteY = 0.316f,
            earX = 0.705f, earY = 0.145f,
            eyeTopY = 0.115f, eyeBotY = 0.238f,
            dragBiteCellX = 0.9176f, dragBiteCellY = 0.6146f
        )
    )
    private var bedBitmap: Bitmap? = null
    private var bedFrontBitmap: Bitmap? = null
    private var boneBitmap: Bitmap? = null
    private var tennisBallBitmap: Bitmap? = null
    private var squeakyPlushBitmap: Bitmap? = null
    private var ropeTugBitmap: Bitmap? = null
    private var spritesAttempted = false

    private fun ensureSpritesLoaded() {
        if (spritesAttempted) return
        val ctx = CompanionRuntimeBus.appContext ?: return
        spritesAttempted = true
        val res = ctx.resources
        bedBitmap = try { BitmapFactory.decodeResource(res, R.drawable.prop_dog_bed) } catch (_: Throwable) { null }
        bedFrontBitmap = try { BitmapFactory.decodeResource(res, R.drawable.prop_dog_bed_front) } catch (_: Throwable) { null }
        boneBitmap = try { BitmapFactory.decodeResource(res, R.drawable.prop_dog_bone) } catch (_: Throwable) { null }
        tennisBallBitmap = try { BitmapFactory.decodeResource(res, R.drawable.prop_tennis_ball) } catch (_: Throwable) { null }
        squeakyPlushBitmap = try { BitmapFactory.decodeResource(res, R.drawable.prop_squeaky_plush) } catch (_: Throwable) { null }
        ropeTugBitmap = try { BitmapFactory.decodeResource(res, R.drawable.prop_rope_tug) } catch (_: Throwable) { null }
    }

    private val rigUseTick = LongArray(6)
    private var rigTickCounter = 0L

    private fun getBreedRig(breedIdx: Int): BreedRigBitmaps? {
        val idx = breedIdx.coerceIn(0, 5)
        rigTickCounter++
        val existing = rigCaches[idx]
        if (existing != null && !existing.sheet.isRecycled && !existing.torso.isRecycled &&
            (existing.turnStrip == null || !existing.turnStrip.isRecycled)
        ) {
            rigUseTick[idx] = rigTickCounter
            return existing
        }
        val ctx = CompanionRuntimeBus.appContext ?: return null
        // Keep at most 4 decoded atlases + turn strips cached at once to keep background overlay RAM lean
        var loadedCount = 0
        var oldestIdx = -1
        var oldestTick = Long.MAX_VALUE
        for (i in rigCaches.indices) {
            val c = rigCaches[i]
            if (c != null && !c.sheet.isRecycled) {
                loadedCount++
                if (rigUseTick[i] < oldestTick) {
                    oldestTick = rigUseTick[i]
                    oldestIdx = i
                }
            }
        }
        if (loadedCount >= 4 && oldestIdx >= 0 && oldestIdx != idx) {
            rigCaches[oldestIdx]?.let {
                if (it.turnStrip != null && !it.turnStrip.isRecycled) it.turnStrip.recycle()
                if (!it.torso.isRecycled) it.torso.recycle()
                if (!it.sheet.isRecycled) it.sheet.recycle()
            }
            rigCaches[oldestIdx] = null
        }

        val sheet = try {
            BitmapFactory.decodeResource(ctx.resources, rigResIds[idx], rigDecodeOpts)
        } catch (_: Throwable) {
            null
        } ?: return null
        val turnStrip = try {
            BitmapFactory.decodeResource(ctx.resources, turnResIds[idx], rigDecodeOpts)
        } catch (_: Throwable) {
            null
        }
        val cs = (sheet.width / RIG_COLS).coerceAtLeast(1)
        val torso = Bitmap.createBitmap(sheet, (CELL_TORSO % RIG_COLS) * cs, (CELL_TORSO / RIG_COLS) * cs, cs, cs)
        val bundle = BreedRigBitmaps(sheet, torso, turnStrip)
        rigCaches[idx] = bundle
        rigUseTick[idx] = rigTickCounter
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

        // Ground shadow projected under dog (directional 3D bounce shadow + per-paw AO drawn inside articulated rig)
        val depthScale = (1f + dog.depthLayer.coerceIn(-1f, 1f) * 0.048f)
        val tiltShiftX = CompanionRuntimeBus.phoneTiltX.coerceIn(-1f, 1f) * baseUnit * 0.09f
        val shadowCenterY = if (dog.inBed) {
            dog.y - baseUnit * 0.22f
        } else {
            dog.groundY + dog.laneOffsetY + baseUnit * 0.03f
        }
        val airHeight = if (dog.inBed) 0f else max(0f, dog.groundY - dog.y)
        val shadowScale = (1f - airHeight / (baseUnit * 1.9f)).coerceIn(0.42f, 1f) * (if (dog.inBed) 0.74f else depthScale)
        val shadowRx = bodyLen * 0.68f * shadowScale
        val shadowRy = baseUnit * 0.135f * shadowScale
        val shadowCx = dog.x + baseUnit * 0.055f + tiltShiftX
        matrix.reset()
        matrix.setScale(shadowRx, shadowRy)
        matrix.postTranslate(shadowCx, shadowCenterY)
        shadowGradient.setLocalMatrix(matrix)
        shadowPaint.shader = shadowGradient
        shadowPaint.alpha = (220f * shadowScale.coerceIn(0.4f, 1f)).toInt().coerceIn(55, 225)
        canvas.drawOval(
            shadowCx - shadowRx,
            shadowCenterY - shadowRy,
            shadowCx + shadowRx,
            shadowCenterY + shadowRy * 1.15f,
            shadowPaint
        )
        shadowPaint.alpha = 255

        // Render 60-120 FPS volumetric 3D 3-joint articulated rig (movable paws, blinking eyelids, seamless mouth & 3D turnarounds!)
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

    fun computeBedDragDogX(breed: DogBreed, bedX: Float, moveDir: Float, baseUnit: Float): Float {
        val spec = rigSpecs[breed.ordinal.coerceIn(0, 5)]
        val bedDrawW = baseUnit * 2.45f
        val targetH = baseUnit * 1.40f * breed.heightScale * BED_DRAG_SCALE
        val drawW = targetH / 0.88f
        val biteOffX = (spec.dragBiteCellX - 0.5f) * drawW
        // Place dog so its lowered open jaws bite directly onto the leading quilted bolster rim
        return bedX + moveDir * (bedDrawW * 0.40f + biteOffX)
    }

    private fun solveArticulatedPose(
        dog: DogRenderState,
        spec: BreedRigSpec,
        baseUnit: Float,
        out: PoseSolveOut
    ) {
        val depthScale = (1f + dog.depthLayer.coerceIn(-1f, 1f) * 0.048f)
        val targetH = baseUnit * 1.40f * dog.breed.heightScale * depthScale
        val drawH = targetH / 0.88f
        val drawW = drawH
        val fitH = if (spec.aspect >= 1f) 0.88f / spec.aspect else 0.88f
        val fitW = if (spec.aspect >= 1f) 0.88f else 0.88f * spec.aspect
        val fitX = (1f - fitW) * 0.5f
        val fitY = 0.94f - fitH

        fun lx(u: Float): Float = -drawW * 0.5f + (fitX + u * fitW) * drawW
        fun ly(v: Float): Float = -drawH * 0.94f + (fitY + v * fitH) * drawH

        val sp = dog.stridePhase
        val gB = dog.gaitBlend.coerceIn(0f, 1f)
        val walkMoveAmt = if (dog.action == DogAction.WALK || dog.action == DogAction.RUN ||
            dog.action == DogAction.CARRY_TOY
        ) {
            min(1f, abs(dog.smoothVx) / (baseUnit * 0.45f).coerceAtLeast(1f))
        } else 0f

        var bodyPitchDeg = if (dog.action == DogAction.IDLE) 0f else dog.smoothTiltDeg
        var bodyPivotX = 0f
        var bodyPivotY = ly(0.55f)
        var verticalBob = 0f
        var spineArch = 0f
        var tailDeg = sin(dog.tailPhase) * 14f
        var neckDeg = dog.headLookPitchDeg * 0.52f - bodyPitchDeg * 0.35f
        var earDeg = dog.earBounceDeg + sin(dog.tailPhase * 0.55f) * 3f

        var nHUp = 0f; var nHLo = 0f; var nHPaw = 0f
        var fHUp = 0f; var fHLo = 0f; var fHPaw = 0f
        var nFUp = 0f; var nFLo = 0f; var nFPaw = 0f
        var fFUp = 0f; var fFLo = 0f; var fFPaw = 0f

        when (dog.action) {
            DogAction.IDLE, DogAction.BARK -> {
                // Strictly level upright stance: zero accidental tilting!
                bodyPitchDeg = 0f
                neckDeg = dog.headLookPitchDeg * 0.48f
            }
            DogAction.DIG -> {
                // Pivot around hind-paw ground line so hind paws stay 100% grounded!
                val dA = sin(dog.digPhase)
                val dB = sin(dog.digPhase + PI.toFloat())
                bodyPivotX = lx(spec.nAnkX)
                bodyPivotY = 0f
                bodyPitchDeg = 8.5f + dA * 1.6f
                verticalBob = baseUnit * 0.025f
                spineArch = 0.22f
                nFUp = -22f + dA * 20f
                nFLo = 22f + max(0f, -dA) * 24f
                nFPaw = 18f + max(0f, -dA) * 22f
                fFUp = -22f + dB * 20f
                fFLo = 22f + max(0f, -dB) * 24f
                fFPaw = 18f + max(0f, -dB) * 22f
                nHUp = -6f; nHLo = 6f; nHPaw = 0f
                fHUp = -4f; fHLo = 4f; fHPaw = 0f
                neckDeg = 14f + dA * 3.5f
                earDeg += 10f + dA * 6f
                tailDeg = 16f + sin(dog.digPhase * 0.5f) * 15f
            }
            DogAction.PLAY_BOW -> {
                // Pivot around hind-paw ground line -> front dips low while hind paws stay planted flat!
                bodyPivotX = lx(spec.nAnkX)
                bodyPivotY = 0f
                bodyPitchDeg = 9.5f
                verticalBob = baseUnit * 0.022f
                spineArch = -0.30f
                nFUp = -26f; nFLo = 38f; nFPaw = -22f
                fFUp = -22f; fFLo = 34f; fFPaw = -18f
                nHUp = -8f; nHLo = 8f; nHPaw = 0f
                fHUp = -6f; fHLo = 6f; fHPaw = 0f
                neckDeg = -9f
                tailDeg = 22f + sin(dog.tailPhase * 1.45f) * 18f
            }
            DogAction.TUG_WAR -> {
                // Braced lean-back stance anchored cleanly on hind-paw ground plane!
                val pullWave = sin(dog.stridePhase * 1.8f + dog.tailPhase)
                bodyPivotX = lx(spec.nAnkX)
                bodyPivotY = 0f
                bodyPitchDeg = -4.5f - abs(pullWave) * 2.0f
                verticalBob = baseUnit * 0.018f
                nFUp = -20f; nFLo = 16f; nFPaw = 10f
                fFUp = -16f; fFLo = 14f; fFPaw = 8f
                nHUp = -10f; nHLo = 12f; nHPaw = 4f
                fHUp = -8f; fHLo = 10f; fHPaw = 2f
                neckDeg = 5f + sin(dog.digPhase * 2.0f) * 7f
                earDeg += sin(dog.digPhase * 2.0f) * 10f
                tailDeg = 12f + sin(dog.tailPhase * 1.5f) * 14f
            }
            DogAction.PEE -> {
                val pAmt = dog.peeStreamProgress.coerceIn(0f, 1f)
                bodyPivotX = lx(spec.fAnkX)
                bodyPivotY = 0f
                bodyPitchDeg = -3.5f * pAmt
                nHUp = -42f * pAmt
                nHLo = 30f * pAmt
                nHPaw = 20f * pAmt
                fHUp = 4f * pAmt; fHLo = -2f * pAmt; fHPaw = -2f * pAmt
                tailDeg = 10f + sin(dog.tailPhase) * 6f
            }
            DogAction.JUMP -> {
                val vN = dog.jumpVyNorm.coerceIn(-1f, 1f)
                bodyPitchDeg = dog.bodyPitchDeg
                val takeoff = (-vN).coerceIn(0f, 1f)
                val landing = vN.coerceIn(0f, 1f)
                val apex = (1f - abs(vN)).coerceIn(0f, 1f)

                spineArch = apex * 0.35f - takeoff * 0.25f

                nFUp = -26f * takeoff - 20f * apex - 24f * landing
                nFLo = 38f * takeoff + 32f * apex + 8f * landing
                nFPaw = 32f * takeoff + 26f * apex - 12f * landing

                fFUp = -20f * takeoff - 15f * apex - 18f * landing
                fFLo = 34f * takeoff + 28f * apex + 10f * landing
                fFPaw = 28f * takeoff + 22f * apex - 10f * landing

                nHUp = 28f * takeoff + 22f * apex - 12f * landing
                nHLo = -12f * takeoff - 4f * apex + 18f * landing
                nHPaw = -18f * takeoff - 10f * apex + 14f * landing

                fHUp = 24f * takeoff + 16f * apex - 8f * landing
                fHLo = -10f * takeoff - 2f * apex + 16f * landing
                fHPaw = -14f * takeoff - 8f * apex + 12f * landing

                earDeg += -12f * takeoff - 6f * apex + 10f * landing
                tailDeg = -14f * takeoff - 8f * apex + 10f * landing
            }
            else -> {
                if (walkMoveAmt > 0.04f) {
                    val walkToTrot = (gB * 2f).coerceIn(0f, 1f)
                    val trotToGallop = ((gB - 0.5f) * 2f).coerceIn(0f, 1f)

                    val phNF = sp
                    val phFF = sp + PI.toFloat() * (1f - trotToGallop * 0.78f)
                    val phNH = sp + (4.712f * (1f - walkToTrot) + PI.toFloat() * walkToTrot) * (1f - trotToGallop) + 2.65f * trotToGallop
                    val phFH = sp + (1.571f * (1f - walkToTrot) + 0.0f * walkToTrot) * (1f - trotToGallop) + 3.25f * trotToGallop

                    val swingAmpF = (17f + gB * 13f) * walkMoveAmt
                    val swingAmpH = (16f + gB * 12f) * walkMoveAmt

                    fun solveFrontLeg(ph: Float): Triple<Float, Float, Float> {
                        val s = sin(ph)
                        val c = cos(ph)
                        val swingLift = max(0f, -c)
                        val reachOut = max(0f, -s)
                        val pushOff = max(0f, s)

                        val up = s * swingAmpF
                        // Clamped clean elbow flexion -> zero joint corners with widened ball-caps!
                        val lo = ((swingLift * (22f + gB * 11f) - reachOut * (6f + gB * 3f)) * walkMoveAmt).coerceIn(-12f, 34f)
                        val flatStancePaw = -(up + lo) * 0.85f - pushOff * 11f * walkMoveAmt
                        val swingFlexPaw = (24f + gB * 12f) * swingLift * walkMoveAmt
                        val paw = flatStancePaw * (1f - swingLift) + swingFlexPaw * swingLift
                        return Triple(up, lo, paw)
                    }

                    fun solveHindLeg(ph: Float): Triple<Float, Float, Float> {
                        val s = sin(ph)
                        val c = cos(ph)
                        val swingLift = max(0f, -c)
                        val pushOff = max(0f, s)

                        val up = s * swingAmpH
                        // Clamped clean hock flexion -> zero joint notches!
                        val lo = ((swingLift * (16f + gB * 8f) - pushOff * (8f + gB * 5f)) * walkMoveAmt).coerceIn(-14f, 24f)
                        val flatStancePaw = -(up + lo) * 0.82f - pushOff * (12f + gB * 7f) * walkMoveAmt
                        val swingFlexPaw = (16f + gB * 10f) * swingLift * walkMoveAmt
                        val paw = flatStancePaw * (1f - swingLift) + swingFlexPaw * swingLift
                        return Triple(up, lo, paw)
                    }

                    val nf = solveFrontLeg(phNF); nFUp = nf.first; nFLo = nf.second; nFPaw = nf.third
                    val ff = solveFrontLeg(phFF); fFUp = ff.first; fFLo = ff.second; fFPaw = ff.third
                    val nh = solveHindLeg(phNH);  nHUp = nh.first; nHLo = nh.second; nHPaw = nh.third
                    val fh = solveHindLeg(phFH);  fHUp = fh.first; fHLo = fh.second; fHPaw = fh.third

                    val bobWave = if (gB > 0.55f) -abs(sin(sp)) else -abs(sin(sp)) * 0.65f
                    verticalBob = bobWave * baseUnit * (0.032f + gB * 0.042f) * walkMoveAmt
                    // Subtle natural stride rock (±0.9° walk to ±2.2° gallop) instead of heavy body tilt!
                    bodyPitchDeg = sin(sp) * (0.9f + gB * 1.3f) * walkMoveAmt
                    spineArch = sin(sp + 0.5f) * (0.14f + gB * 0.24f) * walkMoveAmt
                    earDeg += cos(sp) * (4f + gB * 6f) * walkMoveAmt
                } else {
                    bodyPitchDeg = 0f
                }
            }
        }

        // Pre-jump anticipation crouch overlay (pivoted near ground, paws stay flat!)
        val prep = dog.jumpAnticipation.coerceIn(0f, 1f)
        if (prep > 0.02f) {
            verticalBob += prep * baseUnit * 0.065f
            bodyPivotX = lx(spec.nAnkX)
            bodyPivotY = 0f
            bodyPitchDeg += prep * 4.5f
            spineArch += prep * 0.30f
            nFUp -= prep * 12f; nFLo += prep * 22f; nFPaw -= prep * 10f
            fFUp -= prep * 10f; fFLo += prep * 20f; fFPaw -= prep * 10f
            nHUp -= prep * 14f; nHLo += prep * 22f; nHPaw -= prep * 8f
            fHUp -= prep * 12f; fHLo += prep * 20f; fHPaw -= prep * 8f
            neckDeg -= prep * 5f
            earDeg -= prep * 8f
        }

        // Expressive Barking overlay (head lifts & stomach tucks — body stays solidly grounded!)
        val bp = dog.barkPulse.coerceIn(0f, 1f)
        if (bp > 0.02f) {
            neckDeg -= bp * 11f
            earDeg -= bp * 12f
            tailDeg += sin(dog.tailPhase * 1.6f) * 10f * bp
        }

        // Landing absorption knee-bend cushion
        val ls = dog.landSquash.coerceIn(0f, 1f)
        if (ls > 0.02f) {
            verticalBob += ls * baseUnit * 0.05f
            nFUp -= ls * 8f; nFLo += ls * 14f; nFPaw -= ls * 6f
            fFUp -= ls * 8f; fFLo += ls * 14f; fFPaw -= ls * 6f
            nHUp -= ls * 8f; nHLo += ls * 14f; nHPaw -= ls * 6f
            fHUp -= ls * 8f; fHLo += ls * 14f; fHPaw -= ls * 6f
        }

        val turnT = dog.turnProgress.coerceIn(0f, 1f)
        val faceSign = if (turnT < 0.5f) {
            if (dog.turnStartFacing >= 0f) 1f else -1f
        } else {
            if (dog.facing >= 0f) 1f else -1f
        }

        val breathMult = if (dog.action == DogAction.IDLE) 1f + sin(dog.breathPhase) * 0.012f else 1f
        val squashY = ((1f - ls * 0.06f - prep * 0.05f) * breathMult).coerceIn(0.88f, 1.06f)
        val squashX = 1f / squashY.coerceAtLeast(0.82f)
        val turnStepHopY = if (turnT < 0.999f) -abs(sin(turnT * 2f * PI.toFloat())) * baseUnit * 0.022f else 0f
        val crouchLiftY = if (dog.action == DogAction.IDLE) 0f else dog.crouchAmount * drawH * 0.024f

        out.bodyPitchDeg = bodyPitchDeg
        out.bodyPivotX = bodyPivotX
        out.bodyPivotY = bodyPivotY
        out.verticalBob = verticalBob
        out.spineArch = spineArch
        out.tailDeg = tailDeg
        out.neckDeg = neckDeg
        out.earDeg = earDeg
        out.nHUp = nHUp; out.nHLo = nHLo; out.nHPaw = nHPaw
        out.fHUp = fHUp; out.fHLo = fHLo; out.fHPaw = fHPaw
        out.nFUp = nFUp; out.nFLo = nFLo; out.nFPaw = nFPaw
        out.fFUp = fFUp; out.fFLo = fFLo; out.fFPaw = fFPaw
        out.faceSign = faceSign
        out.squashX = squashX
        out.squashY = squashY
        out.bodyOriginY = dog.y + dog.laneOffsetY + verticalBob + turnStepHopY + crouchLiftY
    }

    fun computeMouthWorldPosition(dog: DogRenderState, baseUnit: Float) {
        val breedIdx = dog.breed.ordinal.coerceIn(0, 5)
        val spec = rigSpecs[breedIdx]
        val depthScale = (1f + dog.depthLayer.coerceIn(-1f, 1f) * 0.048f)
        val targetH = baseUnit * 1.40f * dog.breed.heightScale * depthScale
        val drawH = targetH / 0.88f
        val drawW = drawH
        val fitH = if (spec.aspect >= 1f) 0.88f / spec.aspect else 0.88f
        val fitW = if (spec.aspect >= 1f) 0.88f else 0.88f * spec.aspect
        val fitX = (1f - fitW) * 0.5f
        val fitY = 0.94f - fitH

        fun lx(u: Float): Float = -drawW * 0.5f + (fitX + u * fitW) * drawW
        fun ly(v: Float): Float = -drawH * 0.94f + (fitY + v * fitH) * drawH

        solveArticulatedPose(dog, spec, baseUnit, poseOut)

        // Exact forward transform matching drawArticulatedDog(): bite -> neckRot -> bodyRot -> scale -> translate!
        var px = lx(spec.biteX)
        var py = ly(spec.biteY)

        if (abs(poseOut.neckDeg) > 0.05f) {
            val nx = lx(spec.neckX)
            val ny = ly(spec.neckY)
            val r = poseOut.neckDeg * 0.017453292f
            val c = cos(r); val s = sin(r)
            val dx = px - nx; val dy = py - ny
            px = nx + dx * c - dy * s
            py = ny + dx * s + dy * c
        }
        if (abs(poseOut.bodyPitchDeg) > 0.05f) {
            val r = poseOut.bodyPitchDeg * 0.017453292f
            val c = cos(r); val s = sin(r)
            val dx = px - poseOut.bodyPivotX; val dy = py - poseOut.bodyPivotY
            px = poseOut.bodyPivotX + dx * c - dy * s
            py = poseOut.bodyPivotY + dx * s + dy * c
        }

        dog.mouthWorldX = dog.x + px * poseOut.faceSign * poseOut.squashX
        dog.mouthWorldY = poseOut.bodyOriginY + py * poseOut.squashY
    }

    /**
     * Overlays the sculpted 3D upper snout & upper lip (Cell 23) directly ON TOP of stretched
     * 2-dog tug-of-war ropes so the rope visibly enters inside BOTH dogs' mouths!
     */
    fun drawUpperMuzzleCapOverlay(canvas: Canvas, dog: DogRenderState, baseUnit: Float) {
        if (dog.action == DogAction.SLEEP || dog.action == DogAction.DRAG_BED || dog.bedPulling) return
        if (dog.turnProgress < 0.999f) return
        val breedIdx = dog.breed.ordinal.coerceIn(0, 5)
        val rigBmp = getBreedRig(breedIdx) ?: return
        val spec = rigSpecs[breedIdx]
        val sheet = rigBmp.sheet
        val cellSize = (sheet.width / RIG_COLS).coerceAtLeast(1)

        val depthScale = (1f + dog.depthLayer.coerceIn(-1f, 1f) * 0.048f)
        val isBgLane = dog.depthLayer < -0.25f
        val mainPaint = if (isBgLane) bgLanePaint else spritePaint

        val targetH = baseUnit * 1.40f * dog.breed.heightScale * depthScale
        val drawH = targetH / 0.88f
        val drawW = drawH
        val fitH = if (spec.aspect >= 1f) 0.88f / spec.aspect else 0.88f
        val fitW = if (spec.aspect >= 1f) 0.88f else 0.88f * spec.aspect
        val fitX = (1f - fitW) * 0.5f
        val fitY = 0.94f - fitH
        fun lx(u: Float): Float = -drawW * 0.5f + (fitX + u * fitW) * drawW
        fun ly(v: Float): Float = -drawH * 0.94f + (fitY + v * fitH) * drawH

        solveArticulatedPose(dog, spec, baseUnit, poseOut)

        canvas.save()
        canvas.translate(dog.x, poseOut.bodyOriginY)
        canvas.scale(poseOut.faceSign * poseOut.squashX, poseOut.squashY)
        if (abs(poseOut.bodyPitchDeg) > 0.1f) {
            canvas.rotate(poseOut.bodyPitchDeg, poseOut.bodyPivotX, poseOut.bodyPivotY)
        }
        if (abs(poseOut.neckDeg) > 0.1f) {
            canvas.rotate(poseOut.neckDeg, lx(spec.neckX), ly(spec.neckY))
        }
        val col = CELL_UPPER_MUZZLE_CAP % RIG_COLS
        val row = CELL_UPPER_MUZZLE_CAP / RIG_COLS
        srcRect.set(col * cellSize, row * cellSize, (col + 1) * cellSize, (row + 1) * cellSize)
        dstRect.set(-drawW * 0.5f, -drawH * 0.94f, drawW * 0.5f, drawH * 0.06f)
        mainPaint.alpha = 255
        canvas.drawBitmap(sheet, srcRect, dstRect, mainPaint)
        canvas.restore()
    }

    fun drawToy(canvas: Canvas, toy: DogToyProp, baseUnit: Float) {
        if (!toy.active) return
        ensureSpritesLoaded()
        when (toy.type) {
            ToyType.TENNIS_BALL -> {
                val r = baseUnit * 0.148f
                val bmp = tennisBallBitmap
                canvas.save()
                canvas.translate(toy.x, toy.y)
                canvas.rotate(toy.rotationDeg)
                if (bmp != null && !bmp.isRecycled) {
                    srcRect.set(0, 0, bmp.width, bmp.height)
                    dstRect.set(-r, -r, r, r)
                    spritePaint.alpha = 255
                    canvas.drawBitmap(bmp, srcRect, dstRect, spritePaint)
                } else {
                    canvas.drawCircle(0f, 0f, r, ballYellowPaint)
                    canvas.drawCircle(r * 0.14f, r * 0.16f, r * 0.82f, ballShadePaint)
                    canvas.drawCircle(-r * 0.10f, -r * 0.12f, r * 0.78f, ballYellowPaint)
                    ballSeamPaint.strokeWidth = max(1.4f, baseUnit * 0.032f)
                    rect.set(-r * 0.95f, -r * 0.55f, r * 0.95f, r * 0.55f)
                    canvas.drawArc(rect, -35f, 160f, false, ballSeamPaint)
                }
                canvas.restore()
            }
            ToyType.ROPE_TUG -> {
                val bmp = ropeTugBitmap
                // Free resting rope on floor
                if (toy.holderIdxA < 0 && toy.holderIdxB < 0) {
                    val rw = baseUnit * 0.92f
                    val rh = if (bmp != null && bmp.width > 0) rw * (bmp.height.toFloat() / bmp.width.toFloat()) else baseUnit * 0.30f
                    canvas.save()
                    canvas.translate(toy.x, toy.y)
                    canvas.rotate(toy.rotationDeg * 0.25f)
                    if (bmp != null && !bmp.isRecycled) {
                        srcRect.set(0, 0, bmp.width, bmp.height)
                        dstRect.set(-rw * 0.5f, -rh * 0.5f, rw * 0.5f, rh * 0.5f)
                        spritePaint.alpha = 255
                        canvas.drawBitmap(bmp, srcRect, dstRect, spritePaint)
                    }
                    canvas.restore()
                    return
                }
                // Stretched 2-dog Tug-of-War 3D braided rope warped along catenary curve!
                val ax = toy.endAx
                val ay = toy.endAy
                val bx = toy.endBx
                val by = toy.endBy
                val dx = bx - ax
                val dy = by - ay
                val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
                val midX = (ax + bx) * 0.5f
                val midY = (ay + by) * 0.5f + max(0f, baseUnit * 0.11f - abs(dx) * 0.035f)
                if (bmp != null && !bmp.isRecycled) {
                    val halfH = (baseUnit * 0.165f).coerceAtMost(len * 0.24f)
                    var vi = 0
                    for (row in 0..1) {
                        val sideSign = if (row == 0) -1f else 1f
                        for (c in 0..ROPE_MESH_COLS) {
                            val t = c.toFloat() / ROPE_MESH_COLS.toFloat()
                            val omt = 1f - t
                            val cx = omt * omt * ax + 2f * omt * t * midX + t * t * bx
                            val cy = omt * omt * ay + 2f * omt * t * midY + t * t * by
                            val tx = 2f * omt * (midX - ax) + 2f * t * (bx - midX)
                            val ty = 2f * omt * (midY - ay) + 2f * t * (by - midY)
                            val tLen = hypot(tx.toDouble(), ty.toDouble()).toFloat().coerceAtLeast(1f)
                            val nx = -ty / tLen
                            val ny = tx / tLen
                            ropeMeshVerts[vi++] = cx + nx * halfH * sideSign
                            ropeMeshVerts[vi++] = cy + ny * halfH * sideSign
                        }
                    }
                    spritePaint.alpha = 255
                    canvas.drawBitmapMesh(bmp, ROPE_MESH_COLS, 1, ropeMeshVerts, 0, null, 0, spritePaint)
                    return
                }
                // Vector fallback if rope bitmap missing
                val thick = max(2.6f, baseUnit * 0.075f)
                ropeOutlinePaint.strokeWidth = thick * 1.48f
                ropeCreamPaint.strokeWidth = thick * 1.05f
                path.reset()
                path.moveTo(ax, ay)
                path.quadTo(midX, midY, bx, by)
                canvas.drawPath(path, ropeOutlinePaint)
                canvas.drawPath(path, ropeCreamPaint)
            }
            ToyType.SQUEAKY_PLUSH -> {
                val bmp = squeakyPlushBitmap
                val squash = 1f + sin(toy.tugPullPhase * 12f) * 0.10f
                val pw = baseUnit * 0.46f
                val ph = if (bmp != null && bmp.width > 0) pw * (bmp.height.toFloat() / bmp.width.toFloat()) else baseUnit * 0.28f
                canvas.save()
                canvas.translate(toy.x, toy.y)
                canvas.rotate(toy.rotationDeg * 0.35f)
                canvas.scale(squash, 1f / squash)
                if (bmp != null && !bmp.isRecycled) {
                    srcRect.set(0, 0, bmp.width, bmp.height)
                    dstRect.set(-pw * 0.5f, -ph * 0.5f, pw * 0.5f, ph * 0.5f)
                    spritePaint.alpha = 255
                    canvas.drawBitmap(bmp, srcRect, dstRect, spritePaint)
                } else {
                    val rx = baseUnit * 0.22f
                    val ry = baseUnit * 0.12f
                    plushInkPaint.strokeWidth = max(1.5f, baseUnit * 0.04f)
                    rect.set(-rx, -ry, rx, ry)
                    canvas.drawRoundRect(rect, ry * 0.9f, ry * 0.9f, plushTealPaint)
                    canvas.drawRoundRect(rect, ry * 0.9f, ry * 0.9f, plushInkPaint)
                }
                if (toy.squeakFlash > 0.08f) {
                    barkWavePaint.strokeWidth = max(1.4f, baseUnit * 0.045f)
                    barkWavePaint.alpha = (toy.squeakFlash * 220f).toInt().coerceIn(0, 255)
                    canvas.drawLine(0f, -ph * 0.65f, -pw * 0.14f, -ph * 0.98f, barkWavePaint)
                    canvas.drawLine(pw * 0.16f, -ph * 0.65f, pw * 0.34f, -ph * 0.94f, barkWavePaint)
                }
                canvas.restore()
            }
        }
    }

    private fun computeFkPawLocal(
        rootX: Float, rootY: Float,
        midX: Float, midY: Float,
        pawX: Float, pawY: Float,
        upDeg: Float, loDeg: Float, pawDeg: Float,
        out: FloatArray
    ) {
        // Approximate paw tip ~2.5% of drawH below paw joint
        val tipOffY = (pawY - midY) * 0.35f
        val rUp = upDeg * 0.017453292f
        val rLo = (upDeg + loDeg) * 0.017453292f
        val rPw = (upDeg + loDeg + pawDeg) * 0.017453292f

        val dx1 = midX - rootX
        val dy1 = midY - rootY
        val c1 = cos(rUp); val s1 = sin(rUp)
        val mx = rootX + dx1 * c1 - dy1 * s1
        val my = rootY + dx1 * s1 + dy1 * c1

        val dx2 = pawX - midX
        val dy2 = pawY - midY
        val c2 = cos(rLo); val s2 = sin(rLo)
        val px = mx + dx2 * c2 - dy2 * s2
        val py = my + dx2 * s2 + dy2 * c2

        val c3 = cos(rPw); val s3 = sin(rPw)
        out[0] = px - tipOffY * s3
        out[1] = py + tipOffY * c3
    }

    private fun drawPawContactShadow(
        canvas: Canvas,
        worldX: Float,
        groundY: Float,
        pawLiftPx: Float,
        baseUnit: Float,
        isFar: Boolean,
        depthScale: Float
    ) {
        val liftFrac = (1f - pawLiftPx / (baseUnit * 0.72f)).coerceIn(0f, 1f)
        if (liftFrac <= 0.08f) return
        val rx = baseUnit * (if (isFar) 0.14f else 0.165f) * depthScale * (0.62f + 0.38f * liftFrac)
        val ry = baseUnit * 0.042f * depthScale * (0.65f + 0.35f * liftFrac)
        val sy = groundY + (if (isFar) -baseUnit * 0.035f else baseUnit * 0.015f)
        matrix.reset()
        matrix.setScale(rx, ry)
        matrix.postTranslate(worldX, sy)
        pawShadowGradient.setLocalMatrix(matrix)
        pawShadowPaint.alpha = ((if (isFar) 155f else 210f) * liftFrac * liftFrac).toInt().coerceIn(0, 220)
        canvas.drawOval(worldX - rx, sy - ry, worldX + rx, sy + ry, pawShadowPaint)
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

        // Depth-lane scaling & subtle background atmospheric tint when passing behind another dog!
        val depthScale = (1f + dog.depthLayer.coerceIn(-1f, 1f) * 0.048f)
        val isBgLane = dog.depthLayer < -0.25f
        val mainPaint = if (isBgLane) bgLanePaint else spritePaint
        val farPaint = if (isBgLane) bgFarLimbPaint else farLimbPaint

        // Sleeping pose: draw high-res Pixar-3D curled cell 20 smoothly nestled in open-screen dog bed
        if (dog.action == DogAction.SLEEP) {
            val bedFitScale = if (dog.inBed) 1f - dog.bedSettlePhase.coerceIn(0f, 1f) * 0.08f else 1f
            val breath = 1f + sin(dog.sleepBreathPhase) * 0.020f
            val targetH = min(baseUnit * 1.44f * dog.breed.heightScale * 0.84f * bedFitScale, baseUnit * 1.08f)
            val drawH = targetH / 0.88f
            val drawW = drawH
            val faceSign = if (dog.facing >= 0f) 1f else -1f
            val bedPocketOffsetY = if (dog.inBed) -baseUnit * 0.34f * dog.bedSettlePhase.coerceIn(0f, 1f) else dog.laneOffsetY

            canvas.save()
            canvas.translate(dog.x, dog.y + bedPocketOffsetY)
            canvas.scale(faceSign, breath)
            srcRect.set(
                (CELL_SLEEP % RIG_COLS) * cellSize,
                (CELL_SLEEP / RIG_COLS) * cellSize,
                (CELL_SLEEP % RIG_COLS + 1) * cellSize,
                (CELL_SLEEP / RIG_COLS + 1) * cellSize
            )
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

        // Dedicated 3D Braced Low-Reach Bed-Drag Pose (Cell 24): all 4 paws planted flat, jaws gripping bed bolster!
        if (dog.action == DogAction.DRAG_BED || dog.bedPulling) {
            val faceSign = if (dog.facing >= 0f) 1f else -1f
            val targetH = baseUnit * 1.40f * dog.breed.heightScale * BED_DRAG_SCALE * depthScale
            val drawH = targetH / 0.88f
            val drawW = drawH
            val p = dog.bedPullPhase.coerceIn(0f, 1f)
            val heave = if (p < 0.58f) sin((p / 0.58f) * PI.toFloat()) else 0f
            val strainX = 1f + heave * 0.024f
            val strainY = 1f - heave * 0.016f
            val stepShiftY = -abs(sin(p * 2f * PI.toFloat())) * baseUnit * 0.016f
            val floorY = dog.y + dog.laneOffsetY

            // 4 grounded contact shadows directly under braced paws (zero floating!)
            drawPawContactShadow(canvas, dog.x - drawW * 0.30f * faceSign, floorY, 0f, baseUnit, isFar = false, depthScale = depthScale)
            drawPawContactShadow(canvas, dog.x - drawW * 0.14f * faceSign, floorY, 0f, baseUnit, isFar = true, depthScale = depthScale)
            drawPawContactShadow(canvas, dog.x + drawW * 0.10f * faceSign, floorY, 0f, baseUnit, isFar = false, depthScale = depthScale)
            drawPawContactShadow(canvas, dog.x + drawW * 0.24f * faceSign, floorY, 0f, baseUnit, isFar = true, depthScale = depthScale)

            canvas.save()
            canvas.translate(dog.x, floorY + stepShiftY)
            canvas.scale(faceSign * strainX, strainY)
            srcRect.set(
                (CELL_BED_DRAG % RIG_COLS) * cellSize,
                (CELL_BED_DRAG / RIG_COLS) * cellSize,
                (CELL_BED_DRAG % RIG_COLS + 1) * cellSize,
                (CELL_BED_DRAG / RIG_COLS + 1) * cellSize
            )
            dstRect.set(-drawW * 0.5f, -drawH * 0.94f, drawW * 0.5f, drawH * 0.06f)
            mainPaint.alpha = 255
            canvas.drawBitmap(sheet, srcRect, dstRect, mainPaint)
            canvas.restore()
            return
        }

        val targetH = baseUnit * 1.40f * dog.breed.heightScale * depthScale
        val drawH = targetH / 0.88f
        val drawW = drawH
        val fitH = if (spec.aspect >= 1f) 0.88f / spec.aspect else 0.88f
        val fitW = if (spec.aspect >= 1f) 0.88f else 0.88f * spec.aspect
        val fitX = (1f - fitW) * 0.5f
        val fitY = 0.94f - fitH

        fun lx(u: Float): Float = -drawW * 0.5f + (fitX + u * fitW) * drawW
        fun ly(v: Float): Float = -drawH * 0.94f + (fitY + v * fitH) * drawH

        // ---- 9-ANGLE SMOOTH 3D TURNAROUND (+90° -> +67.5° -> +45° -> +22.5° -> 0° -> -22.5° -> -45° -> -67.5° -> -90°) ----
        val turnStrip = rigBmp.turnStrip
        val turnT = dog.turnProgress.coerceIn(0f, 1f)
        val turnStepHopY = if (turnT < 0.999f) -abs(sin(turnT * 2f * PI.toFloat())) * baseUnit * 0.022f else 0f

        fun drawTurnStripFrame(frameSlot: Int, flipSign: Float, alpha: Int, yOff: Float, scaleY: Float) {
            if (alpha <= 5 || turnStrip == null || turnStrip.isRecycled) return
            val tcs = (turnStrip.width / 4).coerceAtLeast(1)
            val slot = frameSlot.coerceIn(0, 3)
            canvas.save()
            canvas.translate(dog.x, dog.y + dog.laneOffsetY + yOff)
            canvas.scale(flipSign, scaleY)
            srcRect.set(slot * tcs, 0, (slot + 1) * tcs, turnStrip.height)
            dstRect.set(-drawW * 0.5f, -drawH * 0.94f, drawW * 0.5f, drawH * 0.06f)
            mainPaint.alpha = alpha.coerceIn(0, 255)
            canvas.drawBitmap(turnStrip, srcRect, dstRect, mainPaint)
            canvas.restore()
        }

        // Map keyframe index 1..7 onto (turnStripSlot 0..3, horizontal flip relative to startSign)
        fun turnSlotForKey(k: Int): Int = when (k) {
            1, 7 -> 0 // +67.5° / -67.5°
            2, 6 -> 1 // +45.0° / -45.0°
            3, 5 -> 2 // +22.5° / -22.5°
            else -> 3 // 0.0° dead-front
        }

        var sideAlpha = 255
        var edgeTurnSlot = -1
        var edgeTurnSign = 1f
        var edgeTurnAlpha = 0

        if (turnT < 0.999f && turnStrip != null && !turnStrip.isRecycled) {
            val startSign = if (dog.turnStartFacing >= 0f) 1f else -1f
            val pos = (turnT * 8f).coerceIn(0f, 8f)
            val breathY = 1f + sin(dog.breathPhase) * 0.012f
            val gY = dog.groundY + dog.laneOffsetY
            val airL = max(0f, dog.groundY - dog.y)

            if (pos in 1.0f..7.0f) {
                // Pure 9-frame 3D turnaround across interior 22.5° increments!
                val kA = pos.toInt().coerceIn(1, 6)
                val kB = kA + 1
                val f = (pos - kA).coerceIn(0f, 1f)
                val sm = f * f * (3f - 2f * f)
                val signA = if (kA <= 4) startSign else -startSign
                val signB = if (kB <= 4) startSign else -startSign

                drawPawContactShadow(canvas, dog.x - drawW * 0.13f, gY, airL, baseUnit, isFar = false, depthScale = depthScale)
                drawPawContactShadow(canvas, dog.x + drawW * 0.13f, gY, airL, baseUnit, isFar = false, depthScale = depthScale)
                drawPawContactShadow(canvas, dog.x - drawW * 0.22f * signA, gY, airL, baseUnit, isFar = true, depthScale = depthScale)

                val aA = ((1f - sm) * 255f).toInt().coerceIn(0, 255)
                val aB = (sm * 255f).toInt().coerceIn(0, 255)
                drawTurnStripFrame(turnSlotForKey(kA), signA, aA, turnStepHopY, breathY)
                drawTurnStripFrame(turnSlotForKey(kB), signB, aB, turnStepHopY, breathY)
                mainPaint.alpha = 255
                return
            } else if (pos < 1.0f) {
                // Smooth entry: Articulated side (+90°) -> +67.5°
                val sm = pos * pos * (3f - 2f * pos)
                sideAlpha = ((1f - sm) * 255f).toInt().coerceIn(0, 255)
                edgeTurnSlot = 0
                edgeTurnSign = startSign
                edgeTurnAlpha = (sm * 255f).toInt().coerceIn(0, 255)
            } else {
                // Smooth exit: -67.5° -> Articulated target side (-90°)
                val f = (pos - 7f).coerceIn(0f, 1f)
                val sm = f * f * (3f - 2f * f)
                edgeTurnSlot = 0
                edgeTurnSign = -startSign
                edgeTurnAlpha = ((1f - sm) * 255f).toInt().coerceIn(0, 255)
                sideAlpha = (sm * 255f).toInt().coerceIn(0, 255)
            }
        } else if (dog.frontLookBlend > 0.02f && turnStrip != null && !turnStrip.isRecycled) {
            // Casual friendly idle glance toward user smoothly through +67.5° -> +45°!
            val dirSign = if (dog.facing >= 0f) 1f else -1f
            val pos = dog.frontLookBlend.coerceIn(0f, 1f) * 2f
            val breathY = 1f + sin(dog.breathPhase) * 0.012f
            if (pos >= 1.0f) {
                val f = (pos - 1f).coerceIn(0f, 1f)
                val sm = f * f * (3f - 2f * f)
                val gY = dog.groundY + dog.laneOffsetY
                val airL = max(0f, dog.groundY - dog.y)
                drawPawContactShadow(canvas, dog.x - drawW * 0.13f, gY, airL, baseUnit, isFar = false, depthScale = depthScale)
                drawPawContactShadow(canvas, dog.x + drawW * 0.13f, gY, airL, baseUnit, isFar = false, depthScale = depthScale)
                drawTurnStripFrame(0, dirSign, ((1f - sm) * 255f).toInt(), 0f, breathY)
                drawTurnStripFrame(1, dirSign, (sm * 255f).toInt(), 0f, breathY)
                mainPaint.alpha = 255
                return
            } else {
                val sm = pos * pos * (3f - 2f * pos)
                sideAlpha = ((1f - sm) * 255f).toInt().coerceIn(0, 255)
                edgeTurnSlot = 0
                edgeTurnSign = dirSign
                edgeTurnAlpha = (sm * 255f).toInt().coerceIn(0, 255)
            }
        }

        // ---- SOLVE 60-120 FPS ARTICULATED RIG POSE (SHARED WITH WORLD MOUTH COORDINATES!) ----
        solveArticulatedPose(dog, spec, baseUnit, poseOut)
        val bodyPitchDeg = poseOut.bodyPitchDeg
        val bodyPivotX = poseOut.bodyPivotX
        val bodyPivotY = poseOut.bodyPivotY
        val spineArch = poseOut.spineArch
        val tailDeg = poseOut.tailDeg
        val neckDeg = poseOut.neckDeg
        val earDeg = poseOut.earDeg
        val nHUp = poseOut.nHUp; val nHLo = poseOut.nHLo; val nHPaw = poseOut.nHPaw
        val fHUp = poseOut.fHUp; val fHLo = poseOut.fHLo; val fHPaw = poseOut.fHPaw
        val nFUp = poseOut.nFUp; val nFLo = poseOut.nFLo; val nFPaw = poseOut.nFPaw
        val fFUp = poseOut.fFUp; val fFLo = poseOut.fFLo; val fFPaw = poseOut.fFPaw
        val faceSign = poseOut.faceSign
        val squashX = poseOut.squashX
        val squashY = poseOut.squashY
        val bodyOriginY = poseOut.bodyOriginY
        val bp = dog.barkPulse.coerceIn(0f, 1f)

        val floorPlaneY = dog.groundY + dog.laneOffsetY
        val airLiftBody = max(0f, dog.groundY - dog.y)

        // ---- DRAW 4 LIVE FORWARD-KINEMATICS PER-PAW 3D CONTACT SHADOWS ON THE FLOOR! ----
        if (!dog.inBed) {
            fun projectPawShadow(
                rx: Float, ry: Float, mx: Float, my: Float, px: Float, py: Float,
                uDeg: Float, lDeg: Float, pDeg: Float, isFar: Boolean
            ) {
                computeFkPawLocal(rx, ry, mx, my, px, py, uDeg, lDeg, pDeg, fkPoint)
                val wx = dog.x + fkPoint[0] * faceSign * squashX
                val wy = bodyOriginY + fkPoint[1] * squashY
                val pawAir = max(0f, floorPlaneY - wy) + airLiftBody * 0.35f
                drawPawContactShadow(canvas, wx, floorPlaneY, pawAir, baseUnit, isFar, depthScale)
            }
            projectPawShadow(lx(spec.fHipX), ly(spec.fHipY), lx(spec.fHockX), ly(spec.fHockY), lx(spec.fAnkX), ly(spec.fAnkY), fHUp, fHLo, fHPaw, isFar = true)
            projectPawShadow(lx(spec.fShX), ly(spec.fShY), lx(spec.fElbX), ly(spec.fElbY), lx(spec.fWriX), ly(spec.fWriY), fFUp, fFLo, fFPaw, isFar = true)
            projectPawShadow(lx(spec.nHipX), ly(spec.nHipY), lx(spec.nHockX), ly(spec.nHockY), lx(spec.nAnkX), ly(spec.nAnkY), nHUp, nHLo, nHPaw, isFar = false)
            projectPawShadow(lx(spec.nShX), ly(spec.nShY), lx(spec.nElbX), ly(spec.nElbY), lx(spec.nWriX), ly(spec.nWriY), nFUp, nFLo, nFPaw, isFar = false)
        }

        if (sideAlpha > 6) {
            canvas.save()
            canvas.translate(dog.x, bodyOriginY)
            canvas.scale(faceSign * squashX, squashY)
            if (abs(bodyPitchDeg) > 0.1f) {
                canvas.rotate(bodyPitchDeg, bodyPivotX, bodyPivotY)
            }

            dstRect.set(-drawW * 0.5f, -drawH * 0.94f, drawW * 0.5f, drawH * 0.06f)
            mainPaint.alpha = sideAlpha
            farPaint.alpha = sideAlpha

            fun drawPart(cellIdx: Int, px: Float, py: Float, deg: Float, p: Paint) {
                canvas.save()
                if (abs(deg) > 0.12f) canvas.rotate(deg, px, py)
                val col = cellIdx % RIG_COLS
                val row = cellIdx / RIG_COLS
                srcRect.set(col * cellSize, row * cellSize, (col + 1) * cellSize, (row + 1) * cellSize)
                canvas.drawBitmap(sheet, srcRect, dstRect, p)
                canvas.restore()
            }

            fun drawThreeJointLeg(
                cUp: Int, cLo: Int, cPaw: Int,
                rx: Float, ry: Float, mx: Float, my: Float, px: Float, py: Float,
                upDeg: Float, loDeg: Float, pawDeg: Float,
                p: Paint
            ) {
                canvas.save()
                if (abs(upDeg) > 0.12f) canvas.rotate(upDeg, rx, ry)
                drawPart(cUp, 0f, 0f, 0f, p)
                canvas.save()
                if (abs(loDeg) > 0.12f) canvas.rotate(loDeg, mx, my)
                drawPart(cLo, 0f, 0f, 0f, p)
                drawPart(cPaw, px, py, pawDeg, p)
                canvas.restore()
                canvas.restore()
            }

            // 1. Tail
            drawPart(CELL_TAIL, lx(spec.tailX), ly(spec.tailY), tailDeg, mainPaint)

            // 2. Far Hind 3-Joint Leg
            drawThreeJointLeg(
                CELL_FH_UP, CELL_FH_LO, CELL_FH_PAW,
                lx(spec.fHipX), ly(spec.fHipY), lx(spec.fHockX), ly(spec.fHockY), lx(spec.fAnkX), ly(spec.fAnkY),
                fHUp, fHLo, fHPaw, farPaint
            )

            // 3. Far Front 3-Joint Leg
            drawThreeJointLeg(
                CELL_FF_UP, CELL_FF_LO, CELL_FF_PAW,
                lx(spec.fShX), ly(spec.fShY), lx(spec.fElbX), ly(spec.fElbY), lx(spec.fWriX), ly(spec.fWriY),
                fFUp, fFLo, fFPaw, farPaint
            )

            // 4. Flexible 6x4 Spine/Torso Mesh
            if (dog.action == DogAction.PEE && dog.peeStreamProgress > 0.05f) {
                val pStartX = lx(spec.nHipX) + drawW * 0.04f
                val pStartY = ly(spec.nHipY) + drawH * 0.09f
                drawPeeStream(canvas, pStartX, pStartY, dog.peeTargetX * faceSign, 0f, dog.peeStreamProgress, baseUnit)
            }
            val tuck = dog.stomachTuck.coerceIn(0f, 1f)
            val breathSwell = sin(dog.breathPhase) * 0.013f * drawH
            var vi = 0
            for (r in 0..MESH_ROWS) {
                val fy = r.toFloat() / MESH_ROWS.toFloat()
                val yBase = dstRect.top + fy * drawH
                for (c in 0..MESH_COLS) {
                    val fx = c.toFloat() / MESH_COLS.toFloat()
                    val xBase = dstRect.left + fx * drawW
                    val midSpan = sin(PI.toFloat() * ((fx - 0.22f) / 0.56f).coerceIn(0f, 1f))
                    val lowerWeight = ((fy - 0.34f) / 0.66f).coerceIn(0f, 1f)
                    val stomachPull = midSpan * lowerWeight * tuck * drawH * 0.088f
                    val spineFlexY = -midSpan * spineArch * drawH * 0.036f
                    val spineStretchX = (fx - 0.5f) * (-spineArch) * drawW * 0.035f
                    torsoMeshVerts[vi++] = xBase + stomachPull * 0.12f + spineStretchX
                    torsoMeshVerts[vi++] = yBase - stomachPull + spineFlexY + lowerWeight * midSpan * breathSwell
                }
            }
            canvas.drawBitmapMesh(rigBmp.torso, MESH_COLS, MESH_ROWS, torsoMeshVerts, 0, null, 0, mainPaint)

            // 5. Near Hind 3-Joint Leg
            drawThreeJointLeg(
                CELL_NH_UP, CELL_NH_LO, CELL_NH_PAW,
                lx(spec.nHipX), ly(spec.nHipY), lx(spec.nHockX), ly(spec.nHockY), lx(spec.nAnkX), ly(spec.nAnkY),
                nHUp, nHLo, nHPaw, mainPaint
            )

            // 6. Near Front 3-Joint Leg
            drawThreeJointLeg(
                CELL_NF_UP, CELL_NF_LO, CELL_NF_PAW,
                lx(spec.nShX), ly(spec.nShY), lx(spec.nElbX), ly(spec.nElbY), lx(spec.nWriX), ly(spec.nWriY),
                nFUp, nFLo, nFPaw, mainPaint
            )

            // 7. Articulated Head, True 3D Jaw-Clamped Holding, Blinking Eyelids & Spring Ear!
            canvas.save()
            canvas.rotate(neckDeg, lx(spec.neckX), ly(spec.neckY))
            val jx = lx(spec.jawX)
            val jy = ly(spec.jawY)
            val bx = lx(spec.biteX)
            val by = ly(spec.biteY)
            val tipX = lx(spec.jawTipX)
            val tipY = ly(spec.jawTipY)

            // Base pristine 3D Head
            drawPart(CELL_HEAD, 0f, 0f, 0f, mainPaint)

            val isHoldingItem = dog.hasBoneInMouth || dog.holdingToy
            if (isHoldingItem) {
                // TRUE 3D JAW-SANDWICH DEPTH ORDER:
                // 1) Dark inner-mouth cavity behind held item (suppresses panting tongue!)
                mouthInnerPaint.alpha = (232 * (sideAlpha / 255f)).toInt().coerceIn(0, 236)
                rect.set(jx - drawW * 0.008f, jy - drawH * 0.015f, bx + drawW * 0.032f, by + drawH * 0.040f)
                canvas.drawOval(rect, mouthInnerPaint)

                // 2) Clean lower jaw chin dropped underneath to match held item thickness!
                val holdJawDrop = when {
                    dog.hasBoneInMouth -> 10f + abs(sin(dog.chewPhase)) * 5.5f
                    dog.heldToyType == ToyType.TENNIS_BALL -> 14.5f
                    dog.heldToyType == ToyType.SQUEAKY_PLUSH -> 11.5f + abs(sin(dog.digPhase * 1.4f)) * 2.5f
                    else -> 10f
                }
                drawPart(CELL_JAW_LOWER, jx, jy, holdJawDrop, mainPaint)

                // 3) 3D Held Prop clamped squarely inside the jaws at (bx, by)!
                if (dog.hasBoneInMouth) {
                    val boneW = drawW * 0.28f
                    drawBone(canvas, bx + drawW * 0.012f, by + drawH * 0.014f, 10f + sin(dog.chewPhase) * 4f, boneW, sideAlpha / 255f)
                } else if (dog.heldToyType == ToyType.TENNIS_BALL) {
                    val bDiam = drawW * 0.145f
                    val br = bDiam * 0.5f
                    val bmp = tennisBallBitmap
                    if (bmp != null && !bmp.isRecycled) {
                        srcRect.set(0, 0, bmp.width, bmp.height)
                        boneDstRect.set(bx - br * 0.92f, by - br * 0.80f, bx + br * 1.08f, by + br * 1.20f)
                        mainPaint.alpha = sideAlpha
                        canvas.drawBitmap(bmp, srcRect, boneDstRect, mainPaint)
                    } else {
                        canvas.drawCircle(bx, by + br * 0.15f, br, ballYellowPaint)
                    }
                } else if (dog.heldToyType == ToyType.SQUEAKY_PLUSH) {
                    val pw = drawW * 0.255f
                    val bmp = squeakyPlushBitmap
                    val ph = if (bmp != null && bmp.width > 0) pw * (bmp.height.toFloat() / bmp.width.toFloat()) else pw * 0.65f
                    canvas.save()
                    canvas.translate(bx + drawW * 0.012f, by + drawH * 0.018f)
                    canvas.rotate(14f + sin(dog.digPhase * 1.8f) * 16f)
                    if (bmp != null && !bmp.isRecycled) {
                        srcRect.set(0, 0, bmp.width, bmp.height)
                        boneDstRect.set(-pw * 0.5f, -ph * 0.5f, pw * 0.5f, ph * 0.5f)
                        mainPaint.alpha = sideAlpha
                        canvas.drawBitmap(bmp, srcRect, boneDstRect, mainPaint)
                    }
                    canvas.restore()
                } else if (dog.heldToyType == ToyType.ROPE_TUG && dog.action != DogAction.TUG_WAR) {
                    // Single-dog rope carry: braided 3D rope clamped inside jaws & draping DOWN-FORWARD away from face!
                    val bmp = ropeTugBitmap
                    val rw = drawW * 0.40f
                    val rh = if (bmp != null && bmp.width > 0) rw * (bmp.height.toFloat() / bmp.width.toFloat()) else rw * 0.36f
                    canvas.save()
                    canvas.translate(bx, by)
                    canvas.rotate(56f + sin(dog.stridePhase) * 8f)
                    if (bmp != null && !bmp.isRecycled) {
                        srcRect.set(0, 0, bmp.width, bmp.height)
                        // Anchor upper braided segment inside bite (x=0) so bulk drapes cleanly downward-forward!
                        boneDstRect.set(-rw * 0.18f, -rh * 0.48f, rw * 0.82f, rh * 0.52f)
                        mainPaint.alpha = sideAlpha
                        canvas.drawBitmap(bmp, srcRect, boneDstRect, mainPaint)
                    }
                    canvas.restore()
                }

                // 4) Soft ambient contact shadow cast by upper lip onto top edge of held prop
                lipShadowPaint.alpha = (110 * (sideAlpha / 255f)).toInt().coerceIn(0, 120)
                rect.set(bx - drawW * 0.055f, by - drawH * 0.012f, bx + drawW * 0.065f, by + drawH * 0.024f)
                canvas.drawOval(rect, lipShadowPaint)

                // 5) Crisp 3D Upper Muzzle & Upper Lip Cap (Cell 23) ON TOP!
                drawPart(CELL_UPPER_MUZZLE_CAP, 0f, 0f, 0f, mainPaint)
            } else {
                // Seamless 3D Open-Mouth & Wet Tongue Overlay (Cell 16) for normal panting/barking!
                val mouthOpen = dog.jawOpen.coerceIn(0f, 1f)
                if (mouthOpen > 0.04f) {
                    val pantBobY = if (dog.action == DogAction.RUN || dog.action == DogAction.WALK || dog.action == DogAction.PLAY_BOW) {
                        sin(dog.breathPhase * 2.2f) * baseUnit * 0.012f * mouthOpen
                    } else 0f
                    val mouthSmooth = (mouthOpen * mouthOpen * (3f - 2f * mouthOpen)).coerceIn(0f, 1f)
                    val prevA = mainPaint.alpha
                    mainPaint.alpha = (prevA * mouthSmooth).toInt().coerceIn(0, 255)
                    canvas.save()
                    canvas.translate(0f, pantBobY)
                    drawPart(CELL_MOUTH_OPEN, 0f, 0f, 0f, mainPaint)
                    canvas.restore()

                    val activeJawDrop = max(bp * 12f, if (dog.action == DogAction.CHEW_BONE) abs(sin(dog.chewPhase)) * 9f else 0f)
                    if (activeJawDrop > 0.8f) {
                        mainPaint.alpha = prevA
                        drawPart(CELL_JAW_LOWER, jx, jy, activeJawDrop, mainPaint)
                    }
                    mainPaint.alpha = prevA
                }
            }

            // Pixel-Locked 3D Sculpted Blinking Eyelids (Cell 15)
            val blink = dog.blinkAmount.coerceIn(0f, 1f)
            if (blink > 0.02f) {
                val eyeTop = ly(spec.eyeTopY) - drawH * 0.012f
                val eyeBot = ly(spec.eyeBotY) + drawH * 0.010f
                val lidBottomY = eyeTop + (eyeBot - eyeTop) * blink
                canvas.save()
                canvas.clipRect(dstRect.left, eyeTop, dstRect.right, lidBottomY)
                drawPart(CELL_BLINK, 0f, 0f, 0f, mainPaint)
                canvas.restore()
            }

            // Spring-physics bouncing Near Ear (Cell 18)
            drawPart(CELL_EAR, lx(spec.earX), ly(spec.earY), earDeg, mainPaint)

            if (bp > 0.18f) {
                barkWavePaint.strokeWidth = max(1.5f, baseUnit * 0.048f)
                barkWavePaint.alpha = (bp * 225f * (sideAlpha / 255f)).toInt().coerceIn(0, 255)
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

        // Smooth edge cross-fade into/out of +67.5° turnaround frame at turn entry/exit!
        if (edgeTurnSlot >= 0 && edgeTurnAlpha > 6) {
            drawTurnStripFrame(edgeTurnSlot, edgeTurnSign, edgeTurnAlpha, turnStepHopY, squashY)
        }

        mainPaint.alpha = 255
        farPaint.alpha = 255
    }

    companion object {
        private const val RIG_COLS = 5
        private const val MESH_COLS = 6
        private const val MESH_ROWS = 4
        private const val ROPE_MESH_COLS = 10
        private const val BED_DRAG_SCALE = 1.18f

        private const val CELL_TAIL = 0
        private const val CELL_FH_UP = 1
        private const val CELL_FH_LO = 2
        private const val CELL_FH_PAW = 3
        private const val CELL_FF_UP = 4
        private const val CELL_FF_LO = 5
        private const val CELL_FF_PAW = 6
        private const val CELL_TORSO = 7
        private const val CELL_NH_UP = 8
        private const val CELL_NH_LO = 9
        private const val CELL_NH_PAW = 10
        private const val CELL_NF_UP = 11
        private const val CELL_NF_LO = 12
        private const val CELL_NF_PAW = 13
        private const val CELL_HEAD = 14
        private const val CELL_BLINK = 15
        private const val CELL_MOUTH_OPEN = 16
        private const val CELL_JAW_LOWER = 17
        private const val CELL_EAR = 18
        private const val CELL_TURN_FRONT = 19
        private const val CELL_SLEEP = 20
        private const val CELL_UPPER_MUZZLE_CAP = 23
        private const val CELL_BED_DRAG = 24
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
