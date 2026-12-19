package com.screencompanions.app.characters.dogpack

import android.graphics.Canvas
import android.graphics.RectF
import com.screencompanions.app.engine.ActorSnapshot
import com.screencompanions.app.engine.CharacterManifest
import com.screencompanions.app.engine.CharacterPack
import com.screencompanions.app.engine.CharacterVisualController
import com.screencompanions.app.model.PlatformLedge
import com.screencompanions.app.model.ScreenMetrics
import com.screencompanions.app.model.StageCommand
import com.screencompanions.app.model.VisibilityState
import com.screencompanions.app.state.CompanionRuntimeBus
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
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
    SIT_REST,
    LIE_REST,
    SNIFF_EXPLORE,
    ICON_PERCH,
    GREET_SNIFF,
    PLAY_WRESTLE,
    WATCH_DIG,
    FETCH_BED_EXIT,
    DRAG_BED_IN,
    BED_SETTLE,
    SLEEP_ON_BED,
    DIG_HOLE,
    CHEW_BONE,
    MARK_SPOT,
    BARK_PLAY,
    CHASE_TOY,
    PICKUP_TOY,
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
    var phaseTimer: Float = 0f
    var subStep: Int = 0

    var targetX: Float = 0f
    var targetY: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var desiredVx: Float = 0f
    var onGround: Boolean = true

    var mateIndex: Int = -1
    var holeIndex: Int = -1
    var toyIndex: Int = -1
    var markSlot: Int = 0
    var entrySide: Float = -1f
    var clodCooldown: Float = 0f
    var actionLockTimer: Float = 0f

    // Natural blinking & glancing timers
    var nextBlinkIn: Float = 2.0f + index * 0.6f
    var blinkTimer: Float = 0f
    var doubleBlinkQueued: Boolean = false
    var glanceTimer: Float = 0f

    // Bark burst driver
    var barkRemaining: Int = 0
    var barkSubClock: Float = 0f

    // Jump & ledge perch state
    var jumpCooldown: Float = 0f
    var jumpPrepTimer: Float = 0f
    var pendingJumpVy: Float = 0f
    var pendingJumpVx: Float = 0f
    var jumpTargetY: Float = 0f
    var perchLedgeX: Float = 0f
    var perchLedgeY: Float = 0f
    var perchLedgeId: String = ""

    // Depth lane passing
    var targetDepthLayer: Float = 0f

    // Bed settling
    var bedTurnsRemaining: Int = 0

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
    private var rosterTimer = 24f
    private var allPackShowcaseTimer = 0f
    private var bedCooldown = 8f
    private var toySpawnCooldown = 4f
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
        for (h in holes) h.active = false
        for (c in clods) c.active = false
        for (p in peeMarks) p.active = false
        for (t in toys) {
            t.active = false
            t.holderIdxA = -1
            t.holderIdxB = -1
        }
        for (a in agents) {
            a.active = false
            a.render.holdingToy = false
            a.render.hasBoneInMouth = false
            a.render.inBed = false
            a.render.bedPulling = false
            a.render.onIconLedge = false
            a.render.barkPulse = 0f
            a.render.jumpAnticipation = 0f
            a.render.jumpVyNorm = 0f
            a.render.glanceTurnSlot = 0
            a.barkRemaining = 0
            a.jumpPrepTimer = 0f
            a.jumpCooldown = 0f
            a.glanceTimer = 0f
        }
        allPackShowcaseTimer = 0f
    }

    override fun handleCustomCommand(
        command: StageCommand,
        metrics: ScreenMetrics,
        scale: Float
    ): Boolean {
        if (command !is StageCommand.TriggerDogPackAll) return false
        summonDogPairShowcase(metrics)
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
        lastBaseUnit = (39f * d * scale).coerceIn(24f * d, 109f * d)

        if (!initialized) {
            initializePack(w, floorY)
            initialized = true
        }

        val clampedDt = dt.coerceIn(0f, 0.05f)
        if (allPackShowcaseTimer > 0f) allPackShowcaseTimer = max(0f, allPackShowcaseTimer - clampedDt)
        if (bedCooldown > 0f) bedCooldown = max(0f, bedCooldown - clampedDt)
        if (toySpawnCooldown > 0f) toySpawnCooldown = max(0f, toySpawnCooldown - clampedDt)

        managePackRoster(clampedDt, w, floorY)
        updateProps(clampedDt, w, floorY)

        for (i in agents.indices) {
            val dog = agents[i]
            if (!dog.active) continue
            updateDog(dog, clampedDt, w, floorY)
        }
        applyPackDepthAndComfort(clampedDt, w)
    }

    override fun draw(canvas: Canvas, snapshot: ActorSnapshot, scale: Float, density: Float) {
        val unit = lastBaseUnit

        // 1. Ground props behind bed & dogs: pee marks & dug holes
        for (i in peeMarks.indices) renderer.drawPeeMark(canvas, peeMarks[i], unit)
        for (i in holes.indices) renderer.drawDirtHole(canvas, holes[i], clods, unit)

        // 2. Plush bed back cushion layer
        renderer.drawDogBedBack(canvas, bed, unit)

        // 3. Sleeping dogs nestled cleanly INSIDE the bed (sandwiched behind front bolster lip)
        for (i in agents.indices) {
            val dog = agents[i]
            if (dog.active && dog.render.inBed) {
                renderer.drawDog(canvas, dog.render, unit)
            }
        }

        // 4. Front quilted bolster rim ON TOP OF sleeping dogs
        renderer.drawDogBedFrontRim(canvas, bed, unit)

        // 5. Free floor/air toys (bouncing tennis ball, lying squeaky plush, resting braided rope)
        for (i in toys.indices) {
            val t = toys[i]
            if (t.active && t.holderIdxA < 0 && t.holderIdxB < 0) {
                renderer.drawToy(canvas, t, unit)
            }
        }

        // 6. Active foreground dogs sorted back-to-front by subtle depth lane offset
        drawForegroundDogsSorted(canvas, unit)

        // 7. Stretched 2-dog braided rope tug spanning tightly between BOTH dogs' open jaws!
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

    // ---- ROSTER & SPAWNING ----

    private fun initializePack(w: Float, floorY: Float) {
        val initialCount = 2
        val startOffset = Random.nextInt(agents.size)
        for (k in 0 until initialCount) {
            val idx = (startOffset + k * 2) % agents.size
            val side = if (k == 0) -1f else 1f
            spawnDogAtEdge(agents[idx], w, floorY, side = side)
            // Start first dog strolling calmly into screen, second one sniffing or sitting soon
            agents[idx].targetX = if (side < 0f) w * (0.26f + Random.nextFloat() * 0.18f) else w * (0.56f + Random.nextFloat() * 0.18f)
        }
        rosterTimer = 28f + Random.nextFloat() * 14f
    }

    private fun summonDogPairShowcase(metrics: ScreenMetrics) {
        val w = metrics.widthPx.toFloat().coerceAtLeast(360f)
        val h = metrics.heightPx.toFloat().coerceAtLeast(700f)
        val floorY = metrics.floorY.toFloat().coerceAtLeast(metrics.heightPx * 0.72f)
        lastScreenW = w
        lastScreenH = h
        lastFloorY = floorY
        lastDensity = metrics.density.coerceAtLeast(1f)
        initialized = true
        allPackShowcaseTimer = 28f

        for (a in agents) {
            a.active = false
            a.render.inBed = false
            a.render.bedPulling = false
            a.render.holdingToy = false
            a.render.hasBoneInMouth = false
            a.render.onIconLedge = false
        }
        for (t in toys) {
            t.active = false
            t.holderIdxA = -1
            t.holderIdxB = -1
        }

        val idxA = (summonPairOffset * 2) % agents.size
        val idxB = (idxA + 1) % agents.size
        summonPairOffset = (summonPairOffset + 1) % 3

        val dogA = agents[idxA]
        val dogB = agents[idxB]
        spawnDogAtEdge(dogA, w, floorY, side = -1f)
        spawnDogAtEdge(dogB, w, floorY, side = 1f)

        val toyChoice = ToyType.values()[nextToyCycle % 3]
        nextToyCycle = (nextToyCycle + 1) % 3
        val toySlot = spawnToy(w * 0.50f, floorY - lastBaseUnit * 0.7f, toyChoice)
        if (toySlot >= 0) {
            assignToyMission(dogA, toySlot)
        } else {
            assignSniffExploreMission(dogA, w)
        }

        if (!bed.active && Random.nextFloat() < 0.45f) {
            assignFetchBedMission(dogB, w, h, floorY)
        } else if (toySlot >= 0 && toyChoice == ToyType.ROPE_TUG) {
            assignToyMission(dogB, toySlot)
        } else {
            assignSitRestMission(dogB, w)
        }
    }

    private fun spawnDogAtEdge(dog: DogAgent, w: Float, floorY: Float, side: Float) {
        val margin = lastBaseUnit * 2.1f
        dog.active = true
        dog.entrySide = side
        dog.render.x = if (side < 0f) -margin else w + margin
        dog.render.y = floorY
        dog.render.groundY = floorY
        dog.render.facing = -side
        dog.render.turnStartFacing = -side
        dog.render.turnProgress = 1f
        dog.render.glanceTurnSlot = 0
        dog.render.strideDistPx = 0f
        dog.render.walkFrameIdx = 0
        dog.render.runFrameIdx = 0

        val initDepth = if (dog.index % 2 == 0) 0.48f else -0.48f
        dog.targetDepthLayer = initDepth
        dog.render.depthLayer = initDepth
        dog.render.laneOffsetY = initDepth * (lastBaseUnit * 0.075f)

        dog.render.inBed = false
        dog.render.bedPulling = false
        dog.render.bedSettlePhase = 1f
        dog.render.onIconLedge = false
        dog.render.holdingToy = false
        dog.render.hasBoneInMouth = false
        dog.render.smoothVx = 0f
        dog.render.action = DogAction.WALK
        dog.render.barkPulse = 0f
        dog.render.jumpAnticipation = 0f
        dog.render.jumpVyNorm = 0f
        dog.render.bodyPitchDeg = 0f
        dog.render.landSquash = 0f
        dog.render.peeStreamProgress = 0f

        dog.desiredVx = 0f
        dog.vx = 0f
        dog.vy = 0f
        dog.onGround = true
        dog.barkRemaining = 0
        dog.jumpCooldown = 2.0f
        dog.jumpPrepTimer = 0f
        dog.glanceTimer = 0f
        dog.actionLockTimer = 0.35f
        dog.subStep = 0
        dog.phaseTimer = 0f
        dog.targetX = findCalmTargetX(w, dog.index, dog.render.x, minStepPx = w * 0.25f)
        dog.mission = DogMission.ROAM
        dog.missionTimer = 8f + Random.nextFloat() * 4f
    }

    private fun managePackRoster(dt: Float, w: Float, floorY: Float) {
        rosterTimer -= dt
        if (rosterTimer > 0f) return
        rosterTimer = 26f + Random.nextFloat() * 16f
        if (allPackShowcaseTimer > 0f) return

        var activeCount = 0
        for (a in agents) if (a.active) activeCount++

        if (activeCount < MAX_CONCURRENT_DOGS) {
            val offIdx = pickRandomOffscreenIndex()
            if (offIdx >= 0) {
                spawnDogAtEdge(agents[offIdx], w, floorY, side = if (Random.nextBoolean()) -1f else 1f)
            }
        } else if (Random.nextFloat() < 0.45f) {
            // Calmly swap one breed every ~30-45s so all 6 breeds visit naturally without frantic churning
            val start = Random.nextInt(agents.size)
            for (k in agents.indices) {
                val d = agents[(start + k) % agents.size]
                if (d.active && d.onGround && !d.render.inBed && !d.render.onIconLedge &&
                    (d.mission == DogMission.ROAM || d.mission == DogMission.SIT_REST || d.mission == DogMission.LIE_REST)
                ) {
                    d.mission = DogMission.LEAVE_SCREEN
                    val exitLeft = d.render.x < w * 0.5f
                    d.targetX = if (exitLeft) -lastBaseUnit * 2.8f else w + lastBaseUnit * 2.8f
                    d.missionTimer = 14f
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

    // ---- ENERGY & NATURAL SPEED CALIBRATION ----

    private fun energyFactor(): Float = CompanionRuntimeBus.activityEnergy.value.coerceIn(0.5f, 1.8f)

    private fun calmWalkSpeed(breed: DogBreed): Float {
        val e = energyFactor()
        val eMult = 0.78f + 0.22f * e
        val strideMult = 0.92f + 0.12f * breed.targetWithersU
        return lastBaseUnit * 0.96f * eMult * strideMult
    }

    private fun naturalRunSpeed(breed: DogBreed): Float {
        val e = energyFactor()
        val eMult = 0.80f + 0.20f * e
        val strideMult = 0.90f + 0.14f * breed.athleticism
        return lastBaseUnit * 2.08f * eMult * strideMult
    }

    // ---- ZERO-MOONWALK, ZERO-SLIDE TURNING & STEERING ----

    private fun startSolidTurn(dog: DogAgent, newFacing: Float) {
        val targetDir = if (newFacing >= 0f) 1f else -1f
        if (targetDir == dog.render.facing) return
        if (dog.render.turnProgress < 0.999f) return // Never interrupt a clean 15-frame turnaround mid-way!
        dog.render.turnStartFacing = dog.render.facing
        dog.render.facing = targetDir
        dog.render.turnProgress = 0f
        dog.render.glanceTurnSlot = 0
    }

    /**
     * Natural canine steering:
     * - If currently executing a 15-frame solid turnaround: pause cleanly in place (ZERO sliding!)
     * - If facing the wrong way: brake to a gentle stop, THEN initiate crisp 0.42s 15-frame solid turn (ZERO moonwalking!)
     * - If facing the target direction: accelerate smoothly and S-curve decelerate into arrival!
     */
    private fun steerDogSmooth(
        dog: DogAgent,
        targetX: Float,
        maxSpeed: Float,
        moveAction: DogAction
    ) {
        val dist = targetX - dog.render.x
        val absDist = abs(dist)
        val dir = if (dist >= 0f) 1f else -1f

        // 1. Mid-turn pause: hold completely grounded while 15 solid opaque frames rotate smoothly!
        if (dog.render.turnProgress < 0.999f) {
            dog.desiredVx = 0f
            dog.render.action = DogAction.IDLE
            return
        }

        // 2. Need to turn around? Brake cleanly FIRST, then initiate 15-frame solid turn IN PLACE!
        if (dir != dog.render.facing) {
            dog.desiredVx = 0f
            if (abs(dog.render.smoothVx) < lastBaseUnit * 0.24f) {
                startSolidTurn(dog, dir)
                dog.render.action = DogAction.IDLE
            } else {
                dog.render.action = DogAction.WALK
            }
            return
        }

        // 3. Smooth arrival S-curve deceleration (slows down smoothly instead of snapping to zero!)
        val decelZone = lastBaseUnit * 0.85f
        val speedScale = if (absDist < decelZone) {
            (0.32f + 0.68f * (absDist / decelZone)).coerceIn(0.32f, 1f)
        } else 1f
        val chosenSpeed = maxSpeed * speedScale
        dog.desiredVx = dir * chosenSpeed

        // Step down from RUN to WALK gracefully during final deceleration!
        val actualAction = if (moveAction == DogAction.RUN && chosenSpeed < calmWalkSpeed(dog.breed) * 1.38f) {
            DogAction.WALK
        } else {
            moveAction
        }
        dog.render.action = if (!dog.onGround) DogAction.JUMP else actualAction
    }

    private fun requestJumpToHeight(dog: DogAgent, targetY: Float, horizVx: Float = 0f) {
        if (!dog.onGround || dog.jumpPrepTimer > 0f) return
        val grav = lastBaseUnit * 32f
        val risePx = max(lastBaseUnit * 0.36f, (dog.render.y - targetY) + lastBaseUnit * 0.42f)
        val launchVy = -sqrt(2f * grav * risePx)
        dog.pendingJumpVy = launchVy
        dog.pendingJumpVx = horizVx
        dog.jumpTargetY = targetY
        dog.jumpPrepTimer = 0.14f
        dog.jumpCooldown = 2.4f
    }

    private fun requestPlayHop(dog: DogAgent, strength: Float = 0.85f) {
        if (!dog.onGround || dog.jumpCooldown > 0f || dog.jumpPrepTimer > 0f) return
        val peakY = dog.render.y - lastBaseUnit * (0.34f * strength * dog.breed.athleticism)
        requestJumpToHeight(dog, peakY, horizVx = dog.render.smoothVx * 0.7f)
    }

    // ---- CORE DOG TICK ----

    private fun updateDog(dog: DogAgent, dt: Float, w: Float, floorY: Float) {
        val prevX = dog.render.x
        dog.render.breathPhase += dt * 2.9f
        dog.jumpCooldown = max(0f, dog.jumpCooldown - dt)
        dog.actionLockTimer = max(0f, dog.actionLockTimer - dt)
        dog.glanceTimer = max(0f, dog.glanceTimer - dt)
        if (dog.glanceTimer <= 0f) dog.render.glanceTurnSlot = 0

        // Natural organic blinking (with occasional double-blink)
        updateBlink(dog, dt)

        // Advance 15-frame solid turnaround (0.42s crisp, zero fade!)
        if (dog.render.turnProgress < 1f) {
            dog.render.turnProgress = min(1f, dog.render.turnProgress + dt / TURN_DURATION_SEC)
        }

        // Pre-jump 0.14s coil anticipation -> parabolic takeoff!
        if (dog.jumpPrepTimer > 0f) {
            dog.jumpPrepTimer = max(0f, dog.jumpPrepTimer - dt)
            val prepU = 1f - (dog.jumpPrepTimer / 0.14f).coerceIn(0f, 1f)
            dog.render.jumpAnticipation = sin(prepU * PI.toFloat())
            dog.render.action = DogAction.JUMP
            dog.desiredVx = 0f
            if (dog.jumpPrepTimer <= 0f && dog.onGround) {
                dog.onGround = false
                dog.render.onIconLedge = false
                dog.vy = dog.pendingJumpVy
                dog.render.smoothVx = dog.pendingJumpVx
                dog.desiredVx = dog.pendingJumpVx
                dog.render.jumpAnticipation = 0f
                dog.render.action = DogAction.JUMP
            }
        } else {
            dog.render.jumpAnticipation *= exp(-18f * dt)
        }

        // Ground plane tracking (floor vs home-screen app icon ledge vs elevated bed)
        val inBedPlane = (dog.mission == DogMission.DRAG_BED_IN ||
            dog.mission == DogMission.BED_SETTLE ||
            (dog.mission == DogMission.SLEEP_ON_BED && dog.render.inBed)) && bed.active
        if (inBedPlane) {
            dog.render.groundY = bed.y
        } else if (dog.render.onIconLedge) {
            dog.render.groundY = dog.perchLedgeY
        } else {
            dog.render.groundY = floorY
        }

        // Jump ballistic physics (supports clean upward hops onto icons/bed AND clean hops back down!)
        if (!dog.onGround) {
            val grav = lastBaseUnit * 32f
            val prevY = dog.render.y
            dog.vy += grav * dt
            dog.render.y += dog.vy * dt
            val normVy = (dog.vy / (lastBaseUnit * 6.0f).coerceAtLeast(1f)).coerceIn(-1f, 1f)
            dog.render.jumpVyNorm = normVy
            dog.render.bodyPitchDeg = (normVy * 10.5f).coerceIn(-11f, 10f)

            // Landing check against target elevated platform (icon ledge or dog bed) when descending
            val landedOnLedge = dog.vy > 0f && dog.mission == DogMission.ICON_PERCH &&
                dog.subStep == 1 && prevY <= dog.perchLedgeY + 6f && dog.render.y >= dog.perchLedgeY
            val landedOnBed = dog.vy > 0f && dog.mission == DogMission.SLEEP_ON_BED &&
                bed.active && prevY <= bed.y + 8f && dog.render.y >= bed.y

            when {
                landedOnLedge -> {
                    dog.render.y = dog.perchLedgeY
                    dog.render.groundY = dog.perchLedgeY
                    dog.render.onIconLedge = true
                    dog.vy = 0f
                    dog.onGround = true
                    dog.render.jumpVyNorm = 0f
                    dog.render.bodyPitchDeg = 0f
                    dog.render.landSquash = 1f
                    dog.subStep = 2 // Perched on icon!
                    dog.missionTimer = 5.0f + Random.nextFloat() * 4.5f
                    dog.render.action = DogAction.SIT
                }
                landedOnBed -> {
                    dog.render.y = bed.y
                    dog.render.groundY = bed.y
                    dog.vy = 0f
                    dog.onGround = true
                    dog.render.jumpVyNorm = 0f
                    dog.render.bodyPitchDeg = 0f
                    dog.render.landSquash = 0.85f
                    beginBedSettle(dog)
                }
                dog.render.y >= floorY -> {
                    dog.render.y = floorY
                    dog.render.groundY = floorY
                    dog.render.onIconLedge = false
                    dog.vy = 0f
                    dog.onGround = true
                    dog.render.jumpVyNorm = 0f
                    dog.render.bodyPitchDeg = 0f
                    dog.render.landSquash = 1f
                }
            }
        } else if (!inBedPlane && !dog.render.onIconLedge) {
            dog.render.y = floorY
            dog.render.jumpVyNorm = 0f
            dog.render.bodyPitchDeg = 0f
        }

        dog.desiredVx = 0f
        dog.missionTimer -= dt
        if (dog.mission != DogMission.BED_SETTLE && dog.mission != DogMission.SLEEP_ON_BED) {
            dog.render.inBed = false
        }
        if (dog.mission != DogMission.DRAG_BED_IN) {
            dog.render.bedPulling = false
        }
        if (dog.mission != DogMission.CARRY_TOY && dog.mission != DogMission.TUG_WAR) {
            dog.render.holdingToy = false
        }
        if (dog.mission != DogMission.MARK_SPOT) {
            dog.render.peeStreamProgress = 0f
        }

        // Execute mission state machine (skip while mid-air jumping unless mission handles flight)
        if (dog.jumpPrepTimer <= 0f) {
            when (dog.mission) {
                DogMission.ROAM -> updateRoam(dog, w, floorY)
                DogMission.SIT_REST -> updateSitRest(dog, dt, w, floorY)
                DogMission.LIE_REST -> updateLieRest(dog, w, floorY)
                DogMission.SNIFF_EXPLORE -> updateSniffExplore(dog, dt, w, floorY)
                DogMission.ICON_PERCH -> updateIconPerch(dog, dt, w, floorY)
                DogMission.GREET_SNIFF -> updateGreetSniff(dog, w, floorY)
                DogMission.PLAY_WRESTLE -> updatePlayWrestle(dog, dt, w, floorY)
                DogMission.WATCH_DIG -> updateWatchDig(dog, w, floorY)
                DogMission.FETCH_BED_EXIT -> updateFetchBedExit(dog, w)
                DogMission.DRAG_BED_IN -> updateDragBedIn(dog, dt)
                DogMission.BED_SETTLE -> updateBedSettle(dog, dt)
                DogMission.SLEEP_ON_BED -> updateSleepOnBed(dog, dt, w)
                DogMission.DIG_HOLE -> updateDigHole(dog, dt, w, floorY)
                DogMission.CHEW_BONE -> updateChewBone(dog, dt, w, floorY)
                DogMission.MARK_SPOT -> updateMarkSpot(dog, dt, w, floorY)
                DogMission.BARK_PLAY -> updateBarkPlay(dog, w, floorY)
                DogMission.CHASE_TOY -> updateChaseToy(dog, w, floorY)
                DogMission.PICKUP_TOY -> updatePickupToy(dog, dt, w)
                DogMission.CARRY_TOY -> updateCarryToy(dog, dt, w, floorY)
                DogMission.TUG_WAR -> updateTugWar(dog, dt, w, floorY)
                DogMission.LEAVE_SCREEN -> updateLeaveScreen(dog, w)
            }
        }

        // Smooth velocity integration (airborne flight preserves ballistic horizontal arc!)
        val vxAlpha = (1f - exp(-9.5f * dt)).coerceIn(0f, 1f)
        if (dog.onGround) {
            dog.render.smoothVx += (dog.desiredVx - dog.render.smoothVx) * vxAlpha
        } else {
            dog.render.smoothVx += (dog.pendingJumpVx - dog.render.smoothVx) * (1f - exp(-3f * dt))
        }
        if (dog.mission != DogMission.DRAG_BED_IN) {
            dog.render.x += dog.render.smoothVx * dt
            // Keep on-screen dogs cleanly inside margins without teleporting dogs walking in from offscreen!
            val allowOffscreen = dog.mission == DogMission.FETCH_BED_EXIT ||
                dog.mission == DogMission.LEAVE_SCREEN
            if (!allowOffscreen) {
                val pad = renderer.getBreedBodyWidthPx(dog.breed, lastBaseUnit) * 0.40f
                val maxX = max(pad + 10f, w - pad)
                if (prevX >= pad && dog.render.x < pad) dog.render.x = pad
                if (prevX <= maxX && dog.render.x > maxX) dog.render.x = maxX
            }
        }

        // DISPLACEMENT-LOCKED 8-FRAME STRIDE PROGRESSION (ZERO ICE-SKATING!)
        val stepDx = abs(dog.render.x - prevX)
        if (dog.onGround && stepDx > 0.01f) {
            dog.render.strideDistPx += stepDx
            val walkCycle = renderer.getStrideCycleDistancePx(dog.breed, lastBaseUnit, isRunning = false).coerceAtLeast(1f)
            val runCycle = renderer.getStrideCycleDistancePx(dog.breed, lastBaseUnit, isRunning = true).coerceAtLeast(1f)
            dog.render.walkFrameIdx = (((dog.render.strideDistPx / walkCycle) % 1f) * 8f).toInt().coerceIn(0, 7)
            dog.render.runFrameIdx = (((dog.render.strideDistPx / runCycle) % 1f) * 8f).toInt().coerceIn(0, 7)
        }

        // Smooth 3D depth-lane passing interpolation
        val depthAlpha = (1f - exp(-5.5f * dt)).coerceIn(0f, 1f)
        dog.render.depthLayer += (dog.targetDepthLayer - dog.render.depthLayer) * depthAlpha
        dog.render.laneOffsetY = if (dog.render.onIconLedge) 0f else dog.render.depthLayer * (lastBaseUnit * 0.075f)
        dog.render.landSquash *= exp(-11f * dt)

        // Bark burst driver
        updateBarkClock(dog, dt)

        // Sync world mouth coordinates for toys & tug rope
        renderer.computeMouthWorldPosition(dog.render, lastBaseUnit)
    }

    private fun updateBlink(dog: DogAgent, dt: Float) {
        dog.nextBlinkIn -= dt
        if (dog.nextBlinkIn <= 0f) {
            dog.blinkTimer = 0.17f
            if (dog.doubleBlinkQueued) {
                dog.doubleBlinkQueued = false
                dog.nextBlinkIn = 2.8f + Random.nextFloat() * 3.5f
            } else if (Random.nextFloat() < 0.22f) {
                dog.doubleBlinkQueued = true
                dog.nextBlinkIn = 0.34f
            } else {
                dog.nextBlinkIn = 2.5f + Random.nextFloat() * 3.8f
            }
        }
        var blinkVal = if (dog.blinkTimer > 0f) {
            dog.blinkTimer = max(0f, dog.blinkTimer - dt)
            val p = 1f - (dog.blinkTimer / 0.17f).coerceIn(0f, 1f)
            if (p < 0.35f) sin((p / 0.35f) * 1.5707964f) else sin(((1f - p) / 0.65f) * 1.5707964f)
        } else 0f
        if (dog.mission == DogMission.BED_SETTLE && dog.render.inBed) {
            blinkVal = max(blinkVal, 0.45f)
        }
        dog.render.blinkAmount = blinkVal.coerceIn(0f, 1f)
    }

    private fun updateBarkClock(dog: DogAgent, dt: Float) {
        if (dog.barkRemaining > 0) {
            dog.barkSubClock += dt
            val cycleDur = 0.36f
            if (dog.barkSubClock >= cycleDur) {
                dog.barkSubClock -= cycleDur
                dog.barkRemaining--
            }
            if (dog.barkRemaining > 0) {
                val p = (dog.barkSubClock / cycleDur).coerceIn(0f, 1f)
                dog.render.barkPulse = if (p in 0.16f..0.64f) sin(((p - 0.16f) / 0.48f) * PI.toFloat()) else 0f
            } else {
                dog.render.barkPulse = 0f
            }
        } else {
            dog.render.barkPulse *= exp(-14f * dt)
        }
    }

    // ---- NATURAL CANINE MISSION BEHAVIORS ----

    private fun updateRoam(dog: DogAgent, w: Float, floorY: Float) {
        val dist = dog.targetX - dog.render.x
        val walkSpd = calmWalkSpeed(dog.breed)
        val runSpd = naturalRunSpeed(dog.breed)
        val wantRun = abs(dist) > w * 0.54f && energyFactor() >= 1.10f && Random.nextFloat() < 0.02f
        val stopDist = lastBaseUnit * 0.36f

        if (dog.subStep == 0) {
            if (abs(dist) > stopDist) {
                steerDogSmooth(dog, dog.targetX, if (wantRun) runSpd else walkSpd, if (wantRun) DogAction.RUN else DogAction.WALK)
            } else {
                // Arrived cleanly -> settle naturally into calm pause or rest (NEVER instant ping-pong turnaround!)
                dog.subStep = 1
                dog.desiredVx = 0f
                dog.render.action = DogAction.IDLE
                dog.missionTimer = 1.6f + Random.nextFloat() * 2.2f
                if (Random.nextFloat() < 0.42f) {
                    dog.render.glanceTurnSlot = if (Random.nextBoolean()) 4 else 6
                    dog.glanceTimer = 1.5f + Random.nextFloat() * 1.4f
                }
            }
        } else {
            dog.desiredVx = 0f
            dog.render.action = DogAction.IDLE
            if (dog.missionTimer <= 0f) {
                pickNextMission(dog, w, floorY)
            }
        }
        if (dog.missionTimer < -6f) {
            pickNextMission(dog, w, floorY)
        }
    }

    private fun updateSitRest(dog: DogAgent, dt: Float, w: Float, floorY: Float) {
        if (dog.subStep == 0) {
            val dist = dog.targetX - dog.render.x
            if (abs(dist) > lastBaseUnit * 0.36f) {
                steerDogSmooth(dog, dog.targetX, calmWalkSpeed(dog.breed), DogAction.WALK)
                return
            }
            dog.subStep = 1
            dog.missionTimer = (5.0f + Random.nextFloat() * 4.5f) / energyFactor().coerceIn(0.65f, 1.35f)
        }
        dog.desiredVx = 0f
        dog.render.action = DogAction.SIT
        if (dog.missionTimer <= 0f) {
            pickNextMission(dog, w, floorY)
        }
        val _dt = dt
    }

    private fun updateLieRest(dog: DogAgent, w: Float, floorY: Float) {
        if (dog.subStep == 0) {
            val dist = dog.targetX - dog.render.x
            if (abs(dist) > lastBaseUnit * 0.36f) {
                steerDogSmooth(dog, dog.targetX, calmWalkSpeed(dog.breed), DogAction.WALK)
                return
            }
            dog.subStep = 1
            dog.missionTimer = (6.5f + Random.nextFloat() * 5.5f) / energyFactor().coerceIn(0.65f, 1.35f)
        }
        dog.desiredVx = 0f
        dog.render.action = DogAction.LIE_DOWN
        if (dog.missionTimer <= 0f) {
            pickNextMission(dog, w, floorY)
        }
    }

    private fun updateSniffExplore(dog: DogAgent, dt: Float, w: Float, floorY: Float) {
        when (dog.subStep) {
            0 -> {
                val dist = dog.targetX - dog.render.x
                if (abs(dist) > lastBaseUnit * 0.34f) {
                    steerDogSmooth(dog, dog.targetX, calmWalkSpeed(dog.breed) * 0.84f, DogAction.WALK)
                } else {
                    dog.subStep = 1
                    dog.phaseTimer = 2.0f + Random.nextFloat() * 1.6f
                }
            }
            1 -> {
                dog.desiredVx = 0f
                dog.render.action = DogAction.SNIFF
                dog.phaseTimer -= dt
                if (dog.phaseTimer <= 0f) {
                    // Optionally take a few short curious steps to sniff a second nearby spot!
                    if (Random.nextFloat() < 0.55f) {
                        val stepDir = dog.render.facing
                        val pad = lastBaseUnit * 1.1f
                        dog.targetX = (dog.render.x + stepDir * lastBaseUnit * (1.2f + Random.nextFloat() * 0.9f))
                            .coerceIn(pad, max(pad + 10f, w - pad))
                        dog.subStep = 2
                    } else {
                        pickNextMission(dog, w, floorY)
                    }
                }
            }
            2 -> {
                val dist = dog.targetX - dog.render.x
                if (abs(dist) > lastBaseUnit * 0.34f) {
                    steerDogSmooth(dog, dog.targetX, calmWalkSpeed(dog.breed) * 0.78f, DogAction.WALK)
                } else {
                    dog.subStep = 3
                    dog.phaseTimer = 1.8f + Random.nextFloat() * 1.4f
                }
            }
            else -> {
                dog.desiredVx = 0f
                dog.render.action = DogAction.SNIFF
                dog.phaseTimer -= dt
                if (dog.phaseTimer <= 0f || dog.missionTimer <= 0f) {
                    pickNextMission(dog, w, floorY)
                }
            }
        }
    }

    /**
     * Home-Screen App Icon Perching!
     * Lets dogs jump naturally up onto detected home-screen app icons, sit/watch the screen
     * for 5–9 seconds, and leap gracefully back down to the floor!
     */
    private fun updateIconPerch(dog: DogAgent, dt: Float, w: Float, floorY: Float) {
        when (dog.subStep) {
            0 -> {
                // Walk to launch point slightly beside the target icon
                val launchX = dog.targetX
                val dist = launchX - dog.render.x
                if (abs(dist) > lastBaseUnit * 0.34f) {
                    steerDogSmooth(dog, launchX, calmWalkSpeed(dog.breed) * 1.05f, DogAction.WALK)
                    return
                }
                // Face toward icon center before launching!
                val dirToIcon = if (dog.perchLedgeX >= dog.render.x) 1f else -1f
                if (dog.render.facing != dirToIcon || dog.render.turnProgress < 0.999f) {
                    dog.desiredVx = 0f
                    startSolidTurn(dog, dirToIcon)
                    dog.render.action = DogAction.IDLE
                    return
                }
                // Compute ballistic horizontal velocity so dog lands squarely on icon center!
                val grav = lastBaseUnit * 32f
                val risePx = max(lastBaseUnit * 0.45f, (floorY - dog.perchLedgeY) + lastBaseUnit * 0.45f)
                val tUp = sqrt(2f * risePx / grav)
                val dropFromApex = max(lastBaseUnit * 0.15f, risePx - (floorY - dog.perchLedgeY))
                val tDown = sqrt(2f * dropFromApex / grav)
                val flightTime = (tUp + tDown).coerceAtLeast(0.32f)
                val neededVx = ((dog.perchLedgeX - dog.render.x) / flightTime)
                    .coerceIn(-lastBaseUnit * 3.8f, lastBaseUnit * 3.8f)

                dog.subStep = 1
                requestJumpToHeight(dog, dog.perchLedgeY, horizVx = neededVx)
            }
            1 -> {
                // Mid-air arc up to the app icon (landing transition handled cleanly in updateDog!)
                if (dog.onGround && !dog.render.onIconLedge && dog.jumpPrepTimer <= 0f) {
                    // Missed ledge or fell back to floor cleanly
                    pickNextMission(dog, w, floorY)
                }
            }
            2 -> {
                // Comfortably perched on top of the app icon!
                dog.desiredVx = 0f
                dog.render.y = dog.perchLedgeY
                dog.render.groundY = dog.perchLedgeY
                dog.render.onIconLedge = true
                if (dog.glanceTimer > 0f && dog.render.glanceTurnSlot > 0) {
                    dog.render.action = DogAction.IDLE
                } else {
                    dog.render.action = DogAction.SIT
                    if (Random.nextFloat() < dt * 0.25f) {
                        dog.render.glanceTurnSlot = 7 // Curious dead-front look down at user!
                        dog.glanceTimer = 2.0f + Random.nextFloat() * 1.4f
                    }
                }
                val leftHome = CompanionRuntimeBus.visibilityState.value != VisibilityState.ACTIVE_HOME
                if (dog.missionTimer <= 0f || leftHome) {
                    // Leap cleanly back down to the floor!
                    val downDir = if (dog.render.x < w * 0.5f) 1f else -1f
                    if (dog.render.facing != downDir || dog.render.turnProgress < 0.999f) {
                        startSolidTurn(dog, downDir)
                        return
                    }
                    dog.subStep = 3
                    dog.render.glanceTurnSlot = 0
                    dog.render.onIconLedge = false
                    requestJumpToHeight(dog, dog.perchLedgeY - lastBaseUnit * 0.18f, horizVx = downDir * lastBaseUnit * 1.55f)
                }
            }
            else -> {
                // Descending back to floor
                if (dog.onGround && dog.jumpPrepTimer <= 0f) {
                    dog.render.onIconLedge = false
                    assignSitRestMission(dog, w, stayInPlace = true)
                }
            }
        }
    }

    private fun updateGreetSniff(dog: DogAgent, w: Float, floorY: Float) {
        val mate = agents.getOrNull(dog.mateIndex)
        if (mate == null || !mate.active || mate.render.inBed || mate.render.onIconLedge ||
            mate.mission == DogMission.LEAVE_SCREEN || dog.missionTimer <= 0f
        ) {
            if (mate != null && mate.active && !mate.render.inBed && Random.nextFloat() < 0.55f) {
                dog.mission = DogMission.PLAY_WRESTLE
                dog.missionTimer = 4.0f + Random.nextFloat() * 2.0f
                dog.subStep = 0
                return
            }
            pickNextMission(dog, w, floorY)
            return
        }
        val standSide = if (dog.render.x < mate.render.x) -1f else 1f
        val comfortSep = 0.5f * (renderer.getBreedBodyWidthPx(dog.breed, lastBaseUnit) +
            renderer.getBreedBodyWidthPx(mate.breed, lastBaseUnit)) + lastBaseUnit * 0.34f
        val desiredX = (mate.render.x + standSide * comfortSep).coerceIn(w * 0.10f, w * 0.90f)
        val dist = desiredX - dog.render.x

        if (dog.subStep == 0 && abs(dist) > lastBaseUnit * 0.38f) {
            steerDogSmooth(dog, desiredX, calmWalkSpeed(dog.breed) * 1.05f, DogAction.WALK)
        } else {
            dog.subStep = 1
            dog.desiredVx = 0f
            val dirToMate = if (mate.render.x >= dog.render.x) 1f else -1f
            if (dog.render.facing != dirToMate) {
                startSolidTurn(dog, dirToMate)
                dog.render.action = DogAction.IDLE
            } else {
                dog.render.action = if (dog.missionTimer > 1.4f) DogAction.SNIFF else DogAction.IDLE
            }
            if (abs(dist) > comfortSep * 1.65f) dog.subStep = 0
        }
    }

    private fun updatePlayWrestle(dog: DogAgent, dt: Float, w: Float, floorY: Float) {
        val mate = agents.getOrNull(dog.mateIndex)
        if (mate == null || !mate.active || mate.render.inBed || mate.render.onIconLedge ||
            mate.mission == DogMission.LEAVE_SCREEN || dog.missionTimer <= 0f
        ) {
            pickNextMission(dog, w, floorY)
            return
        }
        val standSide = if (dog.render.x < mate.render.x) -1f else 1f
        val playSep = 0.5f * (renderer.getBreedBodyWidthPx(dog.breed, lastBaseUnit) +
            renderer.getBreedBodyWidthPx(mate.breed, lastBaseUnit)) + lastBaseUnit * 0.42f
        val desiredX = (mate.render.x + standSide * playSep).coerceIn(w * 0.10f, w * 0.90f)
        val dist = desiredX - dog.render.x

        if (dog.subStep == 0 && abs(dist) > lastBaseUnit * 0.45f) {
            steerDogSmooth(dog, desiredX, naturalRunSpeed(dog.breed) * 0.82f, DogAction.RUN)
        } else {
            dog.subStep = 1
            dog.desiredVx = 0f
            val dirToMate = if (mate.render.x >= dog.render.x) 1f else -1f
            if (dog.render.facing != dirToMate) {
                startSolidTurn(dog, dirToMate)
                dog.render.action = DogAction.IDLE
            } else {
                dog.render.action = if (dog.onGround) DogAction.PLAY_BOW else DogAction.JUMP
                if (dog.onGround && Random.nextFloat() < dt * 0.30f) {
                    requestPlayHop(dog, strength = 0.78f)
                }
                if (dog.barkRemaining <= 0 && Random.nextFloat() < dt * 0.25f) {
                    dog.triggerBarkBurst(2)
                }
            }
            if (abs(dist) > playSep * 1.8f) dog.subStep = 0
        }
    }

    private fun updateWatchDig(dog: DogAgent, w: Float, floorY: Float) {
        val digger = agents.getOrNull(dog.mateIndex)
        if (digger == null || !digger.active ||
            (digger.mission != DogMission.DIG_HOLE && digger.mission != DogMission.CHEW_BONE) ||
            dog.missionTimer <= 0f
        ) {
            pickNextMission(dog, w, floorY)
            return
        }
        val side = if (dog.render.x < digger.render.x) -1f else 1f
        val sep = 0.5f * (renderer.getBreedBodyWidthPx(dog.breed, lastBaseUnit) +
            renderer.getBreedBodyWidthPx(digger.breed, lastBaseUnit)) + lastBaseUnit * 0.52f
        val targetStand = (digger.render.x + side * sep).coerceIn(w * 0.10f, w * 0.90f)
        val dist = targetStand - dog.render.x

        if (dog.subStep == 0 && abs(dist) > lastBaseUnit * 0.36f) {
            steerDogSmooth(dog, targetStand, calmWalkSpeed(dog.breed), DogAction.WALK)
        } else {
            dog.subStep = 1
            dog.desiredVx = 0f
            val dir = if (digger.render.x >= dog.render.x) 1f else -1f
            if (dog.render.facing != dir) {
                startSolidTurn(dog, dir)
                dog.render.action = DogAction.IDLE
            } else {
                dog.render.action = DogAction.SIT
            }
        }
    }

    // ---- DOG BED FETCH, DRAG, SETTLE & SLEEP ----

    private fun findOpenBedLocation(w: Float, h: Float, floorY: Float, d: Float) {
        val drawW = lastBaseUnit * 2.55f
        val drawH = drawW * 0.622f
        val topNotifBar = max(max(h * 0.28f, 96f * d), floorY - lastBaseUnit * 4.5f)
        val bottomUiTop = min(floorY - 125f * d, h * 0.78f)

        val minX = max(drawW * 0.56f, w * 0.16f)
        val maxX = max(minX + 12f, min(w - drawW * 0.56f, w * 0.84f))
        val minY = topNotifBar + drawH * 0.94f
        val maxY = max(minY + 12f, bottomUiTop - drawH * 0.08f)

        val ledges = CompanionRuntimeBus.detectedLedges.value
        var bestX = (minX + maxX) * 0.5f
        var bestY = minY + (maxY - minY) * 0.48f
        var minOverlapArea = Float.MAX_VALUE

        val cols = 7
        val rows = 6
        for (r in 0..rows) {
            val ry = minY + (maxY - minY) * (r.toFloat() / rows)
            for (c in 0..cols) {
                val cx = minX + (maxX - minX) * (c.toFloat() / cols)
                val jx = (cx + (Random.nextFloat() - 0.5f) * (maxX - minX) * 0.10f).coerceIn(minX, maxX)
                val jy = (ry + (Random.nextFloat() - 0.5f) * (maxY - minY) * 0.10f).coerceIn(minY, maxY)
                bedRectScratch.set(jx - drawW * 0.52f, jy - drawH * 0.94f, jx + drawW * 0.52f, jy + drawH * 0.08f)
                var overlapArea = 0f
                for (i in ledges.indices) {
                    val b = ledges[i].bounds
                    iconRectScratch.set(b.left - 8f * d, b.top - 8f * d, b.right + 8f * d, b.bottom + 26f * d)
                    val ix0 = max(bedRectScratch.left, iconRectScratch.left)
                    val iy0 = max(bedRectScratch.top, iconRectScratch.top)
                    val ix1 = min(bedRectScratch.right, iconRectScratch.right)
                    val iy1 = min(bedRectScratch.bottom, iconRectScratch.bottom)
                    if (ix1 > ix0 && iy1 > iy0) overlapArea += (ix1 - ix0) * (iy1 - iy0)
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

    private fun updateFetchBedExit(dog: DogAgent, w: Float) {
        val edgeX = if (dog.entrySide < 0f) -lastBaseUnit * 2.2f else w + lastBaseUnit * 2.2f
        val dist = edgeX - dog.render.x
        steerDogSmooth(dog, edgeX, calmWalkSpeed(dog.breed) * 1.25f, DogAction.WALK)

        if (abs(dist) < lastBaseUnit * 0.42f) {
            bed.active = true
            bed.inPosition = false
            findOpenBedLocation(w, lastScreenH, lastFloorY, lastDensity)
            val moveDir = if (bed.targetX >= edgeX) 1f else -1f
            bed.x = edgeX - moveDir * lastBaseUnit * 0.85f
            bed.y = bed.targetY
            dog.render.y = bed.y
            dog.render.groundY = bed.y
            dog.render.x = renderer.computeBedDragDogX(dog.breed, bed.x, moveDir, lastBaseUnit)
            dog.render.facing = -moveDir
            dog.render.turnStartFacing = -moveDir
            dog.render.turnProgress = 1f
            dog.mission = DogMission.DRAG_BED_IN
            dog.render.action = DogAction.DRAG_BED
            dog.render.bedPulling = true
            dog.render.bedPullPhase = 0f
            dog.missionTimer = 15f
        }
    }

    private fun updateDragBedIn(dog: DogAgent, dt: Float) {
        val dist = bed.targetX - bed.x
        val moveDir = if (dist >= 0f) 1f else -1f
        val pullCycleSpeed = 1.45f
        dog.render.bedPullPhase = (dog.render.bedPullPhase + dt * pullCycleSpeed) % 1f
        val p = dog.render.bedPullPhase

        val basePullSpeed = lastBaseUnit * 1.35f
        val pullPulse = if (p < 0.58f) 0.32f + 1.28f * sin((p / 0.58f) * PI.toFloat()) else 0.08f

        dog.render.facing = -moveDir
        dog.render.turnProgress = 1f
        dog.desiredVx = moveDir * basePullSpeed * pullPulse
        dog.render.action = DogAction.DRAG_BED
        dog.render.bedPulling = true

        bed.x += moveDir * basePullSpeed * pullPulse * dt
        bed.y = bed.targetY
        dog.render.y = bed.y
        dog.render.groundY = bed.y
        dog.render.x = renderer.computeBedDragDogX(dog.breed, bed.x, moveDir, lastBaseUnit)

        if (p < 0.52f && Random.nextFloat() < dt * 4.5f) {
            spawnClod(dog.render.x + moveDir * lastBaseUnit * 0.25f, bed.y, moveDir)
        }

        if (abs(dist) < lastBaseUnit * 0.22f || dog.missionTimer <= 0f) {
            bed.inPosition = true
            bed.x = bed.targetX
            bed.y = bed.targetY
            dog.render.bedPulling = false
            beginBedSettle(dog)
        }
    }

    private fun beginBedSettle(dog: DogAgent) {
        dog.mission = DogMission.BED_SETTLE
        dog.subStep = 0
        dog.bedTurnsRemaining = 2
        dog.phaseTimer = 0.35f
        dog.missionTimer = 4.0f
        dog.render.bedSettlePhase = 0f
    }

    private fun updateBedSettle(dog: DogAgent, dt: Float) {
        if (!bed.active || !bed.inPosition) {
            dog.render.inBed = false
            dog.onGround = false
            dog.vy = -lastBaseUnit * 2.4f
            assignRoamMission(dog, lastScreenW)
            return
        }
        val targetCenterX = bed.x + (if (dog.breed.isGiant) 0f else (dog.index % 2 - 0.5f) * lastBaseUnit * 0.38f)
        dog.render.bedReferenceX = bed.x
        bed.y = bed.targetY
        dog.render.y += (bed.y - dog.render.y) * (1f - exp(-7f * dt))

        when (dog.subStep) {
            0 -> {
                // Step smoothly onto the center of the cushion
                val dist = targetCenterX - dog.render.x
                if (abs(dist) > lastBaseUnit * 0.16f) {
                    steerDogSmooth(dog, targetCenterX, calmWalkSpeed(dog.breed), DogAction.WALK)
                } else {
                    dog.subStep = 1
                    dog.render.inBed = true
                    dog.phaseTimer = 0.22f
                }
            }
            1 -> {
                // Cozy circling nestle turns — WAITS for each 0.42s solid turnaround to finish completely!
                dog.desiredVx = 0f
                dog.render.inBed = true
                dog.render.x += (targetCenterX - dog.render.x) * (1f - exp(-8f * dt))
                dog.render.bedSettlePhase = min(0.65f, dog.render.bedSettlePhase + dt * 0.35f)
                dog.render.action = DogAction.IDLE
                if (dog.render.turnProgress >= 0.999f) {
                    dog.phaseTimer -= dt
                    if (dog.phaseTimer <= 0f) {
                        if (dog.bedTurnsRemaining > 0) {
                            dog.bedTurnsRemaining--
                            startSolidTurn(dog, -dog.render.facing)
                            dog.phaseTimer = 0.28f
                        } else {
                            dog.subStep = 2
                            dog.phaseTimer = 0.45f
                        }
                    }
                }
            }
            else -> {
                dog.desiredVx = 0f
                dog.render.inBed = true
                dog.render.x = targetCenterX
                dog.render.y = bed.y
                dog.render.bedSettlePhase = min(1f, dog.render.bedSettlePhase + dt * 1.4f)
                dog.render.action = DogAction.SLEEP
                dog.phaseTimer -= dt
                if (dog.phaseTimer <= 0f || dog.missionTimer <= 0f) {
                    dog.render.bedSettlePhase = 1f
                    dog.mission = DogMission.SLEEP_ON_BED
                    dog.missionTimer = 14f + Random.nextFloat() * 10f
                }
            }
        }
    }

    private fun updateSleepOnBed(dog: DogAgent, dt: Float, w: Float) {
        if (!bed.active || !bed.inPosition) {
            dog.render.inBed = false
            dog.onGround = false
            dog.vy = -lastBaseUnit * 2.2f
            assignRoamMission(dog, w)
            return
        }
        val sleepOffset = if (dog.breed.isGiant) 0f else (if (dog.index % 2 == 0) -0.34f else 0.34f) * lastBaseUnit
        val targetSleepX = bed.x + sleepOffset

        // If approaching the elevated bed from the floor, walk below it and hop up cleanly instead of flying diagonally!
        if (!dog.render.inBed) {
            val approachX = (targetSleepX + (if (dog.render.x < targetSleepX) -lastBaseUnit * 1.1f else lastBaseUnit * 1.1f))
                .coerceIn(w * 0.10f, w * 0.90f)
            val dist = approachX - dog.render.x
            if (abs(dist) > lastBaseUnit * 0.36f && dog.onGround) {
                steerDogSmooth(dog, approachX, calmWalkSpeed(dog.breed), DogAction.WALK)
                return
            }
            if (dog.onGround) {
                val dirToBed = if (targetSleepX >= dog.render.x) 1f else -1f
                if (dog.render.facing != dirToBed || dog.render.turnProgress < 0.999f) {
                    startSolidTurn(dog, dirToBed)
                    dog.render.action = DogAction.IDLE
                    return
                }
                val grav = lastBaseUnit * 32f
                val risePx = max(lastBaseUnit * 0.45f, (lastFloorY - bed.y) + lastBaseUnit * 0.45f)
                val tFlight = sqrt(2f * risePx / grav) + sqrt(2f * max(lastBaseUnit * 0.15f, risePx - (lastFloorY - bed.y)) / grav)
                val jumpVx = ((targetSleepX - dog.render.x) / tFlight.coerceAtLeast(0.32f))
                    .coerceIn(-lastBaseUnit * 3.8f, lastBaseUnit * 3.8f)
                requestJumpToHeight(dog, bed.y, horizVx = jumpVx)
            }
            return
        }

        dog.render.x = targetSleepX
        dog.render.y = bed.y
        dog.render.bedReferenceX = bed.x
        dog.render.inBed = true
        dog.render.bedSettlePhase = 1f
        dog.render.action = DogAction.SLEEP
        dog.render.sleepBreathPhase += dt * 2.0f
        dog.render.zzzPhase = (dog.render.zzzPhase + dt * 0.38f) % 1f

        if (dog.missionTimer <= 0f) {
            dog.render.inBed = false
            dog.onGround = false
            dog.vy = -lastBaseUnit * 2.2f
            dog.pendingJumpVx = (if (dog.render.x < w * 0.5f) 1f else -1f) * lastBaseUnit * 1.4f
            bedCooldown = 18f
            assignRoamMission(dog, w)
        }
    }

    // ---- DIGGING & LYING BONE CHEWING ----

    private fun updateDigHole(dog: DogAgent, dt: Float, w: Float, floorY: Float) {
        val hole = holes.getOrNull(dog.holeIndex)
        if (hole == null || !hole.active) {
            pickNextMission(dog, w, floorY)
            return
        }
        if (dog.subStep == 0) {
            val dist = dog.targetX - dog.render.x
            if (abs(dist) > lastBaseUnit * 0.32f) {
                steerDogSmooth(dog, dog.targetX, calmWalkSpeed(dog.breed) * 1.05f, DogAction.WALK)
                return
            }
            val dirToHole = if (hole.x >= dog.render.x) 1f else -1f
            if (dog.render.facing != dirToHole || dog.render.turnProgress < 0.999f) {
                startSolidTurn(dog, dirToHole)
                dog.render.action = DogAction.IDLE
                return
            }
            dog.subStep = 1
            dog.missionTimer = 4.6f + Random.nextFloat() * 1.5f
        }

        dog.desiredVx = 0f
        dog.render.action = DogAction.DIG
        dog.render.digPhase += dt * 11.5f
        hole.depth = min(1f, hole.depth + dt * 0.24f)
        hole.idleTimer = 0f

        dog.clodCooldown -= dt
        val rakePeak = abs(sin(dog.render.digPhase)) > 0.85f
        if (rakePeak && dog.clodCooldown <= 0f) {
            dog.clodCooldown = 0.13f
            spawnClod(hole.x, floorY, -dog.render.facing)
        }

        if (hole.depth >= 0.96f || dog.missionTimer <= 0f) {
            if (Random.nextFloat() < 0.65f) {
                hole.hasBone = true
                hole.boneRemaining = 1f
                dog.mission = DogMission.CHEW_BONE
                dog.render.action = DogAction.CHEW_BONE
                dog.missionTimer = 7.5f + Random.nextFloat() * 4.5f
            } else {
                assignSitRestMission(dog, w, stayInPlace = true)
            }
        }
    }

    private fun updateChewBone(dog: DogAgent, dt: Float, w: Float, floorY: Float) {
        val hole = holes.getOrNull(dog.holeIndex)
        dog.desiredVx = 0f
        dog.render.action = DogAction.CHEW_BONE
        dog.render.chewPhase += dt * 8.0f
        if (hole != null && hole.active) {
            hole.idleTimer = 0f
            hole.boneRemaining = max(0f, (dog.missionTimer / 9f).coerceIn(0f, 1f))
        }
        if (dog.missionTimer <= 0f) {
            if (hole != null) hole.hasBone = false
            pickNextMission(dog, w, floorY)
        }
    }

    // ---- ANATOMICALLY ACCURATE UNDER-BELLY MARKING ----

    private fun updateMarkSpot(dog: DogAgent, dt: Float, w: Float, floorY: Float) {
        val buttonPositions = floatArrayOf(w * 0.24f, w * 0.50f, w * 0.76f)
        val bx = buttonPositions[dog.markSlot.coerceIn(0, 2)]

        if (dog.subStep == 0) {
            // Walk cleanly to marking spot BEFORE starting pee timer!
            val dist = bx - dog.render.x
            if (abs(dist) > lastBaseUnit * 0.30f) {
                steerDogSmooth(dog, bx, calmWalkSpeed(dog.breed), DogAction.WALK)
                return
            }
            // Wait for any turnaround to complete cleanly before lifting leg!
            if (dog.render.turnProgress < 0.999f) {
                dog.desiredVx = 0f
                dog.render.action = DogAction.IDLE
                return
            }
            dog.subStep = 1
            dog.missionTimer = 3.2f
            dog.phaseTimer = 0f
        }

        dog.desiredVx = 0f
        dog.render.action = DogAction.PEE
        dog.phaseTimer += dt
        // Stream ramps in smoothly once leg lifts, then tapers cleanly at the end!
        val progress = when {
            dog.phaseTimer < 0.45f -> (dog.phaseTimer / 0.45f).coerceIn(0f, 1f)
            dog.missionTimer < 0.35f -> (dog.missionTimer / 0.35f).coerceIn(0f, 1f)
            else -> 1f
        }
        dog.render.peeStreamProgress = progress

        // Anchor puddle EXACTLY underneath where the under-belly arc lands!
        val puddleX = renderer.computePeePuddleWorldX(dog.render, lastBaseUnit)
        val mark = peeMarks[dog.markSlot.coerceIn(0, 2)]
        if (dog.phaseTimer > 0.28f) {
            mark.active = true
            mark.x = puddleX
            mark.y = floorY + dog.render.laneOffsetY
            mark.size = min(1.0f, mark.size + dt * 0.42f).coerceAtLeast(0.32f)
            mark.alpha = 1f
        }

        if (dog.missionTimer <= 0f) {
            dog.render.peeStreamProgress = 0f
            assignRoamMission(dog, w)
        }
    }

    // ---- BARKING ----

    private fun updateBarkPlay(dog: DogAgent, w: Float, floorY: Float) {
        val mateIdx = pickPlaymateIndex(dog.index)
        if (mateIdx >= 0) {
            val dir = if (agents[mateIdx].render.x >= dog.render.x) 1f else -1f
            if (dog.render.facing != dir) startSolidTurn(dog, dir)
        }
        dog.desiredVx = 0f
        dog.render.action = DogAction.BARK
        if (dog.barkRemaining <= 0 && dog.missionTimer <= 0f) {
            pickNextMission(dog, w, floorY)
        }
    }

    // ---- INTERACTIVE 3D TOYS: CHASE -> BEND-DOWN PICKUP -> CARRY / TUG-OF-WAR ----

    private fun updateChaseToy(dog: DogAgent, w: Float, floorY: Float) {
        val toy = toys.getOrNull(dog.toyIndex)
        if (toy == null || !toy.active || dog.missionTimer <= 0f) {
            pickNextMission(dog, w, floorY)
            return
        }

        // Joining an active 2-dog Rope Tug-of-War!
        if (toy.type == ToyType.ROPE_TUG && toy.holderIdxA >= 0 && toy.holderIdxA != dog.index && toy.holderIdxB < 0) {
            val holder = agents.getOrNull(toy.holderIdxA)
            if (holder != null && holder.active && !holder.render.inBed) {
                val reachSum = renderer.computeJawForwardReachPx(holder.breed, lastBaseUnit, bracedForTug = true) +
                    renderer.computeJawForwardReachPx(dog.breed, lastBaseUnit, bracedForTug = true)
                val tugDist = reachSum + lastBaseUnit * 0.56f
                val grabX = (holder.render.x + holder.render.facing * tugDist).coerceIn(w * 0.12f, w * 0.88f)
                val dist = grabX - dog.render.x
                if (abs(dist) > lastBaseUnit * 0.36f) {
                    steerDogSmooth(dog, grabX, naturalRunSpeed(dog.breed) * 0.90f, DogAction.RUN)
                    return
                }
                val dirToHolder = if (holder.render.x >= dog.render.x) 1f else -1f
                if (dog.render.facing != dirToHolder || dog.render.turnProgress < 0.999f) {
                    startSolidTurn(dog, dirToHolder)
                    dog.render.action = DogAction.IDLE
                    return
                }
                toy.holderIdxB = dog.index
                val tugDur = 5.5f + Random.nextFloat() * 3.0f
                dog.mission = DogMission.TUG_WAR
                dog.missionTimer = tugDur
                holder.mission = DogMission.TUG_WAR
                holder.toyIndex = dog.toyIndex
                holder.missionTimer = tugDur
                holder.triggerBarkBurst(2)
                return
            }
        }

        // Approach free toy on floor
        val reachPx = renderer.computeJawForwardReachPx(dog.breed, lastBaseUnit, bracedForTug = false)
        val stopSide = if (dog.render.x <= toy.x) -1f else 1f
        val grabStandX = (toy.x + stopSide * reachPx * 0.90f).coerceIn(w * 0.08f, w * 0.92f)
        val dist = grabStandX - dog.render.x
        if (abs(dist) > lastBaseUnit * 0.34f) {
            val fast = abs(dist) > w * 0.24f
            steerDogSmooth(dog, grabStandX, if (fast) naturalRunSpeed(dog.breed) else calmWalkSpeed(dog.breed) * 1.2f, if (fast) DogAction.RUN else DogAction.WALK)
            return
        }

        // Face directly toward the toy before bending down to grab it!
        val dirToToy = if (toy.x >= dog.render.x) 1f else -1f
        if (dog.render.facing != dirToToy || dog.render.turnProgress < 0.999f) {
            startSolidTurn(dog, dirToToy)
            dog.render.action = DogAction.IDLE
            return
        }

        // Transition into authentic 0.44s head-down SNIFF/PICKUP grab!
        dog.mission = DogMission.PICKUP_TOY
        dog.missionTimer = 0.44f
        dog.desiredVx = 0f
        dog.render.action = DogAction.PICKUP_TOY
    }

    private fun updatePickupToy(dog: DogAgent, dt: Float, w: Float) {
        val toy = toys.getOrNull(dog.toyIndex)
        if (toy == null || !toy.active || (toy.holderIdxA >= 0 && toy.holderIdxA != dog.index)) {
            assignRoamMission(dog, w)
            return
        }
        dog.desiredVx = 0f
        dog.render.action = DogAction.PICKUP_TOY
        toy.vx *= exp(-12f * dt)

        if (dog.missionTimer <= 0f) {
            // Clamp cleanly into 3D jaws!
            toy.holderIdxA = dog.index
            toy.holderIdxB = -1
            toy.vx = 0f
            toy.vy = 0f
            toy.squeakFlash = 1f
            dog.render.holdingToy = true
            dog.render.heldToyType = toy.type
            dog.mission = DogMission.CARRY_TOY
            dog.subStep = 0
            dog.targetX = findCalmTargetX(w, dog.index, dog.render.x, minStepPx = w * 0.28f)
            dog.missionTimer = 5.5f + Random.nextFloat() * 3.0f

            // Invite an available packmate to play tug-of-war if holding the braided rope!
            if (toy.type == ToyType.ROPE_TUG) {
                val mateIdx = pickPlaymateIndex(dog.index)
                if (mateIdx >= 0) {
                    val m = agents[mateIdx]
                    if (m.mission == DogMission.ROAM || m.mission == DogMission.SIT_REST || m.mission == DogMission.BARK_PLAY) {
                        m.toyIndex = dog.toyIndex
                        m.mission = DogMission.CHASE_TOY
                        m.missionTimer = 10f
                    }
                }
            }
        }
    }

    private fun updateCarryToy(dog: DogAgent, dt: Float, w: Float, floorY: Float) {
        val toy = toys.getOrNull(dog.toyIndex)
        if (toy == null || !toy.active || toy.holderIdxA != dog.index) {
            dog.render.holdingToy = false
            pickNextMission(dog, w, floorY)
            return
        }
        dog.render.holdingToy = true
        dog.render.heldToyType = toy.type
        if (toy.type == ToyType.SQUEAKY_PLUSH && Random.nextFloat() < dt * 1.4f) {
            toy.squeakFlash = 1f
        }

        val dist = dog.targetX - dog.render.x
        if (dog.subStep == 0 && abs(dist) > lastBaseUnit * 0.36f) {
            val trot = abs(dist) > w * 0.36f
            steerDogSmooth(dog, dog.targetX, if (trot) naturalRunSpeed(dog.breed) * 0.85f else calmWalkSpeed(dog.breed) * 1.15f, DogAction.CARRY_TOY)
        } else {
            // Stand proudly holding the 3D toy in jaws (uses pure Pixar EXTRA_HOLD_* frame!)
            dog.subStep = 1
            dog.desiredVx = 0f
            dog.render.action = DogAction.IDLE
        }

        if (dog.missionTimer <= 0f) {
            // Playfully toss the toy across the floor!
            toy.holderIdxA = -1
            dog.render.holdingToy = false
            toy.vx = dog.render.facing * lastBaseUnit * (3.2f + Random.nextFloat() * 1.8f)
            toy.vy = -lastBaseUnit * (4.2f + Random.nextFloat() * 1.6f)
            toy.idleTimer = 0f
            dog.triggerBarkBurst(2)
            assignSitRestMission(dog, w, stayInPlace = true)
        }
    }

    private fun updateTugWar(dog: DogAgent, dt: Float, w: Float, floorY: Float) {
        val toy = toys.getOrNull(dog.toyIndex)
        if (toy == null || !toy.active || toy.type != ToyType.ROPE_TUG ||
            (toy.holderIdxA != dog.index && toy.holderIdxB != dog.index) || dog.missionTimer <= 0f
        ) {
            if (toy != null) {
                if (toy.holderIdxA == dog.index) toy.holderIdxA = -1
                if (toy.holderIdxB == dog.index) toy.holderIdxB = -1
            }
            dog.render.holdingToy = false
            pickNextMission(dog, w, floorY)
            return
        }

        val otherIdx = if (toy.holderIdxA == dog.index) toy.holderIdxB else toy.holderIdxA
        val other = agents.getOrNull(otherIdx)
        if (other == null || !other.active || other.mission != DogMission.TUG_WAR) {
            toy.holderIdxA = dog.index
            toy.holderIdxB = -1
            dog.mission = DogMission.CARRY_TOY
            dog.missionTimer = 4.0f
            return
        }

        val dirToOther = if (other.render.x >= dog.render.x) 1f else -1f
        if (dog.render.facing != dirToOther) {
            startSolidTurn(dog, dirToOther)
        }
        dog.render.action = DogAction.TUG_WAR
        dog.render.holdingToy = true
        dog.render.heldToyType = ToyType.ROPE_TUG
        dog.render.digPhase += dt * 7.5f

        // Breed-aware collision-free spacing so Great Danes & small dogs NEVER bump noses!
        val reachA = renderer.computeJawForwardReachPx(dog.breed, lastBaseUnit, bracedForTug = true)
        val reachB = renderer.computeJawForwardReachPx(other.breed, lastBaseUnit, bracedForTug = true)
        val idealDist = reachA + reachB + lastBaseUnit * 0.56f
        val curDist = abs(other.render.x - dog.render.x)
        val diff = curDist - idealDist
        // Only gently adjust if out of tug range, plus subtle rhythmic back-and-forth tug heave!
        val pullOsc = sin(toy.tugPullPhase * 3.4f) * lastBaseUnit * 0.14f
        dog.desiredVx = if (abs(diff) > lastBaseUnit * 0.08f) {
            (dirToOther * diff * 2.0f).coerceIn(-lastBaseUnit * 1.4f, lastBaseUnit * 1.4f)
        } else {
            if (toy.holderIdxA == dog.index) pullOsc else pullOsc * 0.85f
        }
    }

    private fun updateLeaveScreen(dog: DogAgent, w: Float) {
        steerDogSmooth(dog, dog.targetX, calmWalkSpeed(dog.breed) * 1.1f, DogAction.WALK)
        if ((dog.targetX < 0f && dog.render.x < -lastBaseUnit * 2.4f) ||
            (dog.targetX > w && dog.render.x > w + lastBaseUnit * 2.4f)
        ) {
            dog.active = false
        }
    }

    // ---- WEIGHTED CANINE MISSION ROULETTE WHEEL (NATURAL RHYTHM, ZERO CHOW STARVATION!) ----

    private fun pickNextMission(dog: DogAgent, w: Float, floorY: Float) {
        val e = energyFactor()
        val calmBias = (1.35f / e).coerceIn(0.65f, 1.85f)
        val playBias = e.coerceIn(0.65f, 1.65f)

        val wSit = 22f * calmBias
        val wLie = 18f * calmBias
        val wSniff = 18f
        val wRoam = 14f
        val wIcon = if (findReachableIconLedge(w, floorY, dog) != null) 16f * playBias else 0f
        val wMark = if (dog.breed == DogBreed.SMOOTH_CHOW) 16f else 4f
        val wFetchBed = if (!bed.active && bedCooldown <= 0f) 11f else 0f
        val wSleepBed = if (bed.active && bed.inPosition && canSleepInBed(dog)) 18f * calmBias else 0f
        val freeToy = findAvailableToy(dog.index)
        val wPlayToy = when {
            freeToy >= 0 -> 20f * playBias
            toySpawnCooldown <= 0f -> 15f * playBias
            else -> 0f
        }
        val diggerIdx = pickDiggerIndex(dog.index)
        val wWatchDig = if (diggerIdx >= 0) 14f else 0f
        val wDig = 11f * playBias
        val mateIdx = pickPlaymateIndex(dog.index)
        val wSocial = if (mateIdx >= 0) 16f * playBias else 0f
        val wBark = 6f * playBias

        val total = wSit + wLie + wSniff + wRoam + wIcon + wMark + wFetchBed +
            wSleepBed + wPlayToy + wWatchDig + wDig + wSocial + wBark
        var roll = Random.nextFloat() * total

        fun take(weight: Float): Boolean {
            if (roll < weight) return true
            roll -= weight
            return false
        }

        when {
            take(wSit) -> assignSitRestMission(dog, w)
            take(wLie) -> assignLieRestMission(dog, w)
            take(wSniff) -> assignSniffExploreMission(dog, w)
            take(wRoam) -> assignRoamMission(dog, w)
            take(wIcon) -> {
                val ledge = findReachableIconLedge(w, floorY, dog)
                if (ledge != null) assignIconPerchMission(dog, ledge, w) else assignSitRestMission(dog, w)
            }
            take(wMark) -> assignMarkSpotMission(dog)
            take(wFetchBed) -> assignFetchBedMission(dog, w, lastScreenH, floorY)
            take(wSleepBed) -> {
                dog.mission = DogMission.SLEEP_ON_BED
                dog.render.inBed = false
                dog.missionTimer = 14f + Random.nextFloat() * 10f
            }
            take(wPlayToy) -> {
                if (freeToy >= 0) {
                    assignToyMission(dog, freeToy)
                } else {
                    val chosen = ToyType.values()[nextToyCycle % 3]
                    nextToyCycle = (nextToyCycle + 1) % 3
                    val spawned = spawnToy(w * (0.24f + Random.nextFloat() * 0.52f), floorY - lastBaseUnit * 0.8f, chosen)
                    if (spawned >= 0) {
                        toySpawnCooldown = 18f
                        assignToyMission(dog, spawned)
                    } else {
                        assignSniffExploreMission(dog, w)
                    }
                }
            }
            take(wWatchDig) -> {
                dog.mateIndex = diggerIdx
                dog.mission = DogMission.WATCH_DIG
                dog.subStep = 0
                dog.missionTimer = 5.5f
            }
            take(wDig) -> assignDigMission(dog, w, floorY)
            take(wSocial) -> {
                dog.mateIndex = mateIdx
                dog.subStep = 0
                if (Random.nextFloat() < 0.52f) {
                    dog.mission = DogMission.GREET_SNIFF
                    dog.missionTimer = 3.8f + Random.nextFloat() * 1.6f
                } else {
                    dog.mission = DogMission.PLAY_WRESTLE
                    dog.missionTimer = 4.6f + Random.nextFloat() * 2.4f
                }
            }
            else -> {
                dog.mission = DogMission.BARK_PLAY
                dog.missionTimer = 2.4f
                dog.triggerBarkBurst(Random.nextInt(2, 4))
            }
        }
    }

    // ---- MISSION ASSIGNERS & SPATIAL HELPERS ----

    private fun assignRoamMission(dog: DogAgent, w: Float) {
        dog.mission = DogMission.ROAM
        dog.subStep = 0
        dog.targetX = findCalmTargetX(w, dog.index, dog.render.x, minStepPx = w * 0.30f)
        dog.missionTimer = 9f + Random.nextFloat() * 4f
    }

    private fun assignSitRestMission(dog: DogAgent, w: Float, stayInPlace: Boolean = false) {
        dog.mission = DogMission.SIT_REST
        if (stayInPlace) {
            dog.subStep = 1
            dog.targetX = dog.render.x
            dog.missionTimer = (4.5f + Random.nextFloat() * 4.5f) / energyFactor().coerceIn(0.65f, 1.35f)
        } else {
            dog.subStep = 0
            dog.targetX = findCalmTargetX(w, dog.index, dog.render.x, minStepPx = w * 0.22f)
            dog.missionTimer = 12f
        }
    }

    private fun assignLieRestMission(dog: DogAgent, w: Float) {
        dog.mission = DogMission.LIE_REST
        dog.subStep = 0
        dog.targetX = findCalmTargetX(w, dog.index, dog.render.x, minStepPx = w * 0.22f)
        dog.missionTimer = 14f
    }

    private fun assignSniffExploreMission(dog: DogAgent, w: Float) {
        dog.mission = DogMission.SNIFF_EXPLORE
        dog.subStep = 0
        dog.targetX = findCalmTargetX(w, dog.index, dog.render.x, minStepPx = w * 0.24f)
        dog.missionTimer = 12f
    }

    private fun findReachableIconLedge(w: Float, floorY: Float, dog: DogAgent): PlatformLedge? {
        if (CompanionRuntimeBus.visibilityState.value != VisibilityState.ACTIVE_HOME) return null
        val ledges = CompanionRuntimeBus.detectedLedges.value
        if (ledges.isEmpty()) return null
        val minTopY = floorY - lastBaseUnit * 4.4f
        val maxTopY = floorY - lastBaseUnit * 1.05f
        val minW = 40f * lastDensity
        var best: PlatformLedge? = null
        var bestScore = Float.MAX_VALUE
        for (i in ledges.indices) {
            val l = ledges[i]
            if (l.isFloor) continue
            if (l.width < minW) continue
            if (l.topY < minTopY || l.topY > maxTopY) continue
            if (l.centerX < w * 0.14f || l.centerX > w * 0.86f) continue
            // Don't pick an icon another dog is already perched on!
            var occupied = false
            for (other in agents) {
                if (other.active && other.index != dog.index &&
                    other.mission == DogMission.ICON_PERCH && other.perchLedgeId == l.id
                ) {
                    occupied = true
                    break
                }
            }
            if (occupied) continue
            val score = abs(l.centerX - dog.render.x) * 0.5f + Random.nextFloat() * w * 0.65f
            if (score < bestScore) {
                bestScore = score
                best = l
            }
        }
        return best
    }

    private fun assignIconPerchMission(dog: DogAgent, ledge: PlatformLedge, w: Float) {
        dog.mission = DogMission.ICON_PERCH
        dog.subStep = 0
        dog.perchLedgeId = ledge.id
        dog.perchLedgeX = ledge.centerX
        dog.perchLedgeY = ledge.topY
        val approachSide = if (dog.render.x <= ledge.centerX) -1f else 1f
        dog.targetX = (ledge.centerX + approachSide * lastBaseUnit * 0.95f).coerceIn(w * 0.10f, w * 0.90f)
        dog.missionTimer = 14f
    }

    private fun assignFetchBedMission(dog: DogAgent, w: Float, h: Float, floorY: Float) {
        lastScreenH = h
        lastFloorY = floorY
        dog.entrySide = if (dog.render.x < w * 0.5f) -1f else 1f
        dog.mission = DogMission.FETCH_BED_EXIT
        dog.missionTimer = 12f
    }

    private fun assignDigMission(dog: DogAgent, w: Float, floorY: Float) {
        var slot = 0
        for (i in holes.indices) {
            if (!holes[i].active) { slot = i; break }
        }
        val hx = findCalmTargetX(w, dog.index, dog.render.x, minStepPx = w * 0.22f)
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
        dog.subStep = 0
        val standSide = if (dog.render.x <= hx) -1f else 1f
        dog.targetX = (hx + standSide * lastBaseUnit * 0.68f).coerceIn(w * 0.12f, w * 0.88f)
        dog.missionTimer = 11f
    }

    private fun assignMarkSpotMission(dog: DogAgent) {
        var bestSlot = Random.nextInt(3)
        for (s in 0..2) {
            if (!peeMarks[s].active) { bestSlot = s; break }
        }
        dog.markSlot = bestSlot
        dog.mission = DogMission.MARK_SPOT
        dog.subStep = 0
        dog.phaseTimer = 0f
        dog.missionTimer = 12f
    }

    private fun assignToyMission(dog: DogAgent, toyIdx: Int) {
        dog.toyIndex = toyIdx
        dog.mission = DogMission.CHASE_TOY
        dog.subStep = 0
        dog.missionTimer = 11f
    }

    /**
     * Picks a deliberate, well-spaced destination at least `minStepPx` away from the dog's current X
     * and clear of other dogs/bed — completely eliminating short jittery back-and-forth pacing!
     */
    private fun findCalmTargetX(w: Float, selfIdx: Int, curX: Float, minStepPx: Float): Float {
        val minX = w * 0.12f
        val maxX = w * 0.88f
        val minGapOther = lastBaseUnit * 1.95f
        var bestX = minX + Random.nextFloat() * (maxX - minX)
        var bestScore = -1e6f

        for (attempt in 0 until 16) {
            val cand = minX + Random.nextFloat() * (maxX - minX)
            val travelDist = abs(cand - curX)
            var minOther = Float.MAX_VALUE
            for (i in agents.indices) {
                val other = agents[i]
                if (i == selfIdx || !other.active) continue
                minOther = min(minOther, abs(cand - other.render.x))
            }
            if (bed.active) minOther = min(minOther, abs(cand - bed.x) * 0.9f)
            if (travelDist >= minStepPx && minOther >= minGapOther) return cand
            val score = min(travelDist, minStepPx) + min(minOther, minGapOther)
            if (score > bestScore) {
                bestScore = score
                bestX = cand
            }
        }
        return bestX
    }

    // ---- SMOOTH 3D DEPTH-LANE PASSING (NEVER NUDGES STATIONARY DOGS INTO JITTER!) ----

    private fun applyPackDepthAndComfort(dt: Float, w: Float) {
        val passZone = lastBaseUnit * 2.8f
        for (i in agents.indices) {
            val a = agents[i]
            if (!a.active || a.render.inBed || a.render.bedPulling || a.render.onIconLedge ||
                a.mission == DogMission.SLEEP_ON_BED || a.mission == DogMission.BED_SETTLE ||
                a.mission == DogMission.FETCH_BED_EXIT || a.mission == DogMission.LEAVE_SCREEN ||
                a.mission == DogMission.TUG_WAR
            ) continue

            for (j in (i + 1) until agents.size) {
                val b = agents[j]
                if (!b.active || b.render.inBed || b.render.bedPulling || b.render.onIconLedge ||
                    b.mission == DogMission.SLEEP_ON_BED || b.mission == DogMission.BED_SETTLE ||
                    b.mission == DogMission.FETCH_BED_EXIT || b.mission == DogMission.LEAVE_SCREEN ||
                    b.mission == DogMission.TUG_WAR
                ) continue

                val absDx = abs(b.render.x - a.render.x)
                if (absDx < passZone) {
                    val aFront = if (abs(a.render.depthLayer - b.render.depthLayer) > 0.25f) {
                        a.render.depthLayer > b.render.depthLayer
                    } else {
                        a.index < b.index
                    }
                    a.targetDepthLayer = if (aFront) 0.90f else -0.90f
                    b.targetDepthLayer = if (aFront) -0.90f else 0.90f
                }
            }
        }
        val _uDt = dt
        val _uW = w
    }

    // ---- PROPS & TOYS PHYSICS ----

    private fun updateProps(dt: Float, w: Float, floorY: Float) {
        if (bed.active && bed.inPosition) bed.y = bed.targetY

        val gravity = lastBaseUnit * 22f
        for (i in clods.indices) {
            val c = clods[i]
            if (!c.active) continue
            c.age += dt
            if (c.age >= c.maxAge) { c.active = false; continue }
            c.vy += gravity * dt
            c.x += c.vx * dt
            c.y += c.vy * dt
            if (c.y > floorY) { c.y = floorY; c.vx *= 0.4f; c.vy = 0f }
        }

        for (h in holes) {
            if (!h.active) continue
            h.y = floorY
            h.idleTimer += dt
            if (h.idleTimer > 24f) {
                h.alpha = max(0f, h.alpha - dt * 0.35f)
                if (h.alpha <= 0.01f) h.active = false
            }
        }

        for (p in peeMarks) {
            if (!p.active) continue
            p.alpha = max(0f, p.alpha - dt * 0.038f)
            if (p.alpha <= 0.01f) p.active = false
        }

        updateToys(dt, w, floorY)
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
                toy.idleTimer = 0f
                continue
            }

            toy.idleTimer += dt
            val radius = lastBaseUnit * 0.135f
            val tiltAccel = CompanionRuntimeBus.phoneTiltX * lastBaseUnit * 4.5f
            toy.vx += tiltAccel * dt
            toy.vy += gravity * dt
            toy.x += toy.vx * dt
            toy.y += toy.vy * dt

            if (toy.y >= floorY - radius) {
                toy.y = floorY - radius
                if (abs(toy.vy) > lastBaseUnit * 1.1f) {
                    toy.vy = -toy.vy * (if (toy.type == ToyType.TENNIS_BALL) 0.62f else 0.30f)
                } else {
                    toy.vy = 0f
                }
                toy.vx *= exp(-2.2f * dt)
            }

            if (toy.x < w * 0.08f) {
                toy.x = w * 0.08f
                toy.vx = abs(toy.vx) * 0.68f
            } else if (toy.x > w * 0.92f) {
                toy.x = w * 0.92f
                toy.vx = -abs(toy.vx) * 0.68f
            }

            toy.rotationDeg = (toy.rotationDeg + (toy.vx / radius.coerceAtLeast(1f)) * 57.3f * dt) % 360f
            if (toy.idleTimer > 28f) toy.active = false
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
                t.vx = (if (Random.nextBoolean()) 1f else -1f) * lastBaseUnit * 2.4f
                t.vy = -lastBaseUnit * 3.2f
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

    private fun canSleepInBed(candidate: DogAgent): Boolean {
        var giantCount = 0
        var totalCount = 0
        for (a in agents) {
            if (!a.active) continue
            if (a.mission == DogMission.SLEEP_ON_BED || a.mission == DogMission.BED_SETTLE) {
                totalCount++
                if (a.breed.isGiant) giantCount++
            }
        }
        if (totalCount == 0) return true
        if (candidate.breed.isGiant || giantCount > 0) return false
        return totalCount < 2
    }

    private fun pickDiggerIndex(selfIdx: Int): Int {
        for (i in agents.indices) {
            if (i != selfIdx && agents[i].active &&
                (agents[i].mission == DogMission.DIG_HOLE || agents[i].mission == DogMission.CHEW_BONE)
            ) return i
        }
        return -1
    }

    private fun pickPlaymateIndex(selfIdx: Int): Int {
        for (i in agents.indices) {
            val m = agents[i]
            if (i != selfIdx && m.active && !m.render.inBed && !m.render.onIconLedge &&
                m.mission != DogMission.SLEEP_ON_BED && m.mission != DogMission.BED_SETTLE &&
                m.mission != DogMission.DRAG_BED_IN && m.mission != DogMission.FETCH_BED_EXIT &&
                m.mission != DogMission.LEAVE_SCREEN
            ) return i
        }
        return -1
    }

    private fun spawnClod(hx: Float, floorY: Float, dirBack: Float) {
        for (c in clods) {
            if (!c.active) {
                c.active = true
                c.x = hx
                c.y = floorY - lastBaseUnit * 0.08f
                c.vx = dirBack * lastBaseUnit * (1.6f + Random.nextFloat() * 2.2f)
                c.vy = -lastBaseUnit * (2.4f + Random.nextFloat() * 2.6f)
                c.size = lastBaseUnit * (0.042f + Random.nextFloat() * 0.036f)
                c.age = 0f
                c.maxAge = 0.42f + Random.nextFloat() * 0.24f
                return
            }
        }
    }

    companion object {
        private const val MAX_CONCURRENT_DOGS = 2
        private const val TURN_DURATION_SEC = 0.42f
    }
}
