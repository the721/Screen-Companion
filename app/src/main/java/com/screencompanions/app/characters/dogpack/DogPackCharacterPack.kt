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
    BARK_PLAY,
    CHASE_TOY,
    CARRY_TOY,
    TUG_WAR,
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
    var toyIndex: Int = -1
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
    var barkRemaining: Int = 0
    var barkSubClock: Float = 0f
    var jumpCooldown: Float = 0f
    var jumpPrepTimer: Float = 0f
    var pendingJumpVy: Float = 0f
    var doubleBlinkQueued: Boolean = false
    var earSpringVel: Float = 0f
    var targetDepthLayer: Float = 0f
    var frontLookTimer: Float = 0f

    fun triggerBarkBurst(count: Int) {
        if (barkRemaining <= 0) {
            barkRemaining = count
            barkSubClock = 0f
        }
    }
}

class DogPackVisualController : CharacterVisualController {

    private val renderer = RealisticDogRenderer()
    private val agents = Array(6) { idx -> DogAgent(DogBreed.values()[idx], idx) }
    private val bed = DogBedProp()
    private val holes = Array(3) { DirtHoleProp() }
    private val clods = Array(20) { DirtClodParticle() }
    private val peeMarks = Array(3) { slot -> PeeMarkProp(slot) }
    private val toys = Array(2) { DogToyProp() }

