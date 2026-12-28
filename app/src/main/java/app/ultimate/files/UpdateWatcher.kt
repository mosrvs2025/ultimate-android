package app.ultimate.files

import app.ultimate.core.alive.CircularProgressIndicator
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.activity.compose.setContent
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.core.app.NotificationCompat
import androidx.lifecycle.lifecycleScope
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.ultimate.R
import app.ultimate.insights.track
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.TimeUnit

/** A newer build of this app found in Downloads. */
data class FoundUpdate(val file: File, val versionName: String, val versionCode: Long)

/** Pure decision: is this APK an update to install? Same app, same signer, higher version. */
object UpdateRules {
    fun isUpdate(apkPackage: String?, apkCode: Long, apkSigners: Set<String>, myPackage: String, myCode: Long, mySigners: Set<String>): Boolean =
        apkPackage == myPackage && apkCode > myCode && apkSigners.isNotEmpty() && apkSigners == mySigners
}

/**
 * Notices a newer Ultimate APK landing in Downloads (from the Claude app, a browser or GitHub) and offers it in a
 * notification, so updating is one tap. Only APKs signed with the same key as the installed app are offered.
 */
object UpdateWatcher {
    private const val WORK = "update-watch"
    private const val CHANNEL = "updates"

    /** Re-armed at every app start: a content trigger fires once. Needs all files access to see Downloads. */
    fun arm(context: Context) {
        if (!hasAllFiles(context)) return
        val req = OneTimeWorkRequestBuilder<UpdateWorker>().setConstraints(
            Constraints.Builder()
                .addContentUriTrigger(MediaStore.Downloads.EXTERNAL_CONTENT_URI, true)
                .addContentUriTrigger(MediaStore.Files.getContentUri("external"), true)
                .setTriggerContentUpdateDelay(3, TimeUnit.SECONDS).build(),
        ).build()
        val wm = WorkManager.getInstance(context)
        wm.enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, req)
        // A safety net: content triggers can be missed (or fire while a big APK is still downloading), so also look
        // every 15 minutes. Finding nothing new costs a directory listing.
        wm.enqueueUniquePeriodicWork("$WORK-periodic", androidx.work.ExistingPeriodicWorkPolicy.KEEP,
            androidx.work.PeriodicWorkRequestBuilder<UpdateWorker>(15, TimeUnit.MINUTES).build())
    }

    /** Looks again shortly: used when an APK in Downloads was still being written and couldn't be read yet. */
    fun recheckSoon(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork("$WORK-retry", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<UpdateWorker>().setInitialDelay(20, TimeUnit.SECONDS).build())
    }

    /** True when a recent APK in Downloads can't be read yet (most likely still downloading). */
    @Volatile var unreadableRecent = false

    /** What was learned about one APK file, kept so it is not read again until the file changes. */
    private class Parsed(val pkg: String, val code: Long, val versionName: String, val signers: Set<String>)
    private val parsed = java.util.concurrent.ConcurrentHashMap<String, Parsed?>()

    /**
     * The newest offered update in Downloads, or null. Reading an APK's signature means reading the whole file (these are over
     * 70 MB), and this runs whenever Home, About or the app comes to the front, so each file is parsed once (by path, size and
     * date) and only the six newest recent files are looked at. That was most of the slowness.
     */
    fun find(context: Context): FoundUpdate? {
        val pm = context.packageManager
        val me = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val myCode = if (Build.VERSION.SDK_INT >= 28) me.longVersionCode else @Suppress("DEPRECATION") me.versionCode.toLong()
        val mySigners = signers(me)
        val kept = UpdateStash.kept(context, myCode)
        val found = if (hasAllFiles(context)) findInDownloads(context, pm, myCode, mySigners) else null
        // The newest wins. A copy is kept inside the app, so the update still installs if the file is moved or deleted from Downloads.
        return when {
            found == null -> kept
            kept != null && kept.versionCode >= found.versionCode -> kept
            else -> UpdateStash.keep(context, found) ?: found
        }
    }

    private fun findInDownloads(context: Context, pm: PackageManager, myCode: Long, mySigners: Set<String>): FoundUpdate? {
        val roots = listOf(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))
        val since = System.currentTimeMillis() - 14 * 86_400_000L
        unreadableRecent = false
        return roots.flatMap { r -> r.walkTopDown().maxDepth(3).onFail { _, _ -> }.filter { it.isFile && it.extension.equals("apk", true) && it.lastModified() > since }.toList() }
            .sortedByDescending { it.lastModified() }.take(6)
            .mapNotNull { f ->
                val key = "${f.path}|${f.length()}|${f.lastModified()}"
                val p = if (parsed.containsKey(key)) parsed[key] else {
                    val info = runCatching { pm.getPackageArchiveInfo(f.path, PackageManager.GET_SIGNING_CERTIFICATES) }.getOrNull()
                    val v = info?.let { Parsed(it.packageName, if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong(), it.versionName ?: "?", signers(it)) }
                    // An unreadable file is not remembered: it is most likely still downloading.
                    if (v != null) parsed[key] = v
                    v
                }
                if (p == null) { if (System.currentTimeMillis() - f.lastModified() < 10 * 60_000L) unreadableRecent = true; return@mapNotNull null }
                if (UpdateRules.isUpdate(p.pkg, p.code, p.signers, context.packageName, myCode, mySigners)) FoundUpdate(f, p.versionName, p.code) else null
            }.maxByOrNull { it.versionCode }
    }

    private fun signers(info: android.content.pm.PackageInfo): Set<String> = runCatching {
        val s = info.signingInfo ?: return emptySet()
        val certs = if (s.hasMultipleSigners()) s.apkContentsSigners else s.signingCertificateHistory
        certs.map { java.security.MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) } }.toSet()
    }.getOrDefault(emptySet())

    /** A file he downloaded himself: kept only if it is a newer version of this app, signed with the same key. */
    fun accept(context: Context, file: File): FoundUpdate? {
        val pm = context.packageManager; val me = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val it = pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES) ?: return null
        if (!UpdateRules.isUpdate(it.packageName, it.longVersionCode, signers(it), context.packageName, me.longVersionCode, signers(me))) return null
        return UpdateStash.take(context, file, it.longVersionCode, it.versionName ?: "?")
    }

    fun notify(context: Context, u: FoundUpdate) {
        val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
        if (prefs.getLong("offered", 0) == u.versionCode && prefs.getString("path", "") == u.file.path) return
        prefs.edit().putLong("offered", u.versionCode).putString("path", u.file.path).apply()
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_HIGH))
        val install = PendingIntent.getActivity(context, 21, Intent(context, UpdateInstallActivity::class.java).putExtra("path", u.file.path).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat).setColor(0xFF6750A4.toInt())
            .setContentTitle("Update ready: ${context.getString(R.string.app_name)} ${u.versionName}")
            .setContentText("Tap to install; your data stays.")
            .setContentIntent(install).addAction(0, "Install", install).setAutoCancel(true).build()
        runCatching { nm.notify(31, n) }
    }
}

