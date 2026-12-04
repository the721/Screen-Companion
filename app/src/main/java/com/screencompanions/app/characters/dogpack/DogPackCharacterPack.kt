package com.screencompanions.app.characters.dogpack

import android.graphics.Canvas
import com.screencompanions.app.engine.ActorSnapshot
import com.screencompanions.app.engine.CharacterManifest
import com.screencompanions.app.engine.CharacterPack
import com.screencompanions.app.engine.CharacterVisualController
import com.screencompanions.app.model.ScreenMetrics
import com.screencompanions.app.model.StageCommand
import com.screencompanions.app.render3d.Scene3DBridge
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

class DogPackCharacterPack : CharacterPack {

    override val manifest: CharacterManifest = CharacterManifest(
        id = "realistic_dog_pack",
        displayName = "Realistic Dog Pack",
        subtitle = "6 realistic breeds: Great Danes, Kangal, Pit/Lab, Collie & Chow",
        supportsSpecialEvent = false,
        usesAutonomousControllerLoop = true
    )

    override fun createController(): CharacterVisualController = DogPackVisualController()
}

private enum class DogMission {
    ROAM,
    CHASE_MATE,
    GREET_SNIFF,
    PLAY_WRESTLE,
    WATCH_DIG,
    JUMP_PLAY,
    FETCH_BED_EXIT,
    DRAG_BED_IN,
    SLEEP_ON_BED,
    DIG_HOLE,
    CHEW_BONE,
    CHOW_MARK_BUTTON,
    LEAVE_SCREEN
}

private class DogAgent(
    val breed: DogBreed,
    val index: Int
) {
    val render = DogRenderState().apply {
        this.breed = this@DogAgent.breed
    }
    var active: Boolean = false
    var mission: DogMission = DogMission.ROAM
    var missionTimer: Float = 0f
    var targetX: Float = 0f
    var vy: Float = 0f
    var onGround: Boolean = true
    var vx: Float = 0f
    var chaseMateIndex: Int = -1
    var holeIndex: Int = -1
    var buttonSlot: Int = 0
    var entrySide: Float = -1f
    var clodCooldown: Float = 0f
    var desiredVx: Float = 0f
    var nextBlinkIn: Float = 2.0f + index * 0.6f
    var blinkTimer: Float = 0f
    var yawDeg: Float = if (index % 2 == 0) 78f else -78f
    var depthZ: Float = (index - 2.5f) * 0.14f
    var targetDepthZ: Float = (index - 2.5f) * 0.14f
    var smoothSleep: Float = 0f
    var smoothBow: Float = 0f
    var smoothDig: Float = 0f
    var smoothPee: Float = 0f
    var smoothRollDeg: Float = 0f
    var smoothGaitPhase: Float = index * 0.9f
    var smoothHeadYawDeg: Float = 0f
    var depthTimer: Float = 1.5f + index * 0.7f
}

class DogPackVisualController : CharacterVisualController {

    private val renderer = RealisticDogRenderer()
    private val agents = Array(6) { idx -> DogAgent(DogBreed.values()[idx], idx) }
    private val bed = DogBedProp()
    private val holes = Array(3) { DirtHoleProp() }
    private val clods = Array(20) { DirtClodParticle() }
    private val peeMarks = Array(3) { slot -> PeeMarkProp(slot) }

    private var initialized = false
    private var rosterTimer = 0f
    private var allPackShowcaseTimer = 0f
    private var bedCooldown = 5f
    private var lastBaseUnit = 42f
    private var lastFloorY = 1800f

    override fun onHiddenReset() {
        initialized = false
        bed.active = false
        bed.inPosition = false
        for (h in holes) {
            h.active = false
        }
        for (c in clods) {
            c.active = false
        }
        for (p in peeMarks) {
            p.active = false
        }
        for (a in agents) {
            a.active = false
        }
        allPackShowcaseTimer = 0f
    }

    override fun handleCustomCommand(
        command: StageCommand,
        metrics: ScreenMetrics,
        scale: Float
    ): Boolean {
        if (command !is StageCommand.TriggerDogPackAll) return false
        summonAllSixDogs(metrics)
        return true
    }

    override fun update(
        dt: Float,
        snapshot: ActorSnapshot,
        metrics: ScreenMetrics,
        scale: Float
    ) {
        val w = metrics.widthPx.toFloat().coerceAtLeast(360f)
        val floorY = metrics.floorY.toFloat().coerceAtLeast(metrics.heightPx * 0.72f)
        val d = metrics.density.coerceAtLeast(1f)
        lastFloorY = floorY
        // Scaled properly by display density (2x+ larger than prior pixel-clamped baseline)
        lastBaseUnit = (52f * d * scale).coerceIn(32f * d, 145f * d)

        if (!initialized) {
            initializePack(w, floorY)
            initialized = true
        }

        val clampedDt = dt.coerceIn(0f, 0.05f)
        if (allPackShowcaseTimer > 0f) {
            allPackShowcaseTimer = max(0f, allPackShowcaseTimer - clampedDt)
        }
        if (bedCooldown > 0f) {
            bedCooldown = max(0f, bedCooldown - clampedDt)
        }

        managePackRoster(clampedDt, w, floorY)
        updateProps(clampedDt, w, floorY)

        for (i in agents.indices) {
            val dog = agents[i]
            if (!dog.active) continue
            updateDog(dog, clampedDt, w, floorY)
        }

        syncPackTo3DScene(floorY, scale)
    }

