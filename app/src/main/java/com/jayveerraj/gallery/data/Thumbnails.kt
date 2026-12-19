package com.jayveerraj.gallery.data

import android.util.Size
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import coil3.size.pxOrElse
import kotlinx.coroutines.runInterruptible

/** Coil model for a grid thumbnail: Android's own cached thumbnail, instead of decoding the full file. */
data class Thumbnail(val item: MediaItem)

/** Loads thumbnails with MediaStore, which also works for videos and keeps them cached on the phone. */
class ThumbnailFetcher(private val thumbnail: Thumbnail, private val options: Options) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val width = options.size.width.pxOrElse { DEFAULT_SIZE }
        val height = options.size.height.pxOrElse { DEFAULT_SIZE }
        val bitmap = runInterruptible {
            options.context.contentResolver.loadThumbnail(thumbnail.item.uri, Size(width, height), null)
        }
        return ImageFetchResult(image = bitmap.asImage(), isSampled = true, dataSource = DataSource.DISK)
    }

    class Factory : Fetcher.Factory<Thumbnail> {
        override fun create(data: Thumbnail, options: Options, imageLoader: ImageLoader): Fetcher =
            ThumbnailFetcher(data, options)
    }

    private companion object {
        const val DEFAULT_SIZE = 512
    }
}

/** Memory-cache key: a new key when the file is edited, so the old thumbnail isn't reused. */
class ThumbnailKeyer : Keyer<Thumbnail> {
    override fun key(data: Thumbnail, options: Options): String =
        "thumb:${data.item.uri}:${data.item.modifiedSeconds}:${options.size}"
}
