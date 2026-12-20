package com.example

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.remote.GoogleAuthHelper
import com.example.data.remote.authStateFlow
import com.example.ui.LinguaViewModel
import com.example.ui.auth.AccountSheet
import com.example.ui.auth.AuthScreen
import com.example.ui.screens.ConverseScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.OfflinePacksScreen
import com.example.ui.screens.TranslateScreen
import com.example.ui.theme.LinguaBridgeTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

const val ROUTE_TRANSLATE = "translate"
const val ROUTE_CONVERSE = "converse"
const val ROUTE_PACKS = "packs"
const val ROUTE_HISTORY = "history"

private data class NavDestination(
    val route: String,
    val labelResId: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val destinations = listOf(
    NavDestination(
        route = ROUTE_TRANSLATE,
        labelResId = R.string.nav_translate,
        selectedIcon = Icons.Filled.Translate,
        unselectedIcon = Icons.Outlined.Translate,
        testTag = "nav_tab_translate"
    ),
    NavDestination(
        route = ROUTE_CONVERSE,
        labelResId = R.string.nav_converse,
        selectedIcon = Icons.Filled.RecordVoiceOver,
        unselectedIcon = Icons.Outlined.RecordVoiceOver,
        testTag = "nav_tab_converse"
    ),
    NavDestination(
        route = ROUTE_PACKS,
        labelResId = R.string.nav_packs,
        selectedIcon = Icons.Filled.CloudDownload,
        unselectedIcon = Icons.Outlined.CloudDownload,
        testTag = "nav_tab_packs"
    ),
    NavDestination(
        route = ROUTE_HISTORY,
        labelResId = R.string.nav_history,
        selectedIcon = Icons.Filled.Bookmark,
        unselectedIcon = Icons.Outlined.BookmarkBorder,
        testTag = "nav_tab_history"
    )
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LinguaBridgeTheme {
                AppNavigation()
            }
        }
    }
}

@Composable
fun AppNavigation() {
    val context = LocalContext.current
    val authFlow = remember { Firebase.auth.authStateFlow() }
    val currentUser by authFlow.collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    LaunchedEffect(Unit) {
        if (Firebase.auth.currentUser == null) {
            GoogleAuthHelper.attemptAutoSignIn(context)
        }
    }

    val signedInUser = currentUser
    if (signedInUser == null) {
        AuthScreen()
    } else {
        key(signedInUser.uid) {
            LinguaBridgeApp(currentUser = signedInUser)
        }
    }
}

