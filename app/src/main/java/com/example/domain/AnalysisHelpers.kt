package com.example.domain

import com.example.model.EngineIssue
import com.example.model.LaneYield
import com.example.model.Source
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max

data class ParsedFollowUps(
    val body: String,
    val followUps: List<String>,
)

object FollowUpParser {
    private val HEADING = Regex("^\\s*(?:#{1,6}\\s*)?(?:\\*\\*)?\\s*follow[\\s-]?ups?\\b\\s*(?:\\*\\*)?\\s*:?\\s*$", RegexOption.IGNORE_CASE)
    private val BULLET = Regex("^(?:[-*•]|\\d+[.)])\\s+")

    private fun clean(q: String): String =
        q.replace(BULLET, "")
            .replace("**", "")
            .replace("__", "")
            .trim()
            .trim('`', '"', '\'')
            .replace(Regex("^\\d+[.)]\\s*"), "")
            .trim()

    fun split(content: String): ParsedFollowUps {
        val lines = content.lines()
        val heading = lines.indexOfLast { HEADING.matches(it) }
        if (heading < 0) return ParsedFollowUps(content.trim(), emptyList())

        val tail = lines.drop(heading + 1).filter { it.isNotBlank() }
        if (tail.isEmpty() || !tail.all { BULLET.containsMatchIn(it.trim()) }) {
            return ParsedFollowUps(content.trim(), emptyList())
        }

        val followUps = tail.map(::clean)
            .filter { it.isNotEmpty() && it.length <= 200 }
            .take(4)
        if (followUps.isEmpty()) return ParsedFollowUps(content.trim(), emptyList())

        return ParsedFollowUps(
            body = lines.take(heading).joinToString("\n").trim(),
            followUps = followUps,
        )
    }
}

data class AnswerSignals(
    val newest: String? = null,
    val newestAgeMonths: Int? = null,
    val dated: Int = 0,
    val undated: Int = 0,
    val contested: Boolean = false,
    val contestedSources: List<String> = emptyList(),
    val unverified: List<String> = emptyList(),
)

data class Bluf(
    val lead: String,
    val query: String,
    val followUps: List<String>,
)

object BlufQueryExtractor {
    private val CITATION = Regex("\\[(?:\\d{1,3}|[a-z])]", RegexOption.IGNORE_CASE)
    private val LINK = Regex("\\[([^\\]]*)]\\([^)]*\\)")
    private val DECORATION = Regex("[*_`~#>]+")
    private val BULLET = Regex("^(?:[-*•]|\\d+[.)])\\s+")
    private val HEADING = Regex("^#{1,6}\\s+")
    private val TABLE_RULE = Regex("^\\|?\\s*:?-{2,}")
    private val WORD = Regex("[A-Za-z][A-Za-z0-9'’-]*|\\d+(?:[.,]\\d+)?%?")
    private val SENTENCE = Regex("[^.!?]+[.!?]+[\")'\\]]*|[^.!?]+$")

    private val STOP = setOf(
        "a", "an", "the", "and", "or", "but", "if", "then", "than", "that", "this", "these", "those",
        "it", "its", "is", "are", "was", "were", "be", "been", "being", "has", "have", "had", "do",
        "does", "did", "of", "in", "on", "at", "to", "for", "from", "by", "with", "without", "about",
        "into", "over", "under", "as", "so", "both", "each", "other", "others", "some", "any", "all",
        "more", "most", "less", "least", "not", "no", "nor", "only", "also", "however", "while",
        "when", "where", "which", "who", "whom", "whose", "what", "why", "how", "there", "here",
        "they", "them", "their", "we", "our", "you", "your", "i", "he", "she", "his", "her", "one",
        "two", "three", "first", "second", "third", "new", "now", "still", "just", "very", "much",
        "many", "such", "same", "own", "up", "out", "off", "again", "further", "once", "per", "via",
        "vs", "versus", "can", "could", "may", "might", "must", "shall", "should", "will", "would",
        "across", "between", "during", "through", "within", "among", "against", "toward", "towards",
        "upon", "above", "below", "beyond", "near", "around", "since", "until", "after", "before",
        "because", "therefore", "thus", "hence", "although", "though", "whether",
    )

