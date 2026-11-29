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

- **Two real, user-selectable on-device detectors (`Detector` interface):**
  1. **EfficientDet-Lite2 (default, Apache-2.0):** int8 quantized COCO detector, 7.5 MB, bundled in `app/src/main/assets/efficientdet_lite2_int8.tflite` and run on CPU via MediaPipe Tasks Vision (`0.10.35`).
  2. **YOLO26n LiteRT FP16 (second selectable detector, AGPL-3.0):** Ultralytics YOLO26 nano end-to-end COCO detector, 10.4 MB, bundled in `app/src/main/assets/yolo26n.tflite` and run on CPU (with XNNPACK) via Google's official LiteRT runtime (`com.google.ai.edge.litert:litert:1.4.2`). `Yolo26DetectorEngine` inspects the actual input (`[1, 3, 640, 640]` NCHW `float32`) and output (`[1, 300, 6]` end-to-end `[x1, y1, x2, y2, conf, class_id]`) tensor shapes at runtime via `YoloTensorLayout.inspect(...)`, applies aspect-ratio-preserving letterbox preprocessing, decodes end-to-end detections directly without redundant NMS (executing class-aware NMS only if a dense anchor grid tensor is detected at runtime), and maps 0-indexed COCO class IDs into the existing spoken indoor vocabulary (`ObjectKind.fromCocoClassId`) and alert policy (`DetectionPolicy`, `AlertTracker`).
  - **Switching & Persistence:** Users can switch between **EfficientDet-Lite2** and **YOLO26n** in **Settings** (`SettingsScreen`) or by saying the voice command **“मॉडल बदलो” / “switch model”**, and the selection is persisted in `SharedPreferences`.
  - **⚠️ License Warning:** Ultralytics YOLO26n (`yolo26n.tflite`) is licensed under **AGPL-3.0** unless a commercial license is obtained from Ultralytics. It **must be removed before any commercial or closed-source release**.
- **Real on-device inference:** MediaPipe Tasks Vision (`0.10.35`) and Google AI Edge LiteRT (`1.4.2`) on CPU. No network, Play Services, accounts, or cloud calls.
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
  interface and `DetectorFactory`/`DetectorConfig`/`DetectorModelChoice`, with
  `ObjectDetectorEngine` (EfficientDet-Lite2 int8) as the default implementation
  and `Yolo26DetectorEngine` (YOLO26n LiteRT FP16) registered alongside it.
- **On-demand scene explanation (Phase 2):** long-pressing anywhere on the main
  screen triggers an immediate haptic pulse and short accessibility earcon,
  takes a copied `Bitmap` snapshot from `FrameSource.snapshotLatestBitmap()`,
  pauses automatic detector alerts (and announces that they are paused), and
  runs an on-device vision-language model (`gemma-4-E2B-it.litertlm`, Apache-2.0)
  via Google's LiteRT-LM Kotlin API (`com.google.ai.edge.litertlm:litertlm-android:0.16.1`,
  using `EngineConfig(..., maxNumTokens = 2048, visionBackend = Backend.GPU())`
  with automatic CPU fallback and `Contents.of(Content.ImageBytes(...), Content.Text(...))`).
  The prompt is grounded with the detector's current confirmed objects
  (object label, direction, and coarse distance band) and instructs the model to
  describe only what is visible, mention rough positions, say `"मुझे पक्का नहीं पता"`
  / `"I'm not sure"` when uncertain, and never claim a path is clear or safe.
  The response is sanitized by `SceneSafetySanitizer` and streamed to TTS
  sentence by sentence, with a 45-second timeout (`withTimeout(45_000L)`) and
  instant tap-to-cancel (`conversation.cancelProcess()`). Each stage
  (`ModelFilePresent`, `FrameCaptured`, `ModelLoaded (time taken)`,
  `InferenceStarted`, `FirstToken`, `Finished`, or `Error`/`Timeout`/`ModelMissing`/`ModelLoadFailed`)
  is logged under tag `DrishtiScene` with free memory and thermal state
  (`PowerManager.getCurrentThermalStatus()`), announced aloud in the user's
  language (configurable), and displayed on **Scene Explanation Debug**
  (`SceneDebugScreen`) in Settings. If the 2.58 GB model is missing or fails to
  load, the app says so aloud in the user's language (`hi-IN` or `en-IN`). On
  low-memory devices, `MemoryGuard` and `OutOfMemoryError` recovery fall back
  gracefully to a spoken detector summary without crashing.
