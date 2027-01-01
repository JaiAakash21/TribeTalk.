# TribeTalk: Local Setup, Build & Physical-Device Verification Guide

---

## 1. Prerequisites

- **JDK:** JDK 17 or JDK 21 (verified with Microsoft OpenJDK `21.0.10` ARM64; Kotlin/Java bytecode target is `17`).
- **Android SDK:** Platform `34` (`compileSdk 34`, `targetSdk 34`) and Build-Tools `34.0.0` (or compatible newer version installed in SDK).
- **Gradle:** Uses the included wrapper (`8.14.3`).
- **Note on NDK / CMake:** `tribetalk-native/` is **not** linked into `:app` in `app/build.gradle.kts`, so compiling the Android APK does not invoke CMake/NDK.

---

## 2. Build, Unit Tests & Lint (CLI)

On Windows PowerShell (set `ANDROID_HOME` if not already set globally):

```powershell
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME

.\gradlew.bat --version
.\gradlew.bat --no-daemon "-Pkotlin.compiler.execution.strategy=in-process" testDebugUnitTest assembleDebug lintDebug
```

> Using `-Pkotlin.compiler.execution.strategy=in-process` avoids Kotlin daemon connection failures on memory-constrained Windows ARM64 machines.

Output APK:
```text
app/build/outputs/apk/debug/app-debug.apk
```

---

## 3. Installing on a Physical Android Device

1. Enable **Developer Options** and **USB Debugging** on the Android device (API 26+).
2. Connect via USB and verify:
   ```powershell
   adb devices
   ```
3. Install the debug APK:
   ```powershell
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
4. Launch **TribeTalk**. Core text translation, translation memory, teacher review, flashcards, and worksheets work immediately **offline without any external model download**.
5. Microphone permission (`RECORD_AUDIO`) is requested **only** when you tap the microphone button.

---

## 4. Physical-Device Verification Checklist (16 Scenarios)

Because no physical Android device or emulator was attached in the build environment, run these scenarios manually before claiming field readiness:

1. Fresh installation succeeds on target Android tablet (`~2 GB` RAM recommended for target validation).
2. Application launches cleanly offline (Airplane Mode enabled).
3. Hindi → Santali text translation (`किताब निकालो` → `ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ`, `CURATED_PHRASE`).
4. Santali → Hindi reverse translation (`ᱡᱚᱦᱟᱨ` → `नमस्ते`; `ᱫᱟᱜ` shows ambiguity note).
5. Unsupported phrase handling (`क्वांटम यांत्रिकी` shows **Unsupported**, no fake transliteration).
6. Teacher correction (tap **Review / Edit** or **Add Translation**).
7. Blank-entry rejection (verify **Approve** blocks blank source or translation).
8. Reuse of **Teacher Approved** translation immediately on **Translate**.
9. Force-stop and relaunch app; verify teacher-approved entries persist.
10. Offline verification (Airplane Mode): text translation, search, review, CSV export, flashcards, and PDF worksheet export all succeed without indefinite loading.
11. Microphone permission denial: tap Mic, deny permission, verify clear error message and text translation still works.
12. Hindi speech recognition: inspect **Settings → Hindi Speech Input** to see whether recognition is on-device or system/network-dependent; test recognition + editable preview box.
13. Hindi speech playback: verify **Settings → Hindi Speech Output** reports actual `hi-IN` availability and speaks only when installed.
14. Santali speech playback: verify TribeTalk reports **Unavailable** (unless a native Santali TTS voice or recorded audio pack is installed) and keeps Ol Chiki text as fallback (never disguising Hindi TTS as Santali).
15. Phone portrait, phone landscape, and tablet layout: check Ol Chiki glyph rendering, bottom nav / rail, Student View readability, and keyboard inset behavior.
16. Error recovery: test malformed CSV import, cancelled speech recognition, and clearing user entries with curated baseline preserved.

Record device model, Android version, total RAM, peak PSS (`adb shell dumpsys meminfo org.tribetalk`), APK launch time, and cold/warm translation latency during testing.

---

## 5. Optional External ONNX Neural Models (Not Required for Text MVP)

The repository does **not** include `.onnx` weights. If you choose to experiment with the optional external models hosted separately on Hugging Face (`jeshu05/tribetalk-models`):
- Inspect model licenses, memory consumption, and target-tablet latency before relying on them.
- Target directory on device (resolved via `context.getExternalFilesDir(null)`):
  ```text
  /sdcard/Android/data/org.tribetalk/files/models/{asr,nmt,qwen,tts}/
  ```
- Existing staging scripts: `scripts/download_models.py`, `scripts/migrate_models_to_android.py` (review before running; requires network access and ~1.4 GB storage).
- **Important:** `scripts/` and `tests/` Python suites are separate from the Android build and require dependencies from `requirements.txt` (including `pyarrow`).

---

## 6. Release Build & Signing Requirements

- `app/build.gradle.kts` currently sets `isMinifyEnabled = false` and defines no release `signingConfig`.
- `app/proguard-rules.pro` has been added with keep rules for ONNX Runtime, JNI bridge classes, and curriculum specs, but R8 shrinking/obfuscation has **not** been tested on a release build yet.
- Before any future distribution (outside the scope of this task): configure a protected release keystore outside Git, verify `assembleRelease` with R8, complete native-speaker linguistic review, verify `fln_svg_corpus` licensing, and add a root `LICENSE` file.