    private fun syncPackTo3DScene(floorY: Float, scale: Float) {
        val bedSnap = Scene3DBridge.bedSnapshot()
        bedSnap.visible = bed.active
        bedSnap.xPx = bed.x
        bedSnap.groundYPx = bed.y
        bedSnap.depthZ = -0.18f
        bedSnap.scale = scale
        bedSnap.yawDeg = 14f
        bedSnap.alpha = 1f

        var exposedHole: DirtHoleProp? = null
        for (h in holes) {
            if (h.active && h.hasBone && h.boneRemaining > 0.05f) {
                exposedHole = h
                break
            }
        }
        if (exposedHole != null) {
            bedSnap.boneVisible = true
            bedSnap.boneXPx = exposedHole.x
            bedSnap.boneYPx = exposedHole.y
            bedSnap.boneDepthZ = -0.05f
            bedSnap.boneScale = scale * exposedHole.boneRemaining.coerceIn(0.4f, 1.1f)
            bedSnap.boneYawDeg = -28f
            bedSnap.bonePitchDeg = 8f
            bedSnap.alpha = bedSnap.alpha
        } else {
            bedSnap.boneVisible = false
        }

        val unit = lastBaseUnit.coerceAtLeast(1f)
        for (i in agents.indices) {
            val dog = agents[i]
            if (!dog.active) continue
            val slot = Scene3DBridge.acquireDogSlot() ?: break
            slot.visible = true
            slot.breedId = dog.breed.ordinal
            slot.actionId = dog.render.action.ordinal
            slot.xPx = dog.render.x
            slot.groundYPx = floorY
            slot.liftYPx = (floorY - dog.render.y).coerceAtLeast(0f)
            slot.depthZ = dog.depthZ
            slot.scale = scale
            slot.yawDeg = dog.yawDeg
            slot.pitchDeg = dog.render.bodyPitchDeg
            slot.rollDeg = dog.smoothRollDeg
            slot.gaitPhase = dog.smoothGaitPhase
            slot.gaitSpeed = (abs(dog.render.smoothVx) / (unit * 3.8f)).coerceIn(0f, 1.35f)
            slot.sleepFactor = dog.smoothSleep
            slot.sitFactor = 0f
            slot.playBowFactor = dog.smoothBow
            slot.digFactor = dog.smoothDig
            slot.peeLiftFactor = dog.smoothPee
            slot.scratchFactor = 0f
            slot.tailWagPhase = dog.render.tailPhase
            slot.tailWagAmp = when (dog.render.action) {
                DogAction.PLAY_BOW, DogAction.RUN, DogAction.JUMP -> 1.25f
                DogAction.SLEEP -> 0.15f
                else -> 0.65f
            }
            slot.headYawDeg = dog.smoothHeadYawDeg
            slot.headPitchDeg = dog.render.headPitchDeg
            slot.headTiltDeg = when (dog.render.action) {
                DogAction.IDLE, DogAction.CHEW_BONE -> sin(dog.render.breathPhase * 0.45f) * 9f
                else -> 0f
            }
            slot.mouthOpen = dog.render.jawOpen
            slot.hasBoneInMouth = dog.render.hasBoneInMouth
            slot.blinkFactor = dog.render.blinkAmount
            slot.earPerk = if (dog.render.action == DogAction.PLAY_BOW || dog.render.action == DogAction.JUMP) 0.9f else 0.55f
            slot.breathPhase = dog.render.breathPhase
            slot.alpha = 1f
        }
    }

    override fun draw(canvas: Canvas, snapshot: ActorSnapshot, scale: Float, density: Float) {
        val unit = lastBaseUnit

        // Ground props first: pee marks at 3 bottom controls, dug holes, plush bed
        for (i in peeMarks.indices) {
            renderer.drawPeeMark(canvas, peeMarks[i], unit)
        }
        for (i in holes.indices) {
            renderer.drawDirtHole(canvas, holes[i], clods, unit)
        }
        renderer.drawDogBed(canvas, bed, unit)

        // Draw active dogs back-to-front slightly by breed height so shorter dogs aren't hidden behind Danes
        drawDogsByOrder(canvas, unit)
    }

    private fun drawDogsByOrder(canvas: Canvas, unit: Float) {
        // Tallest (GREY_GREAT_DANE, idx 0) in back, down to CHOW (idx 5) in front
        for (i in agents.indices) {
            val dog = agents[i]
            if (dog.active) {
                renderer.drawDog(canvas, dog.render, unit)
            }
        }
    }

    private fun initializePack(w: Float, floorY: Float) {
        // Start with any combination from 1 to 4 dogs (dynamic roster adds/removes freely up to 6)
        val initialCount = Random.nextInt(1, 5)
        var activated = 0
        val startOffset = Random.nextInt(agents.size)
        for (k in agents.indices) {
            val idx = (startOffset + k) % agents.size
            if (activated < initialCount) {
                spawnDogAtEdge(agents[idx], w, floorY, side = if (idx % 2 == 0) -1f else 1f)
                activated++
            }
        }
        rosterTimer = 6f
    }

    private fun summonAllSixDogs(metrics: ScreenMetrics) {
        val w = metrics.widthPx.toFloat().coerceAtLeast(360f)
        val floorY = metrics.floorY.toFloat().coerceAtLeast(metrics.heightPx * 0.72f)
        initialized = true
        allPackShowcaseTimer = 24f

        for (i in agents.indices) {
            val dog = agents[i]
            if (!dog.active || dog.mission == DogMission.LEAVE_SCREEN) {
                spawnDogAtEdge(dog, w, floorY, side = if (i % 2 == 0) -1f else 1f)
            }
            dog.render.y = floorY
            dog.onGround = true
            // Give distinct fun showcase roles immediately
            when (dog.breed) {
                DogBreed.BLACK_GREAT_DANE -> {
                    if (!bed.active) {
                        assignFetchBedMission(dog, w)
                    } else {
                        assignRoamMission(dog, w, runFast = true)
                    }
                }
                DogBreed.SMOOTH_CHOW -> assignChowMarkMission(dog, w)
                DogBreed.BLACK_PIT_LAB -> assignDigMission(dog, w, floorY)
                else -> assignRoamMission(dog, w, runFast = true)
            }
        }
    }

