package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.RankExplainer
import com.example.model.ActivityLog
import com.example.model.EngineIssue
import com.example.model.Finding
import com.example.model.InjectionSeverity
import com.example.model.LaneYield
import com.example.model.ResearchPassSummary
import com.example.model.Source
import com.example.ui.theme.LocalFieldworkPalette

@Composable
fun InvestigationPanel(
    sources: List<Source>,
    highlightedUrl: String?,
    isSearching: Boolean,
    passes: List<ResearchPassSummary>,
    laneYield: List<LaneYield>,
    engineIssues: List<EngineIssue>,
    activityLogs: List<ActivityLog>,
    findings: List<Finding>,
    onSelectSource: (Source) -> Unit,
    onPinFinding: (Source) -> Unit,
    onDiscardFinding: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFieldworkPalette.current
    var selectedTab by remember { mutableIntStateOf(0) }

    Surface(
        color = palette.bgSurface,
        modifier = modifier.fillMaxHeight(),
    ) {
        Column(modifier = Modifier.fillMaxHeight().padding(12.dp)) {
            SearchMapCanvas(
                results = sources,
                highlightedUrl = highlightedUrl,
                isSearching = isSearching,
                onSelectSource = { src ->
                    selectedTab = 1
                    onSelectSource(src)
                },
            )

            Spacer(Modifier.height(10.dp))
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = palette.bgElevated,
                contentColor = palette.accentAmber,
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Activity", style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("panel_tab_activity"),
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Sources (${sources.size})", style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("panel_tab_sources"),
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Findings (${findings.count { it.status != "discarded" }})", style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("panel_tab_findings"),
                )
            }

            Spacer(Modifier.height(8.dp))
            when (selectedTab) {
                0 -> ActivityTab(
                    passes = passes,
                    laneYield = laneYield,
                    engineIssues = engineIssues,
                    activityLogs = activityLogs,
                    modifier = Modifier.weight(1f),
                )
                1 -> SourcesTab(
                    sources = sources,
                    highlightedUrl = highlightedUrl,
                    onSelectSource = onSelectSource,
                    onPinFinding = onPinFinding,
                    modifier = Modifier.weight(1f),
                )
                else -> FindingsTab(
                    findings = findings.filter { it.status != "discarded" },
                    onDiscardFinding = onDiscardFinding,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ActivityTab(
    passes: List<ResearchPassSummary>,
    laneYield: List<LaneYield>,
    engineIssues: List<EngineIssue>,
    activityLogs: List<ActivityLog>,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFieldworkPalette.current
    LazyColumn(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (passes.isNotEmpty()) {
            item { Text("RESEARCH PASSES", style = MaterialTheme.typography.labelSmall, color = palette.accentAmber) }
            items(passes) { pass ->
                Surface(
                    color = palette.bgElevated,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Pass ${pass.passNumber} · +${pass.newUnique} unique (${pass.totalFound} raw)", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                        Text(pass.rationale, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                        Text(pass.queries.joinToString(" | "), style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
                    }
                }
            }
        }

        if (engineIssues.isNotEmpty()) {
            item { Text("ENGINE TELEMETRY", style = MaterialTheme.typography.labelSmall, color = palette.accentAmber) }
            items(engineIssues) { issue ->
                val color = if (issue.warning) palette.statusSuspect else palette.textMuted
                Surface(
                    color = palette.bgElevated,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(issue.name, style = MaterialTheme.typography.bodySmall, color = palette.textPrimary)
                        Text("${issue.label} ${issue.detail}".trim(), style = MaterialTheme.typography.labelSmall, color = color)
                    }
                }
            }
        }

        if (laneYield.isNotEmpty()) {
            item { Text("LANE YIELD", style = MaterialTheme.typography.labelSmall, color = palette.accentAmber) }
            items(laneYield) { row ->
                Surface(
                    color = palette.bgBase,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(row.lane, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                        Text("${row.kept}/${row.returned} kept", style = MaterialTheme.typography.labelSmall, color = palette.accentAmber)
                    }
                }
            }
        }

        if (activityLogs.isNotEmpty()) {
            item { Text("LOG TIMELINE", style = MaterialTheme.typography.labelSmall, color = palette.accentAmber) }
            items(activityLogs, key = { it.id }) { log ->
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text("${log.activityType.uppercase()} · ${log.status}", style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
                    Text(log.description, style = MaterialTheme.typography.bodySmall, color = palette.textPrimary)
                }
            }
        }

        if (passes.isEmpty() && laneYield.isEmpty() && activityLogs.isEmpty()) {
            item {
                Text(
                    text = "Run a query to inspect multi-pass search lanes, coverage yields, and firewall telemetry.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourcesTab(
    sources: List<Source>,
    highlightedUrl: String?,
    onSelectSource: (Source) -> Unit,
    onPinFinding: (Source) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFieldworkPalette.current
    val context = LocalContext.current

    LazyColumn(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (sources.isEmpty()) {
            item {
                Text(
                    text = "No fused sources for the active turn yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        } else {
            items(sources, key = { it.url }) { src ->
                val isSelected = src.url == highlightedUrl
                var expandedWhy by remember { mutableStateOf(false) }

                Surface(
                    onClick = { onSelectSource(src) },
                    color = if (isSelected) palette.bgHighlight else palette.bgElevated,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, if (isSelected) palette.accentAmber else palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth().testTag("source_card_${src.citationId ?: src.url.hashCode()}"),
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = src.citationId ?: "•",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.accentAmber,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = src.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Surface(color = palette.bgSurface, shape = MaterialTheme.shapes.extraSmall) {
                                Text(src.sourceEngine, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                            }
                            src.published?.takeIf { it.isNotBlank() }?.let { pub ->
                                Surface(color = palette.bgSurface, shape = MaterialTheme.shapes.extraSmall) {
                                    Text(pub.take(10), style = MaterialTheme.typography.labelSmall, color = palette.textMuted, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                                }
                            }
                            if (src.passIndex > 1) {
                                Surface(color = palette.accentAmberSoft, shape = MaterialTheme.shapes.extraSmall) {
                                    Text("Pass ${src.passIndex}", style = MaterialTheme.typography.labelSmall, color = palette.accentAmber, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                                }
                            }
                            src.firewallFlag?.takeIf { it.severity != InjectionSeverity.CLEAN }?.let { flag ->
                                val fColor = if (flag.severity == InjectionSeverity.QUARANTINED) palette.statusDanger else palette.statusSuspect
                                Surface(color = palette.statusDangerSoft, shape = MaterialTheme.shapes.extraSmall) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)) {
                                        Icon(Icons.Filled.Security, contentDescription = null, tint = fColor, modifier = Modifier.size(11.dp))
                                        Spacer(Modifier.width(3.dp))
                                        Text(flag.severity.name, style = MaterialTheme.typography.labelSmall, color = fColor)
                                    }
                                }
                            }
                        }

                        if (src.snippet.isNotBlank()) {
                            Text(
                                text = src.snippet,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (src.scoreTerms != null) {
                                Surface(
                                    onClick = { expandedWhy = !expandedWhy },
                                    color = palette.bgBase,
                                    shape = MaterialTheme.shapes.extraSmall,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)) {
                                        Text("Score ${(src.relevance * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
                                        Icon(if (expandedWhy) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = "Why this rank", tint = palette.textMuted, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { onPinFinding(src) }) {
                                Icon(Icons.Filled.BookmarkAdd, contentDescription = stringResource(R.string.cd_pin_finding), tint = palette.accentAmber, modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(src.url)))
                                    }
                                },
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = stringResource(R.string.cd_open_external), tint = palette.textSecondary, modifier = Modifier.size(18.dp))
                            }
                        }

                        if (expandedWhy && src.scoreTerms != null) {
                            HorizontalDivider(color = palette.borderSubtle)
                            RankExplainer.scoreRows(src.scoreTerms).forEach { (label, value) ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(label, style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
                                    Text(value, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                                }
                            }
                            src.firewallFlag?.takeIf { it.summary.isNotBlank() }?.let { flag ->
                                Text(flag.summary, style = MaterialTheme.typography.labelSmall, color = palette.statusSuspect)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FindingsTab(
    findings: List<Finding>,
    onDiscardFinding: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFieldworkPalette.current
    val context = LocalContext.current

    LazyColumn(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (findings.isEmpty()) {
            item {
                Text(
                    text = "Pin any source card to save verified findings across threads.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        } else {
            items(findings, key = { it.id }) { item ->
                Surface(
                    color = palette.bgElevated,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(item.title, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${item.sourceEngine} · ${item.query}", style = MaterialTheme.typography.labelSmall, color = palette.accentAmber, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (item.snippet.isNotBlank()) {
                            Text(item.snippet, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            IconButton(
                                onClick = {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url))) }
                                },
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = stringResource(R.string.cd_open_external), tint = palette.textSecondary, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onDiscardFinding(item.id) }) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove finding", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
