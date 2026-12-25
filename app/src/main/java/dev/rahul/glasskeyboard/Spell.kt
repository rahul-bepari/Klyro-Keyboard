package dev.rahul.glasskeyboard

import android.content.Context
import kotlin.concurrent.thread

/** Offline spelling and a few safe grammar rules. It only marks mistakes and never changes text itself. */
object Spell {
    /** text is the wrong part; tail is what was typed after it. */
    class Problem(val text: String, val fixes: List<String>, val tail: String, val grammar: Boolean = true)

    @Volatile var words = setOf<String>()
    var common = listOf<String>() // most frequent first, used to order corrections
    val ignored = HashSet<String>() // memory only
    private var started = false

    fun load(c: Context) {
        if (started) return
        started = true
        val app = c.applicationContext
        thread {
            common = app.assets.open("words.txt").bufferedReader().readLines()
            words = app.assets.open("spell.txt").bufferedReader().readLines().toHashSet()
        }
    }

    private val ending = Regex("""((?:[A-Za-z']+ )?)([A-Za-z']+)([ .,!?;:]+)$""")
    private val anWords = setOf("hour", "hours", "honest", "honour", "honor", "heir")
    private val aWords = listOf("uni", "use", "usu", "eu", "one", "once", "ub")

    /** Looks only at the last finished word and the one before it. */
    fun check(before: String): Problem? {
        val m = ending.find(before) ?: return null
        val previous = m.groupValues[1].trim()
        val word = m.groupValues[2]
        val tail = m.groupValues[3]
        val low = word.lowercase()
        val prev = previous.lowercase()
        fun problem(wrong: String, vararg fixes: String) =
            if (wrong.lowercase() in ignored) null else Problem(wrong, fixes.toList(), tail)
        fun cased(s: String, like: String) =
            if (like.firstOrNull()?.isUpperCase() == true) s.replaceFirstChar(Char::uppercase) else s
        val pair = "$previous $word"
        // Grammar
        if (word == "i") return problem(word, "I")
        if (prev == low && low !in setOf("had", "that", "very", "so", "no", "bye", "ha"))
            return problem(pair, previous)
        if (prev in setOf("could", "should", "would", "must") && low == "of")
            return problem(pair, "$previous have")
        if (prev in setOf("you", "we", "they") && (low == "is" || low == "was"))
            return problem(pair, "$previous ${if (low == "is") "are" else "were"}")
        if (prev == "i" && low == "is") return problem(pair, "I am")
        if (prev == "a" && low.length > 1 && (low in anWords || (low[0] in "aeiou" && aWords.none { low.startsWith(it) })))
            return problem(pair, cased("an $word", previous))
        if (prev == "an" && low.length > 1 && low !in anWords && low[0] !in "aeiou" && low in words &&
            word.any { it.isLowerCase() }) return problem(pair, cased("a $word", previous))
        // Spelling
        if (words.isEmpty() || low.length < 2 || low in words || low.removeSuffix("'s") in words) return null
        val start = before.dropLast(tail.length + word.length).trimEnd()
        val sentenceStart = start.isEmpty() || start.last() in ".!?\n"
        // A capital in the middle of a sentence is most likely a name.
        if (word.drop(1).any { it.isUpperCase() } || (word[0].isUpperCase() && !sentenceStart)) return null
        return if (low in ignored) null
            else Problem(word, corrections(low).map { cased(it, word) }, tail, grammar = false)
    }

    /** Every problem in a piece of text, with the position where each starts. */
    fun checkAll(text: String): List<Pair<Int, Problem>> {
        val found = ArrayList<Pair<Int, Problem>>()
        for (end in 1..text.length) {
            val atEnd = end == text.length || text[end] in " .,!?;:\n"
            if (!atEnd || text[end - 1] in " .,!?;:\n") continue
            val part = text.substring(0, end) + " "
            val p = check(part) ?: continue
            val start = end - p.text.length
            if (start >= 0 && found.none { start < it.first + it.second.text.length }) found.add(start to p)
        }
        return found
    }

    /** Words one change away: a missing, extra, wrong or swapped letter. */
    private fun corrections(w: String): List<String> {
        val letters = "abcdefghijklmnopqrstuvwxyz'"
        val found = LinkedHashSet<String>()
        fun add(s: String) { if (s in words) found.add(s) }
        for (i in 0..w.length) {
            val a = w.substring(0, i)
            val b = w.substring(i)
            if (b.isNotEmpty()) add(a + b.drop(1))
            if (b.length > 1) add(a + b[1] + b[0] + b.drop(2))
            for (ch in letters) {
                add(a + ch + b)
                if (b.isNotEmpty()) add(a + ch + b.drop(1))
            }
        }
        val rank = HashMap<String, Int>()
        common.forEachIndexed { i, s -> if (s in found) rank[s] = i }
        return found.sortedBy { rank[it] ?: Int.MAX_VALUE }.take(2)
    }
}
