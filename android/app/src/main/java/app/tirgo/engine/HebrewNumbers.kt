package app.tirgo.engine

/** Digits -> Hebrew words (feminine, the counting form): neither ReNikud nor BlueTTS reads digits. */
object HebrewNumbers {
    private val ones = listOf("אפס", "אחת", "שתיים", "שלוש", "ארבע", "חמש", "שש", "שבע", "שמונה", "תשע", "עשר")
    private val teens = listOf("אחת עשרה", "שתים עשרה", "שלוש עשרה", "ארבע עשרה", "חמש עשרה", "שש עשרה", "שבע עשרה", "שמונה עשרה", "תשע עשרה")
    private val tens = listOf("עשרים", "שלושים", "ארבעים", "חמישים", "שישים", "שבעים", "שמונים", "תשעים")
    private val thousands = listOf("אלף", "אלפיים", "שלושת אלפים", "ארבעת אלפים", "חמשת אלפים", "ששת אלפים", "שבעת אלפים", "שמונת אלפים", "תשעת אלפים", "עשרת אלפים")
    private val token = Regex("""\d{1,3}(?:,\d{3})+|\d+""")

    fun expand(text: String): String = text
        .replace(Regex("""(\d{1,2}):(\d{2})""")) { m ->
            val (h, min) = m.destructured
            if (min == "00") h else "$h ו$min"
        }
        .replace(Regex("""(\d)\.(\d)"""), "$1 נקודה $2")
        .replace("%", " אחוז").replace("₪", " שקלים").replace("$", " דולר ").replace("€", " אירו ")
        .replace(token) { m ->
            val d = m.value.replace(",", "")
            // long numbers and leading zeros (phones, codes) are read digit by digit
            if (d.length > 6 || (d.length > 1 && d[0] == '0')) d.map { ones[it - '0'] }.joinToString(" ")
            else words(d.toInt())
        }
        .replace(Regex("  +"), " ").trim()

    fun words(n: Int): String {
        if (n <= 10) return ones[n]
        val parts = ArrayList<String>()
        val k = n / 1000
        if (k > 0) parts += if (k <= 10) thousands[k - 1] else words(k) + " אלף"
        val h = n % 1000 / 100
        if (h > 0) parts += when (h) { 1 -> "מאה"; 2 -> "מאתיים"; else -> ones[h] + " מאות" }
        val r = n % 100
        when {
            r == 0 -> {}
            r <= 10 -> parts += ones[r]
            r < 20 -> parts += teens[r - 11]
            else -> { parts += tens[r / 10 - 2]; if (r % 10 > 0) parts += ones[r % 10] }
        }
        if (parts.size > 1) parts[parts.size - 1] = "ו" + parts.last()
        return parts.joinToString(" ")
    }
}
