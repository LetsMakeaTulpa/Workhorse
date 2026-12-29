package com.example.viewmodel

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FirestoreRepository
import com.example.data.PreferencesRepository
import com.example.data.WorkstationPreferences
import com.example.domain.DorkCatalog
import com.example.domain.DorkTemplate
import com.example.domain.EmptyResultBuilder
import com.example.domain.EngineCatalog
import com.example.domain.FusionEngine
import com.example.domain.FusionOptions
import com.example.domain.PromptVariant
import com.example.domain.ProviderKeyParser
import com.example.domain.ResearchPresets
import com.example.domain.RunGuard
import com.example.domain.SourceContextFormatter
import com.example.domain.SystemPrompt
import com.example.model.ActivityLog
import com.example.model.Conversation
import com.example.model.CustomDork
import com.example.model.EngineIssue
import com.example.model.EngineKeyDoc
import com.example.model.EngineStatus
import com.example.model.Finding
import com.example.model.LaneYield
import com.example.model.Message
import com.example.model.ModelInfo
import com.example.model.ModelNotice
import com.example.model.ResearchPassSummary
import com.example.model.Source
import com.example.model.SourceRecord
import com.example.model.ToolSearchYield
import com.example.model.UiState
import com.example.network.AiChatMessage
import com.example.network.HybridAiService
import com.example.network.PageExtractor
import com.example.network.SearchCoordinator
import com.example.network.SearchEngineClient
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CitationFocus(
    val messageId: String?,
    val citationId: String?,
    val url: String?,
)

