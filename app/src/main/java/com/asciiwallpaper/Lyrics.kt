package com.asciiwallpaper

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.util.Locale
import java.util.regex.Pattern
import kotlin.math.max
import kotlin.math.min

/**
 * A single timed word inside a lyric line. [from] and [to] are character
 * offsets into the parent line text (end exclusive).
 */
data class LyricsWord(
    val startMs: Long,
    val endMs: Long,
    val from: Int,
    val to: Int
)

/**
 * One slot of the karaoke timeline. Text lines use [fillEndMs] for the
 * karaoke sweep and [endMs] for how long they remain the current slot.
 * Instrumental gaps have [gap] = true and empty text.
 */
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val words: List<LyricsWord>? = null,
    val fillEndMs: Long = timeMs,
    val endMs: Long = timeMs,
    val gap: Boolean = false
)

/** Synced (line or word level) lyrics ready for the subtitle renderer. */
class Lyrics(
    val lines: List<LyricLine>,
    val timedWords: Boolean,
    val provider: String,
    val durationMs: Long = 0L
) {
    /**
     * Index of the entry active at [positionMs]. Before the first entry the
     * first entry is returned so the opening line is shown as upcoming.
     */
    fun entryIndexAt(positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var lo = 0
        var hi = lines.size - 1
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                found = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return if (found < 0) 0 else found
    }

    fun toJson(): String {
        val root = org.json.JSONObject()
        root.put("v", 1)
        root.put("timedWords", timedWords)
        root.put("provider", provider)
        root.put("durationMs", durationMs)
        val arr = org.json.JSONArray()
        for (line in lines) {
            val o = org.json.JSONObject()
            o.put("t", line.timeMs)
            o.put("f", line.fillEndMs)
            o.put("e", line.endMs)
            o.put("x", line.text)
            o.put("g", line.gap)
            val words = line.words
            if (words != null) {
                val wa = org.json.JSONArray()
                for (w in words) {
                    wa.put(w.startMs).put(w.endMs).put(w.from).put(w.to)
                }
                o.put("w", wa)
            }
            arr.put(o)
        }
        root.put("lines", arr)
        return root.toString()
    }

    companion object {
        fun fromJson(text: String?): Lyrics? {
            if (text.isNullOrBlank()) return null
            return try {
                val root = org.json.JSONObject(text)
                if (root.optInt("v", 0) != 1) return null
                val arr = root.optJSONArray("lines") ?: return null
                val out = ArrayList<LyricLine>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val lineText = o.optString("x", "")
                    val wordsArray = o.optJSONArray("w")
                    var words: List<LyricsWord>? = null
                    if (wordsArray != null && wordsArray.length() % 4 == 0) {
                        val list = ArrayList<LyricsWord>(wordsArray.length() / 4)
                        var valid = true
                        var j = 0
                        while (j < wordsArray.length()) {
                            val from = wordsArray.optInt(j + 2, -1)
                            val to = wordsArray.optInt(j + 3, -1)
                            if (from < 0 || to < from || to > lineText.length) {
                                valid = false
                                break
                            }
                            list.add(
                                LyricsWord(
                                    wordsArray.optLong(j, 0L),
                                    wordsArray.optLong(j + 1, 0L),
                                    from,
                                    to
                                )
                            )
                            j += 4
                        }
                        if (valid) words = list
                    }
                    val t = o.optLong("t", 0L)
                    out.add(
                        LyricLine(
                            timeMs = t,
                            text = lineText,
                            words = words,
                            fillEndMs = o.optLong("f", t),
                            endMs = o.optLong("e", t),
                            gap = o.optBoolean("g", false)
                        )
                    )
                }
                if (out.isEmpty()) null else Lyrics(
                    lines = out,
                    timedWords = root.optBoolean("timedWords", false),
                    provider = root.optString("provider", ""),
                    durationMs = root.optLong("durationMs", 0L)
                )
            } catch (_: Throwable) {
                null
            }
        }
    }
}

