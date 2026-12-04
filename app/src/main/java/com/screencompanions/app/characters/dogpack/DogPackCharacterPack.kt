package com.screencompanions.app.characters.dogpack

import android.graphics.Canvas
import android.graphics.RectF
import com.screencompanions.app.engine.ActorSnapshot
import com.screencompanions.app.engine.CharacterManifest
import com.screencompanions.app.engine.CharacterPack
import com.screencompanions.app.engine.CharacterVisualController
import com.screencompanions.app.model.ScreenMetrics
import com.screencompanions.app.model.StageCommand
import com.screencompanions.app.state.CompanionRuntimeBus
import kotlin.math.abs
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
    BED_SETTLE,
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
    var actionLockTimer: Float = 0f
    var facingFlipCooldown: Float = 0f
    var bedSettleDuration: Float = 1.6f
    var bedNestleFlipMask: Int = 0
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
    private var lastBaseUnit = 39f
    private var lastFloorY = 1800f
    private var lastScreenW = 1080f
    private var lastScreenH = 2340f
    private var lastDensity = 2.75f
    private var summonPairOffset = 0
    private val foregroundDrawOrder = IntArray(6) { it }
    private val bedRectScratch = RectF()
    private val iconRectScratch = RectF()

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
        val h = metrics.heightPx.toFloat().coerceAtLeast(700f)
        val floorY = metrics.floorY.toFloat().coerceAtLeast(metrics.heightPx * 0.72f)
        val d = metrics.density.coerceAtLeast(1f)
        lastFloorY = floorY
        lastScreenW = w
        lastScreenH = h
        lastDensity = d
        // Resized so prior 75% is the new 100% default scale
        lastBaseUnit = (39f * d * scale).coerceIn(24f * d, 109f * d)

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
        applyPackSeparation(clampedDt, w)
    }

    override fun draw(canvas: Canvas, snapshot: ActorSnapshot, scale: Float, density: Float) {
        val unit = lastBaseUnit

        // 1. Ground props behind bed & dogs: pee marks and dug holes
        for (i in peeMarks.indices) {
            renderer.drawPeeMark(canvas, peeMarks[i], unit)
        }
        for (i in holes.indices) {
            renderer.drawDirtHole(canvas, holes[i], clods, unit)
        }

        // 2. Plush bed back cushion layer
        renderer.drawDogBedBack(canvas, bed, unit)

        // 3. Sleeping dogs nestled INSIDE the bed (sandwiched behind front bolster lip)
        for (i in agents.indices) {
            val dog = agents[i]
            if (dog.active && dog.render.inBed) {
                renderer.drawDog(canvas, dog.render, unit)
            }
        }

        // 4. Front quilted bolster rim ON TOP OF sleeping dogs
        renderer.drawDogBedFrontRim(canvas, bed, unit)

        // 5. Foreground active dogs sorted back-to-front by subtle depth lane offset
        drawForegroundDogsSorted(canvas, unit)
    }

    private fun drawForegroundDogsSorted(canvas: Canvas, unit: Float) {
        var count = 0
        for (i in agents.indices) {
            val dog = agents[i]
            if (dog.active && !dog.render.inBed) {
                foregroundDrawOrder[count++] = i
            }
        }
        // Simple in-place insertion sort on max 6 elements (zero allocation)
        for (i in 1 until count) {
            val keyIdx = foregroundDrawOrder[i]
            val keyY = agents[keyIdx].render.laneOffsetY
            var j = i - 1
            while (j >= 0 && agents[foregroundDrawOrder[j]].render.laneOffsetY > keyY) {
                foregroundDrawOrder[j + 1] = foregroundDrawOrder[j]
                j--
            }
            foregroundDrawOrder[j + 1] = keyIdx
        }
        for (k in 0 until count) {
            renderer.drawDog(canvas, agents[foregroundDrawOrder[k]].render, unit)
        }
    }

    private fun initializePack(w: Float, floorY: Float) {
        // Strict maximum of 2 dogs active on screen at once
        val initialCount = Random.nextInt(1, 3)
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
        val h = metrics.heightPx.toFloat().coerceAtLeast(700f)
        val floorY = metrics.floorY.toFloat().coerceAtLeast(metrics.heightPx * 0.72f)
        lastScreenW = w
        lastScreenH = h
        lastDensity = metrics.density.coerceAtLeast(1f)
        initialized = true
        allPackShowcaseTimer = 24f

        // Reset all dogs so never more than 2 are active at once, rotating pairs across all 6 breeds
        for (a in agents) {
            a.active = false
            a.render.inBed = false
            a.render.bedPulling = false
        }

        val idxA = (summonPairOffset * 2) % agents.size
        val idxB = (idxA + 1) % agents.size
        summonPairOffset = (summonPairOffset + 1) % 3

        val dogA = agents[idxA]
        val dogB = agents[idxB]
        spawnDogAtEdge(dogA, w, floorY, side = -1f)
        spawnDogAtEdge(dogB, w, floorY, side = 1f)
        dogA.render.y = floorY
        dogB.render.y = floorY
        dogA.onGround = true
        dogB.onGround = true

        if (!bed.active) {
            assignFetchBedMission(dogA, w, h, floorY)
        } else {
            assignDigMission(dogA, w, floorY)
        }
        if (dogB.breed == DogBreed.SMOOTH_CHOW) {
            assignChowMarkMission(dogB, w)
        } else {
            assignRoamMission(dogB, w, runFast = true)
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
        dog.render.turnStartFacing = -side
        dog.render.turnProgress = 1f
        dog.render.laneOffsetY = (dog.index - 2.5f) * (lastBaseUnit * 0.045f)
        dog.render.inBed = false
        dog.render.bedPulling = false
        dog.render.bedSettlePhase = 1f
        dog.facingFlipCooldown = 0.5f
        dog.actionLockTimer = 0.4f
        dog.render.smoothVx = 0f
        dog.render.action = DogAction.RUN
        dog.render.currentPoseIdx = 1
        dog.render.prevPoseIdx = 1
        dog.render.poseBlend = 1f
        dog.render.animBand = 2
        dog.render.atlasFrameIdx = 80
        dog.render.prevAtlasFrameIdx = 80
        dog.render.prevAtlasFaceSign = dog.render.facing
        dog.render.atlasBandBlend = 1f
        dog.render.smoothPoseHeightMult = 0.94f
        dog.render.landSquash = 0f
        dog.render.hasBoneInMouth = false
        dog.onGround = true
        dog.vy = 0f
        dog.targetX = findUnoccupiedX(w, dog.index, lastBaseUnit * 2.0f)
        dog.mission = DogMission.ROAM
        dog.missionTimer = 3.5f + Random.nextFloat() * 3.0f
    }

    private fun managePackRoster(dt: Float, w: Float, floorY: Float) {
        rosterTimer -= dt
        if (rosterTimer > 0f) return
        rosterTimer = 6.5f + Random.nextFloat() * 5.0f

        if (allPackShowcaseTimer > 0f) return

        var activeCount = 0
        for (a in agents) if (a.active) activeCount++

        val roll = Random.nextFloat()
        if (activeCount < 1 || (activeCount < MAX_CONCURRENT_DOGS && roll < 0.58f)) {
            // Keep at most MAX_CONCURRENT_DOGS (2) active on screen at any time
            val offIdx = pickRandomOffscreenIndex()
            if (offIdx >= 0) {
                spawnDogAtEdge(agents[offIdx], w, floorY, side = if (Random.nextBoolean()) -1f else 1f)
            }
        } else if (activeCount >= MAX_CONCURRENT_DOGS && roll > 0.68f) {
            // Let one dog stroll off-screen so different pairs from the 6 breeds take turns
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
        // Keep bed cleanly anchored at its open-space target once positioned
        if (bed.active && bed.inPosition) {
            bed.y = bed.targetY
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

        // Vertical jump physics (allow elevated open-screen bed dragging/settling/sleeping)
        val inElevatedBedState = dog.mission == DogMission.DRAG_BED_IN ||
            dog.mission == DogMission.BED_SETTLE ||
            dog.mission == DogMission.SLEEP_ON_BED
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
        } else if (!inElevatedBedState) {
            dog.render.y = floorY
            dog.render.bodyPitchDeg = 0f
        }

        dog.desiredVx = 0f
        dog.missionTimer -= dt
        dog.actionLockTimer = max(0f, dog.actionLockTimer - dt)
        dog.facingFlipCooldown = max(0f, dog.facingFlipCooldown - dt)
        dog.render.breathPhase += dt * 2.6f
        if (dog.render.turnProgress < 1f) {
            dog.render.turnProgress = min(1f, dog.render.turnProgress + dt / 0.38f)
        }
        if (dog.mission != DogMission.BED_SETTLE && dog.mission != DogMission.SLEEP_ON_BED) {
            dog.render.inBed = false
        }
        if (dog.mission != DogMission.DRAG_BED_IN) {
            dog.render.bedPulling = false
        }

        when (dog.mission) {
            DogMission.ROAM -> updateRoam(dog, dt, w, floorY)
            DogMission.CHASE_MATE -> updateChaseMate(dog, dt, w)
            DogMission.GREET_SNIFF -> updateGreetSniff(dog, dt, w)
            DogMission.PLAY_WRESTLE -> updatePlayWrestle(dog, dt, w)
            DogMission.WATCH_DIG -> updateWatchDig(dog, dt, w)
            DogMission.JUMP_PLAY -> updateJumpPlay(dog, dt, w)
            DogMission.FETCH_BED_EXIT -> updateFetchBedExit(dog, dt, w)
            DogMission.DRAG_BED_IN -> updateDragBedIn(dog, dt, floorY)
            DogMission.BED_SETTLE -> updateBedSettle(dog, dt, floorY)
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

        // Smooth pose crossfading with velocity hysteresis (eliminates 30fps pose flicker)
        val absVx = abs(dog.render.smoothVx)
        val targetPose = when {
            dog.render.bedPulling -> 3
            dog.render.action == DogAction.SLEEP -> 4
            dog.render.action == DogAction.PLAY_BOW || dog.render.action == DogAction.DIG || dog.render.action == DogAction.CHEW_BONE -> 3
            dog.render.action == DogAction.RUN || dog.render.action == DogAction.JUMP -> 1
            dog.render.action == DogAction.WALK || dog.render.action == DogAction.DRAG_BED -> {
                if (dog.render.currentPoseIdx == 1) {
                    if (absVx > lastBaseUnit * 0.25f) 1 else 0
                } else {
                    if (absVx > lastBaseUnit * 0.55f) 1 else 0
                }
            }
            else -> 0
        }
        if (targetPose != dog.render.currentPoseIdx) {
            dog.render.prevPoseIdx = dog.render.currentPoseIdx
            dog.render.currentPoseIdx = targetPose
            dog.render.poseBlend = 0f
        }
        if (dog.render.poseBlend < 1f) {
            val blendDur = if (targetPose == 1 || dog.render.prevPoseIdx == 1) 0.04f else 0.11f
            dog.render.poseBlend = min(1f, dog.render.poseBlend + dt / blendDur)
        }

        val targetHMult = when (targetPose) {
            4 -> 0.82f
            3 -> 0.84f
            1 -> 0.94f
            else -> 1.0f
        }
        val hAlpha = (1f - exp(-10f * dt)).coerceIn(0f, 1f)
        dog.render.smoothPoseHeightMult += (targetHMult - dog.render.smoothPoseHeightMult) * hAlpha

        val rawTilt = when {
            dog.render.bedPulling -> {
                val tugCycle = sin(dog.render.bedPullPhase * 6.283185f)
                12f - tugCycle * 9f
            }
            dog.render.action == DogAction.JUMP -> dog.render.bodyPitchDeg
            dog.render.action == DogAction.DIG -> 9f + sin(dog.render.digPhase) * 5.5f
            dog.render.action == DogAction.RUN -> sin(dog.render.stridePhase) * 3.0f
            dog.render.action == DogAction.WALK || dog.render.action == DogAction.DRAG_BED -> sin(dog.render.stridePhase) * 1.4f
            dog.render.action == DogAction.PEE -> -6f * dog.render.peeStreamProgress
            else -> 0f
        }
        dog.render.smoothTiltDeg += (rawTilt - dog.render.smoothTiltDeg) * (1f - exp(-12f * dt)).coerceIn(0f, 1f)
        dog.render.landSquash *= exp(-12f * dt)

        // Drive continuous 300-frame (20x15) sprite atlas index with smooth state crossfading
        val currentFaceSign = if (dog.render.turnProgress < 0.999f) {
            if (dog.render.turnStartFacing >= 0f) 1f else -1f
        } else {
            if (dog.render.facing >= 0f) 1f else -1f
        }

        val newBand: Int
        val newFrameIdx: Int
        when {
            dog.render.turnProgress < 0.999f -> {
                newBand = 3
                newFrameIdx = 160 + (dog.render.turnProgress.coerceIn(0f, 1f) * 59.99f).toInt().coerceIn(0, 59)
            }
            dog.render.action == DogAction.SLEEP -> {
                newBand = 5
                val u = (((dog.render.sleepBreathPhase / 6.283185f) % 1f) + 1f) % 1f
                newFrameIdx = 260 + (u * 40f).toInt().coerceIn(0, 39)
            }
            dog.render.bedPulling || dog.render.action == DogAction.PLAY_BOW ||
                dog.render.action == DogAction.DIG || dog.render.action == DogAction.CHEW_BONE -> {
                newBand = 4
                val phaseSrc = when {
                    dog.render.bedPulling -> dog.render.bedPullPhase
                    dog.render.action == DogAction.DIG -> (dog.render.digPhase / 6.283185f)
                    dog.render.action == DogAction.CHEW_BONE -> (dog.render.chewPhase / 6.283185f)
                    else -> (dog.render.tailPhase / 6.283185f)
                }
                val u = ((phaseSrc % 1f) + 1f) % 1f
                newFrameIdx = 220 + (u * 40f).toInt().coerceIn(0, 39)
            }
            dog.render.action == DogAction.RUN || dog.render.action == DogAction.JUMP -> {
                newBand = 2
                val u = (((dog.render.stridePhase / 6.283185f) % 1f) + 1f) % 1f
                newFrameIdx = 80 + (u * 80f).toInt().coerceIn(0, 79)
            }
            dog.render.currentPoseIdx == 1 || dog.render.action == DogAction.WALK ||
                (dog.render.action == DogAction.DRAG_BED && absVx > lastBaseUnit * 0.2f) -> {
                newBand = 1
                val u = (((dog.render.stridePhase / 6.283185f) % 1f) + 1f) % 1f
                newFrameIdx = (u * 80f).toInt().coerceIn(0, 79)
            }
            else -> {
                newBand = 0
                newFrameIdx = 0
            }
        }

        if (newBand != dog.render.animBand) {
            dog.render.prevAtlasFrameIdx = dog.render.atlasFrameIdx
            dog.render.prevAtlasFaceSign = currentFaceSign
            dog.render.animBand = newBand
            dog.render.atlasBandBlend = 0f
        }
        if (dog.render.atlasBandBlend < 1f) {
            dog.render.atlasBandBlend = min(1f, dog.render.atlasBandBlend + dt / 0.14f)
        }
        dog.render.atlasFrameIdx = newFrameIdx
    }

    private fun setDogFacing(dog: DogAgent, newFacing: Float, force: Boolean = false) {
        val targetDir = if (newFacing >= 0f) 1f else -1f
        if (targetDir == dog.render.facing) return
        if (!force && dog.facingFlipCooldown > 0f) return
        dog.render.turnStartFacing = dog.render.facing
        dog.render.facing = targetDir
        dog.render.turnProgress = 0f
        dog.facingFlipCooldown = 0.52f
    }

    private fun steerDog(dog: DogAgent, dir: Float, speed: Float, action: DogAction) {
        setDogFacing(dog, dir)
        dog.desiredVx = dir * speed
        dog.render.action = action
    }

    private fun findUnoccupiedX(w: Float, selfIdx: Int, minGapPx: Float): Float {
        val minX = w * 0.12f
        val maxX = w * 0.88f
        var bestX = minX + Random.nextFloat() * (maxX - minX)
        var bestClearance = -1f
        for (attempt in 0 until 14) {
            val cand = minX + Random.nextFloat() * (maxX - minX)
            var minDist = Float.MAX_VALUE
            for (i in agents.indices) {
                val other = agents[i]
                if (i == selfIdx || !other.active) continue
                minDist = min(minDist, abs(cand - other.render.x))
            }
            if (bed.active) {
                minDist = min(minDist, abs(cand - bed.x) * 0.9f)
            }
            if (minDist >= minGapPx) return cand
            if (minDist > bestClearance) {
                bestClearance = minDist
                bestX = cand
            }
        }
        return bestX
    }

    private fun applyPackSeparation(dt: Float, w: Float) {
        val minSpace = lastBaseUnit * 1.48f
        for (i in agents.indices) {
            val a = agents[i]
            if (!a.active || a.render.inBed || a.render.bedPulling ||
                a.mission == DogMission.SLEEP_ON_BED || a.mission == DogMission.BED_SETTLE ||
                a.mission == DogMission.FETCH_BED_EXIT || a.mission == DogMission.LEAVE_SCREEN
            ) continue

            for (j in (i + 1) until agents.size) {
                val b = agents[j]
                if (!b.active || b.render.inBed || b.render.bedPulling ||
                    b.mission == DogMission.SLEEP_ON_BED || b.mission == DogMission.BED_SETTLE ||
                    b.mission == DogMission.FETCH_BED_EXIT || b.mission == DogMission.LEAVE_SCREEN
                ) continue

                val dx = b.render.x - a.render.x
                val absDx = abs(dx)
                if (absDx < minSpace) {
                    val overlap = minSpace - absDx
                    val pushSign = when {
                        absDx > 4f -> if (dx >= 0f) 1f else -1f
                        a.index % 2 == 0 -> 1f
                        else -> -1f
                    }
                    val nudge = min(overlap * 0.5f, overlap * 3.8f * dt)
                    a.render.x = (a.render.x - pushSign * nudge).coerceIn(lastBaseUnit * 0.5f, w - lastBaseUnit * 0.5f)
                    b.render.x = (b.render.x + pushSign * nudge).coerceIn(lastBaseUnit * 0.5f, w - lastBaseUnit * 0.5f)
                    if (a.mission == DogMission.ROAM && a.render.action == DogAction.IDLE && abs(a.targetX - b.render.x) < minSpace) {
                        a.targetX = (a.targetX - pushSign * lastBaseUnit * 1.4f).coerceIn(w * 0.10f, w * 0.90f)
                    }
                    if (b.mission == DogMission.ROAM && b.render.action == DogAction.IDLE && abs(b.targetX - a.render.x) < minSpace) {
                        b.targetX = (b.targetX + pushSign * lastBaseUnit * 1.4f).coerceIn(w * 0.10f, w * 0.90f)
                    }
                }
            }
        }
    }

    private fun updateRoam(dog: DogAgent, dt: Float, w: Float, floorY: Float) {
        val dist = dog.targetX - dog.render.x
        val walkSpeed = lastBaseUnit * 2.5f * (1f + 0.12f * (dog.breed.heightScale - 1f))
        val runSpeed = walkSpeed * 1.95f
        val wantRun = abs(dist) > w * 0.24f || !dog.onGround
        val speed = if (wantRun) runSpeed else walkSpeed

        val stopDist = lastBaseUnit * 0.42f
        val resumeDist = lastBaseUnit * 0.85f
        val isMoving = dog.render.action == DogAction.WALK || dog.render.action == DogAction.RUN || dog.render.action == DogAction.JUMP

        if (isMoving) {
            if (abs(dist) > stopDist || dog.actionLockTimer > 0f && abs(dist) > lastBaseUnit * 0.2f) {
                val dir = if (dist > 0f) 1f else -1f
                steerDog(dog, dir, speed, if (!dog.onGround) DogAction.JUMP else if (wantRun) DogAction.RUN else DogAction.WALK)
                dog.render.jawOpen = if (wantRun) 0.45f else 0.14f
                dog.render.headPitchDeg = 0f
            } else {
                dog.render.action = DogAction.IDLE
                dog.actionLockTimer = 0.65f
                dog.render.jawOpen = 0.15f
            }
        } else if (abs(dist) > resumeDist && dog.actionLockTimer <= 0f) {
            val dir = if (dist > 0f) 1f else -1f
            steerDog(dog, dir, speed, if (wantRun) DogAction.RUN else DogAction.WALK)
            dog.actionLockTimer = 0.35f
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
        if (mate == null || !mate.active || mate.mission == DogMission.SLEEP_ON_BED || mate.mission == DogMission.BED_SETTLE || dog.missionTimer <= 0f) {
            assignRoamMission(dog, w, runFast = false)
            return
        }
        val desiredX = mate.render.x - mate.render.facing * lastBaseUnit * 2.0f
        val dist = desiredX - dog.render.x
        val speed = lastBaseUnit * 5.0f
        val stopDist = lastBaseUnit * 0.65f
        val resumeDist = lastBaseUnit * 1.45f
        val isBowing = dog.render.action == DogAction.PLAY_BOW

        if ((!isBowing && abs(dist) > stopDist) || (isBowing && abs(dist) > resumeDist && dog.actionLockTimer <= 0f)) {
            val dir = if (dist > 0f) 1f else -1f
            steerDog(dog, dir, speed, if (dog.onGround) DogAction.RUN else DogAction.JUMP)
            dog.render.jawOpen = 0.58f
            if (dog.onGround && abs(dist) in (lastBaseUnit * 1.6f)..(lastBaseUnit * 3.2f) && Random.nextFloat() < 0.025f) {
                dog.onGround = false
                dog.vy = -lastBaseUnit * 7.6f
            }
        } else {
            if (!isBowing) {
                dog.actionLockTimer = 0.60f
            }
            setDogFacing(dog, if (mate.render.x >= dog.render.x) 1f else -1f)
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
        val desiredX = mate.render.x + standSide * lastBaseUnit * 1.55f * max(dog.breed.heightScale, mate.breed.heightScale)
        val dist = desiredX - dog.render.x
        val isIdle = dog.render.action == DogAction.IDLE
        if ((!isIdle && abs(dist) > lastBaseUnit * 0.35f) || (isIdle && abs(dist) > lastBaseUnit * 0.90f && dog.actionLockTimer <= 0f)) {
            val dir = if (dist > 0f) 1f else -1f
            steerDog(dog, dir, lastBaseUnit * 2.2f, DogAction.WALK)
        } else {
            if (!isIdle) dog.actionLockTimer = 0.65f
            setDogFacing(dog, if (mate.render.x >= dog.render.x) 1f else -1f)
            dog.render.action = DogAction.IDLE
            dog.render.headPitchDeg = sin(dog.render.breathPhase * 2.2f) * 8f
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
        val desiredX = mate.render.x + standSide * lastBaseUnit * 1.50f
        val dist = desiredX - dog.render.x
        val isPlay = dog.render.action == DogAction.PLAY_BOW || dog.render.action == DogAction.JUMP
        if ((!isPlay && abs(dist) > lastBaseUnit * 0.45f) || (isPlay && abs(dist) > lastBaseUnit * 1.15f && dog.actionLockTimer <= 0f)) {
            val dir = if (dist > 0f) 1f else -1f
            steerDog(dog, dir, lastBaseUnit * 3.1f, DogAction.RUN)
        } else {
            if (!isPlay) dog.actionLockTimer = 0.60f
            setDogFacing(dog, if (mate.render.x >= dog.render.x) 1f else -1f)
            dog.render.action = if (dog.onGround) DogAction.PLAY_BOW else DogAction.JUMP
            dog.render.jawOpen = 0.55f
            if (dog.onGround && Random.nextFloat() < 0.04f) {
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
        val targetStand = digger.render.x + side * lastBaseUnit * 1.65f
        val dist = targetStand - dog.render.x
        val isPlay = dog.render.action == DogAction.PLAY_BOW
        if ((!isPlay && abs(dist) > lastBaseUnit * 0.35f) || (isPlay && abs(dist) > lastBaseUnit * 0.95f && dog.actionLockTimer <= 0f)) {
            val dir = if (dist > 0f) 1f else -1f
            steerDog(dog, dir, lastBaseUnit * 2.5f, DogAction.WALK)
        } else {
            if (!isPlay) dog.actionLockTimer = 0.60f
            setDogFacing(dog, if (digger.render.x >= dog.render.x) 1f else -1f)
            dog.render.action = DogAction.PLAY_BOW
            dog.render.headPitchDeg = 10f
        }
        val _unusedDt = dt
    }

    private fun updateJumpPlay(dog: DogAgent, dt: Float, w: Float) {
        val dist = dog.targetX - dog.render.x
        if (abs(dist) < lastBaseUnit * 0.85f) {
            dog.targetX = findUnoccupiedX(w, dog.index, lastBaseUnit * 2.1f)
        }
        val nextDist = dog.targetX - dog.render.x
        val dir = if (nextDist >= 0f) 1f else -1f
        steerDog(dog, dir, lastBaseUnit * 4.4f, if (dog.onGround) DogAction.RUN else DogAction.JUMP)
        if (dog.onGround && Random.nextFloat() < 0.085f) {
            dog.onGround = false
            dog.vy = -lastBaseUnit * (7.5f + Random.nextFloat() * 2.2f)
        }
        if (dog.missionTimer <= 0f && dog.onGround) {
            assignRoamMission(dog, w, runFast = false)
        }
        val _unusedDt = dt
    }

    private fun findOpenBedLocation(w: Float, h: Float, floorY: Float, d: Float) {
        val drawW = lastBaseUnit * 2.75f
        val drawH = drawW * 0.622f
        val topNotifBar = max(h * 0.14f, 96f * d)
        val bottomUiTop = min(floorY - 125f * d, h * 0.78f)

        val minX = max(drawW * 0.56f, w * 0.14f)
        val maxX = max(minX + 12f, min(w - drawW * 0.56f, w * 0.86f))
        val minY = topNotifBar + drawH * 0.94f
        val maxY = max(minY + 12f, bottomUiTop - drawH * 0.08f)

        val ledges = CompanionRuntimeBus.detectedLedges.value
        var bestX = (minX + maxX) * 0.5f
        var bestY = minY + (maxY - minY) * 0.45f
        var minOverlapArea = Float.MAX_VALUE

        val cols = 7
        val rows = 6
        for (r in 0..rows) {
            val ry = minY + (maxY - minY) * (r.toFloat() / rows)
            for (c in 0..cols) {
                val cx = minX + (maxX - minX) * (c.toFloat() / cols)
                val jx = (cx + (Random.nextFloat() - 0.5f) * (maxX - minX) * 0.10f).coerceIn(minX, maxX)
                val jy = (ry + (Random.nextFloat() - 0.5f) * (maxY - minY) * 0.10f).coerceIn(minY, maxY)
                bedRectScratch.set(
                    jx - drawW * 0.52f,
                    jy - drawH * 0.94f,
                    jx + drawW * 0.52f,
                    jy + drawH * 0.08f
                )
                var overlapArea = 0f
                for (i in ledges.indices) {
                    val b = ledges[i].bounds
                    iconRectScratch.set(
                        b.left - 8f * d,
                        b.top - 8f * d,
                        b.right + 8f * d,
                        b.bottom + 26f * d
                    )
                    val ix0 = max(bedRectScratch.left, iconRectScratch.left)
                    val iy0 = max(bedRectScratch.top, iconRectScratch.top)
                    val ix1 = min(bedRectScratch.right, iconRectScratch.right)
                    val iy1 = min(bedRectScratch.bottom, iconRectScratch.bottom)
                    if (ix1 > ix0 && iy1 > iy0) {
                        overlapArea += (ix1 - ix0) * (iy1 - iy0)
                    }
                }
                if (overlapArea <= 0.5f) {
                    bed.targetX = jx
                    bed.targetY = jy
                    return
                }
                if (overlapArea < minOverlapArea) {
                    minOverlapArea = overlapArea
                    bestX = jx
                    bestY = jy
                }
            }
        }
        bed.targetX = bestX
        bed.targetY = bestY
    }

    private fun updateFetchBedExit(dog: DogAgent, dt: Float, w: Float) {
        val edgeX = if (dog.entrySide < 0f) -lastBaseUnit * 2.4f else w + lastBaseUnit * 2.4f
        val dist = edgeX - dog.render.x
        val dir = if (dist > 0f) 1f else -1f
        steerDog(dog, dir, lastBaseUnit * 3.6f, DogAction.WALK)

        if (abs(dist) < lastBaseUnit * 0.45f) {
            bed.active = true
            bed.inPosition = false
            findOpenBedLocation(w, lastScreenH, lastFloorY, lastDensity)
            val moveDir = if (bed.targetX >= edgeX) 1f else -1f
            bed.x = edgeX - moveDir * lastBaseUnit * 0.9f
            bed.y = bed.targetY
            dog.render.y = bed.y
            dog.mission = DogMission.DRAG_BED_IN
            // Back onto screen facing TOWARD the bed with jaws gripping its near rim!
            setDogFacing(dog, -moveDir, force = true)
            dog.render.action = DogAction.DRAG_BED
            dog.render.bedPulling = true
            dog.render.bedPullPhase = 0f
            dog.render.jawOpen = 0.28f
            dog.render.headPitchDeg = 14f
            dog.missionTimer = 11f
        }
        val _unusedDt = dt
    }

    private fun updateDragBedIn(dog: DogAgent, dt: Float, floorY: Float) {
        val dist = bed.targetX - bed.x
        val moveDir = if (dist >= 0f) 1f else -1f
        val pullCycleSpeed = 1.65f
        dog.render.bedPullPhase = (dog.render.bedPullPhase + dt * pullCycleSpeed) % 1f
        val p = dog.render.bedPullPhase

        // Rhythmic heave-pull tug (0.0..0.58 pull hard with floor dust puffs, 0.58..1.0 regrip pause)
        val basePullSpeed = lastBaseUnit * 2.35f
        val pullPulse = if (p < 0.58f) {
            val heaveU = p / 0.58f
            0.35f + 1.35f * sin(heaveU * 3.1415927f)
        } else {
            0.08f
        }

        // Keep dog facing TOWARD bed bolster while backing toward open wallpaper spot
        setDogFacing(dog, -moveDir, force = true)
        dog.desiredVx = moveDir * basePullSpeed * pullPulse
        dog.render.action = DogAction.DRAG_BED
        dog.render.bedPulling = true

        bed.x += moveDir * basePullSpeed * pullPulse * dt
        bed.y = bed.targetY
        dog.render.y = bed.y
        // Anchor dog's jaws cleanly onto the front-facing bolster rim edge of prop_dog_bed.png
        val gripOffsetX = moveDir * lastBaseUnit * 1.38f
        dog.render.x = bed.x + gripOffsetX
        dog.render.headPitchDeg = 15f
        dog.render.jawOpen = 0.24f

        if (p < 0.52f && Random.nextFloat() < 0.14f) {
            spawnClod(dog.render.x + moveDir * lastBaseUnit * 0.25f, bed.y, moveDir)
        }

        if (abs(dist) < lastBaseUnit * 0.25f || dog.missionTimer <= 0f) {
            bed.inPosition = true
            bed.x = bed.targetX
            bed.y = bed.targetY
            dog.render.bedPulling = false
            dog.render.headPitchDeg = 0f
            dog.render.jawOpen = 0f
            dog.mission = DogMission.BED_SETTLE
            dog.bedSettleDuration = 1.65f
            dog.missionTimer = dog.bedSettleDuration
            dog.bedNestleFlipMask = 0
            dog.render.bedSettlePhase = 0f
        }
        val _unusedFloor = floorY
    }

    private fun updateBedSettle(dog: DogAgent, dt: Float, floorY: Float) {
        if (!bed.active || !bed.inPosition) {
            dog.render.inBed = false
            dog.onGround = false
            dog.vy = -lastBaseUnit * 2.5f
            assignRoamMission(dog, lastScreenW, runFast = false)
            return
        }
        val elapsed = (dog.bedSettleDuration - dog.missionTimer).coerceAtLeast(0f)
        val u = (elapsed / dog.bedSettleDuration.coerceAtLeast(0.5f)).coerceIn(0f, 1f)
        val targetCenterX = bed.x + (if (dog.breed.heightScale >= 1.15f) 0f else (dog.index % 2 - 0.5f) * lastBaseUnit * 0.36f)
        dog.render.bedReferenceX = bed.x
        bed.y = bed.targetY
        dog.render.y += (bed.y - dog.render.y) * (1f - exp(-7f * dt))

        when {
            u < 0.38f -> {
                val dist = targetCenterX - dog.render.x
                if (abs(dist) > lastBaseUnit * 0.16f) {
                    val dir = if (dist >= 0f) 1f else -1f
                    steerDog(dog, dir, lastBaseUnit * 2.0f, DogAction.WALK)
                } else {
                    dog.render.action = DogAction.IDLE
                }
                dog.render.inBed = false
                dog.render.bedSettlePhase = 0f
            }
            u < 0.76f -> {
                // Two cozy circling nestle turns inside the bolster before lying down
                dog.desiredVx = 0f
                dog.render.x += (targetCenterX - dog.render.x) * (1f - exp(-8f * dt))
                dog.render.inBed = true
                dog.render.bedSettlePhase = ((u - 0.38f) / 0.38f) * 0.45f
                dog.render.action = DogAction.IDLE
                if (u >= 0.40f && (dog.bedNestleFlipMask and 1) == 0) {
                    dog.bedNestleFlipMask = dog.bedNestleFlipMask or 1
                    setDogFacing(dog, -dog.render.facing, force = true)
                }
                if (u >= 0.58f && (dog.bedNestleFlipMask and 2) == 0) {
                    dog.bedNestleFlipMask = dog.bedNestleFlipMask or 2
                    setDogFacing(dog, -dog.render.facing, force = true)
                }
            }
            else -> {
                dog.desiredVx = 0f
                dog.render.x = targetCenterX
                dog.render.y = bed.y
                dog.render.inBed = true
                dog.render.bedSettlePhase = 0.45f + ((u - 0.76f) / 0.24f) * 0.55f
                dog.render.action = DogAction.SLEEP
            }
        }

        if (dog.missionTimer <= 0f) {
            dog.render.inBed = true
            dog.render.bedSettlePhase = 1f
            dog.render.x = targetCenterX
            dog.render.y = bed.y
            dog.desiredVx = 0f
            dog.render.smoothVx = 0f
            dog.render.action = DogAction.SLEEP
            dog.mission = DogMission.SLEEP_ON_BED
            dog.missionTimer = 11f + Random.nextFloat() * 8f
        }
        val _unusedFloor = floorY
    }

    private fun updateSleepOnBed(dog: DogAgent, dt: Float, w: Float) {
        if (!bed.active || !bed.inPosition) {
            dog.render.inBed = false
            dog.onGround = false
            dog.vy = -lastBaseUnit * 2.5f
            assignRoamMission(dog, w, runFast = false)
            return
        }
        val sleepOffset = if (dog.breed.heightScale >= 1.15f) {
            0f
        } else {
            (if (dog.index % 2 == 0) -0.34f else 0.34f) * lastBaseUnit
        }
        val targetSleepX = bed.x + sleepOffset
        val dist = targetSleepX - dog.render.x
        val distY = bed.y - dog.render.y
        if (!dog.render.inBed && (abs(dist) > lastBaseUnit * 0.32f || abs(distY) > lastBaseUnit * 0.25f)) {
            val dir = if (dist >= 0f) 1f else -1f
            steerDog(dog, dir, lastBaseUnit * 2.2f, DogAction.WALK)
            dog.render.y += distY * (1f - exp(-5f * dt))
            return
        }
        if (!dog.render.inBed) {
            dog.mission = DogMission.BED_SETTLE
            dog.bedSettleDuration = 1.2f
            dog.missionTimer = dog.bedSettleDuration
            dog.bedNestleFlipMask = 0
            dog.render.bedSettlePhase = 0f
            return
        }
        dog.render.x = targetSleepX
        dog.render.y = bed.y
        dog.render.bedReferenceX = bed.x
        dog.render.inBed = true
        dog.render.bedSettlePhase = 1f
        dog.render.action = DogAction.SLEEP
        dog.render.sleepBreathPhase += dt * 2.1f
        dog.render.zzzPhase = (dog.render.zzzPhase + dt * 0.42f) % 1f
        if (dog.missionTimer <= 0f) {
            dog.render.inBed = false
            dog.onGround = false
            dog.vy = -lastBaseUnit * 3.0f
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

        setDogFacing(dog, if (hole.x >= dog.render.x) 1f else -1f, force = true)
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
        setDogFacing(dog, 1f, force = true)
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
            assignFetchBedMission(dog, w, lastScreenH, floorY)
            return
        }

        // Sleep on bed if deployed (cap to 1 giant Dane/Kangal OR up to 2 compact dogs!)
        if (bed.active && bed.inPosition && r < 0.28f && canSleepInBed(dog)) {
            dog.mission = DogMission.SLEEP_ON_BED
            dog.render.inBed = false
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
        dog.targetX = findUnoccupiedX(w, dog.index, lastBaseUnit * 1.95f)
        dog.missionTimer = if (runFast) 2.8f else 3.2f + Random.nextFloat() * 3.5f
    }

    private fun assignFetchBedMission(dog: DogAgent, w: Float, h: Float, floorY: Float) {
        lastScreenH = h
        lastFloorY = floorY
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
        val hx = findUnoccupiedX(w, dog.index, lastBaseUnit * 2.0f)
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

    private fun canSleepInBed(candidate: DogAgent): Boolean {
        var giantCount = 0
        var totalCount = 0
        for (a in agents) {
            if (!a.active) continue
            if (a.mission == DogMission.SLEEP_ON_BED || a.mission == DogMission.BED_SETTLE) {
                totalCount++
                if (a.breed.heightScale >= 1.15f) giantCount++
            }
        }
        if (totalCount == 0) return true
        if (candidate.breed.heightScale >= 1.15f || giantCount > 0) return false
        return totalCount < 2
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
            if (i != selfIdx && agents[i].active &&
                agents[i].mission != DogMission.SLEEP_ON_BED &&
                agents[i].mission != DogMission.BED_SETTLE &&
                agents[i].mission != DogMission.DRAG_BED_IN &&
                agents[i].mission != DogMission.FETCH_BED_EXIT
            ) {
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

    companion object {
        private const val MAX_CONCURRENT_DOGS = 2
    }
}
