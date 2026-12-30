/*
 * OpenKamera - Modern Kotlin port of Open Camera
 *
 * Original Java implementation: Copyright (C) 2013–2026 Mark Harman
 * Kotlin conversion & development: Copyright (C) 2026 Ridhan Fadhilah
 * Licensed under the GNU General Public License v3.0 (GPLv3).
 */
package com.hightechif.openkamera.ui

import android.util.Log
import android.widget.SeekBar
import com.hightechif.openkamera.utils.MyDebug
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.round

/** This contains functionality related to the seekbars and wheels for manual controls.
 */
class ManualSeekbars {
    /*public static long exponentialScaling(double frac, double min, double max) {
		// We use S(frac) = A * e^(s * frac)
		// We want S(0) = min, S(1) = max
		// So A = min
		// and Ae^s = max
		// => s = ln(max/min)
		double s = Math.log(max / min);
		return (long)(min * Math.exp(s * frac) + 0.5f); // add 0.5f so we round to nearest
	}

    private static double exponentialScalingInverse(double value, double min, double max) {
		double s = Math.log(max / min);
		return Math.log(value / min) / s;
	}

	public void setProgressSeekbarExponential(SeekBar seekBar, double minValue, double maxValue, double value) {
		seekBar.setMax(manualN);
		double frac = exponentialScalingInverse(value, minValue, maxValue);
		int newValue = (int)(frac*manualN + 0.5); // add 0.5 for rounding
		if( newValue < 0 )
			newValue = 0;
		else if( newValue > manualN )
			newValue = manualN;
		seekBar.setProgress(newValue);
	}*/
    private var seekbarValuesWhiteBalance: List<Long> = emptyList()
    private var seekbarValuesIso: List<Long> = emptyList()
    private var seekbarValuesShutterSpeed: List<Long> = emptyList()

    fun getWhiteBalanceTemperature(progress: Int): Int {
        return seekbarValuesWhiteBalance[progress].toInt()
    }

    fun getISO(progress: Int): Int {
        return seekbarValuesIso[progress].toInt()
    }

    fun getExposureTime(progress: Int): Long {
        return seekbarValuesShutterSpeed[progress]
    }

    fun setISOWheelToClosest(wheel: HorizontalWheelView, currentIso: Long) {
        wheel.progress = closestIndex(seekbarValuesIso, currentIso)
    }

    fun setupWhiteBalanceWheel(
        wheel: HorizontalWheelView,
        minWhiteBalance: Long,
        maxWhiteBalance: Long,
        currentWhiteBalance: Long
    ) {
        seekbarValuesWhiteBalance = (minWhiteBalance..<maxWhiteBalance step 100) + maxWhiteBalance
        wheel.setTickSpacing(2.0f)
        wheel.smallTickFreq = 4
        wheel.setValues(seekbarValuesWhiteBalance, { it % 2500 == 0L }, currentWhiteBalance)
    }

    fun setupISOWheel(wheel: HorizontalWheelView, minIso: Long, maxIso: Long, currentIso: Long) {
        seekbarValuesIso = listOf(minIso) + ISO_VALUES.filter { it > minIso && it < maxIso } + maxIso
        wheel.setTickSpacing(1.4f)
        wheel.smallTickFreq = 5
        val isLabelled = { iso: Long ->
            when (iso) {
                minIso -> iso % 50 == 0L
                maxIso -> iso % 5000 == 0L
                else -> iso in LABELLED_ISOS
            }
        }
        wheel.setValues(seekbarValuesIso, isLabelled, currentIso)
    }

    fun setupShutterSpeedWheel(
        wheel: HorizontalWheelView,
        minExposureTime: Long,
        maxExposureTime: Long,
        currentExposureTime: Long,
        text: (Long) -> String
    ) {
        val between = EXPOSURE_TIMES.filter { it > minExposureTime && it < maxExposureTime }
        seekbarValuesShutterSpeed = listOf(minExposureTime) + between + maxExposureTime
        wheel.setTickSpacing(4.0f)
        wheel.smallTickFreq = 2
        wheel.setValues(
            seekbarValuesShutterSpeed,
            { it in LABELLED_EXPOSURE_TIMES && it in between },
            currentExposureTime,
            text
        )
    }

