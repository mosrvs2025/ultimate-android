package app.ultimate.hidden

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix as Turn
import android.graphics.Paint
import android.graphics.Typeface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.SystemClock
import app.ultimate.room.Yuv
import com.google.ar.core.Anchor
import com.google.ar.core.AugmentedImage
import com.google.ar.core.AugmentedImageDatabase
import com.google.ar.core.CameraConfigFilter
import com.google.ar.core.Config
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.ImageInsufficientQualityException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentLinkedQueue
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** What the camera screen shows. [spot] is the picture taken of the wall; [set] means the phone recognised it by itself, so the art has its place. */
data class HiddenView(val tracking: Boolean = false, val spot: Bitmap? = null, val set: Boolean = false, val wide: Float = 0f, val lines: Int = 0, val words: Int = 0, val problem: String? = null, val shown: Boolean = false)

/**
 * The camera with paint in it. The place of everything is the photographed spot, which ARCore finds again on the phone, without the internet.
 * Everything touching the session or GL runs on the GL thread; the screen puts its wishes in [todo].
 */
class HiddenAr(private val context: Context, private val session: Session, piece: Piece?, spot: Bitmap?) : GLSurfaceView.Renderer {
    val state = MutableStateFlow(HiddenView(spot = spot))
    private val todo = ConcurrentLinkedQueue<(Frame) -> Unit>()
    private val config = Config(session)
    private val finding = piece != null

    @Volatile var color = 0xFF39F3FF.toInt(); @Volatile var width = 0.018f; @Volatile var wall = true
    /** Where the finger is on the screen, 0..1, or null when it is up. */
    @Volatile var finger: Pair<Float, Float>? = null

