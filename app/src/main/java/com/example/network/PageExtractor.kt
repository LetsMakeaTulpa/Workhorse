package com.example.network

import com.example.domain.PromptFirewall
import com.example.model.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.TimeUnit

data class ExtractionSummary(
    val limit: Int,
    val requested: Int,
    val extracted: Int,
    val chars: Int,
    val failures: List<Pair<String, String>>,
)

class PageExtractor(private val client: OkHttpClient = defaultHttpClient()) {

    companion object {
        const val DEFAULT_EXTRACT_LIMIT = 4
        const val DEFAULT_MAX_CHARS = 6000
        private const val THIN_PAGE_CHARS = 120
        private const val MAX_PAGE_BYTES = 2_000_000L
        private const val UA = "Mozilla/5.0 (compatible; FieldworkBot/1.0)"

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        private val ENTITIES = mapOf(
            "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'",
            "nbsp" to " ", "ndash" to "–", "mdash" to "—", "hellip" to "…",
            "rsquo" to "’", "lsquo" to "‘", "ldquo" to "“", "rdquo" to "”",
            "middot" to "·", "copy" to "©",
        )

        private val ENTITY_REGEX = Regex("&(#x?[0-9a-fA-F]+|[a-zA-Z]+);")
        private val NOISE_PAIR = Regex("<(script|style|noscript|template|svg|canvas|iframe)\\b[^>]*>[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE)
        private val NOISE_SELF = Regex("<(script|style|noscript|template|svg|canvas|iframe)\\b[^>]*/?>", RegexOption.IGNORE_CASE)
        private val HEAD_TAG = Regex("<head\\b[^>]*>[\\s\\S]*?</head>", RegexOption.IGNORE_CASE)
        private val BLOCK_PATTERN = Regex("</?(?:p|div|section|article|main|header|footer|aside|nav|li|ul|ol|tr|td|th|table|blockquote|pre|h[1-6]|figure|figcaption|dt|dd|dl|br|hr|form|fieldset|details|summary)\\b[^>]*>", RegexOption.IGNORE_CASE)
        private val ARTICLE_OR_MAIN = Regex("<(article|main)\\b[^>]*>([\\s\\S]*?)</\\1>", RegexOption.IGNORE_CASE)
        private val BOILERPLATE = Regex("^(?:skip to (?:main )?content|accept (?:all )?cookies|cookie (?:policy|settings)|we use cookies.*|sign in|log in|subscribe|newsletter|advertisement|share (?:this|on)\\b.*|menu|search|home)$", RegexOption.IGNORE_CASE)

        fun decodeEntities(input: String): String =
            ENTITY_REGEX.replace(input) { match ->
                val body = match.groupValues[1]
                if (body.startsWith('#')) {
                    val hex = body.length > 1 && (body[1] == 'x' || body[1] == 'X')
                    val digits = if (hex) body.drop(2) else body.drop(1)
                    val code = digits.toIntOrNull(if (hex) 16 else 10)
                    if (code != null && code in 1..0x10FFFF) {
                        String(Character.toChars(code))
                    } else match.value
                } else {
                    ENTITIES[body.lowercase()] ?: match.value
                }
            }

        fun htmlToText(html: String): Pair<String, Int> {
            val (sanitizedHtml, strippedHidden) = PromptFirewall.sanitizeHtmlFragment(html)
            val withoutNoise = sanitizedHtml
                .replace(NOISE_PAIR, " ")
                .replace(NOISE_SELF, " ")
                .replace(HEAD_TAG, " ")
            val flattened = withoutNoise.replace(BLOCK_PATTERN, "\n")
            val lines = flattened.replace(Regex("<[^>]*>"), " ")
                .lines()
                .map { decodeEntities(it).replace(Regex("[ \\t\\u000B\\f\\u00A0]+"), " ").trim() }
                .filter { it.isNotEmpty() && !BOILERPLATE.matches(it) }
            return lines.joinToString("\n") to strippedHidden
        }

        fun capText(text: String, maxChars: Int = DEFAULT_MAX_CHARS): String {
            if (text.length <= maxChars) return text
            val slice = text.take(maxChars)
            val cut = maxOf(slice.lastIndexOf("\n\n"), slice.lastIndexOf(". "), slice.lastIndexOf(' '))
            val trimmed = if (cut > maxChars * 0.6) slice.take(cut) else slice
            return "${trimmed.trimEnd()}…"
        }

        fun extractFromHtml(html: String, maxChars: Int = DEFAULT_MAX_CHARS): Pair<String, Int> {
            val (whole, wholeStripped) = htmlToText(html)
            var best = ""
            var bestStripped = wholeStripped
            for (match in ARTICLE_OR_MAIN.findAll(html)) {
                val (inner, innerStripped) = htmlToText(match.groupValues[2])
                if (inner.length >= 400 && inner.length < whole.length && inner.length > best.length) {
                    best = inner
                    bestStripped = maxOf(wholeStripped, innerStripped)
                }
            }
            return capText(best.ifEmpty { whole }, maxChars) to bestStripped
        }

        fun isExtractableUrl(raw: String): Boolean {
            return try {
                val uri = URI(raw)
                val scheme = uri.scheme?.lowercase()
                val host = uri.host?.lowercase() ?: return false
                if (scheme != "http" && scheme != "https") return false
                if (host.endsWith(".onion")) return false
                if (host == "localhost" || host.startsWith("127.") || host == "0.0.0.0" || host.startsWith("[::1]")) {
                    return false
                }
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    private suspend fun fetchPlain(url: String, maxChars: Int): Triple<String, String, Int> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "text/html,application/xhtml+xml,text/plain;q=0.9,*/*;q=0.1")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("http ${resp.code}")
            val type = resp.header("Content-Type")?.lowercase().orEmpty()
            if ("pdf" in type || type.startsWith("image/") || "octet-stream" in type) {
                error("unreadable content type ${type.substringBefore(';')}")
            }
            val length = resp.header("Content-Length")?.toLongOrNull() ?: 0L
            if (length > MAX_PAGE_BYTES) error("page too large ($length bytes)")
            val body = resp.body?.string().orEmpty().take(MAX_PAGE_BYTES.toInt())
            val isHtml = "html" in type || Regex("<html|<body|<p\\b", RegexOption.IGNORE_CASE).containsMatchIn(body)
            val (rawText, hiddenStripped) = if (isHtml) {
                extractFromHtml(body, maxChars)
            } else {
                capText(body.replace("\r\n", "\n").trim(), maxChars) to 0
            }
            if (rawText.length < THIN_PAGE_CHARS) error("page text too thin (${rawText.length} chars)")
            Triple(rawText, "fetch", hiddenStripped)
        }
    }

    private suspend fun scrapeWithFirecrawl(url: String, apiKey: String, maxChars: Int): Triple<String, String, Int> = withContext(Dispatchers.IO) {
        val payload = JSONObject()
            .put("url", url)
            .put("formats", listOf("markdown"))
            .put("onlyMainContent", true)
            .toString()
        val req = Request.Builder()
            .url("https://api.firecrawl.dev/v1/scrape")
            .header("Authorization", "Bearer $apiKey")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("firecrawl http ${resp.code}")
            val json = JSONObject(resp.body?.string().orEmpty())
            val data = json.optJSONObject("data")
            val raw = (data?.optString("markdown")?.takeIf { it.isNotBlank() }
                ?: data?.optString("content").orEmpty())
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()
            if (raw.isBlank()) error("firecrawl returned no text")
            Triple(capText(raw, maxChars), "firecrawl", 0)
        }
    }

