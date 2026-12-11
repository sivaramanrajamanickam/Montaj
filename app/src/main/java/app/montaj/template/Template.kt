package app.montaj.template

import android.content.Context
import app.montaj.model.CaptionStyle
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** Decorative frame around the video. MIX changes the frame from clip to clip. */
enum class FrameStyle(val label: String) {
    NONE("None"),
    ROUNDED("Rounded"),
    POLAROID("Polaroid"),
    FILM("Film strip"),
    NEON("Neon"),
    COMIC("Comic"),
    MIX("Mix");

    companion object {
        val drawable = listOf(ROUNDED, POLAROID, FILM, NEON, COMIC)
    }
}

enum class Transition(val label: String, val defaultMs: Long) {
    CUT("Cut", 0),
    FADE_BLACK("Fade", 600),
    FLASH("Flash", 250),
    ZOOM_PUNCH("Zoom punch", 350),
    WHIP("Whip pan", 300),
    SLIDE_UP("Slide up", 350),
    SHAKE("Shake", 400),
    SPIN("Spin", 450),
    IRIS("Circle wipe", 700),
    HEART("Heart wipe", 800),
    STAR("Star wipe", 800),
    COMIC_POP("Comic pop", 700);

    val isColor: Boolean get() = this == FADE_BLACK || this == FLASH
    /** Cartoon transitions are drawn as animated overlays (shape wipes and comic bursts). */
    val isCartoon: Boolean get() = this == IRIS || this == HEART || this == STAR || this == COMIC_POP
    val isMotion: Boolean get() = this == ZOOM_PUNCH || this == WHIP || this == SLIDE_UP || this == SHAKE || this == SPIN
}

/**
 * A montage style. Templates are plain JSON files, so new ones can be added
 * by dropping a file into assets/templates/ or into the app's
 * files/templates/ folder (for templates downloaded later) without code changes.
 */
@Serializable
data class Template(
    val id: String,
    val name: String,
    val description: String,
    /** How long each photo stays on screen. */
    val photoDurationMs: Long,
    /** Longest part of each video to use. 0 keeps the whole video. */
    val videoClipMaxMs: Long,
    /** Main transition, used when [transitionPool] is empty. */
    val transition: Transition = Transition.CUT,
    /**
     * Transitions this style mixes through the video. Repeat an entry to make it
     * more common. Empty means every cut uses [transition].
     */
    val transitionPool: List<Transition> = emptyList(),
    /**
     * Shot-length rhythm: multipliers applied to [photoDurationMs] in a repeating
     * pattern, so shots aren't all the same length. [1.0] gives even pacing.
     */
    val pacing: List<Float> = listOf(1f),
    /** Transition length. 0 uses each transition's own default length. */
    val transitionMs: Long = 0,
    /** Slow zoom on every shot (Ken Burns effect). */
    val kenBurns: Boolean = false,
    /** Zoom level reached at the end of each shot when [kenBurns] is on. */
    val zoomEnd: Float = 1.1f,
    /** Cinematic black bars (2.39:1 look inside the 16:9 frame). */
    val letterbox: Boolean = false,
    /** Frame around the video for this style. */
    val frameStyle: FrameStyle = FrameStyle.NONE,
    val accentColor: String = "#FFC24B",
    val titleStyle: CaptionStyle = CaptionStyle(sizePx = 96),
    val captionStyle: CaptionStyle = CaptionStyle(),
)

object TemplateRepository {
    private val json = Json { ignoreUnknownKeys = true }

    fun loadAll(context: Context): List<Template> {
        val fromAssets = context.assets.list("templates").orEmpty()
            .filter { it.endsWith(".json") }
            .sorted()
            .mapNotNull { name ->
                runCatching {
                    context.assets.open("templates/$name").bufferedReader().use { json.decodeFromString<Template>(it.readText()) }
                }.getOrNull()
            }
        val extraDir = File(context.filesDir, "templates")
        val fromFiles = extraDir.listFiles { f -> f.extension == "json" }.orEmpty()
            .sortedBy { it.name }
            .mapNotNull { f -> runCatching { json.decodeFromString<Template>(f.readText()) }.getOrNull() }
        // Downloaded templates replace built-in ones with the same id.
        return (fromAssets + fromFiles).associateBy { it.id }.values.toList()
    }
}

/** Transition length for [t] under [template]. */
fun Template.lengthOf(t: Transition): Long = when {
    t == Transition.CUT -> 0
    transitionMs > 0 && t == transition -> transitionMs
    else -> t.defaultMs
}
