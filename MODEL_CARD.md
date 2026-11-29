# Model Card — Drishti Mitra 2.0

## Models

### 1. Real-Time Object Detectors (Bundled in APK, User-Selectable via `Detector` Interface)

#### 1a. EfficientDet-Lite2 (Default Detector)

- **Name:** EfficientDet-Lite2 object detection, int8 quantized (`efficientdet_lite2_int8.tflite`).
- **Architecture:** EfficientDet-Lite2 with a COCO classification head.
- **Input:** RGB image, resized by the runtime to the model's expected input.
- **Output:** Bounding boxes, class IDs, and confidence scores for 90 COCO
  categories.
- **Size:** 7,515,971 bytes.
- **Runtime:** MediaPipe Tasks Vision 0.10.35, CPU.
- **Source:** MediaPipe model distribution:
  `https://storage.googleapis.com/mediapipe-models/object_detector/efficientdet_lite2/int8/1/efficientdet_lite2.tflite`
- **Checksum (SHA-256):** `b3f50554cb0ea559e90328845f7d9ba4d13c8bff372914d24e06bc8bb72fa896`
- **License:** Apache License 2.0.

#### 1b. YOLO26n LiteRT FP16 (Second User-Selectable Detector)

- **Name:** Ultralytics YOLO26n LiteRT FP16 (`yolo26n.tflite`).
- **Architecture:** Ultralytics YOLO26 nano end-to-end (NMS-free one-to-one head) 80-class COCO object detector exported to Google LiteRT `.tflite` format via `litert-torch`.
- **Input (inspected at runtime):** `FLOAT32` NCHW tensor of shape `[1, 3, 640, 640]` (planar RGB channels normalized to `[0.0, 1.0]`, prepared with aspect-ratio-preserving letterbox scaling and `rgb(114, 114, 114)` grey padding). `Yolo26DetectorEngine` inspects `interpreter.getInputTensor(0).shape()` and `interpreter.getOutputTensor(0).shape()` at runtime via `YoloTensorLayout.inspect(...)` rather than assuming fixed dimensions.
- **Output (inspected at runtime):** `FLOAT32` tensor of shape `[1, 300, 6]` where each row is `[x1, y1, x2, y2, confidence, class_id]` in letterboxed `640x640` pixel coordinates. Because the runtime-inspected shape is `[1, 300, 6]` (`OutputFormat.END_TO_END_N_6`, `requiresNms == false`), post-processing un-letterboxes detections directly without redundant NMS; class-aware Non-Maximum Suppression (`YoloPostProcessor.applyClassAwareNms`) is executed only when the runtime output tensor is a dense anchor grid (`[1, 84, 8400]` or `[1, 8400, 84]`).
- **Vocabulary Mapping:** Standard 0-indexed 80-class COCO IDs are mapped via `ObjectKind.fromCocoClassId(classId)` into the same 20 curated spoken indoor objects and `DetectionPolicy` / `AlertTracker` pipeline as EfficientDet-Lite2.
- **Size:** 10,363,712 bytes.
- **Runtime:** Google AI Edge LiteRT (`com.google.ai.edge.litert:litert:1.4.2`, Apache-2.0), CPU with XNNPACK delegate (`4` threads).
- **Source:**
  - LiteRT `.tflite` export (Arm / Ultralytics):
    `https://huggingface.co/Arm/yolo26n-fp16-litert/resolve/main/yolo26n_conv2d_f16_weights.tflite`
  - Upstream PyTorch weights (Ultralytics v8.4.0):
    `https://github.com/ultralytics/assets/releases/download/v8.4.0/yolo26n.pt`
- **Checksum (SHA-256):** `474db10fde475b40d5cd74901e36781d2a8df3597b1a8a9c6751e893a63d053b`
- **License:** **GNU Affero General Public License v3.0 (AGPL-3.0)** (or a separate commercial Ultralytics Enterprise License).
- **⚠️ CRITICAL COMMERCIAL & CLOSED-SOURCE RELEASE WARNING:**
  > **Ultralytics YOLO26n is licensed under AGPL-3.0 unless a separate commercial license is obtained from Ultralytics.**
  > **Unlike the rest of Drishti Mitra (which is Apache-2.0), bundling `app/src/main/assets/yolo26n.tflite` subjects any distributed binary containing it to AGPL-3.0 copyleft requirements. This model (`app/src/main/assets/yolo26n.tflite` and `DetectorModelChoice.YOLO26N`) MUST BE REMOVED before any commercial, proprietary, or closed-source release unless an Ultralytics Enterprise commercial license has been acquired.**

### 2. On-Demand Scene Explanation Vision-Language Model (User-Consented Install / Sideload)

