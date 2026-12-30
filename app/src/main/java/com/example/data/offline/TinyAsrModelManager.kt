package com.example.data.offline

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

enum class TinyAsrPackId(
    val id: String,
    val title: String,
    val subtitle: String,
    val remoteFile: String,
    val localFileName: String,
    val approxSizeMb: Float,
    val languages: List<String>,
    val isHelper: Boolean = false
) {
    VAD(
        id = "vad",
        title = "Speech Detector (VAD)",
        subtitle = "Required helper for offline transcription",
        remoteFile = "silero_vad.onnx.gz",
        localFileName = "silero_vad.onnx",
        approxSizeMb = 1.9f,
        languages = emptyList(),
        isHelper = true
    ),
    HI_MR_UR(
        id = "hi_mr_ur",
        title = "Hindi · Marathi · Urdu",
        subtitle = "Also used for offline Hinglish (Hindi locked to Devanagari)",
        remoteFile = "hi-mr-ur.tzf.gz",
        localFileName = "hi-mr-ur.tzf",
        approxSizeMb = 30.4f,
        languages = listOf("hi", "mr", "ur")
    ),
    EN_ES_IT_PT(
        id = "en_es_it_pt",
        title = "English (+ es, it, pt)",
        subtitle = "English transcription & European languages",
        remoteFile = "en-es-it-pt.tzf.gz",
        localFileName = "en-es-it-pt.tzf",
        approxSizeMb = 30.7f,
        languages = listOf("en", "es", "it", "pt")
    ),
    TINYLID(
        id = "tinylid",
        title = "Auto Language Detect",
        subtitle = "Optional helper to detect spoken language automatically",
        remoteFile = "tinylid.bin.gz",
        localFileName = "tinylid.bin",
        approxSizeMb = 3.7f,
        languages = emptyList(),
        isHelper = true
    ),
    TINYPAR(
        id = "tinypar",
        title = "Paragraph & Line Breaks",
        subtitle = "Optional helper for cleaner subtitle formatting",
        remoteFile = "tinypar.tpar.gz",
        localFileName = "tinypar.tpar",
        approxSizeMb = 0.7f,
        languages = emptyList(),
        isHelper = true
    );

    companion object {
        private const val HF_MODELS_BASE =
            "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/"

        fun urlFor(pack: TinyAsrPackId): String = HF_MODELS_BASE + pack.remoteFile

        fun packForLanguage(langCode: String): TinyAsrPackId? = when (langCode.lowercase()) {
            "hi", "mr", "ur" -> HI_MR_UR
            "en", "es", "it", "pt" -> EN_ES_IT_PT
            else -> null
        }
    }
}

enum class OfflineLanguageOption(
    val code: String,
    val label: String,
    val subtitle: String,
    val requiredPack: TinyAsrPackId?,
    val convertToHinglishAfter: Boolean = false
) {
    HINDI(
        code = "hi",
        label = "Hindi",
        subtitle = "Devanagari only (no Urdu script) + English words",
        requiredPack = TinyAsrPackId.HI_MR_UR
    ),
    HINGLISH(
        code = "hi",
        label = "Hinglish",
        subtitle = "Hindi speech → Roman Hinglish offline (no Urdu script)",
        requiredPack = TinyAsrPackId.HI_MR_UR,
        convertToHinglishAfter = true
    ),
    ENGLISH(
        code = "en",
        label = "English",
        subtitle = "On-device English transcription",
        requiredPack = TinyAsrPackId.EN_ES_IT_PT
    ),
    MARATHI(
        code = "mr",
        label = "Marathi",
        subtitle = "Included in Hindi · Marathi · Urdu pack",
        requiredPack = TinyAsrPackId.HI_MR_UR
    ),
    URDU(
        code = "ur",
        label = "Urdu",
        subtitle = "Included in Hindi · Marathi · Urdu pack",
        requiredPack = TinyAsrPackId.HI_MR_UR
    ),
    AUTO(
        code = "auto",
        label = "Auto Detect",
        subtitle = "Uses tinylid to pick from your downloaded packs",
        requiredPack = TinyAsrPackId.TINYLID
    )
}

data class TinyAsrPackState(
    val pack: TinyAsrPackId,
    val isInstalled: Boolean = false,
    val installedSizeBytes: Long = 0L,
    val isDownloading: Boolean = false,
    val progress: Float = 0f,
    val error: String? = null
)

class TinyAsrModelManager(context: Context) {

