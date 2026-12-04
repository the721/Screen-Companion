package com.screencompanions.app.render3d

import android.opengl.GLES30
import android.opengl.Matrix
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Hardware-accelerated 3D 1973 Cessna 177 Cardinal RG model.
 *
 * Local coordinate convention:
 * - +Z forward (nose/propeller)
 * - +Y dorsal up (vertical fin, high cantilever wing)
 * - +X starboard wing
 *
 * Separated into three meshes so the propeller spins cleanly by itself while
 * the airframe has zero static/painted propeller blades, and the landing gear
 * retracts cleanly inside the belly in cruise flight.
 */
class Cardinal3DModel {
    private val airframeMesh: GpuMesh
    private val gearMesh: GpuMesh
    private val propMesh: GpuMesh

    // Pre-allocated scratch matrices to eliminate per-frame heap allocations.
    private val baseModelMatrix = FloatArray(16)
    private val basisMatrix = FloatArray(16)
    private val partMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    init {
        val builder = Mesh3DBuilder()
        airframeMesh = buildAirframe(builder)
        builder.reset()
        gearMesh = buildLandingGear(builder)
        builder.reset()
        propMesh = buildPropeller(builder)
    }

    fun release() {
        airframeMesh.release()
        gearMesh.release()
        propMesh.release()
    }

