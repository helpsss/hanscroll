package com.example.audio

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class NeuralVoicePack(
    val id: String,
    val displayName: String,
    val voiceProfile: String,
    val sizeLabel: String,
    val downloadUrl: String,
    val onnxFileName: String
)

sealed interface PackDownloadState {
    data object NotInstalled : PackDownloadState
    data class Downloading(val progress: Float, val downloadedMb: Float, val totalMb: Float) : PackDownloadState
    data object Extracting : PackDownloadState
    data object Installed : PackDownloadState
    data class Error(val message: String) : PackDownloadState
}

/**
 * Manages optional lightweight quantized INT8 Mandarin neural voice packs (Sherpa-ONNX Piper VITS).
 * Downloads and extracts strictly non-executable model weight/lexicon data files into app-private storage.
 */
class NeuralTtsPackManager(context: Context) {

    private val appContext = context.applicationContext
    private val packsRoot = File(appContext.filesDir, "tts_packs")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = mutableMapOf<String, Job>()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    val availablePacks: List<NeuralVoicePack> = listOf(
        NeuralVoicePack(
            id = "xiao_ya_int8",
            displayName = "Xiao Ya (小雅)",
            voiceProfile = "Warm Mandarin Female · Neural VITS INT8",
            sizeLabel = "13.4 MB",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-zh_CN-xiao_ya-medium-int8.tar.bz2",
            onnxFileName = "zh_CN-xiao_ya-medium.onnx"
        ),
        NeuralVoicePack(
            id = "chaowen_int8",
            displayName = "Chaowen (超文)",
            voiceProfile = "Clear Mandarin Male · Neural VITS INT8",
            sizeLabel = "13.4 MB",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-zh_CN-chaowen-medium-int8.tar.bz2",
            onnxFileName = "zh_CN-chaowen-medium.onnx"
        )
    )

    private val _packStates = MutableStateFlow<Map<String, PackDownloadState>>(
        availablePacks.associate { pack ->
            pack.id to if (isPackInstalled(pack.id)) PackDownloadState.Installed else PackDownloadState.NotInstalled
        }
    )
    val packStates: StateFlow<Map<String, PackDownloadState>> = _packStates.asStateFlow()

    fun packDirectory(packId: String): File = File(packsRoot, packId)

    fun getPack(packId: String): NeuralVoicePack? = availablePacks.firstOrNull { it.id == packId }

    fun isPackInstalled(packId: String): Boolean {
        val pack = getPack(packId) ?: return false
        val dir = packDirectory(packId)
        if (!dir.isDirectory) return false
        val onnx = File(dir, pack.onnxFileName)
        val tokens = File(dir, "tokens.txt")
        val lexicon = File(dir, "lexicon.txt")
        return onnx.isFile && onnx.length() > 1_000_000L && tokens.isFile && lexicon.isFile
    }

    fun getInstalledPackOrNull(preferredPackId: String): NeuralVoicePack? {
        if (isPackInstalled(preferredPackId)) return getPack(preferredPackId)
        return availablePacks.firstOrNull { isPackInstalled(it.id) }
    }

