package org.drishtimitra.app

import android.graphics.Bitmap
import android.graphics.Color
import org.drishtimitra.app.domain.CaregiverPinManager
import org.drishtimitra.app.domain.DetectedFace
import org.drishtimitra.app.domain.Direction
import org.drishtimitra.app.domain.DistanceBand
import org.drishtimitra.app.domain.EmbeddedFaceObservation
import org.drishtimitra.app.domain.FaceMatchingPolicy
import org.drishtimitra.app.domain.FaceRegistrationStateMachine
import org.drishtimitra.app.domain.KnownPersonTracker
import org.drishtimitra.app.domain.NormalizedBox
import org.drishtimitra.app.domain.PhraseBook
import org.drishtimitra.app.domain.RegisteredPerson
import org.drishtimitra.app.domain.StableUnknownFace
import org.drishtimitra.app.vision.EncryptedFaceStore
import org.drishtimitra.app.vision.FaceEvaluator
import org.drishtimitra.app.vision.FakeFaceEmbedder
import org.drishtimitra.app.vision.JvmAesGcmCipher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class KnownPeopleTest {

    private fun unitVec(dim: Int = 8, primaryIndex: Int = 0, secondaryIndex: Int = -1, secondaryWeight: Float = 0f): FloatArray {
        val v = FloatArray(dim)
        v[primaryIndex] = 1f
        if (secondaryIndex in 0 until dim) {
            v[secondaryIndex] = secondaryWeight
        }
        return FaceMatchingPolicy.l2Normalize(v)
    }

    private fun clearFace(
        left: Float = 0.35f,
        top: Float = 0.25f,
        right: Float = 0.65f,
        bottom: Float = 0.60f,
        confidence: Float = 0.92f,
        sharpness: Double = 120.0
    ) = DetectedFace(
        box = NormalizedBox(left, top, right, bottom),
        confidence = confidence,
        sharpnessScore = sharpness
    )

    @Test
    fun `matching policy enforces threshold and required margin between best and second best`() {
        val rahulVec = unitVec(dim = 8, primaryIndex = 0)
        val amitCloseVec = FaceMatchingPolicy.l2Normalize(floatArrayOf(0.95f, 0.31f, 0f, 0f, 0f, 0f, 0f, 0f))
        val priyaDistinctVec = unitVec(dim = 8, primaryIndex = 2)

        val rahul = RegisteredPerson("p1", "राहुल", listOf(rahulVec), 1000L)
        val priya = RegisteredPerson("p2", "प्रिया", listOf(priyaDistinctVec), 1000L)
        val amitAmbiguous = RegisteredPerson("p3", "अमित", listOf(amitCloseVec), 1000L)

        // 1. Clear match when Rahul is distinct from Priya (similarity 1.0, second best 0.0, margin 1.0)
        val clearMatch = FaceMatchingPolicy.matchEmbedding(rahulVec, listOf(rahul, priya))
        assertNotNull(clearMatch)
        assertEquals("p1", clearMatch!!.personId)
        assertEquals("राहुल", clearMatch.name)
        assertTrue(clearMatch.similarity >= FaceMatchingPolicy.MIN_COSINE_SIMILARITY)
        assertTrue(clearMatch.margin >= FaceMatchingPolicy.MIN_SECOND_BEST_MARGIN)

        // 2. Below similarity threshold -> rejected (null)
        val unknownVec = unitVec(dim = 8, primaryIndex = 5)
        assertNull(FaceMatchingPolicy.matchEmbedding(unknownVec, listOf(rahul, priya)))

        // 3. Above similarity threshold for both Rahul and Amit, but margin < 0.08f -> rejected (null)
        val betweenRahulAndAmit = FaceMatchingPolicy.l2Normalize(floatArrayOf(0.98f, 0.16f, 0f, 0f, 0f, 0f, 0f, 0f))
        val ambiguousMatch = FaceMatchingPolicy.matchEmbedding(
            betweenRahulAndAmit,
            listOf(rahul, amitAmbiguous)
        )
        assertNull("Ambiguous match violating second-best margin must return null", ambiguousMatch)
    }

    @Test
    fun `quality gate skips small or blurry faces`() {
        val tooSmall = clearFace(left = 0.45f, top = 0.45f, right = 0.52f, bottom = 0.52f)
        val tooBlurry = clearFace(sharpness = 12.0)
        val lowConf = clearFace(confidence = 0.40f)
        val good = clearFace()

        assertFalse(FaceMatchingPolicy.isQualitySufficient(tooSmall))
        assertFalse(FaceMatchingPolicy.isQualitySufficient(tooBlurry))
        assertFalse(FaceMatchingPolicy.isQualitySufficient(lowConf))
        assertTrue(FaceMatchingPolicy.isQualitySufficient(good))
    }

    @Test
    fun `tracker requires consecutive frame agreement and enforces per person cooldown`() {
        val tracker = KnownPersonTracker(
            requiredConsecutiveFrames = 3,
            perPersonCooldownMs = 60_000L
        )
        val rahulVec = unitVec(dim = 8, primaryIndex = 0)
        val people = listOf(RegisteredPerson("p1", "राहुल", listOf(rahulVec), 0L))
        val obs = listOf(EmbeddedFaceObservation(clearFace(), rahulVec))

        // Frame 1 & Frame 2: not yet at 3 consecutive frames -> no announcement
        val snap1 = tracker.ingest(obs, people, nowMs = 1_000L)
        assertTrue(snap1.announcements.isEmpty())

        val snap2 = tracker.ingest(obs, people, nowMs = 1_700L)
        assertTrue(snap2.announcements.isEmpty())

        // Frame 3: 3 consecutive agreements -> announces "राहुल" once
        val snap3 = tracker.ingest(obs, people, nowMs = 2_400L)
        assertEquals(1, snap3.announcements.size)
        assertEquals("राहुल", snap3.announcements[0].name)
        assertEquals(Direction.AHEAD, snap3.announcements[0].direction)
        assertEquals(DistanceBand.VERY_CLOSE, snap3.announcements[0].distance)

        // Frame 4 (within 60s cooldown): suppressed by per-person cooldown
        val snap4 = tracker.ingest(obs, people, nowMs = 10_000L)
        assertTrue("Cooldown must suppress repeat announcement", snap4.announcements.isEmpty())

        // Frame 5 (after 60s cooldown elapsed and track refreshed): announces again
        val snapAfterCooldown1 = tracker.ingest(obs, people, nowMs = 63_000L)
        val snapAfterCooldown2 = tracker.ingest(obs, people, nowMs = 63_700L)
        val snapAfterCooldown3 = tracker.ingest(obs, people, nowMs = 64_400L)
        val combined = snapAfterCooldown1.announcements + snapAfterCooldown2.announcements + snapAfterCooldown3.announcements
        assertEquals(1, combined.size)
        assertEquals("राहुल", combined[0].name)
    }

    @Test
    fun `multi face announcement caps at three faces with direction and distance`() {
        val tracker = KnownPersonTracker(requiredConsecutiveFrames = 2, maxAnnouncedFaces = 3)
        val v0 = unitVec(8, 0)
        val v1 = unitVec(8, 1)
        val v2 = unitVec(8, 2)
        val v3 = unitVec(8, 3)

        val people = listOf(
            RegisteredPerson("p0", "Asha", listOf(v0), 0L),
            RegisteredPerson("p1", "Bala", listOf(v1), 0L),
            RegisteredPerson("p2", "Charu", listOf(v2), 0L),
            RegisteredPerson("p3", "Dev", listOf(v3), 0L)
        )

        val frameObs = listOf(
            EmbeddedFaceObservation(clearFace(0.05f, 0.25f, 0.25f, 0.50f), v0), // LEFT
            EmbeddedFaceObservation(clearFace(0.38f, 0.20f, 0.62f, 0.58f), v1), // AHEAD, VERY_CLOSE
            EmbeddedFaceObservation(clearFace(0.72f, 0.25f, 0.92f, 0.50f), v2), // RIGHT
            EmbeddedFaceObservation(clearFace(0.10f, 0.60f, 0.26f, 0.78f), v3)  // LEFT, smaller
        )

        tracker.ingest(frameObs, people, nowMs = 1_000L)
        val snap = tracker.ingest(frameObs, people, nowMs = 1_700L)
        assertEquals(3, snap.announcements.size)
        assertEquals("Bala", snap.announcements.first().name)
        assertEquals(Direction.AHEAD, snap.announcements.first().direction)
    }

    @Test
    fun `registration state machine offers once per track and completes voice enrollment`() {
        val sm = FaceRegistrationStateMachine(targetEmbeddingsCount = 3, stepTimeoutMs = 15_000L)
        val emb1 = unitVec(8, 0)
        val emb2 = unitVec(8, 0, 1, 0.05f)
        val emb3 = unitVec(8, 0, 2, 0.05f)
        val candidate = StableUnknownFace(
            trackKey = "face-track-1",
            face = clearFace(),
            embedding = emb1,
            direction = Direction.AHEAD,
            distance = DistanceBand.CLOSE,
            consecutiveFrames = 4,
            thumbnailJpeg = byteArrayOf(1, 2, 3)
        )

        // 1. First offer succeeds
        val offer = sm.considerUnknownFace(candidate, nowMs = 1_000L)
        assertTrue(offer is FaceRegistrationStateMachine.Transition.SpeakAndListen)
        assertTrue(sm.hasOfferedForTrack("face-track-1"))

        // 2. Saying "हाँ" / "yes" transitions to CapturingEmbeddings (already has 1 embedding, needs 2 more)
        val afterYes = sm.onVoiceTranscript("हाँ", nowMs = 2_000L)
        assertTrue(afterYes is FaceRegistrationStateMachine.Transition.SpeakOnly)
        assertTrue(sm.state is FaceRegistrationStateMachine.State.CapturingEmbeddings)

        // 3. Feed 2nd and 3rd frame embeddings
        val cap2 = sm.onFrameDuringCapture(emb2, null, nowMs = 2_600L)
        assertTrue(cap2 is FaceRegistrationStateMachine.Transition.None)

        val cap3 = sm.onFrameDuringCapture(emb3, null, nowMs = 3_200L)
        assertTrue(cap3 is FaceRegistrationStateMachine.Transition.SpeakAndListen)
        assertTrue(sm.state is FaceRegistrationStateMachine.State.AwaitingName)

        // 4. User speaks name ("राहुल") -> asks for confirmation ("मैंने राहुल सुना...")
        val afterName = sm.onVoiceTranscript("उनका नाम राहुल है", nowMs = 5_000L)
        assertTrue(afterName is FaceRegistrationStateMachine.Transition.SpeakAndListen)
        val confirmState = sm.state as FaceRegistrationStateMachine.State.ConfirmingName
        assertEquals("राहुल", confirmState.candidateName)

        // 5. User confirms ("हाँ") -> emits CompleteRegistration and resets to Idle
        val completed = sm.onVoiceTranscript("हाँ", nowMs = 7_000L)
        assertTrue(completed is FaceRegistrationStateMachine.Transition.CompleteRegistration)
        val reg = completed as FaceRegistrationStateMachine.Transition.CompleteRegistration
        assertEquals("राहुल", reg.name)
        assertEquals(3, reg.embeddings.size)
        assertTrue(sm.state is FaceRegistrationStateMachine.State.Idle)

        // 6. Same trackKey is NEVER offered again
        val repeatOffer = sm.considerUnknownFace(candidate, nowMs = 9_000L)
        assertTrue(repeatOffer is FaceRegistrationStateMachine.Transition.None)
    }

    @Test
    fun `explicit state machine transitions Idle to UnknownFaceStable to AskRegister to AwaitYesNo to AwaitName to ConfirmName to Save`() {
        val loggedEvents = mutableListOf<String>()
        val sm = FaceRegistrationStateMachine(
            logger = { loggedEvents += it }
        )
        assertEquals(10_000L, sm.stepTimeoutMs)
        assertEquals(FaceRegistrationStateMachine.Stage.IDLE, sm.stage)

        val emb = unitVec(8, 0)
        val candidate = StableUnknownFace(
            trackKey = "face-track-default",
            face = clearFace(),
            embedding = emb,
            direction = Direction.AHEAD,
            distance = DistanceBand.CLOSE,
            consecutiveFrames = 4,
            collectedEmbeddings = listOf(emb)
        )

        // Idle -> UnknownFaceStable -> AskRegister -> AwaitYesNo
        val offer = sm.considerUnknownFace(candidate, nowMs = 1_000L)
        assertTrue(offer is FaceRegistrationStateMachine.Transition.SpeakAndListen)
        assertEquals(FaceRegistrationStateMachine.Stage.AWAIT_YES_NO, sm.stage)

        // User says "yes" -> AwaitName
        val askName = sm.onVoiceTranscript("yes", nowMs = 2_000L)
        assertTrue(askName is FaceRegistrationStateMachine.Transition.SpeakAndListen)
        assertEquals(FaceRegistrationStateMachine.Stage.AWAIT_NAME, sm.stage)

        // User speaks name -> ConfirmName
        val confirmName = sm.onVoiceTranscript("Priya", nowMs = 3_500L)
        assertTrue(confirmName is FaceRegistrationStateMachine.Transition.SpeakAndListen)
        assertEquals(FaceRegistrationStateMachine.Stage.CONFIRM_NAME, sm.stage)

        // User confirms "yes" -> Save -> Idle
        val saveTransition = sm.onVoiceTranscript("yes", nowMs = 5_000L)
        assertTrue(saveTransition is FaceRegistrationStateMachine.Transition.CompleteRegistration)
        val completed = saveTransition as FaceRegistrationStateMachine.Transition.CompleteRegistration
        assertEquals("Priya", completed.name)
        assertEquals(FaceRegistrationStateMachine.Stage.IDLE, sm.stage)

        assertEquals(
            listOf(
                FaceRegistrationStateMachine.Stage.IDLE,
                FaceRegistrationStateMachine.Stage.UNKNOWN_FACE_STABLE,
                FaceRegistrationStateMachine.Stage.ASK_REGISTER,
                FaceRegistrationStateMachine.Stage.AWAIT_YES_NO,
                FaceRegistrationStateMachine.Stage.AWAIT_NAME,
                FaceRegistrationStateMachine.Stage.CONFIRM_NAME,
                FaceRegistrationStateMachine.Stage.SAVE,
                FaceRegistrationStateMachine.Stage.IDLE
            ),
            sm.transitionHistory
        )
        assertTrue(loggedEvents.isNotEmpty())
    }

    @Test
    fun `registration state machine handles no and dont ask today and timeout and name retry`() {
        val sm = FaceRegistrationStateMachine(targetEmbeddingsCount = 2, stepTimeoutMs = 10_000L)
        val emb1 = unitVec(8, 1)
        val candidate1 = StableUnknownFace(
            trackKey = "track-A",
            face = clearFace(),
            embedding = emb1,
            direction = Direction.AHEAD,
            distance = DistanceBand.CLOSE,
            consecutiveFrames = 4
        )

        // Case 1: User says "नहीं" -> zeros temporary embedding, returns to Idle,
        // and suppresses re-asking for THAT person for the session (even with a new trackKey)
        sm.considerUnknownFace(candidate1, nowMs = 1_000L)
        val offeringBuffer = (sm.state as FaceRegistrationStateMachine.State.OfferingRegistration).initialEmbedding
        val declined = sm.onVoiceTranscript("नहीं", nowMs = 2_000L)
        assertTrue(declined is FaceRegistrationStateMachine.Transition.SpeakOnly)
        assertTrue("Temporary embedding buffer must be zeroed immediately on decline", offeringBuffer.all { it == 0f })
        assertTrue(sm.state is FaceRegistrationStateMachine.State.Idle)
        assertTrue(sm.isPersonDeclinedInSession("track-A-reentered", emb1))
        val reenteredSamePerson = sm.considerUnknownFace(
            candidate1.copy(trackKey = "track-A-reentered", embedding = emb1.copyOf()),
            nowMs = 2_500L
        )
        assertTrue(
            "Declining with 'no' must suppress re-asking for that same person for the session",
            reenteredSamePerson is FaceRegistrationStateMachine.Transition.None
        )

        // Case 2: A DIFFERENT person (emb2) is offered registration; tests name retry + caregiver typed fallback
        val emb2 = unitVec(8, 2)
        val candidate2 = candidate1.copy(
            trackKey = "track-B",
            embedding = emb2,
            collectedEmbeddings = listOf(emb2)
        )
        sm.considerUnknownFace(candidate2, nowMs = 3_000L)
        sm.onVoiceTranscript("yes", nowMs = 3_500L)
        sm.onFrameDuringCapture(emb2, null, nowMs = 4_000L)
        assertTrue(sm.state is FaceRegistrationStateMachine.State.AwaitingName)

        // Misrecognized name ("मोहन") -> user says "नहीं" on confirmation -> retries name
        sm.onVoiceTranscript("मोहन", nowMs = 5_000L)
        assertTrue(sm.state is FaceRegistrationStateMachine.State.ConfirmingName)
        val retryPrompt = sm.onVoiceTranscript("नहीं", nowMs = 6_000L)
        assertTrue(retryPrompt is FaceRegistrationStateMachine.Transition.SpeakAndListen)
        assertTrue(sm.state is FaceRegistrationStateMachine.State.AwaitingName)

        // User spells out "A M I T" on retry -> normalized to "Amit"
        sm.onVoiceTranscript("A M I T", nowMs = 7_000L)
        val confirmSpelled = sm.state as FaceRegistrationStateMachine.State.ConfirmingName
        assertEquals("Amit", confirmSpelled.candidateName)

        // If user says "no" again after max attempts -> transitions to AwaitingCaregiverTypedName
        val fallbackTransition = sm.onVoiceTranscript("no", nowMs = 8_000L)
        assertTrue(fallbackTransition is FaceRegistrationStateMachine.Transition.SpeakOnly)
        assertTrue(sm.state is FaceRegistrationStateMachine.State.AwaitingCaregiverTypedName)

        // Helper completes registration via Caregiver Mode typed input
        val typedCompletion = sm.submitCaregiverTypedName("अमित कुमार")
        assertNotNull(typedCompletion)
        assertEquals("अमित कुमार", typedCompletion!!.name)
        assertTrue(sm.state is FaceRegistrationStateMachine.State.Idle)

        // Case 3: 10-second silence timeout zeros temporary embeddings and speaks timeout message
        val emb3 = unitVec(8, 3)
        val candidate3 = candidate1.copy(
            trackKey = "track-C",
            embedding = emb3,
            collectedEmbeddings = listOf(emb3)
        )
        sm.considerUnknownFace(candidate3, nowMs = 20_000L)
        val timeoutBuffer = (sm.state as FaceRegistrationStateMachine.State.OfferingRegistration).initialEmbedding
        val timeoutTransition = sm.checkTimeout(nowMs = 30_000L)
        assertTrue(timeoutTransition is FaceRegistrationStateMachine.Transition.SpeakOnly)
        assertEquals(
            PhraseBook.faceRegisterTimeout,
            (timeoutTransition as FaceRegistrationStateMachine.Transition.SpeakOnly).message
        )
        assertTrue(timeoutBuffer.all { it == 0f })
        assertTrue(sm.state is FaceRegistrationStateMachine.State.Idle)

        // Case 4: "आज फिर मत पूछो" / "don't ask again today" suppresses all future offers for 24h
        val emb4 = unitVec(8, 4)
        val candidate4 = candidate1.copy(
            trackKey = "track-D",
            embedding = emb4,
            collectedEmbeddings = listOf(emb4)
        )
        sm.considerUnknownFace(candidate4, nowMs = 40_000L)
        sm.onVoiceTranscript("आज फिर मत पूछो", nowMs = 41_000L)
        assertTrue(sm.isSuppressed(nowMs = 50_000L))
        val emb5 = unitVec(8, 5)
        val suppressedOffer = sm.considerUnknownFace(
            candidate1.copy(trackKey = "track-E", embedding = emb5, collectedEmbeddings = listOf(emb5)),
            nowMs = 50_000L
        )
        assertTrue(suppressedOffer is FaceRegistrationStateMachine.Transition.None)

        // Case 5: Interrupted by another voice command zeros temporary embeddings immediately
        val candidate5 = candidate1.copy(
            trackKey = "track-F",
            embedding = emb5,
            collectedEmbeddings = listOf(emb5)
        )
        val smInterrupt = FaceRegistrationStateMachine(targetEmbeddingsCount = 2, stepTimeoutMs = 10_000L)
        smInterrupt.considerUnknownFace(candidate5, nowMs = 60_000L)
        val interruptBuffer = (smInterrupt.state as FaceRegistrationStateMachine.State.OfferingRegistration).initialEmbedding
        smInterrupt.cancelAndDiscard()
        assertTrue(interruptBuffer.all { it == 0f })
        assertTrue(smInterrupt.state is FaceRegistrationStateMachine.State.Idle)

        // Case 6: Unrecognized transcript in AwaitYesNo retries once before declining safely
        val smRetry = FaceRegistrationStateMachine(targetEmbeddingsCount = 1, stepTimeoutMs = 10_000L)
        val retryCand = candidate1.copy(trackKey = "track-G", embedding = emb5, collectedEmbeddings = listOf(emb5))
        smRetry.considerUnknownFace(retryCand, nowMs = 70_000L)
        val firstUnclear = smRetry.onVoiceTranscript("unrecognized mumble", nowMs = 71_000L)
        assertTrue(firstUnclear is FaceRegistrationStateMachine.Transition.SpeakAndListen)
        assertEquals(FaceRegistrationStateMachine.Stage.AWAIT_YES_NO, smRetry.stage)
        val thenYes = smRetry.onVoiceTranscript("हाँ सेव करो", nowMs = 72_000L)
        assertTrue(thenYes is FaceRegistrationStateMachine.Transition.SpeakAndListen)
        assertEquals(FaceRegistrationStateMachine.Stage.AWAIT_NAME, smRetry.stage)
    }

    @Test
    fun `face pipeline runner runs detector when embedder is missing and flags embedderMissing`() {
        val fakeDetector = object : org.drishtimitra.app.vision.FaceDetectorEngine {
            override val modelDescription: String = "FakeFaceDetector"
            override fun detectFaces(frameBitmap: Bitmap): List<DetectedFace> = listOf(clearFace())
            override fun close() = Unit
        }
        val missingEmbedder = org.drishtimitra.app.vision.UnconfiguredCommercialFaceEmbedder()
        val runner = org.drishtimitra.app.vision.FacePipelineRunner(
            faceDetectorProvider = { fakeDetector },
            faceEmbedderProvider = { missingEmbedder }
        )

        assertTrue(
            "FacePipelineRunner must run face detector even when embedder is missing so missing-model warning can be spoken",
            runner.shouldRun(
                knownPeopleEnabled = true,
                hasPersonDetection = true,
                registrationCapturing = false,
                nowMs = 5_000L
            )
        )
    }

    @Test
    fun `encrypted face store round trip and thumbnail stripping and delete flows`() {
        val tempDir = Files.createTempDirectory("drishti_face_store_test").toFile()
        try {
            val storeFile = File(tempDir, "faces_encrypted.bin")
            val cipher = JvmAesGcmCipher()
            val store = EncryptedFaceStore(storeFile, cipher)

            val v1 = unitVec(16, 0)
            val v2 = unitVec(16, 1)
            val thumb = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 4)

            store.registerPerson("राहुल", listOf(v1), thumbnailJpeg = thumb, saveThumbnails = true, nowMs = 100L)
            store.registerPerson("Priya", listOf(v2), thumbnailJpeg = thumb, saveThumbnails = true, nowMs = 200L)

            assertTrue("Encrypted file must exist on disk", storeFile.exists())
            val rawDiskString = String(storeFile.readBytes(), Charsets.UTF_8)
            assertFalse("Plaintext name must never appear in encrypted disk file", rawDiskString.contains("राहुल"))
            assertFalse("Plaintext name must never appear in encrypted disk file", rawDiskString.contains("Priya"))

            // Reload from disk with a fresh EncryptedFaceStore sharing the same cipher key
            val reloadedStore = EncryptedFaceStore(storeFile, cipher)
            val people = reloadedStore.listPeople()
            assertEquals(2, people.size)
            assertEquals("राहुल", people[0].name)
            assertNotNull(people[0].thumbnailJpeg)
            assertTrue(FaceMatchingPolicy.cosineSimilarity(v1, people[0].embeddings[0]) > 0.999f)

            // Strip thumbnails when user turns off thumbnail setting
            reloadedStore.stripAllThumbnails()
            assertTrue(reloadedStore.listPeople().all { it.thumbnailJpeg == null })

            // Voice delete by name ("राहुल को भूल जाओ" -> parseForgetPersonCommand -> deletePersonByName)
            val parsedHindiForget = PhraseBook.parseForgetPersonCommand("राहुल को भूल जाओ")
            assertEquals("राहुल", parsedHindiForget)
            val deletedName = reloadedStore.deletePersonByName(parsedHindiForget!!)
            assertEquals("राहुल", deletedName)
            assertEquals(1, reloadedStore.listPeople().size)

            // Delete everyone ("सबको हटाओ") wipes file and rotates key
            assertTrue(PhraseBook.isDeleteEveryoneCommand("सबको हटाओ"))
            reloadedStore.deleteEveryone()
            assertTrue(reloadedStore.listPeople().isEmpty())
            assertFalse(storeFile.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `caregiver pin manager hashes with PBKDF2 and locks out after five failed attempts`() {
        val storage = CaregiverPinManager.InMemoryPinStorage()
        val pinManager = CaregiverPinManager(storage = storage, iterations = 15_000)

        assertFalse(pinManager.isPinConfigured())
        assertFalse("Too short PIN must be rejected", pinManager.setPin("12"))
        assertTrue(pinManager.setPin("4826"))
        assertTrue(pinManager.isPinConfigured())
        assertFalse("Plaintext PIN must never be stored in hash", storage.hashBase64!!.contains("4826"))

        // Correct PIN succeeds
        assertEquals(
            CaregiverPinManager.VerifyResult.Success,
            pinManager.verifyPin("4826", nowEpochMs = 1_000L)
        )

        // 4 wrong attempts return InvalidPin with decreasing remaining attempts
        for (attempt in 1..4) {
            val res = pinManager.verifyPin("0000", nowEpochMs = 2_000L + attempt)
            assertTrue(res is CaregiverPinManager.VerifyResult.InvalidPin)
            assertEquals(5 - attempt, (res as CaregiverPinManager.VerifyResult.InvalidPin).remainingAttempts)
        }

        // 5th wrong attempt triggers 5-minute lockout
        val fifth = pinManager.verifyPin("0000", nowEpochMs = 3_000L)
        assertTrue(fifth is CaregiverPinManager.VerifyResult.LockedOut)

        // Even the correct PIN is rejected while locked out
        val duringLockout = pinManager.verifyPin("4826", nowEpochMs = 10_000L)
        assertTrue(duringLockout is CaregiverPinManager.VerifyResult.LockedOut)

        // After 5 minutes (300_000 ms), lockout expires and correct PIN succeeds
        val afterExpiry = pinManager.verifyPin("4826", nowEpochMs = 305_000L)
        assertEquals(CaregiverPinManager.VerifyResult.Success, afterExpiry)
    }

    @Test
    fun `debug face evaluator computes FAR and FRR from enrolled and probes folders`() {
        val tempRoot = Files.createTempDirectory("drishti_face_eval").toFile()
        try {
            val enrolledRahul = File(tempRoot, "enrolled/Rahul").apply { mkdirs() }
            val enrolledPriya = File(tempRoot, "enrolled/Priya").apply { mkdirs() }
            val probesRahul = File(tempRoot, "probes/Rahul").apply { mkdirs() }
            val probesUnknown = File(tempRoot, "probes/unknown").apply { mkdirs() }

            val fEnrolledRahul = File(enrolledRahul, "1.jpg").apply { writeBytes(byteArrayOf(1)) }
            val fEnrolledPriya = File(enrolledPriya, "1.jpg").apply { writeBytes(byteArrayOf(2)) }
            val fProbeRahulGood = File(probesRahul, "good.jpg").apply { writeBytes(byteArrayOf(3)) }
            val fProbeRahulMiss = File(probesRahul, "miss.jpg").apply { writeBytes(byteArrayOf(4)) }
            val fProbeUnknownGood = File(probesUnknown, "u1.jpg").apply { writeBytes(byteArrayOf(5)) }
            val fProbeUnknownFalseAccept = File(probesUnknown, "u2.jpg").apply { writeBytes(byteArrayOf(6)) }

            val vecByFile = mapOf(
                fEnrolledRahul.absolutePath to unitVec(8, 0),
                fEnrolledPriya.absolutePath to unitVec(8, 1),
                fProbeRahulGood.absolutePath to unitVec(8, 0),       // Genuine accept
                fProbeRahulMiss.absolutePath to unitVec(8, 4),       // Genuine false reject
                fProbeUnknownGood.absolutePath to unitVec(8, 5),     // Impostor true reject
                fProbeUnknownFalseAccept.absolutePath to unitVec(8, 1) // Impostor false accept as Priya
            )

            val embedder = FakeFaceEmbedder(embeddingDimension = 8)
            val evaluator = FaceEvaluator(
                fileEmbedderOverride = { file -> vecByFile[file.absolutePath] }
            )

            val report = evaluator.evaluateFolder(tempRoot, embedder)
            assertEquals(2, report.enrolledPeopleCount)
            assertEquals(2, report.enrolledImagesCount)
            assertEquals(2, report.genuineProbesCount)
            assertEquals(2, report.impostorProbesCount)
            assertEquals(1, report.falseRejects)
            assertEquals(1, report.falseAccepts)
            assertEquals(0.5, report.falseRejectRate!!, 1e-6)
            assertEquals(0.5, report.falseAcceptRate!!, 1e-6)

            val emptyDir = Files.createTempDirectory("empty_face_eval").toFile()
            val emptyReport = evaluator.evaluateFolder(emptyDir, embedder)
            assertEquals(0, emptyReport.totalProbesEvaluated)
            assertNull(emptyReport.falseAcceptRate)
            assertNull(emptyReport.falseRejectRate)
            emptyDir.deleteRecursively()
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `unknown and borderline face fixtures are never announced as any enrolled person name`() {
        val tracker = KnownPersonTracker(requiredConsecutiveFrames = 3)
        val rahulVec = unitVec(8, 0)
        val priyaVec = unitVec(8, 1)
        val people = listOf(
            RegisteredPerson("p1", "राहुल", listOf(rahulVec), 100L),
            RegisteredPerson("p2", "प्रिया", listOf(priyaVec), 100L)
        )

        // Borderline vector (~0.60 cosine similarity with राहुल, well below 0.72 threshold)
        val subThresholdVec = FaceMatchingPolicy.l2Normalize(floatArrayOf(0.60f, 0f, 0.80f, 0f, 0f, 0f, 0f, 0f))
        // Orthogonal stranger
        val strangerVec = unitVec(8, 6)
        // Tied vector equally similar to राहुल and प्रिया (~0.707 each, margin = 0.0 < 0.08)
        val tiedVec = FaceMatchingPolicy.l2Normalize(floatArrayOf(0.707f, 0.707f, 0f, 0f, 0f, 0f, 0f, 0f))

        for ((idx, vec) in listOf(subThresholdVec, strangerVec, tiedVec).withIndex()) {
            val faceBox = clearFace(left = 0.35f, top = 0.25f, right = 0.65f, bottom = 0.60f)
            repeat(5) { step ->
                val snap = tracker.ingest(
                    observations = listOf(EmbeddedFaceObservation(faceBox, vec)),
                    registeredPeople = people,
                    nowMs = (idx * 20_000L) + step * 700L
                )
                assertTrue(
                    "Unknown/borderline fixture #$idx must NEVER announce a known name",
                    snap.announcements.isEmpty()
                )
                assertNull(snap.lastMatchedPersonName)
            }
            tracker.clear()
        }
    }

    @Test
    fun `face model store validates TFL3 magic rejects invalid files and resolves FaceNet 512 before MobileFaceNet`() {
        val tempRoot = Files.createTempDirectory("drishti_face_model_store_test").toFile()
        try {
            val primaryDir = File(tempRoot, "primary")
            val fallbackDir = File(tempRoot, "fallback")
            val store = org.drishtimitra.app.vision.FaceModelStore(
                modelsDir = primaryDir,
                fallbackModelsDir = fallbackDir
            )

            assertFalse(store.isModelInstalled())
            assertEquals(160, org.drishtimitra.app.vision.FaceModelChoice.FACENET_512.expectedInputSizePx)
            assertEquals(512, org.drishtimitra.app.vision.FaceModelChoice.FACENET_512.expectedEmbeddingDim)
            assertTrue(org.drishtimitra.app.vision.FaceModelChoice.FACENET_512.downloadUrl.startsWith("https://huggingface.co/"))
            assertTrue(org.drishtimitra.app.vision.FaceModelChoice.MOBILEFACENET.downloadUrl.startsWith("https://raw.githubusercontent.com/"))
            assertEquals(
                org.drishtimitra.app.vision.FaceModelChoice.MOBILEFACENET,
                org.drishtimitra.app.vision.FaceModelChoice.fromFilename("mobilefacenet.tflite")
            )
            assertEquals(
                org.drishtimitra.app.vision.FaceModelChoice.FACENET_512,
                org.drishtimitra.app.vision.FaceModelChoice.fromFilename("facenet.tflite")
            )

            // 1. HTML / non-TFL3 binary must be rejected cleanly
            val htmlRes = store.importFromStream(
                input = "<!DOCTYPE html><html>not a model</html>".byteInputStream(),
                targetFilename = org.drishtimitra.app.vision.FaceModelChoice.FACENET_512.filename,
                minValidBytes = 128L
            )
            assertTrue(htmlRes.isFailure)
            assertFalse(store.isModelInstalled(minBytes = 128L))

            // Helper to create valid TFL3 flatbuffer header bytes
            fun validTfliteBytes(size: Int = 512): ByteArray = ByteArray(size) { 0x1A }.apply {
                this[4] = 'T'.code.toByte()
                this[5] = 'F'.code.toByte()
                this[6] = 'L'.code.toByte()
                this[7] = '3'.code.toByte()
            }

            // 2. Import MobileFaceNet first -> resolves MobileFaceNet
            val mobRes = store.importFromStream(
                input = validTfliteBytes(512).inputStream(),
                targetFilename = org.drishtimitra.app.vision.FaceModelChoice.MOBILEFACENET.filename,
                minValidBytes = 128L
            )
            assertTrue(mobRes.isSuccess)
            assertEquals(
                org.drishtimitra.app.vision.FaceModelChoice.MOBILEFACENET.filename,
                store.resolveInstalledModelFile(
                    org.drishtimitra.app.vision.FaceModelChoice.FACENET_512,
                    minBytes = 128L
                )?.name
            )

            // 3. Import FaceNet-512 -> preferred FaceNet-512 resolves first
            val facenetRes = store.importFromStream(
                input = validTfliteBytes(1024).inputStream(),
                targetFilename = org.drishtimitra.app.vision.FaceModelChoice.FACENET_512.filename,
                minValidBytes = 128L
            )
            assertTrue(facenetRes.isSuccess)
            assertEquals(
                org.drishtimitra.app.vision.FaceModelChoice.FACENET_512.filename,
                store.resolveInstalledModelFile(
                    org.drishtimitra.app.vision.FaceModelChoice.FACENET_512,
                    minBytes = 128L
                )?.name
            )
            assertEquals(
                org.drishtimitra.app.vision.FaceModelChoice.MOBILEFACENET.filename,
                store.resolveInstalledModelFile(
                    org.drishtimitra.app.vision.FaceModelChoice.MOBILEFACENET,
                    minBytes = 128L
                )?.name
            )

            // 4. Delete all installed models -> store reports empty again
            val deletedCount = store.deleteInstalledModels()
            assertEquals(2, deletedCount)
            assertFalse(store.isModelInstalled(minBytes = 128L))
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}

