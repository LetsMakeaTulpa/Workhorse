package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.AnswerSignals
import com.example.domain.BlufQueryExtractor
import com.example.domain.ClaimLedgerParser
import com.example.domain.DorkOfferParser
import com.example.domain.EmptyResultBuilder
import com.example.domain.FollowUpParser
import com.example.domain.FreshnessAnalyzer
import com.example.domain.GroundingAuditor
import com.example.model.InjectionSeverity
import com.example.model.Message
import com.example.model.Source
import com.example.ui.theme.LocalFieldworkPalette

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MessageBubble(
    message: Message,
    userPromptForTurn: String,
    isStreaming: Boolean = false,
    onCitationClick: (Source) -> Unit,
    onFollowUpClick: (String) -> Unit,
    onRetry: (Message, Boolean, String?) -> Unit,
    onRate: (Message, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFieldworkPalette.current
    val isUser = message.role == "user"

    if (isUser) {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Surface(
                color = palette.bgHighlight,
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, palette.borderStrong),
                modifier = Modifier.fillMaxWidth(0.88f).testTag("user_message_${message.id}"),
            ) {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.textPrimary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
        return
    }

    val sources = remember(message.searchResults) { message.parsedSources() }
    val followUpSplit = remember(message.content) { FollowUpParser.split(message.content) }
    val ledgerSplit = remember(followUpSplit.body) { ClaimLedgerParser.split(followUpSplit.body) }
    val grounding = remember(ledgerSplit.body, sources) {
        if (sources.isNotEmpty() && !isStreaming) GroundingAuditor.check(ledgerSplit.body, sources) else null
    }
    val freshness = remember(sources, userPromptForTurn) {
        if (sources.isNotEmpty()) FreshnessAnalyzer.of(sources, userPromptForTurn) else null
    }
    val dorkOffers = remember(message.content) { DorkOfferParser.extract(message.content) }
    val bluf = remember(ledgerSplit.body, freshness) {
        if (!isStreaming && ledgerSplit.body.length > 40) {
            BlufQueryExtractor.extract(
                ledgerSplit.body,
                AnswerSignals(
                    newest = freshness?.newest,
                    newestAgeMonths = freshness?.newestAgeMonths,
                    dated = freshness?.dated ?: 0,
                    undated = freshness?.undated ?: 0,
                ),
            )
        } else null
    }

    var showPromptInspector by remember { mutableStateOf(false) }
    val quarantinedCount = sources.count { it.firewallFlag?.severity == InjectionSeverity.QUARANTINED }
    val suspectCount = sources.count { it.firewallFlag?.severity == InjectionSeverity.SUSPECT }
    val isGap = EmptyResultBuilder.isGapReport(message.content)

    Surface(
        color = palette.bgSurface,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, palette.borderSubtle),
        modifier = modifier.fillMaxWidth().testTag("assistant_message_${message.id}"),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Header pills (Model, Queries, Firewall, Grounding)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                message.model?.takeIf { it.isNotBlank() }?.let { mdl ->
                    Surface(
                        color = palette.bgElevated,
                        shape = MaterialTheme.shapes.extraSmall,
                        border = BorderStroke(1.dp, palette.borderSubtle),
                    ) {
                        Text(
                            text = mdl.substringAfterLast('/'),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.accentAmber,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
                if (sources.isNotEmpty()) {
                    Surface(
                        color = palette.bgElevated,
                        shape = MaterialTheme.shapes.extraSmall,
                        border = BorderStroke(1.dp, palette.borderSubtle),
                    ) {
                        Text(
                            text = "${sources.size} cited",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
                if (quarantinedCount > 0 || suspectCount > 0) {
                    val color = if (quarantinedCount > 0) palette.statusDanger else palette.statusSuspect
                    val bg = if (quarantinedCount > 0) palette.statusDangerSoft else palette.statusSuspectSoft
                    Surface(
                        color = bg,
                        shape = MaterialTheme.shapes.extraSmall,
                        border = BorderStroke(1.dp, color.copy(alpha = 0.5f)),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        ) {
                            Icon(Icons.Filled.Security, contentDescription = null, tint = color, modifier = Modifier.size(12.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Firewall: ${quarantinedCount}Q / ${suspectCount}S",
                                style = MaterialTheme.typography.labelSmall,
                                color = color,
                            )
                        }
                    }
                }
                if (grounding != null && grounding.checked > 0) {
                    val hasFlags = grounding.flagged.isNotEmpty() || grounding.unknownCitations.isNotEmpty()
                    val gColor = if (hasFlags) palette.statusSuspect else palette.statusVerified
                    Surface(
                        color = if (hasFlags) palette.statusSuspectSoft else palette.statusVerifiedSoft,
                        shape = MaterialTheme.shapes.extraSmall,
                        border = BorderStroke(1.dp, gColor.copy(alpha = 0.45f)),
                    ) {
                        Text(
                            text = grounding.summary,
                            style = MaterialTheme.typography.labelSmall,
                            color = gColor,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            if (message.queriesUsed.isNotEmpty()) {
                Text(
                    text = "Queries: ${message.queriesUsed.joinToString(" · ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textMuted,
                )
            }
            val yields = message.parsedToolSearchYields()
            if (yields.isNotEmpty()) {
                Text(
                    text = "Tool searches: ${yields.joinToString(" · ") { "${it.query} (+${it.fresh})" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.accentAmber,
                )
            }

            // Body with highlighted [n] citations
            val bodyText = ledgerSplit.body.ifBlank { message.content }
            val annotated = remember(bodyText, palette.accentAmber) {
                buildAnnotatedString {
                    append(bodyText)
                    Regex("\\[(\\d{1,3})]").findAll(bodyText).forEach { m ->
                        addStyle(
                            SpanStyle(color = palette.accentAmber, fontWeight = FontWeight.SemiBold),
                            m.range.first,
                            m.range.last + 1,
                        )
                    }
                }
            }
            Text(
                text = annotated,
                style = MaterialTheme.typography.bodyLarge,
                color = palette.textPrimary,
            )

            // Quick interactive citation chips mentioned in body or top sources
            if (sources.isNotEmpty() && !isStreaming) {
                val citedNums = remember(bodyText) {
                    Regex("\\[(\\d{1,3})]").findAll(bodyText).map { "[${it.groupValues[1]}]" }.distinct().toList()
                }
                val matchingSources = sources.filter { it.citationId in citedNums }.ifEmpty { sources.take(5) }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    matchingSources.take(8).forEach { src ->
                        Surface(
                            onClick = { onCitationClick(src) },
                            color = palette.bgElevated,
                            shape = MaterialTheme.shapes.extraSmall,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier.testTag("citation_chip_${src.citationId}"),
                        ) {
                            Text(
                                text = "${src.citationId.orEmpty()} ${src.sourceEngine}",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accentAmber,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }

            if (freshness != null && freshness.notable) {
                Text(
                    text = FreshnessAnalyzer.describe(freshness),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (freshness.stale) palette.statusSuspect else palette.textMuted,
                )
            }

            if (ledgerSplit.claims.isNotEmpty()) {
                ClaimLedgerCard(
                    claims = ledgerSplit.claims,
                    sources = sources,
                    userPrompt = userPromptForTurn,
                    onCitationTap = { citId ->
                        sources.firstOrNull { it.citationId == citId }?.let(onCitationClick)
                    },
                )
            }

            // Follow-ups + BLUF
            val combinedFollowUps = (followUpSplit.followUps + bluf?.followUps.orEmpty()).distinct().take(4)
            if (combinedFollowUps.isNotEmpty() && !isStreaming) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("FOLLOW-UPS", style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
                    combinedFollowUps.forEachIndexed { idx, fq ->
                        Surface(
                            onClick = { onFollowUpClick(fq) },
                            color = palette.bgElevated,
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier.fillMaxWidth().testTag("followup_chip_$idx"),
                        ) {
                            Text(
                                text = fq,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }

            // Dork offers
            if (dorkOffers.isNotEmpty() && !isStreaming) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    dorkOffers.forEach { offer ->
                        Surface(
                            onClick = { onFollowUpClick(offer.query) },
                            color = palette.accentAmberSoft,
                            shape = MaterialTheme.shapes.extraSmall,
                            border = BorderStroke(1.dp, palette.accentAmber.copy(alpha = 0.45f)),
                        ) {
                            Text(
                                text = "Dork: ${offer.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accentAmber,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            // Prompt inspector
            if (showPromptInspector && !message.systemPrompt.isNullOrBlank()) {
                Surface(
                    color = palette.bgBase,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                ) {
                    Text(
                        text = message.systemPrompt,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            // Footer controls
            if (!isStreaming && message.id.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isGap && userPromptForTurn.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                onRetry(message, false, EmptyResultBuilder.broadenQuery(userPromptForTurn))
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(48.dp),
                        ) {
                            Text("Broaden query", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    OutlinedButton(
                        onClick = { onRetry(message, sources.isNotEmpty(), null) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(48.dp).testTag("retry_button_${message.id}"),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (sources.isNotEmpty()) "Re-synthesize" else "Retry", style = MaterialTheme.typography.labelSmall)
                    }
                    if (!message.systemPrompt.isNullOrBlank()) {
                        IconButton(onClick = { showPromptInspector = !showPromptInspector }) {
                            Icon(Icons.Filled.Code, contentDescription = "Toggle prompt inspector", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        onClick = { onRate(message, true) },
                        modifier = Modifier.testTag("rate_up_${message.id}"),
                    ) {
                        Icon(
                            Icons.Filled.ThumbUp,
                            contentDescription = stringResource(R.string.cd_useful_yes),
                            tint = if (message.useful == true) palette.statusVerified else palette.textMuted,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    IconButton(
                        onClick = { onRate(message, false) },
                        modifier = Modifier.testTag("rate_down_${message.id}"),
                    ) {
                        Icon(
                            Icons.Filled.ThumbDown,
                            contentDescription = stringResource(R.string.cd_useful_no),
                            tint = if (message.useful == false) palette.statusDanger else palette.textMuted,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }
        }
    }
}
