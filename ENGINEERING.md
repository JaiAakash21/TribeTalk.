# TribeTalk: Engineering & Architecture Specification

> **Engineering Focus:** Truthful Offline-First MTB-MLE Classroom Software, Local Teacher-Validated Translation Memory, Low-Resource Safeguards & Clear Capability Disclosures  
> **Target Environment (Unverified on Hardware):** Low-cost Android tablets (`~2 GB` RAM, Android 8.0+ / API 26+)

---

## 1. Component Architecture

```mermaid
flowchart TB
    UI["Jetpack Compose UI (Deep Indigo / Teal / Amber)"]
    subgraph Screens["MainAppScreen (Adaptive NavigationBar / NavigationRail)"]
        H["HomeScreen (Translate + Student View + Review Dialog)"]
        M["TranslationMemoryScreen (Phrasebook + Review Queue + SAF CSV)"]
        F["FlashcardsScreen (103 FlnCards, 82 SVGs)"]
        W["WorksheetsScreen (NCERT 2-Page A4 PDF)"]
        S["SettingsScreen (Live Diagnostics + Attribution + Privacy)"]
    end

    UI --> Screens
    H --> TVM["TranslationViewModel"]
    M --> TVM
    S --> TVM
    F --> FVM["FlnViewModel"]
    W --> FVM

    TVM --> TF["TribeTalkTranslator Facade + LRU Cache"]
    TF --> OTE["OfflineTranslationEngine"]
    OTE --> TMR["CsvTranslationMemoryRepository"]
    TMR --> ASSET["assets/translation_memory/curated_hi_sat.csv (930 rows)"]
    TMR --> USER["filesDir/translation_memory/teacher_memory.csv (Atomic CSV)"]
    OTE --> LEX["TribeTalkNeuralTranslator Curated Lexicon & Phrases"]
    OTE -. "Only if external ONNX files exist" .-> NMT["NmtEngine (IndicTrans2 ONNX)"]

    TVM --> SIC["AndroidSpeechInputController"]
    SIC -. "Only if external ONNX files exist" .-> ASR["OnnxConformerAsr"]
    SIC --> SR["Android SpeechRecognizer (hi-IN, API 31+ on-device preferred)"]

    TVM --> TTS["TribeTalkTtsManager (Truthful Playback)"]
    FVM --> TTS
    TTS --> SATPACK["LocalSantaliAudioAssetProvider (0 recordings bundled)"]
    TTS --> ATTS["Android TextToSpeech (hi-IN verified; sat only if native)"]

    FVM --> QLM["QwenLocalModel (optional ONNX) / DeterministicActivityPlanner"]
    FVM --> PDF["WorksheetPdfExporter (Android PdfDocument + FileProvider)"]
    GOV["MemoryGovernor (Sequential Stage Leasing)"] -.-> ASR
    GOV -.-> NMT
    GOV -.-> QLM
```

---

## 2. Offline Translation Pipeline

```mermaid
flowchart TD
    IN["Input Text + Source/Target Language"] --> VAL{"Valid supported pair\nnon-empty, <= 500 chars?"}
    VAL -- No --> UNSUP["Return UNSUPPORTED\n(explicit errorMessage)"]
    VAL -- Yes --> NORM["TextNormalizer.normalize\n(Unicode NFC, trim, collapse spaces, preserve Ol Chiki)"]
    NORM --> TA{"1. Teacher-Approved\nexact match in TM?"}
    TA -- Yes --> RES_TA["TEACHER_APPROVED\nHeuristic: Teacher-validated\nneedsReview = false"]
    TA -- No --> CUR{"2. Curated CSV or\nbuilt-in phrase exact match?"}
    CUR -- Yes --> RES_CUR["CURATED_PHRASE / CURATED_SEED\nFlagged if ASCII hyphen in Santali"]
    CUR -- No --> LEX1{"3. Single-word curated\nlexicon exact match?"}
    LEX1 -- Yes --> RES_LEX1["CURATED_LEXICON\n(Discloses ambiguity on sat -> hi)"]
    LEX1 -- No --> NMT{"4. External IndicTrans2\nONNX installed & allowed?"}
    NMT -- Output --> RES_NMT["ON_DEVICE_NMT\nneedsReview = true"]
    NMT -- Absent/Fail --> COMM{"5. Community corpus\n(Tatoeba CC-BY-2.0-FR) match?"}
    COMM -- Yes --> RES_COMM["COMMUNITY_CORPUS\nneedsReview = true + source_id"]
    COMM -- No --> NUM{"Pure numeral?"}
    NUM -- Yes --> RES_NUM["Passthrough numeral"]
    NUM -- No --> WBW["6. Phrase + Word-by-Word\ncurated lexicon lookup"]
    WBW --> HIT{"Any content word\nmatched?"}
    HIT -- Yes --> RES_PART["DICTIONARY_FALLBACK\nLOW_HEURISTIC_PARTIAL, needsReview = true\nUnknown terms preserved verbatim in unsupportedTerms"]
    HIT -- No --> UNSUP2["UNSUPPORTED\ntranslatedText = empty\nNo fake transliteration"]
```

