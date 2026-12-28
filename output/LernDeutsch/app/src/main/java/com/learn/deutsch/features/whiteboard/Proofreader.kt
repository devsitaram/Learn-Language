package com.learn.deutsch.features.whiteboard

import com.learn.deutsch.ai.AiAssistant
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * German proofreading for the Whiteboard. The text is split into sentences; each new or changed
 * sentence goes to the AI (several per request, with the whole text as context), unchanged ones
 * come from the cache. Every AI answer is validated: a "mistake" whose words aren't in the
 * sentence, or one in a sentence the AI itself left unchanged, is dropped (no invented errors).
 * The app's own high-precision rules (sentence start, end punctuation, proper nouns, doubled
 * punctuation) fill in what the AI missed and still work when the AI can't be reached.
 * Handwriting recognition is separate ([InkRecognizer]); this only sees text.
 */
@Singleton
class Proofreader(
    private val ai: suspend (sentences: List<String>, context: String, level: String) -> List<SentenceCheck>,
) {
    @Inject constructor(assistant: AiAssistant) : this(assistant::proofread)

    /** "level|sentence" → validated check; only AI-checked sentences are kept (basic ones are retried). */
    private val cache = object : LinkedHashMap<String, SentenceCheck>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SentenceCheck>?) = size > 300
    }

    /** Sentences sent to the AI so far (tests check that nothing is asked twice). */
    var requests = 0
        private set

    /** The check of [text]; [error] is set when the AI failed and only the app's rules ran for some sentences. */
    data class Result(val check: WritingCheck, val error: Exception?)

    suspend fun check(text: String, level: String): Result {
        val segments = splitSentences(text)
        val todo = segments.map { it.text }.distinct().filter { key(level, it) !in cache }
        var error: Exception? = null
        try {
            for (chunk in todo.chunked(BATCH)) {
                requests += chunk.size
                val replies = ai(chunk, text.take(CONTEXT_CHARS), level)
                chunk.forEachIndexed { i, s -> cache[key(level, s)] = validateSentence(s, replies[i]) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e // sentences checked before the failure stay cached
        }
        var basic = false
        val checks = segments.map { seg ->
            seg to (cache[key(level, seg.text)] ?: validateSentence(seg.text, null).also { basic = true })
        }
        val mistakes = checks.flatMap { [seg, c] -> c.mistakes.map { it.copy(start = seg.start + it.start) } }
        val check = WritingCheck(
            corrected = applyAll(text, mistakes.filterNot { it.optional }),
            mistakes = mistakes,
            english = checks.map { it.second.english }.filter { it.isNotBlank() }.joinToString(" "),
            basic = basic,
        )
        return Result(check, error)
    }

    private fun key(level: String, sentence: String) = "$level|$sentence"

    private companion object {
        /** Sentences per AI request: small enough for a reliable JSON answer, few enough requests. */
        const val BATCH = 8
        const val CONTEXT_CHARS = 2000
    }
}

/** A sentence of the text and where it starts. */
data class Segment(val start: Int, val text: String)

private val ABBREVIATIONS = setOf(
    "z.b", "d.h", "u.a", "usw", "bzw", "dr", "nr", "ca", "evtl", "ggf", "inkl", "str", "hr", "fr", "prof", "vgl", "bspw", "etc",
)

private val MONTHS = listOf(
    "Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August", "September", "Oktober", "November", "Dezember",
)
private val WEEKDAYS = listOf("Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag", "Sonntag", "Sonnabend")

/**
 * Names that are always written with a capital letter and are never an ordinary lowercase German word
 * (so "essen" or "halle" aren't here). ponytail: a short list; the AI handles every other name.
 */
private val PROPER_NOUNS = (MONTHS + WEEKDAYS + listOf(
    "Deutschland", "Österreich", "Schweiz", "Nepal", "Indien", "England", "Amerika", "Europa", "Asien", "Afrika",
    "Frankreich", "Spanien", "Italien", "Polen", "China", "Japan", "Türkei", "Kanada", "Australien",
    "Berlin", "Hamburg", "München", "Köln", "Frankfurt", "Stuttgart", "Düsseldorf", "Leipzig", "Dresden", "Hannover",
    "Bremen", "Nürnberg", "Wien", "Zürich", "Salzburg", "Kathmandu", "Pokhara", "London", "Paris", "Rom",
)).associateBy { it.lowercase() }

private val W_WORDS = setOf(
    "wer", "wen", "wem", "wessen", "was", "wann", "wo", "wie", "warum", "wieso", "weshalb", "weswegen", "woher", "wohin",
    "welche", "welcher", "welches", "welchen", "welchem", "womit", "wofür", "worüber", "wozu", "wovon", "woran", "worauf",
)

private const val END_MARKS = ".!?…"
private val CLOSING = setOf('"', '“', '”', '»', '«', '\'', ')', ':', ';')

/**
 * The sentences of [text]: they end at . ! ? … followed by a space (or the end), or at a line break.
 * "z.B.", "usw." and ordinals like "am 3. Mai" don't end a sentence. The unfinished last one counts too.
 */
fun splitSentences(text: String): List<Segment> {
    val out = mutableListOf<Segment>()
    fun add(from: Int, to: Int) {
        var s = from
        var e = to
        while (s < e && text[s].isWhitespace()) s++
        while (e > s && text[e - 1].isWhitespace()) e--
        if (e > s) out += Segment(s, text.substring(s, e))
    }
    var start = 0
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (c == '\n') {
            add(start, i); start = i + 1; i++; continue
        }
        if (c in END_MARKS) {
            var j = i
            while (j < text.length && (text[j] in END_MARKS || text[j] in CLOSING)) j++
            val atBoundary = j >= text.length || text[j].isWhitespace()
            // "Das ist… interessant": an ellipsis before a lowercase word is a pause, not an end.
            val run = text.substring(i, j)
            val pause = (run.startsWith("...") || run.startsWith("…")) &&
                Regex("\\p{L}").find(text, j)?.value?.first()?.isLowerCase() == true
            if (atBoundary && !pause && !(c == '.' && j == i + 1 && notASentenceEnd(text, start, i))) {
                add(start, j); start = j
            }
            i = j
            continue
        }
        i++
    }
    add(start, text.length)
    return out
}

