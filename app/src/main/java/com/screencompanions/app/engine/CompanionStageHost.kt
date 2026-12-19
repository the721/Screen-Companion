package com.screencompanions.app.engine

import android.content.Context
import android.graphics.Color
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import com.screencompanions.app.characters.dogpack.DogPackCharacterPack
import com.screencompanions.app.characters.dogpack.filament.DogPack3DRenderBridge
import com.screencompanions.app.characters.dogpack.filament.DogPackFilamentEngine
import com.screencompanions.app.model.ScreenMetrics
import com.screencompanions.app.model.VisibilityState

/**
 * Translucent two-layer overlay host combining:
 * - Bottom layer: hardware-accelerated translucent [TextureView] driven by [DogPackFilamentEngine]
 *   (kept [View.GONE] with zero GPU work whenever Ace Aviator or no 3D pack is active).
 * - Top layer: transparent 2D [CompanionStageView] rendering Ace Aviator 100% unchanged and
 *   synchronized 2D VFX overlays (lick streaks, noseprint fog, dust puffs, pee stream, Zzz, stars)
 *   on top of the 3D Dog Pack.
 */
class CompanionStageHost(context: Context) : FrameLayout(context) {

    private val textureView: TextureView
    private val filamentEngine: DogPackFilamentEngine
    private val stageView: CompanionStageView

    private var dogPackActive: Boolean = false
    private var stageVisible: Boolean = false
    private var isDestroyed: Boolean = false

    val renderBridge: DogPack3DRenderBridge
        get() = filamentEngine

    init {
        setBackgroundColor(Color.TRANSPARENT)
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS

        textureView = TextureView(context).apply {
            isOpaque = false
            isClickable = false
            isFocusable = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            visibility = View.GONE
        }

        addView(
            textureView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )

        filamentEngine = DogPackFilamentEngine(
            context = context,
            textureView = textureView,
            onActiveStateChanged = { active ->
                if (!isDestroyed) {
                    val targetVis = if (active && dogPackActive && stageVisible) {
                        View.VISIBLE
                    } else {
                        View.GONE
                    }
                    if (textureView.visibility != targetVis) {
                        textureView.visibility = targetVis
                    }
                }
            }
        )

        // Attach bridge immediately so DogPackCharacterPack uses 3D Filament + 2D VFX from frame 0
        DogPackCharacterPack.attachRenderBridge(filamentEngine)

        stageView = CompanionStageView(context, filamentEngine).apply {
            attachFilamentHost(
                bridge = filamentEngine,
                onRenderFrame = { frameTimeNanos ->
                    if (!isDestroyed && dogPackActive && stageVisible) {
                        filamentEngine.renderFrame(frameTimeNanos)
                    }
                },
                onDogPackActiveChanged = { active ->
                    dogPackActive = active
                    sync3DLayerState()
                }
            )
        }

        addView(
            stageView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
    }

    fun updateScreenMetrics(metrics: ScreenMetrics) {
        if (isDestroyed) return
        filamentEngine.updateScreenMetrics(metrics)
        stageView.updateScreenMetrics(metrics)
    }

    fun onVisibilityChanged(newState: VisibilityState) {
        if (isDestroyed) return
        stageView.onVisibilityChanged(newState)
        stageVisible = newState.shouldRender || stageView.visibility == View.VISIBLE
        visibility = if (stageVisible) View.VISIBLE else View.GONE
        sync3DLayerState()
    }

    private fun sync3DLayerState() {
        if (isDestroyed) return
        val shouldRender3D = dogPackActive && stageVisible && stageView.visibility == View.VISIBLE
        val targetVis = if (shouldRender3D) View.VISIBLE else View.GONE
        if (textureView.visibility != targetVis) {
            textureView.visibility = targetVis
        }
        filamentEngine.setActive(shouldRender3D)
    }

    override fun onDetachedFromWindow() {
        filamentEngine.setActive(false)
        super.onDetachedFromWindow()
    }

    fun destroy() {
        if (isDestroyed) return
        isDestroyed = true
        dogPackActive = false
        stageVisible = false
        DogPackCharacterPack.attachRenderBridge(null)
        stageView.destroy()
        filamentEngine.destroy()
    }
}
