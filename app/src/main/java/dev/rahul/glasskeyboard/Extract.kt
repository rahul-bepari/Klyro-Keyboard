package dev.rahul.glasskeyboard

/** Finds email addresses, links and phone numbers inside copied text. Runs only on the phone. */
object Extract {
    private val email = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)+""")
    private val link = Regex("""(https?://|www\.)[^\s<>"]+|\b[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)*\.(com|org|net|edu|gov|io|bd|app|dev)\b(/[^\s<>"]*)?""")
    private val phone = Regex("""(?<![\w.])\+?\(?\d[\d ()-]{7,18}\d(?![\w.])""")

    fun from(text: String): List<Pair<String, String>> {
        val found = ArrayList<Pair<String, String>>()
        email.findAll(text).forEach { found.add("Email" to it.value) }
        val rest = email.replace(text, " ")
        link.findAll(rest).forEach { found.add("Link" to it.value.trimEnd('.', ',', ')', '!', '?')) }
        phone.findAll(link.replace(rest, " ")).forEach {
            if (it.value.count(Char::isDigit) in 9..15) found.add("Phone" to it.value.trim())
        }
        return found.distinctBy { it.second }.take(20)
    }
}
