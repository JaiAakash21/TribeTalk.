package org.tribetalk.ui.screens

import org.junit.Assert.*
import org.junit.Test
import org.tribetalk.audio.SpeechInputState
import org.tribetalk.audio.SpeechPlaybackResult
import org.tribetalk.core.translation.EducationalCategory
import org.tribetalk.core.translation.Language
import org.tribetalk.core.translation.TranslationConfidence
import org.tribetalk.core.translation.TranslationEntry
import org.tribetalk.core.translation.TranslationProvenance
import org.tribetalk.core.translation.TranslationResult
import org.tribetalk.core.translation.ValidationStatus
import org.tribetalk.ui.components.PipelineUiState

class TranslationSessionControllerTest {

    @Test
    fun initialStateIsIdleHindiToSantaliWithEmptyHistory() {
        val controller = TranslationSessionController()
        assertEquals(PipelineUiState.IDLE, controller.uiState.value)
        assertTrue(controller.isHindiToSantali.value)
        assertTrue(controller.conversations.value.isEmpty())
        assertFalse(controller.isRecording.value)
        assertEquals("", controller.textInput.value)
        assertNull(controller.pendingRecognizedText.value)
        assertNull(controller.statusMessage.value)
    }

    @Test
    fun manualTranslationSuccessAndUnsupportedFlows() {
        val controller = TranslationSessionController()
        assertNull(controller.consumeManualTextOrWarn())
        assertNotNull(controller.statusMessage.value)

        controller.onTextInputChanged("  किताब निकालो  ")
        val text = controller.consumeManualTextOrWarn()
        assertEquals("किताब निकालो", text)
        assertEquals("", controller.textInput.value)

        val okExchange = controller.executeTranslation(
            rawText = text!!,
            inputSource = "TEXT",
            measuredLatencyMs = 1.4f,
            translateFn = { req ->
                TranslationResult(
                    originalText = req.text,
                    normalizedInput = req.text,
                    translatedText = "ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ",
                    sourceLanguage = req.sourceLanguage,
                    targetLanguage = req.targetLanguage,
                    provenance = TranslationProvenance.CURATED_PHRASE,
                    confidence = TranslationConfidence.MEDIUM_CURATED,
                    isTeacherValidated = false,
                    needsReview = false,
                    isSupported = true
                )
            }
        )
        assertTrue(okExchange.isSupported)
        assertEquals("ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ", okExchange.targetText)
        assertEquals(1.4f, okExchange.totalLatencyMs, 0.001f)
        assertEquals(PipelineUiState.IDLE, controller.uiState.value)
        assertEquals(1, controller.conversations.value.size)

        val unsup = controller.executeTranslation(
            rawText = "क्वांटम यांत्रिकी",
            inputSource = "TEXT",
            measuredLatencyMs = 0.8f,
            translateFn = { req ->
                TranslationResult(
                    originalText = req.text,
                    normalizedInput = req.text,
                    translatedText = "",
                    sourceLanguage = req.sourceLanguage,
                    targetLanguage = req.targetLanguage,
                    provenance = TranslationProvenance.NONE,
                    confidence = TranslationConfidence.UNSUPPORTED,
                    isTeacherValidated = false,
                    needsReview = true,
                    isSupported = false,
                    unsupportedTerms = listOf("क्वांटम", "यांत्रिकी"),
                    errorMessage = "No verified offline translation found."
                )
            }
        )
        assertFalse(unsup.isSupported)
        assertEquals("No verified offline translation found.", controller.statusMessage.value)
        assertEquals(2, controller.conversations.value.size)
    }

