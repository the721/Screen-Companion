package com.screencompanions.app.state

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

    private val _activityEnergy = MutableStateFlow(1.0f)
    val activityEnergy: StateFlow<Float> = _activityEnergy.asStateFlow()

    // Animation frequency slider: 90 seconds (1.5 min) to 1800 seconds (30 min)
    private val _animationIntervalSeconds = MutableStateFlow(180)
    val animationIntervalSeconds: StateFlow<Int> = _animationIntervalSeconds.asStateFlow()

    // StateFlow envelope guarantees commands emitted while switching to Home Screen are never lost
    private val _latestCommand = MutableStateFlow<StageCommandEnvelope?>(null)
    val latestCommand: StateFlow<StageCommandEnvelope?> = _latestCommand.asStateFlow()

    fun setServiceConnected(connected: Boolean) {
        _serviceConnected.value = connected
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
}
