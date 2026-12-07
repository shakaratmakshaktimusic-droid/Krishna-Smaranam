package com.example.ui.screens.companion

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.agent.AgentTaskPlan
import com.example.companion.AutoInvokeConfig
import com.example.companion.BehavioralRhythmSnapshot
import com.example.companion.CompanionActionProposal
import com.example.companion.CompanionPulse
import com.example.companion.CompanionTurn
import com.example.companion.CompanionVoicePersona
import com.example.companion.DevicePerformanceProfile
import com.example.companion.DeviceResourceProfiler
import com.example.companion.DevotionalVisualCard
import com.example.companion.LiveCaptionState
import com.example.companion.LiveVoiceSessionState
import com.example.companion.MemoryCategory
import com.example.companion.OptionalLocalLlmBridge
import com.example.companion.OutboundTelemetryCounters
import com.example.companion.PreLoadEventRecord
import com.example.companion.PreLoadNetworkPolicy
import com.example.companion.ReasoningBackendMode
import com.example.companion.SituationalSpiritualWisdomEngine
import com.example.data.local.AgentTaskExecutionEntity
import com.example.data.local.CompanionMemoryEntity
import com.example.data.local.HourlyBehaviorProfileEntity
import com.example.ui.theme.FreedomGlass

enum class CompanionOsSection(
    val label: String,
    val icon: ImageVector,
    val testTag: String
) {
    PRESENCE("Presence", Icons.Rounded.AutoAwesome, "companion_pill_presence"),
    ACTIVITY("Activity", Icons.Rounded.Bolt, "companion_pill_activity"),
    RHYTHM_MEMORY("Rhythm & Memory", Icons.Rounded.Insights, "companion_pill_rhythm"),
    INTELLIGENCE("Intelligence", Icons.Rounded.Memory, "companion_pill_intelligence")
}

@Immutable
data class CompanionOsUiState(
    val pulse: CompanionPulse = CompanionPulse(),
    val wisdomCard: SituationalSpiritualWisdomEngine.SituationalWisdomCard =
        SituationalSpiritualWisdomEngine.buildCard(SituationalSpiritualWisdomEngine.SpiritualSituation.GENERAL_REMEMBRANCE),
    val devotionalVisual: DevotionalVisualCard? = null,
    val liveCaption: LiveCaptionState = LiveCaptionState(),
    val isSpeechPaused: Boolean = false,
    val reasoningMode: ReasoningBackendMode = ReasoningBackendMode.LOCAL_ONLY,
    val voicePersona: CompanionVoicePersona = CompanionVoicePersona.CHARON,
    val liveVoiceState: LiveVoiceSessionState = LiveVoiceSessionState.IDLE,
    val voiceSpokenEnabled: Boolean = true,
    val localVoiceRate: Float = 0.96f,
    val localVoicePitch: Float = 0.98f,
    val activeAgentPlan: AgentTaskPlan? = null,
    val agentTaskHistory: List<AgentTaskExecutionEntity> = emptyList(),
    val recentPreLoadEvents: List<PreLoadEventRecord> = emptyList(),
    val conversationHistory: List<CompanionTurn> = emptyList(),
    val memories: List<CompanionMemoryEntity> = emptyList(),
    val hourlyProfiles: List<HourlyBehaviorProfileEntity> = emptyList(),
    val rhythmSnapshot: BehavioralRhythmSnapshot = BehavioralRhythmSnapshot(),
    val resourceSnapshot: DeviceResourceProfiler.DeviceResourceSnapshot? = null,
    val deviceProfileOverride: DevicePerformanceProfile = DevicePerformanceProfile.AUTO,
    val localModelStatus: OptionalLocalLlmBridge.LocalModelStatus = OptionalLocalLlmBridge.LocalModelStatus(),
    val autoInvokeConfig: AutoInvokeConfig = AutoInvokeConfig(),
    val preLoadPolicy: PreLoadNetworkPolicy = PreLoadNetworkPolicy.AUTO,
    val googleAppTabGuardEnabled: Boolean = true,
    val devotionalVisualsOnlineEnabled: Boolean = true,
    val outboundTelemetry: OutboundTelemetryCounters = OutboundTelemetryCounters(),
    val accessibilityReady: Boolean = false,
    val notificationAccessReady: Boolean = false,
    val dndAccessReady: Boolean = false,
    val micPermissionReady: Boolean = false,
    val statusBanner: String? = null
)

