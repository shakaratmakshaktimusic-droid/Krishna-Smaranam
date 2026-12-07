package com.example.companion

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Manages an OPTIONAL user-imported on-device .litertlm model.
 *
 * Resource & APK guarantees:
 *  - No model weights are bundled in the APK; the user imports a model through Android SAF.
 *  - Model inference is available only on devices with at least 6 GB physical RAM and sufficient
 *    currently available memory. Low-memory devices continue using the built-in Local AI Core.
 *  - Engine initialization, generation, and close operations share one dedicated single thread.
 *  - The model is loaded only when an ordinary text response needs it and is released after 90 s idle.
 *  - No screenshots, accessibility trees, app names, browsing history, or cloud calls are sent here.
 */
class OptionalLocalLlmBridge(
    private val context: Context
) {
    @Immutable
    data class LocalModelStatus(
        val isModelInstalled: Boolean = false,
        val modelFileName: String = "",
        val modelSizeMb: Long = 0L,
        val isLoadedInRam: Boolean = false,
        val statusSummary: String = "Built-in Local AI Core active (zero extra model required)"
    )

    private val _status = MutableStateFlow(LocalModelStatus())
    val status: StateFlow<LocalModelStatus> = _status.asStateFlow()

    private val modelDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "Smaranam-LiteRT-LM").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val modelScope = CoroutineScope(SupervisorJob() + modelDispatcher)

    @Volatile
    private var lastUsedElapsedMs: Long = 0L

    @Volatile
    private var installedModelFile: File? = null

    @Volatile
    private var loadedModelFile: File? = null

    // Accessed only on modelDispatcher.
    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var idleUnloadJob: Job? = null

    fun refreshFromStoredPath(storedPath: String): LocalModelStatus {
        val cleanPath = storedPath.trim()
        if (cleanPath.isEmpty()) {
            installedModelFile = null
            return updateStatus(
                LocalModelStatus(
                    isModelInstalled = false,
                    statusSummary = "Built-in Local AI Core active (optional .litertlm model not installed)"
                )
            )
        }

        val file = File(cleanPath)
        if (
            !file.exists() ||
            !file.isFile ||
            file.length() <= 0L ||
            !file.name.endsWith(".litertlm", ignoreCase = true)
        ) {
            installedModelFile = null
            return updateStatus(
                LocalModelStatus(
                    isModelInstalled = false,
                    statusSummary = "Stored .litertlm model not found or invalid — using Built-in Local AI Core"
                )
            )
        }

        installedModelFile = file
        return statusForInstalledFile(file)
    }

    /**
     * Copies a user-selected .litertlm file through SAF into app-private storage.
     * The previous imported model is kept until the new file has been copied and validated.
     */
    suspend fun importModelFromUri(
        uri: Uri,
        displayNameHint: String = "local_companion.litertlm"
    ): Result<String> = withContext(modelDispatcher) {
        runCatching {
            val safeName = displayNameHint
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .take(96)
                .ifBlank { "local_companion.litertlm" }
            if (!safeName.endsWith(".litertlm", ignoreCase = true)) {
                throw IllegalArgumentException("Please select a compatible .litertlm model file.")
            }

            val dir = File(context.filesDir, "local_models").apply { mkdirs() }
            val temp = File(dir, "$safeName.importing")
            runCatching { temp.delete() }

            val input = context.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Could not read selected model file.")
            input.use { src ->
                temp.outputStream().use { dst ->
                    src.copyTo(dst, bufferSize = 64 * 1024)
                }
            }
            if (temp.length() < MIN_MODEL_FILE_BYTES) {
                temp.delete()
                throw IllegalArgumentException("Selected .litertlm file appears empty or incomplete.")
            }

            closeModelResources()
            val target = File(dir, safeName)
            if (target.exists() && !target.delete()) {
                temp.delete()
                throw IllegalStateException("Could not replace the previous local model.")
            }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }

            dir.listFiles()?.filter { it != target }?.forEach { stale ->
                runCatching { stale.delete() }
            }
            installedModelFile = target
            statusForInstalledFile(target)
            target.absolutePath
        }.onFailure { error ->
            if (error is CancellationException) throw error
        }
    }

    /**
     * Generates a local phrasing refinement if a compatible model is installed and the device
     * has adequate physical and currently available RAM. Returns null for the built-in fallback.
     */
    suspend fun generateIfAvailable(prompt: String): String? {
        val cleanPrompt = prompt.trim().take(MAX_PROMPT_CHARS)
        if (cleanPrompt.isBlank()) return null

        val modelFile = installedModelFile ?: return null
        idleUnloadJob?.cancel()
        val ineligibilityReason = deviceIneligibilityReason(modelFile)
        if (ineligibilityReason != null) {
            updateStatus(statusForInstalledFile(modelFile, suffix = ineligibilityReason))
            return null
        }

        return withContext(modelDispatcher) {
            try {
                val activeConversation = ensureLoaded(modelFile)
                idleUnloadJob?.cancel()
                lastUsedElapsedMs = SystemClock.elapsedRealtime()

                val generated = withTimeout(GENERATION_TIMEOUT_MS) {
                    buildString {
                        activeConversation.sendMessageAsync(cleanPrompt).collect { message ->
                            append(message.toString())
                        }
                    }
                }.trim().take(MAX_RESPONSE_CHARS)

                lastUsedElapsedMs = SystemClock.elapsedRealtime()
                scheduleIdleUnload()
                generated.ifBlank { null }
            } catch (memory: OutOfMemoryError) {
                closeModelResources()
                updateStatus(
                    statusForInstalledFile(
                        modelFile,
                        suffix = "Insufficient memory; Built-in Local AI Core will respond."
                    )
                )
                null
            } catch (linkage: LinkageError) {
                closeModelResources()
                updateStatus(
                    statusForInstalledFile(
                        modelFile,
                        suffix = "Optional local model runtime is unavailable for this CPU architecture; Built-in Local AI Core will respond."
                    )
                )
                null
            } catch (timeout: TimeoutCancellationException) {
                closeModelResources()
                updateStatus(
                    statusForInstalledFile(
                        modelFile,
                        suffix = "Generation timed out; Built-in Local AI Core will respond."
                    )
                )
                null
            } catch (cancelled: CancellationException) {
                lastUsedElapsedMs = SystemClock.elapsedRealtime()
                scheduleIdleUnload()
                throw cancelled
            } catch (error: Exception) {
                closeModelResources()
                updateStatus(
                    statusForInstalledFile(
                        modelFile,
                        suffix = "Local model unavailable (${error.javaClass.simpleName}); Built-in Local AI Core will respond."
                    )
                )
                null
            }
        }
    }

    suspend fun removeInstalledModel(): Boolean = withContext(modelDispatcher) {
        idleUnloadJob?.cancel()
        closeModelResources()
        val dir = File(context.filesDir, "local_models")
        val deleted = dir.listFiles()?.all { it.delete() } ?: true
        installedModelFile = null
        updateStatus(
            LocalModelStatus(
                isModelInstalled = false,
                statusSummary = "Built-in Local AI Core active (optional model removed)"
            )
        )
        deleted
    }

    /** Called on memory-trim events; severe pressure releases the model immediately. */
    fun unloadIfIdle(nowElapsedMs: Long = SystemClock.elapsedRealtime()) {
        if (
            loadedModelFile != null &&
            nowElapsedMs - lastUsedElapsedMs >= IDLE_UNLOAD_MS
        ) {
            unloadModel("Auto-unloaded after 90s idle")
        }
    }

    fun unloadModel(reason: String = "Released by user") {
        idleUnloadJob?.cancel()
        modelScope.launch {
            closeModelResources()
            installedModelFile?.let { file ->
                updateStatus(statusForInstalledFile(file, suffix = "Standby ($reason)"))
            } ?: updateStatus(
                LocalModelStatus(statusSummary = "Built-in Local AI Core active")
            )
        }
    }

    private suspend fun ensureLoaded(file: File): Conversation {
        val existing = conversation
        if (existing != null && loadedModelFile?.absolutePath == file.absolutePath) {
            return existing
        }

        closeModelResources()
        val candidate = Engine(
            EngineConfig(
                modelPath = file.absolutePath,
                backend = Backend.CPU()
            )
        )

        // Blocking initialization runs only on modelDispatcher, never on the UI thread.
        candidate.initialize()
        engine = candidate

        return try {
            val createdConversation = candidate.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(LOCAL_MODEL_SYSTEM_INSTRUCTION)
                )
            )
            conversation = createdConversation
            loadedModelFile = file
            lastUsedElapsedMs = SystemClock.elapsedRealtime()
            updateStatus(statusForInstalledFile(file, loaded = true))
            createdConversation
        } catch (error: Exception) {
            runCatching { candidate.close() }
            engine = null
            throw error
        }
    }

    private fun scheduleIdleUnload() {
        idleUnloadJob?.cancel()
        idleUnloadJob = modelScope.launch {
            delay(IDLE_UNLOAD_MS)
            if (SystemClock.elapsedRealtime() - lastUsedElapsedMs >= IDLE_UNLOAD_MS) {
                closeModelResources()
                installedModelFile?.let { file ->
                    updateStatus(statusForInstalledFile(file, suffix = "Auto-unloaded after 90s idle"))
                }
            }
        }
    }

    /** Must be called only on modelDispatcher. */
    private fun closeModelResources() {
        idleUnloadJob?.cancel()
        idleUnloadJob = null
        runCatching { conversation?.close() }
        conversation = null
        runCatching { engine?.close() }
        engine = null
        loadedModelFile = null
        lastUsedElapsedMs = 0L
    }

    private fun deviceIneligibilityReason(file: File): String? {
        val snapshot = runCatching { DeviceResourceProfiler.captureSnapshot(context) }.getOrNull()
            ?: return "Device memory status unavailable; Built-in Local AI Core will respond."
        if (snapshot.isLowRamDevice || snapshot.totalRamMb < MIN_TOTAL_RAM_MB) {
            return "Optional local LLM requires at least 6 GB RAM; Built-in Local AI Core remains active."
        }

        val modelSizeMb = (file.length() / BYTES_PER_MB).toInt().coerceAtLeast(1)
        val requiredAvailableRamMb = requiredAvailableRamMb(modelSizeMb)
        if (snapshot.availableRamMb < requiredAvailableRamMb) {
            return "Not loaded: this model needs about $requiredAvailableRamMb MB free RAM."
        }
        return null
    }

    private fun statusForInstalledFile(
        file: File,
        loaded: Boolean = loadedModelFile?.absolutePath == file.absolutePath,
        suffix: String? = null
    ): LocalModelStatus {
        val sizeMb = (file.length() / (1024L * 1024L)).coerceAtLeast(1L)
        val base = if (loaded) {
            "Local .litertlm model loaded on demand (${file.name} · ${sizeMb} MB)"
        } else {
            "Local .litertlm model installed (${file.name} · ${sizeMb} MB · loads only during text generation)"
        }
        return updateStatus(
            LocalModelStatus(
                isModelInstalled = true,
                modelFileName = file.name,
                modelSizeMb = sizeMb,
                isLoadedInRam = loaded,
                statusSummary = listOfNotNull(base, suffix).joinToString(" · ")
            )
        )
    }

    private fun updateStatus(next: LocalModelStatus): LocalModelStatus {
        _status.value = next
        return next
    }

    companion object {
        private const val MIN_MODEL_FILE_BYTES = 1_024L
        private const val BYTES_PER_MB = 1_048_576L
        private const val MIN_TOTAL_RAM_MB = 6_144
        private const val MIN_AVAILABLE_RAM_MB = 1_536
        private const val MODEL_MEMORY_MULTIPLIER = 2
        private const val MODEL_RUNTIME_HEADROOM_MB = 512
        private const val IDLE_UNLOAD_MS = 90_000L
        private const val GENERATION_TIMEOUT_MS = 60_000L
        private const val MAX_PROMPT_CHARS = 4_000
        private const val MAX_RESPONSE_CHARS = 2_000

        internal fun requiredAvailableRamMb(modelSizeMb: Int): Int =
            maxOf(
                MIN_AVAILABLE_RAM_MB,
                modelSizeMb.coerceAtLeast(1) * MODEL_MEMORY_MULTIPLIER + MODEL_RUNTIME_HEADROOM_MB
            )

        private const val LOCAL_MODEL_SYSTEM_INSTRUCTION = """
            You are only the local phrasing layer for Krishna-Smaranam.
            The built-in local engine has already applied protection rules and selected the response.
            Rephrase only the supplied trusted local response in clear, natural language.
            Do not add facts, new advice, new scripture references, verse numbers, or quotations.
            Preserve any supplied scripture citation and quoted translation exactly.
            Do not suggest Android actions or claim that any action has been executed.
        """
    }
}
