package com.screencompanions.app.characters.aviator

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.screencompanions.app.engine.SpecialEventController
import com.screencompanions.app.model.PlatformLedge
import com.screencompanions.app.model.ScreenMetrics
import com.screencompanions.app.model.VisibilityState
import com.screencompanions.app.state.CompanionRuntimeBus
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Elaborate 5-to-10-Minute Multi-Icon Treehouse & Rope-Bridge Builder Storyline:
 * - Ace enters carrying a wooden ladder and a tied bundle of wood sticks, climbs up onto Home Screen icons,
 *   builds wooden treehouse decks, rope-and-plank suspension bridges spanning adjacent icons, additional
 *   ladders between rows, and multiple miniature treehouse buildings (Cozy Cabin, Lookout Tower, Workshop Hut,
 *   and Rustic Shack), restocking wood sticks from the ground as needed, before unrolling a swaying rope
 *   ladder all the way back to the bottom floor and walking off screen.
 * - Live Home Screen swipe tracking: if the user swipes away so any built icon disappears, structures on that
 *   icon detach, tumble downward under gravity, and crumble on the floor.
 * - Pause/resume persistence: entering a full-screen or other app cleanly hides the treehouse in place;
 *   returning to the Home Screen restores the partially-built treehouse and Ace walks back in to keep building!
 */
