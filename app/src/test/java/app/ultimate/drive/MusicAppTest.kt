package app.ultimate.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MusicAppTest {
    private val day = 86_400_000L
    private val now = 100 * day
    private val installed = setOf("com.suno.android", "com.spotify.music", "com.sec.android.app.music")

    @Test fun theAppYouPlayWins() {
        // Suno played today and often; Spotify installed but never played: Suno.
        assertEquals("com.suno.android", MusicApp.pick(mapOf("com.suno.android" to (30 to now - 3_600_000)), emptyMap(), "com.sec.android.app.music", installed, now))
    }

    @Test fun recentPlaysOutweighOldOnes() {
        val heard = mapOf("com.spotify.music" to (40 to now - 120 * day), "com.suno.android" to (6 to now - day))
        assertEquals("com.suno.android", MusicApp.pick(heard, emptyMap(), null, installed, now))
    }

    @Test fun thenBackgroundTimeThenTheDefault() {
        assertEquals("com.suno.android", MusicApp.pick(emptyMap(), mapOf("com.suno.android" to 3 * 3_600_000L, "com.spotify.music" to 60_000L), null, installed, now))
        assertEquals("com.sec.android.app.music", MusicApp.pick(emptyMap(), emptyMap(), "com.sec.android.app.music", installed, now))
    }

    @Test fun neverAGuessFromAList() {
        // Spotify is installed, but nothing says you use it: no suggestion.
        assertNull(MusicApp.pick(emptyMap(), emptyMap(), null, installed, now))
        // An uninstalled app is never offered.
        assertNull(MusicApp.pick(mapOf("com.gone.player" to (50 to now)), emptyMap(), null, installed, now))
    }
}
