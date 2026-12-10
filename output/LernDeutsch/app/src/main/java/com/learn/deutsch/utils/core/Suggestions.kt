package com.learn.deutsch.utils.core

/**
 * Example sentences shown as chips while a screen is empty. They are content in their own
 * language (not UI text), so they live here and are never translated.
 */
object Suggestions {
    /** AI Assistant: "how do I say …"; the target language comes from "Translate into". */
    val assistant = mapOf(
        Language.ENGLISH to "How do I say \"I am going to work\"?",
        Language.GERMAN to "Wie sagt man \"Ich habe Hunger\"?",
        Language.NEPALI to "\"म विद्यार्थी हुँ\" कसरी भनिन्छ?",
    )

    /** Talk with AI: conversation starters. */
    val chat = mapOf(
        Language.ENGLISH to "Hello! How are you?",
        Language.GERMAN to "Hallo! Wie geht es dir?",
        Language.NEPALI to "नमस्ते! तपाईंलाई कस्तो छ?",
    )

    /**
     * One sentence per picked language: the top dropdown's [first], then the mic's [second].
     * Both the same language = one sentence.
     */
    fun pick(samples: Map<Language, String>, first: Language, second: Language): List<String> =
        listOf(first, second).distinct().map(samples::getValue)
}
