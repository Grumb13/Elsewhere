package dev.grumb13.hinter.bubble

import android.content.Context
import android.graphics.Bitmap
import dev.grumb13.hinter.R
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/** Owns capture through publication, independently of the overlay's view lifetime. */
internal class PanelScreenshots(
    private val app: Context,
    private val log: (String) -> Unit,
    private val fail: (String) -> Unit,
    private val hint: (String) -> Unit
) {
    private val queue = CaptureQueue(Executors.newSingleThreadExecutor())

    fun close() = queue.close()

    fun take(panel: AppPanelView, label: String, onSaved: () -> Unit) {
        if (!queue.begin()) {
            hint(app.getString(R.string.bubble_screenshot_busy))
            return
        }
        panel.captureLater(queue.io) { bitmap ->
            if (bitmap == null) {
                queue.finish()
                hint(app.getString(R.string.bubble_screenshot_not_ready))
            } else save(bitmap, label, onSaved)
        }
    }

    private fun save(bitmap: Bitmap, label: String, onSaved: () -> Unit) {
        val size = "${bitmap.width}x${bitmap.height}"
        try {
            queue.io.execute {
                val error = try {
                    ScreenshotSaver.save(app, bitmap, label)
                    null
                } catch (failure: Exception) {
                    failure.javaClass.simpleName
                } catch (_: OutOfMemoryError) {
                    "not enough memory"
                } finally {
                    bitmap.recycle()
                }
                // The controller removes its Handler callbacks during shutdown.
                app.mainExecutor.execute {
                    queue.finish()
                    if (error == null) {
                        log("screenshot saved ($size)")
                        onSaved()
                    } else fail("The screenshot could not be saved: $error")
                }
            }
        } catch (_: RejectedExecutionException) {
            bitmap.recycle()
            queue.finish()
            fail("The screenshot could not be saved: queue closed")
        }
    }
}
