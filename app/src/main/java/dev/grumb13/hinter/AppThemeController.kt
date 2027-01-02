package dev.grumb13.hinter

import android.content.Context
import android.content.ContextWrapper
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.CheckedTextView
import android.widget.RadioButton
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import androidx.core.widget.TextViewCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dev.grumb13.hinter.bubble.LookAndroid
import dev.grumb13.hinter.bubble.LookTheme

private fun Context.baseColors(id: String): AppThemeSpec {
    val phone = applicationContext
    val dynamic = if (id == LookTheme.YOU.key) LookAndroid.systemColors(phone) else null
    return resolveAppTheme(id, LookAndroid.isNight(phone), dynamic)
}

internal fun defaultAppAccent(context: Context, id: String): Int = context.baseColors(id).primary

internal val Context.appColors: AppThemeSpec
    get() {
        var owner: Context = this
        while (owner is ContextWrapper) {
            if (owner is ThemedActivity) return owner.colors
            owner = owner.baseContext
        }
        return baseColors(APP_THEME_SYSTEM)
    }

private fun AppThemeSpec.overlayStyle(): Int? = when (LookTheme.entries.firstOrNull { it.key == id }) {
    null -> null // Follow system and Dark use the original Material styles.
    LookTheme.LIGHT -> R.style.AppPalette_Light
    LookTheme.GRAPHITE -> R.style.AppPalette_Graphite
    LookTheme.AMOLED -> R.style.AppPalette_Amoled
    LookTheme.YOU -> com.google.android.material.R.style.ThemeOverlay_Material3_DynamicColors_DayNight
    LookTheme.BERRY -> R.style.AppPalette_Berry
    LookTheme.SAGE -> R.style.AppPalette_Sage
    LookTheme.CURRANT -> R.style.AppPalette_Currant
    LookTheme.DAWN -> R.style.AppPalette_Dawn
    LookTheme.IVORY -> R.style.AppPalette_Ivory
    LookTheme.BISCUIT -> R.style.AppPalette_Biscuit
    LookTheme.WHEAT -> R.style.AppPalette_Wheat
    LookTheme.ROSE -> R.style.AppPalette_Rose
    LookTheme.AQUA -> R.style.AppPalette_Aqua
}

/** XML and dialogs read the theme's own primary, which does not know the user's accent. */
private val AppThemeSpec.replacesPrimary: Boolean get() = accentOverridden || id == LookTheme.YOU.key

private val DISABLED = intArrayOf(-android.R.attr.state_enabled)

/** Replace the enabled colour only; Material's disabled colour stays. */
private fun ColorStateList.enabled(color: Int) = ColorStateList(
    arrayOf(DISABLED, intArrayOf()), intArrayOf(getColorForState(DISABLED, defaultColor), color)
)

/** A text button in the app's accent, its icon included. */
internal fun MaterialButton.applyPrimaryText(colors: AppThemeSpec) {
    if (!colors.replacesPrimary) return
    setTextColor(textColors.enabled(colors.primary))
    iconTint = iconTint?.enabled(colors.primary)
}

private fun AppThemeSpec.radioTint() = ColorStateList(
    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(primary, muted)
)

internal fun RadioButton.applyPrimary(colors: AppThemeSpec) {
    if (colors.replacesPrimary) buttonTintList = colors.radioTint()
}

/** Shows the dialog with its buttons and choice marks in the app's accent. */
internal fun MaterialAlertDialogBuilder.showThemed(): AlertDialog = show().also { dialog ->
    val colors = context.appColors
    intArrayOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL).forEach {
        (dialog.getButton(it) as? MaterialButton)?.applyPrimaryText(colors)
    }
    if (!colors.replacesPrimary) return@also
    // The list makes its rows at the first layout, after show() has returned.
    dialog.listView?.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
        override fun onChildViewAdded(parent: View?, child: View?) {
            (child as? CheckedTextView)?.let { TextViewCompat.setCompoundDrawableTintList(it, colors.radioTint()) }
        }

        override fun onChildViewRemoved(parent: View?, child: View?) = Unit
    })
}

/** A filled button in the app's accent. */
internal fun MaterialButton.applyPrimary(colors: AppThemeSpec) {
    if (!colors.replacesPrimary) return
    backgroundTintList = backgroundTintList?.enabled(colors.primary)
    setTextColor(textColors.enabled(colors.onPrimary))
}

/** Only the two app windows participate. Services and the curtain keep the phone configuration. */
abstract class ThemedActivity : AppCompatActivity() {
    internal lateinit var colors: AppThemeSpec
        private set

    override fun attachBaseContext(newBase: Context) {
        val prefs = Prefs(newBase)
        val original = newBase.baseColors(prefs.appThemeId)
        colors = original.withAccent(prefs.appAccent(original.id))
        delegate.localNightMode = when {
            appThemeFollowsSystem(original.id) -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            original.isNight -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_NO
        }
        super.attachBaseContext(newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        colors.overlayStyle()?.let { theme.applyStyle(it, true) }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.setBackgroundDrawable(colors.background.toDrawable())
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !colors.isNight
            isAppearanceLightNavigationBars = !colors.isNight
        }
    }
}
