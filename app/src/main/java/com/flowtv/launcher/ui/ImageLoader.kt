package com.flowtv.launcher.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.widget.ImageView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

class ImageLoader(
    private val http: OkHttpClient,
    private val cache: LruCache<String, Bitmap>,
    private val scope: CoroutineScope
) {
    fun loadInto(url: String?, target: ImageView, maxSizePx: Int = 512) {
        if (url.isNullOrBlank()) {
            target.setImageDrawable(null)
            return
        }
        target.tag = url
        cache.get(url)?.let {
            target.setImageBitmap(it)
            return
        }
        scope.launch {
            val bmp = fetchBitmap(url, maxSizePx) ?: return@launch
            cache.put(url, bmp)
            withContext(Dispatchers.Main) {
                if (target.tag == url) {
                    target.setImageBitmap(bmp)
                }
            }
        }
    }

    suspend fun fetchBitmap(url: String, maxSizePx: Int = 1280): Bitmap? = withContext(Dispatchers.IO) {
        cache.get(url)?.let { return@withContext it }
        runCatching {
            val req = Request.Builder().url(url).build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val bytes = resp.body?.bytes() ?: return@use null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / sample > maxSizePx || bounds.outHeight / sample > maxSizePx) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.RGB_565 // half memory on 2 GB RAM TV box!
                }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.also {
                    cache.put(url, it)
                }
            }
        }.getOrNull()
    }
}
