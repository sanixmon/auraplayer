package com.auraplayer.app

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.crossfade
import com.auraplayer.app.data.artwork.AndroidTrackArtworkFetcher
import com.auraplayer.app.data.artwork.AndroidTrackArtworkKeyer
import com.auraplayer.app.di.AppContainer
import com.auraplayer.app.platform.AndroidPlatformContextHolder

class AuraApplication : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        AndroidPlatformContextHolder.appContext = applicationContext
        AndroidPlatformContextHolder.versionName = BuildConfig.VERSION_NAME
        AndroidPlatformContextHolder.versionCode = BuildConfig.VERSION_CODE
        container = AppContainer(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(AndroidTrackArtworkKeyer())
                add(AndroidTrackArtworkFetcher.Factory(applicationContext))
            }
            .crossfade(true)
            .build()
    }
}
