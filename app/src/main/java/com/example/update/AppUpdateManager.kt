package com.example.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.example.website.InputSanitizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

object AppUpdateVerifier {

    const val DEFAULT_VERSION_JSON_URL =
        "https://raw.githubusercontent.com/biswasmahadeb701-glitch/ROCKY-shopping-app/main/version.json"

    fun parseVersionJson(jsonText: String): RemoteVersionInfo {
        val obj = JSONObject(jsonText.trim())
        val versionCode = obj.optInt("versionCode", -1)
        require(versionCode > 0) { "Invalid versionCode in version.json" }

        val versionName = obj.optString("versionName", "").trim()
        require(versionName.isNotEmpty()) { "Missing versionName in version.json" }

        val apkUrl = obj.optString("apkUrl", "").trim()
            .ifEmpty { obj.optString("downloadUrl", "").trim() }
        val validatedApkUrl = InputSanitizer.validateSafeHttpsUrl(apkUrl).getOrElse { err ->
            throw IllegalArgumentException("Unsafe APK download URL: ${err.message}")
        }

        val sha256 = obj.optString("sha256", "").trim().lowercase()
        if (sha256.isNotEmpty() && !sha256.startsWith("actual_") && !Regex("^[a-f0-9]{64}$").matches(sha256)) {
            throw IllegalArgumentException("Invalid SHA-256 digest format in version.json")
        }
        val releaseNotes = obj.optString("releaseNotes", "Performance improvements and bug fixes.").trim()
        val minSupported = obj.optInt("minSupportedVersionCode", 1).coerceAtLeast(1)
        val forceUpdate = obj.optBoolean("forceUpdate", false)
        val releaseDate = obj.optString("releaseDate", "").trim()
        val releaseChannel = obj.optString("releaseChannel", "stable").trim().ifEmpty { "stable" }

        return RemoteVersionInfo(
            versionCode = versionCode,
            versionName = versionName,
            apkUrl = validatedApkUrl,
            sha256 = sha256,
            releaseNotes = releaseNotes,
            minSupportedVersionCode = minSupported,
            forceUpdate = forceUpdate,
            releaseDate = releaseDate,
            releaseChannel = releaseChannel
        )
    }

    fun evaluateUpdate(remote: RemoteVersionInfo, currentVersionCode: Int): UpdateDecision {
        val available = remote.versionCode > currentVersionCode
        val mandatory = available && (remote.forceUpdate || currentVersionCode < remote.minSupportedVersionCode)
        return UpdateDecision(isUpdateAvailable = available, isMandatory = mandatory)
    }

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun verifyDownloadedApk(
        context: Context,
        apkFile: File,
        expectedPackageName: String,
        expectedMinVersionCode: Int,
        expectedSha256: String
    ): ApkVerificationResult {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return ApkVerificationResult.Rejected("Downloaded APK file is empty or missing.")
        }

        val actualSha256 = computeSha256(apkFile)
        val normalizedExpectedSha = expectedSha256.trim().lowercase()
        if (normalizedExpectedSha.isNotEmpty() && !normalizedExpectedSha.startsWith("actual_")) {
            if (actualSha256 != normalizedExpectedSha) {
                return ApkVerificationResult.Rejected(
                    "SHA-256 checksum mismatch. Expected $normalizedExpectedSha, got $actualSha256."
                )
            }
        }

        val pm = context.packageManager
        val archiveInfo = getArchivePackageInfo(pm, apkFile.absolutePath)
            ?: return ApkVerificationResult.Rejected("Downloaded file is not a valid Android APK package.")

        if (archiveInfo.packageName != expectedPackageName) {
            return ApkVerificationResult.Rejected(
                "Package ID mismatch: expected $expectedPackageName but APK has ${archiveInfo.packageName}."
            )
        }

        val archiveVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
        if (archiveVersionCode < expectedMinVersionCode.toLong()) {
            return ApkVerificationResult.Rejected(
                "APK versionCode ($archiveVersionCode) is older than installed/minimum ($expectedMinVersionCode)."
            )
        }

        val installedCerts = getInstalledSigningCertDigests(pm, expectedPackageName)
        val archiveCerts = extractSigningCertDigests(archiveInfo)
        if (installedCerts.isNotEmpty() && archiveCerts.isNotEmpty()) {
            val sharesSigner = installedCerts.any { it in archiveCerts }
            if (!sharesSigner) {
                return ApkVerificationResult.Rejected(
                    "APK signing certificate does not match the installed app signature."
                )
            }
        }

        return ApkVerificationResult.Verified(
            sha256 = actualSha256,
            packageName = archiveInfo.packageName,
            versionCode = archiveVersionCode,
            versionName = archiveInfo.versionName ?: ""
        )
    }

    @Suppress("DEPRECATION")
    private fun getArchivePackageInfo(pm: PackageManager, apkPath: String): PackageInfo? {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getPackageArchiveInfo(apkPath, flags)
        }
    }

    @Suppress("DEPRECATION")
    fun getInstalledSigningCertDigests(pm: PackageManager, packageName: String): Set<String> {
        return try {
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageInfo(packageName, flags)
            }
            extractSigningCertDigests(info)
        } catch (_: Exception) {
            emptySet()
        }
    }

    @Suppress("DEPRECATION")
    private fun extractSigningCertDigests(info: PackageInfo): Set<String> {
        val digest = MessageDigest.getInstance("SHA-256")
        val rawCerts = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            if (signingInfo != null) {
                if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners
                else signingInfo.signingCertificateHistory
            } else {
                info.signatures
            }
        } else {
            info.signatures
        } ?: return emptySet()

        return rawCerts.map { sig ->
            digest.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }
}

