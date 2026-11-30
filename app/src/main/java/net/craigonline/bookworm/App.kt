package net.craigonline.bookworm

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory

class App : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        Api.init(this)
    }

    // Cached covers live behind the login, so images go through the same cookie-carrying client
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this).okHttpClient { Api.client }.crossfade(true).build()
}
