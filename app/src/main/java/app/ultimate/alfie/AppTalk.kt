package app.ultimate.alfie

import android.content.Context
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.insights.KnownFixes
import app.ultimate.orb.Fresh
import app.ultimate.orb.FreshMemory
import app.ultimate.orb.FreshThing
import app.ultimate.orb.Tries
import app.ultimate.orb.TryState
import app.ultimate.orb.Verdict

/**
 * What he knows about himself: which version he is, when he got it, what came with it and which of it you have used. He is told only when the talk is about that,
 * or he would bring it up when you say you're tired. Pure but for [here]. Tried with scripts/brain/news.py.
 */
object AppTalk {
    private val APP = Regex("\\b(?:new|latest|other|these|this|your|some) (?:\\w+ )?(?:features?|things?|stuff|versions?|tricks?)\\b.*|\\b(?:features?|updat(?:e|es|ed|ing)|upgrad(?:e|ed|ing)|new version|beta)\\b|\\b(?:test(?:ing)?|try(?:ing)?|check(?:ing)?) (?:you|this|it|that|things|stuff|some|something|out)\\b|\\bjust testing\\b|\\bshould i try\\b|\\bcan you do now\\b|\\b(?:did|do) you (?:change|get (?:new|better|smarter))\\b", RegexOption.IGNORE_CASE)
    /** News, a phone or a car that got an update: not his. */
    private val OTHER = Regex("\\b(?:windows|iphone|ios|samsung|one ui|tesla|car|game|tv|laptop|router|recipe|restaurant|blood|exam|school|driving) ?(?:'s)?\\b.*\\b(?:updat|upgrad|test|feature|version)|\\b(?:blood|driving|math|covid) test|\\btest(?:ing)? (?:tomorrow|at school)", RegexOption.IGNORE_CASE)

    /** Whether [said] is about him and his updates. A short line right after one that was, still is. */
    fun about(said: String, before: String? = null): Boolean = !OTHER.containsMatchIn(said) &&
        (APP.containsMatchIn(said) || before != null && said.length < 45 && Regex("\\b(?:which|what|that|one|it|them|else|next|show)\\b", RegexOption.IGNORE_CASE).containsMatchIn(said) && about(before))

    /** The things of the last few versions he can name, newest first, that this phone has. */
    fun recent(current: String, tools: Set<String>, all: List<FreshThing> = Fresh.all): List<FreshThing> =
        all.filter { it.name != null && it.tool in tools && KnownFixes.compare(it.version, current) <= 0 }

    fun ago(ms: Long): String = (ms / 60_000).let { m -> when { m < 2 -> "just now"; m < 90 -> "$m minutes ago"; m < 36 * 60 -> "${(m + 30) / 60} hours ago"; else -> "${(m + 720) / 1440} days ago" } }

    /** The lines in front of his answer. */
    fun prompt(edition: String, version: String, since: Long, recent: List<FreshThing>, m: FreshMemory, tries: TryState): String {
        val broke = recent.filter { tries.answers[it.id]?.verdict == Verdict.No }; val used = recent.filter { it.id in m.done && it !in broke }; val open = recent.filter { it !in used && it !in broke }
        fun names(l: List<FreshThing>, n: Int) = l.take(n).joinToString("; ") { it.name!! }
        return buildString {
            append("You live in the app $edition, which the user updated to version $version ${ago(since)}. They are talking about you and what is new in you:\n")
            if (open.isNotEmpty()) append("- new, not tried yet: ${names(open, 3)}\n"); if (used.isNotEmpty()) append("- new, already used: ${names(used, 3)}\n"); if (broke.isNotEmpty()) append("- they told you this did not work: ${names(broke, 2)}\n")
            append("Say something about these by name, as things of yours. "); if (open.isNotEmpty()) append("Suggest one they haven't tried. "); append("Never invent a feature.\n")
        }
    }

    /** The one of [open] his answer names, so a button can take you there. */
    fun named(answer: String, open: List<FreshThing>): FreshThing? {
        fun words(s: String) = Regex("[a-z]{4,}").findAll(s.lowercase()).map { it.value }.filter { it !in DULL }.toSet()
        val a = words(answer); return open.map { it to words(it.name!!).count { w -> w in a } }.filter { it.second > 0 }.maxByOrNull { it.second }?.first
    }
    private val DULL = setOf("your", "their", "with", "that", "from", "them", "every", "where", "without", "through", "looks", "same", "each", "other", "things", "phone", "phones", "home", "real")

    // ---- On the phone ----

    private fun tools(c: Context) = (c.applicationContext as? UltimateApp)?.tools?.mapTo(HashSet()) { it.id }.orEmpty()
    fun open(c: Context): List<FreshThing> { val done = Fresh.memory(c).done; return recent(BuildConfig.VERSION_NAME, tools(c)).filter { it.id !in done } }
    fun here(c: Context, now: Long = System.currentTimeMillis()): String {
        val since = runCatching { now - c.packageManager.getPackageInfo(c.packageName, 0).lastUpdateTime }.getOrDefault(0L).coerceAtLeast(0)
        return prompt(c.applicationInfo.loadLabel(c.packageManager).toString(), BuildConfig.VERSION_NAME, since, recent(BuildConfig.VERSION_NAME, tools(c)), Fresh.memory(c), Tries.state(c).value ?: TryState())
    }
}
