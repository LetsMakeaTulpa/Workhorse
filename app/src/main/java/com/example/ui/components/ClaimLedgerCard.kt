package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.ClaimAuditor
import com.example.model.ClaimCheckStatus
import com.example.model.LedgerClaim
import com.example.model.LedgerVerdict
import com.example.model.Source
import com.example.ui.theme.LocalFieldworkPalette

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClaimLedgerCard(
    claims: List<LedgerClaim>,
    sources: List<Source>,
    userPrompt: String = "",
    onCitationTap: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (claims.isEmpty()) return
    val palette = LocalFieldworkPalette.current
    val audits = androidx.compose.runtime.remember(claims, sources, userPrompt) {
        ClaimAuditor.audit(claims, sources, userPrompt)
    }

    Surface(
        color = palette.bgElevated,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, palette.borderSubtle),
        modifier = modifier.fillMaxWidth().testTag("claim_ledger_card"),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("CLAIM LEDGER & FALLACY AUDIT", style = MaterialTheme.typography.labelSmall, color = palette.accentAmber)
                Spacer(Modifier.weight(1f))
                Text("${claims.size} claims", style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
            }
            Spacer(Modifier.height(8.dp))

            claims.forEachIndexed { idx, claim ->
                val audit = audits.getOrElse(idx) {
                    com.example.model.ClaimAudit(ClaimCheckStatus.UNCHECKED, emptyList(), emptyList(), "")
                }
                if (idx > 0) {
                    HorizontalDivider(color = palette.borderSubtle.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 8.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val (verdictColor, verdictBg, verdictLabel) = when (claim.verdict) {
                            LedgerVerdict.ESTABLISHED -> Triple(palette.statusVerified, palette.statusVerifiedSoft, "ESTABLISHED")
                            LedgerVerdict.CLAIMED -> Triple(palette.statusSuspect, palette.statusSuspectSoft, "CLAIMED")
                            LedgerVerdict.CONTESTED -> Triple(palette.statusDanger, palette.statusDangerSoft, "CONTESTED")
                            null -> Triple(palette.textMuted, palette.bgSurface, "UNMARKED")
                        }
                        Surface(
                            color = verdictBg,
                            shape = MaterialTheme.shapes.extraSmall,
                            border = BorderStroke(1.dp, verdictColor.copy(alpha = 0.4f)),
                        ) {
                            Text(
                                text = verdictLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = verdictColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }

                        val (auditIcon, auditColor) = when (audit.status) {
                            ClaimCheckStatus.SUPPORTED -> Icons.Filled.CheckCircle to palette.statusVerified
                            ClaimCheckStatus.UNSUPPORTED, ClaimCheckStatus.UNKNOWN_CITATION -> Icons.Filled.ErrorOutline to palette.statusDanger
                            ClaimCheckStatus.NO_CITATION -> Icons.Filled.WarningAmber to palette.statusSuspect
                            else -> Icons.Filled.HelpOutline to palette.textMuted
                        }
                        Icon(auditIcon, contentDescription = audit.note, tint = auditColor, modifier = Modifier.size(15.dp))
                        Text(
                            text = audit.note,
                            style = MaterialTheme.typography.labelSmall,
                            color = auditColor,
                            modifier = Modifier.weight(1f),
                        )

                        claim.citation?.let { cit ->
                            Surface(
                                onClick = { onCitationTap(cit) },
                                color = palette.accentAmberSoft,
                                shape = MaterialTheme.shapes.extraSmall,
                                border = BorderStroke(1.dp, palette.accentAmber.copy(alpha = 0.5f)),
                                modifier = Modifier.testTag("ledger_citation_${idx}"),
                            ) {
                                Text(
                                    text = cit,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.accentAmber,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }

                    Text(
                        text = claim.claim,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textPrimary,
                    )

                    if (audit.fallacyFlags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            audit.fallacyFlags.forEach { flag ->
                                Surface(
                                    color = palette.statusDangerSoft,
                                    shape = MaterialTheme.shapes.extraSmall,
                                    border = BorderStroke(1.dp, palette.statusDanger.copy(alpha = 0.55f)),
                                ) {
                                    Text(
                                        text = "⚠ ${flag.label}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.statusDanger,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                        if (audit.fallacyNote.isNotBlank()) {
                            Text(
                                text = audit.fallacyNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textMuted,
                            )
                        }
                    }
                }
            }
        }
    }
}
