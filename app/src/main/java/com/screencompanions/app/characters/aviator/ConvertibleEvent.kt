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

    private val driverScarf = ScarfPhysics(nodeCount = 6)

    private var initialDir: Int = 1
    private var driveDir: Int = 1
    private var currentPassIdx: Int = 0
    private var carX: Float = 0f
    private var carY: Float = 0f
    private var currentSpeedPx: Float = 0f
    private var elapsedSec: Float = 0f
    private var wheelAngleDeg: Float = 0f
    private var activeScale: Float = 1f

    private val puffX = FloatArray(MAX_PUFFS)
    private val puffY = FloatArray(MAX_PUFFS)
    private val puffAge = FloatArray(MAX_PUFFS) { -1f }
    private var nextPuffIndex = 0
    private var puffTimer = 0f

    override var reEntrySide: Int = 1
        private set

    private val bodyPath = Path()
    private val bodyLowerShadowPath = Path()
    private val fenderGlossPath = Path()
    private val headlightBeamPath = Path()

    private val inkOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1C1A19")
    }
    private val inkDetailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1C1A19")
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(65, 15, 23, 42)
    }
    // Glossy Cherry-Red Vintage Convertible matching 1000026105.jpg!
    private val cherryRedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#D62828")
    }
    private val cherryDarkShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#94161A")
    }
    private val cherrySpecularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#FF7A7A")
    }
    private val chromeBasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#CBD5E1")
    }
    private val chromeGleamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F8FAFC")
    }
    private val seatTanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#B87B4B")
    }
    private val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(190, 165, 216, 235)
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
    private val tireDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#221F20")
    }
    private val whitewallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F8F9FA")
    }
    private val puffPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E2E8F0")
    }
    private val hornArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#FFD166")
    }

    fun reset() {
        driverScarf.reset()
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
        // Pass 3 (index 2) finishes in +initialDir, so Ace exits on +initialDir side!
        reEntrySide = if (initialDir > 0) 1 else -1

        carX = if (driveDir > 0) -margin else metrics.widthPx + margin
        carY = metrics.floorY
        currentSpeedPx = 0f
        elapsedSec = 0f
        wheelAngleDeg = 0f
        puffTimer = 0f

        for (i in 0 until MAX_PUFFS) {
            puffAge[i] = -1f
        }

        val _unused = ledges
        snapScarf(unit)
    }

    override fun update(dt: Float, metrics: ScreenMetrics): Boolean {
        val d = metrics.density.coerceAtLeast(1f)
        activeScale = CompanionRuntimeBus.characterScale.value
        val unit = d * activeScale

        elapsedSec += dt
        if (elapsedSec >= TOTAL_DRIVE_DURATION_SEC) {
            return false
        }

        val passLen = TOTAL_DRIVE_DURATION_SEC / 3f // 22 seconds per pass
        val newPass = (elapsedSec / passLen).toInt().coerceIn(0, 2)
        val localT = (elapsedSec - newPass * passLen).coerceIn(0f, passLen)
        val newDir = if (newPass % 2 == 0) initialDir else -initialDir

        val switchedPass = newPass != currentPassIdx
        currentPassIdx = newPass
        driveDir = newDir

        val margin = 88f * unit
        val startX = if (driveDir > 0) -margin else metrics.widthPx + margin
        val endX = if (driveDir > 0) metrics.widthPx + margin else -margin
        val stopX = if (newPass == 0) {
            metrics.widthPx * 0.44f
        } else {
            metrics.widthPx * 0.56f
        }

        val prevCarX = carX
        carY = metrics.floorY

        carX = if (newPass < 2) {
            // Passes 1 & 2: Drive in (0..7.5s) -> Scenic idling stop & wave (7.5..14.5s) -> Accelerate out (14.5..22s)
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
            // Pass 3: Smooth uninterrupted 22-second sunset cruise across the screen!
            val p = localT / passLen
            startX + (endX - startX) * p
        }

        if (switchedPass) {
            currentSpeedPx = 0f
            snapScarf(unit)
        } else {
            currentSpeedPx = abs(carX - prevCarX) / dt.coerceAtLeast(0.008f)
            val wheelRadiusPx = (8.2f * unit).coerceAtLeast(4f)
            val deltaRad = (currentSpeedPx * dt) / wheelRadiusPx
            wheelAngleDeg = (wheelAngleDeg + Math.toDegrees(deltaRad.toDouble()).toFloat()) % 360f
        }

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
            segmentLengthDp = 4.6f
        )

        return true
    }

    override fun draw(canvas: Canvas, metrics: ScreenMetrics, scale: Float) {
        val d = metrics.density.coerceAtLeast(1f)
        val u = d * scale
        inkOuterPaint.strokeWidth = (1.80f * u).coerceAtLeast(1.55f)
        inkDetailPaint.strokeWidth = (1.05f * u).coerceAtLeast(0.95f)
        cherrySpecularPaint.strokeWidth = (1.8f * u).coerceAtLeast(1.4f)
        glassGlintPaint.strokeWidth = (1.25f * u).coerceAtLeast(1.0f)
        hornArcPaint.strokeWidth = (1.7f * u).coerceAtLeast(1.4f)

        // 1. Putt-putt exhaust rings
        for (i in 0 until MAX_PUFFS) {
            val age = puffAge[i]
            if (age >= 0f) {
                val t = (age / PUFF_LIFETIME_SEC).coerceIn(0f, 1f)
                puffPaint.alpha = ((1f - t) * 165f).toInt().coerceIn(0, 255)
                val r = (2.2f + 5.0f * t) * u
                canvas.drawCircle(puffX[i], puffY[i], r, puffPaint)
            }
        }

        // 2. Crisp road contact shadow
        canvas.drawOval(
            carX - 33f * u,
            carY - 2.8f * u,
            carX + 33f * u,
            carY + 2.5f * u,
            shadowPaint
        )

        // 3. Wind-blown red scarf streaming over rear trunk deck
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

        // 4. Sculpted Glossy Cherry-Red Convertible Body & Driver Ace
        canvas.save()
        canvas.translate(carX, carY + bounceY)
        canvas.scale(driveDir.toFloat(), 1f)

        // Warm headlight beam ahead of roadster
        headlightBeamPath.reset()
        headlightBeamPath.moveTo(31.5f * u, -14.2f * u)
        headlightBeamPath.lineTo(56f * u, -19.5f * u)
        headlightBeamPath.lineTo(56f * u, -5.5f * u)
        headlightBeamPath.close()
        canvas.drawPath(headlightBeamPath, headlightBeamPaint)

        // Playful comic horn "BEEP! BEEP!" sound arcs during Pass 2 stop!
        if (isHonking) {
            canvas.drawArc(34f * u, -20f * u, 41f * u, -11f * u, -45f, 90f, false, hornArcPaint)
            canvas.drawArc(37f * u, -22.5f * u, 46f * u, -8.5f * u, -45f, 90f, false, hornArcPaint)
        }

        // Tan leather seat back & dark steering column/wheel
        canvas.drawRoundRect(-13.8f * u, -24.5f * u, -5.8f * u, -14.0f * u, 2.8f * u, 2.8f * u, seatTanPaint)
        canvas.drawRoundRect(-13.8f * u, -24.5f * u, -5.8f * u, -14.0f * u, 2.8f * u, 2.8f * u, inkOuterPaint)
        canvas.drawLine(9.0f * u, -14.5f * u, 4.8f * u, -21.5f * u, inkOuterPaint)
        canvas.drawOval(3.0f * u, -23.8f * u, 7.2f * u, -18.5f * u, inkOuterPaint)

        // Illustrated Ace behind the wheel!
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
            hasSteeringArm = true
        )
        canvas.restore()

        // Angled chrome-framed glass windshield with white reflection glints
        canvas.save()
        canvas.translate(11.8f * u, -17.2f * u)
        canvas.rotate(-25f)
        canvas.drawRoundRect(-2.0f * u, -11.0f * u, 2.0f * u, 1.2f * u, 1.4f * u, 1.4f * u, glassPaint)
        canvas.drawLine(-0.5f * u, -9.0f * u, 0.8f * u, -3.5f * u, glassGlintPaint)
        canvas.drawRoundRect(-2.0f * u, -11.0f * u, 2.0f * u, 1.2f * u, 1.4f * u, 1.4f * u, inkOuterPaint)
        canvas.restore()

        // Curvy Cherry-Red Vintage Roadster Shell (matches 1000026105.jpg!)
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
        canvas.drawPath(bodyPath, cherryRedPaint)

        // Sculpted deep-crimson lower rocker & wheel-arch cel-shading
        bodyLowerShadowPath.reset()
        bodyLowerShadowPath.moveTo(-30.5f * u, -10.2f * u)
        bodyLowerShadowPath.quadTo(0f, -9.2f * u, 31.2f * u, -10.0f * u)
        bodyLowerShadowPath.lineTo(30.2f * u, -6.5f * u)
        bodyLowerShadowPath.lineTo(-30.0f * u, -6.5f * u)
        bodyLowerShadowPath.close()
        canvas.drawPath(bodyLowerShadowPath, cherryDarkShadePaint)

        // Curved glossy paint highlight along front & rear fenders
        fenderGlossPath.reset()
        fenderGlossPath.moveTo(14.5f * u, -16.2f * u)
        fenderGlossPath.quadTo(24.5f * u, -16.2f * u, 28.8f * u, -12.6f * u)
        canvas.drawPath(fenderGlossPath, cherrySpecularPaint)
        canvas.drawLine(-28.2f * u, -15.8f * u, -16.0f * u, -15.4f * u, cherrySpecularPaint)

        // Door seam, chrome side trim spear & chrome handle
        canvas.drawLine(-7.5f * u, -14.0f * u, -7.5f * u, -7.2f * u, inkDetailPaint)
        canvas.drawLine(8.2f * u, -14.0f * u, 8.2f * u, -7.2f * u, inkDetailPaint)
        canvas.drawRoundRect(-27.5f * u, -12.2f * u, 26.5f * u, -10.8f * u, 1f * u, 1f * u, chromeGleamPaint)
        canvas.drawRoundRect(-27.5f * u, -12.2f * u, 26.5f * u, -10.8f * u, 1f * u, 1f * u, inkDetailPaint)
        canvas.drawRoundRect(-4.8f * u, -13.4f * u, -0.5f * u, -11.8f * u, 1f * u, 1f * u, chromeGleamPaint)
        canvas.drawRoundRect(-4.8f * u, -13.4f * u, -0.5f * u, -11.8f * u, 1f * u, 1f * u, inkDetailPaint)

        canvas.drawPath(bodyPath, inkOuterPaint)

        // Chrome-bezel front headlight & rear ruby taillight
        canvas.drawOval(28.5f * u, -16.8f * u, 32.8f * u, -11.6f * u, chromeGleamPaint)
        canvas.drawOval(29.3f * u, -16.0f * u, 32.4f * u, -12.4f * u, headlightPaint)
        canvas.drawOval(28.5f * u, -16.8f * u, 32.8f * u, -11.6f * u, inkOuterPaint)

        canvas.drawOval(-32.8f * u, -16.8f * u, -29.8f * u, -12.8f * u, cherryRedPaint)
        canvas.drawOval(-32.8f * u, -16.8f * u, -29.8f * u, -12.8f * u, inkOuterPaint)

        // Wrap-around front & rear chrome bumpers + chrome exhaust tip
        canvas.drawRoundRect(-35.2f * u, -10.0f * u, -30.5f * u, -7.8f * u, 1.2f * u, 1.2f * u, chromeBasePaint)
        canvas.drawRoundRect(-35.2f * u, -10.0f * u, -30.5f * u, -7.8f * u, 1.2f * u, 1.2f * u, inkDetailPaint)

        canvas.drawRoundRect(28.2f * u, -9.5f * u, 34.4f * u, -5.8f * u, 2.2f * u, 2.2f * u, chromeBasePaint)
        canvas.drawRoundRect(28.8f * u, -9.1f * u, 33.8f * u, -7.5f * u, 1.4f * u, 1.4f * u, chromeGleamPaint)
        canvas.drawRoundRect(28.2f * u, -9.5f * u, 34.4f * u, -5.8f * u, 2.2f * u, 2.2f * u, inkOuterPaint)

        canvas.drawRoundRect(-34.2f * u, -9.5f * u, -28.0f * u, -5.8f * u, 2.2f * u, 2.2f * u, chromeBasePaint)
        canvas.drawRoundRect(-33.6f * u, -9.1f * u, -28.6f * u, -7.5f * u, 1.4f * u, 1.4f * u, chromeGleamPaint)
        canvas.drawRoundRect(-34.2f * u, -9.5f * u, -28.0f * u, -5.8f * u, 2.2f * u, 2.2f * u, inkOuterPaint)

        canvas.restore()

        // 5. Chunky Whitewall / Spoked Chrome Wheels planted on metrics.floorY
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
        canvas.drawCircle(centerX, centerY, radius, tireDarkPaint)
        canvas.drawCircle(centerX, centerY, radius, inkOuterPaint)
        canvas.drawCircle(centerX, centerY, radius * 0.66f, whitewallPaint)
        canvas.drawCircle(centerX, centerY, radius * 0.66f, inkDetailPaint)
        canvas.drawCircle(centerX, centerY, radius * 0.40f, chromeGleamPaint)
        canvas.drawCircle(centerX, centerY, radius * 0.40f, inkDetailPaint)

        for (s in 0..2) {
            val rad = Math.toRadians((wheelAngleDeg + s * 60f).toDouble())
            val sx = cos(rad).toFloat() * (radius * 0.58f)
            val sy = sin(rad).toFloat() * (radius * 0.58f)
            canvas.drawLine(centerX - sx, centerY - sy, centerX + sx, centerY + sy, inkDetailPaint)
        }
        canvas.drawCircle(centerX, centerY, radius * 0.16f, cherryRedPaint)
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
            segmentLengthPx = 4.6f * unit
        )
    }

    companion object {
        private const val TOTAL_DRIVE_DURATION_SEC = 66f
        private const val MAX_PUFFS = 16
        private const val PUFF_LIFETIME_SEC = 1.05f
    }
}
