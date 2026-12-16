package app.ultimate.health

import android.content.Context
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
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
        if (!available(context)) return
        val prompt = BiometricPrompt(activity, activity.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    // A late callback must not unlock a backgrounded window.
                    if (!activity.isFinishing && activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                        onAuthenticated()
                    }
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    Toast.makeText(context, errString, Toast.LENGTH_SHORT).show()
                }
            })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock You")
            .setAllowedAuthenticators(AUTH)
            .build())
    }

    fun available(context: Context): Boolean {
        if (BiometricManager.from(context).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS) return true
        Toast.makeText(context, "Set up a screen lock in Android Settings, then try again.", Toast.LENGTH_LONG).show()
        return false
    }

    private companion object {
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
