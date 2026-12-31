package com.nightdash.app.car

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Draws the transparent car WebP and optional lamps WebP with no background,
 * floor line, or shadow. Decodes to the display size and releases the lamps
 * bitmap when lights are off. Supports soft left-to-right diagonal sweep reveal
 * for Welcome and opacity/blink control for Goodbye.
 */
class CarView(context: Context) : View(context) {

    companion object {
        const val ASPECT_RATIO = 1220f / 550f
    }

    private var pack: CarPack? = null
    private var paintId: String = "black"
    private var loadedKey: String? = null
    private var loadedTargetW = 0
    private var loadedTargetH = 0

    private var bodyBitmap: Bitmap? = null
    private var lampsBitmap: Bitmap? = null

    private var lampsAlpha = 0f
    private var bodyAlpha = 1f
    private var revealProgress = 1f // 0..1; 1 = fully visible, no saveLayer overhead.
    private var keepLampsLoaded = false

    private val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private val maskMatrix = Matrix()
    private val destRect = RectF()
    private var maskShader: LinearGradient? = null

    fun setCar(pack: CarPack, paintId: String, lampsOn: Boolean) {
        val nextKey = "${pack.id}:$paintId"
        val carChanged = nextKey != loadedKey
        this.pack = pack
        this.paintId = paintId
        this.keepLampsLoaded = lampsOn
        this.lampsAlpha = if (lampsOn) 1f else 0f
        if (carChanged) {
            loadedKey = nextKey
            recycleBitmaps()
            reloadIfReady()
        } else if (lampsOn && lampsBitmap == null) {
            loadLampsOnly()
        } else if (!lampsOn && !keepLampsLoaded) {
            releaseLampsBitmap()
        }
        invalidate()
    }

    fun setLampsAlpha(alpha: Float, keepLoaded: Boolean = alpha > 0f) {
        val clamped = alpha.coerceIn(0f, 1f)
        keepLampsLoaded = keepLoaded
        if (clamped > 0f && lampsBitmap == null) {
            loadLampsOnly()
        }
        lampsAlpha = clamped
        if (!keepLoaded && clamped <= 0f) {
            releaseLampsBitmap()
        }
        invalidate()
    }

    fun setBodyAlpha(alpha: Float) {
        bodyAlpha = alpha.coerceIn(0f, 1f)
        invalidate()
    }

    fun setRevealProgress(progress: Float) {
        revealProgress = progress.coerceIn(0f, 1f)
        invalidate()
    }

    fun releaseLampsBitmap() {
        lampsBitmap?.recycle()
        lampsBitmap = null
        invalidate()
    }

