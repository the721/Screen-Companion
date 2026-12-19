package com.screencompanions.app.characters.dogpack

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.screencompanions.app.characters.dogpack.filament.DogPack3DRenderBridge
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Lightweight, allocation-free 2D Pixar-style VFX overlay rendered cleanly over the
 * 3D Filament dog pack layer using exact 3D-to-2D bone/world projections from
 * [DogPack3DRenderBridge].
 */
class DogPackVfxOverlay {

    private enum class ParticleKind {
        DUST_PUFF,
        DIRT_CRUMB,
        SHAKE_SPARKLE,
        SLEEP_ZZZ,
        HOWL_NOTE,
        BARK_RING,
        EXCITE_SPARK
    }

    private class Particle {
        var active: Boolean = false
        var kind: ParticleKind = ParticleKind.DUST_PUFF
        var worldX: Float = 0f
        var worldY: Float = 0f
        var worldZ: Float = 0f
        var vx: Float = 0f
        var vy: Float = 0f
        var vz: Float = 0f
        var age: Float = 0f
        var maxAge: Float = 1f
        var baseRadiusDp: Float = 8f
        var rotationDeg: Float = 0f
        var spinDegPerSec: Float = 0f
        var variant: Int = 0
        var dirSign: Float = 1f
        var color: Int = Color.WHITE
    }

    private class PeeStreamState {
        var active: Boolean = false
        var breedId: String = ""
        var fallbackWorldX: Float = 0f
        var fallbackWorldY: Float = 0f
        var fallbackWorldZ: Float = 0f
        var targetWorldX: Float = 0f
        var targetWorldZ: Float = 0f
        var progress: Float = 0f
        var flowStrength: Float = 0f
        var phaseSec: Float = 0f
    }

    private class PeePuddleState {
        var active: Boolean = false
        var worldX: Float = 0f
        var worldZ: Float = 0f
        var radiusMeters: Float = 0.04f
        var targetRadiusMeters: Float = 0.16f
        var alpha: Float = 0f
        var lifeSec: Float = 0f
        var seed: Float = 0f
    }

    private class GlassBoopMark {
        var active: Boolean = false
        var screenX: Float = 0f
        var screenY: Float = 0f
        var scalePx: Float = 42f
        var ageSec: Float = 0f
        var maxAgeSec: Float = 8.5f
        var lickProgress: Float = 0f
        var lickDirSign: Float = 1f
        var hasLickStreak: Boolean = true
    }

    private class DizzyHaloState {
        var active: Boolean = false
        var breedId: String = ""
        var fallbackWorldX: Float = 0f
        var fallbackWorldY: Float = 0f
        var fallbackWorldZ: Float = 0f
        var alpha: Float = 0f
        var orbitRad: Float = 0f
        var remainingSec: Float = 0f
    }

    private val particles = Array(MAX_PARTICLES) { Particle() }
    private val peeStreams = Array(MAX_PEE_STREAMS) { PeeStreamState() }
    private val peePuddles = Array(MAX_PEE_PUDDLES) { PeePuddleState() }
    private val glassMarks = Array(MAX_GLASS_MARKS) { GlassBoopMark() }
    private val dizzyHalos = Array(MAX_DIZZY_HALOS) { DizzyHaloState() }

    private var floorWorldY: Float = 0f
    private var simClockSec: Float = 0f

    // Reusable Paints & Paths (zero allocation inside draw!)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val textStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        textAlign = Paint.Align.CENTER
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val scratchPath = Path()
    private val scratchRect = RectF()

    fun reset() {
        simClockSec = 0f
        for (p in particles) p.active = false
        for (s in peeStreams) s.active = false
        for (p in peePuddles) p.active = false
        for (m in glassMarks) m.active = false
        for (h in dizzyHalos) h.active = false
    }

    fun setFloorWorldY(y: Float) {
        floorWorldY = y
    }

