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
 * Hand-inked comic-book prop & incremental biplane assembly renderer for the 6-Act Plane Builder Story.
 * Pre-allocates all Paint and Path objects for zero GC churn at 60–120 Hz.
 */
class PlaneStoryPropsRenderer(
    private val rig: AceCartoonRig
) {
    private val conePath = Path()
    private val shadePath = Path()
    private val blueprintPath = Path()
    private val fuselagePath = Path()
    private val bellyPath = Path()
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
        color = Color.argb(60, 15, 23, 42)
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
    private val deskOakTopPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#D49B66")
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
    private val lampBrassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E9C46A")
    }
    private val lampGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(64, 255, 232, 132)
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

    // Biplane Assembly, Chrome Wrench, Eureka Bulb & Fuel Nozzle Palette
    private val scarletPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#D62828")
    }
    private val crimsonShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#9B191D")
    }
    private val scarletHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#F25C5C")
    }
    private val strutWoodPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#5C3A21")
    }
    private val chromePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#CBD5E1")
    }
    private val chromeHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#F8FAFC")
    }
    private val tireDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#221F20")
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
    private val bulbHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(85, 255, 230, 102)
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
    private val propBlurPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(72, 241, 245, 249)
    }

    private fun syncStrokes(u: Float) {
        inkOuterPaint.strokeWidth = (1.75f * u).coerceAtLeast(1.5f)
        inkDetailPaint.strokeWidth = (1.0f * u).coerceAtLeast(0.9f)
        blueprintLinePaint.strokeWidth = (0.95f * u).coerceAtLeast(0.85f)
        strutWoodPaint.strokeWidth = (2.1f * u).coerceAtLeast(1.7f)
        sparkGoldPaint.strokeWidth = (1.8f * u).coerceAtLeast(1.4f)
        scribbleRedPaint.strokeWidth = (1.45f * u).coerceAtLeast(1.2f)
        hoseRubberPaint.strokeWidth = (3.4f * u).coerceAtLeast(2.6f)
        ropeTanPaint.strokeWidth = (2.0f * u).coerceAtLeast(1.5f)
        chromeHighlightPaint.strokeWidth = (1.1f * u).coerceAtLeast(1.0f)
    }

    /**
     * Draws the wooden drafting desk, workshop stool, articulated architect lamp (+ warm light cone),
     * unrolled blue construction plans, and sub-assembly tinkering gizmo.
     * deskSide: -1 = left side of screen, +1 = right side of screen.
     */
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

        val inward = -deskSide.toFloat() // +1 if desk is on left, -1 if desk is on right

        // 1. Floor shadows under desk & stool
        canvas.drawOval(
            deskCenterX - 24f * u,
            floorY - 2.6f * u,
            deskCenterX + 24f * u,
            floorY + 2.4f * u,
            shadowPaint
        )
        canvas.drawOval(
            stoolCenterX - 10f * u,
            floorY - 2.2f * u,
            stoolCenterX + 10f * u,
            floorY + 2.0f * u,
            shadowPaint
        )

        // 2. Workshop Stool (turned wooden legs, rung & cushioned oak top)
        val stoolTopY = floorY - 12.5f * u
        canvas.drawLine(stoolCenterX - 5.5f * u, stoolTopY + 2f * u, stoolCenterX - 7.2f * u, floorY, strutWoodPaint)
        canvas.drawLine(stoolCenterX + 5.5f * u, stoolTopY + 2f * u, stoolCenterX + 7.2f * u, floorY, strutWoodPaint)
        canvas.drawLine(stoolCenterX - 6.4f * u, floorY - 5.5f * u, stoolCenterX + 6.4f * u, floorY - 5.5f * u, inkDetailPaint)
        canvas.drawRoundRect(
            stoolCenterX - 8.2f * u,
            stoolTopY - 1.5f * u,
            stoolCenterX + 8.2f * u,
            stoolTopY + 2.5f * u,
            2.0f * u,
            2.0f * u,
            deskOakTopPaint
        )
        canvas.drawRoundRect(
            stoolCenterX - 8.2f * u,
            stoolTopY - 1.5f * u,
            stoolCenterX + 8.2f * u,
            stoolTopY + 2.5f * u,
            2.0f * u,
            2.0f * u,
            inkOuterPaint
        )

        // 3. Wooden Drafting Desk (pedestal drawers + thick beveled oak tabletop)
        val deskTopY = floorY - 24.5f * u
        val deskHalfW = 21.5f * u
        val legInset = 17.5f * u

        // Inner leg & outer drawer pedestal
        val pedCenterX = deskCenterX - inward * (9.5f * u)
        canvas.drawRect(
            pedCenterX - 8.2f * u,
            deskTopY + 3.0f * u,
            pedCenterX + 8.2f * u,
            floorY,
            deskOakPaint
        )
        canvas.drawRect(
            pedCenterX - 8.2f * u,
            deskTopY + 3.0f * u,
            pedCenterX + 8.2f * u,
            floorY,
            inkOuterPaint
        )
        // Two drawers with brass pulls
        for (dIdx in 0..1) {
            val dyTop = deskTopY + (4.8f + dIdx * 8.6f) * u
            canvas.drawRoundRect(
                pedCenterX - 6.4f * u,
                dyTop,
                pedCenterX + 6.4f * u,
                dyTop + 6.8f * u,
                1.0f * u,
                1.0f * u,
                deskOakDarkPaint
            )
            canvas.drawRoundRect(
                pedCenterX - 6.4f * u,
                dyTop,
                pedCenterX + 6.4f * u,
                dyTop + 6.8f * u,
                1.0f * u,
                1.0f * u,
                inkDetailPaint
            )
            canvas.drawCircle(pedCenterX, dyTop + 3.4f * u, 1.0f * u, lampBrassPaint)
        }

        // Front knee-space leg facing Ace
        val innerLegX = deskCenterX + inward * legInset
        canvas.drawRect(innerLegX - 2.0f * u, deskTopY + 3.0f * u, innerLegX + 2.0f * u, floorY, deskOakDarkPaint)
        canvas.drawRect(innerLegX - 2.0f * u, deskTopY + 3.0f * u, innerLegX + 2.0f * u, floorY, inkOuterPaint)

        // Thick oak tabletop
        canvas.drawRoundRect(
            deskCenterX - deskHalfW,
            deskTopY - 1.2f * u,
            deskCenterX + deskHalfW,
            deskTopY + 3.2f * u,
            1.8f * u,
            1.8f * u,
            deskOakTopPaint
        )
        canvas.drawRoundRect(
            deskCenterX - deskHalfW,
            deskTopY - 1.2f * u,
            deskCenterX + deskHalfW,
            deskTopY + 3.2f * u,
            1.8f * u,
            1.8f * u,
            inkOuterPaint
        )

        // 4. Unrolling Blue Aviation Construction Blueprints on Desktop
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
                // Tiny white biplane schematic lines on the blueprint!
                canvas.drawLine(bpCenterX - 5.5f * u, bpTop + 2.2f * u, bpCenterX + 5.5f * u, bpTop + 2.2f * u, blueprintLinePaint)
                canvas.drawLine(bpCenterX - 1.5f * u, bpTop + 0.9f * u, bpCenterX - 1.5f * u, bpBot - 0.9f * u, blueprintLinePaint)
                canvas.drawCircle(bpCenterX + 3.5f * u, bpTop + 2.2f * u, 1.1f * u, blueprintLinePaint)
            }
            canvas.drawPath(blueprintPath, inkDetailPaint)
            // Rolled paper scroll curl at outer edge
            canvas.drawCircle(bpLeft, bpBot - 1.2f * u, 1.5f * u, chromeHighlightPaint)
            canvas.drawCircle(bpLeft, bpBot - 1.2f * u, 1.5f * u, inkDetailPaint)
        }

        // 5. Mechanical Sub-Assembly Gizmo + Tinker Sparks on Desktop
        val gizmoX = deskCenterX + inward * (9.5f * u)
        val gizmoY = deskTopY - 2.8f * u
        canvas.drawRoundRect(gizmoX - 3.6f * u, gizmoY - 2.2f * u, gizmoX + 3.6f * u, gizmoY + 1.8f * u, 1.2f * u, 1.2f * u, chromePaint)
        canvas.drawRoundRect(gizmoX - 3.6f * u, gizmoY - 2.2f * u, gizmoX + 3.6f * u, gizmoY + 1.8f * u, 1.2f * u, 1.2f * u, inkDetailPaint)
        canvas.drawCircle(gizmoX, gizmoY - 2.6f * u, 1.8f * u, scarletPaint)
        canvas.drawCircle(gizmoX, gizmoY - 2.6f * u, 1.8f * u, inkDetailPaint)

        if (isTinkeringNow) {
            val pulse = (sin(clockSec * 18f) * 0.5f + 0.5f)
            for (k in 0..2) {
                val ang = -2.4f + k * 0.65f + pulse * 0.25f
                val r1 = 3.6f * u
                val r2 = (6.8f + pulse * 2.5f) * u
                canvas.drawLine(
                    gizmoX + cos(ang) * r1,
                    gizmoY - 2.5f * u + sin(ang) * r1,
                    gizmoX + cos(ang) * r2,
                    gizmoY - 2.5f * u + sin(ang) * r2,
                    sparkGoldPaint
                )
            }
        }

        // 6. Articulated Architect Desk Lamp + Warm Light Cone
        val lampBaseX = deskCenterX - inward * (14.5f * u)
        val lampBaseY = deskTopY - 1.2f * u
        val elbowX = lampBaseX - inward * (3.5f * u)
        val elbowY = lampBaseY - 12.5f * u
        val headX = lampBaseX + inward * (8.5f * u)
        val headY = lampBaseY - 18.5f * u

        if (lampOn) {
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
        canvas.drawCircle(elbowX, elbowY, 1.4f * u, lampBrassPaint)
        canvas.drawCircle(elbowX, elbowY, 1.4f * u, inkDetailPaint)

        // Teal dome lamp shade aimed toward the blueprints
        canvas.save()
        canvas.translate(headX, headY)
        canvas.rotate(inward * 28f)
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

    /**
     * Draws one of the 3 wooden parts boxes/crates (boxIndex = 0, 1, 2), with plane parts peeking
     * out of the open crate top depending on how many parts have been pulled so far (`buildStage`),
     * plus an optional tow rope when Ace is actively dragging that box on screen!
     */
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

        val halfW = 13.5f * u
        val boxH = (18.5f + (boxIndex % 2) * 2.2f) * u
        val topY = floorY - boxH

        // Ground shadow
        canvas.drawOval(
            boxCenterX - halfW - 2f * u,
            floorY - 2.4f * u,
            boxCenterX + halfW + 2f * u,
            floorY + 2.2f * u,
            shadowPaint
        )

        // Plane parts peeking out of the open top BEFORE Ace extracts them!
        when (boxIndex) {
            0 -> {
                if (buildStage < 1) {
                    // Red fuselage nose frame peeking out
                    canvas.drawRoundRect(boxCenterX - 8f * u, topY - 6.5f * u, boxCenterX + 2f * u, topY + 2f * u, 2.5f * u, 2.5f * u, scarletPaint)
                    canvas.drawRoundRect(boxCenterX - 8f * u, topY - 6.5f * u, boxCenterX + 2f * u, topY + 2f * u, 2.5f * u, 2.5f * u, inkOuterPaint)
                }
                if (buildStage < 2) {
                    // Crimson tail fin peeking out
                    tailPath.reset()
                    tailPath.moveTo(boxCenterX + 1f * u, topY + 1f * u)
                    tailPath.lineTo(boxCenterX + 8.5f * u, topY - 8.5f * u)
                    tailPath.lineTo(boxCenterX + 10.5f * u, topY + 1f * u)
                    tailPath.close()
                    canvas.drawPath(tailPath, crimsonShadePaint)
                    canvas.drawPath(tailPath, inkOuterPaint)
                }
            }
            1 -> {
                if (buildStage < 3) {
                    // Spoked wheel peeking out
                    canvas.drawCircle(boxCenterX - 4.5f * u, topY - 3.5f * u, 5.0f * u, tireDarkPaint)
                    canvas.drawCircle(boxCenterX - 4.5f * u, topY - 3.5f * u, 5.0f * u, inkOuterPaint)
                    canvas.drawCircle(boxCenterX - 4.5f * u, topY - 3.5f * u, 2.0f * u, scarletPaint)
                }
                if (buildStage < 4) {
                    // Lower red wing panel sticking up at an angle
                    canvas.save()
                    canvas.translate(boxCenterX + 4.5f * u, topY - 2f * u)
                    canvas.rotate(22f)
                    canvas.drawRoundRect(-3.2f * u, -8.5f * u, 3.2f * u, 4f * u, 1.8f * u, 1.8f * u, scarletPaint)
                    canvas.drawRoundRect(-3.2f * u, -8.5f * u, 3.2f * u, 4f * u, 1.8f * u, 1.8f * u, inkOuterPaint)
                    canvas.restore()
                }
            }
            2 -> {
                if (buildStage < 5) {
                    // Swept upper wing tip peeking out
                    canvas.save()
                    canvas.translate(boxCenterX - 5f * u, topY - 2f * u)
                    canvas.rotate(-18f)
                    canvas.drawRoundRect(-3.5f * u, -9.5f * u, 3.5f * u, 4f * u, 2.0f * u, 2.0f * u, scarletPaint)
                    canvas.drawRoundRect(-3.5f * u, -9.5f * u, 3.5f * u, 4f * u, 2.0f * u, 2.0f * u, inkOuterPaint)
                    canvas.restore()
                }
                if (buildStage < 7) {
                    // Propeller blade tip & brass spinner peeking out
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
        canvas.drawRoundRect(
            boxCenterX - halfW,
            topY,
            boxCenterX + halfW,
            floorY,
            1.8f * u,
            1.8f * u,
            cratePinePaint
        )
        // Horizontal slat shading & diagonal cross-brace
        canvas.drawRect(boxCenterX - halfW, topY + boxH * 0.45f, boxCenterX + halfW, topY + boxH * 0.62f, crateSlatsPaint)
        canvas.drawLine(boxCenterX - halfW + 2f * u, topY + 2f * u, boxCenterX + halfW - 2f * u, floorY - 2f * u, inkDetailPaint)
        canvas.drawLine(boxCenterX + halfW - 2f * u, topY + 2f * u, boxCenterX - halfW + 2f * u, floorY - 2f * u, inkDetailPaint)

        // Outer framing battens & steel corner brackets
        canvas.drawRoundRect(
            boxCenterX - halfW,
            topY,
            boxCenterX + halfW,
            floorY,
            1.8f * u,
            1.8f * u,
            inkOuterPaint
        )
        val bSize = 3.4f * u
        canvas.drawRect(boxCenterX - halfW, topY, boxCenterX - halfW + bSize, topY + bSize, crateBracketPaint)
        canvas.drawRect(boxCenterX + halfW - bSize, topY, boxCenterX + halfW, topY + bSize, crateBracketPaint)
        canvas.drawRect(boxCenterX - halfW, floorY - bSize, boxCenterX - halfW + bSize, floorY, crateBracketPaint)
        canvas.drawRect(boxCenterX + halfW - bSize, floorY - bSize, boxCenterX + halfW, floorY, crateBracketPaint)

        // Tow rope stretched to Ace's paws while hauling the crate onstage
        if (ropeAttachX != null && ropeAttachY != null) {
            val sideAnchorX = if (ropeAttachX < boxCenterX) boxCenterX - halfW else boxCenterX + halfW
            val sideAnchorY = floorY - boxH * 0.55f
            canvas.drawLine(sideAnchorX, sideAnchorY, ropeAttachX, ropeAttachY, inkOuterPaint)
            canvas.drawLine(sideAnchorX, sideAnchorY, ropeAttachX, ropeAttachY, ropeTanPaint)
        }
    }

    /**
     * Draws an individual plane component held in Ace's paws as he carries it from a crate to the plane!
     */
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

        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(facing.toFloat(), 1f)

        when (part) {
            PlanePartKind.FUSELAGE_FRAME -> {
                canvas.drawRoundRect(-13f * u, -4.5f * u, 13f * u, 4.5f * u, 3.2f * u, 3.2f * u, scarletPaint)
                canvas.drawRoundRect(-13f * u, -4.5f * u, 13f * u, 4.5f * u, 3.2f * u, 3.2f * u, inkOuterPaint)
            }
            PlanePartKind.TAIL_ASSEMBLY -> {
                tailPath.reset()
                tailPath.moveTo(-6f * u, 5f * u)
                tailPath.lineTo(-2f * u, -8f * u)
                tailPath.lineTo(6f * u, -6f * u)
                tailPath.lineTo(7f * u, 5f * u)
                tailPath.close()
                canvas.drawPath(tailPath, scarletPaint)
                canvas.drawPath(tailPath, inkOuterPaint)
            }
            PlanePartKind.LANDING_GEAR -> {
                canvas.drawLine(-4f * u, -6f * u, 0f, 3f * u, strutWoodPaint)
                canvas.drawLine(4f * u, -6f * u, 0f, 3f * u, strutWoodPaint)
                canvas.drawCircle(0f, 4f * u, 5.0f * u, tireDarkPaint)
                canvas.drawCircle(0f, 4f * u, 5.0f * u, inkOuterPaint)
                canvas.drawCircle(0f, 4f * u, 2.0f * u, scarletPaint)
            }
            PlanePartKind.LOWER_WING,
            PlanePartKind.UPPER_WING -> {
                val halfLen = if (part == PlanePartKind.UPPER_WING) 15.5f * u else 12.5f * u
                canvas.drawRoundRect(-halfLen, -3.0f * u, halfLen, 3.0f * u, 2.2f * u, 2.2f * u, scarletPaint)
                canvas.drawRoundRect(-halfLen, -3.0f * u, halfLen, 3.0f * u, 2.2f * u, 2.2f * u, inkOuterPaint)
            }
            PlanePartKind.ENGINE_COWL -> {
                canvas.drawRoundRect(-5.0f * u, -7.2f * u, 5.0f * u, 7.2f * u, 3.2f * u, 3.2f * u, scarletPaint)
                canvas.drawRoundRect(-5.0f * u, -7.2f * u, 5.0f * u, 7.2f * u, 3.2f * u, 3.2f * u, inkOuterPaint)
            }
            PlanePartKind.PROPELLER -> {
                canvas.drawOval(-2.2f * u, -12.5f * u, 2.2f * u, 12.5f * u, deskOakDarkPaint)
                canvas.drawOval(-2.2f * u, -12.5f * u, 2.2f * u, 12.5f * u, inkOuterPaint)
                canvas.drawCircle(0f, 0f, 2.5f * u, chromePaint)
                canvas.drawCircle(0f, 0f, 2.5f * u, inkDetailPaint)
            }
            PlanePartKind.NONE -> Unit
        }
        canvas.restore()
    }

    /**
     * Incremental 7-stage grounded biplane assembly renderer!
     * planeDir: direction the plane nose points (-1 = left, +1 = right).
     * buildStage: 0 (nothing) .. 7 (complete fueled airworthy biplane!).
     */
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

        val planeBodyCenterY = floorY - 26.0f * u

        // Ground shadow beneath the airframe
        canvas.drawOval(
            planeCenterX - 36f * u,
            floorY - 2.8f * u,
            planeCenterX + 36f * u,
            floorY + 2.4f * u,
            shadowPaint
        )

        canvas.save()
        canvas.translate(planeCenterX, planeBodyCenterY)
        canvas.scale(planeDir.toFloat(), 1f)
        if (pitchDeg != 0f) {
            canvas.rotate(pitchDeg)
        }

        // Stages 1..2: Wooden workshop sawhorses supporting the bare fuselage before wheels are mounted!
        if (buildStage < 3) {
            for (shX in listOf(-20f * u, 11f * u)) {
                canvas.drawLine(shX, 7.5f * u, shX - 4.8f * u, 26.0f * u, strutWoodPaint)
                canvas.drawLine(shX, 7.5f * u, shX + 4.8f * u, 26.0f * u, strutWoodPaint)
                canvas.drawRoundRect(shX - 5.5f * u, 5.8f * u, shX + 5.5f * u, 8.5f * u, 1.2f * u, 1.2f * u, deskOakTopPaint)
                canvas.drawRoundRect(shX - 5.5f * u, 5.8f * u, shX + 5.5f * u, 8.5f * u, 1.2f * u, 1.2f * u, inkDetailPaint)
            }
        } else {
            // Stage 3+: Main undercarriage struts, spoked wheels & tail skid resting on the floor!
            canvas.drawLine(-36f * u, 3.2f * u, -41.5f * u, 11.5f * u, strutWoodPaint)
            canvas.drawLine(6f * u, 6.5f * u, 12.5f * u, 19.5f * u, strutWoodPaint)
            canvas.drawCircle(12.8f * u, 20.8f * u, 4.8f * u, tireDarkPaint)
            canvas.drawCircle(12.8f * u, 20.8f * u, 4.8f * u, inkOuterPaint)
        }

        // Stage 2+: Swept Crimson Tail Fin & Rudder
        if (buildStage >= 2) {
            tailPath.reset()
            tailPath.moveTo(-34f * u, -2.2f * u)
            tailPath.cubicTo(-39f * u, -9f * u, -44.5f * u, -15.8f * u, -41.5f * u, -16.8f * u)
            tailPath.cubicTo(-36.5f * u, -18.2f * u, -30.5f * u, -12.5f * u, -26.5f * u, -2.5f * u)
            tailPath.close()
            canvas.drawPath(tailPath, scarletPaint)
            canvas.drawLine(-36.8f * u, -15.6f * u, -35.8f * u, -1.8f * u, inkDetailPaint)
            canvas.drawPath(tailPath, inkOuterPaint)
        }

        // Stage 1+: Sculpted Scarlet Fuselage (open nose firewall until Stage 6 cowling is mounted!)
        val noseEndX = if (buildStage >= 6) 31.0f * u else 21.8f * u
        fuselagePath.reset()
        fuselagePath.moveTo(-40.2f * u, -2.0f * u)
        fuselagePath.cubicTo(-22f * u, -5.8f * u, 3f * u, -9.5f * u, noseEndX, -9.2f * u)
        fuselagePath.lineTo(noseEndX, 9.2f * u)
        fuselagePath.cubicTo(2f * u, 9.5f * u, -22f * u, 6.2f * u, -39.5f * u, 3.4f * u)
        fuselagePath.close()
        canvas.drawPath(fuselagePath, scarletPaint)

        bellyPath.reset()
        bellyPath.moveTo(-39.2f * u, 1.2f * u)
        bellyPath.quadTo(-6f * u, 4.0f * u, noseEndX, 3.0f * u)
        bellyPath.lineTo(noseEndX, 9.2f * u)
        bellyPath.quadTo(-10f * u, 8.8f * u, -39.2f * u, 3.2f * u)
        bellyPath.close()
        canvas.drawPath(bellyPath, crimsonShadePaint)

        // Exposed bare metal engine mount & structural ribs before Stage 6!
        if (buildStage < 6) {
            canvas.drawRect(19.2f * u, -8.8f * u, 22.0f * u, 8.8f * u, chromePaint)
            canvas.drawRect(19.2f * u, -8.8f * u, 22.0f * u, 8.8f * u, inkDetailPaint)
            canvas.drawLine(22.0f * u, -5.5f * u, 26.8f * u, -2.5f * u, inkOuterPaint)
            canvas.drawLine(22.0f * u, 5.5f * u, 26.8f * u, 2.5f * u, inkOuterPaint)
        }
        canvas.drawLine(-15f * u, -5.0f * u, -15f * u, 6.6f * u, inkDetailPaint)
        canvas.drawLine(9.5f * u, -8.6f * u, 9.5f * u, 8.6f * u, inkDetailPaint)
        canvas.drawPath(fuselagePath, inkOuterPaint)

        if (buildStage >= 2) {
            canvas.drawRoundRect(-41.5f * u, -1.2f * u, -27.5f * u, 2.4f * u, 1.8f * u, 1.8f * u, scarletPaint)
            canvas.drawRoundRect(-41.5f * u, -1.2f * u, -27.5f * u, 2.4f * u, 1.8f * u, 1.8f * u, inkOuterPaint)
        }

        // Open fuel filler neck & cap on top of forward fuselage deck during Act 5 fueling!
        if (fuelCapOpen) {
            canvas.drawRect(11.5f * u, -12.0f * u, 15.2f * u, -9.0f * u, chromePaint)
            canvas.drawRect(11.5f * u, -12.0f * u, 15.2f * u, -9.0f * u, inkDetailPaint)
        }

        // Stage 6+: Radial Engine Cowling + Louvers
        if (buildStage >= 6) {
            canvas.drawRoundRect(21.8f * u, -9.4f * u, 31.8f * u, 9.4f * u, 4.4f * u, 4.4f * u, scarletPaint)
            canvas.drawRoundRect(22.2f * u, 2.2f * u, 31.4f * u, 9.0f * u, 3.8f * u, 3.8f * u, crimsonShadePaint)
            canvas.drawRoundRect(21.8f * u, -9.4f * u, 31.8f * u, 9.4f * u, 4.4f * u, 4.4f * u, inkOuterPaint)
            for (slot in -2..2) {
                val ly = slot * 2.8f * u
                canvas.drawLine(24.5f * u, ly, 29.2f * u, ly, inkDetailPaint)
            }
        }

        // Optional Pilot Ace seated inside cockpit (Act 6 startup & takeoff roll!)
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

        // Leather cockpit coaming & windscreen
        canvas.drawRoundRect(-9.8f * u, -10.6f * u, 4.2f * u, -6.8f * u, 2.2f * u, 2.2f * u, cockpitLeatherPaint)
        canvas.drawRoundRect(-9.8f * u, -10.6f * u, 4.2f * u, -6.8f * u, 2.2f * u, 2.2f * u, inkOuterPaint)
        canvas.drawLine(4.0f * u, -9.2f * u, 7.2f * u, -13.8f * u, inkOuterPaint)

        // Stage 3+: Near main landing gear V-struts & spoked main wheel
        if (buildStage >= 3) {
            canvas.drawLine(3.5f * u, 7.8f * u, 7.5f * u, 20.0f * u, strutWoodPaint)
            canvas.drawLine(-5.0f * u, 7.5f * u, 7.5f * u, 20.0f * u, strutWoodPaint)
            canvas.drawCircle(7.5f * u, 20.8f * u, 5.5f * u, tireDarkPaint)
            canvas.drawCircle(7.5f * u, 20.8f * u, 5.5f * u, inkOuterPaint)
            canvas.drawCircle(7.5f * u, 20.8f * u, 2.5f * u, scarletPaint)
            canvas.drawCircle(7.5f * u, 20.8f * u, 0.9f * u, chromePaint)
        }

        // Stage 4+: Lower Crimson Wing (+ crooked jammed interplane strut if buildStage == 4 & isStrutJammed!)
        if (buildStage >= 4) {
            wingPath.reset()
            wingPath.moveTo(-12.5f * u, 4.2f * u)
            wingPath.lineTo(19.5f * u, 3.4f * u)
            wingPath.quadTo(22.5f * u, 6.2f * u, 18.5f * u, 9.8f * u)
            wingPath.lineTo(-13.5f * u, 9.6f * u)
            wingPath.quadTo(-15.5f * u, 7.0f * u, -12.5f * u, 4.2f * u)
            wingPath.close()
            canvas.drawPath(wingPath, scarletPaint)
            canvas.drawPath(wingPath, inkOuterPaint)

            if (buildStage == 4 && isStrutJammed) {
                // Jammed crooked strut sticking awkwardly sideways — the reason Ace throws his wrench!
                canvas.drawLine(-6.5f * u, 4.2f * u, -12.5f * u, -14.5f * u, strutWoodPaint)
                canvas.drawLine(12.5f * u, 4.2f * u, 19.8f * u, -11.2f * u, strutWoodPaint)
            }
        }

        // Stage 5+: Straightened Interplane N-Struts, Rigging Wires & Swept Parasol Upper Wing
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
            canvas.drawPath(wingPath, scarletPaint)
            canvas.drawLine(-13f * u, -20.8f * u, 22f * u, -23.0f * u, scarletHighlightPaint.apply { strokeWidth = 1.6f * u })
            canvas.drawPath(wingPath, inkOuterPaint)
        }

        // Stage 7+: Nose Propeller & Chrome Spinner
        if (buildStage >= 7) {
            val propCx = 33.2f * u
            if (propSpinBlur) {
                val span = cos(Math.toRadians(propAngleDeg.toDouble())).toFloat() * 16.5f * u
                canvas.drawOval(propCx - 4.8f * u, -17.5f * u, propCx + 4.8f * u, 17.5f * u, propBlurPaint)
                canvas.drawLine(propCx, -span, propCx, span, strutWoodPaint)
            } else {
                val bladeHalf = cos(Math.toRadians(propAngleDeg.toDouble())).toFloat() * 16.0f * u
                canvas.drawOval(
                    propCx - 2.0f * u,
                    -absVal(bladeHalf).coerceAtLeast(3.5f * u),
                    propCx + 2.0f * u,
                    absVal(bladeHalf).coerceAtLeast(3.5f * u),
                    deskOakDarkPaint
                )
                canvas.drawOval(
                    propCx - 2.0f * u,
                    -absVal(bladeHalf).coerceAtLeast(3.5f * u),
                    propCx + 2.0f * u,
                    absVal(bladeHalf).coerceAtLeast(3.5f * u),
                    inkOuterPaint
                )
            }
            canvas.drawCircle(propCx - 0.6f * u, 0f, 2.6f * u, chromePaint)
            canvas.drawCircle(propCx - 0.6f * u, 0f, 2.6f * u, inkOuterPaint)
        }

        canvas.restore()
    }

    private fun absVal(v: Float): Float = if (v < 0f) -v else v

    /**
     * Hand-inked chrome double-ended mechanic's wrench (held in Ace's paw, spinning mid-air, or lying on floor!).
     */
    fun drawWrench(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        rotationDeg: Float,
        u: Float
    ) {
        syncStrokes(u)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(rotationDeg)

        // Wrench shaft
        canvas.drawRoundRect(-7.2f * u, -1.6f * u, 7.2f * u, 1.6f * u, 1.0f * u, 1.0f * u, chromePaint)
        canvas.drawLine(-5.5f * u, -0.5f * u, 5.5f * u, -0.5f * u, chromeHighlightPaint)
        canvas.drawRoundRect(-7.2f * u, -1.6f * u, 7.2f * u, 1.6f * u, 1.0f * u, 1.0f * u, inkOuterPaint)

        // Left & right open C-jaws
        wrenchPath.reset()
        wrenchPath.addCircle(-8.0f * u, 0f, 3.2f * u, Path.Direction.CW)
        wrenchPath.addCircle(8.0f * u, 0f, 3.0f * u, Path.Direction.CW)
        canvas.drawPath(wrenchPath, chromePaint)
        canvas.drawPath(wrenchPath, inkOuterPaint)

        // Open jaw cutouts
        canvas.drawRect(-11.4f * u, -1.3f * u, -7.8f * u, 1.3f * u, tireDarkPaint)
        canvas.drawRect(7.8f * u, -1.2f * u, 11.2f * u, 1.2f * u, tireDarkPaint)

        canvas.restore()
    }

    /**
     * Golden comic impact starburst when wrench bounces off the side edge of the screen or bolts tighten!
     */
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
                cx + cos(ang) * rIn,
                cy + sin(ang) * rIn,
                cx + cos(ang) * rOut,
                cy + sin(ang) * rOut,
                sparkGoldPaint
            )
        }
    }

    /**
     * Comic frustration steam puffs + red scribble storm cloud above Ace's head before wrench throw!
     */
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

        // Angry comic scribble spiral + lightning tick inside cloud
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

    /**
     * Glowing comic "Eureka!" lightbulb (💡) popping above Ace's head in Act 4!
     */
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

        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(popScale, popScale)

        // Pulsing golden aura halo & radiating Eureka rays
        val rayPulse = 1.0f + sin(clockSec * 12f) * 0.14f
        canvas.drawCircle(0f, -2.5f * u, 11.5f * u * rayPulse, bulbHaloPaint)

        for (i in 0 until 8) {
            val ang = i * (Math.PI.toFloat() * 0.25f)
            val r1 = 8.5f * u
            val r2 = 13.5f * u * rayPulse
            canvas.drawLine(
                cos(ang) * r1,
                -2.5f * u + sin(ang) * r1,
                cos(ang) * r2,
                -2.5f * u + sin(ang) * r2,
                sparkGoldPaint
            )
        }

        // Glass bulb globe
        bulbPath.reset()
        bulbPath.moveTo(-3.2f * u, 3.2f * u)
        bulbPath.cubicTo(-3.8f * u, 0.5f * u, -6.8f * u, -1.5f * u, -6.8f * u, -5.2f * u)
        bulbPath.cubicTo(-6.8f * u, -9.4f * u, -3.6f * u, -12.0f * u, 0f, -12.0f * u)
        bulbPath.cubicTo(3.6f * u, -12.0f * u, 6.8f * u, -9.4f * u, 6.8f * u, -5.2f * u)
        bulbPath.cubicTo(6.8f * u, -1.5f * u, 3.8f * u, 0.5f * u, 3.2f * u, 3.2f * u)
        bulbPath.close()
        canvas.drawPath(bulbPath, bulbYellowPaint)
        canvas.drawPath(bulbPath, inkOuterPaint)

        // Glowing W-filament & specular glint
        canvas.drawLine(-1.8f * u, 1.5f * u, -1.0f * u, -5.2f * u, inkDetailPaint)
        canvas.drawLine(-1.0f * u, -5.2f * u, 0f, -3.5f * u, inkDetailPaint)
        canvas.drawLine(0f, -3.5f * u, 1.0f * u, -5.2f * u, inkDetailPaint)
        canvas.drawLine(1.0f * u, -5.2f * u, 1.8f * u, 1.5f * u, inkDetailPaint)
        canvas.drawCircle(-2.8f * u, -7.8f * u, 1.3f * u, chromeHighlightPaint)

        // Threaded screw base
        canvas.drawRoundRect(-3.0f * u, 3.2f * u, 3.0f * u, 6.8f * u, 1.0f * u, 1.0f * u, chromePaint)
        canvas.drawRoundRect(-3.0f * u, 3.2f * u, 3.0f * u, 6.8f * u, 1.0f * u, 1.0f * u, inkOuterPaint)

        canvas.restore()
    }

    /**
     * Flexible rubber aviation fuel hose from off-screen edge + chrome/red trigger fuel nozzle
     * + floating mini fuel-gauge progress bar during Act 5 refueling!
     */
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

        // Curved rubber fuel hose sagging naturally along the hangar floor from off-screen
        val midX = (screenEdgeX + nozzleX) * 0.5f
        val sagY = min(floorY - 1.5f * u, max(nozzleY + 18f * u, floorY - 3.5f * u))
        hosePath.reset()
        hosePath.moveTo(screenEdgeX, floorY - 6.0f * u)
        hosePath.quadTo(midX, sagY, nozzleX - nozzleDir * (5.5f * u), nozzleY + 2.0f * u)
        canvas.drawPath(hosePath, hoseRubberPaint)

        // Red/chrome aviation overwing fuel nozzle
        canvas.save()
        canvas.translate(nozzleX, nozzleY)
        canvas.scale(nozzleDir.toFloat(), 1f)
        canvas.drawRoundRect(-6.2f * u, -2.5f * u, 2.5f * u, 3.2f * u, 1.5f * u, 1.5f * u, scarletPaint)
        canvas.drawRoundRect(-6.2f * u, -2.5f * u, 2.5f * u, 3.2f * u, 1.5f * u, 1.5f * u, inkOuterPaint)
        // Curved metal spout dipping into tank
        canvas.drawLine(2.5f * u, -0.8f * u, 8.2f * u, 3.5f * u, inkOuterPaint)
        canvas.restore()

        // Crisp comic fuel-tank gauge bar above the tank while pumping fuel
        if (fuelFillRatio != null) {
            val clamped = fuelFillRatio.coerceIn(0f, 1f)
            val gx = nozzleX
            val gy = nozzleY - 18.0f * u
            val halfW = 13.0f * u
            canvas.drawRoundRect(gx - halfW, gy - 3.6f * u, gx + halfW, gy + 3.6f * u, 2.2f * u, 2.2f * u, steamWhitePaint)
            canvas.drawRoundRect(
                gx - halfW + 1.4f * u,
                gy - 2.2f * u,
                gx - halfW + 1.4f * u + (halfW * 2f - 2.8f * u) * clamped,
                gy + 2.2f * u,
                1.4f * u,
                1.4f * u,
                fuelGreenPaint
            )
            canvas.drawRoundRect(gx - halfW, gy - 3.6f * u, gx + halfW, gy + 3.6f * u, 2.2f * u, 2.2f * u, inkOuterPaint)
        }
    }
}
