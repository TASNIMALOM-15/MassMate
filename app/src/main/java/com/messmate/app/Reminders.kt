package com.messmate.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.util.Calendar
import java.util.TimeZone

/** লোকাল রিমাইন্ডার (AlarmManager, অতিরিক্ত লাইব্রেরি ছাড়া): মিল, বাজারের ডিউটি, বিল জমার দিন। */
object Reminders {
    private const val CHANNEL = "reminders"
    private const val MEAL = 1
    private const val DUE = 2
    private const val DUTY = 100 // + day

    private fun cal(month: Int, day: Int, minute: Int) = Calendar.getInstance(TimeZone.getTimeZone("Asia/Dhaka")).apply {
        clear(); set(month / 100, month % 100 - 1, day, minute / 60, minute % 60)
    }

    private fun intent(c: Context, code: Int, title: String, text: String, repeatDaily: Boolean = false) =
        PendingIntent.getBroadcast(c, code, Intent(c, ReminderReceiver::class.java)
            .putExtra("code", code).putExtra("title", title).putExtra("text", text).putExtra("daily", repeatDaily),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun set(c: Context, code: Int, at: Long, title: String, text: String, daily: Boolean = false) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(c, code, title, text, daily))
    }

    private fun cancel(c: Context, code: Int) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(intent(c, code, "", ""))
    }

    fun channel(c: Context) {
        c.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, c.getString(R.string.reminders), NotificationManager.IMPORTANCE_DEFAULT))
    }

    /** পরবর্তী [minute] সময়ে (আজ বা কাল) মিল রিমাইন্ডার। */
    fun scheduleMeal(c: Context) {
        if (!Prefs.remMeal) { cancel(c, MEAL); return }
        val now = System.currentTimeMillis()
        val t = cal(today().ym, today().day, Prefs.remMealMin)
        if (t.timeInMillis <= now) t.add(Calendar.DAY_OF_MONTH, 1)
        set(c, MEAL, t.timeInMillis, c.getString(R.string.rem_meal_title), c.getString(R.string.rem_meal_text), true)
    }

    /** অ্যাপ খুললে/ডেটা বদলালে: ডিউটি ও বিলের অ্যালার্ম নতুন করে বসায়। */
    fun sync(c: Context, duties: List<Int>, dueDay: Int?) {
        channel(c)
        scheduleMeal(c)
        val now = today(); val ms = System.currentTimeMillis()
        for (d in 1..31) cancel(c, DUTY + d)
        if (Prefs.remDuty) duties.filter { it >= now.day }.forEach { d ->
            val t = cal(now.ym, d, 8 * 60)
            if (t.timeInMillis > ms) set(c, DUTY + d, t.timeInMillis, c.getString(R.string.rem_duty_title), c.getString(R.string.rem_duty_text))
        }
        cancel(c, DUE)
        if (Prefs.remDue && dueDay != null) {
            var ym = now.ym
            var t = cal(ym, dueDay.coerceAtMost(daysIn(ym)), 9 * 60)
            if (t.timeInMillis <= ms) { ym = shiftMonth(ym, 1); t = cal(ym, dueDay.coerceAtMost(daysIn(ym)), 9 * 60) }
            set(c, DUE, t.timeInMillis, c.getString(R.string.rem_due_title), c.getString(R.string.rem_due_text))
        }
    }

    fun show(c: Context, code: Int, title: String, text: String) {
        channel(c)
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_notif).setContentTitle(title)
            .setContentText(text).setAutoCancel(true).setContentIntent(open).build()
        try { NotificationManagerCompat.from(c).notify(code, n) } catch (_: SecurityException) { }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val code = i.getIntExtra("code", 0)
        Prefs.init(c.applicationContext)
        Reminders.show(c, code, i.getStringExtra("title").orEmpty(), i.getStringExtra("text").orEmpty())
        if (i.getBooleanExtra("daily", false)) Reminders.scheduleMeal(c)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED) { Prefs.init(c.applicationContext); Reminders.scheduleMeal(c) }
    }
}
