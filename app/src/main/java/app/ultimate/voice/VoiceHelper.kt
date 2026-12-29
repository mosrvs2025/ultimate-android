package app.ultimate.voice

import app.ultimate.launcher.goSpaceFromAfar
import app.ultimate.launcher.SpaceMath
import app.ultimate.launcher.LauncherRepo
import app.ultimate.weather.WeatherStore
import app.ultimate.weather.WeatherTalk
import app.ultimate.keeps.KeepTalk
import app.ultimate.make.Found
import app.ultimate.make.Chain
import app.ultimate.make.ChainEnd
import app.ultimate.make.ChainTalk
import app.ultimate.make.Made
import app.ultimate.make.Make
import app.ultimate.make.Stuff
import app.ultimate.audio.engine.HushNets
import app.ultimate.make.MakeDo
import app.ultimate.make.MakeOf
import app.ultimate.make.MakeTalk
import app.ultimate.make.Maker
import app.ultimate.frame.FrameActivity
import app.ultimate.keeps.Keeps
import app.ultimate.shift.Hours
import app.ultimate.shift.Job
import app.ultimate.shift.ShiftKeeper
import app.ultimate.shift.ShiftMath
import app.ultimate.shift.ShiftTalk
import app.ultimate.shift.Shifts
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import android.text.format.DateFormat
import app.ultimate.alfie.AppTalk
import app.ultimate.alfie.LinkMemory
import app.ultimate.alfie.Conversation
import app.ultimate.alfie.Known
import app.ultimate.alfie.Notes
import app.ultimate.alfie.NotesReader
import app.ultimate.alfie.LocalChat
import app.ultimate.lens.Lens
import app.ultimate.BuildConfig
import app.ultimate.MainActivity
import app.ultimate.home.Changelog
import app.ultimate.UltimateApp
import app.ultimate.ask.AskKind
import app.ultimate.ask.AskName
import app.ultimate.ask.AskNeed
import app.ultimate.ask.AskQuery
import app.ultimate.ask.AskRow
import app.ultimate.ask.PhoneControl
import app.ultimate.ask.Quick
import app.ultimate.drive.DriveNav
import app.ultimate.capture.Capture
import app.ultimate.capture.Rewind
import app.ultimate.capture.Mode
import app.ultimate.drive.DriveSignal
import app.ultimate.drive.MusicApp
import app.ultimate.drive.NavApp
import app.ultimate.edge.EdgeControls
import app.ultimate.launcher.AI_APPS
import app.ultimate.launcher.AskState
import app.ultimate.launcher.HomeNotes
import app.ultimate.launcher.SceneReader
import app.ultimate.launcher.runQuick
import app.ultimate.launcher.startMusic
import app.ultimate.orb.Again
import app.ultimate.orb.Buddy
import app.ultimate.orb.Called
import app.ultimate.orb.Dress
import app.ultimate.orb.DressTalk
import app.ultimate.orb.Fresh
import app.ultimate.orb.NightActivity
import app.ultimate.orb.OrbService
import app.ultimate.mesh.DeviceFling
import app.ultimate.orb.Travel
import app.ultimate.orb.RemindWhen
import app.ultimate.orb.Reminders
import app.ultimate.inbox.Cheers
import app.ultimate.journal.JournalStore
import app.ultimate.orb.CheerNews
import app.ultimate.orb.Tries
import app.ultimate.orb.TryState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Date
import app.ultimate.insights.AlfieLog

/**
 * What came of a request. [title] and [detail] are shown and, unless [spoken] says otherwise, said. [done]: it happened, so the pop-up can
 * go away by itself. [act] is run after the words are up, for things that open another screen.
 * [pass]: the phone has no answer, so an AI app is the next step.
 */
class VoiceReply(val title: String, val detail: String = "", val rows: List<AskRow> = emptyList(), val need: AskNeed? = null, val spoken: String? = null, val done: Boolean = false, val pass: Boolean = false, val act: (() -> Unit)? = null)

/** Does what was asked, on this phone. It says what happened, and says so when it can't. */
class VoiceHelper(private val app: UltimateApp, private val repo: LauncherRepo) {
    private val hidden get() = repo.settings.value.hidden
    private val names get() = repo.apps.value.filter { it.pkg !in hidden }.map { AskName(it.pkg, it.label) }
    private val ask by lazy { AskState(app, hidden) }
    /** What was playing when you started talking; it is paused while you talk. */
    var playing: MediaController? = null

    fun look() { playing = SceneReader.sessions(app).let { all -> all.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: all.firstOrNull() } }
    private fun label(pkg: String) = repo.apps.value.firstOrNull { it.pkg == pkg }?.label ?: pkg
    private fun open(i: Intent): Boolean = runCatching { app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    private fun tool(id: String, source: String? = null) = open(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_TOOL, id).putExtra(MainActivity.EXTRA_SOURCE, source))
    private fun has(id: String) = app.tools.any { it.id == id }

    /** The last few turns of a chat with Alfie: in memory only, gone after five quiet minutes. */
    private val history = Conversation().also { it.looked = { l -> found.value = l.map(::row) } }
    /** What the phone found for a question, there before he has the words. */
    val found = kotlinx.coroutines.flow.MutableStateFlow<List<AskRow>>(emptyList())
    private fun row(n: app.ultimate.alfie.Note) = AskRow(n.text.replaceFirstChar { it.uppercase() }, "From ${n.kind.label}", null) { NotesReader.open(app, n.kind) }
    /** What he took your last words for, in a word, for the report. */
    var took = ""; private set
    /** He gets ready while you talk. */
    fun wake() { LocalChat.engine?.wake(app, history) }
    /** Which saved chat this talk is, or 0 when nothing was said yet. */
    val chatId get() = history.id
    /** Goes on where you were, typed or spoken. */
    internal fun goOn(c: app.ultimate.alfie.Chat) = history.resume(c, android.os.SystemClock.elapsedRealtime())