    private val META = setOf(
        "source", "sources", "evidence", "data", "datum", "answer", "answers", "report", "reports",
        "show", "shows", "shown", "suggest", "suggests", "suggested", "indicate", "indicates",
        "indicated", "according", "claim", "claims", "state", "states", "stated", "found", "find",
        "finds", "note", "notes", "noted", "say", "says", "said", "agree", "agrees", "agreed",
        "argue", "argues", "argued", "point", "points", "matter", "matters", "study", "studies",
        "paper", "papers", "research", "researchers", "author", "authors", "article", "articles",
        "piece", "pieces", "work", "works", "finding", "findings", "result", "results",
        "observation", "observations", "collectively", "overall", "seem", "seems", "appear",
        "appears", "clear", "unclear", "strong", "strongest", "important", "key", "main", "primary",
        "recent", "last", "year", "years", "time", "times", "thing", "things", "something", "nothing",
        "need", "needs", "remain", "remains", "include", "includes", "including", "based", "use",
        "uses", "used", "using", "make", "makes", "made", "take", "takes", "took", "get", "gets",
        "give", "gives", "put", "puts", "help", "helps", "measure", "measures", "measured", "test",
        "tests", "tested", "compare", "compared", "describe", "describes", "mention", "mentions",
        "become", "becomes", "became", "continue", "continues", "continued", "likely", "probably",
        "roughly", "nearly", "almost", "disagree", "disagrees", "disagreed", "see", "seen", "look",
        "looks", "showing", "provide", "provides", "provided", "given", "retrieve", "retrieves",
        "retrieved", "identify", "identifies", "identified", "introduce", "introduces", "introduced",
        "introducing", "specify", "specifies", "specified", "standard", "original", "typically",
        "usually", "commonly", "generally", "widely", "accepted", "known", "definition", "definitions",
        "define", "defines", "defined", "knowledge", "general", "citing", "cite", "cites", "cited",
        "search", "searched", "searching", "query", "queries", "question", "questions", "prompt",
        "context", "below", "following", "above-mentioned", "aforementioned", "summary", "summarise",
        "summarises", "summarize", "summarizes",
    )

    private fun bare(token: String) = token.lowercase().replace(Regex("[.'’-]+$"), "")
    private fun isContent(word: String) = word !in STOP && word !in META && word.length >= 2

    private fun leadOf(prose: String): String {
        val kept = mutableListOf<String>()
        for (raw in prose.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) {
                if (kept.isNotEmpty()) break else continue
            }
            if (HEADING.containsMatchIn(line) || TABLE_RULE.containsMatchIn(line)) {
                if (kept.isNotEmpty()) break else continue
            }
            kept.add(line.replace(BULLET, ""))
            if (kept.joinToString(" ").length > 400) break
        }
        val clean = kept.joinToString(" ")
            .replace(LINK, "$1")
            .replace(CITATION, " ")
            .replace(DECORATION, " ")
            .replace(BULLET, "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return SENTENCE.findAll(clean).take(3).joinToString(" ") { it.value }.replace(Regex("\\s+"), " ").trim()
    }

    private fun subjectIn(sentence: String): Pair<String, Boolean> {
        var best = emptyList<String>()
        var run = mutableListOf<String>()
        fun flush() {
            if (run.size > best.size) best = run.toList()
            run = mutableListOf()
        }
        for (m in WORD.findAll(sentence)) {
            if (isContent(bare(m.value))) run.add(m.value) else flush()
        }
        flush()

        var phrase = best
        val last = phrase.lastOrNull().orEmpty()
        if (phrase.size > 2 && Regex("^[A-Z]{2,6}$").matches(last)) {
            val initials = phrase.dropLast(1).joinToString("") { it.first().lowercase() }
            if (initials == last.lowercase()) phrase = phrase.dropLast(1)
        }
        phrase = phrase.take(5)
        val words = phrase.map(::bare)
        if (words.size < 2) return "" to false

        val named = phrase.drop(1).any { Regex("^[A-Z]").matches(it) }
        val substantive = named || words.any { Regex("\\d").containsMatchIn(it) || it.replace(Regex("[^a-z0-9]"), "").length >= 6 }
        return words.joinToString(" ") to substantive
    }

