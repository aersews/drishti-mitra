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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Warning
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
import org.drishtimitra.app.vision.SelfTestCheckItem
import org.drishtimitra.app.vision.SelfTestReport
import org.drishtimitra.app.vision.SelfTestStatus

@Composable
fun SelfTestScreen(
    language: AppLanguage,
    isRunning: Boolean,
    checks: List<SelfTestCheckItem>,
    report: SelfTestReport?,
    onRunSelfTest: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    AppBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("self_test_screen")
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
                        .testTag("self_test_back_button")
                        .semantics { contentDescription = PhraseBook.back.forLanguage(language) },
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(2.dp, Border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                }
                Text(
                    text = PhraseBook.selfTestTitle.forLanguage(language),
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                    modifier = Modifier.semantics { heading() }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onRunSelfTest,
                enabled = !isRunning,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 68.dp)
                    .testTag("self_test_run_button")
                    .semantics {
                        contentDescription = PhraseBook.selfTestRunButton.forLanguage(language)
                    },
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Amber,
                    contentColor = OnAmber
                )
            ) {
                Text(
                    text = if (isRunning) {
                        PhraseBook.selfTestRunning.forLanguage(language)
                    } else {
                        PhraseBook.selfTestRunButton.forLanguage(language)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (report != null) {
                    val summaryColor = if (report.failedCount == 0) Success else Danger
                    SectionCard(borderColor = summaryColor) {
                        Text(
                            text = "PASS ${report.passedCount} · WARN ${report.warnCount} · FAIL ${report.failedCount}",
                            style = MaterialTheme.typography.titleMedium,
                            color = summaryColor,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.testTag("self_test_summary")
                        )
                        Text(
                            text = report.deviceHeader,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                } else if (checks.isEmpty() && !isRunning) {
                    SectionCard(borderColor = Info) {
                        Text(
                            text = if (language == AppLanguage.HINDI) {
                                "सभी सिस्टम, मॉडल SHA-256, OCR, आवाज़ और एन्क्रिप्टेड स्टोरेज की जाँच के लिए ऊपर बटन दबाएँ।"
                            } else {
                                "Tap Run Self-Test to verify permissions, speech packs, model SHA-256 checksums, warm-up inference, OCR, encrypted storage, memory, and thermals."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            modifier = Modifier.testTag("self_test_idle_hint")
                        )
                    }
                }

                checks.forEach { item ->
                    val borderColor = when (item.status) {
                        SelfTestStatus.PASS -> Success
                        SelfTestStatus.WARN -> Amber
                        SelfTestStatus.FAIL -> Danger
                        SelfTestStatus.PENDING -> Border
                    }
                    val statusIcon = when (item.status) {
                        SelfTestStatus.PASS -> Icons.Default.CheckCircle
                        SelfTestStatus.WARN -> Icons.Default.Warning
                        SelfTestStatus.FAIL, SelfTestStatus.PENDING -> Icons.Default.Error
                    }
                    SectionCard(borderColor = borderColor) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("self_test_item_${item.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = statusIcon,
                                contentDescription = item.status.badge,
                                tint = borderColor
                            )
                            Text(
                                text = "[${item.status.badge}] " +
                                    if (language == AppLanguage.HINDI) item.titleHi else item.titleEn,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            text = item.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            fontFamily = FontFamily.Monospace
                        )
                        if (!item.fixAction.isNullOrBlank()) {
                            Text(
                                text = "Fix: ${item.fixAction}",
                                style = MaterialTheme.typography.labelMedium,
                                color = Danger,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.testTag("self_test_fix_${item.id}")
                            )
                        }
                    }
                }
            }
        }
    }
}
