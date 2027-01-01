package org.tribetalk.core.translation

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class OfflineTranslationEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun buildEngine(
        repo: TranslationMemoryRepository? = null,
        neuralStub: ((String, Boolean) -> String?)? = null
    ): OfflineTranslationEngine = OfflineTranslationEngine(
        memoryRepository = repo,
        hindiPhrases = mapOf(
            "किताब निकालो" to "ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ",
            "बैठ जाओ" to "ᱫᱩᱲᱩᱵ ᱯᱮ"
        ),
        santaliPhrases = mapOf(
            "ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ" to "किताब निकालो",
            "ᱡᱚᱦᱟᱨ" to "नमस्ते"
        ),
        hindiToSantaliLexicon = mapOf(
            "पानी" to "ᱫᱟᱜ",
            "बारिश" to "ᱫᱟᱜ",
            "घर" to "ᱚᱲᱟᱜ",
            "मेरा" to "ᱤᱧᱟᱜ",
            "अच्छा" to "ᱵᱮᱥ"
        ),
        santaliToHindiLexicon = mapOf(
            "ᱫᱟᱜ" to "पानी",
            "ᱚᱲᱟᱜ" to "घर"
        ),
        ambiguousReverseSenses = mapOf(
            "ᱫᱟᱜ" to listOf("पानी", "बारिश")
        ),
        neuralTranslator = neuralStub
    )

    @Test
    fun precedencePrefersTeacherApprovedOverCuratedAndCommunity() {
        val repo = CsvTranslationMemoryRepository(File(tempFolder.root, "tm.csv"))
        val csv = """
            id,source_text,target_text,source_lang,target_lang,category,validation_status,provenance,source_id,license,notes
            C1,किताब निकालो,ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ,hi,sat,CLASSROOM_INSTRUCTIONS,CURATED,CURATED_PHRASE,s1,APACHE-2.0,
            T1,यह नया वाक्य है,ᱱᱚᱣᱟ ᱱᱟᱣᱟ ᱠᱟᱛᱷᱟ,hi,sat,GENERAL,PENDING_REVIEW,COMMUNITY_CORPUS,hin:1|sat:2,CC-BY-2.0-FR,
        """.trimIndent()
        repo.loadCuratedFromStream(csv.byteInputStream(Charsets.UTF_8))

        val engine = buildEngine(repo)

        val curatedRes = engine.translate(TranslationRequest("किताब निकालो।", Language.HINDI, Language.SANTALI))
        assertTrue(curatedRes.isSupported)
        assertEquals(TranslationProvenance.CURATED_PHRASE, curatedRes.provenance)
        assertFalse(curatedRes.isTeacherValidated)

        val commRes = engine.translate(TranslationRequest("यह नया वाक्य है", Language.HINDI, Language.SANTALI))
        assertTrue(commRes.isSupported)
        assertEquals(TranslationProvenance.COMMUNITY_CORPUS, commRes.provenance)
        assertTrue(commRes.needsReview)
        assertTrue(commRes.sourceAttribution!!.contains("CC-BY-2.0-FR"))

        // Teacher override takes top precedence
        repo.approveEntry("C1", correctedTargetText = "ᱯᱩᱛᱷᱤ ᱚᱰᱚᱠ ᱯᱮ")
        val approvedRes = engine.translate(TranslationRequest("किताब निकालो", Language.HINDI, Language.SANTALI))
        assertEquals(TranslationProvenance.TEACHER_APPROVED, approvedRes.provenance)
        assertEquals(TranslationConfidence.HIGH_TEACHER_VALIDATED, approvedRes.confidence)
        assertTrue(approvedRes.isTeacherValidated)
        assertFalse(approvedRes.needsReview)
        assertEquals("ᱯᱩᱛᱷᱤ ᱚᱰᱚᱠ ᱯᱮ", approvedRes.translatedText)
    }

    @Test
    fun unknownPhraseReturnsUnsupportedWithoutFabricatedTransliteration() {
        val engine = buildEngine()
        val res = engine.translate(TranslationRequest("क्वांटम यांत्रिकी", Language.HINDI, Language.SANTALI))
        assertFalse(res.isSupported)
        assertEquals("", res.translatedText)
        assertEquals(TranslationProvenance.NONE, res.provenance)
        assertEquals(TranslationConfidence.UNSUPPORTED, res.confidence)
        assertTrue(res.needsReview)
        assertTrue(res.unsupportedTerms.contains("क्वांटम"))
        assertTrue(res.unsupportedTerms.contains("यांत्रिकी"))
    }

    @Test
    fun partialMatchPreservesUnknownTokensAndReportsUnsupportedTerms() {
        val engine = buildEngine()
        val res = engine.translate(TranslationRequest("मेरा घर क्वांटम", Language.HINDI, Language.SANTALI))
        assertTrue(res.isSupported)
        assertEquals(TranslationProvenance.DICTIONARY_FALLBACK, res.provenance)
        assertEquals(TranslationConfidence.LOW_HEURISTIC_PARTIAL, res.confidence)
        assertTrue(res.needsReview)
        assertTrue(res.translatedText.contains("ᱤᱧᱟᱜ"))
        assertTrue(res.translatedText.contains("ᱚᱲᱟᱜ"))
        assertTrue(res.translatedText.contains("क्वांटम"))
        assertEquals(listOf("क्वांटम"), res.unsupportedTerms)
    }

    @Test
    fun reverseTranslationDisclosesAmbiguousSenses() {
        val engine = buildEngine()
        val res = engine.translate(TranslationRequest("ᱫᱟᱜ", Language.SANTALI, Language.HINDI))
        assertTrue(res.isSupported)
        assertEquals("पानी", res.translatedText)
        assertTrue(res.needsReview)
        assertNotNull(res.ambiguityNote)
        assertTrue(res.ambiguityNote!!.contains("बारिश"))
    }

    @Test
    fun handlesEmptyWhitespaceOverlongAndUnsupportedDirections() {
        val engine = buildEngine()

        val empty = engine.translate(TranslationRequest("   ", Language.HINDI, Language.SANTALI))
        assertFalse(empty.isSupported)
        assertNotNull(empty.errorMessage)

        val tooLong = engine.translate(
            TranslationRequest("नमस्ते ".repeat(100), Language.HINDI, Language.SANTALI, maxLength = 200)
        )
        assertFalse(tooLong.isSupported)
        assertTrue(tooLong.errorMessage!!.contains("200"))

        val planned = engine.translate(TranslationRequest("नमस्ते", Language.HINDI, Language.HO))
        assertFalse(planned.isSupported)
        assertEquals(TranslationProvenance.NONE, planned.provenance)

        val sameLang = engine.translate(TranslationRequest("नमस्ते", Language.HINDI, Language.HINDI))
        assertFalse(sameLang.isSupported)
    }

    @Test
    fun handlesNumeralsAndPreservesPunctuation() {
        val engine = buildEngine()
        val numOnly = engine.translate(TranslationRequest("123", Language.HINDI, Language.SANTALI))
        assertTrue(numOnly.isSupported)
        assertEquals("123", numOnly.translatedText)

        val phraseQ = engine.translate(TranslationRequest("मेरा 2 घर?", Language.HINDI, Language.SANTALI))
        assertTrue(phraseQ.isSupported)
        assertTrue(phraseQ.translatedText.contains("2"))
        assertTrue(phraseQ.translatedText.endsWith("?"))
    }

    @Test
    fun measuresJvmLookupLatencyOnBundledDataset() {
        val csvFile = listOf(
            File("src/main/assets/translation_memory/curated_hi_sat.csv"),
            File("app/src/main/assets/translation_memory/curated_hi_sat.csv")
        ).first { it.exists() }
        val repo = CsvTranslationMemoryRepository(File(tempFolder.root, "bench.csv"))
        csvFile.inputStream().use { repo.loadCuratedFromStream(it) }
        val engine = buildEngine(repo)

        val queries = listOf(
            "किताब निकालो",
            "ध्यान से सुनो",
            "मेरे पास आज समय नहीं है और हम घर जाना चाहते हैं",
            "मेरा घर अच्छा",
            "क्वांटम यांत्रिकी"
        )
        val coldMs = queries.map { q ->
            engine.translate(TranslationRequest(q, Language.HINDI, Language.SANTALI)).latencyMs
        }
        val warmMs = (1..40).flatMap {
            queries.map { q ->
                engine.translate(TranslationRequest(q, Language.HINDI, Language.SANTALI)).latencyMs
            }
        }.sorted()
        val warmMedian = warmMs[warmMs.size / 2]
        val warmP95 = warmMs[((warmMs.size - 1) * 0.95).toInt()]
        val warmMax = warmMs.last()
        println("JVM_BENCH cold_max_ms=${"%.3f".format(coldMs.maxOrNull() ?: 0f)} cold_ms=${coldMs.map { "%.3f".format(it) }} warm_n=${warmMs.size} warm_median_ms=${"%.3f".format(warmMedian)} warm_p95_ms=${"%.3f".format(warmP95)} warm_max_ms=${"%.3f".format(warmMax)}")
        // Assert deterministic fast execution on desktop JVM (not a claim for 2 GB Android tablets).
        assertTrue("Expected cold JVM lookup < 500 ms, got max=${coldMs.maxOrNull()}", (coldMs.maxOrNull() ?: 0f) < 500f)
        assertTrue("Expected warm JVM lookup < 100 ms, got max=$warmMax", warmMax < 100f)
    }
}
