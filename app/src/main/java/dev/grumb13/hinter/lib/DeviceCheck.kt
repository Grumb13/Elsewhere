package dev.grumb13.hinter.lib

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowInsets
import android.view.WindowManager
import rikka.shizuku.Shizuku
import java.util.Locale
import kotlin.math.roundToInt

private const val SHELL_UID = 2000
private const val ERROR_CHARS = 60
private const val PERCENT = 100f

/**
 * 1.7.0: one log line per start that says what this phone offers Hinter, so a
 * log from a phone nobody here has tested answers the first questions by itself:
 * model and Android build, how Shizuku runs, whether the hidden Android methods
 * the engine calls exist, Game Mode, the navigation type and the screen.
 *
 * Read once per connect, off the main thread. The formatting is pure and
 * unit-tested; the readers catch everything and say "unknown" instead.
 */
object DeviceCheck {

    /**
     * Hidden Android methods the engine calls by name (class to method). A phone
     * maker can remove or rename them; one that is missing explains a feature
     * that fails only on that phone.
     */
    val HIDDEN_METHODS: List<Pair<String, String>> = listOf(
        "android.app.IActivityTaskManager" to "moveRootTaskToDisplay",
        "android.app.IActivityTaskManager" to "startActivityFromRecents",
        "android.app.IActivityTaskManager" to "moveTaskToFront",
        "android.hardware.input.IInputManager" to "injectInputEvent",
        "android.view.InputEvent" to "setDisplayId",
        "android.view.IWindowManager" to "setRemoveContentMode",
        "android.hardware.display.VirtualDisplayConfig\$Builder" to "setDisplayCutout",
    )

    /** The whole line, e.g. "Google Pixel 9, Android 17 (SDK 37), build …; Shizuku as shell …". */
    fun line(ctx: Context, shell: (String) -> String?): String {
        val game = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                shell("/system/bin/cmd game list-modes ${ctx.packageName}")
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        return listOf(
            "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}), Android ${Build.VERSION.RELEASE} (SDK " +
                "${Build.VERSION.SDK_INT})",
            "build ${Build.DISPLAY}, security patch ${Build.VERSION.SECURITY_PATCH}",
            shizukuUser(),
            "hidden methods: " + hiddenSummary(missingMethods(::hasMethod), HIDDEN_METHODS.size),
            "Game Mode: " + gameModeName(Build.VERSION.SDK_INT, game),
            "navigation: " + navigationName(navigationMode(ctx)),
            screen(ctx),
        ).joinToString("; ")
    }

    /** "Shizuku as shell (adb) v13" - also the third line of an exported log's header. */
    fun shizukuUser(): String {
        val uid = try {
            Shizuku.getUid()
        } catch (_: Throwable) {
            null
        }
        val version = try {
            Shizuku.getVersion()
        } catch (_: Throwable) {
            null
        }
        return shizukuName(uid, version)
    }

    fun shizukuName(uid: Int?, version: Int?): String = when (uid) {
        null -> "Shizuku not connected"
        0 -> "Shizuku as root"
        SHELL_UID -> "Shizuku as shell (adb)"
        else -> "Shizuku as uid $uid"
    } + if (uid != null && version != null) " v$version" else ""

    /** Short names ("IActivityTaskManager.moveRootTaskToDisplay") of the methods [has] does not find. */
    fun missingMethods(has: (String, String) -> Boolean): List<String> =
        HIDDEN_METHODS.filterNot { (cls, method) -> has(cls, method) }
            .map { (cls, method) -> cls.substringAfterLast('.').replace('$', '.') + "." + method }

    /** 1.7.0: says where it looked - the helper process (where the engine runs) is not checked. */
    fun hiddenSummary(missing: List<String>, total: Int): String =
        (if (missing.isEmpty()) "all $total found"
        else "${total - missing.size} of $total found, missing ${missing.joinToString(", ")}") + " (app process only)"