@Composable
fun LinguaBridgeApp(
    currentUser: FirebaseUser
) {
    val context = LocalContext.current
    val application = context.applicationContext as Application
    val viewModel: LinguaViewModel = viewModel(
        key = currentUser.uid,
        factory = LinguaViewModel.provideFactory(application, currentUser)
    )

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: ROUTE_TRANSLATE
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showAccountSheet by remember { mutableStateOf(false) }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connectivity by viewModel.connectivity.collectAsStateWithLifecycle()
    val downloadedCodes by viewModel.downloadedCodes.collectAsStateWithLifecycle()
    val packItems by viewModel.packItems.collectAsStateWithLifecycle()
    val historyItems by viewModel.historyItems.collectAsStateWithLifecycle()
    val starredItems by viewModel.starredItems.collectAsStateWithLifecycle()
    val translateState by viewModel.translateState.collectAsStateWithLifecycle()
    val converseState by viewModel.converseState.collectAsStateWithLifecycle()
    val voiceCaptureState by viewModel.voiceCaptureState.collectAsStateWithLifecycle()
    val ttsState by viewModel.ttsState.collectAsStateWithLifecycle()
    val ttsWarning by viewModel.ttsWarning.collectAsStateWithLifecycle()
    val packStatusMessage by viewModel.packStatusMessage.collectAsStateWithLifecycle()

    val navigateTo: (String) -> Unit = { route ->
        if (route != currentRoute) {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val showMessage: (String) -> Unit = { msg ->
        scope.launch {
            snackbarHostState.showSnackbar(msg)
        }
    }

    val primaryGlow = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
    val secondaryGlow = MaterialTheme.colorScheme.secondary.copy(alpha = 0.08f)
    val bgBase = MaterialTheme.colorScheme.background

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBase)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(primaryGlow, Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.08f),
                        radius = size.width * 0.72f
                    ),
                    radius = size.width * 0.72f,
                    center = Offset(size.width * 0.88f, size.height * 0.08f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(secondaryGlow, Color.Transparent),
                        center = Offset(size.width * 0.12f, size.height * 0.75f),
                        radius = size.width * 0.65f
                    ),
                    radius = size.width * 0.65f,
                    center = Offset(size.width * 0.12f, size.height * 0.75f)
                )
            }
    ) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavigationRail) {
                    FloatingModernDock(
                        currentRoute = currentRoute,
                        downloadedCount = downloadedCodes.size,
                        onSelectRoute = navigateTo
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.weight(0.15f))
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    NavIconWithBadge(
                                        dest = dest,
                                        selected = selected,
                                        downloadedCount = downloadedCodes.size
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(dest.labelResId),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_TRANSLATE,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(ROUTE_TRANSLATE) {
                        TranslateScreen(
                            currentUser = currentUser,
                            settings = settings,
                            connectivity = connectivity,
                            downloadedCodes = downloadedCodes,
                            translateState = translateState,
                            voiceCaptureState = voiceCaptureState,
                            ttsState = ttsState,
                            ttsWarning = ttsWarning,
                            onSourceTextChanged = viewModel::onSourceTextChanged,
                            onTranslateNow = viewModel::translateNow,
                            onClearInput = viewModel::clearTranslateInput,
                            onSelectSourceLang = viewModel::setTranslateSourceLanguage,
                            onSelectTargetLang = viewModel::setTranslateTargetLanguage,
                            onSwapLanguages = viewModel::swapTranslateLanguages,
                            onStartVoiceDictation = viewModel::startTranslateVoiceDictation,
                            onStopVoiceListening = viewModel::stopVoiceListening,
                            onClearVoiceError = viewModel::clearVoiceError,
                            onSpeakSource = viewModel::speakTranslateSource,
                            onSpeakOutput = viewModel::speakTranslateOutput,
                            onStopSpeaking = viewModel::stopSpeaking,
                            onClearTtsWarning = viewModel::clearTtsWarning,
                            onToggleStar = viewModel::toggleStarCurrentTranslation,
                            onDownloadMissingPacks = viewModel::downloadMissingTranslatePacks,
                            onOpenOfflinePacks = { navigateTo(ROUTE_PACKS) },
                            onOpenAccount = { showAccountSheet = true },
                            onShowMessage = showMessage
                        )
                    }

                    composable(ROUTE_CONVERSE) {
                        ConverseScreen(
                            settings = settings,
                            connectivity = connectivity,
                            downloadedCodes = downloadedCodes,
                            converseState = converseState,
                            voiceCaptureState = voiceCaptureState,
                            ttsState = ttsState,
                            ttsWarning = ttsWarning,
                            onToggleFlip = viewModel::toggleTopPanelFlip,
                            onSelectLanguage = viewModel::setConverseLanguage,
                            onSwapLanguages = viewModel::swapConverseLanguages,
                            onStartListening = viewModel::startConverseListening,
                            onStopListening = viewModel::stopVoiceListening,
                            onSubmitTextTurn = viewModel::submitConverseTextTurn,
                            onSpeakTurn = viewModel::speakConversationTurn,
                            onStopSpeaking = viewModel::stopSpeaking,
                            onClearVoiceError = viewModel::clearVoiceError,
                            onClearTtsWarning = viewModel::clearTtsWarning,
                            onToggleAutoSpeak = viewModel::toggleAutoSpeak,
                            onCycleSpeechRate = viewModel::setSpeechRate,
                            onClearConversation = viewModel::clearConversation,
                            onDownloadMissingPacks = viewModel::downloadMissingConversePacks
                        )
                    }

                    composable(ROUTE_PACKS) {
                        OfflinePacksScreen(
                            packs = packItems,
                            settings = settings,
                            connectivity = connectivity,
                            statusMessage = packStatusMessage,
                            onDownloadPack = viewModel::downloadLanguagePack,
                            onDeletePack = viewModel::deleteLanguagePack,
                            onToggleOfflineOnly = viewModel::toggleOfflineOnlyMode,
                            onToggleWifiOnly = viewModel::toggleWifiOnlyDownloads,
                            onDismissStatusMessage = viewModel::clearPackStatusMessage
                        )
                    }

                    composable(ROUTE_HISTORY) {
                        HistoryScreen(
                            allItems = historyItems,
                            starredItems = starredItems,
                            userEmail = currentUser.email,
                            ttsState = ttsState,
                            onToggleStar = viewModel::toggleHistoryStar,
                            onSpeakItem = viewModel::speakHistoryItem,
                            onStopSpeaking = viewModel::stopSpeaking,
                            onOpenInTranslator = { item ->
                                viewModel.loadHistoryItemIntoTranslator(item)
                                navigateTo(ROUTE_TRANSLATE)
                            },
                            onDeleteItem = viewModel::deleteHistoryItem,
                            onClearUnstarred = viewModel::clearUnstarredHistory,
                            onShowMessage = showMessage
                        )
                    }
                }
            }
        }
    }

    if (showAccountSheet) {
        AccountSheet(
            user = currentUser,
            savedCount = historyItems.size,
            starredCount = starredItems.size,
            downloadedPacksCount = downloadedCodes.size,
            onSignOut = {
                showAccountSheet = false
                viewModel.prepareForSignOut()
                scope.launch {
                    GoogleAuthHelper.signOut(context)
                }
            },
            onDismiss = { showAccountSheet = false }
        )
    }
}

