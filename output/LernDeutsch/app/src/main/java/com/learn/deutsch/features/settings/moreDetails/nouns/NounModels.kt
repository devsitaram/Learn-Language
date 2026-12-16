package com.learn.deutsch.features.settings.moreDetails.nouns

import androidx.annotation.StringRes
import com.learn.deutsch.R
import kotlinx.serialization.Serializable
import kotlin.random.Random

/** A German noun with its gender: the built-in list (`assets/vocab/nouns.json`) or a saved Vocabulary card. */
@Serializable
data class LearnNoun(
    val article: String,
    val word: String,
    val plural: String = "",
    val en: String = "",
    val ne: String = "",
    val topic: String = "",
) {
    val full get() = "$article $word"
}

val ARTICLES = listOf("der", "die", "das")

/** Topic chips; `null` topic = all nouns. Names match `topic` in nouns.json. */
enum class NounTopic(@StringRes val label: Int) {
    FAMILY(R.string.nouns_topic_family), HOME(R.string.nouns_topic_home), FOOD(R.string.nouns_topic_food),
    CITY(R.string.nouns_topic_city), BODY(R.string.nouns_topic_body), CLOTHES(R.string.nouns_topic_clothes),
    SCHOOL(R.string.nouns_topic_school), TIME(R.string.nouns_topic_time), NATURE(R.string.nouns_topic_nature),
    VERBS(R.string.nouns_topic_verbs),
}

/** Seen words (no repeats until a round is done) and the score, saved in `nouns.json`. */
@Serializable
data class NounProgress(
    val seen: Set<String> = emptySet(),
    val correct: Int = 0,
    val wrong: Int = 0,
    /** Words answered wrong, so the learner can see what to practise. */
    val missed: Set<String> = emptySet(),
)

/**
 * A random noun from [pool] not in [seen]. Once every noun in [pool] was seen, a new round starts:
 * only this pool's words are cleared from [seen], so other topics keep their own round.
 * Returns the noun (null for an empty pool) and the updated seen set.
 */
fun nextNoun(pool: List<LearnNoun>, seen: Set<String>, random: Random = Random): Pair<LearnNoun?, Set<String>> {
    if (pool.isEmpty()) return null to seen
    val fresh = pool.filter { it.word !in seen }
    val [round, from] = if (fresh.isEmpty()) (seen - pool.map { it.word }.toSet()) to pool else seen to fresh
    val noun = from.random(random)
    return noun to round + noun.word
}

/** The gender rule shown after answering, or null when no simple ending rule applies. */
@StringRes
fun articleHint(noun: LearnNoun): Int? = when {
    noun.topic == NounTopic.VERBS.name -> R.string.nouns_hint_verb
    noun.word.endsWith("chen") || noun.word.endsWith("lein") -> R.string.nouns_hint_chen
    listOf("ung", "heit", "keit", "schaft", "ion", "tät").any { noun.word.endsWith(it) } -> R.string.nouns_hint_ung
    listOf("ismus", "ling").any { noun.word.endsWith(it) } -> R.string.nouns_hint_ling
    else -> null
}