/** Raw parsed line before the timeline adds gap entries and word ends. */
internal data class RawLyricLine(
    val timeMs: Long,
    val text: String,
    val words: List<RawLyricWord>? = null
)

internal data class RawLyricWord(
    val startMs: Long,
    val endMs: Long,
    val from: Int,
    val to: Int
)

/**
 * Accumulates timed chunks into a line while normalising whitespace. A
 * whitespace-only chunk closes the previous word, matching how Enhanced LRC
 * marks word boundaries.
 */
internal class TimedTextBuilder {
    val text = StringBuilder()
    val words = ArrayList<RawLyricWord>()

    fun add(part: String?, start: Long, end: Long) {
        if (part == null) return
        var lead = 0
        while (lead < part.length && part[lead].isWhitespace()) lead++
        if (lead == part.length) {
            if (words.isNotEmpty()) {
                val last = words[words.size - 1]
                if (last.endMs < 0 && start >= last.startMs) {
                    words[words.size - 1] = last.copy(endMs = start)
                }
            }
            space(part)
            return
        }
        var trail = part.length
        while (trail > lead && part[trail - 1].isWhitespace()) trail--
        space(part.substring(0, lead))
        val from = text.length
        text.append(part, lead, trail)
        val safeStart = max(0L, start)
        words.add(
            RawLyricWord(
                safeStart,
                if (end < 0) -1 else max(safeStart, end),
                from,
                text.length
            )
        )
        space(part.substring(trail))
    }

    fun appendText(part: String?) {
        if (part == null) return
        if (part.trim().isEmpty()) {
            space(part)
            return
        }
        var lead = 0
        while (lead < part.length && part[lead].isWhitespace()) lead++
        var trail = part.length
        while (trail > lead && part[trail - 1].isWhitespace()) trail--
        space(part.substring(0, lead))
        val attached = lead == 0 && words.isNotEmpty() &&
            words[words.size - 1].to == text.length
        text.append(part, lead, trail)
        if (attached) {
            val last = words[words.size - 1]
            words[words.size - 1] = last.copy(to = text.length)
        }
        space(part.substring(trail))
    }

    fun closeLast(end: Long) {
        if (words.isEmpty() || end < 0) return
        val last = words[words.size - 1]
        if (last.endMs < 0) {
            words[words.size - 1] = last.copy(endMs = max(last.startMs, end))
        }
    }

    fun space(ws: String) {
        if (text.isEmpty() || ws.isEmpty()) return
        if (text[text.length - 1].isWhitespace()) return
        text.append(' ')
    }

    fun isEmpty(): Boolean = words.isEmpty()

    fun firstStart(): Long = if (words.isEmpty()) -1L else words[0].startMs

    fun build(timeMs: Long): RawLyricLine {
        var len = text.length
        while (len > 0 && text[len - 1].isWhitespace()) len--
        val content = text.substring(0, len)
        if (words.isEmpty()) return RawLyricLine(timeMs, content)
        val list = ArrayList<LyricsWord>(words.size)
        for (w in words) {
            var to = w.to.coerceAtMost(content.length)
            var from = w.from.coerceAtMost(content.length)
            if (from > to) from = to
            list.add(LyricsWord(w.startMs, w.endMs, from, to))
        }
        // Keep raw words for now (end may be -1); timeline resolves ends.
        val raw = list.map { RawLyricWord(it.startMs, it.endMs, it.from, it.to) }
        return RawLyricLine(timeMs, content, raw)
    }
}

