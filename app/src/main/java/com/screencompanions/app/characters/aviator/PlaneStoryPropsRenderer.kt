package com.screencompanions.app.characters.aviator

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class PlanePartKind {
    NONE,
    FUSELAGE_FRAME,
    TAIL_ASSEMBLY,
    LANDING_GEAR,
    LOWER_WING,
    UPPER_WING,
    ENGINE_COWL,
    PROPELLER
}

/**
 * Volumetric 3D-shaded comic-book prop & incremental biplane assembly renderer for the 6-Act Plane Builder Story.
 * Reuses rig.materials for zero GC churn at 60-120 Hz.
 */
class PlaneStoryPropsRenderer(
    private val rig: AceCartoonRig
) {
    private val conePath = Path()
    private val blueprintPath = Path()
    private val fuselagePath = Path()
    private val tailPath = Path()
    private val wingPath = Path()
    private val wrenchPath = Path()
    private val hosePath = Path()
    private val cloudPath = Path()
    private val bulbPath = Path()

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

    // Desk, Chair & Shipping Crate Wood Palette
    private val deskOakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#B67B47")
    }
    private val deskOakDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#8A562B")
    }
    private val cratePinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#D9A86C")
    }
    private val crateSlatsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#BC8A4F")
    }
    private val crateBracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#475569")
    }

    // Architect Lamp, Blueprint & Tinker Palette
    private val lampTealPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#2A9D8F")
    }
    private val lampGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(54, 255, 232, 132)
    }
    private val blueprintBluePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#1D4E89")
    }
    private val blueprintLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#E0F2FE")
    }

    // Biplane Assembly, Wrench, Eureka Bulb & Fuel Nozzle Palette
    private val strutWoodPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#5C3A21")
    }
    private val cockpitLeatherPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#6B3C1F")
    }
    private val sparkGoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#FFD166")
    }
    private val bulbYellowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFE066")
    }
    private val steamWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F8FAFC")
    }
    private val scribbleRedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#D62828")
    }
    private val hoseRubberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#2B2D42")
    }
    private val fuelGreenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#2A9D8F")
    }
    private val ropeTanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#C68B59")
    }
    private val jawDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#232021")
    }

    private fun syncStrokes(u: Float) {
        rig.materials.syncStrokeWidths(u)
        inkOuterPaint.strokeWidth = (1.68f * u).coerceAtLeast(1.45f)
        inkDetailPaint.strokeWidth = (0.98f * u).coerceAtLeast(0.85f)
        blueprintLinePaint.strokeWidth = (0.95f * u).coerceAtLeast(0.85f)
        strutWoodPaint.strokeWidth = (2.05f * u).coerceAtLeast(1.65f)
        sparkGoldPaint.strokeWidth = (1.8f * u).coerceAtLeast(1.4f)
        scribbleRedPaint.strokeWidth = (1.45f * u).coerceAtLeast(1.2f)
        hoseRubberPaint.strokeWidth = (3.4f * u).coerceAtLeast(2.6f)
        ropeTanPaint.strokeWidth = (2.0f * u).coerceAtLeast(1.5f)
    }

    fun drawDraftingDeskAndStool(
        canvas: Canvas,
        deskCenterX: Float,
        stoolCenterX: Float,
        floorY: Float,
        deskSide: Int,
        lampOn: Boolean,
        plansUnrolled: Float,
        isTinkeringNow: Boolean,
        clockSec: Float,
        u: Float
    ) {
        syncStrokes(u)
        val mat = rig.materials
        val inward = -deskSide.toFloat()

        // 1. Feathered floor shadows under desk & stool
        mat.drawSoftShadow(canvas, deskCenterX, floorY + 0.4f * u, 25f * u, 3.0f * u, 0.95f)
        mat.drawSoftShadow(canvas, stoolCenterX, floorY + 0.4f * u, 11f * u, 2.5f * u, 0.90f)

        // 2. Workshop Stool
        val stoolTopY = floorY - 12.5f * u
        canvas.drawLine(stoolCenterX - 5.5f * u, stoolTopY + 2f * u, stoolCenterX - 7.2f * u, floorY, strutWoodPaint)
        canvas.drawLine(stoolCenterX + 5.5f * u, stoolTopY + 2f * u, stoolCenterX + 7.2f * u, floorY, strutWoodPaint)
        canvas.drawLine(stoolCenterX - 6.4f * u, floorY - 5.5f * u, stoolCenterX + 6.4f * u, floorY - 5.5f * u, inkDetailPaint)

        mat.configureLinear(mat.oakWoodPaint, stoolCenterX, stoolTopY - 1.5f * u, stoolCenterX, stoolTopY + 2.5f * u)
        canvas.drawRoundRect(stoolCenterX - 8.2f * u, stoolTopY - 1.5f * u, stoolCenterX + 8.2f * u, stoolTopY + 2.5f * u, 2.0f * u, 2.0f * u, mat.oakWoodPaint)
        canvas.drawRoundRect(stoolCenterX - 8.2f * u, stoolTopY - 1.5f * u, stoolCenterX + 8.2f * u, stoolTopY + 2.5f * u, 2.0f * u, 2.0f * u, inkOuterPaint)

        // 3. Wooden Drafting Desk
        val deskTopY = floorY - 24.5f * u
        val deskHalfW = 21.5f * u
        val legInset = 17.5f * u

        val pedCenterX = deskCenterX - inward * (9.5f * u)
        canvas.drawRect(pedCenterX - 8.2f * u, deskTopY + 3.0f * u, pedCenterX + 8.2f * u, floorY, deskOakPaint)
        canvas.drawRect(pedCenterX - 8.2f * u, deskTopY + 3.0f * u, pedCenterX + 8.2f * u, floorY, inkOuterPaint)

        for (dIdx in 0..1) {
            val dyTop = deskTopY + (4.8f + dIdx * 8.6f) * u
            canvas.drawRoundRect(pedCenterX - 6.4f * u, dyTop, pedCenterX + 6.4f * u, dyTop + 6.8f * u, 1.0f * u, 1.0f * u, deskOakDarkPaint)
            canvas.drawRoundRect(pedCenterX - 6.4f * u, dyTop, pedCenterX + 6.4f * u, dyTop + 6.8f * u, 1.0f * u, 1.0f * u, inkDetailPaint)
            mat.configureLinear(mat.brassPaint, pedCenterX, dyTop + 2.4f * u, pedCenterX, dyTop + 4.4f * u)
            canvas.drawCircle(pedCenterX, dyTop + 3.4f * u, 1.0f * u, mat.brassPaint)
        }

        val innerLegX = deskCenterX + inward * legInset
        canvas.drawRect(innerLegX - 2.0f * u, deskTopY + 3.0f * u, innerLegX + 2.0f * u, floorY, deskOakDarkPaint)
        canvas.drawRect(innerLegX - 2.0f * u, deskTopY + 3.0f * u, innerLegX + 2.0f * u, floorY, inkOuterPaint)

        mat.configureLinear(mat.oakWoodPaint, deskCenterX, deskTopY - 1.2f * u, deskCenterX, deskTopY + 3.2f * u)
        canvas.drawRoundRect(deskCenterX - deskHalfW, deskTopY - 1.2f * u, deskCenterX + deskHalfW, deskTopY + 3.2f * u, 1.8f * u, 1.8f * u, mat.oakWoodPaint)
        canvas.drawRoundRect(deskCenterX - deskHalfW, deskTopY - 1.2f * u, deskCenterX + deskHalfW, deskTopY + 3.2f * u, 1.8f * u, 1.8f * u, inkOuterPaint)

        // 4. Unrolling Blue Aviation Construction Blueprints
        if (plansUnrolled > 0.05f) {
            val rollW = 20.0f * u * plansUnrolled.coerceIn(0f, 1f)
            val bpCenterX = deskCenterX + inward * (3.5f * u)
            val bpLeft = bpCenterX - rollW * 0.5f
            val bpRight = bpCenterX + rollW * 0.5f
            val bpTop = deskTopY - 5.2f * u
            val bpBot = deskTopY - 0.8f * u

            blueprintPath.reset()
            blueprintPath.moveTo(bpLeft, bpBot)
            blueprintPath.lineTo(bpLeft + 1.8f * u, bpTop)
            blueprintPath.lineTo(bpRight, bpTop)
            blueprintPath.lineTo(bpRight - 1.8f * u, bpBot)
            blueprintPath.close()
            canvas.drawPath(blueprintPath, blueprintBluePaint)
            if (plansUnrolled > 0.45f) {
                canvas.drawLine(bpCenterX - 5.5f * u, bpTop + 2.2f * u, bpCenterX + 5.5f * u, bpTop + 2.2f * u, blueprintLinePaint)
                canvas.drawLine(bpCenterX - 1.5f * u, bpTop + 0.9f * u, bpCenterX - 1.5f * u, bpBot - 0.9f * u, blueprintLinePaint)
                canvas.drawCircle(bpCenterX + 3.5f * u, bpTop + 2.2f * u, 1.1f * u, blueprintLinePaint)
            }
            canvas.drawPath(blueprintPath, inkDetailPaint)
            mat.configureLinear(mat.chromePaint, bpLeft, bpBot - 2.7f * u, bpLeft, bpBot + 0.3f * u)
            canvas.drawCircle(bpLeft, bpBot - 1.2f * u, 1.5f * u, mat.chromePaint)
            canvas.drawCircle(bpLeft, bpBot - 1.2f * u, 1.5f * u, inkDetailPaint)
        }

        // 5. Mechanical Sub-Assembly Gizmo + Tinker Sparks
        val gizmoX = deskCenterX + inward * (9.5f * u)
        val gizmoY = deskTopY - 2.8f * u
        mat.configureLinear(mat.chromePaint, gizmoX, gizmoY - 2.2f * u, gizmoX, gizmoY + 1.8f * u)
        canvas.drawRoundRect(gizmoX - 3.6f * u, gizmoY - 2.2f * u, gizmoX + 3.6f * u, gizmoY + 1.8f * u, 1.2f * u, 1.2f * u, mat.chromePaint)
        canvas.drawRoundRect(gizmoX - 3.6f * u, gizmoY - 2.2f * u, gizmoX + 3.6f * u, gizmoY + 1.8f * u, 1.2f * u, 1.2f * u, inkDetailPaint)
        mat.configureSphere(mat.scarletSpherePaint, gizmoX, gizmoY - 2.6f * u, 1.8f * u, 1.8f * u)
        canvas.drawCircle(gizmoX, gizmoY - 2.6f * u, 1.8f * u, mat.scarletSpherePaint)
        canvas.drawCircle(gizmoX, gizmoY - 2.6f * u, 1.8f * u, inkDetailPaint)

        if (isTinkeringNow) {
            val pulse = (sin(clockSec * 18f) * 0.5f + 0.5f)
            for (k in 0..2) {
                val ang = -2.4f + k * 0.65f + pulse * 0.25f
                val r1 = 3.6f * u
                val r2 = (6.8f + pulse * 2.5f) * u
                canvas.drawLine(
                    gizmoX + cos(ang) * r1, gizmoY - 2.5f * u + sin(ang) * r1,
                    gizmoX + cos(ang) * r2, gizmoY - 2.5f * u + sin(ang) * r2,
                    sparkGoldPaint
                )
            }
        }

        // 6. Articulated Architect Desk Lamp + Soft Radial Golden Aura
        val lampBaseX = deskCenterX - inward * (14.5f * u)
        val lampBaseY = deskTopY - 1.2f * u
        val elbowX = lampBaseX - inward * (3.5f * u)
        val elbowY = lampBaseY - 12.5f * u
        val headX = lampBaseX + inward * (8.5f * u)
        val headY = lampBaseY - 18.5f * u

        if (lampOn) {
            mat.drawRadialGlow(canvas, headX + inward * 3f * u, headY + 6f * u, 26f * u, 24f * u, mat.lampGlowPaint, 195)
            conePath.reset()
            conePath.moveTo(headX - 3.5f * u, headY + 2.5f * u)
            conePath.lineTo(headX + 3.5f * u, headY + 2.5f * u)
            conePath.lineTo(deskCenterX + deskHalfW + 3f * u, deskTopY)
            conePath.lineTo(deskCenterX - deskHalfW + 2f * u, deskTopY)
            conePath.close()
            canvas.drawPath(conePath, lampGlowPaint)
        }

        canvas.drawRoundRect(lampBaseX - 4.2f * u, lampBaseY - 2.2f * u, lampBaseX + 4.2f * u, lampBaseY, 1.2f * u, 1.2f * u, lampTealPaint)
        canvas.drawRoundRect(lampBaseX - 4.2f * u, lampBaseY - 2.2f * u, lampBaseX + 4.2f * u, lampBaseY, 1.2f * u, 1.2f * u, inkOuterPaint)
        canvas.drawLine(lampBaseX, lampBaseY - 2.2f * u, elbowX, elbowY, inkOuterPaint)
        canvas.drawLine(elbowX, elbowY, headX, headY, inkOuterPaint)
        mat.configureLinear(mat.brassPaint, elbowX, elbowY - 1.4f * u, elbowX, elbowY + 1.4f * u)
        canvas.drawCircle(elbowX, elbowY, 1.4f * u, mat.brassPaint)
        canvas.drawCircle(elbowX, elbowY, 1.4f * u, inkDetailPaint)

        canvas.save()
        canvas.translate(headX, headY)
        canvas.rotate(inward * 28f)
        val shadePath = blueprintPath
        shadePath.reset()
        shadePath.moveTo(-4.8f * u, 3.2f * u)
        shadePath.quadTo(0f, -4.6f * u, 4.8f * u, 3.2f * u)
        shadePath.close()
        canvas.drawPath(shadePath, lampTealPaint)
        canvas.drawPath(shadePath, inkOuterPaint)
        if (lampOn) {
            canvas.drawOval(-2.2f * u, 1.8f * u, 2.2f * u, 4.2f * u, bulbYellowPaint)
        }
        canvas.restore()
    }

    fun drawPartsBox(
        canvas: Canvas,
        boxIndex: Int,
        boxCenterX: Float,
        floorY: Float,
        buildStage: Int,
        ropeAttachX: Float?,
        ropeAttachY: Float?,
        u: Float
    ) {
        syncStrokes(u)
        val mat = rig.materials

        val halfW = 13.5f * u
        val boxH = (18.5f + (boxIndex % 2) * 2.2f) * u
        val topY = floorY - boxH

        mat.drawSoftShadow(canvas, boxCenterX, floorY + 0.4f * u, halfW + 2.8f * u, 2.7f * u, 0.92f)

        // Peeking parts
        when (boxIndex) {
            0 -> {
                if (buildStage < 1) {
                    mat.configureLinear(mat.scarletCylinderPaint, boxCenterX, topY - 6.5f * u, boxCenterX, topY + 2f * u)
                    canvas.drawRoundRect(boxCenterX - 8f * u, topY - 6.5f * u, boxCenterX + 2f * u, topY + 2f * u, 2.5f * u, 2.5f * u, mat.scarletCylinderPaint)
                    canvas.drawRoundRect(boxCenterX - 8f * u, topY - 6.5f * u, boxCenterX + 2f * u, topY + 2f * u, 2.5f * u, 2.5f * u, inkOuterPaint)
                }
                if (buildStage < 2) {
                    tailPath.reset()
                    tailPath.moveTo(boxCenterX + 1f * u, topY + 1f * u)
                    tailPath.lineTo(boxCenterX + 8.5f * u, topY - 8.5f * u)
                    tailPath.lineTo(boxCenterX + 10.5f * u, topY + 1f * u)
                    tailPath.close()
                    mat.configureLinear(mat.scarletCylinderPaint, boxCenterX, topY - 8.5f * u, boxCenterX, topY + 1f * u)
                    canvas.drawPath(tailPath, mat.scarletCylinderPaint)
                    canvas.drawPath(tailPath, inkOuterPaint)
                }
            }
            1 -> {
                if (buildStage < 3) {
                    mat.configureSphere(mat.velvetBlackPaint, boxCenterX - 4.5f * u, topY - 3.5f * u, 5.0f * u, 5.0f * u)
                    canvas.drawCircle(boxCenterX - 4.5f * u, topY - 3.5f * u, 5.0f * u, mat.velvetBlackPaint)
                    canvas.drawCircle(boxCenterX - 4.5f * u, topY - 3.5f * u, 5.0f * u, inkOuterPaint)
                    mat.configureSphere(mat.scarletSpherePaint, boxCenterX - 4.5f * u, topY - 3.5f * u, 2.0f * u, 2.0f * u)
                    canvas.drawCircle(boxCenterX - 4.5f * u, topY - 3.5f * u, 2.0f * u, mat.scarletSpherePaint)
                }
                if (buildStage < 4) {
                    canvas.save()
                    canvas.translate(boxCenterX + 4.5f * u, topY - 2f * u)
                    canvas.rotate(22f)
                    mat.configureLinear(mat.scarletCylinderPaint, 0f, -8.5f * u, 0f, 4f * u)
                    canvas.drawRoundRect(-3.2f * u, -8.5f * u, 3.2f * u, 4f * u, 1.8f * u, 1.8f * u, mat.scarletCylinderPaint)
                    canvas.drawRoundRect(-3.2f * u, -8.5f * u, 3.2f * u, 4f * u, 1.8f * u, 1.8f * u, inkOuterPaint)
                    canvas.restore()
                }
            }
            2 -> {
                if (buildStage < 5) {
                    canvas.save()
                    canvas.translate(boxCenterX - 5f * u, topY - 2f * u)
                    canvas.rotate(-18f)
                    mat.configureLinear(mat.scarletCylinderPaint, 0f, -9.5f * u, 0f, 4f * u)
                    canvas.drawRoundRect(-3.5f * u, -9.5f * u, 3.5f * u, 4f * u, 2.0f * u, 2.0f * u, mat.scarletCylinderPaint)
                    canvas.drawRoundRect(-3.5f * u, -9.5f * u, 3.5f * u, 4f * u, 2.0f * u, 2.0f * u, inkOuterPaint)
                    canvas.restore()
                }
                if (buildStage < 7) {
                    canvas.save()
                    canvas.translate(boxCenterX + 5.5f * u, topY - 3.5f * u)
                    canvas.rotate(28f)
                    canvas.drawOval(-1.8f * u, -7.5f * u, 1.8f * u, 5.5f * u, deskOakDarkPaint)
                    canvas.drawOval(-1.8f * u, -7.5f * u, 1.8f * u, 5.5f * u, inkOuterPaint)
                    canvas.restore()
                }
            }
        }

        // Slatted wooden shipping crate body
        canvas.drawRoundRect(boxCenterX - halfW, topY, boxCenterX + halfW, floorY, 1.8f * u, 1.8f * u, cratePinePaint)
        canvas.drawRect(boxCenterX - halfW, topY + boxH * 0.45f, boxCenterX + halfW, topY + boxH * 0.62f, crateSlatsPaint)
        canvas.drawLine(boxCenterX - halfW + 2f * u, topY + 2f * u, boxCenterX + halfW - 2f * u, floorY - 2f * u, inkDetailPaint)
        canvas.drawLine(boxCenterX + halfW - 2f * u, topY + 2f * u, boxCenterX - halfW + 2f * u, floorY - 2f * u, inkDetailPaint)
        canvas.drawRoundRect(boxCenterX - halfW, topY, boxCenterX + halfW, floorY, 1.8f * u, 1.8f * u, inkOuterPaint)

        val bSize = 3.4f * u
        canvas.drawRect(boxCenterX - halfW, topY, boxCenterX - halfW + bSize, topY + bSize, crateBracketPaint)
        canvas.drawRect(boxCenterX + halfW - bSize, topY, boxCenterX + halfW, topY + bSize, crateBracketPaint)
        canvas.drawRect(boxCenterX - halfW, floorY - bSize, boxCenterX - halfW + bSize, floorY, crateBracketPaint)
        canvas.drawRect(boxCenterX + halfW - bSize, floorY - bSize, boxCenterX + halfW, floorY, crateBracketPaint)

        if (ropeAttachX != null && ropeAttachY != null) {
            val sideAnchorX = if (ropeAttachX < boxCenterX) boxCenterX - halfW else boxCenterX + halfW
            val sideAnchorY = floorY - boxH * 0.55f
            canvas.drawLine(sideAnchorX, sideAnchorY, ropeAttachX, ropeAttachY, inkOuterPaint)
            canvas.drawLine(sideAnchorX, sideAnchorY, ropeAttachX, ropeAttachY, ropeTanPaint)
        }
    }

    fun drawCarriedPlanePart(
        canvas: Canvas,
        part: PlanePartKind,
        cx: Float,
        cy: Float,
        facing: Int,
        u: Float
    ) {
        if (part == PlanePartKind.NONE) return
        syncStrokes(u)
        val mat = rig.materials

        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(facing.toFloat(), 1f)

        when (part) {
            PlanePartKind.FUSELAGE_FRAME -> {
                mat.configureLinear(mat.scarletCylinderPaint, 0f, -4.5f * u, 0f, 4.5f * u)
                canvas.drawRoundRect(-13f * u, -4.5f * u, 13f * u, 4.5f * u, 3.2f * u, 3.2f * u, mat.scarletCylinderPaint)
                canvas.drawRoundRect(-13f * u, -4.5f * u, 13f * u, 4.5f * u, 3.2f * u, 3.2f * u, inkOuterPaint)
            }
            PlanePartKind.TAIL_ASSEMBLY -> {
                tailPath.reset()
                tailPath.moveTo(-6f * u, 5f * u)
                tailPath.lineTo(-2f * u, -8f * u)
                tailPath.lineTo(6f * u, -6f * u)
                tailPath.lineTo(7f * u, 5f * u)
                tailPath.close()
                mat.configureLinear(mat.scarletCylinderPaint, 0f, -8f * u, 0f, 5f * u)
                canvas.drawPath(tailPath, mat.scarletCylinderPaint)
                canvas.drawPath(tailPath, inkOuterPaint)
            }
            PlanePartKind.LANDING_GEAR -> {
                canvas.drawLine(-4f * u, -6f * u, 0f, 3f * u, strutWoodPaint)
                canvas.drawLine(4f * u, -6f * u, 0f, 3f * u, strutWoodPaint)
                mat.configureSphere(mat.velvetBlackPaint, 0f, 4f * u, 5.0f * u, 5.0f * u)
                canvas.drawCircle(0f, 4f * u, 5.0f * u, mat.velvetBlackPaint)
                canvas.drawCircle(0f, 4f * u, 5.0f * u, inkOuterPaint)
                mat.configureSphere(mat.scarletSpherePaint, 0f, 4f * u, 2.0f * u, 2.0f * u)
                canvas.drawCircle(0f, 4f * u, 2.0f * u, mat.scarletSpherePaint)
            }
            PlanePartKind.LOWER_WING,
            PlanePartKind.UPPER_WING -> {
                val halfLen = if (part == PlanePartKind.UPPER_WING) 15.5f * u else 12.5f * u
                mat.configureLinear(mat.scarletCylinderPaint, 0f, -3.0f * u, 0f, 3.0f * u)
                canvas.drawRoundRect(-halfLen, -3.0f * u, halfLen, 3.0f * u, 2.2f * u, 2.2f * u, mat.scarletCylinderPaint)
                canvas.drawRoundRect(-halfLen, -3.0f * u, halfLen, 3.0f * u, 2.2f * u, 2.2f * u, inkOuterPaint)
            }
            PlanePartKind.ENGINE_COWL -> {
                mat.configureLinear(mat.scarletCylinderPaint, 0f, -7.2f * u, 0f, 7.2f * u)
                canvas.drawRoundRect(-5.0f * u, -7.2f * u, 5.0f * u, 7.2f * u, 3.2f * u, 3.2f * u, mat.scarletCylinderPaint)
                canvas.drawRoundRect(-5.0f * u, -7.2f * u, 5.0f * u, 7.2f * u, 3.2f * u, 3.2f * u, inkOuterPaint)
            }
            PlanePartKind.PROPELLER -> {
                canvas.drawOval(-2.2f * u, -12.5f * u, 2.2f * u, 12.5f * u, deskOakDarkPaint)
                canvas.drawOval(-2.2f * u, -12.5f * u, 2.2f * u, 12.5f * u, inkOuterPaint)
                mat.configureLinear(mat.chromePaint, 0f, -2.5f * u, 0f, 2.5f * u)
                canvas.drawCircle(0f, 0f, 2.5f * u, mat.chromePaint)
                canvas.drawCircle(0f, 0f, 2.5f * u, inkDetailPaint)
            }
            PlanePartKind.NONE -> Unit
        }
        canvas.restore()
    }

    fun drawAssemblingBiplane(
        canvas: Canvas,
        planeCenterX: Float,
        floorY: Float,
        planeDir: Int,
        buildStage: Int,
        isStrutJammed: Boolean,
        propAngleDeg: Float,
        propSpinBlur: Boolean,
        pilotSeatedInCockpit: Boolean,
        fuelCapOpen: Boolean,
        pitchDeg: Float,
        u: Float
    ) {
        if (buildStage <= 0) return
        syncStrokes(u)
        val mat = rig.materials
        val planeBodyCenterY = floorY - 26.0f * u

        mat.drawSoftShadow(canvas, planeCenterX, floorY + 0.5f * u, 38f * u, 3.4f * u, 1.0f)

        canvas.save()
        canvas.translate(planeCenterX, planeBodyCenterY)
        canvas.scale(planeDir.toFloat(), 1f)
        if (pitchDeg != 0f) {
            canvas.rotate(pitchDeg)
        }

        if (buildStage < 3) {
            for (shX in listOf(-20f * u, 11f * u)) {
                canvas.drawLine(shX, 7.5f * u, shX - 4.8f * u, 26.0f * u, strutWoodPaint)
                canvas.drawLine(shX, 7.5f * u, shX + 4.8f * u, 26.0f * u, strutWoodPaint)
                mat.configureLinear(mat.oakWoodPaint, shX, 5.8f * u, shX, 8.5f * u)
                canvas.drawRoundRect(shX - 5.5f * u, 5.8f * u, shX + 5.5f * u, 8.5f * u, 1.2f * u, 1.2f * u, mat.oakWoodPaint)
                canvas.drawRoundRect(shX - 5.5f * u, 5.8f * u, shX + 5.5f * u, 8.5f * u, 1.2f * u, 1.2f * u, inkDetailPaint)
            }
        } else {
            canvas.drawLine(-36f * u, 3.2f * u, -41.5f * u, 11.5f * u, strutWoodPaint)
            canvas.drawLine(6f * u, 6.5f * u, 12.5f * u, 19.5f * u, strutWoodPaint)
            mat.configureSphere(mat.velvetBlackPaint, 12.8f * u, 20.8f * u, 4.8f * u, 4.8f * u)
            canvas.drawCircle(12.8f * u, 20.8f * u, 4.8f * u, mat.velvetBlackPaint)
            canvas.drawCircle(12.8f * u, 20.8f * u, 4.8f * u, inkOuterPaint)
        }

        if (buildStage >= 2) {
            tailPath.reset()
            tailPath.moveTo(-34f * u, -2.2f * u)
            tailPath.cubicTo(-39f * u, -9f * u, -44.5f * u, -15.8f * u, -41.5f * u, -16.8f * u)
            tailPath.cubicTo(-36.5f * u, -18.2f * u, -30.5f * u, -12.5f * u, -26.5f * u, -2.5f * u)
            tailPath.close()
            mat.configureLinear(mat.scarletCylinderPaint, -35f * u, -18f * u, -35f * u, -2f * u)
            canvas.drawPath(tailPath, mat.scarletCylinderPaint)
            canvas.drawLine(-36.8f * u, -15.6f * u, -35.8f * u, -1.8f * u, inkDetailPaint)
            canvas.drawPath(tailPath, inkOuterPaint)
        }

        val noseEndX = if (buildStage >= 6) 31.0f * u else 21.8f * u
        fuselagePath.reset()
        fuselagePath.moveTo(-40.2f * u, -2.0f * u)
        fuselagePath.cubicTo(-22f * u, -5.8f * u, 3f * u, -9.5f * u, noseEndX, -9.2f * u)
        fuselagePath.lineTo(noseEndX, 9.2f * u)
        fuselagePath.cubicTo(2f * u, 9.5f * u, -22f * u, 6.2f * u, -39.5f * u, 3.4f * u)
        fuselagePath.close()

        mat.configureLinear(mat.scarletCylinderPaint, 0f, -9.5f * u, 0f, 9.5f * u)
        canvas.drawPath(fuselagePath, mat.scarletCylinderPaint)
        canvas.drawLine(-32f * u, -2.6f * u, noseEndX - 4f * u, -7.2f * u, mat.scarletSpecularPaint)

        if (buildStage < 6) {
            mat.configureLinear(mat.chromePaint, 20.6f * u, -8.8f * u, 20.6f * u, 8.8f * u)
            canvas.drawRect(19.2f * u, -8.8f * u, 22.0f * u, 8.8f * u, mat.chromePaint)
            canvas.drawRect(19.2f * u, -8.8f * u, 22.0f * u, 8.8f * u, inkDetailPaint)
            canvas.drawLine(22.0f * u, -5.5f * u, 26.8f * u, -2.5f * u, inkOuterPaint)
            canvas.drawLine(22.0f * u, 5.5f * u, 26.8f * u, 2.5f * u, inkOuterPaint)
        }
        canvas.drawLine(-15f * u, -5.0f * u, -15f * u, 6.6f * u, inkDetailPaint)
        canvas.drawLine(9.5f * u, -8.6f * u, 9.5f * u, 8.6f * u, inkDetailPaint)
        canvas.drawPath(fuselagePath, inkOuterPaint)

        if (buildStage >= 2) {
            mat.configureLinear(mat.scarletCylinderPaint, -34f * u, -1.2f * u, -34f * u, 2.4f * u)
            canvas.drawRoundRect(-41.5f * u, -1.2f * u, -27.5f * u, 2.4f * u, 1.8f * u, 1.8f * u, mat.scarletCylinderPaint)
            canvas.drawRoundRect(-41.5f * u, -1.2f * u, -27.5f * u, 2.4f * u, 1.8f * u, 1.8f * u, inkOuterPaint)
        }

        if (fuelCapOpen) {
            mat.configureLinear(mat.chromePaint, 13.3f * u, -12.0f * u, 13.3f * u, -9.0f * u)
            canvas.drawRect(11.5f * u, -12.0f * u, 15.2f * u, -9.0f * u, mat.chromePaint)
            canvas.drawRect(11.5f * u, -12.0f * u, 15.2f * u, -9.0f * u, inkDetailPaint)
        }

        if (buildStage >= 6) {
            mat.configureLinear(mat.scarletCylinderPaint, 26f * u, -9.4f * u, 26f * u, 9.4f * u)
            canvas.drawRoundRect(21.8f * u, -9.4f * u, 31.8f * u, 9.4f * u, 4.4f * u, 4.4f * u, mat.scarletCylinderPaint)
            canvas.drawRoundRect(21.8f * u, -9.4f * u, 31.8f * u, 9.4f * u, 4.4f * u, 4.4f * u, inkOuterPaint)
            for (slot in -2..2) {
                val ly = slot * 2.8f * u
                canvas.drawLine(24.5f * u, ly, 29.2f * u, ly, inkDetailPaint)
            }
        }

        if (pilotSeatedInCockpit) {
            canvas.save()
            canvas.translate(-2.2f * u, -6.5f * u)
            canvas.scale(0.84f, 0.84f)
            rig.drawVehicleBustAce(
                canvas = canvas,
                u = u,
                expression = AceExpression.PROUD_PILOT,
                earSwingDeg = if (propSpinBlur) 56f else 14f,
                isWaving = false,
                waveAngleDeg = 0f,
                hasSteeringArm = false
            )
            canvas.restore()
        }

        canvas.drawRoundRect(-9.8f * u, -10.6f * u, 4.2f * u, -6.8f * u, 2.2f * u, 2.2f * u, cockpitLeatherPaint)
        canvas.drawRoundRect(-9.8f * u, -10.6f * u, 4.2f * u, -6.8f * u, 2.2f * u, 2.2f * u, inkOuterPaint)
        canvas.drawLine(4.0f * u, -9.2f * u, 7.2f * u, -13.8f * u, inkOuterPaint)

        if (buildStage >= 3) {
            canvas.drawLine(3.5f * u, 7.8f * u, 7.5f * u, 20.0f * u, strutWoodPaint)
            canvas.drawLine(-5.0f * u, 7.5f * u, 7.5f * u, 20.0f * u, strutWoodPaint)
            mat.configureSphere(mat.velvetBlackPaint, 7.5f * u, 20.8f * u, 5.5f * u, 5.5f * u)
            canvas.drawCircle(7.5f * u, 20.8f * u, 5.5f * u, mat.velvetBlackPaint)
            canvas.drawCircle(7.5f * u, 20.8f * u, 5.5f * u, inkOuterPaint)
            mat.configureSphere(mat.scarletSpherePaint, 7.5f * u, 20.8f * u, 2.5f * u, 2.5f * u)
            canvas.drawCircle(7.5f * u, 20.8f * u, 2.5f * u, mat.scarletSpherePaint)
            mat.configureLinear(mat.chromePaint, 7.5f * u, 19.9f * u, 7.5f * u, 21.7f * u)
            canvas.drawCircle(7.5f * u, 20.8f * u, 0.9f * u, mat.chromePaint)
        }

        if (buildStage >= 4) {
            wingPath.reset()
            wingPath.moveTo(-12.5f * u, 4.2f * u)
            wingPath.lineTo(19.5f * u, 3.4f * u)
            wingPath.quadTo(22.5f * u, 6.2f * u, 18.5f * u, 9.8f * u)
            wingPath.lineTo(-13.5f * u, 9.6f * u)
            wingPath.quadTo(-15.5f * u, 7.0f * u, -12.5f * u, 4.2f * u)
            wingPath.close()
            mat.configureLinear(mat.scarletCylinderPaint, 3f * u, 3.4f * u, 3f * u, 9.8f * u)
            canvas.drawPath(wingPath, mat.scarletCylinderPaint)
            canvas.drawPath(wingPath, inkOuterPaint)

            if (buildStage == 4 && isStrutJammed) {
                canvas.drawLine(-6.5f * u, 4.2f * u, -12.5f * u, -14.5f * u, strutWoodPaint)
                canvas.drawLine(12.5f * u, 4.2f * u, 19.8f * u, -11.2f * u, strutWoodPaint)
            }
        }

        if (buildStage >= 5) {
            canvas.drawLine(-7.5f * u, -18.5f * u, 12.5f * u, 4.2f * u, inkDetailPaint)
            canvas.drawLine(13.5f * u, -19.2f * u, -6.5f * u, 4.2f * u, inkDetailPaint)
            canvas.drawLine(-7.5f * u, -18.5f * u, -6.5f * u, 4.5f * u, strutWoodPaint)
            canvas.drawLine(13.5f * u, -19.2f * u, 12.5f * u, 4.2f * u, strutWoodPaint)

            wingPath.reset()
            wingPath.moveTo(-16.5f * u, -21.5f * u)
            wingPath.cubicTo(-2f * u, -24.8f * u, 12f * u, -25.6f * u, 24.5f * u, -23.8f * u)
            wingPath.quadTo(27.5f * u, -20.5f * u, 22.8f * u, -17.5f * u)
            wingPath.cubicTo(10f * u, -18.8f * u, -3f * u, -18.0f * u, -15.5f * u, -16.2f * u)
            wingPath.quadTo(-19.0f * u, -18.8f * u, -16.5f * u, -21.5f * u)
            wingPath.close()
            mat.configureLinear(mat.scarletCylinderPaint, 4f * u, -25.6f * u, 4f * u, -16.2f * u)
            canvas.drawPath(wingPath, mat.scarletCylinderPaint)
            canvas.drawLine(-13f * u, -20.8f * u, 22f * u, -23.0f * u, mat.scarletSpecularPaint)
            canvas.drawPath(wingPath, inkOuterPaint)
        }

        if (buildStage >= 7) {
            val propCx = 33.2f * u
            if (propSpinBlur) {
                val span = cos(Math.toRadians(propAngleDeg.toDouble())).toFloat() * 16.5f * u
                mat.drawRadialGlow(canvas, propCx, 0f, 5.2f * u, 18.2f * u, mat.propDiscPaint, 200)
                canvas.drawLine(propCx, -span, propCx, span, strutWoodPaint)
            } else {
                val bladeHalf = cos(Math.toRadians(propAngleDeg.toDouble())).toFloat() * 16.0f * u
                canvas.drawOval(
                    propCx - 2.0f * u, -absVal(bladeHalf).coerceAtLeast(3.5f * u),
                    propCx + 2.0f * u, absVal(bladeHalf).coerceAtLeast(3.5f * u),
                    deskOakDarkPaint
                )
                canvas.drawOval(
                    propCx - 2.0f * u, -absVal(bladeHalf).coerceAtLeast(3.5f * u),
                    propCx + 2.0f * u, absVal(bladeHalf).coerceAtLeast(3.5f * u),
                    inkOuterPaint
                )
            }
            mat.configureLinear(mat.chromePaint, propCx - 0.6f * u, -2.6f * u, propCx - 0.6f * u, 2.6f * u)
            canvas.drawCircle(propCx - 0.6f * u, 0f, 2.6f * u, mat.chromePaint)
            canvas.drawCircle(propCx - 0.6f * u, 0f, 2.6f * u, inkOuterPaint)
        }

        canvas.restore()
    }

    private fun absVal(v: Float): Float = if (v < 0f) -v else v

    fun drawWrench(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        rotationDeg: Float,
        u: Float
    ) {
        syncStrokes(u)
        val mat = rig.materials
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(rotationDeg)

        mat.configureLinear(mat.chromePaint, 0f, -2.5f * u, 0f, 2.5f * u)
        canvas.drawRoundRect(-7.2f * u, -1.6f * u, 7.2f * u, 1.6f * u, 1.0f * u, 1.0f * u, mat.chromePaint)
        canvas.drawRoundRect(-7.2f * u, -1.6f * u, 7.2f * u, 1.6f * u, 1.0f * u, 1.0f * u, inkOuterPaint)

        wrenchPath.reset()
        wrenchPath.addCircle(-8.0f * u, 0f, 3.2f * u, Path.Direction.CW)
        wrenchPath.addCircle(8.0f * u, 0f, 3.0f * u, Path.Direction.CW)
        canvas.drawPath(wrenchPath, mat.chromePaint)
        canvas.drawPath(wrenchPath, inkOuterPaint)

        canvas.drawRect(-11.4f * u, -1.3f * u, -7.8f * u, 1.3f * u, jawDarkPaint)
        canvas.drawRect(7.8f * u, -1.2f * u, 11.2f * u, 1.2f * u, jawDarkPaint)

        canvas.restore()
    }

    fun drawImpactStarburst(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        progress: Float,
        u: Float
    ) {
        if (progress !in 0f..1f) return
        syncStrokes(u)
        val rIn = 2.8f * u
        val rOut = (7.5f + progress * 10.5f) * u
        for (i in 0 until 7) {
            val ang = i * (Math.PI.toFloat() * 2f / 7f) + 0.2f
            canvas.drawLine(
                cx + cos(ang) * rIn, cy + sin(ang) * rIn,
                cx + cos(ang) * rOut, cy + sin(ang) * rOut,
                sparkGoldPaint
            )
        }
    }

    fun drawFrustrationCloud(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        clockSec: Float,
        u: Float
    ) {
        syncStrokes(u)
        val jitterX = sin(clockSec * 28f) * 1.4f * u
        val jitterY = cos(clockSec * 24f) * 1.0f * u

        canvas.drawCircle(cx - 5.5f * u + jitterX, cy + jitterY, 4.8f * u, steamWhitePaint)
        canvas.drawCircle(cx + 5.5f * u - jitterX, cy + jitterY, 4.8f * u, steamWhitePaint)
        canvas.drawCircle(cx, cy - 2.6f * u, 6.0f * u, steamWhitePaint)

        cloudPath.reset()
        for (i in 0..10) {
            val a = i * 1.35f + clockSec * 10f
            val rx = (2.0f + (i % 3) * 1.8f) * u
            val ry = (1.6f + (i % 2) * 1.5f) * u
            val px = cx + cos(a) * rx
            val py = cy - 1.2f * u + sin(a) * ry
            if (i == 0) cloudPath.moveTo(px, py) else cloudPath.lineTo(px, py)
        }
        canvas.drawPath(cloudPath, scribbleRedPaint)
    }

    fun drawEurekaBulb(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        popScale: Float,
        clockSec: Float,
        u: Float
    ) {
        if (popScale <= 0.05f) return
        syncStrokes(u)
        val mat = rig.materials

        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(popScale, popScale)

        val rayPulse = 1.0f + sin(clockSec * 12f) * 0.14f
        mat.drawRadialGlow(canvas, 0f, -3.0f * u, 16.5f * u * rayPulse, 16.5f * u * rayPulse, mat.lampGlowPaint, 220)

        for (i in 0 until 8) {
            val ang = i * (Math.PI.toFloat() * 0.25f)
            val r1 = 8.5f * u
            val r2 = 13.5f * u * rayPulse
            canvas.drawLine(cos(ang) * r1, -2.5f * u + sin(ang) * r1, cos(ang) * r2, -2.5f * u + sin(ang) * r2, sparkGoldPaint)
        }

        bulbPath.reset()
        bulbPath.moveTo(-3.2f * u, 3.2f * u)
        bulbPath.cubicTo(-3.8f * u, 0.5f * u, -6.8f * u, -1.5f * u, -6.8f * u, -5.2f * u)
        bulbPath.cubicTo(-6.8f * u, -9.4f * u, -3.6f * u, -12.0f * u, 0f, -12.0f * u)
        bulbPath.cubicTo(3.6f * u, -12.0f * u, 6.8f * u, -9.4f * u, 6.8f * u, -5.2f * u)
        bulbPath.cubicTo(6.8f * u, -1.5f * u, 3.8f * u, 0.5f * u, 3.2f * u, 3.2f * u)
        bulbPath.close()
        canvas.drawPath(bulbPath, bulbYellowPaint)
        canvas.drawPath(bulbPath, inkOuterPaint)

        canvas.drawLine(-1.8f * u, 1.5f * u, -1.0f * u, -5.2f * u, inkDetailPaint)
        canvas.drawLine(-1.0f * u, -5.2f * u, 0f, -3.5f * u, inkDetailPaint)
        canvas.drawLine(0f, -3.5f * u, 1.0f * u, -5.2f * u, inkDetailPaint)
        canvas.drawLine(1.0f * u, -5.2f * u, 1.8f * u, 1.5f * u, inkDetailPaint)
        canvas.drawCircle(-2.8f * u, -7.8f * u, 1.3f * u, mat.glintDotPaint)

        mat.configureLinear(mat.chromePaint, 0f, 3.2f * u, 0f, 6.8f * u)
        canvas.drawRoundRect(-3.0f * u, 3.2f * u, 3.0f * u, 6.8f * u, 1.0f * u, 1.0f * u, mat.chromePaint)
        canvas.drawRoundRect(-3.0f * u, 3.2f * u, 3.0f * u, 6.8f * u, 1.0f * u, 1.0f * u, inkOuterPaint)

        canvas.restore()
    }

    fun drawFuelHoseAndNozzle(
        canvas: Canvas,
        screenEdgeX: Float,
        floorY: Float,
        nozzleX: Float,
        nozzleY: Float,
        nozzleDir: Int,
        fuelFillRatio: Float?,
        u: Float
    ) {
        syncStrokes(u)
        val mat = rig.materials

        val midX = (screenEdgeX + nozzleX) * 0.5f
        val sagY = min(floorY - 1.5f * u, max(nozzleY + 18f * u, floorY - 3.5f * u))
        hosePath.reset()
        hosePath.moveTo(screenEdgeX, floorY - 6.0f * u)
        hosePath.quadTo(midX, sagY, nozzleX - nozzleDir * (5.5f * u), nozzleY + 2.0f * u)
        canvas.drawPath(hosePath, hoseRubberPaint)

        canvas.save()
        canvas.translate(nozzleX, nozzleY)
        canvas.scale(nozzleDir.toFloat(), 1f)
        mat.configureLinear(mat.scarletCylinderPaint, 0f, -2.5f * u, 0f, 3.2f * u)
        canvas.drawRoundRect(-6.2f * u, -2.5f * u, 2.5f * u, 3.2f * u, 1.5f * u, 1.5f * u, mat.scarletCylinderPaint)
        canvas.drawRoundRect(-6.2f * u, -2.5f * u, 2.5f * u, 3.2f * u, 1.5f * u, 1.5f * u, inkOuterPaint)
        canvas.drawLine(2.5f * u, -0.8f * u, 8.2f * u, 3.5f * u, inkOuterPaint)
        canvas.restore()

        if (fuelFillRatio != null) {
            val clamped = fuelFillRatio.coerceIn(0f, 1f)
            val gx = nozzleX
            val gy = nozzleY - 18.0f * u
            val halfW = 13.0f * u
            canvas.drawRoundRect(gx - halfW, gy - 3.6f * u, gx + halfW, gy + 3.6f * u, 2.2f * u, 2.2f * u, steamWhitePaint)
            canvas.drawRoundRect(
                gx - halfW + 1.4f * u, gy - 2.2f * u,
                gx - halfW + 1.4f * u + (halfW * 2f - 2.8f * u) * clamped, gy + 2.2f * u,
                1.4f * u, 1.4f * u, fuelGreenPaint
            )
            canvas.drawRoundRect(gx - halfW, gy - 3.6f * u, gx + halfW, gy + 3.6f * u, 2.2f * u, 2.2f * u, inkOuterPaint)
        }
    }
}
