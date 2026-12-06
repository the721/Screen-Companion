package com.screencompanions.app.characters.aviator

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import com.screencompanions.app.R
import com.screencompanions.app.state.CompanionRuntimeBus
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class AceExpression {
    CHEERFUL,
    BIG_GRIN,
    FOCUSED_READ,
    TINKER_SQUINT,
    FRUSTRATED,
    DIZZY_BONK,
    PROUD_PILOT,
    TURBULENCE_WHOA,
    SLEEPING_SNORE
}

enum class AceOutfit {
    AVIATOR,
    WINTER_HIKER,
    WILDERNESS_EXPLORER,
    WINDOW_WASHER
}

/**
 * Articulated arm pose relative to shoulder pivot in torso space.
 * angleDeg: 0 = straight down (+Y), negative = forward/up toward facing direction, positive = backward.
 */
class ArmPose3D(
    var angleDeg: Float = 10f,
    var elbowBendDeg: Float = 16f,
    var lengthDp: Float = 9.0f,
    var visible: Boolean = true
) {
    fun set(angleDeg: Float, elbowBendDeg: Float = 16f, lengthDp: Float = 9.0f, visible: Boolean = true) {
        this.angleDeg = angleDeg
        this.elbowBendDeg = elbowBendDeg
        this.lengthDp = lengthDp
        this.visible = visible
    }
}

/**
 * Full 3D pose state for Ace across all activities, transitions, and story acts.
 * Pre-allocated and mutated in-place each frame for zero GC pressure.
 */
class AcePose3D {
    // 0 = facing viewer (+Z), +90 = facing right (+X), -90 = facing left (-X), ±135 = 3/4 rear climbing
    var bodyYawDeg: Float = 75f
    var headYawDeg: Float = 75f
    var headPitchDeg: Float = 0f
    var headRollDeg: Float = 0f
    var headNeckTiltDeg: Float = 0f
    var torsoLeanDeg: Float = 0f

    var squashX: Float = 1f
    var squashY: Float = 1f

    var isSeated: Boolean = false
    var isAirborne: Boolean = false
    var strideFraction: Float = 0f // -1..+1 stride phase along facing axis
    var backFootLiftDp: Float = 0f
    var frontFootLiftDp: Float = 0f
    var kneeBendHint: Float = 0.25f

    var tailWagDeg: Float = -24f
    var earSwingDeg: Float = 8f
    var blinkAmount: Float = 0f
    var snoreBreath: Float = 0f

    var expression: AceExpression = AceExpression.CHEERFUL
    var outfit: AceOutfit = AceOutfit.AVIATOR
    var wearReadingGlasses: Boolean = false
    var gogglesOverEyes: Boolean = false

    val nearArm = ArmPose3D()
    val farArm = ArmPose3D()

    // Local warm bounce light from campfire or reading lamp (0..1)
    var warmLightStrength: Float = 0f
    var warmLightDirX: Float = 1f
}

/**
 * Shared 3D-projected volumetric storybook illustration rig for Ace.
 * Zero per-frame allocations: all Path, ProjectedPoint, FloatArray, and Shader instances
 * are pre-allocated and reused across frames.
 */
class AceCartoonRig {

    val materials = VolumetricMaterials()

