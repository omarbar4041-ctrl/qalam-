package com.qalam.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/** The picture of a table: rounded corners, thin lines and one of five fills. */
object TableArt {
    val fills = listOf(0xFFFFFFFF, 0xFFF6E7C1, 0xFFD3DDF3, 0xFFE3CFF0, 0xFFE2EFD4).map { it.toInt() }

    fun draw(columns: Int, rows: Int, width: Float, height: Float, style: Int): Bitmap {
        // twice the page's own size for sharp lines, but never a huge picture
        val k = minOf(2f, 2000f / maxOf(width, height))
        val w = (width * k).toInt().coerceAtLeast(1)
        val h = (height * k).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val line = 1.5f * k
        val round = 12f * k
        val whole = RectF(line, line, w - line, h - line)
        paint.color = fills.getOrElse(style) { fills[0] }
        canvas.drawRoundRect(whole, round, round, paint)
        paint.color = 0xFF9A9A8E.toInt()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = line
        canvas.drawRoundRect(whole, round, round, paint)
        for (i in 1 until columns) { val x = w * i / columns.toFloat(); canvas.drawLine(x, line, x, h - line, paint) }
        for (i in 1 until rows) { val y = h * i / rows.toFloat(); canvas.drawLine(line, y, w - line, y, paint) }
        return bitmap
    }
}
