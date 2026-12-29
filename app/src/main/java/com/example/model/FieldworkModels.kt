package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import kotlinx.serialization.Serializable

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val title: String = "New Investigation",
    val model: String = "gemini-4-hydrogen",
    val preset: String = "general",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
)

@Serializable
data class ScoreTerms(
    val engine: String = "",
    val lane: String = "",
    val weight: Double = 1.0,
    val rank: Int = 0,
    val k: Int = 60,
    val rankTerm: Double = 0.0,
    val coverage: Double = 0.0,
    val exponent: Double = 1.5,
    val freshness: Double = 0.0,
    val freshnessMultiplier: Double = 1.0,
    val agreement: Int = 1,
    val agreementMultiplier: Double = 1.0,
    val merged: Int = 1,
    val mergeMultiplier: Double = 1.0,
    val score: Double = 0.0,
)

@Serializable
enum class InjectionSeverity {
    CLEAN,
    SUSPECT,
    QUARANTINED,
}

@Serializable
data class PromptInjectionFlag(
    val severity: InjectionSeverity = InjectionSeverity.CLEAN,
    val matchedRules: List<String> = emptyList(),
    val strippedCount: Int = 0,
    val summary: String = "",
)

@Serializable
data class Source(
    val title: String = "",
    val url: String = "",
    val snippet: String = "",
    val sourceEngine: String = "unknown",
    val engines: List<String> = emptyList(),
    val published: String? = null,
    val relevance: Double = 0.0,
    val relevanceScore: Double = 0.0,
    val citationId: String? = null,
    val content: String? = null,
    val contentSource: String? = null,
    val scoreTerms: ScoreTerms? = null,
    val coverageQuota: Boolean = false,
    val inPrompt: Boolean? = null,
    val promptChars: Int? = null,
    val promptReason: String? = null,
    val firewallFlag: PromptInjectionFlag? = null,
    val passIndex: Int = 1,
)

@Serializable
data class ToolSearchYield(
    val query: String = "",
    val kind: String = "search",
    val returned: Int = 0,
    val fresh: Int = 0,
    val offered: Int = 0,
    val capped: Int = 0,
)

