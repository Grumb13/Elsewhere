package dev.grumb13.hinter.lib

import android.content.Context

internal const val USE_RUST_READER = false

/** The hybrid panel needs the Rust reader, which this variant leaves out. */
@Suppress("UNUSED_PARAMETER")
internal fun useHybridPanel(ctx: Context) = USE_RUST_READER