- **On-device text reading — "पढ़ें / Read" (Phase 3):** tap the large **पढ़ें / Read**
  button on the main screen (or tap **Voice** and say “पढ़ो” / “क्या लिखा है” /
  “read text”) to read signs, labels, or printed text using the latest analysis
  frame (`FrameSource.snapshotLatestBitmap()`, no second camera capture). Text
  recognition uses Google ML Kit's bundled offline Devanagari + Latin recognizer
  (`com.google.mlkit:text-recognition-devanagari:16.0.1`), which statically
  bundles both `Deva_ctc` and `Latn_ctc` OCR models inside the APK. `TextReadingPolicy`
  sorts recognized lines in natural top-to-bottom, left-to-right reading order,
  skips low-confidence or single-symbol background noise, detects whether each
  line is Devanagari or Latin so TTS speaks each line in the right language
  via a sequential utterance queue in `SpeechController`, and checks Laplacian
  sharpness variance and frame-edge margins—asking the user to steady or move
  the phone if the text is blurry or cut off at an edge.
- **Voice-first, privacy-first Known People architecture (Phase 4):**
  - **OFF by default:** Enabled only after a spoken and on-screen consent step in
    Onboarding or Settings (`hi-IN` and `en-IN`). Can be turned off anytime by
    voice (`"चेहरा पहचान बंद करो"` / `"turn off face recognition"`).
  - **Battery-aware face pipeline:** Runs only when the primary object detector
    reports a `PERSON`, at a reduced rate (`>= 650 ms`), skipping small (`< 12%`)
    or blurry faces. Uses MediaPipe BlazeFace short-range (`blaze_face_short_range.tflite`,
    Apache-2.0) for face detection and 6-keypoint eye alignment (`112x112`).
  - **Step 0 License Gate for face embeddings:** Because popular pretrained
    open-weight face-embedding models (`InsightFace`, `MobileFaceNet`,
    `GhostFaceNets`, `SFace`, `EdgeFace`) rely on non-commercial training
    datasets (`MS-Celeb-1M` / `MS1MV2` / `Glint360K` / `WebFace260M`), no
    unlicensed face-embedding weights are bundled. Everything is implemented
    behind the `FaceEmbedder` interface (`MediaPipeFaceEmbedder.createOrFallback`
    loading an external `face_embedder.tflite` via MediaPipe `ImageEmbedder` if
    sideloaded, falling back to `UnconfiguredCommercialFaceEmbedder`, and
    `FakeFaceEmbedder` for tests and debug inspection). If the embedding model
    is missing when a face is detected (or when Known People is turned on), the
    app announces this aloud (`PhraseBook.faceEmbeddingModelMissing`) rather
    than failing silently. See [MODEL_CARD.md](MODEL_CARD.md) for the ranked
    candidate table.
  - **Conservative matching & tentative announcements:** `FaceMatchingPolicy`
    and `KnownPersonTracker` require cosine similarity `>= 0.72`, a `>= 0.08`
    margin over the second-best person, `3` consecutive frame agreements, and a
    `60 s` per-person cooldown, announcing at most 3 people as `"शायद <name>"` /
    `"Looks like <name>"` with direction and distance band.
  - **Explicit registration state machine & voice deletion:** `FaceRegistrationStateMachine`
    transitions explicitly through:
    `Idle -> UnknownFaceStable -> AskRegister ("Someone new. Register them?") -> AwaitYesNo (voice) -> AwaitName (voice) -> ConfirmName (read back, yes/no) -> Save`.
    It offers registration at most once per tracked close, stable, clear unknown
    face, suppresses re-asking for that person for the session when the user
    says `"नहीं"` / `"no"`, times out after 10 seconds of silence (and says so
    aloud), supports `"आज फिर मत पूछो"` / `"don't ask again today"`, and
    immediately zeros temporary embeddings on decline, cancellation,
    interruption, or timeout. All face pipeline and state machine transitions are
    logged under tag `DrishtiFace`, and **Face Pipeline Debug** (`FaceDebugScreen`)
    in Settings displays the current state machine state and last embedding
    similarity. Supports voice deletion (`"<name> को भूल जाओ"` / `"forget <name>"`
    and `"सबको हटाओ"` / `"delete everyone"`).
  - **Encrypted local store & PIN-protected Caregiver Mode:** `EncryptedFaceStore`
    encrypts embeddings, names, and optional `64x64` thumbnails at rest using a
    256-bit AES-GCM key in the Android Keystore (`noBackupFilesDir`, excluded in
    `backup_rules.xml` and `data_extraction_rules.xml`). `CaregiverScreen`
    (`FLAG_SECURE`) uses `CaregiverPinManager` (`PBKDF2WithHmacSHA256`, 120,000
    iterations, 5-attempt lockout) for viewing, renaming, deleting, and typing
    names as a fallback. See [FACE_DATA_POLICY.md](FACE_DATA_POLICY.md).
