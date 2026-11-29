# QA Testing, Release Audit & Defect Report — Drishti Mitra

## Verification Status Legend & Honesty Policy

Every item in this report carries one of three explicit labels:

| Label | Meaning |
|---|---|
| **`VERIFIED-AUTOMATED`** | Verified by an automated JUnit 4 / Robolectric test suite executed via `gradle :app:testDebugUnitTest` (or deterministic script check) in this environment with 0 failures. |
| **`NEEDS-DEVICE`** | Requires physical Android phone hardware (live CameraX feed, real speaker/TTS engine audio, Android `SpeechRecognizer` + offline voice packs, hardware thermal/battery telemetry, physical TalkBack navigation, or `adb shell monkey`). Cannot run in this container (no emulator or ADB). |
| **`FAILED`** | Currently failing and blocking release. |

> **Zero Synthetic Numbers Rule:** No FPS, inference latency (ms), field precision/recall (mAP), FAR/FRR, battery drop %, RAM peak MB, or thermal numbers are fabricated or estimated in this document or anywhere in the app. All runtime hardware telemetry must be captured on your physical Android device using `SelfTestScreen`, `BenchmarkScreen`, and `DebugEvaluationScreen`.

---

## 1. Automated Suite Execution Summary

Latest full run (`gradle :app:testDebugUnitTest`): **17 suites, 96 tests, 0 failures, 0 errors, 0 skipped** (`VERIFIED-AUTOMATED`).

| Test Suite (`org.drishtimitra.app.*`) | Tests | Failures | Errors | Skipped | Status |
|---|---:|---:|---:|---:|---|
| `AccessibilityAuditTest` | 12 | 0 | 0 | 0 | `VERIFIED-AUTOMATED` |
| `AlertTrackerTest` | 8 | 0 | 0 | 0 | `VERIFIED-AUTOMATED` |
| `DetectionPolicyTest` | 5 | 0 | 0 | 0 | `VERIFIED-AUTOMATED` |
| `DetectorEvaluatorTest` | 4 | 0 | 0 | 0 | `VERIFIED-AUTOMATED` |
| `DistanceEstimatorTest` | 4 | 0 | 0 | 0 | `VERIFIED-AUTOMATED` |
| `DrishtiUiSmokeTest` | 7 | 0 | 0 | 0 | `VERIFIED-AUTOMATED` |
| `FrameSourceAndDetectorTest` | 8 | 0 | 0 | 0 | `VERIFIED-AUTOMATED` |
| `KnownPeopleTest` | 12 | 0 | 0 | 0 | `VERIFIED-AUTOMATED` |
| `LifecycleAndResilienceTest` | 2 | 0 | 0 | 0 | `VERIFIED-AUTOMATED` |
| `ModelAssetTest` | 3 | 0 | 0 | 0 | `VERIFIED-AUTOMATED` |
| `PhraseBookTest` | 8 | 0 | 0 | 0 | `VERIFIED-AUTOMATED` |
| `PrivacyAndManifestTest` | 2 | 0 | 0 | 0 | `VERIFIED-AUTOMATED` |
| `SceneExplanationTest` | 7 | 0 | 0 | 0 | `VERIFIED-AUTOMATED` |
| `SettingsPersistenceAndVideoReplayTest` | 4 | 0 | 0 | 0 | `VERIFIED-AUTOMATED` |
| `StressAndMonkeyTest` | 1 | 0 | 0 | 0 | `VERIFIED-AUTOMATED` |
| `TextReadingPolicyTest` | 5 | 0 | 0 | 0 | `VERIFIED-AUTOMATED` |
| `VoiceAndSpeechPolicyTest` | 4 | 0 | 0 | 0 | `VERIFIED-AUTOMATED` |
| **Total** | **96** | **0** | **0** | **0** | **`VERIFIED-AUTOMATED`** |

Additional build & tooling verification:
- `gradle :app:assembleDebug` / `compile_applet`: compiles debug APK cleanly (`VERIFIED-AUTOMATED`).
- `python3 scripts/generate_eval_report.py`: validated dataset structure (`annotations.csv` + `distance_band`) and Markdown conversion on sample JSON fixtures (`VERIFIED-AUTOMATED`).

