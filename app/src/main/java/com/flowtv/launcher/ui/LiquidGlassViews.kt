package com.flowtv.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.abs
import kotlin.math.min

/**
 * Real-time Liquid Glass container (FrameLayout) matching the liquid-glass-kit bar shader:
 *  - Continuous-curvature squircle clip
 *  - Live blurred + 1.5x vibrant Flow TV backdrop refraction
 *  - Dark translucent liquid tint (tintAlpha ~0.40) for razor-sharp text/icons
 *  - Optional sliding chromatic glass pill behind the active focused dock tile
 *    with exact damped spring physics + velocity squash-and-stretch!
 */
class LiquidGlassDockLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    var glassEngine: LiquidGlassEngine? = null
        set(value) {
            field = value
            value?.register(this)
            invalidate()
        }

    var cornerRadiusPx: Float = 28f * resources.displayMetrics.density
    var tintColor: Int = Color.argb(104, 16, 18, 26)
    var chromaticEnabled: Boolean = true

    private val rect = RectF()
    private val path = Path()
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val locSelf = IntArray(2)
    private val locRoot = IntArray(2)

    // Sliding Liquid Glass active pill state (springs matching liquid-glass-kit defaults.js!)
    private var pillCenterX: Float = 0f
    private var pillWidth: Float = 0f
    private var pillHeight: Float = 0f
    private var pillColor: Int = Color.parseColor("#FF375F")
    private var pillVisible: Boolean = false
    private var pillScaleX: Float = 1f
    private var pillScaleY: Float = 1f
    private val pillRect = RectF()
    private val pillPath = Path()
    private val pillGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var cachedGlowX = Float.NaN
    private var cachedGlowH = Float.NaN
    private var cachedGlowR = Float.NaN
    private var cachedGlowColor = 0

    private var pillXSpring: SpringAnimation? = null
    private var pillScaleXSpring: SpringAnimation? = null
    private var pillScaleYSpring: SpringAnimation? = null

    private var rootRef: View? = null

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
    }

    fun attachRoot(root: View) {
        rootRef = root
    }

    fun moveActivePillTo(targetCenterX: Float, targetW: Float, targetH: Float, auraColor: Int) {
        val wasHidden = !pillVisible
        pillVisible = true
        pillColor = auraColor
        pillWidth = targetW
        pillHeight = targetH

        val distance = abs(targetCenterX - pillCenterX)
        if (wasHidden || pillCenterX == 0f) {
            pillCenterX = targetCenterX
            invalidate()
            return
        }

        // Squash-and-stretch impulse proportional to jump distance (inspired by defaults.js squash)
        val stretch = (distance / (width.coerceAtLeast(1) * 0.45f)).coerceIn(0f, 0.22f)
        pillScaleX = 1f + stretch
        pillScaleY = 1f - stretch * 0.35f

        pillXSpring?.cancel()
        val prop = object : androidx.dynamicanimation.animation.FloatPropertyCompat<LiquidGlassDockLayout>("pillX") {
            override fun getValue(v: LiquidGlassDockLayout): Float = v.pillCenterX
            override fun setValue(v: LiquidGlassDockLayout, value: Float) {
                v.pillCenterX = value
                v.invalidate()
            }
        }
        pillXSpring = SpringAnimation(this, prop, targetCenterX).apply {
            spring = SpringForce(targetCenterX).setStiffness(640f).setDampingRatio(0.84f)
            start()
        }

        pillScaleXSpring?.cancel()
        pillScaleXSpring = SpringAnimation(
            this,
            object : androidx.dynamicanimation.animation.FloatPropertyCompat<LiquidGlassDockLayout>("pSX") {
                override fun getValue(v: LiquidGlassDockLayout) = v.pillScaleX
                override fun setValue(v: LiquidGlassDockLayout, value: Float) { v.pillScaleX = value; v.invalidate() }
            },
            1f
        ).apply {
            spring = SpringForce(1f).setStiffness(280f).setDampingRatio(0.62f)
            start()
        }

        pillScaleYSpring?.cancel()
        pillScaleYSpring = SpringAnimation(
            this,
            object : androidx.dynamicanimation.animation.FloatPropertyCompat<LiquidGlassDockLayout>("pSY") {
                override fun getValue(v: LiquidGlassDockLayout) = v.pillScaleY
                override fun setValue(v: LiquidGlassDockLayout, value: Float) { v.pillScaleY = value; v.invalidate() }
            },
            1f
        ).apply {
            spring = SpringForce(1f).setStiffness(280f).setDampingRatio(0.70f)
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        rect.set(1f, 1f, w - 1f, h - 1f)
        val r = min(cornerRadiusPx, min(w, h) * 0.45f)
        LiquidGlassMath.buildSquirclePath(path, rect, r)

        // 1) Soft tinted ambient drop shadow beneath dock
        shadowPaint.color = Color.argb(120, 0, 0, 0)
        canvas.save()
        canvas.translate(0f, 5f * resources.displayMetrics.density)
        canvas.drawPath(path, shadowPaint)
        canvas.restore()

        // 2) Live refracted + 1.5x vibrancy blurred Flow TV backdrop clipped to squircle
        val blurred = glassEngine?.getBlurredBackdrop()
        val root = rootRef ?: (parent as? View)
        canvas.save()
        canvas.clipPath(path)

        if (blurred != null && root != null && root.width > 0 && root.height > 0) {
            getLocationInWindow(locSelf)
            root.getLocationInWindow(locRoot)
            val leftInRoot = (locSelf[0] - locRoot[0]).toFloat()
            val topInRoot = (locSelf[1] - locRoot[1]).toFloat()

            LiquidGlassMath.drawRefractedBackdrop(
                canvas = canvas,
                blurred = blurred,
                vibrancyPaint = glassEngine!!.vibrancyPaint,
                rootWidth = root.width.toFloat(),
                rootHeight = root.height.toFloat(),
                viewLeftInRoot = leftInRoot,
                viewTopInRoot = topInRoot,
                viewWidth = w,
                viewHeight = h,
                lensHeightPx = 22f * resources.displayMetrics.density,
                lensAmountPx = 14f * resources.displayMetrics.density
            )
        }

        // 3) Translucent Liquid Glass dark tint (frost = 1 -> tintAlpha ~0.40)
        tintPaint.color = tintColor
        canvas.drawPath(path, tintPaint)

        // 4) Interactive chromatic radial glow pool behind active dock item
        if (pillVisible && pillWidth > 0f) {
            val glowR = pillWidth * 1.15f
            if (cachedGlowX != pillCenterX || cachedGlowH != h || cachedGlowR != glowR || cachedGlowColor != pillColor) {
                cachedGlowX = pillCenterX
                cachedGlowH = h
                cachedGlowR = glowR
                cachedGlowColor = pillColor
                pillGlowPaint.shader = RadialGradient(
                    pillCenterX, h * 0.62f, glowR,
                    intArrayOf(
                        Color.argb(148, Color.red(pillColor), Color.green(pillColor), Color.blue(pillColor)),
                        Color.argb(46, Color.red(pillColor), Color.green(pillColor), Color.blue(pillColor)),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(pillCenterX, h * 0.62f, glowR, pillGlowPaint)

            // Sliding frosted lens highlight capsule inside dock
            val pw = pillWidth * pillScaleX
            val ph = pillHeight * pillScaleY
            pillRect.set(
                pillCenterX - pw * 0.5f,
                h * 0.5f - ph * 0.5f,
                pillCenterX + pw * 0.5f,
                h * 0.5f + ph * 0.5f
            )
            val pillRadius = min(pw, ph) * 0.24f
            LiquidGlassMath.buildSquirclePath(pillPath, pillRect, pillRadius)
            tintPaint.color = Color.argb(26, 255, 255, 255)
            canvas.drawPath(pillPath, tintPaint)
            if (chromaticEnabled) {
                LiquidGlassMath.drawDualSpecularRim(
                    canvas, pillPath, pillRect, 2.2f,
                    alphaBoost = 0.72f,
                    chromaticEdge = true,
                    cornerRadiusPx = pillRadius
                )
            }
        }

        // 5) Specular glass dome sheen
        LiquidGlassMath.drawGlassDomeHighlight(canvas, path, rect, intensity = 0.75f)
        canvas.restore()

        // 6) Dual-sided 45° Fresnel specular rim light around dock perimeter
        LiquidGlassMath.drawDualSpecularRim(
            canvas, path, rect,
            strokeWidthPx = 2.4f,
            alphaBoost = 0.92f,
            chromaticEdge = chromaticEnabled,
            cornerRadiusPx = r
        )

        super.onDraw(canvas)
    }
}

/**
 * Reusable Liquid Glass capsule/pill bar (for Home Assistant telemetry capsule & Flow TV mini-bar).
 * Refracks the live Flow TV video behind it with crisp 45° dual-sided specular rims!
 */
class LiquidGlassPillLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    var glassEngine: LiquidGlassEngine? = null
        set(value) {
            field = value
            value?.register(this)
            invalidate()
        }

    var rootRef: View? = null
    var isGlassFocused: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var cornerRadiusPx: Float = 999f
    var baseTintColor: Int = Color.argb(102, 16, 18, 28)
    var focusedTintColor: Int = Color.argb(165, 34, 42, 64)
    var chromaticEnabled: Boolean = true

    private val rect = RectF()
    private val path = Path()
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val locSelf = IntArray(2)
    private val locRoot = IntArray(2)

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        rect.set(1.2f, 1.2f, w - 1.2f, h - 1.2f)
        val r = min(cornerRadiusPx, h * 0.5f)
        LiquidGlassMath.buildSquirclePath(path, rect, r)

        val blurred = glassEngine?.getBlurredBackdrop()
        val root = rootRef ?: (parent?.parent as? View)

        canvas.save()
        canvas.clipPath(path)

        if (blurred != null && root != null && root.width > 0 && root.height > 0) {
            getLocationInWindow(locSelf)
            root.getLocationInWindow(locRoot)
            LiquidGlassMath.drawRefractedBackdrop(
                canvas = canvas,
                blurred = blurred,
                vibrancyPaint = glassEngine!!.vibrancyPaint,
                rootWidth = root.width.toFloat(),
                rootHeight = root.height.toFloat(),
                viewLeftInRoot = (locSelf[0] - locRoot[0]).toFloat(),
                viewTopInRoot = (locSelf[1] - locRoot[1]).toFloat(),
                viewWidth = w,
                viewHeight = h,
                lensHeightPx = 12f * resources.displayMetrics.density,
                lensAmountPx = 8f * resources.displayMetrics.density
            )
        }

        tintPaint.color = if (isGlassFocused) focusedTintColor else baseTintColor
        canvas.drawPath(path, tintPaint)
        LiquidGlassMath.drawGlassDomeHighlight(canvas, path, rect, intensity = if (isGlassFocused) 1.0f else 0.72f)
        canvas.restore()

        LiquidGlassMath.drawDualSpecularRim(
            canvas, path, rect,
            strokeWidthPx = if (isGlassFocused) 3.4f else 2.1f,
            alphaBoost = if (isGlassFocused) 1.38f else 0.88f,
            chromaticEdge = isGlassFocused && chromaticEnabled,
            cornerRadiusPx = r
        )

        super.onDraw(canvas)
    }
}