    fun update(dt: Float) {
        val cdt = dt.coerceIn(0f, 0.05f)
        simClockSec += cdt

        for (i in particles.indices) {
            val p = particles[i]
            if (!p.active) continue
            p.age += cdt
            if (p.age >= p.maxAge) {
                p.active = false
                continue
            }
            when (p.kind) {
                ParticleKind.DIRT_CRUMB -> {
                    p.vy -= 4.2f * cdt
                    p.worldX += p.vx * cdt
                    p.worldY += p.vy * cdt
                    p.worldZ += p.vz * cdt
                    if (p.worldY < floorWorldY) {
                        p.worldY = floorWorldY
                        p.vx *= 0.45f
                        p.vy = -p.vy * 0.22f
                        p.vz *= 0.45f
                    }
                    p.rotationDeg += p.spinDegPerSec * cdt
                }
                ParticleKind.DUST_PUFF -> {
                    p.vx *= (1f - 2.6f * cdt).coerceAtLeast(0.5f)
                    p.vz *= (1f - 2.6f * cdt).coerceAtLeast(0.5f)
                    p.worldX += p.vx * cdt
                    p.worldY += p.vy * cdt
                    p.worldZ += p.vz * cdt
                    p.rotationDeg += p.spinDegPerSec * cdt
                }
                ParticleKind.SLEEP_ZZZ,
                ParticleKind.HOWL_NOTE -> {
                    p.worldX += (p.vx + sin((simClockSec * 3.2f + p.variant).toDouble()).toFloat() * 0.08f) * cdt
                    p.worldY += p.vy * cdt
                    p.worldZ += p.vz * cdt
                }
                ParticleKind.SHAKE_SPARKLE,
                ParticleKind.EXCITE_SPARK -> {
                    p.vy -= 1.2f * cdt
                    p.worldX += p.vx * cdt
                    p.worldY += p.vy * cdt
                    p.worldZ += p.vz * cdt
                    p.rotationDeg += p.spinDegPerSec * cdt
                }
                ParticleKind.BARK_RING -> {
                    p.worldX += p.vx * cdt
                    p.worldY += p.vy * cdt
                    p.worldZ += p.vz * cdt
                }
            }
        }

        for (i in peeStreams.indices) {
            val s = peeStreams[i]
            if (!s.active) continue
            s.phaseSec += cdt
            if (s.flowStrength <= 0.01f) {
                s.active = false
            }
        }

        for (i in peePuddles.indices) {
            val p = peePuddles[i]
            if (!p.active) continue
            p.lifeSec += cdt
            p.radiusMeters += (p.targetRadiusMeters - p.radiusMeters) * min(1f, cdt * 3.5f)
            if (p.lifeSec > 18f) {
                p.alpha = max(0f, p.alpha - cdt * 0.055f)
                if (p.alpha <= 0.01f) p.active = false
            }
        }

        for (i in glassMarks.indices) {
            val m = glassMarks[i]
            if (!m.active) continue
            m.ageSec += cdt
            if (m.hasLickStreak) {
                m.lickProgress = min(1f, m.lickProgress + cdt * 1.45f)
            }
            if (m.ageSec >= m.maxAgeSec) {
                m.active = false
            }
        }

        for (i in dizzyHalos.indices) {
            val h = dizzyHalos[i]
            if (!h.active) continue
            h.orbitRad += cdt * 6.4f
            h.remainingSec -= cdt
            if (h.remainingSec <= 0f) {
                h.alpha = max(0f, h.alpha - cdt * 2.8f)
                if (h.alpha <= 0.01f) h.active = false
            } else {
                h.alpha = min(1f, h.alpha + cdt * 5.0f)
            }
        }
    }

    // ---- VFX EMITTERS CALLED BY DogPack3DController ----

    fun spawnDustPuff(
        worldX: Float,
        worldY: Float,
        worldZ: Float,
        dirX: Float = 0f,
        intensity: Float = 1f
    ) {
        val count = if (intensity > 1.15f) 3 else 2
        for (n in 0 until count) {
            val p = acquireParticle() ?: return
            p.kind = ParticleKind.DUST_PUFF
            p.worldX = worldX + (Random.nextFloat() - 0.5f) * 0.08f
            p.worldY = worldY + 0.03f + Random.nextFloat() * 0.05f
            p.worldZ = worldZ + (Random.nextFloat() - 0.5f) * 0.06f
            p.vx = -dirX * (0.25f + Random.nextFloat() * 0.35f) + (Random.nextFloat() - 0.5f) * 0.18f
            p.vy = 0.22f + Random.nextFloat() * 0.24f * intensity
            p.vz = (Random.nextFloat() - 0.5f) * 0.14f
            p.age = 0f
            p.maxAge = 0.42f + Random.nextFloat() * 0.26f
            p.baseRadiusDp = (6.5f + Random.nextFloat() * 5.5f) * intensity.coerceIn(0.7f, 1.5f)
            p.rotationDeg = Random.nextFloat() * 360f
            p.spinDegPerSec = (Random.nextFloat() - 0.5f) * 90f
            p.variant = Random.nextInt(3)
            p.color = if (n % 2 == 0) Color.rgb(245, 238, 224) else Color.rgb(228, 215, 194)
        }
    }

    fun spawnDirtCrumbs(
        worldX: Float,
        worldY: Float,
        worldZ: Float,
        kickBackX: Float,
        kickBackZ: Float
    ) {
        val count = 3
        for (n in 0 until count) {
            val p = acquireParticle() ?: return
            p.kind = ParticleKind.DIRT_CRUMB
            p.worldX = worldX + (Random.nextFloat() - 0.5f) * 0.07f
            p.worldY = worldY + 0.04f
            p.worldZ = worldZ + (Random.nextFloat() - 0.5f) * 0.06f
            val speed = 0.65f + Random.nextFloat() * 0.65f
            p.vx = kickBackX * speed + (Random.nextFloat() - 0.5f) * 0.35f
            p.vy = 0.95f + Random.nextFloat() * 0.75f
            p.vz = kickBackZ * speed + (Random.nextFloat() - 0.5f) * 0.25f
            p.age = 0f
            p.maxAge = 0.48f + Random.nextFloat() * 0.28f
            p.baseRadiusDp = 3.2f + Random.nextFloat() * 3.0f
            p.rotationDeg = Random.nextFloat() * 360f
            p.spinDegPerSec = (Random.nextFloat() - 0.5f) * 320f
            p.variant = n
            p.color = when (n) {
                0 -> Color.rgb(122, 84, 52)
                1 -> Color.rgb(94, 63, 38)
                else -> Color.rgb(156, 114, 74)
            }
        }
    }

