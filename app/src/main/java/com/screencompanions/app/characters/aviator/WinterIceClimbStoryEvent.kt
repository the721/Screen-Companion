package com.screencompanions.app.characters.aviator

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import com.screencompanions.app.engine.SpecialEventController
import com.screencompanions.app.model.PlatformLedge
import com.screencompanions.app.model.ScreenMetrics
import com.screencompanions.app.state.CompanionRuntimeBus
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Long-Form Winter Expedition, Ice Wall Climb & Tilt-Reactive Meltwater Story (~145s):
 * Snowfall blankets icons & floor; crystalline ice walls form along both screen sides (~0.5" below status bar);
 * Ace in winter gear walks from far distance to full size, pitches a 4-season tent, naps, brews & drinks
 * campfire coffee at a table & chair using realistic fire, packs gear, climbs the ice wall with ice picks &
 * safety rope (clinging, falling & rope-catching on phone movement!), climbs over top, and triggers snow/ice
 * melting into a detailed tilt-sloshing water layer at the bottom before receding cleanly.
 */
class WinterIceClimbStoryEvent(
    private val rig: AceCartoonRig
) : SpecialEventController {

    private enum class Phase {
        SNOW_AND_ICE_BUILD,
        APPROACH_FROM_DISTANCE,
        TRUDGE_AND_PITCH_TENT,
        TENT_NAP,
        CAMPFIRE_AND_COFFEE,
        PACK_GEAR,
        ICE_WALL_CLIMB,
        CLIMB_OVER_TOP,
        MELT_AND_SLOSH_WATER
    }

    private enum class ClimbState {
        NORMAL,
        CLINGING,
        FALLING_TO_ROPE,
        RECOVERING_UP_ROPE
    }

    override var reEntrySide: Int = 1
        private set

    private val scarf = ScarfPhysics(nodeCount = 7)
    private val pose = AcePose3D()
    private val realisticFire = RealisticFireRenderer()

    private val bodyYawSpring = SpringScalar(0f)
    private val headYawSpring = SpringScalar(0f)
    private val headPitchSpring = SpringScalar(0f)
    private val headRollSpring = SpringScalar(0f)
    private val torsoLeanSpring = SpringScalar(0f)

    private var phase: Phase = Phase.SNOW_AND_ICE_BUILD
    private var phaseElapsedSec: Float = 0f
    private var totalElapsedSec: Float = 0f
    private var activeScale: Float = 1f

    // Screen & camp layout anchors
    private var climbSide: Int = -1 // -1 = left ice wall, +1 = right ice wall
    private var floorY: Float = 2100f
    private var iceTopY: Float = 260f
    private var wallEdgeX: Float = 60f
    private var campX: Float = 260f
    private var fireX: Float = 360f
    private var chairX: Float = 270f
    private var tableX: Float = 315f

    // Environment accumulation & melt progress
    private var snowAccum: Float = 0f // 0..1 on icons & floor
    private var iceWallGrowth: Float = 0f // 0..1 vertical growth up sides
    private var meltWaterVolume: Float = 0f // 0..1 depth multiplier

    // Ace animation & depth-approach state
    private var aceX: Float = 540f
    private var aceY: Float = 2100f
    private var aceDepthScale: Float = 1f
    private var aceFacing: Int = 1
    private var aceSeated: Boolean = false
    private var aceHidden: Boolean = false
    private var isWalking: Boolean = false
    private var isClimbing: Boolean = false
    private var walkCycleRad: Float = 0f
    private var holdingPicks: Boolean = false
    private var holdingCoffeeMug: Boolean = false
    private var frontArmAngleDeg: Float = 10f
    private var farArmAngleDeg: Float = 12f
    private var headPitchTargetDeg: Float = 0f
    private var headRollTargetDeg: Float = 0f
    private var torsoLeanTargetDeg: Float = 0f
    private var expression: AceExpression = AceExpression.CHEERFUL

    private var blinkTimerSec: Float = 2.4f
    private var blinkPulseSec: Float = -1f
    private var currentBlink: Float = 0f

    // Tent, camp gear, fire & coffee state
    private var tentDeploy: Float = 0f
    private var tentWarmGlow: Float = 0f
    private var gearDeploy: Float = 0f
    private var fireIntensity: Float = 0f
    private var emberGlow: Float = 0f
    private var smokeIntensity: Float = 0f
    private var potOverFireFrac: Float = 0f // 1 = over fire, 0 = on table
    private var potPourFrac: Float = 0f // 0..1 pour tilt
    private var mugOnTable: Boolean = false
    private var coffeeSteamFrac: Float = 0f

    // Ice wall climbing & phone-motion fall/rope safety state
    private var climbProgress: Float = 0f // 0 (bottom) -> 1 (iceTopY)
    private var climbState: ClimbState = ClimbState.NORMAL
    private var climbStateTimerSec: Float = 0f
    private var fallOffsetDp: Float = 0f
    private var fallVyDp: Float = 0f
    private var swingAngleRad: Float = 0f
    private var anchorClimbFrac: Float = 0.08f
    private var ropeCaughtOnce: Boolean = false

    // Snowflakes, melt drips, sleeping Zs & ice chips (zero allocations in draw!)
    private val flakeX = FloatArray(SNOW_COUNT)
    private val flakeY = FloatArray(SNOW_COUNT)
    private val flakeR = FloatArray(SNOW_COUNT)
    private val flakeSpeed = FloatArray(SNOW_COUNT)
    private val flakePhase = FloatArray(SNOW_COUNT)
    private val iconPatchDepth = FloatArray(MAX_TRACKED_ICONS * ICON_PATCHES)

    private val patchSnowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(245, 250, 253, 255)
    }
    private val patchUnderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(200, 186, 214, 240)
    }

    private val dripActive = BooleanArray(DRIP_COUNT)
    private val dripX = FloatArray(DRIP_COUNT)
    private val dripY = FloatArray(DRIP_COUNT)
    private val dripVy = FloatArray(DRIP_COUNT)

    private val zX = FloatArray(MAX_ZS)
    private val zY = FloatArray(MAX_ZS)
    private val zAge = FloatArray(MAX_ZS) { -1f }
    private var zSpawnTimer: Float = 0f
    private var nextZIdx: Int = 0

    // 40-column 1D shallow-water height & velocity grid for tilt-reactive waves & pooling!
    private val waterH = FloatArray(WATER_COLS)
    private val waterV = FloatArray(WATER_COLS)
    private val waterHNext = FloatArray(WATER_COLS)

    // Pre-allocated drawing paths, shaders & paints
    private val shaderMatrix = Matrix()
    private val snowPath = Path()
    private val iceWallPath = Path()
    private val tentPath = Path()
    private val ropePath = Path()
    private val waterPath = Path()
    private val zPath = Path()
    private val snowCapPath = Path()
    private val snowShadowPath = Path()
    private val iciclePath = Path()
    private val sparklePath = Path()

    private val snowCapShader = LinearGradient(
        0f, 0f, 0f, 1f,
        intArrayOf(
            Color.parseColor("#FFFFFF"),
            Color.parseColor("#EEF6FF"),
            Color.parseColor("#B5D1EC")
        ),
        floatArrayOf(0f, 0.58f, 1f),
        Shader.TileMode.CLAMP
    )
    private val snowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = snowCapShader
    }
    private val snowShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(68, 20, 46, 82)
    }
    private val snowCrestPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(235, 255, 255, 255)
    }
    private val iciclePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(205, 212, 240, 255)
    }
    private val icicleHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(215, 255, 255, 255)
    }
    private val frostGlintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(235, 255, 255, 255)
    }
    private val snowflakePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(225, 255, 255, 255)
    }
    private val iceGradientShader = LinearGradient(
        0f, 0f, 1f, 0f,
        intArrayOf(
            Color.argb(232, 146, 214, 245),
            Color.argb(218, 198, 238, 255),
            Color.argb(190, 238, 250, 255)
        ),
        floatArrayOf(0f, 0.52f, 1f),
        Shader.TileMode.CLAMP
    )
    private val iceWallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = iceGradientShader
    }
    private val iceFacetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(175, 255, 255, 255)
    }
    private val tentOrangePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F77F00")
    }
    private val tentTrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#D62828")
    }
    private val tentWarmWindowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(210, 255, 218, 118)
    }
    private val chairFabricPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#2A5C45")
    }
    private val tableTopPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#B67B47")
    }
    private val coffeePotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#1D4E89")
    }
    private val climbRopePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#F59E0B")
    }
    private val pickHandlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#E63946")
    }
    private val waterGradientShader = LinearGradient(
        0f, -1f, 0f, 1f,
        intArrayOf(
            Color.argb(165, 130, 212, 248),
            Color.argb(205, 56, 152, 218),
            Color.argb(228, 28, 98, 168)
        ),
        floatArrayOf(0f, 0.42f, 1f),
        Shader.TileMode.CLAMP
    )
    private val waterFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = waterGradientShader
    }
    private val waterCrestPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(225, 232, 248, 255)
    }
    private val zStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#FFFBEB")
    }
    private val localInkOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1F1815")
    }
    private val localInkDetail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1F1815")
    }

    fun reset() {
        CompanionRuntimeBus.setMotionSensorDemand("winter_climb", false)
        scarf.reset()
        realisticFire.reset()
        snowAccum = 0f
        iceWallGrowth = 0f
        meltWaterVolume = 0f
        tentDeploy = 0f
        tentWarmGlow = 0f
        gearDeploy = 0f
        fireIntensity = 0f
        emberGlow = 0f
        smokeIntensity = 0f
        holdingPicks = false
        holdingCoffeeMug = false
        mugOnTable = false
        climbState = ClimbState.NORMAL
        aceHidden = false
        for (i in 0 until WATER_COLS) {
            waterH[i] = 0f
            waterV[i] = 0f
        }
        for (i in 0 until DRIP_COUNT) dripActive[i] = false
        for (i in 0 until MAX_ZS) zAge[i] = -1f
        for (i in iconPatchDepth.indices) iconPatchDepth[i] = 0f
    }

    override fun start(
        exitSide: Int,
        metrics: ScreenMetrics,
        ledges: List<PlatformLedge>,
        scale: Float
    ) {
        reset()
        val d = metrics.density.coerceAtLeast(1f)
        val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
        activeScale = scale
        val u = d * scale

        climbSide = if (exitSide < 0) -1 else 1
        reEntrySide = climbSide
        recomputeAnchors(metrics, d, u)

        phase = Phase.SNOW_AND_ICE_BUILD
        phaseElapsedSec = 0f
        totalElapsedSec = 0f
        aceHidden = true
        aceSeated = false
        isWalking = false
        isClimbing = false
        climbProgress = 0f
        anchorClimbFrac = 0.08f
        fallOffsetDp = 0f
        fallVyDp = 0f
        swingAngleRad = 0f
        ropeCaughtOnce = false

        for (i in 0 until SNOW_COUNT) {
            flakeX[i] = Random.nextFloat() * w
            flakeY[i] = -Random.nextFloat() * metrics.heightPx * 0.6f
            flakeR[i] = (1.6f + Random.nextFloat() * 2.4f) * d
            flakeSpeed[i] = (48f + Random.nextFloat() * 64f) * d
            flakePhase[i] = Random.nextFloat() * 6.28f
        }
        for (i in iconPatchDepth.indices) iconPatchDepth[i] = 0f

        bodyYawSpring.snap(0f)
        headYawSpring.snap(0f)
        headPitchSpring.snap(0f)
        headRollSpring.snap(0f)
        torsoLeanSpring.snap(0f)

        val _unused = ledges
        scarf.snapToAnchor(w * 0.5f, floorY - 21f * u, -1, 4.4f * u)
    }

    override fun update(dt: Float, metrics: ScreenMetrics): Boolean {
        val d = metrics.density.coerceAtLeast(1f)
        activeScale = CompanionRuntimeBus.effectiveCharacterScale
        val u = d * activeScale
        recomputeAnchors(metrics, d, u)

        phaseElapsedSec += dt
        totalElapsedSec += dt
        isWalking = false
        isClimbing = false
        holdingPicks = false
        holdingCoffeeMug = false
        headPitchTargetDeg = 0f
        headRollTargetDeg = 0f
        torsoLeanTargetDeg = 0f

        blinkTimerSec -= dt
        if (blinkTimerSec <= 0f) {
            blinkTimerSec = 3.1f + (totalElapsedSec % 2.0f)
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

        realisticFire.update(dt, max(fireIntensity, emberGlow * 0.45f))
        updateSnowflakes(dt, metrics, d)
        updateDrips(dt, d)
        updateZs(dt, d)

        when (phase) {
            Phase.SNOW_AND_ICE_BUILD -> {
                val p = (phaseElapsedSec / 14.0f).coerceIn(0f, 1f)
                val smoothP = p * p * (3f - 2f * p)
                snowAccum = (smoothP * 1.08f).coerceIn(0f, 1f)
                iceWallGrowth = ((p - 0.16f) / 0.84f).coerceIn(0f, 1f)
                aceHidden = true
                if (p >= 1f) {
                    advancePhase(Phase.APPROACH_FROM_DISTANCE)
                    val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
                    aceX = w * 0.5f
                    aceDepthScale = 0.24f
                    aceY = floorY - 46f * d
                    aceFacing = climbSide
                    aceHidden = false
                    scarf.snapToAnchor(aceX, aceY - 21f * u * aceDepthScale, -aceFacing, 4.4f * u * aceDepthScale)
                }
            }

            Phase.APPROACH_FROM_DISTANCE -> {
                val p = (phaseElapsedSec / 8.5f).coerceIn(0f, 1f)
                val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
                aceHidden = false
                // Walks straight forward from deep background horizon -> normal 1.0f scale at floorY!
                aceDepthScale = 0.24f + 0.76f * (p * (0.4f + 0.6f * p))
                aceX = w * 0.5f + sin(p * Math.PI.toFloat() * 1.5f) * 16f * d
                aceY = (floorY - 46f * d * (1f - p)) - snowAccum * 5f * u
                isWalking = p < 0.98f
                aceFacing = 0 // Facing forward as he approaches viewer!
                frontArmAngleDeg = -sin(walkCycleRad) * 20f
                farArmAngleDeg = sin(walkCycleRad) * 20f
                expression = AceExpression.CHEERFUL
                if (p >= 1f) {
                    aceDepthScale = 1f
                    aceY = floorY - 5f * u
                    advancePhase(Phase.TRUDGE_AND_PITCH_TENT)
                }
            }

            Phase.TRUDGE_AND_PITCH_TENT -> {
                aceDepthScale = 1f
                val targetCampStand = campX - climbSide * 18f * u
                if (phaseElapsedSec < 5.5f) {
                    val arrived = moveAceToward(targetCampStand, speedPx = 46f * d, dt = dt)
                    aceY = floorY - 5f * u
                    frontArmAngleDeg = -sin(walkCycleRad) * 24f
                    farArmAngleDeg = sin(walkCycleRad) * 22f
                    expression = AceExpression.CHEERFUL
                    if (arrived && phaseElapsedSec > 3.0f) {
                        tentDeploy = ((phaseElapsedSec - 3.0f) / 2.5f).coerceIn(0f, 1f)
                    }
                } else {
                    tentDeploy = ((phaseElapsedSec - 3.0f) / 5.5f).coerceIn(0f, 1f)
                    aceFacing = -climbSide
                    frontArmAngleDeg = -76f + sin(phaseElapsedSec * 14f) * 20f
                    farArmAngleDeg = -52f
                    expression = AceExpression.TINKER_SQUINT
                    if (phaseElapsedSec >= 9.5f) {
                        tentDeploy = 1f
                        advancePhase(Phase.TENT_NAP)
                    }
                }
            }

            Phase.TENT_NAP -> {
                aceHidden = true
                tentWarmGlow = 0.65f + sin(phaseElapsedSec * 3.0f) * 0.18f
                if (phaseElapsedSec < 5.6f) {
                    zSpawnTimer += dt
                    if (zSpawnTimer >= 0.9f) {
                        zSpawnTimer = 0f
                        zX[nextZIdx] = campX
                        zY[nextZIdx] = floorY - 28f * u
                        zAge[nextZIdx] = 0f
                        nextZIdx = (nextZIdx + 1) % MAX_ZS
                    }
                }
                if (phaseElapsedSec >= 6.8f) {
                    tentWarmGlow = 0f
                    aceHidden = false
                    aceX = campX - climbSide * 22f * u
                    aceY = floorY - 5f * u
                    aceFacing = -climbSide
                    advancePhase(Phase.CAMPFIRE_AND_COFFEE)
                }
            }

            Phase.CAMPFIRE_AND_COFFEE -> {
                val t = phaseElapsedSec
                gearDeploy = (t / 1.8f).coerceIn(0f, 1f)
                aceX = chairX
                aceFacing = -climbSide

                when {
                    t < 4.0f -> {
                        // Light realistic campfire & put kettle over fire
                        val bloom = (t / 2.2f).coerceIn(0f, 1f)
                        fireIntensity = bloom
                        emberGlow = bloom
                        smokeIntensity = 0.25f
                        potOverFireFrac = 1f
                        potPourFrac = 0f
                        aceSeated = false
                        frontArmAngleDeg = -78f
                        expression = AceExpression.CHEERFUL
                    }
                    t < 11.5f -> {
                        // Heating coffee pot over realistic fire
                        fireIntensity = 1f
                        emberGlow = 1f
                        smokeIntensity = 0.2f
                        potOverFireFrac = 1f
                        coffeeSteamFrac = ((t - 5.5f) / 4.0f).coerceIn(0f, 1f)
                        aceSeated = false
                        frontArmAngleDeg = -58f
                        expression = AceExpression.BIG_GRIN
                    }
                    t < 15.2f -> {
                        // Pour steaming coffee into mug & set pot onto small table
                        fireIntensity = 0.9f
                        emberGlow = 1f
                        aceSeated = false
                        potOverFireFrac = 1f - ((t - 11.5f) / 1.6f).coerceIn(0f, 1f)
                        potPourFrac = sin((((t - 11.5f) / 3.2f).coerceIn(0f, 1f)) * Math.PI.toFloat())
                        mugOnTable = t >= 13.0f
                        coffeeSteamFrac = 1f
                        frontArmAngleDeg = -84f
                        expression = AceExpression.BIG_GRIN
                    }
                    t < 24.5f -> {
                        // Sit in camp chair & enjoy hot mug of coffee while fire dies down
                        val fade = ((t - 19.5f) / 5.0f).coerceIn(0f, 1f)
                        fireIntensity = (1f - fade).coerceIn(0f, 1f)
                        emberGlow = (1f - fade * 0.85f).coerceIn(0f, 1f)
                        smokeIntensity = fade * 0.7f
                        aceSeated = true
                        aceY = floorY - 12f * u
                        potOverFireFrac = 0f
                        potPourFrac = 0f
                        mugOnTable = false
                        holdingCoffeeMug = true
                        coffeeSteamFrac = 1f
                        val sip = sin((t - 15.2f) * 2.2f) * 0.5f + 0.5f
                        frontArmAngleDeg = -64f - sip * 32f
                        headPitchTargetDeg = -sip * 8f
                        expression = AceExpression.CHEERFUL
                    }
                    else -> {
                        fireIntensity = 0f
                        emberGlow = 0f
                        smokeIntensity = 0.25f
                        aceSeated = false
                        aceY = floorY - 5f * u
                        advancePhase(Phase.PACK_GEAR)
                    }
                }
            }

            Phase.PACK_GEAR -> {
                val p = (phaseElapsedSec / 5.5f).coerceIn(0f, 1f)
                gearDeploy = (1f - p * 1.4f).coerceIn(0f, 1f)
                tentDeploy = (1f - (p - 0.35f) * 1.55f).coerceIn(0f, 1f)
                holdingCoffeeMug = false
                mugOnTable = false
                smokeIntensity = (0.25f * (1f - p)).coerceAtLeast(0f)
                if (p < 0.75f) {
                    moveAceToward(campX - climbSide * 14f * u, speedPx = 50f * d, dt = dt)
                    frontArmAngleDeg = -72f + sin(totalElapsedSec * 12f) * 18f
                    expression = AceExpression.TINKER_SQUINT
                } else {
                    val arrivedWall = moveAceToward(wallEdgeX, speedPx = 62f * d, dt = dt)
                    holdingPicks = true
                    expression = AceExpression.PROUD_PILOT
                    if (arrivedWall && p >= 0.98f) {
                        CompanionRuntimeBus.setMotionSensorDemand("winter_climb", true)
                        advancePhase(Phase.ICE_WALL_CLIMB)
                    }
                }
            }

            Phase.ICE_WALL_CLIMB -> {
                updateIceWallClimb(dt, d, u)
            }

            Phase.CLIMB_OVER_TOP -> {
                val p = (phaseElapsedSec / 4.2f).coerceIn(0f, 1f)
                val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
                isClimbing = true
                holdingPicks = false
                aceY = iceTopY - p * 28f * u
                aceX = wallEdgeX + climbSide * p * 48f * u
                if (aceX < -30f * u || aceX > w + 30f * u || p >= 1f) {
                    aceHidden = true
                    advancePhase(Phase.MELT_AND_SLOSH_WATER)
                }
            }

            Phase.MELT_AND_SLOSH_WATER -> {
                aceHidden = true
                val t = phaseElapsedSec
                when {
                    t < 15.0f -> {
                        val m = (t / 15.0f).coerceIn(0f, 1f)
                        snowAccum = (1f - m).coerceIn(0f, 1f)
                        for (k in iconPatchDepth.indices) {
                            iconPatchDepth[k] = min(iconPatchDepth[k], snowAccum)
                        }
                        iceWallGrowth = (1f - m * 0.95f).coerceIn(0f, 1f)
                        meltWaterVolume = (m * 1.05f).coerceIn(0f, 1f)
                        spawnMeltDrips(metrics, d)
                    }
                    t < 28.0f -> {
                        snowAccum = 0f
                        for (k in iconPatchDepth.indices) iconPatchDepth[k] = 0f
                        iceWallGrowth = 0f
                        val recede = ((t - 15.0f) / 13.0f).coerceIn(0f, 1f)
                        meltWaterVolume = (1f - recede).coerceIn(0f, 1f)
                    }
                    else -> {
                        CompanionRuntimeBus.setMotionSensorDemand("winter_climb", false)
                        return false
                    }
                }
                updateShallowWaterPhysics(dt, d)
            }
        }

        if (isWalking || isClimbing) {
            walkCycleRad = (walkCycleRad + dt * 11.8f) % (Math.PI.toFloat() * 2f)
        }

        if (!aceHidden) {
            val faceSign = if (aceFacing == 0) 0f else if (aceFacing > 0) 1f else -1f
            val targetBodyYaw = when {
                isClimbing -> faceSign * 124f
                aceFacing == 0 -> sin(walkCycleRad) * 6f
                isWalking -> faceSign * (74f + sin(walkCycleRad) * 6f)
                aceSeated -> faceSign * 56f
                else -> faceSign * 66f
            }
            val targetHeadYaw = when {
                isClimbing -> faceSign * 92f
                aceFacing == 0 -> sin(totalElapsedSec * 0.9f) * 14f
                aceSeated -> faceSign * 44f
                else -> faceSign * 56f
            }

            val bodyYaw = bodyYawSpring.stepAngleDeg(targetBodyYaw, dt, omega = 8.2f, damping = 0.93f)
            val headYaw = headYawSpring.stepAngleDeg(targetHeadYaw, dt, omega = 9.5f, damping = 0.91f)
            val headPitch = headPitchSpring.step(headPitchTargetDeg, dt, omega = 10f, damping = 0.9f)
            val headRoll = headRollSpring.step(headRollTargetDeg, dt, omega = 10f, damping = 0.9f)
            val torsoLean = torsoLeanSpring.step(torsoLeanTargetDeg, dt, omega = 8.5f, damping = 0.88f)

            pose.outfit = AceOutfit.WINTER_HIKER
            pose.bodyYawDeg = bodyYaw
            pose.headYawDeg = headYaw
            pose.headPitchDeg = headPitch
            pose.headRollDeg = headRoll
            pose.headNeckTiltDeg = 0f
            pose.torsoLeanDeg = torsoLean
            pose.squashX = 1f
            pose.squashY = 1f
            pose.isSeated = aceSeated
            pose.isAirborne = climbState == ClimbState.FALLING_TO_ROPE
            pose.strideFraction = when {
                isClimbing -> sin(walkCycleRad) * 0.78f
                isWalking -> sin(walkCycleRad) * 0.94f
                else -> 0f
            }
            pose.backFootLiftDp = when {
                isClimbing -> (-cos(walkCycleRad)).coerceAtLeast(0f) * 3.0f
                isWalking -> (-cos(walkCycleRad)).coerceAtLeast(0f) * 2.2f
                else -> 0f
            }
            pose.frontFootLiftDp = when {
                isClimbing -> (cos(walkCycleRad)).coerceAtLeast(0f) * 3.0f
                isWalking -> (cos(walkCycleRad)).coerceAtLeast(0f) * 2.2f
                else -> 0f
            }
            pose.tailWagDeg = -22f + sin(totalElapsedSec * 7f) * 14f
            pose.earSwingDeg = if (isWalking || isClimbing) 14f + sin(walkCycleRad) * 10f else 7f
            pose.blinkAmount = currentBlink
            pose.expression = expression
            pose.wearReadingGlasses = false
            pose.gogglesOverEyes = (phase == Phase.ICE_WALL_CLIMB || phase == Phase.CLIMB_OVER_TOP)
            pose.warmLightStrength = if (phase == Phase.CAMPFIRE_AND_COFFEE) (fireIntensity * 0.65f) else 0f
            pose.warmLightDirX = if (fireX >= aceX) 1f else -1f

            if (isClimbing && climbState == ClimbState.NORMAL) {
                pose.farArm.set(-116f - cos(walkCycleRad) * 26f, 22f, 9.4f, true)
                pose.nearArm.set(-116f + cos(walkCycleRad) * 26f, 22f, 9.6f, true)
            } else {
                pose.farArm.set(farArmAngleDeg, 16f, 8.6f, true)
                pose.nearArm.set(frontArmAngleDeg, 18f, 9.2f, true)
            }

            val effU = u * aceDepthScale
            val sinBodyY = sin(Rig3DMath.degToRad(bodyYaw))
            val cosBodyY = cos(Rig3DMath.degToRad(bodyYaw))
            scarf.update(
                dt = dt,
                anchorX = aceX - sinBodyY * 2.2f * effU,
                anchorY = aceY - 20.6f * effU + computeBobY(effU),
                trailingDir = if (sinBodyY >= 0f) -1 else 1,
                density = d,
                scale = activeScale * aceDepthScale,
                windStrengthDpPerSec = if (climbState == ClimbState.FALLING_TO_ROPE) 92f else 34f,
                segmentLengthDp = 4.4f,
                trailingZ = -cosBodyY
            )
        }

        return true
    }

    private fun updateIceWallClimb(dt: Float, d: Float, u: Float) {
        val motion = CompanionRuntimeBus.motionTurbulenceIntensity
        val wallBottomY = floorY - 5f * u
        val spanY = (wallBottomY - iceTopY).coerceAtLeast(100f * d)
        aceFacing = climbSide
        holdingPicks = climbState == ClimbState.NORMAL || climbState == ClimbState.CLINGING
        climbStateTimerSec += dt

        when (climbState) {
            ClimbState.NORMAL -> {
                isClimbing = true
                climbProgress += dt * 0.036f
                if (climbProgress - anchorClimbFrac >= 0.22f && climbProgress < 0.88f) {
                    anchorClimbFrac = (climbProgress - 0.06f).coerceIn(0.05f, 0.85f)
                }
                aceX = wallEdgeX
                aceY = wallBottomY - spanY * climbProgress.coerceIn(0f, 1f)
                expression = AceExpression.PROUD_PILOT

                if (motion > 0.56f && !ropeCaughtOnce) {
                    climbState = ClimbState.FALLING_TO_ROPE
                    climbStateTimerSec = 0f
                    fallOffsetDp = 0f
                    fallVyDp = 0f
                    ropeCaughtOnce = true
                } else if (motion > 0.24f) {
                    climbState = ClimbState.CLINGING
                    climbStateTimerSec = 0f
                }

                if (climbProgress >= 1f) {
                    climbProgress = 1f
                    advancePhase(Phase.CLIMB_OVER_TOP)
                }
            }

            ClimbState.CLINGING -> {
                // Holding tightly onto the ice wall with picks as the phone moves!
                isClimbing = false
                swingAngleRad = sin(totalElapsedSec * 14f) * (0.14f * motion.coerceAtLeast(0.3f))
                aceX = wallEdgeX - climbSide * (abs(sin(swingAngleRad)) * 5f * u)
                aceY = wallBottomY - spanY * climbProgress.coerceIn(0f, 1f)
                frontArmAngleDeg = -138f
                farArmAngleDeg = -132f
                headRollTargetDeg = sin(totalElapsedSec * 15f) * 14f
                expression = AceExpression.TURBULENCE_WHOA

                if (motion > 0.56f) {
                    climbState = ClimbState.FALLING_TO_ROPE
                    climbStateTimerSec = 0f
                    fallOffsetDp = 0f
                    fallVyDp = 0f
                } else if (motion < 0.16f && climbStateTimerSec >= 1.2f) {
                    climbState = ClimbState.NORMAL
                    climbStateTimerSec = 0f
                }
            }

            ClimbState.FALLING_TO_ROPE -> {
                isClimbing = false
                holdingPicks = false
                val ropeSlackDp = 56f
                fallVyDp += 320f * dt
                fallOffsetDp += fallVyDp * dt
                val anchorY = wallBottomY - spanY * anchorClimbFrac
                val maxDropPx = ropeSlackDp * d
                val baseStartY = wallBottomY - spanY * climbProgress
                val curDropPx = (baseStartY - anchorY) + fallOffsetDp * d

                if (curDropPx >= maxDropPx) {
                    // Caught by climbing safety rope!
                    if (fallVyDp > 80f) {
                        CompanionRuntimeBus.triggerHapticThud(0.65f)
                    }
                    fallVyDp = 0f
                    swingAngleRad = sin(climbStateTimerSec * 4.5f) * 0.28f * (1f - (climbStateTimerSec / 2.6f).coerceIn(0f, 0.7f))
                    aceY = (anchorY + maxDropPx).coerceAtMost(wallBottomY)
                    aceX = wallEdgeX - climbSide * (16f * u + sin(swingAngleRad) * 14f * u)
                    frontArmAngleDeg = -152f
                    farArmAngleDeg = -142f
                    expression = AceExpression.TURBULENCE_WHOA
                    if (climbStateTimerSec >= 2.2f && motion < 0.45f) {
                        climbState = ClimbState.RECOVERING_UP_ROPE
                        climbStateTimerSec = 0f
                    }
                } else {
                    aceY = (baseStartY + fallOffsetDp * d).coerceAtMost(wallBottomY)
                    aceX = wallEdgeX - climbSide * (8f * u + min(1f, fallOffsetDp / 24f) * 10f * u)
                    frontArmAngleDeg = -158f
                    farArmAngleDeg = -148f
                    expression = AceExpression.TURBULENCE_WHOA
                }
            }

            ClimbState.RECOVERING_UP_ROPE -> {
                isClimbing = true
                holdingPicks = false
                val anchorY = wallBottomY - spanY * anchorClimbFrac
                val targetY = wallBottomY - spanY * climbProgress
                val recP = (climbStateTimerSec / 2.6f).coerceIn(0f, 1f)
                val startDropY = (anchorY + 56f * d).coerceAtMost(wallBottomY)
                aceY = startDropY + (targetY - startDropY) * recP
                aceX = wallEdgeX - climbSide * ((1f - recP) * 14f * u)
                expression = AceExpression.TINKER_SQUINT
                if (recP >= 1f) {
                    climbState = ClimbState.NORMAL
                    climbStateTimerSec = 0f
                    ropeCaughtOnce = false
                }
            }
        }
    }

    private fun updateShallowWaterPhysics(dt: Float, d: Float) {
        if (meltWaterVolume <= 0.01f) return
        val tiltX = CompanionRuntimeBus.phoneTiltX
        val linX = CompanionRuntimeBus.linearAccelX
        val accelBias = (-tiltX * 2.8f + linX * 0.35f).coerceIn(-3.5f, 3.5f)
        val clampedDt = dt.coerceIn(0.002f, 0.032f)

        for (i in 0 until WATER_COLS) {
            val leftH = if (i > 0) waterH[i - 1] else waterH[i]
            val rightH = if (i < WATER_COLS - 1) waterH[i + 1] else waterH[i]
            val normX = (i.toFloat() / (WATER_COLS - 1).toFloat()) - 0.5f
            val targetEq = (normX * accelBias * 14f * d).coerceIn(-16f * d, 16f * d)
            val spreadForce = (leftH + rightH - 2f * waterH[i]) * 22.0f
            val tiltForce = (targetEq - waterH[i]) * 7.5f
            val shimmer = sin(totalElapsedSec * 3.8f + i * 0.45f) * 3.2f * d
            waterV[i] = (waterV[i] + (spreadForce + tiltForce + shimmer) * clampedDt) * 0.94f
            waterHNext[i] = (waterH[i] + waterV[i] * clampedDt).coerceIn(-18f * d, 24f * d)
        }
        // Conserve net displacement near zero while preserving boundary pooling
        var sum = 0f
        for (i in 0 until WATER_COLS) sum += waterHNext[i]
        val avg = sum / WATER_COLS.toFloat()
        for (i in 0 until WATER_COLS) {
            waterH[i] = waterHNext[i] - avg * 0.35f
        }
    }

    private fun updateSnowflakes(dt: Float, metrics: ScreenMetrics, d: Float) {
        val snowActive = phase != Phase.MELT_AND_SLOSH_WATER
        val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
        val windX = sin(totalElapsedSec * 0.45f) * 14f * d
        val ledges = CompanionRuntimeBus.detectedLedges.value
        val ledgeCount = min(ledges.size, MAX_TRACKED_ICONS)
        for (i in 0 until SNOW_COUNT) {
            val prevY = flakeY[i]
            val nextY = prevY + flakeSpeed[i] * dt
            flakeY[i] = nextY
            flakeX[i] += (windX + sin(totalElapsedSec * 2.2f + flakePhase[i]) * 9f * d) * dt

            var caughtOnIcon = false
            if (snowActive && nextY > 0f && ledgeCount > 0) {
                val fx = flakeX[i]
                for (li in 0 until ledgeCount) {
                    val ledge = ledges[li]
                    if (ledge.isFloor) continue
                    val r = ledge.bounds
                    val catchY = r.top + 1.5f * d
                    if (prevY <= catchY + 2f * d && nextY >= catchY - 2f * d &&
                        fx >= r.left - 1.5f * d && fx <= r.right + 1.5f * d
                    ) {
                        val iw = (r.right - r.left).coerceAtLeast(16f * d)
                        val rel = ((fx - r.left) / iw).coerceIn(0f, 0.999f)
                        val slot = (rel * ICON_PATCHES).toInt().coerceIn(0, ICON_PATCHES - 1)
                        val base = li * ICON_PATCHES
                        iconPatchDepth[base + slot] = (iconPatchDepth[base + slot] + 0.085f).coerceAtMost(1f)
                        if (slot > 0) {
                            iconPatchDepth[base + slot - 1] = (iconPatchDepth[base + slot - 1] + 0.032f).coerceAtMost(1f)
                        }
                        if (slot + 1 < ICON_PATCHES) {
                            iconPatchDepth[base + slot + 1] = (iconPatchDepth[base + slot + 1] + 0.032f).coerceAtMost(1f)
                        }
                        caughtOnIcon = true
                        break
                    }
                }
            }

            if (caughtOnIcon || flakeY[i] > floorY) {
                if (snowActive) {
                    flakeY[i] = -6f * d - Random.nextFloat() * 30f * d
                    // Mix uniform sky coverage with subtle steering so every icon catches gradual flakes
                    flakeX[i] = if (ledgeCount > 0 && Random.nextFloat() < 0.28f) {
                        val pick = ledges[Random.nextInt(ledgeCount)]
                        pick.bounds.left + Random.nextFloat() * pick.bounds.width().coerceAtLeast(16f * d)
                    } else {
                        Random.nextFloat() * w
                    }
                }
            }
        }
    }

    private fun spawnMeltDrips(metrics: ScreenMetrics, d: Float) {
        if (Random.nextFloat() > 0.38f) return
        val idx = Random.nextInt(DRIP_COUNT)
        if (dripActive[idx]) return
        val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
        val ledges = CompanionRuntimeBus.detectedLedges.value
        if (ledges.isNotEmpty() && Random.nextBoolean()) {
            val l = ledges[Random.nextInt(ledges.size)]
            dripX[idx] = l.bounds.left + Random.nextFloat() * l.bounds.width()
            dripY[idx] = l.topY
        } else {
            dripX[idx] = if (climbSide < 0) Random.nextFloat() * 26f * d else w - Random.nextFloat() * 26f * d
            dripY[idx] = iceTopY + Random.nextFloat() * (floorY - iceTopY) * 0.8f
        }
        dripVy[idx] = 40f * d
        dripActive[idx] = true
    }

    private fun updateDrips(dt: Float, d: Float) {
        for (i in 0 until DRIP_COUNT) {
            if (!dripActive[i]) continue
            dripVy[i] += 540f * d * dt
            dripY[i] += dripVy[i] * dt
            if (dripY[i] >= floorY - 4f * d) {
                dripActive[i] = false
                // Splash excitation in shallow water grid!
                val col = ((dripX[i] / 1080f) * WATER_COLS).toInt().coerceIn(0, WATER_COLS - 1)
                waterV[col] -= 28f * d
            }
        }
    }

    private fun updateZs(dt: Float, d: Float) {
        for (i in 0 until MAX_ZS) {
            if (zAge[i] >= 0f) {
                zAge[i] += dt
                zY[i] -= 16f * d * dt
                zX[i] += sin(zAge[i] * 3f + i) * 5f * d * dt
                if (zAge[i] >= 2.2f) zAge[i] = -1f
            }
        }
    }

    override fun draw(canvas: Canvas, metrics: ScreenMetrics, scale: Float) {
        val d = metrics.density.coerceAtLeast(1f)
        val u = d * scale
        val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
        val mat = rig.materials
        mat.syncStrokeWidths(u)

        localInkOuter.strokeWidth = (1.52f * u).coerceAtLeast(1.35f)
        localInkDetail.strokeWidth = (0.94f * u).coerceAtLeast(0.85f)
        climbRopePaint.strokeWidth = (1.9f * u).coerceAtLeast(1.5f)
        iceFacetPaint.strokeWidth = (1.4f * u).coerceAtLeast(1.1f)
        waterCrestPaint.strokeWidth = (2.1f * u).coerceAtLeast(1.6f)

        // 1. Snow accumulation on live icons (gradual flake-by-flake) & bottom floor drift
        if (snowAccum > 0.005f) {
            drawIconSnowCaps(canvas, d)
            if (snowAccum > 0.02f) {
                drawBottomSnowDrift(canvas, w, d)
            }
        }

        // 2. Crystalline Ice Walls along BOTH screen edges (stopping below notification bar!)
        if (iceWallGrowth > 0.02f) {
            drawSideIceWall(canvas, isLeft = true, w = w, d = d)
            drawSideIceWall(canvas, isLeft = false, w = w, d = d)
        }

        // 3. 4-Season Dome Tent & Warm Sleep Glow
        if (tentDeploy > 0.03f) {
            drawWinterTent(canvas, u)
        }

        // 4. Folding Chair, Small Table, Coffee Pot & Realistic Campfire
        if (gearDeploy > 0.03f) {
            drawCampTableAndChair(canvas, u)
        }
        if (fireIntensity > 0.02f || emberGlow > 0.03f || smokeIntensity > 0.02f) {
            realisticFire.drawFire(
                canvas = canvas,
                cx = fireX,
                baseY = floorY - 4.5f * u,
                u = u,
                flameIntensity = fireIntensity,
                emberGlow = emberGlow,
                smokeIntensity = smokeIntensity,
                clockSec = totalElapsedSec
            )
            if (potOverFireFrac > 0.02f) {
                drawCoffeePot(canvas, fireX, floorY - 12f * u, 0f, coffeeSteamFrac, u)
            }
        }

        // 5. Safety Climbing Rope on Ice Wall
        if (phase == Phase.ICE_WALL_CLIMB || phase == Phase.CLIMB_OVER_TOP) {
            val wallBottomY = floorY - 5f * u
            val spanY = (wallBottomY - iceTopY).coerceAtLeast(100f * d)
            val anchorY = wallBottomY - spanY * anchorClimbFrac
            val ax = wallEdgeX
            ropePath.reset()
            ropePath.moveTo(ax, wallBottomY)
            ropePath.lineTo(ax, anchorY)
            ropePath.quadTo((ax + aceX) * 0.5f, max(anchorY, aceY - 12f * u) + 12f * u, aceX, aceY - 14f * u * aceDepthScale)
            canvas.drawPath(ropePath, climbRopePaint)
            canvas.drawCircle(ax, anchorY, 2.2f * u, mat.chromePaint)
        }

        // 6. Ace in Winter Hiker Outfit (scaled by aceDepthScale for realistic distance approach!)
        if (!aceHidden) {
            val effU = u * aceDepthScale
            if (aceY >= floorY - 10f * effU) {
                mat.drawSoftShadow(canvas, aceX, aceY + 0.4f * effU, 13f * effU, 3.0f * effU, 0.9f)
            }
            canvas.save()
            canvas.translate(aceX, aceY + computeBobY(effU))
            rig.drawBackAndTorso3D(canvas, pose, effU)
            canvas.restore()

            scarf.draw(canvas, density = d, scale = scale * aceDepthScale, baseHalfWidthDp = 2.8f)

            canvas.save()
            canvas.translate(aceX, aceY + computeBobY(effU))
            rig.drawCollarHeadAndFrontArm3D(canvas, pose, effU)
            if (holdingPicks) {
                drawIcePicksInHand(canvas, effU)
            }
            if (holdingCoffeeMug) {
                drawCoffeeMugInHand(canvas, effU)
            }
            canvas.restore()
        }

        // 7. Sleeping Z's above tent
        for (i in 0 until MAX_ZS) {
            val age = zAge[i]
            if (age >= 0f) {
                val t = (age / 2.2f).coerceIn(0f, 1f)
                val sz = (2.8f + t * 2.2f) * u
                zPath.reset()
                zPath.moveTo(zX[i] - sz * 0.7f, zY[i] - sz)
                zPath.lineTo(zX[i] + sz * 0.7f, zY[i] - sz)
                zPath.lineTo(zX[i] - sz * 0.7f, zY[i] + sz)
                zPath.lineTo(zX[i] + sz * 0.7f, zY[i] + sz)
                zStrokePaint.strokeWidth = (1.7f * u).coerceAtLeast(1.2f)
                zStrokePaint.alpha = ((1f - t) * 240f).toInt().coerceIn(0, 255)
                canvas.drawPath(zPath, zStrokePaint)
            }
        }

        // 8. Falling Snowflakes & Melt Drips
        for (i in 0 until SNOW_COUNT) {
            if (flakeY[i] >= 0f && flakeY[i] <= floorY) {
                canvas.drawCircle(flakeX[i], flakeY[i], flakeR[i], snowflakePaint)
            }
        }
        for (i in 0 until DRIP_COUNT) {
            if (dripActive[i]) {
                canvas.drawOval(dripX[i] - 1.5f * d, dripY[i] - 3f * d, dripX[i] + 1.5f * d, dripY[i] + 3f * d, waterCrestPaint)
            }
        }

        // 9. Detailed Tilt-Reactive Shallow Meltwater Layer at Bottom!
        if (meltWaterVolume > 0.02f) {
            drawSloshingWaterLayer(canvas, w, d)
        }
    }

    private fun drawIconSnowCaps(canvas: Canvas, d: Float) {
        val ledges = CompanionRuntimeBus.detectedLedges.value
        val ledgeCount = min(ledges.size, MAX_TRACKED_ICONS)
        snowCrestPaint.strokeWidth = (1.55f * d).coerceAtLeast(1.1f)
        icicleHighlightPaint.strokeWidth = (0.95f * d).coerceAtLeast(0.8f)

        for (i in 0 until ledgeCount) {
            val l = ledges[i]
            if (l.isFloor) continue
            val r = l.bounds
            val iconW = (r.right - r.left).coerceAtLeast(24f * d)
            val base = i * ICON_PATCHES
            var sumDepth = 0f
            var maxDepth = 0f
            for (s in 0 until ICON_PATCHES) {
                val pd = iconPatchDepth[base + s]
                sumDepth += pd
                if (pd > maxDepth) maxDepth = pd
            }
            if (maxDepth <= 0.008f) continue

            val avgDepth = sumDepth / ICON_PATCHES.toFloat()
            val seed = ((r.left.toInt() * 31 + r.top.toInt()) and 255)
            val topY = r.top

            // Phase A: Individual flake specks & tiny powdery micro-mounds appearing bit-by-bit!
            val capRaw = ((avgDepth - 0.24f) / 0.76f).coerceIn(0f, 1f)
            val capFactor = capRaw * capRaw * (3f - 2f * capRaw)
            val patchFade = (1f - (capFactor - 0.55f) / 0.45f).coerceIn(0f, 1f)
            if (patchFade > 0.03f) {
                val spanStart = r.left + 2.5f * d
                val spanW = (iconW - 5f * d).coerceAtLeast(12f * d)
                for (s in 0 until ICON_PATCHES) {
                    val pd = iconPatchDepth[base + s]
                    if (pd <= 0.01f) continue
                    val jSeed = ((seed + s * 37) and 15) - 7
                    val px = spanStart + spanW * ((s + 0.5f) / ICON_PATCHES.toFloat()) + (jSeed * 0.28f * d)
                    val rx = (1.25f + pd * 4.9f) * d
                    val ry = (0.9f + pd * 2.8f) * d
                    val pAlpha = ((165f + 85f * pd) * patchFade).toInt().coerceIn(0, 255)
                    patchUnderPaint.alpha = (pAlpha * 0.75f).toInt().coerceIn(0, 255)
                    canvas.drawOval(px - rx, topY - ry * 0.55f, px + rx, topY + ry * 0.75f, patchUnderPaint)
                    patchSnowPaint.alpha = pAlpha
                    canvas.drawOval(px - rx * 0.92f, topY - ry * 1.05f, px + rx * 0.92f, topY + ry * 0.45f, patchSnowPaint)
                }
            }

            if (capFactor <= 0.02f) continue

            // Phase B: Gradually coalescing sculpted 3D snowdrift cap + eaves + icicles
            val thick = (1.6f + 6.4f * capFactor) * d
            val overhangOut = (-2.6f * d) + (1f - capFactor) * 5.2f * d
            val leftX = r.left + overhangOut
            val rightX = r.right - overhangOut
            val capW = (rightX - leftX).coerceAtLeast(14f * d)
            val peak1 = thick * (0.85f + (seed % 5) * 0.08f)
            val peak2 = thick * (1.18f + (seed % 7) * 0.06f)
            val peak3 = thick * (0.78f + ((seed shr 3) % 5) * 0.08f)
            val eaveDrop = (5.4f * d) * (capFactor * capFactor)

            // 1. Translucent glacial hanging icicles appear only once cap gets thick
            if (avgDepth > 0.56f) {
                val iceGrow = ((avgDepth - 0.56f) / 0.44f).coerceIn(0f, 1f)
                val iceLen = (11.5f * iceGrow) * d
                iciclePaint.alpha = (205f * iceGrow).toInt().coerceIn(0, 255)
                icicleHighlightPaint.alpha = (215f * iceGrow).toInt().coerceIn(0, 255)
                for (k in 0..2) {
                    val ix = leftX + capW * (0.20f + k * 0.30f + ((seed + k) % 3 - 1) * 0.04f)
                    val curLen = iceLen * (0.68f + ((seed + k * 7) % 5) * 0.14f)
                    val hw = (1.1f + 0.9f * iceGrow) * d
                    iciclePath.reset()
                    iciclePath.moveTo(ix - hw, topY + eaveDrop * 0.45f)
                    iciclePath.lineTo(ix + hw, topY + eaveDrop * 0.45f)
                    iciclePath.lineTo(ix, topY + eaveDrop * 0.45f + curLen)
                    iciclePath.close()
                    canvas.drawPath(iciclePath, iciclePaint)
                    canvas.drawLine(ix - hw * 0.3f, topY + eaveDrop * 0.6f, ix, topY + eaveDrop * 0.4f + curLen * 0.8f, icicleHighlightPaint)
                }
            }

            // 2. Soft cool-blue cast shadow underneath overhanging snow eaves (scales gently in)
            snowShadePaint.alpha = (68f * capFactor).toInt().coerceIn(0, 255)
            snowShadowPath.reset()
            snowShadowPath.moveTo(leftX + 1.5f * d, topY + eaveDrop * 0.3f)
            snowShadowPath.cubicTo(leftX + capW * 0.25f, topY + eaveDrop * 1.45f, leftX + capW * 0.45f, topY + eaveDrop * 0.75f, leftX + capW * 0.68f, topY + eaveDrop * 1.50f)
            snowShadowPath.quadTo(rightX - capW * 0.15f, topY + eaveDrop * 1.2f, rightX - 1.5f * d, topY + eaveDrop * 0.35f)
            snowShadowPath.lineTo(rightX - 1.5f * d, topY - 0.5f * d)
            snowShadowPath.lineTo(leftX + 1.5f * d, topY - 0.5f * d)
            snowShadowPath.close()
            canvas.drawPath(snowShadowPath, snowShadePaint)

            // 3. Volumetric multi-lobe 3D sculpted snowdrift cap shaded top-to-bottom
            snowCapPath.reset()
            snowCapPath.moveTo(leftX, topY + 0.5f * d)
            snowCapPath.cubicTo(leftX - 1.2f * d * capFactor, topY - peak1 * 0.7f, leftX + capW * 0.22f, topY - peak1 * 1.15f, leftX + capW * 0.36f, topY - peak1 * 0.65f)
            snowCapPath.cubicTo(leftX + capW * 0.48f, topY - peak2 * 1.22f, leftX + capW * 0.68f, topY - peak2 * 1.05f, leftX + capW * 0.78f, topY - peak3 * 0.72f)
            snowCapPath.cubicTo(rightX - capW * 0.12f, topY - peak3 * 1.1f, rightX + 1.2f * d * capFactor, topY - peak3 * 0.65f, rightX, topY + 0.8f * d)
            snowCapPath.cubicTo(rightX - capW * 0.18f, topY + eaveDrop * 1.15f, leftX + capW * 0.62f, topY + eaveDrop * 0.55f, leftX + capW * 0.46f, topY + eaveDrop * 1.18f)
            snowCapPath.cubicTo(leftX + capW * 0.28f, topY + eaveDrop * 0.62f, leftX + capW * 0.10f, topY + eaveDrop * 1.08f, leftX, topY + 0.5f * d)
            snowCapPath.close()

            shaderMatrix.reset()
            shaderMatrix.setScale(1f, (peak2 + eaveDrop + 2f * d).coerceAtLeast(6f))
            shaderMatrix.postTranslate(0f, topY - peak2)
            snowCapShader.setLocalMatrix(shaderMatrix)
            snowPaint.alpha = (255f * capFactor).toInt().coerceIn(0, 255)
            canvas.drawPath(snowCapPath, snowPaint)

            // 4. Sunlit top crest rim & twinkling frost sparkle on thick caps
            snowCrestPaint.alpha = (235f * capFactor).toInt().coerceIn(0, 255)
            snowShadowPath.reset()
            snowShadowPath.moveTo(leftX + capW * 0.10f, topY - peak1 * 0.72f)
            snowShadowPath.quadTo(leftX + capW * 0.52f, topY - peak2 * 1.04f, rightX - capW * 0.12f, topY - peak3 * 0.72f)
            canvas.drawPath(snowShadowPath, snowCrestPaint)

            if (avgDepth > 0.65f) {
                val glintAlpha = ((avgDepth - 0.65f) / 0.35f).coerceIn(0f, 1f)
                frostGlintPaint.alpha = (235f * glintAlpha).toInt().coerceIn(0, 255)
                val spX = leftX + capW * (0.28f + ((seed + i) % 5) * 0.11f)
                val spY = topY - peak2 * 0.68f
                val spPulse = 0.55f + 0.45f * sin(totalElapsedSec * 3.8f + i * 1.7f)
                val spR = (2.0f + 1.4f * glintAlpha) * d * spPulse
                sparklePath.reset()
                sparklePath.moveTo(spX, spY - spR)
                sparklePath.lineTo(spX + spR * 0.28f, spY - spR * 0.28f)
                sparklePath.lineTo(spX + spR, spY)
                sparklePath.lineTo(spX + spR * 0.28f, spY + spR * 0.28f)
                sparklePath.lineTo(spX, spY + spR)
                sparklePath.lineTo(spX - spR * 0.28f, spY + spR * 0.28f)
                sparklePath.lineTo(spX - spR, spY)
                sparklePath.lineTo(spX - spR * 0.28f, spY - spR * 0.28f)
                sparklePath.close()
                canvas.drawPath(sparklePath, frostGlintPaint)
            }
        }
        snowPaint.alpha = 255
        iciclePaint.alpha = 205
        icicleHighlightPaint.alpha = 215
        frostGlintPaint.alpha = 235
        snowCrestPaint.alpha = 235
    }

    private fun drawBottomSnowDrift(canvas: Canvas, w: Float, d: Float) {
        val driftH = 16.5f * d * snowAccum
        snowPath.reset()
        snowPath.moveTo(0f, floorY + 2f * d)
        snowPath.lineTo(0f, floorY - driftH * 0.9f)
        snowPath.cubicTo(w * 0.22f, floorY - driftH * 1.32f, w * 0.45f, floorY - driftH * 0.68f, w * 0.70f, floorY - driftH * 1.24f)
        snowPath.quadTo(w * 0.88f, floorY - driftH * 1.30f, w, floorY - driftH * 0.88f)
        snowPath.lineTo(w, floorY + 2f * d)
        snowPath.close()

        shaderMatrix.reset()
        shaderMatrix.setScale(1f, (driftH * 1.35f + 4f * d).coerceAtLeast(8f))
        shaderMatrix.postTranslate(0f, floorY - driftH * 1.32f)
        snowCapShader.setLocalMatrix(shaderMatrix)
        canvas.drawPath(snowPath, snowPaint)

        snowShadowPath.reset()
        snowShadowPath.moveTo(0f, floorY - driftH * 0.9f)
        snowShadowPath.cubicTo(w * 0.22f, floorY - driftH * 1.32f, w * 0.45f, floorY - driftH * 0.68f, w * 0.70f, floorY - driftH * 1.24f)
        snowShadowPath.quadTo(w * 0.88f, floorY - driftH * 1.30f, w, floorY - driftH * 0.88f)
        canvas.drawPath(snowShadowPath, snowCrestPaint)
    }

    private fun drawSideIceWall(canvas: Canvas, isLeft: Boolean, w: Float, d: Float) {
        val wallBaseW = 24f * d
        val fullH = (floorY - iceTopY).coerceAtLeast(80f * d)
        val curTopY = floorY - fullH * iceWallGrowth
        val edgeX = if (isLeft) 0f else w
        val dir = if (isLeft) 1f else -1f

        iceWallPath.reset()
        iceWallPath.moveTo(edgeX, floorY + 2f * d)
        iceWallPath.lineTo(edgeX, curTopY)
        iceWallPath.lineTo(edgeX + dir * (wallBaseW * 0.72f), curTopY + 5f * d)
        val steps = 7
        for (s in 1..steps) {
            val f = s.toFloat() / steps.toFloat()
            val y = curTopY + (floorY - curTopY) * f
            val jag = if (s % 2 == 0) 1.05f else 0.76f
            iceWallPath.lineTo(edgeX + dir * wallBaseW * jag, y)
        }
        iceWallPath.close()

        shaderMatrix.reset()
        shaderMatrix.postScale(wallBaseW, 1f)
        shaderMatrix.postTranslate(if (isLeft) 0f else w - wallBaseW, 0f)
        iceGradientShader.setLocalMatrix(shaderMatrix)
        canvas.drawPath(iceWallPath, iceWallPaint)
        canvas.drawPath(iceWallPath, iceFacetPaint)
    }

    private fun drawWinterTent(canvas: Canvas, u: Float) {
        val s = tentDeploy.coerceIn(0f, 1f)
        val hw = 22f * u * s
        val th = 22f * u * s
        val by = floorY - 4f * u

        tentPath.reset()
        tentPath.moveTo(campX - hw, by)
        tentPath.cubicTo(campX - hw * 0.85f, by - th, campX + hw * 0.85f, by - th, campX + hw, by)
        tentPath.close()
        canvas.drawPath(tentPath, tentOrangePaint)
        canvas.drawPath(tentPath, localInkOuter)

        // Tent doorway flap & warm glow when Ace naps inside
        canvas.drawRoundRect(campX - hw * 0.34f, by - th * 0.56f, campX + hw * 0.34f, by, 3f * u, 3f * u, if (tentWarmGlow > 0.1f) tentWarmWindowPaint else tentTrimPaint)
        canvas.drawRoundRect(campX - hw * 0.34f, by - th * 0.56f, campX + hw * 0.34f, by, 3f * u, 3f * u, localInkDetail)
    }

    private fun drawCampTableAndChair(canvas: Canvas, u: Float) {
        val s = gearDeploy.coerceIn(0f, 1f)
        val by = floorY - 4f * u
        // Small camp table
        canvas.drawLine(tableX - 6f * u * s, by, tableX - 4f * u * s, by - 9f * u * s, localInkOuter)
        canvas.drawLine(tableX + 6f * u * s, by, tableX + 4f * u * s, by - 9f * u * s, localInkOuter)
        canvas.drawRoundRect(tableX - 8f * u * s, by - 10.5f * u * s, tableX + 8f * u * s, by - 8.2f * u * s, 1.2f * u, 1.2f * u, tableTopPaint)
        canvas.drawRoundRect(tableX - 8f * u * s, by - 10.5f * u * s, tableX + 8f * u * s, by - 8.2f * u * s, 1.2f * u, 1.2f * u, localInkOuter)

        if (potOverFireFrac < 0.9f && gearDeploy > 0.8f) {
            drawCoffeePot(canvas, tableX - 2f * u, by - 10.5f * u, potPourFrac * -48f, coffeeSteamFrac * 0.4f, u)
        }
        if (mugOnTable) {
            canvas.drawRoundRect(tableX + 2.5f * u, by - 13.8f * u, tableX + 6.0f * u, by - 10.5f * u, 0.8f * u, 0.8f * u, snowPaint)
            canvas.drawRoundRect(tableX + 2.5f * u, by - 13.8f * u, tableX + 6.0f * u, by - 10.5f * u, 0.8f * u, 0.8f * u, localInkDetail)
        }

        // Camp chair beside fire
        val dir = -climbSide
        canvas.drawLine(chairX - 5f * u, by, chairX + 5f * u, by - 9f * u, localInkOuter)
        canvas.drawLine(chairX + 5f * u, by, chairX - 5f * u, by - 9f * u, localInkOuter)
        canvas.drawRoundRect(chairX - 6.5f * u, by - 10f * u, chairX + 6.5f * u, by - 7.8f * u, 1.1f * u, 1.1f * u, chairFabricPaint)
        canvas.drawRoundRect(chairX - dir * 6.5f * u, by - 21f * u, chairX - dir * 3.5f * u, by - 8f * u, 1.2f * u, 1.2f * u, chairFabricPaint)
    }

    private fun drawCoffeePot(canvas: Canvas, x: Float, y: Float, tiltDeg: Float, steam: Float, u: Float) {
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(tiltDeg)
        canvas.drawRoundRect(-3.6f * u, -6.5f * u, 3.6f * u, 0f, 1.4f * u, 1.4f * u, coffeePotPaint)
        canvas.drawRoundRect(-3.6f * u, -6.5f * u, 3.6f * u, 0f, 1.4f * u, 1.4f * u, localInkDetail)
        canvas.restore()
        if (steam > 0.05f) {
            val sy = y - 8f * u - ((totalElapsedSec * 12f) % 8f) * u
            canvas.drawCircle(x, sy, 2.2f * u, snowShadePaint)
        }
    }

    private fun drawIcePicksInHand(canvas: Canvas, u: Float) {
        val mat = rig.materials
        val px = aceFacing * 6.5f * u
        val py = -16.5f * u
        canvas.save()
        canvas.translate(px, py)
        canvas.drawLine(0f, 0f, aceFacing * 6f * u, -5f * u, pickHandlePaint.apply { strokeWidth = 1.8f * u })
        canvas.drawLine(aceFacing * 6f * u, -5f * u, aceFacing * 10f * u, -1.5f * u, mat.inkOuterPaint)
        canvas.restore()
    }

    private fun drawCoffeeMugInHand(canvas: Canvas, u: Float) {
        val px = aceFacing * 7.2f * u
        val py = -16.8f * u
        canvas.drawRoundRect(px - 1.8f * u, py - 2.6f * u, px + 1.8f * u, py + 0.8f * u, 0.7f * u, 0.7f * u, snowPaint)
        canvas.drawRoundRect(px - 1.8f * u, py - 2.6f * u, px + 1.8f * u, py + 0.8f * u, 0.7f * u, 0.7f * u, localInkDetail)
    }

    private fun drawSloshingWaterLayer(canvas: Canvas, w: Float, d: Float) {
        val baseWaterH = 26f * d * meltWaterVolume
        val topRefY = floorY - baseWaterH
        waterPath.reset()
        waterPath.moveTo(0f, floorY + 2f * d)
        val colW = w / (WATER_COLS - 1).toFloat()
        for (i in 0 until WATER_COLS) {
            val x = i * colW
            val y = (topRefY + waterH[i] * meltWaterVolume).coerceAtMost(floorY)
            waterPath.lineTo(x, y)
        }
        waterPath.lineTo(w, floorY + 2f * d)
        waterPath.close()

        shaderMatrix.reset()
        shaderMatrix.postScale(1f, (baseWaterH * 0.6f).coerceAtLeast(4f * d))
        shaderMatrix.postTranslate(w * 0.5f, floorY - baseWaterH * 0.5f)
        waterGradientShader.setLocalMatrix(shaderMatrix)
        canvas.drawPath(waterPath, waterFillPaint)

        // Bright specular foam crest along sloshing surface
        waterPath.reset()
        for (i in 0 until WATER_COLS) {
            val x = i * colW
            val y = (topRefY + waterH[i] * meltWaterVolume).coerceAtMost(floorY)
            if (i == 0) waterPath.moveTo(x, y) else waterPath.lineTo(x, y)
        }
        canvas.drawPath(waterPath, waterCrestPaint)
    }

    private fun computeBobY(effU: Float): Float {
        return if (isWalking || isClimbing) -abs(sin(walkCycleRad)) * 2.0f * effU else 0f
    }

    private fun moveAceToward(targetX: Float, speedPx: Float, dt: Float): Boolean {
        val dx = targetX - aceX
        if (abs(dx) <= speedPx * dt + 2f) {
            aceX = targetX
            isWalking = false
            return true
        }
        aceFacing = if (dx >= 0f) 1 else -1
        aceX += aceFacing * speedPx * dt
        isWalking = true
        return false
    }

    private fun recomputeAnchors(metrics: ScreenMetrics, d: Float, u: Float) {
        val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
        val h = metrics.heightPx.toFloat().coerceAtLeast(700f * d)
        floorY = metrics.floorY
        // Top of ice wall stops ~1/2 inch (~84dp) below top of screen to never cover notification bar!
        iceTopY = max(h * 0.11f, 84f * d)
        wallEdgeX = if (climbSide < 0) 24f * d else w - 24f * d
        campX = if (climbSide < 0) w * 0.28f else w * 0.72f
        chairX = campX - climbSide * 18f * u
        tableX = chairX - climbSide * 14f * u
        fireX = tableX - climbSide * 16f * u
    }

    private fun advancePhase(next: Phase) {
        phase = next
        phaseElapsedSec = 0f
    }

    companion object {
        private const val SNOW_COUNT = 96
        private const val DRIP_COUNT = 24
        private const val MAX_ZS = 6
        private const val WATER_COLS = 40
        private const val MAX_TRACKED_ICONS = 32
        private const val ICON_PATCHES = 8
    }
}
