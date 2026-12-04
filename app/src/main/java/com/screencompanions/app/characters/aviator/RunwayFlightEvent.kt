package com.screencompanions.app.characters.aviator

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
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
 * Interactive Runway Tow, Takeoff & High-Altitude Cloud Follow-Cam Cruise:
 * 1. Runway appears at bottom of screen -> Ace pulls Cardinal RG (wheels down) onto runway using a tow bar.
 * 2. Ace unhooks tow bar, carries it off the runway, returns & climbs into the cockpit.
 * 3. Engine starts, propeller spins up, and the asphalt runway & markings accelerate underneath the plane.
 * 4. Plane rotates, lifts off, retracts landing gear smoothly, and exits off-screen.
 * 5. Plane returns higher up, holds steady in screen center while layered clouds stream past (follow-cam).
 * 6. Plane accelerates and flies smoothly off-screen.
 */
class RunwayFlightEvent(
    private val rig: AceCartoonRig
) : SpecialEventController {

    private enum class Act {
        TOW_ONTO_RUNWAY,
        STOW_TOWBAR_AND_BOARD,
        ENGINE_START_AND_ROLL,
        LIFTOFF_AND_EXIT,
        HIGH_CLOUD_CRUISE,
        CRUISE_EXIT
    }

    override var reEntrySide: Int = 1
        private set

    private val biplaneRenderer = IllustratedBiplaneRenderer(rig)
    private val scarf = ScarfPhysics(nodeCount = 7)
    private val pose = AcePose3D()

    private val bodyYawSpring = SpringScalar(90f)
    private val headYawSpring = SpringScalar(82f)

    private var act: Act = Act.TOW_ONTO_RUNWAY
    private var actSec: Float = 0f
    private var totalSec: Float = 0f
    private var activeScale: Float = 1f

    // Plane & Ace state
    private var planeX: Float = -200f
    private var planeY: Float = 1800f
    private var planePitchDeg: Float = 0f
    private var propAngleDeg: Float = 0f
    private var propSpeedDegPerSec: Float = 0f
    private var gearExtended: Float = 1f
    private var aceX: Float = -120f
    private var aceY: Float = 1800f
    private var aceJumpOffsetY: Float = 0f
    private var aceFacing: Int = 1
    private var aceVisible: Boolean = true
    private var towBarAttached: Boolean = true
    private var towBarCarried: Boolean = false
    private var walkCycleRad: Float = 0f

    // Runway scroll & height offset
    private var runwayAlpha: Float = 0f
    private var runwayDropOffsetY: Float = 0f
    private var runwayScrollPx: Float = 0f
    private var runwaySpeedPx: Float = 0f

    // Startup smoke puffs
    private val puffX = FloatArray(MAX_PUFFS)
    private val puffY = FloatArray(MAX_PUFFS)
    private val puffAge = FloatArray(MAX_PUFFS) { -1f }
    private var nextPuffIdx: Int = 0
    private var puffCooldown: Float = 0f

    // Parallax follow-cam clouds (far behind + near foreground)
    private val cloudX = FloatArray(CLOUD_COUNT)
    private val cloudY = FloatArray(CLOUD_COUNT)
    private val cloudScale = FloatArray(CLOUD_COUNT)
    private val cloudSpeedFactor = FloatArray(CLOUD_COUNT)
    private val cloudForeground = BooleanArray(CLOUD_COUNT)
    private var cloudGlobalAlpha: Float = 0f

    // Blink
    private var blinkTimer: Float = 2.5f
    private var blinkPulse: Float = -1f
    private var currentBlink: Float = 0f

    // Pre-allocated Paints & Rects (zero draw allocations)
    private val asphaltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#2A303C")
    }
    private val shoulderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#3B4252")
    }
    private val markingWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(230, 244, 247, 252)
    }
    private val markingYellowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(225, 250, 204, 21)
    }
    private val edgeLightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(240, 253, 224, 71)
    }
    private val towBarMetalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#CBD5E1")
    }
    private val towBarRedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#DC2626")
    }
    private val cloudBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(235, 248, 251, 255)
    }
    private val cloudShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(215, 214, 226, 242)
    }
    private val drawRect = RectF()

    fun reset() {
        CompanionRuntimeBus.setMotionSensorDemand("runway_flight", false)
        CompanionRuntimeBus.setPlaneAirborne(false)
        scarf.reset()
        for (i in 0 until MAX_PUFFS) puffAge[i] = -1f
        cloudGlobalAlpha = 0f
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
        activeScale = scale
        val u = d * scale
        reEntrySide = 1

        act = Act.TOW_ONTO_RUNWAY
        actSec = 0f
        totalSec = 0f

        val groundPlaneY = metrics.floorY - 34f * u
        planeX = -110f * u
        planeY = groundPlaneY
        planePitchDeg = 0f
        propAngleDeg = 90f
        propSpeedDegPerSec = 0f
        gearExtended = 1f

        aceX = planeX + 54f * u
        aceY = metrics.floorY - 12f * u
        aceJumpOffsetY = 0f
        aceFacing = 1
        aceVisible = true
        towBarAttached = true
        towBarCarried = false
        walkCycleRad = 0f

        runwayAlpha = 0f
        runwayDropOffsetY = 24f * u
        runwayScrollPx = 0f
        runwaySpeedPx = 0f

        bodyYawSpring.snap(82f)
        headYawSpring.snap(68f)
        scarf.snapToAnchor(aceX - 2f * u, aceY - 21f * u, -1, 4.2f * u)

        // Seed scattered parallax cloud layers across high cruise sky corridor
        for (i in 0 until CLOUD_COUNT) {
            cloudX[i] = w * (0.05f + i.toFloat() / CLOUD_COUNT * 1.25f)
            cloudY[i] = h * (0.14f + Random.nextFloat() * 0.34f)
            cloudScale[i] = 0.72f + Random.nextFloat() * 0.95f
            cloudForeground[i] = (i % 4 == 0)
            cloudSpeedFactor[i] = if (cloudForeground[i]) 1.45f else (0.55f + (i % 3) * 0.25f)
        }

        val _unusedLedges = ledges
        val _unusedExit = exitSide
    }

    override fun update(dt: Float, metrics: ScreenMetrics): Boolean {
        val d = metrics.density.coerceAtLeast(1f)
        activeScale = CompanionRuntimeBus.effectiveCharacterScale
        val u = d * activeScale
        val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
        val h = metrics.heightPx.toFloat().coerceAtLeast(700f * d)

        actSec += dt
        totalSec += dt

        // Natural blinking
        blinkTimer -= dt
        if (blinkTimer <= 0f) {
            blinkTimer = 3.0f + (totalSec % 1.8f)
            blinkPulse = 0f
        }
        currentBlink = 0f
        if (blinkPulse >= 0f) {
            blinkPulse += dt
            if (blinkPulse >= 0.14f) blinkPulse = -1f
            else currentBlink = sin((blinkPulse / 0.14f) * Math.PI.toFloat()).coerceIn(0f, 1f)
        }

        val runwaySurfaceY = metrics.floorY - 12f * u
        val groundPlaneY = runwaySurfaceY - 22.5f * u

        var aceWalkSpeed = 0f
        var bodyYawTarget = if (aceFacing > 0) 82f else -82f
        var headYawTarget = if (aceFacing > 0) 70f else -70f
        var nearArmDeg = 18f
        var farArmDeg = -18f
        var expression = AceExpression.PROUD_PILOT

        when (act) {
            Act.TOW_ONTO_RUNWAY -> {
                val dur = 5.4f
                val p = (actSec / dur).coerceIn(0f, 1f)
                val ease = p * p * (3f - 2f * p)
                runwayAlpha = (actSec / 0.7f).coerceIn(0f, 1f)
                runwayDropOffsetY = (1f - (actSec / 0.7f).coerceIn(0f, 1f)) * 26f * u

                val targetPlaneX = w * 0.42f
                val startPlaneX = -110f * u
                val prevAceX = aceX
                planeX = startPlaneX + (targetPlaneX - startPlaneX) * ease
                planeY = groundPlaneY
                planePitchDeg = sin(p * 24f) * 0.4f
                gearExtended = 1f

                // Ace walks right ahead of nose, gripping tow bar behind him with near paw
                aceX = planeX + 54f * u
                aceY = runwaySurfaceY
                aceFacing = 1
                aceVisible = true
                towBarAttached = true
                towBarCarried = false
                aceWalkSpeed = abs(aceX - prevAceX) / dt.coerceAtLeast(0.008f)
                walkCycleRad += dt * (aceWalkSpeed / (11f * u)).coerceIn(0f, 14f)

                bodyYawTarget = 62f
                headYawTarget = if (p > 0.75f) -45f else 54f
                nearArmDeg = 32f // reaching slightly back gripping tow handle
                farArmDeg = -22f
                expression = if (p > 0.8f) AceExpression.BIG_GRIN else AceExpression.CHEERFUL

                if (p >= 1f) {
                    planeX = targetPlaneX
                    advanceAct(Act.STOW_TOWBAR_AND_BOARD)
                }
            }

            Act.STOW_TOWBAR_AND_BOARD -> {
                planeY = groundPlaneY
                planePitchDeg = 0f
                gearExtended = 1f
                runwayAlpha = 1f
                runwayDropOffsetY = 0f
                val noseX = planeX + 30f * u

                when {
                    actSec < 0.8f -> {
                        // Detach tow bar from front nosewheel
                        val q = (actSec / 0.8f).coerceIn(0f, 1f)
                        aceFacing = -1
                        aceX = (planeX + 54f * u) - q * (18f * u)
                        towBarAttached = q < 0.45f
                        towBarCarried = q >= 0.45f
                        bodyYawTarget = -72f
                        headYawTarget = -64f
                        nearArmDeg = -55f + q * 35f
                    }
                    actSec < 2.2f -> {
                        // Walk off left edge of runway to put tow bar away
                        val q = ((actSec - 0.8f) / 1.4f).coerceIn(0f, 1f)
                        aceFacing = -1
                        val startX = planeX + 36f * u
                        val offX = -28f * u
                        aceX = startX + (offX - startX) * q
                        towBarAttached = false
                        towBarCarried = true
                        walkCycleRad += dt * 11f
                        bodyYawTarget = -84f
                        headYawTarget = -78f
                        nearArmDeg = -18f
                    }
                    actSec < 3.4f -> {
                        // Trot back empty-handed onto runway beside cabin door
                        val q = ((actSec - 2.2f) / 1.2f).coerceIn(0f, 1f)
                        aceFacing = 1
                        val doorX = planeX - 4f * u
                        val offX = -28f * u
                        aceX = offX + (doorX - offX) * q
                        towBarAttached = false
                        towBarCarried = false
                        walkCycleRad += dt * 13f
                        bodyYawTarget = 84f
                        headYawTarget = 74f
                        expression = AceExpression.PROUD_PILOT
                    }
                    actSec < 4.2f -> {
                        // Climb into cockpit!
                        val q = ((actSec - 3.4f) / 0.8f).coerceIn(0f, 1f)
                        aceX = planeX - 4f * u
                        aceY = runwaySurfaceY - q * (18f * u)
                        aceJumpOffsetY = -sin(q * Math.PI.toFloat()) * 16f * u
                        nearArmDeg = -124f
                        expression = AceExpression.BIG_GRIN
                    }
                    else -> {
                        aceVisible = false
                        aceJumpOffsetY = 0f
                        advanceAct(Act.ENGINE_START_AND_ROLL)
                    }
                }
                val _unusedNose = noseX
            }

            Act.ENGINE_START_AND_ROLL -> {
                aceVisible = false
                runwayAlpha = 1f
                runwayDropOffsetY = 0f
                gearExtended = 1f

                if (actSec < 1.8f) {
                    // Engine cranks & catches with startup puffs
                    val ramp = (actSec / 1.8f).coerceIn(0f, 1f)
                    propSpeedDegPerSec = 240f + ramp * 1120f
                    planeY = groundPlaneY + sin(actSec * 38f) * 0.65f * u
                    runwaySpeedPx = 0f

                    puffCooldown -= dt
                    if (puffCooldown <= 0f) {
                        puffCooldown = 0.14f
                        spawnPuff(planeX - 30f * u, planeY + 4f * u)
                    }
                } else {
                    // Accelerate: runway rushes left under the Cardinal!
                    val rollSec = actSec - 1.8f
                    val rollP = (rollSec / 3.8f).coerceIn(0f, 1f)
                    val accelCurve = rollP * rollP * (1.8f - 0.8f * rollP)
                    propSpeedDegPerSec = 1360f
                    runwaySpeedPx = accelCurve * (560f * d)
                    runwayScrollPx += runwaySpeedPx * dt

                    planeX = w * 0.42f + accelCurve * (w * 0.10f)
                    // Subtle bump & nose rotation lightening near liftoff speed
                    val bump = sin(runwayScrollPx * 0.05f) * 0.8f * u * (1f - rollP * 0.6f)
                    planeY = groundPlaneY + bump
                    planePitchDeg = if (rollP > 0.72f) -((rollP - 0.72f) / 0.28f) * 9f else 0f

                    if (rollP >= 1f) {
                        advanceAct(Act.LIFTOFF_AND_EXIT)
                    }
                }
            }

            Act.LIFTOFF_AND_EXIT -> {
                CompanionRuntimeBus.setPlaneAirborne(true)
                val dur = 3.8f
                val p = (actSec / dur).coerceIn(0f, 1f)
                propSpeedDegPerSec = 1380f
                runwaySpeedPx = (560f + p * 220f) * d
                runwayScrollPx += runwaySpeedPx * dt

                // Runway drops cleanly down off screen as plane climbs
                runwayDropOffsetY = (p * 110f * u)
                runwayAlpha = (1f - (p / 0.65f)).coerceIn(0f, 1f)

                // Plane climbs, retracts tricycle landing gear cleanly, and exits right!
                val startX = w * 0.52f
                val endX = w + 140f * u
                planeX = startX + (endX - startX) * (p * p * (1.4f - 0.4f * p))
                val liftU = p * p
                planeY = groundPlaneY - liftU * (h * 0.48f)
                planePitchDeg = -14f - sin(p * Math.PI.toFloat()) * 4f
                gearExtended = (1f - ((p - 0.12f) / 0.35f)).coerceIn(0f, 1f)

                puffCooldown -= dt
                if (puffCooldown <= 0f) {
                    puffCooldown = 0.06f
                    spawnPuff(planeX - 32f * u, planeY + 4f * u)
                }

                if (p >= 1f) {
                    runwayAlpha = 0f
                    planeX = -150f * u
                    planeY = h * 0.31f
                    advanceAct(Act.HIGH_CLOUD_CRUISE)
                }
            }

            Act.HIGH_CLOUD_CRUISE -> {
                gearExtended = 0f
                planePitchDeg = sin(actSec * 1.4f) * 2.2f
                propSpeedDegPerSec = 1320f
                runwayAlpha = 0f

                // Fly smoothly onto higher middle-sky spot, then hold centered while clouds stream past
                val enterP = (actSec / 2.2f).coerceIn(0f, 1f)
                val enterEase = 1f - (1f - enterP) * (1f - enterP) * (1f - enterP)
                val centerX = w * 0.50f
                planeX = (-140f * u) + (centerX - (-140f * u)) * enterEase
                planeY = h * 0.31f + sin(actSec * 1.7f) * 7f * u

                cloudGlobalAlpha = (actSec / 1.4f).coerceIn(0f, 1f)
                // Stream multi-layer clouds rapidly from right to left to create follow-cam flight!
                val cruiseCloudSpeed = 165f * d
                for (i in 0 until CLOUD_COUNT) {
                    cloudX[i] -= cruiseCloudSpeed * cloudSpeedFactor[i] * dt
                    if (cloudX[i] < -95f * d) {
                        cloudX[i] = w + 95f * d + Random.nextFloat() * 65f * d
                        cloudY[i] = h * (0.14f + Random.nextFloat() * 0.35f)
                    }
                }

                puffCooldown -= dt
                if (puffCooldown <= 0f) {
                    puffCooldown = 0.045f
                    spawnPuff(planeX - 34f * u, planeY + 3f * u)
                }

                if (actSec >= 10.5f) {
                    advanceAct(Act.CRUISE_EXIT)
                }
            }

            Act.CRUISE_EXIT -> {
                val p = (actSec / 2.4f).coerceIn(0f, 1f)
                val ease = p * p
                propSpeedDegPerSec = 1380f
                cloudGlobalAlpha = (1f - p * 1.2f).coerceIn(0f, 1f)

                for (i in 0 until CLOUD_COUNT) {
                    cloudX[i] -= 180f * d * cloudSpeedFactor[i] * dt
                }

                planeX = (w * 0.50f) + (w * 0.72f) * ease
                planeY = h * 0.31f - p * (h * 0.10f)
                planePitchDeg = -8f * ease

                puffCooldown -= dt
                if (puffCooldown <= 0f) {
                    puffCooldown = 0.05f
                    spawnPuff(planeX - 34f * u, planeY + 3f * u)
                }

                if (p >= 1f) {
                    CompanionRuntimeBus.setPlaneAirborne(false)
                    return false
                }
            }
        }

        propAngleDeg = (propAngleDeg + propSpeedDegPerSec * dt) % 360f

        // Advance smoke puffs (drift left at runway/airstream speed during takeoff or cruise)
        val airDrift = if (act == Act.HIGH_CLOUD_CRUISE || act == Act.CRUISE_EXIT) {
            190f * d
        } else {
            max(16f * d, runwaySpeedPx * 0.75f)
        }
        for (i in 0 until MAX_PUFFS) {
            val age = puffAge[i]
            if (age >= 0f) {
                val nAge = age + dt
                if (nAge >= PUFF_LIFETIME) {
                    puffAge[i] = -1f
                } else {
                    puffAge[i] = nAge
                    puffX[i] -= airDrift * dt
                    puffY[i] -= 5f * d * dt
                }
            }
        }

        if (aceVisible) {
            val bodyYaw = bodyYawSpring.stepAngleDeg(bodyYawTarget, dt, omega = 9f, damping = 0.9f)
            val headYaw = headYawSpring.stepAngleDeg(headYawTarget, dt, omega = 10f, damping = 0.9f)
            pose.outfit = AceOutfit.AVIATOR
            pose.bodyYawDeg = bodyYaw
            pose.headYawDeg = headYaw
            pose.headPitchDeg = if (towBarAttached) 8f else 0f
            pose.headRollDeg = 0f
            pose.headNeckTiltDeg = 0f
            pose.torsoLeanDeg = if (towBarAttached && act == Act.TOW_ONTO_RUNWAY) 8f else 0f
            pose.squashX = 1f
            pose.squashY = 1f
            pose.isSeated = false
            pose.isAirborne = aceJumpOffsetY < -2f * u
            pose.strideFraction = if (aceWalkSpeed > 2f * u || act == Act.STOW_TOWBAR_AND_BOARD) {
                (sin(walkCycleRad) * 0.85f).coerceIn(-1f, 1f)
            } else 0f
            pose.backFootLiftDp = 0f
            pose.frontFootLiftDp = 0f
            pose.tailWagDeg = -18f + sin(totalSec * 9f) * 14f
            pose.earSwingDeg = 6f + sin(walkCycleRad) * 7f
            pose.blinkAmount = currentBlink
            pose.expression = expression
            pose.wearReadingGlasses = false
            pose.gogglesOverEyes = false
            pose.warmLightStrength = 0f
            pose.farArm.set(farArmDeg, 16f, 8.6f, true)
            pose.nearArm.set(nearArmDeg, 18f, 9.2f, true)

            scarf.update(
                dt = dt,
                anchorX = aceX - aceFacing * 2.2f * u,
                anchorY = aceY + aceJumpOffsetY - 21f * u,
                trailingDir = -aceFacing,
                density = d,
                scale = activeScale,
                windStrengthDpPerSec = 32f + (if (aceWalkSpeed > 5f) 42f else 0f),
                segmentLengthDp = 4.2f
            )
        }

        return true
    }

    override fun draw(canvas: Canvas, metrics: ScreenMetrics, scale: Float) {
        val d = metrics.density.coerceAtLeast(1f)
        val u = d * scale
        val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
        val mat = rig.materials
        mat.syncStrokeWidths(u)

        // 1. Far parallax clouds behind plane during high cruise
        if (cloudGlobalAlpha > 0.02f) {
            drawClouds(canvas, u, foregroundPass = false)
        }

        // 2. Asphalt Runway strip at bottom of screen
        if (runwayAlpha > 0.02f) {
            drawRunway(canvas, w, metrics.floorY, u)
        }

        // 3. Smoke puffs
        for (i in 0 until MAX_PUFFS) {
            val age = puffAge[i]
            if (age >= 0f) {
                biplaneRenderer.drawFluffySmokePuff(
                    canvas = canvas,
                    cx = puffX[i],
                    cy = puffY[i],
                    ageRatio = age / PUFF_LIFETIME,
                    flightDir = 1,
                    u = u * 0.9f
                )
            }
        }

        // 4. 2D Cessna 177 Cardinal RG (wheels down during tow & takeoff, retracted aloft)
        biplaneRenderer.drawBiplaneWithPilot(
            canvas = canvas,
            planeX = planeX,
            planeY = planeY,
            flightDir = 1,
            pitchDeg = planePitchDeg,
            propAngleDeg = propAngleDeg,
            earFlutterDeg = 0f,
            isSaluting = false,
            saluteWaveDeg = 0f,
            u = u,
            bankRollDeg = 0f,
            zDepthScale = 1f,
            gearExtended = gearExtended,
            propSpinFraction = (propSpeedDegPerSec / 900f).coerceIn(0f, 1f)
        )

        // 5. Tow Bar connecting Cardinal nosewheel hub to Ace's gripping hand
        if (towBarAttached || towBarCarried) {
            val gripX = aceX - aceFacing * 5.0f * u
            val gripY = aceY + aceJumpOffsetY - 11.5f * u
            val tipX: Float
            val tipY: Float
            if (towBarAttached) {
                tipX = planeX + 30.2f * u
                tipY = planeY + 21.8f * u
            } else {
                tipX = aceX + aceFacing * 18f * u
                tipY = gripY - 5f * u
            }
            towBarMetalPaint.strokeWidth = (2.4f * u).coerceAtLeast(1.8f)
            towBarRedPaint.strokeWidth = (2.6f * u).coerceAtLeast(1.9f)
            canvas.drawLine(tipX, tipY, gripX, gripY, towBarMetalPaint)
            // Signature red warning stripe sleeve in middle of tow bar + T-handle
            val midX0 = tipX + (gripX - tipX) * 0.25f
            val midY0 = tipY + (gripY - tipY) * 0.25f
            val midX1 = tipX + (gripX - tipX) * 0.72f
            val midY1 = tipY + (gripY - tipY) * 0.72f
            canvas.drawLine(midX0, midY0, midX1, midY1, towBarRedPaint)
            canvas.drawCircle(tipX, tipY, 2.2f * u, towBarRedPaint)
            canvas.drawLine(gripX, gripY - 2.2f * u, gripX, gripY + 2.2f * u, towBarRedPaint)
        }

        // 6. Ace character outside during towing / boarding
        if (aceVisible) {
            val drawY = aceY + aceJumpOffsetY
            canvas.save()
            canvas.translate(aceX, drawY)
            rig.drawBackAndTorso3D(canvas, pose, u)
            canvas.restore()

            scarf.draw(canvas, density = d, scale = scale, baseHalfWidthDp = 2.8f)

            canvas.save()
            canvas.translate(aceX, drawY)
            rig.drawCollarHeadAndFrontArm3D(canvas, pose, u)
            canvas.restore()
        }

        // 7. Foreground wispy clouds gliding across the nose during follow-cam cruise
        if (cloudGlobalAlpha > 0.02f) {
            drawClouds(canvas, u, foregroundPass = true)
        }
    }

    private fun drawRunway(canvas: Canvas, w: Float, floorY: Float, u: Float) {
        val a = (runwayAlpha * 255f).toInt().coerceIn(0, 255)
        val topY = floorY - 28f * u + runwayDropOffsetY
        val bottomY = floorY + 8f * u + runwayDropOffsetY
        val asphaltTop = topY + 4f * u
        val asphaltBot = bottomY - 3f * u

        shoulderPaint.alpha = a
        asphaltPaint.alpha = a
        markingYellowPaint.alpha = (runwayAlpha * 225f).toInt().coerceIn(0, 255)
        markingWhitePaint.alpha = (runwayAlpha * 235f).toInt().coerceIn(0, 255)
        edgeLightPaint.alpha = (runwayAlpha * 240f).toInt().coerceIn(0, 255)

        // Gravel shoulder & tarmac surface
        canvas.drawRect(0f, topY, w, bottomY, shoulderPaint)
        canvas.drawRect(0f, asphaltTop, w, asphaltBot, asphaltPaint)

        // Amber runway edge lines
        canvas.drawRect(0f, asphaltTop, w, asphaltTop + 1.8f * u, markingYellowPaint)
        canvas.drawRect(0f, asphaltBot - 1.8f * u, w, asphaltBot, markingYellowPaint)

        // Dashed scrolling white centerlines
        val centerY = (asphaltTop + asphaltBot) * 0.5f
        val dashPeriod = 54f * u
        val dashLen = 28f * u
        val offsetMod = ((runwayScrollPx % dashPeriod) + dashPeriod) % dashPeriod
        var x = -offsetMod
        while (x < w + dashPeriod) {
            drawRect.set(x, centerY - 1.4f * u, x + dashLen, centerY + 1.4f * u)
            canvas.drawRect(drawRect, markingWhitePaint)
            // Runway edge lights synced to tarmac scroll
            canvas.drawCircle(x + dashLen * 0.5f, topY + 2.2f * u, 1.8f * u, edgeLightPaint)
            canvas.drawCircle(x + dashLen * 0.5f, bottomY - 2.0f * u, 1.8f * u, edgeLightPaint)
            x += dashPeriod
        }
    }

    private fun drawClouds(canvas: Canvas, u: Float, foregroundPass: Boolean) {
        val bodyA = ((if (foregroundPass) 145f else 225f) * cloudGlobalAlpha).toInt().coerceIn(0, 255)
        val shadowA = ((if (foregroundPass) 115f else 195f) * cloudGlobalAlpha).toInt().coerceIn(0, 255)
        cloudBodyPaint.alpha = bodyA
        cloudShadowPaint.alpha = shadowA

        for (i in 0 until CLOUD_COUNT) {
            if (cloudForeground[i] != foregroundPass) continue
            val cx = cloudX[i]
            val cy = cloudY[i]
            val s = cloudScale[i] * u
            // Multi-puff cartoon cloud cluster
            canvas.drawCircle(cx - 16f * s, cy + 5f * s, 12f * s, cloudShadowPaint)
            canvas.drawCircle(cx + 16f * s, cy + 5f * s, 11.5f * s, cloudShadowPaint)
            canvas.drawCircle(cx, cy + 7f * s, 14f * s, cloudShadowPaint)

            canvas.drawCircle(cx - 17f * s, cy + 1f * s, 11.5f * s, cloudBodyPaint)
            canvas.drawCircle(cx + 16f * s, cy + 1.5f * s, 11f * s, cloudBodyPaint)
            canvas.drawCircle(cx - 5f * s, cy - 6f * s, 14.5f * s, cloudBodyPaint)
            canvas.drawCircle(cx + 8f * s, cy - 4f * s, 12.5f * s, cloudBodyPaint)
        }
    }

    private fun spawnPuff(x: Float, y: Float) {
        puffX[nextPuffIdx] = x
        puffY[nextPuffIdx] = y
        puffAge[nextPuffIdx] = 0f
        nextPuffIdx = (nextPuffIdx + 1) % MAX_PUFFS
    }

    private fun advanceAct(next: Act) {
        act = next
        actSec = 0f
    }

    companion object {
        private const val MAX_PUFFS = 28
        private const val PUFF_LIFETIME = 1.6f
        private const val CLOUD_COUNT = 12
    }
}
