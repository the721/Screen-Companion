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

class AviatorActivities(
    private val materials: VolumetricMaterials = VolumetricMaterials()
) {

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
        color = Color.parseColor("#231C19")
    }
    private val inkDetailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#231C19")
    }

    // Wood-grained ladder & bark log palette
    private val oakShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#8C5529")
    }
    private val rungFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#DFB183")
    }
    private val rungHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(135, 255, 240, 215)
    }
    private val barkShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#4A2B14")
    }
    private val logCutFacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#EED0AF")
    }
    private val logRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#8C5830")
    }
    private val stoneBasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#758394")
    }
    private val stoneHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#B0BECE")
    }

    // 3-layer comic campfire & marshmallow palette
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
    private val marshmallowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFFDF7")
    }

    // Pleated brass floor lamp & forest-green hardcover book palette
    private val lampShadeWarmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F4D475")
    }
    private val lampShadeLitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFF6CA")
    }
    private val lampConeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(46, 255, 228, 128)
    }
    private val bookGreenCoverPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#2D6A4F")
    }
    private val bookSpineDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#183B2B")
    }
    private val bookCreamPagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FAF6EC")
    }
    private val bookGutterShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(48, 120, 102, 74)
    }

    // Red Diamond-Frame Cruiser Bike palette
    private val bikeTubeCasingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#231C19")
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

    // Tall Pole-Mounted Side-Screen Basketball Hoop palette
    private val backboardGlassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(236, 244, 249, 255)
    }
    private val rimOrangePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#E85D04")
    }
    private val rimBackOrangePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#A83D02")
    }
    private val netWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(235, 248, 250, 252)
    }

    // Slapstick Bonk & Orbiting Comic Stars palette
    private val burstRayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#FFD166")
    }
    private val orbitTrailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(110, 255, 255, 255)
    }

    /**
     * 3D Wood-grained comic extension ladder with soft drop shadow, beveled oak side rails,
     * shaded cylindrical rungs with specular top lines, and brass/iron bolts.
     */
    fun drawLadder(
        canvas: Canvas,
        info: LadderRenderInfo,
        snapshot: ActorSnapshot,
        floorY: Float,
        u: Float
    ) {
        inkOuterPaint.strokeWidth = (1.68f * u).coerceAtLeast(1.45f)
        inkDetailPaint.strokeWidth = (0.98f * u).coerceAtLeast(0.85f)
        rungFillPaint.strokeWidth = (2.3f * u).coerceAtLeast(1.8f)
        rungHighlightPaint.strokeWidth = (0.85f * u).coerceAtLeast(0.75f)
        oakShadePaint.strokeWidth = (1.15f * u).coerceAtLeast(0.95f)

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
                canvas.drawLine(rx - 0.5f * u, -railHalfGap + 0.5f * u, rx - 0.5f * u, railHalfGap - 0.5f * u, rungHighlightPaint)
                rx += rungStep
            }

            inkOuterPaint.strokeWidth = (1.68f * u).coerceAtLeast(1.45f)
            materials.configureLinear(materials.oakWoodPaint, 0f, -railHalfGap - railHalfThick, 0f, -railHalfGap + railHalfThick)
            canvas.drawRoundRect(xStart, -railHalfGap - railHalfThick, xEnd, -railHalfGap + railHalfThick, 1.4f * u, 1.4f * u, materials.oakWoodPaint)
            canvas.drawRoundRect(xStart, -railHalfGap - railHalfThick, xEnd, -railHalfGap + railHalfThick, 1.4f * u, 1.4f * u, inkOuterPaint)

            materials.configureLinear(materials.oakWoodPaint, 0f, railHalfGap - railHalfThick, 0f, railHalfGap + railHalfThick)
            canvas.drawRoundRect(xStart, railHalfGap - railHalfThick, xEnd, railHalfGap + railHalfThick, 1.4f * u, 1.4f * u, materials.oakWoodPaint)
            canvas.drawRoundRect(xStart, railHalfGap - railHalfThick, xEnd, railHalfGap + railHalfThick, 1.4f * u, 1.4f * u, inkOuterPaint)

            canvas.restore()
            return
        }

        val actualBaseY = max(floorY, info.baseY)
        val dx = info.topX - info.baseX
        val dy = (info.topY - 3.5f * u) - actualBaseY
        val totalLen = max(14f * u, hypot(dx.toDouble(), dy.toDouble()).toFloat())

        val railOffset = 5.2f * u
        val railHalfW = 1.80f * u
        val leftBaseX = info.baseX - railOffset
        val rightBaseX = info.baseX + railOffset
        val leftTopX = info.topX - railOffset
        val rightTopX = info.topX + railOffset
        val topCapY = info.topY - 3.5f * u

        // Feathered base contact shadows
        materials.drawSoftShadow(canvas, leftBaseX, actualBaseY + 0.4f * u, 4.2f * u, 1.8f * u, 0.85f)
        materials.drawSoftShadow(canvas, rightBaseX, actualBaseY + 0.4f * u, 4.2f * u, 1.8f * u, 0.85f)

        // Shaded cylindrical wooden rungs with top specular highlight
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
            canvas.drawLine(rLeftX, ry - 0.65f * u, rRightX, ry - 0.65f * u, rungHighlightPaint)
        }

        inkOuterPaint.strokeWidth = (1.68f * u).coerceAtLeast(1.45f)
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
        // 3D side bevel behind main rail face
        railPath.reset()
        railPath.moveTo(bx + halfW * 0.4f, by)
        railPath.lineTo(tx + halfW * 0.4f, ty)
        railPath.lineTo(tx + halfW * 1.45f, ty + 0.8f * u)
        railPath.lineTo(bx + halfW * 1.45f, by)
        railPath.close()
        canvas.drawPath(railPath, materials.oakBevelPaint)

        railPath.reset()
        railPath.moveTo(bx - halfW, by)
        railPath.lineTo(tx - halfW, ty)
        railPath.quadTo(tx, ty - 1.8f * u, tx + halfW, ty)
        railPath.lineTo(bx + halfW, by)
        railPath.close()

        materials.configureLinear(materials.oakWoodPaint, tx - halfW, ty, bx + halfW, by)
        canvas.drawPath(railPath, materials.oakWoodPaint)
        canvas.drawLine(bx - halfW * 0.45f, by - 1f * u, tx - halfW * 0.45f, ty + 1f * u, rungHighlightPaint)
        canvas.drawLine(bx + halfW * 0.42f, by - 1f * u, tx + halfW * 0.42f, ty + 1f * u, oakShadePaint)
        canvas.drawPath(railPath, inkOuterPaint)

        for (i in 1 until rungCount) {
            val t = i.toFloat() / rungCount.toFloat()
            val rx = bx + (tx - bx) * t
            val ry = by + (ty - by) * t
            canvas.drawCircle(rx, ry, 0.82f * u, materials.brassPaint)
            canvas.drawCircle(rx, ry, 0.82f * u, inkDetailPaint)
        }
    }

    /**
     * Warm-lit Campfire Scene:
     * - Background layer: 3D cylindrical bark log seat with tree-ring cut face & soft shadow.
     * - Foreground layer: Pulsing multi-stop radial amber hearth glow, river stones, split logs,
     *   translucent 3-layer flames, glowing embers, and toasted marshmallow.
     */
    fun drawCampfireScene(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        u: Float,
        backgroundLayer: Boolean
    ) {
        inkOuterPaint.strokeWidth = (1.68f * u).coerceAtLeast(1.45f)
        inkDetailPaint.strokeWidth = (0.98f * u).coerceAtLeast(0.85f)
        logRingPaint.strokeWidth = (0.9f * u).coerceAtLeast(0.8f)

        val t = snapshot.stateTimeSec
        val dur = snapshot.stateDurationSec.coerceAtLeast(12f)
        val fireBaseY = snapshot.y

        if (backgroundLayer) {
            val seatCenterX = snapshot.x - snapshot.facing * (3.2f * u)
            val logHalfLen = 9.5f * u
            val logTopY = fireBaseY - 7.8f * u
            val logBotY = fireBaseY - 0.3f * u

            materials.drawSoftShadow(canvas, seatCenterX, fireBaseY + 0.4f * u, logHalfLen + 2.5f * u, 2.8f * u, 0.95f)

            materials.configureLinear(materials.barkLogPaint, seatCenterX, logTopY, seatCenterX, logBotY)
            canvas.drawRoundRect(seatCenterX - logHalfLen, logTopY, seatCenterX + logHalfLen, logBotY, 3.6f * u, 3.6f * u, materials.barkLogPaint)
            canvas.drawRoundRect(seatCenterX - logHalfLen, logTopY + 4.4f * u, seatCenterX + logHalfLen, logBotY, 2.8f * u, 2.8f * u, barkShadowPaint)
            canvas.drawRoundRect(seatCenterX - logHalfLen, logTopY, seatCenterX + logHalfLen, logBotY, 3.6f * u, 3.6f * u, inkOuterPaint)

            canvas.drawLine(seatCenterX - 6f * u, logTopY + 2.4f * u, seatCenterX + 3f * u, logTopY + 2.4f * u, inkDetailPaint)
            canvas.drawLine(seatCenterX - 4f * u, logTopY + 5.0f * u, seatCenterX + 5f * u, logTopY + 5.0f * u, inkDetailPaint)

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

        materials.drawSoftShadow(canvas, fireCenterX, fireBaseY + 0.4f * u, 16f * u * buildScale, 3.2f * u, 0.9f)

        // 1. Crossed split firewood logs & shaded river-stone circle
        canvas.save()
        canvas.translate(fireCenterX, fireBaseY - 3.2f * u)
        canvas.scale(buildScale, buildScale)

        for (dir in intArrayOf(-1, 1)) {
            canvas.save()
            canvas.rotate(dir * 19f)
            materials.configureLinear(materials.barkLogPaint, 0f, -2.6f * u, 0f, 2.6f * u)
            canvas.drawRoundRect(-11.0f * u, -2.6f * u, 11.0f * u, 2.6f * u, 2.2f * u, 2.2f * u, materials.barkLogPaint)
            canvas.drawRoundRect(-11.0f * u, -2.6f * u, 11.0f * u, 2.6f * u, 2.2f * u, 2.2f * u, inkOuterPaint)
            val cutX = if (dir < 0) 8.4f * u else -11.0f * u
            canvas.drawOval(cutX, -2.3f * u, cutX + 2.6f * u, 2.3f * u, logCutFacePaint)
            canvas.drawOval(cutX, -2.3f * u, cutX + 2.6f * u, 2.3f * u, inkDetailPaint)
            canvas.restore()
        }

        for (s in -2..2) {
            val sx = s * 4.5f * u
            val sy = abs(s) * -0.35f * u
            canvas.drawOval(sx - 3.1f * u, sy + 0.2f * u, sx + 3.1f * u, sy + 3.8f * u, stoneBasePaint)
            canvas.drawOval(sx - 2.0f * u, sy + 0.6f * u, sx + 1.2f * u, sy + 2.0f * u, stoneHighlightPaint)
            canvas.drawOval(sx - 3.1f * u, sy + 0.2f * u, sx + 3.1f * u, sy + 3.8f * u, inkOuterPaint)
        }
        canvas.restore()

        // 2. Glowing Multi-Stop Radial Hearth Halo + Crackling 3-Layer Flames + Marshmallow
        if (t > 1.5f) {
            val fadeIn = ((t - 1.5f) / 0.8f).coerceIn(0f, 1f)
            val fadeOut = ((dur - t) / 1.4f).coerceIn(0f, 1f)
            val flameScale = min(fadeIn, fadeOut)

            if (flameScale > 0.04f) {
                val glowPulse = 1f + sin(t * 11f) * 0.08f
                materials.drawRadialGlow(
                    canvas = canvas,
                    cx = fireCenterX,
                    cy = fireBaseY - 12f * u,
                    radiusX = 34f * u * flameScale * glowPulse,
                    radiusY = 26f * u * flameScale * glowPulse,
                    paint = materials.fireGlowPaint,
                    alpha = (210f * flameScale).toInt()
                )

                val mainSway = sin(t * 9.5f) * 2.8f * u
                val sideSway = cos(t * 12.2f) * 1.8f * u
                val hMain = (22.0f + sin(t * 14.5f) * 3.4f) * u * flameScale

                flameOuterPath.reset()
                flameOuterPath.moveTo(fireCenterX - 9.8f * u * flameScale, fireBaseY - 3.6f * u)
                flameOuterPath.cubicTo(
                    fireCenterX - 12.0f * u * flameScale, fireBaseY - hMain * 0.45f,
                    fireCenterX - 7.5f * u * flameScale + sideSway, fireBaseY - hMain * 0.82f,
                    fireCenterX - 4.2f * u * flameScale, fireBaseY - hMain * 0.58f
                )
                flameOuterPath.cubicTo(
                    fireCenterX - 3.5f * u * flameScale, fireBaseY - hMain * 0.88f,
                    fireCenterX + mainSway, fireBaseY - 4.2f * u - hMain,
                    fireCenterX + 3.8f * u * flameScale, fireBaseY - hMain * 0.62f
                )
                flameOuterPath.cubicTo(
                    fireCenterX + 7.2f * u * flameScale - sideSway, fireBaseY - hMain * 0.80f,
                    fireCenterX + 11.8f * u * flameScale, fireBaseY - hMain * 0.42f,
                    fireCenterX + 9.6f * u * flameScale, fireBaseY - 3.6f * u
                )
                flameOuterPath.close()
                canvas.drawPath(flameOuterPath, flameRedOrangePaint)
                canvas.drawPath(flameOuterPath, inkOuterPaint)

                flameMidPath.reset()
                flameMidPath.moveTo(fireCenterX - 6.6f * u * flameScale, fireBaseY - 3.6f * u)
                flameMidPath.quadTo(
                    fireCenterX - 7.2f * u * flameScale, fireBaseY - hMain * 0.52f,
                    fireCenterX + mainSway * 0.7f, fireBaseY - 3.8f * u - hMain * 0.78f
                )
                flameMidPath.quadTo(
                    fireCenterX + 7.2f * u * flameScale, fireBaseY - hMain * 0.52f,
                    fireCenterX + 6.6f * u * flameScale, fireBaseY - 3.6f * u
                )
                flameMidPath.close()
                canvas.drawPath(flameMidPath, flameTangerinePaint)

                flameCorePath.reset()
                flameCorePath.moveTo(fireCenterX - 3.8f * u * flameScale, fireBaseY - 3.6f * u)
                flameCorePath.quadTo(
                    fireCenterX - 4.0f * u * flameScale, fireBaseY - hMain * 0.36f,
                    fireCenterX + mainSway * 0.4f, fireBaseY - 3.6f * u - hMain * 0.50f
                )
                flameCorePath.quadTo(
                    fireCenterX + 4.0f * u * flameScale, fireBaseY - hMain * 0.36f,
                    fireCenterX + 3.8f * u * flameScale, fireBaseY - 3.6f * u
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

                // Haloed drifting embers + wispy smoke puffs
                for (e in 0..3) {
                    val cycle = ((t * 1.15f + e * 0.25f) % 1f)
                    val ex = fireCenterX + sin(t * 5.2f + e * 1.9f) * 6.2f * u
                    val ey = fireBaseY - 11f * u - cycle * 30f * u
                    val er = (1.6f * (1f - cycle)).coerceAtLeast(0.45f) * u
                    materials.drawRadialGlow(canvas, ex, ey, er * 2.5f, er * 2.5f, materials.fireGlowPaint, (140f * (1f - cycle)).toInt())
                    canvas.drawCircle(ex, ey, er, flameGoldCorePaint)
                }

                // Marshmallow skewer roasting
                if (t in 4.0f..(dur - 3.0f)) {
                    val roastCycle = (t - 4.0f) % 24.0f
                    val toastRatio = (roastCycle / 18.0f).coerceIn(0f, 1f)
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
                    canvas.drawRoundRect(tipX - 2.8f * u, tipY - 3.4f * u, tipX + 2.8f * u, tipY + 2.0f * u, 1.6f * u, 1.6f * u, marshmallowPaint)
                    canvas.drawRoundRect(tipX - 2.8f * u, tipY - 3.4f * u, tipX + 2.8f * u, tipY + 2.0f * u, 1.6f * u, 1.6f * u, inkOuterPaint)
                }
            }
        }
    }

    /**
     * Cozy Reading Scene with buttery-soft radial lamp glow halo, brushed brass floor lamp,
     * pleated bell lampshade, and 3D forest-green hardcover book with animated curving page turn.
     */
    fun drawReadingLampAndBook(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        u: Float,
        drawBookOnly: Boolean
    ) {
        inkOuterPaint.strokeWidth = (1.68f * u).coerceAtLeast(1.45f)
        inkDetailPaint.strokeWidth = (0.95f * u).coerceAtLeast(0.85f)
        val t = snapshot.stateTimeSec
        val dur = snapshot.stateDurationSec.coerceAtLeast(12f)

        if (!drawBookOnly) {
            val lampX = snapshot.x + snapshot.facing * (16.5f * u)
            val baseY = snapshot.y
            val setupProgress = (t / 0.8f).coerceIn(0f, 1f)
            val poleTopY = baseY - (37.5f * u * setupProgress)
            val lampLit = t in 1.1f..(dur - 1.0f)

            materials.drawSoftShadow(canvas, lampX, baseY + 0.4f * u, 7.6f * u, 2.2f * u, 0.9f)

            if (lampLit) {
                // Large soft radial lamp aura + downward reading cone
                materials.drawRadialGlow(
                    canvas = canvas,
                    cx = lampX - snapshot.facing * 2f * u,
                    cy = poleTopY + 3f * u,
                    radiusX = 32f * u,
                    radiusY = 34f * u,
                    paint = materials.lampGlowPaint,
                    alpha = 215
                )

                lampConePath.reset()
                lampConePath.moveTo(lampX - 6.5f * u, poleTopY + 5.0f * u)
                lampConePath.lineTo(lampX + 6.5f * u, poleTopY + 5.0f * u)
                lampConePath.lineTo(lampX + 20f * u, baseY)
                lampConePath.lineTo(lampX - 28f * u, baseY)
                lampConePath.close()
                canvas.drawPath(lampConePath, lampConeGlowPaint)
            }

            // Brushed brass pedestal base & specular stem
            materials.configureLinear(materials.brassPaint, lampX - 6.8f * u, baseY - 2f * u, lampX + 6.8f * u, baseY)
            canvas.drawOval(lampX - 6.8f * u, baseY - 3.2f * u, lampX + 6.8f * u, baseY + 0.8f * u, materials.brassPaint)
            canvas.drawOval(lampX - 6.8f * u, baseY - 3.2f * u, lampX + 6.8f * u, baseY + 0.8f * u, inkOuterPaint)

            canvas.drawLine(lampX, baseY - 2.6f * u, lampX, poleTopY, inkOuterPaint)

            if (setupProgress > 0.7f) {
                val chainX = lampX - 3.2f * u
                canvas.drawLine(chainX, poleTopY + 4.2f * u, chainX, poleTopY + 9.2f * u, inkDetailPaint)
                materials.configureLinear(materials.brassPaint, chainX, poleTopY + 8.7f * u, chainX, poleTopY + 10.9f * u)
                canvas.drawCircle(chainX, poleTopY + 9.8f * u, 1.1f * u, materials.brassPaint)
                canvas.drawCircle(chainX, poleTopY + 9.8f * u, 1.1f * u, inkDetailPaint)
            }

            if (setupProgress > 0.4f) {
                lampShadePath.reset()
                lampShadePath.moveTo(lampX - 4.6f * u, poleTopY - 5.8f * u)
                lampShadePath.lineTo(lampX + 4.6f * u, poleTopY - 5.8f * u)
                lampShadePath.quadTo(lampX + 8.6f * u, poleTopY - 0.5f * u, lampX + 9.0f * u, poleTopY + 4.6f * u)
                lampShadePath.quadTo(lampX, poleTopY + 6.0f * u, lampX - 9.0f * u, poleTopY + 4.6f * u)
                lampShadePath.quadTo(lampX - 8.6f * u, poleTopY - 0.5f * u, lampX - 4.6f * u, poleTopY - 5.8f * u)
                lampShadePath.close()

                canvas.drawPath(lampShadePath, if (lampLit) lampShadeLitPaint else lampShadeWarmPaint)
                canvas.drawLine(lampX - 2.2f * u, poleTopY - 5.4f * u, lampX - 4.5f * u, poleTopY + 4.8f * u, inkDetailPaint)
                canvas.drawLine(lampX, poleTopY - 5.6f * u, lampX, poleTopY + 5.2f * u, inkDetailPaint)
                canvas.drawLine(lampX + 2.2f * u, poleTopY - 5.4f * u, lampX + 4.5f * u, poleTopY + 4.8f * u, inkDetailPaint)
                canvas.drawPath(lampShadePath, inkOuterPaint)

                materials.configureLinear(materials.brassPaint, lampX, poleTopY - 8.1f * u, lampX, poleTopY - 5.5f * u)
                canvas.drawCircle(lampX, poleTopY - 6.8f * u, 1.3f * u, materials.brassPaint)
                canvas.drawCircle(lampX, poleTopY - 6.8f * u, 1.3f * u, inkDetailPaint)
            }
            return
        }

        // Open 3D Forest-Green Hardcover Book held in Ace's lap
        if (t in 1.7f..(dur - 0.8f)) {
            val bookX = snapshot.x + snapshot.facing * (0.8f * u)
            val bookY = snapshot.y - 10.6f * u

            canvas.save()
            canvas.translate(bookX, bookY)

            canvas.drawRoundRect(-8.8f * u, -4.0f * u, 8.8f * u, 4.8f * u, 1.8f * u, 1.8f * u, bookGreenCoverPaint)
            canvas.drawRoundRect(-1.5f * u, -4.0f * u, 1.5f * u, 5.0f * u, 1.0f * u, 1.0f * u, bookSpineDarkPaint)
            canvas.drawRoundRect(-8.8f * u, -4.0f * u, 8.8f * u, 4.8f * u, 1.8f * u, 1.8f * u, inkOuterPaint)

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

            // Spine gutter depth shading
            canvas.drawRect(-1.3f * u, -3.8f * u, 1.3f * u, 3.4f * u, bookGutterShadePaint)

            for (row in -1..1) {
                val ly = row * 1.6f * u - 0.6f * u
                canvas.drawLine(-6.0f * u, ly, -1.6f * u, ly + 0.3f * u, inkDetailPaint)
                canvas.drawLine(1.6f * u, ly + 0.3f * u, 6.0f * u, ly, inkDetailPaint)
            }

            // Curved 3D animated page turn
            val pageCycle = (t - 1.7f) % 4.6f
            if (pageCycle < 0.55f) {
                val flipProgress = pageCycle / 0.55f
                val flipTipX = cos(flipProgress * Math.PI.toFloat()) * 6.8f * u
                val flipLiftY = -sin(flipProgress * Math.PI.toFloat()) * 4.8f * u
                bookPageRightPath.reset()
                bookPageRightPath.moveTo(0f, -3.4f * u)
                bookPageRightPath.quadTo(flipTipX * 0.55f, -3.8f * u + flipLiftY, flipTipX, -3.2f * u + flipLiftY * 0.5f)
                bookPageRightPath.lineTo(flipTipX, 2.8f * u + flipLiftY * 0.4f)
                bookPageRightPath.quadTo(flipTipX * 0.55f, 2.4f * u + flipLiftY * 0.6f, 0f, 3.2f * u)
                bookPageRightPath.close()
                canvas.drawPath(bookPageRightPath, bookCreamPagePaint)
                canvas.drawPath(bookPageRightPath, inkDetailPaint)
            }

            canvas.restore()
        }
    }

    /**
     * 3D Glossy Red Diamond-Frame Cruiser Bicycle with far handlebar/pedal depth offset,
     * specular crimson tube highlights, metallic chrome rims/chainring, and brass bell.
     */
    fun drawBicycle(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        wheelAngleRad: Float,
        u: Float
    ) {
        inkOuterPaint.strokeWidth = (1.68f * u).coerceAtLeast(1.45f)
        inkDetailPaint.strokeWidth = (0.98f * u).coerceAtLeast(0.85f)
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

        val crankX = -1.6f * u
        val crankY = axleY + 0.6f * u
        val seatPostTopX = -5.8f * u
        val seatPostTopY = -20.2f * u
        val headTubeTopX = 10.8f * u
        val headTubeTopY = -21.6f * u

        // Far-side crank pedal (180 deg offset behind frame)
        val farPedalX = crankX - cos(wheelAngleRad) * 4.2f * u
        val farPedalY = crankY - sin(wheelAngleRad) * 4.2f * u
        canvas.drawLine(crankX, crankY, farPedalX, farPedalY, inkDetailPaint)
        canvas.drawRoundRect(farPedalX - 1.8f * u, farPedalY - 0.8f * u, farPedalX + 1.8f * u, farPedalY + 0.8f * u, 0.7f * u, 0.7f * u, barkShadowPaint)

        // Far-side handlebar grip peeking in 3D
        canvas.drawLine(headTubeTopX - 1.6f * u, headTubeTopY - 4.8f * u, headTubeTopX - 4.8f * u, headTubeTopY - 5.4f * u, inkDetailPaint)

        drawSpokedBikeWheel(canvas, rearWheelX, axleY, wheelRadius, wheelAngleRad, u)
        drawSpokedBikeWheel(canvas, frontWheelX, axleY, wheelRadius, wheelAngleRad, u)

        // Frame tubes (outer ink casing -> glossy crimson -> subtle specular top edge)
        for (pass in 0..1) {
            val p = if (pass == 0) bikeTubeCasingPaint else bikeCrimsonPaint
            canvas.drawLine(rearWheelX, axleY, crankX, crankY, p)
            canvas.drawLine(rearWheelX, axleY, seatPostTopX, seatPostTopY + 2.2f * u, p)
            canvas.drawLine(crankX, crankY, seatPostTopX, seatPostTopY, p)
            canvas.drawLine(crankX, crankY, headTubeTopX, headTubeTopY + 3.2f * u, p)
            canvas.drawLine(seatPostTopX, seatPostTopY + 2.2f * u, headTubeTopX, headTubeTopY + 3.2f * u, p)
            canvas.drawLine(frontWheelX, axleY, headTubeTopX, headTubeTopY, p)
        }
        canvas.drawLine(seatPostTopX + 1.2f * u, seatPostTopY + 1.5f * u, headTubeTopX - 1.0f * u, headTubeTopY + 2.5f * u, materials.scarletSpecularPaint)

        // Chrome stem, swept cruiser handlebars, leather grip & brass bell
        canvas.drawLine(headTubeTopX, headTubeTopY, headTubeTopX - 1.6f * u, headTubeTopY - 4.8f * u, inkOuterPaint)
        canvas.drawLine(headTubeTopX - 1.6f * u, headTubeTopY - 4.8f * u, headTubeTopX - 6.6f * u, headTubeTopY - 3.6f * u, inkOuterPaint)
        materials.configureLinear(materials.barkLogPaint, 0f, headTubeTopY - 4.6f * u, 0f, headTubeTopY - 2.6f * u)
        canvas.drawRoundRect(headTubeTopX - 7.8f * u, headTubeTopY - 4.6f * u, headTubeTopX - 4.8f * u, headTubeTopY - 2.6f * u, 1.2f * u, 1.2f * u, materials.barkLogPaint)

        materials.configureLinear(materials.brassPaint, headTubeTopX - 0.5f * u, headTubeTopY - 7.3f * u, headTubeTopX - 0.5f * u, headTubeTopY - 3.9f * u)
        canvas.drawCircle(headTubeTopX - 0.5f * u, headTubeTopY - 5.6f * u, 1.75f * u, materials.brassPaint)
        canvas.drawCircle(headTubeTopX - 0.5f * u, headTubeTopY - 5.6f * u, 1.75f * u, inkDetailPaint)

        val bellWindow = snapshot.stateTimeSec % 11.0f
        if (bellWindow in 3.0f..3.6f) {
            burstRayPaint.strokeWidth = (1.4f * u).coerceAtLeast(1.1f)
            canvas.drawArc(
                headTubeTopX - 4.0f * u, headTubeTopY - 10.2f * u,
                headTubeTopX + 3.0f * u, headTubeTopY - 4.0f * u,
                200f, 140f, false, burstRayPaint
            )
        }

        // Stitched saddle-brown leather seat
        materials.configureLinear(materials.barkLogPaint, 0f, seatPostTopY - 2.5f * u, 0f, seatPostTopY + 1.1f * u)
        canvas.drawRoundRect(seatPostTopX - 4.8f * u, seatPostTopY - 2.5f * u, seatPostTopX + 4.5f * u, seatPostTopY + 1.1f * u, 2.2f * u, 2.2f * u, materials.barkLogPaint)
        canvas.drawRoundRect(seatPostTopX - 4.8f * u, seatPostTopY - 2.5f * u, seatPostTopX + 4.5f * u, seatPostTopY + 1.1f * u, 2.2f * u, 2.2f * u, inkOuterPaint)

        // Metallic chrome chainring & near crank pedal
        val pedalX = crankX + cos(wheelAngleRad) * 4.4f * u
        val pedalY = crankY + sin(wheelAngleRad) * 4.4f * u
        materials.configureLinear(materials.chromePaint, crankX, crankY - 2.8f * u, crankX, crankY + 2.8f * u)
        canvas.drawCircle(crankX, crankY, 2.8f * u, materials.chromePaint)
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
        materials.configureLinear(materials.chromePaint, cx, cy - 1.5f * u, cx, cy + 1.5f * u)
        canvas.drawCircle(cx, cy, 1.5f * u, materials.chromePaint)
    }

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

    /**
     * 3D Pole-Mounted Basketball Hoop & Sphere-Shaded Basketball with split Back-Rim / Ball / Front-Rim+Net
     * depth sorting for an authentic swish through the hoop!
     */
    fun drawBasketballScene(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        screenWidthPx: Int,
        u: Float
    ) {
        inkOuterPaint.strokeWidth = (1.68f * u).coerceAtLeast(1.45f)
        inkDetailPaint.strokeWidth = (1.0f * u).coerceAtLeast(0.90f)
        netWhitePaint.strokeWidth = (1.30f * u).coerceAtLeast(1.1f)
        rimOrangePaint.strokeWidth = (2.1f * u).coerceAtLeast(1.6f)
        rimBackOrangePaint.strokeWidth = (2.0f * u).coerceAtLeast(1.5f)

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
        val rimRadiusY = 2.0f * u

        // 1. Soft shadow & Brushed Steel Pole & Baseplate
        materials.drawSoftShadow(canvas, poleX, floorBaseY + 0.4f * u, 9.5f * u * deploy, 2.4f * u, 0.9f)

        materials.configureLinear(materials.chromePaint, poleX - 8.5f * u, floorBaseY - 3.2f * u, poleX + 8.5f * u, floorBaseY + 0.5f * u)
        canvas.drawRoundRect(poleX - 8.5f * u * deploy, floorBaseY - 3.2f * u, poleX + 8.5f * u * deploy, floorBaseY + 0.5f * u, 1.8f * u, 1.8f * u, materials.chromePaint)
        canvas.drawRoundRect(poleX - 8.5f * u * deploy, floorBaseY - 3.2f * u, poleX + 8.5f * u * deploy, floorBaseY + 0.5f * u, 1.8f * u, 1.8f * u, inkOuterPaint)

        materials.configureLinear(materials.chromePaint, poleX - 2.0f * u, rimY, poleX + 2.0f * u, rimY)
        canvas.drawRect(poleX - 2.0f * u, rimY - 14f * u, poleX + 2.0f * u, floorBaseY - 3.0f * u, materials.chromePaint)
        canvas.drawRect(poleX - 2.0f * u, rimY - 14f * u, poleX + 2.0f * u, floorBaseY - 3.0f * u, inkOuterPaint)

        // Support arms & angled acrylic backboard
        canvas.drawLine(poleX, rimY - 12f * u, boardX, rimY - 15f * u, inkOuterPaint)
        canvas.drawLine(poleX, rimY + 2f * u, boardX, rimY + 2f * u, inkOuterPaint)

        val bbLeft = min(boardX - 2.2f * u, boardX + 2.2f * u)
        val bbRight = max(boardX - 2.2f * u, boardX + 2.2f * u)
        canvas.drawRoundRect(bbLeft, rimY - 25f * u, bbRight, rimY + 7.5f * u, 2.0f * u, 2.0f * u, backboardGlassPaint)
        canvas.drawLine(
            boardX + inwardDir * 0.8f * u, rimY - 13f * u,
            boardX + inwardDir * 0.8f * u, rimY - 1f * u,
            rimOrangePaint
        )
        canvas.drawRoundRect(bbLeft, rimY - 25f * u, bbRight, rimY + 7.5f * u, 2.0f * u, 2.0f * u, inkOuterPaint)

        // 2. Back half of 3D elliptical rim (drawn BEHIND ball!)
        val rimLeft = rimCenterX - rimRadiusX * deploy
        val rimRight = rimCenterX + rimRadiusX * deploy
        canvas.drawArc(
            rimLeft, rimY - rimRadiusY,
            rimRight, rimY + rimRadiusY,
            180f, 180f, false, rimBackOrangePaint
        )

        // 3. Ball Trajectory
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

        // 4. 3D Sphere-Shaded Basketball
        if (deploy >= 0.90f) {
            val br = 5.2f * u
            materials.configureSphere(materials.basketballPaint, ballX, ballY, br, br, -0.32f, -0.36f)
            canvas.drawCircle(ballX, ballY, br, materials.basketballPaint)

            canvas.save()
            canvas.translate(ballX, ballY)
            canvas.rotate(ballRotDeg)
            canvas.drawLine(-br * 0.92f, 0f, br * 0.92f, 0f, inkDetailPaint)
            canvas.drawLine(0f, -br * 0.92f, 0f, br * 0.92f, inkDetailPaint)
            canvas.drawArc(-br * 0.68f, -br * 0.88f, br * 0.68f, br * 0.88f, -65f, 130f, false, inkDetailPaint)
            canvas.restore()

            canvas.drawCircle(ballX, ballY, br, inkOuterPaint)
        }

        // 5. Diamond-Mesh Woven Net & Front Half of Rim (drawn IN FRONT of ball!)
        val netTopY = rimY + 1.2f * u
        val netBottomY = rimY + (15.0f - netSwish * 2.8f) * u
        val netPinch = (4.8f - netSwish * 1.8f) * u * deploy
        val flareX = netSwish * inwardDir * 3.4f * u

        val botLeft = rimCenterX - netPinch + flareX
        val botRight = rimCenterX + netPinch + flareX

        netPath.reset()
        netPath.moveTo(rimLeft, netTopY)
        netPath.lineTo(botLeft, netBottomY)
        netPath.lineTo(botRight, netBottomY)
        netPath.lineTo(rimRight, netTopY)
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

        canvas.drawArc(
            rimLeft, rimY - rimRadiusY,
            rimRight, rimY + rimRadiusY,
            0f, 180f, false, rimOrangePaint
        )
        canvas.drawOval(rimLeft, rimY - rimRadiusY, rimRight, rimY + rimRadiusY, inkDetailPaint)
    }

    /**
     * Back-layer of 3D orbiting bonk stars (stars with sin(angle) < 0 behind Ace's head).
     */
    fun drawBonkBackEffects(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        u: Float
    ) {
        inkDetailPaint.strokeWidth = (1.15f * u).coerceAtLeast(1.0f)
        orbitTrailPaint.strokeWidth = (1.05f * u).coerceAtLeast(0.90f)

        val cycle = snapshot.stateTimeSec % 32f
        if (cycle in 4.72f..15.8f) {
            val haloCenterX = snapshot.x - snapshot.facing * (11.5f * u)
            val haloCenterY = snapshot.y - 24.5f * u

            canvas.drawArc(
                haloCenterX - 12.2f * u,
                haloCenterY - 4.0f * u,
                haloCenterX + 12.2f * u,
                haloCenterY + 4.0f * u,
                180f,
                180f,
                false,
                orbitTrailPaint
            )

            for (i in 0..2) {
                val angle = snapshot.stateTimeSec * 4.8f + i * (Math.PI.toFloat() * 2f / 3f)
                val sinA = sin(angle)
                if (sinA < 0f) {
                    val sx = haloCenterX + cos(angle) * (12.2f * u)
                    val sy = haloCenterY + sinA * (4.0f * u)
                    val depthScale = (0.82f + (sinA + 1f) * 0.18f)
                    drawComicFivePointStar(canvas, sx, sy, 3.6f * u * depthScale)
                }
            }
        }
    }

    /**
     * Front-layer of 3D orbiting bonk stars (sin(angle) >= 0) & impact starburst.
     */
    fun drawBonkEffects(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        u: Float
    ) {
        inkDetailPaint.strokeWidth = (1.15f * u).coerceAtLeast(1.0f)
        burstRayPaint.strokeWidth = (2.2f * u).coerceAtLeast(1.8f)
        orbitTrailPaint.strokeWidth = (1.05f * u).coerceAtLeast(0.90f)

        val cycle = snapshot.stateTimeSec % 32f

        if (cycle in 4.50f..4.92f) {
            val bt = (cycle - 4.50f) / 0.42f
            val burstX = snapshot.x + snapshot.facing * (14.5f * u)
            val burstY = snapshot.y - 25f * u
            val rIn = 3.2f * u
            val rOut = (8.5f + bt * 11f) * u
            for (i in 0 until 7) {
                val ang = i * (Math.PI.toFloat() * 2f / 7f) + 0.25f
                canvas.drawLine(
                    burstX + cos(ang) * rIn, burstY + sin(ang) * rIn,
                    burstX + cos(ang) * rOut, burstY + sin(ang) * rOut,
                    burstRayPaint
                )
            }
        }

        if (cycle in 4.72f..15.8f) {
            val haloCenterX = snapshot.x - snapshot.facing * (11.5f * u)
            val haloCenterY = snapshot.y - 24.5f * u

            canvas.drawArc(
                haloCenterX - 12.2f * u,
                haloCenterY - 4.0f * u,
                haloCenterX + 12.2f * u,
                haloCenterY + 4.0f * u,
                0f,
                180f,
                false,
                orbitTrailPaint
            )

            for (i in 0..2) {
                val angle = snapshot.stateTimeSec * 4.8f + i * (Math.PI.toFloat() * 2f / 3f)
                val sinA = sin(angle)
                if (sinA >= 0f) {
                    val sx = haloCenterX + cos(angle) * (12.2f * u)
                    val sy = haloCenterY + sinA * (4.0f * u)
                    val depthScale = (0.98f + sinA * 0.20f)
                    drawComicFivePointStar(canvas, sx, sy, 3.6f * u * depthScale)
                }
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
        materials.configureSphere(materials.goldStarPaint, cx, cy, radius, radius, -0.25f, -0.3f)
        canvas.drawPath(starPath, materials.goldStarPaint)
        canvas.drawPath(starPath, inkDetailPaint)
    }
}
