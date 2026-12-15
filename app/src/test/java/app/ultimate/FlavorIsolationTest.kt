package app.ultimate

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

    @Test fun cloudBackupStaysDisabledInEveryEdition() {
        assertEquals(0, ctx.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
    }
}
