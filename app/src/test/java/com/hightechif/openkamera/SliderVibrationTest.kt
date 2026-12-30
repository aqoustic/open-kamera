/*
 * OpenKamera - Modern Kotlin port of Open Camera
 *
 * Copyright (C) 2026 Ridhan Fadhilah
 * Licensed under the GNU General Public License v3.0 (GPLv3).
 */
package com.hightechif.openkamera

import android.media.MediaRecorder
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.SeekBar
import com.hightechif.openkamera.cameracontroller.CameraController
import com.hightechif.openkamera.ui.HorizontalWheelView
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The camera sliders and wheels vibrate, but not during a recording: the microphone would pick it up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SliderVibrationTest {

    private val sliders = mapOf(
        "zoom" to R.id.zoom_seekbar,
        "ISO" to R.id.iso_wheel,
        "exposure time" to R.id.exposure_time_wheel,
        "exposure compensation" to R.id.exposure_wheel,
        "white balance" to R.id.white_balance_wheel
    )
    private lateinit var activity: MainActivity

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(MainActivity::class.java).create().get()
        val camera = mockk<CameraController>(relaxed = true)
        every { camera.iSO } returns 100
        every { camera.exposureTime } returns 10_000_000L
        every { camera.whiteBalanceTemperature } returns 5000
        activity.preview.cameraController = camera
        setPreviewField("hasZoom", true)
        setPreviewField("maxZoom", 2)
        setPreviewField("zoomRatios", listOf(100, 200, 300))
        setPreviewField("supportsIsoRange", true)
        setPreviewField("minIso", 50)
        setPreviewField("maxIso", 3200)
        setPreviewField("supportsExposureTime", true)
        setPreviewField("minExposureTime", 100_000L)
        setPreviewField("maxExposureTime", 1_000_000_000L)
        setPreviewField("exposures", listOf("-2", "-1", "0", "1", "2"))
        setPreviewField("minExposure", -2)
        setPreviewField("maxExposure", 2)
        setPreviewField("supportsWhiteBalanceTemperature", true)
        setPreviewField("whiteBalances", listOf("auto", "manual"))
        setPreviewField("minTemperature", 1000)
        setPreviewField("maxTemperature", 15000)
        activity.cameraSetup()
    }

    @Test
    fun `every camera slider vibrates when it is moved`() {
        assertEquals(sliders.keys, slidersThatVibrate())
    }

    @Test
    fun `no camera slider vibrates while a video is recorded`() {
        // Arrange
        setPreviewField("videoRecorder", mockk<MediaRecorder>(relaxed = true))
        setPreviewField("videoStartTimeSet", true)

        // Act and assert
        assertEquals(emptySet<String>(), slidersThatVibrate())
    }

    private fun slidersThatVibrate(): Set<String> = sliders.filterValues { id ->
        val slider = activity.findViewById<View>(id)
        if (slider is SeekBar) {
            val newProgress = if (slider.progress == 0) slider.max else 0
            shadowOf(slider).onSeekBarChangeListener.onProgressChanged(slider, newProgress, true)
        } else {
            slider.scrollTo(if ((slider as HorizontalWheelView).progress == 0) Int.MAX_VALUE else 0, 0)
        }
        shadowOf(slider).lastHapticFeedbackPerformed() == HapticFeedbackConstants.CLOCK_TICK
    }.keys

    private fun setPreviewField(name: String, value: Any) =
        activity.preview.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(activity.preview, value)
}
