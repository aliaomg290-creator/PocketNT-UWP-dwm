package com.example.pocketnt.data

import android.content.Context
import android.os.Build
import android.os.StatFs
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import com.example.pocketnt.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.concurrent.TimeUnit

object RuntimeEnvironment {
    const val TAG = "PocketNT"
    const val LOG_COUNT = 3

    private val BROWSERS = listOf(
        "Microsoft/Edge/User Data",
        "Google/Chrome/User Data",
        "Mozilla/Firefox/Profiles"
    )
    private val CACHE_FOLDERS = listOf(
        "Cache", "Code Cache", "GPUCache",
        "DawnGraphiteCache", "DawnWebGPUCache", "cache2", "startupCache"
    )

    fun rootDir(ctx: Context): File = File(ctx.filesDir, "rootfs")
    fun importTar(ctx: Context): File = File(ctx.getExternalFilesDir(null), "rootfs.tar")
    fun kernelBinary(ctx: Context): File = File(ctx.applicationInfo.nativeLibraryDir, "libpocketnt.so")
    fun setupBinary(ctx: Context): File = File(ctx.applicationInfo.nativeLibraryDir, "libpntsetup.so")
    fun gpuBinary(ctx: Context): File = File(ctx.applicationInfo.nativeLibraryDir, "libpntgpu.so")

    fun logFile(ctx: Context, ago: Int = 0): File =
        File(ctx.filesDir, if (ago == 0) "pocketnt.log" else "pocketnt.$ago.log")

    fun isInstalled(ctx: Context): Boolean =
        File(rootDir(ctx), "Windows/System32/ntdll.dll").isFile

    fun is32BitMissing(ctx: Context): Boolean =
        isInstalled(ctx) && !File(rootDir(ctx), "Windows/SysWOW64/ntdll.dll").isFile

    fun hasNativeKernel(ctx: Context): Boolean = kernelBinary(ctx).exists()

    fun hasNativeSetup(ctx: Context): Boolean = setupBinary(ctx).exists()

    fun hasNativeBridge(): Boolean = com.example.pocketnt.runtime.NativeBridge.isLoaded

    fun rotateLogs(ctx: Context) {
        val oldest = logFile(ctx, LOG_COUNT)
        if (oldest.exists()) oldest.delete()
        for (i in LOG_COUNT - 1 downTo 0) {
            val f = logFile(ctx, i)
            if (f.exists()) f.renameTo(logFile(ctx, i + 1))
        }
    }

    fun pageSizeBytes(): Long = Os.sysconf(OsConstants._SC_PAGESIZE)

    fun unfitReason(ctx: Context): String? {
        val pageSize = pageSizeBytes()
        return if (pageSize == 4096L) null else ctx.getString(R.string.unfit_pages, pageSize / 1024)
    }

    fun availableStorageBytes(ctx: Context): Long =
        StatFs(ctx.filesDir.path).availableBytes

    fun socName(): String {
        return if (Build.VERSION.SDK_INT >= 31) {
            listOfNotNull(
                Build.SOC_MANUFACTURER.takeIf { it.isNotBlank() && it != "unknown" },
                Build.SOC_MODEL.takeIf { it.isNotBlank() && it != "unknown" }
            ).joinToString(" ").ifBlank { Build.HARDWARE }
        } else {
            Build.HARDWARE
        }
    }

