package app.ultimate.drive

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build

/**
 * Which app you play music with, learned from what you actually do: the app whose player notification shows up most (and most
 * recently), else the one that has run the most in the background lately (with usage access), else the phone's default music app.
 * Never a guess from a list: an app you have installed but don't use (Spotify, say) is not suggested for being popular.
 */
object MusicApp {
    /** Music and audio apps looked at in usage, besides any app that says it is an audio app. */
    val KNOWN = setOf(
        "com.suno.android", "com.spotify.music", "com.google.android.apps.youtube.music", "com.sec.android.app.music", "com.apple.android.music",
        "com.soundcloud.android", "com.pandora.android", "com.amazon.mp3", "deezer.android.app", "com.aspiro.tidal", "com.audible.application",
        "au.com.shiftyjelly.pocketcasts", "com.google.android.youtube", "fm.castbox.audiobook.radio.podcast", "com.bandcamp.android",
    )

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("music", Context.MODE_PRIVATE)

    /** A player notification from [pkg] was shown (from the notification listener). Only the app and a count are kept. */
    fun heard(context: Context, pkg: String, now: Long = System.currentTimeMillis()) {
        if (pkg == context.packageName) return
        val p = prefs(context)
        val last = p.getLong("t:$pkg", 0)
        if (now - last < 60_000) return   // one per minute: a player updates its notification every few seconds
        p.edit().putInt("n:$pkg", p.getInt("n:$pkg", 0) + 1).putLong("t:$pkg", now).apply()
    }

    fun history(context: Context): Map<String, Pair<Int, Long>> = prefs(context).all.keys.filter { it.startsWith("n:") }.associate { k ->
        val pkg = k.removePrefix("n:"); pkg to (prefs(context).getInt(k, 0) to prefs(context).getLong("t:$pkg", 0))
    }

    /**
     * The pick, from: [heard] counts and last times, background running time in the last two weeks (ms), and the default music app.
     * Plays count for more when recent (a 14-day half-life), so switching apps is learned within a week or two.
     */
    fun pick(heard: Map<String, Pair<Int, Long>>, backgroundMs: Map<String, Long>, defaultApp: String?, installed: Set<String>, now: Long): String? {
        val byPlays = heard.filterKeys { it in installed }.mapValues { (_, v) -> v.first * Math.pow(0.5, (now - v.second) / (14 * 86_400_000.0)) }
            .filterValues { it >= 0.5 }.maxByOrNull { it.value }?.key
        if (byPlays != null) return byPlays
        val byRunning = backgroundMs.filterKeys { it in installed }.filterValues { it >= 10 * 60_000L }.maxByOrNull { it.value }?.key
        if (byRunning != null) return byRunning
        return defaultApp?.takeIf { it in installed }
    }

    /** The music app to offer right now, or null when there is nothing to go on. */
    fun current(context: Context, installed: Set<String>): String? {
        val pm = context.packageManager
        val default = runCatching { pm.resolveActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC), 0)?.activityInfo?.packageName }.getOrNull()
            ?.takeIf { it != "android" }
        return pick(history(context), backgroundTime(context, installed), default, installed, System.currentTimeMillis())
    }

    const val SUNO = "com.suno.android"

    /**
     * What to offer in the car, at most two: Suno when it is installed (unless you turned that off in Drive's settings), then the one you play
     * the most. Never [playing], which has its own card.
     */
    fun forCar(suno: Boolean, installed: Set<String>, playing: String?, usual: (Set<String>) -> String?): List<String> {
        val left = installed - setOfNotNull(playing)
        val first = if (suno && SUNO in left) SUNO else usual(left)
        return listOfNotNull(first, first?.let { usual(left - it) }).distinct()
    }

    /** The same, from what is on this phone. */
    fun forCar(context: Context, installed: Set<String>, playing: String?): List<String> =
        forCar(context.getSharedPreferences("drive_places", Context.MODE_PRIVATE).getBoolean("preferSuno", true), installed, playing) { current(context, it) }

    /** How long each audio app has run in the background over two weeks, from usage access (empty without it). */
    private fun backgroundTime(context: Context, installed: Set<String>): Map<String, Long> {
        if (Build.VERSION.SDK_INT < 29) return emptyMap()
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return emptyMap()
        val now = System.currentTimeMillis()
        val stats = runCatching { usm.queryAndAggregateUsageStats(now - 14 * 86_400_000L, now) }.getOrNull() ?: return emptyMap()
        val pm = context.packageManager
        fun audio(pkg: String) = pkg in KNOWN || runCatching { pm.getApplicationInfo(pkg, 0).category == ApplicationInfo.CATEGORY_AUDIO }.getOrDefault(false)
        return stats.filter { (pkg, _) -> pkg in installed && audio(pkg) }.mapValues { it.value.totalTimeForegroundServiceUsed }
    }
}
