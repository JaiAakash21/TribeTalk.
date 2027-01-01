package org.tribetalk.audio

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RecordedPhraseAudioStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun makeTempClip(name: String, bytes: Int = 256): File {
        val f = File(tempFolder.root, name)
        f.writeBytes(ByteArray(bytes) { (it % 127).toByte() })
        return f
    }

    @Test
    fun requiresConsentAndValidDurationAndFormat() {
        val store = RecordedPhraseAudioStore(File(tempFolder.root, "sat"))
        val clip = makeTempClip("sample.m4a")

        val noConsent = store.saveRecording("ᱡᱚᱦᱟᱨ", clip, 1200L, consentConfirmed = false)
        assertTrue(noConsent.isFailure)
        assertEquals(0, store.count())

        val tooLong = store.saveRecording("ᱡᱚᱦᱟᱨ", clip, 20_000L, consentConfirmed = true)
        assertTrue(tooLong.isFailure)

        val badExt = store.saveRecording("ᱡᱚᱦᱟᱨ", clip, 1200L, consentConfirmed = true, extension = "exe")
        assertTrue(badExt.isFailure)

        val blankPhrase = store.saveRecording("   ", clip, 1200L, consentConfirmed = true)
        assertTrue(blankPhrase.isFailure)
    }

    @Test
    fun saveLookupReplacePersistDeleteAndClearAll() {
        val dir = File(tempFolder.root, "sat")
        val store1 = RecordedPhraseAudioStore(dir) { 1000L }
        val clip1 = makeTempClip("c1.m4a", 300)
        val clip2 = makeTempClip("c2.m4a", 450)

        val saved1 = store1.saveRecording("ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ᱾", clip1, 2100L, consentConfirmed = true).getOrThrow()
        assertEquals(1, store1.count())
        assertTrue(saved1.consentConfirmed)

        // Lookup ignores trailing Ol Chiki mucad punctuation
        assertNotNull(store1.findFile("ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ"))

        // Replace cleans up old clip file
        val oldFile = File(dir, saved1.fileName)
        val saved2 = store1.saveRecording("ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ", clip2, 2400L, consentConfirmed = true).getOrThrow()
        assertEquals(1, store1.count())
        assertFalse(oldFile.exists())
        assertEquals(450L, saved2.sizeBytes)

        // Fresh store instance sees persisted manifest
        val store2 = RecordedPhraseAudioStore(dir)
        assertEquals(1, store2.count())
        assertEquals(saved2.fileName, store2.findEntry("ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ")?.fileName)

        // Delete removes file and manifest entry
        assertTrue(store2.deleteRecording("ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ"))
        assertEquals(0, store2.count())
        assertNull(store2.findFile("ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ"))

        // Clear all works cleanly
        store2.saveRecording("ᱡᱚᱦᱟᱨ", makeTempClip("c3.m4a"), 900L, consentConfirmed = true)
        assertEquals(1, store2.clearAll())
        assertEquals(0, store2.count())
    }
}
