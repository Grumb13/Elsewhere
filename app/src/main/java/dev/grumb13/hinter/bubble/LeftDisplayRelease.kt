package dev.grumb13.hinter.bubble

import dev.grumb13.hinter.services.IRootService

/**
 * Releases a virtual display that an app has just LEFT for another display.
 *
 * A plain release runs SystemUI's display-disconnect handling, which moves every
 * task its (possibly stale) list still places on that display to the BOTTOM of the
 * main screen - the app that just moved away included. The root process's
 * `releaseEmptyDisplay` releases in DESTROY mode instead, and only when nothing but a
 * launcher is left there. A plain release is the fallback for any other answer.
 */
internal object LeftDisplayRelease {
    /** Releases display [id]; returns the log text of the path that ran. Off the main thread. */
    fun release(svc: IRootService?, id: Int): String {
        if (svc == null) return "no root service"
        val r = try {
            svc.releaseEmptyDisplay(id)
        } catch (expected: Exception) {
            "Error: ${expected.javaClass.simpleName}: ${expected.message}"
        }
        return if (isExplicitAnswer(r)) r!! else plainRelease(svc, id, r)
    }

    private fun plainRelease(svc: IRootService, id: Int, r: String?): String = try {
        svc.destroyVirtualDisplay(id)
        "plain release ($r)"
    } catch (expected: Exception) {
        "plain release failed: ${expected.javaClass.simpleName} ($r)"
    }

    /** "DONE …" (released in DESTROY mode) or "KEEP …" (kept, so nothing on it is closed). */
    fun isExplicitAnswer(reply: String?): Boolean =
        reply != null && (reply.startsWith("DONE ") || reply.startsWith("KEEP "))
}