data class WorkstationUiState(
    val composerText: String = "",
    val searchEnabled: Boolean = true,
    val dorkMode: Boolean = false,
    val sourcesOnlyMode: Boolean = false,
    val selectedScope: String = "all",
    val attachmentName: String? = null,
    val attachmentText: String? = null,
    val isRunning: Boolean = false,
    val liveStage: String? = null,
    val streamingContent: String = "",
    val liveEngineStatuses: List<EngineStatus> = emptyList(),
    val liveEngineIssues: List<EngineIssue> = emptyList(),
    val liveSources: List<Source> = emptyList(),
    val liveLaneYield: List<LaneYield> = emptyList(),
    val livePasses: List<ResearchPassSummary> = emptyList(),
    val liveQueriesUsed: List<String> = emptyList(),
    val liveToolSearches: List<String> = emptyList(),
    val modelNotice: ModelNotice? = null,
    val citationFocus: CitationFocus? = null,
    val highlightedUrl: String? = null,
    val errorMessage: String? = null,
    val keySaveFeedback: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val userId: String,
    private val firestoreRepo: FirestoreRepository,
    private val prefsRepo: PreferencesRepository,
    private val aiService: HybridAiService = HybridAiService(),
    private val engineClient: SearchEngineClient = SearchEngineClient(),
    private val pageExtractor: PageExtractor = PageExtractor(),
) : ViewModel() {

    private val searchCoordinator = SearchCoordinator(aiService, engineClient, pageExtractor)
    private val runGuard = RunGuard()
    private var activeRunJob: Job? = null

    val prefs: StateFlow<WorkstationPreferences> = prefsRepo.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, WorkstationPreferences())

    private fun unwrapFirestoreFailure(error: Throwable): Pair<Boolean, String> {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        val msg = fsError?.localizedMessage ?: error.localizedMessage ?: "Failed to load data"
        val permDenied = fsError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
        return permDenied to msg
    }

    val conversationsState: StateFlow<UiState<List<Conversation>>> = firestoreRepo.observeConversations()
        .map<List<Conversation>, UiState<List<Conversation>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            val (denied, msg) = unwrapFirestoreFailure(error)
            emit(UiState.Error(msg, permissionDenied = denied))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    val messages: StateFlow<List<Message>> = _activeConversationId
        .flatMapLatest { convId ->
            if (convId.isNullOrBlank()) flowOf(emptyList())
            else firestoreRepo.observeMessages(convId).catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val sourceRecords: StateFlow<List<SourceRecord>> = _activeConversationId
        .flatMapLatest { convId ->
            if (convId.isNullOrBlank()) flowOf(emptyList())
            else firestoreRepo.observeSources(convId).catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activityLogs: StateFlow<List<ActivityLog>> = _activeConversationId
        .flatMapLatest { convId ->
            if (convId.isNullOrBlank()) flowOf(emptyList())
            else firestoreRepo.observeActivityLogs(convId).catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val findings: StateFlow<List<Finding>> = firestoreRepo.observeFindings()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val engineKeyDocs: StateFlow<List<EngineKeyDoc>> = firestoreRepo.observeEngineKeys()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _availableModels = MutableStateFlow(HybridAiService.BUILTIN_MODELS)
    val availableModels: StateFlow<List<ModelInfo>> = _availableModels.asStateFlow()

    private val _ui = MutableStateFlow(WorkstationUiState())
    val ui: StateFlow<WorkstationUiState> = _ui.asStateFlow()

    init {
        viewModelScope.launch {
            engineKeyDocs.collect { docs ->
                val map = docs.associate { it.name to it.secretValue }
                _availableModels.value = aiService.availableModels(map)
            }
        }
    }

    private fun currentKeyMap(): Map<String, String> =
        engineKeyDocs.value.associate { it.name to it.secretValue }

    fun updateComposerText(text: String) {
        _ui.value = _ui.value.copy(composerText = text)
    }

    fun toggleSearchEnabled() {
        _ui.value = _ui.value.copy(searchEnabled = !_ui.value.searchEnabled)
    }

    fun toggleDorkMode() {
        _ui.value = _ui.value.copy(dorkMode = !_ui.value.dorkMode)
    }

    fun toggleSourcesOnly() {
        _ui.value = _ui.value.copy(sourcesOnlyMode = !_ui.value.sourcesOnlyMode)
    }

    fun setScope(scopeId: String) {
        _ui.value = _ui.value.copy(selectedScope = scopeId)
        val scope = EngineCatalog.SEARCH_SCOPES.firstOrNull { it.id == scopeId } ?: return
        if (scope.engines.isNotEmpty()) {
            viewModelScope.launch { prefsRepo.setSelectedEngines(scope.engines) }
        }
    }

    fun selectPreset(presetId: String) {
        val preset = ResearchPresets.find(presetId)
        viewModelScope.launch {
            prefsRepo.setSelectedPreset(preset.id)
            prefsRepo.setSelectedEngines(preset.config.engines)
            if (preset.config.deepResearchDefault) {
                prefsRepo.setDeepResearchEnabled(true)
            }
            if (preset.config.useDorks) {
                _ui.value = _ui.value.copy(dorkMode = true)
            }
            _activeConversationId.value?.let { convId ->
                val active = (conversationsState.value as? UiState.Success)?.data?.firstOrNull { it.id == convId }
                if (active != null) {
                    firestoreRepo.updateConversation(convId, active.title, prefs.value.selectedModel, preset.id)
                }
            }
        }
    }

    fun selectModel(modelId: String) {
        viewModelScope.launch {
            prefsRepo.setSelectedModel(modelId)
            _activeConversationId.value?.let { convId ->
                val active = (conversationsState.value as? UiState.Success)?.data?.firstOrNull { it.id == convId }
                if (active != null) {
                    firestoreRepo.updateConversation(convId, active.title, modelId, prefs.value.selectedPreset)
                }
            }
        }
    }

    fun toggleEngine(engineId: String) {
        viewModelScope.launch {
            val current = prefs.value.selectedEngines
            val next = if (engineId in current) {
                if (current.size > 1) current - engineId else current
            } else {
                current + engineId
            }
            prefsRepo.setSelectedEngines(next)
        }
    }

    fun toggleDeepResearch() {
        viewModelScope.launch { prefsRepo.setDeepResearchEnabled(!prefs.value.deepResearchEnabled) }
    }

    fun toggleCompileQueries() {
        viewModelScope.launch { prefsRepo.setCompileQueriesEnabled(!prefs.value.compileQueriesEnabled) }
    }

    fun togglePanelCollapsed() {
        viewModelScope.launch { prefsRepo.setPanelCollapsed(!prefs.value.panelCollapsed) }
    }

    fun toggleShowEmptyResultSources() {
        viewModelScope.launch { prefsRepo.setShowEmptyResultSources(!prefs.value.showEmptyResultSources) }
    }

    fun setPromptVariant(name: String, prompt: String) {
        viewModelScope.launch {
            prefsRepo.setPromptVariant(
                PromptVariant(
                    name = name.trim().ifEmpty { "Custom" },
                    prompt = prompt.trim().ifEmpty { SystemPrompt.DEFAULT },
                ),
            )
        }
    }

    fun saveCustomDork(label: String, group: String, pattern: String, note: String) {
        if (label.isBlank() || pattern.isBlank()) return
        viewModelScope.launch {
            prefsRepo.saveCustomDork(
                CustomDork(
                    id = "dork_${System.currentTimeMillis()}",
                    label = label.trim(),
                    group = group.trim().ifEmpty { "Custom" },
                    pattern = pattern.trim(),
                    note = note.trim(),
                ),
            )
        }
    }

    fun deleteCustomDork(id: String) {
        viewModelScope.launch { prefsRepo.deleteCustomDork(id) }
    }

    fun runDorkGroupLane(group: String, target: String) {
        val customTemplates = prefs.value.customDorks.map {
            DorkTemplate(it.label, it.group, it.pattern, it.note)
        }
        val queries = DorkCatalog.expandLane(group, target, customTemplates, limit = 6)
        if (queries.isEmpty()) return
        submitQuery(
            rawQuery = queries.first(),
            overrideQueries = queries,
            forceDork = true,
            titleOverride = "OSINT: $group ($target)",
        )
    }

    fun attachDocument(contentResolver: ContentResolver, uri: Uri) {
        viewModelScope.launch {
            try {
                var displayName = "attachment.txt"
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) displayName = cursor.getString(idx) ?: displayName
                    }
                }
                val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                    reader.readText().take(24_000)
                }.orEmpty()
                if (text.isBlank()) {
                    _ui.value = _ui.value.copy(errorMessage = "Selected file contained no readable text.")
                } else {
                    _ui.value = _ui.value.copy(attachmentName = displayName, attachmentText = text)
                }
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(errorMessage = e.localizedMessage ?: "Failed to read attachment")
            }
        }
    }

    fun clearAttachment() {
        _ui.value = _ui.value.copy(attachmentName = null, attachmentText = null)
    }

    fun selectConversation(conversationId: String?) {
        _activeConversationId.value = conversationId
        _ui.value = _ui.value.copy(citationFocus = null, highlightedUrl = null, errorMessage = null)
    }

    fun newInvestigation() {
        activeRunJob?.cancel()
        runGuard.next()
        _activeConversationId.value = null
        _ui.value = WorkstationUiState(
            searchEnabled = _ui.value.searchEnabled,
            dorkMode = _ui.value.dorkMode,
            sourcesOnlyMode = _ui.value.sourcesOnlyMode,
            selectedScope = _ui.value.selectedScope,
        )
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            val res = firestoreRepo.deleteConversation(conversationId)
            if (res.isFailure) {
                _ui.value = _ui.value.copy(errorMessage = "Could not delete thread.")
            } else if (_activeConversationId.value == conversationId) {
                _activeConversationId.value = null
            }
        }
    }

    fun focusCitation(messageId: String?, citationId: String?, url: String?) {
        _ui.value = _ui.value.copy(
            citationFocus = CitationFocus(messageId, citationId, url),
            highlightedUrl = url,
        )
    }

    fun highlightSource(url: String?) {
        _ui.value = _ui.value.copy(highlightedUrl = url)
    }

    fun saveFinding(source: Source, messageId: String?) {
        viewModelScope.launch {
            val q = messages.value.lastOrNull { it.role == "user" }?.content ?: source.title
            val res = firestoreRepo.saveFinding(_activeConversationId.value, messageId, q, source)
            if (res.isFailure) {
                _ui.value = _ui.value.copy(errorMessage = "Failed to pin finding.")
            }
        }
    }

    fun discardFinding(findingId: String) {
        viewModelScope.launch {
            val res = firestoreRepo.updateFindingStatus(findingId, "discarded")
            if (res.isFailure) {
                _ui.value = _ui.value.copy(errorMessage = "Failed to update finding.")
            }
        }
    }

    fun rateMessage(message: Message, useful: Boolean) {
        val convId = _activeConversationId.value ?: return
        viewModelScope.launch {
            val res = firestoreRepo.updateMessageUsefulness(convId, message.id, useful)
            if (res.isFailure) {
                _ui.value = _ui.value.copy(errorMessage = "Could not save feedback.")
            }
        }
    }

    fun saveProviderKeys(rawBlock: String) {
        val parsed = ProviderKeyParser.parse(rawBlock)
        if (parsed.keys.isEmpty()) {
            val detail = buildString {
                if (parsed.rejected.isNotEmpty()) append("Unknown keys: ${parsed.rejected.joinToString()}. ")
                if (parsed.invalid.isNotEmpty()) append("Invalid values: ${parsed.invalid.joinToString()}.")
                if (isEmpty()) append("Paste KEY=value lines (e.g. EXA_API_KEY=..., FEATHERLESS_API_KEY=...).")
            }
            _ui.value = _ui.value.copy(keySaveFeedback = detail)
            return
        }
        viewModelScope.launch {
            val res = firestoreRepo.upsertEngineKeys(parsed.keys.map { it.name to it.value })
            if (res.isSuccess) {
                _ui.value = _ui.value.copy(
                    keySaveFeedback = "Saved ${ProviderKeyParser.describe(parsed.keys)}" +
                        if (parsed.rejected.isNotEmpty()) " (skipped unknown: ${parsed.rejected.joinToString()})" else "",
                )
            } else {
                _ui.value = _ui.value.copy(keySaveFeedback = "Failed to save keys to Firestore.")
            }
        }
    }

    fun deleteProviderKey(name: String) {
        viewModelScope.launch {
            firestoreRepo.deleteEngineKey(name)
        }
    }

    fun clearFeedback() {
        _ui.value = _ui.value.copy(errorMessage = null, keySaveFeedback = null)
    }

    fun stopActiveRun() {
        runGuard.next()
        activeRunJob?.cancel()
        val partial = _ui.value.streamingContent.trim()
        val convId = _activeConversationId.value
        val currentSources = _ui.value.liveSources
        val currentQueries = _ui.value.liveQueriesUsed
        _ui.value = _ui.value.copy(isRunning = false, liveStage = "Stopped")
        if (partial.isNotEmpty() && !convId.isNullOrBlank()) {
            viewModelScope.launch {
                firestoreRepo.addMessage(
                    conversationId = convId,
                    role = "assistant",
                    content = "$partial\n\n_(Stopped by researcher)_",
                    model = prefs.value.selectedModel,
                    searchEnabled = _ui.value.searchEnabled,
                    sources = currentSources,
                    queriesUsed = currentQueries,
                )
                _ui.value = _ui.value.copy(streamingContent = "", liveStage = null)
            }
        }
    }

    fun retryMessage(assistantMsg: Message, reuseExistingSources: Boolean = false, overridePrompt: String? = null) {
        val list = messages.value
        val idx = list.indexOfFirst { it.id == assistantMsg.id }
        val userMsg = if (idx > 0) list.take(idx).lastOrNull { it.role == "user" } else list.lastOrNull { it.role == "user" }
        val query = overridePrompt ?: userMsg?.content ?: return
        submitQuery(
            rawQuery = query,
            retryOfMessageId = assistantMsg.id,
            reusedSources = if (reuseExistingSources) assistantMsg.parsedSources() else null,
        )
    }

    fun submitQuery(
        rawQuery: String = _ui.value.composerText,
        overrideQueries: List<String>? = null,
        forceDork: Boolean = false,
        titleOverride: String? = null,
        retryOfMessageId: String? = null,
        reusedSources: List<Source>? = null,
    ) {
        val query = rawQuery.trim()
        val attached = _ui.value.attachmentText?.trim().orEmpty()
        if (query.isEmpty() && attached.isEmpty()) return

        val effectiveQuery = if (query.isNotEmpty()) query else "Analyze attached document"
        val epoch = runGuard.next()
        activeRunJob?.cancel()

        val snapshotPrefs = prefs.value
        val snapshotSearch = _ui.value.searchEnabled
        val snapshotDork = forceDork || _ui.value.dorkMode
        val snapshotSourcesOnly = _ui.value.sourcesOnlyMode
        val snapshotAttachment = if (attached.isNotEmpty()) {
            "Attached file (${_ui.value.attachmentName ?: "document"}):\n$attached"
        } else null
        val keys = currentKeyMap()

        _ui.value = _ui.value.copy(
            composerText = if (overrideQueries == null && retryOfMessageId == null) "" else _ui.value.composerText,
            attachmentName = null,
            attachmentText = null,
            isRunning = true,
            liveStage = "Initializing investigation…",
            streamingContent = "",
            liveEngineStatuses = emptyList(),
            liveEngineIssues = emptyList(),
            liveSources = reusedSources.orEmpty(),
            liveLaneYield = emptyList(),
            livePasses = emptyList(),
            liveQueriesUsed = emptyList(),
            liveToolSearches = emptyList(),
            modelNotice = null,
            errorMessage = null,
        )

        activeRunJob = viewModelScope.launch {
            try {
                var convId = _activeConversationId.value
                if (convId.isNullOrBlank()) {
                    val created = firestoreRepo.createConversation(
                        title = (titleOverride ?: effectiveQuery).take(80),
                        model = snapshotPrefs.selectedModel,
                        preset = snapshotPrefs.selectedPreset,
                    )
                    convId = created.getOrThrow()
                    _activeConversationId.value = convId
                }

                if (retryOfMessageId == null) {
                    val userText = if (snapshotAttachment != null) {
                        "$effectiveQuery\n\n[$snapshotAttachment]"
                    } else effectiveQuery
                    firestoreRepo.addMessage(
                        conversationId = convId,
                        role = "user",
                        content = userText,
                        searchEnabled = snapshotSearch,
                    )
                }

                var sources: List<Source> = reusedSources.orEmpty()
                var queriesUsed: List<String> = emptyList()
                var laneYield: List<LaneYield> = emptyList()
                var issues: List<EngineIssue> = emptyList()
                var gapLines: List<String> = emptyList()

                if (snapshotSearch && reusedSources == null) {
                    firestoreRepo.logActivity(convId, "search", "Sweeping ${snapshotPrefs.selectedEngines.size} engines", "running")
                    val report = if (overrideQueries != null) {
                        val outcome = engineClient.searchLanes(
                            engines = snapshotPrefs.selectedEngines.ifEmpty { EngineCatalog.DEFAULT_ENGINES },
                            queries = overrideQueries,
                            maxResultsPerEngine = 6,
                            keys = keys,
                        )
                        val fused = FusionEngine.fuseResultsDetailed(
                            query = effectiveQuery,
                            lists = outcome.listsByLane,
                            options = FusionOptions(limit = 40),
                        )
                        val cited = fused.results.mapIndexed { idx, s -> s.copy(citationId = "[${idx + 1}]") }
                        val (extracted, extSummary) = pageExtractor.extractTopSources(cited, limit = 4)
                        com.example.network.SearchExecutionReport(
                            results = extracted,
                            queriesUsed = overrideQueries,
                            laneYield = fused.laneYield,
                            engineStatuses = outcome.statuses,
                            engineIssues = EngineCatalog.summarizeEngineStatus(outcome.statuses),
                            passes = listOf(
                                com.example.model.ResearchPassSummary(1, overrideQueries, outcome.listsByLane.values.sumOf { it.size }, extracted.size, "Dork playbook sweep"),
                            ),
                            extractionSummary = extSummary,
                            lanesHash = "dork_${overrideQueries.size}",
                        )
                    } else {
                        searchCoordinator.executeSearch(
                            userQuery = effectiveQuery,
                            selectedEngines = snapshotPrefs.selectedEngines,
                            presetId = snapshotPrefs.selectedPreset,
                            modelId = snapshotPrefs.selectedModel,
                            keys = keys,
                            deepResearch = snapshotPrefs.deepResearchEnabled,
                            compileQueries = snapshotPrefs.compileQueriesEnabled,
                            dorkMode = snapshotDork,
                            onStageUpdate = { stage ->
                                if (runGuard.isCurrent(epoch)) {
                                    _ui.value = _ui.value.copy(liveStage = stage)
                                }
                            },
                        )
                    }

                    if (!runGuard.isCurrent(epoch)) return@launch
                    sources = report.results
                    queriesUsed = report.queriesUsed
                    laneYield = report.laneYield
                    issues = report.engineIssues

                    _ui.value = _ui.value.copy(
                        liveEngineStatuses = report.engineStatuses,
                        liveEngineIssues = issues,
                        liveSources = sources,
                        liveLaneYield = laneYield,
                        livePasses = report.passes,
                        liveQueriesUsed = queriesUsed,
                    )

                    firestoreRepo.logActivity(
                        convId,
                        "search",
                        "Fused ${sources.size} cited sources across ${report.passes.size} pass(es)",
                        "completed",
                    )
                    firestoreRepo.recordSearchRun(
                        conversationId = convId,
                        messageId = null,
                        query = effectiveQuery,
                        kind = if (snapshotDork) "dork" else "search",
                        engines = snapshotPrefs.selectedEngines,
                        queries = queriesUsed,
                        lanes = laneYield,
                        lanesHash = report.lanesHash,
                    )
                    if (sources.isNotEmpty()) {
                        firestoreRepo.saveSources(convId, null, effectiveQuery, sources)
                    }
                }

                if (snapshotSourcesOnly) {
                    val summaryText = if (sources.isEmpty()) {
                        val (gapBody, gLines) = EmptyResultBuilder.build(
                            query = effectiveQuery,
                            engines = snapshotPrefs.selectedEngines,
                            issues = issues,
                            laneYield = laneYield,
                            queriesCount = queriesUsed.size.coerceAtLeast(1),
                        )
                        gapLines = gLines
                        gapBody
                    } else {
                        sources.joinToString("\n") { "${it.citationId.orEmpty()} **${it.title}** (${it.sourceEngine}) — ${it.url}" }
                    }
                    firestoreRepo.addMessage(
                        conversationId = convId,
                        role = "assistant",
                        content = summaryText,
                        model = "sources-only",
                        searchEnabled = true,
                        sources = sources,
                        queriesUsed = queriesUsed,
                        gaps = gapLines,
                        retryOf = retryOfMessageId,
                    )
                    _ui.value = _ui.value.copy(isRunning = false, liveStage = null)
                    return@launch
                }

                // Empty-result guard unless user opted into unbacked synthesis
                if (snapshotSearch && sources.isEmpty() && !snapshotPrefs.showEmptyResultSources) {
                    val (gapBody, gLines) = EmptyResultBuilder.build(
                        query = effectiveQuery,
                        engines = snapshotPrefs.selectedEngines,
                        issues = issues,
                        laneYield = laneYield,
                        queriesCount = queriesUsed.size.coerceAtLeast(1),
                    )
                    firestoreRepo.addMessage(
                        conversationId = convId,
                        role = "assistant",
                        content = gapBody,
                        model = snapshotPrefs.selectedModel,
                        searchEnabled = true,
                        sources = emptyList(),
                        queriesUsed = queriesUsed,
                        gaps = gLines,
                        retryOf = retryOfMessageId,
                    )
                    _ui.value = _ui.value.copy(isRunning = false, liveStage = null)
                    return@launch
                }

                if (!runGuard.isCurrent(epoch)) return@launch
                _ui.value = _ui.value.copy(liveStage = "Synthesizing with ${snapshotPrefs.selectedModel}…")

                val systemPrompt = buildSystemPrompt(snapshotPrefs.promptVariant.prompt, snapshotPrefs.selectedPreset, snapshotPrefs.deepResearchEnabled)
                val historyMsgs = messages.value.takeLast(6).map { m ->
                    AiChatMessage(role = if (m.role == "assistant") "assistant" else "user", content = m.content)
                }

                val contextBlock = buildString {
                    if (sources.isNotEmpty()) {
                        appendLine("Retrieved web sources (sanitized via PromptFirewall):")
                        appendLine(SourceContextFormatter.formatSourceContext(sources, SourceContextFormatter.PROMPT_CONTENT_CHARS, 12))
                        appendLine()
                    }
                    if (!snapshotAttachment.isNullOrBlank()) {
                        appendLine(snapshotAttachment)
                        appendLine()
                    }
                    append("Researcher prompt: $effectiveQuery")
                }

                val annotatedSources = sources.mapIndexed { idx, s ->
                    val included = idx < 12
                    val chars = if (included) SourceContextFormatter.pageTextForPrompt(s).length else 0
                    s.copy(
                        inPrompt = included,
                        promptChars = chars,
                        promptReason = SourceContextFormatter.promptReasonFor(s, if (included) SourceContextFormatter.PROMPT_CONTENT_CHARS else null, overCap = !included),
                    )
                }.toMutableList()

                val turnMessages = (historyMsgs + AiChatMessage(role = "user", content = contextBlock)).toMutableList()
                val toolSearches = mutableListOf<String>()
                val toolYields = mutableListOf<ToolSearchYield>()
                var servedModel = snapshotPrefs.selectedModel
                var finalAnswer = ""
                var modelNotice: ModelNotice? = null

                // Up to 2 live tool-call rounds during synthesis
                for (round in 0..2) {
                    if (!runGuard.isCurrent(epoch)) return@launch
                    val streamBuf = StringBuilder()
                    val outcome = aiService.streamTurn(
                        modelId = servedModel,
                        systemInstruction = systemPrompt,
                        messages = turnMessages,
                        keys = keys,
                        withTools = snapshotSearch && round < 2,
                        onDelta = { delta ->
                            streamBuf.append(delta)
                            if (runGuard.isCurrent(epoch)) {
                                _ui.value = _ui.value.copy(streamingContent = streamBuf.toString())
                            }
                        },
                    )
                    servedModel = outcome.modelUsed
                    if (outcome.notice != null) modelNotice = outcome.notice

                    if (outcome.toolCalls.isEmpty()) {
                        finalAnswer = outcome.text
                        break
                    }

                    turnMessages.add(AiChatMessage(role = "assistant", content = outcome.text, toolCalls = outcome.toolCalls))
                    for (tc in outcome.toolCalls.take(2)) {
                        toolSearches.add(tc.query)
                        _ui.value = _ui.value.copy(
                            liveStage = "Tool search: ${tc.query.take(40)}…",
                            liveToolSearches = toolSearches.toList(),
                        )
                        val fanOut = engineClient.searchLanes(
                            engines = snapshotPrefs.selectedEngines.ifEmpty { EngineCatalog.DEFAULT_ENGINES },
                            queries = listOf(tc.query),
                            maxResultsPerEngine = 5,
                            keys = keys,
                        )
                        val fusedExtra = FusionEngine.fuseResultsDetailed(
                            query = tc.query,
                            lists = fanOut.listsByLane,
                            options = FusionOptions(limit = 10),
                        )
                        val existingUrls = annotatedSources.map { FusionEngine.canonicalUrl(it.url) }.toSet()
                        val freshList = fusedExtra.results.filter { FusionEngine.canonicalUrl(it.url) !in existingUrls }.take(4)
                        val startCit = annotatedSources.size + 1
                        val newlyCited = freshList.mapIndexed { idx, src ->
                            src.copy(
                                citationId = "[${startCit + idx}]",
                                inPrompt = true,
                                promptChars = SourceContextFormatter.pageTextForPrompt(src, SourceContextFormatter.FOLLOW_UP_CONTENT_CHARS).length,
                                promptReason = "given",
                            )
                        }
                        val extractedExtra = if (newlyCited.isNotEmpty()) {
                            pageExtractor.extractTopSources(newlyCited, limit = 3).first
                        } else emptyList()
                        annotatedSources.addAll(extractedExtra)
                        _ui.value = _ui.value.copy(liveSources = annotatedSources.toList())

                        toolYields.add(
                            ToolSearchYield(
                                query = tc.query,
                                kind = if (tc.name == "search_dorks") "dork" else "search",
                                returned = fanOut.listsByLane.values.sumOf { it.size },
                                fresh = extractedExtra.size,
                                offered = extractedExtra.size,
                                capped = (fusedExtra.results.size - freshList.size).coerceAtLeast(0),
                            ),
                        )

                        val toolText = if (extractedExtra.isEmpty()) {
                            "No additional unique sources found for \"${tc.query}\"."
                        } else {
                            SourceContextFormatter.formatSourceContext(extractedExtra, SourceContextFormatter.FOLLOW_UP_CONTENT_CHARS)
                        }
                        turnMessages.add(
                            AiChatMessage(
                                role = "tool",
                                content = toolText,
                                toolCallId = tc.id,
                                toolName = tc.name,
                            ),
                        )
                    }
                    _ui.value = _ui.value.copy(streamingContent = "")
                }

                if (!runGuard.isCurrent(epoch)) return@launch

                if (finalAnswer.isBlank()) {
                    finalAnswer = _ui.value.streamingContent.ifBlank { "No response was generated." }
                }

                firestoreRepo.addMessage(
                    conversationId = convId,
                    role = "assistant",
                    content = finalAnswer,
                    model = servedModel,
                    searchEnabled = snapshotSearch,
                    sources = annotatedSources,
                    queriesUsed = queriesUsed,
                    toolSearches = toolSearches,
                    toolSearchYields = toolYields,
                    gaps = gapLines,
                    retryOf = retryOfMessageId,
                    systemPrompt = systemPrompt,
                )
                firestoreRepo.logActivity(convId, "synthesize", "Generated cited brief with $servedModel", "completed")

                _ui.value = _ui.value.copy(
                    isRunning = false,
                    liveStage = null,
                    streamingContent = "",
                    modelNotice = modelNotice,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (runGuard.isCurrent(epoch)) {
                    _ui.value = _ui.value.copy(
                        isRunning = false,
                        liveStage = null,
                        errorMessage = e.localizedMessage ?: "Investigation run failed.",
                    )
                }
            }
        }
    }

    private fun buildSystemPrompt(basePrompt: String, presetId: String, deepResearch: Boolean): String {
        val preset = ResearchPresets.find(presetId)
        return buildString {
            appendLine(basePrompt)
            appendLine()
            appendLine("ACTIVE RESEARCH PRESET: ${preset.label} (${preset.description})")
            if (preset.config.contradictionHunt || deepResearch) {
                appendLine("VERIFICATION EMPHASIS: Explicitly cross-check conflicting numbers or dates across independent sources, call out single-source claims, and highlight contested evidence in the CLAIM LEDGER.")
            }
        }
    }
}
