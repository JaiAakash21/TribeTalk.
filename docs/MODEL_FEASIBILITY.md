# Offline Neural Model Feasibility & APK Size Analysis

Evaluated against TribeTalk's target constraints (`~2 GB` RAM Android tablets, `≤ 3 s` response target, offline classroom reliability, zero paid APIs).

---

## 1. Current Debug APK Size Breakdown (`79.45 MB` universal APK)

Measured directly from `app/build/outputs/apk/debug/app-debug.apk`:

| Component | Compressed Size | Uncompressed Size | Notes |
| :--- | ---: | ---: | :--- |
| `lib/x86` | `17.58 MB` | `17.58 MB` | ONNX Runtime x86 (emulator only) |
| `lib/x86_64` | `17.46 MB` | `17.46 MB` | ONNX Runtime x86_64 (emulator only) |
| `dex` | `16.95 MB` | `57.28 MB` | Compose, Material Icons Extended, app bytecode (R8 off) |
| `lib/arm64-v8a` | `15.61 MB` | `15.61 MB` | ONNX Runtime ARM64 |
| `lib/armeabi-v7a` | `10.49 MB` | `10.49 MB` | ONNX Runtime 32-bit ARM |
| `assets/flashcards` | `0.47 MB` | `0.47 MB` | `61` WebP images |
| `other` | `0.46 MB` | `0.48 MB` | Metadata & resources |
| `assets/fln_svg_corpus` | `0.05 MB` | `0.15 MB` | `82` SVG files |
| `assets/translation_memory` | `0.05 MB` | `0.26 MB` | `curated_hi_sat.csv` (`930` entries) |
| `res` | `0.03 MB` | `0.04 MB` | Adaptive icons & XML |

**`61.14 MB` (`77%` of the universal debug APK)** is ONNX Runtime native libraries across 4 ABIs.

### Measured ABI-Split Debug & Unsigned R8 Release APK Sizes

Built locally with **zero signing credentials** (`-PsplitAbis=true` and `-PenableR8=true -PsplitAbis=true`):

| APK Variant | File | Exact Bytes | Size (MB) |
| :--- | :--- | ---: | ---: |
| Universal Debug (default) | `app-universal-debug.apk` | `83,161,284` | `79.31 MB` |
| ARM64 Debug (`-PsplitAbis=true`) | `app-arm64-v8a-debug.apk` | `35,338,721` | `33.70 MB` |
| ARMv7 Debug (`-PsplitAbis=true`) | `app-armeabi-v7a-debug.apk` | `29,971,371` | `28.58 MB` |
| x86_64 Debug (`-PsplitAbis=true`) | `app-x86_64-debug.apk` | `37,285,352` | `35.56 MB` |
| Universal Release Unsigned + R8 | `app-universal-release-unsigned.apk` | `66,639,594` | `63.55 MB` |
| **ARM64 Release Unsigned + R8** | `app-arm64-v8a-release-unsigned.apk` | **`18,817,031`** | **`17.95 MB`** |
| ARMv7 Release Unsigned + R8 | `app-armeabi-v7a-release-unsigned.apk` | `13,449,681` | `12.83 MB` |
| x86_64 Release Unsigned + R8 | `app-x86_64-release-unsigned.apk` | `20,763,662` | `19.80 MB` |

- `minifyReleaseWithR8`, `shrinkReleaseRes`, `lintVitalRelease`, and `packageRelease` all exited `0` cleanly using `app/proguard-rules.pro`.
- Default `release` keeps `isMinifyEnabled = false` until a physical Android device smoke-tests the R8-minified APK at runtime (especially Compose, ONNX Runtime JNI, and `org.json` / PDF export paths).

---

## 2. Model Feasibility Matrix (No Large Model Added to APK)

| Candidate | Disk Size (approx.) | Estimated RAM (native + runtime) | Fits `2 GB` RAM Tablet? | Verdict |
| :--- | :--- | :--- | :--- | :--- |
| **Rule/TM Engine (shipped default)** | `0.05 MB` compressed | Minimal JVM heap | **Expected yes** (unverified on device) | **Shipped & Verified on JVM** |
| **Teacher-recorded Santali clips (`.m4a`, AAC 32 kbps)** | `~60 KB` per `15 s` clip (`≤ 12 MB` for 200 clips) | Minimal `MediaPlayer` buffer | **Expected yes** (unverified on device) | **Implemented (0 clips bundled)** |
| **Vernacular Piper Santali VITS ONNX** | `~60.5 MB` (external) | `~85–130 MB` | Plausible with sequential eviction; **unverified** | Optional external download only; validate license & voice quality on hardware first |
| **IndicConformer CTC INT8 ONNX (hi / sat)** | `~131 MB` each (external) | `~135–150 MB` each | Plausible singly; **unverified** | Optional external download only |
| **IndicTrans2 Distilled 320M INT8 pruned ONNX** | `~267 MB` (external) | `~309 MB` desktop RSS + Android/JVM overhead | **High risk** on `2 GB` tablets with OS overhead | **Do not bundle in APK**; optional runtime wrapper only (`NmtEngine.kt`) |
| **NLLB-200** | `600 MB+` quantized | `> 1 GB` | **No** | Rejected for target hardware |
| **Qwen2.5-0.5B-Instruct INT8 ONNX** | `~488 MB` (external) | `~490 MB`+ KV cache | **High risk / unlikely** on `2 GB` tablets | **Do not bundle in APK**; `DeterministicActivityPlanner` is default |

> [!NOTE]
> No ONNX model weights were downloaded or bundled. Target-device RAM measurements require running `scripts/device_soak.py` on a real `2 GB` RAM Android tablet.
