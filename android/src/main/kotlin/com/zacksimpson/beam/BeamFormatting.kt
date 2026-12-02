package com.zacksimpson.beam

import kotlin.time.Clock
import kotlin.time.Instant

fun formatByteSize(bytes: Long): String {
    val kb = bytes / 1024.0
    if (kb < 1024) return "%.0f KB".format(kb)
    return "%.1f MB".format(kb / 1024.0)
}

/** e.g. "01:05" / "00:09" - same mm:ss shape photos-tool uses to match LightOS's own
 *  Album tool. */
fun formatVideoDuration(totalSeconds: Int): String {
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%02d:%02d".format(minutes, seconds)
}

/** e.g. "Expires in 4d 2h" / "Expires in 23h 40m" / "Expires in 12m" / "Expired" */
fun formatExpiry(expiresAt: Instant, now: Instant = Clock.System.now()): String {
    val remaining = expiresAt - now
    if (remaining.isNegative()) return "Expired"
    val totalMinutes = remaining.inWholeMinutes
    val days = totalMinutes / (24 * 60)
    val hours = (totalMinutes / 60) % 24
    val minutes = totalMinutes % 60
    return when {
        days > 0 -> "Expires in ${days}d ${hours}h"
        hours > 0 -> "Expires in ${hours}h ${minutes}m"
        else -> "Expires in ${minutes}m"
    }
}
