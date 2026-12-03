package com.screencompanions.app.characters.aviator

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import com.screencompanions.app.engine.SpecialEventController
import com.screencompanions.app.model.PlatformLedge
import com.screencompanions.app.model.ScreenMetrics
import com.screencompanions.app.state.CompanionRuntimeBus
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Shared spring-driven air-turbulence physics driven by hardware phone motion.
 * Produces air-pocket vertical drops, lateral surges, pitch bucking, 3D wing-rocking bank,
 * and pilot head jostle with zero per-frame allocations.
 */
class BiplaneTurbulenceState {

    private val offsetXSpring = SpringScalar(0f)
    private val offsetYSpring = SpringScalar(0f)
    private val pitchSpring = SpringScalar(0f)
    private val bankSpring = SpringScalar(0f)
    private val headRollSpring = SpringScalar(0f)

    var intensity: Float = 0f
        private set
    var gustClock: Float = 0f
        private set

    val offsetX: Float get() = offsetXSpring.value
    val offsetY: Float get() = offsetYSpring.value
    val pitchOffsetDeg: Float get() = pitchSpring.value
    val bankOffsetDeg: Float get() = bankSpring.value
    val headRollDeg: Float get() = headRollSpring.value

    fun reset() {
        offsetXSpring.snap(0f)
        offsetYSpring.snap(0f)
        pitchSpring.snap(0f)
        bankSpring.snap(0f)
        headRollSpring.snap(0f)
        intensity = 0f
        gustClock = 0f
    }

    fun update(dt: Float, density: Float) {
        val nowMs = SystemClock.uptimeMillis()
        val lastMs = CompanionRuntimeBus.motionLastUpdateMs
        val isFresh = lastMs > 0L && (nowMs - lastMs) <= 220L
        val rawTarget = if (isFresh) CompanionRuntimeBus.motionTurbulenceIntensity else 0f

        val lambda = if (rawTarget > intensity) 14f else 2.4f
        intensity = Rig3DMath.expDecay(intensity, rawTarget, lambda, dt).coerceIn(0f, 1f)
        if (intensity < 0.008f && rawTarget == 0f) {
            intensity = 0f
        }

        gustClock = (gustClock + dt) % 3600f

        val targetX: Float
        val targetY: Float
        val targetPitch: Float
        val targetBank: Float
        val targetHeadRoll: Float

        if (intensity > 0.01f) {
            val impX = CompanionRuntimeBus.motionImpulseX
            val impY = CompanionRuntimeBus.motionImpulseY
            val rollImp = CompanionRuntimeBus.motionRollImpulse

            targetY = (-impY * 14f + sin(gustClock * 18.5f) * 14f + cos(gustClock * 29.0f) * 7f) * density * intensity
            targetX = (impX * 9f + cos(gustClock * 15.0f) * 6f) * density * intensity
            targetPitch = (-impY * 8f + sin(gustClock * 21.0f) * 14f) * intensity
            targetBank = (rollImp * 16f + cos(gustClock * 17.5f) * 20f) * intensity
            targetHeadRoll = (sin(gustClock * 24.0f) * 12f + rollImp * 6f) * intensity
        } else {
            targetX = 0f
            targetY = 0f
            targetPitch = 0f
            targetBank = 0f
            targetHeadRoll = 0f
        }

        offsetXSpring.step(targetX, dt, omega = 15f, damping = 0.65f)
        offsetYSpring.step(targetY, dt, omega = 16f, damping = 0.58f)
        pitchSpring.step(targetPitch, dt, omega = 17f, damping = 0.60f)
        bankSpring.step(targetBank, dt, omega = 16f, damping = 0.60f)
        headRollSpring.step(targetHeadRoll, dt, omega = 18f, damping = 0.64f)
    }
}

/**
 * Volumetric 3D-perspective Scarlet Biplane & feathered cumulus smoke renderer.
 * Shared by both BiplaneEvent and Act 6 of PlaneBuilderStory.
 */
