package com.messmate.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb

/** হোম স্ক্রিন উইজেট: এই মাসের খরচ, আজকের মিল, পরবর্তী ডিউটি। অ্যাপ ডেটা বদলালে SharedPreferences-এ লিখে উইজেট আপডেট করে। */
class MessWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = render(c, m, ids)

    companion object {
        private fun sp(c: Context) = c.getSharedPreferences("widget", Context.MODE_PRIVATE)

        fun save(c: Context, spent: Long, on: Int, total: Int, duty: Int) {
            sp(c).edit().putLong("spent", spent).putInt("on", on).putInt("total", total).putInt("duty", duty)
                .putInt("ym", today().ym).apply()
            val m = AppWidgetManager.getInstance(c)
            render(c, m, m.getAppWidgetIds(ComponentName(c, MessWidget::class.java)))
        }

        private fun render(c: Context, m: AppWidgetManager, ids: IntArray) {
            if (ids.isEmpty()) return
            Prefs.init(c.applicationContext)
            val s = sp(c)
            val fresh = s.getInt("ym", 0) == today().ym
            val v = RemoteViews(c.packageName, R.layout.widget_mess)
            v.setInt(R.id.w_bg, "setColorFilter", ACCENTS[Prefs.accent].lp.toArgb())
            v.setTextViewText(R.id.w_title, c.getString(R.string.widget_month))
            v.setTextViewText(R.id.w_spent, if (fresh) taka(s.getLong("spent", 0L)) else "—")
            v.setTextViewText(R.id.w_meals, if (fresh) c.getString(R.string.widget_meals, s.getInt("on", 0), s.getInt("total", 0)) else "")
            val duty = s.getInt("duty", 0)
            v.setTextViewText(R.id.w_duty, if (fresh && duty > 0) c.getString(R.string.widget_duty, duty) else "")
            v.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            ids.forEach { m.updateAppWidget(it, v) }
        }
    }
}
