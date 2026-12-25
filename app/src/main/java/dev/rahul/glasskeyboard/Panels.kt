package dev.rahul.glasskeyboard

import android.content.Context
import android.widget.GridView
import android.widget.BaseAdapter
import android.view.ViewGroup
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Emoji and clipboard panels. They have the same height as the keyboard. */
class Panels(private val c: Context, private val theme: Theme, private val type: (String) -> Unit,
             private val delete: () -> Unit, private val close: () -> Unit,
             private val search: (Boolean) -> Unit, private val backdrop: Drawable) {
    private val dp = c.resources.displayMetrics.density
    private fun px(v: Int) = (v * dp).toInt()

    private fun text(s: String, size: Float = 14f, color: Int = theme.text, tap: (() -> Unit)? = null) =
        TextView(c).apply {
            text = s
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
            setPadding(px(10), px(6), px(10), px(6))
            tap?.let { action -> setOnClickListener { action() } }
        }
    private fun row(vararg views: View) = LinearLayout(c).apply {
        setGravity(Gravity.CENTER_VERTICAL)
        views.forEach { addView(it) }
    }
    private fun column() = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
    private fun spread(v: View) = v.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }

    private fun frame(height: Int, header: View?, body: View, footer: View): View = column().apply {
        background = backdrop
        setPadding(px(8), px(6), px(8), px(6))
        layoutParams = LinearLayout.LayoutParams(-1, height)
        header?.let { addView(it) }
        addView(ScrollView(c).apply { addView(body) }, LinearLayout.LayoutParams(-1, 0, 1f))
        addView(footer)
    }

    fun emoji(height: Int): View {
        val groups = Emoji.all(c).groupBy { it.category }
        val names = listOf("Recently used") + groups.keys
        val icons = listOf("🕘") + groups.values.map { it.first().char }
        var page = if (Emoji.recent.isEmpty()) 1 else 0
        var shown = listOf<String>()
        val title = text("", 11f, theme.muted).apply { gravity = Gravity.START }
        val grid = GridView(c).apply { numColumns = 8 }
        val adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(i: Int) = shown[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, old: View?, parent: ViewGroup) =
                (old as TextView? ?: text("", 25f).apply { setPadding(0, px(4), 0, px(4)) })
                    .also { it.text = shown[i] }
        }
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, i, _ ->
            val e = shown[i]
            type(e)
            Emoji.recent.remove(e)
            Emoji.recent.add(0, e)
            if (Emoji.recent.size > 32) Emoji.recent.removeAt(Emoji.recent.lastIndex)
        }
        fun fill() {
            val tone = Vault.get(c, "tone", 0)
            title.text = names[page].uppercase()
            shown = if (page == 0) Emoji.recent.toList()
                else groups.getValue(names[page]).map { Emoji.withTone(it, tone) }
            adapter.notifyDataSetChanged()
            grid.setSelection(0)
        }
        fill()
        val tones = row(*Emoji.tones().mapIndexed { i, hand ->
            spread(text(hand, 18f) { Vault.set(c, "tone", i); fill() }
                .apply { contentDescription = "Skin tone ${i + 1}" })
        }.toTypedArray())
        val tabs = row(*icons.mapIndexed { i, icon ->
            spread(text(icon, 17f) { page = i; fill() }
                .apply { contentDescription = names[i]; setPadding(0, px(6), 0, px(6)) })
        }.toTypedArray())
        return column().apply {
            background = backdrop
            setPadding(px(8), px(6), px(8), px(6))
            layoutParams = LinearLayout.LayoutParams(-1, height)
            addView(text("Search emojis…", 14f, theme.muted) { search(false) }
                .apply { background = theme.box(theme.bar, 16 * dp) })
            addView(tones)
            addView(title)
            addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(tabs)
            addView(row(text("ABC", 14f, theme.text, close), spread(text("")),
                text("⌫", 20f, theme.text, delete).apply { contentDescription = "Delete" }))
        }
    }

    fun clipboard(height: Int): View {
        Clips.prune()
        val body = column()
        val count = text("", 11f, theme.muted)
        fun fill() {
            body.removeAllViews()
            count.text = "Memory only · ${Clips.items.size} / 200"
            if (Clips.items.isEmpty()) body.addView(text("Copied text will appear here", 14f, theme.muted))
            val now = System.currentTimeMillis()
            Clips.items.forEach { clip ->
                val minutes = (now - clip.time) / 60000
                val age = if (minutes < 60) "${minutes}m ago" else "${minutes / 60}h ago"
                val tag = if (clip.kind.isEmpty()) "" else "${clip.kind} · "
                val status = tag + if (clip.pinned) "Pinned · until keyboard restarts"
                    else "Expires in ${maxOf(1L, 24 - minutes / 60)}h"
                val card = column().apply {
                    background = theme.box(theme.bar, 8 * dp, if (clip.pinned) theme.accent else theme.edge)
                    addView(row(spread(text(status, 11f, if (clip.pinned) theme.accent else theme.muted)
                        .apply { gravity = Gravity.START }), text(age, 11f, theme.muted)))
                    addView(text(clip.text.take(120)).apply { gravity = Gravity.START; maxLines = 2 })
                    addView(row(spread(text("")),
                        text("Paste", 13f, theme.accent) { type(clip.text) },
                        text(if (clip.pinned) "Unpin" else "Pin", 13f) { clip.pinned = !clip.pinned; fill() },
                        text("Delete", 13f) { Clips.items.remove(clip); fill() }))
                }
                body.addView(card, LinearLayout.LayoutParams(-1, -2).also { it.bottomMargin = px(6) })
            }
        }
        fill()
        return frame(height, row(spread(count), text("Search", 13f, theme.accent) { search(true) },
            text("Clear", 13f, theme.accent) { Clips.items.clear(); fill() }),
            body, row(text("ABC", 14f, theme.text, close)))
    }

}