    private var initialized = false
    private var rosterTimer = 0f
    private var allPackShowcaseTimer = 0f
    private var bedCooldown = 5f
    private var toySpawnCooldown = 2.5f
    private var nextToyCycle = 0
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
        for (t in toys) {
            t.active = false
            t.holderIdxA = -1
            t.holderIdxB = -1
        }
        for (a in agents) {
            a.active = false
            a.render.holdingToy = false
            a.render.barkPulse = 0f
            a.render.stomachTuck = 0f
            a.render.jumpAnticipation = 0f
            a.render.jumpVyNorm = 0f
            a.render.frontLookBlend = 0f
            a.render.earBounceDeg = 0f
            a.barkRemaining = 0
            a.jumpPrepTimer = 0f
            a.jumpCooldown = 0f
            a.earSpringVel = 0f
            a.frontLookTimer = 0f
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
        if (toySpawnCooldown > 0f) {
            toySpawnCooldown = max(0f, toySpawnCooldown - clampedDt)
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

        // 4b. Ground-resting free toys (bouncing tennis ball, lying squeaky plush or coiled rope)
        for (i in toys.indices) {
            val t = toys[i]
            if (t.active && t.holderIdxA < 0 && t.holderIdxB < 0) {
                renderer.drawToy(canvas, t, unit)
            }
        }

        // 5. Foreground active dogs sorted back-to-front by subtle depth lane offset
        drawForegroundDogsSorted(canvas, unit)

        // 6. Active 2-dog stretched 3D braided rope tug spanning between both dogs' mouths,
        // followed by upper-muzzle occlusion caps so the rope sits cleanly INSIDE both jaws!
        for (i in toys.indices) {
            val t = toys[i]
            if (t.active && t.type == ToyType.ROPE_TUG && t.holderIdxA >= 0 && t.holderIdxB >= 0) {
                val dogA = agents.getOrNull(t.holderIdxA)?.takeIf { it.active }
                val dogB = agents.getOrNull(t.holderIdxB)?.takeIf { it.active }
                if (dogA != null && dogB != null) {
                    renderer.computeMouthWorldPosition(dogA.render, unit)
                    renderer.computeMouthWorldPosition(dogB.render, unit)
                    t.endAx = dogA.render.mouthWorldX
                    t.endAy = dogA.render.mouthWorldY
                    t.endBx = dogB.render.mouthWorldX
                    t.endBy = dogB.render.mouthWorldY
                    renderer.drawToy(canvas, t, unit)
                    renderer.drawUpperMuzzleCapOverlay(canvas, dogA.render, unit)
                    renderer.drawUpperMuzzleCapOverlay(canvas, dogB.render, unit)
                }
            }
        }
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
        // Spawn an interactive toy on screen immediately so dogB engages in chase/play/bark!
        val toySlot = spawnToy(w * 0.54f, floorY - lastBaseUnit * 0.6f, ToyType.values()[nextToyCycle % 3])
        nextToyCycle = (nextToyCycle + 1) % 3
        if (toySlot >= 0) {
            assignToyMission(dogB, toySlot)
            dogB.triggerBarkBurst(2)
        } else {
            assignDigMission(dogB, w, floorY)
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
        val initDepth = if (dog.index % 2 == 0) 0.55f else -0.55f
        dog.targetDepthLayer = initDepth
        dog.render.depthLayer = initDepth
        dog.render.laneOffsetY = initDepth * (lastBaseUnit * 0.082f)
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
        dog.render.gaitBlend = 0.55f
        dog.render.barkPulse = 0f
        dog.render.stomachTuck = 0f
        dog.render.crouchAmount = 0f
        dog.render.brakeLean = 0f
        dog.render.headLookPitchDeg = 0f
        dog.render.holdingToy = false
        dog.render.jumpAnticipation = 0f
        dog.render.jumpVyNorm = 0f
        dog.render.earBounceDeg = 0f
        dog.render.frontLookBlend = 0f
        dog.barkRemaining = 0
        dog.jumpCooldown = 1.6f
        dog.jumpPrepTimer = 0f
        dog.pendingJumpVy = 0f
        dog.earSpringVel = 0f
        dog.frontLookTimer = 0f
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

        // Update interactive toys (Tennis Ball, Braided Rope Tug, Squeaky Plush)
        updateToys(dt, w, floorY)
    }

    private fun breedJumpAthleticism(breed: DogBreed): Float = when (breed) {
        DogBreed.TRICOLOR_BORDER_COLLIE -> 1.08f
        DogBreed.BLACK_PIT_LAB -> 1.02f
        DogBreed.GREY_GREAT_DANE -> 0.90f
        DogBreed.BLACK_GREAT_DANE -> 0.90f
        DogBreed.KANGAL -> 0.86f
        DogBreed.SMOOTH_CHOW -> 0.82f
    }

    private fun requestNaturalJump(dog: DogAgent, strengthMult: Float = 1.0f) {
        if (!dog.onGround || dog.jumpCooldown > 0f || dog.jumpPrepTimer > 0f) return
        val ath = breedJumpAthleticism(dog.breed)
        // Compact, snappy athletic jump: peak height ~0.32..0.54 x baseUnit (60%+ lower than old moon hops!)
        dog.pendingJumpVy = -lastBaseUnit * (5.65f * strengthMult * ath)
        dog.jumpPrepTimer = 0.12f
        dog.jumpCooldown = 2.0f + Random.nextFloat() * 1.4f
    }

    private fun updateDog(dog: DogAgent, dt: Float, w: Float, floorY: Float) {
        dog.render.groundY = floorY
        dog.render.breathPhase += dt * 3.2f
        dog.render.tailPhase += dt * (if (dog.render.action == DogAction.PLAY_BOW || dog.render.action == DogAction.RUN) 14f else 6.5f)
        dog.jumpCooldown = max(0f, dog.jumpCooldown - dt)
        dog.frontLookTimer = max(0f, dog.frontLookTimer - dt)

        // Natural asymmetric blinking (fast 35% lid drop -> smooth 65% lid lift + occasional double-blink!)
        dog.nextBlinkIn -= dt
        if (dog.nextBlinkIn <= 0f) {
            dog.blinkTimer = 0.175f
            if (dog.doubleBlinkQueued) {
                dog.doubleBlinkQueued = false
                dog.nextBlinkIn = 2.6f + Random.nextFloat() * 3.2f
            } else if (Random.nextFloat() < 0.20f) {
                dog.doubleBlinkQueued = true
                dog.nextBlinkIn = 0.34f
            } else {
                dog.nextBlinkIn = 2.4f + Random.nextFloat() * 3.4f
            }
        }
        var blinkVal = if (dog.blinkTimer > 0f) {
            dog.blinkTimer = max(0f, dog.blinkTimer - dt)
            val progress = 1f - (dog.blinkTimer / 0.175f).coerceIn(0f, 1f)
            if (progress < 0.35f) {
                sin((progress / 0.35f) * 1.5707964f)
            } else {
                sin(((1f - progress) / 0.65f) * 1.5707964f)
            }
        } else 0f
        // Cozy happy half-squint during bed-settling
        if (dog.mission == DogMission.BED_SETTLE && dog.render.inBed) {
            blinkVal = max(blinkVal, 0.42f)
        }
        dog.render.blinkAmount = blinkVal.coerceIn(0f, 1f)

        // Pre-jump 0.12s anticipation crouch -> snappy liftoff!
        if (dog.jumpPrepTimer > 0f) {
            dog.jumpPrepTimer = max(0f, dog.jumpPrepTimer - dt)
            val prepU = 1f - (dog.jumpPrepTimer / 0.12f).coerceIn(0f, 1f)
            dog.render.jumpAnticipation = sin(prepU * 3.1415927f)
            if (dog.jumpPrepTimer <= 0f && dog.onGround) {
                dog.onGround = false
                dog.vy = dog.pendingJumpVy
                dog.render.jumpAnticipation = 0f
                dog.render.action = DogAction.JUMP
            }
        } else {
            dog.render.jumpAnticipation *= exp(-18f * dt)
        }

        // Realistic snappy jump physics (gravity = 36 * baseUnit, CORRECT nose-up takeoff -> level apex -> nose-down landing pitch!)
        val inElevatedBedState = dog.mission == DogMission.DRAG_BED_IN ||
            dog.mission == DogMission.BED_SETTLE ||
            dog.mission == DogMission.SLEEP_ON_BED
        if (inElevatedBedState && bed.active) {
            dog.render.groundY = bed.y
        }
        if (!dog.onGround) {
            val grav = lastBaseUnit * 36f
            dog.vy += grav * dt
            dog.render.y += dog.vy * dt
            // FIXED PITCH SIGN: vy < 0 (rising) -> negative deg (CCW = NOSE UP); vy > 0 (falling) -> positive deg (CW = NOSE DOWN)!
            val normVy = (dog.vy / (lastBaseUnit * 5.8f).coerceAtLeast(1f)).coerceIn(-1f, 1f)
            dog.render.jumpVyNorm = normVy
            dog.render.bodyPitchDeg = (normVy * 12.5f).coerceIn(-14f, 11.5f)
            if (dog.render.y >= floorY) {
                dog.render.y = floorY
                dog.vy = 0f
                dog.onGround = true
                dog.render.jumpVyNorm = 0f
                dog.render.bodyPitchDeg = 0f
                dog.render.landSquash = 1f
            }
        } else if (!inElevatedBedState) {
            dog.render.y = floorY
            dog.render.jumpVyNorm = 0f
            dog.render.bodyPitchDeg = 0f
        }

        dog.desiredVx = 0f
        dog.missionTimer -= dt
        dog.actionLockTimer = max(0f, dog.actionLockTimer - dt)
        dog.facingFlipCooldown = max(0f, dog.facingFlipCooldown - dt)
        if (dog.render.turnProgress < 1f) {
            // Smooth 0.54s 9-angle 3D turnaround (+90° -> +67.5° -> +45° -> +22.5° -> 0° -> -22.5° -> -45° -> -67.5° -> -90°)!
            dog.render.turnProgress = min(1f, dog.render.turnProgress + dt / 0.54f)
        }
        if (dog.mission != DogMission.BED_SETTLE && dog.mission != DogMission.SLEEP_ON_BED) {
            dog.render.inBed = false
        }
        if (dog.mission != DogMission.DRAG_BED_IN) {
            dog.render.bedPulling = false
        }
        if (dog.mission != DogMission.CARRY_TOY && dog.mission != DogMission.TUG_WAR) {
            dog.render.holdingToy = false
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
            DogMission.BARK_PLAY -> updateBarkPlay(dog, w)
            DogMission.CHASE_TOY -> updateChaseToy(dog, dt, w)
            DogMission.CARRY_TOY -> updateCarryToy(dog, dt, w)
            DogMission.TUG_WAR -> updateTugWar(dog, dt, w)
            DogMission.LEAVE_SCREEN -> updateLeaveScreen(dog, dt, w)
        }

        // Smooth exponential velocity easing & breed-length-calibrated foot-speed locking (eliminates ice skating!)
        val vxAlpha = (1f - exp(-10f * dt)).coerceIn(0f, 1f)
        val prevSmoothVx = dog.render.smoothVx
        dog.render.smoothVx += (dog.desiredVx - dog.render.smoothVx) * vxAlpha
        if (dog.mission != DogMission.DRAG_BED_IN) {
            dog.render.x += dog.render.smoothVx * dt
        }
        val absVx = abs(dog.render.smoothVx)
        val strideDenom = (lastBaseUnit * 0.44f * dog.breed.lengthScale).coerceAtLeast(1f)
        dog.render.stridePhase += dt * (absVx / strideDenom).coerceIn(0f, 16f)

        // Smooth 4-beat walk (0.0) -> diagonal trot (0.5) -> rotary gallop (1.0) gait blend
        val kinAlpha = (1f - exp(-11f * dt)).coerceIn(0f, 1f)
        val walkRef = (lastBaseUnit * 2.15f * (1f + 0.10f * (dog.breed.heightScale - 1f))).coerceAtLeast(1f)
        val targetGait = ((absVx - walkRef * 0.85f) / (walkRef * 1.25f)).coerceIn(0f, 1f)
        dog.render.gaitBlend += (targetGait - dog.render.gaitBlend) * kinAlpha

        val decelAmt = ((absVx - abs(dog.desiredVx)) / lastBaseUnit.coerceAtLeast(1f)).coerceAtLeast(0f)
        val targetBrake = if (dog.render.action == DogAction.IDLE) 0f else (decelAmt * 0.25f).coerceIn(0f, 1f)
        dog.render.brakeLean = if (dog.render.action == DogAction.IDLE) {
            0f
        } else {
            dog.render.brakeLean + (targetBrake - dog.render.brakeLean) * kinAlpha
        }

        // Smooth 3D depth-lane interpolation (dogs glide smoothly into foreground/background lanes while passing!)
        val depthAlpha = (1f - exp(-6.5f * dt)).coerceIn(0f, 1f)
        dog.render.depthLayer += (dog.targetDepthLayer - dog.render.depthLayer) * depthAlpha
        dog.render.laneOffsetY = dog.render.depthLayer * (lastBaseUnit * 0.082f)

        // Occasional brief friendly front-3/4 look at user when calmly idling
        val targetFrontLook = if (dog.frontLookTimer > 0f && dog.render.action == DogAction.IDLE && dog.onGround) 1f else 0f
        dog.render.frontLookBlend += (targetFrontLook - dog.render.frontLookBlend) * (1f - exp(-7f * dt))

        // Spring-physics ear bounce driven by horizontal acceleration, trot bob & jumps!
        val horizAccel = (dog.render.smoothVx - prevSmoothVx) / dt.coerceAtLeast(0.008f)
        val earTarget = (-horizAccel / (lastBaseUnit * 30f) * 8f * dog.render.facing +
            dog.render.jumpVyNorm * 10f -
            dog.render.landSquash * 14f).coerceIn(-18f, 18f)
        val earOmega = 16f
        val earDamp = 0.62f
        val earAccel = -earOmega * earOmega * (dog.render.earBounceDeg - earTarget) - 2f * earDamp * earOmega * dog.earSpringVel
        dog.earSpringVel += earAccel * dt
        dog.render.earBounceDeg = (dog.render.earBounceDeg + dog.earSpringVel * dt).coerceIn(-22f, 22f)

        val targetCrouch = when (dog.render.action) {
            DogAction.DIG -> 0.72f
            DogAction.PLAY_BOW -> 0.85f
            DogAction.TUG_WAR -> 0.65f
            else -> 0f
        }
        dog.render.crouchAmount += (targetCrouch - dog.render.crouchAmount) * kinAlpha

        val targetLook = when (dog.render.action) {
            DogAction.DIG -> 20f
            DogAction.BARK -> -10f
            else -> dog.render.headPitchDeg * 0.65f
        }
        dog.render.headLookPitchDeg += (targetLook - dog.render.headLookPitchDeg) * kinAlpha

        // Bark burst driver: hinged jaw snaps crisp & stomach pulls inward on every bark!
        if (dog.barkRemaining > 0) {
            dog.barkSubClock += dt
            val cycleDur = 0.34f
            if (dog.barkSubClock >= cycleDur) {
                dog.barkSubClock -= cycleDur
                dog.barkRemaining--
            }
            if (dog.barkRemaining > 0) {
                val p = (dog.barkSubClock / cycleDur).coerceIn(0f, 1f)
                val pulse = when {
                    p < 0.18f -> 0f
                    p < 0.62f -> sin(((p - 0.18f) / 0.44f) * 3.1415927f)
                    else -> 0f
                }
                dog.render.barkPulse = pulse
                dog.render.stomachTuck = pulse
                dog.render.jawOpen = max(dog.render.jawOpen, pulse * 0.96f)
            } else {
                dog.render.barkPulse = 0f
                dog.render.stomachTuck = 0f
            }
        } else {
            dog.render.barkPulse *= exp(-14f * dt)
            dog.render.stomachTuck *= exp(-12f * dt)
        }

        // Smooth horizontal turn pivoting
        val faceAlpha = (1f - exp(-12f * dt)).coerceIn(0f, 1f)
        dog.render.renderFacing += (dog.render.facing - dog.render.renderFacing) * faceAlpha
        dog.render.landSquash *= exp(-11f * dt)

        val rawTilt = when {
            dog.render.bedPulling || dog.render.action == DogAction.DRAG_BED -> 0f
            dog.render.action == DogAction.IDLE || dog.render.action == DogAction.BARK -> 0f
            dog.render.action == DogAction.JUMP -> dog.render.bodyPitchDeg
            dog.render.action == DogAction.PEE -> -3.5f * dog.render.peeStreamProgress
            else -> 0f
        }
        val tiltDecay = if (rawTilt == 0f) (1f - exp(-22f * dt)).coerceIn(0f, 1f) else kinAlpha
        dog.render.smoothTiltDeg += (rawTilt - dog.render.smoothTiltDeg) * tiltDecay
        if (dog.render.action == DogAction.IDLE) {
            dog.render.crouchAmount *= exp(-22f * dt)
            if (abs(dog.render.smoothTiltDeg) < 0.15f) dog.render.smoothTiltDeg = 0f
        }

        // Update exact world muzzle coordinates so balls, plush toys & tug ropes lock to jaws!
        renderer.computeMouthWorldPosition(dog.render, lastBaseUnit)
    }

    private fun setDogFacing(dog: DogAgent, newFacing: Float, force: Boolean = false) {
        val targetDir = if (newFacing >= 0f) 1f else -1f
        if (targetDir == dog.render.facing) return
        if (!force && dog.facingFlipCooldown > 0f) return
        dog.render.turnStartFacing = dog.render.facing
        dog.render.facing = targetDir
        dog.render.turnProgress = 0f
        dog.facingFlipCooldown = 0.62f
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
        val passZone = lastBaseUnit * 3.0f
        val idleComfortGap = lastBaseUnit * 1.15f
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
                val aMoving = abs(a.render.smoothVx) > lastBaseUnit * 0.25f ||
                    abs(a.desiredVx) > lastBaseUnit * 0.25f ||
                    a.render.action == DogAction.WALK ||
                    a.render.action == DogAction.RUN ||
                    a.render.action == DogAction.JUMP ||
                    a.render.action == DogAction.CARRY_TOY
                val bMoving = abs(b.render.smoothVx) > lastBaseUnit * 0.25f ||
                    abs(b.desiredVx) > lastBaseUnit * 0.25f ||
                    b.render.action == DogAction.WALK ||
                    b.render.action == DogAction.RUN ||
                    b.render.action == DogAction.JUMP ||
                    b.render.action == DogAction.CARRY_TOY

                if (absDx < passZone && (aMoving || bMoving)) {
                    // SMOOTH 3D DEPTH-LANE PASSING: Let moving dogs walk & run freely past each other in foreground/background lanes!
                    val aFront = if (abs(a.render.depthLayer - b.render.depthLayer) > 0.25f) {
                        a.render.depthLayer > b.render.depthLayer
                    } else {
                        a.index < b.index
                    }
                    a.targetDepthLayer = if (aFront) 0.95f else -0.95f
                    b.targetDepthLayer = if (aFront) -0.95f else 0.95f
                } else if (!aMoving && !bMoving && absDx < idleComfortGap) {
                    // Only gently sidestep when BOTH dogs are completely stationary right on top of each other
                    val overlap = idleComfortGap - absDx
                    val pushSign = when {
                        absDx > 4f -> if (dx >= 0f) 1f else -1f
                        a.index % 2 == 0 -> 1f
                        else -> -1f
                    }
                    val nudge = min(overlap * 0.35f, overlap * 1.8f * dt)
                    a.render.x = (a.render.x - pushSign * nudge).coerceIn(lastBaseUnit * 0.5f, w - lastBaseUnit * 0.5f)
                    b.render.x = (b.render.x + pushSign * nudge).coerceIn(lastBaseUnit * 0.5f, w - lastBaseUnit * 0.5f)
                }
            }
        }
    }

