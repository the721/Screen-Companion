package com.screencompanions.app.characters.dogpack

import android.graphics.Canvas
import com.screencompanions.app.characters.dogpack.filament.DogPack3DRenderBridge
import com.screencompanions.app.engine.ActorSnapshot
import com.screencompanions.app.engine.CharacterManifest
import com.screencompanions.app.engine.CharacterPack
import com.screencompanions.app.engine.CharacterVisualController
import com.screencompanions.app.model.ScreenMetrics
import com.screencompanions.app.model.StageCommand

class DogPackCharacterPack : CharacterPack {

    override val manifest: CharacterManifest = CharacterManifest(
        id = PACK_ID,
        displayName = "Realistic Dog Pack (3D)",
        subtitle = "6 real-time 3D Pixar breeds: Great Danes, Kangal, Pit/Lab, Collie & Chow",
        supportsSpecialEvent = false,
        usesAutonomousControllerLoop = true
    )

    override fun createController(): CharacterVisualController {
        val controller = DogPackVisualController()
        activeController = controller
        sharedRenderBridge?.let { controller.attachRenderBridge(it) }
        return controller
    }

    fun attachRenderBridge(bridge: DogPack3DRenderBridge?) {
        Companion.attachRenderBridge(bridge)
    }

    companion object {
        const val PACK_ID = "realistic_dog_pack"

        @Volatile
        private var sharedRenderBridge: DogPack3DRenderBridge? = null

        @Volatile
        private var activeController: DogPackVisualController? = null

        fun attachRenderBridge(bridge: DogPack3DRenderBridge?) {
            sharedRenderBridge = bridge
            activeController?.attachRenderBridge(bridge)
        }

        fun getRenderBridge(): DogPack3DRenderBridge? = sharedRenderBridge
    }
}

/**
 * Primary [CharacterVisualController] for the V4 real-time 3D Pixar Dog Pack.
 * Drives [DogPack3DController] through Google Filament [DogPack3DRenderBridge] and draws
 * lightweight screen-projected 2D VFX via [DogPackVfxOverlay].
 */
class DogPackVisualController : CharacterVisualController {

    val controller3D = DogPack3DController()

    @Volatile
    private var renderBridge: DogPack3DRenderBridge? = null

    fun attachRenderBridge(bridge: DogPack3DRenderBridge?) {
        if (renderBridge === bridge) return
        renderBridge = bridge
        controller3D.attachRenderBridge(bridge)
    }

    private fun resolveActiveBridge(): DogPack3DRenderBridge? {
        val current = renderBridge
        if (current != null) return current
        val shared = DogPackCharacterPack.getRenderBridge()
        if (shared != null) {
            attachRenderBridge(shared)
            return shared
        }
        return null
    }

    override fun onHiddenReset() {
        controller3D.onHiddenReset()
    }

    override fun handleCustomCommand(
        command: StageCommand,
        metrics: ScreenMetrics,
        scale: Float
    ): Boolean {
        resolveActiveBridge()
        return controller3D.handleCustomCommand(command, metrics, scale)
    }

    override fun update(
        dt: Float,
        snapshot: ActorSnapshot,
        metrics: ScreenMetrics,
        scale: Float
    ) {
        resolveActiveBridge()
        controller3D.update(dt, metrics, scale)
    }

    override fun draw(canvas: Canvas, snapshot: ActorSnapshot, scale: Float, density: Float) {
        resolveActiveBridge()
        controller3D.drawOverlay(canvas, density)
    }
}
