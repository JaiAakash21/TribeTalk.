package org.tribetalk.ui.screens

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.tribetalk.audio.AndroidSpeechInputController
import org.tribetalk.audio.OnnxConformerAsr
import org.tribetalk.audio.SpeechInputCapability
import org.tribetalk.audio.SpeechOutputCapability
import org.tribetalk.audio.TribeTalkTtsManager
import org.tribetalk.audio.VoiceDiagnostics
import org.tribetalk.core.NativePipeline
import org.tribetalk.core.TranslationExchange
import org.tribetalk.core.TribeTalkTranslator
import org.tribetalk.core.translation.CsvImportReport
import org.tribetalk.core.translation.EducationalCategory
import org.tribetalk.core.translation.Language
import org.tribetalk.core.translation.TextNormalizer
import org.tribetalk.core.translation.TranslationEntry
import org.tribetalk.core.translation.TranslationMemoryCounts
import org.tribetalk.core.translation.ValidationStatus
import org.tribetalk.curriculum.ai.QwenLocalModel
import org.tribetalk.ui.components.PipelineUiState
import java.io.File

class TranslationViewModel(application: Application) : AndroidViewModel(application) {
    companion object {
        private const val TAG = "TranslationViewModel"
    }

    private val session = TranslationSessionController()
    private val speechInputController = AndroidSpeechInputController(application)
    val onnxConformerAsr: OnnxConformerAsr
        get() = speechInputController.onnxConformerAsr

    private val ttsManager = TribeTalkTtsManager(application)

    val amplitude = speechInputController.amplitude
    val isPlayingAudio = ttsManager.isSpeaking

    val uiState: StateFlow<PipelineUiState> = session.uiState
    val isHindiToSantali: StateFlow<Boolean> = session.isHindiToSantali
    val conversations: StateFlow<List<TranslationExchange>> = session.conversations
    val isRecording: StateFlow<Boolean> = session.isRecording
    val textInput: StateFlow<String> = session.textInput
    val pendingRecognizedText: StateFlow<String?> = session.pendingRecognizedText
    val pendingRecognizedWasOffline: StateFlow<Boolean> = session.pendingRecognizedWasOffline
    val statusMessage: StateFlow<String?> = session.statusMessage

    private val _memoryEntries = MutableStateFlow<List<TranslationEntry>>(emptyList())
    val memoryEntries: StateFlow<List<TranslationEntry>> = _memoryEntries.asStateFlow()