/** Builds the display timeline from parsed raw lines. */
internal fun buildLyrics(
    rawInput: List<RawLyricLine>,
    provider: String,
    durationMs: Long
): Lyrics? {
    if (rawInput.isEmpty()) return null
    val raw = rawInput.sortedBy { it.timeMs }.toMutableList()
    // Trim trailing blank markers.
    while (raw.isNotEmpty() && raw[raw.size - 1].text.isBlank()) raw.removeAt(raw.size - 1)
    if (raw.isEmpty()) return null
    // Collapse leading/consecutive blank markers.
    val cleaned = ArrayList<RawLyricLine>(raw.size)
    for (item in raw) {
        if (item.text.isBlank()) {
            if (cleaned.isEmpty() || cleaned[cleaned.size - 1].text.isBlank()) continue
        }
        cleaned.add(item)
    }
    if (cleaned.isEmpty()) return null
    // Resolve missing word ends using the next word or the next line time.
    val resolved = ArrayList<RawLyricLine>(cleaned.size)
    for (i in cleaned.indices) {
        val line = cleaned[i]
        val nextLineTime = if (i + 1 < cleaned.size) cleaned[i + 1].timeMs else -1L
        val words = line.words
        if (words == null || words.isEmpty()) {
            resolved.add(line.copy(words = null))
            continue
        }
        val fixed = ArrayList<RawLyricWord>(words.size)
        for (j in words.indices) {
            val w = words[j]
            var end = w.endMs
            if (end < 0) {
                end = if (j + 1 < words.size) {
                    words[j + 1].startMs
                } else {
                    val byLen = w.startMs + max(500L, (w.to - w.from) * 150L)
                    if (nextLineTime > w.startMs) min(nextLineTime, byLen) else byLen
                }
            }
            if (end <= w.startMs) end = w.startMs + 1
            fixed.add(RawLyricWord(w.startMs, end, w.from, w.to))
        }
        resolved.add(line.copy(words = fixed))
    }

    val entries = ArrayList<LyricLine>()
    var timedWords = false
    for (i in resolved.indices) {
        val line = resolved[i]
        val next = resolved.getOrNull(i + 1)
        val nextStart = next?.timeMs ?: -1L
        if (line.text.isBlank()) {
            if (nextStart > line.timeMs) {
                entries.add(
                    LyricLine(
                        timeMs = line.timeMs,
                        text = "",
                        fillEndMs = nextStart,
                        endMs = nextStart,
                        gap = true
                    )
                )
            }
            continue
        }
        val start = line.timeMs
        val words = line.words
        if (words != null && words.isNotEmpty()) {
            timedWords = true
            val lineEnd = words[words.size - 1].endMs
            val withWords = words.map { LyricsWord(it.startMs, it.endMs, it.from, it.to) }
            val gapLongEnough = nextStart > lineEnd && nextStart - lineEnd >= 1200L
            if (gapLongEnough) {
                entries.add(
                    LyricLine(
                        timeMs = start,
                        text = line.text,
                        words = withWords,
                        fillEndMs = lineEnd,
                        endMs = lineEnd
                    )
                )
                entries.add(
                    LyricLine(
                        timeMs = lineEnd,
                        text = "",
                        fillEndMs = nextStart,
                        endMs = nextStart,
                        gap = true
                    )
                )
            } else {
                entries.add(
                    LyricLine(
                        timeMs = start,
                        text = line.text,
                        words = withWords,
                        fillEndMs = lineEnd,
                        endMs = if (nextStart > start) nextStart else lineEnd
                    )
                )
            }
        } else {
            val natural = max(2500L, line.text.length * 220L)
            val capped = if (nextStart > start) min(nextStart, start + natural) else start + natural
            val gapLongEnough = nextStart > capped && nextStart - capped >= 3500L
            if (gapLongEnough) {
                entries.add(
                    LyricLine(
                        timeMs = start,
                        text = line.text,
                        fillEndMs = capped,
                        endMs = capped
                    )
                )
                entries.add(
                    LyricLine(
                        timeMs = capped,
                        text = "",
                        fillEndMs = nextStart,
                        endMs = nextStart,
                        gap = true
                    )
                )
            } else {
                entries.add(
                    LyricLine(
                        timeMs = start,
                        text = line.text,
                        fillEndMs = capped,
                        endMs = if (nextStart > start) nextStart else capped
                    )
                )
            }
        }
    }
    if (entries.isEmpty()) return null
    return Lyrics(
        lines = entries,
        timedWords = timedWords,
        provider = provider,
        durationMs = durationMs
    )
}

