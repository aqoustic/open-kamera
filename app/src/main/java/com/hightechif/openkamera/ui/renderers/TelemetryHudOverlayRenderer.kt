/*
 * OpenKamera - Modern Kotlin port of Open Camera
 *
 * Original Java implementation: Copyright (C) 2013–2026 Mark Harman
 * Kotlin conversion & development: Copyright (C) 2026 Ridhan Fadhilah
 * Licensed under the GNU General Public License v3.0 (GPLv3).
 */
package com.hightechif.openkamera.ui.renderers

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.location.Location
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import androidx.appcompat.content.res.AppCompatResources
import com.hightechif.openkamera.MyApplicationInterface.Alignment
import com.hightechif.openkamera.MyApplicationInterface.PhotoMode
import com.hightechif.openkamera.MyApplicationInterface.Shadow
import com.hightechif.openkamera.R
import com.hightechif.openkamera.cameracontroller.CameraController
import com.hightechif.openkamera.preferences.PreferenceKeys
import com.hightechif.openkamera.preview.ApplicationInterface
import com.hightechif.openkamera.preview.Preview
import com.hightechif.openkamera.sensors.LocationSupplier
import com.hightechif.openkamera.ui.renderers.RendererUtils.resetToOverlayStyle
import java.text.DateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.abs
import kotlin.math.max

/**
 * Renders on-screen telemetry metrics: battery bar, free storage space, ISO/shutter speed,
 * audio VU meter, system time, camera ID, histogram, and mode indicator badges.
 */
