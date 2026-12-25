package dev.rahul.glasskeyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.Shader
import android.graphics.Matrix
import android.graphics.LinearGradient
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider

@SuppressLint("ViewConstructor")
class KeyboardView(context: Context, private val actions: Actions) : View(context) {
    interface Actions {
        fun key(key: Key, text: String)
        fun tool(index: Int)
        fun suggestion(text: String)
    }
    private class Cell(val key: Key, val rect: RectF)

    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var theme = Theme(context)
    var enterLabel = "return"
    var warning = false // true when the first suggestion is a mistake
    var suggestions = listOf<String>()
        set(value) { field = value.take(3); invalidate() }
    var language = Languages.current(context)
        private set
    private var letters = Languages.letters(language, false)
    private var rows = letters
    private var cells = listOf<Cell>()
    private val held = HashMap<Int, Cell>()
    private val done = HashSet<Int>()
    private var shift = 0 // 0 off, 1 once, 2 caps lock
    private var lastShift = 0L
    private val handler = Handler(Looper.getMainLooper())
    private var timerId = -1
    private var timer: Runnable? = null
    private var popup: List<String> = emptyList()
    private var popupBox = RectF()
    private var choice = 0

    private fun top() = 80 * dp
    private var numberRow = Vault.get(context, "numrow", 1) == 1
    private var backdrop: Backdrop? = null
    private fun keyArea() = (if (numberRow) 250 else 216) * dp
    fun fullHeight() = (top() + keyArea() + 8 * dp).toInt()

    /** Reads settings again; call when the keyboard opens or the theme changes. */
    fun restyle() {
        theme = Theme(context)
        numberRow = Vault.get(context, "numrow", 1) == 1
        backdrop = Backdrop.load(context, theme.dark)
        requestLayout()
        build()
    }

    /** Dimming over the picture. Light mode needs far less, or pictures turn foggy. */
    private fun veil() = Vault.get(context, "dim", 35) * 255 / (if (theme.dark) 100 else 300)

    /** The colour at the bottom edge, so the navigation bar matches the keyboard. */
    fun edgeColor(): Int {
        val b = backdrop?.frosted ?: return theme.background
        val under = b.getPixel(b.width / 2, b.height - 1)
        val over = if (theme.dark) 0 else 255
        val a = veil()
        fun mix(shift: Int) = (((under shr shift and 255) * (255 - a) + over * a) / 255) shl shift
        return 0xFF000000.toInt() or mix(16) or mix(8) or mix(0)
    }