---

## 3. Teacher Validation & Translation Memory Workflow

```mermaid
flowchart LR
    T["Teacher enters or speaks phrase"] --> RES["TranslationResult shown\n(provenance + review flag)"]
    RES --> REV["Teacher taps Review / Edit\nor Add Translation"]
    REV --> VAL{"Source & target non-blank\n<= 500 chars?"}
    VAL -- No --> ERR["Inline validation error\n(approval blocked)"]
    VAL -- Yes --> ACT{"Save Draft or Approve?"}
    ACT -- Draft --> P["PENDING_REVIEW"]
    ACT -- Approve --> A["TEACHER_APPROVED"]
    P --> STORE["Atomic write to teacher_memory.csv"]
    A --> STORE
    STORE --> INV["TribeTalkTranslator.notifyMemoryChanged()\n(LRU cache cleared)"]
    INV --> REUSE["Subsequent offline translations\nprefer TEACHER_APPROVED entry"]
```

---

## 4. Speech Input & Output Workflow

```mermaid
flowchart TD
    MIC["Teacher taps Microphone"] --> PERM{"RECORD_AUDIO granted?"}
    PERM -- No --> REQ["Request permission on demand"]
    REQ -- Denied --> DEN["Error banner; text mode stays available"]
    PERM -- Yes --> CAP{"Detect input capability"}
    CAP -- ONNX present --> OASR["AudioRecorder -> OnnxConformerAsr (offline)"]
    CAP -- API 31+ on-device hi-IN --> OD["createOnDeviceSpeechRecognizer (hi-IN)"]
    CAP -- System hi-IN --> SYS["SpeechRecognizer (EXTRA_PREFER_OFFLINE=true;\nmay require network)"]
    CAP -- Unavailable / sat without ONNX --> UNAV["Show explicit unavailable message"]
    OASR --> EDIT["Editable Recognized Text Box\n(Teacher can correct before Translate)"]
    OD --> EDIT
    SYS --> EDIT

    OUT["User taps Play Audio"] --> LANG{"Target language?"}
    LANG -- hi --> HITTS{"hi-IN LANG_AVAILABLE?"}
    HITTS -- Yes --> PLAYHI["Play Android Hindi TTS"]
    HITTS -- No --> NOHI["Return Unavailable\n(never substitute default locale)"]
    LANG -- sat --> SATASSET{"Recorded asset in\nassets/audio/sat/manifest.json?"}
    SATASSET -- Yes --> PLAYSAT["Play bundled recording"]
    SATASSET -- No --> SATTTS{"Native sat/sat-IN TTS?"}
    SATTTS -- Yes --> PLAYSATTTS["Play native Santali TTS"]
    SATTTS -- No --> NOSAT["Return Unavailable +\nOl Chiki text fallback\n(NEVER plays Hindi disguised as Santali)"]
```

---

## 5. Local Data Flow

```mermaid
flowchart LR
    BUNDLE["Bundled Asset\ncurated_hi_sat.csv (930 rows)\nRead-only"] --> REPO["CsvTranslationMemoryRepository"]
    LOCAL["Internal App Storage\nfilesDir/translation_memory/teacher_memory.csv\nAtomic temp+rename"] <--> REPO
    SAF_IN["SAF OpenDocument\n(<= 2 MB, <= 10,000 rows)"] --> REPO
    REPO --> SAF_OUT["SAF CreateDocument\n(RFC-4180 CSV export)"]
    REPO --> ENG["OfflineTranslationEngine"]
    ENG --> CACHE["TribeTalkTranslator LRU Cache (512 entries)"]
```

