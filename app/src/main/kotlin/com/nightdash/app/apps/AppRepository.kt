package com.nightdash.app.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import com.nightdash.app.Design
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Loads launchable apps, renders and caches dark/original icon tiles following
 * the IconRules spec, and resolves smart default dock packages.
 */
class AppRepository(private val context: Context) {

    private val pm: PackageManager = context.packageManager
    private val cacheDir: File = File(context.cacheDir, "icon_cache").apply { mkdirs() }
    private val memoryCache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    @Volatile
    private var cachedApps: List<AppItem> = emptyList()

    fun loadLaunchableApps(forceRefresh: Boolean = false): List<AppItem> {
        if (!forceRefresh && cachedApps.isNotEmpty()) return cachedApps
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        } catch (_: Exception) {
            emptyList()
        }

        val seen = LinkedHashSet<String>()
        val items = mutableListOf<AppItem>()
        for (info in resolved) {
            val pkg = info.activityInfo.packageName
            if (pkg == context.packageName) continue
            val act = info.activityInfo.name
            val unique = "$pkg/$act"
            if (!seen.add(unique)) continue
            val label = try {
                info.loadLabel(pm).toString().replace('\n', ' ').trim().ifBlank { pkg }
            } catch (_: Exception) {
                pkg
            }
            val versionKey = readVersionKey(pkg)
            items.add(AppItem(pkg, act, label, versionKey))
        }
        items.sortBy { it.label.lowercase(Locale.US) }
        // Built-in tile matching the prototype so driver can always reach Night Dash Settings.
        items.add(
            AppItem(
                packageName = context.packageName,
                activityName = "SETTINGS",
                label = "Launcher",
                versionKey = "1",
                isBuiltInSettings = true
            )
        )
        cachedApps = items
        return items
    }

    fun launch(item: AppItem): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setClassName(item.packageName, item.activityName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            val fallback = pm.getLaunchIntentForPackage(item.packageName) ?: return false
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(fallback)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    fun findDefaultPackage(vararg keywords: String): String? {
        val apps = loadLaunchableApps().filter { !it.isBuiltInSettings }
        for (kw in keywords) {
            val needle = kw.lowercase(Locale.US)
            val hit = apps.firstOrNull {
                it.packageName.lowercase(Locale.US).contains(needle) ||
                    it.label.lowercase(Locale.US).contains(needle)
            }
            if (hit != null) return hit.packageName
        }
        return null
    }

    fun getIconBitmap(item: AppItem, sizePx: Int, radiusPx: Float, darkMode: Boolean): Bitmap {
        val safeSize = sizePx.coerceIn(32, 256)
        val mode = if (darkMode) "dark" else "orig"
        val key = "${item.packageName}_${item.versionKey}_${mode}_$safeSize"
        memoryCache.get(key)?.let { return it }

        val cacheFile = File(cacheDir, "${sanitizeKey(key)}.png")
        if (!item.isBuiltInSettings && cacheFile.exists()) {
            BitmapFactory.decodeFile(cacheFile.absolutePath)?.let { bmp ->
                memoryCache.put(key, bmp)
                return bmp
            }
        }

        val rendered = if (item.isBuiltInSettings) {
            renderBuiltInSettingsTile(safeSize, radiusPx, darkMode)
        } else {
            renderAppIcon(item, safeSize, radiusPx, darkMode)
        }

        memoryCache.put(key, rendered)
        if (!item.isBuiltInSettings) {
            try {
                FileOutputStream(cacheFile).use { out ->
                    rendered.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            } catch (_: Exception) {
            }
        }
        return rendered
    }

    fun clearMemoryCache() {
        memoryCache.evictAll()
    }

    private fun renderBuiltInSettingsTile(sizePx: Int, radiusPx: Float, darkMode: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if (darkMode) {
            val d = Design.darkBoxIcon(
                context = context,
                resId = com.nightdash.app.R.drawable.ic_car,
                iconColor = Design.ACCENT,
                boxSizePx = sizePx,
                iconSizePx = (sizePx * 0.54f).toInt(),
                radiusPx = radiusPx
            )
            d.setBounds(0, 0, sizePx, sizePx)
            d.draw(canvas)
        } else {
            val bg = Design.cardDrawable(0xFFE0DDD6.toInt(), radiusPx)
            bg.setBounds(0, 0, sizePx, sizePx)
            bg.draw(canvas)
            val icon = Design.vectorIcon(context, com.nightdash.app.R.drawable.ic_car, 0xFFC23A2A.toInt())
            val pad = (sizePx * 0.23f).toInt()
            icon?.setBounds(pad, pad, sizePx - pad, sizePx - pad)
            icon?.draw(canvas)
        }
        return bmp
    }

    private fun renderAppIcon(item: AppItem, sizePx: Int, radiusPx: Float, darkMode: Boolean): Bitmap {
        val drawable = try {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(item.packageName, item.activityName)
            pm.getActivityIcon(intent)
        } catch (_: Exception) {
            try {
                pm.getApplicationIcon(item.packageName)
            } catch (_: Exception) {
                null
            }
        }

        if (drawable == null) {
            return renderLetterFallback(item.label, sizePx, radiusPx)
        }

        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val clipPath = Path().apply {
            addRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), radiusPx, radiusPx, Path.Direction.CW)
        }

        if (!darkMode) {
            canvas.save()
            canvas.clipPath(clipPath)
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
            canvas.restore()
            return out
        }

        // Rule 1: Adaptive (layered) icons on Android 8+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && drawable is AdaptiveIconDrawable) {
            val fg = drawable.foreground
            val bg = drawable.background
            if (fg != null) {
                drawDarkTileBackground(canvas, sizePx, radiusPx)
                val fgBmp = drawDrawableScaled(fg, sizePx, insetRatio = -0.18f)
                val tintColor = if (isMostlyPale(fgBmp)) {
                    val dominant = bg?.let { sampleDominantColor(drawDrawableScaled(it, 36, 0f)) }
                    softenColor(dominant ?: Design.INK)
                } else {
                    null
                }
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                if (tintColor != null) {
                    paint.colorFilter = PorterDuffColorFilter(tintColor, PorterDuff.Mode.SRC_ATOP)
                } else {
                    paint.colorFilter = softenFilter()
                }
                canvas.save()
                canvas.clipPath(clipPath)
                canvas.drawBitmap(fgBmp, 0f, 0f, paint)
                canvas.restore()
                fgBmp.recycle()
                return out
            }
        }

        // Render non-adaptive icon once to inspect background type.
        val raw = drawDrawableScaled(drawable, sizePx, insetRatio = 0f)
        return when (classifyLegacyIcon(raw)) {
            LegacyKind.TRANSPARENT -> {
                drawDarkTileBackground(canvas, sizePx, radiusPx)
                val pad = sizePx * 0.14f
                val dest = RectF(pad, pad, sizePx - pad, sizePx - pad)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = softenFilter()
                }
                canvas.drawBitmap(raw, null, dest, paint)
                raw.recycle()
                out
            }
            LegacyKind.FLAT_ON_WHITE -> {
                drawDarkTileBackground(canvas, sizePx, radiusPx)
                stripWhiteAndSoften(raw)
                val pad = sizePx * 0.10f
                val dest = RectF(pad, pad, sizePx - pad, sizePx - pad)
                canvas.save()
                canvas.clipPath(clipPath)
                canvas.drawBitmap(raw, null, dest, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                canvas.restore()
                raw.recycle()
                out
            }
            LegacyKind.FULL_PICTURE -> {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = dimFilter(0.45f)
                }
                canvas.save()
                canvas.clipPath(clipPath)
                canvas.drawColor(Color.BLACK)
                canvas.drawBitmap(raw, 0f, 0f, paint)
                canvas.restore()
                raw.recycle()
                out
            }
        }
    }

    private fun renderLetterFallback(label: String, sizePx: Int, radiusPx: Float): Bitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        drawDarkTileBackground(canvas, sizePx, radiusPx)
        val letter = label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Design.INK
            typeface = Design.medium(context)
            textSize = sizePx * 0.50f
            textAlign = Paint.Align.CENTER
        }
        val y = sizePx * 0.5f - (paint.descent() + paint.ascent()) * 0.5f
        canvas.drawText(letter, sizePx * 0.5f, y, paint)
        return out
    }

    private fun drawDarkTileBackground(canvas: Canvas, sizePx: Int, radiusPx: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, sizePx.toFloat(),
                Design.TILE_TOP,
                Design.TILE_BOTTOM,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), radiusPx, radiusPx, paint)
    }

    private fun drawDrawableScaled(drawable: Drawable, sizePx: Int, insetRatio: Float): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val inset = (sizePx * insetRatio).toInt()
        drawable.mutate().setBounds(inset, inset, sizePx - inset, sizePx - inset)
        drawable.draw(canvas)
        return bmp
    }

    private enum class LegacyKind { TRANSPARENT, FLAT_ON_WHITE, FULL_PICTURE }

    private fun classifyLegacyIcon(bmp: Bitmap): LegacyKind {
        val w = bmp.width
        val h = bmp.height
        if (w < 8 || h < 8) return LegacyKind.TRANSPARENT

        var transparentBorder = 0
        var paleBorder = 0
        var totalBorder = 0
        val step = max(1, w / 16)
        val yCoords = listOf(1, h - 2)
        for (y in yCoords) {
            for (x in 1 until w - 1 step step) {
                val c = bmp.getPixel(x, y)
                totalBorder++
                val a = Color.alpha(c)
                if (a < 40) {
                    transparentBorder++
                } else if (isPalePixel(c)) {
                    paleBorder++
                }
            }
        }
        val xCoords = listOf(1, w - 2)
        for (x in xCoords) {
            for (y in 1 until h - 1 step step) {
                val c = bmp.getPixel(x, y)
                totalBorder++
                val a = Color.alpha(c)
                if (a < 40) {
                    transparentBorder++
                } else if (isPalePixel(c)) {
                    paleBorder++
                }
            }
        }
        if (totalBorder == 0) return LegacyKind.FULL_PICTURE
        return when {
            transparentBorder > totalBorder * 0.45 -> LegacyKind.TRANSPARENT
            paleBorder > totalBorder * 0.55 -> LegacyKind.FLAT_ON_WHITE
            else -> LegacyKind.FULL_PICTURE
        }
    }

    private fun stripWhiteAndSoften(bmp: Bitmap) {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val hsv = FloatArray(3)
        for (i in pixels.indices) {
            val c = pixels[i]
            val a = Color.alpha(c)
            if (a < 20) continue
            if (isPalePixel(c)) {
                pixels[i] = Color.TRANSPARENT
            } else {
                Color.colorToHSV(c, hsv)
                hsv[1] = (hsv[1] * 0.62f).coerceIn(0f, 1f)
                hsv[2] = (hsv[2] * 0.78f).coerceIn(0.25f, 0.76f)
                pixels[i] = Color.HSVToColor(a, hsv)
            }
        }
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun isMostlyPale(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        val step = max(1, w / 24)
        var opaque = 0
        var pale = 0
        for (y in 0 until h step step) {
            for (x in 0 until w step step) {
                val c = bmp.getPixel(x, y)
                if (Color.alpha(c) > 80) {
                    opaque++
                    if (isPalePixel(c)) pale++
                }
            }
        }
        return opaque > 0 && pale > opaque * 0.70
    }

    private fun sampleDominantColor(bmp: Bitmap): Int? {
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var count = 0L
        for (y in 4 until bmp.height - 4 step 4) {
            for (x in 4 until bmp.width - 4 step 4) {
                val c = bmp.getPixel(x, y)
                if (Color.alpha(c) > 160 && !isPalePixel(c)) {
                    rSum += Color.red(c)
                    gSum += Color.green(c)
                    bSum += Color.blue(c)
                    count++
                }
            }
        }
        bmp.recycle()
        if (count == 0L) return null
        return Color.rgb((rSum / count).toInt(), (gSum / count).toInt(), (bSum / count).toInt())
    }

    private fun softenColor(color: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        hsv[1] = min(hsv[1] * 0.58f, 0.55f)
        hsv[2] = hsv[2].coerceIn(0.45f, 0.68f)
        return Color.HSVToColor(hsv)
    }

    private fun isPalePixel(c: Int): Boolean {
        val r = Color.red(c)
        val g = Color.green(c)
        val b = Color.blue(c)
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
        val sat = if (maxC == 0) 0.0 else (maxC - minC).toDouble() / maxC
        return lum > 0.78 && sat < 0.22
    }

    private fun softenFilter(): ColorMatrixColorFilter {
        val sat = ColorMatrix().apply { setSaturation(0.62f) }
        val dim = ColorMatrix().apply { setScale(0.76f, 0.76f, 0.76f, 1f) }
        sat.postConcat(dim)
        return ColorMatrixColorFilter(sat)
    }

    private fun dimFilter(factor: Float): ColorMatrixColorFilter {
        val cm = ColorMatrix().apply { setScale(factor, factor, factor, 1f) }
        return ColorMatrixColorFilter(cm)
    }

    private fun readVersionKey(packageName: String): String {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            "${code}_${info.lastUpdateTime}"
        } catch (_: Exception) {
            "0"
        }
    }

    private fun sanitizeKey(raw: String): String = raw.replace(Regex("[^a-zA-Z0-9._-]"), "_")
}
