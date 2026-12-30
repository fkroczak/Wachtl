package de.wachtl.scan.plan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Ein Foto eines Grundrisses ist schräg aufgenommen. Hier wird es auf ein Rechteck
 * gezogen: vier angetippte Ecken werden zu den vier Ecken des Ergebnisbildes.
 */
object Perspective {

    /** Länger als das wird keine Kante; begrenzt den Speicherbedarf. */
    private const val MAX_EDGE = 2048

    /** Lädt das gewählte Bild und verkleinert es, bis keine Kante länger als [MAX_EDGE] ist. */
    fun load(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) return null
        var sample = 1
        while (longest / sample > MAX_EDGE) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    /**
     * Zieht das Viereck [corners] (oben links, oben rechts, unten rechts, unten links,
     * in Bildpunkten) auf ein Rechteck.
     *
     * Das Seitenverhältnis kommt aus den Mittelwerten der gegenüberliegenden Kanten. Das ist
     * nicht die exakte Entzerrung einer Kamera, reicht für einen Grundriss aber aus – der
     * Maßstab wird danach ohnehin an einer bekannten Strecke gesetzt.
     */
    fun warp(source: Bitmap, corners: List<Pair<Float, Float>>): Bitmap? {
        if (corners.size != 4) return null
        val (tl, tr) = corners[0] to corners[1]
        val (br, bl) = corners[2] to corners[3]
        val width = ((dist(tl, tr) + dist(bl, br)) / 2f).roundToInt().coerceIn(64, MAX_EDGE)
        val height = ((dist(tl, bl) + dist(tr, br)) / 2f).roundToInt().coerceIn(64, MAX_EDGE)

        val src = floatArrayOf(
            tl.first, tl.second, tr.first, tr.second,
            br.first, br.second, bl.first, bl.second,
        )
        val dst = floatArrayOf(
            0f, 0f, width.toFloat(), 0f,
            width.toFloat(), height.toFloat(), 0f, height.toFloat(),
        )
        val matrix = Matrix()
        if (!matrix.setPolyToPoly(src, 0, dst, 0, 4)) return null

        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    private fun dist(a: Pair<Float, Float>, b: Pair<Float, Float>): Float =
        hypot(a.first - b.first, a.second - b.second)
}
