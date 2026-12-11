package app.lekha

/** The language model that runs on the phone (llama.cpp), loaded once per job. */
class LlamaEngine private constructor(private var handle: Long) : AutoCloseable {
    /** The reply, or null if it was cancelled or failed. */
    fun generate(prompt: String, maxNew: Int): String? =
        nativeGenerate(handle, prompt.toByteArray(), maxNew)?.toString(Charsets.UTF_8)

    fun tokens(text: String): Int = nativeTokens(handle, text.toByteArray())

    fun cancel() {
        if (handle != 0L) nativeCancel(handle)
    }

    /** Why the last call failed, in a few words. No transcript text is ever in it. */
    fun error(): String = nativeError()

    override fun close() {
        if (handle != 0L) nativeFree(handle)
        handle = 0
    }

    companion object {
        init {
            System.loadLibrary("lekha_llm")
        }

        /** Null if the file cannot be read or does not fit in memory; see [lastError]. */
        fun load(path: String, threads: Int, context: Int): LlamaEngine? {
            val handle = nativeLoad(path, threads, context)
            return if (handle == 0L) null else LlamaEngine(handle)
        }

        fun lastError(): String = nativeError()

        @JvmStatic
        private external fun nativeLoad(path: String, threads: Int, context: Int): Long

        @JvmStatic
        private external fun nativeGenerate(handle: Long, prompt: ByteArray, maxNew: Int): ByteArray?

        @JvmStatic
        private external fun nativeTokens(handle: Long, text: ByteArray): Int

        @JvmStatic
        private external fun nativeCancel(handle: Long)

        @JvmStatic
        private external fun nativeFree(handle: Long)

        @JvmStatic
        private external fun nativeError(): String
    }
}
