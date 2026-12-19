package com.screencompanions.app.characters.dogpack

import android.graphics.Canvas
import com.screencompanions.app.characters.dogpack.filament.Dog3DTransform
import com.screencompanions.app.characters.dogpack.filament.DogPack3DRenderBridge
import com.screencompanions.app.characters.dogpack.filament.Prop3DState
import com.screencompanions.app.model.PlatformLedge
import com.screencompanions.app.model.ScreenMetrics
import com.screencompanions.app.model.StageCommand
import com.screencompanions.app.model.VisibilityState
import com.screencompanions.app.state.CompanionRuntimeBus
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Exact 6 breed definitions normalized to real-world meters inside each GLB.
 * Applying one unified world scale keeps all 6 breeds at 100% accurate relative proportions.
 */
enum class DogBreed3D(
    val breedId: String,
    val assetFile: String,
    val displayName: String,
    val withersMeters: Float,
    val baseScale: Float,
    val walkSpeedMps: Float,
    val trotSpeedMps: Float,
    val gallopSpeedMps: Float,
    val jumpHeightM: Float,
    val athleticism: Float,
    val playfulness: Float,
    val laziness: Float,
    val curiosity: Float
) {
    GREY_DANE(
        breedId = "grey_dane",
        assetFile = "dog_grey_dane.glb",
        displayName = "Grey & Tan Great Dane",
        withersMeters = 0.81f,
        baseScale = 1.00f,
        walkSpeedMps = 0.62f,
        trotSpeedMps = 1.15f,
        gallopSpeedMps = 1.95f,
        jumpHeightM = 0.65f,
        athleticism = 0.92f,
        playfulness = 0.85f,
        laziness = 1.25f,
        curiosity = 1.10f
    ),
    BLACK_DANE(
        breedId = "black_dane",
        assetFile = "dog_black_dane.glb",
        displayName = "Black Great Dane",
        withersMeters = 0.78f,
        baseScale = 1.00f,
        walkSpeedMps = 0.60f,
        trotSpeedMps = 1.12f,
        gallopSpeedMps = 1.90f,
        jumpHeightM = 0.64f,
        athleticism = 0.92f,
        playfulness = 0.90f,
        laziness = 1.18f,
        curiosity = 1.05f
    ),
    KANGAL(
        breedId = "kangal",
        assetFile = "dog_kangal.glb",
        displayName = "Anatolian Kangal",
        withersMeters = 0.74f,
        baseScale = 1.00f,
        walkSpeedMps = 0.58f,
        trotSpeedMps = 1.08f,
        gallopSpeedMps = 1.85f,
        jumpHeightM = 0.62f,
        athleticism = 0.95f,
        playfulness = 0.82f,
        laziness = 1.05f,
        curiosity = 1.00f
    ),
    PIT_LAB(
        breedId = "pit_lab",
        assetFile = "dog_pit_lab.glb",
        displayName = "Pitbull-Labrador Mix",
        withersMeters = 0.58f,
        baseScale = 1.00f,
        walkSpeedMps = 0.50f,
        trotSpeedMps = 0.98f,
        gallopSpeedMps = 1.75f,
        jumpHeightM = 0.68f,
        athleticism = 1.10f,
        playfulness = 1.30f,
        laziness = 0.85f,
        curiosity = 1.15f
    ),
    BORDER_COLLIE(
        breedId = "border_collie",
        assetFile = "dog_border_collie.glb",
        displayName = "Chocolate Border Collie",
        withersMeters = 0.53f,
        baseScale = 1.00f,
        walkSpeedMps = 0.48f,
        trotSpeedMps = 0.96f,
        gallopSpeedMps = 1.82f,
        jumpHeightM = 0.74f,
        athleticism = 1.22f,
        playfulness = 1.38f,
        laziness = 0.65f,
        curiosity = 1.30f
    ),
    CHOW(
        breedId = "chow",
        assetFile = "dog_chow.glb",
        displayName = "Smooth-Coat Chow Chow",
        withersMeters = 0.49f,
        baseScale = 1.00f,
        walkSpeedMps = 0.42f,
        trotSpeedMps = 0.82f,
        gallopSpeedMps = 1.45f,
        jumpHeightM = 0.52f,
        athleticism = 0.82f,
        playfulness = 0.76f,
        laziness = 1.35f,
        curiosity = 1.15f
    );

    val isGiant: Boolean get() = withersMeters >= 0.72f
}

/**
 * Exact 32 animation clips & durations (30 FPS) authored inside all 6 breed GLB rigs.
 */
object DogClips3D {
    const val IDLE_ALIVE = "idle_alive"
    const val WALK_CYCLE = "walk_cycle"
    const val TROT_CYCLE = "trot_cycle"
    const val GALLOP_CYCLE = "gallop_cycle"
    const val TURN_STEP_LEFT = "turn_step_left"
    const val TURN_STEP_RIGHT = "turn_step_right"
    const val SKID_STOP = "skid_stop"
    const val JUMP_COIL = "jump_coil"
    const val JUMP_AIR = "jump_air"
    const val JUMP_LAND = "jump_land"
    const val SIT_ALIVE = "sit_alive"
    const val LIE_ALIVE = "lie_alive"
    const val SCRATCH_EAR = "scratch_ear"
    const val BIG_STRETCH = "big_stretch"
    const val SHAKE_OFF = "shake_off"
    const val YAWN = "yawn"
    const val HEAD_TILT = "head_tilt"
    const val BELLY_ROLL = "belly_roll"
    const val SNEEZE = "sneeze"
    const val SNIFF_WALK = "sniff_walk"
    const val CHASE_TAIL = "chase_tail"
    const val STALK_POUNCE = "stalk_pounce"
    const val GLASS_BOOP_LICK = "glass_boop_lick"
    const val DIG_CYCLE = "dig_cycle"
    const val CHEW_BONE = "chew_bone"
    const val PEE_LEG_LIFT = "pee_leg_lift"
    const val BED_DRAG = "bed_drag"
    const val SLEEP_CURLED = "sleep_curled"
    const val PLAY_BOW = "play_bow"
    const val PACK_HOWL = "pack_howl"
    const val BARK_BURST = "bark_burst"
    const val CARRY_TOY_WALK = "carry_toy_walk"

    fun durationSec(clipName: String): Float = when (clipName) {
        IDLE_ALIVE -> 2.00f
        WALK_CYCLE -> 0.80f
        TROT_CYCLE -> 0.60f
        GALLOP_CYCLE -> 0.53f
        TURN_STEP_LEFT -> 0.73f
        TURN_STEP_RIGHT -> 0.73f
        SKID_STOP -> 0.60f
        JUMP_COIL -> 0.40f
        JUMP_AIR -> 0.53f
        JUMP_LAND -> 0.47f
        SIT_ALIVE -> 2.00f
        LIE_ALIVE -> 2.00f
        SCRATCH_EAR -> 1.33f
        BIG_STRETCH -> 1.60f
        SHAKE_OFF -> 1.00f
        YAWN -> 1.40f
        HEAD_TILT -> 1.60f
        BELLY_ROLL -> 1.67f
        SNEEZE -> 0.87f
        SNIFF_WALK -> 0.93f
        CHASE_TAIL -> 1.20f
        STALK_POUNCE -> 1.47f
        GLASS_BOOP_LICK -> 1.87f
        DIG_CYCLE -> 0.60f
        CHEW_BONE -> 1.20f
        PEE_LEG_LIFT -> 1.33f
        BED_DRAG -> 0.80f
        SLEEP_CURLED -> 2.00f
        PLAY_BOW -> 1.07f
        PACK_HOWL -> 1.80f
        BARK_BURST -> 0.73f
        CARRY_TOY_WALK -> 0.80f
        else -> 1.00f
    }

    fun isLoopDefault(clipName: String): Boolean = when (clipName) {
        IDLE_ALIVE,
        WALK_CYCLE,
        TROT_CYCLE,
        GALLOP_CYCLE,
        SIT_ALIVE,
        LIE_ALIVE,
        SCRATCH_EAR,
        HEAD_TILT,
        BELLY_ROLL,
        SNIFF_WALK,
        CHASE_TAIL,
        DIG_CYCLE,
        CHEW_BONE,
        BED_DRAG,
        SLEEP_CURLED,
        PLAY_BOW,
        CARRY_TOY_WALK -> true
        else -> false
    }
}

object DogPropAssets3D {
    const val BED = "prop_dog_bed.glb"
    const val TENNIS_BALL = "prop_tennis_ball.glb"
    const val DOG_BONE = "prop_dog_bone.glb"
    const val SQUEAKY_PLUSH = "prop_squeaky_plush.glb"
    const val ROPE_TUG = "prop_rope_tug.glb"
    const val BUTTERFLY = "prop_butterfly.glb"
}

private enum class DogMission3D {
    ROAM,
    SIT_REST,
    LIE_REST,
    SNIFF_EXPLORE,
    FETCH_CARRY_TOY,
    TUG_WAR,
    DRAG_BED,
    MARK_SPOT,
    GLASS_BOOP_LICK,
    CHASE_BUTTERFLY,
    ICON_PARKOUR,
    EDGE_PEEK,
    ZOOMIES,
    CHASE_TAIL,
    SCRATCH_EAR,
    BIG_STRETCH,
    SHAKE_OFF,
    YAWN,
    HEAD_TILT,
    BELLY_ROLL,
    SNEEZE,
    DIG_HOLE,
    CHEW_BONE,
    CUDDLE_NAP,
    PACK_HOWL,
    KEEP_AWAY,
    PLAY_TAG,
    LEAVE_SCREEN
}

private enum class PropSlotKind(val id: String, val assetFile: String) {
    BED("dog_bed", DogPropAssets3D.BED),
    TENNIS_BALL("tennis_ball", DogPropAssets3D.TENNIS_BALL),
    DOG_BONE("dog_bone", DogPropAssets3D.DOG_BONE),
    SQUEAKY_PLUSH("squeaky_plush", DogPropAssets3D.SQUEAKY_PLUSH),
    ROPE_TUG("rope_tug", DogPropAssets3D.ROPE_TUG),
    BUTTERFLY("butterfly", DogPropAssets3D.BUTTERFLY)
}

/**
 * Full 3D canine pack simulation, Pixar-grade multi-behavior AI director, 3D prop physics,
 * and 2D VFX emitter driving [DogPack3DRenderBridge] and [DogPackVfxOverlay].
 */
class DogPack3DController {

    private class DogAgent3D(
        val breed: DogBreed3D,
        val index: Int
    ) {
        var active: Boolean = false
        var mission: DogMission3D = DogMission3D.ROAM
        var lastMission: DogMission3D = DogMission3D.ROAM
        var subStep: Int = 0
        var missionTimer: Float = 0f
        var phaseTimer: Float = 0f

        // 3D world transform (Y-up meters, +Z toward camera, yaw 0° = facing +Z camera, +90° = +X right)
        var x: Float = 0f
        var y: Float = 0f
        var z: Float = 0f
        var yawDeg: Float = 90f
        var pitchDeg: Float = 0f
        var rollDeg: Float = 0f
        var vx: Float = 0f
        var vy: Float = 0f
        var vz: Float = 0f
        var onGround: Boolean = true
        var groundY: Float = 0f

        // Smooth depth lane management (Z in [-0.35, +0.35] normally)
        var homeLaneZ: Float = 0f
        var targetX: Float = 0f
        var targetZ: Float = 0f
        var lanePassBiasZ: Float = 0f

        // Real stepping turn state (ZERO instant snapping, ZERO lazy-Susan spin!)
        var turnRemainingSec: Float = 0f
        var turnDurationSec: Float = 0.65f
        var turnStartYaw: Float = 90f
        var turnTargetYaw: Float = 90f

        // Braking skid state
        var skidTimer: Float = 0f

        // Ballistic jump state (for Icon Parkour, Butterfly hops, Toss-Catch leaps)
        var jumpCoilTimer: Float = 0f
        var jumpLandTimer: Float = 0f
        var jumpFlightDuration: Float = 0.65f
        var jumpFlightElapsed: Float = 0f
        var jumpStartX: Float = 0f
        var jumpStartY: Float = 0f
        var jumpStartZ: Float = 0f
        var jumpEndX: Float = 0f
        var jumpEndY: Float = 0f
        var jumpEndZ: Float = 0f
        var jumpPeakY: Float = 0f
        var inBallisticJump: Boolean = false

        // Animation clip + cross-fade state
        var clipName: String = DogClips3D.IDLE_ALIVE
        var clipTimeSec: Float = 0f
        var clipLoop: Boolean = true
        var clipRate: Float = 1f
        var prevClipName: String = ""
        var prevClipTimeSec: Float = 0f
        var crossFadeDuration: Float = 0.22f
        var crossFadeElapsed: Float = 0.22f

        // Smooth 3D head/eye look-at point
        var lookAtX: Float = 0f
        var lookAtY: Float = 0.45f
        var lookAtZ: Float = 1.5f
        var desiredLookX: Float = 0f
        var desiredLookY: Float = 0.45f
        var desiredLookZ: Float = 1.5f
        var cameraGlanceTimer: Float = 0f

        // Social, prop & parkour bindings
        var partnerIdx: Int = -1
        var propKind: PropSlotKind? = null
        var inBed: Boolean = false
        var onIconLedge: Boolean = false
        var perchLedgeId: String = ""
        var perchWorldX: Float = 0f
        var perchWorldY: Float = 0f
        var perchWorldZ: Float = 0.04f

        // Behavior-specific sub-timers
        var vfxEmitClock: Float = 0f
        var vfxVariantCounter: Int = 0
        var zoomieLapsLeft: Int = 0
        var peekSide: Float = -1f
        var boopStamped: Boolean = false
        var howlDelaySec: Float = 0f
        var tossDone: Boolean = false
        var bedTargetX: Float = 0f
        var bedTargetZ: Float = -0.20f

        fun playClip(
            newClip: String,
            loop: Boolean = DogClips3D.isLoopDefault(newClip),
            fadeSec: Float = 0.22f,
            restartIfSame: Boolean = false,
            rate: Float = 1f
        ) {
            clipRate = rate
            if (newClip == clipName && !restartIfSame) {
                clipLoop = loop
                return
            }
            prevClipName = clipName
            prevClipTimeSec = clipTimeSec
            clipName = newClip
            clipTimeSec = 0f
            clipLoop = loop
            crossFadeDuration = fadeSec.coerceAtLeast(0.06f)
            crossFadeElapsed = 0f
        }

        fun advanceAnimation(dt: Float) {
            val dur = DogClips3D.durationSec(clipName).coerceAtLeast(0.1f)
            val prevDur = if (prevClipName.isNotEmpty()) DogClips3D.durationSec(prevClipName).coerceAtLeast(0.1f) else 1f
            clipTimeSec += dt * clipRate
            if (clipLoop) {
                clipTimeSec %= dur
                if (clipTimeSec < 0f) clipTimeSec += dur
            } else {
                clipTimeSec = min(clipTimeSec, dur)
            }

            if (prevClipName.isNotEmpty()) {
                prevClipTimeSec = (prevClipTimeSec + dt) % prevDur
                crossFadeElapsed += dt
                if (crossFadeElapsed >= crossFadeDuration) {
                    prevClipName = ""
                    prevClipTimeSec = 0f
                    crossFadeElapsed = crossFadeDuration
                }
            }
        }

        fun crossFadeAlpha(): Float {
            if (prevClipName.isEmpty() || crossFadeDuration <= 0.001f) return 1f
            return (crossFadeElapsed / crossFadeDuration).coerceIn(0f, 1f)
        }
    }

    private class PropActor3D(val kind: PropSlotKind) {
        var active: Boolean = false
        var x: Float = 0f
        var y: Float = 0f
        var z: Float = 0f
        var vx: Float = 0f
        var vy: Float = 0f
        var vz: Float = 0f
        var yawDeg: Float = 0f
        var pitchDeg: Float = 0f
        var rollDeg: Float = 0f
        var scaleBoost: Float = 1f
        var squashPulse: Float = 0f
        var animTimeSec: Float = 0f

        var attachDogIdx: Int = -1
        var attachBoneName: String = ""
        var localOffsetX: Float = 0f
        var localOffsetY: Float = 0f
        var localOffsetZ: Float = 0f

        var spanFromDogIdx: Int = -1
        var spanToDogIdx: Int = -1

        var idleSec: Float = 0f
        var flightClock: Float = 0f
        var flightDuration: Float = 12f
        var exiting: Boolean = false

        fun clearAttachments() {
            attachDogIdx = -1
            attachBoneName = ""
            localOffsetX = 0f
            localOffsetY = 0f
            localOffsetZ = 0f
            spanFromDogIdx = -1
            spanToDogIdx = -1
        }
    }

    val vfxOverlay = DogPackVfxOverlay()

    private val dogs = Array(DogBreed3D.values().size) { idx -> DogAgent3D(DogBreed3D.values()[idx], idx) }
    private val props = Array(PropSlotKind.values().size) { idx -> PropActor3D(PropSlotKind.values()[idx]) }

    private val dogTransformsScratch = ArrayList<Dog3DTransform>(6)
    private val propStatesScratch = ArrayList<Prop3DState>(6)

    private var bridge: DogPack3DRenderBridge? = null
    private var initialized: Boolean = false
    private var motionDemandHeld: Boolean = false

    private var worldHalfWidth: Float = 1.45f
    private var floorWorldY: Float = 0f
    private var unifiedScale: Float = 0.78f
    private var lastDensity: Float = 2.75f
    private var lastScreenW: Float = 1080f
    private var lastScreenH: Float = 2340f
    private var lastFloorPx: Float = 2160f

    private var desiredConcurrentDogs: Int = DEFAULT_CONCURRENT_DOGS
    private var showcaseTimerSec: Float = 0f
    private var rosterRotateTimerSec: Float = 42f
    private var butterflyCooldownSec: Float = 14f
    private var glassBoopCooldownSec: Float = 16f
    private var socialEventCooldownSec: Float = 12f
    private var iconParkourCooldownSec: Float = 10f
    private var shakeReactCooldownSec: Float = 0f
    private var bedCooldownSec: Float = 8f
    private var toySpawnCooldownSec: Float = 4f
    private var lastPackEventSec: Float = 0f

    fun attachRenderBridge(renderBridge: DogPack3DRenderBridge?) {
        if (bridge === renderBridge) return
        bridge?.setActive(false)
        bridge = renderBridge
        renderBridge?.setActive(initialized)
        if (renderBridge != null) {
            refreshWorldScaleMetrics(lastScreenW, lastScreenH, lastFloorPx, lastDensity, CompanionRuntimeBus.effectiveCharacterScale)
        }
    }

