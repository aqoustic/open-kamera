/*
 * OpenKamera - Modern Kotlin port of Open Camera
 *
 * Copyright (C) 2026 Ridhan Fadhilah
 * Licensed under the GNU General Public License v3.0 (GPLv3).
 */
package com.hightechif.openkamera

import android.view.View
import com.hightechif.openkamera.cameracontroller.CameraController
import com.hightechif.openkamera.ui.HorizontalWheelView
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The wheels for manual exposure and white balance, connected to the camera. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExposureWheelsTest {

    private lateinit var activity: MainActivity
    private val camera = mockk<CameraController>(relaxed = true)

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(MainActivity::class.java).create().get()
        every { camera.iSO } returns 100
        every { camera.exposureTime } returns 10_000_000L
        every { camera.whiteBalanceTemperature } returns 5000
        every { camera.exposureCompensation } returns 0
        activity.preview.cameraController = camera
        setPreviewField("supportsIsoRange", true)
        setPreviewField("minIso", 50)
        setPreviewField("maxIso", 3200)
        setPreviewField("supportsExposureTime", true)
        setPreviewField("minExposureTime", 100_000L)
        setPreviewField("maxExposureTime", 1_000_000_000L)
        setPreviewField("exposures", listOf("-2", "-1", "0", "1", "2"))
        setPreviewField("minExposure", -2)
        setPreviewField("maxExposure", 2)
        setPreviewField("exposureStep", 0.5f)
        setPreviewField("supportsWhiteBalanceTemperature", true)
        setPreviewField("whiteBalances", listOf("auto", "manual"))
        setPreviewField("minTemperature", 1000)
        setPreviewField("maxTemperature", 15000)
        activity.cameraSetup()
    }

    @Test
    fun `the wheels start at the values of the camera without changing them`() {
        assertEquals("100", shownBy(R.id.iso_wheel))
        assertEquals(" 1/100", shownBy(R.id.exposure_time_wheel))
        assertEquals("5000", shownBy(R.id.white_balance_wheel))
        assertEquals("+0.00", shownBy(R.id.exposure_wheel))
        verify(exactly = 0) { camera.setISO(any<Int>()) }
        verify(exactly = 0) { camera.setExposureTime(any()) }
        verify(exactly = 0) { camera.setWhiteBalanceTemperature(any()) }
        verify(exactly = 0) { camera.setExposureCompensation(any()) }
    }

    @Test
    fun `switching to a camera with other values moves the wheels without changing the camera`() {
        // Arrange
        every { camera.iSO } returns 200
        every { camera.exposureTime } returns 20_000_000L
        every { camera.whiteBalanceTemperature } returns 6000
        every { camera.exposureCompensation } returns 2

        // Act
        activity.cameraSetup()

        // Assert
        assertEquals("200", shownBy(R.id.iso_wheel))
        assertEquals(" 1/50", shownBy(R.id.exposure_time_wheel))
        assertEquals("6000", shownBy(R.id.white_balance_wheel))
        assertEquals("+1.00", shownBy(R.id.exposure_wheel))
        verify(exactly = 0) { camera.setISO(any<Int>()) }
        verify(exactly = 0) { camera.setExposureTime(any()) }
        verify(exactly = 0) { camera.setWhiteBalanceTemperature(any()) }
        verify(exactly = 0) { camera.setExposureCompensation(any()) }
    }

    @Test
    fun `scrolling a wheel changes the setting of the camera`() {
        // Act
        for (id in listOf(R.id.iso_wheel, R.id.exposure_time_wheel, R.id.white_balance_wheel, R.id.exposure_wheel)) {
            wheel(id).scrollTo(Int.MAX_VALUE, 0)
        }

        // Assert
        verify { camera.setISO(3200) }
        verify { camera.setExposureTime(1_000_000_000L) }
        verify { camera.setWhiteBalanceTemperature(15000) }
        verify { camera.setExposureCompensation(2) }
    }

    @Test
    fun `one step of exposure compensation leaves zero`() {
        // Act
        activity.changeExposure(1)

        // Assert
        verify { camera.setExposureCompensation(1) }
        assertEquals("+0.50", shownBy(R.id.exposure_wheel))
    }

    @Test
    fun `changing the ISO with the volume keys moves the wheel`() {
        // Act
        activity.changeISO(1)

        // Assert
        verify { camera.setISO(105) }
        assertEquals("105", shownBy(R.id.iso_wheel))
    }

    @Test
    fun `the white balance can be changed with a remote control`() {
        // Arrange: the white balance line of the exposure controls is selected
        activity.findViewById<View>(R.id.exposure_container).visibility = View.VISIBLE
        setUiField("mSelectingExposureUIElement", true)
        setUiField("mExposureLine", 4)

        // Act
        val isHandled = activity.mainUI.processRemoteUpButton()

        // Assert
        assertTrue(isHandled)
        verify { camera.setWhiteBalanceTemperature(5300) }
    }

    private fun wheel(id: Int): HorizontalWheelView = activity.findViewById(id)

    private fun shownBy(id: Int) = wheel(id).run { textValues[progress] }

    private fun setPreviewField(name: String, value: Any) = setField(activity.preview, name, value)

    private fun setUiField(name: String, value: Any) = setField(activity.mainUI, name, value)

    private fun setField(target: Any, name: String, value: Any) =
        target.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(target, value)
}
