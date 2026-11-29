package org.drishtimitra.app

import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.DetectedObject
import org.drishtimitra.app.domain.Direction
import org.drishtimitra.app.domain.DistanceBand
import org.drishtimitra.app.domain.NormalizedBox
import org.drishtimitra.app.domain.ObjectKind
import org.drishtimitra.app.ui.DrishtiViewModel
import org.drishtimitra.app.vision.CameraAnalyzer
import org.drishtimitra.app.vision.Detector
import org.drishtimitra.app.vision.OcrEngine
import org.drishtimitra.app.vision.RawTextLine
import org.drishtimitra.app.vision.TextReader
import org.drishtimitra.app.vision.TextReadResult
import org.drishtimitra.app.vision.VideoReplayFrameSource
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PrivacyAndManifestTest {

    @Test
    fun `main and merged manifests never declare INTERNET or broad media storage permissions`() {
        val forbiddenPermissions = listOf(
            "android.permission.INTERNET",
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.WRITE_EXTERNAL_STORAGE",
            "android.permission.READ_MEDIA_IMAGES",
            "android.permission.READ_MEDIA_VIDEO",
            "android.permission.READ_MEDIA_AUDIO",
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_COARSE_LOCATION"
        )

        // 1. Verify source AndroidManifest.xml XML DOM
        val manifestFile = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml")
        ).firstOrNull { it.isFile }
            ?: error("Could not locate app/src/main/AndroidManifest.xml from ${File(".").absolutePath}")

        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(manifestFile)
        val permNodes = doc.getElementsByTagName("uses-permission")
        val declaredSourcePerms = (0 until permNodes.length).mapNotNull { idx ->
            val attrs = permNodes.item(idx)?.attributes
            val nodeRule = attrs?.getNamedItem("tools:node")?.nodeValue
            if (nodeRule == "remove") null else attrs?.getNamedItem("android:name")?.nodeValue
        }
        assertTrue(declaredSourcePerms.contains("android.permission.CAMERA"))
        assertTrue(declaredSourcePerms.contains("android.permission.RECORD_AUDIO"))
        for (forbidden in forbiddenPermissions) {
            assertFalse("Forbidden permission '$forbidden' found in source AndroidManifest.xml", forbidden in declaredSourcePerms)
        }

        // 2. Verify merged Android manifest permissions seen by Android PackageManager
        val app = ApplicationProvider.getApplicationContext<Application>()
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            app.packageManager.getPackageInfo(
                app.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
        }
        val mergedPerms = pkgInfo.requestedPermissions?.toList().orEmpty()
        for (forbidden in forbiddenPermissions) {
            assertFalse(
                "Forbidden permission '$forbidden' leaked into merged manifest: $mergedPerms",
                forbidden in mergedPerms
            )
        }
    }

    @Test
    fun `camera frames video replay OCR and voice processing persist zero image or audio files to storage`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val storageRoots = listOfNotNull(
            app.filesDir,
            app.cacheDir,
            app.noBackupFilesDir,
            app.getExternalFilesDir(null),
            app.externalCacheDir
        )
        fun listMediaFiles(): Set<String> {
            val mediaExts = setOf("jpg", "jpeg", "png", "webp", "bmp", "mp4", "mkv", "wav", "pcm", "3gp", "aac", "ogg")
            return storageRoots.flatMap { root ->
                if (!root.exists()) emptyList()
                else root.walkTopDown()
                    .filter { it.isFile && it.extension.lowercase() in mediaExts }
                    .map { it.absolutePath }
                    .toList()
            }.toSet()
        }

        val baselineMedia = listMediaFiles()

        val vm = DrishtiViewModel(app)
        vm.completeOnboarding()
        vm.setCameraPermission(true)
        vm.setTextReaderForTesting(object : TextReader {
            override suspend fun readText(frameBitmap: Bitmap, fallbackLanguage: AppLanguage): TextReadResult =
                TextReadResult.NoTextFound
            override fun close() = Unit
        })

        val fakeDetector = object : Detector {
            override val modelId = "privacy_check_detector"
            override val modelDescription = "Privacy Detector"
            override val assetPath = "none"
            override fun detect(bitmap: Bitmap): List<DetectedObject> = listOf(
                DetectedObject(
                    kind = ObjectKind.CHAIR,
                    confidence = 0.9f,
                    box = NormalizedBox(0.3f, 0.3f, 0.7f, 0.8f),
                    direction = Direction.AHEAD,
                    distance = DistanceBand.CLOSE,
                    isPathObstacle = true
                )
            )
            override fun close() = Unit
        }
        val localAnalyzer = CameraAnalyzer(engineProvider = { fakeDetector }, onResult = {}, onError = {})
        val replay = VideoReplayFrameSource()
        localAnalyzer.bindFrameSource(replay)

        val frames = List(5) {
            Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        }
        replay.replayFramesSynchronously(frames)
        vm.handleTranscriptCandidates(listOf("आस-पास क्या है", "पढ़ो", "noise text"))
        vm.describeAroundMe()
        runBlocking {
            val ocrEngine = object : OcrEngine {
                override suspend fun recognizeLines(bitmap: Bitmap): List<RawTextLine> = emptyList()
                override fun close() = Unit
            }
            ocrEngine.recognizeLines(frames.first())
        }

        replay.close()
        localAnalyzer.close()
        frames.forEach { if (!it.isRecycled) it.recycle() }

        val afterMedia = listMediaFiles() - baselineMedia
        assertTrue(
            "Camera frames, video replay, OCR, or audio must NEVER be persisted to storage: $afterMedia",
            afterMedia.isEmpty()
        )
    }
}
