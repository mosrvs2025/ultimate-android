package app.ultimate.moments

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.drive.DriveSignal
import app.ultimate.drive.MusicApp
import app.ultimate.launcher.playingNow
import app.ultimate.drive.NavApp
import app.ultimate.mesh.MeshDevices
import app.ultimate.recipes.RecipeRules
import app.ultimate.recorder.RecorderManager
import app.ultimate.recorder.RecorderMath

/**
 * Reads the facts [Moments] picks from. It only looks at what Ultimate may already see (it never asks for a permission) and only
 * while the home screen is showing. Nothing it reads is stored or sent.
 */
object MomentReader {
    const val DISCORD = "com.discord"
    private const val MAPS = "com.google.android.apps.maps"
    private const val WAZE = "com.waze"

    /** [labels] are the installed apps by package. Call off the main thread. */
    fun read(app: Context, labels: Map<String, String>, drive: DriveFacts?, now: Long = System.currentTimeMillis()): MomentFacts {
        val ult = app as? UltimateApp
        return MomentFacts(now,
            drive = drive?.let { runCatching { fill(app, labels, it) }.getOrDefault(it) },
            recording = if (BuildConfig.HAS_RECORDER && ult != null) runCatching { recording(ult) }.getOrNull() else null,
            bigVideo = if (BuildConfig.HAS_SQUEEZE) runCatching { video(app, now) }.getOrNull() else null,
            smallVideo = if (BuildConfig.HAS_SQUEEZE && ult != null) runCatching { squeezed(ult) }.getOrNull() else null,
            discord = DISCORD in labels)
    }

    /** The app that is navigating now, else the one picked in Drive settings, else whichever is installed. */
    internal fun mapsApp(app: Context, labels: Map<String, String>): AppRef? {
        fun ref(pkg: String?) = pkg?.let { p -> labels[p]?.let { AppRef(p, it) } }
        return ref(DriveSignal.turn.value?.pkg) ?: ref(when (DriveSignal.nav(app)) { NavApp.Maps -> MAPS; NavApp.Waze -> WAZE; NavApp.Any -> null }) ?: ref(MAPS) ?: ref(WAZE)
    }

    /** The music apps to offer in the car. What's playing already has its own card, so that one is left out. */
    internal fun carMusic(app: Context, labels: Map<String, String>): List<AppRef> =
        MusicApp.forCar(app, labels.keys, playingNow(app)).mapNotNull { p -> labels[p]?.let { AppRef(p, it) } }

    private fun fill(app: Context, labels: Map<String, String>, d: DriveFacts): DriveFacts {
        fun ref(pkg: String?) = pkg?.let { p -> labels[p]?.let { AppRef(p, it) } }
        val nav = mapsApp(app, labels)
        val music = carMusic(app, labels)
        val other = if (MeshDevices.available && MeshDevices.running.value) MeshDevices.forCard(MeshDevices.devices.value).firstOrNull { it.online } else null
        return d.copy(maps = nav, music = music.getOrNull(0), alsoMusic = music.getOrNull(1), otherPhone = other?.let { Triple(it.id, it.name, it.camOn) })
    }

    private fun recording(app: UltimateApp): RecordingFacts? {
        if (app.recorder.state.value !is RecorderManager.State.Idle) return null
        val r = app.recorder.recordings.value.maxByOrNull { it.createdAt } ?: return null
        return RecordingFacts(r.id, r.uri, r.name, r.durationMs, r.createdAt + r.durationMs, named = r.name != RecorderMath.defaultName(r.createdAt))
    }

    private fun squeezed(app: UltimateApp): SmallVideoFacts? {
        val e = app.squeezeLibrary.entries.value.maxByOrNull { it.createdAt } ?: return null
        if (e.after.sizeBytes <= 0 || e.after.sizeBytes >= e.before.sizeBytes) return null
        return SmallVideoFacts(e.id, e.outputUri, e.before.sizeBytes, e.after.sizeBytes, e.createdAt)
    }

    /** The newest big video from the camera or the screen recorder. Downloads, and videos Ultimate made itself, don't count. */
    private fun video(app: Context, now: Long): VideoFacts? {
        val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE
        if (app.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED || Build.VERSION.SDK_INT < 29) return null
        val v = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val since = (now - Moments.JUST_MS) / 1000
        return app.contentResolver.query(v, arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.SIZE, MediaStore.Video.Media.DATE_ADDED, MediaStore.Video.Media.RELATIVE_PATH),
            "${MediaStore.Video.Media.DATE_ADDED} >= ? AND ${MediaStore.Video.Media.SIZE} >= ?", arrayOf(since.toString(), Moments.BIG_BYTES.toString()), "${MediaStore.Video.Media.DATE_ADDED} DESC")?.use { c ->
            while (c.moveToNext()) {
                val path = c.getString(3).orEmpty()
                val screen = RecipeRules.isScreenRecording(path)
                if (screen || path.startsWith("DCIM/")) return@use VideoFacts(ContentUris.withAppendedId(v, c.getLong(0)).toString(), c.getLong(1), c.getLong(2) * 1000, screen)
            }
            null
        }
    }
}
