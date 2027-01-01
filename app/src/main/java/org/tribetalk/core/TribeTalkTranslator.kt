package org.tribetalk.core

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import org.tribetalk.core.translation.Language
import org.tribetalk.core.translation.OfflineTranslationEngine
import org.tribetalk.core.translation.TextNormalizer
import org.tribetalk.core.translation.TranslationConfidence
import org.tribetalk.core.translation.TranslationMemoryRepository
import org.tribetalk.core.translation.TranslationProvenance
import org.tribetalk.core.translation.TranslationRequest
import org.tribetalk.core.translation.TranslationResult
import org.tribetalk.core.translation.CsvTranslationMemoryRepository
import java.io.File

/**
 * Facade for TribeTalk's offline Hindi <-> Santali translation pipeline.
 *
 * Delegates structured translation requests to [OfflineTranslationEngine] backed by
 * [CsvTranslationMemoryRepository] (curated baseline + persistent teacher-validated
 * overrides). Retains the legacy [translate] and [olChikiToSpeechPhonetics] signatures
 * so existing callers (e.g., FLN validators) continue to work unchanged.
 */
object TribeTalkTranslator {

    private const val TAG = "TribeTalkTranslator"
    private const val CURATED_ASSET_PATH = "translation_memory/curated_hi_sat.csv"
    private const val USER_TM_REL_PATH = "translation_memory/teacher_memory.csv"

    // Holds applicationContext only (never an Activity context).
    @SuppressLint("StaticFieldLeak")
    private var neuralTranslator: TribeTalkNeuralTranslator? = null
    private var engine: OfflineTranslationEngine? = null
    private var repository: TranslationMemoryRepository? = null

    private class SimpleLruCache<K, V>(private val maxEntries: Int) : LinkedHashMap<K, V>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean {
            return size > maxEntries
        }
    }

    private val translationCache = SimpleLruCache<String, TranslationResult>(512)
    private val phoneticsCache = SimpleLruCache<String, String>(512)
    private val lock = Any()

    @Volatile
    var cacheHits: Long = 0L
        private set

    @Volatile
    var cacheMisses: Long = 0L
        private set

    @Volatile
    var isMemoryLoaded: Boolean = false
        private set

    fun initialize(context: Context) {
        val appContext = context.applicationContext
        synchronized(lock) {
            if (neuralTranslator == null) {
                neuralTranslator = TribeTalkNeuralTranslator(appContext)
            }
            if (repository == null) {
                val userFile = File(appContext.filesDir, USER_TM_REL_PATH)
                val repo = CsvTranslationMemoryRepository(userFile)
                try {
                    appContext.assets.open(CURATED_ASSET_PATH).use { stream ->
                        val loaded = repo.loadCuratedFromStream(stream)
                        Log.i(TAG, "Loaded $loaded curated translation memory entries.")
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Curated TM asset unavailable: ${e.message}")
                }
                val userCount = repo.loadUserEntries()
                Log.i(TAG, "Loaded $userCount teacher/user translation memory entries.")
                repository = repo
                isMemoryLoaded = true
            }
            if (engine == null) {
                val nt = neuralTranslator!!
                engine = OfflineTranslationEngine(
                    memoryRepository = repository,
                    hindiPhrases = nt.hindiPhrases,
                    santaliPhrases = nt.santaliPhrases,
                    hindiToSantaliLexicon = nt.hindiToSantaliLexicon,
                    santaliToHindiLexicon = nt.santaliToHindiLexicon,
                    ambiguousReverseSenses = nt.ambiguousReverseSenses,
                    neuralTranslator = { text, isHiToSat ->
                        nt.translateNeuralOnly(text, isHiToSat)
                    }
                )
            }
        }
    }

    fun getMemoryRepository(): TranslationMemoryRepository? = synchronized(lock) { repository }

    fun isNeuralNmtModelInstalled(): Boolean = synchronized(lock) {
        neuralTranslator?.isNeuralModelInstalled() == true
    }

    /**
     * Must be called after any teacher edit, approval, rejection, deletion, or CSV import
     * so cached results immediately reflect updated translation memory.
     */
    fun notifyMemoryChanged() {
        synchronized(lock) {
            translationCache.clear()
        }
    }

    /**
     * Performs transparent, provenance-aware offline translation.
     */
    fun translateRich(request: TranslationRequest): TranslationResult {
        val normInput = TextNormalizer.normalize(request.text)
        if (normInput.isEmpty()) {
            return TranslationResult(
                originalText = request.text,
                normalizedInput = "",
                translatedText = "",
                sourceLanguage = request.sourceLanguage,
                targetLanguage = request.targetLanguage,
                provenance = TranslationProvenance.NONE,
                confidence = TranslationConfidence.UNSUPPORTED,
                isTeacherValidated = false,
                needsReview = false,
                isSupported = false,
                errorMessage = "Please enter text to translate."
            )
        }

        val cacheKey = "${request.sourceLanguage.code}->${request.targetLanguage.code}:$normInput"
        synchronized(lock) {
            translationCache[cacheKey]?.let { cached ->
                cacheHits++
                return cached
            }
        }

        val activeEngine = synchronized(lock) { engine }
        if (activeEngine == null) {
            return TranslationResult(
                originalText = request.text,
                normalizedInput = normInput,
                translatedText = "",
                sourceLanguage = request.sourceLanguage,
                targetLanguage = request.targetLanguage,
                provenance = TranslationProvenance.NONE,
                confidence = TranslationConfidence.UNSUPPORTED,
                isTeacherValidated = false,
                needsReview = true,
                isSupported = false,
                errorMessage = "Translation engine is not initialized."
            )
        }

        cacheMisses++
        val result = activeEngine.translate(request)
        synchronized(lock) {
            translationCache[cacheKey] = result
        }
        return result
    }

    /**
     * Backward-compatible translation returning target text, or "" when unsupported.
     * Callers that need provenance, unsupported terms, or review flags should use [translateRich].
     */
    fun translate(input: String, isHindiToSantali: Boolean): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return ""
        val request = TranslationRequest(
            text = trimmed,
            sourceLanguage = if (isHindiToSantali) Language.HINDI else Language.SANTALI,
            targetLanguage = if (isHindiToSantali) Language.SANTALI else Language.HINDI
        )
        val result = translateRich(request)
        return if (result.isSupported) result.translatedText else ""
    }

    /**
     * Converts Ol Chiki text into an approximate Devanagari phonetic reading hint
     * for Hindi-literate teachers. This is NOT verified linguistic transliteration
     * or Santali speech synthesis.
     */
    fun olChikiToSpeechPhonetics(olChikiText: String): String {
        val trimmed = olChikiText.trim()
        if (trimmed.isEmpty()) return ""

        synchronized(lock) {
            phoneticsCache[trimmed]?.let { return it }
        }

        val result = neuralTranslator?.olChikiToSpeechPhonetics(trimmed) ?: trimmed

        synchronized(lock) {
            phoneticsCache[trimmed] = result
        }
        return result
    }

    fun clearCache() {
        synchronized(lock) {
            translationCache.clear()
            phoneticsCache.clear()
            cacheHits = 0L
            cacheMisses = 0L
        }
    }

    fun release() {
        synchronized(lock) {
            neuralTranslator?.release()
        }
    }
}
