package app.ultimate.shots

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.left.LeftAndroid
import app.ultimate.left.LeftReceiver
import app.ultimate.left.LeftStore
import app.ultimate.left.LeftThings
import app.ultimate.left.LeftThingsScreen
import app.ultimate.left.Spot
import app.ultimate.left.Thing
import app.ultimate.left.ThingKind
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Where did I leave it: the page, and what happens when a device lets go. Made-up devices and places. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h900dp-xxhdpi")
class LeftShotsTest {
    @get:Rule val compose = createComposeRule()
    private val app: UltimateApp get() = ApplicationProvider.getApplicationContext()
    private val store get() = LeftStore.get(app)
    private val all = arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    @Before @After fun clean() = androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot { store.forget(); store.turn(false) }
    private fun save(n: String) = System.getProperty("screenshots.dir")?.let { compose.onRoot().captureRoboImage(File(File(it).apply { mkdirs() }, "$n.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5))) }
    private fun state() = app.packageManager.getComponentEnabledSetting(ComponentName(app, LeftReceiver::class.java))

    @Test fun offUntilYouTurnItOn() {
        assertFalse(store.on)
        shadowOf(app).grantPermissions(*all.take(3).toTypedArray())
        compose.setContent { UltimateTheme { LeftThingsScreen({ listOf(Thing("a", "Galaxy Buds3", ThingKind.Buds)) }) {} } }
        save("left_off")
        compose.onNodeWithContentDescription("Remember where things disconnect").performClick(); compose.waitForIdle()
        assertTrue(store.on); assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, state())
        compose.onNodeWithText("Choose Allow all the time").assertIsDisplayed(); save("left_step")
        compose.onNodeWithContentDescription("Remember where things disconnect").performClick(); compose.waitForIdle()
        assertFalse(store.on); assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, state())
    }

    @Test fun showsEachThing() {
        // The phone has been on a while.
        SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + 3_600_000)
        shadowOf(app).grantPermissions(*all); store.turn(true)
        shadowOf(BluetoothAdapter.getDefaultAdapter()).setEnabled(true)
        val now = System.currentTimeMillis(); val things = listOf(Thing("a", "Galaxy Buds3", ThingKind.Buds), Thing("b", "Galaxy Watch Ultra", ThingKind.Watch), Thing("c", "Uconnect", ThingKind.Car), Thing("d", "Flip 6", ThingKind.Speaker))
        store.change { l -> LeftThings.placed(LeftThings.left(l, things[0], now - 7_200_000), "a", now - 7_200_000, Spot(40.0, -75.0, 12, now - 7_200_000)) }
        store.change { LeftThings.connected(it, things[1], now) }; store.change { LeftThings.left(it, things[2], now - 3_000_000) }
        compose.setContent { UltimateTheme { LeftThingsScreen({ things }) {} } }
        save("left_things")
        compose.onNodeWithText("Disconnected 2 hours ago · tap for the map").assertIsDisplayed(); compose.onNodeWithText("Connected now").assertIsDisplayed(); compose.onNodeWithText("Disconnected 50 minutes ago · no place saved").assertIsDisplayed()
        compose.onNodeWithContentDescription("Follow Galaxy Buds3").performClick(); compose.waitForIdle()
        assertTrue(store.things.value.none { it.address == "a" })
        compose.onNodeWithContentDescription("Follow Galaxy Buds3").performClick(); compose.waitForIdle()
    }

    private fun device(address: String, name: String, paired: Boolean = true): BluetoothDevice = BluetoothAdapter.getDefaultAdapter().getRemoteDevice(address).also { shadowOf(it).setName(name); shadowOf(it).setBondState(if (paired) BluetoothDevice.BOND_BONDED else BluetoothDevice.BOND_NONE) }
    private fun hear(action: String, d: BluetoothDevice) = LeftReceiver().onReceive(app, Intent(action).putExtra(BluetoothDevice.EXTRA_DEVICE, d))
    private fun phoneAt(lat: Double, minutesAgo: Long) = shadowOf(app.getSystemService(LocationManager::class.java)).run {
        setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        setLastKnownLocation(LocationManager.GPS_PROVIDER, Location(LocationManager.GPS_PROVIDER).apply { latitude = lat; longitude = -75.0; accuracy = 9f; time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() - minutesAgo * 60_000_000_000 })
    }

    @Test fun notesTheTimeAndPlaceWhenItLetsGo() {
        SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + 3_600_000)
        shadowOf(app).grantPermissions(*all); phoneAt(40.0, 1)
        val buds = device("00:11:22:33:44:55", "Galaxy Buds3")
        hear(BluetoothDevice.ACTION_ACL_DISCONNECTED, buds); assertTrue("nothing while it's off", store.things.value.isEmpty())
        store.turn(true)
        hear(BluetoothDevice.ACTION_ACL_CONNECTED, buds); assertTrue(store.things.value.single().on)
        hear(BluetoothDevice.ACTION_ACL_DISCONNECTED, buds); store.things.value.single().let { assertFalse(it.on); assertEquals(40.0, it.spot!!.lat, 1e-9); assertEquals(9, it.spot!!.accuracy); assertEquals(ThingKind.Buds, it.kind) }
        hear(BluetoothDevice.ACTION_ACL_DISCONNECTED, device("00:11:22:33:44:66", "Somebody's", paired = false)); assertEquals("only things paired with this phone", 1, store.things.value.size)
        store.skip("00:11:22:33:44:55", true); hear(BluetoothDevice.ACTION_ACL_DISCONNECTED, buds); assertTrue(store.things.value.isEmpty()); store.skip("00:11:22:33:44:55", false)
    }

    @Test fun withoutLocationItNotesOnlyTheTime() {
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT); shadowOf(app).denyPermissions(*all.drop(1).toTypedArray())
        store.turn(true)
        // Called straight, there is no broadcast to hold open, so ask for the parts it would run.
        store.change { LeftThings.left(it, Thing("a", "Galaxy Buds3", ThingKind.Buds), 5L) }
        var said: Spot? = Spot(0.0, 0.0, 1, 1); LeftAndroid.measure(app, 1_000) { said = it }; assertNull(said); assertNull(LeftAndroid.known(app))
        assertNull(store.things.value.single().spot)
    }
}
