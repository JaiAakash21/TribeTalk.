# TribeTalk — Reproducible Setup, Architecture, Test & Limitations Summary

> **Important Context:** TribeTalk is a **team Smart India Hackathon (SIH 2026, `SIH26042`) project** built primarily with `jeshu05` (`JESVANTH SABARISH V K`), plus contributions from `JaiAakash21` (`Jai Aakash S`) and an unmerged branch by `Karolin Auxilia`.  
> **Repository Note:** On `JaiAakash21/TribeTalk.`, `main` (`301afd1`) tracks the upstream team `main`/`stable-talk` line (Qwen 0.5B + `MemoryGovernor` + NCERT CNCL worksheets), while branch `jk` preserves the SIH 2026 `NIPUN`/`FLN` submission line (`fa3012b`, `510a0e0`, `04cea04`). Merging `jk` into `main` currently produces 8 content conflicts (`README.md`, `TribeTalkTtsManager.kt`, `FlnModels.kt`, `FlashcardsScreen.kt`, `FlnViewModel.kt`, `HomeScreen.kt`, `TranslationViewModel.kt`, `WorksheetsScreen.kt`), so both branches are kept intact without force-pushing.

---

## 1. Compact Architecture Diagram (`jk` Branch)

```mermaid
flowchart LR
    subgraph Voice["Live Classroom Loop (Android)"]
        Mic["Microphone Input (hi-IN)"]
        ASR["Android SpeechRecognizer (hi-IN only)"]
        NLP["HindiNlpProcessor\n(stutter dedup, danda norm, noise filter)"]
        Q["LiveUtteranceQueue\n(single-worker FIFO channel, seq 1..N)"]
        TR["TribeTalkTranslator (512-entry LRU)\n→ TribeTalkNeuralTranslator\n(209-word lexicon + 23 phrasal verbs\n+ suffix/transliteration rules)"]
        TTS["TribeTalkTtsManager\n(Ol Chiki → Devanagari phonetics\nvia Android hi-IN TextToSpeech)"]
        Mic --> ASR --> NLP --> Q --> TR --> TTS
        TTS -. "pause / resume mic" .-> ASR
    end

    subgraph Pedagogy["Offline FLN Learning Subsystem"]
        REG["NipunCurriculumRegistry\n(35 items, 6 stages, 7 domains,\n12 CGs: CG-1, CG-3–CG-13)"]
        FLN["FlnCurriculumRepository\n(46 curated flashcards)"]
        FC["FlashcardsScreen\n(Study / Quiz / Match modes,\n4-tier FlashcardImageLoader,\nFlnProgressManager)"]
        WS["Worksheet Studio\n(15 QuestionTypes, teacher edits,\nverification badges)"]
        PDF["WorksheetPdfExporter\n(native Android PdfDocument,\nA4 student sheet + answer key)"]
        FLN --> FC
        FC -- "deck → worksheet" --> WS
        REG --> WS
        WS --> PDF
    end

    subgraph Research["Isolated / Unwired Research Components"]
        IT2["IndicTrans2 320M ONNX INT8\n(Python desktop only; MIT)"]
        C17["tribetalk-native C++17\n(CMake/JNI scaffolding stubs)"]
        SLM["SlmCurriculumEngine\n(symbolic fallback; neural call is placeholder)"]
        ONNX["OnnxConformerAsr\n(no bundled weights; not wired in ViewModel)"]
    end

    TR -. "no neural call wired" .- IT2
```

### Runtime Reality vs. Research Scaffolding

