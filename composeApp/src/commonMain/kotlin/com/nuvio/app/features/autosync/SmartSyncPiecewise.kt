package com.nuvio.app.features.autosync

import com.nuvio.app.features.player.SubtitleSyncCue
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max

/**
 * Smart subtitles, piecewise fit (ported from the Hisense app's findPiecewiseAutoSyncTimeline).
 *
 * For a subtitle that matches the video's subtitle line for line but whose timing jumps
 * part-way (a release with a longer or shorter opening, a recap or an ad break cut
 * differently), so no single shift or stretch fits the whole episode. Finds the few shifts
 * the lines agree on, then walks the episode in order choosing a shift per stretch of
 * lines (switching costs a penalty, so it only switches where the timing really jumps).
 * Accepted only when nearly every line then lands on a video line, in every third of the
 * episode, far above chance: a subtitle for another episode cannot pass.
 */
internal object SmartSyncPiecewise {
    private const val MIN_CUES = 20
    private const val MAX_OFFSET_MS = 180_000L
    private const val BIN_MS = 200L
    private const val MATCH_MS = 500L
    private const val MAX_SHIFTS = 6
    private const val DISTINCT_MS = 1_500L
    private const val SWITCH_PENALTY = 4
    private const val MAX_SEGMENTS = 6
    private const val MIN_MATCHED = 0.75

    // The same lines shifted by unrelated amounts land on a video line by chance this
    // often; a real fit must beat it by this much.
    private val CHANCE_SHIFTS_MS = longArrayOf(37_000L, -53_000L, 71_000L)
    private const val MIN_ABOVE_CHANCE = 0.35
    private const val INSIDE_MIN_MATCHED = 0.9
    private const val INSIDE_MISS_RATIO = 0.4
    private const val MIN_THIRD = 0.7

    /** Line starts only; subtitles cut into lines differently are the overlap aligner's job. */
    fun find(reference: List<SubtitleSyncCue>, target: List<SubtitleSyncCue>): SmartSyncFit? {
        val normalizedReference = normalizeSmartSyncCues(reference)
        val normalizedTarget = normalizeSmartSyncCues(target)
        if (normalizedReference.size < MIN_CUES || normalizedTarget.size < MIN_CUES) return null
        return fit(normalizedReference, normalizedTarget, inside = false)
    }

    /** JavaScript's Math.round (halves round up), so results match the Hisense app. */
    private fun jsRound(value: Double): Long = floor(value + 0.5).toLong()

