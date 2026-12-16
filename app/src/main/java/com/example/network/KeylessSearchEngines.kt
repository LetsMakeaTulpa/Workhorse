package com.example.network

import com.example.domain.PromptFirewall
import com.example.model.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

internal object SearchHttpHelpers {
    const val UA = "Mozilla/5.0 (compatible; FieldworkResearch/1.0; Android)"
    const val REDDIT_UA = "android:com.aistudio.fieldwork.xkqmzp:v1.0 (by /u/fieldwork_research)"

    fun enc(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    fun stripTags(html: String): String =
        PageExtractor.decodeEntities(html.replace(Regex("<[^>]*>"), " "))
            .replace(Regex("\\s+"), " ")
            .trim()

    fun isoDate(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val match = Regex("(\\d{4}-\\d{2}-\\d{2})").find(text)
        return match?.groupValues?.get(1)
    }

    suspend fun getString(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String> = mapOf("User-Agent" to UA),
    ): String? = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        client.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return@withContext null
            resp.body?.string()
        }
    }

    suspend fun getJson(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String> = mapOf("User-Agent" to UA, "Accept" to "application/json"),
    ): JSONObject? {
        val raw = getString(client, url, headers) ?: return null
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    suspend fun getJsonArray(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String> = mapOf("User-Agent" to UA, "Accept" to "application/json"),
    ): JSONArray? {
        val raw = getString(client, url, headers) ?: return null
        return runCatching { JSONArray(raw) }.getOrNull()
    }
}

class KeylessSearchEngines(private val client: OkHttpClient) {

    suspend fun search(engineId: String, query: String, limit: Int): List<Source> {
        val safeLimit = limit.coerceIn(1, 15)
        val raw = when (engineId) {
            "duckduckgo" -> duckDuckGo(query, safeLimit)
            "brave" -> brave(query, safeLimit)
            "wikipedia" -> wikipedia(query, safeLimit)
            "arxiv" -> arxiv(query, safeLimit)
            "github" -> github(query, safeLimit)
            "openalex" -> openAlex(query, safeLimit)
            "crossref" -> crossref(query, safeLimit)
            "europepmc" -> europePmc(query, safeLimit)
            "pubmed" -> pubMed(query, safeLimit)
            "semanticscholar" -> semanticScholar(query, safeLimit)
            "doaj" -> doaj(query, safeLimit)
            "hn" -> hackerNews(query, safeLimit)
            "stackexchange" -> stackOverflow(query, safeLimit)
            "reddit" -> reddit(query, safeLimit)
            "mastodon" -> mastodon(query, safeLimit)
            "lobsters" -> lobsters(query, safeLimit)
            "lemmy" -> lemmy(query, safeLimit)
            "wikidata" -> wikidata(query, safeLimit)
            "openlibrary" -> openLibrary(query, safeLimit)
            "archiveorg" -> internetArchive(query, safeLimit)
            "wayback" -> wayback(query, safeLimit)
            "gdelt" -> gdelt(query, safeLimit)
            "ahmia" -> ahmia(query, safeLimit)
            "crtsh" -> crtSh(query, safeLimit)
            else -> emptyList()
        }
        return raw.filter { it.url.isNotBlank() }.map { PromptFirewall.sanitizeSource(it) }
    }

    private suspend fun duckDuckGo(query: String, limit: Int): List<Source> {
        val html = SearchHttpHelpers.getString(client, "https://html.duckduckgo.com/html/?q=${SearchHttpHelpers.enc(query)}")
            ?: return emptyList()
        val regex = Regex(
            "<a[^>]+class=\"result__a\"[^>]*href=\"([^\"]+)\"[^>]*>([\\s\\S]*?)</a>[\\s\\S]*?<a[^>]+class=\"result__snippet\"[^>]*>([\\s\\S]*?)</a>",
        )
        val out = mutableListOf<Source>()
        for (m in regex.findAll(html)) {
            if (out.size >= limit) break
            var rawUrl = m.groupValues[1]
            val uddg = Regex("uddg=([^&]+)").find(rawUrl)?.groupValues?.get(1)
            if (uddg != null) rawUrl = runCatching { URLDecoder.decode(uddg, "UTF-8") }.getOrDefault(rawUrl)
            val title = SearchHttpHelpers.stripTags(m.groupValues[2])
            val snippet = SearchHttpHelpers.stripTags(m.groupValues[3])
            if (title.isNotEmpty() && rawUrl.startsWith("http")) {
                out.add(Source(title = title, url = rawUrl, snippet = snippet, sourceEngine = "duckduckgo"))
            }
        }
        return out
    }

