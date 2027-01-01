# Dataset, Asset Reconciliation & Third-Party License Audit

Verified directly against repository files and official OpenMoji licensing terms on `feat/tribetalk-completion` (`2027-01-01`).

---

## 1. Translation Memory Asset (`app/src/main/assets/translation_memory/curated_hi_sat.csv`)

- **Total rows:** `930` unique (`0` duplicate normalized lookup keys)
- **Automated integrity checks (`DatasetIntegrityTest`):**
  - `bad_nfc = 0` (100% Unicode NFC)
  - `bad_ctrl = 0` (zero control characters)
  - `tatoeba_missing_source_id = 0`
  - `hi -> sat`: `910` rows (100% contain Ol Chiki `U+1C50`–`U+1C7F`)
  - `sat -> hi`: `20` rows (`19/20` have exact `hi -> sat` counterparts; `('काम कर रहा है', 'ᱠᱟᱹᱢᱤ ᱠᱟᱱᱟ')` pairs with `'कर रहा है'` in the forward table)
  - `ascii_hyphen_sat = 14` rows (all flagged `NEEDS_REVIEW`; never silently altered without fluent Santali speaker review)
  - `TT-V2-TAT-00598` (`शाबाश!` → `ᱴᱤ ᱴᱚᱲᱚᱜ !`): flagged `NEEDS_REVIEW` as potentially idiomatic/mismatched
  - `TEACHER_APPROVED` in default bundle: **`0`**

| Provenance | Source | License | Total | `CURATED` | `PENDING_REVIEW` | `NEEDS_REVIEW` |
| :--- | :--- | :--- | ---: | ---: | ---: | ---: |
| `CURATED_PHRASE` | `TribeTalkNeuralTranslator.kt` (`main`) | `APACHE-2.0` | 56 | 49 | 0 | 7 |
| `CURATED_SEED` | `origin/jk-branch:training/data/v2/intermediate/tribetalk_seed_61.csv` | `APACHE-2.0` | 57 | 47 | 0 | 10 |
| `COMMUNITY_CORPUS` | `origin/jk-branch:training/data/v2/intermediate/tatoeba_hi_sat.csv` | `CC-BY-2.0-FR` | 817 | 0 | 801 | 16 |
| **Total** | | | **930** | **96** | **801** | **33** |

### Category Coverage (Post-Recategorization, Zero Fabricated Entries)
- `GENERAL`: `478`
- `CLASSROOM_INSTRUCTIONS`: `116`
- `NUMBERS_COUNTING`: `110`
- `BASIC_SCIENCE`: `50`
- `GREETINGS`: `43`
- `EVERYDAY_OBJECTS`: `43`
- `READING_WRITING`: `35`
- `SAFETY`: `28`
- `ARITHMETIC`: `14`
- `CLASSROOM_ACTIVITIES`: `8`
- `ENCOURAGEMENT`: **`3`** (recategorized from existing repository rows: `TT-V2-SEED-0020`, `TT-V2-SEED-0021`, `TT-V2-TAT-00259`)
- `COLOURS_SHAPES`: `2`
- `ATTENDANCE`: **`0`** (documented gap — requires verified fluent Santali educator entries)

