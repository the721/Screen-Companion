package com.screencompanions.app.characters.aviator

import android.graphics.Canvas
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
        subtitle = "Illustrated Beagle aviator — 6-act Plane Builder story, red biplane, roadster & camp/sport scenes",
        widthDp = 46f,
        heightDp = 50f,
        walkSpeedDpPerSec = 56f,
        climbSpeedDpPerSec = 52f,
        idleWeight = 0.38f,
        walkWeight = 0.46f,
        waveWeight = 0.16f,
        supportsSpecialEvent = true,
        specialEventLabel = "Build & Fly Plane"
    )

    override fun createController(): CharacterVisualController {
        return AviatorVisualController()
    }
}

private class AviatorVisualController : CharacterVisualController {

    private val rig = AceCartoonRig()
    private val biplane = BiplaneEvent(rig)
    private val convertible = ConvertibleEvent(rig)
    private val activities = AviatorActivities()
    private val scarf = ScarfPhysics(nodeCount = 6)

    // PlaneBuilderStory will be wired in Steps 4 & 5
    private var storyController: PlaneBuilderStory? = null

    override val specialEvent: SpecialEventController = biplane
    override val convertibleEvent: SpecialEventController = convertible
    override val planeStoryEvent: SpecialEventController?
        get() {
            if (storyController == null) {
                storyController = PlaneBuilderStory(rig)
            }
            return storyController
        }

    private var animClockSec: Float = 0f
    private var walkCycleRad: Float = 0f
    private var bikeWheelRad: Float = 0f
    private var lastScreenWidthPx: Int = 1080
    private var lastFloorY: Float = 2200f

    override fun onHiddenReset() {
        scarf.reset()
        biplane.reset()
        convertible.reset()
        storyController?.reset()
    }

    override fun update(
        dt: Float,
        snapshot: ActorSnapshot,
        metrics: ScreenMetrics,
        scale: Float
    ) {
        if (snapshot.state == CompanionState.SPECIAL_EVENT ||
            snapshot.state == CompanionState.CONVERTIBLE_EVENT ||
            snapshot.state == CompanionState.PLANE_STORY_EVENT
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
                val speedRatio = (abs(snapshot.vx) / (56f * d)).coerceIn(0.55f, 2.2f)
                walkCycleRad = (walkCycleRad + dt * 11.8f * speedRatio) % (Math.PI.toFloat() * 2f)
            }
            snapshot.state == CompanionState.CLIMB_LADDER -> {
                walkCycleRad = (walkCycleRad + dt * 13.0f) % (Math.PI.toFloat() * 2f)
            }
            snapshot.state == CompanionState.GROUND_ACTIVITY &&
                snapshot.activityType == GroundActivityType.BICYCLE -> {
                val speedRatio = (abs(snapshot.vx) / (78f * d)).coerceIn(0.45f, 1.4f)
                bikeWheelRad = (bikeWheelRad + dt * 13.2f * speedRatio) % (Math.PI.toFloat() * 2f)
                walkCycleRad = bikeWheelRad
            }
            snapshot.state == CompanionState.GROUND_ACTIVITY &&
                snapshot.activityType == GroundActivityType.BONK_FALL &&
                abs(snapshot.vx) > 4f -> {
                val speedRatio = (abs(snapshot.vx) / (56f * d)).coerceIn(0.45f, 1.8f)
                walkCycleRad = (walkCycleRad + dt * 12.2f * speedRatio) % (Math.PI.toFloat() * 2f)
            }
        }

        val poseOffsetY = computePoseVerticalOffset(snapshot, u)
        val bonkCycle = snapshot.stateTimeSec % 32f
        val isTumbledBack = snapshot.state == CompanionState.GROUND_ACTIVITY &&
            snapshot.activityType == GroundActivityType.BONK_FALL &&
            bonkCycle in 4.75f..15.8f

        val isThreeQuarterFront = shouldUseThreeQuarterHead(snapshot)

