package com.asciiwallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/**
 * Process-wide snapshot of the currently playing track.
 *
 * The wallpaper service and the notification listener live in the same app
 * process, so a tiny volatile snapshot is enough for the renderer to pick up
 * new title/artist/album-art data without binding to a media browser or
 * polling a ContentProvider. The data is persisted to app-private storage so
 * a process restart does not lose the last known track before the listener
 * rebinds.
 */
object MusicMetadataStore {
    private const val TAG = "MusicMetadataStore"
    private const val PREFS = "music_metadata"
    private const val KEY_TITLE = "title"
    private const val KEY_ARTIST = "artist"
    private const val KEY_REVISION = "revision"
    private const val ART_FILE = "music_album_art.png"
    private const val MAX_ART_SIDE = 512
    private const val MAX_TEXT_LENGTH = 100

    data class TrackInfo(
        val title: String = "",
        val artist: String = "",
        val albumArt: Bitmap? = null,
        val revision: Int = 0
    ) {
        val hasText: Boolean
            get() = title.isNotBlank() || artist.isNotBlank()

        /** Bottom label in the HAND style: "<track>-<artist>". */
        val label: String
            get() = when {
                title.isNotBlank() && artist.isNotBlank() -> "$title-$artist"
                title.isNotBlank() -> title
                else -> artist
            }
    }

    /**
     * Latest playback clock snapshot from the active media session. Position
     * is extrapolated from [updateElapsedMs] while playing, which keeps the
     * karaoke cursor smooth even if the player publishes state rarely.
     */
    data class PlaybackInfo(
        val known: Boolean = false,
        val durationMs: Long = 0L,
        val positionMs: Long = 0L,
        val updateElapsedMs: Long = 0L,
        val speed: Float = 1f,
        val playing: Boolean = false
    ) {
        fun positionAt(nowElapsedMs: Long): Long {
            var pos = positionMs
            if (playing && updateElapsedMs > 0L && nowElapsedMs > updateElapsedMs) {
                val speedSafe = if (speed > 0.01f && speed < 8f) speed else 1f
                pos += ((nowElapsedMs - updateElapsedMs) * speedSafe).toLong()
            }
            if (pos < 0L) pos = 0L
            if (durationMs > 0L && pos > durationMs) pos = durationMs
            return pos
        }
    }

    @Volatile
    private var current = TrackInfo()
    @Volatile
    private var playback = PlaybackInfo()
    private var restored = false

    fun snapshot(): TrackInfo = current

    fun playback(): PlaybackInfo = playback

    fun updatePlayback(
        durationMs: Long,
        positionMs: Long,
        updateElapsedMs: Long,
        speed: Float,
        playing: Boolean
    ) {
        try {
            playback = PlaybackInfo(
                known = true,
                durationMs = durationMs.coerceAtLeast(0L),
                positionMs = positionMs.coerceAtLeast(0L),
                updateElapsedMs = updateElapsedMs.coerceAtLeast(0L),
                speed = if (speed > 0.01f && speed < 8f) speed else 1f,
                playing = playing
            )
        } catch (_: Throwable) {
            Unit
        }
    }

    /**
     * Updates only the playback clock from a lightweight poll whose media
     * snapshot deliberately omitted [MediaMetadata]. Keep the duration from
     * the last full metadata read so the track identity used for lyrics does
     * not flap between a real duration and zero on every alternate poll.
     */
    fun updatePlaybackClock(
        positionMs: Long,
        updateElapsedMs: Long,
        speed: Float,
        playing: Boolean
    ) {
        updatePlayback(
            durationMs = playback.durationMs,
            positionMs = positionMs,
            updateElapsedMs = updateElapsedMs,
            speed = speed,
            playing = playing
        )
    }

    fun clearPlayback() {
        val previous = playback
        if (!previous.known && !previous.playing) return
        playback = PlaybackInfo()
    }

    fun restore(context: Context) {
        if (restored) return
        synchronized(this) {
            if (restored) return
            restored = true
            try {
                val appContext = context.applicationContext ?: context
                val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val title = sanitizeText(prefs.getString(KEY_TITLE, "").orEmpty())
                val artist = sanitizeText(prefs.getString(KEY_ARTIST, "").orEmpty())
                val revision = prefs.getInt(KEY_REVISION, 0)
                if (title.isBlank() && artist.isBlank() && revision == 0) return
                val artFile = File(appContext.filesDir, ART_FILE)
                val art = if (artFile.isFile) {
                    try {
                        BitmapFactory.decodeFile(artFile.absolutePath)
                    } catch (_: Throwable) {
                        null
                    }
                } else {
                    null
                }
                current = TrackInfo(title, artist, art, revision)
            } catch (t: Throwable) {
                Log.w(TAG, "Cannot restore music metadata", t)
            }
        }
    }

