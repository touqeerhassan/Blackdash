package com.nightdash.app.ui.settings

import android.content.Context
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nightdash.app.Design
import com.nightdash.app.Prefs
import com.nightdash.app.car.CarPack
import com.nightdash.app.car.CarView

/**
 * Settings and car choice screen matching the prototype above the fold:
 * car picker cards (auto-populated from assets/cars/), paint swatch row,
 * 2-column primary rows, plus scrollable controls for Phase 3/4/5 options
 * and a read-only unit diagnostics line.
 */
class SettingsView(
    context: Context,
    private val onBack: () -> Unit,
    private val onSelectCar: (CarPack) -> Unit,
    private val onSelectPaint: (paintId: String) -> Unit,
    private val onEditDriverName: () -> Unit,
    private val onToggleWelcomeMode: () -> Unit,
    private val onToggleDimAfterSunset: () -> Unit,
    private val onToggleWelcomeSound: () -> Unit,
    private val onToggleIcons: () -> Unit,
    private val onPickProjection: () -> Unit,
    private val onToggleGoodbye: () -> Unit,
    private val onToggleOverlay: () -> Unit,
    private val onToggleBacklight: () -> Unit,
    private val onOpenNotificationAccess: () -> Unit,
    private val onEditSunsetLocation: () -> Unit,
    private val onRequestLocationPermission: () -> Unit,
    private val onPreviewWelcome: () -> Unit,
    private val onPreviewGoodbye: () -> Unit,
    private val onOpenStockLauncher: () -> Unit
) : FrameLayout(context) {

    data class State(
        val cars: List<CarPack>,
        val selectedCar: CarPack,
        val selectedPaintId: String,
        val driverName: String,
        val welcomeModeLabel: String,
        val dimAfterSunset: Boolean,
        val welcomeSound: Boolean,
        val darkIcons: Boolean,
        val projectionLabel: String,
        val goodbyeEnabled: Boolean,
        val overlayEnabled: Boolean,
        val overlayGranted: Boolean,
        val backlightEnabled: Boolean,
        val writeSettingsGranted: Boolean,
        val notificationAccessGranted: Boolean,
        val sunsetCoordsText: String,
        val locationGranted: Boolean,
        val diagnosticsText: String
    )

    private val backBtn = LinearLayout(context)
    private val backChevron = ImageView(context)
    private val backTitle = TextView(context)

    private val scrollView = ScrollView(context)
    private val contentCol = LinearLayout(context)
    private val carsRow = LinearLayout(context)
    private val carsScroll = HorizontalScrollView(context)
    private val paintRow = LinearLayout(context)
    private val paintLabel = TextView(context)
    private val paintChips = LinearLayout(context)
    private val primaryRowsContainer = LinearLayout(context)
    private val extraRowsContainer = LinearLayout(context)
    private val diagnosticsView = TextView(context)

    private var scale = 1f
    private var lastState: State? = null

    init {
        setBackgroundColor(Design.GROUND)

        backBtn.orientation = LinearLayout.HORIZONTAL
        backBtn.gravity = Gravity.CENTER_VERTICAL
        backBtn.setOnClickListener { onBack() }

        backChevron.setImageDrawable(Design.vectorIcon(context, com.nightdash.app.R.drawable.ic_back, Design.INK))
        backBtn.addView(backChevron)

        backTitle.text = "Settings"
        backTitle.setTextColor(Design.INK)
        backTitle.typeface = Design.medium(context)
        backBtn.addView(backTitle)
        addView(backBtn)

        contentCol.orientation = LinearLayout.VERTICAL

        carsRow.orientation = LinearLayout.HORIZONTAL
        carsScroll.isHorizontalScrollBarEnabled = false
        carsScroll.isFillViewport = true
        carsScroll.addView(carsRow)
        contentCol.addView(carsScroll)

        paintRow.orientation = LinearLayout.HORIZONTAL
        paintRow.gravity = Gravity.CENTER_VERTICAL
        paintLabel.text = "Paint"
        paintLabel.setTextColor(Design.INK)
        paintLabel.typeface = Design.regular(context)
        paintRow.addView(paintLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        paintChips.orientation = LinearLayout.HORIZONTAL
        paintChips.gravity = Gravity.CENTER_VERTICAL
        paintRow.addView(paintChips)
        contentCol.addView(paintRow)

        primaryRowsContainer.orientation = LinearLayout.VERTICAL
        contentCol.addView(primaryRowsContainer)

        extraRowsContainer.orientation = LinearLayout.VERTICAL
        contentCol.addView(extraRowsContainer)

        diagnosticsView.setTextColor(Design.INK_DIM)
        diagnosticsView.typeface = Design.regular(context)
        contentCol.addView(diagnosticsView)

        scrollView.isVerticalScrollBarEnabled = false
        scrollView.addView(
            contentCol,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        addView(scrollView)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        applyLayout(w, h)
        lastState?.let { render(it) }
    }

    private fun applyLayout(w: Int, h: Int) {
        scale = Design.scaleFor(w, h)

        val headerH = Design.px(76f, scale)
        val chevSize = Design.px(32f, scale)
        backChevron.layoutParams = LinearLayout.LayoutParams(chevSize, chevSize)
        backTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(28f, scale))
        backTitle.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = Design.px(12f, scale) }
        backBtn.setPadding(Design.px(10f, scale), 0, Design.px(16f, scale), 0)
        backBtn.layoutParams = LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, headerH).apply {
            leftMargin = Design.px(18f, scale)
            topMargin = Design.px(20f, scale)
        }

        val side = Design.px(24f, scale)
        val top = Design.px(112f, scale)
        scrollView.layoutParams = LayoutParams(w - side * 2, (h - top).coerceAtLeast(100)).apply {
            leftMargin = side
            topMargin = top
        }
        contentCol.setPadding(0, 0, 0, Design.px(28f, scale))

        paintLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(22f, scale))
        paintRow.setPadding(Design.px(24f, scale), 0, Design.px(24f, scale), 0)
        paintRow.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            Design.px(76f, scale)
        ).apply { topMargin = Design.px(8f, scale) }

        diagnosticsView.setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(20f, scale))
        diagnosticsView.setPadding(Design.px(24f, scale), Design.px(18f, scale), Design.px(24f, scale), 0)
    }

    fun render(state: State) {
        lastState = state
        renderCarCards(state)
        renderPaintChips(state)
        renderPrimaryRows(state)
        renderExtraRows(state)
        diagnosticsView.text = state.diagnosticsText
    }

    private fun renderCarCards(state: State) {
        carsRow.removeAllViews()
        val cardH = Design.px(200f, scale)
        val gap = Design.px(12f, scale)
        val totalW = (width - Design.px(48f, scale)).coerceAtLeast(Design.px(600f, scale))
        val visibleCols = if (height > width && width > 0) 1 else 2
        val cardW = if (state.cars.size <= visibleCols) {
            (totalW - gap * (visibleCols - 1)) / visibleCols
        } else {
            Design.px(440f, scale)
        }
        val radius = Design.px(14f, scale).toFloat()
        val borderPx = Design.px(2f, scale).coerceAtLeast(2)

        for (i in state.cars.indices) {
            val pack = state.cars[i]
            val selected = pack.id == state.selectedCar.id
            val paintId = if (selected) state.selectedPaintId else pack.defaultColour
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = Design.cardDrawable(
                    fillColor = Design.SURFACE,
                    radiusPx = radius,
                    strokePx = borderPx,
                    strokeColor = if (selected) Design.INK_DIM else Design.SURFACE
                )
                setPadding(
                    Design.px(24f, scale),
                    Design.px(14f, scale),
                    Design.px(24f, scale),
                    Design.px(14f, scale)
                )
                setOnClickListener { onSelectCar(pack) }
            }

            val thumbW = Design.px(300f, scale)
            val thumbH = Design.px(135f, scale)
            val carView = CarView(context).apply {
                setCar(pack, paintId, lampsOn = selected)
            }
            card.addView(
                carView,
                LinearLayout.LayoutParams(thumbW, thumbH).apply { gravity = Gravity.CENTER_HORIZONTAL }
            )

            val footer = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val nameTv = TextView(context).apply {
                text = pack.name
                setTextColor(Design.INK)
                typeface = Design.regular(context)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(22f, scale))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            footer.addView(nameTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (selected) {
                val badge = TextView(context).apply {
                    text = "This car"
                    setTextColor(Design.ACCENT)
                    typeface = Design.regular(context)
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(22f, scale))
                }
                footer.addView(badge)
            }
            card.addView(
                footer,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            )

            val lp = if (state.cars.size <= visibleCols) {
                LinearLayout.LayoutParams(0, cardH, 1f)
            } else {
                LinearLayout.LayoutParams(cardW, cardH)
            }.apply {
                if (i < state.cars.lastIndex) rightMargin = gap
            }
            carsRow.addView(card, lp)
        }
    }

    private fun renderPaintChips(state: State) {
        paintChips.removeAllViews()
        val chipH = Design.px(60f, scale)
        val swatchSize = Design.px(32f, scale)
        val borderPx = Design.px(2f, scale).coerceAtLeast(2)
        val gap = Design.px(12f, scale)

        val colours = state.selectedCar.colours
        for (i in colours.indices) {
            val paint = colours[i]
            val active = paint.id == state.selectedPaintId
            val chip = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(Design.px(14f, scale), 0, Design.px(22f, scale), 0)
                background = Design.cardDrawable(
                    fillColor = Design.GROUND,
                    radiusPx = chipH * 0.5f,
                    strokePx = borderPx,
                    strokeColor = if (active) Design.INK_DIM else Design.GROUND
                )
                setOnClickListener { onSelectPaint(paint.id) }
            }
            val swatch = View(context).apply {
                background = Design.cardDrawable(
                    fillColor = paint.swatchColor,
                    radiusPx = swatchSize * 0.5f,
                    strokePx = Design.px(1f, scale).coerceAtLeast(1),
                    strokeColor = Design.CHIP_BORDER
                )
            }
            val label = TextView(context).apply {
                text = paint.label
                setTextColor(Design.INK)
                typeface = Design.regular(context)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(20f, scale))
            }
            chip.addView(swatch, LinearLayout.LayoutParams(swatchSize, swatchSize))
            chip.addView(
                label,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    leftMargin = Design.px(12f, scale)
                }
            )
            paintChips.addView(
                chip,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, chipH).apply {
                    if (i < colours.lastIndex) rightMargin = gap
                }
            )
        }
    }

    private fun renderPrimaryRows(state: State) {
        primaryRowsContainer.removeAllViews()
        val rows = listOf(
            SettingRowData("Driver name", state.driverName, onEditDriverName),
            SettingRowData("Welcome plays", state.welcomeModeLabel, onToggleWelcomeMode),
            SettingRowData("Dim after sunset", if (state.dimAfterSunset) "On" else "Off", onToggleDimAfterSunset),
            SettingRowData("Welcome sound", if (state.welcomeSound) "Soft chime" else "Off", onToggleWelcomeSound),
            SettingRowData("App icons", if (state.darkIcons) "Dark" else "Original", onToggleIcons),
            SettingRowData("Phone connection", state.projectionLabel, onPickProjection)
        )
        populateTwoColumnGrid(primaryRowsContainer, rows)
    }

    private fun renderExtraRows(state: State) {
        extraRowsContainer.removeAllViews()
        val overlayValue = when {
            state.overlayEnabled && state.overlayGranted -> "On"
            state.overlayEnabled && !state.overlayGranted -> "Grant perm"
            else -> "Off"
        }
        val backlightValue = when {
            state.backlightEnabled && state.writeSettingsGranted -> "On"
            state.backlightEnabled && !state.writeSettingsGranted -> "Grant perm"
            else -> "Off"
        }
        val rows = listOf(
            SettingRowData("Goodbye animation", if (state.goodbyeEnabled) "On" else "Off", onToggleGoodbye),
            SettingRowData("Dim over other apps", overlayValue, onToggleOverlay),
            SettingRowData("Backlight dimming", backlightValue, onToggleBacklight),
            SettingRowData("Now playing access", if (state.notificationAccessGranted) "Allowed" else "Enable", onOpenNotificationAccess),
            SettingRowData("Sunset location", state.sunsetCoordsText, onEditSunsetLocation),
            SettingRowData("Trip GPS distance", if (state.locationGranted) "Allowed" else "Enable", onRequestLocationPermission),
            SettingRowData("Preview welcome", "Play", onPreviewWelcome),
            SettingRowData("Preview goodbye", "Play", onPreviewGoodbye),
            SettingRowData("Stock launcher", "Open", onOpenStockLauncher)
        )
        populateTwoColumnGrid(extraRowsContainer, rows)
    }

    private fun populateTwoColumnGrid(container: LinearLayout, rows: List<SettingRowData>) {
        val rowH = Design.px(60f, scale)
        val colGap = Design.px(12f, scale)
        val isPortrait = height > width && width > 0
        val cols = if (isPortrait) 1 else 2

        val chunked = rows.chunked(cols)
        for (pair in chunked) {
            val lineRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            for (c in 0 until cols) {
                val data = pair.getOrNull(c)
                if (data != null) {
                    val cell = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        setOnClickListener { data.onClick() }
                    }
                    val divider = View(context).apply { setBackgroundColor(Design.LINE) }
                    cell.addView(divider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))

                    val inner = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(Design.px(24f, scale), 0, Design.px(24f, scale), 0)
                    }
                    val title = TextView(context).apply {
                        text = data.label
                        setTextColor(Design.INK)
                        typeface = Design.regular(context)
                        setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(22f, scale))
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    }
                    val value = TextView(context).apply {
                        text = data.value
                        setTextColor(Design.INK_SOFT)
                        typeface = Design.regular(context)
                        setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(22f, scale))
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    }
                    inner.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    inner.addView(value)
                    cell.addView(inner, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowH - 1))

                    lineRow.addView(
                        cell,
                        LinearLayout.LayoutParams(0, rowH, 1f).apply {
                            if (c < cols - 1) rightMargin = colGap
                        }
                    )
                } else {
                    lineRow.addView(View(context), LinearLayout.LayoutParams(0, rowH, 1f))
                }
            }
            container.addView(lineRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowH))
        }
    }

    private data class SettingRowData(
        val label: String,
        val value: String,
        val onClick: () -> Unit
    )
}