- **Debug-only evaluation harness:** `DetectorEvaluator`, `FaceEvaluator`, and
  the debug-only `DebugEvaluationScreen` (`FLAG_SECURE`) measure per-class
  object detection precision/recall and on-device inference latency for **both**
  `EfficientDet-Lite2` and `YOLO26n` side-by-side, as well as face recognition
  False Accept Rate (FAR) / False Reject Rate (FRR) on local folders of test
  images—with zero synthetic numbers.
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
- **Push-to-talk voice commands:** press the **Volume-Up key**, **double-tap**
  anywhere on the main screen, or tap **बोलें / Voice** to start listening. TTS is
  stopped immediately before listening, exclusive transient audio focus
  (`AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE`) is requested, and TTS never speaks while
  listening. `VoiceCommandMatcher` supports Hindi (`hi-IN` Devanagari and Romanized)
  and English (`en-IN`) with edit-distance fuzzy matching for:
  - **describe scene** (“आस-पास क्या है”, “दृश्य बताओ”, “what is around me”, “describe scene”)
  - **read text** (“पढ़ो”, “क्या लिखा है”, “read text”)
  - **switch model** (“मॉडल बदलो”, “switch model”)
  - **repeat** (“फिर से बोलो”, “दोहराओ”, “repeat”)
  - **stop** (“रुको”, “बंद करो”, “stop”)
  - **yes** (“हाँ”, “yes”) and **no** (“नहीं”, “no”)
  - Known People controls (“`<name>` को भूल जाओ” / “forget `<name>`”, “सबको हटाओ” /
    “delete everyone”, “चेहरा पहचान बंद करो” / “turn off face recognition”).
  Every `SpeechRecognizer` error code (`ERROR_NO_MATCH`, `ERROR_SPEECH_TIMEOUT`,
  `ERROR_RECOGNIZER_BUSY`, `ERROR_NETWORK`, `ERROR_INSUFFICIENT_PERMISSIONS`,
  language-pack errors, etc.) is handled with a short spoken message and clean
  state reset (logged under tag `DrishtiVoice`), and **Voice Command Debug**
  (`VoiceDebugScreen`) in Settings displays the last recognized text, active
  language, and real-time recognizer state.
- **Privacy:** the app has no `INTERNET` permission, saves no full camera frames
  or audio, and stores preferences and opt-in encrypted face embeddings locally
  on the device only.
