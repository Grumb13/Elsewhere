package dev.grumb13.hinter.services

private const val FIRST_WAIT_MS = 2_000L
private const val SECOND_WAIT_MS = 10_000L
private const val THIRD_WAIT_MS = 30_000L

/**
 * 1.7.0: how often [ExtendService] binds RootService again by itself after the
 * helper process went away or stopped answering (review: Samsung left the bubble
 * without an engine until the next tile tap). A few one-shot waits, never a
 * repeating timer; a successful connect gives the budget back.
 */
internal class RebindBudget(
    private val waitsMs: LongArray = longArrayOf(FIRST_WAIT_MS, SECOND_WAIT_MS, THIRD_WAIT_MS)
) {
    private var used = 0

    /** The wait before the next automatic bind, or null when the budget is spent. */
    fun next(): Long? = waitsMs.getOrNull(used)?.also { used++ }

    fun reset() {
        used = 0
    }
}
