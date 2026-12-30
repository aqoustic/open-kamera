/*
 * OpenKamera - Modern Kotlin port of Open Camera
 *
 * Original Java implementation: Copyright (C) 2013–2026 Mark Harman
 * Kotlin conversion & development: Copyright (C) 2026 Ridhan Fadhilah
 * Licensed under the GNU General Public License v3.0 (GPLv3).
 */
package com.hightechif.openkamera.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.util.TypedValue
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.widget.OverScroller
import kotlin.math.abs
import kotlin.math.roundToInt

/** A row of ticks that the user scrolls sideways to choose a value from 0 to [max]. The chosen value is
 * the one under the indicator in the centre.
 */
class HorizontalWheelView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    fun interface OnChangeListener {
        fun onProgressChanged(wheel: HorizontalWheelView, progress: Int, fromUser: Boolean)
    }

    var onChangeListener: OnChangeListener? = null

    var max: Int = 0
        set(value) {
            field = value
            invalidate()
        }

    /** The chosen value. Setting it also moves the wheel, and stops it if it was still spinning. */
    var progress: Int
        get() = currentValue
        set(value) {
            scroller.forceFinished(true)
            scrollTo(getXFromValue(value, tickSpacing, snapSpacing, snapValues), fromUser = false)
            invalidate()
        }

    private var currentValue = 0 // always the value at the current scroll position, see scrollTo()

    /** The text of every value from 0 to [max], only shown for those in [bigTickValues]. */
    var textValues: List<String> = emptyList()

    /** The values that have a larger tick and a text. */
    var bigTickValues: List<Int> = emptyList()

    /** The values where the wheel sticks a little, in ascending order. Set this before [progress]. */
    var snapValues: List<Int> = emptyList()

    /** Draws only one small tick per this many values. */
    var smallTickFreq: Int = 1

    private var tickSpacing = dpToPx(8f)
    private val snapSpacing = dpToPx(8f)
    private val indicatorHalfHeight = dpToPx(15f)
    private val bigTickHalfHeight = dpToPx(12f)
    private val smallTickHalfHeight = dpToPx(8f)
    private val minFlingVelocity = dpToPx(210f)

    private val bigTickPaint = linePaint(Color.WHITE, 6f)
    private val smallTickPaint = linePaint(Color.rgb(220, 220, 220), 3f)
    private val indicatorPaint = linePaint(Color.rgb(255, 235, 59), 8f)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10f, resources.displayMetrics)
        textAlign = Paint.Align.CENTER
    }
    private val textTop = textPaint.fontMetrics.top

    private val scroller = OverScroller(context)
    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val centreX = withoutSnapSpacing(scrollX + width / 2)
            val tappedX = withoutSnapSpacing(scrollX + e.x.toInt())
            scroller.startScroll(scrollX, 0, tappedX - centreX, 0, TAP_SCROLL_MS)
            invalidate()
            return true
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            scrollBy(distanceX.toInt(), 0)
            invalidate()
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (abs(velocityX) <= minFlingVelocity) {
                // avoid being too sensitive, otherwise the wheel can still move after the user lets go
                return false
            }
            scroller.fling(scrollX, 0, (-velocityX / 3).toInt(), 0, 0, maxScroll(), 0, 0)
            invalidate()
            return true
        }

        private fun withoutSnapSpacing(x: Int) = x + getShift(x, tickSpacing, snapSpacing, snapValues)
    })

    /** Sets the distance between two values. Set this before [progress]. */
    fun setTickSpacing(dp: Float) {
        tickSpacing = dpToPx(dp)
    }

    private fun dpToPx(dp: Float) = maxOf(1, (dp * resources.displayMetrics.density + 0.5f).toInt())

    private fun linePaint(lineColor: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = lineColor
        strokeWidth = width
    }

    private fun maxScroll() = max * tickSpacing + snapValues.size * snapSpacing

    override fun scrollTo(x: Int, y: Int) = scrollTo(x, fromUser = true)

    private fun scrollTo(x: Int, fromUser: Boolean) {
        val newX = x.coerceIn(0, maxScroll())
        super.scrollTo(newX, 0)
        val value = getValueFromX(newX, tickSpacing, snapSpacing, snapValues)
        if (value != currentValue) {
            currentValue = value
            onChangeListener?.onProgressChanged(this, value, fromUser)
        }
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.currX, 0)
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val centreY = indicatorHalfHeight.toFloat()
        val firstX = width / 2 + getShift(scrollX, tickSpacing, snapSpacing, snapValues)
        val smallTickOffset = bigTickValues.firstOrNull() ?: 0

        for (value in 0..max) {
            val x = (firstX + value * tickSpacing).toFloat()
            val alpha = alphaAt(x - scrollX)
            if (value in bigTickValues) {
                bigTickPaint.alpha = alpha
                textPaint.alpha = alpha
                canvas.drawLine(x, centreY - bigTickHalfHeight, x, centreY + bigTickHalfHeight, bigTickPaint)
                canvas.drawText(textValues[value], x, centreY + bigTickHalfHeight - textTop, textPaint)
            } else if ((value - smallTickOffset) % smallTickFreq == 0) {
                smallTickPaint.alpha = alpha
                canvas.drawLine(x, centreY - smallTickHalfHeight, x, centreY + smallTickHalfHeight, smallTickPaint)
            }
        }

        val indicatorX = (scrollX + width / 2).toFloat()
        canvas.drawLine(indicatorX, 0f, indicatorX, centreY + indicatorHalfHeight, indicatorPaint)
    }

    /** The ticks fade out towards both ends of the view. */
    private fun alphaAt(viewX: Float): Int {
        val fadeWidth = width / 5
        val distanceToEdge = minOf(viewX, width - viewX)
        return if (distanceToEdge >= fadeWidth) 255 else maxOf(0, (255 * distanceToEdge / fadeWidth).toInt())
    }

    // there is nothing to click: a tap only scrolls the wheel
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            scroller.forceFinished(true)
        }
        gestureDetector.onTouchEvent(event)
        return true
    }

    companion object {
        private const val TAP_SCROLL_MS = 150

        /** How far the ticks are moved along with the wheel at scroll position [x], which makes the wheel stick at
         * the snap values.
         */
        private fun getShift(x: Int, tickSpacing: Int, snapSpacing: Int, snapValues: List<Int>): Int {
            var shift = 0
            for (snapValue in snapValues) {
                val pastSnapValue = x - shift - snapValue * tickSpacing
                if (pastSnapValue <= 0) break
                if (pastSnapValue <= snapSpacing) return shift + pastSnapValue
                shift += snapSpacing
            }
            return shift
        }

        fun getXFromValue(value: Int, tickSpacing: Int, snapSpacing: Int, snapValues: List<Int>): Int {
            val passedSnaps = snapValues.count { it < value }
            val halfSnap = if (value in snapValues) snapSpacing / 2 else 0
            return value * tickSpacing + passedSnaps * snapSpacing + halfSnap
        }

        fun getValueFromX(x: Int, tickSpacing: Int, snapSpacing: Int, snapValues: List<Int>): Int =
            ((x - getShift(x, tickSpacing, snapSpacing, snapValues)).toFloat() / tickSpacing).roundToInt()
    }
}
