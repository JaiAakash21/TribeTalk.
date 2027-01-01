package org.tribetalk.core.translation

import org.junit.Assert.*
import org.junit.Test

class TextNormalizerTest {

    @Test
    fun normalizeCollapsesWhitespaceAndZeroWidthChars() {
        val raw = "  नमस्ते\u200B   आप   कैसे   हैं??  "
        assertEquals("नमस्ते आप कैसे हैं?", TextNormalizer.normalize(raw))
    }

    @Test
    fun normalizePreservesOlChikiAndDevanagari() {
        val olChiki = "ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ᱾"
        assertEquals(olChiki, TextNormalizer.normalize(olChiki))
        assertTrue(TextNormalizer.containsOlChiki(olChiki))
        assertFalse(TextNormalizer.containsDevanagari(olChiki))

        val hindi = "किताब निकालो।"
        assertEquals(hindi, TextNormalizer.normalize(hindi))
        assertTrue(TextNormalizer.containsDevanagari(hindi))
        assertFalse(TextNormalizer.containsOlChiki(hindi))
    }

    @Test
    fun normalizeKeyStripsTerminalPunctuationButKeepsInternalHyphen() {
        assertEquals("किताब निकालो", TextNormalizer.normalizeKey("किताब निकालो।"))
        assertEquals("ᱫᱮᱞᱟ ᱵᱚᱱ ᱯᱟᱲᱦᱟᱣ-ᱟ", TextNormalizer.normalizeKey("ᱫᱮᱞᱟ ᱵᱚᱱ ᱯᱟᱲᱦᱟᱣ-ᱟ᱾"))
    }

    @Test
    fun detectsSuspiciousAsciiHyphenInSantali() {
        assertTrue(TextNormalizer.hasSuspiciousAsciiHyphenInSantali("ᱫᱮᱞᱟ ᱵᱚᱱ ᱯᱟᱲᱦᱟᱣ-ᱟ"))
        assertFalse(TextNormalizer.hasSuspiciousAsciiHyphenInSantali("ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ᱾"))
        assertFalse(TextNormalizer.hasSuspiciousAsciiHyphenInSantali("well-known"))
    }

    @Test
    fun detectsMixedScriptsAndNumerals() {
        assertTrue(TextNormalizer.isMixedScript("नमस्ते hello"))
        assertTrue(TextNormalizer.isMixedScript("किताब ᱯᱩᱛᱷᱤ"))
        assertFalse(TextNormalizer.isMixedScript("किताब निकालो"))
        assertTrue(TextNormalizer.isPureNumeral("42"))
        assertTrue(TextNormalizer.isPureNumeral("१२३"))
        assertTrue(TextNormalizer.isPureNumeral("᱑᱒᱓"))
        assertFalse(TextNormalizer.isPureNumeral("किताब"))
    }

    @Test
    fun mapsPunctuationToTargetScript() {
        assertEquals("᱾", TextNormalizer.mapPunctuation("।", Language.SANTALI))
        assertEquals("।", TextNormalizer.mapPunctuation("᱾", Language.HINDI))
        assertEquals("?", TextNormalizer.mapPunctuation("?", Language.SANTALI))
        assertEquals("!", TextNormalizer.mapPunctuation("!", Language.HINDI))
    }
}
