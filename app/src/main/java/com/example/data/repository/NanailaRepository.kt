package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.ChatConversation
import com.example.data.model.ChatMessage
import com.example.data.model.PersonalMemory
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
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

interface NanailaDataRepository {
    fun observeUserProfile(userId: String): Flow<UserProfile?>
    fun observeMemories(userId: String): Flow<List<PersonalMemory>>
    fun observeConversations(userId: String): Flow<List<ChatConversation>>
    fun observeMessages(userId: String, conversationId: String): Flow<List<ChatMessage>>
    suspend fun ensureUserProfile(userId: String, displayName: String): Result<Unit>
    suspend fun updateMemoryPermission(userId: String, enabled: Boolean): Result<Unit>
    suspend fun updateAutoSpeak(userId: String, enabled: Boolean): Result<Unit>
    suspend fun updatePreferredLanguage(userId: String, language: String): Result<Unit>
    suspend fun addMemory(userId: String, content: String, category: String, source: String): Result<String>
    suspend fun deleteMemory(userId: String, memoryId: String): Result<Unit>
    suspend fun createConversation(userId: String, title: String, languageHint: String): Result<String>
    suspend fun updateConversationMeta(
        userId: String,
        conversationId: String,
        title: String?,
        lastMessagePreview: String,
        languageHint: String,
        messageCount: Long
    ): Result<Unit>
    suspend fun deleteConversation(userId: String, conversationId: String): Result<Unit>
    suspend fun saveMessage(
        userId: String,
        conversationId: String,
        role: String,
        text: String,
        status: String,
        errorMessage: String? = null
    ): Result<String>
    suspend fun updateMessage(
        userId: String,
        conversationId: String,
        messageId: String,
        text: String,
        status: String,
        errorMessage: String? = null
    ): Result<Unit>
    suspend fun deleteAllUserData(userId: String): Result<Unit>
}

class FirestoreNanailaRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : NanailaDataRepository {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireSignedInUserId(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing data.")
        check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user operation." }
        return uid
    }