| Component | Actual Behavior on `jk` (`04cea04`) | Offline Status |
| :--- | :--- | :--- |
| Live speech input (`LiveVoiceInputManager.kt`) | Wraps Android `SpeechRecognizer` with `languageCode = "hi-IN"` in both UI toggle directions (`TranslationViewModel.kt:123`). | Device/OS-dependent (requires offline Hindi speech pack; otherwise OS may use network). |
| Translation (`TribeTalkTranslator.kt` / `TribeTalkNeuralTranslator.kt`) | 512-entry LRU cache over a deterministic 209-entry Hindi–Santali lexicon, 23 phrasal-verb mappings, affix rules, and Devanagari↔Ol Chiki transliteration. `runNeuralOnnxInference()` returns `""` (placeholder). | Fully on-device, zero network. |
| Speech output (`TribeTalkTtsManager.kt`) | Translates Ol Chiki to Devanagari phonetics and plays via Android `TextToSpeech` using `Locale("hi", "IN")`. Not a native Santali acoustic voice. | Device/OS-dependent (requires Hindi TTS voice data). |
| Flashcards & Progress (`FlashcardImageLoader.kt`, `FlnProgressManager.kt`) | 46 curated `FlnCard` items, 37 bundled `ic_fln_*.xml` vector drawables, Study/Quiz/Match modes, `SharedPreferences` progress tracking, teacher-photo copy into internal app storage. | Fully on-device, zero network. |
| Worksheets & PDF (`NipunCurriculumRegistry.kt`, `WorksheetPdfExporter.kt`) | 35 `CurriculumItem` entries across 6 stages (PS-1–Grade 3), 7 domains, 12 CGs (`CG-1`, `CG-3`–`CG-13`), 15 `QuestionType` formats, native `android.graphics.pdf.PdfDocument` A4 export. | Fully on-device, zero network. |
| `SlmCurriculumEngine.kt` | `runNeuralInference()` returns `null` (`rawOutput = ""` placeholder); runs keyword-based symbolic reasoning fallback. | Symbolic fallback is offline. |
| `OnnxConformerAsr.kt` | Implemented for 80-ch log-mel + CTC decode, but not instantiated in `TranslationViewModel.kt` and no `.onnx` weights are committed. | Not active. |
| `tribetalk-native` (C++17 / JNI) | Compiles for `arm64-v8a` and `x86_64`, but `asr_engine.cpp`, `translation_engine.cpp`, and `tts_engine.cpp` are stubs returning empty results. | Compiles; inference not wired. |

---

## 2. Reproducible Setup & Demo Walkthrough

### Prerequisites
- JDK 17 or JDK 21 (verified locally with OpenJDK `21.0.10+7-LTS`)
- Android SDK Platform 34 (`compileSdk = 34`, `targetSdk = 34`, `minSdk = 26`)
- Android NDK `28.2.13676358` and CMake `3.22.1`
- Optional for desktop research models: Python 3.11+ with `numpy`, `onnxruntime`, `tokenizers`, `soundfile`, `pytest` (plus `IndicTransToolkit` for the full `tribetalk/translation/indictrans` wrapper)

### Clone, Test & Build (`jk` branch)
```powershell
git clone https://github.com/JaiAakash21/TribeTalk..git TribeTalk
cd TribeTalk
git checkout jk

# Run all 78 JVM unit tests
.\gradlew.bat testDebugUnitTest --no-daemon

# Compile native C++17 stubs + Android debug APK
.\gradlew.bat assembleDebug --no-daemon
```
*(Linux/macOS: replace `.\gradlew.bat` with `./gradlew`.)*

