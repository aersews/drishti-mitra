package org.drishtimitra.app.ui

import android.app.Activity
import android.view.WindowManager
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import org.drishtimitra.app.vision.FaceEvaluationReport
import java.util.Locale

/**
 * Debug-only evaluation screen that runs:
 * 1) the active [org.drishtimitra.app.vision.Detector] over a local folder of labelled
 *    object-detection images (per-class precision/recall and average inference latency), and
 * 2) the [org.drishtimitra.app.vision.FaceEvaluator] over a local folder of consented test
 *    photos (`enrolled/<person>` and `probes/<person_or_unknown>`) to measure False Accept
 *    Rate (FAR) and False Reject Rate (FRR).
 *
 * Protected with [WindowManager.LayoutParams.FLAG_SECURE] because face evaluation involves
 * test face datasets. No synthetic or placeholder numbers are ever displayed.
 */
@Composable
fun DebugEvaluationScreen(
    language: AppLanguage,
    folderPath: String,
    isRunning: Boolean,
    progressText: String,
    report: EvaluationReport?,
    secondaryReport: EvaluationReport? = null,
    reports: List<EvaluationReport> = emptyList(),
    faceEvalFolderPath: String = "",
    faceEvalReport: FaceEvaluationReport? = null,
    exportPathText: String = "",
    onRunEvaluation: () -> Unit,
    onRunFaceEvaluation: () -> Unit = {},
    onExportReports: () -> Unit = {},
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    val allReports: List<EvaluationReport> = when {
        reports.isNotEmpty() -> reports
        report != null && secondaryReport != null -> listOf(report, secondaryReport)
        report != null -> listOf(report)
        else -> emptyList()
    }

    DisposableEffect(context) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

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
                    Text(
                        text = "annotations.csv: filename,label,left,top,right,bottom[,distance_band (VERY_CLOSE|CLOSE|NEARBY|FAR)]",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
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

                if (allReports.isNotEmpty()) {
                    if (allReports.all { it.evaluatedImages == 0 }) {
                        SectionCard(borderColor = Amber) {
                            Text(
                                text = PhraseBook.debugEvalNoImages.forLanguage(language),
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextPrimary,
                                modifier = Modifier.testTag("debug_eval_empty_message")
                            )
                        }
                    } else {
                        if (allReports.size >= 2) {
                            SectionCard(borderColor = Info) {
                                Text(
                                    text = if (language == AppLanguage.HINDI) {
                                        "दोनों डिटेक्टर मॉडल की गति तुलना (EfficientDet-Lite2 बनाम YOLO26n)"
                                    } else {
                                        "Dual-Detector On-Device Latency Comparison"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Info
                                )
                                allReports.forEach { modelReport ->
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "• %s: %.1f ms avg (min %d ms, max %d ms, %d frames)",
                                            modelReport.modelDescription,
                                            modelReport.averageLatencyMs,
                                            modelReport.minLatencyMs,
                                            modelReport.maxLatencyMs,
                                            modelReport.evaluatedImages
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary,
                                        modifier = Modifier.testTag("debug_eval_comparison_${modelReport.modelId}")
                                    )
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = onExportReports,
                            enabled = !isRunning,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .testTag("debug_eval_export_button"),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(2.dp, Info),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Info)
                        ) {
                            Text(PhraseBook.qaExportJsonButton.forLanguage(language))
                        }

                        if (exportPathText.isNotBlank()) {
                            Text(
                                text = exportPathText,
                                style = MaterialTheme.typography.labelSmall,
                                color = Success,
                                modifier = Modifier.testTag("debug_eval_export_path")
                            )
                        }

                        allReports.forEachIndexed { index, modelReport ->
                            val latencyTag = if (index == 0) {
                                "debug_eval_latency_summary"
                            } else {
                                "debug_eval_latency_summary_${modelReport.modelId}"
                            }
                            SectionCard(borderColor = Success) {
                                Text(
                                    text = modelReport.modelDescription,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Success
                                )
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "Images: %d evaluated (%d skipped) · Avg latency: %.1f ms (min %d ms, max %d ms)",
                                        modelReport.evaluatedImages,
                                        modelReport.skippedImages,
                                        modelReport.averageLatencyMs,
                                        modelReport.minLatencyMs,
                                        modelReport.maxLatencyMs
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary,
                                    modifier = Modifier.testTag(latencyTag)
                                )
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "Micro Precision: %s · Micro Recall: %s",
                                        formatRatio(modelReport.microPrecision),
                                        formatRatio(modelReport.microRecall)
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "Distance-band accuracy: Exact %s · ±1 band %s (%d labelled)",
                                        formatRatio(modelReport.distanceBandExactAccuracy),
                                        formatRatio(modelReport.distanceBandWithinOneAccuracy),
                                        modelReport.distanceBandEvaluated
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Amber,
                                    modifier = Modifier.testTag("debug_eval_distance_${modelReport.modelId}")
                                )
                            }

                            if (modelReport.perClass.isNotEmpty()) {
                                SectionCard(borderColor = Border) {
                                    Text(
                                        text = if (language == AppLanguage.HINDI) {
                                            "प्रति वर्ग परिणाम (${modelReport.modelId})"
                                        } else {
                                            "Per-class Precision & Recall (${modelReport.modelId})"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Amber
                                    )
                                    modelReport.perClass.values.forEach { metric ->
                                        val classTag = if (index == 0) {
                                            "debug_eval_class_${metric.kind.name.lowercase(Locale.ROOT)}"
                                        } else {
                                            "debug_eval_class_${modelReport.modelId}_${metric.kind.name.lowercase(Locale.ROOT)}"
                                        }
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 4.dp)
                                                .testTag(classTag)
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

                // Phase 4: Debug-only Face Evaluation section (FAR and FRR from local folder)
                SectionCard(borderColor = Info) {
                    Text(
                        text = PhraseBook.debugFaceEvalTitle.forLanguage(language),
                        style = MaterialTheme.typography.titleMedium,
                        color = Info
                    )
                    if (faceEvalFolderPath.isNotBlank()) {
                        Text(
                            text = faceEvalFolderPath,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            modifier = Modifier.testTag("debug_face_eval_folder_path")
                        )
                    }
                    OutlinedButton(
                        onClick = onRunFaceEvaluation,
                        enabled = !isRunning,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .testTag("debug_face_eval_run_button"),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(2.dp, Border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                    ) {
                        Text(
                            text = PhraseBook.debugFaceEvalRun.forLanguage(language),
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (faceEvalReport != null) {
                        if (faceEvalReport.totalProbesEvaluated == 0) {
                            Text(
                                text = PhraseBook.debugFaceEvalNoImages.forLanguage(language),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Amber,
                                modifier = Modifier.testTag("debug_face_eval_empty_message")
                            )
                        } else {
                            Text(
                                text = faceEvalReport.embedderDescription,
                                style = MaterialTheme.typography.labelMedium,
                                color = Success
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Enrolled: %d people (%d images) · Probes: %d genuine, %d impostor",
                                    faceEvalReport.enrolledPeopleCount,
                                    faceEvalReport.enrolledImagesCount,
                                    faceEvalReport.genuineProbesCount,
                                    faceEvalReport.impostorProbesCount
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "FAR: %s (%d/%d) · FRR: %s (%d/%d)",
                                    formatRatio(faceEvalReport.falseAcceptRate),
                                    faceEvalReport.falseAccepts,
                                    faceEvalReport.impostorProbesCount,
                                    formatRatio(faceEvalReport.falseRejectRate),
                                    faceEvalReport.falseRejects,
                                    faceEvalReport.genuineProbesCount
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = Amber,
                                modifier = Modifier.testTag("debug_face_eval_far_frr_summary")
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatRatio(value: Double?): String =
    if (value == null) "N/A" else String.format(Locale.US, "%.1f%%", value * 100.0)
