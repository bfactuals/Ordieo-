package com.example.data.offline

object TinyAsrNative {
    @Volatile
    var isAvailable: Boolean = false
        private set

    @Volatile
    var loadError: String? = null
        private set

    init {
        try {
            System.loadLibrary("tinyasr_jni")
            isAvailable = true
        } catch (t: Throwable) {
            isAvailable = false
            loadError = t.message ?: "Native TinyASR library not bundled in this build"
        }
    }

    external fun nativeVersion(): Int
    external fun nativeLoadModel(asrPath: String, vadPath: String, paraPath: String?): Long
    external fun nativeFreeModel(handle: Long)
    external fun nativeTranscribeFile(
        handle: Long,
        pcmSamples: FloatArray,
        langCode: String,
        beam: Int
    ): String
    external fun nativeDetectLanguage(
        lidPath: String,
        vadPath: String?,
        pcmSamples: FloatArray,
        candidatesCsv: String
    ): String
}
