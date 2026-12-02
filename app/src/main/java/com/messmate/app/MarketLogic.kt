package com.messmate.app

/** Money is always paisa (Long); quantities are hundredths. */
data class Item(val name: String, val qty: Long, val unit: String, val price: Long) {
    val total get() = (qty * price + 50) / 100
}

data class Category(val id: String, val name: String = "", val meal: Boolean = false)

val DEFAULT_CATEGORIES = listOf(
    Category("bazar", meal = true), Category("rent"), Category("electricity"), Category("wifi"),
    Category("maid"), Category("bhushi"), Category("maintenance"), Category("cleaning"), Category("other")
)

data class Expense(
    val id: String, val ym: Int, val day: Int, val category: String, val items: List<Item>, val total: Long,
    val payment: String, val note: String, val shopperId: String, val shopperName: String,
    val receiptId: String, val status: String, val replaces: String, val replacedBy: String,
    val reason: String, val createdBy: String, val createdByName: String, val at: Long
) {
    /** True if the stored total does not equal the sum of the lines (shown to everyone). */
    val mismatch get() = total != items.sumOf { it.total }
}

/** Only approved entries count. */
fun List<Expense>.counted() = filter { it.status == "approved" }
fun List<Expense>.sum() = counted().sumOf { it.total }

fun taka(v: Long): String = formatMoney(v)

fun parseMoney(s: String): Long? = s.trim().toBigDecimalOrNull()
    ?.takeIf { it.signum() >= 0 && it.toDouble() <= 10_000_000 && it.scale() <= 2 }
    ?.movePointRight(2)?.toLong()

fun plain(v: Long) = formatMoney(v, symbol = false)
