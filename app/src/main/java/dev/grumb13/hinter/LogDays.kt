package dev.grumb13.hinter

internal class LogDays {
    var lastValid = 1
        private set

    fun read(text: CharSequence?): Int? {
        val parsed = text?.toString()?.toIntOrNull()?.takeIf { it >= 0 }
        if (parsed != null && parsed > 0) lastValid = parsed
        return parsed
    }

    fun export(text: CharSequence?): Int? = action(text)?.takeIf { it > 0 }

    fun action(text: CharSequence?): Int? = read(text)
}