    /** The app process has the hidden-API exemption (HinterApplication), so hidden members are listed. */
    private fun hasMethod(cls: String, name: String): Boolean = try {
        val c = Class.forName(cls)
        c.methods.any { it.name == name } || c.declaredMethods.any { it.name == name }
    } catch (_: Throwable) {
        false
    }

    /**
     * What `cmd game list-modes <Hinter>` says about Game Mode (Hinter itself is no game; any answer proves the
     * command).
     */
    fun gameModeName(sdk: Int, answer: String?): String {
        val a = answer?.trim()
        return when {
            sdk < Build.VERSION_CODES.TIRAMISU -> "needs Android 13"
            a == null -> "no answer"
            // 1.7.0: Hinter is no game, so the answer refuses it - with or without "Error:".
            a.contains("not of game type", ignoreCase = true) -> "available"
            a.startsWith("Error") -> "refused (${a.take(ERROR_CHARS)})"
            a.contains(
                "Can't find service", ignoreCase = true
            ) || a.contains("Unknown command", ignoreCase = true) -> "missing"
            else -> "available"
        }
    }

    /** Android's config_navBarInteractionMode: 0 = 3 buttons, 1 = 2 buttons, 2 = gestures. */
    fun navigationName(mode: Int?): String = when (mode) {
        0 -> "3 buttons"
        1 -> "2 buttons"
        2 -> "gestures"
        else -> "unknown"
    }

    // No SDK API tells the navigation type; launchers read the same framework resource.
    @SuppressLint("DiscouragedApi")
    private fun navigationMode(ctx: Context): Int? = try {
        val id = ctx.resources.getIdentifier("config_navBarInteractionMode", "integer", "android")
        if (id == 0) null else ctx.resources.getInteger(id)
    } catch (_: Exception) {
        null
    }

    /** The screen's pixel size and dpi, with the stable dpi used for the display-size percentage. */
    data class ScreenSize(val width: Int, val height: Int, val dpi: Int, val stableDpi: Int)

    /** "screen 1440x3120 @560 dpi (display size 100 %), text 1.00x, cutout yes, 60/120 Hz, bottom inset 63 px". */
    fun screenText(
        size: ScreenSize, fontScale: Float, cutout: Boolean?, refreshRates: List<Float>, bottomInset: Int?
    ): String {
        val sizeText = if (size.stableDpi > 0) {
            "${(size.dpi * PERCENT / size.stableDpi).roundToInt()} %"
        } else {
            "unknown"
        }
        val hz = refreshRates.map { it.roundToInt() }.distinct().sorted().joinToString("/").ifEmpty { "?" }
        return "screen ${size.width}x${size.height} @${size.dpi} dpi (display size $sizeText), " +
            "text ${String.format(Locale.ROOT, "%.2f", fontScale)}x, " +
            "cutout ${when (cutout) { true -> "yes"; false -> "no"; null -> "unknown" }}, $hz Hz, " +
            "bottom inset ${bottomInset?.let { "$it px" } ?: "unknown"}"
    }

    private fun screen(ctx: Context): String = try {
        val wm = ctx.getSystemService(WindowManager::class.java)
        val m = ctx.resources.displayMetrics
        var w = m.widthPixels
        var h = m.heightPixels
        var cutout: Boolean? = null
        var bottom: Int? = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = wm.maximumWindowMetrics
            w = metrics.bounds.width()
            h = metrics.bounds.height()
            cutout = metrics.windowInsets.displayCutout != null
            bottom = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
        }
        val rates = try {
            ctx.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
                ?.supportedModes?.map { it.refreshRate }.orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        screenText(
            ScreenSize(w, h, m.densityDpi, DisplayMetrics.DENSITY_DEVICE_STABLE),
            ctx.resources.configuration.fontScale,
            cutout,
            rates,
            bottom
        )
    } catch (expected: Exception) {
        "screen unknown (${expected.javaClass.simpleName})"
    }
}
