# TribeTalk (ट्राइबटॉक / ᱴᱨᱟᱭᱤᱵᱽᱴᱚᱠ)

**Offline-first Mother Tongue-Based Multilingual Education (MTB-MLE) classroom translation & FLN application for Hindi (`हिन्दी` / Devanagari) and Santali (`ᱥᱟᱱᱛᱟᱲᱤ` / Ol Chiki).**

- **Team:** Alchemists
- **Origin:** Smart India Hackathon (SIH) 2026
- **Recorded Problem Statement:** **SIH26042** — *AI-Powered Vernacular Pedagogy and Real-Time Translation Tool for Mother Tongue-Based Primary Education* (verified from repository branch `origin/jk:README.md`; organization: **Government of Jharkhand**, theme: **Smart Education**, category: **Software**)
- **Repository:** `https://github.com/jeshu05/TribeTalk.git` (referenced by `TribeTalk Repo Setup Guide.md` in `JaiAakash21/TribeTalk`)

> [!IMPORTANT]
> **Truthful Scope & Verification Notice**
> - **Offline text translation MVP:** Implemented via curated phrase/lexicon rules and persistent, teacher-validated translation memory (`930` bundled baseline entries). It is **not** general-purpose neural translation unless optional external ONNX weights are installed on device.
> - **Santali voice output:** **Not bundled / unavailable on standard Android TTS.** TribeTalk never disguises Hindi TTS as Santali speech. Ol Chiki text is shown as the explicit student-facing fallback, with an optional opt-in Hindi-voice phonetic hint clearly labeled as *NOT Santali*.
> - **Optional ONNX models** (IndicConformer ASR, IndicTrans2 NMT, Qwen 2.5 0.5B SLM) are **not** included in this repository or APK.
> - **Target hardware (2 GB RAM tablets / ≤ 3 s end-to-end latency):** **Not verified** on a physical Android device in this build environment.

---

## Implemented Features

1. **Offline Hindi ↔ Santali Classroom Translator (`Translate`)**
   - Deterministic precedence: **Teacher Approved → Curated CSV Entry → Built-in Curated Phrase → Single-Word Curated Lexicon → Optional On-Device Neural NMT (if installed) → Community Corpus (`CC-BY-2.0-FR`, flagged for review) → Word-by-Word Heuristic Fallback (unknown words preserved verbatim) → Explicit Unsupported Result**.
   - Transparent provenance badges, heuristic confidence labels (never fabricated percentages), unsupported-term chips, reverse-translation ambiguity notes, real `System.nanoTime()` latency display, and Unicode NFC normalization preserving Devanagari and Ol Chiki (`U+1C50`–`U+1C7F`).
   - Fullscreen **Student View** (`StudentDisplayDialog`) for high-contrast, distraction-free classroom display on phones and tablets.
   - Always-accessible text input bar with Clear button and curated classroom quick prompts.
2. **Translation Memory & Teacher Review (`Memory`)**
   - RFC-4180 CSV-backed persistence (`filesDir/translation_memory/teacher_memory.csv`) with atomic temp-file-then-rename writes.
   - Separate **All Phrases** and **Review Queue** sub-tabs, search, direction/category/status filters, add/edit/approve/reject/delete workflows, and blank/length validation.
   - Local SAF CSV **Import** (with schema, size, row, duplicate, and language validation; imports default to pending review) and **Export**.
   - Honest disclosure: Teacher Review is a **local classroom workflow without login or RBAC**.
