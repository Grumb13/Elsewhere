package dev.grumb13.hinter.bubble

import java.util.concurrent.ExecutorService

internal inline fun <T> captureSource(hybrid: Boolean, enqueue: () -> Boolean, texture: () -> T?, then: (T?) -> Unit) {
    if (!hybrid) then(texture()) else if (!enqueue()) then(null)
}

internal class CaptureQueue(val io: ExecutorService) {
    // Admission and completion run on main. The single accepted job owns both stages.
    private var busy = false
    private var closed = false

    fun begin(): Boolean {
        if (closed || busy) return false
        busy = true
        return true
    }

    fun finish() {
        busy = false
        if (closed) io.shutdown()
    }

    fun close() {
        closed = true
        if (!busy) io.shutdown()
    }
}
