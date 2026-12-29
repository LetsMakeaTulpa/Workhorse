package com.example.network

import com.example.domain.DorkCatalog
import com.example.domain.EngineCatalog
import com.example.domain.FusionEngine
import com.example.domain.FusionOptions
import com.example.domain.ProviderKeyParser
import com.example.domain.ResearchPresets
import com.example.model.EngineIssue
import com.example.model.EngineStatus
import com.example.model.LaneYield
import com.example.model.ResearchPassSummary
import com.example.model.Source
import java.security.MessageDigest

data class SearchExecutionReport(
    val results: List<Source>,
    val queriesUsed: List<String>,
    val laneYield: List<LaneYield>,
    val engineStatuses: List<EngineStatus>,
    val engineIssues: List<EngineIssue>,
    val passes: List<ResearchPassSummary>,
    val extractionSummary: ExtractionSummary,
    val fallbackNote: String? = null,
    val lanesHash: String = "",
)

class SearchCoordinator(
    private val aiService: HybridAiService,
    private val engineClient: SearchEngineClient = SearchEngineClient(),
    private val pageExtractor: PageExtractor = PageExtractor(),
) {
    suspend fun executeSearch(
        userQuery: String,
        selectedEngines: List<String>,
        presetId: String,
        modelId: String,
        keys: Map<String, String>,
        deepResearch: Boolean,
        compileQueries: Boolean = true,
        dorkMode: Boolean = false,
        onStageUpdate: (String) -> Unit = {},
    ): SearchExecutionReport {
        val presetConfig = ResearchPresets.find(presetId).config
        val maxResultsPerEngine = presetConfig.maxResults
        val maxPasses = if (deepResearch) presetConfig.maxIterations.coerceIn(2, 3) else 1

        val activeEngines = selectedEngines.ifEmpty { EngineCatalog.DEFAULT_ENGINES }
        val pass1Queries = if (compileQueries && !dorkMode) {
            onStageUpdate("Compiling focused queries…")
            val compiled = aiService.compileQueries(userQuery, presetId, modelId, keys)
            compiled.ifEmpty { listOf(userQuery.trim()) }
        } else {
            val clean = userQuery.trim()
            if (dorkMode && !clean.contains(':')) {
                listOf(clean, "\"$clean\" (filetype:pdf OR site:github.com)")
            } else {
                listOf(clean)
            }
        }

        val allQueries = pass1Queries.toMutableList()
        val accumulatedRawByLane = linkedMapOf<String, List<Source>>()
        val allStatuses = linkedMapOf<String, EngineStatus>()
        val passes = mutableListOf<ResearchPassSummary>()
        var fallbackNote: String? = null

        onStageUpdate("Searching ${activeEngines.size} engines (Pass 1/$maxPasses)…")
        val pass1Outcome = runFanOutWithKeylessFallback(activeEngines, pass1Queries, maxResultsPerEngine, keys)
        accumulatedRawByLane.putAll(pass1Outcome.first.listsByLane)
        pass1Outcome.first.statuses.forEach { allStatuses[it.engine] = it }
        if (pass1Outcome.second != null) fallbackNote = pass1Outcome.second

        var fused = FusionEngine.fuseResultsDetailed(
            query = userQuery,
            lists = accumulatedRawByLane,
            options = FusionOptions(limit = 40, perEngine = maxResultsPerEngine),
        )

        val pass1Unique = fused.results.map { it.copy(passIndex = 1) }
        passes.add(
            ResearchPassSummary(
                passNumber = 1,
                queries = pass1Queries,
                totalFound = accumulatedRawByLane.values.sumOf { it.size },
                newUnique = pass1Unique.size,
                rationale = if (dorkMode) "OSINT dork expansion" else "Initial multi-engine sweep",
            ),
        )

        val seenUrls = pass1Unique.map { FusionEngine.canonicalUrl(it.url) }.toMutableSet()

        if (maxPasses >= 2) {
            for (passIdx in 2..maxPasses) {
                val followUpQueries = buildRefinementQueries(
                    originalQuery = userQuery,
                    currentResults = fused.results,
                    laneYield = fused.laneYield,
                    passIndex = passIdx,
                )
                val freshQueries = followUpQueries.filter { it !in allQueries }
                if (freshQueries.isEmpty()) break

                allQueries.addAll(freshQueries)
                onStageUpdate("Deep Research Pass $passIdx/$maxPasses: refining gaps…")

                val passOutcome = runFanOutWithKeylessFallback(activeEngines, freshQueries, maxResultsPerEngine, keys)
                passOutcome.first.listsByLane.forEach { (lane, sources) ->
                    accumulatedRawByLane["p$passIdx·$lane"] = sources.map { it.copy(passIndex = passIdx) }
                }
                passOutcome.first.statuses.forEach { status ->
                    val prev = allStatuses[status.engine]
                    if (prev == null || status.results > prev.results) {
                        allStatuses[status.engine] = status
                    }
                }

                fused = FusionEngine.fuseResultsDetailed(
                    query = userQuery,
                    lists = accumulatedRawByLane,
                    options = FusionOptions(limit = 45, perEngine = maxResultsPerEngine),
                )

                var newlyAdded = 0
                for (src in fused.results) {
                    if (seenUrls.add(FusionEngine.canonicalUrl(src.url))) {
                        newlyAdded++
                    }
                }

                passes.add(
                    ResearchPassSummary(
                        passNumber = passIdx,
                        queries = freshQueries,
                        totalFound = passOutcome.first.listsByLane.values.sumOf { it.size },
                        newUnique = newlyAdded,
                        rationale = if (passIdx == 2) "Corroborate primary claims & close thin lanes" else "Verify contradictions & recent updates",
                    ),
                )

                if (newlyAdded == 0 && fused.results.size >= 8) break
            }
        }

        val withCitations = fused.results.mapIndexed { idx, src ->
            src.copy(citationId = "[${idx + 1}]")
        }

        onStageUpdate("Extracting readable text & running prompt firewall…")
        val firecrawlKey = ProviderKeyParser.providerKeyNames(keys.keys, "FIRECRAWL_API_KEY")
            .firstNotNullOfOrNull { keys[it] }
        val (extracted, extractionSummary) = pageExtractor.extractTopSources(
            results = withCitations,
            limit = if (deepResearch) 6 else PageExtractor.DEFAULT_EXTRACT_LIMIT,
            firecrawlKey = firecrawlKey,
        )

        val issues = EngineCatalog.summarizeEngineStatus(allStatuses.values.toList())
        val hashInput = fused.laneYield.joinToString("|") { "${it.lane}:${it.returned}:${it.kept}" }
        val lanesHash = sha256Short(hashInput)

        return SearchExecutionReport(
            results = extracted,
            queriesUsed = allQueries.distinct(),
            laneYield = fused.laneYield,
            engineStatuses = allStatuses.values.toList(),
            engineIssues = issues,
            passes = passes,
            extractionSummary = extractionSummary,
            fallbackNote = fallbackNote,
            lanesHash = lanesHash,
        )
    }

    private suspend fun runFanOutWithKeylessFallback(
        activeEngines: List<String>,
        queries: List<String>,
        maxResultsPerEngine: Int,
        keys: Map<String, String>,
    ): Pair<FanOutOutcome, String?> {
        val primary = engineClient.searchLanes(
            engines = activeEngines,
            queries = queries,
            maxResultsPerEngine = maxResultsPerEngine,
            keys = keys,
        )
        val totalHits = primary.listsByLane.values.sumOf { it.size }
        val keyedBroken = primary.statuses.any { it.status in setOf("missing_key", "error", "unknown_engine") }
        val alreadyIncludesKeyless = activeEngines.any { it in setOf("duckduckgo", "brave", "wikipedia", "openalex") }

        if (totalHits == 0 || (keyedBroken && !alreadyIncludesKeyless)) {
            val backupEngines = listOf("duckduckgo", "brave", "wikipedia", "openalex")
                .filter { it !in activeEngines }
            if (backupEngines.isNotEmpty()) {
                val backup = engineClient.searchLanes(
                    engines = backupEngines,
                    queries = queries,
                    maxResultsPerEngine = maxResultsPerEngine,
                    keys = keys,
                )
                val mergedLanes = primary.listsByLane.toMutableMap().apply { putAll(backup.listsByLane) }
                val mergedStatuses = (primary.statuses + backup.statuses).distinctBy { it.engine }
                val note = if (keyedBroken) "Keyed engine unavailable; added keyless fallback lanes." else null
                return FanOutOutcome(mergedLanes, mergedStatuses) to note
            }
        }
        return primary to null
    }

    private fun buildRefinementQueries(
        originalQuery: String,
        currentResults: List<Source>,
        laneYield: List<LaneYield>,
        passIndex: Int,
    ): List<String> {
        val clean = originalQuery.trim()
        val hasAcademic = currentResults.any { it.sourceEngine in setOf("arxiv", "pubmed", "semanticscholar", "openalex", "crossref", "doaj") }
        val hasDated = currentResults.any { !it.published.isNullOrBlank() }
        val cleanTokens = FusionEngine.tokens(clean).toSet()
        val topTitleTerms = currentResults.take(3)
            .flatMap { FusionEngine.tokens(it.title) }
            .distinct()
            .filter { it !in cleanTokens }
            .take(3)

        return if (passIndex == 2) {
            listOfNotNull(
                if (!hasAcademic) "$clean peer reviewed study evidence" else "$clean primary source contradiction",
                if (topTitleTerms.isNotEmpty()) "$clean ${topTitleTerms.joinToString(" ")}" else null,
            ).distinct().take(2)
        } else {
            listOfNotNull(
                if (!hasDated) "$clean 2025 2026 update" else "$clean criticism rebuttal limitations",
            ).take(1)
        }
    }

    private fun sha256Short(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return bytes.take(8).joinToString("") { "%02x".format(it) }
    }
}
