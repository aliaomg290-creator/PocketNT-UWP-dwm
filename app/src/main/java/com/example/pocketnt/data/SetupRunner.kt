package com.example.pocketnt.data

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.system.Os
import android.util.Log
import com.example.pocketnt.BuildConfig
import com.example.pocketnt.runtime.NativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

data class SetupEdition(
    val index: Int,
    val id: String,
    val name: String,
    val language: String,
    val arch: Int,
    val build: Int,
    val kind: String
)

object SetupRunner {
    private val GUEST_BASES = listOf("pntd3d", "pntaudio", "pntsxs", "pntui", "pntgl", "pntvk", "pntwinrt")

    fun syncGuestAssets(ctx: Context) {
        val root = RuntimeEnvironment.rootDir(ctx)
        val sys32 = File(root, "Windows/System32")
        if (!sys32.isDirectory) return
        val syswow64 = File(root, "Windows/SysWOW64")
        val marker = File(root, "ProgramData/PocketNT/.guest_sync")
        val stamp = "${BuildConfig.VERSION_CODE}:${BuildConfig.VERSION_NAME}"

        val availableAssets = try {
            ctx.assets.list("")?.toSet().orEmpty()
        } catch (_: Exception) {
            emptySet()
        }
        if (availableAssets.isEmpty()) return

        val needsSync = !marker.isFile ||
            marker.readText().trim() != stamp ||
            !File(sys32, "pntshell.exe").isFile ||
            !File(sys32, "pntwinrt.dll").isFile
        if (!needsSync) return

        val sys32Files = mutableListOf("pntshell.exe")
        for (base in GUEST_BASES) {
            sys32Files += "$base.dll"
            sys32Files += "${base}64.dll"
        }
        for (name in sys32Files) {
            if (name in availableAssets) {
                copyAsset(ctx, name, File(sys32, name))
            }
        }
        if (syswow64.isDirectory) {
            for (base in GUEST_BASES) {
                val assetName = "${base}32.dll"
                if (assetName in availableAssets) {
                    copyAsset(ctx, assetName, File(syswow64, "$base.dll"))
                }
            }
        }
        marker.parentFile?.mkdirs()
        marker.writeText(stamp)
    }

    private fun copyAsset(ctx: Context, assetName: String, dst: File) {
        val tmp = File(dst.parentFile, ".${dst.name}.tmp")
        try {
            ctx.assets.open(assetName).use { input ->
                FileOutputStream(tmp).use { output ->
                    input.copyTo(output)
                }
            }
            tmp.setReadable(true, false)
            if (assetName.endsWith(".exe", ignoreCase = true) || assetName.endsWith(".dll", ignoreCase = true)) {
                tmp.setExecutable(true, false)
            }
            if (dst.exists()) dst.delete()
            if (!tmp.renameTo(dst)) {
                tmp.copyTo(dst, overwrite = true)
                tmp.delete()
            }
        } catch (e: Exception) {
            tmp.delete()
            Log.w(RuntimeEnvironment.TAG, "Asset sync failed for $assetName: ${e.message}")
        }
    }

    suspend fun listEditions(ctx: Context, uri: Uri): List<SetupEdition> = withContext(Dispatchers.IO) {
        val bin = RuntimeEnvironment.setupBinary(ctx)
        if (!bin.exists()) throw IOException("libpntsetup.so not found in native library directory.")
        if (!NativeBridge.isLoaded) throw IOException("libpntjni.so native bridge not loaded.")

        val pfd = ctx.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IOException("Unable to open image descriptor.")
        pfd.use {
            val spawned = NativeBridge.nativeSpawnProcess(
                exePath = bin.absolutePath,
                args = arrayOf("list", "-"),
                env = arrayOf("PATH=/system/bin"),
                stdinFd = it.fd
            ) ?: throw IOException("Failed to start libpntsetup.so.")

            val pid = spawned[0]
            val outFd = spawned[1]
            val editions = mutableListOf<SetupEdition>()
            var errLine: String? = null
            ParcelFileDescriptor.adoptFd(outFd).use { outPfd ->
                BufferedReader(InputStreamReader(FileInputStream(outPfd.fileDescriptor), StandardCharsets.UTF_8)).use { br ->
                    while (true) {
                        val line = br.readLine() ?: break
                        if (line.startsWith("error ")) {
                            errLine = line.removePrefix("error ").trim()
                        } else {
                            val parts = line.split('\t')
                            if (parts.size >= 7) {
                                val idx = parts[0].toIntOrNull() ?: continue
                                val arch = parts[4].toIntOrNull() ?: -1
                                val build = parts[5].toIntOrNull() ?: 0
                                editions += SetupEdition(idx, parts[1], parts[2], parts[3], arch, build, parts[6])
                            }
                        }
                    }
                }
            }
            val code = NativeBridge.nativeWaitProcess(pid, false)
            if (errLine != null) throw IOException(errLine)
            if (code != 0) throw IOException("pntsetup list exited with code $code")
            editions
        }
    }

