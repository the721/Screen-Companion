package com.screencompanions.app.render3d

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Immutable GPU mesh backed by OpenGL ES 3.0 VAO, VBO, and 32-bit IBO.
 */
class GpuMesh(
    private val vaoId: Int,
    private val vboId: Int,
    private val iboId: Int,
    private val indexCount: Int
) {
    fun render() {
        if (vaoId == 0 || indexCount <= 0) return
        GLES30.glBindVertexArray(vaoId)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
    }

    fun release() {
        val ids = intArrayOf(vboId, iboId)
        GLES30.glDeleteBuffers(2, ids, 0)
        if (vaoId != 0) {
            val vaos = intArrayOf(vaoId)
            GLES30.glDeleteVertexArrays(1, vaos, 0)
        }
    }
}

/**
 * Immutable quad GPU mesh used by [Stage3DShaders.softDiscProgram].
 */
class SoftDiscMesh(
    private val vaoId: Int,
    private val vboId: Int
) {
    fun render() {
        if (vaoId == 0) return
        GLES30.glBindVertexArray(vaoId)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
    }

    fun release() {
        if (vboId != 0) GLES30.glDeleteBuffers(1, intArrayOf(vboId), 0)
        if (vaoId != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(vaoId), 0)
    }

    companion object {
        fun build(): SoftDiscMesh {
            val verts = floatArrayOf(
                -1f, -1f, 0f, -1f, -1f,
                 1f, -1f, 0f,  1f, -1f,
                -1f,  1f, 0f, -1f,  1f,
                 1f,  1f, 0f,  1f,  1f
            )
            val vaos = IntArray(1)
            val vbos = IntArray(1)
            GLES30.glGenVertexArrays(1, vaos, 0)
            GLES30.glGenBuffers(1, vbos, 0)

            val buf = ByteBuffer.allocateDirect(verts.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
            buf.put(verts).position(0)

            GLES30.glBindVertexArray(vaos[0])
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbos[0])
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, buf, GLES30.GL_STATIC_DRAW)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 20, 0)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 20, 12)
            GLES30.glBindVertexArray(0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
            return SoftDiscMesh(vaos[0], vbos[0])
        }
    }
}

/**
 * Cross-section station along a lofted 3D fuselage, dog torso, muzzle, or tail.
 */
data class LoftStation(
    val x: Float,
    val y: Float,
    val z: Float,
    val rx: Float,
    val ry: Float,
    val power: Float = 2f,
    val topScale: Float = 1f,
    val bottomScale: Float = 1f
)

/**
 * Spanwise station along a sculpted 3D swept airfoil (wings, stabilator, fin, prop blades).
 * [span] runs along +X (or vertical Y when built vertically).
 */
data class WingStation(
    val x: Float,
    val y: Float,
    val zLeading: Float,
    val chord: Float,
    val thickness: Float,
    val camber: Float = 0.03f,
    val twistDeg: Float = 0f
)

/**
 * Procedural high-resolution indexed 3D mesh builder with per-vertex RGB + AO colors
 * and automatic smooth area-weighted vertex normal computation per sub-part.
 */
class Mesh3DBuilder {
    private var floats = FloatArray(16384)
    private var floatCount = 0
    private var indices = IntArray(8192)
    private var indexCount = 0

    // Reusable 4-float RGBA scratch for color callbacks during initialization.
    private val colorScratch = FloatArray(4)

    fun reset() {
        floatCount = 0
        indexCount = 0
    }

    private fun ensureVertexCapacity(extraFloats: Int) {
        val needed = floatCount + extraFloats
        if (needed > floats.size) {
            var newCap = floats.size * 2
            while (newCap < needed) newCap *= 2
            floats = floats.copyOf(newCap)
        }
    }

    private fun ensureIndexCapacity(extraIndices: Int) {
        val needed = indexCount + extraIndices
        if (needed > indices.size) {
            var newCap = indices.size * 2
            while (newCap < needed) newCap *= 2
            indices = indices.copyOf(newCap)
        }
    }