---

## 2. Test Matrix (`Feature × Scenario`)

| Feature | Scenario | Status | Evidence / Test Coverage |
|---|---|---|---|
| **Object Detection & Spatial Policy** | Score/size filtering (`>= 0.38`, `>= 3.5%`), 20-class vocabulary mapping (incl. COCO 80-class -> YOLO26n mapping), 2-observation or `>= 0.72` auto-warn threshold | `VERIFIED-AUTOMATED` | `DetectionPolicyTest`, `FrameSourceAndDetectorTest`, `ModelAssetTest` |
| **Object Detection & Anti-Chatter** | Priority ordering (`very_close` > `close` > center path), static object suppression (`stillThreshold`/`moveDelta`), no repeated announcements, `describe` all objects, Hindi-first & English phrase output | `VERIFIED-AUTOMATED` | `AlertTrackerTest`, `PhraseBookTest` |
| **Distance Estimation** | Coarse monocular bands (`very_close`, `close`, `nearby`, `far`) per object height ratios + Hindi/English distance copy | `VERIFIED-AUTOMATED` | `DistanceEstimatorTest`, `PhraseBookTest` |
| **Dual Detector & Switching** | `Detector` interface (`EfficientDet-Lite2` & `YOLO26n`), runtime input/output tensor inspection (`[1,3,640,640]`, `[1,300,6]` NMS-free vs dense grid NMS fallback), `switch model` persistence across ViewModel restarts | `VERIFIED-AUTOMATED` | `FrameSourceAndDetectorTest`, `SettingsPersistenceAndVideoReplayTest`, `ModelAssetTest` |
| **Live Camera Inference** | CameraX frame stream -> detector FPS, avg/p95 latency, peak RAM, temperature delta on physical phone | `NEEDS-DEVICE` | Run `BenchmarkScreen` (`N=300`) on target phone |
| **Voice Commands & TTS Gate** | Hindi (`hi-IN`) & English (`en-IN`) parsing, fuzzy noise tolerance, exact-only destructive delete guard (`"राहुल को भूल जाओ"` != `DeleteEveryone`), speech error code mapping, mic blocked while TTS speaks | `VERIFIED-AUTOMATED` | `VoiceAndSpeechPolicyTest` |
| **Hardware Speech & Audio** | Live microphone acoustic capture, Android `SpeechRecognizer` + offline language pack latency, real Hindi/English TTS voice synthesis | `NEEDS-DEVICE` | Run `SelfTestScreen` + physical voice check (`DEMO_SCRIPT.md`) |
| **Known People State Machine** | `IDLE` -> `CONSENT_PENDING` -> `CAPTURE` -> `NAMING` -> `CONFIRMING` -> `SAVED`, timeouts, `"no"` suppression cooldown, delete single/all, PBKDF2 Caregiver PIN lockout | `VERIFIED-AUTOMATED` | `KnownPeopleTest`, `VoiceAndSpeechPolicyTest` |
| **Face Threshold & Encrypted DB** | Unknown face never announced as enrolled person (`FakeFaceEmbedder` margin/cosine guard), Android Keystore AES-GCM `EncryptedFaceStore` write/read/delete round-trip | `VERIFIED-AUTOMATED` | `KnownPeopleTest`, `VoiceAndSpeechPolicyTest` |
| **Face Pipeline (Production Weights)** | Real-camera BlazeFace -> face embedder recognition (note: `UnconfiguredCommercialFaceEmbedder` ships unbundled by default due to Step 0 dataset license gate) | `NEEDS-DEVICE` | `SelfTestScreen` checks BlazeFace load + unbundled embedder status |
| **Scene Explanation (VLM)** | Missing model fallback, load failure, timeout, user tap-to-cancel, grounded prompt from detections, `SceneSafetySanitizer` strips `"safe"` / `"clear path"` / `"सुरक्षित"` / `"रास्ता साफ"`, model-size-aware `MemoryGuard` & post-inference `releaseMemory()` | `VERIFIED-AUTOMATED` | `SceneExplanationTest` |
| **Scene Explanation (SmolVLM2 / Gemma 4)** | Sideloaded ~363 MB `SmolVLM2-500M.litertlm` (recommended for 8 GB RAM) or ~2.58 GB `gemma-4-E2B-it.litertlm` first-token speed, post-inference CameraX resume stability on Samsung F15 / Mali-G57 | `NEEDS-DEVICE` | Requires sideloaded model + `SceneDebugScreen` on phone |
| **OCR (`TextReader`)** | Hindi (Devanagari) & English (Latin) line sorting, noise filtering, empty text, blurry image rejection (`sharpnessScore`), edge cutoff guidance | `VERIFIED-AUTOMATED` | `TextReadingPolicyTest` |
| **ML Kit Bundled OCR (Real Camera)** | Real printed Hindi/English signboards & labels through physical camera optics | `NEEDS-DEVICE` | Physical camera test (`DEMO_SCRIPT.md` Step 4) |
| **Self-Test Screen (`SelfTestRunner`)** | UI renders & triggers checks; Keystore/assets SHA-256 checksums match `MODEL_CARD.md` | `VERIFIED-AUTOMATED` | `ModelAssetTest`, `DrishtiUiSmokeTest`, `AccessibilityAuditTest` |
| **Self-Test Hardware Checks** | Live Camera/Mic permissions, Hindi/English TTS packs, offline STT availability, real TFLite/MediaPipe/OCR/Memory/Thermal readouts | `NEEDS-DEVICE` | Launch `SelfTestScreen` and tap `Run Self-Test` on device |
| **Eval Harness & Python Script** | Folder / `annotations.csv` / `.txt` parsing, IoU >= 0.50 precision/recall, `distance_band` exact & ±1 accuracy, JSON export, `scripts/generate_eval_report.py` validation | `VERIFIED-AUTOMATED` | `DetectorEvaluatorTest` + `python3 scripts/generate_eval_report.py` smoke test |
| **Indian Scene Accuracy Eval** | Held-out >= 300 Indian indoor/outdoor labelled scenes on phone | `NEEDS-DEVICE` | Supply images -> run `DebugEvaluationScreen` -> generate `.md` via script |
| **Video Replay Demo Mode** | `VideoReplayFrameSource` implements `FrameSource`, deterministic replay toggle, zero storage permission (`OpenDocument` URI) | `VERIFIED-AUTOMATED` | `SettingsPersistenceAndVideoReplayTest`, `FrameSourceAndDetectorTest` |
| **Video Replay Real `.mp4` Decode** | Hardware `MediaMetadataRetriever` frame stepping with real recorded `.mp4` clip on device | `NEEDS-DEVICE` | Load `.mp4` on Settings -> `Demo & QA` -> `Select Demo Video` |
| **Lifecycle & Resilience** | Activity rotation/recreation, `ON_PAUSE`/`ON_STOP`/screen-off analyzer & speech release, mid-session camera permission revocation, `TRIM_MEMORY_RUNNING_CRITICAL`, camera error recovery | `VERIFIED-AUTOMATED` | `LifecycleAndResilienceTest` |
| **Privacy & Manifest Audit** | Source & merged APK manifest declare zero `INTERNET` and zero broad media/storage permissions; `CameraAnalyzer` & `VideoReplayFrameSource` write zero camera frames or audio clips to disk | `VERIFIED-AUTOMATED` | `PrivacyAndManifestTest` |
| **Accessibility** | Non-null TalkBack `contentDescription` / semantics on interactive controls across all screens, touch targets `>= 48.dp` width & height, non-color labels/badges on status UI | `VERIFIED-AUTOMATED` | `AccessibilityAuditTest` |
| **Physical TalkBack Walkthrough** | Real Android TalkBack swipe focus order, spoken announcements alongside `SpeechController` TTS audio focus | `NEEDS-DEVICE` | Enable TalkBack on physical phone and walk through screens |
| **Soak & Fuzz Stress** | 500-step deterministic ViewModel fuzz across screens, speech, memory trims, lifecycle events, mode flips (0 crashes, bounded JVM heap) | `VERIFIED-AUTOMATED` | `StressAndMonkeyTest` |
| **30-Min Thermal Soak & `adb monkey`** | 10-min battery drop %, 30-min real-camera soak (`mainThreadStallsOver500Ms`, thermal transition), 2,000-event OS-level `adb shell monkey` | `NEEDS-DEVICE` | Run `BenchmarkScreen` (`10m`/`30m`) & `adb shell monkey` on device |

