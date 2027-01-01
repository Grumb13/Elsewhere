package dev.grumb13.hinter.lib

import android.content.Context

internal const val USE_RUST_READER = true

@Suppress("UNUSED_PARAMETER")
internal fun useHybridPanel(ctx: Context) = RustPanel.ready
