package com.screencompanions.app.characters.aviator

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.screencompanions.app.engine.ActorSnapshot
import com.screencompanions.app.engine.LadderRenderInfo
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class AviatorActivities {

    private val flameOuterPath = Path()
    private val flameInnerPath = Path()
    private val lampConePath = Path()
    private val netPath = Path()
    private val starPath = Path()

    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1F2430")
    }
    private val woodRailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#B07D48")
    }
    private val woodRungPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#D4A373")
    }
    private val logBrownPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#6F4518")
    }
    private val stoneGreyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#64748B")
    }
    private val fireGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(55, 255, 168, 52)
    }
    private val flameOrangePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F77F00")
    }
    private val flameYellowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FCBF49")
    }
    private val marshmallowWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFFDF7")
    }
    private val brassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#D9A05B")
    }
    private val shadeCreamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FDF0D5")
    }
    private val lampGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(58, 255, 226, 138)
    }
    private val bookCoverPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#2A6F97")
    }
    private val pageWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FAF8F5")
    }
    private val bikeFramePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#2B9348")
    }
    private val tireDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#22252A")
    }
    private val rimLightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#E2E8F0")
    }
    private val backboardWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F8FAFC")
    }
    private val rimOrangePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F35B04")
    }
    private val ballOrangePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#EE6C4D")
    }
    private val netWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#F1F5F9")
    }
    private val starGoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFD166")
    }
    private val burstRayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#FFD166")
    }

    fun drawLadder(
        canvas: Canvas,
        info: LadderRenderInfo,
        snapshot: ActorSnapshot,
        floorY: Float,
        u: Float
    ) {
        outlinePaint.strokeWidth = (4.4f * u).coerceAtLeast(3f)
        woodRailPaint.strokeWidth = (2.8f * u).coerceAtLeast(2f)
        woodRungPaint.strokeWidth = (2.0f * u).coerceAtLeast(1.5f)

        if (info.isCarried) {
            val targetSpan = abs(info.baseY - info.topY).coerceIn(46f * u, 118f * u)
            val pullReveal = (snapshot.stateTimeSec / 0.38f).coerceIn(0.25f, 1f)
            val length = targetSpan * pullReveal

            canvas.save()
            canvas.translate(snapshot.x, snapshot.y - 13.5f * u)
            canvas.scale(snapshot.facing.toFloat(), 1f)
            canvas.rotate(-10f)

            val xStart = -length * 0.42f
            val xEnd = length * 0.58f
            val railHalfGap = 3.8f * u

            val rungStep = (9.5f * u).coerceAtLeast(6f)
            var rx = xStart + 5f * u
            while (rx <= xEnd - 4f * u) {
                canvas.drawLine(rx, -railHalfGap, rx, railHalfGap, outlinePaint)
                canvas.drawLine(rx, -railHalfGap, rx, railHalfGap, woodRungPaint)
                rx += rungStep
            }

            canvas.drawLine(xStart, -railHalfGap, xEnd, -railHalfGap, outlinePaint)
            canvas.drawLine(xStart, -railHalfGap, xEnd, -railHalfGap, woodRailPaint)
            canvas.drawLine(xStart, railHalfGap, xEnd, railHalfGap, outlinePaint)
            canvas.drawLine(xStart, railHalfGap, xEnd, railHalfGap, woodRailPaint)

            canvas.restore()
            return
        }

        val actualBaseY = max(floorY, info.baseY)
        val dx = info.topX - info.baseX
        val dy = info.topY - actualBaseY
        val totalLen = max(12f * u, hypot(dx.toDouble(), dy.toDouble()).toFloat())

        val railOffset = 4.5f * u
        val leftBaseX = info.baseX - railOffset
        val rightBaseX = info.baseX + railOffset
        val leftTopX = info.topX - railOffset
        val rightTopX = info.topX + railOffset

        val rungSpacing = (10.5f * u).coerceAtLeast(7f)
        val rungCount = max(2, (totalLen / rungSpacing).toInt())
        for (i in 1 until rungCount) {
            val t = i.toFloat() / rungCount.toFloat()
            val ry = actualBaseY + dy * t
            val rLeftX = leftBaseX + (leftTopX - leftBaseX) * t
            val rRightX = rightBaseX + (rightTopX - rightBaseX) * t
            canvas.drawLine(rLeftX, ry, rRightX, ry, outlinePaint)
            canvas.drawLine(rLeftX, ry, rRightX, ry, woodRungPaint)
        }

        canvas.drawLine(leftBaseX, actualBaseY, leftTopX, info.topY - 3f * u, outlinePaint)
        canvas.drawLine(leftBaseX, actualBaseY, leftTopX, info.topY - 3f * u, woodRailPaint)
        canvas.drawLine(rightBaseX, actualBaseY, rightTopX, info.topY - 3f * u, outlinePaint)
        canvas.drawLine(rightBaseX, actualBaseY, rightTopX, info.topY - 3f * u, woodRailPaint)
    }

    fun drawCampfireScene(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        u: Float
    ) {
        outlinePaint.strokeWidth = (1.5f * u).coerceAtLeast(1.4f)
        val t = snapshot.stateTimeSec
        val fireCenterX = snapshot.x + snapshot.facing * (22f * u)
        val fireBaseY = snapshot.y

        val seatX = snapshot.x - snapshot.facing * (2f * u)
        canvas.drawRoundRect(
            seatX - 7.5f * u,
            fireBaseY - 6.5f * u,
            seatX + 7.5f * u,
            fireBaseY,
            3f * u,
            3f * u,
            logBrownPaint
        )
        canvas.drawRoundRect(
            seatX - 7.5f * u,
            fireBaseY - 6.5f * u,
            seatX + 7.5f * u,
            fireBaseY,
            3f * u,
            3f * u,
            outlinePaint
        )

        val logBuildScale = (t / 0.9f).coerceIn(0.2f, 1f)
        canvas.save()
        canvas.translate(fireCenterX, fireBaseY - 3f * u)
        canvas.scale(logBuildScale, logBuildScale)

        canvas.save()
        canvas.rotate(-18f)
        canvas.drawRoundRect(-10f * u, -2.5f * u, 10f * u, 2.5f * u, 2f * u, 2f * u, logBrownPaint)
        canvas.drawRoundRect(-10f * u, -2.5f * u, 10f * u, 2.5f * u, 2f * u, 2f * u, outlinePaint)
        canvas.restore()

        canvas.save()
        canvas.rotate(18f)
        canvas.drawRoundRect(-10f * u, -2.5f * u, 10f * u, 2.5f * u, 2f * u, 2f * u, logBrownPaint)
        canvas.drawRoundRect(-10f * u, -2.5f * u, 10f * u, 2.5f * u, 2f * u, 2f * u, outlinePaint)
        canvas.restore()

        for (s in -2..2) {
            val sx = s * 4.2f * u
            canvas.drawOval(sx - 2.8f * u, 0.2f * u, sx + 2.8f * u, 3.6f * u, stoneGreyPaint)
            canvas.drawOval(sx - 2.8f * u, 0.2f * u, sx + 2.8f * u, 3.6f * u, outlinePaint)
        }
        canvas.restore()

        if (t > 1.15f) {
            val fadeIn = ((t - 1.15f) / 0.55f).coerceIn(0f, 1f)
            val fadeOut = ((9.0f - t) / 0.65f).coerceIn(0f, 1f)
            val flameScale = min(fadeIn, fadeOut)

            if (flameScale > 0.04f) {
                canvas.drawOval(
                    fireCenterX - 24f * u * flameScale,
                    fireBaseY - 4.5f * u,
                    fireCenterX + 24f * u * flameScale,
                    fireBaseY + 3.5f * u,
                    fireGlowPaint
                )

                val sway = sin(t * 11.5f) * 2.6f * u
                val heightPulse = (19f + sin(t * 16f) * 3.2f) * u * flameScale

                flameOuterPath.reset()
                flameOuterPath.moveTo(fireCenterX - 8.5f * u * flameScale, fireBaseY - 3.5f * u)
                flameOuterPath.quadTo(
                    fireCenterX - 9.5f * u * flameScale,
                    fireBaseY - heightPulse * 0.6f,
                    fireCenterX + sway,
                    fireBaseY - 4f * u - heightPulse
                )
                flameOuterPath.quadTo(
                    fireCenterX + 9.5f * u * flameScale,
                    fireBaseY - heightPulse * 0.6f,
                    fireCenterX + 8.5f * u * flameScale,
                    fireBaseY - 3.5f * u
                )
                flameOuterPath.close()
                canvas.drawPath(flameOuterPath, flameOrangePaint)
                canvas.drawPath(flameOuterPath, outlinePaint)

                flameInnerPath.reset()
                flameInnerPath.moveTo(fireCenterX - 4.5f * u * flameScale, fireBaseY - 3.5f * u)
                flameInnerPath.quadTo(
                    fireCenterX - 4.8f * u * flameScale,
                    fireBaseY - heightPulse * 0.45f,
                    fireCenterX + sway * 0.6f,
                    fireBaseY - 4f * u - heightPulse * 0.68f
                )
                flameInnerPath.quadTo(
                    fireCenterX + 4.8f * u * flameScale,
                    fireBaseY - heightPulse * 0.45f,
                    fireCenterX + 4.5f * u * flameScale,
                    fireBaseY - 3.5f * u
                )
                flameInnerPath.close()
                canvas.drawPath(flameInnerPath, flameYellowPaint)

                for (e in 0..2) {
                    val cycle = ((t * 1.3f + e * 0.33f) % 1f)
                    val ex = fireCenterX + sin(t * 6f + e * 2.1f) * 5f * u
                    val ey = fireBaseY - 10f * u - cycle * 24f * u
                    val er = (1.6f * (1f - cycle)).coerceAtLeast(0.4f) * u
                    canvas.drawCircle(ex, ey, er, flameYellowPaint)
                }

                if (t in 2.0f..8.1f) {
                    val handX = snapshot.x + snapshot.facing * (5.5f * u)
                    val handY = snapshot.y - 13.5f * u
                    val tipX = fireCenterX - snapshot.facing * (5.5f * u)
                    val tipY = fireBaseY - 14.5f * u + sin(t * 4f) * 1.0f * u
                    canvas.drawLine(handX, handY, tipX, tipY, outlinePaint)
                    canvas.drawRoundRect(
                        tipX - 2.6f * u,
                        tipY - 3.2f * u,
                        tipX + 2.6f * u,
                        tipY + 1.8f * u,
                        1.4f * u,
                        1.4f * u,
                        marshmallowWhitePaint
                    )
                    canvas.drawRoundRect(
                        tipX - 2.6f * u,
                        tipY - 3.2f * u,
                        tipX + 2.6f * u,
                        tipY + 1.8f * u,
                        1.4f * u,
                        1.4f * u,
                        outlinePaint
                    )
                }
            }
        }
    }

    fun drawReadingLampAndBook(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        u: Float,
        drawBookOnly: Boolean
    ) {
        outlinePaint.strokeWidth = (1.5f * u).coerceAtLeast(1.4f)
        val t = snapshot.stateTimeSec

        if (!drawBookOnly) {
            val lampX = snapshot.x + snapshot.facing * (18.5f * u)
            val baseY = snapshot.y
            val setupProgress = (t / 0.7f).coerceIn(0f, 1f)
            val poleTopY = baseY - (38f * u * setupProgress)

            if (t in 1.0f..8.45f) {
                val outerEdgeX = lampX + snapshot.facing * (16f * u)
                val innerEdgeX = lampX - snapshot.facing * (28f * u)
                lampConePath.reset()
                lampConePath.moveTo(lampX - 6f * u, poleTopY + 5f * u)
                lampConePath.lineTo(lampX + 6f * u, poleTopY + 5f * u)
                lampConePath.lineTo(max(outerEdgeX, innerEdgeX), baseY)
                lampConePath.lineTo(min(outerEdgeX, innerEdgeX), baseY)
                lampConePath.close()
                canvas.drawPath(lampConePath, lampGlowPaint)
            }

            canvas.drawRoundRect(
                lampX - 6.5f * u,
                baseY - 2.8f * u,
                lampX + 6.5f * u,
                baseY,
                1.5f * u,
                1.5f * u,
                brassPaint
            )
            canvas.drawRoundRect(
                lampX - 6.5f * u,
                baseY - 2.8f * u,
                lampX + 6.5f * u,
                baseY,
                1.5f * u,
                1.5f * u,
                outlinePaint
            )
            canvas.drawLine(lampX, baseY - 2.8f * u, lampX, poleTopY, outlinePaint)

            if (setupProgress > 0.4f) {
                lampConePath.reset()
                lampConePath.moveTo(lampX - 4.8f * u, poleTopY - 5.5f * u)
                lampConePath.lineTo(lampX + 4.8f * u, poleTopY - 5.5f * u)
                lampConePath.lineTo(lampX + 8.2f * u, poleTopY + 4.2f * u)
                lampConePath.lineTo(lampX - 8.2f * u, poleTopY + 4.2f * u)
                lampConePath.close()
                canvas.drawPath(lampConePath, shadeCreamPaint)
                canvas.drawPath(lampConePath, outlinePaint)
            }
            return
        }

        if (t >= 1.7f) {
            val bookX = snapshot.x + snapshot.facing * (7.5f * u)
            val bookY = snapshot.y - 11.5f * u

            canvas.save()
            canvas.translate(bookX, bookY)

            canvas.drawRoundRect(-7.5f * u, -3.5f * u, 7.5f * u, 4.2f * u, 1.5f * u, 1.5f * u, bookCoverPaint)
            canvas.drawRoundRect(-7.5f * u, -3.5f * u, 7.5f * u, 4.2f * u, 1.5f * u, 1.5f * u, outlinePaint)

            canvas.drawRoundRect(-6.4f * u, -4.4f * u, 6.4f * u, 2.8f * u, 1.2f * u, 1.2f * u, pageWhitePaint)
            canvas.drawRoundRect(-6.4f * u, -4.4f * u, 6.4f * u, 2.8f * u, 1.2f * u, 1.2f * u, outlinePaint)
            canvas.drawLine(0f, -4.2f * u, 0f, 2.6f * u, outlinePaint)

            val pageCycle = (t - 1.7f) % 2.2f
            if (pageCycle < 0.45f) {
                val flipProgress = pageCycle / 0.45f
                val flipTipX = cos(flipProgress * Math.PI).toFloat() * 5.8f * u
                val flipLiftY = -sin(flipProgress * Math.PI).toFloat() * 3.8f * u
                canvas.drawLine(0f, -1f * u, flipTipX, -2f * u + flipLiftY, outlinePaint)
            }

            canvas.restore()
        }
    }

    fun drawBicycle(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        wheelAngleRad: Float,
        u: Float
    ) {
        outlinePaint.strokeWidth = (1.5f * u).coerceAtLeast(1.4f)
        bikeFramePaint.strokeWidth = (2.6f * u).coerceAtLeast(2f)
        tireDarkPaint.strokeWidth = (2.8f * u).coerceAtLeast(2.2f)
        rimLightPaint.strokeWidth = (1.2f * u).coerceAtLeast(1f)

        canvas.save()
        canvas.translate(snapshot.x, snapshot.y)
        canvas.scale(snapshot.facing.toFloat(), 1f)

        val rearWheelX = -13.5f * u
        val frontWheelX = 14.5f * u
        val wheelRadius = 7.8f * u
        val axleY = -wheelRadius - 1.2f * u

        drawSpokedBikeWheel(canvas, rearWheelX, axleY, wheelRadius, wheelAngleRad, u)
        drawSpokedBikeWheel(canvas, frontWheelX, axleY, wheelRadius, wheelAngleRad, u)

        val crankX = -1.5f * u
        val crankY = axleY + 0.5f * u
        val seatPostTopX = -5.5f * u
        val seatPostTopY = -19.5f * u
        val headTubeTopX = 10.5f * u
        val headTubeTopY = -21.0f * u

        canvas.drawLine(rearWheelX, axleY, crankX, crankY, bikeFramePaint)
        canvas.drawLine(rearWheelX, axleY, seatPostTopX, seatPostTopY + 2f * u, bikeFramePaint)
        canvas.drawLine(crankX, crankY, seatPostTopX, seatPostTopY, bikeFramePaint)
        canvas.drawLine(crankX, crankY, headTubeTopX, headTubeTopY + 3f * u, bikeFramePaint)
        canvas.drawLine(seatPostTopX, seatPostTopY + 2f * u, headTubeTopX, headTubeTopY + 3f * u, bikeFramePaint)
        canvas.drawLine(frontWheelX, axleY, headTubeTopX, headTubeTopY, bikeFramePaint)

        canvas.drawLine(headTubeTopX, headTubeTopY, headTubeTopX - 1.5f * u, headTubeTopY - 4.5f * u, outlinePaint)
        canvas.drawLine(headTubeTopX - 1.5f * u, headTubeTopY - 4.5f * u, headTubeTopX - 6.0f * u, headTubeTopY - 3.5f * u, outlinePaint)
        canvas.drawCircle(headTubeTopX - 0.5f * u, headTubeTopY - 5.2f * u, 1.6f * u, brassPaint)

        canvas.drawRoundRect(
            seatPostTopX - 4.5f * u,
            seatPostTopY - 2.2f * u,
            seatPostTopX + 4.2f * u,
            seatPostTopY + 1.0f * u,
            2f * u,
            2f * u,
            logBrownPaint
        )
        canvas.drawRoundRect(
            seatPostTopX - 4.5f * u,
            seatPostTopY - 2.2f * u,
            seatPostTopX + 4.2f * u,
            seatPostTopY + 1.0f * u,
            2f * u,
            2f * u,
            outlinePaint
        )

        val pedalX = crankX + cos(wheelAngleRad) * 4.2f * u
        val pedalY = crankY + sin(wheelAngleRad) * 4.2f * u
        canvas.drawCircle(crankX, crankY, 2.2f * u, stoneGreyPaint)
        canvas.drawLine(crankX, crankY, pedalX, pedalY, outlinePaint)

        canvas.restore()
    }

    private fun drawSpokedBikeWheel(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        angleRad: Float,
        u: Float
    ) {
        canvas.drawCircle(cx, cy, r, tireDarkPaint)
        canvas.drawCircle(cx, cy, r - 1.6f * u, rimLightPaint)
        outlinePaint.strokeWidth = (1.0f * u).coerceAtLeast(1f)
        for (k in 0..3) {
            val a = angleRad + k * (Math.PI.toFloat() * 0.25f)
            val sx = cos(a) * (r - 1.8f * u)
            val sy = sin(a) * (r - 1.8f * u)
            canvas.drawLine(cx - sx, cy - sy, cx + sx, cy + sy, outlinePaint)
        }
        outlinePaint.strokeWidth = (1.5f * u).coerceAtLeast(1.4f)
    }

    fun computeBasketballJumpOffset(stateTimeSec: Float, u: Float): Float {
        if (stateTimeSec < 1.0f) return 0f
        val cycle = (stateTimeSec - 1.0f) % 3.4f
        return if (cycle in 1.25f..1.85f) {
            val p = (cycle - 1.25f) / 0.60f
            -sin(p * Math.PI).toFloat() * 11.5f * u
        } else {
            0f
        }
    }

    fun drawBasketballScene(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        screenWidthPx: Int,
        u: Float
    ) {
        outlinePaint.strokeWidth = (1.55f * u).coerceAtLeast(1.4f)
        netWhitePaint.strokeWidth = (1.3f * u).coerceAtLeast(1.2f)

        val t = snapshot.stateTimeSec
        val onLeftWall = snapshot.facing < 0
        val wallX = if (onLeftWall) 0f else screenWidthPx.toFloat()
        val inwardDir = if (onLeftWall) 1f else -1f

        val deploy = (t / 0.65f).coerceIn(0f, 1f)
        val boardX = wallX + inwardDir * (5.5f * u * deploy)
        val rimY = snapshot.y - 58f * u
        val rimCenterX = boardX + inwardDir * (11.5f * u * deploy)
        val rimRadiusX = 7.2f * u

        canvas.drawLine(wallX, rimY - 12f * u, boardX, rimY - 12f * u, outlinePaint)
        canvas.drawLine(wallX, rimY + 4f * u, boardX, rimY + 4f * u, outlinePaint)
        canvas.drawRoundRect(
            min(wallX, boardX) - 1.5f * u,
            rimY - 22f * u,
            max(wallX, boardX) + 1.5f * u,
            rimY + 7f * u,
            1.8f * u,
            1.8f * u,
            backboardWhitePaint
        )
        canvas.drawRoundRect(
            min(wallX, boardX) - 1.5f * u,
            rimY - 22f * u,
            max(wallX, boardX) + 1.5f * u,
            rimY + 7f * u,
            1.8f * u,
            1.8f * u,
            outlinePaint
        )

        var ballX = snapshot.x + snapshot.facing * (12f * u)
        var ballY = snapshot.y - 12f * u
        var netSwish = 0f

        if (t >= 1.0f) {
            val cycle = (t - 1.0f) % 3.4f
            when {
                cycle < 1.35f -> {
                    val bounce = abs(sin(cycle * 9.2f))
                    ballX = snapshot.x + snapshot.facing * (13.5f * u)
                    ballY = (snapshot.y - 4.8f * u) - bounce * (13.5f * u)
                }
                cycle < 2.45f -> {
                    val p = (cycle - 1.35f) / 1.10f
                    val startX = snapshot.x + snapshot.facing * (8f * u)
                    val startY = snapshot.y - 31f * u
                    val targetX = rimCenterX
                    val targetY = rimY + 2f * u

                    ballX = startX + (targetX - startX) * p
                    val linearY = startY + (targetY - startY) * p
                    val arcLift = sin(p * Math.PI).toFloat() * (36f * u)
                    ballY = linearY - arcLift

                    if (p > 0.84f) {
                        netSwish = sin(((p - 0.84f) / 0.16f) * Math.PI).toFloat()
                    }
                }
                else -> {
                    val p = (cycle - 2.45f) / 0.95f
                    if (p < 0.25f) {
                        netSwish = (1f - p / 0.25f) * 0.8f
                    }
                    val endX = snapshot.x + snapshot.facing * (12f * u)
                    ballX = rimCenterX + (endX - rimCenterX) * p
                    val dropBounce = abs(sin(p * Math.PI.toFloat() * 1.5f))
                    ballY = if (p < 0.45f) {
                        val dp = p / 0.45f
                        (rimY + 4f * u) + (snapshot.y - 4.8f * u - (rimY + 4f * u)) * (dp * dp)
                    } else {
                        (snapshot.y - 4.8f * u) - dropBounce * (16f * u)
                    }
                }
            }
        }

        if (deploy >= 0.95f) {
            val br = 4.8f * u
            canvas.drawCircle(ballX, ballY, br, ballOrangePaint)
            canvas.drawCircle(ballX, ballY, br, outlinePaint)
            canvas.drawLine(ballX - br * 0.85f, ballY, ballX + br * 0.85f, ballY, outlinePaint)
            canvas.drawArc(
                ballX - br * 0.6f,
                ballY - br * 0.85f,
                ballX + br * 0.6f,
                ballY + br * 0.85f,
                -70f,
                140f,
                false,
                outlinePaint
            )
        }

        val rimLeft = rimCenterX - rimRadiusX * deploy
        val rimRight = rimCenterX + rimRadiusX * deploy
        val netBottomY = rimY + (13.5f - netSwish * 2.5f) * u
        val netPinch = (4.4f - netSwish * 1.8f) * u * deploy
        val flareX = netSwish * inwardDir * 3.0f * u

        netPath.reset()
        netPath.moveTo(rimLeft, rimY + 1.5f * u)
        netPath.lineTo(rimCenterX - netPinch + flareX, netBottomY)
        netPath.lineTo(rimCenterX + netPinch + flareX, netBottomY)
        netPath.lineTo(rimRight, rimY + 1.5f * u)
        netPath.moveTo((rimLeft + rimCenterX) * 0.5f, rimY + 1.5f * u)
        netPath.lineTo(rimCenterX + netPinch * 0.5f + flareX, netBottomY)
        netPath.moveTo((rimRight + rimCenterX) * 0.5f, rimY + 1.5f * u)
        netPath.lineTo(rimCenterX - netPinch * 0.5f + flareX, netBottomY)
        canvas.drawPath(netPath, netWhitePaint)

        canvas.drawRoundRect(
            rimLeft,
            rimY - 1.6f * u,
            rimRight,
            rimY + 1.8f * u,
            1.5f * u,
            1.5f * u,
            rimOrangePaint
        )
        canvas.drawRoundRect(
            rimLeft,
            rimY - 1.6f * u,
            rimRight,
            rimY + 1.8f * u,
            1.5f * u,
            1.5f * u,
            outlinePaint
        )
    }

    fun drawBonkEffects(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        u: Float
    ) {
        outlinePaint.strokeWidth = (1.4f * u).coerceAtLeast(1.3f)
        burstRayPaint.strokeWidth = (2.2f * u).coerceAtLeast(1.8f)
        val t = snapshot.stateTimeSec

        if (t < 0.32f) {
            val burstX = snapshot.x + snapshot.facing * (15f * u)
            val burstY = snapshot.y - 26f * u
            val rIn = 3f * u
            val rOut = (8f + t * 18f) * u
            for (i in 0 until 6) {
                val ang = i * (Math.PI.toFloat() / 3f) + 0.3f
                canvas.drawLine(
                    burstX + cos(ang) * rIn,
                    burstY + sin(ang) * rIn,
                    burstX + cos(ang) * rOut,
                    burstY + sin(ang) * rOut,
                    burstRayPaint
                )
            }
        }

        if (t in 0.28f..2.05f) {
            val haloCenterX = snapshot.x - snapshot.facing * (10f * u)
            val haloCenterY = snapshot.y - 24f * u

            for (i in 0..2) {
                val angle = t * 5.2f + i * (Math.PI.toFloat() * 2f / 3f)
                val sx = haloCenterX + cos(angle) * (11f * u)
                val sy = haloCenterY + sin(angle) * (3.6f * u)
                drawMiniStar(canvas, sx, sy, 3.2f * u)
            }
        }
    }

    private fun drawMiniStar(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        starPath.reset()
        for (i in 0 until 8) {
            val r = if (i % 2 == 0) radius else radius * 0.42f
            val a = i * (Math.PI.toFloat() / 4f) - (Math.PI.toFloat() * 0.5f)
            val px = cx + cos(a) * r
            val py = cy + sin(a) * r
            if (i == 0) starPath.moveTo(px, py) else starPath.lineTo(px, py)
        }
        starPath.close()
        canvas.drawPath(starPath, starGoldPaint)
        canvas.drawPath(starPath, outlinePaint)
    }
}
