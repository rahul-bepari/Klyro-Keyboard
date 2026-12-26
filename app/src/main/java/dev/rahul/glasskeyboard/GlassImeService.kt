package dev.rahul.glasskeyboard

import android.content.ClipboardManager
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.UnderlineSpan
import android.text.style.ForegroundColorSpan
import android.text.style.ClickableSpan
import android.text.method.LinkMovementMethod
import android.text.TextPaint
import android.text.style.SuggestionSpan
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.HorizontalScrollView
import android.widget.TextView

/** Sends keys straight to the app. Typed text is never saved or logged. */
class GlassImeService : InputMethodService(), KeyboardView.Actions {
    private var keyboard: KeyboardView? = null
    private var root: LinearLayout? = null
    private var shortcuts = listOf<String>()
    private var secret = false
    private var kind = 0 // 1 email field, 2 phone field
    private var prefix = ""
    private var lastSpace = 0L
    private var checkable = false
    private var sentences = false
    private var problem: Spell.Problem? = null
    private var undo: Spell.Problem? = null // last auto-correction: text is the new word, fixes the old one
    private var review: LinearLayout? = null
    private var chosen = 0
    private var words = false
    private var fromShortcuts = false
    private var query: StringBuilder? = null
    private var clipSearch = false
    private var results: LinearLayout? = null

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { readClip() }
    private fun clipboard() = getSystemService(ClipboardManager::class.java)

    private fun readClip() {
        if (secret) return
        try {
            val clip = clipboard().primaryClip ?: return
            val sensitive = Build.VERSION.SDK_INT >= 24 &&
                clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true
            if (!sensitive && clip.itemCount > 0) clip.getItemAt(0).text?.let { Clips.add(it.toString()) }
        } catch (e: Exception) { } // clipboard not available right now
    }

