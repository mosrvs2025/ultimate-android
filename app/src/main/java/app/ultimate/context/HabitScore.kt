package app.ultimate.context

/** How the guesses did over your last opens. [spoke]: how often it offered something at all; [plain]: how often your two most opened apps would have been right. */
data class HabitScore(val opens: Int, val spoke: Int, val right: Int, val plain: Int) {
    /** Said only once there is enough to mean something, and whichever way it turned out. */
    val line: String? get() {
        if (opens < 30) return null
        if (spoke == 0) return "It hasn't been sure enough to guess in your last $opens opens."
        fun pc(a: Int, b: Int) = "${Math.round(a * 100f / b)}%"
        return "Over your last $opens opens it guessed $spoke times and was right ${pc(right, spoke)} of them. Always offering your two most opened apps would be right ${pc(plain, opens)} of the time."
    }

    companion object {
        const val KEEP = 200
        /** One letter an open: whether it offered, whether that was right, and whether the plain guess was. No app names are kept. */
        fun add(marks: String, opened: String, offered: List<String>, most: List<String>): String {
            val c = when { offered.isEmpty() -> 'n'; opened in offered -> 'r'; else -> 'w' }
            return (marks + if (opened in most) c.uppercaseChar() else c).takeLast(KEEP)
        }
        fun read(marks: String) = HabitScore(marks.length, marks.count { it.lowercaseChar() != 'n' }, marks.count { it.lowercaseChar() == 'r' }, marks.count { it.isUpperCase() })
    }
}