### Tatoeba Attribution (`CC-BY-2.0-FR`)
Community parallel pairs (`817` entries) are sourced from [Tatoeba](https://tatoeba.org) under **CC-BY-2.0-FR**. Every row retains its exact sentence pair ID (`hin:...|sat:...`) in `source_id`.

---

## 2. FLN SVG Corpus Reconciliation (`app/src/main/assets/fln_svg_corpus/`)

- **SVG files on disk:** **`82`**
- **Entries indexed in `manifest.json`:** **`82`** (`0` unindexed, `0` missing!)
- Previously unindexed custom `100×100` counting tokens (`tokens/sun.svg`, `tokens/moon.svg`, referenced by `SvgCorpusRegistry.kt:338-339`) are now indexed as `svg_token_sun` (`objectKey: "sun_token"`) and `svg_token_moon` (`objectKey: "moon_token"`) without colliding with `nature/sun.svg` (`svg_sun`) or `nature/moon.svg` (`svg_moon`).

### Authoritative OpenMoji Attribution (`CC BY-SA 4.0`)
Per OpenMoji's official license terms ([openmoji.org](https://openmoji.org), [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/)):
> *"Designed by OpenMoji — the open-source emoji and icon project (HfG Schwäbisch Gmünd, https://openmoji.org). Licensed under the Creative Commons Attribution-ShareAlike 4.0 International (CC BY-SA 4.0)."*

- Using unmodified OpenMoji assets inside an application does **not** force the application source code under CC BY-SA 4.0, provided attribution is shown in a logical place (added in **Settings → Dataset & License Attribution** and in `manifest.json`).
- **Modification / ShareAlike requirement:** Any OpenMoji SVG that has been modified or remixed must indicate changes and be distributed under CC BY-SA 4.0.

#### The `23` OpenMoji-Pattern SVGs (`viewBox="0 0 72 72"`, `id="emoji"`) — Updated to `CC BY-SA 4.0 (OpenMoji)` in `manifest.json`:
`animals/bear.svg`, `animals/bull.svg`, `animals/deer.svg`, `animals/frog.svg`, `animals/horse.svg`, `animals/parrot.svg`, `animals/sheep.svg`, `animals/tiger.svg`, `nature/cloud.svg`, `nature/earth.svg`, `nature/fire.svg`, `nature/moon.svg`, `nature/mountain.svg`, `nature/river.svg`, `nature/sun.svg`, `nature/water.svg`, `plants/grapes.svg`, `plants/watermelon.svg`, `school_and_play/bag.svg`, `school_and_play/bell.svg`, `school_and_play/school.svg`, `tokens/milk.svg`, `tokens/roti.svg`.

#### Remaining `59` Custom `100×100` SVGs & `61` WebP Images:
- The `59` `viewBox="0 0 100 100"` SVGs contain no embedded license/author metadata headers. `manifest.json` now labels them honestly as `"Repository custom vector (prior manifest stated Open Source / CC0 — confirm upstream provenance)"`.
- Original provenance of the `61` `assets/flashcards/*.webp` images is not recorded in Git metadata; maintainers should confirm redistribution rights before any public release.
- **Root `LICENSE` file:** Not currently present in the repository (README docs reference Apache-2.0 for code).

---

## 3. Android Dependency Licenses (All Catalog-Managed in `gradle/libs.versions.toml`)

| Dependency | Version | License |
| :--- | :--- | :--- |
| Jetpack Compose / Material 3 / AndroidX | BOM `2024.10.00` | Apache-2.0 |
| Kotlin Coroutines Android | `1.8.1` | Apache-2.0 |
| ONNX Runtime Android | `1.18.0` | MIT |
| Coil Compose / Coil SVG | `2.6.0` | Apache-2.0 |
| AndroidSVG (`com.caverock:androidsvg-aar`) | `1.4` | Apache-2.0 |
| JUnit 4 | `4.13.2` | EPL-1.0 |
| `org.json:json` (unit test) | `20231013` | JSON License |
| AndroidX Test Ext JUnit / Runner (`androidTest`) | `1.1.5` / `1.5.2` | Apache-2.0 |

---

## 4. Python Test Environment Status
- Python `3.11`: missing `soundfile` (`ModuleNotFoundError`, exit `2`).
- Python `3.14`: missing `pyarrow` and `torch` (`ModuleNotFoundError`, exit `2`/`4`).
- Heavy `requirements.txt` (`torch`, `nemo_toolkit`) was not installed globally without authorization.

---

## 5. Audio Storage & Privacy Guarantees
- `assets/audio/sat/manifest.json`: `0` bundled clips.
- Teacher-recorded clips (`filesDir/audio/sat/`): opt-in local storage only, max `15 s` / `2 MB` per clip, max `200` clips, explicit consent checkbox required, zero speaker identity/PII stored, never uploaded, excluded from `FileProvider` (`file_paths.xml` exposes `cache/worksheets/` only), excluded from cloud backup and device transfer (`allowBackup="false"`, `full_backup_content.xml`, `data_extraction_rules.xml`), and orphaned mid-recording draft clips in `cache/phrase_rec/` are purged on app launch via `PhraseAudioRecorder.cleanupStaleDrafts`.