class IllustratedBiplaneRenderer(
    private val rig: AceCartoonRig
) {
    private val fuselagePath = Path()
    private val fuselageHighlightPath = Path()
    private val tailFinPath = Path()
    private val upperWingPath = Path()
    private val lowerWingPath = Path()
    private val gustPath = Path()

    private val wireBracePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#3B3736")
    }
    private val strutWoodPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#54331D")
    }
    private val wingTopRedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E53838")
    }
    private val wingUnderRedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#9A161A")
    }
    private val cowlDarkLouversPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#2B1918")
    }
    private val cockpitRimLeatherPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#6B3C1F")
    }
    private val crimsonHubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#B91C1C")
    }
    private val glassWindscreenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(175, 195, 232, 248)
    }
    private val gustStreakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(148, 224, 245, 255)
    }

    fun drawFluffySmokePuff(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        ageRatio: Float,
        flightDir: Int,
        u: Float
    ) {
        val t = ageRatio.coerceIn(0f, 1f)
        val fade = (1f - t) * (1f - t * 0.25f)
        val r = (4.2f + 10.5f * t) * u
        val mat = rig.materials

        mat.drawRadialGlow(
            canvas = canvas,
            cx = cx - flightDir * (r * 0.34f),
            cy = cy + r * 0.18f,
            radiusX = r * 1.18f,
            radiusY = r * 0.96f,
            paint = mat.softSmokeTrailPaint,
            alpha = (fade * 145f).toInt()
        )
        mat.drawRadialGlow(
            canvas = canvas,
            cx = cx + flightDir * (r * 0.28f),
            cy = cy + r * 0.10f,
            radiusX = r * 1.04f,
            radiusY = r * 0.88f,
            paint = mat.softSmokeTrailPaint,
            alpha = (fade * 175f).toInt()
        )
        mat.drawRadialGlow(
            canvas = canvas,
            cx = cx,
            cy = cy - r * 0.14f,
            radiusX = r * 1.14f,
            radiusY = r * 1.00f,
            paint = mat.smokePuffPaint,
            alpha = (fade * 220f).toInt()
        )
        mat.drawRadialGlow(
            canvas = canvas,
            cx = cx + flightDir * (r * 0.12f),
            cy = cy - r * 0.26f,
            radiusX = r * 0.72f,
            radiusY = r * 0.64f,
            paint = mat.smokePuffPaint,
            alpha = (fade * 185f).toInt()
        )
    }

    fun drawBiplaneWithPilot(
        canvas: Canvas,
        planeX: Float,
        planeY: Float,
        flightDir: Int,
        pitchDeg: Float,
        propAngleDeg: Float,
        earFlutterDeg: Float,
        isSaluting: Boolean,
        saluteWaveDeg: Float,
        u: Float,
        bankRollDeg: Float = 0f,
        zDepthScale: Float = 1f,
        pilotHeadYawDeg: Float = 72f,
        blinkAmount: Float = 0f,
        turbulenceIntensity: Float = 0f,
        pilotHeadRollDeg: Float = 0f,
        gustClockSec: Float = 0f
    ) {
        val mat = rig.materials
        mat.syncStrokeWidths(u)
        wireBracePaint.strokeWidth = (0.88f * u).coerceAtLeast(0.75f)
        strutWoodPaint.strokeWidth = (2.05f * u).coerceAtLeast(1.65f)
        cowlDarkLouversPaint.strokeWidth = (1.28f * u).coerceAtLeast(1.05f)
        gustStreakPaint.strokeWidth = (1.45f * u).coerceAtLeast(1.1f)

        val bankShift = sin(Rig3DMath.degToRad(bankRollDeg))
        val upperWingOffsetY = bankShift * 2.2f * u
        val upperWingPerspective = 1f + abs(bankShift) * 0.25f

        canvas.save()
        canvas.translate(planeX, planeY)
        canvas.scale(flightDir.toFloat() * zDepthScale, zDepthScale)
        canvas.rotate(pitchDeg)

        // 1. Far undercarriage strut & far wheel separated in 3D depth
        canvas.drawLine(6f * u, 6.5f * u, 13.4f * u, 17.5f * u, strutWoodPaint)
        mat.configureSphere(mat.velvetBlackPaint, 13.6f * u, 18.8f * u, 4.7f * u, 4.7f * u)
        canvas.drawCircle(13.6f * u, 18.8f * u, 4.7f * u, mat.velvetBlackPaint)
        canvas.drawCircle(13.6f * u, 18.8f * u, 4.7f * u, mat.inkOuterPaint)
        canvas.drawCircle(13.6f * u, 18.8f * u, 2.0f * u, crimsonHubPaint)

        // 2. Far horizontal tailplane peeking behind fin + Swept Crimson Tail Fin
        canvas.drawRoundRect(-40.5f * u, -2.5f * u, -28.0f * u, 0.5f * u, 1.4f * u, 1.4f * u, wingUnderRedPaint)
        tailFinPath.reset()
        tailFinPath.moveTo(-34f * u, -2.2f * u)
        tailFinPath.cubicTo(-39f * u, -9f * u, -44.5f * u, -15.8f * u, -41.5f * u, -16.8f * u)
        tailFinPath.cubicTo(-36.5f * u, -18.2f * u, -30.5f * u, -12.5f * u, -26.5f * u, -2.5f * u)
        tailFinPath.close()
        mat.configureLinear(mat.scarletCylinderPaint, -35f * u, -18f * u, -35f * u, -2f * u)
        canvas.drawPath(tailFinPath, mat.scarletCylinderPaint)
        canvas.drawLine(-36.8f * u, -15.6f * u, -35.8f * u, -1.8f * u, mat.inkInnerPaint)
        canvas.drawPath(tailFinPath, mat.inkOuterPaint)

        // Tail skid
        canvas.drawLine(-37f * u, 3.2f * u, -41.5f * u, 7.5f * u, strutWoodPaint)

        // 3. Sculpted Volumetric Fuselage (cylindrical scarlet lacquer shader + glossy top highlight)
        fuselagePath.reset()
        fuselagePath.moveTo(-40.5f * u, -2.0f * u)
        fuselagePath.cubicTo(-22f * u, -5.8f * u, 4f * u, -9.8f * u, 23.5f * u, -9.6f * u)
        fuselagePath.cubicTo(30.8f * u, -9.6f * u, 32.0f * u, -4.5f * u, 32.0f * u, 0.2f * u)
        fuselagePath.cubicTo(32.0f * u, 5.5f * u, 29.8f * u, 9.8f * u, 21.5f * u, 9.8f * u)
        fuselagePath.cubicTo(2f * u, 9.8f * u, -22f * u, 6.4f * u, -39.8f * u, 3.4f * u)
        fuselagePath.close()

        mat.configureLinear(mat.scarletCylinderPaint, 0f, -9.8f * u, 0f, 9.8f * u)
        canvas.drawPath(fuselagePath, mat.scarletCylinderPaint)

        fuselageHighlightPath.reset()
        fuselageHighlightPath.moveTo(-34f * u, -2.6f * u)
        fuselageHighlightPath.quadTo(-8f * u, -6.8f * u, 19f * u, -7.8f * u)
        canvas.drawPath(fuselageHighlightPath, mat.scarletSpecularPaint)

        // Fuselage panel seams + near horizontal tailplane
        canvas.drawLine(-15f * u, -5.2f * u, -15f * u, 6.8f * u, mat.inkInnerPaint)
        canvas.drawLine(9.5f * u, -8.8f * u, 9.5f * u, 8.8f * u, mat.inkInnerPaint)
        canvas.drawPath(fuselagePath, mat.inkOuterPaint)

        mat.configureLinear(mat.scarletCylinderPaint, -34f * u, -1.2f * u, -34f * u, 2.5f * u)
        canvas.drawRoundRect(-41.5f * u, -1.2f * u, -27.5f * u, 2.4f * u, 1.8f * u, 1.8f * u, mat.scarletCylinderPaint)
        canvas.drawRoundRect(-41.5f * u, -1.2f * u, -27.5f * u, 2.4f * u, 1.8f * u, 1.8f * u, mat.inkOuterPaint)

        // Fuselage exhaust manifold pipe peeking cleanly below nose cowling
        mat.configureLinear(mat.chromePaint, 15f * u, 8.2f * u, 15f * u, 11.4f * u)
        canvas.drawRoundRect(8.5f * u, 8.4f * u, 21.5f * u, 11.2f * u, 1.3f * u, 1.3f * u, mat.chromePaint)
        canvas.drawRoundRect(8.5f * u, 8.4f * u, 21.5f * u, 11.2f * u, 1.3f * u, 1.3f * u, mat.inkInnerPaint)

        // 4. Sculpted Radial Engine Nose Cowling + Dark Louvers + Metallic Rivets
        mat.configureLinear(mat.scarletCylinderPaint, 26f * u, -9.4f * u, 26f * u, 9.4f * u)
        canvas.drawRoundRect(21.8f * u, -9.4f * u, 31.8f * u, 9.4f * u, 4.4f * u, 4.4f * u, mat.scarletCylinderPaint)
        canvas.drawLine(23.5f * u, -7.8f * u, 29.8f * u, -7.2f * u, mat.scarletSpecularPaint)
        canvas.drawRoundRect(21.8f * u, -9.4f * u, 31.8f * u, 9.4f * u, 4.4f * u, 4.4f * u, mat.inkOuterPaint)
        for (slot in -2..2) {
            val ly = slot * 2.8f * u
            canvas.drawLine(24.5f * u, ly, 29.2f * u, ly, cowlDarkLouversPaint)
        }
        for (rv in -2..2) {
            canvas.drawCircle(20.6f * u, rv * 3.1f * u, 0.58f * u, mat.chromePaint)
        }

        // 5. Pilot Ace in Open Stitched-Leather Cockpit (reacts to turbulence or salutes!)
        val effectiveSalute = isSaluting && turbulenceIntensity < 0.28f
        val pilotExpression = when {
            turbulenceIntensity > 0.30f -> AceExpression.TURBULENCE_WHOA
            effectiveSalute -> AceExpression.BIG_GRIN
            else -> AceExpression.PROUD_PILOT
        }
        canvas.save()
        canvas.translate(-2.2f * u, -6.5f * u)
        canvas.scale(0.84f, 0.84f)
        rig.drawVehicleBustAce(
            canvas = canvas,
            u = u,
            expression = pilotExpression,
            earSwingDeg = 62f + earFlutterDeg,
            isWaving = effectiveSalute,
            waveAngleDeg = saluteWaveDeg,
            hasSteeringArm = false,
            headYawDeg = pilotHeadYawDeg,
            headPitchDeg = if (effectiveSalute) -4f else 0f,
            headRollDeg = pilotHeadRollDeg,
            blinkAmount = blinkAmount
        )
        canvas.restore()

        // Leather cockpit coaming rim & tinted glass windscreen
        mat.configureLinear(mat.leatherSpherePaint, -3f * u, -10.6f * u, -3f * u, -6.8f * u)
        canvas.drawRoundRect(-9.8f * u, -10.6f * u, 4.2f * u, -6.8f * u, 2.2f * u, 2.2f * u, cockpitRimLeatherPaint)
        canvas.drawRoundRect(-9.8f * u, -10.6f * u, 4.2f * u, -6.8f * u, 2.2f * u, 2.2f * u, mat.inkOuterPaint)

        canvas.drawLine(4.0f * u, -9.2f * u, 7.2f * u, -13.8f * u, mat.inkOuterPaint)
        canvas.drawLine(4.8f * u, -9.6f * u, 7.0f * u, -13.0f * u, glassWindscreenPaint)

        // 6. Near Undercarriage V-Struts & Volumetric Spoked Main Wheel
        canvas.drawLine(3.5f * u, 7.8f * u, 7.5f * u, 19.5f * u, strutWoodPaint)
        canvas.drawLine(-5.0f * u, 7.5f * u, 7.5f * u, 19.5f * u, strutWoodPaint)
        mat.configureSphere(mat.velvetBlackPaint, 7.5f * u, 20.5f * u, 5.5f * u, 5.5f * u)
        canvas.drawCircle(7.5f * u, 20.5f * u, 5.5f * u, mat.velvetBlackPaint)
        canvas.drawCircle(7.5f * u, 20.5f * u, 5.5f * u, mat.inkOuterPaint)
        mat.configureSphere(mat.scarletSpherePaint, 7.5f * u, 20.5f * u, 2.6f * u, 2.6f * u)
        canvas.drawCircle(7.5f * u, 20.5f * u, 2.6f * u, mat.scarletSpherePaint)
        canvas.drawCircle(7.5f * u, 20.5f * u, 2.6f * u, mat.inkInnerPaint)
        mat.configureLinear(mat.chromePaint, 7.5f * u, 19.6f * u, 7.5f * u, 21.4f * u)
        canvas.drawCircle(7.5f * u, 20.5f * u, 1.0f * u, mat.chromePaint)

        // 7. Swept Crimson Lower Wing with Underside Bevel & Rib Shading
        lowerWingPath.reset()
        lowerWingPath.moveTo(-12.5f * u, 4.2f * u)
        lowerWingPath.lineTo(19.5f * u, 3.4f * u)
        lowerWingPath.quadTo(22.5f * u, 6.2f * u, 18.5f * u, 9.8f * u)
        lowerWingPath.lineTo(-13.5f * u, 9.6f * u)
        lowerWingPath.quadTo(-15.5f * u, 7.0f * u, -12.5f * u, 4.2f * u)
        lowerWingPath.close()
        mat.configureLinear(mat.scarletCylinderPaint, 3f * u, 3.4f * u, 3f * u, 9.8f * u)
        canvas.drawPath(lowerWingPath, mat.scarletCylinderPaint)
        canvas.drawLine(-10f * u, 4.8f * u, 17.5f * u, 4.1f * u, mat.scarletSpecularPaint)
        canvas.drawRoundRect(-12.2f * u, 7.4f * u, 18.0f * u, 9.4f * u, 1.0f * u, 1.0f * u, wingUnderRedPaint)
        for (rib in -8..14 step 6) {
            canvas.drawLine(rib * u, 4.2f * u, (rib - 1.2f) * u, 9.4f * u, mat.inkInnerPaint)
        }
        canvas.drawPath(lowerWingPath, mat.inkOuterPaint)

        // 8. Far & Near Interplane N-Struts + Cross-Rigging Wires
        val topLeftY = -18.5f * u + upperWingOffsetY
        val topRightY = -19.2f * u + upperWingOffsetY
        canvas.drawLine(-7.5f * u, topLeftY, 12.5f * u, 4.2f * u, wireBracePaint)
        canvas.drawLine(13.5f * u, topRightY, -6.5f * u, 4.2f * u, wireBracePaint)
        canvas.drawLine(-7.5f * u, topLeftY, -6.5f * u, 4.5f * u, strutWoodPaint)
        canvas.drawLine(13.5f * u, topRightY, 12.5f * u, 4.2f * u, strutWoodPaint)
        canvas.drawLine(-1.5f * u, -18.0f * u + upperWingOffsetY, -2.5f * u, -8.5f * u, strutWoodPaint)
        canvas.drawLine(6.8f * u, -18.5f * u + upperWingOffsetY, 5.5f * u, -8.8f * u, strutWoodPaint)

        // 9. Swept Parasol Upper Wing (3D banking perspective + beveled trailing edge!)
        val wTopY = (-21.5f - 2.6f * (upperWingPerspective - 1f)) * u + upperWingOffsetY
        val wBotY = (-16.2f + 2.4f * (upperWingPerspective - 1f)) * u + upperWingOffsetY
        upperWingPath.reset()
        upperWingPath.moveTo(-16.5f * u, wTopY)
        upperWingPath.cubicTo(-2f * u, wTopY - 3.3f * u, 12f * u, wTopY - 4.1f * u, 24.5f * u, wTopY - 2.3f * u)
        upperWingPath.quadTo(27.5f * u, (wTopY + wBotY) * 0.5f, 22.8f * u, wBotY - 1.3f * u)
        upperWingPath.cubicTo(10f * u, wBotY - 2.6f * u, -3f * u, wBotY - 1.8f * u, -15.5f * u, wBotY)
        upperWingPath.quadTo(-19.0f * u, (wTopY + wBotY) * 0.5f, -16.5f * u, wTopY)
        upperWingPath.close()

        canvas.drawPath(upperWingPath, wingTopRedPaint)
        canvas.drawLine(-13f * u, wTopY + 0.6f * u, 22f * u, wTopY - 1.6f * u, mat.scarletSpecularPaint)
        canvas.drawLine(-14f * u, wBotY - 0.6f * u, 21f * u, wBotY - 1.9f * u, wingUnderRedPaint)
        for (rib in -12..18 step 6) {
            canvas.drawLine(rib * u, wTopY - 1.9f * u, (rib - 1.4f) * u, wBotY - 1.4f * u, mat.inkInnerPaint)
        }
        canvas.drawPath(upperWingPath, mat.inkOuterPaint)

        // 10. Feathered 360° Spinning Propeller Motion-Blur Disc + Double Motion Arcs + Chrome Spinner
        val propCx = 33.2f * u
        mat.drawRadialGlow(
            canvas = canvas,
            cx = propCx,
            cy = 0f,
            radiusX = 6.6f * u,
            radiusY = 19.2f * u,
            paint = mat.propDiscPaint,
            alpha = 225
        )
        canvas.drawOval(propCx - 5.5f * u, -17.8f * u, propCx + 5.5f * u, 17.8f * u, mat.propRingPaint)
        canvas.drawArc(propCx - 5.2f * u, -17.2f * u, propCx + 5.2f * u, 17.2f * u, propAngleDeg, 42f, true, mat.propSweepPaint)
        canvas.drawArc(propCx - 5.2f * u, -17.2f * u, propCx + 5.2f * u, 17.2f * u, (propAngleDeg + 180f) % 360f, 42f, true, mat.propSweepPaint)
        canvas.drawArc(propCx - 4.4f * u, -14.8f * u, propCx + 4.4f * u, 14.8f * u, (propAngleDeg + 20f) % 360f, 54f, false, mat.glintWhitePaint)
        canvas.drawArc(propCx - 4.4f * u, -14.8f * u, propCx + 4.4f * u, 14.8f * u, (propAngleDeg + 200f) % 360f, 54f, false, mat.glintWhitePaint)
        mat.configureLinear(mat.chromePaint, propCx - 0.6f * u, -2.6f * u, propCx - 0.6f * u, 2.6f * u)
        canvas.drawCircle(propCx - 0.6f * u, 0f, 2.6f * u, mat.chromePaint)
        canvas.drawCircle(propCx - 0.6f * u, 0f, 2.6f * u, mat.inkOuterPaint)

        // 11. Animated Wind-Shear Turbulence Gust Streaks when phone moves!
        if (turbulenceIntensity > 0.16f) {
            gustStreakPaint.alpha = (turbulenceIntensity * 175f).toInt().coerceIn(0, 210)
            val streakLen = (16f + turbulenceIntensity * 18f) * u
            for (g in 0..2) {
                val phase = ((gustClockSec * 2.8f + g * 0.34f) % 1f)
                val gx = (24f - phase * 68f) * u
                val gy = (-22f + g * 16f) * u + sin(gustClockSec * 12f + g * 2f) * 3.5f * u
                gustPath.reset()
                gustPath.moveTo(gx, gy)
                gustPath.quadTo(gx - streakLen * 0.5f, gy - 2.6f * u, gx - streakLen, gy + 1.2f * u)
                canvas.drawPath(gustPath, gustStreakPaint)
            }
        }

        canvas.restore()
    }
}

