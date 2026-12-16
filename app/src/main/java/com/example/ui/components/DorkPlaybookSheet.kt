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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.example.domain.DorkCatalog
import com.example.model.CustomDork
import com.example.ui.theme.LocalFieldworkPalette

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DorkPlaybookSheet(
    customDorks: List<CustomDork>,
    onInsertQuery: (String) -> Unit,
    onRunGroupLane: (group: String, target: String) -> Unit,
    onSaveCustomDork: (label: String, group: String, pattern: String, note: String) -> Unit,
    onDeleteCustomDork: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalFieldworkPalette.current
    var target by remember { mutableStateOf("example.com") }
    var newLabel by remember { mutableStateOf("") }
    var newPattern by remember { mutableStateOf("") }
    var showAddForm by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.bgSurface,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("OSINT Dork Playbooks", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
                    Text(DorkCatalog.ENGINE_NOTE, style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                }
                OutlinedButton(
                    onClick = { showAddForm = !showAddForm },
                    modifier = Modifier.height(48.dp).testTag("toggle_custom_dork_form"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Custom", style = MaterialTheme.typography.labelSmall)
                }
            }

            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = target,
                onValueChange = { target = it },
                label = { Text("Target domain, keyword, or entity ({target})") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("dork_target_input"),
            )

            if (showAddForm) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = palette.bgElevated,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, palette.borderStrong),
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = newLabel,
                            onValueChange = { newLabel = it },
                            label = { Text("Playbook label") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = newPattern,
                            onValueChange = { newPattern = it },
                            label = { Text("Pattern (use {target} placeholder)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = {
                                onSaveCustomDork(newLabel, "Custom", newPattern, "Saved operator")
                                newLabel = ""
                                newPattern = ""
                                showAddForm = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accentAmber, contentColor = palette.bgBase),
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            Text("Save Custom Dork")
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(400.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Text("OPERATORS", style = MaterialTheme.typography.labelSmall, color = palette.accentAmber)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        DorkCatalog.OPERATORS.forEach { op ->
                            Surface(
                                onClick = {
                                    onInsertQuery(op.example)
                                    onDismiss()
                                },
                                color = palette.bgElevated,
                                shape = MaterialTheme.shapes.extraSmall,
                                border = BorderStroke(1.dp, palette.borderSubtle),
                            ) {
                                Text(
                                    text = "${op.operator}  (${op.example})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }

                if (customDorks.isNotEmpty()) {
                    item {
                        Text("CUSTOM SAVED DORKS", style = MaterialTheme.typography.labelSmall, color = palette.accentAmber, modifier = Modifier.padding(top = 8.dp))
                    }
                    items(customDorks, key = { it.id }) { cd ->
                        val resolved = cd.pattern.replace("{target}", target.trim().ifEmpty { "example.com" })
                        Surface(
                            onClick = {
                                onInsertQuery(resolved)
                                onDismiss()
                            },
                            color = palette.bgElevated,
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(cd.label, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                                    Text(resolved, style = MaterialTheme.typography.labelSmall, color = palette.accentAmber)
                                }
                                IconButton(onClick = { onDeleteCustomDork(cd.id) }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete custom dork", tint = palette.textMuted)
                                }
                            }
                        }
                    }
                }

                DorkCatalog.LANES.forEach { groupName ->
                    val templates = DorkCatalog.TEMPLATES.filter { it.group == groupName }
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        ) {
                            Text(groupName.uppercase(), style = MaterialTheme.typography.labelSmall, color = palette.accentAmber, modifier = Modifier.weight(1f))
                            OutlinedButton(
                                onClick = {
                                    onRunGroupLane(groupName, target.trim().ifEmpty { "example.com" })
                                    onDismiss()
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(48.dp).testTag("run_lane_$groupName"),
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Run Lane", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    items(templates) { tpl ->
                        val resolved = tpl.pattern.replace("{target}", target.trim().ifEmpty { "example.com" })
                        Surface(
                            onClick = {
                                onInsertQuery(resolved)
                                onDismiss()
                            },
                            color = palette.bgBase,
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(tpl.label, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                                Spacer(Modifier.height(2.dp))
                                Text(resolved, style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
