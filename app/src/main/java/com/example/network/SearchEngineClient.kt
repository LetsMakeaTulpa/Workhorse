package com.example.network

import com.example.domain.EngineCatalog
import com.example.domain.ProviderKeyParser
import com.example.model.EngineStatus
import com.example.model.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

data class FanOutOutcome(
    val listsByLane: Map<String, List<Source>>,
    val statuses: List<EngineStatus>,
)

class SearchEngineClient(
    httpClient: OkHttpClient = PageExtractor.defaultHttpClient().newBuilder()
        .callTimeout(10, TimeUnit.SECONDS)
        .build(),
) {
    private val keyless = KeylessSearchEngines(httpClient)
    private val keyed = KeyedSearchEngines(httpClient)

    suspend fun searchLanes(
        engines: List<String>,
        queries: List<String>,
        maxResultsPerEngine: Int,
        keys: Map<String, String>,
        onEngineUpdate: ((String, List<Source>) -> Unit)? = null,
    ): FanOutOutcome = coroutineScope {
        val listsByLane = linkedMapOf<String, List<Source>>()
        val statusesByEngine = linkedMapOf<String, EngineStatus>()

        fun noteStatus(engine: String, status: String, count: Int = 0, detail: String? = null) {
            synchronized(statusesByEngine) {
                val severity = mapOf("ok" to 0, "empty" to 1, "key_fallback" to 2, "error" to 3, "missing_key" to 4, "unknown_engine" to 4)
                val prev = statusesByEngine[engine]
                val keepPrev = prev != null && (severity[prev.status] ?: 0) > (severity[status] ?: 0)
                statusesByEngine[engine] = EngineStatus(
                    engine = engine,
                    status = if (keepPrev) prev!!.status else status,
                    results = (prev?.results ?: 0) + count,
                    detail = if (keepPrev) prev!!.detail else detail,
                )
            }
        }

        val activeQueries = queries.take(2).ifEmpty { return@coroutineScope FanOutOutcome(emptyMap(), emptyList()) }
        val jobs = mutableListOf<kotlinx.coroutines.Deferred<Unit>>()

        for (engineId in engines.distinct()) {
            val def = EngineCatalog.BY_ID[engineId]
            if (def == null) {
                noteStatus(engineId, "unknown_engine", 0, "Engine not registered")
                continue
            }
            if (def.needsSetup) {
                val required = ProviderKeyParser.KEYS_FOR_ENGINE[engineId].orEmpty()
                val missing = required.firstOrNull { base ->
                    ProviderKeyParser.providerKeyNames(keys.keys, base).isEmpty()
                }
                if (missing != null) {
                    noteStatus(engineId, "missing_key", 0, "$missing is not configured")
                    continue
                }
            }

            activeQueries.forEachIndexed { qIdx, q ->
                val laneKey = if (activeQueries.size > 1) "$engineId·q${qIdx + 1}" else engineId
                synchronized(listsByLane) {
                    listsByLane[laneKey] = emptyList()
                }
                jobs.add(
                    async {
                        try {
                            val found = if (def.needsSetup) {
                                keyed.search(engineId, q, maxResultsPerEngine, keys)
                            } else {
                                keyless.search(engineId, q, maxResultsPerEngine)
                            }
                            synchronized(listsByLane) {
                                listsByLane[laneKey] = found
                            }
                            noteStatus(engineId, if (found.isNotEmpty()) "ok" else "empty", found.size)
                            if (found.isNotEmpty()) {
                                onEngineUpdate?.invoke(engineId, found)
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            noteStatus(engineId, "error", 0, (t.message ?: "error").take(120))
                        }
                    },
                )
            }
        }

        jobs.awaitAll()
        FanOutOutcome(
            listsByLane = listsByLane.toMap(),
            statuses = statusesByEngine.values.toList(),
        )
    }
}
