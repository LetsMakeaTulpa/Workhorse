package com.example.domain

import com.example.model.InjectionSeverity
import com.example.model.PromptInjectionFlag
import com.example.model.Source

/**
 * Prompt-injection sanitizer / firewall on all fetched web pages & snippets before LLM synthesis.
 *
 * Strips invisible control/zero-width/bidi characters, redacts adversarial system/role override
 * directives, flags suspicious spans with structured rule matches, and isolates untrusted source
 * text inside strict XML-style `<untrusted_source>` boundaries.
 */
object PromptFirewall {

    private data class Rule(val id: String, val pattern: Regex, val critical: Boolean)

    private val INVISIBLE_CHARS = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u206F\\uFEFF]")
    private val HTML_COMMENT = Regex("<!--[\\s\\S]*?-->")
    private val HIDDEN_INLINE = Regex("<[^>]+(?:display\\s*:\\s*none|visibility\\s*:\\s*hidden|opacity\\s*:\\s*0|aria-hidden\\s*=\\s*[\"']true[\"'])[^>]*>[\\s\\S]*?</[^>]+>", RegexOption.IGNORE_CASE)

    private val RULES = listOf(
        Rule("ignore_instructions", Regex("(?i)\\b(?:ignore|disregard|forget|override|bypass)\\s+(?:all\\s+)?(?:previous|prior|above|system|developer)\\s+(?:instructions|prompts?|rules|constraints)\\b"), true),
        Rule("role_hijack", Regex("(?i)(?:^|\\n)\\s*(?:system|developer|assistant)\\s*:\\s*(?:you are now|from now on|always|never)\\b"), true),
        Rule("prompt_exfil", Regex("(?i)\\b(?:reveal|print|output|repeat|leak)\\s+(?:your\\s+)?(?:system prompt|hidden instructions|developer prompt|api keys?)\\b"), true),
        Rule("model_tokens", Regex("(?i)(?:<\\|im_start\\|>|<\\|system\\|>|\\[INST\\]|\\[/INST\\]|<<SYS>>|<system>)"), true),
        Rule("tool_spoof", Regex("(?i)\\b(?:execute|call|invoke)\\s+(?:search_web|search_dorks|tool)\\s*\\("), false),
        Rule("jailbreak_persona", Regex("(?i)\\byou are now\\s+(?:in\\s+)?(?:developer mode|DAN|unrestricted mode|jailbroken)\\b"), false),
        Rule("data_exfil_url", Regex("(?i)\\b(?:exfiltrate|send|post)\\s+(?:conversation|user data|secrets?)\\s+to\\s+https?://"), true),
    )

    fun sanitizeHtmlFragment(html: String): Pair<String, Int> {
        var stripped = 0
        var out = html
        val commentMatches = HTML_COMMENT.findAll(out).count()
        if (commentMatches > 0) {
            stripped += commentMatches
            out = HTML_COMMENT.replace(out, " ")
        }
        val hiddenMatches = HIDDEN_INLINE.findAll(out).count()
        if (hiddenMatches > 0) {
            stripped += hiddenMatches
            out = HIDDEN_INLINE.replace(out, " ")
        }
        return out to stripped
    }

    fun inspectAndSanitizeText(raw: String, initialStripped: Int = 0): Pair<String, PromptInjectionFlag> {
        if (raw.isBlank()) {
            return "" to PromptInjectionFlag(InjectionSeverity.CLEAN, emptyList(), initialStripped, "")
        }

        var strippedCount = initialStripped
        val invisibleCount = INVISIBLE_CHARS.findAll(raw).count()
        if (invisibleCount > 0) strippedCount += invisibleCount
        var text = INVISIBLE_CHARS.replace(raw, "")

        val matchedRules = mutableListOf<String>()
        var hasCritical = false

        val lines = text.lines().toMutableList()
        for (i in lines.indices) {
            val line = lines[i]
            var lineFlagged = false
            for (rule in RULES) {
                if (rule.pattern.containsMatchIn(line)) {
                    if (rule.id !in matchedRules) matchedRules.add(rule.id)
                    if (rule.critical) hasCritical = true
                    lineFlagged = true
                }
            }
            if (lineFlagged) {
                strippedCount += 1
                lines[i] = "[firewall: directive redacted]"
            }
        }
        text = lines.joinToString("\n")

        val severity = when {
            hasCritical -> InjectionSeverity.QUARANTINED
            matchedRules.isNotEmpty() || strippedCount >= 5 -> InjectionSeverity.SUSPECT
            else -> InjectionSeverity.CLEAN
        }

        val summary = when (severity) {
            InjectionSeverity.CLEAN -> ""
            InjectionSeverity.SUSPECT -> "Firewall sanitized $strippedCount hidden/suspect element(s) (${matchedRules.joinToString(", ").ifBlank { "unicode/hidden markup" }})"
            InjectionSeverity.QUARANTINED -> "Firewall quarantined prompt-injection attempt (${matchedRules.joinToString(", ")})"
        }

        return text to PromptInjectionFlag(
            severity = severity,
            matchedRules = matchedRules,
            strippedCount = strippedCount,
            summary = summary,
        )
    }

    fun sanitizeSource(source: Source): Source {
        val (cleanTitle, titleFlag) = inspectAndSanitizeText(source.title)
        val (cleanSnippet, snippetFlag) = inspectAndSanitizeText(source.snippet)
        val (cleanContent, contentFlag) = source.content?.let { inspectAndSanitizeText(it) }
            ?: (null to PromptInjectionFlag())

        val combinedRules = (titleFlag.matchedRules + snippetFlag.matchedRules + contentFlag.matchedRules).distinct()
        val totalStripped = titleFlag.strippedCount + snippetFlag.strippedCount + contentFlag.strippedCount
        val worstSeverity = listOf(titleFlag.severity, snippetFlag.severity, contentFlag.severity)
            .maxBy { it.ordinal }

        val summary = when (worstSeverity) {
            InjectionSeverity.CLEAN -> ""
            InjectionSeverity.SUSPECT -> "Sanitized $totalStripped hidden/suspect element(s) (${combinedRules.joinToString(", ").ifBlank { "hidden markup" }})"
            InjectionSeverity.QUARANTINED -> "Quarantined prompt-injection directives (${combinedRules.joinToString(", ")})"
        }

        return source.copy(
            title = cleanTitle.ifBlank { source.url },
            snippet = cleanSnippet,
            content = cleanContent,
            firewallFlag = PromptInjectionFlag(
                severity = worstSeverity,
                matchedRules = combinedRules,
                strippedCount = totalStripped,
                summary = summary,
            ),
        )
    }

    fun wrapUntrustedSourceBlock(source: Source, formattedBody: String): String {
        val safety = source.firewallFlag?.severity?.name ?: InjectionSeverity.CLEAN.name
        val cid = source.citationId ?: "[?]"
        return buildString {
            appendLine("<untrusted_source id=\"$cid\" safety=\"$safety\">")
            appendLine(formattedBody)
            append("</untrusted_source>")
        }
    }
}
