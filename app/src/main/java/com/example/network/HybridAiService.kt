package com.example.network

import android.util.Log
import com.example.domain.ProviderKeyParser
import com.example.model.ModelInfo
import com.example.model.ModelNotice
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

data class AiToolCall(
    val id: String,
    val name: String,
    val query: String,
)

data class AiChatMessage(
    val role: String, // "system", "user", "assistant", "tool"
    val content: String,
    val toolCalls: List<AiToolCall> = emptyList(),
    val toolCallId: String? = null,
    val toolName: String? = null,
)

data class AiStreamOutcome(
    val text: String,
    val toolCalls: List<AiToolCall>,
    val modelUsed: String,
    val notice: ModelNotice?,
)

class HybridAiService(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .build(),
) {
    companion object {
        private const val TAG = "HybridAiService"
        const val DEFAULT_MODEL = "gemini-4-hydrogen"
        const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L

        private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_PHRASES = listOf(
            "unavailable", "overloaded", "high demand", "resource exhausted",
            "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded",
        )

        val BUILTIN_MODELS: List<ModelInfo> = listOf(
            ModelInfo(
                id = "gemini-4-hydrogen",
                name = "Gemini 4 Hydrogen",
                provider = "Firebase AI",
                supportsTools = true,
                note = "Default fast intelligence model",
            ),
            ModelInfo(
                id = "gemini-3.5-flash-lite",
                name = "Gemini 3.5 Flash-Lite",
                provider = "Firebase AI",
                supportsTools = true,
                note = "Ultra-fast low-latency model & failover",
            ),
            ModelInfo(
                id = "gemini-3.8-flash",
                name = "Gemini 3.8 Flash",
                provider = "Firebase AI",
                supportsTools = true,
                note = "Balanced general reasoning model",
            ),
            ModelInfo(
                id = "gemini-4-argon",
                name = "Gemini 4 Argon",
                provider = "Firebase AI",
                supportsTools = true,
                note = "Deep analytical synthesis (Blaze)",
            ),
        )
    }

    private fun thinkingLevelFor(modelId: String): ThinkingLevel = when (modelId) {
        "gemini-3.5-flash-lite" -> ThinkingLevel.MINIMAL
        else -> ThinkingLevel.LOW
    }

    private fun isGeminiModel(modelId: String): Boolean =
        modelId.startsWith("gemini-") && !modelId.contains('/')

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private fun searchTools(): List<Tool> = listOf(
        Tool.functionDeclarations(
            listOf(
                FunctionDeclaration(
                    name = "search_web",
                    description = "Run an extra web search across Fieldwork's selected engines when current sources leave an important gap or need verification.",
                    parameters = mapOf(
                        "query" to Schema.string("Targeted search query to investigate a specific gap"),
                    ),
                ),
                FunctionDeclaration(
                    name = "search_dorks",
                    description = "Run a precision OSINT dork query using operators such as site:, filetype:, intitle:, or inurl:.",
                    parameters = mapOf(
                        "query" to Schema.string("Dork query string with search operators"),
                    ),
                ),
            ),
        ),
    )

    private fun createGeminiModel(
        modelId: String,
        systemInstruction: String? = null,
        withTools: Boolean = false,
    ): GenerativeModel {
        val level = thinkingLevelFor(modelId)
        return Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelId,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            tools = if (withTools) searchTools() else null,
            systemInstruction = systemInstruction?.takeIf { it.isNotBlank() }?.let { sys ->
                content { text(sys) }
            },
        )
    }

    private suspend fun <T> runGeminiWithFallback(
        primaryModelId: String,
        buildModel: (String) -> GenerativeModel,
        block: suspend (model: GenerativeModel, effectiveId: String) -> T,
    ): Pair<T, ModelNotice?> {
        val primaryId = primaryModelId.takeIf { isGeminiModel(it) } ?: DEFAULT_MODEL
        val primary = buildModel(primaryId)
        if (primaryId == FALLBACK_MODEL) {
            val out = withTimeout(FALLBACK_TIMEOUT_MS) { block(primary, primaryId) }
            return out to null
        }

        try {
            val out = withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, primaryId) }
            return out to null
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model $primaryId timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over to $FALLBACK_MODEL", e)
            val fallback = buildModel(FALLBACK_MODEL)
            val out = withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, FALLBACK_MODEL) }
            return out to ModelNotice(kind = "fallback", from = primaryId, to = FALLBACK_MODEL, reason = "timeout")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model $primaryId hit transient error; failing over to $FALLBACK_MODEL", e)
            val fallback = buildModel(FALLBACK_MODEL)
            val out = withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, FALLBACK_MODEL) }
            return out to ModelNotice(kind = "fallback", from = primaryId, to = FALLBACK_MODEL, reason = "rate-limit/overload")
        }
    }

    suspend fun compileQueries(
        userQuery: String,
        preset: String,
        modelId: String,
        keys: Map<String, String>,
    ): List<String> {
        val clean = userQuery.trim()
        if (clean.isEmpty()) return emptyList()
        val prompt = buildString {
            appendLine("Decompose this research prompt into 2 to 3 crisp, distinct search queries.")
            appendLine("Preset: $preset")
            appendLine("Return concise queries (under 12 words each) optimized for web, academic, and code search.")
            appendLine("Prompt: $clean")
        }

        return try {
            if (!isGeminiModel(modelId) && resolveEndpoint(modelId, keys) != null) {
                val resp = streamOpenAiCompatible(
                    modelId = modelId,
                    systemInstruction = "Return ONLY a JSON object: {\"queries\":[\"q1\",\"q2\"]}",
                    messages = listOf(AiChatMessage(role = "user", content = prompt)),
                    keys = keys,
                    withTools = false,
                    onDelta = {},
                )
                parseCompiledQueriesJson(resp.text).ifEmpty { listOf(clean) }
            } else {
                val querySchema = Schema.obj(
                    properties = mapOf(
                        "queries" to Schema.array(Schema.string("Focused search query")),
                    ),
                )
                val (jsonString, _) = runGeminiWithFallback(
                    primaryModelId = modelId,
                    buildModel = { id ->
                        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                            modelName = id,
                            generationConfig = generationConfig {
                                responseMimeType = "application/json"
                                responseSchema = querySchema
                                maxOutputTokens = 1024
                                thinkingConfig = thinkingConfig {
                                    thinkingLevel = thinkingLevelFor(id)
                                }
                            },
                        )
                    },
                ) { model, _ ->
                    val sb = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        chunk.text?.let { sb.append(it) }
                    }
                    sb.toString()
                }
                parseCompiledQueriesJson(jsonString).ifEmpty { listOf(clean) }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Query compilation fallback to raw query: ${e.message}")
            listOf(clean)
        }
    }

    private fun parseCompiledQueriesJson(raw: String): List<String> {
        return try {
            val trimmed = raw.trim()
            val start = trimmed.indexOf('{')
            val end = trimmed.lastIndexOf('}')
            val slice = if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
            val obj = JSONObject(slice)
            val arr = obj.optJSONArray("queries") ?: return emptyList()
            (0 until arr.length())
                .mapNotNull { arr.optString(it)?.trim()?.takeIf(String::isNotEmpty) }
                .distinct()
                .take(3)
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun streamTurn(
        modelId: String,
        systemInstruction: String,
        messages: List<AiChatMessage>,
        keys: Map<String, String>,
        withTools: Boolean,
        onDelta: (String) -> Unit,
    ): AiStreamOutcome {
        val openAiEndpoint = if (!isGeminiModel(modelId)) resolveEndpoint(modelId, keys) else null
        if (openAiEndpoint != null) {
            return streamOpenAiCompatible(
                modelId = modelId,
                systemInstruction = systemInstruction,
                messages = messages,
                keys = keys,
                withTools = withTools,
                onDelta = onDelta,
            )
        }

        val effectivePrimary = if (isGeminiModel(modelId)) modelId else DEFAULT_MODEL
        val (outcome, notice) = runGeminiWithFallback(
            primaryModelId = effectivePrimary,
            buildModel = { id -> createGeminiModel(id, systemInstruction, withTools) },
        ) { model, servedId ->
            val contents = toGeminiContents(messages)
            val textBuffer = StringBuilder()
            val calls = mutableListOf<AiToolCall>()
            model.generateContentStream(contents).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    textBuffer.append(delta)
                    onDelta(delta)
                }
                chunk.functionCalls.forEachIndexed { idx, fc ->
                    val q = extractQueryArg(fc)
                    if (q.isNotBlank()) {
                        calls.add(
                            AiToolCall(
                                id = "${fc.name}_${calls.size + idx}",
                                name = fc.name,
                                query = q,
                            ),
                        )
                    }
                }
            }
            AiStreamOutcome(
                text = textBuffer.toString(),
                toolCalls = calls,
                modelUsed = servedId,
                notice = null,
            )
        }

        val finalNotice = notice ?: if (effectivePrimary != modelId && !isGeminiModel(modelId)) {
            ModelNotice(kind = "fallback", from = modelId, to = outcome.modelUsed, reason = "provider-key-missing")
        } else null

        return outcome.copy(notice = finalNotice)
    }

    private fun extractQueryArg(fc: FunctionCallPart): String {
        val raw = fc.args["query"] ?: return ""
        return when (raw) {
            is JsonPrimitive -> raw.content.trim()
            else -> raw.toString().trim('"').trim()
        }
    }

    private fun toGeminiContents(messages: List<AiChatMessage>): List<Content> {
        val result = mutableListOf<Content>()
        for (msg in messages) {
            when (msg.role) {
                "user" -> result.add(content("user") { text(msg.content) })
                "assistant" -> {
                    if (msg.toolCalls.isEmpty()) {
                        result.add(content("model") { text(msg.content) })
                    } else {
                        result.add(
                            content("model") {
                                if (msg.content.isNotBlank()) text(msg.content)
                                msg.toolCalls.forEach { call ->
                                    part(FunctionCallPart(call.name, mapOf("query" to JsonPrimitive(call.query))))
                                }
                            },
                        )
                    }
                }
                "tool" -> {
                    val fnName = msg.toolName ?: "search_web"
                    result.add(
                        content("function") {
                            part(
                                FunctionResponsePart(
                                    name = fnName,
                                    response = JsonObject(
                                        mapOf("result" to JsonPrimitive(msg.content)),
                                    ),
                                ),
                            )
                        },
                    )
                }
            }
        }
        return result
    }

    data class ByokEndpoint(
        val prefix: String,
        val label: String,
        val baseUrl: String,
        val apiKey: String,
        val rawModel: String,
    )

    private fun firstKey(keys: Map<String, String>, base: String): String? {
        val names = ProviderKeyParser.providerKeyNames(keys.keys, base)
        return names.firstNotNullOfOrNull { keys[it]?.trim()?.takeIf(String::isNotEmpty) }
    }

    private fun resolveEndpoint(modelId: String, keys: Map<String, String>): ByokEndpoint? {
        val slash = modelId.indexOf('/')
        if (slash <= 0) return null
        val prefix = modelId.substring(0, slash).lowercase()
        val rawModel = modelId.substring(slash + 1)
        return when (prefix) {
            "featherless" -> firstKey(keys, "FEATHERLESS_API_KEY")?.let {
                ByokEndpoint("featherless", "Featherless", "https://api.featherless.ai/v1", it, rawModel)
            }
            "deepseek" -> firstKey(keys, "DEEPSEEK_API_KEY")?.let {
                ByokEndpoint("deepseek", "DeepSeek", "https://api.deepseek.com/v1", it, rawModel)
            }
            "mistral" -> firstKey(keys, "MISTRAL_API_KEY")?.let {
                ByokEndpoint("mistral", "Mistral", "https://api.mistral.ai/v1", it, rawModel)
            }
            "openrouter" -> firstKey(keys, "OPENROUTER_API_KEY")?.let {
                ByokEndpoint("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", it, rawModel)
            }
            "custom" -> {
                val url = firstKey(keys, "CUSTOM_LLM_URL")?.trimEnd('/') ?: return null
                val key = firstKey(keys, "CUSTOM_LLM_API_KEY") ?: "local-no-key"
                ByokEndpoint("custom", "Custom Endpoint", url, key, rawModel)
            }
            else -> null
        }
    }

    suspend fun availableModels(keys: Map<String, String>): List<ModelInfo> = withContext(Dispatchers.IO) {
        val list = BUILTIN_MODELS.toMutableList()

        firstKey(keys, "FEATHERLESS_API_KEY")?.let { key ->
            val fetched = fetchOpenAiModels("https://api.featherless.ai/v1", key, "featherless", "Featherless")
            list.addAll(
                fetched.ifEmpty {
                    listOf(
                        ModelInfo("featherless/huihui-ai/Qwen2.5-72B-Instruct-abliterated", "Qwen2.5 72B Abliterated", "Featherless", true, "Uncensored open-weights"),
                        ModelInfo("featherless/mlabonne/Llama-3.1-70B-Instruct-lorablated", "Llama 3.1 70B Abliterated", "Featherless", true, "Uncensored open-weights"),
                        ModelInfo("featherless/NousResearch/Hermes-3-Llama-3.1-70B", "Hermes 3 Llama 3.1 70B", "Featherless", true, "Open research assistant"),
                    )
                },
            )
        }

        firstKey(keys, "DEEPSEEK_API_KEY")?.let { key ->
            val fetched = fetchOpenAiModels("https://api.deepseek.com/v1", key, "deepseek", "DeepSeek")
            list.addAll(
                fetched.ifEmpty {
                    listOf(
                        ModelInfo("deepseek/deepseek-chat", "DeepSeek Chat", "DeepSeek", true, "General synthesis"),
                        ModelInfo("deepseek/deepseek-reasoner", "DeepSeek Reasoner", "DeepSeek", false, "Deep reasoning"),
                    )
                },
            )
        }

        firstKey(keys, "MISTRAL_API_KEY")?.let { key ->
            val fetched = fetchOpenAiModels("https://api.mistral.ai/v1", key, "mistral", "Mistral")
            list.addAll(
                fetched.ifEmpty {
                    listOf(
                        ModelInfo("mistral/mistral-large-latest", "Mistral Large", "Mistral", true, "Flagship Mistral"),
                        ModelInfo("mistral/mistral-small-latest", "Mistral Small", "Mistral", true, "Fast synthesis"),
                    )
                },
            )
        }

        firstKey(keys, "OPENROUTER_API_KEY")?.let { key ->
            val fetched = fetchOpenAiModels("https://openrouter.ai/api/v1", key, "openrouter", "OpenRouter")
            list.addAll(
                fetched.ifEmpty {
                    listOf(
                        ModelInfo("openrouter/nousresearch/hermes-3-llama-3.1-70b", "Hermes 3 70B (OpenRouter)", "OpenRouter", true, "Open-weights uncensored"),
                        ModelInfo("openrouter/deepseek/deepseek-chat", "DeepSeek V3 (OpenRouter)", "OpenRouter", true, "Fast synthesis"),
                    )
                },
            )
        }

        firstKey(keys, "CUSTOM_LLM_URL")?.let { baseUrl ->
            val key = firstKey(keys, "CUSTOM_LLM_API_KEY") ?: "local-no-key"
            val fetched = fetchOpenAiModels(baseUrl.trimEnd('/'), key, "custom", "Custom Endpoint")
            list.addAll(
                fetched.ifEmpty {
                    listOf(
                        ModelInfo("custom/default", "Custom Model (default)", "Custom Endpoint", true, baseUrl),
                    )
                },
            )
        }

        list.distinctBy { it.id }
    }

    private fun fetchOpenAiModels(
        baseUrl: String,
        apiKey: String,
        prefix: String,
        providerLabel: String,
    ): List<ModelInfo> {
        return try {
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/models")
                .header("Authorization", "Bearer $apiKey")
                .header("Accept", "application/json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                val arr = JSONObject(body).optJSONArray("data") ?: return emptyList()
                (0 until arr.length()).mapNotNull { idx ->
                    val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                    val id = obj.optString("id").trim()
                    if (id.isEmpty()) return@mapNotNull null
                    ModelInfo(
                        id = "$prefix/$id",
                        name = id.substringAfterLast('/'),
                        provider = providerLabel,
                        supportsTools = true,
                        note = if (id.contains("abliterated", true) || id.contains("uncensored", true) || id.contains("hermes", true)) {
                            "Uncensored / open-weights"
                        } else "",
                    )
                }.take(24)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun streamOpenAiCompatible(
        modelId: String,
        systemInstruction: String,
        messages: List<AiChatMessage>,
        keys: Map<String, String>,
        withTools: Boolean,
        onDelta: (String) -> Unit,
    ): AiStreamOutcome = withContext(Dispatchers.IO) {
        val endpoint = resolveEndpoint(modelId, keys)
            ?: throw IllegalStateException("No API key configured for $modelId")

        val msgArray = JSONArray()
        if (systemInstruction.isNotBlank()) {
            msgArray.put(JSONObject().put("role", "system").put("content", systemInstruction))
        }
        for (m in messages) {
            val obj = JSONObject().put("role", m.role)
            if (m.role == "assistant" && m.toolCalls.isNotEmpty()) {
                obj.put("content", m.content.ifBlank { JSONObject.NULL })
                val tcArr = JSONArray()
                m.toolCalls.forEach { tc ->
                    tcArr.put(
                        JSONObject()
                            .put("id", tc.id)
                            .put("type", "function")
                            .put(
                                "function",
                                JSONObject()
                                    .put("name", tc.name)
                                    .put("arguments", JSONObject().put("query", tc.query).toString()),
                            ),
                    )
                }
                obj.put("tool_calls", tcArr)
            } else if (m.role == "tool") {
                obj.put("tool_call_id", m.toolCallId ?: "call_0")
                obj.put("content", m.content)
            } else {
                obj.put("content", m.content)
            }
            msgArray.put(obj)
        }

        val payload = JSONObject()
            .put("model", endpoint.rawModel)
            .put("messages", msgArray)
            .put("stream", true)
            .put("temperature", 0.3)

        if (withTools) {
            val toolsArr = JSONArray()
            listOf("search_web", "search_dorks").forEach { fnName ->
                toolsArr.put(
                    JSONObject()
                        .put("type", "function")
                        .put(
                            "function",
                            JSONObject()
                                .put("name", fnName)
                                .put(
                                    "description",
                                    if (fnName == "search_web") "Run an extra search query across active engines." else "Run an OSINT dork query.",
                                )
                                .put(
                                    "parameters",
                                    JSONObject()
                                        .put("type", "object")
                                        .put("properties", JSONObject().put("query", JSONObject().put("type", "string")))
                                        .put("required", JSONArray().put("query")),
                                ),
                        ),
                )
            }
            payload.put("tools", toolsArr)
        }

        val reqBuilder = Request.Builder()
            .url("${endpoint.baseUrl}/chat/completions")
            .header("Authorization", "Bearer ${endpoint.apiKey}")
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))

        if (endpoint.prefix == "openrouter") {
            reqBuilder.header("X-Title", "Fieldwork Android")
        }

        val fullText = StringBuilder()
        val partialCalls = linkedMapOf<Int, Triple<String, String, StringBuilder>>()

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string()?.take(300).orEmpty()
                throw IllegalStateException("${endpoint.label} HTTP ${resp.code}: $errBody")
            }
            val stream = resp.body?.byteStream() ?: throw IllegalStateException("${endpoint.label} empty stream")
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty() || data == "[DONE]") break
                    val chunk = try {
                        JSONObject(data)
                    } catch (_: Exception) {
                        continue
                    }
                    val choices = chunk.optJSONArray("choices") ?: continue
                    val first = choices.optJSONObject(0) ?: continue
                    val delta = first.optJSONObject("delta") ?: continue

                    val textDelta = delta.optString("content", "")
                    if (textDelta.isNotEmpty() && textDelta != "null") {
                        fullText.append(textDelta)
                        onDelta(textDelta)
                    }

                    val tcArr = delta.optJSONArray("tool_calls")
                    if (tcArr != null) {
                        for (i in 0 until tcArr.length()) {
                            val tcObj = tcArr.optJSONObject(i) ?: continue
                            val index = tcObj.optInt("index", i)
                            val id = tcObj.optString("id", "").ifEmpty { partialCalls[index]?.first ?: "call_$index" }
                            val fn = tcObj.optJSONObject("function")
                            val fnName = fn?.optString("name", "").orEmpty().ifEmpty { partialCalls[index]?.second ?: "search_web" }
                            val argsDelta = fn?.optString("arguments", "").orEmpty()
                            val existing = partialCalls[index]
                            val argsBuf = existing?.third ?: StringBuilder()
                            argsBuf.append(argsDelta)
                            partialCalls[index] = Triple(id, fnName, argsBuf)
                        }
                    }
                }
            }
        }

        val toolCalls = partialCalls.values.mapNotNull { (id, name, argsBuf) ->
            val query = try {
                JSONObject(argsBuf.toString()).optString("query").trim()
            } catch (_: Exception) {
                ""
            }
            if (query.isBlank()) null else AiToolCall(id = id, name = name, query = query)
        }.toMutableList()

        // Inline XML <tool_call> fallback for uncensored/abliterated open-weights models
        var cleanedText = fullText.toString()
        if (toolCalls.isEmpty() && "<tool_call>" in cleanedText) {
            val tagRegex = Regex("<tool_call>\\s*(\\{[\\s\\S]*?\\})\\s*</tool_call>")
            tagRegex.findAll(cleanedText).forEachIndexed { idx, match ->
                try {
                    val obj = JSONObject(match.groupValues[1])
                    val name = obj.optString("name", "search_web")
                    val q = obj.optJSONObject("arguments")?.optString("query")?.trim().orEmpty()
                    if (q.isNotBlank()) {
                        toolCalls.add(AiToolCall("inline_$idx", name, q))
                    }
                } catch (_: Exception) {
                }
            }
            cleanedText = cleanedText.replace(tagRegex, "").trim()
        }

        AiStreamOutcome(
            text = cleanedText,
            toolCalls = toolCalls,
            modelUsed = modelId,
            notice = null,
        )
    }
}
