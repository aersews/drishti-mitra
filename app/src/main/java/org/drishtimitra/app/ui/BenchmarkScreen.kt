package org.drishtimitra.app.ui

import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.PhraseBook
import org.drishtimitra.app.ui.theme.Amber
import org.drishtimitra.app.ui.theme.Border
import org.drishtimitra.app.ui.theme.Danger
import org.drishtimitra.app.ui.theme.Info
import org.drishtimitra.app.ui.theme.OnAmber
import org.drishtimitra.app.ui.theme.Success
import org.drishtimitra.app.ui.theme.TextPrimary
import org.drishtimitra.app.ui.theme.TextSecondary
import org.drishtimitra.app.vision.BenchmarkRunner
import org.drishtimitra.app.vision.CameraAnalyzer
import org.drishtimitra.app.vision.DeviceBenchmarkBundle
import org.drishtimitra.app.vision.DetectorBenchmarkMetrics
import org.drishtimitra.app.vision.SoakRunMetrics
import java.util.Locale

@Composable
fun BenchmarkScreen(
    language: AppLanguage,
    cameraPermission: Boolean,
    analyzer: CameraAnalyzer,
    isRunning: Boolean,
    progressText: String,
    detectorResults: List<DetectorBenchmarkMetrics>,
    soakResults: List<SoakRunMetrics>,
    exportPathText: String,
    onRun300FrameBenchmark: () -> Unit,
    onRun10MinSoak: () -> Unit,
    onRun30MinSoak: () -> Unit,
    onCancelRun: () -> Unit,
    onExportResults: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    val bundle = DeviceBenchmarkBundle(
        detectorResults = detectorResults,
        soakResults = soakResults
    )

    AppBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("benchmark_screen")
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
                        .testTag("benchmark_back_button")
                        .semantics { contentDescription = PhraseBook.back.forLanguage(language) },
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(2.dp, Border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                }
                Text(
                    text = PhraseBook.benchmarkTitle.forLanguage(language),
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                    modifier = Modifier.semantics { heading() }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SectionCard(borderColor = Info) {
                    Text(
                        text = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                        style = MaterialTheme.typography.titleSmall,
                        color = Info,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.testTag("benchmark_device_info")
                    )
                    Text(
                        text = if (progressText.isNotBlank()) progressText else {
                            if (cameraPermission) {
                                "Ready to measure real live camera (or active Video Replay) frames. Zero synthetic numbers."
                            } else {
                                "Camera permission required for live camera benchmark (or start Demo Video Replay)."
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.testTag("benchmark_progress_text")
                    )
                }

                // Live camera preview feed (hidden small preview card so CameraX ImageAnalysis delivers real live frames)
                if (cameraPermission) {
                    CameraPreview(
                        analyzer = analyzer,
                        onReady = {},
                        onError = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                    )
                }

                Button(
                    onClick = onRun300FrameBenchmark,
                    enabled = !isRunning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .testTag("benchmark_run_300_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = OnAmber)
                ) {
                    Text(
                        text = "Run 300-Frame Benchmark (EfficientDet + YOLO26n)",
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onRun10MinSoak,
                        enabled = !isRunning,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                            .testTag("benchmark_run_soak10_button"),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(2.dp, Info),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Info)
                    ) {
                        Text("10-Min Soak")
                    }

                    OutlinedButton(
                        onClick = onRun30MinSoak,
                        enabled = !isRunning,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                            .testTag("benchmark_run_soak30_button"),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(2.dp, Amber),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Amber)
                    ) {
                        Text("30-Min Stress Soak")
                    }
                }

                if (isRunning) {
                    Button(
                        onClick = onCancelRun,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .testTag("benchmark_cancel_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Danger, contentColor = TextPrimary)
                    ) {
                        Text("Stop Active Run (Save Measured So Far)", fontWeight = FontWeight.Bold)
                    }
                }

                if (detectorResults.isNotEmpty() || soakResults.isNotEmpty()) {
                    SectionCard(borderColor = Success) {
                        Text(
                            text = "Screenshot-Ready Measured Table",
                            style = MaterialTheme.typography.titleMedium,
                            color = Success,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = BenchmarkRunner.formatReadableTable(bundle),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .testTag("benchmark_readable_table")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onExportResults,
                            enabled = !isRunning,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                                .testTag("benchmark_export_button"),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(2.dp, Info),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Info)
                        ) {
                            Text(PhraseBook.qaExportJsonButton.forLanguage(language))
                        }

                        OutlinedButton(
                            onClick = {
                                val text = BenchmarkRunner.formatReadableTable(bundle) +
                                    "\n\nJSON:\n" + BenchmarkRunner.exportToJson(bundle)
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Drishti Mitra Benchmark Results")
                                    putExtra(Intent.EXTRA_TEXT, text)
                                }
                                runCatching {
                                    context.startActivity(
                                        Intent.createChooser(share, PhraseBook.qaShareSummaryButton.forLanguage(language))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            },
                            enabled = !isRunning,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                                .testTag("benchmark_share_button"),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(2.dp, Border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                        ) {
                            Text(PhraseBook.qaShareSummaryButton.forLanguage(language))
                        }
                    }

                    if (exportPathText.isNotBlank()) {
                        Text(
                            text = exportPathText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Success,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.testTag("benchmark_export_path")
                        )
                    }
                }
            }
        }
    }
}
