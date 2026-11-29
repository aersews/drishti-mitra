package org.drishtimitra.app.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.drishtimitra.app.domain.PhraseBook
import org.drishtimitra.app.ui.theme.Amber
import org.drishtimitra.app.ui.theme.Danger
import org.drishtimitra.app.ui.theme.Info
import org.drishtimitra.app.ui.theme.OnAmber
import org.drishtimitra.app.ui.theme.SurfaceRaised
import org.drishtimitra.app.ui.theme.TextPrimary
import org.drishtimitra.app.ui.theme.TextSecondary
import org.drishtimitra.app.vision.LITERT_LM_ANDROID_VERSION

@Composable
fun SceneDebugScreen(
    uiState: DrishtiUiState,
    onRunSceneExplanation: () -> Unit,
    onCancelSceneExplanation: () -> Unit,
    onToggleSpokenDiagnostics: () -> Unit,
    onToggleSimulatedRunner: () -> Unit,
    onOpenModelSetup: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    val language = uiState.language

    AppBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(20.dp)
                .verticalScroll(rememberScrollState())
                .testTag("scene_debug_screen"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = PhraseBook.sceneDebugTitle.forLanguage(language),
                style = MaterialTheme.typography.headlineLarge,
                color = Amber,
                modifier = Modifier
                    .semantics { heading() }
                    .testTag("scene_debug_title")
            )

            // 1. Model file & LiteRT-LM status card
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceRaised),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scene_debug_model_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Model File & LiteRT-LM Status",
                        style = MaterialTheme.typography.titleMedium,
                        color = Amber,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Library: $LITERT_LM_ANDROID_VERSION",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.testTag("scene_debug_litert_version")
                    )
                    Text(
                        text = if (uiState.sceneModelInstalled) {
                            "Model File Present: YES (${uiState.sceneModelSideloadPath})"
                        } else if (uiState.usingSimulatedSceneRunner) {
                            "Model File Present: SIMULATED TEST RUNNER ACTIVE"
                        } else {
                            "Model File Present: NO (Searched: ${uiState.sceneModelSideloadPath})"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (uiState.sceneModelInstalled || uiState.usingSimulatedSceneRunner) {
                            TextPrimary
                        } else {
                            Danger
                        },
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.testTag("scene_debug_model_status")
                    )
                }
            }

            // 2. Stage & Timing Diagnostics Card
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceRaised),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scene_debug_stage_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Stage & Timing Diagnostics (DrishtiScene)",
                        style = MaterialTheme.typography.titleMedium,
                        color = Amber,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Current Stage: ${uiState.sceneStageLabel}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.testTag("scene_debug_current_stage")
                    )
                    Text(
                        text = "Frame Captured: ${uiState.sceneFrameInfoText}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.testTag("scene_debug_frame_info")
                    )
                    Text(
                        text = "Model Loaded Time: ${uiState.sceneModelLoadTimeMs} ms | " +
                            "First Token (TTFT): ${uiState.sceneFirstTokenTimeMs} ms | " +
                            "Total: ${uiState.sceneTotalDurationMs} ms",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Amber,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.testTag("scene_debug_timings")
                    )
                    Text(
                        text = "Stage History:\n${uiState.sceneStageHistoryText}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.testTag("scene_debug_stage_history")
                    )
                }
            }

            // 3. Free Memory & Thermal State Card
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceRaised),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scene_debug_memory_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Memory & Thermal Diagnostics",
                        style = MaterialTheme.typography.titleMedium,
                        color = Amber,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = uiState.sceneMemoryThermalText.ifBlank { "No snapshot collected yet" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.testTag("scene_debug_memory_thermal")
                    )
                }
            }

            // 4. Last Scene Output / Error Card
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceRaised),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scene_debug_output_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Last Scene Output / Error",
                        style = MaterialTheme.typography.titleMedium,
                        color = Amber,
                        fontWeight = FontWeight.Bold
                    )
                    if (uiState.sceneLastErrorText.isNotBlank()) {
                        Text(
                            text = "Error: ${uiState.sceneLastErrorText}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Danger,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.testTag("scene_debug_error_text")
                        )
                    }
                    Text(
                        text = uiState.lastMessage.ifBlank { "None" },
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary,
                        modifier = Modifier.testTag("scene_debug_last_output")
                    )
                }
            }

            // 5. Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onRunSceneExplanation,
                    enabled = !uiState.isExplainingScene,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Amber,
                        contentColor = OnAmber
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 64.dp)
                        .testTag("scene_debug_run_button")
                ) {
                    Text(
                        text = if (uiState.isExplainingScene) "Running..." else "Run Scene Test",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Button(
                    onClick = onCancelSceneExplanation,
                    enabled = uiState.isExplainingScene,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Danger,
                        contentColor = TextPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 64.dp)
                        .testTag("scene_debug_cancel_button")
                ) {
                    Text(
                        text = "Cancel",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            OutlinedButton(
                onClick = onToggleSpokenDiagnostics,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .testTag("scene_debug_toggle_spoken_stages")
            ) {
                Text(
                    text = if (uiState.sceneSpokenDiagnosticsEnabled) {
                        "Spoken Stage Messages: ON"
                    } else {
                        "Spoken Stage Messages: OFF"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = Amber
                )
            }

            OutlinedButton(
                onClick = onToggleSimulatedRunner,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .testTag("scene_debug_toggle_simulated_runner")
            ) {
                Text(
                    text = if (uiState.usingSimulatedSceneRunner) {
                        "Runner: Simulated Diagnostic VLM (Tap for Real LiteRT-LM)"
                    } else {
                        "Runner: Real LiteRT-LM (Tap for Simulated Diagnostic VLM)"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Info
                )
            }

            OutlinedButton(
                onClick = onOpenModelSetup,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .testTag("scene_debug_open_model_setup")
            ) {
                Text(
                    text = PhraseBook.sceneModelSectionTitle.forLanguage(language),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = onClose,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Info,
                    contentColor = OnAmber
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .testTag("scene_debug_back_button")
            ) {
                Text(
                    text = PhraseBook.back.forLanguage(language),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}
