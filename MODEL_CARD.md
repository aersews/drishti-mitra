# Model Card — Drishti Mitra 2.0

## Model

- **Name:** EfficientDet-Lite2 object detection, int8 quantized.
- **Architecture:** EfficientDet-Lite2 with a COCO classification head.
- **Input:** RGB image, resized by the runtime to the model's expected input.
- **Output:** Bounding boxes, class IDs, and confidence scores for 90 COCO
  categories.
- **Size:** 7,515,971 bytes.
- **Runtime:** MediaPipe Tasks Vision 0.10.35, CPU.
- **Source:** MediaPipe model distribution:
  `https://storage.googleapis.com/mediapipe-models/object_detector/efficientdet_lite2/int8/1/efficientdet_lite2.tflite`
- **Checksum:** `b3f50554cb0ea559e90328845f7d9ba4d13c8bff372914d24e06bc8bb72fa896`
- **License:** Apache License 2.0.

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
