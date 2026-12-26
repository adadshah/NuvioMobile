package com.nuvio.app.features.autosync

import com.nuvio.app.features.player.SubtitleSyncCue
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Smart subtitles: the Hisense app's subtitle sync cases (scripts/test-subtitle-overlap-sync.mjs),
 * same generator and cases. Real subtitles (any line breaks, shifts, jumps, frame rate,
 * extra or missing lines) must sync to the right place; other episodes' subtitles must be
 * refused.
 */
class SmartSyncTest {
    private class Span(val s: Double, val e: Double, val truth: Double? = null)

    private class Generator(private var seed: Long = 3) {
        fun rnd(): Double {
            seed = (seed * 16807) % 2147483647
            return seed / 2147483647.0
        }

        fun episode(n: Int = 420, gapMax: Double = 4500.0): List<Span> {
            val out = ArrayList<Span>()
            var t = 3000.0
            repeat(n) {
                t += 300 + rnd() * gapMax
                val d = 900 + rnd() * 2200
                out += Span(t, t + d)
                t += d
            }
            return out
        }

        /** Cut into lines differently: join neighbours with [pj], split long ones with [ps]. */
        fun cut(speech: List<Span>, pj: Double, ps: Double, noise: Double): List<Span> {
            val out = ArrayList<Span>()
            var i = 0
            while (i < speech.size) {
                val a = speech[i]
                if (rnd() < pj && i + 1 < speech.size && speech[i + 1].s - a.e < 1200) {
                    out += Span(a.s, speech[i + 1].e, a.s)
                    i += 2
                    continue
                }
                if (rnd() < ps && a.e - a.s > 1800) {
                    val m = (a.s + a.e) / 2
                    out += Span(a.s, m, a.s)
                    out += Span(m, a.e, m)
                    i += 1
                    continue
                }
                out += Span(a.s, a.e, a.s)
                i += 1
            }
            return out.map { c ->
                val j = (rnd() - 0.5) * noise
                Span(c.s + j, c.e + j, c.truth)
            }
        }

        /** The video's lines with lengths estimated from text: off by up to +/-40%. */
        fun estimatedEnds(ref: List<Span>): List<Span> = ref.mapIndexed { i, c ->
            val guess = c.s + (c.e - c.s) * (0.6 + rnd() * 0.8)
            Span(c.s, if (i + 1 < ref.size) min(guess, ref[i + 1].s - 50) else guess)
        }
    }

    private fun jsRound(value: Double): Long = floor(value + 0.5).toLong()

    private fun cues(list: List<Span>) = list.map { SubtitleSyncCue(jsRound(it.s), jsRound(it.e), "") }

    private fun mod(list: List<Span>, f: (Double) -> Double) = list.map { Span(f(it.s), f(it.e), it.truth) }

    private val failures = ArrayList<String>()

    private fun run(g: Generator, name: String, ref: List<Span>, target: List<Span>, truth: ((Span) -> Double?)?) {
        runOne(name, ref, target, truth)
        runOne("$name (estimated ends)", g.estimatedEnds(ref), target, truth)
    }

    private fun runOne(name: String, ref: List<Span>, target: List<Span>, truth: ((Span) -> Double?)?) {
        val fit = SmartSyncOverlapAligner.find(cues(ref), cues(target))
        var right = 0
        if (fit != null && truth != null) {
            val byStart = target.sortedBy { it.s }
            fit.cues.forEachIndexed { index, cue ->
                val want = truth(byStart[index])
                if (want != null && abs(cue.startTimeMs - want) <= 700) right += 1
            }
        }
        val ok = if (truth != null) {
            fit != null && fit.confident && right.toDouble() / target.size >= 0.9
        } else {
            !(fit != null && fit.confident)
        }
        if (!ok) failures += "$name: confident=${fit?.confident} ratio=${fit?.ratio} chance=${fit?.chance} " +
            "null=${fit?.nullRatio} segments=${fit?.segments} placed=${right.toDouble() / target.size}"
    }

    @Test
    fun talkingTimeAlignerSyncsRealSubtitlesAndRefusesOtherEpisodes() {
        val g = Generator()
        val sp = g.episode()
        val ref = g.cut(sp, 0.5, 0.0, 150.0) // the video's subtitle joins lines
        fun base() = g.cut(sp, 0.0, 0.3, 500.0) // the subtitle splits lines, own timing
        val mid = sp[160].s
        val byTruth: (Span) -> Double? = { it.truth }

        run(g, "delay 2.3s", ref, mod(base()) { it + 2300 }, byTruth)
        run(g, "shift 140s", ref, mod(base()) { it + 140000 }, byTruth)
        run(g, "jump 31s at opening", ref, mod(base()) { if (it < mid) it else it - 31000 }, byTruth)
        val m2 = sp[300].s
        run(g, "two jumps", ref, mod(base()) { if (it < mid) it + 1500 else if (it < m2) it - 31000 else it - 95000 }, byTruth)
        run(g, "25 vs 23.976 fps", ref, mod(base()) { it * (23.976 / 25) + 4000 }, byTruth)
        val withSigns = mod(base()) { it + 9000 } + List(50) {
            val s = 5000 + g.rnd() * 1.6e6
            Span(s, s + 2500, null)
        }
        run(g, "extra 50 sign lines", ref, withSigns, byTruth)
        val sixty = base().filter { g.rnd() < 0.6 }.map { Span(it.s - 7000, it.e - 7000, it.truth) }
        run(g, "only 60% of lines", ref, sixty, byTruth)
        for (k in 0 until 8) {
            val other = g.episode(380 + k * 20, 3000.0 + k * 400)
            run(g, "other episode $k", ref, g.cut(other, 0.0, 0.3, 500.0), null)
        }
        val dense = g.episode(600, 1200.0)
        run(g, "other, very dense", ref, g.cut(dense, 0.0, 0.2, 300.0), null)

        assertTrue(failures.isEmpty(), "talking-time cases failed:\n" + failures.joinToString("\n"))
    }