---

## 3. How to Run Every Test, Script & Device Tool

### A. Automated JVM / Robolectric Tests (Host Machine)
Use `gradle` directly (`./gradlew` is not used in this build container):

```bash
# Run all 17 test suites (96 tests)
gradle :app:testDebugUnitTest

# Run a single suite (example: Privacy or Accessibility)
gradle :app:testDebugUnitTest --tests "org.drishtimitra.app.PrivacyAndManifestTest"
gradle :app:testDebugUnitTest --tests "org.drishtimitra.app.AccessibilityAuditTest"

# Build installable Debug APK
gradle :app:assembleDebug
```

### B. Dataset Validation & Evaluation Report Script (Host Machine)
```bash
# 1. Validate a labelled evaluation folder before pushing to the phone
python3 scripts/generate_eval_report.py --validate-dataset /path/to/eval_dataset

# 2. Generate Markdown QA tables from exported device JSONs (never invents metrics)
python3 scripts/generate_eval_report.py \
  --eval-json eval_report_efficientdet.json \
  --benchmark-json benchmark_2026xxxx.json \
  --output device_qa_report.md
```

**Expected `annotations.csv` format** (placed inside `eval_dataset/`):
```csv
filename,label,left,top,right,bottom,distance_band
corridor_01.jpg,chair,0.12,0.45,0.38,0.88,close
corridor_01.jpg,person,0.52,0.18,0.81,0.95,very_close
```
- Coordinates are normalized `[0.0, 1.0]` (`left < right`, `top < bottom`).
- Optional `distance_band`: `very_close`, `close`, `nearby` (`medium`), `far` (or `0.5m`, `1m`, `2m`, `4m`, `6m`).
- Alternatively, place images in `<eval_dataset>/<class_name>/*.jpg` with optional `<image>.txt` sidecar lines (`left top right bottom [distance_band]`).