---

## 6. Dataset Specification (`curated_hi_sat.csv`)

### Schema
`id,source_text,target_text,source_lang,target_lang,category,validation_status,provenance,source_id,license,notes`

### Exact Bundled Counts
- **Total unique rows:** `930` (`910` `hi -> sat`, `20` `sat -> hi`, `0` duplicates)
- **By provenance & license:**
  - `CURATED_PHRASE` (`APACHE-2.0`, from `TribeTalkNeuralTranslator.kt`): `56` (`49` `CURATED`, `7` `NEEDS_REVIEW`)
  - `CURATED_SEED` (`APACHE-2.0`, from `origin/jk-branch:training/data/v2/intermediate/tribetalk_seed_61.csv`): `57` (`47` `CURATED`, `10` `NEEDS_REVIEW`)
  - `COMMUNITY_CORPUS` (`CC-BY-2.0-FR`, from `origin/jk-branch:training/data/v2/intermediate/tatoeba_hi_sat.csv`): `817` (`802` `PENDING_REVIEW`, `15` `NEEDS_REVIEW`)
- **By status:** `96` `CURATED`, `802` `PENDING_REVIEW`, `32` `NEEDS_REVIEW`, `0` `TEACHER_APPROVED`, `0` `REJECTED`
- **By category:** `GENERAL` (`479`), `CLASSROOM_INSTRUCTIONS` (`116`), `NUMBERS_COUNTING` (`110`), `BASIC_SCIENCE` (`50`), `GREETINGS` (`45`), `EVERYDAY_OBJECTS` (`43`), `READING_WRITING` (`35`), `SAFETY` (`28`), `ARITHMETIC` (`14`), `CLASSROOM_ACTIVITIES` (`8`), `COLOURS_SHAPES` (`2`), `ATTENDANCE` (`0`), `ENCOURAGEMENT` (`0`).

### Adding New Translations Safely
1. Ensure documented provenance and redistribution license (e.g., Apache-2.0, CC0, or attributed CC-BY).
2. Verify Devanagari (`U+0900`–`U+097F`) and Ol Chiki (`U+1C50`–`U+1C7F`) UTF-8 NFC encoding; avoid ASCII hyphens inside Ol Chiki words.
3. Import locally via **Memory → Import CSV** (defaults to `PENDING_REVIEW` / `NEEDS_REVIEW` until a fluent educator approves them).

---

## 7. Security, Privacy & Hygiene Fixes Applied

- Removed `android:usesCleartextTraffic="true"` (app declares no `INTERNET` permission).
- Changed `android:allowBackup="true"` to `android:allowBackup="false"`.
- Added `<queries>` for `RecognitionService` and `TTS_SERVICE` for Android 11+ package visibility.
- Replaced placeholder system launcher icon with adaptive vector icon (`mipmap-anydpi-v26`).
- Added `app/proguard-rules.pro` (previously missing though referenced by `app/build.gradle.kts`).
- Stopped requesting `RECORD_AUDIO` on app launch; permission is requested only on microphone tap.
- Removed `ortEnv?.close()` from `QwenLocalModel.unload()` (singleton environment shared across ONNX engines).
- Fixed `NmtEngine.kt` `OrtSession.Result` tensor leaks and dynamic decoder layer detection.
- Fixed `FlnViewModel.kt` `onCleared()` leak by shutting down `ttsManager`.
- Removed fabricated latency floors (`coerceAtLeast(160f/120f/10f)`) from `TranslationViewModel.kt`.
- Removed hardcoded `/sdcard/Android/data/...` path assumptions from `OnnxConformerAsr.kt`, `NmtEngine.kt`, and `QwenLocalModel.kt`.

---

## 8. Performance & Hardware Target Status

- **Target hardware:** `~2 GB` RAM Android tablet, `≤ 3 s` response target.
- **Verification status in this session:** **Not measured on a physical Android device** (no device attached via `adb devices`; host is Windows 11 ARM64).
- **JVM offline lookup tests:** Verified `< 500 ms` cold and `< 100 ms` warm on desktop JVM inside `OfflineTranslationEngineTest` (strictly JVM lookup, excluding Android startup, ASR, and TTS).
- **Optional native layer (`tribetalk-native/`):** Stub implementations without ONNX Runtime linked; intentionally excluded from APK build in `app/build.gradle.kts`.
