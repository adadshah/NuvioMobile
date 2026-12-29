package com.nuvio.app.features.trailer

actual object TrailerPlaybackResolver {
    private val extractor by lazy { InAppYouTubeExtractor() }

    // Moseyo: the home YouTube helper first (kept up to date with YouTube), the built-in
    // extractor only when no helper is set up or it can't play the video.
    actual suspend fun resolveFromYouTubeUrl(youtubeUrl: String): TrailerPlaybackSource? {
        if (youtubeUrl.isBlank()) return null
        HomeHelperTrailerSource.playlistUrl(youtubeUrl)?.let { return TrailerPlaybackSource(videoUrl = it) }
        return extractor.extractPlaybackSource(youtubeUrl)
    }

    actual suspend fun resolveSingleUrlFromYouTubeUrl(youtubeUrl: String): String? {
        if (youtubeUrl.isBlank()) return null
        HomeHelperTrailerSource.playlistUrl(youtubeUrl)?.let { return it }
        return extractor.extractSingleUrl(youtubeUrl)
    }
}
