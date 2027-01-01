package org.tribetalk.core.translation

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CsvTranslationMemoryRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun newRepo(userFile: File = File(tempFolder.root, "teacher_memory.csv")): CsvTranslationMemoryRepository =
        CsvTranslationMemoryRepository(userFile)

    @Test
    fun loadsActualBundledCuratedCsvWithHonestStatuses() {
        val candidates = listOf(
            File("src/main/assets/translation_memory/curated_hi_sat.csv"),
            File("app/src/main/assets/translation_memory/curated_hi_sat.csv")
        )
        val csvFile = candidates.firstOrNull { it.exists() }
        assertNotNull("Expected bundled curated_hi_sat.csv asset to exist", csvFile)

        val repo = newRepo()
        val loaded = csvFile!!.inputStream().use { repo.loadCuratedFromStream(it) }
        assertTrue("Expected > 500 curated + corpus rows, got $loaded", loaded > 500)

        val counts = repo.counts()
        assertEquals(loaded, counts.total)
        // Crucial truthfulness invariant: bundled asset must NOT falsely claim teacher approval.
        assertEquals(0, counts.teacherApproved)
        assertTrue(counts.curated > 0)
        assertTrue(counts.needsReview > 0)
        assertTrue(counts.communityCorpus > 0)
        assertTrue(counts.hindiToSantali > counts.santaliToHindi)
    }

    @Test
    fun teacherAddApproveOverrideAndRestartPersistence() {
        val storeFile = File(tempFolder.root, "tm_persist.csv")
        val curatedCsv = """
            id,source_text,target_text,source_lang,target_lang,category,validation_status,provenance,source_id,license,notes
            C1,किताब निकालो,ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ,hi,sat,CLASSROOM_INSTRUCTIONS,CURATED,CURATED_PHRASE,src1,APACHE-2.0,baseline
        """.trimIndent()

        val repo1 = newRepo(storeFile)
        assertEquals(1, repo1.loadCuratedFromStream(curatedCsv.byteInputStream(Charsets.UTF_8)))

        // Add new custom teacher entry
        val addRes = repo1.addOrUpdateEntry(
            sourceText = "सब लोग शांत रहें",
            targetText = "ᱡᱚᱛᱚ ᱦᱚᱲ ᱛᱷᱤᱨ ᱛᱟᱦᱮᱸᱱ ᱯᱮ",
            sourceLanguage = Language.HINDI,
            targetLanguage = Language.SANTALI,
            category = EducationalCategory.CLASSROOM_INSTRUCTIONS,
            status = ValidationStatus.TEACHER_APPROVED,
            notes = "Verified in session test"
        )
        assertTrue(addRes.isSuccess)

        // Override curated phrase with teacher-approved edit
        val overrideRes = repo1.approveEntry("C1", correctedTargetText = "ᱯᱩᱛᱷᱤ ᱚᱰᱚᱠ ᱯᱮ", notes = "Plural classroom form")
        assertTrue(overrideRes.isSuccess)

        // Simulate app restart with a fresh repository instance reading the same file
        val repo2 = newRepo(storeFile)
        repo2.loadCuratedFromStream(curatedCsv.byteInputStream(Charsets.UTF_8))
        repo2.loadUserEntries()

        val approvedCustom = repo2.findApprovedExact("सब लोग शांत रहें।", Language.HINDI, Language.SANTALI)
        assertNotNull(approvedCustom)
        assertEquals("ᱡᱚᱛᱚ ᱦᱚᱲ ᱛᱷᱤᱨ ᱛᱟᱦᱮᱸᱱ ᱯᱮ", approvedCustom!!.targetText)

        val approvedOverride = repo2.findApprovedExact("किताब निकालो", Language.HINDI, Language.SANTALI)
        assertNotNull(approvedOverride)
        assertEquals("ᱯᱩᱛᱷᱤ ᱚᱰᱚᱠ ᱯᱮ", approvedOverride!!.targetText)
    }

    @Test
    fun rejectsBlankApprovalAndUnsupportedLanguages() {
        val repo = newRepo()
        val blankTarget = repo.addOrUpdateEntry(
            sourceText = "नमस्ते",
            targetText = "   ",
            sourceLanguage = Language.HINDI,
            targetLanguage = Language.SANTALI,
            status = ValidationStatus.TEACHER_APPROVED
        )
        assertTrue(blankTarget.isFailure)

        val blankSource = repo.addOrUpdateEntry(
            sourceText = " ",
            targetText = "ᱡᱚᱦᱟᱨ",
            sourceLanguage = Language.HINDI,
            targetLanguage = Language.SANTALI,
            status = ValidationStatus.TEACHER_APPROVED
        )
        assertTrue(blankSource.isFailure)

        val unsupportedLang = repo.addOrUpdateEntry(
            sourceText = "नमस्ते",
            targetText = "Johar",
            sourceLanguage = Language.HINDI,
            targetLanguage = Language.HO,
            status = ValidationStatus.PENDING_REVIEW
        )
        assertTrue(unsupportedLang.isFailure)
    }

    @Test
    fun rejectExcludesEntryFromLookupAndDeleteRemovesUserEntryOnly() {
        val curatedCsv = """
            id,source_text,target_text,source_lang,target_lang,category,validation_status,provenance,source_id,license,notes
            C1,नमस्ते,ᱡᱚᱦᱟᱨ,hi,sat,GREETINGS,CURATED,CURATED_PHRASE,s1,APACHE-2.0,
        """.trimIndent()
        val repo = newRepo()
        repo.loadCuratedFromStream(curatedCsv.byteInputStream(Charsets.UTF_8))

        // Curated entry cannot be deleted directly
        assertFalse(repo.deleteUserEntry("C1"))

        // Rejecting hides it from lookup
        assertTrue(repo.rejectEntry("C1", "Incorrect form").isSuccess)
        assertNull(repo.findCuratedExact("नमस्ते", Language.HINDI, Language.SANTALI))
        assertNull(repo.findApprovedExact("नमस्ते", Language.HINDI, Language.SANTALI))
        assertEquals(1, repo.counts().rejected)

        // Custom user entry can be deleted
        val created = repo.addOrUpdateEntry(
            "परीक्षा", "ᱵᱤᱰᱟᱹᱣ", Language.HINDI, Language.SANTALI,
            EducationalCategory.CLASSROOM_ACTIVITIES, ValidationStatus.PENDING_REVIEW
        ).getOrThrow()
        assertTrue(repo.deleteUserEntry(created.id))
        assertTrue(repo.search("परीक्षा").isEmpty())
    }

    @Test
    fun importExportRoundTripAndMalformedValidation() {
        val repo = newRepo()
        repo.addOrUpdateEntry(
            "अच्छा, बैठ जाओ", "ᱵᱮᱥ, ᱫᱩᱲᱩᱵ ᱯᱮ",
            Language.HINDI, Language.SANTALI,
            EducationalCategory.CLASSROOM_INSTRUCTIONS, ValidationStatus.TEACHER_APPROVED
        )
        val exported = repo.exportToCsv()
        assertTrue(exported.contains("\"अच्छा, बैठ जाओ\""))

        // Import into clean repo as pending review
        val repo2 = newRepo(File(tempFolder.root, "repo2.csv"))
        val report = repo2.importFromCsv(exported, importAsPendingReview = true)
        assertEquals(1, report.imported)
        assertEquals(0, report.malformedRows)
        assertEquals(0, repo2.counts().teacherApproved)
        assertEquals(1, repo2.counts().pendingReview)

        // Re-importing same CSV skips duplicate
        val dupReport = repo2.importFromCsv(exported, importAsPendingReview = true)
        assertEquals(0, dupReport.imported)
        assertEquals(1, dupReport.skippedDuplicates)

        // Malformed / missing header rejected cleanly
        val badHeader = repo2.importFromCsv("foo,bar\n1,2\n")
        assertNotNull(badHeader.errorMessage)
        assertEquals(0, badHeader.imported)

        // Row-level validation: blank, unsupported language, malformed column count, suspicious hyphen
        val mixedCsv = """
            source_text,target_text,source_lang,target_lang
            ,,,
            नमस्ते,test,hi,hoc
            only_one_column
            चलो पढ़ें,ᱫᱮᱞᱟ ᱵᱚᱱ ᱯᱟᱲᱦᱟᱣ-ᱟ,hi,sat
        """.trimIndent()
        val mixedReport = repo2.importFromCsv(mixedCsv, importAsPendingReview = true)
        assertEquals(1, mixedReport.imported)
        assertEquals(1, mixedReport.blankRows)
        assertEquals(1, mixedReport.invalidLanguageRows)
        assertEquals(1, mixedReport.malformedRows)
        // Suspicious ASCII hyphen automatically enters NEEDS_REVIEW
        assertEquals(1, repo2.counts().needsReview)
    }

    @Test
    fun searchFiltersByQueryCategoryStatusAndDirection() {
        val curatedCsv = """
            id,source_text,target_text,source_lang,target_lang,category,validation_status,provenance,source_id,license,notes
            C1,नमस्ते,ᱡᱚᱦᱟᱨ,hi,sat,GREETINGS,CURATED,CURATED_PHRASE,s1,APACHE-2.0,
            C2,ᱡᱚᱦᱟᱨ,नमस्ते,sat,hi,GREETINGS,CURATED,CURATED_PHRASE,s2,APACHE-2.0,
            C3,कितने सेब हैं?,ᱛᱤᱱᱟᱹᱜ ᱥᱮᱣ ᱢᱮᱱᱟᱜ-ᱟ?,hi,sat,NUMBERS_COUNTING,NEEDS_REVIEW,CURATED_SEED,s3,APACHE-2.0,hyphen
        """.trimIndent()
        val repo = newRepo()
        repo.loadCuratedFromStream(curatedCsv.byteInputStream(Charsets.UTF_8))

        assertEquals(1, repo.search(category = EducationalCategory.NUMBERS_COUNTING).size)
        assertEquals(1, repo.search(status = ValidationStatus.NEEDS_REVIEW).size)
        assertEquals(1, repo.search(sourceLanguage = Language.SANTALI, targetLanguage = Language.HINDI).size)
        assertEquals(2, repo.search(query = "ᱡᱚᱦᱟᱨ").size)
    }
}
