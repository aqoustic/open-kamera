/*
 * OpenKamera - Modern Kotlin port of Open Camera
 *
 * Copyright (C) 2026 Ridhan Fadhilah
 * Licensed under the GNU General Public License v3.0 (GPLv3).
 */
package com.hightechif.openkamera

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import android.provider.MediaStore
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.Date
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Another app opened OpenKamera to take a photo for it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImageCaptureIntentTest {

    private val photo = ByteArray(64) { it.toByte() }

    @Test
    fun `the app stays responsive while the photo is saved for the other app and closes when it is done`() {
        // Arrange: a slow place to save to
        val uri = Uri.parse("content://other.app/photo.jpg")
        val storageReady = CountDownLatch(1)
        val saved = ByteArrayOutputStream()
        val slowStream = object : java.io.OutputStream() {
            override fun write(b: Int) {
                storageReady.await(2, TimeUnit.SECONDS)
                saved.write(b)
            }
        }
        val activity = openedByOtherApp(uri)
        shadowOf(activity.contentResolver).registerOutputStream(uri, slowStream)

        // Act
        activity.applicationInterface.onPictureTaken(photo, Date(0))
        val savedAtReturn = saved.size()
        val finishingAtReturn = activity.isFinishing
        storageReady.countDown()
        waitUntilFinishing(activity)

        // Assert
        assertEquals("the UI thread waited for the photo to be saved", 0, savedAtReturn)
        assertFalse(finishingAtReturn)
        assertTrue(activity.isFinishing)
        assertEquals(Activity.RESULT_OK, shadowOf(activity).resultCode)
        assertEquals(photo.toList(), saved.toByteArray().toList())
    }

    @Test
    fun `the other app gets a small usable photo when it gave no place to save to`() {
        // Arrange
        val activity = openedByOtherApp(uri = null)

        // Act
        activity.applicationInterface.onPictureTaken(photo, Date(0))
        val finishingAtReturn = activity.isFinishing
        waitUntilFinishing(activity)

        // Assert
        assertFalse("the photo was made on the UI thread", finishingAtReturn)
        assertTrue(activity.isFinishing)
        assertEquals(Activity.RESULT_OK, shadowOf(activity).resultCode)
        @Suppress("DEPRECATION")
        val bitmap = shadowOf(activity).resultIntent.getParcelableExtra<Bitmap>("data")!!
        assertFalse("the photo was recycled before the other app got it", bitmap.isRecycled)
    }

    private fun openedByOtherApp(uri: Uri?): MainActivity {
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        if (uri != null) intent.putExtra(MediaStore.EXTRA_OUTPUT, uri)
        val activity = Robolectric.buildActivity(MainActivity::class.java, intent).create().get()
        activity.preview.cameraController = mockk(relaxed = true)
        return activity
    }

    private fun waitUntilFinishing(activity: MainActivity) {
        activity.applicationInterface.imageSaver.waitUntilDone()
        shadowOf(Looper.getMainLooper()).idle()
    }
}
