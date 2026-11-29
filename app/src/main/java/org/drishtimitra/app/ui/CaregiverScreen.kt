package org.drishtimitra.app.ui

import android.app.Activity
import android.graphics.BitmapFactory
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.PhraseBook
import org.drishtimitra.app.domain.RegisteredPerson
import org.drishtimitra.app.ui.theme.Amber
import org.drishtimitra.app.ui.theme.Border
import org.drishtimitra.app.ui.theme.Danger
import org.drishtimitra.app.ui.theme.Info
import org.drishtimitra.app.ui.theme.OnAmber
import org.drishtimitra.app.ui.theme.Success
import org.drishtimitra.app.ui.theme.TextPrimary
import org.drishtimitra.app.ui.theme.TextSecondary

/**
 * PIN-protected Caregiver Mode screen for viewing, renaming, and deleting registered
 * people, and for typing a name as a fallback when speech recognition misrecognizes
 * a Hindi or English name.
 *
 * Security: applies [WindowManager.LayoutParams.FLAG_SECURE] while active so screenshots,
 * screen recordings, and the Android recent-apps switcher cannot capture face thumbnails
 * or registered names.
 */
@Composable
fun CaregiverScreen(
    language: AppLanguage,
    pinConfigured: Boolean,
    unlocked: Boolean,
    lockoutRemainingSeconds: Long,
    pinErrorText: String,
    people: List<RegisteredPerson>,
    showThumbnails: Boolean,
    hasPendingRegistration: Boolean,
    onCreatePin: (String) -> Unit,
    onUnlockPin: (String) -> Unit,
    onSubmitPendingTypedName: (String) -> Unit,
    onRenamePerson: (personId: String, newName: String) -> Unit,
    onDeletePerson: (personId: String) -> Unit,
    onDeleteEveryone: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    DisposableEffect(context) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    var pinInput by remember { mutableStateOf("") }
    var pendingTypedName by remember { mutableStateOf("") }
    var editingPersonId by remember { mutableStateOf<String?>(null) }
    var editingNameText by remember { mutableStateOf("") }

    AppBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("caregiver_screen")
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
                        .testTag("caregiver_back_button")
                        .semantics { contentDescription = PhraseBook.back.forLanguage(language) },
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(2.dp, Border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                }
                Text(
                    text = PhraseBook.caregiverTitle.forLanguage(language),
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
                if (!unlocked) {
                    SectionCard(borderColor = Amber) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = Amber)
                            Text(
                                text = if (!pinConfigured) {
                                    PhraseBook.caregiverCreatePinPrompt.forLanguage(language)
                                } else {
                                    PhraseBook.caregiverEnterPinPrompt.forLanguage(language)
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = Amber
                            )
                        }

                        if (lockoutRemainingSeconds > 0L) {
                            Text(
                                text = PhraseBook.caregiverLockedOut(lockoutRemainingSeconds).forLanguage(language),
                                style = MaterialTheme.typography.bodyLarge,
                                color = Danger,
                                modifier = Modifier.testTag("caregiver_lockout_message")
                            )
                        } else {
                            OutlinedTextField(
                                value = pinInput,
                                onValueChange = { value ->
                                    if (value.length <= 8 && value.all { it.isDigit() }) {
                                        pinInput = value
                                    }
                                },
                                label = {
                                    Text(
                                        if (!pinConfigured) {
                                            PhraseBook.caregiverCreatePinPrompt.forLanguage(language)
                                        } else {
                                            PhraseBook.caregiverEnterPinPrompt.forLanguage(language)
                                        }
                                    )
                                },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("caregiver_pin_input")
                            )

                            if (pinErrorText.isNotBlank()) {
                                Text(
                                    text = pinErrorText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Danger,
                                    modifier = Modifier.testTag("caregiver_pin_error")
                                )
                            }

                            Button(
                                onClick = {
                                    val submitted = pinInput
                                    pinInput = ""
                                    if (!pinConfigured) {
                                        onCreatePin(submitted)
                                    } else {
                                        onUnlockPin(submitted)
                                    }
                                },
                                enabled = pinInput.length in 4..8,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 60.dp)
                                    .testTag("caregiver_pin_submit_button"),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Amber,
                                    contentColor = OnAmber
                                )
                            ) {
                                Text(
                                    text = if (!pinConfigured) {
                                        PhraseBook.caregiverSavePinButton.forLanguage(language)
                                    } else {
                                        PhraseBook.caregiverUnlockButton.forLanguage(language)
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                } else {
                    if (hasPendingRegistration) {
                        SectionCard(borderColor = Info) {
                            Text(
                                text = if (language == AppLanguage.HINDI) {
                                    "लंबित चेहरा पंजीकरण (नाम टाइप करें)"
                                } else {
                                    "Pending face registration (type name fallback)"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = Info
                            )
                            OutlinedTextField(
                                value = pendingTypedName,
                                onValueChange = { pendingTypedName = it.take(40) },
                                label = {
                                    Text(if (language == AppLanguage.HINDI) "व्यक्ति का नाम" else "Person's name")
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("caregiver_pending_name_input")
                            )
                            Button(
                                onClick = {
                                    val name = pendingTypedName.trim()
                                    if (name.isNotEmpty()) {
                                        pendingTypedName = ""
                                        onSubmitPendingTypedName(name)
                                    }
                                },
                                enabled = pendingTypedName.isNotBlank(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .testTag("caregiver_pending_name_save_button"),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Amber,
                                    contentColor = OnAmber
                                )
                            ) {
                                Text(
                                    text = PhraseBook.caregiverCompletePendingButton.forLanguage(language),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (people.isEmpty()) {
                        SectionCard(borderColor = Border) {
                            Text(
                                text = PhraseBook.caregiverNoPeopleRegistered.forLanguage(language),
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextSecondary,
                                modifier = Modifier.testTag("caregiver_empty_list")
                            )
                        }
                    } else {
                        people.forEach { person ->
                            SectionCard(borderColor = Border) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("caregiver_person_${person.id}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (showThumbnails && person.thumbnailJpeg != null) {
                                        val bmp = remember(person.id, person.thumbnailJpeg) {
                                            runCatching {
                                                BitmapFactory.decodeByteArray(
                                                    person.thumbnailJpeg,
                                                    0,
                                                    person.thumbnailJpeg.size
                                                )
                                            }.getOrNull()
                                        }
                                        if (bmp != null) {
                                            Image(
                                                bitmap = bmp.asImageBitmap(),
                                                contentDescription = person.name,
                                                modifier = Modifier
                                                    .size(56.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = person.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = if (language == AppLanguage.HINDI) {
                                                "${person.embeddings.size} एन्क्रिप्टेड नमूने"
                                            } else {
                                                "${person.embeddings.size} encrypted samples"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Success
                                        )
                                    }
                                }

                                if (editingPersonId == person.id) {
                                    OutlinedTextField(
                                        value = editingNameText,
                                        onValueChange = { editingNameText = it.take(40) },
                                        label = {
                                            Text(PhraseBook.caregiverRenameButton.forLanguage(language))
                                        },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("caregiver_rename_input_${person.id}")
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                val newName = editingNameText.trim()
                                                if (newName.isNotEmpty()) {
                                                    onRenamePerson(person.id, newName)
                                                    editingPersonId = null
                                                }
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 52.dp)
                                                .testTag("caregiver_rename_save_${person.id}"),
                                            shape = RoundedCornerShape(14.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Amber,
                                                contentColor = OnAmber
                                            )
                                        ) {
                                            Text(PhraseBook.caregiverCompletePendingButton.forLanguage(language))
                                        }
                                        OutlinedButton(
                                            onClick = { editingPersonId = null },
                                            modifier = Modifier
                                                .heightIn(min = 52.dp)
                                                .testTag("caregiver_rename_cancel_${person.id}"),
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(2.dp, Border),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                                        ) {
                                            Text(PhraseBook.close.forLanguage(language))
                                        }
                                    }
                                } else {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                editingPersonId = person.id
                                                editingNameText = person.name
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 52.dp)
                                                .testTag("caregiver_rename_button_${person.id}")
                                                .semantics {
                                                    contentDescription =
                                                        "${PhraseBook.caregiverRenameButton.forLanguage(language)} ${person.name}"
                                                },
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(2.dp, Border),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                                        ) {
                                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.size(6.dp))
                                            Text(PhraseBook.caregiverRenameButton.forLanguage(language))
                                        }
                                        OutlinedButton(
                                            onClick = { onDeletePerson(person.id) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 52.dp)
                                                .testTag("caregiver_delete_button_${person.id}")
                                                .semantics {
                                                    contentDescription =
                                                        "${PhraseBook.caregiverDeleteButton.forLanguage(language)} ${person.name}"
                                                },
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(2.dp, Danger),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Danger)
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.size(6.dp))
                                            Text(PhraseBook.caregiverDeleteButton.forLanguage(language))
                                        }
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = onDeleteEveryone,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 60.dp)
                                .testTag("caregiver_delete_everyone_button")
                                .semantics {
                                    contentDescription = PhraseBook.caregiverDeleteAllButton.forLanguage(language)
                                },
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Danger,
                                contentColor = TextPrimary
                            )
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null)
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = PhraseBook.caregiverDeleteAllButton.forLanguage(language),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