    @Synchronized
    fun update(context: Context, title: String, artist: String, albumArt: Bitmap?) {
        try {
            val cleanTitle = sanitizeText(title)
            val cleanArtist = sanitizeText(artist)
            val previous = current
            val sameText = previous.title == cleanTitle && previous.artist == cleanArtist
            if (sameText && (albumArt == null || previous.albumArt != null)) {
                // Nothing changed; avoid replacing the art reference every time a
                // notification update (progress, actions, etc.) arrives.
                return
            }
            val squareArt = albumArt?.let { toSquareArt(it) }
            val nextArt = when {
                squareArt != null -> squareArt
                sameText -> previous.albumArt
                else -> null
            }
            val nextRevision = (previous.revision + 1).coerceAtLeast(1)
            current = TrackInfo(
                title = cleanTitle,
                artist = cleanArtist,
                albumArt = nextArt,
                revision = nextRevision
            )
            val appContext = context.applicationContext ?: context
            try {
                appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY_TITLE, cleanTitle)
                    .putString(KEY_ARTIST, cleanArtist)
                    .putInt(KEY_REVISION, nextRevision)
                    .apply()
                val target = File(appContext.filesDir, ART_FILE)
                if (nextArt != null) {
                    val temporary = File(appContext.filesDir, "$ART_FILE.tmp")
                    FileOutputStream(temporary).use { output ->
                        nextArt.compress(Bitmap.CompressFormat.PNG, 100, output)
                        output.flush()
                    }
                    if (target.exists()) target.delete()
                    temporary.renameTo(target)
                } else if (target.exists()) {
                    target.delete()
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Cannot persist music metadata", t)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Cannot update music metadata", t)
        }
    }

    @Synchronized
    fun clear(context: Context? = null) {
        try {
            val previous = current
            val priorPlayback = playback
            if (previous.title.isBlank() && previous.artist.isBlank() &&
                previous.albumArt == null && !priorPlayback.known &&
                !priorPlayback.playing
            ) {
                return
            }
            current = TrackInfo(
                title = "",
                artist = "",
                albumArt = null,
                revision = (previous.revision + 1).coerceAtLeast(1)
            )
            playback = PlaybackInfo()
            val appContext = context?.applicationContext ?: return
            try {
                appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY_TITLE, "")
                    .putString(KEY_ARTIST, "")
                    .putInt(KEY_REVISION, current.revision)
                    .apply()
                val target = File(appContext.filesDir, ART_FILE)
                if (target.exists()) target.delete()
            } catch (_: Throwable) {
                Unit
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Cannot clear music metadata", t)
        }
    }

    private fun sanitizeText(raw: String): String {
        val collapsed = raw.trim().replace(Regex("\\s+"), " ")
        return if (collapsed.length <= MAX_TEXT_LENGTH) {
            collapsed
        } else {
            collapsed.take(MAX_TEXT_LENGTH).trimEnd()
        }
    }

    private fun toSquareArt(source: Bitmap): Bitmap? {
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return null
        var prepared: Bitmap? = null
        return try {
            // Scale very large artwork down before allocating the square crop,
            // otherwise an 8K cover can briefly allocate hundreds of megabytes.
            val longSide = maxOf(source.width, source.height)
            val working = if (longSide > MAX_ART_SIDE * 2) {
                val scale = (MAX_ART_SIDE * 2).toFloat() / longSide
                val width = (source.width * scale).roundToInt().coerceAtLeast(1)
                val height = (source.height * scale).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(source, width, height, true).also {
                    if (it !== source) prepared = it
                }
            } else {
                source
            }
            val side = minOf(working.width, working.height)
            val left = (working.width - side) / 2
            val top = (working.height - side) / 2
            val square = Bitmap.createBitmap(working, left, top, side, side)
            val scaled = if (side > MAX_ART_SIDE) {
                Bitmap.createScaledBitmap(square, MAX_ART_SIDE, MAX_ART_SIDE, true)
                    .also { if (it !== square) square.recycle() }
            } else {
                square
            }
            // Keep an opaque, software-readable copy; some media apps publish
            // hardware bitmaps that cannot be uploaded by every wallpaper
            // Canvas implementation.
            val copy = scaled.copy(Bitmap.Config.ARGB_8888, false)
            scaled.recycle()
            copy
        } catch (_: Throwable) {
            null
        } finally {
            prepared?.let { bitmap ->
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
    }
}
