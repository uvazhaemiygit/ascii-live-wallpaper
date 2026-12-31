package com.asciiwallpaper

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/**
 * Opt-in source of track/artist/album art for the HAND style.
 *
 * The user enables this service explicitly in Android's notification-access
 * settings. Only media-session metadata and media notifications are read; no
 * notification text is stored or sent anywhere. The service never keeps the
 * wallpaper alive on its own and is a normal system-bound listener.
 *
 * Notification extras come from arbitrary third-party apps and may contain
 * custom Parcelables or an [android.graphics.drawable.Icon] under keys that
 * usually hold a Bitmap. Reading them can therefore throw BadParcelableException
 * or ClassCastException. Because this service shares the app process with the
 * live wallpaper, an uncaught exception here would kill the wallpaper too, so
 * every callback and every notification read is isolated and all work runs on
 * a background thread.
 */
class MusicNotificationListener : NotificationListenerService() {
    companion object {
        private const val TAG = "MusicListener"
        private const val REFRESH_DEBOUNCE_MS = 120L
        private const val PLAYBACK_POLL_MS = 450L
        // Album art and title/artist are only needed when the track changes,
        // not on every playback-position poll. Reading MediaMetadata also
        // parcels the artwork over binder, so keep that cadence low and rely
        // on notification callbacks for immediate track changes.
        private const val METADATA_POLL_MS = 1_500L
        private const val META_TITLE = "android.media.metadata.TITLE"
        private const val META_ARTIST = "android.media.metadata.ARTIST"
        private const val META_ALBUM_ARTIST = "android.media.metadata.ALBUM_ARTIST"
        private const val META_ALBUM_ART = "android.media.metadata.ALBUM_ART"
        private const val META_ART = "android.media.metadata.ART"

        fun hasNotificationAccess(context: Context): Boolean {
            return try {
                val enabled = android.provider.Settings.Secure.getString(
                    context.contentResolver,
                    "enabled_notification_listeners"
                ) ?: return false
                val component = ComponentName(
                    context,
                    MusicNotificationListener::class.java
                )
                enabled.split(':').any { entry ->
                    ComponentName.unflattenFromString(entry) == component
                }
            } catch (_: Throwable) {
                false
            }
        }
    }

    @Volatile
    private var lastPosted: StatusBarNotification? = null
    @Volatile
    private var connected = false
    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null
    private var lastMetadataRefreshMs = 0L

