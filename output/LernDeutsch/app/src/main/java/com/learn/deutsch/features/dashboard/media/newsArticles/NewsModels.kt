package com.learn.deutsch.features.dashboard.media.newsArticles

import androidx.annotation.StringRes
import com.learn.deutsch.R
import com.learn.deutsch.features.dashboard.media.newsArticles.NewsCategory.*
import com.learn.deutsch.utils.core.Language
import kotlinx.serialization.Serializable
import org.w3c.dom.Element
import java.io.InputStream
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.random.Random

/** One headline from a publisher's RSS feed: only what the publisher syndicates, nothing made up. */
@Serializable
data class Article(
    val url: String,
    val title: String,
    val description: String,
    val image: String = "",
    val source: String,
    /** Epoch ms; 0 when the feed gave no date. */
    val published: Long = 0,
    val language: Language,
    val country: Country,
    val categories: Set<NewsCategory> = emptySet(),
)

@Serializable
enum class Country(@StringRes val label: Int, val keywords: String) {
    GERMANY(R.string.news_country_de, "germany deutschland"),
    NEPAL(R.string.news_country_np, "nepal"),
    UK(R.string.news_country_uk, "uk united kingdom britain grossbritannien"),
    US(R.string.news_country_us, "usa united states america"),
    WORLDWIDE(R.string.news_country_world, "world welt international"),
}

/** [SAVED] and [HISTORY] are the user's own lists, not feeds. */
@Serializable
enum class NewsCategory(@StringRes val label: Int, val keywords: String) {
    GERMANY(R.string.news_cat_germany, "Germany deutschland inland"),
    SAVED(R.string.news_saved, ""),
    HISTORY(R.string.news_history, ""),
    TOP(R.string.news_cat_top, "top news nachrichten"),
    WORLD(R.string.news_cat_world, "world welt ausland"),
    POLITICS(R.string.news_cat_politics, "politics politik"),
    TECHNOLOGY(R.string.news_cat_technology, "technology technik tech"),
    SCIENCE(R.string.news_cat_science, "science wissenschaft wissen"),
    BUSINESS(R.string.news_cat_business, "business wirtschaft"),
    ECONOMY(R.string.news_cat_economy, "economy wirtschaft konjunktur"),
    SPORTS(R.string.news_cat_sports, "sports sport"),
    HEALTH(R.string.news_cat_health, "health gesundheit"),
    EDUCATION(R.string.news_cat_education, "education bildung schule"),
    ENTERTAINMENT(R.string.news_cat_entertainment, "entertainment unterhaltung"),
    ENVIRONMENT(R.string.news_cat_environment, "environment umwelt klima climate"),
    CULTURE(R.string.news_cat_culture, "culture kultur arts"),
    NEPAL(R.string.news_cat_nepal, "nepal"),
}

data class Feed(
    val url: String,
    val source: String,
    val language: Language,
    val country: Country,
    val categories: Set<NewsCategory>,
)

private fun feed(url: String, source: String, language: Language, country: Country, vararg c: NewsCategory) =
    Feed(url, source, language, country, c.toSet())

private val DE = Language.GERMAN
private val EN = Language.ENGLISH
private val NE = Language.NEPALI

/**
 * Public RSS feeds of the publishers, each checked to return items (Dec 2026). Reuters and AP
 * no longer publish RSS; Google News RSS is for personal feed readers only, so neither is used.
 */
