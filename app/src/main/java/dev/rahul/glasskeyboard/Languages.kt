package dev.rahul.glasskeyboard

import android.content.Context

/** Each row is a space-separated list; "shifted" is what Shift shows (empty means capital letters). */
class Language(val code: String, val title: String, val rows: List<String>, val shifted: List<String> = emptyList()) {
    val latin get() = shifted.isEmpty()
}

object Languages {
    private fun spaced(s: String) = s.toList().joinToString(" ")
    val all = listOf(
        Language("en", "English", listOf(spaced("qwertyuiop"), spaced("asdfghjkl"), spaced("zxcvbnm"))),
        Language("bn", "বাংলা", listOf("ৌ ৈ া ী ূ ব হ গ দ জ ড", "ো ে ্ ি ু প র ক ত চ ট", "ং ম ন ণ স ল শ য় য"),
            listOf("ঔ ঐ আ ঈ ঊ ভ ঙ ঘ ধ ঝ ঢ", "ও এ অ ই উ ফ ড় খ থ ছ ঠ", "ঁ ঃ ৎ ঞ ষ ঋ ৃ ঢ় ।")),
        Language("hi", "हिन्दी", listOf("ौ ै ा ी ू ब ह ग द ज ड", "ो े ् ि ु प र क त च ट", "ं म न व ल स य ़ ।"),
            listOf("औ ऐ आ ई ऊ भ ङ घ ध झ ढ", "ओ ए अ इ उ फ ऱ ख थ छ ठ", "ँ ण श ष ळ ऋ ृ ॅ ॉ")),
        Language("ar", "العربية", listOf("ض ص ث ق ف غ ع ه خ ح ج", "ش س ي ب ل ا ت ن م ك ط", "ذ ء ر ى ة و ز ظ د"),
            listOf("َ ً ُ ٌ ِ ٍ ّ ْ ؟ ، ؛", "أ إ آ ؤ ئ لا ـ . ! : \"", "ذ ء ر ى ة و ز ظ د")),
        Language("es", "Español", listOf(spaced("qwertyuiop"), spaced("asdfghjklñ"), spaced("zxcvbnm"))),
        Language("fr", "Français", listOf(spaced("azertyuiop"), spaced("qsdfghjklm"), spaced("wxcvbn'é"))))

    fun enabled(c: Context) = all.filter { it.code == "en" || Vault.get(c, "lang_${it.code}", 0) == 1 }
    fun current(c: Context) = enabled(c).let { it[Vault.get(c, "lang", 0) % it.size] }
    fun next(c: Context) = Vault.set(c, "lang", (Vault.get(c, "lang", 0) + 1) % enabled(c).size)

    fun letters(language: Language, several: Boolean): List<List<Key>> {
        fun keys(i: Int): List<Key> {
            val alt = language.shifted.getOrNull(i)?.split(" ")
            return language.rows[i].split(" ").mapIndexed { n, k -> Key(k, alt = alt?.getOrNull(n)) }
        }
        val third = keys(2)
        val space = if (third.size > 7) 0f else .25f
        val bottom = listOfNotNull(Key("123", Type.SYMBOLS, 1.6f), Key("emoji", Type.EMOJI, 1.25f),
            if (several) Key("globe", Type.LANGUAGE, 1.2f) else null,
            Key("space", Type.SPACE, if (several) 3.7f else 4.9f), Key("return", Type.ENTER, 2.25f))
        return listOf(keys(0), keys(1),
            listOf(Key("shift", Type.SHIFT, 1.25f), Key("", Type.GAP, space)) + third +
                Key("", Type.GAP, space) + Key("delete", Type.DELETE, 1.25f),
            bottom)
    }

    /** Letters, plus the vowel signs that Indic and Arabic words are built from. */
    fun isWordChar(c: Char) = c.isLetter() || c == '\'' || c == '\u200C' || c == '\u200D' ||
        Character.getType(c).toByte().let {
            it == Character.NON_SPACING_MARK || it == Character.COMBINING_SPACING_MARK }
}
