package com.zacksimpson.beam

import kotlin.time.Clock
import kotlin.time.Instant

fun formatByteSize(bytes: Long): String {
    val kb = bytes / 1024.0
    if (kb < 1024) return "%.0f KB".format(kb)
    return "%.1f MB".format(kb / 1024.0)
}

/** e.g. "Expires in 23h 40m" / "Expires in 12m" / "Expired" */
fun formatExpiry(expiresAt: Instant, now: Instant = Clock.System.now()): String {
    val remaining = expiresAt - now
    if (remaining.isNegative()) return "Expired"
    val totalMinutes = remaining.inWholeMinutes
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours > 0 -> "Expires in ${hours}h ${minutes}m"
        else -> "Expires in ${minutes}m"
    }
}