class IconVillageStoryEvent(
    private val rig: AceCartoonRig
) : SpecialEventController {

    private enum class StructureKind {
        DECK_ONLY,
        COZY_CABIN,
        LOOKOUT_TOWER,
        WORKSHOP_HUT,
        RUSTIC_SHACK
    }

    private enum class TaskKind {
        ENTER_WITH_LADDER,
        CLIMB_LADDER,
        BUILD_DECK,
        BUILD_ROPE_BRIDGE,
        CROSS_BRIDGE,
        BUILD_STRUCTURE_STAGE,
        PLACE_LADDER_UP,
        RESTOCK_DESCEND,
        RESTOCK_OFFSCREEN,
        RESTOCK_CLIMB_BACK,
        UNROLL_ROPE_LADDER,
        DESCEND_ROPE_LADDER,
        ADMIRE_AND_EXIT,
        RESUME_WALK_IN,
        RECOVER_FROM_COLLAPSE
    }

    private class TreeNode {
        var active = false
        val rect = RectF()
        var label = ""
        var isVirtual = false
        var deckProgress = 0f
        var structureKind = StructureKind.DECK_ONLY
        var structureStage = 0
        var structureStageFrac = 0f
        var collapsed = false
        var missingSec = 0f

        fun reset() {
            active = false
            rect.setEmpty()
            label = ""
            isVirtual = false
            deckProgress = 0f
            structureKind = StructureKind.DECK_ONLY
            structureStage = 0
            structureStageFrac = 0f
            collapsed = false
            missingSec = 0f
        }
    }

    private class TreeLadder {
        var active = false
        var fromNodeIdx = -1 // -1 means ground floor
        var toNodeIdx = -1
        var baseX = 0f
        var baseY = 0f
        var topX = 0f
        var topY = 0f
        var progress = 0f
        var collapsed = false

        fun reset() {
            active = false
            fromNodeIdx = -1
            toNodeIdx = -1
            baseX = 0f
            baseY = 0f
            topX = 0f
            topY = 0f
            progress = 0f
            collapsed = false
        }
    }

    private class TreeBridge {
        var active = false
        var fromNodeIdx = -1
        var toNodeIdx = -1
        var leftX = 0f
        var rightX = 0f
        var leftY = 0f
        var rightY = 0f
        var fromLeftToRight = true
        var progress = 0f
        var collapsed = false

        fun reset() {
            active = false
            fromNodeIdx = -1
            toNodeIdx = -1
            leftX = 0f
            rightX = 0f
            leftY = 0f
            rightY = 0f
            fromLeftToRight = true
            progress = 0f
            collapsed = false
        }
    }

    private class StoryTask(
        var kind: TaskKind = TaskKind.ENTER_WITH_LADDER,
        var targetNodeIdx: Int = 0,
        var auxNodeIdx: Int = -1,
        var linkIdx: Int = -1,
        var stageNum: Int = 0,
        var durationSec: Float = 8f
    )

    override val supportsPauseAndResume: Boolean = true
    override var reEntrySide: Int = 1
        private set

    override fun isPausedForResume(): Boolean = isPausedHidden

    override fun forceReset() {
        reset()
    }

    private val scarf = ScarfPhysics(nodeCount = 7)
    private val pose = AcePose3D()

    private val bodyYawSpring = SpringScalar(74f)
    private val headYawSpring = SpringScalar(74f)
    private val headPitchSpring = SpringScalar(0f)
    private val headRollSpring = SpringScalar(0f)
    private val torsoLeanSpring = SpringScalar(0f)

    // Pre-allocated treehouse graph & task list (zero draw allocations)
    private val nodes = Array(MAX_NODES) { TreeNode() }
    private var nodeCount: Int = 0
    private val ladders = Array(MAX_LADDERS) { TreeLadder() }
    private var ladderCount: Int = 0
    private val bridges = Array(MAX_BRIDGES) { TreeBridge() }
    private var bridgeCount: Int = 0

    private val tasks = Array(MAX_TASKS) { StoryTask() }
    private var taskCount: Int = 0
    private var currentTaskIdx: Int = 0
    private var taskElapsedSec: Float = 0f

    // Full-height final escape rope ladder anchored on top node
    private var ropeLadderActive: Boolean = false
    private var ropeLadderNodeIdx: Int = -1
    private var ropeLadderX: Float = 0f
    private var ropeLadderTopY: Float = 0f
    private var ropeLadderBottomY: Float = 0f
    private var ropeLadderUnroll: Float = 0f
    private var ropeLadderCollapsed: Boolean = false

    // Resume / restock traversal state
    private var isPausedHidden: Boolean = false
    private var currentRoutePos: Int = -1 // -1 = floor
    private var resumeSubPhase: Int = 0
    private var resumeTargetRoutePos: Int = 0
    private var resumeHopStep: Int = 0 // -1 when walking from edge to bottom of ladder 0
    private var resumeHopFrac: Float = 0f
    private var restockHopPos: Int = 0
    private var restockHopFrac: Float = 0f
    private var carriedWoodSticks: Int = MAX_STICKS_BUNDLE
    private var holdingHammer: Boolean = false
    private var carryingLadder: Boolean = false
    private var emptyHomeGraceSec: Float = 0f
    private var villageFadeAlpha: Float = 1f

    // Collapse recovery state when Ace falls off a swiped-away icon
    private var aceIsFalling: Boolean = false
    private var aceFallVy: Float = 0f
    private var collapseRecoveryTimerSec: Float = 0f
    private var pendingReplanAfterFall: Boolean = false
    private var recoverReturnTaskIdx: Int = 0

    // Ace runtime character state
    private var aceX: Float = 540f
    private var aceY: Float = 2000f
    private var aceFacing: Int = 1
    private var aceHiddenOffscreen: Boolean = false
    private var isWalking: Boolean = false
    private var isClimbing: Boolean = false
    private var walkCycleRad: Float = 0f
    private var frontArmAngleDeg: Float = 10f
    private var farArmAngleDeg: Float = 12f
    private var headPitchTargetDeg: Float = 0f
    private var headRollTargetDeg: Float = 0f
    private var torsoLeanTargetDeg: Float = 0f
    private var expression: AceExpression = AceExpression.CHEERFUL

    private var blinkTimerSec: Float = 2.6f
    private var blinkPulseSec: Float = -1f
    private var currentBlink: Float = 0f
    private var totalElapsedSec: Float = 0f
    private var activeScale: Float = 1f
    private var floorY: Float = 2100f
    private var sparkBurstX: Float = 0f
    private var sparkBurstY: Float = 0f
    private var sparkBurstAlpha: Float = 0f

    // Tumbling falling/crumbling debris physics pool (primitive arrays -> zero GC)
    private val debActive = BooleanArray(MAX_DEBRIS)
    private val debX = FloatArray(MAX_DEBRIS)
    private val debY = FloatArray(MAX_DEBRIS)
    private val debVx = FloatArray(MAX_DEBRIS)
    private val debVy = FloatArray(MAX_DEBRIS)
    private val debRot = FloatArray(MAX_DEBRIS)
    private val debSpin = FloatArray(MAX_DEBRIS)
    private val debW = FloatArray(MAX_DEBRIS)
    private val debH = FloatArray(MAX_DEBRIS)
    private val debKind = IntArray(MAX_DEBRIS) // 0=plank, 1=roof shingle, 2=brick/wall, 3=rope
    private val debRestSec = FloatArray(MAX_DEBRIS)
    private val debBounced = BooleanArray(MAX_DEBRIS)
    private var nextDebIdx: Int = 0

    // Crumble dust puffs on floor impact
    private val dustActive = BooleanArray(MAX_DUST)
    private val dustX = FloatArray(MAX_DUST)
    private val dustY = FloatArray(MAX_DUST)
    private val dustVx = FloatArray(MAX_DUST)
    private val dustVy = FloatArray(MAX_DUST)
    private val dustAge = FloatArray(MAX_DUST)
    private var nextDustIdx: Int = 0

    // Pre-allocated drawing scratch geometry & paints
    private val pawOut = FloatArray(2)
    private val plankPath = Path()
    private val ropePath = Path()
    private val roofPath = Path()
    private val pennantPath = Path()
    private val ladderRailPath = Path()

    private val oakPlankPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#C78D56")
    }
    private val oakPlankDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#8C5629")
    }
    private val logBeamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#6E411F")
    }
    private val wallPinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#DEB587")
    }
    private val shingleRedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#B54434")
    }
    private val shingleCedarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#8C4A2F")
    }
    private val windowGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFE07D")
    }
    private val doorWoodPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#543018")
    }
    private val chimneyBrickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#9B3B2E")
    }
    private val hempRopePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#D4A36A")
    }
    private val hempRopeShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#2B1F16")
    }
    private val woodSparkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#FFE066")
    }
    private val dustPuffPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(190, 232, 224, 210)
    }
    private val flagRedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E63946")
    }
    private val flagGoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFB703")
    }
    private val flagTealPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#2A9D8F")
    }
    private val ladderFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#DFB183")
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
        isPausedHidden = false
        scarf.reset()
        for (i in 0 until MAX_NODES) nodes[i].reset()
        for (i in 0 until MAX_LADDERS) ladders[i].reset()
        for (i in 0 until MAX_BRIDGES) bridges[i].reset()
        for (i in 0 until MAX_DEBRIS) debActive[i] = false
        for (i in 0 until MAX_DUST) dustActive[i] = false
        nodeCount = 0
        ladderCount = 0
        bridgeCount = 0
        taskCount = 0
        currentTaskIdx = 0
        ropeLadderActive = false
        ropeLadderCollapsed = false
        aceIsFalling = false
        pendingReplanAfterFall = false
    }

    override fun onPauseForAppSwitch() {
        if (taskCount > 0 && currentTaskIdx < taskCount) {
            isPausedHidden = true
            isWalking = false
            isClimbing = false
            holdingHammer = false
        }
    }

    override fun onResumeOnHomeScreen(
        metrics: ScreenMetrics,
        ledges: List<PlatformLedge>,
        scale: Float
    ) {
        if (taskCount <= 0) return
        val d = metrics.density.coerceAtLeast(1f)
        activeScale = scale
        val u = d * scale
        floorY = metrics.floorY
        isPausedHidden = false
        emptyHomeGraceSec = 0f

        // Wait briefly in place if home ledges are still populating, else walk Ace back onto screen!
        val task = tasks[currentTaskIdx.coerceIn(0, taskCount - 1)]
        if (task.kind == TaskKind.ADMIRE_AND_EXIT) {
            return
        }

        // Preserve any unfinished progress; if Ace wasn't already walking off-screen, bring him back from screen edge!
        if (currentRoutePos >= 0 && !nodes[currentRoutePos.coerceIn(0, max(0, nodeCount - 1))].collapsed) {
            resumeTargetRoutePos = currentRoutePos
            val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
            val enterLeft = (if (nodeCount > 0) nodes[0].rect.centerX() else w * 0.5f) <= w * 0.5f
            aceX = if (enterLeft) -44f * u else w + 44f * u
            aceY = floorY
            aceFacing = if (enterLeft) 1 else -1
            aceHiddenOffscreen = false
            carriedWoodSticks = MAX_STICKS_BUNDLE
            resumeSubPhase = 1
            resumeHopStep = -1
            resumeHopFrac = 0f

            // Insert a transient RESUME_WALK_IN task or track via resumeSubPhase? Wait: using flag keeps taskCount intact!
            // Store return task index and jump cleanly via dedicated handler flags
            recoverReturnTaskIdx = currentTaskIdx
            scarf.snapToAnchor(
                anchorX = aceX - aceFacing * 2.2f * u,
                anchorY = aceY - 21.0f * u,
                trailingDir = -aceFacing,
                segmentLengthPx = 4.4f * u
            )
            val _unused = ledges
        }
    }

    override fun start(
        exitSide: Int,
        metrics: ScreenMetrics,
        ledges: List<PlatformLedge>,
        scale: Float
    ) {
        reset()
        val d = metrics.density.coerceAtLeast(1f)
        activeScale = scale
        val u = d * scale
        floorY = metrics.floorY

        reEntrySide = if (exitSide >= 0) 1 else -1
        totalElapsedSec = 0f
        emptyHomeGraceSec = 0f
        villageFadeAlpha = 1f
        isPausedHidden = false
        resumeSubPhase = 0
        carriedWoodSticks = MAX_STICKS_BUNDLE
        holdingHammer = false
        carryingLadder = false
        currentRoutePos = -1

        planTreehouseNetwork(metrics, ledges, d, u)
        buildChoreographedTasks(d)

        val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
        val firstX = if (nodeCount > 0) nodes[0].rect.centerX() else w * 0.5f
        val enterLeft = firstX <= w * 0.5f
        aceX = if (enterLeft) -48f * u else w + 48f * u
        aceY = floorY
        aceFacing = if (enterLeft) 1 else -1
        aceHiddenOffscreen = false
        reEntrySide = if (aceFacing > 0) -1 else 1

        bodyYawSpring.snap(aceFacing * 74f)
        headYawSpring.snap(aceFacing * 64f)
        headPitchSpring.snap(0f)
        headRollSpring.snap(0f)
        torsoLeanSpring.snap(0f)

        scarf.snapToAnchor(
            anchorX = aceX - aceFacing * 2.2f * u,
            anchorY = aceY - 21.0f * u,
            trailingDir = -aceFacing,
            segmentLengthPx = 4.4f * u
        )
    }

    override fun update(dt: Float, metrics: ScreenMetrics): Boolean {
        if (isPausedHidden) return true

        val d = metrics.density.coerceAtLeast(1f)
        activeScale = CompanionRuntimeBus.characterScale.value
        val u = d * activeScale
        floorY = metrics.floorY

        totalElapsedSec += dt
        isWalking = false
        isClimbing = false
        holdingHammer = false
        carryingLadder = false
        sparkBurstAlpha = (sparkBurstAlpha - dt * 3.8f).coerceAtLeast(0f)
        headPitchTargetDeg = 0f
        headRollTargetDeg = 0f
        torsoLeanTargetDeg = 0f

        // Natural blink cycle
        blinkTimerSec -= dt
        if (blinkTimerSec <= 0f) {
            blinkTimerSec = 3.1f + (totalElapsedSec % 2.1f)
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

        // 1. Update debris & floor dust particles
        updateDebrisAndDust(dt, d, u)

        // 2. Track live Home Screen icons for swipe-to-collapse physics (only when actively on Home Screen!)
        if (CompanionRuntimeBus.visibilityState.value == VisibilityState.ACTIVE_HOME && !aceIsFalling && !pendingReplanAfterFall) {
            checkLiveIconIntegrity(dt, metrics, d, u)
        }

        // 3. Handle collapse-fall & recovery if an icon beneath Ace was swiped away!
        if (aceIsFalling) {
            updateAceCollapseFall(dt, metrics, d, u)
        } else if (pendingReplanAfterFall) {
            collapseRecoveryTimerSec += dt
            expression = AceExpression.TURBULENCE_WHOA
            headPitchTargetDeg = -18f
            frontArmAngleDeg = -32f
            farArmAngleDeg = -28f
            if (collapseRecoveryTimerSec >= 1.15f) {
                pendingReplanAfterFall = false
                val live = CompanionRuntimeBus.detectedLedges.value
                if (live.size >= 2) {
                    // Replan fresh treehouse continuation on the new Home Screen page!
                    replanAfterSwipe(metrics, live, d, u)
                } else {
                    // Sparse / blank page: tidy exit walk-off
                    taskCount = 1
                    currentTaskIdx = 0
                    taskElapsedSec = 0f
                    tasks[0].kind = TaskKind.ADMIRE_AND_EXIT
                    tasks[0].durationSec = 4.5f
                }
            }
        } else if (resumeSubPhase > 0) {
            updateResumeWalkAndClimb(dt, d, u)
        } else {
            val keepGoing = updateActiveStoryTask(dt, metrics, d, u)
            if (!keepGoing) return false
        }

        if (isWalking || isClimbing) {
            walkCycleRad = (walkCycleRad + dt * (if (isClimbing) 12.6f else 11.4f)) % (Math.PI.toFloat() * 2f)
        }

        if (!aceHiddenOffscreen) {
            val faceSign = if (aceFacing >= 0) 1f else -1f
            val targetBodyYaw = when {
                isClimbing -> faceSign * 126f // Iconic 3/4 rear ladder climbing!
                isWalking -> faceSign * (74f + sin(walkCycleRad) * 6f)
                expression == AceExpression.BIG_GRIN -> faceSign * 28f
                else -> faceSign * 64f
            }
            val targetHeadYaw = when {
                isClimbing -> faceSign * 94f
                expression == AceExpression.BIG_GRIN -> faceSign * 14f
                isWalking -> faceSign * 60f
                else -> faceSign * 54f
            }

            val bodyYaw = bodyYawSpring.stepAngleDeg(targetBodyYaw, dt, omega = 10.5f, damping = 0.90f)
            val headYaw = headYawSpring.stepAngleDeg(targetHeadYaw, dt, omega = 12.5f, damping = 0.88f)
            val headPitch = headPitchSpring.step(headPitchTargetDeg, dt, omega = 10f, damping = 0.90f)
            val headRoll = headRollSpring.step(headRollTargetDeg, dt, omega = 10f, damping = 0.90f)
            val torsoLean = torsoLeanSpring.step(torsoLeanTargetDeg, dt, omega = 8.5f, damping = 0.88f)

            pose.bodyYawDeg = bodyYaw
            pose.headYawDeg = headYaw
            pose.headPitchDeg = headPitch
            pose.headRollDeg = headRoll
            pose.headNeckTiltDeg = 0f
            pose.torsoLeanDeg = torsoLean
            pose.squashX = 1f
            pose.squashY = 1f
            pose.isSeated = false
            pose.isAirborne = aceIsFalling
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
            pose.tailWagDeg = -22f + sin(totalElapsedSec * (if (expression == AceExpression.BIG_GRIN) 14f else 6.8f)) * 16f
            pose.earSwingDeg = when {
                aceIsFalling -> -48f
                isWalking -> 14f + sin(walkCycleRad) * 12f
                isClimbing -> 15f
                else -> 7f + sin(totalElapsedSec * 2.2f) * 3f
            }
            pose.blinkAmount = currentBlink
            pose.snoreBreath = 0f
            pose.expression = expression
            pose.wearReadingGlasses = false
            pose.gogglesOverEyes = false
            pose.warmLightStrength = 0f
            pose.warmLightDirX = faceSign

            if (isClimbing) {
                pose.farArm.set(angleDeg = -114f - cos(walkCycleRad) * 26f, elbowBendDeg = 22f, lengthDp = 9.4f, visible = true)
                pose.nearArm.set(angleDeg = -116f + cos(walkCycleRad) * 26f, elbowBendDeg = 22f, lengthDp = 9.6f, visible = true)
            } else {
                pose.farArm.set(angleDeg = farArmAngleDeg, elbowBendDeg = 16f, lengthDp = 8.4f, visible = true)
                pose.nearArm.set(angleDeg = frontArmAngleDeg, elbowBendDeg = 18f, lengthDp = 9.2f, visible = true)
            }

            val sinBodyY = sin(Rig3DMath.degToRad(bodyYaw))
            val cosBodyY = cos(Rig3DMath.degToRad(bodyYaw))
            val poseY = computeBobOffsetY(u)
            scarf.update(
                dt = dt,
                anchorX = aceX - sinBodyY * 2.2f * u,
                anchorY = aceY - 20.6f * u + poseY,
                trailingDir = if (sinBodyY >= 0f) -1 else 1,
                density = d,
                scale = activeScale,
                windStrengthDpPerSec = when {
                    aceIsFalling -> 92f
                    isWalking -> 58f
                    isClimbing -> 42f
                    else -> 26f
                },
                segmentLengthDp = 4.4f,
                trailingZ = -cosBodyY
            )
        }

        return true
    }

    override fun draw(canvas: Canvas, metrics: ScreenMetrics, scale: Float) {
        if (isPausedHidden) return

        val d = metrics.density.coerceAtLeast(1f)
        val u = d * scale
        val mat = rig.materials
        mat.syncStrokeWidths(u)
        val alphaInt = (villageFadeAlpha.coerceIn(0f, 1f) * 255f).toInt()
        if (alphaInt <= 2) return

        localInkOuter.strokeWidth = (1.52f * u).coerceAtLeast(1.35f)
        localInkDetail.strokeWidth = (0.94f * u).coerceAtLeast(0.85f)
        hempRopePaint.strokeWidth = (1.55f * u).coerceAtLeast(1.3f)
        hempRopeShadowPaint.strokeWidth = (2.6f * u).coerceAtLeast(2.1f)
        woodSparkPaint.strokeWidth = (1.7f * u).coerceAtLeast(1.35f)

        localInkOuter.alpha = alphaInt
        localInkDetail.alpha = alphaInt
        oakPlankPaint.alpha = alphaInt
        oakPlankDarkPaint.alpha = alphaInt
        logBeamPaint.alpha = alphaInt
        wallPinePaint.alpha = alphaInt
        shingleRedPaint.alpha = alphaInt
        shingleCedarPaint.alpha = alphaInt
        windowGlowPaint.alpha = alphaInt
        doorWoodPaint.alpha = alphaInt
        chimneyBrickPaint.alpha = alphaInt
        hempRopePaint.alpha = alphaInt
        hempRopeShadowPaint.alpha = alphaInt
        ladderFillPaint.alpha = alphaInt
        flagRedPaint.alpha = alphaInt
        flagGoldPaint.alpha = alphaInt
        flagTealPaint.alpha = alphaInt

        // 1. Built Wooden Ladders (behind Ace & buildings)
        for (i in 0 until ladderCount) {
            val l = ladders[i]
            if (l.active && !l.collapsed && l.progress > 0.04f) {
                drawTreeLadder(canvas, l, u)
            }
        }

        // 2. Full-Height Unrolling Swaying Escape Rope Ladder
        if (ropeLadderActive && !ropeLadderCollapsed && ropeLadderUnroll > 0.04f) {
            drawFullHeightRopeLadder(canvas, u)
        }

        // 3. Built Rope-and-Plank Suspension Bridges between Icons
        for (i in 0 until bridgeCount) {
            val b = bridges[i]
            if (b.active && !b.collapsed && b.progress > 0.04f) {
                drawRopeSuspensionBridge(canvas, b, u)
            }
        }

        // 4. Treehouse Wooden Decks & Buildings perched atop Home Screen Icons
        for (i in 0 until nodeCount) {
            val n = nodes[i]
            if (n.active && !n.collapsed) {
                if (n.deckProgress > 0.04f) {
                    drawIconTreeDeck(canvas, n, u)
                }
                if (n.structureKind != StructureKind.DECK_ONLY && n.structureStage > 0) {
                    drawIconBuilding(canvas, n, u)
                }
            }
        }

        // 5. Tumbling Falling Debris & Floor Crumble Dust Puffs
        drawDebrisAndDust(canvas, u)

        // 6. Ace Character + Back Wood Bundle + Carried Ladder + Hammer Sparks
        if (!aceHiddenOffscreen) {
            val poseY = computeBobOffsetY(u)
            val groundedSurfaceY = findGroundShadowSurfaceY(u)
            if (groundedSurfaceY != null && abs(aceY - groundedSurfaceY) < 6f * u) {
                mat.drawSoftShadow(canvas, aceX, groundedSurfaceY + 0.4f * u, 13.0f * u, 2.9f * u, 0.95f)
            }

            // Back layer of Ace torso & legs
            canvas.save()
            canvas.translate(aceX, aceY + poseY)
            rig.drawBackAndTorso3D(canvas, pose, u)
            canvas.restore()

            // Carried bundle of wood sticks strapped neatly on Ace's back!
            if (carriedWoodSticks > 0) {
                drawCarriedStickBundle(canvas, aceX - aceFacing * 3.8f * u, aceY - 14.5f * u + poseY, aceFacing, carriedWoodSticks, u)
            }

            // Billowing crimson scarf
            scarf.draw(canvas, density = d, scale = scale, baseHalfWidthDp = 2.8f)

            // Carried wooden ladder tucked under Ace's arm on arrival
            if (carryingLadder) {
                drawCarriedMiniLadder(canvas, aceX, aceY - 14.2f * u + poseY, aceFacing, u)
            }

            // Collar, 3D head & near arm
            canvas.save()
            canvas.translate(aceX, aceY + poseY)
            rig.drawCollarHeadAndFrontArm3D(canvas, pose, u)
            if (holdingHammer) {
                drawHammerInPaw(canvas, pose, aceFacing, u)
            }
            canvas.restore()
        }

        // 7. Carpentry Hammer Sparks
        if (sparkBurstAlpha > 0.04f) {
            woodSparkPaint.alpha = (sparkBurstAlpha * 255f).toInt().coerceIn(0, 255)
            for (k in 0..4) {
                val ang = -2.7f + k * 0.55f
                val r1 = 2.2f * u
                val r2 = (6.5f + (1f - sparkBurstAlpha) * 7f) * u
                canvas.drawLine(
                    sparkBurstX + cos(ang) * r1, sparkBurstY + sin(ang) * r1,
                    sparkBurstX + cos(ang) * r2, sparkBurstY + sin(ang) * r2,
                    woodSparkPaint
                )
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 1. MULTI-ICON TREEHOUSE GRAPH PLANNER & CHOREOGRAPHER
    // ---------------------------------------------------------------------------------------------

    private fun planTreehouseNetwork(
        metrics: ScreenMetrics,
        ledges: List<PlatformLedge>,
        d: Float,
        u: Float
    ) {
        val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
        val h = metrics.heightPx.toFloat().coerceAtLeast(720f * d)
        val usableTopMin = 105f * d
        val usableBotMax = floorY - 78f * d

        // Collect real icon ledges sorted by row (bottom -> top)
        val filtered = ledges.filter {
            !it.isFloor && it.topY in usableTopMin..usableBotMax && it.bounds.width() >= 28f * d
        }

        val rows = clusterIntoRows(filtered, rowTolPx = 42f * d)
        val picked = ArrayList<PlatformLedge>(12)

        if (rows.size >= 2) {
            // Walk rows bottom-to-top picking up to 3 connected icons per row in a scenic zigzag!
            var preferLeft = Random.nextBoolean()
            for (r in rows.indices) {
                if (picked.size >= MAX_ROUTE_ICONS) break
                val row = rows[r]
                val ordered = if (preferLeft) row.sortedBy { it.centerX } else row.sortedByDescending { it.centerX }
                var addedOnRow = 0
                for (cand in ordered) {
                    if (picked.size >= MAX_ROUTE_ICONS || addedOnRow >= 3) break
                    val prev = picked.lastOrNull()
                    if (prev != null && abs(prev.topY - cand.topY) <= 42f * d) {
                        val horizGap = abs(cand.centerX - prev.centerX)
                        if (horizGap in (48f * d)..(w * 0.56f)) {
                            picked.add(cand)
                            addedOnRow++
                        }
                    } else {
                        picked.add(cand)
                        addedOnRow++
                    }
                }
                preferLeft = !preferLeft
            }
        }

        // Fill fallback grid platforms cleanly if the screen had fewer than 6 usable real icons
        val needed = max(6, min(10, picked.size.coerceAtLeast(6)))
        if (picked.size < needed) {
            val padX = 56f * d
            val spanW = (w - padX * 2f).coerceAtLeast(180f * d)
            val virtualRows = 3
            val baseRowY = floorY - 125f * d
            val rowStepY = ((floorY - 170f * d) / 3.2f).coerceIn(88f * d, 165f * d)

            for (idx in picked.size until needed) {
                val vr = idx / 2
                val vc = idx % 2
                val cx = if (vr % 2 == 0) {
                    padX + spanW * (0.24f + vc * 0.50f)
                } else {
                    padX + spanW * (0.74f - vc * 0.50f)
                }
                val topY = (baseRowY - (vr.coerceAtMost(virtualRows - 1)) * rowStepY).coerceAtLeast(115f * d)
                val boxHalfW = 28f * d
                picked.add(
                    PlatformLedge(
                        id = "virtual_$idx",
                        bounds = RectF(cx - boxHalfW, topY, cx + boxHalfW, topY + 56f * d),
                        label = "",
                        isFloor = false
                    )
                )
            }
        }

        nodeCount = min(MAX_NODES, picked.size)
        for (i in 0 until nodeCount) {
            val l = picked[i]
            val n = nodes[i]
            n.active = true
            n.rect.set(l.bounds)
            n.label = l.label
            n.isVirtual = l.id.startsWith("virtual_")
            n.deckProgress = 0f
            n.structureStage = 0
            n.structureStageFrac = 0f
            n.collapsed = false
            n.missingSec = 0f
            n.structureKind = assignStructureForNode(i, nodeCount)
        }

        // Build Ladders & Bridges along the sequential route 0 -> 1 -> ... -> nodeCount-1
        // Ladder #0 leads from Floor -> Node 0
        ladderCount = 0
        bridgeCount = 0
        addLadderLink(fromIdx = -1, toIdx = 0, w = w, d = d, u = u)

        for (i in 0 until nodeCount - 1) {
            val a = nodes[i]
            val b = nodes[i + 1]
            val sameRow = abs(a.rect.top - b.rect.top) <= 46f * d
            if (sameRow && bridgeCount < MAX_BRIDGES) {
                addBridgeLink(fromIdx = i, toIdx = i + 1)
            } else if (ladderCount < MAX_LADDERS) {
                addLadderLink(fromIdx = i, toIdx = i + 1, w = w, d = d, u = u)
            }
        }

        // Configure final full-height escape rope ladder on top node (clear side away from last bridge/ladder)
        val topNode = nodes[nodeCount - 1]
        val clearLeft = topNode.rect.centerX() < w * 0.5f
        ropeLadderNodeIdx = nodeCount - 1
        ropeLadderX = if (clearLeft) {
            (topNode.rect.left - 8f * u).coerceAtLeast(18f * u)
        } else {
            (topNode.rect.right + 8f * u).coerceAtMost(w - 18f * u)
        }
        ropeLadderTopY = topNode.rect.top - 3.5f * u
        ropeLadderBottomY = floorY
        ropeLadderUnroll = 0f
        ropeLadderActive = false
        ropeLadderCollapsed = false
    }

    private fun clusterIntoRows(ledges: List<PlatformLedge>, rowTolPx: Float): List<List<PlatformLedge>> {
        if (ledges.isEmpty()) return emptyList()
        val sortedByBottom = ledges.sortedByDescending { it.topY }
        val result = ArrayList<MutableList<PlatformLedge>>()
        for (l in sortedByBottom) {
            val lastRow = result.lastOrNull()
            if (lastRow == null || abs(lastRow[0].topY - l.topY) > rowTolPx) {
                result.add(mutableListOf(l))
            } else {
                lastRow.add(l)
            }
        }
        return result
    }

    private fun assignStructureForNode(idx: Int, total: Int): StructureKind {
        if (idx == 0) return StructureKind.DECK_ONLY
        if (idx == total - 1) return StructureKind.RUSTIC_SHACK
        if (idx == total / 2) return StructureKind.COZY_CABIN
        return when (idx % 4) {
            1 -> StructureKind.DECK_ONLY
            2 -> StructureKind.WORKSHOP_HUT
            3 -> StructureKind.LOOKOUT_TOWER
            else -> StructureKind.COZY_CABIN
        }
    }

    private fun addLadderLink(fromIdx: Int, toIdx: Int, w: Float, d: Float, u: Float) {
        if (ladderCount >= MAX_LADDERS) return
        val lad = ladders[ladderCount++]
        val toRect = nodes[toIdx].rect
        lad.active = true
        lad.fromNodeIdx = fromIdx
        lad.toNodeIdx = toIdx
        lad.collapsed = false
        lad.progress = 0f

        if (fromIdx < 0) {
            val sideOffset = if (toRect.centerX() > w * 0.5f) -18f * d else 18f * d
            lad.topX = toRect.centerX()
            lad.topY = toRect.top
            lad.baseX = (toRect.centerX() + sideOffset).coerceIn(22f * u, w - 22f * u)
            lad.baseY = floorY
        } else {
            val fromRect = nodes[fromIdx].rect
            lad.baseX = fromRect.centerX()
            lad.baseY = fromRect.top
            lad.topX = toRect.centerX()
            lad.topY = toRect.top
        }
    }

    private fun addBridgeLink(fromIdx: Int, toIdx: Int) {
        if (bridgeCount >= MAX_BRIDGES) return
        val br = bridges[bridgeCount++]
        val a = nodes[fromIdx].rect
        val b = nodes[toIdx].rect
        br.active = true
        br.fromNodeIdx = fromIdx
        br.toNodeIdx = toIdx
        br.collapsed = false
        br.progress = 0f
        if (a.centerX() <= b.centerX()) {
            br.leftX = a.right
            br.leftY = a.top
            br.rightX = b.left
            br.rightY = b.top
            br.fromLeftToRight = true
        } else {
            br.leftX = b.right
            br.leftY = b.top
            br.rightX = a.left
            br.rightY = a.top
            br.fromLeftToRight = false
        }
    }

    private fun buildChoreographedTasks(d: Float) {
        taskCount = 0
        currentTaskIdx = 0
        taskElapsedSec = 0f
        var simSticks = MAX_STICKS_BUNDLE

        fun addTask(kind: TaskKind, nodeIdx: Int = 0, auxIdx: Int = -1, linkIdx: Int = -1, stageNum: Int = 0, dur: Float) {
            if (taskCount >= MAX_TASKS) return
            val t = tasks[taskCount++]
            t.kind = kind
            t.targetNodeIdx = nodeIdx
            t.auxNodeIdx = auxIdx
            t.linkIdx = linkIdx
            t.stageNum = stageNum
            t.durationSec = dur
        }

        // Start: Enter with Ladder #0 + wood bundle, place it, and climb to Icon 0
        addTask(TaskKind.ENTER_WITH_LADDER, nodeIdx = 0, linkIdx = 0, dur = 11.5f)
        addTask(TaskKind.CLIMB_LADDER, nodeIdx = 0, auxIdx = -1, linkIdx = 0, dur = 5.8f)

        for (i in 0 until nodeCount) {
            // Check wood stick restock cleanly before big builds if bundle runs empty!
            if (simSticks <= 0 && i > 0) {
                addTask(TaskKind.RESTOCK_DESCEND, nodeIdx = i, dur = 11.0f)
                addTask(TaskKind.RESTOCK_OFFSCREEN, nodeIdx = i, dur = 1.6f)
                addTask(TaskKind.RESTOCK_CLIMB_BACK, nodeIdx = i, dur = 12.0f)
                simSticks = MAX_STICKS_BUNDLE
            }

            // Build wooden plank deck & railings on icon i
            addTask(TaskKind.BUILD_DECK, nodeIdx = i, dur = 11.5f)
            simSticks = max(0, simSticks - 1)

            // Build miniature treehouse building in progressive stages
            val kind = nodes[i].structureKind
            val totalStages = when (kind) {
                StructureKind.COZY_CABIN, StructureKind.WORKSHOP_HUT -> 4
                StructureKind.LOOKOUT_TOWER, StructureKind.RUSTIC_SHACK -> 3
                StructureKind.DECK_ONLY -> 0
            }
            for (st in 1..totalStages) {
                if (simSticks <= 0) {
                    addTask(TaskKind.RESTOCK_DESCEND, nodeIdx = i, dur = 10.5f)
                    addTask(TaskKind.RESTOCK_OFFSCREEN, nodeIdx = i, dur = 1.6f)
                    addTask(TaskKind.RESTOCK_CLIMB_BACK, nodeIdx = i, dur = 11.5f)
                    simSticks = MAX_STICKS_BUNDLE
                }
                addTask(TaskKind.BUILD_STRUCTURE_STAGE, nodeIdx = i, stageNum = st, dur = 11.5f)
                simSticks = max(0, simSticks - 1)
            }

            // Transition to next icon i+1 (either Rope Bridge or Wooden Ladder up)
            if (i < nodeCount - 1) {
                val brIdx = findBridgeBetween(i, i + 1)
                if (brIdx >= 0) {
                    if (simSticks <= 1) {
                        addTask(TaskKind.RESTOCK_DESCEND, nodeIdx = i, dur = 10.5f)
                        addTask(TaskKind.RESTOCK_OFFSCREEN, nodeIdx = i, dur = 1.6f)
                        addTask(TaskKind.RESTOCK_CLIMB_BACK, nodeIdx = i, dur = 11.5f)
                        simSticks = MAX_STICKS_BUNDLE
                    }
                    addTask(TaskKind.BUILD_ROPE_BRIDGE, nodeIdx = i + 1, auxIdx = i, linkIdx = brIdx, dur = 21.0f)
                    addTask(TaskKind.CROSS_BRIDGE, nodeIdx = i + 1, auxIdx = i, linkIdx = brIdx, dur = 6.2f)
                    simSticks = max(0, simSticks - 2)
                } else {
                    val ladIdx = findLadderBetween(i, i + 1)
                    if (ladIdx >= 0) {
                        addTask(TaskKind.PLACE_LADDER_UP, nodeIdx = i + 1, auxIdx = i, linkIdx = ladIdx, dur = 10.5f)
                        addTask(TaskKind.CLIMB_LADDER, nodeIdx = i + 1, auxIdx = i, linkIdx = ladIdx, dur = 5.4f)
                        simSticks = max(0, simSticks - 1)
                    }
                }
            }
        }

        // Final top icon: tie rope ladder, unroll all the way to floorY, descend, admire, walk off!
        val topIdx = nodeCount - 1
        addTask(TaskKind.UNROLL_ROPE_LADDER, nodeIdx = topIdx, dur = 7.5f)
        addTask(TaskKind.DESCEND_ROPE_LADDER, nodeIdx = topIdx, dur = 10.5f)
        addTask(TaskKind.ADMIRE_AND_EXIT, nodeIdx = topIdx, dur = 10.0f)

        val _unused = d
    }

    private fun findBridgeBetween(a: Int, b: Int): Int {
        for (i in 0 until bridgeCount) {
            val br = bridges[i]
            if (br.fromNodeIdx == a && br.toNodeIdx == b) return i
        }
        return -1
    }

    private fun findLadderBetween(a: Int, b: Int): Int {
        for (i in 0 until ladderCount) {
            val lad = ladders[i]
            if (lad.fromNodeIdx == a && lad.toNodeIdx == b) return i
        }
        return -1
    }

    // ---------------------------------------------------------------------------------------------
    // 2. CHOREOGRAPHED TASK EXECUTION, RESTOCK, RESUME & SWIPE RECOVERY
    // ---------------------------------------------------------------------------------------------

    private fun updateActiveStoryTask(dt: Float, metrics: ScreenMetrics, d: Float, u: Float): Boolean {
        if (currentTaskIdx >= taskCount) return false
        val tObj = tasks[currentTaskIdx]
        taskElapsedSec += dt

        when (tObj.kind) {
            TaskKind.ENTER_WITH_LADDER -> {
                val lad = ladders[tObj.linkIdx]
                val footTarget = lad.baseX
                val arrived = moveAceToward(footTarget, speedPx = 66f * d, dt = dt)
                if (!arrived) {
                    carryingLadder = true
                    frontArmAngleDeg = -58f
                    farArmAngleDeg = sin(walkCycleRad) * 20f
                    expression = AceExpression.CHEERFUL
                } else {
                    carryingLadder = false
                    aceFacing = if (lad.topX >= aceX) 1 else -1
                    lad.progress = ((taskElapsedSec - 3.5f) / 3.5f).coerceIn(0.15f, 1f)
                    holdingHammer = true
                    frontArmAngleDeg = -84f + sin(totalElapsedSec * 16f) * 22f
                    headPitchTargetDeg = -14f
                    expression = AceExpression.PROUD_PILOT
                    if (lad.progress >= 1f && taskElapsedSec >= 6.8f) {
                        advanceTask()
                    }
                }
            }

            TaskKind.CLIMB_LADDER -> {
                val lad = ladders[tObj.linkIdx]
                if (lad.collapsed) {
                    advanceTask()
                    return true
                }
                lad.progress = 1f
                val p = (taskElapsedSec / tObj.durationSec).coerceIn(0f, 1f)
                isClimbing = true
                aceX = lad.baseX + (lad.topX - lad.baseX) * p
                aceY = lad.baseY + (lad.topY - lad.baseY) * p
                aceFacing = if (lad.topX >= lad.baseX) 1 else -1
                headPitchTargetDeg = -14f
                torsoLeanTargetDeg = aceFacing * 5f
                expression = AceExpression.CHEERFUL
                if (p >= 1f) {
                    currentRoutePos = tObj.targetNodeIdx
                    aceX = nodes[currentRoutePos].rect.centerX()
                    aceY = nodes[currentRoutePos].rect.top
                    advanceTask()
                }
            }

            TaskKind.BUILD_DECK -> {
                val node = nodes[tObj.targetNodeIdx]
                if (node.collapsed) {
                    advanceTask()
                    return true
                }
                currentRoutePos = tObj.targetNodeIdx
                aceY = node.rect.top
                val pacePos = sin(taskElapsedSec * 1.15f)
                val targetX = node.rect.centerX() + pacePos * (node.rect.width() * 0.28f)
                moveAceToward(targetX, speedPx = 38f * d, dt = dt)
                val p = (taskElapsedSec / tObj.durationSec).coerceIn(0f, 1f)
                node.deckProgress = p
                holdingHammer = true
                frontArmAngleDeg = -86f + sin(totalElapsedSec * 18f) * 28f
                farArmAngleDeg = 14f
                headPitchTargetDeg = 10f
                expression = if (p > 0.85f) AceExpression.BIG_GRIN else AceExpression.TINKER_SQUINT
                if (sin(totalElapsedSec * 18f) > 0.90f) {
                    triggerSpark(aceX + aceFacing * 7.5f * u, aceY - 12.5f * u)
                }
                if (p >= 1f) {
                    carriedWoodSticks = max(0, carriedWoodSticks - 1)
                    advanceTask()
                }
            }

            TaskKind.BUILD_ROPE_BRIDGE -> {
                val br = bridges[tObj.linkIdx]
                val fromNode = nodes[tObj.auxNodeIdx]
                if (br.collapsed || fromNode.collapsed) {
                    advanceTask()
                    return true
                }
                currentRoutePos = tObj.auxNodeIdx
                aceY = fromNode.rect.top
                val anchorEdgeX = if (br.fromLeftToRight) fromNode.rect.right - 6f * u else fromNode.rect.left + 6f * u
                val arrived = moveAceToward(anchorEdgeX, speedPx = 54f * d, dt = dt)
                aceFacing = if (br.fromLeftToRight) 1 else -1

                val p = (taskElapsedSec / tObj.durationSec).coerceIn(0f, 1f)
                br.progress = p
                holdingHammer = arrived
                frontArmAngleDeg = -84f + sin(totalElapsedSec * 17f) * 26f
                farArmAngleDeg = -48f
                headPitchTargetDeg = 8f
                expression = AceExpression.TINKER_SQUINT
                if (arrived && sin(totalElapsedSec * 17f) > 0.92f) {
                    triggerSpark(aceX + aceFacing * 8f * u, aceY - 8f * u)
                }
                if (p >= 1f) {
                    carriedWoodSticks = max(0, carriedWoodSticks - 2)
                    advanceTask()
                }
            }

            TaskKind.CROSS_BRIDGE -> {
                val br = bridges[tObj.linkIdx]
                val targetNode = nodes[tObj.targetNodeIdx]
                if (br.collapsed || targetNode.collapsed) {
                    advanceTask()
                    return true
                }
                br.progress = 1f
                val p = (taskElapsedSec / tObj.durationSec).coerceIn(0f, 1f)
                val xStart = nodes[tObj.auxNodeIdx].rect.centerX()
                val xEnd = targetNode.rect.centerX()
                aceX = xStart + (xEnd - xStart) * p
                aceFacing = if (xEnd >= xStart) 1 else -1
                aceY = sampleBridgeWalkY(br, aceX, u)
                isWalking = true
                frontArmAngleDeg = -sin(walkCycleRad) * 24f
                farArmAngleDeg = sin(walkCycleRad) * 22f
                expression = AceExpression.PROUD_PILOT
                if (p >= 1f) {
                    currentRoutePos = tObj.targetNodeIdx
                    aceX = targetNode.rect.centerX()
                    aceY = targetNode.rect.top
                    advanceTask()
                }
            }

            TaskKind.BUILD_STRUCTURE_STAGE -> {
                val node = nodes[tObj.targetNodeIdx]
                if (node.collapsed) {
                    advanceTask()
                    return true
                }
                currentRoutePos = tObj.targetNodeIdx
                aceY = node.rect.top
                val sweepX = node.rect.centerX() + sin(taskElapsedSec * 1.4f) * (node.rect.width() * 0.25f)
                moveAceToward(sweepX, speedPx = 34f * d, dt = dt)
                val p = (taskElapsedSec / tObj.durationSec).coerceIn(0f, 1f)
                node.structureStage = tObj.stageNum
                node.structureStageFrac = p
                holdingHammer = p < 0.82f
                frontArmAngleDeg = if (holdingHammer) -92f + sin(totalElapsedSec * 18f) * 28f else -124f
                farArmAngleDeg = -28f
                headPitchTargetDeg = -6f
                expression = if (p >= 0.82f) AceExpression.BIG_GRIN else AceExpression.TINKER_SQUINT
                if (holdingHammer && sin(totalElapsedSec * 18f) > 0.90f) {
                    triggerSpark(aceX + aceFacing * 6f * u, aceY - 16f * u)
                }
                if (p >= 1f) {
                    carriedWoodSticks = max(0, carriedWoodSticks - 1)
                    advanceTask()
                }
            }

            TaskKind.PLACE_LADDER_UP -> {
                val lad = ladders[tObj.linkIdx]
                val fromNode = nodes[tObj.auxNodeIdx]
                if (lad.collapsed || fromNode.collapsed) {
                    advanceTask()
                    return true
                }
                currentRoutePos = tObj.auxNodeIdx
                aceY = fromNode.rect.top
                val arrived = moveAceToward(lad.baseX, speedPx = 46f * d, dt = dt)
                aceFacing = if (lad.topX >= lad.baseX) 1 else -1
                val p = (taskElapsedSec / tObj.durationSec).coerceIn(0f, 1f)
                lad.progress = (p * 1.25f).coerceIn(0.1f, 1f)
                holdingHammer = arrived
                frontArmAngleDeg = -96f + sin(totalElapsedSec * 16f) * 22f
                headPitchTargetDeg = -16f
                expression = AceExpression.PROUD_PILOT
                if (p >= 1f) {
                    carriedWoodSticks = max(0, carriedWoodSticks - 1)
                    advanceTask()
                }
            }

            TaskKind.RESTOCK_DESCEND -> {
                // Step down built route from tObj.targetNodeIdx all the way to floor (-1)
                if (currentRoutePos > 0) {
                    val didMove = stepAlongBuiltPathDown(dt, d, u)
                    if (didMove) {
                        advanceTask()
                    }
                } else if (currentRoutePos == 0) {
                    val lad0 = ladders[0]
                    if (lad0.active && !lad0.collapsed) {
                        val frac = restockHopFrac.coerceIn(0f, 1f)
                        isClimbing = true
                        aceX = lad0.topX + (lad0.baseX - lad0.topX) * frac
                        aceY = lad0.topY + (lad0.baseY - lad0.topY) * frac
                        aceFacing = if (lad0.topX >= lad0.baseX) 1 else -1
                        restockHopFrac += dt * 0.24f
                        if (restockHopFrac >= 1f) {
                            currentRoutePos = -1
                            aceX = lad0.baseX
                            aceY = floorY
                            restockHopFrac = 0f
                            advanceTask()
                        }
                    } else {
                        currentRoutePos = -1
                        aceY = floorY
                        advanceTask()
                    }
                } else {
                    advanceTask()
                }
            }

            TaskKind.RESTOCK_OFFSCREEN -> {
                val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
                val edgeX = if (aceX < w * 0.5f) -56f * u else w + 56f * u
                val exited = moveAceToward(edgeX, speedPx = 84f * d, dt = dt)
                frontArmAngleDeg = -sin(walkCycleRad) * 24f
                expression = AceExpression.CHEERFUL
                if (exited || taskElapsedSec >= 4.2f) {
                    carriedWoodSticks = MAX_STICKS_BUNDLE
                    restockHopPos = -1
                    restockHopFrac = 0f
                    advanceTask()
                }
            }

            TaskKind.RESTOCK_CLIMB_BACK -> {
                val reached = stepAlongBuiltPathUp(targetPos = tObj.targetNodeIdx, dt = dt, d = d, u = u)
                if (reached) {
                    advanceTask()
                }
            }

            TaskKind.UNROLL_ROPE_LADDER -> {
                val topNode = nodes[ropeLadderNodeIdx]
                if (topNode.collapsed) {
                    advanceTask()
                    return true
                }
                currentRoutePos = ropeLadderNodeIdx
                aceY = topNode.rect.top
                moveAceToward(ropeLadderX.coerceIn(topNode.rect.left + 4f * u, topNode.rect.right - 4f * u), speedPx = 42f * d, dt = dt)
                ropeLadderActive = true
                val p = (taskElapsedSec / tObj.durationSec).coerceIn(0f, 1f)
                ropeLadderUnroll = (p * 1.15f).coerceIn(0f, 1f)
                holdingHammer = p < 0.35f
                frontArmAngleDeg = if (holdingHammer) -84f + sin(totalElapsedSec * 16f) * 20f else -56f
                headPitchTargetDeg = 18f
                expression = AceExpression.PROUD_PILOT
                if (p >= 1f) {
                    ropeLadderUnroll = 1f
                    advanceTask()
                }
            }

            TaskKind.DESCEND_ROPE_LADDER -> {
                if (ropeLadderCollapsed || !ropeLadderActive) {
                    aceY = floorY
                    currentRoutePos = -1
                    advanceTask()
                    return true
                }
                val p = (taskElapsedSec / tObj.durationSec).coerceIn(0f, 1f)
                isClimbing = true
                val sway = sin(totalElapsedSec * 2.2f + p * 3.1f) * (3.8f * u * sin(p * Math.PI.toFloat()))
                aceX = ropeLadderX + sway
                aceY = ropeLadderTopY + (ropeLadderBottomY - ropeLadderTopY) * p
                aceFacing = if (ropeLadderX >= nodes[ropeLadderNodeIdx].rect.centerX()) -1 else 1
                headPitchTargetDeg = 8f
                expression = AceExpression.CHEERFUL
                if (p >= 1f) {
                    currentRoutePos = -1
                    aceY = floorY
                    advanceTask()
                }
            }

            TaskKind.ADMIRE_AND_EXIT -> {
                currentRoutePos = -1
                aceY = floorY
                if (taskElapsedSec < 2.8f) {
                    isWalking = false
                    isClimbing = false
                    headPitchTargetDeg = -18f
                    frontArmAngleDeg = -132f + sin(totalElapsedSec * 9f) * 18f
                    expression = AceExpression.BIG_GRIN
                } else {
                    val w = metrics.widthPx.toFloat().coerceAtLeast(320f * d)
                    val goRight = aceX >= w * 0.5f
                    val exitX = if (goRight) w + 72f * u else -72f * u
                    reEntrySide = if (goRight) 1 else -1
                    val exited = moveAceToward(exitX, speedPx = 76f * d, dt = dt)
                    frontArmAngleDeg = -sin(walkCycleRad) * 26f
                    expression = AceExpression.CHEERFUL
                    villageFadeAlpha = (1f - ((taskElapsedSec - 2.8f) / 6.5f)).coerceIn(0f, 1f)
                    if (exited || taskElapsedSec >= tObj.durationSec) {
                        aceHiddenOffscreen = true
                        return false
                    }
                }
            }

            TaskKind.RESUME_WALK_IN,
            TaskKind.RECOVER_FROM_COLLAPSE -> {
                advanceTask()
            }
        }
        return true
    }

    /**
     * Dedicated smooth resume walk-in & re-climb back to resumeTargetRoutePos after returning from an app.
     */
    private fun updateResumeWalkAndClimb(dt: Float, d: Float, u: Float) {
        if (resumeTargetRoutePos < 0 || resumeTargetRoutePos >= nodeCount || nodes[resumeTargetRoutePos].collapsed) {
            resumeSubPhase = 0
            return
        }
        if (resumeSubPhase == 1) {
            val lad0 = ladders[0]
            if (!lad0.active || lad0.collapsed) {
                resumeSubPhase = 0
                aceY = floorY
                return
            }
            val arrived = moveAceToward(lad0.baseX, speedPx = 74f * d, dt = dt)
            frontArmAngleDeg = -sin(walkCycleRad) * 24f
            expression = AceExpression.CHEERFUL
            if (arrived) {
                currentRoutePos = -1
                restockHopFrac = 0f
                resumeSubPhase = 2
            }
        } else {
            val reached = stepAlongBuiltPathUp(targetPos = resumeTargetRoutePos, dt = dt, d = d, u = u)
            if (reached) {
                resumeSubPhase = 0
            }
        }
    }

    private fun stepAlongBuiltPathDown(dt: Float, d: Float, u: Float): Boolean {
        if (currentRoutePos <= 0) return true
        val prevIdx = currentRoutePos - 1
        val brIdx = findBridgeBetween(prevIdx, currentRoutePos)
        if (brIdx >= 0 && !bridges[brIdx].collapsed) {
            val br = bridges[brIdx]
            val startX = nodes[currentRoutePos].rect.centerX()
            val endX = nodes[prevIdx].rect.centerX()
            restockHopFrac += (dt * 72f * d) / max(30f * d, abs(endX - startX))
            val frac = restockHopFrac.coerceIn(0f, 1f)
            aceX = startX + (endX - startX) * frac
            aceY = sampleBridgeWalkY(br, aceX, u)
            aceFacing = if (endX >= startX) 1 else -1
            isWalking = true
            frontArmAngleDeg = -sin(walkCycleRad) * 22f
            expression = AceExpression.CHEERFUL
            if (frac >= 1f) {
                currentRoutePos = prevIdx
                restockHopFrac = 0f
            }
            return false
        }
        val ladIdx = findLadderBetween(prevIdx, currentRoutePos)
        if (ladIdx >= 0 && !ladders[ladIdx].collapsed) {
            val lad = ladders[ladIdx]
            restockHopFrac += dt * 0.34f
            val frac = restockHopFrac.coerceIn(0f, 1f)
            isClimbing = true
            aceX = lad.topX + (lad.baseX - lad.topX) * frac
            aceY = lad.topY + (lad.baseY - lad.topY) * frac
            aceFacing = if (lad.topX >= lad.baseX) 1 else -1
            if (frac >= 1f) {
                currentRoutePos = prevIdx
                aceX = nodes[prevIdx].rect.centerX()
                aceY = nodes[prevIdx].rect.top
                restockHopFrac = 0f
            }
            return false
        }
        currentRoutePos = prevIdx
        aceX = nodes[prevIdx].rect.centerX()
        aceY = nodes[prevIdx].rect.top
        restockHopFrac = 0f
        return false
    }

    private fun stepAlongBuiltPathUp(targetPos: Int, dt: Float, d: Float, u: Float): Boolean {
        if (currentRoutePos >= targetPos) return true
        if (currentRoutePos < 0) {
            val lad0 = ladders[0]
            if (!lad0.active || lad0.collapsed) {
                currentRoutePos = targetPos
                return true
            }
            val arrivedFoot = if (restockHopFrac <= 0f) moveAceToward(lad0.baseX, speedPx = 76f * d, dt = dt) else true
            if (!arrivedFoot) {
                frontArmAngleDeg = -sin(walkCycleRad) * 24f
                expression = AceExpression.CHEERFUL
                return false
            }
            restockHopFrac += dt * 0.25f
            val frac = restockHopFrac.coerceIn(0f, 1f)
            isClimbing = true
            aceX = lad0.baseX + (lad0.topX - lad0.baseX) * frac
            aceY = lad0.baseY + (lad0.topY - lad0.baseY) * frac
            aceFacing = if (lad0.topX >= lad0.baseX) 1 else -1
            if (frac >= 1f) {
                currentRoutePos = 0
                aceX = nodes[0].rect.centerX()
                aceY = nodes[0].rect.top
                restockHopFrac = 0f
            }
            return false
        }

        val nextIdx = currentRoutePos + 1
        val brIdx = findBridgeBetween(currentRoutePos, nextIdx)
        if (brIdx >= 0 && !bridges[brIdx].collapsed) {
            val br = bridges[brIdx]
            val startX = nodes[currentRoutePos].rect.centerX()
            val endX = nodes[nextIdx].rect.centerX()
            restockHopFrac += (dt * 72f * d) / max(30f * d, abs(endX - startX))
            val frac = restockHopFrac.coerceIn(0f, 1f)
            aceX = startX + (endX - startX) * frac
            aceY = sampleBridgeWalkY(br, aceX, u)
            aceFacing = if (endX >= startX) 1 else -1
            isWalking = true
            frontArmAngleDeg = -sin(walkCycleRad) * 22f
            expression = AceExpression.CHEERFUL
            if (frac >= 1f) {
                currentRoutePos = nextIdx
                aceX = nodes[nextIdx].rect.centerX()
                aceY = nodes[nextIdx].rect.top
                restockHopFrac = 0f
            }
            return false
        }

        val ladIdx = findLadderBetween(currentRoutePos, nextIdx)
        if (ladIdx >= 0 && !ladders[ladIdx].collapsed) {
            val lad = ladders[ladIdx]
            restockHopFrac += dt * 0.34f
            val frac = restockHopFrac.coerceIn(0f, 1f)
            isClimbing = true
            aceX = lad.baseX + (lad.topX - lad.baseX) * frac
            aceY = lad.baseY + (lad.topY - lad.baseY) * frac
            aceFacing = if (lad.topX >= lad.baseX) 1 else -1
            if (frac >= 1f) {
                currentRoutePos = nextIdx
                aceX = nodes[nextIdx].rect.centerX()
                aceY = nodes[nextIdx].rect.top
                restockHopFrac = 0f
            }
            return false
        }

        currentRoutePos = nextIdx
        aceX = nodes[nextIdx].rect.centerX()
        aceY = nodes[nextIdx].rect.top
        restockHopFrac = 0f
        return false
    }

    private fun advanceTask() {
        currentTaskIdx++
        taskElapsedSec = 0f
        restockHopFrac = 0f
    }

    // ---------------------------------------------------------------------------------------------
    // 3. LIVE SWIPE DETECTION, FALLING & CRUMBLING PHYSICS
    // ---------------------------------------------------------------------------------------------

    private fun checkLiveIconIntegrity(dt: Float, metrics: ScreenMetrics, d: Float, u: Float) {
        val liveLedges = CompanionRuntimeBus.detectedLedges.value
        if (liveLedges.isEmpty()) {
            emptyHomeGraceSec += dt
            if (emptyHomeGraceSec < 0.48f) return
        } else {
            emptyHomeGraceSec = 0f
        }

        val matchTolPx = 30f * d
        var aceSupportCollapsed = false

        for (i in 0 until nodeCount) {
            val n = nodes[i]
            if (!n.active || n.collapsed || n.isVirtual) continue
            // Only track nodes whose icons have actually started receiving treehouse builds or attached links
            val hasWork = n.deckProgress > 0.02f || n.structureStage > 0 || hasActiveAttachedLink(i)
            if (!hasWork) continue

            val matched = liveLedges.any { ledge ->
                abs(ledge.bounds.centerX() - n.rect.centerX()) <= matchTolPx &&
                    abs(ledge.bounds.top - n.rect.top) <= matchTolPx &&
                    (n.label.isEmpty() || ledge.label.isEmpty() || n.label.equals(ledge.label, ignoreCase = true))
            }

            if (matched) {
                n.missingSec = 0f
            } else {
                n.missingSec += dt
                if (n.missingSec >= 0.25f) {
                    collapseNode(i, d, u)
                    if (currentRoutePos == i || isAceOnAttachedLink(i)) {
                        aceSupportCollapsed = true
                    }
                }
            }
        }

        if (aceSupportCollapsed && aceY < floorY - 6f * u) {
            aceIsFalling = true
            aceFallVy = 0f
            pendingReplanAfterFall = true
            collapseRecoveryTimerSec = 0f
            resumeSubPhase = 0
        }
        val _unused = metrics
    }

    private fun hasActiveAttachedLink(nodeIdx: Int): Boolean {
        for (i in 0 until ladderCount) {
            val l = ladders[i]
            if (l.active && !l.collapsed && l.progress > 0.04f && (l.fromNodeIdx == nodeIdx || l.toNodeIdx == nodeIdx)) {
                return true
            }
        }
        for (i in 0 until bridgeCount) {
            val b = bridges[i]
            if (b.active && !b.collapsed && b.progress > 0.04f && (b.fromNodeIdx == nodeIdx || b.toNodeIdx == nodeIdx)) {
                return true
            }
        }
        return false
    }

    private fun isAceOnAttachedLink(nodeIdx: Int): Boolean {
        if (currentTaskIdx < taskCount) {
            val t = tasks[currentTaskIdx]
            if (t.targetNodeIdx == nodeIdx || t.auxNodeIdx == nodeIdx) return true
        }
        return false
    }

    private fun collapseNode(nodeIdx: Int, d: Float, u: Float) {
        val n = nodes[nodeIdx]
        if (n.collapsed) return
        n.collapsed = true

        val cx = n.rect.centerX()
        val topY = n.rect.top

        // Spawn deck planks
        if (n.deckProgress > 0.05f) {
            for (k in 0 until 5) {
                spawnDebrisPiece(cx + (k - 2) * 8f * u, topY - 2f * u, kind = 0, d = d, u = u)
            }
        }
        // Spawn building debris if a hut/cabin/shack was started
        if (n.structureStage > 0) {
            for (k in 0 until 8) {
                val pKind = if (k < 4) 2 else 1
                spawnDebrisPiece(cx + (Random.nextFloat() - 0.5f) * 26f * u, topY - (8f + Random.nextFloat() * 18f) * u, kind = pKind, d = d, u = u)
            }
        }
        // Collapse any bridges attached to this node
        for (i in 0 until bridgeCount) {
            val b = bridges[i]
            if (b.active && !b.collapsed && (b.fromNodeIdx == nodeIdx || b.toNodeIdx == nodeIdx)) {
                b.collapsed = true
                if (b.progress > 0.05f) {
                    for (s in 0..5) {
                        val frac = s / 5f
                        val bx = b.leftX + (b.rightX - b.leftX) * frac
                        val by = b.leftY + (b.rightY - b.leftY) * frac + 6f * u
                        spawnDebrisPiece(bx, by, kind = if (s % 3 == 0) 3 else 0, d = d, u = u)
                    }
                }
            }
        }
        // Collapse any ladders attached to this node
        for (i in 0 until ladderCount) {
            val l = ladders[i]
            if (l.active && !l.collapsed && (l.fromNodeIdx == nodeIdx || l.toNodeIdx == nodeIdx)) {
                l.collapsed = true
                if (l.progress > 0.05f) {
                    for (s in 0..3) {
                        val frac = s / 3f
                        val lx = l.baseX + (l.topX - l.baseX) * frac
                        val ly = l.baseY + (l.topY - l.baseY) * frac
                        spawnDebrisPiece(lx, ly, kind = 0, d = d, u = u)
                    }
                }
            }
        }
        // Collapse escape rope ladder if on this node
        if (ropeLadderActive && ropeLadderNodeIdx == nodeIdx && !ropeLadderCollapsed) {
            ropeLadderCollapsed = true
            for (s in 0..4) {
                val frac = s / 4f
                spawnDebrisPiece(ropeLadderX, ropeLadderTopY + (ropeLadderBottomY - ropeLadderTopY) * frac, kind = 3, d = d, u = u)
            }
        }
    }

    private fun spawnDebrisPiece(x: Float, y: Float, kind: Int, d: Float, u: Float) {
        val idx = nextDebIdx
        nextDebIdx = (nextDebIdx + 1) % MAX_DEBRIS
        debActive[idx] = true
        debX[idx] = x
        debY[idx] = y
        debVx[idx] = (Random.nextFloat() - 0.5f) * 78f * d
        debVy[idx] = (-40f - Random.nextFloat() * 85f) * d
        debRot[idx] = (Random.nextFloat() - 0.5f) * 50f
        debSpin[idx] = (Random.nextFloat() - 0.5f) * 320f
        debKind[idx] = kind
        debW[idx] = (5.5f + Random.nextFloat() * 5.0f) * u
        debH[idx] = (2.1f + Random.nextFloat() * 2.4f) * u
        debRestSec[idx] = 0f
        debBounced[idx] = false
    }

    private fun spawnFloorCrumbleDust(x: Float, y: Float, d: Float) {
        for (k in 0..2) {
            val idx = nextDustIdx
            nextDustIdx = (nextDustIdx + 1) % MAX_DUST
            dustActive[idx] = true
            dustX[idx] = x + (k - 1) * 3f * d
            dustY[idx] = y - 1.5f * d
            dustVx[idx] = (k - 1) * 26f * d + (Random.nextFloat() - 0.5f) * 14f * d
            dustVy[idx] = (-18f - Random.nextFloat() * 26f) * d
            dustAge[idx] = 0f
        }
    }

    private fun updateDebrisAndDust(dt: Float, d: Float, u: Float) {
        val grav = 920f * d
        val floorStopY = floorY - 2.0f * u
        for (i in 0 until MAX_DEBRIS) {
            if (!debActive[i]) continue
            if (debRestSec[i] > 0f) {
                debRestSec[i] += dt
                if (debRestSec[i] >= 2.8f) {
                    debActive[i] = false
                }
                continue
            }
            debVy[i] += grav * dt
            debX[i] += debVx[i] * dt
            debY[i] += debVy[i] * dt
            debRot[i] = (debRot[i] + debSpin[i] * dt) % 360f

            if (debY[i] >= floorStopY && debVy[i] > 0f) {
                debY[i] = floorStopY
                if (!debBounced[i] && debVy[i] > 140f * d) {
                    debBounced[i] = true
                    debVy[i] = -debVy[i] * 0.28f
                    debVx[i] *= 0.45f
                    debSpin[i] *= 0.4f
                    spawnFloorCrumbleDust(debX[i], floorY, d)
                } else {
                    debVy[i] = 0f
                    debVx[i] = 0f
                    debSpin[i] = 0f
                    debRestSec[i] = 0.01f
                    spawnFloorCrumbleDust(debX[i], floorY, d)
                }
            }
        }

        for (i in 0 until MAX_DUST) {
            if (!dustActive[i]) continue
            dustAge[i] += dt
            if (dustAge[i] >= 0.72f) {
                dustActive[i] = false
            } else {
                dustX[i] += dustVx[i] * dt
                dustY[i] += dustVy[i] * dt
                dustVy[i] += 36f * d * dt
            }
        }
    }

    private fun updateAceCollapseFall(dt: Float, metrics: ScreenMetrics, d: Float, u: Float) {
        aceFallVy = (aceFallVy + 880f * d * dt).coerceAtMost(660f * d)
        aceY += aceFallVy * dt
        expression = AceExpression.TURBULENCE_WHOA
        frontArmAngleDeg = -126f
        farArmAngleDeg = -114f
        if (aceY >= floorY) {
            aceY = floorY
            aceIsFalling = false
            aceFallVy = 0f
            currentRoutePos = -1
            spawnFloorCrumbleDust(aceX, floorY, d)
        }
        val _u = metrics
        val _uu = u
    }

    private fun replanAfterSwipe(
        metrics: ScreenMetrics,
        liveLedges: List<PlatformLedge>,
        d: Float,
        u: Float
    ) {
        // Clear old collapsed route and build fresh treehouse plan on the new icons!
        for (i in 0 until MAX_NODES) nodes[i].reset()
        for (i in 0 until MAX_LADDERS) ladders[i].reset()
        for (i in 0 until MAX_BRIDGES) bridges[i].reset()
        ropeLadderActive = false
        ropeLadderCollapsed = false

        planTreehouseNetwork(metrics, liveLedges, d, u)
        buildChoreographedTasks(d)
        carriedWoodSticks = MAX_STICKS_BUNDLE
        currentRoutePos = -1
        currentTaskIdx = 0
        taskElapsedSec = 0f
    }

    // ---------------------------------------------------------------------------------------------
    // 4. HIGH-QUALITY STORYBOOK DRAWING HELPERS (ZERO ALLOCATIONS)
    // ---------------------------------------------------------------------------------------------

    private fun drawTreeLadder(canvas: Canvas, lad: TreeLadder, u: Float) {
        val mat = rig.materials
        val p = lad.progress.coerceIn(0f, 1f)
        val curTopX = lad.baseX + (lad.topX - lad.baseX) * p
        val curTopY = lad.baseY + (lad.topY - lad.baseY) * p

        val dx = curTopX - lad.baseX
        val dy = curTopY - lad.baseY
        val len = max(12f * u, hypot(dx.toDouble(), dy.toDouble()).toFloat())
        val railOffset = 4.9f * u
        val railHalfW = 1.65f * u

        val lbX = lad.baseX - railOffset
        val rbX = lad.baseX + railOffset
        val ltX = curTopX - railOffset
        val rtX = curTopX + railOffset

        mat.drawSoftShadow(canvas, lad.baseX, lad.baseY + 0.4f * u, 9.5f * u, 2.2f * u, 0.85f)

        val rungSpacing = (10.5f * u).coerceAtLeast(7f)
        val rungCount = max(2, (len / rungSpacing).toInt())
        val rungInkW = (4.0f * u).coerceAtLeast(2.8f)
        val rungFillW = (2.2f * u).coerceAtLeast(1.6f)

        for (i in 1 until rungCount) {
            val t = i.toFloat() / rungCount.toFloat()
            val rxL = lbX + (ltX - lbX) * t
            val rxR = rbX + (rtX - rbX) * t
            val ry = lad.baseY + dy * t
            localInkOuter.strokeWidth = rungInkW
            canvas.drawLine(rxL, ry, rxR, ry, localInkOuter)
            ladderFillPaint.strokeWidth = rungFillW
            canvas.drawLine(rxL, ry, rxR, ry, ladderFillPaint)
        }

        localInkOuter.strokeWidth = (1.52f * u).coerceAtLeast(1.35f)
        drawSingleWoodRail(canvas, lbX, lad.baseY, ltX, curTopY - 2.6f * u, railHalfW, u)
        drawSingleWoodRail(canvas, rbX, lad.baseY, rtX, curTopY - 2.6f * u, railHalfW, u)
    }

    private fun drawSingleWoodRail(
        canvas: Canvas,
        bx: Float,
        by: Float,
        tx: Float,
        ty: Float,
        halfW: Float,
        u: Float
    ) {
        val mat = rig.materials
        ladderRailPath.reset()
        ladderRailPath.moveTo(bx - halfW, by)
        ladderRailPath.lineTo(tx - halfW, ty)
        ladderRailPath.quadTo(tx, ty - 1.5f * u, tx + halfW, ty)
        ladderRailPath.lineTo(bx + halfW, by)
        ladderRailPath.close()
        mat.configureLinear(mat.oakWoodPaint, tx - halfW, ty, bx + halfW, by)
        canvas.drawPath(ladderRailPath, mat.oakWoodPaint)
        canvas.drawPath(ladderRailPath, localInkOuter)
    }

    private fun drawRopeSuspensionBridge(canvas: Canvas, br: TreeBridge, u: Float) {
        val p = br.progress.coerceIn(0f, 1f)
        val spanX = br.rightX - br.leftX
        val spanY = br.rightY - br.leftY
        val postH = 12.5f * u

        // Anchor timber posts on left & right icons
        drawBridgePost(canvas, br.leftX, br.leftY, postH, u)
        if (p > 0.16f) {
            drawBridgePost(canvas, br.rightX, br.rightY, postH, u)
        }

        val cableReach = ((p - 0.10f) / 0.20f).coerceIn(0f, 1f)
        if (cableReach <= 0.02f) return

        val sagMax = (6.8f + sin(totalElapsedSec * 1.9f + br.leftX * 0.01f) * 0.8f) * u
        val startX = if (br.fromLeftToRight) br.leftX else br.rightX
        val endX = if (br.fromLeftToRight) br.rightX else br.leftX
        val startY = if (br.fromLeftToRight) br.leftY else br.rightY
        val endY = if (br.fromLeftToRight) br.rightY else br.leftY
        val curEndX = startX + (endX - startX) * cableReach
        val curEndY = startY + (endY - startY) * cableReach

        // Lower supporting hemp deck cables + upper handrail cables
        ropePath.reset()
        ropePath.moveTo(startX, startY - 1.2f * u)
        ropePath.quadTo((startX + curEndX) * 0.5f, (startY + curEndY) * 0.5f + sagMax * 1.35f, curEndX, curEndY - 1.2f * u)
        canvas.drawPath(ropePath, hempRopeShadowPaint)
        canvas.drawPath(ropePath, hempRopePaint)

        val railFrac = ((p - 0.18f) / 0.25f).coerceIn(0f, 1f)
        if (railFrac > 0.02f) {
            ropePath.reset()
            ropePath.moveTo(startX, startY - postH + 1.5f * u)
            ropePath.quadTo(
                (startX + curEndX) * 0.5f,
                (startY + curEndY) * 0.5f - postH + 1.5f * u + sagMax * 1.15f,
                curEndX,
                curEndY - postH + 1.5f * u
            )
            canvas.drawPath(ropePath, hempRopeShadowPaint)
            canvas.drawPath(ropePath, hempRopePaint)
        }

        // Progressive nailed wooden bridge planks across catenary span
        val plankBuild = ((p - 0.26f) / 0.60f).coerceIn(0f, 1f)
        if (plankBuild > 0.02f) {
            val totalPlanks = max(4, (abs(spanX) / (6.8f * u)).toInt())
            val drawnPlanks = max(1, (totalPlanks * plankBuild).toInt())
            for (k in 0 until drawnPlanks) {
                val fracRaw = (k + 0.5f) / totalPlanks.toFloat()
                val frac = if (br.fromLeftToRight) fracRaw else 1f - fracRaw
                val px = br.leftX + spanX * frac
                val py = br.leftY + spanY * frac + 4f * frac * (1f - frac) * sagMax * 0.72f

                // Vertical rope hanger up to handrail cable
                if (p > 0.78f && k % 2 == 0) {
                    val handY = py - postH + 2.2f * u + 4f * frac * (1f - frac) * sagMax * 0.18f
                    canvas.drawLine(px, py - 1.2f * u, px, handY, hempRopePaint)
                }

                canvas.drawRoundRect(px - 2.9f * u, py - 2.3f * u, px + 2.9f * u, py + 0.5f * u, 0.9f * u, 0.9f * u, oakPlankPaint)
                canvas.drawRoundRect(px - 2.9f * u, py - 2.3f * u, px + 2.9f * u, py + 0.5f * u, 0.9f * u, 0.9f * u, localInkDetail)
            }
        }

        // Tiny festive triangular pennants fluttering under completed bridge
        if (p >= 0.92f) {
            val flagCount = 4
            for (f in 0 until flagCount) {
                val frac = (f + 1f) / (flagCount + 1f)
                val fx = br.leftX + spanX * frac
                val fy = br.leftY + spanY * frac + 4f * frac * (1f - frac) * sagMax * 0.72f + 0.8f * u
                val flutter = sin(totalElapsedSec * 4.5f + f * 1.4f) * 1.2f * u
                pennantPath.reset()
                pennantPath.moveTo(fx - 1.8f * u, fy)
                pennantPath.lineTo(fx + 1.8f * u, fy)
                pennantPath.lineTo(fx + flutter, fy + 4.2f * u)
                pennantPath.close()
                val fPaint = when (f % 3) {
                    0 -> flagRedPaint
                    1 -> flagGoldPaint
                    else -> flagTealPaint
                }
                canvas.drawPath(pennantPath, fPaint)
                canvas.drawPath(pennantPath, localInkDetail)
            }
        }
    }

    private fun drawBridgePost(canvas: Canvas, x: Float, y: Float, postH: Float, u: Float) {
        canvas.drawRoundRect(x - 1.9f * u, y - postH, x + 1.9f * u, y + 0.5f * u, 1.0f * u, 1.0f * u, logBeamPaint)
        canvas.drawRoundRect(x - 1.9f * u, y - postH, x + 1.9f * u, y + 0.5f * u, 1.0f * u, 1.0f * u, localInkOuter)
    }

    private fun drawIconTreeDeck(canvas: Canvas, node: TreeNode, u: Float) {
        val p = node.deckProgress.coerceIn(0f, 1f)
        val r = node.rect
        val halfSpan = (r.width() * 0.56f).coerceAtLeast(18f * u) * p
        val cx = r.centerX()
        val deckTopY = r.top - 3.6f * u
        val deckBotY = r.top + 0.6f * u

        // Under-deck angled wood corbel brackets
        canvas.drawLine(cx - halfSpan * 0.72f, deckBotY, cx - halfSpan * 0.40f, r.top + 5.5f * u, localInkOuter)
        canvas.drawLine(cx + halfSpan * 0.72f, deckBotY, cx + halfSpan * 0.40f, r.top + 5.5f * u, localInkOuter)

        // Treehouse plank platform
        canvas.drawRoundRect(cx - halfSpan, deckTopY, cx + halfSpan, deckBotY, 1.4f * u, 1.4f * u, oakPlankPaint)
        canvas.drawRoundRect(cx - halfSpan, deckTopY, cx + halfSpan, deckBotY, 1.4f * u, 1.4f * u, localInkOuter)

        // End railing posts & safety top rail on deck-only balconies
        if (p > 0.55f && node.structureKind == StructureKind.DECK_ONLY) {
            val railH = 9.0f * u * ((p - 0.55f) / 0.45f).coerceIn(0f, 1f)
            canvas.drawRoundRect(cx - halfSpan + 1.5f * u, deckTopY - railH, cx - halfSpan + 4.0f * u, deckTopY, 0.9f * u, 0.9f * u, logBeamPaint)
            canvas.drawRoundRect(cx + halfSpan - 4.0f * u, deckTopY - railH, cx + halfSpan - 1.5f * u, deckTopY, 0.9f * u, 0.9f * u, logBeamPaint)
            canvas.drawLine(cx - halfSpan + 2.5f * u, deckTopY - railH + 1.2f * u, cx + halfSpan - 2.5f * u, deckTopY - railH + 1.2f * u, localInkOuter)
        }
    }

    private fun drawIconBuilding(canvas: Canvas, node: TreeNode, u: Float) {
        val stage = node.structureStage
        if (stage <= 0) return
        val cx = node.rect.centerX()
        val baseY = node.rect.top - 3.6f * u
        val mat = rig.materials

        when (node.structureKind) {
            StructureKind.COZY_CABIN -> {
                val hw = 16.5f * u
                val wallH = 19.5f * u
                // Stage 1: Floor beams + corner posts
                canvas.drawRoundRect(cx - hw, baseY - wallH * min(1f, if (stage == 1) node.structureStageFrac else 1f), cx - hw + 2.6f * u, baseY, 1.0f * u, 1.0f * u, logBeamPaint)
                canvas.drawRoundRect(cx + hw - 2.6f * u, baseY - wallH * min(1f, if (stage == 1) node.structureStageFrac else 1f), cx + hw, baseY, 1.0f * u, 1.0f * u, logBeamPaint)

                if (stage >= 2) {
                    val wReveal = if (stage == 2) node.structureStageFrac else 1f
                    val curTop = baseY - wallH * wReveal
                    canvas.drawRoundRect(cx - hw + 1.2f * u, curTop, cx + hw - 1.2f * u, baseY, 1.5f * u, 1.5f * u, wallPinePaint)
                    canvas.drawRoundRect(cx - hw + 1.2f * u, curTop, cx + hw - 1.2f * u, baseY, 1.5f * u, 1.5f * u, localInkOuter)
                    if (wReveal > 0.65f) {
                        // Arched wood door & glowing amber square window
                        canvas.drawRoundRect(cx - 9.5f * u, baseY - 12.2f * u, cx - 2.2f * u, baseY, 2.2f * u, 2.2f * u, doorWoodPaint)
                        canvas.drawRoundRect(cx - 9.5f * u, baseY - 12.2f * u, cx - 2.2f * u, baseY, 2.2f * u, 2.2f * u, localInkDetail)
                        canvas.drawRoundRect(cx + 2.0f * u, baseY - 13.8f * u, cx + 11.2f * u, baseY - 5.6f * u, 1.2f * u, 1.2f * u, windowGlowPaint)
                        canvas.drawRoundRect(cx + 2.0f * u, baseY - 13.8f * u, cx + 11.2f * u, baseY - 5.6f * u, 1.2f * u, 1.2f * u, localInkDetail)
                        canvas.drawLine(cx + 6.6f * u, baseY - 13.8f * u, cx + 6.6f * u, baseY - 5.6f * u, localInkDetail)
                        canvas.drawLine(cx + 2.0f * u, baseY - 9.7f * u, cx + 11.2f * u, baseY - 9.7f * u, localInkDetail)
                    }
                }
                if (stage >= 3) {
                    val rScale = if (stage == 3) node.structureStageFrac else 1f
                    val roofTopY = baseY - wallH - 12.8f * u * rScale
                    roofPath.reset()
                    roofPath.moveTo(cx - hw - 4.2f * u, baseY - wallH + 1.2f * u)
                    roofPath.lineTo(cx, roofTopY)
                    roofPath.lineTo(cx + hw + 4.2f * u, baseY - wallH + 1.2f * u)
                    roofPath.close()
                    canvas.drawPath(roofPath, shingleRedPaint)
                    canvas.drawPath(roofPath, localInkOuter)
                }
                if (stage >= 4) {
                    val chScale = if (stage == 4) node.structureStageFrac else 1f
                    val chX = cx + 8.5f * u
                    val chTopY = baseY - wallH - 13.8f * u * chScale
                    canvas.drawRoundRect(chX - 2.4f * u, chTopY, chX + 2.4f * u, baseY - wallH - 4.5f * u, 0.8f * u, 0.8f * u, chimneyBrickPaint)
                    canvas.drawRoundRect(chX - 2.4f * u, chTopY, chX + 2.4f * u, baseY - wallH - 4.5f * u, 0.8f * u, 0.8f * u, localInkDetail)
                    if (chScale > 0.7f) {
                        for (s in 0..1) {
                            val cyc = (totalElapsedSec * 0.6f + s * 0.5f) % 1f
                            val sx = chX + sin(totalElapsedSec * 2.2f + s * 2f) * 2.5f * u
                            val sy = chTopY - 3f * u - cyc * 14f * u
                            mat.drawRadialGlow(canvas, sx, sy, 4.2f * u, 3.6f * u, mat.softSmokeTrailPaint, ((1f - cyc) * 155f).toInt())
                        }
                    }
                }
            }

            StructureKind.LOOKOUT_TOWER -> {
                val hw = 13.5f * u
                val stiltH = 14.5f * u
                // Raised stilt platform + cross braces
                val raise = min(1f, if (stage == 1) node.structureStageFrac else 1f)
                val deckY = baseY - stiltH * raise
                canvas.drawLine(cx - hw * 0.75f, baseY, cx - hw * 0.75f, deckY, localInkOuter)
                canvas.drawLine(cx + hw * 0.75f, baseY, cx + hw * 0.75f, deckY, localInkOuter)
                canvas.drawLine(cx - hw * 0.75f, baseY, cx + hw * 0.75f, deckY, localInkDetail)
                canvas.drawLine(cx + hw * 0.75f, baseY, cx - hw * 0.75f, deckY, localInkDetail)
                canvas.drawRoundRect(cx - hw, deckY - 2.8f * u, cx + hw, deckY + 0.6f * u, 1.2f * u, 1.2f * u, oakPlankPaint)
                canvas.drawRoundRect(cx - hw, deckY - 2.8f * u, cx + hw, deckY + 0.6f * u, 1.2f * u, 1.2f * u, localInkOuter)

                if (stage >= 2) {
                    val pH = 14.5f * u * (if (stage == 2) node.structureStageFrac else 1f)
                    canvas.drawRoundRect(cx - hw + 1.5f * u, deckY - 2.8f * u - pH, cx - hw + 3.8f * u, deckY - 2.8f * u, 0.8f * u, 0.8f * u, logBeamPaint)
                    canvas.drawRoundRect(cx + hw - 3.8f * u, deckY - 2.8f * u - pH, cx + hw - 1.5f * u, deckY - 2.8f * u, 0.8f * u, 0.8f * u, logBeamPaint)
                    canvas.drawRoundRect(cx - hw + 1.5f * u, deckY - 8.5f * u, cx + hw - 1.5f * u, deckY - 6.0f * u, 0.8f * u, 0.8f * u, oakPlankDarkPaint)
                    canvas.drawRoundRect(cx - hw + 1.5f * u, deckY - 8.5f * u, cx + hw - 1.5f * u, deckY - 6.0f * u, 0.8f * u, 0.8f * u, localInkDetail)
                }
                if (stage >= 3) {
                    val rScale = if (stage == 3) node.structureStageFrac else 1f
                    val roofTop = deckY - 17.5f * u - 9.5f * u * rScale
                    roofPath.reset()
                    roofPath.moveTo(cx - hw - 3.2f * u, deckY - 17.2f * u)
                    roofPath.lineTo(cx, roofTop)
                    roofPath.lineTo(cx + hw + 3.2f * u, deckY - 17.2f * u)
                    roofPath.close()
                    canvas.drawPath(roofPath, shingleCedarPaint)
                    canvas.drawPath(roofPath, localInkOuter)

                    // Fluttering red aviator pennant on mast
                    if (rScale > 0.6f) {
                        val mastTop = roofTop - 7.5f * u
                        canvas.drawLine(cx, roofTop, cx, mastTop, localInkOuter)
                        val wave = sin(totalElapsedSec * 6.5f) * 1.4f * u
                        pennantPath.reset()
                        pennantPath.moveTo(cx, mastTop)
                        pennantPath.lineTo(cx + 8.5f * u, mastTop + 2.1f * u + wave)
                        pennantPath.lineTo(cx, mastTop + 4.2f * u)
                        pennantPath.close()
                        canvas.drawPath(pennantPath, flagRedPaint)
                        canvas.drawPath(pennantPath, localInkDetail)
                    }
                }
            }

            StructureKind.WORKSHOP_HUT -> {
                val hw = 15.5f * u
                val wallH = 18.0f * u
                val wFrac = if (stage == 1) node.structureStageFrac else 1f
                canvas.drawRoundRect(cx - hw, baseY - wallH * wFrac, cx + hw, baseY, 1.5f * u, 1.5f * u, wallPinePaint)
                canvas.drawRoundRect(cx - hw, baseY - wallH * wFrac, cx + hw, baseY, 1.5f * u, 1.5f * u, localInkOuter)

                if (stage >= 2) {
                    canvas.drawRoundRect(cx - 10.5f * u, baseY - 11.8f * u, cx - 3.0f * u, baseY, 1.2f * u, 1.2f * u, doorWoodPaint)
                    canvas.drawRoundRect(cx - 10.5f * u, baseY - 11.8f * u, cx - 3.0f * u, baseY, 1.2f * u, 1.2f * u, localInkDetail)
                    canvas.drawRoundRect(cx + 2.2f * u, baseY - 13.0f * u, cx + 10.5f * u, baseY - 5.2f * u, 1.0f * u, 1.0f * u, windowGlowPaint)
                    canvas.drawRoundRect(cx + 2.2f * u, baseY - 13.0f * u, cx + 10.5f * u, baseY - 5.2f * u, 1.0f * u, 1.0f * u, localInkDetail)
                }
                if (stage >= 3) {
                    val rS = if (stage == 3) node.structureStageFrac else 1f
                    roofPath.reset()
                    roofPath.moveTo(cx - hw - 3.5f * u, baseY - wallH + 1.0f * u)
                    roofPath.lineTo(cx, baseY - wallH - 10.8f * u * rS)
                    roofPath.lineTo(cx + hw + 3.5f * u, baseY - wallH + 1.0f * u)
                    roofPath.close()
                    canvas.drawPath(roofPath, shingleCedarPaint)
                    canvas.drawPath(roofPath, localInkOuter)
                }
                if (stage >= 4) {
                    val lx = cx + hw + 1.5f * u
                    val ly = baseY - wallH + 4.8f * u
                    mat.drawRadialGlow(canvas, lx, ly, 10.5f * u, 10.5f * u, mat.lampGlowPaint, 165)
                    canvas.drawCircle(lx, ly, 2.0f * u, windowGlowPaint)
                    canvas.drawCircle(lx, ly, 2.0f * u, localInkDetail)
                }
            }

            StructureKind.RUSTIC_SHACK -> {
                val hw = 14.2f * u
                val wallH = 16.5f * u
                val s1 = if (stage == 1) node.structureStageFrac else 1f
                canvas.drawRoundRect(cx - hw, baseY - wallH * s1, cx + hw, baseY, 1.2f * u, 1.2f * u, oakPlankDarkPaint)
                canvas.drawRoundRect(cx - hw, baseY - wallH * s1, cx + hw, baseY, 1.2f * u, 1.2f * u, localInkOuter)
                if (stage >= 2) {
                    // Plank door + warm shuttered window
                    canvas.drawRoundRect(cx - 8.5f * u, baseY - 11.2f * u, cx - 2.0f * u, baseY, 1.0f * u, 1.0f * u, doorWoodPaint)
                    canvas.drawRoundRect(cx - 8.5f * u, baseY - 11.2f * u, cx - 2.0f * u, baseY, 1.0f * u, 1.0f * u, localInkDetail)
                    canvas.drawRoundRect(cx + 2.5f * u, baseY - 11.5f * u, cx + 9.2f * u, baseY - 5.2f * u, 0.9f * u, 0.9f * u, windowGlowPaint)
                    canvas.drawRoundRect(cx + 2.5f * u, baseY - 11.5f * u, cx + 9.2f * u, baseY - 5.2f * u, 0.9f * u, 0.9f * u, localInkDetail)
                }
                if (stage >= 3) {
                    // Rustic slanted shed roof + warm hanging lantern
                    val rS = if (stage == 3) node.structureStageFrac else 1f
                    roofPath.reset()
                    roofPath.moveTo(cx - hw - 3.5f * u, baseY - wallH - 3.5f * u * rS)
                    roofPath.lineTo(cx + hw + 4.0f * u, baseY - wallH + 1.8f * u)
                    roofPath.lineTo(cx + hw + 4.0f * u, baseY - wallH + 4.2f * u)
                    roofPath.lineTo(cx - hw - 3.5f * u, baseY - wallH - 1.0f * u * rS)
                    roofPath.close()
                    canvas.drawPath(roofPath, shingleRedPaint)
                    canvas.drawPath(roofPath, localInkOuter)

                    if (rS > 0.65f) {
                        val lx = cx - hw - 1.0f * u
                        val ly = baseY - wallH + 3.2f * u
                        mat.drawRadialGlow(canvas, lx, ly, 11.0f * u, 11.0f * u, mat.lampGlowPaint, 175)
                        canvas.drawCircle(lx, ly, 2.0f * u, windowGlowPaint)
                        canvas.drawCircle(lx, ly, 2.0f * u, localInkDetail)
                    }
                }
            }

            StructureKind.DECK_ONLY -> Unit
        }
    }

    private fun drawFullHeightRopeLadder(canvas: Canvas, u: Float) {
        val unroll = ropeLadderUnroll.coerceIn(0f, 1f)
        val curBottomY = ropeLadderTopY + (ropeLadderBottomY - ropeLadderTopY) * unroll
        val totalLen = max(10f * u, curBottomY - ropeLadderTopY)
        val halfGap = 4.2f * u
        val rungStep = (11.5f * u).coerceAtLeast(8f)
        val rungCount = max(2, (totalLen / rungStep).toInt())

        // Wooden mooring anchor post on top icon edge
        canvas.drawRoundRect(ropeLadderX - 2.2f * u, ropeLadderTopY - 8.5f * u, ropeLadderX + 2.2f * u, ropeLadderTopY + 1.0f * u, 1.0f * u, 1.0f * u, logBeamPaint)
        canvas.drawRoundRect(ropeLadderX - 2.2f * u, ropeLadderTopY - 8.5f * u, ropeLadderX + 2.2f * u, ropeLadderTopY + 1.0f * u, 1.0f * u, 1.0f * u, localInkOuter)

        // Left & right swaying vertical hemp ropes
        for (side in intArrayOf(-1, 1)) {
            ropePath.reset()
            for (s in 0..10) {
                val frac = s / 10f
                val sway = sin(totalElapsedSec * 2.2f + frac * 3.1f) * (3.8f * u * sin(frac * Math.PI.toFloat()))
                val rx = ropeLadderX + side * halfGap + sway
                val ry = ropeLadderTopY + totalLen * frac
                if (s == 0) ropePath.moveTo(rx, ry) else ropePath.lineTo(rx, ry)
            }
            canvas.drawPath(ropePath, hempRopeShadowPaint)
            canvas.drawPath(ropePath, hempRopePaint)
        }

        // Wooden rungs attached along swaying hemp ropes
        for (k in 1 until rungCount) {
            val frac = k.toFloat() / rungCount.toFloat()
            val sway = sin(totalElapsedSec * 2.2f + frac * 3.1f) * (3.8f * u * sin(frac * Math.PI.toFloat()))
            val ry = ropeLadderTopY + totalLen * frac
            val rx = ropeLadderX + sway
            canvas.drawRoundRect(rx - halfGap - 0.8f * u, ry - 1.3f * u, rx + halfGap + 0.8f * u, ry + 1.3f * u, 0.8f * u, 0.8f * u, oakPlankPaint)
            canvas.drawRoundRect(rx - halfGap - 0.8f * u, ry - 1.3f * u, rx + halfGap + 0.8f * u, ry + 1.3f * u, 0.8f * u, 0.8f * u, localInkDetail)
        }
    }

    private fun drawCarriedStickBundle(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        facing: Int,
        stickCount: Int,
        u: Float
    ) {
        val visibleCount = stickCount.coerceIn(1, 5)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(facing.toFloat(), 1f)
        canvas.rotate(-22f)
        for (i in 0 until visibleCount) {
            val offset = (i - visibleCount * 0.5f) * 1.4f * u
            canvas.drawRoundRect(-6.8f * u, offset - 1.1f * u, 6.8f * u, offset + 1.1f * u, 0.9f * u, 0.9f * u, oakPlankPaint)
            canvas.drawRoundRect(-6.8f * u, offset - 1.1f * u, 6.8f * u, offset + 1.1f * u, 0.9f * u, 0.9f * u, localInkDetail)
        }
        // Twine wrap around middle of wood bundle
        canvas.drawLine(-0.6f * u, -4.5f * u, -0.6f * u, 4.5f * u, hempRopePaint)
        canvas.drawLine(0.8f * u, -4.5f * u, 0.8f * u, 4.5f * u, hempRopePaint)
        canvas.restore()
    }

    private fun drawCarriedMiniLadder(canvas: Canvas, cx: Float, cy: Float, facing: Int, u: Float) {
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(facing.toFloat(), 1f)
        canvas.rotate(-12f)
        val x0 = -20f * u
        val x1 = 22f * u
        var rx = x0 + 4f * u
        while (rx <= x1 - 4f * u) {
            canvas.drawLine(rx, -4.0f * u, rx, 4.0f * u, localInkOuter)
            rx += 8.0f * u
        }
        canvas.drawRoundRect(x0, -5.2f * u, x1, -2.6f * u, 1.1f * u, 1.1f * u, oakPlankPaint)
        canvas.drawRoundRect(x0, -5.2f * u, x1, -2.6f * u, 1.1f * u, 1.1f * u, localInkOuter)
        canvas.drawRoundRect(x0, 2.6f * u, x1, 5.2f * u, 1.1f * u, 1.1f * u, oakPlankPaint)
        canvas.drawRoundRect(x0, 2.6f * u, x1, 5.2f * u, 1.1f * u, 1.1f * u, localInkOuter)
        canvas.restore()
    }

    private fun drawHammerInPaw(canvas: Canvas, pose: AcePose3D, facing: Int, u: Float) {
        val mat = rig.materials
        rig.computeNearPawPosition(pose, u, pawOut)
        canvas.save()
        canvas.translate(pawOut[0], pawOut[1])
        canvas.rotate(facing * (pose.nearArm.angleDeg + 90f))
        canvas.drawRoundRect(-1.2f * u, -7.5f * u, 1.2f * u, 1.2f * u, 0.7f * u, 0.7f * u, oakPlankPaint)
        canvas.drawRoundRect(-1.2f * u, -7.5f * u, 1.2f * u, 1.2f * u, 0.7f * u, 0.7f * u, localInkDetail)
        mat.configureLinear(mat.chromePaint, 0f, -9.2f * u, 0f, -6.2f * u)
        canvas.drawRoundRect(-3.6f * u, -9.2f * u, 3.6f * u, -6.2f * u, 1.0f * u, 1.0f * u, mat.chromePaint)
        canvas.drawRoundRect(-3.6f * u, -9.2f * u, 3.6f * u, -6.2f * u, 1.0f * u, 1.0f * u, localInkOuter)
        canvas.restore()
    }

    private fun drawDebrisAndDust(canvas: Canvas, u: Float) {
        for (i in 0 until MAX_DEBRIS) {
            if (!debActive[i]) continue
            val restFade = if (debRestSec[i] > 1.8f) (1f - (debRestSec[i] - 1.8f) / 1.0f).coerceIn(0f, 1f) else 1f
            val alpha = (restFade * 255f).toInt().coerceIn(0, 255)
            val fillPaint = when (debKind[i]) {
                1 -> shingleRedPaint
                2 -> chimneyBrickPaint
                3 -> logBeamPaint
                else -> oakPlankPaint
            }
            fillPaint.alpha = alpha
            localInkDetail.alpha = alpha
            canvas.save()
            canvas.translate(debX[i], debY[i])
            canvas.rotate(debRot[i])
            canvas.drawRoundRect(-debW[i], -debH[i], debW[i], debH[i], 0.8f * u, 0.8f * u, fillPaint)
            canvas.drawRoundRect(-debW[i], -debH[i], debW[i], debH[i], 0.8f * u, 0.8f * u, localInkDetail)
            canvas.restore()
        }

        for (i in 0 until MAX_DUST) {
            if (!dustActive[i]) continue
            val t = (dustAge[i] / 0.72f).coerceIn(0f, 1f)
            dustPuffPaint.alpha = ((1f - t) * 185f).toInt().coerceIn(0, 255)
            val r = (2.6f + t * 5.2f) * u
            canvas.drawCircle(dustX[i], dustY[i], r, dustPuffPaint)
        }
        val _restoreAlpha = 255
        oakPlankPaint.alpha = _restoreAlpha
        shingleRedPaint.alpha = _restoreAlpha
        chimneyBrickPaint.alpha = _restoreAlpha
        logBeamPaint.alpha = _restoreAlpha
    }

    private fun sampleBridgeWalkY(br: TreeBridge, x: Float, u: Float): Float {
        val span = (br.rightX - br.leftX).coerceAtLeast(1f)
        val frac = ((x - br.leftX) / span).coerceIn(0f, 1f)
        val baseLineY = br.leftY + (br.rightY - br.leftY) * frac
        val sagMax = 6.8f * u
        return baseLineY + 4f * frac * (1f - frac) * sagMax * 0.72f - 2.3f * u
    }

    private fun findGroundShadowSurfaceY(u: Float): Float? {
        if (abs(aceY - floorY) < 6f * u) return floorY
        if (currentRoutePos in 0 until nodeCount) {
            val n = nodes[currentRoutePos]
            if (!n.collapsed && abs(aceY - n.rect.top) < 6f * u) return n.rect.top
        }
        return null
    }

    private fun computeBobOffsetY(u: Float): Float {
        return when {
            isClimbing -> -abs(sin(walkCycleRad)) * 1.4f * u
            isWalking -> -abs(sin(walkCycleRad)) * 2.1f * u
            else -> sin(totalElapsedSec * 2.6f) * 0.5f * u
        }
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

    private fun triggerSpark(x: Float, y: Float) {
        sparkBurstX = x
        sparkBurstY = y
        sparkBurstAlpha = 1f
    }

    companion object {
        private const val MAX_NODES = 14
        private const val MAX_ROUTE_ICONS = 10
        private const val MAX_LADDERS = 10
        private const val MAX_BRIDGES = 12
        private const val MAX_TASKS = 72
        private const val MAX_STICKS_BUNDLE = 5
        private const val MAX_DEBRIS = 96
        private const val MAX_DUST = 48
        private const val RIG_REF_DUMMY_OFFSET = 0f
    }
}
