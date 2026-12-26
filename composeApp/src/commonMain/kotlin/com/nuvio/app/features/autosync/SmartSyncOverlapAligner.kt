package com.nuvio.app.features.autosync

import com.nuvio.app.features.player.SubtitleSyncCue
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Smart subtitles, talking-time aligner (ported from the Hisense app's
 * findOverlapAutoSyncTimeline; the approach of the alass tool).
 *
 * Syncs a subtitle to the video's own subtitle by WHEN PEOPLE TALK, not line for line: the
 * video's subtitle marks the talking time, and the subtitle is moved so its lines cover as
 * much of it as possible. Each line may take its own shift, but every change of shift costs
 * a fixed penalty, so shifts only change where the timing really jumps. This covers what
 * line matching cannot: different line counts (lines split or joined differently), one
 * constant shift, a frame-rate stretch, jumps part-way, extra sign or song lines.
 *
 * Every shift between -3 and +3 minutes is tried for every line in 0.1 s steps and the best
 * total is found by dynamic programming. Accepted only when unmistakable: 80% of the lines
 * sit on talking time, the misses are under 40% of what the same lines miss when moved to
 * unrelated places, and under half of what the subtitle mirrored in time misses after the
 * same optimisation (a subtitle for another episode cannot pass).
 */
internal object SmartSyncOverlapAligner {
    private const val GRID_MS = 100.0
    private const val MAX_SHIFT_MS = 180_000.0
    private const val SHIFT_PENALTY_MS = 8_000.0
    private const val MAX_LINE_MS = 8_000.0
    private const val MIN_LINES = 20
    private const val MIN_ON_SPEECH = 0.8
    private const val MAX_MISS_VS_CHANCE = 0.4
    private const val MAX_SEGMENTS = 8
    private const val MAX_MISS_VS_NULL = 0.5
    private const val MAX_NULL_RATIO = 0.85
    private val CHANCE_SHIFTS_MS = doubleArrayOf(37_000.0, -53_000.0, 71_000.0, -89_000.0)
    private val FRAME_RATE_SCALES = doubleArrayOf(
        1.0, 25 / 23.976, 23.976 / 25, 25.0 / 24, 24.0 / 25, 24 / 23.976, 23.976 / 24,
    )

    private class Line(val start: Double, val end: Double)

    private class Fit(val scale: Double, val score: Double, val offsets: DoubleArray, val scaled: Array<Line>)

    private class Verdict(val ratio: Double, val chance: Double, val segments: Int, val confident: Boolean)

    /** Talking time of the video's subtitle on a 0.1 s grid, as a running total. */
    private class TalkingTime(reference: List<Line>, private val padMs: Double) {
        private val cells: Int
        private val total: IntArray

        init {
            val lastEnd = reference.maxOfOrNull { it.end } ?: 0.0
            cells = kotlin.math.ceil((lastEnd + padMs * 2) / GRID_MS).toInt() + 2
            val covered = ByteArray(cells)
            for (line in reference) {
                for (cell in toCell(line.start) until toCell(line.end)) covered[cell] = 1
            }
            total = IntArray(cells + 1)
            for (cell in 0 until cells) total[cell + 1] = total[cell] + covered[cell]
        }

        private fun toCell(ms: Double): Int =
            min(cells - 1, max(0, floor((ms + padMs) / GRID_MS).toInt()))

        /** Covered talking time between two moments, in ms. */
        fun covered(fromMs: Double, toMs: Double): Double {
            val from = toCell(fromMs)
            val to = toCell(toMs)
            return if (to > from) (total[to] - total[from]) * GRID_MS else 0.0
        }
    }

    fun find(reference: List<SubtitleSyncCue>, target: List<SubtitleSyncCue>): SmartSyncFit? {
        val referenceLines = reference.mapNotNull(::lineOf).sortedBy { it.start }
        // Same order and count as the player's lines (sorted, exact repeats dropped).
        val original = normalizeSmartSyncCues(target)
        if (referenceLines.size < MIN_LINES || original.size < MIN_LINES) return null
        val lines = original.map { lineOf(it)!! }
        val talking = TalkingTime(referenceLines, MAX_SHIFT_MS + MAX_LINE_MS)

        var bestFit: Fit? = null
        var bestVerdict: Verdict? = null
        for (scale in FRAME_RATE_SCALES) {
            val fit = alignAtScale(lines, talking, scale)
            val verdict = judge(fit, talking)
            val current = bestVerdict
            if (current == null || (verdict.confident && !current.confident) ||
                (verdict.confident == current.confident && fit.score > bestFit!!.score)
            ) {
                bestFit = fit
                bestVerdict = verdict
            }
            // Most subtitles are at the video's own speed: stop when that already fits.
            if (scale == 1.0 && verdict.confident) break
        }
        val fit = bestFit!!
        val verdict = bestVerdict!!
        // Null model at the chosen speed: how far pure optimisation gets without a match.
        // When even the mirrored copy sits on talking time almost everywhere, the video's
        // lines leave no silences to line up against, so nothing can be proven: refuse.
        val nullVerdict = judge(alignAtScale(mirrored(lines), talking, fit.scale), talking)
        val confident = verdict.confident && nullVerdict.ratio <= MAX_NULL_RATIO &&
            1 - verdict.ratio <= MAX_MISS_VS_NULL * (1 - nullVerdict.ratio)

        val cues = lines.indices.map { index ->
            val start = max(0L, jsRound(fit.scaled[index].start + fit.offsets[index]))
            val length = (original[index].endTimeMs - original[index].startTimeMs) * fit.scale
            AutoSyncRetimedCue(
                originalStartTimeMs = original[index].startTimeMs,
                originalEndTimeMs = original[index].endTimeMs,
                startTimeMs = start,
                endTimeMs = max(start + 1, jsRound(start + length)),
            )
        }
        val mainOffset = fit.offsets.toList().groupingBy { it }.eachCount().entries.maxBy { it.value }.key
        return SmartSyncFit(
            confident = confident,
            source = "overlap",
            scale = fit.scale,
            interceptMs = mainOffset.toLong(),
            ratio = verdict.ratio,
            chance = verdict.chance,
            segments = verdict.segments,
            nullRatio = nullVerdict.ratio,
            cues = cues,
        )
    }

