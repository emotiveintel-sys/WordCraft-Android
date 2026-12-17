package com.wordcraft.editor.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.util.AttributeSet
import android.widget.FrameLayout

class A4PageLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    var showPageBreakGuides: Boolean = true
        set(value) { field = value; invalidate() }

    var pageHeightPx: Int = 0
        set(value) { field = value; invalidate() }

    var pageLabelPrefix: String = "A4"
        set(value) { field = value; invalidate() }

    private val density = resources.displayMetrics.density

    private val breakLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#90A4AE")
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        pathEffect = DashPathEffect(floatArrayOf(6f * density, 4f * density), 0f)
    }

    private val breakLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#607D8B")
        textSize = 9.5f * density
        textAlign = Paint.Align.RIGHT
    }

    private val gapTintPaint = Paint().apply {
        color = Color.parseColor("#22E6E9EE")
        style = Paint.Style.FILL
    }

    init {
        setWillNotDraw(false)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!showPageBreakGuides || pageHeightPx <= 0) return

        val threshold = (18f * density).toInt()
        var pageIndex = 1
        while (true) {
            val y = pageIndex * pageHeightPx
            if (y >= height - threshold) break

            val yFloat = y.toFloat()
            canvas.drawRect(0f, yFloat - 3f * density, width.toFloat(), yFloat + 3f * density, gapTintPaint)
            canvas.drawLine(0f, yFloat, width.toFloat(), yFloat, breakLinePaint)
            canvas.drawText(
                "Page ${pageIndex + 1} • $pageLabelPrefix",
                width - (10f * density),
                yFloat + (13f * density),
                breakLabelPaint
            )
            pageIndex++
        }
    }
}
