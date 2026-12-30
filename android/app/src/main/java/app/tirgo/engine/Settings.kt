package app.tirgo.engine

import android.content.Context

/** What BlueTTS speaks and tinyasr hears; [asr] is the recognizer file that has the language. */
enum class Lang(val code: String, val asr: String) {
    Hebrew("he", "he"), English("en", "en-es-it-pt"), Spanish("es", "en-es-it-pt"),
    Italian("it", "en-es-it-pt"), German("de", "fr-de"), Russian("ru", "en-ru-uk");
    companion object { fun of(code: String?) = entries.firstOrNull { it.code == code } }
}

/** [mine] is spoken by the phone's owner while holding the button, [theirs] by the other side. */
data class Pair(val mine: Lang, val theirs: Lang)

class Settings(context: Context) {
    private val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    var pair: Pair
        get() = Pair(Lang.of(p.getString("mine", null)) ?: Lang.Hebrew, Lang.of(p.getString("theirs", null)) ?: Lang.English)
            .let { if (it.mine == it.theirs) Pair(Lang.Hebrew, Lang.English) else it }
        set(v) = p.edit().putString("mine", v.mine.code).putString("theirs", v.theirs.code).apply()
    /** False until the languages were chosen on the first launch. */
    var welcomed: Boolean
        get() = p.getBoolean("welcomed", false)
        set(v) = p.edit().putBoolean("welcomed", v).apply()
    var voice: String
        get() = p.getString("voice", null) ?: "noa"
        set(v) = p.edit().putString("voice", v).apply()
    /** What the other side says is heard in the headphones while they are still speaking, not after each sentence. */
    var liveHear: Boolean
        get() = p.getBoolean("live_hear", true)
        set(v) = p.edit().putBoolean("live_hear", v).apply()
    /** What the owner says is played while the button is still held, not after it is released. */
    var liveTalk: Boolean
        get() = p.getBoolean("live_talk", false)
        set(v) = p.edit().putBoolean("live_talk", v).apply()
    /** The app's own language, whatever the phone's: "he" or "en". */
    var ui: String
        get() = p.getString("ui", null) ?: "he"
        set(v) = p.edit().putString("ui", v).apply()
}
