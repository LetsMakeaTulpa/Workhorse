package com.example.domain

import com.example.model.EngineIssue
import com.example.model.EngineStatus

enum class EngineGroup(val title: String) {
    WEB("Web"),
    ACADEMIC("Academic"),
    COMMUNITY("Community"),
    DEEP_WEB("Deep web"),
    NEWS("News"),
    DARK_WEB("Dark web"),
    OSINT("OSINT"),
}

data class EngineDef(
    val id: String,
    val label: String,
    val group: EngineGroup,
    val needsSetup: Boolean = false,
    val note: String = "",
)

data class SearchScope(
    val id: String,
    val label: String,
    val hint: String,
    val engines: List<String>,
)

object EngineCatalog {

    val ALL: List<EngineDef> = listOf(
        // Web (2 keyless + 5 keyed)
        EngineDef("duckduckgo", "DuckDuckGo", EngineGroup.WEB, note = "Keyless clearnet meta-search with full dork operators"),
        EngineDef("brave", "Brave", EngineGroup.WEB, note = "Independent index supporting site:, filetype:, intitle:"),
        EngineDef("google", "Google CSE", EngineGroup.WEB, needsSetup = true, note = "Needs GOOGLE_API_KEY + GOOGLE_CSE_ID"),
        EngineDef("exa", "Exa", EngineGroup.WEB, needsSetup = true, note = "Neural semantic web search — needs EXA_API_KEY"),
        EngineDef("searxng", "SearXNG", EngineGroup.WEB, needsSetup = true, note = "Self-hosted meta-search — needs SEARXNG_URL"),
        EngineDef("tavily", "Tavily", EngineGroup.WEB, needsSetup = true, note = "Crawl-backed search with dates — needs TAVILY_API_KEY"),
        EngineDef("firecrawl", "Firecrawl", EngineGroup.WEB, needsSetup = true, note = "Search + markdown page crawl — needs FIRECRAWL_API_KEY"),

        // Academic (7 keyless: 4 original + 3 new)
        EngineDef("arxiv", "arXiv", EngineGroup.ACADEMIC, note = "Physics, CS, math & AI preprints"),
        EngineDef("openalex", "OpenAlex", EngineGroup.ACADEMIC, note = "Open scholarly catalog across disciplines"),
        EngineDef("crossref", "Crossref (DOIs)", EngineGroup.ACADEMIC, note = "Publisher DOI metadata & abstracts"),
        EngineDef("europepmc", "Europe PMC", EngineGroup.ACADEMIC, note = "European biomedical literature & preprints"),
        EngineDef("pubmed", "PubMed", EngineGroup.ACADEMIC, note = "NCBI Entrez MEDLINE & biomedical citations"),
        EngineDef("semanticscholar", "Semantic Scholar", EngineGroup.ACADEMIC, note = "AI2 academic paper graph & abstracts"),
        EngineDef("doaj", "DOAJ", EngineGroup.ACADEMIC, note = "Directory of Open Access peer-reviewed journals"),

        // Community (10 keyless: 7 original + 3 new + 1 keyed)
        EngineDef("wikipedia", "Wikipedia", EngineGroup.COMMUNITY, note = "Encyclopedic reference & background"),
        EngineDef("github", "GitHub", EngineGroup.COMMUNITY, note = "Public repositories & documentation"),
        EngineDef("grepapp", "grep.app (code)", EngineGroup.COMMUNITY, needsSetup = true, note = "Code search — optional GREPAPP_COOKIE / mirror"),
        EngineDef("hn", "Hacker News", EngineGroup.COMMUNITY, note = "Algolia index of tech stories & discussions"),
        EngineDef("stackexchange", "Stack Overflow", EngineGroup.COMMUNITY, note = "Answered engineering Q&A"),
        EngineDef("lemmy", "Lemmy", EngineGroup.COMMUNITY, note = "Federated discussion communities"),
        EngineDef("wikidata", "Wikidata", EngineGroup.COMMUNITY, note = "Structured entity graph"),
        EngineDef("openlibrary", "Open Library", EngineGroup.COMMUNITY, note = "Books, editions, and authors"),
        EngineDef("reddit", "Reddit", EngineGroup.COMMUNITY, note = "Subreddit threads & community first-hand reports"),
        EngineDef("mastodon", "Mastodon", EngineGroup.COMMUNITY, note = "Federated microblogging public timeline search"),
        EngineDef("lobsters", "Lobsters", EngineGroup.COMMUNITY, note = "Computing-focused link aggregation & threads"),

        // Deep web & News (keyless)
        EngineDef("archiveorg", "Internet Archive", EngineGroup.DEEP_WEB, note = "Archived texts, media & digitized books"),
        EngineDef("wayback", "Wayback Machine", EngineGroup.DEEP_WEB, note = "Historical URL captures via CDX index"),
        EngineDef("gdelt", "GDELT", EngineGroup.NEWS, note = "Global multilingual news wire coverage (90 days)"),

        // Dark web (keyless)
        EngineDef("ahmia", "Ahmia (onion)", EngineGroup.DARK_WEB, note = "Tor onion service index"),

        // OSINT (1 keyless + 2 keyed)
        EngineDef("crtsh", "crt.sh (CT logs)", EngineGroup.OSINT, note = "Certificate transparency subdomains & issuers"),
        EngineDef("shodan", "Shodan", EngineGroup.OSINT, needsSetup = true, note = "Fingerprinted hosts & services — needs SHODAN_API_KEY"),
        EngineDef("urlscan", "urlscan.io", EngineGroup.OSINT, needsSetup = true, note = "Scanned DOMs & infrastructure — optional URLSCAN_API_KEY"),
    )

