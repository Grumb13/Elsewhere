package dev.grumb13.hinter.bubble

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.core.graphics.createBitmap

private const val COLOR_SAMPLE_SIZE_PX = 24
private const val ALPHA_SHIFT = 24
private const val MIN_OPAQUE_ALPHA = 160
private const val RED_SHIFT = 16
private const val CHANNEL_MASK = 0xFF
private const val GREEN_SHIFT = 8
private const val MIN_CHROMA_SPREAD = 24
private const val MIN_COLOR_PIXELS = 8
private const val HSV_ARRAY_SIZE = 3
private const val MIN_COLOR_SATURATION = 0.45f
private const val MIN_COLOR_VALUE = 0.75f

/** Lab 9: the Android side of [LookSettings] - the palette from the phone's state, app colours, motion. */
object LookAndroid {

    fun isNight(ctx: Context): Boolean =
        (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    /** Material You needs Android 12. */
    val hasSystemColors: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    fun palette(ctx: Context, s: LookSettings): Palette =
        Palette.of(s, isNight(ctx), if (s.theme == LookTheme.YOU) systemColors(ctx) else null)

    /** The phone's Material You colours, or null below Android 12. */
    fun systemColors(ctx: Context): SystemColors? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return try {
            SystemColors(
                accent100 = ctx.getColor(android.R.color.system_accent1_100),
                accent200 = ctx.getColor(android.R.color.system_accent1_200),
                accent900 = ctx.getColor(android.R.color.system_accent1_900),
                neutral50 = ctx.getColor(android.R.color.system_neutral1_50),
                neutral800 = ctx.getColor(android.R.color.system_neutral1_800),
                neutral900 = ctx.getColor(android.R.color.system_neutral1_900),
                neutralVariant200 = ctx.getColor(android.R.color.system_neutral2_200),
                neutralVariant700 = ctx.getColor(android.R.color.system_neutral2_700),
                neutralVariant800 = ctx.getColor(android.R.color.system_neutral2_800),
                neutralVariant900 = ctx.getColor(android.R.color.system_neutral2_900)
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * An app's own colour for the stripe: the average of its icon's opaque
     * pixels, made a little brighter and more saturated so it shows on a dark
     * bar. Drawn once into a 24 px bitmap; null when the icon has no colour.
     */
    fun appColor(icon: Drawable?): Int? {
        if (icon == null) return null
        return try {
            averageColor(iconPixels(icon))
        } catch (_: Exception) {
            null
        }
    }

    private fun iconPixels(icon: Drawable): IntArray {
        val size = COLOR_SAMPLE_SIZE_PX
        val bmp = createBitmap(size, size)
        val d = icon.constantState?.newDrawable()?.mutate() ?: icon
        d.setBounds(0, 0, size, size)
        d.draw(Canvas(bmp))
        val px = IntArray(size * size)
        bmp.getPixels(px, 0, size, 0, 0, size, size)
        bmp.recycle()
        return px
    }

    private fun averageColor(px: IntArray): Int? {
        var r = 0L
        var g = 0L
        var b = 0L
        var n = 0
        for (p in px) {
            val pr = (p shr RED_SHIFT) and CHANNEL_MASK
            val pg = (p shr GREEN_SHIFT) and CHANNEL_MASK
            val pb = p and CHANNEL_MASK
            // Near-grey pixels (white outlines, black shadows) say little about the app's colour.
            val coloured = maxOf(pr, pg, pb) - minOf(pr, pg, pb) >= MIN_CHROMA_SPREAD
            if ((p ushr ALPHA_SHIFT) < MIN_OPAQUE_ALPHA || !coloured) continue
            r += pr; g += pg; b += pb; n++
        }
        if (n < MIN_COLOR_PIXELS) return null
        val hsvv = FloatArray(HSV_ARRAY_SIZE)
        Color.RGBToHSV((r / n).toInt(), (g / n).toInt(), (b / n).toInt(), hsvv)
        return hsv(hsvv[0], hsvv[1].coerceAtLeast(MIN_COLOR_SATURATION), hsvv[2].coerceAtLeast(MIN_COLOR_VALUE))
    }

    /** A light tick on [v] when haptics are on in the look settings. */
    fun tick(v: View, s: LookSettings) {
        if (!s.haptics) return
        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

}
