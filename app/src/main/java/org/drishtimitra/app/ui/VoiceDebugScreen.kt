package org.drishtimitra.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.PhraseBook
import org.drishtimitra.app.domain.VoiceRecognizerState
import org.drishtimitra.app.ui.theme.Amber
import org.drishtimitra.app.ui.theme.Border
import org.drishtimitra.app.ui.theme.Danger
import org.drishtimitra.app.ui.theme.Info
import org.drishtimitra.app.ui.theme.OnAmber
import org.drishtimitra.app.ui.theme.Success
import org.drishtimitra.app.ui.theme.TextPrimary
import org.drishtimitra.app.ui.theme.TextSecondary

/**
 * Debug screen showing the last recognized text, active recognition language,
 * and real-time recognizer state (`VoiceRecognizerState`), plus availability
 * of standard and on-device speech recognition and a push-to-talk test trigger.
 */
@Composable
fun VoiceDebugScreen(
    state: DrishtiUiState,
    onPushToTalk: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val language = state.spokenLanguage

    val stateColor = when (state.voiceRecognizerState) {
        VoiceRecognizerState.READY_FOR_SPEECH,
        VoiceRecognizerState.LISTENING,
        VoiceRecognizerState.PROCESSING -> Amber
        VoiceRecognizerState.COMPLETED -> Success
        VoiceRecognizerState.PERMISSION_DENIED,
        VoiceRecognizerState.UNAVAILABLE,
        VoiceRecognizerState.LANGUAGE_PACK_MISSING,
        VoiceRecognizerState.ERROR -> Danger
        else -> Info
    }

    AppBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("voice_debug_screen")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier
                        .heightIn(min = 56.dp)
                        .testTag("voice_debug_back_button")
                        .semantics { contentDescription = PhraseBook.back.forLanguage(language) },
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(2.dp, Border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                }
                Text(
                    text = PhraseBook.voiceDebugTitle.forLanguage(language),
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SectionCard(borderColor = stateColor) {
                    Text(
                        text = if (language == AppLanguage.HINDI) "रिकॉग्नाइज़र स्थिति (Recognizer State)" else "Recognizer State",
                        style = MaterialTheme.typography.titleMedium,
                        color = stateColor
                    )
                    Text(
                        text = "${state.voiceRecognizerState.name} — ${
                            if (language == AppLanguage.HINDI) {
                                state.voiceRecognizerState.labelHi
                            } else {
                                state.voiceRecognizerState.labelEn
                            }
                        }",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.testTag("voice_debug_recognizer_state")
                    )
                    if (state.lastVoiceErrorText.isNotBlank()) {
                        Text(
                            text = "Error: ${state.lastVoiceErrorText}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Danger,
                            modifier = Modifier.testTag("voice_debug_last_error")
                        )
                    }
                }

                SectionCard(borderColor = Info) {
                    Text(
                        text = if (language == AppLanguage.HINDI) "भाषा और सेवा उपलब्धता (Language)" else "Language & Availability",
                        style = MaterialTheme.typography.titleMedium,
                        color = Info
                    )
                    Text(
                        text = "Language: ${state.language.displayName} (${state.language.tag}) · Spoken TTS: ${state.spokenLanguage.tag}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary,
                        modifier = Modifier.testTag("voice_debug_language")
                    )
                    Text(
                        text = "isRecognitionAvailable: ${state.speechRecognitionAvailable} · isOnDeviceRecognitionAvailable: ${state.onDeviceRecognitionAvailable}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.testTag("voice_debug_availability")
                    )
                    Text(
                        text = "Hands-free always-on: ${state.continuousVoiceListening} · Standby active: ${state.isPassiveVoiceStandby}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.isPassiveVoiceStandby) Success else TextSecondary,
                        modifier = Modifier.testTag("voice_debug_continuous_status")
                    )
                    Text(
                        text = "Active vision model mode: ${state.activeVisionModelLabel}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }

                SectionCard(borderColor = Border) {
                    Text(
                        text = if (language == AppLanguage.HINDI) "अंतिम पहचाना गया टेक्स्ट (Last Recognized Text)" else "Last Recognized Text",
                        style = MaterialTheme.typography.titleMedium,
                        color = Amber
                    )
                    Text(
                        text = state.lastRecognizedText.ifBlank {
                            if (language == AppLanguage.HINDI) "(अभी तक कोई आवाज़ नहीं पहचानी गई)" else "(none yet)"
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary,
                        modifier = Modifier.testTag("voice_debug_last_recognized_text")
                    )
                    if (state.lastMatchedCommand.isNotBlank()) {
                        Text(
                            text = "Matched Command: ${state.lastMatchedCommand}",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = Success,
                            modifier = Modifier.testTag("voice_debug_last_matched_command")
                        )
                    }
                }

                Button(
                    onClick = onPushToTalk,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp)
                        .testTag("voice_debug_ptt_button"),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.isListening) Danger else Amber,
                        contentColor = if (state.isListening) TextPrimary else OnAmber
                    )
                ) {
                    Icon(
                        imageVector = if (state.isListening) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = if (state.isListening) {
                            if (language == AppLanguage.HINDI) "सुनना रोकें" else "Stop listening"
                        } else {
                            if (language == AppLanguage.HINDI) "पुश-टू-टॉक परीक्षण (बोलें)" else "Push-to-Talk Test (Speak)"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