@Composable
private fun FloatingModernDock(
    currentRoute: String,
    downloadedCount: Int,
    onSelectRoute: (String) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            tonalElevation = 6.dp,
            shadowElevation = 10.dp,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
            ),
            modifier = Modifier.widthIn(max = 520.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                destinations.forEach { dest ->
                    val selected = currentRoute == dest.route
                    val pillColor by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.Transparent
                        },
                        animationSpec = spring(stiffness = 420f),
                        label = "dock_pill_color"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = spring(stiffness = 420f),
                        label = "dock_content_color"
                    )

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(pillColor)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(bounded = true),
                                onClick = { onSelectRoute(dest.route) }
                            )
                            .padding(horizontal = 8.dp, vertical = 11.dp)
                            .testTag(dest.testTag),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NavIconWithBadge(
                            dest = dest,
                            selected = selected,
                            downloadedCount = downloadedCount,
                            tint = contentColor
                        )
                        if (selected) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(dest.labelResId),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = contentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NavIconWithBadge(
    dest: NavDestination,
    selected: Boolean,
    downloadedCount: Int,
    tint: Color = Color.Unspecified
) {
    val icon = if (selected) dest.selectedIcon else dest.unselectedIcon
    val iconModifier = Modifier.size(20.dp)
    if (dest.route == ROUTE_PACKS && downloadedCount > 0 && !selected) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ) {
                    Text(downloadedCount.toString())
                }
            }
        ) {
            Icon(
                imageVector = icon,
                contentDescription = stringResource(dest.labelResId),
                tint = if (tint == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else tint,
                modifier = iconModifier
            )
        }
    } else {
        Icon(
            imageVector = icon,
            contentDescription = stringResource(dest.labelResId),
            tint = if (tint == Color.Unspecified) {
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                tint
            },
            modifier = iconModifier
        )
    }
}
