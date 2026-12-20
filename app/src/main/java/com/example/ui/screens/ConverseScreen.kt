package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.model.LanguageCatalog
import com.example.data.network.ConnectivityStatus
import com.example.data.repository.UserSettings
import com.example.ui.ConverseUiState
import com.example.ui.ConversationTurn
import com.example.ui.SpeakerSide
import com.example.ui.components.LanguagePickerSheet
import com.example.ui.components.VoiceWaveformBars
import com.example.voice.TtsPlaybackState
import com.example.voice.VoiceCaptureState

@Composable
fun ConverseScreen(
    settings: UserSettings,
    connectivity: ConnectivityStatus,
    downloadedCodes: Set<String>,
    converseState: ConverseUiState,
    voiceCaptureState: VoiceCaptureState,
    ttsState: TtsPlaybackState,
    ttsWarning: String?,
    onToggleFlip: () -> Unit,
    onSelectLanguage: (SpeakerSide, String) -> Unit,
    onSwapLanguages: () -> Unit,
    onStartListening: (SpeakerSide) -> Unit,
    onStopListening: () -> Unit,
    onSubmitTextTurn: (SpeakerSide, String) -> Unit,
    onSpeakTurn: (ConversationTurn) -> Unit,
    onStopSpeaking: () -> Unit,
    onClearVoiceError: () -> Unit,
    onClearTtsWarning: () -> Unit,
    onToggleAutoSpeak: (Boolean) -> Unit,
    onCycleSpeechRate: (Float) -> Unit,
    onClearConversation: () -> Unit,
    onDownloadMissingPacks: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var pickerSide by remember { mutableStateOf<SpeakerSide?>(null) }
    var textDialogSide by remember { mutableStateOf<SpeakerSide?>(null) }
    var pendingPermissionSide by remember { mutableStateOf<SpeakerSide?>(null) }
    var showPermissionNotice by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val side = pendingPermissionSide
        pendingPermissionSide = null
        if (granted && side != null) {
            showPermissionNotice = false
            onStartListening(side)
        } else if (!granted) {
            showPermissionNotice = true
        }
    }

    val requestMicOrListen: (SpeakerSide) -> Unit = { side ->
        val isListeningThisSide =
            voiceCaptureState is VoiceCaptureState.Listening &&
                voiceCaptureState.sessionTag == side.name
        if (isListeningThisSide) {
            onStopListening()
        } else {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                onStartListening(side)
            } else {
                pendingPermissionSide = side
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val topRotation by animateFloatAsState(
        targetValue = if (converseState.isTopFlipped) 180f else 0f,
        animationSpec = spring(stiffness = 320f),
        label = "top_panel_rotation"
    )

    val otherLanguage = remember(settings.converseOtherLangCode) {
        LanguageCatalog.findByCode(settings.converseOtherLangCode)
    }
    val userLanguage = remember(settings.converseUserLangCode) {
        LanguageCatalog.findByCode(settings.converseUserLangCode)
    }

    val latestTurn = remember(converseState.turns) {
        converseState.turns.firstOrNull()
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AnimatedVisibility(visible = showPermissionNotice) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.mic_permission_needed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        ) {
                            Text(stringResource(R.string.grant_permission))
                        }
                    }
                }
            }

            if (voiceCaptureState is VoiceCaptureState.Error) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = voiceCaptureState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearVoiceError) {
                            Text("OK")
                        }
                    }
                }
            }

            if (!ttsWarning.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = ttsWarning,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearTtsWarning) {
                            Text("OK")
                        }
                    }
                }
            }

            if (converseState.missingPackCodes.isNotEmpty() || converseState.errorMessage != null) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = converseState.errorMessage ?: "Offline language pack required.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        if (converseState.missingPackCodes.isNotEmpty() && connectivity.isOnline) {
                            Button(
                                onClick = onDownloadMissingPacks,
                                shape = CircleShape,
                                modifier = Modifier.padding(start = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Get Pack")
                            }
                        }
                    }
                }
            }

            // TOP PANEL: Other Person's Mother Tongue (180° Flippable)
            ModernSpeakerBentoPanel(
                roleLabel = "OTHER PERSON • MOTHER TONGUE",
                languageName = otherLanguage?.englishName ?: settings.converseOtherLangCode,
                nativeName = otherLanguage?.nativeName.orEmpty(),
                languageCode = settings.converseOtherLangCode,
                isOfflineReady = downloadedCodes.contains(settings.converseOtherLangCode),
                isListening = voiceCaptureState is VoiceCaptureState.Listening &&
                    voiceCaptureState.sessionTag == SpeakerSide.OTHER_MOTHER_TONGUE.name,
                listeningPartial = (voiceCaptureState as? VoiceCaptureState.Listening)
                    ?.takeIf { it.sessionTag == SpeakerSide.OTHER_MOTHER_TONGUE.name }
                    ?.partialText.orEmpty(),
                listeningRms = (voiceCaptureState as? VoiceCaptureState.Listening)
                    ?.takeIf { it.sessionTag == SpeakerSide.OTHER_MOTHER_TONGUE.name }
                    ?.rmsNormalized ?: 0f,
                isTranslating = converseState.isTranslatingTurn &&
                    converseState.activeSpeaker == SpeakerSide.OTHER_MOTHER_TONGUE,
                displayHeadline = when {
                    latestTurn == null ->
                        "Speak in ${otherLanguage?.englishName ?: "their mother tongue"}"
                    latestTurn.speakerSide == SpeakerSide.USER_CHOSEN ->
                        latestTurn.translatedText
                    else -> latestTurn.originalText
                },
                displaySubline = when {
                    latestTurn == null ->
                        "Translates automatically to ${userLanguage?.englishName ?: "your language"}."
                    latestTurn.speakerSide == SpeakerSide.USER_CHOSEN ->
                        "From ${userLanguage?.englishName ?: "you"}: ${latestTurn.originalText}"
                    else ->
                        "To ${userLanguage?.englishName ?: "you"}: ${latestTurn.translatedText}"
                },
                isSpeakingTurn = latestTurn != null &&
                    ttsState is TtsPlaybackState.Speaking &&
                    ttsState.utteranceId == latestTurn.id,
                canReplayTurn = latestTurn != null,
                accentIsPrimary = false,
                onPickLanguage = { pickerSide = SpeakerSide.OTHER_MOTHER_TONGUE },
                onMicClick = { requestMicOrListen(SpeakerSide.OTHER_MOTHER_TONGUE) },
                onKeyboardClick = { textDialogSide = SpeakerSide.OTHER_MOTHER_TONGUE },
                onReplayOrStop = {
                    if (ttsState is TtsPlaybackState.Speaking) {
                        onStopSpeaking()
                    } else if (latestTurn != null) {
                        onSpeakTurn(latestTurn)
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer { rotationZ = topRotation }
                    .testTag("converse_other_panel")
            )

            // SLEEK FLOATING BRIDGE CONTROL BAR
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                shadowElevation = 4.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onToggleFlip,
                        modifier = Modifier.testTag("flip_top_panel_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ScreenRotation,
                            contentDescription = stringResource(R.string.cd_flip_panel),
                            tint = if (converseState.isTopFlipped) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }

                    IconButton(
                        onClick = onSwapLanguages,
                        modifier = Modifier.testTag("swap_converse_languages_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SwapVert,
                            contentDescription = stringResource(R.string.cd_swap_languages),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = if (settings.autoSpeakConversation) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onToggleAutoSpeak(!settings.autoSpeakConversation) }
                            .testTag("auto_speak_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (settings.autoSpeakConversation) {
                                    Icons.AutoMirrored.Filled.VolumeUp
                                } else {
                                    Icons.AutoMirrored.Filled.VolumeOff
                                },
                                contentDescription = null,
                                tint = if (settings.autoSpeakConversation) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (settings.autoSpeakConversation) "Auto-Speak" else "Muted",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (settings.autoSpeakConversation) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }

                    val nextRate = when {
                        settings.speechRate < 0.9f -> 1.0f
                        settings.speechRate < 1.1f -> 1.2f
                        else -> 0.8f
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onCycleSpeechRate(nextRate) }
                            .testTag("speech_rate_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Speed,
                                contentDescription = "Speech speed",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "${settings.speechRate}x",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (converseState.turns.isNotEmpty()) {
                        IconButton(
                            onClick = onClearConversation,
                            modifier = Modifier.testTag("clear_conversation_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = "Clear conversation",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // BOTTOM PANEL: User's Chosen Language
            ModernSpeakerBentoPanel(
                roleLabel = "YOU • CHOSEN LANGUAGE",
                languageName = userLanguage?.englishName ?: settings.converseUserLangCode,
                nativeName = userLanguage?.nativeName.orEmpty(),
                languageCode = settings.converseUserLangCode,
                isOfflineReady = downloadedCodes.contains(settings.converseUserLangCode),
                isListening = voiceCaptureState is VoiceCaptureState.Listening &&
                    voiceCaptureState.sessionTag == SpeakerSide.USER_CHOSEN.name,
                listeningPartial = (voiceCaptureState as? VoiceCaptureState.Listening)
                    ?.takeIf { it.sessionTag == SpeakerSide.USER_CHOSEN.name }
                    ?.partialText.orEmpty(),
                listeningRms = (voiceCaptureState as? VoiceCaptureState.Listening)
                    ?.takeIf { it.sessionTag == SpeakerSide.USER_CHOSEN.name }
                    ?.rmsNormalized ?: 0f,
                isTranslating = converseState.isTranslatingTurn &&
                    converseState.activeSpeaker == SpeakerSide.USER_CHOSEN,
                displayHeadline = when {
                    latestTurn == null ->
                        "Tap mic to reply in ${userLanguage?.englishName ?: "your language"}"
                    latestTurn.speakerSide == SpeakerSide.OTHER_MOTHER_TONGUE ->
                        latestTurn.translatedText
                    else -> latestTurn.originalText
                },
                displaySubline = when {
                    latestTurn == null ->
                        "Speaks aloud automatically in ${otherLanguage?.englishName ?: "their mother tongue"}."
                    latestTurn.speakerSide == SpeakerSide.OTHER_MOTHER_TONGUE ->
                        "From ${otherLanguage?.englishName ?: "partner"}: ${latestTurn.originalText}"
                    else ->
                        "To ${otherLanguage?.englishName ?: "partner"}: ${latestTurn.translatedText}"
                },
                isSpeakingTurn = latestTurn != null &&
                    ttsState is TtsPlaybackState.Speaking &&
                    ttsState.utteranceId == latestTurn.id,
                canReplayTurn = latestTurn != null,
                accentIsPrimary = true,
                onPickLanguage = { pickerSide = SpeakerSide.USER_CHOSEN },
                onMicClick = { requestMicOrListen(SpeakerSide.USER_CHOSEN) },
                onKeyboardClick = { textDialogSide = SpeakerSide.USER_CHOSEN },
                onReplayOrStop = {
                    if (ttsState is TtsPlaybackState.Speaking) {
                        onStopSpeaking()
                    } else if (latestTurn != null) {
                        onSpeakTurn(latestTurn)
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("converse_user_panel")
            )
        }
    }

    pickerSide?.let { side ->
        val selectedCode = if (side == SpeakerSide.OTHER_MOTHER_TONGUE) {
            settings.converseOtherLangCode
        } else {
            settings.converseUserLangCode
        }
        LanguagePickerSheet(
            title = if (side == SpeakerSide.OTHER_MOTHER_TONGUE) {
                "Other Person's Mother Tongue"
            } else {
                "Your Chosen Language"
            },
            selectedCode = selectedCode,
            allowAutoDetect = false,
            downloadedCodes = downloadedCodes,
            onSelect = { code -> onSelectLanguage(side, code) },
            onDismiss = { pickerSide = null }
        )
    }

    textDialogSide?.let { side ->
        val langName = LanguageCatalog.findByCode(
            if (side == SpeakerSide.OTHER_MOTHER_TONGUE) {
                settings.converseOtherLangCode
            } else {
                settings.converseUserLangCode
            }
        )?.englishName ?: "selected language"
        var draftText by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { textDialogSide = null },
            title = { Text("Type in $langName") },
            text = {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    placeholder = { Text("Enter phrase to translate & speak aloud...") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("converse_text_dialog_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSubmitTextTurn(side, draftText)
                        textDialogSide = null
                    },
                    enabled = draftText.isNotBlank(),
                    shape = CircleShape,
                    modifier = Modifier.testTag("converse_text_dialog_send")
                ) {
                    Text("Translate & Speak")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { textDialogSide = null },
                    shape = CircleShape
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ModernSpeakerBentoPanel(
    roleLabel: String,
    languageName: String,
    nativeName: String,
    languageCode: String,
    isOfflineReady: Boolean,
    isListening: Boolean,
    listeningPartial: String,
    listeningRms: Float,
    isTranslating: Boolean,
    displayHeadline: String,
    displaySubline: String,
    isSpeakingTurn: Boolean,
    canReplayTurn: Boolean,
    accentIsPrimary: Boolean,
    onPickLanguage: () -> Unit,
    onMicClick: () -> Unit,
    onKeyboardClick: () -> Unit,
    onReplayOrStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accentColor = if (accentIsPrimary) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.secondary
    }
    val gradientColors = if (accentIsPrimary) {
        listOf(
            MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.30f)
        )
    } else {
        listOf(
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
            MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
        )
    }

    val pulseScale by animateFloatAsState(
        targetValue = if (isListening) 1f + (listeningRms * 0.32f) else 1f,
        animationSpec = spring(stiffness = 450f),
        label = "mic_pulse"
    )

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = Color.Transparent,
        shadowElevation = if (isListening) 6.dp else 2.dp,
        border = BorderStroke(
            width = if (isListening) 2.dp else 1.dp,
            color = if (isListening) accentColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(gradientColors))
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                    Text(
                        text = roleLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor,
                        fontWeight = FontWeight.Bold
                    )
                }

                Surface(
                    onClick = onPickLanguage,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isOfflineReady) {
                            Icon(
                                imageVector = Icons.Default.CloudDone,
                                contentDescription = stringResource(R.string.offline_ready),
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = "$languageName (${languageCode.uppercase()})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Choose $nativeName language",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.Center
            ) {
                when {
                    isListening -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            VoiceWaveformBars(
                                rmsNormalized = listeningRms,
                                barColor = accentColor,
                                maxHeight = 28.dp
                            )
                            Text(
                                text = listeningPartial.ifBlank { "Listening in $languageName..." },
                                style = MaterialTheme.typography.headlineMedium,
                                color = accentColor
                            )
                        }
                    }
                    isTranslating -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = accentColor
                            )
                            Text(
                                text = "Translating speech...",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    else -> {
                        Text(
                            text = displayHeadline,
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = displaySubline,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
                ) {
                    IconButton(
                        onClick = onReplayOrStop,
                        enabled = canReplayTurn
                    ) {
                        Icon(
                            imageVector = if (isSpeakingTurn) {
                                Icons.Default.Stop
                            } else {
                                Icons.AutoMirrored.Filled.VolumeUp
                            },
                            contentDescription = stringResource(R.string.cd_speak_translation),
                            tint = if (canReplayTurn) {
                                accentColor
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            }
                        )
                    }
                }

                Box(contentAlignment = Alignment.Center) {
                    if (isListening) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .scale(pulseScale)
                                .clip(CircleShape)
                                .background(accentColor.copy(alpha = 0.22f))
                        )
                    }
                    Surface(
                        onClick = onMicClick,
                        shape = CircleShape,
                        color = if (isListening) MaterialTheme.colorScheme.error else accentColor,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shadowElevation = 6.dp,
                        modifier = Modifier.size(62.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isListening) Icons.Default.Stop else Icons.Default.Mic,
                                contentDescription = if (accentIsPrimary) {
                                    stringResource(R.string.cd_mic_user)
                                } else {
                                    stringResource(R.string.cd_mic_other)
                                },
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
                ) {
                    IconButton(onClick = onKeyboardClick) {
                        Icon(
                            imageVector = Icons.Default.Keyboard,
                            contentDescription = "Type phrase in $languageName",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
