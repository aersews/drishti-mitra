# Drishti Mitra 2.0 — 5-Minute Repeatable Demo Script

**Total Time:** 5 minutes (300 seconds)  
**Audio Rule:** Quiet alerts, Hindi-first (`hi-IN`) with automatic English (`en-IN`) fallback. Keep phone volume at 80–100% or use an external speaker/earpiece if demonstrating in a room.

---

## Before Starting (2-Minute Setup Check)

1. Open **Settings -> Device Self-Test** (`सेटिंग्स -> सेल्फ़-टेस्ट चलाएँ`) and tap **Run Self-Test** (`स्व-जाँच चलाएँ`).
   - Confirm Camera & Mic permissions, TTS voices, `efficientdet_lite2_int8.tflite` + `yolo26n.tflite` + `blaze_face_short_range.tflite` SHA-256 checksums, ML Kit OCR warm-up, and Keystore AES-GCM all report `PASS`.
2. **Optional Repeatable Video Mode:** For identical detections across takes without moving props, record a short 20–30 s `demo_indoor.mp4` clip walking toward a chair, a bottle on a table, a printed Hindi/English sign, and a seated person. In **Settings -> Repeatable Demo Mode**, tap **Select Demo Video File** (`डेमो वीडियो फ़ाइल चुनें`) and pick `demo_indoor.mp4`.
   - *Fallback:* If no video file is loaded, simply point the live phone camera at the staged chair/table/sign in the room.

---

## Minute-by-Minute Script & Fallbacks

### 0:00 – 0:45 | Onboarding, Privacy & Instant Self-Test Verification
- **Action:** Show Onboarding (or replay from Settings), point out the 100% offline guarantee (**no `INTERNET` permission**), tap **शुरू करें / Get Started**, then open **Settings -> Self-Test** and tap **Run Self-Test**.
- **Expected App Speech:**
  - *Hindi:* `"सेल्फ़-टेस्ट पूरा। सभी 12 जाँच पास हुईं।"` (or reports exact count + first fix).
  - *English:* `"Self-test complete. All 12 checks passed."` (or exact failure fix).
