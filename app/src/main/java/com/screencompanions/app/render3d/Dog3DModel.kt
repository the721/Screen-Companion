package com.screencompanions.app.render3d

import android.opengl.GLES30
import android.opengl.Matrix
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private data class Dog3DBreedSpec(
    val breedId: Int,
    val sizeScale: Float,
    val legLengthMul: Float,
    val coatR: Float, val coatG: Float, val coatB: Float,
    val secondaryR: Float, val secondaryG: Float, val secondaryB: Float,
    val whiteR: Float, val whiteG: Float, val whiteB: Float,
    val collarR: Float, val collarG: Float, val collarB: Float,
    val tagR: Float, val tagG: Float, val tagB: Float,
    val hasRuff: Boolean,
    val hasMask: Boolean,
    val hasTanPoints: Boolean,
    val uprightEars: Boolean,
    val curledTail: Boolean,
    val broadHead: Boolean,
    val tailTipWhite: Boolean,
    val plushFactor: Float
)

private class DogBreedRig(
    val spec: Dog3DBreedSpec,
    val torso: GpuMesh,
    val neck: GpuMesh,
    val head: GpuMesh,
    val jaw: GpuMesh,
    val eyelids: GpuMesh,
    val earLeft: GpuMesh,
    val earRight: GpuMesh,
    val upperFrontLeg: GpuMesh,
    val lowerFrontLeg: GpuMesh,
    val upperHindLeg: GpuMesh,
    val lowerHindLeg: GpuMesh,
    val tailBase: GpuMesh,
    val tailTip: GpuMesh
) {
    fun release() {
        torso.release()
        neck.release()
        head.release()
        jaw.release()
        eyelids.release()
        earLeft.release()
        earRight.release()
        upperFrontLeg.release()
        lowerFrontLeg.release()
        upperHindLeg.release()
        lowerHindLeg.release()
        tailBase.release()
        tailTip.release()
    }
}

/**
 * Hardware-accelerated 3D skeletal models for all 6 dogs in the user's pack,
 * plus the shared 3D bolster dog bed and 3D bone.
 *
 * Local coordinate convention (matches Cardinal3DModel):
 * - +Z forward (muzzle / chest)
 * - +Y up
 * - +X left flank (viewer right when dog faces viewer)
 */
class Dog3DPackModel {
    private val rigs: Array<DogBreedRig>
    private val bedMesh: GpuMesh
    private val boneMesh: GpuMesh

    // Pre-allocated scratch matrices (zero per-frame allocations)
    private val rootMatrix = FloatArray(16)
    private val bodyMatrix = FloatArray(16)
    private val neckMatrix = FloatArray(16)
    private val headMatrix = FloatArray(16)
    private val subMatrix = FloatArray(16)
    private val limbUpperMatrix = FloatArray(16)
    private val limbLowerMatrix = FloatArray(16)
    private val tailBaseMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    init {
        val builder = Mesh3DBuilder()
        rigs = Array(SPECS.size) { idx -> buildBreedRig(SPECS[idx], builder) }
        builder.reset()
        bedMesh = buildDogBed(builder)
        builder.reset()
        boneMesh = buildBone(builder)
    }

    fun release() {
        for (rig in rigs) rig.release()
        bedMesh.release()
        boneMesh.release()
    }

    fun renderBedAndBone(
        shaders: Stage3DShaders,
        softDisc: SoftDiscMesh,
        viewProjMatrix: FloatArray,
        camPosX: Float,
        camPosY: Float,
        camPosZ: Float,
        screenW: Float,
        screenH: Float,
        density: Float,
        bed: DogBed3DSnapshot
    ) {
        if (bed.visible && bed.alpha > 0.01f) {
            val wx = bed.xPx - screenW * 0.5f
            val wy = screenH * 0.5f - bed.groundYPx
            val wz = bed.depthZ * 70f
            val bedScale = 92f * density * bed.scale

            renderGroundShadow(
                shaders, softDisc, viewProjMatrix,
                wx, wy + 2f * density, wz - 6f,
                bedScale * 0.82f, bedScale * 0.24f,
                alpha = 0.26f * bed.alpha
            )

            GLES30.glUseProgram(shaders.litProgram)
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            GLES30.glDepthMask(true)
            GLES30.glUniform3f(shaders.uLitViewPos, camPosX, camPosY, camPosZ)
            GLES30.glUniform1f(shaders.uLitAlpha, bed.alpha)
            GLES30.glUniform1f(shaders.uLitSpecPower, 14f)
            GLES30.glUniform1f(shaders.uLitSpecStrength, 0.14f)
            GLES30.glUniform1f(shaders.uLitRimStrength, 0.20f)
            GLES30.glUniform3f(shaders.uLitTint, 1f, 1f, 1f)

            Matrix.setIdentityM(rootMatrix, 0)
            Matrix.translateM(rootMatrix, 0, wx, wy + bedScale * 0.12f, wz)
            Matrix.rotateM(rootMatrix, 0, 14f, 1f, 0f, 0f)
            Matrix.rotateM(rootMatrix, 0, bed.yawDeg, 0f, 1f, 0f)
            Matrix.scaleM(rootMatrix, 0, bedScale, bedScale, bedScale)
            submitLitMesh(shaders, viewProjMatrix, rootMatrix, bedMesh)
        }

        if (bed.boneVisible && bed.alpha > 0.01f) {
            val bwx = bed.boneXPx - screenW * 0.5f
            val bwy = screenH * 0.5f - bed.boneYPx
            val bwz = bed.boneDepthZ * 70f
            val boneScale = 44f * density * bed.boneScale

            renderGroundShadow(
                shaders, softDisc, viewProjMatrix,
                bwx, bwy - 2f * density, bwz - 4f,
                boneScale * 0.55f, boneScale * 0.18f,
                alpha = 0.22f * bed.alpha
            )

            GLES30.glUseProgram(shaders.litProgram)
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            GLES30.glDepthMask(true)
            GLES30.glUniform3f(shaders.uLitViewPos, camPosX, camPosY, camPosZ)
            GLES30.glUniform1f(shaders.uLitAlpha, bed.alpha)
            GLES30.glUniform1f(shaders.uLitSpecPower, 28f)
            GLES30.glUniform1f(shaders.uLitSpecStrength, 0.34f)
            GLES30.glUniform1f(shaders.uLitRimStrength, 0.24f)
            GLES30.glUniform3f(shaders.uLitTint, 1f, 1f, 1f)

            Matrix.setIdentityM(rootMatrix, 0)
            Matrix.translateM(rootMatrix, 0, bwx, bwy + boneScale * 0.14f, bwz)
            Matrix.rotateM(rootMatrix, 0, 12f + bed.bonePitchDeg, 1f, 0f, 0f)
            Matrix.rotateM(rootMatrix, 0, bed.boneYawDeg, 0f, 1f, 0f)
            Matrix.scaleM(rootMatrix, 0, boneScale, boneScale, boneScale)
            submitLitMesh(shaders, viewProjMatrix, rootMatrix, boneMesh)
        }
    }

