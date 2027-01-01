package org.tribetalk.ui.screens

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.tribetalk.audio.SpeechInputState
import org.tribetalk.audio.SpeechPlaybackResult
import org.tribetalk.core.TranslationExchange
import org.tribetalk.core.translation.Language
import org.tribetalk.core.translation.TextNormalizer
import org.tribetalk.core.translation.TranslationConfidence
import org.tribetalk.core.translation.TranslationEntry
import org.tribetalk.core.translation.TranslationRequest
import org.tribetalk.core.translation.TranslationResult
import org.tribetalk.core.translation.ValidationStatus
import org.tribetalk.ui.components.PipelineUiState

/**
 * Pure-Kotlin state machine backing [TranslationViewModel].
 * Kept free of Android framework types so ViewModel state transitions can be
 * tested deterministically on the JVM.
 */
class TranslationSessionController {

    private val _uiState = MutableStateFlow(PipelineUiState.IDLE)
    val uiState: StateFlow<PipelineUiState> = _uiState.asStateFlow()

    private val _isHindiToSantali = MutableStateFlow(true)
    val isHindiToSantali: StateFlow<Boolean> = _isHindiToSantali.asStateFlow()

    private val _conversations = MutableStateFlow<List<TranslationExchange>>(emptyList())
    val conversations: StateFlow<List<TranslationExchange>> = _conversations.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _textInput = MutableStateFlow("")
    val textInput: StateFlow<String> = _textInput.asStateFlow()

    private val _pendingRecognizedText = MutableStateFlow<String?>(null)
    val pendingRecognizedText: StateFlow<String?> = _pendingRecognizedText.asStateFlow()

    private val _pendingRecognizedWasOffline = MutableStateFlow(false)
    val pendingRecognizedWasOffline: StateFlow<Boolean> = _pendingRecognizedWasOffline.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun setStatusMessage(message: String?) {
        _statusMessage.value = message
    }

    fun setUiState(state: PipelineUiState) {
        _uiState.value = state
    }

    fun swapDirection() {
        _isHindiToSantali.value = !_isHindiToSantali.value
        _pendingRecognizedText.value = null
    }

    fun onTextInputChanged(newText: String) {
        _textInput.value = newText
    }

    fun clearTextInput() {
        _textInput.value = ""
    }

    fun consumeManualTextOrWarn(): String? {
        val text = _textInput.value.trim()
        if (text.isEmpty()) {
            _statusMessage.value = "Enter a phrase in Hindi or Santali first."
            return null
        }
        _textInput.value = ""
        return text
    }

    fun onPendingRecognizedTextChanged(newText: String) {
        _pendingRecognizedText.value = newText
    }

    fun dismissRecognizedText() {
        _pendingRecognizedText.value = null
    }

    fun consumeRecognizedTextOrWarn(): String? {
        val text = _pendingRecognizedText.value?.trim().orEmpty()
        if (text.isEmpty()) {
            _statusMessage.value = "Recognized text is empty. Type or record again."
            return null
        }
        _pendingRecognizedText.value = null
        return text
    }

    fun onMicrophonePermissionDenied() {
        _isRecording.value = false
        _uiState.value = PipelineUiState.IDLE
        _statusMessage.value = "Microphone permission was denied. Offline text translation remains fully available."
    }

    fun onRecordingCancelled() {
        _isRecording.value = false
        _uiState.value = PipelineUiState.IDLE
        _statusMessage.value = "Voice recording cancelled."
    }

    fun onRecordingStartFailed() {
        _isRecording.value = false
        _uiState.value = PipelineUiState.IDLE
    }

    fun onRecordingStopping() {
        _isRecording.value = false
        _uiState.value = PipelineUiState.TRANSCRIBING
    }

    fun onSpeechStateChanged(state: SpeechInputState) {
        when (state) {
            SpeechInputState.LISTENING -> {
                _isRecording.value = true
                _uiState.value = PipelineUiState.LISTENING
            }
            SpeechInputState.PROCESSING -> {
                _isRecording.value = false
                _uiState.value = PipelineUiState.TRANSCRIBING
            }
            SpeechInputState.RECOGNIZED,
            SpeechInputState.CANCELLED,
            SpeechInputState.IDLE -> {
                _isRecording.value = false
                _uiState.value = PipelineUiState.IDLE
            }
            SpeechInputState.ERROR -> {
                _isRecording.value = false
                _uiState.value = PipelineUiState.ERROR
            }
        }
    }