object LyricsParser {
    private val TIME = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
    private val WORD_TIME = Pattern.compile("<(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?>")
    private val OFFSET = Pattern.compile("^\\[offset:\\s*([+-]?\\d+)\\s*]", Pattern.CASE_INSENSITIVE)
    private val YRC_LINE = Pattern.compile("^\\[(\\d+),(\\d+)]")
    private val YRC_WORD = Pattern.compile("\\((\\d+),(\\d+),-?\\d+\\)")

    private fun toMillis(min: String, sec: String, frac: String?): Long {
        var ms = min.toLong() * 60_000L + sec.toLong() * 1000L
        if (frac != null) {
            val f = frac.toInt()
            ms += when (frac.length) {
                1 -> f * 100L
                2 -> f * 10L
                else -> f.toLong()
            }
        }
        return ms
    }

    private fun formatTime(ms: Long): String =
        String.format(Locale.US, "%02d:%02d.%03d", ms / 60000, ms / 1000 % 60, ms % 1000)

    fun parseLrc(text: String?, provider: String, durationMs: Long = 0L): Lyrics? {
        if (text.isNullOrEmpty()) return null
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val rows = normalized.split('\n')
        var offset = 0L
        val raw = ArrayList<RawLyricLine>()
        for (row in rows) {
            val line = row.trim()
            val off = OFFSET.matcher(line)
            if (off.find()) {
                offset = off.group(1)?.toLongOrNull() ?: 0L
                continue
            }
            val m = TIME.matcher(line)
            val times = ArrayList<Long>()
            var end = 0
            while (m.find() && m.start() == end) {
                times.add(toMillis(m.group(1)!!, m.group(2)!!, m.group(3)))
                end = m.end()
            }
            if (times.isEmpty()) continue
            val rest = line.substring(end)
            if (times.size == 1) {
                val words = parseWordLine(rest, max(0L, times[0] - offset), offset)
                if (words != null) {
                    // parseWordLine already produces an LRC-style word line.
                    raw.add(words)
                    continue
                }
            }
            val content = WORD_TIME.matcher(rest).replaceAll("").trim()
            for (t in times) {
                raw.add(RawLyricLine(max(0L, t - offset), content))
            }
        }
        return buildLyrics(raw, provider, durationMs)
    }

    private fun parseWordLine(rest: String, lineTime: Long, offset: Long): RawLyricLine? {
        val m = WORD_TIME.matcher(rest)
        val builder = TimedTextBuilder()
        var start = lineTime
        var pos = 0
        var sawTag = false
        while (m.find()) {
            sawTag = true
            builder.add(rest.substring(pos, m.start()), start, -1)
            start = max(0L, toMillis(m.group(1)!!, m.group(2)!!, m.group(3)) - offset)
            pos = m.end()
        }
        if (!sawTag) return null
        builder.add(rest.substring(pos), start, -1)
        if (builder.isEmpty()) return null
        return builder.build(lineTime)
    }

    /** Converts NetEase YRC `[start,duration](wstart,wdur,0)text` rows to LRC. */
    fun yrcToLrc(yrc: String?): String? {
        if (yrc.isNullOrEmpty()) return null
        val sb = StringBuilder(yrc.length)
        for (row in yrc.split("\r\n", "\n", "\r")) {
            val line = YRC_LINE.matcher(row)
            if (!line.find()) continue
            sb.append('[').append(formatTime(line.group(1)!!.toLong())).append(']')
            val word = YRC_WORD.matcher(row)
            word.region(line.end(), row.length)
            var end = -1L
            var pos = -1
            while (word.find()) {
                if (pos >= 0) {
                    sb.append(row, pos, word.start())
                    sb.append('<').append(formatTime(end)).append('>')
                }
                val start = word.group(1)!!.toLong()
                end = start + word.group(2)!!.toLong()
                sb.append('<').append(formatTime(start)).append('>')
                pos = word.end()
            }
            if (pos >= 0) {
                sb.append(row, pos, row.length)
                sb.append('<').append(formatTime(end)).append('>')
            }
            sb.append('\n')
        }
        return sb.toString()
    }

