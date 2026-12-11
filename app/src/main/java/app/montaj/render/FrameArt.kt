package app.montaj.render

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import app.montaj.template.FrameStyle
import app.montaj.template.Transition
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Artwork for frame styles and cartoon transitions. Frames are drawn at half
 * resolution (960x540) and wipe masks at quarter resolution, then scaled up
 * by the overlay, which keeps memory low.
 */
object FrameArt {
    const val FRAME_W = 960
    const val FRAME_H = 540
    const val MASK_W = 480
    const val MASK_H = 270

    /** How the video itself is shrunk/moved so it sits inside the frame's window (scale, y shift in NDC). */
    fun inset(style: FrameStyle): Pair<Float, Float> = when (style) {
        FrameStyle.ROUNDED -> 0.86f to 0f
        FrameStyle.POLAROID -> 0.78f to 0.07f
        FrameStyle.NEON -> 0.92f to 0f
        FrameStyle.COMIC -> 0.88f to 0f
        else -> 1f to 0f
    }

    private val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }

    private fun window(style: FrameStyle): RectF {
        val (s, dy) = inset(style)
        val w = FRAME_W * s
        val h = FRAME_H * s
        val cx = FRAME_W / 2f
        val cy = FRAME_H / 2f - dy * FRAME_H / 2f
        return RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
    }

    fun frame(style: FrameStyle): Bitmap {
        val bmp = createBitmap(FRAME_W, FRAME_H)
        val c = Canvas(bmp)
        val win = window(style)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        when (style) {
            FrameStyle.ROUNDED -> {
                p.shader = LinearGradient(0f, 0f, FRAME_W.toFloat(), FRAME_H.toFloat(), 0xFF2A1A14.toInt(), 0xFF1B1622.toInt(), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, FRAME_W.toFloat(), FRAME_H.toFloat(), p)
                c.drawRoundRect(win, 28f, 28f, clear)
            }
            FrameStyle.POLAROID -> {
                c.drawColor(0xFF1C1C22.toInt())
                val card = RectF(win.left - 22f, win.top - 22f, win.right + 22f, win.bottom + 70f)
                p.color = 0x66000000; p.maskFilter = BlurMaskFilter(18f, BlurMaskFilter.Blur.NORMAL)
                c.drawRect(RectF(card.left + 6, card.top + 10, card.right + 6, card.bottom + 10), p)
                p.maskFilter = null; p.color = 0xFFF6F2E9.toInt()
                c.drawRect(card, p)
                c.drawRect(win, clear)
            }
            FrameStyle.FILM -> {
                val bar = FRAME_H * 0.09f
                p.color = Color.BLACK
                c.drawRect(0f, 0f, FRAME_W.toFloat(), bar, p)
                c.drawRect(0f, FRAME_H - bar, FRAME_W.toFloat(), FRAME_H.toFloat(), p)
                p.color = 0xFFEDE6D6.toInt()
                var x = 14f
                while (x < FRAME_W) {
                    c.drawRoundRect(RectF(x, bar * 0.3f, x + 18f, bar * 0.7f), 4f, 4f, p)
                    c.drawRoundRect(RectF(x, FRAME_H - bar * 0.7f, x + 18f, FRAME_H - bar * 0.3f), 4f, 4f, p)
                    x += 38f
                }
            }
            FrameStyle.NEON -> {
                c.drawColor(0xFF0B0B10.toInt())
                c.drawRoundRect(win, 18f, 18f, clear)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 10f; p.color = 0xFFFF3CAC.toInt(); p.maskFilter = BlurMaskFilter(14f, BlurMaskFilter.Blur.NORMAL)
                c.drawRoundRect(win, 18f, 18f, p)
                p.strokeWidth = 4f; p.color = 0xFF7DF9FF.toInt(); p.maskFilter = null
                c.drawRoundRect(win, 18f, 18f, p)
            }
            FrameStyle.COMIC -> {
                c.drawColor(0xFFFFD23F.toInt())
                p.color = 0xFFFF8C42.toInt()
                var y = 6f
                var row = 0
                while (y < FRAME_H) {
                    var x = if (row % 2 == 0) 6f else 15f
                    while (x < FRAME_W) { c.drawCircle(x, y, 3.2f, p); x += 18f }
                    y += 16f; row++
                }
                c.drawRect(win, clear)
                p.color = Color.BLACK; p.style = Paint.Style.STROKE; p.strokeWidth = 9f
                c.drawRect(win, p)
            }
            else -> Unit
        }
        return bmp
    }

    // ---- Cartoon wipes ----

    private fun heartPath(cx: Float, cy: Float, size: Float): Path = Path().apply {
        val s = size / 2f
        moveTo(cx, cy + s * 0.9f)
        cubicTo(cx - s * 1.6f, cy - s * 0.2f, cx - s * 0.8f, cy - s * 1.4f, cx, cy - s * 0.5f)
        cubicTo(cx + s * 0.8f, cy - s * 1.4f, cx + s * 1.6f, cy - s * 0.2f, cx, cy + s * 0.9f)
        close()
    }

    private fun starPath(cx: Float, cy: Float, size: Float): Path = Path().apply {
        val outer = size / 2f
        val inner = outer * 0.45f
        for (k in 0 until 10) {
            val r = if (k % 2 == 0) outer else inner
            val a = Math.toRadians(-90.0 + k * 36.0)
            val x = cx + (r * cos(a)).toFloat()
            val y = cy + (r * sin(a)).toFloat()
            if (k == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    /** Black frame with a shape-shaped window. [open] 0 = fully closed (black), 1 = shape covers the whole frame. */
    fun wipeMask(type: Transition, open: Float): Bitmap {
        val bmp = createBitmap(MASK_W, MASK_H)
        val c = Canvas(bmp)
        c.drawColor(Color.BLACK)
        if (open <= 0f) return bmp
        val cx = MASK_W / 2f
        val cy = MASK_H / 2f
        val diag = hypot(MASK_W.toFloat(), MASK_H.toFloat())
        when (type) {
            Transition.HEART -> c.drawPath(heartPath(cx, cy + MASK_H * 0.05f, diag * 1.9f * open), clear)
            Transition.STAR -> c.drawPath(starPath(cx, cy, diag * 2.4f * open), clear)
            else -> c.drawCircle(cx, cy, diag / 2f * 1.05f * open, clear)
        }
        return bmp
    }

    private val words = listOf("POW!", "BAM!", "WOW!", "ZAP!", "BOOM!", "YAY!")

    /** A comic-book burst sticker. */
    fun burst(index: Int): Bitmap {
        val w = 620; val h = 420
        val bmp = createBitmap(w, h)
        val c = Canvas(bmp)
        val cx = w / 2f; val cy = h / 2f
        val path = Path()
        val spikes = 14
        for (k in 0 until spikes * 2) {
            val r = if (k % 2 == 0) 1f else 0.72f
            val a = Math.toRadians(k * 180.0 / spikes)
            val x = cx + (w / 2f - 10) * r * cos(a).toFloat()
            val y = cy + (h / 2f - 10) * r * sin(a).toFloat()
            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = if (index % 2 == 0) 0xFFFFE14D.toInt() else 0xFF7DF9FF.toInt()
        c.drawPath(path, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 10f; p.color = Color.BLACK; p.strokeJoin = Paint.Join.ROUND
        c.drawPath(path, p)
        val text = words[index % words.size]
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD_ITALIC)
            textSize = 128f
            textAlign = Paint.Align.CENTER
        }
        val baseline = cy - (tp.descent() + tp.ascent()) / 2
        tp.style = Paint.Style.STROKE; tp.strokeWidth = 14f; tp.color = Color.BLACK
        c.drawText(text, cx, baseline, tp)
        tp.style = Paint.Style.FILL; tp.color = 0xFFE63946.toInt()
        c.drawText(text, cx, baseline, tp)
        return bmp
    }
}
