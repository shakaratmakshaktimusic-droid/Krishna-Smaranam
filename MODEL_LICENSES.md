# On-Device AI Models, Licenses & Verification

AI Content Guard uses a 4-stage on-device architecture with full license transparency and SHA-256 verification before activating any imported model file.

---

## Bundled On-Device Components (Included in APK)

### Stage 3 — Google ML Kit Text Recognition v2 (Latin + Devanagari)
- **Artifacts**: `com.google.mlkit:text-recognition:16.0.1`, `com.google.mlkit:text-recognition-devanagari:16.0.1`
- **Runtime**: 100% offline, bundled inside APK, zero cloud calls.
- **License**: Google ML Kit SDK Terms of Service / Apache License 2.0 (bundled models).
- **Capabilities**: Extracts visible text from video frames, thumbnails, subtitles, and images in Latin and Devanagari scripts.

### Stage 4 — Multilingual & Obfuscation-Resistant Contextual Text Classifier
- **Implementation**: Native Kotlin (`com.example.ai.ContextualTextAnalyzer`).
- **Capabilities**: Detects explicit, suggestive, kissing/intimate terms, multilingual slang (English, Hindi/Devanagari, Hinglish, Spanish, French, Portuguese, Indonesian, Arabic), leetspeak, homoglyphs, spaced letters, and URL-encoded queries while suppressing false positives on medical, anatomy, sports/swimming, history, and everyday phrases.

---

## Importable LiteRT Visual Models (`.tflite`)

Because pre-trained visual neural network weights are large (10–80 MB) and must be sourced from verified upstream repositories with matching licenses, AI Content Guard ships with the real **Google LiteRT runtime (`com.google.ai.edge.litert:litert:1.4.0`)** and a verified local importer (**AI Engine → Import .tflite**).

### Stage 1 — Fast Quantized Visual Screener
- **Recommended compatible model**: `nsfw_model` MobileNetV2 (224x224, INT8/UINT8 or FLOAT32 `.tflite`).
- **Expected output labels**:
  - 5-class (`drawings`, `hentai`, `neutral`, `porn`, `sexy`), OR
  - 2-class (`safe`, `unsafe`).
- **Upstream License**: MIT License (GantMan `nsfw_model` repository).
- **Validated capabilities**: Strong on explicit nudity, pornography, hentai, and overtly sexualized imagery.
- **Known limitation**: Lower precision on clothed kissing or romantic intimacy scenes; pair with Stage 2 and OCR/contextual stages.

### Stage 2 — Deep Visual / Intimacy Scene Verifier (Lazy-Loaded)
- **Recommended compatible model**: Fine-tuned 224x224 or 299x299 `.tflite` classifier trained on 4 classes (`safe`, `suggestive`, `kissing_intimate`, `explicit`) or 5 classes.
- **Upstream License**: Depends on chosen open-source weights (verify MIT / Apache-2.0 license before importing).
- **Behavior**: Lazy-loaded only when Stage 1 produces borderline confidence or a scene change occurs, and unloaded automatically on Android `onTrimMemory()` low-memory events.

---

## Integrity Verification

Every imported `.tflite` file is checked by `ModelFileManager` before activation:
1. Confirms valid TensorFlow Lite / LiteRT FlatBuffer magic signature (`"TFL3"` at offset 4).
2. Computes and records its **SHA-256 checksum** in the local Room `ai_models` table.
3. Instantiates a LiteRT `Interpreter` to validate input/output tensor shapes before accepting the file.
4. `BlocklistUpdateWorker` periodically re-verifies stored `.tflite` files against their recorded SHA-256 digests.
