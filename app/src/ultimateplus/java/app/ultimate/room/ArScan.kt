package app.ultimate.room

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.view.WindowManager
import com.google.ar.core.Config
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.NotYetAvailableException
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import kotlinx.coroutines.flow.MutableStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** What the scan screen shows, refreshed a few times a second. */
data class ScanState(
    val tracking: Boolean = false, val depth: Boolean = true, val why: String? = null,
    /** Distance to the centre dot; [centreApprox] when it comes from ARCore's filled-in depth rather than a confident raw reading. */
    val centreM: Float? = null, val centreApprox: Boolean = false, val solid: Int = 0, val stats: RoomStats? = null,
    val objects: List<RoomObject> = emptyList(), val detector: Boolean = false,
    val view: FloatArray? = null, val proj: FloatArray? = null,
    /** Two tapped points and the straight-line distance between them. */
    val measure: List<P3> = emptyList(),
    val fps: Float = 0f, val depthSize: String = "", val keyFrames: Int = 0, val diag: String = "", val coach: String? = null,
    /** How far the phone is tilted up (+) or down (-), in degrees, to offer "mark the ceiling" / "mark the floor" when it is aimed at them. */
    val pitchDeg: Float = 0f,
    /** How many walls you have pointed at (for the reset link). */
    val wallMarks: Int = 0,
    /** How bright the picture is, 0 to 1, when ARCore can say. */
    val light: Float? = null,
)

/** What marking the floor or ceiling at the dot did. */
enum class MarkResult { SET, NO_DEPTH, WRONG_SIDE, ESTIMATE }

/** The spot the dot is on, with when it was read and whether the distance was an estimate. Cleared the moment there is no distance there. */
class DotFix(val p: P3, val at: Long, val approx: Boolean)

/**
 * The live scan. The drawing thread only copies each *new* depth picture (ARCore repeats one for several camera frames) and hands it
 * to a worker, where [ScanIntegrator] decides whether to trust it and adds it to the [map] as evidence. Measuring, cleaning the points
 * for display and recognising things also run off the drawing thread. Everything runs on this phone; no picture, depth or map leaves it.
 */
class ArScan(private val context: Context, val session: Session, val map: RoomMap = RoomMap(), val memory: ObjectMemory = ObjectMemory()) : GLSurfaceView.Renderer {
    val state = MutableStateFlow(ScanState())
    @Volatile var integrator = ScanIntegrator(map); private set
    private val worker = Executors.newSingleThreadExecutor()
    private val fuser = Executors.newSingleThreadExecutor()
    /** The room's surfaces in colour, built beside the measuring map so that neither waits for the other. Only touched under its own lock. */
    val surface = Surface()
    private val painter = Executors.newSingleThreadExecutor(); private val painting = AtomicBoolean(false)
    /** Off while you are led to something: the picture stays as it is then. */
    @Volatile var colour = true
    private var meshedAt = 0L; private var meshCost = 0L; private var meshedVersion = -1
    private class Fresh3(val v: ByteBuffer, val i: ByteBuffer, val n: Int, val centre: P3, val wide: Float, val gain: Float)
    @Volatile private var fresh3: Fresh3? = null; private var shown3: Fresh3? = null; private val model = ModelPainter(); private var grey = 0f; private var maskProg = 0
    private val detecting = AtomicBoolean(false)
    private val statsBusy = AtomicBoolean(false)
    private val fusing = AtomicBoolean(false)
    @Volatile private var taps = ArrayList<Pair<Float, Float>>()
    private val measured = ArrayList<P3>()
    private var detector: ObjectDetector? = null
    @Volatile private var planes: List<PlaneHint> = emptyList()
    @Volatile private var dotFix: DotFix? = null
    @Volatile private var userFloor: Float? = null; @Volatile private var userCeiling: Float? = null
    /** A height measured earlier in this scan, or in the saved space being scanned, so a moment of not seeing the ceiling does not lose it. */
    @Volatile private var heldHeight: Float? = null
    /** The best wall-to-wall size seen in this scan: a later measurement that sees fewer walls must not shrink it. */
    @Volatile private var bestStats: RoomStats? = null
    @Volatile private var userWalls: List<WallMark> = emptyList()
    @Volatile private var userHeight: Float? = null
    @Volatile private var camX = Float.NaN; @Volatile private var camZ = Float.NaN
    @Volatile private var pitch = 0f
    private var statsRun = 0
    @Volatile private var lastSkip: String? = null; @Volatile private var lastSkipAt = 0L

