package com.screencompanions.app.characters.aviator

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Mutable 3D-to-2D projected vertex container (reused across frames for zero GC churn).
 */
class ProjectedPoint(
    var x: Float = 0f,
    var y: Float = 0f,
    var z: Float = 0f,
    var scale: Float = 1f
)

/**
 * Critically damped spring scalar for smooth, natural 3D turns, head lead/follow,
 * landing squash-and-stretch, and vehicle banking/suspension.
 */
class SpringScalar(initialValue: Float = 0f) {
    var value: Float = initialValue
    var velocity: Float = 0f

    fun snap(v: Float) {
        value = v
        velocity = 0f
    }

    fun step(target: Float, dt: Float, omega: Float = 11f, damping: Float = 0.92f): Float {
        val clampedDt = dt.coerceIn(0.001f, 0.045f)
        val disp = value - target
        val accel = -omega * omega * disp - 2f * damping * omega * velocity
        velocity += accel * clampedDt
        value += velocity * clampedDt
        return value
    }

    fun stepAngleDeg(targetDeg: Float, dt: Float, omega: Float = 11f, damping: Float = 0.92f): Float {
        val diff = Rig3DMath.shortestAngleDeltaDeg(value, targetDeg)
        val unwrappedTarget = value + diff
        step(unwrappedTarget, dt, omega, damping)
        value = Rig3DMath.wrapAngleDeg(value)
        return value
    }
}

/**
 * Lightweight 3D rotation, perspective projection, and 2-bone IK math utilities.
 * Coordinate convention: +X right, +Y down, +Z toward viewer.
 * +yaw turns +Z nose toward +X; +pitch nods +Z nose toward +Y (down); +roll tilts clockwise.
 */
object Rig3DMath {

    private const val DEG_TO_RAD = 0.017453292f
    private const val RAD_TO_DEG = 57.29578f

    fun degToRad(deg: Float): Float = deg * DEG_TO_RAD

    fun radToDeg(rad: Float): Float = rad * RAD_TO_DEG

    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    fun clamp(v: Float, minVal: Float, maxVal: Float): Float = min(maxVal, max(minVal, v))

    fun smoothStep(t: Float): Float {
        val c = clamp(t, 0f, 1f)
        return c * c * (3f - 2f * c)
    }

    fun wrapAngleDeg(deg: Float): Float {
        var a = deg % 360f
        if (a > 180f) a -= 360f
        if (a < -180f) a += 360f
        return a
    }

    fun shortestAngleDeltaDeg(fromDeg: Float, toDeg: Float): Float {
        return wrapAngleDeg(toDeg - fromDeg)
    }

    fun lerpAngleDeg(fromDeg: Float, toDeg: Float, t: Float): Float {
        return wrapAngleDeg(fromDeg + shortestAngleDeltaDeg(fromDeg, toDeg) * t)
    }

    fun expDecay(current: Float, target: Float, lambda: Float, dt: Float): Float {
        val alpha = 1f - exp((-lambda * dt.coerceIn(0f, 0.05f)).toDouble()).toFloat()
        return current + (target - current) * alpha
    }

    fun project3D(
        x: Float,
        y: Float,
        z: Float,
        yawRad: Float,
        pitchRad: Float,
        rollRad: Float,
        focalLen: Float,
        out: ProjectedPoint
    ) {
        val cy = cos(yawRad)
        val sy = sin(yawRad)
        val x1 = x * cy + z * sy
        val z1 = -x * sy + z * cy

        val cp = cos(pitchRad)
        val sp = sin(pitchRad)
        val y2 = y * cp + z1 * sp
        val z2 = -y * sp + z1 * cp

        val cr = cos(rollRad)
        val sr = sin(rollRad)
        val x3 = x1 * cr - y2 * sr
        val y3 = x1 * sr + y2 * cr

        val safeFocal = focalLen.coerceAtLeast(40f)
        val denom = (safeFocal - z2).coerceAtLeast(safeFocal * 0.45f)
        val persp = (safeFocal / denom).coerceIn(0.78f, 1.26f)

        out.x = x3 * persp
        out.y = y3 * persp
        out.z = z2
        out.scale = persp
    }

