package com.messmate.app

import com.google.firebase.Firebase
import kotlinx.coroutines.launch
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.firestore
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/** পুশ নোটিফিকেশন (FCM): ডিভাইস টোকেন fcm_tokens/{uid}-এ রাখা হয়, সার্ভার সেখান থেকে পড়ে পাঠায়। */
object Push {
    private var lastUid: String? = null

    /** লগইন করা ব্যবহারকারীর বর্তমান টোকেন সেভ করে (প্রতি uid-র জন্য একবার চেষ্টা)। */
    fun register(uid: String) {
        if (lastUid == uid) return
        lastUid = uid
        FirebaseMessaging.getInstance().token.addOnSuccessListener { save(uid, it) }
            .addOnFailureListener { lastUid = null }
    }

    /** Apps Script সার্ভিসকে বলে নোটিফিকেশন পাঠাতে (PushConfig.URL ফাঁকা থাকলে কিছু হয় না; ব্যর্থ হলে চুপচাপ বাদ)। */
    private fun send(body: org.json.JSONObject) {
        if (PushConfig.URL.isBlank()) return
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try { Receipts.call(PushConfig.URL, body) } catch (_: Exception) { }
        }
    }

    /** জয়েন রিকোয়েস্ট পাঠানোর পর মেসের কন্ট্রোলারদের জানায়। */
    fun notifyJoin() = send(org.json.JSONObject().put("action", "notify_join"))

    /** একজন নির্দিষ্ট সদস্যকে (ম্যানেজার/কন্ট্রোলার থেকে) নোটিফিকেশন। */
    fun notifyUser(uid: String, title: String, text: String) =
        send(org.json.JSONObject().put("action", "notify_user").put("uid", uid).put("title", title).put("body", text))

    fun save(uid: String, token: String) {
        Firebase.firestore.collection("fcm_tokens").document(uid)
            .set(mapOf("token" to token, "updatedAt" to FieldValue.serverTimestamp()))
    }
}

class MessMateMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid?.let { Push.save(it, token) }
    }

    /** ডেটা-মেসেজ (title, body) এলে নোটিফিকেশন দেখায়। */
    override fun onMessageReceived(m: RemoteMessage) {
        val title = m.data["title"] ?: m.notification?.title ?: return
        val body = m.data["body"] ?: m.notification?.body.orEmpty()
        Prefs.init(applicationContext)
        Reminders.show(applicationContext, (System.currentTimeMillis() % 100000).toInt() + 1000, title, body)
    }
}

/** পুশ সার্ভিসের Apps Script URL (apps-script/README-এর ধাপ অনুযায়ী ডিপ্লয় করে এখানে বসান)। */
object PushConfig { const val URL = "" }
