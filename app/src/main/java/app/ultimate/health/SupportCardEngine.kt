package app.ultimate.health

import android.content.Context

/**
 * Gentle, optional support card decision logic.
 *
 * Shows only after sustained clearly low reflective scores (strictly below [LOW_THRESHOLD], so a "Meh" mood of 2.0
 * is not treated as a low day) across [MIN_LOW_DAYS]+ distinct days within a [WINDOW_DAYS]-day window, with at least
 * one low day in the last [RECENT_GRACE_DAYS] days so older dips do not resurface after brighter days. Respects snooze
 * and dismiss cooldowns so it never nags.
 */
object SupportCardEngine {
    const val LOW_THRESHOLD = 2.0
    const val MIN_LOW_DAYS = 3
    const val WINDOW_DAYS = 5
    const val RECENT_GRACE_DAYS = 2
    const val SNOOZE_MS = 3 * 86_400_000L
    const val DISMISS_MS = 7 * 86_400_000L

    const val HELPLINE_TEL_URI = "tel:988"
    const val HELPLINE_WEB_URL = "https://findahelpline.com/"

    data class Assessment(
        val shouldShow: Boolean,
        val lowDayCount: Int,
        val inCooldown: Boolean,
    )

    fun assess(
        entries: List<JournalEntry>,
        todayEpochDay: Long,
        nowMs: Long,
        cooldownUntilMs: Long,
    ): Assessment {
        if (nowMs < cooldownUntilMs) {
            return Assessment(shouldShow = false, lowDayCount = 0, inCooldown = true)
        }
        val windowStart = todayEpochDay - (WINDOW_DAYS - 1)
        val lowDays = (windowStart..todayEpochDay).filter { day ->
            val score = YouJournalMath.dayReflectiveScore(entries, day)
            score != null && score < LOW_THRESHOLD
        }
        val hasRecentLow = lowDays.any { it >= todayEpochDay - (RECENT_GRACE_DAYS - 1) }
        val show = lowDays.size >= MIN_LOW_DAYS && hasRecentLow
        return Assessment(shouldShow = show, lowDayCount = lowDays.size, inCooldown = false)
    }

    fun nextSnoozeUntil(nowMs: Long): Long = nowMs + SNOOZE_MS
    fun nextDismissUntil(nowMs: Long): Long = nowMs + DISMISS_MS
}

/** Lightweight non-sensitive cooldown storage for the optional support card (stores only a timestamp). */
class SupportCardPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("you_support_state", Context.MODE_PRIVATE)

    fun cooldownUntilMs(): Long = prefs.getLong(KEY_COOLDOWN_UNTIL, 0L)

    fun snooze(nowMs: Long = System.currentTimeMillis()) {
        prefs.edit().putLong(KEY_COOLDOWN_UNTIL, SupportCardEngine.nextSnoozeUntil(nowMs)).apply()
    }

    fun dismiss(nowMs: Long = System.currentTimeMillis()) {
        prefs.edit().putLong(KEY_COOLDOWN_UNTIL, SupportCardEngine.nextDismissUntil(nowMs)).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val KEY_COOLDOWN_UNTIL = "cooldown_until_ms"
    }
}
