package org.drishtimitra.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.PhraseBook
import org.drishtimitra.app.ui.theme.Amber
import org.drishtimitra.app.ui.theme.Border
import org.drishtimitra.app.ui.theme.OnAmber
import org.drishtimitra.app.ui.theme.TextPrimary
import org.drishtimitra.app.ui.theme.TextSecondary

@Composable
fun PermissionScreen(
    language: AppLanguage,
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit,
    onListen: () -> Unit
) {
    AppBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .testTag("permission_screen"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.CameraAlt,
                contentDescription = null,
                tint = Amber,
                modifier = Modifier.size(64.dp)
            )
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = if (language == AppLanguage.HINDI) "कैमरा अनुमति चाहिए" else "Camera permission needed",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = PhraseBook.cameraPermission.forLanguage(language),
                style = MaterialTheme.typography.bodyLarge,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = onRequest,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 70.dp)
                    .testTag("permission_request_button")
                    .semantics { contentDescription = PhraseBook.cameraPermission.forLanguage(language) },
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = OnAmber)
            ) {
                Text(
                    text = if (language == AppLanguage.HINDI) "कैमरा चालू करें" else "Allow camera",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 66.dp)
                    .testTag("permission_settings_button"),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(2.dp, Border),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
            ) {
                Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.size(8.dp))
                Text(PhraseBook.openSettings.forLanguage(language))
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onListen,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .testTag("permission_listen_button"),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(2.dp, Border),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
            ) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.size(8.dp))
                Text(PhraseBook.repeat.forLanguage(language))
            }
        }
    }
}
