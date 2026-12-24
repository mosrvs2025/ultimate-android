package app.ultimate.voice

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
import app.ultimate.alfie.Conversation
import app.ultimate.alfie.LocalChat
import app.ultimate.BuildConfig
import app.ultimate.MainActivity
import app.ultimate.UltimateApp
import app.ultimate.ask.AskKind
import app.ultimate.ask.AskName
import app.ultimate.ask.AskNeed
import app.ultimate.ask.AskQuery
import app.ultimate.ask.AskRow
import app.ultimate.ask.PhoneControl
import app.ultimate.ask.Quick
import app.ultimate.drive.DriveNav
import app.ultimate.drive.DriveSignal
import app.ultimate.drive.MusicApp
import app.ultimate.drive.NavApp
import app.ultimate.edge.EdgeControls
import app.ultimate.launcher.AI_APPS
import app.ultimate.launcher.AskState
import app.ultimate.launcher.HomeNotes
import app.ultimate.launcher.LauncherRepo
import app.ultimate.launcher.SceneReader
import app.ultimate.launcher.runQuick
import app.ultimate.launcher.startMusic
import app.ultimate.orb.Again
import app.ultimate.orb.OrbService
import app.ultimate.orb.RemindWhen
import app.ultimate.orb.Reminders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Date

/**
 * What came of a request. [title] and [detail] are shown and, unless [spoken] says otherwise, said. [done]: it happened, so the pop-up can
 * go away by itself. [act] is run after the words are up, for things that open another screen.
 */
class VoiceReply(val title: String, val detail: String = "", val rows: List<AskRow> = emptyList(), val need: AskNeed? = null, val spoken: String? = null, val done: Boolean = false, val act: (() -> Unit)? = null)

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

    /** The likeliest of what the recogniser heard: the first one that is something to do, else the first. */
    private val history = Conversation()
    fun understand(heard: List<String>): Say {
        heard.firstOrNull()?.takeIf { Conversation.direct(it) }?.let { return Say.Question(it) }
        val p = VoiceParser(names); val all = heard.map(p::parse)
        return all.firstOrNull() .takeIf { it !is Say.Question } ?: all.drop(1).firstOrNull { it is Say.Play && it.app != null || it is Say.Open || it is Say.Dash || it is Say.Media } ?: all.firstOrNull() ?: Say.Stop
    }

    suspend fun run(s: Say): VoiceReply = when (s) {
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
        Say.Help -> VoiceReply("Try asking", rows = EXAMPLES.map { AskRow(it) {} }, spoken = "You can say things like: play Suno, take me home, keep that, set a timer for ten minutes, or, where did I park.")
        Say.Stop -> VoiceReply("", spoken = "", done = true)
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

    private fun buddy(show: Boolean): VoiceReply {
        if (!BuildConfig.HAS_ORB) return VoiceReply("I can't stay on screen in this app")
        if (!show) return if (OrbService.on(app)) VoiceReply("See you later", spoken = "See you later. Ask me to come back any time.", done = true) { OrbService.set(app, false) } else VoiceReply("I'm not on your screen now")
        if (!Settings.canDrawOverlays(app)) return VoiceReply("I need your OK to stay on screen", "Android calls it Display over other apps", need = AskNeed("Allow it", open = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + app.packageName))))
        OrbService.set(app, true)
        return VoiceReply("I'm here", done = true)
    }

    // ---- music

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

    private fun dash(d: DashDo): VoiceReply {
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

    // ---- questions

    private suspend fun question(text: String): VoiceReply {
        if (text.trim().equals("forget our chat",true)) {
            history.clear()
            return VoiceReply("Cleared this voice conversation")
        }
        if (Conversation.direct(text)) return chat(text)
        SmallTalk.answer(text)?.let { (t, d) -> return VoiceReply(t, d, if (d.isEmpty()) emptyList() else EXAMPLES.take(4).map { AskRow(it, "", null) {} }) }
        val q = ask.read(text, names)
        val a = if (q.answers) ask.reader.answer(q) else null
        if (a != null) return VoiceReply(a.title, a.detail, a.rows + listOfNotNull(a.more), a.need, VoiceWords.of(a))
        return chat(text)
    }

    private suspend fun chat(text: String): VoiceReply {
        val setup = text.trim().equals("chat with alfie",true)
        val input = if (setup) "" else text.trim().replaceFirst(Regex("^chat about ", RegexOption.IGNORE_CASE),"")
        val external = elsewhere(input)
        if (!BuildConfig.HAS_LOCAL_AI) return external
        val intent = Intent().setClassName(app,"app.ultimate.alfie.ChatActivity")
        val installed = java.io.File(app.noBackupFilesDir,"alfie.task").isFile
        if (Conversation.needsLiveSource(input)) return external
        val answer = if (input.isBlank()) null else LocalChat.engine?.answer(app,input,history)
        val line = answer ?: Conversation.starter(input)
        val entry = AskRow(if (installed) "Chat with Alfie" else "Set up offline chat",
            if (installed) "New conversation · manage model" else "One-time model import",null) {
            open(intent.putExtra("draft",input))
        }
        val rows = listOf(entry) + if (setup) emptyList() else external.rows
        if (line != null) return VoiceReply(if (answer == null) "Alfie" else "Alfie · AI chat · no actions",line,rows,spoken=line)
        val hint = when {
            setup && installed -> "Open chat to talk or manage the model."
            installed -> "Local chat couldn't answer. Try a shorter question or check the model."
            else -> "Set up offline chat once and we can talk right here."
        }
        return VoiceReply("Chat with Alfie",hint,rows,spoken=hint)
    }

    /** Not on this phone: an AI app you have can take it from here. Nothing leaves the phone until you send it there. */
    private fun elsewhere(text: String): VoiceReply {
        fun send(p: String) = Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(p).putExtra(Intent.EXTRA_TEXT, text)
        val rows = AI_APPS.filter { (p, _) -> app.packageManager.resolveActivity(send(p), 0) != null }.map { (p, n) -> AskRow("Ask $n", "", p) { open(send(p)) } }
        val web = AskRow("Search the web", "", null) { open(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, text)) }
        return VoiceReply("That's not something on this phone", "This needs a current source. Choose where to check.", rows + web, spoken = "I'd need a current source for that. Want to look it up?")
    }

    companion object {
        /** The same words as CarLink.SOURCE_CAM, which the small editions don't have. Checked in a test. */
        const val START_CAM = "car+cam"
        val EXAMPLES = listOf("Play Suno", "Take me home", "Keep that", "Where did I park?", "Set a timer for ten minutes", "How was my last drive?")
        fun span(s: Int): String = listOf(s / 3600 to "hour", s % 3600 / 60 to "minute", s % 60 to "second").filter { it.first > 0 }.joinToString(" ") { (n, w) -> "$n $w${if (n == 1) "" else "s"}" }
    }
}
