package com.messmate.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await

data class MonthMember(val name: String, val days: Int, val custom: Long, val hideMoney: Boolean = false, val hideRice: Boolean = false)
data class MonthConfig(
    val members: Map<String, MonthMember> = emptyMap(), val charges: List<Charge> = DEFAULT_CHARGES,
    val weights: Map<String, Int> = DEFAULT_SLOTS.associate { it.id to it.weight },
    val budget: Long = 3000, val dueDay: Int = 10, val openingCash: Long = 0, val actualCash: Long? = null,
    val riceUnit: String = "pot"
)
data class Payment(
    val id: String, val uid: String, val name: String, val ym: Int, val day: Int, val amount: Long,
    val method: String, val note: String, val status: String, val reason: String,
    val dispute: String, val reply: String, val createdByName: String, val at: Long
)

private fun DocumentSnapshot.payment() = Payment(
    id, getString("uid").orEmpty(), getString("name").orEmpty(), getLong("ym")?.toInt() ?: 0,
    getLong("day")?.toInt() ?: 0, getLong("amount") ?: 0, getString("method").orEmpty(),
    getString("note").orEmpty(), getString("status").orEmpty(), getString("reason").orEmpty(),
    getString("dispute").orEmpty(), getString("reply").orEmpty(), getString("createdByName").orEmpty(),
    getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L
)

private fun Any?.long() = (this as? Number)?.toLong() ?: 0L

data class Closing(
    val ym: Int, val byName: String, val at: Long, val mealCost: Long, val totalWeighted: Long, val rate: Long,
    val spent: Long, val cashExpected: Long, val cashActual: Long?,
    val mealManagers: Map<String, String>, val marketManagers: Map<String, String>
)
data class Adjustment(val uid: String, val name: String, val refYm: Int, val amount: Long, val reason: String, val byName: String)
/** A reason (string resource) why a month cannot be closed yet. */
class CloseBlocked(val reason: Int) : Exception()

private fun Any?.names() = (this as? Map<*, *>).orEmpty().entries.associate { it.key.toString() to it.value.toString() }