### C. Launching On-Device QA Screens via ADB (`NEEDS-DEVICE`)
Install `app/build/outputs/apk/debug/app-debug.apk`, then launch any screen directly:

```bash
# 1. Pre-Demo Self-Test (permissions, TTS/STT packs, asset SHA-256, warm-ups, RAM/thermal)
adb shell am start -n org.drishtimitra.app/.MainActivity --ez debug_self_test true

# 2. Live Camera Benchmark (N=300 EfficientDet vs YOLO26n) + 10m / 30m Soak
adb shell am start -n org.drishtimitra.app/.MainActivity --ez debug_benchmark true

# 3. Labelled Image Evaluation Harness (reads Android/data/org.drishtimitra.app/files/eval_dataset)
adb push ./eval_dataset /sdcard/Android/data/org.drishtimitra.app/files/eval_dataset
adb shell am start -n org.drishtimitra.app/.MainActivity --ez debug_eval true

# 4. Dedicated Debug Harnesses
adb shell am start -n org.drishtimitra.app/.MainActivity --ez debug_voice true
adb shell am start -n org.drishtimitra.app/.MainActivity --ez debug_face true
adb shell am start -n org.drishtimitra.app/.MainActivity --ez debug_scene true

# Pull exported JSON & text summary tables back to host
adb pull /sdcard/Android/data/org.drishtimitra.app/files/benchmarks/ ./device_benchmarks/
adb pull /sdcard/Android/data/org.drishtimitra.app/files/eval_dataset/ ./device_eval_out/

# 5. Physical-device UI Monkey Stress Run (pin app screen first to avoid leaving app)
adb shell monkey -p org.drishtimitra.app --pct-syskeys 0 --throttle 150 -v 2000
```

---

## 4. Prioritised Defect List (Open Release Blockers & Resolved Defects)

### Open Release Blockers & Device Gates

