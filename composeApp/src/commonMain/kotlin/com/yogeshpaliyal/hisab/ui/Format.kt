package com.yogeshpaliyal.hisab.ui

/** "just now", "5 min ago", "3 h ago", "2 days ago". */
fun timeAgo(thenMillis: Long, nowMillis: Long): String {
    val seconds = (nowMillis - thenMillis).coerceAtLeast(0) / 1000
    return when {
        seconds < 60 -> "just now"
        seconds < 3600 -> "${seconds / 60} min ago"
        seconds < 86_400 -> "${seconds / 3600} h ago"
        seconds < 2 * 86_400 -> "yesterday"
        else -> "${seconds / 86_400} days ago"
    }
}
