package dev.grumb13.hinter

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.withStyledAttributes
import androidx.core.net.toUri
import androidx.fragment.app.Fragment
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import dev.grumb13.hinter.Utils.isShizukuAllowed
import dev.grumb13.hinter.Utils.isShizukuSetup
import dev.grumb13.hinter.Utils.miuiRequirements
import dev.grumb13.hinter.bubble.StatusApp
import dev.grumb13.hinter.bubble.canSwitchBubble
import dev.grumb13.hinter.services.BubbleSwitch
import dev.grumb13.hinter.services.ExtendService
import rikka.shizuku.Shizuku

private const val CARD_DISABLED_ALPHA = 0.45f
private const val TILE_ICON_PX = 34
private const val TILE_LABEL_NARROW_SP = 15f
private const val TILE_LABEL_SP = 17f
private const val TILE_LIMIT_SP = 13f
private const val TILE_FPS_NARROW_SP = 18f
private const val TILE_FPS_SP = 22f
private const val TILE_SIDE_PAD_NARROW_PX = 12
private const val TILE_SIDE_PAD_PX = 16
private const val TILE_TOP_PAD_PX = 18
private const val TILE_BOTTOM_PAD_PX = 16
private const val TILE_RING_PX = 46
private const val FPS_UNIT_SCALE = 0.45f
private const val TURN_OFF_REFRESH_MS = 300L
private const val NOTIFICATION_API_LEVEL = 33
private const val POLL_MAX_TICKS = 20
private const val POLL_DELAY_MS = 500L

/** The bubble's on/off switch, the apps in it and the setup, on the Status tab. */
class StatusFragment : Fragment(R.layout.fragment_status) {
    private val prefs by lazy { Prefs(requireContext().applicationContext) }
    private val requestNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val main = Handler(Looper.getMainLooper())
    private var refreshTicks = 0
    private var pollRunnable: Runnable? = null
    private var turnOffDialog: androidx.appcompat.app.AlertDialog? = null
    /** 1.6.7: the setup rows while everything is ready are folded into one line until tapped. */
    private var setupOpen = false
    /** The shine this view shows now; null = a new view. */
    private var glow: Glow? = null
    /** 1.6.9: what the "In the bubble" tiles show; equal = not rebuilt. */
    private var runningShown: List<List<Any?>>? = null
    /** 1.6.9: the bubble calls this after each ring look (every 10 s), while this tab is on screen. */
    private val statusListener: () -> Unit = { if (isResumed && view != null) refresh() }

