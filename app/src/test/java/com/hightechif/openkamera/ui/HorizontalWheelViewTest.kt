/*
 * OpenKamera - Modern Kotlin port of Open Camera
 *
 * Copyright (C) 2026 Ridhan Fadhilah
 * Licensed under the GNU General Public License v3.0 (GPLv3).
 */
package com.hightechif.openkamera.ui

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "mdpi") // 1 dp is 1 pixel
class HorizontalWheelViewTest {

    private lateinit var sut: HorizontalWheelView
    private val changes = mutableListOf<Pair<Int, Boolean>>()

    @Before
    fun setUp() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        sut = HorizontalWheelView(activity, null)
        activity.setContentView(sut)
        sut.layout(0, 0, WIDTH, 50)
        sut.setTickSpacing(TICK.toFloat())
        sut.max = 20
        sut.textValues = (0..20).map { "text$it" }
        sut.onChangeListener = HorizontalWheelView.OnChangeListener { _, progress, fromUser -> changes += progress to fromUser }
    }

    @Test
    fun `every value has its own place on the wheel, with extra room at the snap values`() {
        // Arrange
        val snapValues = listOf(5, 10, 15, 20, 25)
        val tick = 40
        val snap = 24
        val expected = mapOf(
            0 to 0,
            4 to 4 * tick,
            5 to 5 * tick + snap / 2,
            6 to 6 * tick + snap,
            10 to 10 * tick + snap + snap / 2,
            14 to 14 * tick + 2 * snap,
            16 to 16 * tick + 3 * snap,
            25 to 25 * tick + 4 * snap + snap / 2,
            26 to 26 * tick + 5 * snap
        )

        // Act and assert
        assertEquals(expected, expected.mapValues { (value, _) -> HorizontalWheelView.getXFromValue(value, tick, snap, snapValues) })
        for (value in 0..30) {
            val x = HorizontalWheelView.getXFromValue(value, tick, snap, snapValues)
            assertEquals(value, HorizontalWheelView.getValueFromX(x, tick, snap, snapValues))
        }
    }

    @Test
    fun `dragging to the left goes to higher values and reports each as chosen by the user`() {
        // Act
        drag(-3 * TICK)

        // Assert
        assertEquals(3, sut.progress)
        assertEquals(listOf(1 to true, 2 to true, 3 to true), changes)
    }

    @Test
    fun `the wheel stops at its first and last value`() {
        drag(5 * TICK)
        assertEquals(0, sut.progress)
        drag(-50 * TICK)
        assertEquals(20, sut.progress)
    }

    @Test
    fun `the wheel sticks at a snap value`() {
        // Arrange
        sut.snapValues = listOf(3)

        // Act and assert: the 8 pixels of the snap area don't count
        drag(-3 * TICK)
        assertEquals(3, sut.progress)
        drag(-TICK / 2 - 4)
        assertEquals(3, sut.progress)
        drag(-TICK / 2 - 4)
        assertEquals(4, sut.progress)
    }

    @Test
    fun `setting the progress moves the wheel and is not reported as chosen by the user`() {
        // Act
        sut.progress = 7
        sut.progress = 7

        // Assert
        assertEquals(7, sut.progress)
        assertEquals(listOf(7 to false), changes)
        assertEquals("text7", textAtIndicator())
    }

    @Test
    fun `setting a progress outside the range picks the nearest end`() {
        sut.progress = 99
        assertEquals(20, sut.progress)
        sut.progress = -99
        assertEquals(0, sut.progress)
    }

    @Test
    fun `tapping a value scrolls to it`() {
        // Act
        touch(MotionEvent.ACTION_DOWN, WIDTH / 2 + 2 * TICK)
        touch(MotionEvent.ACTION_UP, WIDTH / 2 + 2 * TICK)
        spin()

        // Assert
        assertEquals(2, sut.progress)
    }

    @Test
    fun `setting the progress stops a wheel that is still scrolling`() {
        // Arrange
        touch(MotionEvent.ACTION_DOWN, WIDTH / 2 + 2 * TICK)
        touch(MotionEvent.ACTION_UP, WIDTH / 2 + 2 * TICK)

        // Act
        sut.progress = 12
        spin()

        // Assert
        assertEquals(12, sut.progress)
    }

    @Test
    fun `only the big ticks have a text`() {
        // Arrange
        sut.bigTickValues = listOf(0, 2, 20)

        // Act and assert
        assertEquals(listOf("text0", "text2", "text20"), drawnTexts().keys.toList())
    }

    private fun textAtIndicator(): String {
        sut.bigTickValues = (0..20).toList()
        return drawnTexts().entries.single { it.value == (sut.scrollX + WIDTH / 2).toFloat() }.key
    }

    private fun drawnTexts(): Map<String, Float> {
        val texts = linkedMapOf<String, Float>()
        sut.draw(object : Canvas() {
            override fun drawText(text: String, x: Float, y: Float, paint: Paint) { texts[text] = x }
            override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint) {}
        })
        return texts
    }

    /** Moves the finger in steps, and holds it still at the end so that the wheel doesn't spin on. */
    private fun drag(distance: Int) {
        val direction = if (distance > 0) 1 else -1
        val start = 1000
        touch(MotionEvent.ACTION_DOWN, start)
        // the first movement only tells a drag from a tap, and all of it counts
        for (x in TICK..(distance * direction) step TICK) touch(MotionEvent.ACTION_MOVE, start + x * direction)
        touch(MotionEvent.ACTION_MOVE, start + distance)
        SystemClock.sleep(500)
        touch(MotionEvent.ACTION_MOVE, start + distance)
        touch(MotionEvent.ACTION_UP, start + distance)
        SystemClock.sleep(500)
    }

    private var downTime = 0L

    private fun touch(action: Int, x: Int) {
        SystemClock.sleep(10)
        if (action == MotionEvent.ACTION_DOWN) downTime = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x.toFloat(), 10f, 0)
        assertTrue(sut.dispatchTouchEvent(event))
        event.recycle()
    }

    /** Lets a scrolling wheel come to rest. */
    private fun spin() = repeat(20) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        sut.computeScroll()
    }

    private companion object {
        const val WIDTH = 400
        const val TICK = 40
    }
}