    fun parseTtml(xml: String?, provider: String, durationMs: Long = 0L): Lyrics? {
        if (xml.isNullOrBlank()) return null
        return try {
            val root = parseXmlTree(xml) ?: return null
            val body = root.firstDescendant("body") ?: return null
            val paragraphs = ArrayList<XmlElement>()
            body.collect("p", paragraphs)
            val raw = ArrayList<RawLyricLine>()
            for (p in paragraphs) {
                val builder = TimedTextBuilder()
                walkTtml(p, builder)
                var time = parseTtmlTime(p.attr("begin"))
                if (time < 0) time = builder.firstStart()
                if (time < 0) continue
                if (builder.isEmpty()) {
                    val plain = cleanSpace(p.flatten())
                    if (plain.isNotEmpty()) raw.add(RawLyricLine(time, plain))
                } else {
                    raw.add(builder.build(time))
                }
            }
            buildLyrics(raw, provider, durationMs)
        } catch (_: Throwable) {
            null
        }
    }

    private class XmlElement(val name: String) {
        val attrs = HashMap<String, String>()
        val children = ArrayList<Any>()

        fun attr(name: String): String? = attrs[name]

        fun hasElements(): Boolean = children.any { it is XmlElement }

        fun collect(name: String, out: ArrayList<XmlElement>) {
            for (child in children) {
                if (child is XmlElement) {
                    if (child.name == name) out.add(child) else child.collect(name, out)
                }
            }
        }

        fun firstDescendant(name: String): XmlElement? {
            val out = ArrayList<XmlElement>(1)
            collect(name, out)
            return out.firstOrNull()
        }

        fun flatten(): String {
            val sb = StringBuilder()
            appendFlatten(sb)
            return sb.toString()
        }

        private fun appendFlatten(sb: StringBuilder) {
            for (child in children) {
                when (child) {
                    is String -> sb.append(child)
                    is XmlElement -> {
                        if (child.name == "br") sb.append(' ') else child.appendFlatten(sb)
                    }
                }
            }
        }
    }