val FEEDS: List<Feed> = listOf(
        feed("https://www.tagesschau.de/xml/rss2/", "tagesschau", DE, Country.GERMANY, TOP, GERMANY),
        feed("https://www.tagesschau.de/inland/index~rss2.xml", "tagesschau", DE, Country.GERMANY, GERMANY, POLITICS),
        feed("https://www.tagesschau.de/ausland/index~rss2.xml", "tagesschau", DE, Country.WORLDWIDE, WORLD),
        feed("https://www.tagesschau.de/wirtschaft/index~rss2.xml", "tagesschau", DE, Country.GERMANY, BUSINESS, ECONOMY),
        feed("https://www.tagesschau.de/wissen/index~rss2.xml", "tagesschau", DE, Country.GERMANY, SCIENCE),
        feed("https://www.tagesschau.de/wissen/klima/index~rss2.xml", "tagesschau", DE, Country.GERMANY, ENVIRONMENT),
        feed("https://www.tagesschau.de/wissen/gesundheit/index~rss2.xml", "tagesschau", DE, Country.GERMANY, HEALTH),
        feed("https://www.tagesschau.de/wissen/technologie/index~rss2.xml", "tagesschau", DE, Country.GERMANY, TECHNOLOGY),
        feed("https://www.zdf.de/rss/zdf/nachrichten", "ZDFheute", DE, Country.GERMANY, TOP, GERMANY),
        feed("https://www.sportschau.de/index~rss2.xml", "sportschau", DE, Country.GERMANY, SPORTS),
        feed("https://rss.dw.com/rdf/rss-de-all", "DW", DE, Country.WORLDWIDE, TOP, WORLD),
        feed("https://www.spiegel.de/schlagzeilen/index.rss", "DER SPIEGEL", DE, Country.GERMANY, TOP),
        feed("https://www.spiegel.de/politik/index.rss", "DER SPIEGEL", DE, Country.GERMANY, POLITICS),
        feed("https://www.spiegel.de/wirtschaft/index.rss", "DER SPIEGEL", DE, Country.GERMANY, BUSINESS, ECONOMY),
        feed("https://www.spiegel.de/netzwelt/index.rss", "DER SPIEGEL", DE, Country.GERMANY, TECHNOLOGY),
        feed("https://www.spiegel.de/wissenschaft/index.rss", "DER SPIEGEL", DE, Country.GERMANY, SCIENCE, ENVIRONMENT),
        feed("https://www.spiegel.de/gesundheit/index.rss", "DER SPIEGEL", DE, Country.GERMANY, HEALTH),
        feed("https://www.spiegel.de/kultur/index.rss", "DER SPIEGEL", DE, Country.GERMANY, CULTURE, ENTERTAINMENT),
        feed("https://www.spiegel.de/sport/index.rss", "DER SPIEGEL", DE, Country.GERMANY, SPORTS),
        feed("https://rss.golem.de/rss.php?feed=RSS2.0", "Golem.de", DE, Country.GERMANY, TECHNOLOGY),
        feed("https://rss.dw.com/rdf/rss-en-all", "DW", EN, Country.WORLDWIDE, TOP, WORLD),
        feed("https://rss.dw.com/rdf/rss-en-world", "DW", EN, Country.WORLDWIDE, WORLD),
        feed("https://rss.dw.com/rdf/rss-en-ger", "DW", EN, Country.GERMANY, GERMANY),
        feed("https://rss.dw.com/rdf/rss-en-bus", "DW", EN, Country.WORLDWIDE, BUSINESS, ECONOMY),
        feed("https://rss.dw.com/rdf/rss-en-cul", "DW", EN, Country.WORLDWIDE, CULTURE),
        feed("https://rss.dw.com/rdf/rss-en-environment", "DW", EN, Country.WORLDWIDE, ENVIRONMENT),
        feed("https://feeds.bbci.co.uk/news/rss.xml", "BBC News", EN, Country.UK, TOP),
        feed("https://feeds.bbci.co.uk/news/world/rss.xml", "BBC News", EN, Country.WORLDWIDE, WORLD),
        feed("https://feeds.bbci.co.uk/news/politics/rss.xml", "BBC News", EN, Country.UK, POLITICS),
        feed("https://feeds.bbci.co.uk/news/technology/rss.xml", "BBC News", EN, Country.UK, TECHNOLOGY),
        feed("https://feeds.bbci.co.uk/news/science_and_environment/rss.xml", "BBC News", EN, Country.UK, SCIENCE, ENVIRONMENT),
        feed("https://feeds.bbci.co.uk/news/business/rss.xml", "BBC News", EN, Country.UK, BUSINESS, ECONOMY),
        feed("https://feeds.bbci.co.uk/news/health/rss.xml", "BBC News", EN, Country.UK, HEALTH),
        feed("https://feeds.bbci.co.uk/news/education/rss.xml", "BBC News", EN, Country.UK, EDUCATION),
        feed("https://feeds.bbci.co.uk/news/entertainment_and_arts/rss.xml", "BBC News", EN, Country.UK, ENTERTAINMENT, CULTURE),
        feed("https://feeds.bbci.co.uk/sport/rss.xml", "BBC Sport", EN, Country.UK, SPORTS),
        feed("https://feeds.npr.org/1001/rss.xml", "NPR", EN, Country.US, TOP),
        feed("https://feeds.npr.org/1004/rss.xml", "NPR", EN, Country.WORLDWIDE, WORLD),
        feed("https://feeds.npr.org/1014/rss.xml", "NPR", EN, Country.US, POLITICS),
        feed("https://feeds.npr.org/1019/rss.xml", "NPR", EN, Country.US, TECHNOLOGY),
        feed("https://feeds.npr.org/1007/rss.xml", "NPR", EN, Country.US, SCIENCE),
        feed("https://feeds.npr.org/1006/rss.xml", "NPR", EN, Country.US, BUSINESS),
        feed("https://feeds.npr.org/1017/rss.xml", "NPR", EN, Country.US, ECONOMY),
        feed("https://feeds.npr.org/1128/rss.xml", "NPR", EN, Country.US, HEALTH),
        feed("https://feeds.npr.org/1013/rss.xml", "NPR", EN, Country.US, EDUCATION),
        feed("https://feeds.npr.org/1008/rss.xml", "NPR", EN, Country.US, CULTURE, ENTERTAINMENT),
        feed("https://feeds.npr.org/1025/rss.xml", "NPR", EN, Country.US, ENVIRONMENT),
        feed("https://kathmandupost.com/rss", "The Kathmandu Post", EN, Country.NEPAL, TOP, NEPAL),
        feed("https://english.onlinekhabar.com/feed", "OnlineKhabar English", EN, Country.NEPAL, NEPAL),
        feed("https://risingnepaldaily.com/rss", "The Rising Nepal", EN, Country.NEPAL, NEPAL),
        feed("https://www.onlinekhabar.com/feed", "अनलाइनखबर", NE, Country.NEPAL, NEPAL),
        feed("https://www.setopati.com/feed", "सेतोपाटी", NE, Country.NEPAL, NEPAL),
        feed("https://ratopati.com/feed", "रातोपाटी", NE, Country.NEPAL, NEPAL),
    )

