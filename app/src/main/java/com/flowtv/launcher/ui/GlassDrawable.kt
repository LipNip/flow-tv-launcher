package com.flowtv.launcher.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable

/**
 * Squircle + 45° dual-sided Fresnel Liquid Glass drawables adapted from liquid-glass-kit
 * (Kyant0/AndroidLiquidGlass math). Zero blur overhead, razor sharp on Android 7.0+ (API 24+).
 */
object GlassDrawable {

    fun pill(
        bgColor: Int = Color.argb(102, 16, 18, 28),
        borderColor: Int = Color.argb(72, 255, 255, 255),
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
                Color.argb(122, 22, 26, 40),
                Color.argb(150, 10, 12, 22)
            )
        ).apply {
            cornerRadius = cornerRadiusPx
            setStroke(2, Color.argb(76, 255, 255, 255))
        }
        val sheen = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.argb(56, 255, 255, 255),
                Color.argb(12, 165, 215, 255),
                Color.TRANSPARENT,
                Color.argb(26, 255, 255, 255)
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
                Color.argb(238, 12, 15, 24),
                Color.argb(246, 6, 8, 14)
            )
        ).apply {
            cornerRadius = cornerRadiusPx
            setStroke(2, Color.argb(78, 255, 255, 255))
        }
        val rim = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.argb(46, 255, 255, 255),
                Color.TRANSPARENT,
                Color.argb(22, 255, 255, 255)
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
    ): Drawable = SquircleGlassTileDrawable(startColor, endColor, cornerRadiusPx, focused)

    fun glowPool(color: Int): GradientDrawable = GradientDrawable().apply {
        gradientType = GradientDrawable.RADIAL_GRADIENT
        colors = intArrayOf(
            Color.argb(152, Color.red(color), Color.green(color), Color.blue(color)),
            Color.argb(44, Color.red(color), Color.green(color), Color.blue(color)),
            Color.TRANSPARENT
        )
        gradientRadius = 155f
    }

    /**
     * Continuous-curvature squircle tile with curved specular dome highlight,
     * dual-sided 45° Fresnel rim light, and subtle chromatic edge refraction when focused.
     */
    private class SquircleGlassTileDrawable(
        private val startColor: Int,
        private val endColor: Int,
        private val radius: Float,
        private val focused: Boolean
    ) : Drawable() {

        private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val domePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        private val path = Path()

        override fun onBoundsChange(bounds: Rect) {
            super.onBoundsChange(bounds)
            val inset = if (focused) 2.5f else 1.5f
            rect.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset)
            LiquidGlassMath.buildSquirclePath(path, rect, radius)

            bodyPaint.shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                startColor, endColor, Shader.TileMode.CLAMP
            )
            domePaint.shader = LinearGradient(
                rect.left, rect.top, rect.right * 0.65f, rect.bottom * 0.56f,
                intArrayOf(
                    Color.argb(if (focused) 122 else 86, 255, 255, 255),
                    Color.argb(if (focused) 34 else 18, 255, 255, 255),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.40f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        override fun draw(canvas: Canvas) {
            canvas.drawPath(path, bodyPaint)
            canvas.drawPath(path, domePaint)
            LiquidGlassMath.drawDualSpecularRim(
                canvas = canvas,
                path = path,
                rect = rect,
                strokeWidthPx = if (focused) 4.4f else 2.1f,
                alphaBoost = if (focused) 1.45f else 0.72f,
                chromaticEdge = focused,
                cornerRadiusPx = radius
            )
        }

        override fun setAlpha(alpha: Int) {
            bodyPaint.alpha = alpha
            domePaint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            bodyPaint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
