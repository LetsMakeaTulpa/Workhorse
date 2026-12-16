package com.example.domain

import com.example.model.ClaimAudit
import com.example.model.ClaimCheckStatus
import com.example.model.FallacyKind
import com.example.model.GroundingReport
import com.example.model.GroundingStatus
import com.example.model.LedgerClaim
import com.example.model.LedgerVerdict
import com.example.model.SentenceGrounding
import com.example.model.Source

data class ParsedLedger(
    val body: String,
    val claims: List<LedgerClaim>,
)

object ClaimLedgerParser {

    private val HEADING = Regex("^\\s*(?:#{1,6}\\s*)?(?:\\*\\*|__)?\\s*claim\\s+ledger\\s*:?\\s*(?:\\*\\*|__)?\\s*$", RegexOption.IGNORE_CASE)
    private val NEXT_HEADING = Regex("^\\s*(?:#{1,6}\\s+\\S|\\*\\*[^*]+\\*\\*\\s*$|(?:follow[\\s-]?ups?|sources|references)\\b\\s*:?\\s*$)", RegexOption.IGNORE_CASE)
    private val BULLET = Regex("^\\s*(?:[-*•]|\\d+[.)])\\s+")
    private val VERDICT = Regex("^(established|claimed|contested)\\b[\\s.!]*$", RegexOption.IGNORE_CASE)
    private val CITATION = Regex("^\\[(\\d{1,3})]")
    private val SEPARATOR = Regex("^\\s*\\|?[\\s:|-]+\\|?\\s*$")
    private val HEADER_CELLS = Regex("^(?:claims?|statements?|status|verdict|state|basis)s?$", RegexOption.IGNORE_CASE)

    private fun tidy(text: String): String =
        text.replace("**", "").replace("__", "").trim().trim('`', '"', '\'')

    private fun withCitation(text: String): Pair<String?, String> {
        val match = CITATION.find(text) ?: return null to text
        val id = "[${match.groupValues[1]}]"
        return id to text.removeRange(match.range).trim()
    }

    private fun rowFrom(line: String): LedgerClaim? {
        var text = line.trim()
        if (text.isEmpty() || SEPARATOR.matches(text)) return null
        text = text.replace(BULLET, "").trim()
        if (text.isEmpty()) return null

        val cells = text.trim('|').split('|').map { tidy(it) }.filter { it.isNotEmpty() }
        if (cells.size >= 2) {
            if (HEADER_CELLS.matches(cells.first()) && HEADER_CELLS.matches(cells.last())) return null
            val tail = cells.last()
            val verdictMatch = VERDICT.matchEntire(tail)
            val verdict = verdictMatch?.groupValues?.get(1)?.uppercase()?.let {
                enumValues<LedgerVerdict>().firstOrNull { v -> v.name == it }
            }
            val claimRaw = (if (verdict != null) cells.dropLast(1) else cells).joinToString(" — ")
            val (citation, bare) = withCitation(claimRaw)
            return if (bare.length >= 3) LedgerClaim(citation, bare, verdict) else null
        }

        val dashSplit = Regex("^(.+)\\s+[—–]\\s+(.+)$").matchEntire(text)
            ?: Regex("^(.+)\\s+-\\s+(.+)$").matchEntire(text)
        val verdictText = dashSplit?.let { tidy(it.groupValues[2]) }.orEmpty()
        val verdictMatch = VERDICT.matchEntire(verdictText)
        if (dashSplit != null && verdictMatch != null) {
            val (citation, claim) = withCitation(tidy(dashSplit.groupValues[1]))
            val verdict = enumValues<LedgerVerdict>().firstOrNull {
                it.name == verdictMatch.groupValues[1].uppercase()
            }
            return if (claim.length >= 3) LedgerClaim(citation, claim, verdict) else null
        }

        val (citation, claim) = withCitation(tidy(text))
        return if (claim.length >= 3) LedgerClaim(citation, claim, null) else null
    }

    fun split(content: String): ParsedLedger {
        val lines = content.lines()
        val heading = lines.indexOfFirst { HEADING.matches(it) }
        if (heading < 0) return ParsedLedger(body = content.trim(), claims = emptyList())

        val section = mutableListOf<String>()
        for (line in lines.drop(heading + 1)) {
            if (NEXT_HEADING.matches(line)) break
            section.add(line)
        }
        val claims = section.mapNotNull { rowFrom(it) }
        if (claims.isEmpty()) return ParsedLedger(body = content.trim(), claims = emptyList())

        val body = lines.take(heading).joinToString("\n").trim()
        return ParsedLedger(body = body, claims = claims.take(8))
    }
}

