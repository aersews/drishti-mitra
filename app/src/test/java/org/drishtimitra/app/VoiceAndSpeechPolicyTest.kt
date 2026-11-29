package org.drishtimitra.app

import android.app.Application
import android.content.Context
import android.speech.SpeechRecognizer
import androidx.test.core.app.ApplicationProvider
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.DetectedFace
import org.drishtimitra.app.domain.Direction
import org.drishtimitra.app.domain.DistanceBand
import org.drishtimitra.app.domain.EmbeddedFaceObservation
import org.drishtimitra.app.domain.FaceMatchingPolicy
import org.drishtimitra.app.domain.FaceRegistrationStateMachine
import org.drishtimitra.app.domain.NormalizedBox
import org.drishtimitra.app.domain.PhraseBook
import org.drishtimitra.app.domain.StableUnknownFace
import org.drishtimitra.app.domain.VoiceCommand
import org.drishtimitra.app.domain.VoiceCommandMatcher
import org.drishtimitra.app.domain.VoiceRecognizerState
import org.drishtimitra.app.speech.SpeechController
import org.drishtimitra.app.ui.DrishtiViewModel
import org.drishtimitra.app.vision.DetectorModelChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VoiceAndSpeechPolicyTest {

    @Test
    fun `voice command matcher routes hindi english fuzzy noise yes no and forget names`() {
        assertEquals(VoiceCommand.DescribeScene, VoiceCommandMatcher.match("आस पास क्या है"))
        assertEquals(VoiceCommand.DescribeScene, VoiceCommandMatcher.match("what's in front of me"))
        assertEquals(VoiceCommand.ReadText, VoiceCommandMatcher.match("सामने क्या लिखा है"))
        assertEquals(VoiceCommand.ReadText, VoiceCommandMatcher.match("reed txt"))
        assertEquals(VoiceCommand.SwitchModel, VoiceCommandMatcher.match("मॉडल बदलो"))
        assertEquals(VoiceCommand.SwitchModel, VoiceCommandMatcher.match("switch detector"))
        assertEquals(VoiceCommand.Repeat, VoiceCommandMatcher.match("फिर से बोलो"))
        assertEquals(VoiceCommand.Stop, VoiceCommandMatcher.match("बंद करो"))
        assertEquals(VoiceCommand.TurnOffFaceRecognition, VoiceCommandMatcher.match("turn off face recognition"))
        assertEquals(VoiceCommand.DeleteEveryone, VoiceCommandMatcher.match("सबको हटाओ"))
        assertEquals(VoiceCommand.Yes, VoiceCommandMatcher.match("हाँ जी"))
        assertEquals(VoiceCommand.No, VoiceCommandMatcher.match("नहीं"))
        assertEquals(VoiceCommand.DontAskToday, VoiceCommandMatcher.match("don't ask again today"))

        val forget = VoiceCommandMatcher.match("राहुल को भूल जाओ")
        assertTrue(forget is VoiceCommand.ForgetPerson)
        assertEquals("राहुल", (forget as VoiceCommand.ForgetPerson).targetName)

        // Random background noise must return Unrecognized rather than false-triggering an action
        assertTrue(VoiceCommandMatcher.match("hmm uh background fan noise 123") is VoiceCommand.Unrecognized)
        assertEquals(
            VoiceCommand.ReadText,
            VoiceCommandMatcher.matchBest(listOf("static noise", "पढ़ो", "hello"))
        )
    }

    @Test
    fun `speech controller stops TTS before listening and handles unavailable recognizer gracefully`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val states = mutableListOf<VoiceRecognizerState>()
        val errors = mutableListOf<Pair<Int, String>>()
        val controller = SpeechController(
            context,
            object : SpeechController.Listener {
                override fun onTtsReady(available: Boolean, hindiAvailable: Boolean, effectiveLanguage: AppLanguage) = Unit
                override fun onSpeakingChanged(speaking: Boolean) = Unit
                override fun onListeningChanged(listening: Boolean) = Unit
                override fun onRecognizerStateChanged(
                    state: VoiceRecognizerState,
                    recognitionAvailable: Boolean,
                    onDeviceAvailable: Boolean
                ) {
                    states += state
                }
                override fun onTranscript(text: String) = Unit
                override fun onVoiceError(errorCode: Int, errorName: String) {
                    errors += errorCode to errorName
                }
            }
        )

        controller.startListening(AppLanguage.HINDI)
        ShadowLooper.idleMainLooper()

        assertTrue(
            "SpeechController must stop TTS first before checking recognizer availability",
            states.contains(VoiceRecognizerState.STOPPING_TTS)
        )
        assertTrue(states.contains(VoiceRecognizerState.CHECKING_AVAILABILITY))

        // On Robolectric host without a RecognitionService package installed, it must report UNAVAILABLE cleanly
        assertTrue(
            errors.any { it.first == SpeechController.ERROR_RECOGNIZER_UNAVAILABLE } ||
                states.contains(VoiceRecognizerState.LISTENING)
        )

        val diag = controller.checkTtsDiagnostics()
        assertFalse(diag.ttsReady && diag.hindiAvailable && !controller.checkAvailability().recognitionAvailable)

        controller.shutdown()
    }

    @Test
    fun `speech controller maps all android recognizer error codes without throwing`() {
        val codes = listOf(
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_AUDIO,
            SpeechRecognizer.ERROR_SERVER,
            SpeechRecognizer.ERROR_CLIENT,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
            10, 11, 12, 13, 14,
            SpeechController.ERROR_RECOGNIZER_UNAVAILABLE,
            SpeechController.ERROR_LANGUAGE_PACK_MISSING,
            999
        )
        for (code in codes) {
            val hi = SpeechController.spokenMessageForError(code, AppLanguage.HINDI)
            val en = SpeechController.spokenMessageForError(code, AppLanguage.ENGLISH)
            assertTrue(hi.hi.isNotBlank())
            assertTrue(en.en.isNotBlank())
            assertTrue(SpeechController.errorCodeToName(code).isNotBlank())
        }
    }

    @Test
    fun `view model handles n best voice transcripts face enrollment and unknown face protection`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = DrishtiViewModel(app)
        vm.completeOnboarding()
        vm.setCameraPermission(true)
        vm.setKnownPeopleEnabled(true, announce = false)

        // 1. Noisy first candidate + valid second candidate switches detector model
        assertEquals(DetectorModelChoice.EFFICIENTDET_LITE2, vm.uiState.value.detectorModelChoice)
        vm.handleTranscriptCandidates(listOf("background tv chatter", "मॉडल बदलो"))
        ShadowLooper.idleMainLooper()
        assertEquals(DetectorModelChoice.YOLO26N, vm.uiState.value.detectorModelChoice)

        // 2. Drive face registration offer -> "हाँ" -> "प्रिया" -> "yes" -> persisted in encrypted DB
        val priyaEmb = FloatArray(8) { 0f }.also { it[0] = 1f }
        val unknownEmb = FloatArray(8) { 0f }.also { it[5] = 1f }
        val candidate = StableUnknownFace(
            trackKey = "test-face-track",
            face = DetectedFace(NormalizedBox(0.35f, 0.25f, 0.65f, 0.60f), 0.92f, sharpnessScore = 120.0),
            embedding = priyaEmb,
            direction = Direction.AHEAD,
            distance = DistanceBand.CLOSE,
            consecutiveFrames = 3,
            collectedEmbeddings = listOf(priyaEmb, priyaEmb, priyaEmb)
        )
        val transition = vm.registrationStateMachine.considerUnknownFace(candidate, nowMs = 1_000L)
        assertTrue(transition is FaceRegistrationStateMachine.Transition.SpeakAndListen)
        vm.handleTranscriptCandidates(listOf("noise", "हाँ"))
        assertEquals(FaceRegistrationStateMachine.Stage.AWAIT_NAME, vm.registrationStateMachine.stage)
        vm.handleTranscriptCandidates(listOf("प्रिया"))
        assertEquals(FaceRegistrationStateMachine.Stage.CONFIRM_NAME, vm.registrationStateMachine.stage)
        vm.handleTranscriptCandidates(listOf("yes"))
        assertEquals(FaceRegistrationStateMachine.Stage.IDLE, vm.registrationStateMachine.stage)
        assertTrue(vm.uiState.value.registeredPeople.any { it.name == "प्रिया" })

        // 3. Unknown face fixture fed across repeated frames must NEVER be announced as "प्रिया"
        // Reset lastMessage away from the enrollment confirmation first
        vm.describeAroundMe()
        assertFalse(vm.uiState.value.lastMessage.contains("प्रिया"))

        val unknownFace = DetectedFace(NormalizedBox(0.35f, 0.25f, 0.65f, 0.60f), 0.92f, sharpnessScore = 120.0)
        repeat(5) { step ->
            vm.ingestFaceObservations(
                listOf(EmbeddedFaceObservation(unknownFace, FaceMatchingPolicy.l2Normalize(unknownEmb))),
                nowMs = 10_000L + step * 700L
            )
            assertTrue(vm.uiState.value.lastFaceSimilarityText.contains("unknown"))
            assertFalse(
                "Unknown face must never announce enrolled name 'प्रिया'",
                vm.uiState.value.lastMessage.contains("प्रिया")
            )
        }

        // 4. Random noise outside active registration speaks notUnderstood
        vm.registrationStateMachine.cancelAndDiscard()
        vm.handleTranscriptCandidates(listOf("xyzzy bloop noise"))
        assertEquals(PhraseBook.notUnderstood.forLanguage(vm.uiState.value.spokenLanguage), vm.uiState.value.lastMessage)

        // 5. Expanded yes/no & negation protection + active registration retry + background alert suppression
        assertEquals(VoiceCommand.Yes, VoiceCommandMatcher.match("save it"))
        assertEquals(VoiceCommand.Yes, VoiceCommandMatcher.match("येस"))
        assertEquals(VoiceCommand.Yes, VoiceCommandMatcher.match("I said yes"))
        assertEquals(VoiceCommand.Yes, VoiceCommandMatcher.match("हाँ सेव करो"))
        assertEquals(VoiceCommand.No, VoiceCommandMatcher.match("don't save"))
        assertFalse(VoiceCommandMatcher.match("not yes") is VoiceCommand.Yes)
        assertFalse(VoiceCommandMatcher.match("नहीं ठीक") is VoiceCommand.Yes)

        // Start a fresh registration offer in AwaitYesNo
        val retryCandidate = candidate.copy(
            trackKey = "test-face-retry",
            embedding = FloatArray(8) { 0f }.also { it[2] = 1f },
            collectedEmbeddings = listOf(FloatArray(8) { 0f }.also { it[2] = 1f })
        )
        vm.registrationStateMachine.considerUnknownFace(retryCandidate, nowMs = 20_000L)
        assertEquals(FaceRegistrationStateMachine.Stage.AWAIT_YES_NO, vm.registrationStateMachine.stage)

        // Background non-urgent object detection during active registration must NOT interrupt prompt
        val chairBefore = org.drishtimitra.app.domain.FrameResult(
            detections = listOf(
                org.drishtimitra.app.domain.DetectedObject(
                    kind = org.drishtimitra.app.domain.ObjectKind.CHAIR,
                    confidence = 0.85f,
                    box = NormalizedBox(0.35f, 0.25f, 0.55f, 0.55f),
                    direction = Direction.AHEAD,
                    distance = DistanceBand.CLOSE,
                    isPathObstacle = true
                )
            ),
            latencyMs = 15L,
            fps = 6f
        )
        vm.onFrame(chairBefore)
        vm.onFrame(chairBefore)
        assertFalse(vm.uiState.value.lastMessage.contains("कुर्सी"))

        // ERROR_NO_MATCH during AWAIT_YES_NO must ask faceRegisterYesNoRetry (not voiceErrNoMatch)
        vm.handleVoiceError(SpeechRecognizer.ERROR_NO_MATCH)
        assertEquals(
            PhraseBook.faceRegisterYesNoRetry.forLanguage(vm.uiState.value.spokenLanguage),
            vm.uiState.value.lastMessage
        )
        assertEquals(FaceRegistrationStateMachine.Stage.AWAIT_YES_NO, vm.registrationStateMachine.stage)

        // User says "save it" -> advances cleanly to AWAIT_NAME
        vm.handleTranscriptCandidates(listOf("save it"))
        assertEquals(FaceRegistrationStateMachine.Stage.AWAIT_NAME, vm.registrationStateMachine.stage)

        // 6. "yes yes" and Hindi variations match Yes reliably, and VERY_CLOSE PERSON alerts do NOT break active registration
        assertEquals(VoiceCommand.Yes, VoiceCommandMatcher.match("yes yes"))
        assertEquals(VoiceCommand.Yes, VoiceCommandMatcher.match("हाँ सेव कर दो"))
        assertEquals(VoiceCommand.Yes, VoiceCommandMatcher.match("यस सर"))

        val yesYesCandidate = candidate.copy(
            trackKey = "test-face-yes-yes",
            embedding = FloatArray(8) { 0f }.also { it[3] = 1f },
            collectedEmbeddings = listOf(FloatArray(8) { 0f }.also { it[3] = 1f })
        )
        vm.registrationStateMachine.cancelAndDiscard()
        vm.registrationStateMachine.considerUnknownFace(yesYesCandidate, nowMs = 30_000L)
        assertEquals(FaceRegistrationStateMachine.Stage.AWAIT_YES_NO, vm.registrationStateMachine.stage)

        val closePersonFrame = org.drishtimitra.app.domain.FrameResult(
            detections = listOf(
                org.drishtimitra.app.domain.DetectedObject(
                    kind = org.drishtimitra.app.domain.ObjectKind.PERSON,
                    confidence = 0.94f,
                    box = NormalizedBox(0.20f, 0.15f, 0.80f, 0.90f),
                    direction = Direction.AHEAD,
                    distance = DistanceBand.VERY_CLOSE,
                    isPathObstacle = true
                )
            ),
            latencyMs = 15L,
            fps = 6f
        )
        vm.onFrame(closePersonFrame)
        vm.onFrame(closePersonFrame)
        assertEquals(FaceRegistrationStateMachine.Stage.AWAIT_YES_NO, vm.registrationStateMachine.stage)

        // Passive standby noise must not emit "notUnderstood" over lastMessage
        val prevMsg = vm.uiState.value.lastMessage
        vm.registrationStateMachine.cancelAndDiscard()
        vm.handleTranscriptCandidates(listOf("random tv background chatter"), fromInteractiveSession = false)
        assertEquals(prevMsg, vm.uiState.value.lastMessage)

        // Re-enter AWAIT_YES_NO (fresh trackKey) and verify "yes yes" -> "राहुल" -> "yes yes" saves person
        vm.registrationStateMachine.considerUnknownFace(
            yesYesCandidate.copy(trackKey = "test-face-yes-yes-save"),
            nowMs = 40_000L
        )
        vm.handleTranscriptCandidates(listOf("yes yes"), fromInteractiveSession = false)
        assertEquals(FaceRegistrationStateMachine.Stage.AWAIT_NAME, vm.registrationStateMachine.stage)
        vm.handleTranscriptCandidates(listOf("राहुल"), fromInteractiveSession = true)
        assertEquals(FaceRegistrationStateMachine.Stage.CONFIRM_NAME, vm.registrationStateMachine.stage)
        vm.handleTranscriptCandidates(listOf("yes yes"), fromInteractiveSession = false)
        assertEquals(FaceRegistrationStateMachine.Stage.IDLE, vm.registrationStateMachine.stage)
        assertTrue(vm.uiState.value.registeredPeople.any { it.name == "राहुल" })

        // 7. Continuous voice listening & face model preference persistence
        vm.setContinuousVoiceListening(false, announce = false)
        vm.setFaceModelChoice(org.drishtimitra.app.vision.FaceModelChoice.MOBILEFACENET)
        vm.grantFaceModelDownloadConsent()
        val reloadedVm = DrishtiViewModel(app)
        assertFalse(reloadedVm.uiState.value.continuousVoiceListening)
        assertEquals(org.drishtimitra.app.vision.FaceModelChoice.MOBILEFACENET, reloadedVm.uiState.value.faceModelChoice)
        assertTrue(reloadedVm.uiState.value.faceModelConsentGranted)

        // Clean up test prefs, face store & state machine so sibling tests see defaults
        reloadedVm.setContinuousVoiceListening(true, announce = false)
        reloadedVm.setFaceModelChoice(org.drishtimitra.app.vision.FaceModelChoice.FACENET_512)
        reloadedVm.registrationStateMachine.cancelAndDiscard()
        reloadedVm.encryptedFaceStore.deleteEveryone()
    }
}

