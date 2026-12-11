package app.montaj.captions

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import app.montaj.model.Caption

/** Writes captions as a standard .srt subtitle file (for YouTube uploads etc). */
object Srt {
    fun format(captions: List<Caption>): String = buildString {
        captions.sortedBy { it.startMs }.forEachIndexed { i, c ->
            append(i + 1).append('\n')
            append(time(c.startMs)).append(" --> ").append(time(c.endMs)).append('\n')
            append(c.text.trim()).append("\n\n")
        }
    }

    data class Cue(val startMs: Long, val endMs: Long, val text: String)

    private val timing = Regex("""(?:(\d{1,2}):)?(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(?:(\d{1,2}):)?(\d{2}):(\d{2})[,.](\d{1,3})""")

    /** Reads .srt or .vtt subtitle text. Formatting tags like <i> are removed. */
    fun parse(content: String): List<Cue> {
        val cues = mutableListOf<Cue>()
        val lines = content.replace("\r", "").replace("\uFEFF", "").lines()
        var i = 0
        while (i < lines.size) {
            val m = timing.find(lines[i])
            if (m == null) { i++; continue }
            val g = m.groupValues
            fun ms(h: String, mi: String, s: String, f: String) =
                (h.toLongOrNull() ?: 0L) * 3_600_000 + mi.toLong() * 60_000 + s.toLong() * 1000 + f.padEnd(3, '0').toLong()
            val start = ms(g[1], g[2], g[3], g[4])
            val end = ms(g[5], g[6], g[7], g[8])
            i++
            val text = StringBuilder()
            while (i < lines.size && lines[i].isNotBlank()) {
                if (text.isNotEmpty()) text.append('\n')
                text.append(lines[i].replace(Regex("<[^>]+>"), "").replace(Regex("\\{[^}]*}"), ""))
                i++
            }
            if (end > start && text.isNotBlank()) cues += Cue(start, end, text.toString().trim())
        }
        return cues
    }

    private fun time(ms: Long): String {
        val h = ms / 3_600_000
        val m = ms / 60_000 % 60
        val s = ms / 1000 % 60
        val f = ms % 1000
        return "%02d:%02d:%02d,%03d".format(h, m, s, f)
    }

    /** Saves to Downloads/Montaj and returns the file name. */
    fun saveToDownloads(context: Context, captions: List<Caption>, baseName: String): String {
        val name = "$baseName.srt"
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "application/x-subrip")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Montaj")
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("Could not create subtitle file")
        context.contentResolver.openOutputStream(uri)!!.use { it.write(format(captions).toByteArray()) }
        return name
    }
}
