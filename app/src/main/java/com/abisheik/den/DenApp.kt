package com.abisheik.den

import android.app.Application
import android.content.ComponentCallbacks2
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.imageLoader
import com.abisheik.den.apps.AppRepository
import com.abisheik.den.apps.TileArt
import com.abisheik.den.images.DenImages
import com.abisheik.den.media.ChannelSource
import com.abisheik.den.media.TvProviderChannels
import com.abisheik.den.media.TvProviderWatchNext
import com.abisheik.den.media.WatchNextSource
import com.abisheik.den.store.Store

/** App-wide singletons. Everything is created lazily, on first use. */
class DenApp : Application(), ImageLoaderFactory {
    val apps: AppRepository by lazy { AppRepository(this) }
    val store: Store by lazy { Store(filesDir) }
    val art: TileArt by lazy {
        TileArt(
            this,
            resources.getDimensionPixelSize(R.dimen.den_app_tile_w),
            resources.getDimensionPixelSize(R.dimen.den_app_tile_h),
        )
    }
    /** Banners for the larger Your apps tiles, drawn at their own size so they stay sharp. */
    val artLarge: TileArt by lazy {
        TileArt(
            this,
            resources.getDimensionPixelSize(R.dimen.home_dock_tile_w),
            resources.getDimensionPixelSize(R.dimen.home_dock_tile_h),
        )
    }
    val watchNext: WatchNextSource by lazy { TvProviderWatchNext(this) }
    val channels: ChannelSource by lazy { TvProviderChannels(this) }

    override fun newImageLoader(): ImageLoader = DenImages.newLoader(this)

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Posters reload from the disk cache in milliseconds, so free them as soon as Home is hidden.
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) imageLoader.memoryCache?.clear()
        // Tile art is small and Home comes back often: drop it only when memory is actually short.
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
        ) {
            art.trim()
            artLarge.trim()
        }
    }
}
