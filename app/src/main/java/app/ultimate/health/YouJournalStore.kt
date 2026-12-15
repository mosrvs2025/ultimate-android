package app.ultimate.health

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Encrypted blob for one journal entry: random IV + GCM ciphertext (with auth tag). */
data class EncryptedPayload(val iv: ByteArray, val ciphertext: ByteArray)

/**
 * Encryption seam so production uses a non-exportable Android Keystore AES-256-GCM key while JVM and Robolectric
 * unit tests can exercise real AES-GCM round-trips and tamper/corruption cases without hardware Keystore.
 */
interface JournalCipher {
    /** Encrypts [plaintext] with [aad]. When [allowKeyGeneration] is false, refuses to create a new key if missing. */
    fun encrypt(plaintext: ByteArray, aad: ByteArray, allowKeyGeneration: Boolean = true): EncryptedPayload
    fun decrypt(payload: EncryptedPayload, aad: ByteArray): ByteArray
}

/**
 * Production AES-256-GCM cipher backed by a non-exportable Android Keystore key.
 * Each encryption generates a fresh randomized IV and binds [aad] (schema version + entry ID).
 *
 * Refuses to generate a replacement key when existing journal entries are present ([allowKeyGeneration] = false)
 * or when [alias] already exists in Keystore, so older entries remain readable after transient Keystore errors.
 */
class AndroidKeystoreJournalCipher internal constructor(
    private val alias: String,
    private val loadExistingKey: (String) -> SecretKey?,
    private val hasExistingAlias: (String) -> Boolean,
    private val createKey: (String) -> SecretKey,
) : JournalCipher {
    constructor(alias: String = DEFAULT_ALIAS) : this(
        alias = alias,
        loadExistingKey = { a ->
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            ks.getKey(a, null) as? SecretKey
        },
        hasExistingAlias = { a ->
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            ks.containsAlias(a)
        },
        createKey = { a ->
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER).apply {
                init(
                    KeyGenParameterSpec.Builder(
                        a,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .setRandomizedEncryptionRequired(true)
                        .build(),
                )
            }.generateKey()
        },
    )

    @Volatile private var cached: SecretKey? = null

    /** The existing key, or null. Never generates, so a read can't replace the key that sealed older entries. */
    private fun existingKey(): SecretKey? {
        cached?.let { return it }
        return loadExistingKey(alias)?.also { cached = it }
    }

    @Synchronized
    private fun secretKey(allowKeyGeneration: Boolean): SecretKey {
        existingKey()?.let { return it }
        check(allowKeyGeneration) {
            "Journal key is missing; refusing to create a new key while journal entries exist"
        }
        check(!hasExistingAlias(alias)) {
            "Journal key alias already exists but could not be loaded; refusing to overwrite it"
        }
        return createKey(alias).also { cached = it }
    }

    override fun encrypt(plaintext: ByteArray, aad: ByteArray, allowKeyGeneration: Boolean): EncryptedPayload {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey(allowKeyGeneration))
        cipher.updateAAD(aad)
        val ciphertext = cipher.doFinal(plaintext)
        return EncryptedPayload(iv = cipher.iv, ciphertext = ciphertext)
    }

    override fun decrypt(payload: EncryptedPayload, aad: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORM)
        val key = existingKey() ?: error("Journal key is missing")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, payload.iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(payload.ciphertext)
    }

    companion object {
        const val DEFAULT_ALIAS = "ultimate-you-journal-v1"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val TRANSFORM = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
    }
}

/** Real AES-256-GCM cipher with an in-memory key for JVM/Robolectric tests. */
class InMemoryAesGcmCipher(
    keyBytes: ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) },
) : JournalCipher {
    private val key = SecretKeySpec(keyBytes.copyOf(), "AES")
    private val random = SecureRandom()

    override fun encrypt(plaintext: ByteArray, aad: ByteArray, allowKeyGeneration: Boolean): EncryptedPayload {
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        val ct = cipher.doFinal(plaintext)
        return EncryptedPayload(iv = iv, ciphertext = ct)
    }

    override fun decrypt(payload: EncryptedPayload, aad: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, payload.iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(payload.ciphertext)
    }
}

/** Result of reading the encrypted journal file; surfaces corruption without crashing or wiping data. */
data class JournalReadResult(
    val entries: List<JournalEntry>,
    val unreadableEntries: Int = 0,
    val fileCorrupted: Boolean = false,
    val errorMessage: String? = null,
) {
    val hasCorruption: Boolean get() = fileCorrupted || unreadableEntries > 0
}

/** Result of a write operation on [YouJournalStore]. */
sealed interface JournalWriteResult {
    data object Ok : JournalWriteResult
    /** Refused to overwrite a corrupted journal file silently; caller should surface recovery/wipe UI. */
    data class BlockedByCorruption(val reason: String) : JournalWriteResult
    data class Failed(val reason: String) : JournalWriteResult
}

