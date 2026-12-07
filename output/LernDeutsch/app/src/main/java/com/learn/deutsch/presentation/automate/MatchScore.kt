package com.learn.deutsch.presentation.automate

import androidx.annotation.StringRes
import com.learn.deutsch.R
import java.text.Normalizer

/**
 * How closely [heard] (what speech recognition understood, or what was typed) matches [expected],
 * 0–100. This is an estimate, not a pronunciation assessment: Android's speech recognizer gives
 * words, not phonemes. Letters are compared by edit distance after ignoring case, accents and
 * punctuation (German "ß" counts as "ss"); the best-matching single word or the whole answer counts,
 * so "äh, Hund" still matches "Hund".
 */
internal fun matchScore(expected: String, heard: String): Int {
    val target = simplify(expected)
    if (target.isEmpty()) return 0
    val words = heard.split(Regex("\\s+")).map(::simplify).filter { it.isNotEmpty() }
    val candidates = words + simplify(heard)
    return candidates.maxOfOrNull { similarity(target, it) } ?: 0
}

/** The four result bands, best first, with a short tip for each. */
internal enum class MatchRating(val min: Int, @StringRes val label: Int, @StringRes val feedback: Int) {
    EXCELLENT(90, R.string.automate_excellent, R.string.automate_fb_excellent),
    GOOD(75, R.string.automate_good, R.string.automate_fb_good),
    NEEDS_PRACTICE(50, R.string.automate_needs_practice, R.string.automate_fb_needs_practice),
    TRY_AGAIN(0, R.string.automate_try_again, R.string.automate_fb_try_again);

    companion object {
        fun of(score: Int) = entries.first { score >= it.min }
    }
}

private fun simplify(s: String): String =
    Normalizer.normalize(s.lowercase().replace("ß", "ss"), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "") // accents and umlaut dots
        .filter { it.isLetterOrDigit() }

private fun similarity(a: String, b: String): Int {
    if (b.isEmpty()) return 0
    val distance = levenshtein(a, b)
    return (100 * (1 - distance.toDouble() / maxOf(a.length, b.length))).toInt().coerceIn(0, 100)
}

private fun levenshtein(a: String, b: String): Int {
    var prev = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val cur = IntArray(b.length + 1)
        cur[0] = i
        for (j in 1..b.length) {
            cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        }
        prev = cur
    }
    return prev[b.length]
}
