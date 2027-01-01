# Physical Android Device Verification Guide (TribeTalk)

Use this exact checklist on a real Android device (ideally a low-cost **`~2 GB` RAM ARM64 tablet**, Android 8.0+ / API 26+) before declaring field or release readiness.

---

## 1. Pre-Flight & Installation

1. Enable **Developer Options** and **USB Debugging** on the device.
2. Connect via USB and record device baseline:
   ```powershell
   adb devices -l
   adb shell getprop ro.product.model
   adb shell getprop ro.build.version.release
   adb shell getprop ro.product.cpu.abi
   adb shell cat /proc/meminfo | Select-String "MemTotal|MemAvailable"
   ```
3. Install the **ARM64** split APK (smallest for 64-bit phones/tablets) or the universal debug APK:
   ```powershell
   adb install -r app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
   # Or universal:
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
4. Turn on **Airplane Mode** (Wi-Fi and mobile data OFF) for offline tests.

---

## 2. Cold Startup & Offline Translation Verification

1. Measure cold launch time:
   ```powershell
   adb shell am force-stop org.tribetalk
   adb shell am start -W org.tribetalk/.MainActivity
   ```
   Record `TotalTime` and `WaitTime`. Verify no `RECORD_AUDIO` permission dialog appears at startup.
2. **Hindi → Santali curated phrase:** Tap/type `किताब निकालो`.
   - Expected: `ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ`, badge `Curated Phrase`, real latency shown in ms (not a fixed floor).
3. **Santali → Hindi reverse translation:** Tap swap, translate `ᱡᱚᱦᱟᱨ` → `नमस्ते`. Translate `ᱫᱟᱜ` → verify ambiguity note lists `पानी, बारिश`.
4. **Unsupported phrase:** Translate `क्वांटम यांत्रिकी`.
   - Expected: **Unsupported** badge, empty target text, no fabricated transliteration.
5. **Partial match:** Translate `मेरा घर क्वांटम`.
   - Expected: `Word-by-Word Heuristic • Review`, untranslated `क्वांटम` preserved verbatim.
6. **Teacher correction, blank guard, approval & restart persistence:**
   - Tap **Add Translation**, tap **Approve** with blank fields → verify blocked with inline error.
   - Enter a valid Santali translation, tap **Approve** → verify badge updates to **Teacher Approved**.
   - Force-stop and relaunch (`adb shell am force-stop org.tribetalk`), re-translate → verify **Teacher Approved** result persists offline.

---

## 3. Ol Chiki Rendering Verification

Inspect representative glyphs on both **Translate**, **Student View**, **Memory**, **Cards**, and exported **PDF Worksheet**:
- All 30 Ol Chiki Akshars (`ᱚ ᱛ ᱜ ᱝ ᱞ ᱟ ᱠ ᱡ ᱢ ᱣ ᱤ ᱥ ᱦ ᱧ ᱨ ᱩ ᱪ ᱫ ᱬ ᱭ ᱮ ᱯ ᱰ ᱱ ᱲ ᱳ ᱴ ᱵ ᱶ ᱷ`)
- Modifiers (`ᱸ`, `ᱹ`, `ᱺ`, `ᱻ`, `ᱼ`), digits (`᱐–᱙`), punctuation (`᱾`, `᱿`)
- Phrases: `ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ`, `ᱜᱩᱞᱟᱹᱭ ᱨᱮ ᱫᱩᱲᱩᱵ ᱯᱮ`, `ᱫᱷᱮᱭᱟᱱ ᱛᱮ ᱟᱸᱡᱚᱢ ᱯᱮ`
- Verify **no tofu/boxes (`□`)**, no clipped descenders/diacritics, and readable sizing in **Student View** (portrait & landscape).

---

## 4. Teacher Santali Audio Recording, Consent & Playback

1. Open **Memory**, tap the microphone icon on a `hi -> sat` entry (e.g., `किताब निकालो` / `ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ`).
2. Deny `RECORD_AUDIO` once → verify clear non-crashing error and text translation continues working.
3. Grant `RECORD_AUDIO`, tap **Record**, speak for 2–4 seconds, tap **Stop**, tap **Preview**.
4. Try **Save Clip** without checking consent → verify blocked with inline message.
5. Check consent box → tap **Save Clip** → verify `"Audio"` badge appears on the entry.
6. Return to **Translate**, translate `किताब निकालो`, tap playback → verify the **recorded Santali clip plays** (NOT Hindi TTS).
7. Tap playback on a Santali entry with **no** recording → verify **Unavailable** message and Ol Chiki fallback (confirm Hindi TTS does NOT auto-play).
8. Open **Settings → Clear Local Santali Recordings**, confirm deletion → verify count returns to `0`.

---

## 5. Hindi Speech Recognition & TTS Verification

1. Open **Settings** → check `Hindi Speech Input` and `Hindi Speech Output (TTS)` labels.
2. In Airplane Mode, tap the Mic button on **Translate** (Hindi → Santali) and speak `नमस्ते`:
   - If offline pack/ONNX is installed: confirm recognized text appears in the **editable review box**.
   - If system recognizer requires network: confirm clear network error message and text input still works.
3. Check Hindi TTS playback on a `sat -> hi` result (`ᱡᱚᱦᱟᱨ` → `नमस्ते`). Verify missing `hi-IN` data shows an explicit unavailable message rather than speaking English/default locale.

---

## 6. Memory Consumption & Latency Profiling (`2 GB` RAM Target)

1. Capture baseline idle memory:
   ```powershell
   adb shell dumpsys meminfo org.tribetalk | Select-String "TOTAL PSS|Native Heap|Dalvik Heap|TOTAL:"
   ```
2. Capture memory after: (a) loading **Memory** (`930` rows), (b) flipping 10 **Cards** (SVGs + WebPs), (c) exporting a **2-page PDF Worksheet**, (d) recording & playing a Santali clip.
3. Record exact `TOTAL PSS` (MB) and check for ANRs/kills:
   ```powershell
   adb logcat -d -s AndroidRuntime:E ActivityManager:E TribeTalk:I | Select-Object -Last 60
   ```
4. If external ONNX models are also staged, run `python scripts/device_soak.py`.
5. Measure **end-to-end latency** separately for:
   - Offline translation engine (card latency badge, in ms)
   - Speech recognition (tap Mic → editable recognized text)
   - Audio playback start (tap Play → audible sound)
   - Full interaction (tap Send/Speak → student-facing output visible)

---

## 7. Backup Exclusion, SAF CSV & Instrumentation Suite

1. Run **Memory → Export CSV** and **Import CSV** with a valid file and a malformed file; confirm accurate toast/banner feedback.
2. Verify backup rules (`allowBackup="false"`, `full_backup_content.xml`, `data_extraction_rules.xml`):
   ```powershell
   adb shell dumpsys backup | Select-String "org.tribetalk"
   ```
3. Run the compiled instrumentation suite:
   ```powershell
   .\gradlew.bat --no-daemon "-Pkotlin.compiler.execution.strategy=in-process" connectedDebugAndroidTest
   ```
4. Record device model, Android version, RAM, ABI, test pass/fail results, screenshots, peak PSS, and latencies before approving merge or pilot deployment.