| Priority | ID | Summary | Impact & Remediation Path |
|---|---|---|---|
| **Blocker (Commercial Release)** | `LIC-01` | **`yolo26n.tflite` is AGPL-3.0 copyleft** | Distributing `app/src/main/assets/yolo26n.tflite` subjects any closed-source or proprietary commercial APK to AGPL-3.0 source-disclosure rules. **Fix options:** (1) Remove `yolo26n.tflite` and `DetectorModelChoice.YOLO26N` before commercial builds; (2) Purchase an Ultralytics Enterprise license; or (3) Release under AGPL-3.0. |
| **Blocker (Feature Readiness)** | `LIC-02` | **Known People Face Embedder unbundled (`UnconfiguredCommercialFaceEmbedder`)** | Step 0 audit blocked public pretrained embeddings (`InsightFace`/`ArcFace`, `GhostFaceNet-V2`, `SFace`, `EdgeFace`) due to non-commercial training datasets (`MS-Celeb-1M`, `WebFace260M`, `Glint360K`). Recognizer reports unconfigured status until clean weights (e.g., `DigiFace-1M` CC-BY-4.0) or a commercial OEM face SDK are bundled. |
| **Blocker (`NEEDS-DEVICE`)** | `HW-01` | **Real phone benchmarks, battery/thermal soak & Indian scene accuracy unmeasured** | Must execute `SelfTestScreen`, `BenchmarkScreen` (`N=300` + `10m` battery + `30m` soak), `DebugEvaluationScreen` (`>= 300` Indian indoor/outdoor scenes), physical TalkBack check, and `adb shell monkey` on target hardware before field sign-off. |

### Defects Found & Fixed During This QA Pass

| Severity | Status | Component | Defect Description & Fix Applied |
|---|---|---|---|
| **Blocker** | **FIXED** | `app/src/main/AndroidManifest.xml`, `PrivacyAndManifestTest.kt` | **Transitive `INTERNET` & `ACCESS_NETWORK_STATE` permission leak:** Play Services / ML Kit dependencies (`text-recognition-devanagari` / transitive AAR manifests) injected `<uses-permission android:name="android.permission.INTERNET" />` into the merged debug APK manifest. Stripped both using `tools:node="remove"` in `AndroidManifest.xml`, verified by `PrivacyAndManifestTest` checking both source manifest and merged `PackageInfo.requestedPermissions`. |
| **Major** | **FIXED** | `VoiceCommandMatcher.kt` | **Destructive voice false positive (`"राहुल को भूल जाओ"` -> `DeleteEveryone`):** `DELETE_EVERYONE_PHRASES` had `allowFuzzy = true`, allowing single-person delete phrases (`"राहुल को भूल जाओ"`) to exceed the `0.74` sliding-window Levenshtein threshold against `"सबको भूल जाओ"` (`0.769`). Disabled fuzzy matching (`allowFuzzy = false`) for `DELETE_EVERYONE_PHRASES`. |
| **Major** | **FIXED** | `SettingsScreen.kt` | **Touch target `< 48.dp` width on `LanguageChip`:** `"हिन्दी"` language `FilterChip` only constrained height (`54.dp`), measuring `38.0.dp` wide in Compose semantics bounds (`< 48.dp` WCAG/Android Accessibility minimum). Added `widthIn(min = 64.dp)` to `LanguageChip` and `widthIn(min = 56.dp)` to speech-rate `FilterChip`s, plus 56dp merged `Role.Switch` semantics on `ToggleRow`. |
| **Major** | **FIXED** | `DrishtiViewModel.kt`, `MainActivity.kt`, `SpeechController.kt` | **Build break + lifecycle/audio resilience gaps:** Fixed unresolved companion reference in `exportDebugEvalReports()`, added null-safe `audioManager?.` guards in `SpeechController`, wired `ON_PAUSE`/`ON_STOP` lifecycle release, mid-session permission revocation handling, and `onTrimMemory` cleanup. |
| **Minor** | **FIXED** | `MainScreen.kt`, `SceneDebugScreen.kt` | **Accessibility & inset fixes:** Added non-null TalkBack `contentDescription` to `MainScreen` gesture canvas, changed fixed button heights to fluid `heightIn(min = 56.dp)`, and applied `WindowInsets.safeDrawing` padding on `SceneDebugScreen`. |
| **Minor** | **FIXED** | `VoiceCommandMatcher.kt` | **Voice phrase gap:** `"what's in front of me"` returned `VoiceCommand.Unrecognized`. Added `"what is in front"`, `"whats in front"`, `"in front of me"` to `DESCRIBE_PHRASES`. |
| **Minor** | **FIXED** | `DetectorEvaluator.kt`, `KnownPeopleTest.kt` | Added `distance_band` CSV col 7 / `.txt` evaluation support (exact & ±1 band accuracy) plus JSON export; cleaned up test override annotation. |

