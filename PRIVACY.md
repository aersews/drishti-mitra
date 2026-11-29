# Drishti Mitra Privacy Notice

Last updated: 29 November 2026

Drishti Mitra is designed to work without collecting or transmitting personal data off the device.

## What the app uses

- **Camera & Repeatable Video Replay Demo Mode.** Camera frames are delivered
  through the local `FrameSource` pipeline and analysed on the phone to find
  nearby objects. Frames are held in memory, converted for the on-device model,
  and released. No full camera frame or video is saved to storage by Drishti
  Mitra. In QA/Demo setups, `VideoReplayFrameSource` can replay a user-chosen
  local video via Android's `ACTION_OPEN_DOCUMENT` single-file read grant
  (requiring zero storage permissions) without writing extracted frames to
  disk. (A stub `RemoteCameraFrameSource` exists in code for future wearable
  camera research, but it opens no network or Bluetooth connections and requests
  no permissions.)
- **Microphone.** The microphone is used only after the user taps **Voice** (or
  when answering a spoken yes/no prompt during an opt-in Known People
  registration). The app does not save audio. Android's speech-recognition
  service processes the short request; it is a separate system service.
- **Vibration.** Used for short tactile feedback when a close object is found or
  when long-pressing for scene explanation.

## What the app stores

The app stores local preferences on the phone:

- selected language;
- speech speed;
- whether automatic alerts are enabled;
- whether vibration is enabled;
- whether the introduction has been completed;
- whether the user has enabled the optional one-time scene model setup in Settings;
- whether the user has explicitly consented to enable Known People (off by default)
  and whether optional `64x64` thumbnails are enabled;
- the selected on-device object detector model (`EfficientDet-Lite2` or `YOLO26n`).

When the user explicitly taps **Export Report JSON & Table** inside the QA
**Benchmark** or **Debug Evaluation** screens, summary telemetry metrics (latency,
FPS, memory, thermal, battery %, and aggregate precision/recall JSON—never
camera frames, audio, or face data) are saved locally inside the app's private
external files directory (`files/benchmarks/` or `files/eval_dataset/`) until the
user shares or deletes them.

### Optional Scene Explanation Model (Phase 2)

If the user chooses to install an optional on-device scene explanation model
(`SmolVLM2-500M.litertlm` or `gemma-4-E2B-it.litertlm`, Apache-2.0), the `.litertlm` model file is stored
locally in the app's private `files/models/` directory. Because Drishti Mitra
declares **no `INTERNET` permission** in the main app, the user downloads the
model file once using their phone's browser (or sideloads it via USB/ADB) after
explicit consent in Settings, and selects the downloaded file via the Android
system document picker (`ACTION_OPEN_DOCUMENT`), which grants one-file read
access without requiring broad storage permissions.

All scene explanation inference (`com.google.ai.edge.litertlm:litertlm-android:0.16.1`)
and on-device text recognition (`com.google.mlkit:text-recognition-devanagari:16.0.1`,
which statically bundles both Devanagari and Latin OCR models inside the APK)
run 100% locally on the device. Camera snapshots taken on long-press or when
tapping **पढ़ें / Read** are copied in memory from the latest `FrameSource`
analysis frame, processed locally in RAM, and recycled immediately when
finished or cancelled.

### Optional Known People Face Recognition (Phase 4)

Known People is **OFF by default** and is enabled only after an explicit spoken
and on-screen consent step in Hindi and English. When enabled and the user
chooses to register a person:

- **Stored locally only:** Only L2-normalized face embedding vectors, the
  user-chosen display name, and an optional small (`64x64` JPEG) thumbnail for
  Caregiver Mode are stored in `noBackupFilesDir/faces/faces_encrypted.bin`.
  Full camera frames are never saved. Thumbnails can be disabled in Settings at
  any time, which strips all stored thumbnails.
- **Encrypted at rest:** The store is encrypted with a 256-bit AES-GCM key held
  in the hardware-backed Android Keystore (`AndroidKeyStore`).
- **Excluded from backup and transfer:** All face data and Caregiver PIN hashes
  are stored in no-backup storage and excluded in `backup_rules.xml` and
  `data_extraction_rules.xml`.
- **Instant deletion and voice control:** The user can say **"`<name>` को भूल जाओ"**
  / **"forget `<name>`"**, **"सबको हटाओ"** / **"delete everyone"**, or
  **"चेहरा पहचान बंद करो"** / **"turn off face recognition"** at any time. If a
  registration prompt is declined, cancelled, or times out, temporary embeddings
  are zeroed in memory immediately.
- **Detailed policy:** See [FACE_DATA_POLICY.md](FACE_DATA_POLICY.md) (designed
  to support local-only data minimization and user-controlled erasure; formal
  legal review pending).

These preferences, face records, and model weights are never uploaded. The app
declares no `INTERNET` permission. Android backup is disabled for the app.

## System speech services

Drishti Mitra uses the phone's `SpeechRecognizer` and `TextToSpeech` services.
If an offline Hindi/English voice pack is installed, they can work without a
network. If it is not installed, the system service may use the network. The
app cannot control the behaviour of these separate system services, and the
onboarding notice says so.

## What the app does not do

- No account, login, advertising, analytics, or crash telemetry.
- No sale or sharing of personal data.
- No storage of full camera images, video, or audio.
- No claim of identity certainty (known people are announced tentatively as
  `"शायद <name>"` / `"Looks like <name>"`).
- No claim that the app can detect stairs, drop-offs, drains, or heights. It is
  an assistive aid, not a replacement for a white cane.

## Permissions

- `CAMERA` — required for the main feature.
- `RECORD_AUDIO` — requested only when the user chooses voice input.
- `VIBRATE` — optional haptic feedback.

Permissions can be revoked at any time in Android Settings.

## Contact

For privacy questions, contact the Drishti Mitra team at the address published
with the app listing.
