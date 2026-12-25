package app.ultimate

import app.ultimate.inbox.Cheer
import app.ultimate.inbox.Cheers
import app.ultimate.inbox.Rec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class CheersTest {
    private val day = 86_400_000L; private val now = LocalDate.of(2026, 12, 24).atTime(18, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun n(text: String, title: String = "", at: Long = now - 1_000, pkg: String = "com.instagram.android", app: String = "Instagram", cat: String? = null) = Rec(pkg, app, at, title, text, category = cat)
    private fun one(text: String, title: String = "", pkg: String = "com.instagram.android") = Cheers.of(n(text, title, pkg = pkg))

    @Test fun `it reads who and how many`() {
        one("[bemo]: anna_k liked your reel.")!!.let { assertEquals(Cheer.Like, it.kind); assertEquals(listOf("anna_k"), it.who); assertEquals(1, it.count); assertEquals("reel", it.what) }
        one("anna, ben and 3 others liked your photo.")!!.let { assertEquals(5, it.count); assertEquals(listOf("anna", "ben"), it.who) }
        one("anna and 12 others liked your post")!!.let { assertEquals(13, it.count) }
        one("5 people liked your latest video", pkg = "com.zhiliaoapp.musically")!!.let { assertEquals(5, it.count); assertEquals("latest video", it.what); assertTrue(it.who.isEmpty()) }
        one("liked your video.", "Anna Lee", "com.zhiliaoapp.musically")!!.let { assertEquals(listOf("Anna Lee"), it.who) }
        one("Anna Lee reacted to your post: \"Big day\"", pkg = "com.facebook.katana")!!.let { assertEquals(Cheer.Like, it.kind) }
        one("Anna liked 2 of your posts", pkg = "com.twitter.android")!!.let { assertEquals(1, it.count) }
        one("ben commented on your video: so good")!!.let { assertEquals(Cheer.Comment, it.kind) }
        one("ben started following you.")!!.let { assertEquals(Cheer.Follow, it.kind) }
        one("Ben subscribed to your channel", pkg = "com.google.android.youtube")!!.let { assertEquals(Cheer.Follow, it.kind) }
        one("Someone liked your short")!!.let { assertEquals(1, it.count); assertTrue(it.who.isEmpty()) }
        one("Your video has 1.2K likes", pkg = "com.google.android.youtube")!!.let { assertTrue(it.total); assertEquals(1_200, it.count) }
        one("You have 3 new followers")!!.let { assertEquals(3, it.count); assertEquals(Cheer.Follow, it.kind) }
    }

    @Test fun `it leaves everything else alone`() {
        assertNull(one("anna liked your message")); assertNull(one("anna: I liked your video a lot, call me", "anna")?.takeIf { it.who == listOf("anna") && it.kind == Cheer.Follow })
        assertNull(one("anna posted a new reel")); assertNull(one("See what your friends liked")); assertNull(one("anna and ben liked a post you may like"))
        assertNull(Cheers.of(n("anna liked your photo", pkg = "com.whatsapp"))); assertNull(Cheers.of(n("anna liked your photo", cat = "msg")))
        assertNull(one("I thought about it for a very long time and in the end everybody in the room liked your video"))
    }

    @Test fun `the same person counts once, and an update isn't added to what it replaces`() {
        val l = listOf(n("anna liked your reel"), n("anna and ben liked your reel"), n("anna, ben and 3 others liked your reel"), n("Anna liked your reel", at = now - 5_000)).mapNotNull(Cheers::of)
        assertEquals(5, Cheers.count(l, Cheer.Like)); assertEquals("5 people liked your reel on Instagram", Cheers.line(Cheers.sum(l).single()))
        // A running total is never added.
        assertEquals(5, Cheers.count(l + Cheers.of(n("Your reel has 100 likes"))!!, Cheer.Like))
    }

    @Test fun `it says it like a person`() {
        fun say(vararg t: String) = Cheers.news(t.mapNotNull { Cheers.of(n(it)) }, false)
        assertEquals("anna and ben liked your reel on Instagram.", say("anna and ben liked your reel")); assertEquals("Someone liked your reel on Instagram.", say("Someone liked your reel"))
        assertEquals("anna and ben liked your reel on Instagram. And cleo followed you on Instagram.", say("anna and ben liked your reel", "cleo started following you")); assertNull(say("nothing here"))
    }

    @Test fun `a best day needs days to compare with`() {
        fun likes(d: Int, k: Int) = (1..k).mapNotNull { Cheers.of(n("p$d$it liked your reel", at = now - d * day)) }
        val today = LocalDate.of(2026, 12, 24)
        assertFalse(Cheers.best(likes(0, 9), today, ZoneOffset.UTC)); assertTrue(Cheers.best(likes(0, 9) + likes(1, 2) + likes(3, 4) + likes(9, 8), today, ZoneOffset.UTC)); assertFalse(Cheers.best(likes(0, 9) + likes(1, 2) + likes(3, 4) + likes(9, 9), today, ZoneOffset.UTC))
    }

    @Test fun `it knows when you ask`() {
        listOf("how many likes did I get today", "who liked my video", "did anyone comment on my post", "any new followers", "how's my latest video doing", "who followed me this week").forEach { assertTrue(it, Cheers.asks(it)) }
        listOf("play songs I liked", "play my likes", "how was my last drive", "what did Sam text me", "remind me to comment on my post", "what's the weather like").forEach { assertFalse(it, Cheers.asks(it)) }
        val l = listOf(n("anna and ben liked your reel"), n("cleo commented on your reel: wow", at = now - 3 * day)).mapNotNull(Cheers::of)
        assertEquals("2 likes today", Cheers.tell("how many likes did I get today", l, now, ZoneOffset.UTC).title); assertEquals("1 comment in the last 7 days", Cheers.tell("any comments", l, now, ZoneOffset.UTC).title)
        assertEquals("No new followers yesterday that I saw", Cheers.tell("who followed me yesterday", l, now, ZoneOffset.UTC).title)
        assertEquals(listOf("anna" to 2), Cheers.fans(listOf(n("anna liked your reel"), n("anna liked your photo"), n("ben liked your photo")).mapNotNull(Cheers::of)))
    }
}
