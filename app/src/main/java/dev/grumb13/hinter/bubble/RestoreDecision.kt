package dev.grumb13.hinter.bubble

/** Only evaluated with an existing restore journal, never for arbitrary apps. */
internal enum class RestoreDecision { OWNED, EXTERNAL, UNKNOWN }
