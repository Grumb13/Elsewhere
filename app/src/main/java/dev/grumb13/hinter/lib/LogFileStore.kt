package dev.grumb13.hinter.lib

import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Date

private const val ESCAPE_ROOM = 8

/**
 * Append-only rotating log file store (`app.log` + `app.log.1`), bounded to
 * 2 × [maxFileBytes]. Replaces the old SharedPreferences("logs") store that
 * rewrote the full XML on every log line.
 */
internal class LogFileStore(
    private val dir: File,
    private val maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES
) {
    private val lock = Any()
    private val currentFile = File(dir, "app.log")
    private val backupFile = File(dir, "app.log.1")
    private var lastTimestampMs = 0L

    fun append(
        level: Logging.Level,
        tag: String?,
        message: String,
        nowMs: Long = System.currentTimeMillis(),
        fsync: Boolean = false
    ) {
        val logEntry = if (tag != null) "[$tag] $message\n" else "$message\n"
        synchronized(lock) {
            try {
                if (!dir.exists()) dir.mkdirs()
                val t = if (nowMs <= lastTimestampMs) lastTimestampMs + 1L else nowMs
                lastTimestampMs = t
                val key = "${Logging.logDateFormat.get()!!.format(Date(t))}|${level.key}"
                val bytes = boundedLine(key, logEntry) ?: return
                if (currentFile.exists() && currentFile.length() + bytes.size > maxFileBytes) rotate()
                FileOutputStream(currentFile, true).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                    if (fsync) {
                        try {
                            fos.fd.sync()
                        } catch (_: Throwable) {
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    fun readSince(cutoffMs: Long, descendingOrder: Boolean): Map<String, String> {
        val entries = synchronized(lock) {
            readAllLocked().filter { it.timestampMs >= cutoffMs }
        }
        val sorted = if (descendingOrder) entries.sortedByDescending { it.key }
        else entries.sortedBy { it.key }
        val result = LinkedHashMap<String, String>(sorted.size)
        for (entry in sorted) {
            result[entry.key] = entry.value
        }
        return result
    }

    private fun boundedLine(key: String, text: String): ByteArray? {
        fun encode(body: String) = "$key\t${escape(body)}\n".toByteArray(StandardCharsets.UTF_8)
        val full = encode(text)
        if (full.size <= maxFileBytes) return full
        val suffix = " [truncated]\n"
        var room = maxFileBytes - encode(suffix).size
        if (room < 0) return null
        var end = 0
        while (end < text.length) {
            val next = end + Character.charCount(text.codePointAt(end))
            room -= escape(text.substring(end, next)).toByteArray(StandardCharsets.UTF_8).size
            if (room < 0) break
            end = next
        }
        return encode(text.substring(0, end) + suffix)
    }

    private fun tmp(file: File) = File(dir, "${file.name}.tmp")

    fun clearAll(): Boolean = synchronized(lock) {
        var ok = true
        for (file in listOf(currentFile, backupFile, tmp(currentFile), tmp(backupFile))) {
            if (file.exists() && (!file.isFile || !file.delete())) ok = false
        }
        if (ok) lastTimestampMs = 0
        ok
    }

    /** Each replacement contains only survivors of that same file. Even a partial
     * commit leaves every retained record in place and is safe to repeat. */
    fun clearOlderThan(cutoffMs: Long): Boolean = synchronized(lock) {
        val files = listOf(backupFile, currentFile)
        try {
            val fmt = Logging.logDateFormat.get()!!
            val survivors = files.associateWith { file ->
                if (!file.exists()) emptyList() else BufferedReader(InputStreamReader(
                    FileInputStream(file), StandardCharsets.UTF_8.newDecoder()
                )).use { it.readLines() }.filter { raw ->
                    // Retain undated fragments: their age is unknown. Strict UTF-8 decoding still fails closed.
                    val entry = recordOf(raw, fmt) ?: return@filter true
                    entry.timestampMs >= cutoffMs
                }
            }
            for ((file, lines) in survivors) {
                val staged = tmp(file)
                if (staged.exists() && !staged.delete()) throw IOException("Cannot remove staging file")
                if (lines.isNotEmpty()) FileOutputStream(staged).use { out ->
                    lines.forEach { out.write("$it\n".toByteArray(StandardCharsets.UTF_8)) }
                    out.fd.sync()
                }
            }
            survivors.all { (file, lines) ->
                if (lines.isEmpty()) !file.exists() || file.delete() else tmp(file).renameTo(file)
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun rotate() {
        if (!currentFile.renameTo(backupFile)) throw IOException("Cannot rotate logs")
    }

    private data class Record(val key: String, val timestampMs: Long, val value: String)

    private fun readAllLocked(): List<Record> {
        val out = ArrayList<Record>()
        val fmt = Logging.logDateFormat.get()!!
        for (file in arrayOf(backupFile, currentFile)) {
            if (!file.exists()) continue
            try {
                BufferedReader(InputStreamReader(FileInputStream(file), StandardCharsets.UTF_8)).use { reader ->
                    reader.lineSequence().mapNotNull { recordOf(it, fmt) }.toCollection(out)
                }
            } catch (_: Throwable) {
            }
        }
        return out
    }

    /** "<time>|<level>\t<text>"; null for a line that is not a record. */
    private fun recordOf(raw: String, fmt: SimpleDateFormat): Record? {
        val tab = raw.indexOf('\t')
        if (tab <= 0) return null
        val key = raw.substring(0, tab)
        val sep = key.indexOf('|')
        val time = if (sep > 0) timeOf(key.substring(0, sep), fmt) else null
        return time?.let { Record(key, it, unescape(raw.substring(tab + 1))) }
    }

    private fun timeOf(text: String, fmt: SimpleDateFormat): Long? = try {
        fmt.parse(text)?.time
    } catch (_: ParseException) {
        null
    }

    companion object {
        const val DEFAULT_MAX_FILE_BYTES = 256L * 1024L

        internal fun escape(s: String): String {
            val sb = StringBuilder(s.length + ESCAPE_ROOM)
            for (ch in s) {
                when (ch) {
                    '\\' -> sb.append("\\\\")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    else -> sb.append(ch)
                }
            }
            return sb.toString()
        }

        /** What backslash + [code] stands for; null when it is not one of ours. */
        private fun plainOf(code: Char): Char? = when (code) {
            '\\' -> '\\'
            'n' -> '\n'
            'r' -> '\r'
            't' -> '\t'
            else -> null
        }

        internal fun unescape(s: String): String {
            val sb = StringBuilder(s.length)
            var i = 0
            while (i < s.length) {
                val plain = if (s[i] == '\\' && i + 1 < s.length) plainOf(s[i + 1]) else null
                sb.append(plain ?: s[i])
                i += if (plain == null) 1 else 2
            }
            return sb.toString()
        }
    }
}