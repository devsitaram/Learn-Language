package com.learn.deutsch

import com.learn.deutsch.features.dashboard.media.newsArticles.Article
import com.learn.deutsch.features.dashboard.media.newsArticles.Country
import com.learn.deutsch.features.dashboard.media.newsArticles.FEEDS
import com.learn.deutsch.features.dashboard.media.newsArticles.NewsCategory
import com.learn.deutsch.features.dashboard.media.newsArticles.NewsFilters
import com.learn.deutsch.features.dashboard.media.newsArticles.feedsFor
import com.learn.deutsch.features.dashboard.media.newsArticles.matches
import com.learn.deutsch.features.dashboard.media.newsArticles.parseDate
import com.learn.deutsch.features.dashboard.media.newsArticles.parseFeed
import com.learn.deutsch.features.dashboard.media.newsArticles.rank
import com.learn.deutsch.features.dashboard.media.newsArticles.related
import com.learn.deutsch.utils.core.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class NewsTest {
    private val feed = FEEDS.first()

    // Shapes copied from the real tagesschau (RSS 2.0, image in content:encoded), BBC (media:thumbnail)
    // and DW (RDF, dc:date, no image) feeds.
    private val rss = """
        <rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/" xmlns:media="http://search.yahoo.com/mrss/"><channel>
        <item><title>Sammelklagen als Geschäftsmodell</title><link>https://www.tagesschau.de/a-100.html</link>
          <description>Sammelklagen versprechen Recht &amp; mehr. Von E. V.</description>
          <pubDate>Sun, 13 Dec 2026 14:08:20 +0100</pubDate>
          <content:encoded><![CDATA[<p><img src="https://images.tagesschau.de/x.jpg?width=1920&amp;a=1" alt="" /> Text</p>]]></content:encoded></item>
        <item><title><![CDATA[Should India's banks worry?]]></title><description><![CDATA[Global <b>attacks</b>.]]></description>
          <link>https://www.bbc.co.uk/news/c6?at_medium=RSS</link><pubDate>Sun, 13 Dec 2026 23:34:11 GMT</pubDate>
          <media:thumbnail width="240" height="134" url="https://ichef.bbci.co.uk/a.jpg"/></item>
        <item><title>No link</title></item>
        </channel></rss>
    """.trimIndent()

    private val rdf = """
        <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#" xmlns="http://purl.org/rss/1.0/" xmlns:dc="http://purl.org/dc/elements/1.1/">
        <item rdf:about="x"><title>Paul Martin dies at 88</title><link>https://www.dw.com/en/a-1</link>
          <description>Canada&apos;s finance minister.</description><dc:date>2026-12-14T02:54:00Z</dc:date></item>
        </rdf:RDF>
    """.trimIndent()

    @Test
    fun parsesRssWithImagesDatesAndCleanText() {
        val items = parseFeed(rss.byteInputStream(), feed)
        assertEquals(2, items.size) // the item without a link is skipped
        assertEquals("https://images.tagesschau.de/x.jpg?width=1920&a=1", items[0].image)
        assertEquals("Sammelklagen versprechen Recht & mehr. Von E. V.", items[0].description)
        assertEquals("https://ichef.bbci.co.uk/a.jpg", items[1].image)
        assertEquals("Global attacks.", items[1].description)
        assertEquals(parseDate("Sun, 13 Dec 2026 13:08:20 GMT"), items[0].published)
        assertTrue(items[0].published > 0)
    }

    @Test
    fun parsesRdf() {
        val a = parseFeed(rdf.byteInputStream(), feed).single()
        assertEquals("Canada's finance minister.", a.description)
        assertEquals("", a.image)
        assertEquals(parseDate("Mon, 14 Dec 2026 02:54:00 GMT"), a.published)
    }

    private fun article(title: String, published: Long = 0, url: String = title, country: Country = Country.GERMANY) =
        Article(url, title, "", source = "tagesschau", published = published, language = Language.GERMAN,
            country = country, categories = setOf(NewsCategory.POLITICS))

    @Test
    fun searchMatchesUmlautsSourceCountryAndCategory() {
        val a = article("Neue Regeln in München")
        assertTrue(matches(a, "muenchen"))
        assertTrue(matches(a, "MÜNCHEN regeln"))
        assertTrue(matches(a, "tagesschau"))
        assertTrue(matches(a, "germany"))
        assertTrue(matches(a, "politik"))
        assertFalse(matches(a, "berlin"))
    }

    @Test
    fun rankIsNewestFirstWithoutDuplicates() {
        val hour = 3_600_000L
        val list = listOf(
            article("Old", 1 * hour),
            article("New", 5 * hour),
            article("New", 5 * hour, url = "other"), // same title from another feed
            article("Mid", 3 * hour, url = "https://x/a?maca=1"),
            article("Mid again", 3 * hour, url = "https://x/a?maca=2"), // same URL
        )
        assertEquals(listOf("New", "Mid", "Old"), rank(list, Random(1)).map { it.title })
    }

    @Test
    fun rankPutsPreferredLanguageFirst() {
        val hour = 3_600_000L
        val list = listOf(
            article("DE old", 1 * hour),
            article("EN new", 5 * hour).copy(language = Language.ENGLISH),
            article("DE new", 3 * hour),
        )
        assertEquals(listOf("DE new", "DE old", "EN new"), rank(list, Random(1), Language.GERMAN).map { it.title })
    }

    @Test
    fun filtersAndRelated() {
        val nepali = feedsFor(NewsCategory.NEPAL, NewsFilters(languages = setOf(Language.NEPALI)))
        assertTrue(nepali.isNotEmpty() && nepali.all { it.language == Language.NEPALI })
        assertTrue(feedsFor(null, NewsFilters(countries = setOf(Country.UK))).all { it.country == Country.UK })
        val a = article("Bundestag beschließt Haushalt")
        val pool = listOf(a, article("Haushalt verschoben"), article("Wetter"))
        assertEquals(listOf("Haushalt verschoben"), related(a, pool).map { it.title })
    }
}