- **Release QA & Diagnostic Tooling:**
  - **Device Self-Test Screen (`SelfTestScreen`):** single-button sequential check verifying permissions, Hindi/English TTS, speech recognition & offline packs, asset SHA-256 digests vs `MODEL_CARD.md`, warm-up runs on `EfficientDet-Lite2`, `YOLO26n`, BlazeFace, ML Kit OCR, Scene VLM, AndroidKeyStore AES-GCM round-trip, free RAM, and thermal state—speaking pass/fail counts and naming the exact fix for any failure.
  - **Benchmark & Soak Runner (`BenchmarkScreen`):** measures `N=300` live frames for both `EfficientDet-Lite2` and `YOLO26n` (average/p95 latency, effective FPS, peak heap/native memory, temp delta, thermal transitions) plus `10-min` battery-drop and `30-min` stress soak runs, exporting JSON + screenshot-ready tables with device model and Android version.
  - **Repeatable Video Replay Demo Mode (`VideoReplayFrameSource`):** replays a local demo `.mp4` through the standard `FrameSource` pipeline via `ACTION_OPEN_DOCUMENT` (zero storage permissions) so live demos and regression checks are repeatable; see [DEMO_SCRIPT.md](DEMO_SCRIPT.md).
  - **Dataset Validation & Evaluation (`scripts/generate_eval_report.py`):** extends `DetectorEvaluator` with normalized distance-band accuracy (exact & ±1 band) on Indian indoor/outdoor scenes and renders Markdown tables strictly from real device exports (zero synthetic numbers).
  - See [TESTING.md](TESTING.md) (test matrix, defect list, and dependency/model license audit) and [KNOWN_LIMITATIONS.md](KNOWN_LIMITATIONS.md).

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
  MainActivity.kt              permissions, Volume-Up push-to-talk, screen routing, keep-screen-on
  ui/
    DrishtiViewModel.kt        detector lifecycle, speech, state, haptics
    OnboardingScreen.kt        privacy + safety + how-to + Known People consent
    MainScreen.kt              camera preview + primary/secondary actions + double-tap push-to-talk
    SettingsScreen.kt          language, speed, alerts, Known People, scene model, voice debug, safety, about
    CaregiverScreen.kt         PIN-protected Caregiver Mode with FLAG_SECURE
    VoiceDebugScreen.kt        last recognized text, language, recognizer state & push-to-talk test
    FaceDebugScreen.kt         current face state machine state, last embedding similarity & DrishtiFace diagnostics
    SceneDebugScreen.kt        stage-by-stage VLM timings, model presence, memory/thermal state & DrishtiScene diagnostics
    PermissionScreen.kt        camera permission recovery
    DebugEvaluationScreen.kt   debug-only object & face (FAR/FRR) evaluation screen
    CameraPreview.kt           CameraX preview + ImageAnalysis binding
    Common.kt                  shared accessible components
  domain/
    DrishtiModels.kt           vocabulary, spatial bands, spoken-text model
    VoiceCommandMatcher.kt     Hindi/English voice command matcher with edit-distance fuzzy matching
    KnownPeopleModels.kt       pure Kotlin models for face detection, matching & tracking
    FaceMatchingPolicy.kt      cosine threshold, margin, 3-frame agreement & 60s cooldowns
    FaceRegistrationStateMachine.kt  one-time registration offer, capture, confirm & zeroing
    CaregiverPinManager.kt     PBKDF2-HMAC-SHA256 salted PIN hashing & 5-attempt lockout
    DistanceEstimator.kt       DistanceEstimator + bounding-box & ARCore Depth seam
    DetectionPolicy.kt         box -> direction/distance/path decision
    AlertTracker.kt            temporal confirmation + anti-chatter
    PhraseBook.kt              all Hindi/English copy
  vision/
    FrameSource.kt             FrameSource + PhoneCamera & RemoteCamera stub + snapshotLatestBitmap()
    Detector.kt                Detector interface, DetectorConfig, DetectorModelChoice, DetectorFactory
    ObjectDetectorEngine.kt    MediaPipe EfficientDet-Lite2 Detector implementation
    Yolo26DetectorEngine.kt    LiteRT YOLO26n Detector implementation (runtime tensor inspection, NCHW letterbox, end-to-end / conditional NMS)
    DetectorEvaluator.kt       labelled-folder precision/recall & latency harness
    SceneModelStore.kt         consented one-time .litertlm model store, resumable .part copy & SHA-256 verification
    SceneExplainer.kt          LiteRT-LM Gemma 4 E2B runner, grounded prompt, sentence streamer & safety sanitizer
    TextReader.kt              ML Kit bundled Devanagari + Latin OCR reader & TextReadingPolicy
    FacePipeline.kt            MediaPipe BlazeFace detector, FaceAligner, FaceEmbedder & throttled runner
    EncryptedFaceStore.kt      Android Keystore AES-256-GCM encrypted face store in noBackupFilesDir
    FaceEvaluator.kt           debug-only FAR/FRR face evaluation harness
    CameraAnalyzer.kt          FrameSource consumer + detector runner
  speech/
    SpeechController.kt        TTS queue, earcon, audio focus, push-to-talk STT & DrishtiVoice logging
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
sanitization, low-memory fallback, OCR reading order and cutoff/blur guidance,
Known People cosine matching thresholds/margins, multi-frame agreement,
per-person cooldowns, the registration state machine, voice deletion, AES-GCM
encrypted store round-trips, PBKDF2 PIN lockout, FAR/FRR evaluation, and the
main UI screens.