    fun pickArm64Edition(editions: List<SetupEdition>): SetupEdition {
        val arm64 = editions.filter { it.arch == 12 }
        if (arm64.isEmpty()) {
            throw IOException("This image has no Windows 11 ARM64 edition.")
        }
        return arm64.firstOrNull { it.id.equals("Professional", ignoreCase = true) && it.kind.equals("Client", ignoreCase = true) }
            ?: arm64.firstOrNull { it.kind.equals("Client", ignoreCase = true) }
            ?: arm64.first()
    }

    suspend fun installImage(
        ctx: Context,
        uri: Uri,
        editionIndex: Int,
        includeEdge: Boolean,
        isCancelled: () -> Boolean,
        onProgress: (done: Long, total: Long) -> Unit
    ) = withContext(Dispatchers.IO) {
        val bin = RuntimeEnvironment.setupBinary(ctx)
        if (!bin.exists()) throw IOException("libpntsetup.so not found in native library directory.")
        if (!NativeBridge.isLoaded) throw IOException("libpntjni.so native bridge not loaded.")

        val root = RuntimeEnvironment.rootDir(ctx)
        val staging = File(ctx.filesDir, "rootfs.staging")
        val backup = File(ctx.filesDir, "rootfs.old")
        if (staging.exists()) RuntimeEnvironment.deleteTree(staging)
        if (backup.exists()) RuntimeEnvironment.deleteTree(backup)
        if (!staging.mkdirs()) throw IOException("Failed to create ${staging.path}")

        val pfd = ctx.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IOException("Unable to open image descriptor.")
        pfd.use {
            val args = mutableListOf("install", "-", editionIndex.toString(), staging.absolutePath)
            if (includeEdge) args += "--edge"

            val spawned = NativeBridge.nativeSpawnProcess(
                exePath = bin.absolutePath,
                args = args.toTypedArray(),
                env = arrayOf("PATH=/system/bin"),
                stdinFd = it.fd
            ) ?: throw IOException("Failed to start libpntsetup.so.")

            val pid = spawned[0]
            val outFd = spawned[1]
            var total = 0L
            var done = 0L
            var ok = false
            var errMsg: String? = null

            try {
                ParcelFileDescriptor.adoptFd(outFd).use { outPfd ->
                    BufferedReader(InputStreamReader(FileInputStream(outPfd.fileDescriptor), StandardCharsets.UTF_8)).use { br ->
                        while (true) {
                            if (isCancelled()) {
                                NativeBridge.nativeKillProcess(pid, 9)
                                throw InterruptedException()
                            }
                            val line = br.readLine() ?: break
                            when {
                                line.startsWith("total ") -> {
                                    total = line.removePrefix("total ").trim().toLongOrNull() ?: 0L
                                    onProgress(done, total)
                                }
                                line.startsWith("done ") -> {
                                    done = line.removePrefix("done ").trim().toLongOrNull() ?: done
                                    onProgress(done, total)
                                }
                                line == "ok" -> ok = true
                                line.startsWith("error ") -> errMsg = line.removePrefix("error ").trim()
                            }
                        }
                    }
                }
            } catch (e: Throwable) {
                NativeBridge.nativeKillProcess(pid, 9)
                NativeBridge.nativeWaitProcess(pid, false)
                RuntimeEnvironment.deleteTree(staging)
                throw e
            }

            val code = NativeBridge.nativeWaitProcess(pid, false)
            if (!ok || code != 0 || errMsg != null) {
                RuntimeEnvironment.deleteTree(staging)
                throw IOException(errMsg ?: "Windows installation failed (exit code $code).")
            }

            if (root.exists() && !root.renameTo(backup)) {
                RuntimeEnvironment.deleteTree(root)
            }
            if (!staging.renameTo(root)) {
                if (backup.exists()) backup.renameTo(root)
                RuntimeEnvironment.deleteTree(staging)
                throw IOException("Failed to finalize rootfs directory.")
            }
            if (backup.exists()) RuntimeEnvironment.deleteTree(backup)
            syncGuestAssets(ctx)
        }
    }

