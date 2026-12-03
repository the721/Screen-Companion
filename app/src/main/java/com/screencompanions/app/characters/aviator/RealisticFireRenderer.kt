package com.screencompanions.app.characters.aviator

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * Zero-allocation procedural realistic fire renderer (minSdk 29 safe, no cartoon ink outlines).
 * Combines overlapping soft multi-stop RadialGradient plasma tongues, incandescent white-hot
 * inner core, pulsing amber hearth light, rising sparks/embers, and rising wispy heat smoke.
 */
class RealisticFireRenderer {

    private val shaderMatrix = Matrix()

    private val corePlasmaShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.argb(245, 255, 254, 240),
            Color.argb(215, 255, 232, 128),
            Color.argb(120, 255, 160, 42),
            Color.argb(0, 255, 95, 10)
        ),
        floatArrayOf(0f, 0.32f, 0.68f, 1f),
        Shader.TileMode.CLAMP
    )

    private val outerFlameShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.argb(215, 255, 190, 62),
            Color.argb(175, 255, 108, 18),
            Color.argb(95, 214, 44, 6),
            Color.argb(0, 145, 20, 2)
        ),
        floatArrayOf(0f, 0.36f, 0.72f, 1f),
        Shader.TileMode.CLAMP
    )

    private val smokeWispShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.argb(92, 224, 228, 236),
            Color.argb(46, 204, 212, 224),
            Color.argb(0, 180, 190, 206)
        ),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP
    )

    private val emberGlowShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.argb(245, 255, 244, 180),
            Color.argb(170, 255, 145, 32),
            Color.argb(0, 220, 60, 0)
        ),
        floatArrayOf(0f, 0.48f, 1f),
        Shader.TileMode.CLAMP
    )

    private val hearthHaloShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.argb(130, 255, 215, 105),
            Color.argb(66, 255, 128, 28),
            Color.argb(22, 220, 64, 8),
            Color.argb(0, 190, 42, 0)
        ),
        floatArrayOf(0f, 0.38f, 0.72f, 1f),
        Shader.TileMode.CLAMP
    )

    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = corePlasmaShader
    }
    private val outerFlamePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = outerFlameShader
    }
    private val smokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = smokeWispShader
    }
    private val emberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = emberGlowShader
    }
    private val hearthHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = hearthHaloShader
    }

    // Particle pools for turbulent rising sparks & detached flame licks
    private val flamePhase = FloatArray(FLAME_TONGUE_COUNT) { it / FLAME_TONGUE_COUNT.toFloat() }
    private val flameSeed = FloatArray(FLAME_TONGUE_COUNT) { (it * 1.73f) % 6.28f }
    private val emberAge = FloatArray(EMBER_COUNT) { it / EMBER_COUNT.toFloat() }
    private val emberDrift = FloatArray(EMBER_COUNT) { ((it % 5) - 2f) * 0.45f }

    fun reset() {
        for (i in 0 until FLAME_TONGUE_COUNT) {
            flamePhase[i] = i / FLAME_TONGUE_COUNT.toFloat()
        }
        for (i in 0 until EMBER_COUNT) {
            emberAge[i] = i / EMBER_COUNT.toFloat()
        }
    }

    fun update(dt: Float, intensity: Float) {
        val rate = 0.85f + intensity.coerceIn(0f, 1f) * 1.1f
        for (i in 0 until FLAME_TONGUE_COUNT) {
            flamePhase[i] = (flamePhase[i] + dt * (1.25f + (i % 4) * 0.25f) * rate) % 1f
        }
        for (i in 0 until EMBER_COUNT) {
            emberAge[i] = (emberAge[i] + dt * (0.65f + (i % 3) * 0.22f)) % 1f
            if (emberAge[i] < dt * 0.9f) {
                emberDrift[i] = (Random.nextFloat() - 0.5f) * 2.2f
            }
        }
    }

    fun drawFire(
        canvas: Canvas,
        cx: Float,
        baseY: Float,
        u: Float,
        flameIntensity: Float,
        emberGlow: Float,
        smokeIntensity: Float,
        clockSec: Float
    ) {
        val f = flameIntensity.coerceIn(0f, 1.2f)
        val emb = emberGlow.coerceIn(0f, 1f)

        // 1. Warm volumetric ambient firelight halo
        if (f > 0.03f || emb > 0.05f) {
            val haloStrength = max(f.coerceAtMost(1f), emb * 0.45f)
            val pulse = 1f + sin(clockSec * 11.4f) * 0.07f + cos(clockSec * 19.2f) * 0.04f
            drawShaderOval(
                canvas = canvas,
                paint = hearthHaloPaint,
                shader = hearthHaloShader,
                cx = cx,
                cy = baseY - 9.5f * u,
                rx = 38f * u * haloStrength * pulse,
                ry = 28f * u * haloStrength * pulse,
                alpha = (haloStrength * 225f).toInt()
            )
        }

        // 2. Glowing coal bed across stick base
        if (emb > 0.04f) {
            for (c in -2..2) {
                val cPulse = 0.85f + 0.15f * sin(clockSec * 8.5f + c * 1.7f)
                drawShaderOval(
                    canvas = canvas,
                    paint = emberPaint,
                    shader = emberGlowShader,
                    cx = cx + c * 2.6f * u,
                    cy = baseY - 0.8f * u,
                    rx = 3.2f * u * emb * cPulse,
                    ry = 1.9f * u * emb * cPulse,
                    alpha = (emb * 230f).toInt()
                )
            }
        }

        // 3. Soft turbulent multi-tongue plasma flames (NO outlines)
        if (f > 0.03f) {
            val flameH = (23.5f + sin(clockSec * 13.7f) * 2.8f + cos(clockSec * 21.3f) * 1.5f) * u * f

            // Outer deep orange-amber enveloping plumes
            for (i in 0 until FLAME_TONGUE_COUNT) {
                val ph = (flamePhase[i] + clockSec * 0.18f) % 1f
                val seed = flameSeed[i]
                val rise = ph * flameH * 0.92f
                val swirl = sin(clockSec * 7.8f + seed + ph * 4.5f) * (2.6f + ph * 2.2f) * u * f
                val baseSpread = ((i % 5) - 2f) * 2.2f * u * f * (1f - ph * 0.65f)
                val lx = cx + baseSpread + swirl
                val ly = baseY - 2.6f * u - rise
                val taper = (1f - ph * 0.72f).coerceAtLeast(0.22f)
                val rx = (5.4f - (i % 3) * 0.9f) * u * f * taper
                val ry = (9.2f - (i % 3) * 1.2f) * u * f * taper
                val alpha = ((1f - ph * ph) * 210f * f.coerceAtMost(1f)).toInt()

                drawShaderOval(canvas, outerFlamePaint, outerFlameShader, lx, ly, rx, ry, alpha)
            }

            // White-hot incandescent lower flame heart
            for (k in -1..1) {
                val sway = sin(clockSec * 14.5f + k * 2.1f) * 1.2f * u * f
                drawShaderOval(
                    canvas = canvas,
                    paint = corePaint,
                    shader = corePlasmaShader,
                    cx = cx + k * 2.1f * u * f + sway,
                    cy = baseY - (5.2f + (1 - kotlin.math.abs(k)) * 2.6f) * u * f,
                    rx = (4.2f - kotlin.math.abs(k) * 0.8f) * u * f,
                    ry = (6.8f - kotlin.math.abs(k) * 1.1f) * u * f,
                    alpha = (235f * f.coerceAtMost(1f)).toInt()
                )
            }

            // 4. Glowing rising sparks/embers
            for (e in 0 until EMBER_COUNT) {
                val age = emberAge[e]
                val ex = cx + sin(clockSec * 4.2f + e * 1.9f) * 6.5f * u + emberDrift[e] * age * 9f * u
                val ey = baseY - 7f * u - age * (34f * u * f.coerceIn(0.45f, 1.1f))
                val er = (1.9f * (1f - age * 0.65f)).coerceAtLeast(0.55f) * u
                drawShaderOval(
                    canvas = canvas,
                    paint = emberPaint,
                    shader = emberGlowShader,
                    cx = ex,
                    cy = ey,
                    rx = er * 2.4f,
                    ry = er * 2.4f,
                    alpha = ((1f - age) * 225f * f.coerceAtMost(1f)).toInt()
                )
            }
        }

        // 5. Soft translucent billowing heat-haze smoke wisps
        if (smokeIntensity > 0.03f) {
            val sm = smokeIntensity.coerceIn(0f, 1f)
            for (s in 0 until SMOKE_COUNT) {
                val ph = (clockSec * 0.42f + s / SMOKE_COUNT.toFloat()) % 1f
                val driftX = sin(clockSec * 1.9f + s * 1.7f) * (3.2f + ph * 4.5f) * u
                val sx = cx + driftX
                val sy = baseY - (8f + ph * 34f) * u
                val sr = (4.0f + ph * 6.8f) * u
                drawShaderOval(
                    canvas = canvas,
                    paint = smokePaint,
                    shader = smokeWispShader,
                    cx = sx,
                    cy = sy,
                    rx = sr,
                    ry = sr * 0.82f,
                    alpha = ((1f - ph) * sm * 155f).toInt()
                )
            }
        }
    }

    private fun drawShaderOval(
        canvas: Canvas,
        paint: Paint,
        shader: RadialGradient,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        alpha: Int
    ) {
        val safeRx = max(1f, rx)
        val safeRy = max(1f, ry)
        val clampedAlpha = alpha.coerceIn(0, 255)
        if (clampedAlpha <= 1) return
        shaderMatrix.reset()
        shaderMatrix.postScale(safeRx, safeRy)
        shaderMatrix.postTranslate(cx, cy)
        shader.setLocalMatrix(shaderMatrix)
        paint.alpha = clampedAlpha
        canvas.drawOval(cx - safeRx, cy - safeRy, cx + safeRx, cy + safeRy, paint)
    }

    companion object {
        private const val FLAME_TONGUE_COUNT = 16
        private const val EMBER_COUNT = 10
        private const val SMOKE_COUNT = 6
    }
}
