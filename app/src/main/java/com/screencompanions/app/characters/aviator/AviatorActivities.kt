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

    private val railPath = Path()
    private val flameOuterPath = Path()
    private val flameMidPath = Path()
    private val flameCorePath = Path()
    private val lampConePath = Path()
    private val lampShadePath = Path()
    private val bookPageLeftPath = Path()
    private val bookPageRightPath = Path()
    private val netPath = Path()
    private val starPath = Path()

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

    // Wood-grained ladder & bark log palette
    private val oakFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#C48B57")
    }
    private val oakShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#8F5B30")
    }
    private val rungFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#DFB183")
    }
    private val barkBrownPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#6E4423")
    }
    private val barkShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#4D2D15")
    }
    private val logCutFacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#ECCAA6")
    }
    private val logRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#8C5830")
    }
    private val stoneBasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#788696")
    }
    private val stoneHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#A5B3C2")
    }

    // 3-layer comic campfire & marshmallow palette
    private val fireGroundGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(66, 255, 162, 42)
    }
    private val flameRedOrangePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E85D04")
    }
    private val flameTangerinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F48C06")
    }
    private val flameGoldCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFCA3A")
    }
    private val flameWhiteHotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFF8D6")
    }
    private val marshmallowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFFDF7")
    }

    // Pleated brass floor lamp & forest-green hardcover book palette (matches 1000026105.jpg!)
    private val brassBasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#D69E49")
    }
    private val brassHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F7DF94")
    }
    private val lampShadeWarmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F8DC81")
    }
    private val lampShadeLitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFF4C2")
    }
    private val lampConeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(56, 255, 232, 136)
    }
    private val bookGreenCoverPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#2D6A4F")
    }
    private val bookSpineDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#1B4332")
    }
    private val bookCreamPagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FAF6EC")
    }

    // Red Diamond-Frame Cruiser Bike palette (matches 1000026105.jpg!)
    private val bikeTubeCasingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1C1A19")
    }
    private val bikeCrimsonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#D62828")
    }
    private val tireStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#221F20")
    }
    private val rimSilverStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#E2E8F0")
    }

    // Tall Pole-Mounted Side-Screen Basketball Hoop palette (matches 1000026105.jpg!)
    private val poleSteelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#94A3B8")
    }
    private val poleHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#E2E8F0")
    }
    private val backboardWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F8FAFC")
    }
    private val rimOrangePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#E85D04")
    }
    private val ballOrangePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E76F51")
    }
    private val ballHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F4A261")
    }
    private val netWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#F8FAFC")
    }

    // Slapstick Bonk & Orbiting Comic Stars palette
    private val starGoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFD166")
    }
    private val burstRayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#FFD166")
    }
    private val orbitTrailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(120, 255, 255, 255)
    }

    /**
     * Wood-grained comic extension ladder with shaded honey-oak side rails,
     * cylindrical rungs, and bolt rivets at each rung joint.
     */
    fun drawLadder(
        canvas: Canvas,
        info: LadderRenderInfo,
        snapshot: ActorSnapshot,
        floorY: Float,
        u: Float
    ) {
        inkOuterPaint.strokeWidth = (1.75f * u).coerceAtLeast(1.5f)
        inkDetailPaint.strokeWidth = (1.0f * u).coerceAtLeast(0.9f)
        rungFillPaint.strokeWidth = (2.3f * u).coerceAtLeast(1.8f)
        oakShadePaint.strokeWidth = (1.2f * u).coerceAtLeast(1.0f)

        if (info.isCarried) {
            val targetSpan = abs(info.baseY - info.topY).coerceIn(48f * u, 122f * u)
            val pullReveal = (snapshot.stateTimeSec / 0.38f).coerceIn(0.28f, 1f)
            val length = targetSpan * pullReveal

            canvas.save()
            canvas.translate(snapshot.x, snapshot.y - 13.5f * u)
            canvas.scale(snapshot.facing.toFloat(), 1f)
            canvas.rotate(-10f)

            val xStart = -length * 0.42f
            val xEnd = length * 0.58f
            val railHalfGap = 4.2f * u
            val railHalfThick = 1.65f * u

            val rungStep = (10.0f * u).coerceAtLeast(6.5f)
            var rx = xStart + 5.5f * u
            while (rx <= xEnd - 4.5f * u) {
                inkOuterPaint.strokeWidth = (4.2f * u).coerceAtLeast(3.0f)
                canvas.drawLine(rx, -railHalfGap, rx, railHalfGap, inkOuterPaint)
                canvas.drawLine(rx, -railHalfGap, rx, railHalfGap, rungFillPaint)
                rx += rungStep
            }

            inkOuterPaint.strokeWidth = (1.75f * u).coerceAtLeast(1.5f)
            canvas.drawRoundRect(
                xStart,
                -railHalfGap - railHalfThick,
                xEnd,
                -railHalfGap + railHalfThick,
                1.4f * u,
                1.4f * u,
                oakFillPaint
            )
            canvas.drawRoundRect(
                xStart,
                -railHalfGap - railHalfThick,
                xEnd,
                -railHalfGap + railHalfThick,
                1.4f * u,
                1.4f * u,
                inkOuterPaint
            )
            canvas.drawRoundRect(
                xStart,
                railHalfGap - railHalfThick,
                xEnd,
                railHalfGap + railHalfThick,
                1.4f * u,
                1.4f * u,
                oakFillPaint
            )
            canvas.drawRoundRect(
                xStart,
                railHalfGap - railHalfThick,
                xEnd,
                railHalfGap + railHalfThick,
                1.4f * u,
                1.4f * u,
                inkOuterPaint
            )

            canvas.restore()
            return
        }

        val actualBaseY = max(floorY, info.baseY)
        val dx = info.topX - info.baseX
        val dy = (info.topY - 3.5f * u) - actualBaseY
        val totalLen = max(14f * u, hypot(dx.toDouble(), dy.toDouble()).toFloat())

        val railOffset = 5.0f * u
        val railHalfW = 1.75f * u
        val leftBaseX = info.baseX - railOffset
        val rightBaseX = info.baseX + railOffset
        val leftTopX = info.topX - railOffset
        val rightTopX = info.topX + railOffset
        val topCapY = info.topY - 3.5f * u

        // Cylindrical wooden rungs drawn between the two side rails
        val rungSpacing = (11.0f * u).coerceAtLeast(7.5f)
        val rungCount = max(2, (totalLen / rungSpacing).toInt())
        val rungInkWidth = (4.3f * u).coerceAtLeast(3.1f)
        for (i in 1 until rungCount) {
            val t = i.toFloat() / rungCount.toFloat()
            val ry = actualBaseY + dy * t
            val rLeftX = leftBaseX + (leftTopX - leftBaseX) * t
            val rRightX = rightBaseX + (rightTopX - rightBaseX) * t
            inkOuterPaint.strokeWidth = rungInkWidth
            canvas.drawLine(rLeftX, ry, rRightX, ry, inkOuterPaint)
            canvas.drawLine(rLeftX, ry, rRightX, ry, rungFillPaint)
        }

        // Solid wood-filled left & right side rails with wood-grain ticks & rung end-bolts
        inkOuterPaint.strokeWidth = (1.72f * u).coerceAtLeast(1.5f)
        drawSlantedWoodRail(canvas, leftBaseX, actualBaseY, leftTopX, topCapY, railHalfW, rungCount, u)
        drawSlantedWoodRail(canvas, rightBaseX, actualBaseY, rightTopX, topCapY, railHalfW, rungCount, u)
    }

    private fun drawSlantedWoodRail(
        canvas: Canvas,
        bx: Float,
        by: Float,
        tx: Float,
        ty: Float,
        halfW: Float,
        rungCount: Int,
        u: Float
    ) {
        railPath.reset()
        railPath.moveTo(bx - halfW, by)
        railPath.lineTo(tx - halfW, ty)
        railPath.quadTo(tx, ty - 1.8f * u, tx + halfW, ty)
        railPath.lineTo(bx + halfW, by)
        railPath.close()

        canvas.drawPath(railPath, oakFillPaint)
        canvas.drawLine(bx + halfW * 0.45f, by - 1f * u, tx + halfW * 0.45f, ty + 1f * u, oakShadePaint)
        canvas.drawPath(railPath, inkOuterPaint)

        for (i in 1 until rungCount) {
            val t = i.toFloat() / rungCount.toFloat()
            val rx = bx + (tx - bx) * t
            val ry = by + (ty - by) * t
            canvas.drawCircle(rx, ry, 0.75f * u, inkDetailPaint)
        }
    }

    /**
     * 72-second Campfire Scene matching 1000026105.jpg:
     * - Background layer: 3D cylindrical bark log seat with concentric tree-ring cut face!
     * - Foreground layer: River stones, split logs, 3-layer flickering teardrop comic flames,
     *   glowing sparks, and animated marshmallow toasting (turns golden-brown with steam curls!).
     */
    fun drawCampfireScene(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        u: Float,
        backgroundLayer: Boolean
    ) {
        inkOuterPaint.strokeWidth = (1.75f * u).coerceAtLeast(1.5f)
        inkDetailPaint.strokeWidth = (1.0f * u).coerceAtLeast(0.9f)
        logRingPaint.strokeWidth = (0.9f * u).coerceAtLeast(0.8f)

        val t = snapshot.stateTimeSec
        val dur = snapshot.stateDurationSec.coerceAtLeast(12f)
        val fireBaseY = snapshot.y

        if (backgroundLayer) {
            // 3D Cylindrical Bark Log Seat under Ace (matches 1000026105.jpg!)
            val seatCenterX = snapshot.x - snapshot.facing * (3.2f * u)
            val logHalfLen = 9.5f * u
            val logTopY = fireBaseY - 7.8f * u
            val logBotY = fireBaseY - 0.3f * u

            canvas.drawRoundRect(
                seatCenterX - logHalfLen,
                logTopY,
                seatCenterX + logHalfLen,
                logBotY,
                3.6f * u,
                3.6f * u,
                barkBrownPaint
            )
            canvas.drawRoundRect(
                seatCenterX - logHalfLen,
                logTopY + 4.4f * u,
                seatCenterX + logHalfLen,
                logBotY,
                2.8f * u,
                2.8f * u,
                barkShadowPaint
            )
            canvas.drawRoundRect(
                seatCenterX - logHalfLen,
                logTopY,
                seatCenterX + logHalfLen,
                logBotY,
                3.6f * u,
                3.6f * u,
                inkOuterPaint
            )

            // Bark texture lines along the log cylinder
            canvas.drawLine(seatCenterX - 6f * u, logTopY + 2.4f * u, seatCenterX + 3f * u, logTopY + 2.4f * u, inkDetailPaint)
            canvas.drawLine(seatCenterX - 4f * u, logTopY + 5.0f * u, seatCenterX + 5f * u, logTopY + 5.0f * u, inkDetailPaint)

            // Cut circular cross-section face with concentric wood rings on the outward end!
            val cutCx = seatCenterX - snapshot.facing * (logHalfLen - 2.6f * u)
            val cutCy = (logTopY + logBotY) * 0.5f
            canvas.drawOval(cutCx - 3.0f * u, logTopY + 0.3f * u, cutCx + 3.0f * u, logBotY - 0.3f * u, logCutFacePaint)
            canvas.drawOval(cutCx - 1.8f * u, cutCy - 2.1f * u, cutCx + 1.8f * u, cutCy + 2.1f * u, logRingPaint)
            canvas.drawCircle(cutCx, cutCy, 0.75f * u, logRingPaint)
            canvas.drawOval(cutCx - 3.0f * u, logTopY + 0.3f * u, cutCx + 3.0f * u, logBotY - 0.3f * u, inkOuterPaint)
            return
        }

        val fireCenterX = snapshot.x + snapshot.facing * (24.5f * u)
        val buildScale = (t / 1.4f).coerceIn(0.25f, 1f)

        // 1. Crossed split firewood logs & shaded river-stone circle
        canvas.save()
        canvas.translate(fireCenterX, fireBaseY - 3.2f * u)
        canvas.scale(buildScale, buildScale)

        canvas.save()
        canvas.rotate(-19f)
        canvas.drawRoundRect(-11.0f * u, -2.6f * u, 11.0f * u, 2.6f * u, 2.2f * u, 2.2f * u, barkBrownPaint)
        canvas.drawRoundRect(-11.0f * u, -2.6f * u, 11.0f * u, 2.6f * u, 2.2f * u, 2.2f * u, inkOuterPaint)
        canvas.drawOval(8.4f * u, -2.3f * u, 11.0f * u, 2.3f * u, logCutFacePaint)
        canvas.drawOval(8.4f * u, -2.3f * u, 11.0f * u, 2.3f * u, inkDetailPaint)
        canvas.restore()

        canvas.save()
        canvas.rotate(19f)
        canvas.drawRoundRect(-11.0f * u, -2.6f * u, 11.0f * u, 2.6f * u, 2.2f * u, 2.2f * u, barkBrownPaint)
        canvas.drawRoundRect(-11.0f * u, -2.6f * u, 11.0f * u, 2.6f * u, 2.2f * u, 2.2f * u, inkOuterPaint)
        canvas.drawOval(-11.0f * u, -2.3f * u, -8.4f * u, 2.3f * u, logCutFacePaint)
        canvas.drawOval(-11.0f * u, -2.3f * u, -8.4f * u, 2.3f * u, inkDetailPaint)
        canvas.restore()

        for (s in -2..2) {
            val sx = s * 4.5f * u
            val sy = abs(s) * -0.35f * u
            canvas.drawOval(sx - 3.1f * u, sy + 0.2f * u, sx + 3.1f * u, sy + 3.8f * u, stoneBasePaint)
            canvas.drawOval(sx - 2.0f * u, sy + 0.6f * u, sx + 1.2f * u, sy + 2.0f * u, stoneHighlightPaint)
            canvas.drawOval(sx - 3.1f * u, sy + 0.2f * u, sx + 3.1f * u, sy + 3.8f * u, inkOuterPaint)
        }
        canvas.restore()

        // 2. Crackling 3-Layer Comic Teardrop Campfire + Embers + Toasted Marshmallow Skewer
        if (t > 1.5f) {
            val fadeIn = ((t - 1.5f) / 0.8f).coerceIn(0f, 1f)
            val fadeOut = ((dur - t) / 1.4f).coerceIn(0f, 1f)
            val flameScale = min(fadeIn, fadeOut)

            if (flameScale > 0.04f) {
                // Warm amber hearth glow on the floor
                canvas.drawOval(
                    fireCenterX - 27f * u * flameScale,
                    fireBaseY - 5.2f * u,
                    fireCenterX + 27f * u * flameScale,
                    fireBaseY + 3.8f * u,
                    fireGroundGlowPaint
                )

                val mainSway = sin(t * 9.5f) * 2.8f * u
                val sideSway = cos(t * 12.2f) * 1.8f * u
                val hMain = (22.0f + sin(t * 14.5f) * 3.4f) * u * flameScale

                // Outer sculpted red-orange multi-tongue flame
                flameOuterPath.reset()
                flameOuterPath.moveTo(fireCenterX - 9.8f * u * flameScale, fireBaseY - 3.6f * u)
                // Left side tongue
                flameOuterPath.cubicTo(
                    fireCenterX - 12.0f * u * flameScale,
                    fireBaseY - hMain * 0.45f,
                    fireCenterX - 7.5f * u * flameScale + sideSway,
                    fireBaseY - hMain * 0.82f,
                    fireCenterX - 4.2f * u * flameScale,
                    fireBaseY - hMain * 0.58f
                )
                // Tall center peak
                flameOuterPath.cubicTo(
                    fireCenterX - 3.5f * u * flameScale,
                    fireBaseY - hMain * 0.88f,
                    fireCenterX + mainSway,
                    fireBaseY - 4.2f * u - hMain,
                    fireCenterX + 3.8f * u * flameScale,
                    fireBaseY - hMain * 0.62f
                )
                // Right side tongue
                flameOuterPath.cubicTo(
                    fireCenterX + 7.2f * u * flameScale - sideSway,
                    fireBaseY - hMain * 0.80f,
                    fireCenterX + 11.8f * u * flameScale,
                    fireBaseY - hMain * 0.42f,
                    fireCenterX + 9.6f * u * flameScale,
                    fireBaseY - 3.6f * u
                )
                flameOuterPath.close()
                canvas.drawPath(flameOuterPath, flameRedOrangePaint)
                canvas.drawPath(flameOuterPath, inkOuterPaint)

                // Middle tangerine flame
                flameMidPath.reset()
                flameMidPath.moveTo(fireCenterX - 6.6f * u * flameScale, fireBaseY - 3.6f * u)
                flameMidPath.quadTo(
                    fireCenterX - 7.2f * u * flameScale,
                    fireBaseY - hMain * 0.52f,
                    fireCenterX + mainSway * 0.7f,
                    fireBaseY - 3.8f * u - hMain * 0.78f
                )
                flameMidPath.quadTo(
                    fireCenterX + 7.2f * u * flameScale,
                    fireBaseY - hMain * 0.52f,
                    fireCenterX + 6.6f * u * flameScale,
                    fireBaseY - 3.6f * u
                )
                flameMidPath.close()
                canvas.drawPath(flameMidPath, flameTangerinePaint)

                // Inner lemon-gold & white-hot core
                flameCorePath.reset()
                flameCorePath.moveTo(fireCenterX - 3.8f * u * flameScale, fireBaseY - 3.6f * u)
                flameCorePath.quadTo(
                    fireCenterX - 4.0f * u * flameScale,
                    fireBaseY - hMain * 0.36f,
                    fireCenterX + mainSway * 0.4f,
                    fireBaseY - 3.6f * u - hMain * 0.50f
                )
                flameCorePath.quadTo(
                    fireCenterX + 4.0f * u * flameScale,
                    fireBaseY - hMain * 0.36f,
                    fireCenterX + 3.8f * u * flameScale,
                    fireBaseY - 3.6f * u
                )
                flameCorePath.close()
                canvas.drawPath(flameCorePath, flameGoldCorePaint)
                canvas.drawOval(
                    fireCenterX - 2.2f * u * flameScale,
                    fireBaseY - 9.0f * u * flameScale,
                    fireCenterX + 2.2f * u * flameScale,
                    fireBaseY - 3.8f * u,
                    flameWhiteHotPaint
                )

                // Drifting golden embers
                for (e in 0..3) {
                    val cycle = ((t * 1.15f + e * 0.25f) % 1f)
                    val ex = fireCenterX + sin(t * 5.2f + e * 1.9f) * 6.2f * u
                    val ey = fireBaseY - 11f * u - cycle * 28f * u
                    val er = (1.7f * (1f - cycle)).coerceAtLeast(0.45f) * u
                    canvas.drawCircle(ex, ey, er, flameGoldCorePaint)
                }

                // Marshmallow roasting cycles across the 72s campfire hangout!
                if (t in 4.0f..(dur - 3.0f)) {
                    val roastCycle = (t - 4.0f) % 24.0f
                    val toastRatio = (roastCycle / 18.0f).coerceIn(0f, 1f)
                    // Interpolate marshmallow from snowy white (#FFFDF7) to warm golden-toasted (#DE9E48)
                    val mr = (255f - toastRatio * 33f).toInt().coerceIn(0, 255)
                    val mg = (253f - toastRatio * 95f).toInt().coerceIn(0, 255)
                    val mb = (247f - toastRatio * 175f).toInt().coerceIn(0, 255)
                    marshmallowPaint.color = Color.rgb(mr, mg, mb)

                    val handX = snapshot.x + snapshot.facing * (5.8f * u)
                    val handY = snapshot.y - 16.5f * u
                    val pullingBackToEat = roastCycle > 19.5f
                    val pullFactor = if (pullingBackToEat) {
                        sin(((roastCycle - 19.5f) / 4.5f) * Math.PI.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }

                    val fireTipX = fireCenterX - snapshot.facing * (6.2f * u)
                    val fireTipY = fireBaseY - 15.8f * u + sin(t * 4.2f) * 1.0f * u
                    val mouthTipX = snapshot.x + snapshot.facing * (10.5f * u)
                    val mouthTipY = snapshot.y - 26.5f * u

                    val tipX = fireTipX + (mouthTipX - fireTipX) * pullFactor
                    val tipY = fireTipY + (mouthTipY - fireTipY) * pullFactor

                    canvas.drawLine(handX, handY, tipX, tipY, inkOuterPaint)
                    canvas.drawRoundRect(
                        tipX - 2.8f * u,
                        tipY - 3.4f * u,
                        tipX + 2.8f * u,
                        tipY + 2.0f * u,
                        1.6f * u,
                        1.6f * u,
                        marshmallowPaint
                    )
                    canvas.drawRoundRect(
                        tipX - 2.8f * u,
                        tipY - 3.4f * u,
                        tipX + 2.8f * u,
                        tipY + 2.0f * u,
                        1.6f * u,
                        1.6f * u,
                        inkOuterPaint
                    )
                }
            }
        }
    }

    /**
     * 70-second Reading Scene matching 1000026105.jpg:
     * - Pleated warm-gold bell-shaded brass floor lamp with pull-chain & soft warm light cone
     * - Open forest-green hardcover book with cream curved pages, ink text lines & smooth page flips
     */
    fun drawReadingLampAndBook(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        u: Float,
        drawBookOnly: Boolean
    ) {
        inkOuterPaint.strokeWidth = (1.72f * u).coerceAtLeast(1.5f)
        inkDetailPaint.strokeWidth = (0.95f * u).coerceAtLeast(0.85f)
        val t = snapshot.stateTimeSec
        val dur = snapshot.stateDurationSec.coerceAtLeast(12f)

        if (!drawBookOnly) {
            // Place brass floor lamp cleanly beside Ace (matches Steam-icon scene in 1000026105.jpg!)
            val lampX = snapshot.x + snapshot.facing * (16.5f * u)
            val baseY = snapshot.y
            val setupProgress = (t / 0.8f).coerceIn(0f, 1f)
            val poleTopY = baseY - (37.5f * u * setupProgress)
            val lampLit = t in 1.1f..(dur - 1.0f)

            if (lampLit) {
                lampConePath.reset()
                lampConePath.moveTo(lampX - 6.5f * u, poleTopY + 5.0f * u)
                lampConePath.lineTo(lampX + 6.5f * u, poleTopY + 5.0f * u)
                lampConePath.lineTo(lampX + 20f * u, baseY)
                lampConePath.lineTo(lampX - 28f * u, baseY)
                lampConePath.close()
                canvas.drawPath(lampConePath, lampConeGlowPaint)
            }

            // Tiered brass pedestal base & slender brass stem
            canvas.drawOval(lampX - 6.8f * u, baseY - 3.2f * u, lampX + 6.8f * u, baseY + 0.8f * u, brassBasePaint)
            canvas.drawOval(lampX - 4.2f * u, baseY - 2.8f * u, lampX + 1.5f * u, baseY - 0.8f * u, brassHighlightPaint)
            canvas.drawOval(lampX - 6.8f * u, baseY - 3.2f * u, lampX + 6.8f * u, baseY + 0.8f * u, inkOuterPaint)

            canvas.drawLine(lampX, baseY - 2.6f * u, lampX, poleTopY, inkOuterPaint)

            // Tiny brass pull-chain with round bead under lampshade
            if (setupProgress > 0.7f) {
                val chainX = lampX - 3.2f * u
                canvas.drawLine(chainX, poleTopY + 4.2f * u, chainX, poleTopY + 9.2f * u, inkDetailPaint)
                canvas.drawCircle(chainX, poleTopY + 9.8f * u, 1.1f * u, brassBasePaint)
                canvas.drawCircle(chainX, poleTopY + 9.8f * u, 1.1f * u, inkDetailPaint)
            }

            // Pleated bell lampshade with vertical comic pleat ribs
            if (setupProgress > 0.4f) {
                lampShadePath.reset()
                lampShadePath.moveTo(lampX - 4.6f * u, poleTopY - 5.8f * u)
                lampShadePath.lineTo(lampX + 4.6f * u, poleTopY - 5.8f * u)
                lampShadePath.quadTo(lampX + 8.6f * u, poleTopY - 0.5f * u, lampX + 9.0f * u, poleTopY + 4.6f * u)
                lampShadePath.quadTo(lampX, poleTopY + 6.0f * u, lampX - 9.0f * u, poleTopY + 4.6f * u)
                lampShadePath.quadTo(lampX - 8.6f * u, poleTopY - 0.5f * u, lampX - 4.6f * u, poleTopY - 5.8f * u)
                lampShadePath.close()

                canvas.drawPath(lampShadePath, if (lampLit) lampShadeLitPaint else lampShadeWarmPaint)
                // Pleat lines
                canvas.drawLine(lampX - 2.2f * u, poleTopY - 5.4f * u, lampX - 4.5f * u, poleTopY + 4.8f * u, inkDetailPaint)
                canvas.drawLine(lampX, poleTopY - 5.6f * u, lampX, poleTopY + 5.2f * u, inkDetailPaint)
                canvas.drawLine(lampX + 2.2f * u, poleTopY - 5.4f * u, lampX + 4.5f * u, poleTopY + 4.8f * u, inkDetailPaint)
                canvas.drawPath(lampShadePath, inkOuterPaint)
                // Brass finial knob on top
                canvas.drawCircle(lampX, poleTopY - 6.8f * u, 1.3f * u, brassBasePaint)
                canvas.drawCircle(lampX, poleTopY - 6.8f * u, 1.3f * u, inkDetailPaint)
            }
            return
        }

        // Open Forest-Green Hardcover Book held cozily centered in Ace's 3/4-front lap!
        if (t in 1.7f..(dur - 0.8f)) {
            val bookX = snapshot.x + snapshot.facing * (0.8f * u)
            val bookY = snapshot.y - 10.6f * u

            canvas.save()
            canvas.translate(bookX, bookY)

            // Open forest-green hardcover boards & dark spine
            canvas.drawRoundRect(-8.8f * u, -4.0f * u, 8.8f * u, 4.8f * u, 1.8f * u, 1.8f * u, bookGreenCoverPaint)
            canvas.drawRoundRect(-1.5f * u, -4.0f * u, 1.5f * u, 5.0f * u, 1.0f * u, 1.0f * u, bookSpineDarkPaint)
            canvas.drawRoundRect(-8.8f * u, -4.0f * u, 8.8f * u, 4.8f * u, 1.8f * u, 1.8f * u, inkOuterPaint)

            // Curved left & right cream pages meeting at the spine crease
            bookPageLeftPath.reset()
            bookPageLeftPath.moveTo(0f, -3.6f * u)
            bookPageLeftPath.quadTo(-3.8f * u, -5.2f * u, -7.6f * u, -4.2f * u)
            bookPageLeftPath.lineTo(-7.4f * u, 3.0f * u)
            bookPageLeftPath.quadTo(-3.6f * u, 2.0f * u, 0f, 3.4f * u)
            bookPageLeftPath.close()
            canvas.drawPath(bookPageLeftPath, bookCreamPagePaint)
            canvas.drawPath(bookPageLeftPath, inkDetailPaint)

            bookPageRightPath.reset()
            bookPageRightPath.moveTo(0f, -3.6f * u)
            bookPageRightPath.quadTo(3.8f * u, -5.2f * u, 7.6f * u, -4.2f * u)
            bookPageRightPath.lineTo(7.4f * u, 3.0f * u)
            bookPageRightPath.quadTo(3.6f * u, 2.0f * u, 0f, 3.4f * u)
            bookPageRightPath.close()
            canvas.drawPath(bookPageRightPath, bookCreamPagePaint)
            canvas.drawPath(bookPageRightPath, inkDetailPaint)

            // Subtle comic text lines on both open pages
            for (row in -1..1) {
                val ly = row * 1.6f * u - 0.6f * u
                canvas.drawLine(-6.0f * u, ly, -1.6f * u, ly + 0.3f * u, inkDetailPaint)
                canvas.drawLine(1.6f * u, ly + 0.3f * u, 6.0f * u, ly, inkDetailPaint)
            }

            // Smooth animated page turn every 4.6 seconds
            val pageCycle = (t - 1.7f) % 4.6f
            if (pageCycle < 0.55f) {
                val flipProgress = pageCycle / 0.55f
                val flipTipX = cos(flipProgress * Math.PI.toFloat()) * 6.8f * u
                val flipLiftY = -sin(flipProgress * Math.PI.toFloat()) * 4.4f * u
                canvas.drawLine(0f, -0.5f * u, flipTipX, -2.2f * u + flipLiftY, inkOuterPaint)
            }

            canvas.restore()
        }
    }

    /**
     * 66-second Glossy Red Diamond-Frame Cruiser Bicycle (matches 1000026105.jpg!).
     */
    fun drawBicycle(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        wheelAngleRad: Float,
        u: Float
    ) {
        inkOuterPaint.strokeWidth = (1.72f * u).coerceAtLeast(1.5f)
        inkDetailPaint.strokeWidth = (1.0f * u).coerceAtLeast(0.9f)
        bikeTubeCasingPaint.strokeWidth = (4.8f * u).coerceAtLeast(3.5f)
        bikeCrimsonPaint.strokeWidth = (2.7f * u).coerceAtLeast(2.0f)
        tireStrokePaint.strokeWidth = (3.2f * u).coerceAtLeast(2.4f)
        rimSilverStrokePaint.strokeWidth = (1.4f * u).coerceAtLeast(1.1f)

        canvas.save()
        canvas.translate(snapshot.x, snapshot.y)
        canvas.scale(snapshot.facing.toFloat(), 1f)

        val rearWheelX = -14.0f * u
        val frontWheelX = 14.8f * u
        val wheelRadius = 8.2f * u
        val axleY = -wheelRadius - 1.4f * u

        drawSpokedBikeWheel(canvas, rearWheelX, axleY, wheelRadius, wheelAngleRad, u)
        drawSpokedBikeWheel(canvas, frontWheelX, axleY, wheelRadius, wheelAngleRad, u)

        val crankX = -1.6f * u
        val crankY = axleY + 0.6f * u
        val seatPostTopX = -5.8f * u
        val seatPostTopY = -20.2f * u
        val headTubeTopX = 10.8f * u
        val headTubeTopY = -21.6f * u

        // Draw dark ink outer casing first, then glossy crimson frame tubes inside!
        for (pass in 0..1) {
            val p = if (pass == 0) bikeTubeCasingPaint else bikeCrimsonPaint
            canvas.drawLine(rearWheelX, axleY, crankX, crankY, p)
            canvas.drawLine(rearWheelX, axleY, seatPostTopX, seatPostTopY + 2.2f * u, p)
            canvas.drawLine(crankX, crankY, seatPostTopX, seatPostTopY, p)
            canvas.drawLine(crankX, crankY, headTubeTopX, headTubeTopY + 3.2f * u, p)
            canvas.drawLine(seatPostTopX, seatPostTopY + 2.2f * u, headTubeTopX, headTubeTopY + 3.2f * u, p)
            canvas.drawLine(frontWheelX, axleY, headTubeTopX, headTubeTopY, p)
        }

        // Chrome stem, swept cruiser handlebars, brown grip & brass bell
        canvas.drawLine(headTubeTopX, headTubeTopY, headTubeTopX - 1.6f * u, headTubeTopY - 4.8f * u, inkOuterPaint)
        canvas.drawLine(headTubeTopX - 1.6f * u, headTubeTopY - 4.8f * u, headTubeTopX - 6.6f * u, headTubeTopY - 3.6f * u, inkOuterPaint)
        canvas.drawRoundRect(
            headTubeTopX - 7.8f * u,
            headTubeTopY - 4.6f * u,
            headTubeTopX - 4.8f * u,
            headTubeTopY - 2.6f * u,
            1.2f * u,
            1.2f * u,
            barkBrownPaint
        )
        canvas.drawCircle(headTubeTopX - 0.5f * u, headTubeTopY - 5.6f * u, 1.75f * u, brassBasePaint)
        canvas.drawCircle(headTubeTopX - 0.5f * u, headTubeTopY - 5.6f * u, 1.75f * u, inkDetailPaint)

        // Periodic cheerful brass bike-bell ring lines!
        val bellWindow = snapshot.stateTimeSec % 11.0f
        if (bellWindow in 3.0f..3.6f) {
            burstRayPaint.strokeWidth = (1.4f * u).coerceAtLeast(1.1f)
            canvas.drawArc(
                headTubeTopX - 4.0f * u,
                headTubeTopY - 10.2f * u,
                headTubeTopX + 3.0f * u,
                headTubeTopY - 4.0f * u,
                200f,
                140f,
                false,
                burstRayPaint
            )
        }

        // Stitched saddle-brown leather bicycle seat
        canvas.drawRoundRect(
            seatPostTopX - 4.8f * u,
            seatPostTopY - 2.5f * u,
            seatPostTopX + 4.5f * u,
            seatPostTopY + 1.1f * u,
            2.2f * u,
            2.2f * u,
            barkBrownPaint
        )
        canvas.drawRoundRect(
            seatPostTopX - 4.8f * u,
            seatPostTopY - 2.5f * u,
            seatPostTopX + 4.5f * u,
            seatPostTopY + 1.1f * u,
            2.2f * u,
            2.2f * u,
            inkOuterPaint
        )

        // Silver chainring & rotating crank pedal
        val pedalX = crankX + cos(wheelAngleRad) * 4.4f * u
        val pedalY = crankY + sin(wheelAngleRad) * 4.4f * u
        canvas.drawCircle(crankX, crankY, 2.8f * u, poleHighlightPaint)
        canvas.drawCircle(crankX, crankY, 2.8f * u, inkDetailPaint)
        canvas.drawLine(crankX, crankY, pedalX, pedalY, inkOuterPaint)
        canvas.drawRoundRect(pedalX - 2.0f * u, pedalY - 0.9f * u, pedalX + 2.0f * u, pedalY + 0.9f * u, 0.8f * u, 0.8f * u, barkShadowPaint)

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
        for (k in 0..5) {
            val a = angleRad + k * (Math.PI.toFloat() / 6f)
            val sx = cos(a) * (r - 1.8f * u)
            val sy = sin(a) * (r - 1.8f * u)
            canvas.drawLine(cx - sx, cy - sy, cx + sx, cy + sy, inkDetailPaint)
        }
        canvas.drawCircle(cx, cy, r - 1.6f * u, rimSilverStrokePaint)
        canvas.drawCircle(cx, cy, r, tireStrokePaint)
        canvas.drawCircle(cx, cy, r + 1.0f * u, inkDetailPaint)
        canvas.drawCircle(cx, cy, 1.5f * u, poleSteelPaint)
    }

    /**
     * 70-second Tall Pole-Mounted Side-Screen Basketball Shootaround (matches 1000026105.jpg!).
     */
    fun computeBasketballJumpOffset(stateTimeSec: Float, u: Float): Float {
        if (stateTimeSec < 1.0f) return 0f
        val cycle = (stateTimeSec - 1.0f) % 4.2f
        return if (cycle in 1.55f..2.25f) {
            val p = (cycle - 1.55f) / 0.70f
            -sin(p * Math.PI.toFloat()) * 12.2f * u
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
        inkOuterPaint.strokeWidth = (1.75f * u).coerceAtLeast(1.5f)
        inkDetailPaint.strokeWidth = (1.05f * u).coerceAtLeast(0.95f)
        netWhitePaint.strokeWidth = (1.35f * u).coerceAtLeast(1.15f)
        poleHighlightPaint.strokeWidth = (1.15f * u).coerceAtLeast(1.0f)

        val t = snapshot.stateTimeSec
        val onLeftWall = snapshot.facing < 0
        val wallX = if (onLeftWall) 0f else screenWidthPx.toFloat()
        val inwardDir = if (onLeftWall) 1f else -1f

        val deploy = (t / 0.70f).coerceIn(0f, 1f)
        val poleX = wallX + inwardDir * (5.2f * u * deploy)
        val boardX = wallX + inwardDir * (9.5f * u * deploy)
        val floorBaseY = snapshot.y
        val rimY = floorBaseY - 64f * u
        val rimCenterX = boardX + inwardDir * (12.2f * u * deploy)
        val rimRadiusX = 7.8f * u

        // 1. Tall Floor-Standing Metallic Pole & Baseplate along the side of the screen (matches 1000026105.jpg!)
        val poleLeft = min(wallX, poleX - 2.0f * u)
        val poleRight = max(wallX, poleX + 2.0f * u)
        canvas.drawRoundRect(
            poleX - 8.5f * u * deploy,
            floorBaseY - 3.2f * u,
            poleX + 8.5f * u * deploy,
            floorBaseY + 0.5f * u,
            1.8f * u,
            1.8f * u,
            poleSteelPaint
        )
        canvas.drawRoundRect(
            poleX - 8.5f * u * deploy,
            floorBaseY - 3.2f * u,
            poleX + 8.5f * u * deploy,
            floorBaseY + 0.5f * u,
            1.8f * u,
            1.8f * u,
            inkOuterPaint
        )

        canvas.drawRect(poleX - 2.0f * u, rimY - 14f * u, poleX + 2.0f * u, floorBaseY - 3.0f * u, poleSteelPaint)
        canvas.drawLine(poleX - 0.6f * u, rimY - 13f * u, poleX - 0.6f * u, floorBaseY - 3.5f * u, poleHighlightPaint)
        canvas.drawRect(poleX - 2.0f * u, rimY - 14f * u, poleX + 2.0f * u, floorBaseY - 3.0f * u, inkOuterPaint)
        val _unused = poleLeft + poleRight

        // Angled top support arms & comic white backboard with red shooter's square trim
        canvas.drawLine(poleX, rimY - 12f * u, boardX, rimY - 15f * u, inkOuterPaint)
        canvas.drawLine(poleX, rimY + 2f * u, boardX, rimY + 2f * u, inkOuterPaint)

        val bbLeft = min(boardX - 2.2f * u, boardX + 2.2f * u)
        val bbRight = max(boardX - 2.2f * u, boardX + 2.2f * u)
        canvas.drawRoundRect(bbLeft, rimY - 25f * u, bbRight, rimY + 7.5f * u, 2.0f * u, 2.0f * u, backboardWhitePaint)
        canvas.drawLine(
            boardX + inwardDir * 0.8f * u,
            rimY - 13f * u,
            boardX + inwardDir * 0.8f * u,
            rimY - 1f * u,
            rimOrangePaint.apply { strokeWidth = 1.6f * u }
        )
        canvas.drawRoundRect(bbLeft, rimY - 25f * u, bbRight, rimY + 7.5f * u, 2.0f * u, 2.0f * u, inkOuterPaint)

        // 2. Ball Trajectory across 4.2s Shot Cycle (Dribble -> High Swish / Bank Shot -> Net Drop -> Rebound)
        var ballX = snapshot.x + snapshot.facing * (12.5f * u)
        var ballY = snapshot.y - 12.5f * u
        var ballRotDeg = 0f
        var netSwish = 0f

        if (t >= 1.0f) {
            val shotIndex = ((t - 1.0f) / 4.2f).toInt()
            val cycle = (t - 1.0f) % 4.2f
            val isBankShot = (shotIndex % 3 == 2)

            when {
                cycle < 1.65f -> {
                    val bounce = abs(sin(cycle * 8.6f))
                    ballX = snapshot.x + snapshot.facing * (13.8f * u)
                    ballY = (snapshot.y - 5.2f * u) - bounce * (14.2f * u)
                    ballRotDeg = cycle * 160f
                }
                cycle < 2.95f -> {
                    val p = (cycle - 1.65f) / 1.30f
                    val startX = snapshot.x + snapshot.facing * (8.5f * u)
                    val startY = snapshot.y - 32.5f * u
                    val aimX = if (isBankShot && p < 0.78f) {
                        boardX + inwardDir * (4.5f * u)
                    } else {
                        rimCenterX
                    }
                    val targetY = rimY + 2.0f * u

                    ballX = if (isBankShot && p >= 0.78f) {
                        val bp = (p - 0.78f) / 0.22f
                        (boardX + inwardDir * 4.5f * u) + (rimCenterX - (boardX + inwardDir * 4.5f * u)) * bp
                    } else {
                        startX + (aimX - startX) * (if (isBankShot) (p / 0.78f) else p)
                    }

                    val linearY = startY + (targetY - startY) * p
                    val arcLift = sin(p * Math.PI.toFloat()) * (39f * u)
                    ballY = linearY - arcLift
                    ballRotDeg = -p * 420f * snapshot.facing

                    if (p > 0.84f) {
                        netSwish = sin(((p - 0.84f) / 0.16f) * Math.PI.toFloat())
                    }
                }
                else -> {
                    val p = (cycle - 2.95f) / 1.25f
                    if (p < 0.26f) {
                        netSwish = (1f - p / 0.26f) * 0.85f
                    }
                    val endX = snapshot.x + snapshot.facing * (12.5f * u)
                    ballX = rimCenterX + (endX - rimCenterX) * p
                    val dropBounce = abs(sin(p * Math.PI.toFloat() * 1.5f))
                    ballY = if (p < 0.44f) {
                        val dp = p / 0.44f
                        (rimY + 4.5f * u) + (snapshot.y - 5.2f * u - (rimY + 4.5f * u)) * (dp * dp)
                    } else {
                        (snapshot.y - 5.2f * u) - dropBounce * (16.5f * u)
                    }
                    ballRotDeg = p * 260f
                }
            }
        }

        // 3. Illustrated Comic Basketball with Rotating Curved Seams & Highlight
        if (deploy >= 0.90f) {
            val br = 5.2f * u
            canvas.save()
            canvas.translate(ballX, ballY)
            canvas.rotate(ballRotDeg)
            canvas.drawCircle(0f, 0f, br, ballOrangePaint)
            canvas.drawCircle(-br * 0.32f, -br * 0.32f, br * 0.42f, ballHighlightPaint)
            canvas.drawLine(-br * 0.92f, 0f, br * 0.92f, 0f, inkDetailPaint)
            canvas.drawLine(0f, -br * 0.92f, 0f, br * 0.92f, inkDetailPaint)
            canvas.drawArc(-br * 0.68f, -br * 0.88f, br * 0.68f, br * 0.88f, -65f, 130f, false, inkDetailPaint)
            canvas.drawCircle(0f, 0f, br, inkOuterPaint)
            canvas.restore()
        }

        // 4. Diamond-Mesh Woven Net & Orange Rim Drawn in Front of Ball for Authentic Swish!
        val rimLeft = rimCenterX - rimRadiusX * deploy
        val rimRight = rimCenterX + rimRadiusX * deploy
        val netTopY = rimY + 1.6f * u
        val netBottomY = rimY + (15.0f - netSwish * 2.8f) * u
        val netPinch = (4.8f - netSwish * 1.8f) * u * deploy
        val flareX = netSwish * inwardDir * 3.4f * u

        val botLeft = rimCenterX - netPinch + flareX
        val botRight = rimCenterX + netPinch + flareX

        netPath.reset()
        // Outer net silhouette
        netPath.moveTo(rimLeft, netTopY)
        netPath.lineTo(botLeft, netBottomY)
        netPath.lineTo(botRight, netBottomY)
        netPath.lineTo(rimRight, netTopY)
        // Diamond-mesh diagonal cords matching 1000026105.jpg!
        for (c in 1..3) {
            val frac = c / 4f
            val topStartX = rimLeft + (rimRight - rimLeft) * frac
            val botEndA = botLeft + (botRight - botLeft) * ((frac + 0.35f).coerceAtMost(1f))
            val botEndB = botLeft + (botRight - botLeft) * ((frac - 0.35f).coerceAtLeast(0f))
            netPath.moveTo(topStartX, netTopY)
            netPath.lineTo(botEndA, netBottomY)
            netPath.moveTo(topStartX, netTopY)
            netPath.lineTo(botEndB, netBottomY)
        }
        canvas.drawPath(netPath, netWhitePaint)

        canvas.drawRoundRect(
            rimLeft,
            rimY - 1.8f * u,
            rimRight,
            rimY + 1.9f * u,
            1.6f * u,
            1.6f * u,
            rimOrangePaint
        )
        canvas.drawRoundRect(
            rimLeft,
            rimY - 1.8f * u,
            rimRight,
            rimY + 1.9f * u,
            1.6f * u,
            1.6f * u,
            inkOuterPaint
        )
    }

    /**
     * 64-second Slapstick Bonk & Orbiting Golden Comic Stars (synced to 32s 2-rep cycle!).
     */
    fun drawBonkEffects(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        u: Float
    ) {
        inkDetailPaint.strokeWidth = (1.25f * u).coerceAtLeast(1.1f)
        burstRayPaint.strokeWidth = (2.2f * u).coerceAtLeast(1.8f)
        orbitTrailPaint.strokeWidth = (1.1f * u).coerceAtLeast(0.95f)

        val cycle = snapshot.stateTimeSec % 32f

        // Comic nose-bonk starburst right at impact (4.50s .. 4.92s)
        if (cycle in 4.50f..4.92f) {
            val bt = (cycle - 4.50f) / 0.42f
            val burstX = snapshot.x + snapshot.facing * (14.5f * u)
            val burstY = snapshot.y - 25f * u
            val rIn = 3.2f * u
            val rOut = (8.5f + bt * 11f) * u
            for (i in 0 until 7) {
                val ang = i * (Math.PI.toFloat() * 2f / 7f) + 0.25f
                canvas.drawLine(
                    burstX + cos(ang) * rIn,
                    burstY + sin(ang) * rIn,
                    burstX + cos(ang) * rOut,
                    burstY + sin(ang) * rOut,
                    burstRayPaint
                )
            }
        }

        // Elliptical orbit ring + 3 golden 5-point comic stars while Ace lies tumbled on his back (4.72s .. 15.8s)
        if (cycle in 4.72f..15.8f) {
            val haloCenterX = snapshot.x - snapshot.facing * (11.5f * u)
            val haloCenterY = snapshot.y - 24.5f * u

            canvas.drawOval(
                haloCenterX - 12.2f * u,
                haloCenterY - 4.0f * u,
                haloCenterX + 12.2f * u,
                haloCenterY + 4.0f * u,
                orbitTrailPaint
            )

            for (i in 0..2) {
                val angle = snapshot.stateTimeSec * 4.8f + i * (Math.PI.toFloat() * 2f / 3f)
                val sx = haloCenterX + cos(angle) * (12.2f * u)
                val sy = haloCenterY + sin(angle) * (4.0f * u)
                drawComicFivePointStar(canvas, sx, sy, 3.6f * u)
            }
        }
    }

    private fun drawComicFivePointStar(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        starPath.reset()
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) radius else radius * 0.44f
            val a = i * (Math.PI.toFloat() / 5f) - (Math.PI.toFloat() * 0.5f)
            val px = cx + cos(a) * r
            val py = cy + sin(a) * r
            if (i == 0) starPath.moveTo(px, py) else starPath.lineTo(px, py)
        }
        starPath.close()
        canvas.drawPath(starPath, starGoldPaint)
        canvas.drawPath(starPath, inkDetailPaint)
    }
}
