package com.dowa.app.util

import java.util.Locale

/** Pure formatting helpers — JVM-testable, no Android imports. */
object Format {

    fun bytes(value: Long): String {
        if (value < 1024) return "$value B"
        val kb = value / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }

    fun progressText(written: Long, total: Long?): String =
        if (total != null && total > 0) {
            val percent = ((written * 100) / total).coerceIn(0, 100)
            "$percent% · ${bytes(written)} / ${bytes(total)}"
        } else {
            bytes(written)
        }
}