    private fun updateRoam(dog: DogAgent, dt: Float, w: Float, floorY: Float) {
        val dist = dog.targetX - dog.render.x
        val walkSpeed = lastBaseUnit * 2.25f * (1f + 0.11f * (dog.breed.heightScale - 1f))
        val runSpeed = walkSpeed * 2.00f
        val wantRun = abs(dist) > w * 0.28f || !dog.onGround
        val speed = if (wantRun) runSpeed else walkSpeed

        val stopDist = lastBaseUnit * 0.42f
        val resumeDist = lastBaseUnit * 0.85f
        val isMoving = dog.render.action == DogAction.WALK || dog.render.action == DogAction.RUN || dog.render.action == DogAction.JUMP

        if (isMoving) {
            if (abs(dist) > stopDist || dog.actionLockTimer > 0f && abs(dist) > lastBaseUnit * 0.2f) {
                val dir = if (dist > 0f) 1f else -1f
                steerDog(dog, dir, speed, if (!dog.onGround) DogAction.JUMP else if (wantRun) DogAction.RUN else DogAction.WALK)
                dog.render.jawOpen = if (wantRun) 0.58f else 0.12f
                dog.render.headPitchDeg = 0f
            } else {
                dog.render.action = DogAction.IDLE
                dog.actionLockTimer = 0.65f
                dog.render.jawOpen = 0.04f
                if (Random.nextFloat() < 0.28f) {
                    dog.frontLookTimer = 1.6f + Random.nextFloat() * 1.4f
                }
            }
        } else if (abs(dist) > resumeDist && dog.actionLockTimer <= 0f) {
            val dir = if (dist > 0f) 1f else -1f
            steerDog(dog, dir, speed, if (wantRun) DogAction.RUN else DogAction.WALK)
            dog.actionLockTimer = 0.35f
        } else {
            dog.render.action = DogAction.IDLE
            dog.render.jawOpen = 0.04f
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
        val speed = lastBaseUnit * 4.5f
        val stopDist = lastBaseUnit * 0.65f
        val resumeDist = lastBaseUnit * 1.45f
        val isBowing = dog.render.action == DogAction.PLAY_BOW

        if ((!isBowing && abs(dist) > stopDist) || (isBowing && abs(dist) > resumeDist && dog.actionLockTimer <= 0f)) {
            val dir = if (dist > 0f) 1f else -1f
            steerDog(dog, dir, speed, if (dog.onGround) DogAction.RUN else DogAction.JUMP)
            dog.render.jawOpen = 0.66f
            if (dog.onGround && abs(dist) in (lastBaseUnit * 1.6f)..(lastBaseUnit * 3.2f) && Random.nextFloat() < dt * 0.55f) {
                requestNaturalJump(dog, strengthMult = 0.96f)
            }
        } else {
            if (!isBowing) {
                dog.actionLockTimer = 0.60f
            }
            setDogFacing(dog, if (mate.render.x >= dog.render.x) 1f else -1f)
            dog.render.action = DogAction.PLAY_BOW
            dog.render.headPitchDeg = -14f
            dog.render.jawOpen = 0.72f
        }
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
            dog.render.jawOpen = 0.64f
            if (dog.onGround && Random.nextFloat() < dt * 0.45f) {
                requestNaturalJump(dog, strengthMult = 0.86f)
            }
        }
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
        val isWatching = dog.render.action == DogAction.IDLE
        if ((!isWatching && abs(dist) > lastBaseUnit * 0.35f) || (isWatching && abs(dist) > lastBaseUnit * 0.95f && dog.actionLockTimer <= 0f)) {
            val dir = if (dist > 0f) 1f else -1f
            steerDog(dog, dir, lastBaseUnit * 2.5f, DogAction.WALK)
        } else {
            if (!isWatching) dog.actionLockTimer = 0.60f
            setDogFacing(dog, if (digger.render.x >= dog.render.x) 1f else -1f)
            dog.render.action = DogAction.IDLE
            dog.render.headPitchDeg = 8f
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
        steerDog(dog, dir, lastBaseUnit * 4.1f, if (dog.onGround) DogAction.RUN else DogAction.JUMP)
        dog.render.jawOpen = 0.62f
        // Natural dt-scaled playful bound with built-in 2s+ cooldown & anticipation coil (no pogo-sticking!)
        if (dog.onGround && Random.nextFloat() < dt * 0.85f) {
            requestNaturalJump(dog, strengthMult = 0.94f + Random.nextFloat() * 0.14f)
        }
        if (dog.missionTimer <= 0f && dog.onGround) {
            assignRoamMission(dog, w, runFast = false)
        }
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
            dog.render.groundY = bed.y
            dog.render.x = renderer.computeBedDragDogX(dog.breed, bed.x, moveDir, lastBaseUnit)
            dog.mission = DogMission.DRAG_BED_IN
            // Back onto screen facing TOWARD the bed with lowered jaws gripping the quilted bolster rim!
            setDogFacing(dog, -moveDir, force = true)
            dog.render.turnProgress = 1f
            dog.render.action = DogAction.DRAG_BED
            dog.render.bedPulling = true
            dog.render.bedPullPhase = 0f
            dog.render.smoothTiltDeg = 0f
            dog.render.bodyPitchDeg = 0f
            dog.render.jawOpen = 0.24f
            dog.render.headPitchDeg = 0f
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
        dog.render.groundY = bed.y
        // Lock dog's lowered open jaws cleanly onto the leading bolster rim of prop_dog_bed.png!
        dog.render.x = renderer.computeBedDragDogX(dog.breed, bed.x, moveDir, lastBaseUnit)
        dog.render.smoothTiltDeg = 0f
        dog.render.bodyPitchDeg = 0f
        dog.render.headPitchDeg = 0f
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
            dog.vy = -lastBaseUnit * 2.0f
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
        dog.render.digPhase += dt * 13.5f
        dog.render.headPitchDeg = 28f
        dog.render.jawOpen = 0.24f
        hole.depth = min(1f, hole.depth + dt * 0.24f)
        hole.idleTimer = 0f

        dog.clodCooldown -= dt
        val rakePeak = sin(dog.render.digPhase) > 0.82f || sin(dog.render.digPhase + 3.1415927f) > 0.82f
        if (rakePeak && dog.clodCooldown <= 0f) {
            dog.clodCooldown = 0.11f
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

        // Play with an active toy or spawn a fresh Tennis Ball / Rope Tug / Squeaky Plush!
        val freeToy = findAvailableToy(dog.index)
        if (freeToy >= 0 && r < 0.42f) {
            assignToyMission(dog, freeToy)
            return
        }
        if (freeToy < 0 && toySpawnCooldown <= 0f && r < 0.36f) {
            val chosen = ToyType.values()[nextToyCycle % 3]
            nextToyCycle = (nextToyCycle + 1) % 3
            val spawned = spawnToy(w * (0.25f + Random.nextFloat() * 0.50f), floorY - lastBaseUnit * 0.8f, chosen)
            if (spawned >= 0) {
                toySpawnCooldown = 14f
                assignToyMission(dog, spawned)
                return
            }
        }

        // Playful expressive barking (jaw hinge + stomach pull-in!)
        if (r < 0.44f) {
            dog.mission = DogMission.BARK_PLAY
            dog.missionTimer = 2.4f
            dog.triggerBarkBurst(Random.nextInt(2, 4))
            return
        }

        // Dig a hole & look for a buried bone
        if (r < 0.56f) {
            assignDigMission(dog, w, floorY)
            return
        }

        // Direct social interaction with an active packmate (greet-sniff, play-wrestle, or chase!)
        val mateIdx = pickPlaymateIndex(dog.index)
        if (mateIdx >= 0 && r < 0.82f) {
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

        if (r < 0.88f) {
            dog.mission = DogMission.JUMP_PLAY
            dog.targetX = w * (0.14f + Random.nextFloat() * 0.72f)
            dog.missionTimer = 3.2f + Random.nextFloat() * 2.5f
            return
        }

        assignRoamMission(dog, w, runFast = Random.nextFloat() < 0.4f)
    }

    private fun updateBarkPlay(dog: DogAgent, w: Float) {
        val mateIdx = pickPlaymateIndex(dog.index)
        if (mateIdx >= 0) {
            setDogFacing(dog, if (agents[mateIdx].render.x >= dog.render.x) 1f else -1f)
        }
        dog.desiredVx = 0f
        dog.render.action = DogAction.BARK
        if (dog.barkRemaining <= 0 && dog.missionTimer <= 0f) {
            assignRoamMission(dog, w, runFast = false)
        }
    }

    private fun updateChaseToy(dog: DogAgent, dt: Float, w: Float) {
        val toy = toys.getOrNull(dog.toyIndex)
        if (toy == null || !toy.active || dog.missionTimer <= 0f) {
            assignRoamMission(dog, w, runFast = false)
            return
        }
        if (toy.type == ToyType.ROPE_TUG && toy.holderIdxA >= 0 && toy.holderIdxA != dog.index && toy.holderIdxB < 0) {
            // Join tug-of-war on opposite end of the rope!
            val holder = agents.getOrNull(toy.holderIdxA)
            if (holder != null && holder.active) {
                val grabX = holder.render.x + holder.render.facing * lastBaseUnit * 1.45f
                val dist = grabX - dog.render.x
                if (abs(dist) > lastBaseUnit * 0.40f) {
                    val dir = if (dist >= 0f) 1f else -1f
                    steerDog(dog, dir, lastBaseUnit * 4.2f, DogAction.RUN)
                    dog.render.jawOpen = 0.55f
                    return
                }
                toy.holderIdxB = dog.index
                dog.mission = DogMission.TUG_WAR
                dog.missionTimer = 5.5f + Random.nextFloat() * 2.5f
                holder.mission = DogMission.TUG_WAR
                holder.toyIndex = dog.toyIndex
                holder.missionTimer = dog.missionTimer
                holder.triggerBarkBurst(2)
                return
            }
        }

        val dist = toy.x - dog.render.x
        if (abs(dist) > lastBaseUnit * 0.65f) {
            val dir = if (dist >= 0f) 1f else -1f
            steerDog(dog, dir, lastBaseUnit * 4.5f, if (dog.onGround) DogAction.RUN else DogAction.JUMP)
            dog.render.jawOpen = if (abs(dist) < lastBaseUnit * 1.8f) 0.78f else 0.45f
            if (toy.y < dog.render.y - lastBaseUnit * 0.55f && dog.onGround && abs(dist) < lastBaseUnit * 1.4f) {
                requestNaturalJump(dog, strengthMult = 1.02f)
            }
        } else {
            // Grab toy in mouth!
            toy.holderIdxA = dog.index
            toy.holderIdxB = -1
            toy.vx = 0f
            toy.vy = 0f
            toy.squeakFlash = 1f
            dog.render.holdingToy = true
            dog.render.heldToyType = toy.type
            dog.mission = DogMission.CARRY_TOY
            dog.targetX = findUnoccupiedX(w, dog.index, lastBaseUnit * 2.0f)
            dog.missionTimer = 4.5f + Random.nextFloat() * 2.5f
            // If it's a rope tug and another dog is idle/roaming, invite them to tug!
            if (toy.type == ToyType.ROPE_TUG) {
                val mateIdx = pickPlaymateIndex(dog.index)
                if (mateIdx >= 0) {
                    val m = agents[mateIdx]
                    if (m.mission == DogMission.ROAM || m.mission == DogMission.BARK_PLAY) {
                        m.toyIndex = dog.toyIndex
                        m.mission = DogMission.CHASE_TOY
                        m.missionTimer = 8f
                    }
                }
            }
        }
        val _uDt = dt
    }

    private fun updateCarryToy(dog: DogAgent, dt: Float, w: Float) {
        val toy = toys.getOrNull(dog.toyIndex)
        if (toy == null || !toy.active || toy.holderIdxA != dog.index) {
            dog.render.holdingToy = false
            assignRoamMission(dog, w, runFast = false)
            return
        }
        dog.render.holdingToy = true
        dog.render.heldToyType = toy.type
        dog.render.jawOpen = 0.28f
        if (toy.type == ToyType.SQUEAKY_PLUSH) {
            dog.render.digPhase += dt * 11f
            if (Random.nextFloat() < 0.04f) toy.squeakFlash = 1f
        }

        val dist = dog.targetX - dog.render.x
        if (abs(dist) > lastBaseUnit * 0.45f) {
            val dir = if (dist >= 0f) 1f else -1f
            steerDog(dog, dir, lastBaseUnit * 2.9f, DogAction.CARRY_TOY)
        } else {
            dog.desiredVx = 0f
            dog.render.action = DogAction.IDLE
        }

        if (dog.missionTimer <= 0f) {
            // Toss the toy back across the floor!
            toy.holderIdxA = -1
            dog.render.holdingToy = false
            dog.render.jawOpen = 0.65f
            toy.vx = dog.render.facing * lastBaseUnit * (4.2f + Random.nextFloat() * 2.2f)
            toy.vy = -lastBaseUnit * (5.2f + Random.nextFloat() * 2.0f)
            toy.idleTimer = 0f
            dog.triggerBarkBurst(2)
            assignRoamMission(dog, w, runFast = false)
        }
    }

    private fun updateTugWar(dog: DogAgent, dt: Float, w: Float) {
        val toy = toys.getOrNull(dog.toyIndex)
        if (toy == null || !toy.active || toy.type != ToyType.ROPE_TUG ||
            (toy.holderIdxA != dog.index && toy.holderIdxB != dog.index) || dog.missionTimer <= 0f
        ) {
            if (toy != null) {
                if (toy.holderIdxA == dog.index) toy.holderIdxA = -1
                if (toy.holderIdxB == dog.index) toy.holderIdxB = -1
            }
            dog.render.holdingToy = false
            assignRoamMission(dog, w, runFast = true)
            return
        }

        val otherIdx = if (toy.holderIdxA == dog.index) toy.holderIdxB else toy.holderIdxA
        val other = agents.getOrNull(otherIdx)
        if (other == null || !other.active || other.mission != DogMission.TUG_WAR) {
            toy.holderIdxA = dog.index
            toy.holderIdxB = -1
            dog.mission = DogMission.CARRY_TOY
            dog.missionTimer = 3.5f
            return
        }

        val dirToOther = if (other.render.x >= dog.render.x) 1f else -1f
        setDogFacing(dog, dirToOther, force = true)
        dog.render.action = DogAction.TUG_WAR
        dog.render.holdingToy = true
        dog.render.heldToyType = ToyType.ROPE_TUG
        dog.render.jawOpen = 0.28f
        dog.render.digPhase += dt * 9f

        // Maintain natural braced tug separation (~1.6 * baseUnit between muzzles)
        val pullOsc = sin(toy.tugPullPhase * 3.8f) * lastBaseUnit * 0.25f
        val idealDist = lastBaseUnit * 1.95f
        val dx = abs(other.render.x - dog.render.x)
        val adjust = (dx - idealDist) * 2.2f
        dog.desiredVx = dirToOther * adjust + (if (toy.holderIdxA == dog.index) pullOsc else pullOsc * 0.8f)
    }

    private fun updateToys(dt: Float, w: Float, floorY: Float) {
        val gravity = lastBaseUnit * 24f
        for (toy in toys) {
            if (!toy.active) continue
            toy.squeakFlash = max(0f, toy.squeakFlash - dt * 2.2f)
            toy.tugPullPhase += dt

            val holderA = if (toy.holderIdxA >= 0) agents.getOrNull(toy.holderIdxA)?.takeIf { it.active } else null
            val holderB = if (toy.holderIdxB >= 0) agents.getOrNull(toy.holderIdxB)?.takeIf { it.active } else null
            if (holderA == null) toy.holderIdxA = -1
            if (holderB == null) toy.holderIdxB = -1

            if (toy.type == ToyType.ROPE_TUG && holderA != null && holderB != null) {
                toy.endAx = holderA.render.mouthWorldX
                toy.endAy = holderA.render.mouthWorldY
                toy.endBx = holderB.render.mouthWorldX
                toy.endBy = holderB.render.mouthWorldY
                toy.x = (toy.endAx + toy.endBx) * 0.5f
                toy.y = (toy.endAy + toy.endBy) * 0.5f
                toy.idleTimer = 0f
                continue
            } else if (holderA != null) {
                toy.x = holderA.render.mouthWorldX
                toy.y = holderA.render.mouthWorldY
                toy.endAx = toy.x
                toy.endAy = toy.y
                toy.endBx = toy.x + holderA.render.facing * lastBaseUnit * 0.28f
                toy.endBy = floorY - lastBaseUnit * 0.08f
                toy.idleTimer = 0f
                continue
            }

            // Free floor/air physics (gravity + bounce + tilt roll)
            toy.idleTimer += dt
            val radius = lastBaseUnit * (if (toy.type == ToyType.TENNIS_BALL) 0.125f else 0.12f)
            val tiltAccel = CompanionRuntimeBus.phoneTiltX * lastBaseUnit * 5.2f
            toy.vx += tiltAccel * dt
            toy.vy += gravity * dt
            toy.x += toy.vx * dt
            toy.y += toy.vy * dt

            if (toy.y >= floorY - radius) {
                toy.y = floorY - radius
                if (abs(toy.vy) > lastBaseUnit * 1.1f) {
                    toy.vy = -toy.vy * (if (toy.type == ToyType.TENNIS_BALL) 0.66f else 0.35f)
                } else {
                    toy.vy = 0f
                }
                toy.vx *= exp(-1.8f * dt)
            }

            if (toy.x < w * 0.08f) {
                toy.x = w * 0.08f
                toy.vx = abs(toy.vx) * 0.72f
            } else if (toy.x > w * 0.92f) {
                toy.x = w * 0.92f
                toy.vx = -abs(toy.vx) * 0.72f
            }

            toy.rotationDeg = (toy.rotationDeg + (toy.vx / radius.coerceAtLeast(1f)) * 57.3f * dt) % 360f
            if (toy.type == ToyType.ROPE_TUG) {
                toy.endAx = toy.x - lastBaseUnit * 0.38f
                toy.endAy = toy.y
                toy.endBx = toy.x + lastBaseUnit * 0.38f
                toy.endBy = toy.y
            }

            if (toy.idleTimer > 26f) {
                toy.active = false
            }
        }
    }

    private fun spawnToy(x: Float, y: Float, type: ToyType): Int {
        for (i in toys.indices) {
            if (!toys[i].active) {
                val t = toys[i]
                t.active = true
                t.type = type
                t.x = x
                t.y = y
                t.vx = (if (Random.nextBoolean()) 1f else -1f) * lastBaseUnit * 3.0f
                t.vy = -lastBaseUnit * 3.8f
                t.rotationDeg = 0f
                t.holderIdxA = -1
                t.holderIdxB = -1
                t.squeakFlash = 0f
                t.tugPullPhase = 0f
                t.idleTimer = 0f
                return i
            }
        }
        return -1
    }

    private fun findAvailableToy(selfIdx: Int): Int {
        for (i in toys.indices) {
            val t = toys[i]
            if (!t.active) continue
            if (t.type == ToyType.ROPE_TUG && t.holderIdxB < 0 && t.holderIdxA != selfIdx) return i
            if (t.holderIdxA < 0 && t.holderIdxB < 0) return i
        }
        return -1
    }

    private fun assignToyMission(dog: DogAgent, toyIdx: Int) {
        dog.toyIndex = toyIdx
        dog.mission = DogMission.CHASE_TOY
        dog.missionTimer = 6.5f + Random.nextFloat() * 2.5f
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
