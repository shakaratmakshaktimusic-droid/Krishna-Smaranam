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
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.example.data.AiModelEntity
import com.example.data.ClassificationVerdict
import com.example.data.ModelReadiness
import com.example.data.ModelStage

@Composable
fun AiEngineScreen(
    state: GuardUiState,
    onImportModel: (ModelStage) -> Unit,
    onRunTextSelfTest: (String) -> Unit,
    onPickImageSelfTest: () -> Unit
) {
    var testInput by rememberSaveable { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("ai_engine_screen_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionCard(
                title = "On-Device Multi-Stage AI Pipeline",
                icon = Icons.Filled.Memory,
                trailingBadge = {
                    StatusBadge(label = "100% LOCAL", tone = BadgeTone.SAFE)
                }
            ) {
                Text(
                    text = "All image, video-frame, OCR, and text classification runs locally via Google LiteRT and bundled ML Kit. No Gemini API, Firebase AI, or cloud inference is ever called.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                KeyValueMetricRow(
                    label = "Strict 4-State Verdicts",
                    value = "SAFE | SUGGESTIVE | EXPLICIT | UNCERTAIN"
                )
                KeyValueMetricRow(
                    label = "Missing Model Behavior",
                    value = if (state.settings.strictFailClosedOnUncertain) {
                        "Fail-Closed (UNCERTAIN, no blind lock)"
                    } else {
                        "Warn only"
                    }
                )
                KeyValueMetricRow(
                    label = "Last Visual / Text Latency",
                    value = "${state.telemetry.lastVisualLatencyMs} ms / ${state.telemetry.lastTextLatencyMs} ms"
                )
            }
        }

        items(state.aiModels, key = { it.stage }) { model ->
            ModelStageCard(
                model = model,
                onImport = { stage -> onImportModel(stage) }
            )
        }

        // Interactive On-Device Self-Test (Text/URL + Zero-Permission Android Photo Picker)
        item {
            SectionCard(
                title = "On-Device Detection Self-Test",
                icon = Icons.Filled.Science,
                trailingBadge = {
                    StatusBadge(label = "OFFLINE TEST", tone = BadgeTone.NEUTRAL)
                }
            ) {
                Text(
                    text = "Verify how the local engine classifies URLs, obfuscated slang, multilingual queries, safe medical/sports phrases, or a local photo (via Android Photo Picker — zero storage permissions needed).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = testInput,
                    onValueChange = { testInput = it },
                    label = { Text("Test URL, search query, or phrase") },
                    placeholder = { Text("e.g. fmhy.net, k1ss1ng scene, breast cancer biology") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("self_test_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onRunTextSelfTest(testInput) },
                        enabled = !state.isBusy,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("run_text_test_button")
                    ) {
                        Text("Analyze Text")
                    }
                    FilledTonalButton(
                        onClick = onPickImageSelfTest,
                        enabled = !state.isBusy,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("pick_image_test_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ImageSearch,
                            contentDescription = "Inspect local photo",
                            modifier = Modifier.padding(end = 6.dp)
                        )
                        Text("Test Photo")
                    }
                }

                if (state.isBusy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                state.selfTestReport?.let { report ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(report.inputSummary, style = MaterialTheme.typography.titleSmall)
                        StatusBadge(
                            label = report.verdict.name,
                            tone = when (report.verdict) {
                                ClassificationVerdict.SAFE -> BadgeTone.SAFE
                                ClassificationVerdict.UNCERTAIN -> BadgeTone.WARNING
                                ClassificationVerdict.SUGGESTIVE, ClassificationVerdict.EXPLICIT -> BadgeTone.DANGER
                            }
                        )
                    }
                    KeyValueMetricRow("Category", report.categoryName)
                    KeyValueMetricRow("Latency", "${report.latencyMs} ms")
                    KeyValueMetricRow(
                        "Would Lock Device",
                        if (report.wouldLockDevice) "YES (After Block->Stop->Close)" else "NO"
                    )
                    if (report.safeContextProtected) {
                        KeyValueMetricRow("Context Guard", "Medical / Sports / Benign context applied")
                    }
                    Text(
                        text = report.confidenceOrDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    report.ocrSnippet?.let { ocr ->
                        Text(
                            text = "On-Device OCR: $ocr",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun ModelStageCard(
    model: AiModelEntity,
    onImport: (ModelStage) -> Unit
) {
    val readiness = runCatching { ModelReadiness.valueOf(model.readiness) }
        .getOrDefault(ModelReadiness.MISSING_WEIGHTS)
    val stageEnum = runCatching { ModelStage.valueOf(model.stage) }.getOrNull()
    val isImportableVisual = stageEnum == ModelStage.STAGE1_FAST_VISUAL ||
        stageEnum == ModelStage.STAGE2_DEEP_VERIFIER

    val badgeTone = when (readiness) {
        ModelReadiness.READY -> BadgeTone.SAFE
        ModelReadiness.MISSING_WEIGHTS -> BadgeTone.WARNING
        ModelReadiness.CHECKSUM_FAILED, ModelReadiness.LOAD_ERROR -> BadgeTone.DANGER
    }

    SectionCard(
        title = model.modelName,
        icon = Icons.Filled.VerifiedUser,
        trailingBadge = {
            StatusBadge(label = readiness.name.replace('_', ' '), tone = badgeTone)
        }
    ) {
        KeyValueMetricRow("Stage", model.stage.replace('_', ' '))
        KeyValueMetricRow("License", model.licenseName)
        if (model.sha256.isNotBlank()) {
            KeyValueMetricRow("SHA-256", model.sha256.take(18) + if (model.sha256.length > 18) "..." else "")
        }
        Text(
            text = "Capabilities: ${model.labelsDescription}",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = "Documented Limitations: ${model.knownLimitations}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (isImportableVisual && stageEnum != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                OutlinedButton(
                    onClick = { onImport(stageEnum) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("import_model_${model.stage.lowercase()}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.FileUpload,
                        contentDescription = "Import verified .tflite model",
                        modifier = Modifier.padding(end = 6.dp)
                    )
                    Text(if (readiness == ModelReadiness.READY) "Replace .tflite" else "Import .tflite")
                }
            }
        }
    }
}
