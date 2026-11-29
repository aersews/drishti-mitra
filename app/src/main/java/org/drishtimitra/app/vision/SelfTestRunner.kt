package org.drishtimitra.app.vision

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.withTimeout
import org.drishtimitra.app.speech.SpeechController
import java.security.MessageDigest

enum class SelfTestStatus(val badge: String) {
    PENDING("WAIT"),
    PASS("PASS"),
    WARN("WARN"),
    FAIL("FAIL")
}

data class SelfTestCheckItem(
    val id: String,
    val titleHi: String,
    val titleEn: String,
    val status: SelfTestStatus,
    val detail: String,
    val fixAction: String? = null
)

data class SelfTestReport(
    val checks: List<SelfTestCheckItem>,
    val deviceHeader: String,
    val executedAtEpochMs: Long
) {
    val passedCount: Int get() = checks.count { it.status == SelfTestStatus.PASS }
    val warnCount: Int get() = checks.count { it.status == SelfTestStatus.WARN }
    val failedCount: Int get() = checks.count { it.status == SelfTestStatus.FAIL }
    val firstFailureFix: String?
        get() = checks.firstOrNull { it.status == SelfTestStatus.FAIL }?.fixAction
}

/**
 * Sequential on-device QA self-test runner verifying permissions, TTS Hindi/English,
 * SpeechRecognizer + offline pack, model files + SHA-256 vs MODEL_CARD.md,
 * both detectors loading + 1 warm-up frame, BlazeFace + embedder, Scene VLM,
 * bundled ML Kit OCR + 1 warm-up frame, AndroidKeyStore AES-GCM round-trip,
 * and free memory / thermal status.
 */
object SelfTestRunner {

    const val EFFICIENTDET_SHA256 =
        "b3f50554cb0ea559e90328845f7d9ba4d13c8bff372914d24e06bc8bb72fa896"
    const val YOLO26N_SHA256 =
        "474db10fde475b40d5cd74901e36781d2a8df3597b1a8a9c6751e893a63d053b"
    const val BLAZEFACE_SHA256 =
        "b4578f35940bf5a1a655214a1cce5cab13eba73c1297cd78e1a04c2380b0152f"