    private fun spawnDogAtEdge(dog: DogAgent, w: Float, floorY: Float, side: Float) {
        val margin = lastBaseUnit * 2.4f
        dog.active = true
        dog.entrySide = side
        dog.render.x = if (side < 0f) -margin else w + margin
        dog.render.y = floorY
        dog.render.groundY = floorY
        dog.render.facing = -side
        dog.render.renderFacing = -side
        dog.render.smoothVx = 0f
        dog.render.action = DogAction.RUN
        dog.render.currentPoseIdx = 1
        dog.render.prevPoseIdx = 1
        dog.render.poseBlend = 1f
        dog.render.smoothPoseHeightMult = 0.94f
        dog.render.landSquash = 0f
        dog.render.hasBoneInMouth = false
        dog.onGround = true
        dog.vy = 0f
        dog.targetX = w * (0.18f + (dog.index * 0.13f) + Random.nextFloat() * 0.08f).coerceIn(0.12f, 0.88f)
        dog.mission = DogMission.ROAM
        dog.missionTimer = 3.5f + Random.nextFloat() * 3.0f
    }

    private fun managePackRoster(dt: Float, w: Float, floorY: Float) {
        rosterTimer -= dt
        if (rosterTimer > 0f) return
        rosterTimer = 5.5f + Random.nextFloat() * 5.0f

        if (allPackShowcaseTimer > 0f) return

        var activeCount = 0
        for (a in agents) if (a.active) activeCount++

        val roll = Random.nextFloat()
        if (activeCount < 1 || (activeCount < 6 && roll < 0.64f)) {
            // Invite 1..2 off-screen dogs to join whoever is already playing
            val inviteCount = if (activeCount <= 4 && Random.nextFloat() < 0.35f) 2 else 1
            for (c in 0 until inviteCount) {
                val offIdx = pickRandomOffscreenIndex()
                if (offIdx >= 0) {
                    spawnDogAtEdge(agents[offIdx], w, floorY, side = if (Random.nextBoolean()) -1f else 1f)
                }
            }
        } else if (activeCount > 1 && roll > 0.72f) {
            // Let a roaming dog casually stroll off-screen so 1..6 combinations vary naturally
            for (i in agents.indices) {
                val d = agents[(i + Random.nextInt(6)) % 6]
                if (d.active && (d.mission == DogMission.ROAM || d.mission == DogMission.PLAY_WRESTLE) && d.onGround) {
                    d.mission = DogMission.LEAVE_SCREEN
                    val exitLeft = d.render.x < w * 0.5f
                    d.targetX = if (exitLeft) -lastBaseUnit * 3.2f else w + lastBaseUnit * 3.2f
                    d.missionTimer = 8f
                    break
                }
            }
        }
    }

    private fun pickRandomOffscreenIndex(): Int {
        val start = Random.nextInt(agents.size)
        for (k in agents.indices) {
            val idx = (start + k) % agents.size
            if (!agents[idx].active) return idx
        }
        return -1
    }

    private fun updateProps(dt: Float, w: Float, floorY: Float) {
        // Bed ground sync
        if (bed.active) {
            bed.y = floorY
        }

        // Update dirt clods
        val gravity = lastBaseUnit * 22f
        for (i in clods.indices) {
            val c = clods[i]
            if (!c.active) continue
            c.age += dt
            if (c.age >= c.maxAge) {
                c.active = false
                continue
            }
            c.vy += gravity * dt
            c.x += c.vx * dt
            c.y += c.vy * dt
            if (c.y > floorY) {
                c.y = floorY
                c.vx *= 0.4f
                c.vy = 0f
            }
        }

        // Fade old un-chewed holes after resting a while
        for (h in holes) {
            if (!h.active) continue
            h.y = floorY
            h.idleTimer += dt
            if (h.idleTimer > 22f) {
                h.alpha = max(0f, h.alpha - dt * 0.35f)
                if (h.alpha <= 0.01f) {
                    h.active = false
                }
            }
        }

        // Gradually evaporate old pee marks
        for (p in peeMarks) {
            if (!p.active) continue
            p.y = floorY
            p.alpha = max(0f, p.alpha - dt * 0.042f)
            if (p.alpha <= 0.01f) {
                p.active = false
            }
        }
    }

