package com.screencompanions.app.characters.aviator

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.cos
import kotlin.math.sin

enum class AceExpression {
    CHEERFUL,
    BIG_GRIN,
    FOCUSED_READ,
    TINKER_SQUINT,
    FRUSTRATED,
    DIZZY_BONK,
    PROUD_PILOT
}

/**
 * Shared hand-inked comic-book palette & master organic Bezier illustration rig for Ace.
 * Zero per-frame allocations: all Path and Paint instances are pre-allocated and reused.
 */
class AceCartoonRig {

    // Pre-allocated reusable Bezier paths (never allocated inside onDraw)
    private val headPath = Path()
    private val jawShadePath = Path()
    private val helmetCrownPath = Path()
    private val helmetHighlightPath = Path()
    private val earFlapPath = Path()
    private val earPath = Path()
    private val earSheenPath = Path()
    private val torsoPath = Path()
    private val torsoShadePath = Path()
    private val backSpotPath = Path()
    private val tailPath = Path()
    private val legPath = Path()
    private val armPath = Path()
    private val collarPath = Path()
    private val mouthPath = Path()
    private val tonguePath = Path()
    private val browPath = Path()

    // Hand-inked comic strokes
    val inkOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1C1A19")
    }
    val inkDetailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1C1A19")
    }
    val stitchDashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#4A2811")
    }

    // Cel-shaded fur, leather, brass, glass & cloth fills
    val contactShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(64, 18, 22, 33)
    }
    val furBasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FCF9F4")
    }
    val furShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E2DBD0")
    }
    val furHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFFFFF")
    }
    val inkSolidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#1F1C1D")
    }
    val earSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#3B3638")
    }
    val leatherBasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#8C5330")
    }
    val leatherHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#AC6D45")
    }
    val leatherFlapPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#6B3C1F")
    }
    val strapDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#3D2212")
    }
    val brassBasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#D9A44E")
    }
    val brassHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F7DF94")
    }
    val lensDeepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#547896")
    }
    val lensSkyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#98CBE0")
    }
    val glintWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#F8FDFF")
    }
    val glintDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFFFFF")
    }
    val collarRedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#DC2F2F")
    }
    val collarShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#9B191D")
    }
    val tonguePinkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F28482")
    }
    val glassesWirePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#2A2627")
    }
    val glassesTintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(128, 224, 244, 255)
    }

    fun syncStrokeWidths(u: Float) {
        inkOuterPaint.strokeWidth = (1.82f * u).coerceAtLeast(1.6f)
        inkDetailPaint.strokeWidth = (1.12f * u).coerceAtLeast(1.0f)
        stitchDashPaint.strokeWidth = (0.95f * u).coerceAtLeast(0.85f)
        glintWhitePaint.strokeWidth = (1.25f * u).coerceAtLeast(1.0f)
        glassesWirePaint.strokeWidth = (1.35f * u).coerceAtLeast(1.2f)
    }

    /**
     * Draws Ace's wagging comic tail, back leg, and cel-shaded pear-shaped Beagle torso.
     * Local origin (0, 0) is planted right between Ace's feet on the ground/shortcut ledge,
     * facing +X (caller applies horizontal mirror scale for facing -1).
     */
    fun drawTorsoAndLegs(
        canvas: Canvas,
        u: Float,
        isSeated: Boolean,
        stridePx: Float,
        backFootLiftY: Float,
        frontFootLiftY: Float,
        tailAngleDeg: Float
    ) {
        syncStrokeWidths(u)

        // 1. Plump curved Beagle tail with underside cel-shading
        canvas.save()
        val tailPivotY = if (isSeated) -8.2f * u else -10.8f * u
        canvas.translate(-6.6f * u, tailPivotY)
        canvas.rotate(tailAngleDeg)
        tailPath.reset()
        tailPath.moveTo(0.8f * u, -1.8f * u)
        tailPath.cubicTo(-3.2f * u, -3.4f * u, -7.8f * u, -2.6f * u, -8.2f * u, -0.4f * u)
        tailPath.cubicTo(-8.4f * u, 1.8f * u, -3.5f * u, 2.4f * u, 1.0f * u, 1.6f * u)
        tailPath.close()
        canvas.drawPath(tailPath, furBasePaint)
        canvas.drawOval(-6.8f * u, 0.0f * u, -0.5f * u, 1.8f * u, furShadowPaint)
        canvas.drawPath(tailPath, inkOuterPaint)
        canvas.restore()

        if (isSeated) {
            // Seated back paw & leg extended cozily forward
            drawSeatedLegAndPaw(canvas, pawCenterX = 5.4f * u, pawBottomY = -1.6f * u, shaded = true, u = u)

            // Plump seated pear-shaped torso
            buildPearTorsoPath(bottomY = -2.2f * u, bellyBulgeX = 7.4f * u, u = u)
            canvas.drawPath(torsoPath, furBasePaint)
            canvas.drawPath(torsoShadePath, furShadowPaint)
            canvas.drawPath(backSpotPath, inkSolidPaint)
            canvas.drawPath(torsoPath, inkOuterPaint)

            // Seated front paw & leg
            drawSeatedLegAndPaw(canvas, pawCenterX = 3.8f * u, pawBottomY = -0.4f * u, shaded = false, u = u)
            return
        }

        // 2. Back leg & rounded paw (shaded for comic depth separation)
        drawStandingLegAndPaw(
            canvas = canvas,
            hipX = -2.6f * u,
            footX = -2.8f * u - stridePx,
            footBottomY = backFootLiftY,
            shaded = true,
            u = u
        )

        // 3. Plump pear-shaped Beagle torso + cel-shaded belly/back + signature black saddle spot
        buildPearTorsoPath(bottomY = -5.4f * u, bellyBulgeX = 7.2f * u, u = u)
        canvas.drawPath(torsoPath, furBasePaint)
        canvas.drawPath(torsoShadePath, furShadowPaint)
        canvas.drawPath(backSpotPath, inkSolidPaint)
        canvas.drawPath(torsoPath, inkOuterPaint)

        // Subtle chest fur highlight
        canvas.drawOval(1.8f * u, -19.2f * u, 5.4f * u, -10.5f * u, furHighlightPaint)

        // 4. Front leg & rounded paw with comic toe-divider ticks
        drawStandingLegAndPaw(
            canvas = canvas,
            hipX = 2.0f * u,
            footX = 2.4f * u + stridePx,
            footBottomY = frontFootLiftY,
            shaded = false,
            u = u
        )
    }

    private fun buildPearTorsoPath(bottomY: Float, bellyBulgeX: Float, u: Float) {
        val topY = -22.2f * u
        torsoPath.reset()
        torsoPath.moveTo(-4.8f * u, topY)
        torsoPath.lineTo(4.6f * u, topY)
        // Smooth round chest & tummy curve
        torsoPath.cubicTo(
            6.5f * u, topY + 4.5f * u,
            bellyBulgeX, bottomY - 5.5f * u,
            4.8f * u, bottomY
        )
        // Rounded lower hip curve
        torsoPath.cubicTo(
            1.8f * u, bottomY + 1.4f * u,
            -3.6f * u, bottomY + 1.4f * u,
            -6.2f * u, bottomY
        )
        // Curved lower back tapering up to neck
        torsoPath.cubicTo(
            -8.2f * u, bottomY - 5.0f * u,
            -7.2f * u, topY + 4.5f * u,
            -4.8f * u, topY
        )
        torsoPath.close()

        // Warm cel-shading crescent along back & under-tummy
        torsoShadePath.reset()
        torsoShadePath.moveTo(-4.6f * u, topY + 1.0f * u)
        torsoShadePath.cubicTo(
            -6.8f * u, topY + 5.5f * u,
            -7.4f * u, bottomY - 4.2f * u,
            -5.2f * u, bottomY - 0.3f * u
        )
        torsoShadePath.cubicTo(
            -1.5f * u, bottomY + 0.9f * u,
            2.6f * u, bottomY + 0.5f * u,
            4.4f * u, bottomY - 0.8f * u
        )
        torsoShadePath.cubicTo(
            0.5f * u, bottomY - 1.2f * u,
            -3.4f * u, bottomY - 4.8f * u,
            -3.0f * u, topY + 1.0f * u
        )
        torsoShadePath.close()

        // Classic Beagle black back-spot
        backSpotPath.reset()
        backSpotPath.addOval(-7.3f * u, -17.2f * u, -3.2f * u, -10.2f * u, Path.Direction.CW)
    }

    /**
     * Seamless single-contour cartoon leg + big rounded Beagle paw with toe-divider lines.
     */
    private fun drawStandingLegAndPaw(
        canvas: Canvas,
        hipX: Float,
        footX: Float,
        footBottomY: Float,
        shaded: Boolean,
        u: Float
    ) {
        val hipY = -7.6f * u
        legPath.reset()
        legPath.moveTo(hipX - 2.3f * u, hipY)
        legPath.quadTo(footX - 2.6f * u, -4.2f * u + footBottomY, footX - 2.8f * u, -1.5f * u + footBottomY)
        // Heel to flat sole
        legPath.quadTo(footX - 2.8f * u, footBottomY, footX - 0.5f * u, footBottomY)
        legPath.lineTo(footX + 3.8f * u, footBottomY)
        // Plump rounded cartoon toes curving back up into the shin
        legPath.cubicTo(
            footX + 6.2f * u, footBottomY,
            footX + 6.0f * u, -3.6f * u + footBottomY,
            footX + 2.4f * u, -3.8f * u + footBottomY
        )
        legPath.quadTo(footX + 2.2f * u, -5.8f * u + footBottomY, hipX + 2.2f * u, hipY)
        legPath.close()

        canvas.drawPath(legPath, if (shaded) furShadowPaint else furBasePaint)
        canvas.drawPath(legPath, inkOuterPaint)

        // Two crisp comic toe-divider ticks at the front of the paw
        canvas.drawLine(
            footX + 3.6f * u,
            footBottomY - 0.3f * u,
            footX + 2.7f * u,
            footBottomY - 2.1f * u,
            inkDetailPaint
        )
        canvas.drawLine(
            footX + 4.8f * u,
            footBottomY - 0.6f * u,
            footX + 3.9f * u,
            footBottomY - 2.3f * u,
            inkDetailPaint
        )
    }

    private fun drawSeatedLegAndPaw(
        canvas: Canvas,
        pawCenterX: Float,
        pawBottomY: Float,
        shaded: Boolean,
        u: Float
    ) {
        legPath.reset()
        legPath.moveTo(-0.5f * u, pawBottomY - 4.2f * u)
        legPath.cubicTo(
            pawCenterX + 3.5f * u, pawBottomY - 4.8f * u,
            pawCenterX + 5.5f * u, pawBottomY - 3.6f * u,
            pawCenterX + 5.2f * u, pawBottomY - 1.2f * u
        )
        legPath.quadTo(pawCenterX + 4.8f * u, pawBottomY, pawCenterX, pawBottomY)
        legPath.quadTo(-1.8f * u, pawBottomY, -1.5f * u, pawBottomY - 2.4f * u)
        legPath.close()

        canvas.drawPath(legPath, if (shaded) furShadowPaint else furBasePaint)
        canvas.drawPath(legPath, inkOuterPaint)
        canvas.drawLine(
            pawCenterX + 3.6f * u,
            pawBottomY - 0.5f * u,
            pawCenterX + 2.5f * u,
            pawBottomY - 2.2f * u,
            inkDetailPaint
        )
    }

    /**
     * Draws a seamless curved cartoon arm + rounded mitt paw with subtle finger crease.
     * Origin (0,0) is the shoulder pivot; arm extends downward along +Y before rotation.
     */
    fun drawCartoonArm(
        canvas: Canvas,
        lengthPx: Float,
        u: Float,
        shaded: Boolean = false
    ) {
        syncStrokeWidths(u)
        armPath.reset()
        armPath.moveTo(-2.0f * u, 0f)
        armPath.quadTo(-2.3f * u, lengthPx * 0.62f, -2.5f * u, lengthPx - 2.2f * u)
        // Plump rounded paw mitt at tip
        armPath.cubicTo(
            -2.6f * u, lengthPx + 1.2f * u,
            2.8f * u, lengthPx + 1.2f * u,
            2.7f * u, lengthPx - 2.2f * u
        )
        armPath.quadTo(2.3f * u, lengthPx * 0.62f, 2.0f * u, 0f)
        armPath.close()

        canvas.drawPath(armPath, if (shaded) furShadowPaint else furBasePaint)
        canvas.drawPath(armPath, inkOuterPaint)

        // Subtle comic paw finger tick
        canvas.drawLine(
            0.6f * u,
            lengthPx + 0.3f * u,
            0.5f * u,
            lengthPx - 1.6f * u,
            inkDetailPaint
        )
    }

    /**
     * Draws the plump cloth-wrapped red aviator scarf collar & knot around Ace's neck.
     */
    fun drawScarfCollar(canvas: Canvas, neckCenterY: Float, u: Float) {
        syncStrokeWidths(u)
        val topY = neckCenterY - 2.4f * u
        val botY = neckCenterY + 2.4f * u

        collarPath.reset()
        collarPath.moveTo(-6.2f * u, topY + 0.4f * u)
        collarPath.quadTo(0f, topY - 0.8f * u, 5.8f * u, topY + 0.5f * u)
        collarPath.quadTo(6.8f * u, neckCenterY, 5.6f * u, botY - 0.3f * u)
        collarPath.quadTo(0f, botY + 0.9f * u, -6.2f * u, botY - 0.4f * u)
        collarPath.quadTo(-7.2f * u, neckCenterY, -6.2f * u, topY + 0.4f * u)
        collarPath.close()

        canvas.drawPath(collarPath, collarRedPaint)
        // Lower cloth fold shadow & knot pleat
        canvas.drawOval(-5.8f * u, neckCenterY + 0.2f * u, 5.2f * u, botY + 0.3f * u, collarShadePaint)
        canvas.drawPath(collarPath, inkOuterPaint)
        canvas.drawLine(-2.5f * u, neckCenterY - 0.2f * u, 2.8f * u, neckCenterY + 0.5f * u, inkDetailPaint)
    }

    /**
     * Master Comic-Book Head Renderer!
     * Supports both seamless Side-Profile and 3/4-Front illustrated views (matching 1000026105.jpg),
     * leather aviator cap with stitched ear-flap & brass snap, reflective twin goggles,
     * optional wire-rimmed reading glasses, and 7 expressive faces.
     *
     * Head pivot (0, 0) is the base of the skull right above the scarf collar (typically y = -23.5*u).
     */
    fun drawIllustratedHead(
        canvas: Canvas,
        u: Float,
        threeQuarterFront: Boolean,
        expression: AceExpression,
        earSwingDeg: Float,
        wearReadingGlasses: Boolean = false,
        gogglesOverEyes: Boolean = false
    ) {
        syncStrokeWidths(u)

        if (threeQuarterFront) {
            drawThreeQuarterHead(canvas, u, expression, earSwingDeg, wearReadingGlasses)
        } else {
            drawSideProfileHead(canvas, u, expression, earSwingDeg, wearReadingGlasses, gogglesOverEyes)
        }
    }

    private fun drawSideProfileHead(
        canvas: Canvas,
        u: Float,
        expression: AceExpression,
        earSwingDeg: Float,
        wearReadingGlasses: Boolean,
        gogglesOverEyes: Boolean
    ) {
        // 1. Unified seamless cubic-Bezier Beagle skull + forehead slope + plump Snoopy-style snout!
        headPath.reset()
        headPath.moveTo(-5.2f * u, 0.6f * u)
        // Back of skull up to rounded cranium crown
        headPath.cubicTo(-10.8f * u, -2.5f * u, -11.2f * u, -16.8f * u, -2.6f * u, -18.8f * u)
        // Forehead down to snout bridge
        headPath.cubicTo(2.8f * u, -19.2f * u, 4.4f * u, -14.8f * u, 5.6f * u, -13.2f * u)
        // Smooth slope out to plump rounded muzzle tip
        headPath.cubicTo(9.2f * u, -13.4f * u, 14.8f * u, -12.6f * u, 14.8f * u, -7.8f * u)
        // Soft lower muzzle & chin curving cleanly back into neck
        headPath.cubicTo(14.8f * u, -2.8f * u, 8.2f * u, -1.8f * u, 4.2f * u, -2.2f * u)
        headPath.cubicTo(1.8f * u, -0.5f * u, -2.2f * u, 1.0f * u, -5.2f * u, 0.6f * u)
        headPath.close()

        canvas.drawPath(headPath, furBasePaint)

        // Cel-shaded underside of jaw & lower cheek for 3D comic depth
        jawShadePath.reset()
        jawShadePath.moveTo(-5.0f * u, 0.4f * u)
        jawShadePath.cubicTo(-0.5f * u, 0.8f * u, 9.5f * u, -1.8f * u, 14.2f * u, -5.6f * u)
        jawShadePath.cubicTo(11.0f * u, -3.8f * u, 3.8f * u, -3.5f * u, -1.8f * u, -2.2f * u)
        jawShadePath.cubicTo(-4.8f * u, -2.5f * u, -7.2f * u, -5.5f * u, -8.6f * u, -8.8f * u)
        jawShadePath.cubicTo(-9.2f * u, -4.5f * u, -7.8f * u, -0.8f * u, -5.0f * u, 0.4f * u)
        jawShadePath.close()
        canvas.drawPath(jawShadePath, furShadowPaint)

        // Top snout bridge highlight
        canvas.drawOval(5.8f * u, -12.4f * u, 12.2f * u, -9.8f * u, furHighlightPaint)

        // Crisp unbroken outer ink contour around head + snout
        canvas.drawPath(headPath, inkOuterPaint)

        // 2. Plump jet-black Beagle nose at tip of snout + tiny white specular shine
        canvas.save()
        canvas.translate(13.8f * u, -10.5f * u)
        canvas.rotate(-12f)
        canvas.drawOval(-2.5f * u, -2.0f * u, 2.5f * u, 2.0f * u, inkSolidPaint)
        canvas.drawOval(-1.2f * u, -1.3f * u, 0.5f * u, -0.3f * u, glintDotPaint)
        canvas.restore()

        // 3. Expressive Comic Eye, Eyebrow & Mouth
        drawSideExpression(canvas, u, expression)

        // 4. Optional Round Wire-Rimmed Reading Glasses perched on snout
        if (wearReadingGlasses) {
            canvas.drawCircle(4.8f * u, -11.4f * u, 2.85f * u, glassesTintPaint)
            canvas.drawCircle(4.8f * u, -11.4f * u, 2.85f * u, glassesWirePaint)
            canvas.drawLine(3.6f * u, -12.8f * u, 5.4f * u, -10.4f * u, glintWhitePaint)
            canvas.drawLine(-2.2f * u, -12.2f * u, 2.0f * u, -11.6f * u, glassesWirePaint)
        }

        // 5. Fitted Saddle-Brown Leather Aviator Cap + Crown Sheen + Stitched Ear-Flap
        helmetCrownPath.reset()
        helmetCrownPath.moveTo(-10.1f * u, -7.5f * u)
        helmetCrownPath.cubicTo(-11.4f * u, -15.8f * u, -4.2f * u, -20.4f * u, 2.4f * u, -18.2f * u)
        helmetCrownPath.cubicTo(4.6f * u, -17.4f * u, 5.4f * u, -15.2f * u, 4.4f * u, -13.8f * u)
        helmetCrownPath.cubicTo(0.8f * u, -14.8f * u, -4.8f * u, -13.2f * u, -10.1f * u, -7.5f * u)
        helmetCrownPath.close()
        canvas.drawPath(helmetCrownPath, leatherBasePaint)

        // Warm saddle-leather crown highlight
        helmetHighlightPath.reset()
        helmetHighlightPath.moveTo(-7.2f * u, -13.6f * u)
        helmetHighlightPath.cubicTo(-5.0f * u, -17.8f * u, -0.5f * u, -18.5f * u, 2.4f * u, -16.8f * u)
        helmetHighlightPath.cubicTo(-0.5f * u, -16.6f * u, -4.5f * u, -15.6f * u, -7.2f * u, -13.6f * u)
        helmetHighlightPath.close()
        canvas.drawPath(helmetHighlightPath, leatherHighlightPaint)
        canvas.drawPath(helmetCrownPath, inkOuterPaint)

        // Goggle leather strap wrapping across the helmet
        canvas.drawLine(-8.8f * u, -10.5f * u, 1.2f * u, -15.6f * u, strapDarkPaint.apply { strokeWidth = 2.2f * u })

        // Rounded stitched leather ear-flap with brass snap rivet
        earFlapPath.reset()
        earFlapPath.moveTo(-6.2f * u, -13.2f * u)
        earFlapPath.cubicTo(-7.2f * u, -8.5f * u, -6.5f * u, -3.5f * u, -3.4f * u, -3.4f * u)
        earFlapPath.cubicTo(-0.4f * u, -3.3f * u, -0.2f * u, -8.8f * u, -1.6f * u, -13.4f * u)
        earFlapPath.close()
        canvas.drawPath(earFlapPath, leatherFlapPaint)
        canvas.drawPath(earFlapPath, inkOuterPaint)
        // Brass snap rivet on ear flap
        canvas.drawCircle(-3.5f * u, -5.4f * u, 1.05f * u, brassBasePaint)
        canvas.drawCircle(-3.5f * u, -5.4f * u, 1.05f * u, inkDetailPaint)

        // 6. Twin-Bezel Reflective Brass Aviator Goggles (on helmet brow or pulled over eyes)
        if (gogglesOverEyes) {
            drawTwinSideGoggles(canvas, cx = 3.6f * u, cy = -12.0f * u, tiltDeg = 8f, u = u)
        } else {
            drawTwinSideGoggles(canvas, cx = 2.6f * u, cy = -16.2f * u, tiltDeg = -16f, u = u)
        }

        // 7. Velvety Floppy Black Beagle Ear swinging organically from beneath the ear-flap
        canvas.save()
        canvas.translate(-4.4f * u, -8.6f * u)
        canvas.rotate(earSwingDeg)
        earPath.reset()
        earPath.moveTo(-1.6f * u, -0.5f * u)
        earPath.cubicTo(-4.4f * u, 2.8f * u, -4.8f * u, 10.8f * u, -0.6f * u, 11.4f * u)
        earPath.cubicTo(3.4f * u, 11.8f * u, 3.4f * u, 3.6f * u, 1.4f * u, -0.5f * u)
        earPath.close()
        canvas.drawPath(earPath, inkSolidPaint)

        earSheenPath.reset()
        earSheenPath.moveTo(-1.8f * u, 2.4f * u)
        earSheenPath.quadTo(-2.6f * u, 6.8f * u, -0.8f * u, 9.2f * u)
        earSheenPath.quadTo(-0.2f * u, 6.4f * u, -1.8f * u, 2.4f * u)
        earSheenPath.close()
        canvas.drawPath(earSheenPath, earSheenPaint)
        canvas.drawPath(earPath, inkOuterPaint)
        canvas.restore()
    }

    private fun drawSideExpression(canvas: Canvas, u: Float, expression: AceExpression) {
        when (expression) {
            AceExpression.DIZZY_BONK -> {
                // Classic comic X-eye + wavy dazed mouth
                canvas.drawLine(1.0f * u, -13.6f * u, 4.0f * u, -10.6f * u, inkOuterPaint)
                canvas.drawLine(4.0f * u, -13.6f * u, 1.0f * u, -10.6f * u, inkOuterPaint)
                mouthPath.reset()
                mouthPath.moveTo(3.5f * u, -5.2f * u)
                mouthPath.quadTo(5.6f * u, -6.5f * u, 7.6f * u, -4.8f * u)
                mouthPath.quadTo(9.4f * u, -3.5f * u, 11.0f * u, -5.4f * u)
                canvas.drawPath(mouthPath, inkDetailPaint)
                return
            }
            AceExpression.FRUSTRATED -> {
                // Steep furrowed V-eyebrow + squinting eye + gritted scowl!
                canvas.drawLine(0.4f * u, -14.8f * u, 4.6f * u, -13.0f * u, inkOuterPaint)
                canvas.drawOval(1.6f * u, -13.0f * u, 3.8f * u, -10.8f * u, inkSolidPaint)
                mouthPath.reset()
                mouthPath.moveTo(3.4f * u, -4.6f * u)
                mouthPath.quadTo(7.2f * u, -6.8f * u, 10.8f * u, -4.4f * u)
                canvas.drawPath(mouthPath, inkOuterPaint)
                return
            }
            AceExpression.TINKER_SQUINT -> {
                // Determined focused squint + cute concentration tongue tip
                canvas.drawLine(0.8f * u, -14.2f * u, 4.2f * u, -13.4f * u, inkDetailPaint)
                canvas.drawArc(1.2f * u, -12.8f * u, 4.2f * u, -10.6f * u, 190f, 160f, false, inkOuterPaint)
                mouthPath.reset()
                mouthPath.moveTo(3.8f * u, -5.4f * u)
                mouthPath.quadTo(7.4f * u, -4.4f * u, 10.2f * u, -5.6f * u)
                canvas.drawPath(mouthPath, inkDetailPaint)
                canvas.drawOval(6.4f * u, -5.2f * u, 8.8f * u, -3.2f * u, tonguePinkPaint)
                canvas.drawOval(6.4f * u, -5.2f * u, 8.8f * u, -3.2f * u, inkDetailPaint)
                return
            }
            else -> {
                // Expressive pupil eye + white catchlight + arched comic eyebrow
                val lookDown = if (expression == AceExpression.FOCUSED_READ) 0.6f * u else 0f
                canvas.drawOval(1.5f * u, -13.5f * u + lookDown, 3.8f * u, -10.6f * u + lookDown, inkSolidPaint)
                canvas.drawCircle(2.9f * u, -12.6f * u + lookDown, 0.58f * u, glintDotPaint)

                browPath.reset()
                if (expression == AceExpression.FOCUSED_READ) {
                    browPath.moveTo(0.8f * u, -14.6f * u)
                    browPath.quadTo(2.8f * u, -15.1f * u, 4.5f * u, -14.2f * u)
                } else {
                    browPath.moveTo(0.6f * u, -14.5f * u)
                    browPath.quadTo(2.5f * u, -15.8f * u, 4.2f * u, -14.6f * u)
                }
                canvas.drawPath(browPath, inkDetailPaint)

                if (expression == AceExpression.BIG_GRIN) {
                    // Wide open joyful cartoon grin + pink tongue + cheek dimple
                    mouthPath.reset()
                    mouthPath.moveTo(3.0f * u, -6.0f * u)
                    mouthPath.quadTo(7.5f * u, -3.8f * u, 11.2f * u, -5.8f * u)
                    mouthPath.quadTo(8.0f * u, -1.8f * u, 3.0f * u, -6.0f * u)
                    mouthPath.close()
                    canvas.drawPath(mouthPath, inkSolidPaint)
                    canvas.drawOval(5.2f * u, -4.6f * u, 8.8f * u, -2.8f * u, tonguePinkPaint)
                    canvas.drawPath(mouthPath, inkDetailPaint)
                } else {
                    // Warm classic Snoopy/comic smile + subtle cheek crease
                    mouthPath.reset()
                    mouthPath.moveTo(3.2f * u, -5.8f * u)
                    mouthPath.quadTo(7.4f * u, -3.6f * u, 10.8f * u, -5.8f * u)
                    canvas.drawPath(mouthPath, inkDetailPaint)
                    canvas.drawArc(2.1f * u, -7.0f * u, 3.8f * u, -5.0f * u, 110f, 130f, false, inkDetailPaint)
                }
            }
        }
    }

    private fun drawThreeQuarterHead(
        canvas: Canvas,
        u: Float,
        expression: AceExpression,
        earSwingDeg: Float,
        wearReadingGlasses: Boolean
    ) {
        // Back-left & back-right floppy black Beagle ears framing the cheeks (like 1000026105.jpg!)
        canvas.save()
        canvas.translate(-8.6f * u, -9.8f * u)
        canvas.rotate(10f + earSwingDeg * 0.35f)
        canvas.drawOval(-3.4f * u, -0.8f * u, 2.2f * u, 10.8f * u, inkSolidPaint)
        canvas.drawOval(-3.4f * u, -0.8f * u, 2.2f * u, 10.8f * u, inkOuterPaint)
        canvas.restore()

        canvas.save()
        canvas.translate(8.4f * u, -9.6f * u)
        canvas.rotate(-10f - earSwingDeg * 0.35f)
        canvas.drawOval(-2.2f * u, -0.8f * u, 3.2f * u, 10.4f * u, inkSolidPaint)
        canvas.drawOval(-2.2f * u, -0.8f * u, 3.2f * u, 10.4f * u, inkOuterPaint)
        canvas.restore()

        // Plump pear-cheeked 3/4-front comic head silhouette
        headPath.reset()
        headPath.moveTo(0f, -19.2f * u)
        headPath.cubicTo(6.8f * u, -19.2f * u, 9.6f * u, -13.5f * u, 10.2f * u, -7.2f * u)
        headPath.cubicTo(10.8f * u, -1.8f * u, 6.4f * u, 1.2f * u, 0.4f * u, 1.2f * u)
        headPath.cubicTo(-6.2f * u, 1.2f * u, -10.8f * u, -1.8f * u, -10.2f * u, -7.2f * u)
        headPath.cubicTo(-9.6f * u, -13.5f * u, -6.8f * u, -19.2f * u, 0f, -19.2f * u)
        headPath.close()

        canvas.drawPath(headPath, furBasePaint)
        // Lower cheek/chin warm cel-shading
        canvas.drawArc(-9.6f * u, -6.5f * u, 9.6f * u, 1.0f * u, 12f, 156f, false, furShadowPaint)
        canvas.drawPath(headPath, inkOuterPaint)

        // Central rounded muzzle & shiny oval black nose
        canvas.drawOval(-4.4f * u, -9.8f * u, 6.2f * u, -2.4f * u, furHighlightPaint)
        canvas.drawOval(-0.8f * u, -8.8f * u, 4.2f * u, -5.4f * u, inkSolidPaint)
        canvas.drawOval(0.2f * u, -8.2f * u, 1.8f * u, -7.2f * u, glintDotPaint)

        // Both expressive eyes + catchlights
        val eyeOffsetY = if (expression == AceExpression.FOCUSED_READ) 0.7f * u else 0f
        if (expression == AceExpression.BIG_GRIN) {
            // Happy curved comic eyes
            canvas.drawArc(-5.2f * u, -12.6f * u, -1.2f * u, -9.4f * u, 195f, 150f, false, inkOuterPaint)
            canvas.drawArc(1.2f * u, -12.6f * u, 5.2f * u, -9.4f * u, 195f, 150f, false, inkOuterPaint)
        } else {
            canvas.drawOval(-4.4f * u, -12.8f * u + eyeOffsetY, -2.0f * u, -9.8f * u + eyeOffsetY, inkSolidPaint)
            canvas.drawOval(1.8f * u, -12.8f * u + eyeOffsetY, 4.2f * u, -9.8f * u + eyeOffsetY, inkSolidPaint)
            canvas.drawCircle(-2.9f * u, -11.9f * u + eyeOffsetY, 0.52f * u, glintDotPaint)
            canvas.drawCircle(2.9f * u, -11.9f * u + eyeOffsetY, 0.52f * u, glintDotPaint)
        }

        // Smile / Open Grin
        mouthPath.reset()
        mouthPath.moveTo(-3.4f * u, -4.0f * u)
        mouthPath.quadTo(0.8f * u, -1.0f * u, 5.0f * u, -3.8f * u)
        canvas.drawPath(mouthPath, inkDetailPaint)

        if (expression == AceExpression.BIG_GRIN) {
            tonguePath.reset()
            tonguePath.addOval(-0.6f * u, -3.6f * u, 2.6f * u, -1.6f * u, Path.Direction.CW)
            canvas.drawPath(tonguePath, tonguePinkPaint)
            canvas.drawPath(tonguePath, inkDetailPaint)
        }

        // Optional dual-lens round wire-rimmed reading glasses (matches reading scene on Steam icon!)
        if (wearReadingGlasses) {
            canvas.drawCircle(-3.2f * u, -11.1f * u, 2.75f * u, glassesTintPaint)
            canvas.drawCircle(3.1f * u, -11.1f * u, 2.75f * u, glassesTintPaint)
            canvas.drawCircle(-3.2f * u, -11.1f * u, 2.75f * u, glassesWirePaint)
            canvas.drawCircle(3.1f * u, -11.1f * u, 2.75f * u, glassesWirePaint)
            // Nose bridge & temple arms
            canvas.drawLine(-0.45f * u, -11.2f * u, 0.35f * u, -11.2f * u, glassesWirePaint)
            canvas.drawLine(-8.8f * u, -11.6f * u, -5.9f * u, -11.2f * u, glassesWirePaint)
            canvas.drawLine(5.8f * u, -11.2f * u, 8.8f * u, -11.6f * u, glassesWirePaint)
        }

        // Domed leather aviator helmet across forehead + twin symmetrical brass/sky goggles!
        helmetCrownPath.reset()
        helmetCrownPath.moveTo(-10.0f * u, -11.2f * u)
        helmetCrownPath.cubicTo(-9.6f * u, -18.5f * u, -5.2f * u, -20.6f * u, 0f, -20.6f * u)
        helmetCrownPath.cubicTo(5.2f * u, -20.6f * u, 9.6f * u, -18.5f * u, 10.0f * u, -11.2f * u)
        helmetCrownPath.quadTo(0f, -14.4f * u, -10.0f * u, -11.2f * u)
        helmetCrownPath.close()
        canvas.drawPath(helmetCrownPath, leatherBasePaint)
        canvas.drawOval(-5.8f * u, -19.6f * u, 5.8f * u, -15.8f * u, leatherHighlightPaint)
        canvas.drawPath(helmetCrownPath, inkOuterPaint)

        // Twin rounded brass goggles resting on helmet brow with diagonal white specular slashes
        drawSingleRoundGoggle(canvas, cx = -3.6f * u, cy = -15.4f * u, rx = 3.1f * u, ry = 2.4f * u, u = u)
        drawSingleRoundGoggle(canvas, cx = 3.6f * u, cy = -15.4f * u, rx = 3.1f * u, ry = 2.4f * u, u = u)
        canvas.drawLine(-0.5f * u, -15.4f * u, 0.5f * u, -15.4f * u, inkOuterPaint)
    }

    private fun drawTwinSideGoggles(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        tiltDeg: Float,
        u: Float
    ) {
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(tiltDeg)
        // Far goggle cup peeking slightly ahead for 3D twin-lens look
        drawSingleRoundGoggle(canvas, cx = 2.6f * u, cy = -0.3f * u, rx = 2.4f * u, ry = 2.2f * u, u = u)
        // Near main goggle cup
        drawSingleRoundGoggle(canvas, cx = -0.8f * u, cy = 0.2f * u, rx = 2.9f * u, ry = 2.5f * u, u = u)
        canvas.restore()
    }

    private fun drawSingleRoundGoggle(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        u: Float
    ) {
        // Metallic brass outer bezel + top rim shine
        canvas.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, brassBasePaint)
        canvas.drawArc(cx - rx, cy - ry, cx + rx, cy + ry, 200f, 130f, false, brassHighlightPaint)
        canvas.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, inkDetailPaint)

        // Recessed sky-blue glass lens + diagonal white reflection slash
        val inX = rx * 0.72f
        val inY = ry * 0.72f
        canvas.drawOval(cx - inX, cy - inY, cx + inX, cy + inY, lensDeepPaint)
        canvas.drawOval(cx - inX * 0.85f, cy - inY * 0.85f, cx + inX * 0.65f, cy + inY * 0.65f, lensSkyPaint)
        canvas.drawLine(cx - inX * 0.45f, cy + inY * 0.35f, cx + inX * 0.40f, cy - inY * 0.45f, glintWhitePaint)
        val _unused = u
    }

    /**
     * Convenience helper for drawing Ace seated inside the Red Biplane cockpit or Red Convertible!
     * Origin (0,0) is the base of Ace's upper chest/seat line, facing +X.
     */
    fun drawVehicleBustAce(
        canvas: Canvas,
        u: Float,
        expression: AceExpression,
        earSwingDeg: Float,
        isWaving: Boolean,
        waveAngleDeg: Float,
        hasSteeringArm: Boolean
    ) {
        syncStrokeWidths(u)

        // Upper chest + snug red scarf collar
        canvas.drawOval(-6.8f * u, -11.5f * u, 5.2f * u, 1.5f * u, furBasePaint)
        canvas.drawOval(-6.8f * u, -11.5f * u, 5.2f * u, 1.5f * u, inkOuterPaint)
        drawScarfCollar(canvas, neckCenterY = -10.2f * u, u = u)

        if (hasSteeringArm) {
            canvas.save()
            canvas.translate(2.0f * u, -8.5f * u)
            canvas.rotate(-72f)
            drawCartoonArm(canvas, lengthPx = 8.4f * u, u = u)
            canvas.restore()
        }

        // Illustrated side-profile head perched above collar
        canvas.save()
        canvas.translate(-0.6f * u, -11.8f * u)
        drawIllustratedHead(
            canvas = canvas,
            u = u,
            threeQuarterFront = false,
            expression = expression,
            earSwingDeg = earSwingDeg,
            wearReadingGlasses = false,
            gogglesOverEyes = false
        )
        canvas.restore()

        if (isWaving) {
            canvas.save()
            canvas.translate(-1.8f * u, -9.2f * u)
            canvas.rotate(waveAngleDeg)
            drawCartoonArm(canvas, lengthPx = 9.4f * u, u = u)
            canvas.restore()
        }
    }
}
