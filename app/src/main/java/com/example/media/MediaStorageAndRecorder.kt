package com.example.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

enum class MediaKind(val label: String) {
    PHOTO("Photo"),
    VIDEO("Video"),
    AUDIO("Audio"),
    DOCUMENT("Document")
}

enum class UploadStatus(val label: String) {
    QUEUED("Queued"),
    UPLOADING("Uploading"),
    UPLOADED("Uploaded"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

enum class PermissionAccessStatus(val label: String) {
    ALLOWED("Allowed"),
    DENIED("Denied"),
    NOT_GRANTED("Not Granted")
}

fun resolvePermissionStatus(
    granted: Boolean,
    previouslyRequested: Boolean,
    shouldShowRationale: Boolean
): PermissionAccessStatus = when {
    granted -> PermissionAccessStatus.ALLOWED
    previouslyRequested || shouldShowRationale -> PermissionAccessStatus.DENIED
    else -> PermissionAccessStatus.NOT_GRANTED
}

data class CopiedMediaInfo(
    val mediaKind: MediaKind,
    val fileName: String,
    val mimeType: String,
    val localUri: String,
    val fileSizeBytes: Long,
    val durationMs: Long
)

object MediaStorageHelper {
    const val MAX_FILE_SIZE_BYTES = 250L * 1024L * 1024L // 250 MB

    fun inferMediaKind(mimeType: String?, fileName: String): MediaKind? {
        val mime = (mimeType ?: "").lowercase(Locale.ROOT)
        val lowerName = fileName.lowercase(Locale.ROOT)
        return when {
            mime.startsWith("image/") || lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") ||
                lowerName.endsWith(".png") || lowerName.endsWith(".webp") || lowerName.endsWith(".heic") -> MediaKind.PHOTO
            mime.startsWith("video/") || lowerName.endsWith(".mp4") || lowerName.endsWith(".mkv") ||
                lowerName.endsWith(".mov") || lowerName.endsWith(".webm") || lowerName.endsWith(".3gp") -> MediaKind.VIDEO
            mime.startsWith("audio/") || lowerName.endsWith(".m4a") || lowerName.endsWith(".mp3") ||
                lowerName.endsWith(".wav") || lowerName.endsWith(".aac") || lowerName.endsWith(".ogg") -> MediaKind.AUDIO
            mime == "application/pdf" || mime.startsWith("text/") ||
                mime.contains("wordprocessingml") || mime == "application/msword" ||
                lowerName.endsWith(".pdf") || lowerName.endsWith(".txt") || lowerName.endsWith(".csv") ||
                lowerName.endsWith(".doc") || lowerName.endsWith(".docx") -> MediaKind.DOCUMENT
            else -> null
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.US, "%.2f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.1f KB", kb)
            else -> "$bytes B"
        }
    }

    fun formatDuration(ms: Long): String {
        if (ms <= 0L) return ""
        val totalSec = (ms / 1000L).coerceAtLeast(1L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }

    fun createCameraCaptureUri(context: Context, kind: MediaKind): Uri {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val ext = if (kind == MediaKind.VIDEO) "mp4" else "jpg"
        val prefix = if (kind == MediaKind.VIDEO) "vid" else "img"
        val file = File(dir, "${prefix}_${System.currentTimeMillis()}.$ext")
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    suspend fun inspectAndCopyMedia(
        context: Context,
        sourceUri: Uri,
        forcedKind: MediaKind? = null
    ): Result<CopiedMediaInfo> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            var displayName: String? = null
            var declaredSize: Long = -1L

            if (sourceUri.scheme == "content") {
                resolver.query(sourceUri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) declaredSize = cursor.getLong(sizeIdx)
                    }
                }
            } else if (sourceUri.scheme == "file") {
                val f = sourceUri.path?.let { File(it) }
                if (f != null && f.exists()) {
                    displayName = f.name
                    declaredSize = f.length()
                }
            }

            if (declaredSize > MAX_FILE_SIZE_BYTES) {
                return@withContext Result.failure(
                    IllegalArgumentException("File exceeds 250 MB limit (${formatFileSize(declaredSize)}).")
                )
            }

            val rawMime = if (sourceUri.scheme == "content") resolver.getType(sourceUri) else null
            val fallbackName = "media_${System.currentTimeMillis()}"
            val cleanName = (displayName ?: sourceUri.lastPathSegment ?: fallbackName)
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .ifBlank { fallbackName }

            val kind = forcedKind ?: inferMediaKind(rawMime, cleanName)
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Unsupported file format ($cleanName). Select a photo, video, or audio file.")
                )

