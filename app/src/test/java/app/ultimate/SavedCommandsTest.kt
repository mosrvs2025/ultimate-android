package app.ultimate

import app.ultimate.air.CommandWire
import app.ultimate.air.WristCommand
import app.ultimate.air.WristCommands
import app.ultimate.air.WristRan
import app.ultimate.terminal.CommandTalk
import app.ultimate.terminal.DropMath
import app.ultimate.terminal.SavedCommand
import app.ultimate.terminal.SavedMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class)
class SavedCommandsTest {
    @Test fun keptAsTheyAre() {
        val l = listOf(SavedCommand("a", "Say \"hi\"", "echo \"it's | \$HOME\"\nls", true, "h1"), SavedCommand("b", "B", "b"))
        assertEquals(l, SavedMath.read(SavedMath.write(l))); assertEquals(emptyList<SavedCommand>(), SavedMath.read("[]"))
        assertEquals("the first time there is something to try", SavedMath.STARTERS, SavedMath.read(null)); assertTrue("nothing goes to the watch by itself", SavedMath.STARTERS.none { it.wrist })
        assertEquals("changed where it is", listOf("a", "b"), SavedMath.put(l, l[0].copy(name = "x")).map { it.id }); assertEquals(3, SavedMath.put(l, SavedCommand("c", "c", "c")).size)
    }
    @Test fun whatWasPrintedAsPlainWords() {
        assertEquals("ok done", SavedMath.plain("\u001b[1;32mok\u001b[0m done\r\n")); assertEquals("100%", SavedMath.plain("10%\r50%\r100%\r\n")); assertEquals("a\nb", SavedMath.plain("a\r\nb\n\n")); assertEquals("x", SavedMath.plain("\u001b]0;title\u0007x\u0007"))
        val long = (1..500).joinToString("\n") { "line $it" }; val t = SavedMath.tail(long, 100); assertTrue(t.length <= 102); assertTrue(t.endsWith("line 500")); assertTrue(t.lines()[1].startsWith("line ")); assertEquals("short", SavedMath.tail("short", 100))
    }
    @Test fun theWatchOnlySendsAnId() {
        val c = WristCommands(listOf(WristCommand("a", "Restart | the site\nnow", "Home server"), WristCommand("b", "B", "")), true); val back = CommandWire.read(CommandWire.write(c))!!
        assertEquals(listOf("Restart / the site now", "B"), back.all.map { it.name }); assertEquals("Home server", back.all[0].where); assertTrue(back.may); assertEquals("a", CommandWire.readRun(CommandWire.run("a"))); assertNull(CommandWire.readRun("cmd-run:")); assertNull(CommandWire.read(CommandWire.ASK))
        for (code in listOf(0, 127, null)) { val r = WristRan("a", code, 3, "two\nlines\n\nand more"); assertEquals(r, CommandWire.readRan(CommandWire.write(r))) }
        assertTrue(CommandWire.write(WristRan("a", 0, 1, "x".repeat(90_000))).length < 2_100); assertNull(CommandWire.readRan("cmd-ran:a\n0"))
    }
    @Test fun whatHeWritesIsReadCarefully() {
        assertEquals("ls -l", CommandTalk.read("```sh\n`ls -l`\n```")); assertEquals("uptime", CommandTalk.read("$ uptime")); assertNull(CommandTalk.read("NONE.")); assertNull(CommandTalk.read("")); assertNull(CommandTalk.read(null)); assertNull(CommandTalk.read("x".repeat(400)))
        listOf("rm -rf /sdcard/x", "ls | xargs rm ", "echo hi > a.txt", "find . -name '*.tmp' -delete", "cd x; mv a b", "pm uninstall a.b").forEach { assertTrue(it, CommandTalk.changes(it)) }
        listOf("ls -l", "find /sdcard -iname '*rm*' 2>/dev/null | wc -l", "top -b -n 1", "du -sh * 2>&1", "ls >/dev/null").forEach { assertFalse(it, CommandTalk.changes(it)) }
        assertEquals("How are you?", CommandTalk.said("How are you?", "")); val s = CommandTalk.said("newest?", "a\n" + "b".repeat(9_000) + "\nlast"); assertTrue(s.contains("last\n-----\nnewest?")); assertTrue(s.length < 6_100)
    }
    @Test fun howTallItIs() {
        assertEquals(500f, DropMath.height(0.5f, 1000f, 0f), 0.1f); assertEquals("over the keyboard", 588f, DropMath.height(0.9f, 1000f, 400f), 0.1f); assertTrue(DropMath.away(0.5f, -3f)); assertTrue(DropMath.away(0.1f, 0f)); assertFalse(DropMath.away(0.5f, 0.5f)); assertFalse(DropMath.away(0.3f, -0.4f))
    }
}
