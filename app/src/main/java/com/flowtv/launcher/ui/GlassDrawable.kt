package com.flowtv.launcher.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable

/**
 * Lightweight, zero-blur-lag Liquid Glass drawables tailored for Android 9 (API 28).
 * Achieves the tvOS / iPhone Duo aesthetic via translucent layered surfaces,
 * curved specular dome highlights, luminous top rims, and crisp focus rings.
 */
object GlassDrawable {

    fun pill(
        bgColor: Int = Color.argb(92, 16, 20, 32),
        borderColor: Int = Color.argb(66, 255, 255, 255),
        radiusDp: Float = 999f,
        strokePx: Int = 2
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusDp
        setColor(bgColor)
        setStroke(strokePx, borderColor)
    }

    fun dockShell(cornerRadiusPx: Float): Drawable {
        val base = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb(122, 26, 32, 48),
                Color.argb(148, 10, 12, 22)
            )
        ).apply {
            cornerRadius = cornerRadiusPx
            setStroke(2, Color.argb(68, 255, 255, 255))
        }
        val sheen = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.argb(46, 255, 255, 255),
                Color.argb(10, 255, 255, 255),
                Color.TRANSPARENT
            )
        ).apply {
            cornerRadius = cornerRadiusPx
        }
        return LayerDrawable(arrayOf(base, sheen))
    }

    fun panel(cornerRadiusPx: Float): Drawable {
        val base = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb(242, 12, 15, 25),
                Color.argb(248, 6, 8, 14)
            )
        ).apply {
            cornerRadius = cornerRadiusPx
            setStroke(2, Color.argb(68, 255, 255, 255))
        }
        val rim = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb(30, 255, 255, 255),
                Color.TRANSPARENT
            )
        ).apply {
            cornerRadius = cornerRadiusPx
        }
        return LayerDrawable(arrayOf(base, rim))
    }

    fun glossyTile(
        startColor: Int,
        endColor: Int,
        cornerRadiusPx: Float,
        focused: Boolean
    ): Drawable = GlossyTileDrawable(startColor, endColor, cornerRadiusPx, focused)

    fun glowPool(color: Int): GradientDrawable = GradientDrawable().apply {
        gradientType = GradientDrawable.RADIAL_GRADIENT
        colors = intArrayOf(
            Color.argb(150, Color.red(color), Color.green(color), Color.blue(color)),
            Color.argb(42, Color.red(color), Color.green(color), Color.blue(color)),
            Color.TRANSPARENT
        )
        gradientRadius = 150f
    }

    private class GlossyTileDrawable(
        private val startColor: Int,
        private val endColor: Int,
        private val radius: Float,
        private val focused: Boolean
    ) : Drawable() {

        private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val domePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val rect = RectF()

        override fun onBoundsChange(bounds: Rect) {
            super.onBoundsChange(bounds)
            val inset = if (focused) 2.5f else 1.5f
            rect.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset)
            bodyPaint.shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                startColor, endColor, Shader.TileMode.CLAMP
            )
            // Curved specular glass dome highlight
            domePaint.shader = LinearGradient(
                rect.left, rect.top, rect.right * 0.65f, rect.bottom * 0.58f,
                intArrayOf(
                    Color.argb(if (focused) 115 else 82, 255, 255, 255),
                    Color.argb(if (focused) 34 else 18, 255, 255, 255),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.42f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        override fun draw(canvas: Canvas) {
            canvas.drawRoundRect(rect, radius, radius, bodyPaint)
            canvas.drawRoundRect(rect, radius, radius, domePaint)

            rimPaint.strokeWidth = if (focused) 4.5f else 2f
            rimPaint.color = if (focused) Color.argb(245, 255, 255, 255) else Color.argb(72, 255, 255, 255)
            canvas.drawRoundRect(rect, radius, radius, rimPaint)
        }

        override fun setAlpha(alpha: Int) {
            bodyPaint.alpha = alpha
            domePaint.alpha = alpha
            rimPaint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            bodyPaint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
