package com.example.pocketnt.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import com.example.pocketnt.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

data class WindowsImage(
    val version: String,
    val build: String,
    val language: String,
    val name: String,
    val fileLabel: String,
    val guid: String,
    val culture: String,
    val size: Long,
    val sha256: String,
    val x86Hash: String?
) {
    val url: String = "$SERVER$guid/$build$culture.esd"
    val stem: String = "Windows11-$version-Arm64-$fileLabel"

    override fun toString(): String = "$version, $name"

    fun findLocal(ctx: Context): Uri? {
        val u = queryMediaStore(ctx, pending = false)
        return if (u != null && sizeOf(ctx, u) == size) u else null
    }

    fun partialBytes(ctx: Context): Long {
        val u = queryMediaStore(ctx, pending = true) ?: return 0L
        return sizeOf(ctx, u).coerceAtLeast(0L)
    }

    private fun queryMediaStore(ctx: Context, pending: Boolean): Uri? {
        return try {
            val all = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val query = Bundle().apply {
                putString(
                    ContentResolver.QUERY_ARG_SQL_SELECTION,
                    "relative_path=? AND _display_name LIKE ? AND is_pending=?"
                )
                putStringArray(
                    ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                    arrayOf("$FOLDER/", "$stem%", if (pending) "1" else "0")
                )
                putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
            }
            ctx.contentResolver.query(all, arrayOf(MediaStore.MediaColumns._ID), query, null)?.use { c ->
                while (c.moveToNext()) {
                    val u = ContentUris.withAppendedId(all, c.getLong(0))
                    if (sizeOf(ctx, u) >= 0) return u
                }
            }
            null
        } catch (e: Exception) {
            Log.i(RuntimeEnvironment.TAG, "queryMediaStore failed: ${e.message}")
            null
        }
    }

    suspend fun download(
        ctx: Context,
        flow: DownloadFlow,
        isCancelled: () -> Boolean,
        onProgress: (done: Long, total: Long, waiting: Boolean) -> Unit
    ): Uri = withContext(Dispatchers.IO) {
        var file = queryMediaStore(ctx, pending = true)
        if (file == null) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "$stem.esd")
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(MediaStore.MediaColumns.RELATIVE_PATH, FOLDER)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            file = ctx.contentResolver.insert(
                MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                values
            ) ?: throw IOException(FOLDER)
        }
        val target = file
        ctx.contentResolver.openFileDescriptor(target, "rw")?.use { pfd ->
            var at = pfd.statSize.coerceAtLeast(0L)
            if (at > size) at = 0L
            var moved = System.nanoTime()
            var fails = 0
            while (at < size) {
                if (isCancelled()) throw InterruptedException()
                onProgress(at, size, false)
                val before = at
                try {
                    if (!flow.paid && DownloadFlow.isMetered(ctx)) throw IOException("metered")
                    at = fetchRange(pfd.fileDescriptor, at, isCancelled, onProgress)
                } catch (e: GoneException) {
                    throw e
                } catch (e: FullException) {
                    throw e
                } catch (e: IOException) {
                    Log.i(RuntimeEnvironment.TAG, "download retry: ${e.message}")
                    at = pfd.statSize.coerceIn(0L, size)
                }
                if (at > before) {
                    moved = System.nanoTime()
                    fails = 0
                }
                if (at >= size) break
                if (System.nanoTime() - moved > PATIENCE_NS) throw NoConnectionException()
                var online = DownloadFlow.isOnline(ctx)
                val waitSteps = minOf(150, 15 shl minOf(fails, 4))
                var i = 0
                while (i < waitSteps && !flow.now) {
                    if (isCancelled()) throw InterruptedException()
                    onProgress(at, size, true)
                    Thread.sleep(200)
                    if (i % 5 == 4) {
                        val nowOnline = DownloadFlow.isOnline(ctx)
                        if (online != nowOnline && nowOnline) {
                            online = nowOnline
                            break
                        }
                        online = nowOnline
                    }
                    i++
                }
                flow.now = false
                fails++
            }
            pfd.fileDescriptor.sync()
        } ?: throw IOException(FOLDER)
        target
    }

    private fun fetchRange(
        fd: java.io.FileDescriptor,
        startAt: Long,
        isCancelled: () -> Boolean,
        onProgress: (done: Long, total: Long, waiting: Boolean) -> Unit
    ): Long {
        var at = startAt
        val conn = (URL(url).openConnection() as HttpURLConnection)
        try {
            conn.connectTimeout = 15000
            conn.readTimeout = 15000
            conn.setRequestProperty("User-Agent", "Android")
            conn.setRequestProperty("Accept-Encoding", "identity")
            if (at > 0) conn.setRequestProperty("Range", "bytes=$at-")
            val code = conn.responseCode
            if (code == 403 || code == 404 || code == 410) throw GoneException()
            if (code == 200) at = 0L
            else if (code != 206) throw IOException("status $code")
            if (conn.contentLengthLong != size - at) throw IOException("length ${conn.contentLengthLong}")
            try {
                Os.ftruncate(fd, at)
                Os.lseek(fd, at, OsConstants.SEEK_SET)
            } catch (e: ErrnoException) {
                throw FullException(e)
            }
            conn.inputStream.use { input ->
                val out = FileOutputStream(fd)
                val buf = ByteArray(1 shl 18)
                while (at < size) {
                    val toRead = minOf(buf.size.toLong(), size - at).toInt()
                    val n = input.read(buf, 0, toRead)
                    if (n <= 0) break
                    try {
                        out.write(buf, 0, n)
                    } catch (e: IOException) {
                        throw FullException(e)
                    }
                    at += n
                    if (isCancelled()) throw InterruptedException()
                    onProgress(at, size, false)
                }
            }
            return at
        } finally {
            conn.disconnect()
        }
    }

    suspend fun verifySha256(
        ctx: Context,
        file: Uri,
        isCancelled: () -> Boolean,
        onProgress: (done: Long, total: Long) -> Unit
    ) = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        ctx.contentResolver.openFileDescriptor(file, "r")?.use { pfd ->
            val input = FileInputStream(pfd.fileDescriptor)
            val buf = ByteArray(1 shl 20)
            var at = 0L
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
                at += n
                if (isCancelled()) throw InterruptedException()
                onProgress(at, size)
            }
        } ?: throw IOException()
        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        if (hex != sha256) throw DamagedException()
    }

    class GoneException : IOException("Image no longer available")
    class NoConnectionException : IOException("No connection")
    class DamagedException : IOException("Checksum mismatch")
    class FullException(cause: Throwable) : IOException(cause.message, cause)

    companion object {
        const val VERSION = "26H2"
        const val EDITION = "Professional"
        val FOLDER: String = "${Environment.DIRECTORY_DOWNLOADS}/PocketNT"
        const val ROOT_BYTES = 7_700_000_000L
        private const val SERVER = "http://dl.delivery.mp.microsoft.com/filestreamingservice/files/"
        private const val BUILD_26H2 =
            "26300.10251.261209-2346.26h2_ge_release_svc_refresh_CLIENTCONSUMER_RET_A64FRE_"
        private const val PATIENCE_NS = 30L * 60_000_000_000L

        val ALL: List<WindowsImage> = listOf(
            WindowsImage(VERSION, BUILD_26H2, "en", "English", "English", "a59019b7-e04b-4a43-8182-4b30dbd9e1f2", "en-us", 6439436127L, "72a1aa95966f4b077f97a048dcdbdc09166a9bb0b8a43effd384f3976783c77a", "215df904092c17b0163b94b1d229f285fd09c092"),
            WindowsImage(VERSION, BUILD_26H2, "zh", "简体中文", "Chinese-Simplified", "46ffa33a-ee7f-4ca7-83c8-1505e8816c76", "zh-cn", 6661209114L, "b67c917daca0104ec1c01e35048f569026539d7f4ed082997d9200b7b055a795", "4d15dd8ad1ef6b996fe770ef08284e8205508275"),
            WindowsImage(VERSION, BUILD_26H2, "cs", "Čeština", "Czech", "d92b1ee1-4bbe-4281-b9b6-004e64028c81", "cs-cz", 6340174013L, "e974ab13e42a1ede215644d3866fb3496e52dc906269337e0bc3b2af6393d08e", null),
            WindowsImage(VERSION, BUILD_26H2, "de", "Deutsch", "German", "a5341bd8-e05a-461c-931a-7191a97b8cff", "de-de", 6469342677L, "f3edbd771e9999ba9ad546b6f67d8064c3f1275866fad9bdcbcd770a0b09d082", null),
            WindowsImage(VERSION, BUILD_26H2, "es", "Español", "Spanish", "c28d1a93-6df8-48e5-b904-a8d0d7d6aa4f", "es-es", 6472373109L, "ac16534403a3ffd83823090d0eed03b4f7db6ee8ea6d0fe9c90bb344603a97ac", "174cd1b8e1a9ed4d38221850d11f448d3180c656"),
            WindowsImage(VERSION, BUILD_26H2, "fr", "Français", "French", "5957d0b6-ace4-4fb7-91d8-030be41ec3dc", "fr-fr", 6489542634L, "a5df3a17177b51e7448dd14daa98b5a2e471bd10355f49e9c50106ebb4e72323", null),
            WindowsImage(VERSION, BUILD_26H2, "it", "Italiano", "Italian", "b493fa05-4ff4-48d3-8b3c-c64d9caabaf0", "it-it", 6374838915L, "5ec780825ed3d7b1380c446d849beb4ace7f30486cdb645ff1c678322e99c582", null),
            WindowsImage(VERSION, BUILD_26H2, "nl", "Nederlands", "Dutch", "221af3d8-60f4-4b57-ab72-0d2ac96f2302", "nl-nl", 6336109980L, "cfc6595e4ca10a4e924056151dc30236b07361fc2a5505eb24ec4515656740b8", null),
            WindowsImage(VERSION, BUILD_26H2, "pl", "Polski", "Polish", "1cfacdf1-461a-46dc-85e5-3525163417a0", "pl-pl", 6369858361L, "65fbe204df1e8ae1a985dc5d989757803cbfbac5c073ada3e1bf1a1a7d8c23c4", null),
            WindowsImage(VERSION, BUILD_26H2, "pt", "Português (Brasil)", "Portuguese-Brazil", "a88db6c5-2f70-4f5e-8d0f-ac2d045622e4", "pt-br", 6418435708L, "703d180e7926c5f8925437f409908ed5168343c4369187a2a384d568e7796f4b", null),
            WindowsImage(VERSION, BUILD_26H2, "ro", "Română", "Romanian", "bad3e093-79e6-4e07-bb73-f28bc27b1e5f", "ro-ro", 6292128484L, "33364f7b034f7ea403fd6fd42314ff755196d8c352dfa008063e2d08ce4857be", null),
            WindowsImage(VERSION, BUILD_26H2, "tr", "Türkçe", "Turkish", "79dc69d6-8580-4965-b023-f091077d6696", "tr-tr", 6351591531L, "a89b36e5f53dbf3a81fa53f565be3b677870065ec876894d2a651bdb7cfe4896", null),
            WindowsImage(VERSION, BUILD_26H2, "ru", "Русский", "Russian", "be2c279f-ab4e-424e-8e25-4267630d575b", "ru-ru", 6404653397L, "d9d61be7bc21bfd3150a61bbbaf0207acd4320783191d7ae966bb611f0c8cee4", null),
            WindowsImage(VERSION, BUILD_26H2, "uk", "Українська", "Ukrainian", "9d89dfaf-70d5-461e-b036-18877d0acb77", "uk-ua", 6338432100L, "eaa6eeb71b622603cbf01f8aa12fe6e94c74a848b26137a08ce9ca955300adb3", null),
            WindowsImage(VERSION, BUILD_26H2, "th", "ไทย", "Thai", "2a1acf89-fc64-4fcf-a79d-6752d9fc0dd5", "th-th", 6351661769L, "f66209077f76c5a3bc8bffffb0e2a4bf5f677ef52e0ff93580c6ebbe1fd63bd0", null),
            WindowsImage(VERSION, BUILD_26H2, "ar", "العربية", "Arabic", "de43fd8e-d02d-4b22-be2e-6fa35c8bc643", "ar-sa", 6404823326L, "718d317583ab6503a5bb588c8a299886cc4dc0e3358687e8f08dc6d822d994b6", null),
            WindowsImage(VERSION, BUILD_26H2, "ja", "日本語", "Japanese", "bafa0a96-ff13-47cd-bc61-bae4222b259c", "ja-jp", 6563094951L, "03da463568f6b75b148de76ea78956222dcb8ad4bffd6c3e7d9118537a699f95", null),
            WindowsImage(VERSION, BUILD_26H2, "ko", "한국어", "Korean", "9c068c8a-3956-42f8-a3cd-fdcab3b80e42", "ko-kr", 6378238619L, "23a47a31e87698c77409a1d4f1fa5d564be7099dc898ad6e6e3cd630301ae62c", null),
            WindowsImage(VERSION, BUILD_26H2, "zh-Hant", "繁體中文", "Chinese-Traditional", "b5ffe614-0f60-46e5-9374-e6ebfe4873c2", "zh-tw", 6558194981L, "982b22a43059c6800b8026e8b1ca1942b3a97663843d2fab0ee23151b690e757", null)
        )

        fun ofSize(size: Long): WindowsImage? = ALL.firstOrNull { it.size == size }

        fun of(language: String): WindowsImage = ALL.firstOrNull { it.language == language } ?: ALL[0]

        fun of(locale: Locale): WindowsImage {
            val script = localeScript(locale)
            return of(if (script == "Hant") "zh-Hant" else locale.language)
        }

        fun localeScript(locale: Locale): String {
            if (locale.script.isNotEmpty() || locale.language != "zh") return locale.script
            return if (locale.country in listOf("TW", "HK", "MO")) "Hant" else "Hans"
        }

        fun sizeOf(ctx: Context, uri: Uri): Long {
            return try {
                ctx.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
            } catch (_: Exception) {
                -1L
            }
        }

        fun deleteUri(ctx: Context, uri: Uri) {
            try {
                ctx.contentResolver.delete(uri, null, null)
            } catch (e: SecurityException) {
                Log.i(RuntimeEnvironment.TAG, "not deleted: $e")
            }
        }

        fun publish(ctx: Context, uri: Uri) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            ctx.contentResolver.update(uri, values, null, null)
        }

        fun formatGb(bytes: Long): String = String.format(Locale.getDefault(), "%.1f GB", bytes / 1e9)
    }
}

