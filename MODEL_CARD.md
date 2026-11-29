# Model Card — Drishti Mitra 2.0

## Models

### 1. Real-Time Object Detector (Bundled in APK)

- **Name:** EfficientDet-Lite2 object detection, int8 quantized.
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

### 2. On-Demand Scene Explanation Vision-Language Model (User-Consented Install / Sideload)

- **Name:** Gemma 4 E2B Instruction-Tuned LiteRT-LM (`gemma-4-E2B-it.litertlm`).
- **Architecture:** Multimodal Gemma 4 (effective 2B parameters) with vision encoder packaged in `.litertlm` format.
- **Input:** Latest camera analysis frame snapshot (`Bitmap` copied from `FrameSource.snapshotLatestBitmap()`, encoded as PNG bytes in memory) + grounded text prompt containing current detector results (`TrackedObject` label, direction, and coarse distance band).
- **Output:** Short, plain-language scene description in Hindi (`hi-IN`) or English (`en-IN`), streamed sentence by sentence to TTS and filtered by `SceneSafetySanitizer`.
- **Size:** 2,588,147,712 bytes (~2.58 GB; not bundled in the APK).
- **Runtime:** Google AI Edge LiteRT-LM Android SDK (`com.google.ai.edge.litertlm:litertlm-android:0.10.2`), CPU backend.
- **Source:** LiteRT Community model distribution on Hugging Face:
  `https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm`
- **Checksum (SHA-256):** `181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c`
- **License:** Apache License 2.0 (commercial-use and Apache-2.0 compatible; selected over `gemma-3n-E2B-it-litert-lm` because Gemma 3n uses Google's gated custom Gemma Terms of Use, whereas `gemma-4-E2B-it-litert-lm` is published under Apache-2.0. Sideloaded `gemma-3n-E2B-it-int4.litertlm` files in `files/models/` are also recognized if manually placed by a developer).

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

No independent mAP evaluation of this quantized model on Bihar households has
been performed yet. The app ships no invented precision/recall figures.

To run a real on-device evaluation in a debug build, use `DetectorEvaluator` (or
launch the debug-only evaluation screen via
`adb shell am start -n org.drishtimitra.app/.MainActivity --ez debug_eval true`)
over a folder of labelled images placed in the app's external files directory
(`Android/data/org.drishtimitra.app/files/eval_dataset`). The harness supports
either an `annotations.csv` file (`filename,label,left,top,right,bottom` with
normalized `[0,1]` coordinates matched at IoU >= 0.50) or per-class subfolders,
and reports measured per-class precision, recall, and average latency on the
device.

Before field use, evaluate on a held-out set of real rooms with:

- at least 300 images across home, classroom, corridor, and shop environments;
- tape-measured distances at 1 m, 2 m, and 3 m;
- daytime, evening, and low-light conditions;
- partial occlusion and cluttered floors;
- separate counts for false “very close” warnings and missed floor obstacles.

The app's own unit tests cover the spatial policy, distance estimators,
frame source & stationary throttling, evaluation harness, temporal filter,
language copy, model SHA-256 verification, and screen flow, but not field model
accuracy.

## Failure modes

- Small objects at distance (phone, cup, bottle) are frequently missed.
- Crowded scenes can merge or drop detections.
- A person partially behind furniture may be missed.
- A large object close to the camera can fill the frame and exceed the
  detector's usable box.
- A patterned floor or poster can produce a false positive.
- Distance bands shift by one band under occlusion or unusual camera tilt.
- Speech recognition depends on the phone's offline language pack.

## Privacy

Inference is local. The app declares no `INTERNET` permission. No image or audio
is stored. The phone's speech services are separate system services; see
[PRIVACY.md](PRIVACY.md).

## License and attribution

The model is distributed under Apache 2.0. See [NOTICE](NOTICE) and
[LICENSE](LICENSE).
