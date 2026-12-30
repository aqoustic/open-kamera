# Module 02 — Lesson 03: Coroutines for Camera Async Work

> **Module:** 02 — Preview | **Level:** Intermediate | **Prerequisite:** [Lesson 02 — Preview Lifecycle](./02-preview-lifecycle.md)

---

## The Problem with AsyncTask

Before Kotlin Coroutines became the standard, Android developers used `AsyncTask` to run work off the main thread. Camera apps were heavy users of it — opening a camera, closing it, and processing images are all blocking operations.

`AsyncTask` had serious problems that made it particularly dangerous for camera lifecycle:

**1. No built-in lifecycle awareness**

`AsyncTask` kept running even if the Activity was destroyed. A camera `open` started in `onResume()` could complete and try to update a destroyed Activity's views — causing a crash.

**2. Memory leaks**

`AsyncTask` holds an implicit reference to the enclosing class (typically the Activity). If the task outlives the Activity, the Activity's memory can't be garbage collected.

**3. Poorly defined cancellation**

Cancelling an `AsyncTask` only set a flag. The task had to cooperate by checking `isCancelled()` — there was no way to stop a task that was blocked waiting for the camera hardware.

**4. Deprecated in API 30**

Google deprecated `AsyncTask` in Android 11, acknowledging these problems. OpenKamera replaced all `AsyncTask` usage with structured Kotlin Coroutines.

---

## How Coroutines Solve These Problems

Kotlin Coroutines are **structured** — they run within a scope that has a defined lifetime. When the scope is cancelled, all coroutines inside it are cancelled automatically.

```
Activity/Fragment
      │
      └── lifecycleScope  (cancelled when Activity destroys)
              │
              └── launch {
                      // camera open work here
                      // automatically cancelled when Activity dies
                  }
```

For OpenKamera's camera preview, the scope is `previewLifecycleScope` in [`Preview.kt`](../../app/src/main/java/com/hightechif/openkamera/preview/Preview.kt). It isn't tied to the Activity automatically. `Preview` keeps the running jobs (`openCameraJob`, `closeCameraJob`) and cancels or waits for them in `onPause()` and `onDestroy()`.

---

## The Dispatcher Pattern

Coroutines run on **Dispatchers** — thread pool configurations for different types of work:

| Dispatcher | Thread | Use for |
|---|---|---|
| `Dispatchers.Main` | UI thread | View updates, state flows |
| `Dispatchers.IO` | Background thread pool | Blocking I/O (camera open/close, file operations) |
| `Dispatchers.Default` | CPU thread pool | Heavy computation (image processing) |

Camera operations are blocking I/O, so they use `Dispatchers.IO`:

```kotlin
// From Preview.openCamera() — simplified
openCameraJob = previewLifecycleScope.launch {
    withContext(Dispatchers.IO) {
        controller = openCameraCore(cameraId, cameraIdSPhysical)  // blocking — waits for HAL
    }
    // Back on the main thread automatically
    cameraController = controller
    cameraOpened()                      // safe to update UI here
}
```

Newer classes such as `Camera2EngineBridge` and the repositories get their dispatcher from Hilt (`@IoDispatcher`, `@DefaultDispatcher`). Tests can then pass in a test dispatcher and control the timing. `Preview` still uses `Dispatchers.IO` directly.

---

## Structured Cancellation in Action

Here's why structured cancellation matters for camera lifecycle:

```
Scenario: User opens camera app, then immediately locks the phone

Timeline:
  t=0  onResume() → launch coroutine to open camera
  t=1  onPause()  → openCameraJob cancelled
  t=2  Camera HAL sends "opened" callback

With AsyncTask:          With Coroutines:
  t=2: AsyncTask keeps   t=2: Coroutine is already
       running, tries to       cancelled; camera is
       access destroyed        closed safely before
       Activity → CRASH        it can be used → SAFE
```

If the job is cancelled while the camera is opening, `withContext` throws and drops its return value. The controller must still be released, so OpenKamera stores it *inside* the block:

```kotlin
var controller: CameraController? = null
try {
    withContext(Dispatchers.IO) {
        controller = openCameraCore(cameraId, cameraIdSPhysical)  // assigned inside the block
    }
    cameraController = controller
    cameraOpened()
} catch (_: CancellationException) {
    controller?.release()   // release hardware that was opened too late
} finally {
    openCameraJob = null
}
```

---

## The `suspendCancellableCoroutine` Bridge

Camera2's `openCamera()` is callback-based, not suspending. `suspendCancellableCoroutine` bridges it into a coroutine:

```kotlin
// Conceptual — bridges Camera2 callback to coroutine suspension
suspend fun openCameraDevice(id: String): CameraDevice =
    suspendCancellableCoroutine { continuation ->
        manager.openCamera(id, object : CameraDevice.StateCallback() {
            override fun onOpened(device: CameraDevice) {
                continuation.resume(device)  // resumes the coroutine
            }
            override fun onError(device: CameraDevice, error: Int) {
                continuation.cancel(CameraException(error))
            }
        }, handler)

        continuation.invokeOnCancellation {
            // if coroutine is cancelled while waiting, close the device
        }
    }
```

You can read a real version in `openCameraAsync()` in [`Camera2SessionManager.kt`](../../app/src/main/java/com/hightechif/openkamera/cameracontroller/lifecycle/Camera2SessionManager.kt). The app doesn't call it yet. Today `CameraController2` opens the camera in its constructor and blocks that background thread until the callback arrives, which is why `Preview` creates it on `Dispatchers.IO`.

---

## What's Next

The preview is running. Now what happens when the user taps the screen to focus?

👉 [Lesson 04 — Gesture & Tap-to-Focus](./04-gesture-and-tap-to-focus.md)

---

*Part of the [OpenKamera Curriculum](../README.md)*