@Keep
@IgnoreExtraProperties
data class Message(
    @DocumentId val id: String = "",
    val conversationId: String = "",
    val role: String = "user",
    val content: String = "",
    val model: String? = null,
    val searchEnabled: Boolean = true,
    val searchResults: List<Map<String, Any?>> = emptyList(),
    val queriesUsed: List<String> = emptyList(),
    val toolSearches: List<String> = emptyList(),
    val toolSearchYields: Map<String, Any?> = emptyMap(),
    val gaps: Map<String, Any?> = emptyMap(),
    val retryOf: String? = null,
    val systemPrompt: String? = null,
    val useful: Boolean? = null,
    val createdAt: Timestamp? = null,
) {
    fun parsedSources(): List<Source> {
        return searchResults.mapNotNull { row ->
            val url = row["url"] as? String ?: return@mapNotNull null
            val title = row["title"] as? String ?: url
            val snippet = row["snippet"] as? String ?: ""
            val sourceEngine = (row["sourceEngine"] as? String)
                ?: (row["source_engine"] as? String)
                ?: "unknown"
            val citationId = (row["citationId"] as? String) ?: (row["citation_id"] as? String)
            val published = row["published"] as? String
            val content = row["content"] as? String
            val relevance = (row["relevance"] as? Number)?.toDouble() ?: 0.0
            val relevanceScore = ((row["relevanceScore"] as? Number)
                ?: (row["relevance_score"] as? Number))?.toDouble() ?: 0.0
            val inPrompt = (row["inPrompt"] as? Boolean) ?: (row["in_prompt"] as? Boolean)
            val promptChars = ((row["promptChars"] as? Number)
                ?: (row["prompt_chars"] as? Number))?.toInt()
            val promptReason = (row["promptReason"] as? String) ?: (row["prompt_reason"] as? String)
            val enginesList = (row["engines"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
            val severityRaw = row["firewallSeverity"] as? String
            val firewallFlag = severityRaw?.let { sev ->
                val severity = enumValues<InjectionSeverity>().firstOrNull { it.name == sev } ?: InjectionSeverity.CLEAN
                val rules = (row["firewallRules"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                val stripped = (row["firewallStripped"] as? Number)?.toInt() ?: 0
                val summary = row["firewallSummary"] as? String ?: ""
                PromptInjectionFlag(severity, rules, stripped, summary)
            }
            val scoreTermsMap = row["scoreTerms"] as? Map<*, *>
            val scoreTerms = scoreTermsMap?.let { st ->
                ScoreTerms(
                    engine = st["engine"] as? String ?: "",
                    lane = st["lane"] as? String ?: "",
                    weight = (st["weight"] as? Number)?.toDouble() ?: 1.0,
                    rank = (st["rank"] as? Number)?.toInt() ?: 0,
                    k = (st["k"] as? Number)?.toInt() ?: 60,
                    rankTerm = (st["rankTerm"] as? Number)?.toDouble() ?: 0.0,
                    coverage = (st["coverage"] as? Number)?.toDouble() ?: 0.0,
                    exponent = (st["exponent"] as? Number)?.toDouble() ?: 1.5,
                    freshness = (st["freshness"] as? Number)?.toDouble() ?: 0.0,
                    freshnessMultiplier = (st["freshnessMultiplier"] as? Number)?.toDouble() ?: 1.0,
                    agreement = (st["agreement"] as? Number)?.toInt() ?: 1,
                    agreementMultiplier = (st["agreementMultiplier"] as? Number)?.toDouble() ?: 1.0,
                    merged = (st["merged"] as? Number)?.toInt() ?: 1,
                    mergeMultiplier = (st["mergeMultiplier"] as? Number)?.toDouble() ?: 1.0,
                    score = (st["score"] as? Number)?.toDouble() ?: 0.0,
                )
            }
            Source(
                title = title,
                url = url,
                snippet = snippet,
                sourceEngine = sourceEngine,
                engines = enginesList,
                published = published,
                relevance = relevance,
                relevanceScore = relevanceScore,
                citationId = citationId,
                content = content,
                scoreTerms = scoreTerms,
                coverageQuota = (row["coverageQuota"] as? Boolean) ?: false,
                inPrompt = inPrompt,
                promptChars = promptChars,
                promptReason = promptReason,
                firewallFlag = firewallFlag,
                passIndex = (row["passIndex"] as? Number)?.toInt() ?: 1,
            )
        }
    }

    fun parsedGapLines(): List<String> {
        val raw = gaps["items"] as? List<*> ?: return emptyList()
        return raw.mapNotNull { it as? String }
    }

    fun parsedToolSearchYields(): List<ToolSearchYield> {
        val raw = toolSearchYields["items"] as? List<*> ?: return emptyList()
        return raw.mapNotNull { entry ->
            val map = entry as? Map<*, *> ?: return@mapNotNull null
            ToolSearchYield(
                query = map["query"] as? String ?: return@mapNotNull null,
                kind = map["kind"] as? String ?: "search",
                returned = (map["returned"] as? Number)?.toInt() ?: 0,
                fresh = (map["fresh"] as? Number)?.toInt() ?: 0,
                offered = (map["offered"] as? Number)?.toInt() ?: 0,
                capped = (map["capped"] as? Number)?.toInt() ?: 0,
            )
        }
    }
}

@Keep
@IgnoreExtraProperties
data class SourceRecord(
    @DocumentId val id: String = "",
    val conversationId: String = "",
    val messageId: String? = null,
    val title: String = "",
    val url: String = "",
    val provider: String = "unknown",
    val originalQuery: String = "",
    val relevanceScore: Double = 0.0,
    val citationId: String = "",
    val publicationDate: String = "",
    val snippet: String = "",
    val extractionStatus: String = "pending",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Finding(
    @DocumentId val id: String = "",
    val conversationId: String? = null,
    val messageId: String? = null,
    val query: String = "",
    val title: String = "",
    val url: String = "",
    val snippet: String = "",
    val sourceEngine: String = "",
    val status: String = "saved",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ActivityLog(
    @DocumentId val id: String = "",
    val conversationId: String = "",
    val activityType: String = "search",
    val description: String = "",
    val status: String = "completed",
    val details: Map<String, Any?> = emptyMap(),
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class SearchRun(
    @DocumentId val id: String = "",
    val conversationId: String = "",
    val messageId: String? = null,
    val query: String = "",
    val kind: String = "search",
    val engines: List<String> = emptyList(),
    val queries: List<String> = emptyList(),
    val lanes: List<Map<String, Any?>> = emptyList(),
    val lanesHash: String = "",
    val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class EngineKeyDoc(
    @DocumentId val id: String = "",
    val name: String = "",
    val secretValue: String = "",
    val updatedAt: Timestamp? = null,
)

data class PresetConfig(
    val engines: List<String> = emptyList(),
    val maxIterations: Int = 2,
    val maxResults: Int = 6,
    val evidenceRequired: Boolean = false,
    val useDorks: Boolean = false,
    val contradictionHunt: Boolean = false,
    val deepResearchDefault: Boolean = false,
    val uncensoredRecommended: Boolean = false,
)

data class ResearchPreset(
    val id: String,
    val label: String,
    val category: String,
    val description: String,
    val config: PresetConfig,
    val legacy: Boolean = false,
)

@Serializable
data class CustomDork(
    val id: String,
    val label: String,
    val group: String = "Custom",
    val pattern: String,
    val note: String = "",
)

data class EngineStatus(
    val engine: String,
    val status: String,
    val results: Int = 0,
    val detail: String? = null,
)

data class EngineIssue(
    val engine: String,
    val name: String,
    val status: String,
    val label: String,
    val detail: String,
    val warning: Boolean,
)

data class DroppedResult(
    val title: String,
    val rel: Double,
)

data class LaneYield(
    val lane: String,
    val engine: String,
    val returned: Int,
    val kept: Int,
    val offTopic: Int,
    val dropped: List<DroppedResult> = emptyList(),
)

data class ResearchPassSummary(
    val passNumber: Int,
    val queries: List<String>,
    val totalFound: Int,
    val newUnique: Int,
    val rationale: String,
)

data class ModelInfo(
    val id: String,
    val name: String,
    val provider: String,
    val supportsTools: Boolean = true,
    val note: String = "",
)

data class ModelNotice(
    val kind: String, // "fallback" or "served"
    val from: String,
    val to: String,
    val reason: String = "",
)

enum class LedgerVerdict { ESTABLISHED, CLAIMED, CONTESTED }

data class LedgerClaim(
    val citation: String?,
    val claim: String,
    val verdict: LedgerVerdict?,
)

enum class ClaimCheckStatus {
    SUPPORTED,
    UNSUPPORTED,
    UNCHECKED,
    UNKNOWN_CITATION,
    NO_CITATION,
    NOTHING_TO_CHECK,
}

enum class FallacyKind(val label: String) {
    NUMERIC_DIVERGENCE("Numeric Conflict"),
    SINGLE_SOURCE_SWEEP("Single-Source Generalization"),
    STALE_ON_RECENCY("Stale Date Extrapolation"),
    CORRELATION_LEAP("Unverified Causal Leap"),
    FALSE_ESTABLISHED("Overstated Verdict"),
}

data class ClaimAudit(
    val status: ClaimCheckStatus,
    val missing: List<String>,
    val citations: List<String>,
    val note: String,
    val fallacyFlags: List<FallacyKind> = emptyList(),
    val fallacyNote: String = "",
)

enum class GroundingStatus {
    GROUNDED,
    UNKNOWN_CITATION,
    NO_PAGE_TEXT,
    UNREAD_CITATION,
    UNSUPPORTED,
    UNCHECKED,
}

data class SentenceGrounding(
    val text: String,
    val citations: List<String>,
    val status: GroundingStatus,
    val missing: List<String>,
)

data class GroundingReport(
    val sentences: List<SentenceGrounding>,
    val unknownCitations: List<String>,
    val unreadCitations: List<String>,
    val flagged: List<SentenceGrounding>,
    val unchecked: List<SentenceGrounding>,
    val grounded: Int,
    val checked: Int,
    val summary: String,
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String, val permissionDenied: Boolean = false) : UiState<Nothing>
}
