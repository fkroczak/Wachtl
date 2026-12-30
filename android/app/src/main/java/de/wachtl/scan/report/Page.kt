package de.wachtl.scan.report

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.PathParser

/**
 * Ein einfacher Satzspiegel für den Bericht.
 *
 * Kein Fremdpaket: Android bringt mit PdfDocument und StaticLayout alles mit, was ein
 * Bericht aus Überschriften, Absätzen und Tabellen braucht. Der Cursor [y] wandert nach
 * unten, und wer über den Rand käme, bekommt vorher eine neue Seite.
 */
internal class Page(private val document: PdfDocument) {

    companion object {
        // A4 in Punkten, wie PdfDocument sie erwartet
        const val WIDTH = 595
        const val HEIGHT = 842
        const val MARGIN = 42f
        val CONTENT_WIDTH = WIDTH - 2 * MARGIN

        val BLUE = Color.rgb(0x00, 0x60, 0xE0)
        val INK = Color.rgb(0x15, 0x17, 0x1A)
        val MUTED = Color.rgb(0x5B, 0x61, 0x68)
        val LINE = Color.rgb(0xE4, 0xE7, 0xEB)
        val OK = Color.rgb(0x0F, 0x7D, 0x57)
        val WARN = Color.rgb(0xA8, 0x69, 0x0A)
        val BAD = Color.rgb(0xB0, 0x21, 0x21)
        val WARN_BG = Color.rgb(0xFB, 0xF0, 0xDE)
        val BAD_BG = Color.rgb(0xFD, 0xEE, 0xEE)
        val OK_BG = Color.rgb(0xE4, 0xF5, 0xEE)
        val SOFT = Color.rgb(0xF1, 0xF3, 0xF5)
    }

    private var page: PdfDocument.Page? = null
    private var canvas: Canvas? = null
    private var number = 0
    var y = MARGIN
        private set

    private val title = paint(18f, INK, bold = true)
    private val heading = paint(12.5f, INK, bold = true)
    private val sub = paint(9.5f, MUTED)
    private val body = paint(9.5f, INK)
    private val small = paint(8f, MUTED)
    private val rule = Paint().apply { color = LINE; strokeWidth = 0.7f }
    private val fill = Paint().apply { isAntiAlias = true }

    private fun paint(size: Float, color: Int, bold: Boolean = false) = TextPaint().apply {
        isAntiAlias = true
        textSize = size
        this.color = color
        typeface = if (bold) android.graphics.Typeface.DEFAULT_BOLD
        else android.graphics.Typeface.DEFAULT
    }

