# Known Limitations — Drishti Mitra 2.0

**Last updated:** 29 November 2026

> **IMPORTANT SAFETY NOTICE:** Drishti Mitra is an **assistive awareness aid only**. It is **not** a safety device, medical device, certified mobility instrument, or replacement for a white cane, guide dog, or orientation and mobility skills. **Never rely on Drishti Mitra alone to judge whether a path is safe to walk.**

---

## 1. Hazards and Environments the App Cannot Detect

Neither **EfficientDet-Lite2** (COCO 90-class) nor **YOLO26n** (COCO 80-class), nor the optional **Gemma 4 E2B** scene explainer can reliably detect or warn about architectural, floor-level, or transparent hazards:

- **Stairs, individual steps, escalators, and kerbs**
- **Drop-offs, ledges, balconies, trenches, and elevation changes**
- **Open drains, potholes, puddles, wet floors, and slippery surfaces**
- **Thin or low-contrast floor hazards** (cables, ropes, thresholds, small thresholds/speed bumps)
- **Doors and doorways as a dedicated class** (COCO contains no `door` label)
- **Glass doors, mirrors, windows, and transparent barriers**

Even when the app reports *"सामने कोई वस्तु नहीं दिखी। सीढ़ियाँ या गड्ढे नहीं दिख सकते। छड़ी का उपयोग करें।"* / *"No object detected ahead. I cannot detect steps or drop-offs. Use your cane."*, dangerous drop-offs or obstacles may still be present directly ahead.

---

## 2. Object Detection Constraints

- **Curated 20-class indoor subset:** Both detectors map only 20 indoor-relevant COCO classes (`person`, `chair`, `sofa`, `table`, `bed`, `bench`, `toilet`, `fridge`, `oven`, `sink`, `bag`, `plant`, `tv`, `laptop`, `bottle`, `cup`, `bowl`, `phone`, `book`, `vase`). Vehicles, cattle/stray animals, traffic lights, street poles, and outdoor signage are intentionally excluded from real-time obstacle chatter.
- **Scale, clutter, and lighting:** Small tabletop items (`bottle`, `cup`, `phone`) at >2 m, heavily occluded furniture, crowds, strong backlighting, and dark rooms cause missed detections. Textured floor tiles or wall posters can occasionally produce false positives.
- **Box coverage ceiling:** A very large object filling nearly the entire camera frame (e.g., walking inches from a wall or large cabinet) can drop below detector box expectations or shift labels.

---

## 3. Coarse Distance & Direction Approximation

- **Monocular approximation (`BoundingBoxDistanceEstimator`):** Distance is estimated solely from 2D bounding-box height and lower-edge vertical position relative to heuristic class size priors. Unusual camera tilt, seated objects, or partial cropping commonly shifts an estimate by **±1 distance band** (`बहुत पास / very close`, `पास / close`, `थोड़ी दूर / a little far`, `दूर / far`).
- **Relative frame direction only:** `बाएँ / on the left`, `सामने / ahead`, and `दाएँ / on the right` reflect the phone camera's field of view, not a compass bearing or body orientation if the phone is tilted sideways.
- **Depth hardware seam:** `ArCoreDepthDistanceEstimator` is wired behind `DistanceEstimator` as an integration seam, but live ARCore Depth frames are not yet enabled in `CameraAnalyzer`; devices default to monocular bounding-box estimation.

---

## 4. Speech, Voice Recognition & Language Constraints

- **System service dependency:** `TextToSpeech` (TTS) and `SpeechRecognizer` (STT) depend on Android's installed speech engines (e.g., Google Speech Services).
- **Offline voice packs required for zero-network speech:** If the user's phone lacks an offline `hi-IN` (or `en-IN`) TTS voice or offline Speech Recognition pack, Drishti Mitra detects the gap in `SpeechController` / `SelfTestRunner` and falls back to English or prompts installation in Android Settings.
- **Noisy environments:** Crowded markets, traffic, or fans reduce `SpeechRecognizer` accuracy; push-to-talk via the **Volume-Up** key, double-tap, or the **बोलें / Voice** button helps minimize accidental triggers, and `VOICE` stops TTS cleanly before listening.

---

## 5. On-Demand Scene Explanation (`gemma-4-E2B-it.litertlm`)

- **Not bundled in the APK (~2.58 GB):** Requires one-time external download via the phone browser (or ADB sideload) and manual selection via Settings -> Scene Explanation (`ACTION_OPEN_DOCUMENT`).
- **RAM and thermal limits:** `MemoryGuard` blocks cold loading on devices under `2.8 GB` total RAM or `< 350 MB` free RAM, falling back gracefully to a spoken object-detector summary. Inference slows down or throttles under sustained thermal load (`THERMAL_STATUS_SEVERE`+).
- **No perfect accuracy guarantee:** Small VLMs can misread clutter or lighting. `ScenePromptBuilder` anchors the response to confirmed detector boxes and `SceneSafetySanitizer` strips forbidden safety phrases (`"safe"`, `"clear"`, `"no obstacle"`, `"सुरक्षित"`, `"रास्ता साफ"`), but users must never treat a VLM description as a safety guarantee.

---

## 6. Known People Face Recognition & Legal/License Gates

- **Step 0 License Gate (unbundled embedder):** Production builds use `UnconfiguredCommercialFaceEmbedder` and ship **without** pretrained face-embedding weights because public weights (`InsightFace`, `MobileFaceNet`, `GhostFaceNets`, `SFace`, `EdgeFace`) rely on non-commercial datasets (`MS-Celeb-1M`, `MS1MV2/V3`, `Glint360K`, `WebFace260M`). Known People remains **OFF by default** and announces aloud that an embedding model is missing until clean commercial or `DigiFace-1M` (`CC-BY-4.0`)-trained weights are sideloaded (`face_embedder.tflite`).
- **Environmental limits:** Even with a compliant embedder, harsh backlighting, eyeglasses/masks, extreme profiles, or look-alike family members degrade accuracy. Announcements are always tentative (`"शायद <name>"` / `"Looks like <name>"`).
- **Biometric / privacy compliance:** Technical encryption (`AndroidKeyStore` AES-256-GCM in `noBackupFilesDir`) and erasure controls exist; formal legal review under regional biometric/data laws (e.g., India DPDP Act) is pending.

---

## 7. Commercial & Hardware Verification Status

- **AGPL-3.0 Release Blocker (`yolo26n.tflite`):** Bundled `app/src/main/assets/yolo26n.tflite` is licensed under **AGPL-3.0**. It **must be removed** (or replaced with a commercial Ultralytics Enterprise license) before any closed-source or proprietary commercial distribution.
- **On-device benchmarks pending real hardware:** Because this cloud build container has no physical camera, GPU/XNNPACK NPU, battery telemetry, or Android emulator (`NEEDS-DEVICE`), **real FPS, p95 latency, thermal delta, 10-min/30-min battery drain %, and real-world Indian indoor/outdoor precision/recall numbers remain unmeasured until run on the target phone via the in-app Benchmark and Debug Evaluation screens**. Zero synthetic performance numbers are reported.