---

## 5. Dependency & Model License Audit (Commercial Closed-Source Readiness)

### Application Libraries & Fonts

| Artifact / Group | Version | License | Source URL | Commercial Closed-Source OK? | Notes / Action |
|---|---:|---|---|---:|---|
| `androidx.activity:activity-compose` | `1.10.1` | Apache-2.0 | https://developer.android.com/jetpack | **Yes** | Standard attribution in `NOTICE`. |
| `androidx.core:core-ktx` | `1.18.0` | Apache-2.0 | https://developer.android.com/jetpack | **Yes** | Standard attribution. |
| `androidx.lifecycle:*` | `2.8.7` | Apache-2.0 | https://developer.android.com/jetpack | **Yes** | Standard attribution. |
| `androidx.camera:*` (`core`, `camera2`, `lifecycle`, `view`) | `1.5.0` | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/camera | **Yes** | Standard attribution. |
| `androidx.compose.*` (`compose-bom` incl. `material3`, `material-icons-extended`) | `2024.09.00` | Apache-2.0 | https://developer.android.com/jetpack/compose | **Yes** | Standard attribution. |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | `1.10.2` | Apache-2.0 | https://github.com/Kotlin/kotlinx.coroutines | **Yes** | Standard attribution. |
| `com.google.mediapipe:tasks-vision` | `0.10.35` | Apache-2.0 | https://github.com/google-ai-edge/mediapipe | **Yes** | Runs `EfficientDet-Lite2` and `BlazeFace`. |
| `com.google.ai.edge.litert:litert` | `1.4.2` | Apache-2.0 | https://github.com/google-ai-edge/LiteRT | **Yes** | Runs `YOLO26n` / face `.tflite`. |
| `com.google.ai.edge.litertlm:litertlm-android` | `0.19.1` | Apache-2.0 | https://github.com/google-ai-edge/LiteRT-LM | **Yes** | Runs on-device `.litertlm` VLM (0.19.1 supports SmolVLM2-500M and Gemma 4 external TFLiteWeights). |
| `com.google.mlkit:text-recognition-devanagari` (+ `text-recognition-bundled-common:17.0.0`) | `16.0.1` | **ML Kit Terms of Service** | https://developers.google.com/ml-kit/terms | **Yes (with ToS)** | Bundled offline OCR; review ML Kit ToS compliance; transitive `INTERNET` removed via manifest `tools:node="remove"`. |
| `Plus Jakarta Sans` & `JetBrains Mono` fonts | bundled `.ttf` | SIL OFL-1.1 | `licenses/OFL-*.txt` | **Yes** | Preserve OFL copyright notices (`NOTICE` + `licenses/`). |

### Test-Only Dependencies (`testImplementation` / `debugImplementation` — NOT Packaged in Release APK)

| Artifact | Version | License | Source URL | Release Impact |
|---|---:|---|---|---|
| `junit:junit` | `4.13.2` | EPL-1.0 | https://junit.org/junit4/ | **None** (`testImplementation` only). |
| `org.robolectric:robolectric` | `4.16.1` | MIT / Apache-2.0 | https://robolectric.org/ | **None** (`testImplementation` only). |
| `androidx.test.*`, `androidx.compose.ui:ui-test-junit4`, `kotlinx-coroutines-test` | BOM / `1.3.0` / `1.6.1` | Apache-2.0 | https://developer.android.com/training/testing | **None** (`testImplementation` only). |

