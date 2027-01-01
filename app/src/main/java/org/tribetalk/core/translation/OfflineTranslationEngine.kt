package org.tribetalk.core.translation

/**
 * Deterministic, transparent offline Hindi <-> Santali translation engine.
 *
 * Precedence policy:
 *  1. Input validation (empty, over-length, unsupported language pair).
 *  2. Teacher-approved exact match from [TranslationMemoryRepository].
 *  3. Curated exact phrase from [TranslationMemoryRepository] or built-in curated phrase table.
 *  4. Optional on-device neural NMT provider (ONLY when weights are genuinely present on device).
 *  5. Community corpus exact match (e.g. Tatoeba CC-BY-2.0-FR, always flagged for review).
 *  6. Curated phrase / lexicon word-by-word fallback (preserves unknown tokens verbatim in
 *     `unsupportedTerms`; NEVER fabricates silent character-by-character transliterations).
 *  7. Explicit unsupported result when no verified match exists.
 */
class OfflineTranslationEngine(
    private val memoryRepository: TranslationMemoryRepository?,
    private val hindiPhrases: Map<String, String>,
    private val santaliPhrases: Map<String, String>,
    private val hindiToSantaliLexicon: Map<String, String>,
    private val santaliToHindiLexicon: Map<String, String>,
    private val ambiguousReverseSenses: Map<String, List<String>> = emptyMap(),
    private val neuralTranslator: ((text: String, isHindiToSantali: Boolean) -> String?)? = null
) : TranslationEngine {

    override val engineName: String = "TribeTalk Offline Rule & Memory Engine"

    override fun supportedDirections(): List<Pair<Language, Language>> =
        Language.supportedDirections()

    override fun translate(request: TranslationRequest): TranslationResult {
        val t0 = System.nanoTime()
        val normalized = TextNormalizer.normalize(request.text)

        fun elapsedMs(): Float = ((System.nanoTime() - t0) / 1_000_000.0).toFloat()

        if (!Language.isPairSupported(request.sourceLanguage, request.targetLanguage)) {
            return TranslationResult(
                originalText = request.text,
                normalizedInput = normalized,
                translatedText = "",
                sourceLanguage = request.sourceLanguage,
                targetLanguage = request.targetLanguage,
                provenance = TranslationProvenance.NONE,
                confidence = TranslationConfidence.UNSUPPORTED,
                isTeacherValidated = false,
                needsReview = true,
                isSupported = false,
                errorMessage = "Translation direction ${request.sourceLanguage.englishName} to ${request.targetLanguage.englishName} is not yet supported.",
                latencyMs = elapsedMs()
            )
        }

        if (normalized.isEmpty()) {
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
                errorMessage = "Please enter text to translate.",
                latencyMs = elapsedMs()
            )
        }

        if (normalized.length > request.maxLength) {
            return TranslationResult(
                originalText = request.text,
                normalizedInput = normalized.take(request.maxLength),
                translatedText = "",
                sourceLanguage = request.sourceLanguage,
                targetLanguage = request.targetLanguage,
                provenance = TranslationProvenance.NONE,
                confidence = TranslationConfidence.UNSUPPORTED,
                isTeacherValidated = false,
                needsReview = true,
                isSupported = false,
                errorMessage = "Input exceeds the ${request.maxLength}-character classroom limit. Please split into shorter sentences.",
                latencyMs = elapsedMs()
            )
        }

        val isHiToSat = request.sourceLanguage == Language.HINDI && request.targetLanguage == Language.SANTALI
        val key = TextNormalizer.normalizeKey(normalized)

        // 1. Teacher-approved exact match
        memoryRepository?.findApprovedExact(normalized, request.sourceLanguage, request.targetLanguage)?.let { entry ->
            return TranslationResult(
                originalText = request.text,
                normalizedInput = normalized,
                translatedText = entry.targetText,
                sourceLanguage = request.sourceLanguage,
                targetLanguage = request.targetLanguage,
                provenance = TranslationProvenance.TEACHER_APPROVED,
                confidence = TranslationConfidence.HIGH_TEACHER_VALIDATED,
                isTeacherValidated = true,
                needsReview = false,
                isSupported = true,
                sourceAttribution = entry.license.ifBlank { "Local teacher entry" },
                latencyMs = elapsedMs(),
                matchedEntryId = entry.id
            )
        }

        // 2. Curated exact match from repository CSV
        memoryRepository?.findCuratedExact(normalized, request.sourceLanguage, request.targetLanguage)?.let { entry ->
            val flagged = entry.validationStatus == ValidationStatus.NEEDS_REVIEW ||
                TextNormalizer.hasSuspiciousAsciiHyphenInSantali(entry.targetText)
            return TranslationResult(
                originalText = request.text,
                normalizedInput = normalized,
                translatedText = entry.targetText,
                sourceLanguage = request.sourceLanguage,
                targetLanguage = request.targetLanguage,
                provenance = entry.provenance,
                confidence = if (flagged) TranslationConfidence.NEEDS_REVIEW else TranslationConfidence.MEDIUM_CURATED,
                isTeacherValidated = false,
                needsReview = flagged,
                isSupported = true,
                sourceAttribution = buildAttribution(entry),
                latencyMs = elapsedMs(),
                matchedEntryId = entry.id
            )
        }

        // 3. Built-in curated phrase table exact match (handles cases without loaded CSV)
        val builtInPhrases = if (isHiToSat) hindiPhrases else santaliPhrases
        val exactBuiltIn = builtInPhrases.entries.firstOrNull { (k, _) ->
            TextNormalizer.normalizeKey(k) == key
        }?.value
        if (exactBuiltIn != null) {
            val flagged = TextNormalizer.hasSuspiciousAsciiHyphenInSantali(exactBuiltIn)
            return TranslationResult(
                originalText = request.text,
                normalizedInput = normalized,
                translatedText = exactBuiltIn,
                sourceLanguage = request.sourceLanguage,
                targetLanguage = request.targetLanguage,
                provenance = TranslationProvenance.CURATED_PHRASE,
                confidence = if (flagged) TranslationConfidence.NEEDS_REVIEW else TranslationConfidence.MEDIUM_CURATED,
                isTeacherValidated = false,
                needsReview = flagged,
                isSupported = true,
                sourceAttribution = "Built-in repository phrase (APACHE-2.0)",
                latencyMs = elapsedMs()
            )
        }

        // 4. Single-word exact curated lexicon match (with explicit reverse-ambiguity disclosure)
        val lexicon = if (isHiToSat) hindiToSantaliLexicon else santaliToHindiLexicon
        val exactLex = lexicon[key] ?: lexicon[normalized]
        if (exactLex != null && !key.contains(' ')) {
            val ambiguity = if (!isHiToSat) {
                val senses = ambiguousReverseSenses[key]
                if (senses != null && senses.size > 1) {
                    "Multiple Hindi meanings exist for '$key': ${senses.joinToString(", ")}. Please review context."
                } else null
            } else null
            return TranslationResult(
                originalText = request.text,
                normalizedInput = normalized,
                translatedText = exactLex,
                sourceLanguage = request.sourceLanguage,
                targetLanguage = request.targetLanguage,
                provenance = TranslationProvenance.CURATED_LEXICON,
                confidence = if (ambiguity != null) TranslationConfidence.NEEDS_REVIEW else TranslationConfidence.MEDIUM_CURATED,
                isTeacherValidated = false,
                needsReview = ambiguity != null,
                isSupported = true,
                ambiguityNote = ambiguity,
                sourceAttribution = "Built-in repository lexicon (APACHE-2.0)",
                latencyMs = elapsedMs()
            )
        }

        // 5. Optional on-device neural NMT (only invoked when real ONNX weights exist on device)
        val neuralOut = try {
            neuralTranslator?.invoke(normalized, isHiToSat)?.trim()
        } catch (_: Throwable) {
            null
        }
        if (!neuralOut.isNullOrBlank()) {
            return TranslationResult(
                originalText = request.text,
                normalizedInput = normalized,
                translatedText = neuralOut,
                sourceLanguage = request.sourceLanguage,
                targetLanguage = request.targetLanguage,
                provenance = TranslationProvenance.ON_DEVICE_NMT,
                confidence = TranslationConfidence.NEEDS_REVIEW,
                isTeacherValidated = false,
                needsReview = true,
                isSupported = true,
                sourceAttribution = "On-device IndicTrans2 ONNX (unverified output — teacher review recommended)",
                latencyMs = elapsedMs()
            )
        }

        // 6. Community corpus exact match (e.g. Tatoeba CC-BY-2.0-FR, always marked needsReview)
        memoryRepository?.findCommunityExact(normalized, request.sourceLanguage, request.targetLanguage)?.let { entry ->
            return TranslationResult(
                originalText = request.text,
                normalizedInput = normalized,
                translatedText = entry.targetText,
                sourceLanguage = request.sourceLanguage,
                targetLanguage = request.targetLanguage,
                provenance = entry.provenance,
                confidence = TranslationConfidence.NEEDS_REVIEW,
                isTeacherValidated = false,
                needsReview = true,
                isSupported = true,
                sourceAttribution = buildAttribution(entry),
                latencyMs = elapsedMs(),
                matchedEntryId = entry.id
            )
        }

        // 7. Pure numeral passthrough (e.g., "42" or "१२")
        if (TextNormalizer.isPureNumeral(normalized)) {
            return TranslationResult(
                originalText = request.text,
                normalizedInput = normalized,
                translatedText = normalized,
                sourceLanguage = request.sourceLanguage,
                targetLanguage = request.targetLanguage,
                provenance = TranslationProvenance.CURATED_LEXICON,
                confidence = TranslationConfidence.MEDIUM_CURATED,
                isTeacherValidated = false,
                needsReview = false,
                isSupported = true,
                latencyMs = elapsedMs()
            )
        }

        // 8. Deterministic phrase + word-by-word curated fallback (NO silent fake transliteration!)
        val tokens = normalized.split(" ").filter { it.isNotBlank() }
        val outputParts = mutableListOf<String>()
        val unsupported = mutableListOf<String>()
        val ambiguityNotes = mutableListOf<String>()
        var matchedWordCount = 0
        var totalContentWords = 0

        var i = 0
        while (i < tokens.size) {
            // Try longest curated phrase (3 words down to 2 words)
            var matchedPhrase = false
            for (len in minOf(3, tokens.size - i) downTo 2) {
                val slice = tokens.subList(i, i + len)
                val cleanSlice = slice.map { TextNormalizer.stripEdgePunctuation(it) }
                if (cleanSlice.any { it.isEmpty() }) continue
                val phraseKey = TextNormalizer.normalizeKey(cleanSlice.joinToString(" "))
                val phraseMatch = builtInPhrases.entries.firstOrNull { (k, _) ->
                    TextNormalizer.normalizeKey(k) == phraseKey
                }?.value
                if (phraseMatch != null) {
                    val punct = TextNormalizer.mapPunctuation(
                        TextNormalizer.extractTrailingPunctuation(slice.last()),
                        request.targetLanguage
                    )
                    outputParts.add(if (punct.isNotEmpty()) "$phraseMatch$punct" else phraseMatch)
                    matchedWordCount += len
                    totalContentWords += len
                    i += len
                    matchedPhrase = true
                    break
                }
            }
            if (matchedPhrase) continue

            val rawToken = tokens[i]
            val cleanWord = TextNormalizer.stripEdgePunctuation(rawToken)
            val punct = TextNormalizer.mapPunctuation(
                TextNormalizer.extractTrailingPunctuation(rawToken),
                request.targetLanguage
            )

            if (cleanWord.isEmpty()) {
                if (punct.isNotEmpty()) outputParts.add(punct)
                i++
                continue
            }

            if (TextNormalizer.isPureNumeral(cleanWord)) {
                outputParts.add(if (punct.isNotEmpty()) "$cleanWord$punct" else cleanWord)
                i++
                continue
            }

            totalContentWords++
            val lookupWord = lexicon[cleanWord] ?: lexicon[cleanWord.lowercase()]
            if (lookupWord != null) {
                matchedWordCount++
                if (!isHiToSat) {
                    val senses = ambiguousReverseSenses[cleanWord]
                    if (senses != null && senses.size > 1) {
                        ambiguityNotes.add("'$cleanWord' (${senses.joinToString("/")})")
                    }
                }
                outputParts.add(if (punct.isNotEmpty()) "$lookupWord$punct" else lookupWord)
            } else {
                unsupported.add(cleanWord)
                outputParts.add(if (punct.isNotEmpty()) "$cleanWord$punct" else cleanWord)
            }
            i++
        }

        // If ZERO content words were matched in our curated vocabulary, return explicit UNSUPPORTED.
        if (matchedWordCount == 0) {
            return TranslationResult(
                originalText = request.text,
                normalizedInput = normalized,
                translatedText = "",
                sourceLanguage = request.sourceLanguage,
                targetLanguage = request.targetLanguage,
                provenance = TranslationProvenance.NONE,
                confidence = TranslationConfidence.UNSUPPORTED,
                isTeacherValidated = false,
                needsReview = true,
                isSupported = false,
                unsupportedTerms = unsupported.distinct(),
                errorMessage = "No verified offline translation found for this input. You can add a teacher-validated translation below.",
                latencyMs = elapsedMs()
            )
        }

        val combined = outputParts.joinToString(" ").trim()
        val ambiguitySummary = if (ambiguityNotes.isNotEmpty()) {
            "Ambiguous Santali term(s): ${ambiguityNotes.distinct().joinToString(", ")}. Please verify Hindi meaning."
        } else null

        val errMsg = if (unsupported.isNotEmpty()) {
            "Partial word-by-word match: untranslated term(s) kept as written for accuracy."
        } else {
            "Word-by-word heuristic match — grammar/word order may need teacher review."
        }

        return TranslationResult(
            originalText = request.text,
            normalizedInput = normalized,
            translatedText = combined,
            sourceLanguage = request.sourceLanguage,
            targetLanguage = request.targetLanguage,
            provenance = TranslationProvenance.DICTIONARY_FALLBACK,
            confidence = TranslationConfidence.LOW_HEURISTIC_PARTIAL,
            isTeacherValidated = false,
            needsReview = true,
            isSupported = true,
            unsupportedTerms = unsupported.distinct(),
            ambiguityNote = ambiguitySummary,
            sourceAttribution = "Curated lexicon word-by-word fallback (APACHE-2.0)",
            errorMessage = errMsg,
            latencyMs = elapsedMs()
        )
    }

    private fun buildAttribution(entry: TranslationEntry): String {
        val parts = mutableListOf<String>()
        if (entry.license.isNotBlank()) parts.add(entry.license)
        if (entry.sourceId.isNotBlank()) parts.add(entry.sourceId)
        return parts.joinToString(" • ").ifBlank { entry.provenance.displayLabel }
    }
}
