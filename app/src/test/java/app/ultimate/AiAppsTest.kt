package app.ultimate

import app.ultimate.voice.AiApp
import app.ultimate.voice.AiApps
import org.junit.Assert.assertEquals
import org.junit.Test

class AiAppsTest {
    private fun app(p: String, l: String = p) = AiApp(p, l)
    private val phone = listOf(app("com.poetry", "Poetry"), app("some.bot", "Grok Bot"), app("com.google.android.apps.bard", "Gemini"), app("com.openai.chatgpt", "ChatGPT"), app("com.anthropic.claude", "Claude"), app("mail", "Mail"), app("ai.perplexity", "Perplexity"))

    @Test fun findsThemByPackageOrName() = assertEquals(listOf("Claude", "ChatGPT", "Gemini", "Grok Bot", "Perplexity"), AiApps.found(phone).map { it.label })

    @Test fun startsWithYourFavouritesInYourOrder() {
        val f = AiApps.found(phone)
        assertEquals(listOf("com.openai.chatgpt", "some.bot", "com.anthropic.claude", "com.google.android.apps.bard"), AiApps.first(f, listOf("mail", "com.openai.chatgpt", "some.bot")))
        assertEquals(3, AiApps.first(f, emptyList()).size)
    }

    @Test fun whatYouChoseStaysEvenWhenThatIsNothing() {
        val f = AiApps.found(phone)
        assertEquals(emptyList<AiApp>(), AiApps.row(f, emptyList(), listOf("com.openai.chatgpt")))
        assertEquals(listOf("Gemini", "Claude"), AiApps.row(f, listOf("com.google.android.apps.bard", "gone", "com.anthropic.claude"), emptyList()).map { it.label })
        assertEquals(listOf("a", "c", "b"), AiApps.toggle(AiApps.toggle(listOf("a", "b", "c"), "b"), "b"))
    }
}
