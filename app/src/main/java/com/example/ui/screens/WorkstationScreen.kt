package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.Conversation
import com.example.model.Message
import com.example.model.UiState
import com.example.ui.components.DorkPlaybookSheet
import com.example.ui.components.EnginePickerSheet
import com.example.ui.components.InvestigationPanel
import com.example.ui.components.MessageBubble
import com.example.ui.components.SearchBar
import com.example.ui.components.SettingsDialog
import com.example.ui.components.SidebarPane
import com.example.ui.theme.LocalFieldworkPalette
import com.example.viewmodel.MainViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkstationScreen(
    viewModel: MainViewModel,
    userEmail: String?,
    onSignOut: () -> Unit,
) {
    val palette = LocalFieldworkPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val conversationsState by viewModel.conversationsState.collectAsStateWithLifecycle()
    val activeConversationId by viewModel.activeConversationId.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val activityLogs by viewModel.activityLogs.collectAsStateWithLifecycle()
    val findings by viewModel.findings.collectAsStateWithLifecycle()
    val engineKeyDocs by viewModel.engineKeyDocs.collectAsStateWithLifecycle()
    val availableModels by viewModel.availableModels.collectAsStateWithLifecycle()

    val conversations = (conversationsState as? UiState.Success<List<Conversation>>)?.data.orEmpty()
    val activeSources = remember(ui.liveSources, messages) {
        if (ui.liveSources.isNotEmpty()) ui.liveSources
        else messages.lastOrNull { it.role == "assistant" && it.searchResults.isNotEmpty() }?.parsedSources().orEmpty()
    }

    var showEnginePicker by remember { mutableStateOf(false) }
    var showDorkPlaybooks by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showMobilePanel by remember { mutableStateOf(false) }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }

    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.attachDocument(context.contentResolver, uri)
    }

    LaunchedEffect(ui.errorMessage) {
        val msg = ui.errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearFeedback()
    }

    BackHandler(enabled = showMobilePanel || drawerState.isOpen) {
        when {
            showMobilePanel -> showMobilePanel = false
            drawerState.isOpen -> scope.launch { drawerState.close() }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpandedTablet = maxWidth >= 960.dp
        val isMediumTablet = maxWidth >= 640.dp && maxWidth < 960.dp

        val sidebarContent: @Composable () -> Unit = {
            SidebarPane(
                conversations = conversations,
                activeConversationId = activeConversationId,
                activePresetId = prefs.selectedPreset,
                userEmail = userEmail,
                onNewInvestigation = {
                    viewModel.newInvestigation()
                    scope.launch { drawerState.close() }
                },
                onSelectConversation = { id ->
                    viewModel.selectConversation(id)
                    scope.launch { drawerState.close() }
                },
                onDeleteConversation = viewModel::deleteConversation,
                onSelectPreset = viewModel::selectPreset,
                onOpenSettings = {
                    showSettings = true
                    scope.launch { drawerState.close() }
                },
                onSignOut = onSignOut,
            )
        }

        val workspaceBody: @Composable (Boolean) -> Unit = { showNavMenuIcon ->
            Scaffold(
                containerColor = palette.bgBase,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = palette.bgSurface,
                            titleContentColor = palette.textPrimary,
                        ),
                        navigationIcon = {
                            if (showNavMenuIcon) {
                                IconButton(
                                    onClick = { scope.launch { drawerState.open() } },
                                    modifier = Modifier.testTag("open_drawer_button"),
                                ) {
                                    Icon(Icons.Filled.Menu, contentDescription = stringResource(R.string.cd_open_menu))
                                }
                            }
                        },
                        title = {
                            val activeTitle = conversations.firstOrNull { it.id == activeConversationId }?.title
                                ?: stringResource(R.string.app_name)
                            Column {
                                Text(activeTitle, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                ui.liveStage?.let { stg ->
                                    Text(stg, style = MaterialTheme.typography.labelSmall, color = palette.accentAmber, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { showSettings = true },
                                modifier = Modifier.testTag("topbar_settings_button"),
                            ) {
                                Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.cd_settings), tint = palette.textSecondary)
                            }
                            if (isExpandedTablet || isMediumTablet) {
                                IconButton(
                                    onClick = viewModel::togglePanelCollapsed,
                                    modifier = Modifier.testTag("toggle_panel_button"),
                                ) {
                                    Icon(
                                        Icons.Filled.Analytics,
                                        contentDescription = stringResource(R.string.cd_open_panel),
                                        tint = if (!prefs.panelCollapsed) palette.accentAmber else palette.textSecondary,
                                    )
                                }
                            } else {
                                IconButton(
                                    onClick = { showMobilePanel = true },
                                    modifier = Modifier.testTag("open_mobile_panel_button"),
                                ) {
                                    Icon(
                                        Icons.Filled.Analytics,
                                        contentDescription = stringResource(R.string.cd_open_panel),
                                        tint = if (activeSources.isNotEmpty()) palette.accentAmber else palette.textSecondary,
                                    )
                                }
                            }
                        },
                    )
                },
            ) { innerPadding ->
                Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    if (isExpandedTablet) {
                        Box(modifier = Modifier.width(260.dp).fillMaxHeight()) {
                            sidebarContent()
                        }
                        VerticalDivider(color = palette.borderSubtle)
                    }

                    // Center Transcript & Composer
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .imePadding(),
                    ) {
                        if (ui.isRunning) {
                            LinearProgressIndicator(
                                color = palette.accentAmber,
                                trackColor = palette.bgElevated,
                                modifier = Modifier.fillMaxWidth().height(2.dp),
                            )
                        }

                        ui.modelNotice?.let { notice ->
                            Surface(
                                color = palette.accentAmberSoft,
                                border = BorderStroke(1.dp, palette.accentAmber.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = "Served by ${notice.to} (fallback from ${notice.from}: ${notice.reason})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.accentAmber,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }

                        val listState = rememberLazyListState()
                        LaunchedEffect(messages.size, ui.streamingContent.length) {
                            val target = messages.size + (if (ui.streamingContent.isNotEmpty()) 1 else 0)
                            if (target > 0) {
                                runCatching { listState.animateScrollToItem(target - 1) }
                            }
                        }

                        if (messages.isEmpty() && !ui.isRunning) {
                            WelcomeScreen(
                                onRunPrompt = { prompt -> viewModel.submitQuery(rawQuery = prompt) },
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            ) {
                                itemsIndexed(messages, key = { _, m -> m.id }) { idx, msg ->
                                    val userPrompt = messages.take(idx).lastOrNull { it.role == "user" }?.content.orEmpty()
                                    MessageBubble(
                                        message = msg,
                                        userPromptForTurn = userPrompt,
                                        onCitationClick = { src ->
                                            viewModel.focusCitation(msg.id, src.citationId, src.url)
                                            if (!isExpandedTablet && !isMediumTablet) showMobilePanel = true
                                        },
                                        onFollowUpClick = { fq -> viewModel.submitQuery(rawQuery = fq) },
                                        onRetry = { targetMsg, reuse, overrideQ ->
                                            viewModel.retryMessage(targetMsg, reuse, overrideQ)
                                        },
                                        onRate = viewModel::rateMessage,
                                    )
                                }

                                if (ui.isRunning && ui.streamingContent.isNotEmpty()) {
                                    item(key = "streaming_bubble") {
                                        MessageBubble(
                                            message = Message(
                                                id = "streaming",
                                                role = "assistant",
                                                content = ui.streamingContent,
                                                model = prefs.selectedModel,
                                            ),
                                            userPromptForTurn = "",
                                            isStreaming = true,
                                            onCitationClick = {},
                                            onFollowUpClick = {},
                                            onRetry = { _, _, _ -> },
                                            onRate = { _, _ -> },
                                        )
                                    }
                                }
                            }
                        }

                        SearchBar(
                            query = ui.composerText,
                            isRunning = ui.isRunning,
                            searchEnabled = ui.searchEnabled,
                            deepResearch = prefs.deepResearchEnabled,
                            dorkMode = ui.dorkMode,
                            sourcesOnlyMode = ui.sourcesOnlyMode,
                            selectedScope = ui.selectedScope,
                            selectedModelId = prefs.selectedModel,
                            availableModels = availableModels,
                            selectedEnginesCount = prefs.selectedEngines.size,
                            attachmentName = ui.attachmentName,
                            onQueryChange = viewModel::updateComposerText,
                            onSubmit = { viewModel.submitQuery() },
                            onStop = viewModel::stopActiveRun,
                            onToggleSearch = viewModel::toggleSearchEnabled,
                            onToggleDeepResearch = viewModel::toggleDeepResearch,
                            onToggleDorkMode = viewModel::toggleDorkMode,
                            onToggleSourcesOnly = viewModel::toggleSourcesOnly,
                            onSelectScope = viewModel::setScope,
                            onSelectModel = viewModel::selectModel,
                            onOpenEnginePicker = { showEnginePicker = true },
                            onOpenDorkPlaybooks = { showDorkPlaybooks = true },
                            onPickAttachment = {
                                docPicker.launch(arrayOf("text/*", "application/json", "application/xml"))
                            },
                            onClearAttachment = viewModel::clearAttachment,
                            modifier = Modifier.navigationBarsPadding(),
                        )
                    }

                    if ((isExpandedTablet || isMediumTablet) && !prefs.panelCollapsed) {
                        VerticalDivider(color = palette.borderSubtle)
                        Box(modifier = Modifier.width(if (isExpandedTablet) 340.dp else 290.dp).fillMaxHeight()) {
                            InvestigationPanel(
                                sources = activeSources,
                                highlightedUrl = ui.highlightedUrl,
                                isSearching = ui.isRunning,
                                passes = ui.livePasses,
                                laneYield = ui.liveLaneYield,
                                engineIssues = ui.liveEngineIssues,
                                activityLogs = activityLogs,
                                findings = findings,
                                onSelectSource = { viewModel.highlightSource(it.url) },
                                onPinFinding = { viewModel.saveFinding(it, messages.lastOrNull()?.id) },
                                onDiscardFinding = viewModel::discardFinding,
                            )
                        }
                    }
                }
            }
        }

        if (isExpandedTablet) {
            workspaceBody(false)
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = palette.bgSurface,
                        modifier = Modifier.width(290.dp),
                    ) {
                        sidebarContent()
                    }
                },
            ) {
                workspaceBody(true)
            }
        }
    }

    if (showMobilePanel) {
        ModalBottomSheet(
            onDismissRequest = { showMobilePanel = false },
            containerColor = palette.bgSurface,
        ) {
            Box(modifier = Modifier.fillMaxWidth().height(540.dp)) {
                InvestigationPanel(
                    sources = activeSources,
                    highlightedUrl = ui.highlightedUrl,
                    isSearching = ui.isRunning,
                    passes = ui.livePasses,
                    laneYield = ui.liveLaneYield,
                    engineIssues = ui.liveEngineIssues,
                    activityLogs = activityLogs,
                    findings = findings,
                    onSelectSource = { viewModel.highlightSource(it.url) },
                    onPinFinding = { viewModel.saveFinding(it, messages.lastOrNull()?.id) },
                    onDiscardFinding = viewModel::discardFinding,
                )
            }
        }
    }

    if (showEnginePicker) {
        EnginePickerSheet(
            selectedEngines = prefs.selectedEngines,
            configuredKeyNames = engineKeyDocs.map { it.name }.toSet(),
            onToggleEngine = viewModel::toggleEngine,
            onDismiss = { showEnginePicker = false },
        )
    }

    if (showDorkPlaybooks) {
        DorkPlaybookSheet(
            customDorks = prefs.customDorks,
            onInsertQuery = { q ->
                if (!ui.dorkMode) viewModel.toggleDorkMode()
                viewModel.updateComposerText(q)
            },
            onRunGroupLane = { grp, tgt -> viewModel.runDorkGroupLane(grp, tgt) },
            onSaveCustomDork = viewModel::saveCustomDork,
            onDeleteCustomDork = viewModel::deleteCustomDork,
            onDismiss = { showDorkPlaybooks = false },
        )
    }

    if (showSettings) {
        SettingsDialog(
            configuredKeys = engineKeyDocs,
            compileQueriesEnabled = prefs.compileQueriesEnabled,
            showEmptyResultSources = prefs.showEmptyResultSources,
            promptVariant = prefs.promptVariant,
            feedback = ui.keySaveFeedback,
            onSaveKeys = viewModel::saveProviderKeys,
            onDeleteKey = viewModel::deleteProviderKey,
            onToggleCompileQueries = viewModel::toggleCompileQueries,
            onToggleEmptyResultSources = viewModel::toggleShowEmptyResultSources,
            onSavePromptVariant = viewModel::setPromptVariant,
            onDismiss = {
                viewModel.clearFeedback()
                showSettings = false
            },
        )
    }
}