    suspend fun extractTopSources(
        results: List<Source>,
        limit: Int = DEFAULT_EXTRACT_LIMIT,
        maxChars: Int = DEFAULT_MAX_CHARS,
        firecrawlKey: String? = null,
    ): Pair<List<Source>, ExtractionSummary> = coroutineScope {
        val targets = results.filter { isExtractableUrl(it.url) }.take(limit)
        val extracted = mutableMapOf<String, Pair<String, String>>() // url -> text, source
        val hiddenStrippedByUrl = mutableMapOf<String, Int>()
        val failures = mutableListOf<Pair<String, String>>()

        targets.map { target ->
            async {
                runCatching {
                    fetchPlain(target.url, maxChars)
                }.recoverCatching { plainErr ->
                    if (!firecrawlKey.isNullOrBlank()) {
                        scrapeWithFirecrawl(target.url, firecrawlKey, maxChars)
                    } else {
                        throw plainErr
                    }
                }.onSuccess { (text, src, hiddenCount) ->
                    synchronized(extracted) {
                        extracted[target.url] = text to src
                        hiddenStrippedByUrl[target.url] = hiddenCount
                    }
                }.onFailure { err ->
                    synchronized(failures) {
                        failures.add(target.url to (err.message ?: "error").take(120))
                    }
                }
            }
        }.awaitAll()

        val updated = results.map { source ->
            val hit = extracted[source.url]
            val withPage = if (hit != null) {
                source.copy(content = hit.first, contentSource = hit.second)
            } else source
            // Run PromptFirewall on every source before returning
            val initialHidden = hiddenStrippedByUrl[source.url] ?: 0
            val sanitized = PromptFirewall.sanitizeSource(withPage)
            if (initialHidden > 0 && sanitized.firewallFlag != null) {
                val combinedStripped = sanitized.firewallFlag.strippedCount + initialHidden
                sanitized.copy(
                    firewallFlag = sanitized.firewallFlag.copy(
                        strippedCount = combinedStripped,
                        summary = sanitized.firewallFlag.summary.ifBlank {
                            "Firewall stripped $initialHidden hidden HTML comment/tag element(s)"
                        },
                    ),
                )
            } else {
                sanitized
            }
        }

        val totalChars = extracted.values.sumOf { it.first.length }
        updated to ExtractionSummary(
            limit = limit,
            requested = targets.size,
            extracted = extracted.size,
            chars = totalChars,
            failures = failures.toList(),
        )
    }
}
