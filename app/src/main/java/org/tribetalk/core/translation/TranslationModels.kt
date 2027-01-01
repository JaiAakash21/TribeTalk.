package org.tribetalk.core.translation

/**
 * Supported and planned languages for TribeTalk.
 *
 * Only [HINDI] and [SANTALI] are implemented for offline text translation.
 * [HO] and [MUNDARI] are declared strictly as architecture-level placeholders
 * for future extension and MUST NOT be advertised as working languages.
 */
enum class Language(
    val code: String,
    val nativeName: String,
    val englishName: String,
    val scriptName: String,
    val floresCode: String,
    val isImplemented: Boolean,
    val speechInputCapabilityNote: String,
    val speechOutputCapabilityNote: String
) {
    HINDI(
        code = "hi",
        nativeName = "हिन्दी",
        englishName = "Hindi",
        scriptName = "Devanagari",
        floresCode = "hin_Deva",
        isImplemented = true,
        speechInputCapabilityNote = "Uses on-device IndicConformer ONNX when installed, otherwise Android SpeechRecognizer (availability depends on device).",
        speechOutputCapabilityNote = "Uses Android TextToSpeech (hi-IN) only when voice data is installed on device."
    ),
    SANTALI(
        code = "sat",
        nativeName = "ᱥᱟᱱᱛᱟᱲᱤ",
        englishName = "Santali",
        scriptName = "Ol Chiki",
        floresCode = "sat_Olck",
        isImplemented = true,
        speechInputCapabilityNote = "Requires optional on-device Santali IndicConformer ONNX model (not bundled in APK).",
        speechOutputCapabilityNote = "No native Android Santali TTS voice or recorded audio pack bundled. Falls back explicitly to Ol Chiki text."
    ),
    HO(
        code = "hoc",
        nativeName = "Ho",
        englishName = "Ho",
        scriptName = "Warang Citi",
        floresCode = "hoc_Wara",
        isImplemented = false,
        speechInputCapabilityNote = "Planned — not yet implemented.",
        speechOutputCapabilityNote = "Planned — not yet implemented."
    ),
    MUNDARI(
        code = "unr",
        nativeName = "Mundari",
        englishName = "Mundari",
        scriptName = "Devanagari / Mundari Bani",
        floresCode = "unr_Deva",
        isImplemented = false,
        speechInputCapabilityNote = "Planned — not yet implemented.",
        speechOutputCapabilityNote = "Planned — not yet implemented."
    );

    companion object {
        fun fromCode(code: String?): Language? {
            if (code.isNullOrBlank()) return null
            val normalized = code.trim().lowercase()
            return entries.firstOrNull {
                it.code.lowercase() == normalized ||
                    it.name.lowercase() == normalized ||
                    it.floresCode.lowercase() == normalized
            }
        }

        fun implemented(): List<Language> = entries.filter { it.isImplemented }

        fun supportedDirections(): List<Pair<Language, Language>> = listOf(
            HINDI to SANTALI,
            SANTALI to HINDI
        )

        fun isPairSupported(source: Language, target: Language): Boolean =
            source != target && source.isImplemented && target.isImplemented
    }
}

/**
 * Educational categories aligned with classroom MTB-MLE and FLN use cases.
 */
enum class EducationalCategory(val displayName: String) {
    GREETINGS("Greetings"),
    CLASSROOM_INSTRUCTIONS("Classroom Instructions"),
    NUMBERS_COUNTING("Numbers & Counting"),
    ARITHMETIC("Basic Arithmetic"),
    COLOURS_SHAPES("Colours & Shapes"),
    EVERYDAY_OBJECTS("Everyday Objects"),
    BASIC_SCIENCE("Basic Science"),
    READING_WRITING("Reading & Writing"),
    ATTENDANCE("Attendance"),
    CLASSROOM_ACTIVITIES("Classroom Activities"),
    ENCOURAGEMENT("Student Encouragement"),
    SAFETY("Safety Instructions"),
    GENERAL("General Classroom");

    companion object {
        fun fromString(raw: String?): EducationalCategory {
            if (raw.isNullOrBlank()) return GENERAL
            val norm = raw.trim().uppercase().replace(' ', '_').replace('&', '_').replace(Regex("_+"), "_")
            return entries.firstOrNull { it.name == norm } ?: GENERAL
        }
    }
}

/**
 * Provenance describing where a translation or entry came from.
 */
