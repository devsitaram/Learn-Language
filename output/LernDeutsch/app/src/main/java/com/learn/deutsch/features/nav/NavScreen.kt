package com.learn.deutsch.features.nav

import kotlinx.serialization.Serializable

/** Type-safe routes of [AppNavHost]. */
@Serializable
object Dashboard

@Serializable
object NewsArticles

/** [lesson]: open this lesson straight away (Home's "Continue learning"). */
@Serializable
data class Grammar(val lesson: String? = null)

@Serializable
object Nouns
