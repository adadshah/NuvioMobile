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
    private val androidTagPattern = Regex("^android-(.+)-b\\d+$")
    private val androidNamePattern = Regex("^Moseyo for Android (.+) \\(build \\d+\\)$")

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
