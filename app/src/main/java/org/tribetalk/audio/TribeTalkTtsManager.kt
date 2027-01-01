package org.tribetalk.audio

import android.content.Context
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.tribetalk.core.TribeTalkTranslator
import java.io.File
import java.util.Locale

/**
 * Abstraction for speech playback enabling deterministic JVM unit testing.
 */
interface SpeechOutputController {
    val isSpeaking: StateFlow<Boolean>
    fun checkCapability(targetLang: String): SpeechOutputCapability
    fun speakWithStatus(
        text: String,
        targetLang: String,
        onResult: ((SpeechPlaybackResult) -> Unit)? = null,
        onComplete: (() -> Unit)? = null
    ): SpeechPlaybackResult
    fun stop()
    fun shutdown()
}

/**
 * Truthful speech synthesis and local-asset playback manager for TribeTalk.
 *
 * Critical truthfulness policy:
 *  - Hindi (`hi`): plays via Android [TextToSpeech] ONLY after verifying `hi-IN`
 *    availability. Does NOT silently substitute the device's default locale.
 *  - Santali (`sat`): checks (1) genuine recorded local classroom phrase audio via
 *    [SantaliAudioAssetProvider], and (2) native Android TTS support for `sat` / `sat-IN`.
 *    When neither is installed, returns [SpeechPlaybackResult.Unavailable] and leaves
 *    Ol Chiki text visible as the explicit fallback. NEVER plays Hindi TTS disguised
 *    as Santali speech!
 *  - An explicitly labeled [speakApproximateHindiPhoneticHint] method exists ONLY
 *    for opt-in teacher pronunciation hints and discloses that it uses a Hindi voice.
 */