    internal fun fit(reference: List<SubtitleSyncCue>, target: List<SubtitleSyncCue>, inside: Boolean): SmartSyncFit? {
        val starts = reference.map { it.startTimeMs }.sorted().toLongArray()
        val spans = reference.sortedBy { it.startTimeMs }
        val longest = spans.maxOfOrNull { it.endTimeMs - it.startTimeMs } ?: 0L

        fun nearest(timeMs: Long): Long {
            var low = 0
            var high = starts.size - 1
            while (low < high) {
                val mid = (low + high) ushr 1
                if (starts[mid] < timeMs) low = mid + 1 else high = mid
            }
            var best = starts[low]
            if (low > 0 && abs(starts[low - 1] - timeMs) < abs(best - timeMs)) best = starts[low - 1]
            return best
        }

        // The shifts many lines agree on (insertion order kept, like the JavaScript Map).
        val bins = LinkedHashMap<Long, Int>()
        for (cue in target) {
            var index = 0
            while (index < starts.size && starts[index] < cue.startTimeMs - MAX_OFFSET_MS) index += 1
            while (index < starts.size && starts[index] <= cue.startTimeMs + MAX_OFFSET_MS) {
                val bin = jsRound((starts[index] - cue.startTimeMs).toDouble() / BIN_MS)
                bins[bin] = (bins[bin] ?: 0) + 1
                index += 1
            }
        }
        fun smooth(bin: Long): Int = (bins[bin - 1] ?: 0) + (bins[bin] ?: 0) + (bins[bin + 1] ?: 0)
        val minVotes = max(8, jsRound(target.size * 0.05).toInt())
        val shifts = ArrayList<Long>()
        for ((bin, votes) in bins.keys.map { it to smooth(it) }.sortedByDescending { it.second }) {
            if (shifts.size >= MAX_SHIFTS || votes < minVotes) continue
            val shiftMs = bin * BIN_MS
            if (shifts.any { abs(it - shiftMs) < DISTINCT_MS }) continue
            shifts += shiftMs
        }
        if (shifts.isEmpty()) return null

        // Each shift refined to the middle of the differences that fall near it.
        val refined = shifts.map { shiftMs ->
            val diffs = ArrayList<Long>()
            for (cue in target) {
                val diff = nearest(cue.startTimeMs + shiftMs) - cue.startTimeMs
                if (abs(diff - shiftMs) <= BIN_MS * 2) diffs += diff
            }
            if (diffs.isEmpty()) shiftMs else diffs.sorted()[diffs.size shr 1]
        }

        fun lands(atMs: Long): Boolean {
            if (abs(nearest(atMs) - atMs) <= MATCH_MS) return true
            if (!inside) return false
            var low = 0
            var high = spans.size
            while (low < high) {
                val mid = (low + high) ushr 1
                if (spans[mid].startTimeMs <= atMs + MATCH_MS) low = mid + 1 else high = mid
            }
            var index = low - 1
            while (index >= 0 && spans[index].startTimeMs >= atMs - longest - MATCH_MS) {
                if (spans[index].endTimeMs + MATCH_MS >= atMs) return true
                index -= 1
            }
            return false
        }

        val count = refined.size
        val hits = Array(target.size) { line -> BooleanArray(count) { lands(target[line].startTimeMs + refined[it]) } }

        // Best shift per line in order (Viterbi): a miss costs 1, a change of shift costs more.
        var costs = IntArray(count) { if (hits[0][it]) 0 else 1 }
        val back = ArrayList<IntArray>(target.size)
        for (index in 1 until target.size) {
            val from = IntArray(count)
            val next = IntArray(count)
            for (state in 0 until count) {
                var bestCost = Int.MAX_VALUE
                var bestFrom = 0
                for (previous in 0 until count) {
                    val cost = costs[previous] + if (previous == state) 0 else SWITCH_PENALTY
                    if (cost < bestCost) {
                        bestCost = cost
                        bestFrom = previous
                    }
                }
                next[state] = bestCost + if (hits[index][state]) 0 else 1
                from[state] = bestFrom
            }
            back += from
            costs = next
        }
        var state = costs.indices.minBy { costs[it] }
        val path = IntArray(target.size)
        for (index in target.size - 1 downTo 0) {
            path[index] = state
            if (index > 0) state = back[index - 1][state]
        }

        var segments = 1
        for (index in 1 until path.size) if (path[index] != path[index - 1]) segments += 1
        val matched = IntArray(target.size) { if (hits[it][path[it]]) 1 else 0 }
        val ratio = matched.sum().toDouble() / target.size
        var thirdsPassed = 0
        for (third in 0 until 3) {
            val from = (third * target.size) / 3
            val to = if (third == 2) target.size else ((third + 1) * target.size) / 3
            val part = (from until to).sumOf { matched[it] }
            if (part.toDouble() / max(1, to - from) >= MIN_THIRD) thirdsPassed += 1
        }
        // Chance level: the same choice of shifts, moved by unrelated amounts (averaged
        // over three, so one lucky shift cannot skew it).
        val chance = CHANCE_SHIFTS_MS.sumOf { extraMs ->
            path.indices.count { lands(target[it].startTimeMs + refined[path[it]] + extraMs) }.toDouble() / target.size
        } / CHANCE_SHIFTS_MS.size
        // "Inside" lands by chance far more often, so there the misses must shrink to under
        // 40% of chance's misses.
        val farAboveChance = if (inside) {
            ratio >= INSIDE_MIN_MATCHED && 1 - ratio <= INSIDE_MISS_RATIO * (1 - chance)
        } else {
            ratio >= MIN_MATCHED && ratio - chance >= MIN_ABOVE_CHANCE
        }
        val confident = segments <= MAX_SEGMENTS && farAboveChance && thirdsPassed == 3

        val cues = target.mapIndexed { index, cue ->
            val shiftMs = refined[path[index]]
            val start = max(0L, cue.startTimeMs + shiftMs)
            AutoSyncRetimedCue(
                originalStartTimeMs = cue.startTimeMs,
                originalEndTimeMs = cue.endTimeMs,
                startTimeMs = start,
                endTimeMs = max(start + 1, cue.endTimeMs + shiftMs),
            )
        }
        val main = path.toList().groupingBy { it }.eachCount().entries.maxBy { it.value }.key
        return SmartSyncFit(
            confident = confident,
            source = if (inside) "piecewise-inside" else "piecewise",
            scale = 1.0,
            interceptMs = refined[main],
            ratio = ratio,
            chance = chance,
            segments = segments,
            thirdsPassed = thirdsPassed,
            cues = cues,
        )
    }
}
