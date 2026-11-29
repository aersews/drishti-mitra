# Drishti Mitra Privacy Notice

Last updated: 28 November 2026

Drishti Mitra is designed to work without collecting personal data.

## What the app uses

- **Camera.** Camera frames are delivered through the local `FrameSource`
  pipeline and analysed on the phone to find nearby objects. Frames are held in
  memory, converted for the on-device model, and released. No photo or video is
  saved by Drishti Mitra. (A stub `RemoteCameraFrameSource` exists in code for
  future wearable camera research, but it opens no network or Bluetooth
  connections and requests no permissions.)
- **Microphone.** The microphone is used only after the user taps **Voice**. The
  app does not save audio. Android's speech-recognition service processes the
  short request; it is a separate system service.
- **Vibration.** Used for short tactile feedback when a close object is found.

## What the app stores

The app stores only local preferences on the phone:

- selected language;
- speech speed;
- whether automatic alerts are enabled;
- whether vibration is enabled;
- whether the introduction has been completed;
- whether the user has enabled the optional one-time scene model setup in Settings.

If the user chooses to install the optional on-device scene explanation model
(`gemma-4-E2B-it.litertlm`, Apache-2.0), the `.litertlm` model file is stored
locally in the app's private `files/models/` directory. Because Drishti Mitra
declares **no `INTERNET` permission** in the main app, the user downloads the
model file once using their phone's browser (or sideloads it via USB/ADB) after
explicit consent in Settings, and selects the downloaded file via the Android
system document picker (`ACTION_OPEN_DOCUMENT`), which grants one-file read
access without requiring broad storage permissions.

All scene explanation inference (`com.google.ai.edge.litertlm:litertlm-android:0.10.2`)
and on-device text recognition (`com.google.mlkit:text-recognition-devanagari:16.0.1`,
which statically bundles both Devanagari and Latin OCR models inside the APK)
run 100% locally on the device. Camera snapshots taken on long-press or when
tapping **पढ़ें / Read** are copied in memory from the latest `FrameSource`
analysis frame, processed locally in RAM, and recycled immediately when
finished or cancelled.

These preferences and model weights are never uploaded. The app declares no
`INTERNET` permission. Android backup is disabled for the app.

## System speech services

Drishti Mitra uses the phone's `SpeechRecognizer` and `TextToSpeech` services.
If an offline Hindi/English voice pack is installed, they can work without a
network. If it is not installed, the system service may use the network. The
app cannot control the behaviour of these separate system services, and the
onboarding notice says so.

## What the app does not do

- No account, login, advertising, analytics, or crash telemetry.
- No sale or sharing of personal data.
- No storage of images, video, or audio.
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
