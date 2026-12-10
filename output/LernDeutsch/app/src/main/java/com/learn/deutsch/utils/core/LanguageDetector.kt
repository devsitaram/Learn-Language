package com.learn.deutsch.utils.core

/**
 * Lightweight source-language detection for the three supported languages. It only drives the
 * "looks like German – move it?" hint on the Translate screen, never the translation itself.
 *
 * The Devanagari script check is reliable; English vs German uses umlauts plus common words.
 * ponytail: stop-word heuristic, swap for ML Kit Language ID if more languages are added.
 */
object LanguageDetector {
    private val GERMAN_WORDS = setOf(
        "ich", "du", "er", "sie", "wir", "ihr", "und", "der", "die", "das", "ist", "nicht", "ein", "eine",
        "zu", "mit", "auf", "für", "von", "wie", "was", "wo", "bin", "bist", "sind", "möchte", "guten",
        "morgen", "danke", "bitte", "ja", "nein", "nach", "gehen", "haben", "habe", "es", "dir", "mir", "lernen",
    )
    private val ENGLISH_WORDS = setOf(
        "i", "you", "he", "she", "we", "they", "and", "the", "is", "are", "not", "a", "an", "to", "with",
        "on", "for", "of", "how", "what", "where", "am", "want", "good", "morning", "thank", "thanks",
        "please", "yes", "no", "go", "have", "it", "my", "your", "do", "learn", "this", "that",
    )

    /** Compiled once, because [detect] runs on every keystroke in the source field. */
    private val NON_LETTERS = Regex("[^\\p{L}]+")

    fun detect(text: String): Language? {
        val letters = text.filter { it.isLetter() }
        if (letters.isEmpty()) return null
        val devanagari = letters.count { it in 'ऀ'..'ॿ' }
        if (devanagari * 2 >= letters.length) return Language.NEPALI
        if (text.any { it in "äöüÄÖÜß" }) return Language.GERMAN
        val words = text.lowercase().split(NON_LETTERS).filter { it.isNotEmpty() }
        val de = words.count { it in GERMAN_WORDS }
        val en = words.count { it in ENGLISH_WORDS }
        return when {
            de > en -> Language.GERMAN
            en > de -> Language.ENGLISH
            else -> null
        }
    }
}
