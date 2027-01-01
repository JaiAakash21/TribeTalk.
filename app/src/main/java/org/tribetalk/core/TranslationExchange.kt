package org.tribetalk.core

import org.tribetalk.core.translation.TranslationConfidence
import org.tribetalk.core.translation.TranslationProvenance

/**
 * Immutable container for a single bidirectional speech/text translation exchange.
 * Default parameter values preserve compatibility with any JNI callers.
 */
data class TranslationExchange(
    val sourceText: String,
    val targetText: String,
    val sourceLanguage: String,
    val targetLanguage: String,
    val audioSamples: FloatArray = FloatArray(0),
    val totalLatencyMs: Float = 0f,
    val success: Boolean = true,
    val errorMessage: String = "",
    val provenance: TranslationProvenance = TranslationProvenance.NONE,
    val confidence: TranslationConfidence = TranslationConfidence.UNSUPPORTED,
    val isTeacherValidated: Boolean = false,
    val needsReview: Boolean = false,
    val isSupported: Boolean = success && targetText.isNotBlank(),
    val unsupportedTerms: List<String> = emptyList(),
    val ambiguityNote: String? = null,
    val sourceAttribution: String? = null,
    val matchedEntryId: String? = null,
    val inputSource: String = "TEXT"
) {
    val hasAudio: Boolean
        get() = audioSamples.isNotEmpty()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as TranslationExchange

        if (sourceText != other.sourceText) return false
        if (targetText != other.targetText) return false
        if (sourceLanguage != other.sourceLanguage) return false
        if (targetLanguage != other.targetLanguage) return false
        if (!audioSamples.contentEquals(other.audioSamples)) return false
        if (totalLatencyMs != other.totalLatencyMs) return false
        if (success != other.success) return false
        if (errorMessage != other.errorMessage) return false
        if (provenance != other.provenance) return false
        if (confidence != other.confidence) return false
        if (isTeacherValidated != other.isTeacherValidated) return false
        if (needsReview != other.needsReview) return false
        if (isSupported != other.isSupported) return false
        if (unsupportedTerms != other.unsupportedTerms) return false
        if (ambiguityNote != other.ambiguityNote) return false
        if (sourceAttribution != other.sourceAttribution) return false
        if (matchedEntryId != other.matchedEntryId) return false
        if (inputSource != other.inputSource) return false

        return true
    }

    override fun hashCode(): Int {
        var result = sourceText.hashCode()
        result = 31 * result + targetText.hashCode()
        result = 31 * result + sourceLanguage.hashCode()
        result = 31 * result + targetLanguage.hashCode()
        result = 31 * result + audioSamples.contentHashCode()
        result = 31 * result + totalLatencyMs.hashCode()
        result = 31 * result + success.hashCode()
        result = 31 * result + errorMessage.hashCode()
        result = 31 * result + provenance.hashCode()
        result = 31 * result + confidence.hashCode()
        result = 31 * result + isTeacherValidated.hashCode()
        result = 31 * result + needsReview.hashCode()
        result = 31 * result + isSupported.hashCode()
        result = 31 * result + unsupportedTerms.hashCode()
        result = 31 * result + (ambiguityNote?.hashCode() ?: 0)
        result = 31 * result + (sourceAttribution?.hashCode() ?: 0)
        result = 31 * result + (matchedEntryId?.hashCode() ?: 0)
        result = 31 * result + inputSource.hashCode()
        return result
    }
}
