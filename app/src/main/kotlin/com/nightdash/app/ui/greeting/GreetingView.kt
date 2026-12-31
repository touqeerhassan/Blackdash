package com.nightdash.app.ui.greeting

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.nightdash.app.Design
import com.nightdash.app.car.CarPack
import com.nightdash.app.car.CarView
import java.util.Calendar
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin

/**
 * Full-screen Welcome (5.2 s) and Goodbye (3.3 s) sequences rendered as normal
 * Views inside MainActivity (never overlays, so the reverse camera always wins).
 */
class GreetingView(context: Context) : FrameLayout(context) {

    private val carView = CarView(context)
    private val horizonLine = View(context)
    private val textBlock = LinearLayout(context)
    private val headlineView = TextView(context)
    private val sublineView = TextView(context)

    private val activeAnimators = mutableListOf<Animator>()
    private var endRunnable: Runnable? = null
    private var onComplete: (() -> Unit)? = null
    private var isAnimatingGoodbye = false
    private var scale = 1f

    init {
        setBackgroundColor(Design.GROUND)
        isClickable = true
        isFocusable = true

        addView(carView)

        horizonLine.background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Design.GROUND, Design.ACCENT, Design.GROUND)
        )
        addView(horizonLine)

        textBlock.orientation = LinearLayout.VERTICAL
        textBlock.gravity = Gravity.CENTER_HORIZONTAL

        headlineView.setTextColor(Design.INK)
        headlineView.typeface = Design.light(context)
        headlineView.gravity = Gravity.CENTER_HORIZONTAL
        headlineView.setLineSpacing(0f, 1.15f)
        textBlock.addView(headlineView)

        sublineView.setTextColor(Design.INK_DIM)
        sublineView.typeface = Design.regular(context)
        sublineView.gravity = Gravity.CENTER_HORIZONTAL
        textBlock.addView(sublineView)

        addView(textBlock)

        // Any tap skips immediately.
        setOnClickListener {
            finishNow()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        applyResponsiveLayout(w, h)
    }

    private fun applyResponsiveLayout(w: Int, h: Int) {
        scale = Design.scaleFor(w, h)
        val isPortrait = h > w

        val carW = if (isPortrait) (w * 0.94f).toInt() else Design.px(840f, scale)
        val carH = (carW / CarView.ASPECT_RATIO).toInt()
        val carLeft = (w - carW) / 2
        val carTop = if (isPortrait) ((h * 0.42f) - carH * 0.5f).toInt().coerceAtLeast(Design.px(24f, scale))
        else Design.px(8f, scale) + ((h - Design.px(600f, scale)) / 3).coerceAtLeast(0)

        carView.layoutParams = LayoutParams(carW, carH).apply {
            leftMargin = carLeft
            topMargin = carTop
        }

        val lineTop = carTop + Design.px(370f, (carW / 840f))
        val lineW = if (isPortrait) (w * 0.9f).toInt() else Design.px(840f, scale)
        horizonLine.layoutParams = LayoutParams(lineW, Design.px(1.5f, scale).coerceAtLeast(1)).apply {
            leftMargin = (w - lineW) / 2
            topMargin = lineTop
        }

        headlineView.setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(46f, scale))
        sublineView.setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(22f, scale))
        (sublineView.layoutParams as? LinearLayout.LayoutParams)?.let {
            it.topMargin = Design.px(12f, scale)
            sublineView.layoutParams = it
        }

        val textTop = lineTop + Design.px(34f, scale)
        textBlock.layoutParams = LayoutParams(w - Design.px(48f, scale), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = Design.px(24f, scale)
            topMargin = textTop
        }
    }

    fun playWelcome(
        pack: CarPack,
        paintId: String,
        driverName: String,
        playChime: Boolean,
        done: () -> Unit
    ) {
        cancelRunning()
        isAnimatingGoodbye = false
        onComplete = done
        visibility = View.VISIBLE
        alpha = 1f

        carView.setCar(pack, paintId, lampsOn = false)
        carView.setBodyAlpha(1f)
        carView.setRevealProgress(0f)
        carView.setLampsAlpha(0f, keepLoaded = pack.lampsFile != null)

        horizonLine.visibility = View.VISIBLE
        horizonLine.scaleX = 0f
        horizonLine.alpha = 1f

        textBlock.alpha = 0f
        headlineView.text = "${timeGreeting()}, $driverName"
        sublineView.text = pack.name

        if (width > 0 && height > 0) applyResponsiveLayout(width, height)

        if (playChime) {
            playSoftChime(context)
        }

        // 0.0 to 0.8 s: Red floor line opens from center.
        val lineAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 800L
            interpolator = PathInterpolator(0.2f, 0.7f, 0.2f, 1f)
            addUpdateListener { horizonLine.scaleX = it.animatedValue as Float }
            start()
        }
        activeAnimators.add(lineAnim)

        // 0.7 to 2.4 s: Car revealed by a soft-edged sweep from left to right.
        val sweepAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = 700L
            duration = 1_700L
            interpolator = PathInterpolator(0.4f, 0f, 0.3f, 1f)
            addUpdateListener { carView.setRevealProgress(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    carView.setRevealProgress(1f)
                }
            })
            start()
        }
        activeAnimators.add(sweepAnim)

        // 2.4 to 3.0 s: Lights image fades in over the car (if car pack has one).
        if (pack.lampsFile != null) {
            val lampsAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                startDelay = 2_400L
                duration = 600L
                interpolator = DecelerateInterpolator()
                addUpdateListener { carView.setLampsAlpha(it.animatedValue as Float, keepLoaded = true) }
                start()
            }
            activeAnimators.add(lampsAnim)
        }

        // 2.4 to 3.2 s: Greeting and car name fade in.
        val textAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = 2_400L
            duration = 800L
            interpolator = DecelerateInterpolator()
            addUpdateListener { textBlock.alpha = it.animatedValue as Float }
            start()
        }
        activeAnimators.add(textAnim)

        // 5.2 s total: cut to Home.
        val r = Runnable { finishNow() }
        endRunnable = r
        postDelayed(r, 5_200L)
    }

    fun playGoodbye(
        pack: CarPack,
        paintId: String,
        driverName: String,
        tripSummaryText: String,
        done: () -> Unit
    ) {
        cancelRunning()
        isAnimatingGoodbye = true
        onComplete = done
        visibility = View.VISIBLE
        alpha = 1f

        carView.setCar(pack, paintId, lampsOn = pack.lampsFile != null)
        carView.setRevealProgress(1f)
        carView.setBodyAlpha(1f)
        carView.setLampsAlpha(if (pack.lampsFile != null) 1f else 0f, keepLoaded = pack.lampsFile != null)

        horizonLine.visibility = View.GONE
        textBlock.alpha = 1f
        headlineView.text = "Goodbye, $driverName"
        sublineView.text = tripSummaryText

        if (width > 0 && height > 0) applyResponsiveLayout(width, height)

        // 0.4 to 2.0 s: Lights double-blink (8%-18% and 32%-44% off).
        if (pack.lampsFile != null) {
            val blinkAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                startDelay = 400L
                duration = 1_600L
                interpolator = LinearInterpolator()
                addUpdateListener {
                    val p = it.animatedValue as Float
                    val off = (p in 0.08f..0.18f) || (p in 0.32f..0.44f)
                    carView.setLampsAlpha(if (off) 0.1f else 1f, keepLoaded = true)
                }
                start()
            }
            activeAnimators.add(blinkAnim)
        }

        // 2.2 to 3.1 s: Car and text fade to black.
        val sinkAnim = ValueAnimator.ofFloat(1f, 0f).apply {
            startDelay = 2_200L
            duration = 900L
            interpolator = AccelerateInterpolator()
            addUpdateListener {
                val a = it.animatedValue as Float
                carView.setBodyAlpha(a)
                textBlock.alpha = a
            }
            start()
        }
        activeAnimators.add(sinkAnim)

        // 3.3 s total.
        val r = Runnable { finishNow() }
        endRunnable = r
        postDelayed(r, 3_300L)
    }

    fun cancelRunning() {
        endRunnable?.let { removeCallbacks(it) }
        endRunnable = null
        for (anim in activeAnimators) {
            anim.cancel()
        }
        activeAnimators.clear()
        carView.releaseLampsBitmap()
    }

    private fun finishNow() {
        val cb = onComplete
        onComplete = null
        cancelRunning()
        if (!isAnimatingGoodbye) {
            carView.releaseLampsBitmap()
        }
        cb?.invoke()
    }

    private fun timeGreeting(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    private fun playSoftChime(context: Context) {
        thread(name = "nightdash-chime", isDaemon = true) {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@thread
            var focusRequest: AudioFocusRequest? = null
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val attrs = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(attrs)
                        .build()
                    focusRequest = req
                    am.requestAudioFocus(req)
                } else {
                    @Suppress("DEPRECATION")
                    am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                }

                val sampleRate = 22_050
                val durationMs = 460
                val numSamples = sampleRate * durationMs / 1000
                val samples = ShortArray(numSamples)
                val f1 = 440.0
                val f2 = 659.25
                for (i in 0 until numSamples) {
                    val t = i.toDouble() / sampleRate
                    val env = if (i < sampleRate / 40) {
                        i.toDouble() / (sampleRate / 40)
                    } else {
                        val decay = (i - sampleRate / 40).toDouble() / (numSamples - sampleRate / 40)
                        (1.0 - decay) * (1.0 - decay)
                    }
                    val tone = sin(2.0 * PI * f1 * t) * 0.55 + sin(2.0 * PI * f2 * t) * 0.45
                    samples[i] = (tone * env * 0.14 * Short.MAX_VALUE).toInt().toShort()
                }

                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(samples, 0, samples.size)
                track.play()
                Thread.sleep((durationMs + 60).toLong())
                track.stop()
                track.release()
            } catch (_: Exception) {
            } finally {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && focusRequest != null) {
                        am.abandonAudioFocusRequest(focusRequest)
                    } else {
                        @Suppress("DEPRECATION")
                        am.abandonAudioFocus(null)
                    }
                } catch (_: Exception) {
                }
            }
        }
    }
}
