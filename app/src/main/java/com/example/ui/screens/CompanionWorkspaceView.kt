package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.companion.CompanionActionProposal
import com.example.companion.CompanionAutonomyConfig
import com.example.companion.CompanionInterventionKind
import com.example.companion.CompanionMemoryRepository
import com.example.companion.CompanionPulse
import com.example.companion.CompanionTurn
import com.example.companion.CompanionVoicePersona
import com.example.companion.GovernanceTier
import com.example.companion.LiveCaptionState
import com.example.companion.LiveVoiceSessionState
import com.example.companion.MemoryCategory
import com.example.companion.ReasoningBackendMode
import com.example.companion.ResearchReport
import com.example.companion.SituationalSpiritualWisdomEngine
import com.example.companion.SpecialistHealth
import com.example.companion.SystemIntegrityDiagnostics
import com.example.data.local.CompanionMemoryEntity
import com.example.ui.theme.DevotionalArtworkBanner
import com.example.ui.theme.DevotionalGoldDark
import com.example.ui.theme.FreedomGlass
import com.example.ui.theme.FreedomSwitch
import com.example.ui.theme.GlassCard
import com.example.ui.theme.GlassDivider
import com.example.ui.theme.GlassPillButton
import com.example.ui.theme.GlassSegmentedControl
import com.example.ui.theme.LoraFontFamily
import com.example.ui.theme.ShieldActiveDark
import kotlinx.coroutines.flow.StateFlow

enum class CompanionWorkspaceTab(val index: Int, val label: String) {
    GROWTH(0, "Growth"),
    RESEARCH(1, "Research"),
    MEMORY(2, "Memory")
}

/**
 * Integrated Smaranam Autonomous Companion Workspace (non-chatbot, OriginOS/ColorOS card design).
 * Surfaces personal growth vs. own baseline, unified multi-model health & governance hierarchy,
 * autonomous scripture/web/YouTube research with citations, and inspectable bounded local memory.
 */