    fun spawnShakeSparkles(
        worldX: Float,
        worldY: Float,
        worldZ: Float,
        bodyHeightM: Float
    ) {
        for (n in 0 until 4) {
            val p = acquireParticle() ?: return
            val ang = Random.nextFloat() * (2f * PI.toFloat())
            p.kind = ParticleKind.SHAKE_SPARKLE
            p.worldX = worldX + cos(ang) * 0.14f
            p.worldY = worldY + bodyHeightM * (0.45f + Random.nextFloat() * 0.42f)
            p.worldZ = worldZ + sin(ang) * 0.12f
            val spd = 0.55f + Random.nextFloat() * 0.55f
            p.vx = cos(ang) * spd
            p.vy = 0.35f + Random.nextFloat() * 0.45f
            p.vz = sin(ang) * spd * 0.6f
            p.age = 0f
            p.maxAge = 0.45f + Random.nextFloat() * 0.25f
            p.baseRadiusDp = 4.5f + Random.nextFloat() * 3.5f
            p.rotationDeg = Random.nextFloat() * 180f
            p.spinDegPerSec = (Random.nextFloat() - 0.5f) * 200f
            p.variant = n
            p.color = if (n % 2 == 0) Color.rgb(255, 248, 210) else Color.rgb(206, 236, 255)
        }
    }

    fun spawnSleepZzz(worldX: Float, worldY: Float, worldZ: Float, sizeTier: Int) {
        val p = acquireParticle() ?: return
        p.kind = ParticleKind.SLEEP_ZZZ
        p.worldX = worldX + (Random.nextFloat() - 0.5f) * 0.05f
        p.worldY = worldY
        p.worldZ = worldZ + 0.04f
        p.vx = 0.05f + Random.nextFloat() * 0.06f
        p.vy = 0.26f + Random.nextFloat() * 0.08f
        p.vz = 0f
        p.age = 0f
        p.maxAge = 1.85f
        p.baseRadiusDp = when (sizeTier % 3) {
            0 -> 10.5f
            1 -> 13.5f
            else -> 16.5f
        }
        p.variant = sizeTier % 3
        p.color = Color.rgb(232, 244, 255)
    }

    fun spawnHowlNote(worldX: Float, worldY: Float, worldZ: Float, noteVariant: Int) {
        val p = acquireParticle() ?: return
        p.kind = ParticleKind.HOWL_NOTE
        p.worldX = worldX + (Random.nextFloat() - 0.5f) * 0.08f
        p.worldY = worldY
        p.worldZ = worldZ + 0.05f
        p.vx = (Random.nextFloat() - 0.5f) * 0.16f
        p.vy = 0.34f + Random.nextFloat() * 0.14f
        p.vz = 0.02f
        p.age = 0f
        p.maxAge = 1.55f
        p.baseRadiusDp = 15f + Random.nextFloat() * 4f
        p.variant = noteVariant % 3
        p.color = when (noteVariant % 3) {
            0 -> Color.rgb(255, 224, 118)
            1 -> Color.rgb(154, 222, 255)
            else -> Color.rgb(255, 186, 148)
        }
    }

    fun spawnBarkRing(worldX: Float, worldY: Float, worldZ: Float, facingDirX: Float) {
        val p = acquireParticle() ?: return
        p.kind = ParticleKind.BARK_RING
        p.worldX = worldX
        p.worldY = worldY
        p.worldZ = worldZ + 0.06f
        p.dirSign = if (facingDirX >= 0f) 1f else -1f
        p.vx = p.dirSign * 0.32f
        p.vy = 0.08f
        p.vz = 0f
        p.age = 0f
        p.maxAge = 0.42f
        p.baseRadiusDp = 14f
        p.color = Color.rgb(255, 240, 178)
    }

