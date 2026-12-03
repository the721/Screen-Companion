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

class ConvertibleEvent : SpecialEventController {

    private val driverScarf = ScarfPhysics(nodeCount = 6)

    private var driveDir: Int = 1
    private var carX: Float = 0f
    private var carY: Float = 0f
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
    private val covePath = Path()
    private val headlightBeamPath = Path()

    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1F2430")
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(58, 15, 23, 42)
    }
    private val carTealPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#2A9D8F")
    }
    private val carTealShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#1E7268")
    }
    private val creamCovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFF8E7")
    }
    private val chromePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E2E8F0")
    }
    private val seatTanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#C68B59")
    }
    private val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(175, 168, 218, 220)
    }
    private val headlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFE066")
    }
    private val headlightBeamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(46, 255, 230, 128)
    }
    private val taillightRedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E63946")
    }
    private val tireDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#22252A")
    }
    private val furWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F9FAFB")
    }
    private val helmetLeatherPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#7F4F24")
    }
    private val brassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E9C46A")
    }
    private val puffPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E2E8F0")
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
        val margin = 82f * unit

        driveDir = if (exitSide < 0) 1 else -1
        reEntrySide = if (driveDir > 0) 1 else -1

        carX = if (driveDir > 0) -margin else metrics.widthPx + margin
        carY = metrics.floorY
        elapsedSec = 0f
        wheelAngleDeg = 0f
        puffTimer = 0f

        for (i in 0 until MAX_PUFFS) {
            puffAge[i] = -1f
        }

        val collarX = carX - driveDir * (6f * unit)
        val collarY = carY - (22.5f * unit)
        driverScarf.snapToAnchor(
            anchorX = collarX,
            anchorY = collarY,
            trailingDir = -driveDir,
            segmentLengthPx = 4.6f * unit
        )
    }

    override fun update(dt: Float, metrics: ScreenMetrics): Boolean {
        val d = metrics.density.coerceAtLeast(1f)
        activeScale = CompanionRuntimeBus.characterScale.value
        val unit = d * activeScale

        elapsedSec += dt
        wheelAngleDeg = (wheelAngleDeg + dt * 520f) % 360f

        val speedPx = DRIVE_SPEED_DP_PER_SEC * d
        carX += driveDir * speedPx * dt
        carY = metrics.floorY

        puffTimer += dt
        if (puffTimer >= 0.14f) {
            puffTimer = 0f
            puffX[nextPuffIndex] = carX - driveDir * (33f * unit)
            puffY[nextPuffIndex] = carY - (6.5f * unit)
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
                    puffX[i] -= driveDir * (12f * d) * dt
                    puffY[i] -= (9f * d) * dt
                }
            }
        }

        val bounceY = -abs(sin(elapsedSec * 15f)) * 1.1f * unit
        val collarWorldX = carX - driveDir * (5.5f * unit)
        val collarWorldY = carY - (22.5f * unit) + bounceY

        driverScarf.update(
            dt = dt,
            anchorX = collarWorldX,
            anchorY = collarWorldY,
            trailingDir = -driveDir,
            density = d,
            scale = activeScale,
            windStrengthDpPerSec = 82f,
            segmentLengthDp = 4.6f
        )

        val exitMargin = 105f * unit
        return if (driveDir > 0) {
            carX <= metrics.widthPx + exitMargin
        } else {
            carX >= -exitMargin
        }
    }

    override fun draw(canvas: Canvas, metrics: ScreenMetrics, scale: Float) {
        val d = metrics.density.coerceAtLeast(1f)
        val u = d * scale
        outlinePaint.strokeWidth = (1.55f * u).coerceAtLeast(1.5f)

        for (i in 0 until MAX_PUFFS) {
            val age = puffAge[i]
            if (age >= 0f) {
                val t = (age / PUFF_LIFETIME_SEC).coerceIn(0f, 1f)
                puffPaint.alpha = ((1f - t) * 155f).toInt().coerceIn(0, 255)
                val r = (2.2f + 4.8f * t) * u
                canvas.drawCircle(puffX[i], puffY[i], r, puffPaint)
            }
        }

        canvas.drawOval(
            carX - 31f * u,
            carY - 2.8f * u,
            carX + 31f * u,
            carY + 2.4f * u,
            shadowPaint
        )

        driverScarf.draw(canvas, density = d, scale = scale, baseHalfWidthDp = 2.6f)

        val bounceY = -abs(sin(elapsedSec * 15f)) * 1.1f * u
        val progress = (carX / metrics.widthPx.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        val isWaving = progress in 0.34f..0.68f

        canvas.save()
        canvas.translate(carX, carY + bounceY)
        canvas.scale(driveDir.toFloat(), 1f)

        headlightBeamPath.reset()
        headlightBeamPath.moveTo(31f * u, -13.5f * u)
        headlightBeamPath.lineTo(54f * u, -19f * u)
        headlightBeamPath.lineTo(54f * u, -5f * u)
        headlightBeamPath.close()
        canvas.drawPath(headlightBeamPath, headlightBeamPaint)

        canvas.drawRoundRect(-13f * u, -24f * u, -5.5f * u, -14f * u, 2.5f * u, 2.5f * u, seatTanPaint)
        canvas.drawRoundRect(-13f * u, -24f * u, -5.5f * u, -14f * u, 2.5f * u, 2.5f * u, outlinePaint)
        canvas.drawLine(8.5f * u, -15f * u, 4.5f * u, -21.5f * u, outlinePaint)
        canvas.drawOval(2.8f * u, -23.5f * u, 6.8f * u, -18.5f * u, outlinePaint)

        drawDriverAce(canvas, u, isWaving)

        canvas.save()
        canvas.translate(11.5f * u, -17.5f * u)
        canvas.rotate(-24f)
        canvas.drawRoundRect(-1.8f * u, -10.5f * u, 1.8f * u, 1f * u, 1.2f * u, 1.2f * u, glassPaint)
        canvas.drawRoundRect(-1.8f * u, -10.5f * u, 1.8f * u, 1f * u, 1.2f * u, 1.2f * u, outlinePaint)
        canvas.restore()

        bodyPath.reset()
        bodyPath.moveTo(-30f * u, -7.5f * u)
        bodyPath.lineTo(-31f * u, -17.5f * u)
        bodyPath.lineTo(-14f * u, -16.5f * u)
        bodyPath.lineTo(-11f * u, -14.5f * u)
        bodyPath.lineTo(10f * u, -14.5f * u)
        bodyPath.lineTo(13f * u, -17.5f * u)
        bodyPath.quadTo(30.5f * u, -17.5f * u, 31f * u, -8.5f * u)
        bodyPath.lineTo(29f * u, -6.5f * u)
        bodyPath.lineTo(-29f * u, -6.5f * u)
        bodyPath.close()
        canvas.drawPath(bodyPath, carTealPaint)

        canvas.drawRoundRect(-29f * u, -9.2f * u, 29f * u, -6.5f * u, 1.5f * u, 1.5f * u, carTealShadePaint)

        covePath.reset()
        covePath.moveTo(-28f * u, -14.2f * u)
        covePath.quadTo(-6f * u, -14.2f * u, 6f * u, -11.0f * u)
        covePath.quadTo(-8f * u, -9.5f * u, -28f * u, -10.5f * u)
        covePath.close()
        canvas.drawPath(covePath, creamCovePaint)
        canvas.drawPath(covePath, outlinePaint)

        canvas.drawPath(bodyPath, outlinePaint)
        canvas.drawRoundRect(-3f * u, -13.2f * u, 2.2f * u, -11.6f * u, 1f * u, 1f * u, chromePaint)
        canvas.drawRoundRect(-3f * u, -13.2f * u, 2.2f * u, -11.6f * u, 1f * u, 1f * u, outlinePaint)

        canvas.drawOval(28.2f * u, -16.0f * u, 32.0f * u, -11.5f * u, headlightPaint)
        canvas.drawOval(28.2f * u, -16.0f * u, 32.0f * u, -11.5f * u, outlinePaint)

        canvas.drawOval(-32.0f * u, -16.8f * u, -29.2f * u, -13.0f * u, taillightRedPaint)
        canvas.drawOval(-32.0f * u, -16.8f * u, -29.2f * u, -13.0f * u, outlinePaint)

        canvas.drawRoundRect(27.5f * u, -9.2f * u, 33.2f * u, -5.8f * u, 2f * u, 2f * u, chromePaint)
        canvas.drawRoundRect(27.5f * u, -9.2f * u, 33.2f * u, -5.8f * u, 2f * u, 2f * u, outlinePaint)

        canvas.drawRoundRect(-33.2f * u, -9.2f * u, -27.5f * u, -5.8f * u, 2f * u, 2f * u, chromePaint)
        canvas.drawRoundRect(-33.2f * u, -9.2f * u, -27.5f * u, -5.8f * u, 2f * u, 2f * u, outlinePaint)

        canvas.restore()

        canvas.save()
        canvas.translate(carX, carY)
        canvas.scale(driveDir.toFloat(), 1f)
        drawWhitewallWheel(canvas, centerX = -17.5f * u, centerY = -7.4f * u, radius = 7.4f * u)
        drawWhitewallWheel(canvas, centerX = 17.5f * u, centerY = -7.4f * u, radius = 7.4f * u)
        canvas.restore()
    }

    private fun drawDriverAce(canvas: Canvas, u: Float, isWaving: Boolean) {
        canvas.drawOval(-7.8f * u, -23.5f * u, 2.8f * u, -13.0f * u, furWhitePaint)
        canvas.drawOval(-7.8f * u, -23.5f * u, 2.8f * u, -13.0f * u, outlinePaint)
        canvas.drawRoundRect(-7.5f * u, -24.2f * u, 3.0f * u, -20.5f * u, 2f * u, 2f * u, taillightRedPaint)
        canvas.drawRoundRect(-7.5f * u, -24.2f * u, 3.0f * u, -20.5f * u, 2f * u, 2f * u, outlinePaint)

        canvas.drawRoundRect(-1.5f * u, -21.2f * u, 5.5f * u, -18.0f * u, 1.8f * u, 1.8f * u, furWhitePaint)
        canvas.drawRoundRect(-1.5f * u, -21.2f * u, 5.5f * u, -18.0f * u, 1.8f * u, 1.8f * u, outlinePaint)

        canvas.drawOval(-8.5f * u, -35.5f * u, 4.5f * u, -22.5f * u, furWhitePaint)
        canvas.drawOval(-8.5f * u, -35.5f * u, 4.5f * u, -22.5f * u, outlinePaint)
        canvas.drawRoundRect(0.5f * u, -31.8f * u, 10.8f * u, -24.5f * u, 3.6f * u, 3.6f * u, furWhitePaint)
        canvas.drawRoundRect(0.5f * u, -31.8f * u, 10.8f * u, -24.5f * u, 3.6f * u, 3.6f * u, outlinePaint)
        canvas.drawOval(-2.2f * u, -32.5f * u, 3.5f * u, -24.2f * u, furWhitePaint)

        canvas.drawOval(8.8f * u, -31.0f * u, 12.2f * u, -27.8f * u, tireDarkPaint)
        canvas.drawOval(0.8f * u, -31.6f * u, 2.5f * u, -29.4f * u, tireDarkPaint)

        canvas.drawArc(-8.8f * u, -36.2f * u, 4.5f * u, -24.5f * u, 165f, 198f, true, helmetLeatherPaint)
        canvas.drawArc(-8.8f * u, -36.2f * u, 4.5f * u, -24.5f * u, 165f, 198f, true, outlinePaint)
        canvas.drawRoundRect(0.2f * u, -35.0f * u, 5.4f * u, -31.2f * u, 1.4f * u, 1.4f * u, brassPaint)
        canvas.drawRoundRect(0.2f * u, -35.0f * u, 5.4f * u, -31.2f * u, 1.4f * u, 1.4f * u, outlinePaint)

        val earBob = sin(elapsedSec * 16f) * 1.4f * u
        canvas.save()
        canvas.translate(-5.2f * u, -28.5f * u)
        canvas.rotate(-54f)
        canvas.drawOval(-2.6f * u, 0f, 2.6f * u, 10.2f * u + earBob, tireDarkPaint)
        canvas.drawOval(-2.6f * u, 0f, 2.6f * u, 10.2f * u + earBob, outlinePaint)
        canvas.restore()

        if (isWaving) {
            val waveAngle = -135f + sin(elapsedSec * 12f) * 22f
            canvas.save()
            canvas.translate(-3.5f * u, -22.5f * u)
            canvas.rotate(waveAngle)
            canvas.drawRoundRect(-2.0f * u, 0f, 2.0f * u, 9.2f * u, 2f * u, 2f * u, furWhitePaint)
            canvas.drawRoundRect(-2.0f * u, 0f, 2.0f * u, 9.2f * u, 2f * u, 2f * u, outlinePaint)
            canvas.restore()
        }
    }

    private fun drawWhitewallWheel(
        canvas: Canvas,
        centerX: Float,
        centerY: Float,
        radius: Float
    ) {
        canvas.drawCircle(centerX, centerY, radius, tireDarkPaint)
        canvas.drawCircle(centerX, centerY, radius, outlinePaint)
        canvas.drawCircle(centerX, centerY, radius * 0.66f, furWhitePaint)
        canvas.drawCircle(centerX, centerY, radius * 0.38f, chromePaint)
        canvas.drawCircle(centerX, centerY, radius * 0.38f, outlinePaint)

        val rad = Math.toRadians(wheelAngleDeg.toDouble())
        val spokeX = cos(rad).toFloat() * (radius * 0.56f)
        val spokeY = sin(rad).toFloat() * (radius * 0.56f)
        canvas.drawLine(
            centerX - spokeX,
            centerY - spokeY,
            centerX + spokeX,
            centerY + spokeY,
            outlinePaint
        )
    }

    companion object {
        private const val DRIVE_SPEED_DP_PER_SEC = 56f
        private const val MAX_PUFFS = 14
        private const val PUFF_LIFETIME_SEC = 0.95f
    }
}
