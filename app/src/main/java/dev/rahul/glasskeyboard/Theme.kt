package dev.rahul.glasskeyboard

import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable

class Theme(c: Context) {
    val dark = when (Vault.theme(c)) {
        1 -> true
        2 -> false
        else -> c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
    }
    private fun pick(d: Long, l: Long) = (if (dark) d else l).toInt()
    val background = pick(0xFF191A20, 0xFFFAFAFF)
    val bar = pick(0xFF24262C, 0xFFFFFFFF)
    private val alpha = Vault.get(c, "opacity", 100).coerceIn(40, 100) * 255 / 100
    val radius = Vault.get(c, "radius", 8).toFloat()
    val glass = Vault.get(c, "glass", 1) == 1
    private fun tint(argb: Int) = argb and 0x00FFFFFF or (((argb ushr 24) * alpha / 255) shl 24)
    val key = tint(if (glass) pick(0x38FFFFFF, 0xDEFFFFFF) else pick(0xFF3C4047, 0xFFFFFFFF))
    val special = tint(if (glass) pick(0x1CFFFFFF, 0xB4FFFFFF) else pick(0xFF2E3037, 0xFFE8EAF1))
    val pressed = pick(0xFF5C606A, 0xFFD2D5DC)
    val text = pick(0xFFE0E2ED, 0xFF181C23)
    val muted = pick(0xFFC0C6D6, 0xFF414754)
    val accent = pick(0xFFAAC7FF, 0xFF005AB3)
    val onAccent = pick(0xFF003064, 0xFFFFFFFF)
    val edge = pick(0x22FFFFFF, 0x26000000)

    fun box(color: Int, radius: Float, stroke: Int = edge) = GradientDrawable().apply {
        setColor(color)
        setCornerRadius(radius)
        setStroke(1, stroke)
    }
}
