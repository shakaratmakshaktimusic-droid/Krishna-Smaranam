package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.DomainCategory
import com.example.data.PackageRuleType
import java.text.DateFormat
import java.util.Date

@Composable
fun RulesScreen(
    state: GuardUiState,
    onAddDomain: (String, DomainCategory, String) -> Unit,
    onToggleDomain: (Long, Boolean) -> Unit,
    onDeleteDomain: (Long) -> Unit,
    onAddPackageRule: (String, String, PackageRuleType) -> Unit,
    onTogglePackageRule: (Long, Boolean) -> Unit,
    onDeletePackageRule: (Long) -> Unit,
    onVerifyBlocklistsNow: () -> Unit
) {
    var domainInput by rememberSaveable { mutableStateOf("") }
    var selectedDomainCategory by rememberSaveable { mutableStateOf(DomainCategory.PIRACY_FMHY.name) }
    var customPkgInput by rememberSaveable { mutableStateOf("") }
    var customPkgLabel by rememberSaveable { mutableStateOf("") }
    var selectedPkgType by rememberSaveable { mutableStateOf(PackageRuleType.MONITORED_VIDEO_CLIENT.name) }

    val ottPackages = state.packageRules.filter { it.ruleType == PackageRuleType.BLOCKED_OTT.name }
    val excludedPackages = state.packageRules.filter { it.ruleType == PackageRuleType.SENSITIVE_EXCLUDED.name }
    val customVideoPackages = state.packageRules.filter {
        it.ruleType == PackageRuleType.MONITORED_VIDEO_CLIENT.name && it.isUserAdded
    }

    val lastVerifiedLabel = if (state.settings.lastBlocklistVerifiedMs > 0L) {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            .format(Date(state.settings.lastBlocklistVerifiedMs))
    } else {
        "Built-in baseline (${state.settings.blocklistVersion})"
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("rules_screen_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Blocklist Integrity Status
        item {
            SectionCard(
                title = "Local Blocklist Status",
                icon = Icons.Filled.Verified,
                trailingBadge = {
                    StatusBadge(
                        label = "${state.blockedDomains.count { it.enabled }} DOMAINS",
                        tone = BadgeTone.SAFE
                    )
                }
            ) {
                KeyValueMetricRow("Version", state.settings.blocklistVersion)
                KeyValueMetricRow("Last Verified", lastVerifiedLabel)
                Text(
                    text = state.settings.lastSelfCheckSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Note: No domain list can identify every new piracy mirror automatically. Local DNS blocking works together with browser heuristics and on-device inspection.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onVerifyBlocklistsNow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("verify_blocklists_button")
                ) {
                    Text("Verify Local Rules & Integrity Now")
                }
            }
        }

        // YouTube & Third-Party Video Client Compatibility
        item {
            SectionCard(
                title = "YouTube & Video Client Detection",
                icon = Icons.Filled.SmartDisplay
            ) {
                Text(
                    text = "Only verified real package IDs are built-in. For custom forks like YouTube Morphe (whose package ID varies by build), add your installed package ID below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                state.detectedClients.forEach { client ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(client.displayName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = client.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusBadge(
                            label = if (client.installed) "INSTALLED" else "NOT FOUND",
                            tone = if (client.installed) BadgeTone.SAFE else BadgeTone.NEUTRAL
                        )
                    }
                    Text(
                        text = client.compatibilityNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (customVideoPackages.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    Text("Custom Added Clients", style = MaterialTheme.typography.titleSmall)
                    customVideoPackages.forEach { rule ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rule.displayName, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    rule.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onDeletePackageRule(rule.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Remove custom package rule")
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                Text("Add Custom Client / OTT / Banking App", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = customPkgInput,
                    onValueChange = { customPkgInput = it },
                    label = { Text("Android package ID (e.g. for Morphe fork)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_package_input")
                )
                OutlinedTextField(
                    value = customPkgLabel,
                    onValueChange = { customPkgLabel = it },
                    label = { Text("Label (e.g. YouTube Morphe)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedPkgType == PackageRuleType.MONITORED_VIDEO_CLIENT.name,
                        onClick = { selectedPkgType = PackageRuleType.MONITORED_VIDEO_CLIENT.name },
                        label = { Text("Monitor Video") }
                    )
                    FilterChip(
                        selected = selectedPkgType == PackageRuleType.BLOCKED_OTT.name,
                        onClick = { selectedPkgType = PackageRuleType.BLOCKED_OTT.name },
                        label = { Text("Block OTT") }
                    )
                    FilterChip(
                        selected = selectedPkgType == PackageRuleType.SENSITIVE_EXCLUDED.name,
                        onClick = { selectedPkgType = PackageRuleType.SENSITIVE_EXCLUDED.name },
                        label = { Text("Exclude") }
                    )
                }
                Button(
                    onClick = {
                        onAddPackageRule(
                            customPkgInput,
                            customPkgLabel,
                            PackageRuleType.valueOf(selectedPkgType)
                        )
                        customPkgInput = ""
                        customPkgLabel = ""
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("add_package_rule_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                    Text("Add Package Rule")
                }
            }
        }

        // Add Custom Domain + Blocked Domains Overview
        item {
            SectionCard(
                title = "Blocked Domains (OTT, FMHY / Piracy & Adult)",
                icon = Icons.Filled.Language
            ) {
                OutlinedTextField(
                    value = domainInput,
                    onValueChange = { domainInput = it },
                    label = { Text("Add domain or mirror to block locally") },
                    placeholder = { Text("e.g. fmhy.mirror.example") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_domain_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedDomainCategory == DomainCategory.PIRACY_FMHY.name,
                        onClick = { selectedDomainCategory = DomainCategory.PIRACY_FMHY.name },
                        label = { Text("Piracy / FMHY") }
                    )
                    FilterChip(
                        selected = selectedDomainCategory == DomainCategory.OTT_STREAMING.name,
                        onClick = { selectedDomainCategory = DomainCategory.OTT_STREAMING.name },
                        label = { Text("OTT") }
                    )
                    FilterChip(
                        selected = selectedDomainCategory == DomainCategory.ADULT_EXPLICIT.name,
                        onClick = { selectedDomainCategory = DomainCategory.ADULT_EXPLICIT.name },
                        label = { Text("Explicit") }
                    )
                }
                Button(
                    onClick = {
                        onAddDomain(domainInput, DomainCategory.valueOf(selectedDomainCategory), "User-added block")
                        domainInput = ""
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("add_domain_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                    Text("Block Domain Locally")
                }
            }
        }

        // Top active blocked domains list (OTT + FMHY + Custom shown first)
        items(state.blockedDomains.take(25), key = { it.id }) { domain ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(domain.domain, style = MaterialTheme.typography.labelMedium)
                    Text(
                        text = "${domain.category.replace('_', ' ')} — ${domain.note}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (domain.isUserAdded) {
                    IconButton(onClick = { onDeleteDomain(domain.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete custom domain")
                    }
                }
                Switch(
                    checked = domain.enabled,
                    onCheckedChange = { onToggleDomain(domain.id, it) }
                )
            }
        }

        // Blocked OTT Apps Section
        item {
            SectionCard(
                title = "Blocked OTT & Movie Apps (${ottPackages.count { it.enabled }})",
                icon = Icons.Filled.Block
            ) {
                ottPackages.take(12).forEach { rule ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rule.displayName, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                rule.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = rule.enabled,
                            onCheckedChange = { onTogglePackageRule(rule.id, it) }
                        )
                    }
                }
            }
        }

        // Banking & Payment Exclusions
        item {
            SectionCard(
                title = "Sensitive Banking & Payment Exclusions",
                icon = Icons.Filled.AccountBalance,
                trailingBadge = {
                    StatusBadge(label = "${excludedPackages.size} PROTECTED", tone = BadgeTone.SAFE)
                }
            ) {
                Text(
                    text = "These apps (plus any package matching bank/UPI/wallet/authenticator heuristics) are automatically excluded from visual screen capture and text inspection to protect your financial security.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}
