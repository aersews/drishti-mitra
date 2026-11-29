package org.drishtimitra.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.PhraseBook
import org.drishtimitra.app.ui.theme.Amber
import org.drishtimitra.app.ui.theme.Danger
import org.drishtimitra.app.ui.theme.Info
import org.drishtimitra.app.ui.theme.Night
import org.drishtimitra.app.ui.theme.OnAmber
import org.drishtimitra.app.ui.theme.Success
import org.drishtimitra.app.ui.theme.TextPrimary
import org.drishtimitra.app.vision.CameraAnalyzer

@Composable
fun MainScreen(
    state: DrishtiUiState,
    analyzer: CameraAnalyzer,
    onDescribe: () -> Unit,
    onVoice: () -> Unit,
    onSettings: () -> Unit,
    onCameraReady: () -> Unit,
    onCameraError: () -> Unit,
    onRetryCamera: () -> Unit
) {
    val language = state.spokenLanguage
    val haptics = LocalHapticFeedback.current
    var cameraKey by remember { mutableIntStateOf(0) }

    val statusText = when {
        state.cameraError != null -> PhraseBook.cameraErrorStatus.forLanguage(language)
        !state.modelReady && state.modelError != null -> PhraseBook.modelErrorStatus.forLanguage(language)
        !state.modelReady -> PhraseBook.cameraLoadingStatus.forLanguage(language)
        !state.cameraReady -> PhraseBook.cameraLoadingStatus.forLanguage(language)
        else -> PhraseBook.cameraReadyStatus.forLanguage(language)
    }
    val statusColor = when {
        state.cameraError != null || (!state.modelReady && state.modelError != null) -> Danger
        !state.modelReady || !state.cameraReady -> Amber
        else -> Success
    }

    val fallbackMessage = when {
        state.cameraError != null -> PhraseBook.cameraError
        state.modelError != null && !state.modelReady -> PhraseBook.modelError
        !state.modelReady -> PhraseBook.modelLoading
        else -> PhraseBook.ready
    }
    val message = state.lastMessage.ifBlank { fallbackMessage.forLanguage(language) }

    Box(modifier = Modifier.fillMaxSize()) {
        if (state.cameraPermission && state.cameraError == null) {
            key(cameraKey) {
                CameraPreview(
                    analyzer = analyzer,
                    onReady = onCameraReady,
                    onError = onCameraError,
                    modifier = Modifier.fillMaxSize()
                )
            }
        } else {
            AppBackground {}
        }

        // Readability scrim. The camera preview is still visible for sighted helpers.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Night.copy(alpha = 0.46f),
                        0.32f to Night.copy(alpha = 0.10f),
                        0.58f to Night.copy(alpha = 0.72f),
                        1f to Night.copy(alpha = 0.97f)
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("main_screen")
        ) {
            AppHeader(
                language = language,
                status = statusText,
                statusColor = statusColor
            )

            Spacer(modifier = Modifier.weight(1f))

            if (state.cameraError != null) {
                SectionCard(borderColor = Danger) {
                    Text(
                        text = PhraseBook.cameraErrorStatus.forLanguage(language),
                        style = MaterialTheme.typography.titleMedium,
                        color = Danger
                    )
                    Text(
                        text = PhraseBook.cameraError.forLanguage(language),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onRetryCamera()
                            cameraKey++
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("camera_retry_button")
                            .semantics { contentDescription = PhraseBook.tryAgain.forLanguage(language) },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Amber,
                            contentColor = OnAmber
                        )
                    ) {
                        Text(PhraseBook.tryAgain.forLanguage(language), fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(modifier = Modifier.size(10.dp))
            }

            MessageCard(
                message = message,
                isListening = state.isListening,
                language = language
            )

            Spacer(modifier = Modifier.size(12.dp))

            PrimaryActionButton(
                title = PhraseBook.describeButton.forLanguage(language),
                subtitle = PhraseBook.describeSubtitle.forLanguage(language),
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onDescribe()
                },
                testTag = "describe_button"
            )

            Spacer(modifier = Modifier.size(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SecondaryActionButton(
                    title = PhraseBook.voiceButton.forLanguage(language),
                    icon = Icons.Default.Mic,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onVoice()
                    },
                    testTag = "voice_button",
                    modifier = Modifier.weight(1f)
                )
                SecondaryActionButton(
                    title = PhraseBook.settings.forLanguage(language),
                    icon = Icons.Default.Settings,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onSettings()
                    },
                    testTag = "settings_button",
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.size(10.dp))

            SafetyFootnote(language = language)
        }
    }
}
