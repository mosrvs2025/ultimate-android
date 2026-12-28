package app.ultimate.health

import app.ultimate.core.alive.TextButton
import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import app.ultimate.core.alive.Button
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens

/** Only the opt-in survives process death. Android owns enrollment and credential verification. */
class YouLockManager(context: Context) {
    private val prefs = context.getSharedPreferences("you_lock", Context.MODE_PRIVATE)
    var enabled by mutableStateOf(prefs.getBoolean("enabled", false))
        private set
    private var authenticated by mutableStateOf(false)
    val locked get() = enabled && !authenticated

    internal fun setEnabled(value: Boolean) {
        prefs.edit().putBoolean("enabled", value).apply()
        enabled = value
        authenticated = false
    }

    internal fun onAuthenticated() { authenticated = enabled }

    fun onAppBackgrounded() { authenticated = false }

    fun unlock(context: Context) {
        val activity = WindowSecureHelper.findActivity(context) as? FragmentActivity ?: return
        when (BiometricManager.from(context).canAuthenticate(AUTH)) {
            BiometricManager.BIOMETRIC_SUCCESS -> Unit
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
                // The screen lock was removed after You was locked. Nothing can verify the owner any more, so never strand
                // the journal behind a prompt that cannot appear: let them in and switch the lock off.
                releaseWithoutCredential(context)
                return
            }
            else -> {
                Toast.makeText(context, "Your screen lock isn't available right now. Try again in a moment.", Toast.LENGTH_LONG).show()
                return
            }
        }
        val prompt = BiometricPrompt(activity, activity.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (activity.isDestroyed) return
                    if (activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                        onAuthenticated()
                    } else {
                        // The PIN/pattern/password screen is its own activity on some devices, so the result can land just
                        // before this window starts again. Apply it on that start, but not after a long absence.
                        val at = SystemClock.elapsedRealtime()
                        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
                            override fun onStart(owner: LifecycleOwner) {
                                owner.lifecycle.removeObserver(this)
                                if (SystemClock.elapsedRealtime() - at < LATE_RESULT_MS) onAuthenticated()
                            }
                        })
                    }
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    when (errorCode) {
                        BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_CANCELED, BiometricPrompt.ERROR_NEGATIVE_BUTTON -> Unit
                        BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL -> releaseWithoutCredential(context)
                        else -> Toast.makeText(context, errString, Toast.LENGTH_SHORT).show()
                    }
                }
            })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock You")
            .setAllowedAuthenticators(AUTH)
            .build())
    }

    private fun releaseWithoutCredential(context: Context) {
        setEnabled(false)
        Toast.makeText(context, "No screen lock is set, so Lock You is now off. Set one up in Android Settings to lock You again.", Toast.LENGTH_LONG).show()
    }

    fun available(context: Context): Boolean {
        if (BiometricManager.from(context).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS) return true
        Toast.makeText(context, "Set up a screen lock in Android Settings, then try again.", Toast.LENGTH_LONG).show()
        return false
    }

    private companion object {
        const val LATE_RESULT_MS = 60_000L
        const val AUTH = BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
    }
}

@Composable
internal fun YouLockScreen(lock: YouLockManager, onExit: (() -> Unit)? = null) {
    val context = LocalContext.current
    val look = LocalLook.current.let { if (it == LookTokens.Default) LookTokens.Pulse else it }
    Column(Modifier.fillMaxWidth().padding(vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(144.dp).background(Brush.radialGradient(
            listOf(look.pulse.copy(alpha = .55f), Color.Transparent))), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Lock, null, Modifier.size(44.dp), tint = look.fg)
        }
        Text("You is locked", color = look.fg, style = MaterialTheme.typography.titleLarge)
        Text("Use biometrics or your screen lock.", color = look.dim, style = MaterialTheme.typography.bodyMedium)
        Button(onClick = { lock.unlock(context) }) { Text("Unlock You") }
        if (onExit != null) TextButton(onClick = onExit) { Text("Back") }
    }
}