    private fun <T> Flow<T>.handleSnapshotError(
        userId: String,
        operationType: OperationType,
        path: String
    ): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == userId) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
        throw error
    }

    override fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireSignedInUserId(userId)
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .handleSnapshotError(uid, OperationType.GET, path)
        )
    }

    override fun observeMemories(userId: String): Flow<List<PersonalMemory>> = flow {
        val uid = requireSignedInUserId(userId)
        val path = "users/$uid/memories"
        emitAll(
            db.collection("users").document(uid).collection("memories")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PersonalMemory::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleSnapshotError(uid, OperationType.LIST, path)
        )
    }

    override fun observeConversations(userId: String): Flow<List<ChatConversation>> = flow {
        val uid = requireSignedInUserId(userId)
        val path = "users/$uid/conversations"
        emitAll(
            db.collection("users").document(uid).collection("conversations")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatConversation::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleSnapshotError(uid, OperationType.LIST, path)
        )
    }

    override fun observeMessages(userId: String, conversationId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireSignedInUserId(userId)
        require(conversationId.isNotBlank()) { "Conversation ID must not be blank" }
        val path = "users/$uid/conversations/$conversationId/messages"
        emitAll(
            db.collection("users").document(uid)
                .collection("conversations").document(conversationId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleSnapshotError(uid, OperationType.LIST, path)
        )
    }

    override suspend fun ensureUserProfile(userId: String, displayName: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireSignedInUserId(userId)
            val docRef = db.collection("users").document(uid)
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                val safeName = displayName.trim().ifBlank { "Explorer" }.take(100)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "memoryEnabled" to false,
                    "autoSpeakResponses" to false,
                    "preferredLanguage" to "auto",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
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

    override suspend fun updateMemoryPermission(userId: String, enabled: Boolean): Result<Unit> =
        updateUserFields(userId, mapOf("memoryEnabled" to enabled))

    override suspend fun updateAutoSpeak(userId: String, enabled: Boolean): Result<Unit> =
        updateUserFields(userId, mapOf("autoSpeakResponses" to enabled))

    override suspend fun updatePreferredLanguage(userId: String, language: String): Result<Unit> {
        val safeLang = if (language in setOf("auto", "bn", "en")) language else "auto"
        return updateUserFields(userId, mapOf("preferredLanguage" to safeLang))
    }

    private suspend fun updateUserFields(userId: String, fields: Map<String, Any>): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireSignedInUserId(userId)
            val docRef = db.collection("users").document(uid)
            val payload = fields + ("updatedAt" to FieldValue.serverTimestamp())
            docRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun addMemory(
        userId: String,
        content: String,
        category: String,
        source: String
    ): Result<String> {
        var path = "users/$userId/memories"
        return try {
            val uid = requireSignedInUserId(userId)
            val trimmed = content.trim().take(500)
            require(trimmed.isNotEmpty()) { "Memory content cannot be empty" }
            val safeCategory = if (category in setOf("preference", "fact", "goal", "context")) category else "context"
            val safeSource = if (source in setOf("auto", "manual")) source else "manual"
            val docRef = db.collection("users").document(uid).collection("memories").document()
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "content" to trimmed,
                "category" to safeCategory,
                "source" to safeSource,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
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

    override suspend fun deleteMemory(userId: String, memoryId: String): Result<Unit> {
        val path = "users/$userId/memories/$memoryId"
        return try {
            val uid = requireSignedInUserId(userId)
            require(memoryId.isNotBlank()) { "Memory ID cannot be blank" }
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

    override suspend fun createConversation(
        userId: String,
        title: String,
        languageHint: String
    ): Result<String> {
        var path = "users/$userId/conversations"
        return try {
            val uid = requireSignedInUserId(userId)
            val docRef = db.collection("users").document(uid).collection("conversations").document()
            path = docRef.path
            val safeTitle = title.trim().ifEmpty { "New Conversation" }.take(120)
            val safeLang = if (languageHint in setOf("en", "bn", "mixed")) languageHint else "en"
            val payload = mapOf(
                "userId" to uid,
                "title" to safeTitle,
                "lastMessagePreview" to "",
                "languageHint" to safeLang,
                "messageCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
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

    override suspend fun updateConversationMeta(
        userId: String,
        conversationId: String,
        title: String?,
        lastMessagePreview: String,
        languageHint: String,
        messageCount: Long
    ): Result<Unit> {
        val path = "users/$userId/conversations/$conversationId"
        return try {
            val uid = requireSignedInUserId(userId)
            require(conversationId.isNotBlank()) { "Conversation ID cannot be blank" }
            val safeLang = if (languageHint in setOf("en", "bn", "mixed")) languageHint else "en"
            val updates = mutableMapOf<String, Any>(
                "lastMessagePreview" to lastMessagePreview.trim().take(240),
                "languageHint" to safeLang,
                "messageCount" to messageCount.coerceAtLeast(0L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!title.isNullOrBlank()) {
                updates["title"] = title.trim().take(120)
            }
            db.collection("users").document(uid)
                .collection("conversations").document(conversationId)
                .update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteConversation(userId: String, conversationId: String): Result<Unit> {
        val path = "users/$userId/conversations/$conversationId"
        return try {
            val uid = requireSignedInUserId(userId)
            require(conversationId.isNotBlank()) { "Conversation ID cannot be blank" }
            val convRef = db.collection("users").document(uid)
                .collection("conversations").document(conversationId)
            val messages = convRef.collection("messages").get().await()
            for (chunk in messages.documents.chunked(400)) {
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            convRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    override suspend fun saveMessage(
        userId: String,
        conversationId: String,
        role: String,
        text: String,
        status: String,
        errorMessage: String?
    ): Result<String> {
        var path = "users/$userId/conversations/$conversationId/messages"
        return try {
            val uid = requireSignedInUserId(userId)
            require(conversationId.isNotBlank()) { "Conversation ID cannot be blank" }
            val safeRole = if (role in setOf("user", "model")) role else "user"
            val safeStatus = if (status in setOf("completed", "error", "stopped")) status else "completed"
            val safeText = text.ifEmpty { " " }.take(20000)
            val docRef = db.collection("users").document(uid)
                .collection("conversations").document(conversationId)
                .collection("messages").document()
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "conversationId" to conversationId,
                "role" to safeRole,
                "text" to safeText,
                "status" to safeStatus,
                "errorMessage" to errorMessage?.trim()?.take(500),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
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

    override suspend fun updateMessage(
        userId: String,
        conversationId: String,
        messageId: String,
        text: String,
        status: String,
        errorMessage: String?
    ): Result<Unit> {
        val path = "users/$userId/conversations/$conversationId/messages/$messageId"
        return try {
            val uid = requireSignedInUserId(userId)
            require(conversationId.isNotBlank() && messageId.isNotBlank()) { "IDs cannot be blank" }
            val safeStatus = if (status in setOf("completed", "error", "stopped")) status else "completed"
            val safeText = text.ifEmpty { " " }.take(20000)
            val updates = mutableMapOf<String, Any>(
                "text" to safeText,
                "status" to safeStatus,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (errorMessage != null) {
                updates["errorMessage"] = errorMessage.trim().take(500)
            } else {
                updates["errorMessage"] = FieldValue.delete()
            }
            db.collection("users").document(uid)
                .collection("conversations").document(conversationId)
                .collection("messages").document(messageId)
                .update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteAllUserData(userId: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireSignedInUserId(userId)
            val userRef = db.collection("users").document(uid)

            // 1. Delete all personal memories
            val memories = userRef.collection("memories").get().await()
            for (chunk in memories.documents.chunked(400)) {
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            // 2. Delete all messages in each conversation, then each conversation
            val conversations = userRef.collection("conversations").get().await()
            for (convDoc in conversations.documents) {
                val messages = convDoc.reference.collection("messages").get().await()
                for (chunk in messages.documents.chunked(400)) {
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
                convDoc.reference.delete().await()
            }

            // 3. Delete user profile document
            userRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
