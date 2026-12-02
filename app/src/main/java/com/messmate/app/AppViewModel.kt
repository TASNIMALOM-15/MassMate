package com.messmate.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class AppViewModel : ViewModel() {
    private val auth = FirebaseAuth.getInstance()
    var uid by mutableStateOf(auth.currentUser?.uid); private set
    var me by mutableStateOf<Member?>(null); private set
    var members by mutableStateOf<List<Member>?>(null); private set
    var busy by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)

    private var meListener: ListenerRegistration? = null
    private var membersListener: ListenerRegistration? = null
    private var pendingName: String? = null
    private var pendingPhone = ""
    private var pendingContact = ""
    private var creating = false

    private val authListener = FirebaseAuth.AuthStateListener { a ->
        val u = a.currentUser
        uid = u?.uid
        meListener?.remove(); stopMembers()
        me = null; creating = false
        if (u != null) meListener = Repo.watchMe(u.uid, { snap ->
            if (snap.exists()) {
                me = snap.toMember()
                if (me?.isController == true) startMembers() else stopMembers()
            } else if (!snap.metadata.isFromCache && !creating) {
                creating = true
                val name = pendingName?.takeIf { it.isNotBlank() }
                    ?: u.displayName?.takeIf { it.isNotBlank() }
                    ?: u.email.orEmpty().substringBefore('@')
                Repo.createProfile(name, pendingPhone, pendingContact, ::fail)
            }
        }, ::fail)
    }

    init { auth.addAuthStateListener(authListener) }

    private fun fail(m: String) { message = m }
    private fun startMembers() {
        if (membersListener == null) membersListener = Repo.watchMembers({ members = it }, ::fail)
    }
    private fun stopMembers() { membersListener?.remove(); membersListener = null; members = null }

    private fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try { block() }
            catch (_: GetCredentialCancellationException) {}
            catch (e: Exception) { message = e.localizedMessage }
            finally { busy = false }
        }
    }

    /** [id] = মোবাইল নম্বর অথবা ইমেইল। */
    fun signIn(id: String, password: String) = run {
        val email = if ('@' in id) id.trim() else phoneToAuthEmail(id)
        auth.signInWithEmailAndPassword(email, password).await()
    }

    /** মোবাইল নম্বর + পাসওয়ার্ড দিয়ে অ্যাকাউন্ট; ইমেইল ঐচ্ছিক (যোগাযোগের জন্য)। */
    fun registerPhone(name: String, phone: String, contactEmail: String, password: String) = run {
        pendingName = name.trim(); pendingPhone = phone.filter { it.isDigit() || it == '+' }; pendingContact = contactEmail.trim()
        auth.createUserWithEmailAndPassword(phoneToAuthEmail(phone), password).await()
    }

    fun register(name: String, email: String, password: String) = run {
        pendingName = name.trim()
        auth.createUserWithEmailAndPassword(email.trim(), password).await()
    }

    fun resetPassword(email: String, done: String) = run {
        auth.sendPasswordResetEmail(email.trim()).await()
        message = done
    }

    fun google(activity: Context, notConfigured: String) = run {
        val id = activity.resources.getIdentifier("default_web_client_id", "string", activity.packageName)
        if (id == 0) { message = notConfigured; return@run }
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(activity.getString(id)).build())
            .build()
        val credential = CredentialManager.create(activity).getCredential(activity, request).credential
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
            auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
        }
    }

    // ---- মেস সেটআপ ----
    var readyCode by mutableStateOf<String?>(null); private set
    private var readyMessId: String? = null
    fun finishSetup() { readyCode = null }

    var messInfo by mutableStateOf<Pair<String, String>?>(null); private set   // (নাম, কোড)
    private var messListener: ListenerRegistration? = null
    private var watchedMess = ""
    fun watchMess(id: String) {
        if (id == watchedMess) return
        messListener?.remove(); messListener = null; watchedMess = id; messInfo = null
        if (id.isBlank()) return
        messListener = com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("messes").document(id)
            .addSnapshotListener { s, _ -> if (s != null && s.exists()) messInfo = s.getString("name").orEmpty() to s.getString("code").orEmpty() }
    }

    /** ভুল কোডে অনুরোধ গেলে (অনুমোদনের আগে) মেস ছেড়ে আবার বেছে নেওয়া। */
    fun leaveMess() = run {
        val u = uid ?: return@run
        com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("users").document(u)
            .update(mapOf("messId" to "", "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp())).await()
    }

    private fun newCode(): String {
        val chars = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
        return "MESS-" + (1..6).map { chars.random() }.joinToString("")
    }

    fun createMess(name: String, area: String, slots: List<Triple<String, Int, Boolean>>, startToday: Boolean,
                   defaultOn: Boolean, people: List<String>) = run {
        val u = uid ?: return@run
        val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        val ref = db.collection("messes").document()
        val code = newCode()
        readyCode = code; readyMessId = ref.id   // me-listener আগে চলে না যায়, তাই commit-এর আগেই বসানো
        try {
            db.batch()
                .set(ref, mapOf(
                    "code" to code, "name" to name.trim().take(80), "area" to area.trim().take(100),
                    "slots" to slots.map { mapOf("id" to it.first, "weight" to it.second, "enabled" to it.third) },
                    "startDay" to if (startToday) today().day else 1, "defaultOn" to defaultOn,
                    "people" to people.map { it.trim().take(60) }.filter { it.isNotEmpty() }.take(50),
                    "ownerId" to u, "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()))
                .update(db.collection("users").document(u), mapOf("messId" to ref.id, "status" to "active", "roles" to listOf("student", "controller"),
                    "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()))
                .commit().await()
        } catch (e: Exception) { readyCode = null; readyMessId = null; throw e }
    }

    fun changeCode() = run {
        val id = readyMessId ?: return@run
        val code = newCode()
        com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("messes").document(id).update("code", code).await()
        readyCode = code
    }

    /** কোড দিয়ে মেস খুঁজে নিজের প্রোফাইলে মেস বসায়; ম্যানেজারের অনুমোদন পর্যন্ত "পেন্ডিং" থাকে। */
    fun joinMess(code: String, notFound: String, sent: String) = run {
        val u = uid ?: return@run
        val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        val found = db.collection("messes").whereEqualTo("code", code.trim().uppercase()).limit(1).get().await().documents.firstOrNull()
        if (found == null) { message = notFound; return@run }
        db.collection("users").document(u).update(mapOf("messId" to found.id,
            "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp())).await()
        message = sent + " " + found.getString("name").orEmpty()
        Push.notifyJoin()
    }

    fun signOut() { pendingName = null; readyCode = null; auth.signOut() }

    fun saveProfile(name: String, phone: String, room: String, done: String) {
        val id = uid ?: return
        message = done
        Repo.updateProfile(id, name.trim(), phone.trim(), room.trim(), ::fail)
    }

    fun saveMemberInfo(id: String, name: String, phone: String, room: String, semester: String, dept: String) =
        Repo.updateProfile(id, name, phone, room, ::fail, mapOf("semester" to semester, "dept" to dept))

    fun savePhoto(photoId: String) { me?.let { Repo.setPhoto(it.id, photoId, ::fail) } }

    fun saveAccess(m: Member, status: String, roles: List<String>) {
        Repo.updateAccess(m, status, roles, ::fail)
        if (m.status == "pending" && status == "active") Push.notifyUser(m.id, "মেসে যোগ দেওয়ার অনুরোধ অনুমোদিত", messInfo?.first.orEmpty())
    }

    override fun onCleared() {
        messListener?.remove()
        auth.removeAuthStateListener(authListener)
        meListener?.remove(); stopMembers()
    }
}
