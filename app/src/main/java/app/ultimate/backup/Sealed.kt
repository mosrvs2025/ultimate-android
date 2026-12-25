package app.ultimate.backup

import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Not one of ours, or too new. */
class NotABackup(m: String) : IOException(m)
/** The password is wrong, or the file was changed or cut short: the two can't be told apart, so it says both. */
class Locked : IOException("That password doesn't open it, or the file is damaged.")

/**
 * A stream locked with a password: AES-256-GCM in pieces of 64 KB, each numbered and the last one marked, so nothing can be changed, reordered, left out or cut
 * off without it being noticed. The key comes from the password with PBKDF2 and a salt of its own, so no two files share a key.
 */
object Sealed {
    private val MAGIC = "ULTBAK1\n".toByteArray(Charsets.US_ASCII)
    private const val PIECE = 64 * 1024
    const val ROUNDS = 600_000

    private fun key(password: CharArray, salt: ByteArray, rounds: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, rounds, 256)
        try { return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES") } finally { spec.clearPassword() }
    }
    private fun nonce(n: Long, last: Boolean): ByteArray = ByteBuffer.allocate(12).putLong(n).putInt(if (last) 1 else 0).array()

    /** Close it: without the last piece the file won't open. */
    fun lock(out: OutputStream, password: CharArray, rounds: Int = ROUNDS): OutputStream {
        val head = ByteBuffer.allocate(28).put(MAGIC).putInt(rounds).put(ByteArray(16).also { SecureRandom().nextBytes(it) }).array(); val key = key(password, head.copyOfRange(12, 28), rounds); out.write(head)
        return object : OutputStream() {
            private val buf = ByteArray(PIECE); private var have = 0; private var n = 0L; private var shut = false
            private fun piece(last: Boolean) { val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce(n++, last))); updateAAD(head) }; val b = c.doFinal(buf, 0, have)
                out.write(ByteBuffer.allocate(5).putInt(b.size).put(if (last) 1 else 0).array()); out.write(b); have = 0 }
            override fun write(b: Int) { if (have == PIECE) piece(false); buf[have++] = b.toByte() }
            override fun write(b: ByteArray, off: Int, len: Int) { var o = off; var l = len; while (l > 0) { if (have == PIECE) piece(false); val k = minOf(l, PIECE - have); System.arraycopy(b, o, buf, have, k); have += k; o += k; l -= k } }
            override fun close() { if (!shut) { shut = true; piece(true); out.flush(); out.close() } }
        }
    }

    fun open(from: InputStream, password: CharArray): InputStream {
        val d = DataInputStream(from); val head = ByteArray(28)
        try { d.readFully(head) } catch (_: EOFException) { throw NotABackup("That isn't an Ultimate backup.") }
        if (!head.copyOf(8).contentEquals(MAGIC)) throw NotABackup("That isn't an Ultimate backup.")
        val rounds = ByteBuffer.wrap(head, 8, 4).int; if (rounds !in 1_000..5_000_000) throw NotABackup("That backup is damaged.")
        val key = key(password, head.copyOfRange(12, 28), rounds)
        return object : InputStream() {
            private var buf = ByteArray(0); private var at = 0; private var n = 0L; private var end = false
            private fun more(): Boolean {
                while (at == buf.size) { if (end) return false
                    try { val size = d.readInt(); val last = d.readByte().toInt() == 1; if (size !in 16..PIECE + 16) throw Locked(); val b = ByteArray(size); d.readFully(b)
                        buf = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, nonce(n++, last))); updateAAD(head) }.doFinal(b); at = 0; end = last
                    } catch (_: EOFException) { throw Locked() } catch (_: java.security.GeneralSecurityException) { throw Locked() } }
                return true }
            override fun read(): Int = if (more()) buf[at++].toInt() and 0xff else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int { if (len == 0) return 0; if (!more()) return -1; val k = minOf(len, buf.size - at); System.arraycopy(buf, at, b, off, k); at += k; return k }
            override fun close() = d.close()
        }
    }
}