    fun spawnExciteSpark(worldX: Float, worldY: Float, worldZ: Float) {
        for (n in 0 until 3) {
            val p = acquireParticle() ?: return
            p.kind = ParticleKind.EXCITE_SPARK
            p.worldX = worldX + (Random.nextFloat() - 0.5f) * 0.08f
            p.worldY = worldY + Random.nextFloat() * 0.06f
            p.worldZ = worldZ + 0.04f
            p.vx = (Random.nextFloat() - 0.5f) * 0.55f
            p.vy = 0.45f + Random.nextFloat() * 0.40f
            p.vz = (Random.nextFloat() - 0.5f) * 0.25f
            p.age = 0f
            p.maxAge = 0.48f
            p.baseRadiusDp = 5.5f + Random.nextFloat() * 3.0f
            p.rotationDeg = Random.nextFloat() * 180f
            p.spinDegPerSec = 180f
            p.color = Color.rgb(255, 232, 122)
        }
    }

    fun updatePeeStream(
        breedId: String,
        active: Boolean,
        fallbackWorldX: Float,
        fallbackWorldY: Float,
        fallbackWorldZ: Float,
        targetWorldX: Float,
        targetWorldZ: Float,
        progress: Float,
        flowStrength: Float
    ) {
        var slot = peeStreams.firstOrNull { it.active && it.breedId == breedId }
        if (!active || flowStrength <= 0.01f) {
            slot?.flowStrength = 0f
            slot?.active = false
            return
        }
        if (slot == null) {
            slot = peeStreams.firstOrNull { !it.active } ?: peeStreams[0]
            slot.phaseSec = 0f
        }
        slot.active = true
        slot.breedId = breedId
        slot.fallbackWorldX = fallbackWorldX
        slot.fallbackWorldY = fallbackWorldY
        slot.fallbackWorldZ = fallbackWorldZ
        slot.targetWorldX = targetWorldX
        slot.targetWorldZ = targetWorldZ
        slot.progress = progress.coerceIn(0f, 1f)
        slot.flowStrength = flowStrength.coerceIn(0f, 1f)

        // Grow or update matching floor puddle at the stream landing point
        var puddle = peePuddles.firstOrNull {
            it.active &&
                kotlin.math.abs(it.worldX - targetWorldX) < 0.14f &&
                kotlin.math.abs(it.worldZ - targetWorldZ) < 0.14f
        }
        if (puddle == null) {
            puddle = peePuddles.firstOrNull { !it.active } ?: peePuddles.maxByOrNull { it.lifeSec } ?: peePuddles[0]
            puddle.active = true
            puddle.worldX = targetWorldX
            puddle.worldZ = targetWorldZ
            puddle.radiusMeters = 0.03f
            puddle.seed = Random.nextFloat() * 100f
        }
        puddle.targetRadiusMeters = (0.06f + 0.13f * progress).coerceIn(0.06f, 0.20f)
        puddle.alpha = min(0.84f, puddle.alpha + 0.09f)
        puddle.lifeSec = 0f
    }

    fun stampGlassBoop(
        bridge: DogPack3DRenderBridge?,
        breedId: String,
        fallbackWorldX: Float,
        fallbackWorldY: Float,
        fallbackWorldZ: Float,
        density: Float,
        lickDirSign: Float = 1f
    ) {
        val mark = glassMarks.firstOrNull { !it.active }
            ?: glassMarks.maxByOrNull { it.ageSec }
            ?: glassMarks[0]

        var sx = Float.NaN
        var sy = Float.NaN
        if (bridge != null) {
            val nose = bridge.getProjectedBone(breedId, "NoseTip")
            if (nose.valid && nose.screenX.isFinite() && nose.screenY.isFinite()) {
                sx = nose.screenX
                sy = nose.screenY
            } else {
                val bite = bridge.getProjectedBone(breedId, "BiteAnchor")
                if (bite.valid && bite.screenX.isFinite() && bite.screenY.isFinite()) {
                    sx = bite.screenX
                    sy = bite.screenY
                } else {
                    val p = bridge.worldToScreen(fallbackWorldX, fallbackWorldY, fallbackWorldZ)
                    if (p.size >= 2 && p[0].isFinite() && p[1].isFinite()) {
                        sx = p[0]
                        sy = p[1]
                    }
                }
            }
        }
        if (!sx.isFinite() || !sy.isFinite()) return

        mark.active = true
        mark.screenX = sx
        mark.screenY = sy
        mark.scalePx = 38f * density.coerceAtLeast(1f)
        mark.ageSec = 0f
        mark.maxAgeSec = 8.5f
        mark.lickProgress = 0f
        mark.lickDirSign = if (lickDirSign >= 0f) 1f else -1f
        mark.hasLickStreak = true
    }

    fun keepDizzyHaloAlive(
        breedId: String,
        fallbackWorldX: Float,
        fallbackWorldY: Float,
        fallbackWorldZ: Float
    ) {
        var slot = dizzyHalos.firstOrNull { it.active && it.breedId == breedId }
        if (slot == null) {
            slot = dizzyHalos.firstOrNull { !it.active } ?: dizzyHalos[0]
            slot.orbitRad = 0f
            slot.alpha = 0f
        }
        slot.active = true
        slot.breedId = breedId
        slot.fallbackWorldX = fallbackWorldX
        slot.fallbackWorldY = fallbackWorldY
        slot.fallbackWorldZ = fallbackWorldZ
        slot.remainingSec = 0.30f
    }

