package dev.grumb13.hinter.lib

import android.content.Context
import java.io.File

internal const val USE_RUST_READER = true

/** Lab: `run-as <pkg> touch files/lab-hybrid-panel` switches it on for the next app shown. */
internal fun useHybridPanel(ctx: Context) = File(ctx.filesDir, "lab-hybrid-panel").exists() && RustPanel.ready
