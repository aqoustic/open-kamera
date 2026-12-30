# Module 05 — Lesson 04: Device Quirks & Hardware Compatibility

> **Module:** 05 — Advanced | **Level:** Intermediate | **Prerequisite:** [Lesson 03 — Overlay & HUD Rendering](./03-overlay-and-hud-rendering.md)

---

## What is a Device Quirk?

The Android Camera2 API specification is technically standardized, but underlying implementations are authored by diverse chipmakers (Qualcomm, MediaTek, Samsung Exynos, Google Tensor) and integrated by varied OEMs (Samsung, Xiaomi, Motorola, Sony, etc.).

A **device quirk** is an undocumented deviation from the Camera2 specification where a device:
- Misreports hardware capabilities in `CameraCharacteristics`.
- Fails to complete auto-exposure (AE) or auto-focus (AF) state machines as expected.
- Freezes or crashes the camera hardware daemon (`cameraserver`) when certain standard requests are issued.

Any production Android camera app must anticipate and work around these hardware anomalies.

---

## Real-World Quirk Examples in OpenKamera

OpenKamera isolates hardware compatibility logic in [`Camera2DeviceQuirks.kt`](../../app/src/main/java/com/hightechif/openkamera/cameracontroller/extension/Camera2DeviceQuirks.kt):

### 1. Long Manual Exposures on Samsung
On some Samsung Galaxy devices, a manual exposure time is ignored if it is longer than the one the preview is using.
- **Quirk check**: `requiresPostCaptureTrigger()`, which is true on Samsung outside video mode.
- **Mitigation**: Before the photo, the app sets the preview to the photo's exposure time. It waits for that preview request to complete, and only then takes the photo. The "post capture" in the name means after that *preview* capture.

Other checks in the same class include `getMinTonemapPoints()` (32 points on Samsung, 64 elsewhere) and `allowsBurstNoiseReduction()` (false on Samsung).

### 2. Fake Flash / Precapture Requirement
On certain devices, the standard precapture sequence (`CONTROL_AE_PRECAPTURE_TRIGGER_START`) doesn't work well, which can spoil flash photos.
- **How it's handled**: This isn't detected automatically. The user turns on "Use alternative flash method", which sets `useCamera2FakeFlash` on the controller.
- **Mitigation**: The app turns on the torch before capturing, as covered in [Module 03 Lesson 02](../module-03-photography/02-flash-and-precapture.md).

### 3. Vendor Manual Focus Limitations
Certain devices report supporting manual focus (`CONTROL_AF_MODE_OFF`), but ignore `LENS_FOCUS_DISTANCE` unless the sensor is active in a specific preview mode.

---

## Detection & Branching Best Practices

When dealing with quirks:
1. **Never scatter `Build.MODEL` checks directly across business logic**:
   Centralize hardware detections into a dedicated quirks object (e.g. `Camera2DeviceQuirks`).
2. **Prefer feature detection over string matching**:
   Whenever possible, detect quirks by checking `CameraCharacteristics` keys or observing runtime HAL responses rather than hardcoding device brand strings.
3. **Provide user-facing escape hatches**:
   In advanced camera apps, provide preference toggles (e.g. "Use alternative flash method") allowing users on uncatalogued devices to bypass broken OEM paths.

---

## Next Steps

Learn how user settings and preferences are managed across clean architecture layers in [Lesson 05 — Settings Architecture](./05-settings-architecture.md).