/**
 * A private copy of the newest update, in the app's own storage. The file in Downloads is often moved, deleted or cleaned up before
 * the update is tapped ("The update file is gone"); the copy is not. It is deleted once that version (or a newer one) is installed.
 */
object UpdateStash {
    private fun dir(c: Context) = File(c.filesDir, "update").apply { mkdirs() }
    private fun name(code: Long, versionName: String) = "$code-${versionName.filter { it.isLetterOrDigit() || it == '.' }}.apk"

    /** The kept update if it is newer than [myCode]; older copies are removed. */
    fun kept(c: Context, myCode: Long): FoundUpdate? {
        val files = dir(c).listFiles().orEmpty().filter { it.extension == "apk" }
        val (newer, older) = files.partition { (it.name.substringBefore('-').toLongOrNull() ?: 0) > myCode }
        older.forEach { it.delete() }
        val f = newer.maxByOrNull { it.name.substringBefore('-').toLongOrNull() ?: 0 } ?: return null
        newer.filter { it != f }.forEach { it.delete() }
        return FoundUpdate(f, f.name.substringAfter('-').removeSuffix(".apk"), f.name.substringBefore('-').toLong())
    }

    /** Where a download is written until it has been checked. */
    fun part(c: Context) = File(dir(c), "fetch.part")
    /** Moves a checked download in, in place of any older copy. */
    fun take(c: Context, from: File, code: Long, versionName: String): FoundUpdate? {
        val target = File(dir(c), name(code, versionName)); if (!from.renameTo(target)) return null
        dir(c).listFiles().orEmpty().filter { it != target }.forEach { it.delete() }
        return FoundUpdate(target, versionName, code)
    }

    /** Copies [u] in (once) and returns the copy, or null if there is not enough room. */
    fun keep(c: Context, u: FoundUpdate): FoundUpdate? = runCatching {
        val target = File(dir(c), name(u.versionCode, u.versionName))
        if (!target.exists() || target.length() != u.file.length()) {
            if (c.filesDir.usableSpace < u.file.length() * 2 + 300L * 1024 * 1024) return null
            val tmp = File(dir(c), target.name + ".part")
            u.file.inputStream().use { i -> tmp.outputStream().use { o -> i.copyTo(o, 1 shl 16) } }
            if (!tmp.renameTo(target)) { tmp.delete(); return null }
        }
        dir(c).listFiles().orEmpty().filter { it != target && it != part(c) }.forEach { it.delete() }
        FoundUpdate(target, u.versionName, u.versionCode)
    }.getOrNull()
}

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { UpdateWatcher.find(applicationContext)?.let { UpdateWatcher.notify(applicationContext, it) } }
        // A download still in progress can't be read yet: look again shortly instead of waiting for the next change.
        if (UpdateWatcher.unreadableRecent) UpdateWatcher.recheckSoon(applicationContext)
        UpdateWatcher.arm(applicationContext)
        return Result.success()
    }
}

