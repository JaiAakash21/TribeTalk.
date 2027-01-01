package org.tribetalk.audio

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.flow.StateFlow
import org.tribetalk.core.translation.Language

/**
 * Abstraction for teacher speech input so state handling and error recovery
 * can be unit-tested deterministically without Android hardware.
 */
interface SpeechInputController {
    val amplitude: StateFlow<Float>
    fun detectCapability(language: Language): SpeechInputCapability
    fun isUsingOnnx(language: Language): Boolean
    fun startListening(
        language: Language,
        onStateChanged: (SpeechInputState) -> Unit,
        onRecognized: (text: String, isOfflineEngine: Boolean) -> Unit,
        onError: (message: String) -> Unit
    ): Boolean
    fun stopListening()
    fun cancel()
    fun release()
}

/**
 * Hybrid speech input controller:
 *  1. Uses on-device [OnnxConformerAsr] + [AudioRecorder] when the corresponding
 *     ONNX model and vocabulary files are actually installed on device.
 *  2. For Hindi when ONNX weights are absent, falls back to Android [SpeechRecognizer]
 *     (preferring `createOnDeviceSpeechRecognizer` on API 31+ when available and
 *     setting `EXTRA_PREFER_OFFLINE = true`). Truthfully reports whether offline
 *     recognition is guaranteed or network-dependent.
 *  3. Never starts background recording without explicit user action.
 */
