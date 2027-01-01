package dev.grumb13.hinter.lib

import android.content.Context
import android.view.Surface
import dev.grumb13.hinter.Prefs
import dev.grumb13.hinter.services.ExtendService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

private const val FULL_SCREEN_DESTROY_DELAY_MS = 500L
private const val STOP_DESTROY_DELAY_MS = 250L


/**
 * The app's registry of virtual displays (one per app) and the entry point for
 * creating, re-pointing and releasing them. The displays themselves live in the
 * Shizuku root process (see RootService / DisplayHelper).
 *
 * @author legendsayantan
 */
open class MediaCore {
    private val scheduler = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "mediacore-displays").apply { isDaemon = true }
    }

    var virtualDisplayIds: java.util.concurrent.ConcurrentHashMap<String, Int> =
        java.util.concurrent.ConcurrentHashMap()

    /** Where an app's display draws, and its size; [densityDpi] null = the density preference decides. */
    class DisplayTarget(val surface: Surface, val width: Int, val height: Int, val densityDpi: Int? = null)

    /**
     * Creates the virtual display for [packageName] (or re-points and resizes an
     * existing one). [DisplayTarget.densityDpi], when given, is used as-is; otherwise the
     * upstream density preference ([Prefs.densityScale]/[Prefs.densityAuto]) applies.
     * Lab 8: [displayName] is what reaches DisplayHelper (see [AwakeDisplayName]);
     * the display is still registered under [packageName].
     */
    fun setupVirtualDisplay(
        context: Context,
        packageName: String,
        target: DisplayTarget,
        displayName: String = packageName
    ) {
        val surface = target.surface
        val width = target.width
        val height = target.height
        val density = target.densityDpi ?: run {
            val metrics = context.resources.displayMetrics
            val prefs = Prefs(context)
            computeDensityDpi(
                width = width,
                height = height,
                screen = ScreenSpec(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi),
                densityScale = prefs.densityScale,
                densityAuto = prefs.densityAuto
            )
        }

        val existingDisplayId = virtualDisplayIds[packageName]
        if (existingDisplayId != null) {
            ExtendService.svc?.resizeVirtualDisplay(existingDisplayId, width, height, density)
            updateSurface(packageName, surface)
            return
        }

        // Pass the Parcelable Surface across IPC directly into the Shizuku process
        val displayId = ExtendService.svc?.createVirtualDisplay(
            displayName,
            width,
            height,
            density,
            surface
        ) ?: -1

        if (displayId != -1) {
            virtualDisplayIds[packageName] = displayId
            virtualDisplayReady(packageName, displayId)
        }
    }

    /**
     * Releases the display of [packageName]. The display is created without
     * DESTROY_CONTENT_ON_REMOVAL, so Android moves its app to the main screen.
     */
    fun fullScreen(packageName: String) {
        val savedDisplayId = virtualDisplayIds.remove(packageName) ?: return
        scheduleDestroy(savedDisplayId, FULL_SCREEN_DESTROY_DELAY_MS)
    }

    fun stopVirtualDisplay(packageName: String) {
        // Capture and detach the displayId immediately before the 250 ms delay so a quick
        // re-add of the same package can never have its newly created display destroyed.
        val savedDisplayId = virtualDisplayIds.remove(packageName)
        appTaskToClear(packageName)
        if (savedDisplayId != null) {
            scheduleDestroy(savedDisplayId, STOP_DESTROY_DELAY_MS)
        }
    }

    private fun scheduleDestroy(displayId: Int, delayMs: Long) {
        try {
            scheduler.schedule({
                try {
                    ExtendService.svc?.destroyVirtualDisplay(displayId)
                } catch (_: Throwable) {
                }
            }, delayMs, TimeUnit.MILLISECONDS)
        } catch (_: RejectedExecutionException) {
            // Scheduler is already shutting down.
        }
    }

    /** Graceful shutdown: stops accepting new tasks while letting pending display teardowns finish. */
    fun shutdown() {
        scheduler.shutdown()
    }

    /** Immediate shutdown: cancels queued delayed display teardowns (caller flushes via destroyAllVirtualDisplays). */
    fun shutdownNow() {
        scheduler.shutdownNow()
    }

    fun updateSurface(packageName: String, surface: Surface) {
        virtualDisplayIds[packageName]?.let {
            ExtendService.svc?.updateVirtualDisplaySurface(it, surface)
        } ?: error("Virtual display for $packageName not found")
    }

    open fun virtualDisplayReady(packageName: String, displayID: Int) {}
    open fun appTaskToClear(packageName: String) {}

    /** The screen's pixel size and dpi that a virtual display's density is scaled against. */
    data class ScreenSpec(val width: Int, val height: Int, val densityDpi: Int)

    companion object {
        @Volatile
        var mInstance: MediaCore? = null

        /**
         * Computes virtual display DPI in [Double] arithmetic so QHD+ dimensions
         * (e.g. 1440 * 3120 * 560 > Int.MAX_VALUE) never overflow to negative DPI.
         */
        internal fun computeDensityDpi(
            width: Int,
            height: Int,
            screen: ScreenSpec,
            densityScale: Float,
            densityAuto: Boolean
        ): Int {
            val raw = if (densityAuto && screen.width > 0 && screen.height > 0) {
                val vdArea = width.toDouble() * height.toDouble()
                val screenArea = screen.width.toDouble() * screen.height.toDouble()
                (vdArea * screen.densityDpi.toDouble() * densityScale.toDouble()) / screenArea
            } else {
                screen.densityDpi.toDouble() * densityScale.toDouble()
            }
            return if (raw.isFinite()) raw.roundToInt().coerceAtLeast(1) else screen.densityDpi.coerceAtLeast(1)
        }
    }
}
