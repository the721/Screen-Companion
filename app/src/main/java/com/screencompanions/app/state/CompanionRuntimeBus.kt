package com.screencompanions.app.state

import android.content.Context
import android.os.SystemClock
import com.screencompanions.app.model.PlatformLedge
import com.screencompanions.app.model.ScreenMetrics
import com.screencompanions.app.model.StageCommand
import com.screencompanions.app.model.StageCommandEnvelope
import com.screencompanions.app.model.VisibilityState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

object CompanionRuntimeBus {

    @Volatile
    var appContext: Context? = null

    private val commandCounter = AtomicLong(1L)

    private val _serviceConnected = MutableStateFlow(false)
    val serviceConnected: StateFlow<Boolean> = _serviceConnected.asStateFlow()

    private val _manualPaused = MutableStateFlow(false)
    val manualPaused: StateFlow<Boolean> = _manualPaused.asStateFlow()

    private val _visibilityState = MutableStateFlow(VisibilityState.PAUSED_LOCKED)
    val visibilityState: StateFlow<VisibilityState> = _visibilityState.asStateFlow()

    private val _screenMetrics = MutableStateFlow(ScreenMetrics())
    val screenMetrics: StateFlow<ScreenMetrics> = _screenMetrics.asStateFlow()

    private val _activePackage = MutableStateFlow("")
    val activePackage: StateFlow<String> = _activePackage.asStateFlow()

    private val _detectedHomePackage = MutableStateFlow("")
    val detectedHomePackage: StateFlow<String> = _detectedHomePackage.asStateFlow()

    private val _detectedLedges = MutableStateFlow<List<PlatformLedge>>(emptyList())
    val detectedLedges: StateFlow<List<PlatformLedge>> = _detectedLedges.asStateFlow()

    private val _quietPackages = MutableStateFlow<Set<String>>(emptySet())
    val quietPackages: StateFlow<Set<String>> = _quietPackages.asStateFlow()

    private val _enabledCharacterIds = MutableStateFlow(setOf("ace_aviator"))
    val enabledCharacterIds: StateFlow<Set<String>> = _enabledCharacterIds.asStateFlow()

    private val _characterScale = MutableStateFlow(1.0f)
    val characterScale: StateFlow<Float> = _characterScale.asStateFlow()

    // Former 150% scale is the new 100% baseline
    const val BASE_SIZE_MULTIPLIER = 1.5f
    val effectiveCharacterScale: Float
        get() = _characterScale.value * BASE_SIZE_MULTIPLIER

    private val _activityEnergy = MutableStateFlow(1.0f)
    val activityEnergy: StateFlow<Float> = _activityEnergy.asStateFlow()

    // Animation frequency slider: 90 seconds (1.5 min) to 1800 seconds (30 min)
    private val _animationIntervalSeconds = MutableStateFlow(180)
    val animationIntervalSeconds: StateFlow<Int> = _animationIntervalSeconds.asStateFlow()

    // StateFlow envelope guarantees commands emitted while switching to Home Screen are never lost
    private val _latestCommand = MutableStateFlow<StageCommandEnvelope?>(null)
    val latestCommand: StateFlow<StageCommandEnvelope?> = _latestCommand.asStateFlow()

    // Multi-source motion/tilt sensor demand so hardware sensors stay off unless needed by an active scene
    private val activeMotionSources = LinkedHashSet<String>()
    private val _isPlaneAirborne = MutableStateFlow(false)
    val isPlaneAirborne: StateFlow<Boolean> = _isPlaneAirborne.asStateFlow()
    private val _motionSensorsNeeded = MutableStateFlow(false)
    val motionSensorsNeeded: StateFlow<Boolean> = _motionSensorsNeeded.asStateFlow()

    // Haptic thud feedback stream for glass collisions / rope catches
    private val _hapticPulse = MutableStateFlow(0L)
    val hapticPulse: StateFlow<Long> = _hapticPulse.asStateFlow()
    @Volatile var lastHapticStrength: Float = 0.7f
        private set

    @Volatile var motionTurbulenceIntensity: Float = 0f
        private set
    @Volatile var motionImpulseX: Float = 0f
        private set
    @Volatile var motionImpulseY: Float = 0f
        private set
    @Volatile var motionRollImpulse: Float = 0f
        private set
    @Volatile var linearAccelX: Float = 0f
        private set
    @Volatile var linearAccelY: Float = 0f
        private set
    @Volatile var linearAccelZ: Float = 0f
        private set
    @Volatile var phoneTiltX: Float = 0f
        private set
    @Volatile var phoneTiltY: Float = 0f
        private set
    @Volatile var phoneTiltZ: Float = 1f
        private set
    @Volatile var motionLastUpdateMs: Long = 0L
        private set

