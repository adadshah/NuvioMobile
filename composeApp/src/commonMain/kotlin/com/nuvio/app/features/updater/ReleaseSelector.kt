package com.nuvio.app.features.updater

internal object ReleaseSelector {
    private val prereleaseNamePattern = Regex(
        "(?:^|[\\s._-])(alpha|beta|rc|preview)(?:[\\s._-]|$)",
        RegexOption.IGNORE_CASE
    )

    // The Moseyo Android release workflow wraps the plain version string (e.g.
    // "1.1.0-beta.2") in its own tag/name format so the GitHub release stays
    // unique and readable: tag "android-1.1.0-beta.2-b161", name
    // "Moseyo for Android 1.1.0-beta.2 (build 161)". Unwrap that back to the
    // plain version before handing it to VersionUtils, which only understands
    // a bare semantic version string.
    private val androidTagPattern = Regex("^android-(.+)-b\\d+(?:-r\\d+)?$")
    private val androidNamePattern = Regex("^Moseyo for Android (.+) \\(build \\d+\\)$")
    private val androidTagBuildPattern = Regex("-b(\\d+)(?:-r\\d+)?$")
    private val androidNameBuildPattern = Regex("\\(build (\\d+)\\)")

    fun eligibleReleases(
        releases: List<GitHubReleaseDto>,
        channel: UpdateChannel
    ): List<GitHubReleaseDto> = releases
        .asSequence()
        .filterNot(GitHubReleaseDto::draft)
        .mapNotNull { release ->
            val version = releaseVersion(release) ?: return@mapNotNull null
            ReleaseCandidate(
                release = release,
                version = version,
                prerelease = isPrerelease(release, version)
            )
        }
        .filter { candidate -> channel == UpdateChannel.BETA || !candidate.prerelease }
        .sortedByDescending(ReleaseCandidate::version)
        .map(ReleaseCandidate::release)
        .toList()

    // The clean version string VersionUtils can parse: either the whole
    // tag/name as-is (any release that already uses a bare semver tag, e.g.
    // a future iOS-style release), or the unwrapped Moseyo Android format.
    internal fun cleanVersionTag(release: GitHubReleaseDto): String? {
        val fromTag = release.tagName
            ?.let { androidTagPattern.find(it)?.groupValues?.get(1) ?: it }
            ?.takeIf { VersionUtils.parse(it) != null }
        if (fromTag != null) return fromTag
        return release.name
            ?.let { androidNamePattern.find(it)?.groupValues?.get(1) ?: it }
            ?.takeIf { VersionUtils.parse(it) != null }
    }

    private fun releaseVersion(release: GitHubReleaseDto): SemanticVersion? =
        cleanVersionTag(release)?.let(VersionUtils::parse)

    // Two releases can carry the identical marketing version string (e.g. two
    // Android-only point releases both tagged "1.1.0-beta.2"), so pull the
    // build number back out to break that tie. Tag wins ("android-1.1.0-beta.2-b163",
    // or with a tag-collision suffix "-b161-r9"); falls back to the release
    // name's "(build 163)" when the tag doesn't carry one.
    internal fun buildNumber(release: GitHubReleaseDto): Int? {
        val fromTag = release.tagName?.let { androidTagBuildPattern.find(it)?.groupValues?.get(1) }
        val raw = fromTag ?: release.name?.let { androidNameBuildPattern.find(it)?.groupValues?.get(1) }
        return raw?.toIntOrNull()
    }

    private fun isPrerelease(
        release: GitHubReleaseDto,
        version: SemanticVersion
    ): Boolean = release.prerelease ||
        version.prerelease.isNotEmpty() ||
        prereleaseNamePattern.containsMatchIn(release.name.orEmpty())

    private data class ReleaseCandidate(
        val release: GitHubReleaseDto,
        val version: SemanticVersion,
        val prerelease: Boolean
    )
}
