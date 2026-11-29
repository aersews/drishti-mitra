# Drishti Mitra — Face Data Policy (Known People Feature)

Last updated: 28 November 2026  
**Legal & regulatory review status:** **Pending formal legal review.** This document describes the technical controls that Drishti Mitra is **designed to support**; it does not claim legal compliance or certification under any jurisdiction's data-protection or biometric law.

---

## 1. Feature Scope and Default State

- **Off by default:** The "Known People" (परिचित लोग) convenience feature is **disabled by default** when Drishti Mitra is installed.
- **Explicit opt-in consent:** The feature is turned on only after an explicit spoken and on-screen consent step (in Onboarding or Settings) presented in Hindi (`hi-IN`) and English (`en-IN`).
- **Convenience only, not identity verification:** Known People is an assistive convenience aid for blind and low-vision users. Every announcement uses tentative language (`"शायद <name>"` / `"Looks like <name>"`). It must never be used for security, authentication, or identity verification.
- **Instant voice disable:** The user can disable the feature completely at any time by saying **"चेहरा पहचान बंद करो"** / **"turn off face recognition"** or by toggling it off in Settings.

---

## 2. What Data Is Stored

When Known People is enabled and the user explicitly registers a person (`"हाँ"` / `"yes"` followed by spoken name confirmation or Caregiver Mode typed entry), Drishti Mitra stores **only**:

1. **Display name (`String`):** The user-chosen name (up to 40 characters) in Hindi or English.
2. **Face embedding vectors (`List<FloatArray>`):** Up to 8 L2-normalized floating-point vectors per registered person representing mathematical facial features extracted from `112x112` aligned crops.
3. **Optional small thumbnail (`ByteArray?`, `64x64` JPEG):** A tiny `64x64` pixel JPEG thumbnail (capped at 16 KB) used solely inside the PIN-protected Caregiver Mode screen so a sighted helper can verify or manage entries.
   - **Full camera frames are never stored.**
   - **Thumbnails can be turned off in Settings:** Turning off thumbnails immediately strips and zeros out all existing thumbnails from the encrypted store while preserving the embeddings and names.
   - **Temporary embeddings during registration:** If a registration prompt is declined (`"नहीं"` / `"no"`), suppressed (`"आज फिर मत पूछो"` / `"don't ask again today"`), interrupted by another command, or times out (`15 seconds`), all temporary embedding and thumbnail buffers in RAM are immediately overwritten with zeros (`fill(0f)` / `fill(0)`) and discarded.

---

## 3. Where and How Face Data Is Stored and Protected

- **Storage path:** All face records are stored in a single binary file inside the app's private no-backup directory:
  `context.noBackupFilesDir/faces/faces_encrypted.bin`
- **Encryption at rest:** The file is encrypted at rest using authenticated **256-bit AES-GCM** (`AES/GCM/NoPadding`, 12-byte random IV per write, 128-bit authentication tag, and authenticated associated data `drishti-mitra-face-store-v1`). The 256-bit master key is generated and held inside the hardware-backed **Android Keystore** (`AndroidKeyStore`, alias `drishti_known_people_aes_gcm_v1`) and cannot be exported from the device.
- **Excluded from backups and device transfer:**
  - `AndroidManifest.xml` sets `android:allowBackup="false"`.
  - `res/xml/backup_rules.xml` and `res/xml/data_extraction_rules.xml` explicitly exclude `faces/`, `faces_encrypted.bin`, `no_backup`, and `drishti_face_security.xml` from both cloud backup and device-to-device (D2D) transfer.
- **Screenshot and screen-recording protection:** Both `CaregiverScreen` and `DebugEvaluationScreen` apply `WindowManager.LayoutParams.FLAG_SECURE` so Android blocks screenshots, screen recordings, and recent-apps thumbnails while face data is displayed.
- **Caregiver Mode PIN protection:** Caregiver Mode requires a 4–8 digit PIN. The PIN is never stored in plaintext; only a salted slow hash (`PBKDF2WithHmacSHA256`, 120,000 iterations, 16-byte random salt, constant-time `MessageDigest.isEqual` verification) is stored. After 5 consecutive wrong attempts, Caregiver Mode locks out for 5 minutes.
- **Zero logging:** Names, person IDs, embeddings, and thumbnails are never written to Android `Logcat` or crash reports.

---

## 4. Nothing Leaves the Device

- Drishti Mitra declares **no `INTERNET` permission** in the application manifest.
- All face detection, landmark alignment, embedding extraction, and cosine similarity matching run 100% locally in device memory.
- No face images, embeddings, or names are ever uploaded to any server or shared with third-party apps.

---

## 5. Retention and Deletion

Face data is retained on the phone only until the user or their caregiver deletes it or uninstalls the app:

1. **Forget one person by voice:** Say **"`<name>` को भूल जाओ"** or **"forget `<name>`"**, then confirm with **"हाँ"** / **"yes"**. The person's embeddings and thumbnail are zeroed in memory and removed from the encrypted store.
2. **Delete everyone by voice:** Say **"सबको हटाओ"** or **"delete everyone"**, then confirm with **"हाँ"** / **"yes"**.
3. **Delete in Caregiver Mode:** Open **Settings -> Caregiver Mode (PIN)** to delete individual people or tap **सबको हटाएँ / Delete everyone**.
4. **Cryptographic wipe on "Delete everyone":** When `deleteEveryone()` executes, Drishti Mitra zeros all in-memory records, overwrites `faces_encrypted.bin` on disk with zeros before unlinking the file, and deletes the `drishti_known_people_aes_gcm_v1` key entry from the Android Keystore so any prior ciphertext blocks are cryptographically unrecoverable.

---

## 6. Legal & Regulatory Status (Pending Review)

This architecture is **designed to support** data minimization, local-only processing, encryption at rest, explicit user consent, and immediate user-controlled erasure. Formal legal review regarding bystander notice and biometric/personal data classification under applicable laws (such as India's Digital Personal Data Protection Act and other regional frameworks) is **pending**.
