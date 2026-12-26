package app.ultimate.context

/** Turns the habit model's coarse reasons into something a person would say. Null when it can't be said well, so nothing odd is shown. */
object HabitWords {
    fun say(reason: String, name: (String) -> String?): String? = when (reason) {
        "early" -> "early in the morning"; "morning" -> "in the morning"; "afternoon" -> "in the afternoon"; "evening" -> "in the evening"; "night" -> "at night"
        "weekend" -> "on weekends"; "weekday" -> "on weekdays"
        "charging" -> "while it charges"; "not charging" -> "on battery"
        "headphones" -> "with headphones in"; "not headphones" -> "without headphones"
        "wifi" -> "on Wi-Fi"; "not wifi" -> "away from Wi-Fi"
        "at home" -> "at home"; "at work" -> "at work"; "at the gym" -> "at the gym"
        "walking" -> "on a walk"; "running" -> "on a run"; "driving" -> "in the car"
        else -> if (reason.startsWith("after ")) name(reason.removePrefix("after "))?.takeIf { it.isNotBlank() }?.let { "after $it" } else null
    }
    fun first(reasons: List<String>, name: (String) -> String?): String? = reasons.firstNotNullOfOrNull { say(it, name) }
}
