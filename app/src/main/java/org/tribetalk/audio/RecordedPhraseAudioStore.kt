package org.tribetalk.audio

import org.json.JSONArray
import org.json.JSONObject
import org.tribetalk.core.translation.TextNormalizer
import java.io.File
import java.util.UUID

/**
 * Metadata for a locally stored, consented teacher-recorded Santali phrase clip.
 * Intentionally stores NO speaker name or personally identifying information.
 */
data class RecordedAudioEntry(
    val id: String,
    val santaliText: String,
    val normalizedKey: String,
    val fileName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val consentConfirmed: Boolean,
    val createdAtMs: Long
)

/**
 * Thread-safe, atomic local store for teacher-recorded Santali classroom phrase clips.
 * Stored strictly inside app-private storage (`filesDir/audio/sat/`) and never uploaded.
 */
class RecordedPhraseAudioStore(
    private val audioDir: File,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        const val MANIFEST_FILE_NAME = "recordings_manifest.json"
        const val MAX_DURATION_MS = 15_000L
        const val MAX_CLIP_BYTES = 2 * 1024 * 1024L // 2 MB cap per clip
        const val MAX_RECORDINGS = 200
    }

    private val lock = Any()
    private val manifestFile = File(audioDir, MANIFEST_FILE_NAME)
    private val byKey = LinkedHashMap<String, RecordedAudioEntry>()

    @Volatile
    private var loaded = false

    private fun ensureLoadedLocked() {
        if (loaded) return
        byKey.clear()
        if (manifestFile.exists()) {
            try {
                val root = JSONObject(manifestFile.readText(Charsets.UTF_8))
                val arr = root.optJSONArray("recordings") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val fileName = obj.optString("fileName", "")
                    val key = obj.optString("normalizedKey", "")
                    val consent = obj.optBoolean("consentConfirmed", false)
                    if (!consent || fileName.isBlank() || key.isBlank() || !isSafeFileName(fileName)) continue
                    val clipFile = File(audioDir, fileName)
                    if (!clipFile.exists() || clipFile.length() <= 0L) continue
                    byKey[key] = RecordedAudioEntry(
                        id = obj.optString("id", "rec-$i"),
                        santaliText = obj.optString("santaliText", ""),
                        normalizedKey = key,
                        fileName = fileName,
                        durationMs = obj.optLong("durationMs", 0L),
                        sizeBytes = clipFile.length(),
                        consentConfirmed = true,
                        createdAtMs = obj.optLong("createdAtMs", 0L)
                    )
                }
            } catch (_: Exception) {
                // Corrupted manifest treated cleanly as empty rather than crashing app startup.
            }
        }
        loaded = true
    }

    private fun isSafeFileName(name: String): Boolean =
        !name.contains('/') && !name.contains('\\') && !name.contains("..") &&
            (name.endsWith(".m4a") || name.endsWith(".aac") || name.endsWith(".wav") || name.endsWith(".ogg"))

    fun count(): Int = synchronized(lock) {
        ensureLoadedLocked()
        byKey.size
    }

    fun allRecordings(): List<RecordedAudioEntry> = synchronized(lock) {
        ensureLoadedLocked()
        byKey.values.sortedByDescending { it.createdAtMs }
    }

    fun recordedKeys(): Set<String> = synchronized(lock) {
        ensureLoadedLocked()
        byKey.keys.toSet()
    }

    fun findFile(santaliText: String): File? = synchronized(lock) {
        ensureLoadedLocked()
        val key = TextNormalizer.normalizeKey(santaliText)
        val entry = byKey[key] ?: return null
        val file = File(audioDir, entry.fileName)
        return file.takeIf { it.exists() && it.length() > 0L }
    }

    fun findEntry(santaliText: String): RecordedAudioEntry? = synchronized(lock) {
        ensureLoadedLocked()
        byKey[TextNormalizer.normalizeKey(santaliText)]
    }

    /**
     * Validates consent, duration, file size, and storage cap before persisting a clip.
     * Moves/copies [tempClipFile] into app-private [audioDir] with a safe generated filename.
     */
    fun saveRecording(
        santaliText: String,
        tempClipFile: File,
        durationMs: Long,
        consentConfirmed: Boolean,
        extension: String = "m4a"
    ): Result<RecordedAudioEntry> {
        val cleanText = TextNormalizer.normalize(santaliText)
        val key = TextNormalizer.normalizeKey(cleanText)
        if (!consentConfirmed) {
            return Result.failure(IllegalArgumentException("Explicit consent confirmation is required before saving a voice recording."))
        }
        if (cleanText.isBlank() || key.isBlank()) {
            return Result.failure(IllegalArgumentException("Phrase text cannot be blank."))
        }
        if (!tempClipFile.exists() || tempClipFile.length() <= 0L) {
            return Result.failure(IllegalArgumentException("Recorded audio file is missing or empty."))
        }
        if (durationMs <= 0L || durationMs > MAX_DURATION_MS) {
            return Result.failure(IllegalArgumentException("Recording duration must be between 0.1 and ${MAX_DURATION_MS / 1000} seconds."))
        }
        if (tempClipFile.length() > MAX_CLIP_BYTES) {
            return Result.failure(IllegalArgumentException("Recording exceeds the 2 MB per-clip safety limit."))
        }
        val cleanExt = extension.lowercase().trimStart('.')
        if (cleanExt !in setOf("m4a", "aac", "wav", "ogg")) {
            return Result.failure(IllegalArgumentException("Unsupported audio format: $cleanExt"))
        }

        synchronized(lock) {
            ensureLoadedLocked()
            if (!byKey.containsKey(key) && byKey.size >= MAX_RECORDINGS) {
                return Result.failure(IllegalStateException("Local recording limit ($MAX_RECORDINGS clips) reached. Delete unused clips first."))
            }
            if (!audioDir.exists()) audioDir.mkdirs()

            val id = "rec_${UUID.randomUUID().toString().take(8)}"
            val destName = "$id.$cleanExt"
            val destFile = File(audioDir, destName)
            try {
                tempClipFile.copyTo(destFile, overwrite = true)
            } catch (e: Exception) {
                return Result.failure(e)
            }

            // Delete previous clip file for the same phrase if replacing it.
            byKey[key]?.let { prev ->
                if (prev.fileName != destName) {
                    val oldFile = File(audioDir, prev.fileName)
                    if (oldFile.exists()) oldFile.delete()
                }
            }

            val entry = RecordedAudioEntry(
                id = id,
                santaliText = cleanText,
                normalizedKey = key,
                fileName = destName,
                durationMs = durationMs,
                sizeBytes = destFile.length(),
                consentConfirmed = true,
                createdAtMs = clock()
            )
            byKey[key] = entry
            persistManifestLocked()
            return Result.success(entry)
        }
    }

    fun deleteRecording(santaliText: String): Boolean = synchronized(lock) {
        ensureLoadedLocked()
        val key = TextNormalizer.normalizeKey(santaliText)
        val removed = byKey.remove(key) ?: return false
        val file = File(audioDir, removed.fileName)
        if (file.exists()) file.delete()
        persistManifestLocked()
        true
    }

    fun clearAll(): Int = synchronized(lock) {
        ensureLoadedLocked()
        val removedCount = byKey.size
        for (entry in byKey.values) {
            val file = File(audioDir, entry.fileName)
            if (file.exists()) file.delete()
        }
        byKey.clear()
        if (manifestFile.exists()) manifestFile.delete()
        removedCount
    }

    private fun persistManifestLocked() {
        if (!audioDir.exists()) audioDir.mkdirs()
        val arr = JSONArray()
        for (entry in byKey.values) {
            arr.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("santaliText", entry.santaliText)
                    put("normalizedKey", entry.normalizedKey)
                    put("fileName", entry.fileName)
                    put("durationMs", entry.durationMs)
                    put("sizeBytes", entry.sizeBytes)
                    put("consentConfirmed", entry.consentConfirmed)
                    put("createdAtMs", entry.createdAtMs)
                }
            )
        }
        val root = JSONObject().apply {
            put("version", 1)
            put("language", "sat")
            put("storage", "local-app-private-only")
            put("recordings", arr)
        }
        val tmp = File(audioDir, "$MANIFEST_FILE_NAME.tmp")
        tmp.writeText(root.toString(2), Charsets.UTF_8)
        if (manifestFile.exists()) manifestFile.delete()
        if (!tmp.renameTo(manifestFile)) {
            tmp.copyTo(manifestFile, overwrite = true)
            tmp.delete()
        }
    }
}
