package com.jayveerraj.gallery.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/**
 * Reads where a photo or video was taken from the file itself (EXIF GPS for photos, the location
 * tag for videos). Android hides these unless the app has ACCESS_MEDIA_LOCATION and asks for the
 * original file with [MediaStore.setRequireOriginal].
 */
class LocationReader(context: Context) {
    private val appContext = context.applicationContext

    fun read(item: MediaItem): GeoPoint? = runCatching {
        val original = MediaStore.setRequireOriginal(item.uri)
        if (item.isVideo) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(appContext, original)
                parseIso6709(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION))
            } finally {
                retriever.release()
            }
        } else {
            appContext.contentResolver.openFileDescriptor(original, "r")?.use { file ->
                ExifInterface(file.fileDescriptor).latLong?.let { validPoint(it[0], it[1]) }
            }
        }
    }.getOrNull()
}

/** What was found in one file, remembered so it is only read again after the file changes. */
data class LocationEntry(val modifiedSeconds: Long, val point: GeoPoint?)

/**
 * Remembers found locations in the app's private storage, so only new and edited photos are read.
 * Only id, date changed and position are kept; nothing leaves the phone.
 */
class LocationStore(context: Context) {
    private val file = File(context.applicationContext.noBackupFilesDir, "locations.bin")

    fun load(): MutableMap<Long, LocationEntry> {
        val entries = HashMap<Long, LocationEntry>()
        runCatching {
            DataInputStream(file.inputStream().buffered()).use { input ->
                if (input.readInt() != VERSION) return entries
                repeat(input.readInt()) {
                    val id = input.readLong()
                    val modified = input.readLong()
                    val lat = input.readDouble()
                    val lon = input.readDouble()
                    entries[id] = LocationEntry(modified, if (lat.isNaN()) null else GeoPoint(lat, lon))
                }
            }
        }
        return entries
    }

    fun save(entries: Map<Long, LocationEntry>) {
        val temp = File(file.parentFile, "${file.name}.tmp")
        DataOutputStream(temp.outputStream().buffered()).use { output ->
            output.writeInt(VERSION)
            output.writeInt(entries.size)
            for ((id, entry) in entries) {
                output.writeLong(id)
                output.writeLong(entry.modifiedSeconds)
                output.writeDouble(entry.point?.lat ?: Double.NaN)
                output.writeDouble(entry.point?.lon ?: Double.NaN)
            }
        }
        temp.renameTo(file)
    }

    private companion object {
        const val VERSION = 1
    }
}

/** Favourite photos, kept by the app: one tap, no Android confirmation, works on Android 10 too. */
class FavouritesStore(context: Context) {
    private val file = File(context.applicationContext.noBackupFilesDir, "favourites.txt")

    fun load(): Set<Long> = runCatching { file.readLines().mapNotNullTo(HashSet()) { it.trim().toLongOrNull() } }
        .getOrDefault(emptySet())

    fun save(ids: Set<Long>) {
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(ids.joinToString("\n"))
        temp.renameTo(file)
    }
}
