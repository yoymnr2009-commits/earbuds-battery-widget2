package com.yohanan.fastpairwidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

object RingRenderer {

    enum class Kind { RIGHT_BUD, CASE, LEFT_BUD }

    fun drawRing(
        percent: Int,
        charging: Boolean,
        kind: Kind,
        sizePx: Int = 220,
        thicknessLevel: Int = 1,
        styleIndex: Int = 0,
        gradientStart: Int = 80,
        gradientEnd: Int = 10,
        accentColor: Int = Color.parseColor("#2196F3"),
        dynamicColors: Boolean = true
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val cx = sizePx / 2f
        val cy = sizePx * 0.54f
        val radius = sizePx * 0.36f
        val stroke = sizePx * when (styleIndex) {
            2 -> 0.105f
            else -> when (thicknessLevel.coerceIn(0, 2)) {
                0 -> 0.040f
                2 -> 0.090f
                else -> 0.066f
            }
        }
        val rect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        val clamped = percent.coerceIn(0, 100)
        val ringColor = if (dynamicColors) batteryColor(percent, gradientStart, gradientEnd) else accentColor

        // Track behind the battery arc.
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            color = (accentColor and 0x00FFFFFF) or 0x33000000
        }
        canvas.drawOval(rect, trackPaint)

        // Samsung-like quarter arcs by default; minimal and glow modes use one arc.
        if (percent >= 0 && styleIndex == 1) {
            val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                strokeCap = Paint.Cap.ROUND
                color = ringColor
            }
            canvas.drawArc(rect, -90f, clamped * 3.6f, false, arcPaint)
        } else if (percent >= 0) {
            for (index in 0..3) {
                val segmentPercent = (clamped - index * 25).coerceIn(0, 25)
                if (segmentPercent <= 0) continue
                val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = stroke
                    strokeCap = Paint.Cap.ROUND
                    color = ringColor
                }
                if (styleIndex == 3) arcPaint.setShadowLayer(sizePx * 0.055f, 0f, 0f, ringColor)
                val segmentSweep = (segmentPercent / 25f) * 84f
                val segmentStart = -90f + index * 90f + 3f
                canvas.drawArc(rect, segmentStart, segmentSweep, false, arcPaint)
            }
        }

        drawCenterIcon(canvas, kind, cx, cy, sizePx, accentColor)

        val badgeY = cy - radius
        val badgeR = sizePx * 0.11f
        val badgeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = ringColor
        }
        val badgeBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = sizePx * 0.02f
            color = Color.parseColor("#202225")
        }
        canvas.drawCircle(cx, badgeY, badgeR, badgeBg)
        canvas.drawCircle(cx, badgeY, badgeR, badgeBorder)

        val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#111315")
        }
        if (charging) {
            val bolt = Path().apply {
                moveTo(cx + badgeR * 0.15f, badgeY - badgeR * 0.55f)
                lineTo(cx - badgeR * 0.42f, badgeY + badgeR * 0.08f)
                lineTo(cx - badgeR * 0.04f, badgeY + badgeR * 0.08f)
                lineTo(cx - badgeR * 0.18f, badgeY + badgeR * 0.58f)
                lineTo(cx + badgeR * 0.42f, badgeY - badgeR * 0.06f)
                lineTo(cx + badgeR * 0.04f, badgeY - badgeR * 0.06f)
                close()
            }
            canvas.drawPath(bolt, iconPaint)
        } else {
            val bw = badgeR * 0.55f
            val bh = badgeR * 0.75f
            canvas.drawRoundRect(
                RectF(cx - bw / 2f, badgeY - bh / 2f + badgeR * 0.08f, cx + bw / 2f, badgeY + bh / 2f + badgeR * 0.08f),
                3f, 3f, iconPaint
            )
            canvas.drawRect(
                RectF(cx - bw * 0.28f, badgeY - bh / 2f - badgeR * 0.12f, cx + bw * 0.28f, badgeY - bh / 2f + badgeR * 0.08f),
                iconPaint
            )
        }

        return bitmap
    }

    private fun batteryColor(percent: Int, start: Int, end: Int): Int {
        if (percent < 0) return Color.parseColor("#80868B")
        val high = start.coerceIn(1, 99)
        val low = end.coerceIn(0, high - 1)
        val value = percent.coerceIn(0, 100)
        if (value >= high) return Color.parseColor("#00E676")
        if (value <= low) return Color.parseColor("#F44336")
        val colors = intArrayOf(
            Color.parseColor("#00E676"),
            Color.parseColor("#76FF03"),
            Color.parseColor("#F4FF81"),
            Color.parseColor("#FFEB3B"),
            Color.parseColor("#FFCC80"),
            Color.parseColor("#FF9800"),
            Color.parseColor("#FF8A80"),
            Color.parseColor("#F44336")
        )
        val progress = (high - value).toFloat() / (high - low).toFloat() * (colors.size - 1)
        val index = progress.toInt().coerceIn(0, colors.lastIndex - 1)
        return blend(colors[index], colors[index + 1], progress - index)
    }

    private fun blend(from: Int, to: Int, fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        val a = (Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * f).toInt()
        val r = (Color.red(from) + (Color.red(to) - Color.red(from)) * f).toInt()
        val g = (Color.green(from) + (Color.green(to) - Color.green(from)) * f).toInt()
        val b = (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * f).toInt()
        return Color.argb(a, r, g, b)
    }

    private fun drawCenterIcon(canvas: Canvas, kind: Kind, cx: Float, cy: Float, sizePx: Int, accentColor: Int) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#202124")
        }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = sizePx * 0.012f
            color = accentColor
        }
        when (kind) {
            Kind.CASE -> {
                val r = RectF(cx - sizePx * 0.13f, cy - sizePx * 0.1f, cx + sizePx * 0.13f, cy + sizePx * 0.1f)
                canvas.drawRoundRect(r, 12f, 12f, fill)
                canvas.drawRoundRect(r, 12f, 12f, stroke)
                canvas.drawLine(r.left, r.top + r.height() * 0.3f, r.right, r.top + r.height() * 0.3f, stroke)
            }
            Kind.RIGHT_BUD, Kind.LEFT_BUD -> {
                val head = RectF(cx - sizePx * 0.06f, cy - sizePx * 0.13f, cx + sizePx * 0.06f, cy + sizePx * 0.02f)
                val stemOffset = if (kind == Kind.RIGHT_BUD) sizePx * 0.01f else -sizePx * 0.01f
                val stem = RectF(cx - sizePx * 0.03f + stemOffset, cy - sizePx * 0.02f, cx + sizePx * 0.03f + stemOffset, cy + sizePx * 0.15f)
                canvas.drawRoundRect(head, 16f, 16f, fill)
                canvas.drawRoundRect(head, 16f, 16f, stroke)
                canvas.drawRoundRect(stem, 10f, 10f, fill)
                canvas.drawRoundRect(stem, 10f, 10f, stroke)
            }
        }
    }
}