class TribeTalkTtsManager(
    context: Context,
    private val santaliAssetProvider: SantaliAudioAssetProvider = LocalSantaliAudioAssetProvider(context.applicationContext),
    private val recordedAudioStore: RecordedPhraseAudioStore = RecordedPhraseAudioStore(File(context.applicationContext.filesDir, "audio/sat"))
) : SpeechOutputController {

    companion object {
        private const val TAG = "TribeTalkTtsManager"
        private val HINDI_LOCALE = Locale("hi", "IN")
        private val SANTALI_LOCALE_IN = Locale("sat", "IN")
        private val SANTALI_LOCALE = Locale("sat")
    }

    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var mediaPlayer: MediaPlayer? = null

    @Volatile
    private var isInitialized = false

    @Volatile
    private var initFailed = false

    @Volatile
    private var hindiCapability: SpeechOutputCapability = SpeechOutputCapability.INITIALIZING

    @Volatile
    private var santaliTtsCapability: SpeechOutputCapability = SpeechOutputCapability.INITIALIZING

    private val _isSpeaking = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private var currentCallback: (() -> Unit)? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    init {
        initTts(appContext)
    }

    private fun initTts(ctx: Context) {
        val listener = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                isInitialized = true
                initFailed = false
                tts?.setPitch(1.0f)
                tts?.setSpeechRate(0.95f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        _isSpeaking.value = false
                        mainHandler.post {
                            currentCallback?.invoke()
                            currentCallback = null
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _isSpeaking.value = false
                        mainHandler.post {
                            currentCallback?.invoke()
                            currentCallback = null
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        _isSpeaking.value = false
                        mainHandler.post {
                            currentCallback?.invoke()
                            currentCallback = null
                        }
                    }
                })
                refreshLanguageCapabilities()
                Log.i(TAG, "TTS initialized: hi=$hindiCapability, satTts=$santaliTtsCapability, satAssets=${santaliAssetProvider.recordedPhraseCount()}")
            } else {
                initFailed = true
                hindiCapability = SpeechOutputCapability.ERROR
                santaliTtsCapability = SpeechOutputCapability.ERROR
                Log.w(TAG, "TextToSpeech initialization failed with status $status")
            }
        }

        tts = try {
            TextToSpeech(ctx, listener)
        } catch (e: Throwable) {
            initFailed = true
            hindiCapability = SpeechOutputCapability.ERROR
            santaliTtsCapability = SpeechOutputCapability.ERROR
            Log.w(TAG, "TextToSpeech unavailable: ${e.message}")
            null
        }
    }

    fun refreshLanguageCapabilities() {
        val engine = tts
        if (!isInitialized || engine == null) {
            hindiCapability = if (initFailed) SpeechOutputCapability.ERROR else SpeechOutputCapability.INITIALIZING
            santaliTtsCapability = if (initFailed) SpeechOutputCapability.ERROR else SpeechOutputCapability.INITIALIZING
            return
        }
        hindiCapability = mapLangStatus(safeIsLanguageAvailable(engine, HINDI_LOCALE))
        val satIn = mapLangStatus(safeIsLanguageAvailable(engine, SANTALI_LOCALE_IN))
        santaliTtsCapability = if (satIn == SpeechOutputCapability.AVAILABLE_OFFLINE) {
            satIn
        } else {
            mapLangStatus(safeIsLanguageAvailable(engine, SANTALI_LOCALE))
        }
    }

    private fun safeIsLanguageAvailable(engine: TextToSpeech, locale: Locale): Int = try {
        engine.isLanguageAvailable(locale)
    } catch (_: Throwable) {
        TextToSpeech.LANG_NOT_SUPPORTED
    }

    private fun mapLangStatus(code: Int): SpeechOutputCapability = when {
        code >= TextToSpeech.LANG_AVAILABLE -> SpeechOutputCapability.AVAILABLE_OFFLINE
        code == TextToSpeech.LANG_MISSING_DATA -> SpeechOutputCapability.UNAVAILABLE_MISSING_DATA
        else -> SpeechOutputCapability.UNAVAILABLE_NOT_SUPPORTED
    }

    override fun checkCapability(targetLang: String): SpeechOutputCapability {
        refreshLanguageCapabilities()
        return when (targetLang.lowercase()) {
            "hi" -> hindiCapability
            "sat" -> {
                if (recordedAudioStore.count() > 0 || santaliAssetProvider.recordedPhraseCount() > 0) {
                    SpeechOutputCapability.LOCAL_AUDIO_ASSET
                } else {
                    santaliTtsCapability
                }
            }
            else -> SpeechOutputCapability.UNAVAILABLE_NOT_SUPPORTED
        }
    }

    fun santaliRecordedAssetCount(): Int = santaliAssetProvider.recordedPhraseCount()

    fun teacherRecordedCount(): Int = recordedAudioStore.count()

    fun getRecordedAudioStore(): RecordedPhraseAudioStore = recordedAudioStore

    override fun speakWithStatus(
        text: String,
        targetLang: String,
        onResult: ((SpeechPlaybackResult) -> Unit)?,
        onComplete: (() -> Unit)?
    ): SpeechPlaybackResult {
        val clean = text.trim()
        if (clean.isEmpty()) {
            val res = SpeechPlaybackResult.Error("No text available to speak.")
            onResult?.invoke(res)
            onComplete?.invoke()
            return res
        }

        if (targetLang.equals("sat", ignoreCase = true)) {
            // 1. Prefer consented teacher-recorded local Santali phrase clip.
            val recordedFile = recordedAudioStore.findFile(clean)
            if (recordedFile != null) {
                return playLocalFile(recordedFile, "Teacher-recorded Santali clip", onResult, onComplete)
            }
            // 2. Prefer genuine bundled Santali classroom phrase asset when available.
            val assetPath = santaliAssetProvider.findAssetPath(clean)
            if (assetPath != null) {
                return playLocalAsset(assetPath, onResult, onComplete)
            }
            // 3. Use native Android TTS ONLY if the device genuinely supports Santali.
            refreshLanguageCapabilities()
            val engine = tts
            if (isInitialized && engine != null && santaliTtsCapability == SpeechOutputCapability.AVAILABLE_OFFLINE) {
                val chosen = if (safeIsLanguageAvailable(engine, SANTALI_LOCALE_IN) >= TextToSpeech.LANG_AVAILABLE) {
                    SANTALI_LOCALE_IN
                } else {
                    SANTALI_LOCALE
                }
                return speakViaTts(engine, chosen, clean, "Native Santali TTS", onResult, onComplete)
            }
            // 3. Truthful fallback: DO NOT play Hindi TTS disguised as Santali!
            val unavailable = SpeechPlaybackResult.Unavailable(
                language = "Santali",
                reason = if (santaliTtsCapability == SpeechOutputCapability.INITIALIZING) {
                    "Checking device TTS voices; no recorded Santali audio pack is bundled."
                } else {
                    "No native Santali TTS voice or recorded Santali audio pack is installed on this device."
                },
                fallbackMessage = "Ol Chiki text is shown as the student-facing fallback."
            )
            onResult?.invoke(unavailable)
            onComplete?.invoke()
            return unavailable
        }

        if (targetLang.equals("hi", ignoreCase = true)) {
            refreshLanguageCapabilities()
            val engine = tts
            if (!isInitialized || engine == null) {
                val res = SpeechPlaybackResult.Unavailable(
                    language = "Hindi",
                    reason = if (initFailed) "Text-to-Speech engine failed to initialize." else "Text-to-Speech engine is still initializing.",
                    fallbackMessage = "Hindi text remains visible on screen."
                )
                onResult?.invoke(res)
                onComplete?.invoke()
                return res
            }
            if (hindiCapability != SpeechOutputCapability.AVAILABLE_OFFLINE) {
                val res = SpeechPlaybackResult.Unavailable(
                    language = "Hindi",
                    reason = when (hindiCapability) {
                        SpeechOutputCapability.UNAVAILABLE_MISSING_DATA -> "Hindi (hi-IN) TTS voice data is not installed on this device."
                        else -> "Hindi (hi-IN) is not supported by this device's TTS engine."
                    },
                    fallbackMessage = "Install Hindi voice data in Android Text-to-Speech settings to enable playback."
                )
                onResult?.invoke(res)
                onComplete?.invoke()
                return res
            }
            return speakViaTts(engine, HINDI_LOCALE, clean, "Android Hindi TTS (hi-IN)", onResult, onComplete)
        }

        val unsupported = SpeechPlaybackResult.Unavailable(
            language = targetLang,
            reason = "Speech output is not supported for language '$targetLang'.",
            fallbackMessage = "Text output remains available."
        )
        onResult?.invoke(unsupported)
        onComplete?.invoke()
        return unsupported
    }

    /**
     * Opt-in teacher phonetic reading hint using the device's Hindi TTS voice.
     * MUST only be called from an explicitly labeled UI action explaining that
     * this is an approximate Hindi-voice pronunciation aid, NOT Santali speech synthesis.
     */
    fun speakApproximateHindiPhoneticHint(
        olChikiText: String,
        onResult: ((SpeechPlaybackResult) -> Unit)? = null,
        onComplete: (() -> Unit)? = null
    ): SpeechPlaybackResult {
        val clean = olChikiText.trim()
        if (clean.isEmpty()) {
            val err = SpeechPlaybackResult.Error("No Ol Chiki text to read.")
            onResult?.invoke(err)
            onComplete?.invoke()
            return err
        }
        val phoneticDeva = TribeTalkTranslator.olChikiToSpeechPhonetics(clean)
        if (phoneticDeva.isBlank()) {
            val err = SpeechPlaybackResult.Error("Could not build an approximate phonetic hint.")
            onResult?.invoke(err)
            onComplete?.invoke()
            return err
        }
        refreshLanguageCapabilities()
        val engine = tts
        if (!isInitialized || engine == null || hindiCapability != SpeechOutputCapability.AVAILABLE_OFFLINE) {
            val res = SpeechPlaybackResult.Unavailable(
                language = "Hindi phonetic hint",
                reason = "Hindi (hi-IN) TTS voice is not available on this device.",
                fallbackMessage = "Use the written phonetic hint text instead."
            )
            onResult?.invoke(res)
            onComplete?.invoke()
            return res
        }
        return speakViaTts(
            engine = engine,
            locale = HINDI_LOCALE,
            text = phoneticDeva,
            mode = "Approximate Hindi-voice phonetic hint (NOT Santali TTS)",
            onResult = onResult,
            onComplete = onComplete
        )
    }

    /**
     * Backward-compatible convenience overload for existing FLN callers.
     * Still enforces truthfulness: never plays Hindi TTS disguised as Santali.
     */
    fun speak(text: String, targetLang: String, onComplete: (() -> Unit)? = null) {
        speakWithStatus(text, targetLang, onResult = null, onComplete = onComplete)
    }

    /**
     * Backward-compatible method name kept for [org.tribetalk.ui.screens.FlnViewModel].
     * Routes through honest Santali playback availability checks (never silently speaks Hindi).
     */
    fun speakSantaliPhonetic(phoneticText: String, onComplete: (() -> Unit)? = null) {
        speakWithStatus(phoneticText, "sat", onResult = null, onComplete = onComplete)
    }

    private fun speakViaTts(
        engine: TextToSpeech,
        locale: Locale,
        text: String,
        mode: String,
        onResult: ((SpeechPlaybackResult) -> Unit)?,
        onComplete: (() -> Unit)?
    ): SpeechPlaybackResult {
        stop()
        currentCallback = onComplete
        return try {
            val setLang = engine.setLanguage(locale)
            if (setLang < TextToSpeech.LANG_AVAILABLE) {
                currentCallback = null
                val res = SpeechPlaybackResult.Unavailable(
                    language = locale.displayLanguage,
                    reason = "Selected TTS language is not available on device.",
                    fallbackMessage = "Text remains visible."
                )
                onResult?.invoke(res)
                onComplete?.invoke()
                return res
            }
            val utteranceId = "TribeTalk_${System.nanoTime()}"
            _isSpeaking.value = true
            val queued = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            if (queued == TextToSpeech.SUCCESS) {
                val res = SpeechPlaybackResult.Started(mode, "Playing via $mode")
                onResult?.invoke(res)
                res
            } else {
                _isSpeaking.value = false
                currentCallback = null
                val res = SpeechPlaybackResult.Error("Device TTS failed to queue speech.")
                onResult?.invoke(res)
                onComplete?.invoke()
                res
            }
        } catch (e: Exception) {
            _isSpeaking.value = false
            currentCallback = null
            Log.w(TAG, "TTS playback error: ${e.message}")
            val res = SpeechPlaybackResult.Error("Playback error: ${e.message ?: "unknown"}")
            onResult?.invoke(res)
            onComplete?.invoke()
            res
        }
    }

    fun playLocalFile(
        file: File,
        label: String = "Local audio clip",
        onResult: ((SpeechPlaybackResult) -> Unit)? = null,
        onComplete: (() -> Unit)? = null
    ): SpeechPlaybackResult {
        stop()
        if (!file.exists() || file.length() <= 0L) {
            val err = SpeechPlaybackResult.Error("Audio clip file is missing or empty.")
            onResult?.invoke(err)
            onComplete?.invoke()
            return err
        }
        return try {
            val player = MediaPlayer()
            mediaPlayer = player
            player.setDataSource(file.absolutePath)
            player.setOnCompletionListener {
                _isSpeaking.value = false
                it.release()
                if (mediaPlayer === it) mediaPlayer = null
                mainHandler.post { onComplete?.invoke() }
            }
            player.setOnErrorListener { mp, _, _ ->
                _isSpeaking.value = false
                mp.release()
                if (mediaPlayer === mp) mediaPlayer = null
                mainHandler.post { onComplete?.invoke() }
                true
            }
            player.prepare()
            _isSpeaking.value = true
            player.start()
            val res = SpeechPlaybackResult.Started(label, "Playing $label.")
            onResult?.invoke(res)
            res
        } catch (e: Exception) {
            _isSpeaking.value = false
            Log.w(TAG, "Failed playing local audio file: ${e.message}")
            val res = SpeechPlaybackResult.Error("Could not play local audio clip.")
            onResult?.invoke(res)
            onComplete?.invoke()
            res
        }
    }

    private fun playLocalAsset(
        assetPath: String,
        onResult: ((SpeechPlaybackResult) -> Unit)?,
        onComplete: (() -> Unit)?
    ): SpeechPlaybackResult {
        stop()
        return try {
            val afd = appContext.assets.openFd(assetPath)
            val player = MediaPlayer()
            mediaPlayer = player
            player.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            afd.close()
            player.setOnCompletionListener {
                _isSpeaking.value = false
                it.release()
                if (mediaPlayer === it) mediaPlayer = null
                mainHandler.post { onComplete?.invoke() }
            }
            player.setOnErrorListener { mp, _, _ ->
                _isSpeaking.value = false
                mp.release()
                if (mediaPlayer === mp) mediaPlayer = null
                mainHandler.post { onComplete?.invoke() }
                true
            }
            player.prepare()
            _isSpeaking.value = true
            player.start()
            val res = SpeechPlaybackResult.Started("Recorded Santali Audio", "Playing bundled Santali phrase recording.")
            onResult?.invoke(res)
            res
        } catch (e: Exception) {
            _isSpeaking.value = false
            Log.w(TAG, "Failed playing Santali asset '$assetPath': ${e.message}")
            val res = SpeechPlaybackResult.Error("Could not play recorded Santali audio clip.")
            onResult?.invoke(res)
            onComplete?.invoke()
            res
        }
    }

    override fun stop() {
        _isSpeaking.value = false
        val cb = currentCallback
        currentCallback = null
        if (cb != null) {
            mainHandler.post { cb.invoke() }
        }
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
    }

    override fun shutdown() {
        stop()
        try {
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        isInitialized = false
    }
}
