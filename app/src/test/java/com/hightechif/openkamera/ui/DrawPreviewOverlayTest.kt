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
import android.hardware.Sensor
import android.hardware.SensorEventListener
import android.os.Looper
import android.preference.PreferenceManager
import android.view.Surface
import com.hightechif.openkamera.MainActivity
import com.hightechif.openkamera.domain.model.GridType
import com.hightechif.openkamera.preferences.PreferenceKeys
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSensorManager
import org.robolectric.shadows.ShadowSystemProperties
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** What is drawn on top of the preview: the auto-level frame, the grid, and the border when taking a photo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DrawPreviewOverlayTest {

    private lateinit var activity: MainActivity
    private lateinit var sut: DrawPreview

    @Before
    fun setUp() {
        ShadowSystemProperties.override("dalvik.vm.heapsize", "512m") // auto-level needs enough memory
        activity = Robolectric.buildActivity(MainActivity::class.java).create().get()
        activity.preview.cameraController = mockk(relaxed = true)
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
            .putBoolean(PreferenceKeys.AUTO_STABILISE_PREFERENCE_KEY, true)
            .putBoolean(PreferenceKeys.SHOW_BATTERY_PREFERENCE_KEY, false)
            .commit()
        sut = activity.applicationInterface.drawPreview
        sut.updateHudOverlayState(HudOverlayState(gridType = GridType.fromKey("preference_grid_3x3")))
    }

    @Test
    fun `the auto-level frame fills the preview when the phone is level in landscape`() {
        // Arrange
        holdPhone(rollDegrees = 270.0, deviceOrientation = 270)

        // Act
        val frame = draw(LANDSCAPE).frames.single()

        // Assert
        assertEquals(0f, frame.tilt, 0.5f)
        assertEquals(400f, frame.width, 2f)
        assertEquals(300f, frame.height, 2f)
    }

    @Test
    fun `the auto-level frame turns with the phone in landscape and stays wider than high`() {
        // Arrange
        holdPhone(rollDegrees = 280.0, deviceOrientation = 270)

        // Act
        val frame = draw(LANDSCAPE).frames.single()

        // Assert
        assertEquals(10f, abs(frame.tilt), 0.5f)
        assertTrue("$frame", frame.width > frame.height)
    }

    @Test
    fun `the auto-level frame turns with the phone in portrait and stays higher than wide`() {
        // Arrange
        holdPhone(rollDegrees = 10.0, deviceOrientation = 0)

        // Act
        val frame = draw(PORTRAIT).frames.single()

        // Assert
        assertEquals(10f, abs(frame.tilt), 0.5f)
        assertTrue("$frame", frame.height > frame.width)
    }

    @Test
    fun `the grid fills the auto-level frame in landscape and in portrait`() {
        // Arrange
        holdPhone(rollDegrees = 270.0, deviceOrientation = 270)
        shadowOf(activity.windowManager.defaultDisplay).setRotation(Surface.ROTATION_90)

        // Act
        val landscape = draw(LANDSCAPE).gridBounds
        setUp()
        shadowOf(activity.windowManager.defaultDisplay).setRotation(Surface.ROTATION_0)
        holdPhone(rollDegrees = 0.0, deviceOrientation = 0)
        val portrait = draw(PORTRAIT).gridBounds

        // Assert
        assertBounds(400f, 300f, landscape)
        assertBounds(300f, 400f, portrait)
    }

    @Test
    fun `the border when taking a photo turns with the auto-level frame`() {
        // Arrange
        holdPhone(rollDegrees = 10.0, deviceOrientation = 0)
        takePhoto()

        // Act
        val frame = draw(PORTRAIT).frames.single()

        // Assert
        assertEquals(10f, abs(frame.tilt), 0.5f)
        assertEquals(Color.WHITE, frame.color)
        assertTrue("$frame", frame.strokeWidth >= 5f)
    }

    @Test
    fun `the border when taking a photo surrounds the whole preview without auto-level`() {
        // Arrange
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
            .putBoolean(PreferenceKeys.AUTO_STABILISE_PREFERENCE_KEY, false).commit()
        holdPhone(rollDegrees = 10.0, deviceOrientation = 0)
        takePhoto()

        // Act
        val frame = draw(PORTRAIT).frames.single()

        // Assert
        assertEquals(0f, frame.tilt, 0.1f)
        assertEquals(300f, frame.width, 0.1f)
        assertEquals(400f, frame.height, 0.1f)
        assertTrue("$frame", frame.strokeWidth >= 5f)
    }

    private fun takePhoto() {
        draw(PORTRAIT) // reads the settings
        sut.cameraInOperation(true)
    }

    /** @param rollDegrees How far the phone is turned; @param deviceOrientation the same, to the nearest 90 degrees. */
    private fun holdPhone(rollDegrees: Double, deviceOrientation: Int) {
        setField(activity.preview, "currentOrientation", deviceOrientation)
        val event = ShadowSensorManager.createSensorEvent(3, Sensor.TYPE_ACCELEROMETER)
        event.values[0] = (-9.81 * sin(Math.toRadians(rollDegrees))).toFloat()
        event.values[1] = (9.81 * cos(Math.toRadians(rollDegrees))).toFloat()
        activity.preview.onAccelerometerSensorChanged(event)
        (activity.sensorRepository as SensorEventListener).onSensorChanged(event)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private data class Frame(
        val width: Float, val height: Float, val tilt: Float, val strokeWidth: Float, val color: Int
    )

    private class Drawing(val frames: List<Frame>, val gridBounds: RectF)

    /** Draws everything once. A frame is an outlined rectangle; its size and tilt are as seen on the screen. */
    private fun draw(size: Pair<Int, Int>): Drawing {
        val frames = mutableListOf<Frame>()
        val gridBounds = RectF(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        val bitmap = Bitmap.createBitmap(size.first, size.second, Bitmap.Config.ARGB_8888)
        val canvas = object : Canvas(bitmap) {
            @Suppress("DEPRECATION")
            private fun onScreen(vararg points: Float) = points.also { matrix.mapPoints(it) }

            override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) {
                super.drawRect(left, top, right, bottom, paint)
                if (paint.style != Paint.Style.STROKE) return
                val p = onScreen(left, top, right, top, left, bottom)
                // the side of the frame that is closest to horizontal is its width
                val a = floatArrayOf(p[2] - p[0], p[3] - p[1])
                val b = floatArrayOf(p[4] - p[0], p[5] - p[1])
                val (across, down) = if (abs(a[0]) >= abs(b[0])) a to b else b to a
                var tilt = Math.toDegrees(atan2(across[1], across[0]).toDouble()).toFloat()
                if (tilt > 90) tilt -= 180 else if (tilt < -90) tilt += 180
                frames += Frame(
                    hypot(across[0], across[1]), hypot(down[0], down[1]), tilt, paint.strokeWidth, paint.color
                )
            }

            override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint) {
                super.drawLine(startX, startY, stopX, stopY, paint)
                val p = onScreen(startX, startY, stopX, stopY)
                gridBounds.union(p[0], p[1])
                gridBounds.union(p[2], p[3])
            }
        }
        sut.onDrawPreview(canvas)
        return Drawing(frames, gridBounds)
    }

    private fun assertBounds(width: Float, height: Float, bounds: RectF) {
        assertEquals("$bounds", width, bounds.width(), 3f)
        assertEquals("$bounds", height, bounds.height(), 3f)
    }

    private fun setField(target: Any, name: String, value: Any) =
        target.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(target, value)

    private companion object {
        val PORTRAIT = 300 to 400
        val LANDSCAPE = 400 to 300
    }
}
