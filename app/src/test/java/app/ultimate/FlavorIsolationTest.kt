package app.ultimate

import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

/**
 * The merged manifest of this build, as Android will see it (Robolectric reads the real merge for the variant under test).
 * Plain Ultimate must stay offline: no INTERNET (and no network-state) permission, and none of the socket Mesh classes. Ultimate+ has them.
 * The release workflow checks the finished APK with aapt2 as well; this catches it at unit-test time.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FlavorIsolationTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val requested get() = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions?.toSet().orEmpty()
    private val meshPresent get() = runCatching { Class.forName("app.ultimate.mesh.CameraNodeService") }.isSuccess

    @Test fun plainUltimateHasNoInternetAndNoSocketMesh() {
        if (BuildConfig.FLAVOR != "ultimate") return
        assertFalse("INTERNET must not be in the merged manifest of Ultimate", "android.permission.INTERNET" in requested)
        assertFalse("ACCESS_NETWORK_STATE is stripped too", "android.permission.ACCESS_NETWORK_STATE" in requested)
        assertFalse("socket Mesh classes must not be in Ultimate", meshPresent)
    }

    @Test fun ultimatePlusHasTheNetworkAndTheCameraService() {
        if (BuildConfig.FLAVOR != "ultimateplus") return
        assertTrue("android.permission.INTERNET" in requested)
        assertTrue("android.permission.FOREGROUND_SERVICE_CAMERA" in requested)
        assertTrue(meshPresent)
    }

    @Test fun everyEditionOtherThanUltimatePlusLacksTheMeshCameraService() {
        assertEquals(BuildConfig.FLAVOR == "ultimateplus", meshPresent)
    }

    // Libraries bring this permission along: WebRTC did in the four small editions until 4.13 without anyone noticing.
    @Test fun onlyTheOnlineEditionsAskForTheInternet() {
        assertEquals(BuildConfig.FLAVOR in setOf("ultimateplus", "traffic"), "android.permission.INTERNET" in requested)
    }

    @Test fun squeezeAsksForNothingButRunningInTheBackground() {
        if (BuildConfig.FLAVOR != "squeeze") return
        // WAKE_LOCK, boot and network state come with Android's background-work library.
        val allowed = listOf("POST_NOTIFICATIONS", "FOREGROUND_SERVICE", "FOREGROUND_SERVICE_DATA_SYNC", "WAKE_LOCK", "RECEIVE_BOOT_COMPLETED")
            .map { "android.permission.$it" } + "${ctx.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        assertEquals(emptySet<String>(), requested - allowed.toSet())
    }

    // MediaPipe would send Google figures about its own use through this. Zero telemetry means it is not there.
    @Test fun nothingIsRegisteredThatUploadsUsageStatistics() {
        val gone = ComponentName(ctx.packageName, "com.google.android.datatransport.runtime.backends.TransportBackendDiscovery")
        assertTrue(runCatching { ctx.packageManager.getServiceInfo(gone, PackageManager.GET_META_DATA) }.isFailure)
    }

    @Test fun cloudBackupStaysDisabledInEveryEdition() {
        assertEquals(0, ctx.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
    }

    @Test fun jsonSharingUsesPrivateProviderWithUriGrantsAndNoHealthHistoryAccess() {
        val provider = requireNotNull(ctx.packageManager.resolveContentProvider("${ctx.packageName}.files", 0))
        assertFalse(provider.exported)
        assertTrue(provider.grantUriPermissions)
        assertFalse("android.permission.health.READ_HEALTH_DATA_HISTORY" in requested)
        assertFalse("android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND" in requested)
        val paths = mutableListOf<Pair<String, String?>>()
        ctx.resources.getXml(R.xml.file_paths).use { parser ->
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG && parser.getAttributeValue(null, "name") == "exports") {
                    paths += parser.name to parser.getAttributeValue(null, "path")
                }
            }
        }
        assertEquals(listOf("cache-path" to "exports/"), paths)
    }

    @Test fun phase2AddsOnlyUseBiometric() {
        // 2.75.0: the Schedule card reads the calendar (read only, asked on tap) in the two full editions only.
        assertEquals("READ_CALENDAR only where the launcher's Schedule card is", BuildConfig.FLAVOR in setOf("ultimate", "ultimateplus"), "android.permission.READ_CALENDAR" in requested)
        assertFalse("never WRITE_CALENDAR", "android.permission.WRITE_CALENDAR" in requested)
        assertEquals("USE_BIOMETRIC backs the journal and private-people locks; Squeeze has neither", BuildConfig.FLAVOR != "squeeze", "android.permission.USE_BIOMETRIC" in requested)
        assertFalse("READ_HEALTH_DATA_HISTORY is not requested in 1B", "android.permission.health.READ_HEALTH_DATA_HISTORY" in requested)
    }

    @Test fun fullEditionsRequestOnlyExistingPermissions() {
        if (BuildConfig.FLAVOR !in setOf("ultimate", "ultimateplus")) return
        // Permission ceiling from the unchanged 2.62 manifests, including library additions.
        val allowed = mutableSetOf(
            "ACCESS_COARSE_LOCATION",
            "ACCESS_FINE_LOCATION",
            "ACCESS_MEDIA_LOCATION",
            "USE_BIOMETRIC",
            "ACCESS_NOTIFICATION_POLICY",
            "ACTIVITY_RECOGNITION",
            "BLUETOOTH",
            "BLUETOOTH_ADMIN",
            // 2.66.0 Drive: both full editions list paired devices to pick the car, and hear it connect (no network involved).
            "BLUETOOTH_CONNECT",
            "BLUETOOTH_SCAN",
            // 3.16.0 Where did I leave it: the place something disconnected with the phone in a pocket. Off until turned on; asked for only on a tap.
            "ACCESS_BACKGROUND_LOCATION",
            "CALL_PHONE",
            // 3.11.0 Blueprint signal map: reads the Wi-Fi networks Android already heard (read only; still no INTERNET in plain Ultimate).
            "ACCESS_WIFI_STATE",
            // 2.75.0 Schedule: work hours from the phone's calendar, read only, on the phone, asked for only on a tap.
            "READ_CALENDAR",
            "CAMERA",
            "EXPAND_STATUS_BAR",
            "FOREGROUND_SERVICE",
            "FOREGROUND_SERVICE_CAMERA",
            "FOREGROUND_SERVICE_CONNECTED_DEVICE",
            "FOREGROUND_SERVICE_DATA_SYNC",
            "FOREGROUND_SERVICE_LOCATION",
            "FOREGROUND_SERVICE_MEDIA_PLAYBACK",
            // 3.41.0 Capture: a normal permission; Android itself asks before every screen recording.
            "FOREGROUND_SERVICE_MEDIA_PROJECTION",
            "FOREGROUND_SERVICE_MICROPHONE",
            "FOREGROUND_SERVICE_SPECIAL_USE",
            "MANAGE_EXTERNAL_STORAGE",
            "PACKAGE_USAGE_STATS",
            "POST_NOTIFICATIONS",
            "QUERY_ALL_PACKAGES",
            "READ_CONTACTS",
            "READ_EXTERNAL_STORAGE",
            "READ_MEDIA_IMAGES",
            "READ_MEDIA_VIDEO",
            "RECEIVE_BOOT_COMPLETED",
            "RECORD_AUDIO",
            "REQUEST_DELETE_PACKAGES",
            "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
            "REQUEST_INSTALL_PACKAGES",
            "SYSTEM_ALERT_WINDOW",
            "VIBRATE",
            "WAKE_LOCK",
            "WRITE_EXTERNAL_STORAGE",
            "WRITE_SETTINGS",
            "health.READ_ACTIVE_CALORIES_BURNED",
            "health.READ_BODY_FAT",
            "health.READ_DISTANCE",
            "health.READ_EXERCISE",
            "health.READ_FLOORS_CLIMBED",
            "health.READ_HEART_RATE",
            "health.READ_HEART_RATE_VARIABILITY",
            "health.READ_OXYGEN_SATURATION",
            "health.READ_RESPIRATORY_RATE",
            "health.READ_RESTING_HEART_RATE",
            "health.READ_SLEEP",
            "health.READ_STEPS",
            "health.READ_TOTAL_CALORIES_BURNED",
            "health.READ_WEIGHT",
        )
        // 3.24.0: a reminder has to go off at its minute, not whenever Android next wakes up.
        allowed += setOf("SCHEDULE_EXACT_ALARM", "USE_EXACT_ALARM")
        if (BuildConfig.FLAVOR == "ultimateplus") allowed += setOf(
            "ACCESS_NETWORK_STATE",
            "ACCESS_WIFI_STATE",
            "BLUETOOTH_ADVERTISE",
            // The car network: make a small Wi-Fi network for your own phones, or join one (no location use).
            "CHANGE_NETWORK_STATE",
            "CHANGE_WIFI_STATE",
            "NEARBY_WIFI_DEVICES",
            "CHANGE_WIFI_MULTICAST_STATE",
            "INTERNET",
            "READ_PHONE_STATE",
        )
        // 3.13.0: "timer 10 min" in search is handed to the clock app (a normal permission, with its own prefix).
        val baseline = allowed.map { "android.permission.$it" } + "com.android.alarm.permission.SET_ALARM" + "${ctx.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        assertEquals(emptySet<String>(), requested - baseline.toSet())
    }

    @Test fun dataExtractionRulesExcludeJournalFilesAndPrefs() {
        val sections = setOf("cloud-backup", "device-transfer")
        val exclusions = sections.associateWith { mutableSetOf<String>() }
        ctx.resources.getXml(R.xml.data_extraction_rules).use { parser ->
            var section: String? = null
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.depth == 2) section = if (parser.eventType == XmlPullParser.START_TAG) parser.name else null
                if (parser.eventType == XmlPullParser.START_TAG && parser.depth == 3 && parser.name == "exclude" &&
                    parser.getAttributeValue(null, "path") in listOf(null, ".")) {
                    val domain = parser.getAttributeValue(null, "domain") ?: continue
                    section?.let { exclusions[it]?.add(domain) }
                }
            }
        }
        for ((section, domains) in exclusions) {
            assertTrue("$section must exclude whole domains", domains.containsAll(setOf("file", "sharedpref", "root", "database")))
        }
    }

    @Test fun checkInQuickSettingsTileRequiresBindPermissionInFullEditions() {
        if (BuildConfig.FLAVOR != "ultimate" && BuildConfig.FLAVOR != "ultimateplus") return
        val info = ctx.packageManager.getServiceInfo(ComponentName(ctx.packageName, "app.ultimate.health.YouCheckInTileService"), 0)
        assertEquals("android.permission.BIND_QUICK_SETTINGS_TILE", info.permission)
        assertTrue(info.exported)
    }
}
