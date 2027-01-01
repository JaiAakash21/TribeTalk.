package org.tribetalk.audio

import android.content.Context
import org.json.JSONObject
import org.tribetalk.core.translation.Language
import org.tribetalk.core.translation.TextNormalizer

/**
 * Truthful runtime capability classification for speech recognition.
 */
enum class SpeechInputCapability(val displayLabel: String) {
    OFFLINE_ONNX_READY("Offline (On-device IndicConformer ONNX installed)"),
    OFFLINE_ON_DEVICE_RECOGNIZER("Offline (Android on-device SpeechRecognizer available; verify on device)"),
    SYSTEM_RECOGNIZER_MAY_USE_NETWORK("System SpeechRecognizer (offline not guaranteed; may require network)"),
    UNAVAILABLE("Unavailable (no matching ONNX model or speech recognition service)")
}

/**
 * Lifecycle state for teacher speech input.
 */
enum class SpeechInputState {
    IDLE,
    LISTENING,
    PROCESSING,
    RECOGNIZED,
    CANCELLED,
    ERROR
}

/**
 * Truthful runtime capability classification for speech playback.
 */
enum class SpeechOutputCapability(val displayLabel: String) {
    INITIALIZING("Checking device TTS engine..."),
    LOCAL_AUDIO_ASSET("Offline (Bundled recorded classroom phrase audio)"),
    AVAILABLE_OFFLINE("Available (Android TTS voice installed; verify offline on device)"),
    UNAVAILABLE_MISSING_DATA("Unavailable (TTS voice data missing on device)"),
    UNAVAILABLE_NOT_SUPPORTED("Unavailable (language not supported by device TTS engine)"),
    ERROR("Unavailable (TTS initialization failed)")
}

/**
 * Outcome returned when attempting speech playback.
 */
sealed class SpeechPlaybackResult {
    data class Started(val mode: String, val message: String) : SpeechPlaybackResult()
    data class Unavailable(
        val language: String,
        val reason: String,
        val fallbackMessage: String
    ) : SpeechPlaybackResult()
    data class Error(val reason: String) : SpeechPlaybackResult()
}

/**
 * Provider for genuine, licensed human-recorded Santali phrase audio assets.
 */
interface SantaliAudioAssetProvider {
    fun recordedPhraseCount(): Int
    fun findAssetPath(santaliText: String): String?
}

/**
 * Default asset-backed provider reading `assets/audio/sat/manifest.json`.
 * Returns null cleanly when no recordings are bundled (honest fallback to Ol Chiki text).
 */
class LocalSantaliAudioAssetProvider(
    private val context: Context,
    private val manifestPath: String = "audio/sat/manifest.json"
) : SantaliAudioAssetProvider {

    private val phraseToAsset = LinkedHashMap<String, String>()

    init {
        loadManifest()
    }

    private fun loadManifest() {
        try {
            val raw = context.assets.open(manifestPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(raw)
            val arr = root.optJSONArray("recordings") ?: return
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val text = item.optString("text", "")
                val asset = item.optString("assetPath", "")
                if (text.isNotBlank() && asset.isNotBlank()) {
                    phraseToAsset[TextNormalizer.normalizeKey(text)] = asset
                }
            }
        } catch (_: Exception) {
            // Absent or unreadable manifest means zero bundled Santali recordings.
        }
    }

    override fun recordedPhraseCount(): Int = phraseToAsset.size

    override fun findAssetPath(santaliText: String): String? {
        if (phraseToAsset.isEmpty()) return null
        return phraseToAsset[TextNormalizer.normalizeKey(santaliText)]
    }
}

/**
 * Summary snapshot displayed in Settings and Home offline diagnostics.
 */
data class VoiceDiagnostics(
    val hindiAsrCapability: SpeechInputCapability,
    val santaliAsrCapability: SpeechInputCapability,
    val hindiTtsCapability: SpeechOutputCapability,
    val santaliTtsCapability: SpeechOutputCapability,
    val santaliRecordedAssetCount: Int,
    val santaliTeacherRecordedCount: Int = 0,
    val isHindiOnnxAsrInstalled: Boolean,
    val isSantaliOnnxAsrInstalled: Boolean,
    val isIndicTrans2NmtInstalled: Boolean,
    val isQwenSlmInstalled: Boolean,
    val physicalDeviceVerified: Boolean = false
) {
    fun inputCapabilityFor(language: Language): SpeechInputCapability = when (language) {
        Language.HINDI -> hindiAsrCapability
        Language.SANTALI -> santaliAsrCapability
        else -> SpeechInputCapability.UNAVAILABLE
    }
}
