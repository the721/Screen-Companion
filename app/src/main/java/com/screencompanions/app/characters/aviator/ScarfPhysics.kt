package com.screencompanions.app.characters.aviator

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

class ScarfPhysics(
    private val nodeCount: Int = 6
) {
    private val nodeX = FloatArray(nodeCount)
    private val nodeY = FloatArray(nodeCount)
    private val prevX = FloatArray(nodeCount)
    private val prevY = FloatArray(nodeCount)

    private val upperX = FloatArray(nodeCount)
    private val upperY = FloatArray(nodeCount)
    private val lowerX = FloatArray(nodeCount)
    private val lowerY = FloatArray(nodeCount)

    private var windPhase: Float = 0f
    private var initialized: Boolean = false

    private val ribbonPath = Path()
    private val shadePath = Path()
    private val highlightPath = Path()
    private val creasePath = Path()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#DC2F2F")
    }

    private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#9B191D")
    }

    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#F46060")
    }

    private val creasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#781115")
    }

    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1C1A19")
    }

    fun reset() {
        initialized = false
        ribbonPath.reset()
        shadePath.reset()
        highlightPath.reset()
        creasePath.reset()
    }

    fun snapToAnchor(anchorX: Float, anchorY: Float, trailingDir: Int, segmentLengthPx: Float) {
        val dir = if (trailingDir >= 0) 1f else -1f
        for (i in 0 until nodeCount) {
            val px = anchorX + dir * i * segmentLengthPx
            val py = anchorY + i * (segmentLengthPx * 0.12f)
            nodeX[i] = px
            nodeY[i] = py
            prevX[i] = px
            prevY[i] = py
        }
        initialized = true
    }

    fun update(
        dt: Float,
        anchorX: Float,
        anchorY: Float,
        trailingDir: Int,
        density: Float,
        scale: Float,
        windStrengthDpPerSec: Float = 44f,
        segmentLengthDp: Float = 4.5f
    ) {
        val unit = density.coerceAtLeast(1f) * scale
        val segLen = (segmentLengthDp * unit).coerceAtLeast(2f)
        val dir = if (trailingDir >= 0) 1f else -1f

        if (!initialized ||
            hypot(
                (anchorX - nodeX[0]).toDouble(),
                (anchorY - nodeY[0]).toDouble()
            ) > segLen * 2.5f
        ) {
            snapToAnchor(anchorX, anchorY, trailingDir, segLen)
            return
        }

        val flutterSpeed = (6.5f + windStrengthDpPerSec * 0.05f).coerceAtMost(16f)
        windPhase = (windPhase + dt * flutterSpeed) % (Math.PI.toFloat() * 20f)

        val steps = if (dt > 0.018f) 2 else 1
        val subDt = dt / steps

        val windPushPx = dir * windStrengthDpPerSec * unit * subDt
        val gentleGravityPx = 13f * unit * subDt

        repeat(steps) {
            nodeX[0] = anchorX
            nodeY[0] = anchorY
            prevX[0] = anchorX
            prevY[0] = anchorY

            for (i in 1 until nodeCount) {
                val vx = (nodeX[i] - prevX[i]) * DAMPING
                val vy = (nodeY[i] - prevY[i]) * DAMPING

                prevX[i] = nodeX[i]
                prevY[i] = nodeY[i]

                val tailFactor = i.toFloat() / (nodeCount - 1).toFloat()
                val wave = sin(windPhase - i * 0.92f) * (2.8f * unit * tailFactor) * (subDt * 10f)
                val gust = (0.85f + 0.25f * cos(windPhase * 0.6f + i * 0.4f))

                nodeX[i] += vx + windPushPx * gust * (0.65f + 0.55f * tailFactor)
                nodeY[i] += vy + gentleGravityPx * (1f - 0.55f * tailFactor) + wave
            }

            repeat(CONSTRAINT_ITERATIONS) {
                nodeX[0] = anchorX
                nodeY[0] = anchorY

                for (i in 0 until nodeCount - 1) {
                    val dx = nodeX[i + 1] - nodeX[i]
                    val dy = nodeY[i + 1] - nodeY[i]
                    val dist = max(0.001f, hypot(dx.toDouble(), dy.toDouble()).toFloat())
                    val diff = (dist - segLen) / dist

                    if (i == 0) {
                        nodeX[1] -= dx * diff
                        nodeY[1] -= dy * diff
                    } else {
                        nodeX[i] += dx * diff * 0.35f
                        nodeY[i] += dy * diff * 0.35f
                        nodeX[i + 1] -= dx * diff * 0.65f
                        nodeY[i + 1] -= dy * diff * 0.65f
                    }
                }
            }
        }
    }

    fun draw(
        canvas: Canvas,
        density: Float,
        scale: Float,
        baseHalfWidthDp: Float = 2.8f
    ) {
        if (!initialized) return
        val unit = density.coerceAtLeast(1f) * scale

        for (i in 0 until nodeCount) {
            val prevIdx = max(0, i - 1)
            val nextIdx = (i + 1).coerceAtMost(nodeCount - 1)
            val tx = nodeX[nextIdx] - nodeX[prevIdx]
            val ty = nodeY[nextIdx] - nodeY[prevIdx]
            val len = max(0.001f, hypot(tx.toDouble(), ty.toDouble()).toFloat())

            val nx = -ty / len
            val ny = tx / len

            val t = i.toFloat() / (nodeCount - 1).toFloat()
            // Organic cloth silhouette: snug at collar knot, billowing fuller toward the swallowtail tip
            val halfW = baseHalfWidthDp * unit * (0.78f + 0.52f * sin(t * 2.35f).coerceAtLeast(0.15f))

            upperX[i] = nodeX[i] + nx * halfW
            upperY[i] = nodeY[i] + ny * halfW
            lowerX[i] = nodeX[i] - nx * halfW
            lowerY[i] = nodeY[i] - ny * halfW
        }

        val last = nodeCount - 1
        val prev = nodeCount - 2
        val tailDx = nodeX[last] - nodeX[prev]
        val tailDy = nodeY[last] - nodeY[prev]
        val tailLen = max(0.001f, hypot(tailDx.toDouble(), tailDy.toDouble()).toFloat())
        val notchX = nodeX[last] - (tailDx / tailLen) * (3.2f * unit)
        val notchY = nodeY[last] - (tailDy / tailLen) * (3.2f * unit)

        // Smooth quadratic Bezier spline along top & bottom edges (zero sharp polygon corners!)
        ribbonPath.reset()
        ribbonPath.moveTo(upperX[0], upperY[0])
        for (i in 1 until last) {
            val midX = (upperX[i] + upperX[i + 1]) * 0.5f
            val midY = (upperY[i] + upperY[i + 1]) * 0.5f
            ribbonPath.quadTo(upperX[i], upperY[i], midX, midY)
        }
        ribbonPath.lineTo(upperX[last], upperY[last])
        ribbonPath.lineTo(notchX, notchY)
        ribbonPath.lineTo(lowerX[last], lowerY[last])
        for (i in last - 1 downTo 1) {
            val midX = (lowerX[i] + lowerX[i - 1]) * 0.5f
            val midY = (lowerY[i] + lowerY[i - 1]) * 0.5f
            ribbonPath.quadTo(lowerX[i], lowerY[i], midX, midY)
        }
        ribbonPath.lineTo(lowerX[0], lowerY[0])
        ribbonPath.close()

        // Cel-shaded lower half cloth fold
        shadePath.reset()
        shadePath.moveTo(nodeX[0], nodeY[0])
        for (i in 1..last) {
            shadePath.lineTo(nodeX[i], nodeY[i])
        }
        shadePath.lineTo(notchX, notchY)
        shadePath.lineTo(lowerX[last], lowerY[last])
        for (i in last - 1 downTo 0) {
            shadePath.lineTo(lowerX[i], lowerY[i])
        }
        shadePath.close()

        // Top highlight ribbon & subtle center cloth crease
        highlightPath.reset()
        highlightPath.moveTo((upperX[0] + nodeX[0]) * 0.5f, (upperY[0] + nodeY[0]) * 0.5f)
        for (i in 1 until last) {
            highlightPath.lineTo((upperX[i] + nodeX[i]) * 0.5f, (upperY[i] + nodeY[i]) * 0.5f)
        }

        creasePath.reset()
        creasePath.moveTo(nodeX[1], nodeY[1])
        for (i in 2 until last) {
            creasePath.lineTo(nodeX[i], nodeY[i])
        }

        outlinePaint.strokeWidth = (1.68f * unit).coerceAtLeast(1.5f)
        highlightPaint.strokeWidth = (1.1f * unit).coerceAtLeast(1.0f)
        creasePaint.strokeWidth = (0.95f * unit).coerceAtLeast(0.85f)

        canvas.drawPath(ribbonPath, fillPaint)
        canvas.drawPath(shadePath, shadePaint)
        canvas.drawPath(highlightPath, highlightPaint)
        canvas.drawPath(creasePath, creasePaint)
        canvas.drawPath(ribbonPath, outlinePaint)
    }

    companion object {
        private const val DAMPING = 0.86f
        private const val CONSTRAINT_ITERATIONS = 3
    }
}
