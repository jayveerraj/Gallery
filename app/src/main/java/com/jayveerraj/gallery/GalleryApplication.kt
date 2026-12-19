package com.jayveerraj.gallery

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.gif.AnimatedImageDecoder
import com.jayveerraj.gallery.data.ThumbnailFetcher
import com.jayveerraj.gallery.data.ThumbnailKeyer

class GalleryApplication : Application(), SingletonImageLoader.Factory {
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(ThumbnailKeyer())
                add(ThumbnailFetcher.Factory())
                // Plays GIFs and animated WebP/HEIF in the viewer.
                add(AnimatedImageDecoder.Factory())
            }
            .build()
}
