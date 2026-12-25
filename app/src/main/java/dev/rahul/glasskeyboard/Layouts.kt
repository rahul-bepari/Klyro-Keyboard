package dev.rahul.glasskeyboard

enum class Type { CHAR, SHIFT, DELETE, ENTER, SPACE, LETTERS, SYMBOLS, MORE, EMOJI, EDIT, GAP, LANGUAGE }

/** For EDIT keys, code is an Android key code, or a context menu id when menu is true. */
data class Key(val label: String, val type: Type = Type.CHAR, val weight: Float = 1f,
               val code: Int = 0, val menu: Boolean = false, val alt: String? = null)

object Layouts {
    private fun chars(s: String, w: Float = 1f) = s.map { Key(it.toString(), weight = w) }
    private fun gap(w: Float) = Key("", Type.GAP, w)
    private val enter = Key("return", Type.ENTER, 2.25f)
    private fun third(first: Key, middle: List<Key>, gapWidth: Float) = listOf(first, gap(gapWidth)) +
        middle + gap(gapWidth) + Key("delete", Type.DELETE, 1.25f)
    private fun bottom(left: Key) = listOf(left, Key("emoji", Type.EMOJI, 1.25f),
        Key("space", Type.SPACE, 4.9f), enter)

    val letters = listOf(
        chars("qwertyuiop"),
        chars("asdfghjkl"),
        third(Key("shift", Type.SHIFT, 1.25f), chars("zxcvbnm"), .25f),
        bottom(Key("123", Type.SYMBOLS, 1.6f))
    )
    val symbols = listOf(
        chars("1234567890"),
        chars("-/:;()$&@\""),
        third(Key("#+=", Type.MORE, 1.25f), chars(".,?!'", 1.4f), .25f),
        bottom(Key("ABC", Type.LETTERS, 1.6f))
    )
    val more = listOf(
        chars("[]{}#%^*+="),
        chars("_\\|~<>€£¥•"),
        third(Key("123", Type.SYMBOLS, 1.25f), chars(".,?!'", 1.4f), .25f),
        bottom(Key("ABC", Type.LETTERS, 1.6f))
    )
    val numeric = listOf(
        chars("123-"), chars("456+"),
        chars("789") + Key("delete", Type.DELETE),
        listOf(Key("ABC", Type.LETTERS)) + chars("*0#.") + Key("return", Type.ENTER)
    )
    private fun edit(label: String, code: Int, menu: Boolean = false) =
        Key(label, Type.EDIT, code = code, menu = menu)
    val editing = listOf(
        listOf(edit("Select all", android.R.id.selectAll, true), edit("Cut", android.R.id.cut, true)),
        listOf(edit("Copy", android.R.id.copy, true), edit("Paste", android.R.id.paste, true)),
        listOf(edit("←", 21), edit("↑", 19), edit("↓", 20), edit("→", 22)),
        listOf(Key("ABC", Type.LETTERS), Key("delete", Type.DELETE))
    )
    val accents = mapOf("a" to "àáâäā", "c" to "çćč", "e" to "èéêëē", "i" to "ìíîïī",
        "n" to "ñń", "o" to "òóôöō", "s" to "śšß", "u" to "ùúûüū")
}
