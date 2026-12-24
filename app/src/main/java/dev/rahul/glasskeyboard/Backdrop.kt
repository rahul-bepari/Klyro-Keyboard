package dev.rahul.glasskeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import java.io.ByteArrayOutputStream
import java.io.File

/** The picture behind the keys: your wallpaper (stored encrypted) or a built-in gradient. */
class Backdrop(val sharp: Bitmap, val frosted: Bitmap) {
    companion object {
        private const val FILE = "wallpaper"

        fun save(c: Context, picture: Bitmap): Boolean = try {
            val out = ByteArrayOutputStream()
            picture.compress(Bitmap.CompressFormat.JPEG, 90, out)
            File(c.filesDir, FILE).writeBytes(Vault.seal(out.toByteArray()))
            true
        } catch (e: Exception) { false }

        fun remove(c: Context) {
            try { File(c.filesDir, FILE).delete() } catch (e: Exception) { }
        }

        private fun stored(c: Context): Bitmap? = try {
            val bytes = Vault.open(File(c.filesDir, FILE).readBytes())
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (e: Exception) { null }

        private fun gradient(dark: Boolean): Bitmap {
            val b = Bitmap.createBitmap(360, 300, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(b)
            canvas.drawColor(Color.parseColor(if (dark) "#10131B" else "#EEF1FA"))
            val paint = Paint()
            fun blob(x: Float, y: Float, r: Float, color: String) {
                val c1 = Color.parseColor(color)
                paint.shader = RadialGradient(x, y, r, c1, c1 and 0x00FFFFFF, Shader.TileMode.CLAMP)
                canvas.drawCircle(x, y, r, paint)
            }
            blob(40f, 60f, 190f, if (dark) "#CC1F6FEB" else "#E66EA2FF")
            blob(330f, 110f, 170f, if (dark) "#AA7C4DFF" else "#D9B98CFF")
            blob(150f, 290f, 200f, if (dark) "#9900A6A6" else "#D972D9C4")
            return b
        }

        private var cached: Pair<String, Backdrop>? = null

        /** Decoding happens only when the wallpaper or theme changes, so the keyboard opens fast. */
        fun load(c: Context, dark: Boolean): Backdrop {
            val id = "$dark ${File(c.filesDir, FILE).let { if (it.exists()) it.lastModified() else 0 }}"
            cached?.let { if (it.first == id) return it.second }
            val picture = stored(c) ?: gradient(dark)
            // Shrinking and stretching again gives a cheap frosted blur, computed only once.
            var small = Bitmap.createScaledBitmap(picture, 96, maxOf(1, 96 * picture.height / picture.width), true)
            small = Bitmap.createScaledBitmap(small, 24, maxOf(1, small.height / 4), true)
            val frosted = Bitmap.createScaledBitmap(small, 96, small.height * 4, true)
            return Backdrop(picture, frosted).also { cached = id to it }
        }

        /** The centred part of the picture that fills a w x h area without stretching. */
        fun crop(b: Bitmap, w: Int, h: Int): Rect {
            val scale = minOf(b.width / w.toFloat(), b.height / h.toFloat())
            val cw = (w * scale).toInt()
            val ch = (h * scale).toInt()
            return Rect((b.width - cw) / 2, (b.height - ch) / 2, (b.width + cw) / 2, (b.height + ch) / 2)
        }
    }
}