    private val refreshRunnable = Runnable {
        try {
            refresh(includeMetadata = true)
        } catch (t: Throwable) {
            Log.w(TAG, "Cannot refresh music metadata", t)
        }
    }

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!connected) return
            val now = SystemClock.uptimeMillis()
            val includeMetadata = now - lastMetadataRefreshMs >= METADATA_POLL_MS
            try {
                refresh(includeMetadata)
            } catch (t: Throwable) {
                Log.w(TAG, "Cannot poll playback state", t)
            }
            schedulePoll()
        }
    }

    override fun onCreate() {
        super.onCreate()
        try {
            val thread = HandlerThread("music-listener")
            thread.start()
            workerThread = thread
            workerHandler = Handler(thread.looper)
        } catch (t: Throwable) {
            Log.w(TAG, "Music listener worker unavailable", t)
        }
    }

    override fun onDestroy() {
        connected = false
        workerHandler?.removeCallbacksAndMessages(null)
        workerHandler = null
        val thread = workerThread
        workerThread = null
        if (thread != null) {
            try {
                thread.quitSafely()
            } catch (_: Throwable) {
                try {
                    thread.quit()
                } catch (_: Throwable) {
                    Unit
                }
            }
        }
        super.onDestroy()
    }

    override fun onListenerConnected() {
        try {
            super.onListenerConnected()
        } catch (t: Throwable) {
            Log.w(TAG, "onListenerConnected failed", t)
        }
        connected = true
        lastMetadataRefreshMs = 0L
        scheduleRefresh(0L)
        schedulePoll()
    }

    override fun onListenerDisconnected() {
        try {
            super.onListenerDisconnected()
        } catch (t: Throwable) {
            Log.w(TAG, "onListenerDisconnected failed", t)
        }
        connected = false
        lastMetadataRefreshMs = 0L
        workerHandler?.removeCallbacks(refreshRunnable)
        workerHandler?.removeCallbacks(pollRunnable)
        lastPosted = null
        try {
            MusicMetadataStore.clear(applicationContext)
        } catch (t: Throwable) {
            Log.w(TAG, "Cannot clear music metadata", t)
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        try {
            if (!isMediaNotification(sbn.notification)) return
            lastPosted = sbn
            scheduleRefresh(REFRESH_DEBOUNCE_MS)
        } catch (t: Throwable) {
            // A notification with unreadable extras must never take down the
            // listener (and with it the wallpaper in the same process).
            Log.d(TAG, "Ignoring unreadable notification: ${t.message}")
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        try {
            val removedMedia = lastPosted?.key == sbn.key ||
                isMediaNotification(sbn.notification)
            if (!removedMedia) return
            if (lastPosted?.key == sbn.key) lastPosted = null
            scheduleRefresh(REFRESH_DEBOUNCE_MS)
        } catch (t: Throwable) {
            Log.d(TAG, "Ignoring unreadable removed notification: ${t.message}")
        }
    }

    private fun scheduleRefresh(delayMs: Long) {
        val handler = workerHandler
        if (handler != null) {
            try {
                handler.removeCallbacks(refreshRunnable)
                if (handler.postDelayed(refreshRunnable, delayMs)) return
            } catch (t: Throwable) {
                Log.w(TAG, "Cannot schedule music refresh", t)
            }
        }
        // Worker unavailable (for example during shutdown): still refresh, but
        // keep the caller's thread alive by containing every failure.
        try {
            refresh(includeMetadata = true)
        } catch (t: Throwable) {
            Log.w(TAG, "Cannot refresh music metadata", t)
        }
    }

    private fun schedulePoll() {
        if (!connected) return
        val handler = workerHandler ?: return
        try {
            handler.removeCallbacks(pollRunnable)
            handler.postDelayed(pollRunnable, PLAYBACK_POLL_MS)
        } catch (_: Throwable) {
            Unit
        }
    }

    private fun isMediaNotification(notification: Notification?): Boolean {
        if (notification == null) return false
        return try {
            if (notification.category == Notification.CATEGORY_TRANSPORT) return true
            val extras = notification.extras ?: return false
            extras.containsKey(META_TITLE) ||
                extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
        } catch (_: Throwable) {
            false
        }
    }

    private fun refresh(includeMetadata: Boolean = true) {
        val context = applicationContext ?: return
        if (includeMetadata) {
            lastMetadataRefreshMs = SystemClock.uptimeMillis()
        }
        // Prefer the active MediaSession metadata and playback state: it is
        // more complete than notification extras, carries the playback clock
        // needed for karaoke subtitles and usually has album art even when
        // the notification itself only shows a small icon.
        val session = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            readMediaSessionReflectively(includeMetadata)
        } else {
            null
        }
        // Between metadata polls only refresh the lightweight playback clock.
        // This keeps karaoke timing accurate without re-reading album art.
        if (!includeMetadata) {
            if (session != null && session.hasPlayback) {
                try {
                    MusicMetadataStore.updatePlaybackClock(
                        session.positionMs,
                        session.updateElapsedMs,
                        session.speed,
                        session.playing
                    )
                } catch (t: Throwable) {
                    Log.w(TAG, "Cannot store session playback state", t)
                }
            }
            return
        }
        if (session != null && session.hasMetadata) {
            try {
                MusicMetadataStore.update(
                    context,
                    session.title,
                    session.artist,
                    session.albumArt
                )
                if (session.hasPlayback) {
                    MusicMetadataStore.updatePlayback(
                        session.durationMs,
                        session.positionMs,
                        session.updateElapsedMs,
                        session.speed,
                        session.playing
                    )
                } else {
                    MusicMetadataStore.clearPlayback()
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Cannot store session metadata", t)
            }
            return
        }
        if (session != null && session.hasPlayback) {
            try {
                MusicMetadataStore.updatePlayback(
                    session.durationMs,
                    session.positionMs,
                    session.updateElapsedMs,
                    session.speed,
                    session.playing
                )
            } catch (t: Throwable) {
                Log.w(TAG, "Cannot store session playback state", t)
            }
        }

        val notifications = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                activeNotifications?.toList().orEmpty()
            } else {
                listOfNotNull(lastPosted)
            }
        } catch (t: Throwable) {
            Log.d(TAG, "activeNotifications unavailable: ${t.message}")
            listOfNotNull(lastPosted)
        }
        var found = false
        for (sbn in notifications) {
            val handled = try {
                readNotificationMetadata(context, sbn)
            } catch (t: Throwable) {
                Log.d(TAG, "Skipping unreadable notification: ${t.message}")
                false
            }
            if (handled) {
                found = true
                break
            }
        }
        if (found) {
            if (session == null || !session.hasPlayback) {
                MusicMetadataStore.clearPlayback()
            }
            return
        }
        // If an active media session still reports playback state (even
        // without metadata) keep its playback clock; only clear everything
        // when no session or notification remains.
        if (session != null && session.hasPlayback) {
            try {
                MusicMetadataStore.update(context, "", "", null)
            } catch (t: Throwable) {
                Log.w(TAG, "Cannot clear stale session metadata", t)
            }
            return
        }
        try {
            MusicMetadataStore.clear(context)
        } catch (t: Throwable) {
            Log.w(TAG, "Cannot clear music metadata", t)
        }
    }

    private fun readNotificationMetadata(
        context: Context,
        sbn: StatusBarNotification?
    ): Boolean {
        if (sbn == null) return false
        val notification = try {
            sbn.notification
        } catch (_: Throwable) {
            null
        } ?: return false
        if (!isMediaNotification(notification)) return false
        val extras = notification.extras ?: return false
        val title = firstText(extras, META_TITLE, Notification.EXTRA_TITLE)
        val artist = firstText(
            extras,
            META_ARTIST,
            META_ALBUM_ARTIST,
            Notification.EXTRA_TEXT
        )
        if (title.isBlank() && artist.isBlank()) return false
        val art = firstBitmap(extras, META_ALBUM_ART)
            ?: firstBitmap(extras, META_ART)
            ?: firstBitmap(extras, Notification.EXTRA_LARGE_ICON)
        MusicMetadataStore.update(context, title, artist, art)
        return true
    }

    private fun firstText(extras: Bundle, vararg keys: String): String {
        for (key in keys) {
            val value = try {
                extras.get(key)
            } catch (_: Throwable) {
                null
            }
            if (value is CharSequence) {
                val text = value.toString()
                if (text.isNotBlank()) return text
            }
        }
        return ""
    }

    private fun firstBitmap(extras: Bundle, key: String): Bitmap? {
        return try {
            val value = extras.get(key)
            val bitmap = value as? Bitmap ?: return null
            if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
                null
            } else {
                bitmap
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun readMediaSessionReflectively(
        includeMetadata: Boolean
    ): MediaSessionSnapshot? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return null
        return try {
            val reader = Class.forName(
                "com.asciiwallpaper.MediaSessionMetadataReader"
            )
            val method = reader.getMethod(
                "read",
                Context::class.java,
                Class::class.java,
                java.lang.Boolean.TYPE
            )
            method.invoke(
                null,
                applicationContext,
                MusicNotificationListener::class.java,
                includeMetadata
            ) as? MediaSessionSnapshot
        } catch (t: Throwable) {
            Log.d(TAG, "MediaSession metadata unavailable: ${t.message}")
            null
        }
    }
}
