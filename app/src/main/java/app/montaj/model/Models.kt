package app.montaj.model

import android.net.Uri
import app.montaj.template.Transition
import kotlinx.serialization.Serializable
import java.util.UUID

/** A photo or video the user picked. */
data class MediaClip(
    val uri: Uri,
    val isVideo: Boolean,
    /** Full length of the source video in ms (0 for photos). */
    val sourceDurationMs: Long,
    /** Downsized copy used for rendering photos (see PhotoPrep). Null uses [uri]. */
    val renderUri: Uri? = null,
    /** Custom on-screen time for this shot. Null uses the template's pacing. */
    val durationOverrideMs: Long? = null,
    /** Transition into this shot. Null uses the template's default. */
    val transitionIn: Transition? = null,
    val id: String = UUID.randomUUID().toString(),
)

enum class CaptionFont { SANS, SERIF, MONO, CURSIVE, CONDENSED, CASUAL }

enum class CaptionPosition { TOP, MIDDLE, BOTTOM }

@Serializable
data class CaptionStyle(
    val font: CaptionFont = CaptionFont.SANS,
    val colorHex: String = "#FFFFFF",
    /** Text size in pixels on the 1920x1080 output frame. */
    val sizePx: Int = 54,
    val bold: Boolean = true,
    val outline: Boolean = true,
    val shadow: Boolean = true,
    val background: Boolean = false,
    val position: CaptionPosition = CaptionPosition.BOTTOM,
)

/** A piece of text shown over the video from [startMs] to [endMs] on the montage timeline. */
data class Caption(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val style: CaptionStyle,
    /** True for subtitles created by auto captions, false for text the user added. */
    val isSubtitle: Boolean = false,
    val id: String = UUID.randomUUID().toString(),
)

/** Background music, either a local upload or a downloaded online track. */
data class MusicTrack(
    val uri: Uri,
    val title: String,
    /** Credit line to show for Creative Commons tracks, null for the user's own audio. */
    val attribution: String? = null,
    val startOffsetMs: Long = 0,
    val volume: Float = 0.8f,
)
