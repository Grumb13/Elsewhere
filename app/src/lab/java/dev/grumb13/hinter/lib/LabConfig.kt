package dev.grumb13.hinter.lib

import android.content.Context

// Hybrid 4: synchronous drain for parked displays. JNI setup failure falls back to Kotlin.
internal const val USE_RUST_READER = true

@Suppress("UNUSED_PARAMETER")
internal fun useHybridPanel(ctx: Context) = RustPanel.ready
