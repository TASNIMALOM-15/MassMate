package com.messmate.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** Receipts live in the mess Google Drive, reached only through the Apps Script (no key in the APK). */
object Receipts {
    suspend fun call(url: String, body: JSONObject): JSONObject {
        body.put("token", FirebaseAuth.getInstance().currentUser!!.getIdToken(false).await().token)
        return withContext(Dispatchers.IO) {
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.requestMethod = "POST"
                c.doOutput = true
                c.connectTimeout = 20_000
                c.readTimeout = 60_000
                c.setRequestProperty("Content-Type", "text/plain")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                val result = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                if (result.has("error")) error(result.getString("error"))
                result
            } finally { c.disconnect() }
        }
    }

    private fun compress(context: Context, uri: Uri, maxSide: Int = 1600, quality: Int = 70): ByteArray {
        fun open() = context.contentResolver.openInputStream(uri)!!
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, size) }
        var sample = 1
        while (maxOf(size.outWidth, size.outHeight) / sample > maxSide) sample *= 2
        var bitmap = open().use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Cannot read image")
        val degrees = open().use { ExifInterface(it).rotationDegrees }
        if (degrees != 0) bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height,
            Matrix().apply { postRotate(degrees.toFloat()) }, true)
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
    }

    suspend fun upload(context: Context, url: String, uri: Uri, maxSide: Int = 1600, quality: Int = 70): String {
        val bytes = withContext(Dispatchers.IO) { compress(context, uri, maxSide, quality) }
        return call(url, JSONObject().put("action", "upload")
            .put("data", Base64.encodeToString(bytes, Base64.NO_WRAP))).getString("id")
    }

    suspend fun load(url: String, id: String): Bitmap {
        val data = call(url, JSONObject().put("action", "get").put("id", id)).getString("data")
        val bytes = Base64.decode(data, Base64.DEFAULT)
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("Bad image")
    }
}
