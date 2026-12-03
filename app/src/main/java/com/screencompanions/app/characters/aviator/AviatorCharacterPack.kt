package com.screencompanions.app.characters.aviator

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.screencompanions.app.engine.ActorSnapshot
import com.screencompanions.app.engine.CharacterManifest
import com.screencompanions.app.engine.CharacterPack
import com.screencompanions.app.engine.CharacterVisualController
import com.screencompanions.app.engine.CompanionState
import com.screencompanions.app.engine.SpecialEventController
import com.screencompanions.app.model.GroundActivityType
import com.screencompanions.app.model.ScreenMetrics
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class AviatorCharacterPack : CharacterPack {

    override val manifest = CharacterManifest(
        id = "ace_aviator",
        displayName = "Ace",
        subtitle = "Beagle pilot with wind-blown red scarf, red biplane, convertible, ladder & camp/sport scenes",
        widthDp = 44f,
        heightDp = 48f,
        walkSpeedDpPerSec = 58f,
        climbSpeedDpPerSec = 54f,
        idleWeight = 0.18f,
        walkWeight = 0.24f,
        ladderIconWeight = 0.24f,
        waveWeight = 0.12f,
        activityWeight = 0.22f,
        supportsSpecialEvent = true,
        specialEventLabel = "Fly Red Biplane"
    )

    override fun createController(): CharacterVisualController {
        return AviatorVisualController()
    }
}

private class AviatorVisualController : CharacterVisualController {

    private val biplane = BiplaneEvent()
    private val convertible = ConvertibleEvent()
    private val activities = AviatorActivities()
    private val scarf = ScarfPhysics(nodeCount = 6)

    override val specialEvent: SpecialEventController = biplane
    override val convertibleEvent: SpecialEventController = convertible

    private var animClockSec: Float = 0f
    private var walkCycleRad: Float = 0f
    private var bikeWheelRad: Float = 0f
    private var lastScreenWidthPx: Int = 1080
    private var lastFloorY: Float = 2200f