### Manual On-Device Demo Steps (Physical Android Device or Accelerated Emulator)
1. Install `app/build/outputs/apk/debug/app-debug.apk` with `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
2. **Translator Tab**: Tap a Hindi classroom chip (or speak Hindi with an offline Hindi speech pack installed). Verify normalized Hindi text, sequential queue ordering, Santali Ol Chiki output, and phonetic TTS playback. Test typed Santali→Hindi via keyboard input (note: live microphone ASR currently requests `hi-IN` only).
3. **Flashcards Tab**: Filter categories (`Akshar`, `Numbers`, `Animals`, `Nature`, `School & Family`, `Shapes & Space`), run **Study** (tap to reveal Ol Chiki + phonetic guide), **Quiz**, and **Match** (5-pair association), then test `+ Add Card` to verify manual Santali overrides are preserved.
4. **Worksheets Tab**: Walk `Stage → Domain → Competency → Activity Type → Count`, edit a prompt inline to mark it `TEACHER_VERIFIED`, convert a flashcard deck into a worksheet, and export a 2-page A4 PDF (Student Sheet + Teacher Answer Key).

### Model Download & Licensing Notes
- No model weights are committed to Git (`.gitignore` excludes `*.onnx`, `*.onnx.data`, `*.bin`, `*.pt`, `*.safetensors`, `staged_models/`).
- `scripts/download_and_stage_slm.py` (on `jk`) and `scripts/migrate_models_to_android.py` reference a teammate's hardcoded Windows SDK path (`C:\Users\jesva\AppData\Local\Android\Sdk\platform-tools\adb.exe`); pass/configure `adb` on `PATH` instead of relying on that literal path.
- Hugging Face license metadata checked on 2026-12-27:
  - `hari31416/indictrans2-indic-indic-dist-320M-ONNX-int8`: **MIT** (ungated).
  - `Ashraf01k/vernacular-pedagogy-santhali`: **MIT** (ungated).
  - `ai4bharat/indicconformer_stt_hi_hybrid_ctc_rnnt_large` & `indic-conformer-600m-multilingual`: **MIT** (gated=`auto`).
  - `ai4bharat/indic-parler-tts`: **Apache-2.0** (gated=`auto`).
  - `jeshu05/tribetalk-models`, `onnx-community/SmolLM2-135M-Instruct-ONNX`, `onnx-community/Qwen2.5-0.5B-Instruct`, `Xenova/mms-tts-hin`: **no `license:*` tag listed in HF API metadata** — verify upstream model cards before redistribution.
- Repository license: **not currently specified** in either `JaiAakash21/TribeTalk.` or `jeshu05/TribeTalk`.

---

## 3. Verified Test & Build Results (2026-12-27)

### Android Build & Unit Tests (`jk` @ `04cea04`)
- Host: Windows ARM64, Snapdragon X (`X126100`, 8-core Oryon), 15.6 GB RAM, OpenJDK `21.0.10+7-LTS`.
- Command: `.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon --console=plain`
- Result: **`BUILD SUCCESSFUL in 3m 46s`** (including `configureCMakeDebug`/`buildCMakeDebug` for `arm64-v8a` and `x86_64`).
- APK artifact: `app/build/outputs/apk/debug/app-debug.apk` (**62.76 MB**).
- JUnit XML totals: **78 executed, 78 passed, 0 failed, 0 skipped**:

| Suite | Passed | Scope Note |
| :--- | :---: | :--- |
| `TribeTalkTranslatorTest` | 2/2 | Cache lifecycle & empty input only (does not invoke `TribeTalkNeuralTranslator.translate()`). |
| `FlashcardFlnExperienceTest` | 16/16 | Models, preset decks, teacher overrides, quiz, matching, progress, fallbacks. |
| `FlashcardGeneratorTest` | 9/9 | Flashcard generation from inputs/decks. |
| `FlnCurriculumRepositoryTest` | 11/11 | 46-card FLN repository integrity & filtering. |
| `SlmCurriculumEngineTest` | 6/6 | Tests prompt formatting, regex JSON parser, and symbolic fallback (not neural SLM inference). |
| `LiveVoicePipelineTest` | 9/9 | FIFO queue ordering, deduplication, punctuation norm, crash resilience. |
| `NipunCurriculumTest` | 11/11 | 6-stage registry integrity, suitability checks, worksheet conversion. |
| `WorksheetGeneratorTest` | 14/14 | Deterministic synthesis across activity types & teacher edit preservation. |

### Python Pipeline Tests & Standalone Checks
- `python -m pytest tests/`: **blocked (4 collection errors)** — `ModuleNotFoundError: No module named 'soundfile'` in system Python 3.11.9 (`tts-server/venv` on the desktop folder is missing `pyvenv.cfg`).
- Standalone `tribetalk/translation/normalization.py` (`TextNormalizer`) check: **7/7 assertions passed** (Devanagari/Ol Chiki detection, script validation, danda harmonization).

### Real Offline Neural Model Smoke Run — `IndicTrans2 320M ONNX INT8` (Desktop Only)
> **Scope distinction:** This run exercises the cached standalone **research model** (`hari31416/indictrans2-indic-indic-dist-320M-ONNX-int8`, MIT) in Python — **not** the Android app's runtime engine.

- Environment: `HF_HUB_OFFLINE=1`, `onnxruntime 1.29.0`, `CPUExecutionProvider`, `intra_op_num_threads=4`, Snapdragon X (`X126100`, 8 cores, 15.6 GB RAM).
- Tokenization note: `IndicTransToolkit` (`IndicProcessor`) is **not** installed locally, so raw `tokenizer_src.json`/`tokenizer_tgt.json` were invoked directly with `<src> <tgt>` prefixes.
- Cold load (`encoder_model.onnx` + `decoder_model.onnx` + `decoder_with_past_model.onnx`): **11,429.7 ms** (earlier run: `8,675.3 ms`).
- Measured process memory after 1 warm-up + 10 phrases: **536.2 MB working set / 672.6 MB peak working set / 880.6 MB peak pagefile** (higher than the `442.8 MB` figure quoted in `README.md`).

| Direction | Latency (ms) | Input | Output (raw tokenizer, unedited) |
| :--- | ---: | :--- | :--- |
| `hin_Deva → sat_Olck` | 362.5 | `नमस्ते, आप कैसे हैं ?` | `ᱦᱚᱞᱮᱹ , ᱟᱢ ᱪᱮᱫ ᱞᱮᱠᱟ ?` |
| `hin_Deva → sat_Olck` | 268.5 | `किताब खोलो ।` | `ᱯᱚᱛᱚᱵ ᱫᱚ ᱮᱦᱚᱵ ᱢᱮ ᱾` |
| `hin_Deva → sat_Olck` | 312.3 | `सब बच्चे बैठ जाओ ।` | `ᱜᱤᱫᱽᱨᱟᱹ ᱠᱚ ᱥᱟᱱᱟᱢ ᱠᱚ ᱥᱮᱱ ᱢᱮ ᱾` |
| `hin_Deva → sat_Olck` | 237.3 | `पानी पियो ।` | `ᱫᱟᱜᱧᱟᱢ ᱢᱮ ᱾` |
| `hin_Deva → sat_Olck` | 252.4 | `मेरा नाम राम है ।` | `ᱤᱧᱟᱹᱜ ᱧᱩᱛᱩᱢ ᱨᱟᱢ ᱾` |
| `sat_Olck → hin_Deva` | 269.2 | `ᱡᱚᱦᱟᱨ, ᱪᱮᱫ ᱞᱮᱠᱟ ᱢᱮᱱᱟᱢᱟ ?` | `प्रार्थना की विधि क्या है ?` |
| `sat_Olck → hin_Deva` | 223.8 | `ᱯᱩᱛᱷᱤ ᱡᱷᱤᱡᱽ ᱢᱮ ᱾` | `किताबों को पढ़ो ।` |
| `sat_Olck → hin_Deva` | 303.8 | `ᱡᱚᱛᱚ ᱜᱤᱫᱽᱨᱟᱹ ᱫᱩᱲᱩᱵ ᱯᱮ ᱾` | `हर बच्चा बैठता है ।` |
| `sat_Olck → hin_Deva` | 224.8 | `ᱫᱟᱜ ᱧᱩᱭ ᱢᱮ ᱾` | `पानी पीएँ ।` |
| `sat_Olck → hin_Deva` | 184.4 | `ᱤᱧᱟᱜ ᱧᱩᱛᱩᱢ ᱨᱟᱢ ᱠᱟᱱᱟ ᱾` | `मेरा नाम राम है ।` |

*Observations:* All 10 outputs matched the target script (`5/5` Ol Chiki, `5/5` Devanagari), with steady-state latencies of `237.3–362.5 ms` (`hin → sat`) and `184.4–303.8 ms` (`sat → hin`). Several outputs showed semantic drift (e.g., `ᱡᱚᱦᱟᱨ` translated as `प्रार्थना` / "prayer", `ᱯᱩᱛᱷᱤ ᱡᱷᱤᱡᱽ ᱢᱮ` as `किताबों को पढ़ो` / "read the books", `बैठ जाओ` drifting to `ᱥᱮᱱ ᱢᱮ` / "go"), reinforcing why the Android app keeps neural MT isolated and uses explicit teacher-verification badges.

---

## 4. What Could Not Be Verified Locally & Known Limitations

1. **Android Emulator / Physical Device Run:** Not reproducible on this host — no physical Android device is attached over ADB, and `emulator -accel-check` reports `accel: 3` (hardware virtualization extension unsupported on this Windows ARM64 host for the `x86_64` `Pixel_6` AVD).
2. **New UI Screenshots / Demo Video:** No new emulator/device screenshots or silent video could be captured on this host. The existing `tribetalk_screen.png` in the repo root is an **earlier dark-theme prototype screenshot** displaying `< 350 MB` and `100% Offline` badges; treat it as historical UI evidence rather than a measurement or the current `jk` Compose redesign.
3. **Offline Speech Models (ASR & TTS):** Weights for `IndicConformer` ASR, `Vernacular Piper` Santali TTS, `MMS-TTS` Hindi, and `Qwen2.5-0.5B` ONNX are not present locally, so end-to-end offline speech-to-speech neural inference could not be executed.
4. **Santali Native Voice & Spoken Input:** Live voice input in `jk` configures `hi-IN` only; Santali audio playback uses Ol Chiki→Devanagari phonetic transliteration through Android's `hi-IN` `TextToSpeech` engine.
5. **Documentation Drift Found During Audit:**
   - `README.md` cites "13 Curricular Goals (CG-1 to CG-13)"; `NipunCurriculumRegistry.kt` contains 35 items covering 12 CGs (`CG-1`, `CG-3`–`CG-13`; `CG-2` absent).
   - `docs/TRIBETALK_NIPUN_CURRICULUM_COVERAGE.md` lists 22 `VERIFIED`, 3 `NEEDS_REVIEW`, 1 `UNAVAILABLE`; `NipunCurriculumRegistry.kt` currently sets all 35 `CurriculumItem` entries to `VERIFIED`.
   - `docs/TRIBETALK_FINAL_INTEGRATION_QA.md` reflects an earlier snapshot (51 tests, 5 activity formats, `Android 16 / API 36` on `realme P1 5G`, vs. `Android 14 / API 34` in `README.md` and `TRIBETALK_FLASHCARD_ENHANCEMENT_QA.md`).
   - `TribeTalkNeuralTranslator.kt` header comment claims "Over 300 Core Linguistic Vocabulary Mappings" and "zero hardcoded phrasebooks", whereas it contains a 209-entry lexicon + 23 phrasal-verb entries + affix/transliteration rules, and `runNeuralOnnxInference()` is a placeholder.
   - `TranslationViewModel.kt` clamps displayed minimum latency (`15f` live, `120f` manual, `10f` direct), so on-screen latency readouts are not raw profiler measurements.
6. **No Production Readiness Claim:** Hardware RAM ceilings, BLEU/WER accuracy, and `2 GB RAM` classroom stability are not claimed from this session's measurements.
