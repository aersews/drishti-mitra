package org.drishtimitra.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.Direction
import org.drishtimitra.app.domain.DistanceBand
import org.drishtimitra.app.domain.NormalizedBox
import org.drishtimitra.app.domain.ObjectKind
import org.drishtimitra.app.domain.PhraseBook
import org.drishtimitra.app.domain.TrackedObject
import org.drishtimitra.app.vision.LiteRtLmRunner
import org.drishtimitra.app.vision.LiteRtSceneExplainer
import org.drishtimitra.app.vision.MemoryGuard
import org.drishtimitra.app.vision.SceneExplainResult
import org.drishtimitra.app.vision.SceneModelLoadException
import org.drishtimitra.app.vision.SceneModelStatus
import org.drishtimitra.app.vision.SceneModelStore
import org.drishtimitra.app.vision.ScenePromptBuilder
import org.drishtimitra.app.vision.SceneSafetySanitizer
import org.drishtimitra.app.vision.SceneStage
import org.drishtimitra.app.vision.SentenceStreamBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SceneExplanationTest {

    private fun sampleObject(
        kind: ObjectKind = ObjectKind.CHAIR,
        direction: Direction = Direction.AHEAD,
        distance: DistanceBand = DistanceBand.CLOSE
    ) = TrackedObject(
        key = "${kind.name}:${direction.name}",
        kind = kind,
        confidence = 0.89f,
        box = NormalizedBox(0.35f, 0.40f, 0.65f, 0.85f),
        direction = direction,
        distance = distance,
        isPathObstacle = true,
        hits = 3,
        isConfirmed = true
    )

    @Test
    fun promptBuilderGroundsDetectorObjectsAndEnforcesSafetyRulesInHindiAndEnglish() {
        val objects = listOf(
            sampleObject(ObjectKind.CHAIR, Direction.AHEAD, DistanceBand.CLOSE),
            sampleObject(ObjectKind.TABLE, Direction.LEFT, DistanceBand.NEARBY)
        )

        val enPrompt = ScenePromptBuilder.buildPrompt(objects, AppLanguage.ENGLISH)
        assertTrue(enPrompt.contains("I'm not sure"))
        assertTrue(enPrompt.contains("Never state that a path is safe, clear"))
        assertTrue(enPrompt.contains("chair (ahead, close)"))
        assertTrue(enPrompt.contains("table (on the left, a little far)"))

        val hiPrompt = ScenePromptBuilder.buildPrompt(objects, AppLanguage.HINDI)
        assertTrue(hiPrompt.contains("मुझे पक्का नहीं पता"))
        assertTrue(hiPrompt.contains("रास्ता साफ़") || hiPrompt.contains("सुरक्षित"))
        assertTrue(hiPrompt.contains("कुर्सी (सामने, पास)"))
        assertTrue(hiPrompt.contains("मेज़ (बाएँ, थोड़ी दूर)"))
    }

    @Test
    fun sentenceStreamBufferSplitsHindiPurnaViramAndEnglishPunctuationSentenceBySentence() {
        val buffer = SentenceStreamBuffer()

        assertEquals(emptyList<String>(), buffer.append("There is a wooden chair "))
        val firstBatch = buffer.append("ahead. A table is on the left! ")
        assertEquals(listOf("There is a wooden chair ahead.", "A table is on the left!"), firstBatch)

        val secondBatch = buffer.append("सामने एक कुर्सी है। बाईं ओर मेज़ है")
        assertEquals(listOf("सामने एक कुर्सी है।"), secondBatch)

        assertEquals("बाईं ओर मेज़ है", buffer.flushRemaining())
    }

    @Test
    fun safetySanitizerStripsForbiddenClearOrSafePathClaims() {
        val unsafeEn = "The corridor is empty and the path is clear ahead."
        val safeEn = SceneSafetySanitizer.sanitizeSentence(unsafeEn, AppLanguage.ENGLISH)
        assertEquals(PhraseBook.safetyShort.en, safeEn)
        assertFalse(safeEn.lowercase().contains("clear"))
        assertFalse(safeEn.lowercase().contains("safe"))

        val unsafeHi = "सामने रास्ता साफ़ है और चलने के लिए सुरक्षित है।"
        val safeHi = SceneSafetySanitizer.sanitizeSentence(unsafeHi, AppLanguage.HINDI)
        assertEquals(PhraseBook.safetyShort.hi, safeHi)
        assertFalse(safeHi.contains("रास्ता साफ़"))
        assertFalse(safeHi.contains("सुरक्षित"))

        val normalEn = "A wooden chair is ahead and a table is on the left."
        assertEquals(normalEn, SceneSafetySanitizer.sanitizeSentence(normalEn, AppLanguage.ENGLISH))
    }

    @Test
    fun sceneExplainerHandlesMissingModelStreamsSanitizedSentencesAndHandlesLowMemoryGracefully() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val tempDir = File(context.cacheDir, "scene_test_models_${System.nanoTime()}").apply { mkdirs() }
            val store = SceneModelStore(modelsDir = tempDir)
            val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.DKGRAY)
            }

            val fakeRunner = object : LiteRtLmRunner {
                var shouldThrowOom = false
                var shouldThrowLoadFailure = false
                var delayMs = 0L
                var cancelCalled = false
                override var isInitialized: Boolean = false
                override var lastModelLoadTimeMs: Long = 0L

                override fun ensureModelLoaded(modelFile: File): Long {
                    if (shouldThrowLoadFailure) {
                        throw SceneModelLoadException("Corrupted .litertlm header")
                    }
                    isInitialized = true
                    lastModelLoadTimeMs = 142L
                    return lastModelLoadTimeMs
                }

                override suspend fun streamMultimodalPrompt(
                    modelFile: File,
                    imagePngBytes: ByteArray,
                    prompt: String,
                    onTokenChunk: (String) -> Unit
                ) {
                    if (shouldThrowOom) {
                        throw OutOfMemoryError("Simulated low-RAM device OOM")
                    }
                    if (delayMs > 0L) {
                        delay(delayMs)
                    }
                    onTokenChunk("A chair is ahead. ")
                    onTokenChunk("The path is clear to walk. ")
                    onTokenChunk("A wooden door is on the right.")
                }

                override fun cancelCurrent() {
                    cancelCalled = true
                }

                override fun close() = Unit
            }

            var availableRamAllowed = true
            val memoryGuard = object : MemoryGuard {
                override fun hasEnoughMemory(engineAlreadyLoaded: Boolean): Boolean = availableRamAllowed
            }

            val explainer = LiteRtSceneExplainer(
                modelStore = store,
                memoryGuard = memoryGuard,
                runner = fakeRunner,
                timeoutMs = 200L
            )

            // 1. Model not installed yet -> returns ModelNotInstalled and emits MODEL_MISSING stage
            val missingStages = mutableListOf<SceneStage>()
            val missingResult = explainer.explainScene(
                frameBitmap = bitmap,
                currentDetections = listOf(sampleObject()),
                language = AppLanguage.ENGLISH,
                onStage = { stage, _, _ -> missingStages += stage },
                onSentence = { _, _ -> }
            )
            assertTrue(missingResult is SceneExplainResult.ModelNotInstalled)
            assertEquals(listOf(SceneStage.MODEL_MISSING), missingStages)

            // Install a dummy model file (>= 1024 bytes) into the store with SHA-256 verification
            val payload = ByteArray(2048) { (it % 251).toByte() }
            val sha256 = MessageDigest.getInstance("SHA-256").digest(payload)
                .joinToString("") { "%02x".format(it) }
            val importRes = store.importFromStream(
                input = ByteArrayInputStream(payload),
                resumeFromPart = false,
                expectedSha256 = sha256
            )
            assertTrue(importRes.isSuccess)
            assertTrue(store.isModelInstalled())
            assertTrue(store.currentStatus(verifyChecksum = false) is SceneModelStatus.Installed)

            // 2. Low memory reported by MemoryGuard -> returns LowMemory gracefully
            availableRamAllowed = false
            val lowMemResult = explainer.explainScene(
                frameBitmap = bitmap,
                currentDetections = listOf(sampleObject()),
                language = AppLanguage.ENGLISH,
                onSentence = { _, _ -> }
            )
            assertTrue(lowMemResult is SceneExplainResult.LowMemory)

            // 3. Model load failure -> returns ModelLoadFailed and emits MODEL_LOAD_FAILED stage
            availableRamAllowed = true
            fakeRunner.shouldThrowLoadFailure = true
            val loadFailStages = mutableListOf<SceneStage>()
            val loadFailResult = explainer.explainScene(
                frameBitmap = bitmap,
                currentDetections = listOf(sampleObject()),
                language = AppLanguage.ENGLISH,
                onStage = { stage, _, _ -> loadFailStages += stage },
                onSentence = { _, _ -> }
            )
            assertTrue(loadFailResult is SceneExplainResult.ModelLoadFailed)
            assertTrue(loadFailStages.contains(SceneStage.MODEL_FILE_PRESENT))
            assertTrue(loadFailStages.contains(SceneStage.FRAME_CAPTURED))
            assertTrue(loadFailStages.contains(SceneStage.MODEL_LOAD_FAILED))
            fakeRunner.shouldThrowLoadFailure = false

            // 4. OutOfMemoryError thrown during inference -> caught and converted to LowMemory
            fakeRunner.shouldThrowOom = true
            val oomResult = explainer.explainScene(
                frameBitmap = bitmap,
                currentDetections = listOf(sampleObject()),
                language = AppLanguage.ENGLISH,
                onSentence = { _, _ -> }
            )
            assertTrue(oomResult is SceneExplainResult.LowMemory)
            fakeRunner.shouldThrowOom = false

            // 5. Normal streaming -> all stages emitted in order and unsafe sentence is sanitized
            fakeRunner.isInitialized = false
            val observedStages = mutableListOf<SceneStage>()
            val streamedSentences = mutableListOf<Pair<String, Boolean>>()
            val successResult = explainer.explainScene(
                frameBitmap = bitmap,
                currentDetections = listOf(sampleObject()),
                language = AppLanguage.ENGLISH,
                onStage = { stage, _, _ -> observedStages += stage },
                onSentence = { sentence, isFirst ->
                    streamedSentences += sentence to isFirst
                }
            )
            assertTrue(successResult is SceneExplainResult.Success)
            val success = successResult as SceneExplainResult.Success
            assertEquals(142L, success.modelLoadTimeMs)
            assertEquals(
                listOf(
                    SceneStage.MODEL_FILE_PRESENT,
                    SceneStage.FRAME_CAPTURED,
                    SceneStage.MODEL_LOADING,
                    SceneStage.MODEL_LOADED,
                    SceneStage.INFERENCE_STARTED,
                    SceneStage.FIRST_TOKEN,
                    SceneStage.FINISHED
                ),
                observedStages
            )
            assertEquals(3, streamedSentences.size)
            assertEquals("A chair is ahead." to true, streamedSentences[0])
            // The unsafe "The path is clear to walk." sentence was replaced by PhraseBook.safetyShort.en
            assertEquals(PhraseBook.safetyShort.en to false, streamedSentences[1])
            assertEquals("A wooden door is on the right." to false, streamedSentences[2])

            // 6. Timeout -> returns TimedOut, cancels runner, and emits TIMEOUT stage
            fakeRunner.delayMs = 600L
            fakeRunner.cancelCalled = false
            val timeoutStages = mutableListOf<SceneStage>()
            val timeoutResult = explainer.explainScene(
                frameBitmap = bitmap,
                currentDetections = listOf(sampleObject()),
                language = AppLanguage.ENGLISH,
                onStage = { stage, _, _ -> timeoutStages += stage },
                onSentence = { _, _ -> }
            )
            assertTrue(timeoutResult is SceneExplainResult.TimedOut)
            assertTrue(fakeRunner.cancelCalled)
            assertTrue(timeoutStages.contains(SceneStage.TIMEOUT))

            explainer.close()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun sceneModelStoreSearchesBothExternalAndInternalFallbackDirectories() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val primaryDir = File(context.cacheDir, "scene_primary_${System.nanoTime()}").apply { mkdirs() }
        val fallbackDir = File(context.cacheDir, "scene_fallback_${System.nanoTime()}").apply { mkdirs() }
        val store = SceneModelStore(modelsDir = primaryDir, fallbackModelsDir = fallbackDir)

        assertFalse(store.isModelInstalled())

        // Sideload a .litertlm file into the fallback directory (simulating adb push to files/models)
        val fallbackModel = File(fallbackDir, SceneModelStore.PRIMARY_MODEL_FILENAME)
        fallbackModel.writeBytes(ByteArray(2048) { 0x42 })

        assertTrue(store.isModelInstalled())
        val resolved = store.resolveInstalledModelFile()
        assertNotNull(resolved)
        assertEquals(fallbackModel.absolutePath, resolved?.absolutePath)

        primaryDir.deleteRecursively()
        fallbackDir.deleteRecursively()
    }

    @Test
    fun safetySanitizerBlocksDiverseSafeAndClearPhrasingsInPostFilter() {
        val unsafeVariants = listOf(
            "Everything is safe to walk forward." to AppLanguage.ENGLISH,
            "There is no obstacle in front of you." to AppLanguage.ENGLISH,
            "Path looks free of obstacles." to AppLanguage.ENGLISH,
            "All clear ahead, keep walking." to AppLanguage.ENGLISH,
            "सामने चलने के लिए सुरक्षित है।" to AppLanguage.HINDI,
            "आगे रास्ता साफ है, बिना किसी बाधा के।" to AppLanguage.HINDI
        )
        for ((raw, lang) in unsafeVariants) {
            val filtered = SceneSafetySanitizer.sanitizeSentence(raw, lang)
            val lower = filtered.lowercase()
            assertFalse("Post-filter leaked 'safe' in: $filtered", lower.contains("safe"))
            assertFalse("Post-filter leaked 'clear' in: $filtered", lower.contains("clear"))
            assertFalse("Post-filter leaked 'no obstacle' in: $filtered", lower.contains("no obstacle"))
            assertFalse("Post-filter leaked 'सुरक्षित' in: $filtered", filtered.contains("सुरक्षित"))
            assertFalse("Post-filter leaked 'रास्ता साफ' in: $filtered", filtered.contains("रास्ता साफ"))
        }
    }

    @Test
    fun cancelSceneExplanationStopsActiveStreamAndUnpausesAnalyzer() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = org.drishtimitra.app.ui.DrishtiViewModel(app)
        var cancelCalled = false
        val slowExplainer = object : org.drishtimitra.app.vision.SceneExplainer {
            override val isModelInstalled = true
            override suspend fun explainScene(
                frameBitmap: Bitmap,
                currentDetections: List<TrackedObject>,
                language: AppLanguage,
                onSentence: (String, Boolean) -> Unit,
                onStage: (SceneStage, String, Long) -> Unit
            ): SceneExplainResult {
                delay(5_000L)
                return SceneExplainResult.Cancelled
            }
            override fun cancel() {
                cancelCalled = true
            }
            override fun close() = Unit
        }

        vm.setSceneExplainerForTesting(slowExplainer)
        vm.openSceneDebug()
        vm.explainScene()

        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertTrue(vm.uiState.value.isExplainingScene)
        assertTrue(vm.cameraAnalyzer.isPaused)

        vm.cancelSceneExplanation()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        assertTrue(cancelCalled)
        assertFalse(vm.uiState.value.isExplainingScene)
        assertFalse(vm.cameraAnalyzer.isPaused)
        assertEquals(SceneStage.CANCELLED, vm.uiState.value.sceneCurrentStage)
    }

    @Test
    fun officialLiteRtLmRunnerFallsBackAndClearsCacheWhenCreateConversationFails() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val tempRoot = File(context.cacheDir, "vlm_fallback_test_${System.nanoTime()}").apply { mkdirs() }
            val modelFile = File(tempRoot, "SmolVLM2-500M.litertlm").apply {
                writeBytes(ByteArray(128) { 0x11 })
            }
            val isolatedCacheDir = File(File(tempRoot, "litertlm_vlm_cache"), "SmolVLM2-500M")
            var attemptCounter = 0
            val closedEngines = mutableListOf<Int>()
            val configsSeen = mutableListOf<org.drishtimitra.app.vision.LmEngineConfigSpec>()

            val fakeFactory = object : org.drishtimitra.app.vision.LmSessionFactory {
                override fun createEngine(config: org.drishtimitra.app.vision.LmEngineConfigSpec): org.drishtimitra.app.vision.LmEngineSession {
                    val idx = attemptCounter++
                    configsSeen += config
                    return object : org.drishtimitra.app.vision.LmEngineSession {
                        private var initialized = false
                        override fun initialize() {
                            initialized = true
                            // Simulate LiteRT-LM writing a compiled cache artifact that may break createConversation
                            if (idx == 0) {
                                isolatedCacheDir.mkdirs()
                                File(isolatedCacheDir, "corrupt.xnnpack_cache").writeText("bad-cache")
                            }
                        }

                        override fun isInitialized(): Boolean = initialized

                        override fun createConversation(
                            config: org.drishtimitra.app.vision.LmSamplerSpec
                        ): org.drishtimitra.app.vision.LmConversationSession {
                            if (idx == 0) {
                                throw IllegalStateException(
                                    "Failed to create conversation: INTERNAL: ERROR: " +
                                        "[third_party/odml/litert_lm/runtime/executor/vision_litert_compiled_model_executor]"
                                )
                            }
                            return object : org.drishtimitra.app.vision.LmConversationSession {
                                override suspend fun sendMultimodal(
                                    imagePngBytes: ByteArray,
                                    prompt: String,
                                    onTokenChunk: (String) -> Unit
                                ) {
                                    onTokenChunk("Fallback works.")
                                }
                                override fun cancelProcess() = Unit
                                override fun close() = Unit
                            }
                        }

                        override fun close() {
                            initialized = false
                            closedEngines += idx
                        }
                    }
                }
            }

            val runner = org.drishtimitra.app.vision.OfficialLiteRtLmRunner(
                cacheDir = tempRoot,
                context = context,
                sessionFactory = fakeFactory
            )

            // Wait for createConversation failure on candidate 0 -> cache wiped -> candidate 1 succeeds
            val chunks = mutableListOf<String>()
            runner.streamMultimodalPrompt(
                modelFile = modelFile,
                imagePngBytes = byteArrayOf(1, 2, 3),
                prompt = "Describe",
                onTokenChunk = { chunks += it }
            )

            assertEquals(listOf("Fallback works."), chunks)
            assertEquals(2, attemptCounter)
            assertTrue("First engine must be closed on createConversation failure", closedEngines.contains(0))
            assertFalse(
                "Corrupt cache artifact from candidate 0 must be deleted before candidate 1",
                File(isolatedCacheDir, "corrupt.xnnpack_cache").exists()
            )
            assertEquals(org.drishtimitra.app.vision.LmBackendKind.CPU, configsSeen[1].visionBackend)

            runner.close()
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun officialLiteRtLmRunnerThrowsSceneModelLoadExceptionWhenAllCreateConversationCandidatesFail() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val tempRoot = File(context.cacheDir, "vlm_all_fail_test_${System.nanoTime()}").apply { mkdirs() }
            val modelFile = File(tempRoot, "SmolVLM2-500M.litertlm").apply {
                writeBytes(ByteArray(128) { 0x11 })
            }
            var enginesCreated = 0
            var enginesClosed = 0

            val failingFactory = object : org.drishtimitra.app.vision.LmSessionFactory {
                override fun createEngine(config: org.drishtimitra.app.vision.LmEngineConfigSpec): org.drishtimitra.app.vision.LmEngineSession {
                    enginesCreated++
                    return object : org.drishtimitra.app.vision.LmEngineSession {
                        private var initialized = false
                        override fun initialize() {
                            initialized = true
                        }
                        override fun isInitialized(): Boolean = initialized
                        override fun createConversation(
                            config: org.drishtimitra.app.vision.LmSamplerSpec
                        ): org.drishtimitra.app.vision.LmConversationSession {
                            throw IllegalStateException("vision_litert_compiled_model_executor failure")
                        }
                        override fun close() {
                            initialized = false
                            enginesClosed++
                        }
                    }
                }
            }

            val runner = org.drishtimitra.app.vision.OfficialLiteRtLmRunner(
                cacheDir = tempRoot,
                context = context,
                sessionFactory = failingFactory
            )

            var caught: SceneModelLoadException? = null
            try {
                runner.streamMultimodalPrompt(
                    modelFile = modelFile,
                    imagePngBytes = byteArrayOf(1, 2, 3),
                    prompt = "Describe",
                    onTokenChunk = {}
                )
            } catch (e: SceneModelLoadException) {
                caught = e
            }

            assertNotNull("Exhausting all createConversation candidates must throw SceneModelLoadException", caught)
            assertTrue(caught!!.message!!.contains("vision_litert_compiled_model_executor"))
            assertTrue("All created engines must be closed after failure", enginesClosed >= enginesCreated && enginesCreated > 1)

            runner.close()
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun officialLiteRtLmRunnerAlwaysConfiguresVisionBackendAndRecoversFromPreTokenVisionExecutorError() {
        runBlocking {
            val candidates = org.drishtimitra.app.vision.OfficialLiteRtLmRunner.buildCandidateConfigs()
            assertTrue(candidates.isNotEmpty())
            for (candidate in candidates) {
                val cfg = candidate.configBuilder("/tmp/model.litertlm", "/tmp/cache")
                assertNotNull(
                    "Candidate '${candidate.description}' must always configure a non-null visionBackend",
                    cfg.visionBackend
                )
                assertEquals(
                    "Candidate '${candidate.description}' must enable maxNumImages=1",
                    1,
                    cfg.maxNumImages
                )
            }

            val context = ApplicationProvider.getApplicationContext<Context>()
            val tempRoot = File(context.cacheDir, "vlm_pretoken_fallback_${System.nanoTime()}").apply { mkdirs() }
            val modelFile = File(tempRoot, "SmolVLM2-500M.litertlm").apply {
                writeBytes(ByteArray(128) { 0x11 })
            }
            var attemptCounter = 0
            val closedEngines = mutableListOf<Int>()

            val fakeFactory = object : org.drishtimitra.app.vision.LmSessionFactory {
                override fun createEngine(config: org.drishtimitra.app.vision.LmEngineConfigSpec): org.drishtimitra.app.vision.LmEngineSession {
                    val idx = attemptCounter++
                    return object : org.drishtimitra.app.vision.LmEngineSession {
                        private var initialized = false
                        override fun initialize() {
                            initialized = true
                        }
                        override fun isInitialized(): Boolean = initialized
                        override fun createConversation(
                            config: org.drishtimitra.app.vision.LmSamplerSpec
                        ): org.drishtimitra.app.vision.LmConversationSession {
                            return object : org.drishtimitra.app.vision.LmConversationSession {
                                override suspend fun sendMultimodal(
                                    imagePngBytes: ByteArray,
                                    prompt: String,
                                    onTokenChunk: (String) -> Unit
                                ) {
                                    if (idx == 0) {
                                        throw IllegalArgumentException(
                                            "Status Code: 3. Message: Vision executor should not be null, please TryLoadingVisionExecutor() first."
                                        )
                                    }
                                    onTokenChunk("Recovered with next vision backend.")
                                }
                                override fun cancelProcess() = Unit
                                override fun close() = Unit
                            }
                        }
                        override fun close() {
                            initialized = false
                            closedEngines += idx
                        }
                    }
                }
            }

            val runner = org.drishtimitra.app.vision.OfficialLiteRtLmRunner(
                cacheDir = tempRoot,
                context = context,
                sessionFactory = fakeFactory
            )
            // First load engine via ensureModelLoaded (like LiteRtSceneExplainer does)
            runner.ensureModelLoaded(modelFile)
            val chunks = mutableListOf<String>()
            runner.streamMultimodalPrompt(
                modelFile = modelFile,
                imagePngBytes = byteArrayOf(1, 2, 3),
                prompt = "Describe",
                onTokenChunk = { chunks += it }
            )

            assertEquals(listOf("Recovered with next vision backend."), chunks)
            assertEquals(2, attemptCounter)
            assertTrue(closedEngines.contains(0))

            runner.close()
            tempRoot.deleteRecursively()
        }
    }
}


