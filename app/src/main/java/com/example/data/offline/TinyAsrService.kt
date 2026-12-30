package com.example.data.offline

import com.example.data.model.TranscriptSegment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File

class TinyAsrService(private val modelManager: TinyAsrModelManager) {

    private val mutex = Mutex()
    private var cachedHandle: Long = 0L
    private var cachedKey: String = ""

    suspend fun transcribeFile(
        audioFile: File,
        option: OfflineLanguageOption,
        durationMs: Long,
        onStatus: ((String) -> Unit)? = null
    ): List<TranscriptSegment> = withContext(Dispatchers.IO) {
        if (!TinyAsrNative.isAvailable) {
            throw IllegalStateException(
                TinyAsrNative.loadError ?: "On-device TinyASR library is not available in this build."
            )
        }

        val vadFile = modelManager.getFile(TinyAsrPackId.VAD)
        if (!modelManager.isInstalled(TinyAsrPackId.VAD)) {
            throw IllegalStateException("Download the Speech Detector (VAD) helper first in Offline Models.")
        }

        onStatus?.invoke("Decoding audio for on-device recognition...")
        val pcm = PcmAudioDecoder.decodeTo16kMonoFloat(audioFile)

        val resolvedLang = if (option == OfflineLanguageOption.AUTO) {
            val lidFile = modelManager.getFile(TinyAsrPackId.TINYLID)
            if (!modelManager.isInstalled(TinyAsrPackId.TINYLID)) {
                throw IllegalStateException("Download Auto Language Detect (tinylid) or pick a language directly.")
            }
            val candidates = modelManager.downloadedLanguageCodes()
            if (candidates.isEmpty()) {
                throw IllegalStateException("Download at least one language pack first.")
            }
            onStatus?.invoke("Detecting spoken language...")
            val detected = TinyAsrNative.nativeDetectLanguage(
                lidPath = lidFile.absolutePath,
                vadPath = vadFile.absolutePath,
                pcmSamples = pcm,
                candidatesCsv = candidates.joinToString(",")
            ).trim()
            detected.ifBlank { candidates.first() }
        } else {
            option.code
        }

        val pack = TinyAsrPackId.packForLanguage(resolvedLang)
            ?: throw IllegalStateException("No offline pack downloaded for language \"$resolvedLang\".")
        if (!modelManager.isInstalled(pack)) {
            throw IllegalStateException("Please download \"${pack.title}\" first (~${pack.approxSizeMb} MiB).")
        }

        val asrFile = modelManager.getFile(pack)
        val paraFile = modelManager.getFile(TinyAsrPackId.TINYPAR)
        val paraPath = if (modelManager.isInstalled(TinyAsrPackId.TINYPAR)) paraFile.absolutePath else null

        val json = mutex.withLock {
            val key = "${asrFile.absolutePath}|${vadFile.absolutePath}|${paraPath.orEmpty()}"
            if (cachedHandle == 0L || cachedKey != key) {
                if (cachedHandle != 0L) {
                    TinyAsrNative.nativeFreeModel(cachedHandle)
                    cachedHandle = 0L
                }
                onStatus?.invoke("Loading ${pack.title} on device...")
                val handle = TinyAsrNative.nativeLoadModel(
                    asrPath = asrFile.absolutePath,
                    vadPath = vadFile.absolutePath,
                    paraPath = paraPath
                )
                if (handle == 0L) {
                    throw IllegalStateException("Failed to load offline model \"${pack.title}\".")
                }
                cachedHandle = handle
                cachedKey = key
            }

            onStatus?.invoke("Transcribing on device (${resolvedLang.uppercase()})...")
            TinyAsrNative.nativeTranscribeFile(
                handle = cachedHandle,
                pcmSamples = pcm,
                langCode = resolvedLang,
                beam = 0
            )
        }

        if (json.startsWith("ERROR:")) {
            throw IllegalStateException(json.removePrefix("ERROR:").trim())
        }

        val isHindiMode = resolvedLang.equals("hi", ignoreCase = true)
        parseSegments(json, durationMs, stripUrduScript = isHindiMode)
    }

    fun release() {
        val h = cachedHandle
        cachedHandle = 0L
        cachedKey = ""
        if (h != 0L && TinyAsrNative.isAvailable) {
            TinyAsrNative.nativeFreeModel(h)
        }
    }

    companion object {
        private val URDU_ARABIC_REGEX = Regex("[\\u0600-\\u06FF\\u0750-\\u077F\\u08A0-\\u08FF\\uFB50-\\uFDFF\\uFE70-\\uFEFF]+")
        private val MULTI_SPACE_REGEX = Regex("\\s{2,}")

        /**
         * Guarantees Hindi / Hinglish transcripts never contain stray Arabic/Urdu script tokens.
         */
        fun sanitizeHindiText(raw: String): String {
            return raw
                .replace(URDU_ARABIC_REGEX, "")
                .replace(MULTI_SPACE_REGEX, " ")
                .trim()
        }

        fun parseSegments(
            rawJson: String,
            fallbackDurationMs: Long,
            stripUrduScript: Boolean
        ): List<TranscriptSegment> {
            val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
            val out = mutableListOf<TranscriptSegment>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                var text = obj.optString("text", "").trim()
                if (stripUrduScript) {
                    text = sanitizeHindiText(text)
                }
                if (text.isEmpty()) continue
                val startMs = (obj.optDouble("start", 0.0) * 1000.0).toLong().coerceAtLeast(0L)
                val endMs = (obj.optDouble("end", (startMs + 2000L) / 1000.0) * 1000.0)
                    .toLong()
                    .coerceAtLeast(startMs + 200L)
                    .coerceAtMost(fallbackDurationMs.coerceAtLeast(startMs + 200L))
                out.add(
                    TranscriptSegment(
                        id = out.size + 1,
                        startMs = startMs,
                        endMs = endMs,
                        text = text
                    )
                )
            }
            return out
        }
    }
}
