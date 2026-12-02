package com.ren42377.bimalaunch.ai.tools

import com.ren42377.bimalaunch.ai.chat.ToolCall
import com.ren42377.bimalaunch.ai.chat.ToolDefinition
import com.ren42377.bimalaunch.ai.chat.arr
import com.ren42377.bimalaunch.ai.chat.obj
import com.ren42377.bimalaunch.ai.chat.str
import com.ren42377.bimalaunch.ai.chat.string
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import java.util.concurrent.TimeUnit

internal enum class SearchMode { AUTO, NEWS, WEB }
internal enum class Freshness { ANY, DAY, WEEK, MONTH }
internal enum class DateKind { PUBLISHED, INDEXED }

internal data class SearchQuery(
    val text: String,
    val limit: Int,
    val mode: SearchMode,
    val freshness: Freshness
)

internal data class SearchResult(
    val title: String,
    val link: String,
    val summary: String,
    val publishedAt: Long?,
    val source: String,
    val dateKind: DateKind
)

internal class SearchUnavailable(val reason: String) : Exception(reason)

internal interface SearchBackend {
    val name: String
    suspend fun search(query: SearchQuery): List<SearchResult>
}

/**
 * Web search and readable web page tools:
 * Tavily keyless as primary search backend with automatic Bing RSS fallback,
 * plus SSRF-safe Jsoup web page extraction.
 */
class WebSearchTools internal constructor(
    private val primary: SearchBackend,
    private val fallback: SearchBackend,
    private val pageReader: ReadWebPageRunner,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault()
) {
    constructor(
        client: OkHttpClient = defaultClient(),
        nowMillis: () -> Long = System::currentTimeMillis,
        zone: ZoneId = ZoneId.systemDefault()
    ) : this(
        primary = TavilySearchBackend(client),
        fallback = BingSearchBackend(client),
        pageReader = ReadWebPageRunner(client),
        nowMillis = nowMillis,
        zone = zone
    )

    suspend fun run(call: ToolCall): ToolOutcome = when (call.name) {
        "web_search" -> runSearch(call.arguments)
        "read_web_page" -> pageReader.run(call.arguments)
        else -> ToolOutcome("Tool web tidak dikenal: ${call.name}", ok = false)
    }

    private suspend fun runSearch(args: JsonObject): ToolOutcome = withContext(Dispatchers.IO) {
        val query = args.string("query")?.trim()?.takeIf { it.isNotEmpty() }
            ?: return@withContext ToolOutcome("Parameter query diperlukan.", ok = false)
        val limit = (args.int("limit") ?: DEFAULT_LIMIT).coerceIn(1, MAX_LIMIT)
        val request = SearchQuery(
            text = query,
            limit = limit,
            mode = modeOf(args.string("mode")),
            freshness = freshnessOf(args.string("freshness"))
        )
        val failure = StringBuilder()
        val fromPrimary = attempt(primary, request, failure)
        val fromFallback = if (fromPrimary.isNullOrEmpty()) {
            attempt(fallback, request, failure)
        } else {
            null
        }
        val results = if (!fromPrimary.isNullOrEmpty()) fromPrimary else fromFallback.orEmpty()
        if (results.isEmpty()) {
            val answered = fromPrimary != null || fromFallback != null
            return@withContext if (answered) {
                ToolOutcome("Tidak ada hasil untuk $query", displayArgument = query, ok = true)
            } else {
                ToolOutcome(failure.toString().ifBlank { "Pencarian web tidak tersedia saat ini." }, displayArgument = query, ok = false)
            }
        }
        ToolOutcome(
            text = renderSearchResults(query, results, nowMillis(), zone),
            displayArgument = query,
            ok = true
        )
    }

    private suspend fun attempt(
        backend: SearchBackend,
        request: SearchQuery,
        failure: StringBuilder
    ): List<SearchResult>? = try {
        backend.search(request)
    } catch (error: SearchUnavailable) {
        if (failure.isNotEmpty()) failure.append(" ")
        failure.append(error.reason)
        null
    }

    companion object {
        private const val DEFAULT_LIMIT = 5
        private const val MAX_LIMIT = 8
        val names = setOf("web_search", "read_web_page")

        val definitions: List<ToolDefinition> = listOf(
            ToolDefinition(
                name = "web_search",
                description = "Search the public web and return top results with title, link, date, and summary. " +
                    "Use concise keywords and include dates when time sensitive. Follow up with read_web_page when descriptions do not contain the full answer.",
                schema = obj(
                    "type" to str("object"),
                    "properties" to obj(
                        "query" to obj("type" to str("string"), "description" to str("A few search keywords.")),
                        "mode" to obj(
                            "type" to str("string"),
                            "description" to str("auto searches broadly, news searches recent reporting, web searches technical references."),
                            "enum" to arr(str("auto"), str("news"), str("web"))
                        ),
                        "freshness" to obj(
                            "type" to str("string"),
                            "description" to str("How recent the results should be."),
                            "enum" to arr(str("any"), str("day"), str("week"), str("month"))
                        ),
                        "limit" to obj("type" to str("integer"), "description" to str("Number of results to return, from 1 to 8."))
                    ),
                    "required" to arr(str("query"))
                )
            ),
            ToolDefinition(
                name = "read_web_page",
                description = "Open one public HTTP or HTTPS web page and extract its readable main text with scripts and navigation removed.",
                schema = obj(
                    "type" to str("object"),
                    "properties" to obj(
                        "url" to obj("type" to str("string"), "description" to str("Full http or https URL of the page to read.")),
                        "max_chars" to obj("type" to str("integer"), "description" to str("Maximum text characters to return, from 500 to 8000."))
                    ),
                    "required" to arr(str("url"))
                )
            )
        )

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()

        private fun JsonObject.int(key: String): Int? = (get(key) as? JsonPrimitive)?.intOrNull
    }
}

