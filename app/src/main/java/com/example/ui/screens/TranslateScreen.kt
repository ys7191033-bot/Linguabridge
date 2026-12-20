package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.model.LanguageCatalog
import com.example.data.network.ConnectivityStatus
import com.example.data.repository.UserPreferencesRepository
import com.example.data.repository.UserSettings
import com.example.ui.TranslateUiState
import com.example.ui.auth.UserAvatarButton
import com.example.ui.components.LanguagePickerSheet
import com.example.ui.components.VoiceWaveformBars
import com.example.voice.TtsPlaybackState
import com.example.voice.VoiceCaptureState
import com.google.firebase.auth.FirebaseUser

private enum class PickerTarget {
    SOURCE,
    TARGET
}

@Composable
fun TranslateScreen(
    currentUser: FirebaseUser,
    settings: UserSettings,
    connectivity: ConnectivityStatus,
    downloadedCodes: Set<String>,
    translateState: TranslateUiState,
    voiceCaptureState: VoiceCaptureState,
    ttsState: TtsPlaybackState,
    ttsWarning: String?,
    onSourceTextChanged: (String) -> Unit,
    onTranslateNow: () -> Unit,
    onClearInput: () -> Unit,
    onSelectSourceLang: (String) -> Unit,
    onSelectTargetLang: (String) -> Unit,
    onSwapLanguages: () -> Unit,
    onStartVoiceDictation: () -> Unit,
    onStopVoiceListening: () -> Unit,
    onClearVoiceError: () -> Unit,
    onSpeakSource: () -> Unit,
    onSpeakOutput: () -> Unit,
    onStopSpeaking: () -> Unit,
    onClearTtsWarning: () -> Unit,
    onToggleStar: () -> Unit,
    onDownloadMissingPacks: () -> Unit,
    onOpenOfflinePacks: () -> Unit,
    onOpenAccount: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var pickerTarget by remember { mutableStateOf<PickerTarget?>(null) }
    var swapRotationCount by remember { mutableStateOf(0) }
    val swapRotation by animateFloatAsState(
        targetValue = swapRotationCount * 180f,
        animationSpec = spring(stiffness = 380f),
        label = "swap_rotation"
    )
    var micPermissionRationale by remember { mutableStateOf(false) }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            micPermissionRationale = false
            onStartVoiceDictation()
        } else {
            micPermissionRationale = true
        }
    }

    val isListeningHere =
        voiceCaptureState is VoiceCaptureState.Listening &&
            voiceCaptureState.sessionTag == "translate_dictation"

    val sourceLanguage = remember(settings.sourceLangCode) {
        if (settings.sourceLangCode == UserPreferencesRepository.AUTO_DETECT_CODE) {
            null
        } else {
            LanguageCatalog.findByCode(settings.sourceLangCode)
        }
    }
    val targetLanguage = remember(settings.targetLangCode) {
        LanguageCatalog.findByCode(settings.targetLangCode)
    }

    val isPairOfflineReady = remember(
        settings.sourceLangCode,
        settings.targetLangCode,
        translateState.resolvedSourceCode,
        downloadedCodes
    ) {
        val targetReady = downloadedCodes.contains(settings.targetLangCode)
        val sourceCode = if (settings.sourceLangCode == UserPreferencesRepository.AUTO_DETECT_CODE) {
            translateState.resolvedSourceCode
        } else {
            settings.sourceLangCode
        }
        val sourceReady = sourceCode == null || downloadedCodes.contains(sourceCode)
        targetReady && sourceReady
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Sleek Hero Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "LinguaBridge",
                        style = MaterialTheme.typography.displayMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "On-device neural translator",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ModernStatusChip(
                        isOnline = connectivity.isOnline && !settings.offlineOnlyMode,
                        isPairOfflineReady = isPairOfflineReady,
                        onClick = onOpenOfflinePacks
                    )
                    UserAvatarButton(
                        user = currentUser,
                        onClick = onOpenAccount
                    )
                }
            }

            // Modern Capsule Language Switcher with Elevated Swap Medallion
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ModernLanguagePill(
                        label = sourceLanguage?.englishName ?: stringResource(R.string.auto_detect_label),
                        subLabel = sourceLanguage?.code?.uppercase() ?: "AUTO",
                        isOfflineReady = sourceLanguage?.let { downloadedCodes.contains(it.code) } ?: false,
                        isAutoDetect = sourceLanguage == null,
                        onClick = { pickerTarget = PickerTarget.SOURCE },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("source_language_button")
                    )

                    Spacer(modifier = Modifier.width(34.dp))

                    ModernLanguagePill(
                        label = targetLanguage?.englishName ?: settings.targetLangCode.uppercase(),
                        subLabel = targetLanguage?.code?.uppercase() ?: settings.targetLangCode.uppercase(),
                        isOfflineReady = downloadedCodes.contains(settings.targetLangCode),
                        isAutoDetect = false,
                        onClick = { pickerTarget = PickerTarget.TARGET },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("target_language_button")
                    )
                }

                Surface(
                    onClick = {
                        swapRotationCount += 1
                        onSwapLanguages()
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shadowElevation = 6.dp,
                    border = BorderStroke(3.dp, MaterialTheme.colorScheme.background),
                    modifier = Modifier
                        .size(48.dp)
                        .rotate(swapRotation)
                        .testTag("swap_languages_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.SwapHoriz,
                            contentDescription = stringResource(R.string.cd_swap_languages),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Notices
            AnimatedVisibility(visible = micPermissionRationale) {
                NoticeCard(
                    title = "Microphone access needed",
                    body = stringResource(R.string.mic_permission_needed),
                    actionLabel = stringResource(R.string.grant_permission),
                    onAction = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                    onDismiss = { micPermissionRationale = false }
                )
            }

            if (voiceCaptureState is VoiceCaptureState.Error) {
                NoticeCard(
                    title = "Voice input notice",
                    body = voiceCaptureState.message,
                    actionLabel = "Dismiss",
                    onAction = onClearVoiceError,
                    onDismiss = onClearVoiceError
                )
            }

            if (!ttsWarning.isNullOrBlank()) {
                NoticeCard(
                    title = "Voice playback unavailable",
                    body = ttsWarning,
                    actionLabel = "OK",
                    onAction = onClearTtsWarning,
                    onDismiss = onClearTtsWarning
                )
            }

            // Modern Bento Source Card
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                shadowElevation = if (isListeningHere) 6.dp else 2.dp,
                border = BorderStroke(
                    width = if (isListeningHere) 2.dp else 1.dp,
                    color = if (isListeningHere) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                    }
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp)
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
                            if (isListeningHere && voiceCaptureState is VoiceCaptureState.Listening) {
                                VoiceWaveformBars(
                                    rmsNormalized = voiceCaptureState.rmsNormalized,
                                    barColor = MaterialTheme.colorScheme.primary,
                                    maxHeight = 18.dp
                                )
                            }
                            val headerText = when {
                                isListeningHere -> "Listening..."
                                translateState.wasAutoDetected && translateState.resolvedSourceCode != null -> {
                                    val detectedName = LanguageCatalog
                                        .findByCode(translateState.resolvedSourceCode)?.englishName
                                        ?: translateState.resolvedSourceCode.uppercase()
                                    "Detected • $detectedName"
                                }
                                else -> sourceLanguage?.nativeName ?: "Any language"
                            }
                            Text(
                                text = headerText,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isListeningHere) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clipText = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                                    if (!clipText.isNullOrBlank()) {
                                        onSourceTextChanged(clipText)
                                    } else {
                                        onShowMessage("Clipboard is empty")
                                    }
                                },
                                modifier = Modifier.testTag("paste_source_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentPaste,
                                    contentDescription = "Paste text",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp)
                                )
                            }

                            if (translateState.sourceText.isNotEmpty()) {
                                IconButton(
                                    onClick = onClearInput,
                                    modifier = Modifier.testTag("clear_source_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = stringResource(R.string.cd_clear_text),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        val displayInput = if (isListeningHere &&
                            voiceCaptureState is VoiceCaptureState.Listening &&
                            voiceCaptureState.partialText.isNotBlank()
                        ) {
                            voiceCaptureState.partialText
                        } else {
                            translateState.sourceText
                        }

                        if (displayInput.isEmpty()) {
                            Text(
                                text = "Type or tap Speak to translate...",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            )
                        }
                        BasicTextField(
                            value = displayInput,
                            onValueChange = { if (!isListeningHere) onSourceTextChanged(it) },
                            textStyle = MaterialTheme.typography.headlineMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            minLines = 3,
                            maxLines = 7,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("source_text_input")
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = {
                                    if (isListeningHere) {
                                        onStopVoiceListening()
                                    } else {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            onStartVoiceDictation()
                                        } else {
                                            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    }
                                },
                                shape = CircleShape,
                                color = if (isListeningHere) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer
                                },
                                contentColor = if (isListeningHere) {
                                    MaterialTheme.colorScheme.onError
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                                modifier = Modifier.testTag("translate_mic_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isListeningHere) Icons.Default.Stop else Icons.Default.Mic,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (isListeningHere) "Stop" else "Speak",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }

                            if (translateState.sourceText.isNotBlank() &&
                                (sourceLanguage != null || translateState.resolvedSourceCode != null)
                            ) {
                                val isSpeakingSource =
                                    ttsState is TtsPlaybackState.Speaking &&
                                        ttsState.utteranceId == "translate_source"
                                IconButton(
                                    onClick = {
                                        if (isSpeakingSource) onStopSpeaking() else onSpeakSource()
                                    },
                                    modifier = Modifier.testTag("speak_source_button")
                                ) {
                                    Icon(
                                        imageVector = if (isSpeakingSource) {
                                            Icons.Default.Stop
                                        } else {
                                            Icons.AutoMirrored.Filled.VolumeUp
                                        },
                                        contentDescription = stringResource(R.string.cd_speak_source),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = onTranslateNow,
                            enabled = translateState.sourceText.isNotBlank() && !translateState.isTranslating,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.testTag("translate_submit_button")
                        ) {
                            if (translateState.isTranslating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Working")
                            } else {
                                Text("Translate")
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Missing Offline Packs Banner
            AnimatedVisibility(visible = translateState.missingPackCodes.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Download,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = translateState.errorMessage
                                    ?: "Offline language pack download required.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onDownloadMissingPacks,
                                enabled = connectivity.isOnline && !translateState.isTranslating,
                                shape = CircleShape,
                                modifier = Modifier.testTag("download_missing_packs_button")
                            ) {
                                Text("Download (~30 MB)")
                            }
                            OutlinedButton(
                                onClick = onOpenOfflinePacks,
                                shape = CircleShape
                            ) {
                                Text("Manage Packs")
                            }
                        }
                    }
                }
            }

            // Error Banner
            AnimatedVisibility(
                visible = translateState.errorMessage != null && translateState.missingPackCodes.isEmpty()
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = translateState.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            // Modern Gradient Translation Output Card
            AnimatedVisibility(
                visible = translateState.translatedText.isNotBlank(),
                enter = fadeIn() + slideInVertically { it / 5 },
                exit = fadeOut()
            ) {
                val isSpeakingOutput =
                    ttsState is TtsPlaybackState.Speaking &&
                        ttsState.utteranceId == "translate_output"

                val cardGradient = Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
                    )
                )

                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = Color.Transparent,
                    border = BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(cardGradient)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${targetLanguage?.englishName ?: settings.targetLangCode} • ${targetLanguage?.nativeName.orEmpty()}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = "NEURAL OFFLINE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Text(
                            text = translateState.translatedText,
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.testTag("translated_output_text")
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                                ) {
                                    IconButton(
                                        onClick = {
                                            if (isSpeakingOutput) onStopSpeaking() else onSpeakOutput()
                                        },
                                        modifier = Modifier.testTag("speak_translation_button")
                                    ) {
                                        Icon(
                                            imageVector = if (isSpeakingOutput) {
                                                Icons.Default.Stop
                                            } else {
                                                Icons.AutoMirrored.Filled.VolumeUp
                                            },
                                            contentDescription = stringResource(R.string.cd_speak_translation),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(
                                            Context.CLIPBOARD_SERVICE
                                        ) as ClipboardManager
                                        clipboard.setPrimaryClip(
                                            ClipData.newPlainText(
                                                "Translation",
                                                translateState.translatedText
                                            )
                                        )
                                        onShowMessage("Translation copied")
                                    },
                                    modifier = Modifier.testTag("copy_translation_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = stringResource(R.string.cd_copy_translation),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, translateState.translatedText)
                                        }
                                        context.startActivity(
                                            Intent.createChooser(sendIntent, "Share translation")
                                        )
                                    },
                                    modifier = Modifier.testTag("share_translation_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Share,
                                        contentDescription = stringResource(R.string.cd_share_translation),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            IconButton(
                                onClick = onToggleStar,
                                modifier = Modifier.testTag("star_translation_button")
                            ) {
                                Icon(
                                    imageVector = if (translateState.isCurrentStarred) {
                                        Icons.Default.Bookmark
                                    } else {
                                        Icons.Default.BookmarkBorder
                                    },
                                    contentDescription = stringResource(R.string.cd_save_phrase),
                                    tint = if (translateState.isCurrentStarred) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Sleek Editorial Bento Empty State
            if (translateState.sourceText.isBlank() && translateState.translatedText.isBlank()) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_editorial_globe_1797782660113),
                                contentDescription = stringResource(R.string.cd_editorial_illustration),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                                            )
                                        )
                                    )
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp)
                                .padding(bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Instant translation, anywhere",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Use 59 on-device offline language packs or switch to Converse for face-to-face mother-tongue voice translation.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (downloadedCodes.size < 2) {
                                TextButton(onClick = onOpenOfflinePacks) {
                                    Text("Get Offline Packs")
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }

    pickerTarget?.let { target ->
        LanguagePickerSheet(
            title = if (target == PickerTarget.SOURCE) "Translate from" else "Translate to",
            selectedCode = if (target == PickerTarget.SOURCE) {
                settings.sourceLangCode
            } else {
                settings.targetLangCode
            },
            allowAutoDetect = target == PickerTarget.SOURCE,
            downloadedCodes = downloadedCodes,
            onSelect = { code ->
                if (target == PickerTarget.SOURCE) {
                    onSelectSourceLang(code)
                } else {
                    onSelectTargetLang(code)
                }
            },
            onDismiss = { pickerTarget = null }
        )
    }
}

@Composable
private fun ModernLanguagePill(
    label: String,
    subLabel: String,
    isOfflineReady: Boolean,
    isAutoDetect: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = subLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (isAutoDetect) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(12.dp)
                        )
                    } else if (isOfflineReady) {
                        Icon(
                            imageVector = Icons.Default.CloudDone,
                            contentDescription = stringResource(R.string.offline_ready),
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun ModernStatusChip(
    isOnline: Boolean,
    isPairOfflineReady: Boolean,
    onClick: () -> Unit
) {
    val dotColor = when {
        isPairOfflineReady -> MaterialTheme.colorScheme.secondary
        isOnline -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.tertiary
    }
    val label = when {
        isPairOfflineReady -> stringResource(R.string.offline_ready)
        isOnline -> "Online"
        else -> stringResource(R.string.pack_needed)
    }

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag("status_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun NoticeCard(
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(onClick = onAction) {
                Text(actionLabel)
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Default.Clear,
                    contentDescription = "Dismiss",
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
