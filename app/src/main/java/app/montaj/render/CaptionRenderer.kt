package app.montaj.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.createBitmap
import app.montaj.model.CaptionFont
import app.montaj.model.CaptionStyle

/**
 * Draws caption text to a bitmap. The same bitmap is used for the live preview
 * and burned into the exported video, so what you see is what you get.
 */
object CaptionRenderer {
    private const val MAX_WIDTH = 1700
    private const val PAD_X = 28
    private const val PAD_Y = 14

    fun typeface(style: CaptionStyle): Typeface {
        val family = when (style.font) {
            CaptionFont.SANS -> "sans-serif"
            CaptionFont.SERIF -> "serif"
            CaptionFont.MONO -> "monospace"
            CaptionFont.CURSIVE -> "cursive"
            CaptionFont.CONDENSED -> "sans-serif-condensed"
            CaptionFont.CASUAL -> "casual"
        }
        return Typeface.create(family, if (style.bold) Typeface.BOLD else Typeface.NORMAL)
    }

    fun parseColor(hex: String, fallback: Int = Color.WHITE): Int =
        runCatching { Color.parseColor(hex) }.getOrDefault(fallback)

    fun render(text: String, style: CaptionStyle): Bitmap {
        val fill = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = typeface(style)
            textSize = style.sizePx.toFloat()
            color = parseColor(style.colorHex)
            if (style.shadow) setShadowLayer(style.sizePx * 0.12f, 0f, style.sizePx * 0.06f, 0xCC000000.toInt())
        }
        val stroke = TextPaint(fill).apply {
            clearShadowLayer()
            this.style = Paint.Style.STROKE
            strokeWidth = style.sizePx * 0.12f
            strokeJoin = Paint.Join.ROUND
            color = Color.BLACK
        }
        val safeText = text.ifBlank { " " }
        val measured = safeText.lines().maxOf { fill.measureText(it) }.toInt() + 4
        val width = measured.coerceIn(1, MAX_WIDTH)
        fun layout(p: TextPaint) = StaticLayout.Builder.obtain(safeText, 0, safeText.length, p, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(true)
            .build()

        val fillLayout = layout(fill)
        val strokeLayout = layout(stroke)
        val bmp = createBitmap(width + PAD_X * 2, fillLayout.height + PAD_Y * 2)
        val canvas = Canvas(bmp)
        if (style.background) {
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB3000000.toInt() }
            val r = style.sizePx * 0.25f
            canvas.drawRoundRect(RectF(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat()), r, r, bg)
        }
        canvas.translate(PAD_X.toFloat(), PAD_Y.toFloat())
        if (style.outline) strokeLayout.draw(canvas)
        fillLayout.draw(canvas)
        return bmp
    }

    /** Transparent frame with black bars top and bottom for a 2.39:1 cinema look. */
    fun letterbox(): Bitmap {
        val w = Timeline.OUTPUT_WIDTH
        val h = Timeline.OUTPUT_HEIGHT
        val bar = ((h - w / 2.39f) / 2f)
        val bmp = createBitmap(w, h)
        val canvas = Canvas(bmp)
        val p = Paint().apply { color = Color.BLACK }
        canvas.drawRect(0f, 0f, w.toFloat(), bar, p)
        canvas.drawRect(0f, h - bar, w.toFloat(), h.toFloat(), p)
        return bmp
    }

    /** Vertical anchor in normalized device coordinates (+1 is top). */
    fun anchorY(style: CaptionStyle): Float = when (style.position) {
        app.montaj.model.CaptionPosition.TOP -> 0.78f
        app.montaj.model.CaptionPosition.MIDDLE -> 0f
        app.montaj.model.CaptionPosition.BOTTOM -> -0.78f
    }
}
