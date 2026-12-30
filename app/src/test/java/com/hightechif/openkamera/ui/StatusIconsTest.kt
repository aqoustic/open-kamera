/*
 * OpenKamera - Modern Kotlin port of Open Camera
 *
 * Copyright (C) 2026 Ridhan Fadhilah
 * Licensed under the GNU General Public License v3.0 (GPLv3).
 */
package com.hightechif.openkamera.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.hardware.Sensor
import android.hardware.SensorEventListener
import android.os.Looper
import android.preference.PreferenceManager
import android.view.View
import com.hightechif.openkamera.MainActivity
import com.hightechif.openkamera.MyApplicationInterface
import com.hightechif.openkamera.MyApplicationInterface.PhotoMode
import com.hightechif.openkamera.R
import com.hightechif.openkamera.cameracontroller.CameraController
import com.hightechif.openkamera.preferences.PreferenceKeys
import com.hightechif.openkamera.preview.ApplicationInterface.NRModePref
import com.hightechif.openkamera.preview.ApplicationInterface.RawPref
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

/** The row of small icons on the preview that shows which modes and settings are on. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StatusIconsTest {

    private lateinit var activity: MainActivity
    private lateinit var camera: CameraController
    private lateinit var settings: MyApplicationInterface
    private lateinit var sut: DrawPreview

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(MainActivity::class.java).create().get()
        camera = mockk(relaxed = true)
        activity.preview.cameraController = camera
        settings = spyk(activity.applicationInterface)
        every { settings.photoMode } returns PhotoMode.Standard
        every { settings.isVideoPref() } returns false
        every { settings.getRawPref() } returns RawPref.RAWPREF_JPEG_ONLY
        every { settings.isRawOnly } returns false
        every { settings.getFaceDetectionPref() } returns false
        every { settings.autoStabilisePref } returns false
        every { settings.stampPref } returns "preference_stamp_no"
        every { settings.getRecordAudioPref() } returns true
        every { settings.getVideoCaptureRateFactor() } returns 1f
        every { settings.fpsIsHighSpeed() } returns false
        every { settings.getPreShotsPref(any()) } returns false
        setPreviewField("supportsRaw", true)
        setPreviewField("supportsFaceDetection", true)
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
            .putBoolean(PreferenceKeys.SHOW_TIME_PREFERENCE_KEY, true).commit()
        sut = DrawPreview(activity, settings)
    }

    @Test
    fun `no icon is shown with the standard settings`() {
        assertEquals(emptyList<String>(), iconsShown())
    }

    @Test
    fun `each photo mode shows its own icon`() {
        val icons = PhotoMode.entries.associateWith { mode ->
            every { settings.photoMode } returns mode
            iconsShown().singleOrNull()
        }

        assertEquals(
            mapOf(
                PhotoMode.DRO to "dro_icon",
                PhotoMode.HDR to "ic_hdr_on_white_48dp",
                PhotoMode.Panorama to "baseline_panorama_horizontal_white_48",
                PhotoMode.ExpoBracketing to "expo_icon",
                PhotoMode.FastBurst to "ic_burst_mode_white_48dp",
                PhotoMode.NoiseReduction to "nr_icon",
                PhotoMode.XNight to "baseline_bedtime_white_48",
                PhotoMode.XBokeh to "baseline_portrait_white_48",
                PhotoMode.XBeauty to "baseline_face_retouching_natural_white_48"
            ),
            icons.filterValues { it != null }
        )
    }

    @Test
    fun `the photo mode icon is hidden in video mode`() {
        // Arrange
        every { settings.photoMode } returns PhotoMode.HDR
        every { settings.isVideoPref() } returns true

        // Act and assert
        assertEquals(emptyList<String>(), iconsShown())
    }

    @Test
    fun `the noise reduction icon is yellow in low light mode only`() {
        // Arrange
        every { settings.photoMode } returns PhotoMode.NoiseReduction
        every { settings.stampPref } returns "preference_stamp_yes" // the next icon must stay white

        // Act
        every { settings.getNRModePref() } returns NRModePref.NRMODE_NORMAL
        val normal = draw().icons.map { it.isTinted }
        every { settings.getNRModePref() } returns NRModePref.NRMODE_LOW_LIGHT
        val lowLight = draw().icons.map { it.isTinted }

        // Assert
        assertEquals(listOf(false, false), normal)
        assertEquals(listOf(true, false), lowLight)
    }

    @Test
    fun `the RAW icon tells RAW with JPEG from RAW only`() {
        // Act
        every { settings.getRawPref() } returns RawPref.RAWPREF_JPEG_DNG
        val rawAndJpeg = iconsShown()
        every { settings.isRawOnly } returns true
        val rawOnly = iconsShown()

        // Assert
        assertEquals(listOf("raw_icon"), rawAndJpeg)
        assertEquals(listOf("raw_only_icon"), rawOnly)
    }

    @Test
    fun `RAW and face detection show no icon when this camera does not support them`() {
        // Arrange
        every { settings.getRawPref() } returns RawPref.RAWPREF_JPEG_DNG
        every { settings.getFaceDetectionPref() } returns true

        // Act
        val supported = iconsShown()
        setPreviewField("supportsRaw", false)
        setPreviewField("supportsFaceDetection", false)
        val unsupported = iconsShown()

        // Assert
        assertEquals(listOf("raw_icon", "ic_face_white_48dp"), supported)
        assertEquals(emptyList<String>(), unsupported)
    }

    @Test
    fun `the auto-level icon shows only while the phone knows how it is held`() {
        // Arrange
        every { settings.autoStabilisePref } returns true

        // Act
        val beforeSensor = iconsShown()
        holdPhoneUpright()
        val afterSensor = iconsShown()

        // Assert
        assertEquals(emptyList<String>(), beforeSensor)
        assertEquals(listOf("auto_stabilise_icon"), afterSensor)
    }

    @Test
    fun `the photo stamp icon is hidden when only RAW is saved`() {
        // Arrange
        every { settings.stampPref } returns "preference_stamp_yes"

        // Act
        val jpeg = iconsShown()
        every { settings.getRawPref() } returns RawPref.RAWPREF_JPEG_DNG // also the value for RAW only
        every { settings.isRawOnly } returns true
        val rawOnly = iconsShown()

        // Assert
        assertEquals(listOf("ic_text_format_white_48dp"), jpeg)
        assertEquals(listOf("raw_only_icon"), rawOnly)
    }

    @Test
    fun `the video icons show only in video mode`() {
        // Arrange
        every { settings.getRecordAudioPref() } returns false
        every { settings.getVideoCaptureRateFactor() } returns 2f

        // Act
        val photo = iconsShown()
        every { settings.isVideoPref() } returns true
        val timeLapse = iconsShown()
        every { settings.getVideoCaptureRateFactor() } returns 0.5f
        val slowMotion = iconsShown()
        every { settings.getVideoCaptureRateFactor() } returns 1f
        every { settings.fpsIsHighSpeed() } returns true
        val highSpeed = iconsShown()

        // Assert
        assertEquals(emptyList<String>(), photo)
        assertEquals(listOf("ic_mic_off_white_48dp", "ic_timelapse_white_48dp"), timeLapse)
        assertEquals(listOf("ic_mic_off_white_48dp", "ic_slow_motion_video_white_48dp"), slowMotion)
        assertEquals(listOf("ic_mic_off_white_48dp", "ic_slow_motion_video_white_48dp"), highSpeed)
    }

    @Test
    fun `an icon is shown when preview shots are on`() {
        // Arrange
        val whiteWithoutIcon = draw().whitePixels
        every { settings.getPreShotsPref(any()) } returns true

        // Act
        val drawing = draw()

        // Assert
        assertEquals(listOf(PREVIEW_SHOTS), drawing.icons.map { it.name })
        assertTrue("$whiteWithoutIcon white pixels, then ${drawing.whitePixels}", drawing.whitePixels > whiteWithoutIcon)
    }

    @Test
    fun `the flash icon shows when the flash will fire`() {
        assertEquals(emptyList<String>(), flashIcon("flash_off"))
        assertEquals(FLASH, flashIcon("flash_on"))
        assertEquals(emptyList<String>(), flashIcon("flash_auto"))
        assertEquals(emptyList<String>(), flashIcon("flash_red_eye"))

        every { camera.needsFlash() } returns true // too dark
        assertEquals(emptyList<String>(), flashIcon("flash_off"))
        assertEquals(FLASH, flashIcon("flash_auto"))
        assertEquals(FLASH, flashIcon("flash_red_eye"))

        every { camera.needsFlash() } returns false
        every { camera.needsFrontScreenFlash() } returns true
        assertEquals(FLASH, flashIcon("flash_frontscreen_auto"))

        every { settings.isVideoPref() } returns true
        assertEquals(emptyList<String>(), flashIcon("flash_on"))
    }

    @Test
    fun `the flash icon fades in`() {
        // Arrange
        setFlash("flash_on")
        sut.updateSettings()

        // Act
        val alphas = listOf(1000L, 1250L, 1500L, 5000L).map { timeMs -> drawInfo(0, timeMs).icons.singleOrNull()?.alpha }

        // Assert
        assertEquals(listOf(null, 127, 255, 255), alphas)
    }

    @Test
    fun `the icons and the histogram never cover each other in any screen direction`() {
        // Arrange
        every { settings.photoMode } returns PhotoMode.HDR
        every { settings.getRawPref() } returns RawPref.RAWPREF_JPEG_DNG
        every { settings.getFaceDetectionPref() } returns true
        every { settings.stampPref } returns "preference_stamp_yes"
        every { settings.getPreShotsPref(any()) } returns true
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
            .putString(PreferenceKeys.HISTOGRAM_PREFERENCE_KEY, "preference_histogram_value").commit()
        holdPhoneUpright()
        setFlash("flash_on")
        sut.updateSettings()
        setPreviewField("isPreviewBitmapEnabled", true)
        setPreviewField("histogram", IntArray(256) { it })

        for (rotation in listOf(0, 90, 180, 270)) {
            // Act
            drawInfo(rotation, 1000L * rotation + 1000)
            val drawing = drawInfo(rotation, 1000L * rotation + 2000)

            // Assert
            assertEquals(
                listOf("raw_icon", "ic_face_white_48dp", "ic_hdr_on_white_48dp", "ic_text_format_white_48dp", PREVIEW_SHOTS, "flash_on"),
                drawing.icons.map { it.name }
            )
            val boxes = drawing.icons.map { it.box } + drawing.histogram!!
            for ((i, box) in boxes.withIndex()) {
                assertTrue("$rotation: $box is off the screen", Rect(0, 0, WIDTH, HEIGHT).contains(box))
                assertTrue("$rotation: overlap in $boxes", boxes.drop(i + 1).none { Rect.intersects(it, box) })
            }
        }
    }

    @Test
    fun `the text and icons start below the top buttons when those cover the preview in portrait`() {
        // Arrange
        every { settings.photoMode } returns PhotoMode.HDR
        coverPreviewWithTopButton(width = 60, height = 90)

        // Act
        val drawing = draw()

        // Assert
        assertTrue("text at ${drawing.textStart}", drawing.textStart!!.y > 90)
        assertTrue("icon at ${drawing.icons.single().box}", drawing.icons.single().box.top > 90)
    }

    @Test
    @Config(qualifiers = "land")
    fun `the text and icons start next to the top buttons when those cover the preview in landscape`() {
        // Arrange
        every { settings.photoMode } returns PhotoMode.HDR
        coverPreviewWithTopButton(width = 90, height = 60)

        // Act
        val drawing = draw()

        // Assert
        assertTrue("text at ${drawing.textStart}", drawing.textStart!!.x > 90)
        assertTrue("icon at ${drawing.icons.single().box}", drawing.icons.single().box.left > 90)
    }

    @Test
    fun `the text and icons start in the corner when no button covers the preview`() {
        // Arrange
        every { settings.photoMode } returns PhotoMode.HDR
        activity.mainUI.setTopIconForTest(null)

        // Act
        val drawing = draw()

        // Assert
        assertTrue("text at ${drawing.textStart}", drawing.textStart!!.y < 40)
        assertTrue("icon at ${drawing.icons.single().box}", drawing.icons.single().box.top < 90)
    }

    @Test
    fun `the underwater housing lines stay above the shutter button`() {
        // Arrange
        sut.updateSettings()
        putShutterButtonAt(500)
        sut.onExtraOSDValuesChanged("Depth: 12m", "Temp: 22C")

        // Act
        val lines = record { sut.onDrawPreview(it) }.texts.filterKeys { it.startsWith("Depth") || it.startsWith("Temp") }

        // Assert
        assertEquals(2, lines.size)
        assertTrue("$lines", lines.values.all { it.y > 400f && it.y < 500f })
    }

    @Test
    fun `the histogram is hidden while the photo that was just taken is shown`() {
        // Arrange
        sut.updateSettings()
        sut.javaClass.getDeclaredField("wantHistogram").apply { isAccessible = true }.set(sut, true)
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
            .putString(PreferenceKeys.HISTOGRAM_PREFERENCE_KEY, "preference_histogram_value").commit()
        setPreviewField("isPreviewBitmapEnabled", true)
        setPreviewField("usePreviewBitmapSmall", true)
        setPreviewField("histogram", IntArray(256) { it })

        // Act
        val live = record { sut.onDrawPreview(it) }.histogram
        sut.showLastImage()
        val showingPhoto = record { sut.onDrawPreview(it) }.histogram
        sut.clearLastImage()
        val liveAgain = record { sut.onDrawPreview(it) }.histogram

        // Assert
        assertNotNull(live)
        assertNull(showingPhoto)
        assertNotNull(liveAgain)
    }

    /** The app isn't on the screen in this test, so Android can't tell where the button is. */
    private fun putShutterButtonAt(y: Int) {
        sut.javaClass.getDeclaredField("takePhotoTop").apply { isAccessible = true }.set(sut, y)
        sut.javaClass.getDeclaredField("lastTakePhotoTopTime").apply { isAccessible = true }.set(sut, Long.MAX_VALUE / 2)
    }

    /** Puts one of the buttons at the top over the corner of the preview, as on a phone with a tall preview. */
    private fun coverPreviewWithTopButton(width: Int, height: Int) {
        val button = activity.findViewById<View>(R.id.settings)
        button.layout(0, 0, width, height)
        activity.mainUI.setTopIconForTest(button)
    }

    private fun MainUI.setTopIconForTest(view: View?) =
        javaClass.getDeclaredField("topIcon").apply { isAccessible = true }.set(this, view)

    private fun iconsShown(): List<String> = draw().icons.map { it.name }

    /** The flash icon only appears on the second frame, as it fades in. */
    private fun flashIcon(flash: String): List<String> {
        setFlash(flash)
        sut.updateSettings()
        clock += 10_000
        drawInfo(0, clock)
        return drawInfo(0, clock + 1000).icons.map { it.name }
    }

    private var clock = 0L

    private fun setFlash(value: String) {
        setPreviewField("supportedFlashValues", listOf(value))
        setPreviewField("currentFlashIndex", 0)
    }

    private fun holdPhoneUpright() {
        val event = ShadowSensorManager.createSensorEvent(3, Sensor.TYPE_ACCELEROMETER)
        event.values[1] = 9.81f
        activity.preview.onAccelerometerSensorChanged(event)
        (activity.sensorRepository as SensorEventListener).onSensorChanged(event)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private class Icon(val box: Rect, var name: String = PREVIEW_SHOTS, var alpha: Int = 255, var isTinted: Boolean = false)

    private class Drawing(
        val icons: List<Icon>, val histogram: Rect?, val whitePixels: Int, val texts: Map<String, PointF>
    ) {
        /** Where the information in the corner starts: the time comes first. */
        val textStart = texts.entries.firstOrNull { it.key.contains(Regex("\\d:\\d\\d:\\d\\d")) }?.value
    }

    /** Draws everything after the settings changed. */
    private fun draw(): Drawing {
        sut.updateSettings()
        return record { sut.onDrawPreview(it) }
    }

    /** Draws only the information in the corner. */
    private fun drawInfo(rotation: Int, timeMs: Long): Drawing {
        val context = sut.drawPreviewContext
        context.deviceUiRotation = rotation
        context.infoStartX = 5
        context.infoStartY = 5
        return record { canvas ->
            sut.telemetryHudRenderer.draw(canvas, context, timeMs)
            sut.histogramOverlayRenderer.draw(canvas, context, timeMs)
        }
    }

    /** Every icon is a dark square with an image on it. The preview shots image is not a bitmap, unlike all others. */
    private fun record(draw: (Canvas) -> Unit): Drawing {
        val icons = mutableListOf<Icon>()
        val texts = mutableMapOf<String, PointF>()
        var histogram: Rect? = null
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = object : Canvas(bitmap) {
            private var lastBox = Rect()

            override fun drawRect(r: Rect, paint: Paint) {
                super.drawRect(r, paint)
                lastBox = Rect(r)
                if (r.width() == r.height()) icons += Icon(lastBox)
            }

            override fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: Rect, paint: Paint?) {
                super.drawBitmap(bitmap, src, dst, paint)
                val icon = icons.last()
                assertEquals("the image must be on its dark square", icon.box, dst)
                icon.name = nameOf(bitmap)
                icon.alpha = paint!!.alpha
                icon.isTinted = paint.colorFilter != null
            }

            override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                super.drawText(text, x, y, paint)
                texts[text] = PointF(x, y)
            }

            override fun drawPath(path: Path, paint: Paint) {
                super.drawPath(path, paint)
                val bounds = RectF().also { path.computeBounds(it, true) }
                if (bounds.width().toInt() == lastBox.width()) histogram = lastBox
            }
        }
        draw(canvas)
        val pixels = IntArray(WIDTH * HEIGHT)
        bitmap.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT)
        return Drawing(icons, histogram, pixels.count { it == Color.WHITE }, texts)
    }

    private fun nameOf(bitmap: Bitmap): String = images.entries.first { it.value.sameAs(bitmap) }.key

    private val images: Map<String, Bitmap> by lazy {
        listOf(
            R.drawable.raw_icon, R.drawable.raw_only_icon, R.drawable.ic_face_white_48dp, R.drawable.auto_stabilise_icon,
            R.drawable.dro_icon, R.drawable.ic_hdr_on_white_48dp, R.drawable.baseline_panorama_horizontal_white_48,
            R.drawable.expo_icon, R.drawable.ic_burst_mode_white_48dp, R.drawable.nr_icon,
            R.drawable.baseline_bedtime_white_48, R.drawable.baseline_portrait_white_48,
            R.drawable.baseline_face_retouching_natural_white_48, R.drawable.ic_text_format_white_48dp,
            R.drawable.ic_mic_off_white_48dp, R.drawable.ic_timelapse_white_48dp,
            R.drawable.ic_slow_motion_video_white_48dp, R.drawable.flash_on
        ).associate { activity.resources.getResourceEntryName(it) to BitmapFactory.decodeResource(activity.resources, it) }
    }

    private fun setPreviewField(name: String, value: Any) =
        activity.preview.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(activity.preview, value)

    private companion object {
        const val WIDTH = 600
        const val HEIGHT = 800
        const val PREVIEW_SHOTS = "preview shots"
        val FLASH = listOf("flash_on")
    }
}