    private var tex = 0; private var bgProg = 0; private var ptProg = 0
    private val quad: FloatBuffer = buf(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val uv: FloatBuffer = buf(FloatArray(8))
    @Volatile private var points: FloatBuffer? = null; @Volatile private var pointCount = 0
    private var frameNo = 0; private var lastDetect = 0L; private var lastStats = 0L; private var lastPublish = 0L; private var lastPlanes = 0L
    private var lastDepthTs = -1L
    private var smooth = false
    private var w = 1; private var h = 1
    private var fpsAt = 0L; private var fpsN = 0; private var fps = 0f

    init {
        val c = Config(session)
        c.depthMode = when { session.isDepthModeSupported(Config.DepthMode.AUTOMATIC) -> Config.DepthMode.AUTOMATIC; session.isDepthModeSupported(Config.DepthMode.RAW_DEPTH_ONLY) -> Config.DepthMode.RAW_DEPTH_ONLY; else -> Config.DepthMode.DISABLED }
        c.focusMode = Config.FocusMode.AUTO; c.updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE; c.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL
        session.configure(c)
        smooth = c.depthMode == Config.DepthMode.AUTOMATIC
        state.value = state.value.copy(depth = c.depthMode != Config.DepthMode.DISABLED, why = if (c.depthMode == Config.DepthMode.DISABLED) "This phone's ARCore gives no depth, so a room can't be scanned on it." else null)
        detector = runCatching {
            ObjectDetector.createFromOptions(context, ObjectDetector.ObjectDetectorOptions.builder().setBaseOptions(BaseOptions.builder().setModelAssetPath("efficientdet_lite0.tflite").build())
                .setRunningMode(RunningMode.IMAGE).setMaxResults(8).setScoreThreshold(0.45f).build())
        }.getOrNull()
        state.value = state.value.copy(detector = detector != null)
    }

    /** A tap on the picture (0..1 across and down): measured at the next frame. Two taps give a distance; a third starts again. */
    fun tap(x: Float, y: Float) { taps = ArrayList(taps).also { it += x to y } }
    fun clearMeasure() { measured.clear(); state.value = state.value.copy(measure = emptyList()) }
    /** You say what the dot is on: the floor or the ceiling. Uses the distance at the dot (measured or estimated). False when there is no distance there. */
    private fun fresh(): DotFix? = dotFix?.takeIf { System.currentTimeMillis() - it.at < 500 }
    /**
     * The floor is where the dot is, but only if there is a distance there *right now* (the last good reading is not enough: with no
     * depth at the dot, an old reading used to be taken, which put a ceiling 7.5 m up) and it is below everywhere the phone has been.
     */
    fun markFloor(): MarkResult {
        val f = fresh() ?: return MarkResult.NO_DEPTH
        val low = integrator.counters.camMinY; if (low.isFinite() && f.p.y > low - 0.2f) return MarkResult.WRONG_SIDE
        userFloor = f.p.y; lastStats = 0; return MarkResult.SET
    }
    /** The ceiling at the dot: needs a fresh distance that is not an estimate, above the phone's whole path and a plausible height over the floor; otherwise the caller asks for a height. */
    fun markCeiling(): MarkResult {
        val f = fresh() ?: return MarkResult.NO_DEPTH
        val high = integrator.counters.camMaxY; if (high.isFinite() && f.p.y < high + 0.1f) return MarkResult.WRONG_SIDE
        state.value.stats?.floorY?.let { fl -> if (f.p.y - fl !in 1.8f..4.6f) return MarkResult.WRONG_SIDE }
        if (f.approx) return MarkResult.ESTIMATE
        userCeiling = f.p.y; lastStats = 0; return MarkResult.SET
    }
    /** Takes back a floor or ceiling you marked, so the measured one (or none) is used again. */
    fun clearMarks() { userFloor = null; userCeiling = null; userHeight = null; userWalls = emptyList(); lastStats = 0 }
    /** You give the ceiling as a height above the floor (when there is no depth at the dot to take it from). False when the floor isn't known yet. */
    fun markCeilingHeight(h: Float): Boolean { if (state.value.stats?.floorY == null) return false; userHeight = h; userCeiling = null; lastStats = 0; return true }
    /** The wall at the dot: needs a reading there right now (an estimate will do; plain walls usually only have that). It says which way the wall faces, from where you stood. */
    fun markWall(): MarkResult { val f = fresh() ?: return MarkResult.NO_DEPTH; if (camX.isNaN()) return MarkResult.NO_DEPTH; userWalls = userWalls + WallMark(f.p.x, f.p.z, camX, camZ); lastStats = 0; return MarkResult.SET }
    /** The spot under the dot right now, for naming what is there. */
    fun spot(): P3? = fresh()?.p
    /** The phone's own light while scanning: the camera has to see to know where it is. False when this phone or ARCore can't. */
    fun light(on: Boolean): Boolean = runCatching { val c = session.config; c.flashMode = if (on) Config.FlashMode.TORCH else Config.FlashMode.OFF; session.configure(c) }.isSuccess
    /** Things you named before this space was saved. They go in with it. */
    @Volatile var pins: List<RoomObject> = emptyList()
    fun holdHeight(h: Float?) { heldHeight = h }
    fun reset() { painter.execute { synchronized(surface) { surface.clear() }; meshedVersion = -1; fresh3 = Fresh3(ByteBuffer.allocateDirect(0), ByteBuffer.allocateDirect(0), 0, P3(0f, 0f, 0f), 1f, 1f) }; userFloor = null; userCeiling = null; userHeight = null; userWalls = emptyList(); heldHeight = null; bestStats = null; pins = emptyList(); synchronized(map) { map.clear(); integrator = ScanIntegrator(map) }; synchronized(memory) { memory.clear() }; measured.clear(); points = null; pointCount = 0; state.value = state.value.copy(stats = null, solid = 0, objects = emptyList(), measure = emptyList(), keyFrames = 0) }
    fun close() { worker.shutdown(); fuser.shutdown(); painter.shutdown(); runCatching { detector?.close() } }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        val t = IntArray(1); GLES20.glGenTextures(1, t, 0); tex = t[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR); GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE); GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        session.setCameraTextureName(tex)
        bgProg = program("attribute vec4 a_P; attribute vec2 a_T; varying vec2 v; void main(){ gl_Position = a_P; v = a_T; }",
            "#extension GL_OES_EGL_image_external : require\nprecision mediump float; uniform samplerExternalOES s; uniform float u_G; varying vec2 v; void main(){ vec3 c = texture2D(s, v).rgb; gl_FragColor = vec4(mix(c, vec3(dot(c, vec3(0.3, 0.59, 0.11))) * 0.42, u_G), 1.0); }")
        // What has been scanned lets the camera's colours back through: the room fills in as you go, and what is still grey is still missing.
        maskProg = program("uniform mat4 u_M; attribute vec3 a_P; varying vec4 c; void main(){ gl_Position = u_M * vec4(a_P, 1.0); c = gl_Position; }",
            "#extension GL_OES_EGL_image_external : require\nprecision highp float; uniform samplerExternalOES s; uniform vec2 u_0; uniform vec2 u_X; uniform vec2 u_Y; varying vec4 c; void main(){ vec2 p = c.xy / c.w * 0.5 + 0.5; gl_FragColor = vec4(texture2D(s, u_0 + p.x * u_X + p.y * u_Y).rgb, 1.0); }")
        model.made(); shown3 = null
        ptProg = program("uniform mat4 u_M; uniform float u_F; attribute vec4 a_P; varying float hgt; varying float sure; void main(){ gl_Position = u_M * vec4(a_P.xyz, 1.0); sure = a_P.w; gl_PointSize = clamp(16.0 / gl_Position.w, 2.0, 9.0) * mix(0.6, 1.0, sure); hgt = a_P.y - u_F; }",
            "precision mediump float; varying float hgt; varying float sure; void main(){ float t = clamp(hgt / 2.5, 0.0, 1.0); gl_FragColor = vec4(mix(vec3(0.75, 0.95, 1.0), mix(vec3(0.1, 0.95, 0.6), vec3(0.45, 0.5, 1.0), t), sure), mix(0.3, 0.85, sure)); }")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        w = width; h = height; GLES20.glViewport(0, 0, width, height)
        @Suppress("DEPRECATION") val rot = (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation
        session.setDisplayGeometry(rot, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val frame = runCatching { session.update() }.getOrNull() ?: return
        val now = System.currentTimeMillis()
        fpsN++; if (now - fpsAt >= 1000) { fps = fpsN * 1000f / (now - fpsAt).coerceAtLeast(1); fpsN = 0; fpsAt = now }
        if (frame.hasDisplayGeometryChanged() || frameNo == 0) { quad.position(0); uv.position(0); frame.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, quad, Coordinates2d.TEXTURE_NORMALIZED, uv) }
        frameNo++
        val cam = frame.camera
        val tracking = cam.trackingState == TrackingState.TRACKING
        grey += ((if (colour && tracking && shown3 != null) 1f else 0f) - grey) * 0.06f
        drawBackground()
        val view = FloatArray(16); val proj = FloatArray(16)
        var centre = state.value.centreM; var approx = state.value.centreApprox; var depthSize = state.value.depthSize
        if (tracking) {
            cam.getViewMatrix(view, 0); cam.getProjectionMatrix(proj, 0, 0.1f, 30f)
            val pose = FloatArray(16); cam.pose.toMatrix(pose, 0); integrator.noteCamera(pose)
            pitch = Math.toDegrees(Math.asin((-pose[9]).toDouble().coerceIn(-1.0, 1.0))).toFloat(); camX = pose[12]; camZ = pose[14]
            if (state.value.depth) runCatching { depthStep(frame, pose, now)?.let { centre = it.first; approx = it.second; depthSize = it.third } }
            if (now - lastPlanes > 1000) { lastPlanes = now; planes = runCatching { session.getAllTrackables(Plane::class.java).filter { it.trackingState == TrackingState.TRACKING && it.subsumedBy == null && it.type != Plane.Type.VERTICAL }.map { PlaneHint(it.centerPose.ty(), it.extentX * it.extentZ, it.type == Plane.Type.HORIZONTAL_UPWARD_FACING) } }.getOrDefault(emptyList()) }
            fresh3?.let { if (it !== shown3) { model.put(it.v, it.i, it.n); shown3 = it } }
            val has = shown3?.takeIf { colour && it.n > 0 }; if (has == null) drawPoints(view, proj) else { drawMask(view, proj); drawSmall(has, pose) }
        }
        if (now - lastPublish > 100) {
            lastPublish = now
            val skip = lastSkip.takeIf { now - lastSkipAt < 900 }
            state.value = state.value.copy(tracking = tracking, centreM = centre, centreApprox = approx, solid = pointCount, view = if (tracking) view else null, proj = if (tracking) proj else null,
                objects = synchronized(memory) { memory.confirmed() }, measure = measured.toList(), fps = fps, depthSize = depthSize, keyFrames = integrator.keyFrames, pitchDeg = pitch, wallMarks = userWalls.size,
                light = frame.lightEstimate.takeIf { it.state == com.google.ar.core.LightEstimate.State.VALID }?.pixelIntensity,
                coach = if (skip == "fast") "Slow down: moving this fast blurs the depth" else if (surface.full) "That's as much as fits in one space. Save it, and scan the rest as another." else null,
                why = if (!state.value.depth) state.value.why else if (!tracking) "Move the phone slowly so it can find its place" else null)
        }
        if (now - lastStats > 450 && statsBusy.compareAndSet(false, true)) {
            lastStats = now
            worker.execute {
                runCatching {
                    val it = integrator
                    val pts = synchronized(map) { map.cleaned() }
                    val shown = if (pts.size > MAX_DRAWN) pts.filterIndexed { i, _ -> i % (pts.size / MAX_DRAWN + 1) == 0 } else pts
                    // Not-yet-confirmed readings are drawn too, faintly, so the picture reacts at once; they are never measured or saved.
                    val faint = synchronized(map) { map.tentative() }
                    val fb = ByteBuffer.allocateDirect((shown.size + faint.size) * 16).order(ByteOrder.nativeOrder()).asFloatBuffer()
                    faint.forEach { fb.put(it.x); fb.put(it.y); fb.put(it.z); fb.put(0f) }; shown.forEach { fb.put(it.x); fb.put(it.y); fb.put(it.z); fb.put(1f) }; fb.position(0)
                    points = fb; pointCount = pts.size
                    if (statsRun++ % 3 == 0) {
                        val m = RoomGeometry.measure(pts, it.counters.camMinY.takeIf { v -> v.isFinite() }, it.counters.camMaxY.takeIf { v -> v.isFinite() }, planes, userFloor = userFloor, userCeiling = userCeiling, maxPitchDeg = it.counters.maxPitchDeg, userWalls = userWalls, userCeilingHeight = userHeight)
                        m?.trustedHeight?.let { h -> heldHeight = h }
                        val kept = m?.let { x -> RoomGeometry.keepBest(x, bestStats) }
                        if (kept != null && (kept.u?.complete == true || kept.v?.complete == true)) bestStats = kept
                        val s = kept?.let { x -> RoomGeometry.holdHeight(x, heldHeight) }
                        state.value = state.value.copy(stats = s, diag = it.counters.summary() + " · planes ${planes.size}")
                    }
                }
                statsBusy.set(false)
            }
        }
    }