    fun renderDog(
        shaders: Stage3DShaders,
        softDisc: SoftDiscMesh,
        viewProjMatrix: FloatArray,
        camPosX: Float,
        camPosY: Float,
        camPosZ: Float,
        screenW: Float,
        screenH: Float,
        density: Float,
        dog: Dog3DSnapshot
    ) {
        if (!dog.visible || dog.alpha <= 0.01f) return
        val rig = rigs[dog.breedId.coerceIn(0, rigs.lastIndex)]
        val spec = rig.spec

        val modelScale = 84f * density * dog.scale * spec.sizeScale
        val wx = dog.xPx - screenW * 0.5f
        val groundWy = screenH * 0.5f - dog.groundYPx
        val wz = dog.depthZ * 70f

        val sleep = dog.sleepFactor.coerceIn(0f, 1f)
        val sit = dog.sitFactor.coerceIn(0f, 1f)
        val bow = dog.playBowFactor.coerceIn(0f, 1f)
        val dig = dog.digFactor.coerceIn(0f, 1f)
        val pee = dog.peeLiftFactor.coerceIn(0f, 1f)
        val scratch = dog.scratchFactor.coerceIn(0f, 1f)
        val speed = dog.gaitSpeed.coerceIn(0f, 1.5f)
        val gait = dog.gaitPhase

        // Gallop / trot vertical chest bounce
        val bounceY = (abs(sin(gait)) * 0.038f * speed +
            max(0f, sin(gait * 2f)) * 0.016f * max(0f, speed - 0.6f)) * (1f - sleep) * (1f - sit)
        val standingHeight = 0.44f * spec.legLengthMul
        val torsoClearance = standingHeight * (1f - 0.68f * sleep - 0.22f * sit - 0.16f * bow)

        val bodyWy = groundWy + (torsoClearance + bounceY) * modelScale + dog.liftYPx

        // 1. Soft floor contact shadow stays anchored to groundYPx and fades smoothly on jumps
        val jumpHeightFactor = (dog.liftYPx / (90f * density).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val shadowAlpha = (0.30f - 0.16f * jumpHeightFactor) * dog.alpha
        val yawRad = dog.yawDeg * (PI.toFloat() / 180f)
        val shadowLen = modelScale * (0.48f + 0.16f * abs(sin(yawRad)) + 0.14f * sleep)
        val shadowThick = modelScale * (0.18f + 0.06f * sleep)
        renderGroundShadow(
            shaders, softDisc, viewProjMatrix,
            wx, groundWy, wz - 6f,
            shadowLen, shadowThick, shadowAlpha
        )

        // 2. Skeletal dog render setup
        GLES30.glUseProgram(shaders.litProgram)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(true)
        GLES30.glUniform3f(shaders.uLitViewPos, camPosX, camPosY, camPosZ)
        GLES30.glUniform1f(shaders.uLitAlpha, dog.alpha)
        GLES30.glUniform1f(shaders.uLitSpecPower, if (spec.plushFactor > 0.4f) 16f else 32f)
        GLES30.glUniform1f(shaders.uLitSpecStrength, if (spec.plushFactor > 0.4f) 0.14f else 0.28f)
        // Bright subtle Fresnel rim ensures black dogs remain sharply contoured over dark icons/wallpapers
        GLES30.glUniform1f(shaders.uLitRimStrength, if (spec.coatR < 0.20f) 0.46f else 0.28f)
        GLES30.glUniform3f(shaders.uLitTint, 1f, 1f, 1f)

        // Subtle torso breathing dilation and dynamic pitch/roll from poses
        val breathScale = 1f + sin(dog.breathPhase) * (0.016f + 0.012f * sleep)
        val bodyPitchDeg = dog.pitchDeg +
            sit * -26f +
            bow * 24f +
            dig * 16f +
            scratch * -10f +
            (sin(gait) * 5.5f * speed * (1f - sleep) * (1f - sit))
        val bodyRollDeg = dog.rollDeg +
            sleep * 22f +
            pee * 8f +
            scratch * -12f +
            (cos(gait) * 3.5f * speed * (1f - sleep))

        Matrix.setIdentityM(rootMatrix, 0)
        Matrix.translateM(rootMatrix, 0, wx, bodyWy, wz)
        // Slight camera-elevated pitch tilt (11°) gives attractive 3/4 miniature figurine depth
        Matrix.rotateM(rootMatrix, 0, 11f, 1f, 0f, 0f)
        Matrix.rotateM(rootMatrix, 0, dog.yawDeg, 0f, 1f, 0f)
        Matrix.rotateM(rootMatrix, 0, bodyPitchDeg, 1f, 0f, 0f)
        Matrix.rotateM(rootMatrix, 0, bodyRollDeg, 0f, 0f, 1f)
        Matrix.scaleM(rootMatrix, 0, modelScale, modelScale, modelScale)

        // Torso with breath dilation
        System.arraycopy(rootMatrix, 0, bodyMatrix, 0, 16)
        Matrix.scaleM(bodyMatrix, 0, breathScale, breathScale, 1f)
        submitLitMesh(shaders, viewProjMatrix, bodyMatrix, rig.torso)

        // 3. Neck -> Head -> Jaw + Eyelids + Left/Right Ears + Carried Bone
        val neckPitch = sleep * 34f + bow * -20f + dig * 24f + sit * 16f +
            (sin(gait + 0.4f) * 5f * speed * (1f - sleep)) + dog.headPitchDeg * 0.4f
        val neckYaw = sleep * 32f + dog.headYawDeg * 0.4f
        Matrix.setIdentityM(subMatrix, 0)
        Matrix.translateM(subMatrix, 0, 0f, 0.13f, 0.25f)
        Matrix.rotateM(subMatrix, 0, neckYaw, 0f, 1f, 0f)
        Matrix.rotateM(subMatrix, 0, neckPitch, 1f, 0f, 0f)
        Matrix.multiplyMM(neckMatrix, 0, rootMatrix, 0, subMatrix, 0)
        submitLitMesh(shaders, viewProjMatrix, neckMatrix, rig.neck)

        val headPitch = sleep * 14f + bow * -14f + dig * 14f + dog.headPitchDeg * 0.6f
        val headYaw = sleep * 16f + dog.headYawDeg * 0.6f
        val headRoll = dog.headTiltDeg + sin(dog.breathPhase * 0.7f) * 2f * (1f - sleep)
        Matrix.setIdentityM(subMatrix, 0)
        Matrix.translateM(subMatrix, 0, 0f, 0.17f, 0.10f)
        Matrix.rotateM(subMatrix, 0, headYaw, 0f, 1f, 0f)
        Matrix.rotateM(subMatrix, 0, headPitch, 1f, 0f, 0f)
        Matrix.rotateM(subMatrix, 0, headRoll, 0f, 0f, 1f)
        Matrix.multiplyMM(headMatrix, 0, neckMatrix, 0, subMatrix, 0)
        submitLitMesh(shaders, viewProjMatrix, headMatrix, rig.head)

        // Lower jaw + pink tongue
        val jawDrop = if (dog.hasBoneInMouth) 16f else (dog.mouthOpen.coerceIn(0f, 1f) * 26f * (1f - sleep))
        Matrix.setIdentityM(subMatrix, 0)
        Matrix.translateM(subMatrix, 0, 0f, -0.028f, 0.085f)
        Matrix.rotateM(subMatrix, 0, jawDrop, 1f, 0f, 0f)
        Matrix.multiplyMM(limbLowerMatrix, 0, headMatrix, 0, subMatrix, 0)
        submitLitMesh(shaders, viewProjMatrix, limbLowerMatrix, rig.jaw)

        // Eyelids (scale up over upper eye hemisphere on blink or sleep)
        val lidClose = max(dog.blinkFactor.coerceIn(0f, 1f), sleep * 0.96f)
        if (lidClose > 0.08f) {
            Matrix.setIdentityM(subMatrix, 0)
            Matrix.translateM(subMatrix, 0, 0f, 0.048f, 0.118f)
            Matrix.scaleM(subMatrix, 0, 1f, lidClose.coerceIn(0.08f, 1.05f), 1f)
            Matrix.multiplyMM(limbLowerMatrix, 0, headMatrix, 0, subMatrix, 0)
            submitLitMesh(shaders, viewProjMatrix, limbLowerMatrix, rig.eyelids)
        }

        // Left & Right articulated ears
        val earBounce = sin(gait * 2f) * 8f * speed * (1f - sleep)
        val earForward = (dog.earPerk - 0.5f) * 14f - sleep * 12f
        val earPivotY = if (spec.uprightEars) 0.125f else 0.085f
        val earPivotZ = 0.005f
        val earPivotX = if (spec.broadHead) 0.105f else 0.088f

        // Left ear (+X)
        Matrix.setIdentityM(subMatrix, 0)
        Matrix.translateM(subMatrix, 0, earPivotX, earPivotY, earPivotZ)
        Matrix.rotateM(subMatrix, 0, -earForward, 1f, 0f, 0f)
        Matrix.rotateM(subMatrix, 0, earBounce, 0f, 0f, 1f)
        Matrix.multiplyMM(limbLowerMatrix, 0, headMatrix, 0, subMatrix, 0)
        submitLitMesh(shaders, viewProjMatrix, limbLowerMatrix, rig.earLeft)

        // Right ear (-X)
        Matrix.setIdentityM(subMatrix, 0)
        Matrix.translateM(subMatrix, 0, -earPivotX, earPivotY, earPivotZ)
        Matrix.rotateM(subMatrix, 0, -earForward, 1f, 0f, 0f)
        Matrix.rotateM(subMatrix, 0, -earBounce, 0f, 0f, 1f)
        Matrix.multiplyMM(limbLowerMatrix, 0, headMatrix, 0, subMatrix, 0)
        submitLitMesh(shaders, viewProjMatrix, limbLowerMatrix, rig.earRight)

        // Bone carried sideways inside the dog's jaws
        if (dog.hasBoneInMouth) {
            Matrix.setIdentityM(subMatrix, 0)
            Matrix.translateM(subMatrix, 0, 0f, -0.022f, 0.215f)
            Matrix.rotateM(subMatrix, 0, 88f, 0f, 1f, 0f)
            Matrix.scaleM(subMatrix, 0, 0.42f, 0.42f, 0.42f)
            Matrix.multiplyMM(limbLowerMatrix, 0, headMatrix, 0, subMatrix, 0)
            submitLitMesh(shaders, viewProjMatrix, limbLowerMatrix, boneMesh)
        }

        // 4. Articulated Front Legs (walk / diagonal trot / gallop phase offsets)
        // Trot diagonal pairing: Front Left (phase 0) pairs with Hind Right (phase 0);
        // Front Right (phase PI) pairs with Hind Left (phase PI).
        // Gallop shifts toward bounding symmetry above speed > 0.85.
        val gallopBlend = ((speed - 0.78f) / 0.40f).coerceIn(0f, 1f)
        val flPhase = gait
        val frPhase = gait + PI.toFloat() * (1f - gallopBlend * 0.72f)
        val hlPhase = gait + PI.toFloat() * (1f - gallopBlend * 0.05f)
        val hrPhase = gait + PI.toFloat() * (gallopBlend * 0.95f)

        val legLen = spec.legLengthMul
        renderFrontLeg(shaders, viewProjMatrix, rig, xOffset = +0.115f, phase = flPhase, legLen = legLen,
            speed = speed, sleep = sleep, sit = sit, bow = bow, dig = dig, digAlt = 1f)
        renderFrontLeg(shaders, viewProjMatrix, rig, xOffset = -0.115f, phase = frPhase, legLen = legLen,
            speed = speed, sleep = sleep, sit = sit, bow = bow, dig = dig, digAlt = -1f)

        // 5. Articulated Hind Legs
        renderHindLeg(shaders, viewProjMatrix, rig, xOffset = +0.110f, phase = hlPhase, legLen = legLen,
            speed = speed, sleep = sleep, sit = sit, bow = bow, pee = pee, scratch = scratch)
        renderHindLeg(shaders, viewProjMatrix, rig, xOffset = -0.110f, phase = hrPhase, legLen = legLen,
            speed = speed, sleep = sleep, sit = sit, bow = bow, pee = 0f, scratch = 0f)

        // 6. Two-segment articulated tail (fluid wag + emotional lift; +X rot lifts -Z tail upward)
        val wagAmpDeg = (if (sleep > 0.5f) 4f else 28f * dog.tailWagAmp.coerceIn(0.1f, 1.5f) + bow * 16f)
        val wagSin = sin(dog.tailWagPhase)
        val baseYawDeg = wagSin * wagAmpDeg
        val basePitchDeg = if (spec.curledTail) {
            52f - sleep * 62f
        } else {
            22f - sleep * 44f - sit * 18f + bow * 24f + cos(dog.tailWagPhase * 0.5f) * 6f
        }
        Matrix.setIdentityM(subMatrix, 0)
        Matrix.translateM(subMatrix, 0, 0f, 0.105f, -0.34f)
        Matrix.rotateM(subMatrix, 0, baseYawDeg, 0f, 1f, 0f)
        Matrix.rotateM(subMatrix, 0, basePitchDeg, 1f, 0f, 0f)
        Matrix.multiplyMM(tailBaseMatrix, 0, rootMatrix, 0, subMatrix, 0)
        submitLitMesh(shaders, viewProjMatrix, tailBaseMatrix, rig.tailBase)

        val tipYawDeg = sin(dog.tailWagPhase - 0.65f) * (wagAmpDeg * 0.65f)
        val tipPitchDeg = if (spec.curledTail) 48f - sleep * 36f else 10f - sleep * 20f
        Matrix.setIdentityM(subMatrix, 0)
        Matrix.translateM(subMatrix, 0, 0f, 0.015f, -0.18f)
        Matrix.rotateM(subMatrix, 0, tipYawDeg, 0f, 1f, 0f)
        Matrix.rotateM(subMatrix, 0, tipPitchDeg, 1f, 0f, 0f)
        Matrix.multiplyMM(limbLowerMatrix, 0, tailBaseMatrix, 0, subMatrix, 0)
        submitLitMesh(shaders, viewProjMatrix, limbLowerMatrix, rig.tailTip)
    }

    private fun renderFrontLeg(
        shaders: Stage3DShaders,
        viewProjMatrix: FloatArray,
        rig: DogBreedRig,
        xOffset: Float,
        phase: Float,
        legLen: Float,
        speed: Float,
        sleep: Float,
        sit: Float,
        bow: Float,
        dig: Float,
        digAlt: Float
    ) {
        val swing = sin(phase)
        val lift = max(0f, cos(phase))

        val digOsc = if (dig > 0.05f) sin(phase * 2.2f + (if (digAlt > 0f) 0f else PI.toFloat())) else 0f
        val shoulderPitch = (-swing * 36f * speed +
            dig * (30f + digOsc * 28f) +
            bow * 54f +
            sit * 24f +
            sleep * -72f)
        val kneePitch = (lift * 48f * speed +
            dig * (32f + max(0f, digOsc) * 35f) +
            bow * -68f +
            sit * -10f +
            sleep * 65f)

        Matrix.setIdentityM(subMatrix, 0)
        Matrix.translateM(subMatrix, 0, xOffset, -0.02f, 0.22f)
        Matrix.rotateM(subMatrix, 0, shoulderPitch, 1f, 0f, 0f)
        Matrix.multiplyMM(limbUpperMatrix, 0, rootMatrix, 0, subMatrix, 0)
        submitLitMesh(shaders, viewProjMatrix, limbUpperMatrix, rig.upperFrontLeg)

        Matrix.setIdentityM(subMatrix, 0)
        Matrix.translateM(subMatrix, 0, 0f, -0.20f * legLen, 0f)
        Matrix.rotateM(subMatrix, 0, kneePitch, 1f, 0f, 0f)
        Matrix.multiplyMM(limbLowerMatrix, 0, limbUpperMatrix, 0, subMatrix, 0)
        submitLitMesh(shaders, viewProjMatrix, limbLowerMatrix, rig.lowerFrontLeg)
    }

    private fun renderHindLeg(
        shaders: Stage3DShaders,
        viewProjMatrix: FloatArray,
        rig: DogBreedRig,
        xOffset: Float,
        phase: Float,
        legLen: Float,
        speed: Float,
        sleep: Float,
        sit: Float,
        bow: Float,
        pee: Float,
        scratch: Float
    ) {
        val swing = sin(phase)
        val lift = max(0f, cos(phase))

        val hipPitch = (-swing * 38f * speed +
            sit * -62f +
            bow * -18f +
            sleep * -65f +
            scratch * (-68f + sin(phase * 3.5f) * 24f) -
            pee * 25f)
        val rollOutDeg = pee * 62f * (if (xOffset >= 0f) -1f else 1f) + scratch * -24f
        val hockPitch = (lift * 46f * speed +
            sit * 88f +
            bow * 14f +
            sleep * 92f +
            scratch * (70f + cos(phase * 3.5f) * 28f))

        Matrix.setIdentityM(subMatrix, 0)
        Matrix.translateM(subMatrix, 0, xOffset, 0.00f, -0.25f)
        Matrix.rotateM(subMatrix, 0, rollOutDeg, 0f, 0f, 1f)
        Matrix.rotateM(subMatrix, 0, hipPitch, 1f, 0f, 0f)
        Matrix.multiplyMM(limbUpperMatrix, 0, rootMatrix, 0, subMatrix, 0)
        submitLitMesh(shaders, viewProjMatrix, limbUpperMatrix, rig.upperHindLeg)

        Matrix.setIdentityM(subMatrix, 0)
        Matrix.translateM(subMatrix, 0, 0f, -0.20f * legLen, -0.02f)
        Matrix.rotateM(subMatrix, 0, hockPitch, 1f, 0f, 0f)
        Matrix.multiplyMM(limbLowerMatrix, 0, limbUpperMatrix, 0, subMatrix, 0)
        submitLitMesh(shaders, viewProjMatrix, limbLowerMatrix, rig.lowerHindLeg)
    }

    private fun submitLitMesh(
        shaders: Stage3DShaders,
        viewProjMatrix: FloatArray,
        modelMatrix: FloatArray,
        mesh: GpuMesh
    ) {
        Matrix.multiplyMM(mvpMatrix, 0, viewProjMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(shaders.uLitModelMatrix, 1, false, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(shaders.uLitMvpMatrix, 1, false, mvpMatrix, 0)
        mesh.render()
    }

    private fun renderGroundShadow(
        shaders: Stage3DShaders,
        softDisc: SoftDiscMesh,
        viewProjMatrix: FloatArray,
        wx: Float,
        wy: Float,
        wz: Float,
        radiusX: Float,
        radiusY: Float,
        alpha: Float
    ) {
        if (alpha <= 0.01f) return
        GLES30.glUseProgram(shaders.softDiscProgram)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(false)
        Matrix.setIdentityM(subMatrix, 0)
        Matrix.translateM(subMatrix, 0, wx, wy, wz)
        Matrix.scaleM(subMatrix, 0, radiusX, radiusY, 1f)
        Matrix.multiplyMM(mvpMatrix, 0, viewProjMatrix, 0, subMatrix, 0)

        GLES30.glUniformMatrix4fv(shaders.uDiscMvpMatrix, 1, false, mvpMatrix, 0)
        GLES30.glUniform4f(shaders.uDiscInnerColor, 0.04f, 0.05f, 0.08f, alpha)
        GLES30.glUniform4f(shaders.uDiscOuterColor, 0.04f, 0.05f, 0.08f, 0f)
        GLES30.glUniform1i(shaders.uDiscMode, 2)
        GLES30.glUniform1f(shaders.uDiscAngleRad, 0f)
        softDisc.render()
        GLES30.glDepthMask(true)
    }

    companion object {
        private val SPECS = arrayOf(
            // 0: Grey Great Dane (blue-grey + rust-tan Doberman points, mint tag, tall upright ears)
            Dog3DBreedSpec(
                breedId = Dog3DBreed.GREY_DANE,
                sizeScale = 1.16f,
                legLengthMul = 1.15f,
                coatR = 0.37f, coatG = 0.42f, coatB = 0.49f,
                secondaryR = 0.80f, secondaryG = 0.51f, secondaryB = 0.28f,
                whiteR = 0.90f, whiteG = 0.91f, whiteB = 0.94f,
                collarR = 0.16f, collarG = 0.20f, collarB = 0.28f,
                tagR = 0.28f, tagG = 0.88f, tagB = 0.74f,
                hasRuff = false,
                hasMask = false,
                hasTanPoints = true,
                uprightEars = true,
                curledTail = false,
                broadHead = false,
                tailTipWhite = false,
                plushFactor = 0.1f
            ),
            // 1: Black Great Dane (glossy slate-black + narrow white chest stripe, cherry-red collar)
            Dog3DBreedSpec(
                breedId = Dog3DBreed.BLACK_DANE,
                sizeScale = 1.22f,
                legLengthMul = 1.18f,
                coatR = 0.14f, coatG = 0.15f, coatB = 0.18f,
                secondaryR = 0.18f, secondaryG = 0.19f, secondaryB = 0.22f,
                whiteR = 0.96f, whiteG = 0.97f, whiteB = 0.99f,
                collarR = 0.84f, collarG = 0.12f, collarB = 0.16f,
                tagR = 0.92f, tagG = 0.78f, tagB = 0.30f,
                hasRuff = false,
                hasMask = false,
                hasTanPoints = false,
                uprightEars = false,
                curledTail = false,
                broadHead = false,
                tailTipWhite = false,
                plushFactor = 0.1f
            ),
            // 2: Kangal Shepherd (oatmeal buff + cream ruff/legs + black muzzle mask + curled tail)
            Dog3DBreedSpec(
                breedId = Dog3DBreed.KANGAL,
                sizeScale = 1.12f,
                legLengthMul = 1.06f,
                coatR = 0.80f, coatG = 0.67f, coatB = 0.47f,
                secondaryR = 0.95f, secondaryG = 0.91f, secondaryB = 0.83f,
                whiteR = 0.95f, whiteG = 0.92f, whiteB = 0.86f,
                collarR = 0.50f, collarG = 0.30f, collarB = 0.16f,
                tagR = 0.92f, tagG = 0.74f, tagB = 0.26f,
                hasRuff = true,
                hasMask = true,
                hasTanPoints = false,
                uprightEars = false,
                curledTail = true,
                broadHead = true,
                tailTipWhite = false,
                plushFactor = 0.45f
            ),
            // 3: Black Pit/Lab Mix (stocky compact black + small white chest tuft + cobalt-blue collar)
            Dog3DBreedSpec(
                breedId = Dog3DBreed.PIT_LAB,
                sizeScale = 0.86f,
                legLengthMul = 0.88f,
                coatR = 0.14f, coatG = 0.15f, coatB = 0.19f,
                secondaryR = 0.20f, secondaryG = 0.21f, secondaryB = 0.25f,
                whiteR = 0.95f, whiteG = 0.96f, whiteB = 0.98f,
                collarR = 0.16f, collarG = 0.48f, collarB = 0.90f,
                tagR = 0.84f, tagG = 0.88f, tagB = 0.94f,
                hasRuff = false,
                hasMask = false,
                hasTanPoints = false,
                uprightEars = false,
                curledTail = false,
                broadHead = true,
                tailTipWhite = false,
                plushFactor = 0.1f
            ),
            // 4: Tri-color Chocolate Border Collie (mahogany + copper tan + snow-white blaze/ruff/paws/tail-tip)
            Dog3DBreedSpec(
                breedId = Dog3DBreed.BORDER_COLLIE,
                sizeScale = 0.84f,
                legLengthMul = 0.92f,
                coatR = 0.36f, coatG = 0.20f, coatB = 0.14f,
                secondaryR = 0.80f, secondaryG = 0.46f, secondaryB = 0.22f,
                whiteR = 0.97f, whiteG = 0.98f, whiteB = 0.99f,
                collarR = 0.18f, collarG = 0.62f, collarB = 0.38f,
                tagR = 0.96f, tagG = 0.76f, tagB = 0.24f,
                hasRuff = true,
                hasMask = false,
                hasTanPoints = true,
                uprightEars = true,
                curledTail = false,
                broadHead = false,
                tailTipWhite = true,
                plushFactor = 0.55f
            ),
            // 5: Smooth/Medium-Fluff Golden-Fawn Chow Mix (golden-fawn + cream ruff + black mask + curled tail + silver bone tag)
            Dog3DBreedSpec(
                breedId = Dog3DBreed.CHOW_MIX,
                sizeScale = 0.88f,
                legLengthMul = 0.86f,
                coatR = 0.86f, coatG = 0.60f, coatB = 0.28f,
                secondaryR = 0.96f, secondaryG = 0.86f, secondaryB = 0.60f,
                whiteR = 0.97f, whiteG = 0.90f, whiteB = 0.72f,
                collarR = 0.22f, collarG = 0.20f, collarB = 0.24f,
                tagR = 0.86f, tagG = 0.90f, tagB = 0.96f,
                hasRuff = true,
                hasMask = true,
                hasTanPoints = false,
                uprightEars = true,
                curledTail = true,
                broadHead = true,
                tailTipWhite = false,
                plushFactor = 0.85f
            )
        )

        private fun buildBreedRig(spec: Dog3DBreedSpec, b: Mesh3DBuilder): DogBreedRig {
            val chestRx = if (spec.broadHead) 0.175f else 0.155f
            val chestRy = 0.185f + spec.plushFactor * 0.02f
            val waistRx = if (spec.broadHead) 0.145f else 0.118f
            val waistRy = if (spec.broadHead) 0.145f else 0.118f

            // 1. Sculpted Torso (chest + tucked waist + rump + collar + collar tag)
            b.reset()
            val torsoStations = listOf(
                LoftStation(0f, 0.02f, 0.34f, chestRx * 0.68f, chestRy * 0.68f),
                LoftStation(0f, 0.02f, 0.25f, chestRx, chestRy, bottomScale = 1.08f),
                LoftStation(0f, 0.03f, 0.06f, (chestRx + waistRx) * 0.5f, (chestRy + waistRy) * 0.48f),
                LoftStation(0f, 0.04f, -0.14f, waistRx, waistRy, bottomScale = 0.88f),
                LoftStation(0f, 0.04f, -0.29f, chestRx * 0.88f, chestRy * 0.82f),
                LoftStation(0f, 0.05f, -0.37f, chestRx * 0.42f, chestRy * 0.42f)
            )
            b.addLoftedProfile(torsoStations, radialSegments = 22) { _, _, _, x, y, z, out ->
                val isUnderBelly = y < -0.05f
                val onChestFront = z > 0.18f && abs(x) < 0.08f && y < 0.06f

                when {
                    spec.breedId == Dog3DBreed.BORDER_COLLIE && onChestFront -> {
                        out[0] = spec.whiteR; out[1] = spec.whiteG; out[2] = spec.whiteB
                    }
                    spec.breedId == Dog3DBreed.BLACK_DANE && z > 0.19f && abs(x) < 0.034f -> {
                        out[0] = spec.whiteR; out[1] = spec.whiteG; out[2] = spec.whiteB
                    }
                    spec.breedId == Dog3DBreed.PIT_LAB && z > 0.21f && abs(x) < 0.042f && y < 0.02f -> {
                        out[0] = spec.whiteR; out[1] = spec.whiteG; out[2] = spec.whiteB
                    }
                    spec.breedId == Dog3DBreed.GREY_DANE && spec.hasTanPoints && z > 0.20f && abs(x) in 0.02f..0.095f && y < 0.06f -> {
                        out[0] = spec.secondaryR; out[1] = spec.secondaryG; out[2] = spec.secondaryB
                    }
                    (spec.hasRuff || isUnderBelly) && spec.breedId == Dog3DBreed.KANGAL && y < 0.02f -> {
                        out[0] = spec.secondaryR; out[1] = spec.secondaryG; out[2] = spec.secondaryB
                    }
                    spec.breedId == Dog3DBreed.CHOW_MIX && (y < -0.02f || z > 0.21f) -> {
                        out[0] = spec.secondaryR; out[1] = spec.secondaryG; out[2] = spec.secondaryB
                    }
                    else -> {
                        out[0] = spec.coatR; out[1] = spec.coatG; out[2] = spec.coatB
                    }
                }
                out[3] = if (y < -0.08f) 0.78f else 1.0f
            }
            val torsoMesh = b.buildGpuMesh()

            // 2. Neck + Collar + Hanging Tag
            b.reset()
            val neckRx = chestRx * (0.64f + spec.plushFactor * 0.20f)
            val neckStations = listOf(
                LoftStation(0f, -0.03f, -0.03f, neckRx * 1.15f, neckRx * 1.12f),
                LoftStation(0f, 0.09f, 0.03f, neckRx, neckRx * 0.96f),
                LoftStation(0f, 0.19f, 0.09f, neckRx * 0.85f, neckRx * 0.85f)
            )
            b.addLoftedProfile(neckStations, radialSegments = 18) { _, _, _, x, y, z, out ->
                val isWhiteRuff = (spec.breedId == Dog3DBreed.BORDER_COLLIE && (z > 0.02f || abs(x) < 0.055f)) ||
                    (spec.breedId == Dog3DBreed.KANGAL && y < 0.10f)
                val isChowRuff = spec.breedId == Dog3DBreed.CHOW_MIX && y < 0.13f
                val isChestStripe = (spec.breedId == Dog3DBreed.BLACK_DANE && z > 0.06f && abs(x) < 0.026f)
                when {
                    isWhiteRuff || isChestStripe -> { out[0] = spec.whiteR; out[1] = spec.whiteG; out[2] = spec.whiteB }
                    isChowRuff -> { out[0] = spec.secondaryR; out[1] = spec.secondaryG; out[2] = spec.secondaryB }
                    else -> { out[0] = spec.coatR; out[1] = spec.coatG; out[2] = spec.coatB }
                }
                out[3] = 0.96f
            }
            // Stylized 3D Collar Band
            b.addTaperedSegment(
                0f, 0.05f, 0.01f, neckRx * 1.08f, neckRx * 1.05f,
                0f, 0.11f, 0.045f, neckRx * 1.04f, neckRx * 1.02f,
                segments = 20, rings = 2, capStart = false, capEnd = false
            ) { _, _, _, _, _, out ->
                out[0] = spec.collarR; out[1] = spec.collarG; out[2] = spec.collarB; out[3] = 1.0f
            }
            // Collar Tag (silver bone shape for Chow Mix, round tag for packmates)
            if (spec.breedId == Dog3DBreed.CHOW_MIX) {
                b.addEllipsoid(0f, 0.03f, neckRx * 1.08f + 0.048f, 0.028f, 0.014f, 0.010f, rings = 6, sectors = 10) { _, _, _, out ->
                    out[0] = spec.tagR; out[1] = spec.tagG; out[2] = spec.tagB; out[3] = 1.0f
                }
            } else {
                b.addEllipsoid(0f, 0.03f, neckRx * 1.08f + 0.048f, 0.019f, 0.019f, 0.008f, rings = 6, sectors = 10) { _, _, _, out ->
                    out[0] = spec.tagR; out[1] = spec.tagG; out[2] = spec.tagB; out[3] = 1.0f
                }
            }
            val neckMesh = b.buildGpuMesh()

            // 3. Sculpted Head + Muzzle + Nose + Glossy 3D Eyes + Catchlights
            b.reset()
            val craniumRx = if (spec.broadHead) 0.132f else 0.108f
            val craniumRy = 0.118f + spec.plushFactor * 0.015f
            val craniumRz = 0.125f
            // Cranium
            b.addEllipsoid(0f, 0.035f, 0.01f, craniumRx, craniumRy, craniumRz, rings = 14, sectors = 20) { lx, ly, lz, out ->
                val isCollieBlaze = spec.breedId == Dog3DBreed.BORDER_COLLIE && abs(lx) < 0.22f && lz > 0.25f && ly > -0.2f
                val isTanBrow = spec.hasTanPoints && abs(lx) in 0.16f..0.46f && ly in 0.22f..0.52f && lz > 0.45f
                val isTanCheek = spec.hasTanPoints && abs(lx) > 0.50f && ly < 0.05f && lz > 0.1f
                when {
                    isCollieBlaze -> { out[0] = spec.whiteR; out[1] = spec.whiteG; out[2] = spec.whiteB }
                    isTanBrow || isTanCheek -> { out[0] = spec.secondaryR; out[1] = spec.secondaryG; out[2] = spec.secondaryB }
                    spec.hasMask && lz > 0.65f && ly < 0.25f -> { out[0] = 0.12f; out[1] = 0.11f; out[2] = 0.12f }
                    else -> { out[0] = spec.coatR; out[1] = spec.coatG; out[2] = spec.coatB }
                }
                out[3] = 1.0f
            }
            // Muzzle bridge & upper chops
            val muzzleW = if (spec.broadHead) 0.072f else 0.058f
            val muzzleLen = if (spec.breedId == Dog3DBreed.CHOW_MIX) 0.195f else 0.235f
            val muzzleStations = listOf(
                LoftStation(0f, 0.004f, 0.09f, muzzleW * 1.15f, 0.068f),
                LoftStation(0f, -0.002f, 0.15f, muzzleW, 0.056f),
                LoftStation(0f, -0.008f, muzzleLen, muzzleW * 0.78f, 0.044f)
            )
            b.addLoftedProfile(muzzleStations, radialSegments = 16) { _, u, _, x, y, _, out ->
                when {
                    spec.hasMask -> { out[0] = 0.12f; out[1] = 0.11f; out[2] = 0.12f }
                    spec.breedId == Dog3DBreed.BORDER_COLLIE && (u > 0.35f || abs(x) < 0.022f || y < -0.01f) -> {
                        out[0] = spec.whiteR; out[1] = spec.whiteG; out[2] = spec.whiteB
                    }
                    spec.breedId == Dog3DBreed.GREY_DANE && spec.hasTanPoints && (u > 0.30f || y < 0f) -> {
                        out[0] = spec.secondaryR; out[1] = spec.secondaryG; out[2] = spec.secondaryB
                    }
                    else -> { out[0] = spec.coatR; out[1] = spec.coatG; out[2] = spec.coatB }
                }
                out[3] = 0.98f
            }
            // Cute wet 3D nose button at muzzle tip
            b.addEllipsoid(0f, 0.012f, muzzleLen + 0.012f, 0.028f, 0.021f, 0.018f, rings = 8, sectors = 12) { _, _, _, out ->
                out[0] = 0.09f; out[1] = 0.08f; out[2] = 0.10f; out[3] = 1.0f
            }
            // Expressive 3D eyes + bright specular catchlights (left +X, right -X)
            val eyeX = craniumRx * 0.50f
            val eyeY = 0.048f
            val eyeZ = 0.112f
            for (side in floatArrayOf(-1f, 1f)) {
                // Dark iris dome
                b.addEllipsoid(side * eyeX, eyeY, eyeZ, 0.024f, 0.025f, 0.018f, rings = 8, sectors = 12) { lx, _, _, out ->
                    if (abs(lx) > 0.72f) {
                        out[0] = 0.94f; out[1] = 0.95f; out[2] = 0.96f
                    } else {
                        out[0] = 0.15f; out[1] = 0.10f; out[2] = 0.08f
                    }
                    out[3] = 1.0f
                }
                // Crisp cartoon eye sparkle highlight
                b.addEllipsoid(side * eyeX + 0.007f, eyeY + 0.009f, eyeZ + 0.014f, 0.0075f, 0.0075f, 0.005f, rings = 6, sectors = 8) { _, _, _, out ->
                    out[0] = 1.0f; out[1] = 1.0f; out[2] = 1.0f; out[3] = 1.0f
                }
            }
            val headMesh = b.buildGpuMesh()

            // 4. Articulated Lower Jaw + Pink Tongue
            b.reset()
            b.addTaperedSegment(
                0f, 0f, 0.00f, muzzleW * 0.85f, 0.022f,
                0f, -0.005f, muzzleLen - 0.10f, muzzleW * 0.56f, 0.016f,
                segments = 12, rings = 2
            ) { _, _, _, _, _, out ->
                if (spec.hasMask) { out[0] = 0.12f; out[1] = 0.11f; out[2] = 0.12f }
                else if (spec.breedId == Dog3DBreed.BORDER_COLLIE) { out[0] = spec.whiteR; out[1] = spec.whiteG; out[2] = spec.whiteB }
                else { out[0] = spec.coatR; out[1] = spec.coatG; out[2] = spec.coatB }
                out[3] = 0.92f
            }
            // Playful pink / Chow lavender-pink tongue
            val tongueR = if (spec.breedId == Dog3DBreed.CHOW_MIX) 0.64f else 0.92f
            val tongueG = if (spec.breedId == Dog3DBreed.CHOW_MIX) 0.42f else 0.46f
            val tongueB = if (spec.breedId == Dog3DBreed.CHOW_MIX) 0.58f else 0.54f
            b.addEllipsoid(0f, 0.008f, muzzleLen - 0.105f, 0.024f, 0.009f, 0.044f, rings = 6, sectors = 10) { _, _, _, out ->
                out[0] = tongueR; out[1] = tongueG; out[2] = tongueB; out[3] = 1.0f
            }
            val jawMesh = b.buildGpuMesh()

            // 5. Blink / Sleep Eyelids (paired discs scaled smoothly in Y around eye centers)
            b.reset()
            for (side in floatArrayOf(-1f, 1f)) {
                b.addEllipsoid(side * eyeX, 0f, 0f, 0.027f, 0.027f, 0.021f, rings = 6, sectors = 10) { _, _, _, out ->
                    out[0] = spec.coatR; out[1] = spec.coatG; out[2] = spec.coatB; out[3] = 0.95f
                }
            }
            val eyelidsMesh = b.buildGpuMesh()

            // 6. Left & Right Articulated Ears
            val earLeft = buildEarMesh(b, spec, side = +1f)
            val earRight = buildEarMesh(b, spec, side = -1f)

            // 7. Articulated Legs (Upper + Lower w/ rounded paw)
            val legRadius = if (spec.broadHead) 0.046f else 0.038f
            val legLen = spec.legLengthMul
            val upperFront = buildUpperLeg(b, spec, legRadius, legLen, isFront = true)
            val lowerFront = buildLowerLeg(b, spec, legRadius * 0.85f, legLen)
            val upperHind = buildUpperLeg(b, spec, legRadius * 1.18f, legLen, isFront = false)
            val lowerHind = buildLowerLeg(b, spec, legRadius * 0.84f, legLen)

            // 8. Two-segment Tail
            val (tailBase, tailTip) = buildTailMeshes(b, spec)

            return DogBreedRig(
                spec = spec,
                torso = torsoMesh,
                neck = neckMesh,
                head = headMesh,
                jaw = jawMesh,
                eyelids = eyelidsMesh,
                earLeft = earLeft,
                earRight = earRight,
                upperFrontLeg = upperFront,
                lowerFrontLeg = lowerFront,
                upperHindLeg = upperHind,
                lowerHindLeg = lowerHind,
                tailBase = tailBase,
                tailTip = tailTip
            )
        }

        private fun buildEarMesh(b: Mesh3DBuilder, spec: Dog3DBreedSpec, side: Float): GpuMesh {
            b.reset()
            if (spec.uprightEars) {
                val h = if (spec.breedId == Dog3DBreed.GREY_DANE) 0.135f else 0.098f
                b.addTaperedSegment(
                    0f, 0f, 0f, 0.040f, 0.018f,
                    side * 0.020f, h, 0.015f, 0.010f, 0.007f,
                    segments = 10, rings = 3
                ) { u, _, _, _, z, out ->
                    val innerEar = z > 0.004f && u in 0.15f..0.78f
                    if (innerEar) {
                        out[0] = 0.72f; out[1] = 0.48f; out[2] = 0.46f
                    } else if (spec.breedId == Dog3DBreed.CHOW_MIX && u < 0.4f) {
                        out[0] = spec.secondaryR; out[1] = spec.secondaryG; out[2] = spec.secondaryB
                    } else {
                        out[0] = spec.coatR; out[1] = spec.coatG; out[2] = spec.coatB
                    }
                    out[3] = 0.96f
                }
            } else {
                // Velvety drop / rose ear hanging forward along cheek
                val dropLen = if (spec.breedId == Dog3DBreed.BLACK_DANE) -0.140f else -0.105f
                b.addTaperedSegment(
                    0f, 0f, 0f, 0.018f, 0.045f,
                    side * 0.025f, dropLen, 0.032f, 0.010f, 0.034f,
                    segments = 10, rings = 3
                ) { _, _, _, _, _, out ->
                    if (spec.hasMask) {
                        out[0] = 0.15f; out[1] = 0.13f; out[2] = 0.14f
                    } else {
                        out[0] = spec.coatR; out[1] = spec.coatG; out[2] = spec.coatB
                    }
                    out[3] = 0.95f
                }
            }
            return b.buildGpuMesh()
        }

        private fun buildUpperLeg(
            b: Mesh3DBuilder,
            spec: Dog3DBreedSpec,
            radius: Float,
            legLen: Float,
            isFront: Boolean
        ): GpuMesh {
            b.reset()
            // Overlapping shoulder/hip cap sphere prevents joint seams during animation
            b.addEllipsoid(0f, 0f, 0f, radius * 1.15f, radius * 1.15f, radius * 1.25f, rings = 8, sectors = 12) { _, _, _, out ->
                out[0] = spec.coatR; out[1] = spec.coatG; out[2] = spec.coatB; out[3] = 0.95f
            }
            val kneeOffsetZ = if (isFront) 0f else -0.02f
            b.addTaperedSegment(
                0f, 0f, 0f, radius * 1.12f, radius * 1.25f,
                0f, -0.20f * legLen, kneeOffsetZ, radius * 0.85f, radius * 0.85f,
                segments = 12, rings = 3
            ) { u, _, _, _, _, out ->
                if (spec.breedId == Dog3DBreed.KANGAL || spec.breedId == Dog3DBreed.CHOW_MIX) {
                    val t = u.coerceIn(0f, 1f)
                    out[0] = spec.coatR + (spec.secondaryR - spec.coatR) * t
                    out[1] = spec.coatG + (spec.secondaryG - spec.coatG) * t
                    out[2] = spec.coatB + (spec.secondaryB - spec.coatB) * t
                } else {
                    out[0] = spec.coatR; out[1] = spec.coatG; out[2] = spec.coatB
                }
                out[3] = 0.92f
            }
            return b.buildGpuMesh()
        }

        private fun buildLowerLeg(
            b: Mesh3DBuilder,
            spec: Dog3DBreedSpec,
            radius: Float,
            legLen: Float
        ): GpuMesh {
            b.reset()
            val shinLen = 0.21f * legLen
            b.addTaperedSegment(
                0f, 0f, 0f, radius * 0.95f, radius * 0.95f,
                0f, -shinLen, 0.01f, radius * 0.78f, radius * 0.82f,
                segments = 12, rings = 3
            ) { u, _, _, _, _, out ->
                when {
                    spec.hasTanPoints -> { out[0] = spec.secondaryR; out[1] = spec.secondaryG; out[2] = spec.secondaryB }
                    spec.breedId == Dog3DBreed.KANGAL || spec.breedId == Dog3DBreed.CHOW_MIX -> {
                        out[0] = spec.secondaryR; out[1] = spec.secondaryG; out[2] = spec.secondaryB
                    }
                    spec.breedId == Dog3DBreed.BORDER_COLLIE && u > 0.45f -> {
                        out[0] = spec.whiteR; out[1] = spec.whiteG; out[2] = spec.whiteB
                    }
                    else -> { out[0] = spec.coatR; out[1] = spec.coatG; out[2] = spec.coatB }
                }
                out[3] = 0.94f
            }
            // Sculpted rounded paw extending slightly forward (+Z)
            b.addEllipsoid(0f, -shinLen - radius * 0.25f, 0.032f, radius * 1.10f, radius * 0.72f, radius * 1.45f, rings = 8, sectors = 12) { _, _, _, out ->
                when {
                    spec.breedId == Dog3DBreed.BORDER_COLLIE -> { out[0] = spec.whiteR; out[1] = spec.whiteG; out[2] = spec.whiteB }
                    spec.hasTanPoints || spec.breedId == Dog3DBreed.KANGAL || spec.breedId == Dog3DBreed.CHOW_MIX -> {
                        out[0] = spec.secondaryR; out[1] = spec.secondaryG; out[2] = spec.secondaryB
                    }
                    else -> { out[0] = spec.coatR; out[1] = spec.coatG; out[2] = spec.coatB }
                }
                out[3] = 0.92f
            }
            return b.buildGpuMesh()
        }

        private fun buildTailMeshes(b: Mesh3DBuilder, spec: Dog3DBreedSpec): Pair<GpuMesh, GpuMesh> {
            val thick = 0.030f + spec.plushFactor * 0.022f
            b.reset()
            b.addTaperedSegment(
                0f, 0f, 0f, thick, thick,
                0f, 0.02f, -0.18f, thick * 0.80f, thick * 0.80f,
                segments = 10, rings = 3
            ) { _, _, _, _, _, out ->
                if (spec.breedId == Dog3DBreed.CHOW_MIX) {
                    out[0] = spec.secondaryR; out[1] = spec.secondaryG; out[2] = spec.secondaryB
                } else {
                    out[0] = spec.coatR; out[1] = spec.coatG; out[2] = spec.coatB
                }
                out[3] = 0.96f
            }
            val baseMesh = b.buildGpuMesh()

            b.reset()
            b.addTaperedSegment(
                0f, 0f, 0f, thick * 0.80f, thick * 0.80f,
                0f, 0.02f, -0.16f, thick * 0.34f, thick * 0.34f,
                segments = 10, rings = 3
            ) { u, _, _, _, _, out ->
                if (spec.tailTipWhite && u > 0.32f) {
                    out[0] = spec.whiteR; out[1] = spec.whiteG; out[2] = spec.whiteB
                } else if (spec.breedId == Dog3DBreed.CHOW_MIX) {
                    out[0] = spec.secondaryR; out[1] = spec.secondaryG; out[2] = spec.secondaryB
                } else {
                    out[0] = spec.coatR; out[1] = spec.coatG; out[2] = spec.coatB
                }
                out[3] = 0.96f
            }
            val tipMesh = b.buildGpuMesh()
            return baseMesh to tipMesh
        }

        private fun buildDogBed(b: Mesh3DBuilder): GpuMesh {
            // Soft quilted inner oatmeal-cream cushion
            b.addEllipsoid(0f, -0.02f, 0f, 0.62f, 0.10f, 0.48f, rings = 10, sectors = 24) { lx, ly, lz, out ->
                val quilt = 0.94f + 0.06f * sin(lx * 10f) * cos(lz * 10f)
                out[0] = 0.89f * quilt; out[1] = 0.84f * quilt; out[2] = 0.75f * quilt
                out[3] = if (ly < 0f) 0.72f else 0.96f
            }
            // Plush outer bolster torus sculpted cleanly from ring of overlapping capsules / stations
            val bolsterSegments = 28
            for (s in 0 until bolsterSegments) {
                val a0 = (s.toFloat() / bolsterSegments) * (2f * PI.toFloat())
                val a1 = ((s + 1).toFloat() / bolsterSegments) * (2f * PI.toFloat())
                val x0 = cos(a0) * 0.66f
                val z0 = sin(a0) * 0.50f
                val x1 = cos(a1) * 0.66f
                val z1 = sin(a1) * 0.50f
                // Slight lowered entry notch at front (+Z, angle near +PI/2)
                val frontDip0 = if (z0 > 0.25f) 0.045f else 0.115f
                val frontDip1 = if (z1 > 0.25f) 0.045f else 0.115f
                b.addTaperedSegment(
                    x0, frontDip0, z0, 0.135f, 0.135f,
                    x1, frontDip1, z1, 0.135f, 0.135f,
                    segments = 10, rings = 1, capStart = false, capEnd = false
                ) { _, _, _, y, _, out ->
                    out[0] = 0.27f; out[1] = 0.31f; out[2] = 0.38f
                    out[3] = if (y < 0.03f) 0.72f else 0.98f
                }
            }
            return b.buildGpuMesh()
        }

        private fun buildBone(b: Mesh3DBuilder): GpuMesh {
            // Ivory shaft along X
            b.addTaperedSegment(
                -0.28f, 0f, 0f, 0.075f, 0.075f,
                +0.28f, 0f, 0f, 0.075f, 0.075f,
                segments = 14, rings = 3
            ) { _, _, _, _, _, out ->
                out[0] = 0.95f; out[1] = 0.91f; out[2] = 0.80f; out[3] = 0.98f
            }
            // Twin rounded bone knobs at each end
            for (endX in floatArrayOf(-0.31f, +0.31f)) {
                for (endZ in floatArrayOf(-0.072f, +0.072f)) {
                    b.addEllipsoid(endX, 0f, endZ, 0.088f, 0.082f, 0.085f, rings = 8, sectors = 12) { _, ly, _, out ->
                        out[0] = 0.96f; out[1] = 0.92f; out[2] = 0.82f
                        out[3] = if (ly < -0.2f) 0.82f else 1.0f
                    }
                }
            }
            return b.buildGpuMesh()
        }
    }
}
