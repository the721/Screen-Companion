package com.screencompanions.app.scanner

import android.graphics.Rect
import android.graphics.RectF
import android.view.accessibility.AccessibilityNodeInfo
import com.screencompanions.app.model.PlatformLedge
import com.screencompanions.app.model.ScreenMetrics
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

object ShortcutGeometryExtractor {

    private const val MAX_TREE_DEPTH = 14
    private const val MAX_VISITED_NODES = 260

    fun extractLedges(
        root: AccessibilityNodeInfo?,
        metrics: ScreenMetrics
    ): List<PlatformLedge> {
        if (root == null || metrics.widthPx <= 0 || metrics.heightPx <= 0) {
            return emptyList()
        }

        val density = metrics.density.coerceAtLeast(1f)
        val minCellPx = 42f * density
        val maxCellWidthPx = 114f * density
        val maxCellHeightPx = 146f * density
        val maxWidgetShortcutPx = 112f * density
        val topSafeY = 28f * density
        val bottomSafeY = metrics.floorY + (12f * density)

        val candidates = ArrayList<RawShortcutCandidate>(40)
        val scratchRect = Rect()
        val childScratchRect = Rect()
        var visitedNodes = 0

        fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > MAX_TREE_DEPTH || visitedNodes >= MAX_VISITED_NODES) {
                return
            }
            visitedNodes++
            if (!node.isVisibleToUser) return

            val className = node.className?.toString().orEmpty()
            node.getBoundsInScreen(scratchRect)

            if (isAppWidgetHost(className)) {
                if (scratchRect.width() > maxWidgetShortcutPx ||
                    scratchRect.height() > maxWidgetShortcutPx
                ) {
                    return
                }
            }

            if (node.isClickable && isCandidateShortcutCell(
                    rect = scratchRect,
                    screenWidth = metrics.widthPx,
                    topSafeY = topSafeY,
                    bottomSafeY = bottomSafeY,
                    minCellPx = minCellPx,
                    maxCellWidthPx = maxCellWidthPx,
                    maxCellHeightPx = maxCellHeightPx
                )
            ) {
                val label = extractCleanLabel(node)
                if (!label.equals("Search", ignoreCase = true) &&
                    !label.equals("Voice search", ignoreCase = true) &&
                    !label.equals("More options", ignoreCase = true)
                ) {
                    val visualBounds = computeVisualIconBounds(
                        node = node,
                        cellRect = scratchRect,
                        childScratch = childScratchRect,
                        density = density
                    )
                    candidates.add(RawShortcutCandidate(bounds = visualBounds, label = label))
                }
                return
            }

