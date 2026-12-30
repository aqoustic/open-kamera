# Module 05 — Lesson 03: Overlay & HUD Rendering

> **Module:** 05 — Advanced | **Level:** Intermediate | **Prerequisite:** [Lesson 02 — Reactive Metadata Flows](./02-reactive-metadata-flows.md)

---

## The Layered Viewfinder Architecture

Professional camera applications overlay a wide variety of compositional and technical HUD elements on top of the live video stream:
- Composition grids (rule of thirds, phi grid, golden spiral, golden triangles, crosshair, diagonals).
- Real-time live luminance/RGB histograms.
- Horizon level and pitch/roll compass angles.
- Focus peaking highlights and zebra exposure striping.
- Crop guides (1:1 square, 16:9, anamorphic aspect guides).

To maintain 60 fps rendering without stalling camera capture pipelines, OpenKamera uses a **two-layer rendering strategy**:

```
┌────────────────────────────────────────────────────────┐
│                 Top Layer: CanvasView                  │
│   (DrawPreview & Modular Renderers: Grids, HUD, etc.)  │
├────────────────────────────────────────────────────────┤
│           Bottom Layer: Hardware TextureView           │
│        (Continuous Camera2 Stream Render Target)       │
└────────────────────────────────────────────────────────┘
```

The camera preview streams directly into the underlying hardware texture buffer via GPU OpenGL compositor, completely independent of the UI Canvas drawing loop. This is the Camera2 layout. With the Camera1 fallback, a single `SurfaceView` does both jobs.

---

## Modular Renderers Architecture

Rather than having a single massive drawing method inside `onDraw(canvas)`, OpenKamera splits HUD rendering into focused, testable components in [`ui/renderers/`](../../app/src/main/java/com/hightechif/openkamera/ui/renderers):

| Renderer | Responsibility |
|---|---|
| [`GridOverlayRenderer.kt`](../../app/src/main/java/com/hightechif/openkamera/ui/renderers/GridOverlayRenderer.kt) | Draws the composition grids. |
| [`HistogramOverlayRenderer.kt`](../../app/src/main/java/com/hightechif/openkamera/ui/renderers/HistogramOverlayRenderer.kt) | Draws live histogram curves over a dark translucent backdrop. |
| [`HorizonAngleOverlayRenderer.kt`](../../app/src/main/java/com/hightechif/openkamera/ui/renderers/HorizonAngleOverlayRenderer.kt) | Draws artificial horizon level lines reacting to gyro/accelerometer data. |
| [`TelemetryHudOverlayRenderer.kt`](../../app/src/main/java/com/hightechif/openkamera/ui/renderers/TelemetryHudOverlayRenderer.kt) | Draws the text and icons: ISO, exposure time, battery, free storage, time, audio level, and status icons such as pre-shots. |
| [`CropGuideOverlayRenderer.kt`](../../app/src/main/java/com/hightechif/openkamera/ui/renderers/CropGuideOverlayRenderer.kt) | Draws aspect ratio crop guides. |
| [`EffectOverlayRenderer.kt`](../../app/src/main/java/com/hightechif/openkamera/ui/renderers/EffectOverlayRenderer.kt) | Draws zebra stripes, focus peaking and the ghost image. |
| [`FocusFaceOverlayRenderer.kt`](../../app/src/main/java/com/hightechif/openkamera/ui/renderers/FocusFaceOverlayRenderer.kt) | Draws the focus brackets and detected faces. |
| [`GyroTargetOverlayRenderer.kt`](../../app/src/main/java/com/hightechif/openkamera/ui/renderers/GyroTargetOverlayRenderer.kt) | Draws the target to aim at while taking a panorama. |

All renderers implement [`OverlayRenderer.kt`](../../app/src/main/java/com/hightechif/openkamera/ui/renderers/OverlayRenderer.kt). [`RendererUtils.kt`](../../app/src/main/java/com/hightechif/openkamera/ui/renderers/RendererUtils.kt) holds the paint style they share. They get their shared state from [`DrawPreviewContext`](../../app/src/main/java/com/hightechif/openkamera/ui/renderers/DrawPreviewContext.kt).

---

## Non-Blocking Rendering Performance Rules

1. **Zero Allocations in `onDraw()`**: Never instantiate `Paint`, `Path`, `RectF`, or temporary objects inside the draw loop. Pre-allocate all graphic objects during renderer initialization.
2. **Redraw at a Fixed Rate**: `CanvasView` calls `invalidate()` on a timer (`Preview.frameRate`), not on every camera frame.
3. **Offload Heavy Computations**: Histograms and focus peaking bitmaps are calculated on a background thread from a small copy of the preview, then handed to the renderers. The histogram updates at most every 200 ms.

---

## Next Steps

Explore how device-specific bugs and manufacturer quirks are managed in [Lesson 04 — Device Quirks & Compatibility](./04-device-quirks-and-compat.md).
