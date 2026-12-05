package com.abisheik.den.images

import android.content.Context
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache

/** Den's single image loader: 16 MB in memory, 100 MB on disk, posters kept even when servers say not to cache. */
object DenImages {
    const val MEMORY_BYTES = 16 * 1024 * 1024
    const val DISK_BYTES = 100L * 1024 * 1024

    fun newLoader(context: Context): ImageLoader = ImageLoader.Builder(context)
        .memoryCache { MemoryCache.Builder(context).maxSizeBytes(MEMORY_BYTES).build() }
        .diskCache { DiskCache.Builder().directory(context.cacheDir.resolve("images")).maxSizeBytes(DISK_BYTES).build() }
        .allowRgb565(true)
        .respectCacheHeaders(false)
        .build()
}
