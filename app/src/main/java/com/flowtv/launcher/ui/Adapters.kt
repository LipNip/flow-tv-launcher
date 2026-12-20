package com.flowtv.launcher.ui

import android.graphics.Color
import android.graphics.Outline
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.flowtv.launcher.R
import com.flowtv.launcher.data.AppEntry
import com.flowtv.launcher.data.FlowChannel
import com.flowtv.launcher.data.SmartCard

private fun View.dp(v: Float): Float = v * resources.displayMetrics.density

internal fun ImageView.applyRoundedClip(radiusPx: Float) {
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
        }
    }
    clipToOutline = true
}

internal fun ImageView.bindAppArtwork(entry: AppEntry, vectorPadDp: Float, cornerRadiusDp: Float) {
    if (entry.customIconRes != null) {
        val p = dp(vectorPadDp).toInt()
        setPadding(p, p, p, p)
        clipToOutline = false
        outlineProvider = ViewOutlineProvider.BACKGROUND
        setImageResource(entry.customIconRes)
        scaleType = ImageView.ScaleType.FIT_CENTER
    } else {
        setPadding(0, 0, 0, 0)
        applyRoundedClip(dp(cornerRadiusDp))
        setImageDrawable(entry.iconDrawable)
        scaleType = ImageView.ScaleType.CENTER_CROP
    }
}

class DockAdapter(
    private val onFocused: (position: Int, entry: AppEntry, itemView: View) -> Unit,
    private val onClicked: (position: Int, entry: AppEntry) -> Unit
) : RecyclerView.Adapter<DockAdapter.VH>() {

    var items: List<AppEntry> = emptyList()
        private set

    fun submit(newItems: List<AppEntry>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_dock, parent, false)
        return VH(v)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position])
    }

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        private val root: View = view.findViewById(R.id.dockTileRoot)
        private val icon: ImageView = view.findViewById(R.id.dockIcon)
        private val label: TextView = view.findViewById(R.id.dockLabel)

        fun bind(entry: AppEntry) {
            label.text = entry.label
            icon.bindAppArtwork(entry, vectorPadDp = 5f, cornerRadiusDp = 12f)

            val radius = root.dp(18f)
            root.background = GlassDrawable.glossyTile(entry.gradientStart, entry.gradientEnd, radius, root.hasFocus())

            root.setOnFocusChangeListener { v, focused ->
                v.background = GlassDrawable.glossyTile(entry.gradientStart, entry.gradientEnd, radius, focused)
                v.elevation = if (focused) v.dp(14f) else 0f
                if (focused) {
                    Motion.springScale(v, 1.09f, -v.dp(5f))
                    val pos = bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION) {
                        onFocused(pos, entry, v)
                    }
                } else {
                    Motion.springScale(v, 1.0f, 0f)
                }
            }
            root.setOnClickListener {
                val pos = bindingAdapterPosition
                onClicked(if (pos == RecyclerView.NO_POSITION) 0 else pos, entry)
            }
        }
    }
}

class ShelfAdapter(
    private val onClicked: (SmartCard) -> Unit
) : RecyclerView.Adapter<ShelfAdapter.VH>() {

    var items: List<SmartCard> = emptyList()
        private set

    fun submit(newItems: List<SmartCard>) {
        if (items == newItems) return
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_shelf, parent, false)
        return VH(v)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position])
    }

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        private val root: View = view.findViewById(R.id.shelfCardRoot)
        private val title: TextView = view.findViewById(R.id.shelfTitle)
        private val tag: TextView = view.findViewById(R.id.shelfTag)
        private val sub: TextView = view.findViewById(R.id.shelfSubtitle)

        fun bind(card: SmartCard) {
            title.text = card.title
            tag.text = card.tag
            sub.text = card.subtitle

            val tagBg = if (card.isLiveDot) {
                Color.argb(220, 225, 29, 72)
            } else {
                Color.argb(80, Color.red(card.accentColor), Color.green(card.accentColor), Color.blue(card.accentColor))
            }
            tag.background = GlassDrawable.pill(tagBg, Color.argb(95, 255, 255, 255), root.dp(99f), 1)

            val rad = root.dp(16f)
            fun applyBg(focused: Boolean) {
                root.background = GlassDrawable.pill(
                    bgColor = if (focused) Color.argb(158, 28, 34, 52) else Color.argb(96, 14, 18, 30),
                    borderColor = if (focused) Color.argb(248, 255, 255, 255) else Color.argb(58, 255, 255, 255),
                    radiusDp = rad,
                    strokePx = if (focused) 3 else 2
                )
            }
            applyBg(root.hasFocus())

            root.setOnFocusChangeListener { v, focused ->
                applyBg(focused)
                v.elevation = if (focused) v.dp(10f) else 0f
                Motion.springScale(v, if (focused) 1.038f else 1.0f, if (focused) -v.dp(2.5f) else 0f)
            }
            root.setOnClickListener { onClicked(card) }
        }
    }
}

