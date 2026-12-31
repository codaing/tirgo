package app.tirgo.engine

fun main() {
    val cases = listOf(
        Triple(null, "en", "en"), Triple(null, "he", "he"), Triple(null, "iw", "he"),
        Triple(null, "ja", "en"), Triple(null, "ar", "en"), Triple(null, "fr", "en"),
        Triple("he", "en", "he"), Triple("en", "he", "en"), Triple("bad", "en", "en"),
        Triple(null, "", "en")
    )
    cases.forEach { (saved, system, expected) ->
        check(resolveUiLanguage(saved, system) == expected) { "$saved / $system -> $expected" }
    }
    println("Passed ${cases.size} locale cases")
}
