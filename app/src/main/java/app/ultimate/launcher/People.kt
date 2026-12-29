package app.ultimate.launcher

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** Somebody with a home screen of their own on this phone. [tint] picks the colour of their circle. */
data class Person(val id: String, val name: String, val tint: Int = 0) {
    val initial: String get() = name.trim().firstOrNull()?.uppercase() ?: "?"
}

/** Settings asks home to open the people. */
internal object PeopleAsk { val open = MutableStateFlow(false) }

/** The people as the one line that is kept, forgiving of anything odd in it. Pure. */
object PeopleMath {
    const val OWNER = "me"; const val GUEST = "guest"; const val MOST = 6
    private val SAFE = Regex("[a-z0-9]{1,16}")
    fun tidy(name: String) = name.filter { it != '\n' && it != '\t' }.trim().take(18)
    fun encode(l: List<Person>) = l.joinToString("\n") { "${it.id}\t${tidy(it.name)}\t${it.tint}" }
    /** You are always there and always first; a guest is never one of them. */
    fun decode(s: String?): List<Person> {
        val l = s.orEmpty().lines().mapNotNull { val p = it.split('\t'); if (p.size == 3 && SAFE.matches(p[0]) && p[0] != GUEST && p[1].isNotBlank()) Person(p[0], tidy(p[1]), p[2].toIntOrNull() ?: 0) else null }.distinctBy { it.id }
        return (listOf(l.firstOrNull { it.id == OWNER } ?: Person(OWNER, "Me")) + l.filter { it.id != OWNER }).take(MOST)
    }
    fun add(l: List<Person>, name: String): List<Person>? {
        val n = tidy(name); if (n.isEmpty() || l.size >= MOST) return null
        val id = generateSequence(1) { it + 1 }.map { "p$it" }.first { x -> l.none { it.id == x } }
        return l + Person(id, n, (l.maxOf { it.tint } + 1))
    }
    /** What a person's things are kept under. Yours keep the names they always had. */
    fun file(base: String, who: String) = if (who == OWNER || who == GUEST) base else "$base@$who"
    /** Going to your own home asks for the phone's lock; going to anybody else's doesn't. */
    fun asks(from: String, to: String) = to == OWNER && from != OWNER
}

/**
 * Who is using the phone. Each person has a home screen of their own: apps, dock, widgets and look. A guest gets a small page with only the
 * apps you picked, and Ultimate's own pages stay shut. This is about Ultimate and the home screen: Android's notifications, recent apps and
 * the apps themselves are shared, because Android lets no app keep those apart.
 */
class People private constructor(private val app: Context) {
    private val prefs = app.getSharedPreferences("people", Context.MODE_PRIVATE)
    private val _all = MutableStateFlow(PeopleMath.decode(prefs.getString("all", null)))
    val all: StateFlow<List<Person>> = _all
    private val _now = MutableStateFlow(prefs.getString("now", null)?.takeIf { n -> n == PeopleMath.GUEST || _all.value.any { it.id == n } } ?: PeopleMath.OWNER)
    /** The id of who is on now. */
    val now: StateFlow<String> = _now
    private val _guestApps = MutableStateFlow(prefs.getString("guestApps", null).orEmpty().split(',').filter { it.isNotBlank() })
    val guestApps: StateFlow<List<String>> = _guestApps
    val guest: Boolean get() = _now.value == PeopleMath.GUEST
    val me: Person? get() = _all.value.firstOrNull { it.id == _now.value }

    private fun keep(l: List<Person>) { _all.value = l; prefs.edit().putString("all", PeopleMath.encode(l)).apply() }
    fun add(name: String): Person? = PeopleMath.add(_all.value, name)?.let { keep(it); it.last() }
    fun rename(id: String, name: String) { val n = PeopleMath.tidy(name); if (n.isNotEmpty()) keep(_all.value.map { if (it.id == id) it.copy(name = n) else it }) }
    fun setGuestApps(pkgs: List<String>) { _guestApps.value = pkgs.distinct(); prefs.edit().putString("guestApps", _guestApps.value.joinToString(",")).apply() }