3. **Truthful Speech Input & Output (`Settings` Diagnostics)**
   - Microphone permission (`RECORD_AUDIO`) is requested **only on tap**, never at launch.
   - Speech input checks on-device IndicConformer ONNX files first, then falls back to Android `SpeechRecognizer` for Hindi (preferring `createOnDeviceSpeechRecognizer` on API 31+ when available; otherwise truthfully reporting that offline recognition is not guaranteed).
   - Recognized speech is shown in an **editable review box** before translating.
   - Hindi TTS verifies `hi-IN` availability via `isLanguageAvailable` before playing (no silent fallback to default locale).
   - Santali playback checks **(1) consented local teacher-recorded clips** (`filesDir/audio/sat/`, max 15 s, recorded on tap from **Memory** with explicit consent confirmation and never uploaded), **(2) bundled recorded phrase assets** (`assets/audio/sat/manifest.json`, currently `0` recordings), and **(3) native Android `sat`/`sat-IN` TTS**; otherwise displays an explicit unavailable message and Ol Chiki text fallback.
4. **NIPUN Bharat FLN Flashcards & NCERT Worksheets (`Cards`, `Sheets`)**
   - `103` `FlnCard` definitions across literacy & numeracy categories with `82` SVG files (`82/82` indexed in `manifest.json`; `23` OpenMoji CC BY-SA 4.0 + `59` custom vectors) and `61` WebP legacy images.
   - Interactive explore, hands-on, and quiz modes.
   - `2`-page A4 bilingual vector PDF export (`WorksheetPdfExporter`) using Android `PdfDocument` and `FileProvider`.
   - Deterministic activity planner works offline without Qwen 0.5B weights.
5. **Settings & Offline Diagnostics (`Settings`)**
   - Live status checks for optional ONNX models, speech recognition, Hindi/Santali TTS, dataset counts & license attribution, CSV import/export, clearing teacher-added entries, privacy disclosures, and app version.

---

## Supported Languages & Extensibility

| Language | Code | Script | Text Translation | Speech Input | Speech Output | Status |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Hindi** | `hi` | Devanagari | Implemented | On-device ONNX (if installed) or Android `SpeechRecognizer` | Android TTS (`hi-IN`, when installed) | **Implemented** |
| **Santali** | `sat` | Ol Chiki | Implemented (curated/corpus/heuristic scope) | Requires optional Santali ONNX model (not bundled) | **Unavailable** unless native voice or recorded clips installed | **Text Implemented / Audio Blocked** |
| **Ho** | `hoc` | Warang Citi | Architecture enum only | Not implemented | Not implemented | **Planned (Not Implemented)** |
| **Mundari** | `unr` | Devanagari / Mundari Bani | Architecture enum only | Not implemented | Not implemented | **Planned (Not Implemented)** |

---

## Tech Stack & Repository Layout

- **Android App (`:app`):** Kotlin `2.0.21`, Jetpack Compose (BOM `2024.10.00`), Material 3, Android Gradle Plugin `8.5.2`, Gradle `8.14.3`, `minSdk 26`, `compileSdk 34`, `targetSdk 34`, JVM target `17` (built with JDK `21.0.10`), ONNX Runtime Android `1.18.0`, Coil `2.6.0` + `androidsvg-aar:1.4`.
- **No `INTERNET` permission**, `allowBackup="false"`, no `usesCleartextTraffic`.
- **Optional Python reference layer (`tribetalk/`, `tests/`, `scripts/`):** Requires Python dependencies from `requirements.txt` (including `pyarrow`).
- **Optional C++17 native stubs (`tribetalk-native/`):** Intentionally **not** linked into the APK; engines are stubs without ONNX Runtime linked.

