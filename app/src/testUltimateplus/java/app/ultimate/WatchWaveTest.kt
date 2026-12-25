package app.ultimate

import androidx.test.core.app.ApplicationProvider
import app.ultimate.orb.Buddy
import app.ultimate.watch.WatchWave
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class)
class WatchWaveTest {
    private val app get() = ApplicationProvider.getApplicationContext<UltimateApp>()

    @Test fun theWatchsSwitchIsRemembered() {
        assertTrue(WatchWave.receive(app, "wave:on")); assertTrue(WatchWave.on.value); assertTrue(app.getSharedPreferences("watch_link", 0).getBoolean("wave", false))
        assertTrue(WatchWave.receive(app, "wave:off")); assertFalse(WatchWave.on.value); assertFalse(app.getSharedPreferences("watch_link", 0).getBoolean("wave", true))
    }
    @Test fun aWaveNeverBringsHimOutAndOtherMessagesAreLeftAlone() {
        assertTrue(WatchWave.receive(app, "wave:hi")); assertNull("he isn't out, so nothing starts", org.robolectric.Shadows.shadowOf(app).nextStartedService)
        for (other in listOf("gesture:shake", "pad:tap", "wave", "hr:70")) assertFalse(other, WatchWave.receive(app, other))
    }
}
