package com.nuvio.app.features.updater

import com.nuvio.app.features.addons.httpRequestRaw
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.updates_github_api_error
import org.jetbrains.compose.resources.getString

@Serializable
internal data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String? = null,
    val name: String? = null,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("html_url") val htmlUrl: String? = null,
    val assets: List<GitHubAssetDto> = emptyList(),
)

@Serializable
internal data class GitHubAssetDto(
    val name: String,
    @SerialName("browser_download_url") val browserDownloadUrl: String,
    val size: Long? = null,
    @SerialName("content_type") val contentType: String? = null,
)

internal class NoChannelReleaseException : IllegalStateException()

internal object AppUpdaterRepository {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    // A list of recent Android releases that every Android build writes into the repo
    // (updates/android-releases.json, same fields as GitHub's releases API). Served from
    // GitHub's file CDN, which has no hourly limit - unlike api.github.com, which allows
    // 60 requests an hour per internet address and so refuses (403) on mobile networks where
    // many customers share one address. The API is only the fallback now.
    private const val FEED_URL =
        "https://raw.githubusercontent.com/adadshah/NuvioMobile/cmp-rewrite/updates/android-releases.json"

    suspend fun getLatestChannelUpdate(channel: UpdateChannel): Result<AppUpdate> {
        val fromFeed = runCatching {
            val response = httpRequestRaw(
                method = "GET",
                url = FEED_URL,
                headers = mapOf("User-Agent" to "Moseyo"),
                body = "",
            )
            currentCoroutineContext().ensureActive()
            check(response.status in 200..299) { "feed ${response.status}" }
            val releases = json.decodeFromString<List<GitHubReleaseDto>>(response.body)
            check(releases.isNotEmpty()) { "feed empty" }
            selectFromReleases(releases, channel, AppUpdaterPlatform.getSupportedAbis())
                ?: throw NoChannelReleaseException()
        }
        if (fromFeed.isSuccess || fromFeed.exceptionOrNull() is NoChannelReleaseException) return fromFeed
        return getFromApi(channel)
    }

    private suspend fun getFromApi(channel: UpdateChannel): Result<AppUpdate> = runCatching {
        val response = httpRequestRaw(
            method = "GET",
            url = "https://api.github.com/repos/adadshah/NuvioMobile/${releasePath(channel)}",
            headers = mapOf(
                "Accept" to "application/vnd.github+json",
                "User-Agent" to "Moseyo",
            ),
            body = "",
        )
        currentCoroutineContext().ensureActive()
        if (response.status == 404) throw NoChannelReleaseException()
        if (response.status !in 200..299) {
            error(getString(Res.string.updates_github_api_error, response.status))
        }
        selectUpdate(response.body, channel, AppUpdaterPlatform.getSupportedAbis())
            ?: throw NoChannelReleaseException()
    }

    internal fun releasePath(channel: UpdateChannel): String = when (channel) {
        UpdateChannel.STABLE -> "releases/latest"
        UpdateChannel.BETA -> "releases?per_page=100"
    }

    internal fun selectUpdate(
        responseBody: String,
        channel: UpdateChannel,
        supportedAbis: List<String>,
    ): AppUpdate? {
        val releases = when (channel) {
            UpdateChannel.STABLE -> listOf(json.decodeFromString<GitHubReleaseDto>(responseBody))
            UpdateChannel.BETA -> json.decodeFromString<List<GitHubReleaseDto>>(responseBody)
        }
        return selectFromReleases(releases, channel, supportedAbis)
    }

    internal fun selectFromReleases(
        releases: List<GitHubReleaseDto>,
        channel: UpdateChannel,
        supportedAbis: List<String>,
    ): AppUpdate? {
        return ReleaseSelector.eligibleReleases(releases, channel).firstNotNullOfOrNull { release ->
            val asset = chooseBestApkAsset(release.assets, supportedAbis) ?: return@firstNotNullOfOrNull null
            val tag = ReleaseSelector.cleanVersionTag(release) ?: release.name.orEmpty()
            AppUpdate(
                tag = tag,
                title = release.name?.takeIf { it.isNotBlank() } ?: tag,
                notes = release.body.orEmpty(),
                releaseUrl = release.htmlUrl,
                assetName = asset.name,
                assetUrl = asset.browserDownloadUrl,
                assetSizeBytes = asset.size,
                buildNumber = ReleaseSelector.buildNumber(release),
            )
        }
    }

    private fun chooseBestApkAsset(
        assets: List<GitHubAssetDto>,
        supportedAbis: List<String>,
    ): GitHubAssetDto? {
        val apkAssets = assets.filter { asset ->
            asset.name.endsWith(".apk", ignoreCase = true) ||
                asset.contentType == "application/vnd.android.package-archive"
        }
        for (abi in supportedAbis) {
            apkAssets.firstOrNull { it.name.contains(abi, ignoreCase = true) }?.let { return it }
        }
        return apkAssets.firstOrNull { asset ->
            val name = asset.name.lowercase()
            name.contains("universal") || name.contains("all")
        } ?: apkAssets.firstOrNull()
    }
}
