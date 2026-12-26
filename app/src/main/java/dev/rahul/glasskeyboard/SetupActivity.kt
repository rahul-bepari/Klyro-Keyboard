package dev.rahul.glasskeyboard

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** The settings screen: dark cards grouped under blue headings. */
class SetupActivity : Activity() {
    private val pageColor = 0xFF10131B.toInt()
    private val card = 0xFF222429.toInt()
    private val line = 0xFF363941.toInt()
    private val white = 0xFFE0E2ED.toInt()
    private val muted = 0xFFC0C6D6.toInt()
    private val accent = 0xFFAAC7FF.toInt()
    private val deep = 0xFF003064.toInt()
    private val danger = 0xFFFFB4AB.toInt()
    private lateinit var page: LinearLayout
    private lateinit var shortcuts: LinearLayout
    private val keycaps = ArrayList<TextView>()
    private var radiusText: TextView? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun shape(color: Int, radius: Int, stroke: Int = 0) = GradientDrawable().apply {
        setColor(color)
        setCornerRadius(dp(radius).toFloat())
        if (stroke != 0) setStroke(dp(1), stroke)
    }
    private fun label(value: String, size: Float, color: Int = white) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
    }
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun wide(top: Int = 0) = LinearLayout.LayoutParams(-1, -2).also { it.topMargin = dp(top) }
    private fun share() = LinearLayout.LayoutParams(0, -2, 1f)

    private fun heading(value: String) = page.addView(label(value, 13f, accent).apply {
        setTypeface(Typeface.DEFAULT_BOLD)
        if (android.os.Build.VERSION.SDK_INT >= 28) setAccessibilityHeading(true)
    }, wide(20))

    private fun group() = column().also {
        it.background = shape(card, 16, line)
        page.addView(it, wide(8))
    }

    /** One row of a card: title, small text under it and an optional control on the right. */
    private fun LinearLayout.row(title: String, detail: String, end: View? = null,
                                 color: Int = white, tap: (() -> Unit)? = null): TextView {
        if (childCount > 0) addView(View(context).apply { setBackgroundColor(line) },
            LinearLayout.LayoutParams(-1, dp(1)))
        val words = column()
        words.addView(label(title, 15f, color))
        val small = label(detail, 12f, muted)
        if (detail.isNotEmpty()) words.addView(small)
        val row = LinearLayout(context).apply {
            setGravity(Gravity.CENTER_VERTICAL)
            minimumHeight = dp(58)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            addView(words, share())
            end?.let { addView(it) }
            tap?.let { action -> setOnClickListener { action() } }
        }
        addView(row)
        return small
    }

    private fun LinearLayout.toggle(title: String, detail: String, on: Boolean, changed: (Boolean) -> Unit) {
        fun states(checked: GradientDrawable, unchecked: GradientDrawable) = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), checked)
            addState(intArrayOf(), unchecked)
        }
        fun dot(color: Int) = shape(color, 15, 0).apply {
            setSize(dp(28), dp(28))
            setStroke(dp(3), 0)
        }
        fun track(color: Int) = shape(color, 16).apply { setSize(dp(52), dp(28)) }
        val switch = Switch(context).apply {
            thumbDrawable = states(dot(deep), dot(-1))
            trackDrawable = states(track(accent), track(0xFF4A4D55.toInt()))
            showText = false
            switchMinWidth = dp(52)
            isChecked = on
            contentDescription = title
            setOnCheckedChangeListener { _, value -> changed(value) }
        }
        row(title, detail, switch) { switch.toggle() }
    }

    private fun LinearLayout.pref(title: String, detail: String, name: String, default: Int = 1) =
        toggle(title, detail, Vault.get(context, name, default) == 1) {
            Vault.set(context, name, if (it) 1 else 0)
        }

    private fun LinearLayout.choice(title: String, name: String, options: List<String>) {
        var detail: TextView? = null
        fun current() = options[Vault.get(context, name, 0) % options.size]
        detail = row(title, current(), label("›", 24f, muted)) {
            Vault.set(context, name, (Vault.get(context, name, 0) + 1) % options.size)
            detail?.text = current()
        }
    }

    private fun slider(title: String, name: String, default: Int, min: Int, max: Int): View {
        val box = column()
        val text = label(title, 12f, muted)
        val bar = SeekBar(this).apply {
            id = View.generateViewId()
            contentDescription = title
            this.max = max - min
            progress = Vault.get(this@SetupActivity, name, default) - min
            progressTintList = ColorStateList.valueOf(0xFF0A84FF.toInt())
            thumbTintList = ColorStateList.valueOf(0xFF0A84FF.toInt())
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        text.labelFor = bar.id
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) {
                Vault.set(this@SetupActivity, name, p + min)
                preview()
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
        box.addView(text)
        box.addView(bar)
        return box
    }

    private fun preview() {
        val radius = Vault.get(this, "radius", 8)
        val alpha = Vault.get(this, "opacity", 100) * 255 / 100
        radiusText?.text = "Radius: ${radius}dp"
        keycaps.forEach { it.background = shape((alpha shl 24) or 0x4A4D55, radius) }
    }

    private fun field(hintText: String) = EditText(this).apply {
        hint = hintText
        textSize = 15f
        setTextColor(white)
        setHintTextColor(muted)
        isSaveEnabled = false
        imeOptions = 0x1000000 // no personalised learning
        background = shape(pageColor, 10, line)
        setPadding(dp(12), dp(10), dp(12), dp(10))
    }

    private fun dialog(title: String, file: String) {
        AlertDialog.Builder(this).setTitle(title)
            .setMessage(assets.open(file).bufferedReader().readText())
            .setPositiveButton("Close", null).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        @Suppress("DEPRECATION")
        window.statusBarColor = pageColor
        @Suppress("DEPRECATION")
        window.navigationBarColor = pageColor
        keycaps.clear()
        page = column().apply {
            filterTouchesWhenObscured = true
            setPadding(dp(16), dp(12), dp(16), dp(24))
        }

        val header = LinearLayout(this).apply { setGravity(Gravity.CENTER_VERTICAL) }
        header.addView(column().apply {
            addView(label("Keyboard Settings", 22f).apply { setTypeface(Typeface.DEFAULT_BOLD) })
            addView(label("Offline · Zero Network Permission", 12f, muted))
        }, share())
        val version = packageManager.getPackageInfo(packageName, 0).versionName
        header.addView(label("v$version", 13f, accent).apply { setTypeface(Typeface.MONOSPACE) })
        page.addView(header)

        heading("SET UP")
        group().apply {
            row("1. Enable Klyro Keyboard", "Turn it on in Android settings", label("›", 24f, muted)) {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            }
            row("2. Choose keyboard", "Make Klyro the current keyboard", label("›", 24f, muted)) {
                getSystemService(InputMethodManager::class.java).showInputMethodPicker()
            }
            addView(field("3. Type here to test"), wide().also { it.setMargins(dp(14), 0, dp(14), dp(12)) })
        }

        heading("APPEARANCE & CUSTOMIZER")
        group().apply {
            setPadding(dp(14), dp(12), dp(14), dp(10))
            val top = LinearLayout(context)
            top.addView(label("Live Keycap Preview", 15f).apply { setTypeface(Typeface.DEFAULT_BOLD) }, share())
            radiusText = label("", 12f, muted).apply { setTypeface(Typeface.MONOSPACE) }
            top.addView(radiusText)
            addView(top)
            val keys = LinearLayout(context)
            "qwert".forEach { letter ->
                val key = label(letter.toString(), 20f).apply { setGravity(Gravity.CENTER) }
                keycaps.add(key)
                keys.addView(key, LinearLayout.LayoutParams(0, dp(44), 1f).also { it.setMargins(dp(3), 0, dp(3), 0) })
            }
            addView(keys, wide(10))
            val sliders = LinearLayout(context)
            sliders.addView(slider("Corner radius", "radius", 8, 0, 16), share())
            sliders.addView(slider("Key opacity", "opacity", 100, 40, 100), share())
            addView(sliders, wide(10))
        }
        group().apply {
            choice("Theme preset", "theme", listOf("Frosted glass (follows system)", "Frosted glass dark", "Frosted glass light"))
            toggle("Lightweight no-blur fallback", "Turns off glass blur on slower phones",
                Vault.get(context, "glass", 1) == 0) { Vault.set(context, "glass", if (it) 0 else 1) }
            row("Choose wallpaper", "Picture behind the keys, stored encrypted", label("›", 24f, muted)) {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 1)
            }
            row("Remove wallpaper", "Go back to the gradient", label("›", 24f, muted)) {
                Backdrop.remove(this@SetupActivity)
                Toast.makeText(context, "Wallpaper removed", Toast.LENGTH_SHORT).show()
            }
            addView(slider("Wallpaper dimming", "dim", 35, 0, 80),
                wide().also { it.setMargins(dp(14), dp(8), dp(14), dp(8)) })
        }

        heading("TYPING")
        group().apply {
            pref("Predictive text bar", "3 word suggestions from a built-in list", "predict")
            pref("Auto-correction", "Off by default. Fixes English spelling; tap ↶ to undo", "correct", 0)
            pref("Number row", "1 to 0 above the letters", "numrow")
            pref("Double space full stop", "Two quick spaces type a full stop", "period")
            pref("Auto-capitalization", "Capital letter at the start of a sentence", "autocap")
            pref("Spelling and grammar underline", "Red line under likely mistakes (English)", "spell")
            pref("Grammar panel", "Sentence with mistakes underlined, above the keys", "panel")
            pref("Haptics", "Short tap on each key press", "haptic")
            addView(slider("Haptic strength", "strength", 50, 10, 100),
                wide().also { it.setMargins(dp(14), dp(4), dp(14), dp(8)) })
            pref("Typing sound", "Silent when the phone is muted", "sound", 0)
            addView(slider("Sound volume", "volume", 40, 5, 100),
                wide().also { it.setMargins(dp(14), dp(4), dp(14), dp(8)) })
            choice("One-handed mode", "hand", listOf("Off", "Left hand", "Right hand"))
        }

        heading("CLIPBOARD & LANGUAGES")
        group().apply {
            pref("Auto-delete unpinned clips (24h)", "Max 200 entries, kept in memory only", "expire")
            row("Languages", "English is always on. Switch with the globe key.")
            Languages.all.drop(1).forEach { pref(it.title, "", "lang_${it.code}", 0) }
        }

        heading("MY SHORTCUTS")
        group().apply {
            setPadding(dp(14), dp(12), dp(14), dp(12))
            addView(label("Phone, email or address. Only what you add is saved, encrypted.", 12f, muted))
            val entry = field("New shortcut")
            addView(entry, wide(8))
            addView(label("Add shortcut", 14f, deep).apply {
                setGravity(Gravity.CENTER)
                background = shape(accent, 20)
                setPadding(0, dp(10), 0, dp(10))
                setOnClickListener {
                    val value = entry.text.toString().replace("\n", " ").trim()
                    if (value.isNotEmpty()) {
                        val context = this@SetupActivity
                        if (Vault.save(context, (Vault.load(context) + value).distinct())) entry.text.clear()
                        else Toast.makeText(context, "Could not save", Toast.LENGTH_SHORT).show()
                        refresh()
                    }
                }
            }, wide(8))
            shortcuts = column()
            addView(shortcuts)
        }

        heading("PRIVACY & ABOUT")
        group().apply {
            row("Network access", "No INTERNET permission. No analytics, telemetry, cloud sync or voice input.",
                label("Not requested", 12f, accent).apply { setTypeface(Typeface.MONOSPACE) })
            row("Privacy policy", "", label("›", 24f, muted)) { dialog("Privacy policy", "PRIVACY.md") }
            row("Terms of use", "", label("›", 24f, muted)) { dialog("Terms of use", "TERMS.md") }
            row("Open-source licenses", "", label("›", 24f, muted)) { dialog("Licenses", "NOTICE.md") }
            row("Clear all local keyboard data", "", label("✕", 18f, danger), danger) {
                AlertDialog.Builder(this@SetupActivity).setTitle("Clear all keyboard data?")
                    .setMessage("Shortcuts, settings, wallpaper and clipboard history will be deleted.")
                    .setPositiveButton("Clear") { _, _ -> Vault.clearAll(this@SetupActivity); recreate() }
                    .setNegativeButton("Cancel", null).show()
            }
        }

        setContentView(ScrollView(this).apply {
            setBackgroundColor(pageColor)
            fitsSystemWindows = true
            addView(page, ViewGroup.LayoutParams(-1, -2))
        })
        preview()
        refresh()
    }

    private fun refresh() {
        shortcuts.removeAllViews()
        Vault.load(this).forEach { item ->
            val row = LinearLayout(this).apply { setGravity(Gravity.CENTER_VERTICAL) }
            row.addView(label(item, 14f), share())
            row.addView(label("Delete", 13f, danger).apply {
                setPadding(dp(12), dp(14), 0, dp(14))
                contentDescription = "Delete shortcut $item"
                setOnClickListener {
                    Vault.save(this@SetupActivity, Vault.load(this@SetupActivity) - item)
                    refresh()
                }
            })
            shortcuts.addView(row)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data ?: return
        if (requestCode != 1 || resultCode != RESULT_OK) return
        val ok = try {
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
            var sample = 1
            while (maxOf(size.outWidth, size.outHeight) / sample > 1400) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val picture = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            picture != null && Backdrop.save(this, picture)
        } catch (e: Exception) { false }
        Toast.makeText(this, if (ok) "Wallpaper saved" else "Could not use that picture", Toast.LENGTH_SHORT).show()
    }
}
