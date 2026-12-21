package pl.radiodrive.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import pl.radiodrive.app.audio.LibrarySearch
import pl.radiodrive.app.util.quietly
import java.io.File

/** A sentence or two of a transcript. [startMs] is -1 when the transcript has no times. */
data class TranscriptLine(val startMs: Long, val text: String, val speaker: String = "")

/** Transcripts published with podcasts (`<podcast:transcript>`): VTT, SRT, JSON, or plain text and HTML. */
object Transcripts {
    private const val MAX_LINES = 20_000
    private const val LINE_CHARS = 240
    private const val SENTENCE_CHARS = 40
    private const val PAUSE_MS = 4_000L

    /** Which of a feed's formats to take: those with times first. Lower is better, null = unknown. */
    fun rank(type: String, url: String): Int? {
        val t = type.lowercase().substringBefore(';').trim()
        val ext = url.substringBefore('?').substringAfterLast('.', "").lowercase()
        return when {
            "json" in t || (t.isBlank() && ext == "json") -> 0
            "vtt" in t || (t.isBlank() && ext == "vtt") -> 1
            "srt" in t || "subrip" in t || ext == "srt" -> 2
            "html" in t || (t.isBlank() && ext in setOf("html", "htm")) -> 3
            t == "text/plain" || (t.isBlank() && ext == "txt") -> 4
            else -> null
        }
    }

    fun parse(raw: String): List<TranscriptLine> {
        val text = raw.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').trim()
        if (text.isEmpty()) return emptyList()
        val lines = when {
            text.startsWith("{") || text.startsWith("[") -> joined(parseJson(text))
            text.startsWith("WEBVTT") || timing.containsMatchIn(text) -> joined(parseCues(text))
            else -> parsePlain(text)
        }
        return lines.take(MAX_LINES)
    }

    private class Cue(val startMs: Long, val endMs: Long, val text: String, val speaker: String)

    private val timing = Regex("""((?:\d+:)?\d{1,2}:\d{2}[.,]\d{1,3})\s*-->\s*((?:\d+:)?\d{1,2}:\d{2}[.,]\d{1,3})""")
    private val voice = Regex("""<v(?:\.[^ >]*)?\s+([^>]+)>""")
    private val tag = Regex("<[^>]*>")
    private val spaces = Regex("\\s+")

    private fun time(s: String): Long = PodcastCodec.parseNormalPlayTime(s.replace(',', '.')) ?: 0L

    private fun parseCues(text: String): List<Cue> = text.split(Regex("\n[ \t]*\n")).mapNotNull { block ->
        val rows = block.lines()
        val at = rows.indexOfFirst { timing.containsMatchIn(it) }
        if (at < 0) return@mapNotNull null
        val m = timing.find(rows[at]) ?: return@mapNotNull null
        val body = rows.drop(at + 1).joinToString(" ")
        val speaker = voice.find(body)?.groupValues?.get(1)?.let(::plain).orEmpty()
        val words = plain(body)
        if (words.isEmpty()) null else Cue(time(m.groupValues[1]), time(m.groupValues[2]), words, speaker)
    }

