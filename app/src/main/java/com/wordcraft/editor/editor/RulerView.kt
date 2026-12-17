package com.wordcraft.editor.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

/**
 * MS Word-style horizontal centimeter ruler showing left/right active margins.
 */
class RulerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var paperWidthMm: Float = 210f
        set(value) { field = value; invalidate() }

    var marginHorizontalMm: Float = 20f
        set(value) { field = value; invalidate() }

    private val density = resources.displayMetrics.density

    private val bgPaint = Paint().apply { color = Color.parseColor("#DDE3EB") }
    private val activeBgPaint = Paint().apply { color = Color.WHITE }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#607D8B")
        strokeWidth = 1f * density
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#37474F")
        textSize = 9f * density
        textAlign = Paint.Align.CENTER
    }
    private val borderPaint = Paint().apply {
        color = Color.parseColor("#C5CDD8")
        strokeWidth = 1f * density
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawRect(0f, 0f, w, h, bgPaint)

        val marginRatio = (marginHorizontalMm / paperWidthMm).coerceIn(0f, 0.35f)
        val leftX = w * marginRatio
        val rightX = w * (1f - marginRatio)
        canvas.drawRect(leftX, 2f * density, rightX, h - 2f * density, activeBgPaint)

        val totalCm = (paperWidthMm / 10f).toInt().coerceAtLeast(1)
        val cmPx = w / (paperWidthMm / 10f)
        for (cm in 1 until totalCm) {
            val x = cm * cmPx
            val isMajor = cm % 2 == 0
            canvas.drawLine(x, h - (if (isMajor) 9f else 5f) * density, x, h - 1f * density, tickPaint)
            if (isMajor && cm in 2 until totalCm - 1) {
                canvas.drawText(cm.toString(), x, h - 10.5f * density, labelPaint)
            }
        }
        canvas.drawLine(0f, h - 0.5f * density, w, h - 0.5f * density, borderPaint)
    }
}