    /** The likeliest of what the recogniser heard: the first one that is something to do, else the first. */
    fun understand(heard: List<String>): Say {
        // "Who liked my video" and "chat about…" are for answering, not songs or apps.
        heard.firstOrNull()?.takeIf { BuildConfig.HAS_LOCAL_AI }?.let(Known::read)?.let { return Say.Fact(it) }
        heard.firstOrNull()?.takeIf { Cheers.asks(it) || Conversation.direct(it) }?.let { return Say.Question(it) }
        val p = VoiceParser(names); val all = heard.map(p::parse)
        return all.firstOrNull() .takeIf { it !is Say.Question } ?: all.drop(1).firstOrNull { it is Say.Play && it.app != null || it is Say.Open || it is Say.Dash || it is Say.Media } ?: all.firstOrNull() ?: Say.Stop
    }

    /** You ask from your watch and the phone may be in your pocket: answers, notes, reminders and music, and nothing that opens or calls. Also for what his brain makes of your words. */
    var afar = false
    /** Whether he may change your home from here. The watch needs its switch for that. */
    var mayStep: () -> Boolean = { true }
    suspend fun run(s: Say): VoiceReply = if (afar && !FromAfar.fits(s)) VoiceReply("That one needs your phone") else does(s)
    private fun name(s: Say) = when (s) { is Say.Question -> "a question"; is Say.Go -> "directions"; is Say.Open -> "opening an app"; is Say.Play, is Say.Media, is Say.Volume -> "music"; is Say.Call -> "a call"; is Say.Film -> "recording"; is Say.Remind, is Say.Note, is Say.Journal -> "something to keep"; is Say.Control -> "a switch"; else -> "a command" }
    private suspend fun does(s: Say): VoiceReply { took = if (routed) "a guess at ${name(s)}" else name(s); return act(s) }
    private suspend fun act(s: Say): VoiceReply = when (s) {
        is Say.Play -> play(s)
        is Say.Media -> media(s.key)
        is Say.Volume -> { val a = app.getSystemService(AudioManager::class.java); repeat(kotlin.math.abs(s.steps)) { runCatching { a.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (s.steps > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0) } }
            VoiceReply("Volume ${(EdgeControls.volume(app) * 100).toInt()}%", spoken = "", done = true) }
        is Say.Go -> go(s)
        is Say.Open -> VoiceReply("Opening ${s.app.label}", done = true) { if (!repo.launch(s.app.id)) app.packageManager.getLaunchIntentForPackage(s.app.id)?.let(::open) }
        is Say.Control -> control(s.quick)
        is Say.Note -> if (HomeNotes.get(app).add(s.text) != null) VoiceReply("Noted", s.text, done = true) else VoiceReply("I couldn't keep that note")
        is Say.Remind -> remind(s)
        Say.Reminders -> reminders()
        is Say.Call -> call(s.who)
        is Say.Dash -> dash(s.what)
        is Say.Tell -> tell(s.what)
        is Say.Buddy -> buddy(s.show)
        is Say.Hop -> hop(s.to)
        is Say.Fact -> { Known.keep(app, Known.add(Known.all(app), s.text)); VoiceReply("Got it, I'll remember", s.text, listOf(AskRow("What I know about you", "") { openChat("") }), spoken = "Got it, I'll remember.") }
        is Say.Dress -> dress(s.what)
        is Say.Film -> film(s.what, s.rewind)
        Say.Look -> if (!Lens.here) VoiceReply("My camera isn't part of this app") else VoiceReply("Show me", spoken = "", done = true) { open(Lens.page(app)) }
        Say.Frame -> if (!has("frame")) VoiceReply("The frame isn't in this app") else VoiceReply("Your living frame", spoken = "", done = true) { FrameActivity.open(app) }
        Say.Night -> VoiceReply("Goodnight", "Let's get you ready for tomorrow", spoken = "", done = true) { NightActivity.open(app) }
        Say.News -> news()
        Say.Try -> trying()
        is Say.Space -> space(s.name)
        Say.Report -> VoiceReply("Your report", "Test me, mark what went wrong, then copy it", spoken = "Here's your report.", done = true) { AlfieLog.door.value = true; open(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_NEWS, true)) }
        Say.Wardrobe -> { Fresh.did(app, "wardrobe"); VoiceReply("Dress me up", "Outfits, colors, my name and how I talk", done = true) { tool("orb") } }
        Say.Help -> VoiceReply("Try asking", rows = EXAMPLES.map { AskRow(it) {} }, spoken = "You can say things like: play Suno, take me home, keep that, set a timer for ten minutes, or, where did I park.")
        Say.Stop -> VoiceReply("", spoken = "", done = true)
        is Say.Work -> work(s)
        is Say.Keep -> keep(s)
        is Say.Journal -> journal(s)
        is Say.Episode -> if (!has("episode")) VoiceReply("Episodes aren't in this app") else VoiceReply(if (s.yesterday) "Yesterday's episode" else "Today's episode", "Tap play when you're ready", done = true) { open(Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "episode").putExtra(MainActivity.EXTRA_QUERY, java.time.LocalDate.now().minusDays(if (s.yesterday) 1 else 0).toString())) }
        Say.Rise -> if (!has("journal")) VoiceReply("The breathing isn't in this app") else VoiceReply("Seven centers, two breaths each", spoken = "Okay. Breathe with the light.", done = true) { open(Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "journal").putExtra(MainActivity.EXTRA_QUERY, "rise")) }
        is Say.Do -> make(s.make)
        is Say.Steps -> chain(s.chain)
        is Say.That -> that(s)
        is Say.Question -> question(s.text)
    }

    private fun h24() = android.text.format.DateFormat.is24HourFormat(app)
    private fun remind(s: Say.Remind): VoiceReply {
        val now = java.time.LocalDateTime.now()
        if (s.at == null) {
            // It is kept at once, so nothing is lost if you never pick a time.
            HomeNotes.get(app).add(s.text) ?: return VoiceReply("I couldn't keep that")
            fun at(label: String, t: java.time.LocalDateTime) = AskRow(label, RemindWhen.say(t, Again.Once, now, h24())) { val ok = Reminders.get(app).add(s.text, t, Again.Once) != null; android.widget.Toast.makeText(app, if (ok) "I'll remind you" else "I couldn't set that", android.widget.Toast.LENGTH_SHORT).show() }
            return VoiceReply("When?", s.text + "\nIt's in your notes. Pick a time and I'll remind you.", listOfNotNull(at("In an hour", now.plusHours(1)), if (now.hour < 19) at("Tonight", now.toLocalDate().atTime(20, 0)) else null, at("Tomorrow morning", now.toLocalDate().plusDays(1).atTime(9, 0))), spoken = "Noted. When should I remind you?")
        }
        Reminders.get(app).add(s.text, s.at, s.again) ?: return VoiceReply("I couldn't set that")
        val when_ = RemindWhen.say(s.at, s.again, now, h24())
        val need = if (Reminders.canNotify(app)) null else AskNeed("Allow notifications", open = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName))
        return VoiceReply(when_, s.text + if (need != null) "\nNotifications are off, so you'd only see it if I'm on your screen." else "", need = need, spoken = "Okay. ${when_}, ${s.text}.", done = need == null)
    }
    private fun reminders(): VoiceReply {
        val now = java.time.LocalDateTime.now(); val all = Reminders.get(app).all.value
        if (all.isEmpty()) return VoiceReply("No reminders", "Say \u201cremind me to call Mom at 5\u201d")
        return VoiceReply(if (all.size == 1) "One reminder" else "${all.size} reminders", rows = all.map { r -> AskRow(r.text, RemindWhen.say(java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(r.at), java.time.ZoneId.systemDefault()), r.again, now, h24())) { tool("orb") } })
    }

    /** Your shift. Only a job of yours counts as one; during a shift a new word may become one, with a tap. */
    private suspend fun work(s: Say.Work): VoiceReply {
        if (!has("shift")) return if (s.text.isBlank()) VoiceReply("Shifts aren't in this app") else question(s.text)
        val all = Shifts.get(app); val cur = all.now.value; val now = System.currentTimeMillis()
        val need = if (ShiftKeeper.mayCount(app)) null else AskNeed("Let me count your steps", open = Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "shift"))
        return when (s.what) {
            WorkDo.Begin -> if (cur != null) VoiceReply("Your shift is on", "${ShiftMath.time(cur.lasted(now))}, ${ShiftMath.num(cur.steps)} steps") else { all.act("begin"); VoiceReply("Shift started", "Say \u201cI'm on carts\u201d any time", need = need, spoken = "Shift started. Tell me what you're on.", done = need == null) }
            WorkDo.End -> if (cur == null) VoiceReply("No shift is on") else all.act("end").orEmpty().let { VoiceReply("Done!", it.removePrefix("Done! "), spoken = it, done = true) }
            WorkDo.How -> { val x = cur ?: all.past.value.firstOrNull() ?: return VoiceReply("No shifts yet", "Say \u201cstart my shift\u201d when you get to work")
                val line = "${ShiftMath.num(x.steps)} steps in ${ShiftMath.time(x.lasted(now))}, around ${ShiftMath.far(x.steps, ShiftMath.milesHere())}"
                VoiceReply(if (cur != null) (cur.job?.let { "On $it" } ?: "At work") else "Your last shift", line, listOf(AskRow("Open My shift", "") { tool("shift") }), spoken = line) }
            WorkDo.Plan -> { val j = Job.match(s.job, all.jobs.value); val zone = java.time.ZoneId.systemDefault()
                if (j == null) question(s.text) else if (cur == null) VoiceReply("Start your shift first", "Then tell me your hours, and I'll remind you of each", listOf(AskRow("Start my shift") { all.act("begin") }))
                else { val a = Hours.named(cur, s.from, now, zone); val n = ((s.to - s.from) % 12 + 12) % 12
                    if (a == null || n == 0) VoiceReply("Which hour?", "Say \u201cI have sweeps from 7 to 8\u201d") else { repeat(n) { all.hour(a + it * Hours.H, j.name) }; val label = "${s.from} to ${s.to}"; VoiceReply("${j.name}, $label", "Got it", spoken = "${j.name} from $label. Got it.", done = true) } } }
            WorkDo.On -> { val j = Job.match(s.job, all.jobs.value)
                if (j != null) VoiceReply(all.act(ShiftTalk.job(j, 0)).orEmpty(), if (cur == null) "I started your shift" else "", need = need, spoken = if (j.rest) "Enjoy your break." else "${j.name}, got it.", done = need == null)
                else if (cur != null) VoiceReply("Is ${s.job} a job?", "I don't know that one yet", listOf(AskRow("Add ${s.job}", "And switch to it") { all.addJob(s.job)?.let { n -> all.act(ShiftTalk.job(n, 0)) } }))
                else question(s.text) }
        }
    }

    private fun hop(to: String): VoiceReply {
        if (DeviceFling.provider == null) return VoiceReply("I can't leave this phone in this app")
        Travel.away.value?.let { return VoiceReply("I'm on your ${it.name}", "Say \u201ccome back\u201d and I'm here") }
        if (!OrbService.on(app)) return VoiceReply("I have to be on your screen first", "Say \u201cstay on my screen\u201d")
        val all = Travel.phones()
        val p = Travel.match(to, all) ?: return if (all.isEmpty()) VoiceReply("No other phone is connected", "Octopus Mesh has to be on, on both, with the same code") else VoiceReply("I don't see that one", "Connected now: ${all.joinToString { it.name }}")
        return VoiceReply("Off to your ${p.name}!", done = true) { OrbService.go(app, p.id, p.name) }
    }
    private fun buddy(show: Boolean): VoiceReply {
        if (!BuildConfig.HAS_ORB) return VoiceReply("I can't stay on screen in this app")
        if (!show) return if (OrbService.on(app)) VoiceReply("See you later", spoken = "See you later. Ask me to come back any time.", done = true) { OrbService.set(app, false) } else VoiceReply("I'm not on your screen now")
        if (Travel.away.value != null) return VoiceReply("On my way!", done = true) { OrbService.home(app) }
        if (!Settings.canDrawOverlays(app)) return VoiceReply("I need your OK to stay on screen", "Android calls it Display over other apps", need = AskNeed("Allow it", open = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + app.packageName))))
        OrbService.set(app, true)
        return VoiceReply("I'm here", done = true)
    }

    // ---- music

    /** What this version brought, in the words of its own notes: never made up. */
    private fun news(): VoiceReply {
        val e = Changelog.recent(BuildConfig.VERSION_NAME, 1).firstOrNull() ?: return VoiceReply("You're on ${BuildConfig.VERSION_NAME}")
        val rows = e.tries.mapNotNull { id -> app.tools.firstOrNull { it.id == id } }.take(2).map { t -> AskRow("Try ${t.title}", t.tagline) { tool(t.id) } }
        return VoiceReply("New in ${e.version}", e.notes.take(2).joinToString("\n\n"), rows + AskRow("Everything that's new", "${e.notes.size} things, and every version before") { open(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_NEWS, true)) }, spoken = "Here's what's new. ${e.notes.first()}")
    }

    /** The next new thing to try, and the page that leads you through it. */
    private fun trying(): VoiceReply {
        val s = Tries.state(app).value ?: TryState(); val t = Tries.open(s, app.tools.mapTo(HashSet()) { it.id }).firstOrNull()
        val row = AskRow(if (t == null) "Send how it went" else "Start", "Try it with me") { open(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_NEWS, true)) }
        return if (t == null) VoiceReply("You've tried them all", "", listOf(row)) else VoiceReply(t.title, t.steps.mapIndexed { i, x -> "${i + 1}. $x" }.joinToString("\n"), listOf(row), spoken = "Let's try this: ${t.title}." + (t.need?.let { " You need: ${it.replaceFirstChar(Char::lowercase)}." } ?: ""))
    }

    private fun dress(d: Dress): VoiceReply {
        d.name?.let { Called.set(app, it) }; val was = Buddy.style(app); val s = d.on(was); if (s != was) Buddy.setStyle(app, s); if (d.name == null) Fresh.did(app, "wardrobe")
        val (t, more) = DressTalk.said(d); return VoiceReply(t, more, listOf(AskRow("Open the wardrobe", "") { tool("orb") }), done = true)
    }

    private suspend fun play(s: Say.Play): VoiceReply {
        val audio = repo.apps.value.map { it.pkg }.toSet() - hidden
        val pkg = s.app?.id ?: playing?.packageName?.takeIf { s.what == null || it in MusicApp.KNOWN } ?: withContext(Dispatchers.IO) { MusicApp.forCar(app, audio, null).firstOrNull() }
            ?: return VoiceReply("Which app do you play music with?", "Say it with the app's name once, like \"play Spotify\"")
        val name = label(pkg)
        if (s.what == null) return VoiceReply("Playing $name", done = true) { startMusic(app, repo, pkg) }
        // A player that's running and takes a search plays it without leaving the screen.
        val live = SceneReader.sessions(app).firstOrNull { it.packageName == pkg }
        if (live != null && (live.playbackState?.actions ?: 0L) and PlaybackState.ACTION_PLAY_FROM_SEARCH != 0L) return VoiceReply("Asking $name for ${s.what}", done = true) { live.transportControls.playFromSearch(s.what, null) }
        val ask = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).setPackage(pkg).putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*").putExtra(SearchManager.QUERY, s.what)
        if (app.packageManager.resolveActivity(ask, 0) != null) return VoiceReply("Asking $name for ${s.what}", done = true) { open(ask) }
        val find = Intent(Intent.ACTION_SEARCH).setPackage(pkg).putExtra(SearchManager.QUERY, s.what)
        if (app.packageManager.resolveActivity(find, 0) != null) return VoiceReply("${s.what} in $name", "Tap the one you want", spoken = "Here is ${s.what} in $name.", done = true) { open(find) }
        return VoiceReply("Playing $name", "$name can't be asked for a song from outside, so this is what you had on", spoken = "$name can't be asked for a certain song, so I'll carry on where you were.", done = true) { startMusic(app, repo, pkg) }
    }

    private fun media(k: MediaKey): VoiceReply {
        val c = playing
        if (c == null) {
            val on = Settings.Secure.getString(app.contentResolver, "enabled_notification_listeners").orEmpty().contains(app.packageName)
            return if (on) VoiceReply("Nothing is playing") else VoiceReply("I can't reach your music yet", "Android lets me once you allow notifications", need = AskNeed("Allow it", open = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)))
        }
        val t = c.transportControls
        when (k) { MediaKey.Pause -> t.pause(); MediaKey.Resume -> t.play(); MediaKey.Next -> { t.skipToNext(); t.play() }; MediaKey.Previous -> { t.skipToPrevious(); t.play() } }
        return VoiceReply(when (k) { MediaKey.Pause -> "Paused"; MediaKey.Resume -> "Playing"; MediaKey.Next -> "Next one"; MediaKey.Previous -> "Back one" }, spoken = "", done = true)
    }

    private fun tell(w: TellMe): VoiceReply = when (w) {
        TellMe.Time -> VoiceReply(DateFormat.getTimeFormat(app).format(Date()))
        TellMe.Date -> VoiceReply(java.text.DateFormat.getDateInstance(java.text.DateFormat.FULL).format(Date()))
        TellMe.Playing -> playing?.metadata?.let { m -> m.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }?.let { VoiceReply(it, m.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()) } } ?: VoiceReply("I can't see a song playing")
    }

    // ---- places

    private fun go(s: Say.Go): VoiceReply {
        val p = app.getSharedPreferences("drive", Context.MODE_PRIVATE)
        val to = when (s.saved) { SavedPlace.Home -> p.getString("home", null); SavedPlace.Work -> p.getString("work", null); null -> s.to }?.trim().orEmpty()
        val nav = DriveSignal.nav(app)
        // Maps knows "home" itself when you've set it there.
        val dest = to.ifBlank { if (nav != NavApp.Waze) s.to else return VoiceReply("I don't know where ${s.to} is yet", "Add it in Drive's settings", rows = listOf(AskRow("Open Drive") { tool("drive") })) }
        return VoiceReply(when (s.saved) { SavedPlace.Home -> "Taking you home"; SavedPlace.Work -> "Taking you to work"; null -> "Finding ${s.to}" }, done = true) {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse(DriveNav.uri(dest, nav)))
            DriveNav.pkg(nav)?.let { k -> if (runCatching { app.packageManager.getPackageInfo(k, 0) }.isSuccess) i.setPackage(k) }
            if (!open(i)) open(Intent(Intent.ACTION_VIEW, Uri.parse(DriveNav.uri(dest, NavApp.Any))))
        }
    }

    private fun film(what: Mode?, rewind: Boolean = false): VoiceReply {
        if (!has("capture")) return VoiceReply("Recording the screen isn't part of this app")
        val busy = Capture.state.value.busy; val back = Capture.state.value.rewind
        return when {
            what == null && (back || rewind) -> if (!back) VoiceReply("Rewind isn't on") else { Capture.stop(app); VoiceReply("Rewind is off", spoken = "", done = true) }
            back && busy -> VoiceReply("Rewind is on", "Say save that to keep the last ${Rewind.says(Capture.state.value.back)}")
            rewind && !busy -> VoiceReply("Turning on Rewind", "Then say save that, any time", spoken = "", done = true) { open(Capture.rewind(app)) }
            what == null -> if (!busy) VoiceReply("Nothing is recording") else { Capture.stop(app, tidy = true); VoiceReply("Saved", spoken = "", done = true) }
            busy -> VoiceReply("It's already recording", "Say stop filming to end it")
            else -> VoiceReply(if (what == Mode.Screen) "Recording your screen" else "Filming", spoken = "", done = true) { open(Capture.begin(what, app)) }
        }
    }

    /** Always says what it took "that" to be, so a wrong one is seen before it goes anywhere. */
    private suspend fun that(s: Say.That): VoiceReply {
        val t = ThatWords.pick(ThatReader.all(app), System.currentTimeMillis()) { s.make == null || ThatWords.fits(s.make, it.of) }
        if (t == null) return ThatReader.needs(app).takeIf { it.isNotEmpty() }?.let { n -> VoiceReply("I can't see what you just took yet", "Allow photos and videos, then say it again", need = AskNeed("Allow photos and videos", n)) }
            ?: VoiceReply("I'm not sure what you mean", "I look at what you took, recorded, made or copied in the last 20 minutes")
        Fresh.did(app, "that")
        if (s.make != null) { val of = t.of!!; return make(Make(if (of == MakeOf.Photo) MakeDo.Smaller else s.make, of), Found(t.uri!!, t.bytes, t.at)) }
        return handOver(t, appFor(s.to.orEmpty()))
    }
    private fun handOver(t: Thing, pkg: String?): VoiceReply {
        val it = (if ("copied" in t.name) "The " else "Your ") + t.name; val ago = MakeTalk.ago(t.at, System.currentTimeMillis()).replaceFirstChar { c -> c.uppercase() }
        return VoiceReply(if (pkg != null) "$it, to ${label(pkg)}" else it, if (pkg != null) "$ago. Pick who, then press send" else "$ago. Pick where it goes", spoken = if (pkg != null) "$it. Pick who it's for." else "$it. Where to?", done = true) {
            if (!open(ThatReader.send(t, pkg)) && pkg != null) open(ThatReader.send(t, null)) }
    }

    /** Says what it will do, step by step, and starts. Nothing leaves the phone by it: a file that is to be sent waits for your tap. */
    private suspend fun chain(c: Chain): VoiceReply {
        val of = c.of; val t = if (of == null) ThatWords.pick(ThatReader.all(app), System.currentTimeMillis()) { c.plan(it.stuff) != null } else {
            Maker.needs(app, of).takeIf { it.isNotEmpty() }?.let { n -> return VoiceReply("I can't see your ${of.says}s yet", "Allow all of them, so the last one is really your last one", need = AskNeed("Allow it", n)) }
            Maker.find(app, of)?.let { f -> Thing(of.says, f.at, f.uri, when (of) { MakeOf.Photo -> "image/*"; MakeOf.Voice -> "audio/*"; else -> "video/mp4" }, of = of, bytes = f.bytes) }
        } ?: return if (of != null) VoiceReply("I can't find a ${of.says}") else ThatReader.needs(app).takeIf { it.isNotEmpty() }?.let { n -> VoiceReply("I can't see what you just took yet", "Allow photos and videos, then say it again", need = AskNeed("Allow photos and videos", n)) }
            ?: VoiceReply("I'm not sure what you mean", "I look at what you took, recorded, made or copied in the last 20 minutes")
        val steps = c.plan(t.stuff) ?: return VoiceReply("Those don't go together", "Say it with one thing less")
        val gone = steps.firstOrNull { d -> when (d) { MakeDo.Words -> !has("recorder"); MakeDo.Sound -> !has("audio"); MakeDo.Clean -> !has("audio") || !HushNets.able(); MakeDo.Sum -> LocalChat.engine == null; else -> !has(if (t.stuff == Stuff.Photo) "photos" else "squeeze") } }
        if (gone != null || c.end == ChainEnd.Computer && !has("send") || c.end == ChainEnd.Journal && !has("journal")) return VoiceReply("I can't do all of that here", if (gone != null) "This app can't ${ChainTalk.step(gone)}" else "")
        if (MakeDo.Sum in steps && LocalChat.engine?.ready(app) != true) return VoiceReply("I need my brain to sum things up", "It's a download, and it stays on this phone", listOf(AskRow("Get it", "") { openChat("") }))
        val pkg = (c.end as? ChainEnd.Send)?.let { appFor(it.to) }
        // Nothing to make: the same as "send that".
        if (steps.isEmpty() && c.end is ChainEnd.Send) return handOver(t, pkg)
        if (steps.isEmpty()) { Maker.bring(Made(System.currentTimeMillis(), "Here's your ${t.name}, for your computer.", true, t.uri, t.mime, computer = true)); return VoiceReply("Got it", "Your ${t.name} ${MakeTalk.ago(t.at, System.currentTimeMillis())}", done = true) }
        if (!Maker.start(app, t, steps, c.end, pkg, afar)) return VoiceReply("I'm still busy with the last one", "I'll tell you when it's ready", listOf(AskRow("Stop that one", "") { Maker.stop(app) }))
        val mine = (if ("copied" in t.name) "The " else "Your ") + t.name + " " + MakeTalk.ago(t.at, System.currentTimeMillis())
        return VoiceReply("On it", "$mine. ${ChainTalk.plan(steps, c.end, pkg?.let(::label))}", listOf(AskRow("Stop", "Your ${t.name} stays as it is") { Maker.stop(app) }), spoken = "On it. I'll tell you when it's ready.", done = true)
    }
    private val Thing.stuff get() = if (of != null) Chain.stuff(of) else if (mime.startsWith("audio")) Stuff.Sound else Stuff.Words
    /** The app you named, when it is on this phone. */
    private fun appFor(to: String): String? { val want = VoiceParser.norm(to)
        return if (want == "email" || want == "mail") listOf("com.google.android.gm", "com.microsoft.office.outlook").firstOrNull { p -> names.any { it.id == p } } else names.firstOrNull { n -> want.isNotEmpty() && VoiceParser.norm(n.label) == want }?.id }

    private suspend fun make(m: Make, given: Found? = null): VoiceReply {
        val it = m.of.says; val photo = m.of == MakeOf.Photo
        if (!has(when { m.what == MakeDo.Words -> "recorder"; m.what == MakeDo.Sound -> "audio"; photo -> "photos"; else -> "squeeze" })) return VoiceReply("That isn't part of this app")
        if (given == null) Maker.needs(app, m.of).takeIf { n -> n.isNotEmpty() }?.let { n -> return VoiceReply("I can't see your ${if (photo) "photos" else "videos"} yet", "Allow all of them, so the last one is really your last one", need = AskNeed(if (photo) "Allow photos" else "Allow videos", n)) }
        val f = given ?: Maker.find(app, m.of) ?: return VoiceReply("I can't find a $it", when (m.of) { MakeOf.Video -> "I look at what your camera saved"; MakeOf.Screen -> "I look where screen recordings are saved"; MakeOf.Voice -> "I look at what you recorded here"; MakeOf.Photo -> "I look at what your camera saved" })
        if (!Maker.start(app, m, f, afar)) return VoiceReply("I'm still busy with the last one", "I'll tell you when it's ready")
        val other = if (m.what is MakeDo.Fit || m.what == MakeDo.Smaller && !photo) listOf(AskRow("Not that one", "Pick another in Squeeze") { tool("squeeze", if ((m.what as? MakeDo.Fit)?.place == "Discord") "discord" else null) }) else emptyList()
        return VoiceReply("On it", "Your $it ${MakeTalk.ago(f.at, System.currentTimeMillis())}, ${MakeTalk.size(f.bytes)}. I'll tell you when it's ready.", other, spoken = "On it. I'll tell you when it's ready.", done = true)
    }

    /** Writing goes in even when it is locked; reading always goes through its lock. */
    private suspend fun journal(s: Say.Journal): VoiceReply {
        if (!has("journal")) return VoiceReply("The journal isn't in this app")
        if (s.text.isBlank()) return VoiceReply("Your journal", done = true) { tool("journal") }
        val p = withContext(Dispatchers.IO) { val st = JournalStore.get(app); st.put(st.blank().copy(text = s.text, place = NotesReader.placeNow(app).orEmpty())) } ?: return VoiceReply("I couldn't write that down", "Your phone may be out of space")
        Fresh.did(app, "journal"); return VoiceReply("In your journal", s.text, listOf(AskRow("Open it", "Add a photo, or how it felt") { open(Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "journal").putExtra(MainActivity.EXTRA_QUERY, "${p.id}")) }), spoken = "It's in your journal.", done = true)
    }

    private fun keep(s: Say.Keep): VoiceReply {
        if (!has("keeps")) return VoiceReply("Moments aren't in this app")
        if (s.show) return VoiceReply("Your keepsakes", done = true) { tool("keeps") }
        val k = Keeps.get(app).save(s.note) ?: return VoiceReply(Keeps.LOST)
        // On the road the clip of it is kept as well.
        val clip = DriveSignal.dashLive && has("drive") && runCatching { app.startService(Intent("app.ultimate.drive.DASH_KEEP").setClassName(app, "app.ultimate.drive.DashCamService")) }.isSuccess
        return VoiceReply(KeepTalk.kept(k), listOfNotNull(k.note.takeIf { it.isNotBlank() }, if (clip) "The dash cam is keeping its clip too" else null).joinToString(". "),
            listOf(AskRow("See it", "Add sound, or name the place") { open(Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "keeps").putExtra(MainActivity.EXTRA_QUERY, "${k.at}")) }), spoken = "Got it. I'm keeping this one.", done = true)
    }

    private fun dash(d: DashDo): VoiceReply {
        // "Stop recording" means whatever is recording.
        if (d == DashDo.Stop && !DriveSignal.dashLive && Capture.state.value.busy) return film(null)
        // "Save that" with Rewind on is the screen, unless the dash cam runs.
        if (d == DashDo.Keep && !DriveSignal.dashLive && Capture.state.value.rewind) { Capture.keepBack(app); return VoiceReply("Saving the last ${Rewind.says(Capture.state.value.back)}", "It goes to your gallery", spoken = "Got it.", done = true) }
        if (!has("drive")) return VoiceReply("Drive isn't part of this app")
        fun tell(action: String) = runCatching { app.startService(Intent(action).setClassName(app, "app.ultimate.drive.DashCamService")) }.isSuccess
        return when (d) {
            DashDo.DriveMode -> VoiceReply("Opening Drive", done = true) { tool("drive") }
            DashDo.Start -> if (DriveSignal.dashLive) VoiceReply("The dash cam is already on", done = true) else VoiceReply("Starting the dash cam", done = true) { tool("drive", START_CAM) }
            DashDo.Stop -> if (!DriveSignal.dashLive) VoiceReply("The dash cam isn't on") else if (tell("app.ultimate.drive.DASH_STOP")) VoiceReply("Stopping the dash cam", done = true) else VoiceReply("I couldn't stop it", "Open Drive and tap Stop")
            DashDo.Keep -> if (!DriveSignal.dashLive) VoiceReply("The dash cam isn't on, so there's nothing to keep") else if (tell("app.ultimate.drive.DASH_KEEP")) VoiceReply("Keeping it", "The clip around now goes to your gallery", spoken = "Keeping it.", done = true) else VoiceReply("I couldn't keep it", "Tap Keep this in Drive")
        }
    }

    // ---- the phone

    private fun control(q: Quick): VoiceReply {
        if (q is Quick.Sum) return VoiceReply(q.answer, q.question, spoken = q.answer)
        if (q is Quick.Timer) return VoiceReply("Timer: ${span(q.seconds)}", done = true) { runQuick(app, q) }
        if (q is Quick.Alarm) return VoiceReply("Alarm at ${DateFormat.getTimeFormat(app).format(java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, q.hour); set(java.util.Calendar.MINUTE, q.minute) }.time)}", done = true) { runQuick(app, q) }
        q as Quick.Controls
        val c = q.list.first()
        return when {
            c == PhoneControl.Brightness && !EdgeControls.canWriteSettings(app) -> VoiceReply("I can't change the brightness yet", "Android asks you to allow it once", need = AskNeed("Allow it", open = EdgeControls.writeSettingsIntent(app)))
            c == PhoneControl.Brightness || c == PhoneControl.Volume -> { runQuick(app, q); VoiceReply("${c.label}: ${q.value ?: return VoiceReply("How much? Say a number, like \"40\" percent")}%", spoken = "", done = true) }
            c == PhoneControl.Flashlight && q.on != null -> { runQuick(app, q); VoiceReply(if (q.on) "Flashlight on" else "Flashlight off", spoken = "", done = true) }
            c == PhoneControl.Wifi || c == PhoneControl.Bluetooth -> VoiceReply("Here's ${c.label}", "Android only lets you switch it yourself", spoken = "Android only lets you switch ${c.label} yourself. Here it is.", done = true) { runQuick(app, q) }
            else -> VoiceReply("${c.label} is one tap in search", "I can't switch it by voice yet")
        }
    }

    private suspend fun call(who: String): VoiceReply {
        val a = ask.reader.answer(AskQuery("call $who", AskKind.Contact, 1f, emptyList(), person = who)) ?: return VoiceReply("I couldn't find $who")
        // The dialler opens with the number in it. You press call.
        val calls = a.rows.filter { it.title.startsWith("Call ") }
        val people = calls.map { it.title }.distinct()
        return if (people.size == 1) VoiceReply(people[0].replaceFirst("Call", "Calling"), "Press the green button to call", spoken = "Here's ${people[0].removePrefix("Call ")}. Press call when you're ready.", done = true) { calls[0].run() }
        else VoiceReply(if (calls.isEmpty()) a.title else "Which one?", if (calls.isEmpty()) a.detail else "", calls, a.need)
    }

    /** Another of your home screens. It says so there too, with the way back. */
    private suspend fun space(name: String): VoiceReply = withContext(Dispatchers.Main) {
        if (!mayStep()) return@withContext VoiceReply("Turn on Watch controls the phone first", "On your phone: Ultimate+, Watch.")
        val repo = LauncherRepo.shared(app); val b = repo.spaces.book.value
        if (b.all.size < 2) return@withContext VoiceReply("You have one home so far", "Spread two fingers on home to make another, like one for work.")
        val to = SpaceMath.named(b, name) ?: return@withContext VoiceReply("Which one?", if (b.all.size == 2 && name.isEmpty()) "" else "There's none called $name.", b.all.filter { it.id != b.now }.map { s -> AskRow(s.name, "", null) { step(repo, s.id) } }, spoken = "Which one?")
        if (to.id == b.now) return@withContext VoiceReply("You're in ${to.name}", done = true)
        repo.goSpaceFromAfar(to.id); Fresh.did(app, "spaces"); Fresh.did(app, "say-space"); VoiceReply(to.name, "Your home is changed", spoken = "Here's ${to.name}.", done = true) { home() }
    }
    private fun step(repo: LauncherRepo, id: String) { repo.goSpaceFromAfar(id); Fresh.did(app, "say-space"); home() }
    private fun home() = open(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))

    // ---- questions

    /** His camera, while it is open in the card. */
    var sight: Sight? = null
    private suspend fun looked(text: String): VoiceReply {
        val eyes = sight ?: return chat(text); val brain = LocalChat.engine ?: return chat(text)
        val t = try { eyes.glance { p -> brain.look(app, p, text.trim(), history) { growing.value = it } ?: "" } } finally { growing.value = "" }
        return if (t == null) VoiceReply("I can't see anything", "Another app may be using the camera.") else if (t.isBlank()) VoiceReply("I couldn't make that out", "Hold it a little steadier and ask again.") else VoiceReply("", t, spoken = t)
    }

    private suspend fun question(text: String): VoiceReply {
        if (Seeing.screen(text)) { val t = if (sight != null) "I see what your camera sees right now, but not your screen." else "Not your screen. Tap the eye and I can look through the camera."; return VoiceReply("", t, spoken = t) }
        if (sight != null && Seeing.about(text)) return looked(text)
        if (text.trim().equals("forget our chat",true)) {
            history.clear()
            return VoiceReply("Cleared this voice conversation")
        }
        if (WeatherTalk.where(text) != null) kotlinx.coroutines.withTimeoutOrNull(12_000) { WeatherStore.elsewhere(app, text) }?.let { (said, t) -> return VoiceReply(said, t.label(), spoken = "${t.name}: $said") }
        if (WeatherTalk.asks(text)) { WeatherStore.load(app); if (WeatherStore.allowed.value == true) kotlinx.coroutines.withTimeoutOrNull(6_000) { WeatherStore.refresh(app) }; WeatherStore.answer(app, text)?.let { return VoiceReply(it, spoken = it) } }
        // A plain number comes from the phone at once. With his brain he adds a word to it.
        NotesReader.lead(app, text)?.let { (words, from) -> if (LocalChat.engine?.ready(app) == true) return chat(text); history.record(text, words, android.os.SystemClock.elapsedRealtime()); return VoiceReply("", words, listOf(row(from)), spoken = words) }
        // "Why am I so tired?" is answered from your days, also without a brain. "No, that's wrong" takes it back.
        LinkMemory.tell(app, text)?.let { (words, from) -> history.record(text, words, android.os.SystemClock.elapsedRealtime())
            return VoiceReply("", words, if (from.isEmpty()) emptyList() else from.map { n -> AskRow(n.text, "From ${n.kind.label}", null) { NotesReader.open(app, n.kind) } } + if (BuildConfig.HAS_LOCAL_AI) listOf(AskRow("See what goes with what", "", null) { open(Intent().setClassName(app, "app.ultimate.alfie.ChatActivity").putExtra("mind", true)) }) else emptyList(), spoken = words) }
        if (Conversation.direct(text)) return chat(text)
        SmallTalk.answer(text)?.let { (t, d) -> return VoiceReply(t, d, if (d.isEmpty()) emptyList() else EXAMPLES.take(4).map { AskRow(it, "", null) {} }) }
        if (Cheers.asks(text) && has("inbox")) {
            val now = System.currentTimeMillis(); val told = withContext(Dispatchers.IO) { Cheers.tell(text, CheerNews.all(app, now - 31 * 86_400_000L), now, java.time.ZoneId.systemDefault()) }
            return VoiceReply(told.title, told.detail, told.sums.take(5).map { s -> AskRow(Cheers.line(s), s.names.take(4).joinToString(", "), s.pkg) { open(app.packageManager.getLaunchIntentForPackage(s.pkg) ?: Intent()) } }, spoken = VoiceWords.of(told.title, told.detail))
        }
        // "Am I sleeping worse lately?" wants more than last night's number, so with a brain he takes it himself.
        if (Notes.wide(text) && LocalChat.engine?.ready(app) == true) return chat(text)
        val q = ask.read(text, names)
        val a = if (q.answers) ask.reader.answer(q) else null
        if (a != null) return VoiceReply(a.title, a.detail, a.rows + listOfNotNull(a.more), a.need, VoiceWords.of(a))
        return chat(text)
    }

    private suspend fun chat(text: String): VoiceReply {
        val setup = Conversation.opens(text)
        val input = if (setup) "" else text.trim().replaceFirst(Regex("^chat about ", RegexOption.IGNORE_CASE),"")
        val external = elsewhere(input)
        if (!BuildConfig.HAS_LOCAL_AI) return external
        val brain = LocalChat.engine; val installed = brain?.ready(app) == true
        if (setup && installed) return VoiceReply("I'm all ears", done = true) { openChat("") }
        // You hinted at something he can do: the same command as if you had said it plainly, and never one he doesn't have.
        if (installed && !routed && !Conversation.direct(text) && !Notes.mine(text)) brain?.meant(app, input)?.let { c ->
            routed = true
            try { val s = VoiceParser(names).parse(c); if (s !is Say.Stop && (s !is Say.Question || ask.read(c, names).answers)) return run(s).let { r -> if (s is Say.Go || s is Say.Open || s is Say.Call) maybe(r) else r } } finally { routed = false }
        }
        if (Conversation.needsLiveSource(input)) return external
        found.value = emptyList()
        val answer = if (input.isBlank() || !installed) null else try { brain?.answer(app, input, history) { growing.value = it } } finally { growing.value = "" }
        val line = answer ?: Conversation.starter(input)
        // No chat model here and nothing to say: passing it on stays the quick answer, as it was.
        if (line == null && !installed && !Conversation.direct(text)) return VoiceReply(external.title, external.detail, external.rows + entry(false, input), spoken = external.spoken, pass = true)
        val rows = listOf(entry(installed, if (answer == null) input else "")) + if (setup || answer != null) emptyList() else external.rows
        val from = if (answer == null) emptyList() else (found.value + history.used.map(::row)).distinctBy { it.title }.take(5)
        // He told you about something of his you haven't used: it is one tap away.
        val show = if (answer != null && AppTalk.about(input)) AppTalk.named(answer, AppTalk.open(app))?.let { f -> app.tools.firstOrNull { it.id == f.tool }?.let { t -> AskRow("Show me", t.title, null) { tool(t.id) } } } else null
        if (line != null) return VoiceReply("", line, listOfNotNull(show) + from + rows, spoken = line)
        val hint = if (installed) "I lost my train of thought. Say that again?" else "Give me a brain once, and we can talk about anything right here."
        return VoiceReply(if (installed) "Hmm" else "Chat with ${Called.now}", hint, rows, spoken = hint)
    }
    private var routed = false
    /** Only his guess at what you meant, and it would take you somewhere else: you tap it. */
    private fun maybe(r: VoiceReply): VoiceReply { val go = r.act ?: return r; return VoiceReply("Did you mean this?", rows = listOf(AskRow(r.title, r.detail, null) { go() }), spoken = "Did you mean this?") }
    /** The answer so far, while he is still thinking of the rest. */
    val growing = kotlinx.coroutines.flow.MutableStateFlow("")

    /** The whole chat, with what was just said in it. */
    fun openChat(draft: String) = open(Intent().setClassName(app, "app.ultimate.alfie.ChatActivity").putExtra("draft", draft).putExtra("chat", history.id))
    private fun entry(installed: Boolean, draft: String) = AskRow(if (installed) "Keep talking" else "Give ${Called.now} a brain",
        if (installed) "Opens the chat" else "Free, private, works offline", null) { openChat(draft) }

    /** Not on this phone: an AI app you have can take it from here. Nothing leaves the phone until you send it there. */
    private fun elsewhere(text: String): VoiceReply {
        fun send(p: String) = Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(p).putExtra(Intent.EXTRA_TEXT, text)
        val rows = AI_APPS.filter { (p, _) -> app.packageManager.resolveActivity(send(p), 0) != null }.map { (p, n) -> AskRow("Ask $n", "", p) { open(send(p)) } }
        val web = AskRow("Search the web", "", null) { open(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, text)) }
        return VoiceReply("That's not something on this phone", "I won't guess. Pass it on with one tap:", rows + web, spoken = "That's not something on this phone, and I won't guess. You can pass it on.", pass = true)
    }

    companion object {
        /** The same words as CarLink.SOURCE_CAM, which the small editions don't have. Checked in a test. */
        const val START_CAM = "car+cam"
        val EXAMPLES = listOf("Play Suno", "Take me home", "Keep that", "Goodnight", "Make my last video fit Discord", "Clean up my last recording and write it down", "Where did I park?", "Set a timer for ten minutes", "How was my last drive?")
        fun span(s: Int): String = listOf(s / 3600 to "hour", s % 3600 / 60 to "minute", s % 60 to "second").filter { it.first > 0 }.joinToString(" ") { (n, w) -> "$n $w${if (n == 1) "" else "s"}" }
    }
}