    suspend fun add32FromImage(
        ctx: Context,
        uri: Uri,
        editionIndex: Int,
        isCancelled: () -> Boolean,
        onProgress: (done: Long, total: Long) -> Unit
    ) = withContext(Dispatchers.IO) {
        val bin = RuntimeEnvironment.setupBinary(ctx)
        if (!bin.exists()) throw IOException("libpntsetup.so not found in native library directory.")
        if (!NativeBridge.isLoaded) throw IOException("libpntjni.so native bridge not loaded.")

        val root = RuntimeEnvironment.rootDir(ctx)
        if (!root.isDirectory) throw IOException("Windows rootfs is not installed.")

        val pfd = ctx.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IOException("Unable to open image descriptor.")
        pfd.use {
            val args = arrayOf("add", "-", editionIndex.toString(), root.absolutePath, "x86", root.absolutePath)
            val spawned = NativeBridge.nativeSpawnProcess(
                exePath = bin.absolutePath,
                args = args,
                env = arrayOf("PATH=/system/bin"),
                stdinFd = it.fd
            ) ?: throw IOException("Failed to start libpntsetup.so.")

            val pid = spawned[0]
            val outFd = spawned[1]
            var total = 0L
            var done = 0L
            var ok = false
            var errMsg: String? = null

            try {
                ParcelFileDescriptor.adoptFd(outFd).use { outPfd ->
                    BufferedReader(InputStreamReader(FileInputStream(outPfd.fileDescriptor), StandardCharsets.UTF_8)).use { br ->
                        while (true) {
                            if (isCancelled()) {
                                NativeBridge.nativeKillProcess(pid, 9)
                                throw InterruptedException()
                            }
                            val line = br.readLine() ?: break
                            when {
                                line.startsWith("total ") -> {
                                    total = line.removePrefix("total ").trim().toLongOrNull() ?: 0L
                                    onProgress(done, total)
                                }
                                line.startsWith("done ") -> {
                                    done = line.removePrefix("done ").trim().toLongOrNull() ?: done
                                    onProgress(done, total)
                                }
                                line == "ok" -> ok = true
                                line.startsWith("error ") -> errMsg = line.removePrefix("error ").trim()
                            }
                        }
                    }
                }
            } catch (e: Throwable) {
                NativeBridge.nativeKillProcess(pid, 9)
                NativeBridge.nativeWaitProcess(pid, false)
                throw e
            }

            val code = NativeBridge.nativeWaitProcess(pid, false)
            if (!ok || code != 0 || errMsg != null) {
                throw IOException(errMsg ?: "32-bit unpack failed (exit code $code).")
            }
            File(root, "ProgramData/PocketNT/.guest_sync").delete()
            syncGuestAssets(ctx)
        }
    }

