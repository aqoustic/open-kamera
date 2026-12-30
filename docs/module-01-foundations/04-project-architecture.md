# Module 01 — Lesson 04: Project Architecture

> **Module:** 01 — Foundations | **Level:** Intermediate | **Prerequisite:** [Lesson 03 — Android Permissions](./03-android-permissions.md)

---

## Why Architecture Matters in Camera Apps

Camera apps are among the most complex Android apps to write correctly. They deal with:
- Hardware resources that must be opened and released precisely with lifecycle events
- Background threads for camera operations (never block the UI thread)
- Large data flows (image buffers, HAL metadata callbacks, sensor events)
- Complex state machines (focus states, flash states, capture phases)

Without a clear architecture, this complexity becomes unmanageable. OpenKamera is moving towards **Clean Architecture** to keep each concern separated and testable. The move is not finished: large classes from Open Camera, such as `Preview`, `CameraController2` and `MainActivityLegacyGlue`, still do much of the work.

---

## The Architectural Layers

```
┌───────────────────────────────────────────────────────────────────┐
│                          UI Layer                                 │
│  MainActivity, CameraViewModel, DrawPreview, PopupView, etc.      │
│  - Renders the camera viewfinder and controls                     │
│  - Reacts to StateFlow / SharedFlow from ViewModel                │
│  - Reaches Camera2 through the ViewModel or Preview               │
├───────────────────────────────────────────────────────────────────┤
│                        Domain Layer                               │
│  Use Cases, ICameraEngine, Domain Models, Repository Interfaces   │
│  - Business logic, with few Android types (Surface, PointF)       │
│  - Use cases: SetZoomUseCase, ToggleFlashUseCase, etc.            │
│  - Interfaces: ICameraEngine, ISettingsRepository, etc.           │
├───────────────────────────────────────────────────────────────────┤
│                         Data Layer                                │
│  Camera2EngineBridge, CameraController2, SettingsRepositoryImpl   │
│  - Implements domain interfaces using real Android APIs           │
│  - Camera2, SharedPreferences, MediaStore, GPS                    │
│  - All calls to the camera APIs happen here                       │
└───────────────────────────────────────────────────────────────────┘
```

**The key rule:** Dependencies flow *inward* — the data layer depends on domain interfaces, the UI layer depends on the ViewModel, the ViewModel depends on use cases.

The domain layer isn't completely free of Android: `ICameraEngine` takes a `Surface` and a `PointF`, and the preference repositories wrap `SharedPreferences`. It can still be unit-tested on the JVM without a device, with MockK and Robolectric.

---

## Package Map

```
com.hightechif.openkamera/
├── audio/            # Taking photos by sound, and sound effects
│                     # AudioListener, SoundPoolManager
│
├── cameracontroller/ # The camera implementation layer (data layer)
│   ├── Camera2EngineBridge.kt    # ICameraEngine adapter for Camera2
│   ├── Camera2PhotoPipeline.kt   # Chooses the route to a photo (precapture or not)
│   ├── Camera2VideoPipeline.kt   # Hooks around video recording
│   ├── Camera2BurstCoordinator.kt# Burst counter state
│   ├── CameraController.kt       # Abstract controller that both APIs implement
│   ├── CameraController1.kt      # Camera1 implementation (fallback)
│   ├── CameraController2.kt      # Camera2 implementation
│   ├── capabilities/             # Feature detection (zoom, focus, flash)
│   ├── extension/                # Device quirks and vendor features
│   ├── focus/                    # Focus and metering areas
│   ├── lifecycle/                # Open device and session
│   └── ...                       # burst, dispatcher, pipeline, request, threading
│
├── di/               # Hilt dependency injection modules
│                     # Binds interfaces to implementations
│
├── domain/           # Domain layer
│   ├── engine/       # ICameraEngine, IAudioController, IRemoteInputManager
│   ├── interactor/   # CameraSettingsInteractor
│   ├── model/        # FlashMode, FocusState, CameraFrameMetadata, etc.
│   ├── repository/   # ISettingsRepository, ILocationRepository, etc.
│   └── usecase/      # SetZoomUseCase, ToggleFlashUseCase, etc.
│
├── lifecycle/        # Camera and orientation lifecycle coordinators
├── preferences/      # SharedPreferences keys, Settings UI fragments
├── preview/          # Camera preview surface, video quality, gestures
├── processing/       # HDRProcessor, PanoramaProcessor, image functions
├── remotecontrol/    # Bluetooth remote shutter support
├── sensors/          # Accelerometer, compass, orientation
├── storage/          # ImageSaver, Exif, MediaStore, SAF
├── system/           # Permissions, display, system integrations
├── ui/               # CameraViewModel, MainUI, DrawPreview, PopupView,
│   │                 # HorizontalWheelView (exposure and white balance wheels)
│   └── renderers/    # One class per overlay on the preview
└── utils/            # Math helpers, formatters, debug utilities
```

---

## Hilt Dependency Injection

OpenKamera uses **Hilt** (built on Dagger) for dependency injection. Hilt eliminates manual dependency wiring and makes the architecture auditable.

**How it works in practice:**

```kotlin
// In di/ module — bind the interface to the implementation
@Binds
abstract fun bindCameraEngine(bridge: Camera2EngineBridge): ICameraEngine

// In the ViewModel — Hilt injects ICameraEngine automatically
@HiltViewModel
class CameraViewModel @Inject constructor(
    private val cameraEngine: ICameraEngine,
    private val adjustExposureUseCase: AdjustExposureUseCase,
    private val toggleFlashUseCase: ToggleFlashUseCase,
    private val setZoomUseCase: SetZoomUseCase,
    private val tapToFocusUseCase: TapToFocusUseCase,
    private val switchCameraFacingUseCase: SwitchCameraFacingUseCase,
    ...
)
```

The ViewModel never knows it's talking to `Camera2EngineBridge` — it only knows it has an `ICameraEngine`. This is what makes the domain layer testable: in tests, a fake `ICameraEngine` can be injected instead of the real Camera2 bridge.

The DI modules live in the [`di/`](../../app/src/main/java/com/hightechif/openkamera/di/) package.

---

## Reactive State with Kotlin Flows

OpenKamera uses **Kotlin Flows** (specifically `StateFlow` and `SharedFlow`) as the bridge between the camera subsystem and the UI:

```
Camera HAL callback
(background thread)
        │
        ▼
Camera2EngineBridge
  emits to flows
        │
        ▼
CameraViewModel
  collects flows, maps to CameraUiState
        │
        ▼
MainActivity / MainUI
  update the Android Views
```

`StateFlow` is used for state that always has a current value (e.g., current flash mode, current zoom level). `SharedFlow` is used for one-time events (e.g., "take a picture", "show a toast").

The UI is built from XML layouts and custom Views. OpenKamera doesn't use Jetpack Compose.

See [Module 05 — Reactive Metadata Flows](../module-05-advanced/02-reactive-metadata-flows.md) for the detailed implementation.

---

## What's Next

With the architecture understood, Module 02 dives into the camera preview — the live viewfinder that forms the foundation of the app's user experience.

👉 [Module 02 — Preview: Lesson 01 — Surface & SurfaceTexture](../module-02-preview/01-surface-and-surfacetexture.md)

---

*Part of the [OpenKamera Curriculum](../README.md)*