    // ---- CANVAS RENDERING ----

    fun draw(canvas: Canvas, bridge: DogPack3DRenderBridge?, density: Float) {
        if (bridge == null) return
        val d = density.coerceAtLeast(1f)

        // 1. Fading wet floor pee puddles (drawn first, underneath active streams & particles)
        drawPeePuddles(canvas, bridge, d)

        // 2. Active golden under-belly pee arcs strictly from PeeAnchor
        drawPeeStreams(canvas, bridge, d)

        // 3. World-projected Pixar particles (dust, dirt crumbs, Zzz, howl notes, bark rings, sparkles)
        drawParticles(canvas, bridge, d)

        // 4. Orbiting dizzy stars above tail-chasing dogs
        drawDizzyHalos(canvas, bridge, d)

        // 5. Screen-glass noseprint + wet tongue wipe streak (foreground glass plane!)
        drawGlassBoopMarks(canvas, d)
    }

    private fun drawPeePuddles(canvas: Canvas, bridge: DogPack3DRenderBridge, d: Float) {
        for (i in peePuddles.indices) {
            val p = peePuddles[i]
            if (!p.active || p.alpha <= 0.01f) continue
            val center = bridge.worldToScreen(p.worldX, floorWorldY, p.worldZ)
            val edge = bridge.worldToScreen(p.worldX + p.radiusMeters, floorWorldY, p.worldZ)
            if (center.size < 2 || edge.size < 2 || !center[0].isFinite() || !center[1].isFinite()) continue

            val cx = center[0]
            val cy = center[1]
            val rx = max(8f * d, kotlin.math.abs(edge[0] - cx))
            val ry = rx * 0.30f

            // Soft golden translucent puddle base
            val baseAlpha = (p.alpha * 150f).toInt().coerceIn(0, 185)
            fillPaint.shader = null
            fillPaint.color = Color.argb(baseAlpha, 232, 186, 46)
            scratchRect.set(cx - rx, cy - ry, cx + rx, cy + ry)
            canvas.drawOval(scratchRect, fillPaint)

            // Inner warmer amber core
            fillPaint.color = Color.argb((baseAlpha * 0.65f).toInt(), 218, 162, 24)
            scratchRect.set(cx - rx * 0.72f, cy - ry * 0.68f, cx + rx * 0.72f, cy + ry * 0.68f)
            canvas.drawOval(scratchRect, fillPaint)

            // Glossy wet highlight crescent
            fillPaint.color = Color.argb((baseAlpha * 0.70f).toInt(), 255, 248, 200)
            scratchRect.set(
                cx - rx * 0.45f,
                cy - ry * 0.55f,
                cx + rx * 0.15f,
                cy - ry * 0.08f
            )
            canvas.drawOval(scratchRect, fillPaint)
        }
    }

    private fun drawPeeStreams(canvas: Canvas, bridge: DogPack3DRenderBridge, d: Float) {
        for (i in peeStreams.indices) {
            val s = peeStreams[i]
            if (!s.active || s.flowStrength <= 0.01f) continue

            // Strictly anchor stream origin to PeeAnchor bone!
            val anchor = bridge.getProjectedBone(s.breedId, "PeeAnchor")
            val startX: Float
            val startY: Float
            if (anchor.valid && anchor.screenX.isFinite() && anchor.screenY.isFinite()) {
                startX = anchor.screenX
                startY = anchor.screenY
            } else {
                val fb = bridge.worldToScreen(s.fallbackWorldX, s.fallbackWorldY, s.fallbackWorldZ)
                if (fb.size < 2 || !fb[0].isFinite() || !fb[1].isFinite()) continue
                startX = fb[0]
                startY = fb[1]
            }

            val hit = bridge.worldToScreen(s.targetWorldX, floorWorldY, s.targetWorldZ)
            if (hit.size < 2 || !hit[0].isFinite() || !hit[1].isFinite()) continue
            val endX = hit[0]
            val endY = hit[1]

            // Quadratic parabolic arc control point — gentle initial outward squirt then gravity fall
            val ctrlX = startX + (endX - startX) * 0.58f
            val ctrlY = startY + (endY - startY) * 0.12f - 4f * d * s.flowStrength

            val tipT = min(1f, s.progress * 3.8f)
            scratchPath.reset()
            scratchPath.moveTo(startX, startY)
            val steps = 10
            for (k in 1..steps) {
                val t = (k.toFloat() / steps) * tipT
                val inv = 1f - t
                val px = inv * inv * startX + 2f * inv * t * ctrlX + t * t * endX
                val py = inv * inv * startY + 2f * inv * t * ctrlY + t * t * endY
                scratchPath.lineTo(px, py)
            }

            // Outer soft golden halo
            strokePaint.color = Color.argb((125f * s.flowStrength).toInt().coerceIn(0, 160), 252, 212, 72)
            strokePaint.strokeWidth = 5.2f * d * s.flowStrength
            canvas.drawPath(scratchPath, strokePaint)

            // Bright liquid core
            strokePaint.color = Color.argb((215f * s.flowStrength).toInt().coerceIn(0, 235), 255, 234, 118)
            strokePaint.strokeWidth = 2.4f * d * s.flowStrength
            canvas.drawPath(scratchPath, strokePaint)

            // Animated sparkling droplets along the arc & tiny splash dots at impact
            fillPaint.shader = null
            fillPaint.color = Color.argb((210f * s.flowStrength).toInt().coerceIn(0, 230), 255, 244, 162)
            for (drop in 0 until 4) {
                val t = ((s.phaseSec * 2.6f + drop * 0.25f) % 1f) * tipT
                val inv = 1f - t
                val dx = inv * inv * startX + 2f * inv * t * ctrlX + t * t * endX
                val dy = inv * inv * startY + 2f * inv * t * ctrlY + t * t * endY
                canvas.drawCircle(dx, dy, (1.8f + drop * 0.25f) * d, fillPaint)
            }

            if (tipT >= 0.92f) {
                val splashR = (3.5f + sin((s.phaseSec * 18f).toDouble()).toFloat() * 1.6f) * d
                strokePaint.color = Color.argb((140f * s.flowStrength).toInt(), 255, 240, 150)
                strokePaint.strokeWidth = 1.4f * d
                scratchRect.set(endX - splashR * 1.4f, endY - splashR * 0.45f, endX + splashR * 1.4f, endY + splashR * 0.45f)
                canvas.drawOval(scratchRect, strokePaint)
            }
        }
    }

