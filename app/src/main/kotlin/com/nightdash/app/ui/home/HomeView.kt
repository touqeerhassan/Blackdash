package com.nightdash.app.ui.home

import android.content.Context
import android.graphics.Bitmap
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.nightdash.app.Design
import com.nightdash.app.Prefs
import com.nightdash.app.R
import com.nightdash.app.car.CarPack
import com.nightdash.app.car.CarView
import com.nightdash.app.media.NowPlaying
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Approved Home screen at 1024x600 design canvas, scaled by min(w/1024, h/600).
 * Nothing animates while Home is idle.
 */
class HomeView(
    context: Context,
    private val onDimTap: () -> Unit,
    private val onProjectionTap: () -> Unit,
    private val onDockSlotTap: (slotIndex: Int) -> Unit,
    private val onPrevTap: () -> Unit,
    private val onPlayPauseTap: () -> Unit,
    private val onNextTap: () -> Unit
) : FrameLayout(context) {

    private class DockSlotUi(
        val container: LinearLayout,
        val icon: ImageView,
        val label: TextView
    )

    private val clockView = TextView(context)
    private val dateView = TextView(context)
    private val headerLeft = LinearLayout(context)

    private val dimButton = LinearLayout(context)
    private val dimIcon = ImageView(context)
    private val dimLabel = TextView(context)

    private val carView = CarView(context)
    private val carNameView = TextView(context)

    private val mediaBlock = LinearLayout(context)
    private val mediaTitle = TextView(context)
    private val mediaSubtitle = TextView(context)
    private val progressTrack = FrameLayout(context)
    private val progressFill = View(context)
    private val transportRow = LinearLayout(context)
    private val prevBtn = ImageView(context)
    private val playBtn = ImageView(context)
    private val nextBtn = ImageView(context)

    private val dockRow = LinearLayout(context)
    private val projectionCard = LinearLayout(context)
    private val projectionIcon = ImageView(context)
    private val projectionTextCol = LinearLayout(context)
    private val projectionTitle = TextView(context)
    private val projectionSubtitle = TextView(context)
    private val dockSlots = mutableListOf<DockSlotUi>()

    private val timeFormat = SimpleDateFormat("h:mm", Locale.US)
    private val dateFormat = SimpleDateFormat("EEEE d MMMM", Locale.US)

    private var lastIsPlaying = false
    private var lastProgress = 0f
    private var scale = 1f

    init {
        setBackgroundColor(Design.GROUND)

        // Clock & date (top-left)
        headerLeft.orientation = LinearLayout.HORIZONTAL
        headerLeft.gravity = Gravity.BOTTOM

        clockView.setTextColor(Design.INK)
        clockView.typeface = Design.light(context)
        clockView.letterSpacing = -0.015f
        clockView.includeFontPadding = false
        headerLeft.addView(clockView)

        dateView.setTextColor(Design.INK_DIM)
        dateView.typeface = Design.regular(context)
        dateView.includeFontPadding = false
        headerLeft.addView(dateView)
        addView(headerLeft)

        // Dim cycle button (top-right)
        dimButton.orientation = LinearLayout.HORIZONTAL
        dimButton.gravity = Gravity.CENTER_VERTICAL
        dimButton.contentDescription = "Change dim level"
        dimButton.setOnClickListener { onDimTap() }

        dimIcon.setImageDrawable(Design.vectorIcon(context, R.drawable.ic_moon, Design.INK))
        dimButton.addView(dimIcon)

        dimLabel.setTextColor(Design.INK)
        dimLabel.typeface = Design.regular(context)
        dimButton.addView(dimLabel)
        addView(dimButton)

        // Car hero & model name (left)
        addView(carView)
        carNameView.setTextColor(Design.INK_DIM)
        carNameView.typeface = Design.regular(context)
        addView(carNameView)

        // Now playing widget (right)
        mediaBlock.orientation = LinearLayout.VERTICAL

        mediaTitle.setTextColor(Design.INK)
        mediaTitle.typeface = Design.medium(context)
        mediaTitle.maxLines = 1
        mediaTitle.ellipsize = TextUtils.TruncateAt.END
        mediaBlock.addView(mediaTitle)

        mediaSubtitle.setTextColor(Design.INK_DIM)
        mediaSubtitle.typeface = Design.regular(context)
        mediaSubtitle.maxLines = 1
        mediaSubtitle.ellipsize = TextUtils.TruncateAt.END
        mediaBlock.addView(mediaSubtitle)

        progressTrack.setBackgroundColor(Design.LINE)
        progressFill.setBackgroundColor(Design.INK_DIM)
        progressTrack.addView(progressFill, LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT))
        mediaBlock.addView(progressTrack)

        transportRow.orientation = LinearLayout.HORIZONTAL
        transportRow.gravity = Gravity.CENTER_VERTICAL

        prevBtn.scaleType = ImageView.ScaleType.CENTER
        prevBtn.contentDescription = "Previous track"
        prevBtn.setImageDrawable(Design.vectorIcon(context, R.drawable.ic_prev, Design.INK))
        prevBtn.setOnClickListener { onPrevTap() }

        playBtn.scaleType = ImageView.ScaleType.CENTER
        playBtn.contentDescription = "Play or pause"
        playBtn.setImageDrawable(Design.vectorIcon(context, R.drawable.ic_play, Design.INK))
        playBtn.setOnClickListener { onPlayPauseTap() }

        nextBtn.scaleType = ImageView.ScaleType.CENTER
        nextBtn.contentDescription = "Next track"
        nextBtn.setImageDrawable(Design.vectorIcon(context, R.drawable.ic_next, Design.INK))
        nextBtn.setOnClickListener { onNextTap() }

        transportRow.addView(prevBtn)
        transportRow.addView(playBtn)
        transportRow.addView(nextBtn)
        mediaBlock.addView(transportRow)
        addView(mediaBlock)

        // Dock row (bottom, 2:1:1:1:1)
        dockRow.orientation = LinearLayout.HORIZONTAL
        dockRow.gravity = Gravity.CENTER_VERTICAL

        projectionCard.orientation = LinearLayout.HORIZONTAL
        projectionCard.gravity = Gravity.CENTER_VERTICAL
        projectionCard.setOnClickListener { onProjectionTap() }

        projectionIcon.setImageDrawable(Design.vectorIcon(context, R.drawable.ic_projection, Design.ACCENT))
        projectionCard.addView(projectionIcon)

        projectionTextCol.orientation = LinearLayout.VERTICAL
        projectionTitle.setTextColor(Design.INK)
        projectionTitle.typeface = Design.medium(context)
        projectionTitle.text = "CarPlay"
        projectionTitle.maxLines = 1
        projectionTitle.ellipsize = TextUtils.TruncateAt.END
        projectionTextCol.addView(projectionTitle)

        projectionSubtitle.setTextColor(Design.INK_SOFT)
        projectionSubtitle.typeface = Design.regular(context)
        projectionSubtitle.text = "Tap to connect"
        projectionSubtitle.maxLines = 1
        projectionSubtitle.ellipsize = TextUtils.TruncateAt.END
        projectionTextCol.addView(projectionSubtitle)

        projectionCard.addView(projectionTextCol)
        dockRow.addView(projectionCard)

        val defaultLabels = listOf("Phone", "Radio", "Music", "Apps")
        for (i in 0..3) {
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setOnClickListener { onDockSlotTap(i) }
            }
            val icon = ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val label = TextView(context).apply {
                setTextColor(Design.INK)
                typeface = Design.regular(context)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                text = defaultLabels[i]
            }
            col.addView(icon)
            col.addView(label)
            dockSlots.add(DockSlotUi(col, icon, label))
            dockRow.addView(col)
        }
        addView(dockRow)

        updateClock()
        updateMedia(NowPlaying.State.EMPTY)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        applyLayout(w, h)
    }

    private fun applyLayout(w: Int, h: Int) {
        scale = Design.scaleFor(w, h)
        val isPortrait = h > w

        // Clock & date
        clockView.setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(76f, scale))
        dateView.setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(22f, scale))
        dateView.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            leftMargin = Design.px(20f, scale)
            bottomMargin = Design.px(10f, scale)
        }
        headerLeft.layoutParams = LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            leftMargin = Design.px(if (isPortrait) 24f else 40f, scale)
            topMargin = Design.px(26f, scale)
        }

        // Dim button pinned right
        val dimIconSize = Design.px(30f, scale)
        dimIcon.layoutParams = LinearLayout.LayoutParams(dimIconSize, dimIconSize)
        dimLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(22f, scale))
        dimLabel.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = Design.px(14f, scale) }
        dimButton.setPadding(Design.px(16f, scale), 0, Design.px(16f, scale), 0)
        dimButton.layoutParams = LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Design.px(76f, scale)
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            rightMargin = Design.px(24f, scale)
            topMargin = Design.px(20f, scale)
        }

        // Dock pinned to bottom
        val dockH = Design.px(124f, scale)
        val dockSide = Design.px(24f, scale)
        val dockBottom = Design.px(24f, scale)
        val dockGap = Design.px(12f, scale)

        dockRow.layoutParams = LayoutParams(w - dockSide * 2, dockH).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            leftMargin = dockSide
            bottomMargin = dockBottom
        }

        projectionCard.background = Design.cardDrawable(Design.SURFACE_RAISED, Design.px(14f, scale).toFloat())
        projectionCard.setPadding(Design.px(28f, scale), 0, Design.px(20f, scale), 0)
        projectionCard.layoutParams = LinearLayout.LayoutParams(0, dockH, 2f).apply {
            rightMargin = dockGap
        }
        val pIconSize = Design.px(46f, scale)
        projectionIcon.layoutParams = LinearLayout.LayoutParams(pIconSize, pIconSize)
        projectionTextCol.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Design.px(20f, scale)
        }
        projectionTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(28f, scale))
        projectionSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(20f, scale))

        val slotIconSize = Design.px(76f, scale)
        for (i in dockSlots.indices) {
            val s = dockSlots[i]
            s.container.layoutParams = LinearLayout.LayoutParams(0, dockH, 1f).apply {
                if (i < dockSlots.lastIndex) rightMargin = dockGap
            }
            s.icon.layoutParams = LinearLayout.LayoutParams(slotIconSize, slotIconSize)
            s.label.setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(20f, scale))
            s.label.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Design.px(10f, scale) }
        }

        // Media block & Car layout (landscape vs portrait)
        mediaTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(30f, scale))
        mediaSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(22f, scale))
        (mediaSubtitle.layoutParams as? LinearLayout.LayoutParams)?.apply {
            topMargin = Design.px(6f, scale)
            mediaSubtitle.layoutParams = this
        }
        progressTrack.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            Design.px(3f, scale).coerceAtLeast(2)
        ).apply { topMargin = Design.px(24f, scale) }

        val transportH = Design.px(88f, scale)
        transportRow.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            transportH
        ).apply { topMargin = Design.px(20f, scale) }
        val tGap = Design.px(8f, scale)
        val iconPadSmall = Design.px(26f, scale)
        val iconPadPlay = Design.px(24f, scale)
        prevBtn.setPadding(iconPadSmall, iconPadSmall, iconPadSmall, iconPadSmall)
        nextBtn.setPadding(iconPadSmall, iconPadSmall, iconPadSmall, iconPadSmall)
        playBtn.setPadding(iconPadPlay, iconPadPlay, iconPadPlay, iconPadPlay)
        playBtn.background = Design.cardDrawable(
            fillColor = 0x00000000,
            radiusPx = transportH * 0.5f,
            strokePx = Design.px(1.2f, scale).coerceAtLeast(1),
            strokeColor = Design.RING
        )
        prevBtn.layoutParams = LinearLayout.LayoutParams(0, transportH, 1f).apply { rightMargin = tGap }
        playBtn.layoutParams = LinearLayout.LayoutParams(0, transportH, 1f).apply { rightMargin = tGap }
        nextBtn.layoutParams = LinearLayout.LayoutParams(0, transportH, 1f)

        carNameView.setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(22f, scale))

        if (isPortrait) {
            val carW = w - Design.px(16f, scale)
            val carH = (carW / CarView.ASPECT_RATIO).toInt()
            val carTop = Design.px(120f, scale)
            carView.layoutParams = LayoutParams(carW, carH).apply {
                leftMargin = (w - carW) / 2
                topMargin = carTop
            }
            carNameView.layoutParams = LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = Design.px(24f, scale)
                topMargin = carTop + carH + Design.px(8f, scale)
            }
            mediaBlock.layoutParams = LayoutParams(
                w - Design.px(48f, scale),
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = Design.px(24f, scale)
                topMargin = carTop + carH + Design.px(56f, scale)
            }
        } else {
            val carW = Design.px(672f, scale)
            val carH = Design.px(303f, scale)
            val extraH = ((h - dockH - dockBottom - Design.px(452f, scale)) / 2).coerceAtLeast(0)
            carView.layoutParams = LayoutParams(carW, carH).apply {
                leftMargin = Design.px(4f, scale)
                topMargin = Design.px(112f, scale) + extraH
            }
            carNameView.layoutParams = LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = Design.px(40f, scale)
                topMargin = Design.px(410f, scale) + extraH
            }

            val mediaW = Design.px(304f, scale)
            mediaBlock.layoutParams = LayoutParams(mediaW, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.TOP or Gravity.END
                rightMargin = Design.px(24f, scale)
                topMargin = Design.px(164f, scale) + extraH
            }
        }

        progressTrack.post { applyProgressWidth(lastProgress) }
    }

    fun updateClock() {
        val now = Date()
        clockView.text = timeFormat.format(now)
        dateView.text = dateFormat.format(now)
    }

    fun updateDimLabel(level: Prefs.DimLevel) {
        dimLabel.text = level.label
    }

    fun updateCar(pack: CarPack, paintId: String, lampsOn: Boolean) {
        carView.setCar(pack, paintId, lampsOn)
        carNameView.text = pack.name
    }

    fun releaseCarLamps() {
        carView.releaseLampsBitmap()
    }

    fun updateProjection(label: String, subtitle: String) {
        projectionTitle.text = label
        projectionSubtitle.text = subtitle
    }

    fun updateDockSlotDefault(slotIndex: Int, label: String, iconResId: Int, iconColor: Int) {
        val slot = dockSlots.getOrNull(slotIndex) ?: return
        val boxPx = Design.px(76f, scale).coerceAtLeast(48)
        slot.label.text = label
        slot.icon.setImageDrawable(
            Design.darkBoxIcon(
                context = context,
                resId = iconResId,
                iconColor = iconColor,
                boxSizePx = boxPx,
                iconSizePx = (boxPx * 0.55f).toInt(),
                radiusPx = Design.px(18f, scale).toFloat()
            )
        )
    }

    fun updateDockSlotBitmap(slotIndex: Int, label: String, bitmap: Bitmap) {
        val slot = dockSlots.getOrNull(slotIndex) ?: return
        slot.label.text = label
        slot.icon.setImageBitmap(bitmap)
    }

    fun updateMedia(state: NowPlaying.State) {
        mediaTitle.text = state.title
        mediaSubtitle.text = state.subtitle
        lastProgress = state.progress
        applyProgressWidth(state.progress)
        if (state.isPlaying != lastIsPlaying) {
            lastIsPlaying = state.isPlaying
            playBtn.setImageDrawable(
                if (state.isPlaying) {
                    Design.vectorIcon(context, R.drawable.ic_pause, Design.INK)
                } else {
                    Design.vectorIcon(context, R.drawable.ic_play, Design.INK)
                }
            )
        }
    }

    private fun applyProgressWidth(fraction: Float) {
        val w = progressTrack.width
        if (w <= 0) return
        val lp = progressFill.layoutParams
        lp.width = (w * fraction.coerceIn(0f, 1f)).toInt()
        progressFill.layoutParams = lp
    }
}