internal class TavilySearchBackend(
    client: OkHttpClient,
    private val endpoint: String = ENDPOINT,
    private val apiKey: String? = null
) : SearchBackend {
    private val client = client.newBuilder()
        .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    override val name: String = TAVILY_SOURCE

    override suspend fun search(query: SearchQuery): List<SearchResult> = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("query", query.text)
            put("max_results", query.limit)
            put("search_depth", DEPTH)
            put("include_published_date", true)
            put("topic", if (query.mode == SearchMode.NEWS) TOPIC_NEWS else TOPIC_GENERAL)
            timeRangeOf(query.freshness)?.let { put("time_range", it) }
        }.toString()
        val request = Request.Builder()
            .url(endpoint)
            .header("Content-Type", JSON_TYPE)
            .header("Accept", JSON_TYPE)
            .apply {
                if (apiKey.isNullOrBlank()) {
                    header("X-Tavily-Access-Mode", KEYLESS)
                } else {
                    header("Authorization", "Bearer $apiKey")
                }
            }
            .post(body.toRequestBody(JSON_MEDIA))
            .build()
        val payload = try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw SearchUnavailable("Layanan pencarian menolak permintaan (${response.code}).")
                }
                response.body?.string().orEmpty()
            }
        } catch (_: IOException) {
            throw SearchUnavailable("Tidak dapat menjangkau layanan pencarian saat ini.")
        }
        trimResults(parseTavilyResponse(payload), query.limit)
    }

    private companion object {
        const val ENDPOINT = "https://api.tavily.com/search"
        const val DEPTH = "basic"
        const val TOPIC_NEWS = "news"
        const val TOPIC_GENERAL = "general"
        const val KEYLESS = "keyless"
        const val JSON_TYPE = "application/json"
        const val CALL_TIMEOUT_SECONDS = 25L
    }
}