    // 1.7.0: a turned phone, a fold or a new text size recreates the screen: what was
    // folded open stays open.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupOpen = savedInstanceState?.getBoolean(KEY_SETUP_OPEN) ?: setupOpen
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_SETUP_OPEN, setupOpen)
    }

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { _, result ->
        if (result == PackageManager.PERMISSION_GRANTED) main.post {
            if (!isAdded || view == null) return@post
            refresh()
            startBubbleIfWanted()
        }
    }

    override fun onStart() {
        super.onStart()
        Shizuku.addRequestPermissionResultListener(permissionListener)
    }

    override fun onPause() {
        stopPolling()
        ExtendService.instance?.controller?.let { if (it.onStatusChanged === statusListener) it.onStatusChanged = null }
        super.onPause()
    }

    override fun onStop() {
        stopPolling()
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        super.onStop()
    }

    override fun onDestroyView() {
        stopPolling()
        turnOffDialog?.dismiss()
        turnOffDialog = null
        // The rows belong to the old view: a new view builds its own.
        runningRows.clear()
        runningShown = null
        glow = null
        super.onDestroyView()
    }

    /** The poll only runs while this tab is actually on screen. */
    private fun stopPolling() {
        pollRunnable?.let { main.removeCallbacks(it) }
        pollRunnable = null
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<TextView>(R.id.versionText).text =
            getString(R.string.main_version, appVersionName())
        TabInsets.apply(view.findViewById(R.id.statusRoot))
        val card = view.findViewById<MaterialCardView>(R.id.bubbleCard)
        val switch = view.findViewById<MaterialSwitch>(R.id.bubbleSwitch)
        // The switch only shows the real state, so a cancelled "Turn off?" leaves it on.
        view.findViewById<View>(R.id.addApp).setOnClickListener {
            if (prefs.bubbleEnabled && ready()) {
                ExtendService.instance?.controller?.takeIf { it.canAddFromHome }?.onPlusTap()
            }
        }
        card.setOnClickListener { onSwitch(!switch.isChecked) }
        view.findViewById<View>(R.id.setupSummary).setOnClickListener {
            setupOpen = !setupOpen
            refresh()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshFromHost()
        startBubbleIfWanted()
    }

    /** Refreshes this screen when the host shows the Status destination. */
    fun refreshFromHost() {
        if (!isAdded || view == null) return
        refresh()
    }

    private fun ready() = isShizukuSetup() && isShizukuAllowed()

    private fun refresh() {
        val root = view ?: return
        // 1.7.0: each of these is a call into Shizuku or Android: asked once per refresh.
        val shizukuUp = isShizukuSetup()
        val allowed = shizukuUp && isShizukuAllowed()
        val overlayOk = Settings.canDrawOverlays(requireContext())
        setupRow(
            root,
            SetupRowIds(R.id.rowShizukuRunning, R.string.main_shizuku_running, R.string.main_action_open),
            shizukuUp
        ) {
            val context = requireContext()
            val intent = context.packageManager.getLaunchIntentForPackage(context.getString(R.string.package_shizuku))
                ?: Intent(Intent.ACTION_VIEW, context.getString(R.string.url_shizuku).toUri())
            try {
                startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(context, R.string.status_open_failed, Toast.LENGTH_SHORT).show()
            }
        }
        setupRow(
            root,
            SetupRowIds(R.id.rowShizukuPermission, R.string.main_shizuku_permission, R.string.main_action_allow),
            allowed
        ) {
            if (!isShizukuSetup()) {
                Toast.makeText(requireContext(), R.string.main_needs_setup, Toast.LENGTH_SHORT).show()
            } else {
                try {
                    Shizuku.requestPermission(0)
                } catch (_: Exception) {
                    Toast.makeText(requireContext(), R.string.main_needs_setup, Toast.LENGTH_SHORT).show()
                }
            }
        }
        setupRow(
            root,
            SetupRowIds(R.id.rowOverlay, R.string.main_overlay_permission, R.string.main_action_allow),
            overlayOk
        ) {
            val context = requireContext()
            try {
                startActivity(Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    "package:${context.packageName}".toUri()
                ))
            } catch (_: Exception) {
                Toast.makeText(context, R.string.status_open_failed, Toast.LENGTH_SHORT).show()
            }
        }

        showGlow(root)
        val service = ExtendService.instance
        val on = prefs.bubbleEnabled && (allowed || service != null)
        val controller = if (on) service?.controller else null
        if (isResumed) controller?.onStatusChanged = statusListener
        val state = controller?.readiness(overlayOk)
        val stopping = BubbleSwitch.isStopping
        if (stopping) BubbleSwitch.afterStop(statusListener)
        val hint = when {
            stopping -> R.string.main_bubble_stopping
            !allowed || !overlayOk -> R.string.bubble_setup_hint
            !on -> R.string.bubble_off_hint
            state == null -> R.string.main_bubble_starting
            !state.connected -> R.string.main_bubble_reconnect
            !state.usable -> R.string.main_bubble_unavailable
            else -> R.string.bubble_on_hint
        }
        renderSwitch(root, on, canSwitchBubble(allowed, on, stopping), hint)
        renderRunning(root, controller?.statusApps().orEmpty(), on, allowed, hint, state?.canAdd == true)
        refreshSetupFold(root, allowed && overlayOk)
    }

    /** Apply system colours once per view or palette change. */
    private fun showGlow(root: View) {
        val now = Glow.of(requireContext())
        if (now == glow) return
        glow = now
        runningRows.clear()
        runningShown = null
        switchShown = null
        root.findViewById<View>(R.id.emptyGroup).background = now.section(root.context)
        root.findViewById<View>(R.id.runningList).background = now.section(root.context)
        root.findViewById<LinearLayout>(R.id.setupRows).apply {
            dividerDrawable = now.divider()
            showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        }
        root.findViewById<LinearLayout>(R.id.runningList).apply {
            dividerDrawable = now.divider()
            showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        }
    }

    /** What the switch card is painted for; equal = not painted again. */
    private var switchShown: Boolean? = null

    private fun renderSwitch(root: View, on: Boolean, ready: Boolean, hint: Int) {
        val ctx = requireContext()
        root.findViewById<MaterialCardView>(R.id.bubbleCard).apply {
            isEnabled = ready
            alpha = if (ready) 1f else CARD_DISABLED_ALPHA
        }
        val switch = root.findViewById<MaterialSwitch>(R.id.bubbleSwitch)
        switch.isChecked = on
        val glow = glow ?: return
        root.findViewById<TextView>(R.id.bubbleHint).setText(hint)
        if (switchShown == on) return
        switchShown = on
        glow.tint(switch)
        root.findViewById<MaterialCardView>(R.id.bubbleCard).setCardBackgroundColor(
            if (on) ctx.getColor(R.color.bubble_active_surface) else glow.surface
        )
    }

    /** One tile per app with what it draws now, or a line that says why there are none. */
    private fun renderRunning(
        root: View, apps: List<StatusApp>, on: Boolean, ready: Boolean, hint: Int, canAdd: Boolean
    ) {
        updateRunningHeader(root, apps, on, ready, hint, canAdd)
        val shown = apps.map { it.shown }
        if (shown == runningShown) return
        runningShown = shown
        val list = root.findViewById<LinearLayout>(R.id.runningList)
        // 1.7.0: the same apps in the same order keep their rows; only what changed
        // (the fps every look, the limit, the ring colour) is written again.
        if (runningRows.keys.toList() != apps.map { it.pkg } || list.childCount != apps.size) {
            rebuildRunningRows(list, apps)
        }
        apps.forEach { app -> runningRows[app.pkg]?.let { bindRunning(it, app) } }
    }

    private fun updateRunningHeader(
        root: View, apps: List<StatusApp>, on: Boolean, ready: Boolean, hint: Int, canAdd: Boolean
    ) {
        root.findViewById<View>(R.id.runningGroup).visibility = if (ready) View.VISIBLE else View.GONE
        root.findViewById<TextView>(R.id.runningTitle).text = if (apps.isEmpty()) {
            getString(R.string.main_running_title)
        } else getString(R.string.running_count, apps.size)
        root.findViewById<View>(R.id.addApp).visibility = if (canAdd) View.VISIBLE else View.GONE
        root.findViewById<View>(R.id.runningList).visibility = if (apps.isEmpty()) View.GONE else View.VISIBLE
        root.findViewById<View>(R.id.emptyGroup).visibility = if (apps.isEmpty()) View.VISIBLE else View.GONE
        root.findViewById<TextView>(R.id.emptyTitle).setText(
            if (on) R.string.main_running_none else R.string.main_running_off
        )
        root.findViewById<TextView>(R.id.runningEmpty).apply {
            setText(when {
                !on -> R.string.main_bubble_off
                !canAdd -> hint
                else -> R.string.main_bubble_empty
            })
        }
    }

    private fun rebuildRunningRows(list: LinearLayout, apps: List<StatusApp>) {
        list.removeAllViews()
        runningRows.clear()
        val (primary, secondary) = shellTextColors()
        list.orientation = LinearLayout.VERTICAL
        apps.forEach { app ->
            val row = runningRow(app, primary, secondary)
            runningRows[app.pkg] = row
            list.addView(row.root, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
    }

    /** One "In the bubble" tile's views ([bindRunning] fills them). */
    private class RunningRow(
        val root: View, val ring: GradientDrawable, val label: TextView, val limit: TextView, val fps: TextView
    )

    /** The views that make up a running tile. */
    private data class TileViews(
        val ring: FrameLayout, val label: TextView, val limit: TextView, val fps: TextView
    )

    /** Where a setup row and its action labels live. */
    private data class SetupRowIds(val rowId: Int, val labelRes: Int, val actionRes: Int)

    /** 1.7.0: pkg -> its row, in the order shown; cleared with the view. */
    private val runningRows = LinkedHashMap<String, RunningRow>()

    private fun shellTextColors(): Pair<ColorStateList?, ColorStateList?> {
        var primary: ColorStateList? = null
        var secondary: ColorStateList? = null
        requireContext().withStyledAttributes(attrs = R.styleable.ShellText) {
            primary = getColorStateList(R.styleable.ShellText_android_textColorPrimary)
            secondary = getColorStateList(R.styleable.ShellText_android_textColorSecondary)
        }
        return primary to secondary
    }

    private fun runningRow(
        app: StatusApp, primary: ColorStateList?, secondary: ColorStateList?
    ): RunningRow {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val narrow = resources.configuration.fontScale >= STACK_FONT_SCALE ||
            resources.configuration.screenWidthDp < COMPACT_WIDTH_DP
        val ringBg = GradientDrawable().apply { shape = GradientDrawable.OVAL }
        val ring = buildRunningRing(ctx, app, ringBg, density)
        val label = buildTileLabel(ctx, narrow, primary)
        val limit = buildTileLimit(ctx, secondary)
        val fps = buildTileFps(ctx, narrow, primary)
        val root = buildRunningRoot(ctx, TileViews(ring, label, limit, fps), narrow, density)
        return RunningRow(root, ringBg, label, limit, fps)
    }

    private fun buildRunningRing(
        ctx: Context, app: StatusApp, ringBg: GradientDrawable, density: Float
    ): FrameLayout {
        fun px(dp: Int) = (dp * density).toInt()
        return FrameLayout(ctx).apply {
            background = ringBg
            // Its own copy: one Drawable shared with the sidebar would follow whichever view drew it last.
            addView(
                ImageView(ctx).apply { setImageDrawable(app.icon?.constantState?.newDrawable()?.mutate() ?: app.icon) },
                FrameLayout.LayoutParams(px(TILE_ICON_PX), px(TILE_ICON_PX), Gravity.CENTER)
            )
        }
    }

    private fun buildTileLabel(ctx: Context, narrow: Boolean, primary: ColorStateList?): TextView =
        TextView(ctx).apply {
            textSize = if (narrow) TILE_LABEL_NARROW_SP else TILE_LABEL_SP
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            primary?.let { setTextColor(it) }
        }

    private fun buildTileLimit(ctx: Context, secondary: ColorStateList?): TextView = TextView(ctx).apply {
        textSize = TILE_LIMIT_SP
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        secondary?.let { setTextColor(it) }
    }

    private fun buildTileFps(ctx: Context, narrow: Boolean, primary: ColorStateList?): TextView =
        TextView(ctx).apply {
            textSize = if (narrow) TILE_FPS_NARROW_SP else TILE_FPS_SP
            typeface = Typeface.DEFAULT_BOLD
            fontFeatureSettings = "tnum"
            maxLines = 1
            primary?.let { setTextColor(it) }
        }

    private fun buildRunningRoot(
        ctx: Context, views: TileViews, narrow: Boolean, density: Float
    ): LinearLayout {
        fun px(dp: Int) = (dp * density).toInt()
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val side = px(if (narrow) TILE_SIDE_PAD_NARROW_PX else TILE_SIDE_PAD_PX)
            setPadding(side, px(TILE_TOP_PAD_PX), side, px(TILE_BOTTOM_PAD_PX))
            val wrap = LinearLayout.LayoutParams.WRAP_CONTENT
            addView(views.ring, LinearLayout.LayoutParams(px(TILE_RING_PX), px(TILE_RING_PX)))
            val details = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(views.label)
                addView(views.limit)
                if (narrow) addView(views.fps)
            }
            addView(details, LinearLayout.LayoutParams(0, wrap, 1f).apply { marginStart = side })
            if (!narrow) addView(views.fps, LinearLayout.LayoutParams(wrap, wrap))
            // TalkBack reads the tile as one line: "Souls, 30 fps, Limit 30 fps".
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            isScreenReaderFocusable = true
            listOf(views.ring, views.label, views.limit, views.fps).forEach {
                it.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
        }
    }

    /** "30 fps" with a big number and a small unit. */
    private fun bigNumber(text: String): CharSequence {
        val cut = text.indexOf(' ')
        if (cut < 0) return text
        return SpannableString(text).apply {
            setSpan(RelativeSizeSpan(FPS_UNIT_SCALE), cut, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun bindRunning(row: RunningRow, app: StatusApp) {
        val ctx = requireContext()
        // Green ring = runs freely, amber = a frame-rate limit holds it (the sidebar's colours).
        val accent = ContextCompat.getColor(ctx, if (app.capped) R.color.status_capped else R.color.live)
        row.ring.setStroke((2 * resources.displayMetrics.density).toInt(), accent)
        val fpsText =
            app.fps?.let { getString(R.string.main_running_fps, it) } ?: getString(R.string.main_running_fps_unknown)
        val limitText = when {
            app.limit != null -> getString(R.string.main_running_limit, app.limit)
            app.capped -> getString(R.string.main_running_limit_on)
            else -> getString(R.string.main_running_no_limit)
        }
        row.label.text = app.label
        row.limit.text = limitText
        row.fps.text = bigNumber(fpsText)
        row.root.contentDescription = listOf(
            app.label,
            if (app.fps != null) fpsText else getString(R.string.main_running_fps_unknown_desc),
            limitText,
        ).joinToString(", ")
    }

    /** 1.6.7: all three ready = one line ("All set"), the rows on a tap; anything missing shows the rows. */
    private fun refreshSetupFold(root: View, allReady: Boolean) {
        val summary = root.findViewById<View>(R.id.setupSummary)
        val rows = root.findViewById<View>(R.id.setupRows)
        // Something missing: the rows stay open, so there is nothing to fold.
        summary.isClickable = allReady
        summary.isFocusable = allReady
        rows.visibility = if (!allReady || setupOpen) View.VISIBLE else View.GONE
        root.findViewById<TextView>(R.id.setupSummaryText).apply {
            setText(if (allReady) R.string.main_setup_all_set else R.string.main_setup_missing)
            setTextColor(
                ContextCompat.getColor(requireContext(), if (allReady) R.color.live else R.color.status_capped)
            )
        }
        root.findViewById<TextView>(R.id.setupSummaryChevron).apply {
            text = if (setupOpen) "\u25B4" else "\u25BE"
            visibility = if (allReady) View.VISIBLE else View.GONE
        }
        summary.contentDescription = if (!allReady) null else getString(
            if (setupOpen) R.string.main_setup_all_set_hide else R.string.main_setup_all_set_show
        )
    }

    private fun setupRow(root: View, ids: SetupRowIds, ok: Boolean, action: () -> Unit) {
        val row = root.findViewById<View>(ids.rowId)
        row.findViewById<TextView>(R.id.setupLabel).setText(ids.labelRes)
        val state = row.findViewById<TextView>(R.id.setupState)
        if (ok) {
            state.text = "✓"
            state.contentDescription = getString(R.string.setup_ready)
            state.setTextColor(ContextCompat.getColor(requireContext(), R.color.live))
            state.background = null
            state.setOnClickListener(null)
            state.isClickable = false
        } else {
            state.setText(ids.actionRes)
            state.contentDescription = null
            state.setTextColor(ContextCompat.getColor(requireContext(), R.color.accent))
            requireActivity().withStyledAttributes(attrs = intArrayOf(android.R.attr.selectableItemBackground)) {
                state.background = getDrawable(0)
            }
            state.setOnClickListener { action() }
        }
    }

    private fun onSwitch(checked: Boolean) {
        if (BubbleSwitch.isStopping) return
        if (checked) {
            prefs.bubbleEnabled = true
            startBubbleIfWanted()
            refresh()
            return
        }
        val n = ExtendService.instance?.sessionCountOrZero ?: 0
        if (n == 0) {
            turnOff()
            return
        }
        turnOffDialog?.dismiss()
        var dialog: androidx.appcompat.app.AlertDialog? = null
        dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.main_close_all_title)
            .setMessage(resources.getQuantityString(R.plurals.main_close_all_message, n, n))
            .setNegativeButton(R.string.action_cancel) { _, _ -> if (isAdded && view != null) refresh() }
            .setOnCancelListener { if (isAdded && view != null) refresh() }
            .setPositiveButton(R.string.action_turn_off) { _, _ -> if (isAdded) turnOff() }
            .setOnDismissListener { if (turnOffDialog === dialog) turnOffDialog = null }
            .show()
        turnOffDialog = dialog
    }

    /** Closes every app in the bubble and stops it (the same as the Quick Settings tile). */
    private fun turnOff() {
        BubbleSwitch.stop(requireContext()) {
            main.postDelayed({ if (isAdded && activity?.isFinishing != true) refresh() }, TURN_OFF_REFRESH_MS)
        }
        if (isAdded && view != null) refresh()
    }

    private fun startBubbleIfWanted() {
        if (!ready() || !prefs.bubbleEnabled) return
        val context = requireContext()
        if (ExtendService.instance == null && !prefs.allowedMiuiPerms) {
            context.miuiRequirements()
            prefs.allowedMiuiPerms = true
        }
        try {
            BubbleSwitch.start(context)
        } catch (expected: Exception) {
            handleStartFailure(context, expected)
            return
        }
        // Notifications are optional. Never override an Android permission choice via Shizuku.
        maybeRequestNotifications(context)
        refreshTicks = 0
        // 1.7.0: nothing to wait for when the bubble is already connected.
        if (ExtendService.svc == null || !Settings.canDrawOverlays(context)) pollStatus()
    }

    private fun handleStartFailure(context: Context, expected: Exception) {
        if (ExtendService.instance == null) {
            prefs.bubbleEnabled = false
            refresh()
        }
        Toast.makeText(
            context,
            getString(R.string.status_start_failed, expected.message ?: expected.javaClass.simpleName),
            Toast.LENGTH_LONG
        ).show()
    }

    private fun maybeRequestNotifications(context: Context) {
        if (Build.VERSION.SDK_INT < NOTIFICATION_API_LEVEL || !isResumed || prefs.notificationChoiceSeen) return
        val permission = Manifest.permission.POST_NOTIFICATIONS
        prefs.notificationChoiceSeen = true
        val granted = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        if (!granted && !shouldShowRequestPermissionRationale(permission)) {
            requestNotifications.launch(permission)
        }
    }

    private fun pollStatus() {
        stopPolling()
        val r = Runnable {
            pollRunnable = null
            val root = view ?: return@Runnable
            refresh()
            if ((ExtendService.svc == null || !Settings.canDrawOverlays(requireContext())) &&
                ++refreshTicks < POLL_MAX_TICKS) {
                pollStatus()
            }
        }
        pollRunnable = r
        main.postDelayed(r, POLL_DELAY_MS)
    }

    @Suppress("DEPRECATION")
    private fun appVersionName(): String = try {
        requireContext().packageManager.getPackageInfo(requireContext().packageName, 0).versionName ?: "?"
    } catch (_: Exception) {
        "?"
    }

    private companion object {
        const val KEY_SETUP_OPEN = "setupOpen"
        const val COMPACT_WIDTH_DP = 360
        const val STACK_FONT_SCALE = 1.3f
    }
}
