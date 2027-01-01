package org.tribetalk.audio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.*
import org.junit.Test
import org.tribetalk.core.translation.Language

/**
 * Deterministic contract tests using fakes/stubs.
 * NOTE: These verify controller state transitions and truthfulness contracts only.
 * They do NOT verify physical-device microphone or Android TTS engines.
 */
class SpeechContractsTest {

    private class FakeSpeechInputController(
        private val capability: SpeechInputCapability,
        private val outcome: FakeOutcome
    ) : SpeechInputController {
        sealed class FakeOutcome {
            data class Success(val text: String, val offline: Boolean) : FakeOutcome()
            data class Failure(val message: String) : FakeOutcome()
            data object Cancelled : FakeOutcome()
        }

        override val amplitude: StateFlow<Float> = MutableStateFlow(0f)
        var released = false
        var cancelled = false

        override fun detectCapability(language: Language): SpeechInputCapability = capability
        override fun isUsingOnnx(language: Language): Boolean = capability == SpeechInputCapability.OFFLINE_ONNX_READY

        override fun startListening(
            language: Language,
            onStateChanged: (SpeechInputState) -> Unit,
            onRecognized: (String, Boolean) -> Unit,
            onError: (String) -> Unit
        ): Boolean {
            if (capability == SpeechInputCapability.UNAVAILABLE) {
                onStateChanged(SpeechInputState.ERROR)
                onError("Service unavailable")
                return false
            }
            onStateChanged(SpeechInputState.LISTENING)
            when (outcome) {
                is FakeOutcome.Success -> {
                    onStateChanged(SpeechInputState.PROCESSING)
                    onStateChanged(SpeechInputState.RECOGNIZED)
                    onRecognized(outcome.text, outcome.offline)
                }
                is FakeOutcome.Failure -> {
                    onStateChanged(SpeechInputState.ERROR)
                    onError(outcome.message)
                }
                FakeOutcome.Cancelled -> {
                    onStateChanged(SpeechInputState.CANCELLED)
                }
            }
            return true
        }

        override fun stopListening() {}
        override fun cancel() { cancelled = true }
        override fun release() { released = true }
    }

    private class FakeSantaliAssetProvider(
        private val map: Map<String, String>
    ) : SantaliAudioAssetProvider {
        override fun recordedPhraseCount(): Int = map.size
        override fun findAssetPath(santaliText: String): String? = map[santaliText.trim()]
    }

    @Test
    fun speechInputHandlesSuccessFailureCancelUnavailableAndRelease() {
        val states = mutableListOf<SpeechInputState>()
        var recognized: String? = null

        val okCtrl = FakeSpeechInputController(
            SpeechInputCapability.OFFLINE_ONNX_READY,
            FakeSpeechInputController.FakeOutcome.Success("नमस्ते", true)
        )
        assertTrue(okCtrl.startListening(Language.HINDI, { states.add(it) }, { t, _ -> recognized = t }, {}))
        assertEquals("नमस्ते", recognized)
        assertEquals(
            listOf(SpeechInputState.LISTENING, SpeechInputState.PROCESSING, SpeechInputState.RECOGNIZED),
            states
        )
        okCtrl.release()
        assertTrue(okCtrl.released)

        var errMsg: String? = null
        val failCtrl = FakeSpeechInputController(
            SpeechInputCapability.UNAVAILABLE,
            FakeSpeechInputController.FakeOutcome.Failure("unused")
        )
        assertFalse(failCtrl.startListening(Language.SANTALI, {}, { _, _ -> }, { errMsg = it }))
        assertEquals("Service unavailable", errMsg)

        val cancelStates = mutableListOf<SpeechInputState>()
        val cancelCtrl = FakeSpeechInputController(
            SpeechInputCapability.SYSTEM_RECOGNIZER_MAY_USE_NETWORK,
            FakeSpeechInputController.FakeOutcome.Cancelled
        )
        assertTrue(cancelCtrl.startListening(Language.HINDI, { cancelStates.add(it) }, { _, _ -> }, {}))
        assertEquals(SpeechInputState.CANCELLED, cancelStates.last())
        cancelCtrl.cancel()
        assertTrue(cancelCtrl.cancelled)
    }

    @Test
    fun santaliAssetProviderTruthfullyReportsEmptyVsRecordedAssets() {
        val emptyProvider = FakeSantaliAssetProvider(emptyMap())
        assertEquals(0, emptyProvider.recordedPhraseCount())
        assertNull(emptyProvider.findAssetPath("ᱡᱚᱦᱟᱨ"))

        val recordedProvider = FakeSantaliAssetProvider(mapOf("ᱡᱚᱦᱟᱨ" to "audio/sat/johar.ogg"))
        assertEquals(1, recordedProvider.recordedPhraseCount())
        assertEquals("audio/sat/johar.ogg", recordedProvider.findAssetPath("ᱡᱚᱦᱟᱨ"))
        assertNull(recordedProvider.findAssetPath("ᱚᱲᱟᱜ"))
    }

    @Test
    fun languageCapabilityModelSeparatesImplementedFromPlanned() {
        val implemented = Language.implemented()
        assertEquals(listOf(Language.HINDI, Language.SANTALI), implemented)
        assertFalse(Language.HO.isImplemented)
        assertFalse(Language.MUNDARI.isImplemented)
        assertTrue(Language.isPairSupported(Language.HINDI, Language.SANTALI))
        assertTrue(Language.isPairSupported(Language.SANTALI, Language.HINDI))
        assertFalse(Language.isPairSupported(Language.HINDI, Language.HO))
        assertFalse(Language.isPairSupported(Language.HINDI, Language.MUNDARI))
        assertFalse(Language.isPairSupported(Language.HINDI, Language.HINDI))
    }

    @Test
    fun voiceDiagnosticsMapsCapabilityPerLanguage() {
        val diag = VoiceDiagnostics(
            hindiAsrCapability = SpeechInputCapability.SYSTEM_RECOGNIZER_MAY_USE_NETWORK,
            santaliAsrCapability = SpeechInputCapability.UNAVAILABLE,
            hindiTtsCapability = SpeechOutputCapability.UNAVAILABLE_MISSING_DATA,
            santaliTtsCapability = SpeechOutputCapability.UNAVAILABLE_NOT_SUPPORTED,
            santaliRecordedAssetCount = 0,
            isHindiOnnxAsrInstalled = false,
            isSantaliOnnxAsrInstalled = false,
            isIndicTrans2NmtInstalled = false,
            isQwenSlmInstalled = false,
            physicalDeviceVerified = false
        )
        assertEquals(SpeechInputCapability.SYSTEM_RECOGNIZER_MAY_USE_NETWORK, diag.inputCapabilityFor(Language.HINDI))
        assertEquals(SpeechInputCapability.UNAVAILABLE, diag.inputCapabilityFor(Language.SANTALI))
        assertEquals(SpeechInputCapability.UNAVAILABLE, diag.inputCapabilityFor(Language.HO))
        assertFalse(diag.physicalDeviceVerified)
    }
}
