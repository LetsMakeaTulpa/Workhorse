package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ManageSearch
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.EngineCatalog
import com.example.model.ModelInfo
import com.example.ui.theme.LocalFieldworkPalette

@Composable
fun SearchBar(
    query: String,
    isRunning: Boolean,
    searchEnabled: Boolean,
    deepResearch: Boolean,
    dorkMode: Boolean,
    sourcesOnlyMode: Boolean,
    selectedScope: String,
    selectedModelId: String,
    availableModels: List<ModelInfo>,
    selectedEnginesCount: Int,
    attachmentName: String?,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onStop: () -> Unit,
    onToggleSearch: () -> Unit,
    onToggleDeepResearch: () -> Unit,
    onToggleDorkMode: () -> Unit,
    onToggleSourcesOnly: () -> Unit,
    onSelectScope: (String) -> Unit,
    onSelectModel: (String) -> Unit,
    onOpenEnginePicker: () -> Unit,
    onOpenDorkPlaybooks: () -> Unit,
    onPickAttachment: () -> Unit,
    onClearAttachment: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFieldworkPalette.current
    var modelMenuOpen by remember { mutableStateOf(false) }
    val activeModel = availableModels.firstOrNull { it.id == selectedModelId }
        ?: availableModels.firstOrNull()

    Surface(
        color = palette.bgSurface,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, palette.borderStrong),
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Top controls strip: Model selector, Scope chips, Mode toggles
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    onClick = { modelMenuOpen = true },
                    color = palette.bgElevated,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, palette.borderStrong),
                    modifier = Modifier.testTag("model_selector_chip"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    ) {
                        Icon(Icons.Filled.Psychology, contentDescription = null, tint = palette.accentAmber, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = activeModel?.name ?: selectedModelId,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    DropdownMenu(
                        expanded = modelMenuOpen,
                        onDismissRequest = { modelMenuOpen = false },
                    ) {
                        availableModels.forEach { mdl ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text("${mdl.name} (${mdl.provider})", style = MaterialTheme.typography.bodySmall)
                                        if (mdl.note.isNotBlank()) {
                                            Text(mdl.note, style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
                                        }
                                    }
                                },
                                onClick = {
                                    modelMenuOpen = false
                                    onSelectModel(mdl.id)
                                },
                            )
                        }
                    }
                }

                TogglePill("Search", searchEnabled, onToggleSearch, "toggle_search")
                TogglePill("Deep 3-Pass", deepResearch, onToggleDeepResearch, "toggle_deep_research")
                TogglePill("Dorks", dorkMode, onToggleDorkMode, "toggle_dorks")
                TogglePill("Sources Only", sourcesOnlyMode, onToggleSourcesOnly, "toggle_sources_only")

                EngineCatalog.SEARCH_SCOPES.forEach { scope ->
                    val active = scope.id == selectedScope
                    Surface(
                        onClick = { onSelectScope(scope.id) },
                        color = if (active) palette.accentAmberSoft else palette.bgBase,
                        shape = MaterialTheme.shapes.extraSmall,
                        border = BorderStroke(1.dp, if (active) palette.accentAmber else palette.borderSubtle),
                        modifier = Modifier.testTag("scope_${scope.id}"),
                    ) {
                        Text(
                            text = scope.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) palette.accentAmber else palette.textMuted,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            if (!attachmentName.isNullOrBlank()) {
                Surface(
                    color = palette.accentAmberSoft,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, palette.accentAmber.copy(alpha = 0.45f)),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 10.dp, end = 2.dp),
                    ) {
                        Icon(Icons.Filled.AttachFile, contentDescription = null, tint = palette.accentAmber, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(attachmentName, style = MaterialTheme.typography.labelSmall, color = palette.textPrimary)
                        IconButton(onClick = onClearAttachment) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_close), tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = onPickAttachment,
                    modifier = Modifier.testTag("attach_file_button"),
                ) {
                    Icon(Icons.Filled.AttachFile, contentDescription = stringResource(R.string.cd_attach_file), tint = palette.textSecondary)
                }

                IconButton(
                    onClick = onOpenDorkPlaybooks,
                    modifier = Modifier.testTag("dork_playbooks_button"),
                ) {
                    Icon(Icons.Filled.Terminal, contentDescription = stringResource(R.string.cd_dork_playbooks), tint = if (dorkMode) palette.accentAmber else palette.textSecondary)
                }

                IconButton(
                    onClick = onOpenEnginePicker,
                    modifier = Modifier.testTag("engine_picker_button"),
                ) {
                    Icon(Icons.Filled.ManageSearch, contentDescription = stringResource(R.string.cd_engine_picker), tint = palette.textSecondary)
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = {
                        Text(
                            text = "${stringResource(R.string.composer_placeholder)} ($selectedEnginesCount engines)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.accentAmber,
                        unfocusedBorderColor = palette.borderSubtle,
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary,
                    ),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("composer_input"),
                )

                if (isRunning) {
                    IconButton(
                        onClick = onStop,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = palette.statusDangerSoft,
                            contentColor = palette.statusDanger,
                        ),
                        modifier = Modifier.testTag("stop_run_button"),
                    ) {
                        Icon(Icons.Filled.Stop, contentDescription = stringResource(R.string.search_stop))
                    }
                } else {
                    IconButton(
                        onClick = onSubmit,
                        enabled = query.isNotBlank() || !attachmentName.isNullOrBlank(),
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = palette.accentAmber,
                            contentColor = palette.bgBase,
                            disabledContainerColor = palette.bgElevated,
                            disabledContentColor = palette.textMuted,
                        ),
                        modifier = Modifier.testTag("send_query_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.search_send))
                    }
                }
            }
        }
    }
}

@Composable
private fun TogglePill(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    val palette = LocalFieldworkPalette.current
    Surface(
        onClick = onClick,
        color = if (active) palette.accentAmberSoft else palette.bgElevated,
        shape = MaterialTheme.shapes.extraSmall,
        border = BorderStroke(1.dp, if (active) palette.accentAmber else palette.borderSubtle),
        modifier = Modifier.testTag(tag),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) palette.accentAmber else palette.textSecondary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}
