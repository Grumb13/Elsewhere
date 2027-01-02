package dev.grumb13.hinter.bubble

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PointF
import android.graphics.Rect
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isNotEmpty
import androidx.core.view.isVisible
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.google.android.material.card.MaterialCardView
import dev.grumb13.hinter.R
import dev.grumb13.hinter.model.AppItem
import kotlin.math.hypot

private const val ROW_GAP_DP = 4
private const val PANEL_SIDE_MARGIN_DP = 10
private const val DOCK_BAR_HEIGHT_DP = 60
private const val DOCK_PILL_GAP_DP = 10
private const val DOCK_COL_WIDTH_DP = 48
private const val DOCK_CLOSE_COL_WIDTH_DP = 50
private const val DOCK_BAR_PAD_DP = 10
private const val SIDEBAR_WIDTH_DP = 60
private const val SIDEBAR_FLARE_DP = 18f
private const val PLUS_ICON_SIZE_DP = 34
private const val PLUS_TOUCH_SIZE_DP = 48
private const val GEAR_VISUAL_SIZE_DP = 40
private const val GEAR_TOUCH_SIZE_DP = 48
private const val GEAR_GAP_DP = 8
private const val PANEL_GAP_DP = 8
private const val SNAP_MAGNET_RADIUS_DP = 88f
private const val CARD_CORNER_RADIUS_DP = 28f
private const val CARD_ELEVATION_DP = 10f
private const val EDGE_TAB_CORNER_RADIUS_DP = 24f
private const val ROW_VERTICAL_PAD_DP = 8
private const val GEAR_ICON_PADDING_DP = 10
private const val BRIDGE_ELEVATION_OFFSET_DP = 0.5f
private const val CARD_SPOT_SHADOW_COLOR = 0x66000000
private const val CARD_AMBIENT_SHADOW_COLOR = 0x33000000
private const val DOCK_ELEVATION_DP = 8f
private const val DOCK_FADE_EDGE_DP = 18
private const val APP_MENU_SHIELD_ELEVATION_DP = 30f
private const val APP_MENU_ELEVATION_DP = 31f
private const val INSET_TOP_DEFAULT_DP = 32
private const val INSET_BOTTOM_DEFAULT_DP = 24
private const val DROP_HEIGHT_DP = 240
private const val DOCK_DIVIDER_HEIGHT_DP = 26
private const val DOCK_DIVIDER_MARGIN_DP = 4
private const val AWAKE_COL_WIDTH_DP = 50
private const val SCRIM_FADE_IN_MS = 220L
private const val BAR_FADE_IN_MS = 160L
private const val DOCK_CLOSE_FADE_MS = 80L
private const val SCRIM_CLOSE_FADE_MS = 260L
private const val COVER_CLOSE_FADE_MS = 200L
private const val BAR_MODE_SCRIM_FADE_MS = 180L
private const val BAR_MODE_COVER_FADE_MS = 160L
private const val HIDE_IN_BAR_MS = 200L
private const val HIDE_PANEL_MS = 140L
private const val RESTORE_DOCK_MS = 120L
private const val RESTORE_CARD_MS = 150L
private const val APP_MENU_MAX_SCALE = 1.04f
private const val APP_MENU_REVEAL_START = 0.75f
private const val APP_MENU_REVEAL_RATE = 4f
private const val APP_MENU_MARGIN_DP = 10
private const val APP_MENU_MIN_WIDTH_DP = 200
private const val APP_MENU_MIN_BAR_WIDTH_DP = 280
private const val APP_MENU_MAX_BAR_WIDTH_DP = 340
private const val APP_MENU_MIN_ANCHOR_WIDTH_DP = 288
private const val APP_MENU_MIN_HEIGHT_DP = 160
private const val APP_MENU_BAR_GAP_DP = 10
private const val MUTED_LABEL_ALPHA = 0xD8
private const val ALPHA_CHANNEL_SHIFT = 24
private const val TILE_BADGE_TINT_FRACTION = 0.24f
private const val PLUS_STROKE_WIDTH_DP = 1.5f
private const val PLUS_DASH_WIDTH_DP = 4f
private const val PLUS_DASH_GAP_DP = 3f
private const val AWAKE_DISABLED_ALPHA = 0.4f
private const val COVER_CONTENT_FADE_MS = 90L
private const val CLOSE_TO_BAR_DOCK_FADE_MS = 80L
private const val CLOSE_TO_BAR_SCRIM_FADE_MS = 220L
private const val CLOSE_TO_BAR_COVER_LIFT_MS = 150L
private const val BAR_REVEAL_MS = 150L
private const val CLOSE_TO_BAR_FRAME_FADE_MS = 140L
private const val CLOSE_TO_BAR_CARD_FADE_MS = 140L
private const val LEAVE_BAR_SCRIM_FADE_MS = 220L
private const val FLY_BAR_OVERSHOOT = 1.1f
private const val GEAR_COLLAPSED_SCALE = 0.3f
private const val FLY_GEAR_DELAY_MS = 120L
private const val FLY_GEAR_OVERSHOOT = 1.6f
private const val FLY_ROW_START_SHIFT_DP = 26f
private const val FLY_ROW_START_SCALE = 0.4f
private const val FLY_ROW_DELAY_MS = 40L
private const val FLY_ROW_STAGGER_MS = 45L
private const val FLY_ITEM_OVERSHOOT = 1.4f
private const val RETRACT_ROW_MS = 200L
private const val RETRACT_GEAR_MS = 140L
private const val ZOOM_BAR_FADE_MS = 120L
private const val ZOOM_CHROME_FADE_MS = 80L
private const val ZOOM_SCRIM_FADE_MS = 300L
private const val SETTLE_COVER_LIFT_MS = 300L
private const val SETTLE_SCRIM_FADE_MS = 300L
private const val SETTLE_BAR_FADE_MS = 200L
private const val UNCOVER_FADE_MS = 200L
private const val RESTORE_CHROME_FADE_MS = 150L
private const val NEAR_CORNER_FRACTION = 0.14f
private const val PILL_SHIFT_DP = 14f
private const val ICON_LAUNCH_MS = 130L
private const val ICON_ABSORB_MS = 155L
private const val ICON_LAUNCH_SCALE_X = 0.86f
private const val ICON_ABSORB_SCALE_X = 1.20f
private const val ICON_LAUNCH_SCALE_Y = 1.14f
private const val ICON_ABSORB_SCALE_Y = 0.88f
private const val ICON_PULSE_SHIFT_DP = 3f
private const val ICON_RETURN_MS = 210L
private const val ICON_RETURN_OVERSHOOT = 1.8f
private const val SETTLED_FRAME_FADE_MS = 100L
private const val SETTLED_DOCK_FADE_MS = 120L
private const val PLUS_SMALL_SCALE = 0.55f
private const val PLUS_EXIT_MS = 140L
private const val PLUS_REENTRY_SHIFT_DP = 10f
private const val PLUS_REENTRY_OVERSHOOT = 1.4f
private const val SHOWN_ALPHA_THRESHOLD = 0.99f
private const val BAR_HIDDEN_ALPHA = 0.01f
private const val DOCK_SLIDE_DP = 14f
private const val DOCK_SHOW_MS = 220L
private const val DOCK_HIDE_MS = 180L
private const val BLACK_FRAME_LIMIT = 10
private const val BLACK_FRAME_MAX_MS = 1200
private const val CLOSE_OUT_FRAME_FADE_MS = 100L
private const val SHOT_SCALE_FACTOR = 0.5f
private const val IRIS_TIP_OFFSET_DP = 6f
private const val IRIS_RADIUS_PAD_DP = 3f
private const val CONTENT_SWITCH_START_SCALE = 0.97f
private const val CONTENT_SWITCH_MS = 220L
private const val CONTENT_SWITCH_SCALE_SPAN = 0.03f
private const val FLASH_PEAK_ALPHA = 0.7f
private const val FLASH_FADE_MS = 260L
private const val DOCK_ACTION_CORNER_DP = 14f
private const val BADGE_ICON_SIZE_DP = 17
private const val DOCK_ICON_SIZE_DP = 21
private const val BADGE_CIRCLE_SIZE_DP = 28
private const val CORNER_BADGE_SIZE_DP = 13
private const val CORNER_BADGE_MARGIN_END_DP = 5
private const val DOCK_LABEL_SP = 10f
private const val DOCK_ICON_ZONE_WIDTH_DP = 40
private const val DOCK_ICON_ZONE_HEIGHT_DP = 30
private const val DOCK_LABEL_TOP_MARGIN_DP = 3
private const val SIDEBAR_TOP_PAD_DP = 4
private const val SIDEBAR_BOTTOM_PAD_DP = 8
private const val CARD_EDGE_MARGIN_DP = 8
private const val CARD_MAX_WIDTH_DP = 600
private const val PANEL_ROTATED_DEGREES = 90f
private const val DOCK_DIVIDER_SPACE_DP = 9
private const val DOCK_CLEAR_GAP_DP = 4
private const val DOCK_MIN_COL_WIDTH_DP = 48
private const val PLUS_GLYPH_SIZE_DP = 22
private const val DRAG_MIRROR_ELEVATION_DP = 12f
private const val DRAG_CHROME_FADE_MS = 120L
private const val DROP_ICON_FADE_MS = 150L
private const val DRAG_RESTORE_DOCK_MS = 120L
private const val DRAG_RESTORE_CARD_MS = 150L
private const val ROW_ITEM_ELEVATION_DP = 4f

/** Lifecycle of one newly created display's launch, as reported by BubbleController. */
internal enum class AppLaunchPhase { QUEUED, STARTED, PLACED, FINISHED }

/** Identity-scoped launch state: an old session/display can never advance a re-opened app. */
internal class AppLaunchGate(
    val key: String,
    val sessionId: Long,
    val displayId: Int
) {
    var phase: AppLaunchPhase = AppLaunchPhase.QUEUED
        private set

    val pending: Boolean
        get() = phase == AppLaunchPhase.QUEUED || phase == AppLaunchPhase.STARTED

    fun matches(key: String, sessionId: Long, displayId: Int): Boolean =
        this.key == key && this.sessionId == sessionId && this.displayId == displayId

    fun started(): Boolean {
        if (phase != AppLaunchPhase.QUEUED) return false
        phase = AppLaunchPhase.STARTED
        return true
    }

    fun placed(): Boolean {
        if (!pending) return false
        phase = AppLaunchPhase.PLACED
        return true
    }

    fun finish(): Boolean {
        if (!pending) return false
        phase = AppLaunchPhase.FINISHED
        return true
    }
}

/** The current launch gates, keyed by package; a newer launch for the same package replaces the old one. */
internal class AppPlacementTracker {
    private val launches = HashMap<String, AppLaunchGate>()

    fun queued(key: String, sessionId: Long, displayId: Int): AppLaunchGate =
        AppLaunchGate(key, sessionId, displayId).also { launches[key] = it }

    fun started(key: String, sessionId: Long, displayId: Int): Boolean {
        val gate = launches[key] ?: return false
        return gate.matches(key, sessionId, displayId) && gate.started()
    }

    fun placed(key: String, sessionId: Long, displayId: Int): Boolean {
        val gate = launches[key] ?: return false
        return gate.matches(key, sessionId, displayId) && gate.placed()
    }

    fun finished(key: String, sessionId: Long, displayId: Int): Boolean {
        val gate = launches[key] ?: return false
        return gate.matches(key, sessionId, displayId) && gate.finish()
    }

    fun isPending(key: String, sessionId: Long): Boolean =
        pendingDisplayId(key, sessionId) != null

    fun pendingDisplayId(key: String, sessionId: Long): Int? {
        val gate = launches[key] ?: return null
        return if (gate.sessionId == sessionId && gate.pending) gate.displayId else null
    }

    fun phase(key: String, sessionId: Long): AppLaunchPhase? {
        val gate = launches[key] ?: return null
        return if (gate.sessionId == sessionId) gate.phase else null
    }

    fun clear() = launches.clear()
}

/**
 * How long an app's first picture must stand before the panel opens. An app that is new on its
 * display may still redraw; one that has already stood there, in the same size, only comes back.
 */
internal class AppSettle(private val fullMs: Long, private val backMs: Long) {
    private data class Place(val sessionId: Long, val displayId: Int, val spec: DisplaySpec)
    private val stood = HashMap<String, Place>()

    fun waitMs(key: String, sessionId: Long?, displayId: Int?, spec: DisplaySpec?, blackFrames: Int): Long {
        val place = place(sessionId, displayId, spec) ?: return fullMs
        // Black frames: the app is waking up, not just coming back.
        return if (blackFrames == 0 && stood[key] == place) backMs else fullMs
    }

    /** [key] was shown with a real picture; anything unknown about it means the full wait next time. */
    fun shown(key: String, sessionId: Long?, displayId: Int?, spec: DisplaySpec?) {
        val place = place(sessionId, displayId, spec)
        if (place != null) stood[key] = place else stood -= key
    }

    private fun place(sessionId: Long?, displayId: Int?, spec: DisplaySpec?): Place? =
        if (sessionId == null || displayId == null || spec == null) null else Place(sessionId, displayId, spec)
}

internal enum class AppWaitDeadlineAction { SHOW_NOW, DEFER, SHOW_AT_HARD_LIMIT }

/**
 * Keeps the add cover/panel reveal waiting while the app's launch is still
 * queued or running (for example behind an anti-sleep rehome wait on the shared
 * io executor), but never indefinitely: after [EXTRA_LAUNCH_WAIT_MS] beyond the
 * normal timeout the fallback shows anyway.
 */
internal object AppWaitDeadline {
    const val EXTRA_LAUNCH_WAIT_MS = 3000L

    fun hardDeadline(startMs: Long, softMaxMs: Long): Long = startMs + softMaxMs + EXTRA_LAUNCH_WAIT_MS

    fun decide(
        nowMs: Long,
        startMs: Long,
        softMaxMs: Long,
        placed: Boolean,
        launchPending: Boolean
    ): AppWaitDeadlineAction {
        if (placed || !launchPending) return AppWaitDeadlineAction.SHOW_NOW
        return if (nowMs < hardDeadline(startMs, softMaxMs)) AppWaitDeadlineAction.DEFER
        else AppWaitDeadlineAction.SHOW_AT_HARD_LIMIT
    }
}

/**
 * The expanded bubble. Lab 8 (sidebar, notes §37): the apps stand in a black
 * bar in the screen edge ("+" first), each in a ring that shows how it runs,
 * with a settings button under the bar. The rounded panel showing the
 * selected app live opens beside the bar with a caret pointing at it, and
 * has a Manage bar. Without an app shown (bar mode) only the bar is there.
 * Full screen, focusable while shown so the Back key reaches the app inside.
 */
