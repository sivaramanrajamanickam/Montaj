package app.montaj.render

import app.montaj.model.MediaClip
import app.montaj.template.FrameStyle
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
    /** Frame drawn around this shot. */
    val frame: FrameStyle = FrameStyle.NONE,
) {
    val endMs: Long get() = startMs + durationMs
}

object Timeline {
    const val OUTPUT_WIDTH = 1920
    const val OUTPUT_HEIGHT = 1080
    const val FRAME_RATE = 30

    /**
     * Lays out the montage. [seed] drives the style's variation (shot rhythm and
     * transition mix), so "Remix" gives a fresh but still on-style edit.
     */
    fun build(clips: List<MediaClip>, template: Template, seed: Long = 0L, frameChoice: FrameStyle? = null): List<Segment> {
        val frame = frameChoice ?: template.frameStyle
        val frameRnd = java.util.Random(seed * 31 + 7)
        var lastFrame: FrameStyle? = null
        fun frameFor(): FrameStyle {
            if (frame != FrameStyle.MIX) return frame
            var f = FrameStyle.drawable[frameRnd.nextInt(FrameStyle.drawable.size)]
            if (f == lastFrame) f = FrameStyle.drawable[(FrameStyle.drawable.indexOf(f) + 1) % FrameStyle.drawable.size]
            lastFrame = f
            return f
        }
        val rnd = java.util.Random(seed xor template.id.hashCode().toLong())
        val pacing = template.pacing.ifEmpty { listOf(1f) }
        val offset = rnd.nextInt(pacing.size)
        val styleTransitions = AutoTransitions.fromStyle(clips.size, template, rnd)
        var cursor = 0L
        return clips.mapIndexed { i, clip ->
            // Rhythm: pattern multiplier, a little random jitter, and a longer first and last shot.
            var factor = pacing[(i + offset) % pacing.size] * (0.88f + rnd.nextFloat() * 0.24f)
            if (i == 0) factor *= 1.25f
            if (i == clips.lastIndex && i > 0) factor *= 1.4f
            val wanted = clip.durationOverrideMs ?: if (clip.isVideo) {
                if (template.videoClipMaxMs <= 0) clip.sourceDurationMs else (template.videoClipMaxMs * factor).toLong()
            } else {
                (template.photoDurationMs * factor).toLong()
            }
            val duration = (if (clip.isVideo) minOf(wanted, clip.sourceDurationMs) else wanted).coerceAtLeast(300)
            val seg = Segment(clip, cursor, 0L, duration, clip.transitionIn ?: styleTransitions[i], frameFor())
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
    /** The style's own transition mix for each shot (used when the user hasn't chosen one). */
    fun fromStyle(count: Int, template: Template, rnd: java.util.Random): List<Transition> {
        val pool = template.transitionPool
        if (pool.isEmpty()) return List(count) { template.transition }
        val out = mutableListOf<Transition>()
        repeat(count) { i ->
            var t = pool[rnd.nextInt(pool.size)]
            // Avoid the same eye-catching transition twice in a row.
            var guard = 0
            while (i > 0 && t == out.last() && t != Transition.CUT && guard++ < 4) t = pool[rnd.nextInt(pool.size)]
            if (t == Transition.SPIN && out.takeLast(4).contains(Transition.SPIN)) t = Transition.CUT
            out += t
        }
        if (out.isNotEmpty()) out[0] = if (pool.contains(Transition.FADE_BLACK)) Transition.FADE_BLACK else Transition.CUT
        return out
    }

    fun pick(clipCount: Int, template: Template, seed: Long = System.currentTimeMillis()): List<Transition> {
        val fast = template.photoDurationMs < 1800
        val pool = if (fast) {
            listOf(Transition.CUT, Transition.FLASH, Transition.ZOOM_PUNCH, Transition.WHIP, Transition.SHAKE, Transition.SLIDE_UP, Transition.CUT)
        } else {
            listOf(Transition.FADE_BLACK, Transition.CUT, Transition.ZOOM_PUNCH, Transition.WHIP, Transition.SLIDE_UP, Transition.FADE_BLACK, Transition.SPIN)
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