class AllAppsAdapter(
    private val onLaunch: (AppEntry) -> Unit,
    private val onTogglePin: (AppEntry) -> Unit
) : RecyclerView.Adapter<AllAppsAdapter.VH>() {

    var items: List<AppEntry> = emptyList()
        private set
    private var pinnedIds: Set<String> = emptySet()

    fun submit(newItems: List<AppEntry>, pinned: Set<String>) {
        items = newItems
        pinnedIds = pinned
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_app_grid, parent, false)
        return VH(v)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position], items[position].id in pinnedIds)
    }

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        private val root: View = view.findViewById(R.id.appGridRoot)
        private val icon: ImageView = view.findViewById(R.id.appGridIcon)
        private val pinBadge: TextView = view.findViewById(R.id.appGridPinBadge)
        private val label: TextView = view.findViewById(R.id.appGridLabel)

        fun bind(entry: AppEntry, pinned: Boolean) {
            label.text = entry.label
            icon.bindAppArtwork(entry, vectorPadDp = 7f, cornerRadiusDp = 15f)

            // Minimalist white star dot ONLY when pinned (zero text clutter!)
            if (pinned) {
                pinBadge.visibility = View.VISIBLE
                pinBadge.background = GlassDrawable.pill(
                    bgColor = Color.argb(235, 255, 255, 255),
                    borderColor = Color.TRANSPARENT,
                    radiusDp = root.dp(99f),
                    strokePx = 0
                )
            } else {
                pinBadge.visibility = View.GONE
            }

            val rad = root.dp(20f)
            root.background = GlassDrawable.glossyTile(entry.gradientStart, entry.gradientEnd, rad, root.hasFocus())
            root.setOnFocusChangeListener { v, focused ->
                v.background = GlassDrawable.glossyTile(entry.gradientStart, entry.gradientEnd, rad, focused)
                v.elevation = if (focused) v.dp(14f) else 0f
                Motion.springScale(v, if (focused) 1.07f else 1.0f, if (focused) -v.dp(3.5f) else 0f)
            }
            root.setOnClickListener { onLaunch(entry) }
            root.setOnLongClickListener {
                onTogglePin(entry)
                true
            }
            root.setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_MENU) {
                    onTogglePin(entry)
                    true
                } else {
                    false
                }
            }
        }
    }
}

class ChannelsAdapter(
    private val imageLoader: ImageLoader,
    private val onSelect: (FlowChannel) -> Unit
) : RecyclerView.Adapter<ChannelsAdapter.VH>() {

    var items: List<FlowChannel> = emptyList()
        private set
    private var activeSlug: String = ""

    fun submit(newItems: List<FlowChannel>, active: String) {
        items = newItems
        activeSlug = active
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_channel, parent, false)
        return VH(v)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position], items[position].slug == activeSlug)
    }

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        private val root: View = view.findViewById(R.id.channelRoot)
        private val thumb: ImageView = view.findViewById(R.id.channelThumb)
        private val name: TextView = view.findViewById(R.id.channelName)
        private val meta: TextView = view.findViewById(R.id.channelMeta)

        fun bind(ch: FlowChannel, isActive: Boolean) {
            name.text = ch.name
            meta.text = if (isActive) com.flowtv.launcher.data.Strings.playingNow else ch.slug
            meta.setTextColor(if (isActive) Color.parseColor("#FCD34D") else Color.parseColor("#9BA6BF"))

            thumb.applyRoundedClip(root.dp(13f))
            thumb.background = GlassDrawable.pill(
                Color.argb(72, Color.red(ch.accentColor), Color.green(ch.accentColor), Color.blue(ch.accentColor)),
                Color.TRANSPARENT,
                root.dp(13f),
                0
            )
            imageLoader.loadInto(ch.thumbnailUrl, thumb, 256)

            val rad = root.dp(18f)
            fun applyBg(focused: Boolean) {
                root.background = GlassDrawable.pill(
                    bgColor = when {
                        focused -> Color.argb(156, 38, 46, 68)
                        isActive -> Color.argb(128, 48, 42, 24)
                        else -> Color.argb(92, 16, 20, 32)
                    },
                    borderColor = when {
                        focused -> Color.argb(248, 255, 255, 255)
                        isActive -> Color.argb(185, 252, 211, 77)
                        else -> Color.argb(58, 255, 255, 255)
                    },
                    radiusDp = rad,
                    strokePx = if (focused) 3 else 2
                )
            }
            applyBg(root.hasFocus())
            root.setOnFocusChangeListener { v, focused ->
                applyBg(focused)
                v.elevation = if (focused) v.dp(10f) else 0f
                Motion.springScale(v, if (focused) 1.045f else 1.0f, 0f)
            }
            root.setOnClickListener { onSelect(ch) }
        }
    }
}
