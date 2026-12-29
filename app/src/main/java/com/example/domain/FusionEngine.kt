package com.example.domain

import com.example.model.DroppedResult
import com.example.model.LaneYield
import com.example.model.ScoreTerms
import com.example.model.Source
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class QueryIntent(
    val fresh: Double = 0.0,
    val evergreen: Double = 0.0,
    val semantic: Double = 0.0,
    val navigational: Double = 0.0,
)

data class FusionOptions(
    val limit: Int = 40,
    val perDomain: Int = 2,
    val relativeGate: Double = 0.35,
    val agreement: Double = 0.02,
    val k: Int = 60,
    val perEngine: Int = 10,
    val nowMs: Long = System.currentTimeMillis(),
    val weightsOverride: Map<String, Double>? = null,
    val useRecency: Boolean = true,
    val forceFresh: Boolean = false,
    val recencyGain: Double = 1.2,
    val relevanceExponent: Double = 1.5,
)

data class FusionOutcome(
    val results: List<Source>,
    val laneYield: List<LaneYield>,
    val relaxed: Boolean,
)

object FusionEngine {

    private const val DAY_MS = 86_400_000.0

    private val STOP = setOf(
        "the", "a", "an", "of", "in", "to", "for", "and", "or", "on", "with", "how",
        "what", "why", "is", "are", "was", "vs", "my", "me", "it", "that", "this",
        "does", "do", "can", "using", "use", "about", "from", "by", "at", "as", "if",
        "then", "than",
    )

    private val DORK_OPERATOR = Regex(
        "\\b(?:site|inurl|intitle|allintitle|intext|filetype|ext|related|link|cache|before|after):\\S+",
        RegexOption.IGNORE_CASE,
    )

    private val TOKEN_REGEX = Regex("[a-z0-9][a-z0-9.+#_-]{1,}")
    private val DOI_REGEX = Regex("10\\.\\d{4,9}/[^\\s?#&]+", RegexOption.IGNORE_CASE)

    private val FRESH_WORDS = setOf(
        "latest", "newest", "recent", "recently", "today", "tonight", "yesterday",
        "news", "breaking", "current", "currently", "live", "update", "updated",
        "release", "released", "launched", "launch", "changelog", "roadmap", "price",
        "pricing", "funding", "outage", "incident", "election",
    )

    private val EVERGREEN_WORDS = setOf(
        "history", "historical", "origin", "origins", "definition", "define", "meaning",
        "theory", "classic", "fundamental", "fundamentals", "biography", "ancient",
        "medieval", "century",
    )

    private val SEMANTIC_WORDS = setOf(
        "why", "how", "compare", "comparison", "versus", "relationship", "relate",
        "related", "difference", "between", "explain", "influence", "impact", "effect",
        "trend", "landscape", "overview", "state",
    )

    private val TECH = listOf(
        "python", "rust", "javascript", "typescript", "sql", "postgres", "postgresql",
        "docker", "kubernetes", "api", "regex", "library", "npm", "pip", "function",
        "bug", "c++", "java", "linux", "git", "css", "react", "node", "kotlin", "android",
    )
    private val BIO = listOf(
        "protein", "gene", "cell", "clinical", "patient", "disease", "drug", "crispr",
        "mrna", "cancer", "antibody", "assay", "virus", "genome", "trial", "pubmed",
    )
    private val SCHOLAR = listOf(
        "paper", "study", "dataset", "benchmark", "thesis", "journal", "survey",
        "citation", "doi", "arxiv", "literature", "review", "algorithm", "model",
    )
    private val INTEL = listOf(
        "cve", "vulnerability", "exploit", "breach", "leak", "shodan", "osint",
        "dork", "subdomain", "malware", "ransomware", "exposed", "scan",
    )
    private val COMMUNITY_TERMS = listOf(
        "opinion", "experience", "discussion", "recommend", "reddit", "hn", "mastodon",
        "thread", "community", "consensus", "drama", "review",
    )
    private val ENCYCLOPEDIC = listOf("what", "who", "when", "where", "history", "define", "definition", "meaning")