    @Test
    fun piecewiseFollowsAJumpAndRefusesAnotherEpisode() {
        val g = Generator(seed = 11)
        val sp = g.episode(400)
        val reference = cues(sp)
        val mid = sp[200].s
        // Same lines, 31 s earlier from the middle on (a shorter recap), small timing noise.
        val jumped = sp.map { line ->
            val shift = if (line.s < mid) 0.0 else -31000.0
            val noise = (g.rnd() - 0.5) * 200
            Span(line.s + shift + noise, line.e + shift + noise, line.s)
        }
        val fit = SmartSyncPiecewise.find(reference, cues(jumped))
        assertTrue(fit != null && fit.confident, "jump not accepted: $fit")
        val placed = fit.cues.zip(jumped.sortedBy { it.s }).count { (cue, line) -> abs(cue.startTimeMs - line.truth!!) <= 500 }
        assertTrue(placed >= jumped.size * 0.95, "only $placed of ${jumped.size} lines placed right")

        val other = cues(g.episode(400, 3800.0))
        val refused = SmartSyncPiecewise.find(reference, other)
        assertTrue(refused == null || !refused.confident, "another episode accepted: $refused")
    }

    @Test
    fun lineEndsAreEstimatedOnlyWhenLinesRunIntoEachOther() {
        val touching = listOf(
            SubtitleSyncCue(0, 5_000, "Hello"),
            SubtitleSyncCue(5_000, 12_000, "A much longer line of dialogue here"),
            SubtitleSyncCue(12_000, 14_000, "Bye"),
        )
        val estimated = withRealisticLineEnds(touching)
        assertEquals(1_000L, estimated[0].endTimeMs) // 5 characters -> 1 s minimum
        assertTrue(estimated[1].endTimeMs < 12_000L) // ends before the next line now
        val real = listOf(SubtitleSyncCue(0, 1_500, "a"), SubtitleSyncCue(4_000, 6_000, "b"), SubtitleSyncCue(9_000, 9_800, "c"))
        assertEquals(real, withRealisticLineEnds(real))
    }

    @Test
    fun machineTranslatedSubtitlesAreRecognised() {
        assertTrue(SmartSubtitleRules.isMachineTranslated("Little.Fockers.2010.1080p.BluRay vtwin88cube"))
        assertTrue(SmartSubtitleRules.isMachineTranslated(null, "Arabic (AI translated)"))
        assertTrue(SmartSubtitleRules.isMachineTranslated("Machine-Translated", null))
        assertTrue(!SmartSubtitleRules.isMachineTranslated("Little.Fockers.2010.BluRay.mora", "https://x/ara/4101549.srt"))
        assertTrue(!SmartSubtitleRules.isMachineTranslated("Said trained"))
    }

    @Test
    fun voteChoosesTheSubtitleMostOthersAgreeWith() {
        val g = Generator(seed = 21)
        val release = g.episode(300).map { it.s.toLong() }
        fun noisy(shiftMs: Long) = release.map { it + shiftMs + ((g.rnd() - 0.5) * 120).toLong() }.sorted().toLongArray()
        val otherRelease = g.episode(300, 3800.0).map { it.s.toLong() }.toLongArray()
        val entries = listOf(
            SmartSyncConsensus.Entry("selected-other-cut", otherRelease, candidate = true, order = -1),
            SmartSyncConsensus.Entry("a", noisy(0), candidate = true, order = 0),
            SmartSyncConsensus.Entry("b", noisy(0), candidate = true, order = 1),
            SmartSyncConsensus.Entry("c", noisy(0), candidate = true, order = 2),
        )
        val winner = SmartSyncConsensus.pick(entries)
        assertEquals("a", winner?.key)
        assertEquals(2, winner?.votes)
        // Nobody agrees with anybody: no guess.
        val loners = listOf(
            SmartSyncConsensus.Entry("x", g.episode(300).map { it.s.toLong() }.toLongArray(), true, 0),
            SmartSyncConsensus.Entry("y", g.episode(300, 3800.0).map { it.s.toLong() }.toLongArray(), true, 1),
        )
        assertEquals(null, SmartSyncConsensus.pick(loners))
    }
}