```text
TribeTalk/
├── app/src/main/assets/
│   ├── audio/sat/manifest.json              # Empty truthful manifest (0 bundled recordings)
│   ├── flashcards/                          # 61 WebP flashcard images
│   ├── fln_svg_corpus/                      # 82 SVG files (80 manifest entries)
│   └── translation_memory/curated_hi_sat.csv # 930 provenance-tracked entries
├── app/src/main/java/org/tribetalk/
│   ├── audio/                               # SpeechModels, SpeechInputController, OnnxConformerAsr, TribeTalkTtsManager, AudioRecorder
│   ├── core/
│   │   ├── translation/                     # TranslationModels, TextNormalizer, TranslationMemoryRepository, OfflineTranslationEngine
│   │   ├── memory/                          # MemoryGovernor, MemoryHud
│   │   ├── orchestration/                   # ResourceOrchestrator
│   │   ├── NativePipeline.kt                # Optional JNI bridge (fails gracefully without .so)
│   │   ├── NmtEngine.kt                     # Optional IndicTrans2 ONNX wrapper
│   │   ├── TribeTalkNeuralTranslator.kt     # Curated phrase/lexicon source + optional NMT wrapper
│   │   └── TribeTalkTranslator.kt           # Backward-compatible facade + LRU cache
│   ├── curriculum/                          # ActivitySpec, QwenLocalModel (optional), deterministic planner & validators
│   ├── fln/                                 # FLN models, 103-card repo, ActivityIR, PDF worksheet exporter
│   └── ui/                                  # Compose theme (Deep Indigo, Teal, Amber), screens, components
├── app/src/test/java/org/tribetalk/         # JVM unit test suite
├── models/                                  # Config/tokenizer JSONs for Qwen only; no .onnx weights bundled
├── scripts/                                 # External model download/quantization/ADB push utilities
├── tribetalk/ & tests/                      # Python reference pipeline & pytest suite
└── tribetalk-native/                        # Unlinked C++17 stub core
```

---

## Build, Test & APK Instructions (Windows PowerShell)

```powershell
# Set Android SDK path if ANDROID_HOME is not globally configured
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME

# Verify Gradle version
.\gradlew.bat --version

# Run JVM unit tests, compile Android UI instrumentation tests, assemble debug APK, and run Android Lint
.\gradlew.bat --no-daemon "-Pkotlin.compiler.execution.strategy=in-process" testDebugUnitTest compileDebugAndroidTestKotlin assembleDebug lintDebug

# Optional: build smaller per-ABI APKs (arm64-v8a, armeabi-v7a, x86_64) plus universal APK
.\gradlew.bat --no-daemon "-Pkotlin.compiler.execution.strategy=in-process" -PsplitAbis=true assembleDebug
```

Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`.  
Install on a connected physical Android device (API 26+):
```powershell
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

See **[SETUP_GUIDE.md](SETUP_GUIDE.md)**, **[docs/PHYSICAL_DEVICE_TEST_GUIDE.md](docs/PHYSICAL_DEVICE_TEST_GUIDE.md)**, **[docs/DATASET_AND_LICENSES.md](docs/DATASET_AND_LICENSES.md)**, and **[docs/MODEL_FEASIBILITY.md](docs/MODEL_FEASIBILITY.md)**.

---

## Dataset Summary & Attribution

`app/src/main/assets/translation_memory/curated_hi_sat.csv` contains **930 unique entries** (`910` Hindi → Santali, `20` Santali → Hindi; `0` teacher-approved by default):

| Provenance | License | Total | `CURATED` | `PENDING_REVIEW` | `NEEDS_REVIEW` |
| :--- | :--- | ---: | ---: | ---: | ---: |
| `CURATED_PHRASE` (main branch) | `APACHE-2.0` | 56 | 49 | 0 | 7 |
| `CURATED_SEED` (`origin/jk-branch` seed 61) | `APACHE-2.0` | 57 | 47 | 0 | 10 |
| `COMMUNITY_CORPUS` (Tatoeba direct links) | `CC-BY-2.0-FR` | 817 | 0 | 801 | 16 |
| **Total** | | **930** | **96** | **801** | **33** |