    /**
     * Exact analytical 2-bone IK solver in 2D plane.
     * outJoint[0] = jointX, outJoint[1] = jointY, outJoint[2] = clampedEndX, outJoint[3] = clampedEndY.
     */
    fun solveTwoBone2D(
        rootX: Float,
        rootY: Float,
        targetX: Float,
        targetY: Float,
        len1: Float,
        len2: Float,
        bendDir: Float,
        outJoint: FloatArray
    ) {
        val dx = targetX - rootX
        val dy = targetY - rootY
        val rawDist = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(0.001f)
        val minReach = abs(len1 - len2) + 0.05f
        val maxReach = (len1 + len2 - 0.05f).coerceAtLeast(minReach + 0.05f)
        val dist = rawDist.coerceIn(minReach, maxReach)

        val ux = dx / rawDist
        val uy = dy / rawDist

        val endX = rootX + ux * dist
        val endY = rootY + uy * dist

        val a = ((len1 * len1 - len2 * len2 + dist * dist) / (2f * dist)).coerceIn(-len1, len1)
        val hSq = (len1 * len1 - a * a).coerceAtLeast(0f)
        val h = sqrt(hSq)

        val px = -uy * bendDir
        val py = ux * bendDir

        outJoint[0] = rootX + ux * a + px * h
        outJoint[1] = rootY + uy * a + py * h
        outJoint[2] = endX
        outJoint[3] = endY
    }
}

/**
 * Zero-allocation volumetric storybook shader & material library.
 * All unit-space RadialGradient and LinearGradient instances are created once on init
 * and positioned dynamically per primitive via Shader.setLocalMatrix(Matrix).
 */
class VolumetricMaterials {

    private val shaderMatrix = Matrix()