@SuppressLint("ClickableViewAccessibility", "ViewConstructor")
class ExpandedWindow(
    private val ctx: Context,
    private val wm: WindowManager,
    private val listener: Listener
) {
    interface Listener : AppPanelView.Listener {
        fun onOutsideTap()
        fun onRowTap(key: String)
        fun onPlusTap()
        fun onRowDropped(key: String)

        /** An app was put at place [index] among the apps in the row; false = nothing changed. */
        fun onRowMoved(key: String, index: Int): Boolean
        fun onBackKey(action: Int)

        // The bar under the panel: one button per action, side by side.
        /** Full screen in front (opens the app on the main screen). */
        fun onFullScreenTap()

        /** Full screen in the background (in the app list, like the drag to the bottom). */
        fun onBackgroundTap()
        /** 1.6.7: the dock's App button - the shown app's own menu (it replaced the Size button). */
        fun onAppMenuTap()

        /** 1.6.7: a long press on an app in the sidebar - its own menu, without the panel size. */
        fun onRowLongPress(key: String)

        /** 1.6.7: a choice in an app's menu; [value] null = follow Settings. */
        fun onAppMenuPick(pkg: String, kind: FpsPolicy.Kind, value: Int?)

        fun onAppMenuPanelSize(pkg: String, size: PanelSize)
        fun onAppMenuReset(pkg: String)

        /** The app's own resolution from its menu (applies when it is added next). */
        fun onAppMenuScale(pkg: String, value: Int?)

        /** 1.7.0: an on/off choice in an app's menu; [value] null = follow Settings. */
        fun onAppMenuToggle(pkg: String, toggle: AppToggle, value: Boolean?)

        /** 1.7.0: Orientation in an app's menu (true = landscape). */
        fun onAppMenuOrientation(pkg: String, landscape: Boolean)
        /** Sets the "+" app picker's panel size (S / M / L) from the picker dropdown menu. */
        fun onPickerSizeSelected(size: PanelSize)
        fun onScreenshotTap()
        fun onCloseTap()

        /** Lab 8d: restart the shown app (only offered while it seems stuck). */
        fun onRestartTap()
        fun onPick(item: AppItem)

        /** Lab 8: the settings button under the bar. */
        fun onSettingsTap()

        /** Lab 8: the anti-sleep switch in the Manage bar. */
        fun onAwakeTap()

        /** Lab 8: a touch went down anywhere in the window (keeps the bar from hiding). */
        fun onInteraction()


    }

    val panel = AppPanelView(ctx).also { it.listener = listener }
    val picker = AppPickerView(ctx).also { p ->
        p.onPick = { listener.onPick(it) }
        p.onSizeSelected = { listener.onPickerSizeSelected(it) }
    }

    /** Row and card sit on the same side the collapsed bubble rested on. */
    var alignRight = true

    val isShowing: Boolean get() = OverlayWindows.isAdded(root)
    var lastError: String? = null
        private set

    // True from hide() until the window is removed.
    private var hiding = false

    // 1.7.0: the 60 Hz cap / steady performance the window really carries ([setPanelPower]).
    private var powerHz = 0f
    private var powerSteady = false
    // The running hide()'s finish (removal + its onLand/onRemoved), for finishHide().
    private var pendingFinish: (() -> Unit)? = null
    private var hideTimeout: Runnable? = null
    val isHiding: Boolean get() = hiding

    // Lab: true while the card zooms to or from full screen, and after a zoom
    // to full screen until the window is removed. Touches are swallowed then.
    private var zooming = false

    // Lab: the card's running transition (one at a time) and the wait for its
    // layout before one starts.
    private var morphSpring: SpringAnimation? = null
    private var morphCalm: ValueAnimator? = null
    private var morphDoneRunnable: Runnable? = null
    private var closeToBarTimeout: Runnable? = null
    private val dragSprings = ArrayList<SpringAnimation>()
    private var dragMirror: ImageView? = null
    private var dragMirrorBitmap: Bitmap? = null
    private var dragHiddenView: View? = null
    private var layoutWait: ViewTreeObserver.OnPreDrawListener? = null

    // Lab, adding the app that was in front: where the card starts (the whole
    // screen) and whether it has started settling into its place.
    private var fullFrom: CardTransform? = null
    private var settledFull = false

    // Lab 2: the transition inside the open panel (switch slide, close, fade in
    // of the next app); one at a time. True while a closed app's card fades
    // out (touches are swallowed then).
    private var current: ContentTransition? = null
    private var closingOut = false

    // Lab 2: the wait for the next app's first frame before a transition moves.
    private var frameWait: Runnable? = null
    /** The first-frame wrapper [afterFirstFrame] installed, so it can be taken back. */
    private var frameWaitWrapper: (() -> Unit)? = null

    // Lab 3: the app last placed on its display (launched or moved there) and
    // the transition waiting for it to draw. Before that the display shows
    // its own launcher and wallpaper (the user's home screen background).
    private var placedKey: String? = null
    private var appWait: AppWait? = null
    /** Identity of the session currently selected; stale launch callbacks fail closed. */
    private var selectedSessionId: Long? = null
    private val appLaunches = AppPlacementTracker()
    private val appSettle = AppSettle(APP_SETTLE_MS, APP_BACK_SETTLE_MS)

    /** Lab 3: diagnosis lines for the log (set by the controller). */
    var trace: ((String) -> Unit)? = null

    /**
     * Lab 7b: [key] was placed on its display but no frame at all reached the
     * panel before the wait ran out (the black panel of 12/12 08:01). The
     * controller then reads why (display state, sleep tokens, power group).
     */
    var drewNothing: ((String) -> Unit)? = null
    var drewOnlyBlack: ((String) -> Unit)? = null

    // N1: the speech-bubble pointer slides to the selected app instead of jumping.
    private var tipAnim: ObjectAnimator? = null
    private var tipTargetY = Float.NaN
    private var animateCaretNext = false
    private var showPost: Runnable? = null

    // Row and bar are kept compact so the panel itself gets as much room as
    // possible (the panel is limited by the screen's height).
    private val rowGap = ctx.dp(ROW_GAP_DP)
    private val side = ctx.dp(PANEL_SIDE_MARGIN_DP)
    // Concept B — Labeled Action Dock: sleek 60 dp capsule with uniform icon + 1-word label columns.
    private val barH = ctx.dp(DOCK_BAR_HEIGHT_DP)
    private val pillGap = ctx.dp(DOCK_PILL_GAP_DP)
    private val dockColW = ctx.dp(DOCK_COL_WIDTH_DP)
    private val dockCloseColW = ctx.dp(DOCK_CLOSE_COL_WIDTH_DP)
    /** The bottom bar's standard side padding (each side); see [DockFit]. */
    private val dockBarPad = ctx.dp(DOCK_BAR_PAD_DP)
    private val dockDividers = ArrayList<View>()
    // Lab 8: the sidebar.
    private val sideBarW = ctx.dp(SIDEBAR_WIDTH_DP)
    private val sideFlare = ctx.dpF(SIDEBAR_FLARE_DP)
    private val plusSize = ctx.dp(PLUS_ICON_SIZE_DP)
    private val plusTouchSize = ctx.dp(PLUS_TOUCH_SIZE_DP)
    private val gearVisualSize = ctx.dp(GEAR_VISUAL_SIZE_DP)
    private val gearSize = ctx.dp(GEAR_TOUCH_SIZE_DP)
    private val gearGap = ctx.dp(GEAR_GAP_DP)
    // N1: 8 dp gap between sidebar and panel, bridged by BubbleFrameView's pointer.
    private val panelGap = ctx.dp(PANEL_GAP_DP)
    private val magnetRadius = ctx.dpF(SNAP_MAGNET_RADIUS_DP)
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private var cardRadius = ctx.dpF(CARD_CORNER_RADIUS_DP)
    private val cardElevation = ctx.dpF(CARD_ELEVATION_DP)

    // Lab 9: the look (LookSettings/Palette), applied with applyLook.
    private var look = LookSettings()
    private var palette = Palette.graphite(true)
    private var activePanelSize: PanelSize = look.panelSize

    /** One labeled action column of the bottom dock, re-coloured by [applyLook]. */
    private class DockAction(
        val container: LinearLayout,
        val icon: ImageView,
        val label: TextView,
        val badgeBg: GradientDrawable?,
        val ripple: RippleDrawable,
        val kind: Int
    )

    private val dockActions = ArrayList<DockAction>()

    /** API 33+: the window's Back callback (see [root]); null below that. */
    private var backInvokedCallback: OnBackInvokedCallback? = null

    private val root = object : FrameLayout(ctx) {
        // API 29-32 delivers Back as a key event. From API 33 on - and by default once
        // targetSdk is 33+ - a window that registers an OnBackInvokedCallback never sees
        // KEYCODE_BACK: the system routes Back into the callback instead. Both paths are
        // kept and cannot both fire for one press.
        override fun dispatchKeyEvent(event: KeyEvent): Boolean =
            if (event.keyCode == KeyEvent.KEYCODE_BACK) handleBackKey(event)
            else super.dispatchKeyEvent(event)

        private fun handleBackKey(event: KeyEvent): Boolean {
            // 1.6.7: Back closes an open app menu first.
            if (isAppMenuOpen) {
                if (event.action == KeyEvent.ACTION_UP) hideAppMenu()
                return true
            }
            listener.onBackKey(event.action)
            return true
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backInvokedCallback == null) {
                val cb = OnBackInvokedCallback {
                    if (!hideAppMenu()) {
                        listener.onBackKey(KeyEvent.ACTION_DOWN)
                        listener.onBackKey(KeyEvent.ACTION_UP)
                    }
                }
                findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    cb
                )
                backInvokedCallback = cb
            }
        }

        override fun onDetachedFromWindow() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                backInvokedCallback?.let {
                    findOnBackInvokedDispatcher()?.unregisterOnBackInvokedCallback(it)
                }
                backInvokedCallback = null
            }
            super.onDetachedFromWindow()
        }

        // While the window fades out it no longer takes touches: a row tap
        // there showed an app that the end of the fade then removed again.
        // Lab: nor while the card zooms to or from full screen, or (lab 2)
        // while a closed app's card fades out.
        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) listener.onInteraction()
            return if (hiding || zooming || closingOut) true else super.dispatchTouchEvent(ev)
        }
    }.apply {
        clipChildren = false
        isFocusableInTouchMode = true
    }

    private val scrim = View(ctx).apply {
        setBackgroundColor(ContextCompat.getColor(ctx, R.color.scrim))
        setOnClickListener {
            LookAndroid.tick(this, look)
            listener.onOutsideTap()
        }
    }
    // Black over the main screen while an app is added (v1.4.7): Android swaps
    // what the main screen shows when a running app moves into the bubble, with
    // no transition, and the 70 % scrim let that show through. Not clickable,
    // so taps still reach the scrim. Lab6: it can carry a picture of the app
    // (its task snapshot) instead of plain black - the app then stays on the
    // screen the whole time it moves into the bubble (no dark blink).
    private val cover = ImageView(ctx).apply {
        setBackgroundColor(Color.BLACK)
        scaleType = ImageView.ScaleType.FIT_XY
        visibility = View.GONE
    }
    private var uncoverTimer: Runnable? = null
    private var coverFirstFrameTimer: Runnable? = null
    /** Lab6: the picture in [cover] (null = plain black). */
    private var coverPicture: Bitmap? = null
    // Lab 8: the bar in the screen edge; its black shape is the background.
    // On tight landscape / large-font screens the inner ScrollView caps height
    // so the settings button below always remains reachable.
    private val barShape = EdgeTabDrawable(
        ContextCompat.getColor(ctx, R.color.sidebar_bar), sideFlare, ctx.dpF(EDGE_TAB_CORNER_RADIUS_DP)
    )
    private val rowPad = sideFlare.toInt() + ctx.dp(ROW_VERTICAL_PAD_DP)
    private val rowList = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        clipChildren = false
        clipToPadding = false
    }
    private val rowScroll = ScrollView(ctx).apply {
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        clipChildren = true
        clipToPadding = true
        setOnScrollChangeListener { _, _, _, _, _ -> placeCaret() }
        addView(rowList, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ))
    }
    private val row = FrameLayout(ctx).apply {
        clipChildren = false
        clipToPadding = false
        background = barShape
        setPadding(0, rowPad, 0, rowPad)
        // A tap between the apps must not reach the scrim (close).
        isClickable = true
        addView(rowScroll, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ))
    }
    // Lab 8: the settings button, a black drop under the bar. Opens the app.
    private val gearBg = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(ContextCompat.getColor(ctx, R.color.sidebar_bar))
    }
    private val gearRipple = RippleDrawable(
        ColorStateList.valueOf(palette.ripple),
        InsetDrawable(gearBg, (gearSize - gearVisualSize) / 2),
        null
    )
    private val gear = ImageView(ctx).apply {
        setImageResource(R.drawable.ic_settings)
        setColorFilter(ContextCompat.getColor(ctx, R.color.sidebar_text))
        background = gearRipple
        val p = (gearSize - gearVisualSize) / 2 + ctx.dp(GEAR_ICON_PADDING_DP)
        setPadding(p, p, p, p)
        isClickable = true
        isFocusable = true
        contentDescription = ctx.getString(R.string.sidebar_settings)
        tooltipText = contentDescription
        setOnClickListener {
            LookAndroid.tick(this, look)
            listener.onSettingsTap()
        }
    }
    // N1: continuous speech-bubble outline + filled pointer above the card.
    private val bubbleFrame = BubbleFrameView(ctx).apply {
        elevation = cardElevation + ctx.dpF(1f)
        applyPalette(palette)
    }
    // Organic liquid neck connecting the sidebar bubble icon to the card during Liquid Drop open/close.
    // Sits above the sidebar (0 dp) and just below the card (10 dp) so ends tuck cleanly behind the card.
    private val liquidBridge = LiquidBridgeView(ctx).apply {
        elevation = cardElevation - ctx.dpF(BRIDGE_ELEVATION_OFFSET_DP)
        visibility = View.GONE
        applyPalette(palette)
    }
    private val card = MaterialCardView(ctx).apply {
        radius = cardRadius
        setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.surface))
        cardElevation = this@ExpandedWindow.cardElevation
        strokeWidth = 0
        // Lab 9: a softer, wider shadow.
        outlineSpotShadowColor = CARD_SPOT_SHADOW_COLOR
        outlineAmbientShadowColor = CARD_AMBIENT_SHADOW_COLOR
    }
    // Taps on the card must not fall through to the scrim (no ripple on the card itself).
    private val column = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        isClickable = true
    }
    private val content = FrameLayout(ctx)
    // Lab 9: the bottom bar floats as a pill under the card (mockup 13/12, the
    // live screen), in the look's dock colours with a thin border. Lab 8c's
    // strip was part of the card. Same buttons, same order.
    private val pillBg = GradientDrawable().apply { setColor(ContextCompat.getColor(ctx, R.color.dock_bar)) }
    private val manageItems = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val manageBar = HorizontalScrollView(ctx).apply {
        background = pillBg
        elevation = ctx.dpF(DOCK_ELEVATION_DP)
        setPadding(dockBarPad, 0, dockBarPad, 0)
        isHorizontalScrollBarEnabled = false
        isHorizontalFadingEdgeEnabled = true
        setFadingEdgeLength(ctx.dp(DOCK_FADE_EDGE_DP))
        overScrollMode = View.OVER_SCROLL_NEVER
        contentDescription = ctx.getString(R.string.bubble_manage_bar_desc)
        // A tap between the columns must not reach the scrim (close).
        isClickable = true
        addView(manageItems, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
    }
    private val fullScreenBtn = dockAction(
        DockTile(R.drawable.outline_open_in_full_24, R.string.dock_label_full,
            R.string.bubble_open_full_screen, TILE_TEXT)
    ) { listener.onFullScreenTap() }
    private val backgroundBtn = dockAction(
        DockTile(R.drawable.ic_to_background, R.string.dock_label_hide,
            R.string.bubble_full_screen_background, TILE_TEXT)
    ) { listener.onBackgroundTap() }
    // 1.6.7: the dot on the App button while the shown app has own choices in its menu.
    private val appBadgeDot = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(palette.capped)
        setStroke(ctx.dp(1), palette.of(ColorKey.TILE))
    }
    private val appBadge = View(ctx).apply {
        background = InsetDrawable(appBadgeDot, ctx.dp(2))
        visibility = View.GONE
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val appBtn = dockAction(
        DockTile(R.drawable.ic_picker_tune, R.string.dock_label_app, R.string.bubble_app_menu, TILE_TEXT),
        cornerBadge = appBadge
    ) { listener.onAppMenuTap() }
    // 1.6.7: an app's own menu (declared before init, which adds them to the window).
    private val appMenuShield = View(ctx).apply {
        visibility = View.GONE
        elevation = ctx.dpF(APP_MENU_SHIELD_ELEVATION_DP)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        // A tap outside closes the menu and goes no further (not to the game, not to the scrim).
        setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN) hideAppMenu()
            true
        }
    }
    private val appMenu = AppMenuView(ctx, object : AppMenuView.Listener {
        override fun onPick(pkg: String, kind: FpsPolicy.Kind, value: Int?) = listener.onAppMenuPick(pkg, kind, value)
        override fun onPanelSize(pkg: String, size: PanelSize) = listener.onAppMenuPanelSize(pkg, size)
        override fun onReset(pkg: String) = listener.onAppMenuReset(pkg)
        override fun onScale(pkg: String, value: Int?) = listener.onAppMenuScale(pkg, value)
        override fun onToggle(pkg: String, toggle: AppToggle, value: Boolean?) =
            listener.onAppMenuToggle(pkg, toggle, value)
        override fun onOrientation(pkg: String, landscape: Boolean) = listener.onAppMenuOrientation(pkg, landscape)
    }).apply {
        visibility = View.GONE
        elevation = ctx.dpF(APP_MENU_ELEVATION_DP)
    }
    private var appMenuState: AppMenuState? = null
    /** null = the menu sits above the dock; else the sidebar app it belongs to. */
    private var appMenuAnchor: String? = null
    /** 1.7.0: the spring that grows/shrinks the menu out of its button. */
    private var appMenuAnim: SpringAnimation? = null
    private var ownChoiceKeys: Set<String> = emptySet()
    private val awakeSwitch: AwakeSwitchView = AwakeSwitchView(ctx) {
        LookAndroid.tick(awakeSwitch, look)
        listener.onAwakeTap()
    }
    private val screenshotBtn = dockAction(
        DockTile(R.drawable.ic_screenshot, R.string.dock_label_shot, R.string.bubble_screenshot, TILE_TEXT)
    ) { listener.onScreenshotTap() }
    private val closeBtn = dockAction(
        DockTile(R.drawable.ic_close, R.string.dock_label_close, R.string.bubble_close_app, TILE_CLOSE)
    ) { listener.onCloseTap() }
    private val restartBtn = dockAction(
        DockTile(R.drawable.ic_restart, R.string.dock_label_restart, R.string.bubble_restart_app, TILE_STALLED)
    ) { listener.onRestartTap() }.apply { visibility = View.GONE }
    // A short white flash over the panel when a screenshot is taken.
    private val flash = View(ctx).apply { setBackgroundColor(Color.WHITE) }
    private val drop = DropTargetView(ctx)

    private val params = OverlayWindows.params(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        focusable = true
    ).apply {
        // Focusable only so Back reaches us; it must never touch the keyboard.
        // With STATE_ALWAYS_HIDDEN this window hid the keyboard of the app in
        // the panel itself whenever it took focus (tap outside to collapse) -
        // the suspected reason that app never got its keyboard back (v1.3.4
        // test; unconfirmed). ALT_FOCUSABLE_IM keeps this window out of
        // keyboard handling, like the upstream overlay windows (which were
        // not focusable at all). Nothing in this window takes text input.
        flags = flags or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
        softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
    }

    /** Key of the selected row item; [PLUS] for the picker. */
    private var selected: String? = null
    private var contentSpec: DisplaySpec? = null
    private val rowItems = LinkedHashMap<String, View>()

    private var hasWindowInsets = false
    private var insetLeft = 0
    private var insetTop = ctx.dp(INSET_TOP_DEFAULT_DP)
    private var insetRight = 0
    private var insetBottom = ctx.dp(INSET_BOTTOM_DEFAULT_DP)

    init {
        root.addView(
            scrim,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        root.addView(
            cover,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        root.addView(
            drop,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, ctx.dp(DROP_HEIGHT_DP), Gravity.BOTTOM)
        )
        // Concept B — Labeled Action Dock (1.6.7 order, Marco): [Restart*] [Full] [Hide] [Awake] [Shot] [App] | [Close]
        fun addDockColumn(view: View, widthPx: Int = dockColW) {
            manageItems.addView(view, LinearLayout.LayoutParams(widthPx, barH))
        }
        fun addDockDivider() {
            val div = View(ctx).apply {
                setBackgroundColor(palette.line)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            dockDividers += div
            manageItems.addView(div, LinearLayout.LayoutParams(ctx.dp(1), ctx.dp(DOCK_DIVIDER_HEIGHT_DP)).apply {
                marginStart = ctx.dp(DOCK_DIVIDER_MARGIN_DP)
                marginEnd = ctx.dp(DOCK_DIVIDER_MARGIN_DP)
            })
        }
        addDockColumn(restartBtn)
        addDockColumn(fullScreenBtn)
        addDockColumn(backgroundBtn)
        addDockColumn(awakeSwitch, ctx.dp(AWAKE_COL_WIDTH_DP))
        addDockColumn(screenshotBtn)
        addDockColumn(appBtn)
        addDockDivider()
        addDockColumn(closeBtn, dockCloseColW)
        column.addView(content, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        card.addView(
            column,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        // Sidebar stays behind the card's elevation during Liquid Drop open/close so
        // the droplet flows directly out of and into the bubble icon, never behind the bar.
        root.addView(row, FrameLayout.LayoutParams(sideBarW, FrameLayout.LayoutParams.WRAP_CONTENT))
        root.addView(gear, FrameLayout.LayoutParams(gearSize, gearSize))
        // N1: BubbleFrameView sits directly above the card (elevation = cardElevation + 1 dp).
        root.addView(card, FrameLayout.LayoutParams(0, 0))
        root.addView(bubbleFrame, FrameLayout.LayoutParams(0, 0))
        root.addView(
            liquidBridge,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        root.addView(manageBar, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, barH))
        // 1.6.7: an app's own menu, over everything; the shield behind it closes it on a tap outside.
        root.addView(
            appMenuShield,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        root.addView(
            appMenu,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT)
        )
        val caretRelayout = View.OnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            val moved = rectHorizontalMoved(l, r, ol, or) || rectVerticalMoved(t, b, ot, ob)
            if (isShowing && selected != null && moved) {
                placeCaret()
            }
        }
        row.addOnLayoutChangeListener(caretRelayout)
        rowList.addOnLayoutChangeListener(caretRelayout)
        bubbleFrame.addOnLayoutChangeListener(caretRelayout)
        root.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot) {
                layoutAll()
                if (isAppMenuOpen) root.post { placeAppMenu() }
            }
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            picker.setImeBottomInset(imeBottom)
            val changed = !hasWindowInsets ||
                bars.left != insetLeft || bars.top != insetTop ||
                bars.right != insetRight || bars.bottom != insetBottom
            hasWindowInsets = true
            insetLeft = bars.left
            insetTop = bars.top
            insetRight = bars.right
            insetBottom = bars.bottom
            if (changed && isShowing) layoutAll()
            insets
        }
    }

    // ---- window -------------------------------------------------------------

    /**
     * Shows the window. Lab: the card opens out of [from] (the collapsed
     * bubble, in screen pixels) on a spring while the scrim and the row fade
     * in; bar and caret follow when it is in place. Without [from] it opens
     * from just under its own size at its top corner.
     */
    fun show(from: Box? = null, barOnly: Boolean = false): Boolean {
        if (isShowing) return true
        return openWindow(from, barOnly)
    }

    private fun openWindow(from: Box?, barOnly: Boolean): Boolean {
        stopTransitions()
        root.animate().cancel()
        root.alpha = 1f
        // A row drag that ended on the full-screen target faded the card and the
        // caret out and the window closed before they faded back - without this
        // the next open shows an invisible panel (picker list "missing").
        listOf(card, bubbleFrame, scrim, row, gear, manageBar).forEach { it.animate().cancel() }
        drop.hideNow()
        picker.setImeBottomInset(0)
        setOwnTextInput(false)
        resetCard()
        showPost?.let { root.removeCallbacks(it) }
        showPost = null
        tipAnim?.cancel()
        tipAnim = null
        tipTargetY = Float.NaN
        animateCaretNext = false
        bubbleFrame.tipY = 0f
        manageBar.scrollTo(0, 0)
        // Hidden until it is laid out and the opening's first step is set.
        card.alpha = 0f
        scrim.alpha = 0f; row.alpha = 0f; gear.alpha = 0f; bubbleFrame.alpha = 0f; manageBar.alpha = 0f
        manageBar.translationY = 0f
        row.translationX = 0f
        gear.scaleX = 1f; gear.scaleY = 1f
        resetCover()
        // Lab 8: in bar mode the (invisible) card must not take taps meant for the scrim.
        inBar = barOnly
        card.visibility = if (barOnly) View.INVISIBLE else View.VISIBLE
        bubbleFrame.visibility = card.visibility
        // Lab 9: nor the floating bar, which is no longer part of the card.
        if (barOnly) manageBar.visibility = View.INVISIBLE
        setFocusable(true)
        lastError = OverlayWindows.add(wm, root, params)
        if (lastError != null) return false
        ViewCompat.requestApplyInsets(root)
        if (barOnly) {
            showBarOnly()
        } else {
            fade(scrim, 1f, SCRIM_FADE_IN_MS)
            fadeBar(1f, BAR_FADE_IN_MS, delay = 60)
            whenCardLaidOut { box -> openFrom(box, from?.let { toRoot(it) }) }
            postShowLayout()
        }
        return true
    }

    private fun showBarOnly() {
        // Lab 8: only the bar - it grows out of the edge and the apps fly in.
        val r = Runnable {
            showPost = null
            if (!isShowing || hiding) return@Runnable
            root.requestFocus()
            layoutAll()
            flyInBar()
        }
        showPost = r
        root.post(r)
    }

    private fun postShowLayout() {
        val r = Runnable {
            showPost = null
            if (!isShowing || hiding) return@Runnable
            root.requestFocus()
            layoutAll()
        }
        showPost = r
        root.post(r)
    }

    /**
     * Animates out and removes the window; [onRemoved] runs afterwards. Lab:
     * with [to] (the collapsed bubble, screen pixels) the card shrinks into it
     * and fades at the end, and [onLand] runs as it gets there (the bubble can
     * show again) - at the latest just before [onRemoved]. A second call while
     * it is already going does nothing (one removal, one [onRemoved]).
     */
    fun hide(to: Box? = null, onLand: () -> Unit = {}, onRemoved: () -> Unit = {}) {
        if (!isShowing) { onLand(); onRemoved(); return }
        if (hiding) return
        hiding = true
        hideAppMenu()
        settleGate = null
        showPost?.let { root.removeCallbacks(it) }
        showPost = null
        picker.dismissMenu()
        picker.hideKeyboard()
        setOwnTextInput(false)
        drop.hideNow()
        // Lab 2: a switch slide or a close in progress stops where it is.
        dropContentTransition()
        cancelAppWait()
        cancelLayoutWait()
        cancelCoverTimers()
        root.animate().cancel()
        // Lab6: a card still fading in must not fight the closing's own alpha.
        card.animate().cancel()
        bubbleFrame.animate().cancel()
        clearDragMirror()
        var landed = false
        fun land() {
            if (landed) return
            landed = true
            onLand()
        }
        // Removal must be guaranteed: an animation whose end action never fires
        // (WM busy, animator cancelled) would leave a dead full-screen overlay
        // stuck over everything. A timer takes it down if the animation fails.
        var removed = false
        fun finish() {
            if (removed) return
            removed = true
            pendingFinish = null
            hideTimeout?.let { root.removeCallbacks(it) }
            hideTimeout = null
            stopTransitions()
            hiding = false
            land()
            OverlayWindows.remove(wm, root)?.let { trace?.invoke("panel window not removed: $it") }
            panel.clear()
            setCoverPicture(null)
            onRemoved()
        }
        val box = laidOutCard()
        val target = to?.let { toRoot(it) }
        runHideAnimation(box, target, { land() }, { finish() })
        pendingFinish = { finish() }
        val timeout = Runnable { finish() }
        hideTimeout = timeout
        root.postDelayed(timeout, HIDE_MAX_MS)
    }

    private fun runHideAnimation(box: Box?, target: Box?, land: () -> Unit, finish: () -> Unit) {
        if (!inBar) {
            if (box != null && target != null && card.alpha > 0f) {
                hideIntoBubble(box, target, land, finish)
                return
            }
        }
        hideWithFade(finish)
    }

    private fun hideIntoBubble(box: Box, target: Box, land: () -> Unit, finish: () -> Unit) {
        val base = card.alpha
        bubbleFrame.setShowTip(false)
        fade(manageBar, 0f, DOCK_CLOSE_FADE_MS); retractBar()
        fade(scrim, 0f, SCRIM_CLOSE_FADE_MS); fade(cover, 0f, COVER_CLOSE_FADE_MS)
        runLiquid("close", LIQUID_CLOSE_MS, onFrame = { p ->
            val f = CardMorph.liquidClose(box, target, p, cardRadius)
            applyCard(f.transform)
            round(f.visualRadius)
            val a = base * f.shellAlpha
            card.alpha = a
            bubbleFrame.alpha = a
            content.alpha = f.contentAlpha
            liquidBridge.update(target, f.box, alignRight, f.bridgeStrength * base, f.visualRadius)
            if (p >= LAND_AT) land()
        }, onDone = {
            liquidBridge.clear()
            content.alpha = 1f
            finish()
        })
    }

    private fun hideWithFade(finish: () -> Unit) {
        if (inBar) {
            retractBar()
            fade(scrim, 0f, BAR_MODE_SCRIM_FADE_MS)
            fade(cover, 0f, BAR_MODE_COVER_FADE_MS)
        }
        root.animate().alpha(0f).setDuration(look.anim.durationMillis(if (inBar) HIDE_IN_BAR_MS else HIDE_PANEL_MS))
            .setStartDelay(look.anim.delayMillis(0L)).withEndAction { finish() }.start()
    }

    /**
     * Ends a [hide] in progress at once, as if its animation had just finished:
     * the window goes and that hide's onLand/onRemoved run now. Used when the user
     * opens the bar again while it is still closing (a re-swipe was ignored).
     */
    fun finishHide() {
        val f = pendingFinish ?: return
        root.animate().cancel()
        liquidBridge.clear()
        content.alpha = 1f
        f()
    }

    /**
     * Full screen / background (v1.4.7): the card and its picture go at once;
     * only the scrim and the row then fade with [hide]. A fading card showed a
     * frozen, smaller copy of the app over the real one arriving on the main
     * screen ("two pictures"). [show] brings the card back. Lab: only used
     * when the zoom to full screen cannot run.
     */
    fun dropCard() {
        card.animate().cancel(); bubbleFrame.animate().cancel(); manageBar.animate().cancel()
        card.alpha = 0f; bubbleFrame.alpha = 0f; manageBar.alpha = 0f
    }

    /**
     * 1.6.6: a row drag ended in the drop target and the panel stays open (Settings:
     * show the next app). The card, its frame and the bar under it, faded out for the
     * drag ([beginRowDrag]), come back. [barOnly]: a running transition owns the card.
     */
    fun restoreAfterRowDrop(barOnly: Boolean = false) {
        if (!isShowing || hiding || inBar) return
        manageBar.animate().alpha(1f).setDuration(look.anim.durationMillis(RESTORE_DOCK_MS)).start()
        if (barOnly) return
        card.animate().alpha(1f).setDuration(look.anim.durationMillis(RESTORE_CARD_MS)).start()
        bubbleFrame.animate().alpha(1f).setDuration(look.anim.durationMillis(RESTORE_CARD_MS)).start()
    }

    // ---- 1.6.7: an app's own menu --------------------------------------------


    val isAppMenuOpen: Boolean get() = appMenuState != null

    /** The app whose menu is open, or null. */
    val appMenuPkg: String? get() = if (isAppMenuOpen) appMenuState?.pkg else null

    /** True when the open menu has the panel size (the dock's menu). */
    val appMenuHasSize: Boolean get() = isAppMenuOpen && appMenuAnchor == null

    /** Opens [state]'s menu above the dock ([anchorKey] null) or beside that app in the sidebar. */
    fun showAppMenu(state: AppMenuState, anchorKey: String?) {
        if (!isShowing || hiding) return
        cancelAppMenuAnim()
        appMenu.closing = false
        appMenu.onResize = ::placeAppMenu
        appMenuState = state
        appMenuAnchor = anchorKey
        appMenu.bind(state, look, palette)
        appMenu.visibility = View.VISIBLE
        appMenuShield.visibility = View.VISIBLE
        placeAppMenu()
        if (animationsDisabled()) {
            applyAppMenuScale(1f)
        } else {
            // 1.7.0 (user, 19/12): grows out of the App button (or the sidebar row) on a
            // spring, from a low wide droplet up to the card - closes the same way.
            applyAppMenuScale(0f)
            val anim = SpringAnimation(FloatValueHolder(0f)).apply {
                setMinimumVisibleChange(MORPH_MIN_CHANGE)
                setSpring(SpringForce(1f)
                    .setStiffness(look.anim.scaleSpringStiffness(APP_MENU_OPEN_STIFFNESS))
                    .setDampingRatio(APP_MENU_OPEN_DAMPING))
                setStartValue(0f)
                addUpdateListener { _, v, _ -> applyAppMenuScale(v) }
                addEndListener { a, canceled, _, _ ->
                    if (!canceled) applyAppMenuScale(1f)
                    if (appMenuAnim === a) appMenuAnim = null
                }
                start()
            }
            appMenuAnim = anim
        }
    }

    /** Shows the menu's new state in place (after a choice). */
    fun updateAppMenu(state: AppMenuState) {
        if (appMenu.closing || !isAppMenuOpen || appMenuState?.pkg != state.pkg) return
        appMenuState = state
        appMenu.bind(state, look, palette)
        placeAppMenu()
    }

    /** Closes the app menu; true when one was open. */
    fun hideAppMenu(): Boolean {
        if (!isAppMenuOpen) return false
        if (animationsDisabled() || hiding || !isShowing) {
            cancelAppMenuAnim()
            finishAppMenuClose()
        } else if (!appMenu.closing) {
            startAppMenuClose()
        }
        return true
    }

    private fun startAppMenuClose() {
        cancelAppMenuAnim()
        appMenu.closing = true
        // Keep the shield up while it shrinks back into its button, so a tap during the
        // close cannot reach the game underneath.
        val from = appMenuProgress()
        val anim = SpringAnimation(FloatValueHolder(from)).apply {
            setMinimumVisibleChange(MORPH_MIN_CHANGE)
            setSpring(SpringForce(0f)
                .setStiffness(look.anim.scaleSpringStiffness(APP_MENU_CLOSE_STIFFNESS))
                .setDampingRatio(APP_MENU_CLOSE_DAMPING))
            setStartValue(from)
            addUpdateListener { _, v, _ -> applyAppMenuScale(v) }
            addEndListener { a, canceled, _, _ ->
                if (!canceled) finishAppMenuClose()
                if (appMenuAnim === a) appMenuAnim = null
            }
            start()
        }
        appMenuAnim = anim
    }

    private fun cancelAppMenuAnim() {
        appMenuAnim?.cancel()
        appMenuAnim = null
    }

    private fun finishAppMenuClose() {
        appMenuState = null
        appMenuAnchor = null
        appMenu.closing = false
        appMenu.fold()
        appMenu.visibility = View.GONE
        appMenuShield.visibility = View.GONE
        applyAppMenuScale(1f)
    }

    /** 0 = hidden/shrunk at the button, 1 = full size; the spring may pass 1 slightly. */
    private fun applyAppMenuScale(t: Float) {
        val v = t.coerceIn(0f, APP_MENU_MAX_SCALE)
        appMenu.alpha = (v * 2f).coerceAtMost(1f)
        // Text only appears once the surface has nearly reached its natural shape.
        appMenu.revealContent(((v - APP_MENU_REVEAL_START) * APP_MENU_REVEAL_RATE).coerceIn(0f, 1f))
        appMenu.scaleX = APP_MENU_SCALE_X + (1f - APP_MENU_SCALE_X) * v
        appMenu.scaleY = APP_MENU_SCALE_Y + (1f - APP_MENU_SCALE_Y) * v
    }

    private fun appMenuProgress(): Float =
        ((appMenu.scaleY - APP_MENU_SCALE_Y) / (1f - APP_MENU_SCALE_Y)).coerceIn(0f, 1f)

    /** The apps with own choices: a dot on their ring, and on the App button for the shown one. */
    fun setOwnChoices(keys: Set<String>) {
        ownChoiceKeys = keys
        rowItems.forEach { (k, v) -> (v as? SidebarAppView)?.ownChoices = k in keys }
        val shown = selected
        appBadge.visibility = if (shown != null && shown != PLUS && shown in keys) View.VISIBLE else View.GONE
    }

    private fun posInRoot(v: View): IntArray {
        val a = IntArray(2)
        val b = IntArray(2)
        v.getLocationInWindow(a)
        root.getLocationInWindow(b)
        return intArrayOf(a[0] - b[0], a[1] - b[1])
    }

    @SuppressLint("RtlHardcoded")
    private fun placeAppMenu() {
        val rootW = root.width
        val rootH = root.height
        if (rootW <= 0 || rootH <= 0 || !isAppMenuOpen) return
        val margin = ctx.dp(APP_MENU_MARGIN_DP)
        val anchor = appMenuAnchor?.let { rowItems[it] }
        val maxW = (rootW - 2 * margin).coerceAtLeast(ctx.dp(APP_MENU_MIN_WIDTH_DP))
        // 1.7.0 (U6): 2 margins (was 3) so the five value pills in a split row reach 48 dp
        // on a 360 dp phone (280 dp menu -> 256 dp content -> 48 dp each).
        val w = if (anchor == null) {
            manageBar.width.coerceIn(ctx.dp(APP_MENU_MIN_BAR_WIDTH_DP), ctx.dp(APP_MENU_MAX_BAR_WIDTH_DP))
                .coerceAtMost(maxW)
        } else {
            minOf(
                ctx.dp(APP_MENU_MIN_ANCHOR_WIDTH_DP),
                (rootW - sideBarW - 2 * margin).coerceAtLeast(ctx.dp(APP_MENU_MIN_WIDTH_DP))
            )
        }
        // 1.7.0: never taller than the screen between the bars; the rows scroll inside.
        val maxH = (rootH - insetTop - insetBottom - 2 * margin).coerceAtLeast(ctx.dp(APP_MENU_MIN_HEIGHT_DP))
        appMenu.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST)
        )
        val h = appMenu.measuredHeight
        var left: Int
        var top: Int
        var originX: Float
        var originY: Float
        if (anchor == null) {
            val bar = posInRoot(manageBar)
            left = bar[0] + (manageBar.width - w) / 2
            top = bar[1] - h - ctx.dp(APP_MENU_BAR_GAP_DP)
            // 1.7.0 (user, 19/12): the menu grows out of the App button, not the bar's centre.
            val b = posInRoot(appBtn)
            originX = if (appBtn.width > 0) b[0] + appBtn.width / 2f else bar[0] + manageBar.width / 2f
            originY = if (appBtn.height > 0) b[1] + appBtn.height / 2f else bar[1] + barH / 2f
        } else {
            val item = posInRoot(anchor)
            val rowPos = posInRoot(row)
            left = if (alignRight) rowPos[0] - w - margin else rowPos[0] + row.width + margin
            top = item[1] + anchor.height / 2 - h / 2
            originX = item[0] + anchor.width / 2f
            originY = item[1] + anchor.height / 2f
        }
        left = left.coerceIn(margin, (rootW - w - margin).coerceAtLeast(margin))
        top = top.coerceIn(insetTop + margin, (rootH - insetBottom - h - margin).coerceAtLeast(insetTop + margin))
        appMenu.pivotX = originX - left
        appMenu.pivotY = originY - top
        appMenu.layoutParams = FrameLayout.LayoutParams(w, h, Gravity.TOP or Gravity.LEFT).apply {
            leftMargin = left
            topMargin = top
        }
    }

    // ---- Lab 9: the look -------------------------------------------------------

    /**
     * Applies the look: colours, corners, ring size, panel size and darkness.
     * Live - an open window changes at once.
     */
    fun applyLook(s: LookSettings, p: Palette) {
        val iconsChanged = s.iconSize != look.iconSize || s.names != look.names
        look = s
        palette = p
        val sidebarFill = withAlpha(p.of(ColorKey.BAR), p.barFill ushr ALPHA_CHANNEL_SHIFT)
        barShape.setLook(sidebarFill, ctx.dpF(s.corners.barDp))
        row.invalidate()
        gearBg.setColor(sidebarFill)
        gearRipple.setColor(ColorStateList.valueOf(p.ripple))
        gear.setColorFilter(p.of(ColorKey.TEXT))
        cardRadius = ctx.dpF(s.corners.cardDp)
        card.setCardBackgroundColor(p.card)
        card.strokeWidth = 0
        if (morphSpring == null && morphCalm == null && !zooming) {
            card.radius = cardRadius
            bubbleFrame.setCornerRadius(cardRadius)
        }
        bubbleFrame.applyPalette(p)
        liquidBridge.applyPalette(p)
        val dockFill = p.of(ColorKey.TILE)
        pillBg.setColor(dockFill)
        pillBg.setStroke(ctx.dp(1), p.line)
        pillBg.cornerRadius = barH / 2f
        dockDividers.forEach { it.setBackgroundColor(p.line) }
        appBadgeDot.setColor(p.capped)
        appBadgeDot.setStroke(ctx.dp(1), dockFill)
        dockActions.forEach { a -> applyDockActionLook(a, p) }
        awakeSwitch.applyLook(s, p)
        scrim.setBackgroundColor(p.scrim)
        picker.applyLook(s, p)
        drop.applyLook(s, p)
        applyRowItemLook(s, p)
        if (iconsChanged) setRings(lastRings)
        if (isShowing) {
            layoutAll()
        }
    }

    private fun applyDockActionLook(a: DockAction, p: Palette) {
        val dockBg = p.of(ColorKey.TILE)
        val closeColor = p.of(ColorKey.CLOSE)
        val iconColor = p.of(ColorKey.ACTION_ICONS)
        val labelColor = p.of(ColorKey.ACTION_LABELS)
        a.ripple.setColor(ColorStateList.valueOf(p.ripple))
        a.badgeBg?.setColor(
            when (a.kind) {
                TILE_CLOSE -> blend(dockBg, closeColor, TILE_BADGE_TINT_FRACTION)
                TILE_STALLED -> blend(dockBg, p.stalled, TILE_BADGE_TINT_FRACTION)
                else -> dockBg
            }
        )
        a.icon.setColorFilter(
            when (a.kind) {
                TILE_CLOSE -> closeColor
                TILE_STALLED -> p.stalled
                else -> iconColor
            }
        )
        a.label.setTextColor(
            when (a.kind) {
                TILE_STALLED -> p.stalled
                else -> withAlpha(labelColor, MUTED_LABEL_ALPHA)
            }
        )
    }

    private fun applyRowItemLook(s: LookSettings, p: Palette) {
        rowItems.forEach { (key, v) ->
            if (v is SidebarAppView) {
                v.applyLook(s, p)
                (v.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                    lp.height = v.heightPx()
                    v.layoutParams = lp
                }
            } else if (key == PLUS) {
                stylePlus(v)
            }
        }
    }

    private fun stylePlus(v: View) {
        val ripple = v.background as? RippleDrawable
        ripple?.setColor(ColorStateList.valueOf(palette.ripple))
        val bg = ((ripple?.getDrawable(0) as? InsetDrawable)?.drawable ?: v.background) as? GradientDrawable
        bg?.apply {
            setColor(palette.of(ColorKey.PLUS_BACKGROUND))
            // The dashed rim of bg_plus_bubble has to follow the theme too.
            setStroke(
                ctx.dpF(PLUS_STROKE_WIDTH_DP).toInt(), palette.of(ColorKey.PLUS_RING),
                ctx.dpF(PLUS_DASH_WIDTH_DP), ctx.dpF(PLUS_DASH_GAP_DP)
            )
        }
        ((v as? FrameLayout)?.getChildAt(0) as? ImageView)?.setColorFilter(palette.of(ColorKey.PLUS_SYMBOL))
    }

    // ---- Lab 8: the sidebar ---------------------------------------------------

    /** Only the bar is shown (no app, no picker). */
    var inBar = false
        private set

    /** The handle's centre on the screen (y, px): the bar centres on it. */
    var anchorY = 0

    private var lastRings: Map<String, RingState> = emptyMap()

    /** The rings and labels of the apps in the bar. */
    fun setRings(rings: Map<String, RingState>) {
        lastRings = rings
        var changed = false
        rowItems.forEach { (key, v) ->
            if (v is SidebarAppView) {
                if (updateRingHeight(v, rings[key])) changed = true
            }
        }
        if (changed) row.post { placeCaret() }
    }

    private fun updateRingHeight(v: SidebarAppView, ring: RingState?): Boolean {
        v.setRing(ring)
        val height = v.heightPx()
        if (v.layoutParams.height == height) return false
        v.layoutParams = v.layoutParams.apply { this.height = height }
        return true
    }

    /** The anti-sleep switch of the shown app; [animate] = the knob slides (a tap or its undo). */
    fun setAwake(on: Boolean, animate: Boolean = false) {
        awakeSwitch.setOn(on, animate)
    }

    /** 1.6.9: grey moon where anti-sleep cannot work (the phone's power group); a tap still explains why. */
    fun setAwakeAvailable(available: Boolean) {
        awakeSwitch.alpha = if (available) 1f else AWAKE_DISABLED_ALPHA
    }

    /** Freezes panel frame-stats timing when the display is parked ahead of a close animation. */
    fun freezePanelStats() {
        panel.freezeStats()
    }

    /** Black over the panel while its app moves to a new display; [showApp] takes it away. */
    fun coverContent() {
        val v = View(ctx).apply {
            setBackgroundColor(Color.BLACK)
            alpha = 0f
            isClickable = true
        }
        content.addView(
            v, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        v.animate().alpha(1f).setDuration(look.anim.durationMillis(COVER_CONTENT_FADE_MS)).start()
    }

    /**
     * The panel closes into its app's place in the bar; the bar stays (bar
     * mode). The controller parks the shown app first.
     */
    fun closeToBar() {
        if (!isShowing || hiding || inBar) return
        val key = selected
        showPost?.let { root.removeCallbacks(it) }
        showPost = null
        dropContentTransition()
        cancelAppWait()
        cancelLayoutWait()
        cancelCoverTimers()
        cancelMorph()
        card.animate().cancel()
        bubbleFrame.animate().cancel()
        clearDragMirror()
        zooming = false
        picker.dismissMenu()
        picker.hideKeyboard()
        setOwnTextInput(false)
        inBar = true
        selected = null
        selectedSessionId = null
        if (appMenuAnchor == null) hideAppMenu()
        placedKey = null
        tipAnim?.cancel()
        tipAnim = null
        tipTargetY = Float.NaN
        fade(manageBar, 0f, CLOSE_TO_BAR_DOCK_FADE_MS); fade(scrim, 0f, CLOSE_TO_BAR_SCRIM_FADE_MS)
        liftCover(CLOSE_TO_BAR_COVER_LIFT_MS, 0)
        if (row.alpha < 1f) fadeBar(1f, BAR_REVEAL_MS)
        val box = laidOutCard()
        val target = key?.let { rowItems[it] }?.takeIf { it.width > 0 }?.let { itemBox(it) }
        val finish = CloseToBarFinish()
        if (box != null && target != null && card.alpha > 0f) {
            startCloseToBarMorph(key, box, target, finish)
        } else {
            startCloseToBarFade(finish)
        }
    }

    /** Ends a [closeToBar] run once, resetting the panel to bar mode. */
    private inner class CloseToBarFinish {
        private var finished = false

        fun finish() {
            if (finished || !inBar) return
            finished = true
            cancelCloseToBarTimeout()
            cancelMorph()
            closingOut = false
            card.animate().cancel()
            bubbleFrame.animate().cancel()
            resetCard()
            card.alpha = 0f
            bubbleFrame.alpha = 0f
            card.visibility = View.INVISIBLE
            bubbleFrame.visibility = View.INVISIBLE
            manageBar.visibility = View.INVISIBLE
            content.removeAllViews()
            panel.clear()
            contentSpec = null
            layoutAll()
            setRings(lastRings)
        }
    }

    private fun startCloseToBarMorph(key: String?, box: Box, target: Box, finish: CloseToBarFinish) {
        closingOut = true
        val base = card.alpha
        bubbleFrame.setShowTip(false)
        var absorbed = false
        runLiquid("close to bar", LIQUID_CLOSE_MS, onFrame = { p ->
            val f = CardMorph.liquidClose(box, target, p, cardRadius)
            applyCard(f.transform)
            round(f.visualRadius)
            val a = base * f.shellAlpha
            card.alpha = a
            bubbleFrame.alpha = a
            content.alpha = f.contentAlpha
            liquidBridge.update(target, f.box, alignRight, f.bridgeStrength * base, f.visualRadius)
            if (p >= 0.84f && !absorbed) {
                absorbed = true
                animateIconLiquid(key, launch = false)
            }
        }, onDone = {
            liquidBridge.clear()
            content.alpha = 1f
            finish.finish()
        })
        // The card is gone even if the animation never ends.
        cancelCloseToBarTimeout()
        val timeout = Runnable { if (inBar) finish.finish() }
        closeToBarTimeout = timeout
        root.postDelayed(timeout, HIDE_MAX_MS)
    }

    private fun startCloseToBarFade(finish: CloseToBarFinish) {
        card.animate().cancel()
        bubbleFrame.animate().cancel()
        fade(bubbleFrame, 0f, CLOSE_TO_BAR_FRAME_FADE_MS)
        card.animate().alpha(0f).setDuration(
            look.anim.durationMillis(CLOSE_TO_BAR_CARD_FADE_MS)
        ).setStartDelay(look.anim.delayMillis(0L)).withEndAction { finish.finish() }.start()
    }

    /** From bar mode to the panel: the scrim comes; the caller opens the card. True when it was in bar mode. */
    private fun leaveBar(): Boolean {
        if (!inBar) return false
        cancelCloseToBarTimeout()
        cancelMorph()
        closingOut = false
        inBar = false
        card.animate().cancel()
        bubbleFrame.animate().cancel()
        card.alpha = 0f; bubbleFrame.alpha = 0f; manageBar.alpha = 0f
        card.visibility = View.VISIBLE
        bubbleFrame.visibility = View.VISIBLE
        fade(scrim, 1f, LEAVE_BAR_SCRIM_FADE_MS)
        return true
    }

    /** The bar grows out of the edge; the apps fly in one after another. */
    private fun flyInBar() {
        val dir = if (alignRight) 1f else -1f
        row.animate().cancel()
        row.alpha = 1f
        row.translationX = dir * sideBarW
        row.animate().translationX(0f).alpha(1f)
            .setStartDelay(look.anim.delayMillis(0L))
            .setDuration(look.anim.durationMillis(BAR_IN_MS))
            .setInterpolator(OvershootInterpolator(FLY_BAR_OVERSHOOT)).start()
        gear.animate().cancel()
        gear.alpha = 0f; gear.scaleX = GEAR_COLLAPSED_SCALE; gear.scaleY = GEAR_COLLAPSED_SCALE
        gear.animate().alpha(1f).scaleX(1f).scaleY(1f)
            .setStartDelay(look.anim.delayMillis(FLY_GEAR_DELAY_MS))
            .setDuration(look.anim.durationMillis(BAR_IN_MS))
            .setInterpolator(OvershootInterpolator(FLY_GEAR_OVERSHOOT)).start()
        for (i in 0 until rowList.childCount) {
            val v = rowList.getChildAt(i)
            v.animate().cancel()
            v.alpha = 0f
            v.translationX = dir * ctx.dpF(FLY_ROW_START_SHIFT_DP)
            v.scaleX = FLY_ROW_START_SCALE
            v.scaleY = FLY_ROW_START_SCALE
            v.animate().alpha(1f).translationX(0f).scaleX(1f).scaleY(1f)
                .setStartDelay(look.anim.delayMillis(FLY_ROW_DELAY_MS + i * FLY_ROW_STAGGER_MS))
                .setDuration(look.anim.durationMillis(BAR_IN_MS))
                .setInterpolator(OvershootInterpolator(FLY_ITEM_OVERSHOOT)).start()
        }
    }

    /** The bar slides back into the edge (the window is closing). */
    private fun retractBar() {
        val dir = if (alignRight) 1f else -1f
        row.animate().cancel()
        gear.animate().cancel()
        row.animate().translationX(dir * sideBarW).alpha(0f)
            .setStartDelay(look.anim.delayMillis(0L))
            .setDuration(look.anim.durationMillis(RETRACT_ROW_MS))
            .setInterpolator(EXIT).start()
        gear.animate().scaleX(GEAR_COLLAPSED_SCALE).scaleY(GEAR_COLLAPSED_SCALE).alpha(0f)
            .setStartDelay(look.anim.delayMillis(0L))
            .setDuration(look.anim.durationMillis(RETRACT_GEAR_MS))
            .setInterpolator(EXIT).start()
    }

    private fun fadeBar(to: Float, ms: Long, delay: Long = 0) {
        if (to > 0f) {
            row.translationX = 0f
            gear.scaleX = 1f; gear.scaleY = 1f
        }
        fade(row, to, ms, delay)
        fade(gear, to, ms, delay)
    }

    private fun itemTopInRoot(v: View): Int =
        row.top + rowScroll.top + rowList.top + v.top - rowScroll.scrollY

    /** An item's place in the window; an app's ring only (without its label). */
    private fun itemBox(v: View): Box {
        val x = (row.left + rowScroll.left + v.left).toFloat()
        val y = itemTopInRoot(v).toFloat()
        if (v is SidebarAppView) {
            val item = Box(x, y, v.width.toFloat(), v.height.toFloat())
            return CardMorph.ringInRow(item, v.ringSize.toFloat())
        }
        return Box(x, y, v.width.toFloat(), v.height.toFloat())
    }

    private fun itemCentreY(v: View): Int =
        itemTopInRoot(v) + if (v is SidebarAppView) v.ringSize / 2 else v.height / 2

    /**
     * Lab, adding an app that was not in front: the card opens out of the
     * app's icon in the row, like the opening out of the bubble. Call after
     * [showApp].
     */
    fun growFromRow(key: String) {
        if (!isShowing || hiding) return
        stopTransitions()
        listOf(card, bubbleFrame, manageBar).forEach { it.animate().cancel() }
        card.alpha = 0f; manageBar.alpha = 0f; bubbleFrame.alpha = 0f
        // Lab6: the card opens out of the row - back if [fadeForAdd] took it
        // (the app was in front but could not zoom, e.g. a landscape app).
        if (row.alpha < 1f) fadeBar(1f, BAR_REVEAL_MS)
        // Lab 3: the card stays hidden until the app itself is in it (the
        // display shows its wallpaper first); a cover, if any, goes then too.
        cancelCoverTimers()
        whenAppShows(key, COVER_MAX_MS) { throughGate gate@{
            if (!isShowing || hiding) return@gate
            uncover()
            whenCardLaidOut { box ->
                val item = rowItems[key]
                val icon = if (item != null && item.width > 0) itemBox(item) else null
                openFrom(box, icon)
            }
        } }
    }

    /**
     * Lab, to full screen in front: the bar, row and caret go, the scrim
     * clears and the card grows calmly until its picture covers the whole
     * screen - the same picture as the app in full screen. [onFull] runs then.
     * The window stays (not focusable, touches swallowed) until [hideNow].
     * False, with nothing changed, when the picture does not have the screen's
     * shape (a landscape app) or the card is not laid out.
     */
    fun zoomToFull(onFull: () -> Unit): Boolean {
        val box = zoomBox() ?: return false
        return startZoomToFull(box, onFull)
    }

    private fun zoomBox(): Box? {
        if (!isShowing || hiding || zooming) return null
        return laidOutCard()
    }

    private fun startZoomToFull(box: Box, onFull: () -> Unit): Boolean {
        val full = fullScreenCard(box) ?: return false
        val from = currentCard()
        stopTransitions()
        zooming = true
        // Focus goes straight to the app as it comes forward, not to this window.
        setFocusable(false)
        picker.dismissMenu()
        picker.hideKeyboard()
        fadeBar(0f, ZOOM_BAR_FADE_MS)
        fade(bubbleFrame, 0f, ZOOM_CHROME_FADE_MS)
        fade(manageBar, 0f, ZOOM_CHROME_FADE_MS)
        bubbleFrame.visibility = View.INVISIBLE
        fade(scrim, 0f, ZOOM_SCRIM_FADE_MS)
        card.alpha = 1f
        card.cardElevation = 0f
        morph(MorphPlan(from, CardMorph.toBox(box, full), null, ZOOM_TO_FULL_MS, CALM, 0L), frame = { t ->
            round(cardRadius * (1f - t))
        }, done = onFull)
        return true
    }

    /**
     * Lab, adding the app that was in front on the main screen: the card
     * starts as the whole screen (its picture where the app just was, over the
     * black cover) and settles calmly into its place once the app itself is
     * on its display and has drawn - [APP_SETTLE_MS] after that frame, or after
     * [COVER_MAX_MS] at the latest - while the cover gives way to the scrim. Call after
     * [coverMainScreen] and [showApp]. False when the picture does not have the
     * screen's shape (the plain cover then runs as before).
     */
    fun zoomFromFull(): Boolean {
        val key = zoomFromFullKey() ?: return false
        runZoomFromFull(key)
        return true
    }

    private fun zoomFromFullKey(): String? {
        if (!isShowing || hiding) return null
        return zoomKeyForShownContent()
    }

    private fun zoomKeyForShownContent(): String? {
        val key = selected ?: return null
        return if (zoomContentMatchesScreen()) key else null
    }

    private fun zoomContentMatchesScreen(): Boolean {
        val spec = contentSpec ?: return false
        val screen = OverlayWindows.screenSize(wm)
        return CardMorph.sameShape(spec.width, spec.height, screen.x, screen.y)
    }

    private fun runZoomFromFull(key: String) {
        stopTransitions()
        zooming = true
        fullFrom = null
        settledFull = false
        listOf(card, bubbleFrame, scrim, row, gear, manageBar).forEach { it.animate().cancel() }
        card.alpha = 0f; scrim.alpha = 0f; row.alpha = 0f; gear.alpha = 0f; bubbleFrame.alpha = 0f; manageBar.alpha = 0f
        whenCardLaidOut { box ->
            val full = box?.let { fullScreenCard(it) }
            if (box != null && full != null) {
                val t = CardMorph.toBox(box, full)
                fullFrom = t
                applyCard(t)
                card.cardElevation = 0f
                round(0f)
            }
            // Lab 3: still hidden (alpha 0): the display shows its wallpaper
            // until the app is there; the black cover stays over everything.
        }
        // The cover's own timers are replaced by the settling, which waits
        // for the app itself on its display (Lab 3; was its first frame).
        cancelCoverTimers()
        whenAppShows(key, COVER_MAX_MS) { throughGate { settleFromFull() } }
    }

    /**
     * Lab7: runs once between "the app shows in its panel" and the card
     * settling (the curtain closes behind the still-closed cover); [go]
     * continues. Null = settle at once. Dropped when the window goes.
     */
    var settleGate: ((go: () -> Unit) -> Unit)? = null

    private fun throughGate(action: () -> Unit) {
        val g = settleGate ?: return action()
        settleGate = null
        g(action)
    }

    private fun settleFromFull() {
        if (!zooming || hiding || settledFull) return
        settledFull = true
        cancelCoverTimers()
        cancelLayoutWait()
        val from = fullFrom
        fullFrom = null
        if (from == null || laidOutCard() == null) {
            liftCover(SETTLE_COVER_LIFT_MS, 0)
            fade(scrim, 1f, SETTLE_SCRIM_FADE_MS, delay = 40)
            fadeBar(1f, SETTLE_BAR_FADE_MS, delay = 200)
            card.alpha = 1f
            zooming = false
            settled()
            return
        }
        // Lab6: the live card first fades in where it lies - right over the
        // app's picture (or the black) - so it no longer pops in; its first
        // frames (a nav bar can flash there) stay faint. Only then does it
        // glide evenly into its place while the cover gives way to the scrim.
        card.animate().cancel()
        card.alpha = 0f
        card.animate().alpha(1f).setDuration(
            look.anim.durationMillis(CARD_IN_MS)
        ).setStartDelay(look.anim.delayMillis(0L)).setInterpolator(LINEAR).start()
        liftCover(SETTLE_COVER_LIFT_MS, CARD_IN_MS)
        fade(scrim, 1f, SETTLE_SCRIM_FADE_MS, delay = CARD_IN_MS + 40)
        fadeBar(1f, SETTLE_BAR_FADE_MS, delay = CARD_IN_MS + 200)
        morph(MorphPlan(from, CardTransform.IDENTITY, null, ZOOM_FROM_FULL_MS, GLIDE, CARD_IN_MS), frame = { t ->
            round(cardRadius * t)
        }, done = {
            zooming = false
            settled()
        })
    }

    /**
     * Adding an app (v1.4.7): black over the main screen right away. Lifted
     * with a short fade [COVER_AFTER_FIRST_FRAME_MS] after the app's first
     * frame in the panel, or after [COVER_MAX_MS] at the latest.
     */
    fun coverMainScreen(picture: Bitmap? = null, fadeMs: Long = 0L) {
        cover.animate().cancel()
        setCoverPicture(picture)
        cover.visibility = View.VISIBLE
        if (fadeMs > 0) {
            // Lab6: in calmly instead of a hard cut to black.
            cover.alpha = 0f
            cover.animate().alpha(1f).setDuration(
                look.anim.durationMillis(fadeMs)
            ).setStartDelay(look.anim.delayMillis(0L)).setInterpolator(DecelerateInterpolator()).start()
        } else {
            cover.alpha = 1f
        }
        panel.onFirstFrame = {
            coverFirstFrameTimer?.let { root.removeCallbacks(it) }
            val r = Runnable {
                coverFirstFrameTimer = null
                uncover()
            }
            coverFirstFrameTimer = r
            root.postDelayed(r, COVER_AFTER_FIRST_FRAME_MS)
        }
        uncoverTimer?.let { root.removeCallbacks(it) }
        val t = Runnable { uncover() }
        uncoverTimer = t
        root.postDelayed(t, COVER_MAX_MS)
    }

    private fun uncover() {
        cancelCoverTimers()
        liftCover(UNCOVER_FADE_MS, 0)
    }

    /** Fades the cover out over [ms] after [delay]; its picture is let go once it is gone. */
    private fun liftCover(ms: Long, delay: Long) {
        if (cover.visibility != View.VISIBLE) return
        cover.animate().cancel()
        cover.animate().alpha(0f)
            .setDuration(look.anim.durationMillis(ms))
            .setStartDelay(look.anim.delayMillis(delay))
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                cover.visibility = View.GONE
                setCoverPicture(null)
            }.start()
    }

    /** Lab6: [picture] (the app's snapshot) in the cover, or plain black with null; the old one is let go. */
    private fun setCoverPicture(picture: Bitmap?) {
        val old = coverPicture
        if (old === picture) return
        coverPicture = picture
        cover.setImageBitmap(picture)
        // Recycled a frame later, once nothing draws it any more (at once when
        // the window is gone: a detached view's post would wait for the next show).
        if (old != null) {
            if (root.isAttachedToWindow) root.post { if (coverPicture !== old) old.recycle() } else old.recycle()
        }
    }

    /**
     * Lab6, adding an app: the open card (the picker), caret and bar fade
     * out over [ms] instead of being cut away when the app starts - with
     * [withRow] (the app was in front; the card comes from full screen) the
     * row too; without it (lab6b, the card grows out of the row) the row
     * stays. [restoreAfterAdd] brings them back when the add does not go ahead.
     */
    fun fadeForAdd(ms: Long, withRow: Boolean = true) {
        if (!isShowing || hiding) return
        fade(card, 0f, ms); fade(bubbleFrame, 0f, ms); fade(manageBar, 0f, ms)
        if (withRow) fadeBar(0f, ms)
    }

    /** Lab6: undoes [fadeForAdd] and lifts the cover (the add was dropped). */
    fun restoreAfterAdd() {
        if (!isShowing || hiding || zooming) return
        fade(card, 1f, RESTORE_CHROME_FADE_MS)
        fade(bubbleFrame, 1f, RESTORE_CHROME_FADE_MS)
        fade(manageBar, 1f, RESTORE_CHROME_FADE_MS)
        fadeBar(1f, RESTORE_CHROME_FADE_MS)
        uncover()
    }

    private fun cancelCoverTimers() {
        uncoverTimer?.let { root.removeCallbacks(it) }
        uncoverTimer = null
        coverFirstFrameTimer?.let { root.removeCallbacks(it) }
        coverFirstFrameTimer = null
        panel.onFirstFrame = null
    }

    private fun resetCover() {
        cancelCoverTimers()
        cover.animate().cancel()
        cover.alpha = 0f
        cover.visibility = View.GONE
        setCoverPicture(null)
    }

    /**
     * Removes the window immediately (service teardown; Lab: the end of a zoom to full
     * screen). A [hide] still in progress is dropped: its onLand/onRemoved do NOT run,
     * so a caller that needs their work (e.g. showing the handle) does it itself.
     */
    fun hideNow() {
        cancelAppMenuAnim()
        finishAppMenuClose()
        pendingFinish = null
        root.animate().cancel()
        showPost?.let { root.removeCallbacks(it) }
        showPost = null
        hideTimeout?.let { root.removeCallbacks(it) }
        hideTimeout = null
        hiding = false
        settleGate = null
        stopTransitions()
        cancelCoverTimers()
        appLaunches.clear()
        selectedSessionId = null
        picker.dismissMenu()
        picker.hideKeyboard()
        picker.setImeBottomInset(0)
        setOwnTextInput(false)
        listOf(card, bubbleFrame, scrim, row, gear, manageBar).forEach { it.animate().cancel() }
        tipAnim?.cancel()
        tipAnim = null
        tipTargetY = Float.NaN
        drop.hideNow()
        OverlayWindows.remove(wm, root)?.let { trace?.invoke("panel window not removed: $it") }
        // Recycle cover bitmap AFTER detach so setCoverPicture(null) recycles immediately
        // instead of queuing a runnable onto a view that is about to detach.
        setCoverPicture(null)
        panel.clear()
    }

    // ---- Lab: transitions -----------------------------------------------------

    /** The opening: Liquid Drop pours out from the sidebar bubble icon directly into the card. */
    private fun openFrom(box: Box?, start: Box?) {
        if (box == null) {
            settled()
            return
        }
        placeCaret()
        val anchor = start ?: CardMorph.nearCorner(box, NEAR_CORNER_FRACTION, alignRight)
        val showPill = manageBar.isVisible
        val pillShiftPx = ctx.dpF(PILL_SHIFT_DP)
        if (showPill) {
            manageBar.animate().cancel()
            manageBar.alpha = 0f
            manageBar.translationY = pillShiftPx
        }
        animateIconLiquid(selected, launch = true)
        bubbleFrame.setShowTip(false)
        bubbleFrame.visibility = View.VISIBLE
        runLiquid("open", LIQUID_OPEN_MS, onFrame = { p ->
            val f = CardMorph.liquidOpen(box, anchor, p, cardRadius)
            applyCard(f.transform)
            round(f.visualRadius)
            card.alpha = f.shellAlpha
            bubbleFrame.alpha = f.shellAlpha
            content.alpha = f.contentAlpha
            liquidBridge.update(anchor, f.box, alignRight, f.bridgeStrength, f.visualRadius)
            if (showPill) {
                val pillP = ((p - 0.38f) / 0.62f).coerceIn(0f, 1f)
                manageBar.alpha = pillP
                manageBar.translationY = pillShiftPx * (1f - pillP)
            }
        }, onDone = {
            liquidBridge.clear()
            content.alpha = 1f
            settled()
        })
    }

    /** Drives a linear 0..1 animation whose curves live in [CardMorph.liquidOpen] / [CardMorph.liquidClose]. */
    private fun runLiquid(name: String, durationMs: Long, onFrame: (Float) -> Unit, onDone: () -> Unit) {
        cancelMorph()
        if (animationsDisabled()) {
            onFrame(1f)
            val r = Runnable {
                morphDoneRunnable = null
                onDone()
            }
            morphDoneRunnable = r
            root.post(r)
            return
        }
        onFrame(0f)
        val a = ValueAnimator.ofFloat(0f, 1f).setDuration(look.anim.durationMillis(durationMs))
        a.interpolator = LINEAR
        val pace = AnimationPace(name, System.nanoTime())
        a.addUpdateListener {
            pace.step(System.nanoTime())
            onFrame(it.animatedValue as Float)
        }
        a.addListener(object : AnimatorListenerAdapter() {
            private var canceled = false
            override fun onAnimationCancel(animation: Animator) {
                canceled = true
                liquidBridge.clear()
                content.alpha = 1f
            }

            override fun onAnimationEnd(animation: Animator) {
                if (morphCalm === animation) morphCalm = null
                if (!canceled) {
                    trace?.invoke(pace.summary())
                    onFrame(1f)
                    onDone()
                }
            }
        })
        morphCalm = a
        a.start()
    }

    /** Subtle organic squish/bounce on the sidebar bubble icon when a droplet launches or absorbs. */
    private fun animateIconLiquid(key: String?, launch: Boolean) {
        if (key == null || animationsDisabled()) return
        val v = rowItems[key] ?: return
        v.animate().cancel()
        val halfDur = look.anim.durationMillis(if (launch) ICON_LAUNCH_MS else ICON_ABSORB_MS)
        val sx = if (launch) ICON_LAUNCH_SCALE_X else ICON_ABSORB_SCALE_X
        val sy = if (launch) ICON_LAUNCH_SCALE_Y else ICON_ABSORB_SCALE_Y
        val shiftX = if (launch) {
            if (alignRight) -ctx.dpF(ICON_PULSE_SHIFT_DP) else ctx.dpF(ICON_PULSE_SHIFT_DP)
        } else 0f
        v.animate().alpha(1f).scaleX(sx).scaleY(sy).translationX(shiftX)
            .setDuration(halfDur)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                v.animate().alpha(1f).scaleX(1f).scaleY(1f).translationX(0f)
                    .setDuration(look.anim.durationMillis(ICON_RETURN_MS))
                    .setInterpolator(OvershootInterpolator(ICON_RETURN_OVERSHOOT))
                    .start()
            }.start()
    }

    /** The card in its place as normal, with bar and speech-bubble outline. */
    private fun settled() {
        liquidBridge.clear()
        applyCard(CardTransform.IDENTITY)
        card.alpha = 1f
        content.alpha = 1f
        card.radius = cardRadius
        card.cardElevation = cardElevation
        bubbleFrame.setCornerRadius(cardRadius)
        bubbleFrame.setShowTip(selected != null)
        if (!inBar) {
            bubbleFrame.visibility = View.VISIBLE
            if (bubbleFrame.alpha < 1f) fade(bubbleFrame, 1f, SETTLED_FRAME_FADE_MS)
        }
        manageBar.translationY = 0f
        if (manageBar.isVisible && manageBar.alpha < 1f) {
            fade(manageBar, 1f, SETTLED_DOCK_FADE_MS)
        }
    }

    private fun resetCard() {
        liquidBridge.clear()
        applyCard(CardTransform.IDENTITY)
        card.radius = cardRadius
        card.cardElevation = cardElevation
        card.alpha = 1f
        content.alpha = 1f
        bubbleFrame.setCornerRadius(cardRadius)
        bubbleFrame.setShowTip(selected != null)
        bubbleFrame.alpha = 1f
    }

    private fun stopTransitions() {
        liquidBridge.clear()
        content.alpha = 1f
        dropContentTransition()
        cancelAppWait()
        cancelFrameWait()
        cancelMorph()
        cancelCloseToBarTimeout()
        cancelDragSprings()
        clearDragMirror()
        cancelLayoutWait()
        cancelRowSlideWait()
        zooming = false
        closingOut = false
        fullFrom = null
    }

    private fun animationsDisabled(): Boolean =
        look.anim == AnimSpeed.OFF || !ValueAnimator.areAnimatorsEnabled()

    private fun cancelCloseToBarTimeout() {
        closeToBarTimeout?.let { root.removeCallbacks(it) }
        closeToBarTimeout = null
    }

    private fun cancelDragSprings() {
        if (dragSprings.isEmpty()) return
        val copy = dragSprings.toList()
        dragSprings.clear()
        copy.forEach { it.cancel() }
    }

    private data class MorphPlan(
        val from: CardTransform,
        val to: CardTransform,
        val spring: SpringForce?,
        val ms: Long,
        val interpolator: TimeInterpolator,
        val startDelay: Long
    )

    /**
     * Drives the card from [plan]'s from (t = 0) to its to (t = 1): on its spring,
     * else calmly over its ms. [frame] runs after every step; [done] only when it
     * ran to its end (not when cancelled).
     */
    private fun morph(plan: MorphPlan, frame: (Float) -> Unit, done: () -> Unit) {
        val from = plan.from; val to = plan.to; val spring = plan.spring
        val ms = plan.ms; val interpolator = plan.interpolator; val startDelay = plan.startDelay
        cancelMorph()
        val step = { t: Float ->
            applyCard(CardMorph.lerp(from, to, t))
            frame(t)
        }
        if (animationsDisabled()) {
            step(1f)
            val r = Runnable {
                morphDoneRunnable = null
                done()
            }
            morphDoneRunnable = r
            root.post(r)
            return
        }
        step(0f)
        if (spring != null) {
            spring.stiffness = look.anim.scaleSpringStiffness(spring.stiffness)
            val a = SpringAnimation(FloatValueHolder(0f))
            a.setSpring(spring)
            a.setStartValue(0f)
            a.setMinimumVisibleChange(MORPH_MIN_CHANGE)
            a.addUpdateListener { _, v, _ -> step(v) }
            a.addEndListener { anim, canceled, _, _ ->
                if (morphSpring === anim) morphSpring = null
                if (!canceled) {
                    step(1f)
                    done()
                }
            }
            morphSpring = a
            a.start()
        } else {
            val a = ValueAnimator.ofFloat(0f, 1f).setDuration(look.anim.durationMillis(ms))
            a.interpolator = interpolator
            // Lab6: waits at t = 0 (already applied above) - cancelled like the rest.
            a.startDelay = look.anim.delayMillis(startDelay)
            a.addUpdateListener { step(it.animatedValue as Float) }
            a.addListener(object : AnimatorListenerAdapter() {
                private var canceled = false
                override fun onAnimationCancel(animation: Animator) {
                    canceled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (morphCalm === animation) morphCalm = null
                    if (!canceled) {
                        step(1f)
                        done()
                    }
                }
            })
            morphCalm = a
            a.start()
        }
    }

    private fun cancelMorph() {
        morphDoneRunnable?.let { root.removeCallbacks(it) }
        morphDoneRunnable = null
        morphSpring?.let { morphSpring = null; it.cancel() }
        morphCalm?.let { morphCalm = null; it.cancel() }
    }

    private fun applyCard(t: CardTransform) {
        card.pivotX = 0f
        card.pivotY = 0f
        card.scaleX = t.scaleX
        card.scaleY = t.scaleY
        card.translationX = t.translationX
        card.translationY = t.translationY
        bubbleFrame.scaleX = t.scaleX
        bubbleFrame.scaleY = t.scaleY
        bubbleFrame.translationX = t.translationX
        bubbleFrame.translationY = t.translationY
    }

    private fun currentCard() = CardTransform(card.scaleX, card.scaleY, card.translationX, card.translationY)

    /** Sets the card's corner radius so it shows [visual] px on screen at its current scale. */
    private fun round(visual: Float) {
        if (card.width <= 0 || card.height <= 0) return
        val r = CardMorph.cornerRadius(visual, card.scaleX, card.scaleY, card.width.toFloat(), card.height.toFloat())
        card.radius = r
        bubbleFrame.setCornerRadius(r)
    }

    /** The card's laid-out place in the window; null until it is where [layoutAll] put it. */
    private fun laidOutCard(): Box? {
        val lp = card.layoutParams as FrameLayout.LayoutParams
        if (!cardLaidOutAt(lp)) return null
        return Box(card.left.toFloat(), card.top.toFloat(), card.width.toFloat(), card.height.toFloat())
    }

    private fun cardLaidOutAt(lp: FrameLayout.LayoutParams): Boolean {
        if (lp.width <= 0 || lp.height <= 0) return false
        return cardAtLayoutPosition(lp)
    }

    private fun cardAtLayoutPosition(lp: FrameLayout.LayoutParams): Boolean {
        val sizeMatches = card.width == lp.width && card.height == lp.height
        return sizeMatches && card.left == lp.leftMargin && card.top == lp.topMargin
    }

    /**
     * Where the card must be drawn so that its picture covers the whole
     * screen; null unless the picture has the screen's shape.
     */
    private fun fullScreenCard(box: Box): Box? {
        val spec = contentSpec ?: return null
        val screen = OverlayWindows.screenSize(wm)
        return if (canFullScreen(spec, screen)) fullScreenBox(box, screen) else null
    }

    private fun canFullScreen(spec: DisplaySpec, screen: android.graphics.Point): Boolean {
        if (!CardMorph.sameShape(spec.width, spec.height, screen.x, screen.y)) return false
        val clp = content.layoutParams
        return content.width > 0 && content.width == clp.width && content.height == clp.height
    }

    private fun fullScreenBox(box: Box, screen: android.graphics.Point): Box {
        val r = Rect(0, 0, content.width, content.height)
        card.offsetDescendantRectToMyCoords(content, r)
        val inCard = Box(r.left.toFloat(), r.top.toFloat(), r.width().toFloat(), r.height().toFloat())
        val whole = toRoot(Box(0f, 0f, screen.x.toFloat(), screen.y.toFloat()))
        return CardMorph.contentFill(box, inCard, whole)
    }

    /** [b] in screen pixels -> this window's pixels. */
    private fun toRoot(b: Box): Box {
        val loc = IntArray(2)
        root.getLocationOnScreen(loc)
        return b.offset(-loc[0].toFloat(), -loc[1].toFloat())
    }

    /**
     * Runs [action] with the card's laid-out place right before the first
     * frame that draws it there, so a transition's first step is never drawn
     * late; with null after [LAYOUT_WAIT_FRAMES] frames without it.
     */
    private fun whenCardLaidOut(action: (Box?) -> Unit) {
        cancelLayoutWait()
        var frames = 0
        val l = object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val box = laidOutCard()
                if (box == null && ++frames < LAYOUT_WAIT_FRAMES) {
                    root.postInvalidateOnAnimation()
                    return true
                }
                cancelLayoutWait()
                action(box)
                return true
            }
        }
        layoutWait = l
        root.viewTreeObserver.addOnPreDrawListener(l)
        root.postInvalidateOnAnimation()
    }

    private fun cancelLayoutWait() {
        val l = layoutWait ?: return
        layoutWait = null
        val vto = root.viewTreeObserver
        if (vto.isAlive) vto.removeOnPreDrawListener(l)
    }

    private fun fade(v: View, to: Float, ms: Long, delay: Long = 0) {
        v.animate().cancel()
        v.animate().alpha(to)
            .setDuration(look.anim.durationMillis(ms))
            .setStartDelay(look.anim.delayMillis(delay))
            .setInterpolator(DecelerateInterpolator()).start()
    }

    /** Focusable so Back reaches us; Lab: not while the card hands over to the app in full screen. */
    private fun setFocusable(on: Boolean) {
        val f = if (on) params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        else params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (f == params.flags) return
        applyFlags(f, if (on) "focusable" else "not focusable")
    }

    /**
     * 1.7.0: what this window asks Android for while a game is shown in the panel
     * ([PanelPower]): a refresh-rate cap ([maxHz] 0 = none) and sustained performance.
     * Kept on the window's parameters, so it also holds when the window is shown again.
     * Returns null when nothing changed, else what was asked (for the log).
     */
    fun setPanelPower(maxHz: Float, steady: Boolean): String? {
        val hz = PanelPower.setMaxRefreshRate(params, maxHz)
        val st = PanelPower.setSustained(params, steady)
        if (!hz && !st) return null
        return commitPanelPower(maxHz, steady)
    }

    private fun commitPanelPower(maxHz: Float, steady: Boolean): String {
        if (isShowing) {
            try {
                wm.updateViewLayout(root, params)
            } catch (expected: Exception) {
                // Like applyFlags: keep what the window really has, so the next call
                // tries again instead of seeing "nothing changed".
                PanelPower.setMaxRefreshRate(params, powerHz)
                PanelPower.setSustained(params, powerSteady)
                return "panel window not updated: ${expected.javaClass.simpleName}: ${expected.message}"
            }
        }
        powerHz = maxHz
        powerSteady = steady
        return "screen ${if (maxHz > 0f) "up to ${maxHz.toInt()} Hz" else "free"}, steady performance " +
            "${if (steady) "on" else "off"}"
    }

    /**
     * Sets the window's [flags]. When the live update fails the old flags are kept,
     * so the next call tries again instead of returning early on flags that never
     * reached the window, and the failure goes to the log.
     */
    private fun applyFlags(flags: Int, what: String) {
        val old = params.flags
        params.flags = flags
        if (!isShowing) return
        try {
            wm.updateViewLayout(root, params)
        } catch (expected: Exception) {
            params.flags = old
            trace?.invoke("panel window not made $what: ${expected.javaClass.simpleName}: ${expected.message}")
        }
    }

    // ---- content ------------------------------------------------------------

    /**
     * Rebuilds the row. Lab 2: the items that stay slide from where they were
     * to their new places (an app was closed or added); the selected caret
     * follows them, and "+" animates back in when there is room again.
     */
    fun setRow(sessions: List<BubbleSession>, animate: Boolean = false) {
        cancelDragSprings()
        clearDragMirror()
        val showing = isShowing
        val hadPlus = rowItems.containsKey(PLUS)
        val before = if (showing) oldRowTops() else emptyMap()
        val order = BubbleRow.order(sessions.map { it.pkg })
        val animateRow = shouldAnimateRow(showing, animate, before)
        val plusReenters = animateRow && BubbleRow.plusReenters(hadPlus, PLUS in order)
        val followCaret = shouldFollowCaret(animateRow, order, before)
        if (animateRow && PLUS !in order) animatePlusExit()
        rowList.removeAllViews()
        rowScroll.scrollTo(0, 0)
        rowItems.clear()
        cancelRowSlideWait()
        // Lab 8: "+" on top while there is room, then the apps (the bar's order in the mockup).
        val byPkg = sessions.associateBy { it.pkg }
        addRowItems(order, byPkg)
        if (followCaret) animateCaretNext = true
        setRings(lastRings)
        setOwnChoices(ownChoiceKeys)
        // 1.6.7: the app whose menu is open left the bubble.
        if (appMenuLeftRow(sessions)) hideAppMenu()
        if (isShowing) layoutAll()
        row.post { placeCaret() }
        if (animateRow) {
            if (plusReenters) animatePlusReentry(rowItems[PLUS])
            if (before.isNotEmpty()) slideRowFrom(before)
        }
    }

    private fun oldRowTops(): Map<String, Int> =
        rowItems.filterValues { it.height > 0 }.mapValues { (_, v) -> itemTopInRoot(v) }

    private fun shouldAnimateRow(showing: Boolean, animate: Boolean, before: Map<String, Int>): Boolean =
        showing && !animationsDisabled() && (animate || before.isNotEmpty())

    private fun shouldFollowCaret(animateRow: Boolean, order: List<String>, before: Map<String, Int>): Boolean =
        animateRow && selected?.let { it in order && it in before } == true

    private fun animatePlusExit() {
        val old = rowItems[PLUS] ?: return
        old.animate().cancel()
        rowList.overlay.add(old)
        old.animate().alpha(0f).scaleX(PLUS_SMALL_SCALE).scaleY(PLUS_SMALL_SCALE)
            .setDuration(look.anim.durationMillis(PLUS_EXIT_MS))
            .withEndAction { rowList.overlay.remove(old) }.start()
    }

    private fun addRowItems(order: List<String>, byPkg: Map<String, BubbleSession>) {
        order.forEach { key ->
            if (key == PLUS) addRowItem(PLUS, plusBubble())
            else byPkg[key]?.let { s -> addRowItem(s.pkg, appBubble(s)) }
        }
    }

    private fun appMenuLeftRow(sessions: List<BubbleSession>): Boolean {
        val pkg = appMenuState?.pkg ?: return false
        return sessions.none { it.pkg == pkg }
    }

    private var rowSlideWait: ViewTreeObserver.OnPreDrawListener? = null

    private fun cancelRowSlideWait() {
        val l = rowSlideWait ?: return
        rowSlideWait = null
        val vto = row.viewTreeObserver
        if (vto.isAlive) vto.removeOnPreDrawListener(l)
    }

    /** Lab 2: right before the next frame (the row is laid out by then) every item slides from its old place. */
    private fun slideRowFrom(before: Map<String, Int>) {
        cancelRowSlideWait()
        val l = object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (rowSlideWait === this) rowSlideWait = null
                val vto = row.viewTreeObserver
                if (vto.isAlive) vto.removeOnPreDrawListener(this)
                rowItems.forEach { (key, v) ->
                    val old = before[key] ?: return@forEach
                    if (v.height <= 0) return@forEach
                    val dy = BubbleRow.regroupDelta(old, itemTopInRoot(v))
                    if (dy == 0) return@forEach
                    v.animate().cancel()
                    v.translationY = dy.toFloat()
                    v.animate().translationY(0f)
                        .setDuration(look.anim.durationMillis(ROW_SLIDE_MS))
                        .setStartDelay(look.anim.delayMillis(0L))
                        .setInterpolator(CALM).start()
                }
                return true
            }
        }
        rowSlideWait = l
        row.viewTreeObserver.addOnPreDrawListener(l)
    }

    /** "+" comes back after the bubble dropped below its limit: it pops in from the edge. */
    private fun animatePlusReentry(v: View?) {
        if (v == null) return
        v.animate().cancel()
        v.alpha = 0f
        v.scaleX = PLUS_SMALL_SCALE
        v.scaleY = PLUS_SMALL_SCALE
        v.translationX = (if (alignRight) 1f else -1f) * ctx.dpF(PLUS_REENTRY_SHIFT_DP)
        v.animate().alpha(1f).scaleX(1f).scaleY(1f).translationX(0f)
            .setStartDelay(look.anim.delayMillis(0L))
            .setDuration(look.anim.durationMillis(ROW_SLIDE_MS))
            .setInterpolator(OvershootInterpolator(PLUS_REENTRY_OVERSHOOT)).start()
    }

    /**
     * The picker's search field needs the keyboard; an app in the panel needs
     * this window to stay out of it (see [params]). Switches FLAG_ALT_FOCUSABLE_IM.
     */
    private fun setOwnTextInput(on: Boolean) {
        val f = if (on) params.flags and WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM.inv()
        else params.flags or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
        if (f == params.flags) return
        applyFlags(f, if (on) "a keyboard target" else "keyboard-neutral")
    }

    /** Updates the live app panel size and relayouts immediately when an app is shown. */
    fun setPanelSize(size: PanelSize) {
        activePanelSize = size
        if (isShowing && contentSpec != null) layoutAll()
    }

    /** Updates the "+" picker's panel size and relayouts immediately when the picker is shown. */
    fun setPickerPanelSize(size: PanelSize) {
        picker.setPanelSize(size)
        if (contentSpec == null) {
            activePanelSize = size
            if (isShowing) layoutAll()
        }
    }

    private fun recoverFromInterruptedZoom() {
        if (!zooming) return
        stopTransitions()
        resetCard()
        setFocusable(true)
        scrim.alpha = 1f
        fadeBar(1f, BAR_REVEAL_MS)
    }

    private var rotateVideo = false

    fun showApp(s: BubbleSession, panelSize: PanelSize = activePanelSize, rotateVideo: Boolean = false) {
        recoverFromInterruptedZoom()
        val wasBar = leaveBar()
        val wasMorphing = morphSpring != null || morphCalm != null
        val needsReveal = contentNeedsReveal(wasBar, wasMorphing)
        if (wasMorphing) {
            cancelMorph()
            liquidBridge.clear()
            content.alpha = 1f
        }
        activePanelSize = panelSize
        val prev = selected
        val canIris = canIrisFrom(prev, s.pkg, needsReveal)
        val shot = if (canIris) captureCurrentContent(wasPicker = prev == PLUS) else null
        animateCaretNext = caretSettled()
        finishContentTransition()
        cancelAppWait()
        cancelLayoutWait()
        placedKey = null
        selected = s.pkg
        selectedSessionId = s.sessionId
        hideAppMenu()
        appBadge.visibility = if (s.pkg in ownChoiceKeys) View.VISIBLE else View.GONE
        this.rotateVideo = rotateVideo
        contentSpec = s.spec
        installAppContent()
        showDockAfterSwitch(needsReveal)
        if (row.alpha < 1f) fadeBar(1f, BAR_REVEAL_MS)
        layoutAll()
        panel.show(s.pkg, s.spec)
        if (shot != null) {
            animateIconLiquid(s.pkg, launch = true)
            irisReveal(shot, s.pkg, waitForFirstFrame = true)
        } else if (canFadeInContent(needsReveal, prev, s.pkg)) {
            fadeInContent()
        }
        // Lab 8: from the bar (or if a previous open/add left the card hidden) open out of the app's place.
        if (needsReveal) growFromRow(s.pkg)
    }

    private fun contentNeedsReveal(wasBar: Boolean, wasMorphing: Boolean): Boolean =
        wasBar || wasMorphing || card.alpha < SHOWN_ALPHA_THRESHOLD || appWait != null || layoutWait != null

    private fun canIrisFrom(prev: String?, target: String, needsReveal: Boolean): Boolean {
        if (needsReveal) return false
        val otherTarget = prev != null && prev != target
        return otherTarget && !animationsDisabled() && contentSettled()
    }

    private fun canFadeInContent(needsReveal: Boolean, prev: String?, pkg: String): Boolean {
        if (needsReveal) return false
        val switched = prev != null && prev != pkg
        return switched && !animationsDisabled() && contentSettled()
    }

    private fun installAppContent() {
        picker.dismissMenu()
        picker.hideKeyboard()
        setOwnTextInput(false)
        content.removeAllViews()
        panel.clear()
        // Until the app's first frame arrives the TextureView draws nothing and
        // the card colour showed through (slate in dark mode, white in light):
        // a grey/white flash in the panel when an app starts. Black instead.
        content.setBackgroundColor(Color.BLACK)
        content.addView(
            panel,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
    }

    private fun showDockAfterSwitch(needsReveal: Boolean) {
        val dockNeedsFadeIn = manageBar.visibility != View.VISIBLE || manageBar.alpha < SHOWN_ALPHA_THRESHOLD
        manageBar.animate().cancel()
        manageBar.visibility = View.VISIBLE
        manageBar.scrollTo(0, 0)
        if (!needsReveal && dockNeedsFadeIn && !animationsDisabled()) {
            if (manageBar.alpha <= BAR_HIDDEN_ALPHA) manageBar.translationY = ctx.dpF(DOCK_SLIDE_DP)
            manageBar.animate().alpha(1f).translationY(0f)
                .setDuration(look.anim.durationMillis(DOCK_SHOW_MS))
                .setInterpolator(EMPHASIZED_DECEL)
                .start()
        } else if (!needsReveal) {
            manageBar.alpha = 1f
            manageBar.translationY = 0f
        }
    }

    fun showPicker(full: Boolean, panelSize: PanelSize = activePanelSize) {
        recoverFromInterruptedZoom()
        val wasBar = leaveBar()
        val wasMorphing = morphSpring != null || morphCalm != null
        val needsReveal = contentNeedsReveal(wasBar, wasMorphing)
        if (wasMorphing) {
            cancelMorph()
            liquidBridge.clear()
            content.alpha = 1f
        }
        val prev = selected
        val canIris = canIrisFrom(prev, PLUS, needsReveal)
        val shot = if (canIris) captureCurrentContent(wasPicker = false) else null
        activePanelSize = panelSize
        picker.setPanelSize(panelSize)
        bubbleFrame.setStalled(false)
        animateCaretNext = caretSettled()
        finishContentTransition()
        cancelAppWait()
        cancelLayoutWait()
        placedKey = null
        selected = PLUS
        selectedSessionId = null
        hideAppMenu()
        contentSpec = null
        installPickerContent()
        hideDockForPicker(needsReveal)
        // Only a picker with its search field takes the keyboard; "bubble full" has none.
        setOwnTextInput(!full)
        if (row.alpha < 1f) fadeBar(1f, BAR_REVEAL_MS)
        if (full) picker.showFull() else picker.showLoading()
        layoutAll()
        if (shot != null) {
            animateIconLiquid(PLUS, launch = true)
            irisReveal(shot, PLUS, waitForFirstFrame = false)
        }
        // Lab 8: from the bar (or if a previous open/add left the card hidden) the picker opens out of "+".
        if (needsReveal) {
            whenCardLaidOut { box -> openFrom(box, rowItems[PLUS]?.takeIf { it.width > 0 }?.let { itemBox(it) }) }
        }
    }

    private fun installPickerContent() {
        panel.clear()
        content.removeAllViews()
        content.background = null
        content.addView(
            picker,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
    }

    private fun hideDockForPicker(needsReveal: Boolean) {
        manageBar.animate().cancel()
        if (!needsReveal && manageBar.isVisible && !animationsDisabled()) {
            manageBar.animate().alpha(0f).translationY(ctx.dpF(DOCK_SLIDE_DP))
                .setDuration(look.anim.durationMillis(DOCK_HIDE_MS))
                .setInterpolator(EXIT)
                .withEndAction {
                    if (selected == PLUS) {
                        manageBar.visibility = View.GONE
                        manageBar.translationY = 0f
                    }
                }.start()
        } else {
            manageBar.visibility = View.GONE
        }
    }

    fun relayout() {
        picker.dismissMenu()
        layoutAll()
    }

    /**
     * Lab 3: [key] has been placed on its display (the controller's launch or
     * move returned) - from its next frame on the panel shows the app itself.
     */
    /** Reattaching the surface is not proof that a queued launch has completed. */
    fun onAppReattached(key: String, sessionId: Long, displayId: Int) {
        if (appLaunches.pendingDisplayId(key, sessionId) == displayId) return
        onAppPlaced(key, sessionId, displayId)
    }

    fun onAppPlaced(key: String, sessionId: Long, displayId: Int) {
        appLaunches.placed(key, sessionId, displayId)
        if (key != selected || sessionId != selectedSessionId) return
        placedKey = key
        appWait?.let { w ->
            if (w.key == key && w.sessionId == sessionId) {
                w.launchDisplayId = displayId
                armAppWait(w)
            }
        }
    }

    /** BubbleController: the launch for [key]'s new display was queued on io. */
    fun onAppLaunchQueued(key: String, sessionId: Long, displayId: Int) {
        if (key != selected || sessionId != selectedSessionId) return
        appLaunches.queued(key, sessionId, displayId)
        appWait?.let { w ->
            if (w.key == key && w.sessionId == sessionId) w.launchDisplayId = displayId
        }
    }

    /** BubbleController: the queued launch started on io (after any earlier io work). */
    fun onAppLaunchStarted(key: String, sessionId: Long, displayId: Int) {
        appLaunches.started(key, sessionId, displayId)
    }

    /**
     * BubbleController: the launch ended without placing the app (stale guard,
     * failed queue). End a matching wait now instead of holding the cover to its
     * hard deadline. Older sessions/displays are ignored.
     */
    fun onAppLaunchFinished(key: String, sessionId: Long, displayId: Int) {
        val wasPending = appLaunches.finished(key, sessionId, displayId)
        if (!wasPending) return
        val w = matchingAppWait(key, sessionId, displayId) ?: return
        finishAppWait(w)
    }

    private fun matchingAppWait(key: String, sessionId: Long, displayId: Int): AppWait? {
        val w = appWait ?: return null
        return w.takeIf { matchesWait(it, key, sessionId, displayId) }
    }

    private fun matchesWait(w: AppWait, key: String, sessionId: Long, displayId: Int): Boolean {
        val sameTarget = w.key == key && w.sessionId == sessionId
        return sameTarget && waitDisplayMatches(w, displayId) && placedKey != key
    }

    private fun waitDisplayMatches(w: AppWait, displayId: Int): Boolean =
        w.launchDisplayId == null || w.launchDisplayId == displayId

    /**
     * Runs [action] once [key] is placed on its display and has drawn:
     * settled (see [AppSettle]) after its next frame with a picture, or after [maxMs] at
     * the latest. While its launch is still queued/started the timeout defers
     * up to [AppWaitDeadline.hardDeadline], then falls back and shows anyway.
     * Lab6b: plain black frames do not count - a game woken from the
     * background draws them first, and the card opened solid black.
     */
    private fun whenAppShows(key: String, maxMs: Long, action: () -> Unit) {
        cancelAppWait()
        val launchDisplay = selectedSessionId?.let { appLaunches.pendingDisplayId(key, it) }
        val w = AppWait(key, selectedSessionId, launchDisplay, maxMs, action)
        appWait = w
        root.postDelayed(w, maxMs)
        if (placedKey == key) armAppWait(w)
    }

    private fun armAppWait(w: AppWait) {
        if (w.armed) return
        w.armed = true
        val now = SystemClock.uptimeMillis()
        w.placedAt = now
        if (w.deferred) {
            // Placed after the normal timeout was deferred: give the first frame
            // the normal settle window, still bounded by the hard deadline.
            root.removeCallbacks(w)
            val deadline = minOf(w.hardDeadline, now + w.maxMs)
            root.postDelayed(w, (deadline - now).coerceAtLeast(1L))
        }
        panel.onNextFrame = { awaitPicture(w) }
    }

    /**
     * Lab6b: on each new frame, throttled to avoid redundant GPU readbacks while waiting for a
     * picture. A frame that comes too soon, or during a look, is looked at afterwards: it may be
     * the app's last one for a while.
     */
    private fun awaitPicture(w: AppWait) {
        if (appWait !== w || w.framedAt > 0L) return
        panel.onNextFrame = { awaitPicture(w) }
        if (w.checking) {
            w.checkAgain = true
            return
        }
        schedulePictureCheck(w)
    }

    private fun schedulePictureCheck(w: AppWait) {
        val now = SystemClock.uptimeMillis()
        val tooSoon = if (w.lastPictureCheckAt > 0L) w.lastPictureCheckAt + PICTURE_POLL_MIN_MS - now else 0L
        if (tooSoon > 0L) {
            root.removeCallbacks(w.look)
            root.postDelayed(w.look, tooSoon)
            return
        }
        w.lastPictureCheckAt = now
        w.checking = true
        w.checkAgain = false
        panel.checkPicture { picture ->
            w.checking = false
            if (appWait !== w) return@checkPicture
            if (!picture) w.blackFrames++
            if (picture || w.key in blackApps) {
                w.black = !picture
                w.framedAt = now
                w.lookMs = SystemClock.uptimeMillis() - now
                panel.onNextFrame = null
                // The look took a moment of its own; the settling counts from the frame.
                val settle = appSettle.waitMs(w.key, w.sessionId, w.launchDisplayId, contentSpec, w.blackFrames)
                root.postDelayed(w, (now + settle - SystemClock.uptimeMillis()).coerceAtLeast(0L))
            } else if (w.checkAgain) {
                awaitPicture(w)
            }
        }
    }

    private fun cancelAppWait() {
        val w = appWait ?: return
        appWait = null
        root.removeCallbacks(w)
        root.removeCallbacks(w.look)
    }

    /**
     * Apps that only ever drew black the last time they opened (copy-protected video): waiting
     * the full time again would only hold the opening up. Looked at once more a little later:
     * a game that was only slow to load must not stay in here.
     */
    private val blackApps = HashSet<String>()

    private fun lookAgainLater(key: String) {
        root.postDelayed({
            if (key in blackApps && appWait == null && panel.isShowing(key)) {
                panel.checkPicture { picture -> if (picture && panel.isShowing(key)) blackApps -= key }
            }
        }, BLACK_LOOK_AGAIN_MS)
    }

    /** One wait for an app to show; runs its action once, from the frame path or the timeout. */
    private inner class AppWait(
        val key: String,
        val sessionId: Long?,
        var launchDisplayId: Int?,
        val maxMs: Long,
        private val action: () -> Unit
    ) : Runnable {
        val start = SystemClock.uptimeMillis()
        val hardDeadline = AppWaitDeadline.hardDeadline(start, maxMs)
        var armed = false
        var deferred = false
        var placedAt = 0L
        var framedAt = 0L
        var lastPictureCheckAt = 0L
        var lookMs = 0L
        var blackFrames = 0
        var checking = false
        var checkAgain = false
        var black = false
        val look = Runnable { awaitPicture(this) }

        override fun run() {
            if (appWait !== this) return
            val now = SystemClock.uptimeMillis()
            if (placedAt == 0L && placedKey != key && tryDefer(now)) return
            finishAppWait(this)
        }

        private fun tryDefer(now: Long): Boolean {
            val pendingDisplay = sessionId?.let { appLaunches.pendingDisplayId(key, it) }
            val launchPending = pendingDisplay != null &&
                (launchDisplayId == null || launchDisplayId == pendingDisplay)
            return when (AppWaitDeadline.decide(now, start, maxMs, placed = false, launchPending = launchPending)) {
                AppWaitDeadlineAction.DEFER -> {
                    markDeferred(now)
                    root.removeCallbacks(this)
                    root.postDelayed(this, (hardDeadline - now).coerceAtLeast(1L))
                    true
                }
                AppWaitDeadlineAction.SHOW_NOW, AppWaitDeadlineAction.SHOW_AT_HARD_LIMIT -> false
            }
        }

        private fun markDeferred(now: Long) {
            if (deferred) return
            deferred = true
            val phase = sessionId?.let { appLaunches.phase(key, it) }?.name?.lowercase() ?: "pending"
            trace?.invoke(
                "panel: $key launch still $phase after ${now - start} ms - holding the cover up to " +
                    "${hardDeadline - start} ms"
            )
        }

        fun runAction() = action()
    }

    private fun finishAppWait(w: AppWait) {
        if (appWait !== w) return
        appWait = null
        root.removeCallbacks(w)
        root.removeCallbacks(w.look)
        val key = w.key
        val start = w.start
        val placedAt = w.placedAt
        val framedAt = w.framedAt
        val blackFrames = w.blackFrames
        val ms = SystemClock.uptimeMillis() - start
        noteWaitOutcome(w, key, placedAt, framedAt, blackFrames)
        trace?.invoke(appWaitTrace(w, ms))
        notifyWaitOutcome(key, placedAt, framedAt, blackFrames, ms)
        w.runAction()
    }

    private fun noteWaitOutcome(w: AppWait, key: String, placedAt: Long, framedAt: Long, blackFrames: Int) {
        val placedBlack = placedAt > 0 && framedAt == 0L && blackFrames > 0
        if (placedBlack) blackApps += key
        else if (framedAt > 0 && !w.black) blackApps -= key
        if (key in blackApps) lookAgainLater(key)
        if (framedAt > 0 && !w.black) appSettle.shown(key, w.sessionId, w.launchDisplayId, contentSpec)
    }

    private fun notifyWaitOutcome(key: String, placedAt: Long, framedAt: Long, blackFrames: Int, ms: Long) {
        val neverDrew = placedAt > 0 && framedAt == 0L
        if (neverDrew && blackFrames == 0) drewNothing?.invoke(key)
        if (neverDrew && blackFrames >= BLACK_FRAME_LIMIT && ms >= BLACK_FRAME_MAX_MS) {
            drewOnlyBlack?.invoke(key)
        }
    }

    private fun appWaitTrace(w: AppWait, ms: Long): String {
        val key = w.key
        val start = w.start
        val placedAt = w.placedAt
        val framedAt = w.framedAt
        val blackFrames = w.blackFrames
        val black = if (blackFrames > 0) ", $blackFrames black frame(s) skipped" else ""
        return when {
            w.black -> "panel: $key shows after $ms ms, still black as last time"
            framedAt > 0 -> "panel: $key shows after $ms ms (placed after ${placedAt - start} ms, drew " +
                "${framedAt - placedAt} ms later, looked ${w.lookMs} ms$black)"
            blackFrames > 0 -> "panel: $key placed after ${placedAt - start} ms but drew only black " +
                "($blackFrames frames) - shown after $ms ms anyway"
            placedAt > 0 -> "panel: $key placed after ${placedAt - start} ms but drew nothing - shown after $ms " +
                "ms anyway"
            else -> "panel: $key not placed within $ms ms - shown anyway"
        }
    }

    // ---- Lab 2: transitions inside the open panel -------------------------------

    /**
     * Closing the shown app while others stay: the closed app's icon shrinks
     * away and its card shrinks a little and fades; [then] runs when it is
     * gone (the controller then shows the next app with [revealCard]). False
     * when it cannot run (the caller then does what it did before).
     */
    fun closeOut(key: String, onCancel: () -> Unit, then: () -> Unit): Boolean {
        val box = closeOutBox() ?: return false
        animateCloseOut(key, box, onCancel, then)
        return true
    }

    private fun closeOutBox(): Box? {
        if (!isShowing || hiding || zooming) return null
        return laidOutCard()
    }

    private fun animateCloseOut(key: String, box: Box, onCancel: () -> Unit, then: () -> Unit) {
        dropContentTransition()
        cancelFrameWait()
        cancelLayoutWait()
        closingOut = true
        val t = ContentTransition { settle ->
            cancelMorph()
            closingOut = false
            if (settle) settled()
            onCancel()
        }
        current = t
        fade(bubbleFrame, 0f, CLOSE_OUT_FRAME_FADE_MS)
        rowItems[key]?.let {
            it.animate().cancel()
            it.animate().scaleX(0f).scaleY(0f).alpha(0f)
                .setDuration(look.anim.durationMillis(CLOSE_ICON_MS))
                .setStartDelay(look.anim.delayMillis(0L))
                .setInterpolator(EXIT).start()
        }
        val base = card.alpha
        morph(MorphPlan(currentCard(), CardMorph.toBox(box, CardMorph.centred(box, CLOSE_OUT_TO)), null,
            CLOSE_OUT_MS, EXIT, 0L),
            frame = { p -> card.alpha = base * (1f - p) },
            done = {
                if (current === t) current = null
                closingOut = false
                then()
            })
    }

    /**
     * After [closeOut]: the next app's card (already set with [showApp]) fades
     * in and grows the last bit to its place once its first frame is in, or
     * after [REVEAL_WAIT_MS] at the latest.
     */
    fun revealCard() {
        if (!isShowing || hiding) return
        dropContentTransition()
        // showApp saw the faded card and queued growFromRow's open-out-of-the-row;
        // this reveal replaces it (or the card opened a second time once the app
        // drew), so it also lifts a cover the way that wait would have.
        cancelAppWait()
        cancelMorph()
        listOf(card, bubbleFrame, manageBar).forEach { it.animate().cancel() }
        card.alpha = 0f; bubbleFrame.alpha = 0f; manageBar.alpha = 0f
        val t = ContentTransition { settle ->
            cancelFrameWait()
            cancelLayoutWait()
            cancelMorph()
            if (settle) settled()
        }
        current = t
        whenCardLaidOut { box ->
            if (current !== t) return@whenCardLaidOut
            if (box == null) {
                uncover()
                t.end(true)
                return@whenCardLaidOut
            }
            val from = CardMorph.toBox(box, CardMorph.centred(box, REVEAL_FROM))
            applyCard(from)
            round(cardRadius)
            afterFirstFrame(REVEAL_WAIT_MS) {
                if (current !== t) return@afterFirstFrame
                uncover()
                morph(MorphPlan(from, CardTransform.IDENTITY, null, REVEAL_MS, CALM, 0L),
                    frame = { p ->
                        card.alpha = p
                        bubbleFrame.alpha = p
                        round(cardRadius)
                    },
                    done = {
                        if (current === t) current = null
                        settled()
                    })
            }
        }
    }

    /** Captures a still of the outgoing panel (live app or picker) for an Iris Reveal transition. */
    private fun captureCurrentContent(wasPicker: Boolean): Bitmap? {
        // TextureView snapshots omit the parent view's rotation.
        if (!wasPicker) return capturePanelContent()
        return capturePickerContent()
    }

    private fun capturePanelContent(): Bitmap? =
        if (panel.rotation == 0f) panel.snapshot() else null

    private fun capturePickerContent(): Bitmap? {
        val w = picker.width
        val h = picker.height
        if (w <= 0 || h <= 0) return null
        return try {
            // Half size like the app still: the transition scales it to the card.
            createBitmap(maxOf(1, w / 2), maxOf(1, h / 2)).also { bmp ->
                picker.draw(Canvas(bmp).apply { scale(SHOT_SCALE_FACTOR, SHOT_SCALE_FACTOR) })
            }
        } catch (_: Throwable) {
            null
        }
    }

    /** The state of one iris reveal: its mask, its animation and how it ends. */
    private inner class IrisRevealState(
        val mask: IrisMaskView,
        val shot: Bitmap,
        val targetKey: String
    ) {
        var anim: ValueAnimator? = null
        var startPost: Runnable? = null
        lateinit var transition: ContentTransition

        fun clear() {
            cancelFrameWait()
            startPost?.let { root.removeCallbacks(it) }
            startPost = null
            anim?.let { anim = null; it.cancel() }
            (mask.parent as? ViewGroup)?.removeView(mask)
            if (!shot.isRecycled) {
                if (root.isAttachedToWindow) root.post { if (!shot.isRecycled) shot.recycle() }
                else shot.recycle()
            }
        }

        fun begin() {
            if (current !== transition) return
            val cw = content.width.toFloat()
            val ch = content.height.toFloat()
            val duration = look.anim.durationMillis(IRIS_SWITCH_MS)
            if (cw <= 0f || ch <= 0f || duration <= 0L) {
                transition.end(false)
            } else {
                // Recompute origin after layout so S/M/L or orientation changes anchor cleanly at the arrow tip.
                val (ox, oy) = irisOrigin(targetKey, cw, ch)
                mask.setOrigin(ox, oy)
                val maxR = CardMorph.irisMaxRadius(cw, ch, ox, oy) + ctx.dpF(IRIS_RADIUS_PAD_DP)
                val a = ValueAnimator.ofFloat(0f, maxR).setDuration(duration)
                a.interpolator = EMPHASIZED_DECEL
                a.addUpdateListener { va -> mask.setRadius(va.animatedValue as Float) }
                a.addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        if (anim === animation) anim = null
                        transition.end(false)
                    }
                })
                anim = a
                a.start()
            }
        }
    }

    private fun irisOrigin(targetKey: String, cw: Float, ch: Float): Pair<Float, Float> {
        val item = rowItems[targetKey]
        val ox = if (alignRight) cw + ctx.dpF(IRIS_TIP_OFFSET_DP) else -ctx.dpF(IRIS_TIP_OFFSET_DP)
        val oy = if (item != null && item.height > 0) {
            (itemCentreY(item) - card.top).toFloat().coerceIn(0f, ch)
        } else {
            ch / 2f
        }
        return ox to oy
    }

    /**
     * Circular Iris Reveal sweeping out from [targetKey]'s arrow tip across the card.
     * Draws the outgoing [shot] above the live incoming view (so live TextureView stays 1:1
     * unclipped) while punching an expanding circular opening outward from the pointer.
     */
    private fun irisReveal(shot: Bitmap, targetKey: String, waitForFirstFrame: Boolean) {
        val (initX, initY) =
            irisOrigin(targetKey, content.width.toFloat().coerceAtLeast(1f), content.height.toFloat().coerceAtLeast(1f))
        val mask = IrisMaskView(ctx, shot, initX, initY, palette.of(ColorKey.FRAME))
        content.addView(
            mask, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        val iris = IrisRevealState(mask, shot, targetKey)
        val t = ContentTransition { _ -> iris.clear() }
        current = t
        iris.transition = t
        if (waitForFirstFrame) {
            afterFirstFrame(SWITCH_WAIT_MS) { iris.begin() }
        } else {
            val r = Runnable {
                iris.startPost = null
                iris.begin()
            }
            iris.startPost = r
            root.post(r)
        }
    }

    /** Gentle cross-fade + micro-scale when switching from the picker or between apps of different sizes. */
    private fun fadeInContent() {
        var anim: ValueAnimator? = null
        val t = ContentTransition { _ ->
            cancelFrameWait()
            anim?.let { anim = null; it.cancel() }
            panel.alpha = 1f
            panel.scaleX = 1f
            panel.scaleY = 1f
        }
        current = t
        panel.alpha = 0f
        panel.scaleX = CONTENT_SWITCH_START_SCALE
        panel.scaleY = CONTENT_SWITCH_START_SCALE
        afterFirstFrame(SWITCH_WAIT_MS) {
            if (current !== t) return@afterFirstFrame
            val duration = look.anim.durationMillis(CONTENT_SWITCH_MS)
            if (duration <= 0L) {
                t.end(false)
                return@afterFirstFrame
            }
            val a = ValueAnimator.ofFloat(0f, 1f).setDuration(duration)
            a.interpolator = EMPHASIZED_DECEL
            a.addUpdateListener { va ->
                val p = va.animatedValue as Float
                panel.alpha = p
                val s = CONTENT_SWITCH_START_SCALE + CONTENT_SWITCH_SCALE_SPAN * p
                panel.scaleX = s
                panel.scaleY = s
            }
            a.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (anim === animation) anim = null
                    t.end(false)
                }
            })
            anim = a
            a.start()
        }
    }

    /** The open panel is at rest: no card transition, card in its place and fully shown. */
    private fun contentSettled(): Boolean =
        isShowing && !hiding && !zooming && !closingOut && morphSpring == null && morphCalm == null &&
            layoutWait == null && card.alpha >= 1f && card.scaleX == 1f && card.scaleY == 1f &&
            card.translationX == 0f && card.translationY == 0f && laidOutCard() != null

    private fun caretSettled(): Boolean =
        isShowing && !hiding && bubbleFrame.alpha >= SHOWN_ALPHA_THRESHOLD && bubbleFrame.width > 0

    /**
     * Runs [action] once: on the panel's next first frame (posted) or after
     * [maxMs], whichever comes first. A cover's own first-frame callback still runs.
     */
    private fun afterFirstFrame(maxMs: Long, action: () -> Unit) {
        cancelFrameWait()
        val run = object : Runnable {
            override fun run() {
                if (frameWait !== this) return
                cancelFrameWait()
                action()
            }
        }
        frameWait = run
        val earlier = panel.onFirstFrame
        val wrapper: () -> Unit = {
            earlier?.invoke()
            root.post(run)
        }
        frameWaitWrapper = wrapper
        panel.onFirstFrame = wrapper
        root.postDelayed(run, maxMs)
    }

    private fun cancelFrameWait() {
        val r = frameWait ?: return
        frameWait = null
        root.removeCallbacks(r)
        // Take this wait's first-frame wrapper back, but only while it is still the
        // installed one: a cancelCoverTimers() in between already cleared it and must
        // not be undone by re-installing a stale callback.
        val wrapper = frameWaitWrapper
        frameWaitWrapper = null
        if (wrapper != null && panel.onFirstFrame === wrapper) panel.onFirstFrame = null
    }

    /** Ends the panel transition at once, card shown in its place (the content changes now). */
    private fun finishContentTransition() {
        current?.end(true)
    }

    /** Stops the panel transition where it is (another transition takes the card). */
    private fun dropContentTransition() {
        current?.end(false)
    }

    /** One transition inside the panel; [cleanup] runs once (settle = show the card in its place). */
    private inner class ContentTransition(private val cleanup: (settle: Boolean) -> Unit) {
        private var ended = false

        fun end(settle: Boolean) {
            if (ended) return
            ended = true
            if (current === this) current = null
            cleanup(settle)
        }
    }

    /** Lab 8d: shows the restart tile while the shown app seems stuck; tints the bubble frame too. */
    fun setRestartVisible(visible: Boolean) {
        bubbleFrame.setStalled(visible)
        val v = if (visible) View.VISIBLE else View.GONE
        if (restartBtn.visibility != v) {
            restartBtn.visibility = v
            // The tile takes part in the layout, so the close button has to be placed
            // again or it stays clipped off the screen while an app hangs.
            if (isShowing) layoutAll()
        }
    }

    /** Flashes the panel white for a moment (screenshot feedback). */
    fun flashContent() {
        flash.animate().cancel()
        (flash.parent as? ViewGroup)?.removeView(flash)
        content.addView(
            flash,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        flash.alpha = FLASH_PEAK_ALPHA
        flash.animate().alpha(0f).setDuration(look.anim.durationMillis(FLASH_FADE_MS)).withEndAction {
            (flash.parent as? ViewGroup)?.removeView(flash)
        }.start()
    }

    /** The icon, texts and kind (TILE_*) of one dock button. */
    private data class DockTile(val iconRes: Int, val labelRes: Int, val descRes: Int, val kind: Int)

    /**
     * One labeled action column of the Concept B bottom dock (icon zone + 1-word label below).
     * Close and Restart get a soft tinted circular icon badge for clear visual separation.
     */
    private fun dockAction(tile: DockTile, cornerBadge: View? = null, onTap: () -> Unit): LinearLayout {
        val rippleMask = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = ctx.dpF(DOCK_ACTION_CORNER_DP)
        }
        val ripple = RippleDrawable(ColorStateList.valueOf(palette.ripple), null, rippleMask)
        val hasCircleBadge = tile.kind == TILE_CLOSE || tile.kind == TILE_STALLED
        val badgeBg = dockBadgeBackground(hasCircleBadge, tile.kind)
        val iconSizePx = if (hasCircleBadge) ctx.dp(BADGE_ICON_SIZE_DP) else ctx.dp(DOCK_ICON_SIZE_DP)
        val iconView = buildDockIcon(tile.iconRes, tile.kind)
        val iconZone = buildDockIconZone(iconView, iconSizePx, badgeBg, cornerBadge)
        val labelView = buildDockLabel(tile.labelRes, tile.kind)
        val col = buildDockColumn(tile.descRes, iconZone, labelView, ripple, onTap)
        dockActions += DockAction(col, iconView, labelView, badgeBg, ripple, tile.kind)
        return col
    }

    private fun dockBadgeBackground(hasCircleBadge: Boolean, kind: Int): GradientDrawable? {
        if (!hasCircleBadge) return null
        val dockBg = palette.of(ColorKey.TILE)
        val closeColor = palette.of(ColorKey.CLOSE)
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(
                if (kind == TILE_CLOSE) blend(dockBg, closeColor, TILE_BADGE_TINT_FRACTION)
                else blend(dockBg, palette.stalled, TILE_BADGE_TINT_FRACTION)
            )
        }
    }

    private fun buildDockIcon(iconRes: Int, kind: Int): ImageView =
        ImageView(ctx).apply {
            setImageResource(iconRes)
            setColorFilter(
                when (kind) {
                    TILE_CLOSE -> palette.of(ColorKey.CLOSE)
                    TILE_STALLED -> palette.stalled
                    else -> palette.of(ColorKey.ACTION_ICONS)
                }
            )
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

    private fun buildDockIconZone(
        iconView: ImageView,
        iconSizePx: Int,
        badgeBg: GradientDrawable?,
        cornerBadge: View?
    ): FrameLayout =
        FrameLayout(ctx).apply {
            if (badgeBg != null) {
                val circle = FrameLayout(ctx).apply {
                    background = badgeBg
                    addView(iconView, FrameLayout.LayoutParams(iconSizePx, iconSizePx, Gravity.CENTER))
                }
                addView(
                    circle,
                    FrameLayout.LayoutParams(
                        ctx.dp(BADGE_CIRCLE_SIZE_DP), ctx.dp(BADGE_CIRCLE_SIZE_DP), Gravity.CENTER
                    )
                )
            } else {
                addView(iconView, FrameLayout.LayoutParams(iconSizePx, iconSizePx, Gravity.CENTER))
            }
            if (cornerBadge != null) {
                addView(cornerBadge, FrameLayout.LayoutParams(
                    ctx.dp(CORNER_BADGE_SIZE_DP), ctx.dp(CORNER_BADGE_SIZE_DP), Gravity.TOP or Gravity.END
                ).apply {
                    topMargin = ctx.dp(2)
                    marginEnd = ctx.dp(CORNER_BADGE_MARGIN_END_DP)
                })
            }
        }

    private fun buildDockLabel(shortLabelRes: Int, kind: Int): TextView =
        TextView(ctx).apply {
            setText(shortLabelRes)
            // Follows the font-size setting up to 1.3x; the dock's columns are fixed.
            setCappedSpSize(DOCK_LABEL_SP)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            includeFontPadding = false
            setTextColor(
                if (kind == TILE_STALLED) palette.stalled
                else withAlpha(palette.of(ColorKey.ACTION_LABELS), MUTED_LABEL_ALPHA)
            )
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

    private fun buildDockColumn(
        descRes: Int,
        iconZone: FrameLayout,
        labelView: TextView,
        ripple: RippleDrawable,
        onTap: () -> Unit
    ): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = ripple
            isClickable = true
            isFocusable = true
            contentDescription = ctx.getString(descRes)
            tooltipText = contentDescription
            addView(
                iconZone,
                LinearLayout.LayoutParams(ctx.dp(DOCK_ICON_ZONE_WIDTH_DP), ctx.dp(DOCK_ICON_ZONE_HEIGHT_DP))
            )
            addView(labelView, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = ctx.dp(DOCK_LABEL_TOP_MARGIN_DP)
            })
            setOnClickListener {
                LookAndroid.tick(this, look)
                onTap()
            }
        }


    // ---- layout -------------------------------------------------------------

    @SuppressLint("RtlHardcoded")
    private fun layoutAll() {
        val w = root.width
        val h = root.height
        if (w == 0 || h == 0) return
        val insets = systemInsets()
        val leftInset = insets.left
        val topInset = insets.top
        val rightInset = insets.right
        val bottomInset = insets.bottom
        barShape.onRight = alignRight
        val sidebar = layoutSidebar(h, leftInset, topInset, rightInset, bottomInset)
        // The card fills the room beside the bar, centred in its height.
        val g = layoutCardBox(w, h, insets)
        layoutCardFrame(g)
        layoutDock(g, sidebar.rowTop, sidebar.rowH)
        row.post { placeCaret() }
    }

    private data class SidebarGeom(val rowTop: Int, val rowH: Int)

    @SuppressLint("RtlHardcoded")
    private fun layoutSidebar(
        h: Int, leftInset: Int, topInset: Int, rightInset: Int, bottomInset: Int
    ): SidebarGeom {
        // Lab 8: the bar stands in the screen edge, centred on the handle.
        // Cap row height when tight (e.g., phone landscape or large font scale)
        // so the settings button below always stays inside the usable screen.
        val minTop = topInset + ctx.dp(SIDEBAR_TOP_PAD_DP)
        val maxRowBottom = h - bottomInset - ctx.dp(SIDEBAR_BOTTOM_PAD_DP) - gearGap - gearSize + sideFlare.toInt()
        val maxRowH = maxOf(rowPad * 2 + plusTouchSize, maxRowBottom - minTop)
        rowList.measure(
            View.MeasureSpec.makeMeasureSpec(sideBarW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val naturalRowH = rowList.measuredHeight + rowPad * 2
        val capped = naturalRowH > maxRowH
        row.clipChildren = capped
        val rowH = minOf(naturalRowH, maxRowH)
        val desiredScrollH = if (capped) maxOf(
            plusTouchSize, maxRowH - rowPad * 2
        ) else FrameLayout.LayoutParams.WRAP_CONTENT
        updateRowScrollHeight(desiredScrollH)
        val maxTop = maxRowBottom - rowH
        val anchor = if (anchorY > 0) anchorY else h / 2
        val rowTop = (anchor - rowH / 2).coerceIn(minTop, maxOf(minTop, maxTop))
        val edgeGravity = Gravity.TOP or (if (alignRight) Gravity.RIGHT else Gravity.LEFT)
        val geom = SidebarGeom(rowTop, rowH)
        placeSidebarRow(geom, capped, edgeGravity, leftInset, rightInset)
        placeSidebarDrop(bottomInset, h)
        placeSidebarGear(rowTop, rowH, edgeGravity, leftInset, rightInset)
        return geom
    }

    private fun updateRowScrollHeight(desiredScrollH: Int) {
        (rowScroll.layoutParams as FrameLayout.LayoutParams).let { slp ->
            if (slp.height == desiredScrollH) return
            slp.height = desiredScrollH
            rowScroll.layoutParams = slp
        }
    }

    @SuppressLint("RtlHardcoded")
    private fun placeSidebarRow(
        geom: SidebarGeom, capped: Boolean, edgeGravity: Int, leftInset: Int, rightInset: Int
    ) {
        (row.layoutParams as FrameLayout.LayoutParams).apply {
            height = if (capped) geom.rowH else FrameLayout.LayoutParams.WRAP_CONTENT
            gravity = edgeGravity
            topMargin = geom.rowTop
            leftMargin = if (alignRight) 0 else leftInset
            rightMargin = if (alignRight) rightInset else 0
            row.layoutParams = this
        }
    }

    private fun placeSidebarDrop(bottomInset: Int, h: Int) {
        (drop.layoutParams as FrameLayout.LayoutParams).apply {
            val dropH = drop.applyBottomInset(bottomInset, h)
            if (height != dropH || bottomMargin != 0) {
                height = dropH
                bottomMargin = 0
                drop.layoutParams = this
            }
        }
    }

    @SuppressLint("RtlHardcoded")
    private fun placeSidebarGear(
        rowTop: Int, rowH: Int, edgeGravity: Int, leftInset: Int, rightInset: Int
    ) {
        val gearInset = (sideBarW - gearSize) / 2
        val gearVisualOffset = (gearSize - gearVisualSize) / 2
        (gear.layoutParams as FrameLayout.LayoutParams).apply {
            gravity = edgeGravity
            topMargin = rowTop + rowH - sideFlare.toInt() + gearGap - gearVisualOffset
            leftMargin = if (alignRight) 0 else leftInset + gearInset
            rightMargin = if (alignRight) rightInset + gearInset else 0
            gear.layoutParams = this
        }
    }

    private data class CardLayout(
        val left: Int, val top: Int, val width: Int, val height: Int,
        val hasPill: Boolean, val leftLimit: Int, val rightLimit: Int
    )

    private data class CardSize(val width: Int, val height: Int, val pillSpace: Int, val hasPill: Boolean)

    @SuppressLint("RtlHardcoded")
    private fun layoutCardBox(w: Int, h: Int, insets: Rect): CardLayout {
        val leftLimit = insets.left
        val rightLimit = w - insets.right
        val topInset = insets.top
        val bottomInset = insets.bottom
        val usableW = maxOf(1, rightLimit - leftLimit)
        val cardTopMin = topInset + ctx.dp(CARD_EDGE_MARGIN_DP)
        val areaW = maxOf(1, usableW - side - sideBarW - panelGap)
        val areaH = (h - bottomInset - ctx.dp(CARD_EDGE_MARGIN_DP)) - cardTopMin
        val spec = contentSpec
        val scale = activePanelSize.fraction
        val maxW = maxOf(1, (areaW * scale).toInt())
        val size = layoutCardContent(spec, maxW, areaH, scale, rotateVideo && h > w)
        val groupH = size.height + size.pillSpace
        val cardTop = cardTopMin + (areaH - groupH).coerceAtLeast(0) / 2
        // N1: panel sits exactly panelGap (8 dp) from the sidebar on either edge;
        // `side` only pads the opposite outer screen edge.
        val cardLeft = if (alignRight) rightLimit - sideBarW - panelGap - size.width
        else leftLimit + sideBarW + panelGap
        (card.layoutParams as FrameLayout.LayoutParams).apply {
            width = size.width
            height = size.height
            leftMargin = cardLeft
            topMargin = cardTop
            gravity = Gravity.TOP or Gravity.LEFT
            card.layoutParams = this
        }
        return CardLayout(cardLeft, cardTop, size.width, size.height, size.hasPill, leftLimit, rightLimit)
    }

    private fun layoutCardContent(
        spec: DisplaySpec?, maxW: Int, areaH: Int, scale: Float, isTall: Boolean
    ): CardSize {
        val hasPill = spec != null
        val pillSpace = if (hasPill) barH + pillGap else 0
        return if (spec == null) layoutPickerCard(maxW, areaH, scale, pillSpace)
        else layoutAppCard(spec, maxW, maxOf(1, ((areaH - pillSpace) * scale).toInt()), pillSpace, isTall)
    }

    private fun layoutPickerCard(maxW: Int, areaH: Int, scale: Float, pillSpace: Int): CardSize {
        val cardW = minOf(maxW, ctx.dp(CARD_MAX_WIDTH_DP))
        val cardH = maxOf(1, (areaH * scale).toInt())
        (content.layoutParams as LinearLayout.LayoutParams).apply {
            width = LinearLayout.LayoutParams.MATCH_PARENT
            height = 0
            weight = 1f
            content.layoutParams = this
        }
        return CardSize(cardW, cardH, pillSpace, false)
    }

    private fun layoutAppCard(
        spec: DisplaySpec, maxW: Int, maxH: Int, pillSpace: Int, isTall: Boolean
    ): CardSize {
        val rect = VideoLayout.fit(spec, maxW, maxH, isTall)
        // Rotate the child, not just its texture: FrameLayout delivers inverse-mapped
        // pointers (including multitouch) before AppPanelView scales to display pixels.
        panel.rotation = if (rect.turned) PANEL_ROTATED_DEGREES else 0f
        if (panel.parent === content) {
            val lp = panel.layoutParams as FrameLayout.LayoutParams
            if (lp.width != rect.childWidth || lp.height != rect.childHeight || lp.gravity != Gravity.CENTER) {
                lp.width = rect.childWidth
                lp.height = rect.childHeight
                lp.gravity = Gravity.CENTER
                panel.layoutParams = lp
            }
        }
        val cardW = rect.width
        val cardH = rect.height
        (content.layoutParams as LinearLayout.LayoutParams).apply {
            width = rect.width
            height = rect.height
            weight = 0f
            gravity = Gravity.CENTER_HORIZONTAL
            content.layoutParams = this
        }
        return CardSize(cardW, cardH, pillSpace, true)
    }

    @SuppressLint("RtlHardcoded")
    private fun layoutCardFrame(g: CardLayout) {
        // Lab: every transition scales the card from its top-left corner (see CardMorph).
        card.pivotX = 0f
        card.pivotY = 0f
        val pad = bubbleFrame.padPx
        val frameLeft = if (alignRight) g.left - pad else g.left - panelGap - pad
        val frameTop = g.top - pad
        (bubbleFrame.layoutParams as FrameLayout.LayoutParams).apply {
            width = g.width + panelGap + 2 * pad
            height = g.height + 2 * pad
            leftMargin = frameLeft
            topMargin = frameTop
            gravity = Gravity.TOP or Gravity.LEFT
            bubbleFrame.layoutParams = this
        }
        bubbleFrame.pivotX = (g.left - frameLeft).toFloat()
        bubbleFrame.pivotY = (g.top - frameTop).toFloat()
        bubbleFrame.configure(FrameConfig(
            cardWidth = g.width,
            cardHeight = g.height,
            tipLength = panelGap,
            alignRight = alignRight,
            cornerRadiusPx = if (morphSpring == null && morphCalm == null && !zooming) cardRadius else card.radius,
            showTip = selected != null && morphCalm == null && morphSpring == null
        ))
    }

    private data class DockGeometry(
        val visibleCols: List<View>,
        val dividerSpace: Int,
        val itemsPad: Int,
        val hPad: Int,
        val freePillStart: Int,
        val freePillEnd: Int,
        val maxPillWidth: Int,
        val scaleCol: Float
    )

    private fun layoutDock(g: CardLayout, rowTop: Int, rowH: Int) {
        applyDockLayout(g, computeDockGeometry(g, rowTop, rowH))
    }

    private fun columnBaseW(col: View): Int = when (col) {
        awakeSwitch -> ctx.dp(AWAKE_COL_WIDTH_DP)
        closeBtn -> dockCloseColW
        else -> dockColW
    }

    private fun minColumnW(col: View): Int = minOf(
        ctx.dp(DOCK_MIN_COL_WIDTH_DP),
        if (col == awakeSwitch) ctx.dp(AWAKE_COL_WIDTH_DP) else if (col == closeBtn) dockCloseColW else dockColW
    )

    private fun computeDockGeometry(g: CardLayout, rowTop: Int, rowH: Int): DockGeometry {
        // Narrow phones (< 399 dp): the wider columns give up their extra width first; below
        // 48 dp per column the dock scrolls rather than shrinking its touch targets.
        val visibleCols: List<View> = listOf(
            restartBtn, fullScreenBtn, backgroundBtn, awakeSwitch, screenshotBtn, appBtn, closeBtn
        ).filter { it.isVisible }
        val dividerSpace = ctx.dp(DOCK_DIVIDER_SPACE_DP) * dockDividers.size
        // The columns are sized against the STANDARD side padding (as before 1.6.4);
        // DockFit below may then give that padding up on narrow phones.
        val itemsPad = manageItems.paddingLeft + manageItems.paddingRight
        val hPad = 2 * dockBarPad + itemsPad
        val naturalColsW = visibleCols.sumOf { col -> columnBaseW(col) }
        // 1.7.0: the bar stays beside the sidebar's column, except when it does not fit
        // there (a 360 dp phone, a large display or text size: Close was cut off) and the
        // column stands higher or lower than the bar - then it may use the whole width.
        val pillTop = g.top + g.height + pillGap
        val columnBottom = rowTop + rowH - sideFlare.toInt() + gearGap + gearSize
        val clearOfColumn = pillTop >= columnBottom + ctx.dp(DOCK_CLEAR_GAP_DP) ||
            pillTop + barH <= rowTop - ctx.dp(DOCK_CLEAR_GAP_DP)
        val narrowW = g.rightLimit - g.leftLimit - side - sideBarW - panelGap
        // The least the bar needs: every column at the 48 dp floor and DockFit's tight padding.
        val leastW = visibleCols.sumOf { col -> minColumnW(col) } + dividerSpace + itemsPad + 2 * ctx.dp(2)
        val wide = g.hasPill && clearOfColumn && leastW > narrowW
        val freePillStart = if (alignRight || wide) g.leftLimit + side else g.leftLimit + sideBarW + panelGap
        val freePillEnd = if (alignRight && !wide) g.rightLimit - sideBarW - panelGap else g.rightLimit - side
        val maxPillWidth = maxOf(1, freePillEnd - freePillStart)
        val availForCols = (maxPillWidth - hPad - dividerSpace).coerceAtLeast(1)
        val scaleCol = if (naturalColsW > availForCols) availForCols.toFloat() / naturalColsW else 1f
        return DockGeometry(
            visibleCols, dividerSpace, itemsPad, hPad, freePillStart, freePillEnd, maxPillWidth, scaleCol
        )
    }

    private fun applyDockLayout(g: CardLayout, span: DockGeometry) {
        val minColW = ctx.dp(DOCK_MIN_COL_WIDTH_DP)
        var colsW = 0
        span.visibleCols.forEach { col ->
            val baseW = columnBaseW(col)
            val targetW = if (span.scaleCol < 1f) maxOf(minOf(baseW, minColW), (baseW * span.scaleCol).toInt())
            else baseW
            colsW += targetW
            updateDockColumnWidth(col, targetW)
        }
        val sidePad = DockFit.sidePadding(
            colsW + span.dividerSpace + span.itemsPad, span.maxPillWidth, dockBarPad, ctx.dp(2)
        )
        if (manageBar.paddingLeft != sidePad) manageBar.setPadding(sidePad, 0, sidePad, 0)
        manageBar.measure(
            View.MeasureSpec.makeMeasureSpec(span.maxPillWidth, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(barH, View.MeasureSpec.EXACTLY)
        )
        if (g.hasPill) placeManageBar(g, span)
    }

    private fun updateDockColumnWidth(col: View, targetW: Int) {
        val lp = col.layoutParams as? LinearLayout.LayoutParams
        if (lp != null && lp.width != targetW) {
            lp.width = targetW
            col.layoutParams = lp
        }
    }

    @SuppressLint("RtlHardcoded")
    private fun placeManageBar(g: CardLayout, span: DockGeometry) {
        (manageBar.layoutParams as FrameLayout.LayoutParams).apply {
            width = manageBar.measuredWidth.coerceAtMost(span.maxPillWidth)
            height = barH
            gravity = Gravity.TOP or Gravity.LEFT
            leftMargin = (g.left + (g.width - width) / 2).coerceIn(
                span.freePillStart,
                maxOf(span.freePillStart, span.freePillEnd - width)
            )
            topMargin = g.top + g.height + pillGap
            manageBar.layoutParams = this
        }
    }

    private fun rectHorizontalMoved(l: Int, r: Int, ol: Int, or: Int): Boolean = l != ol || r != or

    private fun rectVerticalMoved(t: Int, b: Int, ot: Int, ob: Int): Boolean = t != ot || b != ob

    private fun placeCaret() {
        val targetLocalY = caretTargetLocalY() ?: return
        val animate = animateCaretNext
        animateCaretNext = false
        if (caretHeld(targetLocalY, animate)) return
        applyCaretTarget(targetLocalY, animate)
    }

    private fun caretTargetLocalY(): Float? {
        val item = rowItems[selected]
        if (item == null || item.height == 0 || bubbleFrame.height == 0) return null
        return bubbleFrame.clampTipY((itemCentreY(item) - bubbleFrame.top).toFloat())
    }

    private fun caretHeld(targetLocalY: Float, animate: Boolean): Boolean {
        if (tipAnim?.isRunning == true && targetLocalY == tipTargetY) return true
        return targetLocalY == bubbleFrame.tipY && !animate
    }

    private fun applyCaretTarget(targetLocalY: Float, animate: Boolean) {
        val startY = if (bubbleFrame.tipY > 0f) bubbleFrame.tipY else targetLocalY
        tipAnim?.cancel()
        tipAnim = null
        tipTargetY = targetLocalY
        if (animate && startY != targetLocalY && !animationsDisabled()) {
            tipAnim = ObjectAnimator.ofFloat(bubbleFrame, BubbleFrameView.TIP_Y, startY, targetLocalY).apply {
                duration = look.anim.durationMillis(CARET_MS)
                interpolator = EMPHASIZED_DECEL
                start()
            }
        } else {
            bubbleFrame.tipY = targetLocalY
        }
    }

    private fun systemInsets(): Rect {
        if (hasWindowInsets) return Rect(insetLeft, insetTop, insetRight, insetBottom)
        return systemInsetsFrom(root.rootWindowInsets)
    }

    private fun systemInsetsFrom(wi: android.view.WindowInsets?): Rect {
        if (wi == null) return Rect(
            0, ctx.dp(INSET_TOP_DEFAULT_DP), 0, ctx.dp(INSET_BOTTOM_DEFAULT_DP)
        )
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val i = wi.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            Rect(i.left, i.top, i.right, i.bottom)
        } else {
            @Suppress("DEPRECATION")
            Rect(wi.stableInsetLeft, wi.stableInsetTop, wi.stableInsetRight, wi.stableInsetBottom)
        }
    }


    // ---- row items ------------------------------------------------------------

    private fun addRowItem(key: String, view: View) {
        val previousKey = rowItems.keys.lastOrNull()
        val index = rowList.childCount
        rowItems[key] = view
        val lp = if (view is SidebarAppView) {
            LinearLayout.LayoutParams(sideBarW, view.heightPx())
        } else {
            LinearLayout.LayoutParams(plusTouchSize, plusTouchSize)
        }
        lp.topMargin = BubbleRow.topMargin(index, previousKey, rowGap)
        rowList.addView(view, lp)
    }

    /** Lab 8: the app in its ring (see [SidebarAppView]). */
    private fun appBubble(s: BubbleSession): View {
        val v = SidebarAppView(
            ctx,
            s.icon,
            ctx.getString(R.string.bubble_running_desc, s.label),
            appName = s.label
        )
        v.applyLook(look, palette)
        attachDrag(v, s.pkg)
        // The same move without a drag, for TalkBack.
        ViewCompat.addAccessibilityAction(v, ctx.getString(R.string.bubble_move_up)) { _, _ -> moveRowItem(s.pkg, -1) }
        ViewCompat.addAccessibilityAction(v, ctx.getString(R.string.bubble_move_down)) { _, _ -> moveRowItem(s.pkg, 1) }
        return v
    }

    private fun plusBubble(): View {
        val circleBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
        }
        val inset = (plusTouchSize - plusSize) / 2
        val ripple = RippleDrawable(
            ColorStateList.valueOf(palette.ripple),
            InsetDrawable(circleBg, inset),
            null
        )
        return FrameLayout(ctx).apply {
            background = ripple
            isClickable = true
            isFocusable = true
            contentDescription = ctx.getString(R.string.bubble_add_app)
            tooltipText = contentDescription
            addView(ImageView(ctx).apply {
                setImageResource(R.drawable.ic_add)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, FrameLayout.LayoutParams(ctx.dp(PLUS_GLYPH_SIZE_DP), ctx.dp(PLUS_GLYPH_SIZE_DP), Gravity.CENTER))
            stylePlus(this)
            setOnClickListener {
                LookAndroid.tick(this, look)
                listener.onPlusTap()
            }
        }
    }

    // ---- drag a row bubble: along the row to move it, or to the "full screen" target ----

    private fun rowApps(): List<String> = rowItems.keys.filter { it != PLUS }

    private fun rowHeights(): Map<String, Int> = rowItems.mapValues { (_, v) -> v.height }

    /** How far every item moves when [key] goes to place [index]. */
    private fun rowShifts(key: String, index: Int): Map<String, Int> {
        val apps = rowApps()
        val heights = rowHeights()
        val now = BubbleRow.tops(heights, BubbleRow.order(apps), rowGap)
        val then = BubbleRow.tops(heights, BubbleRow.order(BubbleRow.moved(apps, key, index)), rowGap)
        return now.mapValues { (k, top) -> (then[k] ?: top) - top }
    }

    /** While [key] is dragged: the other apps make room for it at place [index]. */
    private fun previewRowMove(key: String, index: Int) {
        rowShifts(key, index).forEach { (k, dy) ->
            val v = rowItems[k] ?: return@forEach
            if (k == key) return@forEach
            v.animate().cancel()
            if (animationsDisabled()) v.translationY = dy.toFloat()
            else v.animate().translationY(dy.toFloat())
                .setDuration(look.anim.durationMillis(ROW_MOVE_MS))
                .setStartDelay(0L).setInterpolator(CALM).start()
        }
    }

    /**
     * Puts the views in the new order. Each keeps its place on the screen (the shift is
     * taken out of its translation) and slides the rest of the way. Returns how far
     * [key]'s own slot moved.
     */
    private fun commitRowMove(key: String, index: Int): Int {
        val shifts = rowShifts(key, index)
        val views = LinkedHashMap(rowItems)
        val order = BubbleRow.order(BubbleRow.moved(rowApps(), key, index))
        cancelRowSlideWait()
        rowList.removeAllViews()
        rowItems.clear()
        order.forEach { k -> views[k]?.let { addRowItem(k, it) } }
        rowItems.forEach { (k, v) ->
            if (k == key) return@forEach
            v.animate().cancel()
            v.translationY -= shifts[k] ?: 0
            if (v.translationY == 0f) return@forEach
            if (animationsDisabled()) v.translationY = 0f
            else v.animate().translationY(0f)
                .setDuration(look.anim.durationMillis(ROW_MOVE_MS))
                .setStartDelay(0L).setInterpolator(CALM).start()
        }
        animateCaretNext = true
        row.post { placeCaret() }
        return shifts[key] ?: 0
    }

    private fun moveRowItem(key: String, by: Int): Boolean {
        val to = rowApps().indexOf(key) + by
        if (to !in rowApps().indices || !listener.onRowMoved(key, to)) return false
        val shift = commitRowMove(key, to)
        rowItems[key]?.let { v ->
            v.animate().cancel()
            if (!animationsDisabled()) {
                v.translationY = -shift.toFloat()
                v.animate().translationY(0f).setDuration(look.anim.durationMillis(ROW_MOVE_MS))
                    .setStartDelay(0L).setInterpolator(CALM).start()
            }
        }
        return true
    }

    private class TouchState {
        var downX = 0f
        var downY = 0f
        var dragging = false
        var captured = false
        var base = PointF()
        // The place in the row it would land on now, and the one it came from.
        var slot = 0
        var home = 0
        // 1.6.7: holding an app opens its menu; moving first is a drag as before.
        var longPressed = false
        lateinit var longPress: Runnable
    }

    private fun attachDrag(v: View, key: String) {
        val st = TouchState()
        st.longPress = Runnable {
            if (st.dragging) return@Runnable
            st.longPressed = true
            v.parent?.requestDisallowInterceptTouchEvent(true)
            LookAndroid.tick(v, look)
            listener.onRowLongPress(key)
        }
        v.isClickable = true
        v.isFocusable = true
        v.setOnClickListener {
            LookAndroid.tick(v, look)
            listener.onRowTap(key)
        }
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> onRowTouchDown(v, e, st)
                MotionEvent.ACTION_MOVE -> return@setOnTouchListener onRowTouchMove(v, key, e, st)
                MotionEvent.ACTION_UP -> return@setOnTouchListener onRowTouchUp(v, key, st)
                MotionEvent.ACTION_CANCEL -> onRowTouchCancel(v, key, st)
            }
            true
        }
    }

    private fun onRowTouchDown(v: View, e: MotionEvent, st: TouchState) {
        st.downX = e.rawX; st.downY = e.rawY
        st.dragging = false; st.captured = false
        st.longPressed = false
        v.removeCallbacks(st.longPress)
        v.postDelayed(st.longPress, ViewConfiguration.getLongPressTimeout().toLong())
    }

    private fun onRowTouchMove(v: View, key: String, e: MotionEvent, st: TouchState): Boolean {
        if (st.longPressed) return true
        val dx = e.rawX - st.downX
        val dy = e.rawY - st.downY
        val scrollable = rowScroll.canScrollVertically(1) || rowScroll.canScrollVertically(-1)
        val shouldStartDrag = if (scrollable) {
            kotlin.math.abs(dx) > slop && kotlin.math.abs(dx) > kotlin.math.abs(dy)
        } else {
            hypot(dx, dy) > slop
        }
        if (!st.dragging && shouldStartDrag) startRowDrag(v, key, st)
        if (st.dragging) moveRowDrag(v, key, e, st)
        return true
    }

    private fun startRowDrag(v: View, key: String, st: TouchState) {
        st.dragging = true
        v.removeCallbacks(st.longPress)
        v.parent?.requestDisallowInterceptTouchEvent(true)
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        st.base = PointF(loc[0] - v.translationX + v.width / 2f, loc[1] - v.translationY + v.height / 2f)
        beginRowDrag(v)
        st.home = rowApps().indexOf(key)
        st.slot = st.home
    }

    private fun moveRowDrag(v: View, key: String, e: MotionEvent, st: TouchState) {
        val dx = e.rawX - st.downX
        val dy = e.rawY - st.downY
        val t = drop.targetCentre()
        val cap = t != null && Magnet.isCaptured(e.rawX, e.rawY, t.x, t.y, magnetRadius)
        if (cap != st.captured) {
            st.captured = cap
            drop.magnetized = cap
        }
        val targetView: View = dragMirror ?: v
        if (st.captured && t != null) {
            targetView.translationX = t.x - st.base.x
            targetView.translationY = t.y - st.base.y
        } else {
            targetView.translationX = dx
            targetView.translationY = dy
        }
        // Over the bar it takes a new place; away from it the row closes up again.
        val overBar = !st.captured && kotlin.math.abs(dx) < sideBarW
        val to = if (overBar && st.home >= 0) BubbleRow.slotFor(
            rowHeights(), rowApps(), key, v.top + v.height / 2f + dy, rowGap, st.slot
        ) else st.home
        if (to != st.slot) {
            st.slot = to
            LookAndroid.tick(v, look)
            previewRowMove(key, st.slot)
        }
    }

    private fun onRowTouchUp(v: View, key: String, st: TouchState): Boolean {
        v.removeCallbacks(st.longPress)
        v.parent?.requestDisallowInterceptTouchEvent(false)
        if (st.longPressed) return true
        if (!st.dragging) {
            v.performClick()
        } else {
            // Putting the views in a new order cancels this touch: it is over already.
            st.dragging = false
            endRowDrag(v, key, st.captured, if (st.slot != st.home) st.slot else null)
        }
        return true
    }

    private fun onRowTouchCancel(v: View, key: String, st: TouchState) {
        v.removeCallbacks(st.longPress)
        v.parent?.requestDisallowInterceptTouchEvent(false)
        if (st.dragging) {
            st.dragging = false
            if (st.slot != st.home) previewRowMove(key, st.home)
            endRowDrag(v, key, false, null)
        }
    }

    private fun clearDragMirror() {
        dragMirror?.let { mirror ->
            mirror.animate().cancel()
            (mirror.parent as? ViewGroup)?.removeView(mirror)
            mirror.setImageDrawable(null)
        }
        dragMirror = null
        val oldBmp = dragMirrorBitmap
        dragMirrorBitmap = null
        if (oldBmp != null && !oldBmp.isRecycled) {
            // Defer recycle by one frame while attached so RenderThread never reads a recycled bitmap.
            if (root.isAttachedToWindow) root.post { if (!oldBmp.isRecycled) oldBmp.recycle() }
            else oldBmp.recycle()
        }
        dragHiddenView?.let { v ->
            v.visibility = View.VISIBLE
            v.alpha = 1f
            v.scaleX = 1f
            v.scaleY = 1f
            v.translationX = 0f
            v.translationY = 0f
        }
        dragHiddenView = null
    }

    private fun beginRowDrag(v: View) {
        hideAppMenu()
        cancelDragSprings()
        clearDragMirror()
        v.animate().cancel()
        v.alpha = 1f
        v.scaleX = 1f
        v.scaleY = 1f
        v.translationX = 0f
        v.translationY = 0f
        if (v.width > 0 && v.height > 0) {
            try {
                val bmp = createBitmap(v.width, v.height)
                v.draw(Canvas(bmp))
                val vLoc = IntArray(2)
                val rLoc = IntArray(2)
                v.getLocationOnScreen(vLoc)
                root.getLocationOnScreen(rLoc)
                val mirror = ImageView(ctx).apply {
                    setImageBitmap(bmp)
                    elevation = ctx.dpF(DRAG_MIRROR_ELEVATION_DP)
                }
                @SuppressLint("RtlHardcoded")
                val lp = FrameLayout.LayoutParams(v.width, v.height, Gravity.TOP or Gravity.LEFT).apply {
                    leftMargin = vLoc[0] - rLoc[0]
                    topMargin = vLoc[1] - rLoc[1]
                }
                root.addView(mirror, lp)
                dragMirror = mirror
                dragMirrorBitmap = bmp
                dragHiddenView = v
                v.visibility = View.INVISIBLE
            } catch (_: Throwable) {
                v.elevation = ctx.dpF(DRAG_MIRROR_ELEVATION_DP)
            }
        } else {
            v.elevation = ctx.dpF(DRAG_MIRROR_ELEVATION_DP)
        }
        card.animate().alpha(0f).setDuration(look.anim.durationMillis(DRAG_CHROME_FADE_MS)).start()
        bubbleFrame.animate().alpha(0f).setDuration(look.anim.durationMillis(DRAG_CHROME_FADE_MS)).start()
        manageBar.animate().alpha(0f).setDuration(look.anim.durationMillis(DRAG_CHROME_FADE_MS)).start()
        drop.setMode(turnOff = false)
        drop.appear()
    }

    /** [slot]: the app's new place in the row, null = back to where it was. */
    private fun endRowDrag(v: View, key: String, captured: Boolean, slot: Int?) {
        cancelDragSprings()
        drop.disappear()
        if (captured) {
            finishCapturedDrop(v, key)
            return
        }
        restoreDragChrome()
        val targetView: View = dragMirror ?: v
        // The lifted picture hangs in the window and lands on the new slot; the view itself
        // is in that slot already, so without a picture it starts that much further back.
        var landing = 0f
        if (slot != null && rowItems[key] === v && listener.onRowMoved(key, slot)) {
            val shift = commitRowMove(key, slot).toFloat()
            if (targetView === v) v.translationY -= shift else landing = shift
        }
        settleEndedDrag(v, targetView, landing)
    }

    private fun finishCapturedDrop(v: View, key: String) {
        clearDragMirror()
        // 1.6.7: the app is on its way out. Its row icon stays hidden, or it popped back
        // into its slot until the close-out shrank it. Shown again when it is still in
        // the row later (the drop was refused, or the move failed).
        v.animate().cancel()
        v.alpha = 0f
        root.postDelayed({
            if (rowStillWaitingFor(v, key)) restoreDroppedIcon(v)
        }, DROP_ICON_RESTORE_MS)
        listener.onRowDropped(key)
    }

    private fun rowStillWaitingFor(v: View, key: String): Boolean {
        val sameView = rowItems[key] === v
        if (!sameView || closingOut || hiding) return false
        return v.alpha < 1f
    }

    private fun restoreDroppedIcon(v: View) {
        v.animate().alpha(1f).setDuration(look.anim.durationMillis(DROP_ICON_FADE_MS)).start()
    }

    private fun restoreDragChrome() {
        if (inBar) return
        manageBar.animate().alpha(1f).setDuration(look.anim.durationMillis(DRAG_RESTORE_DOCK_MS)).start()
        card.animate().alpha(1f).setDuration(look.anim.durationMillis(DRAG_RESTORE_CARD_MS)).start()
        bubbleFrame.animate().alpha(1f).setDuration(look.anim.durationMillis(DRAG_RESTORE_CARD_MS)).start()
    }

    private fun settleEndedDrag(v: View, targetView: View, landing: Float) {
        if (animationsDisabled()) {
            v.translationX = 0f
            v.translationY = 0f
            v.elevation = ctx.dpF(ROW_ITEM_ELEVATION_DP)
            clearDragMirror()
        } else {
            startDragSprings(v, targetView, landing)
        }
    }

    private fun startDragSprings(v: View, targetView: View, landing: Float) {
        var remaining = 2
        listOf(DynamicAnimation.TRANSLATION_X, DynamicAnimation.TRANSLATION_Y).forEach { prop ->
            val end = if (prop === DynamicAnimation.TRANSLATION_Y) landing else 0f
            val springAnim = SpringAnimation(targetView, prop, end).apply {
                spring.stiffness = look.anim.scaleSpringStiffness(SpringForce.STIFFNESS_MEDIUM)
                spring.dampingRatio = SpringForce.DAMPING_RATIO_LOW_BOUNCY
            }
            dragSprings += springAnim
            springAnim.addEndListener { anim, _, _, _ ->
                dragSprings.remove(anim)
                if (--remaining <= 0) {
                    v.elevation = ctx.dpF(ROW_ITEM_ELEVATION_DP)
                    clearDragMirror()
                }
            }
            springAnim.start()
        }
    }


    companion object {
        const val PLUS = BubbleRow.PLUS
        /** The other apps make room for the one being dragged along the row. */
        private const val ROW_MOVE_MS = 180L
        private const val TILE_TEXT = 0
        private const val TILE_CLOSE = 1
        private const val TILE_STALLED = 2
        /** The cover stays this long after the first frame (a game's first frames can be black). */
        const val COVER_AFTER_FIRST_FRAME_MS = 300L
        /** The cover is lifted after this long even when no frame came. */
        const val COVER_MAX_MS = 1500L

        // 1.7.0 (user, 19/12): the app menu grows out of its button like a droplet and
        // shrinks back into it; the spring may pass 1 a little for the liquid feel.
        const val APP_MENU_OPEN_STIFFNESS = 520f
        const val APP_MENU_OPEN_DAMPING = 0.72f
        const val APP_MENU_CLOSE_STIFFNESS = 650f
        const val APP_MENU_CLOSE_DAMPING = 0.92f
        const val APP_MENU_SCALE_X = 0.18f
        const val APP_MENU_SCALE_Y = 0.10f

        // ---- Lab: the transitions (notes/2026-12-11-animationer-mockup.html) ----

        /** Liquid Drop opening & closing directly from/into the sidebar bubble icon. */
        const val LIQUID_OPEN_MS = 390L
        const val LIQUID_CLOSE_MS = 340L
        /** Circular Iris Reveal when switching between bubbles or bubble <-> app picker. */
        const val IRIS_SWITCH_MS = 350L

        /** Cohesive fluid unfurl when opening the bubble or picker from the sidebar (legacy constant). */
        const val OPEN_GLIDE_MS = 300L

        /** The calm zooms to and from full screen (a bouncing whole screen looks restless). */
        const val ZOOM_TO_FULL_MS = 340L
        /** Lab6: was 400 ms on CALM, which did nearly all of it in the first ~80 ms (a snap); now even on GLIDE. */
        const val ZOOM_FROM_FULL_MS = 450L

        /** Lab6: adding the app in front, the live card fades in over its picture this long before it moves. */
        const val CARD_IN_MS = 150L

        /**
         * Lab 3: adding an app, the card moves this long after the app's first
         * frame once it is on its display (a moved app may still redraw).
         */
        const val APP_SETTLE_MS = 120L

        /** The same for an app that already stood on that display in that size: see [AppSettle]. */
        const val APP_BACK_SETTLE_MS = 40L
        const val BLACK_LOOK_AGAIN_MS = 5000L

        /** Step of the closing at which the bubble shows again. */
        const val LAND_AT = 0.7f

        /** The window is removed after this long even if the closing never ends (was 800 ms with the fade). */
        const val HIDE_MAX_MS = 1200L

        /** Frames to wait for the card's layout before a transition starts anyway. */
        const val LAYOUT_WAIT_FRAMES = 10

        /** The spring runs on t = 0..1: the default "one pixel" would end it at once. */
        const val MORPH_MIN_CHANGE = 0.001f

        // ---- Lab 2: inside the open panel (mockup scenes 7 and 8) ----

        /** Switching apps: the change waits at most this long for the new app's first frame. */
        const val SWITCH_WAIT_MS = 200L

        /** The caret slides to the selected app in lockstep with the app switch. */
        const val CARET_MS = 280L

        /** Closing an app: its card shrinks to this size and fades out; its icon shrinks away. */
        const val CLOSE_OUT_MS = 200L
        const val CLOSE_OUT_TO = 0.9f
        const val CLOSE_ICON_MS = 180L

        /** 1.6.7: a dropped app's row icon shows again after this when the app is still in the row. */
        const val DROP_ICON_RESTORE_MS = 2000L

        /** The next app then fades in from this size; it waits at most this long for its first frame. */
        const val REVEAL_FROM = 0.96f
        const val REVEAL_MS = 220L
        const val REVEAL_WAIT_MS = 200L

        /** The row closes the gap. */
        const val ROW_SLIDE_MS = 220L

        /** Minimum spacing between TextureView.getBitmap() checks while waiting for a non-black frame. */
        const val PICTURE_POLL_MIN_MS = 60L

        /** Lab 8: the bar grows out of the edge, its apps fly in. */
        const val BAR_IN_MS = 320L

        /** Material 3 emphasized decelerate: silky cohesive unfurl and switch settle. */
        private val EMPHASIZED_DECEL = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)

        /** Material's standard easing: quick start, long calm settle. */
        private val CALM = PathInterpolator(0.2f, 0f, 0f, 1f)

        /** Material's emphasized accelerate: for things that leave. */
        private val EXIT = PathInterpolator(0.3f, 0f, 0.8f, 0.15f)

        /** Lab6: Material's standard curve - eases in and out, so the shrink is seen the whole way. */
        private val GLIDE = PathInterpolator(0.4f, 0f, 0.2f, 1f)

        private val LINEAR = android.view.animation.LinearInterpolator()
    }
}
