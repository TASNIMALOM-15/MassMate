package com.messmate.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query

data class MarketConfig(
    val approvalLimit: Long = 200_000, val receiptLimit: Long = 50_000,
    val receiptUrl: String = "", val categories: List<Category> = DEFAULT_CATEGORIES
)
data class Duty(val id: String, val day: Int, val uid: String, val name: String, val type: String = "bazar")
data class Objection(
    val id: String, val expenseId: String, val name: String, val text: String,
    val reply: String, val repliedByName: String
)

private fun DocumentSnapshot.str(f: String) = getString(f).orEmpty()
private fun DocumentSnapshot.long(f: String) = getLong(f) ?: 0L

private fun DocumentSnapshot.expense() = Expense(
    id, long("ym").toInt(), long("day").toInt(), str("category"),
    (get("items") as? List<*>).orEmpty().mapNotNull { raw ->
        (raw as? Map<*, *>)?.let {
            Item(it["name"] as? String ?: "", (it["qty"] as? Number)?.toLong() ?: 0,
                it["unit"] as? String ?: "", (it["price"] as? Number)?.toLong() ?: 0)
        }
    },
    long("total"), str("payment"), str("note"), str("shopperId"), str("shopperName"), str("receiptId"),
    str("status"), str("replaces"), str("replacedBy"), str("reason"), str("createdBy"), str("createdByName"),
    getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L
)

class MarketStore(val me: Member) {
    private val db = FirebaseFirestore.getInstance()
    var config by mutableStateOf(MarketConfig()); private set
    var ym by mutableStateOf(today().ym); private set
    var expenses by mutableStateOf<List<Expense>>(emptyList()); private set
    var pending by mutableStateOf<List<Expense>>(emptyList()); private set
    var duties by mutableStateOf<List<Duty>>(emptyList()); private set
    var objections by mutableStateOf<List<Objection>>(emptyList()); private set
    var members by mutableStateOf<List<Member>>(emptyList()); private set
    var error by mutableStateOf<String?>(null)
    var recent by mutableStateOf<List<Expense>>(emptyList()); private set
    var prevExpenses by mutableStateOf<List<Expense>>(emptyList()); private set
    var myDuties by mutableStateOf<List<Int>>(emptyList()); private set
    var myAllDuties by mutableStateOf<List<Duty>>(emptyList()); private set

    val isManager = me.isController || "market_manager" in me.roles
    private val base = mutableListOf<ListenerRegistration>()
    private val monthly = mutableListOf<ListenerRegistration>()

    private fun fail(e: Exception) { error = e.localizedMessage }
    private fun listen(q: Query, use: (List<DocumentSnapshot>) -> Unit) = q.addSnapshotListener { s, e ->
        if (e != null) fail(e) else if (s != null) use(s.documents)
    }

    init {
        base += Tenant.col("mess_config").document("market").addSnapshotListener { s, e ->
            if (e != null) fail(e) else if (s != null) {
                if (s.exists()) { config = MarketConfig(
                    s.long("approvalLimit"), s.long("receiptLimit"), s.str("receiptUrl"),
                    (s.get("categories") as? Map<*, *>).orEmpty().map { (k, v) ->
                        val m = v as? Map<*, *>
                        Category(k.toString(), m?.get("name") as? String ?: "", m?.get("meal") == true)
                    }.sortedBy { c ->
                        DEFAULT_CATEGORIES.indexOfFirst { it.id == c.id }.let { if (it < 0) 99 else it }
                    })
                } else if (!s.metadata.isFromCache && me.isController) { saveConfig(config) }
            }
        }
        base += listen(Tenant.col("expenses").whereEqualTo("status", "pending")) { d ->
            pending = d.map { it.expense() }.sortedBy { it.at }
        }
        if (isManager) base += Repo.watchMembers({ members = it }, { error = it })
        base += listen(Tenant.col("expenses").orderBy("createdAt", Query.Direction.DESCENDING).limit(5)) { d ->
            recent = d.map { it.expense() }.filter { it.status == "approved" }.take(3)
        }
        base += listen(Tenant.col("market_duties").whereEqualTo("uid", me.id).whereEqualTo("ym", today().ym)) { d ->
            val all = d.map { Duty(it.id, it.long("day").toInt(), it.str("uid"), it.str("name"), it.getString("type").orEmpty().ifBlank { "bazar" }) }.sortedBy { it.day }
            myAllDuties = all
            myDuties = all.filter { it.type == "bazar" }.map { it.day }
        }
    }

    fun start() { if (monthly.isEmpty()) show(ym) }

