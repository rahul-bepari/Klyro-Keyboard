package dev.rahul.glasskeyboard

import android.content.Context
import kotlin.concurrent.thread

/** Predictions come only from the bundled list and table. Nothing is learned. */
object Words {
    @Volatile private var list = listOf<String>()
    private var started = false
    private val next = ("i:am,have,will|you:are,can,have|we:are,will,can|they:are,have,will|he:is,was,has|" +
        "she:is,was,has|it:is,was,will|the:same,first,best|to:be,the,get|thank:you,for,god|how:are,much,about|" +
        "what:is,are,do|where:are,is,do|good:morning,night,luck|see:you,the,it|am:not,going,so|are:you,not,the|" +
        "is:the,a,not|can:you,i,we|will:be,you,not|have:a,to,been|in:the,a,my|of:the,a,my|for:the,you,a|" +
        "please:send,let,call|let:me,us,him|my:name,friend,phone|i'm:not,going,so|on:the,my,a|do:you,not,it")
        .split("|").associate { it.substringBefore(':') to it.substringAfter(':').split(",") }

    fun load(c: Context) {
        if (started) return
        started = true
        val app = c.applicationContext
        thread { list = app.assets.open("words.txt").bufferedReader().readLines() }
    }

    fun predict(before: String): List<String> {
        val prefix = before.takeLastWhile { it.isLetter() || it == '\'' }
        if (prefix.isEmpty()) {
            if (!before.endsWith(" ")) return emptyList()
            val last = before.trimEnd().takeLastWhile { it.isLetter() || it == '\'' }.lowercase()
            return next[last] ?: emptyList()
        }
        val low = prefix.lowercase()
        return list.asSequence().filter { it.length > low.length && it.startsWith(low) }.take(3)
            .map { if (prefix[0].isUpperCase()) it.replaceFirstChar(Char::uppercase) else it }.toList()
    }
}
