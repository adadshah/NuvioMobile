package com.nuvio.app.features.autosync

/**
 * Smart subtitles' subtitle rules (from the Hisense app).
 *
 * Subtitles known to be machine/AI translated (usually made from the English file of the same
 * release, so the timing fits perfectly but the language reads badly) are never listed,
 * picked or switched to; the next preferred language is used instead. Known means: wording in
 * the name or link, or an uploader known to post machine translations in bulk.
 */
internal object SmartSubtitleRules {
    private val MACHINE_TRANSLATION_UPLOADERS = listOf("vtwin88cube")

    private val MACHINE_TRANSLATION_WORDING = listOf(
        Regex("machine[\\s._-]*translat", RegexOption.IGNORE_CASE),
        Regex("\\bai[\\s._-]*translat", RegexOption.IGNORE_CASE),
        Regex("auto(?:matic(?:ally)?)?[\\s._-]*translat", RegexOption.IGNORE_CASE),
        Regex("google[\\s._-]*translat", RegexOption.IGNORE_CASE),
        Regex("deepl[\\s._-]*translat", RegexOption.IGNORE_CASE),
    )

    /** True when any of [texts] (name, id, link, release, uploader) marks a machine translation. */
    fun isMachineTranslated(vararg texts: String?): Boolean {
        val joined = texts.filterNotNull().joinToString(" ")
        if (joined.isBlank()) return false
        val lower = joined.lowercase()
        if (MACHINE_TRANSLATION_UPLOADERS.any { lower.contains(it) }) return true
        return MACHINE_TRANSLATION_WORDING.any { it.containsMatchIn(joined) }
    }

    fun isMachineTranslated(candidate: AutoSyncSubtitleCandidate): Boolean =
        isMachineTranslated(candidate.name, candidate.url)
}
