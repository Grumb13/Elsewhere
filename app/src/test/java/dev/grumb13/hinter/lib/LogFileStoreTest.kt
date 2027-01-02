package dev.grumb13.hinter.lib

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LogFileStoreTest {
    @Test fun partialClearPreservesBrokenRecordAndNewerEntries() {
        val dir = tmp.newFolder("partial")
        val store = LogFileStore(dir)
        store.append(Logging.Level.INFO, null, "old", 1000)
        store.append(Logging.Level.INFO, null, "recent", 3000)
        val file = File(dir, "app.log")
        file.appendText("broken")
        assertTrue(store.clearOlderThan(2000))
        assertTrue(file.readLines().contains("broken"))
        assertTrue(store.readSince(0, false).values.single().contains("recent"))
    }

    @Test fun corruptUtf8DoesNotGetRewrittenDuringPartialClear() {
        val dir = tmp.newFolder("corrupt")
        val store = LogFileStore(dir)
        store.append(Logging.Level.INFO, null, "valid")
        val file = File(dir, "app.log")
        val bytes = file.readBytes().apply { this[lastIndex - 2] = 0xff.toByte() }
        file.writeBytes(bytes)
        assertFalse(store.clearOlderThan(0))
        assertTrue(bytes.contentEquals(file.readBytes()))
    }

    @Test fun clearAllIgnoresClockAndRemovesStagingFiles() {
        val dir = tmp.newFolder("future")
        val store = LogFileStore(dir, 200)
        repeat(15) { store.append(Logging.Level.INFO, null, "future", 2_000_000_000_000L) }
        File(dir, "app.log.1.tmp").writeText("sensitive")
        assertTrue(store.clearAll())
        assertTrue(dir.listFiles()!!.isEmpty())
        store.append(Logging.Level.INFO, null, "new", 1_800_000_000_000L)
        assertTrue(store.readSince(1_900_000_000_000L, false).isEmpty())
        assertTrue(store.clearAll())
        assertTrue(store.clearAll())
        File(dir, "app.log").mkdir()
        assertFalse(store.clearAll())
    }

    @Test
    fun failedReadDoesNotDiscardTheOtherFile() {
        val dir = tmp.newFolder("bad")
        val backup = File(dir, "app.log.1")
        backup.writeText("unreadable record")
        File(dir, "app.log").mkdir()
        LogFileStore(dir).clearOlderThan(0)
        assertEquals("unreadable record", backup.readText())
    }

    @Test
    fun aSingleLargeUtf8RecordStaysBoundedAndReadable() {
        val dir = tmp.newFolder("large")
        val store = LogFileStore(dir, 200)
        store.append(Logging.Level.INFO, null, "ø🍓\n".repeat(200))
        assertTrue(File(dir, "app.log").length() <= 200)
        val text = store.readSince(0, false).values.single()
        assertFalse(text.contains('�'))
        assertTrue(text.contains("truncated"))
    }


    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun appendReadOrderAndSameMsCollision() {
        val store = LogFileStore(tmp.newFolder("logs"))
        val t = 1_800_000_000_000L
        store.append(Logging.Level.INFO, "Session", "first", nowMs = t)
        store.append(Logging.Level.DEBUG, "Session", "second\nline\twith\\slash", nowMs = t)
        store.append(Logging.Level.ERROR, null, "third", nowMs = t + 500)

        val asc = store.readSince(t - 1000, descendingOrder = false)
        assertEquals(3, asc.size)
        val values = asc.values.toList()
        assertEquals("[Session] first\n", values[0])
        assertEquals("[Session] second\nline\twith\\slash\n", values[1])
        assertEquals("third\n", values[2])

        val desc = store.readSince(t - 1000, descendingOrder = true)
        assertEquals(values.reversed(), desc.values.toList())
    }

    @Test
    fun rotatesWhenMaxFileSizeExceededAndStillReadsBothFiles() {
        val dir = tmp.newFolder("logs_rot")
        val store = LogFileStore(dir, maxFileBytes = 200L)
        val base = 1_800_000_000_000L
        for (i in 1..15) {
            store.append(Logging.Level.INFO, "Tag", "message-number-$i-padding-text", nowMs = base + i * 100L)
        }
        assertTrue("rotated backup file should exist", File(dir, "app.log.1").exists())
        val entries = store.readSince(base, descendingOrder = false)
        assertTrue("should retain recent entries across rotation", entries.size >= 5)
        assertTrue(entries.values.last().contains("message-number-15"))
    }

    @Test
    fun clearOlderThanDropsOnlyExpiredEntries() {
        val dir = tmp.newFolder("logs_clear")
        val store = LogFileStore(dir)
        val dayMs = 24L * 60L * 60L * 1000L
        val now = 1_800_000_000_000L
        store.append(Logging.Level.INFO, "Old", "stale", nowMs = now - 5 * dayMs)
        store.append(Logging.Level.INFO, "New", "fresh", nowMs = now - 1000L)

        store.clearOlderThan(Logging.cutoffFor(now, 2))
        val remaining = store.readSince(0L, descendingOrder = false)
        assertEquals(1, remaining.size)
        assertEquals("[New] fresh\n", remaining.values.single())
        assertFalse(File(dir, "app.log.1").exists())
    }

    @Test
    fun repeatedClearOlderThanNeverExceedsTwoTimesMaxFileSize() {
        val dir = tmp.newFolder("logs_bounded_clear")
        val maxBytes = 200L
        val store = LogFileStore(dir, maxFileBytes = maxBytes)
        val base = 1_800_000_000_000L
        var ts = base
        repeat(4) { round ->
            repeat(12) { i ->
                ts += 10L
                store.append(Logging.Level.INFO, "R$round", "payload-line-$i-abcdef", nowMs = ts)
            }
            store.clearOlderThan(base - 10_000L)
            val currentLen = File(dir, "app.log").takeIf { it.exists() }?.length() ?: 0L
            val backupLen = File(dir, "app.log.1").takeIf { it.exists() }?.length() ?: 0L
            assertTrue("current file exceeded maxBytes ($currentLen)", currentLen <= maxBytes + 80)
            assertTrue("backup file exceeded maxBytes ($backupLen)", backupLen <= maxBytes + 80)
            assertTrue(
                "total exceeded 2*maxBytes (${currentLen + backupLen})", currentLen + backupLen <= maxBytes * 2 + 80
            )
        }
    }
}
