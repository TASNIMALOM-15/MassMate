package com.messmate.app

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

val ROLES = listOf("student", "meal_manager", "market_manager", "controller")
val STATUSES = listOf("pending", "active", "inactive")

data class Member(
    val id: String, val name: String, val email: String, val phone: String,
    val room: String, val status: String, val roles: List<String>, val createdAt: Long = 0,
    val semester: String = "", val dept: String = "", val photoId: String = "", val messId: String = ""
) {
    /** "Fahim 1st CST" ধরনের পরিচিতি: নাম, সেমিস্টার/ক্লাস, ডিপার্টমেন্ট। */
    val display get() = listOf(name, semester, dept).filter { it.isNotBlank() }.joinToString(" ")
    val isController get() = status == "active" && "controller" in roles
}

fun DocumentSnapshot.toMember() = Member(
    id, getString("name").orEmpty(), getString("email").orEmpty(),
    getString("phone").orEmpty(), getString("room").orEmpty(),
    getString("status") ?: "pending",
    (get("roles") as? List<*>)?.filterIsInstance<String>().orEmpty(),
    getTimestamp("createdAt")?.toDate()?.time ?: 0L,
    getString("semester").orEmpty(), getString("dept").orEmpty(), getString("photoId").orEmpty(), getString("messId").orEmpty()
)

/** Firestore keeps its own offline cache and write queue, so no extra local database is needed. */
object Repo {
    private val auth get() = FirebaseAuth.getInstance()
    private val db get() = FirebaseFirestore.getInstance()
    private fun users() = db.collection("users")

    fun watchMe(uid: String, onData: (DocumentSnapshot) -> Unit, onError: (String) -> Unit) =
        users().document(uid).addSnapshotListener { s, e ->
            if (e != null) onError(e.localizedMessage.orEmpty()) else if (s != null) onData(s)
        }

    fun watchMembers(onData: (List<Member>) -> Unit, onError: (String) -> Unit) =
        (if (Tenant.messId.isBlank()) users() else users().whereEqualTo("messId", Tenant.messId)).addSnapshotListener { s, e ->
            if (e != null) onError(e.localizedMessage.orEmpty())
            else if (s != null) onData(s.documents.map { it.toMember() }
                .sortedWith(compareBy({ it.status != "pending" }, { it.name.lowercase() })))
        }

    fun createProfile(name: String, phone: String, contactEmail: String, onError: (String) -> Unit) {
        val u = auth.currentUser ?: return
        users().document(u.uid).set(
            mapOf(
                "name" to name.take(60), "email" to u.email.orEmpty(), "phone" to phone.take(20), "room" to "",
                "status" to "pending", "roles" to listOf("student"), "createdBy" to u.uid,
                "createdAt" to FieldValue.serverTimestamp(), "updatedAt" to FieldValue.serverTimestamp()
            ) + (if (contactEmail.isNotBlank()) mapOf("contactEmail" to contactEmail.take(100)) else emptyMap())
        ).addOnFailureListener { onError(it.localizedMessage.orEmpty()) }
    }

    // Writes are not awaited: offline they stay queued and sync later.
    fun setPhoto(uid: String, photoId: String, onError: (String) -> Unit) {
        users().document(uid).update(mapOf("photoId" to photoId, "updatedAt" to FieldValue.serverTimestamp()))
            .addOnFailureListener { onError(it.localizedMessage.orEmpty()) }
    }

    fun updateProfile(uid: String, name: String, phone: String, room: String, onError: (String) -> Unit, extra: Map<String, String> = emptyMap()) {
        users().document(uid).update(
            mapOf("name" to name, "phone" to phone, "room" to room, "updatedAt" to FieldValue.serverTimestamp()) + extra
        ).addOnFailureListener { onError(it.localizedMessage.orEmpty()) }
    }

    fun updateAccess(old: Member, status: String, roles: List<String>, onError: (String) -> Unit) {
        val actor = auth.currentUser?.uid ?: return
        val log = Tenant.col("audit_logs").document()
        db.batch()
            .set(log, mapOf(
                "action" to "member_access", "targetId" to old.id, "createdBy" to actor,
                "before" to mapOf("status" to old.status, "roles" to old.roles),
                "after" to mapOf("status" to status, "roles" to roles),
                "createdAt" to FieldValue.serverTimestamp()
            ))
            .update(users().document(old.id), mapOf(
                "status" to status, "roles" to roles, "lastAuditId" to log.id,
                "updatedAt" to FieldValue.serverTimestamp()
            ))
            .commit().addOnFailureListener { onError(it.localizedMessage.orEmpty()) }
    }
}

/** মেস অনুযায়ী ডেটা আলাদা: messId থাকলে messes/{id}/<name>, না থাকলে (পুরোনো মেস) আগের রুট কালেকশন। */
object Tenant {
    var messId: String = ""
    fun col(name: String): com.google.firebase.firestore.CollectionReference {
        val db = FirebaseFirestore.getInstance()
        return if (messId.isBlank()) db.collection(name) else db.collection("messes").document(messId).collection(name)
    }
}

const val PHONE_DOMAIN = "@phone.messmate.app"
/** মোবাইল নম্বর দিয়ে সাইন-আপ করলে অথ-ইমেইল বানানো হয়; সেটা ব্যবহারকারীকে দেখানো হয় না। */
val Member.showEmail get() = if (email.endsWith(PHONE_DOMAIN)) "" else email
fun phoneToAuthEmail(phone: String) = phone.filter { it.isDigit() } + PHONE_DOMAIN
