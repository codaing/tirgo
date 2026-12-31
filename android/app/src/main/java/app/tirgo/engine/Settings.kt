package app.tirgo.engine

import android.content.Context
import android.content.res.Resources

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
    /** Auto respects memory estimates; force explicitly opts in to experimental Q4. */
    var qualityMode: String
        get() = p.getString("quality_mode", null) ?: if (p.getBoolean("quality_auto", true)) "auto" else "fast"
        set(v) = p.edit().putString("quality_mode", v).apply()
    /** Persist a crash-loop guard before starting a potentially memory-heavy native load. */
    fun beginQualityLoad() { p.edit().putBoolean("quality_loading", true).commit() }
    fun finishQualityLoad() { p.edit().remove("quality_loading").commit() }
    fun recoverInterruptedQualityLoad(): Boolean {
        if (!p.getBoolean("quality_loading", false)) return false
        p.edit().remove("quality_loading").putString("quality_mode", "fast").commit()
        return true
    }
    /** The saved app language, or the supported system language when unset. */
    var ui: String
        get() = resolveUiLanguage(p.getString("ui", null), Resources.getSystem().configuration.locales[0].language)
        set(v) = p.edit().putString("ui", v).apply()
}