    /**
     * Reads this frame's depth. A new raw depth picture is copied and sent to be added to the map; the distance at the dot and at any
     * taps is read straight away. Returns the centre distance, whether it is approximate, and the depth picture's size.
     */
    private fun depthStep(frame: Frame, pose: FloatArray, now: Long): Triple<Float?, Boolean, String>? {
        val depth = try { frame.acquireRawDepthImage16Bits() } catch (e: NotYetAvailableException) { return null }
        val conf = try { frame.acquireRawDepthConfidenceImage() } catch (e: NotYetAvailableException) { depth.close(); return null }
        try {
            val dw = depth.width; val dh = depth.height
            val db = depth.planes[0].buffer.order(ByteOrder.nativeOrder()); val dStride = depth.planes[0].rowStride
            val cb = conf.planes[0].buffer; val cStride = conf.planes[0].rowStride
            val intr = frame.camera.textureIntrinsics; val dims = intr.imageDimensions
            val fx = intr.focalLength[0] * dw / dims[0]; val fy = intr.focalLength[1] * dh / dims[1]
            val cx = intr.principalPoint[0] * dw / dims[0]; val cy = intr.principalPoint[1] * dh / dims[1]
            // ARCore hands out the same depth picture for several camera frames: only a new one goes to the map.
            if (depth.timestamp != lastDepthTs && fusing.compareAndSet(false, true)) {
                lastDepthTs = depth.timestamp
                val mm = ShortArray(dw * dh); val cf = ByteArray(dw * dh)
                for (y in 0 until dh) { for (x in 0 until dw) mm[y * dw + x] = db.getShort(y * dStride + x * 2); cb.position(y * cStride); cb.get(cf, y * dw, dw) }
                // ARCore's filled-in depth too, where it has it: plain walls and ceilings have holes in the raw picture but not in this one.
                val fillArr = if (smooth) runCatching { frame.acquireDepthImage16Bits().use { s -> val sb = s.planes[0].buffer.order(ByteOrder.nativeOrder()); val st = s.planes[0].rowStride; ShortArray(dw * dh) { i -> sb.getShort((i / dw * s.height / dh) * st + (i % dw * s.width / dw) * 2) } } }.getOrNull() else null
                val f = DepthFrame(dw, dh, mm, cf, fx, fy, cx, cy, pose, depth.timestamp, fillArr); val it = integrator
                val paint = if (colour && !painting.get()) runCatching { colours(frame, dw * 2, dh * 2) }.getOrNull() else null
                fuser.execute { val r = runCatching { it.integrate(f) }.getOrDefault("broken"); if (r != null) { lastSkip = r; lastSkipAt = System.currentTimeMillis() } else if (colour && painting.compareAndSet(false, true)) painter.execute { try { paint(f, paint) } catch (_: Exception) { } finally { painting.set(false) } }; fusing.set(false) }
            }
            fun metres(x: Int, y: Int): Float? {
                if (x !in 0 until dw || y !in 0 until dh) return null
                if ((cb.get(y * cStride + x).toInt() and 0xFF) < 50) return null
                val mm = db.getShort(y * dStride + x * 2).toInt() and 0xFFFF
                return if (mm in 300..6000) mm / 1000f else null
            }
            /** The depth near a spot: the middle value of what is trusted in a small window, so one bad pixel can't decide. */
            fun near(px: Float, py: Float, r: Int = 2): Pair<Float, P3>? {
                val vals = ArrayList<Float>(); for (yy in -r..r) for (xx in -r..r) metres(px.toInt() + xx, py.toInt() + yy)?.let { vals += it }
                if (vals.size < 3) return null
                val d = vals.sorted()[vals.size / 2]; return d to Depth.toWorld(px, py, d, fx, fy, cx, cy, pose)
            }
            /** A spot on screen (0..1) as a pixel of the depth picture: the depth picture lines up with the camera texture. */
            fun viewToDepth(vx: Float, vy: Float): Pair<Float, Float> { val o = FloatArray(2); frame.transformCoordinates2d(Coordinates2d.VIEW_NORMALIZED, floatArrayOf(vx, vy), Coordinates2d.TEXTURE_NORMALIZED, o); return o[0] * dw to o[1] * dh }
            val c = viewToDepth(0.5f, 0.5f)
            val cn = near(c.first, c.second); var centre = cn?.first; var approx = false
            var fix: DotFix? = cn?.let { DotFix(it.second, now, false) }
            // Raw depth has holes (plain walls, shiny things). ARCore's filled-in depth covers them with an estimate: shown, but marked as one.
            if (centre == null && smooth && frameNo % 4 == 0) runCatching { frame.acquireDepthImage16Bits().use { s ->
                val x = (c.first / dw * s.width).toInt().coerceIn(0, s.width - 1); val y = (c.second / dh * s.height).toInt().coerceIn(0, s.height - 1)
                val mm = s.planes[0].buffer.order(ByteOrder.nativeOrder()).getShort(y * s.planes[0].rowStride + x * 2).toInt() and 0xFFFF
                if (mm in 300..8000) { centre = mm / 1000f; approx = true; fix = DotFix(Depth.toWorld(c.first, c.second, mm / 1000f, fx, fy, cx, cy, pose), now, true) }
            } } else if (centre == null && smooth) { centre = state.value.centreM.takeIf { state.value.centreApprox }; approx = centre != null }
            dotFix = fix
            val pending = taps; if (pending.isNotEmpty()) { taps = ArrayList(); pending.forEach { (tx, ty) -> viewToDepth(tx, ty).let { near(it.first, it.second, 3) }?.let { if (measured.size >= 2) measured.clear(); measured += it.second } } }
            if (detector != null && now - lastDetect > 900 && detecting.compareAndSet(false, true)) { lastDetect = now; if (!detect(frame, dw, dh, P3(pose[12], pose[13], pose[14]), frame.camera.imageIntrinsics.focalLength[0]) { px, py -> near(px, py, 3)?.second }) detecting.set(false) }
            return Triple(centre, approx, "${dw}×$dh")
        } finally { depth.close(); conf.close() }
    }

