package org.tribetalk.core.translation

import java.text.Normalizer

/**
 * Unicode, script, whitespace, and punctuation normalization utilities for
 * Devanagari (Hindi) and Ol Chiki (Santali).
 *
 * Preserves Ol Chiki characters (U+1C50..U+1C7F), Devanagari characters
 * (U+0900..U+097F), and numerals intact.
 */
object TextNormalizer {

    val DEVANAGARI_RANGE = '\u0900'..'\u097F'
    val OL_CHIKI_RANGE = '\u1C50'..'\u1C7F'
    val DEVANAGARI_DIGITS = '०'..'९'
    val OL_CHIKI_DIGITS = '᱐'..'᱙'

    private val ZERO_WIDTH_REGEX = Regex("[\\u200B-\\u200F\\uFEFF]")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val TRAILING_PUNCT_REGEX = Regex("[।᱾᱿.,?!;:]+$")
    private val EDGE_PUNCT_REGEX = Regex("^[।᱾᱿.,?!;:\"'()\\[\\]{}]+|[।᱾᱿.,?!;:\"'()\\[\\]{}]+$")
    private val REPEATED_PUNCT_REGEX = Regex("([?!।᱾])\\1+")

    /**
     * Normalizes input text for display and downstream translation:
     * - Applies Unicode NFC composition.
     * - Removes invisible zero-width characters.
     * - Collapses consecutive whitespace into a single space.
     * - Collapses repeated terminal punctuation (e.g. "??" -> "?").
     */
    fun normalize(input: String): String {
        if (input.isEmpty()) return ""
        val nfc = Normalizer.normalize(input, Normalizer.Form.NFC)
        val noZeroWidth = ZERO_WIDTH_REGEX.replace(nfc, "")
        val collapsedSpaces = MULTI_SPACE_REGEX.replace(noZeroWidth.trim(), " ")
        return REPEATED_PUNCT_REGEX.replace(collapsedSpaces, "$1")
    }

    /**
     * Normalizes text into a deterministic lookup key by applying [normalize]
     * and stripping sentence-ending punctuation and outer whitespace.
     * Does NOT erase Ol Chiki Phaarkaa (`ᱼ`) or internal word hyphens.
     */
    fun normalizeKey(input: String): String {
        val norm = normalize(input)
        return TRAILING_PUNCT_REGEX.replace(norm, "").trim().lowercase()
    }

    /**
     * Strips leading/trailing punctuation from a single whitespace-delimited token.
     */
    fun stripEdgePunctuation(token: String): String =
        EDGE_PUNCT_REGEX.replace(token, "")

    /**
     * Extracts trailing punctuation from a token so it can be preserved in output.
     */
    fun extractTrailingPunctuation(token: String): String {
        val match = TRAILING_PUNCT_REGEX.find(token)
        return match?.value ?: ""
    }

    fun containsDevanagari(text: String): Boolean =
        text.any { it in DEVANAGARI_RANGE }

    fun containsOlChiki(text: String): Boolean =
        text.any { it in OL_CHIKI_RANGE }

    fun containsLatinLetter(text: String): Boolean =
        text.any { (it in 'a'..'z') || (it in 'A'..'Z') }

    fun isMixedScript(text: String): Boolean {
        val scripts = listOf(
            containsDevanagari(text),
            containsOlChiki(text),
            containsLatinLetter(text)
        ).count { it }
        return scripts >= 2
    }

    fun isPureNumeral(token: String): Boolean {
        val stripped = stripEdgePunctuation(token)
        if (stripped.isEmpty()) return false
        return stripped.all { it in '0'..'9' || it in DEVANAGARI_DIGITS || it in OL_CHIKI_DIGITS }
    }

    /**
     * Flags Santali text containing an ASCII hyphen (`-`) between letters,
     * which may be a stand-in for Ol Chiki Phaarkaa (`ᱼ`) and needs native review.
     */
    fun hasSuspiciousAsciiHyphenInSantali(text: String): Boolean {
        if (!containsOlChiki(text)) return false
        return Regex("[\\u1C50-\\u1C7F]-[\\u1C50-\\u1C7F]").containsMatchIn(text)
    }

    /**
     * Maps terminal punctuation for the target script while preserving `?` and `!`.
     */
    fun mapPunctuation(rawPunct: String, targetLanguage: Language): String {
        if (rawPunct.isEmpty()) return ""
        return when {
            rawPunct.contains('?') -> "?"
            rawPunct.contains('!') -> "!"
            rawPunct.contains('।') || rawPunct.contains('᱾') || rawPunct.contains('.') ->
                if (targetLanguage == Language.SANTALI) "᱾" else "।"
            rawPunct.contains(',') -> ","
            else -> ""
        }
    }
}
