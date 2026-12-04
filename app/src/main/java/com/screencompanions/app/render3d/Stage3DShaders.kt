package com.screencompanions.app.render3d

import android.opengl.GLES30
import android.util.Log

/**
 * Compiles and manages OpenGL ES 3.0 shader programs for 3D companion models,
 * translucent propeller motion discs, smoke puffs, and ground shadows.
 */
class Stage3DShaders {
    val litProgram: Int
    val softDiscProgram: Int

    // Lit program uniform locations
    val uLitMvpMatrix: Int
    val uLitModelMatrix: Int
    val uLitViewPos: Int
    val uLitAlpha: Int
    val uLitSpecPower: Int
    val uLitSpecStrength: Int
    val uLitRimStrength: Int
    val uLitTint: Int

    // Soft disc / shadow / prop blur uniform locations
    val uDiscMvpMatrix: Int
    val uDiscInnerColor: Int
    val uDiscOuterColor: Int
    val uDiscMode: Int
    val uDiscAngleRad: Int

    init {
        litProgram = linkProgram(LIT_VERTEX_SHADER, LIT_FRAGMENT_SHADER)
        uLitMvpMatrix = GLES30.glGetUniformLocation(litProgram, "uMvpMatrix")
        uLitModelMatrix = GLES30.glGetUniformLocation(litProgram, "uModelMatrix")
        uLitViewPos = GLES30.glGetUniformLocation(litProgram, "uViewPos")
        uLitAlpha = GLES30.glGetUniformLocation(litProgram, "uAlpha")
        uLitSpecPower = GLES30.glGetUniformLocation(litProgram, "uSpecPower")
        uLitSpecStrength = GLES30.glGetUniformLocation(litProgram, "uSpecStrength")
        uLitRimStrength = GLES30.glGetUniformLocation(litProgram, "uRimStrength")
        uLitTint = GLES30.glGetUniformLocation(litProgram, "uTint")

        softDiscProgram = linkProgram(DISC_VERTEX_SHADER, DISC_FRAGMENT_SHADER)
        uDiscMvpMatrix = GLES30.glGetUniformLocation(softDiscProgram, "uMvpMatrix")
        uDiscInnerColor = GLES30.glGetUniformLocation(softDiscProgram, "uInnerColor")
        uDiscOuterColor = GLES30.glGetUniformLocation(softDiscProgram, "uOuterColor")
        uDiscMode = GLES30.glGetUniformLocation(softDiscProgram, "uMode")
        uDiscAngleRad = GLES30.glGetUniformLocation(softDiscProgram, "uAngleRad")
    }

