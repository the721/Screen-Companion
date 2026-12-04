package com.screencompanions.app.characters.aviator

import android.graphics.Canvas
import com.screencompanions.app.engine.SpecialEventController
import com.screencompanions.app.model.PlatformLedge
import com.screencompanions.app.model.ScreenMetrics
import com.screencompanions.app.render3d.Scene3DBridge
import com.screencompanions.app.state.CompanionRuntimeBus
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Full 6-Act Illustrated Plane-Building & Flight Story (~4m 42s epic):
 * - Act 1: Walks to side-screen drafting desk, turns on lamp, reads blueprints & tinkers twice, walks off.
 * - Act 2: Hauls 3 heavy parts crates onto the screen floor one by one.
 * - Act 3: Pulls parts from crates & builds plane; halfway through, strut jams — throws wrench so it
 *          bounces off the side edge of the screen onto the floor, then storms off-screen.
 * - Act 4: Returns to desk, checks plans & tinkers again until a glowing Eureka 💡 bulb pops overhead;
 *          gets up, scoops the fallen wrench off the floor, and hurries back to the plane.
 * - Act 5: Finishes assembling upper wing, radial cowling & propeller; performs a thorough nose-to-tail
 *          preflight walk-around; grabs fuel hose & nozzle from off-screen and fuels tank to 100%.
 * - Act 6: Hops into cockpit, starts engine, rolls & climbs into takeoff, then flies all around the
 *          screen for a full minute+ (62.5s) before flying off-screen.
 */