    /** Beginnt eine neue Seite und setzt den Cursor nach oben. */
    fun start() {
        finish()
        number++
        page = document.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, number).create())
        canvas = page!!.canvas
        y = MARGIN
    }

    fun finish() {
        page?.let {
            footer(it.canvas)
            document.finishPage(it)
        }
        page = null
        canvas = null
    }

    private fun footer(target: Canvas) {
        target.drawLine(MARGIN, HEIGHT - 32f, WIDTH - MARGIN, HEIGHT - 32f, rule)
        target.drawText("Wachtl Scan · Netzaufnahme", MARGIN, HEIGHT - 20f, small)
        val label = "Seite $number"
        target.drawText(label, WIDTH - MARGIN - small.measureText(label), HEIGHT - 20f, small)
    }

    /** Sorgt dafür, dass [needed] Punkte Platz sind, sonst neue Seite. */
    fun space(needed: Float) {
        if (canvas == null) start()
        if (y + needed > HEIGHT - 48f) start()
    }

    fun gap(points: Float = 10f) {
        space(points)
        y += points
    }

    fun title(text: String) {
        space(26f)
        canvas!!.drawText(text, MARGIN, y + 18f, title)
        y += 26f
    }

    fun heading(text: String) {
        space(26f)
        y += 6f
        canvas!!.drawText(text, MARGIN, y + 12f, heading)
        y += 17f
        canvas!!.drawLine(MARGIN, y, WIDTH - MARGIN, y, rule)
        y += 8f
    }

    fun text(value: String, muted: Boolean = false, indent: Float = 0f) {
        if (value.isBlank()) return
        val paintToUse = if (muted) sub else body
        val width = (CONTENT_WIDTH - indent).toInt()
        val layout = StaticLayout.Builder
            .obtain(value, 0, value.length, paintToUse, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(2f, 1f)
            .build()
        // Ein Absatz wird nicht mitten im Satz getrennt, solange er auf eine Seite passt.
        space(minOf(layout.height.toFloat(), HEIGHT - 2 * MARGIN - 40f))
        canvas!!.save()
        canvas!!.translate(MARGIN + indent, y)
        layout.draw(canvas!!)
        canvas!!.restore()
        y += layout.height + 3f
    }

    /** Eine Zeile mit Beschriftung links und Wert rechts. */
    fun row(label: String, value: String, color: Int = INK) {
        space(15f)
        canvas!!.drawText(label, MARGIN, y + 9f, body)
        val valuePaint = paint(9.5f, color, bold = true)
        canvas!!.drawText(value, WIDTH - MARGIN - valuePaint.measureText(value), y + 9f, valuePaint)
        y += 15f
    }

    /** Ein Aufzählungspunkt. */
    fun bullet(text: String, indent: Float = 0f) {
        space(13f)
        canvas!!.drawText("·", MARGIN + indent, y + 9f, body)
        val before = y
        this.text(text, indent = indent + 10f)
        if (y == before) y += 13f
    }

    /** Farbig hinterlegter Kasten mit Titel und Text, für Befunde und Empfehlungen. */
    fun box(label: String, title: String, text: String, fg: Int, bg: Int) {
        val titlePaint = paint(10f, INK, bold = true)
        val width = (CONTENT_WIDTH - 20f).toInt()
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, sub, width)
            .setLineSpacing(2f, 1f)
            .build()
        val height = layout.height + 34f
        space(height)
        fill.color = bg
        canvas!!.drawRoundRect(RectF(MARGIN, y, WIDTH - MARGIN, y + height), 6f, 6f, fill)
        val tag = paint(8f, fg, bold = true)
        canvas!!.drawText(label.uppercase(), MARGIN + 10f, y + 13f, tag)
        canvas!!.drawText(title, MARGIN + 10f + tag.measureText(label.uppercase()) + 8f, y + 13f, titlePaint)
        canvas!!.save()
        canvas!!.translate(MARGIN + 10f, y + 20f)
        layout.draw(canvas!!)
        canvas!!.restore()
        y += height + 7f
    }

    /** Der Kopf der ersten Seite, mit dem Wachtl-Zeichen. */
    fun cover(headline: String, lines: List<String>) {
        start()
        fill.color = BLUE
        canvas!!.drawRoundRect(RectF(MARGIN, y, MARGIN + 34f, y + 34f), 9f, 9f, fill)
        mark(canvas!!, MARGIN + 6f, y + 6f, 22f)
        canvas!!.drawText("Wachtl Scan", MARGIN + 44f, y + 15f, heading)
        canvas!!.drawText("Netzaufnahme vor Ort", MARGIN + 44f, y + 28f, sub)
        y += 50f
        title(headline)
        lines.forEach { text(it, muted = true) }
        y += 6f
        canvas!!.drawLine(MARGIN, y, WIDTH - MARGIN, y, rule)
        y += 12f
    }

    /** Das Wachtl-Zeichen, dieselben Pfade wie in ui/Icons.kt, im 64er-Raster. */
    private fun mark(target: Canvas, left: Float, top: Float, size: Float) {
        val scale = size / 64f
        val white = Paint().apply { isAntiAlias = true; color = Color.WHITE }
        val paths = listOf(
            "M30 14 C46 14 58 26 60 40 C50 52 40 56 30 56 C18 56 8 47 8 35 C8 23 18 14 30 14Z " +
                "M18 29a2.8 2.8 0 1 0 5.6 0a2.8 2.8 0 1 0 -5.6 0Z",
            "M8.6 30 L2 33.5 L8.4 37Z",
            "M27 14.5 C26 8.5 22 5 16 5 C19 8 21 11 22 15.5Z",
            "M13.4 6a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0 -5.2 0Z",
        )
        target.save()
        target.translate(left, top)
        target.scale(scale, scale)
        paths.forEachIndexed { index, data ->
            val path: Path = PathParser.createPathFromPathData(data)
            path.fillType = if (index == 0) Path.FillType.EVEN_ODD else Path.FillType.WINDING
            target.drawPath(path, white)
        }
        target.restore()
    }
}