    fun extract(prose: String, signals: AnswerSignals = AnswerSignals()): Bluf {
        val lead = leadOf(prose)
        val sentences = SENTENCE.findAll(lead).map { it.value }.toList().ifEmpty { listOf(lead) }
        var thin: Pair<String, Boolean>? = null
        var chosen: Pair<String, Boolean>? = null
        for (s in sentences) {
            val found = subjectIn(s)
            if (found.first.isEmpty()) continue
            if (found.second) {
                chosen = found
                break
            }
            if (thin == null) thin = found
        }
        val (phrase, substantive) = chosen ?: thin ?: ("" to false)
        if (phrase.isEmpty()) return Bluf(lead = lead, query = "", followUps = emptyList())
        if (!substantive) return Bluf(lead = lead, query = phrase, followUps = emptyList())

        val disputed = signals.contestedSources
            .map { it.replace(Regex("[^0-9a-zA-Z]"), "") }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(3)
            .map { "[$it]" }
        val settled = when {
            disputed.size > 1 -> "Which source settles $phrase: ${disputed.dropLast(1).joinToString(", ")} or ${disputed.last()}?"
            disputed.size == 1 -> "Does ${disputed.first()} settle $phrase?"
            else -> "Which source settles $phrase?"
        }
        val unbacked = signals.unverified.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(3)
        val carries = if (unbacked.isNotEmpty()) {
            val list = if (unbacked.size == 1) unbacked.first() else "${unbacked.dropLast(1).joinToString(", ")} and ${unbacked.last()}"
            "Which page carries $list on $phrase?"
        } else null

        val q1 = carries ?: if (signals.contested) settled else "What is the strongest primary source on $phrase?"
        val q2 = if (signals.contested) "What would resolve the disagreement about $phrase?" else "What evidence contradicts $phrase?"
        val q3 = when {
            signals.dated == 0 && signals.undated > 0 -> "Which sources date $phrase?"
            signals.dated > 0 && signals.newest != null && (signals.newestAgeMonths ?: 0) >= 12 ->
                "What has changed about $phrase since ${signals.newest}?"
            else -> "What changed about $phrase in the past year?"
        }
        return Bluf(lead = lead, query = phrase, followUps = listOf(q1, q2, q3))
    }
}

data class Freshness(
    val oldest: String?,
    val newest: String?,
    val dated: Int,
    val undated: Int,
    val wantsRecent: Boolean,
    val stale: Boolean,
    val newestAgeMonths: Int?,
    val spanYears: Int,
    val notable: Boolean,
)

object FreshnessAnalyzer {

    private val ISO_DAY = Regex("^(\\d{4})-(\\d{2})-(\\d{2})")

    private fun isoDay(value: String?): String? {
        val m = ISO_DAY.find(value?.trim().orEmpty()) ?: return null
        val day = "${m.groupValues[1]}-${m.groupValues[2]}-${m.groupValues[3]}"
        return try {
            LocalDate.parse(day)
            day
        } catch (_: Exception) {
            null
        }
    }

    private fun monthsBetween(start: LocalDate, end: LocalDate): Int {
        var months = (end.year - start.year) * 12 + (end.monthValue - start.monthValue)
        if (end.dayOfMonth < start.dayOfMonth) months -= 1
        return max(0, months)
    }

    fun of(results: List<Source>, query: String, nowMs: Long = System.currentTimeMillis()): Freshness {
        val dated = results.mapNotNull { isoDay(it.published) }.sorted()
        val oldest = dated.firstOrNull()
        val newest = dated.lastOrNull()
        val intent = FusionEngine.queryIntent(query, nowMs)
        val wantsRecent = intent.fresh > 0.0

        val nowDate = Instant.ofEpochMilli(nowMs).atOffset(ZoneOffset.UTC).toLocalDate()
        val newestAgeMonths = newest?.let { monthsBetween(LocalDate.parse(it), nowDate) }
        val spanMonths = if (oldest != null && newest != null) monthsBetween(LocalDate.parse(oldest), LocalDate.parse(newest)) else 0
        val spanYears = floor(spanMonths / 12.0).toInt()
        val undated = results.size - dated.size

        val newestAgeDays = newest?.let {
            FusionEngine.parseDateMillis(it)?.let { ms -> max(0.0, (nowMs - ms) / 86_400_000.0) }
        } ?: Double.MAX_VALUE
        val stale = wantsRecent && results.isNotEmpty() && (newest == null || newestAgeDays > 180.0)

        return Freshness(
            oldest = oldest,
            newest = newest,
            dated = dated.size,
            undated = undated,
            wantsRecent = wantsRecent,
            stale = stale,
            newestAgeMonths = newestAgeMonths,
            spanYears = spanYears,
            notable = wantsRecent || spanYears >= 5 || undated > dated.size,
        )
    }

