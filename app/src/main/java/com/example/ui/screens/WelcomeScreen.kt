package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalFieldworkPalette

private data class StarterPrompt(
    val icon: ImageVector,
    val tag: String,
    val prompt: String,
)

private val STARTER_PROMPTS = listOf(
    StarterPrompt(Icons.Filled.Schedule, "LIVE", "What changed in the EU AI Act enforcement this week?"),
    StarterPrompt(Icons.Filled.Archive, "ARCHIVED", "What vanished when GeoCities shut down, and what is still archived?"),
    StarterPrompt(Icons.Filled.Science, "LITERATURE", "Find retracted papers on CRISPR off-target effects and why they were pulled"),
    StarterPrompt(Icons.Filled.Psychology, "COMMUNITY", "Compare developer and sysadmin consensus on SQLite vs Postgres for edge workloads across HN, Lobsters, and Reddit"),
)

@Composable
fun WelcomeScreen(
    onRunPrompt: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFieldworkPalette.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            color = palette.accentAmberSoft,
            shape = MaterialTheme.shapes.large,
            border = BorderStroke(1.dp, palette.accentAmber.copy(alpha = 0.45f)),
            modifier = Modifier.size(52.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Explore, contentDescription = null, tint = palette.accentAmber, modifier = Modifier.size(26.dp))
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = "Ask. Verify. Follow up.",
            style = MaterialTheme.typography.displaySmall,
            color = palette.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Multi-engine evidence sweeps across 24 keyless sources, full-page extraction guarded by a prompt-injection firewall, and claim-audited briefings.",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 520.dp),
        )

        Spacer(Modifier.height(24.dp))
        Column(
            modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            STARTER_PROMPTS.forEachIndexed { idx, item ->
                Surface(
                    onClick = { onRunPrompt(item.prompt) },
                    color = palette.bgSurface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("starter_prompt_$idx"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            color = palette.bgElevated,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(item.icon, contentDescription = null, tint = palette.accentAmber, modifier = Modifier.size(16.dp))
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.tag,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accentAmber,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = item.prompt,
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
