/*
 * OpenKamera - Modern Kotlin port of Open Camera
 *
 * Copyright (C) 2026 Ridhan Fadhilah
 * Licensed under the GNU General Public License v3.0 (GPLv3).
 */
package com.hightechif.openkamera.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.media.MediaRecorder
import android.preference.PreferenceManager
import com.hightechif.openkamera.MainActivity
import com.hightechif.openkamera.MainActivityLegacyGlue
import com.hightechif.openkamera.R
import com.hightechif.openkamera.preferences.PreferenceKeys
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** The bar that shows how loud the sound is while a video is recorded. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], instrumentedPackages = ["com.hightechif.openkamera.ui"]) // so that the tests control the clock
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AudioLevelMeterTest {

    private lateinit var activity: MainActivity
    private lateinit var sut: DrawPreview
    private var loudness = 0

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(MainActivity::class.java).create().get()
        activity.preview.cameraController = mockk(relaxed = true)
        val recorder = mockk<MediaRecorder>(relaxed = true)
        every { recorder.maxAmplitude } answers { loudness }
        setPreviewField("videoRecorder", recorder)
        setPreviewField("videoStartTimeSet", true)
        sut = activity.applicationInterface.drawPreview
        showMeter(true)
        putShutterButtonAt(350)
    }

    @Test
    fun `the meter is above the recording time`() {
        // Act
        val drawing = drawAfter(ms = 100, loudness = HALF)

        // Assert
        val recordingTime = drawing.texts.entries.single { it.key.contains(Regex("\\d:\\d\\d")) }
        val meter = drawing.meter!!
        assertTrue("meter $meter, time at ${recordingTime.value}", meter.bottom < recordingTime.value - TEXT_HEIGHT)
        assertTrue("meter $meter is under the shutter button", meter.bottom < 350 && meter.top > 250)
        assertTrue("meter $meter is far from the time at ${recordingTime.value}", meter.top > recordingTime.value - 60)
    }

    @Test
    fun `the meter is above the message that the screen is locked`() {
        // Arrange
        MainActivityLegacyGlue::class.java.getDeclaredField("isScreenLocked").apply { isAccessible = true }
            .set(activity, true)

        // Act
        val drawing = drawAfter(ms = 100, loudness = HALF)

        // Assert
        val message = drawing.texts.getValue(activity.getString(R.string.screen_lock_message_1))
        assertTrue("meter ${drawing.meter}, message at $message", drawing.meter!!.bottom < message - TEXT_HEIGHT)
    }

    @Test
    fun `the bar is white up to the loudness and dark after it`() {
        // Act
        val drawing = drawAfter(ms = 100, loudness = HALF)

        // Assert
        assertEquals(Color.WHITE, drawing.colorAt(0.1f))
        assertEquals(Color.WHITE, drawing.colorAt(0.45f))
        assertTrue(Color.red(drawing.colorAt(0.55f)) < Color.red(PREVIEW_COLOR))
        assertTrue(Color.red(drawing.colorAt(0.9f)) < Color.red(PREVIEW_COLOR))
    }

    @Test
    fun `a yellow line stays at the last peak when it gets quieter`() {
        // Arrange
        drawAfter(ms = 100, loudness = MAX / 10)
        val rising = drawAfter(ms = 100, loudness = MAX * 3 / 4)

        // Act
        drawAfter(ms = 100, loudness = MAX / 10)
        val later = drawAfter(ms = 100, loudness = MAX / 10)

        // Assert
        assertNull(rising.peakAt)
        assertEquals(0.75f, later.peakAt!!, 0.02f)
    }

    @Test
    fun `the bar changes at most every 50 ms, so that it does not flicker`() {
        // Arrange
        drawAfter(ms = 100, loudness = HALF)

        // Act
        val tooSoon = drawAfter(ms = 20, loudness = 0) // Android returns 0 if it's asked again too soon
        val later = drawAfter(ms = 40, loudness = MAX / 10)

        // Assert
        assertEquals(Color.WHITE, tooSoon.colorAt(0.45f))
        assertTrue(later.colorAt(0.45f) != Color.WHITE)
    }

    @Test
    fun `there is no meter when the option is off or the recording is paused`() {
        // Act
        setPreviewField("videoRecorderIsPaused", true)
        val paused = drawAfter(ms = 100, loudness = HALF)
        setPreviewField("videoRecorderIsPaused", false)
        val resumed = drawAfter(ms = 100, loudness = HALF)
        showMeter(false)
        val off = drawAfter(ms = 100, loudness = HALF)

        // Assert
        assertNull(paused.meter)
        assertTrue(resumed.meter != null)
        assertNull(off.meter)
    }

    /** The app isn't on the screen in this test, so Android can't tell where the button is. */
    private fun putShutterButtonAt(y: Int) {
        sut.javaClass.getDeclaredField("takePhotoTop").apply { isAccessible = true }.set(sut, y)
        sut.javaClass.getDeclaredField("lastTakePhotoTopTime").apply { isAccessible = true }.set(sut, Long.MAX_VALUE / 2)
    }

    private fun showMeter(show: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
            .putBoolean(PreferenceKeys.SHOW_VIDEO_MAX_AMP_PREFERENCE_KEY, show).commit()
        sut.updateSettings()
    }

    private class Drawing(
        private val screen: Bitmap, val meter: RectF?, val texts: Map<String, Float>, private val yellowLineX: Float?
    ) {
        /** Where the line for the peak is, from 0 (left) to 1 (right). */
        val peakAt = yellowLineX?.let { (it - meter!!.left) / meter.width() }

        fun colorAt(fraction: Float): Int =
            screen.getPixel((meter!!.left + fraction * meter.width()).toInt(), meter.centerY().toInt())
    }

    private fun drawAfter(ms: Long, loudness: Int): Drawing {
        this.loudness = loudness
        ShadowSystemClock.advanceBy(Duration.ofMillis(ms))
        val screen = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(PREVIEW_COLOR) }
        var meter: RectF? = null
        var yellowLineX: Float? = null
        val texts = mutableMapOf<String, Float>()
        sut.onDrawPreview(object : Canvas(screen) {
            override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) {
                super.drawRect(left, top, right, bottom, paint)
                if (paint.style == Paint.Style.STROKE) meter = RectF(left, top, right, bottom)
            }

            override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint) {
                super.drawLine(startX, startY, stopX, stopY, paint)
                if (paint.color == Color.YELLOW) yellowLineX = startX
            }

            override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                super.drawText(text, x, y, paint)
                texts[text] = y
            }
        })
        return Drawing(screen, meter, texts, yellowLineX)
    }

    private fun setPreviewField(name: String, value: Any) =
        activity.preview.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(activity.preview, value)

    private companion object {
        const val MAX = 32767
        const val HALF = MAX / 2
        const val TEXT_HEIGHT = 9
        val PREVIEW_COLOR = Color.rgb(100, 100, 100)
    }
}
