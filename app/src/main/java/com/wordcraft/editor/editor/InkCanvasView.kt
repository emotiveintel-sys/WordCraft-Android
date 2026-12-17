package com.wordcraft.editor.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import java.io.ByteArrayOutputStream
import kotlin.math.hypot

class InkCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class Tool { PEN, HIGHLIGHTER, ERASER }

    data class Stroke(
        val path: Path,
        val color: Int,
        val strokeWidthPx: Float,
        val isHighlighter: Boolean
    )

    var isDrawingEnabled: Boolean = false
    var currentTool: Tool = Tool.PEN
    var inkColor: Int = Color.parseColor("#185ABD")
    var strokeWidthMm: Float = 2f
    var onInkChanged: (() -> Unit)? = null

    private val strokes = mutableListOf<Stroke>()
    private val redoStrokes = mutableListOf<Stroke>()
    private var activeStroke: Stroke? = null
    private var importedInkBitmap: Bitmap? = null

    private val density = resources.displayMetrics.density
    private val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    fun hasInk(): Boolean = strokes.isNotEmpty() || importedInkBitmap != null

    fun setImportedInkBytes(bytes: ByteArray?) {
        importedInkBitmap = if (bytes != null && bytes.isNotEmpty()) {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } else {
            null
        }
        invalidate()
    }

    fun undoStroke(): Boolean {
        if (strokes.isEmpty()) return false
        redoStrokes.add(strokes.removeAt(strokes.lastIndex))
        invalidate()
        onInkChanged?.invoke()
        return true
    }

    fun redoStroke(): Boolean {
        if (redoStrokes.isEmpty()) return false
        strokes.add(redoStrokes.removeAt(redoStrokes.lastIndex))
        invalidate()
        onInkChanged?.invoke()
        return true
    }

    fun clearAll() {
        strokes.clear()
        redoStrokes.clear()
        importedInkBitmap = null
        invalidate()
        onInkChanged?.invoke()
    }

    fun exportToPngBytes(): ByteArray? {
        if (!hasInk() || width <= 0 || height <= 0) return null
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        draw(c)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
        return out.toByteArray()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        importedInkBitmap?.let { bmp ->
            canvas.drawBitmap(bmp, 0f, 0f, null)
        }
        for (s in strokes) renderStroke(canvas, s)
        activeStroke?.let { renderStroke(canvas, it) }
    }

    private fun renderStroke(canvas: Canvas, s: Stroke) {
        drawPaint.color = s.color
        drawPaint.alpha = if (s.isHighlighter) 95 else 255
        drawPaint.strokeWidth = s.strokeWidthPx
        drawPaint.strokeCap = if (s.isHighlighter) Paint.Cap.SQUARE else Paint.Cap.ROUND
        canvas.drawPath(s.path, drawPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isDrawingEnabled) return false

        val x = event.x
        val y = event.y

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                if (currentTool == Tool.ERASER) {
                    eraseNear(x, y)
                    return true
                }
                val path = Path().apply { moveTo(x, y) }
                val pxWidth = if (currentTool == Tool.HIGHLIGHTER) {
                    strokeWidthMm * density * 4.5f
                } else {
                    strokeWidthMm * density * 1.4f
                }
                activeStroke = Stroke(path, inkColor, pxWidth.coerceAtLeast(2f), currentTool == Tool.HIGHLIGHTER)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (currentTool == Tool.ERASER) {
                    eraseNear(x, y)
                    return true
                }
                activeStroke?.path?.lineTo(x, y)
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                activeStroke?.let {
                    strokes.add(it)
                    redoStrokes.clear()
                    onInkChanged?.invoke()
                }
                activeStroke = null
                invalidate()
                return true
            }
        }
        return true
    }

    private fun eraseNear(x: Float, y: Float) {
        val eraserRadius = 18f * density
        val pm = PathMeasure()
        val pos = FloatArray(2)
        val removed = strokes.removeAll { stroke ->
            pm.setPath(stroke.path, false)
            val len = pm.length
            var dist = 0f
            while (dist <= len) {
                pm.getPosTan(dist, pos, null)
                if (hypot(pos[0] - x, pos[1] - y) <= eraserRadius) return@removeAll true
                dist += 10f * density
            }
            false
        }
        if (removed) {
            invalidate()
            onInkChanged?.invoke()
        }
    }
}