    private fun jsRound(value: Double): Long = floor(value + 0.5).toLong()

    private fun lineOf(cue: SubtitleSyncCue): Line? {
        val start = cue.startTimeMs.toDouble()
        var end = cue.endTimeMs.toDouble()
        if (end <= start) end = start + 2_000.0
        return Line(start, min(end, start + MAX_LINE_MS))
    }

    private fun alignAtScale(
        lines: List<Line>,
        talking: TalkingTime,
        scale: Double,
        penalty: Double = SHIFT_PENALTY_MS,
    ): Fit {
        val steps = kotlin.math.round(MAX_SHIFT_MS / GRID_MS).toInt()
        val shifts = steps * 2 + 1
        val count = lines.size
        val scaled = Array(count) { Line(lines[it].start * scale, lines[it].end * scale) }
        // For each line and shift reached by a change of shift: the shift it changed from.
        val changedFrom = ShortArray(count * shifts) { (-1).toShort() }
        var previous = DoubleArray(shifts)
        var current = DoubleArray(shifts)
        val bestUpTo = DoubleArray(shifts)
        val bestUpToShift = ShortArray(shifts)
        for (index in 0 until count) {
            val start = scaled[index].start
            val end = scaled[index].end
            if (index > 0) {
                // Best previous total for every "up to shift k" in one pass.
                var best = Double.NEGATIVE_INFINITY
                var bestShift = 0
                for (shift in 0 until shifts) {
                    if (previous[shift] > best) {
                        best = previous[shift]
                        bestShift = shift
                    }
                    bestUpTo[shift] = best
                    bestUpToShift[shift] = bestShift.toShort()
                }
            }
            // Lines stay in order: this line may not start before the previous one, so a
            // change can only come from a shift at most (gap to the previous line) larger.
            val gapSteps = if (index > 0) floor((start - scaled[index - 1].start) / GRID_MS).toInt() else 0
            for (shift in 0 until shifts) {
                val offset = (shift - steps) * GRID_MS
                val gain = talking.covered(start + offset, end + offset)
                if (index == 0) {
                    current[shift] = gain
                    continue
                }
                val reach = min(shifts - 1, shift + gapSteps)
                val changed = bestUpTo[reach] - penalty
                if (previous[shift] >= changed) {
                    current[shift] = previous[shift] + gain
                } else {
                    current[shift] = changed + gain
                    changedFrom[index * shifts + shift] = bestUpToShift[reach]
                }
            }
            val swap = previous
            previous = current
            current = swap
        }
        var shift = 0
        for (candidate in 1 until shifts) if (previous[candidate] > previous[shift]) shift = candidate
        val score = previous[shift]
        val offsets = DoubleArray(count)
        for (index in count - 1 downTo 0) {
            offsets[index] = (shift - steps) * GRID_MS
            val from = if (index > 0) changedFrom[index * shifts + shift].toInt() else -1
            if (from >= 0) shift = from
        }
        return Fit(scale, score, offsets, scaled)
    }

    /**
     * The same subtitle mirrored in time (last line first): same number of lines, same
     * lengths and gaps, so the same freedom to fit, but no real match.
     */
    private fun mirrored(lines: List<Line>): List<Line> {
        val last = lines.maxOf { it.end }
        val first = lines.minOf { it.start }
        return lines.map { Line(first + last - it.end, first + last - it.start) }.sortedBy { it.start }
    }

    private fun judge(fit: Fit, talking: TalkingTime): Verdict {
        fun onSpeech(start: Double, end: Double, extraMs: Double = 0.0): Boolean =
            talking.covered(start + extraMs, end + extraMs) >= max(GRID_MS, (end - start) * 0.5)
        val count = fit.scaled.size
        var landed = 0
        for (index in 0 until count) {
            val line = fit.scaled[index]
            if (onSpeech(line.start + fit.offsets[index], line.end + fit.offsets[index])) landed += 1
        }
        val chance = CHANCE_SHIFTS_MS.sumOf { extraMs ->
            var hits = 0
            for (index in 0 until count) {
                val line = fit.scaled[index]
                if (onSpeech(line.start + fit.offsets[index], line.end + fit.offsets[index], extraMs)) hits += 1
            }
            hits.toDouble() / count
        } / CHANCE_SHIFTS_MS.size
        var segments = 1
        for (index in 1 until count) if (fit.offsets[index] != fit.offsets[index - 1]) segments += 1
        val ratio = landed.toDouble() / count
        val confident = ratio >= MIN_ON_SPEECH && 1 - ratio <= MAX_MISS_VS_CHANCE * (1 - chance) &&
            segments <= MAX_SEGMENTS
        return Verdict(ratio, chance, segments, confident)
    }
}