/** Language and country filters: empty = all. Saved, so they are the defaults next time. */
@Serializable
data class NewsFilters(
    val languages: Set<Language> = emptySet(),
    val countries: Set<Country> = emptySet(),
) {
    fun allows(feed: Feed) = (languages.isEmpty() || feed.language in languages) &&
        (countries.isEmpty() || feed.country in countries)
}

fun feedsFor(category: NewsCategory?, filters: NewsFilters): List<Feed> =
    FEEDS.filter { (category == null || category in it.categories) && filters.allows(it) }

// RSS / RDF parsing

/** Items of an RSS 2.0 or RSS 1.0 (RDF) feed; items without a title or link are skipped. */
fun parseFeed(input: InputStream, feed: Feed): List<Article> {
    val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = false; isCoalescing = true }
        .newDocumentBuilder().parse(input)
    val items = doc.getElementsByTagName("item")
    return (0 until items.length).mapNotNull { i ->
        val item = items.item(i) as Element
        val title = clean(item.text("title"))
        val link = item.text("link").trim()
        if (title.isBlank() || !link.startsWith("http")) return@mapNotNull null
        val html = item.text("content:encoded") + item.text("description")
        Article(
            url = link,
            title = title,
            description = clean(item.text("description")).substringBefore("The post ").trim(),
            image = imageOf(item, html),
            source = feed.source,
            published = parseDate(item.text("pubDate").ifBlank { item.text("dc:date") }),
            language = feed.language,
            country = feed.country,
            categories = feed.categories,
        )
    }
}

private fun Element.text(tag: String): String =
    getElementsByTagName(tag).item(0)?.textContent.orEmpty()

private fun Element.attr(tag: String, name: String): String? {
    val nodes = getElementsByTagName(tag)
    return (0 until nodes.length).map { nodes.item(it) as Element }
        .firstOrNull { it.getAttribute("type").let { t -> t.isBlank() || t.startsWith("image") } }
        ?.getAttribute(name)?.takeIf { it.startsWith("http") }
}

private fun imageOf(item: Element, html: String): String =
    item.attr("media:thumbnail", "url") ?: item.attr("media:content", "url") ?: item.attr("enclosure", "url")
        ?: Regex("""<img[^>]+src=["']([^"']+)""").find(html)?.groupValues?.get(1)?.replace("&amp;", "&")
        ?: ""

/** HTML of a description → plain text. */
internal fun clean(html: String): String = html
    .replace(Regex("<[^>]+>"), " ")
    .replace(Regex("&#(\\d+);")) { it.groupValues[1].toInt().toChar().toString() }
    .replace("&amp;", "&").replace("&quot;", "\"").replace("&apos;", "'").replace("&nbsp;", " ")
    .replace("&lt;", "<").replace("&gt;", ">").replace("[…]", "…")
    .replace(Regex("\\s+"), " ").replace(Regex(" ([.,;:!?])"), "$1").trim()

private val DATE_FORMATS = listOf("EEE, dd MMM yyyy HH:mm:ss z", "yyyy-MM-dd'T'HH:mm:ssXXX")

