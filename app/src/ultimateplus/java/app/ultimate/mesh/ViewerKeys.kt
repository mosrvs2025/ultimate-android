package app.ultimate.mesh

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import app.ultimate.mesh.home.SoftwareSigner
import app.ultimate.mesh.home.ViewerAuth
import app.ultimate.mesh.home.ViewerSigner
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/**
 * This phone's identity as a viewer: an ECDSA P-256 key in the hardware-backed Keystore (it cannot be copied off the phone). A camera
 * lists the public key's short code (shown on both phones) and approves or revokes exactly this phone by it. If a phone's Keystore refuses
 * EC keys, a key held in memory is used instead and the phone must be approved again after each restart; the screen then says so.
 */
object ViewerKeys {
    private const val ALIAS = "ultimate-viewer-id"
    @Volatile private var signer: ViewerSigner? = null
    @Volatile var inMemoryOnly = false; private set

    @Synchronized fun signer(): ViewerSigner = signer ?: create().also { signer = it }

    /** "A1B2-C3D4": what the camera's owner compares when approving this phone. */
    fun code(): String = ViewerAuth.fingerprint(signer().publicKey)

    private fun create(): ViewerSigner = try {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!ks.containsAlias(ALIAS)) {
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
                initialize(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN).setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1")).setDigests(KeyProperties.DIGEST_SHA256).build())
            }.generateKeyPair()
        }
        val publicKey = ks.getCertificate(ALIAS).publicKey.encoded
        object : ViewerSigner {
            override val publicKey: ByteArray = publicKey
            override fun sign(message: ByteArray): ByteArray = Signature.getInstance(ViewerAuth.ALGORITHM).run {
                initSign(ks.getKey(ALIAS, null) as PrivateKey); update(message); sign()
            }
        }
    } catch (e: Exception) { inMemoryOnly = true; SoftwareSigner() }
}
