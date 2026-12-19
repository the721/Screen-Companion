package com.screencompanions.app.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.screencompanions.app.data.CompanionPreferences
import com.screencompanions.app.engine.CompanionStageHost
import com.screencompanions.app.model.ScreenMetrics
import com.screencompanions.app.model.VisibilityState
import com.screencompanions.app.scanner.HomeIconScanner
import com.screencompanions.app.state.CompanionRuntimeBus
import com.screencompanions.app.visibility.VisibilityGuard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class CompanionAccessibilityService : AccessibilityService() {

    private var windowManager: WindowManager? = null
    private var stageHost: CompanionStageHost? = null
    private var visibilityGuard: VisibilityGuard? = null
    private var homeIconScanner: HomeIconScanner? = null
    private var serviceScope: CoroutineScope? = null

    private var currentBottomInsetPx: Int = 0
    private val windowScratchRect = Rect()

    override fun onServiceConnected() {
        super.onServiceConnected()

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        serviceScope = scope

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val scanner = HomeIconScanner(this).also { it.refreshDefaultLauncher() }
        homeIconScanner = scanner

        val stage = CompanionStageHost(this)
        stageHost = stage

        val guard = VisibilityGuard(
            context = this,
            onScreenWoke = { dispatchCurrentWindowSnapshot(null) },
            onStateChanged = { newState -> stage.onVisibilityChanged(newState) }
        )
        visibilityGuard = guard

        attachTrustedPassthroughOverlay(stage)
        refreshScreenMetrics()
        guard.start()

        val prefs = CompanionPreferences(applicationContext)
        scope.launch {
            prefs.settingsFlow.collectLatest { settings ->
                CompanionRuntimeBus.syncPreferences(
                    manualPaused = settings.manualPaused,
                    quietPackages = settings.quietPackages,
                    enabledCharacterIds = settings.enabledCharacterIds,
                    characterScale = settings.characterScale,
                    activityEnergy = settings.activityEnergy,
                    animationIntervalSeconds = settings.animationIntervalSeconds
                )
                guard.reevaluate()
            }
        }

        scope.launch {
            CompanionRuntimeBus.manualPaused.collectLatest {
                guard.reevaluate()
            }
        }

        CompanionRuntimeBus.setServiceConnected(true)
        dispatchCurrentWindowSnapshot(null)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        dispatchCurrentWindowSnapshot(event)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        homeIconScanner?.refreshDefaultLauncher()
        refreshScreenMetrics()
        dispatchCurrentWindowSnapshot(null)
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        teardownOverlayAndComponents()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardownOverlayAndComponents()
        super.onDestroy()
    }

    private fun attachTrustedPassthroughOverlay(stage: CompanionStageHost) {
        val wm = windowManager ?: return

        val cutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            layoutInDisplayCutoutMode = cutoutMode
            title = "ScreenCompanionsStage"
        }

        ViewCompat.setOnApplyWindowInsetsListener(stage) { _, insets ->
            val statusVisible = insets.isVisible(WindowInsetsCompat.Type.statusBars())
            val navBarBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom

            if (currentBottomInsetPx != navBarBottom) {
                currentBottomInsetPx = navBarBottom
                refreshScreenMetrics()
            }
            visibilityGuard?.onInsetsStatusBarVisibilityChanged(statusVisible)
            insets
        }

        runCatching { wm.addView(stage, params) }
    }

    private fun refreshScreenMetrics() {
        val wm = windowManager ?: return
        val density = resources.displayMetrics.density

        val (widthPx, heightPx) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels to dm.heightPixels
        }

        val metrics = ScreenMetrics(
            widthPx = widthPx,
            heightPx = heightPx,
            bottomInsetPx = currentBottomInsetPx,
            density = density
        )
        CompanionRuntimeBus.updateScreenMetrics(metrics)
        stageHost?.updateScreenMetrics(metrics)
    }

    private fun dispatchCurrentWindowSnapshot(event: AccessibilityEvent?) {
        val scanner = homeIconScanner ?: return
        val guard = visibilityGuard ?: return

        val metrics = CompanionRuntimeBus.screenMetrics.value
        val minMainWidth = (metrics.widthPx * 0.55f).toInt()
        val minMainHeight = (metrics.heightPx * 0.45f).toInt()

        val interactiveWindows = runCatching { windows.orEmpty() }.getOrDefault(emptyList())
        val activeRoot = runCatching { rootInActiveWindow }.getOrNull()

        val mainAppWindow = interactiveWindows.firstOrNull { win ->
            if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) return@firstOrNull false
            val pkg = win.root?.packageName?.toString().orEmpty()
            if (pkg.isEmpty() || pkg in IGNORED_TRANSIENT_PACKAGES) return@firstOrNull false
            win.getBoundsInScreen(windowScratchRect)
            windowScratchRect.width() >= minMainWidth && windowScratchRect.height() >= minMainHeight
        }

        val candidatePkg = mainAppWindow?.root?.packageName?.toString()
            ?: activeRoot?.packageName?.toString()
            ?: event?.packageName?.toString()
            ?: CompanionRuntimeBus.activePackage.value

        val resolvedPkg = if (candidatePkg in IGNORED_TRANSIENT_PACKAGES) {
            CompanionRuntimeBus.activePackage.value
        } else {
            candidatePkg
        }

        if (resolvedPkg.isNotEmpty()) {
            CompanionRuntimeBus.updateActivePackage(resolvedPkg)
        }

        val effectiveRoot = mainAppWindow?.root ?: activeRoot
        val isHome = scanner.isLauncherPackage(resolvedPkg)
        if (isHome) {
            scanner.onHomeWindowEvent(effectiveRoot, interactiveWindows)
        } else {
            scanner.clearElevatedLedges()
        }

        guard.onWindowContextUpdated(
            foregroundPackage = resolvedPkg,
            isHomeLauncher = isHome,
            interactiveWindows = interactiveWindows,
            rootNode = effectiveRoot,
            screenWidth = metrics.widthPx,
            screenHeight = metrics.heightPx
        )
    }

    private fun teardownOverlayAndComponents() {
        CompanionRuntimeBus.setServiceConnected(false)
        CompanionRuntimeBus.updateVisibilityState(VisibilityState.PAUSED_LOCKED)

        serviceScope?.cancel()
        serviceScope = null

        visibilityGuard?.stop()
        visibilityGuard = null

        homeIconScanner?.destroy()
        homeIconScanner = null

        stageHost?.let { host ->
            host.destroy()
            runCatching { windowManager?.removeViewImmediate(host) }
        }
        stageHost = null
        windowManager = null
    }

    companion object {
        private val IGNORED_TRANSIENT_PACKAGES = setOf(
            "com.android.systemui",
            "com.samsung.android.honeyboard",
            "com.google.android.inputmethod.latin",
            "com.samsung.android.app.cocktailbarservice",
            "com.samsung.android.sidegesturepad"
        )
    }
}
