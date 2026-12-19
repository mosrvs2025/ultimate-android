package app.ultimate

import app.ultimate.core.JsonFile
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class JsonFileTest {
    @get:Rule val folder = TemporaryFolder()
    private val file get() = File(folder.root, "index.json")

    @Test fun missingDoesNotCreateAFile() {
        assertEquals(0, JsonFile(file).read().length())
        assertFalse(file.exists())
    }

    @Test fun readsExistingArray() {
        file.writeText("[4,5]")
        assertEquals(5, JsonFile(file).read().getInt(1))
    }

    @Test fun corruptOriginalSurvivesLaterWritesAndRepeatedCorruption() = runBlocking {
        val store = JsonFile(file)
        for (bad in listOf("[broken", "{}")) {
            file.writeText(bad)
            assertEquals(0, store.read().length())
            store.write(JSONArray().put(7))
        }
        assertEquals("[broken", File(folder.root, "index.json.corrupt").readText())
        assertEquals("{}", File(folder.root, "index.json.corrupt.1").readText())
        assertEquals(7, store.read().getInt(0))
    }

    @Test fun roundTripAndReplacementLeaveNoTempFile() = runBlocking {
        val store = JsonFile(file)
        assertTrue(store.write(JSONArray().put("first")))
        assertEquals("first", store.read().getString(0))
        assertTrue(store.write(JSONArray().put("second")))
        assertEquals("[\"second\"]", JsonFile(file).read().toString())
        assertFalse(File(folder.root, "index.json.tmp").exists())
    }

    @Test fun unreadablePathIsNotTreatedAsAnEmptyArray() {
        file.mkdir()
        assertThrows(IOException::class.java) { JsonFile(file).read() }
        assertTrue(file.isDirectory)
    }

    @Test fun failedReplacementThrowsAndCleansUp() {
        file.mkdir()
        File(file, "keep").writeText("existing")
        assertThrows(IOException::class.java) { runBlocking { JsonFile(file).write(JSONArray()) } }
        assertEquals("existing", File(file, "keep").readText())
        assertFalse(File(folder.root, "index.json.tmp").exists())
    }
}
