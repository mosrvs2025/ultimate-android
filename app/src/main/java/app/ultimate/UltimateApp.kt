package app.ultimate

import kotlinx.coroutines.launch
import android.app.Application
import app.ultimate.studio.StudioManager
import app.ultimate.studio.StudioTool
import app.ultimate.sound.SoundTool
import app.ultimate.audio.AudioTool
import app.ultimate.audio.engine.AudioManager
import app.ultimate.audio.engine.AudioStore
import app.ultimate.core.Tool
import app.ultimate.core.WorkHub
import app.ultimate.home.Shell
import app.ultimate.pluck.PluckTool
import app.ultimate.pluck.engine.AppRepository
import app.ultimate.pluck.engine.ExtractManager
import app.ultimate.pluck.engine.HistoryStore
import app.ultimate.pluck.engine.ReplacementStore
import app.ultimate.pluck.engine.ScanStore
import app.ultimate.squeeze.SqueezeTool
import app.ultimate.traffic.TrafficTool
import app.ultimate.traffic.engine.TrafficManager
import app.ultimate.squeeze.engine.CompressionManager
import app.ultimate.squeeze.engine.DeviceCodecs
import app.ultimate.squeeze.engine.LibraryStore

/**
 * Wires the tools together. To add a tool: give it a package, implement [Tool], build its services here,
 * register any background work with [work], and add it to [tools].
 */
class UltimateApp : Application(), androidx.work.Configuration.Provider {
    /** Used if WorkManager's own startup hasn't run yet (it normally has), so background work never finds it missing. */
    override val workManagerConfiguration: androidx.work.Configuration get() = androidx.work.Configuration.Builder().build()

    val work: WorkHub by lazy { WorkHub(this) }
    val backup by lazy { app.ultimate.backup.Backup(this, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE) }
    val habits: app.ultimate.context.HabitStore by lazy { app.ultimate.context.HabitStore(this) }
    val insights: app.ultimate.insights.InsightsStore by lazy { app.ultimate.insights.InsightsStore(this, BuildConfig.VERSION_NAME) }
    val shell: Shell by lazy { Shell(tools, insights) }
    /** The two tools on the bottom bar beside Home (see [app.ultimate.home.BottomTabs]). */
    val bottomTabs by lazy { app.ultimate.home.BottomTabsStore(this, tools.map { it.id }) }

    // Squeeze
    val capabilities by lazy { DeviceCodecs.detect() }
    val squeezeLibrary: LibraryStore by lazy { LibraryStore(this) }
    val squeezeManager: CompressionManager by lazy { CompressionManager(this, squeezeLibrary, work) }

    // Pluck
    val pluckRepository: AppRepository by lazy { AppRepository(this) }
    val pluckHistory: HistoryStore by lazy { HistoryStore(this) }
    val pluckScans: ScanStore by lazy { ScanStore(this) }
    val lanManager by lazy { app.ultimate.lan.LanManager(this) }
    val checkupManager by lazy { app.ultimate.checkup.engine.CheckupManager(this) }
    val tuneManager by lazy { app.ultimate.tune.TuneManager(this) }
    val identitiesManager by lazy { app.ultimate.identities.IdentityManager(this) }
    val pluckReplacements: ReplacementStore by lazy { ReplacementStore(this) }
    val pluckManager: ExtractManager by lazy { ExtractManager(this, pluckHistory, work) }
    val declutterKept: app.ultimate.declutter.KeptAppsStore by lazy { app.ultimate.declutter.KeptAppsStore(this) }
    val youJournal: app.ultimate.health.YouJournalStore by lazy { app.ultimate.health.YouJournalStore(this) }
    val youSupportPrefs: app.ultimate.health.SupportCardPrefs by lazy { app.ultimate.health.SupportCardPrefs(this) }
    val youLock: app.ultimate.health.YouLockManager by lazy { app.ultimate.health.YouLockManager(this) }

    // Video to audio
    val audioStore: AudioStore by lazy { AudioStore(this) }
    val audioManager: AudioManager by lazy { AudioManager(this, audioStore, work) }

    /** The tools this edition ships, in Home order. The flags are compile-time constants, so R8 removes tools that are off. */
    // Traffic inspector (only in editions that include it and the internet permission it needs)
    val trafficManager: TrafficManager by lazy { TrafficManager(this) }

