package com.messmate.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private val avatarCache = HashMap<String, Bitmap>()

/** গোল প্রোফাইল ছবি; ছবি না থাকলে নামের প্রথম অক্ষর। */
@Composable
fun Avatar(m: Member, receiptUrl: String, size: Dp = 44.dp) {
    var bmp by remember(m.photoId) { mutableStateOf(avatarCache[m.photoId]) }
    LaunchedEffect(m.photoId, receiptUrl) {
        if (m.photoId.isNotBlank() && receiptUrl.isNotBlank() && bmp == null) {
            bmp = try { Receipts.load(receiptUrl, m.photoId).also { avatarCache[m.photoId] = it } } catch (_: Exception) { null }
        }
    }
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(m.name.trim().take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}

/** প্রোফাইলে ছবি বদলানো: বড় ছবি নিজে থেকে ছোট (৫১২px) করে আপলোড হয়। */
@Composable
fun ProfilePhoto(vm: AppViewModel, me: Member, receiptUrl: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null && receiptUrl.isNotBlank()) scope.launch {
            busy = true
            try { vm.savePhoto(Receipts.upload(ctx, receiptUrl, uri, 512, 75)) } catch (e: Exception) { vm.message = e.localizedMessage.orEmpty() }
            busy = false
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Avatar(me, receiptUrl, 72.dp)
        FlowOutlinedButton({ pick.launch("image/*") }, enabled = !busy && receiptUrl.isNotBlank()) {
            Text(stringResource(if (busy) R.string.uploading else R.string.change_photo))
        }
    }
}
