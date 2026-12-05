package com.screencompanions.app.engine

import android.graphics.Canvas
import com.screencompanions.app.model.GroundActivityType
import com.screencompanions.app.model.MajorSceneType
import com.screencompanions.app.model.PlatformLedge
import com.screencompanions.app.model.StageCommand
import com.screencompanions.app.model.VisibilityState
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

class CharacterActor(
    val pack: CharacterPack,
    initialX: Float,
    initialY: Float
) {
    val controller: CharacterVisualController = pack.createController()

    var x: Float = initialX
        private set
    var y: Float = initialY
        private set
    var vx: Float = 0f
        private set
    var vy: Float = 0f
        private set
    var facing: Int = 1
        private set

    var state: CompanionState = CompanionState.IDLE
        private set
    var stateTimeSec: Float = 0f
        private set
    var stateDurationSec: Float = 2.5f
        private set

    private var currentLedgeId: String? = PhysicsWorld.FLOOR_LEDGE_ID
    private var previousLedgeId: String? = null
    private var walkTargetX: Float = initialX

    private var currentActivity: GroundActivityType = GroundActivityType.NONE
    private var bonkPhaseWalkDir: Int = 1

    private var ladderTargetLedge: PlatformLedge? = null
    private var ladderSide: Int = -1
    private var ladderScreenEdgeSide: Int = -1
    private var ladderBaseX: Float = 0f
    private var ladderFloorY: Float = initialY
    private var ladderTopX: Float = 0f
    private var ladderTopY: Float = 0f
    private var hasLadderInHand: Boolean = false

    private enum class SpecialRunPhase { NONE, RUN_OFF_EDGE, SCENE_ACTIVE, STROLL_BACK_IN }
    private var specialPhase: SpecialRunPhase = SpecialRunPhase.NONE
    private var specialExitSide: Int = 1

    private var lastCompletedScene: MajorSceneType? = null
    private var nextMajorSceneTimerSec: Float = 12f
    private var pausedSpecialState: CompanionState? = null

    private var hasCompletedExit: Boolean = false

    fun isOffScreenExited(): Boolean = hasCompletedExit

    fun isOutOfBounds(world: PhysicsWorld): Boolean {
        val margin = 95f * world.metrics.density
        return x < -margin || x > world.metrics.widthPx + margin ||
            y < -margin || y > world.metrics.heightPx + margin
    }

    fun isBusyWithScene(): Boolean = isRunningMajorScene()

    private fun isRunningMajorScene(): Boolean {
        return state == CompanionState.FETCH_LADDER ||
            state == CompanionState.CARRY_LADDER ||
            state == CompanionState.CLIMB_LADDER ||
            state == CompanionState.PERCH_SHORTCUT ||
            state == CompanionState.GROUND_ACTIVITY ||
            state == CompanionState.SPECIAL_EVENT ||
            state == CompanionState.CONVERTIBLE_EVENT ||
            state == CompanionState.PLANE_STORY_EVENT ||
            state == CompanionState.RUNWAY_FLIGHT_EVENT ||
            state == CompanionState.CAMPFIRE_STORY_EVENT ||
            state == CompanionState.ICON_VILLAGE_STORY_EVENT ||
            state == CompanionState.WINTER_ICE_CLIMB_EVENT ||
            state == CompanionState.WILDERNESS_MOUNTAIN_EVENT ||
            state == CompanionState.CRACK_REPAIR_SCAFFOLD_EVENT
    }

    private fun controllerForState(s: CompanionState?): SpecialEventController? {
        return when (s) {
            CompanionState.SPECIAL_EVENT -> controller.specialEvent
            CompanionState.CONVERTIBLE_EVENT -> controller.convertibleEvent
            CompanionState.PLANE_STORY_EVENT -> controller.planeStoryEvent
            CompanionState.RUNWAY_FLIGHT_EVENT -> controller.runwayFlightEvent
            CompanionState.CAMPFIRE_STORY_EVENT -> controller.campfireStoryEvent
            CompanionState.ICON_VILLAGE_STORY_EVENT -> controller.iconVillageStoryEvent
            CompanionState.WINTER_ICE_CLIMB_EVENT -> controller.winterIceClimbEvent
            CompanionState.WILDERNESS_MOUNTAIN_EVENT -> controller.wildernessMountainEvent
            CompanionState.CRACK_REPAIR_SCAFFOLD_EVENT -> controller.crackRepairScaffoldEvent
            else -> null
        }
    }

    fun onVisibilityChanged(
        newState: VisibilityState,
        world: PhysicsWorld,
        scale: Float
    ) {
        if (newState != VisibilityState.ACTIVE_HOME) {
            if (specialPhase == SpecialRunPhase.SCENE_ACTIVE) {
                val activeCtrl = controllerForState(state)
                if (activeCtrl != null && activeCtrl.supportsPauseAndResume) {
                    activeCtrl.onPauseForAppSwitch()
                    pausedSpecialState = state
                    specialPhase = SpecialRunPhase.NONE
                    if (!newState.shouldRender) {
                        hasCompletedExit = true
                    } else {
                        hasCompletedExit = false
                        currentLedgeId = PhysicsWorld.FLOOR_LEDGE_ID
                        y = world.floorLedge.topY
                        vx = 0f
                        vy = 0f
                        transitionTo(CompanionState.IDLE, durationSec = 2.5f)
                    }
                }
            } else if (pausedSpecialState != null && !newState.shouldRender) {
                hasCompletedExit = true
            }
        } else if (pausedSpecialState != null) {
            val resumed = pausedSpecialState!!
            val ctrl = controllerForState(resumed)
            pausedSpecialState = null
            if (ctrl != null) {
                hasCompletedExit = false
                hasLadderInHand = false
                ladderTargetLedge = null
                currentActivity = GroundActivityType.NONE
                currentLedgeId = PhysicsWorld.FLOOR_LEDGE_ID
                y = world.floorLedge.topY
                vx = 0f
                vy = 0f
                state = resumed
                stateTimeSec = 0f
                stateDurationSec = 900f
                specialPhase = SpecialRunPhase.SCENE_ACTIVE
                ctrl.onResumeOnHomeScreen(world.metrics, world.elevatedLedges, scale)
            }
        }
    }

    fun onHiddenReset() {
        hasLadderInHand = false
        ladderTargetLedge = null
        currentActivity = GroundActivityType.NONE
        specialPhase = SpecialRunPhase.NONE
        controller.onHiddenReset()
    }

    fun resetForWakeEntrance(world: PhysicsWorld, scale: Float) {
        if (pausedSpecialState != null) {
            return
        }
        hasCompletedExit = false
        specialPhase = SpecialRunPhase.NONE
        hasLadderInHand = false
        ladderTargetLedge = null
        currentActivity = GroundActivityType.NONE
        controller.onHiddenReset()

        val d = world.metrics.density.coerceAtLeast(1f)
        val margin = 30f * d * scale
        val enterFromLeft = Random.nextBoolean()

        currentLedgeId = PhysicsWorld.FLOOR_LEDGE_ID
        y = world.floorLedge.topY
        vx = 0f
        vy = 0f

        if (enterFromLeft) {
            x = -margin * 0.35f
            facing = 1
            walkTargetX = world.metrics.widthPx * (0.25f + Random.nextFloat() * 0.35f)
        } else {
            x = world.metrics.widthPx + margin * 0.35f
            facing = -1
            walkTargetX = world.metrics.widthPx * (0.40f + Random.nextFloat() * 0.35f)
        }

        transitionTo(CompanionState.WALK, durationSec = 4.5f)
        nextMajorSceneTimerSec = nextMajorSceneTimerSec.coerceAtMost(10f + Random.nextFloat() * 8f)
    }

    fun beginGracefulExit(world: PhysicsWorld) {
        if (state == CompanionState.EXITING && hasCompletedExit) return
        specialPhase = SpecialRunPhase.NONE
        hasLadderInHand = false
        ladderTargetLedge = null
        currentActivity = GroundActivityType.NONE
        transitionTo(CompanionState.EXITING, durationSec = 0.85f)
        val goRight = x >= world.metrics.widthPx * 0.5f
        facing = if (goRight) 1 else -1
    }

    fun executeStageCommand(
        command: StageCommand,
        world: PhysicsWorld,
        scale: Float,
        intervalSeconds: Int
    ) {
        if (controller.handleCustomCommand(command, world.metrics, scale)) {
            pausedSpecialState = null
            hasCompletedExit = false
            transitionTo(CompanionState.IDLE, durationSec = 900f)
            return
        }
        if (pack.manifest.usesAutonomousControllerLoop) {
            return
        }

        pausedSpecialState = null
        controller.iconVillageStoryEvent?.forceReset()
        hasCompletedExit = false
        specialPhase = SpecialRunPhase.NONE
        hasLadderInHand = false
        ladderTargetLedge = null
        currentActivity = GroundActivityType.NONE
        controller.onHiddenReset()

        val d = world.metrics.density.coerceAtLeast(1f)
        val safeMinX = 52f * d * scale
        val safeMaxX = max(safeMinX + 20f, world.metrics.widthPx - 52f * d * scale)

        currentLedgeId = PhysicsWorld.FLOOR_LEDGE_ID
        y = world.floorLedge.topY
        x = x.coerceIn(safeMinX, safeMaxX)
        vx = 0f
        vy = 0f

        resetMajorTimer(intervalSeconds)

        when (command) {
            is StageCommand.TriggerWave -> {
                transitionTo(CompanionState.WAVE, durationSec = 4.0f)
            }
            is StageCommand.TriggerBiplane -> {
                launchMajorScene(MajorSceneType.RED_BIPLANE, world, scale)
            }
            is StageCommand.TriggerConvertible -> {
                launchMajorScene(MajorSceneType.RED_CONVERTIBLE, world, scale)
            }
            is StageCommand.TriggerPlaneStory -> {
                launchMajorScene(MajorSceneType.PLANE_BUILDER_STORY, world, scale)
            }
            is StageCommand.TriggerRunwayFlight -> {
                launchMajorScene(MajorSceneType.RUNWAY_FLIGHT, world, scale)
            }
            is StageCommand.TriggerIconVillageStory -> {
                launchMajorScene(MajorSceneType.ICON_VILLAGE_STORY, world, scale)
            }
            is StageCommand.TriggerWinterIceClimb -> {
                launchMajorScene(MajorSceneType.WINTER_ICE_CLIMB, world, scale)
            }
            is StageCommand.TriggerWildernessMountain -> {
                launchMajorScene(MajorSceneType.WILDERNESS_MOUNTAIN, world, scale)
            }
            is StageCommand.TriggerCrackRepairScaffold -> {
                launchMajorScene(MajorSceneType.CRACK_REPAIR_SCAFFOLD, world, scale)
            }
            is StageCommand.TriggerDogPackAll -> Unit
            is StageCommand.ClimbIconWithLadder -> {
                launchMajorScene(MajorSceneType.LADDER_SHORTCUT, world, scale)
            }
            is StageCommand.TriggerActivity -> {
                val mapped = when (command.activity) {
                    GroundActivityType.CAMPFIRE -> MajorSceneType.CAMPFIRE
                    GroundActivityType.READING_LAMP -> MajorSceneType.READING_LAMP
                    GroundActivityType.BASKETBALL -> MajorSceneType.BASKETBALL
                    GroundActivityType.BICYCLE -> MajorSceneType.BICYCLE
                    GroundActivityType.BONK_FALL -> MajorSceneType.BONK_FALL
                    GroundActivityType.NONE -> null
                }
                if (mapped != null) {
                    launchMajorScene(mapped, world, scale)
                } else {
                    transitionTo(CompanionState.WAVE, durationSec = 4.0f)
                }
            }
        }
    }

    fun update(
        dt: Float,
        world: PhysicsWorld,
        scale: Float,
        activityEnergy: Float,
        animationIntervalSeconds: Int
    ) {
        val d = world.metrics.density.coerceAtLeast(1f)

        if (pack.manifest.usesAutonomousControllerLoop) {
            stateTimeSec += dt
            if (state == CompanionState.EXITING) {
                hasCompletedExit = true
                onHiddenReset()
                return
            }
            controller.update(dt, snapshot(d, scale), world.metrics, scale)
            return
        }

        if (hasCompletedExit && state != CompanionState.EXITING && pausedSpecialState == null) {
            resetForWakeEntrance(world, scale)
        } else if (state != CompanionState.EXITING &&
            state != CompanionState.SPECIAL_EVENT &&
            state != CompanionState.CONVERTIBLE_EVENT &&
            state != CompanionState.PLANE_STORY_EVENT &&
            state != CompanionState.RUNWAY_FLIGHT_EVENT &&
            state != CompanionState.CAMPFIRE_STORY_EVENT &&
            state != CompanionState.ICON_VILLAGE_STORY_EVENT &&
            state != CompanionState.WINTER_ICE_CLIMB_EVENT &&
            state != CompanionState.WILDERNESS_MOUNTAIN_EVENT &&
            state != CompanionState.CRACK_REPAIR_SCAFFOLD_EVENT &&
            isOutOfBounds(world)
        ) {
            resetForWakeEntrance(world, scale)
        }

        stateTimeSec += dt

        val maxAllowedWait = (animationIntervalSeconds.coerceIn(30, 1800).toFloat() * 0.28f).coerceIn(22f, 90f)
        if (nextMajorSceneTimerSec > maxAllowedWait) {
            nextMajorSceneTimerSec = maxAllowedWait
        }

        if (!isRunningMajorScene() && state != CompanionState.EXITING && state != CompanionState.DROP_DOWN) {
            nextMajorSceneTimerSec -= dt
            if (nextMajorSceneTimerSec <= 0f) {
                resetMajorTimer(animationIntervalSeconds)
                val nextScene = pickNextNonRepeatingScene(world)
                launchMajorScene(nextScene, world, scale)
            }
        }

        if (state == CompanionState.IDLE ||
            state == CompanionState.WALK ||
            state == CompanionState.WAVE ||
            state == CompanionState.PERCH_SHORTCUT ||
            state == CompanionState.GROUND_ACTIVITY
        ) {
            val activeLedge = world.findLedgeById(currentLedgeId)
                ?: world.findMatchingLedgeNear(x, y)?.also { currentLedgeId = it.id }

            if (activeLedge == null) {
                startGentleDropToFloor()
            } else {
                y = activeLedge.topY
                val margin = if (activeLedge.isFloor) 24f * d * scale else 4f * d
                val minX = activeLedge.bounds.left + margin
                val maxX = max(minX, activeLedge.bounds.right - margin)
                x = x.coerceIn(minX, maxX)
            }
        }

        when (state) {
            CompanionState.IDLE -> updateIdle(world, activityEnergy)
            CompanionState.WAVE -> updateWave(world, activityEnergy)
            CompanionState.WALK -> updateWalk(dt, world, activityEnergy)
            CompanionState.FETCH_LADDER -> updateFetchLadder(dt, world, scale)
            CompanionState.CARRY_LADDER -> updateCarryLadder(dt, world)
            CompanionState.CLIMB_LADDER -> updateClimbLadder(dt, world)
            CompanionState.PERCH_SHORTCUT -> updatePerchShortcut(dt, world)
            CompanionState.DROP_DOWN -> updateDropDown(dt, world)
            CompanionState.GROUND_ACTIVITY -> updateGroundActivity(dt, world, scale, activityEnergy)
            CompanionState.SPECIAL_EVENT,
            CompanionState.CONVERTIBLE_EVENT,
            CompanionState.PLANE_STORY_EVENT,
            CompanionState.RUNWAY_FLIGHT_EVENT,
            CompanionState.CAMPFIRE_STORY_EVENT,
            CompanionState.ICON_VILLAGE_STORY_EVENT,
            CompanionState.WINTER_ICE_CLIMB_EVENT,
            CompanionState.WILDERNESS_MOUNTAIN_EVENT,
            CompanionState.CRACK_REPAIR_SCAFFOLD_EVENT -> updateSpecialControllerEvent(dt, world, scale)
            CompanionState.EXITING -> updateExiting(dt, world, scale)
        }

        controller.update(dt, snapshot(d, scale), world.metrics, scale)
    }

    fun draw(canvas: Canvas, world: PhysicsWorld, scale: Float) {
        if (hasCompletedExit) return

        if (specialPhase == SpecialRunPhase.SCENE_ACTIVE) {
            when (state) {
                CompanionState.SPECIAL_EVENT -> {
                    controller.specialEvent?.draw(canvas, world.metrics, scale)
                    return
                }
                CompanionState.CONVERTIBLE_EVENT -> {
                    controller.convertibleEvent?.draw(canvas, world.metrics, scale)
                    return
                }
                CompanionState.PLANE_STORY_EVENT -> {
                    controller.planeStoryEvent?.draw(canvas, world.metrics, scale)
                    return
                }
                CompanionState.RUNWAY_FLIGHT_EVENT -> {
                    controller.runwayFlightEvent?.draw(canvas, world.metrics, scale)
                    return
                }
                CompanionState.CAMPFIRE_STORY_EVENT -> {
                    controller.campfireStoryEvent?.draw(canvas, world.metrics, scale)
                    return
                }
                CompanionState.ICON_VILLAGE_STORY_EVENT -> {
                    controller.iconVillageStoryEvent?.draw(canvas, world.metrics, scale)
                    return
                }
                CompanionState.WINTER_ICE_CLIMB_EVENT -> {
                    controller.winterIceClimbEvent?.draw(canvas, world.metrics, scale)
                    return
                }
                CompanionState.WILDERNESS_MOUNTAIN_EVENT -> {
                    controller.wildernessMountainEvent?.draw(canvas, world.metrics, scale)
                    return
                }
                CompanionState.CRACK_REPAIR_SCAFFOLD_EVENT -> {
                    controller.crackRepairScaffoldEvent?.draw(canvas, world.metrics, scale)
                    return
                }
                else -> Unit
            }
        }

        controller.draw(canvas, snapshot(world.metrics.density, scale), scale, world.metrics.density)
    }

    private fun resetMajorTimer(intervalSeconds: Int) {
        val scaled = (intervalSeconds.coerceIn(30, 1800).toFloat() * 0.24f).coerceIn(18f, 75f)
        nextMajorSceneTimerSec = scaled * (0.85f + Random.nextFloat() * 0.30f)
    }

    private fun pickNextNonRepeatingScene(world: PhysicsWorld): MajorSceneType {
        val candidates = ArrayList<MajorSceneType>(14)
        if (pack.manifest.supportsSpecialEvent) {
            if (controller.specialEvent != null) candidates.add(MajorSceneType.RED_BIPLANE)
            if (controller.convertibleEvent != null) candidates.add(MajorSceneType.RED_CONVERTIBLE)
            if (controller.planeStoryEvent != null) candidates.add(MajorSceneType.PLANE_BUILDER_STORY)
            if (controller.runwayFlightEvent != null) candidates.add(MajorSceneType.RUNWAY_FLIGHT)
            if (controller.winterIceClimbEvent != null) candidates.add(MajorSceneType.WINTER_ICE_CLIMB)
            if (controller.wildernessMountainEvent != null) candidates.add(MajorSceneType.WILDERNESS_MOUNTAIN)
            if (controller.crackRepairScaffoldEvent != null) candidates.add(MajorSceneType.CRACK_REPAIR_SCAFFOLD)
        }
        if (world.elevatedLedges.isNotEmpty()) {
            candidates.add(MajorSceneType.LADDER_SHORTCUT)
            if (controller.iconVillageStoryEvent != null) {
                candidates.add(MajorSceneType.ICON_VILLAGE_STORY)
            }
        }
        candidates.add(MajorSceneType.CAMPFIRE)
        candidates.add(MajorSceneType.READING_LAMP)
        candidates.add(MajorSceneType.BASKETBALL)
        candidates.add(MajorSceneType.BICYCLE)
        candidates.add(MajorSceneType.BONK_FALL)

        val nonRepeating = candidates.filter { it != lastCompletedScene }.ifEmpty { candidates }
        return nonRepeating[Random.nextInt(nonRepeating.size)]
    }

    private fun launchMajorScene(
        scene: MajorSceneType,
        world: PhysicsWorld,
        scale: Float
    ) {
        lastCompletedScene = scene
        val d = world.metrics.density.coerceAtLeast(1f)

        when (scene) {
            MajorSceneType.RED_BIPLANE -> beginSpecialControllerSequence(
                targetState = CompanionState.SPECIAL_EVENT,
                ctrl = controller.specialEvent,
                runOffFirst = true,
                world = world,
                scale = scale
            )
            MajorSceneType.RED_CONVERTIBLE -> beginSpecialControllerSequence(
                targetState = CompanionState.CONVERTIBLE_EVENT,
                ctrl = controller.convertibleEvent,
                runOffFirst = true,
                world = world,
                scale = scale
            )
            MajorSceneType.PLANE_BUILDER_STORY -> beginSpecialControllerSequence(
                targetState = CompanionState.PLANE_STORY_EVENT,
                ctrl = controller.planeStoryEvent,
                runOffFirst = false,
                world = world,
                scale = scale
            )
            MajorSceneType.RUNWAY_FLIGHT -> beginSpecialControllerSequence(
                targetState = CompanionState.RUNWAY_FLIGHT_EVENT,
                ctrl = controller.runwayFlightEvent,
                runOffFirst = false,
                world = world,
                scale = scale
            )
            MajorSceneType.ICON_VILLAGE_STORY -> beginSpecialControllerSequence(
                targetState = CompanionState.ICON_VILLAGE_STORY_EVENT,
                ctrl = controller.iconVillageStoryEvent,
                runOffFirst = false,
                world = world,
                scale = scale
            )
            MajorSceneType.WINTER_ICE_CLIMB -> beginSpecialControllerSequence(
                targetState = CompanionState.WINTER_ICE_CLIMB_EVENT,
                ctrl = controller.winterIceClimbEvent,
                runOffFirst = false,
                world = world,
                scale = scale
            )
            MajorSceneType.WILDERNESS_MOUNTAIN -> beginSpecialControllerSequence(
                targetState = CompanionState.WILDERNESS_MOUNTAIN_EVENT,
                ctrl = controller.wildernessMountainEvent,
                runOffFirst = false,
                world = world,
                scale = scale
            )
            MajorSceneType.CRACK_REPAIR_SCAFFOLD -> beginSpecialControllerSequence(
                targetState = CompanionState.CRACK_REPAIR_SCAFFOLD_EVENT,
                ctrl = controller.crackRepairScaffoldEvent,
                runOffFirst = false,
                world = world,
                scale = scale
            )
            MajorSceneType.LADDER_SHORTCUT -> {
                val target = world.pickShortcutForLadder(currentLedgeId, previousLedgeId)
                if (target != null) {
                    beginLadderSequence(target, world)
                } else {
                    val alt = if (lastCompletedScene == MajorSceneType.CAMPFIRE) {
                        MajorSceneType.READING_LAMP
                    } else {
                        MajorSceneType.CAMPFIRE
                    }
                    launchMajorScene(alt, world, scale)
                }
            }
            MajorSceneType.CAMPFIRE -> {
                val campCtrl = controller.campfireStoryEvent
                if (campCtrl != null) {
                    beginSpecialControllerSequence(
                        targetState = CompanionState.CAMPFIRE_STORY_EVENT,
                        ctrl = campCtrl,
                        runOffFirst = false,
                        world = world,
                        scale = scale
                    )
                } else {
                    startGroundActivity(
                        activity = GroundActivityType.CAMPFIRE,
                        durationSec = 72f,
                        world = world,
                        scale = scale
                    )
                }
            }
            MajorSceneType.READING_LAMP -> startGroundActivity(
                activity = GroundActivityType.READING_LAMP,
                durationSec = 70f,
                world = world,
                scale = scale
            )
            MajorSceneType.BASKETBALL -> startGroundActivity(
                activity = GroundActivityType.BASKETBALL,
                durationSec = 70f,
                world = world,
                scale = scale
            )
            MajorSceneType.BICYCLE -> startGroundActivity(
                activity = GroundActivityType.BICYCLE,
                durationSec = 66f,
                world = world,
                scale = scale
            )
            MajorSceneType.BONK_FALL -> {
                bonkPhaseWalkDir = if (x < world.metrics.widthPx * 0.5f) 1 else -1
                facing = bonkPhaseWalkDir
                val pad = 42f * d * scale
                x = x.coerceIn(pad, max(pad + 10f, world.metrics.widthPx - pad))
                startGroundActivity(
                    activity = GroundActivityType.BONK_FALL,
                    durationSec = 64f,
                    world = world,
                    scale = scale
                )
            }
        }
    }

    private fun startGroundActivity(
        activity: GroundActivityType,
        durationSec: Float,
        world: PhysicsWorld,
        scale: Float
    ) {
        hasLadderInHand = false
        ladderTargetLedge = null
        specialPhase = SpecialRunPhase.NONE

        val d = world.metrics.density.coerceAtLeast(1f)
        if (activity == GroundActivityType.BASKETBALL) {
            currentLedgeId = PhysicsWorld.FLOOR_LEDGE_ID
            y = world.floorLedge.topY
            val leftWall = Random.nextBoolean()
            facing = if (leftWall) -1 else 1
            x = if (leftWall) 72f * d * scale else (world.metrics.widthPx - 72f * d * scale)
        } else if (activity == GroundActivityType.CAMPFIRE || activity == GroundActivityType.READING_LAMP) {
            val margin = 74f * d * scale
            if (currentLedgeId == PhysicsWorld.FLOOR_LEDGE_ID) {
                x = x.coerceIn(margin, max(margin + 10f, world.metrics.widthPx - margin))
                facing = if (x > world.metrics.widthPx * 0.62f) -1 else if (x < world.metrics.widthPx * 0.38f) 1 else facing
            }
        } else if (activity == GroundActivityType.BICYCLE) {
            currentLedgeId = PhysicsWorld.FLOOR_LEDGE_ID
            y = world.floorLedge.topY
        }

        currentActivity = activity
        vx = 0f
        vy = 0f
        transitionTo(CompanionState.GROUND_ACTIVITY, durationSec = durationSec)
    }

    private fun beginSpecialControllerSequence(
        targetState: CompanionState,
        ctrl: SpecialEventController?,
        runOffFirst: Boolean,
        world: PhysicsWorld,
        scale: Float
    ) {
        if (ctrl == null) {
            transitionTo(CompanionState.WAVE, durationSec = 4f)
            return
        }
        hasLadderInHand = false
        ladderTargetLedge = null
        currentActivity = GroundActivityType.NONE

        specialExitSide = if (x < world.metrics.widthPx * 0.5f) -1 else 1

        if (runOffFirst) {
            specialPhase = SpecialRunPhase.RUN_OFF_EDGE
            facing = specialExitSide
            transitionTo(targetState, durationSec = 120f)
        } else {
            currentLedgeId = PhysicsWorld.FLOOR_LEDGE_ID
            y = world.floorLedge.topY
            vx = 0f
            vy = 0f
            specialPhase = SpecialRunPhase.SCENE_ACTIVE
            ctrl.start(
                exitSide = specialExitSide,
                metrics = world.metrics,
                ledges = world.elevatedLedges,
                scale = scale
            )
            transitionTo(targetState, durationSec = 320f)
        }
    }

    private fun updateSpecialControllerEvent(dt: Float, world: PhysicsWorld, scale: Float) {
        val activeCtrl = when (state) {
            CompanionState.SPECIAL_EVENT -> controller.specialEvent
            CompanionState.CONVERTIBLE_EVENT -> controller.convertibleEvent
            CompanionState.PLANE_STORY_EVENT -> controller.planeStoryEvent
            CompanionState.RUNWAY_FLIGHT_EVENT -> controller.runwayFlightEvent
            CompanionState.CAMPFIRE_STORY_EVENT -> controller.campfireStoryEvent
            CompanionState.ICON_VILLAGE_STORY_EVENT -> controller.iconVillageStoryEvent
            CompanionState.WINTER_ICE_CLIMB_EVENT -> controller.winterIceClimbEvent
            CompanionState.WILDERNESS_MOUNTAIN_EVENT -> controller.wildernessMountainEvent
            CompanionState.CRACK_REPAIR_SCAFFOLD_EVENT -> controller.crackRepairScaffoldEvent
            else -> null
        }
        if (activeCtrl == null) {
            specialPhase = SpecialRunPhase.NONE
            transitionTo(CompanionState.IDLE, durationSec = 3f)
            return
        }

        val d = world.metrics.density.coerceAtLeast(1f)
        val offscreenMargin = 78f * d * scale

        when (specialPhase) {
            SpecialRunPhase.RUN_OFF_EDGE -> {
                val runSpeed = pack.manifest.walkSpeedDpPerSec * 1.55f * d
                facing = specialExitSide
                vx = specialExitSide * runSpeed
                x += vx * dt

                if (y < world.floorLedge.topY) {
                    vy = (vy + world.gravityPxPerSec2 * dt).coerceAtMost(world.maxFallSpeedPxPerSec)
                    y = min(world.floorLedge.topY, y + vy * dt)
                } else {
                    vy = 0f
                }

                val clearedEdge = (specialExitSide < 0 && x < -offscreenMargin) ||
                    (specialExitSide > 0 && x > world.metrics.widthPx + offscreenMargin)

                if (clearedEdge) {
                    vx = 0f
                    vy = 0f
                    specialPhase = SpecialRunPhase.SCENE_ACTIVE
                    activeCtrl.start(
                        exitSide = specialExitSide,
                        metrics = world.metrics,
                        ledges = world.elevatedLedges,
                        scale = scale
                    )
                }
            }

            SpecialRunPhase.SCENE_ACTIVE -> {
                val stillActive = activeCtrl.update(dt, world.metrics)
                if (!stillActive) {
                    val side = activeCtrl.reEntrySide
                    currentLedgeId = PhysicsWorld.FLOOR_LEDGE_ID
                    y = world.floorLedge.topY
                    vy = 0f
                    if (side < 0) {
                        x = -offscreenMargin * 0.65f
                        facing = 1
                        walkTargetX = world.metrics.widthPx * (0.24f + Random.nextFloat() * 0.24f)
                    } else {
                        x = world.metrics.widthPx + offscreenMargin * 0.65f
                        facing = -1
                        walkTargetX = world.metrics.widthPx * (0.52f + Random.nextFloat() * 0.24f)
                    }
                    specialPhase = SpecialRunPhase.STROLL_BACK_IN
                }
            }

            SpecialRunPhase.STROLL_BACK_IN -> {
                val speed = pack.manifest.walkSpeedDpPerSec * 1.1f * d
                val dx = walkTargetX - x
                if (abs(dx) <= speed * dt + 3f) {
                    x = walkTargetX
                    vx = 0f
                    specialPhase = SpecialRunPhase.NONE
                    transitionTo(CompanionState.WAVE, durationSec = 3.2f)
                } else {
                    facing = if (dx >= 0f) 1 else -1
                    vx = facing * speed
                    x += vx * dt
                }
            }

            SpecialRunPhase.NONE -> {
                transitionTo(CompanionState.IDLE, durationSec = 3f)
            }
        }
    }

    private fun updateIdle(world: PhysicsWorld, energy: Float) {
        vx = 0f
        vy = 0f
        if (stateTimeSec >= stateDurationSec / energy.coerceAtLeast(0.5f)) {
            chooseCasualHangoutBehavior(world)
        }
    }

    private fun updateWave(world: PhysicsWorld, energy: Float) {
        vx = 0f
        vy = 0f
        if (stateTimeSec >= stateDurationSec) {
            chooseCasualHangoutBehavior(world)
        }
    }

    private fun updateWalk(dt: Float, world: PhysicsWorld, energy: Float) {
        val d = world.metrics.density.coerceAtLeast(1f)
        val speed = pack.manifest.walkSpeedDpPerSec * d * (0.85f + 0.22f * energy)
        val dx = walkTargetX - x
        facing = if (dx >= 0f) 1 else -1

        if (abs(dx) <= speed * dt + 2f) {
            x = walkTargetX
            vx = 0f
            chooseCasualHangoutBehavior(world)
            return
        }

        vx = facing * speed
        x += vx * dt

        if (stateTimeSec >= stateDurationSec) {
            vx = 0f
            chooseCasualHangoutBehavior(world)
        }
    }

    private fun beginLadderSequence(target: PlatformLedge, world: PhysicsWorld) {
        hasLadderInHand = false
        currentActivity = GroundActivityType.NONE
        ladderTargetLedge = target
        ladderFloorY = world.floorLedge.topY
        ladderSide = if (target.bounds.left > 56f * world.metrics.density) -1 else 1
        ladderScreenEdgeSide = if (x < world.metrics.widthPx * 0.5f) -1 else 1
        transitionTo(CompanionState.FETCH_LADDER, durationSec = 14f)
    }

    private fun updateFetchLadder(dt: Float, world: PhysicsWorld, scale: Float) {
        val target = ladderTargetLedge?.let { world.findLedgeById(it.id) }
        if (target == null) {
            ladderTargetLedge = null
            chooseCasualHangoutBehavior(world)
            return
        }

        val d = world.metrics.density.coerceAtLeast(1f)
        if (y < world.floorLedge.topY - 2f) {
            vy = (vy + world.gravityPxPerSec2 * dt).coerceAtMost(world.maxFallSpeedPxPerSec)
            y = min(world.floorLedge.topY, y + vy * dt)
            if (y >= world.floorLedge.topY) {
                vy = 0f
                currentLedgeId = PhysicsWorld.FLOOR_LEDGE_ID
            }
            return
        }

        val edgeTargetX = if (ladderScreenEdgeSide < 0) 14f * d * scale else (world.metrics.widthPx - 14f * d * scale)
        val dx = edgeTargetX - x
        val speed = pack.manifest.walkSpeedDpPerSec * 1.2f * d

        if (abs(dx) <= speed * dt + 3f) {
            x = edgeTargetX
            vx = 0f
            hasLadderInHand = true
            ladderFloorY = world.floorLedge.topY
            val sideOffset = 10f * d
            ladderBaseX = if (ladderSide < 0) {
                (target.bounds.left - sideOffset - 12f * d).coerceAtLeast(16f * d)
            } else {
                (target.bounds.right + sideOffset + 12f * d).coerceAtMost(world.metrics.widthPx - 16f * d)
            }
            ladderTopX = if (ladderSide < 0) target.bounds.left else target.bounds.right
            ladderTopY = target.topY
            transitionTo(CompanionState.CARRY_LADDER, durationSec = 12f)
        } else {
            facing = if (dx >= 0f) 1 else -1
            vx = facing * speed
            x += vx * dt
        }
    }

    private fun updateCarryLadder(dt: Float, world: PhysicsWorld) {
        val target = ladderTargetLedge?.let { world.findLedgeById(it.id) }
        if (target == null) {
            hasLadderInHand = false
            ladderTargetLedge = null
            transitionTo(CompanionState.IDLE, durationSec = 2f)
            return
        }

        val d = world.metrics.density.coerceAtLeast(1f)
        val dx = ladderBaseX - x
        val carrySpeed = pack.manifest.walkSpeedDpPerSec * 0.90f * d

        if (abs(dx) <= carrySpeed * dt + 3f) {
            x = ladderBaseX
            vx = 0f
            ladderFloorY = world.floorLedge.topY
            facing = if (ladderSide < 0) 1 else -1
            transitionTo(CompanionState.CLIMB_LADDER, durationSec = 15f)
        } else {
            facing = if (dx >= 0f) 1 else -1
            vx = facing * carrySpeed
            x += vx * dt
        }
    }

    private fun updateClimbLadder(dt: Float, world: PhysicsWorld) {
        val target = ladderTargetLedge?.let { world.findLedgeById(it.id) }
        if (target == null) {
            hasLadderInHand = false
            ladderTargetLedge = null
            startGentleDropToFloor()
            return
        }

        val d = world.metrics.density.coerceAtLeast(1f)
        val climbSpeed = pack.manifest.climbSpeedDpPerSec * d
        val totalRise = max(1f, world.floorLedge.topY - target.topY)
        y -= climbSpeed * dt
        val progress = ((world.floorLedge.topY - y) / totalRise).coerceIn(0f, 1f)
        x = ladderBaseX + (ladderTopX - ladderBaseX) * progress
        facing = if (ladderSide < 0) 1 else -1
        vx = 0f
        vy = -climbSpeed

        if (y <= target.topY) {
            y = target.topY
            x = target.centerX
            vy = 0f
            hasLadderInHand = false
            previousLedgeId = currentLedgeId
            currentLedgeId = target.id
            ladderTargetLedge = null
            transitionTo(CompanionState.PERCH_SHORTCUT, durationSec = 62f)
        }
    }

    private fun updatePerchShortcut(dt: Float, world: PhysicsWorld) {
        val activeLedge = world.findLedgeById(currentLedgeId)
        if (activeLedge == null || activeLedge.isFloor) {
            startGentleDropToFloor()
            return
        }

        val d = world.metrics.density.coerceAtLeast(1f)
        val phase = (stateTimeSec % 16f)
        when {
            phase < 4.5f -> {
                val targetX = activeLedge.centerX + 8f * d
                val dx = targetX - x
                if (abs(dx) > 1.5f) {
                    facing = if (dx >= 0f) 1 else -1
                    vx = facing * 18f * d
                    x += vx * dt
                } else {
                    vx = 0f
                }
            }
            phase < 8.0f -> {
                vx = 0f
                facing = 1
            }
            phase < 12.5f -> {
                val targetX = activeLedge.centerX - 8f * d
                val dx = targetX - x
                if (abs(dx) > 1.5f) {
                    facing = if (dx >= 0f) 1 else -1
                    vx = facing * 18f * d
                    x += vx * dt
                } else {
                    vx = 0f
                }
            }
            else -> {
                vx = 0f
                facing = -1
            }
        }

        if (stateTimeSec >= stateDurationSec) {
            startGentleDropToFloor()
        }
    }

    private fun updateDropDown(dt: Float, world: PhysicsWorld) {
        val prevY = y
        vy = (vy + world.gravityPxPerSec2 * 0.65f * dt).coerceAtMost(world.maxFallSpeedPxPerSec)
        y += vy * dt

        val caught = world.sweepDownwardLanding(x, prevY, y)
        if (caught != null) {
            y = caught.topY
            vx = 0f
            vy = 0f
            previousLedgeId = currentLedgeId
            currentLedgeId = caught.id
            transitionTo(CompanionState.IDLE, durationSec = 2.5f)
        }
    }

    private fun updateGroundActivity(dt: Float, world: PhysicsWorld, scale: Float, energy: Float) {
        val d = world.metrics.density.coerceAtLeast(1f)
        when (currentActivity) {
            GroundActivityType.BICYCLE -> {
                val lapCycle = stateTimeSec % 14f
                val speedFactor = if (lapCycle in 11.5f..13.2f) 0.45f else 1.0f
                val bikeSpeed = 78f * d * speedFactor
                val minX = 38f * d * scale
                val maxX = max(minX + 20f, world.metrics.widthPx - 38f * d * scale)
                x += facing * bikeSpeed * dt
                if (x >= maxX) {
                    x = maxX
                    facing = -1
                } else if (x <= minX) {
                    x = minX
                    facing = 1
                }
                vx = facing * bikeSpeed
            }
            GroundActivityType.BONK_FALL -> {
                val cycle = stateTimeSec % 32f
                val minX = 42f * d * scale
                val maxX = max(minX + 20f, world.metrics.widthPx - 42f * d * scale)
                when {
                    cycle < 4.5f -> {
                        val jogSpeed = 74f * d
                        x += bonkPhaseWalkDir * jogSpeed * dt
                        if (x >= maxX) {
                            x = maxX
                            bonkPhaseWalkDir = -1
                        } else if (x <= minX) {
                            x = minX
                            bonkPhaseWalkDir = 1
                        }
                        facing = bonkPhaseWalkDir
                        vx = bonkPhaseWalkDir * jogSpeed
                    }
                    cycle < 18.0f -> {
                        vx = 0f
                    }
                    else -> {
                        val tiptoeSpeed = 28f * d
                        val dir = if ((cycle.toInt() / 4) % 2 == 0) -bonkPhaseWalkDir else bonkPhaseWalkDir
                        x = (x + dir * tiptoeSpeed * dt).coerceIn(minX, maxX)
                        facing = dir
                        vx = dir * tiptoeSpeed
                    }
                }
            }
            else -> {
                vx = 0f
                vy = 0f
            }
        }

        if (stateTimeSec >= stateDurationSec) {
            currentActivity = GroundActivityType.NONE
            vx = 0f
            val _unused = energy
            chooseCasualHangoutBehavior(world)
        }
    }

    private fun updateExiting(dt: Float, world: PhysicsWorld, scale: Float) {
        val d = world.metrics.density.coerceAtLeast(1f)
        val margin = 88f * d * scale
        val exitSpeed = pack.manifest.walkSpeedDpPerSec * 3.4f * d

        vx = facing * exitSpeed
        x += vx * dt

        if (y < world.floorLedge.topY) {
            vy = (vy + world.gravityPxPerSec2 * dt).coerceAtMost(world.maxFallSpeedPxPerSec)
            y = min(world.floorLedge.topY, y + vy * dt)
        }

        if (x < -margin || x > world.metrics.widthPx + margin || stateTimeSec >= 1.85f) {
            hasCompletedExit = true
            vx = 0f
            vy = 0f
            onHiddenReset()
        }
    }

    private fun chooseCasualHangoutBehavior(world: PhysicsWorld) {
        val m = pack.manifest
        val currentLedge = world.findLedgeById(currentLedgeId) ?: world.floorLedge
        val d = world.metrics.density.coerceAtLeast(1f)

        val total = m.idleWeight + m.walkWeight + m.waveWeight
        var roll = Random.nextFloat() * total

        roll -= m.walkWeight
        if (roll <= 0f) {
            val pad = if (currentLedge.isFloor) 34f * d else 6f * d
            val minX = currentLedge.bounds.left + pad
            val maxX = max(minX, currentLedge.bounds.right - pad)

            if (maxX - minX > 16f * d) {
                val maxStride = if (currentLedge.isFloor) 210f * d else currentLedge.width
                val rawTarget = minX + Random.nextFloat() * (maxX - minX)
                walkTargetX = if (abs(rawTarget - x) > maxStride) {
                    x + (if (rawTarget > x) 1f else -1f) * maxStride
                } else {
                    rawTarget
                }.coerceIn(minX, maxX)

                transitionTo(CompanionState.WALK, durationSec = 4.5f)
                return
            }
        }

        roll -= m.waveWeight
        if (roll <= 0f) {
            transitionTo(CompanionState.WAVE, durationSec = 3.0f + Random.nextFloat() * 1.2f)
            return
        }

        transitionTo(CompanionState.IDLE, durationSec = 3.0f + Random.nextFloat() * 3.5f)
    }

    private fun startGentleDropToFloor() {
        hasLadderInHand = false
        ladderTargetLedge = null
        currentActivity = GroundActivityType.NONE
        currentLedgeId = null
        vy = 0f
        vx = 0f
        transitionTo(CompanionState.DROP_DOWN, durationSec = 3.0f)
    }

    private fun transitionTo(next: CompanionState, durationSec: Float) {
        state = next
        stateTimeSec = 0f
        stateDurationSec = durationSec
    }

    private fun snapshot(density: Float, scale: Float): ActorSnapshot {
        val d = density.coerceAtLeast(1f)
        val ladderInfo = when {
            state == CompanionState.CARRY_LADDER && hasLadderInHand && ladderTargetLedge != null -> {
                val target = ladderTargetLedge!!
                val ladderHeight = max(48f * d, (y - target.topY) + 12f * d)
                LadderRenderInfo(
                    baseX = x + facing * (8f * d * scale),
                    baseY = y - 10f * d * scale,
                    topX = x + facing * (22f * d * scale),
                    topY = y - 10f * d * scale - ladderHeight,
                    isCarried = true
                )
            }
            state == CompanionState.CLIMB_LADDER && ladderTargetLedge != null -> {
                LadderRenderInfo(
                    baseX = ladderBaseX,
                    baseY = ladderFloorY,
                    topX = ladderTopX,
                    topY = ladderTopY,
                    isCarried = false
                )
            }
            else -> null
        }

        val grounded = state == CompanionState.IDLE ||
            state == CompanionState.WALK ||
            (state == CompanionState.FETCH_LADDER && y >= ladderFloorY - 4f * d) ||
            state == CompanionState.CARRY_LADDER ||
            state == CompanionState.PERCH_SHORTCUT ||
            state == CompanionState.WAVE ||
            state == CompanionState.GROUND_ACTIVITY

        val reportedState = when {
            state == CompanionState.FETCH_LADDER ||
                state == CompanionState.CARRY_LADDER ||
                state == CompanionState.EXITING -> CompanionState.WALK
            (state == CompanionState.SPECIAL_EVENT ||
                state == CompanionState.CONVERTIBLE_EVENT ||
                state == CompanionState.PLANE_STORY_EVENT ||
                state == CompanionState.RUNWAY_FLIGHT_EVENT ||
                state == CompanionState.CAMPFIRE_STORY_EVENT ||
                state == CompanionState.ICON_VILLAGE_STORY_EVENT) &&
                (specialPhase == SpecialRunPhase.RUN_OFF_EDGE || specialPhase == SpecialRunPhase.STROLL_BACK_IN) ->
                CompanionState.WALK
            state == CompanionState.PERCH_SHORTCUT -> {
                val p = stateTimeSec % 16f
                when {
                    abs(vx) > 2f -> CompanionState.WALK
                    p in 4.8f..7.6f || p in 12.8f..15.6f -> CompanionState.WAVE
                    else -> CompanionState.PERCH_SHORTCUT
                }
            }
            else -> state
        }

        return ActorSnapshot(
            x = x,
            y = y,
            vx = vx,
            vy = vy,
            facing = facing,
            state = reportedState,
            stateTimeSec = stateTimeSec,
            stateDurationSec = stateDurationSec,
            isGrounded = grounded,
            activityType = currentActivity,
            ladderInfo = ladderInfo
        )
    }
}
