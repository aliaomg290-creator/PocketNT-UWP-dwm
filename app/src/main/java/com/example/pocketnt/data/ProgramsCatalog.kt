package com.example.pocketnt.data

import android.content.Context
import androidx.annotation.StringRes
import com.example.pocketnt.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

data class WindowsProgram(
    val id: String,
    val name: String,
    @StringRes val categoryLabelRes: Int,
    val file: String,
    val exeRelative: String,
    val mb: Int,
    val needsMb: Int,
    val sha256: String?,
    val address: String,
    val isBasic: Boolean
) {
    fun isInstalled(root: File): Boolean = File(root, "Program Files/$exeRelative").isFile

    fun host(): String = ProgramsCatalog.hostFor(id, address)
}

object ProgramsCatalog {
    const val SEVEN_ZIP_ADDRESS = "https://www.7-zip.org/a/7z2606-arm64.exe"
    const val SEVEN_ZIP_SHA256 = "036a00d478ef81f4b4b85fb37b0f934d558341f3f51aa7d36d2a26454740e625"
    const val SEVEN_ZIP_FILE = "7zip.exe"
    const val SEVEN_ZIP_EXE = "7-Zip/7z.exe"

    val SEVEN_ZIP = WindowsProgram(
        id = "7zip",
        name = "7-Zip",
        categoryLabelRes = R.string.program_archives,
        file = SEVEN_ZIP_FILE,
        exeRelative = SEVEN_ZIP_EXE,
        mb = 2,
        needsMb = 10,
        sha256 = SEVEN_ZIP_SHA256,
        address = SEVEN_ZIP_ADDRESS,
        isBasic = true
    )

    val BASICS: List<WindowsProgram> = listOf(
        WindowsProgram(
            id = "chrome",
            name = "Google Chrome",
            categoryLabelRes = R.string.program_browser,
            file = "chrome.msi",
            exeRelative = "Google/Chrome/Application/chrome.exe",
            mb = 171,
            needsMb = 1500,
            sha256 = null,
            address = "https://dl.google.com/dl/chrome/install/googlechromestandaloneenterprise_arm64.msi",
            isBasic = true
        ),
        WindowsProgram(
            id = "vlc",
            name = "VLC",
            categoryLabelRes = R.string.program_video,
            file = "vlc.7z",
            exeRelative = "VideoLAN/VLC/vlc.exe",
            mb = 34,
            needsMb = 350,
            sha256 = "4c448ca4995bafc4954a4c929bc7dad756eb0a234afc9d58946ad05b8fe51389",
            address = "https://download.videolan.org/pub/videolan/vlc/3.0.24/winarm64/vlc-3.0.24-winarm64.7z",
            isBasic = true
        ),
        WindowsProgram(
            id = "notepadpp",
            name = "Notepad++",
            categoryLabelRes = R.string.program_text,
            file = "notepadpp.zip",
            exeRelative = "Notepad++/notepad++.exe",
            mb = 8,
            needsMb = 60,
            sha256 = "de0c5d1f15ccbdeac05421e1c282cb3d7e2da97bac674efa576d8ace04a5f20b",
            address = "https://github.com/notepad-plus-plus/notepad-plus-plus/releases/download/v8.9.9.1/npp.8.9.9.1.portable.arm64.zip",
            isBasic = true
        ),
        SEVEN_ZIP
    )

    val EVERYDAY: List<WindowsProgram> = listOf(
        WindowsProgram(
            id = "everything",
            name = "Everything",
            categoryLabelRes = R.string.program_find,
            file = "everything.zip",
            exeRelative = "Everything/Everything.exe",
            mb = 2,
            needsMb = 10,
            sha256 = "23dca1a64574bf30c9988bbaf5f1d201a0ec7ee9a15e12270ae92a52183cccc8",
            address = "https://www.voidtools.com/Everything-1.4.1.1032.ARM64.zip",
            isBasic = false
        )
    )

    private val SCOOP_LISTED = mapOf(
        "7zip" to Triple("Main", "7zip", "https://github.com/ip7z/7zip/releases/download/"),
        "vlc" to Triple("Extras", "vlc", "https://download.videolan.org/"),
        "notepadpp" to Triple("Extras", "notepadplusplus", "https://github.com/notepad-plus-plus/notepad-plus-plus/releases/download/"),
        "everything" to Triple("Extras", "everything", "https://www.voidtools.com/")
    )

    private val SCOOP_URLS = listOf(
        "https://raw.githubusercontent.com/ScoopInstaller/%s/master/bucket/%s.json",
        "https://cdn.jsdelivr.net/gh/ScoopInstaller/%s@master/bucket/%s.json"
    )