enum class TranslationProvenance(val displayLabel: String) {
    TEACHER_APPROVED("Teacher Approved"),
    CURATED_PHRASE("Curated Phrase"),
    CURATED_SEED("Curated Seed"),
    CURATED_LEXICON("Curated Lexicon"),
    COMMUNITY_CORPUS("Community Corpus (Tatoeba)"),
    ON_DEVICE_NMT("On-Device Neural NMT"),
    DICTIONARY_FALLBACK("Word-by-Word Heuristic"),
    NONE("Unsupported");

    companion object {
        fun fromString(raw: String?): TranslationProvenance {
            if (raw.isNullOrBlank()) return CURATED_SEED
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: CURATED_SEED
        }
    }
}

/**
 * Heuristic confidence / review classification.
 *
 * IMPORTANT: These are deterministic rule-based categories, NOT statistically
 * calibrated accuracy probabilities. Do not display percentages for these values.
 */
enum class TranslationConfidence(val displayLabel: String) {
    HIGH_TEACHER_VALIDATED("Heuristic: Teacher-validated exact match"),
    MEDIUM_CURATED("Heuristic: Curated repository entry"),
    LOW_HEURISTIC_PARTIAL("Heuristic: Partial / word-by-word (review recommended)"),
    NEEDS_REVIEW("Needs Review: Unverified or flagged source"),
    UNSUPPORTED("Unsupported: No verified translation found")
}

/**
 * Validation lifecycle status for entries stored in translation memory.
 */
enum class ValidationStatus(val displayLabel: String) {
    TEACHER_APPROVED("Teacher Approved"),
    CURATED("Curated (Unreviewed)"),
    PENDING_REVIEW("Pending Review"),
    NEEDS_REVIEW("Needs Review"),
    REJECTED("Rejected");

    companion object {
        fun fromString(raw: String?): ValidationStatus {
            if (raw.isNullOrBlank()) return PENDING_REVIEW
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: PENDING_REVIEW
        }
    }
}

/**
 * Input request passed to a [TranslationEngine].
 */
data class TranslationRequest(
    val text: String,
    val sourceLanguage: Language,
    val targetLanguage: Language,
    val maxLength: Int = DEFAULT_MAX_INPUT_LENGTH
) {
    companion object {
        const val DEFAULT_MAX_INPUT_LENGTH = 500
    }
}

/**
 * Rich, transparent output from a [TranslationEngine].
 */
data class TranslationResult(
    val originalText: String,
    val normalizedInput: String,
    val translatedText: String,
    val sourceLanguage: Language,
    val targetLanguage: Language,
    val provenance: TranslationProvenance,
    val confidence: TranslationConfidence,
    val isTeacherValidated: Boolean,
    val needsReview: Boolean,
    val isSupported: Boolean,
    val unsupportedTerms: List<String> = emptyList(),
    val ambiguityNote: String? = null,
    val sourceAttribution: String? = null,
    val errorMessage: String? = null,
    val latencyMs: Float = 0f,
    val matchedEntryId: String? = null
)

/**
 * A single translation memory record with provenance and validation metadata.
 */
data class TranslationEntry(
    val id: String,
    val sourceText: String,
    val targetText: String,
    val sourceLanguage: Language,
    val targetLanguage: Language,
    val category: EducationalCategory = EducationalCategory.GENERAL,
    val validationStatus: ValidationStatus = ValidationStatus.PENDING_REVIEW,
    val provenance: TranslationProvenance = TranslationProvenance.TEACHER_APPROVED,
    val sourceId: String = "",
    val license: String = "Local classroom entry",
    val notes: String = "",
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val isUserGenerated: Boolean = false
)

/**
 * Common interface implemented by offline and future pluggable translation engines.
 */
interface TranslationEngine {
    val engineName: String
    fun supportedDirections(): List<Pair<Language, Language>>
    fun translate(request: TranslationRequest): TranslationResult
}

/**
 * Summary counts for reporting actual dataset and translation memory state.
 */
data class TranslationMemoryCounts(
    val total: Int,
    val curated: Int,
    val teacherApproved: Int,
    val pendingReview: Int,
    val needsReview: Int,
    val rejected: Int,
    val userGenerated: Int,
    val hindiToSantali: Int,
    val santaliToHindi: Int,
    val communityCorpus: Int
)

/**
 * Outcome summary returned from a local CSV import operation.
 */
data class CsvImportReport(
    val imported: Int,
    val skippedDuplicates: Int,
    val malformedRows: Int,
    val invalidLanguageRows: Int,
    val blankRows: Int,
    val errorMessage: String? = null
)