    suspend fun runAll(
        context: Context,
        speechDiagnosticsProvider: () -> SpeechController.TtsDiagnostics,
        speechAvailabilityProvider: () -> SpeechController.AvailabilityStatus,
        sceneModelStore: SceneModelStore,
        sceneExplainer: SceneExplainer,
        faceEmbedder: FaceEmbedder,
        ocrEngineProvider: () -> OcrEngine = { MlKitBundledDevanagariLatinOcrEngine() },
        detectorWarmupRunner: (DetectorModelChoice) -> Long = { choice ->
            val engine = DetectorFactory.create(context, choice.toConfig())
            try {
                val bmp = createWarmupBitmap()
                try {
                    val start = SystemClock.elapsedRealtime()
                    engine.detect(bmp)
                    (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L)
                } finally {
                    bmp.recycle()
                }
            } finally {
                engine.close()
            }
        },
        faceDetectorWarmupRunner: () -> String = {
            val fd = MediaPipeFaceDetectorEngine(context)
            try {
                val bmp = createWarmupBitmap()
                try {
                    fd.detectFaces(bmp)
                } finally {
                    bmp.recycle()
                }
                fd.modelDescription
            } finally {
                fd.close()
            }
        },
        storageProbeRunner: () -> Result<String> = {
            EncryptedFaceStore.verifyEncryptedStorageRoundTrip(context)
        },
        onProgress: ((List<SelfTestCheckItem>) -> Unit)? = null
    ): SelfTestReport {
        val results = mutableListOf<SelfTestCheckItem>()
        fun emit(item: SelfTestCheckItem) {
            results += item
            onProgress?.invoke(results.toList())
        }

        // 1. Camera permission
        val hasCamera = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        emit(
            SelfTestCheckItem(
                id = "perm_camera",
                titleHi = "कैमरा अनुमति (CAMERA)",
                titleEn = "Camera permission",
                status = if (hasCamera) SelfTestStatus.PASS else SelfTestStatus.FAIL,
                detail = if (hasCamera) "GRANTED" else "DENIED",
                fixAction = if (hasCamera) null else "Grant Camera permission in App Settings"
            )
        )

        // 2. Microphone permission
        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        emit(
            SelfTestCheckItem(
                id = "perm_mic",
                titleHi = "माइक्रोफ़ोन अनुमति (RECORD_AUDIO)",
                titleEn = "Microphone permission",
                status = if (hasMic) SelfTestStatus.PASS else SelfTestStatus.FAIL,
                detail = if (hasMic) "GRANTED" else "DENIED",
                fixAction = if (hasMic) null else "Grant Microphone permission in App Settings"
            )
        )

        // 3. TTS Hindi and English availability
        val ttsDiag = runCatching { speechDiagnosticsProvider() }
            .getOrDefault(SpeechController.TtsDiagnostics(false, false, false))
        val ttsPass = ttsDiag.ttsReady && ttsDiag.hindiAvailable && ttsDiag.englishAvailable
        val ttsFix = when {
            !ttsDiag.ttsReady -> "Enable Android Text-to-Speech engine in Speech Settings"
            !ttsDiag.hindiAvailable -> "Install Hindi voice data in Settings > Speech"
            !ttsDiag.englishAvailable -> "Install English (India) voice data in Settings > Speech"
            else -> null
        }
        emit(
            SelfTestCheckItem(
                id = "tts_voices",
                titleHi = "TTS हिन्दी और अंग्रेज़ी",
                titleEn = "TTS Hindi & English voices",
                status = if (ttsPass) SelfTestStatus.PASS else SelfTestStatus.FAIL,
                detail = "ready=${ttsDiag.ttsReady}, hi-IN=${ttsDiag.hindiAvailable}, en-IN=${ttsDiag.englishAvailable}",
                fixAction = ttsFix
            )
        )

        // 4. Speech recognition + offline pack
        val sttAvail = runCatching { speechAvailabilityProvider() }.getOrElse {
            SpeechController.AvailabilityStatus(
                recognitionAvailable = runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false),
                onDeviceRecognitionAvailable = false
            )
        }
        val sttStatus = when {
            !sttAvail.recognitionAvailable -> SelfTestStatus.FAIL
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !sttAvail.onDeviceRecognitionAvailable -> SelfTestStatus.FAIL
            !sttAvail.onDeviceRecognitionAvailable -> SelfTestStatus.WARN
            else -> SelfTestStatus.PASS
        }
        val sttFix = when {
            !sttAvail.recognitionAvailable -> "Enable Google Speech Recognition service in phone Settings"
            !sttAvail.onDeviceRecognitionAvailable -> "Install offline Hindi & English speech recognition pack in Google Settings"
            else -> null
        }
        emit(
            SelfTestCheckItem(
                id = "speech_recognition",
                titleHi = "आवाज़ पहचान व ऑफ़लाइन पैक",
                titleEn = "Speech recognition & offline pack",
                status = sttStatus,
                detail = "standard=${sttAvail.recognitionAvailable}, offlineOnDevice=${sttAvail.onDeviceRecognitionAvailable}",
                fixAction = sttFix
            )
        )

        // 5. Bundled models present + SHA-256 match MODEL_CARD.md
        val shaReport = verifyBundledModelChecksums(context)
        emit(
            SelfTestCheckItem(
                id = "models_sha256",
                titleHi = "मॉडल फ़ाइलें व SHA-256 सत्यापन",
                titleEn = "Bundled model files & SHA-256",
                status = if (shaReport.first) SelfTestStatus.PASS else SelfTestStatus.FAIL,
                detail = shaReport.second,
                fixAction = if (shaReport.first) null else "Rebuild/reinstall APK with verified assets matching MODEL_CARD.md"
            )
        )

        // 6. EfficientDet-Lite2 loads and runs warm-up frame
        val effRes = runCatching { detectorWarmupRunner(DetectorModelChoice.EFFICIENTDET_LITE2) }
        emit(
            SelfTestCheckItem(
                id = "detector_efficientdet",
                titleHi = "EfficientDet-Lite2 लोड व वार्म-अप",
                titleEn = "EfficientDet-Lite2 load & 1 warm-up frame",
                status = if (effRes.isSuccess) SelfTestStatus.PASS else SelfTestStatus.FAIL,
                detail = effRes.fold(
                    onSuccess = { "Loaded & ran 1 frame in ${it}ms" },
                    onFailure = { "Error: ${it.message ?: it.javaClass.simpleName}" }
                ),
                fixAction = if (effRes.isSuccess) null else "Reinstall APK or free device RAM for MediaPipe detector"
            )
        )