object GroundingAuditor {

    private val ID = Regex("\\[(\\d{1,3})]")
    private val NOT_A_BREAK = Regex("(?:\\b(?:e\\.g|i\\.e|vs|etc|fig|no|dr|mr|mrs|ms|prof|approx|ca|cf|al|ed|eds|pp|p|vol)\\.)$", RegexOption.IGNORE_CASE)
    private val NOT_A_NAME = setOf(
        "the", "this", "that", "these", "those", "there", "then", "they", "their", "them", "it", "its",
        "in", "on", "at", "by", "for", "from", "with", "without", "and", "or", "but", "if", "when", "while",
        "as", "to", "of", "a", "an", "is", "are", "was", "were", "be", "been", "has", "have", "had", "not",
        "however", "also", "note", "notably", "first", "second", "third", "finally", "overall", "in short",
        "sources", "source", "answer", "summary", "evidence", "grounding", "citation", "citations",
        "yes", "no", "ok", "okay", "here", "below", "above", "still", "yet", "so", "thus", "therefore",
        "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "both", "each",
        "many", "most", "some", "all", "any", "more", "less", "new", "old", "other", "another", "same",
        "january", "february", "march", "april", "may", "june", "july", "august", "september", "october",
        "november", "december", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
    )

    private val FIGURE_PATTERN = Regex(
        "(?:[$€£]\\s?\\d[\\d.,]*|\\b\\d[\\d.,]*\\s?(?:%|percent|‰|bn|billion|million|trillion|k|ms|gb|mb|tb|kg|km|mi|°c|°f)|\\b\\d[\\d.,]*\\b)",
        RegexOption.IGNORE_CASE,
    )

