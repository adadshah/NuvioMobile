package com.nuvio.app.features.autosync

import kotlin.math.abs
import kotlin.math.min

/**
 * Smart subtitles, vote (ported from the Hisense app's subtitleConsensus.js).
 *
 * For when the video has no subtitle of its own to sync against. Subtitles made for the same
 * release start their lines at the same moments; one made for another release (other cut,
 * other frame rate, other intro) doesn't line up with them. The subtitle that lines up with
 * the most others is very likely made for the release most people have: a best guess, used
 * only when nothing better is known, and only for a subtitle the app picked itself.
 */
internal object SmartSyncConsensus {
    private const val TOLERANCE_MS = 300L
    private const val AGREEMENT = 0.5
    private const val MIN_LINES = 20

    class Entry(
        val key: String,
        /** Sorted line start times in ms. */
        val starts: LongArray,
        /** May be chosen (a subtitle of the wanted language); others only vote. */
        val candidate: Boolean,
        /** List order: ties keep the earlier one. */
        val order: Int,
    )

    class Winner(val key: String, val votes: Int, val score: Double)

    private fun shareNear(from: LongArray, to: LongArray): Double {
        if (from.isEmpty() || to.isEmpty()) return 0.0
        var hits = 0
        var cursor = 0
        for (value in from) {
            while (cursor < to.size - 1 && to[cursor + 1] <= value) cursor += 1
            val near = min(
                abs(to[cursor] - value),
                if (cursor + 1 < to.size) abs(to[cursor + 1] - value) else Long.MAX_VALUE,
            )
            if (near <= TOLERANCE_MS) hits += 1
        }
        return hits.toDouble() / from.size
    }

    /** 0..1: how many lines of each start at the same moment as a line of the other (both ways). */
    fun timingAgreement(left: LongArray, right: LongArray): Double =
        (shareNear(left, right) + shareNear(right, left)) / 2

    /**
     * Each candidate gets a vote from every other entry it agrees with. The best candidate with
     * at least one vote, or null. Ties keep the earlier one in list order.
     */
    fun pick(entries: List<Entry>): Winner? {
        val usable = entries.filter { it.starts.size >= MIN_LINES }
        var best: Winner? = null
        var bestOrder = Int.MAX_VALUE
        for (entry in usable) {
            if (!entry.candidate) continue
            var votes = 0
            var score = 0.0
            for (other in usable) {
                if (other === entry) continue
                val value = timingAgreement(entry.starts, other.starts)
                if (value >= AGREEMENT) {
                    votes += 1
                    score += value
                }
            }
            if (votes == 0) continue
            val current = best
            val better = current == null || votes > current.votes ||
                (votes == current.votes && (score > current.score + 0.01 ||
                    (abs(score - current.score) <= 0.01 && entry.order < bestOrder)))
            if (better) {
                best = Winner(entry.key, votes, score)
                bestOrder = entry.order
            }
        }
        return best
    }
}