    private fun updateDog(dog: DogAgent, dt: Float, w: Float, floorY: Float) {
        dog.render.groundY = floorY
        dog.render.breathPhase += dt * 3.4f
        dog.render.tailPhase += dt * (if (dog.render.action == DogAction.PLAY_BOW || dog.render.action == DogAction.RUN) 15f else 6.8f)

        // Natural blinking
        dog.nextBlinkIn -= dt
        if (dog.nextBlinkIn <= 0f) {
            dog.blinkTimer = 0.14f
            dog.nextBlinkIn = 2.4f + Random.nextFloat() * 3.4f
        }
        if (dog.blinkTimer > 0f) {
            dog.blinkTimer = max(0f, dog.blinkTimer - dt)
            dog.render.blinkAmount = sin((dog.blinkTimer / 0.14f) * 3.14159f)
        } else {
            dog.render.blinkAmount = 0f
        }

        // Vertical jump physics
        if (!dog.onGround) {
            val grav = lastBaseUnit * 24f
            dog.vy += grav * dt
            dog.render.y += dog.vy * dt
            dog.render.bodyPitchDeg = (-dog.vy / (lastBaseUnit * 11f) * 18f).coerceIn(-22f, 22f)
            if (dog.render.y >= floorY) {
                dog.render.y = floorY
                dog.vy = 0f
                dog.onGround = true
                dog.render.bodyPitchDeg = 0f
                dog.render.landSquash = 1f
            }
        } else {
            dog.render.y = floorY
            dog.render.bodyPitchDeg = 0f
        }

        dog.desiredVx = 0f
        dog.missionTimer -= dt

        when (dog.mission) {
            DogMission.ROAM -> updateRoam(dog, dt, w, floorY)
            DogMission.CHASE_MATE -> updateChaseMate(dog, dt, w)
            DogMission.GREET_SNIFF -> updateGreetSniff(dog, dt, w)
            DogMission.PLAY_WRESTLE -> updatePlayWrestle(dog, dt, w)
            DogMission.WATCH_DIG -> updateWatchDig(dog, dt, w)
            DogMission.JUMP_PLAY -> updateJumpPlay(dog, dt, w)
            DogMission.FETCH_BED_EXIT -> updateFetchBedExit(dog, dt, w)
            DogMission.DRAG_BED_IN -> updateDragBedIn(dog, dt, floorY)
            DogMission.SLEEP_ON_BED -> updateSleepOnBed(dog, dt, w)
            DogMission.DIG_HOLE -> updateDigHole(dog, dt, w, floorY)
            DogMission.CHEW_BONE -> updateChewBone(dog, dt, w)
            DogMission.CHOW_MARK_BUTTON -> updateChowMark(dog, dt, w, floorY)
            DogMission.LEAVE_SCREEN -> updateLeaveScreen(dog, dt, w)
        }

        // Smooth exponential velocity easing (no abrupt starts or stops)
        val vxAlpha = (1f - exp(-10f * dt)).coerceIn(0f, 1f)
        dog.render.smoothVx += (dog.desiredVx - dog.render.smoothVx) * vxAlpha
        if (dog.mission != DogMission.DRAG_BED_IN) {
            dog.render.x += dog.render.smoothVx * dt
        }
        dog.render.stridePhase += dt * ((abs(dog.render.smoothVx) / lastBaseUnit.coerceAtLeast(1f)) * 3.1f).coerceIn(0f, 15.5f)

        // Smooth horizontal turn pivoting
        val faceAlpha = (1f - exp(-12f * dt)).coerceIn(0f, 1f)
        dog.render.renderFacing += (dog.render.facing - dog.render.renderFacing) * faceAlpha

        // Smooth pose crossfading & height scaling
        val targetPose = when (dog.render.action) {
            DogAction.SLEEP -> 4
            DogAction.PLAY_BOW, DogAction.DIG, DogAction.CHEW_BONE -> 3
            DogAction.RUN, DogAction.JUMP -> 1
            DogAction.WALK, DogAction.DRAG_BED -> if (abs(dog.render.smoothVx) > lastBaseUnit * 1.15f) 1 else 0
            else -> 0
        }
        if (targetPose != dog.render.currentPoseIdx) {
            dog.render.prevPoseIdx = dog.render.currentPoseIdx
            dog.render.currentPoseIdx = targetPose
            dog.render.poseBlend = 0f
        }
        if (dog.render.poseBlend < 1f) {
            dog.render.poseBlend = min(1f, dog.render.poseBlend + dt / 0.22f)
        }

        val targetHMult = when (targetPose) {
            4 -> 0.56f
            3 -> 0.84f
            1 -> 0.94f
            else -> 1.0f
        }
        val hAlpha = (1f - exp(-10f * dt)).coerceIn(0f, 1f)
        dog.render.smoothPoseHeightMult += (targetHMult - dog.render.smoothPoseHeightMult) * hAlpha

        val rawTilt = when (dog.render.action) {
            DogAction.JUMP -> dog.render.bodyPitchDeg
            DogAction.DIG -> 9f + sin(dog.render.digPhase) * 5.5f
            DogAction.RUN -> sin(dog.render.stridePhase) * 3.0f
            DogAction.WALK, DogAction.DRAG_BED -> sin(dog.render.stridePhase) * 1.4f
            DogAction.PEE -> -6f * dog.render.peeStreamProgress
            else -> 0f
        }
        dog.render.smoothTiltDeg += (rawTilt - dog.render.smoothTiltDeg) * (1f - exp(-12f * dt)).coerceIn(0f, 1f)
        dog.render.landSquash *= exp(-12f * dt)

        // Smooth 3D depth roaming + continuous 360° yaw & skeletal blend parameters
        dog.depthTimer -= dt
        if (dog.depthTimer <= 0f) {
            dog.depthTimer = 2.6f + Random.nextFloat() * 3.2f
            dog.targetDepthZ = when (dog.mission) {
                DogMission.SLEEP_ON_BED -> -0.18f
                DogMission.WATCH_DIG -> 0.15f
                else -> (Random.nextFloat() * 0.76f) - 0.38f
            }
        }
        val prevDepth = dog.depthZ
        dog.depthZ += (dog.targetDepthZ - dog.depthZ) * (1f - exp(-1.8f * dt)).coerceIn(0f, 1f)
        val vzProxy = (dog.depthZ - prevDepth) / dt.coerceAtLeast(0.008f)

        val unit = lastBaseUnit.coerceAtLeast(1f)
        val speedNorm = abs(dog.render.smoothVx) / unit
        val targetYaw = if (speedNorm > 0.35f) {
            // Bias slightly toward viewer (+Z) when nearly lateral so features stay engaging in 3D
            Math.toDegrees(atan2(dog.render.smoothVx.toDouble(), (vzProxy * 95f + unit * 0.72f).toDouble())).toFloat()
        } else {
            val baseYaw = if (dog.render.facing >= 0f) 56f else -56f
            baseYaw + sin(dog.render.breathPhase * 0.38f + dog.index) * 14f
        }
        var yawDiff = ((targetYaw - dog.yawDeg + 540f) % 360f) - 180f
        dog.yawDeg += yawDiff * (1f - exp(-7.5f * dt)).coerceIn(0f, 1f)

        val poseAlpha = (1f - exp(-7.2f * dt)).coerceIn(0f, 1f)
        dog.smoothSleep += ((if (dog.render.action == DogAction.SLEEP) 1f else 0f) - dog.smoothSleep) * poseAlpha
        dog.smoothBow += ((if (dog.render.action == DogAction.PLAY_BOW) 1f else 0f) - dog.smoothBow) * poseAlpha
        dog.smoothDig += ((if (dog.render.action == DogAction.DIG) 1f else 0f) - dog.smoothDig) * poseAlpha
        dog.smoothPee += ((if (dog.render.action == DogAction.PEE) 1f else 0f) - dog.smoothPee) * poseAlpha

        val targetRoll = if (speedNorm > 1.2f) (yawDiff * 0.14f).coerceIn(-12f, 12f) else 0f
        dog.smoothRollDeg += (targetRoll - dog.smoothRollDeg) * (1f - exp(-6f * dt)).coerceIn(0f, 1f)

        val gaitRate = when (dog.render.action) {
            DogAction.DIG -> 12f
            DogAction.PLAY_BOW -> 4.5f
            else -> max(0.8f, speedNorm * 3.1f)
        }
        dog.smoothGaitPhase += dt * gaitRate

        val targetHeadYaw = when (dog.render.action) {
            DogAction.IDLE, DogAction.CHEW_BONE -> sin(dog.render.breathPhase * 0.55f + dog.index) * 22f
            DogAction.RUN -> (yawDiff * 0.35f).coerceIn(-24f, 24f)
            else -> 0f
        }
        dog.smoothHeadYawDeg += (targetHeadYaw - dog.smoothHeadYawDeg) * (1f - exp(-6.5f * dt)).coerceIn(0f, 1f)
    }