    fun render(
        shaders: Stage3DShaders,
        softDisc: SoftDiscMesh,
        viewProjMatrix: FloatArray,
        camPosX: Float,
        camPosY: Float,
        camPosZ: Float,
        screenW: Float,
        screenH: Float,
        density: Float,
        plane: Plane3DSnapshot,
        smokes: Array<Smoke3DSnapshot>,
        smokeCount: Int
    ) {
        // Render 3D smoke trail puffs behind the aircraft first with blended alpha
        if (smokeCount > 0) {
            renderSmokes(shaders, softDisc, viewProjMatrix, screenW, screenH, smokes, smokeCount)
        }

        if (!plane.visible || plane.alpha <= 0.01f) return

        // Map Android screen pixels (+Y down) into GL world units at z = 0 (+Y up, +Z toward viewer)
        val wx = plane.screenXPx - screenW * 0.5f
        val wy = screenH * 0.5f - plane.screenYPx
        val wz = plane.depthNorm * 80f

        val modelScale = 112f * density * plane.scale

        // Orthonormal gimbal-free flight frame from 3D forward tangent + roll angle
        var fx = plane.forwardX
        var fy = plane.forwardY
        var fz = plane.forwardZ
        val fLen = sqrt(fx * fx + fy * fy + fz * fz)
        if (fLen < 1e-5f) {
            fx = 1f; fy = 0f; fz = 0f
        } else {
            fx /= fLen; fy /= fLen; fz /= fLen
        }

        // Reference world up; smoothly blend away if flight nose is near vertical
        var upRefX = 0f
        var upRefY = 1f
        var upRefZ = 0f
        if (abs(fy) > 0.96f) {
            upRefY = 0f
            upRefZ = -1f
        }

        // R0 = normalize(cross(upRef, F)) -> starboard (+X) when upright (+Y x +Z = +X)
        var r0x = upRefY * fz - upRefZ * fy
        var r0y = upRefZ * fx - upRefX * fz
        var r0z = upRefX * fy - upRefY * fx
        val r0Len = sqrt(r0x * r0x + r0y * r0y + r0z * r0z).coerceAtLeast(1e-5f)
        r0x /= r0Len; r0y /= r0Len; r0z /= r0Len

        // U0 = normalize(cross(F, R0))
        var u0x = fy * r0z - fz * r0y
        var u0y = fz * r0x - fx * r0z
        var u0z = fx * r0y - fy * r0x
        val u0Len = sqrt(u0x * u0x + u0y * u0y + u0z * u0z).coerceAtLeast(1e-5f)
        u0x /= u0Len; u0y /= u0Len; u0z /= u0Len

        // Bank / barrel roll around forward axis +F
        val rollRad = plane.rollDeg * (PI.toFloat() / 180f)
        val cRoll = cos(rollRad)
        val sRoll = sin(rollRad)

        val rx = r0x * cRoll - u0x * sRoll
        val ry = r0y * cRoll - u0y * sRoll
        val rz = r0z * cRoll - u0z * sRoll

        val ux = r0x * sRoll + u0x * cRoll
        val uy = r0y * sRoll + u0y * cRoll
        val uz = r0z * sRoll + u0z * cRoll

        // Build column-major 4x4 basis matrix [R, U, F, T]
        basisMatrix[0] = rx; basisMatrix[1] = ry; basisMatrix[2] = rz; basisMatrix[3] = 0f
        basisMatrix[4] = ux; basisMatrix[5] = uy; basisMatrix[6] = uz; basisMatrix[7] = 0f
        basisMatrix[8] = fx; basisMatrix[9] = fy; basisMatrix[10] = fz; basisMatrix[11] = 0f
        basisMatrix[12] = 0f; basisMatrix[13] = 0f; basisMatrix[14] = 0f; basisMatrix[15] = 1f

        Matrix.setIdentityM(baseModelMatrix, 0)
        Matrix.translateM(baseModelMatrix, 0, wx, wy, wz)
        Matrix.multiplyMM(partMatrix, 0, baseModelMatrix, 0, basisMatrix, 0)
        Matrix.scaleM(partMatrix, 0, modelScale, modelScale, modelScale)
        System.arraycopy(partMatrix, 0, baseModelMatrix, 0, 16)

        GLES30.glUseProgram(shaders.litProgram)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(true)
        GLES30.glUniform3f(shaders.uLitViewPos, camPosX, camPosY, camPosZ)
        GLES30.glUniform1f(shaders.uLitAlpha, plane.alpha)
        GLES30.glUniform1f(shaders.uLitSpecPower, 46f)
        GLES30.glUniform1f(shaders.uLitSpecStrength, 0.42f)
        GLES30.glUniform1f(shaders.uLitRimStrength, 0.28f)
        GLES30.glUniform3f(shaders.uLitTint, 1f, 1f, 1f)

        // 1. Airframe (zero propeller blades on fuselage)
        Matrix.multiplyMM(mvpMatrix, 0, viewProjMatrix, 0, baseModelMatrix, 0)
        GLES30.glUniformMatrix4fv(shaders.uLitModelMatrix, 1, false, baseModelMatrix, 0)
        GLES30.glUniformMatrix4fv(shaders.uLitMvpMatrix, 1, false, mvpMatrix, 0)
        airframeMesh.render()

        // 2. Retractable tricycle gear (extends cleanly when gearDown > 0.04)
        val gearExtend = plane.gearDown.coerceIn(0f, 1f)
        if (gearExtend > 0.04f) {
            System.arraycopy(baseModelMatrix, 0, partMatrix, 0, 16)
            Matrix.translateM(partMatrix, 0, 0f, -0.05f * (1f - gearExtend), 0f)
            Matrix.scaleM(partMatrix, 0, 1f, gearExtend, gearExtend)
            Matrix.multiplyMM(mvpMatrix, 0, viewProjMatrix, 0, partMatrix, 0)
            GLES30.glUniform1f(shaders.uLitSpecPower, 22f)
            GLES30.glUniform1f(shaders.uLitSpecStrength, 0.24f)
            GLES30.glUniformMatrix4fv(shaders.uLitModelMatrix, 1, false, partMatrix, 0)
            GLES30.glUniformMatrix4fv(shaders.uLitMvpMatrix, 1, false, mvpMatrix, 0)
            gearMesh.render()
        }

        // 3. Single independently spinning 3D propeller + conical spinner at nose hub
        System.arraycopy(baseModelMatrix, 0, partMatrix, 0, 16)
        Matrix.translateM(partMatrix, 0, 0f, 0.015f, 0.505f)
        Matrix.rotateM(partMatrix, 0, plane.propAngleDeg, 0f, 0f, 1f)
        Matrix.multiplyMM(mvpMatrix, 0, viewProjMatrix, 0, partMatrix, 0)
        GLES30.glUniform1f(shaders.uLitSpecPower, 54f)
        GLES30.glUniform1f(shaders.uLitSpecStrength, 0.55f)
        GLES30.glUniformMatrix4fv(shaders.uLitModelMatrix, 1, false, partMatrix, 0)
        GLES30.glUniformMatrix4fv(shaders.uLitMvpMatrix, 1, false, mvpMatrix, 0)
        propMesh.render()

        // 4. Translucent spinning blur disc aligned right with the 3D prop hub
        if (plane.propRpmNorm > 0.08f) {
            GLES30.glUseProgram(shaders.softDiscProgram)
            GLES30.glDepthMask(false)
            System.arraycopy(baseModelMatrix, 0, partMatrix, 0, 16)
            Matrix.translateM(partMatrix, 0, 0f, 0.015f, 0.525f)
            Matrix.scaleM(partMatrix, 0, 0.34f, 0.34f, 1f)
            Matrix.multiplyMM(mvpMatrix, 0, viewProjMatrix, 0, partMatrix, 0)

            val blurAlpha = (plane.propRpmNorm * plane.alpha).coerceIn(0f, 1f)
            GLES30.glUniformMatrix4fv(shaders.uDiscMvpMatrix, 1, false, mvpMatrix, 0)
            GLES30.glUniform4f(shaders.uDiscInnerColor, 0.90f, 0.93f, 0.97f, blurAlpha)
            GLES30.glUniform4f(shaders.uDiscOuterColor, 0.98f, 0.99f, 1.0f, blurAlpha)
            GLES30.glUniform1i(shaders.uDiscMode, 1)
            GLES30.glUniform1f(shaders.uDiscAngleRad, plane.propAngleDeg * (PI.toFloat() / 180f))
            softDisc.render()
            GLES30.glDepthMask(true)
        }
    }

