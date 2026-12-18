package app.ultimate.mesh

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.ultimate.mesh.home.CarNet
import app.ultimate.core.UltimateTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CarNetworkCardTest {
    @get:Rule val compose = createComposeRule()

    @Test fun offOffersToMakeOrJoin_andHostingShowsTheNetworkAndStop() {
        var state by androidx.compose.runtime.mutableStateOf<CarNetwork.State>(CarNetwork.State.Off)
        var made = 0; var stopped = 0
        fun show(next: CarNetwork.State) {
            compose.runOnUiThread { state = next; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
            compose.mainClock.advanceTimeBy(500)
        }
        compose.mainClock.autoAdvance = false   // the theme animates forever
        compose.setContent { UltimateTheme { CarNetworkCard(state, onHost = { made++ }, onJoin = {}, onStop = { stopped++ }) } }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Make one here").performClick()
        assertEquals(1, made)
        compose.onNodeWithText("Join").assertExists()
        show(CarNetwork.State.Hosting(CarNet.Join("AndroidShare_4821", "k7m2p9q4r8s3t6v5")))
        compose.onNodeWithText("AndroidShare_4821 · k7m2p9q4r8s3t6v5").assertExists()
        compose.onNodeWithText("Stop the car network").performClick()
        assertEquals(1, stopped)
        show(CarNetwork.State.Failed("Turn off this phone's own Wi-Fi hotspot first, then try again."))
        compose.onNodeWithText("Turn off this phone's own Wi-Fi hotspot first, then try again.").assertExists()
        compose.onNodeWithText("Make one here").assertExists()
    }
}
