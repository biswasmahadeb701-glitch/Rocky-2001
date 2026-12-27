package com.example.firebase

import android.content.Context
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Authenticated Firestore repository bound to the provisioned named database.
 * Authentication is strictly handled in the UI layer via Jetpack Credential Manager.
 */
class FirestoreCloudRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(FirebaseClientProvider.firestore(context))

    private val auth get() = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    /**
     * Ensures `users/{uid}` exists with `role = "user"` for regular clients.
     * Never escalates or overwrites an existing role.
     */
    suspend fun ensureUserDocument(displayName: String, email: String): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                val payload = mapOf(
                    "role" to "user",
                    "display_name" to displayName.trim().take(80),
                    "email" to email.trim().take(120),
                    "updated_at" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "display_name" to displayName.trim().take(80),
                        "email" to email.trim().take(120),
                        "updated_at" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Public read-only stream for website maintenance status (strictly non-sensitive fields).
     */
    fun observePublicWebsiteStatus(): Flow<FirestorePublicWebsiteStatus?> {
        val path = "public_website_status/current"
        return db.document(path)
            .snapshots()
            .map { snap ->
                snap.toObject(
                    FirestorePublicWebsiteStatus::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val toLog = firestoreError ?: (error as? Exception)
                if (toLog != null) {
                    handleFirestoreError(toLog, OperationType.GET, path)
                }
                throw error
            }
    }

    /**
     * Authenticated stream for remote app config (`app_config/remote`).
     */
    fun observeRemoteAppConfig(): Flow<FirestoreAppConfig?> = flow {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            emit(null)
            return@flow
        }
        val path = "app_config/remote"
        emitAll(
            db.document(path)
                .snapshots()
                .map { snap ->
                    snap.toObject(
                        FirestoreAppConfig::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    /**
     * Writes the authenticated user's Business Profile strictly matching `firestore.rules`.
     */
    suspend fun syncBusinessProfile(
        gstHolderName: String,
        gstNumber: String,
        configVersion: Long = 1L
    ): Result<Unit> {
        var docPath = "business_profiles/unauthenticated"
        return try {
            val uid = requireUserId()
            val cleanedName = gstHolderName.trim()
            val cleanedGst = gstNumber.trim().uppercase()
            require(cleanedName.length in 2..80) { "Business holder name must be 2–80 characters." }
            val gstStatus = if (cleanedGst.isEmpty()) "Pending / No GST" else "Active"
            val docRef = db.collection("business_profiles").document(uid)
            docPath = docRef.path
            val payload = mapOf(
                "user_id" to uid,
                "gst_holder_name" to cleanedName,
                "gst_number" to cleanedGst,
                "profile_type" to "business",
                "gst_status" to gstStatus,
                "config_version" to configVersion,
                "updated_at" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Writes the authenticated user's Student Profile strictly matching `firestore.rules`.
     */
    suspend fun syncStudentProfile(
        studentName: String,
        enrolmentId: String,
        configVersion: Long = 1L
    ): Result<Unit> {
        var docPath = "student_profiles/unauthenticated"
        return try {
            val uid = requireUserId()
            val cleanedName = studentName.trim()
            val cleanedEid = enrolmentId.trim()
            require(cleanedName.length in 2..80) { "Student name must be 2–80 characters." }
            require(cleanedEid.length in 4..32) { "Enrolment ID must be 4–32 characters." }
            val docRef = db.collection("student_profiles").document(uid)
            docPath = docRef.path
            val payload = mapOf(
                "user_id" to uid,
                "student_name" to cleanedName,
                "enrolment_id" to cleanedEid,
                "profile_type" to "student",
                "config_version" to configVersion,
                "updated_at" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Submits a refund request; backend rules reject unless BOTH global
     * `app_config/remote.feature_product_refund` and `products/{productId}.refund_enabled` are true.
     */
    suspend fun submitRefundRequest(productId: String, reason: String): Result<String> {
        var docPath = "refund_requests"
        return try {
            val uid = requireUserId()
            require(productId.isNotBlank()) { "Product ID is required." }
            val docRef = db.collection("refund_requests").document()
            docPath = docRef.path
            val payload = mapOf(
                "user_id" to uid,
                "product_id" to productId.trim(),
                "reason" to reason.trim().take(400),
                "status" to "requested",
                "updated_at" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }
}
