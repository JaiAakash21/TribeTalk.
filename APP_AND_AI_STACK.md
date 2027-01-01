# TribeTalk: Application & AI Stack Specification

> **Platform:** Android 8.0+ (API 26) to Target Android 14 (API 34)  
> **Primary Implemented Scope:** Offline Hindi (`hi`, Devanagari) ↔ Santali (`sat`, Ol Chiki) curated/memory-backed text translation, teacher review, and NIPUN Bharat FLN flashcards/worksheets.  
> **Planned (Not Implemented):** Ho (`hoc`) and Mundari (`unr`) language enum entries only.

---

## 1. Android Application Stack

- **Gradle:** `8.14.3` (`gradle/wrapper/gradle-wrapper.properties`)
- **Android Gradle Plugin (AGP):** `8.5.2`
- **Kotlin:** `2.0.21` with Compose compiler plugin
- **Java / JVM Target:** `JavaVersion.VERSION_17` (compiled in this session with Microsoft OpenJDK `21.0.10` ARM64)
- **SDK:** `minSdk 26`, `compileSdk 34`, `targetSdk 34`
- **UI:** Jetpack Compose (`androidx.compose:compose-bom:2024.10.00`), Material 3, Deep Indigo (`#312E81` / `#4F46E5`), Teal (`#0D9488`), Amber (`#D97706`)
- **Images & SVG:** Coil Compose `2.6.0`, Coil SVG `2.6.0`, `com.caverock:androidsvg-aar:1.4`
- **Optional ML Runtime:** `com.microsoft.onnxruntime:onnxruntime-android:1.18.0` (used only when external ONNX weights are pushed to app-scoped storage)
- **Testing:** `junit:junit:4.13.2`, `org.json:json:20231013`
- **Permissions:** `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS` (no `INTERNET` permission)

---

## 2. Offline Translation & Validation Stack (Default APK)

The default APK contains **zero `.onnx` neural weights**. Core classroom translation runs 100% offline via:
- `TranslationModels.kt` — `Language`, `EducationalCategory`, `TranslationProvenance`, `TranslationConfidence` (heuristic categories, not calibrated probabilities), `ValidationStatus`, `TranslationRequest`, `TranslationResult`, `TranslationEntry`, `TranslationEngine`.
- `TextNormalizer.kt` — Unicode NFC normalization, whitespace/punctuation cleanup, script detection, ASCII-hyphen flagging for Santali Ol Chiki.
- `CsvTranslationMemoryRepository.kt` — Atomic RFC-4180 CSV persistence with `930` bundled baseline rows (`curated_hi_sat.csv`) and local teacher overrides (`teacher_memory.csv`).
- `OfflineTranslationEngine.kt` — Deterministic precedence engine with explicit unsupported-input reporting and reverse-translation ambiguity disclosure.
- `TribeTalkNeuralTranslator.kt` — Holds curated phrase/lexicon maps (209 lexicon entries: 190 Devanagari keys, 19 Hinglish keys, 36 ambiguous reverse collisions; 36 Hindi phrases; 20 Santali phrases) and optional `NmtEngine` wrapper.

---

## 3. Optional External Neural Models (Not Bundled)

These models are **not** present in Git or the APK. Without them, TribeTalk runs cleanly via the deterministic offline translation engine, Android `SpeechRecognizer` (for Hindi where available), and deterministic FLN worksheet planning:

| Stage | Architecture | Status in Repo/APK | Runtime Behavior When Absent |
| :--- | :--- | :--- | :--- |
| **ASR (Hindi)** | IndicConformer CTC INT8 ONNX | Not bundled | Falls back to Android `SpeechRecognizer` (`hi-IN`); reports offline vs network-dependent |
| **ASR (Santali)** | IndicConformer CTC INT8 ONNX | Not bundled | Reports unavailable; Ol Chiki text input remains available |
| **NMT (Hi ↔ Sat)** | IndicTrans2 320M INT8 pruned ONNX | Not bundled | Uses `OfflineTranslationEngine` curated TM + phrase/lexicon fallback |
| **TTS (Hindi)** | Meta MMS-TTS ONNX / Android `hi-IN` TTS | ONNX not bundled | Uses Android `TextToSpeech` only when `hi-IN` voice data is verified installed |
| **TTS (Santali)** | Vernacular Piper VITS ONNX / recorded clips | Not bundled (`0` clips) | Reports **Unavailable**; displays Ol Chiki text (never disguises Hindi TTS as Santali) |
| **SLM (FLN)** | Qwen2.5-0.5B-Instruct INT8 ONNX | Only tokenizer/config JSONs tracked; no `.onnx` | Uses `DeterministicActivityPlanner` |

> [!WARNING]
> **Re-evaluation Note on Neural Models:** Large encoder-decoder/SLM models (100 MB–488 MB each) were not benchmarked on a 2 GB RAM tablet in this session. Do not claim they fit or meet the 3-second latency target until verified on physical hardware.

---

## 4. FLN Curriculum & Asset Audit (Reconciled)

- **`FlnCurriculumRepository.kt`:** Contains **`103`** `FlnCard` definitions (prior docs incorrectly stated `120+`).
- **`app/src/main/assets/fln_svg_corpus/`:** Contains **`82`** `.svg` files on disk and **`82`** indexed entries in `manifest.json` (`0` unindexed, `0` missing!):
  - **`23` OpenMoji-pattern SVGs** (`viewBox="0 0 72 72"`, `id="emoji"`): attributed in `manifest.json` and **Settings** to **OpenMoji** (HfG Schwäbisch Gmünd, https://openmoji.org) under **CC BY-SA 4.0** (https://creativecommons.org/licenses/by-sa/4.0/).
  - **`59` custom `100×100` SVGs** (including `tokens/sun.svg` and `tokens/moon.svg`, now indexed as `svg_token_sun` / `svg_token_moon`): labeled `"Repository custom vector (prior manifest stated Open Source / CC0 — confirm upstream provenance)"`.
- **`app/src/main/assets/flashcards/`:** Contains `61` WebP images (upstream provenance unrecorded).
- **`app/src/main/assets/audio/sat/manifest.json`:** Contains `0` bundled Santali recordings; local consented teacher recordings are supported via `RecordedPhraseAudioStore`.
