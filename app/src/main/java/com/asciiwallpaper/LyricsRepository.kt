package com.asciiwallpaper

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Normalised query passed to the online lyrics providers. */
data class LyricsTrack(
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Int
) {
    val cacheKey: String
        get() = LyricsRepository.normalize(artist) + "\u0001" +
            LyricsRepository.normalize(title) + "\u0001" + durationSec
}

/**
 * Online synced-lyrics lookup and cache.
 *
 * The lookup mirrors the well-known open lyrics services (LRCLIB primary,
 * LRCMUX, NetEase, BetterLyrics, Binimum and QQ Music as fallbacks) and keeps
 * only synced line/word data. Instrumental or plain-only responses are
 * treated as "no subtitles" so the HAND and NOTHING scenes stay untouched.
 */
object LyricsRepository {
    private const val TAG = "LyricsRepository"
    private const val CACHE_VERSION = 1
    private const val MAX_DURATION_DIFF = 4
    private const val MAX_MEMORY_ENTRIES = 24
    private const val FETCH_TIMEOUT_MS = 12_000L
    private const val MISS_TTL_MS = 120_000L
    private const val CONNECT_TIMEOUT_MS = 4000
    private const val READ_TIMEOUT_MS = 6000

    private val NOT_WORD = Pattern.compile("[^\\p{L}\\p{N}]+")
    private val AUDIO_EXT = Pattern.compile(
        "\\.(mp3|m4a|flac|ogg|oga|opus|wav|aac|alac|wma)$",
        Pattern.CASE_INSENSITIVE
    )
    private val TOPIC_CHANNEL = Pattern.compile(
        "\\s+-\\s+Topic$",
        Pattern.CASE_INSENSITIVE
    )
    private val DECORATION = Pattern.compile(
        "\\s*[(\\[][^)\\]]*(official|lyric|video|audio|visualizer|remaster|hq|hd)[^)\\]]*[)\\]]",
        Pattern.CASE_INSENSITIVE
    )
    private val BRACKETS = Pattern.compile(
        "\\s*[(\\[（【][^)\\]）】]*[)\\]）】]"
    )
    private val TIME_PREFIX = Pattern.compile("^(?:\\[\\d{1,3}:[\\d:.\\-]+])+")
    private val META_TAG = Pattern.compile("^\\[[a-zA-Z#]+:.*]$")
    private val CJK_CREDIT = Pattern.compile(
        "^[\\u4e00-\\u9fff\\u3040-\\u30ff\\s/&·]{1,16}[:：]"
    )
    private val LATIN_CREDIT = Pattern.compile(
        "^(?:lyrics|music|words|composed|arranged|produced|written|lyricist|composer|arranger|producer)(?:\\s+by)?\\s*[:：]",
        Pattern.CASE_INSENSITIVE
    )
    private val PREAMBLE_CREDIT = Pattern.compile("^[^:：]{1,40}：")
    private val WORD_TAG = Pattern.compile("<\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?>")
    private val PROMO = Pattern.compile(
        "https?://|www\\.|t\\.me/|\\b[\\w-]+\\.(?:com|net|org|ru|su|ua|by|kz|io|me|to|fm|cc|co|lc|ly|gg|tv|info|biz|xyz|club|top|site|online|pro|app|link|music)\\b|(?:^|\\s)@\\w{3,}",
        Pattern.CASE_INSENSITIVE
    )
    private val ENTITY = Pattern.compile("&(#\\d+|#x[0-9a-fA-F]+|amp|quot|apos|lt|gt);")

    data class Snapshot(val key: String, val lyrics: Lyrics?, val loading: Boolean)

    private sealed class ProviderResult {
        data class Found(val lyrics: Lyrics) : ProviderResult()
        object Instrumental : ProviderResult()
        object None : ProviderResult()
    }

    private enum class Provider {
        LRCLIB, LRCMUX, DEEZER, NETEASE, BETTER_LYRICS, BINIMUM, QQ_MUSIC
    }

    private data class HttpResult(val code: Int, val body: String?)

    private val DEEZER_QUERY =
        "query TrackLyrics(\$trackId: String!) { track(trackId: \$trackId) { lyrics { text synchronizedLines { milliseconds line } synchronizedWordByWordLines { start words { start end word } } } } }"

