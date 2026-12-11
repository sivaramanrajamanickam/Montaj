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