Drishti Mitra supports two **Apache-2.0** `.litertlm` vision-language models selectable in Settings:

- **Compact Low-RAM Option (Default on 6–8 GB RAM phones such as Samsung Galaxy F15): `SmolVLM2-500M.litertlm`**
  - **Architecture:** SigLIP vision encoder + pixel-shuffle connector + SmolLM2-360M text decoder (`~500M` multimodal parameters) packaged in `.litertlm` format.
  - **Size:** ~363 MB (not bundled in the APK).
  - **Source:** `https://huggingface.co/litert-community/SmolVLM2-500M/resolve/main/SmolVLM2-500M.litertlm`
  - **License:** Apache License 2.0 (commercial closed-source safe; preferred over `FastVLM-0.5B` which uses non-commercial Apple Research terms).
  - **Language & Memory:** English-primary responses; needs `>= 550 MB` free RAM cold / `>= 2.8 GB` total device RAM.

- **High-RAM Bilingual Option (12 GB+ RAM recommended): Gemma 4 E2B Instruction-Tuned LiteRT-LM (`gemma-4-E2B-it.litertlm`)**
  - **Architecture:** Multimodal Gemma 4 (effective 2B parameters) with vision encoder packaged in `.litertlm` format.
  - **Input:** Latest camera analysis frame snapshot (`Bitmap` copied from `FrameSource.snapshotLatestBitmap()`, downscaled to max `384px` and encoded as PNG bytes in memory) + grounded text prompt containing current detector results (`TrackedObject` label, direction, and coarse distance band).
  - **Output:** Short, plain-language scene description in Hindi (`hi-IN`) or English (`en-IN`), streamed sentence by sentence to TTS and filtered by `SceneSafetySanitizer`.
  - **Size:** 2,588,147,712 bytes (~2.58 GB; not bundled in the APK).
  - **Source:** LiteRT Community model distribution on Hugging Face:
    `https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm`
  - **Checksum (SHA-256):** `181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c`
  - **License:** Apache License 2.0 (commercial-use and Apache-2.0 compatible; selected over `gemma-3n-E2B-it-litert-lm` because Gemma 3n uses Google's gated custom Gemma Terms of Use, whereas `gemma-4-E2B-it-litert-lm` is published under Apache-2.0. Sideloaded `gemma-3n-E2B-it-int4.litertlm` files in `files/models/` are also recognized if manually placed by a developer).
  - **Runtime & Stability:** Google AI Edge LiteRT-LM Android SDK (`com.google.ai.edge.litertlm:litertlm-android:0.19.1`), running `Backend.CPU()` for both decoder and vision encoder (`maxNumTokens = 1024`) with automatic GPU/cache fallbacks and unmapping the native `Engine` after inference on `< 10 GB` RAM phones before CameraX resumes.

### 3. On-Demand Devanagari & Latin Text Recognition (Bundled in APK)

- **Name:** Google ML Kit Text Recognition v2 — Bundled Devanagari + Latin (`com.google.mlkit:text-recognition-devanagari:16.0.1`).
- **Architecture:** MobileNetV2 Region Proposal Network (`rpn_text_detector_mobile_space_to_depth_quantized_mbv2_v1.tflite`), Aksara page layout & line clustering (`aksara_page_layout_analysis_rpn_gcn.binarypb`), TFLite script identifier (`tflite_langid.tflite`), and CTC optical/LSTM line recognizers for **both** Devanagari (`Deva_ctc`) and Latin (`Latn_ctc`) scripts.
- **Input:** Latest camera analysis frame snapshot (`Bitmap` copied from `FrameSource.snapshotLatestBitmap()`, passed to `InputImage.fromBitmap(bitmap, 0)`).
- **Output:** Hierarchical `TextBlock` and `Line` objects with bounding boxes, confidence scores, and recognized language tags, post-processed by `TextReadingPolicy` (top-to-bottom / left-to-right reading order, noise removal, Unicode script detection for Hindi/English TTS switching, Laplacian variance blur detection, and frame-edge cutoff guidance).
- **Runtime:** Bundled native pipeline (`com.google.mlkit:text-recognition-bundled-common:17.0.0`, `libmlkit_google_ocr_pipeline.so`), 100% offline on-device with zero network permissions or dynamic Play Services downloads.
- **Source:** Google Maven Repository:
  - `https://dl.google.com/dl/android/maven2/com/google/mlkit/text-recognition-devanagari/16.0.1/text-recognition-devanagari-16.0.1.aar` (SHA-256: `b9542d0896b72c43eb2a62c4a7b07bdd33f260c56ce7addf32fbc6ac3e763fc5`)
  - `https://dl.google.com/dl/android/maven2/com/google/mlkit/text-recognition-bundled-common/17.0.0/text-recognition-bundled-common-17.0.0.aar` (SHA-256: `fb1d4e26d69125659b6f5a94f03cce145544b0116807d04333335a9775636e05`)
- **License:** ML Kit Terms of Service (`https://developers.google.com/ml-kit/terms`, commercial distribution permitted, compatible with Apache-2.0 application code).

### 4. Phase 4 Known People — Face Detector (Bundled in APK)

- **Name:** MediaPipe BlazeFace Short-Range (`blaze_face_short_range.tflite`, float16).
- **Architecture:** Single-shot BlazeFace detector outputting normalized face bounding boxes and 6 facial keypoints (left eye, right eye, nose tip, mouth center, left/right tragion).
- **Input:** Latest camera analysis frame snapshot (`Bitmap` copied from `FrameSource.snapshotLatestBitmap()`), invoked **only when the primary object detector reports a `PERSON`** and throttled to `>= 650 ms` (~1.5 FPS).
- **Output:** Face bounding boxes, confidence scores, and eye/nose/mouth keypoints passed to `FaceAligner` (`112x112` affine eye-aligned crop).
- **Size:** 229,746 bytes.
- **Runtime:** MediaPipe Tasks Vision 0.10.35 (`com.google.mediapipe.tasks.vision.facedetector.FaceDetector`), CPU.
- **Source:** MediaPipe model distribution:
  `https://storage.googleapis.com/mediapipe-models/face_detector/blaze_face_short_range/float16/1/blaze_face_short_range.tflite`
- **Checksum (SHA-256):** `b4578f35940bf5a1a655214a1cce5cab13eba73c1297cd78e1a04c2380b0152f`
- **License & Training Data:** Apache License 2.0 (Google internal consented datasets; passes Step 0 License Gate for commercial closed- or open-source distribution).

### 5. Phase 4 Known People — Face Embedding Model (User-Consented Install / Import, Zero Weights Bundled in APK)

- **Interface & Runtimes:** `org.drishtimitra.app.vision.FaceEmbedder` with `LiteRtFaceEmbedder` (standard Google AI Edge LiteRT `Interpreter` supporting NHWC/NCHW & `FLOAT32`/`UINT8`/`INT8` tensors for `.tflite` models such as `facenet_512.tflite` and `mobilefacenet.tflite`), `MediaPipeFaceEmbedder` (for `.tflite` files bundled with MediaPipe Vision metadata), `UnconfiguredCommercialFaceEmbedder` when no external model is installed yet, and `FakeFaceEmbedder` in unit tests / debug FAR-FRR harness.
- **User-Consented Setup (`FaceModelStore`):** No face-embedding weights are bundled in the APK (`zero INTERNET permission`). Users can read the privacy notice in Settings -> Face Recognition Model, download either **FaceNet-512** (`160x160` RGB, 512-dim, best accuracy, ~90 MB) or **MobileFaceNet** (`112x112` RGB, compact ~5 MB) in the phone's browser, and import the `.tflite` file via Android's document picker.
- **Why no pretrained face-embedding weights are bundled inside the APK (Step 0 License Gate):**
  Almost all publicly downloadable open-weight face recognition embedding models (`MobileFaceNet`, `GhostFaceNets`, `InsightFace / ArcFace`, `EdgeFace`, `SFace`, `FaceNet`) are trained on datasets whose licenses restrict use to **non-commercial academic research only** (`MS-Celeb-1M` / `MS1MV2` / `MS1MV3`, `Glint360K`, `WebFace260M`, `CASIA-WebFace`, `VGGFace2`, `MegaFace`) or carry explicit non-commercial weight clauses. Per Step 0 rules, Drishti Mitra bundles zero unlicensed weights in the APK and never generates placeholder embeddings in production.

#### Ranked Candidate Face-Embedding Models for Maintainer / Legal Decision

| Rank | Candidate Model | Code License | Training Dataset & Terms | Model Size | Source URL | Commercial Closed-Source Confidence |
|---|---|---|---|---|---|---|
| **1** | **MobileFaceNet / GhostFaceNet v2 architecture trained from scratch on DigiFace-1M + SFace-synthetic** | Apache-2.0 / MIT (architecture code) | **DigiFace-1M** (Microsoft synthetic faces, **CC-BY-4.0** — commercial use permitted with attribution) | ~4.0–5.2 MB (FP16) / ~1.3 MB (INT8) | Dataset: `https://github.com/microsoft/DigiFace1M` / Arch: `https://github.com/HamadYA/GhostFaceNets` | **HIGH (90%)** once weights are trained on DigiFace-1M only (no MS1MV2/Glint360K pretraining). |
| **2** | **Commercially Licensed On-Device Face SDK (e.g., Luxand FaceSDK, Paravision, or SenseTime / Trueface commercial OEM weights)** | Commercial OEM License | Vendor-warranted consented commercial datasets | ~3–15 MB | Vendor OEM portal | **HIGH (95%)** with paid commercial license agreement; zero dataset contamination risk. |
| **3** | **GhostFaceNet-V2 (pretrained public weights)** | Apache-2.0 (repo code) | **MS1MV2 / MS1MV3** (derived from withdrawn MS-Celeb-1M; academic/non-commercial research terms) | ~5.0 MB (`.tflite` FP16) | `https://github.com/HamadYA/GhostFaceNets` | **LOW (20%)** — code is Apache-2.0, but pretrained weights inherit MS1MV2 non-commercial dataset restriction. |
| **4** | **OpenCV Zoo SFace (`face_recognition_sface_2021dec.onnx` / `.tflite`)** | Apache-2.0 (OpenCV Zoo repo wrapper) | **MS1MV2 (MS-Celeb-1M)**; OpenCV Zoo README and issue tracker note dataset non-commercial restriction | ~36.9 MB (FP32) / ~9.3 MB (INT8) | `https://github.com/opencv/opencv_zoo/tree/main/models/face_recognition_sface` | **LOW (15%)** — wrapper is Apache-2.0, but training dataset (`MS1MV2`) is non-commercial. |
| **5** | **EdgeFace (`edgeface_xs_gamma_06`)** | MIT (code) | **WebFace4M / WebFace12M (WebFace260M)** — strictly non-commercial academic research license | ~3.6 MB (FP16) | `https://github.com/otroshi/edgeface` | **VERY LOW (10%)** — WebFace260M license explicitly forbids commercial use. |
| **6** | **InsightFace ArcFace / MobileFaceNet (`w600k_mbf.onnx`)** | MIT (code), **Non-Commercial** (pretrained weights) | **WebFace600K / Glint360K / MS1MV3** — InsightFace explicitly states pretrained models are non-commercial only | ~13 MB (FP32) / ~3.5 MB (INT8) | `https://github.com/deepinsight/insightface` | **NONE (0% without paid InsightFace commercial license)**. |

## Intended use

Assistive indoor awareness for blind and low-vision users on a single Android
phone. The app describes a small, curated set of everyday objects in Hindi or
English and warns about a close object in the central walking path.

The app is a supplement to a white cane and normal orientation skills. It is not
a navigation system, a medical device, or a safety certification.

## Out of scope

The model and app do **not** detect or measure:

- stairs, steps, kerbs, or drop-offs;
- open drains, potholes, or wet floors;
- thin cables, glass, mirrors, or transparent barriers;
- doors as a class (COCO has no `door` label);
- exact metric distance;
- the user's location or heading.

Any of these can cause a fall even when the app reports “no object detected”.

## App-specific filtering

The raw COCO output is intentionally reduced to 20 indoor-relevant categories:

person, chair, sofa, dining table, bed, bench, toilet, refrigerator, oven,
sink, bag, plant, television, laptop, bottle, cup, bowl, phone, book, vase.

A detection is ignored if:

- its score is below 0.38;
- its box is smaller than 3.5% of either image dimension;
- its label is not in the curated set.

An automatic spoken warning requires two observations or a score of at least
0.72, plus a close/central-path decision. A static object is not repeated.

## Accuracy and evaluation status

No independent mAP or real-device benchmark evaluation on Indian households/streets has been performed yet because this environment has no physical Android device. **The app and docs ship zero synthetic precision/recall, FPS, latency, battery, or memory numbers.**

To run real on-device QA & accuracy evaluation:

1. **In-App Self-Test (`SelfTestScreen` / `--ez debug_self_test true`):**
   - Sequentially checks runtime permissions, Hindi/English TTS, SpeechRecognizer & offline pack readiness, asset existence and SHA-256 digests against the exact checksums above, warm-up inference on both `EfficientDet-Lite2` and `YOLO26n`, BlazeFace + face embedder readiness, Scene VLM (`SmolVLM2-500M` / `Gemma 4 E2B`) availability, bundled ML Kit OCR warm-up, Keystore AES-GCM encryption round-trip, and available RAM / thermal status.
2. **In-App Live Camera Benchmark & Soak Mode (`BenchmarkScreen` / `--ez debug_benchmark true`):**
   - Runs `N = 300` live camera (or active `VideoReplayFrameSource`) frames sequentially through **both** `EfficientDet-Lite2` and `YOLO26n`, reporting average & p95 latency, effective FPS, peak JVM/native heap MB, battery temperature delta, and thermal state transitions.
   - Includes `10-Minute Soak` (battery drop %) and `30-Minute Stress Soak` (crashes, main-thread stalls `> 500 ms`, memory growth MB), exporting timestamped `benchmark_*.json` + screenshot-ready text tables under `Android/data/org.drishtimitra.app/files/benchmarks/` with device manufacturer, model, and Android version.
3. **Debug Folder Evaluation Harness (`DebugEvaluationScreen` / `--ez debug_eval true`):**
   - Evaluates a user-supplied folder of labelled Indian indoor/outdoor scenes placed in `Android/data/org.drishtimitra.app/files/eval_dataset`:
     - **`annotations.csv`:** `filename,label,left,top,right,bottom[,distance_band]` (normalized `[0.0, 1.0]` boxes matched at IoU >= 0.50; optional 7th column `distance_band` in `very_close | close | nearby | far` or `0.5m | 1m | 2m | 4m | 6m`).
     - **Per-class subfolders:** `<dataset>/<class_name>/*.jpg` with optional `.txt` sidecars (`left top right bottom [distance_band]` or `class left top right bottom [distance_band]`).
   - Computes per-class TP/FP/FN, precision, recall, latency stats, **exact distance-band accuracy**, and **±1 distance-band accuracy** for both `EfficientDet-Lite2` and `YOLO26n`, exporting `eval_report_*.json`.
   - Validate folders or render Markdown evaluation/benchmark tables locally with zero synthetic figures using `scripts/generate_eval_report.py`.
4. **Known People FAR/FRR Harness (`FaceEvaluator`):**
   - Debug-only evaluation over local consented test folders under `Android/data/org.drishtimitra.app/files/face_eval_dataset/` (`enrolled/<person>/` and `probes/<person_or_unknown>/`) at cosine similarity threshold `0.72` and margin `0.08`.

Before field use, evaluate on a held-out set of real Indian indoor/outdoor scenes with:

- at least 300 images across home, classroom, corridor, market/shop, and outdoor entrance environments;
- tape-measured ground-truth distance bands (`very_close`, `close`, `nearby`, `far`) at 1 m, 2 m, 3 m, and 5 m;
- daytime, evening, and low-light conditions;
- partial occlusion and cluttered floors;
- separate counts for false "very close" warnings and missed floor obstacles.

The app's automated unit & Robolectric suites (`:app:testDebugUnitTest`) verify spatial policy, distance estimators, frame source & stationary throttling, evaluation harness (including distance bands and JSON export), alert anti-chatter, voice command parsing/error mapping, registration state machine, AES-GCM store, PBKDF2 PIN lockout, scene safety post-filter, OCR policy, settings persistence, lifecycle resilience, manifest privacy, accessibility semantics/touch targets, and 500-step ViewModel fuzz stability—but not live device performance or field accuracy (`NEEDS-DEVICE`).

## Failure modes

- Small objects at distance (phone, cup, bottle) are frequently missed.
- Crowded scenes can merge or drop detections.
- A person partially behind furniture may be missed.
- A large object close to the camera can fill the frame and exceed the
  detector's usable box.
- A patterned floor or poster can produce a false positive.
- Distance bands shift by one band under occlusion or unusual camera tilt.
- Speech recognition depends on the phone's offline language pack.
- Face recognition (once a commercially licensed `FaceEmbedder` model is installed)
  can be affected by harsh backlighting, extreme pose angles, eyeglasses/masks,
  or look-alike relatives; therefore announcements always say `"शायद <name>"` /
  `"Looks like <name>"` and require 3 consecutive frame agreements plus a margin
  over the second-best match.

## Privacy

Inference is local. The app declares no `INTERNET` permission. No full camera
image or audio is stored. See [PRIVACY.md](PRIVACY.md) and
[FACE_DATA_POLICY.md](FACE_DATA_POLICY.md).

## License and attribution

- `efficientdet_lite2_int8.tflite`, `blaze_face_short_range.tflite`,
  `SmolVLM2-500M.litertlm`, and `gemma-4-E2B-it.litertlm` are distributed under Apache 2.0.
- Bundled ML Kit Text Recognition models are distributed under the ML Kit Terms
  of Service.
- **`yolo26n.tflite` (Ultralytics YOLO26n) is licensed under AGPL-3.0** unless a
  commercial license is obtained from Ultralytics, and **must be removed before
  any commercial or closed-source release**.
See [NOTICE](NOTICE) and [LICENSE](LICENSE).
