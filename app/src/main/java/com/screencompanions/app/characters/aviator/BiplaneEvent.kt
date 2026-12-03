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

/**
 * Reusable hand-inked comic Scarlet Biplane & fluffy cumulus smoke renderer.
 * Shared by both BiplaneEvent and Act 6 of PlaneBuilderStory!
 */
class IllustratedBiplaneRenderer(
    private val rig: AceCartoonRig
) {
    private val fuselagePath = Path()
    private val fuselageBellyPath = Path()
    private val fuselageHighlightPath = Path()
    private val tailFinPath = Path()
    private val upperWingPath = Path()
    private val lowerWingPath = Path()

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
    private val wireBracePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#3B3736")
    }
    private val strutWoodPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#4A2E1B")
    }

    private val scarletBasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#D62828")
    }
    private val crimsonShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#9B191D")
    }
    private val scarletHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#F25C5C")
    }
    private val wingTopRedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E03131")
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
    private val tireDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#232021")
    }
    private val metalSilverPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#CBD5E1")
    }
    private val propDiscPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(58, 241, 245, 249)
    }
    private val propSweepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(105, 255, 255, 255)
    }
    private val propRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.argb(95, 203, 213, 225)
    }
    private val smokeShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#CBD5E1")
    }
    private val smokeMidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E2E8F0")
    }
    private val smokeBrightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFFFFF")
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
        val fade = (1f - t) * (1f - t * 0.35f)
        val r = (3.4f + 9.2f * t) * u

        smokeShadowPaint.alpha = (fade * 125f).toInt().coerceIn(0, 255)
        smokeMidPaint.alpha = (fade * 165f).toInt().coerceIn(0, 255)
        smokeBrightPaint.alpha = (fade * 215f).toInt().coerceIn(0, 255)

        // Multi-lobed comic cumulus cloud cluster
        canvas.drawCircle(cx - flightDir * (r * 0.32f), cy + r * 0.22f, r * 0.88f, smokeShadowPaint)
        canvas.drawCircle(cx + flightDir * (r * 0.25f), cy + r * 0.14f, r * 0.82f, smokeMidPaint)
        canvas.drawCircle(cx, cy - r * 0.12f, r * 0.92f, smokeBrightPaint)
        canvas.drawCircle(cx - flightDir * (r * 0.36f), cy - r * 0.04f, r * 0.66f, smokeBrightPaint)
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
        u: Float
    ) {
        inkOuterPaint.strokeWidth = (1.78f * u).coerceAtLeast(1.55f)
        inkDetailPaint.strokeWidth = (1.05f * u).coerceAtLeast(0.95f)
        wireBracePaint.strokeWidth = (0.9f * u).coerceAtLeast(0.8f)
        strutWoodPaint.strokeWidth = (2.1f * u).coerceAtLeast(1.7f)
        cowlDarkLouversPaint.strokeWidth = (1.3f * u).coerceAtLeast(1.1f)
        propRingPaint.strokeWidth = (1.15f * u).coerceAtLeast(1.0f)

        canvas.save()
        canvas.translate(planeX, planeY)
        canvas.scale(flightDir.toFloat(), 1f)
        canvas.rotate(pitchDeg)

        // 1. Far undercarriage strut & far wheel peeking slightly forward for 3D comic perspective
        canvas.drawLine(6f * u, 6.5f * u, 12.5f * u, 17.5f * u, strutWoodPaint)
        canvas.drawCircle(12.8f * u, 18.8f * u, 4.8f * u, tireDarkPaint)
        canvas.drawCircle(12.8f * u, 18.8f * u, 4.8f * u, inkOuterPaint)
        canvas.drawCircle(12.8f * u, 18.8f * u, 2.0f * u, crimsonShadowPaint)

        // 2. Swept Crimson Tail Fin, Rudder & Horizontal Stabilizer
        tailFinPath.reset()
        tailFinPath.moveTo(-34f * u, -2.2f * u)
        tailFinPath.cubicTo(-39f * u, -9f * u, -44.5f * u, -15.8f * u, -41.5f * u, -16.8f * u)
        tailFinPath.cubicTo(-36.5f * u, -18.2f * u, -30.5f * u, -12.5f * u, -26.5f * u, -2.5f * u)
        tailFinPath.close()
        canvas.drawPath(tailFinPath, scarletBasePaint)
        canvas.drawLine(-36.8f * u, -15.6f * u, -35.8f * u, -1.8f * u, inkDetailPaint)
        canvas.drawPath(tailFinPath, inkOuterPaint)

        // Tail skid under rear fuselage
        canvas.drawLine(-37f * u, 3.2f * u, -41.5f * u, 7.5f * u, strutWoodPaint)

        // 3. Sculpted Comic Fuselage (Scarlet base + Deep Crimson belly shadow + Gloss highlight)
        fuselagePath.reset()
        fuselagePath.moveTo(-40.5f * u, -2.0f * u)
        fuselagePath.cubicTo(-22f * u, -5.8f * u, 4f * u, -9.8f * u, 23.5f * u, -9.6f * u)
        fuselagePath.cubicTo(30.8f * u, -9.6f * u, 32.0f * u, -4.5f * u, 32.0f * u, 0.2f * u)
        fuselagePath.cubicTo(32.0f * u, 5.5f * u, 29.8f * u, 9.8f * u, 21.5f * u, 9.8f * u)
        fuselagePath.cubicTo(2f * u, 9.8f * u, -22f * u, 6.4f * u, -39.8f * u, 3.4f * u)
        fuselagePath.close()
        canvas.drawPath(fuselagePath, scarletBasePaint)

        fuselageBellyPath.reset()
        fuselageBellyPath.moveTo(-39.5f * u, 1.0f * u)
        fuselageBellyPath.cubicTo(-18f * u, 3.2f * u, 5f * u, 4.2f * u, 29.5f * u, 3.2f * u)
        fuselageBellyPath.cubicTo(28.0f * u, 8.6f * u, 23.5f * u, 9.6f * u, 19.0f * u, 9.6f * u)
        fuselageBellyPath.cubicTo(0f, 9.4f * u, -22f * u, 6.2f * u, -39.5f * u, 3.2f * u)
        fuselageBellyPath.close()
        canvas.drawPath(fuselageBellyPath, crimsonShadowPaint)

        fuselageHighlightPath.reset()
        fuselageHighlightPath.moveTo(-34f * u, -2.6f * u)
        fuselageHighlightPath.quadTo(-8f * u, -6.8f * u, 19f * u, -7.8f * u)
        fuselageHighlightPath.quadTo(-8f * u, -4.6f * u, -34f * u, -1.2f * u)
        fuselageHighlightPath.close()
        canvas.drawPath(fuselageHighlightPath, scarletHighlightPaint)

        // Fuselage panel seams + horizontal tailplane airfoil
        canvas.drawLine(-15f * u, -5.2f * u, -15f * u, 6.8f * u, inkDetailPaint)
        canvas.drawLine(9.5f * u, -8.8f * u, 9.5f * u, 8.8f * u, inkDetailPaint)
        canvas.drawPath(fuselagePath, inkOuterPaint)

        canvas.drawRoundRect(-41.5f * u, -1.2f * u, -27.5f * u, 2.4f * u, 1.8f * u, 1.8f * u, wingTopRedPaint)
        canvas.drawRoundRect(-41.5f * u, -1.2f * u, -27.5f * u, 2.4f * u, 1.8f * u, 1.8f * u, inkOuterPaint)

        // 4. Sculpted Radial Engine Nose Cowling + Dark Cylinder Louvers
        canvas.drawRoundRect(21.8f * u, -9.4f * u, 31.8f * u, 9.4f * u, 4.4f * u, 4.4f * u, scarletBasePaint)
        canvas.drawRoundRect(22.2f * u, 2.2f * u, 31.4f * u, 9.0f * u, 3.8f * u, 3.8f * u, crimsonShadowPaint)
        canvas.drawRoundRect(21.8f * u, -9.4f * u, 31.8f * u, 9.4f * u, 4.4f * u, 4.4f * u, inkOuterPaint)
        for (slot in -2..2) {
            val ly = slot * 2.8f * u
            canvas.drawLine(24.5f * u, ly, 29.2f * u, ly, cowlDarkLouversPaint)
        }

        // 5. Pilot Ace in Open Stitched-Leather Cockpit!
        canvas.save()
        canvas.translate(-2.2f * u, -6.5f * u)
        canvas.scale(0.84f, 0.84f)
        rig.drawVehicleBustAce(
            canvas = canvas,
            u = u,
            expression = if (isSaluting) AceExpression.BIG_GRIN else AceExpression.PROUD_PILOT,
            earSwingDeg = 62f + earFlutterDeg,
            isWaving = isSaluting,
            waveAngleDeg = saluteWaveDeg,
            hasSteeringArm = false
        )
        canvas.restore()

        // Leather cockpit coaming rim & angled glass windscreen
        canvas.drawRoundRect(-9.8f * u, -10.6f * u, 4.2f * u, -6.8f * u, 2.2f * u, 2.2f * u, cockpitRimLeatherPaint)
        canvas.drawRoundRect(-9.8f * u, -10.6f * u, 4.2f * u, -6.8f * u, 2.2f * u, 2.2f * u, inkOuterPaint)
        canvas.drawLine(4.0f * u, -9.2f * u, 7.2f * u, -13.8f * u, inkOuterPaint)

        // 6. Near Undercarriage V-Struts & Spoked Main Wheel
        canvas.drawLine(3.5f * u, 7.8f * u, 7.5f * u, 19.5f * u, strutWoodPaint)
        canvas.drawLine(-5.0f * u, 7.5f * u, 7.5f * u, 19.5f * u, strutWoodPaint)
        canvas.drawCircle(7.5f * u, 20.5f * u, 5.5f * u, tireDarkPaint)
        canvas.drawCircle(7.5f * u, 20.5f * u, 5.5f * u, inkOuterPaint)
        canvas.drawCircle(7.5f * u, 20.5f * u, 2.6f * u, scarletBasePaint)
        canvas.drawCircle(7.5f * u, 20.5f * u, 2.6f * u, inkDetailPaint)
        canvas.drawCircle(7.5f * u, 20.5f * u, 0.9f * u, metalSilverPaint)

        // 7. Swept Crimson Lower Wing with Rib Shading
        lowerWingPath.reset()
        lowerWingPath.moveTo(-12.5f * u, 4.2f * u)
        lowerWingPath.lineTo(19.5f * u, 3.4f * u)
        lowerWingPath.quadTo(22.5f * u, 6.2f * u, 18.5f * u, 9.8f * u)
        lowerWingPath.lineTo(-13.5f * u, 9.6f * u)
        lowerWingPath.quadTo(-15.5f * u, 7.0f * u, -12.5f * u, 4.2f * u)
        lowerWingPath.close()
        canvas.drawPath(lowerWingPath, wingTopRedPaint)
        canvas.drawRoundRect(-12.0f * u, 7.2f * u, 18.2f * u, 9.5f * u, 1.4f * u, 1.4f * u, crimsonShadowPaint)
        for (rib in -8..14 step 6) {
            canvas.drawLine(rib * u, 4.2f * u, (rib - 1.2f) * u, 9.4f * u, inkDetailPaint)
        }
        canvas.drawPath(lowerWingPath, inkOuterPaint)

        // 8. Interplane N-Struts & Cross-Rigging Wires
        canvas.drawLine(-7.5f * u, -18.5f * u, 12.5f * u, 4.2f * u, wireBracePaint)
        canvas.drawLine(13.5f * u, -19.2f * u, -6.5f * u, 4.2f * u, wireBracePaint)
        canvas.drawLine(-7.5f * u, -18.5f * u, -6.5f * u, 4.5f * u, strutWoodPaint)
        canvas.drawLine(13.5f * u, -19.2f * u, 12.5f * u, 4.2f * u, strutWoodPaint)
        canvas.drawLine(-1.5f * u, -18.0f * u, -2.5f * u, -8.5f * u, strutWoodPaint)
        canvas.drawLine(6.8f * u, -18.5f * u, 5.5f * u, -8.8f * u, strutWoodPaint)

        // 9. Swept Parasol Upper Wing (angled slightly in 3D comic perspective like 1000026105.jpg!)
        upperWingPath.reset()
        upperWingPath.moveTo(-16.5f * u, -21.5f * u)
        upperWingPath.cubicTo(-2f * u, -24.8f * u, 12f * u, -25.6f * u, 24.5f * u, -23.8f * u)
        upperWingPath.quadTo(27.5f * u, -20.5f * u, 22.8f * u, -17.5f * u)
        upperWingPath.cubicTo(10f * u, -18.8f * u, -3f * u, -18.0f * u, -15.5f * u, -16.2f * u)
        upperWingPath.quadTo(-19.0f * u, -18.8f * u, -16.5f * u, -21.5f * u)
        upperWingPath.close()
        canvas.drawPath(upperWingPath, wingTopRedPaint)
        canvas.drawLine(-13f * u, -20.8f * u, 22f * u, -23.0f * u, scarletHighlightPaint.apply { strokeWidth = 1.6f * u })
        for (rib in -12..18 step 6) {
            canvas.drawLine(rib * u, -23.4f * u, (rib - 1.4f) * u, -17.6f * u, inkDetailPaint)
        }
        canvas.drawPath(upperWingPath, inkOuterPaint)

        // 10. 360° Translucent Spinning Propeller Motion-Blur Disc (matches 1000026105.jpg!)
        val propCx = 33.2f * u
        canvas.drawOval(propCx - 5.5f * u, -17.8f * u, propCx + 5.5f * u, 17.8f * u, propDiscPaint)
        canvas.drawOval(propCx - 5.5f * u, -17.8f * u, propCx + 5.5f * u, 17.8f * u, propRingPaint)
        canvas.drawArc(
            propCx - 5.2f * u,
            -17.2f * u,
            propCx + 5.2f * u,
            17.2f * u,
            propAngleDeg,
            38f,
            true,
            propSweepPaint
        )
        canvas.drawArc(
            propCx - 5.2f * u,
            -17.2f * u,
            propCx + 5.2f * u,
            17.2f * u,
            (propAngleDeg + 180f) % 360f,
            38f,
            true,
            propSweepPaint
        )
        canvas.drawCircle(propCx - 0.6f * u, 0f, 2.6f * u, metalSilverPaint)
        canvas.drawCircle(propCx - 0.6f * u, 0f, 2.6f * u, inkOuterPaint)

        canvas.restore()
    }
}