    fun startDownload(packId: String, onInstalled: (() -> Unit)? = null) {
        val pack = getPack(packId) ?: return
        if (isPackInstalled(packId)) {
            setState(packId, PackDownloadState.Installed)
            onInstalled?.invoke()
            return
        }
        if (activeJobs[packId]?.isActive == true) return

        val job = scope.launch {
            val archiveFile = File(appContext.cacheDir, "${pack.id}.tar.bz2.tmp")
            val tempExtractDir = File(packsRoot, "${pack.id}_tmp")
            try {
                packsRoot.mkdirs()
                setState(packId, PackDownloadState.Downloading(0f, 0f, 13.4f))

                val request = Request.Builder()
                    .url(pack.downloadUrl)
                    .header("User-Agent", "CetingReader/1.0")
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("Download failed (HTTP ${response.code})")
                    }
                    val body = response.body ?: throw IllegalStateException("Empty response body")
                    val totalBytes = body.contentLength().coerceAtLeast(1L)
                    val totalMb = totalBytes / (1024f * 1024f)

                    body.byteStream().use { input ->
                        FileOutputStream(archiveFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            var downloaded = 0L
                            var lastEmitBytes = 0L
                            while (isActive) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                if (downloaded - lastEmitBytes >= 128 * 1024L || downloaded >= totalBytes) {
                                    lastEmitBytes = downloaded
                                    val progress = (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                    setState(
                                        packId,
                                        PackDownloadState.Downloading(
                                            progress = progress,
                                            downloadedMb = downloaded / (1024f * 1024f),
                                            totalMb = totalMb
                                        )
                                    )
                                }
                            }
                            if (!isActive) throw CancellationException("Cancelled")
                        }
                    }
                }

                setState(packId, PackDownloadState.Extracting)
                if (tempExtractDir.exists()) tempExtractDir.deleteRecursively()
                tempExtractDir.mkdirs()

                extractSafeDataFiles(archiveFile, tempExtractDir)

                val targetDir = packDirectory(packId)
                if (targetDir.exists()) targetDir.deleteRecursively()
                if (!tempExtractDir.renameTo(targetDir)) {
                    tempExtractDir.copyRecursively(targetDir, overwrite = true)
                    tempExtractDir.deleteRecursively()
                }

                if (isPackInstalled(packId)) {
                    setState(packId, PackDownloadState.Installed)
                    onInstalled?.invoke()
                } else {
                    targetDir.deleteRecursively()
                    setState(packId, PackDownloadState.Error("Voice pack files were incomplete."))
                }
            } catch (_: CancellationException) {
                setState(packId, PackDownloadState.NotInstalled)
            } catch (e: Exception) {
                setState(packId, PackDownloadState.Error(e.message ?: "Download error. Check connection."))
            } finally {
                archiveFile.delete()
                if (tempExtractDir.exists()) tempExtractDir.deleteRecursively()
                activeJobs.remove(packId)
            }
        }
        activeJobs[packId] = job
    }

    fun cancelDownload(packId: String) {
        activeJobs.remove(packId)?.cancel()
        setState(
            packId,
            if (isPackInstalled(packId)) PackDownloadState.Installed else PackDownloadState.NotInstalled
        )
    }

    fun deletePack(packId: String) {
        activeJobs.remove(packId)?.cancel()
        val dir = packDirectory(packId)
        if (dir.exists()) dir.deleteRecursively()
        setState(packId, PackDownloadState.NotInstalled)
    }

    /**
     * Extracts strictly allowlisted pure data model files (`.onnx`, `.txt`, `.fst`, `.json`)
     * flattened into `destDir` with path-traversal protection. Never writes executable code.
     */
    private fun extractSafeDataFiles(archiveFile: File, destDir: File) {
        val allowedExtensions = setOf("onnx", "txt", "fst", "json")
        FileInputStream(archiveFile).use { fis ->
            BufferedInputStream(fis, 32 * 1024).use { bis ->
                BZip2CompressorInputStream(bis).use { bzIn ->
                    TarArchiveInputStream(bzIn).use { tarIn ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val entry = tarIn.nextEntry ?: break
                            if (entry.isDirectory) continue
                            val fileName = entry.name.substringAfterLast('/')
                            if (fileName.isBlank() || fileName.contains("..")) continue
                            val ext = fileName.substringAfterLast('.', "").lowercase()
                            if (ext !in allowedExtensions) continue

                            val outFile = File(destDir, fileName)
                            FileOutputStream(outFile).use { fos ->
                                while (true) {
                                    val count = tarIn.read(buffer)
                                    if (count < 0) break
                                    fos.write(buffer, 0, count)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun setState(packId: String, state: PackDownloadState) {
        _packStates.update { current -> current + (packId to state) }
    }
}