    private fun steerDog(dog: DogAgent, dir: Float, speed: Float, action: DogAction) {
        dog.render.facing = dir
        dog.desiredVx = dir * speed
        dog.render.action = action
    }

    private fun updateRoam(dog: DogAgent, dt: Float, w: Float, floorY: Float) {
        val dist = dog.targetX - dog.render.x
        val walkSpeed = lastBaseUnit * 2.5f * (1f + 0.12f * (dog.breed.heightScale - 1f))
        val runSpeed = walkSpeed * 1.95f
        val wantRun = abs(dist) > w * 0.24f || !dog.onGround
        val speed = if (wantRun) runSpeed else walkSpeed

        if (abs(dist) > lastBaseUnit * 0.35f) {
            val dir = if (dist > 0f) 1f else -1f
            steerDog(dog, dir, speed, if (!dog.onGround) DogAction.JUMP else if (wantRun) DogAction.RUN else DogAction.WALK)
            dog.render.jawOpen = if (wantRun) 0.45f else 0.14f
            dog.render.headPitchDeg = 0f
        } else {
            dog.render.action = DogAction.IDLE
            dog.render.jawOpen = 0.15f
            dog.render.headPitchDeg = sin(dog.render.breathPhase * 0.5f) * 4f
            if (dog.missionTimer <= 0f) {
                pickNextMission(dog, w, floorY)
            }
        }
        if (dog.missionTimer < -4f) {
            pickNextMission(dog, w, floorY)
        }
        val _unusedDt = dt
    }

    private fun updateChaseMate(dog: DogAgent, dt: Float, w: Float) {
        val mate = agents.getOrNull(dog.chaseMateIndex)
        if (mate == null || !mate.active || mate.mission == DogMission.SLEEP_ON_BED || dog.missionTimer <= 0f) {
            assignRoamMission(dog, w, runFast = false)
            return
        }
        val desiredX = mate.render.x - mate.render.facing * lastBaseUnit * 1.8f
        val dist = desiredX - dog.render.x
        val speed = lastBaseUnit * 5.2f
        if (abs(dist) > lastBaseUnit * 0.65f) {
            val dir = if (dist > 0f) 1f else -1f
            steerDog(dog, dir, speed, if (dog.onGround) DogAction.RUN else DogAction.JUMP)
            dog.render.jawOpen = 0.58f
            // Hop playfully mid-chase!
            if (dog.onGround && abs(dist) in (lastBaseUnit * 1.4f)..(lastBaseUnit * 3.0f) && Random.nextFloat() < 0.03f) {
                dog.onGround = false
                dog.vy = -lastBaseUnit * 7.8f
            }
        } else {
            // Play bow next to friend!
            dog.render.facing = if (mate.render.x >= dog.render.x) 1f else -1f
            dog.render.action = DogAction.PLAY_BOW
            dog.render.headPitchDeg = -14f
            dog.render.jawOpen = 0.62f
        }
        val _unusedDt = dt
    }

    private fun updateGreetSniff(dog: DogAgent, dt: Float, w: Float) {
        val mate = agents.getOrNull(dog.chaseMateIndex)
        if (mate == null || !mate.active || mate.mission == DogMission.LEAVE_SCREEN || dog.missionTimer <= 0f) {
            if (mate != null && mate.active && Random.nextFloat() < 0.7f) {
                dog.mission = DogMission.PLAY_WRESTLE
                dog.missionTimer = 3.8f
                return
            }
            assignRoamMission(dog, w, runFast = false)
            return
        }
        val standSide = if (dog.render.x < mate.render.x) -1f else 1f
        val desiredX = mate.render.x + standSide * lastBaseUnit * 1.15f * max(dog.breed.heightScale, mate.breed.heightScale)
        val dist = desiredX - dog.render.x
        if (abs(dist) > lastBaseUnit * 0.25f) {
            val dir = if (dist > 0f) 1f else -1f
            steerDog(dog, dir, lastBaseUnit * 2.2f, DogAction.WALK)
        } else {
            dog.render.facing = if (mate.render.x >= dog.render.x) 1f else -1f
            dog.render.action = DogAction.IDLE
            dog.render.headPitchDeg = sin(dog.render.breathPhase * 2.2f) * 8f
            // Invite mate to play bow back if mate is roaming/idle!
            if (mate.mission == DogMission.ROAM && mate.render.action == DogAction.IDLE) {
                mate.chaseMateIndex = dog.index
                mate.mission = DogMission.PLAY_WRESTLE
                mate.missionTimer = 3.8f
            }
        }
        val _unusedDt = dt
    }