            val safeExt = cleanName.substringAfterLast('.', "").takeIf { it.isNotBlank() } ?: when (kind) {
                MediaKind.PHOTO -> "jpg"
                MediaKind.VIDEO -> "mp4"
                MediaKind.AUDIO -> "m4a"
                MediaKind.DOCUMENT -> "pdf"
            }

            val mimeType = rawMime ?: when (kind) {
                MediaKind.PHOTO -> "image/jpeg"
                MediaKind.VIDEO -> "video/mp4"
                MediaKind.AUDIO -> "audio/mp4"
                MediaKind.DOCUMENT -> "application/pdf"
            }

            val targetDir = File(context.filesDir, "media_uploads").apply { mkdirs() }
            val destFile = File(targetDir, "${kind.name.lowercase(Locale.ROOT)}_${System.currentTimeMillis()}.$safeExt")

            val inputStream = when (sourceUri.scheme) {
                "file" -> sourceUri.path?.let { File(it).inputStream() }
                else -> resolver.openInputStream(sourceUri)
            } ?: return@withContext Result.failure(IllegalStateException("Unable to open selected file."))

            var copiedBytes = 0L
            inputStream.use { input ->
                FileOutputStream(destFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        copiedBytes += read
                        if (copiedBytes > MAX_FILE_SIZE_BYTES) {
                            destFile.delete()
                            return@withContext Result.failure(
                                IllegalArgumentException("File exceeds 250 MB upload limit.")
                            )
                        }
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }

            if (copiedBytes <= 0L) {
                destFile.delete()
                return@withContext Result.failure(IllegalStateException("Selected file is empty (0 bytes)."))
            }

            val durationMs = if (kind == MediaKind.VIDEO || kind == MediaKind.AUDIO) {
                extractDurationMs(destFile.absolutePath)
            } else {
                0L
            }

            Result.success(
                CopiedMediaInfo(
                    mediaKind = kind,
                    fileName = cleanName,
                    mimeType = mimeType,
                    localUri = Uri.fromFile(destFile).toString(),
                    fileSizeBytes = copiedBytes,
                    durationMs = durationMs
                )
            )
        } catch (t: Throwable) {
            Result.failure(IllegalStateException(t.message ?: "Failed to read media file."))
        }
    }

    private fun extractDurationMs(filePath: String): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(filePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }

    fun deleteLocalMediaFile(localUri: String) {
        try {
            val uri = Uri.parse(localUri)
            if (uri.scheme == "file") {
                uri.path?.let { File(it).delete() }
            }
        } catch (_: Throwable) {
        }
    }
}

class VoiceAudioRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMillis: Long = 0L

    fun startRecording(): Result<File> {
        return try {
            stopQuietly()
            val dir = File(context.filesDir, "media_uploads").apply { mkdirs() }
            val out = File(dir, "voice_${System.currentTimeMillis()}.m4a")
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioEncodingBitRate(128_000)
            mr.setAudioSamplingRate(44_100)
            mr.setOutputFile(out.absolutePath)
            mr.prepare()
            mr.start()
            recorder = mr
            outputFile = out
            startedAtMillis = System.currentTimeMillis()
            Result.success(out)
        } catch (t: Throwable) {
            stopQuietly()
            Result.failure(IllegalStateException(t.message ?: "Unable to access device microphone."))
        }
    }

    fun stopAndSave(): Result<CopiedMediaInfo> {
        val file = outputFile ?: return Result.failure(IllegalStateException("No active audio recording."))
        val elapsed = (System.currentTimeMillis() - startedAtMillis).coerceAtLeast(500L)
        return try {
            recorder?.stop()
            recorder?.release()
            recorder = null
            outputFile = null
            if (!file.exists() || file.length() <= 0L) {
                file.delete()
                Result.failure(IllegalStateException("Recorded audio was empty."))
            } else {
                Result.success(
                    CopiedMediaInfo(
                        mediaKind = MediaKind.AUDIO,
                        fileName = file.name,
                        mimeType = "audio/mp4",
                        localUri = Uri.fromFile(file).toString(),
                        fileSizeBytes = file.length(),
                        durationMs = elapsed
                    )
                )
            }
        } catch (t: Throwable) {
            stopQuietly()
            file.delete()
            Result.failure(IllegalStateException(t.message ?: "Failed to finalize audio recording."))
        }
    }

    fun cancelRecording() {
        val file = outputFile
        stopQuietly()
        file?.delete()
    }

    private fun stopQuietly() {
        try {
            recorder?.reset()
            recorder?.release()
        } catch (_: Throwable) {
        } finally {
            recorder = null
            outputFile = null
        }
    }
}
