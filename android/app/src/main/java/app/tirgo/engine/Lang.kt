package app.tirgo.engine

import java.io.Serializable
import java.util.Locale

/** The two voices; a language neither has is shown on the screen only. */
enum class Voice { Blue, Supertonic }

/** [asr] is the recognizer file that has the language. The files are named after their languages. */
data class Lang(val code: String, val asr: String, val voice: Voice?) : Serializable {
    /** Its name in the language of [locale], and in its own. */
    fun name(locale: Locale): String = Locale.forLanguageTag(code).getDisplayLanguage(locale)
    val ownName: String get() = name(Locale.forLanguageTag(code))

    companion object {
        private val blue = "he en es it de ru".split(' ').toSet()
        private val supertonic = "ar bg cs da el et fi fr hi hr hu id ja ko lt lv nl pl pt ro sk sl sv tr uk vi".split(' ').toSet()
        /** The first file with a language is the one used. Same list as scripts/make-manifest.py. */
        val all: List<Lang> = ("he en-es-it-pt en-ru-uk fr-de ar am be bg-sr-hr-bs-sl-mk bn el en-km fa gu-bn-pa-si-or-as hi-mr-ur hu-fi-et id-ms ja " +
            "ka-hy kk-ky ko ku lt-lv mn my nl-sv-no-da-is-af pl-cs-sk ro-sq ta-te-kn-ml tg th-lo tk tr-az tt-ba uz vi yue zh").split(' ')
            .flatMap { file -> file.split('-').map { Lang(it, file, if (it in blue) Voice.Blue else if (it in supertonic) Voice.Supertonic else null) } }
            .distinctBy { it.code }
        fun of(code: String?) = all.firstOrNull { it.code == code }
        val Hebrew = of("he")!!
        val English = of("en")!!
    }
}
