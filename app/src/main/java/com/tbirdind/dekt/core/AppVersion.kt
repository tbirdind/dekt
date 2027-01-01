package com.tbirdind.dekt.core

object AppVersion {
    /** Whether [latest], such as "v1.0.17", is newer than [current], such as "1.0.9". Anything unreadable isn't. */
    fun isNewer(latest: String, current: String): Boolean {
        val a = parts(latest) ?: return false
        val b = parts(current) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val difference = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
            if (difference != 0) return difference > 0
        }
        return false
    }

    private const val WEEK_MS = 7 * 24 * 60 * 60 * 1000L

    /** Whether it's been a week since the last check. A last check in the future means the clock was changed, so check again. */
    fun checkIsDue(lastCheck: Long, now: Long): Boolean = lastCheck > now || now - lastCheck >= WEEK_MS

    private fun parts(version: String): List<Int>? =
        version.trim().removePrefix("v").split(".").map { it.toIntOrNull() ?: return null }
}
