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
import androidx.compose.material.icons.filled.Face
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
import org.drishtimitra.app.domain.FaceMatchingPolicy
import org.drishtimitra.app.domain.FaceRegistrationStateMachine
import org.drishtimitra.app.domain.PhraseBook
import org.drishtimitra.app.ui.theme.Amber
import org.drishtimitra.app.ui.theme.Border
import org.drishtimitra.app.ui.theme.Danger
import org.drishtimitra.app.ui.theme.Info
import org.drishtimitra.app.ui.theme.OnAmber
import org.drishtimitra.app.ui.theme.Success
import org.drishtimitra.app.ui.theme.TextPrimary
import org.drishtimitra.app.ui.theme.TextSecondary

/**
 * Debug screen for Phase 4 Known People / Face Pipeline.
 *
 * Displays:
 * - Current explicit state machine stage:
 *   `Idle -> UnknownFaceStable -> AskRegister -> AwaitYesNo -> AwaitName -> ConfirmName -> Save`
 * - Last evaluated cosine embedding similarity score and matched person name
 * - Separate MediaPipe Face Detector (`blaze_face_short_range.tflite`) & Face Embedder status
 * - Controls to toggle Known People, toggle the test FakeFaceEmbedder for live state-machine
 *   verification, and trigger push-to-talk voice responses.
 */
@Composable
fun FaceDebugScreen(
    state: DrishtiUiState,
    onToggleKnownPeople: (Boolean) -> Unit,
    onToggleTestFakeEmbedder: () -> Unit,
    onPushToTalk: () -> Unit,
    onOpenFaceModelSetup: () -> Unit = {},
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val language = state.spokenLanguage

    val stateColor = when (state.faceRegistrationStage) {
        FaceRegistrationStateMachine.Stage.IDLE -> Info
        FaceRegistrationStateMachine.Stage.SAVE -> Success
        else -> Amber
    }

    AppBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("face_debug_screen")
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
                        .testTag("face_debug_back_button")
                        .semantics { contentDescription = PhraseBook.back.forLanguage(language) },
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(2.dp, Border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                }
                Text(
                    text = PhraseBook.faceDebugTitle.forLanguage(language),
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
                        text = if (language == AppLanguage.HINDI) {
                            "चेहरा स्टेट मशीन स्थिति (Face State Machine State)"
                        } else {
                            "Face State Machine State"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = stateColor
                    )
                    Text(
                        text = state.faceStateLabel,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.testTag("face_debug_state")
                    )
                    Text(
                        text = "Transitions: ${state.faceTransitionHistoryText}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.testTag("face_debug_transition_history")
                    )
                    Text(
                        text = "Timeout policy: 10s silence · 'No' suppresses person for session",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }

                SectionCard(borderColor = Amber) {
                    Text(
                        text = if (language == AppLanguage.HINDI) {
                            "अंतिम एम्बेडिंग समानता (Last Embedding Similarity)"
                        } else {
                            "Last Embedding Similarity"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = Amber
                    )
                    Text(
                        text = state.lastFaceSimilarityText,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.testTag("face_debug_similarity")
                    )
                    Text(
                        text = "Threshold >= ${FaceMatchingPolicy.MIN_COSINE_SIMILARITY} · Margin >= ${FaceMatchingPolicy.MIN_SECOND_BEST_MARGIN} · Consecutive frames: ${FaceMatchingPolicy.REQUIRED_CONSECUTIVE_FRAMES}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Text(
                        text = "Registered people count: ${state.registeredPeople.size} · Detected faces in last frame: ${state.lastDetectedFacesCount}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.testTag("face_debug_detected_count")
                    )
                }

                SectionCard(borderColor = if (state.faceEmbedderAvailable) Success else Danger) {
                    Text(
                        text = if (language == AppLanguage.HINDI) {
                            "चेहरा डिटेक्टर और एम्बेडिंग मॉडल (Detector & Embedder)"
                        } else {
                            "Face Detector & Embedding Model"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = if (state.faceEmbedderAvailable) Success else Danger
                    )
                    Text(
                        text = "Detector: MediaPipe BlazeFace Short-Range (blaze_face_short_range.tflite, Apache-2.0)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Embedder Available: ${state.faceEmbedderAvailable} — ${state.faceEmbedderDescription}",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (state.faceEmbedderAvailable) Success else Danger,
                        modifier = Modifier.testTag("face_debug_embedder_status")
                    )
                    if (state.faceModelSideloadPath.isNotBlank()) {
                        Text(
                            text = "Face model path: ${state.faceModelSideloadPath}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onToggleKnownPeople(!state.knownPeopleEnabled) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                                .testTag("face_debug_toggle_known_people"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(2.dp, if (state.knownPeopleEnabled) Success else Border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                        ) {
                            Icon(Icons.Default.Face, contentDescription = null)
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = if (state.knownPeopleEnabled) "Known People: ON" else "Known People: OFF",
                                fontWeight = FontWeight.Bold
                            )
                        }

                        OutlinedButton(
                            onClick = onToggleTestFakeEmbedder,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                                .testTag("face_debug_toggle_fake_embedder"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(2.dp, if (state.usingTestFakeEmbedder) Amber else Border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                        ) {
                            Text(
                                text = if (state.usingTestFakeEmbedder) "Test Embedder: ON" else "Use Test Embedder",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onOpenFaceModelSetup,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .testTag("face_debug_open_model_setup"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(2.dp, Amber),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Amber)
                    ) {
                        Text(
                            text = if (language == AppLanguage.HINDI) {
                                "सेटिंग्स में FaceNet-512 / MobileFaceNet जोड़ें"
                            } else {
                                "Download / Select FaceNet-512 Model in Settings"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Button(
                    onClick = onPushToTalk,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp)
                        .testTag("face_debug_ptt_button"),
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
                            if (language == AppLanguage.HINDI) "पुश-टू-टॉक (हाँ / नहीं / नाम बोलें)" else "Push-to-Talk (Say Yes / No / Name)"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