    fun releaseAll() {
        recycleBitmaps()
        loadedKey = null
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            computeDestRect(w, h)
            // Soft diagonal feather mask matching 100deg sweep from the prototype.
            maskShader = LinearGradient(
                0f, 0f, w * 0.22f, h * 0.04f,
                intArrayOf(0xFF000000.toInt(), 0xFF000000.toInt(), 0x00000000),
                floatArrayOf(0f, 0.35f, 1f),
                Shader.TileMode.CLAMP
            )
            // Only decode/resize when significantly larger or not yet loaded.
            if (bodyBitmap == null || w > loadedTargetW * 1.35f || h > loadedTargetH * 1.35f) {
                reloadIfReady()
            }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        val heightMode = MeasureSpec.getMode(heightMeasureSpec)
        val heightSize = MeasureSpec.getSize(heightMeasureSpec)

        if (widthMode == MeasureSpec.EXACTLY && heightMode == MeasureSpec.EXACTLY) {
            setMeasuredDimension(widthSize, heightSize)
        } else if (widthMode == MeasureSpec.EXACTLY) {
            val h = (widthSize / ASPECT_RATIO).roundToInt()
            val finalH = if (heightMode == MeasureSpec.AT_MOST) minOf(h, heightSize) else h
            setMeasuredDimension(widthSize, finalH)
        } else if (heightMode == MeasureSpec.EXACTLY) {
            val w = (heightSize * ASPECT_RATIO).roundToInt()
            val finalW = if (widthMode == MeasureSpec.AT_MOST) minOf(w, widthSize) else w
            setMeasuredDimension(finalW, heightSize)
        } else {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val body = bodyBitmap ?: return
        if (width <= 0 || height <= 0 || bodyAlpha <= 0f) return
        computeDestRect(width, height)

        val useRevealLayer = revealProgress < 0.999f && maskShader != null
        val savedLayer = if (useRevealLayer) {
            canvas.saveLayer(destRect.left, destRect.top, destRect.right, destRect.bottom, null)
        } else {
            -1
        }

        drawPaint.alpha = (bodyAlpha * 255f).roundToInt().coerceIn(0, 255)
        canvas.drawBitmap(body, null, destRect, drawPaint)

        val lamps = lampsBitmap
        if (lamps != null && lampsAlpha > 0.004f) {
            drawPaint.alpha = (bodyAlpha * lampsAlpha * 255f).roundToInt().coerceIn(0, 255)
            canvas.drawBitmap(lamps, null, destRect, drawPaint)
        }

        if (useRevealLayer) {
            val shader = maskShader!!
            val sweepStart = -width * 0.25f
            val sweepEnd = width * 1.05f
            val tx = sweepStart + (sweepEnd - sweepStart) * revealProgress
            maskMatrix.reset()
            maskMatrix.setTranslate(tx, 0f)
            shader.setLocalMatrix(maskMatrix)
            maskPaint.shader = shader
            canvas.drawRect(destRect, maskPaint)
            canvas.restoreToCount(savedLayer)
        }
    }

    private fun computeDestRect(viewW: Int, viewH: Int) {
        val availW = viewW.toFloat()
        val availH = viewH.toFloat()
        val targetH = availW / ASPECT_RATIO
        if (targetH <= availH) {
            val top = (availH - targetH) * 0.5f
            destRect.set(0f, top, availW, top + targetH)
        } else {
            val targetW = availH * ASPECT_RATIO
            val left = (availW - targetW) * 0.5f
            destRect.set(left, 0f, left + targetW, availH)
        }
    }

    private fun reloadIfReady() {
        val p = pack ?: return
        val targetW = if (width > 0) width else 672
        val targetH = if (height > 0) height else 303
        loadedTargetW = targetW
        loadedTargetH = targetH

        recycleBitmaps()
        bodyBitmap = decodeAssetBitmap(p.bodyAssetPath(paintId), targetW, targetH)
        if (keepLampsLoaded || lampsAlpha > 0f) {
            loadLampsOnly()
        }
    }

    private fun loadLampsOnly() {
        val p = pack ?: return
        val path = p.lampsAssetPath() ?: return
        if (lampsBitmap != null) return
        val targetW = if (width > 0) width else max(loadedTargetW, 672)
        val targetH = if (height > 0) height else max(loadedTargetH, 303)
        lampsBitmap = decodeAssetBitmap(path, targetW, targetH)
    }

    private fun decodeAssetBitmap(assetPath: String, reqW: Int, reqH: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.assets.open(assetPath).use { BitmapFactory.decodeStream(it, null, bounds) }
            val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqW, reqH)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.assets.open(assetPath).use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return null
            // Scale cleanly down to display bounds so idle PSS stays well under budget.
            val outW = reqW.coerceAtLeast(1)
            val outH = (outW / ASPECT_RATIO).roundToInt().coerceAtLeast(1)
            if (decoded.width > outW * 1.15f && outW > 0 && outH > 0) {
                val scaled = Bitmap.createScaledBitmap(decoded, outW, outH, true)
                if (scaled !== decoded) decoded.recycle()
                scaled
            } else {
                decoded
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun calculateInSampleSize(srcW: Int, srcH: Int, reqW: Int, reqH: Int): Int {
        var inSampleSize = 1
        if (srcH > reqH || srcW > reqW) {
            val halfH = srcH / 2
            val halfW = srcW / 2
            while ((halfH / inSampleSize) >= reqH && (halfW / inSampleSize) >= reqW) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun recycleBitmaps() {
        bodyBitmap?.recycle()
        bodyBitmap = null
        lampsBitmap?.recycle()
        lampsBitmap = null
    }
}