    val LABELS: Map<String, String> = ALL.associate { it.id to it.label }

    val BY_ID: Map<String, EngineDef> = ALL.associateBy { it.id }

    val KEYLESS_IDS: List<String> = ALL.filter { !it.needsSetup }.map { it.id }

    val DEFAULT_ENGINES: List<String> = listOf(
        "duckduckgo",
        "brave",
        "wikipedia",
        "arxiv",
        "semanticscholar",
        "pubmed",
        "doaj",
        "github",
        "hn",
        "reddit",
        "lobsters",
        "stackexchange",
        "crossref",
        "europepmc",
        "openlibrary",
        "archiveorg",
    )

    val FALLBACK_KEYLESS: List<String> = listOf(
        "duckduckgo",
        "brave",
        "wikipedia",
        "arxiv",
        "semanticscholar",
        "pubmed",
        "doaj",
        "github",
        "hn",
        "reddit",
        "lobsters",
        "crossref",
        "europepmc",
        "gdelt",
    )

    val DORK_CAPABLE: Set<String> = setOf(
        "duckduckgo",
        "brave",
        "google",
        "exa",
        "searxng",
        "tavily",
        "firecrawl",
        "ahmia",
    )

    val SEARCH_SCOPES: List<SearchScope> = listOf(
        SearchScope(
            id = "recent",
            label = "Recent",
            hint = "Live web, news wires, and fresh tech/community threads",
            engines = listOf("duckduckgo", "brave", "gdelt", "hn", "reddit", "mastodon", "lobsters", "wikipedia", "stackexchange"),
        ),
        SearchScope(
            id = "deep",
            label = "Academic+",
            hint = "Peer-reviewed papers, biomedical trials, DOIs, and books",
            engines = listOf("arxiv", "openalex", "semanticscholar", "pubmed", "doaj", "crossref", "europepmc", "openlibrary"),
        ),
        SearchScope(
            id = "community",
            label = "Community",
            hint = "Discussions across Reddit, HN, Lobsters, Mastodon, and Lemmy",
            engines = listOf("reddit", "mastodon", "lobsters", "hn", "lemmy", "stackexchange", "github"),
        ),
        SearchScope(
            id = "lost",
            label = "Lost",
            hint = "Archived pages, vanished domains, and historical records",
            engines = listOf("archiveorg", "wayback", "openlibrary", "hn", "lemmy"),
        ),
        SearchScope(
            id = "osint",
            label = "OSINT",
            hint = "CT logs, hosts, scans, repos, and dork-capable clearnet",
            engines = listOf("crtsh", "wayback", "shodan", "urlscan", "github", "duckduckgo", "brave"),
        ),
        SearchScope(
            id = "dark",
            label = "Dark",
            hint = "Tor onion services indexed via Ahmia",
            engines = listOf("ahmia", "duckduckgo"),
        ),
        SearchScope(
            id = "all",
            label = "All Keyless",
            hint = "All 24 built-in keyless engines at once",
            engines = KEYLESS_IDS,
        ),
    )

    fun fallbackEnginesFor(selected: List<String>): List<String> {
        val chosen = selected.toSet()
        return FALLBACK_KEYLESS.filterNot { it in chosen }
    }

    fun matchScope(engines: List<String>): String? {
        val selectedSorted = engines.distinct().sorted()
        return SEARCH_SCOPES.firstOrNull { scope ->
            scope.engines.distinct().sorted() == selectedSorted
        }?.id
    }

    private val FAILURE_STATUSES = setOf("missing_key", "error", "unknown_engine")

    fun issueLabel(status: String): String = when (status) {
        "missing_key" -> "missing key"
        "error" -> "failed"
        "unknown_engine" -> "not available"
        "empty" -> "no results"
        "key_fallback" -> "key rejected"
        else -> status.ifBlank { "unknown" }
    }

    fun summarizeEngineStatus(statuses: List<EngineStatus>): List<EngineIssue> {
        return statuses
            .filter { it.status != "ok" }
            .map { entry ->
                val isFailure = entry.status in FAILURE_STATUSES
                EngineIssue(
                    engine = entry.engine,
                    name = LABELS[entry.engine] ?: entry.engine,
                    status = entry.status,
                    label = issueLabel(entry.status),
                    detail = entry.detail?.takeIf { it.isNotBlank() }
                        ?: if (isFailure) issueLabel(entry.status) else "${entry.results} results",
                    warning = isFailure,
                )
            }
    }

    fun mergeEngineIssues(current: List<EngineIssue>, next: List<EngineIssue>): List<EngineIssue> {
        val seen = current.map { "${it.engine}:${it.status}" }.toMutableSet()
        val out = current.toMutableList()
        for (issue in next) {
            val key = "${issue.engine}:${issue.status}"
            if (seen.add(key)) out.add(issue)
        }
        return out
    }
}
