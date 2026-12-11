package app.montaj.render

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.core.graphics.createBitmap
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.MatrixTransformation
import androidx.media3.common.OverlaySettings
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.StaticOverlaySettings
import app.montaj.model.Caption
import app.montaj.template.Template
import app.montaj.template.Transition
import app.montaj.template.lengthOf
import kotlin.math.min

/*
 * All effects here run on the whole montage (composition level), so the
 * presentation time they receive is the position in the finished video.
 */

/**
 * Camera motion: slow Ken Burns zoom on every shot (if the template wants it)
 * plus the motion transitions (zoom punch, whip pan, spin) at the start of a shot.
 */
@UnstableApi
class MotionEffect(
    private val segments: List<Segment>,
    private val template: Template,
) : MatrixTransformation {
    override fun getMatrix(presentationTimeUs: Long): Matrix {
        val tMs = presentationTimeUs / 1000
        val i = Timeline.segmentAt(segments, tMs)
        val m = Matrix()
        if (i < 0) return m
        val s = segments[i]
        val sinceStart = (tMs - s.startMs).coerceAtLeast(0)

        if (template.kenBurns && template.zoomEnd > 1f) {
            val p = (sinceStart.toFloat() / s.durationMs).coerceIn(0f, 1f)
            val progress = if (i % 2 == 0) p else 1f - p
            val scale = 1f + (template.zoomEnd - 1f) * progress
            val drift = (template.zoomEnd - 1f) * 0.5f * (if (i % 3 == 0) 1f else -1f) * progress
            m.postScale(scale, scale)
            m.postTranslate(drift, 0f)
        }

        val tr = s.transitionIn
        val len = template.lengthOf(tr)
        if (tr.isMotion && i > 0 && len > 0 && sinceStart < len) {
            val left = 1f - sinceStart.toFloat() / len // 1 at the cut, 0 when settled
            val ease = left * left
            when (tr) {
                Transition.ZOOM_PUNCH -> { val z = 1f + 0.35f * ease; m.postScale(z, z) }
                Transition.WHIP -> m.postTranslate(2f * ease, 0f)
                Transition.SLIDE_UP -> m.postTranslate(0f, -2f * ease)
                Transition.SHAKE -> {
                    val wobble = kotlin.math.sin(sinceStart / 18.0).toFloat() * 0.06f * left
                    m.postScale(1.08f, 1.08f)
                    m.postTranslate(wobble, wobble * 0.6f)
                }
                Transition.SPIN -> { m.postRotate(120f * ease); val z = 1f + 0.5f * ease; m.postScale(z, z) }
                else -> Unit
            }
        }
        return m
    }
}

/** Fades through black, or flashes white, around cuts that use those transitions. */
@UnstableApi
class ColorTransitionEffect(
    private val segments: List<Segment>,
    private val template: Template,
) : RgbMatrix {
    override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray {
        val tMs = presentationTimeUs / 1000
        val i = Timeline.segmentAt(segments, tMs)
        var black = 0f
        var white = 0f
        if (i >= 0) {
            val s = segments[i]
            // Coming into this shot.
            val inT = s.transitionIn
            if (inT.isColor && !(i == 0 && inT == Transition.FLASH)) {
                val half = (template.lengthOf(inT) / 2).coerceAtLeast(1)
                val a = (1f - (tMs - s.startMs).toFloat() / half).coerceIn(0f, 1f)
                if (inT == Transition.FADE_BLACK) black = maxOf(black, a) else white = maxOf(white, a)
            }
            // Going out of this shot into the next one (or the end of the video).
            val outT = segments.getOrNull(i + 1)?.transitionIn ?: Transition.FADE_BLACK.takeIf { template.transition == it || it in template.transitionPool }
            if (outT != null && outT.isColor) {
                val half = (template.lengthOf(outT) / 2).coerceAtLeast(1)
                val a = (1f - (s.endMs - tMs).toFloat() / half).coerceIn(0f, 1f)
                if (outT == Transition.FADE_BLACK) black = maxOf(black, a) else white = maxOf(white, a)
            }
        }
        val keep = (1f - black) * (1f - white)
        return floatArrayOf(
            keep, 0f, 0f, 0f,
            0f, keep, 0f, 0f,
            0f, 0f, keep, 0f,
            white, white, white, 1f,
        )
    }
}

/**
 * Shows a set of non-overlapping captions, one at a time. Captions that overlap
 * in time are split across several of these "lanes" (see [captionLanes]).
 */
@UnstableApi
class CaptionLaneOverlay(captions: List<Caption>) : BitmapOverlay() {
    private val items = captions.sortedBy { it.startMs }
    private val bitmaps = HashMap<String, Bitmap>()
    private val empty: Bitmap = createBitmap(2, 2)

    private fun active(tMs: Long): Caption? = items.firstOrNull { tMs >= it.startMs && tMs < it.endMs }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val c = active(presentationTimeUs / 1000) ?: return empty
        return bitmaps.getOrPut(c.id) { CaptionRenderer.render(c.text, c.style) }
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val tMs = presentationTimeUs / 1000
        val c = active(tMs)
        val builder = StaticOverlaySettings.Builder()
        if (c == null) return builder.setAlphaScale(0f).build()
        val fade = 150f
        val alpha = min((tMs - c.startMs) / fade, (c.endMs - tMs) / fade).coerceIn(0f, 1f)
        return builder
            .setBackgroundFrameAnchor(0f, CaptionRenderer.anchorY(c.style))
            .setAlphaScale(alpha)
            .build()
    }
}

/** Static full-frame black bars. */
@UnstableApi
class LetterboxOverlay : BitmapOverlay() {
    private val bmp = CaptionRenderer.letterbox()
    override fun getBitmap(presentationTimeUs: Long): Bitmap = bmp
}

/** Splits captions into groups where no two captions overlap in time. */
fun captionLanes(captions: List<Caption>): List<List<Caption>> {
    val lanes = mutableListOf<MutableList<Caption>>()
    for (c in captions.sortedBy { it.startMs }) {
        val lane = lanes.firstOrNull { it.last().endMs <= c.startMs }
        if (lane != null) lane.add(c) else lanes.add(mutableListOf(c))
    }
    return lanes
}
