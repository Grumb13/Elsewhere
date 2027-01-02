package dev.grumb13.hinter.bubble

import org.junit.Assert.*
import org.junit.Test

class CaptureQueueTest {
    @Test fun missingHybridFrameNeverTriggersSynchronousReadback() {
        val results = mutableListOf<Int?>()
        captureSource(true, { false }, { 42 }) { results.add(it) }
        captureSource(true, { true }, { 42 }) { results.add(it) }
        captureSource(false, { false }, { 7 }) { results.add(it) }
        assertEquals(listOf(null, 7), results)
    }

    @Test fun closeBetweenCopyAndSaveStillAcceptsWrite() {
        val q = CaptureQueue(java.util.concurrent.Executors.newSingleThreadExecutor())
        try {
            assertTrue(q.begin())
            q.close()
            assertFalse(q.begin())
            assertEquals(42, q.io.submit<Int> { 42 }.get())
            q.finish()
            assertTrue(q.io.isShutdown)
        } finally { q.io.shutdownNow() }
    }

    @Test fun busyUntilCompletionEvenWhenCopyIsAsync() {
        val q = CaptureQueue(java.util.concurrent.Executors.newSingleThreadExecutor())
        try {
            assertTrue(q.begin())
            assertFalse(q.begin())
            q.finish()
            assertTrue(q.begin())
        } finally { q.io.shutdownNow() }
    }
}
