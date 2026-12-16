package com.example.domain

data class DorkOperator(
    val operator: String,
    val description: String,
    val example: String,
)

data class DorkTemplate(
    val label: String,
    val group: String,
    val pattern: String,
    val note: String = "",
)

object DorkCatalog {

    val OPERATORS: List<DorkOperator> = listOf(
        DorkOperator("site:", "Limit to one domain, TLD, or subdomain", "site:example.com"),
        DorkOperator("inurl:", "Match text inside the URL path or parameters", "inurl:admin"),
        DorkOperator("intitle:", "Match text in the HTML page title", "intitle:\"index of\""),
        DorkOperator("allintitle:", "All terms must appear in the page title", "allintitle:index of backup"),
        DorkOperator("intext:", "Match text in the body content", "intext:\"api_key\""),
        DorkOperator("filetype:", "Restrict to a file extension (pdf, csv, json, sql)", "filetype:pdf"),
        DorkOperator("ext:", "Alias for filetype", "ext:env"),
        DorkOperator("related:", "Sites structurally similar to a domain", "related:example.com"),
        DorkOperator("before:", "Results published before an ISO date", "before:2024-01-01"),
        DorkOperator("after:", "Results published after an ISO date", "after:2025-01-01"),
        DorkOperator("\" \"", "Exact phrase match", "\"incident response\""),
        DorkOperator("OR / |", "Match either expression", "ext:env OR ext:yml"),
        DorkOperator("-", "Exclude a term or domain", "-site:pinterest.com"),
        DorkOperator("*", "Wildcard placeholder inside quotes", "\"index of * secrets\""),
    )

    val TEMPLATES: List<DorkTemplate> = listOf(
        // Exposed files
        DorkTemplate("PDFs on target", "Exposed files", "site:{target} filetype:pdf"),
        DorkTemplate("Spreadsheets & CSVs", "Exposed files", "site:{target} (filetype:xls OR filetype:xlsx OR filetype:csv)"),
        DorkTemplate("Documents & archives", "Exposed files", "site:{target} (filetype:doc OR filetype:docx OR filetype:zip OR filetype:tar)"),
        DorkTemplate("Log files", "Exposed files", "site:{target} ext:log"),
        DorkTemplate("Open directory listings", "Exposed files", "site:{target} intitle:\"index of\""),
        DorkTemplate("Backup directories", "Exposed files", "site:{target} intitle:\"index of\" backup"),

        // Secrets & credentials
        DorkTemplate("Env / config files", "Secrets & credentials", "site:{target} (ext:env OR ext:ini OR ext:yml OR ext:yaml OR ext:conf)"),
        DorkTemplate("Key material", "Secrets & credentials", "site:{target} (ext:pem OR ext:key OR ext:p12 OR ext:pfx)"),
        DorkTemplate("Private key blocks", "Secrets & credentials", "site:{target} intext:\"BEGIN RSA PRIVATE KEY\""),
        DorkTemplate("Password mentions", "Secrets & credentials", "site:{target} (ext:txt OR ext:cfg OR ext:xml) intext:password"),
        DorkTemplate("CMS config files", "Secrets & credentials", "site:{target} (inurl:wp-config.php OR inurl:config.php OR inurl:database.yml)"),
        DorkTemplate("Exposed .git or .env", "Secrets & credentials", "site:{target} (inurl:.git/config OR inurl:.env OR inurl:.svn)"),
        DorkTemplate("Admin & login panels", "Secrets & credentials", "site:{target} (inurl:admin OR inurl:login OR inurl:dashboard)"),

        // Databases & Cloud Storage
        DorkTemplate("SQL dumps", "Databases & cloud", "site:{target} (ext:sql OR ext:dump OR ext:sqlite OR ext:db)"),
        DorkTemplate("Archive backups", "Databases & cloud", "site:{target} (ext:bak OR ext:backup OR ext:old OR ext:gz)"),
        DorkTemplate("Public S3 buckets", "Databases & cloud", "site:s3.amazonaws.com \"{target}\""),
        DorkTemplate("GCS & Azure blobs", "Databases & cloud", "(site:storage.googleapis.com OR site:blob.core.windows.net) \"{target}\""),
        DorkTemplate("Terraform state & IaC", "Databases & cloud", "site:{target} (ext:tfstate OR inurl:terraform.tfvars)"),

        // Infra & Threat Intel
        DorkTemplate("Jenkins / CI dashboards", "Infra & threat intel", "site:{target} (intitle:\"Dashboard [Jenkins]\" OR inurl:gitlab-ci)"),
        DorkTemplate("Grafana / Kibana / Prometheus", "Infra & threat intel", "site:{target} (intitle:Grafana OR intitle:Kibana OR inurl:/metrics)"),
        DorkTemplate("Alternate ports in URLs", "Infra & threat intel", "site:{target} (inurl::8080 OR inurl::8443 OR inurl::9000)"),
        DorkTemplate("Exposed APIs & Swagger", "Infra & threat intel", "site:{target} (inurl:swagger OR inurl:api-docs OR inurl:graphql OR inurl:openapi)"),
        DorkTemplate("CVE & advisory hunt", "Infra & threat intel", "\"{target}\" (CVE-2024 OR CVE-2025 OR CVE-2026 OR advisory)"),
        DorkTemplate("Post-mortems & outages", "Infra & threat intel", "\"{target}\" (\"postmortem\" OR \"incident report\" OR \"root cause analysis\")"),

        // Supply chain, Code & Leaks
        DorkTemplate("GitHub references", "Code & supply chain", "{target} site:github.com"),
        DorkTemplate("Secrets committed on GitHub", "Code & supply chain", "{target} site:github.com (password OR api_key OR secret OR token)"),
        DorkTemplate("Package registries (npm/PyPI/crates)", "Code & supply chain", "\"{target}\" (site:npmjs.com OR site:pypi.org OR site:crates.io)"),
        DorkTemplate("Pastes & public snippets", "Code & supply chain", "{target} (site:pastebin.com OR site:gist.github.com OR site:rentry.co)"),
        DorkTemplate("Public Notion / Trello / Docs", "Code & supply chain", "{target} (site:trello.com OR site:notion.site OR site:docs.google.com)"),

        // People & Community OSINT
        DorkTemplate("Fediverse & Mastodon mentions", "Community & OSINT", "\"{target}\" (site:mastodon.social OR site:infosec.exchange OR site:fosstodon.org)"),
        DorkTemplate("Reddit & HN threads", "Community & OSINT", "\"{target}\" (site:reddit.com OR site:news.ycombinator.com OR site:lobste.rs)"),
        DorkTemplate("Resumes & CVs", "Community & OSINT", "\"{target}\" (filetype:pdf OR filetype:doc) (resume OR curriculum)"),
        DorkTemplate("Email & PGP fingerprints", "Community & OSINT", "\"{target}\" (\"@\" OR \"PGP PUBLIC KEY\") filetype:txt"),

        // Academic, Government & Legal
        DorkTemplate("Primary studies (PDF)", "Academic & legal", "{target} filetype:pdf (study OR methodology OR dataset)"),
        DorkTemplate("Retractions & errata", "Academic & legal", "\"{target}\" (retracted OR retraction OR erratum OR corrigendum)"),
        DorkTemplate("Court filings & dockets", "Academic & legal", "\"{target}\" (site:courtlistener.com OR site:sec.gov OR filetype:pdf docket)"),
        DorkTemplate("Government & regulatory", "Academic & legal", "{target} (site:gov OR site:europa.eu OR site:who.int)"),
        DorkTemplate("Before date cutoff", "Academic & legal", "{target} before:2024-01-01"),
    )

