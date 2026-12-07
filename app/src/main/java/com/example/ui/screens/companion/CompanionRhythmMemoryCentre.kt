package com.example.ui.screens.companion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.companion.MemoryCategory
import com.example.data.local.CompanionMemoryEntity
import com.example.data.local.HourlyBehaviorProfileEntity
import com.example.ui.theme.FreedomGlass

/**
 * Rhythm & Memory Centre:
 *  - Sub-tab 1: 24-Hour Phone Rhythm & Detachment Heatmap (Peak Focus, Peak Usage, High-Risk
 *    Vulnerability Hours, Top Abstract Trigger Chains, Pause/Reset Learning).
 *  - Sub-tab 2: Bounded Local Memory Manager (Filter by Category, Add/Edit, Pin, Share Export, Delete).
 */
@Composable
fun CompanionRhythmMemoryCentre(
    uiState: CompanionOsUiState,
    callbacks: CompanionOsCallbacks,
    bottomPadding: Dp
) {
    val g = FreedomGlass.colors
    var subTab by rememberSaveable { mutableStateOf("RHYTHM") }
    var selectedCategory by remember { mutableStateOf<MemoryCategory?>(null) }
    var editingMemory by remember { mutableStateOf<CompanionMemoryEntity?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val filteredMemories = remember(uiState.memories, selectedCategory) {
        val cat = selectedCategory ?: return@remember uiState.memories
        uiState.memories.filter { it.category == cat.id }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("companion_rhythm_memory_centre"),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 4.dp,
            bottom = bottomPadding + 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Sub-tab segmented switcher
        item(key = "rhythm_memory_switcher") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                listOf("RHYTHM" to "24h Phone Rhythm", "MEMORY" to "Local Memories (${uiState.memories.size})")
                    .forEach { (id, label) ->
                        val active = subTab == id
                        Surface(
                            onClick = { subTab = id },
                            shape = RoundedCornerShape(16.dp),
                            color = if (active) g.devotionalGold.copy(alpha = 0.20f) else g.glassSurface,
                            border = BorderStroke(1.dp, if (active) g.devotionalGold else g.glassBorder),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (active) g.textPrimary else g.textSecondary,
                                modifier = Modifier.padding(vertical = 11.dp, horizontal = 12.dp)
                            )
                        }
                    }
            }
        }

        if (subTab == "RHYTHM") {
            item(key = "rhythm_summary_card") {
                val rhythm = uiState.rhythmSnapshot
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = g.glassSurface,
                    border = BorderStroke(1.dp, g.devotionalGold.copy(alpha = 0.30f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Continuous Behavioral Rhythm",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = g.textPrimary
                                )
                                Text(
                                    text = "100% on-device · Zero URLs or text stored",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = g.textMuted
                                )
                            }
                            Switch(
                                checked = rhythm.learningEnabled,
                                onCheckedChange = callbacks.onSetBehavioralLearningEnabled,
                                modifier = Modifier.testTag("rhythm_learning_toggle")
                            )
                        }
                        Text(
                            text = rhythm.summaryNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = g.textSecondary
                        )

                        // 24-Hour Focus vs Vulnerability Canvas Heatmap
                        HourlyRhythmBarChart(
                            profiles = uiState.hourlyProfiles,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("12 AM", style = MaterialTheme.typography.labelSmall, color = g.textMuted)
                            Text("6 AM", style = MaterialTheme.typography.labelSmall, color = g.textMuted)
                            Text("12 PM", style = MaterialTheme.typography.labelSmall, color = g.textMuted)
                            Text("6 PM", style = MaterialTheme.typography.labelSmall, color = g.textMuted)
                            Text("11 PM", style = MaterialTheme.typography.labelSmall, color = g.textMuted)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RhythmMetricChip(
                                title = "Peak Focus",
                                value = rhythm.peakFocusHours.take(2).joinToString(", ") { formatHourShort(it) }
                                    .ifBlank { "Learning…" },
                                accent = g.shieldActive,
                                modifier = Modifier.weight(1f)
                            )
                            RhythmMetricChip(
                                title = "High-Risk Hours",
                                value = rhythm.highRiskHours.take(2).joinToString(", ") { formatHourShort(it) }
                                    .ifBlank { "None yet" },
                                accent = g.lockedAmber,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Abstract Trigger Chains Card
            item(key = "trigger_chains_card") {
                val chains = uiState.rhythmSnapshot.topTriggerChains
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = g.glassSurface,
                    border = BorderStroke(1.dp, g.glassBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Observed Trigger Patterns",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = g.textPrimary
                        )
                        if (chains.isEmpty()) {
                            Text(
                                text = "No distraction trigger chains recorded yet. When Smaranam intercepts a scroll burst or pre-load risk, abstract transitions (e.g. LATE_NIGHT → GOOGLE_IMAGES_TAB) appear here so your shields adapt proactively.",
                                style = MaterialTheme.typography.bodySmall,
                                color = g.textSecondary
                            )
                        } else {
                            chains.forEach { (chain, count) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = chain.replace("_", " "),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = g.textPrimary
                                    )
                                    Text(
                                        text = "${count}×",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = g.lockedAmber
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = callbacks.onClearLearnedRhythm,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.testTag("rhythm_clear_button")
                        ) {
                            Text("Reset Learned Rhythm")
                        }
                    }
                }
            }
        } else {
            // Memories Controls Row
            item(key = "memory_actions") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { showAddDialog = true },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("memory_add_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Memory")
                        }
                        OutlinedButton(
                            onClick = callbacks.onExportMemories,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("memory_export_button")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Export Local")
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = { selectedCategory = null },
                            shape = RoundedCornerShape(50),
                            color = if (selectedCategory == null) g.primarySoft else g.glassSurface,
                            border = BorderStroke(1.dp, if (selectedCategory == null) g.primaryAccent else g.glassBorder)
                        ) {
                            Text(
                                text = "All",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selectedCategory == null) g.primaryAccent else g.textSecondary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                        MemoryCategory.entries.forEach { cat ->
                            val active = selectedCategory == cat
                            Surface(
                                onClick = { selectedCategory = cat },
                                shape = RoundedCornerShape(50),
                                color = if (active) g.primarySoft else g.glassSurface,
                                border = BorderStroke(1.dp, if (active) g.primaryAccent else g.glassBorder)
                            ) {
                                Text(
                                    text = cat.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (active) g.primaryAccent else g.textSecondary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (filteredMemories.isEmpty()) {
                item(key = "memories_empty") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = g.glassSurface,
                        border = BorderStroke(1.dp, g.glassBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No memories in this category yet. Save a personal vow, sadhana schedule, or study goal so your local Companion tailors its reminders privately.",
                            style = MaterialTheme.typography.bodySmall,
                            color = g.textSecondary,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else {
                items(filteredMemories, key = { it.id }) { mem ->
                    Surface(
                        onClick = { editingMemory = mem },
                        shape = RoundedCornerShape(18.dp),
                        color = g.glassSurface,
                        border = BorderStroke(
                            1.dp,
                            if (mem.pinned) g.devotionalGold.copy(alpha = 0.45f) else g.glassBorder
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(13.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "${MemoryCategory.fromId(mem.category).label} · ${mem.source}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = g.devotionalGold
                                )
                                Text(
                                    text = mem.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = g.textPrimary
                                )
                                Text(
                                    text = mem.content,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = g.textSecondary
                                )
                            }
                            IconButton(onClick = { callbacks.onToggleMemoryPin(mem) }) {
                                Icon(
                                    imageVector = Icons.Rounded.PushPin,
                                    contentDescription = if (mem.pinned) "Unpin memory" else "Pin memory",
                                    tint = if (mem.pinned) g.devotionalGold else g.textMuted
                                )
                            }
                            IconButton(onClick = { callbacks.onDeleteMemory(mem.id) }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete memory",
                                    tint = g.dangerCoral
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog || editingMemory != null) {
        MemoryEditorDialog(
            initial = editingMemory,
            onDismiss = {
                showAddDialog = false
                editingMemory = null
            },
            onSave = { id, cat, title, content, pinned ->
                callbacks.onSaveMemory(id, cat, title, content, pinned)
                showAddDialog = false
                editingMemory = null
            }
        )
    }
}

@Composable
private fun HourlyRhythmBarChart(
    profiles: List<HourlyBehaviorProfileEntity>,
    modifier: Modifier = Modifier
) {
    val g = FreedomGlass.colors
    val focusByHour = remember(profiles) {
        IntArray(24).also { arr ->
            profiles.forEach { p -> arr[p.hourOfDay.coerceIn(0, 23)] += p.focusMinutes }
        }
    }
    val riskByHour = remember(profiles) {
        IntArray(24).also { arr ->
            profiles.forEach { p ->
                arr[p.hourOfDay.coerceIn(0, 23)] += (p.distractionPauses * 3) + (p.preLoadBlocks * 4) + (p.rapidScrollBursts * 2)
            }
        }
    }
    val maxVal = remember(focusByHour, riskByHour) {
        maxOf(focusByHour.maxOrNull() ?: 1, riskByHour.maxOrNull() ?: 1, 1).toFloat()
    }

    Canvas(modifier = modifier) {
        val barSlot = size.width / 24f
        val barWidth = (barSlot * 0.62f).coerceAtLeast(3f)
        val baseY = size.height
        for (h in 0 until 24) {
            val x = h * barSlot + (barSlot - barWidth) / 2f
            val fRatio = (focusByHour[h] / maxVal).coerceIn(0f, 1f)
            val rRatio = (riskByHour[h] / maxVal).coerceIn(0f, 1f)
            // Subtle baseline track
            drawRoundRect(
                color = g.glassBorder.copy(alpha = 0.4f),
                topLeft = Offset(x, baseY - 6f),
                size = Size(barWidth, 6f),
                cornerRadius = CornerRadius(3f, 3f)
            )
            if (fRatio > 0f) {
                val hPx = (fRatio * (size.height - 12f)).coerceAtLeast(8f)
                drawRoundRect(
                    color = g.shieldActive,
                    topLeft = Offset(x, baseY - hPx),
                    size = Size(barWidth, hPx),
                    cornerRadius = CornerRadius(4f, 4f)
                )
            }
            if (rRatio > 0f) {
                val hPx = (rRatio * (size.height - 12f)).coerceAtLeast(8f)
                drawRoundRect(
                    color = g.lockedAmber,
                    topLeft = Offset(x, baseY - hPx),
                    size = Size(barWidth, hPx),
                    cornerRadius = CornerRadius(4f, 4f)
                )
            }
        }
    }
}

@Composable
private fun RhythmMetricChip(
    title: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    val g = FreedomGlass.colors
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = g.glassSurfaceElevated,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(text = title, style = MaterialTheme.typography.labelSmall, color = accent)
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = g.textPrimary
            )
        }
    }
}

@Composable
private fun MemoryEditorDialog(
    initial: CompanionMemoryEntity?,
    onDismiss: () -> Unit,
    onSave: (Long, MemoryCategory, String, String, Boolean) -> Unit
) {
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var content by remember { mutableStateOf(initial?.content.orEmpty()) }
    var category by remember { mutableStateOf(MemoryCategory.fromId(initial?.category)) }
    val pinned = initial?.pinned ?: true

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Save Local Memory" else "Edit Memory") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Short Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Goal, Vow, or Preference") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MemoryCategory.entries.forEach { cat ->
                        val active = cat == category
                        OutlinedButton(
                            onClick = { category = cat },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (active) "✓ ${cat.label}" else cat.label,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank() && content.isNotBlank()) {
                        onSave(initial?.id ?: 0L, category, title.trim(), content.trim(), pinned)
                    }
                }
            ) {
                Text("Save Locally")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun formatHourShort(hour24: Int): String {
    val h = hour24.coerceIn(0, 23)
    return when {
        h == 0 -> "12a"
        h < 12 -> "${h}a"
        h == 12 -> "12p"
        else -> "${h - 12}p"
    }
}
