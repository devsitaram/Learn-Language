package com.learn.deutsch.features.conversation.quiz

import androidx.annotation.StringRes
import com.learn.deutsch.R
import kotlinx.serialization.Serializable
import kotlin.random.Random

/**
 * A German word for the Quiz: a noun with its [article], or a verb ([article] ""), its English
 * meaning and its picture: an emoji, a photo URL, or "" for none.
 */
@Serializable
data class Noun(val article: String = "", val word: String = "", val english: String = "", val urlOrEmoji: String = "") {
    val full get() = if (article.isBlank()) word else "$article $word"
}

/** Only for offline Built-in nouns: the first quiz, and whenever the AI can't give new ones (offline, error). */
val NOUNS = listOf(
    Noun("der", "Apfel", "apple", "🍎"), Noun("die", "Banane", "banana", "🍌"), Noun("das", "Brot", "bread", "🍞"),
    Noun("der", "Hund", "dog", "🐕"), Noun("die", "Katze", "cat", "🐈"), Noun("das", "Haus", "house", "🏠"),
    Noun("das", "Auto", "car", "🚗"), Noun("der", "Zug", "train", "🚆"), Noun("das", "Buch", "book", "📖"),
    Noun("die", "Sonne", "sun", "☀️"), Noun("der", "Mond", "moon", "🌙"), Noun("der", "Baum", "tree", "🌳"),
    Noun("die", "Blume", "flower", "🌸"), Noun("das", "Wasser", "water", "💧"), Noun("der", "Kaffee", "coffee", "☕"),
    Noun("die", "Milch", "milk", "🥛"), Noun("der", "Käse", "cheese", "🧀"), Noun("das", "Ei", "egg", "🥚"),
    Noun("die", "Uhr", "clock", "🕒"), Noun("der", "Schlüssel", "key", "🔑"), Noun("das", "Telefon", "phone", "📱"),
    Noun("die", "Tür", "door", "🚪"), Noun("der", "Stuhl", "chair", "🪑"), Noun("die", "Schule", "school", "🏫"),
    Noun("das", "Fahrrad", "bicycle", "🚲"), Noun("der", "Fisch", "fish", "🐟"), Noun("die", "Maus", "mouse", "🐭"),
    Noun("das", "Pferd", "horse", "🐎"), Noun("der", "Regen", "rain", "🌧️"), Noun("das", "Herz", "heart", "❤️"),
    Noun("die", "Tasche", "bag", "👜"), Noun("der", "Schuh", "shoe", "👟"), Noun("das", "Bett", "bed", "🛏️"),
)

/** Built-in German sentences and their English meaning for Sentence Builder, when the AI can't give new ones (offline, error). */
val SENTENCES = listOf(
    "Ich trinke jeden Morgen Kaffee." to "I drink coffee every morning.",
    "Wo ist der Bahnhof?" to "Where is the train station?",
    "Ich möchte ein Brot kaufen." to "I would like to buy a bread.",
    "Heute scheint die Sonne." to "Today the sun is shining.",
    "Mein Hund spielt im Garten." to "My dog is playing in the garden.",
    "Wir fahren morgen nach Berlin." to "We are going to Berlin tomorrow.",
    "Kannst du mir bitte helfen?" to "Can you help me, please?",
    "Das Buch liegt auf dem Tisch." to "The book is on the table.",
    "Ich lerne jeden Tag Deutsch." to "I learn German every day.",
    "Wie viel kostet das?" to "How much does that cost?",
    "Am Wochenende besuche ich meine Oma." to "At the weekend I visit my grandma.",
    "Der Zug kommt um acht Uhr." to "The train arrives at eight o'clock.",
)

enum class QuizType(@StringRes val labelRes: Int) {
    ARTICLE(R.string.quiz_article),
    PICTURE(R.string.quiz_picture),
    // The four exam skills: Hören, Lesen, Schreiben, Sprechen.
    LISTEN(R.string.quiz_listen),
    READ(R.string.quiz_read),
    WRITE(R.string.quiz_write),
    SAY(R.string.quiz_say),
    MATCH(R.string.quiz_match),
    SENTENCE(R.string.quiz_sentence),
}

/**
 * One question. [answer] is the right option or text; [reveal] is shown once answered, right or
 * wrong: the full solution, with the article and the meaning.
 */
sealed interface Round {
    val type: QuizType
    val answer: String
    val reveal: String

    /** The German words or sentences it asks, so later rounds can skip them. */
    val asked: List<String>

    /** Pick one of [options]. [spoken] is read aloud (Listen); [emoji] / [prompt] are shown. */
    data class Choice(
        override val type: QuizType,
        val prompt: String,
        val emoji: String,
        val spoken: String?,
        val options: List<String>,
        override val answer: String,
        override val reveal: String = answer,
        override val asked: List<String> = emptyList(),
    ) : Round

    /** Say it: type or say the German for [noun] (picture + English shown). Write: hear it, type it. */
    data class Say(val noun: Noun, override val type: QuizType = QuizType.SAY) : Round {
        override val answer get() = noun.full
        override val reveal get() = noun.solution
        override val asked get() = listOf(noun.word)
    }

