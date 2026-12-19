package com.yohanan.fastpairwidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/**
 * Draws the small widget scan control in its current state.
 * Rendering to a bitmap keeps the widget compatible with RemoteViews.
 */
object ScanIconRenderer {
    fun render(state: String, accentColor: Int, phase: Int = 0): Bitmap {
        val size = 96
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val color = when (state) {
            "scanning" -> android.graphics.Color.rgb(33, 150, 243)
            "success" -> android.graphics.Color.rgb(0, 200, 83)
            "no_data", "error" -> android.graphics.Color.rgb(255, 152, 0)
            else -> accentColor
        }
        val pulse = if (state == "scanning") {
            floatArrayOf(0.62f, 0.78f, 0.94f, 1f)[Math.floorMod(phase, 4)]
        } else 1f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5.5f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.color = color
            alpha = (255 * pulse).toInt()
            if (state == "scanning") setShadowLayer(12f, 0f, 0f, color)
        }

        if (state == "success") {
            canvas.drawCircle(48f, 48f, 34f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 7f
            val check = Path().apply {
                moveTo(29f, 49f)
                lineTo(42f, 62f)
                lineTo(68f, 34f)
            }
            canvas.drawPath(check, paint)
        } else if (state == "error" || state == "no_data") {
            canvas.drawCircle(48f, 48f, 34f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 7f
            canvas.drawLine(48f, 29f, 48f, 53f, paint)
            paint.style = Paint.Style.FILL
            canvas.drawCircle(48f, 66f, 4f, paint)
        } else {
            // Radar: concentric rings, a center point, and a sweeping beam.
            canvas.drawCircle(48f, 48f, 13f, paint)
            canvas.drawCircle(48f, 48f, 27f, paint)
            canvas.drawCircle(48f, 48f, 41f, paint)
            val angle = if (state == "scanning") -55f + (phase % 4) * 18f else -45f
            val radians = Math.toRadians(angle.toDouble())
            val endX = 48f + (40f * kotlin.math.cos(radians)).toFloat()
            val endY = 48f + (40f * kotlin.math.sin(radians)).toFloat()
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 7f
            canvas.drawLine(48f, 48f, endX, endY, paint)
            paint.style = Paint.Style.FILL
            canvas.drawCircle(48f, 48f, 5f, paint)
        }
        paint.clearShadowLayer()
        return bitmap
    }
}
