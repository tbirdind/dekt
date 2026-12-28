package com.tbirdind.dekt.core

/** Decides when a card held in front of the camera should be added: once when it's steady, not again until it leaves. */
class LiveScan(private val framesNeeded: Int = 3, private val goneAfterMs: Long = 900) {
    private var candidate: String? = null
    private var frames = 0
    private var candidateSeenAt = 0L
    private var added: String? = null
    private var addedSeenAt = 0L

    /** Feed it the name in each camera frame (or null). Returns a name when that card should be added. */
    fun see(name: String?, now: Long): String? {
        if (added != null && now - addedSeenAt > goneAfterMs) added = null
        if (name == null) return null
        if (name == added) { addedSeenAt = now; candidate = null; frames = 0; return null }
        if (name != candidate || now - candidateSeenAt > 1500) { candidate = name; frames = 0 }
        candidateSeenAt = now
        frames++
        if (frames < framesNeeded) return null
        added = name
        addedSeenAt = now
        candidate = null
        frames = 0
        return name
    }
}
