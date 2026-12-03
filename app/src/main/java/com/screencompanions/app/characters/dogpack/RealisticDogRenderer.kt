package com.screencompanions.app.characters.dogpack

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class DogBreed(
    val displayName: String,
    val heightScale: Float,
    val lengthScale: Float,
    val bulkScale: Float
) {
    GREY_GREAT_DANE("Grey Great Dane", 1.38f, 1.32f, 1.00f),
    BLACK_GREAT_DANE("Black Great Dane", 1.30f, 1.26f, 0.99f),
    KANGAL("Kangal", 1.22f, 1.20f, 1.12f),
    BLACK_PIT_LAB("Black Pit/Lab", 0.94f, 0.98f, 1.08f),
    TRICOLOR_BORDER_COLLIE("Tri-color Border Collie", 0.88f, 0.96f, 0.90f),
    SMOOTH_CHOW("Smooth Chow", 0.84f, 0.88f, 1.16f)
}

enum class DogAction {
    IDLE,
    WALK,
    RUN,
    JUMP,
    PLAY_BOW,
    DRAG_BED,
    SLEEP,
    DIG,
    CHEW_BONE,
    PEE
}

class DogBedProp {
    var x: Float = -200f
    var y: Float = 0f
    var targetX: Float = 0f
    var active: Boolean = false
    var inPosition: Boolean = false
}

class DirtHoleProp {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var depth: Float = 0f
    var hasBone: Boolean = false
    var boneRemaining: Float = 1f
    var alpha: Float = 1f
    var idleTimer: Float = 0f
}

class PeeMarkProp(val slotIndex: Int) {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var size: Float = 0f
    var alpha: Float = 0f
}

class DirtClodParticle {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var size: Float = 4f
    var age: Float = 0f
    var maxAge: Float = 0.5f
}

class DogRenderState {
    var breed: DogBreed = DogBreed.GREY_GREAT_DANE
    var action: DogAction = DogAction.IDLE
    var x: Float = 0f
    var y: Float = 0f
    var groundY: Float = 0f
    var facing: Float = 1f
    var stridePhase: Float = 0f
    var breathPhase: Float = 0f
    var tailPhase: Float = 0f
    var digPhase: Float = 0f
    var chewPhase: Float = 0f
    var sleepBreathPhase: Float = 0f
    var peeStreamProgress: Float = 0f
    var peeTargetX: Float = 0f
    var headPitchDeg: Float = 0f
    var bodyPitchDeg: Float = 0f
    var jawOpen: Float = 0f
    var blinkAmount: Float = 0f
    var zzzPhase: Float = 0f
    var hasBoneInMouth: Boolean = false
    var bedHandleOffset: Float = 0f
}

/**
 * Zero-allocation anatomical realistic renderer for the 6-breed dog pack and props.
 */
class RealisticDogRenderer {

