package com.asciiwallpaper

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock

/**
 * API 21+ MediaSession metadata and playback reader. Kept in its own class so
 * the notification listener can load safely on Android 4.4, where the media
 * session framework classes do not exist. The listener invokes this class
 * reflectively after checking Build.VERSION.SDK_INT.
 */
object MediaSessionMetadataReader {
    @JvmStatic
    fun read(context: Context, listenerClass: Class<*>): MediaSessionSnapshot? =
        read(context, listenerClass, true)

    @JvmStatic
    fun read(
        context: Context,
        listenerClass: Class<*>,
        includeMetadata: Boolean
    ): MediaSessionSnapshot? {
        return try {
            val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE)
                as? MediaSessionManager ?: return null
            val component = ComponentName(context, listenerClass)
            val sessions: List<MediaController> = manager.getActiveSessions(component)
            val now = SystemClock.elapsedRealtime()
            var best: MediaSessionSnapshot? = null
            var bestScore = -1
            for (controller in sessions) {
                try {
                    val metadata = if (includeMetadata) {
                        try {
                            controller.metadata
                        } catch (_: Throwable) {
                            null
                        }
                    } else {
                        null
                    }
                    val state = try {
                        controller.playbackState
                    } catch (_: Throwable) {
                        null
                    }
                    val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
                    val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                        ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                        ?: ""
                    val art = if (includeMetadata) {
                        metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                    } else {
                        null
                    }
                    val hasText = title.isNotBlank() || artist.isNotBlank()
                    val playing = state?.state == PlaybackState.STATE_PLAYING
                    val hasPlayback = state != null &&
                        state.state != PlaybackState.STATE_NONE &&
                        state.state != PlaybackState.STATE_ERROR &&
                        state.state != PlaybackState.STATE_STOPPED
                    if (!hasText && !playing &&
                        !(hasPlayback && !includeMetadata)
                    ) {
                        continue
                    }
                    var duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
                    if (duration < 0L) duration = 0L
                    var position = state?.position ?: 0L
                    if (position < 0L) position = 0L
                    var updateElapsed = state?.lastPositionUpdateTime ?: 0L
                    if (updateElapsed <= 0L) updateElapsed = now
                    var speed = state?.playbackSpeed ?: 1f
                    if (speed <= 0.01f || speed >= 8f) speed = 1f
                    val snapshot = MediaSessionSnapshot(
                        title = title,
                        artist = artist,
                        albumArt = art,
                        hasPlayback = hasPlayback,
                        durationMs = duration,
                        positionMs = position,
                        updateElapsedMs = updateElapsed,
                        speed = speed,
                        playing = playing && hasPlayback
                    )
                    var score = 0
                    // Prefer a session that has metadata and is actively
                    // playing, but never let a metadata-less playing session
                    // outrank a paused one with real track information.
                    if (hasText) score += 4
                    if (hasPlayback) score += 1
                    if (playing) score += 2
                    if (score > bestScore) {
                        bestScore = score
                        best = snapshot
                    }
                } catch (_: Throwable) {
                    // One broken media session must not hide the others.
                }
            }
            best
        } catch (_: Throwable) {
            null
        }
    }
}