class PlaneBuilderStory(
    private val rig: AceCartoonRig
) : SpecialEventController {

    private val props = PlaneStoryPropsRenderer(rig)
    private val biplaneRenderer = IllustratedBiplaneRenderer(rig)
    private val scarf = ScarfPhysics(nodeCount = 7)
    private val flightScarf = ScarfPhysics(nodeCount = 7)
    private val storyPose = AcePose3D()
    private val pawOffsetOut = FloatArray(2)

    private val bodyYawSpring = SpringScalar(74f)
    private val headYawSpring = SpringScalar(74f)
    private val headPitchSpring = SpringScalar(0f)
    private val headRollSpring = SpringScalar(0f)
    private val flightBankSpring = SpringScalar(0f)
    private val flightHeadYawSpring = SpringScalar(72f)
    private var blinkTimerSec: Float = 2.5f
    private var blinkPulseSec: Float = -1f
    private var currentBlink: Float = 0f
    private var flightZScale: Float = 1f

    override var reEntrySide: Int = 1
        private set

    private enum class StoryAct {
        ACT1_DESK_PLANS,
        ACT2_DRAG_CRATES,
        ACT3_BUILD_AND_WRENCH_THROW,
        ACT4_DESK_EUREKA,
        ACT5_FINISH_INSPECT_FUEL,
        ACT6_TAKEOFF_AND_FLY
    }

    private var currentAct: StoryAct = StoryAct.ACT1_DESK_PLANS
    private var actElapsedSec: Float = 0f
    private var totalStorySec: Float = 0f
    private var activeScale: Float = 1f

    // Stage geometry anchors (recomputed each frame from ScreenMetrics)
    private var deskSide: Int = -1     // -1 = left side of screen, +1 = right side of screen
    private var supplySide: Int = 1    // Opposite edge where crates & fuel hose arrive from
    private var deskX: Float = 0f
    private var chairX: Float = 0f
    private var planeBuildX: Float = 0f
    private val crateTargetX = FloatArray(3)
    private val crateCurrentX = FloatArray(3)
    private val crateVisible = BooleanArray(3)
    private var workshopPropsSinkY: Float = 0f

    // Ace's story-stage character state
    private var aceX: Float = 0f
    private var aceY: Float = 0f
    private var aceJumpOffsetY: Float = 0f
    private var aceFacing: Int = 1
    private var aceSeated: Boolean = false
    private var aceHiddenInCockpitOrOffscreen: Boolean = false
    private var walkCycleRad: Float = 0f
    private var isMovingHorizontally: Boolean = false
    private var expression: AceExpression = AceExpression.CHEERFUL
    private var wearGlasses: Boolean = false
    private var frontArmAngleDeg: Float = 10f
    private var headTiltDeg: Float = 0f

    // Desk, Crate, Eureka, Fueling & Plane Assembly state
    private var deskLampOn: Boolean = false
    private var plansUnrolled: Float = 0f
    private var isTinkeringAtDesk: Boolean = false
    private var eurekaPopScale: Float = 0f
    private var activeTowCrateIdx: Int = -1
    private var carriedPart: PlanePartKind = PlanePartKind.NONE
    private var planeBuildStage: Int = 0
    private var isStrutJammed: Boolean = false
    private var showFrustrationCloud: Boolean = false
    private var activeBoltSparkProgress: Float = -1f
    private var groundPropAngleDeg: Float = 28f

    // Fuel hose & nozzle state (Act 5)
    private var fuelCapOpen: Boolean = false
    private var fuelHoseActive: Boolean = false
    private var fuelNozzleX: Float = 0f
    private var fuelNozzleY: Float = 0f
    private var fuelNozzleDir: Int = -1
    private var fuelFillRatio: Float? = null

    // Wrench state (held in paw, flying projectile bouncing off side wall -> landing on floor!)
    private var aceHoldingWrench: Boolean = false
    private var wrenchLooseVisible: Boolean = false
    private var wrenchInFlight: Boolean = false
    private var wrenchX: Float = 0f
    private var wrenchY: Float = 0f
    private var wrenchVx: Float = 0f
    private var wrenchVy: Float = 0f
    private var wrenchRotDeg: Float = 0f
    private var wrenchSpinDegPerSec: Float = 0f
    private var wallBounceBurstProgress: Float = -1f
    private var wallBounceX: Float = 0f
    private var wallBounceY: Float = 0f

    // Act 6 Takeoff & 60s+ All-Screen Flight state
    private val flightTurbulence = BiplaneTurbulenceState()
    private var useAirborneBiplaneRenderer: Boolean = false
    private var flightX: Float = 0f
    private var flightY: Float = 0f
    private var flightRenderX: Float = 0f
    private var flightRenderY: Float = 0f
    private var flightDir: Int = 1
    private var flightPitchDeg: Float = 0f
    private var flightPropAngleDeg: Float = 0f
    private var flightCurrentLeg: Int = -1
    private var flightSaluting: Boolean = false
    private var flightGearExtended: Float = 1f
    private var flightYaw3DDeg: Float = 0f
    private var flightBarrelRollDeg: Float = 0f
    private val flightSampleNow = CardinalFlight3D.Sample()
    private val flightSampleNext = CardinalFlight3D.Sample()

    private val puffX = FloatArray(MAX_STORY_PUFFS)
    private val puffY = FloatArray(MAX_STORY_PUFFS)
    private val puffScale = FloatArray(MAX_STORY_PUFFS) { 1f }
    private val puffAge = FloatArray(MAX_STORY_PUFFS) { -1f }
    private val puffPhase = FloatArray(MAX_STORY_PUFFS)
    private var nextPuffIndex: Int = 0
    private var puffSpawnTimer: Float = 0f

    fun reset() {
        CompanionRuntimeBus.setPlaneAirborne(false)
        scarf.reset()
        flightScarf.reset()
        flightTurbulence.reset()
        bodyYawSpring.snap(74f)
        headYawSpring.snap(74f)
        headPitchSpring.snap(0f)
        headRollSpring.snap(0f)
        flightBankSpring.snap(0f)
        flightHeadYawSpring.snap(72f)
        wrenchInFlight = false
        wrenchLooseVisible = false
        carriedPart = PlanePartKind.NONE
        activeTowCrateIdx = -1
        fuelHoseActive = false
        fuelFillRatio = null
        useAirborneBiplaneRenderer = false
        flightBarrelRollDeg = 0f
        for (i in 0 until MAX_STORY_PUFFS) {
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
        val u = d * scale

        deskSide = if (exitSide > 0) -1 else 1
        supplySide = -deskSide
        reEntrySide = supplySide

        recomputeStageAnchors(metrics, d)

        currentAct = StoryAct.ACT1_DESK_PLANS
        actElapsedSec = 0f
        totalStorySec = 0f
        workshopPropsSinkY = 0f

        aceX = metrics.widthPx * (if (deskSide < 0) 0.64f else 0.36f)
        aceY = metrics.floorY
        aceJumpOffsetY = 0f
        aceFacing = deskSide
        aceSeated = false
        aceHiddenInCockpitOrOffscreen = false
        walkCycleRad = 0f
        isMovingHorizontally = false
        expression = AceExpression.CHEERFUL
        wearGlasses = false
        frontArmAngleDeg = 10f
        headTiltDeg = 0f

        deskLampOn = false
        plansUnrolled = 0f
        isTinkeringAtDesk = false
        eurekaPopScale = 0f
        activeTowCrateIdx = -1
        carriedPart = PlanePartKind.NONE
        planeBuildStage = 0
        isStrutJammed = false
        showFrustrationCloud = false
        activeBoltSparkProgress = -1f
        groundPropAngleDeg = 28f

        fuelCapOpen = false
        fuelHoseActive = false
        fuelFillRatio = null

        aceHoldingWrench = false
        wrenchLooseVisible = false
        wrenchInFlight = false
        wallBounceBurstProgress = -1f

        useAirborneBiplaneRenderer = false
        flightCurrentLeg = -1
        flightSaluting = false
        flightZScale = 1f
        flightBarrelRollDeg = 0f
        puffSpawnTimer = 0f
        CompanionRuntimeBus.setPlaneAirborne(false)
        flightTurbulence.reset()
        bodyYawSpring.snap(aceFacing * 74f)
        headYawSpring.snap(aceFacing * 64f)
        headPitchSpring.snap(0f)
        headRollSpring.snap(0f)
        flightBankSpring.snap(0f)
        flightHeadYawSpring.snap(72f)
        for (i in 0 until MAX_STORY_PUFFS) {
            puffAge[i] = -1f
        }

        for (i in 0..2) {
            crateVisible[i] = false
            crateCurrentX[i] = supplyOffscreenX(metrics, u)
        }

        val _unused = ledges
        scarf.snapToAnchor(
            anchorX = aceX - aceFacing * (2.2f * u),
            anchorY = aceY - 21.2f * u,
            trailingDir = -aceFacing,
            segmentLengthPx = 4.5f * u
        )
    }

    override fun update(dt: Float, metrics: ScreenMetrics): Boolean {
        val d = metrics.density.coerceAtLeast(1f)
        activeScale = CompanionRuntimeBus.effectiveCharacterScale
        val u = d * activeScale

        recomputeStageAnchors(metrics, d)

        actElapsedSec += dt
        totalStorySec += dt
        isMovingHorizontally = false
        showFrustrationCloud = false
        activeBoltSparkProgress = -1f
        isTinkeringAtDesk = false
        aceJumpOffsetY = 0f

        // Periodic natural blinking
        blinkTimerSec -= dt
        if (blinkTimerSec <= 0f) {
            blinkTimerSec = 3.1f + (totalStorySec % 2.0f)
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

        when (currentAct) {
            StoryAct.ACT1_DESK_PLANS -> updateAct1DeskPlans(dt, metrics, d, u)
            StoryAct.ACT2_DRAG_CRATES -> updateAct2DragCrates(dt, metrics, d, u)
            StoryAct.ACT3_BUILD_AND_WRENCH_THROW -> updateAct3BuildAndWrenchThrow(dt, metrics, d, u)
            StoryAct.ACT4_DESK_EUREKA -> updateAct4DeskEureka(dt, metrics, d, u)
            StoryAct.ACT5_FINISH_INSPECT_FUEL -> updateAct5FinishInspectFuel(dt, metrics, d, u)
            StoryAct.ACT6_TAKEOFF_AND_FLY -> {
                val keepFlying = updateAct6TakeoffAndFly(dt, metrics, d, u)
                if (!keepFlying) {
                    return false
                }
            }
        }

        updateThrownWrenchPhysics(dt, metrics, d, u)

        if (wallBounceBurstProgress >= 0f) {
            wallBounceBurstProgress += dt / 0.42f
            if (wallBounceBurstProgress > 1f) {
                wallBounceBurstProgress = -1f
            }
        }

        if (isMovingHorizontally) {
            walkCycleRad = (walkCycleRad + dt * 12.2f) % (Math.PI.toFloat() * 2f)
        }

        if (!aceHiddenInCockpitOrOffscreen) {
            val faceSign = if (aceFacing >= 0) 1f else -1f
            val targetBodyYaw = when {
                eurekaPopScale > 0.1f -> faceSign * 28f
                aceSeated -> faceSign * 64f
                isMovingHorizontally -> faceSign * (74f + sin(walkCycleRad) * 6f)
                else -> faceSign * 70f
            }
            val targetHeadYaw = when {
                eurekaPopScale > 0.1f -> faceSign * 14f
                aceSeated -> faceSign * 56f
                isMovingHorizontally -> faceSign * 62f
                else -> faceSign * 60f
            }
            val bodyYaw = bodyYawSpring.stepAngleDeg(targetBodyYaw, dt, omega = 11f, damping = 0.90f)
            val headYaw = headYawSpring.stepAngleDeg(targetHeadYaw, dt, omega = 13.5f, damping = 0.88f)
            val headPitch = headPitchSpring.step(headTiltDeg, dt, omega = 12f, damping = 0.90f)
            val headRoll = headRollSpring.step(if (eurekaPopScale > 0.1f) -faceSign * 6f else 0f, dt, omega = 12f, damping = 0.90f)

            storyPose.bodyYawDeg = bodyYaw
            storyPose.headYawDeg = headYaw
            storyPose.headPitchDeg = headPitch
            storyPose.headRollDeg = headRoll
            storyPose.torsoLeanDeg = if (activeTowCrateIdx >= 0) faceSign * 10f else if (isMovingHorizontally) faceSign * 4.5f else 0f
            storyPose.squashX = 1f
            storyPose.squashY = 1f
            storyPose.isSeated = aceSeated
            storyPose.strideFraction = if (isMovingHorizontally && !aceSeated) sin(walkCycleRad) * 0.92f else 0f
            storyPose.backFootLiftDp = if (isMovingHorizontally && !aceSeated) (-cos(walkCycleRad)).coerceAtLeast(0f) * 2.2f else 0f
            storyPose.frontFootLiftDp = if (isMovingHorizontally && !aceSeated) (cos(walkCycleRad)).coerceAtLeast(0f) * 2.2f else 0f
            storyPose.tailWagDeg = -26f + sin(totalStorySec * (if (expression == AceExpression.BIG_GRIN) 14f else 6.5f)) * 16f
            storyPose.earSwingDeg = if (isMovingHorizontally) 16f + sin(walkCycleRad) * 14f else 8f
            storyPose.blinkAmount = currentBlink
            storyPose.expression = expression
            storyPose.wearReadingGlasses = wearGlasses
            storyPose.gogglesOverEyes = false
            storyPose.warmLightStrength = if (deskLampOn && (currentAct == StoryAct.ACT1_DESK_PLANS || currentAct == StoryAct.ACT4_DESK_EUREKA)) 0.65f else 0f
            storyPose.warmLightDirX = deskSide.toFloat()

            storyPose.farArm.set(
                angleDeg = if (isMovingHorizontally && !aceSeated && carriedPart == PlanePartKind.NONE) sin(walkCycleRad) * 22f else 12f,
                elbowBendDeg = 16f,
                lengthDp = 8.4f,
                visible = true
            )
            storyPose.nearArm.set(
                angleDeg = frontArmAngleDeg,
                elbowBendDeg = 18f,
                lengthDp = 9.2f,
                visible = true
            )

            val sinBodyY = sin(Rig3DMath.degToRad(bodyYaw))
            val cosBodyY = cos(Rig3DMath.degToRad(bodyYaw))
            val poseY = computeAcePoseOffsetY(u) + aceJumpOffsetY
            scarf.update(
                dt = dt,
                anchorX = aceX - sinBodyY * (2.2f * u),
                anchorY = aceY - 21.2f * u + poseY,
                trailingDir = if (sinBodyY >= 0f) -1 else 1,
                density = d,
                scale = activeScale,
                windStrengthDpPerSec = if (isMovingHorizontally) 60f else 30f,
                segmentLengthDp = 4.5f,
                trailingZ = -cosBodyY
            )
        }

        return true
    }

    override fun draw(canvas: Canvas, metrics: ScreenMetrics, scale: Float) {
        val d = metrics.density.coerceAtLeast(1f)
        val u = d * scale
        val floorY = metrics.floorY

        // 1. Workshop Desk, Stool & 3 Crates (sink smoothly out of view once airborne in Act 6)
        if (workshopPropsSinkY < 46f * u) {
            val propFloorY = floorY + workshopPropsSinkY
            props.drawDraftingDeskAndStool(
                canvas = canvas,
                deskCenterX = deskX,
                stoolCenterX = chairX,
                floorY = propFloorY,
                deskSide = deskSide,
                lampOn = deskLampOn,
                plansUnrolled = plansUnrolled,
                isTinkeringNow = isTinkeringAtDesk,
                clockSec = totalStorySec,
                u = u
            )

            for (i in 2 downTo 0) {
                if (crateVisible[i]) {
                    val ropeX = if (activeTowCrateIdx == i) aceX - aceFacing * (4.0f * u) else null
                    val ropeY = if (activeTowCrateIdx == i) aceY - 14.5f * u else null
                    props.drawPartsBox(
                        canvas = canvas,
                        boxIndex = i,
                        boxCenterX = crateCurrentX[i],
                        floorY = propFloorY,
                        buildStage = planeBuildStage,
                        ropeAttachX = ropeX,
                        ropeAttachY = ropeY,
                        u = u
                    )
                }
            }
        }

        // 2. Grounded Assembling Biplane (Acts 3..5 & Act 6 cockpit hop) OR Airborne Biplane + Smoke (Act 6)
        if (!useAirborneBiplaneRenderer) {
            props.drawAssemblingBiplane(
                canvas = canvas,
                planeCenterX = planeBuildX,
                floorY = floorY,
                planeDir = supplySide,
                buildStage = planeBuildStage,
                isStrutJammed = isStrutJammed,
                propAngleDeg = groundPropAngleDeg,
                propSpinBlur = false,
                pilotSeatedInCockpit = false,
                fuelCapOpen = fuelCapOpen,
                pitchDeg = 0f,
                u = u
            )
        } else if (!Scene3DBridge.glReady) {
            for (step in 0 until MAX_STORY_PUFFS) {
                val idx = (nextPuffIndex + step) % MAX_STORY_PUFFS
                val age = puffAge[idx]
                if (age >= 0f) {
                    biplaneRenderer.drawFluffySmokePuff(
                        canvas = canvas,
                        cx = puffX[idx],
                        cy = puffY[idx],
                        ageRatio = age / STORY_PUFF_LIFETIME_SEC,
                        flightDir = flightDir,
                        u = u * puffScale[idx]
                    )
                }
            }

            biplaneRenderer.drawBiplaneWithPilot(
                canvas = canvas,
                planeX = flightRenderX,
                planeY = flightRenderY,
                flightDir = flightDir,
                pitchDeg = (flightPitchDeg + flightTurbulence.pitchOffsetDeg).coerceIn(-30f, 30f),
                propAngleDeg = flightPropAngleDeg,
                earFlutterDeg = sin(totalStorySec * (19f + flightTurbulence.intensity * 16f)) * (9f + flightTurbulence.intensity * 16f),
                isSaluting = flightSaluting,
                saluteWaveDeg = -132f + sin(totalStorySec * 12f) * 22f,
                u = u,
                bankRollDeg = (flightBankSpring.value + flightTurbulence.bankOffsetDeg).coerceIn(-38f, 38f),
                zDepthScale = flightZScale,
                pilotHeadYawDeg = flightHeadYawSpring.value,
                blinkAmount = currentBlink,
                turbulenceIntensity = flightTurbulence.intensity,
                pilotHeadRollDeg = flightTurbulence.headRollDeg,
                gustClockSec = flightTurbulence.gustClock,
                gearExtended = flightGearExtended,
                yaw3DDeg = flightYaw3DDeg,
                barrelRollDeg = flightBarrelRollDeg
            )
        }

        if (activeBoltSparkProgress in 0f..1f) {
            props.drawImpactStarburst(
                canvas = canvas,
                cx = planeBuildX + deskSide * (6.0f * u),
                cy = floorY - 24.0f * u,
                progress = activeBoltSparkProgress,
                u = u
            )
        }

        // 3. Fuel Hose & Trigger Nozzle stretched from off-screen edge during Act 5 refueling
        if (fuelHoseActive) {
            val edgeAnchorX = if (supplySide < 0) -6f * u else metrics.widthPx + 6f * u
            props.drawFuelHoseAndNozzle(
                canvas = canvas,
                screenEdgeX = edgeAnchorX,
                floorY = floorY,
                nozzleX = fuelNozzleX,
                nozzleY = fuelNozzleY,
                nozzleDir = fuelNozzleDir,
                fuelFillRatio = fuelFillRatio,
                u = u
            )
        }

        // 4. Ace on Foot / Stool (+ Frustration Cloud or Glowing Eureka 💡 Bulb)
        if (!aceHiddenInCockpitOrOffscreen) {
            drawStoryAce(canvas, d, scale, u)
        }

        // 5. Loose / Flying / Floor-Resting Chrome Wrench + Side-Screen Bounce Starburst
        if (wrenchLooseVisible) {
            props.drawWrench(
                canvas = canvas,
                cx = wrenchX,
                cy = wrenchY,
                rotationDeg = wrenchRotDeg,
                u = u
            )
        }
        if (wallBounceBurstProgress in 0f..1f) {
            props.drawImpactStarburst(
                canvas = canvas,
                cx = wallBounceX,
                cy = wallBounceY,
                progress = wallBounceBurstProgress,
                u = u
            )
        }
    }

    /**
     * ACT 1 (0..42s): Walk to desk -> Sit -> Lamp on & blueprints -> Read -> Tinker -> Read -> Tinker -> Walk off.
     */
    private fun updateAct1DeskPlans(dt: Float, metrics: ScreenMetrics, d: Float, u: Float) {
        val t = actElapsedSec
        when {
            t < 4.5f -> {
                aceSeated = false
                aceY = metrics.floorY
                moveAceToward(chairX, speedPx = 56f * d, dt = dt)
                expression = AceExpression.CHEERFUL
                frontArmAngleDeg = -sin(walkCycleRad) * 24f
                headTiltDeg = 0f
            }
            t < 6.5f -> {
                aceX = chairX
                aceSeated = true
                aceY = metrics.floorY - 12.2f * u
                aceFacing = deskSide
                deskLampOn = t >= 5.3f
                plansUnrolled = ((t - 5.2f) / 1.2f).coerceIn(0f, 1f)
                wearGlasses = t >= 6.0f
                expression = AceExpression.CHEERFUL
                frontArmAngleDeg = if (t < 5.6f) -96f else -62f
                headTiltDeg = 6f
            }
            t < 15.5f -> {
                aceSeated = true
                aceY = metrics.floorY - 12.2f * u
                aceFacing = deskSide
                deskLampOn = true
                plansUnrolled = 1f
                wearGlasses = true
                expression = AceExpression.FOCUSED_READ
                frontArmAngleDeg = -58f + sin(t * 2.5f) * 6f
                headTiltDeg = 12f + sin(t * 2.0f) * 2.5f
            }
            t < 23.0f -> {
                aceSeated = true
                aceY = metrics.floorY - 12.2f * u
                aceFacing = deskSide
                deskLampOn = true
                plansUnrolled = 0.55f
                wearGlasses = true
                isTinkeringAtDesk = true
                expression = AceExpression.TINKER_SQUINT
                frontArmAngleDeg = -76f + sin(t * 16f) * 14f
                headTiltDeg = 8f
            }
            t < 30.0f -> {
                aceSeated = true
                aceY = metrics.floorY - 12.2f * u
                aceFacing = deskSide
                deskLampOn = true
                plansUnrolled = 1f
                wearGlasses = true
                expression = AceExpression.FOCUSED_READ
                frontArmAngleDeg = -58f + sin(t * 3.0f) * 7f
                headTiltDeg = 13f + sin(t * 2.2f) * 2.5f
            }
            t < 36.5f -> {
                aceSeated = true
                aceY = metrics.floorY - 12.2f * u
                aceFacing = deskSide
                deskLampOn = true
                plansUnrolled = 0.65f
                wearGlasses = true
                isTinkeringAtDesk = true
                expression = AceExpression.TINKER_SQUINT
                frontArmAngleDeg = -76f + sin(t * 17f) * 15f
                headTiltDeg = 8f
            }
            t < 38.0f -> {
                aceSeated = false
                aceY = metrics.floorY
                wearGlasses = false
                deskLampOn = false
                plansUnrolled = 0.85f
                aceFacing = supplySide
                expression = AceExpression.PROUD_PILOT
                frontArmAngleDeg = 12f
                headTiltDeg = 0f
            }
            else -> {
                aceSeated = false
                aceY = metrics.floorY
                val exitX = supplyOffscreenX(metrics, u)
                val arrived = moveAceToward(exitX, speedPx = 68f * d, dt = dt)
                frontArmAngleDeg = -sin(walkCycleRad) * 26f
                if (arrived || t >= 44.5f) {
                    aceHiddenInCockpitOrOffscreen = true
                    advanceToAct(StoryAct.ACT2_DRAG_CRATES)
                }
            }
        }
    }

    /**
     * ACT 2 (~37.5s): Dragging 3 wooden crates full of plane parts onto the screen one after another.
     */
    private fun updateAct2DragCrates(dt: Float, metrics: ScreenMetrics, d: Float, u: Float) {
        val perCrateDuration = 12.5f
        val boxIdx = (actElapsedSec / perCrateDuration).toInt()
        if (boxIdx >= 3) {
            activeTowCrateIdx = -1
            aceFacing = deskSide
            advanceToAct(StoryAct.ACT3_BUILD_AND_WRENCH_THROW)
            return
        }

        val localT = actElapsedSec - boxIdx * perCrateDuration
        val startEdgeX = supplyOffscreenX(metrics, u)
        val targetBoxX = crateTargetX[boxIdx]
        val towLeadOffset = -supplySide * (24.0f * u)

        crateVisible[boxIdx] = true

        when {
            localT < 8.4f -> {
                aceHiddenInCockpitOrOffscreen = false
                activeTowCrateIdx = boxIdx
                val rawP = (localT / 8.4f).coerceIn(0f, 1f)
                val heave = rawP + sin(rawP * Math.PI.toFloat() * 8f) * 0.014f * (1f - rawP)
                val p = heave.coerceIn(0f, 1f)

                crateCurrentX[boxIdx] = startEdgeX + (targetBoxX - startEdgeX) * p
                aceX = crateCurrentX[boxIdx] + towLeadOffset
                aceY = metrics.floorY
                aceFacing = -supplySide
                isMovingHorizontally = true
                expression = AceExpression.TINKER_SQUINT
                frontArmAngleDeg = 54f
                headTiltDeg = -6f
            }
            localT < 9.6f -> {
                crateCurrentX[boxIdx] = targetBoxX
                activeTowCrateIdx = -1
                aceFacing = supplySide
                expression = AceExpression.CHEERFUL
                frontArmAngleDeg = -118f
                headTiltDeg = 0f
            }
            else -> {
                activeTowCrateIdx = -1
                if (boxIdx < 2) {
                    val arrived = moveAceToward(startEdgeX, speedPx = 88f * d, dt = dt)
                    frontArmAngleDeg = -sin(walkCycleRad) * 26f
                    expression = AceExpression.CHEERFUL
                    if (arrived) {
                        aceHiddenInCockpitOrOffscreen = true
                    }
                } else {
                    moveAceToward(crateTargetX[0] - supplySide * (18f * u), speedPx = 56f * d, dt = dt)
                    frontArmAngleDeg = -sin(walkCycleRad) * 22f
                    expression = AceExpression.BIG_GRIN
                }
            }
        }
    }

    /**
     * ACT 3 (~46s): Pulls parts from boxes & builds plane; halfway through strut jams -> throws wrench
     * high into the air so it bounces off the side edge of the screen onto the floor -> storms off!
     */
    private fun updateAct3BuildAndWrenchThrow(dt: Float, metrics: ScreenMetrics, d: Float, u: Float) {
        val t = actElapsedSec
        aceHiddenInCockpitOrOffscreen = false
        aceSeated = false
        aceY = metrics.floorY

        if (t < 32.0f) {
            val stepIdx = (t / 8.0f).toInt().coerceIn(0, 3)
            val subT = t - stepIdx * 8.0f
            val sourceCrateIdx = if (stepIdx < 2) 0 else 1
            val crateStandX = crateTargetX[sourceCrateIdx] - supplySide * (16f * u)
            val workStandX = planeBuildX + supplySide * (16f * u)

            val partForStep = when (stepIdx) {
                0 -> PlanePartKind.FUSELAGE_FRAME
                1 -> PlanePartKind.TAIL_ASSEMBLY
                2 -> PlanePartKind.LANDING_GEAR
                else -> PlanePartKind.LOWER_WING
            }

            when {
                subT < 2.2f -> {
                    carriedPart = PlanePartKind.NONE
                    aceHoldingWrench = false
                    val arrived = moveAceToward(crateStandX, speedPx = 68f * d, dt = dt)
                    if (arrived) {
                        aceFacing = supplySide
                        frontArmAngleDeg = -82f + sin(t * 16f) * 18f
                        headTiltDeg = 10f
                    } else {
                        frontArmAngleDeg = -sin(walkCycleRad) * 24f
                        headTiltDeg = 0f
                    }
                    expression = AceExpression.CHEERFUL
                }
                subT < 5.0f -> {
                    carriedPart = partForStep
                    aceHoldingWrench = false
                    moveAceToward(workStandX, speedPx = 58f * d, dt = dt)
                    frontArmAngleDeg = -78f
                    expression = AceExpression.PROUD_PILOT
                    headTiltDeg = -4f
                }
                else -> {
                    carriedPart = PlanePartKind.NONE
                    planeBuildStage = max(planeBuildStage, stepIdx + 1)
                    if (stepIdx == 3) {
                        isStrutJammed = true
                    }
                    aceX = workStandX
                    aceFacing = -supplySide
                    aceHoldingWrench = true
                    expression = AceExpression.TINKER_SQUINT
                    frontArmAngleDeg = -85f + sin(t * 20f) * 24f
                    headTiltDeg = 6f
                    activeBoltSparkProgress = ((subT - 5.0f) * 1.8f) % 1.0f
                }
            }
            return
        }

        carriedPart = PlanePartKind.NONE
        planeBuildStage = 4
        isStrutJammed = true

        when {
            t < 36.2f -> {
                aceHoldingWrench = true
                aceFacing = -supplySide
                expression = AceExpression.FRUSTRATED
                showFrustrationCloud = true
                frontArmAngleDeg = -95f + sin(t * 28f) * 28f
                headTiltDeg = -8f + sin(t * 24f) * 5f
            }
            t < 36.8f -> {
                aceHoldingWrench = true
                aceFacing = deskSide
                expression = AceExpression.FRUSTRATED
                showFrustrationCloud = true
                frontArmAngleDeg = -158f
                headTiltDeg = -18f
            }
            t < 41.2f -> {
                if (aceHoldingWrench && !wrenchInFlight && !wrenchLooseVisible) {
                    launchFrustratedWrenchThrow(metrics, d, u)
                }
                expression = AceExpression.FRUSTRATED
                showFrustrationCloud = t < 39.2f
                frontArmAngleDeg = -42f + sin(t * 14f) * 16f
                headTiltDeg = -6f
            }
            else -> {
                val stormExitX = if (deskSide < 0) -68f * u else metrics.widthPx + 68f * u
                aceFacing = deskSide
                val exited = moveAceToward(stormExitX, speedPx = 86f * d, dt = dt)
                expression = AceExpression.FRUSTRATED
                frontArmAngleDeg = -sin(walkCycleRad) * 34f
                headTiltDeg = 6f
                if (exited || t >= 47.0f) {
                    aceHiddenInCockpitOrOffscreen = true
                    advanceToAct(StoryAct.ACT4_DESK_EUREKA)
                }
            }
        }
    }

    /**
     * ACT 4 (~30s): Returns to drafting desk while half-built plane & fallen wrench wait;
     * checks plans & tinkers again -> Eureka 💡 pops overhead -> hops down, grabs fallen wrench
     * off the floor, and hurries back to finish building the plane!
     */
    private fun updateAct4DeskEureka(dt: Float, metrics: ScreenMetrics, d: Float, u: Float) {
        val t = actElapsedSec
        when {
            t < 1.2f -> {
                // Brief beat off-screen after storming out before walking back to his desk
                aceHiddenInCockpitOrOffscreen = true
                eurekaPopScale = 0f
            }
            t < 4.5f -> {
                if (aceHiddenInCockpitOrOffscreen) {
                    aceHiddenInCockpitOrOffscreen = false
                    aceX = if (deskSide < 0) -42f * u else metrics.widthPx + 42f * u
                    aceY = metrics.floorY
                    scarf.snapToAnchor(
                        anchorX = aceX - supplySide * (2.2f * u),
                        anchorY = aceY - 21.2f * u,
                        trailingDir = -supplySide,
                        segmentLengthPx = 4.5f * u
                    )
                }
                aceSeated = false
                aceY = metrics.floorY
                moveAceToward(chairX, speedPx = 56f * d, dt = dt)
                expression = AceExpression.FOCUSED_READ
                frontArmAngleDeg = -sin(walkCycleRad) * 22f
                headTiltDeg = 6f
            }
            t < 12.2f -> {
                // Seated back at desk checking construction plans intently
                aceX = chairX
                aceSeated = true
                aceY = metrics.floorY - 12.2f * u
                aceFacing = deskSide
                deskLampOn = true
                plansUnrolled = 1f
                wearGlasses = true
                expression = AceExpression.FOCUSED_READ
                frontArmAngleDeg = -60f + sin(t * 2.8f) * 7f
                headTiltDeg = 13f + sin(t * 2.4f) * 2.5f
                eurekaPopScale = 0f
            }
            t < 19.4f -> {
                // Tinkering with the strut bracket at the desk & cross-checking plans!
                aceSeated = true
                aceY = metrics.floorY - 12.2f * u
                aceFacing = deskSide
                deskLampOn = true
                plansUnrolled = 0.78f
                wearGlasses = true
                isTinkeringAtDesk = true
                expression = AceExpression.TINKER_SQUINT
                frontArmAngleDeg = -78f + sin(t * 18f) * 14f
                headTiltDeg = 8f
                eurekaPopScale = 0f
            }
            t < 24.4f -> {
                // 💡 EUREKA!! Glowing lightbulb pops above Ace's head!
                aceSeated = true
                aceY = metrics.floorY - 12.2f * u
                aceFacing = deskSide
                deskLampOn = true
                wearGlasses = false
                val popT = (t - 19.4f)
                eurekaPopScale = when {
                    popT < 0.28f -> (popT / 0.28f) * 1.22f
                    popT < 0.48f -> 1.22f - ((popT - 0.28f) / 0.20f) * 0.22f
                    popT > 4.4f -> ((5.0f - popT) / 0.6f).coerceIn(0f, 1f)
                    else -> 1.0f
                }
                expression = AceExpression.BIG_GRIN
                frontArmAngleDeg = -138f + sin(t * 10f) * 10f
                headTiltDeg = -10f
            }
            t < 27.6f -> {
                // Hops off stool, switches off desk lamp, walks over to the dropped wrench on the floor & picks it up!
                eurekaPopScale = 0f
                deskLampOn = false
                aceSeated = false
                aceY = metrics.floorY
                if (wrenchLooseVisible) {
                    val arrivedAtWrench = moveAceToward(wrenchX, speedPx = 74f * d, dt = dt)
                    if (arrivedAtWrench || t >= 26.8f) {
                        wrenchLooseVisible = false
                        wrenchInFlight = false
                        aceHoldingWrench = true
                        frontArmAngleDeg = 18f
                        headTiltDeg = 14f
                    } else {
                        frontArmAngleDeg = -sin(walkCycleRad) * 26f
                        headTiltDeg = 6f
                    }
                } else {
                    aceHoldingWrench = true
                }
                expression = AceExpression.BIG_GRIN
            }
            else -> {
                // Hurries back to the half-built plane with wrench in paw!
                aceSeated = false
                aceY = metrics.floorY
                aceHoldingWrench = true
                val workStandX = planeBuildX + supplySide * (14f * u)
                val arrived = moveAceToward(workStandX, speedPx = 78f * d, dt = dt)
                expression = AceExpression.BIG_GRIN
                frontArmAngleDeg = -84f
                headTiltDeg = -4f
                if (arrived || t >= 30.5f) {
                    advanceToAct(StoryAct.ACT5_FINISH_INSPECT_FUEL)
                }
            }
        }
    }

    /**
     * ACT 5 (~54s): Un-jams strut -> Pulls final 3 parts from Crate #3 & completes biplane ->
     * Thorough nose-to-tail walk-around preflight inspection -> Grabs fuel hose & nozzle from
     * off-screen and fuels the plane to 100%!
     */
    private fun updateAct5FinishInspectFuel(dt: Float, metrics: ScreenMetrics, d: Float, u: Float) {
        val t = actElapsedSec
        aceHiddenInCockpitOrOffscreen = false
        aceSeated = false
        aceY = metrics.floorY

        when {
            t < 4.0f -> {
                // Un-jamming & truing the interplane struts with his Eureka insight!
                val workStandX = planeBuildX + supplySide * (14f * u)
                aceX = workStandX
                aceFacing = -supplySide
                aceHoldingWrench = true
                expression = AceExpression.TINKER_SQUINT
                frontArmAngleDeg = -96f + sin(t * 22f) * 22f
                headTiltDeg = -6f
                activeBoltSparkProgress = (t * 2.0f) % 1.0f
                if (t >= 2.8f) {
                    isStrutJammed = false
                    expression = AceExpression.BIG_GRIN
                }
            }
            t < 25.0f -> {
                // 3 trips (7.0s each) to Crate #3 (index 2) to install Upper Wing (5), Engine Cowl (6), Propeller (7)!
                isStrutJammed = false
                val stepIdx = ((t - 4.0f) / 7.0f).toInt().coerceIn(0, 2)
                val subT = (t - 4.0f) - stepIdx * 7.0f
                val crateStandX = crateTargetX[2] - supplySide * (16f * u)
                val attachStandX = if (stepIdx == 0) {
                    planeBuildX + supplySide * (12f * u)
                } else {
                    planeBuildX + supplySide * (28f * u) // Right at the nose for cowling & propeller!
                }

                val partForStep = when (stepIdx) {
                    0 -> PlanePartKind.UPPER_WING
                    1 -> PlanePartKind.ENGINE_COWL
                    else -> PlanePartKind.PROPELLER
                }

                when {
                    subT < 2.0f -> {
                        carriedPart = PlanePartKind.NONE
                        aceHoldingWrench = false
                        val arrived = moveAceToward(crateStandX, speedPx = 74f * d, dt = dt)
                        if (arrived) {
                            aceFacing = supplySide
                            frontArmAngleDeg = -84f + sin(t * 16f) * 16f
                            headTiltDeg = 10f
                        } else {
                            frontArmAngleDeg = -sin(walkCycleRad) * 24f
                            headTiltDeg = 0f
                        }
                        expression = AceExpression.CHEERFUL
                    }
                    subT < 4.5f -> {
                        carriedPart = partForStep
                        aceHoldingWrench = false
                        moveAceToward(attachStandX, speedPx = 64f * d, dt = dt)
                        frontArmAngleDeg = -80f
                        expression = AceExpression.PROUD_PILOT
                        headTiltDeg = -4f
                    }
                    else -> {
                        carriedPart = PlanePartKind.NONE
                        planeBuildStage = max(planeBuildStage, 5 + stepIdx)
                        aceX = attachStandX
                        aceFacing = -supplySide
                        aceHoldingWrench = true
                        expression = if (stepIdx == 2 && subT > 6.0f) AceExpression.BIG_GRIN else AceExpression.TINKER_SQUINT
                        frontArmAngleDeg = -88f + sin(t * 20f) * 22f
                        headTiltDeg = -4f
                        activeBoltSparkProgress = ((subT - 4.5f) * 1.9f) % 1.0f
                        if (stepIdx == 2) {
                            groundPropAngleDeg = (28f + (subT - 4.5f) * 95f) % 360f
                        }
                    }
                }
            }
            t < 37.5f -> {
                // Thorough Preflight Walk-Around Inspection (Nose & Prop -> Wing & Gear -> Tail Rudder -> Fuel Cap!)
                carriedPart = PlanePartKind.NONE
                aceHoldingWrench = false
                planeBuildStage = 7

                val noseX = planeBuildX + supplySide * (34f * u)
                val wingX = planeBuildX + supplySide * (6f * u)
                val tailX = planeBuildX - supplySide * (42f * u)
                val tankX = planeBuildX + supplySide * (13f * u)

                when {
                    t < 28.2f -> {
                        // Station 1: Nose & hand-turning propeller compression check!
                        val arrived = moveAceToward(noseX, speedPx = 58f * d, dt = dt)
                        if (arrived) {
                            aceFacing = -supplySide
                            groundPropAngleDeg = (groundPropAngleDeg + dt * 110f) % 360f
                            frontArmAngleDeg = -96f + sin(t * 8f) * 16f
                            headTiltDeg = -6f
                        }
                        expression = AceExpression.PROUD_PILOT
                    }
                    t < 31.4f -> {
                        // Station 2: Undercarriage tire kick & upper wing strut check!
                        val arrived = moveAceToward(wingX, speedPx = 56f * d, dt = dt)
                        if (arrived) {
                            aceFacing = -supplySide
                            frontArmAngleDeg = -118f
                            headTiltDeg = -16f
                        }
                        expression = AceExpression.CHEERFUL
                    }
                    t < 35.0f -> {
                        // Station 3: Tail fin, rudder & elevator control-surface freedom check!
                        val arrived = moveAceToward(tailX, speedPx = 62f * d, dt = dt)
                        if (arrived) {
                            aceFacing = supplySide
                            frontArmAngleDeg = -86f + sin(t * 11f) * 14f
                            headTiltDeg = -4f
                        }
                        expression = AceExpression.PROUD_PILOT
                    }
                    else -> {
                        // Station 4: Walk forward to fuselage fuel deck & open fuel cap!
                        val arrived = moveAceToward(tankX, speedPx = 62f * d, dt = dt)
                        if (arrived) {
                            aceFacing = -supplySide
                            fuelCapOpen = true
                            frontArmAngleDeg = -92f
                            headTiltDeg = 6f
                        }
                        expression = AceExpression.CHEERFUL
                    }
                }
            }
            t < 41.0f -> {
                // Jog off-screen to grab the aviation fuel nozzle & hose!
                fuelCapOpen = true
                val edgeX = supplyOffscreenX(metrics, u)
                val arrived = moveAceToward(edgeX, speedPx = 88f * d, dt = dt)
                frontArmAngleDeg = -sin(walkCycleRad) * 28f
                expression = AceExpression.CHEERFUL
                if (arrived) {
                    aceHiddenInCockpitOrOffscreen = true
                }
            }
            t < 44.2f -> {
                // Walk back onscreen dragging the rubber fuel hose & chrome/red trigger nozzle!
                aceHiddenInCockpitOrOffscreen = false
                fuelCapOpen = true
                fuelHoseActive = true
                fuelFillRatio = null
                val tankStandX = planeBuildX + supplySide * (20f * u)
                moveAceToward(tankStandX, speedPx = 68f * d, dt = dt)
                aceFacing = -supplySide
                frontArmAngleDeg = -82f
                headTiltDeg = 4f
                expression = AceExpression.PROUD_PILOT
                fuelNozzleDir = -supplySide
                fuelNozzleX = aceX + aceFacing * (8.5f * u)
                fuelNozzleY = aceY - 22.0f * u
            }
            t < 50.6f -> {
                // Pumping aviation fuel into the forward tank (0% -> 100% gauge bar!)
                val tankStandX = planeBuildX + supplySide * (20f * u)
                aceX = tankStandX
                aceFacing = -supplySide
                fuelCapOpen = true
                fuelHoseActive = true
                val ratio = ((t - 44.2f) / 6.0f).coerceIn(0f, 1f)
                fuelFillRatio = ratio
                fuelNozzleDir = -supplySide
                fuelNozzleX = planeBuildX + supplySide * (13.2f * u)
                fuelNozzleY = metrics.floorY - 38.2f * u
                frontArmAngleDeg = -102f
                headTiltDeg = 4f
                expression = if (ratio >= 0.98f) AceExpression.BIG_GRIN else AceExpression.CHEERFUL
            }
            else -> {
                // Stow fuel hose off-screen and trot right back beside the cockpit!
                fuelCapOpen = false
                fuelFillRatio = null
                if (t < 52.3f) {
                    fuelHoseActive = true
                    val edgeX = supplyOffscreenX(metrics, u)
                    moveAceToward(edgeX, speedPx = 98f * d, dt = dt)
                    fuelNozzleDir = supplySide
                    fuelNozzleX = aceX + supplySide * (7.5f * u)
                    fuelNozzleY = aceY - 18.0f * u
                    frontArmAngleDeg = -64f
                } else {
                    fuelHoseActive = false
                    val cockpitStandX = planeBuildX - supplySide * (4.0f * u)
                    val arrived = moveAceToward(cockpitStandX, speedPx = 92f * d, dt = dt)
                    frontArmAngleDeg = -sin(walkCycleRad) * 28f
                    expression = AceExpression.BIG_GRIN
                    if (arrived || t >= 54.4f) {
                        advanceToAct(StoryAct.ACT6_TAKEOFF_AND_FLY)
                    }
                }
            }
        }
    }

    /**
     * ACT 6 (~72.5s): Hops into cockpit (0..2.2s) -> Engine start & prop spinup (2.2..5.2s) ->
     * Takeoff roll & liftoff climb (5.2..11.5s) -> Full 61-second all-screen barnstorming tour
     * across top, middle, and low-pass zones before flying cleanly off-screen!
     */
    private fun updateAct6TakeoffAndFly(dt: Float, metrics: ScreenMetrics, d: Float, u: Float): Boolean {
        val t = actElapsedSec
        val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
        val h = metrics.heightPx.toFloat().coerceAtLeast(640f * d)
        val groundPlaneY = metrics.floorY - 26.0f * u

        // Phase 1 (0..2.2s): Parabolic hop from floor right up into the open leather cockpit!
        if (t < 2.2f) {
            useAirborneBiplaneRenderer = false
            aceHiddenInCockpitOrOffscreen = false
            val cockpitX = planeBuildX - supplySide * (3.0f * u)
            aceX = cockpitX
            aceFacing = supplySide
            val p = (t / 2.2f).coerceIn(0f, 1f)
            aceY = metrics.floorY - p * (19.0f * u)
            aceJumpOffsetY = -sin(p * Math.PI.toFloat()) * (18.0f * u)
            frontArmAngleDeg = -125f
            expression = AceExpression.BIG_GRIN
            return true
        }

        // Switch seamlessly at exact matching pixel coordinates to IllustratedBiplaneRenderer!
        if (!useAirborneBiplaneRenderer) {
            useAirborneBiplaneRenderer = true
            aceHiddenInCockpitOrOffscreen = true
            flightX = planeBuildX
            flightY = groundPlaneY
            flightRenderX = flightX
            flightRenderY = flightY
            flightDir = supplySide
            flightPitchDeg = 0f
            flightPropAngleDeg = groundPropAngleDeg
            flightCurrentLeg = -1
            flightGearExtended = 1f
            flightTurbulence.reset()
            CompanionRuntimeBus.setPlaneAirborne(true)
            snapFlightScarf(u)
        }

        val prevX = flightX
        val prevY = flightY
        val prevZ = flightZScale
        val prevPitch = flightPitchDeg

        when {
            t < 5.2f -> {
                // Phase 2: Engine coughs to life & accelerates to full spinning blur!
                val spinRamp = ((t - 2.2f) / 3.0f).coerceIn(0.15f, 1f)
                flightPropAngleDeg = (flightPropAngleDeg + dt * (280f + 920f * spinRamp)) % 360f
                flightX = planeBuildX
                flightY = groundPlaneY + sin(t * 36f) * (0.55f * u)
                flightDir = supplySide
                flightPitchDeg = 0f
                flightYaw3DDeg = 0f
                flightBarrelRollDeg = 0f
                flightSaluting = false
                flightZScale = 1f
                flightGearExtended = 1f
                flightBankSpring.step(0f, dt)
            }
            t < 11.5f -> {
                // Phase 3: Ground takeoff roll -> nose rotation -> gear retracts smoothly after liftoff!
                flightPropAngleDeg = (flightPropAngleDeg + dt * 1160f) % 360f
                flightDir = supplySide
                flightGearExtended = if (t < 7.2f) 1f else (1f - (t - 7.2f) / 2.2f).coerceIn(0f, 1f)
                val p = ((t - 5.2f) / 6.3f).coerceIn(0f, 1f)
                val endX = if (flightDir > 0) w + 96f * u else -96f * u
                val accelP = p * p * (2.2f - 1.2f * p)
                flightX = planeBuildX + (endX - planeBuildX) * accelP

                val climbP = ((p - 0.18f) / 0.82f).coerceIn(0f, 1f)
                val targetClimbY = (h * 0.24f).coerceAtMost(groundPlaneY - 90f * d)
                flightY = groundPlaneY + (targetClimbY - groundPlaneY) * (climbP * climbP)

                val targetPitch = if (p < 0.18f) 0f else -15f
                flightPitchDeg += (targetPitch - flightPitchDeg) * (dt * 6f).coerceAtMost(1f)
                flightYaw3DDeg = 0f
                flightBarrelRollDeg = 0f
                flightSaluting = false
                flightZScale = 1f
                flightBankSpring.step(sin(p * Math.PI.toFloat()) * 10f, dt)

                // Smoothly sink workshop props out of view once airborne (> 8.2s)
                if (t > 8.2f) {
                    workshopPropsSinkY = (((t - 8.2f) / 2.8f).coerceIn(0f, 1f)) * 52f * u
                }
            }
            t < 72.5f -> {
                // Phase 4 (11.5s .. 72.5s = 61 full seconds!): Continuous 3D space aerobatics & 360° barrel rolls!
                workshopPropsSinkY = 52f * u
                flightGearExtended = 0f
                flightPropAngleDeg = (flightPropAngleDeg + dt * 1240f) % 360f

                val airP = ((t - 11.5f) / 61.0f).coerceIn(0f, 1f)
                val dp = 0.0045f
                CardinalFlight3D.projectSample(airP, -supplySide, w, h, groundPlaneY, u, flightSampleNow)
                CardinalFlight3D.projectSample((airP + dp).coerceAtMost(1f), -supplySide, w, h, groundPlaneY, u, flightSampleNext)

                flightX = flightSampleNow.screenX
                flightY = flightSampleNow.screenY
                flightZScale = flightSampleNow.zScale
                flightBarrelRollDeg = flightSampleNow.barrelRollDeg

                val dxWorld = flightSampleNext.wx - flightSampleNow.wx
                val dzWorld = flightSampleNext.wz - flightSampleNow.wz
                val dyPx = flightSampleNext.screenY - flightSampleNow.screenY
                val dxPx = flightSampleNext.screenX - flightSampleNow.screenX

                if (abs(dxWorld) > 0.0012f) {
                    flightDir = if (dxWorld >= 0f) 1 else -1
                }
                reEntrySide = if (flightDir > 0) 1 else -1

                val horizSpeed = sqrt((abs(dxWorld) * abs(dxWorld) + dzWorld * dzWorld * 0.23f).toDouble()).toFloat()
                val towardWeight = (-dzWorld * 0.48f) / horizSpeed.coerceAtLeast(0.0001f)
                val targetYaw = (towardWeight * 90f).coerceIn(-90f, 90f)
                flightYaw3DDeg += (targetYaw - flightYaw3DDeg) * (1f - exp(-7.5f * dt)).coerceIn(0f, 1f)

                val screenSpeed = sqrt((dxPx * dxPx + dyPx * dyPx * 0.01f).toDouble()).toFloat().coerceAtLeast(2f)
                val rawPitch = Math.toDegrees(atan2(dyPx.toDouble(), screenSpeed.toDouble())).toFloat()
                    .coerceIn(-34f, 34f)
                val prevP = flightPitchDeg
                flightPitchDeg += (rawPitch - flightPitchDeg) * (1f - exp(-8.0f * dt)).coerceIn(0f, 1f)
                val pitchRate = (flightPitchDeg - prevP) / dt.coerceAtLeast(0.008f)
                val targetBank = (pitchRate * 0.9f + towardWeight * 24f + sin(totalStorySec * 1.4f) * 9f).coerceIn(-34f, 34f)
                flightBankSpring.step(targetBank, dt, omega = 6.5f, damping = 0.86f)

                val screenFrac = (flightX / w.coerceAtLeast(1f))
                flightSaluting = screenFrac in 0.30f..0.70f && flightZScale > 0.80f
            }
            else -> {
                CompanionRuntimeBus.setPlaneAirborne(false)
                flightTurbulence.reset()
                return false
            }
        }

        if (t >= 5.2f) {
            flightTurbulence.update(dt, d)
        } else {
            flightTurbulence.reset()
        }

        flightRenderX = flightX + flightTurbulence.offsetX
        flightRenderY = (flightY + flightTurbulence.offsetY).coerceIn(h * 0.10f, groundPlaneY)

        if (t < 5.2f) {
            emitFlightSmoke(dt, d, u, intervalSec = 0.14f)
        } else {
            emitFlightSmoke(dt, d, u, intervalSec = 0.032f)
        }

        val targetHeadYaw = when {
            flightTurbulence.intensity > 0.30f -> 36f
            flightSaluting -> 28f
            else -> 70f
        }
        flightHeadYawSpring.stepAngleDeg(targetHeadYaw, dt, omega = 9f, damping = 0.88f)

        updateSmokePuffs(dt, d)

        flightScarf.update(
            dt = dt,
            anchorX = flightRenderX - flightDir * (5.2f * u),
            anchorY = flightRenderY - (14.8f * u),
            trailingDir = -flightDir,
            density = d,
            scale = activeScale,
            windStrengthDpPerSec = (if (t < 5.2f) 52f else 98f) + flightTurbulence.intensity * 78f,
            segmentLengthDp = 4.6f
        )

        val pSnap = Scene3DBridge.planeSnapshot()
        pSnap.visible = true
        pSnap.screenXPx = flightRenderX
        pSnap.screenYPx = flightRenderY
        pSnap.scale = activeScale * flightZScale
        pSnap.propAngleDeg = flightPropAngleDeg
        pSnap.propRpmNorm = if (t < 5.2f) ((t - 2.2f) / 3.0f).coerceIn(0.18f, 1f) else 1f
        pSnap.gearDown = flightGearExtended
        pSnap.alpha = 1f

        if (t >= 11.5f) {
            pSnap.depthNorm = ((1.92f - flightSampleNow.wz) * 0.45f).coerceIn(-1.2f, 1.2f)
            var fvx = (flightSampleNext.wx - flightSampleNow.wx) * 1.15f
            var fvy = -(flightSampleNext.wy - flightSampleNow.wy) * 0.90f
            var fvz = -(flightSampleNext.wz - flightSampleNow.wz) * 0.52f
            val fLen = sqrt((fvx * fvx + fvy * fvy + fvz * fvz).toDouble()).toFloat()
            if (fLen > 1e-5f) {
                fvx /= fLen; fvy /= fLen; fvz /= fLen
            } else {
                fvx = flightDir.toFloat(); fvy = 0f; fvz = 0f
            }
            pSnap.forwardX = fvx
            pSnap.forwardY = fvy
            pSnap.forwardZ = fvz
            pSnap.rollDeg = flightBarrelRollDeg + flightBankSpring.value + flightTurbulence.bankOffsetDeg
        } else {
            pSnap.depthNorm = 0f
            val climbRad = Rig3DMath.degToRad(-flightPitchDeg)
            pSnap.forwardX = flightDir.toFloat() * cos(climbRad)
            pSnap.forwardY = sin(climbRad)
            pSnap.forwardZ = 0f
            pSnap.rollDeg = flightBankSpring.value + flightTurbulence.bankOffsetDeg
        }

        for (step in 0 until MAX_STORY_PUFFS) {
            val idx = (nextPuffIndex + step) % MAX_STORY_PUFFS
            val age = puffAge[idx]
            if (age >= 0f) {
                val tAge = (age / STORY_PUFF_LIFETIME_SEC).coerceIn(0f, 1f)
                val fade = (1f - tAge) * (1f - tAge * 0.25f)
                val rad = (4.8f + 11.5f * tAge) * u * puffScale[idx]
                Scene3DBridge.addSmoke(
                    xPx = puffX[idx],
                    yPx = puffY[idx],
                    depthNorm = pSnap.depthNorm - 0.1f,
                    radiusPx = rad,
                    alpha = (fade * 0.72f).coerceIn(0f, 1f)
                )
            }
        }

        return true
    }

    private fun emitFlightSmoke(dt: Float, d: Float, u: Float, intervalSec: Float) {
        puffSpawnTimer += dt
        if (puffSpawnTimer >= intervalSec) {
            puffSpawnTimer = 0f
            val yawRad = Rig3DMath.degToRad(flightYaw3DDeg)
            val rollRad = Rig3DMath.degToRad(flightBarrelRollDeg)
            val trailSpan = 34f * u * flightZScale * cos(yawRad)
            val swirlR = 5.5f * u * flightZScale * sin(rollRad)
            puffX[nextPuffIndex] = flightRenderX - flightDir * trailSpan
            puffY[nextPuffIndex] = flightRenderY + (4.5f * u * flightZScale) + swirlR +
                sin(flightTurbulence.gustClock * 26f) * (3.2f * u * flightTurbulence.intensity)
            puffScale[nextPuffIndex] = flightZScale
            puffAge[nextPuffIndex] = 0f
            puffPhase[nextPuffIndex] = Random.nextFloat() * 6.28f
            nextPuffIndex = (nextPuffIndex + 1) % MAX_STORY_PUFFS
        }
        val _unused = d
    }

    private fun updateSmokePuffs(dt: Float, d: Float) {
        for (i in 0 until MAX_STORY_PUFFS) {
            val age = puffAge[i]
            if (age >= 0f) {
                val nextAge = age + dt
                if (nextAge >= STORY_PUFF_LIFETIME_SEC) {
                    puffAge[i] = -1f
                } else {
                    puffAge[i] = nextAge
                    puffX[i] -= flightDir * (9.5f * d) * dt
                    val curlY = (-5.5f + sin(nextAge * 3.4f + puffPhase[i]) * 4.5f) * d
                    puffY[i] += curlY * dt
                }
            }
        }
    }

    private fun snapFlightScarf(u: Float) {
        flightScarf.snapToAnchor(
            anchorX = flightRenderX - flightDir * (5.2f * u),
            anchorY = flightRenderY - (14.8f * u),
            trailingDir = -flightDir,
            segmentLengthPx = 4.6f * u
        )
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun launchFrustratedWrenchThrow(metrics: ScreenMetrics, d: Float, u: Float) {
        aceHoldingWrench = false
        wrenchLooseVisible = true
        wrenchInFlight = true

        wrenchX = aceX + aceFacing * (8.0f * u)
        wrenchY = aceY - 30.0f * u

        val wallX = if (deskSide < 0) 10f * u else (metrics.widthPx - 10f * u)
        val distToWall = abs(wallX - wrenchX).coerceAtLeast(60f * d)
        val timeToWall = 0.52f
        wrenchVx = deskSide * (distToWall / timeToWall)
        wrenchVy = -540f * d
        wrenchRotDeg = -25f
        wrenchSpinDegPerSec = 940f * deskSide
    }

    private fun updateThrownWrenchPhysics(dt: Float, metrics: ScreenMetrics, d: Float, u: Float) {
        if (!wrenchInFlight) return

        val gravity = 980f * d
        wrenchVy += gravity * dt
        wrenchX += wrenchVx * dt
        wrenchY += wrenchVy * dt
        wrenchRotDeg = (wrenchRotDeg + wrenchSpinDegPerSec * dt) % 360f

        val minWallX = 11f * u
        val maxWallX = metrics.widthPx - 11f * u

        if (wrenchX <= minWallX && wrenchVx < 0f) {
            wrenchX = minWallX
            wrenchVx = -wrenchVx * 0.46f
            wrenchSpinDegPerSec = -wrenchSpinDegPerSec * 0.82f
            wallBounceX = 3f * u
            wallBounceY = wrenchY
            wallBounceBurstProgress = 0f
        } else if (wrenchX >= maxWallX && wrenchVx > 0f) {
            wrenchX = maxWallX
            wrenchVx = -wrenchVx * 0.46f
            wrenchSpinDegPerSec = -wrenchSpinDegPerSec * 0.82f
            wallBounceX = metrics.widthPx - 3f * u
            wallBounceY = wrenchY
            wallBounceBurstProgress = 0f
        }

        val floorRestY = metrics.floorY - 2.2f * u
        if (wrenchY >= floorRestY && wrenchVy > 0f) {
            wrenchY = floorRestY
            if (abs(wrenchVy) > 95f * d) {
                wrenchVy = -wrenchVy * 0.34f
                wrenchVx *= 0.58f
                wrenchSpinDegPerSec *= 0.55f
            } else {
                wrenchVy = 0f
                wrenchVx = 0f
                wrenchSpinDegPerSec = 0f
                wrenchRotDeg = 8f
                wrenchInFlight = false
            }
        }
    }

    private fun drawStoryAce(canvas: Canvas, d: Float, scale: Float, u: Float) {
        val poseY = computeAcePoseOffsetY(u) + aceJumpOffsetY

        if (!aceSeated && aceJumpOffsetY > -2f * u) {
            rig.materials.drawSoftShadow(
                canvas = canvas,
                cx = aceX,
                cy = aceY + 0.4f * u,
                rx = 13.0f * u,
                ry = 3.0f * u,
                alphaScale = 1.0f
            )
        }

        canvas.save()
        canvas.translate(aceX, aceY + poseY)
        rig.drawBackAndTorso3D(canvas, storyPose, u)
        canvas.restore()

        scarf.draw(canvas, density = d, scale = scale, baseHalfWidthDp = 2.8f)

        if (carriedPart != PlanePartKind.NONE) {
            props.drawCarriedPlanePart(
                canvas = canvas,
                part = carriedPart,
                cx = aceX + aceFacing * (12.5f * u),
                cy = aceY - 17.5f * u + poseY,
                facing = aceFacing,
                u = u
            )
        }

        canvas.save()
        canvas.translate(aceX, aceY + poseY)
        rig.drawCollarHeadAndFrontArm3D(canvas, storyPose, u)
        if (aceHoldingWrench) {
            rig.computeNearPawPosition(storyPose, u, pawOffsetOut)
            props.drawWrench(
                canvas = canvas,
                cx = pawOffsetOut[0],
                cy = pawOffsetOut[1],
                rotationDeg = aceFacing * (frontArmAngleDeg + 75f),
                u = u
            )
        }
        canvas.restore()

        if (showFrustrationCloud) {
            props.drawFrustrationCloud(
                canvas = canvas,
                cx = aceX,
                cy = aceY - 52f * u + poseY,
                clockSec = totalStorySec,
                u = u
            )
        }

        if (eurekaPopScale > 0.04f) {
            props.drawEurekaBulb(
                canvas = canvas,
                cx = aceX,
                cy = aceY - 50f * u + poseY,
                popScale = eurekaPopScale,
                clockSec = totalStorySec,
                u = u
            )
        }
    }

    private fun computeAcePoseOffsetY(u: Float): Float {
        return if (isMovingHorizontally && !aceSeated) {
            -abs(sin(walkCycleRad)) * 2.2f * u
        } else {
            sin(totalStorySec * 2.8f) * 0.55f * u
        }
    }

    private fun moveAceToward(targetX: Float, speedPx: Float, dt: Float): Boolean {
        val dx = targetX - aceX
        if (abs(dx) <= speedPx * dt + 2f) {
            aceX = targetX
            isMovingHorizontally = false
            return true
        }
        aceFacing = if (dx >= 0f) 1 else -1
        aceX += aceFacing * speedPx * dt
        isMovingHorizontally = true
        return false
    }

    private fun recomputeStageAnchors(metrics: ScreenMetrics, d: Float) {
        val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
        if (deskSide < 0) {
            deskX = 36f * d
            chairX = 63f * d
            planeBuildX = w * 0.47f
            crateTargetX[0] = w - 92f * d
            crateTargetX[1] = w - 60f * d
            crateTargetX[2] = w - 28f * d
        } else {
            deskX = w - 36f * d
            chairX = w - 63f * d
            planeBuildX = w * 0.53f
            crateTargetX[0] = 92f * d
            crateTargetX[1] = 60f * d
            crateTargetX[2] = 28f * d
        }
    }

    private fun supplyOffscreenX(metrics: ScreenMetrics, u: Float): Float {
        return if (supplySide < 0) -65f * u else metrics.widthPx + 65f * u
    }

    private fun advanceToAct(next: StoryAct) {
        currentAct = next
        actElapsedSec = 0f
    }

    companion object {
        private const val MAX_STORY_PUFFS = 72
        private const val STORY_PUFF_LIFETIME_SEC = 2.25f
    }
}
