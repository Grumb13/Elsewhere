package dev.grumb13.hinter

import androidx.core.content.edit

/** Main screens only. Never invalidate the service's overlay look when choosing an app theme. */
internal var Prefs.appThemeId: String
    get() = normalizeAppThemeId(store.getString("appThemeId", null))
    set(value) { store.edit { putString("appThemeId", value) } }

internal fun Prefs.appAccent(id: String): Int? {
    val key = appThemeAccentKey(id)
    return if (store.contains(key)) store.getInt(key, 0) else null
}

internal fun Prefs.setAppAccent(id: String, color: Int?) {
    store.edit {
        val key = appThemeAccentKey(id)
        if (color == null) remove(key) else putInt(key, color)
    }
}
