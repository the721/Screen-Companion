package com.screencompanions.app.characters.aviator

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class ScarfPhysics(
    private val nodeCount: Int = 7
) {
    private val nodeX = FloatArray(nodeCount)
    private val nodeY = FloatArray(nodeCount)
    private val nodeZ = FloatArray(nodeCount)
    private val prevX = FloatArray(nodeCount)
    private val prevY = FloatArray(nodeCount)
    private val prevZ = FloatArray(nodeCount)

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
    private val shaderMatrix = Matrix()

    private val clothShader = LinearGradient(
        0f, -1f, 0f, 1f,
        intArrayOf(
            Color.parseColor("#F45A5A"),
            Color.parseColor("#DC2828"),
            Color.parseColor("#8F1418")
        ),
        floatArrayOf(0f, 0.48f, 1f),
        Shader.TileMode.CLAMP
    )

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = clothShader
    }

    private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(68, 92, 10, 14)
    }

    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(170, 255, 165, 165)
    }

    private val creasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(120, 102, 14, 18)
    }

    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#231C19")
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
            nodeZ[i] = 0f
            prevX[i] = px
            prevY[i] = py
            prevZ[i] = 0f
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
        segmentLengthDp: Float = 4.5f,
        trailingZ: Float = 0f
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

        val flutterSpeed = (6.8f + windStrengthDpPerSec * 0.052f).coerceAtMost(16.5f)
        windPhase = (windPhase + dt * flutterSpeed) % (Math.PI.toFloat() * 20f)

        val steps = if (dt > 0.018f) 2 else 1
        val subDt = dt / steps

        val windPushPx = dir * windStrengthDpPerSec * unit * subDt
        val windPushZ = trailingZ * windStrengthDpPerSec * 0.45f * unit * subDt
        val gentleGravityPx = 13f * unit * subDt

        repeat(steps) {
            nodeX[0] = anchorX
            nodeY[0] = anchorY
            nodeZ[0] = 0f
            prevX[0] = anchorX
            prevY[0] = anchorY
            prevZ[0] = 0f

            for (i in 1 until nodeCount) {
                val vx = (nodeX[i] - prevX[i]) * DAMPING
                val vy = (nodeY[i] - prevY[i]) * DAMPING
                val vz = (nodeZ[i] - prevZ[i]) * DAMPING

                prevX[i] = nodeX[i]
                prevY[i] = nodeY[i]
                prevZ[i] = nodeZ[i]

                val tailFactor = i.toFloat() / (nodeCount - 1).toFloat()
                val waveY = sin(windPhase - i * 0.92f) * (2.8f * unit * tailFactor) * (subDt * 10f)
                val waveZ = cos(windPhase * 0.85f - i * 0.78f) * (2.2f * unit * tailFactor) * (subDt * 10f)
                val gust = (0.85f + 0.25f * cos(windPhase * 0.6f + i * 0.4f))

                nodeX[i] += vx + windPushPx * gust * (0.65f + 0.55f * tailFactor)
                nodeY[i] += vy + gentleGravityPx * (1f - 0.55f * tailFactor) + waveY
                nodeZ[i] += vz + windPushZ * (0.5f + 0.5f * tailFactor) + waveZ
            }

            repeat(CONSTRAINT_ITERATIONS) {
                nodeX[0] = anchorX
                nodeY[0] = anchorY
                nodeZ[0] = 0f

                for (i in 0 until nodeCount - 1) {
                    val dx = nodeX[i + 1] - nodeX[i]
                    val dy = nodeY[i + 1] - nodeY[i]
                    val dz = nodeZ[i + 1] - nodeZ[i]
                    val dist = max(0.001f, hypot(hypot(dx.toDouble(), dy.toDouble()), dz.toDouble()).toFloat())
                    val diff = (dist - segLen) / dist

                    if (i == 0) {
                        nodeX[1] -= dx * diff
                        nodeY[1] -= dy * diff
                        nodeZ[1] -= dz * diff
                    } else {
                        nodeX[i] += dx * diff * 0.35f
                        nodeY[i] += dy * diff * 0.35f
                        nodeZ[i] += dz * diff * 0.35f
                        nodeX[i + 1] -= dx * diff * 0.65f
                        nodeY[i + 1] -= dy * diff * 0.65f
                        nodeZ[i + 1] -= dz * diff * 0.65f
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

        var minY = nodeY[0]
        var maxY = nodeY[0]
        var avgX = 0f

        for (i in 0 until nodeCount) {
            val prevIdx = max(0, i - 1)
            val nextIdx = (i + 1).coerceAtMost(nodeCount - 1)
            val tx = nodeX[nextIdx] - nodeX[prevIdx]
            val ty = nodeY[nextIdx] - nodeY[prevIdx]
            val len = max(0.001f, hypot(tx.toDouble(), ty.toDouble()).toFloat())

            val nx = -ty / len
            val ny = tx / len

            val t = i.toFloat() / (nodeCount - 1).toFloat()
            // Subtle 3D cloth twist + foreshortening along Z
            val twistMod = 0.86f + 0.14f * cos(windPhase * 0.7f - i * 0.65f)
            val zScale = (1f + nodeZ[i] / (110f * unit)).coerceIn(0.84f, 1.18f)
            val halfW = baseHalfWidthDp * unit * (0.78f + 0.52f * sin(t * 2.35f).coerceAtLeast(0.15f)) * twistMod * zScale

            upperX[i] = nodeX[i] + nx * halfW
            upperY[i] = nodeY[i] + ny * halfW
            lowerX[i] = nodeX[i] - nx * halfW
            lowerY[i] = nodeY[i] - ny * halfW

            minY = min(minY, min(upperY[i], lowerY[i]))
            maxY = max(maxY, max(upperY[i], lowerY[i]))
            avgX += nodeX[i]
        }
        avgX /= nodeCount.toFloat()

        val last = nodeCount - 1
        val prev = nodeCount - 2
        val tailDx = nodeX[last] - nodeX[prev]
        val tailDy = nodeY[last] - nodeY[prev]
        val tailLen = max(0.001f, hypot(tailDx.toDouble(), tailDy.toDouble()).toFloat())
        val notchX = nodeX[last] - (tailDx / tailLen) * (3.2f * unit)
        val notchY = nodeY[last] - (tailDy / tailLen) * (3.2f * unit)

        // Smooth quadratic Bezier spline along top & bottom edges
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

        // Volumetric vertical cloth shading across ribbon span
        val halfSpan = ((maxY - minY) * 0.5f).coerceAtLeast(2f * unit)
        val midY = (minY + maxY) * 0.5f
        shaderMatrix.reset()
        shaderMatrix.postScale(1f, halfSpan)
        shaderMatrix.postTranslate(avgX, midY)
        clothShader.setLocalMatrix(shaderMatrix)

        // Lower half cloth fold shadow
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

        outlinePaint.strokeWidth = (1.62f * unit).coerceAtLeast(1.45f)
        highlightPaint.strokeWidth = (1.05f * unit).coerceAtLeast(0.95f)
        creasePaint.strokeWidth = (0.90f * unit).coerceAtLeast(0.80f)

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
