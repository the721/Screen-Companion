package com.screencompanions.app.characters.aviator

import android.graphics.Canvas
import android.graphics.Path
import kotlin.math.abs
import kotlin.math.atan2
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

/**
 * Articulated arm pose relative to shoulder pivot in torso space.
 * angleDeg: 0 = straight down (+Y), negative = forward/up toward +facing, positive = backward.
 */
class ArmPose3D(
    var angleDeg: Float = 10f,
    var elbowBendDeg: Float = 16f,
    var lengthDp: Float = 9.2f,
    var visible: Boolean = true
) {
    fun set(angleDeg: Float, elbowBendDeg: Float = 16f, lengthDp: Float = 9.2f, visible: Boolean = true) {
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

    // Pre-allocated reusable paths
    private val limbPath = Path()
    private val torsoPath = Path()
    private val torsoAoPath = Path()
    private val backSpotPath = Path()
    private val tailPath = Path()
    private val collarPath = Path()
    private val snoutPath = Path()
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
    private val pSnoutBase = ProjectedPoint()
    private val pSnoutTip = ProjectedPoint()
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
    private val pSeam0 = ProjectedPoint()
    private val pSeam1 = ProjectedPoint()
    private val pSeam2 = ProjectedPoint()
    private val pGlassArmL = ProjectedPoint()
    private val pGlassArmR = ProjectedPoint()

    // Helmet rim sampling buffers (16 points around skull perimeter)
    private val rimCount = 16
    private val rimX = FloatArray(rimCount)
    private val rimY = FloatArray(rimCount)
    private val rimZ = FloatArray(rimCount)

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

    fun syncStrokeWidths(u: Float) {
        materials.syncStrokeWidths(u)
    }

    /**
     * Pass 1 of Character Draw: Grounded/Climbing Tail, Far Arm, Legs, and Volumetric Beagle Torso.
     * Local origin (0, 0) is right between Ace's feet on the floor or shortcut ledge.
     */
    fun drawBackAndTorso3D(
        canvas: Canvas,
        pose: AcePose3D,
        u: Float
    ) {
        syncStrokeWidths(u)

        val yawRad = Rig3DMath.degToRad(pose.bodyYawDeg)
        val leanRad = Rig3DMath.degToRad(pose.torsoLeanDeg)
        val cosY = cos(yawRad)
        val sinY = sin(yawRad)
        val focal = 105f * u

        // Project key torso/hip/shoulder anchors in 3D
        Rig3DMath.project3D(-3.4f * u, -7.8f * u, 0f, yawRad, 0f, leanRad, focal, pHipL)
        Rig3DMath.project3D(3.4f * u, -7.8f * u, 0f, yawRad, 0f, leanRad, focal, pHipR)
        Rig3DMath.project3D(-5.0f * u, -19.2f * u, 0f, yawRad, 0f, leanRad, focal, pShoulderL)
        Rig3DMath.project3D(5.0f * u, -19.2f * u, 0f, yawRad, 0f, leanRad, focal, pShoulderR)
        Rig3DMath.project3D(0f, -10.5f * u, -6.8f * u, yawRad, 0f, leanRad, focal, pTailBase)
        Rig3DMath.project3D(0f, -13.6f * u, -5.8f * u, yawRad, 0f, leanRad, focal, pBackSpot)

        canvas.save()
        canvas.scale(pose.squashX, pose.squashY, 0f, 0f)

        // Determine facing sign in screen space for stride & paw orientation
        val facingSign = if (sinY >= 0f) 1f else -1f
        val profileWeight = abs(sinY)

        // 1. Tail behind torso when facing toward viewer/side (z < 0)
        if (pTailBase.z < 0.8f * u) {
            drawWaggingTail3D(canvas, pTailBase, sinY, pose.tailWagDeg, u)
        }

        // 2. Far-side Arm (if behind torso plane)
        val leftIsFar = pShoulderL.z < pShoulderR.z
        val farShoulder = if (leftIsFar) pShoulderL else pShoulderR
        if (pose.farArm.visible && farShoulder.z < 0.5f * u) {
            drawArticulatedArm3D(
                canvas = canvas,
                shoulderX = farShoulder.x,
                shoulderY = farShoulder.y,
                arm = pose.farArm,
                facingSign = facingSign,
                shaded = true,
                u = u
            )
        }

        // 3. Far-side Leg (2-bone IK thigh + shin + rounded paw)
        val backHip = if (leftIsFar) pHipL else pHipR
        val frontHip = if (leftIsFar) pHipR else pHipL
        if (!pose.isSeated) {
            val strideX = pose.strideFraction * 5.4f * u * profileWeight.coerceAtLeast(0.25f)
            val backFootX = backHip.x - facingSign * strideX
            val backFootY = -pose.backFootLiftDp * u
            drawArticulatedLeg3D(
                canvas = canvas,
                hipX = backHip.x,
                hipY = backHip.y,
                footX = backFootX,
                footY = backFootY,
                facingSign = facingSign,
                profileWeight = profileWeight,
                kneeBendDir = facingSign,
                shaded = true,
                u = u
            )
        } else {
            drawSeatedPaw3D(
                canvas = canvas,
                hipX = backHip.x,
                pawX = backHip.x + sinY * 4.8f * u + (if (leftIsFar) -1.8f else 1.8f) * u,
                pawY = -1.6f * u,
                facingSign = facingSign,
                shaded = true,
                u = u
            )
        }

        // 4. Volumetric Pear-Shaped Beagle Torso + Back Saddle Spot (orbits in 3D!)
        drawVolumetricTorso3D(canvas, pose, sinY, cosY, pBackSpot, u)

        // 5. Near-side Leg
        if (!pose.isSeated) {
            val strideX = pose.strideFraction * 5.4f * u * profileWeight.coerceAtLeast(0.25f)
            val frontFootX = frontHip.x + facingSign * strideX
            val frontFootY = -pose.frontFootLiftDp * u
            drawArticulatedLeg3D(
                canvas = canvas,
                hipX = frontHip.x,
                hipY = frontHip.y,
                footX = frontFootX,
                footY = frontFootY,
                facingSign = facingSign,
                profileWeight = profileWeight,
                kneeBendDir = facingSign,
                shaded = false,
                u = u
            )
        } else {
            drawSeatedPaw3D(
                canvas = canvas,
                hipX = frontHip.x,
                pawX = frontHip.x + sinY * 3.8f * u + (if (leftIsFar) 2.2f else -2.2f) * u,
                pawY = -0.3f * u,
                facingSign = facingSign,
                shaded = false,
                u = u
            )
        }

        // 6. Tail in front of torso when climbing / turned away (z >= 0.8*u)
        if (pTailBase.z >= 0.8f * u) {
            drawWaggingTail3D(canvas, pTailBase, sinY, pose.tailWagDeg, u)
        }

        canvas.restore()
    }

    /**
     * Pass 2 of Character Draw: Snug 3D Scarf Collar, Continuous-Yaw Volumetric Head, and Near Arm.
     * Drawn after ScarfPhysics ribbon and carried props so scarf & props wrap naturally.
     */
    fun drawCollarHeadAndFrontArm3D(
        canvas: Canvas,
        pose: AcePose3D,
        u: Float
    ) {
        syncStrokeWidths(u)

        val yawRad = Rig3DMath.degToRad(pose.bodyYawDeg)
        val leanRad = Rig3DMath.degToRad(pose.torsoLeanDeg)
        val sinY = sin(yawRad)
        val facingSign = if (sinY >= 0f) 1f else -1f
        val focal = 105f * u

        Rig3DMath.project3D(-5.0f * u, -19.2f * u, 0f, yawRad, 0f, leanRad, focal, pShoulderL)
        Rig3DMath.project3D(5.0f * u, -19.2f * u, 0f, yawRad, 0f, leanRad, focal, pShoulderR)
        Rig3DMath.project3D(0f, -21.4f * u, 0f, yawRad, 0f, leanRad, focal, pCollarCenter)

        canvas.save()
        canvas.scale(pose.squashX, pose.squashY, 0f, 0f)

        val leftIsNear = pShoulderL.z >= pShoulderR.z
        val nearShoulder = if (leftIsNear) pShoulderL else pShoulderR
        val farShoulder = if (leftIsNear) pShoulderR else pShoulderL

        // If far arm is actually on the viewer-facing side (e.g., 3/4 front pose), draw it before collar/head
        if (pose.farArm.visible && farShoulder.z >= 0.5f * u) {
            drawArticulatedArm3D(
                canvas = canvas,
                shoulderX = farShoulder.x,
                shoulderY = farShoulder.y,
                arm = pose.farArm,
                facingSign = -facingSign,
                shaded = true,
                u = u
            )
        }

        // 1. Snug 3D folded red aviator scarf collar
        drawScarfCollar3D(canvas, pCollarCenter.x, pCollarCenter.y, u)

        // 2. Continuous-Yaw Volumetric 3D Head (placed directly above collar)
        canvas.save()
        if (pose.headNeckTiltDeg != 0f) {
            canvas.rotate(pose.headNeckTiltDeg, pCollarCenter.x, pCollarCenter.y)
        }
        canvas.translate(pCollarCenter.x - sinY * 0.4f * u, pCollarCenter.y - 11.4f * u)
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
            snoreBreath = pose.snoreBreath
        )
        canvas.restore()

        // 3. Near-side articulated arm (drawn over collar/torso for crisp depth)
        if (pose.nearArm.visible) {
            drawArticulatedArm3D(
                canvas = canvas,
                shoulderX = nearShoulder.x,
                shoulderY = nearShoulder.y,
                arm = pose.nearArm,
                facingSign = facingSign,
                shaded = false,
                u = u
            )
        }

        canvas.restore()
    }

    private fun drawVolumetricTorso3D(
        canvas: Canvas,
        pose: AcePose3D,
        sinY: Float,
        cosY: Float,
        backSpot: ProjectedPoint,
        u: Float
    ) {
        val bottomY = if (pose.isSeated) -2.2f * u else -5.4f * u
        val topY = -22.0f * u
        val widthBoost = 1.0f + (1f - abs(sinY)) * 0.14f
        val bellyFrontX = sinY * 7.4f * u
        val backLeanX = -sinY * 7.2f * u
        val halfTop = 4.7f * u * widthBoost
        val halfBot = 5.9f * u * widthBoost

        torsoPath.reset()
        torsoPath.moveTo(-halfTop, topY)
        torsoPath.lineTo(halfTop, topY)
        torsoPath.cubicTo(
            halfTop + 1.8f * u + bellyFrontX * 0.28f,
            topY + 4.8f * u,
            halfBot + bellyFrontX * 0.42f,
            bottomY - 5.2f * u,
            halfBot * 0.86f,
            bottomY
        )
        torsoPath.cubicTo(
            halfBot * 0.3f,
            bottomY + 1.5f * u,
            -halfBot * 0.35f,
            bottomY + 1.5f * u,
            -halfBot * 0.88f,
            bottomY
        )
        torsoPath.cubicTo(
            -halfBot + backLeanX * 0.32f,
            bottomY - 5.2f * u,
            -halfTop - 1.8f * u + backLeanX * 0.22f,
            topY + 4.8f * u,
            -halfTop,
            topY
        )
        torsoPath.close()

        val centerY = (topY + bottomY) * 0.5f
        val rx = (halfBot + 2.4f * u)
        val ry = (bottomY - topY) * 0.55f
        materials.configureSphere(
            paint = materials.furSpherePaint,
            cx = sinY * 1.4f * u,
            cy = centerY,
            rx = rx,
            ry = ry,
            lightOffsetX = -0.28f,
            lightOffsetY = -0.34f
        )
        canvas.drawPath(torsoPath, materials.furSpherePaint)

        // Subtle ambient occlusion under the scarf collar
        torsoAoPath.reset()
        torsoAoPath.addOval(-halfTop * 0.95f, topY - 0.6f * u, halfTop * 0.95f, topY + 3.2f * u, Path.Direction.CW)
        canvas.drawPath(torsoAoPath, materials.furAoPaint)

        // 3D-orbiting Beagle saddle spot on the back
        if (backSpot.z > -3.2f * u || abs(sinY) > 0.35f) {
            val spotFacingVis = ((-cosY + 1f) * 0.5f).coerceIn(0f, 1f)
            val spotRx = (1.9f + 2.1f * spotFacingVis) * u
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
            canvas.save()
            canvas.clipPath(torsoPath)
            canvas.drawPath(backSpotPath, materials.velvetBlackPaint)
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
        } else if (pose.warmLightStrength > 0.04f) {
            canvas.save()
            canvas.clipPath(torsoPath)
            materials.drawRadialGlow(
                canvas = canvas,
                cx = pose.warmLightDirX * 4.5f * u,
                cy = centerY,
                radiusX = rx * 1.15f,
                radiusY = ry * 1.15f,
                paint = materials.warmBounceTintPaint,
                alpha = (pose.warmLightStrength * 115f).toInt()
            )
            canvas.restore()
        }

        canvas.drawPath(torsoPath, materials.inkOuterPaint)
    }

    private fun drawWaggingTail3D(
        canvas: Canvas,
        tailBase: ProjectedPoint,
        sinY: Float,
        tailWagDeg: Float,
        u: Float
    ) {
        val tailDirX = if (abs(sinY) > 0.2f) -sinY else -0.65f
        val tailLen = (7.2f * abs(tailDirX).coerceIn(0.45f, 1.0f)) * u

        canvas.save()
        canvas.translate(tailBase.x, tailBase.y)
        canvas.rotate(if (tailDirX >= 0f) -tailWagDeg else tailWagDeg)

        tailPath.reset()
        tailPath.moveTo(0f, -1.6f * u)
        tailPath.cubicTo(
            tailDirX * tailLen * 0.45f, -3.4f * u,
            tailDirX * tailLen * 1.08f, -2.6f * u,
            tailDirX * tailLen * 1.12f, -0.3f * u
        )
        tailPath.cubicTo(
            tailDirX * tailLen * 1.10f, 1.9f * u,
            tailDirX * tailLen * 0.45f, 2.4f * u,
            0f, 1.6f * u
        )
        tailPath.close()

        materials.configureSphere(
            materials.furSpherePaint,
            tailDirX * tailLen * 0.55f,
            -0.3f * u,
            tailLen * 0.65f,
            2.6f * u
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
        facingSign: Float,
        profileWeight: Float,
        kneeBendDir: Float,
        shaded: Boolean,
        u: Float
    ) {
        val upperLen = 4.4f * u
        val lowerLen = 4.4f * u
        val ankleTargetY = footY - 2.0f * u

        Rig3DMath.solveTwoBone2D(
            rootX = hipX,
            rootY = hipY,
            targetX = footX,
            targetY = ankleTargetY,
            len1 = upperLen,
            len2 = lowerLen,
            bendDir = kneeBendDir,
            outJoint = ikOut
        )
        val kx = ikOut[0]
        val ky = ikOut[1]
        val ax = ikOut[2]
        val ay = ikOut[3]

        val pawReach = (3.8f * profileWeight + 1.8f * (1f - profileWeight)) * u
        val heelBack = 2.4f * u
        val pawDir = facingSign

        // Single-contour leg + rounded Beagle paw
        val d1x = kx - hipX
        val d1y = ky - hipY
        val len1 = hypot(d1x.toDouble(), d1y.toDouble()).toFloat().coerceAtLeast(1f)
        val n1x = -d1y / len1
        val n1y = d1x / len1

        val d2x = ax - kx
        val d2y = ay - ky
        val len2 = hypot(d2x.toDouble(), d2y.toDouble()).toFloat().coerceAtLeast(1f)
        val n2x = -d2y / len2
        val n2y = d2x / len2

        val njx = (n1x + n2x) * 0.5f
        val njy = (n1y + n2y) * 0.5f
        val rHip = 2.35f * u
        val rKnee = 2.05f * u

        limbPath.reset()
        limbPath.moveTo(hipX - pawDir * rHip, hipY)
        limbPath.quadTo(kx - pawDir * rKnee, ky, ax - pawDir * heelBack, ay + 0.5f * u)
        limbPath.quadTo(ax - pawDir * heelBack, footY, ax, footY)
        limbPath.lineTo(ax + pawDir * pawReach, footY)
        limbPath.cubicTo(
            ax + pawDir * (pawReach + 2.3f * u), footY,
            ax + pawDir * (pawReach + 2.1f * u), footY - 3.4f * u,
            ax + pawDir * (pawReach * 0.45f), footY - 3.6f * u
        )
        limbPath.quadTo(kx + pawDir * rKnee, ky, hipX + pawDir * rHip, hipY)
        limbPath.close()

        val paint = if (shaded) materials.furShadedSpherePaint else materials.furSpherePaint
        materials.configureSphere(paint, (hipX + ax) * 0.5f, (hipY + footY) * 0.5f, 5.2f * u, 5.8f * u)
        canvas.drawPath(limbPath, paint)
        canvas.drawPath(limbPath, materials.inkOuterPaint)

        // Subtle comic toe-divider ticks
        val t1x = ax + pawDir * (pawReach * 0.85f)
        val t2x = ax + pawDir * (pawReach * 1.15f)
        canvas.drawLine(t1x, footY - 0.25f * u, t1x - pawDir * 0.7f * u, footY - 1.9f * u, materials.inkInnerPaint)
        canvas.drawLine(t2x, footY - 0.5f * u, t2x - pawDir * 0.7f * u, footY - 2.1f * u, materials.inkInnerPaint)
        val _unused = n1x + n1y + n2x + n2y + njx + njy
    }

    private fun drawSeatedPaw3D(
        canvas: Canvas,
        hipX: Float,
        pawX: Float,
        pawY: Float,
        facingSign: Float,
        shaded: Boolean,
        u: Float
    ) {
        val dir = facingSign
        limbPath.reset()
        limbPath.moveTo(hipX - dir * 1.0f * u, pawY - 4.2f * u)
        limbPath.cubicTo(
            pawX + dir * 3.2f * u, pawY - 4.6f * u,
            pawX + dir * 5.2f * u, pawY - 3.4f * u,
            pawX + dir * 4.8f * u, pawY - 1.1f * u
        )
        limbPath.quadTo(pawX + dir * 4.2f * u, pawY, pawX, pawY)
        limbPath.quadTo(hipX - dir * 2.2f * u, pawY, hipX - dir * 1.8f * u, pawY - 2.3f * u)
        limbPath.close()

        val paint = if (shaded) materials.furShadedSpherePaint else materials.furSpherePaint
        materials.configureSphere(paint, (hipX + pawX) * 0.5f, pawY - 2.0f * u, 4.8f * u, 2.8f * u)
        canvas.drawPath(limbPath, paint)
        canvas.drawPath(limbPath, materials.inkOuterPaint)
        canvas.drawLine(
            pawX + dir * 3.2f * u,
            pawY - 0.4f * u,
            pawX + dir * 2.3f * u,
            pawY - 2.0f * u,
            materials.inkInnerPaint
        )
    }

    private fun drawArticulatedArm3D(
        canvas: Canvas,
        shoulderX: Float,
        shoulderY: Float,
        arm: ArmPose3D,
        facingSign: Float,
        shaded: Boolean,
        u: Float
    ) {
        val totalLen = arm.lengthDp * u
        val l1 = totalLen * 0.52f
        val l2 = totalLen * 0.50f
        // Angle convention: 0 = down (+Y), negative = forward (+facingSign) & up
        val baseRad = Rig3DMath.degToRad(arm.angleDeg)
        val elbowRad = Rig3DMath.degToRad(arm.angleDeg - arm.elbowBendDeg)

        val elbowX = shoulderX - sin(baseRad) * facingSign * l1
        val elbowY = shoulderY + cos(baseRad) * l1
        val handX = elbowX - sin(elbowRad) * facingSign * l2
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

        val r0 = 1.95f * u
        val rMid = 2.05f * u
        val rTip = 2.45f * u

        val ax = d2x / len2
        val ay = d2y / len2

        limbPath.reset()
        limbPath.moveTo(shoulderX - n1x * r0, shoulderY - n1y * r0)
        limbPath.quadTo(elbowX - njx * rMid, elbowY - njy * rMid, handX - n2x * rTip, handY - n2y * rTip)
        limbPath.cubicTo(
            handX - n2x * rTip + ax * 2.8f * u, handY - n2y * rTip + ay * 2.8f * u,
            handX + n2x * rTip + ax * 2.8f * u, handY + n2y * rTip + ay * 2.8f * u,
            handX + n2x * rTip, handY + n2y * rTip
        )
        limbPath.quadTo(elbowX + njx * rMid, elbowY + njy * rMid, shoulderX + n1x * r0, shoulderY + n1y * r0)
        limbPath.close()

        val paint = if (shaded) materials.furShadedSpherePaint else materials.furSpherePaint
        materials.configureSphere(paint, (shoulderX + handX) * 0.5f, (shoulderY + handY) * 0.5f, 4.4f * u, 5.2f * u)
        canvas.drawPath(limbPath, paint)
        canvas.drawPath(limbPath, materials.inkOuterPaint)

        // Subtle paw finger crease
        canvas.drawLine(
            handX + ax * 1.9f * u,
            handY + ay * 1.9f * u,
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
        limbPath.moveTo(-2.0f * u, 0f)
        limbPath.quadTo(-2.3f * u, lengthPx * 0.62f, -2.5f * u, lengthPx - 2.2f * u)
        limbPath.cubicTo(
            -2.6f * u, lengthPx + 1.2f * u,
            2.8f * u, lengthPx + 1.2f * u,
            2.7f * u, lengthPx - 2.2f * u
        )
        limbPath.quadTo(2.3f * u, lengthPx * 0.62f, 2.0f * u, 0f)
        limbPath.close()

        val paint = if (shaded) materials.furShadedSpherePaint else materials.furSpherePaint
        materials.configureSphere(paint, 0f, lengthPx * 0.5f, 3.2f * u, lengthPx * 0.55f)
        canvas.drawPath(limbPath, paint)
        canvas.drawPath(limbPath, materials.inkOuterPaint)
        canvas.drawLine(0.6f * u, lengthPx + 0.3f * u, 0.5f * u, lengthPx - 1.6f * u, materials.inkInnerPaint)
    }

    fun drawScarfCollar(canvas: Canvas, neckCenterY: Float, u: Float) {
        drawScarfCollar3D(canvas, 0f, neckCenterY, u)
    }

    fun drawScarfCollar3D(canvas: Canvas, cx: Float, neckCenterY: Float, u: Float) {
        syncStrokeWidths(u)
        val topY = neckCenterY - 2.3f * u
        val botY = neckCenterY + 2.3f * u

        collarPath.reset()
        collarPath.moveTo(cx - 6.0f * u, topY + 0.4f * u)
        collarPath.quadTo(cx, topY - 0.8f * u, cx + 6.0f * u, topY + 0.4f * u)
        collarPath.quadTo(cx + 7.0f * u, neckCenterY, cx + 5.8f * u, botY - 0.3f * u)
        collarPath.quadTo(cx, botY + 0.9f * u, cx - 5.8f * u, botY - 0.3f * u)
        collarPath.quadTo(cx - 7.0f * u, neckCenterY, cx - 6.0f * u, topY + 0.4f * u)
        collarPath.close()

        materials.configureLinear(materials.scarletClothPaint, cx, topY, cx, botY)
        canvas.drawPath(collarPath, materials.scarletClothPaint)
        canvas.drawOval(cx - 5.5f * u, neckCenterY + 0.3f * u, cx + 5.5f * u, botY + 0.2f * u, materials.scarletClothShadePaint)
        canvas.drawPath(collarPath, materials.inkOuterPaint)
        canvas.drawLine(cx - 2.6f * u, neckCenterY - 0.2f * u, cx + 2.8f * u, neckCenterY + 0.5f * u, materials.inkInnerPaint)
    }

    /**
     * Master Continuous-Yaw Volumetric 3D Head Renderer!
     * Smoothly renders Ace at any yaw (-180..+180 deg), pitch, and roll,
     * with Z-sorted floppy ears, leather aviator helmet, stitched center seam,
     * brass goggles, reading glasses, blinking eyes, and 7 comic expressions.
     *
     * Head center (0, 0) in local coordinates sits ~11.4*u above the collar.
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
        snoreBreath: Float = 0f
    ) {
        syncStrokeWidths(u)

        val yawRad = Rig3DMath.degToRad(headYawDeg)
        val pitchRad = Rig3DMath.degToRad(headPitchDeg)
        val rollRad = Rig3DMath.degToRad(headRollDeg)
        val sinY = sin(yawRad)
        val cosY = cos(yawRad)
        val focal = 96f * u

        // Project 3D head landmarks around head center (0, 0, 0)
        Rig3DMath.project3D(-9.4f * u, 0.2f * u, -0.6f * u, yawRad, pitchRad, rollRad, focal, pEarL)
        Rig3DMath.project3D(9.4f * u, 0.2f * u, -0.6f * u, yawRad, pitchRad, rollRad, focal, pEarR)
        Rig3DMath.project3D(-8.6f * u, -0.4f * u, 0.2f * u, yawRad, pitchRad, rollRad, focal, pFlapL)
        Rig3DMath.project3D(8.6f * u, -0.4f * u, 0.2f * u, yawRad, pitchRad, rollRad, focal, pFlapR)

        Rig3DMath.project3D(0f, 1.8f * u, 3.8f * u, yawRad, pitchRad, rollRad, focal, pSnoutBase)
        Rig3DMath.project3D(0f, 1.4f * u, 13.8f * u, yawRad, pitchRad, rollRad, focal, pSnoutTip)
        Rig3DMath.project3D(0f, -0.4f * u, 14.4f * u, yawRad, pitchRad, rollRad, focal, pNose)

        Rig3DMath.project3D(-3.3f * u, -2.1f * u, 8.2f * u, yawRad, pitchRad, rollRad, focal, pEyeL)
        Rig3DMath.project3D(3.3f * u, -2.1f * u, 8.2f * u, yawRad, pitchRad, rollRad, focal, pEyeR)

        Rig3DMath.project3D(-4.4f * u, -4.1f * u, 8.0f * u, yawRad, pitchRad, rollRad, focal, pBrowL0)
        Rig3DMath.project3D(-2.0f * u, -4.3f * u, 8.4f * u, yawRad, pitchRad, rollRad, focal, pBrowL1)
        Rig3DMath.project3D(2.0f * u, -4.3f * u, 8.4f * u, yawRad, pitchRad, rollRad, focal, pBrowR0)
        Rig3DMath.project3D(4.4f * u, -4.1f * u, 8.0f * u, yawRad, pitchRad, rollRad, focal, pBrowR1)

        Rig3DMath.project3D(-3.0f * u, 4.4f * u, 10.6f * u, yawRad, pitchRad, rollRad, focal, pMouthL)
        Rig3DMath.project3D(0f, 5.2f * u, 12.6f * u, yawRad, pitchRad, rollRad, focal, pMouthC)
        Rig3DMath.project3D(3.0f * u, 4.4f * u, 10.6f * u, yawRad, pitchRad, rollRad, focal, pMouthR)

        val goggleY = if (gogglesOverEyes) -2.1f * u else -6.3f * u
        val goggleZ = if (gogglesOverEyes) 9.4f * u else 7.2f * u
        Rig3DMath.project3D(-3.6f * u, goggleY, goggleZ, yawRad, pitchRad, rollRad, focal, pGoggleL)
        Rig3DMath.project3D(3.6f * u, goggleY, goggleZ, yawRad, pitchRad, rollRad, focal, pGoggleR)

        // 1. Far-side Floppy Ear & Helmet Flap (z < 0)
        if (pEarL.z < 0f) drawEar3D(canvas, pEarL, isLeft = true, sinY = sinY, earSwingDeg = earSwingDeg, u = u)
        if (pEarR.z < 0f) drawEar3D(canvas, pEarR, isLeft = false, sinY = sinY, earSwingDeg = earSwingDeg, u = u)
        if (pFlapL.z < -1.0f * u) drawEarFlap3D(canvas, pFlapL, u)
        if (pFlapR.z < -1.0f * u) drawEarFlap3D(canvas, pFlapR, u)

        // 2. Cranium + Projecting Snout (Z-ordered or Two-Pass Seamless Union!)
        val craniumRx = (9.9f - abs(sinY) * 0.45f) * u
        val craniumRy = 9.5f * u
        val craniumCy = 0.2f * u
        val snoutRx = 4.6f * u * pSnoutTip.scale
        val snoutRy = 4.3f * u * pSnoutTip.scale

        buildSnoutCapsulePath(
            bx = pSnoutBase.x,
            by = pSnoutBase.y,
            br = 5.0f * u * pSnoutBase.scale,
            tx = pSnoutTip.x,
            ty = pSnoutTip.y,
            tr = snoutRy
        )

        val snoutBehindSkull = pSnoutTip.z < -1.2f * u
        if (snoutBehindSkull) {
            // Rear/climbing view: draw snout first behind cranium
            if (hypot((pSnoutTip.x - pSnoutBase.x).toDouble(), (pSnoutTip.y - pSnoutBase.y).toDouble()) > 1.5f * u) {
                materials.configureSphere(materials.furShadedSpherePaint, pSnoutTip.x, pSnoutTip.y, snoutRx, snoutRy)
                canvas.drawPath(snoutPath, materials.furShadedSpherePaint)
                canvas.drawPath(snoutPath, materials.inkOuterPaint)
            }
            drawCraniumSphere(canvas, craniumCy, craniumRx, craniumRy, warmLightStrength, warmLightDirX, u)
            canvas.drawOval(-craniumRx, craniumCy - craniumRy, craniumRx, craniumCy + craniumRy, materials.inkOuterPaint)
        } else {
            // Front / 3/4 / Side view: Two-pass silhouette ink + seamless volumetric fur fill!
            val prevStroke = materials.inkOuterPaint.strokeWidth
            materials.inkOuterPaint.strokeWidth = prevStroke * 2.0f
            canvas.drawOval(-craniumRx, craniumCy - craniumRy, craniumRx, craniumCy + craniumRy, materials.inkOuterPaint)
            canvas.drawPath(snoutPath, materials.inkOuterPaint)
            materials.inkOuterPaint.strokeWidth = prevStroke

            drawCraniumSphere(canvas, craniumCy, craniumRx, craniumRy, warmLightStrength, warmLightDirX, u)

            // Seamless projecting snout fill
            materials.configureSphere(
                materials.furSpherePaint,
                pSnoutTip.x,
                pSnoutTip.y - 0.5f * u,
                snoutRx * 1.15f,
                snoutRy * 1.05f,
                lightOffsetX = -0.25f,
                lightOffsetY = -0.35f
            )
            canvas.drawPath(snoutPath, materials.furSpherePaint)

            // Soft upper snout highlight sheen
            canvas.drawOval(
                pSnoutTip.x - snoutRx * 0.45f,
                pSnoutTip.y - snoutRy * 0.65f,
                pSnoutTip.x + snoutRx * 0.45f,
                pSnoutTip.y - snoutRy * 0.15f,
                materials.furRimHighlightPaint
            )
        }

        // 3. Nose (visible whenever on front hemisphere)
        if (pNose.z > -2.0f * u) {
            val noseW = (2.25f - abs(sinY) * 0.25f) * u * pNose.scale
            val noseH = 1.85f * u * pNose.scale
            materials.configureSphere(materials.velvetBlackPaint, pNose.x, pNose.y, noseW, noseH)
            canvas.drawOval(pNose.x - noseW, pNose.y - noseH, pNose.x + noseW, pNose.y + noseH, materials.velvetBlackPaint)
            canvas.drawCircle(pNose.x - noseW * 0.30f, pNose.y - noseH * 0.32f, 0.52f * u * pNose.scale, materials.glintDotPaint)
        }

        // 4. Expressive Eyes, Brows & Mouth
        drawEyesAndMouth3D(canvas, u, expression, blinkAmount, cosY, snoreBreath)

        // 5. Optional Wire-Rimmed Reading Glasses
        if (wearReadingGlasses && cosY > -0.25f) {
            drawReadingGlasses3D(canvas, u, yawRad, pitchRad, rollRad, focal)
        }

        // 6. Fitted Volumetric Saddle-Brown Leather Aviator Helmet + Stitched Seam + Goggle Strap
        drawHelmetDome3D(canvas, u, yawRad, pitchRad, rollRad, focal, craniumRx, craniumRy)

        // 7. Z-Sorted Twin Brass Aviator Goggles
        if (pGoggleL.z <= pGoggleR.z) {
            if (pGoggleL.z > -3.5f * u) drawProjectedGoggle(canvas, pGoggleL, u)
            if (pGoggleR.z > -3.5f * u) drawProjectedGoggle(canvas, pGoggleR, u)
        } else {
            if (pGoggleR.z > -3.5f * u) drawProjectedGoggle(canvas, pGoggleR, u)
            if (pGoggleL.z > -3.5f * u) drawProjectedGoggle(canvas, pGoggleL, u)
        }

        // 8. Near-side Helmet Ear-Flaps & Plush Floppy Beagle Ear
        if (pFlapL.z >= -1.0f * u) drawEarFlap3D(canvas, pFlapL, u)
        if (pFlapR.z >= -1.0f * u) drawEarFlap3D(canvas, pFlapR, u)
        if (pEarL.z >= 0f) drawEar3D(canvas, pEarL, isLeft = true, sinY = sinY, earSwingDeg = earSwingDeg, u = u)
        if (pEarR.z >= 0f) drawEar3D(canvas, pEarR, isLeft = false, sinY = sinY, earSwingDeg = earSwingDeg, u = u)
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
            lightOffsetX = -0.32f,
            lightOffsetY = -0.36f
        )
        canvas.drawOval(-rx, cy - ry, rx, cy + ry, materials.furSpherePaint)
        if (warmLightStrength > 0.04f) {
            materials.drawRadialGlow(
                canvas = canvas,
                cx = warmLightDirX * 5.2f * u,
                cy = cy + 2.5f * u,
                radiusX = rx * 0.95f,
                radiusY = ry * 0.95f,
                paint = materials.warmBounceTintPaint,
                alpha = (warmLightStrength * 110f).toInt()
            )
        }
    }

    private fun buildSnoutCapsulePath(
        bx: Float,
        by: Float,
        br: Float,
        tx: Float,
        ty: Float,
        tr: Float
    ) {
        val dx = tx - bx
        val dy = ty - by
        val len = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (len < 0.8f) {
            snoutPath.reset()
            snoutPath.addOval(tx - tr, ty - tr, tx + tr, ty + tr, Path.Direction.CW)
            return
        }
        val ux = dx / len
        val uy = dy / len
        val nx = -uy
        val ny = ux

        snoutPath.reset()
        snoutPath.moveTo(bx + nx * br, by + ny * br)
        snoutPath.quadTo((bx + tx) * 0.5f + nx * (br + tr) * 0.52f, (by + ty) * 0.5f + ny * (br + tr) * 0.52f, tx + nx * tr, ty + ny * tr)
        snoutPath.cubicTo(
            tx + nx * tr + ux * tr * 1.15f, ty + ny * tr + uy * tr * 1.15f,
            tx - nx * tr + ux * tr * 1.15f, ty - ny * tr + uy * tr * 1.15f,
            tx - nx * tr, ty - ny * tr
        )
        snoutPath.quadTo((bx + tx) * 0.5f - nx * (br + tr) * 0.52f, (by + ty) * 0.5f - ny * (br + tr) * 0.52f, bx - nx * br, by - ny * br)
        snoutPath.close()
    }

    private fun drawEyesAndMouth3D(
        canvas: Canvas,
        u: Float,
        expression: AceExpression,
        blinkAmount: Float,
        cosY: Float,
        snoreBreath: Float = 0f
    ) {
        val lookDownY = if (expression == AceExpression.FOCUSED_READ) 0.65f * u else 0f
        drawSingleEye3D(canvas, pEyeL, pBrowL0, pBrowL1, expression, blinkAmount, lookDownY, u)
        drawSingleEye3D(canvas, pEyeR, pBrowR0, pBrowR1, expression, blinkAmount, lookDownY, u)

        // Mouth only visible when mouth center is on front hemisphere
        if (pMouthC.z > 0.2f * u && cosY > -0.45f) {
            when (expression) {
                AceExpression.DIZZY_BONK -> {
                    mouthPath.reset()
                    mouthPath.moveTo(pMouthL.x, pMouthL.y)
                    mouthPath.quadTo((pMouthL.x + pMouthC.x) * 0.5f, pMouthC.y - 1.4f * u, pMouthC.x, pMouthC.y)
                    mouthPath.quadTo((pMouthC.x + pMouthR.x) * 0.5f, pMouthC.y + 1.4f * u, pMouthR.x, pMouthR.y)
                    canvas.drawPath(mouthPath, materials.inkInnerPaint)
                }
                AceExpression.FRUSTRATED -> {
                    mouthPath.reset()
                    mouthPath.moveTo(pMouthL.x, pMouthL.y + 0.8f * u)
                    mouthPath.quadTo(pMouthC.x, pMouthC.y - 2.2f * u, pMouthR.x, pMouthR.y + 0.8f * u)
                    canvas.drawPath(mouthPath, materials.inkOuterPaint)
                }
                AceExpression.TINKER_SQUINT -> {
                    mouthPath.reset()
                    mouthPath.moveTo(pMouthL.x, pMouthL.y)
                    mouthPath.quadTo(pMouthC.x, pMouthC.y + 0.8f * u, pMouthR.x, pMouthR.y)
                    canvas.drawPath(mouthPath, materials.inkInnerPaint)
                    canvas.drawOval(pMouthC.x - 1.0f * u, pMouthC.y - 0.1f * u, pMouthC.x + 1.2f * u, pMouthC.y + 1.7f * u, materials.tonguePinkPaint)
                    canvas.drawOval(pMouthC.x - 1.0f * u, pMouthC.y - 0.1f * u, pMouthC.x + 1.2f * u, pMouthC.y + 1.7f * u, materials.inkFinePaint)
                }
                AceExpression.BIG_GRIN -> {
                    mouthPath.reset()
                    mouthPath.moveTo(pMouthL.x, pMouthL.y - 0.3f * u)
                    mouthPath.quadTo(pMouthC.x, pMouthC.y + 0.5f * u, pMouthR.x, pMouthR.y - 0.3f * u)
                    mouthPath.quadTo(pMouthC.x, pMouthC.y + 3.2f * u, pMouthL.x, pMouthL.y - 0.3f * u)
                    mouthPath.close()
                    materials.configureSphere(materials.velvetBlackPaint, pMouthC.x, pMouthC.y + 1.1f * u, 2.8f * u, 1.8f * u)
                    canvas.drawPath(mouthPath, materials.velvetBlackPaint)
                    tonguePath.reset()
                    tonguePath.addOval(pMouthC.x - 1.4f * u, pMouthC.y + 0.8f * u, pMouthC.x + 1.4f * u, pMouthC.y + 2.5f * u, Path.Direction.CW)
                    canvas.drawPath(tonguePath, materials.tonguePinkPaint)
                    canvas.drawPath(mouthPath, materials.inkInnerPaint)
                }
                AceExpression.TURBULENCE_WHOA -> {
                    val mRx = 1.45f * u
                    val mRy = 1.85f * u
                    materials.configureSphere(materials.velvetBlackPaint, pMouthC.x, pMouthC.y + 0.6f * u, mRx, mRy)
                    canvas.drawOval(pMouthC.x - mRx, pMouthC.y + 0.6f * u - mRy, pMouthC.x + mRx, pMouthC.y + 0.6f * u + mRy, materials.velvetBlackPaint)
                    canvas.drawOval(pMouthC.x - mRx * 0.6f, pMouthC.y + 1.2f * u, pMouthC.x + mRx * 0.6f, pMouthC.y + 0.6f * u + mRy * 0.85f, materials.tonguePinkPaint)
                    canvas.drawOval(pMouthC.x - mRx, pMouthC.y + 0.6f * u - mRy, pMouthC.x + mRx, pMouthC.y + 0.6f * u + mRy, materials.inkInnerPaint)
                }
                AceExpression.SLEEPING_SNORE -> {
                    val pulse = 0.72f + snoreBreath * 0.52f
                    val mRx = 1.32f * u * pulse
                    val mRy = 1.55f * u * pulse
                    val my = pMouthC.y + 0.7f * u
                    materials.configureSphere(materials.velvetBlackPaint, pMouthC.x, my, mRx, mRy)
                    canvas.drawOval(pMouthC.x - mRx, my - mRy, pMouthC.x + mRx, my + mRy, materials.velvetBlackPaint)
                    canvas.drawOval(pMouthC.x - mRx * 0.55f, my + 0.35f * u, pMouthC.x + mRx * 0.55f, my + mRy * 0.85f, materials.tonguePinkPaint)
                    canvas.drawOval(pMouthC.x - mRx, my - mRy, pMouthC.x + mRx, my + mRy, materials.inkInnerPaint)
                }
                else -> {
                    mouthPath.reset()
                    mouthPath.moveTo(pMouthL.x, pMouthL.y - 0.2f * u)
                    mouthPath.quadTo(pMouthC.x, pMouthC.y + 1.4f * u, pMouthR.x, pMouthR.y - 0.2f * u)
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
        val visFactor = ((eye.z - 1.2f * u) / (4.2f * u)).coerceIn(0.25f, 1.0f)
        val ex = eye.x
        val ey = eye.y + lookDownY
        val eyeScaleBoost = if (expression == AceExpression.TURBULENCE_WHOA) 1.25f else 1.0f
        val rx = 1.22f * u * eye.scale * visFactor * eyeScaleBoost
        val ry = 1.52f * u * eye.scale * (1f - blinkAmount * 0.88f) * eyeScaleBoost

        // Brow
        val browYOffset = when (expression) {
            AceExpression.FRUSTRATED -> 0.55f * u
            AceExpression.BIG_GRIN -> -0.5f * u
            AceExpression.TURBULENCE_WHOA -> -0.95f * u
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
                canvas.drawLine(ex - rx, ey - 1.2f * u, ex + rx, ey + 1.2f * u, materials.inkOuterPaint)
                canvas.drawLine(ex + rx, ey - 1.2f * u, ex - rx, ey + 1.2f * u, materials.inkOuterPaint)
            }
            expression == AceExpression.SLEEPING_SNORE -> {
                // Peaceful downward-curved sleeping eyelid arc
                canvas.drawArc(ex - rx * 1.2f, ey - 0.9f * u, ex + rx * 1.2f, ey + 1.3f * u, 16f, 148f, false, materials.inkOuterPaint)
            }
            blinkAmount > 0.72f || expression == AceExpression.TINKER_SQUINT -> {
                canvas.drawArc(ex - rx * 1.15f, ey - 1.0f * u, ex + rx * 1.15f, ey + 1.2f * u, 190f, 160f, false, materials.inkOuterPaint)
            }
            expression == AceExpression.BIG_GRIN && visFactor > 0.55f -> {
                canvas.drawArc(ex - rx * 1.2f, ey - 1.2f * u, ex + rx * 1.2f, ey + 1.3f * u, 192f, 156f, false, materials.inkOuterPaint)
            }
            else -> {
                materials.configureSphere(materials.velvetBlackPaint, ex, ey, rx, ry)
                canvas.drawOval(ex - rx, ey - ry, ex + rx, ey + ry, materials.velvetBlackPaint)
                if (blinkAmount < 0.45f) {
                    canvas.drawCircle(ex - rx * 0.25f, ey - ry * 0.35f, (0.48f * u * eye.scale * visFactor).coerceAtLeast(0.4f), materials.glintDotPaint)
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
        Rig3DMath.project3D(-3.2f * u, -2.0f * u, 10.4f * u, yawRad, pitchRad, rollRad, focal, pTmp)
        val lx = pTmp.x
        val ly = pTmp.y
        val lVis = (pTmp.z / (10.4f * u)).coerceIn(0.2f, 1.0f)
        val lRx = 2.65f * u * pTmp.scale * lVis
        val lRy = 2.65f * u * pTmp.scale

        Rig3DMath.project3D(3.2f * u, -2.0f * u, 10.4f * u, yawRad, pitchRad, rollRad, focal, pTmp)
        val rx = pTmp.x
        val ry = pTmp.y
        val rVis = (pTmp.z / (10.4f * u)).coerceIn(0.2f, 1.0f)
        val rRx = 2.65f * u * pTmp.scale * rVis
        val rRy = 2.65f * u * pTmp.scale

        Rig3DMath.project3D(-8.8f * u, -2.2f * u, 1.8f * u, yawRad, pitchRad, rollRad, focal, pGlassArmL)
        Rig3DMath.project3D(8.8f * u, -2.2f * u, 1.8f * u, yawRad, pitchRad, rollRad, focal, pGlassArmR)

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

    private fun drawHelmetDome3D(
        canvas: Canvas,
        u: Float,
        yawRad: Float,
        pitchRad: Float,
        rollRad: Float,
        focal: Float,
        craniumRx: Float,
        craniumRy: Float
    ) {
        // Sample 16 rim points around the helmet edge on the skull sphere
        val r = 10.15f * u
        var minIdx = 0
        var maxIdx = 0
        for (i in 0 until rimCount) {
            val phi = (i.toFloat() / rimCount.toFloat()) * (Math.PI.toFloat() * 2f) - Math.PI.toFloat()
            // phi = 0 is forehead (+Z), ±PI/2 are temples (±X), ±PI is nape (-Z)
            val cosP = cos(phi)
            val sinP = sin(phi)
            val localY = (-3.6f * ((cosP + 1f) * 0.5f) + 4.4f * ((1f - cosP) * 0.5f) - 1.6f * (sinP * sinP)) * u
            val radHoriz = sqrt(max(1f, r * r - localY * localY))
            val lx = sinP * radHoriz
            val lz = cosP * radHoriz

            Rig3DMath.project3D(lx, localY, lz, yawRad, pitchRad, rollRad, focal, pTmp)
            rimX[i] = pTmp.x
            rimY[i] = pTmp.y
            rimZ[i] = pTmp.z

            if (rimX[i] < rimX[minIdx]) minIdx = i
            if (rimX[i] > rimX[maxIdx]) maxIdx = i
        }

        // Choose whichever half-loop between minIdx and maxIdx is closest to the viewer (largest avg Z)
        var sumZForward = 0f
        var cntForward = 0
        var idx = minIdx
        while (idx != maxIdx) {
            sumZForward += rimZ[idx]
            cntForward++
            idx = (idx + 1) % rimCount
        }
        var sumZBackward = 0f
        var cntBackward = 0
        idx = minIdx
        while (idx != maxIdx) {
            sumZBackward += rimZ[idx]
            cntBackward++
            idx = (idx - 1 + rimCount) % rimCount
        }
        val useForward = (sumZForward / cntForward.coerceAtLeast(1)) >= (sumZBackward / cntBackward.coerceAtLeast(1))
        val step = if (useForward) 1 else -1

        Rig3DMath.project3D(0f, -10.3f * u, -0.5f * u, yawRad, pitchRad, rollRad, focal, pCrown)

        helmetPath.reset()
        helmetPath.moveTo(rimX[minIdx], rimY[minIdx])
        idx = minIdx
        while (idx != maxIdx) {
            val next = (idx + step + rimCount) % rimCount
            val mx = (rimX[idx] + rimX[next]) * 0.5f
            val my = (rimY[idx] + rimY[next]) * 0.5f
            helmetPath.quadTo(rimX[idx], rimY[idx], mx, my)
            idx = next
        }
        helmetPath.lineTo(rimX[maxIdx], rimY[maxIdx])

        // Upper dome silhouette over the crown back to minIdx
        val topY = min(pCrown.y, -craniumRy * 1.02f)
        helmetPath.cubicTo(
            craniumRx * 0.96f, topY * 0.65f,
            craniumRx * 0.52f, topY * 1.05f,
            pCrown.x, topY
        )
        helmetPath.cubicTo(
            -craniumRx * 0.52f, topY * 1.05f,
            -craniumRx * 0.96f, topY * 0.65f,
            rimX[minIdx], rimY[minIdx]
        )
        helmetPath.close()

        materials.configureSphere(
            paint = materials.leatherSpherePaint,
            cx = 0f,
            cy = topY * 0.45f,
            rx = craniumRx * 1.05f,
            ry = 8.5f * u,
            lightOffsetX = -0.32f,
            lightOffsetY = -0.36f
        )
        canvas.drawPath(helmetPath, materials.leatherSpherePaint)

        // Subtle leather crown gloss & stitched center helmet seam curving in 3D
        Rig3DMath.project3D(0f, -4.0f * u, 9.2f * u, yawRad, pitchRad, rollRad, focal, pSeam0)
        Rig3DMath.project3D(0f, -10.1f * u, 0f, yawRad, pitchRad, rollRad, focal, pSeam1)
        Rig3DMath.project3D(0f, 3.8f * u, -9.2f * u, yawRad, pitchRad, rollRad, focal, pSeam2)

        canvas.save()
        canvas.clipPath(helmetPath)
        seamPath.reset()
        var started = false
        for (s in 0..8) {
            val frac = s / 8f
            val angle = Rig3DMath.lerp(-0.40f, 2.75f, frac) // from brow over top to nape
            val sy = -sin(angle) * 10.1f * u
            val sz = cos(angle) * 10.1f * u
            Rig3DMath.project3D(0f, sy, sz, yawRad, pitchRad, rollRad, focal, pTmp)
            if (pTmp.z > -1.5f * u) {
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

        // Dark leather goggle strap wrapping around helmet
        seamPath.reset()
        started = false
        for (s in 0..10) {
            val phi = Rig3DMath.lerp(-Math.PI.toFloat(), Math.PI.toFloat(), s / 10f)
            val gx = sin(phi) * 10.1f * u
            val gz = cos(phi) * 10.1f * u
            val gy = (-6.2f + (1f - cos(phi)) * 2.1f) * u
            Rig3DMath.project3D(gx, gy, gz, yawRad, pitchRad, rollRad, focal, pTmp)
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

    private fun drawProjectedGoggle(canvas: Canvas, goggle: ProjectedPoint, u: Float) {
        val foreshorten = ((goggle.z + 4.5f * u) / (11.5f * u)).coerceIn(0.35f, 1.0f)
        val rx = 3.05f * u * goggle.scale * foreshorten
        val ry = 2.45f * u * goggle.scale

        materials.configureLinear(materials.brassPaint, goggle.x, goggle.y - ry, goggle.x, goggle.y + ry)
        canvas.drawOval(goggle.x - rx, goggle.y - ry, goggle.x + rx, goggle.y + ry, materials.brassPaint)
        canvas.drawOval(goggle.x - rx, goggle.y - ry, goggle.x + rx, goggle.y + ry, materials.inkInnerPaint)

        val inX = rx * 0.72f
        val inY = ry * 0.72f
        materials.configureSphere(materials.goggleLensPaint, goggle.x, goggle.y, inX, inY, -0.3f, -0.3f)
        canvas.drawOval(goggle.x - inX, goggle.y - inY, goggle.x + inX, goggle.y + inY, materials.goggleLensPaint)
        canvas.drawLine(
            goggle.x - inX * 0.45f,
            goggle.y + inY * 0.35f,
            goggle.x + inX * 0.40f,
            goggle.y - inY * 0.45f,
            materials.glintWhitePaint
        )
    }

    private fun drawEarFlap3D(canvas: Canvas, flap: ProjectedPoint, u: Float) {
        val rx = 2.6f * u * flap.scale * ((abs(flap.z) / (9.5f * u)).coerceIn(0.45f, 1.0f))
        val ry = 4.6f * u * flap.scale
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

        // Brass snap rivet
        val snapR = 1.0f * u * flap.scale
        materials.configureLinear(materials.brassPaint, flap.x, flap.y + ry * 0.3f - snapR, flap.x, flap.y + ry * 0.3f + snapR)
        canvas.drawCircle(flap.x, flap.y + ry * 0.36f, snapR, materials.brassPaint)
        canvas.drawCircle(flap.x, flap.y + ry * 0.36f, snapR, materials.inkFinePaint)
    }

    private fun drawEar3D(
        canvas: Canvas,
        ear: ProjectedPoint,
        isLeft: Boolean,
        sinY: Float,
        earSwingDeg: Float,
        u: Float
    ) {
        val swingDir = if (abs(sinY) > 0.25f) -sinY else if (isLeft) -0.8f else 0.8f
        val swingAngle = swingDir * earSwingDeg + (if (isLeft) 9f else -9f)
        val earW = 2.8f * u * ear.scale
        val earH = 11.2f * u * ear.scale

        canvas.save()
        canvas.translate(ear.x, ear.y)
        canvas.rotate(swingAngle)

        earPath.reset()
        earPath.moveTo(-earW * 0.55f, -0.4f * u)
        earPath.cubicTo(-earW * 1.45f, earH * 0.28f, -earW * 1.50f, earH * 0.96f, 0f, earH)
        earPath.cubicTo(earW * 1.35f, earH * 0.98f, earW * 1.35f, earH * 0.30f, earW * 0.55f, -0.4f * u)
        earPath.close()

        materials.configureSphere(materials.velvetBlackPaint, 0f, earH * 0.45f, earW * 1.35f, earH * 0.65f)
        canvas.drawPath(earPath, materials.velvetBlackPaint)

        earSheenPath.reset()
        earSheenPath.moveTo(-earW * 0.55f, earH * 0.22f)
        earSheenPath.quadTo(-earW * 0.85f, earH * 0.58f, -earW * 0.20f, earH * 0.80f)
        earSheenPath.quadTo(0f, earH * 0.55f, -earW * 0.55f, earH * 0.22f)
        earSheenPath.close()
        canvas.drawPath(earSheenPath, materials.earSheenPaint)
        canvas.drawPath(earPath, materials.inkOuterPaint)
        canvas.restore()
    }

    /**
     * Computes the exact local (x, y) paw tip of Ace's near arm for attaching held props like the wrench.
     */
    fun computeNearPawPosition(pose: AcePose3D, u: Float, outXY: FloatArray) {
        val yawRad = Rig3DMath.degToRad(pose.bodyYawDeg)
        val leanRad = Rig3DMath.degToRad(pose.torsoLeanDeg)
        val sinY = sin(yawRad)
        val facingSign = if (sinY >= 0f) 1f else -1f
        val focal = 105f * u

        Rig3DMath.project3D(-5.0f * u, -19.2f * u, 0f, yawRad, 0f, leanRad, focal, pShoulderL)
        Rig3DMath.project3D(5.0f * u, -19.2f * u, 0f, yawRad, 0f, leanRad, focal, pShoulderR)
        val nearShoulder = if (pShoulderL.z >= pShoulderR.z) pShoulderL else pShoulderR

        val totalLen = pose.nearArm.lengthDp * u
        val l1 = totalLen * 0.52f
        val l2 = totalLen * 0.50f
        val baseRad = Rig3DMath.degToRad(pose.nearArm.angleDeg)
        val elbowRad = Rig3DMath.degToRad(pose.nearArm.angleDeg - pose.nearArm.elbowBendDeg)

        val ex = nearShoulder.x - sin(baseRad) * facingSign * l1
        val ey = nearShoulder.y + cos(baseRad) * l1
        val hx = ex - sin(elbowRad) * facingSign * l2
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

        // Volumetric upper chest & snug red scarf collar
        materials.configureSphere(materials.furSpherePaint, -0.8f * u, -5.2f * u, 6.2f * u, 6.6f * u)
        canvas.drawOval(-6.8f * u, -11.5f * u, 5.2f * u, 1.5f * u, materials.furSpherePaint)
        canvas.drawOval(-6.8f * u, -11.5f * u, 5.2f * u, 1.5f * u, materials.inkOuterPaint)
        drawScarfCollar3D(canvas, 0f, -10.2f * u, u)

        if (hasSteeringArm) {
            canvas.save()
            canvas.translate(2.0f * u, -8.5f * u)
            canvas.rotate(-72f)
            drawCartoonArm(canvas, lengthPx = 8.4f * u, u = u)
            canvas.restore()
        }

        // Continuous 3D head perched above collar
        canvas.save()
        canvas.translate(-0.6f * u, -21.2f * u)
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
            canvas.translate(-1.8f * u, -9.2f * u)
            canvas.rotate(waveAngleDeg)
            drawCartoonArm(canvas, lengthPx = 9.4f * u, u = u)
            canvas.restore()
        }
    }

    // Legacy compatibility wrappers in case anything calls drawTorsoAndLegs / drawIllustratedHead directly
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
            strideFraction = (stridePx / (5.4f * u).coerceAtLeast(1f)).coerceIn(-1f, 1f)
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
