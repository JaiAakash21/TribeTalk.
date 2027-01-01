package org.tribetalk.core.translation

import java.io.File
import java.io.InputStream
import java.util.UUID

/**
 * Abstraction over local offline translation memory and teacher validation records.
 */
interface TranslationMemoryRepository {
    fun loadCuratedFromStream(inputStream: InputStream): Int
    fun loadUserEntries(): Int
    fun getAllEntries(): List<TranslationEntry>
    fun search(
        query: String = "",
        category: EducationalCategory? = null,
        status: ValidationStatus? = null,
        sourceLanguage: Language? = null,
        targetLanguage: Language? = null
    ): List<TranslationEntry>

    fun findApprovedExact(text: String, source: Language, target: Language): TranslationEntry?
    fun findCuratedExact(text: String, source: Language, target: Language): TranslationEntry?
    fun findCommunityExact(text: String, source: Language, target: Language): TranslationEntry?

    fun addOrUpdateEntry(
        sourceText: String,
        targetText: String,
        sourceLanguage: Language,
        targetLanguage: Language,
        category: EducationalCategory = EducationalCategory.CLASSROOM_INSTRUCTIONS,
        status: ValidationStatus = ValidationStatus.PENDING_REVIEW,
        notes: String = "",
        existingId: String? = null
    ): Result<TranslationEntry>

    fun approveEntry(id: String, correctedTargetText: String? = null, notes: String? = null): Result<TranslationEntry>
    fun rejectEntry(id: String, reason: String = ""): Result<TranslationEntry>
    fun markNeedsReview(id: String, note: String = ""): Result<TranslationEntry>
    fun deleteUserEntry(id: String): Boolean
    fun clearUserEntries(): Int
    fun counts(): TranslationMemoryCounts

    fun exportToCsv(userOnly: Boolean = false): String
    fun importFromCsv(csvContent: String, importAsPendingReview: Boolean = true): CsvImportReport
}

/**
 * Thread-safe, atomic RFC-4180 CSV-backed translation memory repository.
 *
 * Design:
 * - Curated baseline entries are loaded from an immutable bundled asset stream.
 * - Teacher additions, edits, approvals, and rejections are persisted to [userFile]
 *   on internal app storage via atomic temp-file-then-rename writes.
 * - Conflict resolution: key = (normalizedSourceKey, sourceLanguage, targetLanguage).
 *   User/teacher records take precedence over curated records for the same key.
 * - Rejected entries are preserved in the store so they remain hidden from lookup
 *   and visible in the review screen.
 */
