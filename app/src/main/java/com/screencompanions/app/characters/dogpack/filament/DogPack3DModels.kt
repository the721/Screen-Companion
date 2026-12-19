package com.screencompanions.app.characters.dogpack.filament

/**
 * Shared 3D transform and animation state for a single dog instance rendered by Filament.
 * World coordinates are in meters with Y-up; floor sits at Y = floorWorldY (typically 0f).
 */
data class Dog3DTransform(
    val breedId: String,
    val worldX: Float,
    val worldY: Float,
    val worldZ: Float,
    val yawDeg: Float,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val scale: Float = 1f,
    val clipName: String,
    val clipTimeSec: Float,
    val clipLoop: Boolean = true,
    val prevClipName: String? = null,
    val prevClipTimeSec: Float = 0f,
    val crossFadeAlpha: Float = 1f,
    val lookAtX: Float = 0f,
    val lookAtY: Float = 0f,
    val lookAtZ: Float = 2.5f,
    val shadowAlpha: Float = 1f,
    val shadowScale: Float = 1f,
    val visible: Boolean = true
)

/**
 * Shared 3D state for a scene prop (bed, toys, bone, tug rope, butterfly).
 * Supports free world placement, rigid bone attachment to a dog's jaw, or two-dog tug spanning.
 */
data class Prop3DState(
    val id: String,
    val assetFile: String,
    val worldX: Float,
    val worldY: Float,
    val worldZ: Float,
    val yawDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val scaleZ: Float = 1f,
    val animTimeSec: Float = 0f,
    val attachToDogId: String? = null,
    val attachBoneName: String? = null,
    val localOffsetX: Float = 0f,
    val localOffsetY: Float = 0f,
    val localOffsetZ: Float = 0f,
    val spanFromDogId: String? = null,
    val spanToDogId: String? = null,
    val shadowAlpha: Float = 0.8f,
    val shadowScale: Float = 0.35f,
    val visible: Boolean = true
)

/**
 * Result of projecting a live animated 3D skeleton bone (e.g., BiteAnchor, PeeAnchor, Head)
 * into both 3D world space and 2D screen pixels for synchronized Canvas VFX.
 */
data class ProjectedBonePoint(
    val screenX: Float,
    val screenY: Float,
    val worldX: Float,
    val worldY: Float,
    val worldZ: Float,
    val valid: Boolean
)

/**
 * Bridge contract between the dog pack 3D behavior controller and the Google Filament renderer.
 */
interface DogPack3DRenderBridge {
    fun updateScene(
        dogs: List<Dog3DTransform>,
        props: List<Prop3DState>,
        floorWorldY: Float
    )

    fun getProjectedBone(dogBreedId: String, boneName: String): ProjectedBonePoint

    fun screenToWorldFloor(screenX: Float, screenY: Float): FloatArray

    fun worldToScreen(wx: Float, wy: Float, wz: Float): FloatArray

    fun getScreenWorldHalfWidth(): Float

    fun setActive(active: Boolean)
}
