package com.jayveerraj.gallery.data

import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import android.provider.OpenableColumns
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Reads photos and videos from Android's media library (MediaStore). Nothing is copied or cached. */
class MediaStoreSource(context: Context) {
    private val resolver: ContentResolver = context.applicationContext.contentResolver

    /** Every photo and video the app may see, newest first. */
    fun loadLibrary(): List<MediaItem> = (query(video = false) + query(video = true)).sortedWith(newestFirst)

    /** Items in Android's bin (Android 11 and newer), the ones deleted most recently first. */
    fun loadBin(): List<MediaItem> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        return (query(video = false, trashed = true) + query(video = true, trashed = true))
            .sortedByDescending { it.expiresMillis }
    }

    /** Emits whenever a photo or video is added, changed, moved to the bin or deleted, by any app. */
    fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        resolver.registerContentObserver(collectionUri(video = false), true, observer)
        resolver.registerContentObserver(collectionUri(video = true), true, observer)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }

    /** A file another app asked to open. Its name and size come from that app, when it shares them. */
    fun describeExternal(uri: Uri, mimeType: String?): MediaItem {
        var name = uri.lastPathSegment.orEmpty()
        var size = 0L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getStringOrNull(OpenableColumns.DISPLAY_NAME)?.let { name = it }
                    size = c.getLongOrZero(OpenableColumns.SIZE)
                }
            }
        }
        val type = mimeType?.takeIf { it.contains('/') && !it.endsWith("/*") } ?: resolver.getType(uri).orEmpty()
        return MediaItem(
            id = -1,
            isVideo = type.startsWith("video/"),
            name = name,
            mimeType = type,
            dateMillis = 0,
            sizeBytes = size,
            contentUri = uri.toString(),
        )
    }

    private fun query(video: Boolean, trashed: Boolean = false): List<MediaItem> {
        val projection = buildList {
            addAll(BASE_PROJECTION)
            if (trashed) add(MediaColumns.DATE_EXPIRES)
        }.toTypedArray()
        val args = Bundle()
        if (trashed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            args.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
        }
        // A missing volume or a revoked permission means nothing to show, not a crash.
        val cursor = runCatching { resolver.query(collectionUri(video), projection, args, null) }.getOrNull()
            ?: return emptyList()
        return cursor.use { c ->
            val items = ArrayList<MediaItem>(c.count)
            val id = c.getColumnIndexOrThrow(MediaColumns._ID)
            while (c.moveToNext()) {
                val modified = c.getLongOrZero(MediaColumns.DATE_MODIFIED)
                items += MediaItem(
                    id = c.getLong(id),
                    isVideo = video,
                    name = c.getStringOrNull(MediaColumns.DISPLAY_NAME).orEmpty(),
                    mimeType = c.getStringOrNull(MediaColumns.MIME_TYPE).orEmpty(),
                    dateMillis = effectiveDateMillis(
                        c.getLongOrZero(MediaColumns.DATE_TAKEN),
                        modified,
                        c.getLongOrZero(MediaColumns.DATE_ADDED),
                    ),
                    modifiedSeconds = modified,
                    sizeBytes = c.getLongOrZero(MediaColumns.SIZE),
                    width = c.getLongOrZero(MediaColumns.WIDTH).toInt(),
                    height = c.getLongOrZero(MediaColumns.HEIGHT).toInt(),
                    durationMillis = c.getLongOrZero(MediaColumns.DURATION),
                    albumId = c.getLongOrZero(MediaColumns.BUCKET_ID),
                    albumName = c.getStringOrNull(MediaColumns.BUCKET_DISPLAY_NAME).orEmpty(),
                    relativePath = c.getStringOrNull(MediaColumns.RELATIVE_PATH).orEmpty(),
                    expiresMillis = if (trashed) c.getLongOrZero(MediaColumns.DATE_EXPIRES) * 1000 else 0,
                )
            }
            items
        }
    }

    private companion object {
        val BASE_PROJECTION = listOf(
            MediaColumns._ID,
            MediaColumns.DISPLAY_NAME,
            MediaColumns.MIME_TYPE,
            MediaColumns.DATE_TAKEN,
            MediaColumns.DATE_MODIFIED,
            MediaColumns.DATE_ADDED,
            MediaColumns.SIZE,
            MediaColumns.WIDTH,
            MediaColumns.HEIGHT,
            MediaColumns.DURATION,
            MediaColumns.BUCKET_ID,
            MediaColumns.BUCKET_DISPLAY_NAME,
            MediaColumns.RELATIVE_PATH,
        )
    }
}

private fun Cursor.getStringOrNull(column: String): String? {
    val index = getColumnIndex(column)
    return if (index < 0 || isNull(index)) null else getString(index)
}

private fun Cursor.getLongOrZero(column: String): Long {
    val index = getColumnIndex(column)
    return if (index < 0 || isNull(index)) 0 else getLong(index)
}
