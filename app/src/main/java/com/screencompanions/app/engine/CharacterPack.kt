package com.screencompanions.app.engine

import android.graphics.Canvas
import com.screencompanions.app.model.GroundActivityType
import com.screencompanions.app.model.PlatformLedge
import com.screencompanions.app.model.ScreenMetrics
import com.screencompanions.app.model.StageCommand
import org.json.JSONObject

enum class CompanionState {
    IDLE,
    WALK,
    FETCH_LADDER,
    CARRY_LADDER,
    CLIMB_LADDER,
    PERCH_SHORTCUT,
    DROP_DOWN,
    WAVE,
    GROUND_ACTIVITY,
    SPECIAL_EVENT,
    CONVERTIBLE_EVENT,
    PLANE_STORY_EVENT,
    RUNWAY_FLIGHT_EVENT,
    CAMPFIRE_STORY_EVENT,
    ICON_VILLAGE_STORY_EVENT,
    WINTER_ICE_CLIMB_EVENT,
    WILDERNESS_MOUNTAIN_EVENT,
    CRACK_REPAIR_SCAFFOLD_EVENT,
    EXITING
}

data class CharacterManifest(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val widthDp: Float = 46f,
    val heightDp: Float = 50f,
    val walkSpeedDpPerSec: Float = 56f,
    val climbSpeedDpPerSec: Float = 52f,
    val idleWeight: Float = 0.38f,
    val walkWeight: Float = 0.46f,
    val waveWeight: Float = 0.16f,
    val supportsSpecialEvent: Boolean = false,
    val specialEventLabel: String = "",
    val usesAutonomousControllerLoop: Boolean = false
) {
    companion object {
        fun fromJson(jsonString: String): CharacterManifest {
            val obj = JSONObject(jsonString)
            return CharacterManifest(
                id = obj.getString("id"),
                displayName = obj.getString("displayName"),
                subtitle = obj.optString("subtitle", ""),
                widthDp = obj.optDouble("widthDp", 46.0).toFloat(),
                heightDp = obj.optDouble("heightDp", 50.0).toFloat(),
                walkSpeedDpPerSec = obj.optDouble("walkSpeedDpPerSec", 56.0).toFloat(),
                climbSpeedDpPerSec = obj.optDouble("climbSpeedDpPerSec", 52.0).toFloat(),
                idleWeight = obj.optDouble("idleWeight", 0.38).toFloat(),
                walkWeight = obj.optDouble("walkWeight", 0.46).toFloat(),
                waveWeight = obj.optDouble("waveWeight", 0.16).toFloat(),
                supportsSpecialEvent = obj.optBoolean("supportsSpecialEvent", false),
                specialEventLabel = obj.optString("specialEventLabel", "")
            )
        }
    }
}

data class LadderRenderInfo(
    val baseX: Float,
    val baseY: Float,
    val topX: Float,
    val topY: Float,
    val isCarried: Boolean
)

data class ActorSnapshot(
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
    val facing: Int,
    val state: CompanionState,
    val stateTimeSec: Float,
    val stateDurationSec: Float,
    val isGrounded: Boolean,
    val activityType: GroundActivityType = GroundActivityType.NONE,
    val ladderInfo: LadderRenderInfo? = null
)

interface SpecialEventController {
    val supportsPauseAndResume: Boolean
        get() = false

    fun isPausedForResume(): Boolean = false

    fun onPauseForAppSwitch() {}

    fun onResumeOnHomeScreen(
        metrics: ScreenMetrics,
        ledges: List<PlatformLedge>,
        scale: Float
    ) {}

    fun forceReset() {}

    fun start(
        exitSide: Int,
        metrics: ScreenMetrics,
        ledges: List<PlatformLedge>,
        scale: Float
    )

    fun update(dt: Float, metrics: ScreenMetrics): Boolean

    fun draw(canvas: Canvas, metrics: ScreenMetrics, scale: Float)

    val reEntrySide: Int
}

interface CharacterVisualController {
    val specialEvent: SpecialEventController?
        get() = null

    val convertibleEvent: SpecialEventController?
        get() = null

    val planeStoryEvent: SpecialEventController?
        get() = null

    val runwayFlightEvent: SpecialEventController?
        get() = null

    val campfireStoryEvent: SpecialEventController?
        get() = null

    val iconVillageStoryEvent: SpecialEventController?
        get() = null

    val winterIceClimbEvent: SpecialEventController?
        get() = null

    val wildernessMountainEvent: SpecialEventController?
        get() = null

    val crackRepairScaffoldEvent: SpecialEventController?
        get() = null

    fun handleCustomCommand(
        command: StageCommand,
        metrics: ScreenMetrics,
        scale: Float
    ): Boolean = false

    fun onHiddenReset() {}

    fun update(dt: Float, snapshot: ActorSnapshot, metrics: ScreenMetrics, scale: Float)

    fun draw(canvas: Canvas, snapshot: ActorSnapshot, scale: Float, density: Float)

    fun needsHighFrameRate(snapshot: ActorSnapshot): Boolean = true
}

interface CharacterPack {
    val manifest: CharacterManifest
    fun createController(): CharacterVisualController
}
