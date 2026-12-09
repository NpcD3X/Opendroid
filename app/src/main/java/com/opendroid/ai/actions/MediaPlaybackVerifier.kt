package com.opendroid.ai.actions

import android.content.Context
import android.media.MediaMetadata
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Verifies that a media app actually started the requested content.
 *
 * Opening an app or a search URL is not evidence of playback. Active media
 * sessions are used because they expose playback state without scraping an
 * account's UI or recording private content in logs.
 */
interface MediaPlaybackVerifier {
    suspend fun awaitVerifiedPlayback(
        context: Context,
        app: String,
        query: String
    ): Boolean
}

@Singleton
class AndroidMediaPlaybackVerifier @Inject constructor() : MediaPlaybackVerifier {

    override suspend fun awaitVerifiedPlayback(
        context: Context,
        app: String,
        query: String
    ): Boolean {
        // Reading other apps' media sessions needs the notification-listener permission,
        // which this app no longer has. Playback can't be verified, so this fails closed.
        return false
    }

    companion object {
        internal fun isTargetApp(packageName: String, app: String): Boolean {
            return when (app.lowercase()) {
                "spotify" -> packageName == SPOTIFY_PACKAGE
                "youtube" -> packageName == YOUTUBE_PACKAGE || packageName == YOUTUBE_MUSIC_PACKAGE
                else -> true
            }
        }

        internal fun matchesQuery(metadata: MediaMetadata?, query: String): Boolean {
            if (query.isBlank()) return metadata != null
            metadata ?: return false

            val searchableMetadata = listOf(
                metadata.getString(MediaMetadata.METADATA_KEY_TITLE),
                metadata.getString(MediaMetadata.METADATA_KEY_ARTIST),
                metadata.getString(MediaMetadata.METADATA_KEY_ALBUM)
            ).filterNotNull().joinToString(" ").normalizeForSearch()

            if (searchableMetadata.isBlank()) return false
            val normalizedQuery = query.normalizeForSearch()
            return searchableMetadata.contains(normalizedQuery) ||
                normalizedQuery.split(' ').filter(String::isNotBlank).all(searchableMetadata::contains)
        }

        private fun String.normalizeForSearch(): String =
            lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().replace(Regex("\\s+"), " ")

        private const val SPOTIFY_PACKAGE = "com.spotify.music"
        private const val YOUTUBE_PACKAGE = "com.google.android.youtube"
        private const val YOUTUBE_MUSIC_PACKAGE = "com.google.android.apps.youtube.music"
    }
}
