package com.messmate.app

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

/** Pure date and meal maths; no Android or Firebase types. Must match firestore.rules. */
val SLOT_IDS = listOf("breakfast", "lunch", "dinner", "extra1", "extra2")

/** weight and rice are stored as hundredths (50 = 0.5). Deadline: [before] days earlier at [minute] of day. */
data class Slot(
    val id: String, val name: String = "", val enabled: Boolean = false,
    val weight: Int = 100, val rice: Int = 100, val before: Int = 0, val minute: Int = 480
)

val DEFAULT_SLOTS = listOf(
    Slot("breakfast", enabled = true, weight = 50, rice = 50, before = 1, minute = 22 * 60),
    Slot("lunch", enabled = true, minute = 8 * 60),
    Slot("dinner", enabled = true, minute = 15 * 60),
    Slot("extra1"), Slot("extra2")
)

/** ym = year * 100 + month */
data class Day(val ym: Int, val day: Int) : Comparable<Day> {
    val key get() = day.toString().padStart(2, '0')
    private val order get() = ym * 100 + day
    override fun compareTo(other: Day) = order.compareTo(other.order)
}

private fun calendar() = GregorianCalendar(TimeZone.getTimeZone("Asia/Dhaka"))
private fun Calendar.toDay() = Day(get(Calendar.YEAR) * 100 + get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH))
private fun monthStart(ym: Int) = calendar().apply { clear(); set(ym / 100, ym % 100 - 1, 1) }

fun today(now: Long = System.currentTimeMillis()) = calendar().apply { timeInMillis = now }.toDay()
fun tomorrow(now: Long = System.currentTimeMillis()) = today(now + 86_400_000L)
fun daysIn(ym: Int) = monthStart(ym).getActualMaximum(Calendar.DAY_OF_MONTH)
/** 0 = Saturday */
fun firstColumn(ym: Int) = monthStart(ym).get(Calendar.DAY_OF_WEEK) % 7
fun shiftMonth(ym: Int, by: Int) = monthStart(ym).apply { add(Calendar.MONTH, by) }.toDay().ym

fun isOpen(d: Day, slot: Slot, now: Long = System.currentTimeMillis()): Boolean =
    d > today(now - slot.minute * 60_000L + slot.before * 86_400_000L)

/** slot id -> day key -> number of meals (1 = self, more = guests) */
typealias Meals = Map<String, Map<String, Int>>

fun Meals.count(slot: String, dayKey: String) = this[slot]?.get(dayKey) ?: 0
fun Meals.total(slot: String, upTo: Int = 31) =
    this[slot].orEmpty().filterKeys { it.toInt() <= upTo }.values.sum()
fun Meals.weighted(slots: List<Slot>) = slots.sumOf { total(it.id) * it.weight }
/** Rice in hundredths of a glass, counting only days up to [now]. */
fun Meals.rice(ym: Int, slots: List<Slot>, now: Day): Int {
    val upTo = when { ym < now.ym -> 31; ym == now.ym -> now.day; else -> 0 }
    return slots.sumOf { total(it.id, upTo) * it.rice }
}

fun hundredths(v: Int): String {
    val a = kotlin.math.abs(v)
    val frac = (a % 100).toString().padStart(2, '0').trimEnd('0')
    return (if (v < 0) "-" else "") + (a / 100) + if (frac.isEmpty()) "" else ".$frac"
}

fun parseHundredths(s: String): Int? = s.trim().toBigDecimalOrNull()
    ?.takeIf { it.signum() >= 0 && it.toDouble() <= 10000 }?.movePointRight(2)?.toInt()
