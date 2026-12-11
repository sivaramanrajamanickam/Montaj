package app.montaj.music

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A Creative Commons track found online. */
data class OnlineTrack(
    val id: String,
    val title: String,
    val creator: String,
    val audioUrl: String,
    val durationMs: Long,
    val license: String,
    /** Ready-made credit line, for example "Song by Artist is licensed under CC BY 4.0." */
    val attribution: String,
    val pageUrl: String,
)

/**
 * Searches free, openly licensed music through the Openverse API
 * (https://api.openverse.org). No API key is needed for light personal use.
 * Only licenses that allow commercial use are requested, so the montage can
 * be posted anywhere. Some tracks still require a credit line (CC BY).
 */
object OnlineMusic {
    private const val API = "https://api.openverse.org/v1/audio/"

    suspend fun search(query: String): List<OnlineTrack> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query.ifBlank { "background music" }, "UTF-8")
        // Openverse only allows up to 20 results per page without an account (more gives HTTP 401).
        val body = get("$API?q=$q&license_type=commercial&category=music&page_size=20")
            ?: get("$API?q=$q&license_type=commercial&page_size=20")
            ?: error("Music search is unavailable right now. Please try again later, or upload your own audio.")
        run {
            val results = JSONObject(body).optJSONArray("results") ?: return@withContext emptyList()
            (0 until results.length()).mapNotNull { i ->
                val o = results.getJSONObject(i)
                val audio = o.optString("url")
                if (audio.isBlank()) return@mapNotNull null
                OnlineTrack(
                    id = o.optString("id"),
                    title = o.optString("title").ifBlank { "Untitled" },
                    creator = o.optString("creator").ifBlank { "Unknown artist" },
                    audioUrl = audio,
                    durationMs = o.optLong("duration", 0L),
                    license = (o.optString("license") + " " + o.optString("license_version")).trim().uppercase(),
                    attribution = o.optString("attribution"),
                    pageUrl = o.optString("foreign_landing_url"),
                )
            }
        }
    }

    /** Returns the body for HTTP 200, or null for any other answer. */
    private fun get(url: String): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("User-Agent", "Montaj-Android/0.1 (personal video editor)")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (conn.responseCode == 200) conn.inputStream.bufferedReader().use { it.readText() } else null
        } catch (e: java.io.IOException) {
            null
        } finally {
            conn.disconnect()
        }
    }

    /** Downloads the track into the app cache and returns a local file uri. */
    suspend fun download(context: Context, track: OnlineTrack): Uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "music").apply { mkdirs() }
        val ext = track.audioUrl.substringAfterLast('.', "mp3").take(4).filter { it.isLetterOrDigit() }.ifBlank { "mp3" }
        val file = File(dir, "${track.id}.$ext")
        if (!file.exists() || file.length() == 0L) {
            val tmp = File(dir, "${track.id}.part")
            var conn = URL(track.audioUrl).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "Montaj-Android/0.1")
            // Follow one cross-protocol redirect, which HttpURLConnection won't do on its own.
            if (conn.responseCode in 300..399) {
                val next = conn.getHeaderField("Location")
                conn.disconnect()
                conn = URL(next).openConnection() as HttpURLConnection
            }
            conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            conn.disconnect()
            tmp.renameTo(file)
        }
        Uri.fromFile(file)
    }
}