    private suspend fun brave(query: String, limit: Int): List<Source> {
        val html = SearchHttpHelpers.getString(client, "https://search.brave.com/search?q=${SearchHttpHelpers.enc(query)}")
            ?: return emptyList()
        val regex = Regex(
            "<a[^>]*href=\"(https?://[^\"]+)\"[^>]*>([\\s\\S]*?)</a>[\\s\\S]{0,600}?<(?:p|div)[^>]*class=\"[^\"]*snippet[^\"]*\"[^>]*>([\\s\\S]*?)</(?:p|div)>",
        )
        val out = mutableListOf<Source>()
        val seen = mutableSetOf<String>()
        for (m in regex.findAll(html)) {
            if (out.size >= limit) break
            val url = m.groupValues[1]
            if ("search.brave.com" in url || !seen.add(url)) continue
            val title = SearchHttpHelpers.stripTags(m.groupValues[2]).ifBlank { url }
            val snippet = SearchHttpHelpers.stripTags(m.groupValues[3])
            out.add(Source(title = title, url = url, snippet = snippet, sourceEngine = "brave"))
        }
        return out
    }

    private suspend fun wikipedia(query: String, limit: Int): List<Source> {
        val json = SearchHttpHelpers.getJson(
            client,
            "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=${SearchHttpHelpers.enc(query)}&format=json&srlimit=$limit&origin=*",
        ) ?: return emptyList()
        val arr = json.optJSONObject("query")?.optJSONArray("search") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            val title = obj.optString("title").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val snippet = SearchHttpHelpers.stripTags(obj.optString("snippet"))
            val url = "https://en.wikipedia.org/wiki/${SearchHttpHelpers.enc(title.replace(' ', '_'))}"
            Source(title = title, url = url, snippet = snippet, sourceEngine = "wikipedia")
        }
    }

    private suspend fun arxiv(query: String, limit: Int): List<Source> {
        val xml = SearchHttpHelpers.getString(
            client,
            "https://export.arxiv.org/api/query?search_query=all:${SearchHttpHelpers.enc(query)}&max_results=$limit&sortBy=relevance",
        ) ?: return emptyList()
        val entryRegex = Regex("<entry>[\\s\\S]*?<title>([\\s\\S]*?)</title>[\\s\\S]*?<id>([\\s\\S]*?)</id>[\\s\\S]*?(?:<published>([\\s\\S]*?)</published>)?[\\s\\S]*?<summary>([\\s\\S]*?)</summary>")
        val out = mutableListOf<Source>()
        for (m in entryRegex.findAll(xml)) {
            if (out.size >= limit) break
            val title = m.groupValues[1].replace(Regex("\\s+"), " ").trim()
            val url = m.groupValues[2].trim()
            val pub = SearchHttpHelpers.isoDate(m.groupValues[3])
            val summary = m.groupValues[4].replace(Regex("\\s+"), " ").trim().take(320)
            if (url.isNotEmpty()) {
                out.add(Source(title = title, url = url, snippet = summary, sourceEngine = "arxiv", published = pub))
            }
        }
        return out
    }

    private suspend fun github(query: String, limit: Int): List<Source> {
        val json = SearchHttpHelpers.getJson(
            client,
            "https://api.github.com/search/repositories?q=${SearchHttpHelpers.enc(query)}&per_page=$limit&sort=stars&order=desc",
            mapOf("Accept" to "application/vnd.github.v3+json", "User-Agent" to SearchHttpHelpers.UA),
        ) ?: return emptyList()
        val items = json.optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val obj = items.optJSONObject(i) ?: return@mapNotNull null
            val url = obj.optString("html_url").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val stars = obj.optInt("stargazers_count", 0)
            val desc = obj.optString("description").takeIf { it.isNotBlank() && it != "null" } ?: "GitHub repository"
            Source(
                title = obj.optString("full_name").ifBlank { url },
                url = url,
                snippet = "$desc · $stars stars",
                sourceEngine = "github",
                published = SearchHttpHelpers.isoDate(obj.optString("pushed_at")),
            )
        }
    }

    private suspend fun openAlex(query: String, limit: Int): List<Source> {
        val json = SearchHttpHelpers.getJson(
            client,
            "https://api.openalex.org/works?search=${SearchHttpHelpers.enc(query)}&per_page=$limit",
        ) ?: return emptyList()
        val results = json.optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { i ->
            val w = results.optJSONObject(i) ?: return@mapNotNull null
            val url = w.optString("doi").takeIf { it.isNotBlank() && it != "null" }
                ?: w.optString("id").takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val inv = w.optJSONObject("abstract_inverted_index")
            val snippet = if (inv != null) {
                inv.keys().asSequence().take(45).joinToString(" ")
            } else {
                "OpenAlex scholarly work (${w.optInt("publication_year", 0).takeIf { it > 0 } ?: "n.d."})"
            }
            Source(
                title = w.optString("title").ifBlank { "Untitled OpenAlex work" },
                url = url,
                snippet = snippet.take(300),
                sourceEngine = "openalex",
                published = SearchHttpHelpers.isoDate(w.optString("publication_date")),
            )
        }
    }

    private suspend fun crossref(query: String, limit: Int): List<Source> {
        val json = SearchHttpHelpers.getJson(
            client,
            "https://api.crossref.org/works?query=${SearchHttpHelpers.enc(query)}&rows=$limit&select=title,URL,DOI,abstract,container-title,issued,author",
        ) ?: return emptyList()
        val items = json.optJSONObject("message")?.optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val item = items.optJSONObject(i) ?: return@mapNotNull null
            val doi = item.optString("DOI")
            val url = item.optString("URL").ifBlank { if (doi.isNotBlank()) "https://doi.org/$doi" else "" }
            if (url.isBlank()) return@mapNotNull null
            val titleArr = item.optJSONArray("title")
            val title = titleArr?.optString(0)?.takeIf { it.isNotBlank() } ?: doi.ifBlank { "Untitled work" }
            val parts = item.optJSONObject("issued")?.optJSONArray("date-parts")?.optJSONArray(0)
            val published = if (parts != null && parts.length() >= 1) {
                val y = parts.optInt(0)
                val m = if (parts.length() >= 2) parts.optInt(1, 1) else 1
                val d = if (parts.length() >= 3) parts.optInt(2, 1) else 1
                if (y > 0) "%04d-%02d-%02d".format(y, m.coerceIn(1, 12), d.coerceIn(1, 28)) else null
            } else null
            val abstract = SearchHttpHelpers.stripTags(item.optString("abstract")).take(220)
            Source(
                title = title,
                url = url,
                snippet = abstract.ifBlank { "DOI: $doi" },
                sourceEngine = "crossref",
                published = published,
            )
        }
    }

    private suspend fun europePmc(query: String, limit: Int): List<Source> {
        val json = SearchHttpHelpers.getJson(
            client,
            "https://www.ebi.ac.uk/europepmc/webservices/rest/search?query=${SearchHttpHelpers.enc(query)}&format=json&pageSize=$limit&resultType=core",
        ) ?: return emptyList()
        val results = json.optJSONObject("resultList")?.optJSONArray("result") ?: return emptyList()
        return (0 until results.length()).mapNotNull { i ->
            val item = results.optJSONObject(i) ?: return@mapNotNull null
            val doi = item.optString("doi")
            val src = item.optString("source").ifBlank { "MED" }
            val id = item.optString("id")
            val url = if (doi.isNotBlank()) "https://doi.org/$doi" else "https://europepmc.org/article/$src/$id"
            val snippet = listOf(
                item.optString("journalTitle"),
                item.optString("pubYear"),
                SearchHttpHelpers.stripTags(item.optString("abstractText")).take(190),
            ).filter { it.isNotBlank() }.joinToString(" · ")
            Source(
                title = SearchHttpHelpers.stripTags(item.optString("title")).ifBlank { url },
                url = url,
                snippet = snippet.ifBlank { "Europe PMC biomedical article" },
                sourceEngine = "europepmc",
                published = SearchHttpHelpers.isoDate(item.optString("firstPublicationDate")),
            )
        }
    }

    // NEW ENGINE 1: PubMed (NCBI Entrez)
    private suspend fun pubMed(query: String, limit: Int): List<Source> {
        val searchJson = SearchHttpHelpers.getJson(
            client,
            "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/esearch.fcgi?db=pubmed&term=${SearchHttpHelpers.enc(query)}&retmode=json&retmax=$limit&sort=relevance",
        ) ?: return emptyList()
        val idList = searchJson.optJSONObject("esearchresult")?.optJSONArray("idlist") ?: return emptyList()
        val ids = (0 until idList.length()).mapNotNull { idList.optString(it).takeIf { s -> s.isNotBlank() } }
        if (ids.isEmpty()) return emptyList()

        val summaryJson = SearchHttpHelpers.getJson(
            client,
            "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/esummary.fcgi?db=pubmed&id=${ids.joinToString(",")}&retmode=json",
        ) ?: return emptyList()
        val resultObj = summaryJson.optJSONObject("result") ?: return emptyList()

        return ids.mapNotNull { pmid ->
            val rec = resultObj.optJSONObject(pmid) ?: return@mapNotNull null
            val title = SearchHttpHelpers.stripTags(rec.optString("title")).ifBlank { "PubMed PMID $pmid" }
            val journal = rec.optString("fulljournalname").ifBlank { rec.optString("source") }
            val pubDate = rec.optString("pubdate")
            val authorsArr = rec.optJSONArray("authors")
            val firstAuthor = authorsArr?.optJSONObject(0)?.optString("name").orEmpty()
            val snippet = listOf(firstAuthor, journal, pubDate).filter { it.isNotBlank() }.joinToString(" · ")
            val iso = Regex("(\\d{4})\\s+([A-Za-z]{3})(?:\\s+(\\d{1,2}))?").find(pubDate)?.let { m ->
                val monthMap = mapOf(
                    "jan" to "01", "feb" to "02", "mar" to "03", "apr" to "04",
                    "may" to "05", "jun" to "06", "jul" to "07", "aug" to "08",
                    "sep" to "09", "oct" to "10", "nov" to "11", "dec" to "12",
                )
                val mm = monthMap[m.groupValues[2].lowercase()] ?: "01"
                val dd = m.groupValues[3].padStart(2, '0').ifBlank { "01" }
                "${m.groupValues[1]}-$mm-$dd"
            } ?: Regex("\\b(19|20)\\d{2}\\b").find(pubDate)?.value?.let { "$it-01-01" }
            Source(
                title = title,
                url = "https://pubmed.ncbi.nlm.nih.gov/$pmid/",
                snippet = snippet.ifBlank { "PubMed PMID $pmid" },
                sourceEngine = "pubmed",
                published = iso,
            )
        }
    }

    // NEW ENGINE 2: Semantic Scholar Graph API
    private suspend fun semanticScholar(query: String, limit: Int): List<Source> {
        val json = SearchHttpHelpers.getJson(
            client,
            "https://api.semanticscholar.org/graph/v1/paper/search?query=${SearchHttpHelpers.enc(query)}&limit=$limit&fields=title,url,abstract,year,publicationDate,venue,citationCount,authors",
        ) ?: return emptyList()
        val data = json.optJSONArray("data") ?: return emptyList()
        return (0 until data.length()).mapNotNull { i ->
            val p = data.optJSONObject(i) ?: return@mapNotNull null
            val url = p.optString("url").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = p.optString("title").ifBlank { url }
            val abs = p.optString("abstract").takeIf { it.isNotBlank() && it != "null" }
            val cites = p.optInt("citationCount", 0)
            val venue = p.optString("venue")
            val year = p.optInt("year", 0)
            val meta = listOfNotNull(
                venue.takeIf { it.isNotBlank() },
                year.takeIf { it > 0 }?.toString(),
                "$cites citations",
            ).joinToString(" · ")
            Source(
                title = title,
                url = url,
                snippet = (abs?.take(220) ?: meta).ifBlank { "Semantic Scholar paper" },
                sourceEngine = "semanticscholar",
                published = SearchHttpHelpers.isoDate(p.optString("publicationDate"))
                    ?: year.takeIf { it > 0 }?.let { "$it-01-01" },
            )
        }
    }

    // NEW ENGINE 3: DOAJ (Directory of Open Access Journals)
    private suspend fun doaj(query: String, limit: Int): List<Source> {
        val json = SearchHttpHelpers.getJson(
            client,
            "https://doaj.org/api/search/articles/${SearchHttpHelpers.enc(query)}?page=1&pageSize=$limit",
        ) ?: return emptyList()
        val results = json.optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { i ->
            val row = results.optJSONObject(i) ?: return@mapNotNull null
            val bib = row.optJSONObject("bibjson") ?: return@mapNotNull null
            val links = bib.optJSONArray("link")
            val linkUrl = (0 until (links?.length() ?: 0)).firstNotNullOfOrNull { idx ->
                links?.optJSONObject(idx)?.optString("url")?.takeIf { it.startsWith("http") }
            }
            val articleId = row.optString("id")
            val url = linkUrl ?: if (articleId.isNotBlank()) "https://doaj.org/article/$articleId" else return@mapNotNull null
            val title = bib.optString("title").ifBlank { url }
            val journal = bib.optJSONObject("journal")?.optString("title").orEmpty()
            val year = bib.optString("year")
            val abs = bib.optString("abstract").take(220)
            val snippet = abs.ifBlank { listOf(journal, year).filter { it.isNotBlank() }.joinToString(" · ") }
            Source(
                title = title,
                url = url,
                snippet = snippet.ifBlank { "DOAJ Open Access journal article" },
                sourceEngine = "doaj",
                published = if (Regex("\\d{4}").matches(year)) "$year-01-01" else null,
            )
        }
    }

    private suspend fun hackerNews(query: String, limit: Int): List<Source> {
        val json = SearchHttpHelpers.getJson(
            client,
            "https://hn.algolia.com/api/v1/search?query=${SearchHttpHelpers.enc(query)}&hitsPerPage=$limit",
        ) ?: return emptyList()
        val hits = json.optJSONArray("hits") ?: return emptyList()
        return (0 until hits.length()).mapNotNull { i ->
            val hit = hits.optJSONObject(i) ?: return@mapNotNull null
            val objectId = hit.optString("objectID")
            val title = hit.optString("title").ifBlank { hit.optString("story_title") }.ifBlank { "HN item $objectId" }
            val url = hit.optString("url").ifBlank { hit.optString("story_url") }
                .ifBlank { if (objectId.isNotBlank()) "https://news.ycombinator.com/item?id=$objectId" else "" }
            if (url.isBlank()) return@mapNotNull null
            val body = SearchHttpHelpers.stripTags(hit.optString("story_text").ifBlank { hit.optString("comment_text") }).take(210)
            val points = hit.optInt("points", 0)
            val comments = hit.optInt("num_comments", 0)
            Source(
                title = title,
                url = url,
                snippet = body.ifBlank { "$points points · $comments comments · by ${hit.optString("author").ifBlank { "unknown" }}" },
                sourceEngine = "hn",
                published = SearchHttpHelpers.isoDate(hit.optString("created_at")),
            )
        }
    }

    private suspend fun stackOverflow(query: String, limit: Int): List<Source> {
        val json = SearchHttpHelpers.getJson(
            client,
            "https://api.stackexchange.com/2.3/search/advanced?order=desc&sort=relevance&q=${SearchHttpHelpers.enc(query)}&site=stackoverflow&pagesize=$limit&filter=withbody",
        ) ?: return emptyList()
        val items = json.optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val item = items.optJSONObject(i) ?: return@mapNotNull null
            val url = item.optString("link").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = SearchHttpHelpers.stripTags(item.optString("title")).take(160).ifBlank { url }
            val body = SearchHttpHelpers.stripTags(item.optString("body")).take(190)
            val score = item.optInt("score", 0)
            val answers = item.optInt("answer_count", 0)
            Source(
                title = title,
                url = url,
                snippet = "$body · score $score · $answers answers",
                sourceEngine = "stackexchange",
            )
        }
    }

    // NEW ENGINE 4: Reddit JSON search
    private suspend fun reddit(query: String, limit: Int): List<Source> {
        val json = SearchHttpHelpers.getJson(
            client,
            "https://www.reddit.com/search.json?q=${SearchHttpHelpers.enc(query)}&limit=$limit&sort=relevance&type=link",
            mapOf("User-Agent" to SearchHttpHelpers.REDDIT_UA, "Accept" to "application/json"),
        ) ?: return emptyList()
        val children = json.optJSONObject("data")?.optJSONArray("children") ?: return emptyList()
        return (0 until children.length()).mapNotNull { i ->
            val post = children.optJSONObject(i)?.optJSONObject("data") ?: return@mapNotNull null
            val permalink = post.optString("permalink")
            val url = if (permalink.isNotBlank()) "https://www.reddit.com$permalink" else post.optString("url")
            if (url.isBlank()) return@mapNotNull null
            val sub = post.optString("subreddit_name_prefixed")
            val score = post.optInt("score", 0)
            val comments = post.optInt("num_comments", 0)
            val selfText = post.optString("selftext").replace(Regex("\\s+"), " ").trim().take(180)
            val createdSec = post.optDouble("created_utc", 0.0).toLong()
            val pub = if (createdSec > 0L) {
                java.time.Instant.ofEpochSecond(createdSec).toString().take(10)
            } else null
            Source(
                title = post.optString("title").ifBlank { url },
                url = url,
                snippet = listOfNotNull(sub.takeIf { it.isNotBlank() }, "$score pts · $comments comments", selfText.takeIf { it.isNotBlank() }).joinToString(" · "),
                sourceEngine = "reddit",
                published = pub,
            )
        }
    }

    // NEW ENGINE 5: Mastodon Federated Public Search
    private suspend fun mastodon(query: String, limit: Int): List<Source> {
        val instances = listOf("https://mastodon.social", "https://infosec.exchange", "https://fosstodon.org")
        for (base in instances) {
            val json = SearchHttpHelpers.getJson(
                client,
                "$base/api/v2/search?q=${SearchHttpHelpers.enc(query)}&type=statuses&limit=$limit",
            ) ?: continue
            val statuses = json.optJSONArray("statuses") ?: continue
            if (statuses.length() == 0) continue
            return (0 until statuses.length()).mapNotNull { i ->
                val st = statuses.optJSONObject(i) ?: return@mapNotNull null
                val url = st.optString("url").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val acct = st.optJSONObject("account")?.optString("acct").orEmpty()
                val text = SearchHttpHelpers.stripTags(st.optString("content")).take(240)
                if (text.isBlank()) return@mapNotNull null
                Source(
                    title = if (acct.isNotBlank()) "@$acct: ${text.take(64)}" else text.take(64),
                    url = url,
                    snippet = text,
                    sourceEngine = "mastodon",
                    published = SearchHttpHelpers.isoDate(st.optString("created_at")),
                )
            }
        }
        return emptyList()
    }

    // NEW ENGINE 6: Lobsters Search
    private suspend fun lobsters(query: String, limit: Int): List<Source> {
        val html = SearchHttpHelpers.getString(
            client,
            "https://lobste.rs/search?q=${SearchHttpHelpers.enc(query)}&what=stories&order=relevance",
        ) ?: return emptyList()
        val storyRegex = Regex("<a[^>]+class=\"u-url\"[^>]*href=\"([^\"]+)\"[^>]*>([\\s\\S]*?)</a>[\\s\\S]{0,600}?<a[^>]+href=\"(/s/[^\"]+)\"")
        val out = mutableListOf<Source>()
        for (m in storyRegex.findAll(html)) {
            if (out.size >= limit) break
            val targetUrl = m.groupValues[1]
            val title = SearchHttpHelpers.stripTags(m.groupValues[2])
            val discussion = "https://lobste.rs${m.groupValues[3]}"
            val url = if (targetUrl.startsWith("http")) targetUrl else discussion
            if (title.isNotEmpty()) {
                out.add(
                    Source(
                        title = title,
                        url = url,
                        snippet = "Lobsters technical discussion: $discussion",
                        sourceEngine = "lobsters",
                    ),
                )
            }
        }
        return out
    }

    private suspend fun lemmy(query: String, limit: Int): List<Source> {
        val json = SearchHttpHelpers.getJson(
            client,
            "https://lemmy.world/api/v3/search?q=${SearchHttpHelpers.enc(query)}&type_=Posts&limit=$limit",
        ) ?: return emptyList()
        val posts = json.optJSONArray("posts") ?: return emptyList()
        return (0 until posts.length()).mapNotNull { i ->
            val post = posts.optJSONObject(i)?.optJSONObject("post") ?: return@mapNotNull null
            val id = post.optLong("id", 0L)
            val url = post.optString("url").ifBlank { if (id > 0) "https://lemmy.world/post/$id" else "" }
            if (url.isBlank()) return@mapNotNull null
            Source(
                title = post.optString("name").ifBlank { url },
                url = url,
                snippet = SearchHttpHelpers.stripTags(post.optString("body")).take(200).ifBlank { "Lemmy post" },
                sourceEngine = "lemmy",
                published = SearchHttpHelpers.isoDate(post.optString("published")),
            )
        }
    }

    private suspend fun wikidata(query: String, limit: Int): List<Source> {
        val json = SearchHttpHelpers.getJson(
            client,
            "https://www.wikidata.org/w/api.php?action=wbsearchentities&search=${SearchHttpHelpers.enc(query)}&language=en&uselang=en&limit=$limit&format=json&origin=*",
        ) ?: return emptyList()
        val items = json.optJSONArray("search") ?: return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val item = items.optJSONObject(i) ?: return@mapNotNull null
            val id = item.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Source(
                title = item.optString("label").ifBlank { id },
                url = "https://www.wikidata.org/wiki/$id",
                snippet = item.optString("description").ifBlank { "Wikidata entity" },
                sourceEngine = "wikidata",
            )
        }
    }

    private suspend fun openLibrary(query: String, limit: Int): List<Source> {
        val json = SearchHttpHelpers.getJson(
            client,
            "https://openlibrary.org/search.json?q=${SearchHttpHelpers.enc(query)}&limit=$limit&fields=title,key,author_name,first_publish_year",
        ) ?: return emptyList()
        val docs = json.optJSONArray("docs") ?: return emptyList()
        return (0 until docs.length()).mapNotNull { i ->
            val doc = docs.optJSONObject(i) ?: return@mapNotNull null
            val key = doc.optString("key").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val authors = doc.optJSONArray("author_name")?.let { arr ->
                (0 until minOf(2, arr.length())).mapNotNull { arr.optString(it) }.joinToString(", ")
            }.orEmpty()
            val year = doc.optInt("first_publish_year", 0).takeIf { it > 0 }?.toString().orEmpty()
            Source(
                title = doc.optString("title").ifBlank { key },
                url = "https://openlibrary.org$key",
                snippet = listOf(authors, year).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Open Library record" },
                sourceEngine = "openlibrary",
                published = if (year.length == 4) "$year-01-01" else null,
            )
        }
    }

    private suspend fun internetArchive(query: String, limit: Int): List<Source> {
        val json = SearchHttpHelpers.getJson(
            client,
            "https://archive.org/advancedsearch.php?q=${SearchHttpHelpers.enc(query)}&rows=$limit&output=json&fl[]=identifier&fl[]=title&fl[]=year&fl[]=description",
        ) ?: return emptyList()
        val docs = json.optJSONObject("response")?.optJSONArray("docs") ?: return emptyList()
        return (0 until docs.length()).mapNotNull { i ->
            val doc = docs.optJSONObject(i) ?: return@mapNotNull null
            val identifier = doc.optString("identifier").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val desc = doc.optString("description").ifBlank {
                doc.optJSONArray("description")?.optString(0).orEmpty()
            }
            val year = doc.optString("year")
            Source(
                title = SearchHttpHelpers.stripTags(doc.optString("title")).take(150).ifBlank { identifier },
                url = "https://archive.org/details/$identifier",
                snippet = listOf(year, SearchHttpHelpers.stripTags(desc).take(170)).filter { it.isNotBlank() }.joinToString(" · "),
                sourceEngine = "archiveorg",
                published = if (Regex("^\\d{4}$").matches(year)) "$year-01-01" else null,
            )
        }
    }

    private suspend fun wayback(query: String, limit: Int): List<Source> {
        val raw = Regex("https?://[^\\s\"']+|[a-z0-9-]+(?:\\.[a-z0-9-]+)+", RegexOption.IGNORE_CASE).find(query)?.value
            ?: return emptyList()
        val target = if (raw.startsWith("http", ignoreCase = true)) raw else "https://$raw"
        val arr = SearchHttpHelpers.getJsonArray(
            client,
            "https://web.archive.org/cdx/search/cdx?url=${SearchHttpHelpers.enc(target)}&output=json&limit=$limit&filter=statuscode:200&collapse=digest&fl=timestamp,original,mimetype",
        ) ?: return emptyList()
        if (arr.length() < 2) return emptyList()
        return (1 until arr.length()).mapNotNull { i ->
            val row = arr.optJSONArray(i) ?: return@mapNotNull null
            val ts = row.optString(0)
            val original = row.optString(1)
            val mime = row.optString(2)
            if (ts.length < 8 || original.isBlank()) return@mapNotNull null
            val date = "${ts.substring(0, 4)}-${ts.substring(4, 6)}-${ts.substring(6, 8)}"
            Source(
                title = "Wayback $date: $original",
                url = "https://web.archive.org/web/$ts/$original",
                snippet = "Archived copy from $date${if (mime.isNotBlank()) " ($mime)" else ""}",
                sourceEngine = "wayback",
                published = date,
            )
        }
    }

    private suspend fun gdelt(query: String, limit: Int): List<Source> {
        val json = SearchHttpHelpers.getJson(
            client,
            "https://api.gdeltproject.org/api/v2/doc/doc?query=${SearchHttpHelpers.enc(query)}&mode=artlist&maxrecords=${maxOf(3, limit) * 2}&format=json&sort=hybridrel",
        ) ?: return emptyList()
        val articles = json.optJSONArray("articles") ?: return emptyList()
        return (0 until articles.length()).mapNotNull { i ->
            val item = articles.optJSONObject(i) ?: return@mapNotNull null
            val url = item.optString("url").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val stamp = item.optString("seendate")
            val pub = if (Regex("^\\d{8}").containsMatchIn(stamp)) {
                "${stamp.substring(0, 4)}-${stamp.substring(4, 6)}-${stamp.substring(6, 8)}"
            } else SearchHttpHelpers.isoDate(stamp)
            Source(
                title = item.optString("title").ifBlank { url },
                url = url,
                snippet = listOf(item.optString("domain"), item.optString("sourcecountry"), item.optString("language"))
                    .filter { it.isNotBlank() }.joinToString(" · "),
                sourceEngine = "gdelt",
                published = pub,
            )
        }.take(limit)
    }

    private suspend fun ahmia(query: String, limit: Int): List<Source> {
        val html = SearchHttpHelpers.getString(
            client,
            "https://ahmia.fi/search/?q=${SearchHttpHelpers.enc(query)}",
            mapOf("User-Agent" to SearchHttpHelpers.UA, "Accept" to "text/html"),
        ) ?: return emptyList()
        val regex = Regex("<a[^>]+href=\"[^\"]*redirect_url=([^\"&]+)[^\"]*\"[^>]*>([\\s\\S]*?)</a>")
        val out = mutableListOf<Source>()
        for (m in regex.findAll(html)) {
            if (out.size >= limit) break
            val onion = runCatching { URLDecoder.decode(m.groupValues[1], "UTF-8") }.getOrDefault("")
            if (".onion" !in onion) continue
            out.add(
                Source(
                    title = SearchHttpHelpers.stripTags(m.groupValues[2]).ifBlank { onion },
                    url = onion,
                    snippet = "Onion service indexed by Ahmia",
                    sourceEngine = "ahmia",
                ),
            )
        }
        return out
    }

    private suspend fun crtSh(query: String, limit: Int): List<Source> {
        val domain = Regex("[a-z0-9-]+(?:\\.[a-z0-9-]+)+", RegexOption.IGNORE_CASE).find(query.trim())?.value
            ?: return emptyList()
        val arr = SearchHttpHelpers.getJsonArray(client, "https://crt.sh/?q=${SearchHttpHelpers.enc(domain)}&output=json")
            ?: return emptyList()
        val seen = mutableSetOf<String>()
        val out = mutableListOf<Source>()
        for (i in 0 until arr.length()) {
            if (out.size >= limit) break
            val cert = arr.optJSONObject(i) ?: continue
            val name = cert.optString("common_name").trim()
            if (name.isEmpty() || !seen.add(name)) continue
            out.add(
                Source(
                    title = "Certificate: $name",
                    url = "https://crt.sh/?q=${SearchHttpHelpers.enc(name)}",
                    snippet = listOf(cert.optString("issuer_name"), cert.optString("not_before"))
                        .filter { it.isNotBlank() }.joinToString(" · ").take(240),
                    sourceEngine = "crtsh",
                    published = SearchHttpHelpers.isoDate(cert.optString("not_before")),
                ),
            )
        }
        return out
    }
}
