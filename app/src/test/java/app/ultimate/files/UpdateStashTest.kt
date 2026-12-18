package app.ultimate.files

import androidx.test.core.app.ApplicationProvider
import app.ultimate.home.FactsCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The update survives its file being deleted from Downloads, and an installed one is never offered again. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateStashTest {
    private val c get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test fun aCopyIsKeptAndSurvivesTheDownloadBeingDeleted() {
        val download = File(c.cacheDir, "Ultimate-Plus-2.69.0.apk").apply { writeBytes(ByteArray(4096) { it.toByte() }) }
        val kept = UpdateStash.keep(c, FoundUpdate(download, "2.69.0", 198))!!
        assertTrue(kept.file.path.startsWith(c.filesDir.path))
        download.delete()
        val again = UpdateStash.kept(c, myCode = 197)!!
        assertEquals(198L, again.versionCode); assertEquals("2.69.0", again.versionName); assertEquals(4096L, again.file.length())
    }

    @Test fun onceInstalledTheCopyIsDeleted() {
        val download = File(c.cacheDir, "u.apk").apply { writeBytes(ByteArray(100)) }
        val kept = UpdateStash.keep(c, FoundUpdate(download, "2.69.0", 198))!!
        assertNull(UpdateStash.kept(c, myCode = 198))
        assertFalse(kept.file.exists())
    }

    @Test fun onlyTheNewestCopyStays() {
        val a = File(c.cacheDir, "a.apk").apply { writeBytes(ByteArray(10)) }
        val b = File(c.cacheDir, "b.apk").apply { writeBytes(ByteArray(20)) }
        UpdateStash.keep(c, FoundUpdate(a, "2.69.0", 198)); UpdateStash.keep(c, FoundUpdate(b, "2.70.0", 199))
        assertEquals(199L, UpdateStash.kept(c, 197)!!.versionCode)
        assertEquals(1, File(c.filesDir, "update").listFiles()!!.size)
    }

    @Test fun anOldNoteOnHomeIsNotNewer() {
        assertTrue(FactsCache.newerThan("2.69.0", "2.68.0"))
        assertTrue(FactsCache.newerThan("2.68.1", "2.68.0"))
        assertTrue(FactsCache.newerThan("2.100.0", "2.99.9"))
        assertFalse(FactsCache.newerThan("2.67.1", "2.68.0"))
        assertFalse(FactsCache.newerThan("2.68.0", "2.68.0"))
        assertFalse(FactsCache.newerThan("?", "2.68.0"))
    }
}