        val collarLocalX = when {
            isTumbledBack -> -12.5f * u
            isThreeQuarterFront -> -1.2f * u
            snapshot.state == CompanionState.GROUND_ACTIVITY &&
                snapshot.activityType == GroundActivityType.BICYCLE -> -3.8f * u
            else -> -2.2f * u
        }

        val collarLocalY = when {
            isTumbledBack -> -6.5f * u
            else -> -21.2f * u + poseOffsetY
        }

        val collarWorldX = snapshot.x + snapshot.facing * collarLocalX
        val collarWorldY = snapshot.y + collarLocalY

        val windDpPerSec = when {
            snapshot.state == CompanionState.GROUND_ACTIVITY &&
                snapshot.activityType == GroundActivityType.BICYCLE -> 94f
            snapshot.state == CompanionState.DROP_DOWN -> 68f
            abs(snapshot.vx) > 10f -> 58f
            snapshot.state == CompanionState.CLIMB_LADDER -> 44f
            else -> 32f
        }

        scarf.update(
            dt = dt,
            anchorX = collarWorldX,
            anchorY = collarWorldY,
            trailingDir = -snapshot.facing,
            density = d,
            scale = scale,
            windStrengthDpPerSec = windDpPerSec,
            segmentLengthDp = 4.5f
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
        rig.syncStrokeWidths(u)

        val ladder = snapshot.ladderInfo
        val act = if (snapshot.state == CompanionState.GROUND_ACTIVITY) {
            snapshot.activityType
        } else {
            GroundActivityType.NONE
        }

        // 1. Standing wooden ladder behind Ace while climbing
        if (ladder != null && !ladder.isCarried) {
            activities.drawLadder(canvas, ladder, snapshot, lastFloorY, u)
        }

        // 2. Soft comic ground contact shadow
        if (snapshot.isGrounded) {
            val shadowHalfW = if (act == GroundActivityType.BICYCLE) 22f * u else 12.2f * u
            canvas.drawOval(
                snapshot.x - shadowHalfW,
                snapshot.y - 2.6f * u,
                snapshot.x + shadowHalfW,
                snapshot.y + 2.5f * u,
                rig.contactShadowPaint
            )
        }

        // 3. Background scene props (red cruiser bike, brass floor lamp + warm cone)
        when (act) {
            GroundActivityType.BICYCLE -> activities.drawBicycle(canvas, snapshot, bikeWheelRad, u)
            GroundActivityType.READING_LAMP ->
                activities.drawReadingLampAndBook(canvas, snapshot, u, drawBookOnly = false)
            GroundActivityType.CAMPFIRE ->
                activities.drawCampfireScene(canvas, snapshot, u, backgroundLayer = true)
            else -> Unit
        }

        val poseOffsetY = computePoseVerticalOffset(snapshot, u)
        val bodyRotationDeg = computeBodyRotationDeg(snapshot)
        val isSeated = act == GroundActivityType.CAMPFIRE || act == GroundActivityType.READING_LAMP

        // 4. Ace's illustrated tail, legs, paws & cel-shaded torso
        canvas.save()
        canvas.translate(snapshot.x, snapshot.y + poseOffsetY)
        canvas.scale(snapshot.facing.toFloat(), 1f)
        if (bodyRotationDeg != 0f) {
            canvas.rotate(bodyRotationDeg, 0f, -8f * u)
        }
        drawBodyAndBackArm(canvas, snapshot, act, isSeated, u)
        canvas.restore()

        // 5. Billowing cloth-shaded red aviator scarf ribbon
        scarf.draw(canvas, density = d, scale = scale, baseHalfWidthDp = 2.8f)

        // 6. Carried wooden ladder tucked under Ace's arm when walking from screen edge
        if (ladder != null && ladder.isCarried) {
            activities.drawLadder(canvas, ladder, snapshot, lastFloorY, u)
        }

        // 7. Snug red scarf collar, expressive illustrated head, helmet, goggles & front arm
        canvas.save()
        canvas.translate(snapshot.x, snapshot.y + poseOffsetY)
        canvas.scale(snapshot.facing.toFloat(), 1f)
        if (bodyRotationDeg != 0f) {
            canvas.rotate(bodyRotationDeg, 0f, -8f * u)
        }
        drawCollarHeadAndFrontArm(canvas, snapshot, act, u)
        canvas.restore()

        // 8. Foreground scene props (campfire + marshmallow, open book, tall basketball hoop, bonk stars)
        when (act) {
            GroundActivityType.CAMPFIRE -> activities.drawCampfireScene(canvas, snapshot, u, backgroundLayer = false)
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

    private fun shouldUseThreeQuarterHead(snapshot: ActorSnapshot): Boolean {
        if (snapshot.state == CompanionState.WAVE || snapshot.state == CompanionState.PERCH_SHORTCUT) {
            return true
        }
        if (snapshot.state == CompanionState.IDLE && (snapshot.stateTimeSec % 6f) < 3.5f) {
            return true
        }
        // Matches 1000026105.jpg where Ace sits facing 3/4-front wearing glasses reading his green book!
        if (snapshot.state == CompanionState.GROUND_ACTIVITY &&
            snapshot.activityType == GroundActivityType.READING_LAMP &&
            snapshot.stateTimeSec >= 1.6f
        ) {
            return true
        }
        return false
    }

    private fun computePoseVerticalOffset(snapshot: ActorSnapshot, u: Float): Float {
        if (snapshot.state == CompanionState.GROUND_ACTIVITY) {
            return when (snapshot.activityType) {
                GroundActivityType.BICYCLE -> -9.6f * u + sin(bikeWheelRad * 2f) * 0.7f * u
                GroundActivityType.CAMPFIRE -> -3.2f * u
                GroundActivityType.READING_LAMP -> 0.5f * u
                GroundActivityType.BASKETBALL ->
                    activities.computeBasketballJumpOffset(snapshot.stateTimeSec, u)
                GroundActivityType.BONK_FALL -> {
                    val bonkCycle = snapshot.stateTimeSec % 32f
                    if (bonkCycle < 4.5f || bonkCycle >= 18.0f) {
                        -abs(sin(walkCycleRad)) * 2.2f * u
                    } else {
                        0f
                    }
                }
                GroundActivityType.NONE -> 0f
            }
        }
        return when (snapshot.state) {
            CompanionState.WALK -> -abs(sin(walkCycleRad)) * 2.3f * u
            CompanionState.IDLE,
            CompanionState.WAVE,
            CompanionState.PERCH_SHORTCUT -> sin(animClockSec * 2.8f) * 0.65f * u
            else -> 0f
        }
    }

    private fun computeBodyRotationDeg(snapshot: ActorSnapshot): Float {
        if (snapshot.state != CompanionState.GROUND_ACTIVITY ||
            snapshot.activityType != GroundActivityType.BONK_FALL
        ) {
            return 0f
        }
        val cycle = snapshot.stateTimeSec % 32f
        return when {
            cycle < 4.5f -> 0f
            cycle < 4.82f -> -((cycle - 4.5f) / 0.32f) * 86f
            cycle < 15.6f -> -86f + sin(cycle * 8.5f) * 2.8f
            cycle < 16.4f -> -86f * (1f - (cycle - 15.6f) / 0.80f)
            else -> 0f
        }
    }

    private fun drawBodyAndBackArm(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        act: GroundActivityType,
        isSeated: Boolean,
        u: Float
    ) {
        val wagFast = snapshot.state == CompanionState.WAVE ||
            snapshot.state == CompanionState.PERCH_SHORTCUT ||
            snapshot.state == CompanionState.CLIMB_LADDER
        val tailAngle = -26f + sin(animClockSec * (if (wagFast) 14f else 6.5f)) * 18f

        val isWalkingNow = snapshot.state == CompanionState.WALK ||
            (act == GroundActivityType.BONK_FALL && abs(snapshot.vx) > 4f)

        val stride = when {
            act == GroundActivityType.BICYCLE -> cos(bikeWheelRad) * 3.8f * u
            isWalkingNow -> sin(walkCycleRad) * 5.2f * u
            snapshot.state == CompanionState.CLIMB_LADDER -> sin(walkCycleRad) * 4.2f * u
            else -> 0f
        }

        val backFootLiftY = when {
            act == GroundActivityType.BICYCLE -> -sin(bikeWheelRad) * 2.8f * u
            snapshot.state == CompanionState.DROP_DOWN -> -2.4f * u
            isWalkingNow -> (-cos(walkCycleRad)).coerceAtLeast(0f) * -2.2f * u
            else -> 0f
        }
        val frontFootLiftY = when {
            act == GroundActivityType.BICYCLE -> sin(bikeWheelRad) * 2.8f * u
            snapshot.state == CompanionState.DROP_DOWN -> -2.4f * u
            isWalkingNow -> (cos(walkCycleRad)).coerceAtLeast(0f) * -2.2f * u
            else -> 0f
        }

        // Back arm swing for natural 2-arm comic depth when walking or reading
        if (isWalkingNow) {
            canvas.save()
            canvas.translate(0.5f * u, -18.8f * u)
            canvas.rotate(sin(walkCycleRad) * 24f)
            rig.drawCartoonArm(canvas, lengthPx = 8.4f * u, u = u, shaded = true)
            canvas.restore()
        } else if (act == GroundActivityType.READING_LAMP && snapshot.stateTimeSec >= 1.7f) {
            canvas.save()
            canvas.translate(-4.6f * u, -18.2f * u)
            canvas.rotate(-34f)
            rig.drawCartoonArm(canvas, lengthPx = 8.4f * u, u = u, shaded = true)
            canvas.restore()
        }

        rig.drawTorsoAndLegs(
            canvas = canvas,
            u = u,
            isSeated = isSeated,
            stridePx = stride,
            backFootLiftY = backFootLiftY,
            frontFootLiftY = frontFootLiftY,
            tailAngleDeg = tailAngle
        )
    }

    private fun drawCollarHeadAndFrontArm(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        act: GroundActivityType,
        u: Float
    ) {
        rig.drawScarfCollar(canvas, neckCenterY = -21.4f * u, u = u)

        val isWalkingNow = snapshot.state == CompanionState.WALK ||
            (act == GroundActivityType.BONK_FALL && abs(snapshot.vx) > 4f)

        // Front arm tailored to each scene
        canvas.save()
        when {
            snapshot.state == CompanionState.WAVE -> {
                canvas.translate(4.2f * u, -19.5f * u)
                val waveDeg = -134f + sin(snapshot.stateTimeSec * 10.5f) * 24f
                canvas.rotate(waveDeg)
                rig.drawCartoonArm(canvas, lengthPx = 10.0f * u, u = u)
            }
            snapshot.state == CompanionState.CLIMB_LADDER -> {
                canvas.translate(3.0f * u, -20.2f * u)
                val reachDeg = -114f + cos(walkCycleRad) * 26f
                canvas.rotate(reachDeg)
                rig.drawCartoonArm(canvas, lengthPx = 9.6f * u, u = u)
            }
            act == GroundActivityType.BICYCLE -> {
                canvas.translate(2.6f * u, -19.5f * u)
                canvas.rotate(-68f)
                rig.drawCartoonArm(canvas, lengthPx = 9.8f * u, u = u)
            }
            act == GroundActivityType.BASKETBALL -> {
                val cycle = (snapshot.stateTimeSec - 1.0f).coerceAtLeast(0f) % 4.2f
                val armDeg = when {
                    snapshot.stateTimeSec < 1.0f -> -78f
                    cycle < 1.65f -> -58f + sin(cycle * 16.5f) * 22f
                    cycle < 2.45f -> -140f
                    else -> -46f
                }
                canvas.translate(2.8f * u, -19.2f * u)
                canvas.rotate(armDeg)
                rig.drawCartoonArm(canvas, lengthPx = 9.8f * u, u = u)
            }
            act == GroundActivityType.READING_LAMP -> {
                val t = snapshot.stateTimeSec
                val armDeg = if (t in 1.15f..1.85f) -125f else 34f
                val shoulderX = if (t >= 1.6f) 4.6f * u else 2.2f * u
                canvas.translate(shoulderX, -18.2f * u)
                canvas.rotate(armDeg)
                rig.drawCartoonArm(canvas, lengthPx = 8.6f * u, u = u)
            }
            act == GroundActivityType.CAMPFIRE -> {
                canvas.translate(2.2f * u, -18.2f * u)
                canvas.rotate(-68f)
                rig.drawCartoonArm(canvas, lengthPx = 9.0f * u, u = u)
            }
            else -> {
                val armSwing = if (isWalkingNow) -sin(walkCycleRad) * 26f else 10f
                canvas.translate(-0.4f * u, -18.8f * u)
                canvas.rotate(armSwing)
                rig.drawCartoonArm(canvas, lengthPx = 8.8f * u, u = u)
            }
        }
        canvas.restore()

        val bonkCycle = snapshot.stateTimeSec % 32f
        val headTiltDeg = when {
            snapshot.state == CompanionState.CLIMB_LADDER -> -14f
            snapshot.state == CompanionState.WAVE -> -4f + sin(snapshot.stateTimeSec * 5f) * 3.5f
            act == GroundActivityType.READING_LAMP && snapshot.stateTimeSec > 1.8f ->
                8f + sin(snapshot.stateTimeSec * 2.4f) * 2.0f
            act == GroundActivityType.BASKETBALL -> -12f
            act == GroundActivityType.BONK_FALL && bonkCycle in 16.4f..18.0f ->
                sin(snapshot.stateTimeSec * 26f) * 10f
            else -> 0f
        }

        val expression = when {
            snapshot.state == CompanionState.WAVE -> AceExpression.BIG_GRIN
            act == GroundActivityType.BONK_FALL && bonkCycle in 4.55f..16.2f -> AceExpression.DIZZY_BONK
            act == GroundActivityType.READING_LAMP && snapshot.stateTimeSec >= 1.5f -> AceExpression.FOCUSED_READ
            act == GroundActivityType.BASKETBALL -> AceExpression.BIG_GRIN
            act == GroundActivityType.BICYCLE -> AceExpression.PROUD_PILOT
            else -> AceExpression.CHEERFUL
        }

        val earSwingDeg = when {
            act == GroundActivityType.BICYCLE -> 52f + sin(bikeWheelRad * 2f) * 8f
            snapshot.state == CompanionState.DROP_DOWN -> -58f
            isWalkingNow -> 14f + sin(walkCycleRad) * 14f
            snapshot.state == CompanionState.CLIMB_LADDER -> 18f
            else -> 6f + sin(animClockSec * 2.4f) * 3f
        }

        val wearGlasses = act == GroundActivityType.READING_LAMP &&
            snapshot.stateTimeSec in 1.45f..(snapshot.stateDurationSec - 1.2f)

        canvas.save()
        canvas.translate(-0.4f * u, -23.4f * u)
        canvas.rotate(headTiltDeg)
        rig.drawIllustratedHead(
            canvas = canvas,
            u = u,
            threeQuarterFront = shouldUseThreeQuarterHead(snapshot),
            expression = expression,
            earSwingDeg = earSwingDeg,
            wearReadingGlasses = wearGlasses,
            gogglesOverEyes = false
        )
        canvas.restore()
    }
}
