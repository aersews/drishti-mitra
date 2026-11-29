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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.PhraseBook
import org.drishtimitra.app.domain.SpeechSpeed
import org.drishtimitra.app.ui.theme.Amber
import org.drishtimitra.app.ui.theme.Border
import org.drishtimitra.app.ui.theme.Danger
import org.drishtimitra.app.ui.theme.Info
import org.drishtimitra.app.ui.theme.OnAmber
import org.drishtimitra.app.ui.theme.Success
import org.drishtimitra.app.ui.theme.SurfaceRaised
import org.drishtimitra.app.ui.theme.TextPrimary
import org.drishtimitra.app.ui.theme.TextSecondary
import org.drishtimitra.app.vision.AndroidMemoryGuard
import org.drishtimitra.app.vision.DetectorModelChoice
import org.drishtimitra.app.vision.FaceModelChoice
import org.drishtimitra.app.vision.SceneVlmChoice

@Composable
fun SettingsScreen(
    state: DrishtiUiState,
    onBack: () -> Unit,
    onSetLanguage: (AppLanguage) -> Unit,
    onSetSpeed: (SpeechSpeed) -> Unit,
    onAutoAlerts: (Boolean) -> Unit,
    onVibration: (Boolean) -> Unit,
    onContinuousVoiceListening: (Boolean) -> Unit = {},
    onSetDetectorModel: (DetectorModelChoice) -> Unit = {},
    onReplayTutorial: () -> Unit,
    onOpenPhoneSettings: () -> Unit,
    onOpenSpeechSettings: () -> Unit,
    onGrantSceneModelConsent: () -> Unit = {},
    onSetSceneVlmChoice: (SceneVlmChoice) -> Unit = {},
    onSetAutoReleaseSceneModel: (Boolean) -> Unit = {},
    onDeleteSceneModel: () -> Unit = {},
    onOpenSceneModelBrowserDownload: () -> Unit = {},
    onSelectSceneModelFile: () -> Unit = {},
    onSetKnownPeopleEnabled: (Boolean) -> Unit = {},
    onSetKnownPeopleThumbnails: (Boolean) -> Unit = {},
    onGrantFaceModelConsent: () -> Unit = {},
    onSetFaceModelChoice: (FaceModelChoice) -> Unit = {},
    onDeleteFaceModel: () -> Unit = {},
    onOpenFaceModelBrowserDownload: () -> Unit = {},
    onSelectFaceModelFile: () -> Unit = {},
    onOpenCaregiverMode: () -> Unit = {},
    onOpenVoiceDebug: () -> Unit = {},
    onOpenFaceDebug: () -> Unit = {},
    onOpenSceneDebug: () -> Unit = {},
    onOpenDebugEvaluation: () -> Unit = {},
    onOpenSelfTest: () -> Unit = {},
    onOpenBenchmark: () -> Unit = {},
    onPickDemoVideo: () -> Unit = {},
    onStopDemoVideo: () -> Unit = {}
) {
    BackHandler(onBack = onBack)
    val language = state.language

    AppBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("settings_screen")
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
                        .testTag("settings_back_button")
                        .semantics { contentDescription = PhraseBook.back.forLanguage(language) },
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(2.dp, Border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                }
                Text(
                    text = PhraseBook.settings.forLanguage(language),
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
                SectionCard {
                    Text(
                        text = PhraseBook.languageLabel.forLanguage(language),
                        style = MaterialTheme.typography.titleMedium,
                        color = Amber
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LanguageChip(
                            label = "हिन्दी",
                            selected = language == AppLanguage.HINDI,
                            testTag = "settings_language_hindi",
                            onClick = { onSetLanguage(AppLanguage.HINDI) }
                        )
                        LanguageChip(
                            label = "English",
                            selected = language == AppLanguage.ENGLISH,
                            testTag = "settings_language_english",
                            onClick = { onSetLanguage(AppLanguage.ENGLISH) }
                        )
                    }
                    if (!state.hindiAvailable) {
                        Text(
                            text = PhraseBook.hindiVoiceMissing.forLanguage(AppLanguage.ENGLISH),
                            style = MaterialTheme.typography.labelMedium,
                            color = Danger
                        )
                    }
                }

                SectionCard {
                    Text(
                        text = PhraseBook.speedLabel.forLanguage(language),
                        style = MaterialTheme.typography.titleMedium,
                        color = Amber
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SpeechSpeed.entries.forEach { speed ->
                            FilterChip(
                                selected = state.speed == speed,
                                onClick = { onSetSpeed(speed) },
                                label = { Text(speed.label(language)) },
                                modifier = Modifier
                                    .widthIn(min = 56.dp)
                                    .heightIn(min = 52.dp)
                                    .testTag("settings_speed_${speed.name.lowercase()}"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Amber,
                                    selectedLabelColor = OnAmber,
                                    containerColor = SurfaceRaised,
                                    labelColor = TextPrimary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = state.speed == speed,
                                    borderColor = Border,
                                    selectedBorderColor = Amber
                                )
                            )
                        }
                    }
                }

                SectionCard {
                    ToggleRow(
                        title = PhraseBook.autoAlertsLabel.forLanguage(language),
                        checked = state.autoAlerts,
                        onCheckedChange = onAutoAlerts,
                        testTag = "settings_auto_alerts"
                    )
                    ToggleRow(
                        title = PhraseBook.vibrationLabel.forLanguage(language),
                        checked = state.vibration,
                        onCheckedChange = onVibration,
                        testTag = "settings_vibration"
                    )
                    ToggleRow(
                        title = PhraseBook.continuousListeningLabel.forLanguage(language),
                        checked = state.continuousVoiceListening,
                        onCheckedChange = onContinuousVoiceListening,
                        testTag = "settings_continuous_listening"
                    )
                }

                SectionCard(
                    borderColor = if (state.detectorModelChoice == DetectorModelChoice.YOLO26N) Amber else Border
                ) {
                    Text(
                        text = PhraseBook.detectorModelLabel.forLanguage(language),
                        style = MaterialTheme.typography.titleMedium,
                        color = Amber
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LanguageChip(
                            label = "EfficientDet-Lite2",
                            selected = state.detectorModelChoice == DetectorModelChoice.EFFICIENTDET_LITE2,
                            testTag = "settings_detector_efficientdet_lite2",
                            onClick = { onSetDetectorModel(DetectorModelChoice.EFFICIENTDET_LITE2) }
                        )
                        LanguageChip(
                            label = "YOLO26n",
                            selected = state.detectorModelChoice == DetectorModelChoice.YOLO26N,
                            testTag = "settings_detector_yolo26n",
                            onClick = { onSetDetectorModel(DetectorModelChoice.YOLO26N) }
                        )
                    }
                    Text(
                        text = state.detectorModelChoice.modelDescription,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        modifier = Modifier.testTag("settings_active_detector_description")
                    )
                    Text(
                        text = PhraseBook.yolo26AgplLicenseWarning.forLanguage(language),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.detectorModelChoice == DetectorModelChoice.YOLO26N) Danger else TextSecondary,
                        modifier = Modifier.testTag("settings_yolo26_license_warning")
                    )
                }

                // Phase 4: Known People (voice-first, privacy-first face recognition) settings & Caregiver Mode
                SectionCard(borderColor = if (state.knownPeopleEnabled) Success else Border) {
                    Text(
                        text = PhraseBook.knownPeopleSectionTitle.forLanguage(language),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (state.knownPeopleEnabled) Success else Amber
                    )
                    Text(
                        text = PhraseBook.knownPeopleConsentNotice.forLanguage(language),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Button(
                        onClick = { onSetKnownPeopleEnabled(!state.knownPeopleEnabled) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .testTag("settings_known_people_toggle_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.knownPeopleEnabled) SurfaceRaised else Amber,
                            contentColor = if (state.knownPeopleEnabled) TextPrimary else OnAmber
                        )
                    ) {
                        Text(
                            text = if (state.knownPeopleEnabled) {
                                PhraseBook.knownPeopleDisableButton.forLanguage(language)
                            } else {
                                PhraseBook.knownPeopleEnableButton.forLanguage(language)
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                    ToggleRow(
                        title = PhraseBook.knownPeopleThumbnailsToggleLabel.forLanguage(language),
                        checked = state.knownPeopleSaveThumbnails,
                        onCheckedChange = onSetKnownPeopleThumbnails,
                        testTag = "settings_known_people_thumbnails"
                    )
                    if (!state.faceEmbedderAvailable) {
                        Text(
                            text = PhraseBook.knownPeopleEmbedderPendingNotice.forLanguage(language),
                            style = MaterialTheme.typography.labelSmall,
                            color = Amber,
                            modifier = Modifier.testTag("settings_face_embedder_pending_notice")
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenCaregiverMode,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .testTag("settings_open_caregiver_mode_button"),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(2.dp, Border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                    ) {
                        Text(PhraseBook.caregiverModeButton.forLanguage(language))
                    }
                }

                SectionCard(borderColor = if (state.faceEmbedderAvailable) Success else Amber) {
                    Text(
                        text = PhraseBook.faceModelSectionTitle.forLanguage(language),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (state.faceEmbedderAvailable) Success else Amber
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LanguageChip(
                            label = if (language == AppLanguage.HINDI) {
                                FaceModelChoice.FACENET_512.displayNameHi
                            } else {
                                FaceModelChoice.FACENET_512.displayNameEn
                            },
                            selected = state.faceModelChoice == FaceModelChoice.FACENET_512,
                            testTag = "settings_face_model_facenet_512",
                            onClick = { onSetFaceModelChoice(FaceModelChoice.FACENET_512) }
                        )
                        LanguageChip(
                            label = if (language == AppLanguage.HINDI) {
                                FaceModelChoice.MOBILEFACENET.displayNameHi
                            } else {
                                FaceModelChoice.MOBILEFACENET.displayNameEn
                            },
                            selected = state.faceModelChoice == FaceModelChoice.MOBILEFACENET,
                            testTag = "settings_face_model_mobilefacenet",
                            onClick = { onSetFaceModelChoice(FaceModelChoice.MOBILEFACENET) }
                        )
                    }
                    Text(
                        text = if (language == AppLanguage.HINDI) {
                            state.faceModelChoice.shortDescriptionHi
                        } else {
                            state.faceModelChoice.shortDescriptionEn
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        modifier = Modifier.testTag("settings_face_model_description")
                    )
                    Text(
                        text = state.faceModelStatusText.ifBlank {
                            if (state.faceEmbedderAvailable) {
                                PhraseBook.faceModelInstalledReady.forLanguage(language)
                            } else {
                                PhraseBook.faceModelNotInstalledLabel.forLanguage(language)
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.faceEmbedderAvailable) Success else TextPrimary,
                        modifier = Modifier.testTag("settings_face_model_status")
                    )
                    Text(
                        text = PhraseBook.faceModelConsentNotice.forLanguage(language),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    if (!state.faceModelConsentGranted && !state.faceModelInstalled) {
                        Button(
                            onClick = onGrantFaceModelConsent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .testTag("settings_face_model_consent_button"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Amber,
                                contentColor = OnAmber
                            )
                        ) {
                            Text(
                                text = PhraseBook.faceModelConsentButton.forLanguage(language),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        OutlinedButton(
                            onClick = onOpenFaceModelBrowserDownload,
                            enabled = !state.faceModelImporting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .testTag("settings_face_model_download_browser_button"),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(2.dp, Border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                        ) {
                            Text(PhraseBook.faceModelDownloadBrowserButton.forLanguage(language))
                        }
                        Button(
                            onClick = onSelectFaceModelFile,
                            enabled = !state.faceModelImporting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .testTag("settings_face_model_import_file_button"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Amber,
                                contentColor = OnAmber
                            )
                        ) {
                            Text(
                                text = PhraseBook.faceModelImportFileButton.forLanguage(language),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (state.faceModelInstalled && !state.faceModelImporting) {
                            OutlinedButton(
                                onClick = onDeleteFaceModel,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .testTag("settings_face_model_delete_button"),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(2.dp, Danger),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Danger)
                            ) {
                                Text(PhraseBook.faceModelDeleteButton.forLanguage(language))
                            }
                        }
                    }
                    if (state.faceModelSideloadPath.isNotBlank()) {
                        Text(
                            text = "ADB / Sideload: ${state.faceModelSideloadPath}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }

                SectionCard(borderColor = if (state.sceneModelInstalled) Success else Amber) {
                    Text(
                        text = PhraseBook.sceneModelSectionTitle.forLanguage(language),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (state.sceneModelInstalled) Success else Amber
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LanguageChip(
                            label = "SmolVLM2 (~363 MB)",
                            selected = state.sceneVlmChoice == SceneVlmChoice.SMOLVLM2_500M,
                            testTag = "settings_scene_vlm_smolvlm2_500m",
                            onClick = { onSetSceneVlmChoice(SceneVlmChoice.SMOLVLM2_500M) }
                        )
                        LanguageChip(
                            label = "Gemma 4 (~2.58 GB)",
                            selected = state.sceneVlmChoice == SceneVlmChoice.GEMMA4_E2B,
                            testTag = "settings_scene_vlm_gemma4_e2b",
                            onClick = { onSetSceneVlmChoice(SceneVlmChoice.GEMMA4_E2B) }
                        )
                    }
                    Text(
                        text = if (language == AppLanguage.HINDI) {
                            state.sceneVlmChoice.shortDescriptionHi
                        } else {
                            state.sceneVlmChoice.shortDescriptionEn
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        modifier = Modifier.testTag("settings_scene_vlm_description")
                    )
                    if (
                        state.sceneVlmChoice == SceneVlmChoice.GEMMA4_E2B &&
                        state.deviceTotalRamMb in 1L until AndroidMemoryGuard.HIGH_RAM_KEEP_RESIDENT_MB
                    ) {
                        val approxGb = ((state.deviceTotalRamMb + 512L) / 1024L).coerceAtLeast(1L)
                        Text(
                            text = PhraseBook.sceneVlmLowRamWarning(approxGb).forLanguage(language),
                            style = MaterialTheme.typography.bodySmall,
                            color = Danger,
                            modifier = Modifier.testTag("settings_scene_vlm_low_ram_warning")
                        )
                    }
                    ToggleRow(
                        title = PhraseBook.sceneVlmAutoReleaseLabel.forLanguage(language),
                        checked = state.autoReleaseSceneModelAfterUse,
                        onCheckedChange = onSetAutoReleaseSceneModel,
                        testTag = "settings_scene_auto_release"
                    )
                    Text(
                        text = state.sceneModelStatusText.ifBlank {
                            if (state.sceneModelInstalled) {
                                PhraseBook.sceneModelInstalledReady.forLanguage(language)
                            } else {
                                PhraseBook.sceneModelNotInstalledLabel.forLanguage(language)
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.sceneModelInstalled) Success else TextPrimary,
                        modifier = Modifier.testTag("settings_scene_model_status")
                    )
                    Text(
                        text = PhraseBook.sceneModelConsentNotice.forLanguage(language),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    if (!state.sceneModelConsentGranted && !state.sceneModelInstalled) {
                        Button(
                            onClick = onGrantSceneModelConsent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .testTag("settings_scene_model_consent_button"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Amber,
                                contentColor = OnAmber
                            )
                        ) {
                            Text(
                                text = PhraseBook.sceneModelConsentButton.forLanguage(language),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        OutlinedButton(
                            onClick = onOpenSceneModelBrowserDownload,
                            enabled = !state.sceneModelImporting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .testTag("settings_scene_model_download_browser_button"),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(2.dp, Border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                        ) {
                            Text(PhraseBook.sceneModelDownloadBrowserButton.forLanguage(language))
                        }
                        Button(
                            onClick = onSelectSceneModelFile,
                            enabled = !state.sceneModelImporting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .testTag("settings_scene_model_import_file_button"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Amber,
                                contentColor = OnAmber
                            )
                        ) {
                            Text(
                                text = PhraseBook.sceneModelImportFileButton.forLanguage(language),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (state.sceneModelInstalled && !state.sceneModelImporting) {
                            OutlinedButton(
                                onClick = onDeleteSceneModel,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .testTag("settings_scene_model_delete_button"),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(2.dp, Danger),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Danger)
                            ) {
                                Text(PhraseBook.sceneModelDeleteButton.forLanguage(language))
                            }
                        }
                    }
                    if (state.sceneModelSideloadPath.isNotBlank()) {
                        Text(
                            text = "ADB / Sideload: ${state.sceneModelSideloadPath}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }

                SectionCard(borderColor = Danger) {
                    Text(
                        text = PhraseBook.safetyLimits.forLanguage(language),
                        style = MaterialTheme.typography.titleMedium,
                        color = Danger
                    )
                    Text(
                        text = PhraseBook.safety.forLanguage(language),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                }

                SectionCard(borderColor = Border) {
                    Text(
                        text = PhraseBook.about.forLanguage(language),
                        style = MaterialTheme.typography.titleMedium,
                        color = Info
                    )
                    Text(
                        text = "${state.detectorModelChoice.displayLabelEn} · ${state.sceneVlmChoice.filename} · ML Kit OCR · BlazeFace",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Version 2.0.0 · On-device vision",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    Text(
                        text = when {
                            state.modelReady -> if (language == AppLanguage.HINDI) {
                                "मॉडल तैयार है"
                            } else {
                                "Model ready"
                            }
                            state.modelError != null -> if (language == AppLanguage.HINDI) {
                                "मॉडल उपलब्ध नहीं"
                            } else {
                                "Model unavailable"
                            }
                            else -> if (language == AppLanguage.HINDI) {
                                "मॉडल लोड हो रहा है"
                            } else {
                                "Model loading"
                            }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = when {
                            state.modelReady -> Success
                            state.modelError != null -> Danger
                            else -> Amber
                        }
                    )
                    if (state.lastLatencyMs > 0L) {
                        Text(
                            text = "Last frame: ${state.lastLatencyMs} ms",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                    Text(
                        text = if (state.ttsAvailable) {
                            if (state.hindiAvailable) {
                                if (language == AppLanguage.HINDI) "आवाज़: हिन्दी उपलब्ध" else "Speech: Hindi available"
                            } else {
                                if (language == AppLanguage.HINDI) "आवाज़: अंग्रेज़ी" else "Speech: English only"
                            }
                        } else {
                            if (language == AppLanguage.HINDI) "आवाज़ उपलब्ध नहीं" else "Speech unavailable"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }

                Button(
                    onClick = onReplayTutorial,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .testTag("settings_replay_tutorial")
                        .semantics { contentDescription = PhraseBook.replayTutorial.forLanguage(language) },
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Amber,
                        contentColor = OnAmber
                    )
                ) {
                    Text(
                        text = PhraseBook.replayTutorial.forLanguage(language),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = onOpenSpeechSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .testTag("settings_open_speech_settings"),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(2.dp, Border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                ) {
                    Text(PhraseBook.speechSettings.forLanguage(language))
                }

                SectionCard(
                    borderColor = if (state.videoReplayProgress.isPlaying) Success else Border
                ) {
                    Text(
                        text = PhraseBook.demoReplaySectionTitle.forLanguage(language),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (state.videoReplayProgress.isPlaying) Success else Amber
                    )
                    if (state.videoReplayProgress.sourceLabel.isNotBlank() || state.videoReplayProgress.isPlaying) {
                        val p = state.videoReplayProgress
                        Text(
                            text = "${p.sourceLabel} · Frame ${p.currentFrameIndex}/${p.totalFrames} (${p.elapsedMs / 1000L}s/${p.durationMs / 1000L}s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (p.isPlaying) Success else TextSecondary,
                            modifier = Modifier.testTag("settings_demo_replay_status")
                        )
                    }
                    if (state.videoReplayProgress.errorText.isNotBlank()) {
                        Text(
                            text = state.videoReplayProgress.errorText,
                            style = MaterialTheme.typography.labelMedium,
                            color = Danger
                        )
                    }
                    OutlinedButton(
                        onClick = onPickDemoVideo,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .testTag("settings_demo_pick_video"),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(2.dp, Amber),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Amber)
                    ) {
                        Text(PhraseBook.demoPickVideoButton.forLanguage(language))
                    }
                    if (state.videoReplayProgress.isPlaying) {
                        Button(
                            onClick = onStopDemoVideo,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .testTag("settings_demo_stop_video"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Danger, contentColor = TextPrimary)
                        ) {
                            Text(
                                text = PhraseBook.demoStopVideoButton.forLanguage(language),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Button(
                    onClick = onOpenSelfTest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .testTag("settings_open_self_test"),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Success, contentColor = OnAmber)
                ) {
                    Text(
                        text = PhraseBook.selfTestButton.forLanguage(language),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = onOpenBenchmark,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .testTag("settings_open_benchmark"),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(2.dp, Amber),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Amber)
                ) {
                    Text(PhraseBook.benchmarkButton.forLanguage(language))
                }

                OutlinedButton(
                    onClick = onOpenVoiceDebug,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .testTag("settings_open_voice_debug"),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(2.dp, Info),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Info)
                ) {
                    Text(PhraseBook.voiceDebugButton.forLanguage(language))
                }

                OutlinedButton(
                    onClick = onOpenFaceDebug,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .testTag("settings_open_face_debug"),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(2.dp, Info),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Info)
                ) {
                    Text(PhraseBook.faceDebugButton.forLanguage(language))
                }

                OutlinedButton(
                    onClick = onOpenSceneDebug,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .testTag("settings_open_scene_debug"),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(2.dp, Info),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Info)
                ) {
                    Text(PhraseBook.sceneDebugButton.forLanguage(language))
                }

                if (org.drishtimitra.app.BuildConfig.DEBUG) {
                    OutlinedButton(
                        onClick = onOpenDebugEvaluation,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 60.dp)
                            .testTag("settings_open_debug_eval"),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(2.dp, Info),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Info)
                    ) {
                        Text(PhraseBook.debugEvalTitle.forLanguage(language))
                    }
                }

                OutlinedButton(
                    onClick = onOpenPhoneSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .testTag("settings_open_phone_settings"),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(2.dp, Border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                ) {
                    Text(PhraseBook.openSettings.forLanguage(language))
                }
            }
        }
    }
}

@Composable
private fun LanguageChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = if (selected) {
            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
        } else {
            null
        },
        modifier = Modifier
            .widthIn(min = 64.dp)
            .heightIn(min = 54.dp)
            .testTag(testTag),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = Amber,
            selectedLabelColor = OnAmber,
            selectedLeadingIconColor = OnAmber,
            containerColor = SurfaceRaised,
            labelColor = TextPrimary
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = Border,
            selectedBorderColor = Amber
        )
    )
}

@Composable
private fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .padding(vertical = 4.dp)
            .testTag(testTag)
            .semantics(mergeDescendants = true) { contentDescription = title },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = OnAmber,
                checkedTrackColor = Amber,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = SurfaceRaised
            )
        )
    }
}