    fun hostFor(id: String, fallbackUrl: String): String {
        val base = SCOOP_LISTED[id]?.third ?: fallbackUrl
        return base.split("/").getOrElse(2) { base }
    }

    fun prepareFolder(ctx: Context, root: File): File {
        val folder = File(root, "ProgramData/PocketNT")
        folder.mkdirs()
        ctx.resources.openRawResource(R.raw.get).use { input ->
            Files.copy(input, File(folder, "get.cmd").toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        return folder
    }

    suspend fun downloadProgram(
        ctx: Context,
        root: File,
        program: WindowsProgram,
        isCancelled: () -> Boolean,
        onProgress: (doneBytes: Long, totalBytes: Long) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val folder = prepareFolder(ctx, root)
        val firstCmd = if (program.id == SEVEN_ZIP.id || SEVEN_ZIP.isInstalled(root)) {
            ""
        } else {
            val zipDest = File(folder, SEVEN_ZIP.file)
            fetchNewest(SEVEN_ZIP.id, SEVEN_ZIP.address, SEVEN_ZIP.sha256, zipDest, isCancelled, onProgress)
            "C:\\ProgramData\\PocketNT\\get.cmd 7zip & "
        }
        val dest = File(folder, program.file)
        fetchNewest(program.id, program.address, program.sha256, dest, isCancelled, onProgress)
        "${firstCmd}C:\\ProgramData\\PocketNT\\get.cmd ${program.id}"
    }

    private fun fetchNewest(
        id: String,
        fallbackUrl: String,
        fallbackHash: String?,
        dest: File,
        isCancelled: () -> Boolean,
        onProgress: (Long, Long) -> Unit
    ) {
        val newest = findNewestScoop(id, fallbackUrl)
        if (newest != null && newest.first != fallbackUrl) {
            try {
                downloadVerified(newest.first, newest.second, dest, isCancelled, onProgress)
                return
            } catch (e: IOException) {
                if (isCancelled()) throw e
            }
        }
        downloadVerified(fallbackUrl, fallbackHash, dest, isCancelled, onProgress)
    }

    private fun findNewestScoop(id: String, knownUrl: String): Pair<String, String>? {
        val entry = SCOOP_LISTED[id] ?: return null
        val ext = knownUrl.substringAfterLast('.', "")
        if (ext.isEmpty()) return null
        val suffix = ".$ext"
        for (template in SCOOP_URLS) {
            try {
                val json = readHttpText(template.format(entry.first, entry.second))
                val arm64 = JSONObject(json).getJSONObject("architecture").getJSONObject("arm64")
                val url = arm64.getString("url")
                val hash = arm64.getString("hash")
                val valid = url.startsWith(entry.third) &&
                    !url.contains("..") &&
                    url.endsWith(suffix) &&
                    hash.matches(Regex("[0-9a-f]{64}"))
                if (valid) return url to hash
            } catch (_: Exception) {
                // try next mirror
            }
        }
        return null
    }

    private fun downloadVerified(
        urlStr: String,
        expectedSha256: String?,
        dest: File,
        isCancelled: () -> Boolean,
        onProgress: (Long, Long) -> Unit
    ) {
        val temp = File("${dest.path}.part")
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.setRequestProperty("User-Agent", "PocketNT")
            if (conn.responseCode !in 200..299) {
                throw IOException("HTTP ${conn.responseCode}")
            }
            val total = conn.contentLengthLong
            val digest = MessageDigest.getInstance("SHA-256")
            var done = 0L
            conn.inputStream.use { input ->
                FileOutputStream(temp).use { out ->
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        if (isCancelled()) throw InterruptedException("Cancelled")
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        done += n
                        onProgress(done, total)
                    }
                }
            }
            if (expectedSha256 != null) {
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actual.equals(expectedSha256, ignoreCase = true)) {
                    temp.delete()
                    throw IOException("Checksum mismatch")
                }
            }
            if (!temp.renameTo(dest)) {
                temp.copyTo(dest, overwrite = true)
                temp.delete()
            }
        } finally {
            conn.disconnect()
        }
    }

    fun readHttpText(address: String, maxBytes: Int = 1 shl 20): String {
        val conn = URL(address).openConnection() as HttpURLConnection
        return try {
            conn.setRequestProperty("User-Agent", "PocketNT")
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            if (conn.responseCode != 200) throw IOException("${conn.url.host}: ${conn.responseCode}")
            conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(1 shl 14)
                while (out.size() < maxBytes) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                }
                out.toString("UTF-8")
            }
        } finally {
            conn.disconnect()
        }
    }
}