    // Hand-illustrated 2D storybook Ace rig (1024x512, 4x2 grid of 256x256 cells)
    private var aceRigSheet: Bitmap? = null
    private var aceRigAttempted = false
    private val aceDecodeOpts = BitmapFactory.Options().apply { inScaled = false }
    private val aceSpritePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
        isDither = true
    }
    private val aceSrcRect = Rect()
    private val aceDstRect = RectF()
    private val aceEyeRect = RectF()

    // Pre-allocated reusable paths
    private val limbPath = Path()
    private val torsoPath = Path()
    private val torsoAoPath = Path()
    private val backSpotPath = Path()
    private val tailPath = Path()
    private val collarPath = Path()
    private val headUnionPath = Path()
    private val muzzleShadowPath = Path()
    private val snoutPeekPath = Path()
    private val helmetPath = Path()
    private val helmetHighlightPath = Path()
    private val earFlapPath = Path()
    private val earPath = Path()
    private val earSheenPath = Path()
    private val mouthPath = Path()
    private val tonguePath = Path()
    private val browPath = Path()
    private val seamPath = Path()

    // Reusable 3D projection scratchpoints
    private val pTmp = ProjectedPoint()
    private val pNose = ProjectedPoint()
    private val pEyeL = ProjectedPoint()
    private val pEyeR = ProjectedPoint()
    private val pBrowL0 = ProjectedPoint()
    private val pBrowL1 = ProjectedPoint()
    private val pBrowR0 = ProjectedPoint()
    private val pBrowR1 = ProjectedPoint()
    private val pMouthL = ProjectedPoint()
    private val pMouthC = ProjectedPoint()
    private val pMouthR = ProjectedPoint()
    private val pEarL = ProjectedPoint()
    private val pEarR = ProjectedPoint()
    private val pFlapL = ProjectedPoint()
    private val pFlapR = ProjectedPoint()
    private val pGoggleL = ProjectedPoint()
    private val pGoggleR = ProjectedPoint()
    private val pCrown = ProjectedPoint()
    private val pGlassArmL = ProjectedPoint()
    private val pGlassArmR = ProjectedPoint()

    // Continuous rim points across screen-horizontal s in [-1..+1] for glitch-free helmet contour
    private val rimSampleCount = 13
    private val rimScreenX = FloatArray(rimSampleCount)
    private val rimScreenY = FloatArray(rimSampleCount)

    // Body 3D landmarks
    private val pHipL = ProjectedPoint()
    private val pHipR = ProjectedPoint()
    private val pShoulderL = ProjectedPoint()
    private val pShoulderR = ProjectedPoint()
    private val pTailBase = ProjectedPoint()
    private val pBackSpot = ProjectedPoint()
    private val pCollarCenter = ProjectedPoint()

    // 2-bone IK scratch array [jointX, jointY, endX, endY]
    private val ikOut = FloatArray(4)

    // Continuous depth-interpolated shading & high-detail outfit paints (zero per-frame alloc)
    private val limbDepthTintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(0, 92, 86, 82)
    }
    private val parkaBluePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#1E4E79")
    }
    private val parkaTrimRedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#D62828")
    }
    private val explorerKhakiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#8C7A4B")
    }
    private val explorerPocketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#6B5B34")
    }
    private val hardHatYellowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFB703")
    }
    private val hardHatShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E09300")
    }
    private val workVestNavyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#2B4C7E")
    }
    private val safetyHarnessPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#212529")
    }
    private val bootLeatherPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#5C3A21")
    }
    private val backpackCanvasPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#3B6E52")
    }

    fun syncStrokeWidths(u: Float) {
        materials.syncStrokeWidths(u)
    }

    /**
     * Pass 1 of Character Draw: Grounded/Climbing Tail, Far Arm, Legs, and Volumetric Beagle Torso.
     * Local origin (0, 0) sits between Ace's feet on the floor or icon ledge.
     */
    fun drawBackAndTorso3D(
        canvas: Canvas,
        pose: AcePose3D,
        u: Float
    ) {
        syncStrokeWidths(u)

        val rig = ensureAceRigLoaded()
        if (rig != null) {
            drawStorybookBackAndTorso(canvas, rig, pose, u)
            return
        }

        val yawRad = Rig3DMath.degToRad(pose.bodyYawDeg)
        val leanRad = Rig3DMath.degToRad(pose.torsoLeanDeg)
        val cosY = cos(yawRad)
        val sinY = sin(yawRad)
        val turnT = sinY // smooth -1 (left) .. 0 (front) .. +1 (right)
        val focal = 105f * u

        Rig3DMath.project3D(-3.3f * u, -7.6f * u, 0f, yawRad, 0f, leanRad, focal, pHipL)
        Rig3DMath.project3D(3.3f * u, -7.6f * u, 0f, yawRad, 0f, leanRad, focal, pHipR)
        Rig3DMath.project3D(-4.8f * u, -18.8f * u, 0f, yawRad, 0f, leanRad, focal, pShoulderL)
        Rig3DMath.project3D(4.8f * u, -18.8f * u, 0f, yawRad, 0f, leanRad, focal, pShoulderR)
        Rig3DMath.project3D(0f, -9.8f * u, -6.4f * u, yawRad, 0f, leanRad, focal, pTailBase)
        Rig3DMath.project3D(0f, -13.4f * u, -5.8f * u, yawRad, 0f, leanRad, focal, pBackSpot)

        canvas.save()
        canvas.scale(pose.squashX, pose.squashY, 0f, 0f)

        // 1. Tail behind torso when on back hemisphere
        if (pTailBase.z < 0.8f * u) {
            drawWaggingTail3D(canvas, pTailBase, turnT, pose.tailWagDeg, u)
        }

        // 2. Far-side Arm (when behind torso plane) — continuous depth shading so turning never skips colors!
        val leftIsFar = pShoulderL.z < pShoulderR.z
        val farShoulder = if (leftIsFar) pShoulderL else pShoulderR
        if (pose.farArm.visible && farShoulder.z < 0.5f * u) {
            val farArmDepth = ((-farShoulder.z) / (5.0f * u)).coerceIn(0f, 1f)
            drawArticulatedArm3D(
                canvas = canvas,
                shoulderX = farShoulder.x,
                shoulderY = farShoulder.y,
                arm = pose.farArm,
                turnT = turnT,
                depthShadeRatio = farArmDepth,
                u = u
            )
        }

        // 3. Far-side Leg (smoothly interpolated paw orientation & continuous depth shading across turnT)
        val backHip = if (leftIsFar) pHipL else pHipR
        val frontHip = if (leftIsFar) pHipR else pHipL
        val backHipDepth = ((-backHip.z) / (3.8f * u)).coerceIn(0f, 1f)
        val frontHipDepth = ((-frontHip.z) / (3.8f * u)).coerceIn(0f, 1f)
        if (!pose.isSeated) {
            val strideX = pose.strideFraction * 5.2f * u * turnT
            val backFootX = backHip.x - strideX
            val backFootY = -pose.backFootLiftDp * u
            drawArticulatedLeg3D(
                canvas = canvas,
                hipX = backHip.x,
                hipY = backHip.y,
                footX = backFootX,
                footY = backFootY,
                turnT = turnT,
                depthShadeRatio = backHipDepth,
                drawBoot = pose.outfit != AceOutfit.AVIATOR,
                u = u
            )
        } else {
            drawSeatedPaw3D(
                canvas = canvas,
                hipX = backHip.x,
                pawX = backHip.x + turnT * 4.6f * u + (if (leftIsFar) -1.6f else 1.6f) * u,
                pawY = -1.5f * u,
                turnT = turnT,
                depthShadeRatio = backHipDepth,
                u = u
            )
        }

        // 4. Classic Plump Volumetric Beagle Torso + Back Saddle Spot / Outfit Parka-Vest-Harness
        drawVolumetricTorso3D(canvas, pose, turnT, cosY, pBackSpot, u)

        // 5. Near-side Leg
        if (!pose.isSeated) {
            val strideX = pose.strideFraction * 5.2f * u * turnT
            val frontFootX = frontHip.x + strideX
            val frontFootY = -pose.frontFootLiftDp * u
            drawArticulatedLeg3D(
                canvas = canvas,
                hipX = frontHip.x,
                hipY = frontHip.y,
                footX = frontFootX,
                footY = frontFootY,
                turnT = turnT,
                depthShadeRatio = frontHipDepth,
                drawBoot = pose.outfit != AceOutfit.AVIATOR,
                u = u
            )
        } else {
            drawSeatedPaw3D(
                canvas = canvas,
                hipX = frontHip.x,
                pawX = frontHip.x + turnT * 3.8f * u + (if (leftIsFar) 2.0f else -2.0f) * u,
                pawY = -0.3f * u,
                turnT = turnT,
                depthShadeRatio = frontHipDepth,
                u = u
            )
        }

        // 6. Tail in front when turned away (climbing ladder)
        if (pTailBase.z >= 0.8f * u) {
            drawWaggingTail3D(canvas, pTailBase, turnT, pose.tailWagDeg, u)
        }

        canvas.restore()
    }

    /**
     * Pass 2 of Character Draw: Snug 3D Scarf Collar, Continuous-Yaw Volumetric Head, and Near Arm.
     */
    fun drawCollarHeadAndFrontArm3D(
        canvas: Canvas,
        pose: AcePose3D,
        u: Float
    ) {
        syncStrokeWidths(u)

        val rig = ensureAceRigLoaded()
        if (rig != null) {
            drawStorybookHeadAndFrontArm(canvas, rig, pose, u)
            return
        }

        val yawRad = Rig3DMath.degToRad(pose.bodyYawDeg)
        val leanRad = Rig3DMath.degToRad(pose.torsoLeanDeg)
        val turnT = sin(yawRad)
        val focal = 105f * u

        Rig3DMath.project3D(-4.8f * u, -18.8f * u, 0f, yawRad, 0f, leanRad, focal, pShoulderL)
        Rig3DMath.project3D(4.8f * u, -18.8f * u, 0f, yawRad, 0f, leanRad, focal, pShoulderR)
        Rig3DMath.project3D(0f, -20.6f * u, 0f, yawRad, 0f, leanRad, focal, pCollarCenter)

        canvas.save()
        canvas.scale(pose.squashX, pose.squashY, 0f, 0f)

        val leftIsNear = pShoulderL.z >= pShoulderR.z
        val nearShoulder = if (leftIsNear) pShoulderL else pShoulderR
        val farShoulder = if (leftIsNear) pShoulderR else pShoulderL

        if (pose.farArm.visible && farShoulder.z >= 0.5f * u) {
            val farArmDepth = ((-farShoulder.z) / (5.0f * u)).coerceIn(0f, 1f)
            drawArticulatedArm3D(
                canvas = canvas,
                shoulderX = farShoulder.x,
                shoulderY = farShoulder.y,
                arm = pose.farArm,
                turnT = -turnT,
                depthShadeRatio = farArmDepth,
                u = u
            )
        }

        // 1. Snug 3D folded red aviator scarf collar
        drawScarfCollar3D(canvas, pCollarCenter.x, pCollarCenter.y, u)

        // 2. Continuous-Yaw Volumetric 3D Head (+ hard hat if WINDOW_WASHER)
        canvas.save()
        if (pose.headNeckTiltDeg != 0f) {
            canvas.rotate(pose.headNeckTiltDeg, pCollarCenter.x, pCollarCenter.y)
        }
        canvas.translate(pCollarCenter.x - turnT * 0.35f * u, pCollarCenter.y - 10.6f * u)
        drawHead3D(
            canvas = canvas,
            u = u,
            headYawDeg = pose.headYawDeg,
            headPitchDeg = pose.headPitchDeg,
            headRollDeg = pose.headRollDeg,
            expression = pose.expression,
            earSwingDeg = pose.earSwingDeg,
            blinkAmount = pose.blinkAmount,
            wearReadingGlasses = pose.wearReadingGlasses,
            gogglesOverEyes = pose.gogglesOverEyes,
            warmLightStrength = pose.warmLightStrength,
            warmLightDirX = pose.warmLightDirX,
            snoreBreath = pose.snoreBreath,
            outfit = pose.outfit
        )
        canvas.restore()

        // 3. Near-side articulated arm (continuous depth shading!)
        if (pose.nearArm.visible) {
            val nearArmDepth = ((-nearShoulder.z) / (5.0f * u)).coerceIn(0f, 1f)
            drawArticulatedArm3D(
                canvas = canvas,
                shoulderX = nearShoulder.x,
                shoulderY = nearShoulder.y,
                arm = pose.nearArm,
                turnT = turnT,
                depthShadeRatio = nearArmDepth,
                u = u
            )
        }

        canvas.restore()
    }

    private fun ensureAceRigLoaded(): Bitmap? {
        if (aceRigSheet == null && !aceRigAttempted) {
            val ctx = CompanionRuntimeBus.appContext ?: return null
            aceRigAttempted = true
            aceRigSheet = BitmapFactory.decodeResource(ctx.resources, R.drawable.ace_storybook_rig, aceDecodeOpts)
        }
        return aceRigSheet
    }

    private fun drawStorybookBackAndTorso(
        canvas: Canvas,
        rig: Bitmap,
        pose: AcePose3D,
        u: Float
    ) {
        val turnT = sin(Rig3DMath.degToRad(pose.bodyYawDeg))
        val facingSign = if (turnT >= -0.001f) 1f else -1f
        val turnScaleX = facingSign * (0.94f + 0.06f * abs(turnT))
        val drawH = 48.0f * u
        val drawW = drawH

        canvas.save()
        canvas.scale(pose.squashX, pose.squashY, 0f, 0f)
        if (pose.torsoLeanDeg != 0f) {
            canvas.rotate(pose.torsoLeanDeg, 0f, -6.5f * u)
        }
        canvas.scale(turnScaleX, 1f, 0f, 0f)

        val walkShift = pose.strideFraction * 1.8f * u
        val legSwing = pose.strideFraction * 24f

        // 0: Tail (behind torso)
        drawAceRigPart(rig, canvas, 0, 0.24f, 0.72f, 0f, 0f, pose.tailWagDeg, drawW, drawH)

        // 2: Far Arm (behind torso)
        if (pose.farArm.visible) {
            drawAceRigPart(rig, canvas, 2, 0.66f, 0.50f, 0f, 0f, pose.farArm.angleDeg * 0.85f, drawW, drawH)
        }

        // 1: Far Leg
        if (pose.isSeated) {
            drawAceRigPart(rig, canvas, 1, 0.62f, 0.77f, 0f, -1.2f * u, -62f, drawW, drawH)
        } else {
            drawAceRigPart(
                rig,
                canvas,
                1,
                0.62f,
                0.77f,
                -walkShift * 0.7f,
                -pose.backFootLiftDp * u,
                legSwing,
                drawW,
                drawH
            )
        }

        // 3: Torso
        drawAceRigPart(rig, canvas, 3, 0.50f, 0.60f, 0f, 0f, 0f, drawW, drawH)

        // 4: Near Leg
        if (pose.isSeated) {
            drawAceRigPart(rig, canvas, 4, 0.42f, 0.77f, 0f, -0.4f * u, -58f, drawW, drawH)
        } else {
            drawAceRigPart(
                rig,
                canvas,
                4,
                0.42f,
                0.77f,
                walkShift * 0.8f,
                -pose.frontFootLiftDp * u,
                -legSwing,
                drawW,
                drawH
            )
        }

        canvas.restore()
    }

    private fun drawStorybookHeadAndFrontArm(
        canvas: Canvas,
        rig: Bitmap,
        pose: AcePose3D,
        u: Float
    ) {
        val turnT = sin(Rig3DMath.degToRad(pose.bodyYawDeg))
        val facingSign = if (turnT >= -0.001f) 1f else -1f
        val turnScaleX = facingSign * (0.94f + 0.06f * abs(turnT))
        val headTurnT = sin(Rig3DMath.degToRad(pose.headYawDeg))
        val headSameSide = (headTurnT >= -0.001f) == (turnT >= -0.001f)
        val drawH = 48.0f * u
        val drawW = drawH

        canvas.save()
        canvas.scale(pose.squashX, pose.squashY, 0f, 0f)
        if (pose.torsoLeanDeg != 0f) {
            canvas.rotate(pose.torsoLeanDeg, 0f, -6.5f * u)
        }
        canvas.scale(turnScaleX, 1f, 0f, 0f)

        // Classic bright folded red aviator scarf collar around Ace's neck
        drawScarfCollar3D(canvas, 0f, -22.2f * u, u * 0.96f)

        // 5 & 6: Illustrated Head + Articulated Hound Ear
        canvas.save()
        if (!headSameSide) {
            canvas.scale(-1f, 1f, 0f, -25.0f * u)
        }
        val headTilt = (pose.headPitchDeg * 0.48f + pose.headRollDeg * 0.45f + pose.headNeckTiltDeg * 0.80f)
            .coerceIn(-36f, 36f)
        val breathScale = 1f + pose.snoreBreath * 0.025f
        if (pose.snoreBreath > 0.01f) {
            canvas.scale(breathScale, breathScale, 0f, -25.0f * u)
        }

        drawAceRigPart(rig, canvas, 5, 0.50f, 0.44f, 0f, 0f, headTilt, drawW, drawH)

        // Swing ear cleanly from its upper-crown pivot in head space
        val earAngle = headTilt + (pose.earSwingDeg - 8f) * 0.85f
        drawAceRigPart(rig, canvas, 6, 0.31f, 0.21f, 0f, 0f, earAngle, drawW, drawH)

        if (pose.wearReadingGlasses) {
            canvas.save()
            val headPivotX = 0f
            val headPivotY = -drawH * 0.88f + 0.44f * (drawH * 0.88f)
            canvas.rotate(headTilt, headPivotX, headPivotY)
            materials.glassesWirePaint.strokeWidth = max(1.1f, u * 0.55f)
            aceEyeRect.set(-1.2f * u, -32.6f * u, 3.0f * u, -28.4f * u)
            canvas.drawOval(aceEyeRect, materials.glassesTintPaint)
            canvas.drawOval(aceEyeRect, materials.glassesWirePaint)
            aceEyeRect.set(3.4f * u, -32.4f * u, 7.2f * u, -28.6f * u)
            canvas.drawOval(aceEyeRect, materials.glassesTintPaint)
            canvas.drawOval(aceEyeRect, materials.glassesWirePaint)
            canvas.restore()
        }
        canvas.restore()

        // 7: Near Arm
        if (pose.nearArm.visible) {
            drawAceRigPart(rig, canvas, 7, 0.36f, 0.50f, 0f, 0f, pose.nearArm.angleDeg * 0.85f, drawW, drawH)
        }

        canvas.restore()
    }

    private fun drawAceRigPart(
        rig: Bitmap,
        canvas: Canvas,
        cellIndex: Int,
        pivotXNorm: Float,
        pivotYNorm: Float,
        offsetX: Float,
        offsetY: Float,
        angleDeg: Float,
        drawW: Float,
        drawH: Float
    ) {
        val cellW = rig.width / 4
        val cellH = rig.height / 2
        val col = cellIndex % 4
        val row = cellIndex / 4
        aceSrcRect.set(col * cellW, row * cellH, (col + 1) * cellW, (row + 1) * cellH)

        val dstLeft = -drawW * 0.5f
        val dstTop = -drawH * 0.94f
        val fitH = drawH * 0.88f
        val fitW = fitH * ACE_RIG_ASPECT
        val px = -fitW * 0.5f + pivotXNorm * fitW
        val py = -fitH + pivotYNorm * fitH

        canvas.save()
        if (offsetX != 0f || offsetY != 0f) {
            canvas.translate(offsetX, offsetY)
        }
        if (angleDeg != 0f) {
            canvas.rotate(angleDeg, px, py)
        }
        aceDstRect.set(dstLeft, dstTop, drawW * 0.5f, drawH * 0.06f)
        canvas.drawBitmap(rig, aceSrcRect, aceDstRect, aceSpritePaint)
        canvas.restore()
    }

    companion object {
        private const val ACE_RIG_ASPECT = 0.5875576f
    }

    private fun drawVolumetricTorso3D(
        canvas: Canvas,
        pose: AcePose3D,
        turnT: Float,
        cosY: Float,
        backSpot: ProjectedPoint,
        u: Float
    ) {
        val bottomY = if (pose.isSeated) -2.2f * u else -5.0f * u
        val topY = -20.8f * u
        val absTurn = abs(turnT)
        val widthBoost = 1.0f + (1f - absTurn) * 0.14f
        val bellyShiftX = turnT * 2.2f * u
        val halfTop = 4.6f * u * widthBoost
        val halfBot = 6.2f * u * widthBoost

        torsoPath.reset()
        torsoPath.moveTo(-halfTop, topY)
        torsoPath.lineTo(halfTop, topY)
        torsoPath.cubicTo(
            halfTop + 1.9f * u + bellyShiftX * 0.3f,
            topY + 4.5f * u,
            halfBot + bellyShiftX * 0.55f,
            bottomY - 4.8f * u,
            halfBot * 0.86f + bellyShiftX * 0.25f,
            bottomY
        )
        torsoPath.cubicTo(
            halfBot * 0.3f,
            bottomY + 1.6f * u,
            -halfBot * 0.3f,
            bottomY + 1.6f * u,
            -halfBot * 0.86f + bellyShiftX * 0.25f,
            bottomY
        )
        torsoPath.cubicTo(
            -halfBot + bellyShiftX * 0.45f,
            bottomY - 4.8f * u,
            -halfTop - 1.9f * u + bellyShiftX * 0.25f,
            topY + 4.5f * u,
            -halfTop,
            topY
        )
        torsoPath.close()

        val centerY = (topY + bottomY) * 0.5f
        val rx = halfBot + 2.4f * u
        val ry = (bottomY - topY) * 0.55f
        materials.configureSphere(
            paint = materials.furSpherePaint,
            cx = turnT * 1.4f * u,
            cy = centerY - 1.2f * u,
            rx = rx,
            ry = ry,
            lightOffsetX = -0.30f,
            lightOffsetY = -0.36f
        )
        canvas.drawPath(torsoPath, materials.furSpherePaint)

        // Subtle ambient occlusion under the scarf collar
        torsoAoPath.reset()
        torsoAoPath.addOval(-halfTop * 0.96f, topY - 0.5f * u, halfTop * 0.96f, topY + 2.8f * u, Path.Direction.CW)
        canvas.drawPath(torsoAoPath, materials.furAoPaint)

        // Clip interior extras: plush orbiting black Beagle saddle spot + optional warm bounce light
        canvas.save()
        canvas.clipPath(torsoPath)

        if (backSpot.z > -3.2f * u || absTurn > 0.32f) {
            val spotFacingVis = ((-cosY + 1f) * 0.5f).coerceIn(0f, 1f)
            val spotRx = (1.9f + 2.2f * spotFacingVis) * u
            val spotRy = 3.6f * u
            materials.configureSphere(materials.velvetBlackPaint, backSpot.x, backSpot.y, spotRx, spotRy)
            backSpotPath.reset()
            backSpotPath.addOval(
                backSpot.x - spotRx,
                backSpot.y - spotRy,
                backSpot.x + spotRx,
                backSpot.y + spotRy,
                Path.Direction.CW
            )
            canvas.drawPath(backSpotPath, materials.velvetBlackPaint)
        }

        // Outfit torso gear rendered smoothly inside torso clip (Winter Parka, Explorer Vest, Window Washer Harness)
        when (pose.outfit) {
            AceOutfit.WINTER_HIKER -> {
                canvas.drawPath(torsoPath, parkaBluePaint)
                canvas.drawRect(-halfBot * 1.1f, centerY - 1.5f * u, halfBot * 1.1f, centerY + 1.8f * u, parkaTrimRedPaint)
                canvas.drawLine(turnT * 1.2f * u, topY, turnT * 1.2f * u, bottomY, materials.inkInnerPaint)
                canvas.drawLine(-halfBot, topY + 5.2f * u, halfBot, topY + 5.2f * u, materials.inkFinePaint)
                canvas.drawLine(-halfBot, bottomY - 4.2f * u, halfBot, bottomY - 4.2f * u, materials.inkFinePaint)
            }
            AceOutfit.WILDERNESS_EXPLORER -> {
                canvas.drawRect(-halfBot * 1.1f, topY, halfBot * 1.1f, bottomY - 1.2f * u, explorerKhakiPaint)
                canvas.drawRoundRect(turnT * 1.8f * u - 2.6f * u, centerY - 0.8f * u, turnT * 1.8f * u + 2.6f * u, centerY + 3.2f * u, 0.8f * u, 0.8f * u, explorerPocketPaint)
                canvas.drawLine(turnT * 1.2f * u, topY, turnT * 1.2f * u, bottomY - 1.2f * u, materials.inkInnerPaint)
            }
            AceOutfit.WINDOW_WASHER -> {
                canvas.drawRect(-halfBot * 1.1f, topY, halfBot * 1.1f, bottomY - 1.2f * u, workVestNavyPaint)
                safetyHarnessPaint.strokeWidth = (1.5f * u).coerceAtLeast(1.2f)
                canvas.drawLine(-halfTop * 0.65f, topY, halfBot * 0.55f, bottomY - 1.2f * u, safetyHarnessPaint)
                canvas.drawLine(halfTop * 0.65f, topY, -halfBot * 0.55f, bottomY - 1.2f * u, safetyHarnessPaint)
                canvas.drawCircle(turnT * 1.5f * u, centerY, 1.3f * u, materials.brassPaint)
            }
            AceOutfit.AVIATOR -> Unit
        }

        if (pose.warmLightStrength > 0.04f) {
            materials.drawRadialGlow(
                canvas = canvas,
                cx = pose.warmLightDirX * 4.5f * u,
                cy = centerY,
                radiusX = rx * 1.15f,
                radiusY = ry * 1.15f,
                paint = materials.warmBounceTintPaint,
                alpha = (pose.warmLightStrength * 115f).toInt()
            )
        }
        canvas.restore()

        canvas.drawPath(torsoPath, materials.inkOuterPaint)

        // Hiking backpack strapped neatly onto back when wearing WINTER_HIKER or WILDERNESS_EXPLORER outfit
        if (pose.outfit == AceOutfit.WINTER_HIKER || pose.outfit == AceOutfit.WILDERNESS_EXPLORER) {
            val packSideX = -turnT * 5.2f * u
            if (absTurn > 0.25f || cosY < 0.2f) {
                val pPaint = if (pose.outfit == AceOutfit.WINTER_HIKER) parkaTrimRedPaint else backpackCanvasPaint
                canvas.drawRoundRect(
                    packSideX - 3.6f * u, topY + 2.2f * u,
                    packSideX + 3.6f * u, topY + 11.8f * u,
                    2.0f * u, 2.0f * u, pPaint
                )
                canvas.drawRoundRect(
                    packSideX - 3.6f * u, topY + 2.2f * u,
                    packSideX + 3.6f * u, topY + 11.8f * u,
                    2.0f * u, 2.0f * u, materials.inkOuterPaint
                )
            }
        }
    }

    private fun drawWaggingTail3D(
        canvas: Canvas,
        tailBase: ProjectedPoint,
        turnT: Float,
        tailWagDeg: Float,
        u: Float
    ) {
        // Continuous tail direction & reach — never snaps across turnT = 0
        val tailDirX = -turnT
        val absReach = (0.28f + 0.72f * abs(turnT))
        val tailLen = 6.8f * absReach * u
        val sideSign = tailDirX

        canvas.save()
        canvas.translate(tailBase.x, tailBase.y)
        canvas.rotate(-sideSign * tailWagDeg)

        tailPath.reset()
        tailPath.moveTo(0f, -1.5f * u)
        tailPath.cubicTo(
            sideSign * tailLen * 0.45f, -3.2f * u,
            sideSign * tailLen * 1.05f, -2.5f * u,
            sideSign * tailLen * 1.12f, -0.2f * u
        )
        tailPath.cubicTo(
            sideSign * tailLen * 1.08f, 1.9f * u,
            sideSign * tailLen * 0.45f, 2.3f * u,
            0f, 1.5f * u
        )
        tailPath.close()

        materials.configureSphere(
            materials.furSpherePaint,
            sideSign * tailLen * 0.55f,
            -0.2f * u,
            max(2.2f * u, tailLen * 0.65f),
            2.5f * u
        )
        canvas.drawPath(tailPath, materials.furSpherePaint)
        canvas.drawPath(tailPath, materials.inkOuterPaint)
        canvas.restore()
    }

    private fun drawArticulatedLeg3D(
        canvas: Canvas,
        hipX: Float,
        hipY: Float,
        footX: Float,
        footY: Float,
        turnT: Float,
        depthShadeRatio: Float,
        drawBoot: Boolean = false,
        u: Float
    ) {
        val upperLen = 4.2f * u
        val lowerLen = 4.2f * u
        val ankleTargetY = footY - 1.9f * u

        Rig3DMath.solveTwoBone2D(
            rootX = hipX,
            rootY = hipY,
            targetX = footX,
            targetY = ankleTargetY,
            len1 = upperLen,
            len2 = lowerLen,
            bendDir = turnT,
            outJoint = ikOut
        )
        val kx = ikOut[0]
        val ky = ikOut[1]
        val ax = ikOut[2]
        val ay = ikOut[3]

        val absTurn = abs(turnT)
        val frontW = (1f - absTurn * 0.42f) * 2.4f * u
        val toeLeftX = ax + min(-frontW, turnT * 4.5f * u - 1.8f * u)
        val toeRightX = ax + max(frontW, turnT * 4.5f * u + 1.8f * u)
        val heelLeftX = ax + min(-2.1f * u, -turnT * 2.2f * u - 1.4f * u)
        val heelRightX = ax + max(2.1f * u, -turnT * 2.2f * u + 1.4f * u)

        val leftX = min(heelLeftX, toeLeftX)
        val rightX = max(heelRightX, toeRightX)
        val rHip = 2.25f * u
        val rKnee = 1.95f * u
        val pawH = 3.2f * u

        limbPath.reset()
        limbPath.moveTo(hipX - rHip, hipY)
        limbPath.quadTo(kx - rKnee, ky, leftX + 0.5f * u, footY - pawH * 0.72f)
        limbPath.cubicTo(
            leftX - 0.8f * u, footY - pawH * 0.35f,
            leftX - 0.5f * u, footY,
            leftX + 1.2f * u, footY
        )
        limbPath.lineTo(rightX - 1.2f * u, footY)
        limbPath.cubicTo(
            rightX + 0.6f * u, footY,
            rightX + 0.8f * u, footY - pawH * 0.40f,
            rightX - 0.6f * u, footY - pawH * 0.80f
        )
        limbPath.quadTo(kx + rKnee, ky, hipX + rHip, hipY)
        limbPath.close()

        materials.configureSphere(materials.furSpherePaint, (hipX + ax) * 0.5f, (hipY + footY) * 0.5f, 5.0f * u, 5.6f * u)
        canvas.drawPath(limbPath, materials.furSpherePaint)
        if (drawBoot) {
            canvas.save()
            canvas.clipPath(limbPath)
            canvas.drawRect(leftX - 2f * u, footY - 3.9f * u, rightX + 2f * u, footY + 0.5f * u, bootLeatherPaint)
            canvas.restore()
        }
        val tintAlpha = (depthShadeRatio.coerceIn(0f, 1f) * 36f).toInt()
        if (tintAlpha > 1) {
            limbDepthTintPaint.alpha = tintAlpha
            canvas.drawPath(limbPath, limbDepthTintPaint)
        }
        canvas.drawPath(limbPath, materials.inkOuterPaint)

        if (!drawBoot) {
            val frontCenter = ax + turnT * 2.5f * u
            val toeSpan = 1.3f * u
            canvas.drawLine(
                frontCenter - toeSpan * 0.45f, footY - 0.25f * u,
                frontCenter - toeSpan * 0.65f - turnT * 0.4f * u, footY - 1.65f * u,
                materials.inkInnerPaint
            )
            canvas.drawLine(
                frontCenter + toeSpan * 0.45f, footY - 0.25f * u,
                frontCenter + toeSpan * 0.25f - turnT * 0.4f * u, footY - 1.65f * u,
                materials.inkInnerPaint
            )
        }
    }

    private fun drawSeatedPaw3D(
        canvas: Canvas,
        hipX: Float,
        pawX: Float,
        pawY: Float,
        turnT: Float,
        depthShadeRatio: Float,
        u: Float
    ) {
        val dirReach = turnT * 4.4f * u
        val rx = 2.6f * u + abs(turnT) * 1.4f * u
        val cx = (hipX + pawX) * 0.5f + dirReach * 0.35f
        val cy = pawY - 1.9f * u

        limbPath.reset()
        limbPath.addOval(cx - rx, cy - 2.0f * u, cx + rx, cy + 2.0f * u, Path.Direction.CW)

        materials.configureSphere(materials.furSpherePaint, cx, cy, rx * 1.1f, 2.6f * u)
        canvas.drawPath(limbPath, materials.furSpherePaint)
        val tintAlpha = (depthShadeRatio.coerceIn(0f, 1f) * 36f).toInt()
        if (tintAlpha > 1) {
            limbDepthTintPaint.alpha = tintAlpha
            canvas.drawPath(limbPath, limbDepthTintPaint)
        }
        canvas.drawPath(limbPath, materials.inkOuterPaint)

        val tickX = cx + turnT * rx * 0.48f
        canvas.drawLine(tickX, cy + 1.7f * u, tickX - turnT * 0.7f * u, cy + 0.1f * u, materials.inkInnerPaint)
    }

    private fun drawArticulatedArm3D(
        canvas: Canvas,
        shoulderX: Float,
        shoulderY: Float,
        arm: ArmPose3D,
        turnT: Float,
        depthShadeRatio: Float,
        u: Float
    ) {
        val totalLen = arm.lengthDp * u
        val l1 = totalLen * 0.52f
        val l2 = totalLen * 0.50f
        val baseRad = Rig3DMath.degToRad(arm.angleDeg)
        val elbowRad = Rig3DMath.degToRad(arm.angleDeg - arm.elbowBendDeg)

        val armDir = (turnT * 1.15f).coerceIn(-1f, 1f)
        val elbowX = shoulderX - sin(baseRad) * armDir * l1
        val elbowY = shoulderY + cos(baseRad) * l1
        val handX = elbowX - sin(elbowRad) * armDir * l2
        val handY = elbowY + cos(elbowRad) * l2

        val d1x = elbowX - shoulderX
        val d1y = elbowY - shoulderY
        val len1 = hypot(d1x.toDouble(), d1y.toDouble()).toFloat().coerceAtLeast(1f)
        val n1x = -d1y / len1
        val n1y = d1x / len1

        val d2x = handX - elbowX
        val d2y = handY - elbowY
        val len2 = hypot(d2x.toDouble(), d2y.toDouble()).toFloat().coerceAtLeast(1f)
        val n2x = -d2y / len2
        val n2y = d2x / len2

        val njLen = hypot((n1x + n2x).toDouble(), (n1y + n2y).toDouble()).toFloat().coerceAtLeast(0.01f)
        val njx = (n1x + n2x) / njLen
        val njy = (n1y + n2y) / njLen

        val r0 = 1.90f * u
        val rMid = 2.00f * u
        val rTip = 2.40f * u

        val ax = d2x / len2
        val ay = d2y / len2

        limbPath.reset()
        limbPath.moveTo(shoulderX - n1x * r0, shoulderY - n1y * r0)
        limbPath.quadTo(elbowX - njx * rMid, elbowY - njy * rMid, handX - n2x * rTip, handY - n2y * rTip)
        limbPath.cubicTo(
            handX - n2x * rTip + ax * 2.7f * u, handY - n2y * rTip + ay * 2.7f * u,
            handX + n2x * rTip + ax * 2.7f * u, handY + n2y * rTip + ay * 2.7f * u,
            handX + n2x * rTip, handY + n2y * rTip
        )
        limbPath.quadTo(elbowX + njx * rMid, elbowY + njy * rMid, shoulderX + n1x * r0, shoulderY + n1y * r0)
        limbPath.close()

        materials.configureSphere(materials.furSpherePaint, (shoulderX + handX) * 0.5f, (shoulderY + handY) * 0.5f, 4.4f * u, 5.2f * u)
        canvas.drawPath(limbPath, materials.furSpherePaint)
        val tintAlpha = (depthShadeRatio.coerceIn(0f, 1f) * 36f).toInt()
        if (tintAlpha > 1) {
            limbDepthTintPaint.alpha = tintAlpha
            canvas.drawPath(limbPath, limbDepthTintPaint)
        }
        canvas.drawPath(limbPath, materials.inkOuterPaint)

        canvas.drawLine(
            handX + ax * 1.8f * u,
            handY + ay * 1.8f * u,
            handX + ax * 0.3f * u,
            handY + ay * 0.3f * u,
            materials.inkInnerPaint
        )
    }

    /**
     * Backward-compatible cartoon arm helper for vehicle/story callers.
     */
    fun drawCartoonArm(
        canvas: Canvas,
        lengthPx: Float,
        u: Float,
        shaded: Boolean = false
    ) {
        syncStrokeWidths(u)
        limbPath.reset()
        limbPath.moveTo(-1.9f * u, 0f)
        limbPath.quadTo(-2.2f * u, lengthPx * 0.62f, -2.4f * u, lengthPx - 2.1f * u)
        limbPath.cubicTo(
            -2.5f * u, lengthPx + 1.2f * u,
            2.7f * u, lengthPx + 1.2f * u,
            2.6f * u, lengthPx - 2.1f * u
        )
        limbPath.quadTo(2.2f * u, lengthPx * 0.62f, 1.9f * u, 0f)
        limbPath.close()

        val paint = if (shaded) materials.furShadedSpherePaint else materials.furSpherePaint
        materials.configureSphere(paint, 0f, lengthPx * 0.5f, 3.2f * u, lengthPx * 0.55f)
        canvas.drawPath(limbPath, paint)
        canvas.drawPath(limbPath, materials.inkOuterPaint)
        canvas.drawLine(0.55f * u, lengthPx + 0.3f * u, 0.45f * u, lengthPx - 1.5f * u, materials.inkInnerPaint)
    }

    fun drawScarfCollar(canvas: Canvas, neckCenterY: Float, u: Float) {
        drawScarfCollar3D(canvas, 0f, neckCenterY, u)
    }

    fun drawScarfCollar3D(canvas: Canvas, cx: Float, neckCenterY: Float, u: Float) {
        syncStrokeWidths(u)
        val topY = neckCenterY - 2.2f * u
        val botY = neckCenterY + 2.2f * u

        collarPath.reset()
        collarPath.moveTo(cx - 5.8f * u, topY + 0.35f * u)
        collarPath.quadTo(cx, topY - 0.7f * u, cx + 5.8f * u, topY + 0.35f * u)
        collarPath.quadTo(cx + 6.8f * u, neckCenterY, cx + 5.6f * u, botY - 0.25f * u)
        collarPath.quadTo(cx, botY + 0.85f * u, cx - 5.6f * u, botY - 0.25f * u)
        collarPath.quadTo(cx - 6.8f * u, neckCenterY, cx - 5.8f * u, topY + 0.35f * u)
        collarPath.close()

        materials.configureLinear(materials.scarletClothPaint, cx, topY, cx, botY)
        canvas.drawPath(collarPath, materials.scarletClothPaint)
        canvas.drawOval(cx - 5.3f * u, neckCenterY + 0.25f * u, cx + 5.3f * u, botY + 0.15f * u, materials.scarletClothShadePaint)
        canvas.drawPath(collarPath, materials.inkOuterPaint)
        canvas.drawLine(cx - 2.4f * u, neckCenterY - 0.15f * u, cx + 2.6f * u, neckCenterY + 0.45f * u, materials.inkInnerPaint)
    }

    /**
     * Master Continuous-Yaw Volumetric 3D Head Renderer!
     * Seamless unified Beagle head+muzzle contour across front/3-4/profile views,
     * smooth peeking snout on 3/4 rear views, and zero-jitter parametric leather helmet.
     *
     * Head center (0, 0) in local coordinates sits ~10.6*u above the collar.
     */
    fun drawHead3D(
        canvas: Canvas,
        u: Float,
        headYawDeg: Float,
        headPitchDeg: Float = 0f,
        headRollDeg: Float = 0f,
        expression: AceExpression = AceExpression.CHEERFUL,
        earSwingDeg: Float = 8f,
        blinkAmount: Float = 0f,
        wearReadingGlasses: Boolean = false,
        gogglesOverEyes: Boolean = false,
        warmLightStrength: Float = 0f,
        warmLightDirX: Float = 1f,
        snoreBreath: Float = 0f,
        outfit: AceOutfit = AceOutfit.AVIATOR
    ) {
        syncStrokeWidths(u)

        val yawRad = Rig3DMath.degToRad(headYawDeg)
        val pitchRad = Rig3DMath.degToRad(headPitchDeg)
        val rollRad = Rig3DMath.degToRad(headRollDeg)
        val sinY = sin(yawRad)
        val cosY = cos(yawRad)
        val absSin = abs(sinY)
        val focal = 98f * u

        // Project 3D head landmarks
        Rig3DMath.project3D(-9.0f * u, 0.2f * u, -0.8f * u, yawRad, pitchRad, rollRad, focal, pEarL)
        Rig3DMath.project3D(9.0f * u, 0.2f * u, -0.8f * u, yawRad, pitchRad, rollRad, focal, pEarR)
        Rig3DMath.project3D(-8.4f * u, -0.2f * u, 0.1f * u, yawRad, pitchRad, rollRad, focal, pFlapL)
        Rig3DMath.project3D(8.4f * u, -0.2f * u, 0.1f * u, yawRad, pitchRad, rollRad, focal, pFlapR)

        // Nose sits naturally right on the continuous Beagle muzzle tip!
        Rig3DMath.project3D(0f, -0.5f * u, 12.1f * u, yawRad, pitchRad, rollRad, focal, pNose)

        Rig3DMath.project3D(-3.3f * u, -2.0f * u, 8.2f * u, yawRad, pitchRad, rollRad, focal, pEyeL)
        Rig3DMath.project3D(3.3f * u, -2.0f * u, 8.2f * u, yawRad, pitchRad, rollRad, focal, pEyeR)

        Rig3DMath.project3D(-4.4f * u, -4.0f * u, 8.0f * u, yawRad, pitchRad, rollRad, focal, pBrowL0)
        Rig3DMath.project3D(-2.0f * u, -4.2f * u, 8.3f * u, yawRad, pitchRad, rollRad, focal, pBrowL1)
        Rig3DMath.project3D(2.0f * u, -4.2f * u, 8.3f * u, yawRad, pitchRad, rollRad, focal, pBrowR0)
        Rig3DMath.project3D(4.4f * u, -4.0f * u, 8.0f * u, yawRad, pitchRad, rollRad, focal, pBrowR1)

        Rig3DMath.project3D(-2.6f * u, 4.1f * u, 9.6f * u, yawRad, pitchRad, rollRad, focal, pMouthL)
        Rig3DMath.project3D(0f, 4.7f * u, 11.4f * u, yawRad, pitchRad, rollRad, focal, pMouthC)
        Rig3DMath.project3D(2.6f * u, 4.1f * u, 9.6f * u, yawRad, pitchRad, rollRad, focal, pMouthR)

        val goggleY = if (gogglesOverEyes) -2.0f * u else -5.9f * u
        val goggleZ = if (gogglesOverEyes) 9.4f * u else 7.8f * u
        Rig3DMath.project3D(-3.8f * u, goggleY, goggleZ, yawRad, pitchRad, rollRad, focal, pGoggleL)
        Rig3DMath.project3D(3.8f * u, goggleY, goggleZ, yawRad, pitchRad, rollRad, focal, pGoggleR)

        // 1. Far-side Floppy Ear & Leather Ear-Flap (z < 0)
        if (pEarL.z < 0f) drawEar3D(canvas, pEarL, isLeft = true, sinY = sinY, absTurn = absSin, earSwingDeg = earSwingDeg, u = u)
        if (pEarR.z < 0f) drawEar3D(canvas, pEarR, isLeft = false, sinY = sinY, absTurn = absSin, earSwingDeg = earSwingDeg, u = u)
        if (pFlapL.z < -0.9f * u) drawEarFlap3D(canvas, pFlapL, u)
        if (pFlapR.z < -0.9f * u) drawEarFlap3D(canvas, pFlapR, u)

        // 2. Seamless Continuous Beagle Head & Muzzle Silhouette
        val craniumRx = (9.5f - absSin * 0.45f) * u
        val craniumRy = 9.1f * u
        val craniumCy = 0.0f
        val pitchShiftY = sin(pitchRad) * 3.2f * u

        if (cosY >= -0.28f) {
            // Smooth front / 3-4 / full side-profile unified Beagle head+snout contour!
            buildUnifiedHeadAndSnoutPath(
                sinY = sinY,
                cosY = cosY,
                pitchShiftY = pitchShiftY,
                craniumRx = craniumRx,
                craniumRy = craniumRy,
                u = u
            )

            val muzzleReachX = sinY * 11.8f * u
            val centerHighlightX = sinY * 2.4f * u
            materials.configureSphere(
                paint = materials.furSpherePaint,
                cx = centerHighlightX,
                cy = craniumCy - 0.6f * u,
                rx = max(craniumRx, abs(muzzleReachX) * 0.92f) + 1.2f * u,
                ry = craniumRy * 1.06f,
                lightOffsetX = -0.30f,
                lightOffsetY = -0.36f
            )
            canvas.drawPath(headUnionPath, materials.furSpherePaint)

            // Interior clipped volumetric planes: glossy snout top, soft under-jaw shadow, forehead AO, warm fire bounce
            canvas.save()
            canvas.clipPath(headUnionPath)

            // Soft upper snout/cheek highlight sheen
            val sheenX = sinY * 5.6f * u
            canvas.drawOval(
                sheenX - 4.4f * u, -0.9f * u + pitchShiftY * 0.4f,
                sheenX + 4.4f * u, 2.2f * u + pitchShiftY * 0.4f,
                materials.furRimHighlightPaint
            )

            // Soft underside jaw & under-helmet-brim shadow
            muzzleShadowPath.reset()
            muzzleShadowPath.addOval(
                -craniumRx * 0.9f + sinY * 3.8f * u,
                5.4f * u + pitchShiftY * 0.3f,
                craniumRx * 0.9f + sinY * 6.8f * u,
                craniumRy * 1.25f,
                Path.Direction.CW
            )
            canvas.drawPath(muzzleShadowPath, materials.furAoPaint)

            // Cast ambient occlusion beneath leather helmet brow
            canvas.drawOval(
                -craniumRx * 1.05f,
                -4.8f * u + pitchShiftY * 0.4f,
                craniumRx * 1.05f,
                -2.0f * u + pitchShiftY * 0.4f,
                materials.furAoPaint
            )

            if (warmLightStrength > 0.04f) {
                materials.drawRadialGlow(
                    canvas = canvas,
                    cx = warmLightDirX * 5.2f * u,
                    cy = 2.0f * u,
                    radiusX = craniumRx * 1.2f,
                    radiusY = craniumRy * 1.05f,
                    paint = materials.warmBounceTintPaint,
                    alpha = (warmLightStrength * 110f).toInt()
                )
            }
            canvas.restore()

            canvas.drawPath(headUnionPath, materials.inkOuterPaint)
        } else {
            // 3/4 Rear / Full Back-of-Head View (climbing ladder, etc.): peeking side snout behind cranium!
            val peekReach = (absSin * 11.4f * u * ((1f + cosY) * 1.15f).coerceIn(0f, 1f))
            if (peekReach > 1.8f * u) {
                val peekSign = if (sinY >= 0f) 1f else -1f
                val tipX = peekSign * (6.2f * u + peekReach * 0.52f)
                val tipY = 1.6f * u + pitchShiftY
                snoutPeekPath.reset()
                snoutPeekPath.moveTo(0f, -1.6f * u)
                snoutPeekPath.cubicTo(
                    peekSign * 5.5f * u, -1.8f * u + pitchShiftY * 0.5f,
                    tipX, tipY - 3.6f * u,
                    tipX, tipY
                )
                snoutPeekPath.cubicTo(
                    tipX, tipY + 3.8f * u,
                    peekSign * 5.0f * u, 6.8f * u,
                    0f, 7.0f * u
                )
                snoutPeekPath.close()

                materials.configureSphere(materials.furShadedSpherePaint, tipX * 0.7f, tipY, 5.2f * u, 4.4f * u)
                canvas.drawPath(snoutPeekPath, materials.furShadedSpherePaint)
                canvas.drawPath(snoutPeekPath, materials.inkOuterPaint)
            }

            drawCraniumSphere(canvas, craniumCy, craniumRx, craniumRy, warmLightStrength, warmLightDirX, u)
            canvas.drawOval(-craniumRx, craniumCy - craniumRy, craniumRx, craniumCy + craniumRy, materials.inkOuterPaint)
        }

        // 3. Nose (glides cleanly with the snout tip)
        if (pNose.z > -1.2f * u) {
            val noseRx = (2.15f - absSin * 0.22f) * u * pNose.scale
            val noseRy = 1.72f * u * pNose.scale
            val nx = pNose.x
            val ny = pNose.y
            materials.configureSphere(materials.velvetBlackPaint, nx, ny, noseRx, noseRy)
            canvas.drawOval(nx - noseRx, ny - noseRy, nx + noseRx, ny + noseRy, materials.velvetBlackPaint)
            canvas.drawCircle(nx - noseRx * 0.30f, ny - noseRy * 0.30f, (0.48f * u * pNose.scale).coerceAtLeast(0.4f), materials.glintDotPaint)
        }

        // 4. Expressive Eyes, Brows & Mouth
        drawEyesAndMouth3D(canvas, u, expression, blinkAmount, cosY, snoreBreath)

        // 5. Optional Wire-Rimmed Reading Glasses
        if (wearReadingGlasses && cosY > -0.22f) {
            drawReadingGlasses3D(canvas, u, yawRad, pitchRad, rollRad, focal)
        }

        // 6. Glitch-Free Parametric Volumetric Leather Aviator Helmet OR Yellow Hard Hat (WINDOW_WASHER)
        if (outfit == AceOutfit.WINDOW_WASHER) {
            drawWindowWasherHardHat(canvas, u, craniumRx, craniumRy, pitchRad)
        } else {
            drawHelmetDome3D(canvas, u, yawRad, pitchRad, craniumRx, craniumRy)
        }

        // 7. Z-Sorted Prominent Brass & Sky-Blue Aviator Goggles
        if (pGoggleL.z <= pGoggleR.z) {
            if (pGoggleL.z > -3.2f * u) drawProjectedGoggle(canvas, pGoggleL, u)
            if (pGoggleR.z > -3.2f * u) drawProjectedGoggle(canvas, pGoggleR, u)
        } else {
            if (pGoggleR.z > -3.2f * u) drawProjectedGoggle(canvas, pGoggleR, u)
            if (pGoggleL.z > -3.2f * u) drawProjectedGoggle(canvas, pGoggleL, u)
        }
        // Subtle brass nose bridge between goggles when both are visible in front
        if (pGoggleL.z > 2.2f * u && pGoggleR.z > 2.2f * u) {
            canvas.drawLine(pGoggleL.x, pGoggleL.y, pGoggleR.x, pGoggleR.y, materials.strapDarkPaint)
        }

        // 8. Near-side Leather Ear-Flaps & Plush Floppy Beagle Ear
        if (pFlapL.z >= -0.9f * u) drawEarFlap3D(canvas, pFlapL, u)
        if (pFlapR.z >= -0.9f * u) drawEarFlap3D(canvas, pFlapR, u)
        if (pEarL.z >= 0f) drawEar3D(canvas, pEarL, isLeft = true, sinY = sinY, absTurn = absSin, earSwingDeg = earSwingDeg, u = u)
        if (pEarR.z >= 0f) drawEar3D(canvas, pEarR, isLeft = false, sinY = sinY, absTurn = absSin, earSwingDeg = earSwingDeg, u = u)
    }

    /**
     * Constructs a single, seamless, artist-crafted Snoopy/Beagle head + muzzle cubic Bezier contour.
     * At sinY == 0 it is a plump symmetric front face; as |sinY| approaches 1 it morphs continuously
     * into the classic rounded Beagle profile with brow-bridge dip and plump projecting muzzle.
     */
    private fun buildUnifiedHeadAndSnoutPath(
        sinY: Float,
        cosY: Float,
        pitchShiftY: Float,
        craniumRx: Float,
        craniumRy: Float,
        u: Float
    ) {
        val rM = sinY.coerceAtLeast(0f)   // 0..1 when facing right (+X)
        val lM = (-sinY).coerceAtLeast(0f) // 0..1 when facing left (-X)
        val frontness = cosY.coerceIn(0f, 1f)

        val topY = -craniumRy
        val botY = craniumRy - 0.6f * u

        // Right-side cheek / profile muzzle curve
        val rBrowX = craniumRx * (1f - rM * 0.42f)
        val rBrowY = -2.2f * u + rM * pitchShiftY * 0.4f
        val rMuzX = craniumRx + rM * 3.1f * u
        val rMuzY = 1.6f * u + rM * pitchShiftY
        val rJawX = craniumRx * 0.96f + rM * 1.4f * u
        val rJawY = 5.6f * u + rM * pitchShiftY * 0.5f

        // Left-side cheek / profile muzzle curve (symmetric with right when lM == rM == 0)
        val lBrowX = -craniumRx * (1f - lM * 0.42f)
        val lBrowY = -2.2f * u + lM * pitchShiftY * 0.4f
        val lMuzX = -craniumRx - lM * 3.1f * u
        val lMuzY = 1.6f * u + lM * pitchShiftY
        val lJawX = -craniumRx * 0.96f - lM * 1.4f * u
        val lJawY = 5.6f * u + lM * pitchShiftY * 0.5f

        val chinShiftX = sinY * 1.8f * u
        val sideCheekBulge = 0.55f + frontness * 0.12f

        headUnionPath.reset()
        headUnionPath.moveTo(0f, topY)

        // Top crown -> right brow bridge
        headUnionPath.cubicTo(
            craniumRx * 0.58f, topY,
            rBrowX + rM * 0.2f * u, topY + 2.8f * u,
            rBrowX, rBrowY
        )

        // Right brow -> right muzzle / cheek tip -> right jaw
        headUnionPath.cubicTo(
            rBrowX + rM * 2.2f * u, rBrowY + 0.4f * u,
            rMuzX + rM * 0.9f * u, rMuzY - 2.3f * u,
            rMuzX, rMuzY
        )
        headUnionPath.cubicTo(
            rMuzX + rM * 0.4f * u, rMuzY + 2.6f * u,
            rJawX, rJawY + 0.8f * u,
            chinShiftX + craniumRx * sideCheekBulge * (1f - rM * 0.45f), botY
        )

        // Bottom chin bridge
        headUnionPath.cubicTo(
            chinShiftX + craniumRx * 0.15f, botY + 0.5f * u,
            chinShiftX - craniumRx * 0.15f, botY + 0.5f * u,
            chinShiftX - craniumRx * sideCheekBulge * (1f - lM * 0.45f), botY
        )

        // Left jaw -> left muzzle / cheek tip -> left brow
        headUnionPath.cubicTo(
            lJawX, lJawY + 0.8f * u,
            lMuzX - lM * 0.4f * u, lMuzY + 2.6f * u,
            lMuzX, lMuzY
        )
        headUnionPath.cubicTo(
            lMuzX - lM * 0.9f * u, lMuzY - 2.3f * u,
            lBrowX - lM * 2.2f * u, lBrowY + 0.4f * u,
            lBrowX, lBrowY
        )

        // Left brow -> top crown
        headUnionPath.cubicTo(
            lBrowX - lM * 0.2f * u, topY + 2.8f * u,
            -craniumRx * 0.58f, topY,
            0f, topY
        )
        headUnionPath.close()
    }

    private fun drawCraniumSphere(
        canvas: Canvas,
        cy: Float,
        rx: Float,
        ry: Float,
        warmLightStrength: Float,
        warmLightDirX: Float,
        u: Float
    ) {
        materials.configureSphere(
            paint = materials.furSpherePaint,
            cx = 0f,
            cy = cy,
            rx = rx,
            ry = ry,
            lightOffsetX = -0.30f,
            lightOffsetY = -0.36f
        )
        canvas.drawOval(-rx, cy - ry, rx, cy + ry, materials.furSpherePaint)
        if (warmLightStrength > 0.04f) {
            materials.drawRadialGlow(
                canvas = canvas,
                cx = warmLightDirX * 5.0f * u,
                cy = cy + 2.2f * u,
                radiusX = rx * 0.95f,
                radiusY = ry * 0.95f,
                paint = materials.warmBounceTintPaint,
                alpha = (warmLightStrength * 110f).toInt()
            )
        }
    }

    private fun drawEyesAndMouth3D(
        canvas: Canvas,
        u: Float,
        expression: AceExpression,
        blinkAmount: Float,
        cosY: Float,
        snoreBreath: Float = 0f
    ) {
        val lookDownY = if (expression == AceExpression.FOCUSED_READ) 0.55f * u else 0f
        drawSingleEye3D(canvas, pEyeL, pBrowL0, pBrowL1, expression, blinkAmount, lookDownY, u)
        drawSingleEye3D(canvas, pEyeR, pBrowR0, pBrowR1, expression, blinkAmount, lookDownY, u)

        if (pMouthC.z > 0.2f * u && cosY > -0.45f) {
            when (expression) {
                AceExpression.DIZZY_BONK -> {
                    mouthPath.reset()
                    mouthPath.moveTo(pMouthL.x, pMouthL.y)
                    mouthPath.quadTo((pMouthL.x + pMouthC.x) * 0.5f, pMouthC.y - 1.3f * u, pMouthC.x, pMouthC.y)
                    mouthPath.quadTo((pMouthC.x + pMouthR.x) * 0.5f, pMouthC.y + 1.3f * u, pMouthR.x, pMouthR.y)
                    canvas.drawPath(mouthPath, materials.inkInnerPaint)
                }
                AceExpression.FRUSTRATED -> {
                    mouthPath.reset()
                    mouthPath.moveTo(pMouthL.x, pMouthL.y + 0.7f * u)
                    mouthPath.quadTo(pMouthC.x, pMouthC.y - 2.0f * u, pMouthR.x, pMouthR.y + 0.7f * u)
                    canvas.drawPath(mouthPath, materials.inkOuterPaint)
                }
                AceExpression.TINKER_SQUINT -> {
                    mouthPath.reset()
                    mouthPath.moveTo(pMouthL.x, pMouthL.y)
                    mouthPath.quadTo(pMouthC.x, pMouthC.y + 0.7f * u, pMouthR.x, pMouthR.y)
                    canvas.drawPath(mouthPath, materials.inkInnerPaint)
                    canvas.drawOval(pMouthC.x - 0.95f * u, pMouthC.y - 0.1f * u, pMouthC.x + 1.15f * u, pMouthC.y + 1.6f * u, materials.tonguePinkPaint)
                    canvas.drawOval(pMouthC.x - 0.95f * u, pMouthC.y - 0.1f * u, pMouthC.x + 1.15f * u, pMouthC.y + 1.6f * u, materials.inkFinePaint)
                }
                AceExpression.BIG_GRIN -> {
                    mouthPath.reset()
                    mouthPath.moveTo(pMouthL.x, pMouthL.y - 0.3f * u)
                    mouthPath.quadTo(pMouthC.x, pMouthC.y + 0.45f * u, pMouthR.x, pMouthR.y - 0.3f * u)
                    mouthPath.quadTo(pMouthC.x, pMouthC.y + 3.0f * u, pMouthL.x, pMouthL.y - 0.3f * u)
                    mouthPath.close()
                    materials.configureSphere(materials.velvetBlackPaint, pMouthC.x, pMouthC.y + 1.0f * u, 2.6f * u, 1.7f * u)
                    canvas.drawPath(mouthPath, materials.velvetBlackPaint)
                    tonguePath.reset()
                    tonguePath.addOval(pMouthC.x - 1.3f * u, pMouthC.y + 0.7f * u, pMouthC.x + 1.3f * u, pMouthC.y + 2.3f * u, Path.Direction.CW)
                    canvas.drawPath(tonguePath, materials.tonguePinkPaint)
                    canvas.drawPath(mouthPath, materials.inkInnerPaint)
                }
                AceExpression.TURBULENCE_WHOA -> {
                    val mRx = 1.40f * u
                    val mRy = 1.75f * u
                    val my = pMouthC.y + 0.5f * u
                    materials.configureSphere(materials.velvetBlackPaint, pMouthC.x, my, mRx, mRy)
                    canvas.drawOval(pMouthC.x - mRx, my - mRy, pMouthC.x + mRx, my + mRy, materials.velvetBlackPaint)
                    canvas.drawOval(pMouthC.x - mRx * 0.58f, my + 0.5f * u, pMouthC.x + mRx * 0.58f, my + mRy * 0.85f, materials.tonguePinkPaint)
                    canvas.drawOval(pMouthC.x - mRx, my - mRy, pMouthC.x + mRx, my + mRy, materials.inkInnerPaint)
                }
                AceExpression.SLEEPING_SNORE -> {
                    val pulse = 0.72f + snoreBreath * 0.52f
                    val mRx = 1.30f * u * pulse
                    val mRy = 1.50f * u * pulse
                    val my = pMouthC.y + 0.6f * u
                    materials.configureSphere(materials.velvetBlackPaint, pMouthC.x, my, mRx, mRy)
                    canvas.drawOval(pMouthC.x - mRx, my - mRy, pMouthC.x + mRx, my + mRy, materials.velvetBlackPaint)
                    canvas.drawOval(pMouthC.x - mRx * 0.55f, my + 0.3f * u, pMouthC.x + mRx * 0.55f, my + mRy * 0.85f, materials.tonguePinkPaint)
                    canvas.drawOval(pMouthC.x - mRx, my - mRy, pMouthC.x + mRx, my + mRy, materials.inkInnerPaint)
                }
                else -> {
                    mouthPath.reset()
                    mouthPath.moveTo(pMouthL.x, pMouthL.y - 0.15f * u)
                    mouthPath.quadTo(pMouthC.x, pMouthC.y + 1.35f * u, pMouthR.x, pMouthR.y - 0.15f * u)
                    canvas.drawPath(mouthPath, materials.inkInnerPaint)
                }
            }
        }
    }

    private fun drawSingleEye3D(
        canvas: Canvas,
        eye: ProjectedPoint,
        brow0: ProjectedPoint,
        brow1: ProjectedPoint,
        expression: AceExpression,
        blinkAmount: Float,
        lookDownY: Float,
        u: Float
    ) {
        if (eye.z < 1.2f * u) return
        val visFactor = ((eye.z - 1.2f * u) / (4.4f * u)).coerceIn(0.22f, 1.0f)
        val ex = eye.x
        val ey = eye.y + lookDownY
        val eyeScaleBoost = if (expression == AceExpression.TURBULENCE_WHOA) 1.24f else 1.0f
        val rx = 1.22f * u * eye.scale * visFactor * eyeScaleBoost
        val ry = 1.54f * u * eye.scale * (1f - blinkAmount * 0.88f) * eyeScaleBoost

        val browYOffset = when (expression) {
            AceExpression.FRUSTRATED -> 0.5f * u
            AceExpression.BIG_GRIN -> -0.5f * u
            AceExpression.TURBULENCE_WHOA -> -0.9f * u
            else -> 0f
        }
        browPath.reset()
        browPath.moveTo(brow0.x, brow0.y + browYOffset)
        val midBx = (brow0.x + brow1.x) * 0.5f
        val midBy = (brow0.y + brow1.y) * 0.5f - (if (expression == AceExpression.FRUSTRATED) -0.2f else 0.7f) * u
        browPath.quadTo(midBx, midBy + browYOffset, brow1.x, brow1.y + browYOffset)
        canvas.drawPath(browPath, materials.inkInnerPaint)

        when {
            expression == AceExpression.DIZZY_BONK -> {
                canvas.drawLine(ex - rx, ey - 1.15f * u, ex + rx, ey + 1.15f * u, materials.inkOuterPaint)
                canvas.drawLine(ex + rx, ey - 1.15f * u, ex - rx, ey + 1.15f * u, materials.inkOuterPaint)
            }
            expression == AceExpression.SLEEPING_SNORE -> {
                canvas.drawArc(ex - rx * 1.2f, ey - 0.8f * u, ex + rx * 1.2f, ey + 1.2f * u, 16f, 148f, false, materials.inkOuterPaint)
            }
            blinkAmount > 0.72f || expression == AceExpression.TINKER_SQUINT -> {
                canvas.drawArc(ex - rx * 1.15f, ey - 0.9f * u, ex + rx * 1.15f, ey + 1.1f * u, 190f, 160f, false, materials.inkOuterPaint)
            }
            expression == AceExpression.BIG_GRIN && visFactor > 0.52f -> {
                canvas.drawArc(ex - rx * 1.2f, ey - 1.1f * u, ex + rx * 1.2f, ey + 1.2f * u, 192f, 156f, false, materials.inkOuterPaint)
            }
            else -> {
                materials.configureSphere(materials.velvetBlackPaint, ex, ey, rx, ry)
                canvas.drawOval(ex - rx, ey - ry, ex + rx, ey + ry, materials.velvetBlackPaint)
                if (blinkAmount < 0.45f) {
                    canvas.drawCircle(ex - rx * 0.24f, ey - ry * 0.34f, (0.50f * u * eye.scale * visFactor).coerceAtLeast(0.42f), materials.glintDotPaint)
                    canvas.drawCircle(ex + rx * 0.24f, ey + ry * 0.26f, (0.24f * u * eye.scale * visFactor).coerceAtLeast(0.25f), materials.glintDotPaint)
                }
            }
        }
    }

    private fun drawReadingGlasses3D(
        canvas: Canvas,
        u: Float,
        yawRad: Float,
        pitchRad: Float,
        rollRad: Float,
        focal: Float
    ) {
        Rig3DMath.project3D(-3.2f * u, -1.9f * u, 10.3f * u, yawRad, pitchRad, rollRad, focal, pTmp)
        val lx = pTmp.x
        val ly = pTmp.y
        val lVis = (pTmp.z / (10.3f * u)).coerceIn(0.2f, 1.0f)
        val lRx = 2.65f * u * pTmp.scale * lVis
        val lRy = 2.65f * u * pTmp.scale

        Rig3DMath.project3D(3.2f * u, -1.9f * u, 10.3f * u, yawRad, pitchRad, rollRad, focal, pTmp)
        val rx = pTmp.x
        val ry = pTmp.y
        val rVis = (pTmp.z / (10.3f * u)).coerceIn(0.2f, 1.0f)
        val rRx = 2.65f * u * pTmp.scale * rVis
        val rRy = 2.65f * u * pTmp.scale

        Rig3DMath.project3D(-8.6f * u, -2.1f * u, 1.8f * u, yawRad, pitchRad, rollRad, focal, pGlassArmL)
        Rig3DMath.project3D(8.6f * u, -2.1f * u, 1.8f * u, yawRad, pitchRad, rollRad, focal, pGlassArmR)

        if (pGlassArmL.z > -3.0f * u) {
            canvas.drawLine(pGlassArmL.x, pGlassArmL.y, lx - lRx, ly, materials.glassesWirePaint)
        }
        if (pGlassArmR.z > -3.0f * u) {
            canvas.drawLine(pGlassArmR.x, pGlassArmR.y, rx + rRx, ry, materials.glassesWirePaint)
        }

        if (lVis > 0.25f) {
            canvas.drawOval(lx - lRx, ly - lRy, lx + lRx, ly + lRy, materials.glassesTintPaint)
            canvas.drawOval(lx - lRx, ly - lRy, lx + lRx, ly + lRy, materials.glassesWirePaint)
        }
        if (rVis > 0.25f) {
            canvas.drawOval(rx - rRx, ry - rRy, rx + rRx, ry + rRy, materials.glassesTintPaint)
            canvas.drawOval(rx - rRx, ry - rRy, rx + rRx, ry + rRy, materials.glassesWirePaint)
        }
        if (lVis > 0.25f && rVis > 0.25f) {
            canvas.drawLine(lx + lRx, ly, rx - rRx, ry, materials.glassesWirePaint)
        }
    }

    /**
     * Parametric, strictly C-infinity continuous leather aviator helmet across all yaw/pitch angles.
     * Uses headPhi = asin(s) - yawRad across normalized horizontal span s in [-1..+1],
     * completely eliminating discrete rim-sampling pops during turns!
     */
    private fun drawHelmetDome3D(
        canvas: Canvas,
        u: Float,
        yawRad: Float,
        pitchRad: Float,
        craniumRx: Float,
        craniumRy: Float
    ) {
        val capRx = craniumRx * 1.035f
        val pitchShift = sin(pitchRad) * 3.4f * u

        for (i in 0 until rimSampleCount) {
            val s = -1f + 2f * (i.toFloat() / (rimSampleCount - 1).toFloat())
            val zScreenDepth = sqrt(max(0f, 1f - s * s))
            val headPhi = asin(s) - yawRad
            val frontnessAtS = cos(headPhi) // +1 at forehead, 0 at temples, -1 at nape
            val sideAtS = sin(headPhi)

            // Smooth brow height (+frontness -> -3.5*u) to nape swoop (-frontness -> +4.4*u)
            val rimLocalY = (-3.5f * ((frontnessAtS + 1f) * 0.5f) +
                4.3f * ((1f - frontnessAtS) * 0.5f) -
                1.5f * (sideAtS * sideAtS)) * u + pitchShift * zScreenDepth

            rimScreenX[i] = s * capRx
            rimScreenY[i] = rimLocalY
        }

        val crownY = (-craniumRy * 1.06f + sin(pitchRad) * 1.2f * u).coerceAtMost(-8.8f * u)

        helmetPath.reset()
        helmetPath.moveTo(rimScreenX[0], rimScreenY[0])
        for (i in 0 until rimSampleCount - 1) {
            val mx = (rimScreenX[i] + rimScreenX[i + 1]) * 0.5f
            val my = (rimScreenY[i] + rimScreenY[i + 1]) * 0.5f
            if (i == 0) {
                helmetPath.lineTo(mx, my)
            } else {
                helmetPath.quadTo(rimScreenX[i], rimScreenY[i], mx, my)
            }
        }
        helmetPath.lineTo(rimScreenX[rimSampleCount - 1], rimScreenY[rimSampleCount - 1])

        // Smooth circular upper dome over crown back to left edge
        helmetPath.cubicTo(
            capRx * 0.96f, crownY * 0.62f,
            capRx * 0.54f, crownY * 1.02f,
            0f, crownY
        )
        helmetPath.cubicTo(
            -capRx * 0.54f, crownY * 1.02f,
            -capRx * 0.96f, crownY * 0.62f,
            rimScreenX[0], rimScreenY[0]
        )
        helmetPath.close()

        materials.configureSphere(
            paint = materials.leatherSpherePaint,
            cx = -capRx * 0.14f,
            cy = crownY * 0.42f,
            rx = capRx * 1.08f,
            ry = 8.4f * u,
            lightOffsetX = -0.32f,
            lightOffsetY = -0.36f
        )
        canvas.drawPath(helmetPath, materials.leatherSpherePaint)

        // Clipped crown gloss crescent, 3D center stitched seam & dark leather goggle strap
        canvas.save()
        canvas.clipPath(helmetPath)

        helmetHighlightPath.reset()
        helmetHighlightPath.addOval(-capRx * 0.58f, crownY * 0.90f, capRx * 0.25f, crownY * 0.34f, Path.Direction.CW)
        canvas.drawPath(helmetHighlightPath, materials.helmetGlossPaint)

        seamPath.reset()
        var started = false
        for (k in 0..8) {
            val frac = k / 8f
            val angle = Rig3DMath.lerp(-0.38f, 2.75f, frac)
            val sy = -sin(angle) * 9.8f * u
            val sz = cos(angle) * 9.8f * u
            Rig3DMath.project3D(0f, sy, sz, yawRad, pitchRad, 0f, 98f * u, pTmp)
            if (pTmp.z > -1.4f * u) {
                if (!started) {
                    seamPath.moveTo(pTmp.x, pTmp.y)
                    started = true
                } else {
                    seamPath.lineTo(pTmp.x, pTmp.y)
                }
            } else {
                started = false
            }
        }
        if (!seamPath.isEmpty) {
            canvas.drawPath(seamPath, materials.stitchDashPaint)
        }

        // Goggle strap wrapping cleanly around cap
        seamPath.reset()
        started = false
        for (k in 0..10) {
            val phi = Rig3DMath.lerp(-Math.PI.toFloat(), Math.PI.toFloat(), k / 10f)
            val gx = sin(phi) * 9.85f * u
            val gz = cos(phi) * 9.85f * u
            val gy = (-6.0f + (1f - cos(phi)) * 2.1f) * u
            Rig3DMath.project3D(gx, gy, gz, yawRad, pitchRad, 0f, 98f * u, pTmp)
            if (pTmp.z > -1.0f * u) {
                if (!started) {
                    seamPath.moveTo(pTmp.x, pTmp.y)
                    started = true
                } else {
                    seamPath.lineTo(pTmp.x, pTmp.y)
                }
            } else {
                started = false
            }
        }
        if (!seamPath.isEmpty) {
            canvas.drawPath(seamPath, materials.strapDarkPaint)
        }

        canvas.restore()

        canvas.drawPath(helmetPath, materials.inkOuterPaint)
    }

    private fun drawWindowWasherHardHat(
        canvas: Canvas,
        u: Float,
        craniumRx: Float,
        craniumRy: Float,
        pitchRad: Float
    ) {
        val hatRx = craniumRx * 1.12f
        val crownY = (-craniumRy * 1.14f + sin(pitchRad) * 1.2f * u).coerceAtMost(-9.2f * u)
        val brimY = -3.6f * u + sin(pitchRad) * 2.2f * u

        helmetPath.reset()
        helmetPath.moveTo(-hatRx, brimY)
        helmetPath.cubicTo(-hatRx * 0.96f, crownY * 0.65f, -hatRx * 0.55f, crownY, 0f, crownY)
        helmetPath.cubicTo(hatRx * 0.55f, crownY, hatRx * 0.96f, crownY * 0.65f, hatRx, brimY)
        helmetPath.quadTo(0f, brimY + 1.4f * u, -hatRx, brimY)
        helmetPath.close()

        canvas.drawPath(helmetPath, hardHatYellowPaint)
        canvas.save()
        canvas.clipPath(helmetPath)
        canvas.drawOval(-hatRx * 0.65f, crownY * 0.85f, hatRx * 0.15f, crownY * 0.35f, materials.helmetGlossPaint)
        canvas.drawRect(-hatRx * 1.2f, brimY - 1.8f * u, hatRx * 1.2f, brimY + 2.0f * u, hardHatShadePaint)
        canvas.restore()
        canvas.drawPath(helmetPath, materials.inkOuterPaint)
        // Center raised crown ridge + brim visor
        canvas.drawRoundRect(-1.5f * u, crownY - 0.6f * u, 1.5f * u, brimY - 1.5f * u, 0.8f * u, 0.8f * u, hardHatShadePaint)
        canvas.drawRoundRect(-hatRx * 1.06f, brimY - 0.8f * u, hatRx * 1.06f, brimY + 1.0f * u, 0.8f * u, 0.8f * u, hardHatYellowPaint)
        canvas.drawRoundRect(-hatRx * 1.06f, brimY - 0.8f * u, hatRx * 1.06f, brimY + 1.0f * u, 0.8f * u, 0.8f * u, materials.inkOuterPaint)
    }

    private fun drawProjectedGoggle(canvas: Canvas, goggle: ProjectedPoint, u: Float) {
        val foreshorten = ((goggle.z + 4.5f * u) / (11.5f * u)).coerceIn(0.36f, 1.0f)
        val rx = 3.35f * u * goggle.scale * foreshorten
        val ry = 2.68f * u * goggle.scale

        materials.configureLinear(materials.brassPaint, goggle.x, goggle.y - ry, goggle.x, goggle.y + ry)
        canvas.drawOval(goggle.x - rx, goggle.y - ry, goggle.x + rx, goggle.y + ry, materials.brassPaint)
        canvas.drawOval(goggle.x - rx, goggle.y - ry, goggle.x + rx, goggle.y + ry, materials.inkInnerPaint)

        val inX = rx * 0.72f
        val inY = ry * 0.72f
        materials.configureSphere(materials.goggleLensPaint, goggle.x, goggle.y, inX, inY, -0.32f, -0.34f)
        canvas.drawOval(goggle.x - inX, goggle.y - inY, goggle.x + inX, goggle.y + inY, materials.goggleLensPaint)
        canvas.drawOval(goggle.x - inX, goggle.y - inY, goggle.x + inX, goggle.y + inY, materials.inkFinePaint)
        canvas.drawLine(
            goggle.x - inX * 0.48f,
            goggle.y + inY * 0.34f,
            goggle.x + inX * 0.42f,
            goggle.y - inY * 0.44f,
            materials.glintWhitePaint
        )
        canvas.drawCircle(goggle.x - inX * 0.35f, goggle.y - inY * 0.35f, (0.45f * u * goggle.scale).coerceAtLeast(0.4f), materials.glintDotPaint)
    }

    private fun drawEarFlap3D(canvas: Canvas, flap: ProjectedPoint, u: Float) {
        val rx = 2.55f * u * flap.scale * ((abs(flap.z) / (9.0f * u)).coerceIn(0.45f, 1.0f))
        val ry = 4.45f * u * flap.scale
        earFlapPath.reset()
        earFlapPath.moveTo(flap.x - rx, flap.y - ry * 0.75f)
        earFlapPath.cubicTo(
            flap.x - rx * 1.15f, flap.y + ry * 0.35f,
            flap.x - rx * 0.85f, flap.y + ry * 1.05f,
            flap.x, flap.y + ry
        )
        earFlapPath.cubicTo(
            flap.x + rx * 0.9f, flap.y + ry * 1.0f,
            flap.x + rx * 1.1f, flap.y + ry * 0.25f,
            flap.x + rx, flap.y - ry * 0.75f
        )
        earFlapPath.close()

        materials.configureSphere(materials.leatherFlapPaint, flap.x, flap.y, rx * 1.1f, ry)
        canvas.drawPath(earFlapPath, materials.leatherFlapPaint)
        canvas.drawPath(earFlapPath, materials.inkOuterPaint)

        val snapR = 0.95f * u * flap.scale
        materials.configureLinear(materials.brassPaint, flap.x, flap.y + ry * 0.28f - snapR, flap.x, flap.y + ry * 0.28f + snapR)
        canvas.drawCircle(flap.x, flap.y + ry * 0.34f, snapR, materials.brassPaint)
        canvas.drawCircle(flap.x, flap.y + ry * 0.34f, snapR, materials.inkFinePaint)
    }

    private fun drawEar3D(
        canvas: Canvas,
        ear: ProjectedPoint,
        isLeft: Boolean,
        sinY: Float,
        absTurn: Float,
        earSwingDeg: Float,
        u: Float
    ) {
        // Purely continuous ear swing angle (zero snap across sinY == 0!)
        val flareBase = (if (isLeft) 11f else -11f) * (1f - absTurn * 0.35f)
        val swingAngle = flareBase - sinY * earSwingDeg
        val earW = 2.75f * u * ear.scale
        val earH = 10.8f * u * ear.scale

        canvas.save()
        canvas.translate(ear.x, ear.y)
        canvas.rotate(swingAngle)

        earPath.reset()
        earPath.moveTo(-earW * 0.52f, -0.35f * u)
        earPath.cubicTo(-earW * 1.42f, earH * 0.28f, -earW * 1.46f, earH * 0.96f, 0f, earH)
        earPath.cubicTo(earW * 1.32f, earH * 0.98f, earW * 1.32f, earH * 0.30f, earW * 0.52f, -0.35f * u)
        earPath.close()

        materials.configureSphere(materials.velvetBlackPaint, 0f, earH * 0.45f, earW * 1.32f, earH * 0.65f)
        canvas.drawPath(earPath, materials.velvetBlackPaint)

        earSheenPath.reset()
        earSheenPath.moveTo(-earW * 0.52f, earH * 0.22f)
        earSheenPath.quadTo(-earW * 0.82f, earH * 0.58f, -earW * 0.18f, earH * 0.80f)
        earSheenPath.quadTo(0f, earH * 0.54f, -earW * 0.52f, earH * 0.22f)
        earSheenPath.close()
        canvas.drawPath(earSheenPath, materials.earSheenPaint)
        canvas.drawPath(earPath, materials.inkOuterPaint)
        canvas.restore()
    }

    /**
     * Computes the exact local (x, y) paw tip of Ace's near arm for attaching held props.
     */
    fun computeNearPawPosition(pose: AcePose3D, u: Float, outXY: FloatArray) {
        val yawRad = Rig3DMath.degToRad(pose.bodyYawDeg)
        val leanRad = Rig3DMath.degToRad(pose.torsoLeanDeg)
        val turnT = sin(yawRad)
        val focal = 105f * u

        Rig3DMath.project3D(-4.8f * u, -18.8f * u, 0f, yawRad, 0f, leanRad, focal, pShoulderL)
        Rig3DMath.project3D(4.8f * u, -18.8f * u, 0f, yawRad, 0f, leanRad, focal, pShoulderR)
        val nearShoulder = if (pShoulderL.z >= pShoulderR.z) pShoulderL else pShoulderR

        val totalLen = pose.nearArm.lengthDp * u
        val l1 = totalLen * 0.52f
        val l2 = totalLen * 0.50f
        val baseRad = Rig3DMath.degToRad(pose.nearArm.angleDeg)
        val elbowRad = Rig3DMath.degToRad(pose.nearArm.angleDeg - pose.nearArm.elbowBendDeg)

        val armDir = (turnT * 1.15f).coerceIn(-1f, 1f)
        val ex = nearShoulder.x - sin(baseRad) * armDir * l1
        val ey = nearShoulder.y + cos(baseRad) * l1
        val hx = ex - sin(elbowRad) * armDir * l2
        val hy = ey + cos(elbowRad) * l2

        outXY[0] = hx * pose.squashX
        outXY[1] = hy * pose.squashY
    }

    /**
     * Convenience wrapper for vehicle cockpits (Biplane & Convertible) with continuous 3D head turn!
     */
    fun drawVehicleBustAce(
        canvas: Canvas,
        u: Float,
        expression: AceExpression,
        earSwingDeg: Float,
        isWaving: Boolean,
        waveAngleDeg: Float,
        hasSteeringArm: Boolean,
        headYawDeg: Float = 72f,
        headPitchDeg: Float = 0f,
        headRollDeg: Float = 0f,
        blinkAmount: Float = 0f
    ) {
        syncStrokeWidths(u)

        val rig = ensureAceRigLoaded()
        if (rig != null) {
            val drawH = 48.0f * u
            val drawW = drawH
            val headTurnT = sin(Rig3DMath.degToRad(headYawDeg))
            val facingSign = if (headTurnT >= -0.001f) 1f else -1f
            val headTilt = (headPitchDeg * 0.45f + headRollDeg * 0.45f).coerceIn(-30f, 30f)

            canvas.save()
            canvas.translate(0f, 11.8f * u)
            if (facingSign < 0f) {
                canvas.scale(-1f, 1f, 0f, 0f)
            }

            drawAceRigPart(rig, canvas, 3, 0.50f, 0.60f, 0f, 0f, 0f, drawW, drawH)
            drawScarfCollar3D(canvas, 0f, -22.2f * u, u * 0.96f)
            drawAceRigPart(rig, canvas, 5, 0.50f, 0.44f, 0f, 0f, headTilt, drawW, drawH)
            drawAceRigPart(rig, canvas, 6, 0.31f, 0.21f, 0f, 0f, headTilt + (earSwingDeg - 8f) * 0.85f, drawW, drawH)

            val armAngle = when {
                isWaving -> waveAngleDeg * 0.85f
                hasSteeringArm -> -72f
                else -> -18f
            }
            drawAceRigPart(rig, canvas, 7, 0.36f, 0.50f, 0f, 0f, armAngle, drawW, drawH)
            canvas.restore()
            return
        }

        materials.configureSphere(materials.furSpherePaint, -0.8f * u, -5.0f * u, 6.0f * u, 6.4f * u)
        canvas.drawOval(-6.6f * u, -11.2f * u, 5.0f * u, 1.4f * u, materials.furSpherePaint)
        canvas.drawOval(-6.6f * u, -11.2f * u, 5.0f * u, 1.4f * u, materials.inkOuterPaint)
        drawScarfCollar3D(canvas, 0f, -9.8f * u, u)

        if (hasSteeringArm) {
            canvas.save()
            canvas.translate(2.0f * u, -8.2f * u)
            canvas.rotate(-72f)
            drawCartoonArm(canvas, lengthPx = 8.2f * u, u = u)
            canvas.restore()
        }

        canvas.save()
        canvas.translate(-0.5f * u, -20.2f * u)
        drawHead3D(
            canvas = canvas,
            u = u,
            headYawDeg = headYawDeg,
            headPitchDeg = headPitchDeg,
            headRollDeg = headRollDeg,
            expression = expression,
            earSwingDeg = earSwingDeg,
            blinkAmount = blinkAmount,
            wearReadingGlasses = false,
            gogglesOverEyes = false
        )
        canvas.restore()

        if (isWaving) {
            canvas.save()
            canvas.translate(-1.8f * u, -8.8f * u)
            canvas.rotate(waveAngleDeg)
            drawCartoonArm(canvas, lengthPx = 9.0f * u, u = u)
            canvas.restore()
        }
    }

    // Legacy compatibility wrappers
    fun drawTorsoAndLegs(
        canvas: Canvas,
        u: Float,
        isSeated: Boolean,
        stridePx: Float,
        backFootLiftY: Float,
        frontFootLiftY: Float,
        tailAngleDeg: Float
    ) {
        val legacyPose = AcePose3D().apply {
            bodyYawDeg = 88f
            headYawDeg = 88f
            this.isSeated = isSeated
            strideFraction = (stridePx / (5.2f * u).coerceAtLeast(1f)).coerceIn(-1f, 1f)
            backFootLiftDp = -backFootLiftY / u.coerceAtLeast(1f)
            frontFootLiftDp = -frontFootLiftY / u.coerceAtLeast(1f)
            tailWagDeg = tailAngleDeg
            farArm.visible = false
            nearArm.visible = false
        }
        drawBackAndTorso3D(canvas, legacyPose, u)
    }

    fun drawIllustratedHead(
        canvas: Canvas,
        u: Float,
        threeQuarterFront: Boolean,
        expression: AceExpression,
        earSwingDeg: Float,
        wearReadingGlasses: Boolean = false,
        gogglesOverEyes: Boolean = false
    ) {
        canvas.save()
        canvas.translate(0f, -9.6f * u)
        drawHead3D(
            canvas = canvas,
            u = u,
            headYawDeg = if (threeQuarterFront) 18f else 88f,
            expression = expression,
            earSwingDeg = earSwingDeg,
            wearReadingGlasses = wearReadingGlasses,
            gogglesOverEyes = gogglesOverEyes
        )
        canvas.restore()
    }
}
