# Module 03 — Lesson 01: Photo Capture Pipeline

> **Module:** 03 — Photography | **Level:** Intermediate | **Prerequisite:** [Module 02 — Preview](../module-02-preview/)

---

## High-Level Overview

Taking a still photo with Android Camera2 is significantly more intricate than calling `takePicture()` in Camera1. Camera2 treats the camera as a high-speed pipeline processing continuous stream requests.

Capturing a high-quality still picture involves three distinct phases:
1. **Precapture**: Lock exposure (AE), focus (AF), and white balance (AWB) while ensuring proper scene illumination (flash metering).
2. **Still Capture**: Dispatch high-resolution still capture requests (`TEMPLATE_STILL_CAPTURE`, or `TEMPLATE_MANUAL` for a manual ISO) to the `CameraCaptureSession`.
3. **Post-Capture Restore**: Unlock AE/AF locks and restore the repeating preview request (`TEMPLATE_PREVIEW`) to ready the camera for subsequent operations.

```
       User Taps Shutter
              │
              ▼
   CameraUiEvent.OnShutterClicked
              │
              ▼
        CameraViewModel  (owns intent)
              │  CameraCommand.TakePicture
              ▼
   MainActivity → legacy takePicture()  (executes)
              │
              ▼
┌───────────────────────────────┐
│     1. Precapture Phase       │
│  - Check flash / torch mode   │
│  - Trigger AE precapture      │
│  - Wait for AE/AF converge    │
└─────────────┬─────────────────┘
              │
              ▼
┌───────────────────────────────┐
│     2. Still Capture Phase    │
│  - Build STILL_CAPTURE req    │
│  - Target ImageReader surface │
│  - Dispatch capture / burst   │
└─────────────┬─────────────────┘
              │
              ▼
┌───────────────────────────────┐
│  3. Post-Capture Restore      │
│  - Cancel AF trigger          │
│  - Restore repeating preview  │
│  - Unlock AF/AE if required   │
└───────────────────────────────┘
```

---

## CaptureRequest Templates

Camera2 provides predefined templates via `CameraDevice.createCaptureRequest(templateType)`:

| Template | Typical Usage | Characteristics |
|---|---|---|
| `TEMPLATE_PREVIEW` | Live preview viewfinder | Prioritizes frame rate (e.g. 30fps) over maximum image quality. Minor post-processing. |
| `TEMPLATE_STILL_CAPTURE` | Photo capture | Prioritizes image quality (noise reduction, edge enhancement) over processing speed and frame rate. |
| `TEMPLATE_MANUAL` | Photos with manual exposure | Automatic control is off, so the request's own ISO and exposure time are used. |
| `TEMPLATE_RECORD` | Video recording | Stable frame rate with video stabilization enabled. |

When transitioning from preview to still capture, the request switches from `TEMPLATE_PREVIEW` to `TEMPLATE_STILL_CAPTURE`. With a manual ISO, OpenKamera uses `TEMPLATE_MANUAL` instead, because the Pixel 6 Pro otherwise ignores a manual exposure that is longer than the preview's.

---

## The Photo Pipeline State Machine

The work is split between two classes. [`Camera2PhotoPipeline.kt`](../../app/src/main/java/com/hightechif/openkamera/cameracontroller/Camera2PhotoPipeline.kt) decides which route a photo takes. [`CameraController2.kt`](../../app/src/main/java/com/hightechif/openkamera/cameracontroller/CameraController2.kt) holds the state, checks each capture result, and sends the requests.

The states are:
- **`STATE_NORMAL`**: Streaming live preview frames.
- **`STATE_WAITING_AUTOFOCUS`**: Waiting for auto-focus to finish. `Preview` starts this before it asks for the photo.
- **`STATE_WAITING_PRECAPTURE_START`** / **`STATE_WAITING_PRECAPTURE_DONE`**: Waiting for the auto-exposure precapture sequence to start, then to finish.
- **`STATE_WAITING_FAKE_PRECAPTURE_START`** / **`STATE_WAITING_FAKE_PRECAPTURE_DONE`**: Waiting for torch flash to warm up and AE to adapt on devices where standard precapture is unsupported or problematic.

```
[STATE_NORMAL]
     │
     │ user taps shutter
     ▼
[Check Focus / Flash]
     │
     ├── Auto-Focus needed? ────────► [STATE_WAITING_AUTOFOCUS]
     │                                           │ (AF locked)
     │                                           ▼
     ├── Flash Precapture needed? ──► [STATE_WAITING_PRECAPTURE_START → _DONE]
     │                                           │ (AE converged)
     │                                           ▼
     └── Ready for Still Capture ───► [CaptureRequest dispatched]
                                                 │
                                                 ▼
                                     [Post-Capture Restore]
                                                 │
                                                 ▼
                                           [STATE_NORMAL]
```

---

## Code Reference & Implementation in OpenKamera

- [`Camera2PhotoPipeline.kt`](../../app/src/main/java/com/hightechif/openkamera/cameracontroller/Camera2PhotoPipeline.kt):
  - `initiate()`: Entry point when a photo is requested. It picks one of the three routes below.
- [`CameraController2.kt`](../../app/src/main/java/com/hightechif/openkamera/cameracontroller/CameraController2.kt):
  - `runPrecapture()`: Triggers AE metering before the still capture.
  - `runFakePrecapture()`: Turns on the torch or the screen instead.
  - `takePictureAfterPrecapture()`: Sends the still capture request to the camera hardware.

---

## Exercises & Next Steps

1. Review how `CaptureStateListener` allows the camera background thread to advance state without coupling directly to the UI thread.
2. Proceed to [Lesson 02 — Flash & Precapture](./02-flash-and-precapture.md) to dive deeper into flash trigger mechanics and fake precapture routines.