class TelemetryHudOverlayRenderer(
    private val context: Context,
    private val applicationInterface: ApplicationInterface
) : OverlayRenderer {

    private val p = RendererUtils.overlayPaint()
    private val iconDest = Rect()
    private val path = Path()

    // Free memory executor
    private val freeMemoryExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var freeMemoryFuture: Future<*>? = null
    private var lastFreeMemoryTime: Long = 0
    private var freeMemoryGb = -1.0f
    private var freeMemoryGbString = ""
    private var textBoundsFreeMemory: Rect? = null

    // Time & Camera ID
    private var dateFormatTimeInstance: DateFormat? = null
    private var calendar: Calendar? = null
    private var currentTimeString: String? = null
    private var lastCurrentTimeTime: Long = 0
    private var textBoundsTime: Rect? = null
    private var cameraIdString: String = ""
    private var lastCameraIdTime: Long = 0
    private var textBoundsCameraId: Rect? = null

    // ISO & Exposure
    private var isoExposureString = ""
    private var lastIsoExposureTime: Long = 0
    private var isScanning = false
    private var aeStartedScanningMs: Long = -1
    private val yboundsText: String = context.resources.getString(R.string.zoom) +
            context.resources.getString(R.string.angle) +
            context.resources.getString(R.string.direction)

    // Extra OSD lines (e.g., underwater housing)
    private var varOSDLine1 = ""
    private var varOSDLine2 = ""

    // Flash indicator
    private var needFlashIndicator = false
    private var lastNeedFlashIndicatorTime: Long = 0
    private var needsFlashTime: Long = -1

    // Cached bitmaps
    private var locationBitmap: Bitmap? =
        BitmapFactory.decodeResource(context.resources, R.drawable.ic_gps_fixed_white_48dp)
    private var locationOffBitmap: Bitmap? =
        BitmapFactory.decodeResource(context.resources, R.drawable.ic_gps_off_white_48dp)
    private var rawJpegBitmap: Bitmap? =
        BitmapFactory.decodeResource(context.resources, R.drawable.raw_icon)
    private var rawOnlyBitmap: Bitmap? =
        BitmapFactory.decodeResource(context.resources, R.drawable.raw_only_icon)
    private var autoStabiliseBitmap: Bitmap? =
        BitmapFactory.decodeResource(context.resources, R.drawable.auto_stabilise_icon)
    private var droBitmap: Bitmap? =
        BitmapFactory.decodeResource(context.resources, R.drawable.dro_icon)
    private var hdrBitmap: Bitmap? =
        BitmapFactory.decodeResource(context.resources, R.drawable.ic_hdr_on_white_48dp)
    private var panoramaBitmap: Bitmap? = BitmapFactory.decodeResource(
        context.resources,
        R.drawable.baseline_panorama_horizontal_white_48
    )
    private var expoBitmap: Bitmap? =
        BitmapFactory.decodeResource(context.resources, R.drawable.expo_icon)
    private var burstBitmap: Bitmap? =
        BitmapFactory.decodeResource(context.resources, R.drawable.ic_burst_mode_white_48dp)
    private var nrBitmap: Bitmap? =
        BitmapFactory.decodeResource(context.resources, R.drawable.nr_icon)
    private var xNightBitmap: Bitmap? =
        BitmapFactory.decodeResource(context.resources, R.drawable.baseline_bedtime_white_48)
    private var xBokehBitmap: Bitmap? =
        BitmapFactory.decodeResource(context.resources, R.drawable.baseline_portrait_white_48)
    private var xBeautyBitmap: Bitmap? = BitmapFactory.decodeResource(
        context.resources,
        R.drawable.baseline_face_retouching_natural_white_48
    )
    private var photostampBitmap: Bitmap? =
        BitmapFactory.decodeResource(context.resources, R.drawable.ic_text_format_white_48dp)
    private var flashBitmap: Bitmap? =
        BitmapFactory.decodeResource(context.resources, R.drawable.flash_on)
    private var faceDetectionBitmap: Bitmap? =
        BitmapFactory.decodeResource(context.resources, R.drawable.ic_face_white_48dp)
    private var audioDisabledBitmap: Bitmap? =
        BitmapFactory.decodeResource(context.resources, R.drawable.ic_mic_off_white_48dp)
    private var highSpeedFpsBitmap: Bitmap? =
        BitmapFactory.decodeResource(context.resources, R.drawable.ic_slow_motion_video_white_48dp)
    private var slowMotionBitmap: Bitmap? =
        BitmapFactory.decodeResource(context.resources, R.drawable.ic_slow_motion_video_white_48dp)
    private var timeLapseBitmap: Bitmap? =
        BitmapFactory.decodeResource(context.resources, R.drawable.ic_timelapse_white_48dp)

    private val preShotsDrawable by lazy {
        AppCompatResources.getDrawable(context, R.drawable.motion_photos_on_48px)
    }

    private val lowLightColorFilter =
        PorterDuffColorFilter(Color.rgb(255, 235, 59), PorterDuff.Mode.SRC_IN) // Yellow 500

    private val locationInfo = LocationSupplier.LocationInfo()

    // Battery
    private val batteryIfilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
    private var hasBatteryFrac = false
    private var batteryFrac = 0.0f
    private var lastBatteryTime: Long = 0

    private val freeMemoryRunnable = Runnable {
        val freeMb: Long =
            (applicationInterface as? com.hightechif.openkamera.MyApplicationInterface)?.storageUtils?.freeMemory()
                ?: -1L
        val hasNewFreeMemory = freeMb >= 0
        val newFreeMemoryGb = if (hasNewFreeMemory) freeMb / 1024.0f else -1.0f
        Handler(Looper.getMainLooper()).post {
            freeMemoryFuture = null
            if (hasNewFreeMemory) {
                freeMemoryGb = newFreeMemoryGb
                freeMemoryGbString = String.format(
                    Locale.getDefault(),
                    "%.2f",
                    freeMemoryGb
                ) + context.resources.getString(R.string.gb_abbreviation)
            }
        }
    }

    fun setExtraOSDValues(line1: String, line2: String) {
        varOSDLine1 = line1
        varOSDLine2 = line2
    }

    override fun updateSettings() {
        dateFormatTimeInstance = DateFormat.getTimeInstance()
        textBoundsTime = null
        textBoundsCameraId = null
        textBoundsFreeMemory = null
    }

    override fun draw(canvas: Canvas, context: DrawPreviewContext, timeMs: Long) {
        val preview: Preview = context.preview
        val cameraController: CameraController? = preview.cameraController
        val uiRotation: Int = preview.uIRotation
        val sharedPreferences = context.sharedPreferences

        val showBatteryPref =
            context.hudOverlayState.showBattery || sharedPreferences.getBoolean(PreferenceKeys.SHOW_BATTERY_PREFERENCE_KEY, true)
        val showTimePref =
            context.hudOverlayState.showTime || sharedPreferences.getBoolean(PreferenceKeys.SHOW_TIME_PREFERENCE_KEY, false)
        val showCameraIdPref =
            context.hudOverlayState.showCameraId || sharedPreferences.getBoolean(PreferenceKeys.SHOW_CAMERA_ID_PREFERENCE_KEY, false)
        val showFreeMemoryPref =
            context.hudOverlayState.showFreeMemory || sharedPreferences.getBoolean(PreferenceKeys.SHOW_FREE_MEMORY_PREFERENCE_KEY, false)
        val showIsoPref =
            context.hudOverlayState.showIso || sharedPreferences.getBoolean(PreferenceKeys.SHOW_ISO_PREFERENCE_KEY, false)
        val storeLocationPref =
            sharedPreferences.getBoolean(PreferenceKeys.LOCATION_PREFERENCE_KEY, false)

        p.resetToOverlayStyle()
        p.textSize = 16 * context.scaleFont + 0.5f
        p.textAlign = Paint.Align.LEFT

        var topX = context.infoStartX
        val topY = context.infoStartY
        val bottomY = context.infoBottomY

        var batteryX = topX
        var batteryY = topY + (5 * context.scaleDp + 0.5f).toInt()
        val batteryWidth = (5 * context.scaleDp + 0.5f).toInt()
        val batteryHeight = 4 * batteryWidth
        if (uiRotation == 90 || uiRotation == 270) {
            val diff = canvas.width - canvas.height
            batteryX += diff / 2
            batteryY -= diff / 2
        }
        if (context.deviceUiRotation == 90) {
            batteryY = canvas.height - batteryY - batteryHeight
        }
        if (context.deviceUiRotation == 180) {
            batteryX = canvas.width - batteryX - batteryWidth
        }
        if (showBatteryPref) {
            if (!this.hasBatteryFrac || timeMs > this.lastBatteryTime + 60000) {
                try {
                    val batteryStatus: Intent? =
                        context.mainActivity.registerReceiver(null, batteryIfilter)
                    if (batteryStatus != null) {
                        val batteryLevel = batteryStatus.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                        val batteryScale = batteryStatus.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                        if (batteryLevel != -1 && batteryScale > 0) {
                            hasBatteryFrac = true
                            batteryFrac = batteryLevel / batteryScale.toFloat()
                        }
                    }
                } catch (_: Exception) {
                }
                lastBatteryTime = timeMs
            }
            var drawBattery = true
            if (batteryFrac <= 0.05f) {
                drawBattery = (((timeMs / 1000)) % 2) == 0L
            }
            if (drawBattery) {
                p.color = if (batteryFrac > 0.15f) Color.rgb(37, 155, 36) else Color.rgb(
                    244,
                    67,
                    54
                )
                p.style = Paint.Style.FILL
                canvas.drawRect(
                    batteryX.toFloat(),
                    batteryY + (1.0f - batteryFrac) * (batteryHeight - 2),
                    (batteryX + batteryWidth).toFloat(),
                    (batteryY + batteryHeight).toFloat(),
                    p
                )
                if (batteryFrac < 1.0f) {
                    p.color = Color.BLACK
                    p.alpha = 64
                    canvas.drawRect(
                        batteryX.toFloat(),
                        batteryY.toFloat(),
                        (batteryX + batteryWidth).toFloat(),
                        batteryY + (1.0f - batteryFrac) * (batteryHeight - 2),
                        p
                    )
                    p.alpha = 255
                }
            }
            topX += (10 * context.scaleDp + 0.5f).toInt()
        }

        var locationX = topX
        var locationY = topY
        val gapX = (8 * context.scaleFont + 0.5f).toInt()
        val gapY = (0 * context.scaleFont + 0.5f).toInt()
        val iconGapY = (2 * context.scaleDp + 0.5f).toInt()

        if (uiRotation == 90 || uiRotation == 270) {
            val diff = canvas.width - canvas.height
            locationX += diff / 2
            locationY -= diff / 2
        }
        if (context.deviceUiRotation == 90) {
            locationY = canvas.height - locationY - (20 * context.scaleFont + 0.5f).toInt()
        }
        var alignRight = false
        if (context.deviceUiRotation == 180) {
            locationX = canvas.width - locationX
            p.textAlign = Paint.Align.RIGHT
            alignRight = true
        }

        var firstLineHeight = 0
        var firstLineXshift = 0

        if (showTimePref) {
            if (currentTimeString == null || timeMs / 1000 > lastCurrentTimeTime / 1000) {
                if (calendar == null) calendar = Calendar.getInstance()
                else calendar!!.timeInMillis = timeMs

                if (dateFormatTimeInstance == null) dateFormatTimeInstance =
                    DateFormat.getTimeInstance()
                currentTimeString = dateFormatTimeInstance!!.format(calendar!!.time)
                lastCurrentTimeTime = timeMs
            }

            if (textBoundsTime == null) {
                textBoundsTime = Rect()
                val cal = Calendar.getInstance()
                cal[100, 0, 1, 10, 59] = 59
                val boundsTimeString = dateFormatTimeInstance!!.format(cal.time)
                p.getTextBounds(boundsTimeString, 0, boundsTimeString.length, textBoundsTime)
            }
            firstLineXshift += textBoundsTime!!.width() + gapX
            var height: Int = context.applicationInterface.drawTextWithBackground(
                canvas,
                p,
                currentTimeString!!,
                Color.WHITE,
                Color.BLACK,
                locationX,
                locationY,
                Alignment.ALIGNMENT_TOP,
                null,
                Shadow.SHADOW_OUTLINE,
                textBoundsTime
            )
            height += gapY
            firstLineHeight = max(firstLineHeight.toDouble(), height.toDouble()).toInt()
        }

        if (showCameraIdPref && cameraController != null) {
            if (cameraIdString.isEmpty() || timeMs > lastCameraIdTime + 10000) {
                cameraIdString =
                    context.mainActivity.resources.getString(R.string.camera_id) + ":" + preview.cameraId
                lastCameraIdTime = timeMs
            }
            if (textBoundsCameraId == null) {
                textBoundsCameraId = Rect()
                p.getTextBounds(cameraIdString, 0, cameraIdString.length, textBoundsCameraId)
            }
            val xpos = if (alignRight) locationX - firstLineXshift else locationX + firstLineXshift
            var height: Int = context.applicationInterface.drawTextWithBackground(
                canvas,
                p,
                cameraIdString,
                Color.WHITE,
                Color.BLACK,
                xpos,
                locationY,
                Alignment.ALIGNMENT_TOP,
                null,
                Shadow.SHADOW_OUTLINE,
                textBoundsCameraId
            )
            height += gapY
            firstLineHeight = max(firstLineHeight.toDouble(), height.toDouble()).toInt()
        }

        if (context.deviceUiRotation == 90) {
            locationY -= firstLineHeight
        } else {
            locationY += firstLineHeight
        }

        if (cameraController != null && showFreeMemoryPref) {
            if ((lastFreeMemoryTime == 0L || timeMs > lastFreeMemoryTime + 10000) && freeMemoryFuture == null) {
                freeMemoryFuture = freeMemoryExecutor.submit(freeMemoryRunnable)
                lastFreeMemoryTime = timeMs
            }
            if (freeMemoryGb >= 0.0f && freeMemoryGbString.isNotEmpty()) {
                if (textBoundsFreeMemory == null) {
                    textBoundsFreeMemory = Rect()
                    p.getTextBounds(
                        freeMemoryGbString,
                        0,
                        freeMemoryGbString.length,
                        textBoundsFreeMemory
                    )
                }
                var height: Int = context.applicationInterface.drawTextWithBackground(
                    canvas,
                    p,
                    freeMemoryGbString,
                    Color.WHITE,
                    Color.BLACK,
                    locationX,
                    locationY,
                    Alignment.ALIGNMENT_TOP,
                    null,
                    Shadow.SHADOW_OUTLINE,
                    textBoundsFreeMemory
                )
                height += gapY
                if (context.deviceUiRotation == 90) {
                    locationY -= height
                } else {
                    locationY += height
                }
            }
        }

        // Lower left corner extra telemetry
        val yOffset = (27 * context.scaleFont + 0.5f).toInt()
        p.textSize = 24 * context.scaleFont + 0.5f
        if (varOSDLine1.isNotEmpty()) {
            context.applicationInterface.drawTextWithBackground(
                canvas,
                p,
                varOSDLine1,
                Color.WHITE,
                Color.BLACK,
                locationX,
                bottomY - yOffset,
                Alignment.ALIGNMENT_BOTTOM,
                null,
                Shadow.SHADOW_OUTLINE
            )
        }
        if (varOSDLine2.isNotEmpty()) {
            context.applicationInterface.drawTextWithBackground(
                canvas,
                p,
                varOSDLine2,
                Color.WHITE,
                Color.BLACK,
                locationX,
                bottomY,
                Alignment.ALIGNMENT_BOTTOM,
                null,
                Shadow.SHADOW_OUTLINE
            )
        }
        p.textSize = 16 * context.scaleFont + 0.5f

        if (cameraController != null && showIsoPref) {
            if (isoExposureString.isEmpty() || timeMs > lastIsoExposureTime + 500) {
                isoExposureString = ""
                if (cameraController.captureResultHasIso()) {
                    val iso: Int = cameraController.captureResultIso()
                    if (isoExposureString.isNotEmpty()) isoExposureString += " "
                    isoExposureString += preview.getISOString(iso)
                }
                if (cameraController.captureResultHasExposureTime()) {
                    val exposureTime: Long = cameraController.captureResultExposureTime()
                    if (isoExposureString.isNotEmpty()) isoExposureString += " "
                    isoExposureString += preview.getExposureTimeString(exposureTime, true)
                }
                if (preview.isVideoRecording && cameraController.captureResultHasFrameDuration()) {
                    val frameDuration: Long = cameraController.captureResultFrameDuration()
                    if (isoExposureString.isNotEmpty()) isoExposureString += " "
                    isoExposureString += preview.getFrameDurationString(frameDuration)
                }

                isScanning = false
                if (cameraController.captureResultIsAEScanning()) {
                    val value = sharedPreferences.getString(
                        PreferenceKeys.ISO_PREFERENCE_KEY,
                        CameraController.ISO_DEFAULT
                    )
                    if (value == "auto") {
                        isScanning = true
                    }
                }
                lastIsoExposureTime = timeMs
            }

            if (isoExposureString.isNotEmpty()) {
                var textColor = Color.rgb(255, 235, 59)
                if (isScanning) {
                    if (aeStartedScanningMs == -1L) {
                        aeStartedScanningMs = timeMs
                    } else if (timeMs - aeStartedScanningMs > 500) {
                        textColor = Color.rgb(244, 67, 54)
                    }
                } else {
                    aeStartedScanningMs = -1
                }
                var height: Int = context.applicationInterface.drawTextWithBackground(
                    canvas,
                    p,
                    isoExposureString,
                    textColor,
                    Color.BLACK,
                    locationX,
                    locationY,
                    Alignment.ALIGNMENT_TOP,
                    yboundsText,
                    Shadow.SHADOW_OUTLINE
                )
                height += gapY
                if (context.deviceUiRotation == 90) {
                    locationY -= height
                } else {
                    locationY += height
                }
            }
        }

        // Draw HUD status icons
        val flashPadding = (1 * context.scaleFont + 0.5f).toInt()
        if (cameraController != null) {
            var locationX2 = locationX - flashPadding
            val iconSize = (16 * context.scaleDp + 0.5f).toInt()
            if (context.deviceUiRotation == 180) {
                locationX2 = locationX - iconSize + flashPadding
            }

            val iconStep = if (context.deviceUiRotation == 180) -(iconSize + flashPadding) else iconSize + flashPadding

            if (storeLocationPref) {
                drawIconBackground(canvas, locationX2, locationY, iconSize)

                val location: Location? = context.applicationInterface.getLocation(locationInfo)
                if (location != null && locationBitmap != null) {
                    canvas.drawBitmap(locationBitmap!!, null, iconDest, p)
                    val locationRadius = iconSize / 10
                    val indicatorX = locationX2 + iconSize - (locationRadius * 1.5).toInt()
                    val indicatorY = locationY + (locationRadius * 1.5).toInt()
                    p.color = if (locationInfo.locationWasCached()) {
                        Color.rgb(127, 127, 127)
                    } else if (location.accuracy < 25.01f) {
                        Color.rgb(37, 155, 36)
                    } else {
                        Color.rgb(255, 235, 59)
                    }
                    canvas.drawCircle(
                        indicatorX.toFloat(),
                        indicatorY.toFloat(),
                        locationRadius.toFloat(),
                        p
                    )
                } else if (locationOffBitmap != null) {
                    canvas.drawBitmap(locationOffBitmap!!, null, iconDest, p)
                }

                locationX2 += iconStep
            }

            val statusIcons = context.statusIcons
            val isVideo = context.applicationInterface.isVideoPref()

            // RAW can be enabled, even if it isn't available for this camera (e.g., user enables RAW for back camera, but then
            // switches to front camera which doesn't support it)
            val isRaw = statusIcons.isRaw && preview.supportsRaw()
            if (isRaw) {
                drawIcon(canvas, if (statusIcons.isRawOnly) rawOnlyBitmap else rawJpegBitmap, locationX2, locationY, iconSize)
                locationX2 += iconStep
            }

            if (statusIcons.isFaceDetection && preview.supportsFaceDetection()) {
                drawIcon(canvas, faceDetectionBitmap, locationX2, locationY, iconSize)
                locationX2 += iconStep
            }

            if (statusIcons.isAutoStabilise && preview.hasLevelAngleStable()) { // auto-level is supported for photos taken in video mode
                drawIcon(canvas, autoStabiliseBitmap, locationX2, locationY, iconSize)
                locationX2 += iconStep
            }

            val photoModeBitmap = if (isVideo) null else photoModeBitmap(statusIcons.photoMode) // these photo modes not supported for video mode
            if (photoModeBitmap != null) {
                val isLowLight = statusIcons.photoMode == PhotoMode.NoiseReduction &&
                        context.applicationInterface.getNRModePref() == ApplicationInterface.NRModePref.NRMODE_LOW_LIGHT
                if (isLowLight) p.colorFilter = lowLightColorFilter
                drawIcon(canvas, photoModeBitmap, locationX2, locationY, iconSize)
                p.colorFilter = null
                locationX2 += iconStep
            }

            // photo-stamp is supported for photos taken in video mode
            // but it isn't supported in RAW-only mode
            if (statusIcons.hasPhotoStamp && !(isRaw && statusIcons.isRawOnly)) {
                drawIcon(canvas, photostampBitmap, locationX2, locationY, iconSize)
                locationX2 += iconStep
            }

            if (!statusIcons.isAudioEnabled && isVideo) {
                drawIcon(canvas, audioDisabledBitmap, locationX2, locationY, iconSize)
                locationX2 += iconStep
            }

            // icons for slow motion, time lapse or high speed video
            if (abs(statusIcons.captureRateFactor - 1.0f) > 1.0e-5 && isVideo) {
                drawIcon(canvas, if (statusIcons.captureRateFactor < 1.0f) slowMotionBitmap else timeLapseBitmap, locationX2, locationY, iconSize)
                locationX2 += iconStep
            } else if (statusIcons.isHighSpeed && isVideo) {
                drawIcon(canvas, highSpeedFpsBitmap, locationX2, locationY, iconSize)
                locationX2 += iconStep
            }

            if (statusIcons.isPreShots) {
                drawIconBackground(canvas, locationX2, locationY, iconSize)
                preShotsDrawable?.bounds = iconDest
                preShotsDrawable?.draw(canvas)
                locationX2 += iconStep
            }

            if (timeMs > lastNeedFlashIndicatorTime + 100) {
                val flashValue = preview.currentFlashValue
                // note, flash_frontscreen_auto not yet supported for the flash symbol (as needsFlash() only returns info on the built-in actual flash, not frontscreen flash)
                // and the flash indicator is not supported for photos taken in video mode
                needFlashIndicator = flashValue != null && !isVideo &&
                        (flashValue == "flash_on" ||
                                ((flashValue == "flash_auto" || flashValue == "flash_red_eye") && cameraController.needsFlash()) ||
                                cameraController.needsFrontScreenFlash())
                lastNeedFlashIndicatorTime = timeMs
            }
            if (!needFlashIndicator) {
                needsFlashTime = -1
            } else if (needsFlashTime == -1L) {
                needsFlashTime = timeMs
            } else {
                val alpha = ((timeMs - needsFlashTime) / FLASH_ICON_FADE_MS).coerceAtMost(1.0f)
                drawIcon(canvas, flashBitmap, locationX2, locationY, iconSize, alpha)
            }

            if (context.deviceUiRotation == 90) {
                locationY -= iconGapY
            } else {
                locationY += iconSize + iconGapY
            }
            context.belowInfoX = locationX
            context.belowInfoY = locationY
        }
    }

    /** Draws the dark square behind an icon, and sets iconDest to it. */
    private fun drawIconBackground(canvas: Canvas, x: Int, y: Int, size: Int, alpha: Float = 1.0f) {
        iconDest[x, y, x + size] = y + size
        p.style = Paint.Style.FILL
        p.color = Color.BLACK
        p.alpha = (64 * alpha).toInt()
        canvas.drawRect(iconDest, p)
        p.alpha = 255
    }

    private fun drawIcon(canvas: Canvas, bitmap: Bitmap?, x: Int, y: Int, size: Int, alpha: Float = 1.0f) {
        drawIconBackground(canvas, x, y, size, alpha)
        if (bitmap != null) {
            p.alpha = (255 * alpha).toInt()
            canvas.drawBitmap(bitmap, null, iconDest, p)
            p.alpha = 255
        }
    }

    /** The icon for a photo mode, or null if it has none. */
    private fun photoModeBitmap(photoMode: PhotoMode): Bitmap? = when (photoMode) {
        PhotoMode.DRO -> droBitmap
        PhotoMode.HDR -> hdrBitmap
        PhotoMode.Panorama -> panoramaBitmap
        PhotoMode.ExpoBracketing -> expoBitmap
        PhotoMode.FastBurst -> burstBitmap
        PhotoMode.NoiseReduction -> nrBitmap
        PhotoMode.XNight -> xNightBitmap
        PhotoMode.XBokeh -> xBokehBitmap
        PhotoMode.XBeauty -> xBeautyBitmap
        else -> null
    }

    override fun onDestroy() {
        freeMemoryExecutor.shutdown()
        locationBitmap?.recycle()
        locationOffBitmap?.recycle()
        rawJpegBitmap?.recycle()
        rawOnlyBitmap?.recycle()
        autoStabiliseBitmap?.recycle()
        droBitmap?.recycle()
        hdrBitmap?.recycle()
        panoramaBitmap?.recycle()
        expoBitmap?.recycle()
        burstBitmap?.recycle()
        nrBitmap?.recycle()
        xNightBitmap?.recycle()
        xBokehBitmap?.recycle()
        xBeautyBitmap?.recycle()
        photostampBitmap?.recycle()
        flashBitmap?.recycle()
        faceDetectionBitmap?.recycle()
        audioDisabledBitmap?.recycle()
        highSpeedFpsBitmap?.recycle()
        slowMotionBitmap?.recycle()
        timeLapseBitmap?.recycle()
    }

    private companion object {
        const val FLASH_ICON_FADE_MS = 500.0f
    }
}