class BiplaneEvent(
    rig: AceCartoonRig = AceCartoonRig()
) : SpecialEventController {

    private val renderer = IllustratedBiplaneRenderer(rig)
    private val cockpitScarf = ScarfPhysics(nodeCount = 7)
    private val turbulence = BiplaneTurbulenceState()
    private val headYawSpring = SpringScalar(72f)
    private val bankRollSpring = SpringScalar(0f)

    private var initialDir: Int = 1
    private var flightDir: Int = 1
    private var currentPassIndex: Int = 0
    private var planeX: Float = 0f
    private var planeY: Float = 0f
    private var renderPlaneX: Float = 0f
    private var renderPlaneY: Float = 0f
    private var pitchDeg: Float = 0f
    private var zDepthScale: Float = 1f
    private var elapsedSec: Float = 0f
    private var propAngleDeg: Float = 0f
    private var activeScale: Float = 1f
    private var blinkTimerSec: Float = 2.5f
    private var blinkPulseSec: Float = -1f
    private var currentBlink: Float = 0f

    private val passStartAltY = FloatArray(PASS_COUNT)
    private val passEndAltY = FloatArray(PASS_COUNT)

    private val puffX = FloatArray(MAX_PUFFS)
    private val puffY = FloatArray(MAX_PUFFS)
    private val puffAge = FloatArray(MAX_PUFFS) { -1f }
    private val puffPhase = FloatArray(MAX_PUFFS)
    private var nextPuffIndex = 0
    private var puffSpawnTimer = 0f

    override var reEntrySide: Int = 1
        private set

    fun reset() {
        CompanionRuntimeBus.setPlaneAirborne(false)
        cockpitScarf.reset()
        turbulence.reset()
        headYawSpring.snap(72f)
        bankRollSpring.snap(0f)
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
        val h = metrics.heightPx.toFloat().coerceAtLeast(700f)

        initialDir = if (exitSide < 0) 1 else -1
        flightDir = initialDir
        currentPassIndex = 0
        reEntrySide = if (-initialDir > 0) 1 else -1

        val baseScenic = chooseClearAltitude(metrics, ledges, h * 0.23f)
        passStartAltY[0] = baseScenic
        passEndAltY[0] = baseScenic + 14f * d

        passStartAltY[1] = (h * 0.44f).coerceIn(h * 0.22f, h * 0.62f)
        passEndAltY[1] = (h * 0.36f).coerceIn(h * 0.20f, h * 0.58f)

        passStartAltY[2] = (h * 0.56f).coerceIn(h * 0.28f, h * 0.68f)
        passEndAltY[2] = (h * 0.26f).coerceIn(h * 0.18f, h * 0.48f)

        passStartAltY[3] = (h * 0.34f).coerceIn(h * 0.20f, h * 0.54f)
        passEndAltY[3] = (h * 0.30f).coerceIn(h * 0.18f, h * 0.50f)

        val margin = 105f * unit
        planeX = if (flightDir > 0) -margin else metrics.widthPx + margin
        planeY = passStartAltY[0]
        renderPlaneX = planeX
        renderPlaneY = planeY
        pitchDeg = 0f
        zDepthScale = 1f
        elapsedSec = 0f
        propAngleDeg = 0f
        puffSpawnTimer = 0f
        turbulence.reset()
        headYawSpring.snap(72f)
        bankRollSpring.snap(0f)

        for (i in 0 until MAX_PUFFS) {
            puffAge[i] = -1f
        }

        snapScarfToCockpit(unit)
        CompanionRuntimeBus.setPlaneAirborne(true)
    }

    override fun update(dt: Float, metrics: ScreenMetrics): Boolean {
        val d = metrics.density.coerceAtLeast(1f)
        activeScale = CompanionRuntimeBus.effectiveCharacterScale
        val unit = d * activeScale

        elapsedSec += dt
        if (elapsedSec >= TOTAL_FLIGHT_DURATION_SEC) {
            CompanionRuntimeBus.setPlaneAirborne(false)
            turbulence.reset()
            return false
        }

        turbulence.update(dt, d)

        // Natural pilot blinking
        blinkTimerSec -= dt
        if (blinkTimerSec <= 0f) {
            blinkTimerSec = 3.1f + (elapsedSec % 1.9f)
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

        propAngleDeg = (propAngleDeg + dt * 1120f) % 360f

        val passDuration = TOTAL_FLIGHT_DURATION_SEC / PASS_COUNT.toFloat()
        val newPassIdx = (elapsedSec / passDuration).toInt().coerceIn(0, PASS_COUNT - 1)
        val passProgress = ((elapsedSec - newPassIdx * passDuration) / passDuration).coerceIn(0f, 1f)

        val newDir = if (newPassIdx % 2 == 0) initialDir else -initialDir
        val passChanged = newPassIdx != currentPassIndex
        currentPassIndex = newPassIdx
        flightDir = newDir

        val margin = 112f * unit
        val startX = if (flightDir > 0) -margin else metrics.widthPx + margin
        val endX = if (flightDir > 0) metrics.widthPx + margin else -margin

        val prevX = planeX
        val prevY = planeY
        val prevPitch = pitchDeg

        planeX = startX + (endX - startX) * passProgress

        val linearAltY = passStartAltY[newPassIdx] +
            (passEndAltY[newPassIdx] - passStartAltY[newPassIdx]) * passProgress
        val gentleBob = sin(elapsedSec * 1.65f) * (11f * d)
        val swoopArc = if (newPassIdx == 1 && passProgress in 0.25f..0.75f) {
            sin(((passProgress - 0.25f) / 0.50f) * Math.PI.toFloat()) * (28f * d)
        } else if (passProgress in 0.35f..0.68f) {
            -sin(((passProgress - 0.35f) / 0.33f) * Math.PI.toFloat()) * (10f * d)
        } else {
            0f
        }
        planeY = linearAltY + gentleBob + swoopArc

        // Subtle 3D depth breathing across passes (closer on swoops, slightly farther at high altitude)
        zDepthScale = 0.96f + 0.08f * sin(passProgress * Math.PI.toFloat())

        val h = metrics.heightPx.toFloat().coerceAtLeast(700f)
        renderPlaneX = planeX + turbulence.offsetX
        renderPlaneY = (planeY + turbulence.offsetY).coerceIn(h * 0.10f, metrics.floorY - 38f * unit)

        if (passChanged) {
            pitchDeg = 0f
            bankRollSpring.snap(0f)
            snapScarfToCockpit(unit)
        } else {
            val vx = (planeX - prevX) / dt.coerceAtLeast(0.008f)
            val vy = (planeY - prevY) / dt.coerceAtLeast(0.008f)
            val targetPitch = Math.toDegrees(atan2(vy.toDouble(), abs(vx).toDouble())).toFloat()
                .coerceIn(-16f, 16f)
            pitchDeg += (targetPitch - pitchDeg) * (dt * 7.5f).coerceAtMost(1f)
            val pitchRate = (pitchDeg - prevPitch) / dt.coerceAtLeast(0.01f)
            val targetBank = (pitchRate * 1.1f + sin(elapsedSec * 1.4f) * 10f).coerceIn(-22f, 22f)
            bankRollSpring.step(targetBank, dt, omega = 6f, damping = 0.85f)
        }

        val screenFrac = (planeX / metrics.widthPx.coerceAtLeast(1).toFloat())
        val isSaluting = screenFrac in 0.30f..0.70f
        val targetHeadYaw = when {
            turbulence.intensity > 0.30f -> 36f
            isSaluting -> 28f
            else -> 70f
        }
        headYawSpring.stepAngleDeg(targetHeadYaw, dt, omega = 9f, damping = 0.88f)

        puffSpawnTimer += dt
        if (puffSpawnTimer >= PUFF_SPAWN_INTERVAL_SEC) {
            puffSpawnTimer = 0f
            puffX[nextPuffIndex] = renderPlaneX - flightDir * (38f * unit)
            puffY[nextPuffIndex] = renderPlaneY + (4.5f * unit) + sin(turbulence.gustClock * 26f) * (3.2f * unit * turbulence.intensity)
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
                    puffX[i] -= flightDir * (9.5f * d) * dt
                    val curlY = (-5.5f + sin(nextAge * 3.4f + puffPhase[i]) * 4.5f) * d
                    puffY[i] += curlY * dt
                }
            }
        }

        val collarWorldX = renderPlaneX - flightDir * (5.2f * unit)
        val collarWorldY = renderPlaneY - (14.8f * unit)

        cockpitScarf.update(
            dt = dt,
            anchorX = collarWorldX,
            anchorY = collarWorldY,
            trailingDir = -flightDir,
            density = d,
            scale = activeScale,
            windStrengthDpPerSec = 98f + turbulence.intensity * 78f,
            segmentLengthDp = 4.5f
        )

        return true
    }

    override fun draw(canvas: Canvas, metrics: ScreenMetrics, scale: Float) {
        val d = metrics.density.coerceAtLeast(1f)
        val u = d * scale

        for (step in 0 until MAX_PUFFS) {
            val idx = (nextPuffIndex + step) % MAX_PUFFS
            val age = puffAge[idx]
            if (age >= 0f) {
                renderer.drawFluffySmokePuff(
                    canvas = canvas,
                    cx = puffX[idx],
                    cy = puffY[idx],
                    ageRatio = age / PUFF_LIFETIME_SEC,
                    flightDir = flightDir,
                    u = u
                )
            }
        }

        cockpitScarf.draw(canvas, density = d, scale = scale, baseHalfWidthDp = 2.7f)

        val screenFrac = (planeX / metrics.widthPx.coerceAtLeast(1).toFloat())
        val isSaluting = screenFrac in 0.30f..0.70f
        val earFlutter = sin(elapsedSec * (19f + turbulence.intensity * 16f)) * (9f + turbulence.intensity * 16f)
        val saluteWave = -132f + sin(elapsedSec * 12f) * 22f

        renderer.drawBiplaneWithPilot(
            canvas = canvas,
            planeX = renderPlaneX,
            planeY = renderPlaneY,
            flightDir = flightDir,
            pitchDeg = (pitchDeg + turbulence.pitchOffsetDeg).coerceIn(-30f, 30f),
            propAngleDeg = propAngleDeg,
            earFlutterDeg = earFlutter,
            isSaluting = isSaluting,
            saluteWaveDeg = saluteWave,
            u = u,
            bankRollDeg = (bankRollSpring.value + turbulence.bankOffsetDeg).coerceIn(-38f, 38f),
            zDepthScale = zDepthScale,
            pilotHeadYawDeg = headYawSpring.value,
            blinkAmount = currentBlink,
            turbulenceIntensity = turbulence.intensity,
            pilotHeadRollDeg = turbulence.headRollDeg,
            gustClockSec = turbulence.gustClock
        )
    }

    private fun snapScarfToCockpit(unit: Float) {
        cockpitScarf.snapToAnchor(
            anchorX = renderPlaneX - flightDir * (5.2f * unit),
            anchorY = renderPlaneY - (14.8f * unit),
            trailingDir = -flightDir,
            segmentLengthPx = 4.5f * unit
        )
    }

    private fun chooseClearAltitude(
        metrics: ScreenMetrics,
        ledges: List<PlatformLedge>,
        fallbackY: Float
    ): Float {
        val h = metrics.heightPx.toFloat().coerceAtLeast(600f)
        val minY = h * 0.17f
        val maxY = h * 0.48f
        if (ledges.isEmpty()) return fallbackY.coerceIn(minY, maxY)

        var bestY = fallbackY
        var bestClearance = -1f
        for (i in 0..4) {
            val cand = minY + (maxY - minY) * (i / 4f)
            val dist = ledges.minOf { abs(it.bounds.centerY() - cand) }
            if (dist > bestClearance) {
                bestClearance = dist
                bestY = cand
            }
        }
        return bestY.coerceIn(minY, maxY)
    }

    companion object {
        private const val PASS_COUNT = 4
        private const val TOTAL_FLIGHT_DURATION_SEC = 66f
        private const val MAX_PUFFS = 36
        private const val PUFF_SPAWN_INTERVAL_SEC = 0.062f
        private const val PUFF_LIFETIME_SEC = 2.35f
    }
}
