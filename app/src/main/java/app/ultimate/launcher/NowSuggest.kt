package app.ultimate.launcher

import app.ultimate.context.HabitScore
import app.ultimate.context.HabitWords
import app.ultimate.context.Situation
import app.ultimate.core.orSay
import app.ultimate.drive.MusicApp
import android.content.Context
import android.content.Intent
import app.ultimate.UltimateApp
import app.ultimate.context.HabitModel
import app.ultimate.context.Prediction
import app.ultimate.context.SituationReader
import app.ultimate.orb.OrbService
import app.ultimate.orb.WalkAsk
import java.io.File

/** Something worth offering right now: an app, or one of Ultimate's own actions, with why. */
sealed interface Now {
    val label: String
    val because: String
    data class App(val pkg: String, override val label: String, override val because: String, /** Offered from what you usually do, so "not now" can teach it. */ val learned: Boolean = false) : Now
    data class Action(val id: String, override val label: String, override val because: String) : Now
}

/** What the phone knows about the moment, gathered by the caller; [NowSuggest] decides from it. */
data class NowContext(
    /** "walking" or "running" when the watch (or the phone) says so, recently; null otherwise. */
    val moving: String?,
    val recording: Boolean,
    val headphones: Boolean,
    val musicApp: String?,
    /** Apps the habit model expects now, most likely first, each with its reasons. */
    val habits: List<Prediction>,
    val installed: Set<String>,
    val canRecord: Boolean,
    /** The helper is out and asks about walks himself, so home doesn't as well. */
    val helperAsks: Boolean = false,
)

/**
 * Up to three things for the top of the home screen and the edge rail, decided by plain rules from the moment (no model guesses
 * what you meant): a walk your watch noticed offers to record it, a recording in progress offers to open it, headphones in offers
 * your music app, and the habit model offers what you usually open at this time and place, when it has seen enough to be sure.
 * An app already on screen ([suggest]'s shown) is left out. Every offer says why, so a strange one can be understood (and ignored).
 */
object NowSuggest {
    fun suggest(c: NowContext, label: (String) -> String?, shown: Set<String> = emptySet()): List<Now> {
        val out = ArrayList<Now>()
        if (c.recording) out += Now.Action("movement.open", "Recording your walk", "tap to see it or stop")
        else if (c.moving != null && c.canRecord && !c.helperAsks) out += Now.Action("movement.record", if (c.moving == "running") "Record this run" else "Record this walk", "your watch says you're ${c.moving}")
        if (c.headphones && c.musicApp != null && c.musicApp in c.installed) label(c.musicApp)?.let { out += Now.App(c.musicApp, it, "your headphones are in") }
        for (p in c.habits) {
            if (out.size >= 3) break
            if (p.tool !in c.installed || p.tool in shown || out.any { it is Now.App && it.pkg == p.tool }) continue
            val name = label(p.tool) ?: continue
            out += Now.App(p.tool, name, HabitWords.first(p.because, label)?.let { "you often open it $it" } ?: "you often open it now", learned = true)
        }
        return out.take(3)
    }
}

/**
 * Learns which apps you open when and where, from your own launches on Ultimate's home screen and edge rail only, using the same
 * explainable habit model as Ultimate's tool suggestions (time of day, weekday, charging, headphones, Wi-Fi, what you opened just
 * before). Kept in a private file; nothing leaves the phone. Offers an app only once it has seen at least [MIN_LAUNCHES] launches and
 * the app is clearly likelier than the rest.
 */
class LauncherHabits(context: Context) {
    private val app = context.applicationContext
    private val store = People.file(app, "launcher")
    private val file = File(app.filesDir, People.file(app, "launcher_habits") + ".json")
    private val model: HabitModel = runCatching { HabitModel.fromJson(file.readText()) }.getOrDefault(HabitModel())
    private var launches = app.getSharedPreferences(store, Context.MODE_PRIVATE).getInt("launches", 0)
    private var last: String? = null

    private fun situation() = (app as? UltimateApp)?.habits?.situation() ?: SituationReader.now(app, last)

