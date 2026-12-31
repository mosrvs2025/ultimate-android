package app.ultimate.mesh

import app.ultimate.R
import app.ultimate.room.EyeHelp

import android.content.Context
import app.ultimate.stir.StirBeacon
import app.ultimate.stir.StirMark
import app.ultimate.talk.TalkHub
import android.os.Build
import app.ultimate.UltimateApp
import app.ultimate.MainActivity
import app.ultimate.mesh.home.CameraQuality
import app.ultimate.mesh.home.DeviceNames
import app.ultimate.mesh.home.ViewerGate
import app.ultimate.mesh.home.ViewerGrants
import app.ultimate.orb.Travel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import app.ultimate.air.AirActions
import app.ultimate.watch.WatchWand

/**
 * What this phone does when another of the owner's devices asks. Every request except a ping is refused unless the
 * owner has switched on "Lend this phone"; a recording shows in Live now with a Stop button and in the mesh
 * notification for as long as it runs, so nothing is ever recorded or played here without being visible.
 */
class MeshHost(context: Context, private val lends: () -> Boolean, private val onChange: () -> Unit, private val notifyPing: (String) -> Unit, private val accepts: () -> Boolean = { true },
                private val rangeToPeer: suspend (String) -> MeshManager.Ranged = { MeshManager.Ranged.Failed("not supported") },
                /** This phone's id on the mesh: part of what a viewer signs, so a request meant for another camera is useless here. */
                private val selfId: () -> String = { "" }) {
    private val app = context.applicationContext
    private val camera = CameraNode.get(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val recorder = MotionRecorder(app)
    private val ranger = PeerRanger(app)
    /** Flings are the owner's own choice to send something here, so they follow "Accept what my devices send", not lending. */
    private val fling = FlingHost(app, accepts)

    /** Who is recording here, for the banner; null when nothing is. */
    @Volatile var recordingFor: String? = null; private set
    @Volatile private var rangeResult: PeerRanger.Outcome? = null
    @Volatile private var rangeBusy = false
    @Volatile private var pairResult: Map<String, String>? = null
    @Volatile private var pairBusy = false

    private var cache: Pair<Int, RepCounter.Summary>? = null

    fun handle(from: MeshNode.Peer, cmd: String, args: Map<String, String>): Map<String, String> {
        if (cmd == Cmd.PING) { notifyPing(from.name); return mapOf("model" to Build.MODEL) }
        if (cmd in Cmd.FLING) return fling.handle(from, cmd, args)
        if (cmd == Cmd.WAND) {
            check(accepts()) { "it isn't taking anything from your devices" }
            val action = args["do"].orEmpty(); check(AirActions.CHOICES.any { it.first == action }) { "this phone doesn't know that spell" }
            WatchWand.perform(app as UltimateApp, action); return mapOf("ok" to "1")
        }
        if (cmd == Cmd.STIR) { check(accepts()) { "it isn't taking anything from your devices" }; when { args["stop"] == "1" -> { StirBeacon.stop(); return mapOf("ok" to "1") }; args["look"] == "1" -> return mapOf("levels" to StirBeacon.levels()); args["again"] == "1" -> { StirBeacon.again(); return mapOf("ok" to "1") } }
            return mapOf("sets" to StirBeacon.start(app, DeviceNames.label(DeviceNames.decode(MeshStore(app).nicknames)[from.id], from.name), StirMark.run(args["run"]) ?: throw IllegalArgumentException("no name for it"), args["n"]?.toIntOrNull()?.takeIf { it in 0..9 } ?: 0).toString()) }
        if (cmd == Cmd.TALK) { check(accepts()) { "it isn't taking anything from your devices" }; return TalkHub.get(app).receive(from.id, from.name, args) }
        if (cmd == Cmd.EYES) return EyeHelp.answer(from.name, args)
        if (cmd == Cmd.BUDDY) { check(accepts()) { "it isn't taking anything from your devices" }; return Travel.receive(app, from.id, from.name, args) }
        if (cmd == Cmd.CAM_FRAME || cmd == Cmd.RTC_OFFER || cmd == Cmd.RTC_ANSWER || cmd == Cmd.RTC_BYE || cmd == Cmd.CAM_FLIP || cmd == Cmd.CAM_QUALITY || cmd == Cmd.CAM_STOP) {
            // Every camera request goes through the gate: the camera must be on (armed on this phone by its owner), the asker on an allowed
            // network, and the request signed by a viewer key the owner approved. Only CAM_START below can turn it on, and only for viewers allowed to.
            val ok = when (val r = camera.gate(selfId).check(from.host, cmd, args)) {
                is ViewerGate.Result.Allow -> r
                is ViewerGate.Result.Refuse -> throw IllegalStateException(r.reason)
            }
            val key = ok.viewer.fingerprint; val name = ok.viewer.name; val a = ok.args
            return when (cmd) {
                Cmd.CAM_FRAME -> {
                    camera.noteViewer(key, name)
                    CamFrames.reply(camera.latest.get(), a["have"]?.toIntOrNull() ?: -1, a["part"]?.toIntOrNull() ?: 0, a["seq"]?.toIntOrNull() ?: -1)
                }
                Cmd.RTC_OFFER -> {
                    val whole = try { CameraRtc.calls.offerPiece(key, a) } catch (e: IllegalArgumentException) { throw IllegalStateException(e.message) }
                    if (whole != null) CameraRtc.accept(app, key, name, whole, camera.controller.status.value.config.policy, stillAllowed = { camera.grants.get(key)?.state == ViewerGrants.State.APPROVED })
                    if (whole != null) mapOf("ok" to "1", "complete" to "1") else mapOf("ok" to "1")
                }
                Cmd.RTC_ANSWER -> CameraRtc.calls.answerPiece(key, a["sid"].orEmpty(), a["part"]?.toIntOrNull() ?: 0)
                Cmd.CAM_QUALITY -> {
                    val q = CameraQuality.of(a["q"])
                    camera.controller.setQuality(q); notifyRemote("$name set this camera to ${q.label.substringBefore(" (")} quality"); mapOf("ok" to "1", "q" to q.name)
                }
                // Stopping is always allowed to an approved viewer (it only ever turns the camera off).
                Cmd.CAM_STOP -> { camera.disarm(); notifyRemote("$name stopped this camera"); mapOf("ok" to "1") }
                Cmd.CAM_FLIP -> {
                    val flip = CameraRtc.flip ?: throw IllegalStateException("this camera can't switch lenses")
                    flip(); notifyRemote("$name switched this camera's lens"); mapOf("ok" to "1")
                }
                else -> { CameraRtc.close(key); camera.activity.drop(key); mapOf("ok" to "1") }
            }
        }
        // Starting: only an approved viewer the owner allowed on this phone ("Can start this camera"). Everyone else is told to ask instead.
        if (cmd == Cmd.CAM_START) {
            val ok = when (val r = camera.gate(selfId).checkStart(from.host, args, camera::mayStart)) {
                is ViewerGate.Result.Allow -> r
                is ViewerGate.Result.Refuse -> throw IllegalStateException(r.reason)
            }
            if (camera.armed.value) return mapOf("ok" to "1", "state" to "on")
            val name = ok.viewer.name
            return when (startFor(ok.viewer.fingerprint)) {
                Start.STARTED -> { notifyRemote("$name started this camera"); mapOf("ok" to "1", "state" to "starting") }
                Start.NEEDS_OVERLAY -> {
                    askForCamera(name)
                    mapOf("ok" to "1", "state" to "asked", "why" to "Android needs \"Display over other apps\" turned on for Ultimate+ on that phone to start its camera from here. It got a notification instead.")
                }
                Start.FAILED -> throw IllegalStateException("that phone could not start its camera: open Ultimate+ there once and check the camera and notification permissions")
            }
        }
        // Asking only shows a notification that opens the camera screen here; the owner still taps Start. It never turns the camera on.
        if (cmd == Cmd.CAM_ASK) {
            if (camera.armed.value) return mapOf("ok" to "1", "state" to "on")
            if (asks.allow(from.id, System.currentTimeMillis())) {
                val who = DeviceNames.label(DeviceNames.decode(MeshStore(app).nicknames)[from.id], from.name)
                CamAsks.ask(who)  // the Mesh screen, if it is open, asks right there; the notification covers everywhere else
                askForCamera(who)
            }
            return mapOf("ok" to "1", "state" to "asked")
        }
        if (!lends()) throw IllegalStateException("this phone is not lending its sensors: turn on \"Lend this phone\" in Octopus Mesh there")
        return when (cmd) {
            Cmd.TORCH -> {
                val on = args["on"] == "1"
                // While this phone streams its camera, Android won't switch the flashlight the usual way: ask the running camera instead.
                val viaCamera = CameraRtc.torch
                if (viaCamera != null) viaCamera(on)?.let { throw IllegalStateException(it) }
                else {
                    val cm = app.getSystemService(android.hardware.camera2.CameraManager::class.java)
                    val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } ?: throw IllegalStateException("this device has no flashlight")
                    try { cm.setTorchMode(id, on) } catch (e: android.hardware.camera2.CameraAccessException) { throw IllegalStateException("the flashlight is busy: another app is using the camera") }
                }
                notifyRemote("${from.name} turned the flashlight ${if (args["on"] == "1") "on" else "off"}")
                mapOf("ok" to "1")
            }
            Cmd.RING -> {
                (app as UltimateApp).sendServer.actions.ring()
                notifyRemote("${from.name} is ringing this phone to find it")
                mapOf("ok" to "1")
            }
            Cmd.RING_STOP -> { (app as UltimateApp).sendServer.actions.stopRing(); mapOf("ok" to "1") }
            Cmd.SAY -> {
                val text = args["text"].orEmpty().trim().take(Cmd.SAY_MAX)
                if (text.isEmpty()) throw IllegalStateException("nothing to say")
                speak(text)
                notifyRemote("${from.name} said: $text")
                mapOf("ok" to "1")
            }
            Cmd.REC_START -> {
                if (recorder.running) throw IllegalStateException("this phone is already recording")
                recorder.start(args["rate"]?.toIntOrNull() ?: 50)?.let { throw IllegalStateException(it) }
                recordingFor = from.name
                senses().begin(SESSION, "mesh", "Recording motion for ${from.name}", sensitive = true) { stopRecording() }
                onChange()
                mapOf("state" to "recording", "gyro" to if (recorder.hasGyroscope) "1" else "0")
            }
            Cmd.REC_STOP -> { stopRecording(); status(final = true) }
            Cmd.REC_STATUS -> status(final = false)
            Cmd.REC_FETCH -> {
                val from0 = args["from"]?.toIntOrNull() ?: 0
                val log = recorder.log
                mapOf("rows" to log.rows.toString(), "from" to from0.toString(), "data" to log.encode(from0, MotionLog.CHUNK_ROWS))
            }
            Cmd.RANGE_ARM -> {
                if (rangeBusy) throw IllegalStateException("this phone is already measuring")
                if (!MeshProfiles.canRange(app)) throw IllegalStateException("this phone cannot play or hear the sound used")
                rangeBusy = true; rangeResult = null
                senses().begin(RANGE, "mesh", "Measuring distance for ${from.name}", sensitive = true) { }
                scope.launch {
                    try { rangeResult = ranger.run(PeerRange.Role.Callee) } finally { rangeBusy = false; senses().end(RANGE) }
                }
                mapOf("state" to "armed")
            }
            Cmd.WATCH_HEARD -> heard()
            Cmd.RANGE_PAIR -> {
                val to = args["to"] ?: throw IllegalArgumentException("no device named")
                if (pairBusy || rangeBusy) throw IllegalStateException("this phone is already measuring")
                pairBusy = true; pairResult = null
                senses().begin(PAIR, "mesh", "Measuring distances for ${from.name}'s device map", sensitive = true) { }
                scope.launch {
                    try {
                        pairResult = when (val r = rangeToPeer(to)) {
                            is MeshManager.Ranged.Ok -> mapOf("state" to "done", "metres" to r.metres.toString(), "good" to if (r.confidence == PeerRange.Confidence.Good) "1" else "0")
                            is MeshManager.Ranged.Failed -> mapOf("state" to "failed", "why" to r.why)
                        }
                    } finally { pairBusy = false; senses().end(PAIR) }
                }
                mapOf("state" to "started")
            }
            Cmd.RANGE_PAIR_RESULT -> pairResult ?: mapOf("state" to if (pairBusy) "pending" else "none")
            Cmd.RANGE_RESULT -> when (val r = rangeResult) {
                null -> mapOf("state" to if (rangeBusy) "pending" else "none")
                is PeerRanger.Outcome.Failed -> mapOf("state" to "failed", "why" to r.why)
                is PeerRanger.Outcome.Done -> mapOf("state" to "done") + encode(r.side)
            }
            else -> throw IllegalStateException("unknown command")
        }
    }

    /** This phone's view of the watch beacon, for [WhereAmI]: empty "dbm" when Spatial sensing is off or the watch is not heard. */
    fun heard(): Map<String, String> {
        val sp = (app as UltimateApp).spatial
        val st = sp.state.value
        return mapOf("running" to if (st.running) "1" else "0", "dbm" to (st.watchDbm?.toString() ?: ""),
            "age" to (if (st.watchHeardAt > 0) (System.currentTimeMillis() - st.watchHeardAt).toString() else ""),
            "touch" to sp.zones.touch.toString(), "arm" to sp.zones.arm.toString())
    }

    fun stopRecording() {
        recorder.stop(); recordingFor = null; senses().end(SESSION); onChange()
    }

    private fun senses() = (app as UltimateApp).senses

    /** Where the recording stands, with the repetition estimate over everything so far (cached, since it costs a little). */
    private fun status(final: Boolean): Map<String, String> {
        val log = recorder.log
        val summary = cache?.takeIf { !final && log.rows - it.first < 100 }?.second ?: run {
            val (t, a) = log.axes()
            RepCounter.analyze(t, a).also { cache = log.rows to it }
        }
        return buildMap {
            put("state", if (recorder.running) "recording" else "stopped")
            put("rows", log.rows.toString()); put("ms", log.durationMs.toString())
            put("reps", summary.reps.toString()); put("sets", summary.sets.size.toString())
            put("active", "%.1f".format(java.util.Locale.US, summary.activeSeconds)); put("rms", "%.2f".format(java.util.Locale.US, summary.rms))
            put("setsDetail", summary.sets.joinToString(";") { "%.1f:%.1f:%d:%.1f:%.2f".format(java.util.Locale.US, it.startS, it.endS, it.reps, it.perMinute, it.intensity) })
        }
    }

    private fun encode(s: PeerRange.Side) = mapOf(
        "ownPos" to s.own.position.toString(), "ownStr" to s.own.strength.toString(), "ownNoise" to s.own.noise.toString(),
        "otherPos" to s.other.position.toString(), "otherStr" to s.other.strength.toString(), "otherNoise" to s.other.noise.toString(),
    )

    companion object {
        const val SESSION = "mesh.record"
        const val RANGE = "mesh.range"
        const val PAIR = "mesh.pair"
        fun decodeSide(p: Map<String, String>): PeerRange.Side? = runCatching {
            PeerRange.Side(
                PeerRange.Detection(p.getValue("ownPos").toDouble(), p.getValue("ownStr").toDouble(), p.getValue("ownNoise").toDouble()),
                PeerRange.Detection(p.getValue("otherPos").toDouble(), p.getValue("otherStr").toDouble(), p.getValue("otherNoise").toDouble()),
            )
        }.getOrNull()
    }

    private var tts: android.speech.tts.TextToSpeech? = null

    /** Speaks [text] with the phone's own voice; the engine starts on first use and stays for the next message. */
    private fun speak(text: String) {
        val t = tts
        if (t != null) { t.speak(text, android.speech.tts.TextToSpeech.QUEUE_ADD, null, "mesh-say"); return }
        tts = android.speech.tts.TextToSpeech(app) { status -> if (status == android.speech.tts.TextToSpeech.SUCCESS) tts?.speak(text, android.speech.tts.TextToSpeech.QUEUE_ADD, null, "mesh-say") }
    }

    private enum class Start { STARTED, NEEDS_OVERLAY, FAILED }

    /** Starts camera mode for an allowed viewer: directly while Ultimate+ is in front, else through [CameraArmActivity] (Android allows that only with "Display over other apps"). */
    private fun startFor(fingerprint: String): Start {
        val mine = android.app.ActivityManager.RunningAppProcessInfo().also { android.app.ActivityManager.getMyMemoryState(it) }
        if (mine.importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) return if (camera.arm()) Start.STARTED else Start.FAILED
        if (!android.provider.Settings.canDrawOverlays(app)) return Start.NEEDS_OVERLAY
        return runCatching {
            app.startActivity(android.content.Intent(app, CameraArmActivity::class.java).putExtra(CameraArmActivity.EXTRA_VIEWER, fingerprint)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION))
        }.fold({ Start.STARTED }, { Start.FAILED })
    }

    /** Every action another device takes here is shown on this one too, so nothing is done to a phone without its owner seeing. */
    private val asks = RemoteMath.AskLimiter()

    /** "Z Flip6 wants to see this phone's camera": tapping it opens Octopus Mesh's camera screen, where the owner can tap Start. */
    private fun askForCamera(who: String) = runCatching {
        val nm = app.getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(android.app.NotificationChannel("mesh-ask", "Camera requests from your devices", android.app.NotificationManager.IMPORTANCE_HIGH))
        val open = android.content.Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "mesh")
            .putExtra(MainActivity.EXTRA_SOURCE, "camera").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = android.app.PendingIntent.getActivity(app, 52_100, open, android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(52_100, androidx.core.app.NotificationCompat.Builder(app, "mesh-ask").setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("$who wants to see this camera").setContentText("Tap to open the camera screen, then Start camera.")
            .setContentIntent(pi).setAutoCancel(true).setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH).build())
    }

    private fun notifyRemote(text: String) = runCatching {
        val nm = app.getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(android.app.NotificationChannel("mesh-remote", "Your devices", android.app.NotificationManager.IMPORTANCE_LOW))
        nm.notify((System.currentTimeMillis() % 10_000).toInt() + 52_000, androidx.core.app.NotificationCompat.Builder(app, "mesh-remote").setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Octopus Mesh").setContentText(text).setAutoCancel(true).build())
    }
}
