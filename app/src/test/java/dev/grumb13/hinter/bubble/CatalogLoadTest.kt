package dev.grumb13.hinter.bubble

import org.junit.Assert.*
import org.junit.Test

class CatalogLoadTest {
    @Test fun receiverFailureDoesNotInterruptShutdown() {
        var stopped = false
        val error = closeCatalog({ throw IllegalArgumentException() }, { stopped = true })
        assertTrue(stopped)
        assertEquals("IllegalArgumentException", error)
    }

    @Test fun warmOpensAndRepeatedInvalidationsAreCoalesced() {
        val load = CatalogLoad()
        assertTrue(load.request())
        repeat(10) { assertFalse(load.request()) }
        assertTrue(load.complete(true))
        repeat(20) { assertFalse(load.request()) }
        load.invalidate()
        assertTrue(load.request())
        repeat(4) { load.invalidate(); assertFalse(load.request()) }
        assertFalse(load.complete(true))
        assertTrue(load.request())
        assertTrue(load.complete(true))
        assertFalse(load.request())
    }

    @Test fun failureAllowsRetryAtNextOpen() {
        val load = CatalogLoad()
        assertTrue(load.request())
        assertFalse(load.complete(false))
        assertTrue(load.request())
    }
}
