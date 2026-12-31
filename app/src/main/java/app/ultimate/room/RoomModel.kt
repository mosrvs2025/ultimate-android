package app.ultimate.room

import android.content.Context
import android.graphics.Paint
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.ultimate.core.motionOn
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sqrt

/** The mesh in the graphics chip. Every call on the drawing thread. */
class ModelPainter {
    private val ids = IntArray(2); private var prog = 0; private var count = 0
    fun made() { ids.fill(0); count = 0
        prog = link("uniform mat4 u_V; uniform mat4 u_P; attribute vec3 a_P; attribute vec3 a_N; attribute vec3 a_C; varying vec3 c; varying vec3 w; void main(){ vec4 e = u_V * vec4(a_P, 1.0); gl_Position = u_P * e; vec3 n = mat3(u_V[0].xyz, u_V[1].xyz, u_V[2].xyz) * a_N; c = a_C * (0.8 + 0.2 * abs(dot(normalize(n), normalize(e.xyz)))); w = a_P; }",
            "precision highp float; uniform vec3 u_O; uniform float u_R; uniform float u_G; varying vec3 c; varying vec3 w; void main(){ float d = u_R - distance(w, u_O); if (d < 0.0) discard; gl_FragColor = vec4(min(c * u_G, 1.0) + vec3(0.25, 0.85, 0.75) * smoothstep(0.35, 0.0, d), 1.0); }") }
    fun load(m: Mesh) { if (ids[0] == 0) GLES20.glGenBuffers(2, ids, 0); val (v, i) = pack(m); put(v, i, m.tris.size) }
    fun put(v: ByteBuffer, i: ByteBuffer, n: Int) { if (ids[0] == 0) GLES20.glGenBuffers(2, ids, 0); GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, ids[0]); GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, v.capacity(), v, GLES20.GL_DYNAMIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, ids[1]); GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, i.capacity(), i, GLES20.GL_DYNAMIC_DRAW); free(); count = n }
    /** Draws the room in its colours. [reveal]: how far out from [from] it has appeared, in metres. */
    fun draw(view: FloatArray, lens: FloatArray, gain: Float, from: P3 = P3(0f, 0f, 0f), reveal: Float = 1e6f) { if (count == 0) return; GLES20.glUseProgram(prog); GLES20.glEnable(GLES20.GL_DEPTH_TEST); GLES20.glDepthMask(true); GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glUniformMatrix4fv(at("u_V"), 1, false, view, 0); GLES20.glUniformMatrix4fv(at("u_P"), 1, false, lens, 0); GLES20.glUniform3f(at("u_O"), from.x, from.y, from.z); GLES20.glUniform1f(at("u_R"), reveal); GLES20.glUniform1f(at("u_G"), gain); triangles(prog) }
    private fun at(n: String) = GLES20.glGetUniformLocation(prog, n)
    /** Only the triangles, with whatever program is in use. The side away from you is left out, so a room opens like a doll's house. */
    fun triangles(p: Int) { if (count == 0) return; GLES20.glEnable(GLES20.GL_CULL_FACE); GLES20.glCullFace(GLES20.GL_BACK); GLES20.glFrontFace(GLES20.GL_CCW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, ids[0]); GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, ids[1]); val used = ArrayList<Int>()
        fun part(n: String, type: Int, norm: Boolean, off: Int) { val a = GLES20.glGetAttribLocation(p, n); if (a >= 0) { GLES20.glEnableVertexAttribArray(a); GLES20.glVertexAttribPointer(a, 3, type, norm, STRIDE, off); used += a } }
        part("a_P", GLES20.GL_FLOAT, false, 0); part("a_N", GLES20.GL_BYTE, true, 12); part("a_C", GLES20.GL_UNSIGNED_BYTE, true, 16)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, count, GLES20.GL_UNSIGNED_INT, 0); used.forEach(GLES20::glDisableVertexAttribArray); free(); GLES20.glDisable(GLES20.GL_CULL_FACE) }
    private fun free() { GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0); GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0) }
    companion object { const val STRIDE = 20
        fun link(vs: String, fs: String): Int { fun sh(type: Int, src: String) = GLES20.glCreateShader(type).also { GLES20.glShaderSource(it, src); GLES20.glCompileShader(it) }
            return GLES20.glCreateProgram().also { GLES20.glAttachShader(it, sh(GLES20.GL_VERTEX_SHADER, vs)); GLES20.glAttachShader(it, sh(GLES20.GL_FRAGMENT_SHADER, fs)); GLES20.glLinkProgram(it) } }
        /** Corners (place, facing, colour) and triangles as the graphics chip takes them. */
        fun pack(m: Mesh): Pair<ByteBuffer, ByteBuffer> { val v = ByteBuffer.allocateDirect(m.corners * STRIDE).order(ByteOrder.nativeOrder())
            for (i in 0 until m.corners) { for (k in 0..2) v.putFloat(m.xyz[i * 3 + k]); for (k in 0..2) v.put((m.normal[i * 3 + k] * 127).toInt().coerceIn(-127, 127).toByte()); v.put(0); val c = m.rgb[i]; v.put((c shr 16).toByte()); v.put((c shr 8).toByte()); v.put(c.toByte()); v.put(-1) }
            val t = ByteBuffer.allocateDirect(m.tris.size * 4).order(ByteOrder.nativeOrder()); t.asIntBuffer().put(m.tris); v.position(0); return v to t } }
}

