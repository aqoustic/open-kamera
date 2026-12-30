# Module 05 — Lesson 05: Settings & Preferences Architecture

> **Module:** 05 — Advanced | **Level:** Intermediate | **Prerequisite:** [Lesson 04 — Device Quirks & Hardware Compatibility](./04-device-quirks-and-compat.md)

---

## The Challenge of Camera Settings

A full-featured camera application manages hundreds of user preferences:
- Photo resolution, format (JPEG, RAW, JPEG+RAW), quality compression level.
- Video bitrates, frame rates, audio sources, video stabilization.
- On-screen HUD elements (grids, timers, histograms, angles).
- Hardware behavior (volume key actions, shutter sound, anti-banding, anti-shake).

If raw `SharedPreferences.getString("key", default)` calls are scattered across the codebase:
- Key names become typo-prone string literals.
- Types are unverified at compile-time.
- Changes cannot be observed reactively with Kotlin Flows.

---

## The OpenKamera Solution: Three-Tier Settings Architecture

OpenKamera organizes settings into three layers:

```
┌────────────────────────────────────────────────────────┐
│            1. Typed PreferenceKeys Constants           │
│           (preferences/PreferenceKeys.kt)              │
├────────────────────────────────────────────────────────┤
│                2. Preference Repositories              │
│               (domain/repository/preferences/)         │
│   - PhotoPreferencesRepository                         │
│   - VideoPreferencesRepository                         │
│   - UiHudPreferencesRepository                         │
│   - CameraPreferencesRepository                        │
│   - LocationPreferencesRepository                      │
├────────────────────────────────────────────────────────┤
│         3. ISettingsRepository (values as Flows)       │
│        (preferences/SettingsRepositoryImpl.kt)         │
└────────────────────────────────────────────────────────┘
```

---

## 1. Centralized Keys in `PreferenceKeys.kt`

The preference key names are centralized in [`PreferenceKeys.kt`](../../app/src/main/java/com/hightechif/openkamera/preferences/PreferenceKeys.kt):

```kotlin
object PreferenceKeys {
    const val CAMERA_API_PREFERENCE_KEY: String = "preference_camera_api"
    const val EXPOSURE_PREFERENCE_KEY: String = "preference_exposure"
    const val VIDEO_BITRATE_PREFERENCE_KEY: String = "preference_video_bitrate"
    const val RAW_PREFERENCE_KEY: String = "preference_raw"

    // Some settings are stored separately for each camera
    fun getFlashPreferenceKey(cameraId: Int): String { /* ... */ }
    // ...
}
```

---

## 2. Preference Repositories

Rather than reading raw shared preferences everywhere, code can use typed repositories in [`domain/repository/preferences/`](../../app/src/main/java/com/hightechif/openkamera/domain/repository/preferences):

```kotlin
class PhotoPreferencesRepository(private val sharedPreferences: SharedPreferences) {
    fun getImageQualityPref(): Int { /* ... */ }
    fun getRawPref(): RawPref { /* ... */ }
    fun setRawPref(rawPref: RawPref) { /* ... */ }
    // ...
}
```

These are plain classes, not interfaces. Tests can pass in their own `SharedPreferences`. `MainActivity` gets them from Hilt, and `MyApplicationInterface` reaches them through [`CameraSettingsInteractor.kt`](../../app/src/main/java/com/hightechif/openkamera/domain/interactor/CameraSettingsInteractor.kt).

---

## 3. Settings as Flows

[`ISettingsRepository.kt`](../../app/src/main/java/com/hightechif/openkamera/domain/repository/ISettingsRepository.kt) is an interface for the settings that the new UI code watches. It has flows such as `flashModeFlow`, `gridTypeFlow` and `isRawEnabledFlow`. [`SettingsRepositoryImpl.kt`](../../app/src/main/java/com/hightechif/openkamera/preferences/SettingsRepositoryImpl.kt) implements it, and Hilt injects it into the ViewModel:

```kotlin
@HiltViewModel
class CameraViewModel @Inject constructor(
    private val cameraEngine: ICameraEngine,
    private val setZoomUseCase: SetZoomUseCase,
    private val settingsRepository: ISettingsRepository,
    // ... more use cases and repositories
) : ViewModel()
```

---

## Conclusion & Curriculum Summary

Congratulations! You have completed the **OpenKamera Educational Curriculum**. You now understand:
- The fundamental Camera2 session model and pipeline flow.
- Preview lifecycle, surface handling, and coroutine concurrency.
- Still capture, flash precapture, burst, HDR processing, and RAW DNG saving.
- Video stream multi-surface encoding and audio sync.
- Clean architecture abstractions, reactive metadata flows, HUD overlays, hardware quirks, and typed settings.

Return to the [Curriculum Index](../README.md) to explore individual lessons or dive into the codebase.
