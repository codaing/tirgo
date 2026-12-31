package app.tirgo.engine

/** libtirgo.so (native/src/lib.rs). Handles must not be used from two threads at once. */
object Native {
    init { System.loadLibrary("tirgo") }

    external fun pinBigCores(): Int
    external fun pinTranslationCores(): Int
    external fun asrLoad(model: String, vad: String, threads: Int): Long
    external fun asrFree(models: Long)
    external fun asrOpen(models: Long, lang: String, beam: Int): Long
    external fun asrPush(asr: Long, pcm: FloatArray, n: Int): String
    /** Also frees the session. */
    external fun asrFinish(asr: Long): String
    external fun mtCore(path: String): Long
    external fun mtLoad(core: Long, dir: String, src: String, dst: String, threads: Int): Long
    external fun mtFree(translator: Long)
    /** "<whole translation>\n<part to say now>" of a sentence that is still being said; see native/src/live.rs. */
    external fun mtLive(tr: Long, text: String, fresh: Boolean, done: Boolean, ctrl: Int): String
    external fun mtTranslate(translator: Long, text: String, beam: Int, ctrl: Int): String
    external fun g2pLoad(dir: String): Long
    external fun g2p(g2p: Long, text: String, lang: String): String
}