    fun normalize(text: String): String =
        text.lowercase()
            .replace('’', '\'')
            .replace('‘', '\'')
            .replace('“', '"')
            .replace('”', '"')
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun checkableProse(answer: String): String =
        answer
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("`[^`]*`"), " ")
            .replace(Regex("^\\s*\\|.*\\|\\s*$", RegexOption.MULTILINE), " ")
            .replace(Regex("^\\s*#{1,6}\\s+.*$", RegexOption.MULTILINE), " ")
            .replace(Regex("^\\s*[-*+]\\s+\\[[ x]]\\s+", RegexOption.MULTILINE), " ")

    fun splitSentences(answer: String): List<String> {
        val text = checkableProse(answer)
        val parts = mutableListOf<String>()
        for (block in text.split(Regex("\\n{2,}"))) {
            val lines = block.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
            for (line in lines) {
                val pieces = line.split(Regex("(?<=[.!?])\\s+"))
                for (piece in pieces) {
                    if (piece.isBlank()) continue
                    val last = parts.lastOrNull()
                    if (last != null && NOT_A_BREAK.containsMatchIn(last)) {
                        parts[parts.lastIndex] = "$last $piece"
                    } else {
                        parts.add(piece)
                    }
                }
            }
        }
        return parts.map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun citationIds(sentence: String): List<String> =
        ID.findAll(sentence).map { it.groupValues[1] }.distinct().toList()

    fun figures(sentence: String): List<String> {
        val found = linkedSetOf<String>()
        for (match in FIGURE_PATTERN.findAll(sentence)) {
            val raw = match.value.trim()
            val digits = raw.replace(Regex("\\D"), "")
            val hasUnit = Regex("[%‰a-z$€£]", RegexOption.IGNORE_CASE).containsMatchIn(raw)
            if (digits.length >= 2 || hasUnit) found.add(raw)
        }
        return found.toList()
    }

    fun names(sentence: String, question: String = ""): List<String> {
        val asked = normalize(question)
        val words = sentence.replace(ID, " ").split(Regex("\\s+")).filter { it.isNotBlank() }
        val found = linkedSetOf<String>()
        val current = mutableListOf<Pair<String, Int>>()

        fun flush() {
            if (current.isEmpty()) return
            val phrase = current.joinToString(" ") { it.first }
            val startsSentence = current.first().second == 0
            val single = current.size == 1
            val key = normalize(phrase)
            current.clear()
            if (key.length < 3 || key in NOT_A_NAME) return
            if (single && startsSentence) return
            val isAcronym = Regex("^[A-Z][A-Z0-9]+$").matches(phrase)
            if (single && !isAcronym && phrase.length < 4) return
            if (asked.isNotEmpty() && key in asked) return
            found.add(phrase)
        }

        words.forEachIndexed { idx, word ->
            val clean = word.replace(Regex("^[(\"'“\\[*]+"), "").replace(Regex("[)\"'”\\]*,.;:!?]+$"), "")
            if (idx > 0 && Regex("^[A-Z][\\w'’-]*").matches(clean)) {
                current.add(clean to idx)
            } else {
                flush()
            }
        }
        flush()
        return found.toList()
    }

    fun figurePresent(figure: String, haystack: String): Boolean {
        val normFig = normalize(figure)
        if (" $haystack ".contains(" $normFig ") || haystack.contains(" $normFig")) return true
        val plain = figure.replace(Regex("[$€£,\\s]"), "").lowercase()
        return plain.isNotEmpty() && haystack.replace(Regex("[$€£,\\s]"), "").contains(plain)
    }

    fun namePresent(name: String, haystack: String): Boolean =
        haystack.contains(normalize(name))

    private fun givenText(source: Source): String =
        normalize(
            SourceContextFormatter.pageTextForPrompt(
                source,
                source.promptChars ?: SourceContextFormatter.PROMPT_CONTENT_CHARS,
            ),
        )

    fun hasPageText(source: Source): Boolean = givenText(source).isNotEmpty()

    fun pageTextOf(sources: List<Source>): String =
        sources.map { givenText(it) }.filter { it.isNotEmpty() }.joinToString(" ")

    private fun wasGiven(source: Source): Boolean = when (source.promptReason) {
        "given", "trimmed" -> true
        null -> source.inPrompt == true
        else -> false
    }

    data class CitationIndex(
        val byId: Map<String, Source>,
        val withheld: Map<String, Source>,
    )

    fun indexCitations(sources: List<Source>): CitationIndex {
        val marked = sources.any { it.inPrompt != null || it.promptReason != null }
        val byId = linkedMapOf<String, Source>()
        val withheld = linkedMapOf<String, Source>()
        sources.forEachIndexed { index, source ->
            val id = (source.citationId ?: "[${index + 1}]").replace("[", "").replace("]", "").trim()
            if (id.isNotEmpty()) {
                if (!marked || wasGiven(source)) byId[id] = source else withheld[id] = source
            }
        }
        return CitationIndex(byId = byId, withheld = withheld)
    }

    fun check(answer: String, sources: List<Source>, question: String = ""): GroundingReport {
        val index = indexCitations(sources)
        val unknown = linkedSetOf<String>()
        val unread = linkedSetOf<String>()
        val sentences = mutableListOf<SentenceGrounding>()

        for (text in splitSentences(answer)) {
            val ids = citationIds(text)
            val figs = figures(text)
            val nms = names(text, question)
            val claims = figs + nms

            if (ids.isEmpty()) {
                sentences.add(
                    SentenceGrounding(
                        text = text,
                        citations = emptyList(),
                        status = if (claims.isNotEmpty()) GroundingStatus.UNSUPPORTED else GroundingStatus.UNCHECKED,
                        missing = claims,
                    ),
                )
                continue
            }

            val cited = ids.mapNotNull { index.byId[it] }
            val missingIds = ids.filter { it !in index.byId && it !in index.withheld }
            val unreadIds = ids.filter { it in index.withheld }
            unknown.addAll(missingIds)
            unread.addAll(unreadIds)

            if (missingIds.isNotEmpty()) {
                sentences.add(SentenceGrounding(text, ids, GroundingStatus.UNKNOWN_CITATION, missingIds.map { "[$it]" }))
                continue
            }
            if (cited.isEmpty()) {
                sentences.add(SentenceGrounding(text, ids, GroundingStatus.UNREAD_CITATION, unreadIds.map { "[$it]" }))
                continue
            }
            if (claims.isEmpty()) {
                sentences.add(SentenceGrounding(text, ids, GroundingStatus.UNCHECKED, emptyList()))
                continue
            }

            val pages = cited.filter { hasPageText(it) }
            if (pages.isEmpty()) {
                sentences.add(SentenceGrounding(text, ids, GroundingStatus.NO_PAGE_TEXT, emptyList()))
                continue
            }

            val haystack = pageTextOf(pages)
            val missing = figs.filterNot { figurePresent(it, haystack) } +
                nms.filterNot { namePresent(it, haystack) }
            sentences.add(
                SentenceGrounding(
                    text = text,
                    citations = ids,
                    status = if (missing.isNotEmpty()) GroundingStatus.UNSUPPORTED else GroundingStatus.GROUNDED,
                    missing = missing,
                ),
            )
        }

        val flagged = sentences.filter {
            it.status == GroundingStatus.UNSUPPORTED ||
                it.status == GroundingStatus.UNKNOWN_CITATION ||
                it.status == GroundingStatus.UNREAD_CITATION
        }
        val unchecked = sentences.filter { it.status == GroundingStatus.NO_PAGE_TEXT }
        val grounded = sentences.count { it.status == GroundingStatus.GROUNDED }
        val checked = sentences.count { it.status != GroundingStatus.UNCHECKED }

        val parts = mutableListOf<String>()
        if (unknown.isNotEmpty()) {
            parts.add("${unknown.size} citation${if (unknown.size == 1) "" else "s"} that no source provides (${unknown.joinToString(", ") { "[$it]" }})")
        }
        if (unread.isNotEmpty()) {
            parts.add("${unread.size} citation${if (unread.size == 1) "" else "s"} to panel-only sources (${unread.joinToString(", ") { "[$it]" }})")
        }
        val unsupportedCount = flagged.count { it.status == GroundingStatus.UNSUPPORTED }
        if (unsupportedCount > 0) {
            parts.add("$unsupportedCount sentence${if (unsupportedCount == 1) "" else "s"} with figures or names not found in cited pages")
        }
        if (unchecked.isNotEmpty()) {
            parts.add("${unchecked.size} could not be checked (snippet only)")
        }

        val summary = when {
            checked == 0 -> ""
            parts.isEmpty() -> if (grounded == 1) "All 1 checked sentence matches its source" else "All $grounded checked sentences match their sources"
            else -> parts.joinToString(" · ")
        }

        return GroundingReport(
            sentences = sentences,
            unknownCitations = unknown.toList(),
            unreadCitations = unread.toList(),
            flagged = flagged,
            unchecked = unchecked,
            grounded = grounded,
            checked = checked,
            summary = summary,
        )
    }
}