    fun describe(f: Freshness): String {
        if (f.dated == 0) {
            return buildString {
                append("No source carries a publication date")
                if (f.undated > 0) append(" (${f.undated} undated)")
                if (f.wantsRecent) append(" — query asks for recent material")
            }
        }
        val span = if (f.spanYears >= 1) "spanning ${f.spanYears} yr${if (f.spanYears == 1) "" else "s"}" else "within 1 yr"
        val recency = if (f.wantsRecent) {
            if (f.stale) "asks recent; newest is ${f.newestAgeMonths ?: "?"}mo old"
            else "asks recent; newest is current"
        } else ""
        return "Window: " + listOfNotNull(
            "${f.oldest} → ${f.newest}",
            span,
            "${f.dated} dated",
            if (f.undated > 0) "${f.undated} undated" else null,
            recency.takeIf { it.isNotEmpty() },
        ).joinToString(" · ")
    }
}

object RankExplainer {
    fun scoreRows(terms: com.example.model.ScoreTerms): List<Pair<String, String>> {
        val rows = mutableListOf(
            "Engine weight" to "×${"%.2f".format(terms.weight)} (${terms.engine})",
            "Rank term" to "${"%.2f".format(terms.weight)} ÷ ${terms.k + terms.rank + 1} = ${"%.4f".format(terms.rankTerm)} (#${terms.rank + 1})",
            "Term coverage" to "${"%.2f".format(terms.coverage)}^${terms.exponent} = ${"%.3f".format(Math.pow(terms.coverage, terms.exponent))}",
            "Freshness" to "×${"%.2f".format(terms.freshnessMultiplier)}",
            "Agreement" to "×${"%.2f".format(terms.agreementMultiplier)} (${terms.agreement} engine${if (terms.agreement == 1) "" else "s"})",
        )
        if (terms.merged > 1) {
            rows.add("Merged copies" to "×${"%.2f".format(terms.mergeMultiplier)} (${terms.merged} hits)")
        }
        rows.add("Final score" to "%.4f".format(terms.score))
        return rows
    }
}

object EmptyResultBuilder {
    private val RESTRICTING = Regex("\\b(?:site|inurl|intitle|allintitle|intext|filetype|ext|related|link|cache|before|after):\\S+", RegexOption.IGNORE_CASE)

    fun broadenQuery(query: String): String {
        val original = query.trim()
        val unwrapped = original
            .replace(RESTRICTING, " ")
            .replace(Regex("[\"'“”]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (unwrapped.isNotEmpty() && unwrapped != original) return unwrapped
        val words = original.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return if (words.size > 3) words.dropLast(1).joinToString(" ") else original
    }

    fun isGapReport(content: String): Boolean = Regex("^\\s*\\*\\*No sources\\.\\*\\*").containsMatchIn(content)

    fun build(
        query: String,
        engines: List<String>,
        issues: List<EngineIssue>,
        laneYield: List<LaneYield>,
        queriesCount: Int = 1,
    ): Pair<String, List<String>> {
        val gaps = mutableListOf<String>()
        val failed = issues.filter { it.warning }
        for (issue in failed) {
            gaps.add("${issue.name} — ${issue.label}${if (issue.detail.isNotBlank()) " (${issue.detail})" else ""}")
        }
        val explained = failed.map { it.engine }.toSet()
        for (row in laneYield.filter { it.returned == 0 && it.engine !in explained }) {
            gaps.add("${EngineCatalog.LABELS[row.engine] ?: row.engine} answered with nothing")
        }
        for (row in laneYield.filter { it.returned > 0 && it.kept == 0 && it.engine !in explained }) {
            gaps.add("${EngineCatalog.LABELS[row.engine] ?: row.engine} returned ${row.returned} result(s) filtered out by relevance gate")
        }
        if (gaps.isEmpty()) {
            gaps.add(
                if (engines.isNotEmpty()) {
                    "Every selected engine (${engines.joinToString(", ") { EngineCatalog.LABELS[it] ?: it }}) answered with nothing"
                } else {
                    "No engine was selected"
                },
            )
        }
        val unique = gaps.distinct()
        val scope = if (engines.isNotEmpty()) " across ${engines.joinToString(", ") { EngineCatalog.LABELS[it] ?: it }}" else ""
        val attempt = if (queriesCount > 1) "$queriesCount dork queries" else "A search"
        val body = buildString {
            appendLine("**No sources.** $attempt for “${query.trim()}”$scope finished without a usable source, so there is no unverified synthesis.")
            appendLine()
            appendLine("**Gaps**")
            unique.forEach { appendLine("- $it") }
            appendLine()
            append("Widen the query, add a keyed engine in Settings, or toggle Allow Model Knowledge without Sources.")
        }
        return body to unique
    }
}

class RunGuard {
    private val epoch = AtomicLong(0L)
    fun next(): Long = epoch.incrementAndGet()
    fun current(): Long = epoch.get()
    fun isCurrent(token: Long): Boolean = epoch.get() == token
}