    fun release() {
        if (litProgram != 0) GLES30.glDeleteProgram(litProgram)
        if (softDiscProgram != 0) GLES30.glDeleteProgram(softDiscProgram)
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        if (shader == 0) {
            Log.e(TAG, "glCreateShader failed for type=$type")
            return 0
        }
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Shader compile error: ${GLES30.glGetShaderInfoLog(shader)}")
            GLES30.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    private fun linkProgram(vertSrc: String, fragSrc: String): Int {
        val vert = compileShader(GLES30.GL_VERTEX_SHADER, vertSrc)
        val frag = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc)
        if (vert == 0 || frag == 0) {
            if (vert != 0) GLES30.glDeleteShader(vert)
            if (frag != 0) GLES30.glDeleteShader(frag)
            return 0
        }
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vert)
        GLES30.glAttachShader(program, frag)
        GLES30.glLinkProgram(program)
        val status = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Program link error: ${GLES30.glGetProgramInfoLog(program)}")
            GLES30.glDeleteProgram(program)
            GLES30.glDeleteShader(vert)
            GLES30.glDeleteShader(frag)
            return 0
        }
        GLES30.glDeleteShader(vert)
        GLES30.glDeleteShader(frag)
        return program
    }

    companion object {
        private const val TAG = "CompanionGL3D"

        private val LIT_VERTEX_SHADER = """
            #version 300 es
            precision highp float;

            layout(location = 0) in vec3 aPos;
            layout(location = 1) in vec3 aNormal;
            layout(location = 2) in vec4 aColor;

            uniform mat4 uMvpMatrix;
            uniform mat4 uModelMatrix;

            out vec3 vWorldPos;
            out vec3 vWorldNormal;
            out vec4 vColor;

            void main() {
                vec4 worldPos = uModelMatrix * vec4(aPos, 1.0);
                vWorldPos = worldPos.xyz;
                vWorldNormal = mat3(uModelMatrix) * aNormal;
                vColor = aColor;
                gl_Position = uMvpMatrix * vec4(aPos, 1.0);
            }
        """.trimIndent()

        private val LIT_FRAGMENT_SHADER = """
            #version 300 es
            precision highp float;

            in vec3 vWorldPos;
            in vec3 vWorldNormal;
            in vec4 vColor;

            uniform vec3 uViewPos;
            uniform float uAlpha;
            uniform float uSpecPower;
            uniform float uSpecStrength;
            uniform float uRimStrength;
            uniform vec3 uTint;

            out vec4 fragColor;

            void main() {
                vec3 n = normalize(vWorldNormal);
                if (!gl_FrontFacing) {
                    n = -n;
                }
                vec3 v = normalize(uViewPos - vWorldPos);

                // 3-point studio lighting + sky/ground hemisphere bounce for clear 3D readability
                vec3 keyDir = normalize(vec3(-0.38, 0.78, 0.50));
                vec3 fillDir = normalize(vec3(0.62, -0.10, 0.78));
                vec3 backRimDir = normalize(vec3(0.20, 0.58, -0.79));

                float keyWrap = dot(n, keyDir) * 0.5 + 0.5;
                float keyDiff = pow(clamp(keyWrap, 0.0, 1.0), 1.52);
                float fillDiff = max(dot(n, fillDir), 0.0);
                float backBounce = max(dot(n, backRimDir), 0.0) * 0.22;

                vec3 skyAmb = vec3(0.40, 0.46, 0.56);
                vec3 groundAmb = vec3(0.18, 0.17, 0.16);
                vec3 hemiAmb = mix(groundAmb, skyAmb, n.y * 0.5 + 0.5) * 0.36;

                vec3 lightAccum = hemiAmb
                    + vec3(1.00, 0.97, 0.92) * (keyDiff * 0.84)
                    + vec3(0.55, 0.66, 0.80) * (fillDiff * 0.26)
                    + vec3(0.85, 0.90, 0.98) * backBounce;

                vec3 halfVec = normalize(keyDir + v);
                float spec = pow(max(dot(n, halfVec), 0.0), max(uSpecPower, 2.0)) * uSpecStrength;

                float fresnel = pow(1.0 - max(dot(n, v), 0.0), 2.8);
                vec3 rim = vec3(0.92, 0.95, 1.00) * (fresnel * uRimStrength);

                float ao = clamp(vColor.a, 0.35, 1.0);
                vec3 baseColor = vColor.rgb * uTint;
                vec3 lit = baseColor * lightAccum * ao + vec3(spec) + rim * (0.45 + 0.55 * ao);

                // Contrast-preserving highlight shoulder keeps darks rich and reds deeply saturated
                lit = clamp(lit / (vec3(0.86) + lit * 0.28), 0.0, 1.0);

                float a = clamp(uAlpha, 0.0, 1.0);
                fragColor = vec4(lit * a, a);
            }
        """.trimIndent()

        private val DISC_VERTEX_SHADER = """
            #version 300 es
            precision highp float;

            layout(location = 0) in vec3 aPos;
            layout(location = 1) in vec2 aUv;

            uniform mat4 uMvpMatrix;

            out vec2 vUv;

            void main() {
                vUv = aUv;
                gl_Position = uMvpMatrix * vec4(aPos, 1.0);
            }
        """.trimIndent()

        private val DISC_FRAGMENT_SHADER = """
            #version 300 es
            precision highp float;

            in vec2 vUv;

            uniform vec4 uInnerColor;
            uniform vec4 uOuterColor;
            uniform int uMode;
            uniform float uAngleRad;

            out vec4 fragColor;

            void main() {
                float dist = length(vUv);
                if (dist > 1.0) discard;

                if (uMode == 1) {
                    // Spinning propeller blur disc: subtle translucent vortex with crisp outer tip ring
                    float angle = atan(vUv.y, vUv.x) - uAngleRad;
                    float blades = 0.5 + 0.5 * cos(angle * 2.0);
                    float radialBand = smoothstep(0.14, 0.35, dist) * (1.0 - smoothstep(0.92, 1.0, dist));
                    float tipRing = smoothstep(0.84, 0.92, dist) * (1.0 - smoothstep(0.94, 1.0, dist));
                    float alpha = radialBand * (0.14 + 0.16 * pow(blades, 2.0)) * uInnerColor.a
                                + tipRing * 0.22 * uOuterColor.a;
                    vec3 col = mix(uInnerColor.rgb, uOuterColor.rgb, tipRing);
                    fragColor = vec4(col * alpha, alpha);
                } else if (uMode == 2) {
                    // Ground contact shadow (elliptical soft falloff)
                    float falloff = exp(-dist * dist * 3.4) * (1.0 - smoothstep(0.75, 1.0, dist));
                    float alpha = falloff * uInnerColor.a;
                    fragColor = vec4(uInnerColor.rgb * alpha, alpha);
                } else {
                    // 3D smoke / contrail puff
                    float radial = smoothstep(1.0, 0.15, dist);
                    float domeShade = 0.85 + 0.15 * clamp(-vUv.y + 0.3 * -vUv.x, -1.0, 1.0);
                    vec4 mixed = mix(uOuterColor, uInnerColor, radial);
                    float alpha = radial * radial * mixed.a;
                    fragColor = vec4(mixed.rgb * domeShade * alpha, alpha);
                }
            }
        """.trimIndent()
    }
}