    fun hasRenderBridge(): Boolean = bridge != null

    fun onHiddenReset() {
        initialized = false
        showcaseTimerSec = 0f
        desiredConcurrentDogs = DEFAULT_CONCURRENT_DOGS
        for (d in dogs) {
            d.active = false
            d.inBed = false
            d.onIconLedge = false
            d.inBallisticJump = false
            d.partnerIdx = -1
            d.propKind = null
            d.turnRemainingSec = 0f
            d.skidTimer = 0f
        }
        for (p in props) {
            p.active = false
            p.clearAttachments()
        }
        vfxOverlay.reset()
        bridge?.updateScene(emptyList(), emptyList(), floorWorldY)
        bridge?.setActive(false)
        releaseMotionSensorDemand()
    }

    fun handleCustomCommand(
        command: StageCommand,
        metrics: ScreenMetrics,
        scale: Float
    ): Boolean {
        if (command !is StageCommand.TriggerDogPackAll) return false
        updateMetricsAndScale(metrics, scale)
        launchFullPackShowcase()
        return true
    }

    fun update(dt: Float, metrics: ScreenMetrics, scale: Float) {
        val cdt = dt.coerceIn(0.001f, 0.045f)
        updateMetricsAndScale(metrics, scale)

        val activeBridge = bridge
        if (!motionDemandHeld) {
            CompanionRuntimeBus.setMotionSensorDemand(MOTION_SOURCE_KEY, true)
            motionDemandHeld = true
        }
        activeBridge?.setActive(true)

        if (!initialized) {
            initializeNaturalPack()
            initialized = true
        }

        // Tick global director cooldowns
        lastPackEventSec += cdt
        if (showcaseTimerSec > 0f) {
            showcaseTimerSec = max(0f, showcaseTimerSec - cdt)
            if (showcaseTimerSec <= 0f) {
                desiredConcurrentDogs = DEFAULT_CONCURRENT_DOGS
            }
        }
        if (butterflyCooldownSec > 0f) butterflyCooldownSec = max(0f, butterflyCooldownSec - cdt)
        if (glassBoopCooldownSec > 0f) glassBoopCooldownSec = max(0f, glassBoopCooldownSec - cdt)
        if (socialEventCooldownSec > 0f) socialEventCooldownSec = max(0f, socialEventCooldownSec - cdt)
        if (iconParkourCooldownSec > 0f) iconParkourCooldownSec = max(0f, iconParkourCooldownSec - cdt)
        if (shakeReactCooldownSec > 0f) shakeReactCooldownSec = max(0f, shakeReactCooldownSec - cdt)
        if (bedCooldownSec > 0f) bedCooldownSec = max(0f, bedCooldownSec - cdt)
        if (toySpawnCooldownSec > 0f) toySpawnCooldownSec = max(0f, toySpawnCooldownSec - cdt)

        // Subtle phone shake reaction
        handlePhoneShakeReaction()

        // Manage active pack roster & natural breed rotation
        managePackRoster(cdt)

        // Update 3D props (ball roll from phone tilt, butterfly flight, rope span, bone/plush/bed)
        updateProps(cdt)

        // Update every active dog's AI, locomotion, turning, jump arcs & animation cross-fade
        for (i in dogs.indices) {
            val dog = dogs[i]
            if (!dog.active) continue
            updateDog(dog, cdt)
        }

        // Smooth multi-dog Z depth-lane separation so 3-6 dogs glide cleanly past each other
        resolveDepthLanePassing(cdt)

        // Update 2D VFX overlay particles & decals
        vfxOverlay.setFloorWorldY(floorWorldY)
        vfxOverlay.update(cdt)

        // Push complete 3D transform & prop snapshot to Filament bridge
        if (activeBridge != null) {
            pushSceneToBridge(activeBridge)
        }
    }

    fun drawOverlay(canvas: Canvas, density: Float) {
        val activeBridge = bridge ?: return
        vfxOverlay.draw(canvas, activeBridge, density)
    }

    // ---- METRICS & SCALE CALIBRATION ----

    private fun updateMetricsAndScale(metrics: ScreenMetrics, effectiveScale: Float) {
        lastScreenW = metrics.widthPx.toFloat().coerceAtLeast(360f)
        lastScreenH = metrics.heightPx.toFloat().coerceAtLeast(640f)
        lastFloorPx = metrics.floorY.coerceAtLeast(lastScreenH * 0.72f)
        lastDensity = metrics.density.coerceAtLeast(1f)
        refreshWorldScaleMetrics(lastScreenW, lastScreenH, lastFloorPx, lastDensity, effectiveScale)
    }

    private fun refreshWorldScaleMetrics(
        screenW: Float,
        screenH: Float,
        floorPx: Float,
        density: Float,
        effectiveScale: Float
    ) {
        val b = bridge
        val hw = b?.getScreenWorldHalfWidth()?.takeIf { it.isFinite() && it > 0.35f } ?: 1.45f
        worldHalfWidth = hw.coerceIn(0.75f, 4.5f)
        floorWorldY = 0f

        // CompanionStageView passes effectiveScale = characterScale * BASE_SIZE_MULTIPLIER (1.5f)
        val userScale = (effectiveScale / CompanionRuntimeBus.BASE_SIZE_MULTIPLIER).coerceIn(0.65f, 2.2f)
        val refHalfW = worldHalfWidth.coerceIn(0.95f, 1.65f)
        val baseWorldScale = (refHalfW / 1.45f) * 0.78f
        unifiedScale = (baseWorldScale * userScale).coerceIn(0.38f, 1.85f)
        val _unusedW = screenW
        val _unusedH = screenH
        val _unusedF = floorPx
        val _unusedD = density
    }

    private fun energyFactor(): Float = CompanionRuntimeBus.activityEnergy.value.coerceIn(0.55f, 1.85f)

    private fun releaseMotionSensorDemand() {
        if (motionDemandHeld) {
            CompanionRuntimeBus.setMotionSensorDemand(MOTION_SOURCE_KEY, false)
            motionDemandHeld = false
        }
    }

    // ---- PACK INITIALIZATION, SHOWCASE & ROSTER ----

    private fun initializeNaturalPack() {
        desiredConcurrentDogs = DEFAULT_CONCURRENT_DOGS
        for (d in dogs) d.active = false
        for (p in props) {
            p.active = false
            p.clearAttachments()
        }

        // Start with 3 varied breeds: 1 giant + 2 medium/small entering smoothly from both edges
        val giantIdx = Random.nextInt(0, 3) // grey_dane, black_dane, kangal
        val medPool = intArrayOf(3, 4, 5)
        val skipMed = Random.nextInt(3)
        val starters = ArrayList<Int>(3)
        starters.add(giantIdx)
        for (k in 0..2) if (k != skipMed) starters.add(medPool[k])

        val lanes = floatArrayOf(-0.24f, 0.04f, 0.26f)
        for (k in starters.indices) {
            val dog = dogs[starters[k]]
            val entrySide = if (k % 2 == 0) -1f else 1f
            spawnDogAtEdge(dog, side = entrySide, laneZ = lanes[k])
            dog.targetX = when (k) {
                0 -> -worldHalfWidth * 0.34f
                1 -> worldHalfWidth * 0.32f
                else -> worldHalfWidth * 0.04f
            }
            dog.targetZ = lanes[k]
            dog.mission = DogMission3D.ROAM
            dog.missionTimer = 6.5f + k * 1.8f
        }

        // Drop a friendly tennis ball onto the floor so play can kick off organically
        spawnLooseProp(PropSlotKind.TENNIS_BALL, x = worldHalfWidth * 0.12f, y = 0.45f * unifiedScale, z = 0.06f)
        rosterRotateTimerSec = 38f + Random.nextFloat() * 16f
    }

    /**
     * Full 3D Pixar Pack Showcase triggered by MainActivity's "Summon Dogs" button:
     * Brings all 6 distinct breeds onto stage at true relative proportions with coordinated
     * Tug-of-War, Butterfly Chase, Fetch/Toss, Bed Drag/Nap, and Screen-Glass Nose Boop!
     */
    private fun launchFullPackShowcase() {
        initialized = true
        desiredConcurrentDogs = 6
        showcaseTimerSec = 42f
        vfxOverlay.reset()

        for (d in dogs) {
            d.active = false
            d.inBed = false
            d.onIconLedge = false
            d.inBallisticJump = false
            d.partnerIdx = -1
            d.propKind = null
        }
        for (p in props) {
            p.active = false
            p.clearAttachments()
        }

        val lanes = floatArrayOf(-0.30f, -0.18f, -0.04f, 0.10f, 0.22f, 0.32f)
        for (i in dogs.indices) {
            val side = if (i % 2 == 0) -1f else 1f
            spawnDogAtEdge(dogs[i], side = side, laneZ = lanes[i])
        }

        // Pair 1 (Pit-Lab & Border Collie): Live 3D Tug-of-War spanning BiteAnchors!
        assignTugWarMission(dogs[3], dogs[4])

        // Pair 2 (Grey Dane & Chow): 3D Butterfly chase!
        spawnButterfly()
        assignButterflyChaseMission(dogs[0])
        assignButterflyChaseMission(dogs[5])

        // Dog 3 (Black Dane): Mouth-gripped quilted dog bed drag!
        assignDragBedMission(dogs[1])

        // Dog 4 (Kangal): Trots forward for a cute screen-glass nose boop & tongue lick!
        assignGlassBoopMission(dogs[2])
    }

    private fun spawnDogAtEdge(dog: DogAgent3D, side: Float, laneZ: Float) {
        val margin = 0.52f * unifiedScale
        dog.active = true
        dog.x = if (side < 0f) -(worldHalfWidth + margin) else (worldHalfWidth + margin)
        dog.y = floorWorldY
        dog.groundY = floorWorldY
        dog.z = laneZ.coerceIn(LANE_MIN_Z, LANE_MAX_Z)
        dog.homeLaneZ = dog.z
        dog.lanePassBiasZ = 0f
        dog.yawDeg = if (side < 0f) 90f else -90f
        dog.pitchDeg = 0f
        dog.rollDeg = 0f
        dog.vx = 0f
        dog.vy = 0f
        dog.vz = 0f
        dog.onGround = true
        dog.inBed = false
        dog.onIconLedge = false
        dog.inBallisticJump = false
        dog.turnRemainingSec = 0f
        dog.skidTimer = 0f
        dog.jumpCoilTimer = 0f
        dog.jumpLandTimer = 0f
        dog.partnerIdx = -1
        dog.propKind = null
        dog.subStep = 0
        dog.phaseTimer = 0f
        dog.vfxEmitClock = 0f
        dog.boopStamped = false
        dog.tossDone = false

        dog.targetX = pickSpacedTargetX(dog.index, dog.x, minStep = worldHalfWidth * 0.45f)
        dog.targetZ = dog.homeLaneZ
        dog.mission = DogMission3D.ROAM
        dog.missionTimer = 7.5f + Random.nextFloat() * 4f
        dog.playClip(DogClips3D.TROT_CYCLE, loop = true, fadeSec = 0.12f, restartIfSame = true)
        dog.lookAtX = dog.targetX
        dog.lookAtY = dog.breed.withersMeters * unifiedScale * 0.95f
        dog.lookAtZ = dog.z + 0.35f
        dog.desiredLookX = dog.lookAtX
        dog.desiredLookY = dog.lookAtY
        dog.desiredLookZ = dog.lookAtZ
    }

    private fun managePackRoster(dt: Float) {
        rosterRotateTimerSec -= dt
        if (rosterRotateTimerSec > 0f) return
        rosterRotateTimerSec = 36f + Random.nextFloat() * 18f

        var activeCount = 0
        for (d in dogs) if (d.active) activeCount++

        if (activeCount < desiredConcurrentDogs) {
            val offIdx = pickRandomOffscreenDogIndex()
            if (offIdx >= 0) {
                val lane = pickLeastCrowdedLaneZ()
                spawnDogAtEdge(dogs[offIdx], side = if (Random.nextBoolean()) -1f else 1f, laneZ = lane)
            }
        } else if (activeCount > desiredConcurrentDogs || (showcaseTimerSec <= 0f && Random.nextFloat() < 0.55f)) {
            // Calmly escort one free roaming/resting dog offscreen so fresh breeds rotate in
            val start = Random.nextInt(dogs.size)
            for (k in dogs.indices) {
                val d = dogs[(start + k) % dogs.size]
                if (d.active && d.onGround && !d.inBed && !d.onIconLedge && d.partnerIdx < 0 &&
                    (d.mission == DogMission3D.ROAM || d.mission == DogMission3D.SIT_REST || d.mission == DogMission3D.LIE_REST)
                ) {
                    releaseDogProp(d)
                    d.mission = DogMission3D.LEAVE_SCREEN
                    d.subStep = 0
                    val exitLeft = d.x < 0f
                    d.targetX = if (exitLeft) -(worldHalfWidth + 0.72f * unifiedScale) else (worldHalfWidth + 0.72f * unifiedScale)
                    d.targetZ = d.homeLaneZ
                    d.missionTimer = 14f
                    break
                }
            }
        }
    }

    private fun pickRandomOffscreenDogIndex(): Int {
        val start = Random.nextInt(dogs.size)
        for (k in dogs.indices) {
            val idx = (start + k) % dogs.size
            if (!dogs[idx].active) return idx
        }
        return -1
    }

    private fun pickLeastCrowdedLaneZ(): Float {
        val candidates = floatArrayOf(-0.32f, -0.16f, 0.0f, 0.16f, 0.32f)
        var bestLane = 0f
        var bestClearance = -1f
        for (lane in candidates) {
            var minDist = 10f
            for (d in dogs) {
                if (d.active) minDist = min(minDist, abs(d.z - lane))
            }
            if (minDist > bestClearance) {
                bestClearance = minDist
                bestLane = lane
            }
        }
        return bestLane
    }

    // ---- SUBTLE PHONE SHAKE REACTION ----

    private fun handlePhoneShakeReaction() {
        if (shakeReactCooldownSec > 0f) return
        val shake = CompanionRuntimeBus.motionTurbulenceIntensity
        if (shake < 0.58f) return

        shakeReactCooldownSec = 5.2f
        for (d in dogs) {
            if (!d.active || !d.onGround || d.inBallisticJump || d.onIconLedge) continue
            when (d.mission) {
                DogMission3D.CUDDLE_NAP,
                DogMission3D.LIE_REST -> {
                    d.inBed = false
                    d.partnerIdx = -1
                    d.mission = if (Random.nextBoolean()) DogMission3D.HEAD_TILT else DogMission3D.BIG_STRETCH
                    d.subStep = 0
                    d.phaseTimer = 0f
                    d.missionTimer = 2.4f
                }
                DogMission3D.ROAM,
                DogMission3D.SIT_REST,
                DogMission3D.SNIFF_EXPLORE -> {
                    d.mission = if (Random.nextBoolean()) DogMission3D.SHAKE_OFF else DogMission3D.HEAD_TILT
                    d.subStep = 0
                    d.phaseTimer = 0f
                    d.missionTimer = if (d.mission == DogMission3D.SHAKE_OFF) 1.35f else 2.2f
                    d.cameraGlanceTimer = 2.0f
                }
                else -> Unit
            }
        }
    }

    // ---- CORE PER-DOG UPDATE ----

