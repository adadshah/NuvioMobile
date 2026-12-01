package com.nuvio.app.features.updater

import kotlin.test.assertEquals
import kotlin.test.Test

class ReleaseSelectorTest {
    @Test
    fun `stable channel excludes GitHub and tag prereleases`() {
        val releases = listOf(
            release("1.1.0-beta.2", prerelease = true),
            release("1.1.0-beta.1"),
            release("1.0.1"),
            release("1.0.0")
        )

        val selected = ReleaseSelector.eligibleReleases(releases, UpdateChannel.STABLE)

        assertEquals(listOf("1.0.1", "1.0.0"), selected.map { it.tagName })
    }

    @Test
    fun `beta channel prefers final promotion over its betas`() {
        val releases = listOf(
            release("1.1.0-beta.10", prerelease = true),
            release("1.1.0"),
            release("1.1.0-beta.9", prerelease = true)
        )

        val selected = ReleaseSelector.eligibleReleases(releases, UpdateChannel.BETA)

        assertEquals(
            listOf("1.1.0", "1.1.0-beta.10", "1.1.0-beta.9"),
            selected.map { it.tagName }
        )
    }

    @Test
    fun `legacy release title marks beta without tag suffix`() {
        val releases = listOf(
            release(tag = "0.7.18", name = "Beta 0.7.18 Hotfix"),
            release(tag = "0.7.17")
        )

        val selected = ReleaseSelector.eligibleReleases(releases, UpdateChannel.STABLE)

        assertEquals(listOf("0.7.17"), selected.map { it.tagName })
    }

    @Test
    fun `moseyo android workflow tag and name are unwrapped to a clean version`() {
        val stable = GitHubReleaseDto(
            tagName = "android-1.2.0-b165",
            name = "Moseyo for Android 1.2.0 (build 165)"
        )
        val beta = GitHubReleaseDto(
            tagName = "android-1.1.0-beta.2-b161",
            name = "Moseyo for Android 1.1.0-beta.2 (build 161)"
        )

        assertEquals("1.2.0", ReleaseSelector.cleanVersionTag(stable))
        assertEquals("1.1.0-beta.2", ReleaseSelector.cleanVersionTag(beta))

        assertEquals(
            listOf("android-1.2.0-b165"),
            ReleaseSelector.eligibleReleases(listOf(stable, beta), UpdateChannel.STABLE).map { it.tagName }
        )
        assertEquals(
            listOf("android-1.1.0-beta.2-b161", "android-1.2.0-b165"),
            ReleaseSelector.eligibleReleases(listOf(stable, beta), UpdateChannel.BETA)
                .sortedBy { it.tagName }
                .map { it.tagName }
        )
    }

    @Test
    fun `build number is read from the tag, including a tag-collision suffix`() {
        val plain = GitHubReleaseDto(tagName = "android-1.1.0-beta.2-b163")
        val rerun = GitHubReleaseDto(tagName = "android-1.1.0-beta.2-b161-r9")
        val nameOnly = GitHubReleaseDto(tagName = "1.0.0", name = "Moseyo for Android 1.0.0 (build 42)")

        assertEquals(163, ReleaseSelector.buildNumber(plain))
        assertEquals(161, ReleaseSelector.buildNumber(rerun))
        assertEquals(42, ReleaseSelector.buildNumber(nameOnly))
    }

    @Test
    fun `drafts and invalid tags are excluded`() {
        val releases = listOf(
            release("1.2.0", draft = true),
            release("nightly"),
            release("1.1.0")
        )

        val selected = ReleaseSelector.eligibleReleases(releases, UpdateChannel.BETA)

        assertEquals(listOf("1.1.0"), selected.map { it.tagName })
    }

    private fun release(
        tag: String,
        name: String = tag,
        draft: Boolean = false,
        prerelease: Boolean = false
    ) = GitHubReleaseDto(
        tagName = tag,
        name = name,
        draft = draft,
        prerelease = prerelease
    )
}
