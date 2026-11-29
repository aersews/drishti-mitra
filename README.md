# Drishti Mitra (दृष्टि मित्र) 2.0

**An offline, audio-first indoor object detector for blind and low-vision Android users.**

Drishti Mitra uses a real on-device object detector, a short temporal filter, and
Hindi/English speech to describe nearby objects. It is deliberately quiet: it
announces a confirmed object in the central walking path, and it never repeats a
static object every few seconds. The user can always ask for a fresh description
with one large button.

The previous demo-scene/benchmark shell and its synthetic accuracy numbers have
been removed. This version ships an actual detector and reports only what the
app can honestly measure.

---

## What is real in this version

- **Real detector:** EfficientDet-Lite2 (int8, COCO), 7.5 MB, bundled in
  `app/src/main/assets/efficientdet_lite2_int8.tflite`.
- **Real on-device inference:** MediaPipe Tasks Vision on CPU. No network, Play
  Services, accounts, or cloud calls. Its arm64 native library is 16 KB page-size
  aligned, so it is compatible with newer Android devices.
- **Camera & FrameSource pipeline:** all vision code consumes frames exclusively
  through a `FrameSource` interface (`PhoneCameraFrameSource` backed by CameraX
  `ImageAnalysis` with `STRATEGY_KEEP_ONLY_LATEST`, 4:3 analysis, and
  display-rotation handling, plus a stub `RemoteCameraFrameSource` for a future
  Wi-Fi/BLE spectacle camera). `FrameSource.snapshotLatestBitmap()` returns a
  defensive copy of the latest oriented analysis frame so on-demand tasks never
  open a second camera capture or block the camera executor. When the phone is
  moving, analysis runs at roughly 5–6 fresh results per second (`180 ms`
  interval); when `StationaryFrameMonitor` detects a stationary scene, it
  relaxes to ~2.2 FPS (`450 ms` interval) to save battery and thermal headroom.
- **Swappable Detector abstraction:** object detection sits behind a `Detector`
  interface and `DetectorFactory`/`DetectorConfig`, with `ObjectDetectorEngine`
  (EfficientDet-Lite2 int8) as the default implementation.
- **On-demand scene explanation (Phase 2):** long-pressing anywhere on the main
  screen triggers an immediate haptic pulse and short accessibility earcon,
  takes a copied `Bitmap` snapshot from `FrameSource.snapshotLatestBitmap()`,
  pauses automatic detector alerts (and announces that they are paused), and
  runs an on-device vision-language model (`gemma-4-E2B-it.litertlm`, Apache-2.0)
  via Google's LiteRT-LM Kotlin API (`com.google.ai.edge.litertlm:litertlm-android:0.10.2`).
  The prompt is grounded with the detector's current confirmed objects
  (object label, direction, and coarse distance band) and instructs the model to
  describe only what is visible, mention rough positions, say `"मुझे पक्का नहीं पता"`
  / `"I'm not sure"` when uncertain, and never claim a path is clear or safe.
  The response is sanitized by `SceneSafetySanitizer` and streamed to TTS
  sentence by sentence. Tapping anywhere on the screen cancels an active
  explanation. If the 2.58 GB model is not installed yet, the app says so aloud
  and guides the user to the explicit, consented one-time setup in Settings (or
  ADB sideloading). On low-memory devices, `MemoryGuard` and `OutOfMemoryError`
  recovery fall back gracefully to a spoken detector summary without crashing.
- **On-device text reading — "पढ़ें / Read" (Phase 3):** tap the large **पढ़ें / Read**
  button on the main screen (or tap **Voice** and say “पढ़ो” / “क्या लिखा है” /
  “read text”) to read signs, labels, or printed text using the latest analysis
  frame (`FrameSource.snapshotLatestBitmap()`, no second camera capture). Text
  recognition uses Google ML Kit's bundled offline Devanagari + Latin recognizer
  (`com.google.mlkit:text-recognition-devanagari:16.0.1`), which statically
  bundles both `Deva_ctc` and `Latn_ctc` OCR models inside the APK. `TextReadingPolicy`
  sorts recognized lines in natural top-to-bottom, left-to-right reading order,
  skips low-confidence or single-symbol background noise, detects whether each
  line is Devanagari or Latin so TTS speaks each line in the right language, and
  checks Laplacian sharpness variance and frame-edge margins—asking the user to
  steady or move the phone if the text is blurry or cut off at an edge.
- **Debug-only evaluation harness:** `DetectorEvaluator` and the debug-only
  `DebugEvaluationScreen` run the active `Detector` over a local folder of
  labelled images (`annotations.csv` or per-class subfolders) and report real
  measured per-class precision, recall, and average inference latency on the
  current device—with zero synthetic numbers.