- **Show Audience:** Highlight that `PASS` / `FAIL` checks real APK SHA-256 digests and real Keystore encryption, and never claims stairs/drop-offs are safe.
- **Fallback:**
  - If `scene_vlm` or `face_pipeline` reports `FAIL` (model not sideloaded yet): point directly to the exact spoken/displayed `Fix:` line (expected behavior when the optional 2.58 GB VLM or commercial face weights aren't loaded) and explain why Drishti Mitra never ships unlicensed face models.
  - If Hindi TTS voice data is missing: app automatically switches spoken output to English (`en-IN`) and continues cleanly.

### 0:45 – 1:45 | Real-Time Object Alerts & Anti-Chatter Policy (Video Replay or Live Camera)
- **Action:** Return to the **Main Screen** (with Video Replay looping or pointing live at a **chair** ~2 m ahead, then moving closer to ~0.8 m). Leave the camera steady for 4–5 seconds after the first alert.
- **Expected App Speech:**
  - At ~2 m: `"आगे कुर्सी, पास।"` / `"Chair ahead, close."`
  - While stationary for 4–5 s: **App stays silent** (anti-chatter rule verified; no repeated spam).
  - Moving closer (~0.8 m): `"रुकें! बहुत पास कुर्सी, आगे।"` / `"Stop! Very close chair, ahead."` + brief haptic pulse.
  - Tap the **96 dp Describe button (`सामने देखें / Describe Ahead`)** while pointed at multiple objects (e.g., chair + table + bottle): announces top objects even if previously spoken.
- **Fallback:**
  - If an empty wall shows `"सामने कोई वस्तु नहीं दिखी..."`: note aloud that the app **never says "path is clear or safe"**—it reminds the user to keep using their cane.
  - If Video Replay lags or fails to open container codec: tap **Stop Replay (Restore Live Camera)** and continue seamlessly with live camera.

### 1:45 – 2:30 | Switching Detector Model by Voice (`EfficientDet-Lite2` <-> `YOLO26n`)
- **Action:** Press **Volume-Up** (or double-tap screen / tap **बोलें / Voice**) -> wait for chime -> say **"मॉडल बदलो"** (or **"switch model"**). Tap **Describe Ahead** again.
- **Expected App Speech:**
  - Earcon chime (TTS stops before mic opens), then after switching:
    *"मॉडल बदला गया: YOLO26n।"* / *"Switched detector to YOLO26n."*
  - Shows settings badge/spoken label reflecting `YOLO26n`, which persists across app restarts.
- **Fallback:**
  - If `SpeechRecognizer` offline pack isn't installed or ambient room noise returns `ERROR_NO_MATCH` / `"समझ नहीं आया"` (`"Didn't catch that"`): open **Settings -> Object Detector Model** and switch manually between `EfficientDet-Lite2` and `YOLO26n` to show persistence and `Detector` swappability.

### 2:30 – 3:15 | On-Device Hindi & English OCR (`पढ़ें / Read`)
- **Action:** Point camera (or advance video) to a printed card with both Hindi and English text (e.g., `"निकास / EXIT — Push"` or a medicine bottle label). Say **"पढ़ो"** / **"read text"** or tap the **पढ़ें / Read** button.
- **Expected App Speech:**
  - Speaks line-by-line in natural reading order, switching automatically between Hindi (`hi-IN`) and English (`en-IN`) voices without any network call.
- **Fallback:**
  - If text is shaky or cropped at edge: app speaks `"तस्वीर धुँधली है, फ़ोन को स्थिर रखें।"` / `"Text looks blurry, hold the phone steady."` or edge cut-off guidance—steady the card for 1 second and tap **Read** again.
  - If blank wall: speaks `"कोई लिखावट नहीं दिखी।"` / `"No text found."` cleanly.

### 3:15 – 4:00 | On-Demand Scene Explanation & Instant Cancel (`Gemma 4 E2B`)
- **Action:** **Long-press** anywhere on the main camera surface (keep finger down ~0.6 s until vibration + chime). Let 1–2 sentences start streaming, then **tap once anywhere** to demonstrate instant cancellation.
- **Expected App Speech:**
  - Pause announcement: `"दृश्य समझ रहे हैं। स्वचालित चेतावनी रुकी है..."` -> streams 1–2 concise sentences anchored to detected objects -> on tap: `"विवरण रोका गया।"` / `"Description stopped."` and automatic detector resumes.
- **Fallback:**
  - **If `gemma-4-E2B-it.litertlm` (2.58 GB) is NOT installed** on the demo phone: app cleanly speaks `"दृश्य विवरण मॉडल अभी इंस्टॉल नहीं है। सेटिंग्स में जाकर मॉडल इंस्टॉल करें।"` and falls back (never crashes). For QA visualization of the pipeline, open **Settings -> Scene Explanation Debug** and toggle **Simulated Runner** to demonstrate all diagnostic telemetry stages (`ModelLoaded`, `InferenceStarted`, `FirstToken`, `Finished`) plus the safety post-filter.
  - **If device RAM < threshold / timeout (45 s):** app announces low-memory/timeout fallback and speaks the detector summary instead.

### 4:00 – 4:35 | Known People Opt-In Guard, Privacy & Caregiver Mode
- **Action:** Show **Settings -> Known People** (`परिचित लोग`), show that it is **OFF by default**, open **Caregiver Mode** (PIN-protected + `FLAG_SECURE` screen-capture block) and **Voice** stop/repeat command (`"फिर से बोलो"` / `"repeat"`).
- **Expected App Speech:**
  - If enabled without external commercial `face_embedder.tflite`: explicitly states that face embedding weights are not bundled due to non-commercial dataset license gate (`MS-Celeb-1M`/`WebFace260M`), while BlazeFace and Keystore AES-256-GCM encryption are verified.
- **Fallback:** If testing with a sideloaded test/commercial `face_embedder.tflite`, point at a volunteer, demonstrate tentative `"शायद <name>"`, and say `"सबको हटाओ"` -> `"हाँ"` to show instant cryptographic wipe.

### 4:35 – 5:00 | Benchmark Tooling & Release Honesty Wrap-Up
- **Action:** Open **Settings -> Benchmark & Soak Tests** (`बेंचमार्क`), point out the `300-Frame Benchmark`, `10-Min Soak`, `30-Min Stress Soak`, and **Export JSON & Table** buttons, plus Device Model & Android Version header.
- **Closing Statement:** Emphasize three release truths:
  1. **Zero network, zero data uploaded** (no `INTERNET` permission in `AndroidManifest.xml`).
  2. **All latency, FPS, battery, and accuracy figures come strictly from real device runs** (never hardcoded).
  3. **Commercial release blockers are transparently tracked** (`yolo26n.tflite` AGPL-3.0 removal/licensing and clean commercial `face_embedder.tflite` supply).