    // ---- Shared Hand-Inked Espresso-Charcoal Linework ----
    val inkOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1F1815")
    }
    val inkInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1F1815")
    }
    val inkFinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#2A211D")
    }
    val stitchDashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#4F2A12")
    }

    // ---- Unit Shaders (Radius 1.0 or (0,-1)->(0,1)) ----
    private val furSphereShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.parseColor("#FFFFFF"),
            Color.parseColor("#FDFBF8"),
            Color.parseColor("#ECEAE5"),
            Color.parseColor("#D4D2CE"),
            Color.parseColor("#E2E0DC")
        ),
        floatArrayOf(0f, 0.42f, 0.76f, 0.94f, 1f),
        Shader.TileMode.CLAMP
    )
    private val furShadedSphereShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.parseColor("#F2F0EC"),
            Color.parseColor("#DFDDD8"),
            Color.parseColor("#C6C3BD"),
            Color.parseColor("#B8B4AE")
        ),
        floatArrayOf(0f, 0.48f, 0.88f, 1f),
        Shader.TileMode.CLAMP
    )
    private val leatherSphereShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.parseColor("#D4935E"),
            Color.parseColor("#9A5A32"),
            Color.parseColor("#68371B"),
            Color.parseColor("#43200E"),
            Color.parseColor("#6A3B1E")
        ),
        floatArrayOf(0f, 0.32f, 0.70f, 0.92f, 1f),
        Shader.TileMode.CLAMP
    )
    private val leatherFlapShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.parseColor("#AE6E43"),
            Color.parseColor("#754222"),
            Color.parseColor("#472410"),
            Color.parseColor("#653A1E")
        ),
        floatArrayOf(0f, 0.42f, 0.86f, 1f),
        Shader.TileMode.CLAMP
    )
    private val velvetBlackShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.parseColor("#544C50"),
            Color.parseColor("#2A2527"),
            Color.parseColor("#161314"),
            Color.parseColor("#241F21")
        ),
        floatArrayOf(0f, 0.40f, 0.86f, 1f),
        Shader.TileMode.CLAMP
    )
    private val brassLinearShader = LinearGradient(
        0f, -1f, 0f, 1f,
        intArrayOf(
            Color.parseColor("#FFF4C2"),
            Color.parseColor("#E5AC4C"),
            Color.parseColor("#9C6821"),
            Color.parseColor("#E3B45A")
        ),
        floatArrayOf(0f, 0.36f, 0.78f, 1f),
        Shader.TileMode.CLAMP
    )
    private val chromeLinearShader = LinearGradient(
        0f, -1f, 0f, 1f,
        intArrayOf(
            Color.parseColor("#FFFFFF"),
            Color.parseColor("#DDE5EE"),
            Color.parseColor("#7E8E9F"),
            Color.parseColor("#E6EDF5")
        ),
        floatArrayOf(0f, 0.38f, 0.78f, 1f),
        Shader.TileMode.CLAMP
    )
    private val goggleLensShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.parseColor("#F0FBFF"),
            Color.parseColor("#8ED3F0"),
            Color.parseColor("#3E78A6"),
            Color.parseColor("#244766")
        ),
        floatArrayOf(0f, 0.40f, 0.82f, 1f),
        Shader.TileMode.CLAMP
    )
    private val scarletCylinderShader = LinearGradient(
        0f, -1f, 0f, 1f,
        intArrayOf(
            Color.parseColor("#FF7E7E"),
            Color.parseColor("#E22B2B"),
            Color.parseColor("#A8151A"),
            Color.parseColor("#780C11"),
            Color.parseColor("#C21F23")
        ),
        floatArrayOf(0f, 0.28f, 0.68f, 0.90f, 1f),
        Shader.TileMode.CLAMP
    )
    private val scarletSphereShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.parseColor("#FF7E7E"),
            Color.parseColor("#E22B2B"),
            Color.parseColor("#A8151A"),
            Color.parseColor("#780C11"),
            Color.parseColor("#C21F23")
        ),
        floatArrayOf(0f, 0.32f, 0.72f, 0.92f, 1f),
        Shader.TileMode.CLAMP
    )
    private val scarletClothShader = LinearGradient(
        0f, -1f, 0f, 1f,
        intArrayOf(
            Color.parseColor("#F45656"),
            Color.parseColor("#DC2828"),
            Color.parseColor("#8E1418")
        ),
        floatArrayOf(0f, 0.45f, 1f),
        Shader.TileMode.CLAMP
    )
    private val oakWoodShader = LinearGradient(
        0f, -1f, 0f, 1f,
        intArrayOf(
            Color.parseColor("#E9C092"),
            Color.parseColor("#C78D56"),
            Color.parseColor("#8C5629")
        ),
        floatArrayOf(0f, 0.46f, 1f),
        Shader.TileMode.CLAMP
    )
    private val barkLogShader = LinearGradient(
        0f, -1f, 0f, 1f,
        intArrayOf(
            Color.parseColor("#8D5B34"),
            Color.parseColor("#6A3F1F"),
            Color.parseColor("#3E210D")
        ),
        floatArrayOf(0f, 0.45f, 1f),
        Shader.TileMode.CLAMP
    )
    private val basketballShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.parseColor("#FFB070"),
            Color.parseColor("#EA6B45"),
            Color.parseColor("#AC3B1E"),
            Color.parseColor("#D45532")
        ),
        floatArrayOf(0f, 0.35f, 0.86f, 1f),
        Shader.TileMode.CLAMP
    )
    private val goldStarShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.parseColor("#FFF8D4"),
            Color.parseColor("#FFD45E"),
            Color.parseColor("#E09322")
        ),
        floatArrayOf(0f, 0.48f, 1f),
        Shader.TileMode.CLAMP
    )
    private val softShadowShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.argb(96, 14, 18, 28),
            Color.argb(46, 14, 18, 28),
            Color.argb(0, 14, 18, 28)
        ),
        floatArrayOf(0f, 0.56f, 1f),
        Shader.TileMode.CLAMP
    )
    private val lampGlowShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.argb(136, 255, 240, 165),
            Color.argb(66, 255, 214, 96),
            Color.argb(24, 255, 196, 68),
            Color.argb(0, 255, 190, 60)
        ),
        floatArrayOf(0f, 0.38f, 0.72f, 1f),
        Shader.TileMode.CLAMP
    )
    private val fireGlowShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.argb(148, 255, 232, 134),
            Color.argb(74, 255, 140, 32),
            Color.argb(26, 236, 72, 8),
            Color.argb(0, 224, 58, 0)
        ),
        floatArrayOf(0f, 0.40f, 0.74f, 1f),
        Shader.TileMode.CLAMP
    )
    private val warmBounceTintShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.argb(115, 255, 214, 120),
            Color.argb(45, 255, 182, 80),
            Color.argb(0, 255, 160, 60)
        ),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP
    )
    private val smokePuffShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.argb(228, 255, 255, 255),
            Color.argb(145, 234, 240, 248),
            Color.argb(0, 212, 222, 236)
        ),
        floatArrayOf(0f, 0.56f, 1f),
        Shader.TileMode.CLAMP
    )
    private val propDiscShader = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(
            Color.argb(92, 255, 255, 255),
            Color.argb(48, 226, 232, 240),
            Color.argb(0, 203, 213, 225)
        ),
        floatArrayOf(0f, 0.65f, 1f),
        Shader.TileMode.CLAMP
    )

    // ---- Volumetric Material Paints ----
    val furSpherePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = furSphereShader
    }
    val furShadedSpherePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = furShadedSphereShader
    }
    val furRimHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(175, 255, 255, 255)
    }
    val furAoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(46, 98, 92, 86)
    }
    val helmetGlossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(115, 255, 220, 185)
    }
    val leatherSpherePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = leatherSphereShader
    }
    val leatherFlapPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = leatherFlapShader
    }
    val strapDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#3D2212")
    }
    val velvetBlackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = velvetBlackShader
    }
    val brassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = brassLinearShader
    }
    val chromePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = chromeLinearShader
    }
    val chromeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#E2E8F0")
    }
    val goggleLensPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = goggleLensShader
    }
    val scarletCylinderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = scarletCylinderShader
    }
    val scarletSpherePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = scarletSphereShader
    }
    val scarletClothPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = scarletClothShader
    }
    val scarletClothShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(72, 90, 10, 14)
    }
    val scarletSpecularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(175, 255, 178, 178)
    }
    val oakWoodPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = oakWoodShader
    }
    val oakBevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#7D4A22")
    }
    val barkLogPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = barkLogShader
    }
    val basketballPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = basketballShader
    }
    val goldStarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = goldStarShader
    }
    val softShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = softShadowShader
    }
    val lampGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = lampGlowShader
    }
    val fireGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = fireGlowShader
    }
    val warmBounceTintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = warmBounceTintShader
    }
    val smokePuffPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = smokePuffShader
    }
    val softSmokeTrailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = smokePuffShader
    }
    val propDiscPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = propDiscShader
    }
    val propSweepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(118, 255, 255, 255)
    }
    val propRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.argb(95, 226, 232, 240)
    }
    val glintWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#FAFEFF")
    }
    val glintDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FFFFFF")
    }
    val tonguePinkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F28482")
    }
    val glassesWirePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#352E2B")
    }
    val glassesTintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(110, 228, 246, 255)
    }
    val earSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(95, 118, 106, 112)
    }

    fun syncStrokeWidths(u: Float) {
        inkOuterPaint.strokeWidth = (1.52f * u).coerceAtLeast(1.35f)
        inkInnerPaint.strokeWidth = (0.94f * u).coerceAtLeast(0.85f)
        inkFinePaint.strokeWidth = (0.76f * u).coerceAtLeast(0.68f)
        stitchDashPaint.strokeWidth = (0.90f * u).coerceAtLeast(0.8f)
        glintWhitePaint.strokeWidth = (1.20f * u).coerceAtLeast(0.95f)
        glassesWirePaint.strokeWidth = (1.28f * u).coerceAtLeast(1.1f)
        strapDarkPaint.strokeWidth = (2.1f * u).coerceAtLeast(1.6f)
        scarletSpecularPaint.strokeWidth = (1.5f * u).coerceAtLeast(1.2f)
        propRingPaint.strokeWidth = (1.15f * u).coerceAtLeast(0.95f)
        chromeStrokePaint.strokeWidth = (1.35f * u).coerceAtLeast(1.0f)
    }

    fun configureSphere(
        paint: Paint,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        lightOffsetX: Float = -0.30f,
        lightOffsetY: Float = -0.34f
    ) {
        val sx = (abs(rx) * 1.32f).coerceAtLeast(0.5f)
        val sy = (abs(ry) * 1.32f).coerceAtLeast(0.5f)
        shaderMatrix.reset()
        shaderMatrix.postScale(sx, sy)
        shaderMatrix.postTranslate(cx + lightOffsetX * rx, cy + lightOffsetY * ry)
        paint.shader?.setLocalMatrix(shaderMatrix)
    }

    fun configureLinear(
        paint: Paint,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float
    ) {
        val dx = x1 - x0
        val dy = y1 - y0
        val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
        val halfLen = (len * 0.5f).coerceAtLeast(0.5f)
        val mx = (x0 + x1) * 0.5f
        val my = (y0 + y1) * 0.5f
        val angleDeg = Rig3DMath.radToDeg(atan2(-dx, dy))

        shaderMatrix.reset()
        shaderMatrix.postScale(1f, halfLen)
        shaderMatrix.postRotate(angleDeg)
        shaderMatrix.postTranslate(mx, my)
        paint.shader?.setLocalMatrix(shaderMatrix)
    }

    fun drawSoftShadow(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        alphaScale: Float = 1f
    ) {
        val safeRx = abs(rx).coerceAtLeast(1f)
        val safeRy = abs(ry).coerceAtLeast(1f)
        shaderMatrix.reset()
        shaderMatrix.postScale(safeRx, safeRy)
        shaderMatrix.postTranslate(cx, cy)
        softShadowShader.setLocalMatrix(shaderMatrix)
        softShadowPaint.alpha = (255f * alphaScale.coerceIn(0f, 1.5f)).toInt().coerceIn(0, 255)
        canvas.drawOval(cx - safeRx, cy - safeRy, cx + safeRx, cy + safeRy, softShadowPaint)
    }

    fun drawRadialGlow(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radiusX: Float,
        radiusY: Float = radiusX,
        paint: Paint,
        alpha: Int = 255
    ) {
        val rx = abs(radiusX).coerceAtLeast(1f)
        val ry = abs(radiusY).coerceAtLeast(1f)
        shaderMatrix.reset()
        shaderMatrix.postScale(rx, ry)
        shaderMatrix.postTranslate(cx, cy)
        paint.shader?.setLocalMatrix(shaderMatrix)
        paint.alpha = alpha.coerceIn(0, 255)
        canvas.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, paint)
    }
}
