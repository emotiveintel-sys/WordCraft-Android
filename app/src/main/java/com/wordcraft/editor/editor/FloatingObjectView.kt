package com.wordcraft.editor.editor

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.MarginLayoutParams
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.wordcraft.editor.model.FloatingObjType
import com.wordcraft.editor.model.FloatingObject
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Unified MS Word-style movable, 8-handle resizable, rotatable canvas object.
 * Supports Photos (rect/circle crop), Vector Shapes (rect, rounded, circle, arrow, line, badge),
 * and Floating Text Boxes (with editable text & styling).
 */
class FloatingObjectView(
    context: Context,
    val obj: FloatingObject,
    private val onSelected: (FloatingObjectView) -> Unit,
    private val onTransformChanged: (FloatingObject) -> Unit,
    private val onDoubleTapEdit: (FloatingObjectView) -> Unit
) : FrameLayout(context) {

    private enum class DragMode {
        NONE, MOVE, ROTATE,
        RESIZE_TL, RESIZE_TR, RESIZE_BL, RESIZE_BR,
        RESIZE_L, RESIZE_R, RESIZE_T, RESIZE_B
    }

    private val imageView = ImageView(context)
    private val textView = TextView(context)

    private var dragMode = DragMode.NONE
    private var downRawX = 0f
    private var downRawY = 0f
    private var startLeft = 0
    private var startTop = 0
    private var startWidth = 0
    private var startHeight = 0
    private var lastTapMillis = 0L

    var isObjSelected: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private val selectBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#185ABD")
        style = Paint.Style.STROKE
        strokeWidth = dpToPx(2f)
    }

    private val handleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val handleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#185ABD")
        style = Paint.Style.STROKE
        strokeWidth = dpToPx(2f)
    }

    private val shapeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val shapeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val arrowPath = Path()
    private val tmpRect = RectF()

    private val handleRadiusPx = dpToPx(5f)
    private val hitRadiusPx = dpToPx(22f)
    private val rotateStemPx = dpToPx(18f)
    private val insetPadPx = dpToPx(8f).toInt()
    private val minSizePx = dpToPx(36f).toInt()

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
        rotation = obj.rotationDeg

        val contentLp = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            setMargins(insetPadPx, insetPadPx, insetPadPx, insetPadPx)
        }

        if (obj.type == FloatingObjType.PHOTO) {
            imageView.scaleType = ImageView.ScaleType.FIT_XY
            obj.imageBytes?.let { bytes ->
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bmp != null) imageView.setImageBitmap(bmp)
            }
            addView(imageView, contentLp)
        } else if (obj.type == FloatingObjType.TEXT_BOX || obj.type == FloatingObjType.SHAPE_BADGE) {
            textView.gravity = Gravity.CENTER
            textView.setPadding(dpToPx(8f).toInt(), dpToPx(4f).toInt(), dpToPx(8f).toInt(), dpToPx(4f).toInt())
            textView.textSize = if (obj.type == FloatingObjType.SHAPE_BADGE) 12f else 13f
            addView(textView, contentLp)
        }

        refreshAppearance()
    }

    fun refreshAppearance() {
        alpha = obj.opacity.coerceIn(0.15f, 1.0f)
        rotation = obj.rotationDeg

        if (obj.type == FloatingObjType.PHOTO) {
            if (obj.isCircularCrop) {
                imageView.outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setOval(0, 0, view.width, view.height)
                    }
                }
                imageView.clipToOutline = true
            } else {
                imageView.outlineProvider = ViewOutlineProvider.BACKGROUND
                imageView.clipToOutline = false
            }
            imageView.invalidateOutline()
        } else if (obj.type == FloatingObjType.TEXT_BOX || obj.type == FloatingObjType.SHAPE_BADGE) {
            textView.text = obj.text
            textView.setTextColor(obj.textColor)
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val l = insetPadPx.toFloat()
        val t = insetPadPx.toFloat()
        val r = (width - insetPadPx).toFloat()
        val b = (height - insetPadPx).toFloat()
        if (r <= l || b <= t) return

        tmpRect.set(l, t, r, b)
        shapeFillPaint.color = obj.fillColor
        shapeStrokePaint.color = obj.borderColor
        shapeStrokePaint.strokeWidth = dpToPx(obj.borderWidthDp.coerceAtLeast(0f))

        when (obj.type) {
            FloatingObjType.PHOTO -> {
                if (obj.borderWidthDp > 0f) {
                    if (obj.isCircularCrop) {
                        canvas.drawOval(tmpRect, shapeStrokePaint)
                    } else {
                        canvas.drawRect(tmpRect, shapeStrokePaint)
                    }
                }
            }
            FloatingObjType.SHAPE_RECT, FloatingObjType.TEXT_BOX -> {
                if (Color.alpha(obj.fillColor) > 0) canvas.drawRect(tmpRect, shapeFillPaint)
                if (obj.borderWidthDp > 0f) canvas.drawRect(tmpRect, shapeStrokePaint)
            }
            FloatingObjType.SHAPE_ROUND_RECT, FloatingObjType.SHAPE_BADGE -> {
                val rad = dpToPx(12f)
                if (Color.alpha(obj.fillColor) > 0) canvas.drawRoundRect(tmpRect, rad, rad, shapeFillPaint)
                if (obj.borderWidthDp > 0f) canvas.drawRoundRect(tmpRect, rad, rad, shapeStrokePaint)
            }
            FloatingObjType.SHAPE_CIRCLE -> {
                if (Color.alpha(obj.fillColor) > 0) canvas.drawOval(tmpRect, shapeFillPaint)
                if (obj.borderWidthDp > 0f) canvas.drawOval(tmpRect, shapeStrokePaint)
            }
            FloatingObjType.SHAPE_LINE -> {
                val midY = (t + b) / 2f
                shapeStrokePaint.strokeWidth = dpToPx(obj.borderWidthDp.coerceAtLeast(2.5f))
                canvas.drawLine(l, midY, r, midY, shapeStrokePaint)
            }
            FloatingObjType.SHAPE_ARROW -> {
                val midY = (t + b) / 2f
                val stroke = dpToPx(obj.borderWidthDp.coerceAtLeast(2.5f))
                shapeStrokePaint.strokeWidth = stroke
                shapeStrokePaint.strokeCap = Paint.Cap.ROUND
                val headLen = dpToPx(12f).coerceAtMost((r - l) * 0.4f)
                canvas.drawLine(l, midY, r - headLen * 0.3f, midY, shapeStrokePaint)
                arrowPath.reset()
                arrowPath.moveTo(r, midY)
                arrowPath.lineTo(r - headLen, midY - headLen * 0.65f)
                arrowPath.lineTo(r - headLen, midY + headLen * 0.65f)
                arrowPath.close()
                shapeFillPaint.color = obj.borderColor
                canvas.drawPath(arrowPath, shapeFillPaint)
            }
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!isObjSelected) return

        val left = insetPadPx.toFloat()
        val top = insetPadPx.toFloat()
        val right = (width - insetPadPx).toFloat()
        val bottom = (height - insetPadPx).toFloat()
        val midX = (left + right) / 2f
        val midY = (top + bottom) / 2f

        canvas.drawRect(left, top, right, bottom, selectBorderPaint)

        // Top rotation stem & handle
        val rotY = (top - rotateStemPx)
        canvas.drawLine(midX, top, midX, rotY, selectBorderPaint)
        canvas.drawCircle(midX, rotY, handleRadiusPx + dpToPx(0.8f), handleFillPaint)
        canvas.drawCircle(midX, rotY, handleRadiusPx + dpToPx(0.8f), handleStrokePaint)

        // 8 resize handles
        val points = listOf(
            left to top, right to top, left to bottom, right to bottom,
            midX to top, midX to bottom, left to midY, right to midY
        )
        for ((hx, hy) in points) {
            canvas.drawCircle(hx, hy, handleRadiusPx, handleFillPaint)
            canvas.drawCircle(hx, hy, handleRadiusPx, handleStrokePaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val lp = layoutParams as? MarginLayoutParams ?: return super.onTouchEvent(event)
        val parentView = parent as? View ?: return super.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parentView.requestDisallowInterceptTouchEvent(true)
                val now = System.currentTimeMillis()
                if (now - lastTapMillis < 300L && (obj.type == FloatingObjType.TEXT_BOX || obj.type == FloatingObjType.SHAPE_BADGE)) {
                    lastTapMillis = 0L
                    onDoubleTapEdit(this)
                    return true
                }
                lastTapMillis = now

                onSelected(this)
                downRawX = event.rawX
                downRawY = event.rawY
                startLeft = lp.leftMargin
                startTop = lp.topMargin
                startWidth = lp.width
                startHeight = lp.height
                dragMode = detectHitZone(event.x, event.y)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (dragMode == DragMode.ROTATE) {
                    val loc = IntArray(2)
                    getLocationOnScreen(loc)
                    val cx = loc[0] + width / 2f
                    val cy = loc[1] + height / 2f
                    val angle = Math.toDegrees(atan2((event.rawY - cy).toDouble(), (event.rawX - cx).toDouble())).toFloat() + 90f
                    obj.rotationDeg = ((angle + 360f) % 360f)
                    rotation = obj.rotationDeg
                    onTransformChanged(obj)
                    return true
                }

                val dx = (event.rawX - downRawX).toInt()
                val dy = (event.rawY - downRawY).toInt()
                val maxW = parentView.width.coerceAtLeast(minSizePx + insetPadPx * 2)
                val maxH = parentView.height.coerceAtLeast(minSizePx + insetPadPx * 2)

                when (dragMode) {
                    DragMode.MOVE -> {
                        lp.leftMargin = (startLeft + dx).coerceIn(0, (maxW - startWidth).coerceAtLeast(0))
                        lp.topMargin = (startTop + dy).coerceIn(0, (maxH - startHeight).coerceAtLeast(0))
                    }
                    DragMode.RESIZE_BR -> {
                        val aspect = startWidth.toFloat() / startHeight.coerceAtLeast(1).toFloat()
                        val rawW = (startWidth + dx).coerceIn(minSizePx, maxW - startLeft)
                        lp.width = rawW
                        lp.height = if (obj.type == FloatingObjType.PHOTO) {
                            (rawW / aspect).toInt().coerceIn(minSizePx, maxH - startTop)
                        } else {
                            (startHeight + dy).coerceIn(minSizePx, maxH - startTop)
                        }
                    }
                    DragMode.RESIZE_BL -> {
                        val rightEdge = startLeft + startWidth
                        val newW = (startWidth - dx).coerceIn(minSizePx, rightEdge)
                        lp.leftMargin = (rightEdge - newW).coerceAtLeast(0)
                        lp.width = newW
                        lp.height = (startHeight + dy).coerceIn(minSizePx, maxH - startTop)
                    }
                    DragMode.RESIZE_TR -> {
                        val bottomEdge = startTop + startHeight
                        val newH = (startHeight - dy).coerceIn(minSizePx, bottomEdge)
                        lp.topMargin = (bottomEdge - newH).coerceAtLeast(0)
                        lp.width = (startWidth + dx).coerceIn(minSizePx, maxW - startLeft)
                        lp.height = newH
                    }
                    DragMode.RESIZE_TL -> {
                        val rightEdge = startLeft + startWidth
                        val bottomEdge = startTop + startHeight
                        val newW = (startWidth - dx).coerceIn(minSizePx, rightEdge)
                        val newH = (startHeight - dy).coerceIn(minSizePx, bottomEdge)
                        lp.leftMargin = (rightEdge - newW).coerceAtLeast(0)
                        lp.topMargin = (bottomEdge - newH).coerceAtLeast(0)
                        lp.width = newW
                        lp.height = newH
                    }
                    DragMode.RESIZE_R -> {
                        lp.width = (startWidth + dx).coerceIn(minSizePx, maxW - startLeft)
                    }
                    DragMode.RESIZE_L -> {
                        val rightEdge = startLeft + startWidth
                        val newW = (startWidth - dx).coerceIn(minSizePx, rightEdge)
                        lp.leftMargin = (rightEdge - newW).coerceAtLeast(0)
                        lp.width = newW
                    }
                    DragMode.RESIZE_B -> {
                        lp.height = (startHeight + dy).coerceIn(minSizePx, maxH - startTop)
                    }
                    DragMode.RESIZE_T -> {
                        val bottomEdge = startTop + startHeight
                        val newH = (startHeight - dy).coerceIn(minSizePx, bottomEdge)
                        lp.topMargin = (bottomEdge - newH).coerceAtLeast(0)
                        lp.height = newH
                    }
                    else -> Unit
                }
                layoutParams = lp
                syncDp(lp)
                onTransformChanged(obj)
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parentView.requestDisallowInterceptTouchEvent(false)
                dragMode = DragMode.NONE
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun detectHitZone(x: Float, y: Float): DragMode {
        if (!isObjSelected) return DragMode.MOVE
        val l = insetPadPx.toFloat()
        val t = insetPadPx.toFloat()
        val r = (width - insetPadPx).toFloat()
        val b = (height - insetPadPx).toFloat()
        val midX = (l + r) / 2f
        val midY = (t + b) / 2f

        return when {
            hypot(x - midX, y - (t - rotateStemPx)) <= hitRadiusPx -> DragMode.ROTATE
            hypot(x - l, y - t) <= hitRadiusPx -> DragMode.RESIZE_TL
            hypot(x - r, y - t) <= hitRadiusPx -> DragMode.RESIZE_TR
            hypot(x - l, y - b) <= hitRadiusPx -> DragMode.RESIZE_BL
            hypot(x - r, y - b) <= hitRadiusPx -> DragMode.RESIZE_BR
            hypot(x - midX, y - t) <= hitRadiusPx -> DragMode.RESIZE_T
            hypot(x - midX, y - b) <= hitRadiusPx -> DragMode.RESIZE_B
            hypot(x - l, y - midY) <= hitRadiusPx -> DragMode.RESIZE_L
            hypot(x - r, y - midY) <= hitRadiusPx -> DragMode.RESIZE_R
            else -> DragMode.MOVE
        }
    }

    private fun syncDp(lp: MarginLayoutParams) {
        val d = resources.displayMetrics.density
        obj.xDp = (lp.leftMargin + insetPadPx) / d
        obj.yDp = (lp.topMargin + insetPadPx) / d
        obj.widthDp = ((lp.width - insetPadPx * 2).coerceAtLeast(minSizePx)) / d
        obj.heightDp = ((lp.height - insetPadPx * 2).coerceAtLeast(minSizePx)) / d
    }

    fun buildLayoutParams(): FrameLayout.LayoutParams {
        val d = resources.displayMetrics.density
        val wPx = (obj.widthDp * d).toInt() + insetPadPx * 2
        val hPx = (obj.heightDp * d).toInt() + insetPadPx * 2
        val leftPx = ((obj.xDp * d).toInt() - insetPadPx).coerceAtLeast(0)
        val topPx = ((obj.yDp * d).toInt() - insetPadPx).coerceAtLeast(0)
        return LayoutParams(wPx, hPx).apply {
            leftMargin = leftPx
            topMargin = topPx
        }
    }

    private fun dpToPx(dp: Float): Float = dp * resources.displayMetrics.density
}
