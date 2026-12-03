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
import kotlin.math.sin

class ConvertibleEvent(
    private val rig: AceCartoonRig = AceCartoonRig()
) : SpecialEventController {

    private val driverScarf = ScarfPhysics(nodeCount = 7)
    private val headYawSpring = SpringScalar(70f)
    private val suspPitchSpring = SpringScalar(0f)

    private var initialDir: Int = 1
    private var driveDir: Int = 1
    private var currentPassIdx: Int = 0
    private var carX: Float = 0f
    private var carY: Float = 0f
    private var currentSpeedPx: Float = 0f
    private var prevSpeedPx: Float = 0f
    private var elapsedSec: Float = 0f
    private var wheelAngleDeg: Float = 0f
    private var activeScale: Float = 1f
    private var blinkTimerSec: Float = 2.4f
    private var blinkPulseSec: Float = -1f
    private var currentBlink: Float = 0f

    private val puffX = FloatArray(MAX_PUFFS)
    private val puffY = FloatArray(MAX_PUFFS)
    private val puffAge = FloatArray(MAX_PUFFS) { -1f }
    private var nextPuffIndex = 0
    private var puffTimer = 0f

    override var reEntrySide: Int = 1
        private set

    private val bodyPath = Path()
    private val fenderGlossPath = Path()
    private val headlightBeamPath = Path()

    private val seatTanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#B87B4B")
    }
    private val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(185, 172, 222, 242)
    }
    private val glassGlintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#FFFFFF")
    }
    private val headlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFE066")
    }
    private val headlightBeamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(46, 255, 232, 132)
    }
    private val whitewallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F8F9FA")
    }
    private val hornArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#FFD166")
    }
    private val crimsonTrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#B91C1C")
    }

    fun reset() {
        driverScarf.reset()
        headYawSpring.snap(70f)
        suspPitchSpring.snap(0f)
        for (i in 0 until MAX_PUFFS) {
            puffAge[i] = -1f
        }
    }

    override fun start(
        exitSide: Int,
        metrics: ScreenMetrics,
        ledges: List<PlatformLedge>,
        scale: Float
    ) {
        val d = metrics.density.coerceAtLeast(1f)
        activeScale = scale
        val unit = d * scale
        val margin = 86f * unit

        initialDir = if (exitSide < 0) 1 else -1
        driveDir = initialDir
        currentPassIdx = 0
        reEntrySide = if (initialDir > 0) 1 else -1

        carX = if (driveDir > 0) -margin else metrics.widthPx + margin
        carY = metrics.floorY
        currentSpeedPx = 0f
        prevSpeedPx = 0f
        elapsedSec = 0f
        wheelAngleDeg = 0f
        puffTimer = 0f
        headYawSpring.snap(70f)
        suspPitchSpring.snap(0f)

        for (i in 0 until MAX_PUFFS) {
            puffAge[i] = -1f
        }

        val _unused = ledges
        snapScarf(unit)
    }

    override fun update(dt: Float, metrics: ScreenMetrics): Boolean {
        val d = metrics.density.coerceAtLeast(1f)
        activeScale = CompanionRuntimeBus.effectiveCharacterScale
        val unit = d * activeScale

        elapsedSec += dt
        if (elapsedSec >= TOTAL_DRIVE_DURATION_SEC) {
            return false
        }

        // Natural driver blink
        blinkTimerSec -= dt
        if (blinkTimerSec <= 0f) {
            blinkTimerSec = 3.0f + (elapsedSec % 2.0f)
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

        val passLen = TOTAL_DRIVE_DURATION_SEC / 3f
        val newPass = (elapsedSec / passLen).toInt().coerceIn(0, 2)
        val localT = (elapsedSec - newPass * passLen).coerceIn(0f, passLen)
        val newDir = if (newPass % 2 == 0) initialDir else -initialDir

        val switchedPass = newPass != currentPassIdx
        currentPassIdx = newPass
        driveDir = newDir

        val margin = 88f * unit
        val startX = if (driveDir > 0) -margin else metrics.widthPx + margin
        val endX = if (driveDir > 0) metrics.widthPx + margin else -margin
        val stopX = if (newPass == 0) metrics.widthPx * 0.44f else metrics.widthPx * 0.56f

        val prevCarX = carX
        carY = metrics.floorY

        carX = if (newPass < 2) {
            when {
                localT < 7.5f -> {
                    val p = smoothStep(localT / 7.5f)
                    startX + (stopX - startX) * p
                }
                localT < 14.5f -> stopX
                else -> {
                    val p = smoothStep((localT - 14.5f) / 7.5f)
                    stopX + (endX - stopX) * p
                }
            }
        } else {
            val p = localT / passLen
            startX + (endX - startX) * p
        }

        if (switchedPass) {
            currentSpeedPx = 0f
            prevSpeedPx = 0f
            suspPitchSpring.snap(0f)
            snapScarf(unit)
        } else {
            prevSpeedPx = currentSpeedPx
            currentSpeedPx = abs(carX - prevCarX) / dt.coerceAtLeast(0.008f)
            val accel = (currentSpeedPx - prevSpeedPx) / dt.coerceAtLeast(0.01f)
            // Nose lifts slightly on acceleration (-pitch), dips softly on braking (+pitch)
            val targetSuspPitch = (-accel / (420f * d)).coerceIn(-2.8f, 2.8f)
            suspPitchSpring.step(targetSuspPitch, dt, omega = 8.5f, damping = 0.65f)

            val wheelRadiusPx = (8.2f * unit).coerceAtLeast(4f)
            val deltaRad = (currentSpeedPx * dt) / wheelRadiusPx
            wheelAngleDeg = (wheelAngleDeg + Math.toDegrees(deltaRad.toDouble()).toFloat()) % 360f
        }

        val isParkedWave = currentPassIdx < 2 && localT in 8.0f..14.0f
        val isCruiseWave = currentPassIdx == 2 && localT in 7.0f..15.0f
        val isWaving = isParkedWave || isCruiseWave
        headYawSpring.stepAngleDeg(if (isWaving) 24f else 68f, dt, omega = 9.5f, damping = 0.88f)

        val puffInterval = if (currentSpeedPx > 12f * d) 0.13f else 0.28f
        puffTimer += dt
        if (puffTimer >= puffInterval) {
            puffTimer = 0f
            puffX[nextPuffIndex] = carX - driveDir * (35f * unit)
            puffY[nextPuffIndex] = carY - (7.0f * unit)
            puffAge[nextPuffIndex] = 0f
            nextPuffIndex = (nextPuffIndex + 1) % MAX_PUFFS
        }

        for (i in 0 until MAX_PUFFS) {
            val age = puffAge[i]
            if (age >= 0f) {
                val nextAge = age + dt
                if (nextAge >= PUFF_LIFETIME_SEC) {
                    puffAge[i] = -1f
                } else {
                    puffAge[i] = nextAge
                    puffX[i] -= driveDir * (10f * d) * dt
                    puffY[i] -= (8.5f * d) * dt
                }
            }
        }

        val isMoving = currentSpeedPx > 8f * d
        val bounceY = if (isMoving) {
            -abs(sin(elapsedSec * 15f)) * 1.15f * unit
        } else {
            sin(elapsedSec * 22f) * 0.45f * unit
        }

        val collarWorldX = carX - driveDir * (5.2f * unit)
        val collarWorldY = carY - (23.2f * unit) + bounceY

        driverScarf.update(
            dt = dt,
            anchorX = collarWorldX,
            anchorY = collarWorldY,
            trailingDir = -driveDir,
            density = d,
            scale = activeScale,
            windStrengthDpPerSec = if (isMoving) 86f else 34f,
            segmentLengthDp = 4.5f
        )

        return true
    }

    override fun draw(canvas: Canvas, metrics: ScreenMetrics, scale: Float) {
        val d = metrics.density.coerceAtLeast(1f)
        val u = d * scale
        val mat = rig.materials
        mat.syncStrokeWidths(u)
        glassGlintPaint.strokeWidth = (1.25f * u).coerceAtLeast(1.0f)
        hornArcPaint.strokeWidth = (1.7f * u).coerceAtLeast(1.4f)

        // 1. Feathered exhaust smoke puffs
        for (i in 0 until MAX_PUFFS) {
            val age = puffAge[i]
            if (age >= 0f) {
                val t = (age / PUFF_LIFETIME_SEC).coerceIn(0f, 1f)
                val r = (2.8f + 5.6f * t) * u
                mat.drawRadialGlow(canvas, puffX[i], puffY[i], r, r, mat.smokePuffPaint, ((1f - t) * 185f).toInt())
            }
        }

        // 2. Feathered radial road contact shadow
        mat.drawSoftShadow(canvas, carX, carY + 0.5f * u, 36f * u, 3.6f * u, 1.05f)

        // 3. Wind-blown 3D red scarf streaming over rear trunk deck
        driverScarf.draw(canvas, density = d, scale = scale, baseHalfWidthDp = 2.7f)

        val isMoving = currentSpeedPx > 8f * d
        val bounceY = if (isMoving) {
            -abs(sin(elapsedSec * 15f)) * 1.15f * u
        } else {
            sin(elapsedSec * 22f) * 0.45f * u
        }

        val passLen = TOTAL_DRIVE_DURATION_SEC / 3f
        val localT = elapsedSec % passLen
        val isParkedWave = currentPassIdx < 2 && localT in 8.0f..14.0f
        val isCruiseWave = currentPassIdx == 2 && localT in 7.0f..15.0f
        val isWaving = isParkedWave || isCruiseWave
        val isHonking = currentPassIdx == 1 && (localT in 8.6f..9.2f || localT in 9.5f..10.1f)

        // 4. Sculpted Glossy Cherry-Red Convertible Body with 3D far wheels/headlight & suspension pitch
        canvas.save()
        canvas.translate(carX, carY + bounceY)
        canvas.scale(driveDir.toFloat(), 1f)

        // Far-side tires tucked slightly behind chassis for 3D perspective
        mat.configureSphere(mat.velvetBlackPaint, -14.8f * u, -8.4f * u, 7.2f * u, 7.2f * u)
        canvas.drawCircle(-14.8f * u, -8.4f * u, 7.2f * u, mat.velvetBlackPaint)
        mat.configureSphere(mat.velvetBlackPaint, 21.6f * u, -8.4f * u, 7.2f * u, 7.2f * u)
        canvas.drawCircle(21.6f * u, -8.4f * u, 7.2f * u, mat.velvetBlackPaint)

        canvas.rotate(suspPitchSpring.value, 0f, -8f * u)

        // Warm headlight beam ahead of roadster
        headlightBeamPath.reset()
        headlightBeamPath.moveTo(31.5f * u, -14.2f * u)
        headlightBeamPath.lineTo(56f * u, -19.5f * u)
        headlightBeamPath.lineTo(56f * u, -5.5f * u)
        headlightBeamPath.close()
        canvas.drawPath(headlightBeamPath, headlightBeamPaint)

        if (isHonking) {
            canvas.drawArc(34f * u, -20f * u, 41f * u, -11f * u, -45f, 90f, false, hornArcPaint)
            canvas.drawArc(37f * u, -22.5f * u, 46f * u, -8.5f * u, -45f, 90f, false, hornArcPaint)
        }

        // Far windshield pillar & far headlight peeking in 3D
        canvas.drawLine(14.5f * u, -17.5f * u, 11.8f * u, -27.2f * u, mat.inkInnerPaint)
        canvas.drawOval(26.0f * u, -18.0f * u, 29.8f * u, -14.0f * u, headlightPaint)
        canvas.drawOval(26.0f * u, -18.0f * u, 29.8f * u, -14.0f * u, mat.inkInnerPaint)

        // Tan leather seat back & dark steering column/wheel
        canvas.drawRoundRect(-13.8f * u, -24.5f * u, -5.8f * u, -14.0f * u, 2.8f * u, 2.8f * u, seatTanPaint)
        canvas.drawRoundRect(-13.8f * u, -24.5f * u, -5.8f * u, -14.0f * u, 2.8f * u, 2.8f * u, mat.inkOuterPaint)
        canvas.drawLine(9.0f * u, -14.5f * u, 4.8f * u, -21.5f * u, mat.inkOuterPaint)
        canvas.drawOval(3.0f * u, -23.8f * u, 7.2f * u, -18.5f * u, mat.inkOuterPaint)

        // Illustrated Ace behind the wheel with smooth 3D head turn toward viewer when waving!
        canvas.save()
        canvas.translate(-2.4f * u, -13.2f * u)
        canvas.scale(0.92f, 0.92f)
        rig.drawVehicleBustAce(
            canvas = canvas,
            u = u,
            expression = if (isWaving) AceExpression.BIG_GRIN else AceExpression.PROUD_PILOT,
            earSwingDeg = if (isMoving) 48f + sin(elapsedSec * 16f) * 8f else 12f,
            isWaving = isWaving,
            waveAngleDeg = -134f + sin(elapsedSec * 11f) * 22f,
            hasSteeringArm = true,
            headYawDeg = headYawSpring.value,
            headPitchDeg = if (isWaving) -4f else 0f,
            blinkAmount = currentBlink
        )
        canvas.restore()

        // Angled near chrome-framed windshield with reflection streak
        canvas.save()
        canvas.translate(11.8f * u, -17.2f * u)
        canvas.rotate(-25f)
        canvas.drawRoundRect(-2.0f * u, -11.0f * u, 2.0f * u, 1.2f * u, 1.4f * u, 1.4f * u, glassPaint)
        canvas.drawLine(-0.5f * u, -9.0f * u, 0.8f * u, -3.5f * u, glassGlintPaint)
        canvas.drawRoundRect(-2.0f * u, -11.0f * u, 2.0f * u, 1.2f * u, 1.4f * u, 1.4f * u, mat.inkOuterPaint)
        canvas.restore()

        // Glossy Cherry-Red Vintage Roadster Shell with volumetric cylinder gradient
        bodyPath.reset()
        bodyPath.moveTo(-31.2f * u, -7.2f * u)
        bodyPath.cubicTo(-32.8f * u, -12.5f * u, -32.2f * u, -17.8f * u, -27.5f * u, -17.8f * u)
        bodyPath.lineTo(-13.8f * u, -17.0f * u)
        bodyPath.quadTo(-11.5f * u, -14.2f * u, -8.5f * u, -14.2f * u)
        bodyPath.lineTo(9.5f * u, -14.2f * u)
        bodyPath.quadTo(11.8f * u, -17.8f * u, 15.2f * u, -18.0f * u)
        bodyPath.cubicTo(24.5f * u, -18.2f * u, 31.8f * u, -16.2f * u, 32.0f * u, -8.5f * u)
        bodyPath.lineTo(30.2f * u, -6.5f * u)
        bodyPath.lineTo(-30.0f * u, -6.5f * u)
        bodyPath.close()

        mat.configureLinear(mat.scarletCylinderPaint, 0f, -18.2f * u, 0f, -6.5f * u)
        canvas.drawPath(bodyPath, mat.scarletCylinderPaint)

        fenderGlossPath.reset()
        fenderGlossPath.moveTo(14.5f * u, -16.2f * u)
        fenderGlossPath.quadTo(24.5f * u, -16.2f * u, 28.8f * u, -12.6f * u)
        canvas.drawPath(fenderGlossPath, mat.scarletSpecularPaint)
        canvas.drawLine(-28.2f * u, -15.8f * u, -16.0f * u, -15.4f * u, mat.scarletSpecularPaint)

        // Door seam, multi-stop chrome side trim & door handle
        canvas.drawLine(-7.5f * u, -14.0f * u, -7.5f * u, -7.2f * u, mat.inkInnerPaint)
        canvas.drawLine(8.2f * u, -14.0f * u, 8.2f * u, -7.2f * u, mat.inkInnerPaint)
        mat.configureLinear(mat.chromePaint, 0f, -12.2f * u, 0f, -10.8f * u)
        canvas.drawRoundRect(-27.5f * u, -12.2f * u, 26.5f * u, -10.8f * u, 1f * u, 1f * u, mat.chromePaint)
        canvas.drawRoundRect(-27.5f * u, -12.2f * u, 26.5f * u, -10.8f * u, 1f * u, 1f * u, mat.inkInnerPaint)
        canvas.drawRoundRect(-4.8f * u, -13.4f * u, -0.5f * u, -11.8f * u, 1f * u, 1f * u, mat.chromePaint)
        canvas.drawRoundRect(-4.8f * u, -13.4f * u, -0.5f * u, -11.8f * u, 1f * u, 1f * u, mat.inkInnerPaint)

        // Wheel-well shadow wells & curved fenders so wheels tuck realistically under roadster arches
        canvas.drawArc(-27.2f * u, -16.2f * u, -9.2f * u, 0.2f * u, 180f, 180f, true, mat.velvetBlackPaint)
        canvas.drawArc(9.2f * u, -16.2f * u, 27.2f * u, 0.2f * u, 180f, 180f, true, mat.velvetBlackPaint)

        canvas.drawPath(bodyPath, mat.inkOuterPaint)

        // Glossy raised chrome wheel-arch trims
        canvas.drawArc(-27.6f * u, -16.8f * u, -8.8f * u, 0.4f * u, 185f, 170f, false, mat.chromeStrokePaint)
        canvas.drawArc(8.8f * u, -16.8f * u, 27.6f * u, 0.4f * u, 185f, 170f, false, mat.chromeStrokePaint)

        // Chrome-bezel front headlight & rear ruby taillight
        mat.configureLinear(mat.chromePaint, 30f * u, -16.8f * u, 30f * u, -11.6f * u)
        canvas.drawOval(28.5f * u, -16.8f * u, 32.8f * u, -11.6f * u, mat.chromePaint)
        canvas.drawOval(29.3f * u, -16.0f * u, 32.4f * u, -12.4f * u, headlightPaint)
        canvas.drawOval(28.5f * u, -16.8f * u, 32.8f * u, -11.6f * u, mat.inkOuterPaint)

        canvas.drawOval(-32.8f * u, -16.8f * u, -29.8f * u, -12.8f * u, crimsonTrimPaint)
        canvas.drawOval(-32.8f * u, -16.8f * u, -29.8f * u, -12.8f * u, mat.inkOuterPaint)

        // Wrap-around chrome bumpers + exhaust tip
        mat.configureLinear(mat.chromePaint, 0f, -10.0f * u, 0f, -5.8f * u)
        canvas.drawRoundRect(-35.2f * u, -10.0f * u, -30.5f * u, -7.8f * u, 1.2f * u, 1.2f * u, mat.chromePaint)
        canvas.drawRoundRect(-35.2f * u, -10.0f * u, -30.5f * u, -7.8f * u, 1.2f * u, 1.2f * u, mat.inkInnerPaint)

        canvas.drawRoundRect(28.2f * u, -9.5f * u, 34.4f * u, -5.8f * u, 2.2f * u, 2.2f * u, mat.chromePaint)
        canvas.drawRoundRect(28.2f * u, -9.5f * u, 34.4f * u, -5.8f * u, 2.2f * u, 2.2f * u, mat.inkOuterPaint)

        canvas.drawRoundRect(-34.2f * u, -9.5f * u, -28.0f * u, -5.8f * u, 2.2f * u, 2.2f * u, mat.chromePaint)
        canvas.drawRoundRect(-34.2f * u, -9.5f * u, -28.0f * u, -5.8f * u, 2.2f * u, 2.2f * u, mat.inkOuterPaint)

        canvas.restore()

        // 5. Volumetric Whitewall / Spoked Chrome Wheels planted on metrics.floorY
        canvas.save()
        canvas.translate(carX, carY)
        canvas.scale(driveDir.toFloat(), 1f)
        drawRoadsterWheel(canvas, centerX = -18.2f * u, centerY = -8.2f * u, radius = 8.2f * u)
        drawRoadsterWheel(canvas, centerX = 18.2f * u, centerY = -8.2f * u, radius = 8.2f * u)
        canvas.restore()
    }

    private fun drawRoadsterWheel(
        canvas: Canvas,
        centerX: Float,
        centerY: Float,
        radius: Float
    ) {
        val mat = rig.materials
        mat.configureSphere(mat.velvetBlackPaint, centerX, centerY, radius, radius)
        canvas.drawCircle(centerX, centerY, radius, mat.velvetBlackPaint)
        canvas.drawCircle(centerX, centerY, radius, mat.inkOuterPaint)
        canvas.drawCircle(centerX, centerY, radius * 0.66f, whitewallPaint)
        canvas.drawCircle(centerX, centerY, radius * 0.66f, mat.inkInnerPaint)

        mat.configureLinear(mat.chromePaint, centerX, centerY - radius * 0.40f, centerX, centerY + radius * 0.40f)
        canvas.drawCircle(centerX, centerY, radius * 0.40f, mat.chromePaint)
        canvas.drawCircle(centerX, centerY, radius * 0.40f, mat.inkInnerPaint)

        for (s in 0..2) {
            val rad = Math.toRadians((wheelAngleDeg + s * 60f).toDouble())
            val sx = cos(rad).toFloat() * (radius * 0.58f)
            val sy = sin(rad).toFloat() * (radius * 0.58f)
            canvas.drawLine(centerX - sx, centerY - sy, centerX + sx, centerY + sy, mat.inkInnerPaint)
        }
        canvas.drawCircle(centerX, centerY, radius * 0.16f, crimsonTrimPaint)
    }

    private fun smoothStep(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    private fun snapScarf(unit: Float) {
        driverScarf.snapToAnchor(
            anchorX = carX - driveDir * (5.2f * unit),
            anchorY = carY - (23.2f * unit),
            trailingDir = -driveDir,
            segmentLengthPx = 4.5f * unit
        )
    }

    companion object {
        private const val TOTAL_DRIVE_DURATION_SEC = 66f
        private const val MAX_PUFFS = 16
        private const val PUFF_LIFETIME_SEC = 1.05f
    }
}
