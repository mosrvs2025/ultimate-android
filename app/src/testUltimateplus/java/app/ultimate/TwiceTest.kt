package app.ultimate

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import app.ultimate.audio.engine.AudioEntry
import app.ultimate.audio.model.OutFormat
import app.ultimate.home.HomeScreen
import app.ultimate.home.LibraryScreen
import app.ultimate.core.UltimateTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** An edited sound belongs to two tools' store but is one file. Shown twice it crashed Home and the Library (3.0.1 to 3.55, on a real phone). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w411dp-h6000dp-xxhdpi")
class TwiceTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<UltimateApp>()

    /** Says yes to every file, as the phone's own media store does for files that are there. */
    class Files : android.content.ContentProvider() {
        override fun onCreate() = true
        override fun query(u: android.net.Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = android.database.MatrixCursor(p ?: arrayOf("_id")).apply { addRow(arrayOfNulls<Any>(columnCount)) }
        override fun getType(u: android.net.Uri) = "audio/mpeg"
        override fun insert(u: android.net.Uri, v: android.content.ContentValues?) = null
        override fun delete(u: android.net.Uri, s: String?, a: Array<String>?) = 0
        override fun update(u: android.net.Uri, v: android.content.ContentValues?, s: String?, a: Array<String>?) = 0
    }

    @Before fun anEdit() = runBlocking {
        org.robolectric.Robolectric.setupContentProvider(Files::class.java, "twice.files")
        app.audioStore.add(AudioEntry("99c7691e", 1_000L, "Song", "Song edit", "content://twice.files/1", 9_000, 60_000, OutFormat.entries.first(), 128_000, 44_100, 2, listOf(0.2f, 0.8f), edited = true))
        app.audioStore.add(AudioEntry("11111111", 900L, "Clip", "Clip sound", "content://twice.files/2", 9_000, 60_000, OutFormat.entries.first(), 128_000, 44_100, 2, listOf(0.2f, 0.8f)))
    }

    @Test fun homeOpensAfterAnEdit() {
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { HomeScreen(app, PaddingValues()) } }
        seen()
    }

    @Test fun theLibraryShowsItOnce() {
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { LibraryScreen(app, PaddingValues()) } }
        seen()
        assertEquals(1, compose.onAllNodesWithText("Clip sound").fetchSemanticsNodes().size)
    }

    /** The tools' lists arrive one after the other, so this keeps going well after the first copy: it's the second one that crashed. */
    private fun seen() {
        for (i in 0 until 60) { compose.mainClock.advanceTimeBy(200); org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        assertEquals(1, compose.onAllNodesWithText("Song edit").fetchSemanticsNodes().size)
        assertEquals(listOf(1, 1), listOf("audio", "audioedit").map { id -> app.tools.first { it.id == id }.library.value.size })
    }
}