    private fun drawParticles(canvas: Canvas, bridge: DogPack3DRenderBridge, d: Float) {
        for (i in particles.indices) {
            val p = particles[i]
            if (!p.active) continue
            val u = (p.age / p.maxAge).coerceIn(0f, 1f)
            val screen = bridge.worldToScreen(p.worldX, p.worldY, p.worldZ)
            if (screen.size < 2 || !screen[0].isFinite() || !screen[1].isFinite()) continue
            val sx = screen[0]
            val sy = screen[1]

            when (p.kind) {
                ParticleKind.DUST_PUFF -> {
                    val fade = sin(min(1f, u * 1.25f) * PI.toFloat()).coerceAtLeast(0f) * (1f - u * 0.65f)
                    val r = p.baseRadiusDp * d * (0.65f + u * 0.95f)
                    fillPaint.shader = null
                    fillPaint.color = withAlpha(p.color, (fade * 170f).toInt())
                    canvas.drawCircle(sx, sy, r, fillPaint)
                    fillPaint.color = withAlpha(Color.WHITE, (fade * 110f).toInt())
                    canvas.drawCircle(sx - r * 0.22f, sy - r * 0.20f, r * 0.56f, fillPaint)
                }

                ParticleKind.DIRT_CRUMB -> {
                    val fade = (1f - u * u).coerceIn(0f, 1f)
                    val r = p.baseRadiusDp * d * (1f - u * 0.25f)
                    fillPaint.shader = null
                    fillPaint.color = withAlpha(p.color, (fade * 230f).toInt())
                    canvas.save()
                    canvas.translate(sx, sy)
                    canvas.rotate(p.rotationDeg)
                    scratchRect.set(-r, -r * 0.72f, r, r * 0.72f)
                    canvas.drawRoundRect(scratchRect, r * 0.4f, r * 0.4f, fillPaint)
                    canvas.restore()
                }

                ParticleKind.SHAKE_SPARKLE,
                ParticleKind.EXCITE_SPARK -> {
                    val fade = sin(u * PI.toFloat()).coerceIn(0f, 1f)
                    val r = p.baseRadiusDp * d * (0.7f + 0.5f * fade)
                    drawFourPointStar(canvas, sx, sy, r, p.rotationDeg, withAlpha(p.color, (fade * 235f).toInt()))
                }

                ParticleKind.SLEEP_ZZZ -> {
                    val fade = if (u < 0.2f) u / 0.2f else ((1f - u) / 0.8f).coerceIn(0f, 1f)
                    val textSize = p.baseRadiusDp * d * (0.82f + 0.32f * u)
                    val label = if (p.variant == 0) "z" else "Z"
                    textStrokePaint.textSize = textSize
                    textStrokePaint.strokeWidth = 3.0f * d
                    textStrokePaint.color = Color.argb((fade * 175f).toInt(), 36, 54, 88)
                    textFillPaint.textSize = textSize
                    textFillPaint.color = withAlpha(p.color, (fade * 240f).toInt())
                    canvas.drawText(label, sx, sy, textStrokePaint)
                    canvas.drawText(label, sx, sy, textFillPaint)
                }

                ParticleKind.HOWL_NOTE -> {
                    val fade = if (u < 0.16f) u / 0.16f else ((1f - u) / 0.84f).coerceIn(0f, 1f)
                    val textSize = p.baseRadiusDp * d * (0.85f + 0.28f * u)
                    val glyph = if (p.variant == 1) "♫" else "♪"
                    textStrokePaint.textSize = textSize
                    textStrokePaint.strokeWidth = 3.2f * d
                    textStrokePaint.color = Color.argb((fade * 185f).toInt(), 42, 34, 62)
                    textFillPaint.textSize = textSize
                    textFillPaint.color = withAlpha(p.color, (fade * 245f).toInt())
                    canvas.drawText(glyph, sx, sy, textStrokePaint)
                    canvas.drawText(glyph, sx, sy, textFillPaint)
                }

                ParticleKind.BARK_RING -> {
                    val fade = (1f - u).coerceIn(0f, 1f)
                    val r = p.baseRadiusDp * d * (0.55f + u * 1.45f)
                    strokePaint.color = withAlpha(p.color, (fade * 225f).toInt())
                    strokePaint.strokeWidth = (2.8f * (1f - u * 0.45f)) * d
                    val startAngle = if (p.dirSign >= 0f) -42f else 138f
                    scratchRect.set(sx - r, sy - r, sx + r, sy + r)
                    canvas.drawArc(scratchRect, startAngle, 84f, false, strokePaint)
                    val r2 = r * 0.68f
                    scratchRect.set(sx - r2, sy - r2, sx + r2, sy + r2)
                    canvas.drawArc(scratchRect, startAngle + 6f, 72f, false, strokePaint)
                }
            }
        }
    }

