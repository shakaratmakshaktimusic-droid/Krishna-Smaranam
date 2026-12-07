package com.example

import android.Manifest
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.companion.CompanionQuickSettingsTileService
import com.example.ui.FreedomViewModel
import com.example.ui.screens.BlocklistsScreen
import com.example.ui.screens.SessionsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TodayScreen
import com.example.ui.screens.YouTubeStudyManagerView
import com.example.ui.screens.companion.CompanionAgenticOsScreen
import com.example.ui.screens.companion.CompanionOsCallbacks
import com.example.ui.theme.BackdropMood
import com.example.ui.theme.ForestGlassBackdrop
import com.example.ui.theme.FreedomGlass
import com.example.ui.theme.FreedomMotion
import com.example.ui.theme.FreedomTheme
import com.example.ui.theme.rememberFreedomHaptics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

private enum class FreedomTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    TODAY("Today", Icons.Rounded.WbSunny, Icons.Outlined.WbSunny, "nav_today"),
    COMPANION("Companion", Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_companion"),
    SESSIONS("Sessions", Icons.Rounded.Flag, Icons.Outlined.Flag, "nav_sessions"),
    BLOCKLISTS("Blocklists", Icons.Rounded.Shield, Icons.Outlined.Shield, "nav_blocklists"),
    SETTINGS("Settings", Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
}

private val DockShape = RoundedCornerShape(26.dp)
private val DockCapsuleShape = RoundedCornerShape(20.dp)

class MainActivity : ComponentActivity() {

    private val viewModel: FreedomViewModel by viewModels()
    private val pendingNavigationIntent = MutableStateFlow<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // CRITICAL: Initialize Firebase App Check BEFORE setContent or any ViewModel / Firebase AI access.
        com.example.companion.configureAppCheck(this, intent)
        pendingNavigationIntent.value = intent
        enableEdgeToEdge()
        setContent {
            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            FreedomTheme(themeMode = themeMode) {
                FreedomAppRoot(
                    viewModel = viewModel,
                    pendingIntentFlow = pendingNavigationIntent,
                    onConsumeIntent = { pendingNavigationIntent.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingNavigationIntent.value = intent
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
        viewModel.refreshDailyVerseIfNeeded()
        viewModel.refreshDailySadhanaIfNewDay()
        viewModel.refreshCompanionPulse()
    }

    companion object {
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val EXTRA_START_SEVA_FOCUS = "extra_start_seva_focus"
    }
}

@Composable
private fun FreedomAppRoot(
    viewModel: FreedomViewModel,
    pendingIntentFlow: MutableStateFlow<Intent?>,
    onConsumeIntent: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val companionOsState by viewModel.companionOsUiState.collectAsStateWithLifecycle()
    val companionMemories by viewModel.companionMemories.collectAsStateWithLifecycle()
    val pendingIntent by pendingIntentFlow.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var currentTab by rememberSaveable { mutableStateOf(FreedomTab.TODAY) }
    var openBlockingSettingsDirectly by remember { mutableStateOf(false) }
    var showContentProtection by rememberSaveable { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissions()
        viewModel.refreshCompanionPulse()
        if (granted) {
            viewModel.startCompanionVoiceListening()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Microphone permission denied — you can still type commands anytime.")
            }
        }
    }

    LaunchedEffect(pendingIntent) {
        val intent = pendingIntent ?: return@LaunchedEffect
        val openTab = intent.getStringExtra(MainActivity.EXTRA_OPEN_TAB)
        val startSeva = intent.getBooleanExtra(MainActivity.EXTRA_START_SEVA_FOCUS, false)
        if (openTab.equals("COMPANION", ignoreCase = true)) {
            showContentProtection = false
            currentTab = FreedomTab.COMPANION
        }
        if (startSeva) {
            showContentProtection = false
            currentTab = FreedomTab.COMPANION
            viewModel.startPracticalSevaFocus(30)
        }
        onConsumeIntent()
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    DisposableEffect(currentTab) {
        viewModel.setCompanionConversationActive(currentTab == FreedomTab.COMPANION)
        onDispose {
            if (currentTab == FreedomTab.COMPANION) {
                viewModel.setCompanionConversationActive(false)
            }
        }
    }

    val companionCallbacks = remember(viewModel, context) {
        CompanionOsCallbacks(
            onSubmitCommand = { viewModel.sendCompanionMessage(it) },
            onStartListening = {
                if (viewModel.hasCompanionMicPermission()) {
                    viewModel.startCompanionVoiceListening()
                } else {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            onStopListening = { viewModel.stopCompanionVoiceListening() },
            onPauseSpeaking = { viewModel.pauseCompanionSpeaking() },
            onResumeSpeaking = { viewModel.resumeCompanionSpeaking() },
            onStopSpeaking = { viewModel.stopCompanionSpeaking() },
            onToggleLiveVoice = {
                if (viewModel.hasCompanionMicPermission()) {
                    viewModel.toggleGeminiLiveVoice()
                } else {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            onSelectVoicePersona = { viewModel.selectCompanionVoicePersona(it) },
            onSetVoiceSpokenEnabled = { viewModel.setCompanionVoiceSpokenEnabled(it) },
            onSetLocalVoiceTuning = { rate, pitch -> viewModel.setLocalVoiceTuning(rate, pitch) },
            onStartPracticalSeva = { minutes -> viewModel.startPracticalSevaFocus(minutes) },
            onRefreshDarshanVisual = { viewModel.refreshDarshanVisual() },
            onApproveAgentStep = { viewModel.approveAgentStep() },
            onCancelAgentTask = { viewModel.cancelAgentTask() },
            onRetryAgentStep = { viewModel.retryAgentStep(it) },
            onOpenManualFallback = { viewModel.openAgentManualFallback(it) },
            onDismissAgentPlan = { viewModel.dismissAgentPlan() },
            onExecuteProposal = { proposal ->
                viewModel.executeApprovedCompanionAction(
                    action = proposal,
                    onOpenYouTubeStudy = { showContentProtection = true }
                )
            },
            onSaveMemory = { id, cat, title, content, pinned ->
                viewModel.saveCompanionMemory(id, cat, title, content, pinned)
            },
            onToggleMemoryPin = { viewModel.toggleCompanionMemoryPin(it) },
            onDeleteMemory = { viewModel.deleteCompanionMemory(it) },
            onExportMemories = {
                scope.launch {
                    val exportText = viewModel.buildCompanionMemoryExportText()
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Smaranam Local Companion Export")
                        putExtra(Intent.EXTRA_TEXT, exportText)
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(shareIntent, "Export Local Smaranam Memory"))
                    }
                }
            },
            onClearConversationHistory = { viewModel.clearCompanionConversationHistory() },
            onSetBehavioralLearningEnabled = { viewModel.setBehavioralLearningEnabled(it) },
            onClearLearnedRhythm = { viewModel.clearLearnedBehavioralRhythm() },
            onSetReasoningMode = { viewModel.setCompanionReasoningMode(it) },
            onSetDeviceProfileOverride = { viewModel.setDevicePerformanceProfileOverride(it) },
            onImportLocalModelUri = { uri, name -> viewModel.importLocalModelUri(uri, name) },
            onUnloadLocalModel = { viewModel.unloadLocalModel() },
            onRemoveLocalModel = { viewModel.removeLocalModel() },
            onUpdateAutoInvokeConfig = { viewModel.updateAutoInvokeConfig(it) },
            onMuteAutoInvokeTwoHours = { viewModel.muteAutoInvokeTwoHours() },
            onSetPreLoadPolicy = { viewModel.setPreLoadNetworkPolicy(it) },
            onSetGoogleAppTabGuard = { viewModel.setGoogleAppTabGuardEnabled(it) },
            onSetDevotionalVisualsOnline = { viewModel.setDevotionalVisualsOnlineEnabled(it) },
            onRequestAddQuickSettingsTile = {
                CompanionQuickSettingsTileService.requestAddTileToQuickSettings(context) { resultNote ->
                    scope.launch {
                        snackbarHostState.showSnackbar(resultNote)
                    }
                }
            },
            onOpenSystemSettingsAction = { action ->
                runCatching {
                    context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure {
                    scope.launch {
                        snackbarHostState.showSnackbar("Could not open that system settings screen on this device.")
                    }
                }
            },
            onRequestMicPermission = {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        )
    }

    val mood = when {
        uiState.isStrictModeActive -> BackdropMood.LOCKED
        uiState.isSessionActive -> BackdropMood.ACTIVE
        else -> BackdropMood.CALM
    }

    ForestGlassBackdrop(mood = mood) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!showContentProtection) {
                    FreedomBottomNavBar(
                        currentTab = currentTab,
                        onSelectTab = { currentTab = it }
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(innerPadding)
            ) {
                if (showContentProtection) {
                    YouTubeStudyManagerView(
                        uiState = uiState,
                        channelLookupFlow = viewModel.channelLookupState,
                        subscriptionSyncFlow = viewModel.subscriptionSyncState,
                        onToggleStudyMode = { viewModel.setYouTubeStudyModeEnabled(it) },
                        onToggleAllowShorts = { viewModel.setYouTubeAllowShorts(it) },
                        onToggleAllowLive = { viewModel.setYouTubeAllowLive(it) },
                        onToggleAutoSyncSubscriptions = { viewModel.setYouTubeAutoSyncSubscriptions(it) },
                        onStartGuidedSubscriptionScan = { viewModel.startGuidedSubscriptionScan() },
                        onStopGuidedSubscriptionScan = { viewModel.stopGuidedSubscriptionScan() },
                        onImportSubscriptionsCsv = { viewModel.importSubscriptionsCsvFromUri(it) },
                        onSaveApiKey = { viewModel.saveYouTubeDataApiKey(it) },
                        onLookupChannel = { viewModel.lookupYouTubeChannel(it) },
                        onVerifyManualChannelId = { viewModel.verifyManualYouTubeChannelId(it) },
                        onSelectSearchCandidate = { viewModel.selectSearchCandidateForConfirmation(it) },
                        onConfirmApproveChannel = { viewModel.confirmApproveYouTubeChannel(it) },
                        onRemoveApprovedChannel = { viewModel.removeApprovedYouTubeChannel(it) },
                        onResetLookup = { viewModel.resetChannelLookup() },
                        onBack = {
                            viewModel.resetChannelLookup()
                            showContentProtection = false
                        }
                    )
                } else {
                    // Smooth, critically-damped directional tab transitions (zero rubbery bounce)
                    AnimatedContent(
                        targetState = currentTab,
                        transitionSpec = {
                            val movingRight = targetState.ordinal >= initialState.ordinal
                            val enterOffset: (Int) -> Int = { fullWidth ->
                                if (movingRight) fullWidth / 14 else -fullWidth / 14
                            }
                            val exitOffset: (Int) -> Int = { fullWidth ->
                                if (movingRight) -fullWidth / 18 else fullWidth / 18
                            }
                            (slideInHorizontally(
                                animationSpec = FreedomMotion.SlideOffsetSpec,
                                initialOffsetX = enterOffset
                            ) + fadeIn(animationSpec = FreedomMotion.FastFadeIn)) togetherWith (slideOutHorizontally(
                                animationSpec = FreedomMotion.SlideOffsetSpec,
                                targetOffsetX = exitOffset
                            ) + fadeOut(animationSpec = FreedomMotion.FastFadeOut))
                        },
                        label = "freedom_main_tabs"
                    ) { tab ->
                        when (tab) {
                            FreedomTab.TODAY -> TodayScreen(
                                uiState = uiState,
                                remainingMillisFlow = viewModel.remainingMillis,
                                dailyOfferingFlow = viewModel.dailyOfferingText,
                                currentVerseFlow = viewModel.currentVerse,
                                selectedScriptureFlow = viewModel.selectedScripture,
                                isFetchingVerseFlow = viewModel.isFetchingVerse,
                                dailySadhanaFlow = viewModel.dailySadhanaItems,
                                onUpdateDailyOffering = { viewModel.updateDailyOffering(it) },
                                onNextVerse = { viewModel.nextDevotionalVerse() },
                                onSelectScripture = { viewModel.selectScripture(it) },
                                onToggleSadhana = { viewModel.toggleSadhanaItem(it) },
                                onAddSadhana = { viewModel.addSadhanaItem(it) },
                                onRemoveSadhana = { viewModel.removeSadhanaItem(it) },
                                onStartSessionClick = { currentTab = FreedomTab.SESSIONS },
                                onOpenBlocklists = { currentTab = FreedomTab.BLOCKLISTS },
                                onStopSession = { viewModel.stopActiveSession() },
                                onExtendSession = { viewModel.extendActiveSession(it) },
                                onToggleSchedule = { sched, enabled -> viewModel.toggleSchedule(sched, enabled) },
                                onOpenSettingsPermissions = {
                                    openBlockingSettingsDirectly = true
                                    currentTab = FreedomTab.SETTINGS
                                },
                                onOpenContentProtection = { showContentProtection = true },
                                companionPulseFlow = viewModel.companionPulse,
                                onOpenCompanion = { currentTab = FreedomTab.COMPANION },
                                onCompanionFeedback = { helpful, kind ->
                                    viewModel.recordCompanionFeedback(helpful, kind)
                                },
                                onApproveCompanionAction = { action ->
                                    viewModel.executeApprovedCompanionAction(
                                        action = action,
                                        onOpenResearch = { currentTab = FreedomTab.COMPANION },
                                        onOpenYouTubeStudy = { showContentProtection = true }
                                    )
                                }
                            )

                            FreedomTab.COMPANION -> CompanionAgenticOsScreen(
                                uiState = companionOsState,
                                callbacks = companionCallbacks,
                                contentPadding = PaddingValues(bottom = 16.dp)
                            )

                            FreedomTab.SESSIONS -> SessionsScreen(
                                uiState = uiState,
                                onStartSessionNow = { label, blocklistId, minutes, strict ->
                                    viewModel.startSessionNow(label, blocklistId, minutes, strict)
                                    currentTab = FreedomTab.TODAY
                                },
                                onScheduleLater = { name, blocklistId, startMs, endMs, strict ->
                                    viewModel.scheduleSessionLater(name, blocklistId, startMs, endMs, strict)
                                },
                                onSaveRecurring = { viewModel.saveRecurringSchedule(it) },
                                onToggleSchedule = { sched, enabled -> viewModel.toggleSchedule(sched, enabled) },
                                onDeleteSchedule = { viewModel.deleteSchedule(it) },
                                onNavigateToBlocklists = { currentTab = FreedomTab.BLOCKLISTS }
                            )

                            FreedomTab.BLOCKLISTS -> BlocklistsScreen(
                                uiState = uiState,
                                onSaveBlocklist = { id, name, fullBrowsing, cats, apps, onSuccess ->
                                    viewModel.saveBlocklistProfile(id, name, fullBrowsing, cats, apps, onSuccess)
                                },
                                onDeleteBlocklist = { viewModel.deleteBlocklistProfile(it) },
                                onAddAllowedWebsite = { viewModel.addAllowedWebsite(it) },
                                onRemoveAllowedWebsite = { viewModel.removeAllowedWebsite(it) },
                                onAddCustomBlockedWebsite = { viewModel.addCustomBlockedWebsite(it) },
                                onRemoveCustomBlockedWebsite = { viewModel.removeCustomBlockedWebsite(it) },
                                onOpenContentProtection = { showContentProtection = true }
                            )

                            FreedomTab.SETTINGS -> SettingsScreen(
                                uiState = uiState,
                                permissionChecker = viewModel.permissionChecker,
                                visualStatsFlow = viewModel.visualRuntimeStats,
                                mediaProjectionBurstActiveFlow = viewModel.mediaProjectionBurstActive,
                                openBlockingDirectly = openBlockingSettingsDirectly,
                                onConsumeOpenBlockingDirectly = { openBlockingSettingsDirectly = false },
                                onRefreshPermissions = { viewModel.refreshPermissions() },
                                onSetThemeMode = { viewModel.setThemeMode(it) },
                                onSetLockedModeDefault = { viewModel.setLockedModeDefault(it) },
                                onSetDndEnabled = { viewModel.setDndEnabled(it) },
                                onSetDndMode = { viewModel.setDndMode(it) },
                                onSetHideNotifications = { viewModel.setHideBlockedNotifications(it) },
                                onSetStrictRomanticKissing = { viewModel.setStrictRomanticKissingEnabled(it) },
                                onSetAutoDetectUnknownSites = { viewModel.setAutoDetectUnknownSites(it) },
                                onSetFilterFrequency = { viewModel.setFilterUpdateFrequency(it) },
                                onUpdateFiltersNow = { viewModel.updateFilterListsNow() },
                                companionMemoryCount = companionMemories.size,
                                onOpenCompanionSettings = { currentTab = FreedomTab.COMPANION }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Floating frosted glass 5-tab bottom dock with GPU-translated sliding active capsule
 * (zero layout invalidations during tab switches).
 */
@Composable
private fun FreedomBottomNavBar(
    currentTab: FreedomTab,
    onSelectTab: (FreedomTab) -> Unit
) {
    val g = FreedomGlass.colors
    val haptics = rememberFreedomHaptics()
    val tabs = FreedomTab.entries
    val selectedIdx = currentTab.ordinal
    val density = LocalDensity.current

    val rimBorder = remember(g.isDark, g.glassBorder) {
        BorderStroke(
            width = 1.dp,
            brush = Brush.verticalGradient(
                colors = listOf(
                    if (g.isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.96f),
                    g.glassBorder
                )
            )
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Surface(
            shape = DockShape,
            color = g.navSurface,
            shadowElevation = if (g.isDark) 4.dp else 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .clip(DockShape)
                .border(rimBorder, DockShape)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
            ) {
                val tabWidth = maxWidth / tabs.size
                val tabWidthPx = with(density) { tabWidth.toPx() }
                val animatedIndex by animateFloatAsState(
                    targetValue = selectedIdx.toFloat(),
                    animationSpec = FreedomMotion.CrispFloatSpec,
                    label = "dock_active_capsule"
                )

                // GPU-only sliding Vrindavan golden-twilight capsule under the active tab
                Box(
                    modifier = Modifier
                        .width(tabWidth)
                        .fillMaxHeight()
                        .graphicsLayer {
                            translationX = animatedIndex * tabWidthPx
                        }
                        .clip(DockCapsuleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    g.devotionalGold.copy(alpha = if (g.isDark) 0.28f else 0.16f),
                                    g.lotusRose.copy(alpha = if (g.isDark) 0.16f else 0.10f)
                                )
                            )
                        )
                        .border(
                            1.dp,
                            g.devotionalGold.copy(alpha = if (g.isDark) 0.36f else 0.26f),
                            DockCapsuleShape
                        )
                )

                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabs.forEach { tab ->
                        val selected = tab == currentTab
                        val interactionSource = remember { MutableInteractionSource() }
                        val iconScale by animateFloatAsState(
                            targetValue = if (selected) 1.08f else 1f,
                            animationSpec = tween(durationMillis = 180),
                            label = "dock_icon_scale"
                        )
                        val contentColor by animateColorAsState(
                            targetValue = if (selected) g.primaryAccent else g.textSecondary,
                            animationSpec = tween(durationMillis = 150),
                            label = "dock_tint"
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(DockCapsuleShape)
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null
                                ) {
                                    if (!selected) {
                                        haptics.tap()
                                        onSelectTab(tab)
                                    }
                                }
                                .testTag(tab.tag),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label,
                                tint = contentColor,
                                modifier = Modifier
                                    .size(21.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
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
