package com.example.data

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.model.ActivityLog
import com.example.model.ActivityStatus
import com.example.model.ChatMessage
import com.example.model.LanguageMode
import com.example.model.MemoryCategory
import com.example.model.MemoryItem
import com.example.model.MessageRole
import com.example.model.ProposedActionStatus
import com.example.model.ThemeMode
import com.example.model.UserProfile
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

class JaniyaRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun checkUserMatches(userId: String): String {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed; refusing cross-user access." }
        return uid
    }

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = checkUserMatches(userId)
        val docRef = db.collection("users").document(uid)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    unwrapAndThrow(error, OperationType.GET, docRef.path, uid)
                }
        )
    }

    suspend fun ensureProfileExists(userId: String, displayName: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = checkUserMatches(userId)
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val safeName = displayName.trim().ifBlank { "Commander" }.take(80)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "preferredLanguage" to LanguageMode.AUTO.name,
                    "themeMode" to ThemeMode.DARK.name,
                    "voiceOutputEnabled" to true,
                    "continuousListening" to false,
                    "wakeWordEnabled" to false,
                    "speechRate" to 1.0,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfilePreferences(
        userId: String,
        preferredLanguage: LanguageMode? = null,
        themeMode: ThemeMode? = null,
        voiceOutputEnabled: Boolean? = null,
        continuousListening: Boolean? = null,
        wakeWordEnabled: Boolean? = null,
        speechRate: Double? = null,
        customInstruction: String? = null,
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = checkUserMatches(userId)
            val updates = buildMap<String, Any> {
                preferredLanguage?.let { put("preferredLanguage", it.name) }
                themeMode?.let { put("themeMode", it.name) }
                voiceOutputEnabled?.let { put("voiceOutputEnabled", it) }
                continuousListening?.let { put("continuousListening", it) }
                wakeWordEnabled?.let { put("wakeWordEnabled", it) }
                speechRate?.let { put("speechRate", it.coerceIn(0.5, 2.0)) }
                customInstruction?.let { put("customInstruction", it.trim().take(400)) }
                put("updatedAt", FieldValue.serverTimestamp())
            }
            db.collection("users").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeMessages(userId: String): Flow<List<ChatMessage>> = flow {
        val uid = checkUserMatches(userId)
        val path = "users/$uid/messages"
        emitAll(
            db.collection("users").document(uid).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limitToLast(100)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    unwrapAndThrow(error, OperationType.LIST, path, uid)
                }
        )
    }

    suspend fun addMessage(
        userId: String,
        role: MessageRole,
        text: String,
        languageTag: LanguageMode,
        hasAttachment: Boolean = false,
        attachmentLabel: String? = null,
        proposedActionType: String? = null,
        proposedActionPayload: String? = null,
        proposedActionLabel: String? = null,
        proposedActionStatus: ProposedActionStatus? = null,
    ): Result<String> {
        val path = "users/$userId/messages"
        return try {
            val uid = checkUserMatches(userId)
            val trimmed = text.trim().take(12000)
            require(trimmed.isNotEmpty()) { "Message text cannot be empty." }
            val docRef = db.collection("users").document(uid).collection("messages").document()
            val payload = mapOf(
                "userId" to uid,
                "role" to role.name,
                "text" to trimmed,
                "languageTag" to languageTag.name,
                "hasAttachment" to hasAttachment,
                "attachmentLabel" to attachmentLabel?.trim()?.take(120)?.takeIf { it.isNotEmpty() },
                "proposedActionType" to proposedActionType?.trim()?.take(60)?.takeIf { it.isNotEmpty() },
                "proposedActionPayload" to proposedActionPayload?.trim()?.take(1000)?.takeIf { it.isNotEmpty() },
                "proposedActionLabel" to proposedActionLabel?.trim()?.take(160)?.takeIf { it.isNotEmpty() },
                "proposedActionStatus" to proposedActionStatus?.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null } as Map<String, Any>
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateMessageActionStatus(
        userId: String,
        messageId: String,
        status: ProposedActionStatus,
    ): Result<Unit> {
        val path = "users/$userId/messages/$messageId"
        return try {
            val uid = checkUserMatches(userId)
            require(messageId.isNotBlank()) { "Message ID required." }
            db.collection("users").document(uid)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "proposedActionStatus" to status.name,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun clearMessages(userId: String): Result<Unit> {
        val path = "users/$userId/messages"
        return try {
            val uid = checkUserMatches(userId)
            val colRef = db.collection("users").document(uid).collection("messages")
            val docs = colRef.get().await().documents
            docs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeMemories(userId: String): Flow<List<MemoryItem>> = flow {
        val uid = checkUserMatches(userId)
        val path = "users/$uid/memories"
        emitAll(
            db.collection("users").document(uid).collection("memories")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        MemoryItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    unwrapAndThrow(error, OperationType.LIST, path, uid)
                }
        )
    }

    suspend fun addMemory(
        userId: String,
        title: String,
        content: String,
        category: MemoryCategory,
        pinned: Boolean = false,
    ): Result<String> {
        val path = "users/$userId/memories"
        return try {
            val uid = checkUserMatches(userId)
            val cleanTitle = title.trim().take(120)
            val cleanContent = content.trim().take(2000)
            require(cleanTitle.isNotEmpty()) { "Memory title is required." }
            require(cleanContent.isNotEmpty()) { "Memory content is required." }

            val docRef = db.collection("users").document(uid).collection("memories").document()
            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "content" to cleanContent,
                "category" to category.name,
                "pinned" to pinned,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateMemory(
        userId: String,
        memoryId: String,
        title: String,
        content: String,
        category: MemoryCategory,
        pinned: Boolean,
    ): Result<Unit> {
        val path = "users/$userId/memories/$memoryId"
        return try {
            val uid = checkUserMatches(userId)
            val cleanTitle = title.trim().take(120)
            val cleanContent = content.trim().take(2000)
            require(memoryId.isNotBlank() && cleanTitle.isNotEmpty() && cleanContent.isNotEmpty())
            db.collection("users").document(uid)
                .collection("memories").document(memoryId)
                .update(
                    mapOf(
                        "title" to cleanTitle,
                        "content" to cleanContent,
                        "category" to category.name,
                        "pinned" to pinned,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleMemoryPin(userId: String, memoryId: String, pinned: Boolean): Result<Unit> {
        val path = "users/$userId/memories/$memoryId"
        return try {
            val uid = checkUserMatches(userId)
            require(memoryId.isNotBlank())
            db.collection("users").document(uid)
                .collection("memories").document(memoryId)
                .update(
                    mapOf(
                        "pinned" to pinned,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMemory(userId: String, memoryId: String): Result<Unit> {
        val path = "users/$userId/memories/$memoryId"
        return try {
            val uid = checkUserMatches(userId)
            require(memoryId.isNotBlank())
            db.collection("users").document(uid)
                .collection("memories").document(memoryId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeActivityLogs(userId: String): Flow<List<ActivityLog>> = flow {
        val uid = checkUserMatches(userId)
        val path = "users/$uid/activity_logs"
        emitAll(
            db.collection("users").document(uid).collection("activity_logs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(60)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ActivityLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    unwrapAndThrow(error, OperationType.LIST, path, uid)
                }
        )
    }

    suspend fun logActivity(
        userId: String,
        actionType: String,
        summary: String,
        status: ActivityStatus,
        detail: String? = null,
    ): Result<Unit> {
        val path = "users/$userId/activity_logs"
        return try {
            val uid = checkUserMatches(userId)
            val docRef = db.collection("users").document(uid).collection("activity_logs").document()
            val payload = mapOf(
                "userId" to uid,
                "actionType" to actionType.trim().ifBlank { "ACTION" }.take(60),
                "summary" to summary.trim().ifBlank { "Action recorded" }.take(300),
                "status" to status.name,
                "detail" to detail?.trim()?.take(500)?.takeIf { it.isNotEmpty() },
                "createdAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null } as Map<String, Any>
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun clearActivityLogs(userId: String): Result<Unit> {
        val path = "users/$userId/activity_logs"
        return try {
            val uid = checkUserMatches(userId)
            val docs = db.collection("users").document(uid).collection("activity_logs").get().await().documents
            docs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun unwrapAndThrow(
        error: Throwable,
        operationType: OperationType,
        path: String,
        expectedUid: String,
    ): Nothing {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
        throw error
    }
}