    suspend fun importTar(
        ctx: Context,
        tarFile: File,
        isCancelled: () -> Boolean,
        onProgress: (done: Long, total: Long) -> Unit
    ) = withContext(Dispatchers.IO) {
        if (!tarFile.isFile) throw IOException("rootfs.tar not found.")
        val root = RuntimeEnvironment.rootDir(ctx)
        val staging = File(ctx.filesDir, "rootfs.staging")
        val backup = File(ctx.filesDir, "rootfs.old")
        if (staging.exists()) RuntimeEnvironment.deleteTree(staging)
        if (backup.exists()) RuntimeEnvironment.deleteTree(backup)
        if (!staging.mkdirs()) throw IOException("Cannot create staging directory.")

        val total = tarFile.length().coerceAtLeast(1L)
        var readBytes = 0L
        val header = ByteArray(512)
        val buf = ByteArray(65536)
        var pendingLongName: String? = null
        var pendingLongLink: String? = null

        try {
            BufferedInputStream(FileInputStream(tarFile), 65536).use { input ->
                while (true) {
                    if (isCancelled()) throw InterruptedException()
                    val n = readFullyOrEof(input, header)
                    if (n < 512 || header.all { it == 0.toByte() }) break
                    readBytes += n

                    val name = pendingLongName ?: readTarString(header, 0, 100)
                    pendingLongName = null
                    val prefix = readTarString(header, 345, 155)
                    val fullName = if (prefix.isNotEmpty() && !name.startsWith("/")) "$prefix/$name" else name
                    val cleanRel = fullName.trimStart('.', '/').replace('\\', '/')
                    val mode = readTarOctal(header, 100, 8).toInt()
                    val size = readTarOctal(header, 124, 12)
                    val type = header[156].toInt().toChar()
                    val linkTarget = pendingLongLink ?: readTarString(header, 157, 100)
                    pendingLongLink = null

                    if (type == 'L' || type == 'K') {
                        val meta = ByteArray(size.toInt().coerceIn(0, 65536))
                        readExact(input, meta)
                        skipTarPadding(input, size)
                        readBytes += size + ((512 - (size % 512)) % 512)
                        val str = String(meta, StandardCharsets.UTF_8).trimEnd('\u0000', '\n')
                        if (type == 'L') pendingLongName = str else pendingLongLink = str
                        continue
                    }

                    val canonicalRoot = staging.canonicalPath
                    val target = File(staging, cleanRel)
                    val canonicalTarget = target.canonicalPath
                    if (cleanRel.isNotEmpty() && (canonicalTarget == canonicalRoot || canonicalTarget.startsWith("$canonicalRoot/"))) {
                        when (type) {
                            '5' -> target.mkdirs()
                            '2' -> {
                                target.parentFile?.mkdirs()
                                if (target.exists()) target.delete()
                                try {
                                    Os.symlink(linkTarget, target.absolutePath)
                                } catch (_: Exception) {
                                }
                            }
                            '0', '\u0000' -> {
                                target.parentFile?.mkdirs()
                                FileOutputStream(target).use { out ->
                                    var left = size
                                    while (left > 0) {
                                        if (isCancelled()) throw InterruptedException()
                                        val chunk = minOf(buf.size.toLong(), left).toInt()
                                        val got = input.read(buf, 0, chunk)
                                        if (got <= 0) throw IOException("Unexpected EOF in rootfs.tar")
                                        out.write(buf, 0, got)
                                        left -= got
                                        readBytes += got
                                    }
                                }
                                if ((mode and 0x49) != 0) target.setExecutable(true, false)
                            }
                            else -> skipBytes(input, size)
                        }
                    } else if (size > 0) {
                        skipBytes(input, size)
                    }
                    if (type != '0' && type != '\u0000') readBytes += size
                    val pad = (512 - (size % 512)) % 512
                    if (pad > 0) {
                        skipBytes(input, pad)
                        readBytes += pad
                    }
                    onProgress(readBytes.coerceAtMost(total), total)
                }
            }
            if (!File(staging, "Windows/System32/ntdll.dll").isFile) {
                throw IOException("rootfs.tar does not contain Windows/System32/ntdll.dll")
            }
            if (root.exists() && !root.renameTo(backup)) {
                RuntimeEnvironment.deleteTree(root)
            }
            if (!staging.renameTo(root)) {
                if (backup.exists()) backup.renameTo(root)
                throw IOException("Failed to activate imported rootfs")
            }
            if (backup.exists()) RuntimeEnvironment.deleteTree(backup)
            syncGuestAssets(ctx)
            onProgress(total, total)
        } catch (e: Throwable) {
            RuntimeEnvironment.deleteTree(staging)
            throw e
        }
    }

    private fun readFullyOrEof(input: BufferedInputStream, dst: ByteArray): Int {
        var off = 0
        while (off < dst.size) {
            val r = input.read(dst, off, dst.size - off)
            if (r <= 0) break
            off += r
        }
        return off
    }

    private fun readExact(input: BufferedInputStream, dst: ByteArray) {
        if (readFullyOrEof(input, dst) < dst.size) throw IOException("Unexpected EOF in tar header")
    }

    private fun skipBytes(input: BufferedInputStream, count: Long) {
        var left = count
        val scratch = ByteArray(8192)
        while (left > 0) {
            val r = input.read(scratch, 0, minOf(scratch.size.toLong(), left).toInt())
            if (r <= 0) break
            left -= r
        }
    }

    private fun skipTarPadding(input: BufferedInputStream, size: Long) {
        val pad = (512 - (size % 512)) % 512
        if (pad > 0) skipBytes(input, pad)
    }

    private fun readTarString(buf: ByteArray, off: Int, len: Int): String {
        var end = off
        val limit = (off + len).coerceAtMost(buf.size)
        while (end < limit && buf[end] != 0.toByte()) end++
        return String(buf, off, end - off, StandardCharsets.UTF_8)
    }

    private fun readTarOctal(buf: ByteArray, off: Int, len: Int): Long {
        var v = 0L
        val limit = (off + len).coerceAtMost(buf.size)
        var i = off
        while (i < limit && (buf[i] == ' '.code.toByte() || buf[i] == 0.toByte())) i++
        while (i < limit) {
            val ch = buf[i].toInt().toChar()
            if (ch !in '0'..'7') break
            v = (v shl 3) + (ch - '0')
            i++
        }
        return v
    }
}