    private fun drawDizzyHalos(canvas: Canvas, bridge: DogPack3DRenderBridge, d: Float) {
        for (i in dizzyHalos.indices) {
            val h = dizzyHalos[i]
            if (!h.active || h.alpha <= 0.01f) continue

            val headBone = bridge.getProjectedBone(h.breedId, "Head")
            val cx: Float
            val cy: Float
            if (headBone.valid && headBone.screenX.isFinite() && headBone.screenY.isFinite()) {
                cx = headBone.screenX
                cy = headBone.screenY - 26f * d
            } else {
                val p = bridge.worldToScreen(h.fallbackWorldX, h.fallbackWorldY, h.fallbackWorldZ)
                if (p.size < 2 || !p[0].isFinite() || !p[1].isFinite()) continue
                cx = p[0]
                cy = p[1] - 18f * d
            }

            val rx = 24f * d
            val ry = 8.5f * d

            // Soft swirl oval
            strokePaint.color = Color.argb((h.alpha * 140f).toInt(), 255, 242, 180)
            strokePaint.strokeWidth = 1.6f * d
            scratchRect.set(cx - rx, cy - ry, cx + rx, cy + ry)
            canvas.drawOval(scratchRect, strokePaint)

            // 3 orbiting golden cartoon stars
            for (s in 0 until 3) {
                val ang = h.orbitRad + s * (2f * PI.toFloat() / 3f)
                val sx = cx + cos(ang) * rx
                val sy = cy + sin(ang) * ry
                val starR = (5.5f + sin(ang) * 1.6f) * d
                val col = if (s == 1) Color.rgb(255, 244, 178) else Color.rgb(255, 212, 74)
                drawFourPointStar(canvas, sx, sy, starR, ang * 45f, withAlpha(col, (h.alpha * 245f).toInt()))
            }
        }
    }