- **Short temporal filter:** an object must be seen twice or arrive with high
  confidence before it can trigger an automatic warning.
- **Anti-chatter policy:** a static object is announced once. It is announced
  again only if it moves significantly or becomes closer. The user can request
  a new description at any time.
- **Path-aware priority:** a low object whose foot point is in the central
  corridor is treated as an obstacle. Side objects are described on request but
  do not constantly interrupt.
- **Audio-first UI for blind users:** one 96 dp primary button, three 68 dp
  secondary buttons (**पढ़ें / Read**, **बोलें / Voice**, **सेटिंग्स / Settings**),
  large text, high contrast, live-region announcements, haptics, screen-on while
  the camera is active, and audio focus.
- **Hindi-first + English fallback:** Hindi (`hi-IN`) is the default. If the
  phone has no Hindi TTS voice, the app automatically switches to English and
  says so in Settings.
- **Voice command:** tap **Voice** and say “आस-पास क्या है” / “what is around
  me” for nearby objects, or “पढ़ो” / “read text” to read visible text. A failed
  recognition does **not** silently trigger a description; the big buttons are
  always available.
- **Privacy:** the app has no `INTERNET` permission, saves no photos or audio,
  and only records preferences (language, speed, toggles) locally.

## What it detects

The detector is trained on COCO. The app maps a deliberately small subset to
spoken words:

| Hindi | English | COCO label |
|---|---|---|
| व्यक्ति | person | person |
| कुर्सी | chair | chair |
| सोफ़ा | sofa | couch |
| मेज़ | table | dining table |
| बिस्तर | bed | bed |
| बेंच | bench | bench |
| शौचालय | toilet | toilet |
| फ्रिज | refrigerator | refrigerator |
| ओवन | oven | oven / microwave |
| सिंक | sink | sink |
| बैग | bag | backpack / handbag / suitcase |
| पौधा | plant | potted plant |
| टीवी | television | tv |
| लैपटॉप | laptop | laptop |
| बोतल | bottle | bottle |
| कप | cup | cup / wine glass |
| कटोरा | bowl | bowl |
| फ़ोन | phone | cell phone |
| किताब | book | book |
| फूलदान | vase | vase |

Anything outside that list is ignored. A shorter vocabulary is intentional:
hearing “traffic light” or “sports ball” indoors is confusing.

## What it cannot detect

**This is not a white-cane replacement.** The model cannot detect:

- stairs or individual steps;
- drop-offs, ledges, or heights;
- open drains or potholes;
- wet floors, cables, or thin low obstacles;
- doors as a class (COCO has no `door` label);
- glass, mirrors, or transparent barriers.

Those limitations are stated in the onboarding flow, the persistent safety
footnote, and the Settings screen. The app never says a path is clear, safe, or
free of obstacles.

A future version can add a custom indoor model for doors/steps. That requires a
trained model and a real validation set; a COCO detector alone cannot honestly
provide it.

## Distance and direction

The app reports coarse bands, not metres:

- **बहुत पास / very close**
- **पास / close**
- **थोड़ी दूर / a little far**
- **दूर / far**

Distance estimation is abstracted behind `DistanceEstimator`:
- `BoundingBoxDistanceEstimator` (default): infers coarse distance from
  bounding-box height relative to a class-specific size prior, plus how low the
  box sits in the frame. It is a monocular approximation. Partial occlusion and
  unusual camera angles can move an object by one band. This is why the app says
  “close”, not “1.0 metre”.
- `ArCoreDepthDistanceEstimator` (seam for depth-capable devices): accepts an
  optional `DepthSample` when depth hardware/ARCore Depth is active and maps it
  to the same four coarse spoken bands, falling back to
  `BoundingBoxDistanceEstimator` whenever depth is unavailable or low-confidence.

Direction is the object's horizontal position in the camera frame:
left / ahead / right. It is relative to the phone, not a compass bearing.

## Safety behaviour

1. **Automatic warnings only for confirmed central-path objects, close people,
   and very-close side objects.** A single flicker does not speak.
2. **No periodic repeat.** Once a static chair has been announced, it stays
   quiet. A second person on the other side is a separate track and can be
   announced.
3. **Closer is new information.** If an object moves into a closer band, it can
   be announced again.
4. **Stop only for very close path objects.** “रुकें / Stop” is reserved for a
   confirmed obstacle in the central path at the closest band.
5. **No false safety claim.** With no detections the app says:
   “सामने कोई वस्तु नहीं दिखी। सीढ़ियाँ या गड्ढे नहीं दिख सकते। छड़ी का उपयोग करें।”
   / “No object detected ahead. I cannot detect steps or drop-offs. Use your
   cane.”
6. **Do not talk over the user.** While the microphone is listening, only a
   very-close central hazard may interrupt.

## Project structure