/**
 * Dedicated encrypted on-device health journal file (`you_journal.enc.json`) with atomic writes
 * (write `.tmp` -> fsync -> atomic rename).
 *
 * Security & durability properties:
 * - Stored in its own app-private file under `filesDir`, never in `SharedPreferences` and never in `KeyVault`.
 * - Each entry is individually encrypted with AES-GCM under a non-exportable Android Keystore key, with AAD
 *   binding the schema version and entry ID.
 * - Corrupted outer JSON or undecryptable entries never crash and are never silently wiped: unreadable raw
 *   envelopes are preserved across saves, and a corrupted outer file blocks silent overwrite until the user
 *   explicitly confirms a wipe.
 * - Excluded from cloud backup and device transfer (`allowBackup="false"`, `data_extraction_rules.xml`).
 * - Never included in You's "For your AI" (`AboutMe`) summary or any sharing flow.
 */
class YouJournalStore(
    private val file: File,
    private val cipher: JournalCipher = AndroidKeystoreJournalCipher(),
) {
    constructor(context: Context, cipher: JournalCipher = AndroidKeystoreJournalCipher()) :
        this(File(context.filesDir, DEFAULT_FILE_NAME), cipher)

    private val ioLock = Any()

    // Keep migration read-back and legacy cleanup in the same critical section as writes and wipes.
    internal fun <T> transaction(block: () -> T): T = synchronized(ioLock, block)
    private val _version = MutableStateFlow(0L)

    /** Increments whenever the journal changes so Today, BodyPulse and the Launcher card stay in sync. */
    val version: StateFlow<Long> = _version.asStateFlow()

    /** Reads and decrypts all readable entries from disk without modifying or wiping corrupted bytes. */
    fun read(): JournalReadResult = synchronized(ioLock) {
        readInternal().result
    }

    /** Inserts or replaces [entry] by its [JournalEntry.id] and writes atomically. */
    fun upsert(entry: JournalEntry): JournalWriteResult = synchronized(ioLock) {
        upsertAllLocked(listOf(entry))
    }

    /** Inserts or replaces multiple entries atomically (used by MoodLog migration). */
    fun upsertAll(entries: List<JournalEntry>): JournalWriteResult = synchronized(ioLock) {
        upsertAllLocked(entries)
    }

    /** Deletes a single entry by [id]. Unreadable entries (if any) are still preserved untouched. */
    fun delete(id: String): JournalWriteResult = synchronized(ioLock) {
        val snap = readInternal()
        if (snap.result.fileCorrupted) {
            return JournalWriteResult.BlockedByCorruption(snap.result.errorMessage ?: "Journal file is unreadable")
        }
        if (snap.hasUnreadableId(id)) return JournalWriteResult.BlockedByCorruption("Cannot delete an unreadable entry")
        val remaining = snap.rawEnvelopes.filterNot { it.optString("id") == id }
        val write = writeEnvelopesAtomically(remaining)
        if (write is JournalWriteResult.Ok) bump()
        write
    }

    /**
     * Permanently deletes the entire journal file (and any stale temp file).
     * Intended only after explicit user confirmation.
     */
    fun wipeAll(): Boolean = synchronized(ioLock) {
        val tmp = tempFile()
        if (tmp.exists() && !tmp.delete()) return false
        val deleted = if (file.exists()) runCatching { file.delete() }.getOrDefault(false) else true
        if (deleted) bump()
        deleted
    }

    /** Convenience helper to generate a unique entry ID. */
    fun newId(): String = UUID.randomUUID().toString()

    private fun upsertAllLocked(incoming: List<JournalEntry>): JournalWriteResult {
        if (incoming.isEmpty()) return JournalWriteResult.Ok
        val snap = readInternal()
        if (snap.result.fileCorrupted) {
            return JournalWriteResult.BlockedByCorruption(
                snap.result.errorMessage ?: "Journal file could not be read; existing data was kept intact",
            )
        }
        val incomingIds = incoming.map { it.id }.toSet()
        if (incomingIds.size != incoming.size) return JournalWriteResult.Failed("Duplicate entry ID")
        if (snap.result.hasCorruption && incomingIds.any { snap.hasUnreadableId(it) }) {
            return JournalWriteResult.BlockedByCorruption("Cannot replace an unreadable entry")
        }
        // Keep all existing envelopes (including any unreadable ones!) except IDs explicitly replaced.
        val allowKeyGeneration = snap.rawEnvelopes.isEmpty()
        val kept = snap.rawEnvelopes.filterNot { it.optString("id") in incomingIds }.toMutableList()
        for (entry in incoming) {
            val encoded = runCatching { encodeEnvelope(entry, allowKeyGeneration) }.getOrElse { e ->
                return JournalWriteResult.Failed(e.message ?: "Could not encrypt journal entry")
            }
            kept += encoded
        }
        val write = writeEnvelopesAtomically(kept)
        if (write is JournalWriteResult.Ok) bump()
        return write
    }

    private data class InternalSnapshot(
        val result: JournalReadResult,
        val rawEnvelopes: List<JSONObject>,
    ) {
        fun hasUnreadableId(id: String): Boolean =
            rawEnvelopes.count { it.optString("id") == id } > result.entries.count { it.id == id }
    }

    private fun readInternal(): InternalSnapshot {
        if (!file.exists()) {
            return InternalSnapshot(JournalReadResult(emptyList()), emptyList())
        }
        val rawText = runCatching { file.readText(Charsets.UTF_8) }.getOrElse { e ->
            return InternalSnapshot(
                JournalReadResult(
                    entries = emptyList(),
                    fileCorrupted = true,
                    errorMessage = "Could not read journal file: ${e.message ?: "I/O error"}",
                ),
                emptyList(),
            )
        }
        if (rawText.isBlank()) {
            return InternalSnapshot(
                JournalReadResult(
                    entries = emptyList(),
                    fileCorrupted = true,
                    errorMessage = "Journal file is empty or truncated; existing file preserved",
                ),
                emptyList(),
            )
        }
        val root = runCatching { JSONObject(rawText) }.getOrElse {
            return InternalSnapshot(
                JournalReadResult(
                    entries = emptyList(),
                    fileCorrupted = true,
                    errorMessage = "Journal file is not valid JSON; existing file preserved",
                ),
                emptyList(),
            )
        }
        val version = root.optInt("v", -1)
        val arr = root.optJSONArray("entries")
        if (version != SCHEMA_VERSION || arr == null) {
            return InternalSnapshot(
                JournalReadResult(
                    entries = emptyList(),
                    fileCorrupted = true,
                    errorMessage = "Journal file format is unrecognized (v=$version); existing file preserved",
                ),
                emptyList(),
            )
        }
        val entries = ArrayList<JournalEntry>(arr.length())
        val rawEnvelopes = ArrayList<JSONObject>(arr.length())
        val seen = mutableSetOf<String>()
        var unreadable = 0
        var lastErr: String? = null
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i)
            if (obj == null || !seen.add(obj.optString("id"))) {
                return InternalSnapshot(
                    JournalReadResult(emptyList(), fileCorrupted = true, errorMessage = "Malformed or duplicate journal record"),
                    emptyList(),
                )
            }
            rawEnvelopes += obj
            val decoded = runCatching { decodeEnvelope(obj) }
            if (decoded.isSuccess) {
                entries += decoded.getOrThrow()
            } else {
                unreadable++
                lastErr = decoded.exceptionOrNull()?.message ?: "Could not decrypt entry"
            }
        }
        return InternalSnapshot(
            result = JournalReadResult(
                entries = YouJournalMath.allNewestFirst(entries),
                unreadableEntries = unreadable,
                fileCorrupted = false,
                errorMessage = if (unreadable > 0) {
                    "$unreadable journal ${if (unreadable == 1) "entry" else "entries"} could not be decrypted and ${if (unreadable == 1) "was" else "were"} kept untouched (${lastErr ?: "key or data error"})"
                } else null,
            ),
            rawEnvelopes = rawEnvelopes,
        )
    }

    private fun encodeEnvelope(entry: JournalEntry, allowKeyGeneration: Boolean): JSONObject {
        val plainJson = serializeEntry(entry).toString().toByteArray(Charsets.UTF_8)
        val encrypted = cipher.encrypt(plainJson, aadFor(entry.id), allowKeyGeneration = allowKeyGeneration)
        return JSONObject().apply {
            put("id", entry.id)
            put("iv", encodeB64(encrypted.iv))
            put("ct", encodeB64(encrypted.ciphertext))
        }
    }

    private fun decodeEnvelope(obj: JSONObject): JournalEntry {
        val id = obj.optString("id", "").takeIf { it.isNotBlank() } ?: error("Missing entry id")
        val ivB64 = obj.optString("iv", "").takeIf { it.isNotBlank() } ?: error("Missing iv")
        val ctB64 = obj.optString("ct", "").takeIf { it.isNotBlank() } ?: error("Missing ciphertext")
        val payload = EncryptedPayload(iv = decodeB64(ivB64), ciphertext = decodeB64(ctB64))
        val plain = cipher.decrypt(payload, aadFor(id))
        val parsed = deserializeEntry(JSONObject(String(plain, Charsets.UTF_8)))
        check(parsed.id == id) { "Envelope id mismatch" }
        return parsed
    }

    private fun writeEnvelopesAtomically(envelopes: List<JSONObject>): JournalWriteResult {
        val root = JSONObject().apply {
            put("v", SCHEMA_VERSION)
            val arr = JSONArray()
            envelopes.forEach { arr.put(it) }
            put("entries", arr)
        }
        val bytes = root.toString().toByteArray(Charsets.UTF_8)
        val parent = file.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val tmp = tempFile()
        return runCatching {
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.flush()
                out.fd.sync()
            }
            if (!tmp.renameTo(file)) {
                // On rare filesystems where renameTo over an existing target returns false, fall back safely
                // without deleting the original until the replacement bytes are written.
                error("Atomic rename failed for ${file.name}")
            }
            JournalWriteResult.Ok
        }.getOrElse { e ->
            runCatching { if (tmp.exists()) tmp.delete() }
            JournalWriteResult.Failed(e.message ?: "Could not save journal file")
        }
    }

    private fun tempFile(): File = File(file.parentFile, "${file.name}.tmp")

    private fun bump() {
        _version.value = _version.value + 1L
    }

    private fun aadFor(id: String): ByteArray = "you-journal:v$SCHEMA_VERSION:$id".toByteArray(Charsets.UTF_8)

    private fun encodeB64(bytes: ByteArray): String = java.util.Base64.getEncoder().encodeToString(bytes)

    private fun decodeB64(text: String): ByteArray = java.util.Base64.getDecoder().decode(text)

    companion object {
        const val DEFAULT_FILE_NAME = "you_journal.enc.json"
        const val SCHEMA_VERSION = 1

        internal fun serializeEntry(e: JournalEntry): JSONObject = JSONObject().apply {
            put("id", e.id)
            put("day", e.day)
            put("atMs", e.atMs)
            put("mode", e.mode.name)
            e.legacyMoodIndex?.let { put("legacyMoodIndex", it.coerceIn(0, 3)) }
            e.mental?.let { put("mental", it.coerceIn(1, 5)) }
            e.emotional?.let { put("emotional", it.coerceIn(1, 5)) }
            e.feeling?.trim()?.takeIf { it.isNotEmpty() }?.let { put("feeling", it.take(CheckInPresets.MAX_TAG_LENGTH)) }
            e.physical?.let { put("physical", it.coerceIn(1, 5)) }
            e.soreness?.trim()?.takeIf { it.isNotEmpty() }?.let { put("soreness", it.take(CheckInPresets.MAX_TAG_LENGTH)) }
            e.spiritual?.let { put("spiritual", it.coerceIn(1, 5)) }
            e.practice?.trim()?.takeIf { it.isNotEmpty() }?.let { put("practice", it.take(CheckInPresets.MAX_TAG_LENGTH)) }
            e.note?.trim()?.takeIf { it.isNotEmpty() }?.let { put("note", it.take(CheckInPresets.MAX_NOTE_LENGTH)) }
            if (e.chakraRatings.isNotEmpty()) {
                val c = JSONObject()
                e.chakraRatings.forEach { (center, rating) -> c.put(center.id, rating.coerceIn(1, 5)) }
                put("chakras", c)
            }
        }

        internal fun deserializeEntry(o: JSONObject): JournalEntry {
            val id = o.getString("id")
            val day = o.getLong("day")
            val atMs = o.getLong("atMs")
            val mode = runCatching { CheckInMode.valueOf(o.optString("mode", CheckInMode.FullCheckIn.name)) }
                .getOrDefault(CheckInMode.FullCheckIn)
            fun optIntOrNull(key: String, min: Int, max: Int): Int? =
                if (o.has(key) && !o.isNull(key)) o.getInt(key).coerceIn(min, max) else null
            fun optTextOrNull(key: String): String? =
                if (o.has(key) && !o.isNull(key)) o.optString(key).trim().takeIf { it.isNotEmpty() } else null
            val chakras = LinkedHashMap<ChakraCenter, Int>()
            o.optJSONObject("chakras")?.let { cObj ->
                val keys = cObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val center = ChakraCenter.fromId(k) ?: continue
                    val value = runCatching { cObj.getInt(k) }.getOrNull() ?: continue
                    chakras[center] = value.coerceIn(1, 5)
                }
            }
            return JournalEntry(
                id = id,
                day = day,
                atMs = atMs,
                mode = mode,
                legacyMoodIndex = optIntOrNull("legacyMoodIndex", 0, 3),
                mental = optIntOrNull("mental", 1, 5),
                emotional = optIntOrNull("emotional", 1, 5),
                feeling = optTextOrNull("feeling"),
                physical = optIntOrNull("physical", 1, 5),
                soreness = optTextOrNull("soreness"),
                spiritual = optIntOrNull("spiritual", 1, 5),
                practice = optTextOrNull("practice"),
                note = optTextOrNull("note"),
                chakraRatings = chakras,
            )
        }
    }
}