    /** The camera's colours, laid out like the depth picture. Sampled straight from the camera's own format; the picture itself isn't kept. */
    private fun colours(frame: Frame, w: Int, h: Int): Paint3? { val image = try { frame.acquireCameraImage() } catch (e: Exception) { return null }
        try { val o = FloatArray(6); frame.transformCoordinates2d(Coordinates2d.TEXTURE_NORMALIZED, floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f), Coordinates2d.IMAGE_PIXELS, o); return Yuv.sample(image, w, h, o) } finally { image.close() } }

    /** Adds one picture to the surfaces and, now and then, makes the mesh again: never more than a fifth of the time, however big the room gets. */
    private fun paint(f: DepthFrame, p: Paint3?) = synchronized(surface) { surface.add(f, p); val now = System.currentTimeMillis()
        if (surface.version != meshedVersion && now - meshedAt > maxOf(700L, meshCost * 5)) { val m = surface.mesh(crumb = 60); meshCost = System.currentTimeMillis() - now; meshedAt = System.currentTimeMillis(); meshedVersion = surface.version
            if (m.corners > 0) { val s = ModelShape(m); val (v, i) = ModelPainter.pack(m); fresh3 = Fresh3(v, i, m.tris.size, s.centre, maxOf(s.hi.x - s.lo.x, s.hi.z - s.lo.z, 1.5f), s.gain) } } }

    private fun drawMask(view: FloatArray, proj: FloatArray) { val mvp = FloatArray(16); android.opengl.Matrix.multiplyMM(mvp, 0, proj, 0, view, 0)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST); GLES20.glUseProgram(maskProg); GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex)
        fun u(n: String) = GLES20.glGetUniformLocation(maskProg, n)
        GLES20.glUniformMatrix4fv(u("u_M"), 1, false, mvp, 0); val x0 = uv.get(0); val y0 = uv.get(1)
        GLES20.glUniform2f(u("u_0"), x0, y0); GLES20.glUniform2f(u("u_X"), uv.get(2) - x0, uv.get(3) - y0); GLES20.glUniform2f(u("u_Y"), uv.get(4) - x0, uv.get(5) - y0); model.triangles(maskProg) }

    /** The room so far, small in the corner, turned the way you look. */
    private fun drawSmall(m: Fresh3, pose: FloatArray) { val d = context.resources.displayMetrics.density; val s = (minOf(w, h) * 0.34f).toInt().coerceAtMost((150 * d).toInt()); val x = w - s - (12 * d).toInt(); val y = (150 * d).toInt()
        GLES20.glViewport(x, y, s, s); GLES20.glEnable(GLES20.GL_SCISSOR_TEST); GLES20.glScissor(x, y, s, s); GLES20.glClearColor(0.024f, 0.035f, 0.07f, 1f); GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val yaw = Math.toDegrees(kotlin.math.atan2(pose[8].toDouble(), pose[10].toDouble())).toFloat(); model.draw(ModelView.orbit(m.centre, yaw, 48f, m.wide * 1.25f), ModelView.lens(s, s), m.gain)
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST); GLES20.glDisable(GLES20.GL_DEPTH_TEST); GLES20.glViewport(0, 0, w, h); GLES20.glClearColor(0f, 0f, 0f, 1f) }

    /**
     * Copies this frame's camera picture and, off the drawing thread, looks for household things in it. Each find is placed at the
     * middle distance of the trusted depth inside the middle of its box (not just the one pixel at its centre, which is often the wall
     * behind). The depth lookups are made now, on a coarse grid, because the depth picture is gone once this frame ends.
     */
    private fun detect(frame: Frame, dw: Int, dh: Int, camAt: P3, focalPx: Float, depthAt: (Float, Float) -> P3?): Boolean {
        val image = try { frame.acquireCameraImage() } catch (e: Exception) { return false }
        val iw = image.width; val ih = image.height
        val rgb: IntArray
        try { rgb = Yuv.toArgb(image) } finally { image.close() }
        val o = FloatArray(4); frame.transformCoordinates2d(Coordinates2d.IMAGE_PIXELS, floatArrayOf(0f, 0f, iw.toFloat(), 0f), Coordinates2d.VIEW_NORMALIZED, o)
        val rot = Upright.rotation(o[2] - o[0], o[3] - o[1])
        val gx = 24; val gy = 18; val grid = arrayOfNulls<P3>(gx * gy)
        val src = FloatArray(gx * gy * 2); for (j in 0 until gy) for (i in 0 until gx) { src[(j * gx + i) * 2] = (i + 0.5f) * iw / gx; src[(j * gx + i) * 2 + 1] = (j + 0.5f) * ih / gy }
        val dst = FloatArray(src.size); frame.transformCoordinates2d(Coordinates2d.IMAGE_PIXELS, src, Coordinates2d.TEXTURE_NORMALIZED, dst)
        for (k in 0 until gx * gy) grid[k] = depthAt(dst[k * 2] * dw, dst[k * 2 + 1] * dh)
        worker.execute {
            try {
                var bmp = Bitmap.createBitmap(rgb, iw, ih, Bitmap.Config.ARGB_8888)
                if (rot != 0) bmp = Bitmap.createBitmap(bmp, 0, 0, iw, ih, Matrix().apply { postRotate(rot.toFloat()) }, true)
                val found = detector?.detect(BitmapImageBuilder(bmp).build())?.detections().orEmpty()
                for (d in found) {
                    val cat = d.categories().firstOrNull() ?: continue
                    val label = cat.categoryName() ?: continue
                    if (label !in RoomLabels.KEEP) continue
                    val box = d.boundingBox()
                    // The middle half of the box, back in the sensor picture, as a range of grid cells.
                    val (ax, ay) = Upright.toSensor(box.left + box.width() * 0.25f, box.top + box.height() * 0.25f, rot, iw, ih)
                    val (bx, by) = Upright.toSensor(box.right - box.width() * 0.25f, box.bottom - box.height() * 0.25f, rot, iw, ih)
                    val i0 = (minOf(ax, bx) / iw * gx).toInt().coerceIn(0, gx - 1); val i1 = (maxOf(ax, bx) / iw * gx).toInt().coerceIn(0, gx - 1)
                    val j0 = (minOf(ay, by) / ih * gy).toInt().coerceIn(0, gy - 1); val j1 = (maxOf(ay, by) / ih * gy).toInt().coerceIn(0, gy - 1)
                    val inside = ArrayList<P3>(); for (j in j0..j1) for (i in i0..i1) grid[j * gx + i]?.let { inside += it }
                    if (inside.isEmpty()) continue
                    val p = inside.sortedBy { it.dist(camAt) }[inside.size / 2]
                    // Real size from the box and the distance: a thing of the wrong size is relabelled (a big wooden chest is a cabinet, not a suitcase) or dropped.
                    val d = p.dist(camAt); val widthM = box.width() * d / focalPx; val heightM = box.height() * d / focalPx
                    val use = RoomLabels.fix(label, widthM, heightM) ?: continue
                    synchronized(memory) { memory.see(use, p, cat.score()) }
                }
            } catch (_: Exception) { } finally { detecting.set(false) }
        }
        return true
    }

    private fun drawBackground() {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST); GLES20.glDepthMask(false)
        GLES20.glUseProgram(bgProg); GLES20.glUniform1f(GLES20.glGetUniformLocation(bgProg, "u_G"), grey); GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex)
        val p = GLES20.glGetAttribLocation(bgProg, "a_P"); val t = GLES20.glGetAttribLocation(bgProg, "a_T")
        quad.position(0); uv.position(0)
        GLES20.glVertexAttribPointer(p, 2, GLES20.GL_FLOAT, false, 0, quad); GLES20.glVertexAttribPointer(t, 2, GLES20.GL_FLOAT, false, 0, uv)
        GLES20.glEnableVertexAttribArray(p); GLES20.glEnableVertexAttribArray(t)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(p); GLES20.glDisableVertexAttribArray(t)
        GLES20.glDepthMask(true)
    }

    private fun drawPoints(view: FloatArray, proj: FloatArray) {
        val fb = (points ?: return).duplicate(); val n = fb.capacity() / 4; if (n == 0) return
        val mvp = FloatArray(16); android.opengl.Matrix.multiplyMM(mvp, 0, proj, 0, view, 0)
        GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glUseProgram(ptProg)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(ptProg, "u_M"), 1, false, mvp, 0)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(ptProg, "u_F"), state.value.stats?.floorY ?: -1.3f)
        val a = GLES20.glGetAttribLocation(ptProg, "a_P"); fb.position(0)
        GLES20.glVertexAttribPointer(a, 4, GLES20.GL_FLOAT, false, 0, fb); GLES20.glEnableVertexAttribArray(a)
        GLES20.glDrawArrays(GLES20.GL_POINTS, 0, n)
        GLES20.glDisableVertexAttribArray(a); GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun program(vs: String, fs: String): Int {
        fun sh(type: Int, src: String) = GLES20.glCreateShader(type).also { GLES20.glShaderSource(it, src); GLES20.glCompileShader(it) }
        return GLES20.glCreateProgram().also { GLES20.glAttachShader(it, sh(GLES20.GL_VERTEX_SHADER, vs)); GLES20.glAttachShader(it, sh(GLES20.GL_FRAGMENT_SHADER, fs)); GLES20.glLinkProgram(it) }
    }

    companion object {
        const val MAX_DRAWN = 60_000
        private fun buf(a: FloatArray): FloatBuffer = ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }
    }
}