class BiplaneEvent(
    rig: AceCartoonRig = AceCartoonRig()
) : SpecialEventController {

    private val renderer = IllustratedBiplaneRenderer(rig)
    private val cockpitScarf = ScarfPhysics(nodeCount = 6)

    private var initialDir: Int = 1
    private var flightDir: Int = 1
    private var currentPassIndex: Int = 0
    private var planeX: Float = 0f
    private var planeY: Float = 0f
    private var pitchDeg: Float = 0f
    private var elapsedSec: Float = 0f
    private var propAngleDeg: Float = 0f
    private var activeScale: Float = 1f

    // 4 scenic altitude bands computed on start()
    private val passStartAltY = FloatArray(PASS_COUNT)
    private val passEndAltY = FloatArray(PASS_COUNT)

    // 36-cluster ring buffer for long billowing cloud-smoke trail
    private val puffX = FloatArray(MAX_PUFFS)
    private val puffY = FloatArray(MAX_PUFFS)
    private val puffAge = FloatArray(MAX_PUFFS) { -1f }
    private val puffPhase = FloatArray(MAX_PUFFS)
    private var nextPuffIndex = 0
    private var puffSpawnTimer = 0f

    override var reEntrySide: Int = 1
        private set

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
        val h = metrics.heightPx.toFloat().coerceAtLeast(700f)

        initialDir = if (exitSide < 0) 1 else -1
        flightDir = initialDir
        currentPassIndex = 0
        // Final Pass #4 flies in -initialDir, so Ace exits on -initialDir side and strolls back in from there!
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
        pitchDeg = 0f
        elapsedSec = 0f
        propAngleDeg = 0f
        puffSpawnTimer = 0f

        for (i in 0 until MAX_PUFFS) {
            puffAge[i] = -1f
        }

        snapScarfToCockpit(unit)
    }

    override fun update(dt: Float, metrics: ScreenMetrics): Boolean {
        val d = metrics.density.coerceAtLeast(1f)
        activeScale = CompanionRuntimeBus.characterScale.value
        val unit = d * activeScale

        elapsedSec += dt
        if (elapsedSec >= TOTAL_FLIGHT_DURATION_SEC) {
            return false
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

        if (passChanged) {
            pitchDeg = 0f
            snapScarfToCockpit(unit)
        } else {
            val vx = (planeX - prevX) / dt.coerceAtLeast(0.008f)
            val vy = (planeY - prevY) / dt.coerceAtLeast(0.008f)
            val targetPitch = Math.toDegrees(atan2(vy.toDouble(), abs(vx).toDouble())).toFloat()
                .coerceIn(-15f, 15f)
            pitchDeg += (targetPitch - pitchDeg) * (dt * 7.5f).coerceAtMost(1f)
        }

        // Spawn fluffy cloud-smoke clusters from the exhaust pipe
        puffSpawnTimer += dt
        if (puffSpawnTimer >= PUFF_SPAWN_INTERVAL_SEC) {
            puffSpawnTimer = 0f
            puffX[nextPuffIndex] = planeX - flightDir * (38f * unit)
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
                    puffX[i] -= flightDir * (9.5f * d) * dt
                    val curlY = (-5.5f + sin(nextAge * 3.4f + puffPhase[i]) * 4.5f) * d
                    puffY[i] += curlY * dt
                }
            }
        }

        val collarWorldX = planeX - flightDir * (5.2f * unit)
        val collarWorldY = planeY - (14.8f * unit)

        cockpitScarf.update(
            dt = dt,
            anchorX = collarWorldX,
            anchorY = collarWorldY,
            trailingDir = -flightDir,
            density = d,
            scale = activeScale,
            windStrengthDpPerSec = 98f,
            segmentLengthDp = 4.6f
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
        val earFlutter = sin(elapsedSec * 19f) * 9f
        val saluteWave = -132f + sin(elapsedSec * 12f) * 22f

        renderer.drawBiplaneWithPilot(
            canvas = canvas,
            planeX = planeX,
            planeY = planeY,
            flightDir = flightDir,
            pitchDeg = pitchDeg,
            propAngleDeg = propAngleDeg,
            earFlutterDeg = earFlutter,
            isSaluting = isSaluting,
            saluteWaveDeg = saluteWave,
            u = u
        )
    }

    private fun snapScarfToCockpit(unit: Float) {
        cockpitScarf.snapToAnchor(
            anchorX = planeX - flightDir * (5.2f * unit),
            anchorY = planeY - (14.8f * unit),
            trailingDir = -flightDir,
            segmentLengthPx = 4.6f * unit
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
