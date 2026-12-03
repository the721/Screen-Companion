package com.screencompanions.app.engine

import android.content.Context
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.View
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

class CompanionStageView(context: Context) : View(context), Choreographer.FrameCallback {

    private val stageScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val choreographer = Choreographer.getInstance()
    private val world = PhysicsWorld()
    private val activeActors = LinkedHashMap<String, CharacterActor>()
    private val motionMonitor = DeviceMotionMonitor(context)

    private var currentVisibility: VisibilityState = VisibilityState.PAUSED_LOCKED
    private var planeAirborne: Boolean = false
    private var isLoopRunning: Boolean = false
    private var lastFrameTimeNanos: Long = 0L
    private var lastFrameUptimeMs: Long = 0L

    private var characterScale: Float = 1.0f
    private var activityEnergy: Float = 1.0f
    private var animationIntervalSeconds: Int = 180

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
        setWillNotDraw(false)
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS

        observeRuntimeStreams()
    }

    fun updateScreenMetrics(metrics: ScreenMetrics) {
        world.updateMetrics(metrics)
        invalidate()
    }

    fun onVisibilityChanged(newState: VisibilityState) {
        val wasRendering = currentVisibility.shouldRender
        currentVisibility = newState

        for (actor in activeActors.values) {
            actor.onVisibilityChanged(newState, world, characterScale)
        }

        if (newState.shouldRender) {
            for (actor in activeActors.values) {
                val isSpecialScene = actor.state == CompanionState.ICON_VILLAGE_STORY_EVENT ||
                    actor.state == CompanionState.PLANE_STORY_EVENT ||
                    actor.state == CompanionState.CAMPFIRE_STORY_EVENT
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
                        actor.resetForWakeEntrance(world, characterScale)
                    }
                }
            }
            visibility = VISIBLE
            forceRestartFrameLoop()
            startWatchdog()
            tryDispatchPendingCommand()
        } else if (newState.allowGracefulExit && activeActors.values.any { !it.isOffScreenExited() }) {
            stopWatchdog()
            for (actor in activeActors.values) {
                actor.beginGracefulExit(world)
            }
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

        for (actor in activeActors.values) {
            actor.update(
                dt = dt,
                world = world,
                scale = characterScale,
                activityEnergy = activityEnergy,
                animationIntervalSeconds = animationIntervalSeconds
            )
        }

        invalidate()

        if (!currentVisibility.shouldRender && activeActors.values.all { it.isOffScreenExited() }) {
            stopWatchdog()
            stopFrameLoop()
            motionMonitor.stop()
            for (actor in activeActors.values) {
                actor.onHiddenReset()
            }
            visibility = GONE
            postInvalidate()
            return
        }

        choreographer.postFrameCallback(this)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!currentVisibility.shouldRender && activeActors.values.all { it.isOffScreenExited() }) {
            return
        }
        for (actor in activeActors.values) {
            actor.draw(canvas, world, characterScale)
        }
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
    }

    private fun syncMotionSensor() {
        motionMonitor.setActive(currentVisibility.shouldRender && planeAirborne && activeActors.isNotEmpty())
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
            CompanionRuntimeBus.isPlaneAirborne.collectLatest { airborne ->
                planeAirborne = airborne
                syncMotionSensor()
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
            val needsIcons = cmd is StageCommand.ClimbIconWithLadder || cmd is StageCommand.TriggerIconVillageStory
            val iconsReady = !needsIcons || world.elevatedLedges.isNotEmpty()
            if ((!homeReady || !iconsReady) && elapsedMs < 1300L) {
                return
            }
        }

        pendingCommandEnvelope = null
        CompanionRuntimeBus.consumeCommand(env.id)

        visibility = VISIBLE
        for (actor in activeActors.values) {
            actor.executeStageCommand(
                command = cmd,
                world = world,
                scale = characterScale,
                intervalSeconds = animationIntervalSeconds
            )
        }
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
                actor.resetForWakeEntrance(world, characterScale)
                activeActors[id] = actor
            }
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
