package com.screencompanions.app.characters.aviator

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.screencompanions.app.engine.SpecialEventController
import com.screencompanions.app.model.PlatformLedge
import com.screencompanions.app.model.ScreenMetrics
import com.screencompanions.app.state.CompanionRuntimeBus
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Full 6-Phase Volumetric Campfire Story (~86s):
 * 1. Gathers scattered sticks on the floor and stacks them into a campfire pile.
 * 2. Strikes flint & steel to throw sparks and ignite the fire.
 * 3. Sits by the roaring fire roasting a marshmallow until golden brown.
 * 4. Gets up, walks off-screen to fetch a folding camp chair, brings it back, and unfolds it.
 * 5. Sits in the chair, leans back with head tilted straight up in the air, and snores with floating "Z"s
 *    while the campfire gradually burns down and goes out.
 * 6. Wakes up after the fire is out, folds and picks up his camp chair, and walks off-screen.
 */
class CampfireStoryEvent(
    private val rig: AceCartoonRig
) : SpecialEventController {

    private enum class CampPhase {
        GATHER_STICKS,
        LIGHT_WITH_FLINT,
        TOAST_MARSHMALLOW,
        FETCH_CAMP_CHAIR,
        SIT_AND_SNORE,
        WAKE_AND_DEPART
    }

    private val scarf = ScarfPhysics(nodeCount = 7)
    private val pose = AcePose3D()

    private val bodyYawSpring = SpringScalar(74f)
    private val headYawSpring = SpringScalar(74f)
    private val headPitchSpring = SpringScalar(0f)
    private val headRollSpring = SpringScalar(0f)
    private val neckTiltSpring = SpringScalar(0f)
    private val torsoLeanSpring = SpringScalar(0f)

    private var phase: CampPhase = CampPhase.GATHER_STICKS
    private var phaseElapsedSec: Float = 0f
    private var totalElapsedSec: Float = 0f
    private var activeScale: Float = 1f

    override var reEntrySide: Int = -1
        private set

    // Stage coordinates
    private var fireDir: Int = 1 // +1: Ace/chair on left facing right toward fire; -1: on right facing left
    private var fireX: Float = 540f
    private var groundSeatX: Float = 470f
    private var chairX: Float = 460f
    private var floorY: Float = 2100f

    // Ace animation state
    private var aceX: Float = 450f
    private var aceY: Float = 2100f
    private var aceFacing: Int = 1
    private var aceSeated: Boolean = false
    private var aceHiddenOffscreen: Boolean = false
    private var isWalking: Boolean = false
    private var walkCycleRad: Float = 0f
    private var frontArmAngleDeg: Float = 10f
    private var farArmAngleDeg: Float = 12f
    private var headPitchTargetDeg: Float = 0f
    private var headRollTargetDeg: Float = 0f
    private var neckTiltTargetDeg: Float = 0f
    private var torsoLeanTargetDeg: Float = 0f
    private var expression: AceExpression = AceExpression.CHEERFUL

    private var blinkTimerSec: Float = 2.4f
    private var blinkPulseSec: Float = -1f
    private var currentBlink: Float = 0f
    private var drowsyDroop: Float = 0f
    private var snoreBreath: Float = 0f

    // Gather-sticks state
    private val stickX = FloatArray(STICK_COUNT)
    private val stickAngle = FloatArray(STICK_COUNT)
    private val stickCollected = BooleanArray(STICK_COUNT)
    private var gatherIndex: Int = 0
    private var carryingStick: Boolean = false
    private var pileStickCount: Int = 0

    // Flint-lighting & fire lifecycle state
    private var holdingFlint: Boolean = false
    private var flintSparkAlpha: Float = 0f
    private var flameIntensity: Float = 0f // 0..1
    private var emberGlow: Float = 0f      // 0..1
    private var smokeIntensity: Float = 0f // 0..1
    private var fireCharred: Float = 0f    // 0..1 (fresh wood -> dark charred logs)

    // Marshmallow skewer state
    private var roastingMarshmallow: Boolean = false
    private var marshmallowToastRatio: Float = 0f
    private var marshmallowPullFactor: Float = 0f

    // Camp chair state
    private var chairPlacedOnGround: Boolean = false
    private var chairOpenFactor: Float = 0f // 0 = folded, 1 = unfolded
    private var carryingChair: Boolean = false
    private var aceInChair: Boolean = false

    // Floating snoring "Z" ring buffer
    private val zX = FloatArray(MAX_SNORE_ZS)
    private val zY = FloatArray(MAX_SNORE_ZS)
    private val zAge = FloatArray(MAX_SNORE_ZS) { -1f }
    private val zPhase = FloatArray(MAX_SNORE_ZS)
    private var nextZIdx: Int = 0
    private var zSpawnTimer: Float = 0f

    // Pre-allocated drawing paths & paints (zero draw allocations)
    private val flameOuterPath = Path()
    private val flameMidPath = Path()
    private val flameCorePath = Path()
    private val chairCanvasPath = Path()
    private val zPath = Path()
    private val smokePath = Path()

    private val barkFreshPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#734826")
    }
    private val barkHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#9C673B")
    }
    private val stoneBasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#758394")
    }
    private val stoneHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#B0BECE")
    }
    private val flintStonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#3B4252")
    }
    private val sparkGoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#FFE066")
    }
    private val sparkWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#FFFBEB")
    }
    private val flameRedOrangePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(232, 232, 93, 4)
    }
    private val flameTangerinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(236, 244, 140, 6)
    }
    private val flameGoldCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFCA3A")
    }
    private val flameWhiteHotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFF8D6")
    }
    private val emberCoalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E85D04")
    }
    private val smokeWispPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(120, 226, 232, 240)
    }
    private val marshmallowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFFDF7")
    }
    private val chairCanvasPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#3A6B4C")
    }
    private val chairCanvasShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#274C35")
    }
    private val chairFramePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#475569")
    }
    private val chairArmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#2B5239")
    }
    private val zFillStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#FFFBEB")
    }
    private val zOutlineStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#231C19")
    }

    fun reset() {
        scarf.reset()
        bodyYawSpring.snap(74f)
        headYawSpring.snap(74f)
        headPitchSpring.snap(0f)
        headRollSpring.snap(0f)
        neckTiltSpring.snap(0f)
        torsoLeanSpring.snap(0f)
        for (i in 0 until MAX_SNORE_ZS) {
            zAge[i] = -1f
        }
        carryingStick = false
        holdingFlint = false
        roastingMarshmallow = false
        chairPlacedOnGround = false
        carryingChair = false
        aceInChair = false
    }

    override fun start(
        exitSide: Int,
        metrics: ScreenMetrics,
        ledges: List<PlatformLedge>,
        scale: Float
    ) {
        val d = metrics.density.coerceAtLeast(1f)
        activeScale = scale
        val u = d * scale
        val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)

        // Camp setup near screen center; Ace fetches chair from whichever edge is behind his seat
        fireDir = if (exitSide < 0) 1 else -1
        reEntrySide = -fireDir
        recomputeAnchors(metrics, d, u)

        phase = CampPhase.GATHER_STICKS
        phaseElapsedSec = 0f
        totalElapsedSec = 0f

        aceX = groundSeatX - fireDir * (14f * u)
        aceY = metrics.floorY
        aceFacing = fireDir
        aceSeated = false
        aceHiddenOffscreen = false
        isWalking = false
        walkCycleRad = 0f
        frontArmAngleDeg = 10f
        farArmAngleDeg = 12f
        headPitchTargetDeg = 0f
        headRollTargetDeg = 0f
        neckTiltTargetDeg = 0f
        torsoLeanTargetDeg = 0f
        expression = AceExpression.CHEERFUL
        drowsyDroop = 0f
        snoreBreath = 0f

        // Scatter 4 firewood sticks around the floor on both sides of the fire spot
        stickX[0] = (fireX - fireDir * 52f * u).coerceIn(28f * u, w - 28f * u)
        stickX[1] = (fireX + fireDir * 44f * u).coerceIn(28f * u, w - 28f * u)
        stickX[2] = (fireX - fireDir * 86f * u).coerceIn(28f * u, w - 28f * u)
        stickX[3] = (fireX + fireDir * 78f * u).coerceIn(28f * u, w - 28f * u)
        stickAngle[0] = -8f
        stickAngle[1] = 11f
        stickAngle[2] = 6f
        stickAngle[3] = -12f
        for (i in 0 until STICK_COUNT) {
            stickCollected[i] = false
        }
        gatherIndex = 0
        carryingStick = false
        pileStickCount = 0

        holdingFlint = false
        flintSparkAlpha = 0f
        flameIntensity = 0f
        emberGlow = 0f
        smokeIntensity = 0f
        fireCharred = 0f

        roastingMarshmallow = false
        marshmallowToastRatio = 0f
        marshmallowPullFactor = 0f

        chairPlacedOnGround = false
        chairOpenFactor = 0f
        carryingChair = false
        aceInChair = false

        zSpawnTimer = 0f
        for (i in 0 until MAX_SNORE_ZS) {
            zAge[i] = -1f
        }

        bodyYawSpring.snap(aceFacing * 72f)
        headYawSpring.snap(aceFacing * 64f)
        headPitchSpring.snap(0f)
        headRollSpring.snap(0f)
        neckTiltSpring.snap(0f)
        torsoLeanSpring.snap(0f)

        val _unused = ledges
        scarf.snapToAnchor(
            anchorX = aceX - aceFacing * (2.2f * u),
            anchorY = aceY - 21.2f * u,
            trailingDir = -aceFacing,
            segmentLengthPx = 4.5f * u
        )
    }

    override fun update(dt: Float, metrics: ScreenMetrics): Boolean {
        val d = metrics.density.coerceAtLeast(1f)
        activeScale = CompanionRuntimeBus.characterScale.value
        val u = d * activeScale

        recomputeAnchors(metrics, d, u)

        phaseElapsedSec += dt
        totalElapsedSec += dt
        isWalking = false
        holdingFlint = false
        flintSparkAlpha = 0f
        roastingMarshmallow = false
        drowsyDroop = 0f
        snoreBreath = 0f
        headPitchTargetDeg = 0f
        headRollTargetDeg = 0f
        neckTiltTargetDeg = 0f
        torsoLeanTargetDeg = 0f

        // Periodic natural blinking when awake
        blinkTimerSec -= dt
        if (blinkTimerSec <= 0f) {
            blinkTimerSec = 3.0f + (totalElapsedSec % 2.1f)
            blinkPulseSec = 0f
        }
        currentBlink = 0f
        if (blinkPulseSec >= 0f) {
            blinkPulseSec += dt
            if (blinkPulseSec >= 0.14f) {
                blinkPulseSec = -1f
            } else {
                currentBlink = sin((blinkPulseSec / 0.14f) * Math.PI.toFloat()).coerceIn(0f, 1f)
            }
        }

        when (phase) {
            CampPhase.GATHER_STICKS -> updateGatherSticks(dt, d, u)
            CampPhase.LIGHT_WITH_FLINT -> updateLightWithFlint(dt, u)
            CampPhase.TOAST_MARSHMALLOW -> updateToastMarshmallow(dt, u)
            CampPhase.FETCH_CAMP_CHAIR -> updateFetchCampChair(dt, metrics, d, u)
            CampPhase.SIT_AND_SNORE -> updateSitAndSnore(dt, d, u)
            CampPhase.WAKE_AND_DEPART -> {
                val keepGoing = updateWakeAndDepart(dt, metrics, d, u)
                if (!keepGoing) return false
            }
        }

        updateSnoreZs(dt, d)

        if (isWalking) {
            walkCycleRad = (walkCycleRad + dt * 12.0f) % (Math.PI.toFloat() * 2f)
        }

        if (!aceHiddenOffscreen) {
            val faceSign = if (aceFacing >= 0) 1f else -1f
            val targetBodyYaw = when {
                isWalking -> faceSign * (74f + sin(walkCycleRad) * 6f)
                aceInChair -> faceSign * 64f
                aceSeated -> faceSign * 56f
                else -> faceSign * 68f
            }
            val targetHeadYaw = when {
                aceInChair && expression == AceExpression.SLEEPING_SNORE -> faceSign * 60f
                aceInChair -> faceSign * 56f
                aceSeated -> faceSign * 48f
                isWalking -> faceSign * 62f
                else -> faceSign * 60f
            }

            val bodyYaw = bodyYawSpring.stepAngleDeg(targetBodyYaw, dt, omega = 10.5f, damping = 0.90f)
            val headYaw = headYawSpring.stepAngleDeg(targetHeadYaw, dt, omega = 12.5f, damping = 0.88f)
            val headPitch = headPitchSpring.step(headPitchTargetDeg, dt, omega = 10f, damping = 0.90f)
            val headRoll = headRollSpring.step(headRollTargetDeg, dt, omega = 10f, damping = 0.90f)
            val neckTilt = neckTiltSpring.step(neckTiltTargetDeg, dt, omega = 6.5f, damping = 0.88f)
            val torsoLean = torsoLeanSpring.step(torsoLeanTargetDeg, dt, omega = 7.5f, damping = 0.88f)

            pose.bodyYawDeg = bodyYaw
            pose.headYawDeg = headYaw
            pose.headPitchDeg = headPitch
            pose.headRollDeg = headRoll
            pose.headNeckTiltDeg = neckTilt
            pose.torsoLeanDeg = torsoLean
            pose.squashX = 1f
            pose.squashY = 1f
            pose.isSeated = aceSeated
            pose.isAirborne = false
            pose.strideFraction = if (isWalking && !aceSeated) sin(walkCycleRad) * 0.94f else 0f
            pose.backFootLiftDp = if (isWalking && !aceSeated) (-cos(walkCycleRad)).coerceAtLeast(0f) * 2.2f else 0f
            pose.frontFootLiftDp = if (isWalking && !aceSeated) (cos(walkCycleRad)).coerceAtLeast(0f) * 2.2f else 0f
            pose.tailWagDeg = if (expression == AceExpression.SLEEPING_SNORE) {
                -18f + sin(totalElapsedSec * 1.4f) * 4f
            } else {
                -24f + sin(totalElapsedSec * 7.2f) * 16f
            }
            pose.earSwingDeg = if (isWalking) 14f + sin(walkCycleRad) * 12f else 6f + sin(totalElapsedSec * 2.2f) * 3f
            pose.blinkAmount = max(currentBlink, drowsyDroop)
            pose.snoreBreath = snoreBreath
            pose.expression = expression
            pose.wearReadingGlasses = false
            pose.gogglesOverEyes = false

            val fireDist = abs(fireX - aceX)
            val prox = (1f - (fireDist / (68f * u))).coerceIn(0f, 1f)
            pose.warmLightStrength = (flameIntensity * 0.72f + emberGlow * 0.25f) * prox
            pose.warmLightDirX = if (fireX >= aceX) 1f else -1f

            pose.farArm.set(angleDeg = farArmAngleDeg, elbowBendDeg = 16f, lengthDp = 8.4f, visible = true)
            pose.nearArm.set(angleDeg = frontArmAngleDeg, elbowBendDeg = 18f, lengthDp = 9.0f, visible = true)

            val sinBodyY = sin(Rig3DMath.degToRad(bodyYaw))
            val cosBodyY = cos(Rig3DMath.degToRad(bodyYaw))
            val poseY = computeAceOffsetY(u)
            scarf.update(
                dt = dt,
                anchorX = aceX - sinBodyY * (2.2f * u),
                anchorY = aceY - 21.2f * u + poseY,
                trailingDir = if (sinBodyY >= 0f) -1 else 1,
                density = d,
                scale = activeScale,
                windStrengthDpPerSec = if (isWalking) 58f else 24f,
                segmentLengthDp = 4.4f,
                trailingZ = -cosBodyY
            )
        }

        return true
    }

    private fun updateGatherSticks(dt: Float, d: Float, u: Float) {
        if (gatherIndex >= STICK_COUNT) {
            carryingStick = false
            advancePhase(CampPhase.LIGHT_WITH_FLINT)
            return
        }

        val targetStickX = stickX[gatherIndex]
        val dropStandX = fireX - fireDir * (14f * u)

        if (!stickCollected[gatherIndex]) {
            val pickupStandX = targetStickX + (if (aceX < targetStickX) -8f else 8f) * u
            val arrived = moveAceToward(pickupStandX, speedPx = 68f * d, dt = dt)
            if (arrived) {
                aceFacing = if (targetStickX >= aceX) 1 else -1
                headPitchTargetDeg = 22f
                frontArmAngleDeg = -28f
                farArmAngleDeg = 12f
                expression = AceExpression.CHEERFUL
                if (phaseElapsedSec > 0.35f) {
                    stickCollected[gatherIndex] = true
                    carryingStick = true
                    phaseElapsedSec = 0f
                }
            } else {
                frontArmAngleDeg = -sin(walkCycleRad) * 24f
                farArmAngleDeg = sin(walkCycleRad) * 22f
                expression = AceExpression.CHEERFUL
                phaseElapsedSec = 0f
            }
        } else {
            carryingStick = true
            val arrived = moveAceToward(dropStandX, speedPx = 66f * d, dt = dt)
            if (arrived) {
                aceFacing = fireDir
                headPitchTargetDeg = 16f
                frontArmAngleDeg = -52f
                farArmAngleDeg = 10f
                if (phaseElapsedSec > 0.28f) {
                    carryingStick = false
                    pileStickCount = min(STICK_COUNT, pileStickCount + 1)
                    gatherIndex++
                    phaseElapsedSec = 0f
                }
            } else {
                frontArmAngleDeg = -64f
                farArmAngleDeg = sin(walkCycleRad) * 18f
                expression = AceExpression.PROUD_PILOT
                phaseElapsedSec = 0f
            }
        }
    }

    private fun updateLightWithFlint(dt: Float, u: Float) {
        val t = phaseElapsedSec
        aceX = fireX - fireDir * (15.5f * u)
        aceY = floorY
        aceFacing = fireDir
        aceSeated = false
        pileStickCount = STICK_COUNT

        when {
            t < 4.2f -> {
                // 4 crisp flint-and-steel strikes throwing bright sparks onto the stick pile!
                holdingFlint = true
                val strikeCycle = t % 1.05f
                val strikingDown = strikeCycle in 0.55f..0.76f
                frontArmAngleDeg = if (strikingDown) -42f else -96f
                farArmAngleDeg = -68f
                headPitchTargetDeg = 18f
                expression = AceExpression.TINKER_SQUINT
                if (strikeCycle in 0.60f..0.92f) {
                    flintSparkAlpha = 1f - ((strikeCycle - 0.60f) / 0.32f).coerceIn(0f, 1f)
                }
                if (t > 2.1f) {
                    smokeIntensity = ((t - 2.1f) / 1.8f).coerceIn(0f, 0.55f)
                    emberGlow = ((t - 2.6f) / 1.5f).coerceIn(0f, 0.7f)
                }
            }
            t < 6.2f -> {
                // Fire catches and blooms to full warmth!
                holdingFlint = false
                val bloom = ((t - 4.2f) / 1.4f).coerceIn(0f, 1f)
                flameIntensity = bloom
                emberGlow = 0.7f + bloom * 0.3f
                smokeIntensity = (1f - bloom) * 0.4f
                frontArmAngleDeg = -112f
                farArmAngleDeg = -100f
                expression = AceExpression.BIG_GRIN
            }
            else -> {
                flameIntensity = 1f
                emberGlow = 1f
                smokeIntensity = 0f
                advancePhase(CampPhase.TOAST_MARSHMALLOW)
            }
        }
        val _unused = dt
    }

    private fun updateToastMarshmallow(dt: Float, u: Float) {
        val t = phaseElapsedSec
        flameIntensity = 1f
        emberGlow = 1f
        smokeIntensity = 0f
        fireCharred = (t / 16f).coerceIn(0f, 0.25f)

        when {
            t < 1.2f -> {
                // Step back to cozy ground-sitting spot beside the fire
                aceSeated = false
                moveAceToward(groundSeatX, speedPx = 46f * (u / activeScale.coerceAtLeast(0.5f)), dt = dt)
                aceFacing = fireDir
                frontArmAngleDeg = -58f
                farArmAngleDeg = 10f
                expression = AceExpression.CHEERFUL
            }
            t < 14.5f -> {
                aceX = groundSeatX
                aceY = floorY
                aceFacing = fireDir
                aceSeated = true
                roastingMarshmallow = true
                val roastT = t - 1.2f
                marshmallowToastRatio = (roastT / 10.5f).coerceIn(0f, 1f)
                marshmallowPullFactor = if (roastT > 10.6f) {
                    sin(((roastT - 10.6f) / 2.7f) * Math.PI.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                frontArmAngleDeg = -68f - marshmallowPullFactor * 24f
                farArmAngleDeg = 12f
                headPitchTargetDeg = 5f
                expression = if (marshmallowPullFactor > 0.35f) AceExpression.BIG_GRIN else AceExpression.CHEERFUL
            }
            t < 15.8f -> {
                // Stand up from ground
                aceSeated = false
                roastingMarshmallow = false
                aceFacing = fireDir
                frontArmAngleDeg = 10f
                farArmAngleDeg = 12f
                expression = AceExpression.CHEERFUL
            }
            else -> {
                advancePhase(CampPhase.FETCH_CAMP_CHAIR)
            }
        }
    }

    private fun updateFetchCampChair(dt: Float, metrics: ScreenMetrics, d: Float, u: Float) {
        val t = phaseElapsedSec
        flameIntensity = 1f
        emberGlow = 1f
        fireCharred = 0.25f + (t / 12f).coerceIn(0f, 0.15f)
        aceSeated = false

        val offscreenX = if (fireDir > 0) -68f * u else metrics.widthPx + 68f * u
        val chairStandX = chairX - fireDir * (2f * u)

        when {
            t < 3.8f -> {
                // Walk off-screen to grab the camp chair
                val arrived = moveAceToward(offscreenX, speedPx = 82f * d, dt = dt)
                if (arrived) {
                    aceHiddenOffscreen = true
                }
                frontArmAngleDeg = -sin(walkCycleRad) * 26f
                farArmAngleDeg = sin(walkCycleRad) * 24f
                expression = AceExpression.CHEERFUL
            }
            t < 4.6f -> {
                // Brief beat off-screen
                aceHiddenOffscreen = true
            }
            t < 8.6f -> {
                // Walk back on-screen carrying the folded camp chair!
                if (aceHiddenOffscreen) {
                    aceHiddenOffscreen = false
                    aceX = offscreenX
                    aceY = floorY
                    scarf.snapToAnchor(
                        anchorX = aceX - fireDir * (2.2f * u),
                        anchorY = aceY - 21.2f * u,
                        trailingDir = -fireDir,
                        segmentLengthPx = 4.5f * u
                    )
                }
                carryingChair = true
                val arrived = moveAceToward(chairStandX, speedPx = 76f * d, dt = dt)
                frontArmAngleDeg = -48f
                farArmAngleDeg = sin(walkCycleRad) * 18f
                expression = AceExpression.PROUD_PILOT
                if (arrived) {
                    aceFacing = fireDir
                    carryingChair = false
                    chairPlacedOnGround = true
                    chairOpenFactor = 0.12f
                }
            }
            t < 10.2f -> {
                // Set chair down beside campfire and unfold it cleanly
                carryingChair = false
                chairPlacedOnGround = true
                aceX = chairStandX
                aceFacing = fireDir
                val p = ((t - 8.6f) / 1.4f).coerceIn(0f, 1f)
                chairOpenFactor = p
                frontArmAngleDeg = -64f + p * 32f
                farArmAngleDeg = -46f + p * 24f
                headPitchTargetDeg = 10f * (1f - p)
                expression = AceExpression.BIG_GRIN
            }
            else -> {
                chairPlacedOnGround = true
                chairOpenFactor = 1f
                advancePhase(CampPhase.SIT_AND_SNORE)
            }
        }
    }

    private fun updateSitAndSnore(dt: Float, d: Float, u: Float) {
        val t = phaseElapsedSec
        chairPlacedOnGround = true
        chairOpenFactor = 1f
        aceInChair = true
        aceSeated = true
        aceX = chairX
        aceY = floorY - 9.2f * u
        aceFacing = fireDir

        // Fire burns comfortably for 14s, then gradually burns out over 14s..24s!
        when {
            t < 14.0f -> {
                flameIntensity = 1f
                emberGlow = 1f
                smokeIntensity = 0.08f
                fireCharred = 0.40f + (t / 14f) * 0.25f
            }
            t < 24.0f -> {
                val dieRatio = ((t - 14.0f) / 10.0f).coerceIn(0f, 1f)
                flameIntensity = (1f - dieRatio) * (1f - dieRatio * 0.4f)
                emberGlow = (1f - dieRatio * 0.85f).coerceIn(0.15f, 1f)
                smokeIntensity = 0.2f + dieRatio * 0.75f
                fireCharred = 0.65f + dieRatio * 0.35f
            }
            else -> {
                flameIntensity = 0f
                emberGlow = (0.15f - ((t - 24.0f) / 2.2f) * 0.15f).coerceAtLeast(0f)
                smokeIntensity = (0.95f - ((t - 24.0f) / 3.0f) * 0.6f).coerceAtLeast(0.28f)
                fireCharred = 1f
            }
        }

        when {
            t < 5.0f -> {
                // Sitting warmly in the camp chair, getting cozy and drowsy
                val drowsyP = ((t - 2.2f) / 2.8f).coerceIn(0f, 1f)
                drowsyDroop = drowsyP * 0.68f
                torsoLeanTargetDeg = -fireDir * (4f + drowsyP * 6f)
                neckTiltTargetDeg = -fireDir * (drowsyP * 14f)
                frontArmAngleDeg = -32f + sin(t * 2f) * 4f
                farArmAngleDeg = -28f
                expression = AceExpression.CHEERFUL
            }
            t < 26.5f -> {
                // Lean back in chair with head tilted straight up into the air, snoring "Z"s!
                val snoreClock = t - 5.0f
                val snoreWave = sin(snoreClock * 2.85f) * 0.5f + 0.5f
                snoreBreath = snoreWave
                torsoLeanTargetDeg = -fireDir * 14f
                // Negative fireDir rotation lifts snout straight up toward the sky (-Y)!
                neckTiltTargetDeg = -fireDir * (56f + sin(snoreClock * 2.85f) * 4.5f)
                headRollTargetDeg = fireDir * sin(snoreClock * 1.4f) * 2.5f
                frontArmAngleDeg = 8f
                farArmAngleDeg = 10f
                expression = AceExpression.SLEEPING_SNORE

                // Spawn stylized "Z"s rising from his upturned mouth area
                if (t < 24.8f) {
                    zSpawnTimer += dt
                    if (zSpawnTimer >= 0.92f) {
                        zSpawnTimer = 0f
                        zX[nextZIdx] = aceX - fireDir * (1.5f * u)
                        zY[nextZIdx] = aceY - 35.0f * u
                        zAge[nextZIdx] = 0f
                        zPhase[nextZIdx] = nextZIdx * 1.3f
                        nextZIdx = (nextZIdx + 1) % MAX_SNORE_ZS
                    }
                }
            }
            else -> {
                advancePhase(CampPhase.WAKE_AND_DEPART)
            }
        }
        val _unused = d
    }

    private fun updateWakeAndDepart(dt: Float, metrics: ScreenMetrics, d: Float, u: Float): Boolean {
        val t = phaseElapsedSec
        flameIntensity = 0f
        emberGlow = 0f
        fireCharred = 1f
        smokeIntensity = (0.28f - t * 0.03f).coerceAtLeast(0.06f)

        val offscreenX = if (fireDir > 0) -72f * u else metrics.widthPx + 72f * u

        when {
            t < 2.2f -> {
                // Wake up in the chair, lift head upright, blink and notice the fire went out
                aceInChair = true
                aceSeated = true
                aceX = chairX
                aceY = floorY - 9.2f * u
                aceFacing = fireDir
                chairPlacedOnGround = true
                chairOpenFactor = 1f
                neckTiltTargetDeg = 0f
                torsoLeanTargetDeg = 0f
                headPitchTargetDeg = if (t > 1.0f) 10f else -4f
                frontArmAngleDeg = if (t < 1.1f) -105f else -44f
                farArmAngleDeg = 10f
                expression = AceExpression.CHEERFUL
            }
            t < 4.2f -> {
                // Stand up out of the chair and fold it up
                aceInChair = false
                aceSeated = false
                aceY = floorY
                aceX = chairX - fireDir * (2f * u)
                aceFacing = fireDir
                val foldP = ((t - 2.2f) / 1.8f).coerceIn(0f, 1f)
                chairPlacedOnGround = foldP < 0.92f
                chairOpenFactor = (1f - foldP).coerceIn(0f, 1f)
                carryingChair = foldP >= 0.92f
                frontArmAngleDeg = -58f
                farArmAngleDeg = -46f
                headPitchTargetDeg = 12f * (1f - foldP)
                expression = AceExpression.CHEERFUL
            }
            else -> {
                // Pick up folded camp chair and walk off-screen!
                aceInChair = false
                aceSeated = false
                aceY = floorY
                chairPlacedOnGround = false
                carryingChair = true
                frontArmAngleDeg = -48f
                farArmAngleDeg = sin(walkCycleRad) * 18f
                expression = AceExpression.CHEERFUL
                val exited = moveAceToward(offscreenX, speedPx = 74f * d, dt = dt)
                if (exited || t >= 12.5f) {
                    aceHiddenOffscreen = true
                    carryingChair = false
                    return false
                }
            }
        }
        return true
    }

    private fun updateSnoreZs(dt: Float, d: Float) {
        for (i in 0 until MAX_SNORE_ZS) {
            val age = zAge[i]
            if (age >= 0f) {
                val nextAge = age + dt
                if (nextAge >= Z_LIFETIME_SEC) {
                    zAge[i] = -1f
                } else {
                    zAge[i] = nextAge
                    zX[i] += (fireDir * 3.5f + sin(nextAge * 2.8f + zPhase[i]) * 7.5f) * d * dt
                    zY[i] -= 18.5f * d * dt
                }
            }
        }
    }

    override fun draw(canvas: Canvas, metrics: ScreenMetrics, scale: Float) {
        val d = metrics.density.coerceAtLeast(1f)
        val u = d * scale
        val mat = rig.materials
        mat.syncStrokeWidths(u)

        // 1. Scattered floor sticks (uncollected twigs waiting to be picked up)
        for (i in 0 until STICK_COUNT) {
            if (!stickCollected[i]) {
                drawLooseStick(canvas, stickX[i], floorY - 1.6f * u, stickAngle[i], u)
            }
        }

        // 2. Back layer of folding camp chair (behind Ace when placed/seated)
        if (chairPlacedOnGround) {
            drawCampChair(
                canvas = canvas,
                cx = chairX,
                baseY = floorY,
                facingDir = fireDir,
                openFactor = chairOpenFactor,
                frontLayerOnly = false,
                u = u
            )
        }

        // 3. Ace 3D character + scarf + carried props (stick / folded chair)
        if (!aceHiddenOffscreen) {
            val poseY = computeAceOffsetY(u)

            if (!aceSeated && !aceInChair) {
                mat.drawSoftShadow(canvas, aceX, aceY + 0.4f * u, 13.0f * u, 3.0f * u, 1.0f)
            }

            canvas.save()
            canvas.translate(aceX, aceY + poseY)
            rig.drawBackAndTorso3D(canvas, pose, u)
            canvas.restore()

            scarf.draw(canvas, density = d, scale = scale, baseHalfWidthDp = 2.8f)

            canvas.save()
            canvas.translate(aceX, aceY + poseY)
            rig.drawCollarHeadAndFrontArm3D(canvas, pose, u)
            canvas.restore()

            if (carryingStick) {
                drawLooseStick(
                    canvas = canvas,
                    cx = aceX + aceFacing * (9.5f * u),
                    cy = aceY - 16.5f * u + poseY,
                    angleDeg = aceFacing * -18f,
                    u = u
                )
            }

            if (holdingFlint) {
                drawFlintAndStriker(canvas, aceX + aceFacing * (10.5f * u), aceY - 16.5f * u + poseY, u)
            }

            if (carryingChair) {
                canvas.save()
                canvas.translate(aceX + aceFacing * (9.0f * u), aceY - 17.0f * u + poseY)
                canvas.rotate(aceFacing * -18f)
                drawCampChair(
                    canvas = canvas,
                    cx = 0f,
                    baseY = 12.0f * u,
                    facingDir = aceFacing,
                    openFactor = 0f,
                    frontLayerOnly = false,
                    u = u
                )
                drawCampChair(
                    canvas = canvas,
                    cx = 0f,
                    baseY = 12.0f * u,
                    facingDir = aceFacing,
                    openFactor = 0f,
                    frontLayerOnly = true,
                    u = u
                )
                canvas.restore()
            }
        }

        // 4. Front armrest & near legs of camp chair (overlaps Ace's lap naturally when seated!)
        if (chairPlacedOnGround) {
            drawCampChair(
                canvas = canvas,
                cx = chairX,
                baseY = floorY,
                facingDir = fireDir,
                openFactor = chairOpenFactor,
                frontLayerOnly = true,
                u = u
            )
        }

        // 5. Stick pile, stones, flint sparks, campfire flames, smoke & marshmallow
        drawFirePitAndFlames(canvas, u)

        // 6. Floating comic "Z"s rising from Ace's upturned snoring mouth
        drawSnoreZs(canvas, u)
    }

    private fun drawLooseStick(canvas: Canvas, cx: Float, cy: Float, angleDeg: Float, u: Float) {
        val mat = rig.materials
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(angleDeg)
        canvas.drawRoundRect(-7.5f * u, -1.4f * u, 7.5f * u, 1.4f * u, 1.2f * u, 1.2f * u, barkFreshPaint)
        canvas.drawLine(-5.5f * u, -0.4f * u, 5.5f * u, -0.4f * u, barkHighlightPaint.apply { strokeWidth = 0.9f * u })
        canvas.drawRoundRect(-7.5f * u, -1.4f * u, 7.5f * u, 1.4f * u, 1.2f * u, 1.2f * u, mat.inkOuterPaint)
        canvas.restore()
    }

    private fun drawFlintAndStriker(canvas: Canvas, cx: Float, cy: Float, u: Float) {
        val mat = rig.materials
        // Dark faceted flint stone
        canvas.drawOval(cx - 3.0f * u, cy - 2.4f * u, cx + 1.2f * u, cy + 1.6f * u, flintStonePaint)
        canvas.drawOval(cx - 3.0f * u, cy - 2.4f * u, cx + 1.2f * u, cy + 1.6f * u, mat.inkInnerPaint)

        // Metallic steel striker
        mat.configureLinear(mat.chromePaint, cx, cy - 3.2f * u, cx, cy + 1.2f * u)
        canvas.drawRoundRect(cx + 0.8f * u, cy - 3.2f * u, cx + 4.4f * u, cy + 0.6f * u, 1.1f * u, 1.1f * u, mat.chromePaint)
        canvas.drawRoundRect(cx + 0.8f * u, cy - 3.2f * u, cx + 4.4f * u, cy + 0.6f * u, 1.1f * u, 1.1f * u, mat.inkInnerPaint)
    }

    private fun drawCampChair(
        canvas: Canvas,
        cx: Float,
        baseY: Float,
        facingDir: Int,
        openFactor: Float,
        frontLayerOnly: Boolean,
        u: Float
    ) {
        val mat = rig.materials
        chairFramePaint.strokeWidth = (2.1f * u).coerceAtLeast(1.6f)
        val open = openFactor.coerceIn(0f, 1f)
        val halfSpan = (3.4f + 7.6f * open) * u
        val seatY = baseY - (10.5f - open * 1.2f) * u
        val backTopX = cx - facingDir * (halfSpan + 3.2f * open * u)
        val backTopY = seatY - (13.8f * u)

        canvas.save()
        if (!frontLayerOnly) {
            if (open > 0.25f) {
                mat.drawSoftShadow(canvas, cx, baseY + 0.4f * u, halfSpan + 3.5f * u, 2.8f * u, 0.85f * open)
            }
            // Far X-frame legs
            canvas.drawLine(cx - halfSpan * 0.8f, baseY - 0.5f * u, cx + halfSpan * 0.7f, seatY, chairFramePaint)
            canvas.drawLine(cx + halfSpan * 0.8f, baseY - 0.5f * u, cx - halfSpan * 0.7f, seatY, chairFramePaint)

            // Backrest poles & reclining olive-green canvas sling
            canvas.drawLine(cx - facingDir * halfSpan * 0.75f, seatY, backTopX, backTopY, chairFramePaint)
            if (open > 0.2f) {
                chairCanvasPath.reset()
                chairCanvasPath.moveTo(backTopX, backTopY)
                chairCanvasPath.lineTo(backTopX + facingDir * (2.8f * u), backTopY - 0.8f * u)
                chairCanvasPath.lineTo(cx - facingDir * halfSpan * 0.65f, seatY)
                chairCanvasPath.lineTo(cx + facingDir * halfSpan * 0.90f, seatY + 0.5f * u)
                chairCanvasPath.lineTo(cx + facingDir * halfSpan * 0.72f, seatY + 2.8f * u)
                chairCanvasPath.lineTo(cx - facingDir * halfSpan * 0.85f, seatY + 2.0f * u)
                chairCanvasPath.close()
                canvas.drawPath(chairCanvasPath, chairCanvasPaint)
                canvas.drawPath(chairCanvasPath, mat.inkOuterPaint)
            } else {
                // Folded canvas bundle
                canvas.drawRoundRect(cx - 3.6f * u, backTopY, cx + 3.6f * u, baseY - 1.5f * u, 1.8f * u, 1.8f * u, chairCanvasShadePaint)
                canvas.drawRoundRect(cx - 3.6f * u, backTopY, cx + 3.6f * u, baseY - 1.5f * u, 1.8f * u, 1.8f * u, mat.inkOuterPaint)
            }
        } else if (open > 0.25f) {
            // Near X-frame legs & near canvas armrest (in front of seated Ace)
            canvas.drawLine(cx - halfSpan * 0.9f, baseY, cx + halfSpan * 0.85f, seatY + 0.8f * u, chairFramePaint)
            canvas.drawLine(cx + halfSpan * 0.9f, baseY, cx - halfSpan * 0.85f, seatY + 0.8f * u, chairFramePaint)
            canvas.drawLine(cx + facingDir * halfSpan * 0.85f, seatY + 0.8f * u, cx + facingDir * halfSpan * 0.75f, seatY - 5.2f * u, chairFramePaint)

            val armY = seatY - 5.8f * u
            val armBackX = backTopX + (cx - facingDir * halfSpan * 0.75f - backTopX) * 0.56f
            val armFrontX = cx + facingDir * (halfSpan * 0.86f)
            val leftA = min(armBackX, armFrontX)
            val rightA = max(armBackX, armFrontX)
            canvas.drawRoundRect(leftA, armY - 1.4f * u, rightA, armY + 1.4f * u, 1.2f * u, 1.2f * u, chairArmPaint)
            canvas.drawRoundRect(leftA, armY - 1.4f * u, rightA, armY + 1.4f * u, 1.2f * u, 1.2f * u, mat.inkInnerPaint)
        }
        canvas.restore()
    }

    private fun drawFirePitAndFlames(canvas: Canvas, u: Float) {
        val mat = rig.materials
        if (pileStickCount <= 0 && !holdingFlint) return

        // Ground shadow & pulsing radial amber firelight halo
        mat.drawSoftShadow(canvas, fireX, floorY + 0.4f * u, 16f * u, 3.2f * u, 0.9f)
        if (flameIntensity > 0.03f || emberGlow > 0.05f) {
            val haloStrength = max(flameIntensity, emberGlow * 0.45f)
            val pulse = 1f + sin(totalElapsedSec * 10.5f) * 0.08f
            mat.drawRadialGlow(
                canvas = canvas,
                cx = fireX,
                cy = floorY - 12f * u,
                radiusX = 36f * u * haloStrength * pulse,
                radiusY = 27f * u * haloStrength * pulse,
                paint = mat.fireGlowPaint,
                alpha = (haloStrength * 215f).toInt()
            )
        }

        // Interpolate stick color from fresh wood (#734826) to dark charred wood (#2B211B)
        val cR = (115f - fireCharred * 72f).toInt().coerceIn(0, 255)
        val cG = (72f - fireCharred * 39f).toInt().coerceIn(0, 255)
        val cB = (38f - fireCharred * 11f).toInt().coerceIn(0, 255)
        barkFreshPaint.color = Color.rgb(cR, cG, cB)

        // Draw accumulated stick pile
        canvas.save()
        canvas.translate(fireX, floorY - 3.0f * u)
        for (i in 0 until pileStickCount) {
            val ang = when (i) {
                0 -> -18f
                1 -> 18f
                2 -> -6f
                else -> 8f
            }
            val dy = -i * 0.7f * u
            canvas.save()
            canvas.translate(0f, dy)
            canvas.rotate(ang)
            canvas.drawRoundRect(-10.5f * u, -2.2f * u, 10.5f * u, 2.2f * u, 1.8f * u, 1.8f * u, barkFreshPaint)
            canvas.drawRoundRect(-10.5f * u, -2.2f * u, 10.5f * u, 2.2f * u, 1.8f * u, 1.8f * u, mat.inkOuterPaint)
            canvas.restore()
        }

        // River stones placed around base once fire is built
        if (pileStickCount >= 3) {
            for (s in -2..2) {
                val sx = s * 4.5f * u
                val sy = abs(s) * -0.3f * u
                canvas.drawOval(sx - 3.0f * u, sy + 0.2f * u, sx + 3.0f * u, sy + 3.6f * u, stoneBasePaint)
                canvas.drawOval(sx - 1.9f * u, sy + 0.6f * u, sx + 1.1f * u, sy + 1.9f * u, stoneHighlightPaint)
                canvas.drawOval(sx - 3.0f * u, sy + 0.2f * u, sx + 3.0f * u, sy + 3.6f * u, mat.inkOuterPaint)
            }
        }

        // Glowing ember coals at base of sticks
        if (emberGlow > 0.04f) {
            emberCoalPaint.alpha = (emberGlow * 230f).toInt().coerceIn(0, 255)
            canvas.drawOval(-6.0f * u, -2.2f * u, 6.0f * u, 1.4f * u, emberCoalPaint)
        }
        canvas.restore()

        // Flint sparks shower!
        if (flintSparkAlpha > 0.05f) {
            sparkGoldPaint.strokeWidth = (1.8f * u).coerceAtLeast(1.4f)
            sparkWhitePaint.strokeWidth = (1.3f * u).coerceAtLeast(1.0f)
            sparkGoldPaint.alpha = (flintSparkAlpha * 255f).toInt().coerceIn(0, 255)
            sparkWhitePaint.alpha = (flintSparkAlpha * 255f).toInt().coerceIn(0, 255)
            val burstY = floorY - 6.5f * u
            for (k in 0..5) {
                val ang = -2.6f + k * 0.45f
                val r1 = (2.5f + (1f - flintSparkAlpha) * 4f) * u
                val r2 = (7.5f + (1f - flintSparkAlpha) * 11f) * u
                canvas.drawLine(
                    fireX + cos(ang) * r1, burstY + sin(ang) * r1,
                    fireX + cos(ang) * r2, burstY + sin(ang) * r2,
                    if (k % 2 == 0) sparkWhitePaint else sparkGoldPaint
                )
            }
        }

        // 3-Layer flickering flames
        if (flameIntensity > 0.04f) {
            val s = flameIntensity
            val t = totalElapsedSec
            val mainSway = sin(t * 9.5f) * 2.8f * u * s
            val sideSway = cos(t * 12.2f) * 1.8f * u * s
            val hMain = (22.0f + sin(t * 14.5f) * 3.4f) * u * s

            flameOuterPath.reset()
            flameOuterPath.moveTo(fireX - 9.8f * u * s, floorY - 3.6f * u)
            flameOuterPath.cubicTo(
                fireX - 12.0f * u * s, floorY - hMain * 0.45f,
                fireX - 7.5f * u * s + sideSway, floorY - hMain * 0.82f,
                fireX - 4.2f * u * s, floorY - hMain * 0.58f
            )
            flameOuterPath.cubicTo(
                fireX - 3.5f * u * s, floorY - hMain * 0.88f,
                fireX + mainSway, floorY - 4.2f * u - hMain,
                fireX + 3.8f * u * s, floorY - hMain * 0.62f
            )
            flameOuterPath.cubicTo(
                fireX + 7.2f * u * s - sideSway, floorY - hMain * 0.80f,
                fireX + 11.8f * u * s, floorY - hMain * 0.42f,
                fireX + 9.6f * u * s, floorY - 3.6f * u
            )
            flameOuterPath.close()
            canvas.drawPath(flameOuterPath, flameRedOrangePaint)
            canvas.drawPath(flameOuterPath, mat.inkOuterPaint)

            flameMidPath.reset()
            flameMidPath.moveTo(fireX - 6.6f * u * s, floorY - 3.6f * u)
            flameMidPath.quadTo(
                fireX - 7.2f * u * s, floorY - hMain * 0.52f,
                fireX + mainSway * 0.7f, floorY - 3.8f * u - hMain * 0.78f
            )
            flameMidPath.quadTo(
                fireX + 7.2f * u * s, floorY - hMain * 0.52f,
                fireX + 6.6f * u * s, floorY - 3.6f * u
            )
            flameMidPath.close()
            canvas.drawPath(flameMidPath, flameTangerinePaint)

            flameCorePath.reset()
            flameCorePath.moveTo(fireX - 3.8f * u * s, floorY - 3.6f * u)
            flameCorePath.quadTo(
                fireX - 4.0f * u * s, floorY - hMain * 0.36f,
                fireX + mainSway * 0.4f, floorY - 3.6f * u - hMain * 0.50f
            )
            flameCorePath.quadTo(
                fireX + 4.0f * u * s, floorY - hMain * 0.36f,
                fireX + 3.8f * u * s, floorY - 3.6f * u
            )
            flameCorePath.close()
            canvas.drawPath(flameCorePath, flameGoldCorePaint)
            canvas.drawOval(fireX - 2.2f * u * s, floorY - 9.0f * u * s, fireX + 2.2f * u * s, floorY - 3.8f * u, flameWhiteHotPaint)

            // Haloed drifting embers
            for (e in 0..3) {
                val cycle = ((t * 1.15f + e * 0.25f) % 1f)
                val ex = fireX + sin(t * 5.2f + e * 1.9f) * 6.2f * u
                val ey = floorY - 11f * u - cycle * 30f * u * s
                val er = (1.6f * (1f - cycle)).coerceAtLeast(0.45f) * u * s
                mat.drawRadialGlow(canvas, ex, ey, er * 2.4f, er * 2.4f, mat.fireGlowPaint, (140f * (1f - cycle) * s).toInt())
                canvas.drawCircle(ex, ey, er, flameGoldCorePaint)
            }
        }

        // Wispy smoke curls rising from kindling or burned-out coals
        if (smokeIntensity > 0.04f) {
            smokeWispPaint.strokeWidth = (1.8f * u).coerceAtLeast(1.4f)
            smokeWispPaint.alpha = (smokeIntensity * 145f).toInt().coerceIn(0, 180)
            for (wIdx in 0..1) {
                val phaseOffset = (totalElapsedSec * 0.55f + wIdx * 0.5f) % 1f
                val baseY = floorY - 7f * u - phaseOffset * 26f * u
                val sx = fireX + (wIdx - 0.5f) * 5f * u + sin(totalElapsedSec * 2.6f + wIdx * 2f) * 3.5f * u
                smokePath.reset()
                smokePath.moveTo(sx, baseY)
                smokePath.quadTo(sx - 4f * u, baseY - 6f * u, sx + 2.5f * u, baseY - 12f * u)
                canvas.drawPath(smokePath, smokeWispPaint)
            }
        }

        // Marshmallow skewer during Phase 3
        if (roastingMarshmallow) {
            val mr = (255f - marshmallowToastRatio * 33f).toInt().coerceIn(0, 255)
            val mg = (253f - marshmallowToastRatio * 95f).toInt().coerceIn(0, 255)
            val mb = (247f - marshmallowToastRatio * 175f).toInt().coerceIn(0, 255)
            marshmallowPaint.color = Color.rgb(mr, mg, mb)

            val handX = aceX + aceFacing * (6.2f * u)
            val handY = aceY - 16.5f * u
            val fireTipX = fireX - aceFacing * (6.2f * u)
            val fireTipY = floorY - 15.8f * u + sin(totalElapsedSec * 4.2f) * 1.0f * u
            val mouthTipX = aceX + aceFacing * (10.5f * u)
            val mouthTipY = aceY - 26.5f * u

            val tipX = fireTipX + (mouthTipX - fireTipX) * marshmallowPullFactor
            val tipY = fireTipY + (mouthTipY - fireTipY) * marshmallowPullFactor

            canvas.drawLine(handX, handY, tipX, tipY, mat.inkOuterPaint)
            canvas.drawRoundRect(tipX - 2.8f * u, tipY - 3.4f * u, tipX + 2.8f * u, tipY + 2.0f * u, 1.6f * u, 1.6f * u, marshmallowPaint)
            canvas.drawRoundRect(tipX - 2.8f * u, tipY - 3.4f * u, tipX + 2.8f * u, tipY + 2.0f * u, 1.6f * u, 1.6f * u, mat.inkOuterPaint)
        }
    }

    private fun drawSnoreZs(canvas: Canvas, u: Float) {
        for (i in 0 until MAX_SNORE_ZS) {
            val age = zAge[i]
            if (age >= 0f) {
                val t = (age / Z_LIFETIME_SEC).coerceIn(0f, 1f)
                val fade = when {
                    t < 0.18f -> t / 0.18f
                    t > 0.72f -> (1f - t) / 0.28f
                    else -> 1f
                }.coerceIn(0f, 1f)

                val size = (3.0f + t * 2.4f) * u
                val cx = zX[i]
                val cy = zY[i]

                zPath.reset()
                zPath.moveTo(cx - size * 0.75f, cy - size)
                zPath.lineTo(cx + size * 0.75f, cy - size)
                zPath.lineTo(cx - size * 0.75f, cy + size)
                zPath.lineTo(cx + size * 0.75f, cy + size)

                zOutlineStrokePaint.strokeWidth = (3.4f * u).coerceAtLeast(2.4f)
                zFillStrokePaint.strokeWidth = (1.8f * u).coerceAtLeast(1.3f)
                zOutlineStrokePaint.alpha = (fade * 240f).toInt().coerceIn(0, 255)
                zFillStrokePaint.alpha = (fade * 255f).toInt().coerceIn(0, 255)

                canvas.drawPath(zPath, zOutlineStrokePaint)
                canvas.drawPath(zPath, zFillStrokePaint)
            }
        }
    }

    private fun computeAceOffsetY(u: Float): Float {
        return when {
            isWalking && !aceSeated -> -abs(sin(walkCycleRad)) * 2.2f * u
            aceInChair -> 0f
            aceSeated -> -1.2f * u
            else -> sin(totalElapsedSec * 2.6f) * 0.5f * u
        }
    }

    private fun moveAceToward(targetX: Float, speedPx: Float, dt: Float): Boolean {
        val dx = targetX - aceX
        if (abs(dx) <= speedPx * dt + 2f) {
            aceX = targetX
            isWalking = false
            return true
        }
        aceFacing = if (dx >= 0f) 1 else -1
        aceX += aceFacing * speedPx * dt
        isWalking = true
        return false
    }

    private fun recomputeAnchors(metrics: ScreenMetrics, d: Float, u: Float) {
        val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
        floorY = metrics.floorY
        fireX = if (fireDir > 0) w * 0.54f else w * 0.46f
        groundSeatX = fireX - fireDir * (23f * u)
        chairX = fireX - fireDir * (26f * u)
    }

    private fun advancePhase(next: CampPhase) {
        phase = next
        phaseElapsedSec = 0f
    }

    companion object {
        private const val STICK_COUNT = 4
        private const val MAX_SNORE_ZS = 8
        private const val Z_LIFETIME_SEC = 2.6f
    }
}