/** Camera pictures arrive as brightness plus two colour planes; this turns one into ordinary colour pixels. */
object Yuv {
    /** [w] x [h] colours out of a camera picture. [at]: where the top left, top right and bottom left of what is wanted lie in it, in pixels. -1 where that is outside the picture. */
    fun sample(image: android.media.Image, w: Int, h: Int, at: FloatArray): Paint3 { val iw = image.width; val ih = image.height; val out = IntArray(w * h); val yP = image.planes[0]; val uP = image.planes[1]; val vP = image.planes[2]; val yB = yP.buffer; val uB = uP.buffer; val vB = vP.buffer; val yRow = yP.rowStride; val cRow = uP.rowStride; val cPix = uP.pixelStride
        for (j in 0 until h) for (i in 0 until w) { val a = (i + 0.5f) / w; val b = (j + 0.5f) / h; val x = (at[0] + (at[2] - at[0]) * a + (at[4] - at[0]) * b).toInt(); val y = (at[1] + (at[3] - at[1]) * a + (at[5] - at[1]) * b).toInt(); if (x !in 0 until iw || y !in 0 until ih) { out[j * w + i] = -1; continue }
            val ci = (y shr 1) * cRow + (x shr 1) * cPix; out[j * w + i] = rgb(yB.get(y * yRow + x).toInt() and 0xFF, uB.get(ci).toInt() and 0xFF, vB.get(ci).toInt() and 0xFF) }
        return Paint3(w, h, out) }
    private fun rgb(yy: Int, uu: Int, vv: Int): Int { val c = 1192 * maxOf(yy - 16, 0); val u = uu - 128; val v = vv - 128; return (((c + 1634 * v) shr 10).coerceIn(0, 255) shl 16) or (((c - 833 * v - 400 * u) shr 10).coerceIn(0, 255) shl 8) or ((c + 2066 * u) shr 10).coerceIn(0, 255) }
    fun toArgb(image: android.media.Image): IntArray {
        val w = image.width; val h = image.height; val out = IntArray(w * h)
        val yP = image.planes[0]; val uP = image.planes[1]; val vP = image.planes[2]
        val yB = yP.buffer; val uB = uP.buffer; val vB = vP.buffer
        val yRow = yP.rowStride; val cRow = uP.rowStride; val cPix = uP.pixelStride
        for (j in 0 until h) {
            val cj = (j shr 1) * cRow
            for (i in 0 until w) {
                val y = (yB.get(j * yRow + i).toInt() and 0xFF) - 16
                val ci = cj + (i shr 1) * cPix
                val u = (uB.get(ci).toInt() and 0xFF) - 128; val v = (vB.get(ci).toInt() and 0xFF) - 128
                val c = 1192 * maxOf(y, 0)
                val r = ((c + 1634 * v) shr 10).coerceIn(0, 255); val g = ((c - 833 * v - 400 * u) shr 10).coerceIn(0, 255); val b = ((c + 2066 * u) shr 10).coerceIn(0, 255)
                out[j * w + i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }
}
