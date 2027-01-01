package dev.grumb13.hinter.lib

import android.util.Log
import android.view.Surface

/** Native reader for parked displays. Compat uses the Kotlin reader instead. */
internal object RustReader {
    external fun open(width: Int, height: Int): Long
    external fun openAsync(width: Int, height: Int): Long
    external fun fences(id: Long): Long
    external fun surface(id: Long): Surface?
    external fun count(id: Long, errors: Boolean): Long
    /** Pacing since the last call, laid out like FrameStats.snapshot; null once closed. Starts a new segment. */
    external fun segment(id: Long): LongArray?
    external fun close(id: Long)
    external fun live(): Int

    data class Session(val id: Long, val output: Surface)

    fun create(width: Int, height: Int, asyncDrain: Boolean): Session? {
        try {
            System.loadLibrary("elsewhere_reader")
            val id = if (asyncDrain) openAsync(width, height) else open(width, height)
            check(id > 0) { "NDK reader rejected dimensions or usage" }
            var accepted = false
            try {
                val result = Session(id, checkNotNull(surface(id)))
                accepted = true
                return result
            } finally {
                if (!accepted) close(id)
            }
        } catch (e: LinkageError) {
            Log.w("NativeLab", "JNI unavailable; using Kotlin", e)
        } catch (expected: RuntimeException) {
            Log.w("NativeLab", "NDK setup failed; using Kotlin", expected)
        }
        return null
    }
}
