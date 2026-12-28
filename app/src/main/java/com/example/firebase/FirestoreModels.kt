package com.example.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class FirestoreUserDoc(
    @DocumentId val id: String = "",
    val role: String = "user",
    @get:PropertyName("display_name") @set:PropertyName("display_name")
    var displayName: String = "",
    val email: String = "",
    @ServerTimestamp
    @get:PropertyName("updated_at") @set:PropertyName("updated_at")
    var updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestorePublicWebsiteStatus(
    @DocumentId val id: String = "",
    val restricted: Boolean = false,
    @get:PropertyName("expires_at") @set:PropertyName("expires_at")
    var expiresAt: Timestamp? = null,
    val label: String = "",
    @ServerTimestamp
    @get:PropertyName("updated_at") @set:PropertyName("updated_at")
    var updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreAppConfig(
    @DocumentId val id: String = "",
    @get:PropertyName("feature_product_refund") @set:PropertyName("feature_product_refund")
    var featureProductRefund: Boolean = true,
    @get:PropertyName("config_version") @set:PropertyName("config_version")
    var configVersion: Long = 1L,
    @ServerTimestamp
    @get:PropertyName("updated_at") @set:PropertyName("updated_at")
    var updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreBusinessProfile(
    @DocumentId val id: String = "",
    @get:PropertyName("user_id") @set:PropertyName("user_id")
    var userId: String = "",
    @get:PropertyName("gst_holder_name") @set:PropertyName("gst_holder_name")
    var gstHolderName: String = "",
    @get:PropertyName("gst_number") @set:PropertyName("gst_number")
    var gstNumber: String = "",
    @get:PropertyName("profile_type") @set:PropertyName("profile_type")
    var profileType: String = "business",
    @get:PropertyName("gst_status") @set:PropertyName("gst_status")
    var gstStatus: String = "Pending / No GST",
    @get:PropertyName("config_version") @set:PropertyName("config_version")
    var configVersion: Long = 1L,
    @ServerTimestamp
    @get:PropertyName("updated_at") @set:PropertyName("updated_at")
    var updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreStudentProfile(
    @DocumentId val id: String = "",
    @get:PropertyName("user_id") @set:PropertyName("user_id")
    var userId: String = "",
    @get:PropertyName("student_name") @set:PropertyName("student_name")
    var studentName: String = "",
    @get:PropertyName("enrolment_id") @set:PropertyName("enrolment_id")
    var enrolmentId: String = "",
    @get:PropertyName("profile_type") @set:PropertyName("profile_type")
    var profileType: String = "student",
    @get:PropertyName("config_version") @set:PropertyName("config_version")
    var configVersion: Long = 1L,
    @ServerTimestamp
    @get:PropertyName("updated_at") @set:PropertyName("updated_at")
    var updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreRefundRequest(
    @DocumentId val id: String = "",
    @get:PropertyName("user_id") @set:PropertyName("user_id")
    var userId: String = "",
    @get:PropertyName("product_id") @set:PropertyName("product_id")
    var productId: String = "",
    val reason: String = "",
    val status: String = "requested",
    @ServerTimestamp
    @get:PropertyName("updated_at") @set:PropertyName("updated_at")
    var updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreRemoteSession(
    @DocumentId val id: String = "",
    @get:PropertyName("user_id") @set:PropertyName("user_id")
    var userId: String = "",
    @get:PropertyName("controller_uid") @set:PropertyName("controller_uid")
    var controllerUid: String = "",
    @get:PropertyName("controller_label") @set:PropertyName("controller_label")
    var controllerLabel: String = "",
    val purpose: String = "",
    @get:PropertyName("allowed_actions") @set:PropertyName("allowed_actions")
    var allowedActions: List<String> = emptyList(),
    @get:PropertyName("consent_granted") @set:PropertyName("consent_granted")
    var consentGranted: Boolean = false,
    val status: String = "pending_consent",
    @get:PropertyName("expires_at") @set:PropertyName("expires_at")
    var expiresAt: Timestamp? = null,
    @ServerTimestamp
    @get:PropertyName("updated_at") @set:PropertyName("updated_at")
    var updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreSecurityAuditLog(
    @DocumentId val id: String = "",
    @get:PropertyName("actor_uid") @set:PropertyName("actor_uid")
    var actorUid: String = "",
    @get:PropertyName("target_uid") @set:PropertyName("target_uid")
    var targetUid: String = "",
    val action: String = "",
    val outcome: String = "allowed",
    val details: String = "",
    @ServerTimestamp
    @get:PropertyName("created_at") @set:PropertyName("created_at")
    var createdAt: Timestamp? = null
)

