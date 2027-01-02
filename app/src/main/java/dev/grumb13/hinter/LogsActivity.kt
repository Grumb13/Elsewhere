package dev.grumb13.hinter

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.EditText
import android.widget.RadioButton
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doOnTextChanged
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dev.grumb13.hinter.adapters.LogAdapter
import dev.grumb13.hinter.lib.DeviceCheck
import dev.grumb13.hinter.lib.LogExport
import dev.grumb13.hinter.lib.LogFilter
import dev.grumb13.hinter.lib.Logging
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

private const val RELOAD_DELAY_MS = 250L

class LogsActivity : ThemedActivity() {
    val logging by lazy { Logging(applicationContext) }
    val daysLimit by lazy { findViewById<EditText>(R.id.days) }
    val searchField by lazy { findViewById<EditText>(R.id.logSearch) }
    val levelFilterGroup by lazy { findViewById<MaterialButtonToggleGroup>(R.id.levelFilterGroup) }
    val ascending by lazy { findViewById<RadioButton>(R.id.ascending) }
    val descending by lazy { findViewById<RadioButton>(R.id.descending) }

    val clearLogsBtn by lazy { findViewById<MaterialButton>(R.id.clearLogs) }
    val exportLogsBtn by lazy { findViewById<MaterialButton>(R.id.exportLogs) }

    /** The last value the days field held that parsed as a number (1 = the default). */
    private val range = LogDays()
    private var busy = false

    private fun updateActions() {
        val enabled = !busy && range.action(daysLimit.text) != null
        exportLogsBtn.isEnabled = enabled && range.export(daysLimit.text) != null
        clearLogsBtn.isEnabled = enabled
    }

    private fun setBusy(value: Boolean) {
        busy = value
        updateActions()
    }
    private var selectedLevel: Logging.Level? = null
    private var searchQuery: String = ""
    private var loadedLogs: Map<String, String> = emptyMap()
    private var clearDialog: AlertDialog? = null

    /** Lets an older background load be discarded when a newer one has started. */
    private val loadSeq = AtomicInteger(0)

