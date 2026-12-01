package com.example.data

import android.content.Context
import com.example.R
import com.example.model.AppConfig
import com.example.model.ChatMessage
import com.example.model.Conversation
import com.example.model.SavedImage
import com.example.model.SystemLog
import com.example.model.UserProfile
import com.example.util.OperationType
import com.example.util.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    companion object {
        const val BOOTSTRAP_ADMIN_EMAIL = "prabinkumarmahato800@gmail.com"
    }

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun todayString(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun isBootstrapAdmin(user: FirebaseUser?): Boolean {
        val email = user?.email ?: return false
        return user.isEmailVerified && email.equals(BOOTSTRAP_ADMIN_EMAIL, ignoreCase = false)
    }

    suspend fun ensureUserProfileAndConfig(firebaseUser: FirebaseUser): Result<Unit> {
        val uid = firebaseUser.uid
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            val today = todayString()
            val adminFlag = isBootstrapAdmin(firebaseUser)

            if (!snap.exists()) {
                val displayName = (firebaseUser.displayName?.takeIf { it.isNotBlank() } ?: "SmartAI User").take(120)
                val email = (firebaseUser.email?.takeIf { it.isNotBlank() } ?: "$uid@users.smartai").take(200)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName,
                    "email" to email,
                    "photoUrl" to firebaseUser.photoUrl?.toString()?.take(1024),
                    "role" to if (adminFlag) "admin" else "user",
                    "plan" to if (adminFlag) "premium" else "free",
                    "status" to "active",
                    "preferredLanguage" to "auto",
                    "preferredVoice" to "Female",
                    "dailyUsageCount" to 0L,
                    "lastActiveDate" to today,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.set(payload).await()
            } else {
                val existingDate = snap.getString("lastActiveDate")
                if (existingDate != today) {
                    docRef.update(
                        mapOf(
                            "dailyUsageCount" to 0L,
                            "lastActiveDate" to today,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            if (adminFlag) {
                val configRef = db.collection("app_config").document("global")
                val configSnap = configRef.get().await()
                if (!configSnap.exists()) {
                    val defaultConfig = mapOf(
                        "maintenanceMode" to false,
                        "chatEnabled" to true,
                        "voiceEnabled" to true,
                        "imageGenEnabled" to true,
                        "mathSolverEnabled" to true,
                        "searchGroundingEnabled" to true,
                        "highThinkingEnabled" to true,
                        "defaultChatModel" to "gemini-4-hydrogen",
                        "defaultImageModel" to "gemini-nano-banana-2.1",
                        "freeDailyLimit" to 50L,
                        "premiumDailyLimit" to 1000L,
                        "announcementTitle" to "Welcome to SmartAI Assistant",
                        "announcementBody" to "Talk, Create, Learn & Solve in Nepali and English.",
                        "announcementActive" to false,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    configRef.set(defaultConfig).await()
                }
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        if (userId.isBlank() || auth.currentUser?.uid != userId) {
            emit(null)
            return@flow
        }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeAppConfig(): Flow<AppConfig> = flow {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            emit(AppConfig())
            return@flow
        }
        val path = "app_config/global"
        emitAll(
            db.collection("app_config").document("global")
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(AppConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?: AppConfig()
                    } else {
                        AppConfig()
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (firestoreError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        // Gracefully fall back to default client config if global config is unreadable
                        emit(AppConfig())
                    } else {
                        val exceptionToLog = firestoreError ?: (error as? Exception)
                        if (exceptionToLog != null && auth.currentUser != null) {
                            handleFirestoreError(exceptionToLog, OperationType.GET, path)
                        }
                        throw error
                    }
                }
        )
    }

    suspend fun updateUserPreferences(
        userId: String,
        preferredLanguage: String,
        preferredVoice: String
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user preference update denied." }
            db.collection("users").document(uid).update(
                mapOf(
                    "preferredLanguage" to preferredLanguage,
                    "preferredVoice" to preferredVoice,
                    "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun incrementDailyUsage(userId: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid).update(
                mapOf(
                    "dailyUsageCount" to FieldValue.increment(1L),
                    "lastActiveDate" to todayString(),
                    "updatedAt" to FieldValue.serverTimestamp()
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

    fun observeConversations(userId: String): Flow<List<Conversation>> = flow {
        if (userId.isBlank() || auth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/conversations"
        emitAll(
            db.collection("users").document(userId).collection("conversations")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createConversation(
        title: String,
        mode: String,
        language: String
    ): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/conversations"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("conversations").document()
            path = docRef.path
            val safeTitle = title.trim().ifBlank { "New Chat" }.take(200)
            val payload = mapOf(
                "userId" to uid,
                "title" to safeTitle,
                "mode" to mode,
                "language" to language,
                "lastMessagePreview" to "",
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

    suspend fun updateConversationMeta(
        conversationId: String,
        title: String? = null,
        preview: String? = null,
        incrementMessageCountBy: Long = 0L
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/conversations/$conversationId"
        return try {
            val uid = requireUserId()
            require(conversationId.isNotBlank())
            val docRef = db.collection("users").document(uid)
                .collection("conversations").document(conversationId)
            path = docRef.path
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (title != null) updates["title"] = title.trim().ifBlank { "New Chat" }.take(200)
            if (preview != null) updates["lastMessagePreview"] = preview.take(500)
            if (incrementMessageCountBy > 0L) {
                updates["messageCount"] = FieldValue.increment(incrementMessageCountBy)
            }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteConversation(conversationId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/conversations/$conversationId"
        return try {
            val uid = requireUserId()
            val convRef = db.collection("users").document(uid)
                .collection("conversations").document(conversationId)
            path = convRef.path
            val msgs = convRef.collection("messages").get().await()
            for (doc in msgs.documents) {
                doc.reference.delete().await()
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

    fun observeMessages(userId: String, conversationId: String): Flow<List<ChatMessage>> = flow {
        if (userId.isBlank() || conversationId.isBlank() || auth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/conversations/$conversationId/messages"
        emitAll(
            db.collection("users").document(userId)
                .collection("conversations").document(conversationId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addMessage(
        conversationId: String,
        role: String,
        text: String,
        hasImage: Boolean = false,
        thoughtSummary: String? = null,
        modelUsed: String? = null,
        searchSources: List<String>? = null
    ): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/conversations/$conversationId/messages"
        return try {
            val uid = requireUserId()
            val msgRef = db.collection("users").document(uid)
                .collection("conversations").document(conversationId)
                .collection("messages").document()
            path = msgRef.path
            val payload = mapOf(
                "userId" to uid,
                "role" to role,
                "text" to text.take(40000),
                "hasImage" to hasImage,
                "rating" to 0L,
                "thoughtSummary" to thoughtSummary?.take(20000),
                "modelUsed" to modelUsed?.take(80),
                "searchSources" to searchSources?.take(10),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            msgRef.set(payload).await()
            Result.success(msgRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateMessage(
        conversationId: String,
        messageId: String,
        text: String? = null,
        rating: Long? = null,
        thoughtSummary: String? = null,
        modelUsed: String? = null,
        searchSources: List<String>? = null
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/conversations/$conversationId/messages/$messageId"
        return try {
            val uid = requireUserId()
            val msgRef = db.collection("users").document(uid)
                .collection("conversations").document(conversationId)
                .collection("messages").document(messageId)
            path = msgRef.path
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (text != null) updates["text"] = text.take(40000)
            if (rating != null) updates["rating"] = rating.coerceIn(-1L, 1L)
            if (thoughtSummary != null) updates["thoughtSummary"] = thoughtSummary.take(20000)
            if (modelUsed != null) updates["modelUsed"] = modelUsed.take(80)
            if (searchSources != null) updates["searchSources"] = searchSources.take(10)
            msgRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeSavedImages(userId: String): Flow<List<SavedImage>> = flow {
        if (userId.isBlank() || auth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/generated_images"
        emitAll(
            db.collection("users").document(userId).collection("generated_images")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(SavedImage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveGeneratedImage(
        prompt: String,
        style: String,
        quality: String,
        aspectRatio: String,
        modelUsed: String,
        localPath: String,
        thumbnailBase64: String?
    ): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/generated_images"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
                .collection("generated_images").document()
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "prompt" to prompt.trim().ifBlank { "AI Image" }.take(2000),
                "style" to style.take(60),
                "quality" to quality.take(40),
                "aspectRatio" to aspectRatio.take(20),
                "modelUsed" to modelUsed.take(80),
                "localPath" to localPath.take(512),
                "thumbnailBase64" to thumbnailBase64?.take(350000),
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

    suspend fun deleteSavedImage(imageId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/generated_images/$imageId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
                .collection("generated_images").document(imageId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun logSystemEvent(
        category: String,
        message: String,
        rating: Long = 0L,
        screen: String? = null
    ): Result<Unit> {
        var path = "error_logs"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("error_logs").document()
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "category" to category,
                "message" to message.trim().ifBlank { "Event" }.take(4000),
                "rating" to rating.coerceIn(0L, 5L),
                "screen" to screen?.take(100),
                "createdAt" to FieldValue.serverTimestamp()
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

    suspend fun deleteUserAccountData(userId: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val userRef = db.collection("users").document(uid)
            val convs = userRef.collection("conversations").get().await()
            for (conv in convs.documents) {
                val msgs = conv.reference.collection("messages").get().await()
                for (m in msgs.documents) m.reference.delete().await()
                conv.reference.delete().await()
            }
            val imgs = userRef.collection("generated_images").get().await()
            for (img in imgs.documents) img.reference.delete().await()
            userRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- ADMIN OPERATIONS ---

    fun observeAllUsers(): Flow<List<UserProfile>> = flow {
        val path = "users"
        emitAll(
            db.collection("users")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeErrorLogs(): Flow<List<SystemLog>> = flow {
        val path = "error_logs"
        emitAll(
            db.collection("error_logs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(100)
                .snapshots()
                .map { snap ->
                    snap.toObjects(SystemLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun updateUserAdmin(
        targetUserId: String,
        status: String,
        plan: String,
        role: String
    ): Result<Unit> {
        val path = "users/$targetUserId"
        return try {
            requireUserId()
            db.collection("users").document(targetUserId).update(
                mapOf(
                    "status" to status,
                    "plan" to plan,
                    "role" to role,
                    "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun updateAppConfig(config: AppConfig): Result<Unit> {
        val path = "app_config/global"
        return try {
            requireUserId()
            val payload = mapOf(
                "maintenanceMode" to config.maintenanceMode,
                "chatEnabled" to config.chatEnabled,
                "voiceEnabled" to config.voiceEnabled,
                "imageGenEnabled" to config.imageGenEnabled,
                "mathSolverEnabled" to config.mathSolverEnabled,
                "searchGroundingEnabled" to config.searchGroundingEnabled,
                "highThinkingEnabled" to config.highThinkingEnabled,
                "defaultChatModel" to config.defaultChatModel.take(80),
                "defaultImageModel" to config.defaultImageModel.take(80),
                "freeDailyLimit" to config.freeDailyLimit.coerceIn(1L, 10000L),
                "premiumDailyLimit" to config.premiumDailyLimit.coerceIn(1L, 100000L),
                "announcementTitle" to config.announcementTitle.take(150),
                "announcementBody" to config.announcementBody.take(1000),
                "announcementActive" to config.announcementActive,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("app_config").document("global").set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }
}
