package com.screencompanions.app.characters.aviator

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import com.screencompanions.app.engine.SpecialEventController
import com.screencompanions.app.model.PlatformLedge
import com.screencompanions.app.model.ScreenMetrics
import com.screencompanions.app.state.CompanionRuntimeBus
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Interactive Window-Cleaner Scaffold & Screen Crack Repair Story (~120s+):
 * A branching crack slowly forms across the screen glass -> Ace lowers in Hard Hat & safety harness on
 * a hanging window-cleaner scaffold -> repositions across each section of the crack to repair it piece
 * by piece -> scaffold sways side-to-side and in 3D depth away from / back into the glass (firing
 * haptic thuds on glass impact when tilted back & forth!) -> moving the phone escalates Ace's anger:
 * stomping feet, "@#$%&!" comic cursing bubble, throwing soapy sponges/bolts at the phone glass
 * (with haptic splash!), and sitting down on strike refusing to fix the crack until the phone is held
 * still -> pulls himself & scaffold cleanly up out of frame when done.
 */
class CrackRepairScaffoldEvent(
    private val rig: AceCartoonRig
) : SpecialEventController {

    private enum class Phase {
        CRACK_PROPAGATE,
        LOWER_SCAFFOLD,
        REPAIR_LOOP,
        WINCH_UP_AND_EXIT
    }

    override var reEntrySide: Int = 1
        private set

    private val scarf = ScarfPhysics(nodeCount = 7)
    private val pose = AcePose3D()

    private val bodyYawSpring = SpringScalar(0f)
    private val headYawSpring = SpringScalar(0f)
    private val headPitchSpring = SpringScalar(0f)
    private val headRollSpring = SpringScalar(0f)

    private var phase: Phase = Phase.CRACK_PROPAGATE
    private var phaseElapsedSec: Float = 0f
    private var totalElapsedSec: Float = 0f
    private var activeScale: Float = 1f
    private var floorY: Float = 2100f
    private var screenW: Float = 1080f
    private var screenH: Float = 2300f

    // Vertical tempered-glass cleavage network (pre-allocated main trunk + sub-kinks + diagonal hairline fissures)
    private val crackX0 = FloatArray(MAIN_SEGS)
    private val crackY0 = FloatArray(MAIN_SEGS)
    private val crackX1 = FloatArray(MAIN_SEGS)
    private val crackY1 = FloatArray(MAIN_SEGS)
    private val subX = FloatArray(MAIN_SEGS * (SUB_STEPS + 1))
    private val subY = FloatArray(MAIN_SEGS * (SUB_STEPS + 1))
    private val branchOwner = IntArray(BRANCH_COUNT)
    private val branchAx = FloatArray(BRANCH_COUNT)
    private val branchAy = FloatArray(BRANCH_COUNT)
    private val branchMx = FloatArray(BRANCH_COUNT)
    private val branchMy = FloatArray(BRANCH_COUNT)
    private val branchEx = FloatArray(BRANCH_COUNT)
    private val branchEy = FloatArray(BRANCH_COUNT)
    private val segHealed = FloatArray(MAIN_SEGS) // 0 = broken, 1 = repaired
    private var activeRepairSeg: Int = 0
    private var crackGrowProgress: Float = 0f

    // Hanging Scaffold Position & Wide-Arc 3D Pendulum Sway Physics
    private var scaffoldBaseX: Float = 540f
    private var scaffoldBaseY: Float = -120f
    private var scaffoldTargetX: Float = 540f
    private var scaffoldTargetY: Float = 900f
    private var aceLocalX: Float = 0f // -18u..+18u along platform

    private var pendulumAngleRad: Float = 0f
    private var pendulumOmega: Float = 0f
    private var pendulumLiftY: Float = 0f
    private var swayX: Float = 0f
    private var swayVx: Float = 0f
    private var swayZ: Float = 0f // >= 0: distance pulled away from screen glass toward viewer-side out
    private var swayVz: Float = 0f
    private var maxOutwardZ: Float = 0f
    private var glassRattleTimer: Float = 0f
    private var lastBumpUptimeSec: Float = -10f

    // Escalating Anger & Strike System
    private var angerLevel: Float = 0f
    private var onStrikeSeated: Boolean = false
    private var throwCooldownSec: Float = 1.5f
    private var thrownActive: Boolean = false
    private var thrownTimeSec: Float = 0f
    private var thrownStartX: Float = 0f
    private var thrownStartY: Float = 0f
    private var splatterAlpha: Float = 0f
    private var splatterX: Float = 0f
    private var splatterY: Float = 0f

    // Repair sparkle / polish stroke state
    private var squeegeeStrokePhase: Float = 0f
    private var repairSparkAlpha: Float = 0f
    private var repairSparkX: Float = 0f
    private var repairSparkY: Float = 0f

    private var blinkTimerSec: Float = 2.4f
    private var blinkPulseSec: Float = -1f
    private var currentBlink: Float = 0f
    private var aceFacing: Int = 1

    // Pre-allocated paints & paths (zero draw alloc)
    private val bubblePath = Path()
    private val crackPath = Path()
    private val crackHazePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.argb(42, 200, 232, 255)
    }
    private val crackShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.BEVEL
        color = Color.argb(165, 8, 16, 28)
    }
    private val crackCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.BEVEL
        color = Color.argb(242, 244, 251, 255)
    }
    private val crackDarkEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.BEVEL
        color = Color.argb(232, 12, 20, 32)
    }
    private val crackWebPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.BEVEL
        color = Color.argb(205, 230, 245, 255)
    }
    private val cablePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#64748B")
    }
    private val railYellowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#F59E0B")
    }
    private val platformDeckPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#94A3B8")
    }
    private val platformDeckDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#475569")
    }
    private val bucketBluePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#2B6CB0")
    }
    private val squeegeeRubberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#1E293B")
    }
    private val bubbleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFFBEB")
    }
    private val curseTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#DC2626")
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val spongeYellowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FDE047")
    }
    private val foamSplatterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(185, 224, 247, 255)
    }
    private val repairSparkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#93C5FD")
    }
    private val localInkOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1F1815")
    }

    fun reset() {
        CompanionRuntimeBus.setMotionSensorDemand("crack_scaffold", false)
        scarf.reset()
        angerLevel = 0f
        onStrikeSeated = false
        thrownActive = false
        splatterAlpha = 0f
        pendulumAngleRad = 0f
        pendulumOmega = 0f
        pendulumLiftY = 0f
        swayX = 0f
        swayVx = 0f
        swayZ = 0f
        swayVz = 0f
        maxOutwardZ = 0f
        for (i in 0 until MAIN_SEGS) segHealed[i] = 0f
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
        val h = metrics.heightPx.toFloat().coerceAtLeast(700f * d)
        screenW = w
        screenH = h
        activeScale = scale
        floorY = metrics.floorY
        reEntrySide = if (exitSide >= 0) 1 else -1

        // Generate realistic VERTICAL glass fault fracture + natural acute stress fissures (no bullseye rings!)
        var curX = w * (0.45f + (Random.nextFloat() - 0.5f) * 0.16f)
        val topY = max(h * 0.13f, 88f * d)
        val botY = min(h * 0.77f, floorY - 26f * d)
        var curY = topY
        val stepH = (botY - topY).coerceAtLeast(180f * d) / MAIN_SEGS.toFloat()

        for (i in 0 until MAIN_SEGS) {
            crackX0[i] = curX
            crackY0[i] = curY
            val ny = curY + stepH
            val drift = (if (i % 2 == 0) 1f else -1f) * (12f + (i % 3) * 9f) * d +
                sin(i * 1.85f + 0.4f) * 14f * d
            val nx = (curX + drift).coerceIn(w * 0.24f, w * 0.76f)
            crackX1[i] = nx
            crackY1[i] = ny
            segHealed[i] = 0f

            // Fine crystalline cleavage micro-jags perpendicular to the vertical fracture trunk
            val baseIdx = i * (SUB_STEPS + 1)
            for (s in 0..SUB_STEPS) {
                val f = s.toFloat() / SUB_STEPS.toFloat()
                val edgeWeight = if (s == 0 || s == SUB_STEPS) 0f else 1f
                val jitterX = (sin(i * 6.3f + s * 2.45f) * 5.8f + cos(s * 3.7f - i) * 2.4f) * d * edgeWeight
                val jitterY = sin(s * 2.2f + i * 1.7f) * 2.4f * d * edgeWeight
                subX[baseIdx + s] = curX + (nx - curX) * f + jitterX
                subY[baseIdx + s] = curY + (ny - curY) * f + jitterY
            }

            curX = nx
            curY = ny
        }

        // Organic acute diagonal stress hairlines branching directly from natural vertical trunk bends
        for (b in 0 until BRANCH_COUNT) {
            val owner = b % MAIN_SEGS
            branchOwner[b] = owner
            val segAnchorT = 0.2f + ((b / MAIN_SEGS) * 0.32f).coerceAtMost(0.65f)
            val ax = crackX0[owner] + (crackX1[owner] - crackX0[owner]) * segAnchorT
            val ay = crackY0[owner] + (crackY1[owner] - crackY0[owner]) * segAnchorT
            val side = if (b % 2 == 0) 1f else -1f
            // Angle mostly downward & diagonally outward (30° to 68° off vertical)
            val angleFromDown = (0.42f + (b % 4) * 0.16f + sin(b * 2.3f) * 0.12f) * side
            val dirX = sin(angleFromDown)
            val dirY = cos(angleFromDown) * (if (b % 5 == 0) -0.65f else 1f)
            val len = (24f + (b % 4) * 14f) * d
            branchAx[b] = ax
            branchAy[b] = ay
            branchMx[b] = ax + dirX * (len * 0.52f) + side * 3.2f * d
            branchMy[b] = ay + dirY * (len * 0.48f)
            branchEx[b] = ax + dirX * len
            branchEy[b] = ay + dirY * len
        }

        phase = Phase.CRACK_PROPAGATE
        phaseElapsedSec = 0f
        totalElapsedSec = 0f
        crackGrowProgress = 0f
        activeRepairSeg = 0
        scaffoldBaseX = (crackX0[0] + crackX1[0]) * 0.5f
        scaffoldBaseY = -80f * d
        scaffoldTargetX = scaffoldBaseX
        scaffoldTargetY = crackY0[0] + 38f * d
        aceLocalX = 0f
        aceFacing = 1

        bodyYawSpring.snap(0f)
        headYawSpring.snap(0f)
        headPitchSpring.snap(0f)
        headRollSpring.snap(0f)

        val _unused = ledges
        scarf.snapToAnchor(scaffoldBaseX, scaffoldBaseY - 20f * d * scale, -1, 4.4f * d * scale)
    }

    override fun update(dt: Float, metrics: ScreenMetrics): Boolean {
        val d = metrics.density.coerceAtLeast(1f)
        activeScale = CompanionRuntimeBus.effectiveCharacterScale
        val u = d * activeScale
        screenW = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
        screenH = metrics.heightPx.toFloat().coerceAtLeast(700f * d)
        floorY = metrics.floorY

        phaseElapsedSec += dt
        totalElapsedSec += dt
        repairSparkAlpha = (repairSparkAlpha - dt * 3.5f).coerceAtLeast(0f)
        splatterAlpha = (splatterAlpha - dt * 0.38f).coerceAtLeast(0f)
        glassRattleTimer = (glassRattleTimer - dt).coerceAtLeast(0f)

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

        // 1. Update 3D scaffold pendulum sway (left/right & away/into phone glass!) + Haptic bump on impact
        if (phase != Phase.CRACK_PROPAGATE) {
            updateScaffoldSwayAndHaptics(dt, d)
        }

        // 2. Update anger meter & thrown projectile toward glass
        updateAngerAndThrownItem(dt, d, u)

        var bodyYawTarget = 0f
        var headYawTarget = 0f
        var headPitchTarget = 0f
        var headRollTarget = 0f
        var frontArmDeg = -58f
        var farArmDeg = -46f
        var expression = AceExpression.CHEERFUL

        when (phase) {
            Phase.CRACK_PROPAGATE -> {
                crackGrowProgress = (phaseElapsedSec / 5.5f).coerceIn(0f, 1f)
                if (crackGrowProgress >= 1f) {
                    CompanionRuntimeBus.setMotionSensorDemand("crack_scaffold", true)
                    advancePhase(Phase.LOWER_SCAFFOLD)
                }
            }

            Phase.LOWER_SCAFFOLD -> {
                val p = (phaseElapsedSec / 4.2f).coerceIn(0f, 1f)
                val targetY = ((crackY0[0] + crackY1[0]) * 0.5f + 26f * d).coerceAtLeast(115f * d)
                scaffoldBaseX = (crackX0[0] + crackX1[0]) * 0.5f
                scaffoldBaseY = -75f * d + (targetY + 75f * d) * (p * (0.4f + 0.6f * p))
                expression = AceExpression.PROUD_PILOT
                frontArmDeg = -34f
                if (p >= 1f) {
                    scaffoldBaseY = targetY
                    advancePhase(Phase.REPAIR_LOOP)
                }
            }

            Phase.REPAIR_LOOP -> {
                if (activeRepairSeg >= MAIN_SEGS) {
                    advancePhase(Phase.WINCH_UP_AND_EXIT)
                } else if (onStrikeSeated) {
                    // Sit down on scaffold cross-armed & furious refusing to repair until phone is held still!
                    bodyYawTarget = 12f
                    headYawTarget = 0f
                    headPitchTarget = -6f
                    frontArmDeg = -45f
                    farArmDeg = -45f
                    expression = AceExpression.FRUSTRATED
                } else {
                    val segMidX = (crackX0[activeRepairSeg] + crackX1[activeRepairSeg]) * 0.5f
                    val segMidY = (crackY0[activeRepairSeg] + crackY1[activeRepairSeg]) * 0.5f
                    scaffoldTargetX = segMidX
                    scaffoldTargetY = (segMidY + 34f * d).coerceIn(110f * d, floorY - 28f * d)

                    // Move scaffold smoothly toward target crack section
                    val dx = scaffoldTargetX - scaffoldBaseX
                    val dy = scaffoldTargetY - scaffoldBaseY
                    val moveSpeedX = 72f * d
                    val moveSpeedY = 66f * d
                    val inPlaceX = abs(dx) <= moveSpeedX * dt + 4f * d
                    val inPlaceY = abs(dy) <= moveSpeedY * dt + 4f * d
                    if (!inPlaceX) {
                        scaffoldBaseX += (if (dx >= 0f) 1f else -1f) * moveSpeedX * dt
                    } else {
                        scaffoldBaseX = scaffoldTargetX
                    }
                    if (!inPlaceY) {
                        scaffoldBaseY += (if (dy >= 0f) 1f else -1f) * moveSpeedY * dt
                    } else {
                        scaffoldBaseY = scaffoldTargetY
                    }

                    if (inPlaceX && inPlaceY && angerLevel < 0.45f) {
                        // Actively squeegee & seal crack segment bit by bit!
                        segHealed[activeRepairSeg] = (segHealed[activeRepairSeg] + dt * 0.11f).coerceIn(0f, 1f)
                        squeegeeStrokePhase += dt * 7.5f
                        aceLocalX = sin(squeegeeStrokePhase * 0.35f) * 10f * u
                        aceFacing = if (sin(squeegeeStrokePhase) >= 0f) 1 else -1
                        bodyYawTarget = aceFacing * 56f
                        headYawTarget = aceFacing * 42f
                        headPitchTarget = -14f
                        frontArmDeg = -132f + sin(squeegeeStrokePhase) * 24f
                        farArmDeg = -96f
                        expression = AceExpression.TINKER_SQUINT
                        if (sin(squeegeeStrokePhase) > 0.92f) {
                            repairSparkAlpha = 1f
                            repairSparkX = scaffoldBaseX + swayX + aceLocalX
                            repairSparkY = segMidY
                        }
                        if (segHealed[activeRepairSeg] >= 1f) {
                            activeRepairSeg++
                        }
                    } else if (angerLevel >= 0.22f) {
                        // Angry stomping & scowling at viewer!
                        bodyYawTarget = sin(totalElapsedSec * 14f) * 10f
                        headYawTarget = 0f
                        headRollTarget = sin(totalElapsedSec * 18f) * 8f
                        frontArmDeg = -112f + sin(totalElapsedSec * 22f) * 26f
                        farArmDeg = -112f - sin(totalElapsedSec * 22f) * 26f
                        expression = AceExpression.FRUSTRATED
                    } else {
                        // Operating scaffold winch to reposition cleanly to next crack segment
                        bodyYawTarget = if (dx >= 0f) 42f else -42f
                        headYawTarget = bodyYawTarget * 0.8f
                        frontArmDeg = -78f + sin(totalElapsedSec * 9f) * 16f
                        expression = AceExpression.PROUD_PILOT
                    }
                }
            }

            Phase.WINCH_UP_AND_EXIT -> {
                onStrikeSeated = false
                angerLevel = 0f
                val p = (phaseElapsedSec / 5.5f).coerceIn(0f, 1f)
                val startY = scaffoldTargetY
                scaffoldBaseY = startY + (-110f * d - startY) * p
                bodyYawTarget = 0f
                headYawTarget = 0f
                frontArmDeg = -134f + sin(totalElapsedSec * 11f) * 22f
                expression = AceExpression.BIG_GRIN
                if (p >= 1f) {
                    CompanionRuntimeBus.setMotionSensorDemand("crack_scaffold", false)
                    return false
                }
            }
        }

        val bodyYaw = bodyYawSpring.stepAngleDeg(bodyYawTarget, dt, omega = 8.5f, damping = 0.92f)
        val headYaw = headYawSpring.stepAngleDeg(headYawTarget, dt, omega = 9.5f, damping = 0.90f)
        val headPitch = headPitchSpring.step(headPitchTarget, dt, omega = 10f, damping = 0.9f)
        val headRoll = headRollSpring.step(headRollTarget, dt, omega = 10f, damping = 0.9f)

        val stompLift = if (!onStrikeSeated && angerLevel > 0.22f && phase == Phase.REPAIR_LOOP) {
            abs(sin(totalElapsedSec * 18f)) * 2.8f
        } else {
            0f
        }

        pose.outfit = AceOutfit.WINDOW_WASHER
        pose.bodyYawDeg = bodyYaw
        pose.headYawDeg = headYaw
        pose.headPitchDeg = headPitch
        pose.headRollDeg = headRoll
        pose.headNeckTiltDeg = 0f
        pose.torsoLeanDeg = (pendulumAngleRad * 26f).coerceIn(-18f, 18f)
        pose.squashX = 1f
        pose.squashY = 1f
        pose.isSeated = onStrikeSeated
        pose.isAirborne = false
        pose.strideFraction = 0f
        pose.backFootLiftDp = if (stompLift > 1.4f) stompLift else 0f
        pose.frontFootLiftDp = if (stompLift in 0.2f..1.4f) stompLift else 0f
        pose.tailWagDeg = if (angerLevel > 0.35f) -10f else -24f + sin(totalElapsedSec * 7f) * 14f
        pose.earSwingDeg = 8f + abs(swayVx) / (12f * d).coerceAtLeast(1f)
        pose.blinkAmount = currentBlink
        pose.expression = expression
        pose.wearReadingGlasses = false
        pose.gogglesOverEyes = false
        pose.warmLightStrength = 0f
        pose.farArm.set(farArmDeg, 16f, 8.6f, true)
        pose.nearArm.set(frontArmDeg, 18f, 9.2f, true)

        val depthScale = 1f / (1f + swayZ * 0.42f)
        val effU = u * depthScale
        val deckX = scaffoldBaseX + swayX
        val deckY = scaffoldBaseY - pendulumLiftY
        val deckTiltRad = pendulumAngleRad * 0.52f
        val cosT = cos(deckTiltRad)
        val sinT = sin(deckTiltRad)
        val pivotY = deckY - 22f * effU
        val collarRelX = aceLocalX
        val collarRelY = -2.1f * effU
        val collarWorldX = deckX + collarRelX * cosT - collarRelY * sinT
        val collarWorldY = pivotY + collarRelX * sinT + collarRelY * cosT
        val sinBodyY = sin(Rig3DMath.degToRad(bodyYaw))
        val cosBodyY = cos(Rig3DMath.degToRad(bodyYaw))
        scarf.update(
            dt = dt,
            anchorX = collarWorldX - sinBodyY * 2.2f * effU,
            anchorY = collarWorldY,
            trailingDir = if (sinBodyY >= 0f) -1 else 1,
            density = d,
            scale = activeScale * depthScale,
            windStrengthDpPerSec = 26f + abs(swayVx) * 0.22f,
            segmentLengthDp = 4.4f,
            trailingZ = -cosBodyY
        )

        return true
    }

    private fun updateScaffoldSwayAndHaptics(dt: Float, d: Float) {
        val tiltX = CompanionRuntimeBus.phoneTiltX
        val tiltZ = CompanionRuntimeBus.phoneTiltZ // +1 when screen flat-up, decreases/goes negative when tilted up/back!
        val linX = CompanionRuntimeBus.linearAccelX
        val linZ = CompanionRuntimeBus.linearAccelZ

        // True angular pendulum physics so tilting/moving the phone swings the scaffold wide across the screen!
        val ropeLenPx = max(scaffoldBaseY + 70f * d, 190f * d)
        val maxLateralSpanPx = (screenW * 0.44f).coerceAtLeast(130f * d)
        val restoring = -15.5f * sin(pendulumAngleRad)
        val externalTorque = (-tiltX * 15.8f + linX * 2.8f).coerceIn(-24f, 24f)
        val angularAccel = restoring + externalTorque - pendulumOmega * 1.15f
        pendulumOmega = (pendulumOmega + angularAccel * dt).coerceIn(-6.5f, 6.5f)
        pendulumAngleRad += pendulumOmega * dt

        if (pendulumAngleRad > 0.84f) {
            pendulumAngleRad = 0.84f
            if (pendulumOmega > 0f) pendulumOmega = -pendulumOmega * 0.35f
        } else if (pendulumAngleRad < -0.84f) {
            pendulumAngleRad = -0.84f
            if (pendulumOmega < 0f) pendulumOmega = -pendulumOmega * 0.35f
        }

        val prevSwayX = swayX
        val arcArmPx = min(ropeLenPx * 0.92f, maxLateralSpanPx / 0.74f)
        swayX = (sin(pendulumAngleRad) * arcArmPx).coerceIn(-maxLateralSpanPx, maxLateralSpanPx)
        swayVx = if (dt > 0.0005f) (swayX - prevSwayX) / dt else 0f
        pendulumLiftY = (1f - cos(pendulumAngleRad)) * min(ropeLenPx * 0.30f, 68f * d)

        // Back-and-forth depth sway relative to screen glass (swayZ == 0 touches screen glass!)
        // Tilting phone backward (lower/negative tiltZ or -Z accel pull) swings scaffold outward away from glass (swayZ > 0);
        // tilting back forward lets gravity + spring slam scaffold into the phone glass -> haptic thud!
        val outwardDrive = ((0.65f - tiltZ) * 0.62f - linZ * 0.065f).coerceIn(-0.28f, 1.05f)
        val springForceZ = (outwardDrive - swayZ) * 26f - swayVz * 1.65f
        swayVz += springForceZ * dt
        val nextZ = swayZ + swayVz * dt

        if (nextZ > maxOutwardZ) maxOutwardZ = nextZ

        if (nextZ <= 0f) {
            // Bumped into screen glass! Fire crisp haptic feedback if it swung back fast enough!
            if (maxOutwardZ > 0.10f && swayVz < -0.40f && (totalElapsedSec - lastBumpUptimeSec) > 0.32f) {
                val strength = (abs(swayVz) * 0.45f).coerceIn(0.35f, 1.0f)
                CompanionRuntimeBus.triggerHapticThud(strength)
                lastBumpUptimeSec = totalElapsedSec
                glassRattleTimer = 0.25f
                swayVz = -swayVz * 0.30f // slight physical bounce off glass
            } else {
                swayVz = 0f
            }
            swayZ = 0f
            maxOutwardZ = 0f
        } else {
            swayZ = nextZ.coerceAtMost(1.15f)
        }
    }

    private fun updateAngerAndThrownItem(dt: Float, d: Float, u: Float) {
        val motion = CompanionRuntimeBus.motionTurbulenceIntensity
        if (phase == Phase.REPAIR_LOOP) {
            if (motion > 0.22f) {
                angerLevel = (angerLevel + motion * 0.38f * dt).coerceIn(0f, 1f)
            } else {
                angerLevel = (angerLevel - 0.14f * dt).coerceIn(0f, 1f)
            }

            if (angerLevel >= 0.92f) {
                onStrikeSeated = true
            } else if (onStrikeSeated && angerLevel <= 0.32f) {
                onStrikeSeated = false
            }

            // Throw soapy sponge/tool directly at phone glass when anger is high!
            throwCooldownSec -= dt
            if (!thrownActive && angerLevel in 0.68f..0.94f && throwCooldownSec <= 0f) {
                thrownActive = true
                thrownTimeSec = 0f
                throwCooldownSec = 2.6f
                thrownStartX = scaffoldBaseX + swayX + aceLocalX
                thrownStartY = scaffoldBaseY - 18f * u
            }
        } else {
            angerLevel = (angerLevel - 0.3f * dt).coerceAtLeast(0f)
        }

        if (thrownActive) {
            thrownTimeSec += dt
            if (thrownTimeSec >= 0.48f) {
                thrownActive = false
                splatterX = thrownStartX + sin(thrownStartY) * 14f * d
                splatterY = thrownStartY - 18f * d
                splatterAlpha = 1f
                CompanionRuntimeBus.triggerHapticThud(0.85f)
            }
        }
    }

    override fun draw(canvas: Canvas, metrics: ScreenMetrics, scale: Float) {
        val d = metrics.density.coerceAtLeast(1f)
        val u = d * scale
        val mat = rig.materials
        mat.syncStrokeWidths(u)

        localInkOuter.strokeWidth = (1.52f * u).coerceAtLeast(1.35f)
        crackHazePaint.strokeWidth = (5.0f * d).coerceAtLeast(3.4f)
        crackShadowPaint.strokeWidth = (2.3f * d).coerceAtLeast(1.6f)
        crackDarkEdgePaint.strokeWidth = (1.7f * d).coerceAtLeast(1.2f)
        crackCorePaint.strokeWidth = (0.95f * d).coerceAtLeast(0.75f)
        crackWebPaint.strokeWidth = (0.75f * d).coerceAtLeast(0.6f)
        cablePaint.strokeWidth = (1.4f * d).coerceAtLeast(1.1f)
        railYellowPaint.strokeWidth = (2.1f * u).coerceAtLeast(1.6f)
        repairSparkPaint.strokeWidth = (1.7f * u).coerceAtLeast(1.3f)

        // 1. High-Quality Vertical Tempered Glass Fracture + Optical Specular Shimmer
        drawShatteredGlassCracks(canvas, d)

        // 2. Hanging Window-Cleaner Scaffold + Wide-Arc Pendulum Tilt + Ace
        if (phase != Phase.CRACK_PROPAGATE) {
            val depthScale = 1f / (1f + swayZ * 0.42f)
            val effU = u * depthScale
            val rattleX = if (glassRattleTimer > 0f) sin(totalElapsedSec * 48f) * 1.8f * d else 0f
            val sx = scaffoldBaseX + swayX + rattleX
            val sy = scaffoldBaseY - pendulumLiftY
            val halfPlankW = 28f * effU
            val pivotY = sy - 22f * effU
            val deckTiltRad = pendulumAngleRad * 0.52f
            val deckTiltDeg = deckTiltRad * (180f / Math.PI.toFloat())
            val cosT = cos(deckTiltRad)
            val sinT = sin(deckTiltRad)

            // Soft shadow cast onto phone glass proportional to outward swing swayZ!
            val shadowOffset = (4f + swayZ * 26f) * d
            mat.drawSoftShadow(canvas, sx + shadowOffset * 0.4f, sy + shadowOffset * 0.6f, halfPlankW, 5f * effU, (0.35f + swayZ * 0.45f).coerceIn(0.3f, 0.9f))

            // Twin overhead steel cables anchored above screen top connecting to tilted scaffold top corners
            val bridleHalfW = halfPlankW * 0.85f
            val topLeftWorldX = sx - bridleHalfW * cosT
            val topLeftWorldY = pivotY - bridleHalfW * sinT
            val topRightWorldX = sx + bridleHalfW * cosT
            val topRightWorldY = pivotY + bridleHalfW * sinT
            canvas.drawLine(scaffoldBaseX - 24f * u, 0f, topLeftWorldX, topLeftWorldY, cablePaint)
            canvas.drawLine(scaffoldBaseX + 24f * u, 0f, topRightWorldX, topRightWorldY, cablePaint)

            // Rotate scaffold rails, bucket, deck, and Ace coherently as a hanging pendulum
            canvas.save()
            canvas.translate(sx, pivotY)
            canvas.rotate(deckTiltDeg)

            val localSy = 22f * effU
            val leftRailX = -bridleHalfW
            val rightRailX = bridleHalfW
            canvas.drawLine(leftRailX, 0f, leftRailX, localSy, railYellowPaint)
            canvas.drawLine(rightRailX, 0f, rightRailX, localSy, railYellowPaint)
            canvas.drawLine(leftRailX, 0f, rightRailX, 0f, railYellowPaint)

            canvas.drawRoundRect(-halfPlankW * 0.78f, localSy - 9.5f * effU, -halfPlankW * 0.45f, localSy - 2f * effU, 1.0f * effU, 1.0f * effU, bucketBluePaint)
            canvas.drawRoundRect(-halfPlankW * 0.78f, localSy - 9.5f * effU, -halfPlankW * 0.45f, localSy - 2f * effU, 1.0f * effU, 1.0f * effU, localInkOuter)

            val aceLocalY = localSy - 3.5f * effU
            canvas.save()
            canvas.translate(aceLocalX, aceLocalY)
            rig.drawBackAndTorso3D(canvas, pose, effU)
            canvas.restore()

            canvas.restore()

            // Scarf is simulated in world coordinates so draw it in world space right behind Ace's head!
            scarf.draw(canvas, density = d, scale = scale * depthScale, baseHalfWidthDp = 2.8f)

            canvas.save()
            canvas.translate(sx, pivotY)
            canvas.rotate(deckTiltDeg)

            canvas.save()
            canvas.translate(aceLocalX, aceLocalY)
            rig.drawCollarHeadAndFrontArm3D(canvas, pose, effU)
            if (phase == Phase.REPAIR_LOOP && !onStrikeSeated && angerLevel < 0.45f) {
                drawSqueegeeInHand(canvas, effU)
            }
            canvas.restore()

            // Scaffold deck plank & front safety rail
            canvas.drawRoundRect(-halfPlankW, localSy - 3.8f * effU, halfPlankW, localSy + 1.5f * effU, 1.4f * effU, 1.4f * effU, platformDeckPaint)
            canvas.drawRect(-halfPlankW, localSy - 0.5f * effU, halfPlankW, localSy + 1.5f * effU, platformDeckDarkPaint)
            canvas.drawRoundRect(-halfPlankW, localSy - 3.8f * effU, halfPlankW, localSy + 1.5f * effU, 1.4f * effU, 1.4f * effU, localInkOuter)
            canvas.drawLine(leftRailX, localSy - 13f * effU, rightRailX, localSy - 13f * effU, railYellowPaint)

            // Comic "@#$%&!" cursing speech bubble when Ace is mad!
            if (angerLevel >= 0.42f || onStrikeSeated) {
                drawCursingBubble(canvas, aceLocalX, aceLocalY - 40f * effU, effU)
            }

            canvas.restore()
        }

        // 3. Thrown Sponge Projectile Flying Into the Phone Screen Glass & Soapy Splatter!
        if (thrownActive) {
            val p = (thrownTimeSec / 0.48f).coerceIn(0f, 1f)
            val px = thrownStartX + sin(p * 2f) * 8f * d
            val py = thrownStartY - p * 18f * d
            val pScale = 1f + p * 2.6f
            canvas.save()
            canvas.translate(px, py)
            canvas.rotate(p * 320f)
            canvas.scale(pScale, pScale)
            canvas.drawRoundRect(-4f * u, -2.5f * u, 4f * u, 2.5f * u, 1.2f * u, 1.2f * u, spongeYellowPaint)
            canvas.drawRoundRect(-4f * u, -2.5f * u, 4f * u, 2.5f * u, 1.2f * u, 1.2f * u, localInkOuter)
            canvas.restore()
        }

        if (splatterAlpha > 0.03f) {
            foamSplatterPaint.alpha = (splatterAlpha * 190f).toInt().coerceIn(0, 255)
            val dropOffset = (1f - splatterAlpha) * 28f * d
            canvas.drawCircle(splatterX, splatterY + dropOffset, 12f * d, foamSplatterPaint)
            canvas.drawCircle(splatterX - 9f * d, splatterY + 6f * d + dropOffset * 1.15f, 6f * d, foamSplatterPaint)
            canvas.drawCircle(splatterX + 10f * d, splatterY + 4f * d + dropOffset * 0.9f, 7f * d, foamSplatterPaint)
        }

        // 4. Repair Resin Sparkles
        if (repairSparkAlpha > 0.04f) {
            repairSparkPaint.alpha = (repairSparkAlpha * 240f).toInt().coerceIn(0, 255)
            for (k in 0..4) {
                val ang = k * 1.25f
                canvas.drawLine(
                    repairSparkX + cos(ang) * 2f * u, repairSparkY + sin(ang) * 2f * u,
                    repairSparkX + cos(ang) * 7f * u, repairSparkY + sin(ang) * 7f * u,
                    repairSparkPaint
                )
            }
        }
    }

    private fun drawSqueegeeInHand(canvas: Canvas, effU: Float) {
        val hx = aceFacing * 5f * effU
        val hy = -22f * effU + sin(squeegeeStrokePhase) * 2.2f * effU
        canvas.save()
        canvas.translate(hx, hy)
        canvas.drawLine(0f, 3f * effU, 0f, -4.5f * effU, localInkOuter)
        canvas.drawRoundRect(-5.5f * effU, -6.2f * effU, 5.5f * effU, -4.2f * effU, 0.8f * effU, 0.8f * effU, squeegeeRubberPaint)
        canvas.restore()
    }

    private fun drawCursingBubble(canvas: Canvas, cx: Float, cy: Float, u: Float) {
        val jitterX = sin(totalElapsedSec * 28f) * 1.2f * u
        val jitterY = cos(totalElapsedSec * 24f) * 1.0f * u
        val bx = cx + jitterX
        val by = cy + jitterY
        bubblePath.reset()
        bubblePath.addRoundRect(bx - 16f * u, by - 7.5f * u, bx + 16f * u, by + 5.5f * u, 4f * u, 4f * u, Path.Direction.CW)
        canvas.drawPath(bubblePath, bubbleFillPaint)
        canvas.drawPath(bubblePath, localInkOuter)
        curseTextPaint.textSize = (8.2f * u).coerceAtLeast(18f)
        canvas.drawText("@#$%&!", bx, by + 1.8f * u, curseTextPaint)
    }

    private fun drawShatteredGlassCracks(canvas: Canvas, d: Float) {
        val growFrac = if (phase == Phase.CRACK_PROPAGATE) crackGrowProgress else 1f
        val maxSegs = (growFrac * MAIN_SEGS).toInt().coerceIn(0, MAIN_SEGS)
        val tiltShiftX = (-CompanionRuntimeBus.phoneTiltX * 1.4f - 0.55f) * d
        val tiltShiftY = (CompanionRuntimeBus.phoneTiltY * 1.2f - 0.55f) * d
        val shimmerAlpha = (205 + (abs(CompanionRuntimeBus.phoneTiltX) * 48f).toInt()).coerceIn(195, 255)
        crackCorePaint.alpha = shimmerAlpha
        crackWebPaint.alpha = (shimmerAlpha * 0.78f).toInt()

        // Diagonal secondary stress hairlines branching directly from natural vertical cleavage bends
        for (b in 0 until BRANCH_COUNT) {
            val owner = branchOwner[b]
            if (owner >= maxSegs && phase == Phase.CRACK_PROPAGATE) continue
            val remain = (1f - segHealed[owner]).coerceIn(0f, 1f)
            if (remain <= 0.12f) continue
            crackPath.reset()
            crackPath.moveTo(branchAx[b], branchAy[b])
            crackPath.lineTo(branchMx[b], branchMy[b])
            crackPath.lineTo(branchEx[b], branchEy[b])
            canvas.save()
            canvas.translate(0.95f * d, 1.0f * d)
            canvas.drawPath(crackPath, crackShadowPaint)
            canvas.restore()
            canvas.drawPath(crackPath, crackDarkEdgePaint)
            canvas.save()
            canvas.translate(tiltShiftX * 0.65f, tiltShiftY * 0.65f)
            canvas.drawPath(crackPath, crackWebPaint)
            canvas.restore()
        }

        // Primary vertical tempered glass fracture trunk (4-layer optical cleavage depth pass)
        for (i in 0 until MAIN_SEGS) {
            if (i >= maxSegs && phase == Phase.CRACK_PROPAGATE) break
            val remain = (1f - segHealed[i]).coerceIn(0f, 1f)
            if (remain <= 0.02f) continue

            val baseIdx = i * (SUB_STEPS + 1)
            val startStep = ((1f - remain) * SUB_STEPS).toInt().coerceIn(0, SUB_STEPS - 1)
            val fracIntoFirst = ((1f - remain) * SUB_STEPS) - startStep

            crackPath.reset()
            val firstX = subX[baseIdx + startStep] + (subX[baseIdx + startStep + 1] - subX[baseIdx + startStep]) * fracIntoFirst
            val firstY = subY[baseIdx + startStep] + (subY[baseIdx + startStep + 1] - subY[baseIdx + startStep]) * fracIntoFirst
            crackPath.moveTo(firstX, firstY)
            for (s in (startStep + 1)..SUB_STEPS) {
                crackPath.lineTo(subX[baseIdx + s], subY[baseIdx + s])
            }

            // Pass 1: Subtle internal glass stress diffusion haze
            canvas.drawPath(crackPath, crackHazePaint)
            // Pass 2: Recessed shadow bevel offset
            canvas.save()
            canvas.translate(1.25f * d, 1.15f * d)
            canvas.drawPath(crackPath, crackShadowPaint)
            canvas.restore()
            // Pass 3: Dark razor cleavage core
            canvas.drawPath(crackPath, crackDarkEdgePaint)
            // Pass 4: Crisp tilt-reactive internal glass specular edge
            canvas.save()
            canvas.translate(tiltShiftX, tiltShiftY)
            canvas.drawPath(crackPath, crackCorePaint)
            canvas.restore()
        }
    }

    private fun advancePhase(next: Phase) {
        phase = next
        phaseElapsedSec = 0f
    }

    companion object {
        private const val MAIN_SEGS = 7
        private const val SUB_STEPS = 8
        private const val BRANCH_COUNT = 20
    }
}
