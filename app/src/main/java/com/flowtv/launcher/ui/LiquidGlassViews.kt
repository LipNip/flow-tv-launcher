package com.flowtv.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.dynamicanimation.animation.FloatPropertyCompat
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.min

/**
 * Lightweight, zero-blur crystal-clear glass dock container.
 * Uses pure GPU roundRect gradients + a smooth damped-spring ambient glow pool
 * behind the focused dock tile — silky 60 fps on 2 GB RAM devices.
 */
class LiquidGlassDockLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    var clearGlassMode: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                cachedW = -1f
                invalidate()
            }
        }

    var cornerRadiusPx: Float = 26f * resources.displayMetrics.density

    private val rect = RectF()
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val pillGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var cachedW = -1f
    private var cachedH = -1f

    // Smooth sliding ambient glow behind the active dock tile
    private var glowCenterX: Float = 0f
    private var glowRadius: Float = 0f
    private var glowColor: Int = Color.parseColor("#FF375F")
    private var glowVisible: Boolean = false
    private var cachedGlowX = Float.NaN
    private var cachedGlowH = Float.NaN
    private var cachedGlowR = Float.NaN
    private var cachedGlowColor = 0
    private var glowXSpring: SpringAnimation? = null

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
    }

    fun moveActivePillTo(targetCenterX: Float, targetW: Float, @Suppress("UNUSED_PARAMETER") targetH: Float, auraColor: Int) {
        val wasHidden = !glowVisible
        glowVisible = true
        glowColor = auraColor
        glowRadius = targetW * 1.15f

        if (wasHidden || glowCenterX == 0f) {
            glowCenterX = targetCenterX
            invalidate()
            return
        }

        glowXSpring?.cancel()
        glowXSpring = SpringAnimation(
            this,
            object : FloatPropertyCompat<LiquidGlassDockLayout>("glowX") {
                override fun getValue(v: LiquidGlassDockLayout): Float = v.glowCenterX
                override fun setValue(v: LiquidGlassDockLayout, value: Float) {
                    v.glowCenterX = value
                    v.invalidate()
                }
            },
            targetCenterX
        ).apply {
            spring = SpringForce(targetCenterX).setStiffness(520f).setDampingRatio(0.86f)
            start()
        }
    }

    private fun updateShaders(w: Float, h: Float) {
        rect.set(1f, 1f, w - 1f, h - 1f)
        val topAlpha = if (clearGlassMode) 60 else 120
        val botAlpha = if (clearGlassMode) 84 else 148
        bodyPaint.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            Color.argb(topAlpha, 22, 28, 44),
            Color.argb(botAlpha, 10, 12, 22),
            Shader.TileMode.CLAMP
        )
        sheenPaint.shader = LinearGradient(
            rect.left, rect.top, rect.right * 0.65f, rect.bottom * 0.72f,
            intArrayOf(
                Color.argb(if (clearGlassMode) 38 else 24, 255, 255, 255),
                Color.argb(if (clearGlassMode) 8 else 6, 255, 255, 255),
                Color.TRANSPARENT,
                Color.argb(if (clearGlassMode) 14 else 8, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.28f, 0.65f, 1f),
            Shader.TileMode.CLAMP
        )
        rimPaint.strokeWidth = if (clearGlassMode) 1.8f else 2.0f
        rimPaint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(
                Color.argb(if (clearGlassMode) 118 else 86, 255, 255, 255),
                Color.argb(if (clearGlassMode) 32 else 26, 255, 255, 255),
                Color.argb(if (clearGlassMode) 74 else 52, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        cachedW = w
        cachedH = h
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (w != cachedW || h != cachedH) updateShaders(w, h)

        val r = min(cornerRadiusPx, min(w, h) * 0.45f)

        // 1) Airy transparent glass shell
        canvas.drawRoundRect(rect, r, r, bodyPaint)

        // 2) Subtle colored ambient aura glow clipped smoothly inside dock bounds
        if (glowVisible && glowRadius > 0f) {
            if (cachedGlowX != glowCenterX || cachedGlowH != h || cachedGlowR != glowRadius || cachedGlowColor != glowColor) {
                cachedGlowX = glowCenterX
                cachedGlowH = h
                cachedGlowR = glowRadius
                cachedGlowColor = glowColor
                val alphaCore = if (clearGlassMode) 108 else 82
                val alphaMid = if (clearGlassMode) 28 else 22
                pillGlowPaint.shader = RadialGradient(
                    glowCenterX, h * 0.65f, glowRadius,
                    intArrayOf(
                        Color.argb(alphaCore, Color.red(glowColor), Color.green(glowColor), Color.blue(glowColor)),
                        Color.argb(alphaMid, Color.red(glowColor), Color.green(glowColor), Color.blue(glowColor)),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.save()
            canvas.clipRect(rect.left, rect.top, rect.right, rect.bottom)
            canvas.drawRoundRect(rect, r, r, pillGlowPaint)
            canvas.restore()
        }

        // 3) Whisper-light diagonal reflection + crisp thin specular rim
        canvas.drawRoundRect(rect, r, r, sheenPaint)
        canvas.drawRoundRect(rect, r, r, rimPaint)

        super.onDraw(canvas)
    }
}

/**
 * Lightweight, crystal-clear glass capsule bar for the Home Assistant telemetry pill
 * and Flow TV mini-bar. Zero bitmap capture, zero blur, crisp luminous rim.
 */
class LiquidGlassPillLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    var clearGlassMode: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                cachedW = -1f
                invalidate()
            }
        }

    var isGlassFocused: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                cachedW = -1f
                invalidate()
            }
        }

    var cornerRadiusPx: Float = 999f

    private val rect = RectF()
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private var cachedW = -1f
    private var cachedH = -1f

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
    }

    private fun updateShaders(w: Float, h: Float) {
        rect.set(1f, 1f, w - 1f, h - 1f)
        val topAlpha = when {
            isGlassFocused -> 136
            clearGlassMode -> 52
            else -> 104
        }
        val botAlpha = when {
            isGlassFocused -> 158
            clearGlassMode -> 72
            else -> 124
        }
        val rC = if (isGlassFocused) 34 else 14
        val gC = if (isGlassFocused) 42 else 18
        val bC = if (isGlassFocused) 66 else 30

        bodyPaint.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            Color.argb(topAlpha, rC, gC, bC),
            Color.argb(botAlpha, rC, gC, bC),
            Shader.TileMode.CLAMP
        )
        sheenPaint.shader = LinearGradient(
            rect.left, rect.top, rect.left + rect.width() * 0.25f, rect.top + rect.height() * 0.65f,
            intArrayOf(
                Color.argb(if (isGlassFocused) 58 else if (clearGlassMode) 36 else 22, 255, 255, 255),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        rimPaint.strokeWidth = if (isGlassFocused) 3.0f else 1.6f
        rimPaint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(
                Color.argb(if (isGlassFocused) 252 else if (clearGlassMode) 114 else 82, 255, 255, 255),
                Color.argb(if (isGlassFocused) 186 else if (clearGlassMode) 42 else 34, 255, 255, 255),
                Color.argb(if (isGlassFocused) 232 else if (clearGlassMode) 82 else 58, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        cachedW = w
        cachedH = h
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (w != cachedW || h != cachedH) updateShaders(w, h)

        val r = min(cornerRadiusPx, h * 0.5f)
        canvas.drawRoundRect(rect, r, r, bodyPaint)
        canvas.drawRoundRect(rect, r, r, sheenPaint)
        canvas.drawRoundRect(rect, r, r, rimPaint)

        super.onDraw(canvas)
    }
}
