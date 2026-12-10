package app.ultimate.mesh

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.Build
import app.ultimate.BuildConfig

/** Reads what this phone's hardware reports, so it can tell the rest of the mesh what it is able to do. */
object MeshProfiles {
    fun canRange(c: Context): Boolean {
        val pm = c.packageManager
        if (!pm.hasSystemFeature(PackageManager.FEATURE_MICROPHONE) || !pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_OUTPUT)) return false
        val am = c.getSystemService(AudioManager::class.java)
        // Many phones say nothing about near-ultrasound and still work; only an explicit "false" rules the phone out.
        return am.getProperty(AudioManager.PROPERTY_SUPPORT_SPEAKER_NEAR_ULTRASOUND) != "false" && am.getProperty(AudioManager.PROPERTY_SUPPORT_MIC_NEAR_ULTRASOUND) != "false"
    }

    @Volatile private var hardware: DeviceProfile? = null
    @Volatile private var torch = false
    @Volatile private var torchWatched = false

    /** Whether this phone's flashlight is on now, however it was turned on (here, from another device, or from quick settings). */
    private fun torchOn(c: Context): Boolean {
        if (!torchWatched) synchronized(this) {
            if (!torchWatched) {
                torchWatched = true
                runCatching {
                    c.getSystemService(android.hardware.camera2.CameraManager::class.java).registerTorchCallback(object : android.hardware.camera2.CameraManager.TorchCallback() {
                        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) { torch = enabled }
                        override fun onTorchModeUnavailable(cameraId: String) { torch = false }
                    }, android.os.Handler(android.os.Looper.getMainLooper()))
                }
            }
        }
        return torch || CameraRtc.torchLit
    }

    /** The hardware part is read once; only the owner's lend choice changes afterwards. */
    fun local(c: Context, lends: Boolean): DeviceProfile {
        val cam = CameraNode.get(c)
        // The camera is on only because its owner armed it here; it no longer depends on "Lend this phone", which is about sensors.
        val on = cam.armed.value
        return (hardware ?: read(c).also { hardware = it }).copy(lends = lends, camOn = on, rtc = on, addrs = addresses(), health = if (on) cam.status.value.health else null, torch = torchOn(c))
    }

    /** This phone's addresses on every network it is on now (Wi-Fi, and Tailscale or another VPN when connected), best first. */
    fun interfaces(): List<Pair<String, String>> = runCatching {
        java.net.NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { ni -> ni.inetAddresses.toList().filterIsInstance<java.net.Inet4Address>().map { ni.name to (it.hostAddress ?: "") } }
    }.getOrDefault(emptyList())

    fun addresses(): List<String> = Reach.advertise(interfaces())

    private fun read(c: Context): DeviceProfile {
        val lends = false
        val pm = c.packageManager
        val sm = c.getSystemService(SensorManager::class.java)
        val caps = buildSet {
            add(Cap.Compute)
            if (sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null) add(Cap.Motion)
            if (pm.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)) add(Cap.Mic)
            if (pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_OUTPUT)) add(Cap.Speaker)
            if (canRange(c)) add(Cap.NearUltrasound)
            if (pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) add(Cap.Camera)
            if (pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) add(Cap.Bluetooth)
        }
        val foldable = pm.hasSystemFeature("android.hardware.sensor.hinge_angle") || Build.MODEL.startsWith("SM-F")
        val tablet = !foldable && c.resources.configuration.smallestScreenWidthDp >= 600
        return DeviceProfile(Build.MODEL, if (foldable) Kind.Foldable else if (tablet) Kind.Tablet else Kind.Phone, caps, lends, BuildConfig.VERSION_NAME)
    }
}
