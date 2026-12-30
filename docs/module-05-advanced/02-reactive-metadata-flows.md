# Module 05 — Lesson 02: Reactive Metadata Flows

> **Module:** 05 — Advanced | **Level:** Intermediate | **Prerequisite:** [Lesson 01 — Camera Engine Abstraction](./01-camera-engine-abstraction.md)

---

## From Framework Callbacks to Kotlin Flows

Camera2 delivers frame metadata through `CameraCaptureSession.CaptureCallback.onCaptureCompleted(session, request, result)`. 

In a typical 30 or 60 fps preview, this method is called 30 to 60 times per second on a background thread. Passing these raw `TotalCaptureResult` objects directly to UI views leads to thread-synchronization bottlenecks, GC pressure, and UI jank.

OpenKamera converts these high-frequency callback events into reactive Kotlin `StateFlow` and `SharedFlow` streams:

```
[Hardware HAL]
      │ 30-60 fps
      ▼
[CaptureCallback.onCaptureCompleted]
      │
      ▼
[Camera2StateCallbackDispatcher]
      │ Calls each registered listener
      ▼
[Camera2EngineBridge]
      │ Extracts telemetry (ISO, exposure time, aperture, focus distance)
      ├───────────────────────┬───────────────────────┐
      ▼                       ▼                       ▼
frameMetadataFlow       focusStateFlow          histogramFlow
 (StateFlow)             (StateFlow)             (SharedFlow)
```

---

## The Metadata Pipeline in OpenKamera

Key reactive streams include:
- **`frameMetadataFlow`**: Emits snapshots (`CameraFrameMetadata`) containing current sensor sensitivity (ISO), exposure duration, aperture, and focal distance.
- **`focusStateFlow`**: Emits changes in auto-focus status (`Idle`, `Scanning`, `Focused`, `Failed`, `Locked`).
- **`histogramFlow`**: Emits RGB and luminance arrays. These are only an *estimate* made from the ISO and color gains, not a count of real pixels. The histogram on screen doesn't use this flow.

> **Not connected to the UI yet:** nothing in the app collects these three flows today. The ISO, exposure time, focus brackets and histogram on screen come from `Preview` and `CameraController`. [Lesson 03](./03-overlay-and-hud-rendering.md) shows how they are drawn.

---

## ViewModel Consumption & Lifecycle Safety

In [`CameraViewModel.kt`](../../app/src/main/java/com/hightechif/openkamera/ui/CameraViewModel.kt), other flows are already collected and combined into one `CameraUiState`: zoom, exposure compensation, flash mode, grid, timer, sensor angles and the latest thumbnail. For example:

```kotlin
viewModelScope.launch {
    setZoomUseCase.currentZoomRatio.collectLatest { zoom ->
        _uiState.update { it.copy(zoomRatio = zoom) }
    }
}
```

`MainActivity` collects `uiState` inside `repeatOnLifecycle(STARTED)`, so the screen isn't updated while the app is in the background.

If you connect a flow that changes on every frame, such as `frameMetadataFlow`, slow it down first. For example, `.sample(100)` limits it to 10 updates a second.

---

## Commands vs. Effects, and Legacy Feedback

`CameraViewModel` exposes two one-shot streams, and the difference matters:

| Stream | Purpose | If nobody is collecting |
|---|---|---|
| `uiEffect` (`CameraUiEffect`) | Cosmetic feedback: toast, haptic, navigation | May be dropped |
| `cameraCommands` (`CameraCommand`) | Instructions that change camera state (`TakePicture`, `PauseResumeVideo`, `RemoteButton`) | Must **not** be replayed later |

Both use `replay = 0`. A shutter press while the Activity is stopped is dropped rather than firing a photo when the user returns. `MainActivity` collects `cameraCommands` inside `repeatOnLifecycle(STARTED)`.

State flows back the other way. Legacy callbacks in `MyApplicationInterface` (`onCaptureStarted`, `onPictureCompleted`, `startedVideo`, `stoppedVideo`, pause/resume) call `onLegacyCaptureStarted()`, `onLegacyVideoStarted()` and friends on the ViewModel. `captureState`, `isRecording` and `isVideoPaused` therefore reflect what the camera is really doing, and the UI keeps observing plain `StateFlow`s.

---

## Next Steps

Learn how the information on the preview is drawn in [Lesson 03 — Overlay & HUD Rendering](./03-overlay-and-hud-rendering.md).