/**
 * Claim Ledger Auditor + Contradiction & Logical Fallacy Checker.
 */
object ClaimAuditor {

    private val ABSOLUTE_WORDS = Regex("\\b(?:always|never|all|every|zero|completely|proves|proved|guarantees|eliminates)\\b", RegexOption.IGNORE_CASE)
    private val CAUSAL_LEAP = Regex("\\b(?:therefore proves|directly caused|proves that|definitely causes|causes)\\b", RegexOption.IGNORE_CASE)
    private val CORRELATION_SOURCE = Regex("\\b(?:correlat|associat|observational|survey|anecdotal)\\b", RegexOption.IGNORE_CASE)

    private fun bracketed(ids: List<String>) = ids.joinToString(" ") { "[$it]" }

    fun audit(claims: List<LedgerClaim>, sources: List<Source>, question: String = ""): List<ClaimAudit> {
        val index = GroundingAuditor.indexCitations(sources)
        val intent = FusionEngine.queryIntent(question)

        // Collect all numeric tokens per claim to check inter-claim / inter-source divergence
        val claimNumbersByTopic: List<List<String>> = claims.map { row ->
            GroundingAuditor.figures(row.claim).map { it.replace(Regex("[^0-9.]"), "") }.filter { it.isNotEmpty() }
        }

        return claims.mapIndexed { idx, row ->
            val citations = GroundingAuditor.citationIds(row.citation.orEmpty())
            val claimedFigs = GroundingAuditor.figures(row.claim)
            val claimedNames = GroundingAuditor.names(row.claim, question)
            val claimed = claimedFigs + claimedNames

            val fallacyFlags = mutableListOf<FallacyKind>()
            val fallacyNotes = mutableListOf<String>()

            // Fallacy 1: Universal / absolute claim backed by <= 1 source
            if (ABSOLUTE_WORDS.containsMatchIn(row.claim) && citations.size <= 1) {
                fallacyFlags.add(FallacyKind.SINGLE_SOURCE_SWEEP)
                fallacyNotes.add("Universal phrasing backed by ${citations.size} citation")
            }

            // Fallacy 2: Stale-date extrapolation on a recency-seeking query
            val citedSources = citations.mapNotNull { index.byId[it] ?: index.withheld[it] }
            if (intent.fresh >= 0.5 && citedSources.isNotEmpty()) {
                val nowMs = System.currentTimeMillis()
                val agesDays = citedSources.mapNotNull { src ->
                    FusionEngine.parseDateMillis(src.published)?.let { (nowMs - it) / 86_400_000.0 }
                }
                if (agesDays.isNotEmpty() && agesDays.all { it > 365.0 }) {
                    fallacyFlags.add(FallacyKind.STALE_ON_RECENCY)
                    fallacyNotes.add("Recency query relies on source(s) >1 year old")
                }
            }

            // Fallacy 3: Causal leap over observational/correlational text
            val sourceCorpus = citedSources.joinToString(" ") { "${it.snippet} ${it.content.orEmpty()}" }
            if (CAUSAL_LEAP.containsMatchIn(row.claim) && CORRELATION_SOURCE.containsMatchIn(sourceCorpus)) {
                fallacyFlags.add(FallacyKind.CORRELATION_LEAP)
                fallacyNotes.add("Causal phrasing over observational/correlational text")
            }

            // Contradiction check: conflicting numbers across sibling ledger claims sharing >= 2 non-trivial tokens
            val rowTokens = FusionEngine.tokens(row.claim).filter { it.length >= 4 }.toSet()
            val myNums = claimNumbersByTopic[idx]
            if (myNums.isNotEmpty() && rowTokens.size >= 2) {
                for (otherIdx in claims.indices) {
                    if (otherIdx == idx) continue
                    val otherTokens = FusionEngine.tokens(claims[otherIdx].claim).filter { it.length >= 4 }.toSet()
                    val shared = rowTokens.intersect(otherTokens).size
                    val otherNums = claimNumbersByTopic[otherIdx]
                    if (shared >= 2 && otherNums.isNotEmpty() && myNums.none { it in otherNums }) {
                        fallacyFlags.add(FallacyKind.NUMERIC_DIVERGENCE)
                        fallacyNotes.add("Conflicts numerically with ledger claim #${otherIdx + 1} (${otherNums.first()})")
                        break
                    }
                }
            }

            val baseAudit = when {
                claimed.isEmpty() -> ClaimAudit(
                    status = ClaimCheckStatus.NOTHING_TO_CHECK,
                    missing = emptyList(),
                    citations = citations,
                    note = "",
                )
                citations.isEmpty() -> ClaimAudit(
                    status = ClaimCheckStatus.NO_CITATION,
                    missing = claimed,
                    citations = citations,
                    note = "${claimed.joinToString(", ")} with no citation saying where it comes from",
                )
                citations.any { it !in index.byId && it !in index.withheld } -> {
                    val unknown = citations.filter { it !in index.byId && it !in index.withheld }
                    ClaimAudit(
                        status = ClaimCheckStatus.UNKNOWN_CITATION,
                        missing = claimed,
                        citations = citations,
                        note = "Cites ${bracketed(unknown)}, which this answer has no source for",
                    )
                }
                else -> {
                    val cited = citations.mapNotNull { index.byId[it] }
                    val pages = cited.filter { GroundingAuditor.hasPageText(it) }
                    if (pages.isEmpty()) {
                        ClaimAudit(
                            status = ClaimCheckStatus.UNCHECKED,
                            missing = emptyList(),
                            citations = citations,
                            note = "${bracketed(citations)} returned snippet only — full page not fetched",
                        )
                    } else {
                        val haystack = GroundingAuditor.pageTextOf(pages)
                        val missing = claimedFigs.filterNot { GroundingAuditor.figurePresent(it, haystack) } +
                            claimedNames.filterNot { GroundingAuditor.namePresent(it, haystack) }
                        ClaimAudit(
                            status = if (missing.isNotEmpty()) ClaimCheckStatus.UNSUPPORTED else ClaimCheckStatus.SUPPORTED,
                            missing = missing,
                            citations = citations,
                            note = if (missing.isNotEmpty()) "${missing.joinToString(", ")} not found in ${bracketed(citations)}" else "",
                        )
                    }
                }
            }

            // Overstated verdict if marked ESTABLISHED while evidence contradicts or diverges numerically
            if (row.verdict == LedgerVerdict.ESTABLISHED &&
                (contradicts(baseAudit) || FallacyKind.NUMERIC_DIVERGENCE in fallacyFlags)
            ) {
                fallacyFlags.add(FallacyKind.FALSE_ESTABLISHED)
                fallacyNotes.add("Marked 'established' despite contradicting evidence")
            }

            baseAudit.copy(
                fallacyFlags = fallacyFlags.distinct(),
                fallacyNote = fallacyNotes.distinct().joinToString(" · "),
            )
        }
    }

    fun contradicts(audit: ClaimAudit?): Boolean =
        audit?.status == ClaimCheckStatus.UNSUPPORTED ||
            audit?.status == ClaimCheckStatus.UNKNOWN_CITATION ||
            audit?.status == ClaimCheckStatus.NO_CITATION
}
