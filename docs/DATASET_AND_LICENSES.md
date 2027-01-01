# Dataset, Asset Reconciliation & Third-Party License Audit

Verified directly against repository files on `feat/tribetalk-completion` (`2027-01-01`).

---

## 1. Translation Memory Asset (`app/src/main/assets/translation_memory/curated_hi_sat.csv`)

- **Total rows:** `930` unique (`0` duplicate normalized lookup keys)
- **Integrity checks (automated in `DatasetIntegrityTest`):**
  - `bad_nfc = 0` (100% Unicode NFC)
  - `bad_ctrl = 0` (zero control characters)
  - `tatoeba_missing_source_id = 0`
  - `hi -> sat`: `910` rows, 100% contain Ol Chiki (`U+1C50`–`U+1C7F`)
  - `sat -> hi`: `20` rows (`19/20` have exact `hi -> sat` counterparts; `('काम कर रहा है', 'ᱠᱟᱹᱢᱤ ᱠᱟᱱᱟ')` pairs with `'कर रहा है'` in the forward table)
  - `ascii_hyphen_sat = 14` rows (flagged `NEEDS_REVIEW` — not silently rewritten without fluent Santali speaker review)
  - `TEACHER_APPROVED` in default bundle: **`0`**

| Provenance | Source | License | Total | `CURATED` | `PENDING_REVIEW` | `NEEDS_REVIEW` |
| :--- | :--- | :--- | ---: | ---: | ---: | ---: |
| `CURATED_PHRASE` | `TribeTalkNeuralTranslator.kt` (`main`) | `APACHE-2.0` | 56 | 49 | 0 | 7 |
| `CURATED_SEED` | `origin/jk-branch:training/data/v2/intermediate/tribetalk_seed_61.csv` | `APACHE-2.0` | 57 | 47 | 0 | 10 |
| `COMMUNITY_CORPUS` | `origin/jk-branch:training/data/v2/intermediate/tatoeba_hi_sat.csv` | `CC-BY-2.0-FR` | 817 | 0 | 802 | 15 |
| **Total** | | | **930** | **96** | **802** | **32** |

### Tatoeba Attribution (`CC-BY-2.0-FR`)
Community parallel pairs (`817` entries) are derived from [Tatoeba](https://tatoeba.org) under **CC-BY-2.0-FR**. Every row retains its exact upstream sentence pair ID (`hin:...|sat:...`) in the `source_id` column.

### Known Vocabulary Gaps
- `ATTENDANCE`: `0` entries
- `ENCOURAGEMENT`: `0` entries
- `COLOURS_SHAPES`: `2` entries
- All `930` entries await independent fluent Santali speaker certification.

---

## 2. FLN SVG Corpus Reconciliation (`app/src/main/assets/fln_svg_corpus/`)

- **SVG files on disk:** `82`
- **Entries in `manifest.json`:** `80`
- **Files on disk NOT indexed in `manifest.json`:**
  1. `fln_svg_corpus/tokens/moon.svg` (duplicate alongside `nature/moon.svg`)
  2. `fln_svg_corpus/tokens/sun.svg` (duplicate alongside `nature/sun.svg`)
- **Missing files referenced by manifest:** `0`

### Compliance Finding — SVG Licensing Discrepancy
- `manifest.json` labels all `80` entries `"Open Source / CC0"`.
- Direct file inspection shows `23` assets use `viewBox="0 0 72 72"` with `<svg id="emoji" ...><g id="color">` (e.g. `animals/bear.svg`), matching **OpenMoji** structure (**CC BY-SA 4.0**, which requires attribution and ShareAlike), while `57` assets use `viewBox="0 0 100 100"` (e.g. `animals/bird.svg`).
- **Required owner action:** Confirm exact origin of the `23` `72×72` SVGs and `61` `assets/flashcards/*.webp` images; update `manifest.json`, add OpenMoji attribution (if applicable), and publish a root `LICENSE` file.

---

## 3. Android Dependency Licenses (Observed from `app/build.gradle.kts` & `gradle/libs.versions.toml`)

| Dependency | Version | License |
| :--- | :--- | :--- |
| Jetpack Compose / Material 3 / AndroidX | BOM `2024.10.00` | Apache-2.0 |
| Kotlin Coroutines Android | `1.8.1` | Apache-2.0 |
| ONNX Runtime Android | `1.18.0` | MIT |
| Coil Compose / Coil SVG | `2.6.0` | Apache-2.0 |
| AndroidSVG (`com.caverock:androidsvg-aar`) | `1.4` | Apache-2.0 |
| JUnit 4 | `4.13.2` | EPL-1.0 |
| `org.json:json` (unit test only) | `20231013` | JSON License |
| AndroidX Test Ext JUnit / Runner (`androidTest`) | `1.1.5` / `1.5.2` | Apache-2.0 |

*(Verify exact transitive notices in generated POMs/licenses prior to any future external distribution.)*

---

## 4. Python Test Environment Status

- `requirements.txt` bundles heavy PC-staging dependencies (`torch`, `torchaudio`, `transformers`, `nemo_toolkit[asr]`, `soundfile`, `librosa`, `fastapi`, `uvicorn`).
- **Observed on this host:**
  - Python `3.11`: has `pytest`, `pyarrow`, `numpy`, `onnxruntime`, **missing `soundfile`** (`ModuleNotFoundError` during collection, exit `2`).
  - Python `3.14`: **missing `pyarrow` and `torch`** (`ModuleNotFoundError` during collection, exit `2`/`4`).
- Global package installation and multi-GB PyTorch/NeMo downloads were **not** performed without authorization. A lightweight pure-Python test config should be separated from `nemo_toolkit` / `torch` staging requirements in future work.

---

## 5. Audio Assets (`assets/audio/sat/` and local teacher store)

- **Bundled `assets/audio/sat/manifest.json`:** `0` recordings (`"recordings": []`).
- **Teacher-recorded clips (`filesDir/audio/sat/`):** Opt-in, local-only, max `15 s` / `2 MB` per clip, max `200` clips, requires explicit speaker consent confirmation, stores zero speaker identity/PII, never uploaded.
