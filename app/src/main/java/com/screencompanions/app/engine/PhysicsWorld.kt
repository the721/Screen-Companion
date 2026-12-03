package com.screencompanions.app.engine

import android.graphics.RectF
import com.screencompanions.app.model.PlatformLedge
import com.screencompanions.app.model.ScreenMetrics
import kotlin.math.abs
import kotlin.random.Random

class PhysicsWorld {

    var metrics: ScreenMetrics = ScreenMetrics()
        private set

    var floorLedge: PlatformLedge = buildFloor(metrics)
        private set

    var elevatedLedges: List<PlatformLedge> = emptyList()
        private set

    val gravityPxPerSec2: Float
        get() = BASE_GRAVITY_DP_PER_SEC2 * metrics.density.coerceAtLeast(1f)

    val maxFallSpeedPxPerSec: Float
        get() = MAX_FALL_SPEED_DP_PER_SEC * metrics.density.coerceAtLeast(1f)

    fun updateMetrics(newMetrics: ScreenMetrics) {
        metrics = newMetrics
        floorLedge = buildFloor(newMetrics)
    }

    fun updateElevatedLedges(ledges: List<PlatformLedge>) {
        elevatedLedges = ledges
    }

    fun findLedgeById(id: String?): PlatformLedge? {
        if (id == null) return null
        if (id == FLOOR_LEDGE_ID) return floorLedge
        return elevatedLedges.firstOrNull { it.id == id }
    }

    fun findMatchingLedgeNear(x: Float, y: Float): PlatformLedge? {
        val tol = 20f * metrics.density
        if (abs(y - floorLedge.topY) <= tol) return floorLedge
        return elevatedLedges.firstOrNull { ledge ->
            abs(ledge.topY - y) <= tol &&
                x >= ledge.bounds.left - tol &&
                x <= ledge.bounds.right + tol
        }
    }

    fun sweepDownwardLanding(x: Float, prevY: Float, newY: Float): PlatformLedge? {
        if (newY < prevY) return null
        val footPad = 6f * metrics.density

        for (ledge in elevatedLedges) {
            if (x in (ledge.bounds.left - footPad)..(ledge.bounds.right + footPad)) {
                if (prevY <= ledge.topY + 4f && newY >= ledge.topY) {
                    return ledge
                }
            }
        }

        if (newY >= floorLedge.topY) {
            return floorLedge
        }
        return null
    }

    fun findObstacleShortcutInFront(x: Float, y: Float, facing: Int): PlatformLedge? {
        if (elevatedLedges.isEmpty()) return null
        val d = metrics.density
        val maxLookAhead = 68f * d

        return elevatedLedges.firstOrNull { ledge ->
            val verticalOverlap = y > ledge.bounds.top + 8f * d && y <= ledge.bounds.bottom + 18f * d
            if (!verticalOverlap) return@firstOrNull false

            if (facing > 0) {
                val dist = ledge.bounds.left - x
                dist in (8f * d)..maxLookAhead
            } else {
                val dist = x - ledge.bounds.right
                dist in (8f * d)..maxLookAhead
            }
        }
    }

    fun pickShortcutForLadder(currentLedgeId: String?, previousLedgeId: String?): PlatformLedge? {
        if (elevatedLedges.isEmpty()) return null
        val d = metrics.density
        val reachable = elevatedLedges.filter { ledge ->
            ledge.id != currentLedgeId &&
                (floorLedge.topY - ledge.topY) >= 85f * d
        }.ifEmpty { elevatedLedges.filter { it.id != currentLedgeId } }

        if (reachable.isEmpty()) return null
        val fresh = reachable.filter { it.id != previousLedgeId }.ifEmpty { reachable }
        return fresh[Random.nextInt(fresh.size)]
    }

    private fun buildFloor(m: ScreenMetrics): PlatformLedge {
        val y = m.floorY
        return PlatformLedge(
            id = FLOOR_LEDGE_ID,
            bounds = RectF(0f, y, m.widthPx.toFloat(), m.heightPx.toFloat()),
            label = "Floor",
            isFloor = true
        )
    }

    companion object {
        const val FLOOR_LEDGE_ID = "__floor__"
        private const val BASE_GRAVITY_DP_PER_SEC2 = 900f
        private const val MAX_FALL_SPEED_DP_PER_SEC = 680f
    }
}
