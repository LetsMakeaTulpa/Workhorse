package com.example.network

import com.example.domain.PromptFirewall
import com.example.domain.ProviderKeyParser
import com.example.model.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class KeyedSearchEngines(private val client: OkHttpClient) {

    fun keyCandidates(keys: Map<String, String>, baseName: String): List<String> {
        return ProviderKeyParser.providerKeyNames(keys.keys, baseName)
            .mapNotNull { keys[it]?.trim()?.takeIf { v -> v.isNotEmpty() } }
            .distinct()
    }

    private suspend fun <T> withRotation(candidates: List<String>, block: suspend (String) -> T): T {
        var lastError: Throwable? = null
        for (candidate in candidates) {
            try {
                return block(candidate)
            } catch (t: Throwable) {
                lastError = t
            }
        }
        throw lastError ?: IllegalStateException("no key available")
    }

    suspend fun search(engineId: String, query: String, limit: Int, keys: Map<String, String>): List<Source> {
        val safeLimit = limit.coerceIn(1, 20)
        val raw = when (engineId) {
            "google" -> google(query, safeLimit, keys)
            "exa" -> exa(query, safeLimit, keys)
            "tavily" -> tavily(query, safeLimit, keys)
            "firecrawl" -> firecrawl(query, safeLimit, keys)
            "searxng" -> searxng(query, safeLimit, keys)
            "shodan" -> shodan(query, safeLimit, keys)
            "urlscan" -> urlscan(query, safeLimit, keys)
            "grepapp" -> grepApp(query, safeLimit, keys)
            else -> emptyList()
        }
        return raw.filter { it.url.isNotBlank() }.map { PromptFirewall.sanitizeSource(it) }
    }

    private suspend fun google(query: String, limit: Int, keys: Map<String, String>): List<Source> = withContext(Dispatchers.IO) {
        val key = keyCandidates(keys, "GOOGLE_API_KEY").firstOrNull() ?: error("GOOGLE_API_KEY missing")
        val cx = keyCandidates(keys, "GOOGLE_CSE_ID").firstOrNull() ?: error("GOOGLE_CSE_ID missing")
        val url = "https://www.googleapis.com/customsearch/v1?key=${SearchHttpHelpers.enc(key)}&cx=${SearchHttpHelpers.enc(cx)}&q=${SearchHttpHelpers.enc(query)}&num=${minOf(10, limit)}"
        val req = Request.Builder().url(url).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("google http ${resp.code}")
            val items = JSONObject(resp.body?.string().orEmpty()).optJSONArray("items") ?: return@withContext emptyList()
            (0 until items.length()).mapNotNull { i ->
                val item = items.optJSONObject(i) ?: return@mapNotNull null
                val link = item.optString("link").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                Source(
                    title = item.optString("title").ifBlank { link },
                    url = link,
                    snippet = item.optString("snippet"),
                    sourceEngine = "google",
                )
            }
        }
    }

    private suspend fun exa(query: String, limit: Int, keys: Map<String, String>): List<Source> {
        val candidates = keyCandidates(keys, "EXA_API_KEY")
        if (candidates.isEmpty()) error("EXA_API_KEY missing")
        return withRotation(candidates) { key ->
            withContext(Dispatchers.IO) {
                val payload = JSONObject()
                    .put("query", query)
                    .put("numResults", maxOf(5, limit))
                    .put("type", "auto")
                    .put("contents", JSONObject().put("text", JSONObject().put("maxCharacters", 500)))
                    .toString()
                val req = Request.Builder()
                    .url("https://api.exa.ai/search")
                    .header("x-api-key", key)
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("exa http ${resp.code}")
                    val rows = JSONObject(resp.body?.string().orEmpty()).optJSONArray("results") ?: return@withContext emptyList()
                    (0 until rows.length()).mapNotNull { i ->
                        val item = rows.optJSONObject(i) ?: return@mapNotNull null
                        val url = item.optString("url").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        Source(
                            title = item.optString("title").ifBlank { url },
                            url = url,
                            snippet = item.optString("text").ifBlank { item.optString("summary") }.take(320),
                            sourceEngine = "exa",
                            published = SearchHttpHelpers.isoDate(item.optString("publishedDate").ifBlank { item.optString("published_date") }),
                        )
                    }
                }
            }
        }
    }

    private suspend fun tavily(query: String, limit: Int, keys: Map<String, String>): List<Source> {
        val candidates = keyCandidates(keys, "TAVILY_API_KEY")
        if (candidates.isEmpty()) error("TAVILY_API_KEY missing")
        return withRotation(candidates) { key ->
            withContext(Dispatchers.IO) {
                val payload = JSONObject()
                    .put("api_key", key)
                    .put("query", query)
                    .put("max_results", limit)
                    .put("search_depth", "advanced")
                    .toString()
                val req = Request.Builder()
                    .url("https://api.tavily.com/search")
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("tavily http ${resp.code}")
                    val rows = JSONObject(resp.body?.string().orEmpty()).optJSONArray("results") ?: return@withContext emptyList()
                    (0 until rows.length()).mapNotNull { i ->
                        val item = rows.optJSONObject(i) ?: return@mapNotNull null
                        val url = item.optString("url").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        Source(
                            title = item.optString("title").ifBlank { url },
                            url = url,
                            snippet = item.optString("content").ifBlank { item.optString("raw_content") }.take(320),
                            sourceEngine = "tavily",
                            published = SearchHttpHelpers.isoDate(item.optString("published_date").ifBlank { item.optString("publishedDate") }),
                        )
                    }
                }
            }
        }
    }

    private suspend fun firecrawl(query: String, limit: Int, keys: Map<String, String>): List<Source> {
        val candidates = keyCandidates(keys, "FIRECRAWL_API_KEY")
        if (candidates.isEmpty()) error("FIRECRAWL_API_KEY missing")
        return withRotation(candidates) { key ->
            withContext(Dispatchers.IO) {
                val payload = JSONObject()
                    .put("query", query)
                    .put("limit", minOf(10, limit))
                    .toString()
                val req = Request.Builder()
                    .url("https://api.firecrawl.dev/v1/search")
                    .header("Authorization", "Bearer $key")
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("firecrawl http ${resp.code}")
                    val root = JSONObject(resp.body?.string().orEmpty())
                    val rows = root.optJSONArray("data") ?: root.optJSONArray("results") ?: return@withContext emptyList()
                    (0 until rows.length()).mapNotNull { i ->
                        val item = rows.optJSONObject(i) ?: return@mapNotNull null
                        val url = item.optString("url").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        Source(
                            title = item.optString("title").ifBlank { url },
                            url = url,
                            snippet = item.optString("description").ifBlank { item.optString("markdown") }.take(320),
                            sourceEngine = "firecrawl",
                        )
                    }
                }
            }
        }
    }

    private suspend fun searxng(query: String, limit: Int, keys: Map<String, String>): List<Source> = withContext(Dispatchers.IO) {
        val rawUrls = keys["SEARXNG_URL"]?.split(',')?.map { it.trim().trimEnd('/') }?.filter { it.isNotEmpty() }.orEmpty()
        if (rawUrls.isEmpty()) error("SEARXNG_URL missing")
        for (base in rawUrls) {
            val req = Request.Builder()
                .url("$base/search?q=${SearchHttpHelpers.enc(query)}&format=json&safesearch=0")
                .header("User-Agent", SearchHttpHelpers.UA)
                .build()
            val list = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val rows = JSONObject(resp.body?.string().orEmpty()).optJSONArray("results") ?: return@use emptyList()
                    (0 until minOf(limit, rows.length())).mapNotNull { i ->
                        val item = rows.optJSONObject(i) ?: return@mapNotNull null
                        val url = item.optString("url").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        Source(
                            title = item.optString("title").ifBlank { url },
                            url = url,
                            snippet = item.optString("content").take(300),
                            sourceEngine = "searxng",
                            published = SearchHttpHelpers.isoDate(item.optString("publishedDate")),
                        )
                    }
                }
            }.getOrDefault(emptyList())
            if (list.isNotEmpty()) return@withContext list
        }
        emptyList()
    }

    private suspend fun shodan(query: String, limit: Int, keys: Map<String, String>): List<Source> = withContext(Dispatchers.IO) {
        val key = keyCandidates(keys, "SHODAN_API_KEY").firstOrNull() ?: error("SHODAN_API_KEY missing")
        val req = Request.Builder()
            .url("https://api.shodan.io/shodan/host/search?key=${SearchHttpHelpers.enc(key)}&query=${SearchHttpHelpers.enc(query)}&minify=true")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("shodan http ${resp.code}")
            val matches = JSONObject(resp.body?.string().orEmpty()).optJSONArray("matches") ?: return@withContext emptyList()
            (0 until minOf(limit, matches.length())).mapNotNull { i ->
                val m = matches.optJSONObject(i) ?: return@mapNotNull null
                val ip = m.optString("ip_str").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val port = m.optInt("port", 0).takeIf { it > 0 }?.toString().orEmpty()
                val hostnames = m.optJSONArray("hostnames")?.optString(0).orEmpty()
                val product = m.optString("product")
                val label = hostnames.ifBlank { ip }
                val meta = listOf(m.optString("org"), product, m.optString("country_name")).filter { it.isNotBlank() }.joinToString(" · ")
                val banner = m.optString("data").replace(Regex("\\s+"), " ").trim().take(200)
                Source(
                    title = "$label${if (port.isNotEmpty()) ":$port" else ""}${if (product.isNotBlank()) " ($product)" else ""}",
                    url = "https://www.shodan.io/host/${SearchHttpHelpers.enc(ip)}",
                    snippet = listOf(meta, banner).filter { it.isNotBlank() }.joinToString(" — ").take(320).ifBlank { "Shodan host $ip" },
                    sourceEngine = "shodan",
                )
            }
        }
    }

    private suspend fun urlscan(query: String, limit: Int, keys: Map<String, String>): List<Source> = withContext(Dispatchers.IO) {
        val key = keyCandidates(keys, "URLSCAN_API_KEY").firstOrNull()
        val reqBuilder = Request.Builder()
            .url("https://urlscan.io/api/v1/search/?q=${SearchHttpHelpers.enc(query)}&size=${minOf(20, limit)}")
        if (!key.isNullOrBlank()) reqBuilder.header("API-Key", key)
        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) error("urlscan http ${resp.code}")
            val results = JSONObject(resp.body?.string().orEmpty()).optJSONArray("results") ?: return@withContext emptyList()
            (0 until minOf(limit, results.length())).mapNotNull { i ->
                val item = results.optJSONObject(i) ?: return@mapNotNull null
                val page = item.optJSONObject("page")
                val task = item.optJSONObject("task")
                val url = page?.optString("url")?.takeIf { it.isNotBlank() }
                    ?: task?.optString("uuid")?.takeIf { it.isNotBlank() }?.let { "https://urlscan.io/result/$it/" }
                    ?: return@mapNotNull null
                Source(
                    title = page?.optString("title").orEmpty().ifBlank { page?.optString("domain").orEmpty() }.ifBlank { "urlscan result" },
                    url = url,
                    snippet = "${page?.optString("domain").orEmpty()} · ${task?.optString("time").orEmpty()}".trim(),
                    sourceEngine = "urlscan",
                    published = SearchHttpHelpers.isoDate(task?.optString("time")),
                )
            }
        }
    }

    private suspend fun grepApp(query: String, limit: Int, keys: Map<String, String>): List<Source> = withContext(Dispatchers.IO) {
        val mirror = keys["GREPAPP_BASE_URL"]?.trim()?.trimEnd('/').takeIf { !it.isNullOrBlank() } ?: "https://grep.app"
        val cookie = keyCandidates(keys, "GREPAPP_COOKIE").firstOrNull()
        val reqBuilder = Request.Builder()
            .url("$mirror/api/search?q=${SearchHttpHelpers.enc(query)}&page=1")
            .header("User-Agent", SearchHttpHelpers.UA)
            .header("Accept", "application/json")
        if (!cookie.isNullOrBlank()) reqBuilder.header("Cookie", cookie)
        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) error("grepapp http ${resp.code}")
            val hits = JSONObject(resp.body?.string().orEmpty())
                .optJSONObject("hits")
                ?.optJSONArray("hits")
                ?: return@withContext emptyList()
            (0 until minOf(limit, hits.length())).mapNotNull { i ->
                val hit = hits.optJSONObject(i) ?: return@mapNotNull null
                val repo = SearchHttpHelpers.stripTags(hit.optJSONObject("repo")?.optString("raw").orEmpty())
                val path = SearchHttpHelpers.stripTags(hit.optJSONObject("path")?.optString("raw").orEmpty())
                val branch = SearchHttpHelpers.stripTags(hit.optJSONObject("branch")?.optString("raw").orEmpty()).ifBlank { "main" }
                val snippet = SearchHttpHelpers.stripTags(hit.optJSONObject("content")?.optString("snippet").orEmpty())
                if (repo.isBlank() || path.isBlank()) return@mapNotNull null
                val url = if ('/' in repo) {
                    "https://github.com/$repo/blob/${SearchHttpHelpers.enc(branch)}/${path.trimStart('/')}"
                } else {
                    "https://grep.app/search?q=${SearchHttpHelpers.enc(repo)}"
                }
                Source(
                    title = "$repo/$path",
                    url = url,
                    snippet = snippet.take(300).ifBlank { "Code match in $repo" },
                    sourceEngine = "grepapp",
                )
            }
        }
    }
}