    val studioManager: StudioManager by lazy { StudioManager(this, work) }
    val recorder by lazy { app.ultimate.recorder.RecorderManager(this) }
    val photos by lazy { app.ultimate.photos.PhotoManager(this, work) }
    val automations by lazy { app.ultimate.recipes.Automations(this) }
    val recipes by lazy { app.ultimate.recipes.RecipeRunner(this) }
    /** True while Ultimate itself is on screen: the floating orb steps aside, since the jump bubble does its job there. */
    val inApp = kotlinx.coroutines.flow.MutableStateFlow(false)
    val focus by lazy { app.ultimate.focus.FocusStore(this) }
    val notificationLog by lazy { app.ultimate.inbox.NotificationLog(this) }
    val clips by lazy { app.ultimate.clips.ClipStore(this) }
    val rules by lazy { app.ultimate.rules.RuleEngine(this) }
    /** The shared senses bus and the list of live sessions, each with Stop. */
    val senses = app.ultimate.core.Senses()
    /** Spatial sensing (Wi-Fi, the watch's beacon, steps and heading), only while it's been started. */
    val spatial by lazy { app.ultimate.spatial.SpatialEngine(this, senses) }
    /** Local AI (Cactus Needle) in the editions that include it; null elsewhere. */
    val localAi: app.ultimate.ai.LocalAi? by lazy { if (BuildConfig.HAS_LOCAL_AI) app.ultimate.ai.LocalAi(this) else null }
    val terminal by lazy { app.ultimate.terminal.TerminalManager(this) }
    val sendServer by lazy { app.ultimate.send.SendServer(this) }
    val transcripts by lazy { app.ultimate.speech.TranscriptStore(this) }
    val prompter by lazy { app.ultimate.prompter.PrompterStore(this) }

