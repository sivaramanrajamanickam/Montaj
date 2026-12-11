package app.montaj.render

import app.montaj.model.MediaClip
import app.montaj.template.Template
import app.montaj.template.Transition

/** One shot of the montage, placed on the output timeline. */
data class Segment(
    val clip: MediaClip,
    /** Where the shot starts in the finished montage. */
    val startMs: Long,
    /** Where to start reading inside the source video (0 for photos). */
    val sourceStartMs: Long,
    val durationMs: Long,
    /** Transition into this shot (resolved from the clip or the template). */
    val transitionIn: Transition,
) {
    val endMs: Long get() = startMs + durationMs
}

object Timeline {
    const val OUTPUT_WIDTH = 1920
    const val OUTPUT_HEIGHT = 1080
    const val FRAME_RATE = 30

    fun build(clips: List<MediaClip>, template: Template): List<Segment> {
        var cursor = 0L
        return clips.map { clip ->
            val wanted = clip.durationOverrideMs ?: if (clip.isVideo) {
                if (template.videoClipMaxMs <= 0) clip.sourceDurationMs else template.videoClipMaxMs
            } else {
                template.photoDurationMs
            }
            val duration = (if (clip.isVideo) minOf(wanted, clip.sourceDurationMs) else wanted).coerceAtLeast(300)
            val seg = Segment(clip, cursor, 0L, duration, clip.transitionIn ?: template.transition)
            cursor += duration
            seg
        }
    }

    fun totalMs(segments: List<Segment>): Long = segments.lastOrNull()?.endMs ?: 0L

    fun segmentAt(segments: List<Segment>, timeMs: Long): Int {
        if (segments.isEmpty()) return -1
        val i = segments.indexOfFirst { timeMs < it.endMs }
        return if (i == -1) segments.lastIndex else i
    }
}

/** Picks varied transitions that suit the template's pace ("Auto transitions"). */
object AutoTransitions {
    fun pick(clipCount: Int, template: Template, seed: Long = System.currentTimeMillis()): List<Transition> {
        val fast = template.photoDurationMs < 1800
        val pool = if (fast) {
            listOf(Transition.CUT, Transition.FLASH, Transition.ZOOM_PUNCH, Transition.WHIP, Transition.CUT)
        } else {
            listOf(Transition.FADE_BLACK, Transition.CUT, Transition.ZOOM_PUNCH, Transition.WHIP, Transition.FADE_BLACK, Transition.SPIN)
        }
        val rnd = java.util.Random(seed)
        val out = mutableListOf<Transition>()
        repeat(clipCount) { i ->
            var t = pool[rnd.nextInt(pool.size)]
            if (i > 0 && t == out.last() && t != Transition.CUT) t = pool[(pool.indexOf(t) + 1) % pool.size]
            // Spin is loud: use it at most once every 5 shots.
            if (t == Transition.SPIN && out.takeLast(4).contains(Transition.SPIN)) t = Transition.CUT
            out += t
        }
        if (out.isNotEmpty()) out[0] = if (fast) Transition.CUT else Transition.FADE_BLACK
        return out
    }
}
