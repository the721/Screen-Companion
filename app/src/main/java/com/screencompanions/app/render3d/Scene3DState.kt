package com.screencompanions.app.render3d

/**
 * Breed indices matching the 6 real-world dogs in the user's pack.
 */
object Dog3DBreed {
    const val GREY_DANE = 0
    const val BLACK_DANE = 1
    const val KANGAL = 2
    const val PIT_LAB = 3
    const val BORDER_COLLIE = 4
    const val CHOW_MIX = 5
}

/**
 * Snapshot of the 3D dog bed and bone props for a single rendered frame.
 * Mutated in place inside a double-buffered [Scene3DFrame] to ensure zero per-frame allocation.
 */
class DogBed3DSnapshot {
    var visible: Boolean = false
    var xPx: Float = 0f
    var groundYPx: Float = 0f
    var depthZ: Float = 0f
    var scale: Float = 1f
    var yawDeg: Float = 0f
    var alpha: Float = 1f

    var boneVisible: Boolean = false
    var boneXPx: Float = 0f
    var boneYPx: Float = 0f
    var boneDepthZ: Float = 0f
    var boneScale: Float = 1f
    var boneYawDeg: Float = 22f
    var bonePitchDeg: Float = 0f

    fun reset() {
        visible = false
        xPx = 0f
        groundYPx = 0f
        depthZ = 0f
        scale = 1f
        yawDeg = 0f
        alpha = 1f
        boneVisible = false
        boneXPx = 0f
        boneYPx = 0f
        boneDepthZ = 0f
        boneScale = 1f
        boneYawDeg = 22f
        bonePitchDeg = 0f
    }

    fun copyFrom(src: DogBed3DSnapshot) {
        visible = src.visible
        xPx = src.xPx
        groundYPx = src.groundYPx
        depthZ = src.depthZ
        scale = src.scale
        yawDeg = src.yawDeg
        alpha = src.alpha
        boneVisible = src.boneVisible
        boneXPx = src.boneXPx
        boneYPx = src.boneYPx
        boneDepthZ = src.boneDepthZ
        boneScale = src.boneScale
        boneYawDeg = src.boneYawDeg
        bonePitchDeg = src.bonePitchDeg
    }
}

/**
 * Snapshot of one articulated 3D dog for a single rendered frame.
 */
class Dog3DSnapshot {
    var visible: Boolean = false
    var breedId: Int = Dog3DBreed.GREY_DANE
    var actionId: Int = 0

    var xPx: Float = 0f
    var groundYPx: Float = 0f
    var liftYPx: Float = 0f
    var depthZ: Float = 0f
    var scale: Float = 1f

    // 3D orientation in screen-space GL frame (+X right, +Y up, +Z toward viewer).
    // yawDeg = 0 faces viewer (+Z), 90 faces right (+X), -90 faces left (-X), 180 faces away (-Z).
    var yawDeg: Float = 90f
    var pitchDeg: Float = 0f
    var rollDeg: Float = 0f

    // Continuous 60fps skeletal pose parameters
    var gaitPhase: Float = 0f
    var gaitSpeed: Float = 0f
    var sleepFactor: Float = 0f
    var sitFactor: Float = 0f
    var playBowFactor: Float = 0f
    var digFactor: Float = 0f
    var peeLiftFactor: Float = 0f
    var scratchFactor: Float = 0f

    var tailWagPhase: Float = 0f
    var tailWagAmp: Float = 0.25f

    var headYawDeg: Float = 0f
    var headPitchDeg: Float = 0f
    var headTiltDeg: Float = 0f

    var mouthOpen: Float = 0f
    var hasBoneInMouth: Boolean = false
    var blinkFactor: Float = 0f
    var earPerk: Float = 0.5f
    var breathPhase: Float = 0f
    var alpha: Float = 1f

    fun reset() {
        visible = false
        breedId = Dog3DBreed.GREY_DANE
        actionId = 0
        xPx = 0f
        groundYPx = 0f
        liftYPx = 0f
        depthZ = 0f
        scale = 1f
        yawDeg = 90f
        pitchDeg = 0f
        rollDeg = 0f
        gaitPhase = 0f
        gaitSpeed = 0f
        sleepFactor = 0f
        sitFactor = 0f
        playBowFactor = 0f
        digFactor = 0f
        peeLiftFactor = 0f
        scratchFactor = 0f
        tailWagPhase = 0f
        tailWagAmp = 0.25f
        headYawDeg = 0f
        headPitchDeg = 0f
        headTiltDeg = 0f
        mouthOpen = 0f
        hasBoneInMouth = false
        blinkFactor = 0f
        earPerk = 0.5f
        breathPhase = 0f
        alpha = 1f
    }

