package org.tribetalk.audio

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import java.io.File

/**
 * Lightweight on-demand local AAC (.m4a) recorder for consented teacher Santali
 * classroom phrase recordings. Never runs in the background or uploads audio.
 */
class PhraseAudioRecorder(private val context: Context) {
    companion object {
        private const val TAG = "PhraseAudioRecorder"
        private const val SAMPLE_RATE = 16000
        private const val BIT_RATE = 32000 // ~60 KB per 15s clip

        /**
         * Deletes any orphaned draft recording left behind if the app was killed mid-recording.
         */
        fun cleanupStaleDrafts(context: Context): Int {
            val cacheDir = File(context.cacheDir, "phrase_rec")
            if (!cacheDir.exists()) return 0
            var removed = 0
            cacheDir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.startsWith("draft_") && file.delete()) {
                    removed++
                }
            }
            return removed
        }
    }

    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    val isRecording: Boolean
        get() = recorder != null

    fun start(onError: (String) -> Unit): Boolean {
        if (recorder != null) {
            onError("Recording is already in progress.")
            return false
        }
        return try {
            val cacheDir = File(context.cacheDir, "phrase_rec").apply { mkdirs() }
            val tempFile = File(cacheDir, "draft_${System.currentTimeMillis()}.m4a")
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(SAMPLE_RATE)
                setAudioChannels(1)
                setAudioEncodingBitRate(BIT_RATE)
                setMaxDuration(RecordedPhraseAudioStore.MAX_DURATION_MS.toInt())
                setOutputFile(tempFile.absolutePath)
                prepare()
                start()
            }
            recorder = mr
            outputFile = tempFile
            startedAtMs = System.currentTimeMillis()
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed starting phrase recorder: ${e.message}")
            cancel()
            onError("Could not start microphone recording: ${e.message ?: "unknown error"}")
            false
        }
    }

    /**
     * Stops recording and returns `(tempFile, durationMs)` or `null` on failure.
     */
    fun stop(): Pair<File, Long>? {
        val mr = recorder ?: return null
        val file = outputFile
        val elapsed = (System.currentTimeMillis() - startedAtMs)
            .coerceIn(1L, RecordedPhraseAudioStore.MAX_DURATION_MS)
        recorder = null
        outputFile = null
        return try {
            mr.stop()
            mr.release()
            if (file != null && file.exists() && file.length() > 0L) file to elapsed else null
        } catch (e: Exception) {
            Log.w(TAG, "Failed stopping phrase recorder: ${e.message}")
            try {
                mr.release()
            } catch (_: Exception) {
            }
            file?.delete()
            null
        }
    }

    fun cancel() {
        val mr = recorder
        val file = outputFile
        recorder = null
        outputFile = null
        if (mr != null) {
            try {
                mr.stop()
            } catch (_: Exception) {
            }
            try {
                mr.release()
            } catch (_: Exception) {
            }
        }
        file?.delete()
    }
}