    private fun updatePlayWrestle(dog: DogAgent, dt: Float, w: Float) {
        val mate = agents.getOrNull(dog.chaseMateIndex)
        if (mate == null || !mate.active || mate.mission == DogMission.LEAVE_SCREEN || dog.missionTimer <= 0f) {
            assignRoamMission(dog, w, runFast = true)
            return
        }
        val standSide = if (dog.render.x < mate.render.x) -1f else 1f
        val desiredX = mate.render.x + standSide * lastBaseUnit * 1.25f
        val dist = desiredX - dog.render.x
        if (abs(dist) > lastBaseUnit * 0.45f) {
            val dir = if (dist > 0f) 1f else -1f
            steerDog(dog, dir, lastBaseUnit * 3.1f, DogAction.RUN)
        } else {
            dog.render.facing = if (mate.render.x >= dog.render.x) 1f else -1f
            dog.render.action = if (dog.onGround) DogAction.PLAY_BOW else DogAction.JUMP
            dog.render.jawOpen = 0.55f
            if (dog.onGround && Random.nextFloat() < 0.045f) {
                dog.onGround = false
                dog.vy = -lastBaseUnit * 6.2f
            }
        }
        val _unusedDt = dt
    }

    private fun updateWatchDig(dog: DogAgent, dt: Float, w: Float) {
        val digger = agents.getOrNull(dog.chaseMateIndex)
        if (digger == null || !digger.active ||
            (digger.mission != DogMission.DIG_HOLE && digger.mission != DogMission.CHEW_BONE) ||
            dog.missionTimer <= 0f
        ) {
            assignRoamMission(dog, w, runFast = false)
            return
        }
        val side = if (dog.render.x < digger.render.x) -1f else 1f
        val targetStand = digger.render.x + side * lastBaseUnit * 1.45f
        val dist = targetStand - dog.render.x
        if (abs(dist) > lastBaseUnit * 0.30f) {
            val dir = if (dist > 0f) 1f else -1f
            steerDog(dog, dir, lastBaseUnit * 2.5f, DogAction.WALK)
        } else {
            dog.render.facing = if (digger.render.x >= dog.render.x) 1f else -1f
            dog.render.action = DogAction.PLAY_BOW
            dog.render.headPitchDeg = 10f
        }
        val _unusedDt = dt
    }

    private fun updateJumpPlay(dog: DogAgent, dt: Float, w: Float) {
        val dir = if (dog.targetX >= dog.render.x) 1f else -1f
        steerDog(dog, dir, lastBaseUnit * 4.4f, if (dog.onGround) DogAction.RUN else DogAction.JUMP)
        if (dog.onGround && Random.nextFloat() < 0.09f) {
            dog.onGround = false
            dog.vy = -lastBaseUnit * (7.5f + Random.nextFloat() * 2.2f)
        }
        if (dog.missionTimer <= 0f && dog.onGround) {
            assignRoamMission(dog, w, runFast = false)
        }
        val _unusedDt = dt
    }

    private fun updateFetchBedExit(dog: DogAgent, dt: Float, w: Float) {
        val edgeX = if (dog.entrySide < 0f) -lastBaseUnit * 2.4f else w + lastBaseUnit * 2.4f
        val dist = edgeX - dog.render.x
        val dir = if (dist > 0f) 1f else -1f
        steerDog(dog, dir, lastBaseUnit * 3.6f, DogAction.WALK)

        if (abs(dist) < lastBaseUnit * 0.45f) {
            // Turn around dragging the plush bed onto screen!
            bed.active = true
            bed.inPosition = false
            bed.targetX = w * (0.28f + Random.nextFloat() * 0.44f)
            bed.x = edgeX - dir * lastBaseUnit * 0.8f
            dog.mission = DogMission.DRAG_BED_IN
            dog.render.facing = -dir
            dog.render.action = DogAction.DRAG_BED
            dog.render.jawOpen = 0.28f
            dog.render.headPitchDeg = 12f
            dog.missionTimer = 10f
        }
        val _unusedDt = dt
    }

    private fun updateDragBedIn(dog: DogAgent, dt: Float, floorY: Float) {
        val dist = bed.targetX - bed.x
        val dir = if (dist > 0f) 1f else -1f
        val pullSpeed = lastBaseUnit * 1.95f
        steerDog(dog, dir, pullSpeed, DogAction.WALK)
        bed.x += dir * pullSpeed * dt
        bed.y = floorY
        // Pull dog slightly ahead of bed gripping its rim
        dog.render.x = bed.x + dir * lastBaseUnit * 1.15f
        dog.render.headPitchDeg = 16f
        dog.render.jawOpen = 0.25f

        if (abs(dist) < lastBaseUnit * 0.3f || dog.missionTimer <= 0f) {
            bed.inPosition = true
            dog.render.headPitchDeg = 0f
            dog.render.jawOpen = 0f
            dog.mission = DogMission.SLEEP_ON_BED
            dog.desiredVx = 0f
            dog.render.smoothVx = 0f
            dog.render.x = bed.x
            dog.render.action = DogAction.SLEEP
            dog.missionTimer = 11f + Random.nextFloat() * 8f
        }
    }

