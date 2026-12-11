package app.montaj.media

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import app.montaj.model.MediaClip

/**
 * "Auto select": finds recent photos and videos in the gallery and picks a
 * spread of them across the chosen period, so the montage covers the whole trip/event.
 */
object AutoPick {
    data class Candidate(val clip: MediaClip, val takenAtMs: Long)

    fun recent(context: Context, days: Int, maxItems: Int): List<Candidate> {
        val since = System.currentTimeMillis() - days * 24L * 3600 * 1000
        val all = query(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false, since) +
            query(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, since)
        val sorted = all.sortedBy { it.takenAtMs }
        if (sorted.size <= maxItems) return sorted
        // Even spread over time instead of just the newest ones.
        val step = sorted.size.toFloat() / maxItems
        return (0 until maxItems).map { sorted[(it * step).toInt()] }
    }

    private fun query(context: Context, base: android.net.Uri, video: Boolean, sinceMs: Long): List<Candidate> {
        val cols = mutableListOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DATE_ADDED)
        if (video) cols += MediaStore.Video.VideoColumns.DURATION
        val out = mutableListOf<Candidate>()
        context.contentResolver.query(
            base, cols.toTypedArray(),
            "${MediaStore.MediaColumns.DATE_ADDED} >= ?", arrayOf((sinceMs / 1000).toString()),
            "${MediaStore.MediaColumns.DATE_ADDED} ASC",
        )?.use { c ->
            val idI = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val takenI = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val addedI = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val durI = if (video) c.getColumnIndexOrThrow(MediaStore.Video.VideoColumns.DURATION) else -1
            while (c.moveToNext()) {
                val uri = ContentUris.withAppendedId(base, c.getLong(idI))
                val taken = c.getLong(takenI).takeIf { it > 0 } ?: (c.getLong(addedI) * 1000)
                val dur = if (video) c.getLong(durI) else 0L
                if (video && dur < 1000) continue
                out += Candidate(MediaClip(uri, video, dur), taken)
            }
        }
        return out
    }
}