    @Synchronized fun record(pkg: String) {
        val now = System.currentTimeMillis(); val s = situation(); val prefs = app.getSharedPreferences(store, Context.MODE_PRIVATE)
        // Marked before it learns from this one, so the score is about guessing and not about remembering.
        val marks = if (launches < MIN_LAUNCHES) null else HabitScore.add(prefs.getString("marks", "").orEmpty(), pkg, guess(s, now, null).map { it.tool }, model.mostOpened(2))
        model.observe(pkg, s, now)
        last = pkg; launches++
        prefs.edit().putInt("launches", launches).apply { if (marks != null) putString("marks", marks) }.apply()
        runCatching { file.writeText(model.toJson()) }
    }

    @Synchronized fun likely(installed: Collection<String>): List<Prediction> {
        if (launches < MIN_LAUNCHES) return emptyList()
        return guess(situation(), System.currentTimeMillis(), installed)
    }
    private fun guess(s: Situation, now: Long, installed: Collection<String>?) =
        model.rank(s, now, installed).filter { it.probability >= 0.25 }.take(2).filterNot { model.vetoed(it.tool, s, now) }

    /** "Not now": not offered again for two weeks at this part of the day. [undo] takes that back. */
    @Synchronized fun notNow(pkg: String, undo: Boolean = false) {
        if (undo) model.unveto(pkg) else model.veto(pkg, situation(), System.currentTimeMillis())
        runCatching { file.writeText(model.toJson()) }
    }

    /** How its guesses have done, on your own opens. */
    fun score() = HabitScore.read(app.getSharedPreferences(store, Context.MODE_PRIVATE).getString("marks", "").orEmpty())

    companion object { const val MIN_LAUNCHES = 12 }
}

/** Reads the moment for [NowSuggest] from the phone: the senses bus (watch walking, a Movement recording) and the audio route. */
object NowReader {
    private const val RECORDING = "movement.record"
    /** "walking" or "running" when the watch said so in the last ten minutes. */
    fun moving(context: Context): String? = (context.applicationContext as? UltimateApp)?.senses?.recent?.value
        ?.firstOrNull { it.source == "watch" && it.kind in setOf("walking", "running", "still") }?.takeIf { it.kind != "still" && System.currentTimeMillis() - it.at < 10 * 60_000 }?.kind
    fun recording(context: Context) = (context.applicationContext as? UltimateApp)?.senses?.sessions?.value?.any { it.id == RECORDING } == true
    fun canRecord(context: Context) = context.packageName.endsWith(".plus") && context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
    fun stopRecording(context: Context) { (context.applicationContext as? UltimateApp)?.senses?.stop(RECORDING) }
    /** A recording that couldn't start always says why: the helper does when he is out, else a short message. */
    fun failed(context: Context, why: String) {
        (context.applicationContext as? UltimateApp)?.senses?.publish(app.ultimate.core.Signal("movement", "failed", why))
        if (!OrbService.out(context)) android.widget.Toast.makeText(context.applicationContext, "Couldn't start recording" + if (why.isBlank()) "" else ": $why", android.widget.Toast.LENGTH_LONG).show()
    }

    fun read(context: Context, installed: Set<String>, habits: LauncherHabits?): NowContext {
        // The music app you actually use (learned from its player and usage), never one picked from a list of popular apps.
        val music = runCatching { MusicApp.current(context, installed) }.getOrNull()
        return NowContext(moving(context), recording(context), SituationReader.headphones(context), music, habits?.likely(installed).orEmpty(), installed, canRecord(context), WalkAsk.his(context))
    }

    /** Runs one of Ultimate's own actions offered by [NowSuggest]. */
    fun act(context: Context, id: String) {
        when (id) {
            "movement.record" -> runCatching { context.startForegroundService(Intent().setClassName(context.packageName, "app.ultimate.movement.MovementService").setAction("app.ultimate.movement.START")) }.onFailure { failed(context, "Android didn't let it start") }
            "movement.open" -> runCatching { context.startActivity(Intent().setClassName(context.packageName, "app.ultimate.MainActivity").putExtra("app.ultimate.TOOL", "movement").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(context)
        }
    }
}