class AppUpdateManager(private val context: Context) {

    private val downloadInFlight = AtomicBoolean(false)

    fun isNetworkConnected(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    suspend fun fetchRemoteVersion(urlString: String): RemoteVersionInfo = withContext(Dispatchers.IO) {
        val cleanUrl = InputSanitizer.validateSafeHttpsUrl(urlString.trim()).getOrElse { err ->
            throw IllegalArgumentException("Invalid update feed URL: ${err.message}")
        }
        val responseBody = openConnectionFollowingRedirects(cleanUrl, existingBytes = 0L) { conn ->
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Update check failed with HTTP $code")
            }
            conn.inputStream.bufferedReader().use { it.readText() }
        }
        AppUpdateVerifier.parseVersionJson(responseBody)
    }

    suspend fun downloadAndVerifyApk(
        remote: RemoteVersionInfo,
        currentVersionCode: Int,
        onProgress: (percent: Int, downloadedBytes: Long, totalBytes: Long) -> Unit,
        onVerifying: () -> Unit
    ): ApkVerificationResultWithFile = withContext(Dispatchers.IO) {
        if (!downloadInFlight.compareAndSet(false, true)) {
            throw IllegalStateException("An update download is already in progress.")
        }

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val finalApk = File(updatesDir, "subhom-bazaar-v${remote.versionCode}.apk")
        val partFile = File(updatesDir, "subhom-bazaar-v${remote.versionCode}.apk.part")

        try {
            // Clean older versions to preserve disk space
            updatesDir.listFiles()?.forEach { file ->
                if (file.name != finalApk.name && file.name != partFile.name) {
                    file.delete()
                }
            }

            if (!finalApk.exists()) {
                val existingBytes = if (partFile.exists()) partFile.length() else 0L
                val coroutineCtx = currentCoroutineContext()
                openConnectionFollowingRedirects(remote.apkUrl, existingBytes) { conn ->
                    val status = conn.responseCode
                    if (status !in listOf(HttpURLConnection.HTTP_OK, HttpURLConnection.HTTP_PARTIAL)) {
                        throw IllegalStateException("APK download failed with HTTP $status")
                    }
                    val append = status == HttpURLConnection.HTTP_PARTIAL && existingBytes > 0L
                    val resumedFrom = if (append) existingBytes else 0L
                    val contentLength = conn.contentLengthLong
                    val totalBytes = if (contentLength > 0L) resumedFrom + contentLength else -1L

                    conn.inputStream.use { input ->
                        FileOutputStream(partFile, append).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            var downloaded = resumedFrom
                            var lastEmitPercent = -1
                            while (true) {
                                if (!coroutineCtx.isActive) throw CancellationException("Download cancelled")
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val pct = if (totalBytes > 0L) {
                                    ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                } else {
                                    -1
                                }
                                if (pct != lastEmitPercent || read == 0) {
                                    lastEmitPercent = pct
                                    onProgress(pct.coerceAtLeast(0), downloaded, totalBytes)
                                }
                            }
                            output.flush()
                        }
                    }
                }
                if (!partFile.renameTo(finalApk)) {
                    partFile.copyTo(finalApk, overwrite = true)
                    partFile.delete()
                }
            }

            onVerifying()
            val verification = AppUpdateVerifier.verifyDownloadedApk(
                context = context,
                apkFile = finalApk,
                expectedPackageName = context.packageName,
                expectedMinVersionCode = currentVersionCode,
                expectedSha256 = remote.sha256
            )
            if (verification is ApkVerificationResult.Rejected) {
                finalApk.delete()
            }
            ApkVerificationResultWithFile(verification = verification, apkFile = finalApk)
        } finally {
            downloadInFlight.set(false)
        }
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildInstallPermissionIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchApkInstaller(apkFile: File): Boolean {
        if (!apkFile.exists() || !canRequestPackageInstalls()) return false
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun <T> openConnectionFollowingRedirects(
        urlString: String,
        existingBytes: Long,
        block: (HttpURLConnection) -> T
    ): T {
        var currentUrl = urlString
        var redirects = 0
        while (redirects < 6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 12_000
                readTimeout = 20_000
                setRequestProperty("Accept", "application/json, application/vnd.android.package-archive, */*")
                setRequestProperty("User-Agent", "SubhomBazaar-Updater/1.0")
                if (existingBytes > 0L) {
                    setRequestProperty("Range", "bytes=$existingBytes-")
                }
            }
            val code = conn.responseCode
            if (code in listOf(
                    HttpURLConnection.HTTP_MOVED_PERM,
                    HttpURLConnection.HTTP_MOVED_TEMP,
                    HttpURLConnection.HTTP_SEE_OTHER,
                    307,
                    308
                )
            ) {
                val nextLoc = conn.getHeaderField("Location")
                conn.disconnect()
                val safeNext = InputSanitizer.validateSafeHttpsUrl(nextLoc.orEmpty()).getOrElse { err ->
                    throw IllegalStateException("Blocked insecure or invalid redirect: ${err.message}")
                }
                currentUrl = safeNext
                redirects++
            } else {
                try {
                    return block(conn)
                } finally {
                    conn.disconnect()
                }
            }
        }
        throw IllegalStateException("Too many HTTP redirects while downloading update.")
    }
}

data class ApkVerificationResultWithFile(
    val verification: ApkVerificationResult,
    val apkFile: File
)