@Immutable
data class CompanionOsCallbacks(
    val onSubmitCommand: (String) -> Unit,
    val onStartListening: () -> Unit,
    val onStopListening: () -> Unit,
    val onPauseSpeaking: () -> Unit,
    val onResumeSpeaking: () -> Unit,
    val onStopSpeaking: () -> Unit,
    val onToggleLiveVoice: () -> Unit,
    val onSelectVoicePersona: (CompanionVoicePersona) -> Unit,
    val onSetVoiceSpokenEnabled: (Boolean) -> Unit,
    val onSetLocalVoiceTuning: (Float, Float) -> Unit,
    val onStartPracticalSeva: (Int) -> Unit,
    val onRefreshDarshanVisual: () -> Unit,
    val onApproveAgentStep: () -> Unit,
    val onCancelAgentTask: () -> Unit,
    val onRetryAgentStep: (String) -> Unit,
    val onOpenManualFallback: (String) -> Unit,
    val onDismissAgentPlan: () -> Unit,
    val onExecuteProposal: (CompanionActionProposal) -> Unit,
    val onSaveMemory: (Long, MemoryCategory, String, String, Boolean) -> Unit,
    val onToggleMemoryPin: (CompanionMemoryEntity) -> Unit,
    val onDeleteMemory: (Long) -> Unit,
    val onExportMemories: () -> Unit,
    val onClearConversationHistory: () -> Unit,
    val onSetBehavioralLearningEnabled: (Boolean) -> Unit,
    val onClearLearnedRhythm: () -> Unit,
    val onSetReasoningMode: (ReasoningBackendMode) -> Unit,
    val onSetDeviceProfileOverride: (DevicePerformanceProfile) -> Unit,
    val onImportLocalModelUri: (Uri, String) -> Unit,
    val onUnloadLocalModel: () -> Unit,
    val onRemoveLocalModel: () -> Unit,
    val onUpdateAutoInvokeConfig: (AutoInvokeConfig) -> Unit,
    val onMuteAutoInvokeTwoHours: () -> Unit,
    val onSetPreLoadPolicy: (PreLoadNetworkPolicy) -> Unit,
    val onSetGoogleAppTabGuard: (Boolean) -> Unit,
    val onSetDevotionalVisualsOnline: (Boolean) -> Unit,
    val onRequestAddQuickSettingsTile: () -> Unit,
    val onOpenSystemSettingsAction: (String) -> Unit,
    val onRequestMicPermission: () -> Unit
)

@Composable
fun CompanionAgenticOsScreen(
    uiState: CompanionOsUiState,
    callbacks: CompanionOsCallbacks,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val g = FreedomGlass.colors
    var activeSection by rememberSaveable { mutableStateOf(CompanionOsSection.PRESENCE) }

    BackHandler(enabled = activeSection != CompanionOsSection.PRESENCE) {
        activeSection = CompanionOsSection.PRESENCE
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = contentPadding.calculateTopPadding())
    ) {
        // Calm OriginOS/ColorOS-inspired top 4-pill switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CompanionOsSection.entries.forEach { section ->
                val selected = section == activeSection
                Surface(
                    onClick = { activeSection = section },
                    shape = RoundedCornerShape(50),
                    color = if (selected) g.devotionalGold.copy(alpha = 0.20f) else g.glassSurface,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (selected) g.devotionalGold.copy(alpha = 0.65f) else g.glassBorder
                    ),
                    modifier = Modifier.testTag(section.testTag)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = section.icon,
                            contentDescription = section.label,
                            tint = if (selected) g.devotionalGold else g.textSecondary,
                            modifier = Modifier.padding(end = 1.dp)
                        )
                        Text(
                            text = section.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) g.textPrimary else g.textSecondary
                        )
                    }
                }
            }
        }

        when (activeSection) {
            CompanionOsSection.PRESENCE -> CompanionPresenceStage(
                uiState = uiState,
                callbacks = callbacks,
                bottomPadding = contentPadding.calculateBottomPadding(),
                onOpenActivity = { activeSection = CompanionOsSection.ACTIVITY },
                onOpenIntelligence = { activeSection = CompanionOsSection.INTELLIGENCE }
            )

            CompanionOsSection.ACTIVITY -> CompanionActivityCentre(
                uiState = uiState,
                callbacks = callbacks,
                bottomPadding = contentPadding.calculateBottomPadding()
            )

            CompanionOsSection.RHYTHM_MEMORY -> CompanionRhythmMemoryCentre(
                uiState = uiState,
                callbacks = callbacks,
                bottomPadding = contentPadding.calculateBottomPadding()
            )

            CompanionOsSection.INTELLIGENCE -> CompanionIntelligenceCentre(
                uiState = uiState,
                callbacks = callbacks,
                bottomPadding = contentPadding.calculateBottomPadding()
            )
        }
    }
}
