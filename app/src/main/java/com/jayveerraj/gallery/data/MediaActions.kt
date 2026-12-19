package com.jayveerraj.gallery.data

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.annotation.RequiresApi
import com.jayveerraj.gallery.R

/** Things done to photos through Android or other apps. The app itself never writes to a photo. */
object MediaActions {
    fun share(context: Context, items: List<MediaItem>) {
        if (items.isEmpty()) return
        val uris = ArrayList(items.map { it.uri })
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        intent.type = shareMimeType(items)
        // ClipData carries the read grant for every file, not just the first.
        intent.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startChooser(intent)
    }

    /** Opens the photo in an editor app; the edited copy shows up in the gallery by itself. */
    fun edit(context: Context, item: MediaItem) {
        val intent = Intent(Intent.ACTION_EDIT)
            .setDataAndType(item.uri, item.mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        context.startChooser(intent)
    }

    /** "Set as" wallpaper, contact photo and so on. */
    fun setAs(context: Context, item: MediaItem) {
        val intent = Intent(Intent.ACTION_ATTACH_DATA)
            .setDataAndType(item.uri, item.mimeType)
            .putExtra("mimeType", item.mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startChooser(intent)
    }

    /** Asks Android to move items to its bin, or back out of it. Android shows the confirmation. */
    @RequiresApi(Build.VERSION_CODES.R)
    fun binRequest(context: Context, items: List<MediaItem>, toBin: Boolean): IntentSender =
        MediaStore.createTrashRequest(context.contentResolver, items.map { it.uri }, toBin).intentSender

    /** Asks Android to delete items for good. Android shows the confirmation. */
    @RequiresApi(Build.VERSION_CODES.R)
    fun deleteRequest(context: Context, items: List<MediaItem>): IntentSender =
        MediaStore.createDeleteRequest(context.contentResolver, items.map { it.uri }).intentSender

    /** Android 10 has no bin: deletes right away (the app asks first). Returns how many were deleted. */
    fun deleteNow(context: Context, items: List<MediaItem>): Int = items.sumOf { item ->
        runCatching { context.contentResolver.delete(item.uri, null, null) }.getOrDefault(0)
    }

    private fun Context.startChooser(intent: Intent) {
        try {
            startActivity(Intent.createChooser(intent, null))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_app_found, Toast.LENGTH_SHORT).show()
        }
    }
}

/** The narrowest type that covers every item, so receiving apps know what they get. */
fun shareMimeType(items: List<MediaItem>): String {
    val types = items.map { it.mimeType }.distinct()
    return when {
        types.size == 1 && types[0].isNotEmpty() -> types[0]
        items.all { !it.isVideo } -> "image/*"
        items.all { it.isVideo } -> "video/*"
        else -> "*/*"
    }
}