    fun copyFrom(src: Dog3DSnapshot) {
        visible = src.visible
        breedId = src.breedId
        actionId = src.actionId
        xPx = src.xPx
        groundYPx = src.groundYPx
        liftYPx = src.liftYPx
        depthZ = src.depthZ
        scale = src.scale
        yawDeg = src.yawDeg
        pitchDeg = src.pitchDeg
        rollDeg = src.rollDeg
        gaitPhase = src.gaitPhase
        gaitSpeed = src.gaitSpeed
        sleepFactor = src.sleepFactor
        sitFactor = src.sitFactor
        playBowFactor = src.playBowFactor
        digFactor = src.digFactor
        peeLiftFactor = src.peeLiftFactor
        scratchFactor = src.scratchFactor
        tailWagPhase = src.tailWagPhase
        tailWagAmp = src.tailWagAmp
        headYawDeg = src.headYawDeg
        headPitchDeg = src.headPitchDeg
        headTiltDeg = src.headTiltDeg
        mouthOpen = src.mouthOpen
        hasBoneInMouth = src.hasBoneInMouth
        blinkFactor = src.blinkFactor
        earPerk = src.earPerk
        breathPhase = src.breathPhase
        alpha = src.alpha
    }
}

/**
 * Snapshot of the 3D 1973 Cessna 177 Cardinal RG.
 */
class Plane3DSnapshot {
    var visible: Boolean = false
    var screenXPx: Float = 0f
    var screenYPx: Float = 0f
    var depthNorm: Float = 0f
    var scale: Float = 1f

    // Unit tangent direction in GL coords (+X right, +Y up, +Z toward viewer).
    var forwardX: Float = 1f
    var forwardY: Float = 0f
    var forwardZ: Float = 0f
    var rollDeg: Float = 0f

    var propAngleDeg: Float = 0f
    var propRpmNorm: Float = 1f
    var gearDown: Float = 0f
    var alpha: Float = 1f

    fun reset() {
        visible = false
        screenXPx = 0f
        screenYPx = 0f
        depthNorm = 0f
        scale = 1f
        forwardX = 1f
        forwardY = 0f
        forwardZ = 0f
        rollDeg = 0f
        propAngleDeg = 0f
        propRpmNorm = 1f
        gearDown = 0f
        alpha = 1f
    }

    fun copyFrom(src: Plane3DSnapshot) {
        visible = src.visible
        screenXPx = src.screenXPx
        screenYPx = src.screenYPx
        depthNorm = src.depthNorm
        scale = src.scale
        forwardX = src.forwardX
        forwardY = src.forwardY
        forwardZ = src.forwardZ
        rollDeg = src.rollDeg
        propAngleDeg = src.propAngleDeg
        propRpmNorm = src.propRpmNorm
        gearDown = src.gearDown
        alpha = src.alpha
    }
}

/**
 * Snapshot of one 3D smoke / contrail puff emitted by the Cardinal RG.
 */
class Smoke3DSnapshot {
    var xPx: Float = 0f
    var yPx: Float = 0f
    var depthNorm: Float = 0f
    var radiusPx: Float = 8f
    var alpha: Float = 0f
    var r: Float = 0.96f
    var g: Float = 0.97f
    var b: Float = 0.99f

    fun reset() {
        xPx = 0f
        yPx = 0f
        depthNorm = 0f
        radiusPx = 8f
        alpha = 0f
        r = 0.96f
        g = 0.97f
        b = 0.99f
    }

    fun copyFrom(src: Smoke3DSnapshot) {
        xPx = src.xPx
        yPx = src.yPx
        depthNorm = src.depthNorm
        radiusPx = src.radiusPx
        alpha = src.alpha
        r = src.r
        g = src.g
        b = src.b
    }
}

/**
 * Complete double-buffered frame passed from UI Choreographer simulation to the OpenGL ES thread.
 */
class Scene3DFrame {
    var screenWidthPx: Float = 1080f
    var screenHeightPx: Float = 2400f
    var density: Float = 2.75f
    var timeSec: Float = 0f

    val bed = DogBed3DSnapshot()
    val dogs = Array(MAX_DOGS) { Dog3DSnapshot() }
    var dogCount: Int = 0

    val plane = Plane3DSnapshot()
    val smokes = Array(MAX_SMOKES) { Smoke3DSnapshot() }
    var smokeCount: Int = 0

