package ai.androidclaw.runtime.providers

import android.content.Context
import android.os.Environment
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class LocalModelManager(
    private val context: Context,
    private val eventLogRepository: ai.androidclaw.data.repository.EventLogRepository? = null
) {
    companion object {
        const val MODEL_URL = "https://huggingface.co/mradermacher/MAI-UI-2B-GGUF/resolve/main/MAI-UI-2B.Q4_K_M.gguf"
        const val MMPROJ_URL = "https://huggingface.co/mradermacher/MAI-UI-2B-GGUF/resolve/main/MAI-UI-2B.mmproj-f16.gguf"

        const val MODEL_FILE_NAME = "MAI-UI-2B.Q4_K_M.gguf"
        const val MMPROJ_FILE_NAME = "MAI-UI-2B.mmproj-f16.gguf"

        // Size constants for exact progress calculations
        const val MODEL_SIZE = 1107410400L
        const val MMPROJ_SIZE = 819394848L
        const val TOTAL_SIZE = MODEL_SIZE + MMPROJ_SIZE
    }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var currentDownloadJob: Job? = null

    private val okHttpClient = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var isDownloadingInternal = false

    private val _downloadProgress = MutableStateFlow<DownloadProgress>(
        DownloadProgress(DownloadStatus.Pending, 0f, 0, TOTAL_SIZE)
    )
    val downloadProgress: StateFlow<DownloadProgress> = _downloadProgress.asStateFlow()

    val modelFile: File
        get() {
            val publicFile = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), MODEL_FILE_NAME)
            if (publicFile.exists() && publicFile.canRead() && publicFile.length() >= MODEL_SIZE - 1000 * 1024) {
                return publicFile
            }
            return File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), MODEL_FILE_NAME)
        }

    val mmprojFile: File
        get() {
            val publicFile = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), MMPROJ_FILE_NAME)
            if (publicFile.exists() && publicFile.canRead() && publicFile.length() >= MMPROJ_SIZE - 1000 * 1024) {
                return publicFile
            }
            return File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), MMPROJ_FILE_NAME)
        }

    private fun getTargetFileForDownload(fileName: String): File {
        val publicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val publicFile = File(publicDir, fileName)
        try {
            if (!publicDir.exists()) {
                publicDir.mkdirs()
            }
            val testFile = File(publicDir, ".claw_test")
            testFile.createNewFile()
            if (testFile.exists()) {
                testFile.delete()
                return publicFile
            }
        } catch (e: Exception) {
            // Fallback to app private directory
        }
        return File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), fileName)
    }

    fun isDownloaded(): Boolean {
        val mFile = modelFile
        val pFile = mmprojFile
        return mFile.exists() && mFile.length() >= MODEL_SIZE - 1000 * 1024 &&
               pFile.exists() && pFile.length() >= MMPROJ_SIZE - 1000 * 1024
    }

    fun isDownloading(): Boolean {
        return isDownloadingInternal
    }

    fun deleteModel() {
        isDownloadingInternal = false
        currentDownloadJob?.cancel()
        currentDownloadJob = null
        _downloadProgress.value = DownloadProgress(DownloadStatus.Pending, 0f, 0, TOTAL_SIZE)

        // Delete public files
        val publicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val publicModel = File(publicDir, MODEL_FILE_NAME)
        val publicMmproj = File(publicDir, MMPROJ_FILE_NAME)
        if (publicModel.exists()) publicModel.delete()
        if (publicMmproj.exists()) publicMmproj.delete()

        // Delete private files
        val privateModel = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), MODEL_FILE_NAME)
        val privateMmproj = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), MMPROJ_FILE_NAME)
        if (privateModel.exists()) privateModel.delete()
        if (privateMmproj.exists()) privateMmproj.delete()
    }

    fun downloadModel(): Flow<DownloadProgress> {
        if (!isDownloadingInternal) {
            isDownloadingInternal = true
            currentDownloadJob = scope.launch {
                runDownload()
            }
        }
        return downloadProgress
    }

    private suspend fun runDownload() {
        _downloadProgress.value = DownloadProgress(DownloadStatus.Downloading, 0f, 0, TOTAL_SIZE)
        eventLogRepository?.log(
            category = ai.androidclaw.data.model.EventCategory.System,
            level = ai.androidclaw.data.model.EventLevel.Info,
            message = "Starting local model and projector download using application-scope HTTP client.",
            details = "Total size is ~2.27 GB"
        )

        var modelBytesDownloaded = 0L
        var mmprojBytesDownloaded = 0L

        try {
            val modelTargetFile = getTargetFileForDownload(MODEL_FILE_NAME)
            val mmprojTargetFile = getTargetFileForDownload(MMPROJ_FILE_NAME)

            // Guarantee parent directories exist
            try {
                modelTargetFile.parentFile?.mkdirs()
                mmprojTargetFile.parentFile?.mkdirs()
            } catch (e: Exception) {
                // Ignore, handled during download fallback
            }

            // 1. Download model file
            if (!modelFile.exists() || modelFile.length() < 100 * 1024 * 1024) {
                eventLogRepository?.log(
                    category = ai.androidclaw.data.model.EventCategory.System,
                    level = ai.androidclaw.data.model.EventLevel.Info,
                    message = "Downloading model weights: $MODEL_URL"
                )
                val finalFile = downloadFile(MODEL_URL, modelTargetFile, MODEL_FILE_NAME) { progress ->
                    modelBytesDownloaded = progress
                    val totalDownloaded = modelBytesDownloaded + mmprojBytesDownloaded
                    val percent = (totalDownloaded * 100f / TOTAL_SIZE)
                    _downloadProgress.value = DownloadProgress(DownloadStatus.Downloading, percent, totalDownloaded, TOTAL_SIZE)
                }
                eventLogRepository?.log(
                    category = ai.androidclaw.data.model.EventCategory.System,
                    level = ai.androidclaw.data.model.EventLevel.Info,
                    message = "Saved model weights to: ${finalFile.absolutePath}"
                )
            } else {
                modelBytesDownloaded = MODEL_SIZE
            }

            // 2. Download mmproj file
            if (!mmprojFile.exists() || mmprojFile.length() < 100 * 1024 * 1024) {
                eventLogRepository?.log(
                    category = ai.androidclaw.data.model.EventCategory.System,
                    level = ai.androidclaw.data.model.EventLevel.Info,
                    message = "Downloading vision projector weights: $MMPROJ_URL"
                )
                val finalFile = downloadFile(MMPROJ_URL, mmprojTargetFile, MMPROJ_FILE_NAME) { progress ->
                    mmprojBytesDownloaded = progress
                    val totalDownloaded = modelBytesDownloaded + mmprojBytesDownloaded
                    val percent = (totalDownloaded * 100f / TOTAL_SIZE)
                    _downloadProgress.value = DownloadProgress(DownloadStatus.Downloading, percent, totalDownloaded, TOTAL_SIZE)
                }
                eventLogRepository?.log(
                    category = ai.androidclaw.data.model.EventCategory.System,
                    level = ai.androidclaw.data.model.EventLevel.Info,
                    message = "Saved vision projector weights to: ${finalFile.absolutePath}"
                )
            } else {
                mmprojBytesDownloaded = MMPROJ_SIZE
            }

            isDownloadingInternal = false
            eventLogRepository?.log(
                category = ai.androidclaw.data.model.EventCategory.System,
                level = ai.androidclaw.data.model.EventLevel.Info,
                message = "On-device model and vision projector downloaded successfully."
            )
            _downloadProgress.value = DownloadProgress(DownloadStatus.Finished, 100f, TOTAL_SIZE, TOTAL_SIZE)

        } catch (e: Exception) {
            isDownloadingInternal = false
            eventLogRepository?.log(
                category = ai.androidclaw.data.model.EventCategory.System,
                level = ai.androidclaw.data.model.EventLevel.Error,
                message = "Local model download failed: ${e.localizedMessage}",
                details = e.stackTraceToString()
            )
            _downloadProgress.value = DownloadProgress(DownloadStatus.Failed, 0f, 0, TOTAL_SIZE)
        }
    }

    private suspend fun downloadFile(
        url: String,
        preferredDestination: File,
        fileName: String,
        onProgress: suspend (Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
            .build()

        var destination = preferredDestination
        var tempFile = File(destination.absolutePath + ".tmp")

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Failed to download file from $url: HTTP ${response.code}")
            val body = response.body ?: throw IOException("Response body from $url is empty")
            
            var outputStream: java.io.FileOutputStream? = null
            try {
                tempFile.parentFile?.mkdirs()
                outputStream = java.io.FileOutputStream(tempFile)
            } catch (e: Exception) {
                // If it fails with permission denied / EACCES, fallback to app private directory
                android.util.Log.w("LocalModelManager", "Failed to write to public file $tempFile: ${e.message}. Falling back to private app storage.")
                destination = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), fileName)
                tempFile = File(destination.absolutePath + ".tmp")
                tempFile.parentFile?.mkdirs()
                outputStream = java.io.FileOutputStream(tempFile)
            }

            outputStream.use { out ->
                body.byteStream().use { inputStream ->
                    val buffer = ByteArray(64 * 1024)
                    var bytesRead: Int
                    var totalBytesRead = 0L
                    var lastUpdate = 0L
                    
                    while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                        out.write(buffer, 0, bytesRead)
                        totalBytesRead += bytesRead
                        
                        val now = System.currentTimeMillis()
                        if (now - lastUpdate > 200) {
                            onProgress(totalBytesRead)
                            lastUpdate = now
                        }
                    }
                    onProgress(totalBytesRead) // Final update
                }
            }

            if (tempFile.exists() && tempFile.length() > 100 * 1024 * 1024) {
                try {
                    if (destination.exists()) {
                        destination.delete()
                    }
                } catch (e: Exception) {
                    // Ignore and let renameTo handle it
                }
                if (!tempFile.renameTo(destination)) {
                    // Fallback to app private directory if renaming fails (e.g. EACCES on existing public file)
                    android.util.Log.w("LocalModelManager", "Failed to rename public temporary file $tempFile to $destination. Falling back to private storage copy.")
                    val privateDest = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), fileName)
                    val privateTemp = File(privateDest.absolutePath + ".tmp")
                    try {
                        privateTemp.parentFile?.mkdirs()
                        tempFile.inputStream().use { input ->
                            privateTemp.outputStream().use { output ->
                                input.copyTo(output)
                            }
                        }
                        tempFile.delete()
                        if (privateDest.exists()) {
                            privateDest.delete()
                        }
                        if (!privateTemp.renameTo(privateDest)) {
                            throw IOException("Failed to rename temporary private file to ${privateDest.name}")
                        }
                        destination = privateDest
                    } catch (ex: Exception) {
                        throw IOException("Failed renaming fallback copy to private storage: ${ex.message}", ex)
                    }
                }
            } else {
                throw IOException("Downloaded file ${tempFile.name} is invalid or incomplete")
            }
        }
        return@withContext destination
    }
}

enum class DownloadStatus {
    Pending,
    Downloading,
    Paused,
    Finished,
    Failed
}

data class DownloadProgress(
    val status: DownloadStatus,
    val percent: Float,
    val bytesDownloaded: Long,
    val totalBytes: Long
)