    private val matrix = Matrix()
    private val rect = RectF()
    private val path = Path()
    private val earPath = Path()
    private val tailPath = Path()
    private val blazePath = Path()
    private val streamPath = Path()

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val furPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val backLimbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val frontLimbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bellyShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val markingPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tanMarkingPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val nosePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tonguePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bonePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val propPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val zzzPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }

    // Unit-space gradients keyed to breed palettes (cached to avoid draw-loop allocations)
    private val greyDaneShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFF9198A1.toInt(), 0xFF6B737D.toInt(), 0xFF474E57.toInt()), floatArrayOf(0f, 0.58f, 1f), Shader.TileMode.CLAMP)
    private val greyDaneDarkShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFF68707A.toInt(), 0xFF454C55.toInt()), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)

    private val blackDaneShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFF3E424A.toInt(), 0xFF202329.toInt(), 0xFF101216.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    private val blackDaneDarkShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFF23262C.toInt(), 0xFF0E1014.toInt()), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)

    private val kangalShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFFD6BE96.toInt(), 0xFFB8996B.toInt(), 0xFF8B6D46.toInt()), floatArrayOf(0f, 0.62f, 1f), Shader.TileMode.CLAMP)
    private val kangalDarkShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFF9B7E55.toInt(), 0xFF6D5434.toInt()), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)

    private val pitLabShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFF373B42.toInt(), 0xFF1D2026.toInt(), 0xFF111317.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    private val pitLabDarkShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFF1E2127.toInt(), 0xFF0D0F12.toInt()), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)

    private val collieShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFF2E3138.toInt(), 0xFF171A1F.toInt(), 0xFF0E1014.toInt()), floatArrayOf(0f, 0.60f, 1f), Shader.TileMode.CLAMP)
    private val collieDarkShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFF1A1D22.toInt(), 0xFF0A0C0F.toInt()), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)

    private val chowShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFFE09545.toInt(), 0xFFC27227.toInt(), 0xFF8E4D14.toInt()), floatArrayOf(0f, 0.60f, 1f), Shader.TileMode.CLAMP)
    private val chowDarkShader = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(0xFF9F5B1E.toInt(), 0xFF6D390D.toInt()), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)

    private val shadowGradient = RadialGradient(0f, 0f, 1f, intArrayOf(0x88000000.toInt(), 0x33000000.toInt(), 0x00000000), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)

    private fun mainShader(breed: DogBreed): LinearGradient = when (breed) {
        DogBreed.GREY_GREAT_DANE -> greyDaneShader
        DogBreed.BLACK_GREAT_DANE -> blackDaneShader
        DogBreed.KANGAL -> kangalShader
        DogBreed.BLACK_PIT_LAB -> pitLabShader
        DogBreed.TRICOLOR_BORDER_COLLIE -> collieShader
        DogBreed.SMOOTH_CHOW -> chowShader
    }

    private fun darkShader(breed: DogBreed): LinearGradient = when (breed) {
        DogBreed.GREY_GREAT_DANE -> greyDaneDarkShader
        DogBreed.BLACK_GREAT_DANE -> blackDaneDarkShader
        DogBreed.KANGAL -> kangalDarkShader
        DogBreed.BLACK_PIT_LAB -> pitLabDarkShader
        DogBreed.TRICOLOR_BORDER_COLLIE -> collieDarkShader
        DogBreed.SMOOTH_CHOW -> chowDarkShader
    }

    fun drawDogBed(canvas: Canvas, bed: DogBedProp, baseUnit: Float) {
        if (!bed.active) return
        val w = baseUnit * 2.55f
        val h = baseUnit * 0.68f

        // Soft contact shadow
        matrix.reset()
        matrix.setScale(w * 0.56f, h * 0.28f)
        matrix.postTranslate(bed.x, bed.y + h * 0.05f)
        shadowGradient.setLocalMatrix(matrix)
        shadowPaint.shader = shadowGradient
        canvas.drawOval(bed.x - w * 0.56f, bed.y - h * 0.14f, bed.x + w * 0.56f, bed.y + h * 0.24f, shadowPaint)

        // Outer bolsters (quilted slate-taupe canvas)
        propPaint.shader = null
        propPaint.color = 0xFF474E59.toInt()
        rect.set(bed.x - w * 0.5f, bed.y - h * 0.85f, bed.x + w * 0.5f, bed.y + h * 0.08f)
        canvas.drawRoundRect(rect, h * 0.42f, h * 0.42f, propPaint)

        // Side raised bolster rim
        propPaint.color = 0xFF5D6674.toInt()
        rect.set(bed.x - w * 0.48f, bed.y - h * 0.92f, bed.x + w * 0.48f, bed.y - h * 0.18f)
        canvas.drawRoundRect(rect, h * 0.45f, h * 0.45f, propPaint)

        // Inner plush cushion
        propPaint.color = 0xFFD9CDBA.toInt()
        rect.set(bed.x - w * 0.37f, bed.y - h * 0.72f, bed.x + w * 0.37f, bed.y - h * 0.16f)
        canvas.drawRoundRect(rect, h * 0.32f, h * 0.32f, propPaint)

        // Inner quilt seam lines
        propPaint.color = 0xFFBDAF9A.toInt()
        propPaint.strokeWidth = max(1.4f, baseUnit * 0.025f)
        propPaint.style = Paint.Style.STROKE
        canvas.drawLine(bed.x - w * 0.14f, bed.y - h * 0.65f, bed.x - w * 0.16f, bed.y - h * 0.22f, propPaint)
        canvas.drawLine(bed.x + w * 0.14f, bed.y - h * 0.65f, bed.x + w * 0.16f, bed.y - h * 0.22f, propPaint)
        propPaint.style = Paint.Style.FILL
    }

    fun drawDirtHole(canvas: Canvas, hole: DirtHoleProp, clods: Array<DirtClodParticle>, baseUnit: Float) {
        if (!hole.active || hole.alpha <= 0.01f) return
        val a = (hole.alpha * 255f).toInt().coerceIn(0, 255)
        val rx = baseUnit * (0.42f + 0.36f * hole.depth)
        val ry = baseUnit * (0.14f + 0.09f * hole.depth)

        // Dark excavated pit
        propPaint.shader = null
        propPaint.color = Color.argb(a, 34, 24, 17)
        rect.set(hole.x - rx, hole.y - ry * 0.65f, hole.x + rx, hole.y + ry * 0.65f)
        canvas.drawOval(rect, propPaint)

        // Inner earth rim
        propPaint.color = Color.argb(a, 78, 54, 37)
        rect.set(hole.x - rx * 1.10f, hole.y + ry * 0.15f, hole.x + rx * 1.10f, hole.y + ry * 0.95f)
        canvas.drawOval(rect, propPaint)

        // Exposed bone resting inside if discovered
        if (hole.hasBone && hole.boneRemaining > 0.05f) {
            drawBone(canvas, hole.x + rx * 0.10f, hole.y - ry * 0.1f, -14f, baseUnit * 0.44f * hole.boneRemaining, hole.alpha)
        }

        // Flying dirt clods
        propPaint.color = Color.argb(a, 86, 58, 39)
        for (i in clods.indices) {
            val c = clods[i]
            if (!c.active) continue
            val tAlpha = ((1f - c.age / c.maxAge) * a).toInt().coerceIn(0, 255)
            propPaint.color = Color.argb(tAlpha, 86, 58, 39)
            canvas.drawCircle(c.x, c.y, c.size, propPaint)
        }
    }

    fun drawPeeMark(canvas: Canvas, mark: PeeMarkProp, baseUnit: Float) {
        if (!mark.active || mark.alpha <= 0.01f) return
        val a = (mark.alpha * 195f).toInt().coerceIn(0, 255)
        val rx = baseUnit * (0.34f * mark.size)
        val ry = baseUnit * (0.095f * mark.size)
        propPaint.shader = null
        propPaint.color = Color.argb(a, 224, 186, 48)
        rect.set(mark.x - rx, mark.y - ry, mark.x + rx, mark.y + ry)
        canvas.drawOval(rect, propPaint)
        propPaint.color = Color.argb((a * 0.55f).toInt().coerceIn(0, 255), 248, 225, 118)
        rect.set(mark.x - rx * 0.55f, mark.y - ry * 0.48f, mark.x + rx * 0.25f, mark.y + ry * 0.25f)
        canvas.drawOval(rect, propPaint)
    }

    fun drawDog(canvas: Canvas, dog: DogRenderState, baseUnit: Float) {
        val hScale = dog.breed.heightScale
        val lScale = dog.breed.lengthScale
        val bulk = dog.breed.bulkScale
        val legLen = baseUnit * 0.88f * hScale
        val bodyLen = baseUnit * 1.18f * lScale
        val chestR = baseUnit * 0.34f * bulk * hScale.coerceAtMost(1.24f)
        val hipR = baseUnit * 0.27f * bulk * hScale.coerceAtMost(1.22f)

        // Ground shadow projected under dog even when jumping
        val airHeight = max(0f, dog.groundY - dog.y)
        val shadowScale = (1f - airHeight / (baseUnit * 2.6f)).coerceIn(0.45f, 1f)
        val shadowRx = bodyLen * 0.68f * shadowScale
        val shadowRy = baseUnit * 0.14f * shadowScale
        matrix.reset()
        matrix.setScale(shadowRx, shadowRy)
        matrix.postTranslate(dog.x, dog.groundY + baseUnit * 0.04f)
        shadowGradient.setLocalMatrix(matrix)
        shadowPaint.shader = shadowGradient
        canvas.drawOval(dog.x - shadowRx, dog.groundY - shadowRy, dog.x + shadowRx, dog.groundY + shadowRy * 1.2f, shadowPaint)

        if (dog.action == DogAction.SLEEP) {
            drawSleepingDog(canvas, dog, bodyLen, chestR, baseUnit)
            return
        }

        // Compute stance geometry
        val chestHOffset: Float
        val hipHOffset: Float
        when (dog.action) {
            DogAction.PLAY_BOW -> {
                chestHOffset = legLen * 0.36f
                hipHOffset = legLen * 0.96f
            }
            DogAction.DIG -> {
                chestHOffset = legLen * 0.62f
                hipHOffset = legLen * 0.96f
            }
            DogAction.CHEW_BONE -> {
                chestHOffset = legLen * 0.28f
                hipHOffset = legLen * 0.24f
            }
            else -> {
                val breath = sin(dog.breathPhase) * baseUnit * 0.015f
                chestHOffset = legLen + breath
                hipHOffset = legLen + breath * 0.7f
            }
        }

        canvas.save()
        canvas.translate(dog.x, dog.y)
        canvas.scale(dog.facing, 1f)
        if (abs(dog.bodyPitchDeg) > 0.2f) {
            canvas.rotate(dog.bodyPitchDeg, 0f, -legLen * 0.65f)
        }

        val shoulderX = bodyLen * 0.34f
        val shoulderY = -chestHOffset
        val hipX = -bodyLen * 0.38f
        val hipY = -hipHOffset

        // Configure gradient shaders in local torso bounds
        val mainSh = mainShader(dog.breed)
        val darkSh = darkShader(dog.breed)
        matrix.reset()
        matrix.setScale(bodyLen * 0.62f, chestR * 1.15f)
        matrix.postTranslate(0f, (shoulderY + hipY) * 0.5f)
        mainSh.setLocalMatrix(matrix)
        darkSh.setLocalMatrix(matrix)

        furPaint.shader = mainSh
        frontLimbPaint.shader = mainSh
        backLimbPaint.shader = darkSh

        val isLyingChew = dog.action == DogAction.CHEW_BONE
        // 1. Far-side legs (behind torso)
        val stride = dog.stridePhase
        if (isLyingChew) {
            drawLyingLegs(canvas, dog.breed, shoulderX, shoulderY, hipX, hipY, backLimbPaint, baseUnit, isFarSide = true)
        } else {
            val backLegSwing = strideAngleForAction(dog.action, stride + 3.14f, dog.digPhase, isFront = false, isFar = true, dog.peeStreamProgress)
            val frontLegSwing = strideAngleForAction(dog.action, stride, dog.digPhase, isFront = true, isFar = true, dog.peeStreamProgress)
            drawHindLeg(canvas, dog.breed, hipX, hipY, hipHOffset, backLegSwing, backLimbPaint, baseUnit, dog.action == DogAction.PEE)
            drawFrontLeg(canvas, dog.breed, shoulderX, shoulderY, chestHOffset, frontLegSwing, backLimbPaint, baseUnit, digLift = if (dog.action == DogAction.DIG) max(0f, -sin(dog.digPhase)) else 0f)
        }

        // 2. Tail
        drawTail(canvas, dog, hipX, hipY, bodyLen, chestR, furPaint, baseUnit)

        // 3. Pee stream if Chow is marking
        if (dog.action == DogAction.PEE && dog.peeStreamProgress > 0.05f) {
            drawPeeStream(canvas, hipX + bodyLen * 0.04f, hipY + chestR * 0.45f, dog.peeTargetX, 0f, dog.peeStreamProgress, baseUnit)
        }

        // 4. Anatomical Torso (deep ribcage -> tucked flank -> muscular croup)
        drawTorso(canvas, dog.breed, shoulderX, shoulderY, hipX, hipY, bodyLen, chestR, hipR)

        // 5. Head, Neck, Ears, Face, Markings, Mouth/Bone
        drawNeckAndHead(canvas, dog, shoulderX, shoulderY, bodyLen, chestR, mainSh, baseUnit)

        // 6. Near-side legs (in front of torso)
        if (isLyingChew) {
            drawLyingLegs(canvas, dog.breed, shoulderX, shoulderY, hipX, hipY, frontLimbPaint, baseUnit, isFarSide = false)
        } else {
            val backNearSwing = strideAngleForAction(dog.action, stride, dog.digPhase, isFront = false, isFar = false, dog.peeStreamProgress)
            val frontNearSwing = strideAngleForAction(dog.action, stride + 3.14f, dog.digPhase, isFront = true, isFar = false, dog.peeStreamProgress)
            val liftHindForPee = if (dog.action == DogAction.PEE) dog.peeStreamProgress.coerceIn(0f, 1f) else 0f
            drawHindLeg(canvas, dog.breed, hipX, hipY, hipHOffset, backNearSwing, frontLimbPaint, baseUnit, peeLift = liftHindForPee)
            drawFrontLeg(canvas, dog.breed, shoulderX, shoulderY, chestHOffset, frontNearSwing, frontLimbPaint, baseUnit, digLift = if (dog.action == DogAction.DIG) max(0f, sin(dog.digPhase)) else 0f)
        }

        canvas.restore()
    }

    private fun strideAngleForAction(
        action: DogAction,
        phase: Float,
        digPhase: Float,
        isFront: Boolean,
        isFar: Boolean,
        peeAmt: Float
    ): Float = when (action) {
        DogAction.WALK -> sin(phase) * (if (isFront) 0.42f else 0.46f)
        DogAction.RUN -> sin(phase + if (isFront) 0f else 0.9f) * (if (isFront) 0.78f else 0.85f)
        DogAction.JUMP -> if (isFront) -0.58f else 0.64f
        DogAction.PLAY_BOW -> if (isFront) -0.65f else 0.14f
        DogAction.DIG -> if (isFront) (-0.42f + sin(digPhase + if (isFar) 0f else 2.8f) * 0.52f) else 0.08f
        DogAction.PEE -> if (!isFront && !isFar) -0.95f * peeAmt else 0.05f
        else -> 0.04f * (if (isFar) -1f else 1f)
    }

    private fun drawTorso(
        canvas: Canvas,
        breed: DogBreed,
        sx: Float,
        sy: Float,
        hx: Float,
        hy: Float,
        bodyLen: Float,
        chestR: Float,
        hipR: Float
    ) {
        val neckBaseY = sy - chestR * 0.55f
        val backMidY = (sy + hy) * 0.5f - chestR * 0.42f
        val croupY = hy - hipR * 0.52f
        val tuckRatio = when (breed) {
            DogBreed.GREY_GREAT_DANE, DogBreed.BLACK_GREAT_DANE -> 0.34f
            DogBreed.SMOOTH_CHOW -> 0.68f
            DogBreed.TRICOLOR_BORDER_COLLIE -> 0.48f
            else -> 0.50f
        }
        val waistY = (sy + hy) * 0.5f + chestR * tuckRatio
        val chestBottomY = sy + chestR * 0.88f

        path.reset()
        path.moveTo(sx + chestR * 0.58f, sy + chestR * 0.05f)
        // Top of shoulders and spine to croup
        path.cubicTo(
            sx + chestR * 0.25f, neckBaseY,
            (sx + hx) * 0.52f, backMidY,
            hx - hipR * 0.35f, croupY
        )
        // Curved rump down to rear flank
        path.cubicTo(
            hx - hipR * 0.98f, hy - hipR * 0.10f,
            hx - hipR * 0.88f, hy + hipR * 0.55f,
            hx + hipR * 0.15f, hy + hipR * 0.62f
        )
        // Tucked belly up into deep brisket/chest
        path.cubicTo(
            (sx + hx) * 0.45f, waistY,
            sx + chestR * 0.10f, chestBottomY + chestR * 0.12f,
            sx + chestR * 0.68f, sy + chestR * 0.42f
        )
        path.close()
        canvas.drawPath(path, furPaint)

        // Subtle underbelly rim shading for volume
        bellyShadowPaint.shader = null
        bellyShadowPaint.color = 0x2A000000
        canvas.save()
        canvas.clipPath(path)
        canvas.drawOval(hx - hipR, (sy + hy) * 0.5f + chestR * 0.22f, sx + chestR, chestBottomY + chestR * 0.55f, bellyShadowPaint)

        // Breed-specific torso markings
        when (breed) {
            DogBreed.BLACK_GREAT_DANE, DogBreed.BLACK_PIT_LAB -> {
                // Crisp white chest blaze
                markingPaint.shader = null
                markingPaint.color = 0xFFF2F1ED.toInt()
                blazePath.reset()
                blazePath.moveTo(sx + chestR * 0.72f, sy - chestR * 0.25f)
                blazePath.cubicTo(sx + chestR * 0.95f, sy + chestR * 0.28f, sx + chestR * 0.65f, sy + chestR * 0.92f, sx + chestR * 0.16f, sy + chestR * 0.85f)
                blazePath.cubicTo(sx + chestR * 0.42f, sy + chestR * 0.42f, sx + chestR * 0.46f, sy + chestR * 0.02f, sx + chestR * 0.72f, sy - chestR * 0.25f)
                blazePath.close()
                canvas.drawPath(blazePath, markingPaint)
            }
            DogBreed.TRICOLOR_BORDER_COLLIE -> {
                // White ruff collar & chest apron + tan shoulder kiss
                markingPaint.shader = null
                markingPaint.color = 0xFFF5F4F0.toInt()
                canvas.drawOval(sx + chestR * 0.10f, sy - chestR * 0.60f, sx + chestR * 0.92f, sy + chestR * 0.95f, markingPaint)
                // Tan trim along cheek-shoulder boundary and flank
                tanMarkingPaint.shader = null
                tanMarkingPaint.color = 0xFFC57B3A.toInt()
                canvas.drawOval(sx - chestR * 0.05f, sy + chestR * 0.35f, sx + chestR * 0.48f, sy + chestR * 0.82f, tanMarkingPaint)
                canvas.drawOval(hx - hipR * 0.38f, hy + hipR * 0.25f, hx + hipR * 0.22f, hy + hipR * 0.68f, tanMarkingPaint)
            }
            DogBreed.SMOOTH_CHOW -> {
                // Thick smooth ruff around chest/neck
                markingPaint.shader = null
                markingPaint.color = 0xFFE9A558.toInt()
                canvas.drawOval(sx - chestR * 0.08f, sy - chestR * 0.56f, sx + chestR * 0.92f, sy + chestR * 0.86f, markingPaint)
            }
            else -> {}
        }
        canvas.restore()
    }

    private fun drawFrontLeg(
        canvas: Canvas,
        breed: DogBreed,
        sx: Float,
        sy: Float,
        groundDist: Float,
        swingRad: Float,
        paint: Paint,
        baseUnit: Float,
        digLift: Float
    ) {
        val pawThickness = baseUnit * 0.12f * breed.bulkScale
        val upperLen = groundDist * 0.48f
        val lowerLen = groundDist * 0.48f - digLift * baseUnit * 0.28f
        val elbowX = sx - sin(swingRad) * upperLen * 0.35f + upperLen * 0.06f
        val elbowY = sy + cos(swingRad) * upperLen
        val wristX = elbowX + sin(swingRad * 1.15f) * lowerLen * 0.72f
        val wristY = min(0f - pawThickness * 0.35f, elbowY + cos(swingRad * 0.55f) * lowerLen)

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND

        // Muscular forearm tapering toward wrist
        paint.strokeWidth = pawThickness * 1.65f
        canvas.drawLine(sx - pawThickness * 0.25f, sy + pawThickness * 0.4f, elbowX, elbowY, paint)
        paint.strokeWidth = pawThickness * 1.12f
        canvas.drawLine(elbowX, elbowY, wristX, wristY, paint)
        paint.style = Paint.Style.FILL

        // Paw pad & toes
        drawPaw(canvas, breed, wristX, wristY, pawThickness, paint, isFront = true)
    }

    private fun drawHindLeg(
        canvas: Canvas,
        breed: DogBreed,
        hx: Float,
        hy: Float,
        groundDist: Float,
        swingRad: Float,
        paint: Paint,
        baseUnit: Float,
        isFarPee: Boolean = false,
        peeLift: Float = 0f
    ) {
        val pawThickness = baseUnit * 0.125f * breed.bulkScale
        val thighLen = groundDist * 0.52f
        val hockLen = groundDist * 0.46f

        if (peeLift > 0.05f && !isFarPee) {
            // Cocked hind leg outward/upward for Chow territory marking
            val kneeX = hx + thighLen * 0.42f * peeLift
            val kneeY = hy + thighLen * 0.35f * (1f - 0.55f * peeLift)
            val pawX = kneeX - hockLen * 0.28f
            val pawY = kneeY + hockLen * 0.48f
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = pawThickness * 1.95f
            canvas.drawLine(hx, hy, kneeX, kneeY, paint)
            paint.strokeWidth = pawThickness * 1.10f
            canvas.drawLine(kneeX, kneeY, pawX, pawY, paint)
            paint.style = Paint.Style.FILL
            drawPaw(canvas, breed, pawX, pawY, pawThickness, paint, isFront = false)
            return
        }

        // Realistic dog stifle-to-hock S-angulation
        val stifleX = hx + thighLen * 0.26f + sin(swingRad) * thighLen * 0.42f
        val stifleY = hy + thighLen * 0.58f
        val hockX = stifleX - thighLen * 0.28f + sin(swingRad) * thighLen * 0.25f
        val hockY = stifleY + hockLen * 0.42f
        val pawX = hockX + thighLen * 0.12f + sin(swingRad) * hockLen * 0.45f
        val pawY = min(0f - pawThickness * 0.35f, hockY + hockLen * 0.52f)

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = pawThickness * 2.15f
        canvas.drawLine(hx - pawThickness * 0.25f, hy + pawThickness * 0.2f, stifleX, stifleY, paint)
        paint.strokeWidth = pawThickness * 1.45f
        canvas.drawLine(stifleX, stifleY, hockX, hockY, paint)
        paint.strokeWidth = pawThickness * 1.05f
        canvas.drawLine(hockX, hockY, pawX, pawY, paint)
        paint.style = Paint.Style.FILL

        drawPaw(canvas, breed, pawX, pawY, pawThickness, paint, isFront = false)
    }

    private fun drawLyingLegs(
        canvas: Canvas,
        breed: DogBreed,
        sx: Float,
        sy: Float,
        hx: Float,
        hy: Float,
        paint: Paint,
        baseUnit: Float,
        isFarSide: Boolean
    ) {
        val pawThickness = baseUnit * 0.12f * breed.bulkScale
        val offset = if (isFarSide) baseUnit * 0.10f else 0f
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = pawThickness * 1.25f
        // Front leg extended forward holding bone
        canvas.drawLine(sx, sy + pawThickness * 0.6f, sx + baseUnit * 0.52f + offset, -pawThickness * 0.35f, paint)
        // Hind leg tucked back on ground
        canvas.drawLine(hx, hy + pawThickness * 0.4f, hx - baseUnit * 0.28f + offset, -pawThickness * 0.35f, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawPaw(
        canvas: Canvas,
        breed: DogBreed,
        px: Float,
        py: Float,
        pawThickness: Float,
        legPaint: Paint,
        isFront: Boolean
    ) {
        if (breed == DogBreed.TRICOLOR_BORDER_COLLIE) {
            // Crisp white Collie paws with tan upper hocks
            tanMarkingPaint.shader = null
            tanMarkingPaint.color = 0xFFC57B3A.toInt()
            canvas.drawCircle(px - pawThickness * 0.1f, py - pawThickness * 0.7f, pawThickness * 0.56f, tanMarkingPaint)
            markingPaint.shader = null
            markingPaint.color = 0xFFF4F3EE.toInt()
            rect.set(px - pawThickness * 0.45f, py - pawThickness * 0.22f, px + pawThickness * 1.05f, py + pawThickness * 0.52f)
            canvas.drawOval(rect, markingPaint)
        } else {
            rect.set(px - pawThickness * 0.42f, py - pawThickness * 0.20f, px + pawThickness * (if (isFront) 1.05f else 0.92f), py + pawThickness * 0.52f)
            canvas.drawOval(rect, legPaint)
        }
    }

    private fun drawTail(
        canvas: Canvas,
        dog: DogRenderState,
        hx: Float,
        hy: Float,
        bodyLen: Float,
        chestR: Float,
        paint: Paint,
        baseUnit: Float
    ) {
        val wag = sin(dog.tailPhase) * baseUnit * (if (dog.action == DogAction.PLAY_BOW || dog.action == DogAction.RUN) 0.26f else 0.14f)
        val startX = hx - bodyLen * 0.18f
        val startY = hy - chestR * 0.28f
        tailPath.reset()
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND

        when (dog.breed) {
            DogBreed.SMOOTH_CHOW -> {
                // High curled tail resting forward over the back
                paint.strokeWidth = baseUnit * 0.15f
                tailPath.moveTo(startX, startY)
                tailPath.cubicTo(
                    startX - baseUnit * 0.22f, startY - baseUnit * 0.34f,
                    startX + baseUnit * 0.12f, startY - baseUnit * 0.48f + wag * 0.4f,
                    startX + baseUnit * 0.26f, startY - baseUnit * 0.26f + wag * 0.3f
                )
                canvas.drawPath(tailPath, paint)
            }
            DogBreed.KANGAL -> {
                // Signature high shepherd crescent curl over the croup
                paint.strokeWidth = baseUnit * 0.135f
                tailPath.moveTo(startX, startY)
                tailPath.cubicTo(
                    startX - baseUnit * 0.35f, startY - baseUnit * 0.42f,
                    startX - baseUnit * 0.18f, startY - baseUnit * 0.72f + wag * 0.5f,
                    startX + baseUnit * 0.16f, startY - baseUnit * 0.58f + wag * 0.4f
                )
                canvas.drawPath(tailPath, paint)
            }
            DogBreed.TRICOLOR_BORDER_COLLIE -> {
                // Flowing brush tail with white tip
                paint.strokeWidth = baseUnit * 0.13f
                val tipX = startX - baseUnit * 0.62f
                val tipY = startY + baseUnit * 0.18f + wag
                tailPath.moveTo(startX, startY)
                tailPath.quadTo(startX - baseUnit * 0.34f, startY + baseUnit * 0.16f + wag * 0.4f, tipX, tipY)
                canvas.drawPath(tailPath, paint)
                markingPaint.shader = null
                markingPaint.color = 0xFFF4F3EE.toInt()
                canvas.drawCircle(tipX, tipY, baseUnit * 0.08f, markingPaint)
            }
            else -> {
                // Sleek tapered hound/lab whip tail
                paint.strokeWidth = baseUnit * 0.10f * dog.breed.heightScale.coerceAtMost(1.25f)
                val tipX = startX - baseUnit * 0.56f * dog.breed.lengthScale.coerceAtMost(1.25f)
                val tipY = startY - baseUnit * 0.22f + wag
                tailPath.moveTo(startX, startY)
                tailPath.quadTo(startX - baseUnit * 0.26f, startY - baseUnit * 0.08f + wag * 0.35f, tipX, tipY)
                canvas.drawPath(tailPath, paint)
            }
        }
        paint.style = Paint.Style.FILL
    }

    private fun drawNeckAndHead(
        canvas: Canvas,
        dog: DogRenderState,
        sx: Float,
        sy: Float,
        bodyLen: Float,
        chestR: Float,
        mainSh: LinearGradient,
        baseUnit: Float
    ) {
        val hScale = dog.breed.heightScale
        val neckLen = baseUnit * 0.46f * hScale.coerceAtMost(1.25f)
        val headPivotX = sx + chestR * 0.52f
        val headPivotY = sy - chestR * 0.22f

        val neckTopX = headPivotX + neckLen * 0.34f
        val neckTopY = headPivotY - neckLen * 0.72f

        // Muscular neck connecting chest to skull
        path.reset()
        path.moveTo(sx + chestR * 0.12f, sy - chestR * 0.58f)
        path.lineTo(neckTopX - chestR * 0.22f, neckTopY - chestR * 0.12f)
        path.lineTo(neckTopX + chestR * 0.34f, neckTopY + chestR * 0.30f)
        path.lineTo(sx + chestR * 0.78f, sy + chestR * 0.30f)
        path.close()
        furPaint.shader = mainSh
        canvas.drawPath(path, furPaint)

        // Chow fluffy neck mane or Collie white neck collar
        if (dog.breed == DogBreed.TRICOLOR_BORDER_COLLIE) {
            markingPaint.shader = null
            markingPaint.color = 0xFFF4F3EE.toInt()
            canvas.drawOval(sx + chestR * 0.18f, neckTopY + chestR * 0.05f, sx + chestR * 0.94f, sy + chestR * 0.28f, markingPaint)
        } else if (dog.breed == DogBreed.SMOOTH_CHOW) {
            markingPaint.shader = null
            markingPaint.color = 0xFFE39E4E.toInt()
            canvas.drawOval(neckTopX - chestR * 0.38f, neckTopY - chestR * 0.16f, neckTopX + chestR * 0.56f, sy + chestR * 0.20f, markingPaint)
        }

        // Head group with pitch rotation (for sniffing/digging/looking up)
        canvas.save()
        canvas.translate(neckTopX + chestR * 0.08f, neckTopY + chestR * 0.04f)
        canvas.rotate(dog.headPitchDeg)

        val craniumR = baseUnit * 0.24f * (0.85f + 0.20f * hScale) * dog.breed.bulkScale.coerceAtMost(1.12f)
        val muzzleLen = when (dog.breed) {
            DogBreed.GREY_GREAT_DANE, DogBreed.BLACK_GREAT_DANE -> craniumR * 1.48f
            DogBreed.KANGAL, DogBreed.BLACK_PIT_LAB -> craniumR * 1.18f
            DogBreed.TRICOLOR_BORDER_COLLIE -> craniumR * 1.24f
            DogBreed.SMOOTH_CHOW -> craniumR * 0.88f
        }
        val muzzleDepth = when (dog.breed) {
            DogBreed.GREY_GREAT_DANE, DogBreed.BLACK_GREAT_DANE -> craniumR * 0.72f
            DogBreed.KANGAL, DogBreed.BLACK_PIT_LAB -> craniumR * 0.74f
            DogBreed.SMOOTH_CHOW -> craniumR * 0.78f
            DogBreed.TRICOLOR_BORDER_COLLIE -> craniumR * 0.54f
        }

        // Far ear behind cranium
        drawEar(canvas, dog.breed, craniumR, isFar = true)

        // Cranium dome
        canvas.drawCircle(0f, 0f, craniumR, furPaint)

        // Anatomical muzzle & lower jaw
        val muzzleBaseY = -muzzleDepth * 0.14f
        rect.set(craniumR * 0.30f, muzzleBaseY, craniumR * 0.45f + muzzleLen, muzzleBaseY + muzzleDepth * 0.85f)
        canvas.drawRoundRect(rect, muzzleDepth * 0.35f, muzzleDepth * 0.35f, furPaint)

        // Hinged lower jaw (pants/chews/drags)
        val jawDrop = dog.jawOpen * craniumR * 0.34f
        canvas.save()
        canvas.translate(craniumR * 0.35f, muzzleBaseY + muzzleDepth * 0.65f)
        canvas.rotate(dog.jawOpen * 18f)
        rect.set(0f, -muzzleDepth * 0.16f, muzzleLen * 0.88f, muzzleDepth * 0.28f)
        canvas.drawRoundRect(rect, muzzleDepth * 0.15f, muzzleDepth * 0.15f, furPaint)
        if (dog.jawOpen > 0.22f && !dog.hasBoneInMouth) {
            tonguePaint.shader = null
            tonguePaint.color = if (dog.breed == DogBreed.SMOOTH_CHOW) 0xFF3E3556.toInt() else 0xFFE67782.toInt()
            canvas.drawOval(muzzleLen * 0.25f, muzzleDepth * 0.02f, muzzleLen * 0.82f, muzzleDepth * 0.44f, tonguePaint)
        }
        canvas.restore()

        // Breed face markings (Kangal black mask / Collie white blaze & tan cheek / Grey Dane darker muzzle)
        when (dog.breed) {
            DogBreed.KANGAL -> {
                maskPaint.shader = null
                maskPaint.color = 0xFF1F1B18.toInt()
                rect.set(craniumR * 0.36f, muzzleBaseY - muzzleDepth * 0.05f, craniumR * 0.46f + muzzleLen, muzzleBaseY + muzzleDepth * 0.90f)
                canvas.drawRoundRect(rect, muzzleDepth * 0.35f, muzzleDepth * 0.35f, maskPaint)
            }
            DogBreed.TRICOLOR_BORDER_COLLIE -> {
                markingPaint.shader = null
                markingPaint.color = 0xFFF5F4F0.toInt()
                canvas.drawOval(craniumR * 0.38f, muzzleBaseY + muzzleDepth * 0.12f, craniumR * 0.46f + muzzleLen, muzzleBaseY + muzzleDepth * 0.88f, markingPaint)
                tanMarkingPaint.shader = null
                tanMarkingPaint.color = 0xFFC57B3A.toInt()
                canvas.drawCircle(craniumR * 0.08f, craniumR * 0.30f, craniumR * 0.32f, tanMarkingPaint)
            }
            DogBreed.GREY_GREAT_DANE -> {
                maskPaint.shader = null
                maskPaint.color = 0x66272B30
                rect.set(craniumR * 0.44f, muzzleBaseY, craniumR * 0.45f + muzzleLen, muzzleBaseY + muzzleDepth * 0.72f)
                canvas.drawRoundRect(rect, muzzleDepth * 0.30f, muzzleDepth * 0.30f, maskPaint)
            }
            else -> {}
        }

        // Wet nose with specular catchlight
        val noseX = craniumR * 0.44f + muzzleLen * 0.95f
        val noseY = muzzleBaseY + muzzleDepth * 0.18f
        nosePaint.shader = null
        nosePaint.color = 0xFF111316.toInt()
        canvas.drawOval(noseX - craniumR * 0.16f, noseY - craniumR * 0.12f, noseX + craniumR * 0.11f, noseY + craniumR * 0.13f, nosePaint)
        highlightPaint.shader = null
        highlightPaint.color = 0x88FFFFFF.toInt()
        canvas.drawCircle(noseX - craniumR * 0.04f, noseY - craniumR * 0.04f, craniumR * 0.045f, highlightPaint)

        // Bone held in mouth if carrying or chewing
        if (dog.hasBoneInMouth && jawDrop >= 0f) {
            drawBone(canvas, craniumR * 0.42f + muzzleLen * 0.72f, muzzleBaseY + muzzleDepth * 0.65f, 12f, craniumR * 1.45f, 1f)
        }

        // Realistic eye with iris + pupil + specular reflection
        val eyeX = craniumR * 0.40f
        val eyeY = -craniumR * 0.18f
        val eyeR = craniumR * 0.17f
        if (dog.blinkAmount > 0.75f) {
            eyePaint.shader = null
            eyePaint.color = 0xFF161618.toInt()
            eyePaint.strokeWidth = max(1.5f, craniumR * 0.08f)
            eyePaint.style = Paint.Style.STROKE
            canvas.drawLine(eyeX - eyeR, eyeY, eyeX + eyeR, eyeY, eyePaint)
            eyePaint.style = Paint.Style.FILL
        } else {
            eyePaint.shader = null
            eyePaint.color = 0xFF5D3A1A.toInt()
            canvas.drawCircle(eyeX, eyeY, eyeR, eyePaint)
            eyePaint.color = 0xFF0E0F12.toInt()
            canvas.drawCircle(eyeX + eyeR * 0.10f, eyeY, eyeR * 0.60f, eyePaint)
            highlightPaint.color = 0xE8FFFFFF.toInt()
            canvas.drawCircle(eyeX - eyeR * 0.25f, eyeY - eyeR * 0.25f, eyeR * 0.30f, highlightPaint)
        }

        // Near ear in front
        drawEar(canvas, dog.breed, craniumR, isFar = false)

        canvas.restore()
    }

    private fun drawEar(canvas: Canvas, breed: DogBreed, craniumR: Float, isFar: Boolean) {
        val dx = if (isFar) craniumR * 0.16f else -craniumR * 0.18f
        val dy = if (isFar) -craniumR * 0.62f else -craniumR * 0.56f
        earPath.reset()
        maskPaint.shader = null
        maskPaint.color = when (breed) {
            DogBreed.KANGAL -> 0xFF231D18.toInt()
            DogBreed.GREY_GREAT_DANE -> if (isFar) 0xFF525962.toInt() else 0xFF6B737D.toInt()
            DogBreed.BLACK_GREAT_DANE, DogBreed.BLACK_PIT_LAB -> if (isFar) 0xFF14161A.toInt() else 0xFF24282F.toInt()
            DogBreed.TRICOLOR_BORDER_COLLIE -> if (isFar) 0xFF121418.toInt() else 0xFF23262D.toInt()
            DogBreed.SMOOTH_CHOW -> if (isFar) 0xFFA25A1B.toInt() else 0xFFC8792E.toInt()
        }

        when (breed) {
            DogBreed.SMOOTH_CHOW -> {
                // Small triangular pricked forward Chow ears
                earPath.moveTo(dx - craniumR * 0.20f, dy + craniumR * 0.18f)
                earPath.lineTo(dx + craniumR * 0.04f, dy - craniumR * 0.52f)
                earPath.lineTo(dx + craniumR * 0.24f, dy + craniumR * 0.18f)
                earPath.close()
            }
            DogBreed.TRICOLOR_BORDER_COLLIE -> {
                // Semi-prick Collie ears with tipped fold
                earPath.moveTo(dx - craniumR * 0.22f, dy + craniumR * 0.18f)
                earPath.lineTo(dx - craniumR * 0.04f, dy - craniumR * 0.58f)
                earPath.lineTo(dx + craniumR * 0.34f, dy - craniumR * 0.36f)
                earPath.lineTo(dx + craniumR * 0.22f, dy + craniumR * 0.16f)
                earPath.close()
            }
            DogBreed.GREY_GREAT_DANE, DogBreed.BLACK_GREAT_DANE -> {
                // Large natural floppy Dane triangular flaps
                earPath.moveTo(dx - craniumR * 0.20f, dy + craniumR * 0.08f)
                earPath.lineTo(dx + craniumR * 0.22f, dy + craniumR * 0.05f)
                earPath.lineTo(dx - craniumR * 0.05f, dy + craniumR * 1.15f)
                earPath.close()
            }
            else -> {
                // Kangal / Pit-Lab drop rose/V-shaped ears
                earPath.moveTo(dx - craniumR * 0.18f, dy + craniumR * 0.05f)
                earPath.lineTo(dx + craniumR * 0.22f, dy + craniumR * 0.06f)
                earPath.lineTo(dx + craniumR * 0.06f, dy + craniumR * 0.88f)
                earPath.close()
            }
        }
        canvas.drawPath(earPath, maskPaint)
    }

    private fun drawSleepingDog(
        canvas: Canvas,
        dog: DogRenderState,
        bodyLen: Float,
        chestR: Float,
        baseUnit: Float
    ) {
        val curlW = bodyLen * 0.86f
        val curlH = chestR * 1.15f + sin(dog.sleepBreathPhase) * baseUnit * 0.025f
        val sh = mainShader(dog.breed)
        matrix.reset()
        matrix.setScale(curlW * 0.55f, curlH * 0.65f)
        matrix.postTranslate(dog.x, dog.y - curlH * 0.52f)
        sh.setLocalMatrix(matrix)
        furPaint.shader = sh

        // Curled torso loaf
        rect.set(dog.x - curlW * 0.5f, dog.y - curlH, dog.x + curlW * 0.5f, dog.y + curlH * 0.08f)
        canvas.drawRoundRect(rect, curlH * 0.52f, curlH * 0.52f, furPaint)

        // Curled head resting on front paws
        val headX = dog.x + dog.facing * curlW * 0.28f
        val headY = dog.y - curlH * 0.42f
        val headR = chestR * 0.68f
        canvas.drawCircle(headX, headY, headR, furPaint)

        // Closed peaceful eyelid arc
        eyePaint.shader = null
        eyePaint.color = 0xFF151618.toInt()
        eyePaint.style = Paint.Style.STROKE
        eyePaint.strokeWidth = max(1.6f, baseUnit * 0.03f)
        canvas.drawArc(headX - headR * 0.2f, headY - headR * 0.2f, headX + headR * 0.5f, headY + headR * 0.3f, 15f, 140f, false, eyePaint)
        eyePaint.style = Paint.Style.FILL

        // Floating Z's when asleep
        zzzPaint.textSize = baseUnit * 0.24f
        for (i in 0..2) {
            val t = ((dog.zzzPhase + i * 0.33f) % 1f)
            val a = ((1f - t) * 210f).toInt().coerceIn(0, 255)
            zzzPaint.color = Color.argb(a, 240, 246, 255)
            canvas.drawText("z", headX + dog.facing * baseUnit * (0.24f + t * 0.18f), headY - baseUnit * (0.35f + t * 0.65f), zzzPaint)
        }
    }

    private fun drawBone(canvas: Canvas, x: Float, y: Float, angleDeg: Float, length: Float, alpha: Float) {
        val a = (alpha * 255f).toInt().coerceIn(0, 255)
        bonePaint.shader = null
        bonePaint.color = Color.argb(a, 242, 234, 214)
        val half = length * 0.5f
        val knob = length * 0.14f
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(angleDeg)
        rect.set(-half, -knob * 0.55f, half, knob * 0.55f)
        canvas.drawRect(rect, bonePaint)
        canvas.drawCircle(-half, -knob * 0.6f, knob, bonePaint)
        canvas.drawCircle(-half, knob * 0.6f, knob, bonePaint)
        canvas.drawCircle(half, -knob * 0.6f, knob, bonePaint)
        canvas.drawCircle(half, knob * 0.6f, knob, bonePaint)
        bonePaint.color = Color.argb((a * 0.45f).toInt().coerceIn(0, 255), 182, 166, 138)
        canvas.drawLine(-half * 0.6f, knob * 0.22f, half * 0.6f, knob * 0.22f, bonePaint)
        canvas.restore()
    }

    private fun drawPeeStream(
        canvas: Canvas,
        sx: Float,
        sy: Float,
        targetXRel: Float,
        targetYRel: Float,
        progress: Float,
        baseUnit: Float
    ) {
        val ctrlX = (sx + targetXRel) * 0.52f
        val ctrlY = min(sy, targetYRel) - baseUnit * 0.14f
        val endX = sx + (targetXRel - sx) * progress
        val endY = sy + (targetYRel - sy) * progress
        streamPath.reset()
        streamPath.moveTo(sx, sy)
        streamPath.quadTo(ctrlX, ctrlY, endX, endY)
        propPaint.shader = null
        propPaint.color = 0xCCF2CA3C.toInt()
        propPaint.style = Paint.Style.STROKE
        propPaint.strokeCap = Paint.Cap.ROUND
        propPaint.strokeWidth = max(2f, baseUnit * 0.045f)
        canvas.drawPath(streamPath, propPaint)
        propPaint.style = Paint.Style.FILL
    }
}
