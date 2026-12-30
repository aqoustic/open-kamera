/*
 * OpenKamera - Modern Kotlin port of Open Camera
 *
 * Copyright (C) 2026 Ridhan Fadhilah
 * Licensed under the GNU General Public License v3.0 (GPLv3).
 */
package com.hightechif.openkamera.ui

import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Looper
import android.preference.PreferenceManager
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import com.hightechif.openkamera.MainActivity
import com.hightechif.openkamera.R
import com.hightechif.openkamera.cameracontroller.CameraController
import com.hightechif.openkamera.domain.model.CaptureMode
import com.hightechif.openkamera.preferences.PreferenceKeys
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSensor
import org.robolectric.shadows.ShadowSystemProperties

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainUITest {

    private lateinit var controller: ActivityController<MainActivity>
    private lateinit var activity: MainActivity
    private lateinit var sut: MainUI

    @Before
    fun setUp() {
        supportPanorama()
        controller = Robolectric.buildActivity(MainActivity::class.java).create()
        activity = controller.get()
        shadowOf(Looper.getMainLooper()).idle()
        sut = activity.mainUI
    }

    @Test
    fun `applyUiState shows the video shutter when the camera is in video mode but photo mode was saved`() {
        // Arrange
        setVideoMode(true)

        // Act
        sut.applyUiState(CameraUiState(captureMode = CaptureMode.PHOTO))

        // Assert
        assertIcons(R.drawable.take_video_selector, R.string.start_video, R.drawable.take_photo, R.string.switch_to_photo)
    }

    @Test
    fun `applyUiState shows the photo shutter when the camera is in photo mode but video mode was saved`() {
        // Arrange
        setVideoMode(false)

        // Act
        sut.applyUiState(CameraUiState(captureMode = CaptureMode.VIDEO))

        // Assert
        assertIcons(R.drawable.take_photo_selector, R.string.take_photo, R.drawable.take_video, R.string.switch_to_video)
    }

    @Test
    fun `applyUiState keeps the finish icon while a panorama is being taken`() {
        // Arrange
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
            .putString(PreferenceKeys.PHOTO_MODE_PREFERENCE_KEY, "preference_photo_mode_panorama").commit()
        activity.applicationInterface.gyroSensor.startRecording()

        // Act
        sut.applyUiState(CameraUiState())

        // Assert
        assertIcons(
            R.drawable.baseline_check_white_48, R.string.finish_panorama, R.drawable.take_video, R.string.switch_to_video
        )
    }

    @Test
    fun `applyUiState shows the photo shutter when photo mode is used and saved`() {
        // Arrange
        setVideoMode(false)

        // Act
        sut.applyUiState(CameraUiState(captureMode = CaptureMode.PHOTO))

        // Assert
        assertIcons(R.drawable.take_photo_selector, R.string.take_photo, R.drawable.take_video, R.string.switch_to_video)
    }

    @Test
    fun `the settings popup only opens once the preview has started`() {
        // Arrange
        val previewStart = startPreviewInBackground()

        // Act
        sut.togglePopupSettings()
        val openWhileStarting = sut.popupIsOpen()
        previewStart.onStarted()
        sut.togglePopupSettings()

        // Assert
        assertFalse(openWhileStarting)
        assertTrue(sut.popupIsOpen())
    }

    @Test
    fun `the exposure controls only open once the preview has started`() {
        // Arrange
        val previewStart = startPreviewInBackground()
        activity.preview.javaClass.getDeclaredField("exposures").apply { isAccessible = true }
            .set(activity.preview, listOf("-1", "0", "1"))
        assertTrue(activity.supportsExposureButton())

        // Act
        sut.toggleExposureUI()
        val openWhileStarting = sut.isExposureUIOpen
        previewStart.onStarted()
        sut.toggleExposureUI()

        // Assert
        assertFalse(openWhileStarting)
        assertTrue(sut.isExposureUIOpen)
    }

    @Test
    fun `a setting changed while the preview is starting restarts the camera with the new setting`() {
        // Arrange
        startPreviewInBackground()
        val camera = activity.preview.cameraController!!

        // Act
        activity.updateForSettings(true)

        // Assert
        verify(timeout = 5000) { camera.release() }
        assertNull(activity.preview.cameraController)
    }

    @Test
    fun `the back button closes the exposure controls before it leaves the app`() {
        // Arrange
        openExposureControls()
        assertTrue(sut.isExposureUIOpen)

        // Act
        activity.onBackPressedDispatcher.onBackPressed()
        val openAfterBack = sut.isExposureUIOpen
        val finishingAfterBack = activity.isFinishing
        activity.onBackPressedDispatcher.onBackPressed()

        // Assert
        assertFalse(openAfterBack)
        assertFalse(finishingAfterBack)
        assertTrue(activity.isFinishing)
    }

    @Test
    fun `the back button leaves the app at once when the exposure controls were closed another way`() {
        // Arrange
        openExposureControls()
        sut.toggleExposureUI()

        // Act
        activity.onBackPressedDispatcher.onBackPressed()

        // Assert
        assertTrue(activity.isFinishing)
    }

    @Test
    fun `the icons left on screen are spread out again when a recording starts`() {
        // Arrange
        sut.layoutUI()
        sut.showGUI()
        val before = topIconMargins()

        // Act: what happens when a recording starts, which hides some icons
        sut.showGUI(show = false, isVideo = true)
        val duringRecording = topIconMargins()

        // Assert
        assertTrue("no icon was hidden", duringRecording.size < before.size)
        sut.layoutUI()
        assertEquals(topIconMargins(), duringRecording)
    }

    private fun openExposureControls() {
        controller.start() // the back button handlers only work from then on
        startPreviewInBackground().onStarted()
        activity.preview.javaClass.getDeclaredField("exposures").apply { isAccessible = true }
            .set(activity.preview, listOf("-1", "0", "1"))
        sut.toggleExposureUI()
    }

    /** The margins of the visible icons in the row at the top. */
    private fun topIconMargins(): Map<Int, List<Int>> =
        listOf(R.id.settings, R.id.popup, R.id.exposure).map { activity.findViewById<View>(it) }
            .filter { it.visibility == View.VISIBLE }
            .associate { view ->
                val params = view.layoutParams as ViewGroup.MarginLayoutParams
                view.id to listOf(params.leftMargin, params.topMargin, params.rightMargin, params.bottomMargin)
            }

    /** Opens a camera whose preview is still starting; returns how the camera reports the result. */
    private fun startPreviewInBackground(): CameraController.PreviewStartCallback {
        lateinit var callback: CameraController.PreviewStartCallback
        val camera = mockk<CameraController>(relaxed = true)
        every { camera.startPreview(any()) } answers { callback = firstArg() }
        every { camera.sceneMode } returns CameraController.SCENE_MODE_DEFAULT
        every { camera.tonemapProfile } returns CameraController.TonemapProfile.TONEMAPPROFILE_OFF
        activity.preview.cameraController = camera
        activity.preview.startCameraPreview(inBackground = true)
        return callback
    }

    /** Panorama needs a gyroscope, an accelerometer and enough memory. */
    private fun supportPanorama() {
        val application = RuntimeEnvironment.getApplication()
        val sensorManager = shadowOf(application.getSystemService(SensorManager::class.java))
        sensorManager.addSensor(ShadowSensor.newInstance(Sensor.TYPE_GYROSCOPE))
        sensorManager.addSensor(ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER))
        ShadowSystemProperties.override("dalvik.vm.heapsize", "512m") // ActivityManager.largeMemoryClass
    }

    private fun assertIcons(shutterIcon: Int, shutterDescription: Int, switchIcon: Int, switchDescription: Int) {
        val shutter = activity.findViewById<ImageButton>(R.id.take_photo)
        val switchVideo = activity.findViewById<ImageButton>(R.id.switch_video)
        assertEquals(activity.getString(shutterDescription), shutter.contentDescription)
        assertEquals(shutterIcon, shutter.tag)
        assertEquals(activity.getString(switchDescription), switchVideo.contentDescription)
        assertEquals(switchIcon, switchVideo.tag)
    }

    /** The mode is only settable through the camera, which does not exist here. */
    private fun setVideoMode(isVideo: Boolean) {
        activity.preview.javaClass.getDeclaredField("isVideo").apply { isAccessible = true }
            .setBoolean(activity.preview, isVideo)
    }
}