class AndroidSpeechInputController(
    context: Context,
    val onnxConformerAsr: OnnxConformerAsr = OnnxConformerAsr(context.applicationContext),
    private val audioRecorder: AudioRecorder = AudioRecorder()
) : SpeechInputController {

    companion object {
        private const val TAG = "SpeechInputController"
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var usingOnnxRecording = false

    override val amplitude: StateFlow<Float> = audioRecorder.amplitude

    override fun isUsingOnnx(language: Language): Boolean = when (language) {
        Language.HINDI -> onnxConformerAsr.hasModelFiles(isHindi = true)
        Language.SANTALI -> onnxConformerAsr.hasModelFiles(isHindi = false)
        else -> false
    }

    override fun detectCapability(language: Language): SpeechInputCapability {
        if (!language.isImplemented) return SpeechInputCapability.UNAVAILABLE
        if (isUsingOnnx(language)) {
            return SpeechInputCapability.OFFLINE_ONNX_READY
        }
        // Android SpeechRecognizer does not provide standard Santali (sat-IN) support.
        if (language == Language.SANTALI) {
            return SpeechInputCapability.UNAVAILABLE
        }
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
            ) {
                SpeechInputCapability.OFFLINE_ON_DEVICE_RECOGNIZER
            } else if (SpeechRecognizer.isRecognitionAvailable(appContext)) {
                SpeechInputCapability.SYSTEM_RECOGNIZER_MAY_USE_NETWORK
            } else {
                SpeechInputCapability.UNAVAILABLE
            }
        } catch (_: Throwable) {
            SpeechInputCapability.UNAVAILABLE
        }
    }

    override fun startListening(
        language: Language,
        onStateChanged: (SpeechInputState) -> Unit,
        onRecognized: (text: String, isOfflineEngine: Boolean) -> Unit,
        onError: (message: String) -> Unit
    ): Boolean {
        val capability = detectCapability(language)
        if (capability == SpeechInputCapability.UNAVAILABLE) {
            onStateChanged(SpeechInputState.ERROR)
            onError(
                if (language == Language.SANTALI) {
                    "Santali voice input requires optional Santali IndicConformer ONNX weights (not installed on this device). Please type Ol Chiki text instead."
                } else {
                    "No speech recognition engine is available on this device. Please type Hindi text instead."
                }
            )
            return false
        }

        // Path 1: On-device IndicConformer ONNX (100% offline)
        if (capability == SpeechInputCapability.OFFLINE_ONNX_READY) {
            usingOnnxRecording = true
            onStateChanged(SpeechInputState.LISTENING)
            val isHi = language == Language.HINDI
            val started = audioRecorder.start { audioSamples ->
                usingOnnxRecording = false
                onStateChanged(SpeechInputState.PROCESSING)
                val recognized = try {
                    onnxConformerAsr.transcribe(audioSamples, isHi).trim()
                } catch (e: Exception) {
                    Log.w(TAG, "ONNX ASR error: ${e.message}")
                    ""
                }
                if (recognized.isNotBlank()) {
                    onStateChanged(SpeechInputState.RECOGNIZED)
                    onRecognized(recognized, true)
                } else {
                    onStateChanged(SpeechInputState.ERROR)
                    onError("No speech detected or recording could not be transcribed. Please try again or type text.")
                }
            }
            if (!started) {
                usingOnnxRecording = false
                onStateChanged(SpeechInputState.ERROR)
                onError("Unable to open the device microphone. Check permissions and ensure no other app is using it.")
            }
            return started
        }

        // Path 2: Android SpeechRecognizer (Hindi only)
        usingOnnxRecording = false
        val isOnDevice = capability == SpeechInputCapability.OFFLINE_ON_DEVICE_RECOGNIZER
        mainHandler.post {
            try {
                destroyRecognizerLocked()
                val recognizer = if (isOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
                } else {
                    SpeechRecognizer.createSpeechRecognizer(appContext)
                }
                speechRecognizer = recognizer
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        onStateChanged(SpeechInputState.LISTENING)
                    }

                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        onStateChanged(SpeechInputState.PROCESSING)
                    }

                    override fun onError(error: Int) {
                        val msg = mapRecognizerError(error, isOnDevice)
                        destroyRecognizerLocked()
                        onStateChanged(
                            if (error == SpeechRecognizer.ERROR_CLIENT) SpeechInputState.CANCELLED
                            else SpeechInputState.ERROR
                        )
                        onError(msg)
                    }

                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull()?.trim().orEmpty()
                        destroyRecognizerLocked()
                        if (text.isNotBlank()) {
                            onStateChanged(SpeechInputState.RECOGNIZED)
                            onRecognized(text, isOnDevice)
                        } else {
                            onStateChanged(SpeechInputState.ERROR)
                            onError("No speech was recognized. Please speak clearly or type Hindi text.")
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }
                onStateChanged(SpeechInputState.LISTENING)
                recognizer.startListening(intent)
            } catch (e: Exception) {
                Log.w(TAG, "SpeechRecognizer start failed: ${e.message}")
                destroyRecognizerLocked()
                onStateChanged(SpeechInputState.ERROR)
                onError("Could not start speech recognition service on this device. Please type Hindi text instead.")
            }
        }
        return true
    }

    override fun stopListening() {
        if (usingOnnxRecording) {
            audioRecorder.stop()
        } else {
            mainHandler.post {
                try {
                    speechRecognizer?.stopListening()
                } catch (_: Exception) {
                }
            }
        }
    }

    override fun cancel() {
        if (usingOnnxRecording) {
            usingOnnxRecording = false
            audioRecorder.stop()
        }
        mainHandler.post {
            try {
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
            destroyRecognizerLocked()
        }
    }

    override fun release() {
        cancel()
        onnxConformerAsr.release()
    }

    private fun destroyRecognizerLocked() {
        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }

    private fun mapRecognizerError(code: Int, isOnDevice: Boolean): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Please check your microphone."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission was denied. Text translation remains available."
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            if (isOnDevice) "Offline recognition service reported a network error."
            else "Speech recognizer requires internet connectivity because no offline Hindi voice model is installed."
        SpeechRecognizer.ERROR_NO_MATCH -> "Could not understand the speech. Please try again or type Hindi text."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy. Please wait a moment and retry."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard before timeout. Tap the microphone to try again."
        SpeechRecognizer.ERROR_SERVER -> "Speech recognition service error. Try again or use text input."
        SpeechRecognizer.ERROR_CLIENT -> "Speech recognition cancelled."
        else -> "Speech recognition unavailable (code $code). You can continue using text input."
    }
}
