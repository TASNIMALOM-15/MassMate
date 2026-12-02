package com.messmate.app

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import java.io.File

/** নিজের হিসাব PDF বা Excel (CSV) আকারে শেয়ার। */
object Export {
    private fun rows(c: Context, store: AccountStore, f: MyFigures, pays: List<Payment>): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        out += c.getString(R.string.ov_money) to ""
        out += c.getString(R.string.deposit) to taka(f.deposit)
        out += c.getString(R.string.ov_spent) to taka(f.spent)
        out += c.getString(R.string.ov_in_hand) to taka(f.inHand)
        out += c.getString(R.string.ov_meal_charge) to taka(f.mealCharge)
        f.charges.forEach { out += it.first to (taka(it.second) + " / " + taka(it.third)) }
        out += c.getString(R.string.ov_given_back) to taka(f.givenBack)
        out += c.getString(R.string.rice) to ""
        out += c.getString(R.string.deposit) to hundredths(f.riceDeposit)
        out += c.getString(R.string.ov_eaten) to hundredths(f.riceEaten)
        out += c.getString(R.string.ov_in_hand) to hundredths(f.riceInHand)
        out += c.getString(R.string.ov_deposits_out) to ""
        pays.forEach { out += "${it.day}/${it.ym % 100} ${it.note}".trim() to taka(it.amount) }
        return out
    }

    private fun share(c: Context, file: File, mime: String) {
        val uri = FileProvider.getUriForFile(c, c.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        c.startActivity(Intent.createChooser(send, file.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun file(c: Context, ext: String, store: AccountStore) =
        File(File(c.cacheDir, "exports").also { it.mkdirs() }, "MessMate_${store.ym}_${store.me.name.replace(' ', '_')}.$ext")

    fun csv(c: Context, store: AccountStore, f: MyFigures, pays: List<Payment>, monthName: String) {
        val file = file(c, "csv", store)
        val text = "\uFEFF" + (listOf(monthName to store.me.name) + rows(c, store, f, pays))
            .joinToString("\n") { "\"" + it.first.replace("\"", "\"\"") + "\",\"" + it.second.replace("\"", "\"\"") + "\"" }
        file.writeText(text)
        share(c, file, "text/csv")
    }

    fun pdf(c: Context, store: AccountStore, meal: MealStore, f: MyFigures, pays: List<Payment>, monthName: String) {
        val doc = PdfDocument()
        val paint = Paint().apply { textSize = 12f; isAntiAlias = true }
        val bold = Paint(paint).apply { typeface = Typeface.DEFAULT_BOLD }
        val right = Paint(paint).apply { textAlign = Paint.Align.RIGHT }
        var n = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, n).create())
        var y = 60f
        page.canvas.drawText("MessMate · " + monthName, 40f, y, bold.apply { textSize = 18f })
        y += 22f
        page.canvas.drawText(store.me.name, 40f, y, paint); y += 28f
        bold.textSize = 13f
        for ((k, v) in rows(c, store, f, pays)) {
            if (y > 800f) { doc.finishPage(page); n++; page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, n).create()); y = 60f }
            if (v.isEmpty()) { y += 10f; page.canvas.drawText(k, 40f, y, bold) } else {
                page.canvas.drawText(k.take(48), 40f, y, paint); page.canvas.drawText(v, 555f, y, right)
            }
            y += 20f
        }
        doc.finishPage(page)
        val file = file(c, "pdf", store)
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        share(c, file, "application/pdf")
    }
}