        // 7. YOLO26n loads and runs warm-up frame
        val yoloRes = runCatching { detectorWarmupRunner(DetectorModelChoice.YOLO26N) }
        emit(
            SelfTestCheckItem(
                id = "detector_yolo26n",
                titleHi = "YOLO26n लोड व वार्म-अप",
                titleEn = "YOLO26n load & 1 warm-up frame",
                status = if (yoloRes.isSuccess) SelfTestStatus.PASS else SelfTestStatus.FAIL,
                detail = yoloRes.fold(
                    onSuccess = { "Loaded & ran 1 frame in ${it}ms (AGPL-3.0)" },
                    onFailure = { "Error: ${it.message ?: it.javaClass.simpleName}" }
                ),
                fixAction = if (yoloRes.isSuccess) null else "Check yolo26n.tflite LiteRT asset and native runtime ABI"
            )
        )

        // 8. Face detector + embedder load
        val faceDetRes = runCatching { faceDetectorWarmupRunner() }
        val facePass = faceDetRes.isSuccess && faceEmbedder.isAvailable
        val faceStatus = when {
            faceDetRes.isFailure -> SelfTestStatus.FAIL
            !faceEmbedder.isAvailable -> SelfTestStatus.FAIL
            else -> SelfTestStatus.PASS
        }
        val faceDetail = buildString {
            append(
                faceDetRes.fold(
                    onSuccess = { "Detector OK ($it)" },
                    onFailure = { "Detector FAILED (${it.message})" }
                )
            )
            append(" | Embedder: ${faceEmbedder.modelDescription}")
        }
        val faceFix = when {
            faceDetRes.isFailure -> "Check blaze_face_short_range.tflite asset in APK"
            !faceEmbedder.isAvailable -> "Download FaceNet-512 (~90 MB) or MobileFaceNet (~5 MB) in Settings -> Known People and select the .tflite file"
            else -> null
        }
        emit(
            SelfTestCheckItem(
                id = "face_pipeline",
                titleHi = "चेहरा डिटेक्टर व एम्बेडर",
                titleEn = "Face detector & embedder",
                status = faceStatus,
                detail = faceDetail,
                fixAction = faceFix
            )
        )

        // 9. Scene VLM model loads / readiness
        val sceneFile = sceneModelStore.resolveInstalledModelFile()
        val sceneStatusItem = if (sceneFile == null) {
            SelfTestCheckItem(
                id = "scene_vlm",
                titleHi = "दृश्य विवरण मॉडल (SmolVLM2 / Gemma 4)",
                titleEn = "Scene explanation model",
                status = SelfTestStatus.FAIL,
                detail = "Model missing (searched ${sceneModelStore.searchedPathsDescription()})",
                fixAction = "Download SmolVLM2-500M.litertlm (~363 MB for 8 GB RAM) or gemma-4-E2B-it.litertlm and select file in Settings"
            )
        } else {
            val diag = SceneDiagnosticsCollector.collect(context)
            val matchedChoice = SceneVlmChoice.fromFilename(sceneFile.name)
            val expectedSize = matchedChoice?.expectedSizeBytes
            val sizeMatch = expectedSize == null || sceneFile.length() == expectedSize
            val loadAttempt = runCatching {
                val guard = AndroidMemoryGuard(context)
                if (!guard.hasEnoughMemory(engineAlreadyLoaded = false, modelSizeBytes = sceneFile.length())) {
                    throw IllegalStateException(
                        "Insufficient free RAM for ${sceneFile.name} (avail=${diag.availRamMb}MB/${diag.totalRamMb}MB)"
                    )
                }
                if (sceneExplainer is LiteRtSceneExplainer) {
                    // Confirm readable non-empty model bundle
                    check(sceneFile.canRead() && sceneFile.length() >= SceneModelStore.MIN_VALID_MODEL_BYTES) {
                        "Scene model unreadable or truncated (${sceneFile.length()} bytes)"
                    }
                }
                "Installed: ${sceneFile.name} (${sceneFile.length() / (1024L * 1024L)} MB, sizeMatch=$sizeMatch)"
            }
            SelfTestCheckItem(
                id = "scene_vlm",
                titleHi = "दृश्य विवरण मॉडल (SmolVLM2 / Gemma 4)",
                titleEn = "Scene explanation model",
                status = if (loadAttempt.isSuccess) SelfTestStatus.PASS else SelfTestStatus.FAIL,
                detail = loadAttempt.fold(
                    onSuccess = { it },
                    onFailure = { "Load check failed: ${it.message}" }
                ),
                fixAction = if (loadAttempt.isSuccess) {
                    null
                } else {
                    "Free RAM or switch to compact SmolVLM2-500M.litertlm (~363 MB) in Settings"
                }
            )
        }
        emit(sceneStatusItem)