    private class Drawn(val stroke: Stroke?, val words: Words?, var ribbon: FloatBuffer? = null, var tex: Int = 0, var ratio: Float = 1f)
    private val art = ArrayList<Drawn>()
    private var live: MutableList<Float>? = null
    private var anchor: Anchor? = null; private var image: AugmentedImage? = null; private var steady = 0L
    private var shownAt = 0L; private var start = SystemClock.elapsedRealtime()
    private var w = 1; private var h = 1; private var first = true
    private var tex = 0; private var bg = 0; private var line = 0; private var text = 0; private var spark = 0
    private val quad = buf(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)); private val uv = buf(FloatArray(8))
    private val sparks = buf(FloatArray(SPARKS * 4).also { a -> val r = java.util.Random(7); for (i in 0 until SPARKS) { val t = r.nextFloat() * 6.283f; val v = 0.25f + r.nextFloat(); a[i * 4] = cos(t) * v; a[i * 4 + 1] = 0.15f + r.nextFloat() * 0.8f; a[i * 4 + 2] = sin(t) * v; a[i * 4 + 3] = r.nextFloat() } })

    init {
        // A bigger still picture than ARCore's usual one, so that a spot has enough detail. Has to be chosen before the camera starts.
        runCatching { session.getSupportedCameraConfigs(CameraConfigFilter(session)).filter { it.imageSize.width in 1000..2000 }.minByOrNull { it.imageSize.width }?.let { session.cameraConfig = it } }
        config.focusMode = Config.FocusMode.AUTO; config.updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE; config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
        if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) config.depthMode = Config.DepthMode.AUTOMATIC
        if (piece != null && spot != null) { piece.strokes.forEach { art += Drawn(it, null) }; piece.words.forEach { art += Drawn(null, it) }
            state.update { it.copy(lines = piece.strokes.size, words = piece.words.size) }; know(spot, piece.spotWidth) }
        session.configure(config)
    }

    /** Teaches ARCore the picture. False when it has too little in it to be told apart from other walls. */
    private fun know(b: Bitmap, wide: Float?): Boolean = try {
        val db = AugmentedImageDatabase(session); if (wide != null) db.addImage("spot", b, wide) else db.addImage("spot", b); config.augmentedImageDatabase = db; true
    } catch (_: ImageInsufficientQualityException) { state.update { it.copy(problem = "Not enough to recognise here. Try a sign, a poster, bricks or a mural.") }; false }

    /** Takes the framed part of the picture ([part] of the screen's width) as the spot. */
    fun take(part: Float, tall: Float) { todo += { f -> runCatching {
        val hit = f.hitTest(w / 2f, h / 2f).firstOrNull()?.distance
        val b = f.acquireCameraImage().use { img ->
            val l = (1 - part) / 2; val t = (1 - tall) / 2; val o = FloatArray(6)
            f.transformCoordinates2d(Coordinates2d.VIEW_NORMALIZED, floatArrayOf(l, t, 1 - l, t, 1 - l, 1 - t), Coordinates2d.IMAGE_PIXELS, o)
            val x0 = minOf(o[0], o[2], o[4]).toInt().coerceIn(0, img.width - 2); val x1 = maxOf(o[0], o[2], o[4]).toInt().coerceIn(x0 + 1, img.width)
            val y0 = minOf(o[1], o[3], o[5]).toInt().coerceIn(0, img.height - 2); val y1 = maxOf(o[1], o[3], o[5]).toInt().coerceIn(y0 + 1, img.height)
            val turn = Turn().apply { postRotate(-(Math.toDegrees(atan2(o[3] - o[1], o[2] - o[0]).toDouble()) / 90).roundToInt() * 90f) }
            val across = sqrt((o[2] - o[0]) * (o[2] - o[0]) + (o[3] - o[1]) * (o[3] - o[1])) / f.camera.imageIntrinsics.focalLength[0]
            Bitmap.createBitmap(Bitmap.createBitmap(Yuv.toArgb(img), img.width, img.height, Bitmap.Config.ARGB_8888), x0, y0, x1 - x0, y1 - y0, turn, true) to across
        }
        forget()
        if (know(b.first, hit?.let { it * b.second }?.takeIf { it in 0.05f..10f })) { session.configure(config); state.update { it.copy(spot = b.first, problem = null) } }
    }.onFailure { state.update { v -> v.copy(problem = "That picture didn't work. Hold still and try again.") } } } }
    fun retake() { todo += { forget(); config.augmentedImageDatabase = AugmentedImageDatabase(session); session.configure(config); state.update { it.copy(spot = null, set = false, problem = null) } } }
    private fun forget() { anchor?.detach(); anchor = null; image = null; steady = 0 }

    fun write(t: String) { todo += { val at = wallAt(it, 0.5f, 0.5f); if (at == null) state.update { v -> v.copy(problem = "Point at the wall first") } else { art += Drawn(null, Words(t.take(80), color, at[0], at[2], 0.14f)); count() } } }
    fun undo() { todo += { art.removeLastOrNull(); count() } }
    fun said() = state.update { it.copy(problem = null) }
    fun again() { todo += { shownAt = SystemClock.elapsedRealtime() } }
    /** Finding: shows the art in front of you although the spot wasn't recognised (a repainted wall, too dark). The screen says that it isn't in its place. */
    fun showAnyway() { todo += { f -> if (anchor == null && f.camera.trackingState == TrackingState.TRACKING) { val c = f.camera.displayOrientedPose
        val ahead = c.transformPoint(floatArrayOf(0f, 0f, -1.6f)); val yaw = atan2(c.zAxis[0], c.zAxis[2])
        // Upright in front of you: y towards you, z down.
        val face = com.google.ar.core.Pose.makeRotation(0f, sin(yaw / 2), 0f, cos(yaw / 2)).compose(com.google.ar.core.Pose.makeRotation(sin(0.7853982f), 0f, 0f, cos(0.7853982f)))
        anchor = session.createAnchor(com.google.ar.core.Pose.makeTranslation(ahead).compose(face)); shownAt = SystemClock.elapsedRealtime(); state.update { it.copy(shown = true) } } } }
    /** What was made, handed back on the GL thread so that nothing is half drawn. */
    fun done(then: (List<Stroke>, List<Words>) -> Unit) { todo += { end(); then(art.mapNotNull { it.stroke }, art.mapNotNull { it.words }) } }
    private fun count() = state.update { it.copy(lines = art.count { a -> a.stroke != null }, words = art.count { a -> a.words != null }) }

    override fun onSurfaceCreated(gl: GL10?, c: EGLConfig?) {
        val t = IntArray(1); GLES20.glGenTextures(1, t, 0); tex = t[0]; GLES20.glBindTexture(OES, tex)
        for (k in intArrayOf(GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_TEXTURE_MAG_FILTER)) GLES20.glTexParameteri(OES, k, GLES20.GL_LINEAR)
        for (k in intArrayOf(GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_TEXTURE_WRAP_T)) GLES20.glTexParameteri(OES, k, GLES20.GL_CLAMP_TO_EDGE)
        session.setCameraTextureName(tex); art.forEach { it.tex = 0 }; first = true
        bg = program("attribute vec4 a_P; attribute vec2 a_T; varying vec2 v; void main(){ gl_Position = a_P; v = a_T; }",
            "#extension GL_OES_EGL_image_external : require\nprecision mediump float; uniform samplerExternalOES s; varying vec2 v; void main(){ gl_FragColor = texture2D(s, v); }")
        line = program("uniform mat4 u_M; uniform vec3 u_E; uniform float u_W; attribute vec3 a_P; attribute vec3 a_D; attribute vec2 a_S; varying vec2 v; void main(){ vec3 s = cross(a_D, u_E - a_P); float l = length(s); s = l > 1e-7 ? s / l : vec3(0.0); gl_Position = u_M * vec4(a_P + s * a_S.x * u_W, 1.0); v = a_S; }",
            "precision highp float; uniform vec3 u_C; uniform float u_R; uniform float u_T; varying vec2 v; void main(){ if (v.y > u_R) discard; float d = abs(v.x); float core = 1.0 - smoothstep(0.18, 0.34, d); float glow = pow(max(0.0, 1.0 - d), 2.5) * (0.5 + 0.12 * sin(v.y * 70.0 - u_T * 3.0)); float tip = u_R < 1.0 ? smoothstep(u_R - 0.03, u_R, v.y) : 0.0; float hot = 1.0 - smoothstep(0.0, 0.16, d); vec3 c = mix(u_C, vec3(1.0), clamp(hot * 0.75 + tip, 0.0, 1.0)); float a = clamp(core + glow * (1.0 - core), 0.0, 1.0); gl_FragColor = vec4(c * a + u_C * glow * 0.35, a * 0.95); }")
        text = program("uniform mat4 u_M; attribute vec3 a_P; attribute vec2 a_T; varying vec2 v; void main(){ gl_Position = u_M * vec4(a_P, 1.0); v = a_T; }",
            "precision mediump float; uniform sampler2D s; uniform float u_A; varying vec2 v; void main(){ gl_FragColor = texture2D(s, v) * u_A; }")
        spark = program("uniform mat4 u_M; uniform float u_T; attribute vec4 a_P; varying float v; void main(){ float t = u_T * (0.6 + a_P.w * 0.6); vec3 p = a_P.xyz * (1.0 - exp(-2.2 * t)) * 0.9; p.z += 0.35 * t * t; gl_Position = u_M * vec4(p, 1.0); v = max(0.0, 1.0 - t / 1.5); gl_PointSize = clamp(26.0 * v / max(gl_Position.w, 0.2), 1.0, 60.0); }",
            "precision mediump float; varying float v; void main(){ float d = length(gl_PointCoord - 0.5) * 2.0; float a = max(0.0, 1.0 - d); a *= a * v; gl_FragColor = vec4(mix(vec3(0.4, 0.9, 1.0), vec3(1.0, 0.85, 1.0), v) * a, a * 0.6); }")
    }

    @Suppress("DEPRECATION")
    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) { w = width; h = height; GLES20.glViewport(0, 0, w, h)
        session.setDisplayGeometry((context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay.rotation, w, h) }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val f = runCatching { session.update() }.getOrNull() ?: return
        if (f.hasDisplayGeometryChanged() || first) { first = false; quad.position(0); uv.position(0); f.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, quad, Coordinates2d.TEXTURE_NORMALIZED, uv) }
        while (true) { val t = todo.poll() ?: break; runCatching { t(f) } }
        camera()
        val on = f.camera.trackingState == TrackingState.TRACKING; if (on != state.value.tracking) state.update { it.copy(tracking = on) }
        if (!on) { end(); return }
        place(f); paint(f)
        val a = anchor?.takeIf { it.trackingState == TrackingState.TRACKING } ?: return
        val view = FloatArray(16); val proj = FloatArray(16); val model = FloatArray(16); val vp = FloatArray(16); val m = FloatArray(16)
        f.camera.getViewMatrix(view, 0); f.camera.getProjectionMatrix(proj, 0, 0.05f, 40f); a.pose.toMatrix(model, 0)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0); Matrix.multiplyMM(m, 0, vp, 0, model, 0)
        val eye = a.pose.inverse().transformPoint(f.camera.pose.translation)
        val now = SystemClock.elapsedRealtime(); val since = if (shownAt == 0L) 99f else (now - shownAt) / 1000f
        val far = if (finding) ((since - 0.5f) / (1.2f + art.size * 0.12f).coerceAtMost(6f)).coerceIn(0f, 1f) else 1f
        GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA); GLES20.glDepthMask(false)
        lines(m, eye, far, (now - start) / 1000f); art.forEach { d -> d.words?.let { words(d, it, m, if (finding) ((far - 0.6f) / 0.4f).coerceIn(0f, 1f) else 1f) } }
        if (since < 2.6f) burst(m, since)
        GLES20.glDisable(GLES20.GL_BLEND); GLES20.glDepthMask(true)
    }

    /** Follows the photographed spot. It counts once ARCore has seen it for a moment, and is put right again when it is seen better later. */
    private fun place(f: Frame) {
        f.getUpdatedTrackables(AugmentedImage::class.java).firstOrNull { it.trackingState == TrackingState.TRACKING }?.let { image = it }
        val i = image?.takeIf { it.trackingState == TrackingState.TRACKING && it.trackingMethod == AugmentedImage.TrackingMethod.FULL_TRACKING } ?: run { steady = 0; return }
        val now = SystemClock.elapsedRealtime(); if (steady == 0L) steady = now
        if (now - steady < 700 || live != null) return
        val old = anchor; val p = i.centerPose
        if (old != null && state.value.set) { val d = old.pose.translation.zip(p.translation) { x, y -> (x - y) * (x - y) }.sum(); val r = old.pose.rotationQuaternion.zip(p.rotationQuaternion) { x, y -> x * y }.sum()
            if (sqrt(d) < 0.03f && abs(r) > 0.9994f) return }
        anchor = i.createAnchor(p); old?.detach()
        if (!state.value.set) { shownAt = now; state.update { it.copy(set = true, shown = true, wide = i.extentX) } }
    }

    private fun sight(f: Frame, x: Float, y: Float): Pair<FloatArray, FloatArray>? {
        val a = anchor ?: return null; val v = FloatArray(16); val p = FloatArray(16); val m = FloatArray(16); val inv = FloatArray(16)
        f.camera.getViewMatrix(v, 0); f.camera.getProjectionMatrix(p, 0, 0.05f, 40f); Matrix.multiplyMM(m, 0, p, 0, v, 0); if (!Matrix.invertM(inv, 0, m, 0)) return null
        val o = FloatArray(4); Matrix.multiplyMV(o, 0, inv, 0, floatArrayOf(x * 2 - 1, 1 - y * 2, 1f, 1f), 0); val eye = f.camera.pose.translation
        val d = FloatArray(3) { o[it] / o[3] - eye[it] }; val n = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]); val back = a.pose.inverse()
        return back.transformPoint(eye) to back.rotateVector(FloatArray(3) { d[it] / n })
    }
    private fun wallAt(f: Frame, x: Float, y: Float) = sight(f, x, y)?.let { (e, l) -> HiddenMath.onWall(e, l) }

    private fun paint(f: Frame) {
        val at = finger; if (at == null || finding || !state.value.set || art.size >= HiddenFile.MOST_STROKES) { end(); return }
        val (e, l) = sight(f, at.first, at.second) ?: return
        HiddenMath.add(live ?: ArrayList<Float>().also { live = it }, (if (wall) HiddenMath.onWall(e, l) else HiddenMath.ahead(e, l, 0.6f)) ?: return)
    }
    private fun end() { val l = live ?: return; live = null; if (l.size >= 6) { art += Drawn(Stroke(color, width, l.toFloatArray()), null); count() } }

    private fun lines(m: FloatArray, eye: FloatArray, upTo: Float, t: Float) {
        GLES20.glUseProgram(line); GLES20.glUniformMatrix4fv(at(line, "u_M"), 1, false, m, 0); GLES20.glUniform3fv(at(line, "u_E"), 1, eye, 0); GLES20.glUniform1f(at(line, "u_R"), if (upTo >= 1f) 2f else upTo); GLES20.glUniform1f(at(line, "u_T"), t)
        val all = art.filter { it.stroke != null }; val n = all.size
        all.forEachIndexed { i, d -> draw(d.ribbon ?: buf(HiddenMath.ribbon(d.stroke!!, i / n.toFloat(), (i + 1) / n.toFloat())).also { d.ribbon = it }, d.stroke!!.color, d.stroke.width) }
        live?.takeIf { it.size >= 6 }?.let { draw(buf(HiddenMath.ribbon(Stroke(color, width, it.toFloatArray()), 0f, 1f)), color, width) }
    }
    private fun draw(b: FloatBuffer, c: Int, wide: Float) {
        GLES20.glUniform3f(at(line, "u_C"), (c shr 16 and 255) / 255f, (c shr 8 and 255) / 255f, (c and 255) / 255f); GLES20.glUniform1f(at(line, "u_W"), wide * 2f)
        val p = GLES20.glGetAttribLocation(line, "a_P"); val d = GLES20.glGetAttribLocation(line, "a_D"); val s = GLES20.glGetAttribLocation(line, "a_S")
        b.position(0); GLES20.glVertexAttribPointer(p, 3, GLES20.GL_FLOAT, false, 32, b); b.position(3); GLES20.glVertexAttribPointer(d, 3, GLES20.GL_FLOAT, false, 32, b); b.position(6); GLES20.glVertexAttribPointer(s, 2, GLES20.GL_FLOAT, false, 32, b)
        on(p, d, s) { GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, b.capacity() / 8) }
    }
    private fun words(d: Drawn, x: Words, m: FloatArray, alpha: Float) {
        if (d.tex == 0) { val b = lettering(x.text, x.color); d.ratio = b.width / b.height.toFloat(); val t = IntArray(1); GLES20.glGenTextures(1, t, 0); d.tex = t[0]; GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, d.tex)
            for (k in intArrayOf(GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_TEXTURE_MAG_FILTER)) GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, k, GLES20.GL_LINEAR)
            for (k in intArrayOf(GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_TEXTURE_WRAP_T)) GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, k, GLES20.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0); b.recycle() }
        val hh = x.tall / 2; val ww = hh * d.ratio; val y = 0.012f
        val b = buf(floatArrayOf(x.x - ww, y, x.z - hh, 0f, 0f, x.x + ww, y, x.z - hh, 1f, 0f, x.x - ww, y, x.z + hh, 0f, 1f, x.x + ww, y, x.z + hh, 1f, 1f))
        GLES20.glUseProgram(text); GLES20.glUniformMatrix4fv(at(text, "u_M"), 1, false, m, 0); GLES20.glUniform1f(at(text, "u_A"), alpha)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, d.tex)
        val p = GLES20.glGetAttribLocation(text, "a_P"); val t = GLES20.glGetAttribLocation(text, "a_T")
        b.position(0); GLES20.glVertexAttribPointer(p, 3, GLES20.GL_FLOAT, false, 20, b); b.position(3); GLES20.glVertexAttribPointer(t, 2, GLES20.GL_FLOAT, false, 20, b)
        on(p, t) { GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4) }
    }
    private fun burst(m: FloatArray, t: Float) { GLES20.glUseProgram(spark); GLES20.glUniformMatrix4fv(at(spark, "u_M"), 1, false, m, 0); GLES20.glUniform1f(at(spark, "u_T"), t)
        val p = GLES20.glGetAttribLocation(spark, "a_P"); sparks.position(0); GLES20.glVertexAttribPointer(p, 4, GLES20.GL_FLOAT, false, 0, sparks); on(p) { GLES20.glDrawArrays(GLES20.GL_POINTS, 0, SPARKS) } }
    private fun camera() {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST); GLES20.glDepthMask(false); GLES20.glUseProgram(bg); GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(OES, tex)
        val p = GLES20.glGetAttribLocation(bg, "a_P"); val t = GLES20.glGetAttribLocation(bg, "a_T"); quad.position(0); uv.position(0)
        GLES20.glVertexAttribPointer(p, 2, GLES20.GL_FLOAT, false, 0, quad); GLES20.glVertexAttribPointer(t, 2, GLES20.GL_FLOAT, false, 0, uv)
        on(p, t) { GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4) }; GLES20.glDepthMask(true)
    }
    private inline fun on(vararg a: Int, draw: () -> Unit) { a.forEach(GLES20::glEnableVertexAttribArray); draw(); a.forEach(GLES20::glDisableVertexAttribArray) }
    private fun at(p: Int, n: String) = GLES20.glGetUniformLocation(p, n)
    private fun program(vs: String, fs: String): Int { fun sh(k: Int, s: String) = GLES20.glCreateShader(k).also { GLES20.glShaderSource(it, s); GLES20.glCompileShader(it) }
        return GLES20.glCreateProgram().also { GLES20.glAttachShader(it, sh(GLES20.GL_VERTEX_SHADER, vs)); GLES20.glAttachShader(it, sh(GLES20.GL_FRAGMENT_SHADER, fs)); GLES20.glLinkProgram(it) } }

    companion object {
        private const val OES = GLES11Ext.GL_TEXTURE_EXTERNAL_OES; private const val SPARKS = 160
        private fun buf(a: FloatArray): FloatBuffer = ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }
        /** Words as neon: the colour glowing round a white middle. */
        fun lettering(t: String, c: Int): Bitmap {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 120f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
            while (p.measureText(t) > 1900f) p.textSize *= 0.9f
            val b = Bitmap.createBitmap((p.measureText(t) + 80).toInt(), (p.textSize * 1.7f).toInt(), Bitmap.Config.ARGB_8888); val k = Canvas(b); val y = p.textSize * 1.2f
            p.color = c; p.setShadowLayer(28f, 0f, 0f, c); k.drawText(t, 40f, y, p); p.setShadowLayer(14f, 0f, 0f, c); k.drawText(t, 40f, y, p); p.clearShadowLayer(); p.color = 0xE6FFFFFF.toInt(); k.drawText(t, 40f, y, p)
            return b
        }
    }
}