    private fun parseXmlTree(xml: String): XmlElement? {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(StringReader(xml))
        val stack = ArrayList<XmlElement>()
        var root: XmlElement? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (stack.size > 64) return null
                    val el = XmlElement(parser.name)
                    for (i in 0 until parser.attributeCount) {
                        el.attrs[parser.getAttributeName(i)] = parser.getAttributeValue(i)
                    }
                    if (stack.isEmpty()) root = el else stack[stack.size - 1].children.add(el)
                    stack.add(el)
                }
                XmlPullParser.END_TAG -> {
                    if (stack.isNotEmpty()) stack.removeAt(stack.size - 1)
                }
                XmlPullParser.TEXT -> {
                    if (stack.isNotEmpty()) stack[stack.size - 1].children.add(parser.text)
                }
            }
            event = parser.next()
        }
        return root
    }

    private fun walkTtml(parent: XmlElement, builder: TimedTextBuilder) {
        for (child in parent.children) {
            when (child) {
                is String -> builder.appendText(child)
                is XmlElement -> {
                    val role = child.attr("role")
                    if (role == "x-bg" || role == "x-translation" || role == "x-roman") {
                        continue
                    }
                    if (child.name == "br") {
                        builder.space(" ")
                        continue
                    }
                    val begin = if (child.name == "span") parseTtmlTime(child.attr("begin")) else -1L
                    if (begin >= 0 && !child.hasElements()) {
                        builder.add(child.flatten(), begin, parseTtmlTime(child.attr("end")))
                    } else {
                        walkTtml(child, builder)
                    }
                }
            }
        }
    }

    fun parseTtmlTime(value: String?): Long {
        if (value.isNullOrBlank()) return -1L
        var s = value.trim()
        var unit = 1000.0
        if (s.endsWith("ms")) {
            s = s.substring(0, s.length - 2)
            unit = 1.0
        } else if (s.endsWith("s")) {
            s = s.substring(0, s.length - 1)
        } else if (s.endsWith("m")) {
            s = s.substring(0, s.length - 1)
            unit = 60_000.0
        }
        return try {
            var total = 0.0
            for (part in s.split(":")) total = total * 60.0 + part.toDouble()
            if (total < 0 || total.isNaN() || total.isInfinite()) -1L
            else Math.round(total * unit)
        } catch (_: Throwable) {
            -1L
        }
    }

    private fun cleanSpace(s: String): String = s.replace(Regex("\\s+"), " ").trim()

    /**
     * LRCLIB's `lyricsfile` is a small YAML subset:
     *   lines:
     *     - start_ms: "..."
     *       text: "..."
     *       words:
     *         - text: "..."
     *           start_ms: "..."
     *           end_ms: "..."
     */
    fun parseLrclibWordFile(document: String?, provider: String, durationMs: Long = 0L): Lyrics? {
        if (document.isNullOrBlank()) return null
        return try {
            val root = MiniYaml.parse(document) as? Map<*, *> ?: return null
            val lines = root["lines"] as? List<*> ?: return null
            val raw = ArrayList<RawLyricLine>()
            for (entry in lines) {
                val map = entry as? Map<*, *> ?: continue
                val start = yamlLong(map["start_ms"])
                val text = map["text"] as? String
                if (start < 0 || text == null) continue
                val wordList = map["words"] as? List<*>
                val builder = TimedTextBuilder()
                if (wordList != null) {
                    for (w in wordList) {
                        val wm = w as? Map<*, *> ?: continue
                        val part = wm["text"] as? String
                        val ws = yamlLong(wm["start_ms"])
                        val we = yamlLong(wm["end_ms"])
                        if (part != null && ws >= 0) builder.add(part, ws, we)
                    }
                }
                if (builder.isEmpty()) {
                    raw.add(RawLyricLine(start, text.trim()))
                } else {
                    builder.closeLast(yamlLong(map["end_ms"]))
                    raw.add(builder.build(start))
                }
            }
            buildLyrics(raw, provider, durationMs)
        } catch (_: Throwable) {
            null
        }
    }

    private fun yamlLong(value: Any?): Long {
        val s = value as? String ?: return -1L
        return s.trim().toLongOrNull() ?: -1L
    }
}

/** Minimal indentation-based YAML reader for quoted scalars, maps and lists. */
internal object MiniYaml {
    private data class Row(val indent: Int, val content: String)

    fun parse(document: String): Any? {
        val rows = ArrayList<Row>()
        for (raw in document.split("\r\n", "\n", "\r")) {
            var i = 0
            while (i < raw.length && raw[i] == ' ') i++
            val content = raw.substring(i).trim()
            if (content.isEmpty() || content.startsWith("#") ||
                content == "---" || content == "..."
            ) continue
            rows.add(Row(i, content))
        }
        return Reader(rows).read()
    }

    private class Reader(private val rows: ArrayList<Row>) {
        private var pos = 0

        fun read(): Any? {
            if (rows.isEmpty()) return null
            return node(rows[0].indent)
        }

        private fun peek(): Row? = if (pos < rows.size) rows[pos] else null

        private fun isItem(row: Row): Boolean =
            row.content == "-" || row.content.startsWith("- ")

        private fun node(indent: Int): Any? {
            val row = peek() ?: return null
            if (row.indent != indent) return null
            return if (isItem(row)) list(indent) else map(indent)
        }

        private fun list(indent: Int): List<Any?> {
            val out = ArrayList<Any?>()
            while (true) {
                val row = peek() ?: break
                if (row.indent != indent || !isItem(row)) break
                val rest = row.content.substring(1).trim()
                if (rest.isEmpty()) {
                    pos++
                    val child = peek()
                    out.add(if (child != null && child.indent > indent) node(child.indent) else null)
                    continue
                }
                val restIndent = indent + row.content.indexOf(rest, 1)
                rows[pos] = Row(restIndent, rest)
                out.add(if (keyColon(rest) >= 0) map(restIndent) else scalar(restIndent, rest))
            }
            return out
        }

