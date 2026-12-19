package com.jayveerraj.gallery.data

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore

/** One photo or video. Only plain values, so the grouping logic can be unit tested on the JVM. */
data class MediaItem(
    /** MediaStore row id: images and videos share one table, so ids never clash. -1 for [contentUri] items. */
    val id: Long,
    val isVideo: Boolean,
    val name: String,
    val mimeType: String,
    /** When the photo was taken, or when the file last changed if the camera didn't record it. */
    val dateMillis: Long,
    /** Changes when the file is edited, so its thumbnail is loaded again. */
    val modifiedSeconds: Long = 0,
    val sizeBytes: Long = 0,
    val width: Int = 0,
    val height: Int = 0,
    val durationMillis: Long = 0,
    /** The folder the file is in (MediaStore's "bucket"). */
    val albumId: Long = 0,
    val albumName: String = "",
    /** Folder path from the storage root, like `DCIM/Camera/`. */
    val relativePath: String = "",
    /** Only for items in the bin: when Android deletes them for good. */
    val expiresMillis: Long = 0,
    /** Set for a file another app asked to open, which may not be in MediaStore. */
    val contentUri: String? = null,
) {
    val uri: Uri
        get() = contentUri?.let(Uri::parse) ?: ContentUris.withAppendedId(collectionUri(isVideo), id)

    /** Other apps' files opened with "Open with" can't be deleted or edited from here. */
    val isInLibrary: Boolean get() = contentUri == null
}

fun collectionUri(video: Boolean): Uri =
    if (video) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)

/** A folder with photos or videos in it. */
data class Album(
    val id: Long,
    val name: String,
    val cover: MediaItem,
    val count: Int,
)