private class ModelScene(val shape: ModelShape) : GLSurfaceView.Renderer { @Volatile var view = FloatArray(16); @Volatile var lens = FloatArray(16); @Volatile var reveal = 1e6f; private val paint = ModelPainter()
    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) { GLES20.glClearColor(0.024f, 0.035f, 0.07f, 1f); paint.made(); paint.load(shape.mesh) }
    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) = GLES20.glViewport(0, 0, width, height)
    override fun onDrawFrame(gl: GL10?) { GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT); if (view[15] != 0f) paint.draw(view, lens, shape.gain, shape.centre, reveal) } }

/**
 * A saved room in its real colours. From outside: drag to turn, pinch to zoom. [inside]: you stand in it, turn with the phone or a finger, and
 * walk to where you tap. Tapping a thing calls [onThing].
 */
@Composable
fun RoomModel(shape: ModelShape, room: SavedRoom, things: List<RoomObject>, eye: RoomEye, inside: Boolean, focus: String?, modifier: Modifier = Modifier, onThing: (RoomObject) -> Unit = {}) {
    val context = LocalContext.current; val owner = LocalLifecycleOwner.current; val scope = rememberCoroutineScope(); val moves = motionOn(); val scene = remember(shape) { ModelScene(shape) }
    var gl by remember(shape) { mutableStateOf<GLSurfaceView?>(null) }; var size by remember { mutableStateOf(IntSize.Zero) }
    val floorY = room.stats.floorY ?: shape.lo.y; var at by remember(shape) { mutableStateOf(P3(shape.centre.x, floorY + 1.55f, shape.centre.z)) }; var yaw by remember { mutableFloatStateOf(0f) }; var pitch by remember { mutableFloatStateOf(-8f) }
    val appear = remember(shape) { Animatable(if (moves) 0f else 1f) }; LaunchedEffect(shape) { appear.animateTo(1f, tween(1_800, easing = FastOutSlowInEasing)) }
    val reach = sqrt((shape.hi.x - shape.lo.x).let { it * it } + (shape.hi.y - shape.lo.y).let { it * it } + (shape.hi.z - shape.lo.z).let { it * it }) + 0.5f
    val target = room.objects.firstOrNull { focus != null && it.id == focus }; val lens = remember(size) { ModelView.lens(size.width.coerceAtLeast(1), size.height.coerceAtLeast(1)) }
    LaunchedEffect(inside) { if (inside) yaw = eye.yaw }
    LaunchedEffect(target?.id, inside) { if (target != null) { eye.touched = false; if (inside) { yaw = Math.toDegrees(atan2((at.x - target.at.x).toDouble(), (at.z - target.at.z).toDouble())).toFloat(); pitch = Math.toDegrees(atan2((target.at.y - at.y).toDouble(), sqrt((at.x - target.at.x) * (at.x - target.at.x) + (at.z - target.at.z) * (at.z - target.at.z)).toDouble().coerceAtLeast(0.1))).toFloat() } } }
    LaunchedEffect(size != IntSize.Zero) { if (eye.zoom == 0f && size != IntSize.Zero) eye.zoom = minOf(size.width, size.height) / ((shape.hi.x - shape.lo.x).coerceAtLeast(shape.hi.z - shape.lo.z).coerceAtLeast(1f) * 1.25f) }
    val pivot = if (target != null && !eye.touched) target.at else shape.centre
    val view = if (inside) ModelView.stand(at, yaw, pitch) else ModelView.orbit(pivot, eye.yaw, eye.pitch, (size.height / 2f * lens[5] / eye.zoom.coerceAtLeast(20f)).coerceIn(0.6f, 50f))
    val seen by rememberUpdatedState(view)
    // Standing inside, the phone is the window: turn it and you look round.
    if (inside) LaunchedEffect(owner) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager; val s = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) ?: return@repeatOnLifecycle; var was: Pair<Float, Float>? = null; val r = FloatArray(9)
        val l = object : SensorEventListener { override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
            override fun onSensorChanged(e: SensorEvent) { SensorManager.getRotationMatrixFromVector(r, e.values); val up = Math.toDegrees(asin((-r[8]).toDouble().coerceIn(-1.0, 1.0))).toFloat(); val turn = Math.toDegrees(atan2(-r[2].toDouble(), -r[5].toDouble())).toFloat()
                // Straight up or down there is no "which way", so only the tilt counts there.
                was?.let { (t, u) -> var d = turn - t; if (d > 180) d -= 360; if (d < -180) d += 360; if (abs(up) < 72f && abs(d) < 40f) yaw -= d; pitch = (pitch + up - u).coerceIn(-85f, 85f) }; was = turn to up } }
        sm.registerListener(l, s, SensorManager.SENSOR_DELAY_GAME); try { awaitCancellation() } finally { sm.unregisterListener(l) } } }
    DisposableEffect(owner, gl) { val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) gl?.onResume(); if (e == Lifecycle.Event.ON_PAUSE) gl?.onPause() }; owner.lifecycle.addObserver(o); onDispose { owner.lifecycle.removeObserver(o) } }
    val stood by rememberUpdatedState(inside); val list by rememberUpdatedState(things)
    Box(modifier.onSizeChanged { size = it }
        .pointerInput(Unit) { detectTransformGestures { _, pan, z, _ -> if (stood) { yaw += pan.x * 0.16f; pitch = (pitch + pan.y * 0.16f).coerceIn(-85f, 85f); if (z != 1f) { val w = ModelView.ray(seen, lens, 0.5f, 0.5f); val g = (z - 1) * 2f; at = P3((at.x + w.x * g).coerceIn(shape.lo.x, shape.hi.x), at.y, (at.z + w.z * g).coerceIn(shape.lo.z, shape.hi.z)) } }
            else { eye.touched = true; eye.yaw -= pan.x * 0.3f; eye.pitch = (eye.pitch + pan.y * 0.3f).coerceIn(-10f, 89f); eye.zoom = (eye.zoom * z).coerceIn(20f, 2000f) } } }
        .pointerInput(shape, lens) { detectTapGestures { o -> val hit = list.mapNotNull { t -> Depth.toScreen(t.at, seen, lens)?.let { t to (Offset(it.first * size.width, it.second * size.height) - o).getDistance() } }.minByOrNull { it.second }?.takeIf { it.second < 32.dp.toPx() }
            if (hit != null) onThing(hit.first) else if (stood) { val from = at; val to = ModelView.walk(from, ModelView.ray(seen, lens, o.x / size.width, o.y / size.height), floorY, shape); scope.launch { Animatable(0f).animateTo(1f, tween(if (moves) 650 else 1, easing = FastOutSlowInEasing)) { val k = value; at = P3(from.x + (to.x - from.x) * k, from.y, from.z + (to.z - from.z) * k) } } } } }) {
        AndroidView({ c -> GLSurfaceView(c).apply { setEGLContextClientVersion(2); preserveEGLContextOnPause = true; setRenderer(scene); renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY; gl = this } }, Modifier.fillMaxSize())
        val shown = appear.value; SideEffect { scene.view = view; scene.lens = lens; scene.reveal = if (shown >= 1f) 1e6f else shown * reach; gl?.requestRender() }
        val name = remember { Paint().apply { color = android.graphics.Color.WHITE; isAntiAlias = true; setShadowLayer(8f, 0f, 0f, android.graphics.Color.BLACK) } }
        Canvas(Modifier.fillMaxSize()) { name.textSize = 13.sp.toPx(); val taken = ArrayList<Rect>()
            (listOfNotNull(target) + things.filter { it.id != target?.id }.sortedByDescending { it.seen }).forEach { o -> val p = Depth.toScreen(o.at, view, lens) ?: return@forEach; val d = Offset(p.first * size.width, p.second * size.height); val gold = o.id == target?.id
                drawCircle((if (gold) Color(0xFFFFD27A) else Color.White).copy(alpha = 0.25f), (if (gold) 18 else 10).dp.toPx(), d); drawCircle(if (gold) Color(0xFFFFD27A) else Color.White, 3.5.dp.toPx(), d)
                val text = "${RoomLabels.emoji(o.label)} ${o.label}"; val r = Rect(d.x + 10f, d.y - name.textSize, d.x + 14.dp.toPx() + name.measureText(text), d.y + 6f); if (taken.none { it.overlaps(r) }) { taken += r; drawContext.canvas.nativeCanvas.drawText(text, d.x + 14.dp.toPx(), d.y + 4f, name) } } }
    }
}
