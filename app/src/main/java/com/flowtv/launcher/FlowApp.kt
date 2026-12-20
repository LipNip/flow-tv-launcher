package com.flowtv.launcher

import android.app.Application
import android.graphics.Bitmap
import android.util.LruCache
import com.flowtv.launcher.data.PrefsStore
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class FlowApp : Application() {
    lateinit var httpClient: OkHttpClient
        private set
    lateinit var prefs: PrefsStore
        private set
    lateinit var bitmapCache: LruCache<String, Bitmap>
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = PrefsStore(this)
        httpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        // Bounded 16 MB bitmap cache for Flow thumbnails & posters (safe for 2 GB RAM)
        bitmapCache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
        }
    }
}