    private fun updateDog(dog: DogAgent3D, dt: Float) {
        dog.phaseTimer += dt
        dog.missionTimer -= dt
        if (dog.cameraGlanceTimer > 0f) dog.cameraGlanceTimer = max(0f, dog.cameraGlanceTimer - dt)
        if (dog.skidTimer > 0f) dog.skidTimer = max(0f, dog.skidTimer - dt)

        // Ensure perched dog hops down immediately if user leaves Home Screen
        if (dog.onIconLedge && CompanionRuntimeBus.visibilityState.value != VisibilityState.ACTIVE_HOME) {
            if (dog.mission == DogMission3D.ICON_PARKOUR && dog.subStep < 3) {
                dog.subStep = 3
                dog.phaseTimer = 0f
            }
        }

        // Handle active jump landing recovery
        if (dog.jumpLandTimer > 0f) {
            dog.jumpLandTimer = max(0f, dog.jumpLandTimer - dt)
            dog.vx *= exp(-11f * dt)
            dog.vz *= exp(-11f * dt)
            dog.pitchDeg *= exp(-12f * dt)
            dog.playClip(DogClips3D.JUMP_LAND, loop = false, fadeSec = 0.12f)
            dog.advanceAnimation(dt)
            updateLookAtSmooth(dog, dt)
            return
        }

        // Handle active ballistic jump flight (Icon Parkour, Butterfly hop, Ball catch leap)
        if (dog.inBallisticJump) {
            updateBallisticJumpFlight(dog, dt)
            dog.advanceAnimation(dt)
            updateLookAtSmooth(dog, dt)
            return
        }

        // Handle pre-jump coil anticipation
        if (dog.jumpCoilTimer > 0f) {
            dog.jumpCoilTimer = max(0f, dog.jumpCoilTimer - dt)
            dog.vx *= exp(-12f * dt)
            dog.vz *= exp(-12f * dt)
            dog.playClip(DogClips3D.JUMP_COIL, loop = false, fadeSec = 0.14f)
            if (dog.jumpCoilTimer <= 0f) {
                dog.inBallisticJump = true
                dog.onGround = false
                dog.onIconLedge = false
                dog.jumpFlightElapsed = 0f
                dog.playClip(DogClips3D.JUMP_AIR, loop = false, fadeSec = 0.10f, restartIfSame = true)
            }
            dog.advanceAnimation(dt)
            updateLookAtSmooth(dog, dt)
            return
        }

        // Default look-at straight ahead unless overridden by mission
        val headH = dog.breed.withersMeters * unifiedScale * 1.05f
        val yawRad = degToRad(dog.yawDeg)
        dog.desiredLookX = dog.x + sin(yawRad) * 1.2f
        dog.desiredLookY = dog.y + headH
        dog.desiredLookZ = dog.z + cos(yawRad) * 1.2f

        // Execute mission state machine
        when (dog.mission) {
            DogMission3D.ROAM -> updateRoam(dog, dt)
            DogMission3D.SIT_REST -> updateSitRest(dog, dt)
            DogMission3D.LIE_REST -> updateLieRest(dog, dt)
            DogMission3D.SNIFF_EXPLORE -> updateSniffExplore(dog, dt)
            DogMission3D.FETCH_CARRY_TOY -> updateFetchCarryToy(dog, dt)
            DogMission3D.TUG_WAR -> updateTugWar(dog, dt)
            DogMission3D.DRAG_BED -> updateDragBed(dog, dt)
            DogMission3D.MARK_SPOT -> updateMarkSpot(dog, dt)
            DogMission3D.GLASS_BOOP_LICK -> updateGlassBoopLick(dog, dt)
            DogMission3D.CHASE_BUTTERFLY -> updateChaseButterfly(dog, dt)
            DogMission3D.ICON_PARKOUR -> updateIconParkour(dog, dt)
            DogMission3D.EDGE_PEEK -> updateEdgePeek(dog, dt)
            DogMission3D.ZOOMIES -> updateZoomies(dog, dt)
            DogMission3D.CHASE_TAIL -> updateChaseTail(dog, dt)
            DogMission3D.SCRATCH_EAR -> updateSimpleTimedClip(dog, dt, DogClips3D.SCRATCH_EAR, loop = true)
            DogMission3D.BIG_STRETCH -> updateSimpleTimedClip(dog, dt, DogClips3D.BIG_STRETCH, loop = false)
            DogMission3D.SHAKE_OFF -> updateShakeOff(dog, dt)
            DogMission3D.YAWN -> updateSimpleTimedClip(dog, dt, DogClips3D.YAWN, loop = false)
            DogMission3D.HEAD_TILT -> updateHeadTilt(dog, dt)
            DogMission3D.BELLY_ROLL -> updateSimpleTimedClip(dog, dt, DogClips3D.BELLY_ROLL, loop = true)
            DogMission3D.SNEEZE -> updateSneeze(dog, dt)
            DogMission3D.DIG_HOLE -> updateDigHole(dog, dt)
            DogMission3D.CHEW_BONE -> updateChewBone(dog, dt)
            DogMission3D.CUDDLE_NAP -> updateCuddleNap(dog, dt)
            DogMission3D.PACK_HOWL -> updatePackHowl(dog, dt)
            DogMission3D.KEEP_AWAY -> updateKeepAway(dog, dt)
            DogMission3D.PLAY_TAG -> updatePlayTag(dog, dt)
            DogMission3D.LEAVE_SCREEN -> updateLeaveScreen(dog, dt)
        }

        // Occasional natural glance toward the viewer while roaming/resting
        if (dog.cameraGlanceTimer > 0f && dog.mission != DogMission3D.CUDDLE_NAP) {
            dog.desiredLookX = dog.x
            dog.desiredLookY = dog.y + headH * 1.12f
            dog.desiredLookZ = dog.z + 2.4f
        } else if (butterflyProp().active && !butterflyProp().exiting &&
            (dog.mission == DogMission3D.ROAM || dog.mission == DogMission3D.SIT_REST || dog.mission == DogMission3D.HEAD_TILT)
        ) {
            val bf = butterflyProp()
            dog.desiredLookX = bf.x
            dog.desiredLookY = bf.y
            dog.desiredLookZ = bf.z
        }

        // Ground height clamping (when not in ballistic jump or sneeze micro-hop)
        if (dog.onGround && dog.mission != DogMission3D.SNEEZE) {
            dog.groundY = when {
                dog.onIconLedge -> dog.perchWorldY
                dog.inBed -> floorWorldY + 0.055f * unifiedScale
                else -> floorWorldY
            }
            dog.y += (dog.groundY - dog.y) * min(1f, dt * 14f)
            dog.pitchDeg *= exp(-10f * dt)
            dog.rollDeg *= exp(-10f * dt)
        }

        // Soft on-screen X clamping for active non-exiting/non-peeking dogs
        val allowOffscreen = dog.mission == DogMission3D.LEAVE_SCREEN ||
            dog.mission == DogMission3D.EDGE_PEEK ||
            (dog.mission == DogMission3D.DRAG_BED && dog.subStep == 0)
        if (!allowOffscreen) {
            val pad = 0.24f * unifiedScale
            val maxX = max(0.35f, worldHalfWidth - pad)
            if (abs(dog.x) <= maxX + 0.35f) {
                dog.x = dog.x.coerceIn(-maxX, maxX)
            }
        }

        // Advance animation clock & smooth look-at
        dog.advanceAnimation(dt)
        updateLookAtSmooth(dog, dt)
    }

    // ---- LOCOMOTION, STEPPING TURNS & BALLISTIC JUMPS ----

    /**
     * Smooth, speed-matched canine locomotion with real stepping turns (`turn_step_left`/`turn_step_right`),
     * braking `skid_stop` from gallop, and S-curve arrival deceleration.
     * Returns true when arrived within [arrivalDist].
     */
    private fun steerTo(
        dog: DogAgent3D,
        tx: Float,
        tz: Float,
        desiredSpeedMps: Float,
        dt: Float,
        walkClip: String = DogClips3D.WALK_CYCLE,
        trotClip: String = DogClips3D.TROT_CYCLE,
        gallopClip: String = DogClips3D.GALLOP_CYCLE,
        arrivalDist: Float = 0.14f
    ): Boolean {
        val effZ = (tz + dog.lanePassBiasZ).coerceIn(
            if (dog.mission == DogMission3D.GLASS_BOOP_LICK) -0.40f else LANE_MIN_Z,
            if (dog.mission == DogMission3D.GLASS_BOOP_LICK) 1.42f else LANE_MAX_Z
        )
        val dx = tx - dog.x
        val dz = effZ - dog.z
        val dist = hypot(dx, dz)

        if (dist <= arrivalDist) {
            brakeToStop(dog, dt)
            return true
        }

        val targetYaw = radToDeg(atan2(dx, dz))
        val deltaYaw = normalizeAngleDeg(targetYaw - dog.yawDeg)

        // 1. Mid-stepping-turn: keep paws planted while smoothly stepping through the turn clip!
        if (dog.turnRemainingSec > 0f) {
            stepActiveTurn(dog, dt)
            return false
        }

        val currentSpeed = hypot(dog.vx, dog.vz)
        val scaledWalk = dog.breed.walkSpeedMps * unifiedScale * energyFactor()
        val scaledTrot = dog.breed.trotSpeedMps * unifiedScale * energyFactor()
        val scaledGallop = dog.breed.gallopSpeedMps * unifiedScale * energyFactor()

        // 2. Active skid stop deceleration
        if (dog.skidTimer > 0f) {
            dog.vx *= exp(-7.5f * dt)
            dog.vz *= exp(-7.5f * dt)
            dog.x += dog.vx * dt
            dog.z += dog.vz * dt
            dog.playClip(DogClips3D.SKID_STOP, loop = false, fadeSec = 0.14f)
            return false
        }

        // 3. Large heading reversal (> 60°): brake (or skid from gallop) then trigger stepping turn!
        if (abs(deltaYaw) > 60f) {
            if (currentSpeed > scaledTrot * 1.12f) {
                dog.skidTimer = 0.44f
                dog.playClip(DogClips3D.SKID_STOP, loop = false, fadeSec = 0.14f, restartIfSame = true)
                vfxOverlay.spawnDustPuff(dog.x, dog.y, dog.z, dirX = if (dog.vx >= 0f) 1f else -1f, intensity = 1.25f)
                return false
            }
            if (currentSpeed > 0.24f * unifiedScale) {
                dog.vx *= exp(-10f * dt)
                dog.vz *= exp(-10f * dt)
                dog.x += dog.vx * dt
                dog.z += dog.vz * dt
                dog.playClip(walkClip, loop = true, fadeSec = 0.18f, rate = 0.8f)
                return false
            }
            initiateSteppingTurn(dog, targetYaw)
            return false
        }

        // 4. Smooth curved steering (<= 60°) + S-curve arrival deceleration
        val maxYawStep = 170f * dt
        val yawStep = deltaYaw.coerceIn(-maxYawStep, maxYawStep)
        dog.yawDeg = normalizeAngleDeg(dog.yawDeg + yawStep)

        val decelZone = 0.44f * unifiedScale
        val arrivalFactor = if (dist < decelZone) (0.34f + 0.66f * (dist / decelZone)).coerceIn(0.34f, 1f) else 1f
        val turnSlowdown = cos(degToRad(deltaYaw * 0.85f)).coerceIn(0.45f, 1f)
        val targetSpd = desiredSpeedMps * arrivalFactor * turnSlowdown

        val fwdRad = degToRad(dog.yawDeg)
        val desiredVx = sin(fwdRad) * targetSpd
        val desiredVz = cos(fwdRad) * targetSpd
        val accelAlpha = (1f - exp(-8.5f * dt)).coerceIn(0f, 1f)
        dog.vx += (desiredVx - dog.vx) * accelAlpha
        dog.vz += (desiredVz - dog.vz) * accelAlpha
        dog.x += dog.vx * dt
        dog.z += dog.vz * dt

        val actualSpd = hypot(dog.vx, dog.vz)
        when {
            actualSpd > scaledTrot * 1.18f -> {
                val rate = (actualSpd / scaledGallop.coerceAtLeast(0.2f)).coerceIn(0.85f, 1.35f)
                dog.playClip(gallopClip, loop = true, fadeSec = 0.20f, rate = rate)
                dog.vfxEmitClock += dt
                if (dog.vfxEmitClock >= 0.22f) {
                    dog.vfxEmitClock = 0f
                    vfxOverlay.spawnDustPuff(dog.x, dog.y, dog.z, dirX = sin(fwdRad), intensity = 0.85f)
                }
            }
            actualSpd > scaledWalk * 1.24f -> {
                val rate = (actualSpd / scaledTrot.coerceAtLeast(0.2f)).coerceIn(0.80f, 1.30f)
                dog.playClip(trotClip, loop = true, fadeSec = 0.22f, rate = rate)
            }
            else -> {
                val rate = (actualSpd / scaledWalk.coerceAtLeast(0.15f)).coerceIn(0.72f, 1.25f)
                dog.playClip(walkClip, loop = true, fadeSec = 0.22f, rate = rate)
            }
        }
        return false
    }

    /**
     * Smoothly aligns stationary dog toward [targetYawDeg] using a real stepping turn when > 38°.
     * Returns true once aligned within 12°.
     */
    private fun faceYawSmooth(dog: DogAgent3D, targetYawDeg: Float, dt: Float): Boolean {
        if (dog.turnRemainingSec > 0f) {
            stepActiveTurn(dog, dt)
            return false
        }
        val delta = normalizeAngleDeg(targetYawDeg - dog.yawDeg)
        if (abs(delta) <= 12f) {
            dog.yawDeg = normalizeAngleDeg(dog.yawDeg + delta * min(1f, dt * 10f))
            return true
        }
        if (abs(delta) > 38f) {
            initiateSteppingTurn(dog, targetYawDeg)
            return false
        }
        val step = delta.coerceIn(-135f * dt, 135f * dt)
        dog.yawDeg = normalizeAngleDeg(dog.yawDeg + step)
        return abs(delta) <= 14f
    }

    private fun initiateSteppingTurn(dog: DogAgent3D, targetYawDeg: Float) {
        val delta = normalizeAngleDeg(targetYawDeg - dog.yawDeg)
        dog.vx = 0f
        dog.vz = 0f
        dog.turnStartYaw = dog.yawDeg
        dog.turnTargetYaw = normalizeAngleDeg(dog.yawDeg + delta)
        dog.turnDurationSec = (0.46f + (abs(delta) / 180f) * 0.27f).coerceIn(0.46f, 0.73f)
        dog.turnRemainingSec = dog.turnDurationSec
        // +delta = CCW from top = dog turning to its LEFT; -delta = dog turning to its RIGHT
        val clip = if (delta >= 0f) DogClips3D.TURN_STEP_LEFT else DogClips3D.TURN_STEP_RIGHT
        dog.playClip(clip, loop = false, fadeSec = 0.18f, restartIfSame = true, rate = 0.73f / dog.turnDurationSec)
    }

