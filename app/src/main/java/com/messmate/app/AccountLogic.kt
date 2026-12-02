package com.messmate.app

/** Pure accounting engine. All money in paisa; weighted meals in hundredths. */
data class Charge(
    val id: String, val name: String = "", val category: String, val amount: Long,
    val basis: String = "member", /* member | mess */ val rule: String = "equal", /* equal | meal | days | custom */
    val active: Boolean = true
)

val DEFAULT_CHARGES = listOf(
    Charge("rent", category = "rent", amount = 80_000),
    Charge("electricity", category = "electricity", amount = 15_000),
    Charge("wifi", category = "wifi", amount = 5_000),
    Charge("maid", category = "maid", amount = 20_000),
    Charge("bhushi", category = "bhushi", amount = 15_000)
)

data class Person(val uid: String, val weighted: Long, val days: Int, val custom: Long)

data class Bill(
    val weighted: Long, val meal: Long,
    val charges: List<Pair<Charge, Long>>, val others: List<Pair<String, Long>>
) {
    val total get() = meal + charges.sumOf { it.second } + others.sumOf { it.second }
}

data class Account(
    val mealCost: Long, val totalWeighted: Long, val bills: Map<String, Bill>,
    /** Money that could not be assigned to anyone (e.g. food bought but no meals yet). */
    val undistributed: Long
) {
    /** paisa per 1.00 weighted meal */
    val rate get() = if (totalWeighted == 0L) 0L else (mealCost * 100 + totalWeighted / 2) / totalWeighted
}

/** Splits [total] by [weights] so the parts add up to exactly [total] (largest remainder). */
fun split(total: Long, weights: List<Long>): List<Long> {
    val sum = weights.sum()
    if (sum <= 0) return weights.map { 0L }
    val parts = weights.map { total * it / sum }.toMutableList()
    val left = (total - parts.sum()).toInt()
    weights.indices.sortedByDescending { total * weights[it] % sum }.take(left).forEach { parts[it] += 1L }
    return parts
}

/**
 * Meal-category spending is shared by weighted meals. Fixed charges are billed by their rule.
 * Other spending is billed (equally) only if no active charge covers its category, so nothing counts twice.
 */
fun calculate(people: List<Person>, charges: List<Charge>, spent: Map<String, Long>, mealCategories: Set<String>): Account {
    val list = people.sortedBy { it.uid }
    var lost = 0L
    fun share(amount: Long, weights: List<Long>): List<Long> =
        split(amount, weights).also { lost += amount - it.sum() }

    val mealCost = spent.filterKeys { it in mealCategories }.values.sum()
    val meals = share(mealCost, list.map { it.weighted })
    val active = charges.filter { it.active }
    val charged = active.map { c ->
        c to if (c.basis == "member") list.map { c.amount } else share(c.amount, list.map {
            when (c.rule) {
                "meal" -> it.weighted
                "days" -> it.days.toLong()
                "custom" -> it.custom
                else -> 1L
            }
        })
    }
    val covered = active.map { it.category }.toSet()
    val others = spent.filter { it.key !in mealCategories && it.key !in covered && it.value > 0 }
        .toSortedMap().map { (category, amount) -> category to share(amount, list.map { 1L }) }

    val bills = list.mapIndexed { i, p ->
        p.uid to Bill(p.weighted, meals[i], charged.map { it.first to it.second[i] }, others.map { it.first to it.second[i] })
    }.toMap()
    return Account(mealCost, list.sumOf { it.weighted }, bills, lost)
}

/** Positive = due, negative = advance. */
fun balance(opening: Long, total: Long, paid: Long) = opening + total - paid
fun expectedCash(opening: Long, received: Long, spent: Long) = opening + received - spent
fun parseSigned(s: String): Long? = s.trim().let { t ->
    if (t.startsWith("-")) parseMoney(t.drop(1))?.let { -it } else parseMoney(t)
}