/** The "." at [dot] belongs to an abbreviation ("z.B.") or an ordinal before a month or lowercase word ("am 3. Mai"). */
private fun notASentenceEnd(text: String, from: Int, dot: Int): Boolean {
    var s = dot
    while (s > from && !text[s - 1].isWhitespace()) s--
    val token = text.substring(s, dot).lowercase()
    if (token in ABBREVIATIONS) return true
    if (token.isNotEmpty() && token.all { it.isDigit() }) {
        val next = Regex("\\p{L}+").find(text, dot + 1)?.value ?: return false
        return next.first().isLowerCase() || next in MONTHS
    }
    return false
}

private data class Word(val start: Int, val text: String)

private fun mistake(
    original: String, corrected: String, start: Int, category: String, topic: String,
    rule: String, explanation: String, nepali: String, example: String,
) = WritingMistake(
    original = original, corrected = corrected, category = category, topic = topic, rule = rule,
    explanation = explanation, nepali = nepali, examples = listOf(example), start = start,
)

private fun capitalized(w: String) = w.replaceFirstChar { it.uppercaseChar() }

/**
 * The app's own German rules for one sentence, all with near-certain results: capital letter at the
 * start, capitalized names/weekdays/months from a fixed list, a full stop or question mark at the end,
 * no doubled punctuation, no space before punctuation. [Segment.start]-relative positions.
 */