    private fun renderSmokes(
        shaders: Stage3DShaders,
        softDisc: SoftDiscMesh,
        viewProjMatrix: FloatArray,
        screenW: Float,
        screenH: Float,
        smokes: Array<Smoke3DSnapshot>,
        smokeCount: Int
    ) {
        GLES30.glUseProgram(shaders.softDiscProgram)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(false)
        GLES30.glUniform1i(shaders.uDiscMode, 0)
        GLES30.glUniform1f(shaders.uDiscAngleRad, 0f)

        for (i in 0 until smokeCount) {
            val s = smokes[i]
            if (s.alpha <= 0.01f || s.radiusPx <= 0.5f) continue
            val wx = s.xPx - screenW * 0.5f
            val wy = screenH * 0.5f - s.yPx
            val wz = s.depthNorm * 80f - 2f

            Matrix.setIdentityM(partMatrix, 0)
            Matrix.translateM(partMatrix, 0, wx, wy, wz)
            Matrix.scaleM(partMatrix, 0, s.radiusPx, s.radiusPx, 1f)
            Matrix.multiplyMM(mvpMatrix, 0, viewProjMatrix, 0, partMatrix, 0)

            GLES30.glUniformMatrix4fv(shaders.uDiscMvpMatrix, 1, false, mvpMatrix, 0)
            GLES30.glUniform4f(shaders.uDiscInnerColor, s.r, s.g, s.b, s.alpha)
            GLES30.glUniform4f(shaders.uDiscOuterColor, s.r * 0.94f, s.g * 0.96f, 1.0f, s.alpha * 0.35f)
            softDisc.render()
        }
        GLES30.glDepthMask(true)
    }

