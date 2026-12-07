package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.auth.signOut
import com.example.core.ensureLocalAppCheckDebugSecret
import com.example.core.readLocalAppCheckDebugSecret
import com.example.model.LanguageMode
import com.example.model.ThemeMode
import com.example.model.UiState
import com.example.ui.viewmodel.JaniyaViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

@Composable
fun SettingsScreen(
    viewModel: JaniyaViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val profile = (profileState as? UiState.Success)?.data

    val currentTheme = ThemeMode.fromRaw(profile?.themeMode)
    val currentLanguage = LanguageMode.fromRaw(profile?.preferredLanguage)
    val voiceOutput = profile?.voiceOutputEnabled ?: true
    val continuousListening = profile?.continuousListening ?: false
    val wakeWord = profile?.wakeWordEnabled ?: false
    var speechRateSlider by remember(profile?.speechRate) {
        mutableFloatStateOf((profile?.speechRate ?: 1.0).toFloat())
    }
    var customInstruction by remember(profile?.customInstruction) {
        mutableStateOf(profile?.customInstruction.orEmpty())
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            if (granted) {
                viewModel.updateContinuousListening(true)
            }
        }
    )

    var appCheckDebugToken by remember {
        mutableStateOf(if (BuildConfig.DEBUG) readLocalAppCheckDebugSecret(context) else null)
    }
    var tokenCopied by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.refreshTelemetry()
        if (BuildConfig.DEBUG && appCheckDebugToken.isNullOrBlank()) {
            ensureLocalAppCheckDebugSecret(context) { resolved ->
                appCheckDebugToken = resolved
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 700.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionCard(title = "APPEARANCE") {
                Text("Theme Mode", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = currentTheme == mode,
                            onClick = { viewModel.updateTheme(mode) },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}"),
                        )
                    }
                }
            }

            SectionCard(title = "VOICE & MULTILINGUAL BRAIN") {
                Text("Conversation Language", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    LanguageMode.entries.forEach { lang ->
                        FilterChip(
                            selected = currentLanguage == lang,
                            onClick = { viewModel.updateLanguage(lang) },
                            label = { Text(lang.label) },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                ToggleRow(
                    title = "Voice Output (Text-to-Speech)",
                    subtitle = "Automatically read Janiya's responses aloud",
                    checked = voiceOutput,
                    onCheckedChange = viewModel::updateVoiceOutput,
                    testTag = "switch_voice_output",
                )

                Spacer(modifier = Modifier.height(10.dp))
                ToggleRow(
                    title = "Continuous Conversation Loop",
                    subtitle = if (viewModel.isSpeechAvailable) {
                        "Re-arm microphone automatically after Janiya finishes speaking"
                    } else {
                        "Speech recognition service unavailable on this device"
                    },
                    checked = continuousListening,
                    enabled = viewModel.isSpeechAvailable,
                    onCheckedChange = { enable ->
                        if (enable) {
                            val hasMic = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasMic) {
                                viewModel.updateContinuousListening(true)
                            } else {
                                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        } else {
                            viewModel.updateContinuousListening(false)
                        }
                    },
                    testTag = "switch_continuous_listening",
                )

                Spacer(modifier = Modifier.height(10.dp))
                ToggleRow(
                    title = "\"Hey Janiya\" Phrase Trigger",
                    subtitle = "While continuous listening is active, ignore utterances unless \"Hey Janiya\" is spoken",
                    checked = wakeWord,
                    enabled = continuousListening,
                    onCheckedChange = viewModel::updateWakeWord,
                    testTag = "switch_wake_word",
                )

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Voice Speed: ${"%.1f".format(speechRateSlider)}x",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Slider(
                    value = speechRateSlider,
                    onValueChange = { speechRateSlider = it },
                    onValueChangeFinished = { viewModel.updateSpeechRate(speechRateSlider.toDouble()) },
                    valueRange = 0.6f..1.6f,
                )
            }

            SectionCard(title = "PERSONA INSTRUCTION") {
                OutlinedTextField(
                    value = customInstruction,
                    onValueChange = { customInstruction = it.take(400) },
                    label = { Text("Custom instruction for Janiya") },
                    placeholder = { Text("e.g., Keep answers concise and format code cleanly.") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = { viewModel.updateCustomInstruction(customInstruction) },
                    modifier = Modifier.testTag("save_instruction_button"),
                ) {
                    Text("Save Instruction")
                }
            }

            SectionCard(title = "DEVICE DIAGNOSTICS") {
                DiagnosticRow("Device", telemetry.deviceLabel)
                DiagnosticRow("Battery", "${telemetry.batteryPercent}% (${if (telemetry.charging) "Charging" else "Battery"}, ${"%.1f".format(telemetry.batteryTempC)}°C)")
                DiagnosticRow("RAM Usage", "${telemetry.ramUsedMb} MB / ${telemetry.ramTotalMb} MB")
                DiagnosticRow("Internal Storage", "${"%.1f".format(telemetry.storageFreeGb)} GB free / ${"%.1f".format(telemetry.storageTotalGb)} GB")
                DiagnosticRow("Network", telemetry.networkStatus)
                DiagnosticRow("Speech Engine", if (viewModel.isSpeechAvailable) "Ready" else "Unavailable on device")
            }

            if (BuildConfig.DEBUG) {
                SectionCard(title = "APP CHECK DEBUG TOKEN") {
                    Text(
                        text = "Register this UUID in Firebase Console -> App Check -> Apps -> Janiya AI -> Manage debug tokens so Gemini works on this phone:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = appCheckDebugToken ?: "Generating debug token...",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        enabled = !appCheckDebugToken.isNullOrBlank(),
                        onClick = {
                            val token = appCheckDebugToken ?: return@OutlinedButton
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard?.setPrimaryClip(ClipData.newPlainText("App Check Debug Token", token))
                            tokenCopied = true
                        },
                        modifier = Modifier.testTag("copy_app_check_token_button"),
                    ) {
                        Text(if (tokenCopied) "Token Copied" else "Copy Debug Token")
                    }
                }
            }

            SectionCard(title = "ACCOUNT & DATA") {
                val user = Firebase.auth.currentUser
                Text(
                    text = user?.displayName ?: profile?.displayName ?: "Authenticated User",
                    style = MaterialTheme.typography.titleMedium,
                )
                if (!user?.email.isNullOrBlank()) {
                    Text(
                        text = user?.email.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = viewModel::clearConversation,
                        modifier = Modifier.testTag("clear_conversation_button"),
                    ) {
                        Text("Clear Chat")
                    }
                    Button(
                        onClick = { signOut(credentialManager, scope) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                        modifier = Modifier.testTag("sign_out_button"),
                    ) {
                        Text("Sign Out")
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