    fun clear(widthPx: Float, heightPx: Float, screenDensity: Float, nowSec: Float) {
        screenWidthPx = widthPx
        screenHeightPx = heightPx
        density = screenDensity
        timeSec = nowSec
        bed.reset()
        for (i in 0 until MAX_DOGS) {
            dogs[i].reset()
        }
        dogCount = 0
        plane.reset()
        for (i in 0 until MAX_SMOKES) {
            smokes[i].reset()
        }
        smokeCount = 0
    }

    fun hasVisibleObjects(): Boolean {
        if (bed.visible || bed.boneVisible || plane.visible || smokeCount > 0) return true
        for (i in 0 until dogCount) {
            if (dogs[i].visible) return true
        }
        return false
    }

    fun copyFrom(src: Scene3DFrame) {
        screenWidthPx = src.screenWidthPx
        screenHeightPx = src.screenHeightPx
        density = src.density
        timeSec = src.timeSec
        bed.copyFrom(src.bed)
        val clampedDogs = src.dogCount.coerceIn(0, MAX_DOGS)
        dogCount = clampedDogs
        for (i in 0 until clampedDogs) {
            dogs[i].copyFrom(src.dogs[i])
        }
        for (i in clampedDogs until MAX_DOGS) {
            dogs[i].reset()
        }
        plane.copyFrom(src.plane)
        val clampedSmokes = src.smokeCount.coerceIn(0, MAX_SMOKES)
        smokeCount = clampedSmokes
        for (i in 0 until clampedSmokes) {
            smokes[i].copyFrom(src.smokes[i])
        }
        for (i in clampedSmokes until MAX_SMOKES) {
            smokes[i].reset()
        }
    }

    companion object {
        const val MAX_DOGS = 8
        const val MAX_SMOKES = 64
    }
}

/**
 * Lock-minimized double-buffered bridge between the main thread simulation and OpenGL ES 3.0 renderer.
 */
object Scene3DBridge {
    private val lock = Any()
    private val writeFrame = Scene3DFrame()
    private val readyFrame = Scene3DFrame()

    @Volatile
    var glReady: Boolean = false

    @Volatile
    var hasDirtyFrame: Boolean = false

    @Volatile
    var frameSequence: Long = 0L

    private var frameStartTimeNanos: Long = System.nanoTime()

    fun beginFrame(widthPx: Float, heightPx: Float, density: Float) {
        val elapsedSec = ((System.nanoTime() - frameStartTimeNanos).coerceAtLeast(0L)) / 1_000_000_000f
        writeFrame.clear(widthPx, heightPx, density, elapsedSec)
    }

    fun bedSnapshot(): DogBed3DSnapshot = writeFrame.bed

    fun acquireDogSlot(): Dog3DSnapshot? {
        val idx = writeFrame.dogCount
        if (idx >= Scene3DFrame.MAX_DOGS) return null
        writeFrame.dogCount = idx + 1
        val slot = writeFrame.dogs[idx]
        slot.reset()
        return slot
    }

    fun planeSnapshot(): Plane3DSnapshot = writeFrame.plane

    fun addSmoke(
        xPx: Float,
        yPx: Float,
        depthNorm: Float,
        radiusPx: Float,
        alpha: Float,
        r: Float = 0.96f,
        g: Float = 0.97f,
        b: Float = 0.99f
    ) {
        val idx = writeFrame.smokeCount
        if (idx >= Scene3DFrame.MAX_SMOKES) return
        writeFrame.smokeCount = idx + 1
        val puff = writeFrame.smokes[idx]
        puff.xPx = xPx
        puff.yPx = yPx
        puff.depthNorm = depthNorm
        puff.radiusPx = radiusPx
        puff.alpha = alpha
        puff.r = r
        puff.g = g
        puff.b = b
    }

    fun commitFrame(): Boolean {
        val visible = writeFrame.hasVisibleObjects()
        synchronized(lock) {
            readyFrame.copyFrom(writeFrame)
            hasDirtyFrame = true
            frameSequence++
        }
        return visible
    }

    fun clearAll() {
        synchronized(lock) {
            writeFrame.clear(writeFrame.screenWidthPx, writeFrame.screenHeightPx, writeFrame.density, 0f)
            readyFrame.clear(readyFrame.screenWidthPx, readyFrame.screenHeightPx, readyFrame.density, 0f)
            hasDirtyFrame = true
            frameSequence++
        }
    }

    fun acquireRenderFrame(out: Scene3DFrame): Boolean {
        synchronized(lock) {
            val dirty = hasDirtyFrame
            out.copyFrom(readyFrame)
            hasDirtyFrame = false
            return dirty
        }
    }
}