    companion object {
        private const val CHERRY_R = 0.84f
        private const val CHERRY_G = 0.10f
        private const val CHERRY_B = 0.15f

        private const val WHITE_R = 0.96f
        private const val WHITE_G = 0.97f
        private const val WHITE_B = 0.99f

        private const val GLASS_R = 0.11f
        private const val GLASS_G = 0.16f
        private const val GLASS_B = 0.24f

        private const val DARK_R = 0.13f
        private const val DARK_G = 0.15f
        private const val DARK_B = 0.19f

        private fun buildAirframe(builder: Mesh3DBuilder): GpuMesh {
            // 1. Sleek 1973 Cessna 177 Cardinal RG fuselage (nose +0.505 to tail -0.74)
            val stations = listOf(
                LoftStation(0f, 0.015f, 0.505f, 0.078f, 0.078f, power = 2.0f),
                LoftStation(0f, 0.014f, 0.480f, 0.105f, 0.102f, power = 2.2f),
                LoftStation(0f, 0.008f, 0.380f, 0.126f, 0.118f, power = 2.4f),
                LoftStation(0f, 0.005f, 0.275f, 0.132f, 0.124f, power = 2.4f), // firewall
                LoftStation(0f, 0.042f, 0.185f, 0.136f, 0.158f, power = 2.5f), // sloping windshield
                LoftStation(0f, 0.068f, 0.090f, 0.138f, 0.165f, power = 2.5f), // cabin front
                LoftStation(0f, 0.066f, -0.040f, 0.132f, 0.158f, power = 2.4f), // cabin aft
                LoftStation(0f, 0.046f, -0.155f, 0.114f, 0.130f, power = 2.2f), // rear window taper
                LoftStation(0f, 0.032f, -0.320f, 0.086f, 0.098f, power = 2.1f), // mid tailcone
                LoftStation(0f, 0.025f, -0.520f, 0.056f, 0.068f, power = 2.0f), // aft tailcone
                LoftStation(0f, 0.022f, -0.680f, 0.030f, 0.040f, power = 2.0f),
                LoftStation(0f, 0.022f, -0.740f, 0.014f, 0.020f, power = 2.0f)
            )

            builder.addLoftedProfile(stations, radialSegments = 28, closedFront = true, closedBack = true) { _, _, _, _, y, z, out ->
                val sinThetaApprox = y
                // Dark cooling air intakes on lower nose cowl sides
                if (z > 0.455f && y < 0.055f && y > -0.025f) {
                    out[0] = DARK_R; out[1] = DARK_G; out[2] = DARK_B; out[3] = 0.65f
                    return@addLoftedProfile
                }

                // Tinted wrap-around Cardinal windshield & cabin windows (with white door pillar post)
                val inFrontWindshield = z in 0.085f..0.275f && y > 0.065f && y < 0.215f
                val inRearCabinGlass = z in -0.145f..0.055f && y > 0.055f && y < 0.185f
                if (inFrontWindshield || inRearCabinGlass) {
                    out[0] = GLASS_R; out[1] = GLASS_G; out[2] = GLASS_B; out[3] = 0.96f
                    return@addLoftedProfile
                }

                // Upper fuselage: cherry red cowl + roof + dorsal spine down into white tailcone
                val redBoundaryY = when {
                    z > 0.15f -> 0.006f
                    z > -0.20f -> 0.015f
                    else -> 0.036f
                }

                // Classic 1973 Cardinal parallel cherry-red cheatline stripes along white lower belly
                val stripe1 = abs(sinThetaApprox - (redBoundaryY - 0.032f)) < 0.011f && z in -0.58f..0.44f
                val stripe2 = abs(sinThetaApprox - (redBoundaryY - 0.056f)) < 0.008f && z in -0.48f..0.38f

                if (sinThetaApprox >= redBoundaryY || stripe1 || stripe2) {
                    out[0] = CHERRY_R; out[1] = CHERRY_G; out[2] = CHERRY_B
                    out[3] = if (sinThetaApprox < -0.06f) 0.85f else 1.0f
                } else {
                    out[0] = WHITE_R; out[1] = WHITE_G; out[2] = WHITE_B
                    out[3] = if (sinThetaApprox < -0.08f) 0.84f else 0.98f
                }
            }

            // 2. High cantilever main wings (NO wing struts! Cleanly curved tips, 2° dihedral)
            val mainWingStations = listOf(
                WingStation(x = 0.00f, y = 0.215f, zLeading = 0.140f, chord = 0.340f, thickness = 0.044f, camber = 0.032f),
                WingStation(x = 0.26f, y = 0.226f, zLeading = 0.132f, chord = 0.320f, thickness = 0.040f, camber = 0.030f),
                WingStation(x = 0.56f, y = 0.240f, zLeading = 0.105f, chord = 0.265f, thickness = 0.033f, camber = 0.025f),
                WingStation(x = 0.78f, y = 0.252f, zLeading = 0.072f, chord = 0.200f, thickness = 0.024f, camber = 0.018f),
                WingStation(x = 0.85f, y = 0.258f, zLeading = 0.045f, chord = 0.145f, thickness = 0.016f, camber = 0.010f)
            )
            builder.addHorizontalWing(mainWingStations, chordSamples = 18, mirrorX = true) { spanU, chordV, topSurface, _, _, _, out ->
                // White teardrop wingtip accent + white underwing + cherry red upper wing & leading wrap
                val isTipAccent = spanU > 0.76f && chordV in 0.14f..0.72f && topSurface
                if (isTipAccent) {
                    out[0] = WHITE_R; out[1] = WHITE_G; out[2] = WHITE_B; out[3] = 1.0f
                } else if (topSurface || chordV < 0.20f) {
                    out[0] = CHERRY_R; out[1] = CHERRY_G; out[2] = CHERRY_B; out[3] = 1.0f
                } else {
                    out[0] = WHITE_R; out[1] = WHITE_G; out[2] = WHITE_B; out[3] = 0.86f
                }
            }

            // 3. Swept vertical tail fin + dorsal strake (pearl white w/ cherry-red cap & horizontal stripes, NO N-number!)
            val finStations = listOf(
                WingStation(x = 0f, y = 0.060f, zLeading = -0.340f, chord = 0.400f, thickness = 0.028f),
                WingStation(x = 0f, y = 0.150f, zLeading = -0.455f, chord = 0.285f, thickness = 0.024f),
                WingStation(x = 0f, y = 0.285f, zLeading = -0.560f, chord = 0.205f, thickness = 0.020f),
                WingStation(x = 0f, y = 0.405f, zLeading = -0.635f, chord = 0.145f, thickness = 0.016f),
                WingStation(x = 0f, y = 0.440f, zLeading = -0.660f, chord = 0.115f, thickness = 0.013f)
            )
            builder.addVerticalFin(finStations, chordSamples = 14) { heightU, _, _, _, _, out ->
                val isRedCap = heightU > 0.82f
                val isRedStripe = abs(heightU - 0.56f) < 0.055f || abs(heightU - 0.36f) < 0.04f
                if (isRedCap || isRedStripe) {
                    out[0] = CHERRY_R; out[1] = CHERRY_G; out[2] = CHERRY_B; out[3] = 1.0f
                } else {
                    out[0] = WHITE_R; out[1] = WHITE_G; out[2] = WHITE_B; out[3] = 0.98f
                }
            }

            // Small red anti-collision beacon dome on vertical fin tip
            builder.addEllipsoid(0f, 0.448f, -0.715f, 0.013f, 0.016f, 0.016f, rings = 8, sectors = 12) { _, _, _, out ->
                out[0] = 0.98f; out[1] = 0.20f; out[2] = 0.18f; out[3] = 1.0f
            }

            // 4. All-moving flying horizontal stabilator (cardinal trademark)
            val tailStations = listOf(
                WingStation(x = 0.00f, y = 0.022f, zLeading = -0.525f, chord = 0.195f, thickness = 0.020f, camber = 0f),
                WingStation(x = 0.18f, y = 0.022f, zLeading = -0.555f, chord = 0.165f, thickness = 0.016f, camber = 0f),
                WingStation(x = 0.32f, y = 0.022f, zLeading = -0.585f, chord = 0.125f, thickness = 0.013f, camber = 0f),
                WingStation(x = 0.35f, y = 0.022f, zLeading = -0.600f, chord = 0.095f, thickness = 0.010f, camber = 0f)
            )
            builder.addHorizontalWing(tailStations, chordSamples = 12, mirrorX = true) { spanU, chordV, _, _, _, _, out ->
                if (chordV < 0.18f || spanU > 0.85f) {
                    out[0] = CHERRY_R; out[1] = CHERRY_G; out[2] = CHERRY_B; out[3] = 1.0f
                } else {
                    out[0] = WHITE_R; out[1] = WHITE_G; out[2] = WHITE_B; out[3] = 0.96f
                }
            }

            // 5. Chrome exhaust stub below cowling
            builder.addTaperedSegment(
                0.028f, -0.095f, 0.28f, 0.011f, 0.011f,
                0.032f, -0.145f, 0.20f, 0.010f, 0.010f,
                segments = 10, rings = 2
            ) { _, _, _, _, _, out ->
                out[0] = 0.62f; out[1] = 0.65f; out[2] = 0.70f; out[3] = 0.90f
            }

            return builder.buildGpuMesh()
        }

        private fun buildLandingGear(builder: Mesh3DBuilder): GpuMesh {
            // Nose gear strut & wheel
            builder.addTaperedSegment(
                0f, -0.06f, 0.34f, 0.011f, 0.011f,
                0f, -0.23f, 0.37f, 0.009f, 0.009f,
                segments = 10, rings = 2
            ) { _, _, _, _, _, out ->
                out[0] = WHITE_R; out[1] = WHITE_G; out[2] = WHITE_B; out[3] = 0.92f
            }
            addTire(builder, 0f, -0.245f, 0.375f, 0.022f, 0.036f)

            // Main landing gear legs (left & right)
            for (side in floatArrayOf(-1f, 1f)) {
                builder.addTaperedSegment(
                    side * 0.075f, -0.05f, -0.01f, 0.014f, 0.018f,
                    side * 0.175f, -0.23f, -0.065f, 0.011f, 0.014f,
                    segments = 10, rings = 2
                ) { _, _, _, _, _, out ->
                    out[0] = WHITE_R; out[1] = WHITE_G; out[2] = WHITE_B; out[3] = 0.90f
                }
                addTire(builder, side * 0.188f, -0.242f, -0.065f, 0.024f, 0.044f)
            }
            return builder.buildGpuMesh()
        }

        private fun addTire(
            builder: Mesh3DBuilder,
            cx: Float,
            cy: Float,
            cz: Float,
            halfWidthX: Float,
            radiusYZ: Float
        ) {
            builder.addEllipsoid(cx, cy, cz, halfWidthX, radiusYZ, radiusYZ, rings = 10, sectors = 16) { lx, ly, lz, out ->
                val distCenter = sqrt(ly * ly + lz * lz)
                if (abs(lx) > 0.45f && distCenter < 0.46f) {
                    // Clean metal/red hubcap
                    out[0] = CHERRY_R; out[1] = CHERRY_G; out[2] = CHERRY_B; out[3] = 0.95f
                } else {
                    out[0] = DARK_R; out[1] = DARK_G; out[2] = DARK_B; out[3] = 0.85f
                }
            }
        }

        private fun buildPropeller(builder: Mesh3DBuilder): GpuMesh {
            // Centered at local prop hub (0, 0, 0) pointing +Z

            // Brushed aluminum spinner backing plate
            val backStations = listOf(
                LoftStation(0f, 0f, -0.010f, 0.075f, 0.075f),
                LoftStation(0f, 0f, 0.002f, 0.075f, 0.075f)
            )
            builder.addLoftedProfile(backStations, radialSegments = 22) { _, _, _, _, _, _, out ->
                out[0] = 0.78f; out[1] = 0.81f; out[2] = 0.85f; out[3] = 0.96f
            }

            // Smooth cherry-red conical propeller spinner
            val spinnerStations = listOf(
                LoftStation(0f, 0f, 0.002f, 0.074f, 0.074f),
                LoftStation(0f, 0f, 0.045f, 0.060f, 0.060f),
                LoftStation(0f, 0f, 0.090f, 0.036f, 0.036f),
                LoftStation(0f, 0f, 0.125f, 0.014f, 0.014f),
                LoftStation(0f, 0f, 0.135f, 0.004f, 0.004f)
            )
            builder.addLoftedProfile(spinnerStations, radialSegments = 24) { _, _, _, _, _, _, out ->
                out[0] = CHERRY_R; out[1] = CHERRY_G; out[2] = CHERRY_B; out[3] = 1.0f
            }

            // Two sculpted, pitch-twisted prop blades extending +Y and -Y (zero painted static prop on airframe!)
            for (bladeSign in floatArrayOf(1f, -1f)) {
                builder.addTaperedSegment(
                    0f, bladeSign * 0.045f, 0.012f, 0.016f, 0.012f,
                    0f, bladeSign * 0.325f, 0.018f, 0.024f, 0.007f,
                    segments = 14, rings = 6, capStart = true, capEnd = true
                ) { u, _, _, _, _, out ->
                    if (u > 0.86f) {
                        out[0] = WHITE_R; out[1] = WHITE_G; out[2] = WHITE_B; out[3] = 1.0f
                    } else if (u > 0.78f) {
                        out[0] = CHERRY_R; out[1] = CHERRY_G; out[2] = CHERRY_B; out[3] = 1.0f
                    } else {
                        out[0] = DARK_R; out[1] = DARK_G; out[2] = DARK_B; out[3] = 0.94f
                    }
                }
            }

            return builder.buildGpuMesh()
        }
    }
}
