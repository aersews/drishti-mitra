package org.drishtimitra.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.SpeechSpeed
import org.drishtimitra.app.ui.DrishtiUiState
import org.drishtimitra.app.ui.MainScreen
import org.drishtimitra.app.ui.OnboardingScreen
import org.drishtimitra.app.ui.Screen
import org.drishtimitra.app.ui.SettingsScreen
import org.drishtimitra.app.ui.theme.DrishtiTheme
import org.drishtimitra.app.vision.CameraAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class DrishtiUiSmokeTest {

    @get:Rule
    val compose = createComposeRule()

    private val analyzer = CameraAnalyzer(
        engineProvider = { null },
        onResult = {},
        onError = {}
    )

    @Test
    fun onboardingOffersStartAndListenAgain() {
        var started = false
        compose.setContent {
            DrishtiTheme {
                OnboardingScreen(
                    language = AppLanguage.HINDI,
                    onListenAgain = {},
                    onStart = { started = true },
                    onToggleLanguage = {}
                )
            }
        }
        compose.onNodeWithTag("onboarding_screen").assertIsDisplayed()
        compose.onNodeWithTag("onboarding_start_button").assertIsDisplayed()
        compose.onNodeWithTag("onboarding_start_button").performClick()
        assertTrue(started)
    }

    @Test
    fun mainScreenHasThreeLargeControls() {
        var described = false
        val state = DrishtiUiState(
            screen = Screen.MAIN,
            language = AppLanguage.HINDI,
            spokenLanguage = AppLanguage.HINDI,
            modelReady = true,
            cameraReady = true,
            cameraPermission = false,
            lastMessage = "परीक्षण संदेश"
        )
        compose.setContent {
            DrishtiTheme {
                MainScreen(
                    state = state,
                    analyzer = analyzer,
                    onDescribe = { described = true },
                    onVoice = {},
                    onSettings = {},
                    onCameraReady = {},
                    onCameraError = {},
                    onRetryCamera = {}
                )
            }
        }
        compose.onNodeWithTag("main_screen").assertIsDisplayed()
        compose.onNodeWithTag("describe_button").assertIsDisplayed()
        compose.onNodeWithTag("voice_button").assertIsDisplayed()
        compose.onNodeWithTag("settings_button").assertIsDisplayed()
        compose.onNodeWithTag("describe_button").performClick()
        assertTrue(described)
    }

    @Test
    fun settingsExposeLanguageAndSpeed() {
        var language: AppLanguage? = null
        var speed: SpeechSpeed? = null
        val state = DrishtiUiState(
            screen = Screen.SETTINGS,
            language = AppLanguage.HINDI,
            spokenLanguage = AppLanguage.HINDI,
            hindiAvailable = true,
            ttsAvailable = true,
            modelReady = true
        )
        compose.setContent {
            DrishtiTheme {
                SettingsScreen(
                    state = state,
                    onBack = {},
                    onSetLanguage = { language = it },
                    onSetSpeed = { speed = it },
                    onAutoAlerts = {},
                    onVibration = {},
                    onReplayTutorial = {},
                    onOpenPhoneSettings = {},
                    onOpenSpeechSettings = {}
                )
            }
        }
        compose.onNodeWithTag("settings_screen").assertIsDisplayed()
        compose.onNodeWithTag("settings_language_english").performScrollTo().performClick()
        assertEquals(AppLanguage.ENGLISH, language)
        compose.onNodeWithTag("settings_speed_slow").performScrollTo().performClick()
        assertEquals(SpeechSpeed.SLOW, speed)
    }
}