    /** Forgets somebody and their home screen. Not you, and not whoever is on. */
    fun remove(id: String) {
        if (id == PeopleMath.OWNER || id == _now.value) return
        keep(_all.value.filter { it.id != id }); HomeWidgets.forget(app, id)
        for (f in listOf("launcher", "launcher_widgets", "launcher_past", "launcher_spaces")) app.deleteSharedPreferences(PeopleMath.file(f, id))
        File(app.filesDir, PeopleMath.file("launcher_habits", id) + ".json").delete()
    }

    /** Switches, once the phone's lock has said yes when it has to. [then] draws the new home. */
    fun go(from: FragmentActivity, id: String, then: () -> Unit) {
        if (id == _now.value) return
        fun really() {
            // Kept before anything is drawn, so a restart can't end up on the wrong side.
            _now.value = id; prefs.edit().putString("now", id).commit()
            then()
        }
        if (PeopleMath.asks(_now.value, id)) unlock(from, ::really) else really()
    }

    private fun unlock(a: FragmentActivity, yes: () -> Unit) {
        when (BiometricManager.from(a).canAuthenticate(AUTH)) {
            BiometricManager.BIOMETRIC_SUCCESS -> Unit
            // No screen lock at all: nothing could tell you apart, and nobody may be shut out of their own phone.
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED, BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> { yes(); return }
            else -> { Toast.makeText(a, "Your screen lock isn't available right now. Try again in a moment.", Toast.LENGTH_LONG).show(); return }
        }
        BiometricPrompt(a, a.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { if (!a.isDestroyed) yes() }
            override fun onAuthenticationError(code: Int, says: CharSequence) {
                if (code == BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL) yes()
                else if (code != BiometricPrompt.ERROR_USER_CANCELED && code != BiometricPrompt.ERROR_CANCELED && code != BiometricPrompt.ERROR_NEGATIVE_BUTTON) Toast.makeText(a, says, Toast.LENGTH_SHORT).show()
            }
        }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Back to ${_all.value.first().name.let { if (it == "Me") "your home screen" else it }}").setAllowedAuthenticators(AUTH).build())
    }

    companion object {
        private const val AUTH = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        private var one: People? = null
        fun get(c: Context): People = synchronized(this) { val a = c.applicationContext; one?.takeIf { it.app === a } ?: People(a).also { one = it } }
        fun guest(c: Context) = get(c).guest
        fun who(c: Context) = get(c).now.value
        /** The name of the settings file [base] for whoever is on. */
        fun file(c: Context, base: String) = PeopleMath.file(base, who(c))

        /** What may show while a guest is on: home, the alarm (it must ring), and the charging picture. */
        private val open = setOf("app.ultimate.launcher.HomeActivity", "app.ultimate.orb.NightActivity", "app.ultimate.glow.GlowActivity")
        internal fun shut(guest: Boolean, activity: String) = guest && activity.startsWith("app.ultimate.") && activity !in open

        /** Ultimate's other pages, however they are opened (a notification, a link, the side button), lead a guest back to home. */
        fun guard(app: Application) = app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private fun check(a: Activity) {
                if (a.isFinishing || !shut(guest(a), a.javaClass.name)) return
                a.finish(); runCatching { a.startActivity(Intent(a, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            override fun onActivityCreated(a: Activity, s: Bundle?) = check(a)
            override fun onActivityStarted(a: Activity) = check(a)
            override fun onActivityResumed(a: Activity) = Unit
            override fun onActivityPaused(a: Activity) = Unit
            override fun onActivityStopped(a: Activity) = Unit
            override fun onActivitySaveInstanceState(a: Activity, s: Bundle) = Unit
            override fun onActivityDestroyed(a: Activity) = Unit
        })
    }
}
