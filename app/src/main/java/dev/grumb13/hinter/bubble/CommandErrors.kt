package dev.grumb13.hinter.bubble

// A package component is not an error word. Still accept qualified exception class names.
private val failure = Regex("""(?i)(?<![\w.])failed(?![\w.])|\b\w*Exception\b(?!\.\w)""")
private val audioError = Regex("""(?i)(?<![\w.])(permission|unknown)(?![\w.])""")

internal fun reportsFailure(text: String): Boolean = failure.containsMatchIn(text)
internal fun reportsAudioError(text: String): Boolean = reportsFailure(text) || audioError.containsMatchIn(text)
