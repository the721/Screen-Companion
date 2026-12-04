package com.screencompanions.app.model

import android.graphics.RectF

data class PlatformLedge(
    val id: String,
    val bounds: RectF,
    val label: String = "",
    val isFloor: Boolean = false
) {
    val width: Float get() = bounds.width()
    val centerX: Float get() = bounds.centerX()
    val topY: Float get() = bounds.top
}

data class ScreenMetrics(
    val widthPx: Int = 1080,
    val heightPx: Int = 2340,
    val bottomInsetPx: Int = 48,
    val density: Float = 3f
) {
    val floorY: Float
        get() = (heightPx - bottomInsetPx.coerceAtLeast(0)).toFloat()
}

enum class VisibilityState(
    val shouldRender: Boolean,
    val allowGracefulExit: Boolean,
    val statusLabel: String
) {
    ACTIVE_HOME(
        shouldRender = true,
        allowGracefulExit = false,
        statusLabel = "Active on Home Screen (Icon Ledges Live)"
    ),
    ACTIVE_APP(
        shouldRender = true,
        allowGracefulExit = false,
        statusLabel = "Active Over App (Floor & Edges Mode)"
    ),
    PAUSED_LOCKED(
        shouldRender = false,
        allowGracefulExit = false,
        statusLabel = "Asleep — Screen Off or Locked"
    ),
    PAUSED_FULLSCREEN(
        shouldRender = false,
        allowGracefulExit = true,
        statusLabel = "Hidden — Full-Screen App Active"
    ),
    PAUSED_VIDEO(
        shouldRender = false,
        allowGracefulExit = true,
        statusLabel = "Hidden — Video Playback Detected"
    ),
    PAUSED_QUIET_APP(
        shouldRender = false,
        allowGracefulExit = true,
        statusLabel = "Hidden — Quiet App Rule"
    ),
    PAUSED_MANUAL(
        shouldRender = false,
        allowGracefulExit = true,
        statusLabel = "Paused Manually"
    )
}

enum class GroundActivityType {
    NONE,
    CAMPFIRE,
    READING_LAMP,
    BASKETBALL,
    BICYCLE,
    BONK_FALL
}

/**
 * All major 60s+ animations managed by the non-repeating scheduler.
 * CharacterActor guarantees the same MajorSceneType never plays twice in a row.
 */
enum class MajorSceneType {
    RED_BIPLANE,
    RED_CONVERTIBLE,
    PLANE_BUILDER_STORY,
    RUNWAY_FLIGHT,
    ICON_VILLAGE_STORY,
    WINTER_ICE_CLIMB,
    WILDERNESS_MOUNTAIN,
    CRACK_REPAIR_SCAFFOLD,
    LADDER_SHORTCUT,
    CAMPFIRE,
    READING_LAMP,
    BASKETBALL,
    BICYCLE,
    BONK_FALL
}

sealed interface StageCommand {
    val requireHomeScreen: Boolean

    data class TriggerWave(override val requireHomeScreen: Boolean = true) : StageCommand
    data class TriggerBiplane(override val requireHomeScreen: Boolean = true) : StageCommand
    data class TriggerConvertible(override val requireHomeScreen: Boolean = true) : StageCommand
    data class TriggerPlaneStory(override val requireHomeScreen: Boolean = true) : StageCommand
    data class TriggerRunwayFlight(override val requireHomeScreen: Boolean = true) : StageCommand
    data class TriggerIconVillageStory(override val requireHomeScreen: Boolean = true) : StageCommand
    data class TriggerWinterIceClimb(override val requireHomeScreen: Boolean = true) : StageCommand
    data class TriggerWildernessMountain(override val requireHomeScreen: Boolean = true) : StageCommand
    data class TriggerCrackRepairScaffold(override val requireHomeScreen: Boolean = true) : StageCommand
    data class TriggerDogPackAll(override val requireHomeScreen: Boolean = true) : StageCommand
    data class ClimbIconWithLadder(override val requireHomeScreen: Boolean = true) : StageCommand
    data class TriggerActivity(
        val activity: GroundActivityType,
        override val requireHomeScreen: Boolean = true
    ) : StageCommand
}

data class StageCommandEnvelope(
    val id: Long,
    val command: StageCommand
)
