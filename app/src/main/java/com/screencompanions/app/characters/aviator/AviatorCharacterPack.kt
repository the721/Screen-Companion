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
import kotlin.math.sqrt

class AviatorCharacterPack : CharacterPack {

    override val manifest = CharacterManifest(
        id = "ace_aviator",
        displayName = "Ace",
        subtitle = "3D volumetric Beagle aviator — 6-act Plane Builder story, scarlet biplane, roadster & camp/sport scenes",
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
    private val activities = AviatorActivities(rig.materials)
    private val scarf = ScarfPhysics(nodeCount = 7)
    private val pose = AcePose3D()

    private var storyController: PlaneBuilderStory? = null
    private var runwayFlightController: RunwayFlightEvent? = null
    private var campfireStoryController: CampfireStoryEvent? = null
    private var iconVillageController: IconVillageStoryEvent? = null
    private var winterIceClimbController: WinterIceClimbStoryEvent? = null
    private var wildernessMountainController: WildernessMountainStoryEvent? = null
    private var crackRepairController: CrackRepairScaffoldEvent? = null

    override val specialEvent: SpecialEventController = biplane
    override val convertibleEvent: SpecialEventController = convertible
    override val planeStoryEvent: SpecialEventController?
        get() {
            if (storyController == null) {
                storyController = PlaneBuilderStory(rig)
            }
            return storyController
        }
    override val runwayFlightEvent: SpecialEventController?
        get() {
            if (runwayFlightController == null) {
                runwayFlightController = RunwayFlightEvent(rig)
            }
            return runwayFlightController
        }
    override val campfireStoryEvent: SpecialEventController?
        get() {
            if (campfireStoryController == null) {
                campfireStoryController = CampfireStoryEvent(rig)
            }
            return campfireStoryController
        }
    override val iconVillageStoryEvent: SpecialEventController?
        get() {
            if (iconVillageController == null) {
                iconVillageController = IconVillageStoryEvent(rig)
            }
            return iconVillageController
        }
    override val winterIceClimbEvent: SpecialEventController?
        get() {
            if (winterIceClimbController == null) {
                winterIceClimbController = WinterIceClimbStoryEvent(rig)
            }
            return winterIceClimbController
        }
    override val wildernessMountainEvent: SpecialEventController?
        get() {
            if (wildernessMountainController == null) {
                wildernessMountainController = WildernessMountainStoryEvent(rig)
            }
            return wildernessMountainController
        }
    override val crackRepairScaffoldEvent: SpecialEventController?
        get() {
            if (crackRepairController == null) {
                crackRepairController = CrackRepairScaffoldEvent(rig)
            }
            return crackRepairController
        }

    // Spring-driven continuous 3D orientation & squash-stretch
    private val bodyYawSpring = SpringScalar(74f)
    private val headYawSpring = SpringScalar(74f)
    private val headPitchSpring = SpringScalar(0f)
    private val headRollSpring = SpringScalar(0f)
    private val torsoLeanSpring = SpringScalar(0f)
    private val squashYSpring = SpringScalar(1f)

    private var animClockSec: Float = 0f
    private var walkCycleRad: Float = 0f
    private var bikeWheelRad: Float = 0f
    private var blinkTimerSec: Float = 2.6f
    private var blinkPulseSec: Float = -1f
    private var wasAirborne: Boolean = false
    private var lastScreenWidthPx: Int = 1080
    private var lastFloorY: Float = 2200f

    override fun onHiddenReset() {
        scarf.reset()
        biplane.reset()
        convertible.reset()
        storyController?.reset()
        runwayFlightController?.reset()
        campfireStoryController?.reset()
        winterIceClimbController?.reset()
        wildernessMountainController?.reset()
        crackRepairController?.reset()
        if (iconVillageController?.isPausedForResume() != true) {
            iconVillageController?.reset()
        }
        bodyYawSpring.snap(74f)
        headYawSpring.snap(74f)
        headPitchSpring.snap(0f)
        headRollSpring.snap(0f)
        torsoLeanSpring.snap(0f)
        squashYSpring.snap(1f)
        wasAirborne = false
    }

    override fun update(
        dt: Float,
        snapshot: ActorSnapshot,
        metrics: ScreenMetrics,
        scale: Float
    ) {
        if (snapshot.state == CompanionState.SPECIAL_EVENT ||
            snapshot.state == CompanionState.CONVERTIBLE_EVENT ||
            snapshot.state == CompanionState.PLANE_STORY_EVENT ||
            snapshot.state == CompanionState.RUNWAY_FLIGHT_EVENT ||
            snapshot.state == CompanionState.CAMPFIRE_STORY_EVENT ||
            snapshot.state == CompanionState.ICON_VILLAGE_STORY_EVENT ||
            snapshot.state == CompanionState.WINTER_ICE_CLIMB_EVENT ||
            snapshot.state == CompanionState.WILDERNESS_MOUNTAIN_EVENT ||
            snapshot.state == CompanionState.CRACK_REPAIR_SCAFFOLD_EVENT
        ) {
            return
        }

        val d = metrics.density.coerceAtLeast(1f)
        val u = d * scale
        lastScreenWidthPx = metrics.widthPx
        lastFloorY = metrics.floorY

        animClockSec = (animClockSec + dt) % 3600f

        // Natural periodic blink cycle
        blinkTimerSec -= dt
        if (blinkTimerSec <= 0f) {
            blinkTimerSec = 3.2f + (animClockSec % 2.1f)
            blinkPulseSec = 0f
        }
        var blinkAmount = 0f
        if (blinkPulseSec >= 0f) {
            blinkPulseSec += dt
            if (blinkPulseSec >= 0.15f) {
                blinkPulseSec = -1f
            } else {
                blinkAmount = sin((blinkPulseSec / 0.15f) * Math.PI.toFloat()).coerceIn(0f, 1f)
            }
        }

        when {
            snapshot.state == CompanionState.WALK || snapshot.state == CompanionState.EXITING -> {
                val speedRatio = (abs(snapshot.vx) / (56f * d)).coerceIn(0.55f, 2.2f)
                walkCycleRad = (walkCycleRad + dt * 11.8f * speedRatio) % (Math.PI.toFloat() * 2f)
            }
            snapshot.state == CompanionState.FETCH_LADDER || snapshot.state == CompanionState.CARRY_LADDER -> {
                val speedRatio = (abs(snapshot.vx) / (56f * d)).coerceIn(0.55f, 2.0f)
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

        // Detect landing impact for cushioned squash-and-stretch
        val isDropping = snapshot.state == CompanionState.DROP_DOWN
        if (wasAirborne && !isDropping && snapshot.isGrounded) {
            squashYSpring.snap(0.84f)
        }
        wasAirborne = isDropping

        val act = if (snapshot.state == CompanionState.GROUND_ACTIVITY) {
            snapshot.activityType
        } else {
            GroundActivityType.NONE
        }
        val bonkCycle = snapshot.stateTimeSec % 32f
        val isTumbledBack = act == GroundActivityType.BONK_FALL && bonkCycle in 4.75f..15.8f
        val isBonkImpact = act == GroundActivityType.BONK_FALL && bonkCycle in 4.50f..4.82f
        if (isBonkImpact) {
            squashYSpring.snap(0.84f)
        }

        val isWalkingNow = snapshot.state == CompanionState.WALK ||
            snapshot.state == CompanionState.FETCH_LADDER ||
            snapshot.state == CompanionState.CARRY_LADDER ||
            snapshot.state == CompanionState.EXITING ||
            (act == GroundActivityType.BONK_FALL && abs(snapshot.vx) > 4f)

        val faceSign = if (snapshot.facing >= 0) 1f else -1f

        // Compute natural 3D target orientations for body & head
        var targetBodyYaw = faceSign * 74f
        var targetHeadYaw = faceSign * 64f
        var targetHeadPitch = 0f
        var targetHeadRoll = 0f
        var targetLean = 0f
        var targetSquashY = 1f

        when {
            snapshot.state == CompanionState.WAVE -> {
                targetBodyYaw = faceSign * 18f
                targetHeadYaw = 0f
                targetHeadPitch = -3f
                targetHeadRoll = -faceSign * 5f
            }
            snapshot.state == CompanionState.CLIMB_LADDER -> {
                // Authentic 3/4 rear/side climbing orientation matching reference picture!
                targetBodyYaw = faceSign * 128f
                targetHeadYaw = faceSign * 94f
                targetHeadPitch = -14f
                targetLean = faceSign * 6f
            }
            snapshot.state == CompanionState.DROP_DOWN -> {
                targetBodyYaw = faceSign * 40f
                targetHeadYaw = faceSign * 24f
                targetHeadPitch = 14f
                targetSquashY = 1.07f
            }
            snapshot.state == CompanionState.IDLE || snapshot.state == CompanionState.PERCH_SHORTCUT -> {
                val lookCycle = sin(animClockSec * 0.9f)
                val bodyCycle = sin(animClockSec * 0.45f)
                targetBodyYaw = faceSign * 28f + bodyCycle * 18f
                targetHeadYaw = faceSign * 16f + lookCycle * 34f
                targetHeadPitch = sin(animClockSec * 1.15f) * 4f
                targetHeadRoll = lookCycle * 5f
                targetSquashY = 1f + sin(animClockSec * 2.8f) * 0.015f
            }
            isWalkingNow -> {
                val twist = sin(walkCycleRad) * 6.5f
                targetBodyYaw = faceSign * 74f + twist
                targetHeadYaw = faceSign * 60f + twist * 0.4f
                targetLean = faceSign * 4.5f
                // Subtle micro-squash on each footstep plant
                targetSquashY = 1f - abs(cos(walkCycleRad)) * 0.03f
            }
            act == GroundActivityType.READING_LAMP -> {
                if (snapshot.stateTimeSec >= 1.55f) {
                    targetBodyYaw = faceSign * 16f
                    targetHeadYaw = faceSign * 8f
                    targetHeadPitch = 13f + sin(snapshot.stateTimeSec * 2.2f) * 2.0f
                    targetHeadRoll = faceSign * 3.5f
                } else {
                    targetBodyYaw = faceSign * 64f
                    targetHeadYaw = faceSign * 52f
                }
            }
            act == GroundActivityType.CAMPFIRE -> {
                targetBodyYaw = faceSign * 54f
                targetHeadYaw = faceSign * 46f
                targetHeadPitch = 4f
            }
            act == GroundActivityType.BASKETBALL -> {
                targetBodyYaw = faceSign * 62f
                targetHeadYaw = faceSign * 54f
                targetHeadPitch = -14f
                val cycle = (snapshot.stateTimeSec - 1.0f).coerceAtLeast(0f) % 4.2f
                if (snapshot.stateTimeSec >= 1.0f && cycle in 1.30f..1.55f) {
                    targetSquashY = 0.87f
                } else if (snapshot.stateTimeSec >= 1.0f && cycle in 1.60f..2.20f) {
                    targetSquashY = 1.08f
                }
            }
            act == GroundActivityType.BICYCLE -> {
                targetBodyYaw = faceSign * 72f
                targetHeadYaw = faceSign * 66f
                targetLean = faceSign * 11f
            }
            act == GroundActivityType.BONK_FALL -> {
                if (isTumbledBack) {
                    targetBodyYaw = faceSign * 64f
                    targetHeadYaw = faceSign * 50f
                } else if (bonkCycle in 16.4f..18.0f) {
                    targetBodyYaw = faceSign * 48f
                    targetHeadYaw = faceSign * 32f + sin(snapshot.stateTimeSec * 22f) * 14f
                    targetHeadRoll = sin(snapshot.stateTimeSec * 26f) * 10f
                }
            }
        }

        val bodyYaw = bodyYawSpring.stepAngleDeg(targetBodyYaw, dt, omega = 7.8f, damping = 0.94f)
        val headYaw = headYawSpring.stepAngleDeg(targetHeadYaw, dt, omega = 9.2f, damping = 0.92f)
        val headPitch = headPitchSpring.step(targetHeadPitch, dt, omega = 12f, damping = 0.9f)
        val headRoll = headRollSpring.step(targetHeadRoll, dt, omega = 12f, damping = 0.9f)
        val torsoLean = torsoLeanSpring.step(targetLean, dt, omega = 11f, damping = 0.9f)
        val squashY = squashYSpring.step(targetSquashY, dt, omega = 16f, damping = 0.72f).coerceIn(0.80f, 1.16f)
        val squashX = (1f / sqrt(squashY)).coerceIn(0.88f, 1.14f)

        // Update reusable AcePose3D
        pose.bodyYawDeg = bodyYaw
        pose.headYawDeg = headYaw
        pose.headPitchDeg = headPitch
        pose.headRollDeg = headRoll
        pose.torsoLeanDeg = torsoLean
        pose.squashX = squashX
        pose.squashY = squashY
        pose.isSeated = act == GroundActivityType.CAMPFIRE || act == GroundActivityType.READING_LAMP
        pose.isAirborne = snapshot.state == CompanionState.DROP_DOWN
        pose.blinkAmount = blinkAmount

        val wagFast = snapshot.state == CompanionState.WAVE ||
            snapshot.state == CompanionState.PERCH_SHORTCUT ||
            snapshot.state == CompanionState.CLIMB_LADDER
        pose.tailWagDeg = -24f + sin(animClockSec * (if (wagFast) 14f else 6.5f)) * 18f

        pose.earSwingDeg = when {
            act == GroundActivityType.BICYCLE -> 50f + sin(bikeWheelRad * 2f) * 8f
            snapshot.state == CompanionState.DROP_DOWN -> -54f
            isWalkingNow -> 14f + sin(walkCycleRad) * 13f
            snapshot.state == CompanionState.CLIMB_LADDER -> 16f
            else -> 6f + sin(animClockSec * 2.4f) * 3f
        }

        pose.expression = when {
            snapshot.state == CompanionState.WAVE -> AceExpression.BIG_GRIN
            act == GroundActivityType.BONK_FALL && bonkCycle in 4.55f..16.2f -> AceExpression.DIZZY_BONK
            act == GroundActivityType.READING_LAMP && snapshot.stateTimeSec >= 1.5f -> AceExpression.FOCUSED_READ
            act == GroundActivityType.BASKETBALL -> AceExpression.BIG_GRIN
            act == GroundActivityType.BICYCLE -> AceExpression.PROUD_PILOT
            else -> AceExpression.CHEERFUL
        }

        pose.wearReadingGlasses = act == GroundActivityType.READING_LAMP &&
            snapshot.stateTimeSec in 1.45f..(snapshot.stateDurationSec - 1.2f)
        pose.gogglesOverEyes = false

        // Warm campfire / reading-lamp bounce light onto Ace
        pose.warmLightStrength = when {
            act == GroundActivityType.CAMPFIRE && snapshot.stateTimeSec > 1.5f ->
                (0.68f + sin(animClockSec * 12f) * 0.14f).coerceIn(0f, 1f)
            act == GroundActivityType.READING_LAMP &&
                snapshot.stateTimeSec in 1.1f..(snapshot.stateDurationSec - 1.0f) -> 0.72f
            else -> 0f
        }
        pose.warmLightDirX = faceSign

        // Stride & 2-bone foot lift kinematics
        pose.strideFraction = when {
            act == GroundActivityType.BICYCLE -> cos(bikeWheelRad) * 0.72f
            isWalkingNow -> sin(walkCycleRad) * 0.96f
            snapshot.state == CompanionState.CLIMB_LADDER -> sin(walkCycleRad) * 0.78f
            else -> 0f
        }
        pose.backFootLiftDp = when {
            act == GroundActivityType.BICYCLE -> (sin(bikeWheelRad) * 2.8f).coerceAtLeast(0f)
            snapshot.state == CompanionState.DROP_DOWN -> 2.4f
            isWalkingNow -> (-cos(walkCycleRad)).coerceAtLeast(0f) * 2.4f
            snapshot.state == CompanionState.CLIMB_LADDER -> (-cos(walkCycleRad)).coerceAtLeast(0f) * 3.0f
            else -> 0f
        }
        pose.frontFootLiftDp = when {
            act == GroundActivityType.BICYCLE -> (-sin(bikeWheelRad) * 2.8f).coerceAtLeast(0f)
            snapshot.state == CompanionState.DROP_DOWN -> 2.4f
            isWalkingNow -> (cos(walkCycleRad)).coerceAtLeast(0f) * 2.4f
            snapshot.state == CompanionState.CLIMB_LADDER -> (cos(walkCycleRad)).coerceAtLeast(0f) * 3.0f
            else -> 0f
        }

        // Articulated 2-bone arms per activity
        when {
            snapshot.state == CompanionState.WAVE -> {
                pose.farArm.set(angleDeg = 14f, elbowBendDeg = 12f, lengthDp = 8.4f, visible = true)
                pose.nearArm.set(
                    angleDeg = -134f + sin(snapshot.stateTimeSec * 10.5f) * 24f,
                    elbowBendDeg = 18f,
                    lengthDp = 10.0f,
                    visible = true
                )
            }
            snapshot.state == CompanionState.CLIMB_LADDER -> {
                pose.farArm.set(
                    angleDeg = -112f - cos(walkCycleRad) * 26f,
                    elbowBendDeg = 22f,
                    lengthDp = 9.4f,
                    visible = true
                )
                pose.nearArm.set(
                    angleDeg = -114f + cos(walkCycleRad) * 26f,
                    elbowBendDeg = 22f,
                    lengthDp = 9.6f,
                    visible = true
                )
            }
            snapshot.state == CompanionState.DROP_DOWN -> {
                pose.farArm.set(angleDeg = -116f, elbowBendDeg = 14f, lengthDp = 8.6f, visible = true)
                pose.nearArm.set(angleDeg = -96f, elbowBendDeg = 14f, lengthDp = 8.8f, visible = true)
            }
            act == GroundActivityType.BICYCLE -> {
                pose.farArm.set(angleDeg = -64f, elbowBendDeg = 18f, lengthDp = 9.4f, visible = true)
                pose.nearArm.set(angleDeg = -68f, elbowBendDeg = 18f, lengthDp = 9.8f, visible = true)
            }
            act == GroundActivityType.BASKETBALL -> {
                val cycle = (snapshot.stateTimeSec - 1.0f).coerceAtLeast(0f) % 4.2f
                val armDeg = when {
                    snapshot.stateTimeSec < 1.0f -> -78f
                    cycle < 1.65f -> -58f + sin(cycle * 16.5f) * 22f
                    cycle < 2.45f -> -140f
                    else -> -46f
                }
                pose.farArm.set(angleDeg = -28f, elbowBendDeg = 20f, lengthDp = 8.4f, visible = true)
                pose.nearArm.set(angleDeg = armDeg, elbowBendDeg = 22f, lengthDp = 9.8f, visible = true)
            }
            act == GroundActivityType.READING_LAMP -> {
                val t = snapshot.stateTimeSec
                val armDeg = if (t in 1.15f..1.85f) -125f else -42f
                pose.farArm.set(angleDeg = -38f, elbowBendDeg = 26f, lengthDp = 8.4f, visible = t >= 1.6f)
                pose.nearArm.set(angleDeg = armDeg, elbowBendDeg = 24f, lengthDp = 8.6f, visible = true)
            }
            act == GroundActivityType.CAMPFIRE -> {
                pose.farArm.set(angleDeg = 12f, elbowBendDeg = 14f, lengthDp = 8.2f, visible = true)
                pose.nearArm.set(angleDeg = -68f, elbowBendDeg = 16f, lengthDp = 9.0f, visible = true)
            }
            isWalkingNow -> {
                val swing = sin(walkCycleRad) * 26f
                pose.farArm.set(angleDeg = swing, elbowBendDeg = 18f, lengthDp = 8.4f, visible = true)
                pose.nearArm.set(angleDeg = -swing, elbowBendDeg = 18f, lengthDp = 8.8f, visible = true)
            }
            else -> {
                pose.farArm.set(angleDeg = 12f, elbowBendDeg = 12f, lengthDp = 8.4f, visible = true)
                pose.nearArm.set(angleDeg = 10f, elbowBendDeg = 12f, lengthDp = 8.8f, visible = true)
            }
        }

        // Scarf anchor follows 3D collar rotation & pose offset
        val poseOffsetY = computePoseVerticalOffset(snapshot, u)
        val sinBodyY = sin(Rig3DMath.degToRad(bodyYaw))
        val cosBodyY = cos(Rig3DMath.degToRad(bodyYaw))

        val collarLocalX = when {
            isTumbledBack -> -faceSign * 12.5f * u
            act == GroundActivityType.BICYCLE -> -sinBodyY * 3.8f * u
            else -> -sinBodyY * 2.2f * u
        }
        val collarLocalY = when {
            isTumbledBack -> -6.5f * u
            else -> -21.2f * u * squashY + poseOffsetY
        }

        val windDpPerSec = when {
            act == GroundActivityType.BICYCLE -> 94f
            snapshot.state == CompanionState.DROP_DOWN -> 68f
            abs(snapshot.vx) > 10f -> 58f
            snapshot.state == CompanionState.CLIMB_LADDER -> 44f
            else -> 32f
        }

        scarf.update(
            dt = dt,
            anchorX = snapshot.x + collarLocalX,
            anchorY = snapshot.y + collarLocalY,
            trailingDir = if (sinBodyY >= 0f) -1 else 1,
            density = d,
            scale = scale,
            windStrengthDpPerSec = windDpPerSec,
            segmentLengthDp = 4.4f,
            trailingZ = -cosBodyY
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

        // 2. Feathered radial ground contact shadow
        if (snapshot.isGrounded) {
            val shadowHalfW = if (act == GroundActivityType.BICYCLE) 23f * u else 13.5f * u
            rig.materials.drawSoftShadow(
                canvas = canvas,
                cx = snapshot.x,
                cy = snapshot.y + 0.4f * u,
                rx = shadowHalfW,
                ry = 3.2f * u,
                alphaScale = 1.0f
            )
        }

        // 3. Background scene props & back layer of Z-sorted bonk stars
        when (act) {
            GroundActivityType.BICYCLE -> activities.drawBicycle(canvas, snapshot, bikeWheelRad, u)
            GroundActivityType.READING_LAMP ->
                activities.drawReadingLampAndBook(canvas, snapshot, u, drawBookOnly = false)
            GroundActivityType.CAMPFIRE ->
                activities.drawCampfireScene(canvas, snapshot, u, backgroundLayer = true)
            GroundActivityType.BONK_FALL ->
                activities.drawBonkBackEffects(canvas, snapshot, u)
            else -> Unit
        }

        val poseOffsetY = computePoseVerticalOffset(snapshot, u)
        val bodyRotationDeg = computeBodyRotationDeg(snapshot)

        // 4. Back-side limbs, legs & volumetric 3D Beagle torso
        canvas.save()
        canvas.translate(snapshot.x, snapshot.y + poseOffsetY)
        if (bodyRotationDeg != 0f) {
            canvas.rotate(bodyRotationDeg, 0f, -8f * u)
        }
        rig.drawBackAndTorso3D(canvas, pose, u)
        canvas.restore()

        // 5. Billowing 3D volumetric red aviator scarf ribbon
        scarf.draw(canvas, density = d, scale = scale, baseHalfWidthDp = 2.8f)

        // 6. Carried wooden ladder tucked under Ace's arm when walking from screen edge
        if (ladder != null && ladder.isCarried) {
            activities.drawLadder(canvas, ladder, snapshot, lastFloorY, u)
        }

        // 7. Snug scarf collar, continuous-yaw 3D head & near articulated arm
        canvas.save()
        canvas.translate(snapshot.x, snapshot.y + poseOffsetY)
        if (bodyRotationDeg != 0f) {
            canvas.rotate(bodyRotationDeg, 0f, -8f * u)
        }
        rig.drawCollarHeadAndFrontArm3D(canvas, pose, u)
        canvas.restore()

        // 8. Foreground scene props (campfire, open book, basketball hoop, front bonk stars)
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
            CompanionState.WALK,
            CompanionState.FETCH_LADDER,
            CompanionState.CARRY_LADDER,
            CompanionState.EXITING -> -abs(sin(walkCycleRad)) * 2.3f * u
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
        val dir = if (snapshot.facing >= 0) 1f else -1f
        val baseAngle = when {
            cycle < 4.5f -> 0f
            cycle < 4.82f -> -((cycle - 4.5f) / 0.32f) * 86f
            cycle < 15.6f -> -86f + sin(cycle * 8.5f) * 2.8f
            cycle < 16.4f -> -86f * (1f - (cycle - 15.6f) / 0.80f)
            else -> 0f
        }
        return dir * baseAngle
    }
}
