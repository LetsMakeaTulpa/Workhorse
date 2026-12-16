package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.EngineCatalog
import com.example.domain.ProviderKeyParser
import com.example.ui.theme.LocalFieldworkPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EnginePickerSheet(
    selectedEngines: List<String>,
    configuredKeyNames: Set<String>,
    onToggleEngine: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalFieldworkPalette.current
    val grouped = EngineCatalog.ALL.groupBy { it.group.title }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.bgSurface,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Search & OSINT Engines", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
                    Text(
                        text = "${selectedEngines.size} active · 24 keyless + 8 keyed engines",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textMuted,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(440.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                grouped.forEach { (groupName, engines) ->
                    item {
                        Text(
                            text = groupName.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.accentAmber,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                        )
                    }
                    items(engines, key = { it.id }) { engine ->
                        val isSelected = engine.id in selectedEngines
                        val keyReady = ProviderKeyParser.engineReady(engine.id, configuredKeyNames)
                        Surface(
                            onClick = { onToggleEngine(engine.id) },
                            color = if (isSelected) palette.bgElevated else palette.bgBase,
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, if (isSelected) palette.accentAmber.copy(alpha = 0.55f) else palette.borderSubtle),
                            modifier = Modifier.fillMaxWidth().testTag("engine_row_${engine.id}"),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { onToggleEngine(engine.id) },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = palette.accentAmber,
                                        checkmarkColor = palette.bgBase,
                                    ),
                                )
                                Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(engine.label, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                                        if (engine.needsSetup) {
                                            val badgeColor = if (keyReady) palette.statusVerified else palette.statusSuspect
                                            Surface(
                                                color = if (keyReady) palette.statusVerifiedSoft else palette.statusSuspectSoft,
                                                shape = MaterialTheme.shapes.extraSmall,
                                            ) {
                                                Text(
                                                    text = if (keyReady) "KEY READY" else "NEEDS KEY",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = badgeColor,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                                )
                                            }
                                        } else {
                                            Surface(color = palette.bgHighlight, shape = MaterialTheme.shapes.extraSmall) {
                                                Text("KEYLESS", style = MaterialTheme.typography.labelSmall, color = palette.textMuted, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                                            }
                                        }
                                    }
                                    Text(engine.note, style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
