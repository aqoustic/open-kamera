/*
 * OpenKamera - Modern Kotlin port of Open Camera
 *
 * Copyright (C) 2026 Ridhan Fadhilah
 * Licensed under the GNU General Public License v3.0 (GPLv3).
 */
package com.hightechif.openkamera.ui

import android.app.Activity
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The values that can be chosen with the wheels for manual exposure and white balance. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ManualSeekbarsTest {

    private val sut = ManualSeekbars()
    private lateinit var wheel: HorizontalWheelView

    @Before
    fun setUp() {
        wheel = HorizontalWheelView(Robolectric.buildActivity(Activity::class.java).get(), null)
    }

    @Test
    fun `the ISO wheel goes from the lowest to the highest ISO of the camera`() {
        // Act
        sut.setupISOWheel(wheel, 50, 3200, 100)

        // Assert
        assertEquals(50, sut.getISO(0))
        assertEquals(100, sut.getISO(wheel.progress))
        assertEquals(105, sut.getISO(wheel.progress + 1))
        assertEquals(3200, sut.getISO(wheel.max))
        assertEquals(listOf("50", "100", "300", "500", "1000", "3000"), wheel.labels())
    }

    @Test
    fun `the ISO wheel moves to the closest ISO it has`() {
        // Arrange
        sut.setupISOWheel(wheel, 50, 3200, 100)

        // Act
        sut.setISOWheelToClosest(wheel, 801)

        // Assert
        assertEquals(800, sut.getISO(wheel.progress))
    }

    @Test
    fun `the shutter speed wheel has finer steps than the slider had`() {
        // Act
        sut.setupShutterSpeedWheel(wheel, SECOND / 20000, 30 * SECOND, SECOND / 100) { "1/${SECOND / it}" }

        // Assert
        val times = (0..wheel.max).map { sut.getExposureTime(it) }
        assertEquals(SECOND / 20000, times.first())
        assertEquals(30 * SECOND, times.last())
        assertEquals(times.distinct().sorted(), times)
        assertEquals(SECOND / 100, sut.getExposureTime(wheel.progress))
        assertEquals(
            listOf(125, 100, 95, 90).map { SECOND / it },
            times.subList(wheel.progress - 1, wheel.progress + 3)
        )
    }

    @Test
    fun `the shutter speed wheel labels well-known shutter speeds`() {
        // Act
        sut.setupShutterSpeedWheel(wheel, SECOND / 10000, 30 * SECOND, SECOND) {
            if (it < SECOND) "1/${SECOND / it}" else "${it / SECOND}"
        }

        // Assert
        assertEquals(listOf("1/5000", "1/1000", "1/500", "1/100", "1/50", "1/10", "1", "5", "10", "20"), wheel.labels())
    }

    @Test
    fun `the white balance wheel has steps of 100 kelvin`() {
        // Act
        sut.setupWhiteBalanceWheel(wheel, 2000, 8050, 5020)

        // Assert
        assertEquals(5000, sut.getWhiteBalanceTemperature(wheel.progress))
        assertEquals(5100, sut.getWhiteBalanceTemperature(wheel.progress + 1))
        assertEquals(8050, sut.getWhiteBalanceTemperature(wheel.max))
        assertEquals(listOf("2500", "5000", "7500"), wheel.labels())
    }

    @Test
    fun `the exposure compensation wheel labels whole stops and both ends, and sticks at the whole stops`() {
        // Act: steps of a third, from -2 1/3 to 2
        ManualSeekbars.setupExposureCompensationWheel(wheel, -7, 6, 1, 1 / 3f) { "$it" }

        // Assert
        assertEquals(13, wheel.max)
        assertEquals(8, wheel.progress)
        assertEquals(listOf("-7", "-6", "-3", "0", "3", "6"), wheel.labels())
        assertEquals(listOf("-6", "-3", "0", "3"), wheel.snapValues.map { wheel.textValues[it] })
    }

    private fun HorizontalWheelView.labels() = bigTickValues.map { textValues[it] }

    private companion object {
        const val SECOND = 1_000_000_000L
    }
}