    private val memory = Collections.synchronizedMap(
        object : LinkedHashMap<String, Lyrics>(MAX_MEMORY_ENTRIES, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, Lyrics>?
            ): Boolean = size > MAX_MEMORY_ENTRIES
        }
    )
    private val results = Collections.synchronizedMap(
        object : LinkedHashMap<String, Snapshot>(64, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, Snapshot>?
            ): Boolean = size > 64
        }
    )
    private val misses = Collections.synchronizedMap(
        object : LinkedHashMap<String, Long>(64, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, Long>?
            ): Boolean = size > 96
        }
    )
    private val inFlight = Collections.synchronizedSet(HashSet<String>())
    private val coordinatorPool = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "lyrics-coordinator").apply { isDaemon = true }
    }
    // Cached rather than fixed: cancelled HTTP calls can linger until their
    // socket timeout, and skipping to a new track must not queue its lookup
    // behind them.
    private val providerPool = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "lyrics-provider").apply { isDaemon = true }
    }
    private val deezerLock = Any()
    @Volatile
    private var deezerToken: String? = null
    private var deezerTokenAt = 0L

    @Volatile
    private var cacheDir: File? = null

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            initialized = true
            try {
                cacheDir = File(context.applicationContext.filesDir, "lyrics_cache")
            } catch (_: Throwable) {
                cacheDir = null
            }
        }
    }

    fun normalize(s: String?): String {
        if (s.isNullOrEmpty()) return ""
        return NOT_WORD.matcher(s.lowercase(Locale.ROOT)).replaceAll("")
    }

    fun buildTrack(title: String, artist: String, durationMs: Long): LyricsTrack? {
        var t = title.trim()
        var a = artist.trim()
        if (t.isEmpty() && a.isEmpty()) return null
        // Some players put "Artist - Title" into the title field.
        if (a.isEmpty()) {
            val dash = t.indexOf(" - ")
            if (dash > 0) {
                a = t.substring(0, dash).trim()
                t = t.substring(dash + 3).trim()
            }
        }
        t = AUDIO_EXT.matcher(t).replaceFirst("").replace('_', ' ').trim()
        val deco = DECORATION.matcher(t).replaceAll("").trim()
        if (deco.isNotEmpty()) t = deco
        val topic = TOPIC_CHANNEL.matcher(a).replaceFirst("").trim()
        if (topic.isNotEmpty()) a = topic
        if (t.isEmpty()) return null
        return LyricsTrack(
            title = t,
            artist = a,
            album = "",
            durationSec = if (durationMs > 0) (durationMs / 1000L).toInt() else 0
        )
    }

    fun request(context: Context, track: LyricsTrack): Snapshot {
        init(context)
        val key = track.cacheKey
        val now = System.currentTimeMillis()
        results[key]?.let { snap ->
            if (snap.loading || snap.lyrics != null) return snap
            val missAt = misses[key]
            if (missAt == null || now - missAt < MISS_TTL_MS) return snap
            // The cached miss has expired: allow a fresh online lookup.
            results.remove(key)
            misses.remove(key)
        }
        memory[key]?.let { lyr ->
            val snap = Snapshot(key, lyr, false)
            results[key] = snap
            return snap
        }
        val missAt = misses[key]
        if (missAt != null && now - missAt < MISS_TTL_MS) {
            val snap = Snapshot(key, null, false)
            results[key] = snap
            return snap
        }
        if (missAt != null) misses.remove(key)
        val loading = Snapshot(key, null, true)
        synchronized(inFlight) {
            results[key] = loading
            if (inFlight.add(key)) {
                try {
                    coordinatorPool.execute { fetch(track, key) }
                } catch (_: Throwable) {
                    inFlight.remove(key)
                    results[key] = Snapshot(key, null, false)
                }
            }
        }
        return results[key] ?: loading
    }

    private fun publish(key: String, lyrics: Lyrics) {
        memory[key] = lyrics
        results[key] = Snapshot(key, lyrics, false)
        misses.remove(key)
    }

    /** Returns the latest cached state for [key] without starting a lookup. */
    fun lookupState(key: String): Snapshot? = results[key]

    private fun fetch(track: LyricsTrack, key: String) {
        try {
            val disk = if (memory[key] == null) readDisk(key) else null
            if (disk != null) {
                publish(key, disk)
                return
            }
            if (memory[key] != null) {
                results[key] = Snapshot(key, memory[key], false)
                return
            }
            val best = fetchOnline(track, key)
            if (best != null) {
                publish(key, best)
                writeDisk(key, best)
            } else {
                misses[key] = System.currentTimeMillis()
                results[key] = Snapshot(key, null, false)
            }
        } catch (t: Throwable) {
            Log.d(TAG, "Lyrics lookup failed: ${t.message}")
            misses[key] = System.currentTimeMillis()
            results[key] = Snapshot(key, null, false)
        } finally {
            inFlight.remove(key)
        }
    }

    private fun fetchOnline(track: LyricsTrack, key: String): Lyrics? {
        val completion = ExecutorCompletionService<ProviderResult>(providerPool)
        val futures = ArrayList<Future<ProviderResult>>()
        for (provider in Provider.values()) {
            futures.add(completion.submit {
                try {
                    fetchProvider(provider, track)
                } catch (_: Throwable) {
                    ProviderResult.None
                }
            })
        }
        val deadline = System.nanoTime() + FETCH_TIMEOUT_MS * 1_000_000L
        var pending = futures.size
        var best: Lyrics? = null
        var publishedEarly = false
        var anyInstrumental = false
        while (pending > 0) {
            val remaining = deadline - System.nanoTime()
            if (remaining <= 0L) break
            val future = try {
                completion.poll(remaining, TimeUnit.NANOSECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                break
            } ?: break
            pending--
            val outcome = try {
                future.get()
            } catch (_: Throwable) {
                ProviderResult.None
            }
            when (outcome) {
                is ProviderResult.Found -> {
                    val candidate = outcome.lyrics
                    if (best == null || (candidate.timedWords && !best.timedWords)) {
                        best = candidate
                        if (candidate.timedWords || !publishedEarly) {
                            publish(key, candidate)
                            publishedEarly = true
                        }
                        if (candidate.timedWords) break
                    }
                }
                ProviderResult.Instrumental -> anyInstrumental = true
                ProviderResult.None -> Unit
            }
        }
        for (future in futures) {
            try {
                future.cancel(true)
            } catch (_: Throwable) {
                Unit
            }
        }
        if (best != null) return best
        // All providers agreed there is nothing usable; remember the miss.
        if (anyInstrumental) {
            // same no-subtitle result as not found
        }
        return null
    }

    private fun fetchProvider(provider: Provider, track: LyricsTrack): ProviderResult {
        return try {
            when (provider) {
                Provider.LRCLIB -> requestLrclib(track)
                Provider.LRCMUX -> requestLrcmux(track)
                Provider.DEEZER -> requestDeezer(track)
                Provider.NETEASE -> requestNetEase(track)
                Provider.BETTER_LYRICS -> requestBetterLyrics(track)
                Provider.BINIMUM -> requestBinimum(track)
                Provider.QQ_MUSIC -> requestQqMusic(track)
            }
        } catch (_: Throwable) {
            ProviderResult.None
        }
    }

    // ------------------------------------------------------------------
    // Providers
    // ------------------------------------------------------------------

    private fun requestLrclib(q: LyricsTrack): ProviderResult {
        if (q.artist.isNotBlank()) {
            val params = ArrayList<Pair<String, String>>()
            params.add("artist_name" to q.artist)
            params.add("track_name" to q.title)
            if (q.album.isNotBlank()) params.add("album_name" to q.album)
            if (q.durationSec > 0) params.add("duration" to q.durationSec.toString())
            val body = httpGet(urlWith("https://lrclib.net/api/get", params))
            if (body != null) {
                val json = try {
                    JSONObject(body)
                } catch (_: Throwable) {
                    null
                }
                if (json != null) {
                    val result = fromLrclib(json, q)
                    if (result != ProviderResult.None) return result
                }
            }
        }
        val params = ArrayList<Pair<String, String>>()
        params.add("track_name" to q.title)
        if (q.artist.isNotBlank()) params.add("artist_name" to q.artist)
        val body = httpGet(urlWith("https://lrclib.net/api/search", params)) ?: return ProviderResult.None
        val array = try {
            JSONArray(body)
        } catch (_: Throwable) {
            return ProviderResult.None
        }
        var best: ProviderResult = ProviderResult.None
        var bestScore = Int.MIN_VALUE
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val candidateTitle = o.optString("trackName", "")
            val candidateArtist = o.optString("artistName", "")
            val candidateDuration = Math.round(o.optDouble("duration", 0.0)).toInt()
            if (!plausible(q, candidateTitle, candidateArtist, candidateDuration)) continue
            val result = fromLrclib(o, q)
            if (result == ProviderResult.None) continue
            val lyr = (result as? ProviderResult.Found)?.lyrics
            var score = when {
                lyr == null -> 0
                lyr.timedWords -> 50
                else -> 40
            }
            if (q.durationSec > 0 && candidateDuration > 0) {
                val diff = abs(candidateDuration - q.durationSec)
                score -= if (diff <= MAX_DURATION_DIFF) diff else 20 + min(diff, 60)
            }
            if (score > bestScore) {
                bestScore = score
                best = result
            }
        }
        return best
    }

    private fun fromLrclib(o: JSONObject, q: LyricsTrack): ProviderResult {
        if (o.optBoolean("instrumental", false)) {
            return ProviderResult.Instrumental
        }
        val durationMs = if (q.durationSec > 0) q.durationSec * 1000L else 0L
        if (o.optBoolean("hasWordSync", false)) {
            val words = LyricsParser.parseLrclibWordFile(
                jsonStr(o, "lyricsfile"),
                "LRCLIB",
                durationMs
            )
            if (words != null && words.timedWords) {
                return ProviderResult.Found(words)
            }
        }
        val synced = LyricsParser.parseLrc(jsonStr(o, "syncedLyrics"), "LRCLIB", durationMs)
        if (synced != null && synced.lines.isNotEmpty()) {
            return ProviderResult.Found(synced)
        }
        return ProviderResult.None
    }

    private fun requestLrcmux(q: LyricsTrack): ProviderResult {
        val params = ArrayList<Pair<String, String>>()
        params.add("title" to q.title)
        params.add("level" to "word")
        params.add("format" to "json")
        if (q.artist.isNotBlank()) params.add("artist" to q.artist)
        if (q.album.isNotBlank()) params.add("album" to q.album)
        if (q.durationSec > 0) params.add("duration" to q.durationSec.toString())
        val body = httpGet(urlWith("https://api.lrcmux.dev/get", params))
            ?: return ProviderResult.None
        val root = try {
            JSONObject(body)
        } catch (_: Throwable) {
            return ProviderResult.None
        }
        val meta = root.optJSONObject("meta")
        val track = root.optJSONObject("track")
        if (track != null && !plausible(
                q,
                jsonStr(track, "title"),
                jsonStr(track, "artist"),
                track.optInt("duration", 0)
            )
        ) {
            return ProviderResult.None
        }
        val providerName = "LRCMUX"
        if (meta != null && meta.optBoolean("instrumental", false)) {
            return ProviderResult.Instrumental
        }
        val lines = root.optJSONArray("lines") ?: return ProviderResult.None
        if (lines.length() == 0) return ProviderResult.None
        if (meta != null && "none".equals(meta.optString("level", ""), ignoreCase = true)) {
            return ProviderResult.None
        }
        val raw = ArrayList<RawLyricLine>(lines.length())
        for (i in 0 until lines.length()) {
            val line = lines.optJSONObject(i) ?: continue
            val start = max(0L, line.optLong("start", 0L))
            val wordsArray = line.optJSONArray("words")
            if (wordsArray != null && wordsArray.length() > 0) {
                val builder = TimedTextBuilder()
                for (j in 0 until wordsArray.length()) {
                    val w = wordsArray.optJSONObject(j) ?: continue
                    builder.add(
                        w.optString("text", ""),
                        w.optLong("start", start),
                        w.optLong("end", -1L)
                    )
                }
                if (!builder.isEmpty()) {
                    raw.add(builder.build(start))
                    continue
                }
            }
            raw.add(RawLyricLine(start, line.optString("text", "").trim()))
        }
        if (raw.isEmpty()) return ProviderResult.None
        val durationMs = if (q.durationSec > 0) q.durationSec * 1000L else 0L
        val lyrics = buildLyrics(raw, providerName, durationMs) ?: return ProviderResult.None
        return ProviderResult.Found(lyrics)
    }

    private fun requestDeezer(q: LyricsTrack): ProviderResult {
        val params = ArrayList<Pair<String, String>>()
        params.add("q" to searchText(q))
        params.add("limit" to "10")
        val body = httpGet(urlWith("https://api.deezer.com/search", params))
            ?: return ProviderResult.None
        val root = try {
            JSONObject(body)
        } catch (_: Throwable) {
            return ProviderResult.None
        }
        val data = root.optJSONArray("data") ?: return ProviderResult.None
        var bestId: String? = null
        var bestDiff = Int.MAX_VALUE
        for (i in 0 until data.length()) {
            val track = data.optJSONObject(i) ?: continue
            val artists = ArrayList<String>(1)
            val artistObj = track.optJSONObject("artist")
            if (artistObj != null) artists.add(artistObj.optString("name", ""))
            var title = track.optString("title_short", "")
            if (title.isEmpty()) title = track.optString("title", "")
            val diff = matchDiff(q, title, artists, track.optInt("duration", 0))
            if (diff >= 0 && diff < bestDiff) {
                bestDiff = diff
                bestId = track.optString("id", "")
            }
        }
        val id = bestId
        if (id.isNullOrEmpty()) return ProviderResult.None
        val request = JSONObject()
            .put("operationName", "TrackLyrics")
            .put("query", DEEZER_QUERY)
            .put("variables", JSONObject().put("trackId", id))
        var response = deezerPipe(request, false)
        if (response.code == 401 || response.code == 403) {
            response = deezerPipe(request, true)
        }
        val responseBody = response.body ?: return ProviderResult.None
        val responseRoot = try {
            JSONObject(responseBody)
        } catch (_: Throwable) {
            return ProviderResult.None
        }
        val lyricsObj = responseRoot.optJSONObject("data")
            ?.optJSONObject("track")
            ?.optJSONObject("lyrics")
            ?: return ProviderResult.None
        val durationMs = if (q.durationSec > 0) q.durationSec * 1000L else 0L
        val wordLines = lyricsObj.optJSONArray("synchronizedWordByWordLines")
        if (wordLines != null && wordLines.length() > 0) {
            val raw = ArrayList<RawLyricLine>(wordLines.length())
            for (i in 0 until wordLines.length()) {
                val line = wordLines.optJSONObject(i) ?: continue
                val words = line.optJSONArray("words") ?: continue
                val builder = TimedTextBuilder()
                var firstStart = -1L
                for (j in 0 until words.length()) {
                    val word = words.optJSONObject(j) ?: continue
                    if (word.isNull("word")) continue
                    val start = word.optLong("start", -1L)
                    if (start < 0L) continue
                    if (firstStart < 0L) firstStart = start
                    builder.space(" ")
                    builder.add(word.optString("word", ""), start, word.optLong("end", -1L))
                }
                if (!builder.isEmpty()) {
                    var lineStart = line.optLong("start", -1L)
                    if (lineStart < 0L) lineStart = if (firstStart >= 0L) firstStart else 0L
                    raw.add(builder.build(max(0L, lineStart)))
                }
            }
            if (raw.isNotEmpty()) {
                val parsed = buildLyrics(raw, "Deezer", durationMs)
                if (parsed != null) return ProviderResult.Found(parsed)
            }
        }
        val synced = lyricsObj.optJSONArray("synchronizedLines")
        if (synced != null && synced.length() > 0) {
            val raw = ArrayList<RawLyricLine>(synced.length())
            for (i in 0 until synced.length()) {
                val line = synced.optJSONObject(i) ?: continue
                val ms = max(0L, line.optLong("milliseconds", 0L))
                val text = line.optString("line", "").trim()
                if (text.isNotEmpty()) raw.add(RawLyricLine(ms, text))
            }
            if (raw.isNotEmpty()) {
                val parsed = buildLyrics(raw, "Deezer", durationMs)
                if (parsed != null) return ProviderResult.Found(parsed)
            }
        }
        return ProviderResult.None
    }

    private fun deezerPipe(request: JSONObject, refresh: Boolean): HttpResult {
        val token = deezerToken(refresh) ?: return HttpResult(0, null)
        return httpPostJson(
            "https://pipe.deezer.com/api",
            request.toString(),
            mapOf("Authorization" to "Bearer $token")
        )
    }

    private fun deezerToken(refresh: Boolean): String? {
        synchronized(deezerLock) {
            val now = android.os.SystemClock.elapsedRealtime()
            val cached = deezerToken
            if (!refresh && cached != null &&
                now - deezerTokenAt < 4 * 60 * 1000L
            ) {
                return cached
            }
            deezerToken = null
            val body = httpGet(
                "https://auth.deezer.com/login/anonymous?jo=p&rto=c&i=c"
            )
            val token: String? = if (body != null) {
                try {
                    JSONObject(body).optString("jwt", "")
                        .takeIf { it.isNotEmpty() }
                } catch (_: Throwable) {
                    null
                }
            } else {
                null
            }
            if (!token.isNullOrEmpty()) {
                deezerToken = token
                deezerTokenAt = now
            }
            return deezerToken
        }
    }

    private fun requestNetEase(q: LyricsTrack): ProviderResult {
        val headers = mapOf("Referer" to "https://music.163.com/")
        val searchParams = ArrayList<Pair<String, String>>()
        searchParams.add("type" to "1")
        searchParams.add("limit" to "10")
        searchParams.add("s" to searchText(q))
        val body = httpGet(
            urlWith("https://music.163.com/api/cloudsearch/pc", searchParams),
            headers
        ) ?: return ProviderResult.None
        val root = try {
            JSONObject(body)
        } catch (_: Throwable) {
            return ProviderResult.None
        }
        val result = root.optJSONObject("result") ?: return ProviderResult.None
        val songs = result.optJSONArray("songs") ?: return ProviderResult.None
        var bestId = 0L
        var bestDiff = Int.MAX_VALUE
        for (i in 0 until songs.length()) {
            val song = songs.optJSONObject(i) ?: continue
            val artists = names(song.optJSONArray("ar"))
            val duration = Math.round(song.optLong("dt", 0L) / 1000.0).toInt()
            val diff = matchDiff(q, song.optString("name", ""), artists, duration)
            if (diff >= 0 && diff < bestDiff) {
                bestDiff = diff
                bestId = song.optLong("id", 0L)
            }
        }
        if (bestId == 0L) return ProviderResult.None
        val lyricParams = ArrayList<Pair<String, String>>()
        lyricParams.add("id" to bestId.toString())
        lyricParams.add("lv" to "-1")
        lyricParams.add("kv" to "-1")
        lyricParams.add("tv" to "-1")
        lyricParams.add("yv" to "-1")
        lyricParams.add("rv" to "-1")
        val lyricBody = httpGet(
            urlWith("https://music.163.com/api/song/lyric", lyricParams),
            headers
        ) ?: return ProviderResult.None
        val lyricRoot = try {
            JSONObject(lyricBody)
        } catch (_: Throwable) {
            return ProviderResult.None
        }
        val lrc = jsonStr(lyricRoot.optJSONObject("lrc"), "lyric")
        if (lrc != null && lrc.contains("纯音乐")) return ProviderResult.Instrumental
        val yrc = jsonStr(lyricRoot.optJSONObject("yrc"), "lyric")
        if (yrc != null) {
            val converted = LyricsParser.yrcToLrc(yrc)
            val cleaned = cleanCatalogText(q, converted)
            val parsed = LyricsParser.parseLrc(cleaned, "NetEase", q.durationSec * 1000L)
            if (parsed != null && parsed.timedWords) return ProviderResult.Found(parsed)
        }
        val cleanedLrc = cleanCatalogText(q, lrc)
        val parsed = LyricsParser.parseLrc(cleanedLrc, "NetEase", q.durationSec * 1000L)
        if (parsed != null) return ProviderResult.Found(parsed)
        return ProviderResult.None
    }

    private fun requestQqMusic(q: LyricsTrack): ProviderResult {
        val headers = mapOf("Referer" to "https://y.qq.com/")
        val searchParams = ArrayList<Pair<String, String>>()
        searchParams.add("format" to "json")
        searchParams.add("p" to "1")
        searchParams.add("n" to "10")
        searchParams.add("w" to searchText(q))
        val body = httpGet(
            urlWith("https://c.y.qq.com/soso/fcgi-bin/client_search_cp", searchParams),
            headers
        ) ?: return ProviderResult.None
        val root = try {
            JSONObject(body)
        } catch (_: Throwable) {
            return ProviderResult.None
        }
        val song = root.optJSONObject("data")?.optJSONObject("song")
            ?: return ProviderResult.None
        val list = song.optJSONArray("list") ?: return ProviderResult.None
        var bestMid: String? = null
        var bestDiff = Int.MAX_VALUE
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val diff = matchDiff(
                q,
                item.optString("songname", ""),
                names(item.optJSONArray("singer")),
                item.optInt("interval", 0)
            )
            if (diff >= 0 && diff < bestDiff) {
                bestDiff = diff
                bestMid = item.optString("songmid", "")
                    .takeIf { it.isNotEmpty() }
            }
        }
        val mid = bestMid ?: return ProviderResult.None
        val lyricParams = ArrayList<Pair<String, String>>()
        lyricParams.add("format" to "json")
        lyricParams.add("nobase64" to "1")
        lyricParams.add("songmid" to mid)
        val lyricBody = httpGet(
            urlWith("https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg", lyricParams),
            headers
        ) ?: return ProviderResult.None
        val lyricRoot = try {
            JSONObject(lyricBody)
        } catch (_: Throwable) {
            return ProviderResult.None
        }
        val text = unescapeHtml(jsonStr(lyricRoot, "lyric"))
        val cleaned = cleanCatalogText(q, text)
        val parsed = LyricsParser.parseLrc(cleaned, "QQ Music", q.durationSec * 1000L)
        return if (parsed != null) ProviderResult.Found(parsed) else ProviderResult.None
    }

    private fun requestBetterLyrics(q: LyricsTrack): ProviderResult {
        if (q.artist.isBlank()) return ProviderResult.None
        val params = ArrayList<Pair<String, String>>()
        params.add("s" to q.title)
        params.add("a" to q.artist)
        if (q.durationSec > 0) params.add("d" to q.durationSec.toString())
        if (q.album.isNotBlank()) params.add("al" to q.album)
        val body = httpGet(urlWith("https://lyrics-api.boidu.dev/getLyrics", params))
            ?: return ProviderResult.None
        val root = try {
            JSONObject(body)
        } catch (_: Throwable) {
            return ProviderResult.None
        }
        val ttml = jsonStr(root, "ttml") ?: jsonStr(root, "lrc") ?: return ProviderResult.None
        val lyrics = if (ttml.trimStart().startsWith("<")) {
            LyricsParser.parseTtml(ttml, "Better Lyrics", q.durationSec * 1000L)
        } else {
            LyricsParser.parseLrc(ttml, "Better Lyrics", q.durationSec * 1000L)
        }
        return if (lyrics != null) ProviderResult.Found(lyrics) else ProviderResult.None
    }

    private fun requestBinimum(q: LyricsTrack): ProviderResult {
        if (q.artist.isBlank()) return ProviderResult.None
        val params = ArrayList<Pair<String, String>>()
        params.add("track" to q.title)
        params.add("artist" to q.artist)
        if (q.album.isNotBlank()) params.add("album" to q.album)
        if (q.durationSec > 0) params.add("duration" to q.durationSec.toString())
        val body = httpGet(urlWith("https://lyrics-api.binimum.org/", params))
            ?: return ProviderResult.None
        val root = try {
            JSONObject(body)
        } catch (_: Throwable) {
            return ProviderResult.None
        }
        val array = root.optJSONArray("results") ?: return ProviderResult.None
        var wordUrl: String? = null
        var lineUrl: String? = null
        var wordDiff = Int.MAX_VALUE
        var lineDiff = Int.MAX_VALUE
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val link = jsonStr(item, "lyricsUrl") ?: continue
            if (!link.startsWith("https://")) continue
            val diff = matchDiff(
                q,
                item.optString("track_name", ""),
                listOf(item.optString("artist_name", "")),
                item.optInt("duration", 0)
            )
            if (diff < 0) continue
            val timing = item.optString("timing_type", "")
            if ("word".equals(timing, ignoreCase = true) && diff < wordDiff) {
                wordDiff = diff
                wordUrl = link
            } else if ("line".equals(timing, ignoreCase = true) && diff < lineDiff) {
                lineDiff = diff
                lineUrl = link
            }
        }
        val url = wordUrl ?: lineUrl ?: return ProviderResult.None
        val doc = httpGet(url, mapOf("Accept" to "application/ttml+xml, application/xml;q=0.9, */*;q=0.5"))
            ?: return ProviderResult.None
        val trimmed = doc.trimStart()
        val lyrics = if (trimmed.startsWith("<")) {
            LyricsParser.parseTtml(doc, "Binimum", q.durationSec * 1000L)
        } else {
            LyricsParser.parseLrc(doc, "Binimum", q.durationSec * 1000L)
        }
        return if (lyrics != null) ProviderResult.Found(lyrics) else ProviderResult.None
    }

    // ------------------------------------------------------------------
    // Matching & text cleanup
    // ------------------------------------------------------------------

    private fun plausible(q: LyricsTrack, title: String?, artist: String?, duration: Int): Boolean {
        if (q.durationSec > 0 && duration > 0 &&
            abs(duration - q.durationSec) > MAX_DURATION_DIFF
        ) return false
        if (title.isNullOrBlank()) return true
        if (!titleMatches(q.title, title)) return false
        if (q.artist.isNotBlank() && !artist.isNullOrBlank() &&
            !artistMatches(q.artist, listOf(artist))
        ) return false
        return true
    }

    private fun matchDiff(q: LyricsTrack, title: String?, artists: List<String>, duration: Int): Int {
        if (q.durationSec > 0 && duration > 0) {
            val diff = abs(duration - q.durationSec)
            if (diff > MAX_DURATION_DIFF) return -1
            if (title == null || !titleMatches(q.title, title)) return -1
            if (!artistMatches(q.artist, artists)) return -1
            return diff
        }
        if (title == null || !titleMatches(q.title, title)) return -1
        return if (artistMatches(q.artist, artists)) MAX_DURATION_DIFF else -1
    }

    private fun stripBrackets(s: String?): String =
        if (s == null) "" else BRACKETS.matcher(s).replaceAll("").trim()

    private fun titleMatches(query: String, candidate: String): Boolean {
        var a = normalize(stripBrackets(query))
        if (a.isEmpty()) a = normalize(query)
        var b = normalize(stripBrackets(candidate))
        if (b.isEmpty()) b = normalize(candidate)
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        val minLen = min(a.length, b.length)
        return minLen >= 4 && (a.startsWith(b) || b.startsWith(a))
    }

    private fun artistMatches(query: String, artists: List<String>): Boolean {
        if (query.isBlank()) return true
        val a = normalize(query)
        if (a.isEmpty()) return true
        for (artist in artists) {
            val b = normalize(artist)
            if (b.isNotEmpty() && (a.contains(b) || b.contains(a))) return true
        }
        return false
    }

    private fun names(array: JSONArray?): List<String> {
        val out = ArrayList<String>()
        if (array == null) return out
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val name = jsonStr(o, "name")
            if (name != null) out.add(name)
        }
        return out
    }

    private fun searchText(q: LyricsTrack): String {
        val stripped = stripBrackets(q.title)
        val clean = if (stripped.isEmpty()) q.title else stripped
        return if (q.artist.isBlank()) clean else q.artist + " " + clean
    }

    private fun cleanCatalogText(q: LyricsTrack, text: String?): String? {
        if (text.isNullOrEmpty()) return null
        if (text.contains("纯音乐")) return text
        val titleNorm = normalize(stripBrackets(q.title))
        val sb = StringBuilder(text.length)
        var hasContent = false
        for (row in text.split("\r\n", "\n", "\r")) {
            val line = row.trim()
            val time = TIME_PREFIX.matcher(line)
            val body = WORD_TAG.matcher(
                if (time.find()) line.substring(time.end()) else line
            ).replaceAll("").trim()
            if (body.isNotEmpty() && !META_TAG.matcher(body).matches()) {
                val credit = CJK_CREDIT.matcher(body).find() ||
                    LATIN_CREDIT.matcher(body).find() ||
                    (!hasContent && PREAMBLE_CREDIT.matcher(body).find())
                val titleCredit = !hasContent && titleNorm.isNotEmpty() &&
                    body.contains(" - ") && normalize(body).contains(titleNorm)
                if (credit || titleCredit) continue
                hasContent = true
            }
            if (!PROMO.matcher(line).find()) {
                sb.append(line).append('\n')
            }
        }
        return sb.toString()
    }

    private fun unescapeHtml(s: String?): String? {
        if (s == null || !s.contains('&')) return s
        val m = ENTITY.matcher(s)
        val sb = StringBuilder(s.length)
        var last = 0
        while (m.find()) {
            sb.append(s, last, m.start())
            val e = m.group(1) ?: ""
            when (e) {
                "amp" -> sb.append('&')
                "quot" -> sb.append('"')
                "apos" -> sb.append('\'')
                "lt" -> sb.append('<')
                "gt" -> sb.append('>')
                else -> {
                    val code = try {
                        if (e.startsWith("#x") || e.startsWith("#X")) {
                            e.substring(2).toInt(16)
                        } else if (e.startsWith("#")) {
                            e.substring(1).toInt()
                        } else -1
                    } catch (_: Throwable) {
                        -1
                    }
                    if (code > 0) sb.appendCodePoint(code) else sb.append(m.group())
                }
            }
            last = m.end()
        }
        sb.append(s, last, s.length)
        return sb.toString()
    }

    // ------------------------------------------------------------------
    // HTTP
    // ------------------------------------------------------------------

    private fun jsonStr(o: JSONObject?, key: String): String? {
        if (o == null || !o.has(key) || o.isNull(key)) return null
        val s = o.optString(key, "")
        return if (s.isEmpty()) null else s
    }

    private fun urlWith(base: String, params: List<Pair<String, String>>): String {
        val sb = StringBuilder(base)
        var first = !base.contains('?')
        for ((k, v) in params) {
            if (v.isEmpty()) continue
            sb.append(if (first) '?' else '&')
            first = false
            sb.append(URLEncoder.encode(k, "UTF-8"))
                .append('=')
                .append(URLEncoder.encode(v, "UTF-8"))
        }
        return sb.toString()
    }

    private fun httpGet(url: String, headers: Map<String, String> = emptyMap()): String? {
        if (Thread.currentThread().isInterrupted) return null
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as? HttpURLConnection) ?: return null
            connection.requestMethod = "GET"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.setRequestProperty(
                "User-Agent",
                "AsciiLiveWallpaper/1.11.7 (Android)"
            )
            connection.setRequestProperty("Accept", "application/json")
            for ((k, v) in headers) connection.setRequestProperty(k, v)
            val code = connection.responseCode
            if (code == 404) return null
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) return null
            return text
        } catch (_: Throwable) {
            return null
        } finally {
            try {
                connection?.disconnect()
            } catch (_: Throwable) {
                Unit
            }
        }
    }

    private fun httpPostJson(
        url: String,
        body: String,
        headers: Map<String, String>
    ): HttpResult {
        if (Thread.currentThread().isInterrupted) return HttpResult(0, null)
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as? HttpURLConnection)
                ?: return HttpResult(0, null)
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.setRequestProperty(
                "User-Agent",
                "AsciiLiveWallpaper/1.11.7 (Android)"
            )
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty(
                "Content-Type",
                "application/json; charset=utf-8"
            )
            for ((k, v) in headers) connection.setRequestProperty(k, v)
            val bytes = body.toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { output ->
                output.write(bytes)
                output.flush()
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }
            val text = stream?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
            return HttpResult(code, if (code in 200..299) text else null)
        } catch (_: Throwable) {
            return HttpResult(0, null)
        } finally {
            try {
                connection?.disconnect()
            } catch (_: Throwable) {
                Unit
            }
        }
    }

    // ------------------------------------------------------------------
    // Disk cache
    // ------------------------------------------------------------------

    private fun cacheFile(key: String): File? {
        val dir = cacheDir ?: return null
        return try {
            if (!dir.isDirectory && !dir.mkdirs()) return null
            File(dir, md5(key) + ".json")
        } catch (_: Throwable) {
            null
        }
    }

    private fun md5(s: String): String {
        return try {
            val digest = MessageDigest.getInstance("MD5").digest(s.toByteArray(Charsets.UTF_8))
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) sb.append(String.format(Locale.US, "%02x", b.toInt() and 0xFF))
            sb.toString()
        } catch (_: Throwable) {
            Integer.toHexString(s.hashCode())
        }
    }

    private fun readDisk(key: String): Lyrics? {
        return try {
            val file = cacheFile(key) ?: return null
            if (!file.isFile) return null
            val wrapper = JSONObject(file.readText(Charsets.UTF_8))
            if (wrapper.optInt("v", 0) != CACHE_VERSION) return null
            Lyrics.fromJson(wrapper.optString("lyrics", ""))
        } catch (_: Throwable) {
            null
        }
    }

    private fun writeDisk(key: String, lyrics: Lyrics) {
        try {
            val file = cacheFile(key) ?: return
            val wrapper = JSONObject()
                .put("v", CACHE_VERSION)
                .put("lyrics", lyrics.toJson())
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(wrapper.toString(), Charsets.UTF_8)
            if (file.exists()) file.delete()
            tmp.renameTo(file)
            trimDiskCache(file.parentFile)
        } catch (_: Throwable) {
            Unit
        }
    }

    private fun trimDiskCache(dir: File?) {
        try {
            if (dir == null) return
            val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return
            if (files.size <= 80) return
            files.sortBy { it.lastModified() }
            for (i in 0 until files.size - 80) files[i].delete()
        } catch (_: Throwable) {
            Unit
        }
    }
}