internal class BingSearchBackend(
    client: OkHttpClient,
    private val newsEndpoint: String = NEWS_ENDPOINT,
    private val webEndpoint: String = WEB_ENDPOINT
) : SearchBackend {
    private val client = client.newBuilder()
        .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    override val name: String = BING_SOURCE

    override suspend fun search(query: SearchQuery): List<SearchResult> = withContext(Dispatchers.IO) {
        val failure = StringBuilder()
        val news = if (query.mode == SearchMode.WEB) {
            emptyList()
        } else {
            when (val feed = load(newsEndpoint, query.text, intervalOf(query.freshness))) {
                is Feed.Loaded -> parseBingFeed(feed.body, MAX_FETCH, DateKind.PUBLISHED)
                is Feed.Failed -> {
                    failure.append(feed.reason)
                    emptyList()
                }
            }
        }
        val web = if (query.mode == SearchMode.NEWS || news.size >= query.limit) {
            emptyList()
        } else {
            when (val feed = load(webEndpoint, query.text, null)) {
                is Feed.Loaded -> parseBingFeed(feed.body, MAX_FETCH, DateKind.INDEXED)
                is Feed.Failed -> {
                    if (failure.isEmpty()) failure.append(feed.reason)
                    emptyList()
                }
            }
        }
        if (news.isEmpty() && web.isEmpty() && failure.isNotEmpty()) {
            throw SearchUnavailable(failure.toString())
        }
        trimResults(newestFirst(news) + newestFirst(web), query.limit)
    }

    private fun load(endpoint: String, text: String, interval: String?): Feed {
        val url = endpoint.toHttpUrl().newBuilder()
            .addQueryParameter("q", text)
            .addQueryParameter("format", "rss")
            .apply {
                if (interval != null) {
                    addQueryParameter("qft", "interval=\"$interval\"")
                }
            }
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", MOBILE_USER_AGENT)
            .header("Accept", "application/rss+xml, application/xml, text/xml")
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Feed.Loaded(response.body?.string().orEmpty())
                } else {
                    Feed.Failed("Mesin pencari menolak permintaan (${response.code}).")
                }
            }
        } catch (_: IOException) {
            Feed.Failed("Tidak dapat menjangkau mesin pencari saat ini.")
        }
    }

    private sealed interface Feed {
        class Loaded(val body: String) : Feed
        class Failed(val reason: String) : Feed
    }

    private companion object {
        const val NEWS_ENDPOINT = "https://www.bing.com/news/search"
        const val WEB_ENDPOINT = "https://www.bing.com/search"
        const val MAX_FETCH = 8
        const val CALL_TIMEOUT_SECONDS = 20L
    }
}

internal class ReadWebPageRunner(
    client: OkHttpClient,
    private val blockedHost: (String) -> Boolean = ::isBlockedHost
) {
    private val client = client.newBuilder()
        .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    suspend fun run(args: JsonObject): ToolOutcome = withContext(Dispatchers.IO) {
        val raw = args.string("url")?.trim()?.takeIf { it.isNotEmpty() }
            ?: return@withContext ToolOutcome("Parameter url diperlukan.", ok = false)
        val maxChars = ((args["max_chars"] as? JsonPrimitive)?.intOrNull ?: DEFAULT_MAX_CHARS)
            .coerceIn(MIN_MAX_CHARS, MAX_MAX_CHARS)
        val url = raw.toHttpUrlOrNull()
            ?: return@withContext ToolOutcome("Alamat URL tidak valid: $raw", displayArgument = raw, ok = false)
        when (val fetched = fetch(url)) {
            is FetchResult.Failed -> ToolOutcome(fetched.reason, displayArgument = raw, ok = false)
            is FetchResult.Html -> {
                val page = extractReadablePage(fetched.html, fetched.url)
                if (page.text.isEmpty()) {
                    return@withContext ToolOutcome("Tidak ada teks yang bisa dibaca di ${page.url}", displayArgument = page.url, ok = true)
                }
                val clipped = if (page.text.length <= maxChars) {
                    page.text
                } else {
                    page.text.take(maxChars).trimEnd() + "\n\n(teks dipotong)"
                }
                val heading = if (page.title.isEmpty()) {
                    "Page: ${page.url}"
                } else {
                    "Page: ${page.title}\n${page.url}"
                }
                ToolOutcome("$heading\n\n$clipped", displayArgument = page.url, ok = true)
            }
        }
    }

    private fun fetch(start: HttpUrl): FetchResult {
        var url = start
        var hops = 0
        while (true) {
            when (val step = step(url)) {
                is Step.Follow -> {
                    if (hops >= MAX_REDIRECTS) return FetchResult.Failed("Terlalu banyak pengalihan URL.")
                    hops += 1
                    url = step.url
                }

                is Step.Done -> return step.result
            }
        }
    }

    private fun step(url: HttpUrl): Step {
        if (blockedHost(url.host)) {
            return Step.Done(FetchResult.Failed("Alamat lokal atau privat diblokir demi keamanan."))
        }
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", MOBILE_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml")
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                val location = response.header("Location")
                when {
                    response.code in 300..399 && location != null -> {
                        val next = url.resolve(location)
                        if (next == null) {
                            Step.Done(FetchResult.Failed("Tujuan pengalihan URL tidak valid."))
                        } else {
                            Step.Follow(next)
                        }
                    }

                    response.code in 300..399 -> Step.Done(FetchResult.Failed("Tujuan pengalihan URL tidak tersedia."))
                    !response.isSuccessful -> Step.Done(FetchResult.Failed("Halaman menolak permintaan (${response.code})."))
                    else -> Step.Done(readBody(response))
                }
            }
        } catch (_: IOException) {
            Step.Done(FetchResult.Failed("Tidak dapat menjangkau halaman web saat ini."))
        }
    }

    private fun readBody(response: Response): FetchResult {
        val type = response.header("Content-Type").orEmpty().lowercase(Locale.US)
        val readable = type.isEmpty() || type.contains("html") || type.contains("xml") || type.contains("text/plain")
        if (!readable) {
            return FetchResult.Failed("Tautan bukan halaman teks/HTML (${type.substringBefore(';').trim()}).")
        }
        val body = response.body ?: return FetchResult.Failed("Halaman kosong.")
        if (body.contentLength() > MAX_BYTES) return FetchResult.Failed("Ukuran halaman terlalu besar untuk dibaca.")
        val charset = body.contentType()?.charset() ?: Charsets.UTF_8
        return try {
            val source = body.source()
            source.request(MAX_BYTES + 1L)
            if (source.buffer.size > MAX_BYTES) {
                FetchResult.Failed("Ukuran halaman terlalu besar untuk dibaca.")
            } else {
                FetchResult.Html(
                    url = response.request.url.toString(),
                    html = source.buffer.clone().readString(charset)
                )
            }
        } catch (_: IOException) {
            FetchResult.Failed("Gagal membaca isi halaman web.")
        }
    }

    private sealed interface Step {
        class Follow(val url: HttpUrl) : Step
        class Done(val result: FetchResult) : Step
    }

    private sealed interface FetchResult {
        class Html(val url: String, val html: String) : FetchResult
        class Failed(val reason: String) : FetchResult
    }

    private companion object {
        const val DEFAULT_MAX_CHARS = 4_000
        const val MIN_MAX_CHARS = 500
        const val MAX_MAX_CHARS = 8_000
        const val CALL_TIMEOUT_SECONDS = 20L
        const val MAX_REDIRECTS = 3
        const val MAX_BYTES = 2L * 1024L * 1024L
    }
}

