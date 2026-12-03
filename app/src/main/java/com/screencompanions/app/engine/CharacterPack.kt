package com.screencompanions.app.engine

import android.graphics.Canvas
import com.screencompanions.app.model.GroundActivityType
import com.screencompanions.app.model.PlatformLedge
import com.screencompanions.app.model.ScreenMetrics
import org.json.JSONObject

enum class CompanionState {
    IDLE,
    WALK,
    FETCH_LADDER,
    CARRY_LADDER,
    CLIMB_LADDER,
    DROP_DOWN,
    WAVE,
    GROUND_ACTIVITY,
    SPECIAL_EVENT,
    CONVERTIBLE_EVENT,
    EXITING
}

data class CharacterManifest(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val widthDp: Float = 44f,
    val heightDp: Float = 48f,
    val walkSpeedDpPerSec: Float = 58f,
    val climbSpeedDpPerSec: Float = 54f,
    val idleWeight: Float = 0.22f,
    val walkWeight: Float = 0.26f,
    val ladderIconWeight: Float = 0.24f,
    val waveWeight: Float = 0.12f,
    val activityWeight: Float = 0.16f,
    val supportsSpecialEvent: Boolean = false,
    val specialEventLabel: String = ""
) {
    companion object {
        fun fromJson(jsonString: String): CharacterManifest {
            val obj = JSONObject(jsonString)
            return CharacterManifest(
                id = obj.getString("id"),
                displayName = obj.getString("displayName"),
                subtitle = obj.optString("subtitle", ""),
                widthDp = obj.optDouble("widthDp", 44.0).toFloat(),
                heightDp = obj.optDouble("heightDp", 48.0).toFloat(),
                walkSpeedDpPerSec = obj.optDouble("walkSpeedDpPerSec", 58.0).toFloat(),
                climbSpeedDpPerSec = obj.optDouble("climbSpeedDpPerSec", 54.0).toFloat(),
                idleWeight = obj.optDouble("idleWeight", 0.22).toFloat(),
                walkWeight = obj.optDouble("walkWeight", 0.26).toFloat(),
                ladderIconWeight = obj.optDouble("ladderIconWeight", 0.24).toFloat(),
                waveWeight = obj.optDouble("waveWeight", 0.12).toFloat(),
                activityWeight = obj.optDouble("activityWeight", 0.16).toFloat(),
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
    val isGrounded: Boolean,
    val activityType: GroundActivityType = GroundActivityType.NONE,
    val ladderInfo: LadderRenderInfo? = null
)

interface SpecialEventController {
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

    fun onHiddenReset() {}

    fun update(dt: Float, snapshot: ActorSnapshot, metrics: ScreenMetrics, scale: Float)

    fun draw(canvas: Canvas, snapshot: ActorSnapshot, scale: Float, density: Float)

    fun needsHighFrameRate(snapshot: ActorSnapshot): Boolean = true
}

interface CharacterPack {
    val manifest: CharacterManifest
    fun createController(): CharacterVisualController
}