/**
 * Opened from the update notification, Home and About: hands the APK to Android's installer. It stays on screen, showing what
 * it is doing, until Android has answered, and opens Android's confirmation itself. It used to close the moment the file was
 * handed over and leave the answer to arrive in the background, where newer Android versions refuse to open the confirmation
 * and the install ended as "Install cancelled".
 */
class UpdateInstallActivity : ComponentActivity() {
    private val status = androidx.compose.runtime.mutableStateOf("Finding the update…")
    private val progress = androidx.compose.runtime.mutableStateOf<Float?>(null)
    private var receiver: android.content.BroadcastReceiver? = null
    private var finishing = false

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            androidx.compose.material3.MaterialTheme(colorScheme = if (androidx.compose.foundation.isSystemInDarkTheme()) androidx.compose.material3.darkColorScheme() else androidx.compose.material3.lightColorScheme()) {
                androidx.compose.material3.Surface(androidx.compose.ui.Modifier.fillMaxSize()) {
                    androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize().padding(32.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center, horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                        val p = progress.value
                        androidx.compose.foundation.layout.Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                            val ring = androidx.compose.ui.Modifier.size(132.dp)
                            if (p == null) CircularProgressIndicator(ring) else CircularProgressIndicator(progress = { p }, modifier = ring)
                            // He is the one being updated, so he is here for it.
                            val look = app.ultimate.orb.Buddy.look(this@UpdateInstallActivity)
                            if (app.ultimate.BuildConfig.HAS_ORB && look != app.ultimate.orb.BuddyLook.Plain) app.ultimate.orb.BuddyFace(look, if (p == null) app.ultimate.orb.Mood.Curious else app.ultimate.orb.Mood.Happy, androidx.compose.ui.Modifier.size(96.dp))
                        }
                        androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(18.dp))
                        androidx.compose.material3.Text(status.value, style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        val installer = ApkInstaller(this)
        track("update.open")      // the update flow is counted step by step, so the usage report can say where an update gets stuck
        installer.permissionIntent()?.let { track("update.needs_permission"); startActivity(it); toast("Allow Ultimate to install apps, then tap the update again."); finish(); return }
        lifecycleScope.launch {
            // Notification and button hand over a path; Home hands over nothing and the newest update is looked up here, off the main thread.
            val file = intent.getStringExtra("path")?.let(::File)?.takeIf { it.exists() } ?: withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { UpdateWatcher.find(applicationContext)?.file }.getOrNull() }
            if (file == null) {
                // Usually the update is already installed (Home showed the note from before); say so, rather than "gone".
                track("update.none"); toast("You're up to date: ${getString(R.string.app_name)} ${app.ultimate.BuildConfig.VERSION_NAME}"); finish(); return@launch
            }
            status.value = "Preparing ${file.name}…"
            val action = "app.ultimate.UPDATE_RESULT"
            receiver = object : android.content.BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    when (val s = i.getIntExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, android.content.pm.PackageInstaller.STATUS_FAILURE)) {
                        android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                            val confirm = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_INTENT)
                            track("update.confirm_shown"); status.value = "Confirm the update"; progress.value = null
                            confirm?.let { runCatching { startActivity(it) }.onFailure { e -> toast("Couldn't open Android's installer: ${e.message}"); done() } }
                        }
                        android.content.pm.PackageInstaller.STATUS_SUCCESS -> { track("update.success"); toast("Installed"); done() }
                        else -> {
                            track("update.fail.$s")
                            val text = InstallMessages.explain(s, i.getStringExtra(android.content.pm.PackageInstaller.EXTRA_STATUS_MESSAGE))
                            toast(text); (applicationContext as? app.ultimate.UltimateApp)?.insights?.problem("Install", text)
                            i.getIntExtra(android.content.pm.PackageInstaller.EXTRA_SESSION_ID, -1).takeIf { it >= 0 }?.let { id -> runCatching { packageManager.packageInstaller.abandonSession(id) } }
                            done()
                        }
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, android.content.IntentFilter(action), Context.RECEIVER_NOT_EXPORTED) else @Suppress("UnspecifiedRegisterReceiverFlag") registerReceiver(receiver, android.content.IntentFilter(action))
            val result = PendingIntent.getBroadcast(this@UpdateInstallActivity, 22, Intent(action).setPackage(packageName), PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0))
            track("update.start")
            runCatching { installer.install(android.net.Uri.fromFile(file), file.name, result) { f -> progress.value = f; status.value = "Copying the update… ${(f * 100).toInt()}%" } }
                .onFailure { track("update.start_failed"); (applicationContext as? app.ultimate.UltimateApp)?.insights?.problem("Install", "Couldn't start the update: ${it.message}".take(150)); toast("Couldn't start the update: ${it.message}"); done() }
        }
    }

    private fun done() { if (!finishing) { finishing = true; finish() } }
    private fun toast(t: String) = android.widget.Toast.makeText(applicationContext, t, android.widget.Toast.LENGTH_LONG).show()
    override fun onDestroy() { receiver?.let { runCatching { unregisterReceiver(it) } }; super.onDestroy() }
}