internal data class ReadablePage(val title: String, val url: String, val text: String)

private const val MAX_PER_HOST = 2
private const val TAVILY_SOURCE = "Tavily"
private const val BING_SOURCE = "Bing"
private const val TAVILY_MAX_SUMMARY = 400
private const val BING_MAX_SUMMARY = 300
private const val MOBILE_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

private val LENIENT_JSON = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

private val DATE_TIME_PATTERNS = listOf(
    DateTimeFormatter.ISO_INSTANT,
    DateTimeFormatter.ISO_OFFSET_DATE_TIME,
    DateTimeFormatter.ISO_LOCAL_DATE_TIME,
    DateTimeFormatter.RFC_1123_DATE_TIME
)

private val STAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm zzz", Locale.US)
private val ITEM_PATTERN = Regex("<item>(.*?)</item>", RegexOption.DOT_MATCHES_ALL)
private val ENTITY_PATTERN = Regex("&(#\\d+|#x[0-9a-fA-F]+|[a-zA-Z]+);")
private val TAG_PATTERN = Regex("</?[a-zA-Z][^>]*>")
private val WHITESPACE_PATTERN = Regex("\\s+")

private const val STRIPPED_SELECTOR =
    "script, style, noscript, nav, footer, aside, form, iframe, svg, button, template, dialog, [aria-hidden=true]"

private val BLOCK_TAGS = setOf(
    "p", "div", "section", "article", "main", "ul", "ol", "li", "table", "tr", "td",
    "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "pre", "br", "hr", "dd", "dt",
    "figure", "figcaption"
)

