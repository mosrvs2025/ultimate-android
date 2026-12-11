package app.ultimate.holo

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws the hologram: the same small scene twice, once into the top half of the view through the wall's off-axis
 * matrix and once into the bottom half through the floor's, so both halves agree at the fold. Everything the
 * renderer needs is set from the UI thread through the volatile fields.
 */
class HoloRenderer : GLSurfaceView.Renderer {
    @Volatile var hingeDeg = 90f
    @Volatile var eye = HoloMath.DEFAULT_EYE
    /** Pixels from the top of the view down to the fold. */
    @Volatile var creaseFromTop = -1
    @Volatile var xdpi = 420f
    @Volatile var ydpi = 420f
    /** Ink's body language this moment (see [InkMind]). */
    @Volatile var ink = InkMind.Pose()

    private var width = 1
    private var height = 1
    private val start = System.nanoTime()
    private var lit = 0
    private var flat = 0
    private lateinit var sphere: FloatBuffer
    private lateinit var sphereIdx: ShortBuffer
    private var sphereCount = 0
    private val tris = Batch()
    private val lines = Batch()

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        lit = program(LIT_VS, LIT_FS)
        flat = program(FLAT_VS, FLAT_FS)
        val (v, i) = sphereMesh(20, 14)
        sphere = floats(v); sphereIdx = shorts(i); sphereCount = i.size
        GLES20.glClearColor(0f, 0f, 0f, 1f)
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) { width = w.coerceAtLeast(1); height = h.coerceAtLeast(2) }

    override fun onDrawFrame(gl: GL10?) {
        val t = (System.nanoTime() - start) / 1e9f
        val crease = (if (creaseFromTop > 0) creaseFromTop else height / 2).coerceIn(1, height - 1)
        val layout = HoloLayout.of(width, height, crease, xdpi, ydpi, hingeDeg, eye)
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        val foldGl = height - crease
        build(layout, t)
        // Top half: its bottom edge is the fold. Bottom half: its top edge is the fold.
        half(0, foldGl, width, height - foldGl, layout.wallMatrix, layout, t)
        half(0, 0, width, foldGl, layout.floorMatrix, layout, t)
    }

    private fun half(x: Int, y: Int, w: Int, h: Int, vp: FloatArray, layout: HoloLayout, t: Float) {
        GLES20.glViewport(x, y, w, h); GLES20.glScissor(x, y, w, h)
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(flat)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(flat, "uVP"), 1, false, vp, 0)
        GLES20.glDepthMask(true)
        drawBatch(tris, GLES20.GL_TRIANGLES)
        GLES20.glDepthMask(false)
        drawBatch(lines, GLES20.GL_LINES)
        drawBatch(shadow, GLES20.GL_TRIANGLES)
        GLES20.glDepthMask(true)
        creature(vp, layout, t)
        motes(layout, t)
    }

    private val shadow = Batch()

    /** The room: floor and wall (or the well when open flat), their grids, and the creature's shadow. */
    private fun build(l: HoloLayout, t: Float) {
        tris.clear(); lines.clear(); shadow.clear()
        val hw = l.widthMm / 2
        val base = floatArrayOf(0.03f, 0.07f, 0.13f, 1f)
        val deep = floatArrayOf(0.0f, 0.01f, 0.03f, 1f)
        val grid = floatArrayOf(0.2f, 0.85f, 1f, 0.28f)
        if (l.flat) {
            val y = l.floorY; val z0 = -l.wallMm; val z1 = l.floorMm
            tris.quad(V3(-hw, y, z1), V3(hw, y, z1), V3(hw, y, z0), V3(-hw, y, z0), base, base, base, base)
            // Side walls of the well, darker toward the bottom (where light can't reach).
            val rim = listOf(V3(-hw, 0f, z1), V3(hw, 0f, z1), V3(hw, 0f, z0), V3(-hw, 0f, z0))
            for (i in 0 until 4) {
                val a = rim[i]; val b = rim[(i + 1) % 4]
                tris.quad(a, b, V3(b.x, y, b.z), V3(a.x, y, a.z), base, base, deep, deep)
            }
            gridOn(lines, V3(-hw, y, z0), V3(1f, 0f, 0f), V3(0f, 0f, 1f), l.widthMm, z1 - z0, grid)
            var d = -10f
            while (d > y) { for (i in 0 until 4) { val a = rim[i]; val b = rim[(i + 1) % 4]; lines.line(V3(a.x, d, a.z), V3(b.x, d, b.z), grid) }; d -= 10f }
        } else {
            val dir = HoloMath.wallDirection(l.hingeDeg)
            val ao = minOf(14f, l.floorMm / 4)
            // Floor: dark right at the fold (ambient occlusion), lit further out.
            tris.quad(V3(-hw, 0f, ao), V3(hw, 0f, ao), V3(hw, 0f, 0f), V3(-hw, 0f, 0f), base, base, deep, deep)
            tris.quad(V3(-hw, 0f, l.floorMm), V3(hw, 0f, l.floorMm), V3(hw, 0f, ao), V3(-hw, 0f, ao), base, base, base, base)
            val a1 = dir * ao; val top = dir * l.wallMm
            tris.quad(V3(-hw, 0f, 0f), V3(hw, 0f, 0f), V3(hw, a1.y, a1.z), V3(-hw, a1.y, a1.z), deep, deep, base, base)
            tris.quad(V3(-hw, a1.y, a1.z), V3(hw, a1.y, a1.z), V3(hw, top.y, top.z), V3(-hw, top.y, top.z), base, base, base, base)
            gridOn(lines, V3(-hw, 0f, 0f), V3(1f, 0f, 0f), V3(0f, 0f, 1f), l.widthMm, l.floorMm, grid)
            gridOn(lines, V3(-hw, 0f, 0f), V3(1f, 0f, 0f), dir, l.widthMm, l.wallMm, grid)
        }
        // A soft contact shadow under the creature, smaller and darker the lower it bobs.
        val c = l.anchor + V3(0f, 0.3f, 0f)
        val bob = sin(t * 1.6f)
        val r = (20f + bob * 1.5f) * (1f - 0.82f * ink.duck)
        val dark = floatArrayOf(0f, 0f, 0f, 0.75f - bob * 0.08f); val clear = floatArrayOf(0f, 0f, 0f, 0f)
        val n = 28
        for (i in 0 until n) {
            val a0 = i * 2f * Math.PI.toFloat() / n; val a1 = (i + 1) * 2f * Math.PI.toFloat() / n
            shadow.tri(c, V3(c.x + r * cos(a0), c.y, c.z + r * sin(a0)), V3(c.x + r * cos(a1), c.y, c.z + r * sin(a1)), dark, clear, clear)
        }
    }

    private fun gridOn(b: Batch, origin: V3, u: V3, v: V3, lu: Float, lv: Float, col: FloatArray) {
        var s = 0f
        while (s <= lv + 0.01f) { b.line(origin + v * s, origin + v * s + u * lu, col); s += 10f }
        var k = lu / 2 % 10f
        while (k <= lu + 0.01f) { b.line(origin + u * k, origin + u * k + v * lv, col); k += 10f }
    }

    /**
     * Ink, the little octopus: it bobs on the floor, waves its arms and turns to the viewer, and its [ink] pose adds
     * the rest: leaning in toward a hovering hand, squinting at bright light, ducking as the fold closes, breathing,
     * and dancing to the squeeze-box.
     */
    private fun creature(vp: FloatArray, l: HoloLayout, t: Float) {
        GLES20.glUseProgram(lit)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(lit, "uVP"), 1, false, vp, 0)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(lit, "uEye"), l.eye.x, l.eye.y, l.eye.z)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(lit, "uLight"), 0.35f, 1f, 0.55f)
        val p = ink
        // Ducking shrinks Ink down onto its spot; it never vanishes completely, so you can tell where it hides.
        val k = 1f - 0.82f * p.duck
        val a = l.anchor
        fun at(v: V3) = V3(a.x + (v.x - a.x) * k, a.y + (v.y - a.y) * k, a.z + (v.z - a.z) * k)
        val sway = InkMind.idleSway(t) + p.dance * sin(t * 6.5f) * 0.6f
        val bob = 2f * sin(t * 1.6f) + p.dance * 3f * kotlin.math.abs(sin(t * 6.5f))
        val head = a + V3(p.lean * 8f + sway * 6f, 27f + bob - p.reach * 6f, p.reach * 10f)
        val turn = l.faceTurn + sway * 0.4f
        val body = floatArrayOf(0.62f + 0.2f * p.purr, 0.36f, 0.95f - 0.15f * p.purr)
        val handAt = V3(p.lean * 25f, a.y + 40f, a.z + 45f)
        for (k8 in 0 until 8) {
            val ang = (k8 + 0.5f) * Math.PI.toFloat() / 4 + turn
            // The two front arms reach out toward a hand that comes close.
            val front = k8 == 0 || k8 == 7
            for (i in 0 until 9) {
                val s = i / 8f
                val reachArm = if (front) p.reach * s * s else 0f
                val r = 7f + s * 17f + sin(t * 2.2f + s * 5f + k8) * 3f * s
                val y = head.y - 9f - s * (head.y - 9f - (l.floorY + 2.5f)) + sin(t * 2.6f + k8 + s * 4f) * 1.5f * s
                val base = V3(head.x + r * sin(ang), y, head.z + r * cos(ang))
                ball(at(base + (handAt - base) * (reachArm * 0.6f)), (4.2f * (1 - s) + 1.6f) * k, body)
            }
        }
        val breathe = 1f + (if (p.mood == InkMind.Mood.BREATHING || p.mood == InkMind.Mood.SOOTHING) 0.12f else 0.04f) * p.breath
        val h = at(head)
        sphereAt(HoloMath.mul(HoloMath.translate(h.x, h.y, h.z), HoloMath.mul(HoloMath.rotateY(turn), HoloMath.scale(13f * k * breathe, 15f * k * breathe, 13f * k * breathe))), body)
        val lookAt = if (p.reach > 0.2f) handAt else l.eye
        for (side in listOf(-1f, 1f)) {
            val e = h + rotY(V3(side * 5.5f, 2.5f, 10.5f), turn) * (k * breathe)
            // Squinting flattens the eyes to slits.
            val open = 1f - 0.85f * p.squint
            sphereAt(HoloMath.mul(HoloMath.translate(e.x, e.y, e.z), HoloMath.scale(4f * k, 4f * k * open, 4f * k)), floatArrayOf(0.97f, 0.97f, 1f))
            if (open > 0.35f) {
                val look = (lookAt - e).unit()
                ball(e + look * (2.6f * k), 2f * k * open, floatArrayOf(0.05f, 0.05f, 0.12f))
            }
        }
    }

    /**
     * Specks of light drifting in the air above the floor (an idea from Tinyfolk): small things at many depths make
     * the space between the glass and your eye read as real.
     */
    private fun motes(l: HoloLayout, t: Float) {
        val hw = l.widthMm / 2
        val depth = if (l.flat) l.wallMm + l.floorMm else l.floorMm
        val z0 = if (l.flat) -l.wallMm else 0f
        for (i in 0 until MOTES) {
            val fx = frac(i * 0.618034f); val fz = frac(i * 0.414214f + 0.3f); val fy = frac(i * 0.732051f + 0.1f)
            val x = -hw * 0.85f + fx * l.widthMm * 0.85f + sin(t * 0.3f + i) * 3f
            val y = l.floorY + 6f + frac(fy + t * 0.02f * (1 + i % 3)) * 55f
            val z = z0 + 4f + fz * (depth - 8f) + cos(t * 0.25f + i * 1.7f) * 3f
            val glow = 0.55f + 0.45f * sin(t * 1.3f + i * 2.1f)
            ball(V3(x, y, z), 0.7f, floatArrayOf(0.4f * glow, 0.9f * glow, glow))
        }
    }

    private fun frac(v: Float) = v - kotlin.math.floor(v)

    private fun rotY(p: V3, a: Float) = V3(p.x * cos(a) + p.z * sin(a), p.y, -p.x * sin(a) + p.z * cos(a))

    private fun ball(c: V3, r: Float, col: FloatArray) = sphereAt(HoloMath.mul(HoloMath.translate(c.x, c.y, c.z), HoloMath.scale(r, r, r)), col)

    private fun sphereAt(model: FloatArray, col: FloatArray) {
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(lit, "uModel"), 1, false, model, 0)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(lit, "uColor"), col[0], col[1], col[2])
        val p = GLES20.glGetAttribLocation(lit, "aPos")
        sphere.position(0)
        GLES20.glVertexAttribPointer(p, 3, GLES20.GL_FLOAT, false, 12, sphere)
        GLES20.glEnableVertexAttribArray(p)
        sphereIdx.position(0)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, sphereCount, GLES20.GL_UNSIGNED_SHORT, sphereIdx)
    }

    private fun drawBatch(b: Batch, mode: Int) {
        if (b.count == 0) return
        val buf = b.buffer()
        val p = GLES20.glGetAttribLocation(flat, "aPos"); val c = GLES20.glGetAttribLocation(flat, "aColor")
        buf.position(0); GLES20.glVertexAttribPointer(p, 3, GLES20.GL_FLOAT, false, 28, buf); GLES20.glEnableVertexAttribArray(p)
        buf.position(3); GLES20.glVertexAttribPointer(c, 4, GLES20.GL_FLOAT, false, 28, buf); GLES20.glEnableVertexAttribArray(c)
        GLES20.glDrawArrays(mode, 0, b.count)
    }

    /** Vertices (position and colour) built on the CPU each frame. */
    private class Batch {
        private var data = FloatArray(4096)
        private var size = 0
        private var buf: FloatBuffer? = null
        val count get() = size / 7
        fun clear() { size = 0 }
        fun v(p: V3, c: FloatArray) {
            if (size + 7 > data.size) data = data.copyOf(data.size * 2)
            data[size++] = p.x; data[size++] = p.y; data[size++] = p.z
            data[size++] = c[0]; data[size++] = c[1]; data[size++] = c[2]; data[size++] = c[3]
        }
        fun tri(a: V3, b: V3, c: V3, ca: FloatArray, cb: FloatArray, cc: FloatArray) { v(a, ca); v(b, cb); v(c, cc) }
        fun quad(a: V3, b: V3, c: V3, d: V3, ca: FloatArray, cb: FloatArray, cc: FloatArray, cd: FloatArray) { tri(a, b, c, ca, cb, cc); tri(a, c, d, ca, cc, cd) }
        fun line(a: V3, b: V3, c: FloatArray) { v(a, c); v(b, c) }
        fun buffer(): FloatBuffer {
            val b = buf?.takeIf { it.capacity() >= size } ?: floats(FloatArray(data.size)).also { buf = it }
            b.position(0); b.put(data, 0, size); b.position(0)
            return b
        }
    }

    companion object {
        const val MOTES = 24
        private const val LIT_VS = """
            uniform mat4 uVP; uniform mat4 uModel;
            attribute vec3 aPos;
            varying vec3 vN; varying vec3 vW;
            void main() {
                vec4 w = uModel * vec4(aPos, 1.0);
                vW = w.xyz;
                vN = normalize(mat3(uModel) * aPos);
                gl_Position = uVP * w;
            }"""
        private const val LIT_FS = """
            precision mediump float;
            uniform vec3 uColor; uniform vec3 uEye; uniform vec3 uLight;
            varying vec3 vN; varying vec3 vW;
            void main() {
                vec3 n = normalize(vN);
                vec3 v = normalize(uEye - vW);
                vec3 l = normalize(uLight);
                float diff = max(dot(n, l), 0.0);
                float rim = pow(1.0 - max(dot(n, v), 0.0), 2.5);
                float spec = pow(max(dot(reflect(-l, n), v), 0.0), 24.0);
                vec3 c = uColor * (0.22 + 0.78 * diff) + rim * vec3(0.35, 0.9, 1.0) * 0.85 + spec * 0.45;
                gl_FragColor = vec4(c, 1.0);
            }"""
        private const val FLAT_VS = """
            uniform mat4 uVP;
            attribute vec3 aPos; attribute vec4 aColor;
            varying vec4 vC;
            void main() { vC = aColor; gl_Position = uVP * vec4(aPos, 1.0); }"""
        private const val FLAT_FS = """
            precision mediump float;
            varying vec4 vC;
            void main() { gl_FragColor = vC; }"""

        private fun shader(type: Int, src: String): Int {
            val s = GLES20.glCreateShader(type)
            GLES20.glShaderSource(s, src); GLES20.glCompileShader(s)
            return s
        }

        private fun program(vs: String, fs: String): Int {
            val p = GLES20.glCreateProgram()
            GLES20.glAttachShader(p, shader(GLES20.GL_VERTEX_SHADER, vs))
            GLES20.glAttachShader(p, shader(GLES20.GL_FRAGMENT_SHADER, fs))
            GLES20.glLinkProgram(p)
            return p
        }

        /** A unit sphere: positions (which are also the normals) and triangle indices. */
        fun sphereMesh(slices: Int, stacks: Int): Pair<FloatArray, ShortArray> {
            val v = ArrayList<Float>()
            for (i in 0..stacks) {
                val phi = Math.PI * i / stacks
                for (j in 0..slices) {
                    val th = 2 * Math.PI * j / slices
                    v += (sin(phi) * cos(th)).toFloat(); v += cos(phi).toFloat(); v += (sin(phi) * sin(th)).toFloat()
                }
            }
            val idx = ArrayList<Short>()
            for (i in 0 until stacks) for (j in 0 until slices) {
                val a = i * (slices + 1) + j; val b = a + slices + 1
                idx += a.toShort(); idx += b.toShort(); idx += (a + 1).toShort()
                idx += (a + 1).toShort(); idx += b.toShort(); idx += (b + 1).toShort()
            }
            return v.toFloatArray() to idx.toShortArray()
        }

        private fun floats(a: FloatArray): FloatBuffer = ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }
        private fun shorts(a: ShortArray): ShortBuffer = ByteBuffer.allocateDirect(a.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer().apply { put(a); position(0) }
    }
}
