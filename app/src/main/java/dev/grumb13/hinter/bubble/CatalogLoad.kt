package dev.grumb13.hinter.bubble

internal fun closeCatalog(unregister: () -> Unit, stop: () -> Unit): String? {
    return try {
        unregister()
        null
    } catch (failure: RuntimeException) {
        failure.javaClass.simpleName
    } finally {
        stop()
    }
}

internal class CatalogLoad {
    private var loading = false
    private var dirty = true

    fun request(): Boolean {
        if (loading || !dirty) return false
        loading = true
        dirty = false
        return true
    }

    fun invalidate() { dirty = true }

    fun complete(success: Boolean): Boolean {
        loading = false
        if (!success) dirty = true
        return !dirty
    }

    val superseded get() = loading && dirty
}