    fun show(month: Int) {
        monthly.forEach { it.remove() }; monthly.clear()
        ym = month; expenses = emptyList(); duties = emptyList(); objections = emptyList(); prevExpenses = emptyList()
        monthly += listen(Tenant.col("expenses").whereEqualTo("ym", shiftMonth(month, -1))) { d ->
            prevExpenses = d.map { it.expense() }
        }
        monthly += listen(Tenant.col("expenses").whereEqualTo("ym", month)) { d ->
            expenses = d.map { it.expense() }.sortedWith(compareByDescending<Expense> { it.day }.thenByDescending { it.at })
        }
        monthly += listen(Tenant.col("market_duties").whereEqualTo("ym", month)) { d ->
            duties = d.map { Duty(it.id, it.long("day").toInt(), it.str("uid"), it.str("name"), it.getString("type").orEmpty().ifBlank { "bazar" }) }.sortedBy { it.day }
        }
        monthly += listen(Tenant.col("expense_objections").whereEqualTo("ym", month)) { d ->
            objections = d.map {
                Objection(it.id, it.str("expenseId"), it.str("name"), it.str("text"), it.str("reply"), it.str("repliedByName"))
            }
        }
    }

    private fun needsApproval(total: Long) = total > config.approvalLimit && !me.isController

    /** [original] set = correction: needs Controller approval unless the Controller makes it. */
    fun add(
        month: Int, day: Int, category: String, items: List<Item>, payment: String, note: String,
        shopperId: String, shopperName: String, receiptId: String, original: Expense?
    ) {
        val ref = Tenant.col("expenses").document()
        val total = items.sumOf { it.total }
        val status = when {
            original != null -> if (me.isController) "approved" else "pending"
            needsApproval(total) -> "pending"
            else -> "approved"
        }
        val batch = db.batch().set(ref, mapOf(
            "ym" to month, "day" to day, "category" to category,
            "items" to items.map { mapOf("name" to it.name, "qty" to it.qty, "unit" to it.unit, "price" to it.price, "total" to it.total) },
            "total" to total, "payment" to payment, "note" to note,
            "shopperId" to shopperId, "shopperName" to shopperName, "receiptId" to receiptId,
            "status" to status, "replaces" to (original?.id ?: ""),
            "createdBy" to me.id, "createdByName" to me.name, "createdAt" to FieldValue.serverTimestamp()
        ))
        if (original != null && status == "approved") batch.update(Tenant.col("expenses").document(original.id),
            decision("replaced") + ("replacedBy" to ref.id))
        batch.commit().addOnFailureListener(::fail)
    }

    private fun decision(status: String, reason: String = ""): Map<String, Any> = mapOf(
        "status" to status, "reason" to reason, "decidedBy" to me.id, "decidedAt" to FieldValue.serverTimestamp())

    /** Controller only: approve, reject or void. */
    fun decide(e: Expense, status: String, reason: String = "") {
        val col = Tenant.col("expenses")
        val batch = db.batch().update(col.document(e.id), decision(status, reason))
        if (status == "approved" && e.replaces.isNotEmpty())
            batch.update(col.document(e.replaces), decision("replaced") + ("replacedBy" to e.id))
        batch.commit().addOnFailureListener(::fail)
    }

    fun object_(e: Expense, text: String) {
        Tenant.col("expense_objections").add(mapOf(
            "expenseId" to e.id, "ym" to e.ym, "uid" to me.id, "name" to me.name, "text" to text, "reply" to "",
            "createdBy" to me.id, "createdAt" to FieldValue.serverTimestamp()
        )).addOnFailureListener(::fail)
    }

    fun answer(o: Objection, text: String) {
        Tenant.col("expense_objections").document(o.id)
            .update(mapOf("reply" to text, "repliedBy" to me.id, "repliedByName" to me.name))
            .addOnFailureListener(::fail)
    }

    fun assignDuty(day: Int, m: Member, type: String = "bazar") {
        val id = if (type == "bazar") "${ym}_${day}_${m.id}" else "${ym}_${day}_${m.id}_${type.hashCode().toUInt()}"
        val data = mutableMapOf<String, Any>(
            "ym" to ym, "day" to day, "uid" to m.id, "name" to m.name,
            "createdBy" to me.id, "createdAt" to FieldValue.serverTimestamp()
        )
        if (type != "bazar") data["type"] = type
        Tenant.col("market_duties").document(id).set(data).addOnFailureListener(::fail)
    }

    fun removeDuty(d: Duty) { Tenant.col("market_duties").document(d.id).delete().addOnFailureListener(::fail) }

    fun saveConfig(c: MarketConfig) {
        Tenant.col("mess_config").document("market").set(mapOf(
            "approvalLimit" to c.approvalLimit, "receiptLimit" to c.receiptLimit, "receiptUrl" to c.receiptUrl,
            "categories" to c.categories.associate { it.id to mapOf("name" to it.name, "meal" to it.meal) }
        )).addOnFailureListener(::fail)
    }

    fun close() { (base + monthly).forEach { it.remove() } }
}
