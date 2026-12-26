package app.ultimate.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.core.graphics.drawable.toBitmap

/**
 * Second copies of apps: the ones Android keeps in a profile of their own beside yours, like Samsung's Dual Messenger or a work profile. On home a copy
 * is an app like any other, under its package's name with the profile's number behind it. Pure.
 */
object TwinMath {
    fun key(pkg: String, profile: Int) = "$pkg@$profile"
    /** The package and the profile's number, or null for one of your own apps. */
    fun parse(key: String): Pair<String, Int>? = key.lastIndexOf('@').takeIf { it > 0 }?.let { i -> key.substring(i + 1).toIntOrNull()?.let { key.substring(0, i) to it } }
    /** Samsung keeps Secure Folder in the profiles from 150. What is in there is private, so home never lists it, whatever Android says. */
    fun mayShow(profile: Int) = profile !in 150..199
    /** Samsung's second copies are in 95 to 99, Android's own in a profile of the kind CLONE. The rest is work. */
    fun isCopy(profile: Int, kind: String?) = profile in 95..99 || kind?.endsWith(".CLONE") == true
    fun name(label: String, copy: Boolean) = if (copy) "$label 2" else "$label (work)"
}

internal class TwinApps(private val app: Context) {
    private val la = app.getSystemService(LauncherApps::class.java)
    private val um = app.getSystemService(UserManager::class.java)
    // A handle's hash is its number; there is no other public way to it.
    private fun number(u: UserHandle) = u.hashCode()

    private fun others(): List<UserHandle> = runCatching { la.profiles.filter { it != Process.myUserHandle() && TwinMath.mayShow(number(it)) && um.isUserUnlocked(it) && !um.isQuietModeEnabled(it) } }.getOrDefault(emptyList())
    private fun kind(u: UserHandle): String? = if (Build.VERSION.SDK_INT >= 35) runCatching { la.getLauncherUserInfo(u)?.userType }.getOrNull() else null

    /** Every copy there is, ready for the list of apps. */
    fun all(): List<HomeApp> = others().flatMap { u -> val copy = TwinMath.isCopy(number(u), kind(u))
        runCatching { la.getActivityList(null, u) }.getOrDefault(emptyList()).map { HomeApp(TwinMath.key(it.componentName.packageName, number(u)), TwinMath.name(it.label.toString(), copy), it.firstInstallTime, it.applicationInfo?.category ?: -1) } }

    private fun find(key: String): Pair<LauncherActivityInfo, UserHandle>? { val (pkg, n) = TwinMath.parse(key) ?: return null; val u = others().firstOrNull { number(it) == n } ?: return null
        return runCatching { la.getActivityList(pkg, u).firstOrNull() }.getOrNull()?.let { it to u } }

    /** Its icon, with the small mark Android puts on a copy. */
    fun icon(key: String, px: Int): Bitmap? = find(key)?.first?.getBadgedIcon(0)?.toBitmap(px, px)
    fun open(key: String, how: Bundle?): Boolean = find(key)?.let { (a, u) -> runCatching { la.startMainActivity(a.componentName, u, null, how); true }.getOrDefault(false) } ?: false
    fun info(key: String): Boolean = find(key)?.let { (a, u) -> runCatching { la.startAppDetailsActivity(a.componentName, u, null, null); true }.getOrDefault(false) } ?: false

    companion object {
        /** Samsung's own page for making a second copy of a messenger. */
        private val DUAL = ComponentName("com.samsung.android.da.daagent", "com.samsung.android.da.daagent.activity.DualAppActivity")
        fun possible(): Boolean = Build.MANUFACTURER.equals("samsung", true)
        /** Goes there; if this phone keeps it somewhere else, to Android's settings, and false. */
        fun make(c: Context): Boolean = runCatching { c.startActivity(Intent().setComponent(DUAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrElse {
            runCatching { c.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; false }
    }
}