    private val earPath = Path()
    private val smilePath = Path()

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(52, 15, 23, 42)
    }
    private val furWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F9FAFB")
    }
    private val furShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E5E7EB")
    }
    private val darkInkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#22252A")
    }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1F2430")
    }
    private val glassesWirePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#2B2D42")
    }
    private val glassesLensPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(115, 224, 242, 254)
    }
    private val capLeatherPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#7F4F24")
    }
    private val capFlapPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#653D1B")
    }
    private val brassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E9A84A")
    }
    private val lensPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#A8DADC")
    }
    private val collarRedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#D62828")
    }

    override fun onHiddenReset() {
        scarf.reset()
        biplane.reset()
        convertible.reset()
    }

    override fun update(
        dt: Float,
        snapshot: ActorSnapshot,
        metrics: ScreenMetrics,
        scale: Float
    ) {
        if (snapshot.state == CompanionState.SPECIAL_EVENT ||
            snapshot.state == CompanionState.CONVERTIBLE_EVENT
        ) {
            return
        }

        val d = metrics.density.coerceAtLeast(1f)
        val u = d * scale
        lastScreenWidthPx = metrics.widthPx
        lastFloorY = metrics.floorY

        animClockSec = (animClockSec + dt) % 3600f

        when {
            snapshot.state == CompanionState.WALK -> {
                val speedRatio = (abs(snapshot.vx) / (58f * d)).coerceIn(0.6f, 2.2f)
                walkCycleRad = (walkCycleRad + dt * 12f * speedRatio) % (Math.PI.toFloat() * 2f)
            }
            snapshot.state == CompanionState.CLIMB_LADDER -> {
                walkCycleRad = (walkCycleRad + dt * 13.5f) % (Math.PI.toFloat() * 2f)
            }
            snapshot.state == CompanionState.GROUND_ACTIVITY &&
                snapshot.activityType == GroundActivityType.BICYCLE -> {
                bikeWheelRad = (bikeWheelRad + dt * 13.5f) % (Math.PI.toFloat() * 2f)
                walkCycleRad = bikeWheelRad
            }
        }

        val poseOffsetY = computePoseVerticalOffset(snapshot, u)
        val isTumbledBack = snapshot.state == CompanionState.GROUND_ACTIVITY &&
            snapshot.activityType == GroundActivityType.BONK_FALL &&
            snapshot.stateTimeSec in 0.25f..2.05f

        val collarLocalX = when {
            isTumbledBack -> -12.5f * u
            snapshot.state == CompanionState.WAVE -> 0f
            snapshot.state == CompanionState.GROUND_ACTIVITY &&
                snapshot.activityType == GroundActivityType.BICYCLE -> -3.5f * u
            else -> -1.5f * u
        }

        val collarLocalY = when {
            isTumbledBack -> -6.5f * u
            else -> -21.5f * u + poseOffsetY
        }

        val collarWorldX = snapshot.x + snapshot.facing * collarLocalX
        val collarWorldY = snapshot.y + collarLocalY

        val windDpPerSec = when {
            snapshot.state == CompanionState.GROUND_ACTIVITY &&
                snapshot.activityType == GroundActivityType.BICYCLE -> 94f
            snapshot.state == CompanionState.DROP_DOWN -> 68f
            snapshot.state == CompanionState.WALK -> 58f
            snapshot.state == CompanionState.CLIMB_LADDER -> 44f
            else -> 34f
        }

        scarf.update(
            dt = dt,
            anchorX = collarWorldX,
            anchorY = collarWorldY,
            trailingDir = -snapshot.facing,
            density = d,
            scale = scale,
            windStrengthDpPerSec = windDpPerSec,
            segmentLengthDp = 4.3f
        )
    }

    override fun draw(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        scale: Float,
        density: Float
    ) {
        val d = density.coerceAtLeast(1f)
        val u = d * scale
        outlinePaint.strokeWidth = (1.55f * u).coerceAtLeast(1.5f)
        glassesWirePaint.strokeWidth = (1.35f * u).coerceAtLeast(1.3f)

        val ladder = snapshot.ladderInfo
        val act = if (snapshot.state == CompanionState.GROUND_ACTIVITY) {
            snapshot.activityType
        } else {
            GroundActivityType.NONE
        }

        if (ladder != null && !ladder.isCarried) {
            activities.drawLadder(canvas, ladder, snapshot, lastFloorY, u)
        }

        if (snapshot.isGrounded) {
            val shadowHalfW = if (act == GroundActivityType.BICYCLE) 20f * u else 11.5f * u
            canvas.drawOval(
                snapshot.x - shadowHalfW,
                snapshot.y - 2.6f * u,
                snapshot.x + shadowHalfW,
                snapshot.y + 2.4f * u,
                shadowPaint
            )
        }

        if (act == GroundActivityType.BICYCLE) {
            activities.drawBicycle(canvas, snapshot, bikeWheelRad, u)
        } else if (act == GroundActivityType.READING_LAMP) {
            activities.drawReadingLampAndBook(canvas, snapshot, u, drawBookOnly = false)
        }

        val poseOffsetY = computePoseVerticalOffset(snapshot, u)
        val bodyRotationDeg = computeBodyRotationDeg(snapshot)

        canvas.save()
        canvas.translate(snapshot.x, snapshot.y + poseOffsetY)
        canvas.scale(snapshot.facing.toFloat(), 1f)
        if (bodyRotationDeg != 0f) {
            canvas.rotate(bodyRotationDeg, 0f, -8f * u)
        }
        drawBackLayerAndTorso(canvas, snapshot, act, u)
        canvas.restore()

        scarf.draw(canvas, density = d, scale = scale, baseHalfWidthDp = 2.6f)

        if (ladder != null && ladder.isCarried) {
            activities.drawLadder(canvas, ladder, snapshot, lastFloorY, u)
        }

        canvas.save()
        canvas.translate(snapshot.x, snapshot.y + poseOffsetY)
        canvas.scale(snapshot.facing.toFloat(), 1f)
        if (bodyRotationDeg != 0f) {
            canvas.rotate(bodyRotationDeg, 0f, -8f * u)
        }
        drawCollarHeadAndFrontArm(canvas, snapshot, act, u)
        canvas.restore()

        when (act) {
            GroundActivityType.CAMPFIRE -> activities.drawCampfireScene(canvas, snapshot, u)
            GroundActivityType.READING_LAMP -> activities.drawReadingLampAndBook(
                canvas = canvas,
                snapshot = snapshot,
                u = u,
                drawBookOnly = true
            )
            GroundActivityType.BASKETBALL -> activities.drawBasketballScene(
                canvas = canvas,
                snapshot = snapshot,
                screenWidthPx = lastScreenWidthPx,
                u = u
            )
            GroundActivityType.BONK_FALL -> activities.drawBonkEffects(canvas, snapshot, u)
            else -> Unit
        }
    }

    private fun computePoseVerticalOffset(snapshot: ActorSnapshot, u: Float): Float {
        if (snapshot.state == CompanionState.GROUND_ACTIVITY) {
            return when (snapshot.activityType) {
                GroundActivityType.BICYCLE -> -9.2f * u + sin(bikeWheelRad * 2f) * 0.7f * u
                GroundActivityType.CAMPFIRE,
                GroundActivityType.READING_LAMP -> 3.8f * u
                GroundActivityType.BASKETBALL ->
                    activities.computeBasketballJumpOffset(snapshot.stateTimeSec, u)
                GroundActivityType.BONK_FALL -> 0f
                GroundActivityType.NONE -> 0f
            }
        }
        return when (snapshot.state) {
            CompanionState.WALK -> -abs(sin(walkCycleRad)) * 2.4f * u
            CompanionState.IDLE, CompanionState.WAVE -> sin(animClockSec * 2.8f) * 0.7f * u
            else -> 0f
        }
    }

    private fun computeBodyRotationDeg(snapshot: ActorSnapshot): Float {
        if (snapshot.state != CompanionState.GROUND_ACTIVITY ||
            snapshot.activityType != GroundActivityType.BONK_FALL
        ) {
            return 0f
        }
        val t = snapshot.stateTimeSec
        return when {
            t < 0.28f -> -(t / 0.28f) * 86f
            t < 1.95f -> -86f + sin(t * 9f) * 3f
            t < 2.45f -> -86f * (1f - (t - 1.95f) / 0.50f)
            else -> 0f
        }
    }

    private fun drawBackLayerAndTorso(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        act: GroundActivityType,
        u: Float
    ) {
        val wagSpeed = if (snapshot.state == CompanionState.WAVE ||
            snapshot.state == CompanionState.CLIMB_LADDER
        ) 15f else 6.5f
        val tailAngle = -28f + sin(animClockSec * wagSpeed) * 18f

        canvas.save()
        canvas.translate(-6.8f * u, -10.5f * u)
        canvas.rotate(tailAngle)
        canvas.drawRoundRect(-6.5f * u, -2.0f * u, 1.0f * u, 2.0f * u, 2f * u, 2f * u, furWhitePaint)
        canvas.drawRoundRect(-6.5f * u, -2.0f * u, 1.0f * u, 2.0f * u, 2f * u, 2f * u, outlinePaint)
        canvas.restore()

        val isSeated = act == GroundActivityType.CAMPFIRE || act == GroundActivityType.READING_LAMP

        if (isSeated) {
            canvas.drawOval(1.5f * u, -7.2f * u, 9.5f * u, -3.2f * u, furShadePaint)
            canvas.drawOval(1.5f * u, -7.2f * u, 9.5f * u, -3.2f * u, outlinePaint)

            canvas.drawOval(-7.4f * u, -22.5f * u, 6.8f * u, -4.5f * u, furWhitePaint)
            canvas.drawOval(-7.2f * u, -16.5f * u, -3.2f * u, -10.5f * u, darkInkPaint)
            canvas.drawOval(-7.4f * u, -22.5f * u, 6.8f * u, -4.5f * u, outlinePaint)

            canvas.drawOval(0.5f * u, -6.2f * u, 8.8f * u, -2.2f * u, furWhitePaint)
            canvas.drawOval(0.5f * u, -6.2f * u, 8.8f * u, -2.2f * u, outlinePaint)
            return
        }

        val stride = when {
            act == GroundActivityType.BICYCLE -> cos(bikeWheelRad) * 3.8f * u
            snapshot.state == CompanionState.WALK -> sin(walkCycleRad) * 5.2f * u
            snapshot.state == CompanionState.CLIMB_LADDER -> sin(walkCycleRad) * 4.2f * u
            else -> 0f
        }
        val pedalLiftBack = if (act == GroundActivityType.BICYCLE) -sin(bikeWheelRad) * 2.8f * u else 0f
        val pedalLiftFront = if (act == GroundActivityType.BICYCLE) sin(bikeWheelRad) * 2.8f * u else 0f
        val dropTuckY = if (snapshot.state == CompanionState.DROP_DOWN) -2.4f * u else 0f

        drawFootAndLeg(
            canvas = canvas,
            footX = -3.0f * u - stride,
            footBottomY = dropTuckY + pedalLiftBack,
            paint = furShadePaint,
            u = u
        )

        canvas.drawOval(-7.4f * u, -22.5f * u, 6.8f * u, -5.5f * u, furWhitePaint)
        canvas.drawOval(-7.2f * u, -16.5f * u, -3.2f * u, -10.5f * u, darkInkPaint)
        canvas.drawOval(-7.4f * u, -22.5f * u, 6.8f * u, -5.5f * u, outlinePaint)

        drawFootAndLeg(
            canvas = canvas,
            footX = 2.6f * u + stride,
            footBottomY = dropTuckY + pedalLiftFront,
            paint = furWhitePaint,
            u = u
        )
    }

    private fun drawFootAndLeg(
        canvas: Canvas,
        footX: Float,
        footBottomY: Float,
        paint: Paint,
        u: Float
    ) {
        canvas.drawRoundRect(
            footX - 2.4f * u,
            -8.2f * u + footBottomY,
            footX + 2.4f * u,
            -1.2f * u + footBottomY,
            2.2f * u,
            2.2f * u,
            paint
        )
        canvas.drawRoundRect(
            footX - 2.4f * u,
            -8.2f * u + footBottomY,
            footX + 2.4f * u,
            -1.2f * u + footBottomY,
            2.2f * u,
            2.2f * u,
            outlinePaint
        )
        canvas.drawOval(
            footX - 2.4f * u,
            -3.8f * u + footBottomY,
            footX + 5.2f * u,
            footBottomY,
            paint
        )
        canvas.drawOval(
            footX - 2.4f * u,
            -3.8f * u + footBottomY,
            footX + 5.2f * u,
            footBottomY,
            outlinePaint
        )
    }

    private fun drawCollarHeadAndFrontArm(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        act: GroundActivityType,
        u: Float
    ) {
        canvas.drawRoundRect(-6.8f * u, -23.8f * u, 5.8f * u, -19.2f * u, 2.4f * u, 2.4f * u, collarRedPaint)
        canvas.drawRoundRect(-6.8f * u, -23.8f * u, 5.8f * u, -19.2f * u, 2.4f * u, 2.4f * u, outlinePaint)

        canvas.save()
        when {
            snapshot.state == CompanionState.WAVE -> {
                canvas.translate(3.5f * u, -19.5f * u)
                val waveDeg = -132f + sin(snapshot.stateTimeSec * 10.5f) * 24f
                canvas.rotate(waveDeg)
                drawArmSegment(canvas, 10.2f * u, u)
            }
            snapshot.state == CompanionState.CLIMB_LADDER -> {
                canvas.translate(3.2f * u, -20.2f * u)
                val reachDeg = -112f + cos(walkCycleRad) * 26f
                canvas.rotate(reachDeg)
                drawArmSegment(canvas, 9.6f * u, u)
            }
            act == GroundActivityType.BICYCLE -> {
                canvas.translate(2.5f * u, -19.5f * u)
                canvas.rotate(-68f)
                drawArmSegment(canvas, 10.0f * u, u)
            }
            act == GroundActivityType.BASKETBALL -> {
                val cycle = (snapshot.stateTimeSec - 1.0f).coerceAtLeast(0f) % 3.4f
                val armDeg = when {
                    snapshot.stateTimeSec < 1.0f -> -78f
                    cycle < 1.35f -> -58f + sin(cycle * 18.4f) * 22f
                    cycle < 2.0f -> -138f
                    else -> -45f
                }
                canvas.translate(2.8f * u, -19.2f * u)
                canvas.rotate(armDeg)
                drawArmSegment(canvas, 9.8f * u, u)
            }
            act == GroundActivityType.READING_LAMP -> {
                val t = snapshot.stateTimeSec
                val armDeg = if (t in 1.15f..1.85f) -125f else -58f
                canvas.translate(2.2f * u, -18.5f * u)
                canvas.rotate(armDeg)
                drawArmSegment(canvas, 9.2f * u, u)
            }
            act == GroundActivityType.CAMPFIRE -> {
                canvas.translate(2.2f * u, -18.2f * u)
                canvas.rotate(-66f)
                drawArmSegment(canvas, 9.0f * u, u)
            }
            else -> {
                val armSwing = if (snapshot.state == CompanionState.WALK) -sin(walkCycleRad) * 26f else 8f
                canvas.translate(-0.5f * u, -18.8f * u)
                canvas.rotate(armSwing)
                drawArmSegment(canvas, 8.8f * u, u)
            }
        }
        canvas.restore()

        val headTiltDeg = when {
            snapshot.state == CompanionState.CLIMB_LADDER -> -14f
            snapshot.state == CompanionState.WAVE -> -5f + sin(snapshot.stateTimeSec * 5f) * 3f
            act == GroundActivityType.READING_LAMP && snapshot.stateTimeSec > 1.9f ->
                12f + sin(snapshot.stateTimeSec * 2.8f) * 2.5f
            act == GroundActivityType.BASKETBALL -> -12f
            act == GroundActivityType.BONK_FALL && snapshot.stateTimeSec > 2.4f ->
                sin(snapshot.stateTimeSec * 28f) * 10f
            else -> 0f
        }

        canvas.save()
        canvas.translate(-0.5f * u, -23.5f * u)
        canvas.rotate(headTiltDeg)

        if (snapshot.state == CompanionState.WAVE) {
            canvas.drawOval(-10.5f * u, -18.5f * u, 10.5f * u, 1.2f * u, furWhitePaint)
            canvas.drawOval(-10.5f * u, -18.5f * u, 10.5f * u, 1.2f * u, outlinePaint)

            canvas.drawOval(-4.2f * u, -10.5f * u, 8.8f * u, -0.5f * u, furWhitePaint)
            canvas.drawOval(-4.2f * u, -10.5f * u, 8.8f * u, -0.5f * u, outlinePaint)
            canvas.drawOval(-4.0f * u, -11.2f * u, 6.2f * u, -2.5f * u, furWhitePaint)

            canvas.drawOval(4.2f * u, -8.8f * u, 8.4f * u, -5.2f * u, darkInkPaint)

            canvas.drawArc(-5.0f * u, -12.8f * u, -1.2f * u, -9.8f * u, 195f, 150f, false, outlinePaint)
            canvas.drawArc(0.8f * u, -12.8f * u, 4.4f * u, -9.8f * u, 195f, 150f, false, outlinePaint)

            smilePath.reset()
            smilePath.moveTo(-1.8f * u, -4.2f * u)
            smilePath.quadTo(2.2f * u, -1.2f * u, 5.8f * u, -3.8f * u)
            canvas.drawPath(smilePath, outlinePaint)

            canvas.drawArc(-10.8f * u, -19.5f * u, 10.8f * u, -4.5f * u, 175f, 190f, true, capLeatherPaint)
            canvas.drawArc(-10.8f * u, -19.5f * u, 10.8f * u, -4.5f * u, 175f, 190f, true, outlinePaint)

            drawGoggleLens(canvas, -6.5f * u, -17.5f * u, -0.5f * u, -13.0f * u, u)
            drawGoggleLens(canvas, 0.2f * u, -17.5f * u, 6.2f * u, -13.0f * u, u)

            canvas.drawOval(-12.8f * u, -11.5f * u, -7.5f * u, 0.5f * u, darkInkPaint)
            canvas.drawOval(-12.8f * u, -11.5f * u, -7.5f * u, 0.5f * u, outlinePaint)
        } else {
            canvas.drawOval(-9.8f * u, -18.5f * u, 6.2f * u, 0.8f * u, furWhitePaint)
            canvas.drawOval(-9.8f * u, -18.5f * u, 6.2f * u, 0.8f * u, outlinePaint)

            canvas.drawRoundRect(1.0f * u, -13.2f * u, 14.2f * u, -3.0f * u, 4.8f * u, 4.8f * u, furWhitePaint)
            canvas.drawRoundRect(1.0f * u, -13.2f * u, 14.2f * u, -3.0f * u, 4.8f * u, 4.8f * u, outlinePaint)
            canvas.drawOval(-2.2f * u, -14.2f * u, 5.5f * u, -2.5f * u, furWhitePaint)

            canvas.drawOval(11.6f * u, -12.6f * u, 15.8f * u, -8.8f * u, darkInkPaint)

            val isDizzy = act == GroundActivityType.BONK_FALL && snapshot.stateTimeSec in 0.15f..2.1f
            if (isDizzy) {
                canvas.drawLine(1.0f * u, -13.6f * u, 4.0f * u, -10.6f * u, outlinePaint)
                canvas.drawLine(4.0f * u, -13.6f * u, 1.0f * u, -10.6f * u, outlinePaint)
            } else {
                canvas.drawOval(1.6f * u, -13.4f * u, 3.6f * u, -10.8f * u, darkInkPaint)
            }

            smilePath.reset()
            smilePath.moveTo(3.5f * u, -5.6f * u)
            smilePath.quadTo(7.5f * u, -4.0f * u, 10.2f * u, -5.8f * u)
            canvas.drawPath(smilePath, outlinePaint)

            if (act == GroundActivityType.READING_LAMP && snapshot.stateTimeSec >= 1.45f) {
                canvas.drawCircle(4.4f * u, -11.4f * u, 2.7f * u, glassesLensPaint)
                canvas.drawCircle(4.4f * u, -11.4f * u, 2.7f * u, glassesWirePaint)
                canvas.drawLine(-2.0f * u, -12.2f * u, 1.8f * u, -11.6f * u, glassesWirePaint)
            }

            canvas.drawArc(-10.2f * u, -19.2f * u, 6.4f * u, -5.0f * u, 162f, 202f, true, capLeatherPaint)
            canvas.drawArc(-10.2f * u, -19.2f * u, 6.4f * u, -5.0f * u, 162f, 202f, true, outlinePaint)
            canvas.drawRoundRect(-5.2f * u, -12.5f * u, -0.2f * u, -4.2f * u, 2.2f * u, 2.2f * u, capFlapPaint)
            canvas.drawRoundRect(-5.2f * u, -12.5f * u, -0.2f * u, -4.2f * u, 2.2f * u, 2.2f * u, outlinePaint)

            drawGoggleLens(canvas, 0.2f * u, -18.4f * u, 6.8f * u, -13.6f * u, u)

            val earSwingDeg = when {
                act == GroundActivityType.BICYCLE -> 54f + sin(bikeWheelRad * 2f) * 8f
                snapshot.state == CompanionState.DROP_DOWN -> -65f
                snapshot.state == CompanionState.WALK -> 12f + sin(walkCycleRad) * 14f
                snapshot.state == CompanionState.CLIMB_LADDER -> 18f
                else -> 6f + sin(animClockSec * 2.4f) * 3f
            }
            canvas.save()
            canvas.translate(-4.2f * u, -9.8f * u)
            canvas.rotate(earSwingDeg)
            earPath.reset()
            earPath.addOval(-3.4f * u, -1.0f * u, 3.0f * u, 11.2f * u, Path.Direction.CW)
            canvas.drawPath(earPath, darkInkPaint)
            canvas.drawPath(earPath, outlinePaint)
            canvas.restore()
        }

        canvas.restore()
    }

    private fun drawArmSegment(canvas: Canvas, lengthPx: Float, u: Float) {
        canvas.drawRoundRect(-2.1f * u, 0f, 2.1f * u, lengthPx, 2.1f * u, 2.1f * u, furWhitePaint)
        canvas.drawRoundRect(-2.1f * u, 0f, 2.1f * u, lengthPx, 2.1f * u, 2.1f * u, outlinePaint)
    }

    private fun drawGoggleLens(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        u: Float
    ) {
        canvas.drawRoundRect(left, top, right, bottom, 1.6f * u, 1.6f * u, brassPaint)
        canvas.drawRoundRect(left, top, right, bottom, 1.6f * u, 1.6f * u, outlinePaint)
        val inset = 1.0f * u
        canvas.drawRoundRect(left + inset, top + inset, right - inset, bottom - inset, 1f * u, 1f * u, lensPaint)
    }
}