    val tools: List<Tool> by lazy {
        buildList {
            // The home screen needs to list every app, which only the two full editions may do.
            if (BuildConfig.FLAVOR == "ultimateplus" || BuildConfig.FLAVOR == "ultimate") add(app.ultimate.launcher.LauncherTool(this@UltimateApp))
            // Your work hours from the phone's calendar, for the launcher's Schedule card.
            if (BuildConfig.FLAVOR == "ultimateplus" || BuildConfig.FLAVOR == "ultimate") add(app.ultimate.schedule.ScheduleTool())
            if (BuildConfig.HAS_ORB) add(app.ultimate.shift.ShiftTool())
            if (BuildConfig.HAS_ORB) add(app.ultimate.capture.CaptureTool())
            if (BuildConfig.HAS_ORB) runCatching { add(Class.forName("app.ultimate.paper.PaperTool").getConstructor().newInstance() as Tool) }
            if (BuildConfig.HAS_ORB) runCatching { add(Class.forName("app.ultimate.cutout.CutTool").getConstructor().newInstance() as Tool) }
            if (BuildConfig.HAS_ORB) runCatching { add(Class.forName("app.ultimate.retouch.PhotoEditTool").getConstructor().newInstance() as Tool) }
            if (BuildConfig.HAS_ORB) runCatching { add(Class.forName("app.ultimate.gif.GifTool").getConstructor().newInstance() as Tool) }
            if (BuildConfig.HAS_ORB) runCatching { add(Class.forName("app.ultimate.models.ModelsTool").getConstructor().newInstance() as Tool) }
            if (BuildConfig.HAS_ORB) runCatching { add(Class.forName("app.ultimate.qr.QrTool").getConstructor().newInstance() as Tool) }
            if (BuildConfig.HAS_ORB) runCatching { add(Class.forName("app.ultimate.pitch.PitchTool").getConstructor().newInstance() as Tool) }
            if (BuildConfig.FLAVOR == "ultimateplus") runCatching { add(Class.forName("app.ultimate.stir.StirTool").getConstructor().newInstance() as Tool) }
            if (BuildConfig.HAS_ORB) runCatching { add(Class.forName("app.ultimate.inlight.LightTool").getConstructor().newInstance() as Tool) }
            if (BuildConfig.HAS_ORB) runCatching { app.ultimate.speech.Ears.engine = Class.forName("app.ultimate.speech.TinyEars").getConstructor().newInstance() as app.ultimate.speech.Ears.Engine }
            if (BuildConfig.HAS_ORB) runCatching { add(Class.forName("app.ultimate.morse.MorseTool").getConstructor().newInstance() as Tool) }
            if (BuildConfig.FLAVOR == "ultimateplus") runCatching { add(Class.forName("app.ultimate.talk.WalkieTool").getConstructor(UltimateApp::class.java).newInstance(this@UltimateApp) as Tool) }
            if (BuildConfig.HAS_ORB) runCatching { add(Class.forName("app.ultimate.plate.PlateTool").getConstructor().newInstance() as Tool) }
            if (BuildConfig.HAS_ORB) runCatching { add(Class.forName("app.ultimate.skate.SkateTool").getConstructor().newInstance() as Tool) }
            if (BuildConfig.HAS_ORB) runCatching { add(Class.forName("app.ultimate.strings.StringsTool").getConstructor().newInstance() as Tool) }
            if (BuildConfig.FLAVOR == "ultimateplus") runCatching { add(Class.forName("app.ultimate.fix.FixTool").getConstructor().newInstance() as Tool) }
            if (BuildConfig.FLAVOR == "ultimateplus") runCatching { add(Class.forName("app.ultimate.karaoke.KaraokeTool").getConstructor().newInstance() as Tool) }
            if (BuildConfig.HAS_ORB) add(app.ultimate.board.BoardTool())
            if (BuildConfig.HAS_ORB) add(app.ultimate.lanefall.LanefallTool())
            if (BuildConfig.HAS_ORB) add(app.ultimate.keeps.KeepsTool())
            if (BuildConfig.HAS_ORB) add(app.ultimate.journal.JournalTool())
            if (BuildConfig.HAS_ORB && BuildConfig.HAS_STUDIO) add(app.ultimate.episode.EpisodeTool())
            if (BuildConfig.HAS_ORB) add(app.ultimate.frame.FrameTool())
            if (BuildConfig.HAS_ORB) add(app.ultimate.backup.BackupTool())
            if (BuildConfig.FLAVOR == "ultimateplus") add(Class.forName("app.ultimate.whisper.WhisperTool").getConstructor(UltimateApp::class.java).newInstance(this@UltimateApp) as Tool)
            if (BuildConfig.FLAVOR == "ultimateplus") add(Class.forName("app.ultimate.room.RoomEyesTool").getConstructor(UltimateApp::class.java).newInstance(this@UltimateApp) as Tool)
            if (BuildConfig.FLAVOR == "ultimateplus") add(Class.forName("app.ultimate.watch.WatchTool").getConstructor(UltimateApp::class.java).newInstance(this@UltimateApp) as Tool)
            if (BuildConfig.FLAVOR == "ultimateplus") runCatching { add(Class.forName("app.ultimate.room.RoomScanTool").getConstructor(UltimateApp::class.java).newInstance(this@UltimateApp) as Tool) }
            if (BuildConfig.FLAVOR == "ultimateplus") runCatching { add(Class.forName("app.ultimate.movement.MovementTool").getConstructor(UltimateApp::class.java).newInstance(this@UltimateApp) as Tool) }
            if (BuildConfig.FLAVOR == "ultimateplus") runCatching { add(Class.forName("app.ultimate.blades.BladesTool").getConstructor().newInstance() as Tool) }
            if (BuildConfig.FLAVOR == "ultimateplus") runCatching { add(Class.forName("app.ultimate.sessions.SessionTool").getConstructor().newInstance() as Tool) }
            if (BuildConfig.FLAVOR == "ultimateplus") runCatching { add(Class.forName("app.ultimate.glass.GlassTool").getConstructor().newInstance() as Tool) }
            if (BuildConfig.FLAVOR == "ultimateplus") runCatching { add(Class.forName("app.ultimate.spheres.SpheresTool").getConstructor(android.content.Context::class.java).newInstance(this@UltimateApp) as Tool) }
            if (BuildConfig.FLAVOR == "ultimateplus") runCatching { add(Class.forName("app.ultimate.worldscan.WorldScanTool").getConstructor(UltimateApp::class.java).newInstance(this@UltimateApp) as Tool) }
            if (BuildConfig.FLAVOR == "ultimateplus") runCatching { add(Class.forName("app.ultimate.social.FriendsTool").getConstructor(android.content.Context::class.java).newInstance(this@UltimateApp) as Tool) }
            if (BuildConfig.FLAVOR == "ultimateplus") runCatching { add(Class.forName("app.ultimate.hid.HidTool").getConstructor(android.content.Context::class.java).newInstance(this@UltimateApp) as Tool) }
            if (BuildConfig.FLAVOR == "ultimateplus") add(Class.forName("app.ultimate.mesh.MeshTool").getConstructor(android.content.Context::class.java).newInstance(this@UltimateApp) as Tool)
            if (BuildConfig.FLAVOR == "ultimateplus") add(Class.forName("app.ultimate.ssh.SshTool").getConstructor(android.content.Context::class.java).newInstance(this@UltimateApp) as Tool)
            if (BuildConfig.FLAVOR == "ultimateplus") add(Class.forName("app.ultimate.sshclient.HostsTool").getConstructor(android.content.Context::class.java).newInstance(this@UltimateApp) as Tool)
            if (BuildConfig.HAS_CHECKUP) add(app.ultimate.checkup.CheckupTool(checkupManager))
            if (BuildConfig.HAS_CHECKUP) add(app.ultimate.tune.TuneTool(tuneManager))
            if (BuildConfig.HAS_STUDIO) add(StudioTool(studioManager))
            if (BuildConfig.HAS_RECORDER) add(app.ultimate.recorder.RecorderTool(recorder))
            if (BuildConfig.HAS_PHOTOS) add(app.ultimate.photos.PhotosTool(photos))
            if (BuildConfig.HAS_PROMPTER) add(app.ultimate.prompter.PrompterTool(prompter))
            if (BuildConfig.HAS_RECORDER) add(app.ultimate.recipes.RecipesTool(this@UltimateApp))
            if (BuildConfig.HAS_SQUEEZE) add(SqueezeTool(this@UltimateApp))
            if (BuildConfig.HAS_AUDIO) add(AudioTool(this@UltimateApp))
            if (BuildConfig.HAS_AUDIO) add(app.ultimate.audio.edit.AudioEditorTool(this@UltimateApp))
            if (BuildConfig.HAS_PLUCK) add(PluckTool(this@UltimateApp))
            if (BuildConfig.HAS_SOUND) add(SoundTool(this@UltimateApp))
            if (BuildConfig.HAS_SOUND && BuildConfig.HAS_RULES) add(app.ultimate.echo.EchoTool(this@UltimateApp))
            if (BuildConfig.HAS_SOUND) add(app.ultimate.ruler.RulerTool())
            // Camera-assisted Echo calibration ships only in the full editions (src/vision, with MediaPipe).
            if (BuildConfig.HAS_SOUND) runCatching { add(Class.forName("app.ultimate.vision.AirTool").getConstructor(UltimateApp::class.java).newInstance(this@UltimateApp) as Tool) }
            if (BuildConfig.HAS_SOUND) add(app.ultimate.spatial.SpatialTool(this@UltimateApp))
            // The Health screen counts workouts from the camera where this build has body tracking.
            if (BuildConfig.HAS_SOUND) runCatching { Class.forName("app.ultimate.vision.WorkoutCameraInstall") }
            if (BuildConfig.HAS_SOUND) runCatching { add(Class.forName("app.ultimate.vision.PlaygroundTool").getConstructor(UltimateApp::class.java).newInstance(this@UltimateApp) as Tool) }
            // A 3D hologram on the half-folded phone; eye tracking needs MediaPipe, so it ships with src/vision only.
            if (BuildConfig.HAS_SOUND) runCatching { add(Class.forName("app.ultimate.vision.HologramTool").getConstructor(UltimateApp::class.java).newInstance(this@UltimateApp) as Tool) }
            if (BuildConfig.FLAVOR == "ultimateplus" || BuildConfig.FLAVOR == "ultimate") runCatching {
                add(Class.forName("app.ultimate.drive.BlueprintTool").getConstructor(UltimateApp::class.java).newInstance(this@UltimateApp) as Tool)
            }
            // Drive mode and the dash cam: the camera, GPS and your car's Bluetooth, so only the two full editions (src/vision).
            if (BuildConfig.FLAVOR == "ultimateplus" || BuildConfig.FLAVOR == "ultimate") runCatching { add(Class.forName("app.ultimate.drive.DriveTool").getConstructor(UltimateApp::class.java).newInstance(this@UltimateApp) as Tool) }
            if (BuildConfig.HAS_SOUND) runCatching { add(Class.forName("app.ultimate.vision.HandCalibrationTool").getConstructor(UltimateApp::class.java).newInstance(this@UltimateApp) as Tool) }
            if (BuildConfig.HAS_SOUND) runCatching { add(Class.forName("app.ultimate.vision.TeachEchoTool").getConstructor(UltimateApp::class.java).newInstance(this@UltimateApp) as Tool) }
            if (BuildConfig.HAS_TRAFFIC) add(TrafficTool(this@UltimateApp))
            if (BuildConfig.HAS_NETWORK) add(app.ultimate.lan.LanTool(lanManager))
            if (BuildConfig.HAS_SEND) add(app.ultimate.send.SendTool(sendServer))
            if (BuildConfig.HAS_FILES) add(app.ultimate.files.FilesTool(this@UltimateApp))
            if (BuildConfig.HAS_INBOX) add(app.ultimate.inbox.InboxTool(this@UltimateApp))
            if (BuildConfig.HAS_CLIPS) add(app.ultimate.clips.ClipsTool(clips))
            if (BuildConfig.HAS_FILES) add(app.ultimate.files.CleanupTool(this@UltimateApp))
            if (BuildConfig.HAS_PLUCK && BuildConfig.HAS_FILES) add(app.ultimate.declutter.DeclutterTool(this@UltimateApp))
            if (BuildConfig.HAS_FILES) add(app.ultimate.storage.StorageTool(this@UltimateApp))
            if (BuildConfig.HAS_TERMINAL) add(app.ultimate.terminal.TerminalTool(this@UltimateApp, terminal))
            if (BuildConfig.HAS_ORB) add(app.ultimate.orb.OrbTool())
            if (BuildConfig.HAS_ORB) add(app.ultimate.glow.GlowTool())
            if (BuildConfig.HAS_ORB) add(app.ultimate.keys.KeysTool())
            if (BuildConfig.HAS_RULES) add(app.ultimate.rules.RulesTool(this@UltimateApp))
            if (BuildConfig.HAS_FOCUS) add(app.ultimate.focus.FocusTool(this@UltimateApp))
            // You: your days, your patterns and what your phone knows (Timeline and Footprint together).
            if (BuildConfig.HAS_INBOX || BuildConfig.HAS_CLIPS || BuildConfig.HAS_FOOTPRINT || BuildConfig.HAS_FOCUS) add(app.ultimate.timeline.YouTool(this@UltimateApp))
            if (BuildConfig.HAS_FOOTPRINT) add(app.ultimate.health.HealthTool(this@UltimateApp))
            if (BuildConfig.HAS_SOUND) add(app.ultimate.senselab.GestureStudioTool(this@UltimateApp))
            if (BuildConfig.HAS_SCREENTIME) add(app.ultimate.screentime.ScreenTimeTool(this@UltimateApp))
            if (BuildConfig.HAS_SENSORS) add(app.ultimate.sensors.SensorsTool((getSystemService(SENSOR_SERVICE) as android.hardware.SensorManager).getSensorList(android.hardware.Sensor.TYPE_ALL).size))
            if (BuildConfig.HAS_SENSORS) add(app.ultimate.identities.IdentitiesTool(identitiesManager))
        }
    }

