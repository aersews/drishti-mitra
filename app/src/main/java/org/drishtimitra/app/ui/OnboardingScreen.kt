package org.drishtimitra.app.ui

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
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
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
import androidx.compose.ui.semantics.semantics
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

@Composable
fun OnboardingScreen(
    language: AppLanguage,
    knownPeopleEnabled: Boolean = false,
    onListenAgain: () -> Unit,
    onStart: () -> Unit,
    onToggleLanguage: () -> Unit,
    onListenKnownPeopleConsent: () -> Unit = {},
    onSetKnownPeopleConsent: (Boolean) -> Unit = {}
) {
    AppBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .testTag("onboarding_screen")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (language == AppLanguage.HINDI) "दृष्टि मित्र" else "Drishti Mitra",
                        style = MaterialTheme.typography.titleLarge,
                        color = Amber
                    )
                    Text(
                        text = if (language == AppLanguage.HINDI) "शुरू करने से पहले" else "Before you start",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }
                OutlinedButton(
                    onClick = onToggleLanguage,
                    modifier = Modifier
                        .heightIn(min = 54.dp)
                        .testTag("onboarding_language_button")
                        .semantics { contentDescription = PhraseBook.languageLabel.forLanguage(language) },
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(2.dp, Border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                ) {
                    Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(language.otherDisplayName, style = MaterialTheme.typography.labelLarge)
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = if (language == AppLanguage.HINDI) {
                        "आपका स्वागत है"
                    } else {
                        "Welcome"
                    },
                    style = MaterialTheme.typography.displaySmall,
                    color = TextPrimary
                )

                SectionCard(borderColor = Border) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = Amber, modifier = Modifier.size(22.dp))
                        Text(
                            text = if (language == AppLanguage.HINDI) "गोपनीयता" else "Privacy",
                            style = MaterialTheme.typography.titleMedium,
                            color = Amber
                        )
                    }
                    Text(
                        text = PhraseBook.privacy.forLanguage(language),
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary
                    )
                }

                SectionCard(borderColor = Danger) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = Danger, modifier = Modifier.size(22.dp))
                        Text(
                            text = if (language == AppLanguage.HINDI) "सुरक्षा" else "Safety",
                            style = MaterialTheme.typography.titleMedium,
                            color = Danger
                        )
                    }
                    Text(
                        text = PhraseBook.safety.forLanguage(language),
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary
                    )
                }

                SectionCard(borderColor = Info) {
                    Text(
                        text = if (language == AppLanguage.HINDI) "कैसे चलाएँ" else "How to use",
                        style = MaterialTheme.typography.titleMedium,
                        color = Info
                    )
                    Text(
                        text = PhraseBook.howTo.forLanguage(language),
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary
                    )
                }

                // Phase 4: Explicit spoken + on-screen opt-in consent step for Known People (OFF by default).
                SectionCard(borderColor = if (knownPeopleEnabled) Success else Border) {
                    Text(
                        text = PhraseBook.knownPeopleSectionTitle.forLanguage(language),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (knownPeopleEnabled) Success else Amber
                    )
                    Text(
                        text = PhraseBook.knownPeopleConsentNotice.forLanguage(language),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                    OutlinedButton(
                        onClick = onListenKnownPeopleConsent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .testTag("onboarding_known_people_listen_consent"),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(2.dp, Border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(PhraseBook.knownPeopleReadConsentButton.forLanguage(language))
                    }
                    OutlinedButton(
                        onClick = { onSetKnownPeopleConsent(!knownPeopleEnabled) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .testTag("onboarding_known_people_consent_toggle"),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(2.dp, if (knownPeopleEnabled) Success else Amber),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (knownPeopleEnabled) Success else Amber
                        )
                    ) {
                        Text(
                            text = if (knownPeopleEnabled) {
                                PhraseBook.knownPeopleDisableButton.forLanguage(language)
                            } else {
                                PhraseBook.knownPeopleEnableButton.forLanguage(language)
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedButton(
                onClick = onListenAgain,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .testTag("onboarding_listen_button")
                    .semantics { contentDescription = PhraseBook.repeat.forLanguage(language) },
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(2.dp, Border),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
            ) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.size(8.dp))
                Text(PhraseBook.repeat.forLanguage(language), style = MaterialTheme.typography.titleMedium)
            }

            Spacer(modifier = Modifier.height(10.dp))

            Button(
                onClick = onStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 78.dp)
                    .testTag("onboarding_start_button")
                    .semantics { contentDescription = PhraseBook.start.forLanguage(language) },
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = OnAmber)
            ) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(28.dp))
                Spacer(modifier = Modifier.size(10.dp))
                Text(
                    text = PhraseBook.start.forLanguage(language),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