fun ruleMistakes(sentence: String): List<WritingMistake> {
    val words = Regex("\\p{L}+").findAll(sentence).map { Word(it.range.first, it.value) }.toList()
    if (words.isEmpty()) return emptyList()
    val out = mutableListOf<WritingMistake>()
    val first = words.first()
    val last = words.last()
    val trimmed = sentence.trimEnd()
    val tail = trimmed.substring(last.start + last.text.length)
    val needsEnd = tail.none { it in END_MARKS } && tail.isBlank()
    val question = first.text.lowercase() in W_WORDS

    fun fixedCase(w: Word): String? = when {
        w === first && w.text.first().isLowerCase() -> capitalized(w.text)
        w !== first && w.text == w.text.lowercase() && w.text in PROPER_NOUNS -> PROPER_NOUNS.getValue(w.text)
        else -> null
    }

    for (w in words) {
        if (needsEnd && w === last) continue // the end rule fixes its case too
        val fixed = fixedCase(w) ?: continue
        out += if (w === first) {
            mistake(
                w.text, fixed, w.start, "capitalization", "capitalization", "Großschreibung am Satzanfang",
                "A German sentence always starts with a capital letter.",
                "जर्मन वाक्य सधैं ठूलो अक्षर (capital letter) बाट सुरु हुन्छ।", "Ich wohne in Berlin.",
            )
        } else {
            mistake(
                w.text, fixed, w.start, "capitalization", "capitalization",
                "Eigennamen, Wochentage und Monate werden großgeschrieben",
                "Names of cities and countries, weekdays and months start with a capital letter in German.",
                "जर्मनमा सहर, देश, हप्ताका दिन र महिनाका नाम ठूलो अक्षरबाट लेखिन्छ।", "Am Montag fahre ich nach Wien.",
            )
        }
    }
    if (needsEnd && (words.size > 1 || question)) { // one lone word ("Danke") may be a title or greeting
        val mark = if (question) "?" else "."
        out += if (question) {
            mistake(
                last.text, (fixedCase(last) ?: last.text) + mark, last.start, "punctuation", "punctuation",
                "Fragezeichen am Ende einer Frage",
                "A question with a question word (wer, was, wie, wo …) ends with a question mark.",
                "प्रश्नवाचक शब्द (wer, was, wie, wo …) भएको प्रश्न प्रश्नचिह्न (?) ले अन्त्य हुन्छ।", "Wie geht es dir?",
            )
        } else {
            mistake(
                last.text, (fixedCase(last) ?: last.text) + mark, last.start, "punctuation", "punctuation",
                "Punkt am Satzende",
                "A statement ends with a full stop.",
                "सामान्य वाक्य पूर्णविराम (.) ले अन्त्य हुन्छ।", "Ich lerne Deutsch.",
            )
        }
    }
    Regex("([!?,;:])\\1+|(?<!\\.)\\.{2}(?!\\.)|\\.{4,}").findAll(sentence).forEach { m ->
        if (m.value == "...") return@forEach
        out += mistake(
            m.value, m.value.take(1), m.range.first, "punctuation", "punctuation", "Keine doppelten Satzzeichen",
            "Use one punctuation mark, not several.", "एउटै विराम चिह्न एक पटक मात्र प्रयोग गर्नुहोस्।", "Das ist toll!",
        )
    }
    Regex(" +[,.!?;:]").findAll(sentence).forEach { m ->
        out += mistake(
            m.value, m.value.trim(), m.range.first, "punctuation", "punctuation", "Kein Leerzeichen vor Satzzeichen",
            "There is no space before a punctuation mark.", "विराम चिह्नअघि खाली ठाउँ (space) राखिँदैन।", "Ja, gern.",
        )
    }
    return withoutOverlaps(out)
}

/**
 * Makes the AI's answer for [sentence] safe to show: each mistake must name words that are really
 * in the sentence (its position is found here); a sentence the AI returned unchanged has no real
 * mistakes; overlapping ones are dropped. The app's rules add what the AI missed. [reply] null:
 * the AI couldn't be asked, rules only. The corrected sentence is rebuilt from the kept mistakes,
 * so it always matches them ("Accept all" = accepting each).
 */
fun validateSentence(sentence: String, reply: SentenceCheck?): SentenceCheck {
    val unchanged = reply != null && reply.corrected.trim() == sentence.trim()
    val fromAi = reply?.mistakes.orEmpty().mapNotNull { m ->
        if (m.original.isBlank() || m.original == m.corrected) return@mapNotNull null
        if (unchanged && !m.optional) return@mapNotNull null
        val at = sentence.indexOf(m.original).takeIf { it >= 0 } ?: return@mapNotNull null
        m.copy(
            start = at,
            category = m.category.lowercase().trim().takeIf { it in MISTAKE_CATEGORIES } ?: "grammar",
            confidence = m.confidence.lowercase().trim().takeIf { it in setOf("high", "medium", "low") } ?: "medium",
            topic = m.topic.lowercase().trim().takeIf { it in GRAMMAR_TOPICS } ?: m.category.lowercase().trim(),
            examples = m.examples.filter { it.isNotBlank() }.take(3),
            options = m.options.map { it.trim() }.filter { it.isNotEmpty() && it != m.corrected && it != m.original }.distinct().take(2),
        )
    }
    val mistakes = withoutOverlaps(fromAi + ruleMistakes(sentence)).sortedBy { it.start }
    return SentenceCheck(
        corrected = applyAll(sentence, mistakes.filterNot { it.optional }),
        english = reply?.english.orEmpty(),
        mistakes = mistakes,
    )
}

/** Keeps the earlier-listed mistake when two cover the same characters. */
private fun withoutOverlaps(mistakes: List<WritingMistake>): List<WritingMistake> {
    val kept = mutableListOf<WritingMistake>()
    for (m in mistakes) {
        val end = m.start + m.original.length
        if (kept.none { k -> m.start < k.start + k.original.length && k.start < end }) kept += m
    }
    return kept
}

/** [text] with every mistake replaced at its position (from the end, so positions stay right). */
fun applyAll(text: String, mistakes: List<WritingMistake>): String =
    mistakes.sortedByDescending { it.start }.fold(text) { t, m ->
        if (m.start >= 0 && t.regionMatches(m.start, m.original, 0, m.original.length)) {
            t.replaceRange(m.start, m.start + m.original.length, m.corrected)
        } else t
    }
