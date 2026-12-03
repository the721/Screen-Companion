package com.screencompanions.app.engine

import android.graphics.Canvas
import com.screencompanions.app.model.GroundActivityType
import com.screencompanions.app.model.PlatformLedge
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

    private var stateDurationSec: Float = 2.2f
    private var currentLedgeId: String? = PhysicsWorld.FLOOR_LEDGE_ID
    private var previousLedgeId: String? = null
    private var walkTargetX: Float = initialX

    private var currentActivity: GroundActivityType = GroundActivityType.NONE

    private var ladderTargetLedge: PlatformLedge? = null
    private var ladderSide: Int = -1
    private var ladderScreenEdgeSide: Int = -1
    private var ladderBaseX: Float = 0f
    private var ladderFloorY: Float = initialY
    private var ladderTopX: Float = 0f
    private var ladderTopY: Float = 0f
    private var hasLadderInHand: Boolean = false

    private enum class VehiclePhase { NONE, RUN_OFF_EDGE, VEHICLE_ACTIVE, STROLL_BACK_IN }
    private var vehiclePhase: VehiclePhase = VehiclePhase.NONE
    private var vehicleExitSide: Int = 1
    private var isConvertibleRun: Boolean = false
    private var vehicleCooldownSec: Float = Random.nextFloat() * 45f + 45f

    private var hasCompletedExit: Boolean = false

    fun isOffScreenExited(): Boolean = hasCompletedExit

    fun isOutOfBounds(world: PhysicsWorld): Boolean {
        val margin = 80f * world.metrics.density
        return x < -margin || x > world.metrics.widthPx + margin ||
            y < -margin || y > world.metrics.heightPx + margin
    }

    fun onHiddenReset() {
        hasLadderInHand = false
        ladderTargetLedge = null
        currentActivity = GroundActivityType.NONE
        vehiclePhase = VehiclePhase.NONE
        controller.onHiddenReset()
    }

    fun resetForWakeEntrance(world: PhysicsWorld, scale: Float) {
        hasCompletedExit = false
        vehiclePhase = VehiclePhase.NONE
        hasLadderInHand = false
        ladderTargetLedge = null
        currentActivity = GroundActivityType.NONE
        controller.onHiddenReset()

        val d = world.metrics.density
        val margin = 32f * d * scale
        val enterFromLeft = Random.nextBoolean()

        currentLedgeId = PhysicsWorld.FLOOR_LEDGE_ID
        y = world.floorLedge.topY
        vx = 0f
        vy = 0f

        if (enterFromLeft) {
            x = -margin * 0.4f
            facing = 1
            walkTargetX = world.metrics.widthPx * (0.25f + Random.nextFloat() * 0.35f)
        } else {
            x = world.metrics.widthPx + margin * 0.4f
            facing = -1
            walkTargetX = world.metrics.widthPx * (0.40f + Random.nextFloat() * 0.35f)
        }

        transitionTo(CompanionState.WALK, durationSec = 4.5f)
    }

    fun beginGracefulExit(world: PhysicsWorld) {
        if (state == CompanionState.EXITING && hasCompletedExit) return
        vehiclePhase = VehiclePhase.NONE
        hasLadderInHand = false
        ladderTargetLedge = null
        currentActivity = GroundActivityType.NONE
        transitionTo(CompanionState.EXITING, durationSec = 0.85f)
        val goRight = x >= world.metrics.widthPx * 0.5f
        facing = if (goRight) 1 else -1
    }

    fun triggerImmediateWave() {
        if (state == CompanionState.EXITING ||
            state == CompanionState.SPECIAL_EVENT ||
            state == CompanionState.CONVERTIBLE_EVENT
        ) return
        hasLadderInHand = false
        currentActivity = GroundActivityType.NONE
        vx = 0f
        vy = 0f
        transitionTo(CompanionState.WAVE, durationSec = 2.6f)
    }

    fun triggerImmediateSpecialEvent(world: PhysicsWorld) {
        if (!pack.manifest.supportsSpecialEvent || controller.specialEvent == null) return
        beginVehicleSequence(world, convertible = false)
    }

    fun triggerImmediateConvertible(world: PhysicsWorld) {
        if (!pack.manifest.supportsSpecialEvent || controller.convertibleEvent == null) return
        beginVehicleSequence(world, convertible = true)
    }

    fun triggerImmediateLadderClimb(world: PhysicsWorld) {
        if (state == CompanionState.EXITING) return
        val target = world.pickShortcutForLadder(currentLedgeId, previousLedgeId)
        if (target != null) {
            beginLadderSequence(target, world)
        } else {
            triggerImmediateWave()
        }
    }

    fun triggerImmediateActivity(activity: GroundActivityType, world: PhysicsWorld) {
        if (state == CompanionState.EXITING) return
        hasLadderInHand = false
        ladderTargetLedge = null
        vehiclePhase = VehiclePhase.NONE

        val d = world.metrics.density
        if (activity == GroundActivityType.BASKETBALL) {
            currentLedgeId = PhysicsWorld.FLOOR_LEDGE_ID
            y = world.floorLedge.topY
            val leftWall = Random.nextBoolean()
            facing = if (leftWall) -1 else 1
            x = if (leftWall) 64f * d else (world.metrics.widthPx - 64f * d)
        }

        currentActivity = activity
        vx = 0f
        vy = 0f

        val duration = when (activity) {
            GroundActivityType.CAMPFIRE -> 9.0f
            GroundActivityType.READING_LAMP -> 9.0f
            GroundActivityType.BASKETBALL -> 8.5f
            GroundActivityType.BICYCLE -> 7.5f
            GroundActivityType.BONK_FALL -> 2.8f
            GroundActivityType.NONE -> 2.0f
        }
        transitionTo(CompanionState.GROUND_ACTIVITY, durationSec = duration)
    }

    fun update(
        dt: Float,
        world: PhysicsWorld,
        scale: Float,
        activityEnergy: Float,
        biplaneIntervalMinutes: Int
    ) {
        val d = world.metrics.density.coerceAtLeast(1f)
        if (hasCompletedExit && state != CompanionState.EXITING) {
            resetForWakeEntrance(world, scale)
        } else if (state != CompanionState.EXITING &&
            state != CompanionState.SPECIAL_EVENT &&
            state != CompanionState.CONVERTIBLE_EVENT &&
            isOutOfBounds(world)
        ) {
            resetForWakeEntrance(world, scale)
        }
        stateTimeSec += dt

        if (pack.manifest.supportsSpecialEvent &&
            state != CompanionState.SPECIAL_EVENT &&
            state != CompanionState.CONVERTIBLE_EVENT &&
            state != CompanionState.EXITING &&
            !hasLadderInHand
        ) {
            vehicleCooldownSec -= dt
            if (vehicleCooldownSec <= 0f && (state == CompanionState.IDLE || state == CompanionState.WALK)) {
                val baseSec = biplaneIntervalMinutes.coerceAtLeast(2) * 60f
                vehicleCooldownSec = baseSec * (0.8f + Random.nextFloat() * 0.4f)
                beginVehicleSequence(world, convertible = Random.nextBoolean())
            }
        }

        if (state == CompanionState.IDLE ||
            state == CompanionState.WALK ||
            state == CompanionState.WAVE ||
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
            CompanionState.DROP_DOWN -> updateDropDown(dt, world)
            CompanionState.GROUND_ACTIVITY -> updateGroundActivity(dt, world, scale, activityEnergy)
            CompanionState.SPECIAL_EVENT,
            CompanionState.CONVERTIBLE_EVENT -> updateVehicleEvent(dt, world, scale)
            CompanionState.EXITING -> updateExiting(dt, world, scale)
        }

        controller.update(dt, snapshot(d, scale), world.metrics, scale)
    }

    fun draw(canvas: Canvas, world: PhysicsWorld, scale: Float) {
        if (hasCompletedExit) return

        if (state == CompanionState.SPECIAL_EVENT && vehiclePhase == VehiclePhase.VEHICLE_ACTIVE) {
            controller.specialEvent?.draw(canvas, world.metrics, scale)
            return
        }
        if (state == CompanionState.CONVERTIBLE_EVENT && vehiclePhase == VehiclePhase.VEHICLE_ACTIVE) {
            controller.convertibleEvent?.draw(canvas, world.metrics, scale)
            return
        }

        controller.draw(canvas, snapshot(world.metrics.density, scale), scale, world.metrics.density)
    }

    private fun updateIdle(world: PhysicsWorld, energy: Float) {
        vx = 0f
        vy = 0f
        if (stateTimeSec >= stateDurationSec / energy.coerceAtLeast(0.5f)) {
            chooseNextBehavior(world, energy)
        }
    }

    private fun updateWave(world: PhysicsWorld, energy: Float) {
        vx = 0f
        vy = 0f
        if (stateTimeSec >= stateDurationSec) {
            chooseNextBehavior(world, energy)
        }
    }

    private fun updateWalk(dt: Float, world: PhysicsWorld, energy: Float) {
        val d = world.metrics.density
        val speed = pack.manifest.walkSpeedDpPerSec * d * (0.85f + 0.25f * energy)
        val dx = walkTargetX - x

        facing = if (dx >= 0f) 1 else -1

        val obstacle = world.findObstacleShortcutInFront(x, y, facing)
        if (obstacle != null && Random.nextFloat() < 0.35f) {
            currentActivity = GroundActivityType.BONK_FALL
            vx = 0f
            vy = 0f
            transitionTo(CompanionState.GROUND_ACTIVITY, durationSec = 2.6f)
            return
        }

        if (abs(dx) <= speed * dt + 2f) {
            x = walkTargetX
            vx = 0f
            chooseNextBehavior(world, energy)
            return
        }

        vx = facing * speed
        x += vx * dt

        if (stateTimeSec >= stateDurationSec) {
            vx = 0f
            chooseNextBehavior(world, energy)
        }
    }

    private fun updateFetchLadder(dt: Float, world: PhysicsWorld, scale: Float) {
        val target = ladderTargetLedge?.let { world.findLedgeById(it.id) }
        if (target == null) {
            ladderTargetLedge = null
            chooseNextBehavior(world, 1.0f)
            return
        }

        val d = world.metrics.density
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
        val speed = pack.manifest.walkSpeedDpPerSec * 1.25f * d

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
            transitionTo(CompanionState.CARRY_LADDER, durationSec = 8.0f)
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
            transitionTo(CompanionState.IDLE, durationSec = 1.5f)
            return
        }

        val d = world.metrics.density
        val dx = ladderBaseX - x
        val carrySpeed = pack.manifest.walkSpeedDpPerSec * 0.92f * d

        if (abs(dx) <= carrySpeed * dt + 3f) {
            x = ladderBaseX
            vx = 0f
            ladderFloorY = world.floorLedge.topY
            facing = if (ladderSide < 0) 1 else -1
            transitionTo(CompanionState.CLIMB_LADDER, durationSec = 9.0f)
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

        val d = world.metrics.density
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

            if (Random.nextFloat() < 0.5f) {
                transitionTo(CompanionState.WAVE, durationSec = 2.4f)
            } else {
                transitionTo(CompanionState.IDLE, durationSec = 2.0f)
            }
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
            transitionTo(CompanionState.IDLE, durationSec = 1.6f)
        }
    }

    private fun updateGroundActivity(dt: Float, world: PhysicsWorld, scale: Float, energy: Float) {
        val d = world.metrics.density
        when (currentActivity) {
            GroundActivityType.BICYCLE -> {
                val bikeSpeed = 96f * d
                val minX = 34f * d * scale
                val maxX = max(minX + 20f, world.metrics.widthPx - 34f * d * scale)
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
            else -> {
                vx = 0f
                vy = 0f
            }
        }

        if (stateTimeSec >= stateDurationSec) {
            currentActivity = GroundActivityType.NONE
            chooseNextBehavior(world, energy)
        }
    }

    private fun beginVehicleSequence(world: PhysicsWorld, convertible: Boolean) {
        val activeCtrl = if (convertible) controller.convertibleEvent else controller.specialEvent
        if (activeCtrl == null) return

        hasLadderInHand = false
        ladderTargetLedge = null
        currentActivity = GroundActivityType.NONE
        isConvertibleRun = convertible

        vehicleExitSide = if (x < world.metrics.widthPx * 0.5f) -1 else 1
        vehiclePhase = VehiclePhase.RUN_OFF_EDGE
        facing = vehicleExitSide
        transitionTo(
            if (convertible) CompanionState.CONVERTIBLE_EVENT else CompanionState.SPECIAL_EVENT,
            durationSec = 45f
        )
    }

    private fun updateVehicleEvent(dt: Float, world: PhysicsWorld, scale: Float) {
        val activeCtrl = if (isConvertibleRun) controller.convertibleEvent else controller.specialEvent
        if (activeCtrl == null) {
            vehiclePhase = VehiclePhase.NONE
            transitionTo(CompanionState.IDLE, durationSec = 2f)
            return
        }

        val d = world.metrics.density
        val offscreenMargin = 78f * d * scale

        when (vehiclePhase) {
            VehiclePhase.RUN_OFF_EDGE -> {
                val runSpeed = pack.manifest.walkSpeedDpPerSec * 1.6f * d
                facing = vehicleExitSide
                vx = vehicleExitSide * runSpeed
                x += vx * dt

                if (y < world.floorLedge.topY) {
                    vy = (vy + world.gravityPxPerSec2 * dt).coerceAtMost(world.maxFallSpeedPxPerSec)
                    y = min(world.floorLedge.topY, y + vy * dt)
                } else {
                    vy = 0f
                }

                val clearedEdge = (vehicleExitSide < 0 && x < -offscreenMargin) ||
                    (vehicleExitSide > 0 && x > world.metrics.widthPx + offscreenMargin)

                if (clearedEdge) {
                    vx = 0f
                    vy = 0f
                    vehiclePhase = VehiclePhase.VEHICLE_ACTIVE
                    activeCtrl.start(
                        exitSide = vehicleExitSide,
                        metrics = world.metrics,
                        ledges = world.elevatedLedges,
                        scale = scale
                    )
                }
            }

            VehiclePhase.VEHICLE_ACTIVE -> {
                val stillActive = activeCtrl.update(dt, world.metrics)
                if (!stillActive) {
                    val side = activeCtrl.reEntrySide
                    currentLedgeId = PhysicsWorld.FLOOR_LEDGE_ID
                    y = world.floorLedge.topY
                    vy = 0f
                    if (side < 0) {
                        x = -offscreenMargin * 0.7f
                        facing = 1
                        walkTargetX = world.metrics.widthPx * (0.22f + Random.nextFloat() * 0.25f)
                    } else {
                        x = world.metrics.widthPx + offscreenMargin * 0.7f
                        facing = -1
                        walkTargetX = world.metrics.widthPx * (0.53f + Random.nextFloat() * 0.25f)
                    }
                    vehiclePhase = VehiclePhase.STROLL_BACK_IN
                }
            }

            VehiclePhase.STROLL_BACK_IN -> {
                val speed = pack.manifest.walkSpeedDpPerSec * 1.15f * d
                val dx = walkTargetX - x
                if (abs(dx) <= speed * dt + 3f) {
                    x = walkTargetX
                    vx = 0f
                    vehiclePhase = VehiclePhase.NONE
                    transitionTo(CompanionState.WAVE, durationSec = 2.4f)
                } else {
                    facing = if (dx >= 0f) 1 else -1
                    vx = facing * speed
                    x += vx * dt
                }
            }

            VehiclePhase.NONE -> {
                transitionTo(CompanionState.IDLE, durationSec = 2f)
            }
        }
    }

    private fun updateExiting(dt: Float, world: PhysicsWorld, scale: Float) {
        val d = world.metrics.density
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

    private fun beginLadderSequence(target: PlatformLedge, world: PhysicsWorld) {
        hasLadderInHand = false
        currentActivity = GroundActivityType.NONE
        ladderTargetLedge = target
        ladderFloorY = world.floorLedge.topY
        ladderSide = if (target.bounds.left > 56f * world.metrics.density) -1 else 1
        ladderScreenEdgeSide = if (x < world.metrics.widthPx * 0.5f) -1 else 1
        transitionTo(CompanionState.FETCH_LADDER, durationSec = 10f)
    }

    private fun chooseNextBehavior(world: PhysicsWorld, energy: Float) {
        val m = pack.manifest
        val currentLedge = world.findLedgeById(currentLedgeId) ?: world.floorLedge
        val isOnFloor = currentLedge.isFloor
        val hasIcons = world.elevatedLedges.isNotEmpty()

        val wIdle = m.idleWeight / energy.coerceAtLeast(0.5f)
        val wWalk = if (currentLedge.width >= 34f * world.metrics.density) m.walkWeight else 0.05f
        val wLadder = if (hasIcons) m.ladderIconWeight * energy else 0.02f
        val wWave = m.waveWeight
        val wActivity = m.activityWeight

        val total = wIdle + wWalk + wLadder + wWave + wActivity
        var roll = Random.nextFloat() * total

        roll -= wLadder
        if (roll <= 0f && hasIcons) {
            val target = world.pickShortcutForLadder(currentLedgeId, previousLedgeId)
            if (target != null) {
                beginLadderSequence(target, world)
                return
            }
        }

        roll -= wActivity
        if (roll <= 0f) {
            val chosenActivity = if (isOnFloor) {
                listOf(
                    GroundActivityType.CAMPFIRE,
                    GroundActivityType.READING_LAMP,
                    GroundActivityType.BASKETBALL,
                    GroundActivityType.BICYCLE
                ).random()
            } else {
                GroundActivityType.READING_LAMP
            }
            triggerImmediateActivity(chosenActivity, world)
            return
        }

        roll -= wWalk
        if (roll <= 0f) {
            val d = world.metrics.density
            val pad = if (isOnFloor) 30f * d else 6f * d
            val minX = currentLedge.bounds.left + pad
            val maxX = max(minX, currentLedge.bounds.right - pad)

            if (maxX - minX > 12f * d) {
                val maxStride = if (isOnFloor) 220f * d else currentLedge.width
                val rawTarget = minX + Random.nextFloat() * (maxX - minX)
                walkTargetX = if (abs(rawTarget - x) > maxStride) {
                    x + (if (rawTarget > x) 1f else -1f) * maxStride
                } else {
                    rawTarget
                }.coerceIn(minX, maxX)

                transitionTo(CompanionState.WALK, durationSec = 4.2f)
                return
            }
        }

        roll -= wWave
        if (roll <= 0f) {
            transitionTo(CompanionState.WAVE, durationSec = 2.5f + Random.nextFloat() * 0.8f)
            return
        }

        if (!isOnFloor && Random.nextFloat() < 0.25f) {
            startGentleDropToFloor()
            return
        }

        transitionTo(CompanionState.IDLE, durationSec = 2.0f + Random.nextFloat() * 2.5f)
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
            state == CompanionState.WAVE ||
            state == CompanionState.GROUND_ACTIVITY

        val reportedState = when {
            state == CompanionState.FETCH_LADDER ||
                state == CompanionState.CARRY_LADDER ||
                state == CompanionState.EXITING -> CompanionState.WALK
            (state == CompanionState.SPECIAL_EVENT || state == CompanionState.CONVERTIBLE_EVENT) &&
                (vehiclePhase == VehiclePhase.RUN_OFF_EDGE || vehiclePhase == VehiclePhase.STROLL_BACK_IN) ->
                CompanionState.WALK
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
            isGrounded = grounded,
            activityType = currentActivity,
            ladderInfo = ladderInfo
        )
    }
}
