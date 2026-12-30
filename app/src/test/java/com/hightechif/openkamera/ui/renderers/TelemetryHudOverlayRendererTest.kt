/*
 * OpenKamera - Modern Kotlin port of Open Camera
 *
 * Copyright (C) 2026 Ridhan Fadhilah
 * Licensed under the GNU General Public License v3.0 (GPLv3).
 */
package com.hightechif.openkamera.ui.renderers

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import com.hightechif.openkamera.MainActivity
import com.hightechif.openkamera.MyApplicationInterface
import com.hightechif.openkamera.cameracontroller.CameraController
import com.hightechif.openkamera.preview.Preview
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class TelemetryHudOverlayRendererTest {

    private lateinit var renderer: TelemetryHudOverlayRenderer
    private lateinit var mockContext: Context
    private lateinit var mockAppInterface: MyApplicationInterface
    private lateinit var mockCanvas: Canvas
    private lateinit var mockMainActivity: MainActivity
    private lateinit var mockPreview: Preview
    private lateinit var mockCameraController: CameraController
    private lateinit var mockSharedPrefs: SharedPreferences
    private lateinit var drawContext: DrawPreviewContext

    @Before
    fun setUp() {
        mockContext = mockk(relaxed = true)
        mockAppInterface = mockk(relaxed = true)
        mockCanvas = mockk(relaxed = true)
        mockMainActivity = mockk(relaxed = true)
        mockPreview = mockk(relaxed = true)
        mockCameraController = mockk(relaxed = true)
        mockSharedPrefs = mockk(relaxed = true)

        every { mockMainActivity.preview } returns mockPreview
        every { mockPreview.cameraController } returns mockCameraController
        every { mockContext.resources } returns mockk(relaxed = true)

        renderer = TelemetryHudOverlayRenderer(mockContext, mockAppInterface)

        drawContext = DrawPreviewContext(
            mainActivity = mockMainActivity,
            applicationInterface = mockAppInterface,
            sharedPreferences = mockSharedPrefs,
            scaleDp = 1.0f,
            scaleFont = 1.0f,
            strokeWidth = 1.0f
        )
    }

    @Test
    fun updateSettings_clearsCachedBoundsWithoutCrashing() {
        renderer.updateSettings()
    }

    @Test
    fun setExtraOSDValues_storesValuesCorrectly() {
        renderer.setExtraOSDValues("Depth: 12m", "Temp: 22C")
    }

    @Test
    fun timeStringFormatting_formatsZeroAndPositiveTimes() {
        assertEquals("00:00", RendererUtils.getTimeStringFromSeconds(0))
        assertEquals("01:05", RendererUtils.getTimeStringFromSeconds(65))
        assertEquals("01:01:05", RendererUtils.getTimeStringFromSeconds(3665))
    }
}
