/*
 * OpenKamera - Modern Kotlin port of Open Camera
 *
 * Copyright (C) 2026 Ridhan Fadhilah
 * Licensed under the GNU General Public License v3.0 (GPLv3).
 */
package com.hightechif.openkamera.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.hardware.Sensor
import android.hardware.SensorEventListener
import android.os.Looper
import android.preference.PreferenceManager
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

/** How the text and lines on top of the preview look. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OverlayStyleTest {

    private lateinit var activity: MainActivity
    private lateinit var sut: DrawPreview

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(MainActivity::class.java).create().get()
        activity.preview.cameraController = mockk(relaxed = true)
        sut = activity.applicationInterface.drawPreview
        show(PreferenceKeys.SHOW_TIME_PREFERENCE_KEY)
    }

    @Test
    fun `the labels of the pitch lines are bold and as big as the text in the corner`() {
        // Arrange
        show(PreferenceKeys.SHOW_PITCH_LINES_PREFERENCE_KEY)
        holdPhoneUpright()

        // Act
        val texts = draw().texts

        // Assert
        assertLikeCornerText(texts.filterKeys { it.endsWith("\u00B0") }, texts)
    }

    @Test
    fun `the labels of the compass lines are bold and as big as the text in the corner`() {
        // Arrange
        show(PreferenceKeys.SHOW_GEO_DIRECTION_LINES_PREFERENCE_KEY)
        holdPhoneUpright()

        // Act
        val texts = draw().texts

        // Assert
        assertLikeCornerText(texts.filterKeys { it.endsWith("\u00B0") }, texts)
    }

    @Test
    @Config(sdk = [28])
    fun `text and lines have smooth edges on older Android versions`() {
        // Arrange
        show(PreferenceKeys.SHOW_PITCH_LINES_PREFERENCE_KEY)
        holdPhoneUpright()
        sut.updateHudOverlayState(HudOverlayState(gridType = GridType.fromKey("preference_grid_diagonals")))

        // Act
        val drawing = draw()

        // Assert
        assertTrue(drawing.texts.isNotEmpty() && drawing.texts.values.all { it.isSmooth })
        assertAllSmooth(drawing, "roundRect") // the pitch lines
        assertAllSmooth(drawing, "line") // the grid
    }

    @Test
    @Config(sdk = [28])
    fun `the histogram has smooth edges on older Android versions`() {
        // Arrange
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
            .putString(PreferenceKeys.HISTOGRAM_PREFERENCE_KEY, "preference_histogram_value").commit()
        sut.updateSettings()
        setField(sut, "wantHistogram", true)
        setField(activity.preview, "isPreviewBitmapEnabled", true)
        setField(activity.preview, "usePreviewBitmapSmall", true)
        setField(activity.preview, "histogram", IntArray(256) { it })

        // Act and assert
        assertAllSmooth(draw(), "path")
    }

    @Test
    @Config(sdk = [28])
    fun `the focus circle has smooth edges on older Android versions`() {
        // Arrange
        sut.onContinuousFocusMove(true)

        // Act and assert
        assertAllSmooth(draw(), "circle")
    }

    @Test
    @Config(sdk = [28])
    fun `the panorama guide has smooth edges on older Android versions`() {
        // Arrange
        setField(activity.applicationInterface.gyroSensor, "isRecording", true)
        sut.setGyroDirectionMarker(0f, 0f, -1f)

        // Act and assert
        assertAllSmooth(draw(), "circle")
    }

    private fun assertLikeCornerText(labels: Map<String, TextStyle>, texts: Map<String, TextStyle>) {
        val cornerText = texts.entries.single { it.key.contains(Regex("\\d:\\d\\d:\\d\\d")) }.value
        assertTrue("$texts", labels.isNotEmpty())
        assertTrue("$cornerText", cornerText.isBold && cornerText.size >= 16 * 3) // 16sp
        assertEquals(setOf(cornerText), labels.values.toSet())
    }

    private fun assertAllSmooth(drawing: Drawing, shape: String) = assertEquals(setOf(true), drawing.shapes[shape])

    private fun show(key: String) {
        PreferenceManager.getDefaultSharedPreferences(activity).edit().putBoolean(key, true).commit()
        sut.updateSettings()
    }

    private fun holdPhoneUpright() {
        // the defaults when a camera is opened
        setField(activity.preview, "previewW", 1440)
        setField(activity.preview, "previewH", 1080)
        setField(activity.preview, "viewAngleX", 55.0f)
        setField(activity.preview, "viewAngleY", 43.0f)
        val accelerometer = ShadowSensorManager.createSensorEvent(3, Sensor.TYPE_ACCELEROMETER)
        accelerometer.values[1] = 9.81f
        val magnetic = ShadowSensorManager.createSensorEvent(3, Sensor.TYPE_MAGNETIC_FIELD)
        magnetic.values[0] = -22f
        magnetic.values[1] = -40f
        activity.preview.onMagneticSensorChanged(magnetic)
        activity.preview.onAccelerometerSensorChanged(accelerometer)
        val sensorRepository = activity.sensorRepository as SensorEventListener
        sensorRepository.onSensorChanged(magnetic)
        sensorRepository.onSensorChanged(accelerometer)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private data class TextStyle(val size: Float, val isBold: Boolean, val isSmooth: Boolean)

    /** @param shapes For each kind of shape that was drawn, whether its edges are smooth. */
    private class Drawing(val texts: Map<String, TextStyle>, val shapes: Map<String, Set<Boolean>>)

    private fun draw(): Drawing {
        val texts = mutableMapOf<String, TextStyle>()
        val shapes = mutableMapOf<String, MutableSet<Boolean>>()
        fun add(shape: String, paint: Paint) {
            shapes.getOrPut(shape) { mutableSetOf() } += paint.isAntiAlias
        }
        sut.onDrawPreview(object : Canvas(Bitmap.createBitmap(1080, 1440, Bitmap.Config.ARGB_8888)) {
            override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                texts[text] = TextStyle(paint.textSize, paint.typeface?.isBold == true, paint.isAntiAlias)
            }

            override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) = add("roundRect", paint)
            override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint) =
                add("line", paint)

            override fun drawCircle(cx: Float, cy: Float, radius: Float, paint: Paint) = add("circle", paint)
            override fun drawPath(path: Path, paint: Paint) = add("path", paint)
        })
        return Drawing(texts, shapes)
    }

    private fun setField(target: Any, name: String, value: Any) =
        target.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(target, value)
}
