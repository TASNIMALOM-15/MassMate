package com.messmate.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.WriteBatch
import java.util.Date

data class MonthMeals(val uid: String, val ym: Int, val meals: Meals)
data class MealRequest(
    val id: String, val uid: String, val name: String, val ym: Int, val day: String,
    val slot: String, val count: Int, val status: String, val at: Long
)
data class RiceEntry(
    val id: String, val uid: String, val name: String, val ym: Int, val day: Int,
    val amount: Int, val reversalOf: String, val at: Long
)
data class MealLog(val id: String, val by: String, val source: String, val changes: Meals, val at: Long)
data class Delegate(val uid: String, val name: String, val until: Long)

private fun DocumentSnapshot.int(f: String) = getLong(f)?.toInt() ?: 0
private fun DocumentSnapshot.time(f: String = "createdAt") =
    getTimestamp(f, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L
private fun toMeals(v: (String) -> Any?): Meals = SLOT_IDS.associateWith { s ->
    (v(s) as? Map<*, *>).orEmpty().entries.associate { it.key.toString() to ((it.value as? Number)?.toInt() ?: 0) }
}
private fun DocumentSnapshot.month() = MonthMeals(getString("uid").orEmpty(), int("ym"), toMeals { get(it) })

class MealStore(val me: Member) {
    private val db = FirebaseFirestore.getInstance()
    var slots by mutableStateOf(DEFAULT_SLOTS); private set
    var mine by mutableStateOf<Map<Int, Meals>>(emptyMap()); private set
    var myRequests by mutableStateOf<List<MealRequest>>(emptyList()); private set
    var myRice by mutableStateOf<List<RiceEntry>>(emptyList()); private set
    var delegatedUntil by mutableStateOf(0L); private set
    // manager data
    var members by mutableStateOf<List<Member>>(emptyList()); private set
    var month by mutableStateOf<Map<String, Meals>>(emptyMap()); private set
    var pending by mutableStateOf<List<MealRequest>>(emptyList()); private set
    var rice by mutableStateOf<List<RiceEntry>>(emptyList()); private set
    var delegates by mutableStateOf<List<Delegate>>(emptyList()); private set
    var logs by mutableStateOf<List<MealLog>>(emptyList()); private set
    var error by mutableStateOf<String?>(null)
    /** ym -> rice used, frozen when the month was closed */
    var closedRice by mutableStateOf<Map<Int, Long>>(emptyMap()); private set

    val permanentManager get() = me.isController || "meal_manager" in me.roles
    val isManager get() = permanentManager || delegatedUntil > System.currentTimeMillis()

    private val base = mutableListOf<ListenerRegistration>()
    private val manager = mutableListOf<ListenerRegistration>()
    private var monthListener: ListenerRegistration? = null
    private var logListener: ListenerRegistration? = null
    private var monthYm = 0
    private var types: Map<*, *>? = null
    private var deadlines: Map<*, *>? = null

    private fun fail(e: Exception) { error = e.localizedMessage }

    private fun listen(q: Query, use: (List<DocumentSnapshot>) -> Unit) = q.addSnapshotListener { s, e ->
        if (e != null) fail(e) else if (s != null) use(s.documents)
    }

    init {
        base += Tenant.col("mess_config").addSnapshotListener { s, e ->
            if (e != null) fail(e) else if (s != null) {
                types = s.documents.firstOrNull { it.id == "meals" }?.data
                deadlines = s.documents.firstOrNull { it.id == "deadlines" }?.data
                merge()
                if (!s.metadata.isFromCache) createDefaults()
            }
        }
        base += listen(Tenant.col("meals").whereEqualTo("uid", me.id)) { d ->
            mine = d.map { it.month() }.associate { it.ym to it.meals }
        }
        base += listen(Tenant.col("meal_requests").whereEqualTo("uid", me.id)) { d ->
            myRequests = d.map { it.request() }.sortedByDescending { it.at }
        }
        base += listen(Tenant.col("rice_ledger").whereEqualTo("uid", me.id)) { d -> myRice = d.map { it.riceEntry() } }
        base += listen(Tenant.col("closing_members").whereEqualTo("uid", me.id)) { d ->
            closedRice = d.associate { it.int("ym") to (it.getLong("riceUsed") ?: 0L) }
        }
        base += Tenant.col("delegates").document(me.id).addSnapshotListener { s, _ ->
            delegatedUntil = s?.getTimestamp("until")?.toDate()?.time ?: 0L
            syncManager()
        }
        syncManager()
    }

    private fun merge() {
        slots = DEFAULT_SLOTS.map { def ->
            val t = types?.get(def.id) as? Map<*, *>
            val d = deadlines?.get(def.id) as? Map<*, *>
            fun n(m: Map<*, *>?, k: String, or: Int) = (m?.get(k) as? Number)?.toInt() ?: or
            def.copy(
                name = t?.get("name") as? String ?: def.name,
                enabled = t?.get("enabled") as? Boolean ?: def.enabled,
                weight = n(t, "weight", def.weight), rice = n(t, "rice", def.rice),
                before = n(d, "before", def.before), minute = n(d, "minute", def.minute)
            )
        }
    }

    /** Rules need both config documents; the first manager to open the app creates them. */
    private fun createDefaults() {
        if (types == null && me.isController) {
            if (Tenant.messId.isBlank()) saveTypes(DEFAULT_SLOTS)
            else FirebaseFirestore.getInstance().collection("messes").document(Tenant.messId).get().addOnSuccessListener { d ->
                // নতুন মেস: তৈরির সময় বাছাই করা মিল ও ওজন বসানো হয়
                val chosen = (d.get("slots") as? List<*>)?.filterIsInstance<Map<*, *>>().orEmpty().associateBy { it["id"] }
                saveTypes(DEFAULT_SLOTS.map { def ->
                    val c = chosen[def.id] ?: return@map def
                    def.copy(enabled = c["enabled"] as? Boolean ?: def.enabled, weight = (c["weight"] as? Number)?.toInt() ?: def.weight)
                })
            }.addOnFailureListener { saveTypes(DEFAULT_SLOTS) }
        }
        if (deadlines == null && permanentManager) saveDeadlines(DEFAULT_SLOTS)
    }

    private fun syncManager() {
        if (!isManager) {
            manager.forEach { it.remove() }; manager.clear()
            monthListener?.remove(); monthListener = null; monthYm = 0
            return
        }
        if (manager.isNotEmpty()) return
        manager += Repo.watchMembers({ members = it }, { error = it })
        manager += listen(Tenant.col("meal_requests").whereEqualTo("status", "pending")) { d ->
            pending = d.map { it.request() }.sortedBy { it.at }
        }
        manager += listen(Tenant.col("rice_ledger")) { d ->
            rice = d.map { it.riceEntry() }.sortedByDescending { it.at }
        }
        manager += listen(Tenant.col("delegates")) { d ->
            delegates = d.map { Delegate(it.id, it.getString("name").orEmpty(), it.getTimestamp("until")?.toDate()?.time ?: 0L) }
        }
    }

    fun showMonth(ym: Int) {
        if (!isManager || ym == monthYm) return
        monthListener?.remove(); monthYm = ym; month = emptyMap()
        monthListener = listen(Tenant.col("meals").whereEqualTo("ym", ym)) { d ->
            month = d.map { it.month() }.associate { it.uid to it.meals }
        }
    }

    fun showLogs(uid: String, ym: Int) {
        logListener?.remove(); logs = emptyList()
        logListener = listen(Tenant.col("meal_logs").whereEqualTo("uid", uid).whereEqualTo("ym", ym)) { d ->
            logs = d.map { s ->
                val changes = s.get("changes") as? Map<*, *>
                MealLog(s.id, s.getString("createdBy").orEmpty(), s.getString("source").orEmpty(),
                    toMeals { changes?.get(it) }, s.time())
            }.sortedByDescending { it.at }
        }
    }

    // ---- writes (queued by Firestore when offline; the server rules re-check deadlines) ----
    private fun WriteBatch.addMeals(uid: String, ym: Int, changes: Meals, source: String): WriteBatch {
        val log = Tenant.col("meal_logs").document()
        set(log, mapOf("uid" to uid, "ym" to ym, "changes" to changes, "source" to source,
            "createdBy" to me.id, "createdAt" to FieldValue.serverTimestamp()))
        val data = mutableMapOf<String, Any>("uid" to uid, "ym" to ym, "lastLogId" to log.id,
            "updatedBy" to me.id, "updatedAt" to FieldValue.serverTimestamp())
        data.putAll(changes.filterValues { it.isNotEmpty() })
        return set(Tenant.col("meals").document("${ym}_$uid"), data, SetOptions.merge())
    }

    private fun WriteBatch.send() { commit().addOnFailureListener(::fail) }

    fun setMeals(uid: String, ym: Int, changes: Meals) {
        if (changes.values.all { it.isEmpty() }) return
        db.batch().addMeals(uid, ym, changes, if (uid == me.id) "self" else "manager").send()
    }

    fun request(d: Day, slot: String, count: Int) {
        Tenant.col("meal_requests").add(mapOf(
            "uid" to me.id, "name" to me.name, "ym" to d.ym, "day" to d.key, "slot" to slot,
            "count" to count, "status" to "pending", "createdBy" to me.id,
            "createdAt" to FieldValue.serverTimestamp()
        )).addOnFailureListener(::fail)
    }

    fun decide(r: MealRequest, approve: Boolean) {
        val batch = db.batch().update(Tenant.col("meal_requests").document(r.id), mapOf(
            "status" to if (approve) "approved" else "rejected",
            "decidedBy" to me.id, "decidedAt" to FieldValue.serverTimestamp()))
        if (approve) batch.addMeals(r.uid, r.ym, mapOf(r.slot to mapOf(r.day to r.count)), "request")
        batch.send()
    }

    fun addRice(m: Member, amount: Int) = writeRice(Tenant.col("rice_ledger").document(), m.id, m.name, today(), amount, "")

    /** Entries are never edited; a mistake is cancelled by one opposite entry. */
    fun reverseRice(e: RiceEntry) = writeRice(Tenant.col("rice_ledger").document("rev_${e.id}"),
        e.uid, e.name, Day(e.ym, e.day), -e.amount, e.id)

    private fun writeRice(ref: com.google.firebase.firestore.DocumentReference, uid: String, name: String,
                          d: Day, amount: Int, reversalOf: String) {
        ref.set(mapOf("uid" to uid, "name" to name, "ym" to d.ym, "day" to d.day, "amount" to amount,
            "reversalOf" to reversalOf, "createdBy" to me.id, "createdAt" to FieldValue.serverTimestamp()))
            .addOnFailureListener(::fail)
    }

    fun saveTypes(list: List<Slot>) {
        Tenant.col("mess_config").document("meals").set(list.associate {
            it.id to mapOf("name" to it.name, "enabled" to it.enabled, "weight" to it.weight, "rice" to it.rice)
        }).addOnFailureListener(::fail)
    }

    fun saveDeadlines(list: List<Slot>) {
        Tenant.col("mess_config").document("deadlines").set(list.associate {
            it.id to mapOf("before" to it.before, "minute" to it.minute)
        }).addOnFailureListener(::fail)
    }

    fun delegate(m: Member, days: Int) {
        Tenant.col("delegates").document(m.id).set(mapOf(
            "name" to m.name, "grantedBy" to me.id,
            "until" to Timestamp(Date(System.currentTimeMillis() + days * 86_400_000L))
        )).addOnFailureListener(::fail)
    }

    fun revoke(uid: String) { Tenant.col("delegates").document(uid).delete().addOnFailureListener(::fail) }

    fun close() {
        (base + manager).forEach { it.remove() }
        monthListener?.remove(); logListener?.remove()
    }

    private fun DocumentSnapshot.request() = MealRequest(id, getString("uid").orEmpty(), getString("name").orEmpty(),
        int("ym"), getString("day").orEmpty(), getString("slot").orEmpty(), int("count"),
        getString("status").orEmpty(), time())
    private fun DocumentSnapshot.riceEntry() = RiceEntry(id, getString("uid").orEmpty(), getString("name").orEmpty(),
        int("ym"), int("day"), int("amount"), getString("reversalOf").orEmpty(), time())
}
