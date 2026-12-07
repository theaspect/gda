package me.blzr.gda.structure

import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * A library's short summary from its project site (Q75, the owner): the POM's `<url>` points at a repository, the
 * project's own site or its docs, whose page describes it in a line (`<meta name="description">`, `og:description`,
 * else the first paragraph). For libraries whose POM says little. Opt-in (`describeLibraries`): it asks each site for
 * its page, so the sites together see the build's libraries; summaries are cached per site, outside any repository.
 */
object Summaries {
    private val META = Regex("""<meta\s[^>]*(?:name|property)\s*=\s*["'](?:og:)?description["'][^>]*>""", RegexOption.IGNORE_CASE)
    private val CONTENT = Regex("""content\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
    private val PARAGRAPH = Regex("""<p[^>]*>(.*?)</p>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val TAG = Regex("""<[^>]+>""")
    private val SPACE = Regex("""\s+""")

    /** The summary in a project page's [html], GitHub's boilerplate around a repository's description removed. */
    fun extract(html: String): String {
        val meta = META.findAll(html).mapNotNull { CONTENT.find(it.value)?.groupValues?.get(1) }.firstOrNull { it.isNotBlank() }
        val text = meta ?: PARAGRAPH.findAll(html).map { TAG.replace(it.groupValues[1], " ") }.firstOrNull { it.isNotBlank() } ?: return ""
        return unescape(SPACE.replace(text, " ").trim())
            .replace(Regex("""\s*Contribute to \S+ development by creating an account on GitHub\.?"""), "")
            .replace(Regex("""\s+-\s+GitHub\s+-\s+\S+:.*$"""), "")
            .trim().take(200)
    }

    private fun unescape(text: String) = text.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&#x27;", "'")

    private val client by lazy {
        HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(10)).build()
    }

    /** [url]'s summary, from [cache] (a `url <TAB> summary` file) or fetched and added to it; empty when none. */
    fun of(url: String, cache: File): String {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return ""
        val known = read(cache)
        known[url]?.let { return it }
        val summary = try {
            val request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15)).header("User-Agent", "gda").GET().build()
            val response = client.send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() in 200..299) extract(response.body().take(1_000_000)) else ""
        } catch (_: Exception) {
            ""
        }
        cache.parentFile?.mkdirs()
        cache.appendText("$url\t${summary.replace('\t', ' ').replace('\n', ' ')}\n")
        return summary
    }

    private fun read(cache: File): Map<String, String> =
        if (!cache.isFile) emptyMap() else cache.readLines().mapNotNull { line -> line.split('\t', limit = 2).takeIf { it.size == 2 } }.associate { it[0] to it[1] }
}