    suspend fun probeGpu(ctx: Context): GpuStatus = withContext(Dispatchers.IO) {
        val bin = gpuBinary(ctx)
        if (!bin.exists()) {
            return@withContext GpuStatus(
                supported = false,
                name = "Software renderer (WARP)",
                rawOutput = "libpntgpu.so not bundled in this Compose build",
                usesLegacyVulkan = false
            )
        }
        val output = StringBuilder()
        try {
            val proc = ProcessBuilder(bin.absolutePath, "--probe")
                .redirectErrorStream(true)
                .start()
            val reader = Thread {
                try {
                    BufferedReader(InputStreamReader(proc.inputStream)).use { br ->
                        while (true) {
                            val line = br.readLine() ?: break
                            synchronized(output) {
                                if (output.length < 4000) output.append(line).append('\n')
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
            reader.start()
            if (!proc.waitFor(10, TimeUnit.SECONDS)) {
                proc.destroyForcibly()
                output.append("no answer after 10 seconds")
            }
            reader.join(1000)
            val text = output.toString().trim()
            val name = text.lineSequence().firstOrNull { it.startsWith("gpu ") }?.removePrefix("gpu ") ?: "?"
            GpuStatus(
                supported = text.endsWith("\nok") || text == "ok",
                name = name,
                rawOutput = text,
                usesLegacyVulkan = text.contains("\n[gpu] draws the older way\n")
            )
        } catch (e: Exception) {
            GpuStatus(
                supported = false,
                name = "?",
                rawOutput = "no ${e.message}",
                usesLegacyVulkan = false
            )
        }
    }

    suspend fun scanCleanupBytes(ctx: Context): Long = withContext(Dispatchers.IO) {
        runCleanup(rootDir(ctx), delete = false)
    }

    suspend fun executeCleanup(ctx: Context): Long = withContext(Dispatchers.IO) {
        runCleanup(rootDir(ctx), delete = true)
    }

    private fun runCleanup(root: File, delete: Boolean): Long {
        var total = cleanInside(File(root, "Windows/Temp"), delete)
        for (user in listSafe(File(root, "Users"))) {
            val local = File(user, "AppData/Local")
            if (isSymlink(user) || !local.isDirectory) continue
            total += cleanInside(File(local, "Temp"), delete)
            for (browser in BROWSERS) {
                for (profile in listSafe(File(local, browser))) {
                    for (cache in CACHE_FOLDERS) {
                        total += cleanInside(File(profile, cache), delete)
                    }
                }
            }
        }
        for (image in listSafe(File("${root.path}.images"))) {
            if (!isStaleImage(image)) continue
            val size = image.length()
            if (!delete || image.delete()) total += size
        }
        return total
    }

    private fun listSafe(dir: File): Array<File> = dir.listFiles() ?: emptyArray()

    private fun cleanInside(folder: File, delete: Boolean): Long {
        if (isSymlink(folder)) return 0L
        var sum = 0L
        for (f in listSafe(folder)) {
            if (!isSymlink(f)) {
                sum += if (f.isDirectory) cleanInside(f, delete) else f.length()
            }
            if (delete) f.delete()
        }
        return sum
    }

    private fun isSymlink(f: File): Boolean = try {
        OsConstants.S_ISLNK(Os.lstat(f.path).st_mode)
    } catch (_: ErrnoException) {
        true
    }

    private fun isStaleImage(image: File): Boolean {
        if (!image.name.matches(Regex("[0-9a-f]{16}"))) return false
        return try {
            RandomAccessFile(image, "r").use { raf ->
                val page = ByteArray(4096)
                raf.seek((raf.length() - page.size).coerceAtLeast(0L))
                raf.readFully(page)
                val magic = String(page, 0, 6, StandardCharsets.US_ASCII)
                if (magic != "PNTIMG" && magic != "PNTIMP") return false
                val bb = ByteBuffer.wrap(page).order(ByteOrder.LITTLE_ENDIAN)
                val inode = bb.getLong(24)
                val size = bb.getLong(32)
                val len = bb.getInt(60)
                if (len <= 0 || len > page.size - 64) return false
                val originPath = String(page, 64, len, StandardCharsets.UTF_8)
                val now = Os.stat(originPath)
                now.st_ino != inode || now.st_size != size
            }
        } catch (e: ErrnoException) {
            e.errno == OsConstants.ENOENT || e.errno == OsConstants.ENOTDIR
        } catch (_: Exception) {
            false
        }
    }

    fun deleteTree(file: File) {
        if (!Files.isSymbolicLink(file.toPath())) {
            file.listFiles()?.forEach { deleteTree(it) }
        }
        file.delete()
    }
}

data class GpuStatus(
    val supported: Boolean = false,
    val name: String = "Checking…",
    val rawOutput: String = "not asked",
    val usesLegacyVulkan: Boolean = false
)
