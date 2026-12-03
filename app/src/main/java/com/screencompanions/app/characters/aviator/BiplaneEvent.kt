package com.screencompanions.app.characters.aviator

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import com.screencompanions.app.R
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
 * Volumetric 3D-perspective 1973 Cessna 177 Cardinal RG (N2028Q) & cumulus smoke renderer.
 * Shared by both BiplaneEvent and Act 6 of PlaneBuilderStory.
 */
class IllustratedBiplaneRenderer(
    private val rig: AceCartoonRig
) {
    private val fuselagePath = Path()
    private val aftCrimsonPath = Path()
    private val pinstripePath = Path()
    private val wingTipAccentPath = Path()
    private val tailFinPath = Path()
    private val upperWingPath = Path()
    private val windshieldPath = Path()
    private val frontWindowPath = Path()
    private val rearWindowPath = Path()
    private val spinnerPath = Path()
    private val gustPath = Path()

    private val gearStrutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#E8EDF4")
    }
    private val wingTopRedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#C91229")
    }
    private val wingUnderMetallicPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#BAC3CF")
    }
    private val whiteFuselagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F5F7FA")
    }
    private val whiteBellShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#CFD8E4")
    }
    private val maroonStripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#7E0B1B")
    }
    private val cowlDarkLouversPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#2B1918")
    }
    private val cabinInteriorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#382C30")
    }
    private val burgundySeatPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#7D1B28")
    }
    private val crimsonHubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#B91C1C")
    }
    private val glassWindscreenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(115, 188, 228, 248)
    }
    private val glassGlarePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(165, 255, 255, 255)
    }
    private val antennaWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#E6ECF4")
    }
    private val tailNumberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
        isFakeBoldText = true
        textSkewX = -0.20f
        textAlign = Paint.Align.CENTER
    }
    private val propWhiteTipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(215, 248, 250, 252)
    }
    private val gustStreakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(148, 224, 245, 255)
    }
    private val planeSpritePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val cam3D = Camera()
    private val camMatrix = Matrix()
    private val planeSrcRect = Rect()
    private val planeDstRect = RectF()
    private var sidePlaneBitmap: Bitmap? = null
    private var bankTowardBitmap: Bitmap? = null
    private var bankAwayBitmap: Bitmap? = null
    private var planeSpritesLoaded = false

    private fun ensurePlaneSpritesLoaded() {
        if (planeSpritesLoaded) return
        val ctx = CompanionRuntimeBus.appContext ?: return
        planeSpritesLoaded = true
        val res = ctx.resources
        sidePlaneBitmap = try { BitmapFactory.decodeResource(res, R.drawable.plane_cardinal_side) } catch (_: Throwable) { null }
        bankTowardBitmap = try { BitmapFactory.decodeResource(res, R.drawable.plane_cardinal_bank_toward) } catch (_: Throwable) { null }
        bankAwayBitmap = try { BitmapFactory.decodeResource(res, R.drawable.plane_cardinal_bank_away) } catch (_: Throwable) { null }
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
        gustClockSec: Float = 0f,
        gearExtended: Float = 0f,
        yaw3DDeg: Float = 0f
    ) {
        ensurePlaneSpritesLoaded()
        val mat = rig.materials
        mat.syncStrokeWidths(u)

        val spriteBmp = when {
            (yaw3DDeg > 9f || bankRollDeg > 12f) && bankTowardBitmap != null -> bankTowardBitmap
            (yaw3DDeg < -9f || bankRollDeg < -12f) && bankAwayBitmap != null -> bankAwayBitmap
            else -> sidePlaneBitmap
        }
        if (spriteBmp != null) {
            draw3DSpriteCardinalRG(
                canvas = canvas,
                bmp = spriteBmp,
                planeX = planeX,
                planeY = planeY,
                flightDir = flightDir,
                pitchDeg = pitchDeg,
                bankRollDeg = bankRollDeg,
                yaw3DDeg = yaw3DDeg,
                zDepthScale = zDepthScale,
                gearExtended = gearExtended,
                turbulenceIntensity = turbulenceIntensity,
                gustClockSec = gustClockSec,
                propAngleDeg = propAngleDeg,
                u = u
            )
            return
        }

        val thinInk = (mat.inkOuterPaint.strokeWidth * 0.62f).coerceAtLeast(0.8f)
        val prevInkW = mat.inkOuterPaint.strokeWidth
        mat.inkOuterPaint.strokeWidth = thinInk

        gearStrutPaint.strokeWidth = (1.85f * u).coerceAtLeast(1.35f)
        maroonStripePaint.strokeWidth = (0.95f * u).coerceAtLeast(0.75f)
        cowlDarkLouversPaint.strokeWidth = (1.15f * u).coerceAtLeast(0.9f)
        glassGlarePaint.strokeWidth = (1.4f * u).coerceAtLeast(1.0f)
        antennaWhitePaint.strokeWidth = (0.75f * u).coerceAtLeast(0.6f)
        propWhiteTipPaint.strokeWidth = (2.1f * u).coerceAtLeast(1.4f)
        gustStreakPaint.strokeWidth = (1.45f * u).coerceAtLeast(1.1f)
        tailNumberPaint.textSize = 4.6f * u

        val gear = gearExtended.coerceIn(0f, 1f)
        val bankShift = sin(Rig3DMath.degToRad(bankRollDeg))
        val upperWingOffsetY = bankShift * 1.9f * u
        val upperWingPerspective = 1f + abs(bankShift) * 0.24f

        canvas.save()
        canvas.translate(planeX, planeY)
        canvas.scale(flightDir.toFloat() * zDepthScale, zDepthScale)
        canvas.rotate(pitchDeg)

        // 1. Retractable Tricycle Landing Gear (shown on ground / takeoff / gear cycle; tucked flush in cruise)
        if (gear > 0.03f) {
            val gDrop = gear
            // Far main wheel (peeking subtly ahead/behind in 3D depth)
            val farWheelX = 2.2f * u
            val farWheelY = 7.5f * u + 10.0f * u * gDrop
            canvas.drawLine(4.5f * u, 7.0f * u, farWheelX, farWheelY, gearStrutPaint)
            mat.configureSphere(mat.velvetBlackPaint, farWheelX, farWheelY, 3.6f * u, 3.6f * u)
            canvas.drawCircle(farWheelX, farWheelY, 3.6f * u, mat.velvetBlackPaint)
            canvas.drawCircle(farWheelX, farWheelY, 1.4f * u, crimsonHubPaint)

            // Nose gear strut, open nose gear door, and nosewheel
            val noseWheelX = 25.0f * u
            val noseWheelY = 6.2f * u + 11.2f * u * gDrop
            canvas.drawRoundRect(22.2f * u, 6.2f * u, 25.5f * u, 9.8f * u * gDrop + 3.2f * u, 0.8f * u, 0.8f * u, whiteFuselagePaint)
            canvas.drawLine(23.8f * u, 5.8f * u, noseWheelX, noseWheelY, gearStrutPaint)
            canvas.drawLine(23.8f * u, 5.8f * u, noseWheelX, noseWheelY, mat.inkInnerPaint)
            mat.configureSphere(mat.velvetBlackPaint, noseWheelX, noseWheelY, 3.2f * u, 3.2f * u)
            canvas.drawCircle(noseWheelX, noseWheelY, 3.2f * u, mat.velvetBlackPaint)
            canvas.drawCircle(noseWheelX, noseWheelY, 3.2f * u, mat.inkOuterPaint)
            canvas.drawCircle(noseWheelX, noseWheelY, 1.5f * u, mat.chromePaint)
        }

        // 2. Far Horizontal Stabilator + Tall Swept White Vertical Tail Fin (red cap & twin maroon stripes)
        canvas.drawRoundRect(-41.5f * u, -0.4f * u, -30.0f * u, 1.8f * u, 0.9f * u, 0.9f * u, whiteBellShadePaint)

        tailFinPath.reset()
        tailFinPath.moveTo(-32.2f * u, -2.0f * u)
        tailFinPath.lineTo(-42.5f * u, -21.2f * u)
        tailFinPath.lineTo(-34.2f * u, -21.6f * u)
        tailFinPath.cubicTo(-30.5f * u, -15.5f * u, -26.2f * u, -8.0f * u, -23.0f * u, -3.2f * u)
        tailFinPath.close()
        canvas.drawPath(tailFinPath, whiteFuselagePaint)

        canvas.save()
        canvas.clipPath(tailFinPath)
        // Deep cherry-red fin tip cap
        canvas.drawRect(-45f * u, -22.2f * u, -32f * u, -18.8f * u, wingTopRedPaint)
        // Twin cherry-red tail stripes matching N2028Q photos
        canvas.drawLine(-43f * u, -7.2f * u, -22f * u, -4.4f * u, maroonStripePaint)
        canvas.drawLine(-43f * u, -4.8f * u, -21f * u, -2.2f * u, maroonStripePaint)
        // Subtle rudder hinge seam
        canvas.drawLine(-38.6f * u, -20.5f * u, -31.8f * u, -2.4f * u, mat.inkInnerPaint)
        canvas.restore()
        canvas.drawPath(tailFinPath, mat.inkOuterPaint)

        // 3. Two-Tone 1973 Cardinal RG Fuselage (slender aft cone, sculpted cabin, rounded nose cowling)
        fuselagePath.reset()
        fuselagePath.moveTo(-40.8f * u, -2.0f * u)
        fuselagePath.lineTo(-22.5f * u, -4.6f * u)
        fuselagePath.cubicTo(-15.5f * u, -9.8f * u, -9.5f * u, -15.4f * u, -3.0f * u, -15.8f * u)
        fuselagePath.lineTo(9.2f * u, -15.6f * u)
        fuselagePath.lineTo(19.2f * u, -7.8f * u)
        fuselagePath.cubicTo(25.2f * u, -7.9f * u, 30.8f * u, -6.2f * u, 32.8f * u, -3.4f * u)
        fuselagePath.lineTo(32.8f * u, 3.6f * u)
        fuselagePath.cubicTo(30.4f * u, 6.8f * u, 21.5f * u, 9.6f * u, 8.5f * u, 10.2f * u)
        fuselagePath.cubicTo(-2.5f * u, 10.6f * u, -12.5f * u, 7.6f * u, -40.8f * u, 2.2f * u)
        fuselagePath.close()

        // Crisp pearlescent white base belly & underside shading
        canvas.drawPath(fuselagePath, whiteFuselagePaint)
        canvas.save()
        canvas.clipPath(fuselagePath)
        canvas.drawRect(-42f * u, 5.8f * u, 34f * u, 12f * u, whiteBellShadePaint)

        // Upper Cherry-Red Section + Sweeping Aft Crimson Tailcone
        aftCrimsonPath.reset()
        aftCrimsonPath.moveTo(-42f * u, -18f * u)
        aftCrimsonPath.lineTo(35f * u, -18f * u)
        aftCrimsonPath.lineTo(35f * u, -0.6f * u)
        aftCrimsonPath.lineTo(18f * u, -0.4f * u)
        aftCrimsonPath.lineTo(-4f * u, -0.2f * u)
        aftCrimsonPath.cubicTo(-10.5f * u, -0.2f * u, -12.8f * u, 2.2f * u, -17.5f * u, 5.2f * u)
        aftCrimsonPath.lineTo(-42f * u, 5.2f * u)
        aftCrimsonPath.close()
        mat.configureLinear(mat.scarletCylinderPaint, 0f, -15f * u, 0f, 5f * u)
        canvas.drawPath(aftCrimsonPath, mat.scarletCylinderPaint)

        // Signature N2028Q Multi-Pinstripe Cheatline curving downward aft behind main gear
        for (idx in 0..2) {
            val dy = idx * 1.45f * u
            pinstripePath.reset()
            pinstripePath.moveTo(33.2f * u, 0.8f * u + dy)
            pinstripePath.lineTo(-3.5f * u, 1.4f * u + dy)
            pinstripePath.cubicTo(-9.0f * u, 1.5f * u + dy, -11.8f * u, 4.2f * u + dy * 1.1f, -16.5f * u, 7.2f * u + dy)
            canvas.drawPath(pinstripePath, maroonStripePaint)
        }
        // White curved cheatline highlight bisecting the lower aft crimson sweep
        canvas.drawLine(-11.5f * u, 2.5f * u, -17.2f * u, 6.2f * u, gearStrutPaint)
        canvas.restore()

        // Specular highlight along top cowling
        canvas.drawLine(20.5f * u, -6.5f * u, 30.8f * u, -4.6f * u, mat.scarletSpecularPaint)
        canvas.drawPath(fuselagePath, mat.inkOuterPaint)

        // Low-mounted White All-Moving Horizontal Stabilator
        canvas.drawRoundRect(-42.5f * u, 0.2f * u, -29.5f * u, 2.5f * u, 1.1f * u, 1.1f * u, whiteFuselagePaint)
        canvas.drawRoundRect(-42.5f * u, 0.2f * u, -29.5f * u, 2.5f * u, 1.1f * u, 1.1f * u, mat.inkOuterPaint)

        // Exhaust pipe under cowling + cowling cooling slots
        mat.configureLinear(mat.chromePaint, 22f * u, 6.8f * u, 22f * u, 9.6f * u)
        canvas.drawRoundRect(18.5f * u, 6.8f * u, 25.5f * u, 9.2f * u, 1.1f * u, 1.1f * u, mat.chromePaint)
        for (slot in -1..1) {
            val ly = -1.8f * u + slot * 2.1f * u
            canvas.drawLine(25.5f * u, ly, 30.5f * u, ly, cowlDarkLouversPaint)
        }

        // 4. Enclosed Panoramic Cabin Interior, Burgundy Seats, Pilot Ace & Tinted Glass Windows
        // Dark interior cave + burgundy high-back Cardinal seats
        windshieldPath.reset()
        windshieldPath.moveTo(9.2f * u, -14.4f * u)
        windshieldPath.lineTo(18.2f * u, -7.8f * u)
        windshieldPath.lineTo(-12.2f * u, -7.6f * u)
        windshieldPath.lineTo(-4.0f * u, -14.4f * u)
        windshieldPath.close()
        canvas.drawPath(windshieldPath, cabinInteriorPaint)
        canvas.drawRoundRect(0.2f * u, -11.8f * u, 3.8f * u, -7.2f * u, 1.0f * u, 1.0f * u, burgundySeatPaint)
        canvas.drawRoundRect(-7.5f * u, -11.4f * u, -4.2f * u, -7.2f * u, 1.0f * u, 1.0f * u, burgundySeatPaint)

        // Pilot Ace sitting inside the front/mid cabin window
        val effectiveSalute = isSaluting && turbulenceIntensity < 0.28f
        val pilotExpression = when {
            turbulenceIntensity > 0.30f -> AceExpression.TURBULENCE_WHOA
            effectiveSalute -> AceExpression.BIG_GRIN
            else -> AceExpression.PROUD_PILOT
        }
        canvas.save()
        canvas.clipPath(windshieldPath)
        canvas.translate(4.2f * u, -4.5f * u)
        canvas.scale(0.66f, 0.66f)
        rig.drawVehicleBustAce(
            canvas = canvas,
            u = u,
            expression = pilotExpression,
            earSwingDeg = 28f + earFlutterDeg * 0.45f,
            isWaving = effectiveSalute,
            waveAngleDeg = saluteWaveDeg,
            hasSteeringArm = false,
            headYawDeg = pilotHeadYawDeg,
            headPitchDeg = if (effectiveSalute) -4f else 0f,
            headRollDeg = pilotHeadRollDeg,
            blinkAmount = blinkAmount
        )
        canvas.restore()

        // Window Tinted Glass Overlay + Glare + Red Window Pillars & Rear Teardrop Window
        canvas.drawPath(windshieldPath, glassWindscreenPaint)
        canvas.drawLine(11.0f * u, -13.2f * u, 16.0f * u, -8.8f * u, glassGlarePaint)
        // Window frames (front windshield pillar, wide door divider, rear teardrop divider)
        canvas.drawLine(8.8f * u, -14.8f * u, 9.5f * u, -7.4f * u, wingTopRedPaint)
        canvas.drawLine(1.5f * u, -14.8f * u, 1.2f * u, -7.4f * u, wingTopRedPaint)
        canvas.drawPath(windshieldPath, mat.inkOuterPaint)

        // Teardrop rear side window behind the door frame
        rearWindowPath.reset()
        rearWindowPath.moveTo(-4.8f * u, -13.4f * u)
        rearWindowPath.lineTo(-0.2f * u, -13.4f * u)
        rearWindowPath.lineTo(-0.4f * u, -8.2f * u)
        rearWindowPath.quadTo(-6.2f * u, -8.2f * u, -11.5f * u, -9.2f * u)
        rearWindowPath.close()
        canvas.drawPath(rearWindowPath, cabinInteriorPaint)
        canvas.drawPath(rearWindowPath, glassWindscreenPaint)
        canvas.drawPath(rearWindowPath, mat.inkOuterPaint)

        // Twin White Roof VHF Whip Antennas (matching N2028Q photo!)
        canvas.drawLine(2.8f * u, -15.6f * u, -1.8f * u, -24.5f * u, antennaWhitePaint)
        canvas.drawLine(-5.2f * u, -15.2f * u, -10.5f * u, -24.0f * u, antennaWhitePaint)

        // 5. Sleek Near Trailing-Link Main Gear Strut + Wheel w/ Red Hubcap (if extended)
        if (gear > 0.03f) {
            val gDrop = gear
            val wheelX = -2.8f * u
            val wheelY = 8.4f * u + 11.4f * u * gDrop
            canvas.drawLine(1.2f * u, 8.6f * u, wheelX, wheelY, gearStrutPaint)
            canvas.drawLine(1.2f * u, 8.6f * u, wheelX, wheelY, mat.inkInnerPaint)
            mat.configureSphere(mat.velvetBlackPaint, wheelX, wheelY, 4.2f * u, 4.2f * u)
            canvas.drawCircle(wheelX, wheelY, 4.2f * u, mat.velvetBlackPaint)
            canvas.drawCircle(wheelX, wheelY, 4.2f * u, mat.inkOuterPaint)
            canvas.drawCircle(wheelX, wheelY, 2.1f * u, mat.chromePaint)
            canvas.drawCircle(wheelX, wheelY, 1.0f * u, crimsonHubPaint)
        }

        // 6. Signature Cantilever High Wing (NO Struts! Seamless flush mount on roof, cherry red top & white wingtip stripe)
        val wTopY = (-20.4f - 2.2f * (upperWingPerspective - 1f)) * u + upperWingOffsetY
        val wBotY = (-15.0f + 1.8f * (upperWingPerspective - 1f)) * u + upperWingOffsetY
        upperWingPath.reset()
        upperWingPath.moveTo(-18.5f * u, wTopY + 1.4f * u)
        upperWingPath.cubicTo(-8f * u, wTopY - 2.2f * u, 7f * u, wTopY - 2.6f * u, 16.5f * u, wTopY - 0.6f * u)
        upperWingPath.quadTo(20.5f * u, (wTopY + wBotY) * 0.5f, 15.8f * u, wBotY)
        upperWingPath.cubicTo(6f * u, wBotY - 0.8f * u, -7f * u, wBotY + 0.2f * u, -17.5f * u, wBotY + 0.8f * u)
        upperWingPath.quadTo(-21.2f * u, (wTopY + wBotY) * 0.5f, -18.5f * u, wTopY + 1.4f * u)
        upperWingPath.close()

        canvas.drawPath(upperWingPath, wingTopRedPaint)
        // Metallic silver-grey wing underside bevel + cherry leading-edge highlight
        canvas.drawLine(-15.5f * u, wBotY - 0.2f * u, 15.0f * u, wBotY - 0.5f * u, wingUnderMetallicPaint)
        canvas.drawLine(-14.0f * u, wTopY + 0.4f * u, 15.0f * u, wTopY - 0.7f * u, mat.scarletSpecularPaint)
        // White wingtip teardrop stripe visible on outer wingtip in N2028Q photo
        wingTipAccentPath.reset()
        wingTipAccentPath.moveTo(-18.2f * u, wTopY + 1.2f * u)
        wingTipAccentPath.quadTo(-20.8f * u, (wTopY + wBotY) * 0.5f, -17.2f * u, wBotY + 0.5f * u)
        wingTipAccentPath.quadTo(-15.5f * u, (wTopY + wBotY) * 0.5f, -18.2f * u, wTopY + 1.2f * u)
        wingTipAccentPath.close()
        canvas.drawPath(wingTipAccentPath, whiteFuselagePaint)
        canvas.drawPath(upperWingPath, mat.inkOuterPaint)

        // 7. 2-Blade Black Propeller with White Tips + Pointed Cherry-Red Conical Spinner
        val propCx = 33.4f * u
        mat.drawRadialGlow(
            canvas = canvas,
            cx = propCx,
            cy = 0.1f * u,
            radiusX = 5.4f * u,
            radiusY = 17.5f * u,
            paint = mat.propDiscPaint,
            alpha = 215
        )
        canvas.drawOval(propCx - 4.6f * u, -16.4f * u, propCx + 4.6f * u, 16.4f * u, mat.propRingPaint)
        canvas.drawArc(propCx - 4.4f * u, -15.8f * u, propCx + 4.4f * u, 15.8f * u, propAngleDeg, 36f, true, mat.propSweepPaint)
        canvas.drawArc(propCx - 4.4f * u, -15.8f * u, propCx + 4.4f * u, 15.8f * u, (propAngleDeg + 180f) % 360f, 36f, true, mat.propSweepPaint)
        // Crisp white tip markings on the 2-blade prop
        canvas.drawArc(propCx - 4.3f * u, -15.5f * u, propCx + 4.3f * u, 15.5f * u, (propAngleDeg + 4f) % 360f, 28f, false, propWhiteTipPaint)
        canvas.drawArc(propCx - 4.3f * u, -15.5f * u, propCx + 4.3f * u, 15.5f * u, (propAngleDeg + 184f) % 360f, 28f, false, propWhiteTipPaint)

        // Pointed Cherry-Red Conical Propeller Spinner
        spinnerPath.reset()
        spinnerPath.moveTo(32.5f * u, -3.8f * u)
        spinnerPath.quadTo(36.2f * u, -2.0f * u, 38.4f * u, 0.1f * u)
        spinnerPath.quadTo(36.2f * u, 2.2f * u, 32.5f * u, 4.0f * u)
        spinnerPath.close()
        canvas.drawPath(spinnerPath, wingTopRedPaint)
        canvas.drawLine(33.2f * u, -2.0f * u, 37.2f * u, -0.3f * u, mat.scarletSpecularPaint)
        canvas.drawPath(spinnerPath, mat.inkOuterPaint)

        mat.inkOuterPaint.strokeWidth = prevInkW

        // 8. Animated Wind-Shear Turbulence Gust Streaks when phone moves!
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

    private fun draw3DSpriteCardinalRG(
        canvas: Canvas,
        bmp: Bitmap,
        planeX: Float,
        planeY: Float,
        flightDir: Int,
        pitchDeg: Float,
        bankRollDeg: Float,
        yaw3DDeg: Float,
        zDepthScale: Float,
        gearExtended: Float,
        turbulenceIntensity: Float,
        gustClockSec: Float,
        propAngleDeg: Float,
        u: Float
    ) {
        val mat = rig.materials
        val planeSpanPx = 92f * u
        val aspect = bmp.height.toFloat() / bmp.width.toFloat().coerceAtLeast(1f)
        val drawW = planeSpanPx
        val drawH = drawW * aspect

        canvas.save()
        canvas.translate(planeX, planeY)
        canvas.scale(flightDir.toFloat() * zDepthScale, zDepthScale)
        canvas.rotate(pitchDeg)

        // True 3D perspective pitch/bank/yaw via android.graphics.Camera
        cam3D.save()
        cam3D.setLocation(0f, 0f, -15f)
        cam3D.rotateX((bankRollDeg * 0.52f).coerceIn(-36f, 36f))
        cam3D.rotateY((yaw3DDeg * 0.62f).coerceIn(-36f, 36f))
        cam3D.getMatrix(camMatrix)
        cam3D.restore()
        canvas.concat(camMatrix)

        // Optional extending/retracting tricycle landing gear below Cardinal belly (during takeoff)
        val gDrop = gearExtended.coerceIn(0f, 1f)
        if (gDrop > 0.04f) {
            gearStrutPaint.strokeWidth = (1.85f * u).coerceAtLeast(1.3f)
            val noseX = drawW * 0.29f
            val noseY = drawH * 0.34f + 11f * u * gDrop
            canvas.drawLine(drawW * 0.27f, drawH * 0.25f, noseX, noseY, gearStrutPaint)
            mat.configureSphere(mat.velvetBlackPaint, noseX, noseY, 3.3f * u, 3.3f * u)
            canvas.drawCircle(noseX, noseY, 3.3f * u, mat.velvetBlackPaint)
            canvas.drawCircle(noseX, noseY, 1.5f * u, mat.chromePaint)

            val mainX = -drawW * 0.03f
            val mainY = drawH * 0.36f + 12f * u * gDrop
            canvas.drawLine(drawW * 0.02f, drawH * 0.28f, mainX, mainY, gearStrutPaint)
            mat.configureSphere(mat.velvetBlackPaint, mainX, mainY, 4.3f * u, 4.3f * u)
            canvas.drawCircle(mainX, mainY, 4.3f * u, mat.velvetBlackPaint)
            canvas.drawCircle(mainX, mainY, 2.2f * u, mat.chromePaint)
            canvas.drawCircle(mainX, mainY, 1.0f * u, crimsonHubPaint)
        }

        // Subtle atmospheric distance fade when flying deep in background sky
        planeSpritePaint.alpha = (185 + (zDepthScale * 70f).toInt()).coerceIn(190, 255)
        planeSrcRect.set(0, 0, bmp.width, bmp.height)
        planeDstRect.set(-drawW * 0.5f, -drawH * 0.5f, drawW * 0.5f, drawH * 0.5f)
        canvas.drawBitmap(bmp, planeSrcRect, planeDstRect, planeSpritePaint)
        planeSpritePaint.alpha = 255

        // Animated 3D spinning propeller blur arc at the conical nose spinner
        val propX = drawW * 0.445f
        val propY = drawH * 0.035f
        mat.drawRadialGlow(canvas, propX, propY, 3.8f * u, 14.5f * u, mat.propDiscPaint, 115)
        canvas.drawArc(propX - 3.6f * u, propY - 13.5f * u, propX + 3.6f * u, propY + 13.5f * u, propAngleDeg, 38f, false, propWhiteTipPaint)
        canvas.drawArc(propX - 3.6f * u, propY - 13.5f * u, propX + 3.6f * u, propY + 13.5f * u, (propAngleDeg + 180f) % 360f, 38f, false, propWhiteTipPaint)

        // Wind-shear turbulence streaks on phone shake
        if (turbulenceIntensity > 0.16f) {
            gustStreakPaint.strokeWidth = (1.45f * u).coerceAtLeast(1.1f)
            gustStreakPaint.alpha = (turbulenceIntensity * 180f).toInt().coerceIn(0, 215)
            val streakLen = (18f + turbulenceIntensity * 20f) * u
            for (g in 0..2) {
                val phase = ((gustClockSec * 2.8f + g * 0.34f) % 1f)
                val gx = (26f - phase * 72f) * u
                val gy = (-20f + g * 15f) * u + sin(gustClockSec * 12f + g * 2f) * 3.5f * u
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
    private var yaw3DDeg: Float = 0f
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
    private val puffScale = FloatArray(MAX_PUFFS) { 1f }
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
        val prevZ = zDepthScale
        val prevPitch = pitchDeg

        // True 3D parametric space trajectory across (X, Y, Depth Z)!
        val smoothP = passProgress * passProgress * (3f - 2f * passProgress)
        planeX = startX + (endX - startX) * smoothP

        val pi = Math.PI.toFloat()
        zDepthScale = when (newPassIdx) {
            0 -> {
                // Enters small from distant upper horizon -> dives close forward (1.38x) -> climbs away!
                0.34f + 1.04f * sin(passProgress * pi)
            }
            1 -> {
                // True 3D S-turn figure-8: sweeps close forward on first half, banks deep into far sky on second!
                val wave = sin(passProgress * pi * 2f)
                (0.84f + 0.50f * wave).coerceIn(0.32f, 1.38f)
            }
            2 -> {
                // Helical 3D spiral climb: close low swoop (1.32x) arcing high into far distance (0.36x)
                val arc = sin((passProgress * 0.85f + 0.12f) * pi)
                (0.36f + 0.96f * arc).coerceIn(0.32f, 1.36f)
            }
            else -> {
                // Foreground pass saluting at close-to-mid 3D range, then curving cleanly out into horizon
                (1.26f * (1f - passProgress * 0.65f) + 0.14f * sin(passProgress * pi)).coerceIn(0.30f, 1.34f)
            }
        }

        val linearAltY = passStartAltY[newPassIdx] +
            (passEndAltY[newPassIdx] - passStartAltY[newPassIdx]) * smoothP
        val diveDrop = (zDepthScale - 0.85f) * (32f * d)
        val gentleBob = sin(elapsedSec * 1.65f) * (9f * d * zDepthScale)
        val swoopArc = if (newPassIdx == 1) {
            sin(passProgress * pi * 2f) * (34f * d)
        } else if (newPassIdx == 2) {
            -sin(passProgress * pi) * (28f * d)
        } else {
            -sin(passProgress * pi) * (12f * d)
        }
        planeY = linearAltY + gentleBob + swoopArc + diveDrop

        val h = metrics.heightPx.toFloat().coerceAtLeast(700f)
        renderPlaneX = planeX + turbulence.offsetX
        renderPlaneY = (planeY + turbulence.offsetY).coerceIn(h * 0.10f, metrics.floorY - 38f * unit * zDepthScale)

        if (passChanged) {
            pitchDeg = 0f
            yaw3DDeg = 0f
            bankRollSpring.snap(0f)
            snapScarfToCockpit(unit)
        } else {
            val safeDt = dt.coerceAtLeast(0.008f)
            val vx = (planeX - prevX) / safeDt
            val vy = (planeY - prevY) / safeDt
            val vz = (zDepthScale - prevZ) / safeDt
            val targetPitch = Math.toDegrees(atan2(vy.toDouble(), abs(vx).toDouble())).toFloat()
                .coerceIn(-22f, 22f)
            pitchDeg += (targetPitch - pitchDeg) * (dt * 7.5f).coerceAtMost(1f)
            // Compute real 3D yaw heading (+ = flying toward viewer, - = turning deep away!)
            val targetYaw = (vz * 42f).coerceIn(-34f, 34f)
            yaw3DDeg += (targetYaw - yaw3DDeg) * (dt * 6.5f).coerceAtMost(1f)
            val pitchRate = (pitchDeg - prevPitch) / safeDt
            val targetBank = (pitchRate * 1.0f + vz * 38f + sin(elapsedSec * 1.4f) * 8f).coerceIn(-34f, 34f)
            bankRollSpring.step(targetBank, dt, omega = 6f, damping = 0.85f)
        }

        val screenFrac = (planeX / metrics.widthPx.coerceAtLeast(1).toFloat())
        val isSaluting = screenFrac in 0.30f..0.70f && zDepthScale > 0.75f
        val targetHeadYaw = when {
            turbulence.intensity > 0.30f -> 36f
            isSaluting -> 28f
            else -> 70f
        }
        headYawSpring.stepAngleDeg(targetHeadYaw, dt, omega = 9f, damping = 0.88f)

        puffSpawnTimer += dt
        if (puffSpawnTimer >= PUFF_SPAWN_INTERVAL_SEC) {
            puffSpawnTimer = 0f
            puffX[nextPuffIndex] = renderPlaneX - flightDir * (38f * unit * zDepthScale)
            puffY[nextPuffIndex] = renderPlaneY + (4.5f * unit * zDepthScale) + sin(turbulence.gustClock * 26f) * (3.2f * unit * turbulence.intensity)
            puffScale[nextPuffIndex] = zDepthScale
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
                    u = u * puffScale[idx]
                )
            }
        }

        val screenFrac = (planeX / metrics.widthPx.coerceAtLeast(1).toFloat())
        val isSaluting = screenFrac in 0.30f..0.70f && zDepthScale > 0.75f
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
            gustClockSec = turbulence.gustClock,
            gearExtended = 0f,
            yaw3DDeg = yaw3DDeg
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