            val count = node.childCount
            for (i in 0 until count) {
                traverse(node.getChild(i), depth + 1)
            }
        }

        traverse(root, 0)

        if (candidates.isEmpty()) return emptyList()

        val deduplicated = deduplicateOverlapping(candidates, mergeRadiusPx = 28f * density)
        val gridSnapPx = (36f * density).coerceAtLeast(1f)

        return deduplicated
            .sortedWith(
                compareBy<RawShortcutCandidate>(
                    { (it.bounds.top / gridSnapPx).toInt() },
                    { it.bounds.centerX() }
                )
            )
            .map { item ->
                val qX = (item.bounds.centerX() / gridSnapPx).toInt()
                val qY = (item.bounds.top / gridSnapPx).toInt()
                PlatformLedge(
                    id = "icon_${qX}_${qY}",
                    bounds = item.bounds,
                    label = item.label,
                    isFloor = false
                )
            }
    }

    private fun isAppWidgetHost(className: String): Boolean {
        return className == "android.appwidget.AppWidgetHostView" ||
            className.endsWith("LauncherAppWidgetHostView") ||
            className.contains("WidgetHostView")
    }

    private fun isCandidateShortcutCell(
        rect: Rect,
        screenWidth: Int,
        topSafeY: Float,
        bottomSafeY: Float,
        minCellPx: Float,
        maxCellWidthPx: Float,
        maxCellHeightPx: Float
    ): Boolean {
        val w = rect.width().toFloat()
        val h = rect.height().toFloat()
        if (w < minCellPx || w > maxCellWidthPx) return false
        if (h < minCellPx || h > maxCellHeightPx) return false

        val aspect = w / h
        if (aspect < 0.45f || aspect > 1.35f) return false

        if (rect.top < topSafeY || rect.bottom > bottomSafeY) return false

        val visibleLeft = max(0, rect.left)
        val visibleRight = min(screenWidth, rect.right)
        val visibleWidth = (visibleRight - visibleLeft).toFloat()
        return visibleWidth >= w * 0.85f
    }

    private fun computeVisualIconBounds(
        node: AccessibilityNodeInfo,
        cellRect: Rect,
        childScratch: Rect,
        density: Float
    ): RectF {
        val innerImage = findInnerIconImageBounds(node, childScratch, density)
        if (innerImage != null) {
            return RectF(
                innerImage.left + 2f * density,
                innerImage.top + 6f * density,
                innerImage.right - 2f * density,
                innerImage.bottom - 2f * density
            )
        }

        val cellW = cellRect.width().toFloat()
        val cellH = cellRect.height().toFloat()

        // Calibrated from physical One UI grid measurements: squircle is ~54dp inside ~78x102dp cell
        val maxIconSize = min(58f * density, cellW).coerceAtLeast(1f)
        val minIconSize = min(46f * density, maxIconSize)
        val iconSize = (cellW * 0.66f).coerceIn(minIconSize, maxIconSize)

        // Trim top notification-badge headroom (~16.5dp) so paws rest directly on the visual squircle cap
        val topInset = if (cellH > iconSize * 1.15f) {
            ((cellH - iconSize) * 0.46f).coerceIn(15.5f * density, 20f * density)
        } else {
            8f * density
        }

        val centerX = cellRect.exactCenterX()
        val left = centerX - (iconSize * 0.5f)
        val right = centerX + (iconSize * 0.5f)
        val top = min(cellRect.top + topInset, cellRect.bottom - 1f)
        val bottom = max(top + 1f, min(cellRect.bottom.toFloat(), top + iconSize))

        return RectF(left, top, right, bottom)
    }

    private fun findInnerIconImageBounds(
        parent: AccessibilityNodeInfo,
        scratch: Rect,
        density: Float
    ): RectF? {
        val minImgPx = 38f * density
        val maxImgPx = 76f * density
        val count = min(parent.childCount, 6)

        for (i in 0 until count) {
            val child = parent.getChild(i) ?: continue
            if (!child.isVisibleToUser) continue
            val cls = child.className?.toString().orEmpty()
            if (cls.endsWith("ImageView") || cls.contains("IconView")) {
                child.getBoundsInScreen(scratch)
                val w = scratch.width().toFloat()
                val h = scratch.height().toFloat()
                if (w in minImgPx..maxImgPx && h in minImgPx..maxImgPx) {
                    return RectF(scratch)
                }
            }
        }
        return null
    }

    private fun extractCleanLabel(node: AccessibilityNodeInfo): String {
        val raw = node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: node.contentDescription?.toString()?.trim().orEmpty()
        return raw.substringBefore(',').substringBefore('\n').trim().take(28)
    }

    private fun deduplicateOverlapping(
        items: List<RawShortcutCandidate>,
        mergeRadiusPx: Float
    ): List<RawShortcutCandidate> {
        val accepted = ArrayList<RawShortcutCandidate>(items.size)
        for (candidate in items) {
            val cx = candidate.bounds.centerX()
            val cy = candidate.bounds.centerY()
            val duplicateIndex = accepted.indexOfFirst { existing ->
                hypot(
                    (existing.bounds.centerX() - cx).toDouble(),
                    (existing.bounds.centerY() - cy).toDouble()
                ) < mergeRadiusPx
            }
            if (duplicateIndex < 0) {
                accepted.add(candidate)
            } else {
                val existing = accepted[duplicateIndex]
                val candidateArea = candidate.bounds.width() * candidate.bounds.height()
                val existingArea = existing.bounds.width() * existing.bounds.height()
                if (candidateArea < existingArea && candidate.label.isNotEmpty()) {
                    accepted[duplicateIndex] = candidate
                }
            }
        }
        return accepted
    }

    private data class RawShortcutCandidate(
        val bounds: RectF,
        val label: String
    )
}