private fun DocumentSnapshot.closing() = Closing(
    getLong("ym")?.toInt() ?: 0, getString("closedByName").orEmpty(),
    getTimestamp("closedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L,
    getLong("mealCost") ?: 0, getLong("totalWeighted") ?: 0, getLong("rate") ?: 0, getLong("spent") ?: 0,
    getLong("cashExpected") ?: 0, getLong("cashActual"), get("mealManagers").names(), get("marketManagers").names()
)
private fun DocumentSnapshot.adjustment() = Adjustment(
    getString("uid").orEmpty(), getString("name").orEmpty(), getLong("refYm")?.toInt() ?: 0,
    getLong("amount") ?: 0, getString("reason").orEmpty(), getString("createdByName").orEmpty()
)
private fun DocumentSnapshot.snapshot(): Snapshot {
    fun n(f: String) = getLong(f) ?: 0L
    return Snapshot(getString("uid").orEmpty(), getString("name").orEmpty(), n("opening"), n("weighted"), n("meal"),
        n("fixed"), n("other"), n("adjust"), n("paid"), n("riceGiven"), n("riceUsed"))
}
private fun DocumentSnapshot.mealMap(): Meals = SLOT_IDS.associateWith { slot ->
    (get(slot) as? Map<*, *>).orEmpty().entries.associate { it.key.toString() to it.value.long().toInt() }
}

private fun DocumentSnapshot.config() = MonthConfig(
    (get("members") as? Map<*, *>).orEmpty().entries.associate { (k, v) ->
        val m = v as? Map<*, *>
        k.toString() to MonthMember(m?.get("name") as? String ?: "", m?.get("days").long().toInt(), m?.get("custom").long(),
            m?.get("hideMoney") == true, m?.get("hideRice") == true)
    },
    (get("charges") as? List<*>).orEmpty().mapNotNull { raw ->
        (raw as? Map<*, *>)?.let {
            Charge(it["id"] as? String ?: "", it["name"] as? String ?: "", it["category"] as? String ?: "other",
                it["amount"].long(), it["basis"] as? String ?: "member", it["rule"] as? String ?: "equal",
                it["active"] != false)
        }
    },
    (get("weights") as? Map<*, *>).orEmpty().entries.associate { it.key.toString() to it.value.long().toInt() },
    getLong("budget") ?: 3000, getLong("dueDay")?.toInt() ?: 10, getLong("openingCash") ?: 0, getLong("actualCash"),
    getString("riceUnit")?.ifBlank { null } ?: "pot"
)

/** Listeners start only when accounts are opened, to stay inside the free read quota. */
class AccountStore(val me: Member) {
    private val db = FirebaseFirestore.getInstance()
    val isManager = me.isController || "meal_manager" in me.roles || "market_manager" in me.roles

    var ym by mutableStateOf(today().ym); private set
    var started by mutableStateOf(false); private set
    var config by mutableStateOf<MonthConfig?>(null); private set
    var previous by mutableStateOf<MonthConfig?>(null); private set
    var meals by mutableStateOf<Map<String, Meals>>(emptyMap()); private set
    var spentList by mutableStateOf<List<Triple<String, Long, String>>>(emptyList()); private set
    var mealCategories by mutableStateOf(setOf("bazar")); private set
    var categories by mutableStateOf(DEFAULT_CATEGORIES); private set
    var payments by mutableStateOf<List<Payment>>(emptyList()); private set
    var openings by mutableStateOf<Map<String, Long>>(emptyMap()); private set
    var myPayments by mutableStateOf<List<Payment>>(emptyList()); private set
    var pending by mutableStateOf<List<Payment>>(emptyList()); private set
    var members by mutableStateOf<List<Member>>(emptyList()); private set
    var error by mutableStateOf<String?>(null)
    var closing by mutableStateOf<Closing?>(null); private set
    var previousClosing by mutableStateOf<Closing?>(null); private set
    var closed by mutableStateOf<Map<String, Snapshot>>(emptyMap()); private set
    var adjustments by mutableStateOf<List<Adjustment>>(emptyList()); private set
    var accepted by mutableStateOf(false); private set

    private val base = mutableListOf<ListenerRegistration>()
    private val monthly = mutableListOf<ListenerRegistration>()
    private fun fail(e: Exception) { error = e.localizedMessage }
    private fun listen(q: Query, use: (List<DocumentSnapshot>) -> Unit) = q.addSnapshotListener { s, e ->
        if (e != null) fail(e) else if (s != null) use(s.documents)
    }

    fun start() {
        if (started) return
        started = true
        base += Tenant.col("mess_config").document("market").addSnapshotListener { s, _ ->
            val map = s?.get("categories") as? Map<*, *>
            if (map != null) {
                categories = map.entries.map { (k, v) ->
                    val m = v as? Map<*, *>
                    Category(k.toString(), m?.get("name") as? String ?: "", m?.get("meal") == true)
                }
                mealCategories = categories.filter { it.meal }.map { it.id }.toSet()
            }
        }
        base += listen(Tenant.col("payments").whereEqualTo("uid", me.id)) { d ->
            myPayments = d.map { it.payment() }.sortedByDescending { it.at }
        }
        if (isManager) {
            base += Repo.watchMembers({ members = it }, { error = it })
            base += listen(Tenant.col("payments").whereEqualTo("status", "pending")) { d ->
                pending = d.map { it.payment() }.sortedBy { it.at }
            }
        }
        show(ym)
    }

    fun show(month: Int) {
        monthly.forEach { it.remove() }; monthly.clear()
        ym = month; config = null; previous = null; meals = emptyMap(); spentList = emptyList()
        payments = emptyList(); openings = emptyMap()
        closing = null; previousClosing = null; closed = emptyMap(); adjustments = emptyList(); accepted = false
        fun closingDoc(m: Int, use: (Closing?) -> Unit) =
            Tenant.col("closings").document("$m").addSnapshotListener { s, e ->
                if (e != null) fail(e) else if (s != null) use(if (s.exists()) s.closing() else null)
            }
        monthly += closingDoc(month) { closing = it }
        monthly += closingDoc(shiftMonth(month, -1)) { previousClosing = it }
        val mine: (String) -> Query = { name ->
            val q = db.collection(name).whereEqualTo("ym", month)
            if (isManager) q else q.whereEqualTo("uid", me.id)
        }
        monthly += listen(mine("closing_members")) { d -> closed = d.map { it.snapshot() }.associateBy { it.uid } }
        monthly += listen(mine("adjustments")) { d -> adjustments = d.map { it.adjustment() } }
        if (isManager) monthly += Tenant.col("handover_accepts").document("${shiftMonth(month, -1)}_${me.id}")
            .addSnapshotListener { s, _ -> accepted = s?.exists() == true }
        fun configDoc(m: Int, use: (MonthConfig?) -> Unit) =
            Tenant.col("month_configs").document("$m").addSnapshotListener { s, e ->
                if (e != null) fail(e) else if (s != null) use(if (s.exists()) s.config() else null)
            }
        monthly += configDoc(month) { config = it }
        monthly += configDoc(shiftMonth(month, -1)) { previous = it }
        monthly += listen(Tenant.col("meals").whereEqualTo("ym", month)) { d ->
            meals = d.associate { it.getString("uid").orEmpty() to it.mealMap() }
        }
        monthly += listen(Tenant.col("expenses").whereEqualTo("ym", month)) { d ->
            spentList = d.filter { it.getString("status") == "approved" }.map {
                Triple(it.getString("category").orEmpty(), it.getLong("total") ?: 0L, it.getString("payment").orEmpty())
            }
        }
        if (isManager) {
            monthly += listen(Tenant.col("payments").whereEqualTo("ym", month)) { d ->
                payments = d.map { it.payment() }.sortedByDescending { it.at }
            }
            monthly += listen(Tenant.col("opening_balances").whereEqualTo("ym", month)) { d ->
                openings = d.associate { it.getString("uid").orEmpty() to (it.getLong("amount") ?: 0L) }
            }
        } else {
            monthly += Tenant.col("opening_balances").document("${month}_${me.id}").addSnapshotListener { s, _ ->
                openings = mapOf(me.id to (s?.getLong("amount") ?: 0L))
            }
        }
    }

    /** Meals count only up to today: scheduled future meals are not billed yet. */
    fun account(c: MonthConfig): Account {
        val now = today()
        val upTo = when { ym < now.ym -> 31; ym == now.ym -> now.day; else -> 0 }
        val people = c.members.map { (uid, m) ->
            val own = meals[uid].orEmpty()
            Person(uid, SLOT_IDS.sumOf { (own.total(it, upTo) * (c.weights[it] ?: 100)).toLong() }, m.days, m.custom)
        }
        val spent = spentList.groupBy { it.first }.mapValues { e -> e.value.sumOf { it.second } }
        return calculate(people, c.charges, spent, mealCategories)
    }

    fun paid(uid: String): Long =
        (if (isManager) payments else myPayments.filter { it.ym == ym })
            .filter { it.uid == uid && it.status == "verified" }.sumOf { it.amount }

    fun adjustment(uid: String) = adjustments.filter { it.uid == uid }.sumOf { it.amount }

    fun adjust(uid: String, name: String, refYm: Int, amount: Long, reason: String) {
        Tenant.col("adjustments").add(mapOf(
            "ym" to ym, "refYm" to refYm, "uid" to uid, "name" to name, "amount" to amount, "reason" to reason,
            "createdByName" to me.name, "createdBy" to me.id, "createdAt" to FieldValue.serverTimestamp()
        )).addOnFailureListener(::fail)
    }

    fun accept() {
        val month = shiftMonth(ym, -1)
        Tenant.col("handover_accepts").document("${month}_${me.id}").set(mapOf(
            "ym" to month, "uid" to me.id, "name" to me.name, "createdBy" to me.id,
            "createdAt" to FieldValue.serverTimestamp()
        )).addOnFailureListener(::fail)
    }

    /**
     * Reads everything again from the server (never the offline cache), then writes the frozen result,
     * the lock, the next month's opening balances and settings in one atomic batch.
     */
    suspend fun closeMonth(incomingMeal: List<Member>, incomingMarket: List<Member>) {
        check(me.isController)
        val month = ym
        val next = shiftMonth(month, 1)
        val now = today()
        if (!(month < now.ym || (month == now.ym && now.day == daysIn(month)))) throw CloseBlocked(R.string.close_too_early)
        suspend fun doc(c: String, id: String) = db.collection(c).document(id).get(Source.SERVER).await()
        suspend fun query(c: String) = db.collection(c).whereEqualTo("ym", month).get(Source.SERVER).await().documents

        if (doc("closings", "$month").exists()) throw CloseBlocked(R.string.month_closed)
        val before = shiftMonth(month, -1)
        if (doc("month_configs", "$before").exists() && !doc("closings", "$before").exists())
            throw CloseBlocked(R.string.close_previous_first)
        val configDoc = doc("month_configs", "$month")
        if (!configDoc.exists()) throw CloseBlocked(R.string.month_not_ready)
        val c = configDoc.config()

        val expenses = query("expenses")
        val paymentList = query("payments").map { it.payment() }
        val requests = Tenant.col("meal_requests").whereEqualTo("status", "pending").get(Source.SERVER).await()
        if (expenses.any { it.getString("status") == "pending" } || paymentList.any { it.status == "pending" } ||
            requests.documents.any { it.getLong("ym")?.toInt() == month }) throw CloseBlocked(R.string.close_pending)

        val monthMeals = query("meals").associate { it.getString("uid").orEmpty() to it.mealMap() }
        val spent = expenses.filter { it.getString("status") == "approved" }
        val byCategory = spent.groupBy { it.getString("category").orEmpty() }
            .mapValues { e -> e.value.sumOf { it.getLong("total") ?: 0L } }
        val people = c.members.map { (uid, m) ->
            val own = monthMeals[uid].orEmpty()
            Person(uid, SLOT_IDS.sumOf { (own.total(it) * (c.weights[it] ?: 100)).toLong() }, m.days, m.custom)
        }
        val account = calculate(people, c.charges, byCategory, mealCategories)
        val verified = paymentList.filter { it.status == "verified" }
        val opening = query("opening_balances").associate { it.getString("uid").orEmpty() to (it.getLong("amount") ?: 0L) }
        val adjusted = query("adjustments").map { it.adjustment() }.groupBy { it.uid }
            .mapValues { e -> e.value.sumOf { it.amount } }
        val names = members.associate { it.id to it.name } + c.members.mapValues { it.value.name }

        val types = doc("mess_config", "meals")
        val riceRate = DEFAULT_SLOTS.associate {
            it.id to (((types.get(it.id) as? Map<*, *>)?.get("rice") as? Number)?.toInt() ?: it.rice)
        }
        val riceGiven = query("rice_ledger").groupBy { it.getString("uid").orEmpty() }
            .mapValues { e -> e.value.sumOf { it.getLong("amount") ?: 0L } }
        val rows = snapshots(account, names, opening, verified.groupBy { it.uid }.mapValues { e -> e.value.sumOf { it.amount } }, adjusted)
            .map { s ->
                val own = monthMeals[s.uid].orEmpty()
                s.copy(riceGiven = riceGiven[s.uid] ?: 0,
                    riceUsed = SLOT_IDS.sumOf { (own.total(it) * riceRate.getValue(it)).toLong() })
            }

        val cashIn = verified.filter { it.method == "cash" }.sumOf { it.amount }
        val cashOut = spent.filter { it.getString("payment") == "cash" }.sumOf { it.getLong("total") ?: 0L }
        val expected = expectedCash(c.openingCash, cashIn, cashOut)
        fun holders(role: String) = members.filter { it.status == "active" && role in it.roles }.associate { it.id to it.name }

        val nextConfig = doc("month_configs", "$next")
        val batch = db.batch()
        val log = Tenant.col("audit_logs").document()
        batch.set(log, mapOf("action" to "month_close", "targetId" to "$month", "createdBy" to me.id,
            "createdAt" to FieldValue.serverTimestamp()))
        val summary = mutableMapOf<String, Any>(
            "ym" to month, "mealCost" to account.mealCost, "totalWeighted" to account.totalWeighted, "rate" to account.rate,
            "spent" to byCategory.values.sum(), "cashExpected" to expected,
            "mealManagers" to holders("meal_manager"), "marketManagers" to holders("market_manager"),
            "nextMealManagers" to incomingMeal.associate { it.id to it.name },
            "nextMarketManagers" to incomingMarket.associate { it.id to it.name },
            "closedBy" to me.id, "closedByName" to me.name, "closedAt" to FieldValue.serverTimestamp()
        )
        c.actualCash?.let { summary["cashActual"] = it }
        batch.set(Tenant.col("closings").document("$month"), summary)
        rows.forEach { s ->
            batch.set(Tenant.col("closing_members").document("${month}_${s.uid}"), mapOf(
                "ym" to month, "uid" to s.uid, "name" to s.name, "opening" to s.opening, "weighted" to s.weighted,
                "meal" to s.meal, "fixed" to s.fixed, "other" to s.other, "adjust" to s.adjust, "paid" to s.paid,
                "due" to s.due, "riceGiven" to s.riceGiven, "riceUsed" to s.riceUsed))
            batch.set(Tenant.col("opening_balances").document("${next}_${s.uid}"), mapOf(
                "ym" to next, "uid" to s.uid, "amount" to s.due, "createdBy" to me.id,
                "createdAt" to FieldValue.serverTimestamp()))
        }
        val nextLog = Tenant.col("audit_logs").document()
        batch.set(nextLog, mapOf("action" to "month_config", "targetId" to "$next", "createdBy" to me.id,
            "createdAt" to FieldValue.serverTimestamp()))
        val stampNext = mapOf("openingCash" to (c.actualCash ?: expected), "lastAuditId" to nextLog.id,
            "updatedBy" to me.id, "updatedAt" to FieldValue.serverTimestamp())
        val nextRef = Tenant.col("month_configs").document("$next")
        if (nextConfig.exists()) batch.set(nextRef, stampNext, SetOptions.merge())
        else {
            val active = members.filter { it.status == "active" }.map { it.id }.toSet()
            val copy = (configDoc.data.orEmpty() - "actualCash").toMutableMap()
            copy["members"] = c.members.filterKeys { it in active }
                .mapValues { mapOf("name" to it.value.name, "days" to daysIn(next), "custom" to it.value.custom) }
            copy.putAll(stampNext)
            batch.set(nextRef, copy)
        }
        batch.commit().await()
    }

    /** Active members not yet in this month's list. */
    fun missing() = members.filter { it.status == "active" && it.id !in config?.members.orEmpty() }

    private fun memberDays(m: Member): Int {
        val joined = today(if (m.createdAt > 0) m.createdAt else System.currentTimeMillis())
        return if (joined.ym == ym) daysIn(ym) - joined.day + 1 else daysIn(ym)
    }

    /** New month = copy of the previous month's settings plus current active members. */
    fun prepareMonth() {
        val from = config ?: previous?.copy(members = emptyMap(), openingCash = 0, actualCash = null) ?: MonthConfig()
        val added = missing().associate { it.id to MonthMember(it.name, memberDays(it), 1) }
        save(from.copy(members = from.members + added))
    }

    fun save(c: MonthConfig) {
        val log = Tenant.col("audit_logs").document()
        val data = mutableMapOf<String, Any>(
            "members" to c.members.mapValues { mapOf("name" to it.value.name, "days" to it.value.days, "custom" to it.value.custom,
                "hideMoney" to it.value.hideMoney, "hideRice" to it.value.hideRice) },
            "charges" to c.charges.map {
                mapOf("id" to it.id, "name" to it.name, "category" to it.category, "amount" to it.amount,
                    "basis" to it.basis, "rule" to it.rule, "active" to it.active)
            },
            "weights" to c.weights, "budget" to c.budget, "dueDay" to c.dueDay, "openingCash" to c.openingCash, "riceUnit" to c.riceUnit,
            "lastAuditId" to log.id, "updatedBy" to me.id, "updatedAt" to FieldValue.serverTimestamp()
        )
        c.actualCash?.let { data["actualCash"] = it }
        db.batch()
            .set(log, mapOf("action" to "month_config", "targetId" to "$ym", "after" to data.filterKeys { it != "updatedAt" },
                "createdBy" to me.id, "createdAt" to FieldValue.serverTimestamp()))
            .set(Tenant.col("month_configs").document("$ym"), data)
            .commit().addOnFailureListener(::fail)
    }

    fun setOpening(uid: String, amount: Long) {
        Tenant.col("opening_balances").document("${ym}_$uid").set(mapOf(
            "ym" to ym, "uid" to uid, "amount" to amount, "createdBy" to me.id, "createdAt" to FieldValue.serverTimestamp()
        )).addOnFailureListener(::fail)
    }

    /** Money for month [month]. Only the Controller's own entry is verified at once. */
    fun pay(uid: String, name: String, month: Int, amount: Long, method: String, note: String) {
        Tenant.col("payments").add(mapOf(
            "uid" to uid, "name" to name, "ym" to month, "day" to today().day, "amount" to amount, "method" to method,
            "note" to note, "status" to if (isManager) "verified" else "pending", "dispute" to "", "reply" to "",
            "createdBy" to me.id, "createdByName" to me.name, "createdAt" to FieldValue.serverTimestamp()
        )).addOnFailureListener(::fail)
    }

    private fun update(p: Payment, data: Map<String, Any>) {
        Tenant.col("payments").document(p.id).update(data).addOnFailureListener(::fail)
    }
    fun decide(p: Payment, status: String, reason: String = "") {
        update(p, mapOf("status" to status, "reason" to reason, "decidedBy" to me.id, "decidedAt" to FieldValue.serverTimestamp()))
        if (p.uid != me.id) Push.notifyUser(p.uid,
            if (status == "verified") "পেমেন্ট গ্রহণ করা হয়েছে" else "পেমেন্ট গ্রহণ হয়নি",
            "৳${p.amount}" + if (status == "verified" || reason.isBlank()) "" else " · $reason")
    }
    fun dispute(p: Payment, text: String) = update(p, mapOf("dispute" to text))
    fun reply(p: Payment, text: String) = update(p, mapOf("reply" to text, "repliedByName" to me.name))

    fun close() { (base + monthly).forEach { it.remove() } }
}
