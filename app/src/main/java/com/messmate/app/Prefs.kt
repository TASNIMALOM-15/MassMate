package com.messmate.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** Accent palette: light primary / light tint / light on-tint / dark primary. */
data class Accent(val name: Int, val lp: Color, val tint: Color, val onTint: Color, val dp: Color)

val ACCENTS = listOf(
    Accent(R.string.acc_turquoise, Color(0xFF007B73), Color(0xFFCCFFFB), Color(0xFF004F3D), Color(0xFFC0FFF9)),
    Accent(R.string.acc_blue, Color(0xFF1565C0), Color(0xFFD6E6FF), Color(0xFF0B2F66), Color(0xFFA8CBFF)),
    Accent(R.string.acc_purple, Color(0xFF6A3FB5), Color(0xFFE9DDFF), Color(0xFF2E1065), Color(0xFFD0BCFF)),
    Accent(R.string.acc_orange, Color(0xFFC25E00), Color(0xFFFFE3C7), Color(0xFF5A2A00), Color(0xFFFFB877)),
    Accent(R.string.acc_pink, Color(0xFFB4236B), Color(0xFFFFD9EA), Color(0xFF5E0A38), Color(0xFFFFADD2)),
)

/** App-wide preferences (persisted in SharedPreferences, observable by Compose). */
object Prefs {
    private var sp: android.content.SharedPreferences? = null
    var themeMode by mutableIntStateOf(0); private set   // 0 system, 1 light, 2 dark, 3 AMOLED dark
    var accent by mutableIntStateOf(0); private set
    var fontScale by mutableFloatStateOf(1f); private set
    var currency by mutableIntStateOf(0); private set    // 0 ৳, 1 Tk, 2 BDT
    var digits by mutableIntStateOf(0); private set      // 0 auto, 1 English, 2 বাংলা
    var grouping by mutableIntStateOf(0); private set    // 0 none, 1 1,000, 2 South-Asian 1,00,000

    /** বাজেট (paisa, এই ডিভাইসে সংরক্ষিত): মাসিক মোট ও ক্যাটাগরি-ভিত্তিক। 0 = নেই। */
    var monthlyBudget by mutableLongStateOf(0L); private set
    var catBudgets by mutableStateOf<Map<String, Long>>(emptyMap()); private set
    fun setBudgets(total: Long, cats: Map<String, Long>) {
        monthlyBudget = total; catBudgets = cats.filterValues { it > 0 }
        sp?.edit()?.putLong("budget", total)?.putString("catBudgets", catBudgets.entries.joinToString(";") { "${it.key}:${it.value}" })?.apply()
    }

    var remMeal by mutableStateOf(false); private set
    var remMealMin by mutableIntStateOf(21 * 60); private set
    var remDuty by mutableStateOf(false); private set
    var remDue by mutableStateOf(false); private set
    fun setRem(meal: Boolean = remMeal, min: Int = remMealMin, duty: Boolean = remDuty, due: Boolean = remDue) {
        remMeal = meal; remMealMin = min; remDuty = duty; remDue = due
        sp?.edit()?.putBoolean("remMeal", meal)?.putInt("remMealMin", min)?.putBoolean("remDuty", duty)?.putBoolean("remDue", due)?.apply()
    }

    var density by mutableIntStateOf(0); private set      // 0 comfortable, 1 compact
    var groupByDate by mutableStateOf(false); private set
    @JvmName("setDensityPref") fun setDensity(v: Int) { density = v; put("density", v) }
    @JvmName("setGroupByDatePref") fun setGroupByDate(v: Boolean) { groupByDate = v; sp?.edit()?.putBoolean("groupDate", v)?.apply() }
    val compact get() = density == 1

    var onboarded by mutableStateOf(true); private set
    @JvmName("setOnboardedPref") fun setOnboarded(v: Boolean = true) { onboarded = v; sp?.edit()?.putBoolean("onboarded", v)?.apply() }