    private fun drawGlassBoopMarks(canvas: Canvas, d: Float) {
        for (i in glassMarks.indices) {
            val m = glassMarks[i]
            if (!m.active) continue
            val u = (m.ageSec / m.maxAgeSec).coerceIn(0f, 1f)
            val fade = if (u < 0.08f) u / 0.08f else (1f - ((u - 0.08f) / 0.92f)).coerceIn(0f, 1f)
            if (fade <= 0.01f) continue

            val cx = m.screenX
            val cy = m.screenY
            val sz = m.scalePx

            // 1. Soft warm breath condensation fog layers behind noseprint (zero allocation!)
            val fogR = sz * (1.28f + 0.14f * u)
            fillPaint.shader = null
            fillPaint.color = Color.argb((fade * 34f).toInt(), 230, 242, 255)
            canvas.drawCircle(cx, cy, fogR, fillPaint)
            fillPaint.color = Color.argb((fade * 48f).toInt(), 236, 246, 255)
            canvas.drawCircle(cx, cy, fogR * 0.68f, fillPaint)
            fillPaint.color = Color.argb((fade * 58f).toInt(), 244, 250, 255)
            canvas.drawCircle(cx, cy, fogR * 0.40f, fillPaint)

            // 2. Wet curved tongue-lick wipe streak swooping upward across the screen glass
            if (m.hasLickStreak && m.lickProgress > 0.02f) {
                val lp = m.lickProgress
                val startX = cx - m.lickDirSign * sz * 0.25f
                val startY = cy + sz * 0.92f
                val midX = cx + m.lickDirSign * sz * 0.18f * lp
                val midY = cy + sz * 0.10f
                val endX = cx + m.lickDirSign * sz * 0.42f * lp
                val endY = cy - sz * (0.95f * lp)

                scratchPath.reset()
                scratchPath.moveTo(startX, startY)
                scratchPath.quadTo(midX, midY, endX, endY)

                // Wide translucent glossy smear
                strokePaint.color = Color.argb((fade * 74f).toInt(), 240, 250, 255)
                strokePaint.strokeWidth = sz * 0.62f
                canvas.drawPath(scratchPath, strokePaint)

                // Specular wet sheen highlight edge
                strokePaint.color = Color.argb((fade * 115f).toInt(), 255, 255, 255)
                strokePaint.strokeWidth = sz * 0.14f
                canvas.drawPath(scratchPath, strokePaint)

                // Tiny condensation slide beads drifting slowly downward with gravity
                val dripSlide = m.ageSec * 7.5f * d
                fillPaint.color = Color.argb((fade * 135f).toInt(), 245, 252, 255)
                canvas.drawCircle(cx + m.lickDirSign * sz * 0.22f, cy - sz * 0.25f + dripSlide, 2.4f * d, fillPaint)
                canvas.drawCircle(cx - m.lickDirSign * sz * 0.16f, cy + sz * 0.34f + dripSlide * 0.75f, 1.9f * d, fillPaint)
            }

            // 3. Cute inverted-heart canine noseprint stamp
            scratchPath.reset()
            scratchPath.moveTo(cx, cy + sz * 0.34f)
            scratchPath.cubicTo(
                cx - sz * 0.56f, cy + sz * 0.18f,
                cx - sz * 0.58f, cy - sz * 0.34f,
                cx - sz * 0.12f, cy - sz * 0.26f
            )
            scratchPath.quadTo(cx, cy - sz * 0.20f, cx + sz * 0.12f, cy - sz * 0.26f)
            scratchPath.cubicTo(
                cx + sz * 0.58f, cy - sz * 0.34f,
                cx + sz * 0.56f, cy + sz * 0.18f,
                cx, cy + sz * 0.34f
            )
            scratchPath.close()

            fillPaint.color = Color.argb((fade * 105f).toInt(), 216, 228, 240)
            canvas.drawPath(scratchPath, fillPaint)
            strokePaint.color = Color.argb((fade * 145f).toInt(), 255, 255, 255)
            strokePaint.strokeWidth = 1.6f * d
            canvas.drawPath(scratchPath, strokePaint)

            // Two adorable comma-shaped nostril ovals
            fillPaint.color = Color.argb((fade * 130f).toInt(), 168, 184, 202)
            scratchRect.set(cx - sz * 0.30f, cy - sz * 0.10f, cx - sz * 0.08f, cy + sz * 0.10f)
            canvas.drawOval(scratchRect, fillPaint)
            scratchRect.set(cx + sz * 0.08f, cy - sz * 0.10f, cx + sz * 0.30f, cy + sz * 0.10f)
            canvas.drawOval(scratchRect, fillPaint)
        }
    }

    private fun drawFourPointStar(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        outerR: Float,
        rotDeg: Float,
        color: Int
    ) {
        val innerR = outerR * 0.36f
        scratchPath.reset()
        for (k in 0 until 8) {
            val r = if (k % 2 == 0) outerR else innerR
            val ang = (k * 45.0 + rotDeg) * (PI / 180.0)
            val px = cx + cos(ang).toFloat() * r
            val py = cy + sin(ang).toFloat() * r
            if (k == 0) scratchPath.moveTo(px, py) else scratchPath.lineTo(px, py)
        }
        scratchPath.close()
        fillPaint.shader = null
        fillPaint.color = color
        canvas.drawPath(scratchPath, fillPaint)
    }

    private fun acquireParticle(): Particle? {
        for (i in particles.indices) {
            if (!particles[i].active) {
                particles[i].active = true
                return particles[i]
            }
        }
        // Recycle oldest particle so bursts stay smooth
        var oldestIdx = 0
        var maxRatio = -1f
        for (i in particles.indices) {
            val r = particles[i].age / particles[i].maxAge.coerceAtLeast(0.01f)
            if (r > maxRatio) {
                maxRatio = r
                oldestIdx = i
            }
        }
        particles[oldestIdx].active = true
        return particles[oldestIdx]
    }

    private fun withAlpha(rgb: Int, alpha: Int): Int {
        return Color.argb(
            alpha.coerceIn(0, 255),
            Color.red(rgb),
            Color.green(rgb),
            Color.blue(rgb)
        )
    }

    companion object {
        private const val MAX_PARTICLES = 64
        private const val MAX_PEE_STREAMS = 2
        private const val MAX_PEE_PUDDLES = 3
        private const val MAX_GLASS_MARKS = 2
        private const val MAX_DIZZY_HALOS = 2
    }
}