    companion object {
        private const val TAG = "ManualSeekbars"

        // the number of values on the seekbar used for manual focus distance
        private const val MANUAL_N = 1000

        private val ISO_VALUES: List<Long> =
            (1L..<100) + (100L..<500 step 5) + (500L..<1000 step 10) + (1000L..<5000 step 50) + (5000L..<10000 step 100)
        private val LABELLED_ISOS = setOf<Long>(10, 30, 50, 100, 300, 500, 1000, 3000, 5000)

        private const val SECOND = 1000000000L

        // in nanoseconds
        // n.b., very long exposure times are not widely supported, but requested at https://sourceforge.net/p/OpenKamera/code/merge-requests/49/
        private val EXPOSURE_TIMES: List<Long> =
            ((10000 downTo 5500 step 500) + (5000 downTo 1250 step 250) + (1000 downTo 550 step 50) +
                    (500 downTo 125 step 25) + (100 downTo 55 step 5) + (50 downTo 15 step 5)).map { SECOND / it } +
                    (1..19).map { SECOND / 10 * it } +
                    ((2..19) + (20..<60 step 5) + (60..<180 step 15) + (180..<600 step 60) + (600..1200 step 120))
                        .map { SECOND * it }
        private val LABELLED_EXPOSURE_TIMES: Set<Long> =
            (listOf(5000, 1000, 500, 100, 50, 10, 1).map { SECOND / it } +
                    listOf(5, 10, 20, 60, 180, 600).map { SECOND * it }).toSet()

        /** Each value of the wheel is one step of exposure compensation, starting at [minExposure]. */
        fun setupExposureCompensationWheel(
            wheel: HorizontalWheelView,
            minExposure: Int,
            maxExposure: Int,
            currentExposure: Int,
            exposureStep: Float,
            text: (Int) -> String
        ) {
            val exposures = minExposure..maxExposure
            val wholeStops = exposures.filter {
                val exposure = it * exposureStep
                abs(exposure - round(exposure)) < 1.0e-6f
            }
            wheel.textValues = exposures.map(text)
            wheel.bigTickValues = (wholeStops + minExposure + maxExposure).distinct().sorted().map { it - minExposure }
            wheel.snapValues = wholeStops.filter { it == 0 || (it != minExposure && it != maxExposure) }
                .map { it - minExposure }
            // the texts are 1/exposureStep ticks apart, and mustn't overlap when that is only a few ticks
            wheel.setTickSpacing(maxOf(7.0f, 40 * exposureStep))
            wheel.max = maxExposure - minExposure
            wheel.progress = currentExposure - minExposure
        }

        private fun HorizontalWheelView.setValues(
            values: List<Long>,
            isLabelled: (Long) -> Boolean,
            currentValue: Long,
            text: (Long) -> String = Long::toString
        ) {
            textValues = values.map(text)
            bigTickValues = values.indices.filter { isLabelled(values[it]) }
            max = values.size - 1
            progress = closestIndex(values, currentValue)
        }

        private fun closestIndex(values: List<Long>, value: Long): Int =
            values.indices.minBy { abs(values[it] - value) }

        fun seekbarScaling(frac: Double): Double {
            // For various seekbars, we want to use a non-linear scaling, so user has more control over smaller values
            return (100.0.pow(frac) - 1.0) / 99.0
        }

        private fun seekbarScalingInverse(scaling: Double): Double {
            return ln(99.0 * scaling + 1.0) / ln(100.0)
        }

        fun setProgressSeekbarScaled(
            seekBar: SeekBar,
            minValue: Double,
            maxValue: Double,
            value: Double
        ) {
            seekBar.max = MANUAL_N
            val scaling = (value - minValue) / (maxValue - minValue)
            val frac = seekbarScalingInverse(scaling)
            var newValue = (frac * MANUAL_N + 0.5).toInt() // add 0.5 for rounding
            if (newValue < 0) newValue = 0
            else if (newValue > MANUAL_N) newValue = MANUAL_N
            seekBar.progress = newValue
        }
    }
}
