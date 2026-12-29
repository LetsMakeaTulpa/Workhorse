package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.PromptVariant
import com.example.domain.ProviderKeyParser
import com.example.domain.SystemPrompt
import com.example.model.EngineKeyDoc
import com.example.ui.theme.LocalFieldworkPalette

@Composable
fun SettingsDialog(
    configuredKeys: List<EngineKeyDoc>,
    compileQueriesEnabled: Boolean,
    showEmptyResultSources: Boolean,
    promptVariant: PromptVariant,
    feedback: String?,
    onSaveKeys: (String) -> Unit,
    onDeleteKey: (String) -> Unit,
    onToggleCompileQueries: () -> Unit,
    onToggleEmptyResultSources: () -> Unit,
    onSavePromptVariant: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalFieldworkPalette.current
    var keyDraft by remember { mutableStateOf("") }
    var variantName by remember(promptVariant.name) { mutableStateOf(promptVariant.name) }
    var variantPrompt by remember(promptVariant.prompt) { mutableStateOf(promptVariant.prompt) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.bgSurface,
        title = {
            Text("Workstation Settings & BYOK", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Paste KEY=value secrets for keyed search engines (EXA_API_KEY, TAVILY_API_KEY, FIRECRAWL_API_KEY, SHODAN_API_KEY, GOOGLE_API_KEY, GOOGLE_CSE_ID, SEARXNG_URL) or BYOK OpenAI-compatible AI endpoints (FEATHERLESS_API_KEY, DEEPSEEK_API_KEY, MISTRAL_API_KEY, OPENROUTER_API_KEY, CUSTOM_LLM_URL, CUSTOM_LLM_API_KEY).",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                )

                OutlinedTextField(
                    value = keyDraft,
                    onValueChange = { keyDraft = it },
                    placeholder = { Text("FEATHERLESS_API_KEY=rc_...\nEXA_API_KEY=...") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth().testTag("settings_keys_input"),
                )

                if (!feedback.isNullOrBlank()) {
                    Text(feedback, style = MaterialTheme.typography.bodySmall, color = palette.accentAmber)
                }

                Button(
                    onClick = {
                        onSaveKeys(keyDraft)
                        keyDraft = ""
                    },
                    enabled = keyDraft.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accentAmber, contentColor = palette.bgBase),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_save_keys_button"),
                ) {
                    Text("Save Keys to User Vault")
                }

                if (configuredKeys.isNotEmpty()) {
                    Text("CONFIGURED KEYS (${configuredKeys.size})", style = MaterialTheme.typography.labelSmall, color = palette.accentAmber)
                    configuredKeys.forEach { doc ->
                        val def = ProviderKeyParser.DEFINITIONS.firstOrNull { doc.name.startsWith(it.name) }
                        Surface(
                            color = palette.bgElevated,
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(doc.name, style = MaterialTheme.typography.labelSmall, color = palette.textPrimary)
                                    Text(def?.label ?: "Configured", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                                }
                                IconButton(onClick = { onDeleteKey(doc.name) }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete ${doc.name}", tint = palette.statusDanger, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = palette.borderSubtle)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("AI Query Compilation", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                        Text("Decompose prompts into 2-3 focused search queries", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                    }
                    Switch(checked = compileQueriesEnabled, onCheckedChange = { onToggleCompileQueries() })
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Allow Unbacked Answers", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                        Text("Synthesize with model knowledge when zero sources return", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                    }
                    Switch(checked = showEmptyResultSources, onCheckedChange = { onToggleEmptyResultSources() })
                }

                HorizontalDivider(color = palette.borderSubtle)
                Text("SYSTEM PROMPT VARIANT", style = MaterialTheme.typography.labelSmall, color = palette.accentAmber)
                OutlinedTextField(
                    value = variantName,
                    onValueChange = { variantName = it },
                    label = { Text("Variant name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = variantPrompt,
                    onValueChange = { variantPrompt = it },
                    label = { Text("System instructions") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            variantName = "Default"
                            variantPrompt = SystemPrompt.DEFAULT
                            onSavePromptVariant("Default", SystemPrompt.DEFAULT)
                        },
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Text("Reset Default", style = MaterialTheme.typography.labelSmall)
                    }
                    Button(
                        onClick = { onSavePromptVariant(variantName, variantPrompt) },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.bgHighlight, contentColor = palette.textPrimary),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Text("Apply Prompt", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = palette.accentAmber)
            }
        },
    )
}
