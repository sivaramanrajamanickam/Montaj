package app.montaj.captions

import android.content.Context
import app.montaj.model.Caption
import app.montaj.model.CaptionStyle
import app.montaj.render.Segment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Turns speech in the montage's video clips into subtitles, fully on the phone
 * using the open-source Vosk recognizer. The small English model (~40 MB) is
 * downloaded once on first use.
 */
class AutoCaptioner(private val context: Context) {

    private data class Word(val text: String, val startMs: Long, val endMs: Long)

    private val modelName = "vosk-model-small-en-us-0.15"
    private val modelUrl = "https://alphacephei.com/vosk/models/$modelName.zip"
    private val modelRoot = File(context.filesDir, "vosk")
    private val modelDir = File(modelRoot, modelName)

    val isModelReady: Boolean get() = File(modelDir, "conf").exists() || File(modelDir, "am").exists()

    suspend fun ensureModel(onProgress: (String) -> Unit) = withContext(Dispatchers.IO) {
        if (isModelReady) return@withContext
        onProgress("Downloading speech model (about 40 MB, one time only)…")
        modelRoot.mkdirs()
        val conn = URL(modelUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 20000
        conn.readTimeout = 60000
        try {
            ZipInputStream(conn.inputStream.buffered()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val out = File(modelRoot, entry.name)
                    // Guard against zip entries that try to escape the folder.
                    require(out.canonicalPath.startsWith(modelRoot.canonicalPath)) { "Bad model archive" }
                    if (entry.isDirectory) out.mkdirs() else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { zip.copyTo(it) }
                    }
                    entry = zip.nextEntry
                }
            }
        } finally {
            conn.disconnect()
        }
        if (!isModelReady) error("Speech model download looks incomplete. Please try again.")
    }

    /**
     * Listens to every video shot and returns subtitles placed on the montage timeline.
     */
    suspend fun transcribe(
        segments: List<Segment>,
        style: CaptionStyle,
        onProgress: (String) -> Unit,
    ): List<Caption> = withContext(Dispatchers.Default) {
        ensureModel(onProgress)
        val model = Model(modelDir.absolutePath)
        val result = mutableListOf<Caption>()
        try {
            val videos = segments.filter { it.clip.isVideo }
            videos.forEachIndexed { n, seg ->
                ensureActive()
                onProgress("Listening to clip ${n + 1} of ${videos.size}…")
                val words = mutableListOf<Word>()
                Recognizer(model, AudioDecoder.TARGET_RATE.toFloat()).use { rec ->
                    rec.setWords(true)
                    AudioDecoder.decode(context, seg.clip.uri, seg.sourceStartMs, seg.sourceStartMs + seg.durationMs) { chunk ->
                        if (rec.acceptWaveForm(chunk, chunk.size)) words += parse(rec.result)
                    }
                    words += parse(rec.finalResult)
                }
                // Word times are relative to the clip's start; move them onto the montage timeline.
                val offset = seg.startMs
                result += group(words).map { line ->
                    Caption(
                        text = line.joinToString(" ") { it.text },
                        startMs = (offset + line.first().startMs).coerceAtMost(seg.endMs),
                        endMs = (offset + line.last().endMs + 250).coerceAtMost(seg.endMs),
                        style = style,
                        isSubtitle = true,
                    )
                }.filter { it.endMs > it.startMs }
            }
        } finally {
            model.close()
        }
        result
    }

    private fun parse(json: String): List<Word> {
        val arr = JSONObject(json).optJSONArray("result") ?: return emptyList()
        return (0 until arr.length()).map {
            val w = arr.getJSONObject(it)
            Word(w.getString("word"), (w.getDouble("start") * 1000).toLong(), (w.getDouble("end") * 1000).toLong())
        }
    }

    /** Groups words into readable subtitle lines: up to 7 words or 3.5 s, split at pauses. */
    private fun group(words: List<Word>): List<List<Word>> {
        val lines = mutableListOf<MutableList<Word>>()
        for (w in words) {
            val cur = lines.lastOrNull()
            val startNew = cur == null || cur.size >= 7 ||
                w.endMs - cur.first().startMs > 3500 ||
                w.startMs - cur.last().endMs > 700
            if (startNew) lines.add(mutableListOf(w)) else cur!!.add(w)
        }
        return lines
    }
}
