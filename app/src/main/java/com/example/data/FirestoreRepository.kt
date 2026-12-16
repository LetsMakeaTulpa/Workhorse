package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.example.model.ActivityLog
import com.example.model.Conversation
import com.example.model.EngineKeyDoc
import com.example.model.Finding
import com.example.model.LaneYield
import com.example.model.Message
import com.example.model.SearchRun
import com.example.model.Source
import com.example.model.SourceRecord
import com.example.model.ToolSearchYield
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun handleFirestoreError(exception: Throwable, operationType: OperationType, path: String?): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val auth = FirebaseAuth.getInstance()
    val currentUser = auth.currentUser

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

class FirestoreRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id),
        ),
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    private fun <T> Flow<T>.guardFirestoreErrors(uid: String, operation: OperationType, path: String): Flow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val toLog = firestoreError ?: (error as? Exception)
            if (toLog != null && auth.currentUser?.uid == uid) {
                handleFirestoreError(toLog, operation, path)
            }
            throw error
        }

    fun observeConversations(): Flow<List<Conversation>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/conversations"
        emitAll(
            userDoc(uid).collection("conversations")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap -> snap.toObjects(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .guardFirestoreErrors(uid, OperationType.LIST, path),
        )
    }

    fun observeMessages(conversationId: String): Flow<List<Message>> = flow {
        val uid = requireUserId()
        if (conversationId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/conversations/$conversationId/messages"
        emitAll(
            userDoc(uid).collection("conversations").document(conversationId).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap -> snap.toObjects(Message::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .guardFirestoreErrors(uid, OperationType.LIST, path),
        )
    }

    fun observeSources(conversationId: String): Flow<List<SourceRecord>> = flow {
        val uid = requireUserId()
        if (conversationId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/sources"
        emitAll(
            userDoc(uid).collection("sources")
                .whereEqualTo("conversationId", conversationId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(SourceRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.relevanceScore }
                }
                .guardFirestoreErrors(uid, OperationType.LIST, path),
        )
    }

    fun observeActivityLogs(conversationId: String): Flow<List<ActivityLog>> = flow {
        val uid = requireUserId()
        if (conversationId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/activity_logs"
        emitAll(
            userDoc(uid).collection("activity_logs")
                .whereEqualTo("conversationId", conversationId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ActivityLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(uid, OperationType.LIST, path),
        )
    }

    fun observeFindings(): Flow<List<Finding>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/findings"
        emitAll(
            userDoc(uid).collection("findings")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap -> snap.toObjects(Finding::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .guardFirestoreErrors(uid, OperationType.LIST, path),
        )
    }

    fun observeEngineKeys(): Flow<List<EngineKeyDoc>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/engine_keys"
        emitAll(
            userDoc(uid).collection("engine_keys")
                .snapshots()
                .map { snap -> snap.toObjects(EngineKeyDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .guardFirestoreErrors(uid, OperationType.LIST, path),
        )
    }

    suspend fun createConversation(title: String, model: String, preset: String): Result<String> {
        var path = "users/unauthenticated/conversations"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("conversations").document()
            path = ref.path
            val payload = mapOf(
                "title" to title.trim().ifEmpty { "New Investigation" }.take(200),
                "model" to model.take(120),
                "preset" to preset.take(80),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateConversation(
        conversationId: String,
        title: String,
        model: String,
        preset: String,
    ): Result<Unit> {
        var path = "users/unauthenticated/conversations/$conversationId"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("conversations").document(conversationId)
            path = ref.path
            ref.update(
                mapOf(
                    "title" to title.trim().ifEmpty { "New Investigation" }.take(200),
                    "model" to model.take(120),
                    "preset" to preset.take(80),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteConversation(conversationId: String): Result<Unit> {
        var path = "users/unauthenticated/conversations/$conversationId"
        return try {
            val uid = requireUserId()
            val convRef = userDoc(uid).collection("conversations").document(conversationId)
            path = convRef.path
            val msgSnaps = convRef.collection("messages").get().await()
            val batch = db.batch()
            msgSnaps.documents.forEach { batch.delete(it.reference) }
            batch.delete(convRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addMessage(
        conversationId: String,
        role: String,
        content: String,
        model: String? = null,
        searchEnabled: Boolean = true,
        sources: List<Source> = emptyList(),
        queriesUsed: List<String> = emptyList(),
        toolSearches: List<String> = emptyList(),
        toolSearchYields: List<ToolSearchYield> = emptyList(),
        gaps: List<String> = emptyList(),
        retryOf: String? = null,
        systemPrompt: String? = null,
    ): Result<String> {
        var path = "users/unauthenticated/conversations/$conversationId/messages"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("conversations").document(conversationId)
                .collection("messages").document()
            path = ref.path

            val payload = linkedMapOf<String, Any?>(
                "conversationId" to conversationId,
                "role" to role,
                "content" to content.take(120_000),
                "searchEnabled" to searchEnabled,
                "createdAt" to FieldValue.serverTimestamp(),
            )
            model?.takeIf { it.isNotBlank() }?.let { payload["model"] = it.take(120) }
            if (sources.isNotEmpty()) {
                payload["searchResults"] = sources.take(60).map(::sourceToMap)
            }
            if (queriesUsed.isNotEmpty()) {
                payload["queriesUsed"] = queriesUsed.take(30)
            }
            if (toolSearches.isNotEmpty()) {
                payload["toolSearches"] = toolSearches.take(15)
            }
            if (toolSearchYields.isNotEmpty()) {
                payload["toolSearchYields"] = mapOf(
                    "items" to toolSearchYields.take(15).map {
                        mapOf(
                            "query" to it.query,
                            "kind" to it.kind,
                            "returned" to it.returned,
                            "fresh" to it.fresh,
                            "offered" to it.offered,
                            "capped" to it.capped,
                        )
                    },
                )
            }
            if (gaps.isNotEmpty()) {
                payload["gaps"] = mapOf("items" to gaps.take(25))
            }
            retryOf?.takeIf { it.isNotBlank() }?.let { payload["retryOf"] = it.take(128) }
            systemPrompt?.takeIf { it.isNotBlank() }?.let { payload["systemPrompt"] = it.take(25_000) }

            ref.set(payload.filterValues { it != null }).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateMessageUsefulness(
        conversationId: String,
        messageId: String,
        useful: Boolean,
    ): Result<Unit> {
        var path = "users/unauthenticated/conversations/$conversationId/messages/$messageId"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("conversations").document(conversationId)
                .collection("messages").document(messageId)
            path = ref.path
            ref.update(mapOf("useful" to useful)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveSources(
        conversationId: String,
        messageId: String?,
        originalQuery: String,
        sources: List<Source>,
    ): Result<Unit> {
        var path = "users/unauthenticated/sources"
        return try {
            val uid = requireUserId()
            val col = userDoc(uid).collection("sources")
            path = col.path
            val batch = db.batch()
            sources.take(40).forEach { src ->
                val ref = col.document()
                val payload = linkedMapOf<String, Any?>(
                    "conversationId" to conversationId,
                    "title" to src.title.take(500),
                    "url" to src.url.take(2048),
                    "provider" to src.sourceEngine.take(80),
                    "originalQuery" to originalQuery.take(1000),
                    "relevanceScore" to src.relevanceScore,
                    "citationId" to (src.citationId ?: "").take(24),
                    "publicationDate" to (src.published ?: "").take(40),
                    "snippet" to src.snippet.take(2000),
                    "extractionStatus" to if (!src.content.isNullOrBlank()) "extracted" else "pending",
                    "createdAt" to FieldValue.serverTimestamp(),
                )
                messageId?.takeIf { it.isNotBlank() }?.let { payload["messageId"] = it.take(128) }
                batch.set(ref, payload.filterValues { it != null })
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveFinding(
        conversationId: String?,
        messageId: String?,
        query: String,
        source: Source,
    ): Result<Unit> {
        var path = "users/unauthenticated/findings"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("findings").document()
            path = ref.path
            val payload = linkedMapOf<String, Any?>(
                "query" to query.take(1000),
                "title" to source.title.take(500),
                "url" to source.url.take(2048),
                "snippet" to source.snippet.take(2000),
                "sourceEngine" to source.sourceEngine.take(80),
                "status" to "saved",
                "createdAt" to FieldValue.serverTimestamp(),
            )
            conversationId?.takeIf { it.isNotBlank() }?.let { payload["conversationId"] = it.take(128) }
            messageId?.takeIf { it.isNotBlank() }?.let { payload["messageId"] = it.take(128) }
            ref.set(payload.filterValues { it != null }).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateFindingStatus(findingId: String, status: String): Result<Unit> {
        var path = "users/unauthenticated/findings/$findingId"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("findings").document(findingId)
            path = ref.path
            ref.update(mapOf("status" to status)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun logActivity(
        conversationId: String,
        activityType: String,
        description: String,
        status: String = "completed",
        details: Map<String, Any?> = emptyMap(),
    ): Result<Unit> {
        var path = "users/unauthenticated/activity_logs"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("activity_logs").document()
            path = ref.path
            val payload = linkedMapOf<String, Any?>(
                "conversationId" to conversationId,
                "activityType" to activityType,
                "description" to description.take(1000),
                "status" to status,
                "createdAt" to FieldValue.serverTimestamp(),
            )
            if (details.isNotEmpty()) {
                payload["details"] = details
            }
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordSearchRun(
        conversationId: String,
        messageId: String?,
        query: String,
        kind: String,
        engines: List<String>,
        queries: List<String>,
        lanes: List<LaneYield>,
        lanesHash: String,
    ): Result<Unit> {
        var path = "users/unauthenticated/search_runs"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("search_runs").document()
            path = ref.path
            val payload = linkedMapOf<String, Any?>(
                "conversationId" to conversationId,
                "query" to query.take(1000),
                "kind" to if (kind == "dork") "dork" else "search",
                "engines" to engines.take(40),
                "queries" to queries.take(40),
                "lanes" to lanes.take(100).map { l ->
                    mapOf(
                        "lane" to l.lane,
                        "engine" to l.engine,
                        "returned" to l.returned,
                        "kept" to l.kept,
                        "offTopic" to l.offTopic,
                    )
                },
                "lanesHash" to lanesHash.take(64),
                "createdAt" to FieldValue.serverTimestamp(),
            )
            messageId?.takeIf { it.isNotBlank() }?.let { payload["messageId"] = it.take(128) }
            ref.set(payload.filterValues { it != null }).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertEngineKeys(keys: List<Pair<String, String>>): Result<Unit> {
        var path = "users/unauthenticated/engine_keys"
        return try {
            val uid = requireUserId()
            val col = userDoc(uid).collection("engine_keys")
            path = col.path
            for ((name, value) in keys) {
                val safeName = name.trim().uppercase()
                val safeVal = value.trim()
                if (safeName.isEmpty() || safeVal.length < 8) continue
                col.document(safeName).set(
                    mapOf(
                        "name" to safeName,
                        "secretValue" to safeVal,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteEngineKey(keyName: String): Result<Unit> {
        var path = "users/unauthenticated/engine_keys/$keyName"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("engine_keys").document(keyName)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun sourceToMap(s: Source): Map<String, Any?> {
        val map = linkedMapOf<String, Any?>(
            "title" to s.title.take(500),
            "url" to s.url.take(2048),
            "snippet" to s.snippet.take(2000),
            "sourceEngine" to s.sourceEngine.take(80),
            "engines" to s.engines.take(20),
            "relevance" to s.relevance,
            "relevanceScore" to s.relevanceScore,
            "coverageQuota" to s.coverageQuota,
            "passIndex" to s.passIndex,
        )
        s.published?.let { map["published"] = it.take(40) }
        s.citationId?.let { map["citationId"] = it.take(24) }
        s.content?.let { map["content"] = it.take(6000) }
        s.inPrompt?.let { map["inPrompt"] = it }
        s.promptChars?.let { map["promptChars"] = it }
        s.promptReason?.let { map["promptReason"] = it }
        s.firewallFlag?.let { flag ->
            map["firewallSeverity"] = flag.severity.name
            map["firewallRules"] = flag.matchedRules.take(10)
            map["firewallStripped"] = flag.strippedCount
            map["firewallSummary"] = flag.summary.take(300)
        }
        s.scoreTerms?.let { st ->
            map["scoreTerms"] = mapOf(
                "engine" to st.engine,
                "lane" to st.lane,
                "weight" to st.weight,
                "rank" to st.rank,
                "k" to st.k,
                "rankTerm" to st.rankTerm,
                "coverage" to st.coverage,
                "exponent" to st.exponent,
                "freshness" to st.freshness,
                "freshnessMultiplier" to st.freshnessMultiplier,
                "agreement" to st.agreement,
                "agreementMultiplier" to st.agreementMultiplier,
                "merged" to st.merged,
                "mergeMultiplier" to st.mergeMultiplier,
                "score" to st.score,
            )
        }
        return map.filterValues { it != null }
    }
}
