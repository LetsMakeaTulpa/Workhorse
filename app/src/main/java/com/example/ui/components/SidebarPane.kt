package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.ResearchPresets
import com.example.model.Conversation
import com.example.ui.theme.LocalFieldworkPalette

@Composable
fun SidebarPane(
    conversations: List<Conversation>,
    activeConversationId: String?,
    activePresetId: String,
    userEmail: String?,
    onNewInvestigation: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onDeleteConversation: (String) -> Unit,
    onSelectPreset: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFieldworkPalette.current
    val activePreset = ResearchPresets.find(activePresetId)

    Surface(
        color = palette.bgSurface,
        modifier = modifier.fillMaxHeight(),
    ) {
        Column(modifier = Modifier.fillMaxHeight().padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
            ) {
                Icon(Icons.Filled.Explore, contentDescription = null, tint = palette.accentAmber, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                    Text("Workstation", style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("sidebar_settings_button"),
                ) {
                    Icon(
                        Icons.Filled.Settings,
                        contentDescription = stringResource(R.string.cd_settings),
                        tint = palette.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onNewInvestigation,
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accentAmber,
                    contentColor = palette.bgBase,
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("new_investigation_button"),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.new_investigation), style = MaterialTheme.typography.titleSmall)
            }

            Spacer(Modifier.height(12.dp))
            Text("PRESET PROFILE", style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
            Spacer(Modifier.height(4.dp))
            Surface(
                color = palette.bgElevated,
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, palette.borderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Tune, contentDescription = null, tint = palette.accentAmber, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(activePreset.label, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = activePreset.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("general", "deep", "fact-check", "osint-recon").forEach { pid ->
                            val selected = pid == activePresetId
                            Surface(
                                onClick = { onSelectPreset(pid) },
                                color = if (selected) palette.accentAmberSoft else palette.bgSurface,
                                shape = MaterialTheme.shapes.extraSmall,
                                border = BorderStroke(1.dp, if (selected) palette.accentAmber else palette.borderSubtle),
                                modifier = Modifier.testTag("sidebar_preset_$pid"),
                            ) {
                                Text(
                                    text = ResearchPresets.find(pid).label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) palette.accentAmber else palette.textSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "INVESTIGATIONS (${conversations.size})",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textMuted,
            )
            Spacer(Modifier.height(6.dp))

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (conversations.isEmpty()) {
                    item {
                        Text(
                            text = "No threads yet. Start an investigation from the composer.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textMuted,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                } else {
                    items(conversations, key = { it.id }) { conv ->
                        val isActive = conv.id == activeConversationId
                        Surface(
                            onClick = { onSelectConversation(conv.id) },
                            color = if (isActive) palette.bgHighlight else palette.bgSurface,
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, if (isActive) palette.borderStrong else palette.borderSubtle.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth().testTag("thread_item_${conv.id}"),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = conv.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (isActive) palette.textPrimary else palette.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${conv.preset} · ${conv.model.substringAfterLast('/')}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteConversation(conv.id) },
                                    modifier = Modifier.testTag("delete_thread_${conv.id}"),
                                ) {
                                    Icon(
                                        Icons.Filled.DeleteOutline,
                                        contentDescription = stringResource(R.string.cd_delete_thread),
                                        tint = palette.textMuted,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = palette.borderSubtle, modifier = Modifier.padding(vertical = 8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = userEmail ?: "Signed in",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = onSignOut,
                    border = BorderStroke(1.dp, palette.borderStrong),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.height(48.dp).testTag("sign_out_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.sign_out), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
