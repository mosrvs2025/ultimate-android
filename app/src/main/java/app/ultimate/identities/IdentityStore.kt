package app.ultimate.identities

import android.content.Context
import java.io.File

/**
 * Local-only persistence for Identities in app-private storage (`filesDir/identities.json`).
 *
 * Uses atomic temp-file writes so a crash cannot truncate stored places, keeps the per-install
 * cryptographic salt in private SharedPreferences, recovers gracefully from corrupt files, and
 * supports one-tap full deletion. Nothing ever leaves the device.
 */
class IdentityStore(context: Context) {
    private val appContext = context.applicationContext
    private val file = File(appContext.filesDir, FILE_NAME)
    private val tmpFile = File(appContext.filesDir, "$FILE_NAME.tmp")
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    /** Returns this install's random 256-bit salt, creating and persisting it once on first use. */
    fun installSalt(): String = synchronized(lock) {
        val existing = prefs.getString(KEY_SALT, null)
        if (existing != null && existing.length >= 16) return existing
        val fresh = RadioHasher.generateSalt()
        prefs.edit().putString(KEY_SALT, fresh).apply()
        fresh
    }

    fun hasher(): RadioHasher = RadioHasher(installSalt())

    fun load(): IdentityStoreCodec.DecodeResult = synchronized(lock) {
        if (!file.exists()) return IdentityStoreCodec.DecodeResult(IdentityStorageData())
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
        val decoded = IdentityStoreCodec.decode(raw)
        if (decoded.recoveredFromCorrupt) {
            // Replace corrupt file with a clean empty envelope so the next load is healthy.
            writeAtomically(IdentityStoreCodec.encode(decoded.data))
        }
        decoded
    }

    fun save(data: IdentityStorageData) = synchronized(lock) {
        writeAtomically(IdentityStoreCodec.encode(data))
    }

    fun exportJson(data: IdentityStorageData): String =
        IdentityStoreCodec.encode(data, pretty = true)

    /** Deletes all persisted places, labeled examples, settings and rotates the install salt. */
    fun deleteAll(rotateSalt: Boolean = true) = synchronized(lock) {
        runCatching { if (file.exists()) file.delete() }
        runCatching { if (tmpFile.exists()) tmpFile.delete() }
        val editor = prefs.edit().clear()
        if (rotateSalt) {
            editor.putString(KEY_SALT, RadioHasher.generateSalt())
        }
        editor.apply()
    }

    fun storageBytes(): Long = synchronized(lock) {
        if (file.exists()) runCatching { file.length() }.getOrDefault(0L) else 0L
    }

    private fun writeAtomically(text: String) {
        runCatching {
            file.parentFile?.mkdirs()
            tmpFile.writeText(text, Charsets.UTF_8)
            if (!tmpFile.renameTo(file)) {
                file.writeText(text, Charsets.UTF_8)
                tmpFile.delete()
            }
        }
    }

    companion object {
        const val FILE_NAME = "identities.json"
        private const val PREFS_NAME = "identities_meta"
        private const val KEY_SALT = "install_salt"
    }
}