    private val modelsDir: File = File(context.applicationContext.filesDir, "tinyasr").apply {
        if (!exists()) mkdirs()
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val activeCalls = ConcurrentHashMap<TinyAsrPackId, Call>()

    private val _packStates = MutableStateFlow<List<TinyAsrPackState>>(emptyList())
    val packStates: StateFlow<List<TinyAsrPackState>> = _packStates.asStateFlow()

    init {
        refreshStates()
    }

    fun getFile(pack: TinyAsrPackId): File = File(modelsDir, pack.localFileName)

    fun isInstalled(pack: TinyAsrPackId): Boolean {
        val f = getFile(pack)
        return f.exists() && f.length() > 1024L
    }

    fun totalInstalledBytes(): Long = TinyAsrPackId.entries.sumOf { pack ->
        val f = getFile(pack)
        if (f.exists()) f.length() else 0L
    }

    fun downloadedLanguageCodes(): List<String> = TinyAsrPackId.entries
        .filter { !it.isHelper && isInstalled(it) }
        .flatMap { it.languages }
        .distinct()

    fun refreshStates() {
        val currentMap = _packStates.value.associateBy { it.pack }
        _packStates.value = TinyAsrPackId.entries.map { pack ->
            val file = getFile(pack)
            val installed = file.exists() && file.length() > 1024L
            val prev = currentMap[pack]
            TinyAsrPackState(
                pack = pack,
                isInstalled = installed,
                installedSizeBytes = if (installed) file.length() else 0L,
                isDownloading = prev?.isDownloading ?: false,
                progress = if (installed) 1f else (prev?.progress ?: 0f),
                error = prev?.error
            )
        }
    }

    suspend fun downloadPack(pack: TinyAsrPackId): Result<File> = withContext(Dispatchers.IO) {
        // Automatically ensure required VAD helper is downloaded before any language pack
        if (!pack.isHelper && !isInstalled(TinyAsrPackId.VAD)) {
            val vadResult = downloadSingleFile(TinyAsrPackId.VAD)
            if (vadResult.isFailure) {
                return@withContext vadResult
            }
        }
        downloadSingleFile(pack)
    }

    private suspend fun downloadSingleFile(pack: TinyAsrPackId): Result<File> = withContext(Dispatchers.IO) {
        if (activeCalls.containsKey(pack)) {
            return@withContext Result.failure(IllegalStateException("${pack.title} is already downloading"))
        }

        val target = getFile(pack)
        val tmp = File(modelsDir, "${pack.localFileName}.tmp")
        if (tmp.exists()) tmp.delete()

        updatePack(pack) { it.copy(isDownloading = true, progress = 0f, error = null) }

        val request = Request.Builder()
            .url(TinyAsrPackId.urlFor(pack))
            .build()

        val call = client.newCall(request)
        activeCalls[pack] = call

        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Download failed (HTTP ${resp.code})")
                }
                val body = resp.body ?: throw IllegalStateException("Empty download response")
                val expectedBytes = body.contentLength()
                    .takeIf { it > 0L }
                    ?: (pack.approxSizeMb * 1024f * 1024f).toLong()

                val rawIn = body.byteStream()
                val countingIn = object : java.io.FilterInputStream(rawIn) {
                    var bytesRead: Long = 0L
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        val n = super.read(b, off, len)
                        if (n > 0) bytesRead += n
                        return n
                    }
                }

                var lastReport = 0L
                GZIPInputStream(BufferedInputStream(countingIn, 32 * 1024)).use { gzIn ->
                    FileOutputStream(tmp).use { out ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val read = gzIn.read(buf)
                            if (read == -1) break
                            out.write(buf, 0, read)
                            val now = System.currentTimeMillis()
                            if (now - lastReport > 120L) {
                                lastReport = now
                                val p = (countingIn.bytesRead.toFloat() / expectedBytes.toFloat())
                                    .coerceIn(0f, 0.99f)
                                updatePack(pack) { it.copy(progress = p) }
                            }
                        }
                        out.flush()
                    }
                }

                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
            }

            updatePack(pack) {
                it.copy(
                    isInstalled = true,
                    installedSizeBytes = target.length(),
                    isDownloading = false,
                    progress = 1f,
                    error = null
                )
            }
            Result.success(target)
        } catch (e: CancellationException) {
            tmp.delete()
            updatePack(pack) { it.copy(isDownloading = false, progress = 0f, error = null) }
            throw e
        } catch (e: Exception) {
            tmp.delete()
            val msg = if (call.isCanceled()) "Download cancelled" else (e.message ?: "Download failed")
            updatePack(pack) {
                it.copy(
                    isDownloading = false,
                    progress = 0f,
                    error = if (call.isCanceled()) null else msg
                )
            }
            Result.failure(Exception(msg, e))
        } finally {
            activeCalls.remove(pack)
        }
    }

    fun cancelDownload(pack: TinyAsrPackId) {
        activeCalls[pack]?.cancel()
    }

    fun deletePack(pack: TinyAsrPackId): Boolean {
        cancelDownload(pack)
        val f = getFile(pack)
        val deleted = if (f.exists()) f.delete() else true
        refreshStates()
        return deleted
    }

    private fun updatePack(pack: TinyAsrPackId, transform: (TinyAsrPackState) -> TinyAsrPackState) {
        _packStates.update { list ->
            list.map { if (it.pack == pack) transform(it) else it }
        }
    }
}
