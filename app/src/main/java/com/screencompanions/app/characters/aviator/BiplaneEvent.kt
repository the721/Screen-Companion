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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class BiplaneEvent : SpecialEventController {

    private val cockpitScarf = ScarfPhysics(nodeCount = 6)

    private var flightDir: Int = 1
    private var planeX: Float = 0f
    private var planeY: Float = 0f
    private var baseAltitudeY: Float = 0f
    private var pitchDeg: Float = 0f
    private var elapsedSec: Float = 0f
    private var propAngleDeg: Float = 0f
    private var activeScale: Float = 1f

    private val puffX = FloatArray(MAX_PUFFS)
    private val puffY = FloatArray(MAX_PUFFS)
    private val puffAge = FloatArray(MAX_PUFFS) { -1f }
    private val puffPhase = FloatArray(MAX_PUFFS)
    private var nextPuffIndex = 0
    private var puffSpawnTimer = 0f

    override var reEntrySide: Int = 1
        private set

    private val fuselagePath = Path()
    private val tailFinPath = Path()

    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1F2430")
    }
    private val strutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#3B2818")
    }
    private val fuselageRedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#D62828")
    }
    private val fuselageShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#A4161A")
    }
    private val wingRedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E63946")
    }
    private val wingCreamTrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFF3B0")
    }
    private val cowlBrassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E9C46A")
    }
    private val roundelNavyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#1D3557")
    }
    private val furWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F9FAFB")
    }
    private val earBlackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#22252A")
    }
    private val helmetLeatherPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#7F4F24")
    }
    private val lensCyanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#A8DADC")
    }
    private val propBlurPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(90, 238, 244, 250)
    }
    private val smokeShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#CBD5E1")
    }
    private val smokeCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F8FAFC")
    }

    fun reset() {
        cockpitScarf.reset()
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
        val margin = 92f * unit

        flightDir = if (exitSide < 0) 1 else -1
        reEntrySide = if (flightDir > 0) 1 else -1

        baseAltitudeY = chooseScenicAirspaceY(metrics, ledges)
        planeX = if (flightDir > 0) -margin else metrics.widthPx + margin
        planeY = baseAltitudeY
        pitchDeg = 0f
        elapsedSec = 0f
        propAngleDeg = 0f
        puffSpawnTimer = 0f

        for (i in 0 until MAX_PUFFS) {
            puffAge[i] = -1f
        }

        val collarX = planeX - flightDir * (7.5f * unit)
        val collarY = planeY - (10f * unit)
        cockpitScarf.snapToAnchor(
            anchorX = collarX,
            anchorY = collarY,
            trailingDir = -flightDir,
            segmentLengthPx = 4.8f * unit
        )
    }

    override fun update(dt: Float, metrics: ScreenMetrics): Boolean {
        val d = metrics.density.coerceAtLeast(1f)
        activeScale = CompanionRuntimeBus.characterScale.value
        val unit = d * activeScale

        elapsedSec += dt
        propAngleDeg = (propAngleDeg + dt * 960f) % 360f

        val cruiseSpeedPx = CRUISE_SPEED_DP_PER_SEC * d
        val vx = flightDir * cruiseSpeedPx
        planeX += vx * dt

        val waveAmp = 11f * d
        val waveFreq = 1.45f
        val progress = (planeX / metrics.widthPx.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        val saluteClimb = if (progress in 0.34f..0.68f) {
            -sin(((progress - 0.34f) / 0.34f) * Math.PI.toFloat()) * (9f * d)
        } else {
            0f
        }

        val targetY = baseAltitudeY + sin(elapsedSec * waveFreq) * waveAmp + saluteClimb
        val vy = (targetY - planeY) / dt.coerceAtLeast(0.008f)
        planeY = targetY

        val targetPitch = Math.toDegrees(atan2(vy.toDouble(), abs(vx).toDouble())).toFloat()
            .coerceIn(-10f, 10f)
        pitchDeg += (targetPitch - pitchDeg) * (dt * 7f).coerceAtMost(1f)

        puffSpawnTimer += dt
        if (puffSpawnTimer >= PUFF_SPAWN_INTERVAL_SEC) {
            puffSpawnTimer = 0f
            puffX[nextPuffIndex] = planeX - flightDir * (34f * unit)
            puffY[nextPuffIndex] = planeY + (4.5f * unit)
            puffAge[nextPuffIndex] = 0f
            puffPhase[nextPuffIndex] = Random.nextFloat() * 6.28f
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
                    puffX[i] -= flightDir * (10f * d) * dt
                    val curlY = (-6.5f + sin(nextAge * 3.8f + puffPhase[i]) * 4.5f) * d
                    puffY[i] += curlY * dt
                }
            }
        }

        val collarWorldX = planeX - flightDir * (6.5f * unit)
        val collarWorldY = planeY - (9.5f * unit)

        cockpitScarf.update(
            dt = dt,
            anchorX = collarWorldX,
            anchorY = collarWorldY,
            trailingDir = -flightDir,
            density = d,
            scale = activeScale,
            windStrengthDpPerSec = 95f,
            segmentLengthDp = 4.8f
        )

        val exitMargin = 135f * unit
        return if (flightDir > 0) {
            planeX <= metrics.widthPx + exitMargin
        } else {
            planeX >= -exitMargin
        }
    }

    override fun draw(canvas: Canvas, metrics: ScreenMetrics, scale: Float) {
        val d = metrics.density.coerceAtLeast(1f)
        val u = d * scale
        outlinePaint.strokeWidth = (1.55f * u).coerceAtLeast(1.5f)
        strutPaint.strokeWidth = (1.8f * u).coerceAtLeast(1.6f)

        for (step in 0 until MAX_PUFFS) {
            val idx = (nextPuffIndex + step) % MAX_PUFFS
            val age = puffAge[idx]
            if (age >= 0f) {
                val t = (age / PUFF_LIFETIME_SEC).coerceIn(0f, 1f)
                val fade = (1f - t) * (1f - t * 0.45f)
                val radius = (2.8f + 7.8f * t) * u

                smokeShadowPaint.alpha = (fade * 145f).toInt().coerceIn(0, 255)
                smokeCorePaint.alpha = (fade * 205f).toInt().coerceIn(0, 255)

                canvas.drawCircle(puffX[idx], puffY[idx] + 1.2f * u, radius, smokeShadowPaint)
                canvas.drawCircle(
                    puffX[idx] + flightDir * (0.8f * u),
                    puffY[idx] - 0.8f * u,
                    radius * 0.86f,
                    smokeCorePaint
                )
            }
        }

        cockpitScarf.draw(canvas, density = d, scale = scale, baseHalfWidthDp = 2.7f)

        canvas.save()
        canvas.translate(planeX, planeY)
        canvas.scale(flightDir.toFloat(), 1f)
        canvas.rotate(pitchDeg)

        canvas.drawLine(4f * u, 7f * u, 9f * u, 18f * u, strutPaint)
        canvas.drawLine(-4f * u, 7f * u, 7f * u, 18f * u, strutPaint)
        canvas.drawCircle(8f * u, 19.5f * u, 5.2f * u, earBlackPaint)
        canvas.drawCircle(8f * u, 19.5f * u, 5.2f * u, outlinePaint)
        canvas.drawCircle(8f * u, 19.5f * u, 2.1f * u, wingCreamTrimPaint)

        tailFinPath.reset()
        tailFinPath.moveTo(-36f * u, -2f * u)
        tailFinPath.lineTo(-44f * u, -15.5f * u)
        tailFinPath.lineTo(-33f * u, -14.2f * u)
        tailFinPath.lineTo(-27f * u, -2f * u)
        tailFinPath.close()
        canvas.drawPath(tailFinPath, fuselageShadePaint)
        canvas.drawPath(tailFinPath, outlinePaint)

        fuselagePath.reset()
        fuselagePath.moveTo(-40f * u, -2f * u)
        fuselagePath.lineTo(22f * u, -9f * u)
        fuselagePath.quadTo(30f * u, -9f * u, 30f * u, 0f)
        fuselagePath.quadTo(30f * u, 9f * u, 20f * u, 9f * u)
        fuselagePath.lineTo(-39f * u, 4f * u)
        fuselagePath.close()
        canvas.drawPath(fuselagePath, fuselageRedPaint)
        canvas.drawRoundRect(-36f * u, 1.8f * u, 22f * u, 7.8f * u, 3f * u, 3f * u, fuselageShadePaint)
        canvas.drawPath(fuselagePath, outlinePaint)

        canvas.drawCircle(-19f * u, 0.8f * u, 4.8f * u, furWhitePaint)
        canvas.drawCircle(-19f * u, 0.8f * u, 3.5f * u, roundelNavyPaint)
        canvas.drawCircle(-19f * u, 0.8f * u, 1.5f * u, fuselageRedPaint)

        canvas.drawRoundRect(21.5f * u, -8.5f * u, 30.5f * u, 8.5f * u, 3.5f * u, 3.5f * u, cowlBrassPaint)
        canvas.drawRoundRect(21.5f * u, -8.5f * u, 30.5f * u, 8.5f * u, 3.5f * u, 3.5f * u, outlinePaint)

        val progress = (planeX / metrics.widthPx.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        val isSaluting = progress in 0.34f..0.68f
        drawPilotAceInCockpit(canvas, u, isSaluting)

        canvas.drawRoundRect(-11f * u, 4.5f * u, 19f * u, 9.8f * u, 2.6f * u, 2.6f * u, wingRedPaint)
        canvas.drawRoundRect(-9.5f * u, 5.2f * u, 17.5f * u, 6.8f * u, 1f * u, 1f * u, wingCreamTrimPaint)
        canvas.drawRoundRect(-11f * u, 4.5f * u, 19f * u, 9.8f * u, 2.6f * u, 2.6f * u, outlinePaint)

        canvas.drawLine(-6f * u, -18f * u, -5f * u, 5f * u, strutPaint)
        canvas.drawLine(13f * u, -18f * u, 12f * u, 5f * u, strutPaint)

        canvas.drawRoundRect(-14f * u, -23.5f * u, 23f * u, -17.5f * u, 3f * u, 3f * u, wingRedPaint)
        canvas.drawRoundRect(-12f * u, -22.5f * u, 21f * u, -20.8f * u, 1f * u, 1f * u, wingCreamTrimPaint)
        canvas.drawRoundRect(-14f * u, -23.5f * u, 23f * u, -17.5f * u, 3f * u, 3f * u, outlinePaint)

        canvas.drawOval(31.5f * u, -16f * u, 35.5f * u, 16f * u, propBlurPaint)
        val bladeHalfSpan = cos(Math.toRadians(propAngleDeg.toDouble())).toFloat() * 15f * u
        canvas.drawLine(33.5f * u, -bladeHalfSpan, 33.5f * u, bladeHalfSpan, strutPaint)
        canvas.drawCircle(32.5f * u, 0f, 2.4f * u, cowlBrassPaint)
        canvas.drawCircle(32.5f * u, 0f, 2.4f * u, outlinePaint)

        canvas.restore()
    }

    private fun drawPilotAceInCockpit(canvas: Canvas, u: Float, isSaluting: Boolean) {
        canvas.drawRoundRect(-8.5f * u, -11.5f * u, 3.5f * u, -7f * u, 2f * u, 2f * u, fuselageShadePaint)
        canvas.drawRoundRect(-8.5f * u, -11.5f * u, 3.5f * u, -7f * u, 2f * u, 2f * u, outlinePaint)

        canvas.drawOval(-8.5f * u, -22f * u, 4.5f * u, -10f * u, furWhitePaint)
        canvas.drawOval(-8.5f * u, -22f * u, 4.5f * u, -10f * u, outlinePaint)

        canvas.drawRoundRect(0.5f * u, -18.5f * u, 10.5f * u, -11.8f * u, 3.5f * u, 3.5f * u, furWhitePaint)
        canvas.drawRoundRect(0.5f * u, -18.5f * u, 10.5f * u, -11.8f * u, 3.5f * u, 3.5f * u, outlinePaint)
        canvas.drawOval(-2.5f * u, -19.5f * u, 3.5f * u, -11.5f * u, furWhitePaint)

        canvas.drawOval(8.8f * u, -17.8f * u, 12.0f * u, -14.8f * u, earBlackPaint)

        canvas.drawArc(-8.8f * u, -22.8f * u, 4.2f * u, -11f * u, 165f, 195f, true, helmetLeatherPaint)
        canvas.drawArc(-8.8f * u, -22.8f * u, 4.2f * u, -11f * u, 165f, 195f, true, outlinePaint)

        canvas.drawRoundRect(0.2f * u, -20.2f * u, 5.2f * u, -16.2f * u, 1.4f * u, 1.4f * u, cowlBrassPaint)
        canvas.drawRoundRect(0.2f * u, -20.2f * u, 5.2f * u, -16.2f * u, 1.4f * u, 1.4f * u, outlinePaint)
        canvas.drawRoundRect(1.1f * u, -19.5f * u, 4.4f * u, -16.9f * u, 1f * u, 1f * u, lensCyanPaint)

        val earFlutter = sin(elapsedSec * 18f) * 1.2f * u
        canvas.save()
        canvas.translate(-5.5f * u, -15.5f * u)
        canvas.rotate(-68f)
        canvas.drawOval(-2.6f * u, 0f, 2.6f * u, 10.5f * u + earFlutter, earBlackPaint)
        canvas.drawOval(-2.6f * u, 0f, 2.6f * u, 10.5f * u + earFlutter, outlinePaint)
        canvas.restore()

        if (isSaluting) {
            val waveAngle = -28f + sin(elapsedSec * 12f) * 20f
            canvas.save()
            canvas.translate(-1f * u, -9.5f * u)
            canvas.rotate(waveAngle)
            canvas.drawRoundRect(-2.1f * u, -9.5f * u, 2.1f * u, 0.5f * u, 2f * u, 2f * u, furWhitePaint)
            canvas.drawRoundRect(-2.1f * u, -9.5f * u, 2.1f * u, 0.5f * u, 2f * u, 2f * u, outlinePaint)
            canvas.restore()
        }
    }

    private fun chooseScenicAirspaceY(
        metrics: ScreenMetrics,
        ledges: List<PlatformLedge>
    ): Float {
        val h = metrics.heightPx.toFloat().coerceAtLeast(600f)
        val minY = h * 0.18f
        val maxY = h * 0.54f

        if (ledges.isEmpty()) {
            return minY + Random.nextFloat() * (maxY - minY)
        }

        var bestY = h * 0.30f
        var bestClearance = -1f
        for (i in 0..4) {
            val candidateY = minY + (maxY - minY) * (i / 4f) +
                (Random.nextFloat() - 0.5f) * (18f * metrics.density)
            val nearestDist = ledges.minOf { abs(it.bounds.centerY() - candidateY) }
            if (nearestDist > bestClearance) {
                bestClearance = nearestDist
                bestY = candidateY
            }
        }
        return bestY.coerceIn(minY, maxY)
    }

    companion object {
        private const val CRUISE_SPEED_DP_PER_SEC = 48f
        private const val MAX_PUFFS = 28
        private const val PUFF_SPAWN_INTERVAL_SEC = 0.065f
        private const val PUFF_LIFETIME_SEC = 2.15f
    }
}