    private fun updateSleepOnBed(dog: DogAgent, dt: Float, w: Float) {
        if (!bed.active || !bed.inPosition) {
            assignRoamMission(dog, w, runFast = false)
            return
        }
        val sleepOffset = (dog.index % 3 - 1) * lastBaseUnit * 0.42f
        val targetSleepX = bed.x + sleepOffset
        val dist = targetSleepX - dog.render.x
        if (dog.render.action != DogAction.SLEEP && abs(dist) > lastBaseUnit * 0.35f) {
            val dir = if (dist > 0f) 1f else -1f
            steerDog(dog, dir, lastBaseUnit * 2.2f, DogAction.WALK)
            return
        }
        dog.render.action = DogAction.SLEEP
        dog.render.sleepBreathPhase += dt * 2.1f
        dog.render.zzzPhase = (dog.render.zzzPhase + dt * 0.42f) % 1f
        if (dog.missionTimer <= 0f) {
            bedCooldown = 14f
            assignRoamMission(dog, w, runFast = false)
        }
    }

    private fun updateDigHole(dog: DogAgent, dt: Float, w: Float, floorY: Float) {
        val hole = holes.getOrNull(dog.holeIndex)
        if (hole == null || !hole.active) {
            assignRoamMission(dog, w, runFast = false)
            return
        }
        val dist = dog.targetX - dog.render.x
        if (dog.render.action != DogAction.DIG && abs(dist) > lastBaseUnit * 0.35f) {
            val dir = if (dist > 0f) 1f else -1f
            steerDog(dog, dir, lastBaseUnit * 2.7f, DogAction.WALK)
            return
        }

        dog.render.facing = if (hole.x >= dog.render.x) 1f else -1f
        dog.render.action = DogAction.DIG
        dog.render.digPhase += dt * 15f
        dog.render.headPitchDeg = 32f
        dog.render.jawOpen = 0.25f
        hole.depth = min(1f, hole.depth + dt * 0.24f)
        hole.idleTimer = 0f

        dog.clodCooldown -= dt
        if (dog.clodCooldown <= 0f) {
            dog.clodCooldown = 0.14f
            spawnClod(hole.x, floorY, -dog.render.facing)
        }

        if (hole.depth >= 0.96f || dog.missionTimer <= 0f) {
            dog.render.headPitchDeg = 0f
            // Chance to uncover a buried dog bone inside the hole!
            if (Random.nextFloat() < 0.62f) {
                hole.hasBone = true
                hole.boneRemaining = 1f
                dog.mission = DogMission.CHEW_BONE
                dog.render.action = DogAction.CHEW_BONE
                dog.render.hasBoneInMouth = true
                dog.missionTimer = 6.5f + Random.nextFloat() * 4.0f
            } else {
                assignRoamMission(dog, w, runFast = false)
            }
        }
    }

    private fun updateChewBone(dog: DogAgent, dt: Float, w: Float) {
        val hole = holes.getOrNull(dog.holeIndex)
        dog.render.action = DogAction.CHEW_BONE
        dog.render.chewPhase += dt * 9.5f
        dog.render.jawOpen = 0.16f + 0.24f * abs(sin(dog.render.chewPhase))
        dog.render.headPitchDeg = 18f + sin(dog.render.chewPhase * 0.5f) * 5f
        if (hole != null && hole.active) {
            hole.idleTimer = 0f
            hole.boneRemaining = max(0f, (dog.missionTimer / 8f).coerceIn(0f, 1f))
        }
        if (dog.missionTimer <= 0f) {
            dog.render.hasBoneInMouth = false
            dog.render.headPitchDeg = 0f
            if (hole != null) hole.hasBone = false
            assignRoamMission(dog, w, runFast = false)
        }
    }

    private fun updateChowMark(dog: DogAgent, dt: Float, w: Float, floorY: Float) {
        val buttonPositions = floatArrayOf(w * 0.24f, w * 0.50f, w * 0.76f)
        val bx = buttonPositions[dog.buttonSlot.coerceIn(0, 2)]
        // Stand slightly beside the button so hindquarter targets the button cleanly
        val desiredX = bx + lastBaseUnit * 0.48f
        val dist = desiredX - dog.render.x

        if (dog.render.action != DogAction.PEE && abs(dist) > lastBaseUnit * 0.30f) {
            val dir = if (dist > 0f) 1f else -1f
            steerDog(dog, dir, lastBaseUnit * 2.4f, DogAction.WALK)
            return
        }

        // Face slightly right so hindquarter faces left toward button x
        dog.render.facing = 1f
        dog.render.action = DogAction.PEE
        dog.render.headPitchDeg = 6f
        val elapsed = (3.4f - dog.missionTimer).coerceAtLeast(0f)
        dog.render.peeStreamProgress = min(1f, elapsed / 0.55f)
        dog.render.peeTargetX = bx - dog.render.x

        val mark = peeMarks[dog.buttonSlot.coerceIn(0, 2)]
        mark.active = true
        mark.x = bx
        mark.y = floorY
        mark.size = min(1.0f, mark.size + dt * 0.45f).coerceAtLeast(0.35f)
        mark.alpha = 1f

        if (dog.missionTimer <= 0f) {
            dog.render.peeStreamProgress = 0f
            dog.render.headPitchDeg = 0f
            assignRoamMission(dog, w, runFast = false)
        }
    }

    private fun updateLeaveScreen(dog: DogAgent, dt: Float, w: Float) {
        val dist = dog.targetX - dog.render.x
        val dir = if (dist > 0f) 1f else -1f
        steerDog(dog, dir, lastBaseUnit * 2.9f, DogAction.WALK)
        if ((dir < 0f && dog.render.x < -lastBaseUnit * 2.8f) ||
            (dir > 0f && dog.render.x > w + lastBaseUnit * 2.8f)
        ) {
            dog.active = false
        }
        val _unusedDt = dt
    }

