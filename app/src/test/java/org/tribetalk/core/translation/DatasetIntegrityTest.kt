package org.tribetalk.core.translation

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.text.Normalizer

/**
 * Verifies integrity invariants of bundled CSV, SVG corpus, licensing metadata,
 * and audio manifest assets in the repository.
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
        var encouragementCount = 0
        var flaggedTat598 = false

        for (row in rows.drop(1)) {
            val id = row[headers["id"]!!]
            val src = row[headers["source_text"]!!]
            val tgt = row[headers["target_text"]!!]
            val sl = row[headers["source_lang"]!!]
            val tl = row[headers["target_lang"]!!]
            val cat = row[headers["category"]!!]
            val status = row[headers["validation_status"]!!]
            val prov = row[headers["provenance"]!!]
            val sourceId = row[headers["source_id"]!!]
            val license = row[headers["license"]!!]

            assertEquals("Source must be NFC normalized: $src", Normalizer.normalize(src, Normalizer.Form.NFC), src)
            assertEquals("Target must be NFC normalized: $tgt", Normalizer.normalize(tgt, Normalizer.Form.NFC), tgt)
            assertFalse("Control char in row $id", (src + tgt).any { it.code < 32 && it != '\n' && it != '\r' && it != '\t' })
            assertNotEquals("Bundled baseline must NOT claim TEACHER_APPROVED", "TEACHER_APPROVED", status)
            assertTrue("License must be populated", license.isNotBlank())
            if (prov == "COMMUNITY_CORPUS") {
                assertTrue("Community corpus row must retain source_id: $id", sourceId.isNotBlank())
                assertEquals("CC-BY-2.0-FR", license)
            }
            if (tl == "sat") assertTrue("hi->sat target must contain Ol Chiki: $id", TextNormalizer.containsOlChiki(tgt))
            if (tl == "hi") assertTrue("sat->hi target must contain Devanagari: $id", TextNormalizer.containsDevanagari(tgt))
            if (cat == "ENCOURAGEMENT") encouragementCount++
            if (id == "TT-V2-TAT-00598" && status == "NEEDS_REVIEW") flaggedTat598 = true
            val key = Triple(TextNormalizer.normalizeKey(src), sl, tl)
            assertTrue("Duplicate normalized lookup key: $key", seenKeys.add(key))
        }

        assertTrue("Expected at least 3 recategorized ENCOURAGEMENT entries", encouragementCount >= 3)
        assertTrue("Expected TT-V2-TAT-00598 to remain flagged NEEDS_REVIEW", flaggedTat598)
    }

    @Test
    fun allDiskSvgsAreIndexedWithAccurateOpenMojiAttribution() {
        val manifestFile = resolveAsset("fln_svg_corpus/manifest.json")
        val assetsDir = manifestFile.parentFile!!.parentFile!!
        val svgCorpusDir = File(assetsDir, "fln_svg_corpus")
        val diskPaths = svgCorpusDir.walkTopDown()
            .filter { it.isFile && it.extension.equals("svg", ignoreCase = true) }
            .map { it.relativeTo(assetsDir).path.replace('\\', '/') }
            .toSet()

        val arr = JSONArray(manifestFile.readText(Charsets.UTF_8))
        val manifestPaths = mutableSetOf<String>()
        var openMojiCount = 0
        var customCount = 0

        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val rel = obj.getString("relativeFilePath").replace('\\', '/')
            manifestPaths.add(rel)
            val svg = File(assetsDir, rel)
            assertTrue("SVG asset missing or empty: $rel", svg.exists() && svg.length() > 0L)

            val viewBox = obj.getString("viewBox")
            val license = obj.getString("license")
            if (viewBox == "0 0 72 72") {
                assertTrue("OpenMoji-pattern SVG must carry CC BY-SA 4.0: $rel", license.contains("CC BY-SA 4.0"))
                assertTrue("OpenMoji-pattern SVG must include sourceUrl: $rel", obj.optString("sourceUrl").contains("openmoji.org"))
                assertTrue("OpenMoji-pattern SVG must include attribution: $rel", obj.optString("attribution").contains("OpenMoji"))
                openMojiCount++
            } else {
                assertTrue("Custom SVG must have explicit provenance note: $rel", license.isNotBlank())
                customCount++
            }
        }

        assertEquals("Every SVG on disk must be indexed in manifest.json", diskPaths, manifestPaths)
        assertEquals(82, manifestPaths.size)
        assertEquals(23, openMojiCount)
        assertEquals(59, customCount)

        val audioManifest = resolveAsset("audio/sat/manifest.json").readText(Charsets.UTF_8)
        assertTrue(audioManifest.contains("\"recordings\""))
    }
}
