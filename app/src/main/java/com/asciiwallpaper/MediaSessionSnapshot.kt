package com.asciiwallpaper

import android.graphics.Bitmap

/**
 * Plain snapshot produced by [MediaSessionMetadataReader]. It deliberately
 * avoids any API 21 media-session types so the notification listener can
 * reference it on Android 4.4 without loading unavailable framework classes.
 */
data class MediaSessionSnapshot(
    val title: String = "",
    val artist: String = "",
    val albumArt: Bitmap? = null,
    val hasPlayback: Boolean = false,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val updateElapsedMs: Long = 0L,
    val speed: Float = 1f,
    val playing: Boolean = false
) {
    val hasMetadata: Boolean
        get() = title.isNotBlank() || artist.isNotBlank()
}
