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
- whether the introduction has been completed.

These preferences are not uploaded. The app declares no `INTERNET` permission.
Android backup is disabled for the app.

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
