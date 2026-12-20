package com.flowtv.launcher.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Extracts each installed app's true dominant brand color from its icon drawable
 * so every tile gradient and ambient dock glow harmonizes with the app logo.
 * Lightweight (32x32 sample bitmap, recycled immediately) and cached per package.
 */
object AppColorExtractor {

    private val cache = ConcurrentHashMap<String, Triple<Int, Int, Int>>()

    fun extractPalette(cacheKey: String, drawable: Drawable?): Triple<Int, Int, Int>? {
        cache[cacheKey]?.let { return it }
        if (drawable == null) return null

        val result = runCatching {
            val size = 32
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)

            val savedBounds = drawable.copyBounds()
            if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
                canvas.drawBitmap(drawable.bitmap, null, android.graphics.Rect(0, 0, size, size), null)
            } else {
                drawable.setBounds(0, 0, size, size)
                drawable.draw(canvas)
                drawable.bounds = savedBounds
            }

            val pixels = IntArray(size * size)
            bmp.getPixels(pixels, 0, size, 0, 0, size, size)
            bmp.recycle()

            val buckets = FloatArray(36) // 10-degree hue bins
            val bucketSat = FloatArray(36)
            val bucketVal = FloatArray(36)
            val bucketCnt = FloatArray(36)
            val hsv = FloatArray(3)

            var neutralLightCount = 0
            var neutralDarkCount = 0

            for (px in pixels) {
                val a = Color.alpha(px)
                if (a < 140) continue
                Color.colorToHSV(px, hsv)
                val h = hsv[0]
                val s = hsv[1]
                val v = hsv[2]
                if (v < 0.14f) {
                    neutralDarkCount++
                    continue
                }
                if (s < 0.16f && v > 0.80f) {
                    neutralLightCount++
                    continue
                }
                if (s < 0.14f) continue

                val bin = ((h / 10f).toInt()).coerceIn(0, 35)
                // Weight saturated, bright pixels strongly so brand accents beat gray backgrounds
                val weight = s * s * (0.4f + v * 0.6f)
                buckets[bin] += weight
                bucketSat[bin] += s * weight
                bucketVal[bin] += v * weight
                bucketCnt[bin] += weight
            }

            var bestBin = -1
            var bestScore = 0f
            for (i in 0 until 36) {
                // Smooth adjacent bins so split hues (e.g. 199 vs 201 deg) reinforce each other
                val prev = buckets[(i + 35) % 36] * 0.35f
                val next = buckets[(i + 1) % 36] * 0.35f
                val score = buckets[i] + prev + next
                if (score > bestScore) {
                    bestScore = score
                    bestBin = i
                }
            }

            if (bestBin == -1 || bestScore < 1.2f) {
                // Monochrome icon -> sleek graphite / titanium Apple gradient
                return@runCatching if (neutralLightCount > neutralDarkCount) {
                    Triple(Color.parseColor("#475569"), Color.parseColor("#1E293B"), Color.parseColor("#94A3B8"))
                } else {
                    Triple(Color.parseColor("#334155"), Color.parseColor("#0F172A"), Color.parseColor("#64748B"))
                }
            }

            val hue = (bestBin * 10f + 5f) % 360f
            val avgSat = if (bucketCnt[bestBin] > 0f) bucketSat[bestBin] / bucketCnt[bestBin] else 0.72f
            val avgVal = if (bucketCnt[bestBin] > 0f) bucketVal[bestBin] / bucketCnt[bestBin] else 0.72f

            // Build balanced Apple TV gradient: rich top-left -> deeper bottom-right -> luminous glow
            val startColor = Color.HSVToColor(
                floatArrayOf(hue, avgSat.coerceIn(0.55f, 0.88f), avgVal.coerceIn(0.54f, 0.82f))
            )
            val endHue = (hue + if (hue in 180f..280f) 14f else -8f + 360f) % 360f
            val endColor = Color.HSVToColor(
                floatArrayOf(endHue, (avgSat * 1.06f).coerceIn(0.58f, 0.94f), (avgVal * 0.46f).coerceIn(0.24f, 0.42f))
            )
            val auraColor = Color.HSVToColor(
                floatArrayOf(hue, avgSat.coerceIn(0.70f, 0.95f), 0.96f)
            )
            Triple(startColor, endColor, auraColor)
        }.getOrNull()

        if (result != null) cache[cacheKey] = result
        return result
    }

    fun isDarkColor(color: Int): Boolean {
        val lum = (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255.0
        return lum < 0.45
    }

    fun isMostlySimilar(c1: Int, c2: Int): Boolean {
        return abs(Color.red(c1) - Color.red(c2)) +
            abs(Color.green(c1) - Color.green(c2)) +
            abs(Color.blue(c1) - Color.blue(c2)) < 48
    }
}
