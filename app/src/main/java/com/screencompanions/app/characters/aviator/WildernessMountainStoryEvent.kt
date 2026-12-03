package com.screencompanions.app.characters.aviator

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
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
 * Long-Form Wilderness Explorer Meadow, Side-Scrolling Hike & Left-Edge Mountain Climb Story (~140s):
 * Grass & colorful wildflowers grow along the screen bottom -> Explorer Ace approaches from the distance
 * to full size -> pitches tent & naps -> brews & enjoys realistic-campfire coffee -> packs up -> equips
 * hiking poles and hikes toward the left while grass & wildflowers scroll smoothly to the right -> narrow
 * rocky mountain cliff emerges from the left edge (never covering home icons) -> Ace climbs up with safety
 * rope (affected by phone movement with rope catch & recovery) -> climbs over summit & off-screen ->
 * mountain slides off left & meadow grass sinks cleanly away!
 */
class WildernessMountainStoryEvent(
    private val rig: AceCartoonRig
) : SpecialEventController {

    private enum class Phase {
        GROW_MEADOW,
        APPROACH_FROM_DISTANCE,
        PITCH_AND_NAP,
        CAMPFIRE_AND_COFFEE,
        PACK_AND_HIKE_LEFT,
        MOUNTAIN_CLIMB,
        SUMMIT_EXIT,
        RETRACT_SCENERY
    }

    private enum class ClimbState {
        NORMAL,
        CLINGING,
        FALLING_TO_ROPE,
        RECOVERING_UP_ROPE
    }

    override var reEntrySide: Int = -1
        private set

    private val scarf = ScarfPhysics(nodeCount = 7)
    private val pose = AcePose3D()
    private val realisticFire = RealisticFireRenderer()

    private val bodyYawSpring = SpringScalar(0f)
    private val headYawSpring = SpringScalar(0f)
    private val headPitchSpring = SpringScalar(0f)
    private val headRollSpring = SpringScalar(0f)
    private val torsoLeanSpring = SpringScalar(0f)

    private var phase: Phase = Phase.GROW_MEADOW
    private var phaseElapsedSec: Float = 0f
    private var totalElapsedSec: Float = 0f
    private var activeScale: Float = 1f

    // Meadow, camp & left-edge mountain geometry
    private var floorY: Float = 2100f
    private var summitTopY: Float = 260f
    private var meadowGrow: Float = 0f
    private var flowerGrow: Float = 0f
    private var scrollOffsetPx: Float = 0f
    private var mountainReveal: Float = 0f // 0..1 protrusion from left edge

    private var campX: Float = 360f
    private var chairX: Float = 430f
    private var tableX: Float = 475f
    private var fireX: Float = 540f

    // Ace state
    private var aceX: Float = 540f
    private var aceY: Float = 2100f
    private var aceDepthScale: Float = 1f
    private var aceFacing: Int = -1
    private var aceSeated: Boolean = false
    private var aceHidden: Boolean = false
    private var isWalking: Boolean = false
    private var isClimbing: Boolean = false
    private var walkCycleRad: Float = 0f
    private var holdingHikingPoles: Boolean = false
    private var holdingCoffeeMug: Boolean = false
    private var frontArmAngleDeg: Float = 10f
    private var farArmAngleDeg: Float = 12f
    private var headPitchTargetDeg: Float = 0f
    private var headRollTargetDeg: Float = 0f
    private var torsoLeanTargetDeg: Float = 0f
    private var expression: AceExpression = AceExpression.CHEERFUL

    private var blinkTimerSec: Float = 2.4f
    private var blinkPulseSec: Float = -1f
    private var currentBlink: Float = 0f

    // Tent & camp coffee state
    private var tentDeploy: Float = 0f
    private var tentWarmGlow: Float = 0f
    private var gearDeploy: Float = 0f
    private var fireIntensity: Float = 0f
    private var emberGlow: Float = 0f
    private var smokeIntensity: Float = 0f
    private var potOverFireFrac: Float = 0f
    private var potPourFrac: Float = 0f
    private var mugOnTable: Boolean = false
    private var coffeeSteamFrac: Float = 0f

    // Mountain climb & phone motion safety rope state
    private var climbProgress: Float = 0f
    private var anchorClimbFrac: Float = 0.10f
    private var climbState: ClimbState = ClimbState.NORMAL
    private var climbStateTimerSec: Float = 0f
    private var fallOffsetDp: Float = 0f
    private var fallVyDp: Float = 0f
    private var ropeCaughtOnce: Boolean = false

    // Sleeping Zs
    private val zX = FloatArray(MAX_ZS)
    private val zY = FloatArray(MAX_ZS)
    private val zAge = FloatArray(MAX_ZS) { -1f }
    private var zSpawnTimer: Float = 0f
    private var nextZIdx: Int = 0

    // Pre-allocated paths & paints (zero draw alloc)
    private val shaderMatrix = Matrix()
    private val grassPath = Path()
    private val mountainPath = Path()
    private val tentPath = Path()
    private val ropePath = Path()
    private val zPath = Path()

    private val grassBackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#2D6A4F")
    }
    private val grassFrontPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#40916C")
    }
    private val grassStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#52B788")
    }
    private val flowerStemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#2D6A4F")
    }
    private val flowerPetalColors = intArrayOf(
        Color.parseColor("#FFFFFF"),
        Color.parseColor("#FFD166"),
        Color.parseColor("#EF476F"),
        Color.parseColor("#B388EB")
    )
    private val flowerPetalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val flowerCenterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F59E0B")
    }
    private val rockGradientShader = LinearGradient(
        0f, 0f, 1f, 0f,
        intArrayOf(
            Color.parseColor("#4A443F"),
            Color.parseColor("#6D655E"),
            Color.parseColor("#8C8278")
        ),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP
    )
    private val mountainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = rockGradientShader
    }
    private val tentGreenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#2A9D8F")
    }
    private val tentDoorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#1D6F65")
    }
    private val tentWarmGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(215, 255, 224, 132)
    }
    private val campChairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#3B5249")
    }
    private val tableOakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#B67B47")
    }
    private val kettlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#334155")
    }
    private val polePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#475569")
    }
    private val ropePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#E9C46A")
    }
    private val mugPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFFDF7")
    }
    private val zStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#FFFBEB")
    }
    private val localInkOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1F1815")
    }
    private val localInkDetail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1F1815")
    }

    fun reset() {
        CompanionRuntimeBus.setMotionSensorDemand("mountain_climb", false)
        scarf.reset()
        realisticFire.reset()
        meadowGrow = 0f
        flowerGrow = 0f
        scrollOffsetPx = 0f
        mountainReveal = 0f
        tentDeploy = 0f
        tentWarmGlow = 0f
        gearDeploy = 0f
        fireIntensity = 0f
        emberGlow = 0f
        smokeIntensity = 0f
        holdingHikingPoles = false
        holdingCoffeeMug = false
        mugOnTable = false
        climbState = ClimbState.NORMAL
        aceHidden = false
        for (i in 0 until MAX_ZS) zAge[i] = -1f
    }

    override fun start(
        exitSide: Int,
        metrics: ScreenMetrics,
        ledges: List<PlatformLedge>,
        scale: Float
    ) {
        reset()
        val d = metrics.density.coerceAtLeast(1f)
        val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
        activeScale = scale
        val u = d * scale
        recomputeAnchors(metrics, d, u)

        phase = Phase.GROW_MEADOW
        phaseElapsedSec = 0f
        totalElapsedSec = 0f
        reEntrySide = -1
        aceHidden = true
        aceSeated = false
        isWalking = false
        isClimbing = false
        climbProgress = 0f
        anchorClimbFrac = 0.10f
        ropeCaughtOnce = false

        bodyYawSpring.snap(0f)
        headYawSpring.snap(0f)
        headPitchSpring.snap(0f)
        headRollSpring.snap(0f)
        torsoLeanSpring.snap(0f)

        val _unused = exitSide
        val _unused2 = ledges
        scarf.snapToAnchor(w * 0.5f, floorY - 21f * u, -1, 4.4f * u)
    }

    override fun update(dt: Float, metrics: ScreenMetrics): Boolean {
        val d = metrics.density.coerceAtLeast(1f)
        activeScale = CompanionRuntimeBus.effectiveCharacterScale
        val u = d * activeScale
        recomputeAnchors(metrics, d, u)

        phaseElapsedSec += dt
        totalElapsedSec += dt
        isWalking = false
        isClimbing = false
        holdingHikingPoles = false
        holdingCoffeeMug = false
        headPitchTargetDeg = 0f
        headRollTargetDeg = 0f
        torsoLeanTargetDeg = 0f

        blinkTimerSec -= dt
        if (blinkTimerSec <= 0f) {
            blinkTimerSec = 3.1f + (totalElapsedSec % 2.0f)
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

        realisticFire.update(dt, max(fireIntensity, emberGlow * 0.45f))
        updateZs(dt, d)

        when (phase) {
            Phase.GROW_MEADOW -> {
                val p = (phaseElapsedSec / 9.5f).coerceIn(0f, 1f)
                meadowGrow = (p * 1.25f).coerceIn(0f, 1f)
                flowerGrow = ((p - 0.32f) / 0.68f).coerceIn(0f, 1f)
                aceHidden = true
                if (p >= 1f) {
                    val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
                    aceHidden = false
                    aceDepthScale = 0.24f
                    aceX = w * 0.52f
                    aceY = floorY - 46f * d
                    aceFacing = 0
                    scarf.snapToAnchor(aceX, aceY - 21f * u * aceDepthScale, -1, 4.4f * u * aceDepthScale)
                    advancePhase(Phase.APPROACH_FROM_DISTANCE)
                }
            }

            Phase.APPROACH_FROM_DISTANCE -> {
                val p = (phaseElapsedSec / 8.5f).coerceIn(0f, 1f)
                val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
                aceHidden = false
                aceDepthScale = 0.24f + 0.76f * (p * (0.4f + 0.6f * p))
                aceX = w * 0.52f + sin(p * Math.PI.toFloat() * 1.5f) * 14f * d
                aceY = floorY - 46f * d * (1f - p)
                isWalking = p < 0.98f
                aceFacing = 0
                frontArmAngleDeg = -sin(walkCycleRad) * 20f
                farArmAngleDeg = sin(walkCycleRad) * 20f
                expression = AceExpression.CHEERFUL
                if (p >= 1f) {
                    aceDepthScale = 1f
                    aceY = floorY
                    advancePhase(Phase.PITCH_AND_NAP)
                }
            }

            Phase.PITCH_AND_NAP -> {
                val t = phaseElapsedSec
                when {
                    t < 5.5f -> {
                        val arrived = moveAceToward(campX - 18f * u, speedPx = 48f * d, dt = dt)
                        frontArmAngleDeg = if (arrived) -74f + sin(t * 14f) * 18f else -sin(walkCycleRad) * 22f
                        tentDeploy = ((t - 1.5f) / 3.8f).coerceIn(0f, 1f)
                        expression = if (arrived) AceExpression.TINKER_SQUINT else AceExpression.CHEERFUL
                    }
                    t < 12.2f -> {
                        tentDeploy = 1f
                        aceHidden = true
                        tentWarmGlow = 0.65f + sin(t * 3f) * 0.16f
                        if (t < 11.0f) {
                            zSpawnTimer += dt
                            if (zSpawnTimer >= 0.9f) {
                                zSpawnTimer = 0f
                                zX[nextZIdx] = campX
                                zY[nextZIdx] = floorY - 26f * u
                                zAge[nextZIdx] = 0f
                                nextZIdx = (nextZIdx + 1) % MAX_ZS
                            }
                        }
                    }
                    else -> {
                        tentWarmGlow = 0f
                        aceHidden = false
                        aceX = chairX
                        aceY = floorY
                        aceFacing = 1
                        advancePhase(Phase.CAMPFIRE_AND_COFFEE)
                    }
                }
            }

            Phase.CAMPFIRE_AND_COFFEE -> {
                val t = phaseElapsedSec
                gearDeploy = (t / 1.8f).coerceIn(0f, 1f)
                aceX = chairX
                aceFacing = 1
                when {
                    t < 4.5f -> {
                        val b = (t / 2.2f).coerceIn(0f, 1f)
                        fireIntensity = b
                        emberGlow = b
                        smokeIntensity = 0.25f
                        potOverFireFrac = 1f
                        aceSeated = false
                        frontArmAngleDeg = -76f
                        expression = AceExpression.CHEERFUL
                    }
                    t < 11.5f -> {
                        fireIntensity = 1f
                        emberGlow = 1f
                        potOverFireFrac = 1f
                        coffeeSteamFrac = ((t - 5.5f) / 4.0f).coerceIn(0f, 1f)
                        frontArmAngleDeg = -58f
                        expression = AceExpression.BIG_GRIN
                    }
                    t < 15.0f -> {
                        potOverFireFrac = 1f - ((t - 11.5f) / 1.5f).coerceIn(0f, 1f)
                        potPourFrac = sin((((t - 11.5f) / 3.0f).coerceIn(0f, 1f)) * Math.PI.toFloat())
                        mugOnTable = t >= 13.0f
                        frontArmAngleDeg = -84f
                        expression = AceExpression.BIG_GRIN
                    }
                    t < 24.5f -> {
                        val fade = ((t - 19.5f) / 5.0f).coerceIn(0f, 1f)
                        fireIntensity = (1f - fade).coerceIn(0f, 1f)
                        emberGlow = (1f - fade * 0.85f).coerceIn(0f, 1f)
                        smokeIntensity = fade * 0.65f
                        aceSeated = true
                        aceY = floorY - 8.0f * u
                        potOverFireFrac = 0f
                        potPourFrac = 0f
                        mugOnTable = false
                        holdingCoffeeMug = true
                        val sip = sin((t - 15.0f) * 2.2f) * 0.5f + 0.5f
                        frontArmAngleDeg = -64f - sip * 32f
                        headPitchTargetDeg = -sip * 8f
                        expression = AceExpression.CHEERFUL
                    }
                    t < 29.0f -> {
                        fireIntensity = 0f
                        emberGlow = 0f
                        smokeIntensity = 0.1f
                        aceSeated = false
                        aceY = floorY
                        val p = ((t - 24.5f) / 4.5f).coerceIn(0f, 1f)
                        gearDeploy = (1f - p * 1.4f).coerceIn(0f, 1f)
                        tentDeploy = (1f - p * 1.25f).coerceIn(0f, 1f)
                        frontArmAngleDeg = -72f + sin(t * 14f) * 18f
                        expression = AceExpression.TINKER_SQUINT
                    }
                    else -> {
                        gearDeploy = 0f
                        tentDeploy = 0f
                        smokeIntensity = 0f
                        advancePhase(Phase.PACK_AND_HIKE_LEFT)
                    }
                }
            }

            Phase.PACK_AND_HIKE_LEFT -> {
                val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
                val t = phaseElapsedSec
                holdingHikingPoles = true
                aceFacing = -1
                if (t < 13.5f) {
                    // Ace walks gently toward middle screen then hikes in place as grass & flowers scroll right!
                    val centerHoldX = w * 0.48f
                    if (abs(aceX - centerHoldX) > 4f * d) {
                        moveAceToward(centerHoldX, speedPx = 56f * d, dt = dt)
                    }
                    isWalking = true
                    scrollOffsetPx += 78f * d * dt
                    frontArmAngleDeg = -34f + sin(walkCycleRad) * 26f
                    farArmAngleDeg = -34f - sin(walkCycleRad) * 26f
                    expression = AceExpression.PROUD_PILOT

                    // Mountain cliff edge gradually slides out from the LEFT side of screen after t > 6.5s!
                    if (t > 6.5f) {
                        mountainReveal = ((t - 6.5f) / 6.5f).coerceIn(0f, 1f)
                    }
                } else if (t < 17.5f) {
                    mountainReveal = 1f
                    scrollOffsetPx += 56f * d * dt * (1f - ((t - 13.5f) / 4f))
                    val targetFootX = 34f * d
                    val arrived = moveAceToward(targetFootX, speedPx = 68f * d, dt = dt)
                    frontArmAngleDeg = -34f + sin(walkCycleRad) * 26f
                    farArmAngleDeg = -34f - sin(walkCycleRad) * 26f
                    if (arrived) {
                        holdingHikingPoles = false
                        CompanionRuntimeBus.setMotionSensorDemand("mountain_climb", true)
                        advancePhase(Phase.MOUNTAIN_CLIMB)
                    }
                } else {
                    mountainReveal = 1f
                    aceX = 34f * d
                    holdingHikingPoles = false
                    CompanionRuntimeBus.setMotionSensorDemand("mountain_climb", true)
                    advancePhase(Phase.MOUNTAIN_CLIMB)
                }
            }

            Phase.MOUNTAIN_CLIMB -> {
                updateMountainClimb(dt, d, u)
            }

            Phase.SUMMIT_EXIT -> {
                val p = (phaseElapsedSec / 4.2f).coerceIn(0f, 1f)
                isClimbing = true
                aceY = summitTopY - p * 28f * u
                aceX = 34f * d - p * 56f * u
                if (aceX < -32f * u || p >= 1f) {
                    aceHidden = true
                    CompanionRuntimeBus.setMotionSensorDemand("mountain_climb", false)
                    advancePhase(Phase.RETRACT_SCENERY)
                }
            }

            Phase.RETRACT_SCENERY -> {
                aceHidden = true
                val p = (phaseElapsedSec / 8.0f).coerceIn(0f, 1f)
                mountainReveal = (1f - p * 1.4f).coerceIn(0f, 1f)
                val sink = (1f - ((p - 0.15f) / 0.85f).coerceIn(0f, 1f))
                meadowGrow = sink
                flowerGrow = sink
                if (p >= 1f) {
                    return false
                }
            }
        }

        if (isWalking || isClimbing) {
            walkCycleRad = (walkCycleRad + dt * 11.8f) % (Math.PI.toFloat() * 2f)
        }

        if (!aceHidden) {
            val faceSign = if (aceFacing == 0) 0f else if (aceFacing > 0) 1f else -1f
            val targetBodyYaw = when {
                isClimbing -> faceSign * 124f
                aceFacing == 0 -> sin(walkCycleRad) * 6f
                isWalking -> faceSign * (74f + sin(walkCycleRad) * 6f)
                aceSeated -> faceSign * 56f
                else -> faceSign * 66f
            }
            val targetHeadYaw = when {
                isClimbing -> faceSign * 92f
                aceFacing == 0 -> sin(totalElapsedSec * 0.9f) * 14f
                aceSeated -> faceSign * 44f
                else -> faceSign * 56f
            }

            val bodyYaw = bodyYawSpring.stepAngleDeg(targetBodyYaw, dt, omega = 8.2f, damping = 0.93f)
            val headYaw = headYawSpring.stepAngleDeg(targetHeadYaw, dt, omega = 9.5f, damping = 0.91f)
            val headPitch = headPitchSpring.step(headPitchTargetDeg, dt, omega = 10f, damping = 0.9f)
            val headRoll = headRollSpring.step(headRollTargetDeg, dt, omega = 10f, damping = 0.9f)
            val torsoLean = torsoLeanSpring.step(torsoLeanTargetDeg, dt, omega = 8.5f, damping = 0.88f)

            pose.outfit = AceOutfit.WILDERNESS_EXPLORER
            pose.bodyYawDeg = bodyYaw
            pose.headYawDeg = headYaw
            pose.headPitchDeg = headPitch
            pose.headRollDeg = headRoll
            pose.headNeckTiltDeg = 0f
            pose.torsoLeanDeg = torsoLean
            pose.squashX = 1f
            pose.squashY = 1f
            pose.isSeated = aceSeated
            pose.isAirborne = climbState == ClimbState.FALLING_TO_ROPE
            pose.strideFraction = when {
                isClimbing -> sin(walkCycleRad) * 0.78f
                isWalking -> sin(walkCycleRad) * 0.94f
                else -> 0f
            }
            pose.backFootLiftDp = when {
                isClimbing -> (-cos(walkCycleRad)).coerceAtLeast(0f) * 3.0f
                isWalking -> (-cos(walkCycleRad)).coerceAtLeast(0f) * 2.2f
                else -> 0f
            }
            pose.frontFootLiftDp = when {
                isClimbing -> (cos(walkCycleRad)).coerceAtLeast(0f) * 3.0f
                isWalking -> (cos(walkCycleRad)).coerceAtLeast(0f) * 2.2f
                else -> 0f
            }
            pose.tailWagDeg = -22f + sin(totalElapsedSec * 7f) * 14f
            pose.earSwingDeg = if (isWalking || isClimbing) 14f + sin(walkCycleRad) * 10f else 7f
            pose.blinkAmount = currentBlink
            pose.expression = expression
            pose.wearReadingGlasses = false
            pose.gogglesOverEyes = false
            pose.warmLightStrength = if (phase == Phase.CAMPFIRE_AND_COFFEE) (fireIntensity * 0.65f) else 0f
            pose.warmLightDirX = if (fireX >= aceX) 1f else -1f

            if (isClimbing && climbState == ClimbState.NORMAL) {
                pose.farArm.set(-116f - cos(walkCycleRad) * 26f, 22f, 9.4f, true)
                pose.nearArm.set(-116f + cos(walkCycleRad) * 26f, 22f, 9.6f, true)
            } else {
                pose.farArm.set(farArmAngleDeg, 16f, 8.6f, true)
                pose.nearArm.set(frontArmAngleDeg, 18f, 9.2f, true)
            }

            val effU = u * aceDepthScale
            val sinBodyY = sin(Rig3DMath.degToRad(bodyYaw))
            val cosBodyY = cos(Rig3DMath.degToRad(bodyYaw))
            scarf.update(
                dt = dt,
                anchorX = aceX - sinBodyY * 2.2f * effU,
                anchorY = aceY - 20.6f * effU + computeBobY(effU),
                trailingDir = if (sinBodyY >= 0f) -1 else 1,
                density = d,
                scale = activeScale * aceDepthScale,
                windStrengthDpPerSec = if (climbState == ClimbState.FALLING_TO_ROPE) 92f else 34f,
                segmentLengthDp = 4.4f,
                trailingZ = -cosBodyY
            )
        }

        return true
    }

    private fun updateMountainClimb(dt: Float, d: Float, u: Float) {
        val motion = CompanionRuntimeBus.motionTurbulenceIntensity
        val wallX = 34f * d
        val spanY = (floorY - summitTopY).coerceAtLeast(100f * d)
        aceFacing = -1
        climbStateTimerSec += dt

        when (climbState) {
            ClimbState.NORMAL -> {
                isClimbing = true
                climbProgress += dt * 0.036f
                if (climbProgress - anchorClimbFrac >= 0.22f && climbProgress < 0.88f) {
                    anchorClimbFrac = (climbProgress - 0.06f).coerceIn(0.05f, 0.85f)
                }
                aceX = wallX
                aceY = floorY - spanY * climbProgress.coerceIn(0f, 1f)
                expression = AceExpression.PROUD_PILOT

                if (motion > 0.56f && !ropeCaughtOnce) {
                    climbState = ClimbState.FALLING_TO_ROPE
                    climbStateTimerSec = 0f
                    fallOffsetDp = 0f
                    fallVyDp = 0f
                    ropeCaughtOnce = true
                } else if (motion > 0.24f) {
                    climbState = ClimbState.CLINGING
                    climbStateTimerSec = 0f
                }
                if (climbProgress >= 1f) {
                    climbProgress = 1f
                    advancePhase(Phase.SUMMIT_EXIT)
                }
            }

            ClimbState.CLINGING -> {
                isClimbing = false
                aceX = wallX + abs(sin(totalElapsedSec * 14f)) * 5f * u
                aceY = floorY - spanY * climbProgress.coerceIn(0f, 1f)
                frontArmAngleDeg = -138f
                farArmAngleDeg = -132f
                headRollTargetDeg = sin(totalElapsedSec * 15f) * 14f
                expression = AceExpression.TURBULENCE_WHOA
                if (motion > 0.56f) {
                    climbState = ClimbState.FALLING_TO_ROPE
                    climbStateTimerSec = 0f
                    fallOffsetDp = 0f
                    fallVyDp = 0f
                } else if (motion < 0.16f && climbStateTimerSec >= 1.2f) {
                    climbState = ClimbState.NORMAL
                    climbStateTimerSec = 0f
                }
            }

            ClimbState.FALLING_TO_ROPE -> {
                isClimbing = false
                val ropeSlackDp = 56f
                fallVyDp += 320f * dt
                fallOffsetDp += fallVyDp * dt
                val anchorY = floorY - spanY * anchorClimbFrac
                val maxDropPx = ropeSlackDp * d
                val baseStartY = floorY - spanY * climbProgress
                val curDropPx = (baseStartY - anchorY) + fallOffsetDp * d
                if (curDropPx >= maxDropPx) {
                    if (fallVyDp > 80f) {
                        CompanionRuntimeBus.triggerHapticThud(0.65f)
                    }
                    fallVyDp = 0f
                    val swingX = sin(climbStateTimerSec * 4.5f) * 12f * u
                    aceY = (anchorY + maxDropPx).coerceAtMost(floorY)
                    aceX = wallX + 16f * u + swingX
                    frontArmAngleDeg = -150f
                    farArmAngleDeg = -142f
                    expression = AceExpression.TURBULENCE_WHOA
                    if (climbStateTimerSec >= 2.2f && motion < 0.45f) {
                        climbState = ClimbState.RECOVERING_UP_ROPE
                        climbStateTimerSec = 0f
                    }
                } else {
                    aceY = (baseStartY + fallOffsetDp * d).coerceAtMost(floorY)
                    aceX = wallX + 10f * u
                    frontArmAngleDeg = -156f
                    farArmAngleDeg = -146f
                    expression = AceExpression.TURBULENCE_WHOA
                }
            }

            ClimbState.RECOVERING_UP_ROPE -> {
                isClimbing = true
                val anchorY = floorY - spanY * anchorClimbFrac
                val targetY = floorY - spanY * climbProgress
                val recP = (climbStateTimerSec / 2.6f).coerceIn(0f, 1f)
                val startDropY = (anchorY + 56f * d).coerceAtMost(floorY)
                aceY = startDropY + (targetY - startDropY) * recP
                aceX = wallX + (1f - recP) * 14f * u
                expression = AceExpression.TINKER_SQUINT
                if (recP >= 1f) {
                    climbState = ClimbState.NORMAL
                    climbStateTimerSec = 0f
                    ropeCaughtOnce = false
                }
            }
        }
    }

    private fun updateZs(dt: Float, d: Float) {
        for (i in 0 until MAX_ZS) {
            if (zAge[i] >= 0f) {
                zAge[i] += dt
                zY[i] -= 16f * d * dt
                zX[i] += sin(zAge[i] * 3f + i) * 5f * d * dt
                if (zAge[i] >= 2.2f) zAge[i] = -1f
            }
        }
    }

    override fun draw(canvas: Canvas, metrics: ScreenMetrics, scale: Float) {
        val d = metrics.density.coerceAtLeast(1f)
        val u = d * scale
        val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
        val mat = rig.materials
        mat.syncStrokeWidths(u)
        localInkOuter.strokeWidth = (1.52f * u).coerceAtLeast(1.35f)
        localInkDetail.strokeWidth = (0.94f * u).coerceAtLeast(0.85f)
        grassStrokePaint.strokeWidth = (1.6f * d).coerceAtLeast(1.2f)
        flowerStemPaint.strokeWidth = (1.5f * d).coerceAtLeast(1.1f)
        ropePaint.strokeWidth = (1.9f * u).coerceAtLeast(1.5f)
        polePaint.strokeWidth = (1.5f * u).coerceAtLeast(1.2f)

        // 1. Growing & Scrolling Grass Meadow + Wildflowers along Bottom
        if (meadowGrow > 0.02f) {
            drawScrollingMeadowAndFlowers(canvas, w, d)
        }

        // 2. Narrow Rugged Mountain Edge emerging from Left Side (stays narrow so icons remain clear!)
        if (mountainReveal > 0.02f) {
            drawLeftMountainCliff(canvas, d)
        }

        // 3. Tent, Chair, Table & Realistic Campfire
        if (tentDeploy > 0.03f) {
            drawWildernessTent(canvas, u)
        }
        if (gearDeploy > 0.03f) {
            drawCampTableAndChair(canvas, u)
        }
        if (fireIntensity > 0.02f || emberGlow > 0.03f || smokeIntensity > 0.02f) {
            realisticFire.drawFire(
                canvas = canvas,
                cx = fireX,
                baseY = floorY - 2.6f * u,
                u = u,
                flameIntensity = fireIntensity,
                emberGlow = emberGlow,
                smokeIntensity = smokeIntensity,
                clockSec = totalElapsedSec
            )
            if (potOverFireFrac > 0.02f) {
                drawKettle(canvas, fireX, floorY - 10.5f * u, 0f, u)
            }
        }

        // 4. Safety Climbing Rope on Mountain Cliff
        if (phase == Phase.MOUNTAIN_CLIMB || phase == Phase.SUMMIT_EXIT) {
            val spanY = (floorY - summitTopY).coerceAtLeast(100f * d)
            val anchorY = floorY - spanY * anchorClimbFrac
            val ax = 32f * d
            ropePath.reset()
            ropePath.moveTo(ax, floorY)
            ropePath.lineTo(ax, anchorY)
            ropePath.quadTo((ax + aceX) * 0.5f, max(anchorY, aceY - 12f * u) + 12f * u, aceX, aceY - 14f * u)
            canvas.drawPath(ropePath, ropePaint)
            canvas.drawCircle(ax, anchorY, 2.2f * u, mat.chromePaint)
        }

        // 5. Explorer Ace (with depth approach scaling & hiking poles)
        if (!aceHidden) {
            val effU = u * aceDepthScale
            if (aceY >= floorY - 8f * effU) {
                mat.drawSoftShadow(canvas, aceX, aceY + 0.4f * effU, 13f * effU, 3.0f * effU, 0.9f)
            }
            canvas.save()
            canvas.translate(aceX, aceY + computeBobY(effU))
            rig.drawBackAndTorso3D(canvas, pose, effU)
            canvas.restore()

            scarf.draw(canvas, density = d, scale = scale * aceDepthScale, baseHalfWidthDp = 2.8f)

            canvas.save()
            canvas.translate(aceX, aceY + computeBobY(effU))
            rig.drawCollarHeadAndFrontArm3D(canvas, pose, effU)
            if (holdingHikingPoles) {
                drawHikingPoles(canvas, effU)
            }
            if (holdingCoffeeMug) {
                canvas.drawRoundRect(aceFacing * 7f * effU - 1.8f * effU, -19.2f * effU, aceFacing * 7f * effU + 1.8f * effU, -15.8f * effU, 0.7f * effU, 0.7f * effU, mugPaint)
            }
            canvas.restore()
        }

        // 6. Sleeping Zs
        for (i in 0 until MAX_ZS) {
            val age = zAge[i]
            if (age >= 0f) {
                val t = (age / 2.2f).coerceIn(0f, 1f)
                val sz = (2.8f + t * 2.2f) * u
                zPath.reset()
                zPath.moveTo(zX[i] - sz * 0.7f, zY[i] - sz)
                zPath.lineTo(zX[i] + sz * 0.7f, zY[i] - sz)
                zPath.lineTo(zX[i] - sz * 0.7f, zY[i] + sz)
                zPath.lineTo(zX[i] + sz * 0.7f, zY[i] + sz)
                zStrokePaint.strokeWidth = (1.7f * u).coerceAtLeast(1.2f)
                zStrokePaint.alpha = ((1f - t) * 240f).toInt().coerceIn(0, 255)
                canvas.drawPath(zPath, zStrokePaint)
            }
        }
    }

    private fun drawScrollingMeadowAndFlowers(canvas: Canvas, w: Float, d: Float) {
        val gH = 14f * d * meadowGrow
        grassPath.reset()
        grassPath.moveTo(0f, floorY + 2f * d)
        val segStep = 14f * d
        val count = (w / segStep).toInt() + 3
        val wrapSpan = w + segStep * 2f
        val offset = ((scrollOffsetPx % segStep) + segStep) % segStep

        for (i in 0 until count) {
            val gx = i * segStep + offset - segStep
            val sway = sin(totalElapsedSec * 2.1f + (i * 0.7f)) * 2.2f * d
            grassPath.lineTo(gx - 3f * d, floorY - gH * 0.45f)
            grassPath.lineTo(gx + sway, floorY - gH * (0.85f + (i % 3) * 0.16f))
        }
        grassPath.lineTo(w + segStep, floorY + 2f * d)
        grassPath.close()
        canvas.drawPath(grassPath, grassBackPaint)

        // Brighter foreground grass blades & wildflowers moving cleanly right as Ace hikes left!
        val tileSpan = 48f * d
        val fTiles = (wrapSpan / tileSpan).toInt() + 2
        val baseIndexOffset = (scrollOffsetPx / tileSpan).toInt()
        val fracShift = scrollOffsetPx % tileSpan

        for (tIdx in -1 until fTiles) {
            val worldTileIdx = tIdx - baseIndexOffset
            val bx = tIdx * tileSpan + fracShift
            val seed = abs(worldTileIdx * 73 + 19)
            val sway = sin(totalElapsedSec * 2.5f + seed * 0.2f) * 2.5f * d

            // Clump of bright grass blades
            for (b in -1..1) {
                val blX = bx + b * 4.5f * d
                canvas.drawLine(blX, floorY, blX + sway + b * 2.5f * d, floorY - (10f + (seed % 5)) * d * meadowGrow, grassStrokePaint)
            }

            // Blooming colorful wildflower
            if (flowerGrow > 0.05f && (seed % 2 == 0)) {
                val fx = bx + 16f * d + (seed % 11) * d
                val fh = (12f + (seed % 6)) * d * flowerGrow
                val tipX = fx + sway * 1.1f
                val tipY = floorY - fh
                canvas.drawLine(fx, floorY, tipX, tipY, flowerStemPaint)
                flowerPetalPaint.color = flowerPetalColors[seed % flowerPetalColors.size]
                val pr = 2.6f * d * flowerGrow
                for (p in 0..4) {
                    val ang = p * (Math.PI.toFloat() * 2f / 5f) + 0.2f
                    canvas.drawCircle(tipX + cos(ang) * pr * 1.15f, tipY + sin(ang) * pr * 1.15f, pr * 0.72f, flowerPetalPaint)
                }
                canvas.drawCircle(tipX, tipY, pr * 0.68f, flowerCenterPaint)
            }
        }
        canvas.drawRect(0f, floorY - 3.5f * d * meadowGrow, w, floorY + 2f * d, grassFrontPaint)
    }

    private fun drawLeftMountainCliff(canvas: Canvas, d: Float) {
        val cliffW = 36f * d * mountainReveal
        mountainPath.reset()
        mountainPath.moveTo(0f, floorY + 2f * d)
        mountainPath.lineTo(0f, summitTopY)
        mountainPath.lineTo(cliffW * 0.85f, summitTopY + 8f * d)
        val ledges = 6
        for (i in 1..ledges) {
            val f = i.toFloat() / ledges.toFloat()
            val y = summitTopY + (floorY - summitTopY) * f
            val jag = if (i % 2 == 0) 1.05f else 0.78f
            mountainPath.lineTo(cliffW * jag, y)
        }
        mountainPath.close()

        shaderMatrix.reset()
        shaderMatrix.postScale(max(2f, cliffW), 1f)
        rockGradientShader.setLocalMatrix(shaderMatrix)
        canvas.drawPath(mountainPath, mountainPaint)
        canvas.drawPath(mountainPath, localInkOuter)
    }

    private fun drawWildernessTent(canvas: Canvas, u: Float) {
        val s = tentDeploy.coerceIn(0f, 1f)
        val hw = 22f * u * s
        val th = 22f * u * s
        tentPath.reset()
        tentPath.moveTo(campX - hw, floorY)
        tentPath.cubicTo(campX - hw * 0.85f, floorY - th, campX + hw * 0.85f, floorY - th, campX + hw, floorY)
        tentPath.close()
        canvas.drawPath(tentPath, tentGreenPaint)
        canvas.drawPath(tentPath, localInkOuter)
        canvas.drawRoundRect(campX - hw * 0.34f, floorY - th * 0.56f, campX + hw * 0.34f, floorY, 3f * u, 3f * u, if (tentWarmGlow > 0.1f) tentWarmGlowPaint else tentDoorPaint)
    }

    private fun drawCampTableAndChair(canvas: Canvas, u: Float) {
        val s = gearDeploy.coerceIn(0f, 1f)
        canvas.drawLine(tableX - 6f * u * s, floorY, tableX - 4f * u * s, floorY - 9f * u * s, localInkOuter)
        canvas.drawLine(tableX + 6f * u * s, floorY, tableX + 4f * u * s, floorY - 9f * u * s, localInkOuter)
        canvas.drawRoundRect(tableX - 8f * u * s, floorY - 10.5f * u * s, tableX + 8f * u * s, floorY - 8.2f * u * s, 1.2f * u, 1.2f * u, tableOakPaint)
        canvas.drawRoundRect(tableX - 8f * u * s, floorY - 10.5f * u * s, tableX + 8f * u * s, floorY - 8.2f * u * s, 1.2f * u, 1.2f * u, localInkOuter)

        if (potOverFireFrac < 0.9f && gearDeploy > 0.8f) {
            drawKettle(canvas, tableX - 2f * u, floorY - 10.5f * u, potPourFrac * -48f, u)
        }
        if (mugOnTable) {
            canvas.drawRoundRect(tableX + 2.5f * u, floorY - 13.8f * u, tableX + 6.0f * u, floorY - 10.5f * u, 0.8f * u, 0.8f * u, mugPaint)
            canvas.drawRoundRect(tableX + 2.5f * u, floorY - 13.8f * u, tableX + 6.0f * u, floorY - 10.5f * u, 0.8f * u, 0.8f * u, localInkDetail)
        }
        canvas.drawLine(chairX - 5f * u, floorY, chairX + 5f * u, floorY - 9f * u, localInkOuter)
        canvas.drawLine(chairX + 5f * u, floorY, chairX - 5f * u, floorY - 9f * u, localInkOuter)
        canvas.drawRoundRect(chairX - 6.5f * u, floorY - 10f * u, chairX + 6.5f * u, floorY - 7.8f * u, 1.1f * u, 1.1f * u, campChairPaint)
        canvas.drawRoundRect(chairX - 6.5f * u, floorY - 21f * u, chairX - 3.5f * u, floorY - 8f * u, 1.2f * u, 1.2f * u, campChairPaint)
    }

    private fun drawKettle(canvas: Canvas, x: Float, y: Float, tiltDeg: Float, u: Float) {
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(tiltDeg)
        canvas.drawRoundRect(-3.6f * u, -6.5f * u, 3.6f * u, 0f, 1.4f * u, 1.4f * u, kettlePaint)
        canvas.drawRoundRect(-3.6f * u, -6.5f * u, 3.6f * u, 0f, 1.4f * u, 1.4f * u, localInkDetail)
        canvas.restore()
    }

    private fun drawHikingPoles(canvas: Canvas, u: Float) {
        val swing = sin(walkCycleRad) * 4.5f * u
        canvas.drawLine(-5.5f * u - swing, -15f * u, -10.5f * u - swing, 0f, polePaint)
        canvas.drawLine(-7.0f * u + swing, -15f * u, -12.0f * u + swing, 0f, polePaint)
    }

    private fun computeBobY(effU: Float): Float {
        return if (isWalking || isClimbing) -abs(sin(walkCycleRad)) * 2.0f * effU else 0f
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
        val h = metrics.heightPx.toFloat().coerceAtLeast(700f * d)
        floorY = metrics.floorY
        summitTopY = max(h * 0.11f, 84f * d)
        campX = w * 0.36f
        chairX = campX + 20f * u
        tableX = chairX + 14f * u
        fireX = tableX + 16f * u
    }

    private fun advancePhase(next: Phase) {
        phase = next
        phaseElapsedSec = 0f
    }

    companion object {
        private const val MAX_ZS = 6
    }
}
