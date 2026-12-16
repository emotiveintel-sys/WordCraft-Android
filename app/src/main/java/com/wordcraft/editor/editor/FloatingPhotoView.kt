package com.wordcraft.editor.editor

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.MarginLayoutParams
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import com.wordcraft.editor.model.DocumentPhoto
import kotlin.math.hypot

/**
 * MS Word-style movable and resizable picture container.
 * Supports smooth drag-to-move anywhere on the document page and
 * 8-handle resizing (4 proportional corner handles + 4 edge stretch handles).
 */
class FloatingPhotoView(
    context: Context,
    val photo: DocumentPhoto,
    private val onSelected: (FloatingPhotoView) -> Unit,
    private val onTransformChanged: (DocumentPhoto) -> Unit
) : FrameLayout(context) {

    private enum class DragMode {
        NONE, MOVE,
        RESIZE_TL, RESIZE_TR, RESIZE_BL, RESIZE_BR,
        RESIZE_L, RESIZE_R, RESIZE_T, RESIZE_B
    }

    private val imageView = ImageView(context)
    private var dragMode = DragMode.NONE
    private var downRawX = 0f
    private var downRawY = 0f
    private var startLeft = 0
    private var startTop = 0
    private var startWidth = 0
    private var startHeight = 0

    var isPhotoSelected: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    private val handleRadiusPx = dpToPx(5.5f)
    private val hitRadiusPx = dpToPx(24f)
    private val minSizePx = dpToPx(44f).toInt()
    private val insetPadPx = dpToPx(6f).toInt()

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false

        imageView.scaleType = ImageView.ScaleType.FIT_XY
        val bmp = BitmapFactory.decodeByteArray(photo.imageBytes, 0, photo.imageBytes.size)
        if (bmp != null) {
            imageView.setImageBitmap(bmp)
        }

        val imgLp = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            setMargins(insetPadPx, insetPadPx, insetPadPx, insetPadPx)
        }
        addView(imageView, imgLp)
        applyShapeClip()
    }

    fun applyShapeClip() {
        if (photo.isCircular) {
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
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!isPhotoSelected) return

        val left = insetPadPx.toFloat()
        val top = insetPadPx.toFloat()
        val right = (width - insetPadPx).toFloat()
        val bottom = (height - insetPadPx).toFloat()
        val midX = (left + right) / 2f
        val midY = (top + bottom) / 2f

        // MS Word Blue Selection Bounding Box
        canvas.drawRect(left, top, right, bottom, borderPaint)

        // 8 Resize Handles (4 corners + 4 edges)
        val points = listOf(
            left to top,
            right to top,
            left to bottom,
            right to bottom,
            midX to top,
            midX to bottom,
            left to midY,
            right to midY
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
                val dx = (event.rawX - downRawX).toInt()
                val dy = (event.rawY - downRawY).toInt()
                val maxParentW = parentView.width.coerceAtLeast(minSizePx + insetPadPx * 2)
                val maxParentH = parentView.height.coerceAtLeast(minSizePx + insetPadPx * 2)

                when (dragMode) {
                    DragMode.MOVE -> {
                        val newLeft = (startLeft + dx).coerceIn(0, (maxParentW - startWidth).coerceAtLeast(0))
                        val newTop = (startTop + dy).coerceIn(0, (maxParentH - startHeight).coerceAtLeast(0))
                        lp.leftMargin = newLeft
                        lp.topMargin = newTop
                        layoutParams = lp
                        syncPhotoDp(lp)
                        onTransformChanged(photo)
                    }

                    DragMode.RESIZE_BR -> {
                        val aspect = startWidth.toFloat() / startHeight.coerceAtLeast(1).toFloat()
                        val rawW = (startWidth + dx).coerceIn(minSizePx, maxParentW - startLeft)
                        val rawH = (rawW / aspect).toInt().coerceIn(minSizePx, maxParentH - startTop)
                        lp.width = rawW
                        lp.height = rawH
                        layoutParams = lp
                        syncPhotoDp(lp)
                        onTransformChanged(photo)
                    }

                    DragMode.RESIZE_BL -> {
                        val aspect = startWidth.toFloat() / startHeight.coerceAtLeast(1).toFloat()
                        val rightEdge = startLeft + startWidth
                        val rawW = (startWidth - dx).coerceIn(minSizePx, rightEdge)
                        val rawH = (rawW / aspect).toInt().coerceIn(minSizePx, maxParentH - startTop)
                        lp.leftMargin = (rightEdge - rawW).coerceAtLeast(0)
                        lp.width = rawW
                        lp.height = rawH
                        layoutParams = lp
                        syncPhotoDp(lp)
                        onTransformChanged(photo)
                    }

                    DragMode.RESIZE_TR -> {
                        val aspect = startWidth.toFloat() / startHeight.coerceAtLeast(1).toFloat()
                        val bottomEdge = startTop + startHeight
                        val rawW = (startWidth + dx).coerceIn(minSizePx, maxParentW - startLeft)
                        val rawH = (rawW / aspect).toInt().coerceIn(minSizePx, bottomEdge)
                        lp.topMargin = (bottomEdge - rawH).coerceAtLeast(0)
                        lp.width = rawW
                        lp.height = rawH
                        layoutParams = lp
                        syncPhotoDp(lp)
                        onTransformChanged(photo)
                    }

                    DragMode.RESIZE_TL -> {
                        val aspect = startWidth.toFloat() / startHeight.coerceAtLeast(1).toFloat()
                        val rightEdge = startLeft + startWidth
                        val bottomEdge = startTop + startHeight
                        val rawW = (startWidth - dx).coerceIn(minSizePx, rightEdge)
                        val rawH = (rawW / aspect).toInt().coerceIn(minSizePx, bottomEdge)
                        lp.leftMargin = (rightEdge - rawW).coerceAtLeast(0)
                        lp.topMargin = (bottomEdge - rawH).coerceAtLeast(0)
                        lp.width = rawW
                        lp.height = rawH
                        layoutParams = lp
                        syncPhotoDp(lp)
                        onTransformChanged(photo)
                    }

                    DragMode.RESIZE_R -> {
                        lp.width = (startWidth + dx).coerceIn(minSizePx, maxParentW - startLeft)
                        layoutParams = lp
                        syncPhotoDp(lp)
                        onTransformChanged(photo)
                    }

                    DragMode.RESIZE_L -> {
                        val rightEdge = startLeft + startWidth
                        val newW = (startWidth - dx).coerceIn(minSizePx, rightEdge)
                        lp.leftMargin = (rightEdge - newW).coerceAtLeast(0)
                        lp.width = newW
                        layoutParams = lp
                        syncPhotoDp(lp)
                        onTransformChanged(photo)
                    }

                    DragMode.RESIZE_B -> {
                        lp.height = (startHeight + dy).coerceIn(minSizePx, maxParentH - startTop)
                        layoutParams = lp
                        syncPhotoDp(lp)
                        onTransformChanged(photo)
                    }

                    DragMode.RESIZE_T -> {
                        val bottomEdge = startTop + startHeight
                        val newH = (startHeight - dy).coerceIn(minSizePx, bottomEdge)
                        lp.topMargin = (bottomEdge - newH).coerceAtLeast(0)
                        lp.height = newH
                        layoutParams = lp
                        syncPhotoDp(lp)
                        onTransformChanged(photo)
                    }

                    DragMode.NONE -> Unit
                }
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
        if (!isPhotoSelected) return DragMode.MOVE

        val left = insetPadPx.toFloat()
        val top = insetPadPx.toFloat()
        val right = (width - insetPadPx).toFloat()
        val bottom = (height - insetPadPx).toFloat()
        val midX = (left + right) / 2f
        val midY = (top + bottom) / 2f

        return when {
            hypot(x - left, y - top) <= hitRadiusPx -> DragMode.RESIZE_TL
            hypot(x - right, y - top) <= hitRadiusPx -> DragMode.RESIZE_TR
            hypot(x - left, y - bottom) <= hitRadiusPx -> DragMode.RESIZE_BL
            hypot(x - right, y - bottom) <= hitRadiusPx -> DragMode.RESIZE_BR
            hypot(x - midX, y - top) <= hitRadiusPx -> DragMode.RESIZE_T
            hypot(x - midX, y - bottom) <= hitRadiusPx -> DragMode.RESIZE_B
            hypot(x - left, y - midY) <= hitRadiusPx -> DragMode.RESIZE_L
            hypot(x - right, y - midY) <= hitRadiusPx -> DragMode.RESIZE_R
            else -> DragMode.MOVE
        }
    }

    private fun syncPhotoDp(lp: MarginLayoutParams) {
        val density = resources.displayMetrics.density
        photo.xDp = (lp.leftMargin + insetPadPx) / density
        photo.yDp = (lp.topMargin + insetPadPx) / density
        photo.widthDp = ((lp.width - insetPadPx * 2).coerceAtLeast(minSizePx)) / density
        photo.heightDp = ((lp.height - insetPadPx * 2).coerceAtLeast(minSizePx)) / density
    }

    fun buildLayoutParams(): FrameLayout.LayoutParams {
        val density = resources.displayMetrics.density
        val wPx = (photo.widthDp * density).toInt() + insetPadPx * 2
        val hPx = (photo.heightDp * density).toInt() + insetPadPx * 2
        val leftPx = ((photo.xDp * density).toInt() - insetPadPx).coerceAtLeast(0)
        val topPx = ((photo.yDp * density).toInt() - insetPadPx).coerceAtLeast(0)
        return LayoutParams(wPx, hPx).apply {
            leftMargin = leftPx
            topMargin = topPx
        }
    }

    private fun dpToPx(dp: Float): Float = dp * resources.displayMetrics.density
}
