package com.nuvio.app.features.autosync

import com.nuvio.app.features.player.SubtitleSyncCue
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Smart subtitles (the Hisense app's subtitle sync, ported). Shared result of its two
 * extra fits, the piecewise fit and the talking-time (overlap) aligner. [cues] keep the
 * order and count of the subtitle's lines after [normalizeSmartSyncCues].
 */
internal data class SmartSyncFit(
    val confident: Boolean,
    /** "piecewise", "piecewise-inside" or "overlap". */
    val source: String,
    val scale: Double,
    /** The shift most lines use. */
    val interceptMs: Long,
    /** Share of lines that land (on a video line, or on talking time). */
    val ratio: Double,
    /** Share that land by chance with the same shifts moved to unrelated places. */
    val chance: Double,
    val segments: Int,
    /** Overlap only: how well the subtitle mirrored in time fits; null for piecewise. */
    val nullRatio: Double? = null,
    val thirdsPassed: Int = 3,
    val cues: List<AutoSyncRetimedCue>,
) {
    val maxShiftMs: Long
        get() = cues.maxOfOrNull { abs(it.startTimeMs - it.originalStartTimeMs) } ?: 0L
}

/**
 * The subtitle's lines in milliseconds, sorted (start, then end), exact repeats dropped:
 * the same order the player keeps, so fitted cues line up with its lines. Lines without a
 * usable end get 2 s.
 */
internal fun normalizeSmartSyncCues(cues: List<SubtitleSyncCue>): List<SubtitleSyncCue> {
    val normalized = cues.map { cue ->
        val start = max(0L, cue.startTimeMs)
        SubtitleSyncCue(
            startTimeMs = start,
            endTimeMs = max(start + 1, if (cue.endTimeMs > start) cue.endTimeMs else start + 2_000L),
            text = cue.text,
        )
    }.sortedWith(compareBy<SubtitleSyncCue> { it.startTimeMs }.thenBy { it.endTimeMs })
    val unique = ArrayList<SubtitleSyncCue>(normalized.size)
    var previous: SubtitleSyncCue? = null
    for (cue in normalized) {
        if (previous != null && previous.startTimeMs == cue.startTimeMs &&
            previous.endTimeMs == cue.endTimeMs && previous.text == cue.text
        ) continue
        unique += cue
        previous = cue
    }
    return unique
}

/**
 * When the video's own subtitle gives line starts only, each line runs on to the next one,
 * which hides every silence. Real lengths are then estimated from the text (reading speed,
 * about 0.06 s a character, 1 to 6 s), never past the next line. Lines with real ends are
 * kept as they are.
 */
internal fun withRealisticLineEnds(cues: List<SubtitleSyncCue>): List<SubtitleSyncCue> {
    val sorted = cues.sortedBy { it.startTimeMs }
    if (sorted.size < 2) return cues
    var touching = 0
    for (index in 0 until sorted.size - 1) {
        if (abs(sorted[index].endTimeMs - sorted[index + 1].startTimeMs) <= 100L) touching += 1
    }
    if (touching < (sorted.size - 1) * 0.6) return cues
    val markup = Regex("<[^>]*>|\\{[^}]*\\}|\\\\N|\\s+")
    return sorted.mapIndexed { index, cue ->
        val characters = cue.text.replace(markup, "").length
        val lengthMs = (min(6.0, max(1.0, 0.6 + characters * 0.06)) * 1000).roundToLong()
        val next = sorted.getOrNull(index + 1)
        val end = min(cue.startTimeMs + lengthMs, next?.let { it.startTimeMs - 50L } ?: Long.MAX_VALUE)
        cue.copy(endTimeMs = max(cue.startTimeMs + 300L, end))
    }
}

/** The fit as the phone's timeline result, so the player applies it like any other. */
internal fun SmartSyncFit.toTimelineRetimeResult(): AutoSyncTimelineRetimeResult =
    AutoSyncTimelineRetimeResult(
        cues = cues,
        groups = emptyList(),
        targetCoverage = ratio,
        referenceCoverage = 0.0,
        skippedTargetCues = 0,
        skippedReferenceCues = 0,
        longestTargetSkipRun = 0,
        averageGroupCost = 0.0,
        oneToOneGroups = 0,
        oneToTwoGroups = 0,
        twoToOneGroups = 0,
        oneToThreeGroups = 0,
        threeToOneGroups = 0,
        twoToTwoGroups = 0,
        confident = confident,
        alignmentSource = source,
        alignmentScale = scale,
        alignmentInterceptMs = interceptMs.toDouble(),
        activityScore = ratio,
        activityMargin = 0.0,
        coverageSegmentsPassed = thirdsPassed,
        rejectReason = if (confident) null else "smart-$source-not-confident",
    )