    private val _memoryCounts = MutableStateFlow(
        TranslationMemoryCounts(0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
    )
    val memoryCounts: StateFlow<TranslationMemoryCounts> = _memoryCounts.asStateFlow()

    private val _memoryLoaded = MutableStateFlow(false)
    val memoryLoaded: StateFlow<Boolean> = _memoryLoaded.asStateFlow()

    private val _recordedSantaliKeys = MutableStateFlow<Set<String>>(emptySet())
    val recordedSantaliKeys: StateFlow<Set<String>> = _recordedSantaliKeys.asStateFlow()

    private val _voiceDiagnostics = MutableStateFlow(
        VoiceDiagnostics(
            hindiAsrCapability = SpeechInputCapability.UNAVAILABLE,
            santaliAsrCapability = SpeechInputCapability.UNAVAILABLE,
            hindiTtsCapability = SpeechOutputCapability.INITIALIZING,
            santaliTtsCapability = SpeechOutputCapability.INITIALIZING,
            santaliRecordedAssetCount = 0,
            isHindiOnnxAsrInstalled = false,
            isSantaliOnnxAsrInstalled = false,
            isIndicTrans2NmtInstalled = false,
            isQwenSlmInstalled = false
        )
    )
    val voiceDiagnostics: StateFlow<VoiceDiagnostics> = _voiceDiagnostics.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            TribeTalkTranslator.initialize(application)
            refreshMemoryStateInternal()
            val assetDir = application.filesDir.absolutePath
            NativePipeline.init(assetDir)
            refreshDiagnosticsInternal()
        }
    }

    fun swapDirection() {
        ttsManager.stop()
        session.swapDirection()
    }

    fun onTextInputChanged(newText: String) = session.onTextInputChanged(newText)

    fun clearTextInput() = session.clearTextInput()

    fun onPendingRecognizedTextChanged(newText: String) = session.onPendingRecognizedTextChanged(newText)

    fun dismissRecognizedText() = session.dismissRecognizedText()

    fun confirmRecognizedTextAndTranslate() {
        val text = session.consumeRecognizedTextOrWarn() ?: return
        translateInternal(text, inputSource = "VOICE")
    }

    fun notifyStatusMessage(message: String) = session.setStatusMessage(message)

    fun clearStatusMessage() = session.setStatusMessage(null)

    fun refreshDiagnostics() {
        viewModelScope.launch(Dispatchers.IO) {
            refreshDiagnosticsInternal()
        }
    }

    private fun refreshDiagnosticsInternal() {
        val qwenInstalled = try {
            QwenLocalModel(getApplication()).hasModelFiles()
        } catch (_: Throwable) {
            false
        }
        _voiceDiagnostics.value = VoiceDiagnostics(
            hindiAsrCapability = speechInputController.detectCapability(Language.HINDI),
            santaliAsrCapability = speechInputController.detectCapability(Language.SANTALI),
            hindiTtsCapability = ttsManager.checkCapability("hi"),
            santaliTtsCapability = ttsManager.checkCapability("sat"),
            santaliRecordedAssetCount = ttsManager.santaliRecordedAssetCount(),
            santaliTeacherRecordedCount = ttsManager.teacherRecordedCount(),
            isHindiOnnxAsrInstalled = onnxConformerAsr.hasModelFiles(isHindi = true),
            isSantaliOnnxAsrInstalled = onnxConformerAsr.hasModelFiles(isHindi = false),
            isIndicTrans2NmtInstalled = TribeTalkTranslator.isNeuralNmtModelInstalled(),
            isQwenSlmInstalled = qwenInstalled,
            physicalDeviceVerified = false
        )
    }

    fun onMicrophonePermissionDenied() = session.onMicrophonePermissionDenied()

    fun toggleRecording() {
        if (isRecording.value) {
            stopRecording()
        } else {
            startRecording()
        }
    }

    fun cancelRecording() {
        speechInputController.cancel()
        session.onRecordingCancelled()
    }

    private fun startRecording() {
        ttsManager.stop()
        val srcLang = if (isHindiToSantali.value) Language.HINDI else Language.SANTALI
        val started = speechInputController.startListening(
            language = srcLang,
            onStateChanged = { state ->
                viewModelScope.launch(Dispatchers.Main) {
                    session.onSpeechStateChanged(state)
                }
            },
            onRecognized = { recognized, isOffline ->
                Log.i(TAG, "Speech recognized (len=${recognized.length}, offline=$isOffline)")
                viewModelScope.launch(Dispatchers.Main) {
                    session.onSpeechRecognized(recognized, isOffline)
                }
            },
            onError = { errorMsg ->
                viewModelScope.launch(Dispatchers.Main) {
                    session.onSpeechError(errorMsg)
                }
            }
        )

        if (!started) {
            session.onRecordingStartFailed()
        }
    }

    private fun stopRecording() {
        session.onRecordingStopping()
        speechInputController.stopListening()
    }

    fun translateManualText() {
        val text = session.consumeManualTextOrWarn() ?: return
        translateInternal(text, inputSource = "TEXT")
    }

    fun translateDirect(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        translateInternal(trimmed, inputSource = "QUICK_PHRASE")
    }

    private fun translateInternal(rawText: String, inputSource: String) {
        viewModelScope.launch(Dispatchers.IO) {
            session.setUiState(PipelineUiState.TRANSLATING)
            TribeTalkTranslator.initialize(getApplication())

            val isHiToSat = isHindiToSantali.value
            val srcLang = if (isHiToSat) Language.HINDI else Language.SANTALI
            val tgtLang = if (isHiToSat) Language.SANTALI else Language.HINDI

            val t0 = System.nanoTime()
            val result = TribeTalkTranslator.translateRich(
                org.tribetalk.core.translation.TranslationRequest(
                    text = rawText,
                    sourceLanguage = srcLang,
                    targetLanguage = tgtLang
                )
            )
            val measuredLatencyMs = ((System.nanoTime() - t0) / 1_000_000.0).toFloat()

            withContext(Dispatchers.Main) {
                session.recordTranslationResult(
                    rawText = rawText,
                    result = result,
                    inputSource = inputSource,
                    measuredLatencyMs = measuredLatencyMs
                )
            }
        }
    }

    fun playAudio(exchange: TranslationExchange) {
        if (!exchange.isSupported || exchange.targetText.isBlank()) {
            session.setStatusMessage("No translated text available to play.")
            return
        }
        val playbackResult = ttsManager.speakWithStatus(
            text = exchange.targetText,
            targetLang = exchange.targetLanguage,
            onComplete = {
                viewModelScope.launch(Dispatchers.Main) {
                    session.onPlaybackCompleted()
                }
            }
        )
        session.onPlaybackResult(playbackResult, isHint = false)
    }

    fun playApproximateHindiHint(olChikiText: String) {
        if (olChikiText.isBlank()) return
        val result = ttsManager.speakApproximateHindiPhoneticHint(
            olChikiText = olChikiText,
            onComplete = {
                viewModelScope.launch(Dispatchers.Main) {
                    session.onPlaybackCompleted()
                }
            }
        )
        session.onPlaybackResult(result, isHint = true)
    }

    fun clearHistory() {
        ttsManager.stop()
        session.clearHistory()
        NativePipeline.trimMemory()
    }

    fun refreshMemory() {
        viewModelScope.launch(Dispatchers.IO) {
            TribeTalkTranslator.initialize(getApplication())
            refreshMemoryStateInternal()
        }
    }

    private fun refreshMemoryStateInternal() {
        val repo = TribeTalkTranslator.getMemoryRepository() ?: return
        _memoryEntries.value = repo.getAllEntries()
        _memoryCounts.value = repo.counts()
        _recordedSantaliKeys.value = ttsManager.getRecordedAudioStore().recordedKeys()
        _memoryLoaded.value = true
    }

    fun hasRecordedSantaliClip(santaliText: String): Boolean =
        _recordedSantaliKeys.value.contains(TextNormalizer.normalizeKey(santaliText))

    fun saveSantaliRecording(
        santaliText: String,
        tempFile: File,
        durationMs: Long,
        consentConfirmed: Boolean,
        onDone: ((Boolean) -> Unit)? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = ttsManager.getRecordedAudioStore().saveRecording(
                santaliText = santaliText,
                tempClipFile = tempFile,
                durationMs = durationMs,
                consentConfirmed = consentConfirmed
            )
            tempFile.delete()
            if (res.isSuccess) {
                _recordedSantaliKeys.value = ttsManager.getRecordedAudioStore().recordedKeys()
                refreshDiagnosticsInternal()
                session.setStatusMessage("Saved consented Santali phrase clip locally (never uploaded).")
            } else {
                session.setStatusMessage(res.exceptionOrNull()?.message ?: "Could not save recording.")
            }
            withContext(Dispatchers.Main) {
                onDone?.invoke(res.isSuccess)
            }
        }
    }

    fun deleteSantaliRecording(santaliText: String) {
        viewModelScope.launch(Dispatchers.IO) {
            if (ttsManager.getRecordedAudioStore().deleteRecording(santaliText)) {
                _recordedSantaliKeys.value = ttsManager.getRecordedAudioStore().recordedKeys()
                refreshDiagnosticsInternal()
                session.setStatusMessage("Deleted local Santali phrase recording.")
            }
        }
    }

    fun clearAllSantaliRecordings() {
        viewModelScope.launch(Dispatchers.IO) {
            val removed = ttsManager.getRecordedAudioStore().clearAll()
            _recordedSantaliKeys.value = emptySet()
            refreshDiagnosticsInternal()
            session.setStatusMessage("Cleared $removed local Santali recording(s).")
        }
    }

    fun previewAudioFile(file: File) {
        val result = ttsManager.playLocalFile(
            file = file,
            label = "Recording preview",
            onComplete = { viewModelScope.launch(Dispatchers.Main) { session.onPlaybackCompleted() } }
        )
        session.onPlaybackResult(result)
    }

    fun playSavedSantaliClip(santaliText: String) {
        val file = ttsManager.getRecordedAudioStore().findFile(santaliText)
        if (file == null) {
            session.setStatusMessage("No saved Santali clip found for this phrase.")
            return
        }
        val result = ttsManager.playLocalFile(
            file = file,
            label = "Teacher-recorded Santali clip",
            onComplete = { viewModelScope.launch(Dispatchers.Main) { session.onPlaybackCompleted() } }
        )
        session.onPlaybackResult(result)
    }

    fun saveMemoryEntry(
        sourceText: String,
        targetText: String,
        sourceLanguage: Language,
        targetLanguage: Language,
        category: EducationalCategory,
        status: ValidationStatus,
        notes: String,
        existingId: String? = null,
        onComplete: ((Result<TranslationEntry>) -> Unit)? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            TribeTalkTranslator.initialize(getApplication())
            val repo = TribeTalkTranslator.getMemoryRepository()
            val result = repo?.addOrUpdateEntry(
                sourceText = sourceText,
                targetText = targetText,
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage,
                category = category,
                status = status,
                notes = notes,
                existingId = existingId
            ) ?: Result.failure(IllegalStateException("Translation memory is unavailable."))

            if (result.isSuccess) {
                TribeTalkTranslator.notifyMemoryChanged()
                val saved = result.getOrThrow()
                refreshMemoryStateInternal()
                session.onTeacherEntrySaved(saved)
            } else {
                session.setStatusMessage(result.exceptionOrNull()?.message ?: "Could not save translation entry.")
            }

            withContext(Dispatchers.Main) {
                onComplete?.invoke(result)
            }
        }
    }

    fun approveEntry(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val repo = TribeTalkTranslator.getMemoryRepository() ?: return@launch
            val res = repo.approveEntry(id)
            if (res.isSuccess) {
                TribeTalkTranslator.notifyMemoryChanged()
                refreshMemoryStateInternal()
                session.onTeacherEntrySaved(res.getOrThrow())
            } else {
                session.setStatusMessage(res.exceptionOrNull()?.message ?: "Approval failed.")
            }
        }
    }

    fun rejectEntry(id: String, reason: String = "Rejected by teacher during review") {
        viewModelScope.launch(Dispatchers.IO) {
            val repo = TribeTalkTranslator.getMemoryRepository() ?: return@launch
            val res = repo.rejectEntry(id, reason)
            if (res.isSuccess) {
                TribeTalkTranslator.notifyMemoryChanged()
                refreshMemoryStateInternal()
                session.setStatusMessage("Translation rejected and excluded from lookup.")
            } else {
                session.setStatusMessage(res.exceptionOrNull()?.message ?: "Rejection failed.")
            }
        }
    }

    fun markNeedsReview(id: String, note: String = "Flagged for native-speaker review") {
        viewModelScope.launch(Dispatchers.IO) {
            val repo = TribeTalkTranslator.getMemoryRepository() ?: return@launch
            val res = repo.markNeedsReview(id, note)
            if (res.isSuccess) {
                TribeTalkTranslator.notifyMemoryChanged()
                refreshMemoryStateInternal()
                session.setStatusMessage("Flagged entry as Needs Review.")
            }
        }
    }

    fun deleteUserEntry(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val repo = TribeTalkTranslator.getMemoryRepository() ?: return@launch
            if (repo.deleteUserEntry(id)) {
                TribeTalkTranslator.notifyMemoryChanged()
                refreshMemoryStateInternal()
                session.setStatusMessage("Removed teacher entry.")
            } else {
                session.setStatusMessage("Built-in curated entries cannot be deleted; use Reject to hide them.")
            }
        }
    }

    fun clearUserEntries() {
        viewModelScope.launch(Dispatchers.IO) {
            val repo = TribeTalkTranslator.getMemoryRepository() ?: return@launch
            val count = repo.clearUserEntries()
            TribeTalkTranslator.notifyMemoryChanged()
            refreshMemoryStateInternal()
            session.setStatusMessage("Cleared $count local teacher/imported entries. Curated baseline preserved.")
        }
    }

    fun buildExportCsv(userOnly: Boolean): String {
        val repo = TribeTalkTranslator.getMemoryRepository() ?: return ""
        return repo.exportToCsv(userOnly = userOnly)
    }

    fun importCsvContent(csvContent: String, onDone: ((CsvImportReport) -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            TribeTalkTranslator.initialize(getApplication())
            val repo = TribeTalkTranslator.getMemoryRepository()
            val report = repo?.importFromCsv(csvContent, importAsPendingReview = true)
                ?: CsvImportReport(0, 0, 0, 0, 0, errorMessage = "Translation memory not initialized.")
            if (report.imported > 0) {
                TribeTalkTranslator.notifyMemoryChanged()
                refreshMemoryStateInternal()
            }
            session.setStatusMessage(
                report.errorMessage
                    ?: "Imported ${report.imported} entries (pending review). Skipped duplicates: ${report.skippedDuplicates}, malformed: ${report.malformedRows}, unsupported language: ${report.invalidLanguageRows}, blank: ${report.blankRows}."
            )
            withContext(Dispatchers.Main) {
                onDone?.invoke(report)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        speechInputController.release()
        ttsManager.shutdown()
        NativePipeline.releaseAll()
    }
}