    fun setServiceConnected(connected: Boolean) {
        _serviceConnected.value = connected
    }

    fun ensureCharacterEnabled(id: String) {
        if (id !in _enabledCharacterIds.value) {
            _enabledCharacterIds.value = _enabledCharacterIds.value + id
        }
    }

    fun setManualPaused(paused: Boolean) {
        _manualPaused.value = paused
    }

    fun updateVisibilityState(state: VisibilityState) {
        _visibilityState.value = state
    }

    fun updateScreenMetrics(metrics: ScreenMetrics) {
        _screenMetrics.value = metrics
    }

    fun updateActivePackage(pkg: String) {
        _activePackage.value = pkg
    }

    fun updateDetectedHomePackage(pkg: String) {
        _detectedHomePackage.value = pkg
    }

    fun updateDetectedLedges(ledges: List<PlatformLedge>) {
        _detectedLedges.value = ledges
    }

    fun syncPreferences(
        manualPaused: Boolean,
        quietPackages: Set<String>,
        enabledCharacterIds: Set<String>,
        characterScale: Float,
        activityEnergy: Float,
        animationIntervalSeconds: Int
    ) {
        _manualPaused.value = manualPaused
        _quietPackages.value = quietPackages
        _enabledCharacterIds.value = enabledCharacterIds
        _characterScale.value = characterScale.coerceIn(0.75f, 2.0f)
        _activityEnergy.value = activityEnergy.coerceIn(0.5f, 2.0f)
        _animationIntervalSeconds.value = animationIntervalSeconds.coerceIn(90, 1800)
    }

    fun sendCommand(command: StageCommand) {
        val id = SystemClock.uptimeMillis() * 1000L + commandCounter.incrementAndGet()
        _latestCommand.value = StageCommandEnvelope(id = id, command = command)
    }

    fun consumeCommand(id: Long) {
        if (_latestCommand.value?.id == id) {
            _latestCommand.value = null
        }
    }

    fun setPlaneAirborne(airborne: Boolean) {
        _isPlaneAirborne.value = airborne
        setMotionSensorDemand("biplane", airborne)
    }

    fun setMotionSensorDemand(sourceKey: String, needed: Boolean) {
        val anyNeeded = synchronized(activeMotionSources) {
            if (needed) {
                activeMotionSources.add(sourceKey)
            } else {
                activeMotionSources.remove(sourceKey)
            }
            activeMotionSources.isNotEmpty()
        }
        _motionSensorsNeeded.value = anyNeeded
        if (!anyNeeded) {
            clearMotionTurbulence()
        }
    }

    fun triggerHapticThud(strength: Float = 0.75f) {
        lastHapticStrength = strength.coerceIn(0.15f, 1.0f)
        _hapticPulse.value = _hapticPulse.value + 1L
    }

    fun updatePhoneTilt(tiltX: Float, tiltY: Float, tiltZ: Float) {
        phoneTiltX = tiltX.coerceIn(-1f, 1f)
        phoneTiltY = tiltY.coerceIn(-1f, 1f)
        phoneTiltZ = tiltZ.coerceIn(-1f, 1f)
    }

    fun updateMotionTurbulence(
        intensity: Float,
        impulseX: Float,
        impulseY: Float,
        rollImpulse: Float,
        linX: Float = 0f,
        linY: Float = 0f,
        linZ: Float = 0f
    ) {
        motionTurbulenceIntensity = intensity.coerceIn(0f, 1f)
        motionImpulseX = impulseX.coerceIn(-1f, 1f)
        motionImpulseY = impulseY.coerceIn(-1f, 1f)
        motionRollImpulse = rollImpulse.coerceIn(-1f, 1f)
        linearAccelX = linX
        linearAccelY = linY
        linearAccelZ = linZ
        motionLastUpdateMs = SystemClock.uptimeMillis()
    }

    fun clearMotionTurbulence() {
        motionTurbulenceIntensity = 0f
        motionImpulseX = 0f
        motionImpulseY = 0f
        motionRollImpulse = 0f
        linearAccelX = 0f
        linearAccelY = 0f
        linearAccelZ = 0f
        phoneTiltX = 0f
        phoneTiltY = 0f
        phoneTiltZ = 1f
        motionLastUpdateMs = 0L
    }
}
