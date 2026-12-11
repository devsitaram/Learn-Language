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

/** Only for offline Built-in nouns: the first game, and whenever the AI can't give new ones (offline, error). */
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

enum class GameType(@StringRes val labelRes: Int) {
    ARTICLE(R.string.game_article),
    PICTURE(R.string.game_picture),
    LISTEN(R.string.game_listen),
    SAY(R.string.game_say),
    MATCH(R.string.game_match),
    SENTENCE(R.string.game_sentence),
}

/** One question. [answer] is the text shown when the player gets it wrong. */
sealed interface Round {
    val type: GameType
    val answer: String

    /** Pick one of [options]. [spoken] is read aloud (Listen); [emoji] / [prompt] are shown. */
    data class Choice(
        override val type: GameType,
        val prompt: String,
        val emoji: String,
        val spoken: String?,
        val options: List<String>,
        override val answer: String,
    ) : Round

    /** Type or say the German word for [noun] (picture + English shown). */
    data class Say(val noun: Noun) : Round {
        override val type get() = GameType.SAY
        override val answer get() = noun.full
    }

    /** Tap each German word, then its English meaning. */
    data class Match(val pairs: List<Noun>, val english: List<String>) : Round {
        override val type get() = GameType.MATCH
        override val answer get() = pairs.joinToString(", ") { "${it.word} = ${it.english}" }
    }

    /** Tap the [words] in the right order to build [german]. */
    data class Sentence(val german: String, val english: String, val words: List<String>) : Round {
        override val type get() = GameType.SENTENCE
        override val answer get() = german
    }
}

const val ROUNDS_PER_GAME = 10

/** What makes the question itself (Der/Die/Das's answer alone is only der, die or das). */
val Round.key get() = if (this is Round.Choice) "$type $prompt $emoji $spoken $answer" else "$type $answer"

/** The round's picture: an emoji, a photo URL, or "" for none. */
val Round.picture get() = when (this) {
    is Round.Choice -> if (spoken == null) emoji else ""
    is Round.Say -> noun.urlOrEmoji
    else -> ""
}

/** A new random round of [type], using words from [nouns] (at least 4). */
fun newRound(
    type: GameType,
    random: Random = Random,
    nouns: List<Noun> = NOUNS,
    sentences: List<Pair<String, String>> = SENTENCES,
): Round {
    // Der/Die/Das needs a noun and Picture a picture; the other games take any word.
    val noun = when (type) {
        GameType.ARTICLE -> nouns.filter { it.article.isNotBlank() }.ifEmpty { NOUNS }
        GameType.PICTURE -> nouns.filter { it.urlOrEmoji.isNotBlank() }.ifEmpty { nouns }
        else -> nouns
    }.random(random)
    fun others(n: Int) = (nouns - noun).shuffled(random).take(n)
    return when (type) {
        GameType.ARTICLE -> Round.Choice(type, noun.word, noun.urlOrEmoji, null, listOf("der", "die", "das"), noun.article)
        GameType.PICTURE -> Round.Choice(
            type, "", noun.urlOrEmoji, null, (others(3) + noun).shuffled(random).map { it.full }, noun.full,
        )
        GameType.LISTEN -> Round.Choice(
            type, "", "🔊", noun.full, (others(3) + noun).shuffled(random).map { it.english }, noun.english,
        )
        GameType.SAY -> Round.Say(noun)
        GameType.MATCH -> {
            val pairs = (others(3) + noun).shuffled(random)
            Round.Match(pairs, pairs.map { it.english }.shuffled(random))
        }
        GameType.SENTENCE -> {
            val [german, english] = sentences.random(random)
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