    private val main = Handler(Looper.getMainLooper())
    private var reloadRunnable: Runnable? = null
    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "logs-activity-io").apply { isDaemon = true }
    }
    private lateinit var logAdapter: LogAdapter

    /** First lines of an exported log: app version, phone, Android version, what was exported. */
    private fun exportHeader(now: Date, days: Int, lines: Int, taps: Boolean): String {
        val info = packageManager.getPackageInfo(packageName, 0)
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(now)
        return "Elsewhere ${info.versionName} (${info.longVersionCode}), " +
            "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\n" +
            // 1.7.0: the exact build and how Shizuku runs, for reports from phones not tested here.
            "Build ${Build.DISPLAY}, security patch ${Build.VERSION.SECURITY_PATCH}, ${DeviceCheck.shizukuUser()}\n" +
            "Exported $stamp: last $days day(s), $lines lines, oldest first, " +
            "tap positions ${if (taps) "included (Log tap positions is on)" else "left out"}"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_logs)
        findViewById<com.google.android.material.button.MaterialButton>(R.id.exportLogs).applyPrimary(colors)
        findViewById<com.google.android.material.button.MaterialButton>(R.id.clearLogs).applyPrimary(colors)
        ascending.applyPrimary(colors)
        descending.applyPrimary(colors)
        keepClearOfSystemBars()
        findViewById<View>(R.id.logsBack).setOnClickListener { finish() }
        setUpList()
        updateLogView()
        setUpFilters()
        exportLogsBtn.setOnClickListener { exportLogs() }
        clearLogsBtn.setOnClickListener { askToClearLogs() }
    }

    private fun keepClearOfSystemBars() {
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            // 1.7.0: edge to edge the window is not resized for the keyboard, so the
            // list ends above it here, or its last lines could not be scrolled into view.
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, maxOf(systemBars.bottom, ime.bottom))
            insets
        }
    }

    private fun setUpList() {
        logAdapter = LogAdapter { entry ->
            val cm = getSystemService(ClipboardManager::class.java)
            val text = "${entry.time} ${entry.level.name} ${entry.message.trimEnd()}"
            val shared = LogExport.forSharing(text, Prefs(applicationContext).logTapPositions)
            cm?.setPrimaryClip(ClipData.newPlainText("Elsewhere Log", shared))
            Toast.makeText(applicationContext, R.string.logs_copied, Toast.LENGTH_SHORT).show()
        }
        findViewById<RecyclerView>(R.id.logsView).adapter = logAdapter
    }

    private fun setUpFilters() {
        daysLimit.doOnTextChanged { text, _, _, _ ->
            val parsed = range.read(text)
            updateActions()
            if (parsed == null) {
                daysLimit.error = getString(R.string.logs_invalid_number)
            } else {
                daysLimit.error = null
                scheduleReload()
            }
        }
        searchField.doOnTextChanged { text, _, _, _ ->
            searchQuery = text?.toString()?.trim().orEmpty()
            scheduleSearch()
        }
        levelFilterGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            selectedLevel = when (checkedId) {
                R.id.filterError -> Logging.Level.ERROR
                R.id.filterInfo -> Logging.Level.INFO
                R.id.filterDebug -> Logging.Level.DEBUG
                else -> null
            }
            applyFilters()
        }
        ascending.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) updateLogView()
        }
        descending.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) updateLogView()
        }
    }

    private fun exportLogs() {
        val days = range.export(daysLimit.text) ?: return
        setBusy(true)
        io.execute {
            try {
                val now = Date()
                val entries = logging.getLogsOf(days, false)
                // 1.7.0: tap positions only while the troubleshooting switch is on.
                val taps = Prefs(applicationContext).logTapPositions
                val text =
                    LogExport.format(entries, exportHeader(now, days, entries.size, taps), tapPositions = taps)
                val uri = LogExport.save(applicationContext, text, now)
                val name = LogExport.fileName(now)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    setBusy(false)
                    Toast.makeText(
                        applicationContext, getString(R.string.logs_export_saved, name), Toast.LENGTH_LONG
                    ).show()
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, name)
                        clipData = ClipData.newRawUri(name, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    openShareSheet(send)
                }
            } catch (expected: Exception) {
                logging.e("export failed: ${expected.javaClass.simpleName}: ${expected.message}", "LogExport")
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    setBusy(false)
                    Toast.makeText(
                        applicationContext,
                        getString(R.string.logs_export_failed, expected.message ?: expected.javaClass.simpleName),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun openShareSheet(send: Intent) {
        try {
            startActivity(Intent.createChooser(send, getString(R.string.logs_export_share)))
        } catch (expected: Exception) {
            logging.e("share sheet failed: ${expected.javaClass.simpleName}: ${expected.message}", "LogExport")
        }
    }

    private fun askToClearLogs() {
        val days = range.action(daysLimit.text) ?: return
        val message = if (days == 0) getString(R.string.logs_clear_all_message)
        else resources.getQuantityString(R.plurals.logs_clear_confirm_message, days, days)
        clearDialog?.dismiss()
        var dialog: AlertDialog? = null
        dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.logs_clear_confirm_title)
            .setMessage(message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.logs_clear_older) { _, _ -> clearLogs(days) }
            .setOnDismissListener { if (clearDialog === dialog) clearDialog = null }
            .showThemed()
        clearDialog = dialog
    }

    private fun clearLogs(days: Int) {
        setBusy(true)
        io.execute {
            val cleared = logging.clearLogsOlderThan(days)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                setBusy(false)
                filterSeq.incrementAndGet()
                loadedLogs = emptyMap()
                applyFilters()
                Toast.makeText(
                    applicationContext,
                    when {
                        !cleared -> getString(R.string.logs_clear_failed)
                        days == 0 -> getString(R.string.logs_cleared_all)
                        else -> resources.getQuantityString(R.plurals.logs_cleared, days, days)
                    },
                    Toast.LENGTH_LONG
                ).show()
                updateLogView()
            }
        }
    }

    override fun onDestroy() {
        clearDialog?.dismiss()
        clearDialog = null
        reloadRunnable?.let { main.removeCallbacks(it) }
        reloadRunnable = null
        searchRunnable?.let { main.removeCallbacks(it) }
        searchRunnable = null
        // Graceful shutdown so an in-flight log export or clear completes cleanly without truncating files.
        io.shutdown()
        super.onDestroy()
    }

    private fun scheduleReload() {
        reloadRunnable?.let { main.removeCallbacks(it) }
        val r = Runnable {
            reloadRunnable = null
            if (!isFinishing && !isDestroyed) updateLogView()
        }
        reloadRunnable = r
        main.postDelayed(r, RELOAD_DELAY_MS)
    }

    /** 1.7.0: filters on [io] (the whole log, every key press, used to run on the UI thread). */
    private fun applyFilters() {
        val level = selectedLevel
        val q = searchQuery
        val logs = loadedLogs
        val seq = filterSeq.incrementAndGet()
        if (level == null && q.isEmpty()) {
            logAdapter.setLogs(logs)
            return
        }
        try {
            io.execute {
                val filtered = LogFilter.apply(logs, level, q)
                runOnUiThread {
                    if (isFinishing || isDestroyed || seq != filterSeq.get()) return@runOnUiThread
                    logAdapter.setLogs(filtered)
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            // The page is closing.
        }
    }

    /** Lets an older filter pass be discarded when a newer one (or a reload) has started. */
    private val filterSeq = AtomicInteger(0)

    private var searchRunnable: Runnable? = null

    /** 1.7.0: the search runs 150 ms after the last key press, not on every one. */
    private fun scheduleSearch() {
        searchRunnable?.let { main.removeCallbacks(it) }
        val r = Runnable {
            searchRunnable = null
            if (!isFinishing && !isDestroyed) applyFilters()
        }
        searchRunnable = r
        main.postDelayed(r, SEARCH_DELAY_MS)
    }

    fun updateLogView() {
        val days = range.lastValid
        val desc = descending.isChecked
        val seq = loadSeq.incrementAndGet()
        io.execute {
            val logs = logging.getLogsOf(days, desc)
            runOnUiThread {
                if (isFinishing || isDestroyed || seq != loadSeq.get()) return@runOnUiThread
                loadedLogs = logs
                applyFilters()
            }
        }
    }

    private companion object {
        const val SEARCH_DELAY_MS = 150L
    }
}
