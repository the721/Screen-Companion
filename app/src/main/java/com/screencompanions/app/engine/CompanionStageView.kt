package com.screencompanions.app.engine

import android.content.Context
import android.graphics.Canvas
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Choreographer
import android.view.View
import com.screencompanions.app.characters.dogpack.DogPackCharacterPack
import com.screencompanions.app.characters.dogpack.filament.DogPack3DRenderBridge
import com.screencompanions.app.model.ScreenMetrics
import com.screencompanions.app.model.StageCommand
import com.screencompanions.app.model.StageCommandEnvelope
import com.screencompanions.app.model.VisibilityState
import com.screencompanions.app.state.CompanionRuntimeBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class CompanionStageView(
    context: Context,
    private var renderBridge: DogPack3DRenderBridge? = null
) : View(context), Choreographer.FrameCallback {

    private var onRender3DFrame: ((Long) -> Unit)? = null
    private var onDogPack3DActiveChanged: ((Boolean) -> Unit)? = null
    private var lastDogPack3DActive: Boolean = false

    private val stageScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val choreographer = Choreographer.getInstance()
    private val world = PhysicsWorld()
    private val activeActors = LinkedHashMap<String, CharacterActor>()
    private val enabledCastOrder = ArrayList<String>()
    private var spotlightActorId: String? = null
    private var spotlightElapsedSec: Float = 0f
    private val motionMonitor = DeviceMotionMonitor(context)

    private var currentVisibility: VisibilityState = VisibilityState.PAUSED_LOCKED
    private var motionSensorsActive: Boolean = false
    private var isLoopRunning: Boolean = false
    private var lastFrameTimeNanos: Long = 0L
    private var lastFrameUptimeMs: Long = 0L

    private var characterScale: Float = 1.0f
    private var activityEnergy: Float = 1.0f
    private var animationIntervalSeconds: Int = 180

    private val effectiveScale: Float
        get() = characterScale * CompanionRuntimeBus.BASE_SIZE_MULTIPLIER

    private var pendingCommandEnvelope: StageCommandEnvelope? = null
    private var pendingCommandReceivedMs: Long = 0L

    private val loopWatchdogRunnable = object : Runnable {
        override fun run() {
            if (!currentVisibility.shouldRender || activeActors.isEmpty()) return
            val nowMs = SystemClock.uptimeMillis()
            if (!isLoopRunning || (lastFrameUptimeMs > 0L && nowMs - lastFrameUptimeMs > 520L)) {
                forceRestartFrameLoop()
            }
            tryDispatchPendingCommand()
            mainHandler.postDelayed(this, 600L)
        }
    }

    init {
        CompanionRuntimeBus.appContext = context.applicationContext
        renderBridge?.let { DogPackCharacterPack.attachRenderBridge(it) }
        setWillNotDraw(false)
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS

        observeRuntimeStreams()
    }

    fun attachFilamentHost(
        bridge: DogPack3DRenderBridge?,
        onRenderFrame: ((Long) -> Unit)?,
        onDogPackActiveChanged: ((Boolean) -> Unit)?
    ) {
        renderBridge = bridge
        onRender3DFrame = onRenderFrame
        onDogPack3DActiveChanged = onDogPackActiveChanged
        DogPackCharacterPack.attachRenderBridge(bridge)
        syncDogPack3DActiveState()
    }

    private fun isDogPackSpotlightActive(): Boolean {
        if (spotlightActorId != DogPackCharacterPack.PACK_ID) return false
        val actor = activeActors[DogPackCharacterPack.PACK_ID] ?: return false
        return currentVisibility.shouldRender || !actor.isOffScreenExited()
    }

    private fun syncDogPack3DActiveState() {
        val activeNow = isDogPackSpotlightActive() && visibility == VISIBLE
        if (activeNow != lastDogPack3DActive) {
            lastDogPack3DActive = activeNow
            onDogPack3DActiveChanged?.invoke(activeNow)
        }
    }

    fun updateScreenMetrics(metrics: ScreenMetrics) {
        world.updateMetrics(metrics)
        invalidate()
    }

    private fun currentSpotlightActor(): CharacterActor? = spotlightActorId?.let { activeActors[it] }

    private fun switchSpotlight(targetId: String, resetEntrance: Boolean = true) {
        if (spotlightActorId == targetId) return
        currentSpotlightActor()?.onHiddenReset()
        spotlightActorId = targetId
        spotlightElapsedSec = 0f
        if (resetEntrance) {
            activeActors[targetId]?.resetForWakeEntrance(world, effectiveScale)
        }
        syncDogPack3DActiveState()
    }

    private fun isBusySpecialScene(actor: CharacterActor): Boolean {
        return actor.isBusyWithScene()
    }

    fun onVisibilityChanged(newState: VisibilityState) {
        val wasRendering = currentVisibility.shouldRender
        currentVisibility = newState

        currentSpotlightActor()?.onVisibilityChanged(newState, world, effectiveScale)

        if (newState.shouldRender) {
            val actor = currentSpotlightActor()
            if (actor != null) {
                val isSpecialScene = isBusySpecialScene(actor)
                if (!isSpecialScene &&
                    (!wasRendering ||
                        actor.isOffScreenExited() ||
                        actor.state == CompanionState.EXITING ||
                        actor.isOutOfBounds(world))
                ) {
                    if (actor.isOffScreenExited() ||
                        actor.state == CompanionState.EXITING ||
                        actor.isOutOfBounds(world)
                    ) {
                        actor.resetForWakeEntrance(world, effectiveScale)
                    }
                }
            }
            visibility = VISIBLE
            forceRestartFrameLoop()
            startWatchdog()
            tryDispatchPendingCommand()
        } else if (newState.allowGracefulExit && currentSpotlightActor()?.isOffScreenExited() == false) {
            stopWatchdog()
            currentSpotlightActor()?.beginGracefulExit(world)
            forceRestartFrameLoop()
        } else {
            stopWatchdog()
            stopFrameLoop()
            for (actor in activeActors.values) {
                actor.onHiddenReset()
            }
            visibility = GONE
            invalidate()
        }
        syncMotionSensor()
        syncDogPack3DActiveState()
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!isLoopRunning) return

        lastFrameUptimeMs = SystemClock.uptimeMillis()

        val rawDt = if (lastFrameTimeNanos == 0L) {
            1f / 60f
        } else {
            (frameTimeNanos - lastFrameTimeNanos) / 1_000_000_000f
        }
        lastFrameTimeNanos = frameTimeNanos

        val dt = rawDt.coerceIn(0.001f, 0.045f)

        tryDispatchPendingCommand()

        // Strictly only ONE character pack updates and renders on screen at a time
        val actor = currentSpotlightActor()
        if (actor != null) {
            actor.update(
                dt = dt,
                world = world,
                scale = effectiveScale,
                activityEnergy = activityEnergy,
                animationIntervalSeconds = animationIntervalSeconds
            )
            spotlightElapsedSec += dt
            if (currentVisibility.shouldRender &&
                enabledCastOrder.size > 1 &&
                spotlightElapsedSec >= 130f &&
                !isBusySpecialScene(actor)
            ) {
                val curIdx = enabledCastOrder.indexOf(spotlightActorId)
                val nextId = enabledCastOrder[(curIdx + 1) % enabledCastOrder.size]
                switchSpotlight(nextId, resetEntrance = true)
            }
        }

        invalidate()

        val spotOffscreen = currentSpotlightActor()?.isOffScreenExited() ?: true
        if (!currentVisibility.shouldRender && spotOffscreen) {
            stopWatchdog()
            stopFrameLoop()
            motionMonitor.stop()
            for (a in activeActors.values) {
                a.onHiddenReset()
            }
            visibility = GONE
            syncDogPack3DActiveState()
            postInvalidate()
            return
        }

        if (isDogPackSpotlightActive()) {
            syncDogPack3DActiveState()
            onRender3DFrame?.invoke(frameTimeNanos)
        }

        choreographer.postFrameCallback(this)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val spot = currentSpotlightActor() ?: return
        if (!currentVisibility.shouldRender && spot.isOffScreenExited()) {
            return
        }
        spot.draw(canvas, world, effectiveScale)
    }

    override fun onDetachedFromWindow() {
        stopWatchdog()
        stopFrameLoop()
        motionMonitor.stop()
        super.onDetachedFromWindow()
    }

    fun destroy() {
        stopWatchdog()
        stopFrameLoop()
        motionMonitor.stop()
        mainHandler.removeCallbacksAndMessages(null)
        stageScope.cancel()
        activeActors.clear()
        if (lastDogPack3DActive) {
            lastDogPack3DActive = false
            onDogPack3DActiveChanged?.invoke(false)
        }
        onRender3DFrame = null
        onDogPack3DActiveChanged = null
        renderBridge = null
    }

    private fun syncMotionSensor() {
        motionMonitor.setActive(currentVisibility.shouldRender && motionSensorsActive && activeActors.isNotEmpty())
    }

    private fun triggerStageHaptic() {
        if (!currentVisibility.shouldRender) return
        val strength = CompanionRuntimeBus.lastHapticStrength.coerceIn(0.15f, 1.0f)
        val amp = (strength * 255f).toInt().coerceIn(32, 255)
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.vibrate(VibrationEffect.createOneShot(28L, amp))
        }
    }

    private fun observeRuntimeStreams() {
        stageScope.launch {
            CompanionRuntimeBus.detectedLedges.collectLatest { ledges ->
                world.updateElevatedLedges(ledges)
                tryDispatchPendingCommand()
            }
        }

        stageScope.launch {
            CompanionRuntimeBus.enabledCharacterIds.collectLatest { enabledIds ->
                syncEnabledCast(enabledIds)
            }
        }

        stageScope.launch {
            CompanionRuntimeBus.characterScale.collectLatest { scale ->
                characterScale = scale
                invalidate()
            }
        }

        stageScope.launch {
            CompanionRuntimeBus.activityEnergy.collectLatest { energy ->
                activityEnergy = energy
            }
        }

        stageScope.launch {
            CompanionRuntimeBus.animationIntervalSeconds.collectLatest { secs ->
                animationIntervalSeconds = secs
            }
        }

        stageScope.launch {
            CompanionRuntimeBus.motionSensorsNeeded.collectLatest { needed ->
                motionSensorsActive = needed
                syncMotionSensor()
            }
        }

        stageScope.launch {
            var lastPulse = 0L
            CompanionRuntimeBus.hapticPulse.collectLatest { pulse ->
                if (pulse > 0L && pulse != lastPulse) {
                    lastPulse = pulse
                    triggerStageHaptic()
                }
            }
        }

        stageScope.launch {
            CompanionRuntimeBus.latestCommand.collectLatest { envelope ->
                if (envelope != null) {
                    pendingCommandEnvelope = envelope
                    pendingCommandReceivedMs = SystemClock.uptimeMillis()
                    tryDispatchPendingCommand()
                }
            }
        }
    }

    private fun tryDispatchPendingCommand() {
        val env = pendingCommandEnvelope ?: return
        if (activeActors.isEmpty() || !currentVisibility.shouldRender) return

        val elapsedMs = SystemClock.uptimeMillis() - pendingCommandReceivedMs
        val cmd = env.command

        if (cmd.requireHomeScreen) {
            val homeReady = currentVisibility == VisibilityState.ACTIVE_HOME
            val needsIcons = cmd is StageCommand.ClimbIconWithLadder ||
                cmd is StageCommand.TriggerIconVillageStory ||
                cmd is StageCommand.TriggerWinterIceClimb
            val iconsReady = !needsIcons || world.elevatedLedges.isNotEmpty()
            val needsDogPack = cmd is StageCommand.TriggerDogPackAll
            val dogPackReady = !needsDogPack || activeActors.containsKey("realistic_dog_pack")
            if ((!homeReady || !iconsReady || !dogPackReady) && elapsedMs < 1300L) {
                return
            }
        }

        pendingCommandEnvelope = null
        CompanionRuntimeBus.consumeCommand(env.id)

        val targetId = if (cmd is StageCommand.TriggerDogPackAll) {
            "realistic_dog_pack"
        } else {
            "ace_aviator"
        }
        if (activeActors.containsKey(targetId)) {
            switchSpotlight(targetId, resetEntrance = false)
        }

        visibility = VISIBLE
        syncDogPack3DActiveState()
        currentSpotlightActor()?.executeStageCommand(
            command = cmd,
            world = world,
            scale = effectiveScale,
            intervalSeconds = animationIntervalSeconds
        )
        forceRestartFrameLoop()
        startWatchdog()
        invalidate()
    }

    private fun syncEnabledCast(enabledIds: Set<String>) {
        val toRemove = activeActors.keys.filter { it !in enabledIds }
        for (id in toRemove) {
            activeActors.remove(id)?.onHiddenReset()
        }

        for (id in enabledIds) {
            if (!activeActors.containsKey(id)) {
                val pack = CharacterRegistry.findPackById(id) ?: continue
                val actor = CharacterActor(
                    pack = pack,
                    initialX = world.metrics.widthPx * 0.35f,
                    initialY = world.floorLedge.topY
                )
                actor.resetForWakeEntrance(world, effectiveScale)
                activeActors[id] = actor
            }
        }

        enabledCastOrder.clear()
        enabledCastOrder.addAll(activeActors.keys)
        if (spotlightActorId == null || spotlightActorId !in activeActors) {
            spotlightActorId = enabledCastOrder.firstOrNull()
            spotlightElapsedSec = 0f
        }

        if (activeActors.isEmpty()) {
            stopWatchdog()
            stopFrameLoop()
            motionMonitor.stop()
        } else if (currentVisibility.shouldRender) {
            visibility = VISIBLE
            forceRestartFrameLoop()
            startWatchdog()
        }
        syncDogPack3DActiveState()
        invalidate()
    }

    private fun forceRestartFrameLoop() {
        if (activeActors.isEmpty()) return
        choreographer.removeFrameCallback(this)
        isLoopRunning = true
        lastFrameTimeNanos = 0L
        lastFrameUptimeMs = SystemClock.uptimeMillis()
        choreographer.postFrameCallback(this)
    }

    private fun stopFrameLoop() {
        isLoopRunning = false
        lastFrameTimeNanos = 0L
        choreographer.removeFrameCallback(this)
    }

    private fun startWatchdog() {
        mainHandler.removeCallbacks(loopWatchdogRunnable)
        mainHandler.postDelayed(loopWatchdogRunnable, 600L)
    }

    private fun stopWatchdog() {
        mainHandler.removeCallbacks(loopWatchdogRunnable)
    }
}