class DownloadFlow {
    @Volatile var now: Boolean = false
    @Volatile var paid: Boolean = false
    @Volatile private var at: Long = -1L
    @Volatile private var moved: Long = SystemClock.elapsedRealtime()
    private val seen = ArrayDeque<Pair<Long, Long>>()

    fun update(done: Long) {
        if (done == at) return
        at = done
        moved = SystemClock.elapsedRealtime()
    }

    fun stalled(): Boolean = SystemClock.elapsedRealtime() - moved > STALLED_MS

    fun look() {
        val t = SystemClock.elapsedRealtime()
        val done = at
        if (done < 0) return
        if (seen.isNotEmpty() && (done < seen.last().second || stalled())) seen.clear()
        seen.addLast(t to done)
        while (seen.isNotEmpty() && t - seen.first().first > WINDOW_MS) seen.removeFirst()
    }

    fun speedBytesPerSec(): Long {
        if (seen.size < 3) return -1L
        val a = seen.first()
        val b = seen.last()
        return (b.second - a.second) * 1000L / maxOf(1L, b.first - a.first)
    }

    fun speedText(): String {
        val s = speedBytesPerSec()
        return if (s <= 0 || stalled()) "" else String.format(Locale.getDefault(), " · %.1f MB/s", s / 1e6)
    }

    fun problemResId(ctx: Context): Int? {
        if (stalled()) return if (isOnline(ctx)) R.string.net_silent else R.string.net_none
        return if (seen.size >= 9 && speedBytesPerSec() < WEAK_BPS) R.string.net_weak else null
    }

    companion object {
        private const val STALLED_MS = 4000L
        private const val WINDOW_MS = 10000L
        private const val WEAK_BPS = 300_000L

        fun isOnline(ctx: Context): Boolean {
            val cm = ctx.getSystemService(ConnectivityManager::class.java)
            return cm?.activeNetwork != null
        }

        fun isMetered(ctx: Context): Boolean {
            val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
            return cm.activeNetwork != null && cm.isActiveNetworkMetered
        }
    }
}