        // 10. OCR loads + runs 1 warm-up frame
        val ocrRes = runCatching {
            val engine = ocrEngineProvider()
            try {
                val bmp = createWarmupBitmap()
                try {
                    withTimeout(5_000L) {
                        engine.recognizeLines(bmp)
                    }
                    "Bundled Devanagari+Latin ML Kit OCR initialized & ran 1 frame"
                } finally {
                    bmp.recycle()
                }
            } finally {
                engine.close()
            }
        }
        emit(
            SelfTestCheckItem(
                id = "ocr_mlkit",
                titleHi = "ऑफ़लाइन OCR (हिन्दी व अंग्रेज़ी)",
                titleEn = "Offline OCR load & warm-up",
                status = if (ocrRes.isSuccess) SelfTestStatus.PASS else SelfTestStatus.FAIL,
                detail = ocrRes.fold(
                    onSuccess = { it },
                    onFailure = { "Error: ${it.message ?: it.javaClass.simpleName}" }
                ),
                fixAction = if (ocrRes.isSuccess) null else "Reinstall APK containing bundled mlkit text-recognition-devanagari"
            )
        )

        // 11. Encrypted storage read/write works
        val storageRes = storageProbeRunner()
        emit(
            SelfTestCheckItem(
                id = "encrypted_storage",
                titleHi = "एन्क्रिप्टेड स्टोरेज (Keystore AES-GCM)",
                titleEn = "Encrypted storage read/write",
                status = if (storageRes.isSuccess) SelfTestStatus.PASS else SelfTestStatus.FAIL,
                detail = storageRes.fold(
                    onSuccess = { it },
                    onFailure = { "Error: ${it.message ?: it.javaClass.simpleName}" }
                ),
                fixAction = if (storageRes.isSuccess) null else "Unlock phone screen lock / Keystore and free app internal storage"
            )
        )

        // 12. Free memory & thermal status
        val diag = SceneDiagnosticsCollector.collect(context)
        val thermalSevere = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val pm = context.getSystemService(PowerManager::class.java)
                (pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) >= PowerManager.THERMAL_STATUS_SEVERE
            }.getOrDefault(false)
        } else {
            false
        }
        val memThermalOk = !diag.lowMemory && !thermalSevere
        val memFix = when {
            diag.lowMemory -> "Close background apps to free memory"
            thermalSevere -> "Let phone cool down before long camera sessions"
            else -> null
        }
        emit(
            SelfTestCheckItem(
                id = "memory_thermal",
                titleHi = "मुफ़्त मेमोरी व थर्मल स्थिति",
                titleEn = "Free memory & thermal status",
                status = if (memThermalOk) SelfTestStatus.PASS else SelfTestStatus.FAIL,
                detail = diag.toCompactSummary(),
                fixAction = memFix
            )
        )

        val deviceHeader = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
        return SelfTestReport(
            checks = results.toList(),
            deviceHeader = deviceHeader,
            executedAtEpochMs = System.currentTimeMillis()
        )
    }

    internal fun verifyBundledModelChecksums(context: Context): Pair<Boolean, String> {
        val expected = listOf(
            Triple(ObjectDetectorEngine.MODEL_ASSET, EFFICIENTDET_SHA256, "EfficientDet"),
            Triple(Yolo26DetectorEngine.MODEL_ASSET, YOLO26N_SHA256, "YOLO26n"),
            Triple(MediaPipeFaceDetectorEngine.MODEL_ASSET, BLAZEFACE_SHA256, "BlazeFace")
        )
        val details = mutableListOf<String>()
        var allMatch = true
        for ((assetName, expectedSha, shortName) in expected) {
            val match = runCatching {
                val digest = MessageDigest.getInstance("SHA-256")
                val buf = ByteArray(16 * 1024)
                context.assets.open(assetName).use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        digest.update(buf, 0, read)
                    }
                }
                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                actualSha.equals(expectedSha, ignoreCase = true)
            }.getOrDefault(false)
            if (!match) allMatch = false
            details += "$shortName:${if (match) "OK" else "MISMATCH"}"
        }
        return allMatch to details.joinToString(" | ")
    }

    internal fun createWarmupBitmap(): Bitmap =
        Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.DKGRAY)
        }
}
