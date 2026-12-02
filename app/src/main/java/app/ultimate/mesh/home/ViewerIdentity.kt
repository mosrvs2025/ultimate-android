package app.ultimate.mesh.home

import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PublicKey
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * Per-device identity for a viewer. Until 2.48.0 every paired device shared one secret (the pairing code), so a camera could not tell
 * its viewers apart, could not remove one without changing the code on every device, and any device could claim to be any other. Now each
 * viewing device owns an ECDSA P-256 key pair (on Android it lives in the hardware-backed Keystore and never leaves it) and signs every
 * camera request with it. The camera keeps a list of the public keys its owner approved ([ViewerGrants]); removing one revokes exactly that device.
 *
 * The pairing code still seals the traffic (so strangers cannot read it); the signature says *which* paired device is asking.
 */
interface ViewerSigner {
    /** X.509 (SubjectPublicKeyInfo) encoding of the public key. */
    val publicKey: ByteArray
    fun sign(message: ByteArray): ByteArray
}

/** A signer backed by an ordinary JVM key pair: used in tests and anywhere a Keystore is not available. */
class SoftwareSigner(private val pair: KeyPair = generate()) : ViewerSigner {
    override val publicKey: ByteArray get() = pair.public.encoded
    override fun sign(message: ByteArray): ByteArray = Signature.getInstance(ViewerAuth.ALGORITHM).run { initSign(pair.private); update(message); sign() }
    companion object {
        fun generate(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    }
}

/** A request proven to come from the holder of [fingerprint]'s private key. */
data class VerifiedViewer(val fingerprint: String, val publicKeyB64: String, val claimedName: String)

object ViewerAuth {
    const val ALGORITHM = "SHA256withECDSA"
    /** Longest a signed request stays acceptable. Short, because a request can only be used once anyway (see [ViewerGrants.firstUse]). */
    const val MAX_SKEW_MS = 30_000L
    private const val K_KEY = "vk"; private const val K_TS = "vts"; private const val K_NONCE = "vn"; private const val K_SIG = "vs"; private const val K_NAME = "vname"
    private val AUTH_KEYS = setOf(K_KEY, K_TS, K_NONCE, K_SIG, K_NAME)
    private val b64 = Base64.getUrlEncoder().withoutPadding()
    private val random = SecureRandom()

    /** A short public code for a key, shown on both phones so the owner can check that the device asking is the one they mean. "A1B2-C3D4". */
    fun fingerprint(publicKey: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(publicKey).take(4).joinToString("") { "%02X".format(it) }.let { it.substring(0, 4) + "-" + it.substring(4) }

    /** Everything that is signed: which camera, which command, the arguments (as a hash, so none can be changed), when, and a one-time nonce. */
    private fun message(cameraId: String, cmd: String, args: Map<String, String>, ts: Long, nonce: String, name: String): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        for ((k, v) in args.filterKeys { it !in AUTH_KEYS }.toSortedMap()) { digest.update(k.toByteArray()); digest.update(0); digest.update(v.toByteArray()); digest.update(1) }
        // The name the viewer shows is signed too: whoever sits on the wire cannot relabel a device in the camera's notification.
        return ("ua-cam-v2|$cameraId|$cmd|$ts|$nonce|" + b64.encodeToString(name.toByteArray()) + "|" + b64.encodeToString(digest.digest())).toByteArray()
    }

    private fun cleanName(name: String) = name.filterNot(Char::isISOControl).take(40)

    private val p256: ECParameterSpec by lazy { AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }.getParameterSpec(ECParameterSpec::class.java) }

    /** Only an ordinary P-256 key is a viewer key: nothing else can be what [fingerprint] and the grant list expect. */
    private fun isP256(key: PublicKey): Boolean = key is ECPublicKey && key.params.order == p256.order && key.params.curve == p256.curve && key.params.generator == p256.generator && key.params.cofactor == p256.cofactor

    /** [args] plus the proof. [cameraId] is the mesh id of the camera the request is for, so a request meant for one camera is useless at another. */
    fun sign(signer: ViewerSigner, cameraId: String, cmd: String, args: Map<String, String>, viewerName: String, now: Long): Map<String, String> {
        val nonce = ByteArray(12).also { random.nextBytes(it) }.let { b64.encodeToString(it) }
        val name = cleanName(viewerName)
        val sig = signer.sign(message(cameraId, cmd, args, now, nonce, name))
        return args + mapOf(K_KEY to b64.encodeToString(signer.publicKey), K_TS to now.toString(), K_NONCE to nonce, K_SIG to b64.encodeToString(sig), K_NAME to name)
    }

    /** The arguments without the proof, for the code that acts on the request. */
    fun strip(args: Map<String, String>): Map<String, String> = args.filterKeys { it !in AUTH_KEYS }

    /** The nonce of a signed request, for one-time-use checks. */
    fun nonceOf(args: Map<String, String>): String? = args[K_NONCE]

    /** Returns the viewer whose key signed this request, or null if the proof is missing, malformed, stale, for another camera or command, or does not verify. */
    fun verify(cameraId: String, cmd: String, args: Map<String, String>, now: Long): VerifiedViewer? {
        val keyText = args[K_KEY] ?: return null; val sigText = args[K_SIG] ?: return null; val nonce = args[K_NONCE] ?: return null
        val ts = args[K_TS]?.toLongOrNull() ?: return null
        if (kotlin.math.abs(now - ts) > MAX_SKEW_MS || nonce.length !in 8..32) return null
        return try {
            val keyBytes = Base64.getUrlDecoder().decode(keyText)
            if (keyBytes.size > 200) return null
            val key: PublicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(keyBytes))
            if (!isP256(key)) return null
            val name = args[K_NAME].orEmpty()
            val ok = Signature.getInstance(ALGORITHM).run { initVerify(key); update(message(cameraId, cmd, args, ts, nonce, name)); verify(Base64.getUrlDecoder().decode(sigText)) }
            if (ok) VerifiedViewer(fingerprint(keyBytes), keyText, cleanName(name)) else null
        } catch (e: Exception) { null }
    }
}
