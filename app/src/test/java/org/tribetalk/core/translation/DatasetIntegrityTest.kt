package org.tribetalk.core.translation

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.text.Normalizer

/**
 * Verifies integrity invariants of bundled CSV and SVG assets in the repository.
 */
class DatasetIntegrityTest {

    private fun resolveAsset(relPath: String): File {
        val candidates = listOf(
            File("src/main/assets/$relPath"),
            File("app/src/main/assets/$relPath")
        )
        return candidates.firstOrNull { it.exists() }
            ?: throw AssertionError("Asset not found: $relPath")
    }

    @Test
    fun curatedCsvHasValidNfcScriptLicensesAndZeroFakeApprovals() {
        val file = resolveAsset("translation_memory/curated_hi_sat.csv")
        val repo = CsvTranslationMemoryRepository(File.createTempFile("int_check", ".csv").also { it.deleteOnExit() })
        val raw = file.readText(Charsets.UTF_8)
        val rows = repo.parseCsvRecords(raw)
        assertTrue("Expected header + data rows", rows.size > 500)

        val headers = rows.first().withIndex().associate { (i, h) -> h.trim().lowercase() to i }
        val required = listOf(
            "id", "source_text", "target_text", "source_lang", "target_lang",
            "category", "validation_status", "provenance", "source_id", "license"
        )
        for (col in required) {
            assertTrue("Missing column $col", headers.containsKey(col))
        }

        val seenKeys = mutableSetOf<Triple<String, String, String>>()
        for (row in rows.drop(1)) {
            val src = row[headers["source_text"]!!]
            val tgt = row[headers["target_text"]!!]
            val sl = row[headers["source_lang"]!!]
            val tl = row[headers["target_lang"]!!]
            val status = row[headers["validation_status"]!!]
            val prov = row[headers["provenance"]!!]
            val sourceId = row[headers["source_id"]!!]
            val license = row[headers["license"]!!]

            assertEquals("Source must be NFC normalized: $src", Normalizer.normalize(src, Normalizer.Form.NFC), src)
            assertEquals("Target must be NFC normalized: $tgt", Normalizer.normalize(tgt, Normalizer.Form.NFC), tgt)
            assertFalse("Control char in row ${row[0]}", (src + tgt).any { it.code < 32 && it != '\n' && it != '\r' && it != '\t' })
            assertNotEquals("Bundled baseline must NOT claim TEACHER_APPROVED", "TEACHER_APPROVED", status)
            assertTrue("License must be populated", license.isNotBlank())
            if (prov == "COMMUNITY_CORPUS") {
                assertTrue("Community corpus row must retain source_id: ${row[0]}", sourceId.isNotBlank())
                assertEquals("CC-BY-2.0-FR", license)
            }
            if (tl == "sat") assertTrue("hi->sat target must contain Ol Chiki: ${row[0]}", TextNormalizer.containsOlChiki(tgt))
            if (tl == "hi") assertTrue("sat->hi target must contain Devanagari: ${row[0]}", TextNormalizer.containsDevanagari(tgt))
            val key = Triple(TextNormalizer.normalizeKey(src), sl, tl)
            assertTrue("Duplicate normalized lookup key: $key", seenKeys.add(key))
        }
    }

    @Test
    fun svgManifestEntriesAllResolveOnDiskAndSatAudioManifestParses() {
        val manifestFile = resolveAsset("fln_svg_corpus/manifest.json")
        val arr = JSONArray(manifestFile.readText(Charsets.UTF_8))
        assertTrue("Expected at least 80 SVG manifest entries", arr.length() >= 80)
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val rel = obj.getString("relativeFilePath")
            val svg = resolveAsset(rel)
            assertTrue("SVG asset empty: $rel", svg.length() > 0L)
        }

        val audioManifest = resolveAsset("audio/sat/manifest.json").readText(Charsets.UTF_8)
        assertTrue(audioManifest.contains("\"recordings\""))
    }
}