    /** Tap each German word, then its English meaning. */
    data class Match(val pairs: List<Noun>, val english: List<String>) : Round {
        override val type get() = QuizType.MATCH
        override val answer get() = pairs.joinToString("\n") { "${it.full} = ${it.english}" } // one pair per line
        override val reveal get() = answer
        override val asked get() = pairs.map { it.word }
    }

    /** Tap the [words] in the right order to build [german]. */
    data class Sentence(val german: String, val english: String, val words: List<String>) : Round {
        override val type get() = QuizType.SENTENCE
        override val answer get() = german
        override val reveal get() = "$german – $english"
        override val asked get() = listOf(german)
    }
}

/** "der Apfel – apple": what the player sees after answering. */
val Noun.solution get() = if (english.isBlank()) full else "$full – $english"

/** German read aloud for the round (Listen, Write), or null. */
val Round.audio get() = when (this) {
    is Round.Choice -> spoken
    is Round.Say -> noun.full.takeIf { type == QuizType.WRITE }
    else -> null
}

const val ROUNDS_PER_QUIZ = 10

/** What makes the question itself (Der/Die/Das's answer alone is only der, die or das). */
val Round.key get() = if (this is Round.Choice) "$type $prompt $emoji $spoken $answer" else "$type $answer"

/** The round's picture: an emoji, a photo URL, or "" for none. */
val Round.picture get() = when (this) {
    is Round.Choice -> if (spoken == null) emoji else ""
    is Round.Say -> if (type == QuizType.WRITE) "" else noun.urlOrEmoji // Write: heard, not seen
    else -> ""
}

/**
 * A new random round of [type]. [nouns] (at least 4) and [sentences]: the AI's; the built-in
 * [NOUNS] / [SENTENCES] only when there are none (offline, AI error). Words and sentences in
 * [exclude] (asked before) are only used when no other is left.
 */
fun newRound(
    type: QuizType,
    random: Random = Random,
    nouns: List<Noun>? = null,
    sentences: List<Pair<String, String>>? = null,
    exclude: Set<String> = emptySet(),
): Round {
    val words = nouns.orEmpty().ifEmpty { NOUNS }
    val pool = sentences.orEmpty().ifEmpty { SENTENCES }
    // Der/Die/Das needs a noun and Picture a picture; the other quiz types take any word.
    val noun = when (type) {
        QuizType.ARTICLE -> words.filter { it.article.isNotBlank() }.ifEmpty { NOUNS }
        QuizType.PICTURE -> words.filter { it.urlOrEmoji.isNotBlank() }.ifEmpty { words }
        else -> words
    }.let { all -> all.filter { it.word !in exclude }.ifEmpty { all } }.random(random)
    fun others(n: Int) = (words - noun).shuffled(random).sortedBy { it.word in exclude }.take(n) // new ones first
    fun newSentence(pool: List<Pair<String, String>>) = pool.filter { it.first !in exclude }.ifEmpty { pool }.random(random)
    return when (type) {
        QuizType.ARTICLE -> Round.Choice(
            type, noun.word, noun.urlOrEmoji, null, listOf("der", "die", "das"), noun.article, noun.solution, listOf(noun.word),
        )
        QuizType.PICTURE -> Round.Choice(
            type, "", noun.urlOrEmoji, null, (others(3) + noun).shuffled(random).map { it.full }, noun.full, noun.solution,
            listOf(noun.word),
        )
        QuizType.LISTEN -> Round.Choice(
            type, "", "🔊", noun.full, (others(3) + noun).shuffled(random).map { it.english }, noun.english, noun.solution,
            listOf(noun.word),
        )
        QuizType.READ -> {
            // Read a German sentence, pick its meaning among the other sentences' meanings.
            val [german, english] = newSentence(pool)
            val options = (pool.filter { it.second != english }.shuffled(random).take(3).map { it.second } + english).shuffled(random)
            Round.Choice(type, german, "", null, options, english, "$german – $english", listOf(german))
        }
        QuizType.WRITE -> Round.Say(noun, type)
        QuizType.SAY -> Round.Say(noun)
        QuizType.MATCH -> {
            val pairs = (others(1) + noun).shuffled(random)
            Round.Match(pairs, pairs.map { it.english }.shuffled(random))
        }
        QuizType.SENTENCE -> {
            val [german, english] = newSentence(pool)
            val words = german.split(" ").filter(String::isNotBlank)
            // Shuffle until the order differs (every sentence has several different words).
            var shuffled = words.shuffled(random)
            while (shuffled == words) shuffled = words.shuffled(random)
            Round.Sentence(german, english, shuffled)
        }
    }
}

/**
 * A typed or spoken answer for [noun]: case, punctuation and the article are ignored, and the
 * article may be left out ("apfel", "Der Apfel." both count; "die Apfel" does not).
 */
fun isSaidCorrectly(input: String, noun: Noun): Boolean {
    val words = input.lowercase().replace(Regex("[^\\p{L} ]"), " ").split(" ").filter { it.isNotBlank() }
    return words == listOf(noun.word.lowercase()) || words == listOf(noun.article, noun.word.lowercase())
}
