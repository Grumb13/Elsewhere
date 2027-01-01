package dev.grumb13.hinter.bubble

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.IOException
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private const val PNG_QUALITY = 100
private const val NAME_CHARS = 40

/**
 * Saves a screenshot of a bubble app as a PNG in Pictures/Screenshots, next to
 * the phone's own screenshots. MediaStore needs no permission for the app's
 * own files (Android 10+). Call off the main thread: encoding takes a moment.
 */
object ScreenshotSaver {

    const val FOLDER = "Screenshots"

    private fun openOrThrow(resolver: ContentResolver, uri: Uri): OutputStream =
        resolver.openOutputStream(uri) ?: throw IOException("no output stream")

    private fun writePng(bitmap: Bitmap, out: OutputStream) {
        val ok = out.use { bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }
        if (!ok) throw IOException("PNG encoding failed")
    }

    fun save(ctx: Context, bitmap: Bitmap, label: String): Uri {
        val resolver = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName(label, Date()))
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$FOLDER")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw IOException("the media store refused the file")
        try {
            val out = openOrThrow(resolver, uri)
            writePng(bitmap, out)
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            if (resolver.update(uri, values, null, null) != 1) throw IOException("Could not publish screenshot")
            return uri
        } catch (expected: Exception) {
            try {
                resolver.delete(uri, null, null)
            } catch (_: Exception) {
            }
            throw expected
        }
    }

    /**
     * "Elsewhere_<app>_<yyyyMMdd_HHmmss>.png" in [zone] (the phone's own by default); the
     * app name keeps only letters, digits, '-' and '_'. Screenshots saved before 1.6.2
     * are named "Bubble_…".
     */
    fun fileName(label: String, time: Date, zone: TimeZone = TimeZone.getDefault()): String {
        val app = label.map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '_' }
            .joinToString("").replace(Regex("_+"), "_").trim('_').take(NAME_CHARS).ifEmpty { "app" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).apply { timeZone = zone }.format(time)
        return "Elsewhere_${app}_$stamp.png"
    }
}