    var haptics by mutableStateOf(true); private set
    @JvmName("setHapticsPref") fun setHaptics(v: Boolean) { haptics = v; sp?.edit()?.putBoolean("haptics", v)?.apply() }

    var mode by mutableIntStateOf(0); private set   // 0 boarder, 1 manager, 2 controller
    @JvmName("setModePref") fun setMode(v: Int) { mode = v; put("mode", v) }

    var amoledCards by mutableStateOf(false); private set   // ডার্কে কার্ডের ভেতরটা পুরো কালো
    @JvmName("setAmoledCardsPref") fun setAmoledCards(v: Boolean) { amoledCards = v; sp?.edit()?.putBoolean("amoledCards", v)?.apply() }

    fun init(c: Context) {
        if (sp != null) return
        val s = c.getSharedPreferences("prefs", Context.MODE_PRIVATE); sp = s
        themeMode = s.getInt("theme", 0).let { if (it == 2 && s.getBoolean("amoled", false)) 3 else it }; accent = s.getInt("accent", 0).coerceIn(ACCENTS.indices)
        fontScale = s.getFloat("font", 1f); currency = s.getInt("cur", 0)
        digits = s.getInt("digits", 0); grouping = s.getInt("group", 0)
        remMeal = s.getBoolean("remMeal", false); remMealMin = s.getInt("remMealMin", 21 * 60)
        remDuty = s.getBoolean("remDuty", false); remDue = s.getBoolean("remDue", false)
        amoledCards = s.getBoolean("amoledCards", false)
        mode = s.getInt("mode", 0)
        haptics = s.getBoolean("haptics", true)
        onboarded = s.getBoolean("onboarded", false)
        density = s.getInt("density", 0); groupByDate = s.getBoolean("groupDate", false)
        monthlyBudget = s.getLong("budget", 0L)
        catBudgets = s.getString("catBudgets", "").orEmpty().split(";").mapNotNull {
            it.split(":").takeIf { p -> p.size == 2 }?.let { p -> p[1].toLongOrNull()?.let { v -> p[0] to v } }
        }.toMap()
    }
    private fun put(k: String, v: Int) { sp?.edit()?.putInt(k, v)?.apply() }
    fun setTheme(v: Int) { themeMode = v; put("theme", v) }
    @JvmName("setAccentPref") fun setAccent(v: Int) { accent = v; put("accent", v) }
    fun setFont(v: Float) { fontScale = v; sp?.edit()?.putFloat("font", v)?.apply() }
    @JvmName("setCurrencyPref") fun setCurrency(v: Int) { currency = v; put("cur", v) }
    @JvmName("setDigitsPref") fun setDigits(v: Int) { digits = v; put("digits", v) }
    @JvmName("setGroupingPref") fun setGrouping(v: Int) { grouping = v; put("group", v) }

    val symbol get() = arrayOf("৳", "Tk ", "BDT ")[currency]
}

private fun group(s: String, mode: Int): String {
    if (mode == 0 || s.length <= 3) return s
    val head = s.dropLast(3); val tail = s.takeLast(3)
    val size = if (mode == 2) 2 else 3
    return head.reversed().chunked(size).joinToString(",").reversed() + "," + tail
}

private fun bnDigits(s: String) = s.map { if (it in '0'..'9') '\u09E6' + (it - '0') else it }.joinToString("")

/** Money formatter honouring currency, grouping and digit preferences. */
fun formatMoney(v: Long, symbol: Boolean = true): String {
    val a = kotlin.math.abs(v)
    val frac = if (a % 100 == 0L) "" else "." + (a % 100).toString().padStart(2, '0')
    var num = group((a / 100).toString(), Prefs.grouping) + frac
    val bn = when (Prefs.digits) {
        1 -> false; 2 -> true
        else -> java.util.Locale.getDefault().language == "bn"
    }
    if (bn) num = bnDigits(num)
    return (if (v < 0) "-" else "") + (if (symbol) Prefs.symbol else "") + num
}