    val LANES: List<String> = TEMPLATES.map { it.group }.distinct()

    fun expandLane(group: String, target: String, customTemplates: List<DorkTemplate> = emptyList(), limit: Int = 10): List<String> {
        val clean = target.trim()
        if (clean.isBlank()) return emptyList()
        return (TEMPLATES + customTemplates)
            .filter { it.group == group }
            .map { it.pattern.replace("{target}", clean) }
            .distinct()
            .take(limit)
    }

    const val ENGINE_NOTE: String =
        "Operators apply cleanly on DuckDuckGo, Brave, Google CSE, and SearXNG. Academic & community APIs (PubMed, Semantic Scholar, Reddit, HN, Lobsters) search queries as plain text."
}

data class DorkOffer(
    val query: String,
    val label: String,
)

object DorkOfferParser {
    private val FENCE_BLOCK = Regex("```(?:dork|osint|search|query)?\\s*\\n([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
    private val INLINE_OP = Regex("`([^`\\n]{6,140})`")
    private val HAS_DORK_OP = Regex("\\b(?:site|inurl|intitle|allintitle|intext|filetype|ext|before|after):\\S+", RegexOption.IGNORE_CASE)

    fun extract(markdown: String, maxOffers: Int = 6): List<DorkOffer> {
        val offers = mutableListOf<DorkOffer>()
        val seen = mutableSetOf<String>()

        fun addCandidate(raw: String) {
            val clean = raw.trim()
            if (clean.length < 6 || clean.length > 160) return
            if (!HAS_DORK_OP.containsMatchIn(clean)) return
            val key = clean.lowercase()
            if (seen.add(key)) {
                offers.add(DorkOffer(query = clean, label = clean.take(64)))
            }
        }

        for (match in FENCE_BLOCK.findAll(markdown)) {
            match.groupValues[1].lines().forEach { addCandidate(it) }
        }
        for (match in INLINE_OP.findAll(markdown)) {
            addCandidate(match.groupValues[1])
        }
        return offers.take(maxOffers)
    }
}
