package app.ultimate

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The next one to work on this, whoever or whatever it is, starts from these pages. A release can't leave them behind. */
class HandoffTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "AGENTS.md").exists() }
    private fun read(p: String) = File(root, p).readText()
    @Test fun thePagesNameThisVersion() {
        val v = BuildConfig.VERSION_NAME; val state = read("docs/CURRENT_STATE.md")
        assertTrue("docs/CURRENT_STATE.md: Version should be $v (${BuildConfig.VERSION_CODE})", "**$v**, versionCode **${BuildConfig.VERSION_CODE}**" in state)
        val wear = read("wear/build.gradle.kts"); val name = Regex("versionName = \"([^\"]+)\"").find(wear)!!.groupValues[1]; val code = Regex("versionCode = (\\d+)").find(wear)!!.groupValues[1]
        assertTrue("docs/CURRENT_STATE.md: the watch app should be $name ($code)", "**$name**, versionCode **$code**" in state)
        assertTrue("AGENTS.md: Being built should say As of $v", "As of **$v**" in read("AGENTS.md")); assertTrue("CHANGELOG.md needs $v: python3 scripts/changelog-md.py", v in read("CHANGELOG.md"))
    }
    @Test fun everyPageItPointsToIsThere() {
        for (p in listOf("AGENTS.md", "CLAUDE.md", "docs/README.md", "docs/CURRENT_STATE.md")) Regex("\\]\\(([^)#:]+\\.md)").findAll(read(p)).map { it.groupValues[1] }.forEach { l -> assertTrue("$p points to $l", File(File(root, p).parentFile, l).exists()) }
    }
}
