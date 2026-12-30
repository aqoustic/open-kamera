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
import android.net.Uri
import android.preference.PreferenceManager
import com.hightechif.openkamera.MainActivity
import com.hightechif.openkamera.preferences.PreferenceKeys
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The faint image over the preview (ghost image), and the photo shown after it is taken (pause preview). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GhostImageTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var activity: MainActivity
    private lateinit var sut: DrawPreview

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(MainActivity::class.java).create().get()
        activity.preview.cameraController = mockk(relaxed = true)
        sut = activity.applicationInterface.drawPreview
    }

    @Test
    fun `a photo is ghosted as soon as it is taken`() {
        // Arrange
        chooseGhostImage("preference_ghost_image_last")

        // Act
        sut.updateThumbnail(image(), false, false)

        // Assert
        assertGhostShown()
    }

    @Test
    fun `a new photo is ghosted after the ghost image was cleared`() {
        // Arrange
        chooseGhostImage("preference_ghost_image_last")
        sut.updateThumbnail(image(), false, false)
        sut.clearGhostImage()
        assertOnlyPreviewShown()

        // Act
        sut.updateThumbnail(image(), false, false)

        // Assert
        assertGhostShown()
    }

    @Test
    fun `a photo is not ghosted when the option is off`() {
        // Arrange
        chooseGhostImage("preference_ghost_image_off")

        // Act
        sut.updateThumbnail(image(), false, false)

        // Assert
        assertOnlyPreviewShown()
    }

    @Test
    fun `a video is not ghosted, but the next photo is`() {
        // Arrange
        chooseGhostImage("preference_ghost_image_last")
        sut.updateThumbnail(image(), false, false)

        // Act
        sut.updateThumbnail(image(), true, false)

        // Assert
        assertOnlyPreviewShown()
        sut.updateThumbnail(image(), false, false)
        assertGhostShown()
    }

    @Test
    fun `a video is not ghosted when returning to the app`() {
        // Arrange
        chooseGhostImage("preference_ghost_image_last")
        sut.updateThumbnail(image(), true, false)
        sut.clearGhostImage()

        // Act
        sut.allowGhostImage()

        // Assert
        assertOnlyPreviewShown()
    }

    @Test
    fun `the last photo does not dim the front screen flash`() {
        // Arrange
        chooseGhostImage("preference_ghost_image_last")
        sut.updateThumbnail(image(), false, false)
        sut.allowGhostImage()

        // Act
        sut.turnFrontScreenFlashOn()

        // Assert
        assertEquals(Color.WHITE, draw().inside)
        sut.cameraInOperation(false)
        assertGhostShown()
    }

    @Test
    fun `a chosen image does not dim the front screen flash`() {
        // Arrange
        val file = folder.newFile("ghost.png")
        file.outputStream().use { image().compress(Bitmap.CompressFormat.PNG, 100, it) }
        chooseGhostImage("preference_ghost_image_selected", Uri.fromFile(file).toString())
        assertGhostShown()

        // Act
        sut.turnFrontScreenFlashOn()

        // Assert
        assertEquals(Color.WHITE, draw().inside)
        sut.cameraInOperation(false)
        assertGhostShown()
    }

    @Test
    fun `the photo that was just taken is shown on black, without the live preview around it`() {
        // Arrange
        chooseGhostImage("preference_ghost_image_off")
        sut.updateThumbnail(image(), false, false)

        // Act
        sut.showLastImage()

        // Assert
        val showingPhoto = draw()
        assertEquals(IMAGE_COLOR, showingPhoto.inside)
        assertEquals(Color.BLACK, showingPhoto.outside)
        sut.clearLastImage()
        assertOnlyPreviewShown()
    }

    private fun assertGhostShown() {
        val pixels = draw()
        assertNotEquals("no image", PREVIEW_COLOR, pixels.inside)
        assertNotEquals("the preview can't be seen through the image", IMAGE_COLOR, pixels.inside)
        assertEquals(PREVIEW_COLOR, pixels.outside)
    }

    private fun assertOnlyPreviewShown() = assertEquals(Pixels(PREVIEW_COLOR, PREVIEW_COLOR), draw())

    private fun chooseGhostImage(value: String, uri: String = "") {
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
            .putString(PreferenceKeys.GHOST_IMAGE_PREFERENCE_KEY, value)
            .putString(PreferenceKeys.GHOST_SELECTED_IMAGE_SAF_PREFERENCE_KEY, uri)
            .commit()
        sut.updateSettings()
    }

    /** Wider than the preview, so that there is space above and below it. */
    private fun image(): Bitmap =
        Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(IMAGE_COLOR) }

    /** The colour where the image goes, and the colour below it. */
    private data class Pixels(val inside: Int, val outside: Int)

    private fun draw(): Pixels {
        val screen = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888)
        screen.eraseColor(PREVIEW_COLOR)
        sut.onDrawPreview(Canvas(screen))
        return Pixels(inside = screen.getPixel(200, 250), outside = screen.getPixel(290, 330))
    }

    private companion object {
        const val PREVIEW_COLOR = Color.GREEN
        const val IMAGE_COLOR = Color.BLUE
    }
}