    private fun pickNextMission(dog: DogAgent, w: Float, floorY: Float) {
        val r = Random.nextFloat()

        // Chow loves marking the 3 bottom navigation controls
        if (dog.breed == DogBreed.SMOOTH_CHOW && r < 0.34f) {
            assignChowMarkMission(dog, w)
            return
        }

        // Drag dog bed if none exists & cooldown ready
        if (!bed.active && bedCooldown <= 0f && r < 0.22f) {
            assignFetchBedMission(dog, w)
            return
        }

        // Sleep on bed if deployed (up to 3 dogs snuggling around bed!)
        if (bed.active && bed.inPosition && r < 0.28f && countSleepers() < 3) {
            dog.mission = DogMission.SLEEP_ON_BED
            dog.missionTimer = 9f + Random.nextFloat() * 7f
            return
        }

        // Watch a packmate who is currently digging/chewing a bone!
        val diggerIdx = pickDiggerIndex(dog.index)
        if (diggerIdx >= 0 && r < 0.42f) {
            dog.chaseMateIndex = diggerIdx
            dog.mission = DogMission.WATCH_DIG
            dog.missionTimer = 4.2f
            return
        }

        // Dig a hole & look for a buried bone
        if (r < 0.48f) {
            assignDigMission(dog, w, floorY)
            return
        }

        // Direct social interaction with an active packmate (greet-sniff, play-wrestle, or chase!)
        val mateIdx = pickPlaymateIndex(dog.index)
        if (mateIdx >= 0 && r < 0.80f) {
            dog.chaseMateIndex = mateIdx
            val sub = Random.nextFloat()
            dog.mission = when {
                sub < 0.34f -> DogMission.GREET_SNIFF
                sub < 0.68f -> DogMission.PLAY_WRESTLE
                else -> DogMission.CHASE_MATE
            }
            dog.missionTimer = if (dog.mission == DogMission.GREET_SNIFF) 2.8f else 4.5f + Random.nextFloat() * 3.0f
            return
        }

        if (r < 0.86f) {
            dog.mission = DogMission.JUMP_PLAY
            dog.targetX = w * (0.14f + Random.nextFloat() * 0.72f)
            dog.missionTimer = 3.2f + Random.nextFloat() * 2.5f
            return
        }

        assignRoamMission(dog, w, runFast = Random.nextFloat() < 0.4f)
    }

    private fun assignRoamMission(dog: DogAgent, w: Float, runFast: Boolean) {
        dog.mission = DogMission.ROAM
        dog.targetX = w * (0.12f + Random.nextFloat() * 0.76f)
        dog.missionTimer = if (runFast) 2.8f else 3.2f + Random.nextFloat() * 3.5f
    }

    private fun assignFetchBedMission(dog: DogAgent, w: Float) {
        dog.entrySide = if (dog.render.x < w * 0.5f) -1f else 1f
        dog.mission = DogMission.FETCH_BED_EXIT
        dog.missionTimer = 8f
    }

    private fun assignDigMission(dog: DogAgent, w: Float, floorY: Float) {
        var slot = -1
        for (i in holes.indices) {
            if (!holes[i].active) {
                slot = i
                break
            }
        }
        if (slot < 0) slot = 0
        val hx = w * (0.18f + Random.nextFloat() * 0.64f)
        val h = holes[slot]
        h.active = true
        h.x = hx
        h.y = floorY
        h.depth = 0.08f
        h.hasBone = false
        h.boneRemaining = 1f
        h.alpha = 1f
        h.idleTimer = 0f

        dog.holeIndex = slot
        dog.mission = DogMission.DIG_HOLE
        dog.targetX = hx - lastBaseUnit * 0.85f
        dog.missionTimer = 5.5f
    }

    private fun assignChowMarkMission(dog: DogAgent, w: Float) {
        // Prefer an unmarked bottom control slot first
        var bestSlot = Random.nextInt(3)
        for (s in 0..2) {
            if (!peeMarks[s].active) {
                bestSlot = s
                break
            }
        }
        dog.buttonSlot = bestSlot
        dog.mission = DogMission.CHOW_MARK_BUTTON
        dog.missionTimer = 3.4f
    }

    private fun countSleepers(): Int {
        var c = 0
        for (a in agents) if (a.active && a.mission == DogMission.SLEEP_ON_BED) c++
        return c
    }

    private fun pickDiggerIndex(selfIdx: Int): Int {
        for (i in agents.indices) {
            if (i != selfIdx && agents[i].active &&
                (agents[i].mission == DogMission.DIG_HOLE || agents[i].mission == DogMission.CHEW_BONE)
            ) {
                return i
            }
        }
        return -1
    }

    private fun pickPlaymateIndex(selfIdx: Int): Int {
        for (i in agents.indices) {
            if (i != selfIdx && agents[i].active && agents[i].mission != DogMission.SLEEP_ON_BED) {
                return i
            }
        }
        return -1
    }

    private fun spawnClod(hx: Float, floorY: Float, dirBack: Float) {
        for (c in clods) {
            if (!c.active) {
                c.active = true
                c.x = hx
                c.y = floorY - lastBaseUnit * 0.08f
                c.vx = dirBack * lastBaseUnit * (1.8f + Random.nextFloat() * 2.5f)
                c.vy = -lastBaseUnit * (2.6f + Random.nextFloat() * 3.0f)
                c.size = lastBaseUnit * (0.045f + Random.nextFloat() * 0.04f)
                c.age = 0f
                c.maxAge = 0.42f + Random.nextFloat() * 0.25f
                return
            }
        }
    }
}
