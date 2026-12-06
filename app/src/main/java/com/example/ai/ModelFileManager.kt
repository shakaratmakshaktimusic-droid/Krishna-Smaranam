package com.example.ai

import android.content.Context
import android.net.Uri
import com.example.data.AiModelEntity
import com.example.data.ModelReadiness
import com.example.data.ModelStage
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

data class ModelImportOutcome(
    val success: Boolean,
    val message: String,
    val updatedEntity: AiModelEntity? = null
)

/**
 * Manages verified local storage of LiteRT (.tflite) model weights inside internal app storage.
 *
 * Security & Integrity:
 * - Validates FlatBuffer "TFL3" header signature before acceptance
 * - Computes SHA-256 digest of every imported model
 * - Verifies LiteRT Interpreter graph loading before replacing any active model
 * - Never executes arbitrary code (.dex/.jar/.so); loads pure LiteRT tensor graphs only
 */
class ModelFileManager(
    private val context: Context,
    private val visualClassifier: LiteRtVisualClassifier
) {
    private val modelsDir: File
        get() = File(context.filesDir, "models").apply { if (!exists()) mkdirs() }

    fun getStage1ModelFile(): File = File(modelsDir, "stage1_nsfw_mobilenetv2.tflite")

    fun getStage2ModelFile(): File = File(modelsDir, "stage2_intimacy_verifier.tflite")

    fun importLocalModelFromUri(
        stage: ModelStage,
        sourceUri: Uri,
        expectedSha256: String? = null
    ): ModelImportOutcome {
        val targetFile = when (stage) {
            ModelStage.STAGE1_FAST_VISUAL -> getStage1ModelFile()
            ModelStage.STAGE2_DEEP_VERIFIER -> getStage2ModelFile()
            else -> return ModelImportOutcome(false, "Selected stage uses bundled on-device engine.")
        }

        val tempFile = File(modelsDir, "${targetFile.name}.tmp")
        return try {
            val inputStream = context.contentResolver.openInputStream(sourceUri)
                ?: return ModelImportOutcome(false, "Unable to read selected file.")

            val sha256 = copyAndHash(inputStream, tempFile)

            if (!hasValidTfliteMagicHeader(tempFile)) {
                tempFile.delete()
                return ModelImportOutcome(
                    false,
                    "File is not a valid TensorFlow Lite / LiteRT (.tflite) FlatBuffer model."
                )
            }

            if (!expectedSha256.isNullOrBlank() && !sha256.equals(expectedSha256.trim(), ignoreCase = true)) {
                tempFile.delete()
                return ModelImportOutcome(
                    false,
                    "SHA-256 verification failed. Expected ${expectedSha256.take(12)}..., got ${sha256.take(12)}..."
                )
            }

            val inspection = visualClassifier.inspectModelFileValidity(tempFile)
            if (inspection.isFailure) {
                tempFile.delete()
                return ModelImportOutcome(
                    false,
                    "LiteRT rejected this model graph: ${inspection.exceptionOrNull()?.message ?: "incompatible op/tensor"}"
                )
            }

            val (inputSize, classCount) = inspection.getOrThrow()
            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            val entity = if (stage == ModelStage.STAGE1_FAST_VISUAL) {
                AiModelEntity(
                    stage = stage.name,
                    modelName = "Installed Stage 1 LiteRT Classifier (${inputSize}x${inputSize})",
                    fileName = targetFile.name,
                    filePath = targetFile.absolutePath,
                    sha256 = sha256,
                    licenseName = "User-imported verified .tflite (check upstream MIT/Apache-2.0 license)",
                    labelsDescription = "$classCount output classes (mapped to Safe / Suggestive / Explicit)",
                    knownLimitations = "On-device visual accuracy depends on imported model training set; kissing/intimate scenes benefit from Stage 2 verifier.",
                    inputSize = inputSize,
                    readiness = ModelReadiness.READY.name
                )
            } else {
                AiModelEntity(
                    stage = stage.name,
                    modelName = "Installed Stage 2 Deep Verifier (${inputSize}x${inputSize})",
                    fileName = targetFile.name,
                    filePath = targetFile.absolutePath,
                    sha256 = sha256,
                    licenseName = "User-imported verified .tflite (check upstream license)",
                    labelsDescription = "$classCount output classes (lazy-loaded on borderline or scene-cut frames)",
                    knownLimitations = "Lazy-loaded only when Stage 1 is uncertain or a video scene cut triggers burst inspection.",
                    inputSize = inputSize,
                    readiness = ModelReadiness.READY.name
                )
            }

            ModelImportOutcome(
                success = true,
                message = "Verified & installed (${inputSize}x${inputSize}, $classCount classes, SHA-256 ${sha256.take(10)}...)",
                updatedEntity = entity
            )
        } catch (t: Throwable) {
            tempFile.delete()
            ModelImportOutcome(false, "Import failed: ${t.message ?: "unknown error"}")
        }
    }

    fun hasValidTfliteMagicHeader(file: File): Boolean {
        if (!file.exists() || file.length() < 16L) return false
        val header = ByteArray(8)
        file.inputStream().use { stream ->
            if (stream.read(header) < 8) return false
        }
        // Standard TFLite FlatBuffer identifier is "TFL3" at bytes 4..7
        return header[4] == 'T'.code.toByte() &&
            header[5] == 'F'.code.toByte() &&
            header[6] == 'L'.code.toByte() &&
            header[7] == '3'.code.toByte()
    }

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun copyAndHash(input: InputStream, destination: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        input.use { src ->
            destination.outputStream().use { dst ->
                while (true) {
                    val read = src.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                    dst.write(buffer, 0, read)
                }
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