class CsvTranslationMemoryRepository(
    private val userFile: File,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : TranslationMemoryRepository {

    companion object {
        const val MAX_IMPORT_BYTES = 2 * 1024 * 1024 // 2 MB guard
        const val MAX_IMPORT_ROWS = 10_000
        const val MAX_TEXT_LENGTH = 500

        private val CSV_HEADERS = listOf(
            "id",
            "source_text",
            "target_text",
            "source_lang",
            "target_lang",
            "category",
            "validation_status",
            "provenance",
            "source_id",
            "license",
            "notes",
            "created_at_ms",
            "updated_at_ms",
            "is_user_generated"
        )
    }

    private data class LookupKey(
        val normalizedSource: String,
        val sourceLanguage: Language,
        val targetLanguage: Language
    )

    private val lock = Any()
    private val curatedEntries = LinkedHashMap<String, TranslationEntry>()
    private val userEntries = LinkedHashMap<String, TranslationEntry>()
    private val effectiveByKey = HashMap<LookupKey, TranslationEntry>()

    @Volatile
    private var loadedUser = false

    private fun makeKey(sourceText: String, src: Language, tgt: Language): LookupKey =
        LookupKey(TextNormalizer.normalizeKey(sourceText), src, tgt)

    private fun rebuildIndexLocked() {
        effectiveByKey.clear()
        for (entry in curatedEntries.values) {
            effectiveByKey[makeKey(entry.sourceText, entry.sourceLanguage, entry.targetLanguage)] = entry
        }
        // User/teacher entries deterministically override curated entries for the same key.
        for (entry in userEntries.values) {
            effectiveByKey[makeKey(entry.sourceText, entry.sourceLanguage, entry.targetLanguage)] = entry
        }
    }

    override fun loadCuratedFromStream(inputStream: InputStream): Int {
        val text = inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val rows = parseCsvRecords(text)
        if (rows.isEmpty()) return 0

        val headerIndex = rows.first().withIndex().associate { (i, name) -> name.trim().lowercase() to i }
        var loadedCount = 0

        synchronized(lock) {
            curatedEntries.clear()
            for (row in rows.drop(1)) {
                val entry = parseRowToEntry(row, headerIndex, forceUserGenerated = false) ?: continue
                curatedEntries[entry.id] = entry
                loadedCount++
            }
            rebuildIndexLocked()
        }
        return loadedCount
    }

    override fun loadUserEntries(): Int {
        synchronized(lock) {
            userEntries.clear()
            if (!userFile.exists()) {
                loadedUser = true
                rebuildIndexLocked()
                return 0
            }
            val text = try {
                userFile.readText(Charsets.UTF_8)
            } catch (_: Exception) {
                loadedUser = true
                rebuildIndexLocked()
                return 0
            }
            val rows = parseCsvRecords(text)
            if (rows.isNotEmpty()) {
                val headerIndex = rows.first().withIndex().associate { (i, name) -> name.trim().lowercase() to i }
                for (row in rows.drop(1)) {
                    val entry = parseRowToEntry(row, headerIndex, forceUserGenerated = true) ?: continue
                    userEntries[entry.id] = entry
                }
            }
            loadedUser = true
            rebuildIndexLocked()
            return userEntries.size
        }
    }

    private fun ensureUserLoadedLocked() {
        if (!loadedUser) {
            loadUserEntries()
        }
    }

    override fun getAllEntries(): List<TranslationEntry> = synchronized(lock) {
        ensureUserLoadedLocked()
        effectiveByKey.values.sortedWith(
            compareBy<TranslationEntry> { statusSortRank(it.validationStatus) }
                .thenByDescending { it.updatedAtMs }
                .thenBy { it.sourceText }
        )
    }

    private fun statusSortRank(status: ValidationStatus): Int = when (status) {
        ValidationStatus.TEACHER_APPROVED -> 0
        ValidationStatus.NEEDS_REVIEW -> 1
        ValidationStatus.PENDING_REVIEW -> 2
        ValidationStatus.CURATED -> 3
        ValidationStatus.REJECTED -> 4
    }

    override fun search(
        query: String,
        category: EducationalCategory?,
        status: ValidationStatus?,
        sourceLanguage: Language?,
        targetLanguage: Language?
    ): List<TranslationEntry> {
        val normQuery = TextNormalizer.normalize(query).lowercase()
        return getAllEntries().filter { entry ->
            if (category != null && entry.category != category) return@filter false
            if (status != null && entry.validationStatus != status) return@filter false
            if (sourceLanguage != null && entry.sourceLanguage != sourceLanguage) return@filter false
            if (targetLanguage != null && entry.targetLanguage != targetLanguage) return@filter false
            if (normQuery.isNotEmpty()) {
                val haystack = "${entry.sourceText} ${entry.targetText} ${entry.category.displayName} ${entry.notes} ${entry.sourceId}".lowercase()
                if (!haystack.contains(normQuery)) return@filter false
            }
            true
        }
    }

    override fun findApprovedExact(text: String, source: Language, target: Language): TranslationEntry? =
        synchronized(lock) {
            ensureUserLoadedLocked()
            val entry = effectiveByKey[makeKey(text, source, target)] ?: return null
            entry.takeIf { it.validationStatus == ValidationStatus.TEACHER_APPROVED }
        }

    override fun findCuratedExact(text: String, source: Language, target: Language): TranslationEntry? =
        synchronized(lock) {
            ensureUserLoadedLocked()
            val entry = effectiveByKey[makeKey(text, source, target)] ?: return null
            when (entry.validationStatus) {
                ValidationStatus.REJECTED -> null
                ValidationStatus.CURATED, ValidationStatus.NEEDS_REVIEW -> {
                    if (entry.provenance == TranslationProvenance.CURATED_PHRASE ||
                        entry.provenance == TranslationProvenance.CURATED_SEED
                    ) {
                        entry
                    } else {
                        null
                    }
                }
                else -> null
            }
        }

    override fun findCommunityExact(text: String, source: Language, target: Language): TranslationEntry? =
        synchronized(lock) {
            ensureUserLoadedLocked()
            val entry = effectiveByKey[makeKey(text, source, target)] ?: return null
            when (entry.validationStatus) {
                ValidationStatus.REJECTED -> null
                ValidationStatus.PENDING_REVIEW, ValidationStatus.NEEDS_REVIEW -> {
                    if (entry.provenance == TranslationProvenance.COMMUNITY_CORPUS ||
                        entry.isUserGenerated
                    ) {
                        entry
                    } else {
                        null
                    }
                }
                else -> null
            }
        }

    override fun addOrUpdateEntry(
        sourceText: String,
        targetText: String,
        sourceLanguage: Language,
        targetLanguage: Language,
        category: EducationalCategory,
        status: ValidationStatus,
        notes: String,
        existingId: String?
    ): Result<TranslationEntry> {
        val cleanSource = TextNormalizer.normalize(sourceText)
        val cleanTarget = TextNormalizer.normalize(targetText)

        if (!Language.isPairSupported(sourceLanguage, targetLanguage)) {
            return Result.failure(
                IllegalArgumentException("Language pair ${sourceLanguage.englishName} -> ${targetLanguage.englishName} is not currently supported.")
            )
        }
        if (cleanSource.isBlank()) {
            return Result.failure(IllegalArgumentException("Source phrase cannot be blank."))
        }
        if (cleanTarget.isBlank() && status != ValidationStatus.REJECTED) {
            return Result.failure(IllegalArgumentException("Target translation cannot be blank."))
        }
        if (cleanSource.length > MAX_TEXT_LENGTH || cleanTarget.length > MAX_TEXT_LENGTH) {
            return Result.failure(IllegalArgumentException("Entries must be $MAX_TEXT_LENGTH characters or fewer."))
        }

        val effectiveStatus = if (
            status == ValidationStatus.TEACHER_APPROVED && cleanTarget.isBlank()
        ) {
            return Result.failure(IllegalArgumentException("Cannot approve a blank translation."))
        } else {
            status
        }

        val now = clock()
        synchronized(lock) {
            ensureUserLoadedLocked()
            val key = makeKey(cleanSource, sourceLanguage, targetLanguage)
            val existing = existingId?.let { userEntries[it] ?: curatedEntries[it] } ?: effectiveByKey[key]
            val id = existing?.id ?: "TT-USER-${UUID.randomUUID().toString().take(8)}"
            val createdAt = existing?.createdAtMs?.takeIf { it > 0L } ?: now
            val provenance = when {
                effectiveStatus == ValidationStatus.TEACHER_APPROVED -> TranslationProvenance.TEACHER_APPROVED
                existing != null && !existing.isUserGenerated -> existing.provenance
                else -> TranslationProvenance.TEACHER_APPROVED
            }
            val effectiveLicense = if (existing != null && !existing.isUserGenerated) {
                existing.license
            } else {
                "Local teacher entry"
            }

            // If overriding an existing entry with a new normalized source key, keep the original ID
            // cleanly in userEntries so restart persistence keeps the override.
            val entry = TranslationEntry(
                id = id,
                sourceText = cleanSource,
                targetText = cleanTarget,
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage,
                category = category,
                validationStatus = effectiveStatus,
                provenance = provenance,
                sourceId = existing?.sourceId?.takeIf { it.isNotBlank() } ?: "local-teacher-ui",
                license = effectiveLicense,
                notes = notes.trim(),
                createdAtMs = createdAt,
                updatedAtMs = now,
                isUserGenerated = true
            )
            userEntries[entry.id] = entry
            rebuildIndexLocked()
            persistUserEntriesLocked()
            return Result.success(entry)
        }
    }

    override fun approveEntry(
        id: String,
        correctedTargetText: String?,
        notes: String?
    ): Result<TranslationEntry> = synchronized(lock) {
        ensureUserLoadedLocked()
        val existing = userEntries[id] ?: curatedEntries[id]
            ?: return Result.failure(IllegalArgumentException("Translation entry not found."))
        val finalTarget = TextNormalizer.normalize(correctedTargetText ?: existing.targetText)
        if (finalTarget.isBlank()) {
            return Result.failure(IllegalArgumentException("Cannot approve a blank translation."))
        }
        if (finalTarget.length > MAX_TEXT_LENGTH) {
            return Result.failure(IllegalArgumentException("Translation must be $MAX_TEXT_LENGTH characters or fewer."))
        }
        val now = clock()
        val updated = existing.copy(
            targetText = finalTarget,
            validationStatus = ValidationStatus.TEACHER_APPROVED,
            provenance = TranslationProvenance.TEACHER_APPROVED,
            notes = notes?.trim() ?: existing.notes,
            createdAtMs = if (existing.createdAtMs > 0L) existing.createdAtMs else now,
            updatedAtMs = now,
            isUserGenerated = true
        )
        userEntries[updated.id] = updated
        rebuildIndexLocked()
        persistUserEntriesLocked()
        Result.success(updated)
    }

    override fun rejectEntry(id: String, reason: String): Result<TranslationEntry> = synchronized(lock) {
        ensureUserLoadedLocked()
        val existing = userEntries[id] ?: curatedEntries[id]
            ?: return Result.failure(IllegalArgumentException("Translation entry not found."))
        val now = clock()
        val updated = existing.copy(
            validationStatus = ValidationStatus.REJECTED,
            notes = if (reason.isNotBlank()) reason.trim() else existing.notes,
            createdAtMs = if (existing.createdAtMs > 0L) existing.createdAtMs else now,
            updatedAtMs = now,
            isUserGenerated = true
        )
        userEntries[updated.id] = updated
        rebuildIndexLocked()
        persistUserEntriesLocked()
        Result.success(updated)
    }

    override fun markNeedsReview(id: String, note: String): Result<TranslationEntry> = synchronized(lock) {
        ensureUserLoadedLocked()
        val existing = userEntries[id] ?: curatedEntries[id]
            ?: return Result.failure(IllegalArgumentException("Translation entry not found."))
        val now = clock()
        val updated = existing.copy(
            validationStatus = ValidationStatus.NEEDS_REVIEW,
            notes = if (note.isNotBlank()) note.trim() else existing.notes,
            createdAtMs = if (existing.createdAtMs > 0L) existing.createdAtMs else now,
            updatedAtMs = now,
            isUserGenerated = true
        )
        userEntries[updated.id] = updated
        rebuildIndexLocked()
        persistUserEntriesLocked()
        Result.success(updated)
    }

    override fun deleteUserEntry(id: String): Boolean = synchronized(lock) {
        ensureUserLoadedLocked()
        val removed = userEntries.remove(id) ?: return false
        rebuildIndexLocked()
        persistUserEntriesLocked()
        removed.isUserGenerated
    }

    override fun clearUserEntries(): Int = synchronized(lock) {
        ensureUserLoadedLocked()
        val removedCount = userEntries.size
        userEntries.clear()
        rebuildIndexLocked()
        if (userFile.exists()) {
            userFile.delete()
        }
        removedCount
    }

    override fun counts(): TranslationMemoryCounts = synchronized(lock) {
        ensureUserLoadedLocked()
        val all = effectiveByKey.values
        TranslationMemoryCounts(
            total = all.size,
            curated = all.count { it.validationStatus == ValidationStatus.CURATED },
            teacherApproved = all.count { it.validationStatus == ValidationStatus.TEACHER_APPROVED },
            pendingReview = all.count { it.validationStatus == ValidationStatus.PENDING_REVIEW },
            needsReview = all.count { it.validationStatus == ValidationStatus.NEEDS_REVIEW },
            rejected = all.count { it.validationStatus == ValidationStatus.REJECTED },
            userGenerated = all.count { it.isUserGenerated },
            hindiToSantali = all.count { it.sourceLanguage == Language.HINDI && it.targetLanguage == Language.SANTALI },
            santaliToHindi = all.count { it.sourceLanguage == Language.SANTALI && it.targetLanguage == Language.HINDI },
            communityCorpus = all.count { it.provenance == TranslationProvenance.COMMUNITY_CORPUS }
        )
    }

    override fun exportToCsv(userOnly: Boolean): String = synchronized(lock) {
        ensureUserLoadedLocked()
        val entries = if (userOnly) userEntries.values.toList() else effectiveByKey.values.toList()
        buildString {
            appendLine(CSV_HEADERS.joinToString(","))
            for (e in entries) {
                appendLine(
                    listOf(
                        e.id,
                        e.sourceText,
                        e.targetText,
                        e.sourceLanguage.code,
                        e.targetLanguage.code,
                        e.category.name,
                        e.validationStatus.name,
                        e.provenance.name,
                        e.sourceId,
                        e.license,
                        e.notes,
                        e.createdAtMs.toString(),
                        e.updatedAtMs.toString(),
                        e.isUserGenerated.toString()
                    ).joinToString(",") { escapeCsvField(it) }
                )
            }
        }
    }

    override fun importFromCsv(csvContent: String, importAsPendingReview: Boolean): CsvImportReport {
        val bytes = csvContent.toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_IMPORT_BYTES) {
            return CsvImportReport(0, 0, 0, 0, 0, errorMessage = "CSV file exceeds 2 MB safety limit.")
        }
        val rows = parseCsvRecords(csvContent, skipEmptyRecords = false)
        if (rows.isEmpty()) {
            return CsvImportReport(0, 0, 0, 0, 0, errorMessage = "CSV file is empty.")
        }
        val headers = rows.first().map { it.trim().lowercase() }
        val headerIndex = headers.withIndex().associate { (i, h) -> h to i }
        if (!headerIndex.containsKey("source_text") || !headerIndex.containsKey("target_text")) {
            return CsvImportReport(
                0, 0, 0, 0, 0,
                errorMessage = "Missing required CSV columns: source_text and target_text."
            )
        }
        if (rows.size - 1 > MAX_IMPORT_ROWS) {
            return CsvImportReport(0, 0, 0, 0, 0, errorMessage = "CSV exceeds $MAX_IMPORT_ROWS row limit.")
        }

        var imported = 0
        var skippedDuplicates = 0
        var malformed = 0
        var invalidLang = 0
        var blank = 0
        val now = clock()

        synchronized(lock) {
            ensureUserLoadedLocked()
            val seenPairs = effectiveByKey.values.map {
                Triple(
                    TextNormalizer.normalizeKey(it.sourceText),
                    TextNormalizer.normalizeKey(it.targetText),
                    "${it.sourceLanguage.code}->${it.targetLanguage.code}"
                )
            }.toMutableSet()

            for (row in rows.drop(1)) {
                if (row.all { it.isBlank() }) {
                    blank++
                    continue
                }
                val srcIdx = headerIndex["source_text"]!!
                val tgtIdx = headerIndex["target_text"]!!
                if (srcIdx >= row.size || tgtIdx >= row.size) {
                    malformed++
                    continue
                }
                val srcText = TextNormalizer.normalize(row[srcIdx])
                val tgtText = TextNormalizer.normalize(row[tgtIdx])
                if (srcText.isBlank() || tgtText.isBlank()) {
                    blank++
                    continue
                }
                if (srcText.length > MAX_TEXT_LENGTH || tgtText.length > MAX_TEXT_LENGTH) {
                    malformed++
                    continue
                }
                val srcLang = Language.fromCode(field(row, headerIndex, "source_lang").ifBlank { "hi" })
                val tgtLang = Language.fromCode(field(row, headerIndex, "target_lang").ifBlank { "sat" })
                if (srcLang == null || tgtLang == null || !Language.isPairSupported(srcLang, tgtLang)) {
                    invalidLang++
                    continue
                }
                val dedupToken = Triple(
                    TextNormalizer.normalizeKey(srcText),
                    TextNormalizer.normalizeKey(tgtText),
                    "${srcLang.code}->${tgtLang.code}"
                )
                if (!seenPairs.add(dedupToken)) {
                    skippedDuplicates++
                    continue
                }
                val rawStatus = field(row, headerIndex, "validation_status")
                val importedStatus = if (importAsPendingReview) {
                    if (TextNormalizer.hasSuspiciousAsciiHyphenInSantali(tgtText)) {
                        ValidationStatus.NEEDS_REVIEW
                    } else {
                        ValidationStatus.PENDING_REVIEW
                    }
                } else {
                    ValidationStatus.fromString(rawStatus)
                }
                val id = field(row, headerIndex, "id").ifBlank { "TT-IMP-${UUID.randomUUID().toString().take(8)}" }
                val entry = TranslationEntry(
                    id = if (userEntries.containsKey(id) || curatedEntries.containsKey(id)) {
                        "TT-IMP-${UUID.randomUUID().toString().take(8)}"
                    } else {
                        id
                    },
                    sourceText = srcText,
                    targetText = tgtText,
                    sourceLanguage = srcLang,
                    targetLanguage = tgtLang,
                    category = EducationalCategory.fromString(field(row, headerIndex, "category")),
                    validationStatus = importedStatus,
                    provenance = TranslationProvenance.fromString(field(row, headerIndex, "provenance").ifBlank { "CURATED_SEED" }),
                    sourceId = field(row, headerIndex, "source_id").ifBlank { "local-csv-import" },
                    license = field(row, headerIndex, "license").ifBlank { "Imported local file" },
                    notes = field(row, headerIndex, "notes").ifBlank { "Imported via local CSV; requires teacher review." },
                    createdAtMs = field(row, headerIndex, "created_at_ms").toLongOrNull() ?: now,
                    updatedAtMs = now,
                    isUserGenerated = true
                )
                userEntries[entry.id] = entry
                imported++
            }
            if (imported > 0) {
                rebuildIndexLocked()
                persistUserEntriesLocked()
            }
        }
        return CsvImportReport(
            imported = imported,
            skippedDuplicates = skippedDuplicates,
            malformedRows = malformed,
            invalidLanguageRows = invalidLang,
            blankRows = blank
        )
    }

    private fun parseRowToEntry(
        row: List<String>,
        headerIndex: Map<String, Int>,
        forceUserGenerated: Boolean
    ): TranslationEntry? {
        val srcIdx = headerIndex["source_text"] ?: return null
        val tgtIdx = headerIndex["target_text"] ?: return null
        if (srcIdx >= row.size || tgtIdx >= row.size) return null

        val srcText = TextNormalizer.normalize(row[srcIdx])
        val tgtText = TextNormalizer.normalize(row[tgtIdx])
        if (srcText.isBlank()) return null

        val srcLang = Language.fromCode(field(row, headerIndex, "source_lang").ifBlank { "hi" }) ?: return null
        val tgtLang = Language.fromCode(field(row, headerIndex, "target_lang").ifBlank { "sat" }) ?: return null
        if (!Language.isPairSupported(srcLang, tgtLang)) return null

        val status = ValidationStatus.fromString(field(row, headerIndex, "validation_status"))
        if (tgtText.isBlank() && status != ValidationStatus.REJECTED) return null

        val id = field(row, headerIndex, "id").ifBlank { "TT-ROW-${UUID.randomUUID().toString().take(8)}" }
        val isUser = forceUserGenerated || field(row, headerIndex, "is_user_generated").equals("true", ignoreCase = true)

        return TranslationEntry(
            id = id,
            sourceText = srcText,
            targetText = tgtText,
            sourceLanguage = srcLang,
            targetLanguage = tgtLang,
            category = EducationalCategory.fromString(field(row, headerIndex, "category")),
            validationStatus = status,
            provenance = TranslationProvenance.fromString(field(row, headerIndex, "provenance")),
            sourceId = field(row, headerIndex, "source_id"),
            license = field(row, headerIndex, "license"),
            notes = field(row, headerIndex, "notes"),
            createdAtMs = field(row, headerIndex, "created_at_ms").toLongOrNull() ?: 0L,
            updatedAtMs = field(row, headerIndex, "updated_at_ms").toLongOrNull() ?: 0L,
            isUserGenerated = isUser
        )
    }

    private fun field(row: List<String>, headerIndex: Map<String, Int>, name: String): String {
        val idx = headerIndex[name] ?: return ""
        return if (idx in row.indices) row[idx].trim() else ""
    }

    private fun persistUserEntriesLocked() {
        val parent = userFile.parentFile ?: return
        if (!parent.exists()) parent.mkdirs()

        val tempFile = File(parent, "${userFile.name}.tmp")
        val content = buildString {
            appendLine(CSV_HEADERS.joinToString(","))
            for (e in userEntries.values) {
                appendLine(
                    listOf(
                        e.id,
                        e.sourceText,
                        e.targetText,
                        e.sourceLanguage.code,
                        e.targetLanguage.code,
                        e.category.name,
                        e.validationStatus.name,
                        e.provenance.name,
                        e.sourceId,
                        e.license,
                        e.notes,
                        e.createdAtMs.toString(),
                        e.updatedAtMs.toString(),
                        e.isUserGenerated.toString()
                    ).joinToString(",") { escapeCsvField(it) }
                )
            }
        }
        tempFile.writeText(content, Charsets.UTF_8)
        if (userFile.exists()) {
            userFile.delete()
        }
        if (!tempFile.renameTo(userFile)) {
            tempFile.copyTo(userFile, overwrite = true)
            tempFile.delete()
        }
    }

    private fun escapeCsvField(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    /**
     * Minimal RFC-4180 CSV parser supporting UTF-8 BOM, quoted fields, escaped quotes (`""`),
     * and CRLF/LF line endings without third-party dependencies.
     */
    internal fun parseCsvRecords(input: String, skipEmptyRecords: Boolean = true): List<List<String>> {
        val clean = input.removePrefix("\uFEFF")
        val records = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < clean.length) {
            val c = clean[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < clean.length && clean[i + 1] == '"') {
                            field.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        field.append(c)
                    }
                }
                c == '"' -> inQuotes = true
                c == ',' -> {
                    currentRow.add(field.toString())
                    field.clear()
                }
                c == '\n' || c == '\r' -> {
                    currentRow.add(field.toString())
                    field.clear()
                    if (!skipEmptyRecords || currentRow.any { it.isNotEmpty() }) {
                        if (skipEmptyRecords || currentRow.size > 1 || currentRow[0].isNotEmpty()) {
                            records.add(currentRow.toList())
                        }
                    }
                    currentRow.clear()
                    if (c == '\r' && i + 1 < clean.length && clean[i + 1] == '\n') {
                        i++
                    }
                }
                else -> field.append(c)
            }
            i++
        }

        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            if (currentRow.any { it.isNotEmpty() }) {
                records.add(currentRow.toList())
            }
        }
        return records
    }
}