internal fun parseTavilyResponse(payload: String): List<SearchResult> {
    val root = try {
        LENIENT_JSON.parseToJsonElement(payload).jsonObject
    } catch (_: IllegalArgumentException) {
        throw SearchUnavailable("Respons pencarian tidak dapat dibaca.")
    }
    val items = root["results"]?.jsonArray ?: return emptyList()
    return items.mapNotNull { element ->
        val item = element as? JsonObject ?: return@mapNotNull null
        val title = item["title"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
        val link = item["url"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
        if (title.isEmpty() || link.isEmpty()) {
            null
        } else {
            val content = item["content"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            val published = item["published_date"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            SearchResult(
                title = title,
                link = link,
                summary = clipText(WHITESPACE_PATTERN.replace(content, " ").trim(), TAVILY_MAX_SUMMARY),
                publishedAt = epochOfTavily(published),
                source = TAVILY_SOURCE,
                dateKind = DateKind.PUBLISHED
            )
        }
    }
}

internal fun parseBingFeed(feed: String, limit: Int, dateKind: DateKind): List<SearchResult> =
    ITEM_PATTERN.findAll(feed)
        .map { it.groupValues[1] }
        .mapNotNull { item ->
            val title = unescape(rawTagOf(item, "title"))
            val link = extractBingArticleUrl(unescape(rawTagOf(item, "link")))
            if (title.isEmpty() || link.isEmpty()) {
                null
            } else {
                val stripped = TAG_PATTERN.replace(rawTagOf(item, "description"), "")
                val summary = clipText(WHITESPACE_PATTERN.replace(unescape(stripped), " ").trim(), BING_MAX_SUMMARY)
                SearchResult(
                    title = title,
                    link = link,
                    summary = summary,
                    publishedAt = epochOfRfc1123(unescape(rawTagOf(item, "pubDate"))),
                    source = BING_SOURCE,
                    dateKind = dateKind
                )
            }
        }
        .take(limit)
        .toList()

internal fun extractReadablePage(html: String, url: String): ReadablePage {
    val document = Jsoup.parse(html, url)
    val title = document.title().trim()
    document.select(STRIPPED_SELECTOR).remove()
    val root = document.selectFirst("article")
        ?: document.selectFirst("main")
        ?: document.body()
    val out = StringBuilder()
    appendReadableNodes(root, out)
    val lines = out.toString()
        .split('\n')
        .map { WHITESPACE_PATTERN.replace(it, " ").trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")
    return ReadablePage(title, url, lines)
}

internal fun isBlockedHost(host: String): Boolean {
    val name = host.lowercase(Locale.US).trimEnd('.')
    if (name.isEmpty()) return true
    if (name == "localhost" || name.endsWith(".localhost")) return true
    if (name.endsWith(".local") || name.endsWith(".internal")) return true
    if (name == "::1" || name == "[::1]") return true
    val parts = name.split('.')
    if (parts.size != 4) return false
    val octets = parts.map { it.toIntOrNull() ?: return false }
    if (octets.any { it < 0 || it > 255 }) return false
    val first = octets[0]
    val second = octets[1]
    return when {
        first == 0 || first == 127 -> true
        first == 10 -> true
        first == 169 && second == 254 -> true
        first == 172 && second in 16..31 -> true
        first == 192 && second == 168 -> true
        else -> false
    }
}

private fun appendReadableNodes(node: Node, out: StringBuilder) {
    if (node is TextNode) {
        out.append(WHITESPACE_PATTERN.replace(node.text(), " "))
        return
    }
    if (node !is Element) return
    val tag = node.tagName().lowercase(Locale.US)
    if (tag == "br") {
        out.append('\n')
        return
    }
    val block = tag in BLOCK_TAGS
    if (block && out.isNotEmpty() && out.last() != '\n') out.append('\n')
    node.childNodes().forEach { appendReadableNodes(it, out) }
    if (block && out.isNotEmpty() && out.last() != '\n') out.append('\n')
}

private fun newestFirst(results: List<SearchResult>): List<SearchResult> =
    results.sortedByDescending { it.publishedAt ?: Long.MIN_VALUE }

private fun trimResults(ordered: List<SearchResult>, limit: Int): List<SearchResult> {
    val seenLinks = HashSet<String>()
    val perHost = HashMap<String, Int>()
    val chosen = ArrayList<SearchResult>(limit)
    for (result in ordered) {
        if (chosen.size >= limit) break
        val url = result.link.toHttpUrlOrNull()
        val dedupKey = if (url != null) {
            val query = url.encodedQuery?.let { "?$it" }.orEmpty()
            (url.host + url.encodedPath + query).lowercase(Locale.US)
        } else {
            result.link.lowercase(Locale.US)
        }
        if (!seenLinks.add(dedupKey)) continue
        val host = url?.host.orEmpty()
        val used = perHost[host] ?: 0
        if (host.isNotEmpty() && used >= MAX_PER_HOST) continue
        perHost[host] = used + 1
        chosen += result
    }
    return chosen
}

private fun renderSearchResults(
    query: String,
    results: List<SearchResult>,
    now: Long,
    zone: ZoneId
): String {
    val lines = ArrayList<String>(results.size * 6 + 2)
    lines += "Results for $query"
    if (results.any { it.dateKind == DateKind.INDEXED }) {
        lines += "Dates: published means when the page was written. indexed means only when the search engine last saw the page."
    }
    results.forEachIndexed { index, result ->
        lines += "${index + 1}. ${result.title}"
        lines += "   ${result.link}"
        result.publishedAt?.let { published ->
            val stamp = STAMP_FORMATTER.format(Instant.ofEpochMilli(published).atZone(zone))
            val verb = if (result.dateKind == DateKind.PUBLISHED) "published" else "indexed"
            lines += "   $verb ${describeAge(now - published)} ($stamp)"
        }
        if (result.summary.isNotEmpty()) lines += "   ${result.summary}"
        lines += "   source ${result.source}"
    }
    return lines.joinToString("\n")
}

private fun describeAge(millis: Long): String {
    val seconds = (millis / 1_000L).coerceAtLeast(0L)
    return when {
        seconds < 60L -> "just now"
        seconds < 3_600L -> plural(seconds / 60L, "minute")
        seconds < 86_400L -> plural(seconds / 3_600L, "hour")
        seconds < 604_800L -> plural(seconds / 86_400L, "day")
        seconds < 2_592_000L -> plural(seconds / 604_800L, "week")
        seconds < 31_536_000L -> plural(seconds / 2_592_000L, "month")
        else -> plural(seconds / 31_536_000L, "year")
    }
}

private fun plural(count: Long, unit: String): String =
    "$count $unit${if (count == 1L) "" else "s"} ago"

private fun modeOf(raw: String?): SearchMode = when (raw?.lowercase(Locale.US)) {
    "news" -> SearchMode.NEWS
    "web" -> SearchMode.WEB
    else -> SearchMode.AUTO
}

private fun freshnessOf(raw: String?): Freshness = when (raw?.lowercase(Locale.US)) {
    "day" -> Freshness.DAY
    "week" -> Freshness.WEEK
    "month" -> Freshness.MONTH
    else -> Freshness.ANY
}

private fun timeRangeOf(freshness: Freshness): String? = when (freshness) {
    Freshness.DAY -> "day"
    Freshness.WEEK -> "week"
    Freshness.MONTH -> "month"
    Freshness.ANY -> null
}

private fun intervalOf(freshness: Freshness): String? = when (freshness) {
    Freshness.DAY -> "1"
    Freshness.WEEK -> "7"
    Freshness.MONTH -> "31"
    Freshness.ANY -> null
}

private fun epochOfTavily(raw: String): Long? {
    val text = raw.trim()
    if (text.isEmpty()) return null
    DATE_TIME_PATTERNS.forEach { pattern ->
        try {
            return Instant.from(pattern.parse(text)).toEpochMilli()
        } catch (_: DateTimeParseException) {
        }
    }
    return try {
        LocalDate.parse(text).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    } catch (_: DateTimeParseException) {
        null
    }
}

private fun epochOfRfc1123(raw: String): Long? {
    if (raw.isEmpty()) return null
    return try {
        Instant.from(DateTimeFormatter.RFC_1123_DATE_TIME.parse(raw)).toEpochMilli()
    } catch (_: DateTimeParseException) {
        null
    }
}

private fun extractBingArticleUrl(link: String): String {
    if (link.isEmpty()) return link
    val url = link.toHttpUrlOrNull() ?: return link
    if (!url.host.endsWith("bing.com")) return link
    return url.queryParameter("url")?.takeIf { it.isNotEmpty() } ?: link
}

private fun rawTagOf(item: String, tag: String): String {
    val open = item.indexOf("<$tag>")
    if (open < 0) return ""
    val start = open + tag.length + 2
    val close = item.indexOf("</$tag>", start)
    if (close < 0) return ""
    return item.substring(start, close)
        .replace("<![CDATA[", "")
        .replace("]]>", "")
        .trim()
}

private fun unescape(raw: String): String {
    if (!raw.contains('&')) return raw
    return ENTITY_PATTERN.replace(raw) { match ->
        when (val name = match.groupValues[1]) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos" -> "'"
            "nbsp" -> " "
            else -> codePointOf(name)?.let { String(Character.toChars(it)) } ?: match.value
        }
    }
}

private fun codePointOf(name: String): Int? = when {
    name.startsWith("#x") || name.startsWith("#X") -> name.drop(2).toIntOrNull(16)
    name.startsWith("#") -> name.drop(1).toIntOrNull()
    else -> null
}

private fun clipText(value: String, limit: Int): String =
    if (value.length <= limit) value else value.take(limit).trimEnd() + "..."