    fun stripDorkOperators(query: String): String {
        return query
            .replace(DORK_OPERATOR, " ")
            .replace(Regex("\\b(?:OR|AND)\\b", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("[-()\"']"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun tokens(value: String): List<String> {
        val raw = TOKEN_REGEX.findAll(value.lowercase()).map { it.value }.filterNot { it in STOP }.toList()
        return raw.flatMap { token ->
            if ('.' in token) {
                listOf(token) + token.split('.').filter { it.length > 1 }
            } else {
                listOf(token)
            }
        }
    }

    fun canonicalUrl(url: String): String {
        return try {
            val uri = URI(url.trim())
            val host = (uri.host ?: "").removePrefix("www.").lowercase()
            if (host.isBlank()) return url.trim().lowercase()
            var path = (uri.rawPath ?: "").replace(Regex("/+$"), "")
            if (host == "arxiv.org" && path.startsWith("/abs/")) {
                path = path.replaceFirst("/abs/", "/pdf/")
            }
            val drop = setOf("utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "ref", "fbclid", "gclid")
            val query = (uri.rawQuery ?: "")
                .split('&')
                .filter { it.isNotBlank() }
                .map { param ->
                    val idx = param.indexOf('=')
                    if (idx > 0) param.substring(0, idx) to param.substring(idx + 1) else param to ""
                }
                .filterNot { (k, _) -> k.lowercase() in drop }
                .sortedBy { it.first }
                .joinToString("&") { (k, v) -> if (v.isEmpty()) k else "$k=$v" }
            buildString {
                append(host)
                append(path)
                if (query.isNotEmpty()) append("?").append(query)
            }
        } catch (_: Exception) {
            url.trim().lowercase()
        }
    }

    private fun doiOf(url: String): String? {
        val match = DOI_REGEX.find(url)?.value ?: return null
        return match.lowercase().trimEnd('.', ',', ';')
    }

    private fun jaccard(a: Set<String>, b: Set<String>): Double {
        val intersection = a.count { it in b }
        val union = (a + b).size.coerceAtLeast(1)
        return intersection.toDouble() / union.toDouble()
    }

    fun parseDateMillis(raw: String?): Long? {
        val s = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return try {
            Instant.parse(s).toEpochMilli()
        } catch (_: Exception) {
            try {
                LocalDate.parse(s.take(10)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            } catch (_: Exception) {
                null
            }
        }
    }

    fun queryIntent(query: String, nowMs: Long = System.currentTimeMillis()): QueryIntent {
        val lower = query.lowercase()
        val words = tokens(lower).toSet()

        val year = Regex("\\b(20\\d{2})\\b").find(lower)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val currentYear = Instant.ofEpochMilli(nowMs).atOffset(ZoneOffset.UTC).year

        val quoted = Regex("\"[^\"]+\"").containsMatchIn(query)
        val identifier =
            Regex("\\b(?:cve-\\d{4}-\\d+|ipv[46]|\\d{1,3}(?:\\.\\d{1,3}){3})\\b", RegexOption.IGNORE_CASE).containsMatchIn(query) ||
                Regex("\\b(?:site|inurl|intitle|filetype|ext|before|after):", RegexOption.IGNORE_CASE).containsMatchIn(query) ||
                Regex("\\b[a-z0-9-]+\\.[a-z]{2,6}\\b", RegexOption.IGNORE_CASE).containsMatchIn(lower) ||
                Regex("\\(\\)|\\w+_\\w+").containsMatchIn(query)

        val datedYear = year >= currentYear - 2 && !identifier

        val fresh = min(
            1.0,
            (if (words.any { it in FRESH_WORDS }) 0.7 else 0.0) +
                (if (datedYear) 0.5 else 0.0) +
                (if (Regex("\\b(?:this|last|past)\\s+(?:week|month|year)\\b").containsMatchIn(lower)) 0.4 else 0.0),
        )
        val evergreen = if (words.any { it in EVERGREEN_WORDS }) 1.0 else 0.0
        val semantic = min(
            1.0,
            (if (words.any { it in SEMANTIC_WORDS }) 0.6 else 0.0) +
                (if (query.trim().split(Regex("\\s+")).size >= 8) 0.4 else 0.0) +
                (if (Regex("^(?:why|how|what|when|which|who|does|is|are|can|should|would)\\b", RegexOption.IGNORE_CASE).containsMatchIn(query.trim())) 0.3 else 0.0),
        )
        val navigational = min(1.0, (if (quoted) 0.5 else 0.0) + (if (identifier) 0.7 else 0.0))

        return QueryIntent(fresh = fresh, evergreen = evergreen, semantic = semantic, navigational = navigational)
    }

    fun recencyWeight(published: String?, freshness: Double, nowMs: Long = System.currentTimeMillis()): Double {
        if (freshness <= 0.0 || published.isNullOrBlank()) return 0.0
        val at = parseDateMillis(published) ?: return 0.0
        val ageDays = max(0.0, (nowMs - at) / DAY_MS)
        val decay = when {
            ageDays <= 30.0 -> 1.0
            ageDays <= 180.0 -> 0.65
            ageDays <= 730.0 -> 0.35
            else -> 0.12
        }
        return freshness * decay
    }

    fun archiveIntent(query: String, intent: QueryIntent = queryIntent(query)): Boolean {
        if (intent.evergreen >= 0.5) return true
        val text = query.lowercase().replace(Regex("\\b(?:cve-\\d{4}-\\d+|ipv[46]|\\d{1,3}(?:\\.\\d{1,3}){3})\\b"), " ")
        val phrasing = Regex("\\b(?:as of|at the time|back then|previously|used to|no longer|snapshot|archived?|looked like)\\b").containsMatchIn(text)
        val dated = phrasing || Regex("\\b(?:in|from|during|circa|before|after)\\b[^.]{0,12}\\b(?:19|20)\\d{2}\\b").containsMatchIn(text)
        val locator = Regex("https?://|\\b(?:site|inurl):|\\b[a-z0-9-]+\\.[a-z]{2,6}\\b").containsMatchIn(text)
        return dated && locator
    }

    private fun clampWeight(value: Double, lo: Double = 0.25, hi: Double = 1.6): Double = max(lo, min(hi, value))

    fun engineWeights(query: String, nowMs: Long = System.currentTimeMillis(), character: Boolean = true): Map<String, Double> {
        val lower = query.lowercase()
        val words = tokens(query).toSet()
        fun has(terms: List<String>) = terms.any { it in lower || it in words }
        val intent = queryIntent(query, nowMs)

        val weights = mutableMapOf(
            "duckduckgo" to 1.25,
            "wikipedia" to if (has(ENCYCLOPEDIC)) 1.3 else 0.7,
            "hn" to 0.85,
            "stackexchange" to 0.9,
            "github" to 0.85,
            "arxiv" to 0.8,
            "openalex" to 0.7,
            "crossref" to 0.7,
            "semanticscholar" to 0.85,
            "pubmed" to 0.75,
            "doaj" to 0.7,
            "reddit" to 0.8,
            "mastodon" to 0.6,
            "lobsters" to 0.75,
            "brave" to 1.1,
            "google" to 1.2,
            "exa" to 1.2,
            "tavily" to 1.1,
            "searxng" to 1.0,
            "firecrawl" to 0.9,
            "europepmc" to 0.9,
            "openlibrary" to 0.55,
            "archiveorg" to 0.7,
            "wayback" to 0.75,
            "gdelt" to 1.0,
            "lemmy" to 0.55,
            "wikidata" to 0.55,
            "crtsh" to 0.5,
            "ahmia" to 0.8,
            "shodan" to 0.8,
            "urlscan" to 0.75,
            "grepapp" to 1.0,
        )

        if (has(TECH)) {
            weights["stackexchange"] = 1.5
            weights["github"] = 1.35
            weights["grepapp"] = 1.3
            weights["hn"] = 1.15
            weights["lobsters"] = 1.2
            weights["reddit"] = 0.95
            weights["arxiv"] = 0.9
        }
        if (has(BIO)) {
            weights["pubmed"] = 1.55
            weights["europepmc"] = 1.5
            weights["semanticscholar"] = 1.2
            weights["openalex"] = 1.05
            weights["crossref"] = 0.95
            weights["doaj"] = 0.9
        }
        if (has(SCHOLAR)) {
            weights["semanticscholar"] = 1.35
            weights["arxiv"] = 1.3
            weights["openalex"] = 1.25
            weights["crossref"] = 1.15
            weights["doaj"] = 1.1
            weights["pubmed"] = 1.0
        }
        if (has(COMMUNITY_TERMS)) {
            weights["reddit"] = 1.25
            weights["hn"] = 1.15
            weights["lobsters"] = 1.05
            weights["mastodon"] = 0.9
            weights["lemmy"] = 0.85
        }
        if (archiveIntent(query, intent)) {
            weights["wayback"] = 1.35
            weights["archiveorg"] = 1.15
        }
        if (has(INTEL)) {
            weights["duckduckgo"] = 1.4
            weights["github"] = 1.25
            weights["shodan"] = 1.25
            weights["crtsh"] = 1.15
            weights["hn"] = 1.05
            weights["mastodon"] = 0.85
        }

        if (!character) return weights
        weights["exa"] = clampWeight((weights["exa"] ?: 1.2) + 0.45 * intent.semantic - 0.5 * intent.navigational - 0.2 * intent.fresh)
        weights["tavily"] = clampWeight((weights["tavily"] ?: 1.1) + 0.45 * intent.fresh)
        return weights
    }

    fun termCoverage(query: String, item: Source, df: Map<String, Int>, total: Int): Double {
        val queryTokens = tokens(query)
        if (queryTokens.isEmpty()) return 0.5
        val title = item.title.lowercase()
        val haystack = "$title ${item.snippet.lowercase()}"
        fun idf(token: String) = ln(1.0 + total.toDouble() / (1.0 + (df[token] ?: 0).toDouble()))
        var matched = 0.0
        var available = 0.0
        for (token in queryTokens) {
            val w = idf(token)
            available += w
            if (token in haystack) {
                matched += w * (if (token in title) 1.15 else 0.85)
            }
        }
        return if (available > 0.0) min(1.0, matched / available) else 0.0
    }

    private data class Candidate(
        val source: Source,
        val engine: String,
        val lane: String,
        val key: String,
        val doi: String?,
        val rank: Int,
        val weight: Double,
        var rel: Double = 0.0,
        var recency: Double = 0.0,
        var score: Double = 0.0,
    )

    private class Entity(
        val rep: Candidate,
        val members: MutableList<Candidate>,
        val engines: MutableSet<String>,
        val keys: MutableSet<String>,
        val titleTokens: Set<String>?,
        var doi: String?,
        var rel: Double,
        var score: Double = 0.0,
    )

    private fun resolveEntities(items: List<Candidate>): List<Entity> {
        val entities = mutableListOf<Entity>()
        for (item in items) {
            val tokenSet = tokens(item.source.title).filter { it.length > 2 }.toSet()
            if (tokenSet.size >= 3) {
                val match = entities.firstOrNull { entity ->
                    (item.doi != null && entity.doi != null && item.doi == entity.doi) ||
                        item.key in entity.keys ||
                        (entity.titleTokens != null && jaccard(tokenSet, entity.titleTokens) >= 0.6)
                }
                if (match != null) {
                    match.members.add(item)
                    match.engines.add(item.engine)
                    match.keys.add(item.key)
                    if (match.doi == null) match.doi = item.doi
                    match.rel = max(match.rel, item.rel)
                    continue
                }
                entities.add(Entity(item, mutableListOf(item), mutableSetOf(item.engine), mutableSetOf(item.key), tokenSet, item.doi, item.rel))
            } else {
                entities.add(Entity(item, mutableListOf(item), mutableSetOf(item.engine), mutableSetOf(item.key), null, item.doi, item.rel))
            }
        }
        return entities
    }

    fun fuseResultsDetailed(
        query: String,
        lists: Map<String, List<Source>>,
        options: FusionOptions = FusionOptions(),
    ): FusionOutcome {
        val relevanceQuery = stripDorkOperators(query).ifBlank { query }
        val intent = queryIntent(query, options.nowMs)
        val weights = options.weightsOverride ?: engineWeights(query, options.nowMs)
        val siteScoped = Regex("\\bsite:", RegexOption.IGNORE_CASE).containsMatchIn(query)
        val domainCap = if (siteScoped) max(options.perDomain, 12) else options.perDomain

        val yieldReturned = mutableMapOf<String, Int>()
        val yieldKept = mutableMapOf<String, Int>()
        val yieldDropped = mutableMapOf<String, MutableList<DroppedResult>>()
        for (lane in lists.keys) {
            yieldReturned[lane] = 0
            yieldKept[lane] = 0
            yieldDropped[lane] = mutableListOf()
        }

        val all = mutableListOf<Candidate>()
        for ((lane, results) in lists) {
            results.take(options.perEngine).forEachIndexed { index, result ->
                val key = canonicalUrl(result.url)
                if (key.isBlank()) return@forEachIndexed
                yieldReturned[lane] = (yieldReturned[lane] ?: 0) + 1
                val baseEngine = lane.substringBefore('·')
                val w = weights[lane] ?: weights[baseEngine] ?: 0.7
                all.add(
                    Candidate(
                        source = result,
                        engine = baseEngine,
                        lane = lane,
                        key = key,
                        doi = doiOf(result.url),
                        rank = index,
                        weight = w,
                    ),
                )
            }
        }

        if (all.isEmpty()) {
            return FusionOutcome(
                results = emptyList(),
                laneYield = lists.keys.map { lane ->
                    LaneYield(lane = lane, engine = lane.substringBefore('·'), returned = 0, kept = 0, offTopic = 0)
                },
                relaxed = false,
            )
        }

        val df = mutableMapOf<String, Int>()
        for (item in all) {
            for (token in tokens("${item.source.title} ${item.source.snippet}").toSet()) {
                df[token] = (df[token] ?: 0) + 1
            }
        }

        for (item in all) {
            item.rel = termCoverage(relevanceQuery, item.source, df, all.size)
            item.recency = if (options.useRecency) {
                recencyWeight(item.source.published, if (options.forceFresh) 1.0 else intent.fresh, options.nowMs)
            } else {
                0.0
            }
            item.score = (item.weight / (options.k + item.rank + 1).toDouble()) *
                item.rel.pow(options.relevanceExponent) *
                (1.0 + options.recencyGain * item.recency)
        }

        val best = all.maxOf { it.rel }
        val gate = max(0.1, options.relativeGate * best)
        var kept = all.filter { it.rel >= gate }
        val relaxed = kept.isEmpty() && all.isNotEmpty()
        if (relaxed) kept = all

        for (item in kept) {
            yieldKept[item.lane] = (yieldKept[item.lane] ?: 0) + 1
        }
        if (!relaxed) {
            for (item in all) {
                if (item.rel < gate) {
                    yieldDropped[item.lane]?.add(
                        DroppedResult(
                            title = item.source.title,
                            rel = ((item.rel * 1000.0).toInt() / 1000.0),
                        ),
                    )
                }
            }
        }

        val strong = kept.filter { it.rel >= 0.5 }
        val tail = kept.filter { it.rel < 0.5 }

        val entities = resolveEntities(if (strong.size >= 6) strong else kept).toMutableList()
        for (entity in entities) {
            val base = entity.members.maxOf { it.score }
            val corroboration = min(3, entity.engines.size)
            entity.score = base *
                (1.0 + options.agreement * (corroboration - 1)) *
                (1.0 + 0.15 * (entity.members.size - 1))
        }
        entities.sortByDescending { it.score }

        val scorePosition = entities.withIndex().associate { (idx, e) -> e to (idx + 1) }
        val chosen = mutableListOf<Entity>()
        val chosenKeys = mutableSetOf<String>()
        val domains = mutableMapOf<String, Int>()

        fun take(entity: Entity): Boolean {
            if (entity.keys.any { it in chosenKeys }) return false
            val domain = entity.rep.key.substringBefore('/')
            val used = domains[domain] ?: 0
            if (used >= domainCap) return false
            domains[domain] = used + 1
            chosenKeys.addAll(entity.keys)
            chosen.add(entity)
            return true
        }

        val quotaPlaced = mutableSetOf<Entity>()
        for (lane in lists.keys) {
            if (chosen.size >= options.limit) break
            val baseEngine = lane.substringBefore('·')
            val entity = entities.firstOrNull { it !in chosen && baseEngine in it.engines } ?: continue
            val placed = take(entity)
            if (placed && (scorePosition[entity] ?: 0) > options.limit) {
                quotaPlaced.add(entity)
            }
        }
        for (entity in entities) {
            if (chosen.size >= options.limit) break
            if (entity !in chosen) take(entity)
        }
        if (chosen.size < options.limit && tail.isNotEmpty()) {
            val tailEntities = resolveEntities(tail).sortedByDescending { it.rel }
            for (entity in tailEntities) {
                if (chosen.size >= options.limit) break
                if (entity !in chosen) take(entity)
            }
        }

        chosen.sortByDescending { it.score }

        val laneYield = lists.keys.map { lane ->
            val returned = yieldReturned[lane] ?: 0
            val keptCount = yieldKept[lane] ?: 0
            LaneYield(
                lane = lane,
                engine = lane.substringBefore('·'),
                returned = returned,
                kept = keptCount,
                offTopic = returned - keptCount,
                dropped = yieldDropped[lane].orEmpty(),
            )
        }

        val results = chosen.mapIndexed { index, entity ->
            val member = entity.members.maxBy { it.score }
            val corroboration = min(3, entity.engines.size)
            val terms = ScoreTerms(
                engine = member.engine,
                lane = member.lane,
                weight = member.weight,
                rank = member.rank,
                k = options.k,
                rankTerm = member.weight / (options.k + member.rank + 1).toDouble(),
                coverage = member.rel,
                exponent = options.relevanceExponent,
                freshness = member.recency,
                freshnessMultiplier = 1.0 + options.recencyGain * member.recency,
                agreement = entity.engines.size,
                agreementMultiplier = 1.0 + options.agreement * (corroboration - 1),
                merged = entity.members.size,
                mergeMultiplier = 1.0 + 0.15 * (entity.members.size - 1),
                score = entity.score,
            )
            val enginesList = entity.engines.toList()
            val mergedSnippet = entity.members.map { it.source.snippet }.firstOrNull { it.isNotBlank() }
                ?: entity.rep.source.snippet
            val mergedContent = entity.members.mapNotNull { it.source.content?.takeIf { c -> c.isNotBlank() } }
                .maxByOrNull { it.length }
            val mergedPublished = entity.members.mapNotNull { it.source.published?.takeIf { d -> d.isNotBlank() } }.firstOrNull()
                ?: entity.rep.source.published
            entity.rep.source.copy(
                engines = enginesList,
                relevance = ((entity.rel * 1000.0).toInt() / 1000.0),
                relevanceScore = entity.score,
                scoreTerms = terms,
                coverageQuota = entity in quotaPlaced,
                sourceEngine = enginesList.joinToString("+"),
                snippet = mergedSnippet,
                content = mergedContent ?: entity.rep.source.content,
                published = mergedPublished,
                citationId = "[${index + 1}]",
            )
        }

        return FusionOutcome(results = results, laneYield = laneYield, relaxed = relaxed)
    }

    fun summarizeLaneYield(rows: List<LaneYield>): List<LaneYield> {
        val merged = linkedMapOf<String, LaneYield>()
        for (row in rows) {
            val current = merged[row.engine]
            if (current == null) {
                merged[row.engine] = row.copy(lane = row.engine)
            } else {
                merged[row.engine] = current.copy(
                    returned = current.returned + row.returned,
                    kept = current.kept + row.kept,
                    offTopic = current.offTopic + row.offTopic,
                    dropped = current.dropped + row.dropped,
                )
            }
        }
        return merged.values.toList()
    }

    fun describeLaneYield(rows: List<LaneYield>, relaxed: Boolean = false): String {
        if (rows.isEmpty()) return "Lane yield: no engine reported"
        val produced = rows.sumOf { it.returned }
        val dead = rows.filter { it.returned == 0 }.map { it.engine }
        val deadPart = if (dead.isNotEmpty()) {
            "${dead.size} lane${if (dead.size == 1) "" else "s"} answered with nothing (${dead.joinToString(", ")})"
        } else {
            ""
        }
        if (produced == 0 && dead.isNotEmpty()) {
            return "Lane yield: no lane produced anything (${dead.joinToString(", ")})"
        }
        val wasted = rows.filter { it.offTopic > 0 }
        val alive = rows.size - dead.size
        val head = when {
            relaxed -> "nothing cleared the gate, so all $produced results were kept anyway"
            wasted.isEmpty() -> "all $produced results across $alive lane${if (alive == 1) "" else "s"} survived the gate"
            else -> "${wasted.size} engine${if (wasted.size == 1) "" else "s"} lost results to the gate — ${wasted.joinToString(", ") { "${it.engine} ${it.kept}/${it.returned}" }}"
        }
        return if (deadPart.isNotEmpty()) "Lane yield: $head; $deadPart" else "Lane yield: $head"
    }
}