```
app/src/main/java/org/drishtimitra/app/
  MainActivity.kt              permissions, screen routing, keep-screen-on
  ui/
    DrishtiViewModel.kt        detector lifecycle, speech, state, haptics
    OnboardingScreen.kt        privacy + safety + how-to
    MainScreen.kt              camera preview + one primary action
    SettingsScreen.kt          language, speed, alerts, safety, about
    PermissionScreen.kt        camera permission recovery
    DebugEvaluationScreen.kt   debug-only on-device dataset evaluation screen
    CameraPreview.kt           CameraX preview + ImageAnalysis binding
    Common.kt                  shared accessible components
  domain/
    DrishtiModels.kt           vocabulary, spatial bands, spoken-text model
    DistanceEstimator.kt       DistanceEstimator + bounding-box & ARCore Depth seam
    DetectionPolicy.kt         box -> direction/distance/path decision
    AlertTracker.kt            temporal confirmation + anti-chatter
    PhraseBook.kt              all Hindi/English copy
  vision/
    FrameSource.kt             FrameSource + PhoneCamera & RemoteCamera stub + snapshotLatestBitmap()
    Detector.kt                Detector interface, DetectorConfig, DetectorFactory
    ObjectDetectorEngine.kt    MediaPipe EfficientDet-Lite2 Detector implementation
    DetectorEvaluator.kt       labelled-folder precision/recall & latency harness
    SceneModelStore.kt         consented one-time .litertlm model store, resumable .part copy & SHA-256 verification
    SceneExplainer.kt          LiteRT-LM Gemma 4 E2B runner, grounded prompt, sentence streamer & safety sanitizer
    CameraAnalyzer.kt          FrameSource consumer + detector runner
  speech/
    SpeechController.kt        TTS, earcon, sentence streaming, audio focus, offline-preferred STT
```

## Build

Requirements: JDK 17, Android SDK 36, Gradle 9.3+.

```bash
# with Android Studio: open the project and press Run
# command line:
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/Android/Sdk
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Unit and Robolectric UI tests:

```bash
./gradlew :app:testDebugUnitTest
```

The tests cover direction/distance/path policy, label mapping, the anti-chatter
tracker, forbidden safety wording, `FrameSource.snapshotLatestBitmap()`,
grounded VLM prompt construction, sentence-by-sentence streaming, safety
sanitization, low-memory fallback, and the main UI screens. The detector and VLM
should also be checked on a real phone in real rooms before field use.

## Model provenance

1. **Bundled Object Detector:**
   - **Model:** EfficientDet-Lite2, int8, COCO (90-class detector).
   - **Source:** MediaPipe model page / Google Cloud Storage:
     `https://storage.googleapis.com/mediapipe-models/object_detector/efficientdet_lite2/int8/1/efficientdet_lite2.tflite`
   - **License:** Apache 2.0 (TensorFlow model garden).
   - **SHA-256:** `b3f50554cb0ea559e90328845f7d9ba4d13c8bff372914d24e06bc8bb72fa896`
   - **Runtime:** `com.google.mediapipe:tasks-vision:0.10.35`.

2. **Optional On-Device Scene Explanation VLM (User-Consented Install / Sideload):**
   - **Model:** Gemma 4 E2B Instruction-Tuned LiteRT-LM (`gemma-4-E2B-it.litertlm`, 2,588,147,712 bytes).
   - **Source:** `https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm`
   - **License:** Apache 2.0.
   - **SHA-256:** `181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c`
   - **Runtime:** `com.google.ai.edge.litertlm:litertlm-android:0.10.2`.
   - **Sideloading via ADB (no browser required):**
     ```bash
     adb push gemma-4-E2B-it.litertlm /sdcard/Download/gemma-4-E2B-it.litertlm
     # Then select the file in Drishti Mitra -> Settings -> Scene explanation model,
     # or on debug builds push directly into files/models/gemma-4-E2B-it.litertlm
     ```
   - **Evaluation status and failure modes:** see [MODEL_CARD.md](MODEL_CARD.md).

## Privacy details

The app itself declares no `INTERNET` permission. Camera frames are converted to
bitmaps in memory, passed to the local model, and released. No image or audio is
written to disk. See [PRIVACY.md](PRIVACY.md) for the full notice.

Android's `SpeechRecognizer` and `TextToSpeech` are **system services**. If the
phone has an offline Hindi/English voice pack installed, they work offline.
Otherwise the system service may use the network; the app cannot control that.
The onboarding copy states this distinction instead of claiming that every
system speech service is offline.

## License

The app source is licensed under the Apache License 2.0. See [LICENSE](LICENSE)
and [NOTICE](NOTICE). The bundled fonts are under the SIL Open Font License 1.1;
see the files in [licenses/](licenses/).