- **Tatoeba Attribution:** Community parallel sentences sourced from [Tatoeba](https://tatoeba.org) are licensed under **CC-BY-2.0-FR**, with exact `hin:...|sat:...` pair IDs preserved in the `source_id` column.
- **OpenMoji Attribution (`CC BY-SA 4.0`):** `23` `72×72` FLN icons are attributed to **OpenMoji** (HfG Schwäbisch Gmünd, https://openmoji.org) under **CC BY-SA 4.0** (https://creativecommons.org/licenses/by-sa/4.0/), both in `manifest.json` and in-app under **Settings → Dataset & License Attribution**.
- **FLN Vocabulary Gaps:** `ENCOURAGEMENT` has `3` recategorized baseline entries (`TT-V2-SEED-0020`, `TT-V2-SEED-0021`, `TT-V2-TAT-00259`); `ATTENDANCE` has `0` entries; `COLOURS_SHAPES` has `2` entries.
- **Native Speaker Certification:** No entries in the bundled baseline have external certified fluent-speaker validation. Review flags (`33` `NEEDS_REVIEW`) identify ASCII hyphens in Santali (`14` rows), borderline length ratios, and `1` potentially mismatched Tatoeba gloss (`TT-V2-TAT-00598`).

---

## Reproducible Classroom Demonstration Flow

Using phrases verified to exist in `curated_hi_sat.csv`:

1. **Explain the language barrier:** Hindi-speaking primary teachers communicating with Santali-speaking learners (SIH26042).
2. **Offline Hindi → Santali translation:** Enable airplane mode, open **Translate**, and tap or type `किताब निकालो` (expected curated output: `ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ`, `CURATED_PHRASE`). Try `घेरे में बैठो` and `ध्यान से सुनो`.
3. **Supported Santali → Hindi reverse translation:** Tap the swap button and translate `ᱡᱚᱦᱟᱨ` → `नमस्ते`. Also try a single ambiguous word such as `ᱫᱟᱜ` to show the ambiguity warning (`पानी` / `बारिश`).
4. **Unsupported phrase handling:** Translate `क्वांटम यांत्रिकी` to verify TribeTalk returns an explicit **Unsupported** card instead of fabricating a transliteration.
5. **Teacher correction & approval:** Tap **Add Translation** / **Review / Edit**, enter a translation, tap **Approve**, and verify the card badge updates to **Teacher Approved**.
6. **Persistence across restart:** Close and reopen the app, re-translate the same phrase, and verify it resolves from **Teacher Approved** memory offline. Check **Memory → Review Queue** to inspect pending Tatoeba/flagged rows.
7. **Student View:** Tap **Student** on a translation card to display large, distraction-free Ol Chiki text.
8. **Voice & honest limitations:** Open **Settings** to inspect live speech recognition and TTS availability. If no Santali voice/recording pack is installed, confirm that tapping playback reports Santali audio unavailable and retains Ol Chiki text as the fallback.

---

## Privacy & Security

- No `INTERNET` permission in `AndroidManifest.xml`; core workflows operate completely offline.
- `android:allowBackup="false"` and no cleartext HTTP configuration.
- `RECORD_AUDIO` requested only when the teacher taps the microphone; audio is never recorded in the background or persisted to disk.
- If the device uses Android's network-backed system `SpeechRecognizer` (because no offline Hindi voice pack or ONNX model is installed), Android itself may transmit audio to the system recognition provider.
- Teacher Review mode has no authentication or RBAC — it is a local device workflow.
- **License file note:** While existing docs state Apache-2.0, no standalone root `LICENSE` file is currently present in this repository.

---

## Future Work

- Physical-device benchmarking and Ol Chiki glyph verification on a `2 GB` RAM Android tablet.
- Consented human-recorded Santali classroom phrase audio pack populated into `assets/audio/sat/` and `manifest.json`.
- Fluent Santali educator review of the `32` `NEEDS_REVIEW` and `802` `PENDING_REVIEW` entries, plus filling `ATTENDANCE`, `ENCOURAGEMENT`, and `COLOURS_SHAPES` gaps.
- Re-evaluating optional lightweight on-device ASR/NMT/TTS models only after measuring real target-hardware RAM and latency.
- Implementing datasets, script fonts, and tests for **Ho** (`hoc`) and **Mundari** (`unr`).
- Adding a root `LICENSE` file and reconciling `fln_svg_corpus` licensing metadata (`Open Source / CC0` vs `OpenMoji CC BY-SA 4.0`).