    private fun parseJson(text: String): List<Cue> = runCatching {
        val arr = if (text.startsWith("[")) JSONArray(text) else JSONObject(text).let { it.optJSONArray("segments") ?: it.optJSONArray("cues") } ?: JSONArray()
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val start = o.optDouble("startTime", o.optDouble("start", Double.NaN))
            if (start.isNaN() || start < 0) return@mapNotNull null
            val end = o.optDouble("endTime", o.optDouble("end", start))
            val body = plain(o.optString("body").ifBlank { o.optString("text") })
            if (body.isEmpty()) null else Cue((start * 1000).toLong(), (end * 1000).toLong(), body, o.optString("speaker").trim())
        }
    }.getOrDefault(emptyList())

    /** Short captions (or single words) put together into sentences that can be read and tapped. */
    private fun joined(cues: List<Cue>): List<TranscriptLine> {
        val out = mutableListOf<TranscriptLine>()
        val text = StringBuilder()
        var start = 0L
        var speaker = ""
        var lastEnd = 0L
        fun close() {
            if (text.isNotEmpty()) out += TranscriptLine(start, text.toString(), speaker)
            text.setLength(0)
        }
        for (c in cues.sortedBy { it.startMs }) {
            val newSpeaker = c.speaker.isNotBlank() && c.speaker != speaker
            if (text.isNotEmpty() && (newSpeaker || c.startMs - lastEnd > PAUSE_MS || text.length + c.text.length > LINE_CHARS)) close()
            if (text.isEmpty()) {
                start = c.startMs
                if (c.speaker.isNotBlank()) speaker = c.speaker
            } else if (c.text.first() !in ".,!?;:…") text.append(' ')
            text.append(c.text)
            lastEnd = maxOf(c.endMs, c.startMs)
            if (text.length >= SENTENCE_CHARS && text.trimEnd('"', '”', ')').last() in ".!?…") close()
        }
        close()
        return out
    }

    private fun parsePlain(text: String): List<TranscriptLine> {
        val paragraphs = if (tag.containsMatchIn(text)) {
            text.replace(Regex("(?is)<(script|style|head)\\b.*?</\\1>"), " ").split(Regex("(?i)</?(?:p|br|div|li|h[1-6]|cite|time)\\b[^>]*>"))
        } else text.split('\n')
        return paragraphs.map(::plain).filter { it.isNotEmpty() }.map { TranscriptLine(-1L, it) }
    }

    private fun plain(s: String): String = s.replace(tag, " ")
        .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'").replace("&amp;", "&")
        .replace(spaces, " ").trim()

    fun hasTimes(lines: List<TranscriptLine>): Boolean = lines.any { it.startMs >= 0L }

    /** The line heard at [positionMs]; -1 before the first or without times. */
    fun lineAt(lines: List<TranscriptLine>, positionMs: Long): Int =
        if (!hasTimes(lines)) -1 else lines.indexOfLast { it.startMs in 0L..positionMs }

    /** Lines with every word of [query]. */
    fun find(lines: List<TranscriptLine>, query: String): List<Int> {
        val words = LibrarySearch.normalize(query).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return lines.indices.filter { i -> LibrarySearch.normalize(lines[i].text).let { t -> words.all { it in t } } }
    }

    // ---------- saved form: one line each, "start <tab> speaker <tab> text <tab> text for searching" ----------

    fun encode(lines: List<TranscriptLine>): String = lines.joinToString("\n") {
        "${it.startMs}\t${it.speaker.replace('\t', ' ')}\t${it.text.replace('\t', ' ')}\t${LibrarySearch.normalize(it.text)}"
    }

    fun decode(raw: String): List<TranscriptLine> = raw.lineSequence().mapNotNull(::decodeLine).toList()

    private fun decodeLine(row: String): TranscriptLine? {
        val p = row.split('\t')
        return if (p.size < 3) null else TranscriptLine(p[0].toLongOrNull() ?: return null, p[2], p[1])
    }

    /**
     * Where the [words] (normalized) are in a saved transcript: a line with all of them, else, when all
     * are somewhere in it, the first line with the longest one.
     */
    fun findSaved(raw: String, words: List<String>): TranscriptLine? {
        if (words.isEmpty() || !words.all { raw.contains(it) }) return null
        val rare = words.maxBy { it.length }
        var first: String? = null
        val left = words.toMutableSet()
        for (row in raw.lineSequence()) {
            val text = row.substringAfterLast('\t')
            if (words.all { text.contains(it) }) return decodeLine(row)
            left.removeAll { text.contains(it) }
            if (first == null && text.contains(rare)) first = row
        }
        return if (left.isEmpty()) first?.let(::decodeLine) else null
    }
}

/** Transcripts saved on the phone, for reading without internet and for "Moje odcinki". */
object TranscriptStore {
    private const val MAX_BYTES = 6 * 1024 * 1024
    private const val MAX_FILES = 300

    private fun dir(context: Context) = File(context.filesDir, "podcast_transcripts")
    private fun file(context: Context, audioUrl: String) = File(dir(context), PodcastAutomation.fileKey(audioUrl) + ".txt")

    fun saved(context: Context, audioUrl: String): String? =
        runCatching { file(context, audioUrl).takeIf { it.isFile }?.readText() }.getOrNull()

    /** The keys of episodes that have one, so the others need no look at the disk. */
    fun savedKeys(context: Context): Set<String> =
        dir(context).listFiles()?.mapTo(HashSet()) { it.name.substringBefore('.') }.orEmpty()

    /** From the phone, else downloaded and kept. Null when it cannot be read or makes no sense. */
    fun load(context: Context, audioUrl: String, transcriptUrl: String): List<TranscriptLine>? {
        saved(context, audioUrl)?.let { return Transcripts.decode(it) }
        val raw = PodcastClient.fetchText(transcriptUrl, MAX_BYTES) ?: return null
        val lines = Transcripts.parse(raw).ifEmpty { return null }
        quietly {
            val target = file(context, audioUrl)
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, target.name + ".tmp")
            tmp.writeText(Transcripts.encode(lines))
            tmp.renameTo(target)
            prune(context)
        }
        return lines
    }

    private fun prune(context: Context) {
        val files = dir(context).listFiles() ?: return
        if (files.size > MAX_FILES) files.sortedByDescending { it.lastModified() }.drop(MAX_FILES).forEach { it.delete() }
    }
}