        private fun map(indent: Int): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            while (true) {
                val row = peek() ?: break
                if (row.indent != indent || isItem(row)) break
                val colon = keyColon(row.content)
                if (colon < 0) {
                    pos++
                    continue
                }
                val key = decode(row.content.substring(0, colon)) ?: ""
                val value = row.content.substring(colon + 1).trim()
                if (value.isEmpty()) {
                    pos++
                    val child = peek()
                    out[key] = if (child != null &&
                        (child.indent > indent ||
                            (child.indent == indent && isItem(child)))
                    ) {
                        node(child.indent)
                    } else {
                        null
                    }
                } else if (value.startsWith("|") || value.startsWith(">")) {
                    pos++
                    out[key] = block(indent, value[0] == '|')
                } else {
                    out[key] = scalar(indent, value)
                }
            }
            return out
        }

        private fun scalar(indent: Int, first: String): String? {
            pos++
            val sb = StringBuilder(first)
            while (true) {
                val row = peek() ?: break
                if (row.indent <= indent) break
                sb.append(' ').append(row.content)
                pos++
            }
            return decode(sb.toString())
        }

        private fun block(indent: Int, literal: Boolean): String {
            val sb = StringBuilder()
            while (true) {
                val row = peek() ?: break
                if (row.indent <= indent) break
                if (sb.isNotEmpty()) sb.append(if (literal) '\n' else ' ')
                sb.append(row.content)
                pos++
            }
            return sb.toString()
        }

        private fun keyColon(content: String): Int {
            val first = content[0]
            if (first == '\'' || first == '"') {
                val end = closingQuote(content, 0)
                if (end < 0) return -1
                val c = end + 1
                return if (c < content.length && content[c] == ':' &&
                    (c + 1 == content.length || content[c + 1] == ' ')
                ) c else -1
            }
            for (i in content.indices) {
                if (content[i] == ':' &&
                    (i + 1 == content.length || content[i + 1] == ' ')
                ) return i
            }
            return -1
        }

        private fun closingQuote(s: String, open: Int): Int {
            val q = s[open]
            var i = open + 1
            while (i < s.length) {
                val c = s[i]
                if (q == '"' && c == '\\') {
                    i += 2
                    continue
                }
                if (c == q) {
                    if (q == '\'' && i + 1 < s.length && s[i + 1] == '\'') {
                        i += 2
                        continue
                    }
                    return i
                }
                i++
            }
            return -1
        }

        private fun decode(raw: String?): String? {
            val value = raw?.trim() ?: return null
            if (value.isEmpty() || value == "~" || value == "null") return null
            val q = value[0]
            if (q != '\'' && q != '"') return value
            if (closingQuote(value, 0) != value.length - 1) return value
            val body = value.substring(1, value.length - 1)
            if (q == '\'') return body.replace("''", "'")
            val sb = StringBuilder(body.length)
            var i = 0
            while (i < body.length) {
                val c = body[i]
                if (c != '\\') {
                    sb.append(c)
                    i++
                    continue
                }
                i++
                if (i >= body.length) break
                val e = body[i]
                val hex = when (e) {
                    'x' -> 2
                    'u' -> 4
                    'U' -> 8
                    else -> 0
                }
                if (hex > 0) {
                    if (i + hex < body.length) {
                        val code = body.substring(i + 1, i + 1 + hex)
                            .toIntOrNull(16)
                        if (code != null && code in 0..0x10FFFF) {
                            sb.appendCodePoint(code)
                        }
                        i += hex
                    }
                } else {
                    when (e) {
                        'n' -> sb.append('\n')
                        't' -> sb.append('\t')
                        'r' -> sb.append('\r')
                        '0' -> sb.append('\u0000')
                        '_' -> sb.append('\u00A0')
                        'N' -> sb.append('\u0085')
                        else -> sb.append(e)
                    }
                }
                i++
            }
            return sb.toString()
        }
    }
}