    private fun addVertex(
        x: Float,
        y: Float,
        z: Float,
        nx: Float,
        ny: Float,
        nz: Float,
        r: Float,
        g: Float,
        b: Float,
        ao: Float = 1f
    ): Int {
        ensureVertexCapacity(STRIDE_FLOATS)
        val idx = floatCount / STRIDE_FLOATS
        floats[floatCount++] = x
        floats[floatCount++] = y
        floats[floatCount++] = z
        floats[floatCount++] = nx
        floats[floatCount++] = ny
        floats[floatCount++] = nz
        floats[floatCount++] = r
        floats[floatCount++] = g
        floats[floatCount++] = b
        floats[floatCount++] = ao
        return idx
    }

    private fun addTriangle(i0: Int, i1: Int, i2: Int) {
        ensureIndexCapacity(3)
        indices[indexCount++] = i0
        indices[indexCount++] = i1
        indices[indexCount++] = i2
    }

    private fun addQuad(a: Int, b: Int, c: Int, d: Int) {
        addTriangle(a, b, c)
        addTriangle(a, c, d)
    }

    /**
     * Computes area-weighted smooth normals for triangles added since [startIndexOffset],
     * affecting vertices from [startVertex] onward.
     */
    private fun computeSmoothNormals(startVertex: Int, startIndexOffset: Int) {
        val totalVertices = floatCount / STRIDE_FLOATS
        for (v in startVertex until totalVertices) {
            val base = v * STRIDE_FLOATS
            floats[base + 3] = 0f
            floats[base + 4] = 0f
            floats[base + 5] = 0f
        }
        var idx = startIndexOffset
        while (idx + 2 < indexCount) {
            val i0 = indices[idx]
            val i1 = indices[idx + 1]
            val i2 = indices[idx + 2]
            idx += 3
            val b0 = i0 * STRIDE_FLOATS
            val b1 = i1 * STRIDE_FLOATS
            val b2 = i2 * STRIDE_FLOATS

            val ux = floats[b1] - floats[b0]
            val uy = floats[b1 + 1] - floats[b0 + 1]
            val uz = floats[b1 + 2] - floats[b0 + 2]

            val vx = floats[b2] - floats[b0]
            val vy = floats[b2 + 1] - floats[b0 + 1]
            val vz = floats[b2 + 2] - floats[b0 + 2]

            val nx = uy * vz - uz * vy
            val ny = uz * vx - ux * vz
            val nz = ux * vy - uy * vx

            if (i0 >= startVertex) {
                floats[b0 + 3] += nx
                floats[b0 + 4] += ny
                floats[b0 + 5] += nz
            }
            if (i1 >= startVertex) {
                floats[b1 + 3] += nx
                floats[b1 + 4] += ny
                floats[b1 + 5] += nz
            }
            if (i2 >= startVertex) {
                floats[b2 + 3] += nx
                floats[b2 + 4] += ny
                floats[b2 + 5] += nz
            }
        }
        for (v in startVertex until totalVertices) {
            val base = v * STRIDE_FLOATS
            val nx = floats[base + 3]
            val ny = floats[base + 4]
            val nz = floats[base + 5]
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-6f) {
                floats[base + 3] = nx / len
                floats[base + 4] = ny / len
                floats[base + 5] = nz / len
            } else {
                floats[base + 4] = 1f
            }
        }
    }

    /**
     * Adds an ellipsoid centered at (cx, cy, cz), optionally rotated around X, Y, Z (in radians).
     */
    fun addEllipsoid(
        cx: Float,
        cy: Float,
        cz: Float,
        rx: Float,
        ry: Float,
        rz: Float,
        rings: Int = 14,
        sectors: Int = 20,
        rotXRad: Float = 0f,
        rotYRad: Float = 0f,
        rotZRad: Float = 0f,
        colorFn: (lx: Float, ly: Float, lz: Float, out: FloatArray) -> Unit
    ) {
        val startVertex = floatCount / STRIDE_FLOATS
        val startIndex = indexCount

        val cxRot = cos(rotXRad)
        val sxRot = sin(rotXRad)
        val cyRot = cos(rotYRad)
        val syRot = sin(rotYRad)
        val czRot = cos(rotZRad)
        val szRot = sin(rotZRad)

        val ringStride = sectors + 1
        for (r in 0..rings) {
            val phi = (r.toFloat() / rings) * PI.toFloat()
            val sinPhi = sin(phi)
            val cosPhi = cos(phi)
            for (s in 0..sectors) {
                val theta = (s.toFloat() / sectors) * (2f * PI.toFloat())
                val cosTheta = cos(theta)
                val sinTheta = sin(theta)

                val lx = rx * sinPhi * cosTheta
                val ly = ry * cosPhi
                val lz = rz * sinPhi * sinTheta

                // Rotate local Z -> X -> Y
                val zx = lx * czRot - ly * szRot
                val zy = lx * szRot + ly * czRot
                val zz = lz

                val xx = zx
                val xy = zy * cxRot - zz * sxRot
                val xz = zy * sxRot + zz * cxRot

                val wx = xx * cyRot + xz * syRot + cx
                val wy = xy + cy
                val wz = -xx * syRot + xz * cyRot + cz

                colorScratch[0] = 1f
                colorScratch[1] = 1f
                colorScratch[2] = 1f
                colorScratch[3] = 1f
                colorFn(lx / maxOf(rx, 1e-4f), ly / maxOf(ry, 1e-4f), lz / maxOf(rz, 1e-4f), colorScratch)

                addVertex(
                    wx, wy, wz,
                    0f, 1f, 0f,
                    colorScratch[0], colorScratch[1], colorScratch[2], colorScratch[3]
                )
            }
        }

        for (r in 0 until rings) {
            for (s in 0 until sectors) {
                val a = startVertex + r * ringStride + s
                val b = a + ringStride
                val c = b + 1
                val d = a + 1
                if (r != 0) addTriangle(a, b, d)
                if (r != rings - 1) addTriangle(b, c, d)
            }
        }
        computeSmoothNormals(startVertex, startIndex)
    }

    /**
     * Adds a lofted tube along a sequence of [LoftStation]s whose cross-sections lie in the XY plane
     * and sweep primarily along Z (or any curve defined by stations).
     */
    fun addLoftedProfile(
        stations: List<LoftStation>,
        radialSegments: Int = 24,
        closedFront: Boolean = true,
        closedBack: Boolean = true,
        colorFn: (stationIdx: Int, u: Float, thetaRad: Float, x: Float, y: Float, z: Float, out: FloatArray) -> Unit
    ) {
        if (stations.size < 2) return
        val startVertex = floatCount / STRIDE_FLOATS
        val startIndex = indexCount
        val ringStride = radialSegments + 1
        val maxStationIdx = (stations.size - 1).toFloat()

        for (i in stations.indices) {
            val st = stations[i]
            val u = i / maxStationIdx
            val exp = 2f / st.power.coerceAtLeast(0.5f)
            for (s in 0..radialSegments) {
                val theta = (s.toFloat() / radialSegments) * (2f * PI.toFloat())
                val ct = cos(theta)
                val stSin = sin(theta)
                val sx = sign(ct) * abs(ct).pow(exp)
                val syRaw = sign(stSin) * abs(stSin).pow(exp)
                val sy = if (syRaw >= 0f) syRaw * st.topScale else syRaw * st.bottomScale

                val vx = st.x + st.rx * sx
                val vy = st.y + st.ry * sy
                val vz = st.z

                colorScratch[0] = 1f
                colorScratch[1] = 1f
                colorScratch[2] = 1f
                colorScratch[3] = 1f
                colorFn(i, u, theta, vx, vy, vz, colorScratch)

                addVertex(
                    vx, vy, vz,
                    0f, 1f, 0f,
                    colorScratch[0], colorScratch[1], colorScratch[2], colorScratch[3]
                )
            }
        }

        for (i in 0 until stations.size - 1) {
            for (s in 0 until radialSegments) {
                val a = startVertex + i * ringStride + s
                val b = a + ringStride
                val c = b + 1
                val d = a + 1
                addQuad(a, b, c, d)
            }
        }

        if (closedFront) {
            val first = stations.first()
            colorScratch[0] = 1f; colorScratch[1] = 1f; colorScratch[2] = 1f; colorScratch[3] = 1f
            colorFn(0, 0f, 0f, first.x, first.y, first.z, colorScratch)
            val centerIdx = addVertex(
                first.x, first.y, first.z,
                0f, 0f, 1f,
                colorScratch[0], colorScratch[1], colorScratch[2], colorScratch[3]
            )
            for (s in 0 until radialSegments) {
                val a = startVertex + s
                val d = a + 1
                addTriangle(centerIdx, d, a)
            }
        }
        if (closedBack) {
            val last = stations.last()
            val lastRingStart = startVertex + (stations.size - 1) * ringStride
            colorScratch[0] = 1f; colorScratch[1] = 1f; colorScratch[2] = 1f; colorScratch[3] = 1f
            colorFn(stations.size - 1, 1f, 0f, last.x, last.y, last.z, colorScratch)
            val centerIdx = addVertex(
                last.x, last.y, last.z,
                0f, 0f, -1f,
                colorScratch[0], colorScratch[1], colorScratch[2], colorScratch[3]
            )
            for (s in 0 until radialSegments) {
                val a = lastRingStart + s
                val d = a + 1
                addTriangle(centerIdx, a, d)
            }
        }

        computeSmoothNormals(startVertex, startIndex)
    }

    /**
     * Adds a tapered oval limb or cylinder segment between (x0,y0,z0) and (x1,y1,z1).
     */
    fun addTaperedSegment(
        x0: Float, y0: Float, z0: Float, rx0: Float, rz0: Float,
        x1: Float, y1: Float, z1: Float, rx1: Float, rz1: Float,
        segments: Int = 16,
        rings: Int = 4,
        capStart: Boolean = true,
        capEnd: Boolean = true,
        colorFn: (u: Float, thetaRad: Float, x: Float, y: Float, z: Float, out: FloatArray) -> Unit
    ) {
        val dx = x1 - x0
        val dy = y1 - y0
        val dz = z1 - z0
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 1e-5f) return

        val ax = dx / len
        val ay = dy / len
        val az = dz / len

        // Orthonormal basis around axis (ax, ay, az)
        val refX = if (abs(ax) < 0.8f) 1f else 0f
        val refY = if (abs(ax) < 0.8f) 0f else 1f
        val refZ = 0f

        var tx = ay * refZ - az * refY
        var ty = az * refX - ax * refZ
        var tz = ax * refY - ay * refX
        val tLen = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-5f)
        tx /= tLen; ty /= tLen; tz /= tLen

        val bx = ay * tz - az * ty
        val by = az * tx - ax * tz
        val bz = ax * ty - ay * tx

        val startVertex = floatCount / STRIDE_FLOATS
        val startIndex = indexCount
        val ringStride = segments + 1

        for (r in 0..rings) {
            val u = r.toFloat() / rings
            val cx = x0 + dx * u
            val cy = y0 + dy * u
            val cz = z0 + dz * u
            val rx = rx0 + (rx1 - rx0) * u
            val rz = rz0 + (rz1 - rz0) * u

            for (s in 0..segments) {
                val theta = (s.toFloat() / segments) * (2f * PI.toFloat())
                val c = cos(theta)
                val sn = sin(theta)
                val px = cx + (tx * rx * c + bx * rz * sn)
                val py = cy + (ty * rx * c + by * rz * sn)
                val pz = cz + (tz * rx * c + bz * rz * sn)

                colorScratch[0] = 1f; colorScratch[1] = 1f; colorScratch[2] = 1f; colorScratch[3] = 1f
                colorFn(u, theta, px, py, pz, colorScratch)
                addVertex(
                    px, py, pz,
                    0f, 1f, 0f,
                    colorScratch[0], colorScratch[1], colorScratch[2], colorScratch[3]
                )
            }
        }

        for (r in 0 until rings) {
            for (s in 0 until segments) {
                val a = startVertex + r * ringStride + s
                val b = a + ringStride
                val c = b + 1
                val d = a + 1
                addQuad(a, b, c, d)
            }
        }

        if (capStart) {
            colorScratch[0] = 1f; colorScratch[1] = 1f; colorScratch[2] = 1f; colorScratch[3] = 1f
            colorFn(0f, 0f, x0, y0, z0, colorScratch)
            val cIdx = addVertex(x0, y0, z0, -ax, -ay, -az, colorScratch[0], colorScratch[1], colorScratch[2], colorScratch[3])
            for (s in 0 until segments) {
                addTriangle(cIdx, startVertex + s + 1, startVertex + s)
            }
        }
        if (capEnd) {
            val lastStart = startVertex + rings * ringStride
            colorScratch[0] = 1f; colorScratch[1] = 1f; colorScratch[2] = 1f; colorScratch[3] = 1f
            colorFn(1f, 0f, x1, y1, z1, colorScratch)
            val cIdx = addVertex(x1, y1, z1, ax, ay, az, colorScratch[0], colorScratch[1], colorScratch[2], colorScratch[3])
            for (s in 0 until segments) {
                addTriangle(cIdx, lastStart + s, lastStart + s + 1)
            }
        }

        computeSmoothNormals(startVertex, startIndex)
    }

    /**
     * Adds a sculpted 3D swept airfoil along horizontal span (+X/-X).
     * Z runs forward (+Z nose) to aft (-Z tail), so leading edge is at zLeading and trailing edge at zLeading - chord.
     */
    fun addHorizontalWing(
        stations: List<WingStation>,
        chordSamples: Int = 18,
        mirrorX: Boolean = false,
        colorFn: (spanU: Float, chordV: Float, topSurface: Boolean, x: Float, y: Float, z: Float, out: FloatArray) -> Unit
    ) {
        if (stations.size < 2) return
        val sides = if (mirrorX) intArrayOf(1, -1) else intArrayOf(1)
        val profileCount = chordSamples * 2 + 1 // wraps trailing -> top -> leading -> bottom -> trailing

        for (side in sides) {
            val startVertex = floatCount / STRIDE_FLOATS
            val startIndex = indexCount
            val maxSt = (stations.size - 1).toFloat()

            for (i in stations.indices) {
                val st = stations[i]
                val u = i / maxSt
                val twistRad = st.twistDeg * (PI.toFloat() / 180f)
                val ct = cos(twistRad)
                val snt = sin(twistRad)

                for (p in 0 until profileCount) {
                    val isTop = p <= chordSamples
                    val chordT = if (isTop) {
                        // 0 at leading edge, 1 at trailing edge
                        1f - p.toFloat() / chordSamples
                    } else {
                        (p - chordSamples).toFloat() / chordSamples
                    }
                    // NACA-style symmetric + slight camber distribution
                    val halfT = 5f * st.thickness * (
                        0.2969f * sqrt(chordT.coerceAtLeast(0f))
                            - 0.1260f * chordT
                            - 0.3516f * chordT * chordT
                            + 0.2843f * chordT * chordT * chordT
                            - 0.1015f * chordT * chordT * chordT * chordT
                        )
                    val camberY = 4f * st.camber * st.chord * chordT * (1f - chordT)
                    val localY = camberY + if (isTop) halfT else -halfT
                    val localZ = st.zLeading - chordT * st.chord

                    // Twist around leading-quarter-chord
                    val pivotZ = st.zLeading - st.chord * 0.25f
                    val dzPivot = localZ - pivotZ
                    val rotY = localY * ct - dzPivot * snt
                    val rotZ = pivotZ + localY * snt + dzPivot * ct

                    val vx = st.x * side
                    val vy = st.y + rotY
                    val vz = rotZ

                    colorScratch[0] = 1f; colorScratch[1] = 1f; colorScratch[2] = 1f; colorScratch[3] = 1f
                    colorFn(u, chordT, isTop, vx, vy, vz, colorScratch)
                    addVertex(vx, vy, vz, 0f, if (isTop) 1f else -1f, 0f, colorScratch[0], colorScratch[1], colorScratch[2], colorScratch[3])
                }
            }

            for (i in 0 until stations.size - 1) {
                for (p in 0 until profileCount - 1) {
                    val a = startVertex + i * profileCount + p
                    val b = a + profileCount
                    val c = b + 1
                    val d = a + 1
                    if (side > 0) addQuad(a, b, c, d) else addQuad(a, d, c, b)
                }
            }

            // Wingtip cap on outer end
            val tipIdx = stations.size - 1
            val tip = stations[tipIdx]
            val tipCenterX = tip.x * side
            val tipCenterY = tip.y
            val tipCenterZ = tip.zLeading - tip.chord * 0.45f
            colorScratch[0] = 1f; colorScratch[1] = 1f; colorScratch[2] = 1f; colorScratch[3] = 1f
            colorFn(1f, 0.45f, true, tipCenterX, tipCenterY, tipCenterZ, colorScratch)
            val tipVert = addVertex(
                tipCenterX + side * 0.01f, tipCenterY, tipCenterZ,
                side.toFloat(), 0f, 0f,
                colorScratch[0], colorScratch[1], colorScratch[2], colorScratch[3]
            )
            val tipRing = startVertex + tipIdx * profileCount
            for (p in 0 until profileCount - 1) {
                if (side > 0) {
                    addTriangle(tipVert, tipRing + p, tipRing + p + 1)
                } else {
                    addTriangle(tipVert, tipRing + p + 1, tipRing + p)
                }
            }

            computeSmoothNormals(startVertex, startIndex)
        }
    }

    /**
     * Adds a vertical aerodynamic fin (tail fin, swept vertically in +Y) with NACA thickness along X.
     */
    fun addVerticalFin(
        stations: List<WingStation>,
        chordSamples: Int = 14,
        colorFn: (heightU: Float, chordV: Float, x: Float, y: Float, z: Float, out: FloatArray) -> Unit
    ) {
        if (stations.size < 2) return
        val startVertex = floatCount / STRIDE_FLOATS
        val startIndex = indexCount
        val profileCount = chordSamples * 2 + 1
        val maxSt = (stations.size - 1).toFloat()

        for (i in stations.indices) {
            val st = stations[i] // st.x = X center (0), st.y = vertical Y height
            val u = i / maxSt
            for (p in 0 until profileCount) {
                val isRight = p <= chordSamples
                val chordT = if (isRight) 1f - p.toFloat() / chordSamples else (p - chordSamples).toFloat() / chordSamples
                val halfT = 5f * st.thickness * (
                    0.2969f * sqrt(chordT.coerceAtLeast(0f))
                        - 0.1260f * chordT
                        - 0.3516f * chordT * chordT
                        + 0.2843f * chordT * chordT * chordT
                        - 0.1015f * chordT * chordT * chordT * chordT
                    )
                val vx = st.x + if (isRight) halfT else -halfT
                val vy = st.y
                val vz = st.zLeading - chordT * st.chord

                colorScratch[0] = 1f; colorScratch[1] = 1f; colorScratch[2] = 1f; colorScratch[3] = 1f
                colorFn(u, chordT, vx, vy, vz, colorScratch)
                addVertex(vx, vy, vz, if (isRight) 1f else -1f, 0f, 0f, colorScratch[0], colorScratch[1], colorScratch[2], colorScratch[3])
            }
        }

        for (i in 0 until stations.size - 1) {
            for (p in 0 until profileCount - 1) {
                val a = startVertex + i * profileCount + p
                val b = a + profileCount
                val c = b + 1
                val d = a + 1
                addQuad(a, b, c, d)
            }
        }

        // Top tip cap
        val topIdx = stations.size - 1
        val top = stations[topIdx]
        val topZ = top.zLeading - top.chord * 0.5f
        colorScratch[0] = 1f; colorScratch[1] = 1f; colorScratch[2] = 1f; colorScratch[3] = 1f
        colorFn(1f, 0.5f, 0f, top.y + 0.01f, topZ, colorScratch)
        val topVert = addVertex(0f, top.y + 0.01f, topZ, 0f, 1f, 0f, colorScratch[0], colorScratch[1], colorScratch[2], colorScratch[3])
        val topRing = startVertex + topIdx * profileCount
        for (p in 0 until profileCount - 1) {
            addTriangle(topVert, topRing + p, topRing + p + 1)
        }

        computeSmoothNormals(startVertex, startIndex)
    }

    /**
     * Adds a seamless closed elliptical torus ring (used for plush dog bed bolsters),
     * welding both seam ends cleanly for zero faceted gaps.
     */
    fun addTorusRing(
        cx: Float,
        cy: Float,
        cz: Float,
        majorRx: Float,
        majorRz: Float,
        minorR: Float,
        majorSegments: Int = 36,
        minorSegments: Int = 16,
        frontNotchDepth: Float = 0.065f,
        colorFn: (x: Float, y: Float, z: Float, out: FloatArray) -> Unit
    ) {
        val startVertex = floatCount / STRIDE_FLOATS
        val startIndex = indexCount
        val ringStride = minorSegments + 1

        for (i in 0..majorSegments) {
            val u = i.toFloat() / majorSegments
            val a = u * (2f * PI.toFloat())
            val cosA = cos(a)
            val sinA = sin(a)

            val ringCx = cx + majorRx * cosA
            val ringCz = cz + majorRz * sinA
            // Smooth entry dip at front (+Z, where sinA > 0)
            val frontFactor = ((sinA - 0.15f) / 0.85f).coerceIn(0f, 1f)
            val dip = frontFactor * frontFactor * frontNotchDepth
            val ringCy = cy - dip
            val localMinorY = minorR * (1f - dip * 1.6f).coerceAtLeast(0.65f)

            for (j in 0..minorSegments) {
                val b = (j.toFloat() / minorSegments) * (2f * PI.toFloat())
                val cosB = cos(b)
                val sinB = sin(b)

                val px = ringCx + minorR * cosB * cosA
                val py = ringCy + localMinorY * sinB
                val pz = ringCz + minorR * cosB * sinA

                val nx = cosB * cosA
                val ny = sinB
                val nz = cosB * sinA

                colorScratch[0] = 1f; colorScratch[1] = 1f; colorScratch[2] = 1f; colorScratch[3] = 1f
                colorFn(px, py, pz, colorScratch)
                addVertex(px, py, pz, nx, ny, nz, colorScratch[0], colorScratch[1], colorScratch[2], colorScratch[3])
            }
        }

        for (i in 0 until majorSegments) {
            for (j in 0 until minorSegments) {
                val a = startVertex + i * ringStride + j
                val b = a + ringStride
                val c = b + 1
                val d = a + 1
                addQuad(a, b, c, d)
            }
        }
        val _unused = startIndex
    }

    /**
     * Uploads current accumulated vertices and indices to OpenGL ES 3.0 VAO/VBO/IBO.
     */
    fun buildGpuMesh(): GpuMesh {
        val vaos = IntArray(1)
        val bufs = IntArray(2)
        GLES30.glGenVertexArrays(1, vaos, 0)
        GLES30.glGenBuffers(2, bufs, 0)

        val vBuf = ByteBuffer.allocateDirect(floatCount * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        vBuf.put(floats, 0, floatCount).position(0)

        val iBuf = ByteBuffer.allocateDirect(indexCount * 4)
            .order(ByteOrder.nativeOrder())
            .asIntBuffer()
        iBuf.put(indices, 0, indexCount).position(0)

        GLES30.glBindVertexArray(vaos[0])

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, bufs[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, floatCount * 4, vBuf, GLES30.GL_STATIC_DRAW)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, bufs[1])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indexCount * 4, iBuf, GLES30.GL_STATIC_DRAW)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, STRIDE_BYTES, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, STRIDE_BYTES, 12)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, STRIDE_BYTES, 24)

        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)

        return GpuMesh(vaos[0], bufs[0], bufs[1], indexCount)
    }

    companion object {
        const val STRIDE_FLOATS = 10
        const val STRIDE_BYTES = STRIDE_FLOATS * 4
    }
}