    private fun stepActiveTurn(dog: DogAgent3D, dt: Float) {
        dog.vx *= exp(-16f * dt)
        dog.vz *= exp(-16f * dt)
        dog.turnRemainingSec = max(0f, dog.turnRemainingSec - dt)
        val u = 1f - (dog.turnRemainingSec / dog.turnDurationSec.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
        // Smooth organic double-step easing curve so rotation syncs naturally with paw plants
        val smooth = u * u * (3f - 2f * u)
        val cadence = smooth + 0.045f * sin(u * 2f * PI.toFloat())
        val delta = normalizeAngleDeg(dog.turnTargetYaw - dog.turnStartYaw)
        dog.yawDeg = normalizeAngleDeg(dog.turnStartYaw + delta * cadence.coerceIn(0f, 1f))
        if (dog.turnRemainingSec <= 0f) {
            dog.yawDeg = dog.turnTargetYaw
        }
    }

    private fun brakeToStop(dog: DogAgent3D, dt: Float) {
        val spd = hypot(dog.vx, dog.vz)
        val scaledTrot = dog.breed.trotSpeedMps * unifiedScale * energyFactor()
        if (spd > scaledTrot * 1.15f && dog.skidTimer <= 0f) {
            dog.skidTimer = 0.42f
            dog.playClip(DogClips3D.SKID_STOP, loop = false, fadeSec = 0.14f, restartIfSame = true)
            vfxOverlay.spawnDustPuff(dog.x, dog.y, dog.z, dirX = if (dog.vx >= 0f) 1f else -1f, intensity = 1.2f)
            return
        }
        dog.vx *= exp(-12f * dt)
        dog.vz *= exp(-12f * dt)
        dog.x += dog.vx * dt
        dog.z += dog.vz * dt
        if (dog.skidTimer > 0f) {
            dog.playClip(DogClips3D.SKID_STOP, loop = false, fadeSec = 0.14f)
        }
    }

    private fun launchBallisticJump(
        dog: DogAgent3D,
        endX: Float,
        endY: Float,
        endZ: Float,
        arcClearanceM: Float,
        durationSec: Float = 0.62f
    ) {
        dog.jumpStartX = dog.x
        dog.jumpStartY = dog.y
        dog.jumpStartZ = dog.z
        dog.jumpEndX = endX
        dog.jumpEndY = endY
        dog.jumpEndZ = endZ
        dog.jumpPeakY = max(dog.y, endY) + arcClearanceM
        dog.jumpFlightDuration = durationSec.coerceIn(0.42f, 0.92f)
        dog.jumpFlightElapsed = 0f
        dog.jumpCoilTimer = 0.34f
        dog.playClip(DogClips3D.JUMP_COIL, loop = false, fadeSec = 0.14f, restartIfSame = true)
    }

    private fun updateBallisticJumpFlight(dog: DogAgent3D, dt: Float) {
        dog.jumpFlightElapsed += dt
        val u = (dog.jumpFlightElapsed / dog.jumpFlightDuration.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
        val prevY = dog.y

        dog.x = lerp(dog.jumpStartX, dog.jumpEndX, u)
        dog.z = lerp(dog.jumpStartZ, dog.jumpEndZ, u)

        // Exact quadratic Bezier vertical parabola peaking at jumpPeakY
        val ctrlY = 2f * dog.jumpPeakY - 0.5f * (dog.jumpStartY + dog.jumpEndY)
        val inv = 1f - u
        dog.y = inv * inv * dog.jumpStartY + 2f * inv * u * ctrlY + u * u * dog.jumpEndY

        val estVy = (dog.y - prevY) / dt.coerceAtLeast(0.005f)
        // Nose tilts up on ascent and dips smoothly toward paws on descent
        dog.pitchDeg = (-estVy * 8.5f).coerceIn(-22f, 22f)

        dog.playClip(DogClips3D.JUMP_AIR, loop = false, fadeSec = 0.12f, rate = 0.53f / dog.jumpFlightDuration)

        if (u >= 1f) {
            dog.x = dog.jumpEndX
            dog.y = dog.jumpEndY
            dog.z = dog.jumpEndZ
            dog.inBallisticJump = false
            dog.onGround = true
            dog.groundY = dog.jumpEndY
            dog.pitchDeg = 0f
            dog.jumpLandTimer = 0.38f
            dog.playClip(DogClips3D.JUMP_LAND, loop = false, fadeSec = 0.10f, restartIfSame = true)
            vfxOverlay.spawnDustPuff(dog.x, dog.y, dog.z, intensity = 0.95f)

            if (dog.mission == DogMission3D.ICON_PARKOUR && dog.subStep == 1) {
                dog.onIconLedge = true
                dog.subStep = 2
                dog.phaseTimer = 0f
                dog.missionTimer = 5.0f + Random.nextFloat() * 3.5f
            } else if (dog.mission == DogMission3D.ICON_PARKOUR && dog.subStep == 3) {
                dog.onIconLedge = false
                chooseNextMission(dog)
            }
        }
    }

    private fun updateLookAtSmooth(dog: DogAgent3D, dt: Float) {
        val alpha = (1f - exp(-7.5f * dt)).coerceIn(0f, 1f)
        dog.lookAtX += (dog.desiredLookX - dog.lookAtX) * alpha
        dog.lookAtY += (dog.desiredLookY - dog.lookAtY) * alpha
        dog.lookAtZ += (dog.desiredLookZ - dog.lookAtZ) * alpha
    }

    // ---- ALL 26 LIFELIKE CANINE MISSION HANDLERS ----

    private fun updateRoam(dog: DogAgent3D, dt: Float) {
        val speed = (if (dog.breed.playfulness > 1.1f && Random.nextFloat() < 0.01f) dog.breed.trotSpeedMps else dog.breed.walkSpeedMps) *
            unifiedScale * energyFactor()
        val arrived = steerTo(dog, dog.targetX, dog.targetZ, speed, dt)
        if (arrived || dog.missionTimer <= 0f) {
            chooseNextMission(dog)
        }
    }

    private fun updateSitRest(dog: DogAgent3D, dt: Float) {
        if (dog.subStep == 0) {
            val arrived = steerTo(dog, dog.targetX, dog.targetZ, dog.breed.walkSpeedMps * unifiedScale * energyFactor(), dt)
            if (arrived || dog.missionTimer < 5.0f) {
                dog.subStep = 1
                dog.phaseTimer = 0f
                dog.missionTimer = (4.8f + Random.nextFloat() * 4.5f) * dog.breed.laziness
                if (Random.nextFloat() < 0.45f) dog.cameraGlanceTimer = 2.6f
            }
        } else {
            brakeToStop(dog, dt)
            dog.playClip(DogClips3D.SIT_ALIVE, loop = true, fadeSec = 0.26f)
            if (dog.missionTimer <= 0f) chooseNextMission(dog)
        }
    }

    private fun updateLieRest(dog: DogAgent3D, dt: Float) {
        if (dog.subStep == 0) {
            val arrived = steerTo(dog, dog.targetX, dog.targetZ, dog.breed.walkSpeedMps * unifiedScale * energyFactor(), dt)
            if (arrived || dog.missionTimer < 6.0f) {
                dog.subStep = 1
                dog.phaseTimer = 0f
                dog.missionTimer = (6.0f + Random.nextFloat() * 5.5f) * dog.breed.laziness
            }
        } else {
            brakeToStop(dog, dt)
            dog.playClip(DogClips3D.LIE_ALIVE, loop = true, fadeSec = 0.28f)
            if (dog.missionTimer <= 0f) {
                // Often wake up with a big satisfying stretch!
                if (Random.nextFloat() < 0.50f) {
                    assignSimpleSoloMission(dog, DogMission3D.BIG_STRETCH, 1.75f)
                } else {
                    chooseNextMission(dog)
                }
            }
        }
    }

    private fun updateSniffExplore(dog: DogAgent3D, dt: Float) {
        val walkSpd = dog.breed.walkSpeedMps * 0.78f * unifiedScale * energyFactor()
        val arrived = steerTo(
            dog,
            dog.targetX,
            dog.targetZ,
            walkSpd,
            dt,
            walkClip = DogClips3D.SNIFF_WALK,
            trotClip = DogClips3D.SNIFF_WALK,
            gallopClip = DogClips3D.WALK_CYCLE
        )
        val fwd = degToRad(dog.yawDeg)
        dog.desiredLookX = dog.x + sin(fwd) * 0.45f * unifiedScale
        dog.desiredLookY = floorWorldY + 0.05f
        dog.desiredLookZ = dog.z + cos(fwd) * 0.45f * unifiedScale

        if (arrived || dog.missionTimer <= 0f) {
            if (dog.subStep == 0 && Random.nextFloat() < 0.45f) {
                dog.subStep = 1
                dog.targetX = pickSpacedTargetX(dog.index, dog.x, minStep = worldHalfWidth * 0.32f)
                dog.targetZ = pickLeastCrowdedLaneZ()
                dog.missionTimer = 5.5f
            } else {
                chooseNextMission(dog)
            }
        }
    }

    /**
     * Real BiteAnchor toy fetch, proud carry trot (`carry_toy_walk`), and playful 3D toss-and-catch!
     */
    private fun updateFetchCarryToy(dog: DogAgent3D, dt: Float) {
        val kind = dog.propKind ?: PropSlotKind.TENNIS_BALL
        val prop = prop(kind)
        if (!prop.active) {
            chooseNextMission(dog)
            return
        }

        dog.desiredLookX = prop.x
        dog.desiredLookY = prop.y + 0.05f
        dog.desiredLookZ = prop.z

        when (dog.subStep) {
            0 -> {
                // Trot briskly to the loose toy
                if (prop.attachDogIdx >= 0 && prop.attachDogIdx != dog.index) {
                    chooseNextMission(dog)
                    return
                }
                val spd = dog.breed.trotSpeedMps * 1.15f * unifiedScale * energyFactor()
                val arrived = steerTo(dog, prop.x, prop.z, spd, dt, arrivalDist = 0.24f * unifiedScale)
                if (arrived || dog.missionTimer < 5f) {
                    dog.subStep = 1
                    dog.phaseTimer = 0f
                }
            }
            1 -> {
                // Quick sniff / head-lower grab -> attach strictly to BiteAnchor!
                brakeToStop(dog, dt)
                dog.playClip(DogClips3D.SNIFF_WALK, loop = true, fadeSec = 0.18f, rate = 1.15f)
                if (dog.phaseTimer >= 0.36f) {
                    attachPropToBiteAnchor(prop, dog)
                    if (kind == PropSlotKind.SQUEAKY_PLUSH) {
                        prop.squashPulse = 1f
                        vfxOverlay.spawnExciteSpark(dog.x, dog.y + dog.breed.withersMeters * unifiedScale, dog.z)
                    }
                    dog.subStep = 2
                    dog.phaseTimer = 0f
                    dog.tossDone = false
                    dog.targetX = pickSpacedTargetX(dog.index, dog.x, minStep = worldHalfWidth * 0.55f)
                    dog.targetZ = pickLeastCrowdedLaneZ()
                    dog.missionTimer = 7.5f
                }
            }
            2 -> {
                // Proud carry trot with toy locked cleanly in BiteAnchor
                val spd = dog.breed.trotSpeedMps * 0.96f * unifiedScale * energyFactor()
                val arrived = steerTo(
                    dog,
                    dog.targetX,
                    dog.targetZ,
                    spd,
                    dt,
                    walkClip = DogClips3D.CARRY_TOY_WALK,
                    trotClip = DogClips3D.CARRY_TOY_WALK,
                    gallopClip = DogClips3D.CARRY_TOY_WALK
                )
                // Mid-carry playful toss-and-catch for tennis ball or squeaky plush!
                if (!dog.tossDone && (kind == PropSlotKind.TENNIS_BALL || kind == PropSlotKind.SQUEAKY_PLUSH) &&
                    dog.phaseTimer > 1.8f && abs(dog.x) < worldHalfWidth * 0.62f
                ) {
                    dog.tossDone = true
                    prop.clearAttachments()
                    val fwd = degToRad(dog.yawDeg)
                    prop.x = dog.x + sin(fwd) * 0.32f * unifiedScale
                    prop.y = dog.y + dog.breed.withersMeters * unifiedScale * 0.85f
                    prop.z = dog.z + cos(fwd) * 0.25f * unifiedScale
                    prop.vx = sin(fwd) * 0.65f * unifiedScale
                    prop.vy = 2.15f * unifiedScale
                    prop.vz = cos(fwd) * 0.18f * unifiedScale
                    dog.subStep = 3
                    dog.phaseTimer = 0f
                    dog.playClip(DogClips3D.HEAD_TILT, loop = true, fadeSec = 0.16f)
                    vfxOverlay.spawnExciteSpark(prop.x, prop.y, prop.z)
                    return
                }
                if (arrived || dog.missionTimer <= 0f) {
                    // Gently drop toy onto floor
                    releaseDogProp(dog)
                    chooseNextMission(dog)
                }
            }
            3 -> {
                // Watch tossed ball arc upward, then leap & catch it back into BiteAnchor!
                val spd = dog.breed.trotSpeedMps * 1.15f * unifiedScale * energyFactor()
                steerTo(dog, prop.x, prop.z, spd, dt, arrivalDist = 0.22f * unifiedScale)
                if (dog.phaseTimer > 0.28f && prop.vy < 0.3f && prop.y > floorWorldY + 0.14f * unifiedScale && !dog.inBallisticJump) {
                    val dist = hypot(prop.x - dog.x, prop.z - dog.z)
                    if (dist < 0.42f * unifiedScale) {
                        attachPropToBiteAnchor(prop, dog)
                        vfxOverlay.spawnExciteSpark(dog.x, dog.y + dog.breed.withersMeters * unifiedScale, dog.z)
                        dog.subStep = 2
                        dog.phaseTimer = 0f
                        dog.targetX = pickSpacedTargetX(dog.index, dog.x, minStep = worldHalfWidth * 0.40f)
                        dog.missionTimer = 4.2f
                        return
                    }
                }
                if (dog.phaseTimer > 2.2f) {
                    // Ball bounced on ground — trot back to pick up or move on
                    dog.subStep = 0
                    dog.missionTimer = 5.5f
                }
            }
        }
    }

    /**
     * True 3D Tug-of-War: 2 dogs face each other with `prop_rope_tug.glb` spanning live
     * between BOTH dogs' `BiteAnchor`s (`spanFromDogId` / `spanToDogId`) as they yank!
     */
    private fun updateTugWar(dog: DogAgent3D, dt: Float) {
        val partner = dogs.getOrNull(dog.partnerIdx)?.takeIf { it.active && it.mission == DogMission3D.TUG_WAR }
        val rope = prop(PropSlotKind.ROPE_TUG)
        if (partner == null || !rope.active) {
            releaseDogProp(dog)
            dog.partnerIdx = -1
            chooseNextMission(dog)
            return
        }

        val isLeader = dog.index < partner.index
        val meetX = (dog.targetX + partner.targetX) * 0.5f
        val meetZ = dog.targetZ
        val standOffset = 0.44f * unifiedScale
        val myGoalX = if (isLeader) meetX - standOffset else meetX + standOffset
        val faceTargetYaw = if (isLeader) 90f else -90f

        dog.desiredLookX = partner.x
        dog.desiredLookY = partner.y + partner.breed.withersMeters * unifiedScale * 0.88f
        dog.desiredLookZ = partner.z

        when (dog.subStep) {
            0 -> {
                // Approach tug spot on matching Z lane
                val arrived = steerTo(dog, myGoalX, meetZ, dog.breed.trotSpeedMps * unifiedScale * energyFactor(), dt, arrivalDist = 0.12f)
                if (arrived) {
                    val aligned = faceYawSmooth(dog, faceTargetYaw, dt)
                    if (aligned) {
                        dog.subStep = 1
                        dog.phaseTimer = 0f
                    }
                }
                if (dog.missionTimer < 2.0f) {
                    dog.partnerIdx = -1
                    releaseDogProp(dog)
                    chooseNextMission(dog)
                }
            }
            1 -> {
                // Wait briefly for partner to arrive & lock BOTH BiteAnchors!
                brakeToStop(dog, dt)
                faceYawSmooth(dog, faceTargetYaw, dt)
                dog.playClip(DogClips3D.PLAY_BOW, loop = true, fadeSec = 0.20f)
                if (partner.subStep >= 1) {
                    dog.subStep = 2
                    dog.phaseTimer = 0f
                    dog.missionTimer = 6.2f + Random.nextFloat() * 2.4f
                    if (isLeader) {
                        rope.clearAttachments()
                        rope.spanFromDogIdx = dog.index
                        rope.spanToDogIdx = partner.index
                        rope.active = true
                    }
                }
            }
            2 -> {
                // Active rhythmic back-and-forth tug struggle!
                val pullWave = sin(dog.phaseTimer * 3.8f)
                val tugShift = pullWave * 0.14f * unifiedScale
                val desiredX = myGoalX + tugShift
                dog.x += (desiredX - dog.x) * min(1f, dt * 8f)
                dog.z += (meetZ - dog.z) * min(1f, dt * 8f)
                dog.yawDeg = faceTargetYaw + sin(dog.phaseTimer * 7.4f + dog.index) * 8f

                // Alternate braced pull (`bed_drag`) and bouncy play crouch (`play_bow`)
                val pullingHard = (isLeader && pullWave < 0f) || (!isLeader && pullWave > 0f)
                val clip = if (pullingHard) DogClips3D.BED_DRAG else DogClips3D.PLAY_BOW
                dog.playClip(clip, loop = true, fadeSec = 0.18f, rate = 1.15f)

                dog.vfxEmitClock += dt
                if (dog.vfxEmitClock >= 0.65f && pullingHard) {
                    dog.vfxEmitClock = 0f
                    vfxOverlay.spawnDustPuff(dog.x, dog.y, dog.z, dirX = if (isLeader) -1f else 1f, intensity = 0.72f)
                }

                if (dog.missionTimer <= 0f) {
                    // Winner trots off proudly carrying the rope!
                    rope.clearAttachments()
                    if (isLeader) {
                        attachPropToBiteAnchor(rope, dog)
                        dog.partnerIdx = -1
                        dog.propKind = PropSlotKind.ROPE_TUG
                        dog.mission = DogMission3D.FETCH_CARRY_TOY
                        dog.subStep = 2
                        dog.tossDone = true
                        dog.targetX = pickSpacedTargetX(dog.index, dog.x, minStep = worldHalfWidth * 0.45f)
                        dog.missionTimer = 4.5f
                    } else {
                        dog.partnerIdx = -1
                        dog.propKind = null
                        assignSimpleSoloMission(dog, DogMission3D.SHAKE_OFF, 1.25f)
                    }
                }
            }
        }
    }

    /**
     * Mouth-gripped quilted dog bed drag (`bed_drag`): clamps near `BiteAnchor`, drags `prop_dog_bed.glb`
     * smoothly across the floor, circles gently, and curls up inside (`sleep_curled`)!
     */
    private fun updateDragBed(dog: DogAgent3D, dt: Float) {
        val bed = prop(PropSlotKind.BED)
        when (dog.subStep) {
            0 -> {
                // If bed isn't on stage yet, walk off edge to fetch it; else trot to bed rim
                if (!bed.active) {
                    val edgeSide = if (dog.x < 0f) -1f else 1f
                    val offX = edgeSide * (worldHalfWidth + 0.58f * unifiedScale)
                    val arrived = steerTo(dog, offX, dog.bedTargetZ, dog.breed.trotSpeedMps * unifiedScale * energyFactor(), dt)
                    if (arrived || dog.missionTimer < 6f) {
                        bed.active = true
                        bed.clearAttachments()
                        bed.x = dog.x + edgeSide * 0.36f * unifiedScale
                        bed.y = floorWorldY
                        bed.z = dog.bedTargetZ
                        bed.yawDeg = 0f
                        dog.subStep = 1
                        dog.phaseTimer = 0f
                        dog.missionTimer = 11f
                    }
                } else {
                    val grabSide = if (dog.bedTargetX >= bed.x) 1f else -1f
                    val rimX = bed.x + grabSide * 0.44f * unifiedScale
                    val arrived = steerTo(dog, rimX, bed.z, dog.breed.trotSpeedMps * unifiedScale * energyFactor(), dt, arrivalDist = 0.16f)
                    if (arrived) {
                        dog.subStep = 1
                        dog.phaseTimer = 0f
                        dog.missionTimer = 10f
                    }
                }
            }
            1 -> {
                // Clamp bed rim strictly near live BiteAnchor and drag across floor to destination!
                val pullDir = if (dog.bedTargetX >= bed.x) 1f else -1f
                val step = dog.breed.walkSpeedMps * 0.72f * unifiedScale * energyFactor() * dt
                val remaining = dog.bedTargetX - bed.x
                if (abs(remaining) <= step + 0.03f) {
                    bed.x = dog.bedTargetX
                    bed.z = dog.bedTargetZ
                    dog.subStep = 2
                    dog.phaseTimer = 0f
                    dog.missionTimer = 4.0f
                } else {
                    val desiredDogX = bed.x + pullDir * (0.48f * unifiedScale + step)
                    dog.x += (desiredDogX - dog.x) * min(1f, dt * 10f)
                    dog.z += (dog.bedTargetZ - dog.z) * min(1f, dt * 6f)
                    dog.yawDeg = if (pullDir > 0f) -90f else 90f
                    dog.playClip(DogClips3D.BED_DRAG, loop = true, fadeSec = 0.20f, rate = 1.05f)

                    // Snap bed rim right onto the dog's live 3D BiteAnchor bone when available!
                    val bite = bridge?.getProjectedBone(dog.breed.breedId, BONE_BITE_ANCHOR)
                    if (bite != null && bite.valid && bite.worldX.isFinite() && bite.worldZ.isFinite()) {
                        bed.x = bite.worldX - pullDir * (0.44f * unifiedScale)
                        bed.z = bite.worldZ.coerceIn(LANE_MIN_Z, LANE_MAX_Z)
                    } else {
                        bed.x += pullDir * step
                        bed.z += (dog.bedTargetZ - bed.z) * min(1f, dt * 3f)
                    }
                    bed.y = floorWorldY

                    dog.desiredLookX = bed.x
                    dog.desiredLookY = floorWorldY + 0.12f * unifiedScale
                    dog.desiredLookZ = bed.z
                    dog.vfxEmitClock += dt
                    if (dog.vfxEmitClock >= 0.45f) {
                        dog.vfxEmitClock = 0f
                        vfxOverlay.spawnDustPuff(bed.x - pullDir * 0.35f * unifiedScale, floorWorldY, bed.z, dirX = pullDir, intensity = 0.65f)
                    }
                }
            }
            2 -> {
                // Step into the center of the cozy quilted bed
                val arrived = steerTo(dog, bed.x, bed.z, dog.breed.walkSpeedMps * 0.72f * unifiedScale, dt, arrivalDist = 0.12f)
                if (arrived || dog.missionTimer <= 0f) {
                    dog.inBed = true
                    dog.subStep = 3
                    dog.phaseTimer = 0f
                    dog.missionTimer = 1.65f
                }
            }
            3 -> {
                // Adorable canine circling inside the bed before curling up into sleep_curled!
                brakeToStop(dog, dt)
                dog.inBed = true
                dog.yawDeg = normalizeAngleDeg(dog.yawDeg + 230f * dt)
                dog.playClip(DogClips3D.WALK_CYCLE, loop = true, fadeSec = 0.20f, rate = 0.85f)
                if (dog.missionTimer <= 0f) {
                    dog.mission = DogMission3D.CUDDLE_NAP
                    dog.subStep = 1
                    dog.phaseTimer = 0f
                    dog.missionTimer = 11f + Random.nextFloat() * 7f
                    bedCooldownSec = 24f
                }
            }
        }
    }

    /**
     * Under-Belly Pee (`MARK_SPOT`): sniffs near edge/corner, plays `pee_leg_lift`,
     * emits realistic golden arc + slowly fading floor puddle strictly from `PeeAnchor`!
     */
    private fun updateMarkSpot(dog: DogAgent3D, dt: Float) {
        when (dog.subStep) {
            0 -> {
                val arrived = steerTo(
                    dog,
                    dog.targetX,
                    dog.targetZ,
                    dog.breed.walkSpeedMps * 0.85f * unifiedScale * energyFactor(),
                    dt,
                    walkClip = DogClips3D.SNIFF_WALK,
                    trotClip = DogClips3D.WALK_CYCLE
                )
                if (arrived || dog.missionTimer < 6f) {
                    dog.subStep = 1
                    dog.phaseTimer = 0f
                }
            }
            1 -> {
                // Orient cleanly sideways (slight 3/4 view) so lifted leg & under-belly stream read clearly
                brakeToStop(dog, dt)
                val sideYaw = if (dog.x < 0f) 78f else -78f
                val aligned = faceYawSmooth(dog, sideYaw, dt)
                dog.playClip(DogClips3D.SNIFF_WALK, loop = true, fadeSec = 0.20f)
                if (aligned && dog.phaseTimer >= 0.45f) {
                    dog.subStep = 2
                    dog.phaseTimer = 0f
                    dog.playClip(DogClips3D.PEE_LEG_LIFT, loop = false, fadeSec = 0.22f, restartIfSame = true)
                }
            }
            2 -> {
                brakeToStop(dog, dt)
                val totalDur = 2.65f
                val p = (dog.phaseTimer / totalDur).coerceIn(0f, 1f)
                // Hold the lifted-leg peak cleanly during stream phase
                if (dog.phaseTimer in 0.45f..2.10f) {
                    dog.clipName = DogClips3D.PEE_LEG_LIFT
                    dog.clipTimeSec = 0.68f + sin((dog.phaseTimer * 4f).toDouble()).toFloat() * 0.04f
                }
                val streamActive = dog.phaseTimer in 0.42f..2.15f
                val streamProg = ((dog.phaseTimer - 0.42f) / 1.73f).coerceIn(0f, 1f)
                val flowStrength = when {
                    !streamActive -> 0f
                    streamProg < 0.14f -> streamProg / 0.14f
                    streamProg > 0.86f -> (1f - streamProg) / 0.14f
                    else -> 1f
                }
                // Under-belly origin strictly from PeeAnchor bone (with safe belly fallback, NEVER rear!)
                val sideSign = if (dog.x < 0f) -1f else 1f
                val bellyY = dog.y + dog.breed.withersMeters * unifiedScale * 0.42f
                val peeAnchor = bridge?.getProjectedBone(dog.breed.breedId, BONE_PEE_ANCHOR)
                val originX = if (peeAnchor != null && peeAnchor.valid && peeAnchor.worldX.isFinite()) peeAnchor.worldX else dog.x
                val originY = if (peeAnchor != null && peeAnchor.valid && peeAnchor.worldY.isFinite()) peeAnchor.worldY else bellyY
                val originZ = if (peeAnchor != null && peeAnchor.valid && peeAnchor.worldZ.isFinite()) peeAnchor.worldZ else dog.z
                val puddleX = originX + sideSign * 0.18f * unifiedScale
                val puddleZ = originZ + 0.10f * unifiedScale

                vfxOverlay.updatePeeStream(
                    breedId = dog.breed.breedId,
                    active = streamActive,
                    fallbackWorldX = originX,
                    fallbackWorldY = originY,
                    fallbackWorldZ = originZ,
                    targetWorldX = puddleX,
                    targetWorldZ = puddleZ,
                    progress = streamProg,
                    flowStrength = flowStrength
                )

                if (p >= 1f) {
                    vfxOverlay.updatePeeStream(dog.breed.breedId, false, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
                    chooseNextMission(dog)
                }
            }
        }
    }

    /**
     * Screen-Glass Nose Boop & 3D Tongue Lick (`GLASS_BOOP_LICK`):
     * Trots forward toward `+Z = +1.35f` facing camera (`yaw = 0°`), plays `glass_boop_lick`,
     * stamps translucent fading noseprint + wet wipe streak on 2D VFX overlay, then trots back!
     */
    private fun updateGlassBoopLick(dog: DogAgent3D, dt: Float) {
        val headH = dog.breed.withersMeters * unifiedScale * 1.05f
        dog.desiredLookX = dog.x
        dog.desiredLookY = dog.y + headH * 1.05f
        dog.desiredLookZ = dog.z + 2.5f

        when (dog.subStep) {
            0 -> {
                // Trot happily straight forward to the screen glass (+Z = +1.35f)
                val arrived = steerTo(
                    dog,
                    dog.targetX,
                    1.35f,
                    dog.breed.trotSpeedMps * 0.92f * unifiedScale * energyFactor(),
                    dt,
                    arrivalDist = 0.14f
                )
                if (arrived || dog.missionTimer < 5.5f) {
                    dog.subStep = 1
                    dog.phaseTimer = 0f
                }
            }
            1 -> {
                // Face camera squarely (yaw = 0°)
                brakeToStop(dog, dt)
                val aligned = faceYawSmooth(dog, 0f, dt)
                if (aligned) {
                    dog.subStep = 2
                    dog.phaseTimer = 0f
                    dog.boopStamped = false
                    dog.playClip(DogClips3D.GLASS_BOOP_LICK, loop = false, fadeSec = 0.20f, restartIfSame = true)
                }
            }
            2 -> {
                brakeToStop(dog, dt)
                dog.yawDeg = normalizeAngleDeg(dog.yawDeg * exp(-8f * dt))
                if (!dog.boopStamped && dog.phaseTimer >= 0.58f) {
                    dog.boopStamped = true
                    vfxOverlay.stampGlassBoop(
                        bridge = bridge,
                        breedId = dog.breed.breedId,
                        fallbackWorldX = dog.x,
                        fallbackWorldY = dog.y + headH,
                        fallbackWorldZ = dog.z + 0.35f * unifiedScale,
                        density = lastDensity,
                        lickDirSign = if (dog.index % 2 == 0) 1f else -1f
                    )
                }
                if (dog.phaseTimer >= 1.95f) {
                    dog.subStep = 3
                    dog.phaseTimer = 0f
                    dog.playClip(DogClips3D.HEAD_TILT, loop = true, fadeSec = 0.22f)
                }
            }
            3 -> {
                // Cute curious head tilt admiring the noseprint, then return cleanly to normal Z lane
                brakeToStop(dog, dt)
                if (dog.phaseTimer >= 1.15f) {
                    dog.subStep = 4
                    dog.phaseTimer = 0f
                    dog.targetX = pickSpacedTargetX(dog.index, dog.x, minStep = worldHalfWidth * 0.38f)
                    dog.targetZ = dog.homeLaneZ
                    dog.missionTimer = 6.5f
                }
            }
            4 -> {
                val arrived = steerTo(dog, dog.targetX, dog.targetZ, dog.breed.trotSpeedMps * unifiedScale * energyFactor(), dt)
                if (arrived || dog.missionTimer <= 0f) {
                    glassBoopCooldownSec = 26f + Random.nextFloat() * 14f
                    chooseNextMission(dog)
                }
            }
        }
    }

    /**
     * 3D Glowing Butterfly Chase (`CHASE_BUTTERFLY`):
     * Tracks `prop_butterfly.glb` with eyes/head (`lookAt`), stalks (`stalk_pounce`),
     * chases across floor, and hops (`jump_coil -> jump_air -> jump_land`) playfully!
     */
    private fun updateChaseButterfly(dog: DogAgent3D, dt: Float) {
        val bf = butterflyProp()
        if (!bf.active || bf.exiting) {
            chooseNextMission(dog)
            return
        }

        dog.desiredLookX = bf.x
        dog.desiredLookY = bf.y
        dog.desiredLookZ = bf.z

        val dx = bf.x - dog.x
        val dz = (bf.z.coerceIn(LANE_MIN_Z, LANE_MAX_Z)) - dog.z
        val dist = hypot(dx, dz)

        when (dog.subStep) {
            0 -> {
                // Brief dramatic stalk-pounce crouch before launching chase!
                brakeToStop(dog, dt)
                val desiredYaw = radToDeg(atan2(dx, dz))
                faceYawSmooth(dog, desiredYaw, dt)
                dog.playClip(DogClips3D.STALK_POUNCE, loop = false, fadeSec = 0.20f)
                if (dog.phaseTimer >= 1.25f) {
                    dog.subStep = 1
                    dog.phaseTimer = 0f
                }
            }
            1 -> {
                // Chase butterfly briskly & hop playfully when close underneath it!
                val spd = (if (dist > 0.75f * unifiedScale) dog.breed.gallopSpeedMps else dog.breed.trotSpeedMps) *
                    unifiedScale * energyFactor()
                steerTo(dog, bf.x, bf.z.coerceIn(LANE_MIN_Z, LANE_MAX_Z), spd, dt, arrivalDist = 0.16f)

                if (dist < 0.42f * unifiedScale && bf.y < floorWorldY + 0.92f * unifiedScale &&
                    dog.phaseTimer > 1.35f && dog.onGround
                ) {
                    dog.phaseTimer = 0f
                    val hopTargetX = (dog.x + dx * 0.65f).coerceIn(-worldHalfWidth * 0.85f, worldHalfWidth * 0.85f)
                    val hopTargetZ = (dog.z + dz * 0.65f).coerceIn(LANE_MIN_Z, LANE_MAX_Z)
                    launchBallisticJump(
                        dog = dog,
                        endX = hopTargetX,
                        endY = floorWorldY,
                        endZ = hopTargetZ,
                        arcClearanceM = dog.breed.jumpHeightM * unifiedScale * 0.56f,
                        durationSec = 0.56f
                    )
                    vfxOverlay.spawnExciteSpark(bf.x, bf.y, bf.z)
                }

                if (dog.missionTimer <= 0f) {
                    chooseNextMission(dog)
                }
            }
        }
    }

    /**
     * Home Screen Multi-Icon Parkour (`ICON_PARKOUR`):
     * Coils (`jump_coil`), arcs smoothly (`jump_air`) onto an app icon ledge (`world.elevatedLedges`),
     * lands (`jump_land`), perches (`head_tilt` / `sit_alive`), then hops smoothly back down!
     */
    private fun updateIconParkour(dog: DogAgent3D, dt: Float) {
        when (dog.subStep) {
            0 -> {
                // Trot to takeoff spot beneath/beside the Home Screen app icon
                dog.desiredLookX = dog.perchWorldX
                dog.desiredLookY = dog.perchWorldY + 0.15f * unifiedScale
                dog.desiredLookZ = dog.perchWorldZ
                val arrived = steerTo(
                    dog,
                    dog.targetX,
                    dog.perchWorldZ,
                    dog.breed.trotSpeedMps * unifiedScale * energyFactor(),
                    dt,
                    arrivalDist = 0.14f
                )
                if (arrived) {
                    val faceIconYaw = radToDeg(atan2(dog.perchWorldX - dog.x, dog.perchWorldZ - dog.z))
                    if (faceYawSmooth(dog, faceIconYaw, dt)) {
                        dog.subStep = 1
                        dog.phaseTimer = 0f
                        launchBallisticJump(
                            dog = dog,
                            endX = dog.perchWorldX,
                            endY = dog.perchWorldY,
                            endZ = dog.perchWorldZ,
                            arcClearanceM = 0.24f * unifiedScale,
                            durationSec = 0.68f
                        )
                    }
                } else if (dog.missionTimer <= 0f) {
                    chooseNextMission(dog)
                }
            }
            1 -> {
                // Waiting for jump coil / ballistic jump to land on icon (handled in updateBallisticJumpFlight)
            }
            2 -> {
                // Perched proudly on top of the Home Screen app icon!
                brakeToStop(dog, dt)
                dog.y = dog.perchWorldY
                dog.desiredLookX = dog.x
                dog.desiredLookY = dog.y + dog.breed.withersMeters * unifiedScale * 1.1f
                dog.desiredLookZ = dog.z + 2.4f
                val clip = if (dog.phaseTimer < 2.2f) DogClips3D.HEAD_TILT else DogClips3D.SIT_ALIVE
                dog.playClip(clip, loop = true, fadeSec = 0.26f)
                if (dog.missionTimer <= 0f) {
                    dog.subStep = 3
                    dog.phaseTimer = 0f
                }
            }
            3 -> {
                // Leap gracefully back down to the floor!
                val landSide = if (dog.x >= 0f) -1f else 1f
                val landX = (dog.x + landSide * 0.48f * unifiedScale).coerceIn(-worldHalfWidth * 0.80f, worldHalfWidth * 0.80f)
                val landZ = dog.homeLaneZ
                val faceDownYaw = radToDeg(atan2(landX - dog.x, landZ - dog.z))
                if (faceYawSmooth(dog, faceDownYaw, dt)) {
                    launchBallisticJump(
                        dog = dog,
                        endX = landX,
                        endY = floorWorldY,
                        endZ = landZ,
                        arcClearanceM = 0.16f * unifiedScale,
                        durationSec = 0.64f
                    )
                    iconParkourCooldownSec = 14f + Random.nextFloat() * 10f
                }
            }
        }
    }

    /**
     * Edge Peek-a-Boo (`EDGE_PEEK`):
     * Trots behind left/right screen edge, peeks head & paws smoothly back into view (`head_tilt`),
     * then trots cheerfully back onto stage!
     */
    private fun updateEdgePeek(dog: DogAgent3D, dt: Float) {
        val side = dog.peekSide
        when (dog.subStep) {
            0 -> {
                val hideX = side * (worldHalfWidth + 0.56f * unifiedScale)
                val arrived = steerTo(dog, hideX, dog.homeLaneZ, dog.breed.trotSpeedMps * unifiedScale * energyFactor(), dt, arrivalDist = 0.14f)
                if (arrived || dog.missionTimer < 6f) {
                    dog.subStep = 1
                    dog.phaseTimer = 0f
                }
            }
            1 -> {
                // Peek head & front paws gently back into view!
                val peekX = side * (worldHalfWidth - 0.12f * unifiedScale)
                val arrived = steerTo(dog, peekX, dog.homeLaneZ, dog.breed.walkSpeedMps * 0.82f * unifiedScale, dt, arrivalDist = 0.10f)
                if (arrived || dog.phaseTimer > 2.2f) {
                    dog.subStep = 2
                    dog.phaseTimer = 0f
                }
            }
            2 -> {
                brakeToStop(dog, dt)
                val peekYaw = if (side < 0f) 42f else -42f
                faceYawSmooth(dog, peekYaw, dt)
                dog.playClip(DogClips3D.HEAD_TILT, loop = true, fadeSec = 0.22f)
                dog.desiredLookX = dog.x - side * 0.35f
                dog.desiredLookY = dog.y + dog.breed.withersMeters * unifiedScale * 1.05f
                dog.desiredLookZ = dog.z + 2.4f
                if (dog.phaseTimer >= 2.6f) {
                    dog.subStep = 3
                    dog.phaseTimer = 0f
                    dog.targetX = -side * worldHalfWidth * 0.22f
                    dog.missionTimer = 5.5f
                }
            }
            3 -> {
                val arrived = steerTo(dog, dog.targetX, dog.homeLaneZ, dog.breed.trotSpeedMps * unifiedScale * energyFactor(), dt)
                if (arrived || dog.missionTimer <= 0f) {
                    chooseNextMission(dog)
                }
            }
        }
    }

    /**
     * Burst of figure-8 gallops + Pixar dust puffs + dramatic `skid_stop` (`ZOOMIES`)!
     */
    private fun updateZoomies(dog: DogAgent3D, dt: Float) {
        when (dog.subStep) {
            0 -> {
                // Play bow wind-up!
                brakeToStop(dog, dt)
                dog.playClip(DogClips3D.PLAY_BOW, loop = true, fadeSec = 0.18f, rate = 1.2f)
                if (dog.phaseTimer >= 0.72f) {
                    dog.subStep = 1
                    dog.phaseTimer = 0f
                    dog.zoomieLapsLeft = Random.nextInt(2, 4)
                    val dir = if (dog.x >= 0f) -1f else 1f
                    dog.targetX = dir * worldHalfWidth * 0.76f
                    dog.targetZ = if (dog.z > 0f) -0.26f else 0.26f
                    vfxOverlay.spawnExciteSpark(dog.x, dog.y + dog.breed.withersMeters * unifiedScale, dog.z)
                }
            }
            1 -> {
                val gallopSpd = dog.breed.gallopSpeedMps * 1.12f * unifiedScale * energyFactor()
                val arrived = steerTo(dog, dog.targetX, dog.targetZ, gallopSpd, dt, arrivalDist = 0.24f)
                if (arrived || dog.phaseTimer > 3.2f) {
                    dog.phaseTimer = 0f
                    dog.zoomieLapsLeft--
                    if (dog.zoomieLapsLeft > 0) {
                        dog.targetX = -dog.targetX
                        dog.targetZ = -dog.targetZ
                    } else {
                        dog.subStep = 2
                        dog.skidTimer = 0.56f
                        dog.playClip(DogClips3D.SKID_STOP, loop = false, fadeSec = 0.14f, restartIfSame = true)
                        vfxOverlay.spawnDustPuff(dog.x, dog.y, dog.z, dirX = if (dog.vx >= 0f) 1f else -1f, intensity = 1.4f)
                    }
                }
            }
            2 -> {
                brakeToStop(dog, dt)
                if (dog.skidTimer <= 0f && dog.phaseTimer >= 0.65f) {
                    if (Random.nextFloat() < 0.55f) {
                        assignSimpleSoloMission(dog, DogMission3D.SHAKE_OFF, 1.15f)
                    } else {
                        chooseNextMission(dog)
                    }
                }
            }
        }
    }

    /**
     * Tail-chasing spin (`chase_tail`) with cute orbiting Pixar dizzy stars!
     */
    private fun updateChaseTail(dog: DogAgent3D, dt: Float) {
        brakeToStop(dog, dt)
        dog.yawDeg = normalizeAngleDeg(dog.yawDeg + 310f * dt)
        dog.playClip(DogClips3D.CHASE_TAIL, loop = true, fadeSec = 0.20f, rate = 1.1f)
        vfxOverlay.keepDizzyHaloAlive(
            breedId = dog.breed.breedId,
            fallbackWorldX = dog.x,
            fallbackWorldY = dog.y + dog.breed.withersMeters * unifiedScale * 1.15f,
            fallbackWorldZ = dog.z
        )
        if (dog.missionTimer <= 0f) {
            if (Random.nextFloat() < 0.5f) {
                assignSimpleSoloMission(dog, DogMission3D.HEAD_TILT, 1.9f)
            } else {
                assignSimpleSoloMission(dog, DogMission3D.SNEEZE, 0.95f)
            }
        }
    }

    private fun updateShakeOff(dog: DogAgent3D, dt: Float) {
        brakeToStop(dog, dt)
        dog.playClip(DogClips3D.SHAKE_OFF, loop = false, fadeSec = 0.18f)
        dog.vfxEmitClock += dt
        if (dog.vfxEmitClock >= 0.22f && dog.phaseTimer in 0.15f..0.85f) {
            dog.vfxEmitClock = 0f
            vfxOverlay.spawnShakeSparkles(dog.x, dog.y, dog.z, dog.breed.withersMeters * unifiedScale)
        }
        if (dog.missionTimer <= 0f || dog.phaseTimer >= 1.12f) {
            chooseNextMission(dog)
        }
    }

    private fun updateHeadTilt(dog: DogAgent3D, dt: Float) {
        brakeToStop(dog, dt)
        faceYawSmooth(dog, 0f, dt)
        dog.desiredLookX = dog.x
        dog.desiredLookY = dog.y + dog.breed.withersMeters * unifiedScale * 1.05f
        dog.desiredLookZ = dog.z + 2.6f
        dog.playClip(DogClips3D.HEAD_TILT, loop = true, fadeSec = 0.22f)
        if (dog.missionTimer <= 0f) {
            chooseNextMission(dog)
        }
    }

    private fun updateSneeze(dog: DogAgent3D, dt: Float) {
        brakeToStop(dog, dt)
        dog.playClip(DogClips3D.SNEEZE, loop = false, fadeSec = 0.16f)
        // Tiny playful sneeze bounce hop at peak sneeze moment
        val hopU = ((dog.phaseTimer - 0.34f) / 0.24f).coerceIn(0f, 1f)
        val bounce = if (dog.phaseTimer in 0.34f..0.58f) sin(hopU * PI.toFloat()) * 0.065f * unifiedScale else 0f
        dog.y = floorWorldY + bounce
        if (dog.phaseTimer in 0.36f..0.44f && dog.vfxEmitClock <= 0f) {
            dog.vfxEmitClock = 1f
            val fwd = degToRad(dog.yawDeg)
            vfxOverlay.spawnDustPuff(
                dog.x + sin(fwd) * 0.28f * unifiedScale,
                dog.y + dog.breed.withersMeters * unifiedScale * 0.55f,
                dog.z + cos(fwd) * 0.28f * unifiedScale,
                dirX = -sin(fwd),
                intensity = 0.65f
            )
        }
        if (dog.missionTimer <= 0f || dog.phaseTimer >= 0.96f) {
            dog.y = floorWorldY
            chooseNextMission(dog)
        }
    }

    private fun updateSimpleTimedClip(dog: DogAgent3D, dt: Float, clip: String, loop: Boolean) {
        brakeToStop(dog, dt)
        dog.playClip(clip, loop = loop, fadeSec = 0.24f)
        if (dog.missionTimer <= 0f) {
            chooseNextMission(dog)
        }
    }

    /**
     * Vigorous floor dig (`dig_cycle`) kicking back ballistic 2D dirt crumbs, unearthing a
     * `prop_dog_bone.glb` and transitioning naturally into `CHEW_BONE`!
     */
    private fun updateDigHole(dog: DogAgent3D, dt: Float) {
        when (dog.subStep) {
            0 -> {
                val arrived = steerTo(
                    dog,
                    dog.targetX,
                    dog.targetZ,
                    dog.breed.walkSpeedMps * unifiedScale * energyFactor(),
                    dt,
                    walkClip = DogClips3D.SNIFF_WALK
                )
                if (arrived || dog.missionTimer < 4.5f) {
                    dog.subStep = 1
                    dog.phaseTimer = 0f
                    dog.missionTimer = 3.2f + Random.nextFloat() * 1.6f
                }
            }
            1 -> {
                brakeToStop(dog, dt)
                val fwd = degToRad(dog.yawDeg)
                dog.desiredLookX = dog.x + sin(fwd) * 0.30f * unifiedScale
                dog.desiredLookY = floorWorldY + 0.02f
                dog.desiredLookZ = dog.z + cos(fwd) * 0.30f * unifiedScale
                dog.playClip(DogClips3D.DIG_CYCLE, loop = true, fadeSec = 0.20f, rate = 1.08f)

                dog.vfxEmitClock += dt
                if (dog.vfxEmitClock >= 0.16f) {
                    dog.vfxEmitClock = 0f
                    vfxOverlay.spawnDirtCrumbs(
                        worldX = dog.x + sin(fwd) * 0.22f * unifiedScale,
                        worldY = floorWorldY,
                        worldZ = dog.z + cos(fwd) * 0.22f * unifiedScale,
                        kickBackX = -sin(fwd),
                        kickBackZ = -cos(fwd)
                    )
                }

                if (dog.missionTimer <= 0f) {
                    // Unearth a tasty 3D bone right by the front paws!
                    val bone = prop(PropSlotKind.DOG_BONE)
                    if (!bone.active || bone.attachDogIdx < 0) {
                        bone.active = true
                        bone.clearAttachments()
                        bone.x = dog.x + sin(fwd) * 0.34f * unifiedScale
                        bone.y = floorWorldY + 0.04f * unifiedScale
                        bone.z = dog.z + cos(fwd) * 0.34f * unifiedScale
                        bone.vx = 0f
                        bone.vy = 0f
                        bone.vz = 0f
                        bone.yawDeg = dog.yawDeg + 90f
                        bone.pitchDeg = 0f
                        bone.rollDeg = 0f
                        bone.idleSec = 0f
                        vfxOverlay.spawnExciteSpark(bone.x, bone.y + 0.08f, bone.z)

                        dog.propKind = PropSlotKind.DOG_BONE
                        dog.mission = DogMission3D.CHEW_BONE
                        dog.subStep = 1
                        dog.phaseTimer = 0f
                        dog.missionTimer = 5.2f + Random.nextFloat() * 3.0f
                    } else {
                        chooseNextMission(dog)
                    }
                }
            }
        }
    }

    /**
     * Lying happily chewing `prop_dog_bone.glb` positioned snugly between the front paws!
     */
    private fun updateChewBone(dog: DogAgent3D, dt: Float) {
        val bone = prop(PropSlotKind.DOG_BONE)
        if (!bone.active) {
            chooseNextMission(dog)
            return
        }
        when (dog.subStep) {
            0 -> {
                val arrived = steerTo(dog, bone.x, bone.z, dog.breed.walkSpeedMps * unifiedScale * energyFactor(), dt, arrivalDist = 0.28f * unifiedScale)
                if (arrived) {
                    val faceYaw = radToDeg(atan2(bone.x - dog.x, bone.z - dog.z))
                    if (faceYawSmooth(dog, faceYaw, dt)) {
                        dog.subStep = 1
                        dog.phaseTimer = 0f
                        dog.missionTimer = 5.5f + Random.nextFloat() * 3.0f
                    }
                } else if (dog.missionTimer <= 0f) {
                    chooseNextMission(dog)
                }
            }
            1 -> {
                brakeToStop(dog, dt)
                val fwd = degToRad(dog.yawDeg)
                if (bone.attachDogIdx < 0) {
                    bone.x = dog.x + sin(fwd) * 0.34f * unifiedScale
                    bone.y = floorWorldY + 0.04f * unifiedScale
                    bone.z = dog.z + cos(fwd) * 0.34f * unifiedScale
                    bone.yawDeg = dog.yawDeg + 90f
                    bone.idleSec = 0f
                }
                dog.desiredLookX = bone.x
                dog.desiredLookY = bone.y
                dog.desiredLookZ = bone.z
                dog.playClip(DogClips3D.CHEW_BONE, loop = true, fadeSec = 0.24f)
                if (dog.missionTimer <= 0f) {
                    if (Random.nextFloat() < 0.45f) {
                        // Proudly carry the bone away!
                        attachPropToBiteAnchor(bone, dog)
                        dog.propKind = PropSlotKind.DOG_BONE
                        dog.mission = DogMission3D.FETCH_CARRY_TOY
                        dog.subStep = 2
                        dog.tossDone = true
                        dog.targetX = pickSpacedTargetX(dog.index, dog.x, minStep = worldHalfWidth * 0.45f)
                        dog.missionTimer = 5.0f
                    } else {
                        chooseNextMission(dog)
                    }
                }
            }
        }
    }

    /**
     * Cozy 1-or-2 dog nap (`sleep_curled`) inside `prop_dog_bed.glb` or curled together on the floor,
     * emitting gentle floating `Zzz` bubbles!
     */
    private fun updateCuddleNap(dog: DogAgent3D, dt: Float) {
        val bed = prop(PropSlotKind.BED)
        when (dog.subStep) {
            0 -> {
                val arrived = steerTo(dog, dog.targetX, dog.targetZ, dog.breed.walkSpeedMps * 0.85f * unifiedScale * energyFactor(), dt, arrivalDist = 0.14f)
                if (arrived || dog.missionTimer < 5.5f) {
                    dog.subStep = 1
                    dog.phaseTimer = 0f
                    dog.inBed = bed.active && hypot(dog.x - bed.x, dog.z - bed.z) < 0.46f * unifiedScale
                    dog.missionTimer = (9.0f + Random.nextFloat() * 7.5f) * dog.breed.laziness
                }
            }
            1 -> {
                brakeToStop(dog, dt)
                dog.playClip(DogClips3D.SLEEP_CURLED, loop = true, fadeSec = 0.30f)
                dog.vfxEmitClock += dt
                if (dog.vfxEmitClock >= 1.15f) {
                    dog.vfxEmitClock = 0f
                    dog.vfxVariantCounter++
                    vfxOverlay.spawnSleepZzz(
                        worldX = dog.x,
                        worldY = dog.y + dog.breed.withersMeters * unifiedScale * 0.65f,
                        worldZ = dog.z,
                        sizeTier = dog.vfxVariantCounter
                    )
                }
                if (dog.missionTimer <= 0f) {
                    dog.inBed = false
                    dog.partnerIdx = -1
                    assignSimpleSoloMission(dog, DogMission3D.BIG_STRETCH, 1.75f)
                }
            }
        }
    }

    /**
     * Pack Chorus Howl (`PACK_HOWL`): leader starts `pack_howl` with floating musical notes,
     * and nearby dogs join in staggered harmony!
     */
    private fun updatePackHowl(dog: DogAgent3D, dt: Float) {
        brakeToStop(dog, dt)
        if (dog.howlDelaySec > 0f) {
            dog.howlDelaySec -= dt
            val leader = dogs.getOrNull(dog.partnerIdx)?.takeIf { it.active }
            if (leader != null) {
                dog.desiredLookX = leader.x
                dog.desiredLookY = leader.y + leader.breed.withersMeters * unifiedScale * 1.1f
                dog.desiredLookZ = leader.z
            }
            dog.playClip(DogClips3D.HEAD_TILT, loop = true, fadeSec = 0.20f)
            return
        }

        if (dog.subStep == 0) {
            dog.subStep = 1
            dog.phaseTimer = 0f
            dog.playClip(DogClips3D.PACK_HOWL, loop = false, fadeSec = 0.22f, restartIfSame = true)
        }

        val headH = dog.breed.withersMeters * unifiedScale * 1.25f
        dog.desiredLookX = dog.x
        dog.desiredLookY = dog.y + headH + 0.65f
        dog.desiredLookZ = dog.z + 0.45f

        dog.vfxEmitClock += dt
        if (dog.vfxEmitClock >= 0.42f && dog.phaseTimer in 0.22f..1.65f) {
            dog.vfxEmitClock = 0f
            dog.vfxVariantCounter++
            vfxOverlay.spawnHowlNote(dog.x, dog.y + headH, dog.z, dog.vfxVariantCounter)
        }

        if (dog.phaseTimer >= 1.92f) {
            dog.partnerIdx = -1
            chooseNextMission(dog)
        }
    }

    /**
     * Keep-Away (`KEEP_AWAY`): one dog trots/gallops proudly with a toy in `BiteAnchor`
     * while a packmate chases joyfully with `bark_burst` rings!
     */
    private fun updateKeepAway(dog: DogAgent3D, dt: Float) {
        val partner = dogs.getOrNull(dog.partnerIdx)?.takeIf { it.active && it.mission == DogMission3D.KEEP_AWAY }
        if (partner == null) {
            releaseDogProp(dog)
            dog.partnerIdx = -1
            chooseNextMission(dog)
            return
        }
        val isRunner = dog.subStep == 0
        if (isRunner) {
            // Runner carries toy in BiteAnchor and weaves playfully away from chaser!
            val spd = dog.breed.trotSpeedMps * 1.18f * unifiedScale * energyFactor()
            val arrived = steerTo(
                dog,
                dog.targetX,
                dog.targetZ,
                spd,
                dt,
                walkClip = DogClips3D.CARRY_TOY_WALK,
                trotClip = DogClips3D.CARRY_TOY_WALK,
                gallopClip = DogClips3D.GALLOP_CYCLE
            )
            if (arrived) {
                val fleeSide = if (partner.x >= 0f) -1f else 1f
                dog.targetX = (fleeSide * worldHalfWidth * (0.45f + Random.nextFloat() * 0.30f))
                    .coerceIn(-worldHalfWidth * 0.80f, worldHalfWidth * 0.80f)
                dog.targetZ = if (dog.z > 0f) -0.24f else 0.24f
            }
            if (dog.missionTimer <= 0f) {
                releaseDogProp(dog)
                dog.partnerIdx = -1
                chooseNextMission(dog)
            }
        } else {
            // Chaser pursues the runner & occasionally fires a playful bark burst!
            dog.desiredLookX = partner.x
            dog.desiredLookY = partner.y + partner.breed.withersMeters * unifiedScale * 0.9f
            dog.desiredLookZ = partner.z

            val dist = hypot(partner.x - dog.x, partner.z - dog.z)
            if (dog.phaseTimer > 2.4f && dist < 0.72f * unifiedScale) {
                brakeToStop(dog, dt)
                dog.playClip(DogClips3D.BARK_BURST, loop = false, fadeSec = 0.16f)
                if (dog.vfxEmitClock <= 0f) {
                    dog.vfxEmitClock = 0.8f
                    val fwd = degToRad(dog.yawDeg)
                    vfxOverlay.spawnBarkRing(
                        dog.x + sin(fwd) * 0.34f * unifiedScale,
                        dog.y + dog.breed.withersMeters * unifiedScale * 0.92f,
                        dog.z,
                        facingDirX = sin(fwd)
                    )
                }
                if (dog.phaseTimer > 3.15f) {
                    dog.phaseTimer = 0f
                    dog.vfxEmitClock = 0f
                }
            } else {
                val spd = (if (dist > 0.85f * unifiedScale) dog.breed.gallopSpeedMps else dog.breed.trotSpeedMps) *
                    unifiedScale * energyFactor()
                steerTo(dog, partner.x, partner.z, spd, dt, arrivalDist = 0.36f * unifiedScale)
            }

            if (dog.missionTimer <= 0f) {
                dog.partnerIdx = -1
                chooseNextMission(dog)
            }
        }
    }

    /**
     * Play-Tag (`PLAY_TAG`): play bow + bark burst invitation -> joyful reciprocal chase across floor!
     */
    private fun updatePlayTag(dog: DogAgent3D, dt: Float) {
        val partner = dogs.getOrNull(dog.partnerIdx)?.takeIf { it.active && it.mission == DogMission3D.PLAY_TAG }
        if (partner == null) {
            dog.partnerIdx = -1
            chooseNextMission(dog)
            return
        }
        dog.desiredLookX = partner.x
        dog.desiredLookY = partner.y + partner.breed.withersMeters * unifiedScale * 0.9f
        dog.desiredLookZ = partner.z

        when (dog.subStep) {
            0 -> {
                // Play bow invitation facing partner + bark ring
                brakeToStop(dog, dt)
                val faceYaw = radToDeg(atan2(partner.x - dog.x, partner.z - dog.z))
                faceYawSmooth(dog, faceYaw, dt)
                dog.playClip(DogClips3D.PLAY_BOW, loop = true, fadeSec = 0.20f)
                if (dog.phaseTimer in 0.45f..0.60f && dog.vfxEmitClock <= 0f) {
                    dog.vfxEmitClock = 1f
                    val fwd = degToRad(dog.yawDeg)
                    vfxOverlay.spawnBarkRing(
                        dog.x + sin(fwd) * 0.34f * unifiedScale,
                        dog.y + dog.breed.withersMeters * unifiedScale * 0.88f,
                        dog.z,
                        facingDirX = sin(fwd)
                    )
                }
                if (dog.phaseTimer >= 1.55f) {
                    dog.subStep = if (dog.index < partner.index) 1 else 2
                    dog.phaseTimer = 0f
                    dog.vfxEmitClock = 0f
                    dog.targetX = pickSpacedTargetX(dog.index, dog.x, minStep = worldHalfWidth * 0.65f)
                    dog.targetZ = if (dog.z > 0f) -0.24f else 0.24f
                }
            }
            1 -> {
                // Playful runner dashing across floor
                val arrived = steerTo(dog, dog.targetX, dog.targetZ, dog.breed.gallopSpeedMps * 0.95f * unifiedScale * energyFactor(), dt)
                if (arrived) {
                    dog.targetX = pickSpacedTargetX(dog.index, dog.x, minStep = worldHalfWidth * 0.60f)
                    dog.targetZ = -dog.targetZ
                }
                if (dog.missionTimer <= 0f) {
                    dog.partnerIdx = -1
                    chooseNextMission(dog)
                }
            }
            2 -> {
                // Playful chaser bounding after partner!
                val spd = dog.breed.gallopSpeedMps * 0.92f * unifiedScale * energyFactor()
                steerTo(dog, partner.x, partner.z, spd, dt, arrivalDist = 0.38f * unifiedScale)
                if (dog.missionTimer <= 0f) {
                    dog.partnerIdx = -1
                    chooseNextMission(dog)
                }
            }
        }
    }

    private fun updateLeaveScreen(dog: DogAgent3D, dt: Float) {
        val arrived = steerTo(dog, dog.targetX, dog.targetZ, dog.breed.trotSpeedMps * unifiedScale * energyFactor(), dt, arrivalDist = 0.16f)
        if (arrived || dog.missionTimer <= 0f) {
            releaseDogProp(dog)
            dog.active = false
            dog.partnerIdx = -1
        }
    }

    // ---- INTELLIGENT MISSION DIRECTOR (ZERO REPETITIVE PACING!) ----

    private fun chooseNextMission(dog: DogAgent3D) {
        dog.lastMission = dog.mission
        dog.subStep = 0
        dog.phaseTimer = 0f
        dog.vfxEmitClock = 0f
        dog.partnerIdx = -1
        dog.inBed = false
        dog.onIconLedge = false
        dog.howlDelaySec = 0f

        // 1. If a butterfly is actively fluttering right now, playful dogs often chase it!
        val bf = butterflyProp()
        if (bf.active && !bf.exiting && Random.nextFloat() < 0.45f * dog.breed.playfulness) {
            assignButterflyChaseMission(dog)
            return
        }

        // 2. If a loose tennis ball is rolling (e.g. from phone tilt!), notice & fetch it!
        val ball = prop(PropSlotKind.TENNIS_BALL)
        if (ball.active && ball.attachDogIdx < 0 && abs(ball.vx) > 0.28f && Random.nextFloat() < 0.65f) {
            assignFetchToyMission(dog, PropSlotKind.TENNIS_BALL)
            return
        }

        // 3. Weighted behavior selector tailored to each breed's personality + avoiding back-to-back repeats
        val highlightBoost = if (lastPackEventSec > 24f) 0.18f else 0f
        val roll = (Random.nextFloat() - highlightBoost).coerceIn(0f, 0.99f)

        // Try Home Screen App-Icon Parkour when on Home Screen!
        if (iconParkourCooldownSec <= 0f && dog.lastMission != DogMission3D.ICON_PARKOUR &&
            roll < 0.14f * dog.breed.athleticism
        ) {
            val ledge = findReachableIconLedge(dog)
            if (ledge != null && assignIconParkourMission(dog, ledge)) {
                lastPackEventSec = 0f
                return
            }
        }

        // Try Pack Social Event (Tug-of-War, Pack Howl, Keep-Away, Play-Tag, Cuddle Nap)
        if (socialEventCooldownSec <= 0f && roll < 0.34f) {
            val mate = findAvailablePartner(dog.index)
            if (mate != null) {
                socialEventCooldownSec = 14f + Random.nextFloat() * 10f
                lastPackEventSec = 0f
                when (Random.nextInt(5)) {
                    0 -> { assignTugWarMission(dog, mate); return }
                    1 -> { assignPackHowlChorus(dog); return }
                    2 -> { assignKeepAwayMission(dog, mate); return }
                    3 -> { assignPlayTagMission(dog, mate); return }
                    else -> { assignCuddleNapPair(dog, mate); return }
                }
            }
        }

        // Try Screen-Glass Nose Boop & 3D Tongue Lick!
        if (glassBoopCooldownSec <= 0f && dog.lastMission != DogMission3D.GLASS_BOOP_LICK &&
            roll < 0.44f * dog.breed.curiosity
        ) {
            lastPackEventSec = 0f
            assignGlassBoopMission(dog)
            return
        }

        // Try 3D Glowing Butterfly Spawn & Chase!
        if (butterflyCooldownSec <= 0f && !bf.active && roll < 0.54f) {
            lastPackEventSec = 0f
            spawnButterfly()
            assignButterflyChaseMission(dog)
            val buddy = findAvailablePartner(dog.index)
            if (buddy != null && Random.nextFloat() < 0.65f) {
                assignButterflyChaseMission(buddy)
            }
            return
        }

        // Try Fetch & Carry Toy (or spawn a fresh toy!)
        if (roll < 0.66f) {
            val toyKind = findOrSpawnFreeToy()
            if (toyKind != null) {
                assignFetchToyMission(dog, toyKind)
                return
            }
        }

        // Try Drag Bed / Cuddle Nap
        if (bedCooldownSec <= 0f && roll < 0.74f * dog.breed.laziness) {
            if (!prop(PropSlotKind.BED).active || Random.nextFloat() < 0.45f) {
                assignDragBedMission(dog)
            } else {
                assignSoloNapMission(dog)
            }
            return
        }

        // Rich solo canine repertoire (never repeats previous solo mission!)
        val soloPool = arrayOf(
            DogMission3D.ROAM,
            DogMission3D.SNIFF_EXPLORE,
            DogMission3D.ZOOMIES,
            DogMission3D.CHASE_TAIL,
            DogMission3D.EDGE_PEEK,
            DogMission3D.DIG_HOLE,
            DogMission3D.MARK_SPOT,
            DogMission3D.SCRATCH_EAR,
            DogMission3D.BIG_STRETCH,
            DogMission3D.SHAKE_OFF,
            DogMission3D.YAWN,
            DogMission3D.HEAD_TILT,
            DogMission3D.BELLY_ROLL,
            DogMission3D.SNEEZE,
            DogMission3D.SIT_REST,
            DogMission3D.LIE_REST
        )
        var picked = soloPool[Random.nextInt(soloPool.size)]
        if (picked == dog.lastMission) {
            picked = soloPool[(soloPool.indexOf(picked) + 1) % soloPool.size]
        }

        when (picked) {
            DogMission3D.ROAM -> {
                dog.mission = DogMission3D.ROAM
                dog.targetX = pickSpacedTargetX(dog.index, dog.x, minStep = worldHalfWidth * 0.46f)
                dog.targetZ = pickLeastCrowdedLaneZ()
                dog.missionTimer = 7.5f + Random.nextFloat() * 4.0f
            }
            DogMission3D.SNIFF_EXPLORE -> {
                dog.mission = DogMission3D.SNIFF_EXPLORE
                dog.targetX = pickSpacedTargetX(dog.index, dog.x, minStep = worldHalfWidth * 0.36f)
                dog.targetZ = pickLeastCrowdedLaneZ()
                dog.missionTimer = 6.5f + Random.nextFloat() * 3.5f
            }
            DogMission3D.ZOOMIES -> {
                dog.mission = DogMission3D.ZOOMIES
                dog.missionTimer = 10f
            }
            DogMission3D.CHASE_TAIL -> {
                dog.mission = DogMission3D.CHASE_TAIL
                dog.missionTimer = 2.6f + Random.nextFloat() * 1.4f
            }
            DogMission3D.EDGE_PEEK -> {
                dog.mission = DogMission3D.EDGE_PEEK
                dog.peekSide = if (dog.x < 0f) -1f else 1f
                dog.missionTimer = 12f
            }
            DogMission3D.DIG_HOLE -> {
                dog.mission = DogMission3D.DIG_HOLE
                dog.targetX = pickSpacedTargetX(dog.index, dog.x, minStep = worldHalfWidth * 0.30f)
                dog.targetZ = pickLeastCrowdedLaneZ()
                dog.missionTimer = 9f
            }
            DogMission3D.MARK_SPOT -> {
                dog.mission = DogMission3D.MARK_SPOT
                val edgeSign = if (dog.x < 0f) -1f else 1f
                dog.targetX = edgeSign * worldHalfWidth * (0.64f + Random.nextFloat() * 0.14f)
                dog.targetZ = (-0.22f + Random.nextFloat() * 0.18f).coerceIn(LANE_MIN_Z, LANE_MAX_Z)
                dog.missionTimer = 10f
            }
            DogMission3D.SCRATCH_EAR -> assignSimpleSoloMission(dog, DogMission3D.SCRATCH_EAR, 2.7f + Random.nextFloat() * 1.4f)
            DogMission3D.BIG_STRETCH -> assignSimpleSoloMission(dog, DogMission3D.BIG_STRETCH, 1.75f)
            DogMission3D.SHAKE_OFF -> assignSimpleSoloMission(dog, DogMission3D.SHAKE_OFF, 1.15f)
            DogMission3D.YAWN -> assignSimpleSoloMission(dog, DogMission3D.YAWN, 1.55f)
            DogMission3D.HEAD_TILT -> assignSimpleSoloMission(dog, DogMission3D.HEAD_TILT, 2.5f + Random.nextFloat() * 1.2f)
            DogMission3D.BELLY_ROLL -> assignSimpleSoloMission(dog, DogMission3D.BELLY_ROLL, 3.2f + Random.nextFloat() * 1.6f)
            DogMission3D.SNEEZE -> assignSimpleSoloMission(dog, DogMission3D.SNEEZE, 0.98f)
            DogMission3D.SIT_REST -> {
                dog.mission = DogMission3D.SIT_REST
                dog.targetX = pickSpacedTargetX(dog.index, dog.x, minStep = worldHalfWidth * 0.28f)
                dog.targetZ = dog.homeLaneZ
                dog.missionTimer = 9f
            }
            else -> {
                dog.mission = DogMission3D.LIE_REST
                dog.targetX = pickSpacedTargetX(dog.index, dog.x, minStep = worldHalfWidth * 0.28f)
                dog.targetZ = dog.homeLaneZ
                dog.missionTimer = 10f
            }
        }
    }

    // ---- MISSION ASSIGNERS ----

    private fun assignSimpleSoloMission(dog: DogAgent3D, mission: DogMission3D, durationSec: Float) {
        dog.mission = mission
        dog.subStep = 0
        dog.phaseTimer = 0f
        dog.vfxEmitClock = 0f
        dog.missionTimer = durationSec
    }

    private fun assignFetchToyMission(dog: DogAgent3D, kind: PropSlotKind) {
        dog.mission = DogMission3D.FETCH_CARRY_TOY
        dog.propKind = kind
        dog.subStep = 0
        dog.phaseTimer = 0f
        dog.tossDone = false
        dog.missionTimer = 11f
    }

    private fun assignTugWarMission(dogA: DogAgent3D, dogB: DogAgent3D) {
        val rope = prop(PropSlotKind.ROPE_TUG)
        val centerX = ((dogA.x + dogB.x) * 0.5f).coerceIn(-worldHalfWidth * 0.42f, worldHalfWidth * 0.42f)
        val laneZ = 0.06f
        rope.active = true
        rope.clearAttachments()
        rope.x = centerX
        rope.y = floorWorldY + 0.04f * unifiedScale
        rope.z = laneZ
        rope.vx = 0f
        rope.vy = 0f
        rope.vz = 0f
        rope.idleSec = 0f

        dogA.mission = DogMission3D.TUG_WAR
        dogA.partnerIdx = dogB.index
        dogA.propKind = PropSlotKind.ROPE_TUG
        dogA.subStep = 0
        dogA.phaseTimer = 0f
        dogA.targetX = centerX
        dogA.targetZ = laneZ
        dogA.missionTimer = 12f

        dogB.mission = DogMission3D.TUG_WAR
        dogB.partnerIdx = dogA.index
        dogB.propKind = PropSlotKind.ROPE_TUG
        dogB.subStep = 0
        dogB.phaseTimer = 0f
        dogB.targetX = centerX
        dogB.targetZ = laneZ
        dogB.missionTimer = 12f
    }

    private fun assignDragBedMission(dog: DogAgent3D) {
        dog.mission = DogMission3D.DRAG_BED
        dog.subStep = 0
        dog.phaseTimer = 0f
        dog.bedTargetX = (if (Random.nextBoolean()) -1f else 1f) * worldHalfWidth * (0.28f + Random.nextFloat() * 0.24f)
        dog.bedTargetZ = -0.22f
        dog.missionTimer = 14f
    }

    private fun assignSoloNapMission(dog: DogAgent3D) {
        val bed = prop(PropSlotKind.BED)
        dog.mission = DogMission3D.CUDDLE_NAP
        dog.subStep = 0
        dog.phaseTimer = 0f
        if (bed.active) {
            dog.targetX = bed.x
            dog.targetZ = bed.z
        } else {
            dog.targetX = pickSpacedTargetX(dog.index, dog.x, minStep = worldHalfWidth * 0.25f)
            dog.targetZ = -0.24f
        }
        dog.missionTimer = 10f
    }

    private fun assignCuddleNapPair(dogA: DogAgent3D, dogB: DogAgent3D) {
        val bed = prop(PropSlotKind.BED)
        val spotX = if (bed.active) bed.x else (if (Random.nextBoolean()) -0.35f else 0.35f) * worldHalfWidth
        val spotZ = if (bed.active) bed.z else -0.22f
        val offset = 0.22f * unifiedScale

        dogA.mission = DogMission3D.CUDDLE_NAP
        dogA.partnerIdx = dogB.index
        dogA.subStep = 0
        dogA.targetX = spotX - offset
        dogA.targetZ = spotZ
        dogA.missionTimer = 10f

        dogB.mission = DogMission3D.CUDDLE_NAP
        dogB.partnerIdx = dogA.index
        dogB.subStep = 0
        dogB.targetX = spotX + offset
        dogB.targetZ = spotZ + 0.05f
        dogB.missionTimer = 10f
    }

    private fun assignGlassBoopMission(dog: DogAgent3D) {
        dog.mission = DogMission3D.GLASS_BOOP_LICK
        dog.subStep = 0
        dog.phaseTimer = 0f
        dog.boopStamped = false
        dog.targetX = (Random.nextFloat() - 0.5f) * worldHalfWidth * 0.44f
        dog.targetZ = 1.35f
        dog.missionTimer = 11f
    }

    private fun assignButterflyChaseMission(dog: DogAgent3D) {
        dog.mission = DogMission3D.CHASE_BUTTERFLY
        dog.subStep = 0
        dog.phaseTimer = 0f
        dog.missionTimer = 9.5f + Random.nextFloat() * 3.5f
    }

    private fun assignPackHowlChorus(leader: DogAgent3D) {
        leader.mission = DogMission3D.PACK_HOWL
        leader.subStep = 0
        leader.phaseTimer = 0f
        leader.howlDelaySec = 0f
        leader.partnerIdx = -1
        leader.missionTimer = 2.6f

        var joinCount = 0
        for (other in dogs) {
            if (other.index == leader.index || !other.active || !other.onGround || other.inBed || other.onIconLedge) continue
            if (other.mission == DogMission3D.TUG_WAR || other.mission == DogMission3D.GLASS_BOOP_LICK ||
                other.mission == DogMission3D.DRAG_BED || other.mission == DogMission3D.LEAVE_SCREEN
            ) continue
            releaseDogProp(other)
            other.mission = DogMission3D.PACK_HOWL
            other.subStep = 0
            other.phaseTimer = 0f
            other.partnerIdx = leader.index
            other.howlDelaySec = 0.35f + joinCount * 0.28f
            other.missionTimer = 3.2f
            joinCount++
        }
    }

    private fun assignKeepAwayMission(runner: DogAgent3D, chaser: DogAgent3D) {
        val toyKind = findOrSpawnFreeToy() ?: PropSlotKind.SQUEAKY_PLUSH
        val toy = prop(toyKind)
        attachPropToBiteAnchor(toy, runner)

        runner.mission = DogMission3D.KEEP_AWAY
        runner.partnerIdx = chaser.index
        runner.propKind = toyKind
        runner.subStep = 0 // runner
        runner.phaseTimer = 0f
        runner.targetX = pickSpacedTargetX(runner.index, runner.x, minStep = worldHalfWidth * 0.65f)
        runner.targetZ = pickLeastCrowdedLaneZ()
        runner.missionTimer = 7.5f + Random.nextFloat() * 2.5f

        chaser.mission = DogMission3D.KEEP_AWAY
        chaser.partnerIdx = runner.index
        chaser.propKind = null
        chaser.subStep = 1 // chaser
        chaser.phaseTimer = 0f
        chaser.vfxEmitClock = 0f
        chaser.missionTimer = runner.missionTimer
    }

    private fun assignPlayTagMission(dogA: DogAgent3D, dogB: DogAgent3D) {
        val dur = 6.8f + Random.nextFloat() * 2.5f
        dogA.mission = DogMission3D.PLAY_TAG
        dogA.partnerIdx = dogB.index
        dogA.subStep = 0
        dogA.phaseTimer = 0f
        dogA.vfxEmitClock = 0f
        dogA.missionTimer = dur

        dogB.mission = DogMission3D.PLAY_TAG
        dogB.partnerIdx = dogA.index
        dogB.subStep = 0
        dogB.phaseTimer = 0f
        dogB.vfxEmitClock = 0f
        dogB.missionTimer = dur
    }

    // ---- HOME SCREEN APP-ICON LEDGE PARKOUR CALIBRATION ----

    private fun findReachableIconLedge(dog: DogAgent3D): PlatformLedge? {
        if (CompanionRuntimeBus.visibilityState.value != VisibilityState.ACTIVE_HOME) return null
        val ledges = CompanionRuntimeBus.detectedLedges.value
        if (ledges.isEmpty()) return null

        val minW = 42f * lastDensity
        val minTopY = lastFloorPx - lastScreenH * 0.48f
        val maxTopY = lastFloorPx - lastScreenH * 0.11f
        var best: PlatformLedge? = null
        var bestScore = Float.MAX_VALUE

        for (i in ledges.indices) {
            val l = ledges[i]
            if (l.isFloor) continue
            if (l.width < minW) continue
            if (l.topY < minTopY || l.topY > maxTopY) continue
            if (l.centerX < lastScreenW * 0.14f || l.centerX > lastScreenW * 0.86f) continue

            var occupied = false
            for (other in dogs) {
                if (other.active && other.index != dog.index &&
                    other.mission == DogMission3D.ICON_PARKOUR && other.perchLedgeId == l.id
                ) {
                    occupied = true
                    break
                }
            }
            if (occupied) continue
            val score = Random.nextFloat()
            if (score < bestScore) {
                bestScore = score
                best = l
            }
        }
        return best
    }

    private fun assignIconParkourMission(dog: DogAgent3D, ledge: PlatformLedge): Boolean {
        val b = bridge ?: return false
        val targetZ = 0.04f

        // Calibrate exact world (X, Y) at Z = targetZ that projects right onto (ledge.centerX, ledge.topY)!
        val p0 = b.worldToScreen(0f, floorWorldY, targetZ)
        val pX = b.worldToScreen(1f, floorWorldY, targetZ)
        val pY = b.worldToScreen(0f, floorWorldY + 1f, targetZ)
        if (p0.size < 2 || pX.size < 2 || pY.size < 2) return false

        val pxPerMeterX = (pX[0] - p0[0]).takeIf { it.isFinite() && abs(it) > 20f } ?: return false
        val pxPerMeterY = (p0[1] - pY[1]).takeIf { it.isFinite() && abs(it) > 20f } ?: return false

        // Map icon screen X through screenToWorldFloor first, then refine (wx, wy) via worldToScreen!
        val floorMapped = b.screenToWorldFloor(ledge.centerX, lastFloorPx)
        var wx = if (floorMapped.isNotEmpty() && floorMapped[0].isFinite()) {
            floorMapped[0]
        } else {
            (ledge.centerX - p0[0]) / pxPerMeterX
        }
        var wy = floorWorldY + (p0[1] - ledge.topY) / pxPerMeterY

        // 2 quick refinement steps so dog paws land pixel-exact on the app icon's top border!
        repeat(2) {
            val proj = b.worldToScreen(wx, wy, targetZ)
            if (proj.size >= 2 && proj[0].isFinite() && proj[1].isFinite()) {
                wx += (ledge.centerX - proj[0]) / pxPerMeterX
                wy += (proj[1] - ledge.topY) / pxPerMeterY
            }
        }

        if (!wx.isFinite() || !wy.isFinite() || wy <= floorWorldY + 0.14f || wy > floorWorldY + 3.2f) {
            return false
        }

        dog.mission = DogMission3D.ICON_PARKOUR
        dog.subStep = 0
        dog.phaseTimer = 0f
        dog.perchLedgeId = ledge.id
        dog.perchWorldX = wx.coerceIn(-worldHalfWidth * 0.84f, worldHalfWidth * 0.84f)
        dog.perchWorldY = wy
        dog.perchWorldZ = targetZ

        val approachSide = if (dog.x <= dog.perchWorldX) -1f else 1f
        dog.targetX = (dog.perchWorldX + approachSide * 0.54f * unifiedScale)
            .coerceIn(-worldHalfWidth * 0.84f, worldHalfWidth * 0.84f)
        dog.targetZ = targetZ
        dog.missionTimer = 10f
        return true
    }

    // ---- DEPTH-LANE PASSING (3-6 DOGS WITHOUT COLLISION OR JITTER!) ----

    private fun resolveDepthLanePassing(dt: Float) {
        for (d in dogs) {
            if (!d.active) continue
            d.lanePassBiasZ *= exp(-3.5f * dt)
        }

        val passDistX = 0.72f * unifiedScale
        for (i in dogs.indices) {
            val a = dogs[i]
            if (!a.active || a.inBed || a.onIconLedge || a.mission == DogMission3D.TUG_WAR ||
                a.mission == DogMission3D.GLASS_BOOP_LICK || a.mission == DogMission3D.CUDDLE_NAP
            ) continue

            for (j in (i + 1) until dogs.size) {
                val b = dogs[j]
                if (!b.active || b.inBed || b.onIconLedge || b.mission == DogMission3D.TUG_WAR ||
                    b.mission == DogMission3D.GLASS_BOOP_LICK || b.mission == DogMission3D.CUDDLE_NAP
                ) continue

                if (abs(a.x - b.x) < passDistX && abs(a.z - b.z) < 0.24f) {
                    val aInFront = if (abs(a.z - b.z) > 0.04f) a.z > b.z else a.index < b.index
                    val nudge = 0.22f
                    if (aInFront) {
                        a.lanePassBiasZ = min(0.32f, a.lanePassBiasZ + nudge * dt * 4f)
                        b.lanePassBiasZ = max(-0.32f, b.lanePassBiasZ - nudge * dt * 4f)
                    } else {
                        a.lanePassBiasZ = max(-0.32f, a.lanePassBiasZ - nudge * dt * 4f)
                        b.lanePassBiasZ = min(0.32f, b.lanePassBiasZ + nudge * dt * 4f)
                    }
                }
            }
        }
    }

    // ---- 3D PROP PHYSICS, BUTTERFLY FLIGHT & PHONE TILT BALL ROLL ----

    private fun updateProps(dt: Float) {
        val gravity = 6.2f * unifiedScale
        // Subtle downhill acceleration when tilting phone left/right
        val tiltAccelX = -CompanionRuntimeBus.phoneTiltX * 2.15f * unifiedScale

        for (i in props.indices) {
            val p = props[i]
            if (!p.active) continue
            p.squashPulse = max(0f, p.squashPulse - dt * 3.8f)

            // 1. Animated 3D Butterfly Lissajous Flight!
            if (p.kind == PropSlotKind.BUTTERFLY) {
                p.animTimeSec += dt * 1.15f
                p.flightClock += dt
                val t = p.flightClock
                if (t >= p.flightDuration) p.exiting = true

                val prevX = p.x
                val prevY = p.y
                val prevZ = p.z

                if (p.exiting) {
                    p.x += 0.65f * unifiedScale * dt
                    p.y += 0.92f * unifiedScale * dt
                    p.z -= 0.15f * dt
                    if (p.y > floorWorldY + 2.6f * unifiedScale || abs(p.x) > worldHalfWidth + 1.2f) {
                        p.active = false
                        butterflyCooldownSec = 22f + Random.nextFloat() * 14f
                    }
                } else {
                    val targetX = sin(t * 0.85f) * worldHalfWidth * 0.72f
                    val targetY = floorWorldY + (0.48f + 0.30f * sin(t * 1.95f) + 0.14f * cos(t * 3.1f)) * unifiedScale
                    val targetZ = (0.24f * sin(t * 1.32f)).coerceIn(-0.28f, 0.34f)
                    val follow = (1f - exp(-4.0f * dt)).coerceIn(0f, 1f)
                    p.x += (targetX - p.x) * follow
                    p.y += (targetY - p.y) * follow
                    p.z += (targetZ - p.z) * follow
                }

                val dx = p.x - prevX
                val dy = p.y - prevY
                val dz = p.z - prevZ
                if (hypot(dx, dz) > 0.001f) {
                    p.yawDeg = radToDeg(atan2(dx, dz))
                    p.pitchDeg = (-dy / dt.coerceAtLeast(0.01f) * 14f).coerceIn(-28f, 28f)
                    p.rollDeg = sin(t * 5.2f) * 18f
                }
                continue
            }

            // 2. Dog bed rests quietly on floor when not actively dragged
            if (p.kind == PropSlotKind.BED) {
                p.y = floorWorldY
                continue
            }

            // 3. Validate BiteAnchor / Tug-span attachments
            if (p.spanFromDogIdx >= 0 || p.spanToDogIdx >= 0) {
                val dogA = dogs.getOrNull(p.spanFromDogIdx)?.takeIf { it.active }
                val dogB = dogs.getOrNull(p.spanToDogIdx)?.takeIf { it.active }
                if (dogA != null && dogB != null) {
                    p.x = (dogA.x + dogB.x) * 0.5f
                    p.y = floorWorldY + ((dogA.breed.withersMeters + dogB.breed.withersMeters) * 0.34f * unifiedScale)
                    p.z = (dogA.z + dogB.z) * 0.5f
                    p.idleSec = 0f
                    continue
                } else {
                    p.clearAttachments()
                }
            }
            if (p.attachDogIdx >= 0) {
                val holder = dogs.getOrNull(p.attachDogIdx)?.takeIf { it.active }
                if (holder != null) {
                    val fwd = degToRad(holder.yawDeg)
                    p.x = holder.x + sin(fwd) * 0.34f * unifiedScale
                    p.y = holder.y + holder.breed.withersMeters * unifiedScale * 0.72f
                    p.z = holder.z + cos(fwd) * 0.34f * unifiedScale
                    p.yawDeg = holder.yawDeg
                    p.idleSec = 0f
                    continue
                } else {
                    p.clearAttachments()
                }
            }

            // 4. Loose floor/air toy physics (tennis ball, bone, plush, rope)
            p.idleSec += dt
            val propRadius = when (p.kind) {
                PropSlotKind.TENNIS_BALL -> 0.042f * unifiedScale
                PropSlotKind.DOG_BONE -> 0.040f * unifiedScale
                PropSlotKind.SQUEAKY_PLUSH -> 0.060f * unifiedScale
                PropSlotKind.ROPE_TUG -> 0.036f * unifiedScale
                else -> 0.04f * unifiedScale
            }

            // Tennis ball & plush respond gently to phone tilt!
            if (p.kind == PropSlotKind.TENNIS_BALL) {
                p.vx += tiltAccelX * dt
            } else if (p.kind == PropSlotKind.SQUEAKY_PLUSH && abs(tiltAccelX) > 0.75f) {
                p.vx += tiltAccelX * 0.35f * dt
            }

            p.vy -= gravity * dt
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.z = (p.z + p.vz * dt).coerceIn(LANE_MIN_Z, LANE_MAX_Z)

            val floorRestY = floorWorldY + propRadius
            if (p.y <= floorRestY) {
                p.y = floorRestY
                if (abs(p.vy) > 0.35f * unifiedScale) {
                    val bounce = if (p.kind == PropSlotKind.TENNIS_BALL) 0.62f else 0.28f
                    p.vy = abs(p.vy) * bounce
                } else {
                    p.vy = 0f
                }
                val drag = if (p.kind == PropSlotKind.TENNIS_BALL) 1.35f else 4.2f
                p.vx *= exp(-drag * dt)
                p.vz *= exp(-4.5f * dt)
            }

            // Soft wall bounce off screen edges
            val wallX = max(0.35f, worldHalfWidth - 0.16f * unifiedScale)
            if (p.x < -wallX) {
                p.x = -wallX
                p.vx = abs(p.vx) * 0.68f
            } else if (p.x > wallX) {
                p.x = wallX
                p.vx = -abs(p.vx) * 0.68f
            }

            // Realistic ball roll spin
            if (p.kind == PropSlotKind.TENNIS_BALL) {
                p.rollDeg = normalizeAngleDeg(p.rollDeg - (p.vx / propRadius.coerceAtLeast(0.02f)) * 57.3f * dt)
            }

            // Retire idle loose props quietly after ~36s so stage never feels cluttered
            if (p.idleSec > 36f) {
                p.active = false
            }
        }
    }

    private fun spawnButterfly() {
        val bf = butterflyProp()
        val entryLeft = Random.nextBoolean()
        bf.active = true
        bf.clearAttachments()
        bf.x = if (entryLeft) -(worldHalfWidth + 0.35f) else (worldHalfWidth + 0.35f)
        bf.y = floorWorldY + 0.95f * unifiedScale
        bf.z = 0.12f
        bf.animTimeSec = 0f
        bf.flightClock = 0f
        bf.flightDuration = 11.5f + Random.nextFloat() * 4.0f
        bf.exiting = false
        bf.scaleBoost = 1.35f
        butterflyCooldownSec = 26f
    }

    private fun spawnLooseProp(kind: PropSlotKind, x: Float, y: Float, z: Float): PropActor3D {
        val p = prop(kind)
        p.active = true
        p.clearAttachments()
        p.x = x.coerceIn(-worldHalfWidth * 0.72f, worldHalfWidth * 0.72f)
        p.y = y
        p.z = z.coerceIn(LANE_MIN_Z, LANE_MAX_Z)
        p.vx = (if (Random.nextBoolean()) 1f else -1f) * 0.45f * unifiedScale
        p.vy = 0.65f * unifiedScale
        p.vz = 0f
        p.yawDeg = Random.nextFloat() * 360f
        p.pitchDeg = 0f
        p.rollDeg = 0f
        p.scaleBoost = when (kind) {
            PropSlotKind.TENNIS_BALL -> 1.25f
            PropSlotKind.BUTTERFLY -> 1.35f
            else -> 1.0f
        }
        p.squashPulse = 0f
        p.idleSec = 0f
        return p
    }

    private fun findOrSpawnFreeToy(): PropSlotKind? {
        val toyKinds = arrayOf(PropSlotKind.TENNIS_BALL, PropSlotKind.SQUEAKY_PLUSH, PropSlotKind.DOG_BONE)
        for (k in toyKinds) {
            val p = prop(k)
            if (p.active && p.attachDogIdx < 0 && p.spanFromDogIdx < 0) return k
        }
        if (toySpawnCooldownSec > 0f) return null
        toySpawnCooldownSec = 10f
        val chosen = toyKinds[Random.nextInt(toyKinds.size)]
        spawnLooseProp(
            kind = chosen,
            x = (Random.nextFloat() - 0.5f) * worldHalfWidth * 0.9f,
            y = floorWorldY + 0.45f * unifiedScale,
            z = pickLeastCrowdedLaneZ()
        )
        return chosen
    }

    private fun attachPropToBiteAnchor(prop: PropActor3D, dog: DogAgent3D) {
        prop.active = true
        prop.clearAttachments()
        prop.attachDogIdx = dog.index
        prop.attachBoneName = BONE_BITE_ANCHOR
        prop.localOffsetX = 0f
        prop.localOffsetY = 0f
        prop.localOffsetZ = 0f
        prop.idleSec = 0f
    }

    private fun releaseDogProp(dog: DogAgent3D) {
        val kind = dog.propKind ?: return
        val p = prop(kind)
        if (p.attachDogIdx == dog.index) {
            p.clearAttachments()
            p.vy = 0.25f * unifiedScale
            p.vx = dog.vx * 0.4f
        }
        if (p.spanFromDogIdx == dog.index || p.spanToDogIdx == dog.index) {
            p.clearAttachments()
        }
        dog.propKind = null
    }

    // ---- PUSH SCENE SNAPSHOT TO FILAMENT 3D BRIDGE ----

    private fun pushSceneToBridge(activeBridge: DogPack3DRenderBridge) {
        dogTransformsScratch.clear()
        for (i in dogs.indices) {
            val d = dogs[i]
            val dogScale = unifiedScale * d.breed.baseScale
            val altitude = max(0f, d.y - d.groundY)
            val shadowScale = (1f / (1f + altitude * 0.65f)).coerceIn(0.45f, 1.05f)
            val shadowAlpha = when {
                !d.active -> 0f
                d.inBed -> 0.25f
                d.onIconLedge -> 0.52f
                else -> (0.72f * shadowScale).coerceIn(0.20f, 0.78f)
            }
            dogTransformsScratch.add(
                Dog3DTransform(
                    breedId = d.breed.breedId,
                    worldX = d.x,
                    worldY = d.y,
                    worldZ = d.z,
                    yawDeg = d.yawDeg,
                    pitchDeg = d.pitchDeg,
                    rollDeg = d.rollDeg,
                    scale = dogScale,
                    clipName = d.clipName,
                    clipTimeSec = d.clipTimeSec,
                    clipLoop = d.clipLoop,
                    prevClipName = d.prevClipName,
                    prevClipTimeSec = d.prevClipTimeSec,
                    crossFadeAlpha = d.crossFadeAlpha(),
                    lookAtX = d.lookAtX,
                    lookAtY = d.lookAtY,
                    lookAtZ = d.lookAtZ,
                    shadowAlpha = shadowAlpha,
                    shadowScale = shadowScale,
                    visible = d.active
                )
            )
        }

        propStatesScratch.clear()
        for (i in props.indices) {
            val p = props[i]
            val baseS = unifiedScale * p.scaleBoost
            val squish = sin(p.squashPulse * PI.toFloat()) * 0.22f
            val sx = baseS * (1f + squish)
            val sy = baseS * (1f - squish * 0.7f)
            val sz = baseS * (1f + squish)

            val attachDogId = if (p.attachDogIdx >= 0) dogs[p.attachDogIdx].breed.breedId else ""
            val spanFromId = if (p.spanFromDogIdx >= 0) dogs[p.spanFromDogIdx].breed.breedId else ""
            val spanToId = if (p.spanToDogIdx >= 0) dogs[p.spanToDogIdx].breed.breedId else ""

            val attached = attachDogId.isNotEmpty() || (spanFromId.isNotEmpty() && spanToId.isNotEmpty())
            val propShadowAlpha = when {
                !p.active -> 0f
                p.kind == PropSlotKind.BUTTERFLY -> 0.22f
                attached -> 0.18f
                else -> 0.58f
            }
            val propShadowScale = when (p.kind) {
                PropSlotKind.BED -> 1.15f
                PropSlotKind.BUTTERFLY -> 0.35f
                else -> 0.65f
            }

            propStatesScratch.add(
                Prop3DState(
                    id = p.kind.id,
                    assetFile = p.kind.assetFile,
                    worldX = p.x,
                    worldY = p.y,
                    worldZ = p.z,
                    yawDeg = p.yawDeg,
                    pitchDeg = p.pitchDeg,
                    rollDeg = p.rollDeg,
                    scaleX = sx,
                    scaleY = sy,
                    scaleZ = sz,
                    animTimeSec = p.animTimeSec,
                    attachToDogId = attachDogId,
                    attachBoneName = p.attachBoneName,
                    localOffsetX = p.localOffsetX,
                    localOffsetY = p.localOffsetY,
                    localOffsetZ = p.localOffsetZ,
                    spanFromDogId = spanFromId,
                    spanToDogId = spanToId,
                    shadowAlpha = propShadowAlpha,
                    shadowScale = propShadowScale,
                    visible = p.active
                )
            )
        }

        activeBridge.updateScene(dogTransformsScratch, propStatesScratch, floorWorldY)
    }

    // ---- SPATIAL & SOCIAL HELPERS ----

    private fun prop(kind: PropSlotKind): PropActor3D = props[kind.ordinal]
    private fun butterflyProp(): PropActor3D = props[PropSlotKind.BUTTERFLY.ordinal]

    private fun findAvailablePartner(selfIdx: Int): DogAgent3D? {
        val start = Random.nextInt(dogs.size)
        for (k in dogs.indices) {
            val d = dogs[(start + k) % dogs.size]
            if (d.index == selfIdx || !d.active || !d.onGround || d.inBed || d.onIconLedge || d.partnerIdx >= 0) continue
            if (d.mission == DogMission3D.ROAM || d.mission == DogMission3D.SIT_REST ||
                d.mission == DogMission3D.SNIFF_EXPLORE || d.mission == DogMission3D.HEAD_TILT
            ) {
                return d
            }
        }
        return null
    }

    /**
     * Chooses a deliberate well-spaced destination so dogs never pace back-and-forth in tiny loops.
     */
    private fun pickSpacedTargetX(selfIdx: Int, curX: Float, minStep: Float): Float {
        val bound = max(0.40f, worldHalfWidth * 0.78f)
        val minOtherGap = 0.62f * unifiedScale
        var bestX = (Random.nextFloat() * 2f - 1f) * bound
        var bestScore = -1e6f

        for (attempt in 0 until 14) {
            val cand = (Random.nextFloat() * 2f - 1f) * bound
            val travel = abs(cand - curX)
            var minOther = 10f
            for (d in dogs) {
                if (!d.active || d.index == selfIdx) continue
                minOther = min(minOther, abs(cand - d.x))
            }
            if (travel >= minStep && minOther >= minOtherGap) return cand
            val score = min(travel, minStep) + min(minOther, minOtherGap)
            if (score > bestScore) {
                bestScore = score
                bestX = cand
            }
        }
        return bestX
    }

    companion object {
        private const val DEFAULT_CONCURRENT_DOGS = 3
        private const val LANE_MIN_Z = -0.35f
        private const val LANE_MAX_Z = 0.35f
        private const val BONE_BITE_ANCHOR = "BiteAnchor"
        private const val BONE_PEE_ANCHOR = "PeeAnchor"
        private const val MOTION_SOURCE_KEY = "dog_pack_3d"

        private fun degToRad(deg: Float): Float = (deg * (PI / 180.0)).toFloat()
        private fun radToDeg(rad: Float): Float = (rad * (180.0 / PI)).toFloat()
        private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

        private fun normalizeAngleDeg(deg: Float): Float {
            var a = deg % 360f
            if (a > 180f) a -= 360f
            if (a <= -180f) a += 360f
            return a
        }
    }
}