### AI / ML Models & Weights

| Model Asset | License | Source URL | Commercial Closed-Source OK? | Blocker & Options |
|---|---|---|---|---|
| `efficientdet_lite2_int8.tflite` (7.5 MB, bundled) | **Apache-2.0** | https://storage.googleapis.com/mediapipe-models/object_detector/efficientdet_lite2/int8/1/efficientdet_lite2.tflite | **Yes** | No blocker. Keep as commercial default detector. |
| `yolo26n.tflite` (10.36 MB, bundled) | **AGPL-3.0** (Ultralytics / Arm export) | https://huggingface.co/Arm/yolo26n-fp16-litert / https://github.com/ultralytics/assets/releases/download/v8.4.0/yolo26n.pt | **NO — BLOCKER** | **AGPL-3.0 copyleft.** Options: (1) Remove `yolo26n.tflite` + `YOLO26N` selector before commercial release; (2) Buy Ultralytics Enterprise license; or (3) Open-source entire app under AGPL-3.0. |
| `blaze_face_short_range.tflite` (229 KB, bundled) | **Apache-2.0** | https://storage.googleapis.com/mediapipe-models/face_detector/blaze_face_short_range/float16/1/blaze_face_short_range.tflite | **Yes** | No blocker. |
| `SmolVLM2-500M.litertlm` (~363 MB, optional sideload) | **Apache-2.0** (`litert-community` / HuggingFaceTB) | https://huggingface.co/litert-community/SmolVLM2-500M | **Yes** | Compact low-RAM default for 6–8 GB devices (e.g. Samsung F15). Chosen over `FastVLM-0.5B` (`apple-amlr` non-commercial). |
| `gemma-4-E2B-it.litertlm` (~2.58 GB, optional sideload) | **Apache-2.0** (`litert-community`) | https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm | **Yes** | Selected over `gemma-3n-E2B-it` specifically to avoid Gemma custom Terms of Use. Recommended for 12 GB+ RAM devices. *(Note: `SceneModelStore` also detects developer-sideloaded `gemma-3n-E2B-it-int4.litertlm`, which IS governed by Google's Gemma Terms of Use if used instead — do not bundle or ship Gemma 3n without legal review.)* |
| Face Embedder (`face_embedder.tflite`, **unbundled**) | Unconfigured (`UnconfiguredCommercialFaceEmbedder`) | See `MODEL_CARD.md` §5 | **BLOCKER (if Known People enabled)** | Public pretrained weights (`InsightFace`, `GhostFaceNet-V2`, `SFace`, `EdgeFace`) rely on non-commercial datasets (`MS-Celeb-1M`, `WebFace260M`, `Glint360K`). Options: (1) Train clean weights on `DigiFace-1M` (`CC-BY-4.0`); (2) License commercial OEM face SDK; or (3) Disable Known People enrollment UI in v1 commercial build. |

---

## 6. Stress & UI Monkey Summary

- **Automated ViewModel & State Fuzz (`VERIFIED-AUTOMATED`):** `StressAndMonkeyTest.fuzzRun500EventsNoCrashOrUnboundedGrowth` runs 500 seeded random transitions across navigation screens, `VideoReplayFrameSource` / detector switches, speech controller errors & interruptions, face registration prompts, scene cancel/timeout paths, lifecycle pauses, and `TRIM_MEMORY_RUNNING_CRITICAL` callbacks (`0` uncaught exceptions, bounded JVM memory).
- **On-Device 30-Minute Stress Soak & OS `adb shell monkey` (`NEEDS-DEVICE`):** Launch `BenchmarkScreen` (`--ez debug_benchmark true`) -> tap **30-Minute Stress Soak** to record live device frame count, `errorCount`, `mainThreadStallsOver500Ms`, `startMemoryMb`/`peakMemoryMb`/`endMemoryMb`, battery drop %, and `PowerManager` thermal state transitions (`benchmark_*.json`), followed by `adb shell monkey -p org.drishtimitra.app --pct-syskeys 0 --throttle 150 -v 2000`.
