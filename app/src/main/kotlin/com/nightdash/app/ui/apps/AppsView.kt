package com.nightdash.app.ui.apps

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.nightdash.app.Design
import com.nightdash.app.apps.AppItem
import com.nightdash.app.apps.AppRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Horizontal paged 6x2 app drawer using RecyclerView + PagerSnapHelper.
 * Long-press any app to pin it to a Home dock slot.
 */
class AppsView(
    context: Context,
    private val appRepo: AppRepository,
    private val onBack: () -> Unit,
    private val onAppClick: (AppItem) -> Unit,
    private val onAppLongPress: (AppItem) -> Unit
) : FrameLayout(context) {

    private val backBtn = LinearLayout(context)
    private val backChevron = ImageView(context)
    private val backTitle = TextView(context)
    private val clockView = TextView(context)
    private val recyclerView = RecyclerView(context)
    private val dotsRow = LinearLayout(context)

    private val iconExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val timeFormat = SimpleDateFormat("h:mm", Locale.US)

    private var pages: List<List<AppItem>> = emptyList()
    private var darkIcons = true
    private var scale = 1f
    private var lastPage = 0
    private val adapter = PageAdapter()

    init {
        setBackgroundColor(Design.GROUND)

        backBtn.orientation = LinearLayout.HORIZONTAL
        backBtn.gravity = Gravity.CENTER_VERTICAL
        backBtn.setOnClickListener { onBack() }

        backChevron.setImageDrawable(Design.vectorIcon(context, com.nightdash.app.R.drawable.ic_back, Design.INK))
        backBtn.addView(backChevron)

        backTitle.text = "Apps"
        backTitle.setTextColor(Design.INK)
        backTitle.typeface = Design.medium(context)
        backBtn.addView(backTitle)
        addView(backBtn)

        clockView.setTextColor(Design.INK)
        clockView.typeface = Design.light(context)
        addView(clockView)

        recyclerView.layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
        recyclerView.adapter = adapter
        recyclerView.overScrollMode = View.OVER_SCROLL_NEVER
        val snapHelper = PagerSnapHelper()
        snapHelper.attachToRecyclerView(recyclerView)
        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    val lm = rv.layoutManager as? LinearLayoutManager ?: return
                    val pos = lm.findFirstCompletelyVisibleItemPosition()
                    if (pos >= 0 && pos != lastPage) {
                        lastPage = pos
                        renderDots()
                    }
                }
            }
        })
        addView(recyclerView)

        dotsRow.orientation = LinearLayout.HORIZONTAL
        dotsRow.gravity = Gravity.CENTER
        addView(dotsRow)

        updateClock()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        applyLayout(w, h)
        adapter.notifyDataSetChanged()
    }

    private fun applyLayout(w: Int, h: Int) {
        scale = Design.scaleFor(w, h)

        val headerH = Design.px(76f, scale)
        val headerTop = Design.px(20f, scale)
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
            topMargin = headerTop
        }

        clockView.setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(28f, scale))
        clockView.layoutParams = LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            headerH
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            rightMargin = Design.px(40f, scale)
            topMargin = headerTop
        }
        clockView.gravity = Gravity.CENTER_VERTICAL

        val side = Design.px(24f, scale)
        val top = Design.px(112f, scale)
        val bottom = Design.px(32f, scale)
        recyclerView.layoutParams = LayoutParams(w - side * 2, (h - top - bottom).coerceAtLeast(100)).apply {
            leftMargin = side
            topMargin = top
        }

        dotsRow.layoutParams = LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Design.px(20f, scale)
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = Design.px(10f, scale)
        }
    }

    fun updateClock() {
        clockView.text = timeFormat.format(Date())
    }

    fun setApps(apps: List<AppItem>, darkMode: Boolean) {
        val cols = if (height > width && width > 0) 3 else 6
        val rows = if (height > width && width > 0) 4 else 2
        val perPage = cols * rows
        darkIcons = darkMode
        pages = apps.chunked(perPage)
        lastPage = lastPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
        adapter.notifyDataSetChanged()
        renderDots()
    }

    fun shutdown() {
        iconExecutor.shutdownNow()
    }

    private fun renderDots() {
        dotsRow.removeAllViews()
        if (pages.size <= 1) {
            dotsRow.visibility = View.GONE
            return
        }
        dotsRow.visibility = View.VISIBLE
        val size = Design.px(8f, scale).coerceAtLeast(6)
        val gap = Design.px(10f, scale).coerceAtLeast(6)
        for (i in pages.indices) {
            val dot = View(context).apply {
                background = Design.cardDrawable(
                    if (i == lastPage) Design.INK else Design.LINE,
                    size * 0.5f
                )
            }
            dotsRow.addView(
                dot,
                LinearLayout.LayoutParams(size, size).apply {
                    if (i < pages.lastIndex) rightMargin = gap
                }
            )
        }
    }

    private inner class PageAdapter : RecyclerView.Adapter<PageHolder>() {
        override fun getItemCount(): Int = pages.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
            val page = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            return PageHolder(page)
        }

        override fun onBindViewHolder(holder: PageHolder, position: Int) {
            holder.bind(pages[position])
        }
    }

    private inner class PageHolder(private val pageRoot: LinearLayout) : RecyclerView.ViewHolder(pageRoot) {

        fun bind(items: List<AppItem>) {
            pageRoot.removeAllViews()
            val isPortrait = height > width && width > 0
            val cols = if (isPortrait) 3 else 6
            val rows = if (isPortrait) 4 else 2

            val iconSize = Design.px(104f, scale).coerceAtLeast(64)
            val radius = Design.px(25f, scale).toFloat()
            val gap = Design.px(8f, scale)

            for (r in 0 until rows) {
                val row = LinearLayout(pageRoot.context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                for (c in 0 until cols) {
                    val idx = r * cols + c
                    val item = items.getOrNull(idx)
                    val cell = LinearLayout(pageRoot.context).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                    }
                    if (item != null) {
                        val iconView = ImageView(pageRoot.context).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            tag = "${item.packageName}/${item.activityName}/$darkIcons"
                            background = Design.darkTileDrawable(radius)
                        }
                        val labelView = TextView(pageRoot.context).apply {
                            text = item.label
                            setTextColor(Design.INK)
                            typeface = Design.regular(pageRoot.context)
                            setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(20f, scale))
                            gravity = Gravity.CENTER
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                        }
                        cell.addView(iconView, LinearLayout.LayoutParams(iconSize, iconSize))
                        cell.addView(
                            labelView,
                            LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { topMargin = Design.px(16f, scale) }
                        )
                        cell.setOnClickListener { onAppClick(item) }
                        cell.setOnLongClickListener {
                            onAppLongPress(item)
                            true
                        }

                        val expectedTag = iconView.tag
                        iconExecutor.execute {
                            val bmp = appRepo.getIconBitmap(item, iconSize, radius, darkIcons)
                            mainHandler.post {
                                if (iconView.tag == expectedTag) {
                                    iconView.background = null
                                    iconView.setImageBitmap(bmp)
                                }
                            }
                        }
                    }
                    row.addView(
                        cell,
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                            if (c < cols - 1) rightMargin = gap
                        }
                    )
                }
                pageRoot.addView(
                    row,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                        if (r < rows - 1) bottomMargin = gap
                    }
                )
            }
        }
    }
}
