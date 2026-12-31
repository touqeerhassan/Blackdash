package com.nightdash.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Exact Night Dash design tokens, 1024x600 canvas scaler, bundled Barlow fonts,
 * and tinted VectorDrawable line icons. Zero pure white anywhere.
 */
object Design {
    const val BASE_WIDTH = 1024f
    const val BASE_HEIGHT = 600f

    const val GROUND = 0xFF060708.toInt()
    const val SURFACE = 0xFF0D0E10.toInt()
    const val SURFACE_RAISED = 0xFF15171A.toInt()
    const val TILE_TOP = 0xFF1D1F22.toInt()
    const val TILE_BOTTOM = 0xFF111214.toInt()
    const val LINE = 0xFF24262A.toInt()
    const val RING = 0xFF3A3B3B.toInt()
    const val CHIP_BORDER = 0xFF55534E.toInt()

    const val INK = 0xFFB8B2A6.toInt()
    const val INK_SOFT = 0xFF9A9489.toInt()
    const val INK_DIM = 0xFF8A847A.toInt()
    const val ACCENT = 0xFFC65A4A.toInt()
    const val FOCUS_RING = 0xFFB8483A.toInt()
    const val LAMP = 0xFFB39F74.toInt()
    const val TAIL = 0xFF963A2E.toInt()

    // Softened dark-mode line icon tones (from prototype)
    const val TONE_PHONE = 0xFF5F9B6C.toInt()
    const val TONE_RADIO = 0xFFB5743F.toInt()
    const val TONE_MUSIC = 0xFFA8576C.toInt()
    const val TONE_APPS = 0xFF9A9489.toInt()

    @Volatile
    private var fontLight: Typeface? = null
    @Volatile
    private var fontRegular: Typeface? = null
    @Volatile
    private var fontMedium: Typeface? = null

    fun light(context: Context): Typeface {
        return fontLight ?: loadFont(context, R.font.barlow_light, Typeface.DEFAULT)
            .also { fontLight = it }
    }

    fun regular(context: Context): Typeface {
        return fontRegular ?: loadFont(context, R.font.barlow_regular, Typeface.DEFAULT)
            .also { fontRegular = it }
    }

    fun medium(context: Context): Typeface {
        return fontMedium ?: loadFont(context, R.font.barlow_medium, Typeface.DEFAULT_BOLD)
            .also { fontMedium = it }
    }

    private fun loadFont(context: Context, resId: Int, fallback: Typeface): Typeface {
        return try {
            ResourcesCompat.getFont(context, resId) ?: fallback
        } catch (_: Exception) {
            fallback
        }
    }

    fun scaleFor(widthPx: Int, heightPx: Int): Float {
        if (widthPx <= 0 || heightPx <= 0) return 1f
        val isPortrait = heightPx > widthPx
        return if (isPortrait) {
            (widthPx / 600f).coerceIn(0.6f, 2.2f)
        } else {
            min(widthPx / BASE_WIDTH, heightPx / BASE_HEIGHT).coerceIn(0.6f, 2.5f)
        }
    }

    fun px(designPx: Float, scale: Float): Int = (designPx * scale).roundToInt()

    fun textPx(designPx: Float, scale: Float): Float = designPx.coerceAtLeast(20f) * scale

    fun darkTileDrawable(radiusPx: Float): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(TILE_TOP, TILE_BOTTOM)
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
        }
    }

    fun cardDrawable(
        fillColor: Int,
        radiusPx: Float,
        strokePx: Int = 0,
        strokeColor: Int = 0
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(fillColor)
            if (strokePx > 0) setStroke(strokePx, strokeColor)
        }
    }

    fun vectorIcon(context: Context, resId: Int, tintColor: Int): Drawable? {
        return ContextCompat.getDrawable(context, resId)?.mutate()?.apply {
            setTint(tintColor)
        }
    }

    fun darkBoxIcon(
        context: Context,
        resId: Int,
        iconColor: Int,
        boxSizePx: Int,
        iconSizePx: Int,
        radiusPx: Float
    ): Drawable {
        val inner = vectorIcon(context, resId, iconColor)
        return DarkTileLineIconDrawable(
            inner = inner,
            boxSizePx = boxSizePx,
            iconSizePx = iconSizePx,
            radiusPx = radiusPx
        )
    }
}

private class DarkTileLineIconDrawable(
    private val inner: Drawable?,
    private val boxSizePx: Int,
    private val iconSizePx: Int,
    radiusPx: Float
) : Drawable() {

    private val bg = Design.darkTileDrawable(radiusPx)
    private val rect = RectF()

    override fun getIntrinsicWidth(): Int = boxSizePx
    override fun getIntrinsicHeight(): Int = boxSizePx

    override fun draw(canvas: Canvas) {
        val b = bounds
        bg.bounds = b
        bg.draw(canvas)
        val icon = inner ?: return
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()
        val half = iconSizePx * 0.5f
        rect.set(cx - half, cy - half, cx + half, cy + half)
        icon.setBounds(
            rect.left.roundToInt(),
            rect.top.roundToInt(),
            rect.right.roundToInt(),
            rect.bottom.roundToInt()
        )
        icon.draw(canvas)
    }

    override fun setAlpha(alpha: Int) {
        bg.alpha = alpha
        inner?.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        bg.colorFilter = colorFilter
        inner?.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
