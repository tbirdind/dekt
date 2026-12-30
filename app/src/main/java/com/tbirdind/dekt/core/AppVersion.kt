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

    private fun parts(version: String): List<Int>? =
        version.trim().removePrefix("v").split(".").map { it.toIntOrNull() ?: return null }
}
