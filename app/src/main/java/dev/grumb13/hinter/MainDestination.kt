package dev.grumb13.hinter

/** The stable destinations hosted by the main activity's bottom navigation. */
internal enum class MainDestination(val menuId: Int, val fragmentTag: String) {
    STATUS(R.id.nav_status, "tab_status"),
    APPEARANCE(R.id.nav_appearance, "tab_appearance"),
    PERFORMANCE(R.id.nav_performance, "tab_performance"),
    BEHAVIOR(R.id.nav_behavior, "tab_behavior"),
    SETTINGS(R.id.nav_settings, "tab_settings");

    companion object {
        fun fromMenuId(menuId: Int): MainDestination? = entries.firstOrNull { it.menuId == menuId }

        fun restore(savedMenuId: Int?, requestedMenuId: Int = 0): MainDestination =
            fromMenuId(requestedMenuId) ?: savedMenuId?.let(::fromMenuId) ?: STATUS
    }
}