    fun onSpeechRecognized(recognized: String, isOffline: Boolean) {
        _pendingRecognizedText.value = recognized
        _pendingRecognizedWasOffline.value = isOffline
        _statusMessage.value = if (isOffline) {
            "Speech recognized offline. Review or edit the text, then tap Translate."
        } else {
            "Speech recognized via system recognizer. Review or edit the text, then tap Translate."
        }
    }

    fun onSpeechError(errorMsg: String) {
        _isRecording.value = false
        _statusMessage.value = errorMsg
        _uiState.value = PipelineUiState.IDLE
    }

    fun recordTranslationResult(
        rawText: String,
        result: TranslationResult,
        inputSource: String,
        measuredLatencyMs: Float
    ): TranslationExchange {
        val exchange = TranslationExchange(
            sourceText = result.normalizedInput.ifBlank { rawText },
            targetText = result.translatedText,
            sourceLanguage = result.sourceLanguage.code,
            targetLanguage = result.targetLanguage.code,
            audioSamples = FloatArray(0),
            totalLatencyMs = measuredLatencyMs,
            success = result.isSupported,
            errorMessage = result.errorMessage.orEmpty(),
            provenance = result.provenance,
            confidence = result.confidence,
            isTeacherValidated = result.isTeacherValidated,
            needsReview = result.needsReview,
            isSupported = result.isSupported,
            unsupportedTerms = result.unsupportedTerms,
            ambiguityNote = result.ambiguityNote,
            sourceAttribution = result.sourceAttribution,
            matchedEntryId = result.matchedEntryId,
            inputSource = inputSource
        )
        _conversations.value = listOf(exchange) + _conversations.value
        _uiState.value = PipelineUiState.IDLE
        if (!result.isSupported && !result.errorMessage.isNullOrBlank()) {
            _statusMessage.value = result.errorMessage
        }
        return exchange
    }

    fun executeTranslation(
        rawText: String,
        inputSource: String,
        translateFn: (TranslationRequest) -> TranslationResult,
        measuredLatencyMs: Float
    ): TranslationExchange {
        val isHiToSat = _isHindiToSantali.value
        val srcLang = if (isHiToSat) Language.HINDI else Language.SANTALI
        val tgtLang = if (isHiToSat) Language.SANTALI else Language.HINDI
        val result = translateFn(
            TranslationRequest(
                text = rawText,
                sourceLanguage = srcLang,
                targetLanguage = tgtLang
            )
        )
        return recordTranslationResult(rawText, result, inputSource, measuredLatencyMs)
    }

    fun onPlaybackResult(result: SpeechPlaybackResult, isHint: Boolean = false) {
        when (result) {
            is SpeechPlaybackResult.Started -> {
                _uiState.value = PipelineUiState.PLAYING
                if (isHint) {
                    _statusMessage.value = "Playing approximate Hindi-voice phonetic hint (NOT native Santali TTS)."
                }
            }
            is SpeechPlaybackResult.Unavailable -> {
                _uiState.value = PipelineUiState.IDLE
                _statusMessage.value = "${result.reason} ${result.fallbackMessage}"
            }
            is SpeechPlaybackResult.Error -> {
                _uiState.value = PipelineUiState.IDLE
                _statusMessage.value = result.reason
            }
        }
    }

    fun onPlaybackCompleted() {
        if (_uiState.value == PipelineUiState.PLAYING) {
            _uiState.value = PipelineUiState.IDLE
        }
    }

    fun onTeacherEntrySaved(saved: TranslationEntry) {
        if (saved.validationStatus == ValidationStatus.TEACHER_APPROVED) {
            val savedKey = TextNormalizer.normalizeKey(saved.sourceText)
            _conversations.value = _conversations.value.map { ex ->
                if (ex.sourceLanguage == saved.sourceLanguage.code &&
                    ex.targetLanguage == saved.targetLanguage.code &&
                    TextNormalizer.normalizeKey(ex.sourceText) == savedKey
                ) {
                    ex.copy(
                        targetText = saved.targetText,
                        success = true,
                        isSupported = true,
                        isTeacherValidated = true,
                        needsReview = false,
                        provenance = saved.provenance,
                        confidence = TranslationConfidence.HIGH_TEACHER_VALIDATED,
                        unsupportedTerms = emptyList(),
                        errorMessage = "",
                        matchedEntryId = saved.id
                    )
                } else {
                    ex
                }
            }
        }
        _statusMessage.value = when (saved.validationStatus) {
            ValidationStatus.TEACHER_APPROVED -> "Saved and teacher-approved offline."
            ValidationStatus.REJECTED -> "Marked entry as rejected."
            else -> "Saved translation memory entry (${saved.validationStatus.displayLabel})."
        }
    }

    fun clearHistory() {
        _conversations.value = emptyList()
    }
}
