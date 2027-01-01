package dev.grumb13.hinter

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.ViewGroup
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle
import dev.grumb13.hinter.lib.CrashLog
import dev.grumb13.hinter.services.BubbleSwitch

private const val FINISH_DELAY_MS = 800L

/** One window: the menu reflects the page committed by the activity. */
class MainActivity : AppCompatActivity() {
    private val main = Handler(Looper.getMainLooper())
    private var autostartFinish: Runnable? = null
    private lateinit var navigation: DockBar
    private var glow: Glow? = null
    private var selectedDestination = MainDestination.STATUS

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        navigation = findViewById(R.id.bottomNavigation)
        showGlow()
        // TabInsets handles page clearance. Material must not add the system bar twice.
        ViewCompat.setOnApplyWindowInsetsListener(navigation) { _, insets -> insets }
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(bars.left, bars.top, bars.right, 0)
            navigation.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                // The home gesture starts a little above the bar itself.
                bottomMargin = maxOf(
                    bars.bottom + resources.getDimensionPixelSize(R.dimen.glass_navigation_bottom_gap),
                    insets.getInsets(WindowInsetsCompat.Type.systemGestures()).bottom
                )
            }
            insets
        }

        navigation.setOnItemSelectedListener { item ->
            val page = MainDestination.fromMenuId(item.itemId) ?: return@setOnItemSelectedListener false
            selectedDestination = page
            val manager = supportFragmentManager
            if (manager.isStateSaved) return@setOnItemSelectedListener false // Retry on resume.
            if (manager.primaryNavigationFragment?.tag != page.fragmentTag) showPage(page)
            navigation.invalidate() // Its light follows the mark.
            true
        }
        selectDestination(MainDestination.restore(
            savedInstanceState?.getInt(STATE_SELECTED_DESTINATION), consumeDestination()
        ))
    }

    /** Puts the chosen theme's shine behind the pages and on the menu. */
    fun showGlow() {
        val now = Glow.of(this, Prefs(applicationContext).look)
        if (now == glow) return
        glow = now
        window.setBackgroundDrawable(now.page())
        navigation.shine(now)
    }

    private fun consumeDestination(): Int {
        val launch = intent ?: return 0
        val id = launch.getIntExtra(EXTRA_DESTINATION, 0)
        launch.removeExtra(EXTRA_DESTINATION)
        return id
    }

    override fun onResume() {
        super.onResume()
        showGlow()
        val launch = intent
        if (launch != null && launch.hasExtra(EXTRA_AUTOSTART)) {
            // Clear the flag, or it is still set on the next onResume (e.g. after a
            // rotation) and the app finishes itself again.
            intent = Intent(launch).apply { removeExtra(EXTRA_AUTOSTART) }
            // Only the tile, through the non-exported alias, may autostart. MainActivity
            // itself is exported (launcher), so any app could send it this extra.
            if (launch.component?.className != AUTOSTART_ALIAS) return
            if (BubbleSwitch.isReady() && Prefs(applicationContext).bubbleEnabled) {
                try {
                    BubbleSwitch.start(this)
                } catch (_: Exception) {
                }
            }
            autostartFinish?.let { main.removeCallbacks(it) }
            val finish = Runnable { finishAffinity() }
            autostartFinish = finish
            main.postDelayed(finish, FINISH_DELAY_MS)
        }
    }

    override fun onPause() {
        autostartFinish?.let { main.removeCallbacks(it) }
        autostartFinish = null
        super.onPause()
    }

    override fun onResumeFragments() {
        super.onResumeFragments()
        if (supportFragmentManager.primaryNavigationFragment?.tag != selectedDestination.fragmentTag ||
            navigation.selectedItemId != selectedDestination.menuId
        ) selectDestination(selectedDestination)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        this.intent = intent
        MainDestination.fromMenuId(consumeDestination())?.let(::selectDestination)
    }

    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        val destination = MainDestination.entries.getOrNull(keyCode - KeyEvent.KEYCODE_1)
            ?: return super.onKeyShortcut(keyCode, event)
        selectDestination(destination)
        return true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(STATE_SELECTED_DESTINATION, selectedDestination.menuId)
        super.onSaveInstanceState(outState)
    }

    /** Programmatic selection takes the same Material callback as a tap. */
    private fun selectDestination(destination: MainDestination) {
        navigation.selectedItemId = destination.menuId
    }

    private fun showPage(destination: MainDestination) {
        val manager = supportFragmentManager
        val existing = manager.findFragmentByTag(destination.fragmentTag)
        val fragment = existing
            ?: when (destination) {
                MainDestination.STATUS -> StatusFragment()
                MainDestination.APPEARANCE -> AppearanceFragment()
                MainDestination.PERFORMANCE -> PerformanceFragment()
                MainDestination.BEHAVIOR -> BehaviorFragment()
                MainDestination.SETTINGS -> SettingsFragment()
            }
        val transaction = manager.beginTransaction()
        manager.fragments.forEach { current ->
            if (current.id == R.id.fragmentContainer && current !== fragment && !current.isHidden) {
                transaction.hide(current)
                // A hidden tab must not keep running its onResume work (StatusFragment
                // polls the host); STARTED is the lifecycle a hidden fragment should hold.
                transaction.setMaxLifecycle(current, Lifecycle.State.STARTED)
            }
        }
        if (fragment.isAdded) transaction.show(fragment)
        else transaction.add(R.id.fragmentContainer, fragment, destination.fragmentTag)
        transaction.setPrimaryNavigationFragment(fragment)
        transaction.setMaxLifecycle(fragment, Lifecycle.State.RESUMED)
        // Every page refreshes in its own onResume (RESUMED is set above).
        transaction.commitNow()
    }

    companion object {
        private const val STATE_SELECTED_DESTINATION = "selected_destination"
        /** The manifest's non-exported activity-alias the tile autostarts through. */
        const val AUTOSTART_ALIAS = "dev.grumb13.hinter.AutostartAlias"
        const val EXTRA_AUTOSTART = "dev.grumb13.hinter.extra.autostart"
        const val EXTRA_DESTINATION = "dev.grumb13.hinter.extra.destination"
    }
}
