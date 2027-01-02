package dev.grumb13.hinter.lib

/** Best-effort rollback, including allocation failure during encoding. Preserve the original error. */
internal inline fun <T> publishPending(remove: () -> Unit, publish: () -> T): T {
    try {
        return publish()
    } catch (failure: Throwable) {
        try {
            remove()
        } catch (_: Exception) {
        } catch (_: OutOfMemoryError) {
        }
        throw failure
    }
}
