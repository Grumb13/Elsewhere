package dev.grumb13.hinter.bubble

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import androidx.core.content.ContextCompat
import dev.grumb13.hinter.lib.PackageManagerHelper
import dev.grumb13.hinter.model.AppItem
import java.util.concurrent.Executors

internal class IndexedApp(val item: AppItem) {
    val nameLower = item.appName.lowercase()
    val pkgLower = item.packageName.lowercase()
}

/** Main-thread owner. Only query, sorting and indexing run on the private worker. */
internal class AppCatalog(
    private val context: Context,
    private val visible: () -> Boolean,
    private val publish: (List<IndexedApp>) -> Unit,
    private val log: (String) -> Unit
) {
    private val worker = Executors.newSingleThreadExecutor()
    private val load = CatalogLoad()
    private var cache: List<IndexedApp>? = null
    private var closed = false
    private var watching = false
    private var configuration = configKey()
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = invalidate()
    }

    private fun configKey() = context.resources.configuration.run { Triple(locales, densityDpi, uiMode) }

    fun configurationChanged() {
        val next = configKey()
        if (configuration != next) {
            configuration = next
            invalidate()
        }
    }

    private fun invalidate() {
        if (closed) return
        load.invalidate()
        if (visible()) refresh()
    }

    fun start() {
        if (closed) return
        if (!watching) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addDataScheme("package")
            }
            try {
                ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
                watching = true
            } catch (failure: RuntimeException) {
                log("package notifications unavailable: ${failure.javaClass.simpleName}")
            }
        }
        refresh()
    }

    fun find(pkg: String) = cache?.firstOrNull { it.item.packageName == pkg }?.item

    fun open() {
        if (closed) return
        cache?.let(publish)
        if (!watching) load.invalidate()
        refresh()
    }

    private fun refresh() {
        if (closed || !load.request()) return
        worker.execute {
            val start = SystemClock.elapsedRealtime()
            var error: String? = null
            val result = try {
                PackageManagerHelper.getLaunchableApps(context.packageManager).asSequence()
                    .filter { it.packageName != context.packageName }
                    .distinctBy { it.packageName }
                    .map(::IndexedApp)
                    .sortedBy { it.nameLower }
                    .toList()
            } catch (failure: Exception) {
                error = failure.javaClass.simpleName
                null
            }
            val elapsed = SystemClock.elapsedRealtime() - start
            context.mainExecutor.execute {
                if (!closed) {
                    error?.let { log("loading apps failed: $it") }
                    complete(result, elapsed)
                }
            }
        }
    }

    private fun complete(result: List<IndexedApp>?, elapsed: Long) {
        val stale = load.superseded
        val accepted = load.complete(result != null)
        if (stale) {
            if (visible()) refresh()
        } else if (accepted && result != null) {
            log("app list loaded: ${result.size} apps in $elapsed ms")
            cache = result
            if (visible()) publish(result)
        } else if (visible() && cache == null) {
            publish(emptyList())
        }
    }

    fun close() {
        if (closed) return
        closed = true
        cache = null
        closeCatalog({ if (watching) context.unregisterReceiver(receiver) }, { worker.shutdownNow() })
            ?.let { log("package receiver cleanup failed: $it") }
    }
}
