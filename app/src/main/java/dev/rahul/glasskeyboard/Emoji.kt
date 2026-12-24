package dev.rahul.glasskeyboard

import android.content.Context
import android.graphics.Paint

object Emoji {
    class Item(val category: String, val char: String, val name: String, val tones: List<String>)
    private var items = listOf<Item>()
    val recent = ArrayList<String>() // memory only

    fun all(c: Context): List<Item> {
        if (items.isEmpty()) {
            val paint = Paint()
            items = c.assets.open("emoji.txt").bufferedReader().readLines().map { it.split("\t") }
                .map { Item(it[0], it[1], it[2], it.getOrElse(3) { "" }.split(" ")) }
                .filter { paint.hasGlyph(it.char) } // hide what this phone cannot draw
        }
        return items
    }

    fun tones() = listOf("✋") + (0x1F3FB..0x1F3FF).map { "✋" + String(Character.toChars(it)) }

    fun withTone(item: Item, tone: Int) =
        if (tone == 0 || item.tones.size != 5) item.char else item.tones[tone - 1]

    fun search(c: Context, query: String) =
        all(c).filter { query.isNotBlank() && query.trim().lowercase() in it.name }.take(30)
}