    @Test
    fun speechLifecycleEditablePreviewAndPermissionRecovery() {
        val controller = TranslationSessionController()

        controller.onMicrophonePermissionDenied()
        assertFalse(controller.isRecording.value)
        assertEquals(PipelineUiState.IDLE, controller.uiState.value)
        assertTrue(controller.statusMessage.value!!.contains("denied"))

        controller.onSpeechStateChanged(SpeechInputState.LISTENING)
        assertTrue(controller.isRecording.value)
        assertEquals(PipelineUiState.LISTENING, controller.uiState.value)

        controller.onSpeechStateChanged(SpeechInputState.PROCESSING)
        assertFalse(controller.isRecording.value)
        assertEquals(PipelineUiState.TRANSCRIBING, controller.uiState.value)

        controller.onSpeechStateChanged(SpeechInputState.RECOGNIZED)
        controller.onSpeechRecognized("किताब निकालो", isOffline = false)
        assertEquals("किताब निकालो", controller.pendingRecognizedText.value)
        assertFalse(controller.pendingRecognizedWasOffline.value)

        // Teacher corrects recognized text before translating
        controller.onPendingRecognizedTextChanged("घेरे में बैठो")
        assertEquals("घेरे में बैठो", controller.consumeRecognizedTextOrWarn())
        assertNull(controller.pendingRecognizedText.value)

        // Swapping direction clears pending recognized text
        controller.onSpeechRecognized("नमस्ते", isOffline = true)
        controller.swapDirection()
        assertFalse(controller.isHindiToSantali.value)
        assertNull(controller.pendingRecognizedText.value)

        // Error and cancel recovery
        controller.onSpeechError("No speech detected")
        assertFalse(controller.isRecording.value)
        assertEquals(PipelineUiState.IDLE, controller.uiState.value)
        assertEquals("No speech detected", controller.statusMessage.value)

        controller.onSpeechStateChanged(SpeechInputState.LISTENING)
        controller.onRecordingCancelled()
        assertFalse(controller.isRecording.value)
        assertEquals(PipelineUiState.IDLE, controller.uiState.value)
    }

    @Test
    fun playbackStatusAndTeacherApprovalUpdateCardsInPlace() {
        val controller = TranslationSessionController()
        controller.executeTranslation(
            rawText = "नया शब्द",
            inputSource = "TEXT",
            measuredLatencyMs = 0.5f,
            translateFn = { req ->
                TranslationResult(
                    originalText = req.text,
                    normalizedInput = req.text,
                    translatedText = "",
                    sourceLanguage = req.sourceLanguage,
                    targetLanguage = req.targetLanguage,
                    provenance = TranslationProvenance.NONE,
                    confidence = TranslationConfidence.UNSUPPORTED,
                    isTeacherValidated = false,
                    needsReview = true,
                    isSupported = false
                )
            }
        )

        val approved = TranslationEntry(
            id = "TT-USER-1",
            sourceText = "नया शब्द।",
            targetText = "ᱱᱟᱣᱟ ᱟᱹᱲᱟᱹ",
            sourceLanguage = Language.HINDI,
            targetLanguage = Language.SANTALI,
            category = EducationalCategory.READING_WRITING,
            validationStatus = ValidationStatus.TEACHER_APPROVED,
            provenance = TranslationProvenance.TEACHER_APPROVED
        )
        controller.onTeacherEntrySaved(approved)
        val updated = controller.conversations.value.first()
        assertTrue(updated.isSupported)
        assertTrue(updated.isTeacherValidated)
        assertFalse(updated.needsReview)
        assertEquals("ᱱᱟᱣᱟ ᱟᱹᱲᱟᱹ", updated.targetText)
        assertEquals(TranslationConfidence.HIGH_TEACHER_VALIDATED, updated.confidence)

        controller.onPlaybackResult(
            SpeechPlaybackResult.Unavailable("Santali", "No native voice.", "Showing Ol Chiki text.")
        )
        assertEquals(PipelineUiState.IDLE, controller.uiState.value)
        assertTrue(controller.statusMessage.value!!.contains("No native voice."))

        controller.onPlaybackResult(SpeechPlaybackResult.Started("Hindi TTS", "ok"), isHint = true)
        assertEquals(PipelineUiState.PLAYING, controller.uiState.value)
        assertTrue(controller.statusMessage.value!!.contains("NOT native Santali TTS"))

        controller.onPlaybackCompleted()
        assertEquals(PipelineUiState.IDLE, controller.uiState.value)

        controller.onPlaybackResult(SpeechPlaybackResult.Error("TTS error"))
        assertEquals(PipelineUiState.IDLE, controller.uiState.value)
        assertEquals("TTS error", controller.statusMessage.value)

        controller.clearHistory()
        assertTrue(controller.conversations.value.isEmpty())
    }
}
