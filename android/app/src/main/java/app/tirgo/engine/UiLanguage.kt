package app.tirgo.engine

/** Only Hebrew and English resources are available. Other system languages use English. */
internal fun resolveUiLanguage(saved: String?, systemLanguage: String): String =
    when (saved) {
        "en", "he" -> saved
        else -> if (systemLanguage == "he" || systemLanguage == "iw") "he" else "en"
    }
