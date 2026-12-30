package com.example.pocketnt.data

import android.app.ActivityManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.io.RandomAccessFile
import java.io.StringWriter
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.regex.Pattern

object ReportBuilder {
    const val NEW_ISSUE_URL = "https://github.com/${UpdatesChecker.REPO}/issues/new"
    private const val HEAD_BYTES = 6000
    private const val TAIL_BYTES = 14000
    private const val MAX_FILE_SLICE = 3 shl 20

    private const val REST = "[^\"'<>|\\r\\n]*"
    private val WEB = Pattern.compile("(?i)(https?|ftp)://[^\\s\"'<>]*")
    private val MAIL = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.-]+")
    private val OWN = Pattern.compile("(?i)(Users[\\\\/]+user[\\\\/]+(?:Desktop|Documents|Downloads|Pictures|Music|Videos))[\\\\/]$REST")
    private val DRIVE = Pattern.compile("(?i)\\bD:[\\\\/]$REST")
    private val STORAGE = Pattern.compile("(/storage/emulated/\\d+|/sdcard)/$REST")

    fun buildText(ctx: Context, prefs: PreferencesRepository, gpu: GpuStatus): String {
        val am = ctx.getSystemService(ActivityManager::class.java)
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val metrics = ctx.resources.displayMetrics
        val localeTag = ctx.resources.configuration.locales[0].toLanguageTag()

        val sb = StringBuilder()
        appendLine(sb, "PocketNT", "${UpdatesChecker.currentVersion(ctx)}, in $localeTag")
        appendLine(sb, "Phone", "${phoneName()}, ${RuntimeEnvironment.socName()}")
        appendLine(sb, "Android", "${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}), patch ${Build.VERSION.SECURITY_PATCH}, ${Build.DISPLAY}")
        appendLine(sb, "Linux", "${System.getProperty("os.version")}, pages of ${RuntimeEnvironment.pageSizeBytes()}")
        appendLine(sb, "Memory", "${formatGb(memInfo.availMem)} free of ${formatGb(memInfo.totalMem)}${if (memInfo.lowMemory) ", low" else ""}")
        appendLine(sb, "Storage", "${formatGb(RuntimeEnvironment.availableStorageBytes(ctx))} free")
        appendLine(sb, "Screen", "${metrics.widthPixels} x ${metrics.heightPixels}, ${metrics.densityDpi} dpi")
        val installed = RuntimeEnvironment.isInstalled(ctx)
        appendLine(
            sb,
            "Windows",
            if (!installed) "not installed"
            else "${prefs.windowsVersion}, ${prefs.windowsLanguage ?: "?"}"
        )
        appendLine(
            sb,
            "Runtime",
            "kernel=${if (RuntimeEnvironment.hasNativeKernel(ctx)) "present" else "missing"}, " +
                "setup=${if (RuntimeEnvironment.hasNativeSetup(ctx)) "present" else "missing"}"
        )
        val setupStory = prefs.setupStory
        if (setupStory.isNotEmpty() && setupStory != "done") {
            appendLine(sb, "Setup", setupStory)
        }
        sb.append("\nGraphics\n").append(gpu.rawOutput).append('\n')

        val crash = readCrashFile(ctx)
        if (crash.isNotEmpty()) {
            sb.append("\nThe app ended before\n").append(crash)
        }
        val logText = readTrimmedLog(RuntimeEnvironment.logFile(ctx))
        if (logText.isNotEmpty()) {
            sb.append("\nLog\n").append(logText)
        }
        return scrubPrivacy(sb.toString().trim())
    }

    suspend fun saveFullReport(
        ctx: Context,
        summaryReport: String
    ): Pair<Uri?, String> = withContext(Dispatchers.IO) {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
        val model = Build.MODEL.replace(Regex("[^A-Za-z0-9-]+"), "-")
        val fileName = "PocketNT-${UpdatesChecker.currentVersion(ctx)}-$model-$stamp.txt"
        return@withContext try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                put(MediaStore.MediaColumns.RELATIVE_PATH, WindowsImage.FOLDER)
            }
            val uri = ctx.contentResolver.insert(
                MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                values
            ) ?: return@withContext (null to fileName)
            ctx.contentResolver.openOutputStream(uri)?.use { outStream ->
                BufferedWriter(OutputStreamWriter(outStream, StandardCharsets.UTF_8)).use { writer ->
                    writer.write(summaryReport)
                    for (i in 0 until RuntimeEnvironment.LOG_COUNT) {
                        val f = RuntimeEnvironment.logFile(ctx, i)
                        if (!f.isFile) continue
                        val label = if (i == 0) "the last start" else "started $i before that"
                        writer.write("\n\n======== Windows, $label ========\n")
                        copyScrubbed(FileInputStream(f), f.length(), writer)
                    }
                    writer.write("\n\n======== Android ========\n")
                    try {
                        val logcat = ProcessBuilder("logcat", "-d", "-t", "1500", "-v", "time")
                            .redirectErrorStream(true)
                            .start()
                        copyScrubbed(logcat.inputStream, 0L, writer)
                    } catch (_: Exception) {
                        writer.write("(logcat unavailable)\n")
                    }
                    writer.flush()
                }
            }
            uri to fileName
        } catch (_: Exception) {
            null to fileName
        }
    }

    fun issueFormUrl(
        ctx: Context,
        prefs: PreferencesRepository,
        gpu: GpuStatus,
        title: String,
        isProgramIssue: Boolean
    ): String {
        val phone = "${phoneName()}, Android ${Build.VERSION.RELEASE}"
        val lang = prefs.windowsLanguage.orEmpty()
        val version = UpdatesChecker.currentVersion(ctx) +
            if (lang.isEmpty()) "" else ", Windows ${prefs.windowsVersion} $lang"
        return Uri.parse(NEW_ISSUE_URL).buildUpon()
            .appendQueryParameter("template", if (isProgramIssue) "program.yml" else "device.yml")
            .apply {
                if (title.isNotBlank()) appendQueryParameter("title", title.trim())
                if (isProgramIssue) {
                    appendQueryParameter("version", "$version, $phone")
                } else {
                    appendQueryParameter("phone", phone)
                    appendQueryParameter("chip", "${RuntimeEnvironment.socName()}, ${gpu.name}")
                    appendQueryParameter("version", version)
                }
            }.build().toString()
    }

    fun scrubPrivacy(input: String): String {
        var s = input
        if (s.contains("://")) s = WEB.matcher(s).replaceAll("$1://...")
        if (s.indexOf('@') >= 0) s = MAIL.matcher(s).replaceAll("...@...")
        if (s.indexOf(':') >= 0 || s.indexOf('\\') >= 0 || s.indexOf('/') >= 0) {
            if (s.contains("user", ignoreCase = true)) s = OWN.matcher(s).replaceAll("$1/...")
            if (s.contains("d:", ignoreCase = true)) s = DRIVE.matcher(s).replaceAll("D:/...")
            if (s.contains("/storage/") || s.contains("/sdcard")) s = STORAGE.matcher(s).replaceAll("$1/...")
        }
        return s
    }

    fun installCrashHandler(ctx: Context) {
        val file = crashFile(ctx)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        val version = UpdatesChecker.currentVersion(ctx)
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            val sw = StringWriter()
            e.printStackTrace(PrintWriter(sw))
            val text = "$version, ${thread.name}: $sw".take(6000)
            try {
                Files.write(file.toPath(), text.toByteArray(StandardCharsets.UTF_8))
            } catch (_: Exception) {
            }
            previous?.uncaughtException(thread, e)
        }
    }

    fun readTrimmedLog(file: File): String {
        if (!file.isFile) return ""
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val size = raf.length()
                if (size <= HEAD_BYTES + TAIL_BYTES) {
                    val buf = ByteArray(size.toInt())
                    raf.readFully(buf)
                    return String(buf, StandardCharsets.UTF_8)
                }
                val headBuf = ByteArray(HEAD_BYTES)
                raf.readFully(headBuf)
                val head = String(headBuf, StandardCharsets.UTF_8)
                val tailBuf = ByteArray(TAIL_BYTES)
                raf.seek(size - TAIL_BYTES)
                raf.readFully(tailBuf)
                val tail = String(tailBuf, StandardCharsets.UTF_8)
                "$head\n... ${size - HEAD_BYTES - TAIL_BYTES} bytes omitted ...\n$tail"
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun copyScrubbed(input: InputStream, totalSize: Long, writer: BufferedWriter) {
        BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { br ->
            var at = 0L
            var skipped = 0L
            while (true) {
                val line = br.readLine() ?: break
                at += line.length + 1
                if (totalSize > 0 && at > MAX_FILE_SLICE && at < totalSize - MAX_FILE_SLICE) {
                    skipped++
                    continue
                }
                if (skipped > 0) {
                    writer.write("... $skipped lines left out\n")
                    skipped = 0
                }
                writer.write(scrubPrivacy(line))
                writer.write("\n")
            }
        }
    }

    private fun appendLine(sb: StringBuilder, key: String, value: String) {
        sb.append(String.format(Locale.ROOT, "%-9s%s\n", key, value))
    }

    private fun phoneName(): String {
        return if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) Build.MODEL
        else "${Build.MANUFACTURER} ${Build.MODEL}"
    }

    private fun formatGb(bytes: Long): String = String.format(Locale.ROOT, "%.1f GB", bytes / 1e9)

    private fun crashFile(ctx: Context): File = File(ctx.filesDir, "crash.txt")

    private fun readCrashFile(ctx: Context): String {
        val f = crashFile(ctx)
        return if (f.isFile) try {
            String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            ""
        } else ""
    }
}
