package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.EngineCatalog
import com.example.domain.PromptVariant
import com.example.domain.SystemPrompt
import com.example.model.CustomDork
import com.example.network.HybridAiService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.fieldworkPrefs: DataStore<Preferences> by preferencesDataStore(name = "fieldwork_prefs")

data class WorkstationPreferences(
    val panelCollapsed: Boolean = false,
    val showEmptyResultSources: Boolean = false,
    val deepResearchEnabled: Boolean = false,
    val compileQueriesEnabled: Boolean = true,
    val selectedPreset: String = "general",
    val selectedModel: String = HybridAiService.DEFAULT_MODEL,
    val selectedEngines: List<String> = EngineCatalog.DEFAULT_ENGINES,
    val promptVariant: PromptVariant = PromptVariant("Default", SystemPrompt.DEFAULT),
    val customDorks: List<CustomDork> = emptyList(),
)

class PreferencesRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        private val KEY_PANEL_COLLAPSED = booleanPreferencesKey("panel_collapsed")
        private val KEY_EMPTY_SOURCES = booleanPreferencesKey("empty_sources")
        private val KEY_DEEP_RESEARCH = booleanPreferencesKey("deep_research")
        private val KEY_COMPILE_QUERIES = booleanPreferencesKey("compile_queries")
        private val KEY_PRESET = stringPreferencesKey("selected_preset")
        private val KEY_MODEL = stringPreferencesKey("selected_model")
        private val KEY_ENGINES = stringPreferencesKey("selected_engines_json")
        private val KEY_PROMPT_VARIANT = stringPreferencesKey("prompt_variant_json")
        private val KEY_CUSTOM_DORKS = stringPreferencesKey("custom_dorks_json")
    }

    val preferences: Flow<WorkstationPreferences> = context.fieldworkPrefs.data.map { prefs ->
        val engines = prefs[KEY_ENGINES]?.let { raw ->
            runCatching { json.decodeFromString<List<String>>(raw) }.getOrNull()
        }?.takeIf { it.isNotEmpty() } ?: EngineCatalog.DEFAULT_ENGINES

        val variant = prefs[KEY_PROMPT_VARIANT]?.let { raw ->
            runCatching { json.decodeFromString<PromptVariant>(raw) }.getOrNull()
        } ?: PromptVariant("Default", SystemPrompt.DEFAULT)

        val dorks = prefs[KEY_CUSTOM_DORKS]?.let { raw ->
            runCatching { json.decodeFromString<List<CustomDork>>(raw) }.getOrNull()
        } ?: emptyList()

        WorkstationPreferences(
            panelCollapsed = prefs[KEY_PANEL_COLLAPSED] ?: false,
            showEmptyResultSources = prefs[KEY_EMPTY_SOURCES] ?: false,
            deepResearchEnabled = prefs[KEY_DEEP_RESEARCH] ?: false,
            compileQueriesEnabled = prefs[KEY_COMPILE_QUERIES] ?: true,
            selectedPreset = prefs[KEY_PRESET] ?: "general",
            selectedModel = prefs[KEY_MODEL] ?: HybridAiService.DEFAULT_MODEL,
            selectedEngines = engines,
            promptVariant = variant,
            customDorks = dorks,
        )
    }

    suspend fun setPanelCollapsed(collapsed: Boolean) {
        context.fieldworkPrefs.edit { it[KEY_PANEL_COLLAPSED] = collapsed }
    }

    suspend fun setShowEmptyResultSources(show: Boolean) {
        context.fieldworkPrefs.edit { it[KEY_EMPTY_SOURCES] = show }
    }

    suspend fun setDeepResearchEnabled(enabled: Boolean) {
        context.fieldworkPrefs.edit { it[KEY_DEEP_RESEARCH] = enabled }
    }

    suspend fun setCompileQueriesEnabled(enabled: Boolean) {
        context.fieldworkPrefs.edit { it[KEY_COMPILE_QUERIES] = enabled }
    }

    suspend fun setSelectedPreset(preset: String) {
        context.fieldworkPrefs.edit { it[KEY_PRESET] = preset }
    }

    suspend fun setSelectedModel(modelId: String) {
        context.fieldworkPrefs.edit { it[KEY_MODEL] = modelId }
    }

    suspend fun setSelectedEngines(engines: List<String>) {
        context.fieldworkPrefs.edit {
            it[KEY_ENGINES] = json.encodeToString(engines.distinct())
        }
    }

    suspend fun setPromptVariant(variant: PromptVariant) {
        context.fieldworkPrefs.edit {
            it[KEY_PROMPT_VARIANT] = json.encodeToString(variant)
        }
    }

    suspend fun saveCustomDork(dork: CustomDork) {
        context.fieldworkPrefs.edit { prefs ->
            val current = prefs[KEY_CUSTOM_DORKS]?.let { raw ->
                runCatching { json.decodeFromString<List<CustomDork>>(raw) }.getOrNull()
            }.orEmpty()
            val updated = (current.filterNot { it.id == dork.id } + dork)
            prefs[KEY_CUSTOM_DORKS] = json.encodeToString(updated)
        }
    }

    suspend fun deleteCustomDork(dorkId: String) {
        context.fieldworkPrefs.edit { prefs ->
            val current = prefs[KEY_CUSTOM_DORKS]?.let { raw ->
                runCatching { json.decodeFromString<List<CustomDork>>(raw) }.getOrNull()
            }.orEmpty()
            prefs[KEY_CUSTOM_DORKS] = json.encodeToString(current.filterNot { it.id == dorkId })
        }
    }
}