    /** The same picture, for the emoji and clipboard panels. */
    fun panelBackground(): Drawable {
        val b = backdrop ?: return ColorDrawable(theme.background)
        val veil = if (theme.dark) 0xA610131B.toInt() else 0xA6FFFFFF.toInt()
        return LayerDrawable(arrayOf(BitmapDrawable(resources, b.frosted), ColorDrawable(veil)))
    }
    override fun onMeasure(w: Int, h: Int) =
        setMeasuredDimension(MeasureSpec.getSize(w), fullHeight())
    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) = build()

    fun reset(numeric: Boolean) {
        cancel()
        shift = 0
        restyle()
        readLanguage()
        show(if (numeric) Layouts.numeric else letters)
    }
    private fun readLanguage() {
        language = Languages.current(context)
        letters = Languages.letters(language, Languages.enabled(context).size > 1)
    }
    fun showLetters() = show(letters)
    fun switchLanguage() {
        Languages.next(context)
        readLanguage()
        shift = 0
        showLetters()
    }
    private fun shown(k: Key) =
        if (k.type == Type.CHAR && shift > 0 && rows === letters) k.alt ?: k.label.uppercase() else k.label
    fun autoShift(on: Boolean) {
        if (shift != 2) { shift = if (on) 1 else 0; invalidate() }
    }
    fun show(newRows: List<List<Key>>) { rows = newRows; build() }

    fun cancel() {
        stopTimer()
        held.clear()
        done.clear()
        popup = emptyList()
        invalidate()
    }
    private fun stopTimer() {
        timer?.let { handler.removeCallbacks(it) }
        timer = null
        timerId = -1
    }

    private fun build() {
        val shown = if (rows === letters && numberRow)
            listOf("1234567890".map { Key(it.toString()) }) + rows else rows
        val rowHeight = keyArea() / shown.size
        cells = shown.flatMapIndexed { i, row ->
            // Letter pages are 10 units wide; the other pages fill the width.
            val sum = row.sumOf { it.weight.toDouble() }.toFloat()
            val unit = width / (if (rows === Layouts.editing || rows === Layouts.numeric) sum else maxOf(10f, sum))
            var x = (width - sum * unit) / 2
            val y = top() + i * rowHeight
            row.map { k -> Cell(k, RectF(x, y, x + k.weight * unit, y + rowHeight)).also { x += k.weight * unit } }
        }
        invalidate()
    }

    private fun box(c: Canvas, r: RectF, color: Int, radius: Float) {
        paint.style = Paint.Style.FILL
        paint.color = color
        c.drawRoundRect(r, radius, radius, paint)
    }
    private fun label(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int,
                      bold: Boolean = false) {
        paint.style = Paint.Style.FILL
        paint.color = color
        paint.textSize = size * dp
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        c.drawText(s, x, y - (paint.ascent() + paint.descent()) / 2, paint)
    }

    /** Frosted glass: the blurred picture, a tint, then a light edge on top. */
    private fun pane(c: Canvas, r: RectF, tint: Int, radius: Float) {
        val b = backdrop
        if (!theme.glass || b == null) { box(c, r, tint, radius); return }
        val src = Backdrop.crop(b.frosted, width, height)
        val matrix = Matrix().apply {
            setTranslate(-src.left.toFloat(), -src.top.toFloat())
            postScale(width / src.width().toFloat(), height / src.height().toFloat())
        }
        paint.style = Paint.Style.FILL
        paint.color = -1
        paint.shader = BitmapShader(b.frosted, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            .apply { setLocalMatrix(matrix) }
        c.drawRoundRect(r, radius, radius, paint)
        paint.shader = null
        box(c, r, tint, radius)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp
        paint.color = -1
        paint.shader = LinearGradient(0f, r.top, 0f, r.bottom,
            if (theme.dark) 0x70FFFFFF else -1, 0x10FFFFFF, Shader.TileMode.CLAMP)
        c.drawRoundRect(r, radius, radius, paint)
        paint.shader = null
    }

    /** Line icons drawn on a 24 x 24 grid, so no image files are needed. */
    private fun icon(c: Canvas, name: String, x: Float, y: Float, color: Int) {
        val p = Path()
        fun line(vararg v: Float) {
            p.moveTo(v[0], v[1])
            for (i in 2 until v.size step 2) p.lineTo(v[i], v[i + 1])
        }
        when (name) {
            "shift" -> line(12f, 4f, 4f, 12f, 8f, 12f, 8f, 20f, 16f, 20f, 16f, 12f, 20f, 12f, 12f, 4f)
            "delete" -> { line(8f, 5f, 22f, 5f, 22f, 19f, 8f, 19f, 2f, 12f, 8f, 5f)
                line(11f, 9f, 17f, 15f); line(17f, 9f, 11f, 15f) }
            "enter" -> { line(19f, 6f, 19f, 13f, 5f, 13f); line(9f, 9f, 5f, 13f, 9f, 17f) }
            "clipboard" -> { line(9f, 4f, 6f, 4f, 6f, 21f, 18f, 21f, 18f, 4f, 15f, 4f)
                line(9f, 3f, 15f, 3f, 15f, 6f, 9f, 6f, 9f, 3f) }
            "emoji" -> { p.addCircle(12f, 12f, 9f, Path.Direction.CW)
                p.addCircle(9f, 10f, .6f, Path.Direction.CW); p.addCircle(15f, 10f, .6f, Path.Direction.CW)
                p.moveTo(8f, 14f); p.quadTo(12f, 19f, 16f, 14f) }
            "globe" -> { p.addCircle(12f, 12f, 9f, Path.Direction.CW); line(3f, 12f, 21f, 12f)
                p.addOval(RectF(8f, 3f, 16f, 21f), Path.Direction.CW) }
            "cursor" -> { line(9f, 4f, 15f, 4f); line(12f, 4f, 12f, 20f); line(9f, 20f, 15f, 20f) }
            "theme" -> { p.addCircle(12f, 12f, 8f, Path.Direction.CW); line(12f, 4f, 12f, 20f) }
            else -> { p.addCircle(12f, 12f, 3f, Path.Direction.CW)
                p.addCircle(12f, 12f, 7f, Path.Direction.CW)
                for (i in 0 until 8) { val a = i * Math.PI / 4
                    val s = Math.sin(a).toFloat(); val k = Math.cos(a).toFloat()
                    line(12 + 7 * k, 12 + 7 * s, 12 + 10 * k, 12 + 10 * s) } }
        }
        c.save()
        c.translate(x - 11 * dp, y - 11 * dp)
        c.scale(22 * dp / 24, 22 * dp / 24)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.8f
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = color
        c.drawPath(p, paint)
        c.restore()
    }

    private val tools = listOf("clipboard", "emoji", "cursor", "theme", "settings")

    override fun onDraw(canvas: Canvas) {
        val t = theme
        canvas.drawColor(t.background)
        backdrop?.let { b ->
            paint.style = Paint.Style.FILL
            paint.color = -1
            paint.isFilterBitmap = true
            canvas.drawBitmap(b.sharp, Backdrop.crop(b.sharp, width, height), Rect(0, 0, width, height), paint)
            // A veil keeps the letters readable over any picture.
            val strength = veil()
            canvas.drawColor((if (t.dark) 0x000000 else 0xFFFFFF) or (strength shl 24))
        }
        pane(canvas, RectF(8 * dp, 5 * dp, width - 8 * dp, 39 * dp), if (t.glass) t.key else t.bar, 17 * dp)
        tools.forEachIndexed { i, n -> icon(canvas, n, width * (i + .5f) / 5, 22 * dp, t.text) }
        if (suggestions.isEmpty()) for (i in 1..2)
            box(canvas, RectF(width * i / 3f, 50 * dp, width * i / 3f + dp, 70 * dp),
                if (t.dark) 0x33FFFFFF else 0x33000000, 0f)
        suggestions.forEachIndexed { i, s ->
            val w = width / 3f
            val shown = if (s.length > 17) s.take(16) + "…" else s
            if (i == 0) box(canvas, RectF(4 * dp, 44 * dp, w - 4 * dp, 76 * dp), if (t.glass) t.key else t.bar, 8 * dp)
            label(canvas, shown, w * i + w / 2, 60 * dp, 14f, t.text, i == 0)
            if (warning && i == 0) {
                val half = paint.measureText(shown) / 2
                box(canvas, RectF(w / 2 - half, 70 * dp, w / 2 + half, 72.5f * dp), 0xFFFF453A.toInt(), dp)
            }
        }
        for (cell in cells) {
            val k = cell.key
            if (k.type == Type.GAP) continue
            val r = RectF(cell.rect).apply { inset(3 * dp, 5 * dp) }
            val down = held.containsValue(cell) || (k.type == Type.SHIFT && shift > 0)
            val blue = k.type == Type.ENTER && rows !== Layouts.letters
            box(canvas, RectF(r).apply { offset(0f, dp) }, t.edge, t.radius * dp) // soft shadow
            val fill = if (down) t.pressed else if (blue) t.accent
                else if (k.type == Type.CHAR || k.type == Type.SPACE) t.key else t.special
            if (down || blue) box(canvas, r, fill, t.radius * dp) else pane(canvas, r, fill, t.radius * dp)
            val color = if (blue) t.onAccent else t.text
            val x = r.centerX()
            val y = r.centerY()
            when {
                k.type == Type.SHIFT || k.type == Type.DELETE || k.type == Type.EMOJI || k.type == Type.LANGUAGE -> {
                    icon(canvas, k.label, x, y, color)
                    if (k.type == Type.SHIFT && shift == 2)
                        box(canvas, RectF(x - 8 * dp, r.bottom - 7 * dp, x + 8 * dp, r.bottom - 5 * dp), color, dp)
                }
                k.type == Type.ENTER && enterLabel == "return" && !t.dark -> icon(canvas, "enter", x, y, color)
                k.type == Type.ENTER -> label(canvas, enterLabel, x, y, 15f, color, true)
                k.type == Type.SPACE -> {
                    label(canvas, "space", x, y, 15f, color)
                    label(canvas, language.code.uppercase(), r.right - 20 * dp, y, 11f, t.muted)
                }
                else -> label(canvas,
                    shown(k),
                    x, y, if (k.label.length > 1) 15f else 22f, color)
            }
        }
        if (popup.isNotEmpty()) {
            box(canvas, popupBox, t.bar, 10 * dp)
            val w = popupBox.width() / popup.size
            popup.forEachIndexed { i, s ->
                val x = popupBox.left + w * i
                if (i == choice) box(canvas, RectF(x + 3 * dp, popupBox.top + 4 * dp,
                    x + w - 3 * dp, popupBox.bottom - 4 * dp), t.accent, 8 * dp)
                label(canvas, s, x + w / 2, popupBox.centerY(), 20f, if (i == choice) t.onAccent else t.text)
            }
        }
    }

    private fun openAccents(cell: Cell) {
        val set = Layouts.accents[cell.key.label] ?: return
        popup = set.map { if (shift > 0) it.uppercase() else it.toString() }
        val w = minOf(popup.size * 38 * dp, width.toFloat())
        val left = (cell.rect.centerX() - w / 2).coerceIn(0f, width - w)
        popupBox = RectF(left, cell.rect.top - 44 * dp, left + w, cell.rect.top + 4 * dp)
        choice = 0
        invalidate()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val id = e.getPointerId(e.actionIndex)
        val x = e.getX(e.actionIndex)
        val y = e.getY(e.actionIndex)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (y < top()) {
                    if (y < 42 * dp) actions.tool((x * 5 / width).toInt().coerceIn(0, 4))
                    else suggestions.getOrNull((x * 3 / width).toInt())?.let { actions.suggestion(it) }
                    return true
                }
                // Fast typing: commit keys still held so letters keep their order.
                popup = emptyList()
                stopTimer()
                held.filter { it.key !in done && it.value.key.type == Type.CHAR }
                    .forEach { fire(it.value.key); done.add(it.key) }
                val cell = cells.firstOrNull { it.rect.contains(x, y) && it.key.type != Type.GAP } ?: return true
                held[id] = cell
                if (Vault.get(context, "haptic", 1) == 1)
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                if (cell.key.type == Type.DELETE) {
                    fire(cell.key)
                    done.add(id)
                    timer = object : Runnable {
                        override fun run() { fire(cell.key); handler.postDelayed(this, 50) }
                    }.also { handler.postDelayed(it, 400) }
                    timerId = id
                } else if (cell.key.type == Type.CHAR) {
                    timer = Runnable { openAccents(cell) }.also { handler.postDelayed(it, 280) }
                    timerId = id
                }
            }
            MotionEvent.ACTION_MOVE -> if (popup.isNotEmpty()) {
                val i = e.findPointerIndex(timerId)
                if (i >= 0) choice = ((e.getX(i) - popupBox.left) / (popupBox.width() / popup.size))
                    .toInt().coerceIn(0, popup.size - 1)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val cell = held.remove(id)
                var accent: String? = null
                if (id == timerId) {
                    accent = popup.getOrNull(choice)
                    popup = emptyList()
                    stopTimer()
                }
                if (!done.remove(id) && cell != null) {
                    if (accent != null) { actions.key(cell.key, accent); if (shift == 1) shift = 0 }
                    else fire(cell.key)
                }
            }
            MotionEvent.ACTION_CANCEL -> cancel()
        }
        invalidate()
        return true
    }

    // Screen reader support: each drawn key is exposed as a virtual button.
    // Ids: 0-4 toolbar, 10-12 suggestions, 100 and up keys.
    private var focused = -1
    private fun ids() = (0..4).toList() + suggestions.indices.map { 10 + it } +
        cells.indices.filter { cells[it].key.type != Type.GAP }.map { 100 + it }

    private fun bounds(id: Int) = Rect().also { r ->
        when {
            id < 5 -> r.set(width * id / 5, 0, width * (id + 1) / 5, (42 * dp).toInt())
            id < 100 -> r.set(width * (id - 10) / 3, (44 * dp).toInt(), width * (id - 9) / 3, top().toInt())
            else -> cells.getOrNull(id - 100)?.rect?.roundOut(r)
        }
    }

    private fun name(id: Int): String {
        if (id < 5) return listOf("Clipboard", "Emoji", "Text editing", "Change theme", "Settings")[id]
        if (id < 100) return suggestions.getOrNull(id - 10) ?: ""
        val k = cells.getOrNull(id - 100)?.key ?: return ""
        return when (k.type) {
            Type.ENTER -> enterLabel
            Type.CHAR -> if (shift > 0 && rows === letters) "capital ${k.label}" else k.label
            else -> k.label
        }
    }

    private fun announce(id: Int, type: Int) {
        val event = AccessibilityEvent.obtain(type)
        event.packageName = context.packageName
        event.setSource(this, id)
        event.contentDescription = name(id)
        parent?.requestSendAccessibilityEvent(this, event)
    }

    private val provider = object : AccessibilityNodeProvider() {
        override fun createAccessibilityNodeInfo(id: Int): AccessibilityNodeInfo? {
            val host = this@KeyboardView
            if (id == View.NO_ID) return AccessibilityNodeInfo.obtain(host).also { node ->
                host.onInitializeAccessibilityNodeInfo(node)
                ids().forEach { node.addChild(host, it) }
            }
            return AccessibilityNodeInfo.obtain(host, id).apply {
                packageName = context.packageName
                className = "android.widget.Button"
                setParent(host)
                contentDescription = name(id)
                val r = bounds(id)
                setBoundsInParent(r)
                val at = IntArray(2)
                host.getLocationOnScreen(at)
                r.offset(at[0], at[1])
                setBoundsInScreen(r)
                isEnabled = true
                isClickable = true
                isVisibleToUser = true
                isAccessibilityFocused = focused == id
                addAction(AccessibilityNodeInfo.ACTION_CLICK)
                addAction(if (focused == id) AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS
                    else AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
            }
        }

        override fun performAction(id: Int, action: Int, args: Bundle?): Boolean {
            when (action) {
                AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> {
                    focused = id
                    announce(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)
                }
                AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> focused = -1
                AccessibilityNodeInfo.ACTION_CLICK -> {
                    if (id < 5) actions.tool(id)
                    else if (id < 100) suggestions.getOrNull(id - 10)?.let { actions.suggestion(it) }
                    else cells.getOrNull(id - 100)?.let { fire(it.key) }
                    announce(id, AccessibilityEvent.TYPE_VIEW_CLICKED)
                }
                else -> return false
            }
            return true
        }
    }
    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = provider

    override fun onHoverEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_HOVER_ENTER || e.action == MotionEvent.ACTION_HOVER_MOVE) {
            ids().firstOrNull { bounds(it).contains(e.x.toInt(), e.y.toInt()) }
                ?.let { announce(it, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER) }
        }
        return true
    }

    private fun fire(key: Key) {
        when (key.type) {
            Type.SHIFT -> {
                val now = SystemClock.uptimeMillis()
                shift = if (shift == 1 && now - lastShift < 300) 2 else if (shift == 0) 1 else 0
                lastShift = now
            }
            Type.LETTERS -> show(letters)
            Type.SYMBOLS -> show(Layouts.symbols)
            Type.MORE -> show(Layouts.more)
            Type.CHAR -> {
                actions.key(key, shown(key))
                if (shift == 1) shift = 0
            }
            else -> actions.key(key, " ")
        }
        invalidate()
    }
}