@Composable
fun CompanionWorkspaceView(
    initialTab: CompanionWorkspaceTab = CompanionWorkspaceTab.GROWTH,
    initialResearchQuery: String = "",
    pulseFlow: StateFlow<CompanionPulse>,
    autonomyConfigFlow: StateFlow<CompanionAutonomyConfig>,
    memoriesFlow: StateFlow<List<CompanionMemoryEntity>>,
    researchReportFlow: StateFlow<ResearchReport?>,
    isResearchingFlow: StateFlow<Boolean>,
    turnsFlow: StateFlow<List<CompanionTurn>>,
    liveCaptionFlow: StateFlow<LiveCaptionState>,
    reasoningModeFlow: StateFlow<ReasoningBackendMode>,
    voicePersonaFlow: StateFlow<CompanionVoicePersona>,
    liveVoiceStateFlow: StateFlow<LiveVoiceSessionState>,
    wisdomCardFlow: StateFlow<SituationalSpiritualWisdomEngine.SituationalWisdomCard>,
    bubbleEnabledFlow: StateFlow<Boolean>,
    voiceSpokenEnabledFlow: StateFlow<Boolean>,
    systemIntegrityFlow: StateFlow<SystemIntegrityDiagnostics>,
    hasMicPermission: () -> Boolean,
    onConversationActiveChanged: (Boolean) -> Unit,
    onSelectVoicePersona: (CompanionVoicePersona) -> Unit,
    onToggleLiveVoice: (onError: (String) -> Unit) -> Unit,
    onStopLiveVoice: () -> Unit,
    onSendMessage: (String) -> Unit,
    onStartVoiceListening: (onPartial: (String) -> Unit, onError: (String) -> Unit) -> Unit,
    onStopVoiceListening: () -> Unit,
    onStopSpeaking: () -> Unit,
    onSpeakWisdomAloud: () -> Unit,
    onToggleVoiceSpoken: (Boolean) -> Unit,
    onToggleBubble: (Boolean) -> Unit,
    onSendActionableNotification: () -> Unit,
    onRunMonthlySyncNow: () -> Unit,
    onRunResearch: (String) -> Unit,
    onFeedback: (Boolean, CompanionInterventionKind) -> Unit,
    onApproveAction: (CompanionActionProposal) -> Unit,
    onSaveMemory: (Long, MemoryCategory, String, String, Boolean) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onClearAllMemories: () -> Unit,
    onUpdateAutonomy: ((CompanionAutonomyConfig) -> CompanionAutonomyConfig) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val g = FreedomGlass.colors
    val pulse by pulseFlow.collectAsStateWithLifecycle()
    val autonomy by autonomyConfigFlow.collectAsStateWithLifecycle()
    val memories by memoriesFlow.collectAsStateWithLifecycle()
    val report by researchReportFlow.collectAsStateWithLifecycle()
    val isResearching by isResearchingFlow.collectAsStateWithLifecycle()
    val turns by turnsFlow.collectAsStateWithLifecycle()
    val liveCaption by liveCaptionFlow.collectAsStateWithLifecycle()
    val reasoningMode by reasoningModeFlow.collectAsStateWithLifecycle()
    val voicePersona by voicePersonaFlow.collectAsStateWithLifecycle()
    val liveVoiceState by liveVoiceStateFlow.collectAsStateWithLifecycle()
    val wisdomCard by wisdomCardFlow.collectAsStateWithLifecycle()
    val bubbleEnabled by bubbleEnabledFlow.collectAsStateWithLifecycle()
    val voiceSpokenEnabled by voiceSpokenEnabledFlow.collectAsStateWithLifecycle()
    val systemIntegrity by systemIntegrityFlow.collectAsStateWithLifecycle()

    var selectedTabIndex by rememberSaveable(initialTab) { mutableIntStateOf(initialTab.index) }
    var researchQuery by rememberSaveable(initialResearchQuery) { mutableStateOf(initialResearchQuery) }
    var pendingApprovalAction by remember { mutableStateOf<CompanionActionProposal?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("companion_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = g.primaryAccent
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Smaranam Companion",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = g.textPrimary
                )
                Text(
                    text = "Unified local intelligence · privacy-first",
                    style = MaterialTheme.typography.labelSmall,
                    color = g.textSecondary
                )
            }
        }

        Box(modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
            GlassSegmentedControl(
                options = CompanionWorkspaceTab.entries.map { it.label },
                selectedIndex = selectedTabIndex,
                onSelect = { selectedTabIndex = it },
                testTagPrefix = "companion_tab"
            )
        }

        Spacer(Modifier.height(8.dp))

        when (selectedTabIndex) {
            0 -> CompanionGrowthTab(
                pulse = pulse,
                reasoningMode = reasoningMode,
                voicePersona = voicePersona,
                liveVoiceState = liveVoiceState,
                liveCaption = liveCaption,
                turns = turns,
                wisdomCard = wisdomCard,
                voiceSpokenEnabled = voiceSpokenEnabled,
                hasMicPermission = hasMicPermission,
                onConversationActiveChanged = onConversationActiveChanged,
                onSelectVoicePersona = onSelectVoicePersona,
                onToggleLiveVoice = onToggleLiveVoice,
                onStopLiveVoice = onStopLiveVoice,
                onSendMessage = onSendMessage,
                onStartVoiceListening = onStartVoiceListening,
                onStopVoiceListening = onStopVoiceListening,
                onStopSpeaking = onStopSpeaking,
                onSpeakWisdomAloud = onSpeakWisdomAloud,
                onToggleVoiceSpoken = onToggleVoiceSpoken,
                onFeedback = onFeedback,
                onRequestActionApproval = { pendingApprovalAction = it },
                modifier = Modifier.weight(1f)
            )

            1 -> CompanionResearchTab(
                query = researchQuery,
                onQueryChange = { researchQuery = it },
                report = report,
                isResearching = isResearching,
                onlineEnabled = autonomy.onlineResearchEnabled,
                onRunResearch = {
                    val trimmed = it.trim()
                    if (trimmed.isNotEmpty()) {
                        researchQuery = trimmed
                        onRunResearch(trimmed)
                    }
                },
                onRequestActionApproval = { pendingApprovalAction = it },
                modifier = Modifier.weight(1f)
            )

            else -> CompanionMemoryTab(
                memories = memories,
                autonomy = autonomy,
                bubbleEnabled = bubbleEnabled,
                diagnostics = systemIntegrity,
                onToggleBubble = onToggleBubble,
                onSendActionableNotification = onSendActionableNotification,
                onRunMonthlySyncNow = onRunMonthlySyncNow,
                onSaveMemory = onSaveMemory,
                onDeleteMemory = onDeleteMemory,
                onClearAllMemories = onClearAllMemories,
                onUpdateAutonomy = onUpdateAutonomy,
                modifier = Modifier.weight(1f)
            )
        }
    }

    pendingApprovalAction?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingApprovalAction = null },
            title = {
                Text(
                    text = "Approve Companion Action?",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = action.label,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        text = action.description,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val chosen = action
                        pendingApprovalAction = null
                        onApproveAction(chosen)
                    },
                    modifier = Modifier.testTag("companion_confirm_action_btn")
                ) {
                    Text("Approve")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingApprovalAction = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun CompanionGrowthTab(
    pulse: CompanionPulse,
    reasoningMode: ReasoningBackendMode,
    voicePersona: CompanionVoicePersona,
    liveVoiceState: LiveVoiceSessionState,
    liveCaption: LiveCaptionState,
    turns: List<CompanionTurn>,
    wisdomCard: SituationalSpiritualWisdomEngine.SituationalWisdomCard,
    voiceSpokenEnabled: Boolean,
    hasMicPermission: () -> Boolean,
    onConversationActiveChanged: (Boolean) -> Unit,
    onSelectVoicePersona: (CompanionVoicePersona) -> Unit,
    onToggleLiveVoice: (onError: (String) -> Unit) -> Unit,
    onStopLiveVoice: () -> Unit,
    onSendMessage: (String) -> Unit,
    onStartVoiceListening: (onPartial: (String) -> Unit, onError: (String) -> Unit) -> Unit,
    onStopVoiceListening: () -> Unit,
    onStopSpeaking: () -> Unit,
    onSpeakWisdomAloud: () -> Unit,
    onToggleVoiceSpoken: (Boolean) -> Unit,
    onFeedback: (Boolean, CompanionInterventionKind) -> Unit,
    onRequestActionApproval: (CompanionActionProposal) -> Unit,
    modifier: Modifier = Modifier
) {
    val g = FreedomGlass.colors
    val growth = pulse.growthSummary

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "growth_banner") {
            DevotionalArtworkBanner(
                drawableResId = R.drawable.img_sessions_temple_twilight,
                contentDescription = "Vrindavan twilight temple for personal growth",
                overline = pulse.interventionKind.label,
                title = pulse.headline,
                subtitle = pulse.body,
                minHeight = 144.dp,
                badgeText = pulse.epistemicKind.label,
                badgeColor = DevotionalGoldDark
            )
        }

        item(key = "voice_dialogue") {
            CompanionVoiceDialogueCard(
                reasoningMode = reasoningMode,
                voicePersona = voicePersona,
                liveVoiceState = liveVoiceState,
                liveCaption = liveCaption,
                turns = turns,
                voiceSpokenEnabled = voiceSpokenEnabled,
                hasMicPermission = hasMicPermission,
                onConversationActiveChanged = onConversationActiveChanged,
                onSelectVoicePersona = onSelectVoicePersona,
                onToggleLiveVoice = onToggleLiveVoice,
                onStopLiveVoice = onStopLiveVoice,
                onSendMessage = onSendMessage,
                onStartListening = onStartVoiceListening,
                onStopListening = onStopVoiceListening,
                onStopSpeaking = onStopSpeaking,
                onToggleVoiceSpoken = onToggleVoiceSpoken
            )
        }

        item(key = "situational_wisdom") {
            SituationalSpiritualWisdomCardView(
                card = wisdomCard,
                onSpeakAloud = onSpeakWisdomAloud
            )
        }

        item(key = "growth_metrics") {
            GlassCard(contentPadding = PaddingValues(18.dp)) {
                Text(
                    text = "Personal Rhythm vs. Your Baseline",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = g.textPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = growth.compassionateNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = g.textSecondary
                )
                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GrowthMetricTile(
                        label = "Focus Today",
                        value = "${growth.todayFocusMinutes}m",
                        baseline = if (growth.activeDaysTracked >= 2) "Avg ${growth.baselineAvgFocusMinutes}m" else "Baseline",
                        positive = growth.isFocusImproving,
                        modifier = Modifier.weight(1f)
                    )
                    GrowthMetricTile(
                        label = "Pauses",
                        value = "${growth.todayDistractionPauses}",
                        baseline = if (growth.activeDaysTracked >= 2) "Avg ${growth.baselineAvgDistractionPauses}" else "Calm",
                        positive = growth.isDistractionImproving,
                        modifier = Modifier.weight(1f)
                    )
                    GrowthMetricTile(
                        label = "Sadhana",
                        value = "${growth.sadhanaCompletedToday}/${growth.sadhanaTotalToday}",
                        baseline = "Today",
                        positive = growth.sadhanaCompletedToday > 0,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { onFeedback(true, pulse.interventionKind) },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, g.shieldActive.copy(alpha = 0.5f)),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("companion_feedback_helpful")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ThumbUpOffAlt,
                            contentDescription = "Helpful",
                            tint = g.shieldActive,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Helpful", style = MaterialTheme.typography.labelMedium, color = g.shieldActive)
                    }
                    OutlinedButton(
                        onClick = { onFeedback(false, pulse.interventionKind) },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, g.glassBorder),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("companion_feedback_quiet")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ThumbDownOffAlt,
                            contentDescription = "Keep quieter",
                            tint = g.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Keep Quieter", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
                    }
                }

                pulse.suggestedAction?.let { action ->
                    Spacer(Modifier.height(12.dp))
                    GlassPillButton(
                        text = action.label,
                        onClick = { onRequestActionApproval(action) },
                        testTag = "companion_growth_suggested_action"
                    )
                }
            }
        }

        // Unified Multi-Model Brain Status & Governance Hierarchy
        item(key = "unified_brain_status") {
            GlassCard(contentPadding = PaddingValues(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Psychology,
                        contentDescription = null,
                        tint = g.devotionalGold,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Unified Multi-Model Intelligence",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = g.textPrimary
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "All specialists share controlled local context and cross-verify under Smaranam's 4-tier governance rules.",
                    style = MaterialTheme.typography.bodySmall,
                    color = g.textSecondary
                )
                Spacer(Modifier.height(12.dp))

                pulse.specialists.forEachIndexed { idx, spec ->
                    val statusTint = when (spec.health) {
                        SpecialistHealth.READY -> g.shieldActive
                        SpecialistHealth.DEGRADED -> g.lockedAmber
                        SpecialistHealth.OFFLINE -> g.textSecondary
                        SpecialistHealth.DISABLED_BY_PRIVACY -> g.devotionalGold
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusTint)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = spec.role.displayName,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = g.textPrimary
                            )
                            Text(
                                text = spec.detail,
                                style = MaterialTheme.typography.labelSmall,
                                color = g.textSecondary
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = spec.health.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = statusTint
                        )
                    }
                    if (idx < pulse.specialists.lastIndex) {
                        GlassDivider()
                    }
                }
            }
        }

        item(key = "governance_hierarchy") {
            GlassCard(contentPadding = PaddingValues(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = g.shieldActive,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Decision Governance Hierarchy",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = g.textPrimary
                    )
                }
                Spacer(Modifier.height(8.dp))
                GovernanceTier.entries.forEach { tier ->
                    Text(
                        text = "${tier.priorityRank}. ${tier.label}",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = if (tier.priorityRank <= 2) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = if (tier.priorityRank == 1) g.textPrimary else g.textSecondary,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun GrowthMetricTile(
    label: String,
    value: String,
    baseline: String,
    positive: Boolean,
    modifier: Modifier = Modifier
) {
    val g = FreedomGlass.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(g.glassSurfaceElevated)
            .border(
                1.dp,
                if (positive) g.shieldActive.copy(alpha = 0.4f) else g.glassBorder,
                RoundedCornerShape(16.dp)
            )
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = if (positive) g.shieldActive else g.textPrimary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = g.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = baseline,
            style = MaterialTheme.typography.labelSmall,
            color = g.textMuted,
            maxLines = 1
        )
    }
}

@Composable
private fun CompanionResearchTab(
    query: String,
    onQueryChange: (String) -> Unit,
    report: ResearchReport?,
    isResearching: Boolean,
    onlineEnabled: Boolean,
    onRunResearch: (String) -> Unit,
    onRequestActionApproval: (CompanionActionProposal) -> Unit,
    modifier: Modifier = Modifier
) {
    val g = FreedomGlass.colors
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val quickTopics = remember {
        listOf(
            "BG 6.26 steady mind",
            "Yukta-vairagya technology",
            "SB 3.25.25 sadhu-sanga",
            "Upadesamrita 1 self-control"
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "research_input_card") {
            GlassCard(contentPadding = PaddingValues(18.dp)) {
                Text(
                    text = "Autonomous Study & Scripture Research",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = g.textPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (onlineEnabled) {
                        "Research Gaudiya Vaishnava scriptures, study concepts, web articles, or paste a YouTube lecture link for chapters & transcript notes."
                    } else {
                        "Offline scripture research mode active. Turn on Online Research in Memory tab to also query web & YouTube metadata."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = g.textSecondary
                )
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = {
                        Text(
                            text = "Ask a topic, verse (BG 9.27), or paste YouTube / study URL",
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            focusManager.clearFocus()
                            onRunResearch(query)
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = g.primaryAccent,
                        unfocusedBorderColor = g.glassBorder,
                        focusedTextColor = g.textPrimary,
                        unfocusedTextColor = g.textPrimary
                    ),
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                focusManager.clearFocus()
                                onRunResearch(query)
                            },
                            enabled = !isResearching && query.isNotBlank(),
                            modifier = Modifier.testTag("companion_research_submit")
                        ) {
                            if (isResearching) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = g.primaryAccent
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "Run research",
                                    tint = g.primaryAccent
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("companion_research_input")
                )

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickTopics.forEach { topic ->
                        Box(
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .clip(RoundedCornerShape(50))
                                .background(g.glassSurfaceElevated)
                                .border(1.dp, g.glassBorder, RoundedCornerShape(50))
                                .clickable {
                                    focusManager.clearFocus()
                                    onRunResearch(topic)
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = topic,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = g.textPrimary
                            )
                        }
                    }
                }
            }
        }

        if (report != null) {
            item(key = "research_summary") {
                GlassCard(
                    accentBorderColor = if (report.isBlockedBySafetyPolicy) g.lockedAmber else g.devotionalGold,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (report.isBlockedBySafetyPolicy) Icons.Rounded.WarningAmber else Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = if (report.isBlockedBySafetyPolicy) g.lockedAmber else g.devotionalGold,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (report.isBlockedBySafetyPolicy) "Protected by Smaranam Policy" else "Research Synthesis",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = g.textPrimary
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = report.executiveSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = g.textPrimary
                    )
                    if (report.sourceComparisonNote.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = report.sourceComparisonNote,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = g.shieldActive
                        )
                    }
                    if (report.interpretationNote.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = report.interpretationNote,
                            style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                            color = g.textSecondary
                        )
                    }
                    if (report.uncertaintyAndLimits.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Transparency: ${report.uncertaintyAndLimits}",
                            style = MaterialTheme.typography.labelSmall,
                            color = g.textMuted
                        )
                    }
                }
            }

            if (report.verifiedScriptureMatches.isNotEmpty()) {
                item(key = "research_scriptures") {
                    GlassCard(contentPadding = PaddingValues(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                contentDescription = null,
                                tint = g.devotionalGold,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Direct Scripture References",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = g.textPrimary
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        report.verifiedScriptureMatches.forEachIndexed { idx, verse ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = verse.citation,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = g.devotionalGold
                                    )
                                    TextButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(verse.vedabaseUrl)))
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text("Vedabase", style = MaterialTheme.typography.labelSmall)
                                        Spacer(Modifier.width(4.dp))
                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open Vedabase", modifier = Modifier.size(13.dp))
                                    }
                                }
                                if (verse.sanskritIast.isNotBlank()) {
                                    Text(
                                        text = verse.sanskritIast,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = LoraFontFamily,
                                            fontStyle = FontStyle.Italic
                                        ),
                                        color = g.textSecondary
                                    )
                                }
                                Text(
                                    text = verse.englishTranslation,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = g.textPrimary
                                )
                            }
                            if (idx < report.verifiedScriptureMatches.lastIndex) {
                                GlassDivider()
                            }
                        }
                    }
                }
            }

            if (report.webAndVideoCitations.isNotEmpty()) {
                item(key = "research_citations") {
                    GlassCard(contentPadding = PaddingValues(18.dp)) {
                        Text(
                            text = "Verified Web & Video Citations",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = g.textPrimary
                        )
                        Spacer(Modifier.height(10.dp))
                        report.webAndVideoCitations.forEachIndexed { idx, cite ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(cite.url)))
                                        }
                                    }
                                    .padding(vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = cite.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = g.textPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (!cite.timestampLabel.isNullOrBlank()) {
                                        Spacer(Modifier.width(8.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(g.primaryAccent.copy(alpha = 0.16f))
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                text = cite.timestampLabel,
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = g.primaryAccent
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "${cite.sourceName} · ${cite.epistemicKind.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = g.devotionalGold
                                )
                                Text(
                                    text = cite.excerpt,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = g.textSecondary
                                )
                            }
                            if (idx < report.webAndVideoCitations.lastIndex) {
                                GlassDivider()
                            }
                        }
                    }
                }
            }

            if (report.suggestedActions.isNotEmpty()) {
                item(key = "research_actions") {
                    GlassCard(contentPadding = PaddingValues(18.dp)) {
                        Text(
                            text = "Suggested Actions (Approval Required)",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = g.textPrimary
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            report.suggestedActions.forEach { action ->
                                OutlinedButton(
                                    onClick = { onRequestActionApproval(action) },
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, g.primaryAccent.copy(alpha = 0.55f))
                                ) {
                                    Text(
                                        text = action.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = g.primaryAccent
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun CompanionMemoryTab(
    memories: List<CompanionMemoryEntity>,
    autonomy: CompanionAutonomyConfig,
    bubbleEnabled: Boolean,
    diagnostics: SystemIntegrityDiagnostics,
    onToggleBubble: (Boolean) -> Unit,
    onSendActionableNotification: () -> Unit,
    onRunMonthlySyncNow: () -> Unit,
    onSaveMemory: (Long, MemoryCategory, String, String, Boolean) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onClearAllMemories: () -> Unit,
    onUpdateAutonomy: ((CompanionAutonomyConfig) -> CompanionAutonomyConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    val g = FreedomGlass.colors
    var editingMemory by remember { mutableStateOf<CompanionMemoryEntity?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "autonomy_controls") {
            GlassCard(contentPadding = PaddingValues(18.dp)) {
                Text(
                    text = "Autonomy & Privacy Boundaries",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = g.textPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Essential protection and local awareness work offline. Screenshots, accessibility trees, and private messages never leave your device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = g.textSecondary
                )
                Spacer(Modifier.height(12.dp))

                AutonomyToggleRow(
                    title = "Proactive Krishna Smaranam & Growth",
                    subtitle = "Event-driven encouragement and gentle redirects (quiet hours ${autonomy.quietHoursStartHour}:00–${autonomy.quietHoursEndHour}:00)",
                    checked = autonomy.proactiveGuidanceEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateAutonomy { it.copy(proactiveGuidanceEnabled = enabled) }
                    },
                    testTag = "autonomy_proactive_switch"
                )
                GlassDivider()
                AutonomyToggleRow(
                    title = "Online Study & Scripture Research",
                    subtitle = "Allows on-demand Vedabase, Wikipedia, web & YouTube metadata lookups",
                    checked = autonomy.onlineResearchEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateAutonomy { it.copy(onlineResearchEnabled = enabled) }
                    },
                    testTag = "autonomy_online_research_switch"
                )
                GlassDivider()
                AutonomyToggleRow(
                    title = "Battery-Aware Throttling",
                    subtitle = "Reduces non-essential companion analysis when battery is low while keeping protection 100% active",
                    checked = autonomy.batteryAwareThrottling,
                    onCheckedChange = { enabled ->
                        onUpdateAutonomy { it.copy(batteryAwareThrottling = enabled) }
                    },
                    testTag = "autonomy_battery_switch"
                )
            }
        }

        item(key = "system_integrity_and_surfaces") {
            SystemIntegrityAndSurfaceCard(
                bubbleEnabled = bubbleEnabled,
                diagnostics = diagnostics,
                onToggleBubble = onToggleBubble,
                onSendActionableNotification = onSendActionableNotification,
                onRunMonthlySyncNow = onRunMonthlySyncNow
            )
        }

        item(key = "memory_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Bounded Local Memory (${memories.size}/${CompanionMemoryRepository.MAX_MEMORIES})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = g.textPrimary
                    )
                    Text(
                        text = "Inspect, correct, or delete what Smaranam remembers.",
                        style = MaterialTheme.typography.bodySmall,
                        color = g.textSecondary
                    )
                }
                IconButton(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.testTag("companion_add_memory_btn")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add memory", tint = g.primaryAccent)
                }
            }
        }

        if (memories.isEmpty()) {
            item(key = "memory_empty") {
                GlassCard(contentPadding = PaddingValues(18.dp)) {
                    Text(
                        text = "No saved goals or preferences yet",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = g.textPrimary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Add a study goal or spiritual practice so Smaranam can encourage you meaningfully when distractions pull at your attention.",
                        style = MaterialTheme.typography.bodySmall,
                        color = g.textSecondary
                    )
                    Spacer(Modifier.height(12.dp))
                    GlassPillButton(
                        text = "Add Personal Goal",
                        onClick = { showAddDialog = true },
                        testTag = "companion_empty_add_memory_btn"
                    )
                }
            }
        } else {
            items(memories, key = { it.id }) { mem ->
                val cat = MemoryCategory.fromId(mem.category)
                GlassCard(contentPadding = PaddingValues(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${cat.label} · ${if (mem.source == "USER") "Saved by you" else "Learned locally"}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = g.devotionalGold
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = mem.title,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = g.textPrimary
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = mem.content,
                                style = MaterialTheme.typography.bodySmall,
                                color = g.textSecondary
                            )
                        }
                        Row {
                            IconButton(onClick = { editingMemory = mem }) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Edit memory",
                                    tint = g.textSecondary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            IconButton(onClick = { onDeleteMemory(mem.id) }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete memory",
                                    tint = g.dangerCoral,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }

            item(key = "memory_clear_all") {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    TextButton(onClick = { showClearConfirm = true }) {
                        Text(
                            text = "Clear All Local Memories",
                            style = MaterialTheme.typography.labelMedium,
                            color = g.dangerCoral
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }

    if (showAddDialog || editingMemory != null) {
        val current = editingMemory
        var title by remember(current) { mutableStateOf(current?.title ?: "") }
        var content by remember(current) { mutableStateOf(current?.content ?: "") }
        var category by remember(current) {
            mutableStateOf(if (current != null) MemoryCategory.fromId(current.category) else MemoryCategory.GOAL)
        }

        AlertDialog(
            onDismissRequest = {
                showAddDialog = false
                editingMemory = null
            },
            title = {
                Text(if (current == null) "Add Local Memory" else "Edit Memory")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            MemoryCategory.GOAL,
                            MemoryCategory.SPIRITUAL_PRACTICE,
                            MemoryCategory.STUDY_INTEREST
                        ).forEach { cat ->
                            val selected = cat == category
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (selected) g.primaryAccent else g.glassSurfaceElevated)
                                    .clickable { category = cat }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = cat.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) g.onPrimaryAccent else g.textPrimary
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it.take(72) },
                        label = { Text("Short Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it.take(260) },
                        label = { Text("Details") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = title.isNotBlank() && content.isNotBlank(),
                    onClick = {
                        onSaveMemory(current?.id ?: 0L, category, title, content, true)
                        showAddDialog = false
                        editingMemory = null
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAddDialog = false
                    editingMemory = null
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear all local memories?") },
            text = { Text("This removes your saved companion goals and learned preferences. Your blocklists, focus sessions, and protection rules remain intact.") },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    onClearAllMemories()
                }) {
                    Text("Clear", color = g.dangerCoral)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun AutonomyToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    val g = FreedomGlass.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = g.textPrimary
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = g.textSecondary
            )
        }
        Spacer(Modifier.width(12.dp))
        FreedomSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
