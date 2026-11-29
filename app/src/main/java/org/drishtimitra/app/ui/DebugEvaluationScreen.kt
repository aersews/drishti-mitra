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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import org.drishtimitra.app.ui.theme.Amber
import org.drishtimitra.app.ui.theme.Border
import org.drishtimitra.app.ui.theme.Info
import org.drishtimitra.app.ui.theme.OnAmber
import org.drishtimitra.app.ui.theme.Success
import org.drishtimitra.app.ui.theme.TextPrimary
import org.drishtimitra.app.ui.theme.TextSecondary
import org.drishtimitra.app.vision.EvaluationReport
import java.util.Locale

/**
 * Debug-only evaluation screen that runs the active [org.drishtimitra.app.vision.Detector]
 * over a local folder of labelled images and displays measured per-class
 * precision/recall and average inference latency on the current device.
 *
 * No synthetic or placeholder numbers are ever displayed.
 */
@Composable
fun DebugEvaluationScreen(
    language: AppLanguage,
    folderPath: String,
    isRunning: Boolean,
    progressText: String,
    report: EvaluationReport?,
    onRunEvaluation: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    AppBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("debug_evaluation_screen")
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
                        .testTag("debug_eval_back_button")
                        .semantics { contentDescription = PhraseBook.back.forLanguage(language) },
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(2.dp, Border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                }
                Text(
                    text = PhraseBook.debugEvalTitle.forLanguage(language),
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
                SectionCard(borderColor = Info) {
                    Text(
                        text = if (language == AppLanguage.HINDI) "डेटासेट फ़ोल्डर" else "Dataset folder",
                        style = MaterialTheme.typography.titleMedium,
                        color = Info
                    )
                    Text(
                        text = folderPath,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        modifier = Modifier.testTag("debug_eval_folder_path")
                    )
                    if (isRunning && progressText.isNotBlank()) {
                        Text(
                            text = progressText,
                            style = MaterialTheme.typography.labelMedium,
                            color = Amber
                        )
                    }
                }

                Button(
                    onClick = onRunEvaluation,
                    enabled = !isRunning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 68.dp)
                        .testTag("debug_eval_run_button")
                        .semantics {
                            contentDescription = PhraseBook.debugEvalRun.forLanguage(language)
                        },
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Amber,
                        contentColor = OnAmber
                    )
                ) {
                    Text(
                        text = if (isRunning) {
                            PhraseBook.debugEvalRunning.forLanguage(language)
                        } else {
                            PhraseBook.debugEvalRun.forLanguage(language)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (report != null) {
                    if (report.evaluatedImages == 0) {
                        SectionCard(borderColor = Amber) {
                            Text(
                                text = PhraseBook.debugEvalNoImages.forLanguage(language),
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextPrimary,
                                modifier = Modifier.testTag("debug_eval_empty_message")
                            )
                        }
                    } else {
                        SectionCard(borderColor = Success) {
                            Text(
                                text = report.modelDescription,
                                style = MaterialTheme.typography.titleMedium,
                                color = Success
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Images: %d evaluated (%d skipped) · Avg latency: %.1f ms (min %d ms, max %d ms)",
                                    report.evaluatedImages,
                                    report.skippedImages,
                                    report.averageLatencyMs,
                                    report.minLatencyMs,
                                    report.maxLatencyMs
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                                modifier = Modifier.testTag("debug_eval_latency_summary")
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Micro Precision: %s · Micro Recall: %s",
                                    formatRatio(report.microPrecision),
                                    formatRatio(report.microRecall)
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }

                        SectionCard(borderColor = Border) {
                            Text(
                                text = if (language == AppLanguage.HINDI) {
                                    "प्रति वर्ग परिणाम (Precision / Recall)"
                                } else {
                                    "Per-class Precision & Recall"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = Amber
                            )
                            report.perClass.values.forEach { metric ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .testTag("debug_eval_class_${metric.kind.name.lowercase(Locale.ROOT)}")
                                ) {
                                    Text(
                                        text = "${metric.kind.labelHi} / ${metric.kind.labelEn}",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "P: %s · R: %s (TP=%d, FP=%d, FN=%d)",
                                            formatRatio(metric.precision),
                                            formatRatio(metric.recall),
                                            metric.truePositives,
                                            metric.falsePositives,
                                            metric.falseNegatives
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatRatio(value: Double?): String =
    if (value == null) "N/A" else String.format(Locale.US, "%.1f%%", value * 100.0)