    override fun onCreate() {
        super.onCreate()
        // A backup being put back goes in before anything has read what it replaces.
        if (getProcessName() == packageName) { backup.start(); app.ultimate.launcher.People.guard(this) }
        app.ultimate.orb.Called.load(this)
        // Quiet for the night never outlasts the night.
        if (app.ultimate.BuildConfig.HAS_ORB && getProcessName() == packageName) runCatching { app.ultimate.orb.NightQuiet.check(this) }
        insights.installCrashCatcher()
        insights.onEntered = { habits.record(it) }
        insights.since
        // Errors the tools show on screen go into the usage report too, so "it didn't work" comes with a reason.
        val watch = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
        fun follow(tool: String, flow: kotlinx.coroutines.flow.Flow<String?>) = watch.launch { flow.collect { if (!it.isNullOrBlank()) insights.problem(tool, it) } }
        // Android keeps screen time for about a week, so each finished day's minutes are written down while they are still there.
        if (BuildConfig.HAS_ORB && getProcessName() == packageName) watch.launch(kotlinx.coroutines.Dispatchers.IO) { while (true) { kotlinx.coroutines.delay(40_000); runCatching { app.ultimate.alfie.ScreenDays.note(this@UltimateApp) }; kotlinx.coroutines.delay(6 * 3_600_000L) } }
        if (BuildConfig.HAS_STUDIO) follow("Studio", studioManager.error)
        if (BuildConfig.HAS_RECORDER) follow("Recorder", recorder.error)
        if (BuildConfig.HAS_SEND) follow("Send to computer", kotlinx.coroutines.flow.flow { sendServer.state.collect { emit(it.error) } })
        // A content trigger fires once, so it is re-armed at every start in case the last one was used up while the app was away.
        automations.watchScreenRecordings()
        // Everything sensed is offered to Automations: the modules never need to know who listens.
        if (BuildConfig.HAS_RULES) watch.launch { senses.signals.collect { s -> rules.fire(app.ultimate.rules.Event.Sensed(s.key, s.label)) } }
        // Drive tells the bus too, so rules can react to your car and the dash cam.
        app.ultimate.drive.DriveSignal.onChange = { k ->
            senses.publish(app.ultimate.core.Signal("drive", k, when (k) {
                "car_on" -> "Your car connected"; "car_off" -> "Your car disconnected"; "dash_on" -> "The dash cam started"; else -> "The dash cam stopped"
            }))
        }
        // Spatial gestures: bring the watch close to open the Orb, move it away to close it (when turned on in Spatial).
        watch.launch {
            senses.signals.collect { s ->
                if (s.source != "spatial" || !getSharedPreferences("spatial", MODE_PRIVATE).getBoolean("watch_orb", false)) return@collect
                when (s.kind) {
                    "watch_near" -> runCatching { startService(android.content.Intent(this@UltimateApp, app.ultimate.orb.OrbService::class.java).setAction(app.ultimate.orb.OrbService.BLOOM)) }
                    "watch_far", "watch_gone" -> runCatching { startService(android.content.Intent(this@UltimateApp, app.ultimate.orb.OrbService::class.java).setAction(app.ultimate.orb.OrbService.CLOSE)) }
                }
            }
        }
        // The watch's heart rate becomes moments rules can use: staying high, then calming down.
        watch.launch {
            val hw = app.ultimate.health.HeartWatch()
            app.ultimate.health.LiveHeart.bpm.collect { v ->
                val (bpm, at) = v ?: return@collect
                hw.feed(bpm, at)?.let { k -> senses.publish(app.ultimate.core.Signal("body", k, if (k == "heart_high") "Your heart rate has stayed high ($bpm)" else "Your heart rate has calmed down ($bpm)")) }
            }
        }
        // Long-press menu on the app icon, and the widget's line of what was last sensed.
        if (BuildConfig.HAS_SOUND) {
            app.ultimate.home.QuickActions.publishShortcuts(this, tools.map { it.id }.toSet())
            watch.launch { senses.signals.collect { s -> app.ultimate.home.QuickActionsWidget.show(this@UltimateApp, s.label) } }
        }
        if (BuildConfig.HAS_FILES) { app.ultimate.files.UpdateWatcher.arm(this); app.ultimate.files.UpdateLook.arm(this) }
        if (BuildConfig.HAS_FOOTPRINT) app.ultimate.footprint.StepSampler.schedule(this)
        // Plug/unplug are heard only while this process lives (Android 8+ never delivers them to manifest receivers).
        if (BuildConfig.HAS_FOOTPRINT || BuildConfig.HAS_CHECKUP) app.ultimate.timeline.ChargeReceiver.register(this)
        if (BuildConfig.HAS_ORB) app.ultimate.glow.GlowShow.start(this)
        if (BuildConfig.HAS_ORB) app.ultimate.shift.ShiftKeeper.start(this)
        // A focus session that was running when the phone restarted (or Ultimate was closed) picks up where it was.
        if (BuildConfig.HAS_FOCUS && focus.current.value != null) app.ultimate.focus.FocusService.start(this)
        if (BuildConfig.HAS_RULES) {
            // Copies the rules did themselves are not offered back to the rules, so a rule can never trigger itself.
            if (BuildConfig.HAS_CLIPS) clips.onAdded = { text, source -> if (source != "Rules") rules.fire(app.ultimate.rules.Event.Copied(text)) }
            rules.sync()
        }
        // Every manager must be registered before the first background job starts, so the one service watches them all.
        if (BuildConfig.HAS_SQUEEZE) work.register(squeezeManager)
        if (BuildConfig.HAS_PLUCK) work.register(pluckManager)
        if (BuildConfig.HAS_AUDIO) work.register(audioManager)
        if (BuildConfig.HAS_TRAFFIC) work.register(trafficManager)
        if (BuildConfig.HAS_STUDIO) work.register(studioManager)
        if (BuildConfig.HAS_CHECKUP) work.register(checkupManager)
        if (BuildConfig.HAS_PHOTOS) work.register(photos)
    }
}

