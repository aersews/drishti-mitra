package org.drishtimitra.app

import org.drishtimitra.app.domain.Direction
import org.drishtimitra.app.domain.DistanceBand
import org.drishtimitra.app.domain.NormalizedBox
import org.drishtimitra.app.domain.ObjectKind
import org.drishtimitra.app.domain.PhraseBook
import org.drishtimitra.app.domain.TrackedObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhraseBookTest {

    private val forbidden = listOf(
        "clear", "safe", "free of obstacle", "no obstacle",
        "रास्ता साफ", "रास्ता साफ़", "सुरक्षित"
    )

    private fun tracked(
        kind: ObjectKind = ObjectKind.CHAIR,
        direction: Direction = Direction.AHEAD,
        distance: DistanceBand = DistanceBand.CLOSE,
        confidence: Float = 0.9f,
        path: Boolean = true
    ) = TrackedObject(
        key = "${kind.name}:${direction.name}",
        kind = kind,
        confidence = confidence,
        box = NormalizedBox(0.4f, 0.4f, 0.6f, 0.8f),
        direction = direction,
        distance = distance,
        isPathObstacle = path,
        hits = 3,
        isConfirmed = true
    )

    @Test
    fun `all spoken outputs avoid dangerous safety claims`() {
        val outputs = mutableListOf(
            PhraseBook.empty.hi,
            PhraseBook.empty.en,
            PhraseBook.privacy.hi,
            PhraseBook.privacy.en,
            PhraseBook.safety.hi,
            PhraseBook.safety.en,
            PhraseBook.howTo.hi,
            PhraseBook.howTo.en,
            PhraseBook.debugEvalTitle.hi,
            PhraseBook.debugEvalTitle.en,
            PhraseBook.debugEvalRun.hi,
            PhraseBook.debugEvalRun.en,
            PhraseBook.debugEvalRunning.hi,
            PhraseBook.debugEvalRunning.en,
            PhraseBook.debugEvalNoImages.hi,
            PhraseBook.debugEvalNoImages.en,
            PhraseBook.debugEvalSummary(0, 0L).hi,
            PhraseBook.debugEvalSummary(0, 0L).en,
            PhraseBook.debugEvalSummary(12, 38L).hi,
            PhraseBook.debugEvalSummary(12, 38L).en,
            PhraseBook.debugFaceEvalTitle.hi,
            PhraseBook.debugFaceEvalTitle.en,
            PhraseBook.debugFaceEvalRun.hi,
            PhraseBook.debugFaceEvalRun.en,
            PhraseBook.debugFaceEvalNoImages.hi,
            PhraseBook.debugFaceEvalNoImages.en,
            PhraseBook.debugFaceEvalSummary(0).hi,
            PhraseBook.debugFaceEvalSummary(0).en,
            PhraseBook.debugFaceEvalSummary(10).hi,
            PhraseBook.debugFaceEvalSummary(10).en,
            PhraseBook.sceneExplainingPausedAlerts.hi,
            PhraseBook.sceneExplainingPausedAlerts.en,
            PhraseBook.sceneModelNotInstalled.hi,
            PhraseBook.sceneModelNotInstalled.en,
            PhraseBook.sceneLowMemoryFallback.hi,
            PhraseBook.sceneLowMemoryFallback.en,
            PhraseBook.sceneErrorFallback.hi,
            PhraseBook.sceneErrorFallback.en,
            PhraseBook.sceneNoFrame.hi,
            PhraseBook.sceneNoFrame.en,
            PhraseBook.sceneCancelled.hi,
            PhraseBook.sceneCancelled.en,
            PhraseBook.sceneUnsure.hi,
            PhraseBook.sceneUnsure.en,
            PhraseBook.sceneStopButton.hi,
            PhraseBook.sceneStopButton.en,
            PhraseBook.sceneStopSubtitle.hi,
            PhraseBook.sceneStopSubtitle.en,
            PhraseBook.sceneLongPressHint.hi,
            PhraseBook.sceneLongPressHint.en,
            PhraseBook.sceneModelSectionTitle.hi,
            PhraseBook.sceneModelSectionTitle.en,
            PhraseBook.sceneModelConsentNotice.hi,
            PhraseBook.sceneModelConsentNotice.en,
            PhraseBook.sceneModelConsentButton.hi,
            PhraseBook.sceneModelConsentButton.en,
            PhraseBook.sceneModelDownloadBrowserButton.hi,
            PhraseBook.sceneModelDownloadBrowserButton.en,
            PhraseBook.sceneModelImportFileButton.hi,
            PhraseBook.sceneModelImportFileButton.en,
            PhraseBook.sceneModelImporting.hi,
            PhraseBook.sceneModelImporting.en,
            PhraseBook.sceneModelInstalledReady.hi,
            PhraseBook.sceneModelInstalledReady.en,
            PhraseBook.sceneModelNotInstalledLabel.hi,
            PhraseBook.sceneModelNotInstalledLabel.en,
            PhraseBook.sceneModelImportFailed.hi,
            PhraseBook.sceneModelImportFailed.en,
            PhraseBook.readTextButton.hi,
            PhraseBook.readTextButton.en,
            PhraseBook.readTextNoText.hi,
            PhraseBook.readTextNoText.en,
            PhraseBook.readTextBlurry.hi,
            PhraseBook.readTextBlurry.en,
            PhraseBook.readTextCutOffLeft.hi,
            PhraseBook.readTextCutOffLeft.en,
            PhraseBook.readTextCutOffRight.hi,
            PhraseBook.readTextCutOffRight.en,
            PhraseBook.readTextCutOffTop.hi,
            PhraseBook.readTextCutOffTop.en,
            PhraseBook.readTextCutOffBottom.hi,
            PhraseBook.readTextCutOffBottom.en,
            PhraseBook.readTextCutOffMultiple.hi,
            PhraseBook.readTextCutOffMultiple.en,
            PhraseBook.readTextError.hi,
            PhraseBook.readTextError.en,
            PhraseBook.knownPeopleSectionTitle.hi,
            PhraseBook.knownPeopleSectionTitle.en,
            PhraseBook.knownPeopleConsentNotice.hi,
            PhraseBook.knownPeopleConsentNotice.en,
            PhraseBook.knownPeopleEnableButton.hi,
            PhraseBook.knownPeopleEnableButton.en,
            PhraseBook.knownPeopleDisableButton.hi,
            PhraseBook.knownPeopleDisableButton.en,
            PhraseBook.knownPeopleEnabledConfirmation.hi,
            PhraseBook.knownPeopleEnabledConfirmation.en,
            PhraseBook.knownPeopleDisabledConfirmation.hi,
            PhraseBook.knownPeopleDisabledConfirmation.en,
            PhraseBook.faceRegisterOffer.hi,
            PhraseBook.faceRegisterOffer.en,
            PhraseBook.faceRegisterCapturing.hi,
            PhraseBook.faceRegisterCapturing.en,
            PhraseBook.faceRegisterAskName.hi,
            PhraseBook.faceRegisterAskName.en,
            PhraseBook.faceRegisterNameRetry.hi,
            PhraseBook.faceRegisterNameRetry.en,
            PhraseBook.faceRegisterRetryOrCaregiver.hi,
            PhraseBook.faceRegisterRetryOrCaregiver.en,
            PhraseBook.faceRegisterDeclined.hi,
            PhraseBook.faceRegisterDeclined.en,
            PhraseBook.faceRegisterSuppressedToday.hi,
            PhraseBook.faceRegisterSuppressedToday.en,
            PhraseBook.faceRegisterTimeout.hi,
            PhraseBook.faceRegisterTimeout.en,
            PhraseBook.faceRegisterConfirmName("राहुल").hi,
            PhraseBook.faceRegisterConfirmName("Rahul").en,
            PhraseBook.faceRegisteredSuccess("राहुल").hi,
            PhraseBook.faceRegisteredSuccess("Rahul").en,
            PhraseBook.looksLikePerson("राहुल", Direction.AHEAD, DistanceBand.CLOSE).hi,
            PhraseBook.looksLikePerson("Rahul", Direction.AHEAD, DistanceBand.CLOSE).en,
            PhraseBook.faceForgetConfirmPrompt("राहुल").hi,
            PhraseBook.faceForgetConfirmPrompt("Rahul").en,
            PhraseBook.faceForgotConfirmation("राहुल").hi,
            PhraseBook.faceForgotConfirmation("Rahul").en,
            PhraseBook.faceNotFoundToForget("राहुल").hi,
            PhraseBook.faceNotFoundToForget("Rahul").en,
            PhraseBook.faceDeleteEveryoneConfirmPrompt.hi,
            PhraseBook.faceDeleteEveryoneConfirmPrompt.en,
            PhraseBook.faceDeletedEveryoneConfirmation.hi,
            PhraseBook.faceDeletedEveryoneConfirmation.en,
            PhraseBook.faceDeleteCancelledConfirmation.hi,
            PhraseBook.faceDeleteCancelledConfirmation.en,
            PhraseBook.voiceErrNoMatch.hi,
            PhraseBook.voiceErrNoMatch.en,
            PhraseBook.voiceErrTimeout.hi,
            PhraseBook.voiceErrTimeout.en,
            PhraseBook.voiceErrBusy.hi,
            PhraseBook.voiceErrBusy.en,
            PhraseBook.voiceErrNetworkOrOfflinePack.hi,
            PhraseBook.voiceErrNetworkOrOfflinePack.en,
            PhraseBook.voiceErrAudio.hi,
            PhraseBook.voiceErrAudio.en,
            PhraseBook.voiceErrService.hi,
            PhraseBook.voiceErrService.en,
            PhraseBook.micLanguagePackMissing(org.drishtimitra.app.domain.AppLanguage.HINDI).hi,
            PhraseBook.micLanguagePackMissing(org.drishtimitra.app.domain.AppLanguage.HINDI).en,
            PhraseBook.micLanguagePackMissing(org.drishtimitra.app.domain.AppLanguage.ENGLISH).hi,
            PhraseBook.micLanguagePackMissing(org.drishtimitra.app.domain.AppLanguage.ENGLISH).en,
            PhraseBook.modelSwitchedToFastDetector.hi,
            PhraseBook.modelSwitchedToFastDetector.en,
            PhraseBook.modelSwitchedToSceneVlm.hi,
            PhraseBook.modelSwitchedToSceneVlm.en,
            PhraseBook.modelSwitchSceneVlmNotInstalled.hi,
            PhraseBook.modelSwitchSceneVlmNotInstalled.en,
            PhraseBook.voiceDebugButton.hi,
            PhraseBook.voiceDebugButton.en,
            PhraseBook.voiceDebugTitle.hi,
            PhraseBook.voiceDebugTitle.en,
            PhraseBook.faceEmbeddingModelMissing.hi,
            PhraseBook.faceEmbeddingModelMissing.en,
            PhraseBook.faceDebugButton.hi,
            PhraseBook.faceDebugButton.en,
            PhraseBook.faceDebugTitle.hi,
            PhraseBook.faceDebugTitle.en,
            PhraseBook.sceneStageModelPresent(2580L).hi,
            PhraseBook.sceneStageModelPresent(2580L).en,
            PhraseBook.sceneStageModelLoaded(420L).hi,
            PhraseBook.sceneStageModelLoaded(420L).en,
            PhraseBook.sceneStageModelLoadFailed("file error").hi,
            PhraseBook.sceneStageModelLoadFailed("file error").en,
            PhraseBook.sceneStageFrameCaptured.hi,
            PhraseBook.sceneStageFrameCaptured.en,
            PhraseBook.sceneStageInferenceStarted.hi,
            PhraseBook.sceneStageInferenceStarted.en,
            PhraseBook.sceneStageFirstToken(850L).hi,
            PhraseBook.sceneStageFirstToken(850L).en,
            PhraseBook.sceneStageFinished.hi,
            PhraseBook.sceneStageFinished.en,
            PhraseBook.sceneStageTimeout(45L).hi,
            PhraseBook.sceneStageTimeout(45L).en,
            PhraseBook.sceneStageError("timeout").hi,
            PhraseBook.sceneStageError("timeout").en,
            PhraseBook.sceneDebugButton.hi,
            PhraseBook.sceneDebugButton.en,
            PhraseBook.sceneDebugTitle.hi,
            PhraseBook.sceneDebugTitle.en,
            PhraseBook.detectorModelLabel.hi,
            PhraseBook.detectorModelLabel.en,
            PhraseBook.modelSwitchedToEfficientDet.hi,
            PhraseBook.modelSwitchedToEfficientDet.en,
            PhraseBook.modelSwitchedToYolo26n.hi,
            PhraseBook.modelSwitchedToYolo26n.en,
            PhraseBook.yolo26AgplLicenseWarning.hi,
            PhraseBook.yolo26AgplLicenseWarning.en,
            PhraseBook.debugDualEvalSummary(0, 0L, 0L).hi,
            PhraseBook.debugDualEvalSummary(0, 0L, 0L).en,
            PhraseBook.debugDualEvalSummary(3, 28L, 42L).hi,
            PhraseBook.debugDualEvalSummary(3, 28L, 42L).en
        )
        for (kind in ObjectKind.entries) {
            for (direction in Direction.entries) {
                for (distance in DistanceBand.entries) {
                    val obj = tracked(kind, direction, distance)
                    outputs += PhraseBook.describe(listOf(obj)).hi
                    outputs += PhraseBook.describe(listOf(obj)).en
                    outputs += PhraseBook.alert(obj).hi
                    outputs += PhraseBook.alert(obj).en
                }
            }
        }
        outputs.forEach { text ->
            val lower = text.lowercase()
            forbidden.forEach { word ->
                assertFalse("Unexpected '$word' in: $text", lower.contains(word))
            }
        }
    }

    @Test
    fun `known person announcement always uses tentative looks like wording`() {
        val text = PhraseBook.looksLikePerson("प्रिया", Direction.LEFT, DistanceBand.CLOSE)
        assertTrue(text.hi.startsWith("शायद प्रिया"))
        assertTrue(text.en.startsWith("Looks like प्रिया"))
    }

    @Test
    fun `empty description is honest and points to the cane`() {
        val hi = PhraseBook.describe(emptyList()).hi
        val en = PhraseBook.describe(emptyList()).en
        assertTrue(hi.contains("छड़ी"))
        assertTrue(hi.contains("सीढ़ियाँ"))
        assertTrue(en.contains("cane"))
        assertTrue(en.contains("steps"))
    }

    @Test
    fun `very close path hazard is actionable`() {
        val obj = tracked(distance = DistanceBand.VERY_CLOSE)
        assertTrue(PhraseBook.alert(obj).hi.contains("रुकें"))
        assertTrue(PhraseBook.alert(obj).en.contains("Stop"))
    }

    @Test
    fun `summary is limited to three distinct kinds`() {
        val objects = listOf(
            tracked(ObjectKind.CHAIR),
            tracked(ObjectKind.TABLE, Direction.LEFT),
            tracked(ObjectKind.PERSON, Direction.RIGHT),
            tracked(ObjectKind.BED, Direction.LEFT)
        )
        val en = PhraseBook.describe(objects).en
        assertTrue(en.contains("chair", ignoreCase = true))
        assertTrue(en.contains("table", ignoreCase = true))
        assertTrue(en.contains("person", ignoreCase = true))
        assertFalse(en.contains("bed", ignoreCase = true))
        assertTrue(en.contains("Move carefully"))
    }

    @Test
    fun `voice trigger accepts hindi and english variants`() {
        assertTrue(PhraseBook.isDescribeCommand("आस-पास क्या है"))
        assertTrue(PhraseBook.isDescribeCommand("what is around me"))
        assertTrue(PhraseBook.isDescribeCommand("aas paas kya hai"))
        assertTrue(PhraseBook.isDescribeCommand("describe scene"))
        assertTrue(PhraseBook.isDescribeCommand("दृश्य बताओ"))
        assertFalse(PhraseBook.isDescribeCommand("hello"))

        assertTrue(PhraseBook.isReadTextCommand("पढ़ो"))
        assertTrue(PhraseBook.isReadTextCommand("सामने क्या लिखा है पढ़िए"))
        assertTrue(PhraseBook.isReadTextCommand("padho"))
        assertTrue(PhraseBook.isReadTextCommand("read text"))
        assertTrue(PhraseBook.isReadTextCommand("what does it say"))
        assertFalse(PhraseBook.isReadTextCommand("hello"))

        assertTrue(PhraseBook.isSwitchModelCommand("switch model"))
        assertTrue(PhraseBook.isSwitchModelCommand("change model"))
        assertTrue(PhraseBook.isSwitchModelCommand("मॉडल बदलो"))
        assertTrue(PhraseBook.isSwitchModelCommand("model badlo"))

        assertTrue(PhraseBook.isRepeatCommand("repeat"))
        assertTrue(PhraseBook.isRepeatCommand("say again"))
        assertTrue(PhraseBook.isRepeatCommand("फिर से बोलो"))
        assertTrue(PhraseBook.isRepeatCommand("दोहराओ"))
        assertTrue(PhraseBook.isRepeatCommand("phir se bolo"))

        assertTrue(PhraseBook.isStopCommand("stop"))
        assertTrue(PhraseBook.isStopCommand("रूको"))
        assertTrue(PhraseBook.isStopCommand("बंद करो"))
        assertTrue(PhraseBook.isStopCommand("chup"))

        assertTrue(PhraseBook.isTurnOffFaceRecognitionCommand("चेहरा पहचान बंद करो"))
        assertTrue(PhraseBook.isTurnOffFaceRecognitionCommand("turn off face recognition"))
        assertTrue(PhraseBook.isDeleteEveryoneCommand("सबको हटाओ"))
        assertTrue(PhraseBook.isDeleteEveryoneCommand("delete everyone"))
        assertEquals("राहुल", PhraseBook.parseForgetPersonCommand("राहुल को भूल जाओ"))
        assertEquals("Amit", PhraseBook.parseForgetPersonCommand("forget Amit"))
        assertNull(PhraseBook.parseForgetPersonCommand("delete everyone"))

        assertTrue(PhraseBook.isYesResponse("हाँ"))
        assertTrue(PhraseBook.isYesResponse("yes"))
        assertTrue(PhraseBook.isNoResponse("नहीं"))
        assertTrue(PhraseBook.isNoResponse("no"))
        assertTrue(PhraseBook.isDontAskTodayResponse("आज फिर मत पूछो"))
        assertTrue(PhraseBook.isDontAskTodayResponse("don't ask again today"))
    }

    @Test
    fun `fuzzy voice command matcher handles near-miss transcriptions and n-best lists`() {
        val matcher = org.drishtimitra.app.domain.VoiceCommandMatcher
        // Fuzzy variations of the 7 required commands:
        assertEquals(
            org.drishtimitra.app.domain.VoiceCommand.DescribeScene,
            matcher.match("describ scene")
        )
        assertEquals(
            org.drishtimitra.app.domain.VoiceCommand.ReadText,
            matcher.match("reed text")
        )
        assertEquals(
            org.drishtimitra.app.domain.VoiceCommand.SwitchModel,
            matcher.match("swich model")
        )
        assertEquals(
            org.drishtimitra.app.domain.VoiceCommand.Repeat,
            matcher.match("repeet")
        )
        assertEquals(
            org.drishtimitra.app.domain.VoiceCommand.Stop,
            matcher.match("rukho")
        )
        assertEquals(
            org.drishtimitra.app.domain.VoiceCommand.Yes,
            matcher.match("haanji")
        )
        assertEquals(
            org.drishtimitra.app.domain.VoiceCommand.No,
            matcher.match("naheen")
        )

        // N-best candidate fallback: first candidate is noise, second is valid command
        assertEquals(
            org.drishtimitra.app.domain.VoiceCommand.SwitchModel,
            matcher.matchBest(listOf("random noise", "मॉडल बदलो"))
        )
    }

    @Test
    fun `every recognizer error code maps to a clear spoken message in hindi and english`() {
        val errorCodes = listOf(
            android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            android.speech.SpeechRecognizer.ERROR_NETWORK,
            android.speech.SpeechRecognizer.ERROR_AUDIO,
            android.speech.SpeechRecognizer.ERROR_SERVER,
            android.speech.SpeechRecognizer.ERROR_CLIENT,
            android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
            android.speech.SpeechRecognizer.ERROR_NO_MATCH,
            android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
            android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
            12, // ERROR_LANGUAGE_NOT_SUPPORTED
            13, // ERROR_LANGUAGE_UNAVAILABLE
            org.drishtimitra.app.speech.SpeechController.ERROR_RECOGNIZER_UNAVAILABLE,
            org.drishtimitra.app.speech.SpeechController.ERROR_LANGUAGE_PACK_MISSING
        )
        for (code in errorCodes) {
            val hi = org.drishtimitra.app.speech.SpeechController
                .spokenMessageForError(code, org.drishtimitra.app.domain.AppLanguage.HINDI)
            val en = org.drishtimitra.app.speech.SpeechController
                .spokenMessageForError(code, org.drishtimitra.app.domain.AppLanguage.ENGLISH)
            assertTrue("Blank Hindi message for code $code", hi.hi.isNotBlank())
            assertTrue("Blank English message for code $code", en.en.isNotBlank())
            val name = org.drishtimitra.app.speech.SpeechController.errorCodeToName(code)
            assertFalse("Unknown error code name for $code: $name", name.startsWith("ERROR_UNKNOWN"))
        }
    }
}
