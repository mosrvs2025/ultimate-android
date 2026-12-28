package app.ultimate.whisper

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** What phones say to each other in sound. Pure. */
sealed interface Call {
    /** "Who's there?" with a number nobody has heard before. */ class Who(val nonce: ByteArray) : Call
    /** "Me." Only right for the number it answers, or for this half minute when nobody asked. */ class Me(val proof: ByteArray) : Call
    /** For your own devices only. */ class Private(val box: ByteArray) : Call
    /** For anyone who listens. */ data class Open(val text: String) : Call
    data class Sos(val text: String) : Call
}

/**
 * Who said it, and that it is really them. Your devices share a secret (from the Octopus Mesh code). A device proves itself with a stamp made from the
 * secret, its own name and the number it was just asked with, so a recording of an earlier answer is wrong. Someone without the secret hears
 * different numbers every time and can't follow a device around by them.
 */
class WhisperTalk(secret: String, private val me: String, private val random: SecureRandom = SecureRandom()) {
    private fun key(use: String) = MessageDigest.getInstance("SHA-256").digest("whisper 1 $use ".toByteArray() + root).copyOf(16)
    private val root = secret.toByteArray(); private val sign = key("sign"); private val hide = key("hide")
    private fun mac(vararg b: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(sign, "HmacSHA256")); b.forEach { update(it.size.toByte()); update(it) } }.doFinal()
    private fun stamp(who: String, about: ByteArray) = mac("me".toByteArray(), who.toByteArray(), about).copyOf(PROOF)
    private fun now(ms: Long) = "t${ms / WINDOW}".toByteArray()

    private var asked: ByteArray? = null; private var askedAt = 0L
    fun ask(ms: Long): Call.Who = Call.Who(ByteArray(4).also(random::nextBytes)).also { asked = it.nonce; askedAt = ms }
    fun answer(w: Call.Who) = Call.Me(stamp(me, w.nonce))
    fun hello(ms: Long) = Call.Me(stamp(me, now(ms)))
    /** Which of [known] this is, or null for a stranger, a recording or a guess. */
    fun who(m: Call.Me, known: Collection<String>, ms: Long): String? { val about = listOfNotNull(asked?.takeIf { ms - askedAt in 0..ASK }) + listOf(now(ms), now(ms - WINDOW), now(ms + WINDOW)); return known.firstOrNull { k -> k != me && about.any { MessageDigest.isEqual(stamp(k, it), m.proof) } } }

    private fun cipher(iv: ByteArray, b: ByteArray) = Cipher.getInstance("AES/CTR/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(hide, "AES"), IvParameterSpec(iv.copyOf(16))) }.doFinal(b)
    /** A message only your devices can read, with who it is from inside. */
    fun seal(text: String, ms: Long): Call.Private { val iv = ByteArray(8).also(random::nextBytes); val body = cipher(iv, stamp(me, "from".toByteArray() + iv).copyOf(3) + cut(text, TEXT).toByteArray()); return Call.Private(iv + body + mac(iv, body, now(ms)).copyOf(8)) }
    /** Who it is from (null when not one of [known]) and what it says; null when it isn't for you, was changed, or is an old recording. */
    fun open(p: Call.Private, known: Collection<String>, ms: Long): Pair<String?, String>? { if (p.box.size < 19) return null; val iv = p.box.copyOf(8); val body = p.box.copyOfRange(8, p.box.size - 8); val tag = p.box.copyOfRange(p.box.size - 8, p.box.size)
        if (listOf(ms, ms - WINDOW, ms + WINDOW).none { MessageDigest.isEqual(mac(iv, body, now(it)).copyOf(8), tag) }) return null
        val b = cipher(iv, body); val from = b.copyOf(3); return known.firstOrNull { stamp(it, "from".toByteArray() + iv).copyOf(3).contentEquals(from) } to String(b, 3, b.size - 3) }

    companion object {
        const val PROOF = 6; const val WINDOW = 30_000L; const val ASK = 12_000L
        /** The longest text, in bytes. */ const val TEXT = WhisperCode.MOST - 19
        fun cut(t: String, most: Int): String { var s = t.trim(); while (s.toByteArray().size > most) s = s.dropLast(if (s.length > 1 && s[s.length - 1].isLowSurrogate()) 2 else 1); return s }
        fun write(c: Call): FloatArray = when (c) { is Call.Who -> WhisperCode.write(1, c.nonce); is Call.Me -> WhisperCode.write(2, c.proof); is Call.Private -> WhisperCode.write(3, c.box); is Call.Open -> WhisperCode.write(4, cut(c.text, WhisperCode.MOST).ifEmpty { "?" }.toByteArray()); is Call.Sos -> WhisperCode.write(5, cut(c.text, WhisperCode.MOST).ifEmpty { "SOS" }.toByteArray(), loud = 0.8f) }
        fun read(h: WhisperCode.Heard): Call? = when (h.kind) { 1 -> Call.Who(h.message).takeIf { h.message.size == 4 }; 2 -> Call.Me(h.message).takeIf { h.message.size == PROOF }; 3 -> Call.Private(h.message); 4 -> Call.Open(String(h.message)); 5 -> Call.Sos(String(h.message)); else -> null }
    }
}
