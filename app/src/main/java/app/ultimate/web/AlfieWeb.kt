package app.ultimate.web

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.ultimate.alfie.Conversation
import app.ultimate.alfie.LocalChat
import app.ultimate.orb.Buddy
import app.ultimate.orb.BuddyLook
import app.ultimate.orb.Called
import app.ultimate.orb.Fresh
import app.ultimate.orb.Thought
import app.ultimate.orb.ThoughtKind
import app.ultimate.orb.Travel
import app.ultimate.orb.alfieBack
import app.ultimate.orb.alfieFront
import app.ultimate.sky.GalaxyShader
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Him in a browser on a computer, a tablet or a TV: the page the phone serves at /alfie, over your own Wi-Fi. One of him: while he is there he is not
 * on the phone. The newest page has him. What he says there about the phone is only small talk; your reminders and messages stay on the phone.
 */
object AlfieWeb : Travel.Place {
    class Reply(val status: Int, val type: String, val body: ByteArray)

    override val id = Travel.WEB; override val label = "computer"
    private val inbox = WebNodes(); private var page: String? = null; private var app: Context? = null
    private val memory = Conversation(knows = false); private val thinking = java.util.concurrent.atomic.AtomicBoolean(false)
    override val open: Boolean get() = inbox.list().any { it.id == page }
    override val known: Boolean get() = open

    private fun tell(type: String, vararg more: Pair<String, String>) = page?.let { p -> inbox.send(p, JSONObject().put("type", type).apply { more.forEach { put(it.first, it.second) } }.toString()) } ?: false
    override suspend fun ask(args: Map<String, String>): String? = when (args["do"]) {
        Travel.CALL -> { tell("back"); null }
        Travel.COME -> if (tell("come", "wall" to (args["wall"] ?: "Left"), "y" to (args["y"] ?: "0.4"))) null else "its page is closed"
        else -> "not there"
    }
    override fun say(t: Thought) { if (chatty(t.kind)) tell("say", "text" to t.text, "mood" to t.mood.name) }
    internal fun chatty(k: ThoughtKind) = k == ThoughtKind.Play || k == ThoughtKind.Vibe

    private fun json(o: JSONObject, status: Int = 200) = Reply(status, "application/json; charset=utf-8", o.toString().toByteArray())
    private fun no(why: String, status: Int = 409) = json(JSONObject().put("error", why), status)
    private fun look(c: Context) = Buddy.look(c).let { if (it == BuddyLook.Plain) BuddyLook.Dots else it }

    /** [ours]: the page's own header came with it, which another website can't add. Everything that does something needs it. */
    fun handle(c: Context, method: String, path: String, q: Map<String, String>, ours: Boolean, length: Int, input: InputStream): Reply {
        if (app == null) { app = c.applicationContext; Travel.place(this) }
        if (method == "GET") return when (path) {
            "" -> Reply(200, "text/html; charset=utf-8", c.assets.open("alfie.html").use { it.readBytes() })
            "sky" -> Reply(200, "text/plain; charset=utf-8", GalaxyShader.TEXT.toByteArray())
            "me" -> json(JSONObject().put("name", Called.now).put("look", look(c).name).put("style", Buddy.style(c).encode()).put("phone", android.os.Build.MODEL).put("brain", LocalChat.engine?.ready(c) == true))
            "back.png" -> Reply(200, "image/png", picture(c, true)); "front.png" -> Reply(200, "image/png", picture(c, false))
            "poll" -> inbox.poll(q["id"].orEmpty())?.let { Reply(200, "application/json", ("{\"items\":[" + it.joinToString(",") + "]}").toByteArray()) } ?: no("open again", 404)
            else -> no("Not found", 404)
        }
        if (method != "POST") return no("Not allowed", 405)
        if (!ours) return no("Open this from his page.", 403)
        val mine = q["id"] != null && q["id"] == page
        return when (path) {
            "open" -> { val n = inbox.hello(q["id"], "", "", 0, 0); if (page != null && page != n.id) tell("moved"); page = n.id; Fresh.did(c, "screens"); Travel.calledTo(c, id, label); json(JSONObject().put("id", n.id)) }
            "home" -> { if (mine) { page = null; Travel.closed(c, id) }; json(JSONObject()) }
            "hop" -> if (!mine) no("he is on another page") else Travel.hop(c, id, label, q["wall"], q["y"])?.let { no(it) } ?: json(JSONObject())
            "link" -> { val u = body(length, input)?.trim().orEmpty(); if (!mine) no("he is on another page") else if (!link(u)) no("I can only carry web links") else { parcel(c, u); json(JSONObject()) } }
            "ask" -> { val said = body(length, input)?.trim().orEmpty().take(800); if (!mine) no("he is on another page") else if (said.isEmpty()) no("Say something") else answer(c, said) }
            else -> no("Not found", 404)
        }
    }

    internal fun link(u: String) = u.length < 4_000 && (u.startsWith("https://") || u.startsWith("http://")) && u.none { it.isWhitespace() }
    private fun body(length: Int, input: InputStream): String? { if (length !in 1..16_000) return null; val b = ByteArray(length); var n = 0; while (n < length) { val r = input.read(b, n, length - n); if (r < 0) return null; n += r }; return String(b) }
    private fun parcel(c: Context, u: String) {
        val go = PendingIntent.getActivity(c, u.hashCode(), Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        Travel.events.tryEmit(Travel.Event.Parcel("From your computer: ${Uri.parse(u).host ?: "a link"}", go))
    }
    /** Only his own brain answers, on the phone; without one he says so. One question at a time. */
    private fun answer(c: Context, said: String): Reply {
        val brain = LocalChat.engine?.takeIf { it.ready(c) } ?: return no("I need my brain for that. Give me one on your phone first: my page, Give him a brain")
        if (!thinking.compareAndSet(false, true)) return no("One thing at a time!")
        return try { runBlocking { withTimeoutOrNull(100_000) { brain.answer(c, said, memory) } }?.let { json(JSONObject().put("text", it)) } ?: no("I lost my train of thought. Say that again?") } catch (e: Exception) { no("My brain hiccuped. Try again?") } finally { thinking.set(false) }
    }

    /** Him in his clothes, without a face: [back] is his body and cape, else what goes over the face. He is half as wide as the picture, so hats fit. */
    internal fun picture(c: Context, back: Boolean, px: Int = 640): ByteArray {
        val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888); val s = Size(px.toFloat(), px.toFloat()); val mid = Offset(px / 2f, px / 2f)
        CanvasDrawScope().draw(Density(2f), LayoutDirection.Ltr, Canvas(b.asImageBitmap()), s) { if (back) alfieBack(look(c), Buddy.style(c), px / 2f, mid) else alfieFront(Buddy.style(c), px / 2f, mid) }
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
}
