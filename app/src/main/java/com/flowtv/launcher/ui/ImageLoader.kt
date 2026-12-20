package com.flowtv.launcher.ui

import android.content.Context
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
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Two-tier image loader (in-memory LRU + bounded 12 MB disk cache inside cacheDir/flow_thumbs)
 * so all 48 Flow TV channel thumbnails load instantaneously on reopen.
 * Caches ONLY small downsampled channel thumbnails (never video files!).
 */
class ImageLoader(
    context: Context,
    private val http: OkHttpClient,
    private val cache: LruCache<String, Bitmap>,
    private val scope: CoroutineScope
) {
    private val diskDir = File(context.cacheDir, "flow_thumbs").apply { mkdirs() }
    private val maxDiskBytes = 12L * 1024L * 1024L

    fun loadInto(url: String?, target: ImageView, maxSizePx: Int = 256) {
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
            withContext(Dispatchers.Main) {
                if (target.tag == url) {
                    target.setImageBitmap(bmp)
                }
            }
        }
    }

    suspend fun fetchBitmap(url: String, maxSizePx: Int = 256): Bitmap? = withContext(Dispatchers.IO) {
        cache.get(url)?.let { return@withContext it }

        // 1) Check compact disk cache first
        val file = File(diskDir, "${sha1(url)}_$maxSizePx.jpg")
        if (file.exists() && file.length() > 0L) {
            runCatching {
                file.setLastModified(System.currentTimeMillis())
                BitmapFactory.decodeFile(
                    file.absolutePath,
                    BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
                )
            }.getOrNull()?.let {
                cache.put(url, it)
                return@withContext it
            }
        }

        // 2) Fetch over HTTPS, downsample strictly to maxSizePx, persist small JPEG thumbnail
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
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return@use null
                cache.put(url, bmp)
                // Save tiny compressed thumbnail for instant future opens
                runCatching {
                    FileOutputStream(file).use { out ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
                    }
                    trimDiskCacheIfNeeded()
                }
                bmp
            }
        }.getOrNull()
    }

    private fun trimDiskCacheIfNeeded() {
        val files = diskDir.listFiles() ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxDiskBytes) return
        val sorted = files.sortedBy { it.lastModified() }
        for (f in sorted) {
            val len = f.length()
            if (f.delete()) total -= len
            if (total <= maxDiskBytes * 0.75) break
        }
    }

    private fun sha1(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(20)
    }
}