    override fun onCreate() {
        super.onCreate()
        clipboard().addPrimaryClipChangedListener(clipListener)
        Spell.load(this)
        readClip() // pick up the current clip once
    }
    override fun onDestroy() {
        clipboard().removePrimaryClipChangedListener(clipListener)
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        val view = KeyboardView(this, this).apply { filterTouchesWhenObscured = true }
        keyboard = view
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            filterTouchesWhenObscured = true
            addView(view, LinearLayout.LayoutParams(-1, -2))
            setOnApplyWindowInsetsListener { v, insets ->
                @Suppress("DEPRECATION")
                v.setPadding(0, 0, 0, insets.systemWindowInsetBottom)
                insets
            }
            root = this
        }
    }

    override fun onEvaluateFullscreenMode() = false

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        secret = (cls == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)) ||
            (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        kind = if (cls == InputType.TYPE_CLASS_PHONE) 2
            else if (cls == InputType.TYPE_CLASS_TEXT &&
                (variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                 variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)) 1 else 0
        shortcuts = if (secret) emptyList() else Vault.load(this)
        words = !secret && kind != 1 && cls == InputType.TYPE_CLASS_TEXT &&
            variation != InputType.TYPE_TEXT_VARIATION_URI &&
            info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0 &&
            Vault.get(this, "predict", 1) == 1
        sentences = !secret && kind != 1 && cls == InputType.TYPE_CLASS_TEXT &&
            variation != InputType.TYPE_TEXT_VARIATION_URI
        checkable = sentences && info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0 &&
            Vault.get(this, "spell", 1) == 1
        Clips.expire = Vault.get(this, "expire", 1) == 1
        closePanel()
        val side = resources.displayMetrics.widthPixels * 18 / 100
        val hand = Vault.get(this, "hand", 0)
        keyboard?.layoutParams = LinearLayout.LayoutParams(-1, -2).also {
            it.leftMargin = if (hand == 2) side else 0
            it.rightMargin = if (hand == 1) side else 0
        }
        keyboard?.apply {
            enterLabel = when (action(info)) {
                EditorInfo.IME_ACTION_GO -> "go"
                EditorInfo.IME_ACTION_SEARCH -> "search"
                EditorInfo.IME_ACTION_SEND -> "send"
                EditorInfo.IME_ACTION_NEXT -> "next"
                EditorInfo.IME_ACTION_DONE -> "done"
                else -> "return"
            }
            reset(cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE ||
                cls == InputType.TYPE_CLASS_DATETIME)
        }
        undo = null
        useLanguage()
        paintNavigationBar()
        autoCap()
        suggest()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        keyboard?.cancel()
        closePanel()
        shortcuts = emptyList()
        prefix = ""
        super.onFinishInputView(finishingInput)
    }

    override fun onUpdateSelection(a: Int, b: Int, c: Int, d: Int, e: Int, f: Int) {
        super.onUpdateSelection(a, b, c, d, e, f)
        autoCap()
        suggest()
    }

    private fun useLanguage() {
        val language = keyboard?.language ?: return
        Words.load(this, language.code)
    }

    private fun english() = keyboard?.language?.code == "en"

    /** Capital at the start of a text, a line, or a sentence, even if the app does not ask for it. */
    private fun autoCap() {
        if (!sentences || query != null || keyboard?.language?.latin != true || Vault.get(this, "autocap", 1) != 1) return
        val before = currentInputConnection?.getTextBeforeCursor(8, 0)?.toString() ?: return
        val trimmed = before.trimEnd(' ')
        val start = trimmed.isEmpty() || trimmed.last() == '\n' ||
            (before.endsWith(" ") && trimmed.last() in ".!?")
        keyboard?.autoShift(start)
    }

    /** Re-commits the wrong part with a red underline. Apps with their own text engine may ignore it. */
    private fun underline() {
        if (!checkable || !english()) return
        val input = currentInputConnection ?: return
        val before = input.getTextBeforeCursor(64, 0)?.toString() ?: return
        val found = Spell.check("$before ") ?: return
        val marked = SpannableString(found.text)
        marked.setSpan(SuggestionSpan(this, found.fixes.toTypedArray(), SuggestionSpan.FLAG_MISSPELLED),
            0, marked.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (!before.endsWith(found.text)) return
        input.beginBatchEdit()
        input.deleteSurroundingText(found.text.length, 0)
        input.commitText(marked, 1)
        input.endBatchEdit()
    }

    /** Optional and off unless switched on: replaces a misspelled word, with one tap to undo. */
    private fun autoCorrect() {
        if (!sentences || !english() || Vault.get(this, "correct", 0) != 1) return
        val input = currentInputConnection ?: return
        val before = input.getTextBeforeCursor(64, 0)?.toString() ?: return
        val p = Spell.check("$before ") ?: return
        if ((p.grammar && p.text != "i") || p.fixes.isEmpty() || !before.endsWith(p.text)) return
        input.beginBatchEdit()
        input.deleteSurroundingText(p.text.length, 0)
        input.commitText(p.fixes[0], 1)
        input.endBatchEdit()
        undo = Spell.Problem(p.fixes[0], listOf(p.text), "")
    }

    /** Shows the current sentence above the keys with mistakes underlined in red. */
    private fun showReview() {
        val box = root ?: return
        review?.let { box.removeView(it) }
        review = null
        val view = keyboard ?: return
        if (!checkable || Vault.get(this, "panel", 1) != 1 || !english() || query != null || view.visibility != View.VISIBLE) return
        val before = currentInputConnection?.getTextBeforeCursor(160, 0)?.toString() ?: return
        val cut = before.trimEnd().dropLast(1).indexOfLast { it in ".!?\n" }
        val sentence = before.substring(cut + 1)
        // The word still being typed is not judged yet.
        val finished = sentence.dropLastWhile(Languages::isWordChar)
        val problems = Spell.checkAll(finished)
        if (problems.isEmpty()) return
        val theme = view.theme
        val pick = chosen.coerceIn(0, problems.lastIndex)
        val marked = SpannableString(sentence.trimStart())
        val lead = sentence.length - sentence.trimStart().length
        problems.forEachIndexed { i, (start, p) ->
            val from = (start - lead).coerceAtLeast(0)
            val to = (start - lead + p.text.length).coerceAtMost(marked.length)
            marked.setSpan(UnderlineSpan(), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            marked.setSpan(ForegroundColorSpan(0xFFFF453A.toInt()), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            marked.setSpan(object : ClickableSpan() {
                override fun onClick(v: View) { chosen = i; showReview() }
                override fun updateDrawState(paint: TextPaint) {}
            }, from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val (start, wrong) = problems[pick]
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.bar)
            setPadding(24, 16, 24, 8)
        }
        panel.addView(TextView(this).apply {
            text = marked
            textSize = 15f
            maxLines = 3
            setTextColor(theme.text)
            movementMethod = LinkMovementMethod.getInstance()
        })
        val chips = LinearLayout(this)
        fun chip(label: String, tap: () -> Unit) = chips.addView(TextView(this).apply {
            text = label
            textSize = 15f
            setTextColor(theme.accent)
            setPadding(0, 16, 48, 16)
            setOnClickListener { tap() }
        })
        wrong.fixes.forEach { fix ->
            chip(fix) {
                // Rewrite from the mistake up to the cursor, keeping what followed it.
                val after = sentence.substring(start + wrong.text.length)
                currentInputConnection?.apply {
                    beginBatchEdit()
                    deleteSurroundingText(sentence.length - start, 0)
                    commitText(fix + after, 1)
                    endBatchEdit()
                }
                chosen = 0
            }
        }
        chip("Ignore") { Spell.ignored.add(wrong.text.lowercase()); chosen = 0; showReview() }
        panel.addView(chips)
        box.addView(panel, 0, LinearLayout.LayoutParams(-1, -2))
        review = panel
    }

    /** Looks at the text before the cursor to fill the bar. Nothing is kept. */
    private fun suggest() {
        prefix = ""
        fromShortcuts = false
        problem = null
        var shown = emptyList<String>()
        if (!secret && query == null) {
            val before = currentInputConnection?.getTextBeforeCursor(64, 0)?.toString() ?: ""
            val token = before.takeLastWhile { !it.isWhitespace() }
            shown = when {
                token.length >= 2 -> shortcuts.filter { it.length > token.length && it.startsWith(token, true) }
                token.isEmpty() && kind == 1 -> shortcuts.filter { "@" in it }
                token.isEmpty() && kind == 2 -> shortcuts.filter { s -> s.all { it.isDigit() || it in "+- " } }
                else -> emptyList()
            }
            fromShortcuts = shown.isNotEmpty()
            prefix = token
            if (!fromShortcuts && words) {
                shown = Words.predict(before)
                prefix = before.takeLastWhile(Languages::isWordChar)
            }
        }
        if (!secret && query == null && checkable && english() && !fromShortcuts) {
            val before = currentInputConnection?.getTextBeforeCursor(64, 0)?.toString() ?: ""
            problem = Spell.check(before)
            problem?.let { shown = listOf(it.text) + it.fixes }
        }
        undo?.let { u ->
            val before = currentInputConnection?.getTextBeforeCursor(64, 0)?.toString() ?: ""
            if (before.trimEnd(' ', '.', ',', '!', '?', ';', ':').endsWith(u.text)) {
                problem = null
                shown = listOf("↶ ${u.fixes[0]}")
            }
        }
        keyboard?.warning = problem != null
        keyboard?.suggestions = shown
        showReview()
    }

    override fun suggestion(text: String) {
        val input = currentInputConnection ?: return
        val u = undo
        if (u != null && text.startsWith("↶ ")) {
            val before = input.getTextBeforeCursor(64, 0)?.toString() ?: return
            val at = before.lastIndexOf(u.text)
            if (at >= 0) {
                input.beginBatchEdit()
                input.deleteSurroundingText(before.length - at, 0)
                input.commitText(u.fixes[0] + before.substring(at + u.text.length), 1)
                input.endBatchEdit()
                Spell.ignored.add(u.fixes[0].lowercase())
            }
            undo = null
            suggest()
            return
        }
        problem?.let { wrong ->
            if (text == wrong.text) { // tapping the marked word means "it is correct"
                Spell.ignored.add(text.lowercase())
                suggest()
            } else {
                input.beginBatchEdit()
                input.deleteSurroundingText(wrong.text.length + wrong.tail.length, 0)
                input.commitText(text + wrong.tail, 1)
                input.endBatchEdit()
            }
            return
        }
        input.beginBatchEdit()
        if (prefix.isNotEmpty()) input.deleteSurroundingText(prefix.length, 0)
        input.commitText(if (fromShortcuts) text else "$text ", 1)
        input.endBatchEdit()
    }

    private fun startSearch(clips: Boolean) {
        closePanel()
        val view = keyboard ?: return
        val theme = view.theme
        clipSearch = clips
        query = StringBuilder()
        if (clips) window.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val row = LinearLayout(this)
        results = row
        root?.addView(HorizontalScrollView(this).apply {
            setBackgroundColor(theme.bar)
            addView(row)
        }, 0, LinearLayout.LayoutParams(-1, -2))
        view.suggestions = emptyList()
        view.showLetters()
        showReview()
        showResults()
    }

    private fun showResults() {
        val row = results ?: return
        val theme = keyboard?.theme ?: return
        val q = query?.toString() ?: return
        row.removeAllViews()
        fun chip(label: String, description: String? = null, tap: () -> Unit) = row.addView(TextView(this).apply {
            text = label
            description?.let { contentDescription = it }
            textSize = 16f
            maxLines = 1
            setTextColor(theme.text)
            setPadding(24, 20, 24, 20)
            setOnClickListener { tap() }
        })
        chip("✕", "Close search") { closePanel() }
        chip("🔍 $q|") { }
        if (clipSearch) Clips.items.map { it.text }.filter { q.isNotBlank() && it.contains(q, true) }.take(10)
            .forEach { found -> chip(found.take(30)) { currentInputConnection?.commitText(found, 1); closePanel() } }
        else Emoji.search(this, q).forEach { item ->
            val e = Emoji.withTone(item, Vault.get(this, "tone", 0))
            chip(e, item.name) { currentInputConnection?.commitText(e, 1) }
        }
    }

    private fun paintNavigationBar() {
        val view = keyboard ?: return
        val win = window.window ?: return
        val color = view.edgeColor()
        root?.setBackgroundColor(color) // shows behind the bar on Android 15 and newer
        @Suppress("DEPRECATION")
        win.navigationBarColor = color
        if (Build.VERSION.SDK_INT >= 29) win.isNavigationBarContrastEnforced = false
        val lightIcons = 0x10 // View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR, for dark icons
        @Suppress("DEPRECATION")
        win.decorView.systemUiVisibility = if (view.theme.dark)
            win.decorView.systemUiVisibility and lightIcons.inv()
            else win.decorView.systemUiVisibility or lightIcons
    }

    private fun closePanel() {
        val box = root ?: return
        for (i in box.childCount - 1 downTo 0) if (box.getChildAt(i) !== keyboard) box.removeViewAt(i)
        query = null
        results = null
        review = null
        keyboard?.visibility = View.VISIBLE
        window.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun tool(index: Int) {
        val view = keyboard ?: return
        val box = root ?: return
        val panels = Panels(this, view.theme, { currentInputConnection?.commitText(it, 1) },
            { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) }, ::closePanel, ::startSearch, view.panelBackground())
        closePanel()
        val height = view.fullHeight()
        when (index) {
            0, 1 -> {
                view.cancel()
                view.visibility = View.GONE
                review?.let { box.removeView(it) }
                if (index == 0) {
                    window.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE) // no screenshots
                    box.addView(panels.clipboard(height))
                } else box.addView(panels.emoji(height))
            }
            2 -> view.show(Layouts.editing)
            3 -> { Vault.nextTheme(this); view.restyle(); paintNavigationBar() }
            else -> startActivity(Intent(this, SetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun action(info: EditorInfo) =
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) EditorInfo.IME_ACTION_NONE
        else info.imeOptions and EditorInfo.IME_MASK_ACTION

    /** Two quick spaces after a word become a full stop and a space. */
    private fun space() {
        val input = currentInputConnection ?: return
        val now = SystemClock.uptimeMillis()
        val before = input.getTextBeforeCursor(2, 0)?.toString() ?: ""
        if (!secret && Vault.get(this, "period", 1) == 1 && now - lastSpace < 700 &&
            before.length == 2 && (before[0].isDigit() || Languages.isWordChar(before[0])) && before[1] == ' ') {
            input.beginBatchEdit()
            input.deleteSurroundingText(1, 0)
            input.commitText(if (keyboard?.language?.code in listOf("bn", "hi")) "। " else ". ", 1)
            input.endBatchEdit()
            lastSpace = 0
        } else {
            input.commitText(" ", 1)
            lastSpace = now
        }
    }

    override fun key(key: Key, text: String) {
        val q = query
        if (q != null) {
            when (key.type) {
                Type.CHAR, Type.SPACE -> q.append(text)
                Type.DELETE -> if (q.isNotEmpty()) q.deleteCharAt(q.lastIndex)
                else -> closePanel()
            }
            showResults()
            return
        }
        val input = currentInputConnection ?: return
        when (key.type) {
            Type.CHAR -> {
                lastSpace = 0
                if (text.length == 1 && text[0] in ".,!?;:") { autoCorrect(); underline() }
                else undo = null
                input.commitText(text, 1)
            }
            Type.SPACE -> { undo = null; autoCorrect(); underline(); space(); autoCap() }
            Type.LANGUAGE -> { keyboard?.switchLanguage(); undo = null; useLanguage(); suggest() }
            Type.DELETE -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            Type.EMOJI -> tool(1)
            Type.EDIT -> if (key.menu) input.performContextMenuAction(key.code)
                else sendDownUpKeyEvents(key.code)
            Type.ENTER -> {
                val action = currentInputEditorInfo?.let(::action) ?: EditorInfo.IME_ACTION_NONE
                if (action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED)
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
                else input.performEditorAction(action)
            }
            else -> Unit
        }
    }
}