internal fun parseDate(s: String): Long = DATE_FORMATS.firstNotNullOfOrNull { f ->
    runCatching { SimpleDateFormat(f, Locale.US).parse(s.trim())?.time }.getOrNull()
} ?: 0L

// ---------------------------------------------------------------- feed ranking and search

/** Same story from two feeds (e.g. tagesschau and tagesschau Inland): keep the first. */
fun dedupe(articles: List<Article>): List<Article> =
    articles.distinctBy { it.url.substringBefore('?') }.distinctBy { normalize(it.title) }

/**
 * Newest hour first; within the same hour the order is random, so a refresh mixes the sources
 * instead of always showing one publisher's batch on top.
 */
/** Newest first (sources mixed within the hour); articles in [preferred] language before the rest. */
fun rank(articles: List<Article>, random: Random, preferred: Language? = null): List<Article> =
    dedupe(articles).shuffled(random)
        .sortedWith(compareByDescending<Article> { it.language == preferred }.thenByDescending { it.published / 3_600_000 })

/** Lower case without accents; ä/ö/ü/ß also match ae/oe/ue/ss, so "Muenchen" finds "München". */
fun normalize(s: String): String = Normalizer.normalize(
    s.lowercase().replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss"),
    Normalizer.Form.NFD,
).replace(Regex("\\p{Mn}+"), "")

/** Every word of [query] is in the title, description, publisher, country or category. */
fun matches(article: Article, query: String): Boolean {
    val words = normalize(query).split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return true
    val hay = normalize(
        listOf(article.title, article.description, article.source, article.country.keywords)
            .plus(article.categories.map { it.keywords }).joinToString(" ")
    )
    return words.all { it in hay }
}

/** Up to [max] other stories that share a longer title word, from the same categories. */
fun related(article: Article, pool: List<Article>, max: Int = 5): List<Article> {
    val words = normalize(article.title).split(Regex("\\W+")).filter { it.length > 4 }.toSet()
    return pool.asSequence()
        .filter { it.url != article.url && it.categories.any { c -> c in article.categories } }
        .map { it to normalize(it.title).split(Regex("\\W+")).count { w -> w in words } }
        .filter { it.second > 0 }
        .sortedByDescending { it.second }
        .take(max).map { it.first }.toList()
}

//  videos
/**
 * Video categories: a YouTube search each, newest first except the evergreen ones.
 * [german] is the search used when videos are in German (the default).
 */
enum class VideoCategory(@StringRes val label: Int, val query: String, val german: String, val newest: Boolean = true) {
    GERMANY(R.string.news_cat_germany, "tagesschau|ZDFheute Nachrichten", "tagesschau|ZDFheute Nachrichten"),
    LATEST(R.string.news_vid_latest, "tagesschau|DW News|BBC News", "tagesschau|ZDFheute|DW Nachrichten"),
    WORLD(R.string.news_cat_world, "world news DW|BBC", "Ausland Nachrichten|Weltspiegel"),
    TECHNOLOGY(R.string.news_cat_technology, "technology news", "Technik Nachrichten"),
    SCIENCE(R.string.news_cat_science, "science news explained", "Wissenschaft erklärt|Quarks|Terra X"),
    BUSINESS(R.string.news_cat_business, "business news", "Wirtschaft Nachrichten"),
    EDUCATIONAL(R.string.news_vid_educational, "explained educational", "einfach erklärt", newest = false),
    DOCUMENTARIES(R.string.news_vid_documentaries, "documentary DW Documentary", "Dokumentation Doku", newest = false),
    INTERVIEWS(R.string.news_vid_interviews, "interview news", "Interview Nachrichten"),
//    NEPAL(R.string.news_cat_nepal, "Nepal news", "Nepal Nachrichten"),
}

/** A news video from the YouTube Data API. */
@Serializable
data class NewsVideo(
    val id: String,
    val title: String,
    val channel: String,
    val description: String,
    val thumbnail: String,
    val durationSec: Int,
    /** ISO date, e.g. "2026-12-14T03:00:00Z". */
    val published: String,
)

/** What the user keeps: lists, recent searches and the filters that are the next defaults. */
@Serializable
data class NewsLibrary(
    val bookmarks: List<Article> = emptyList(),
    val history: List<Article> = emptyList(),
    val watched: List<String> = emptyList(),
    /** Played and saved news videos, newest first (Media's History and Saved). */
    val videoHistory: List<NewsVideo> = emptyList(),
    val savedVideos: List<NewsVideo> = emptyList(),
    val searches: List<String> = emptyList(),
    val filters: NewsFilters = NewsFilters(),
    val category: NewsCategory = GERMANY,
    val videoCategory: VideoCategory = VideoCategory.GERMANY,
)