## Model provenance

1. **Bundled Object Detector 1 (Default):**
   - **Model:** EfficientDet-Lite2, int8, COCO (90-class detector).
   - **Source:** MediaPipe model page / Google Cloud Storage:
     `https://storage.googleapis.com/mediapipe-models/object_detector/efficientdet_lite2/int8/1/efficientdet_lite2.tflite`
   - **License:** Apache 2.0 (TensorFlow model garden).
   - **SHA-256:** `b3f50554cb0ea559e90328845f7d9ba4d13c8bff372914d24e06bc8bb72fa896`
   - **Runtime:** `com.google.mediapipe:tasks-vision:0.10.35`.

2. **Bundled Object Detector 2 (User-Selectable via Settings or `"switch model"`):**
   - **Model:** Ultralytics YOLO26n LiteRT FP16 (`yolo26n.tflite`, 10,363,712 bytes, COCO 80-class detector).
   - **Source:** `https://huggingface.co/Arm/yolo26n-fp16-litert/resolve/main/yolo26n_conv2d_f16_weights.tflite` (converted from Ultralytics `yolo26n.pt` `https://github.com/ultralytics/assets/releases/download/v8.4.0/yolo26n.pt`).
   - **License:** **AGPL-3.0** (unless a commercial license is obtained from Ultralytics). **WARNING: This model must be removed before any commercial or closed-source release.**
   - **SHA-256:** `474db10fde475b40d5cd74901e36781d2a8df3597b1a8a9c6751e893a63d053b`
   - **Runtime:** `com.google.ai.edge.litert:litert:1.4.2`.

3. **Bundled Face Detector (Phase 4 Known People):**
   - **Model:** MediaPipe BlazeFace Short-Range (`blaze_face_short_range.tflite`, float16, 229,746 bytes).
   - **Source:** `https://storage.googleapis.com/mediapipe-models/face_detector/blaze_face_short_range/float16/1/blaze_face_short_range.tflite`
   - **License:** Apache 2.0.
   - **SHA-256:** `b4578f35940bf5a1a655214a1cce5cab13eba73c1297cd78e1a04c2380b0152f`
   - **Runtime:** `com.google.mediapipe:tasks-vision:0.10.35` (`FaceDetector`).

3. **Bundled Devanagari & Latin Text Recognizer (Phase 3 Read Text):**
   - **Model & Runtime:** `com.google.mlkit:text-recognition-devanagari:16.0.1` + `com.google.mlkit:text-recognition-bundled-common:17.0.0`.
   - **License:** ML Kit Terms of Service.

4. **Optional On-Device Scene Explanation VLM (User-Consented Install / Sideload):**
   - **Model:** Gemma 4 E2B Instruction-Tuned LiteRT-LM (`gemma-4-E2B-it.litertlm`, 2,588,147,712 bytes).
   - **Source:** `https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm`
   - **License:** Apache 2.0.
   - **SHA-256:** `181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c`
   - **Runtime:** `com.google.ai.edge.litertlm:litertlm-android:0.16.1`.
   - **Evaluation status and failure modes:** see [MODEL_CARD.md](MODEL_CARD.md).

## Privacy details

The app itself declares no `INTERNET` permission. Camera frames are converted to
bitmaps in memory, passed to the local model, and released. No full camera frame
or audio is written to disk. Opt-in Known People embeddings are encrypted with
Android Keystore AES-256-GCM in no-backup storage. See [PRIVACY.md](PRIVACY.md)
and [FACE_DATA_POLICY.md](FACE_DATA_POLICY.md) for the full notices.

## License

The app source is licensed under the Apache License 2.0. See [LICENSE](LICENSE)
and [NOTICE](NOTICE). The bundled fonts are under the SIL Open Font License 1.1;
see the files in [licenses/](licenses/).
