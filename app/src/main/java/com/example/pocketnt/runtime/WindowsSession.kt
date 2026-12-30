package com.example.pocketnt.runtime

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.os.BatteryManager
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.util.Log
import android.view.Surface
import com.example.pocketnt.data.DisplaySettings
import com.example.pocketnt.data.RuntimeEnvironment
import com.example.pocketnt.data.SetupRunner
import com.example.pocketnt.data.WindowsFeatures
import com.example.pocketnt.service.SessionService
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.math.roundToInt

class WindowsSession(
    private val ctx: Context,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onShellReady()
        fun onSessionEnded(restart: Boolean)
        fun onOpenMenu()
        fun onCursorUpdated(x: Int, y: Int, buttons: Int, captured: Boolean, shape: Int)
        fun onWindowCountChanged(count: Int)
        fun onKeepScreenOnRequested(keepOn: Boolean)
        fun onAppsListMaybeUpdated()
        fun onError(message: String)
    }

    private val writeLock = Any()
    private val frameLock = Any()

    @Volatile private var running = false
    @Volatile private var processPid = -1
    @Volatile private var socketFd = -1
    @Volatile private var stdoutPfd: ParcelFileDescriptor? = null

    private var framePtr = 0L
    private var frameSizeBytes = 0L
    private var frameW = 0
    private var frameH = 0
    private var frameStride = 0
    private var frameOffset = 0

    @Volatile private var activeSurface: Surface? = null
    @Volatile private var viewWidth = 1280
    @Volatile private var viewHeight = 720
    @Volatile var guestWidth = 1280
        private set
    @Volatile var guestHeight = 720
        private set
    @Volatile var cursorX = 640
        private set
    @Volatile var cursorY = 360
        private set
    @Volatile private var pointerCaptured = false
    @Volatile private var lastThemeStr = "dark"
    @Volatile private var lastEdgePx = 0
    @Volatile private var lastWindowsClipboard = ""

    private val clipboard = ctx.getSystemService(ClipboardManager::class.java)

    val isRunning: Boolean
        get() = running && processPid > 0

    fun start(
        settings: DisplaySettings,
        featureStates: Map<String, Boolean>,
        gpuDisabled: Boolean,
        edgePx: Int,
        isSystemNight: Boolean,
        initialSurfaceW: Int,
        initialSurfaceH: Int,
        densityDpi: Int
    ): Boolean {
        if (running) return true
        val kernel = RuntimeEnvironment.kernelBinary(ctx)
        if (!kernel.exists() || !NativeBridge.isLoaded) {
            callbacks.onError("Native kernel (libpocketnt.so / libpntjni.so) is not bundled in this build.")
            return false
        }
        if (!RuntimeEnvironment.isInstalled(ctx)) {
            callbacks.onError("Windows 11 is not installed yet.")
            return false
        }

        RuntimeEnvironment.rotateLogs(ctx)
        SetupRunner.syncGuestAssets(ctx)

        val root = RuntimeEnvironment.rootDir(ctx)
        val logFile = RuntimeEnvironment.logFile(ctx)
        val (gw, gh, dpi) = computeGuestGeometry(settings, initialSurfaceW, initialSurfaceH, densityDpi)
        guestWidth = gw
        guestHeight = gh
        cursorX = gw / 2
        cursorY = gh / 2
        lastEdgePx = edgePx
        lastThemeStr = resolveTheme(settings.themeMode, isSystemNight)

        val socketName = "pocketnt.${android.os.Process.myPid()}.${sSeq.incrementAndGet()}"
        val env = mutableListOf(
            "PATH=/system/bin",
            "POCKETNT_ROOT=${root.absolutePath}",
            "POCKETNT_SCREEN_SIZE=${gw}x${gh}",
            "POCKETNT_DPI=$dpi",
            "POCKETNT_GPU=${if (gpuDisabled) "0" else "1"}",
            "POCKETNT_GPU_CACHE=${root.absolutePath}.pipelines",
            "POCKETNT_SERVICES=${WindowsFeatures.buildEnvString(featureStates)}",
            "POCKETNT_PRIVATE_GROUP=1",
            "TZ=${TimeZone.getDefault().id}"
        )

        val args = arrayOf(
            "--root", root.absolutePath,
            "--log", logFile.absolutePath,
            "--session", socketName
        )

        val spawned = NativeBridge.nativeSpawnProcess(
            exePath = kernel.absolutePath,
            args = args,
            env = env.toTypedArray(),
            stdinFd = -1
        )
        if (spawned == null || spawned[0] <= 0) {
            callbacks.onError("Failed to launch PocketNT kernel.")
            return false
        }

        processPid = spawned[0]
        stdoutPfd = ParcelFileDescriptor.adoptFd(spawned[1])
        running = true
        SessionService.start(ctx)

        thread(name = "pnt-stdout") {
            drainKernelOutput()
        }
        thread(name = "pnt-session") {
            connectAndServe(socketName, gw, gh, dpi, edgePx, lastThemeStr)
        }
        return true
    }

    fun attachSurface(surface: Surface?, w: Int, h: Int, settings: DisplaySettings, densityDpi: Int, edgePx: Int, isNight: Boolean) {
        if (w > 0 && h > 0) {
            viewWidth = w
            viewHeight = h
        }
        activeSurface = surface
        if (surface != null) {
            blitCurrentFrame()
            if (running && socketFd >= 0 && w >= 200 && h >= 200) {
                val (gw, gh, dpi) = computeGuestGeometry(settings, w, h, densityDpi)
                if (gw != guestWidth || gh != guestHeight) {
                    guestWidth = gw
                    guestHeight = gh
                    sendLine("z $gw $gh $dpi")
                }
                val theme = resolveTheme(settings.themeMode, isNight)
                if (edgePx != lastEdgePx || theme != lastThemeStr) {
                    lastEdgePx = edgePx
                    lastThemeStr = theme
                    sendLine("r\tpntshell.exe\tedge\t$edgePx\t$theme")
                }
            }
        }
    }

    fun updateDisplaySettings(settings: DisplaySettings, densityDpi: Int, edgePx: Int, isNight: Boolean) {
        if (!running || socketFd < 0) return
        val (gw, gh, dpi) = computeGuestGeometry(settings, viewWidth, viewHeight, densityDpi)
        if (gw != guestWidth || gh != guestHeight) {
            guestWidth = gw
            guestHeight = gh
            sendLine("z $gw $gh $dpi")
        }
        val theme = resolveTheme(settings.themeMode, isNight)
        if (edgePx != lastEdgePx || theme != lastThemeStr) {
            lastEdgePx = edgePx
            lastThemeStr = theme
            sendLine("r\tpntshell.exe\tedge\t$edgePx\t$theme")
        }
    }

    fun mapViewToGuest(viewX: Float, viewY: Float): Pair<Int, Int> {
        val vw = viewWidth.coerceAtLeast(1)
        val vh = viewHeight.coerceAtLeast(1)
        val gx = ((viewX / vw) * guestWidth).roundToInt().coerceIn(0, (guestWidth - 1).coerceAtLeast(0))
        val gy = ((viewY / vh) * guestHeight).roundToInt().coerceIn(0, (guestHeight - 1).coerceAtLeast(0))
        return gx to gy
    }

    fun sendMouseAtView(viewX: Float, viewY: Float, buttons: Int) {
        val (gx, gy) = mapViewToGuest(viewX, viewY)
        sendMouseAbsolute(gx, gy, buttons)
    }

    fun sendMouseAbsolute(gx: Int, gy: Int, buttons: Int) {
        val cx = gx.coerceIn(0, (guestWidth - 1).coerceAtLeast(0))
        val cy = gy.coerceIn(0, (guestHeight - 1).coerceAtLeast(0))
        cursorX = cx
        cursorY = cy
        sendLine("m $cx $cy $buttons")
    }

    fun sendMouseDelta(dx: Int, dy: Int, buttons: Int) {
        val cx = (cursorX + dx).coerceIn(0, (guestWidth - 1).coerceAtLeast(0))
        val cy = (cursorY + dy).coerceIn(0, (guestHeight - 1).coerceAtLeast(0))
        cursorX = cx
        cursorY = cy
        if (pointerCaptured) {
            sendLine("m $cx $cy $buttons $dx $dy")
        } else {
            sendLine("m $cx $cy $buttons")
        }
    }

    fun sendWheel(delta: Int, horizontal: Boolean = false) {
        sendLine("${if (horizontal) 'h' else 'w'} $delta")
    }

    fun sendKey(vk: Int, down: Boolean, ch: Int = 0) {
        if (vk <= 0) return
        sendLine("k $vk ${if (down) 1 else 0} $ch")
    }

    fun sendText(text: String) {
        if (text.isEmpty()) return
        val sanitized = text.replace("\r", "")
        for (line in sanitized.split('\n')) {
            if (line.isNotEmpty()) sendLine("t $line")
        }
    }

    fun syncClipboardFromAndroid() {
        val text = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.text?.toString() ?: return
        if (text.isEmpty() || text == lastWindowsClipboard || text.length > 100_000) return
        val escaped = text.replace("\\", "\\\\").replace("\r", "").replace("\n", "\\n")
        sendLine("p $escaped")
    }

    fun launchProgram(program: String, vararg args: String) {
        val parts = listOf("r", program) + args.toList()
        sendLine(parts.joinToString("\t"))
    }

    fun requestShutdown(restart: Boolean = false) {
        launchProgram("pntshell.exe", if (restart) "restart" else "shutdown")
    }

    fun stop() {
        val wasRunning = running
        running = false
        val pid = processPid
        processPid = -1

        val sfd = socketFd
        socketFd = -1
        if (sfd >= 0) NativeBridge.nativeCloseFd(sfd)

        try {
            stdoutPfd?.close()
        } catch (_: Exception) {
        }
        stdoutPfd = null

        if (pid > 0) {
            NativeBridge.nativeKillProcess(pid, 15)
            Thread.sleep(60)
            NativeBridge.nativeKillProcess(pid, 9)
            NativeBridge.nativeWaitProcess(pid, true)
        }

        unmapFrame()
        SessionService.stop(ctx)
        if (wasRunning) {
            Log.i(RuntimeEnvironment.TAG, "Windows session stopped")
        }
    }

    private fun connectAndServe(
        socketName: String,
        gw: Int,
        gh: Int,
        dpi: Int,
        edgePx: Int,
        theme: String
    ) {
        var fd = -1
        for (attempt in 0 until 80) {
            if (!running) return
            fd = NativeBridge.nativeConnectAbstractSocket(socketName)
            if (fd >= 0) break
            Thread.sleep(50)
        }
        if (fd < 0) {
            if (running) {
                callbacks.onError("Could not connect to PocketNT display socket.")
                stop()
                callbacks.onSessionEnded(false)
            }
            return
        }
        socketFd = fd

        sendLine("z $gw $gh $dpi")
        sendLine("r\tpntshell.exe\tedge\t$edgePx\t$theme")
        sendInitialSystemState()

        val lineBuf = ByteArrayOutputStream(512)
        val outFd = IntArray(1)
        var pendingRestart = false

        while (running) {
            outFd[0] = -1
            val chunk = NativeBridge.nativeReadSocketChunk(fd, outFd) ?: break
            var ancillaryFd = outFd[0]
            for (b in chunk) {
                if (b == '\n'.code.toByte()) {
                    val line = lineBuf.toString(StandardCharsets.UTF_8.name())
                    lineBuf.reset()
                    val restart = handleLine(line, ancillaryFd)
                    ancillaryFd = -1
                    if (restart != null) {
                        pendingRestart = restart
                    }
                } else if (b != '\r'.code.toByte()) {
                    lineBuf.write(b.toInt())
                }
            }
            if (ancillaryFd >= 0) {
                NativeBridge.nativeCloseFd(ancillaryFd)
            }
        }

        if (running) {
            stop()
            callbacks.onSessionEnded(pendingRestart)
        }
    }

    private fun handleLine(line: String, ancillaryFd: Int): Boolean? {
        if (line.isEmpty()) {
            if (ancillaryFd >= 0) NativeBridge.nativeCloseFd(ancillaryFd)
            return null
        }
        when (line[0]) {
            'f' -> {
                val parts = line.substring(2).trim().split(' ')
                if (parts.size >= 4 && ancillaryFd >= 0) {
                    val w = parts[0].toIntOrNull() ?: 0
                    val h = parts[1].toIntOrNull() ?: 0
                    val stride = parts[2].toIntOrNull() ?: 0
                    val offset = parts[3].toIntOrNull() ?: 0
                    val totalBytes = offset.toLong() + stride.toLong() * h.toLong()
                    val mapped = if (w > 0 && h > 0 && totalBytes > 0) {
                        NativeBridge.nativeMapFrameBuffer(ancillaryFd, totalBytes)
                    } else 0L
                    NativeBridge.nativeCloseFd(ancillaryFd)
                    if (mapped != 0L) {
                        synchronized(frameLock) {
                            unmapFrameLocked()
                            framePtr = mapped
                            frameSizeBytes = totalBytes
                            frameW = w
                            frameH = h
                            frameStride = stride
                            frameOffset = offset
                        }
                        blitCurrentFrame()
                    }
                } else if (ancillaryFd >= 0) {
                    NativeBridge.nativeCloseFd(ancillaryFd)
                }
            }
            'd' -> {
                if (ancillaryFd >= 0) NativeBridge.nativeCloseFd(ancillaryFd)
                blitCurrentFrame()
                sendLine("g")
            }
            'h' -> {
                if (ancillaryFd >= 0) NativeBridge.nativeCloseFd(ancillaryFd)
                callbacks.onShellReady()
                callbacks.onAppsListMaybeUpdated()
            }
            'c' -> {
                if (ancillaryFd >= 0) NativeBridge.nativeCloseFd(ancillaryFd)
                val p = line.substring(2).trim().split(' ')
                if (p.size >= 3) {
                    val x = p[0].toIntOrNull() ?: cursorX
                    val y = p[1].toIntOrNull() ?: cursorY
                    val btn = p[2].toIntOrNull() ?: 0
                    cursorX = x
                    cursorY = y
                    callbacks.onCursorUpdated(x, y, btn, pointerCaptured, 1)
                }
            }
            'm' -> {
                if (ancillaryFd >= 0) NativeBridge.nativeCloseFd(ancillaryFd)
                val held = line.substring(2).trim().toIntOrNull() == 1
                pointerCaptured = held
                callbacks.onCursorUpdated(cursorX, cursorY, 0, held, 1)
            }
            'n' -> {
                if (ancillaryFd >= 0) NativeBridge.nativeCloseFd(ancillaryFd)
                val count = line.substring(2).trim().toIntOrNull() ?: 0
                callbacks.onWindowCountChanged(count)
            }
            'y' -> {
                if (ancillaryFd >= 0) NativeBridge.nativeCloseFd(ancillaryFd)
                val need = line.substring(2).trim().toIntOrNull() == 1
                callbacks.onKeepScreenOnRequested(need)
            }
            'p' -> {
                if (ancillaryFd >= 0) NativeBridge.nativeCloseFd(ancillaryFd)
                val raw = if (line.length > 2) line.substring(2) else ""
                val text = unescapeText(raw)
                lastWindowsClipboard = text
                try {
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Windows", text))
                } catch (_: Exception) {
                }
            }
            's' -> {
                if (ancillaryFd >= 0) NativeBridge.nativeCloseFd(ancillaryFd)
                handleHostAction(if (line.length > 2) line.substring(2) else "")
            }
            'x' -> {
                if (ancillaryFd >= 0) NativeBridge.nativeCloseFd(ancillaryFd)
                val restart = line.substring(2).trim().toIntOrNull() == 1
                return restart
            }
            else -> {
                if (ancillaryFd >= 0) NativeBridge.nativeCloseFd(ancillaryFd)
            }
        }
        return null
    }

    private fun handleHostAction(payload: String) {
        val tab = payload.indexOf('\t')
        val space = payload.indexOf(' ')
        val sep = when {
            tab >= 0 && space >= 0 -> minOf(tab, space)
            tab >= 0 -> tab
            else -> space
        }
        val verb = (if (sep >= 0) payload.substring(0, sep) else payload).trim()
        val arg = (if (sep >= 0) payload.substring(sep + 1) else "").trim()
        when (verb) {
            "menu" -> callbacks.onOpenMenu()
            "open", "share" -> openOrShareFromWindows(verb, arg)
        }
    }

    private fun openOrShareFromWindows(verb: String, winPath: String) {
        try {
            val cleaned = winPath.trim('"')
            if (cleaned.startsWith("http://", true) || cleaned.startsWith("https://", true) || cleaned.startsWith("mailto:", true)) {
                val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(cleaned)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(intent)
                return
            }
            if (cleaned.length >= 3 && cleaned[1] == ':' && (cleaned[0] == 'C' || cleaned[0] == 'c')) {
                val rel = cleaned.substring(3).replace('\\', '/')
                val root = RuntimeEnvironment.rootDir(ctx).canonicalFile
                val target = File(root, rel).canonicalFile
                if (!target.path.startsWith(root.path + File.separator) || !target.isFile) return
                val authority = "${ctx.packageName}.documents"
                val uri = DocumentsContract.buildDocumentUri(authority, target.relativeTo(root).path)
                val intent = Intent(if (verb == "share") Intent.ACTION_SEND else Intent.ACTION_VIEW).apply {
                    if (verb == "share") {
                        putExtra(Intent.EXTRA_STREAM, uri)
                        type = "*/*"
                    } else {
                        setDataAndType(uri, "*/*")
                    }
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                ctx.startActivity(Intent.createChooser(intent, target.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        } catch (e: Exception) {
            Log.w(RuntimeEnvironment.TAG, "openOrShareFromWindows failed: ${e.message}")
        }
    }

    private fun blitCurrentFrame() {
        val surface = activeSurface ?: return
        if (!surface.isValid) return
        synchronized(frameLock) {
            if (framePtr == 0L || frameW <= 0 || frameH <= 0) return
            NativeBridge.nativeBlitToSurface(framePtr, frameOffset, frameW, frameH, frameStride, surface)
        }
    }

    private fun unmapFrame() {
        synchronized(frameLock) {
            unmapFrameLocked()
        }
    }

    private fun unmapFrameLocked() {
        if (framePtr != 0L && frameSizeBytes > 0L) {
            NativeBridge.nativeUnmapFrameBuffer(framePtr, frameSizeBytes)
        }
        framePtr = 0L
        frameSizeBytes = 0L
        frameW = 0
        frameH = 0
        frameStride = 0
        frameOffset = 0
    }

    private fun sendInitialSystemState() {
        try {
            val bm = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (bm != null) {
                val level = bm.getIntExtra(BatteryManager.EXTRA_LEVEL, 100).coerceIn(0, 100)
                val scale = bm.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                val pct = (level * 100 / scale).coerceIn(0, 100)
                val status = bm.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val plugged = bm.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                val batterySource = if (!plugged && status != BatteryManager.BATTERY_STATUS_CHARGING) 0x100 else 0x200
                sendLine("B ${pct or batterySource}")
            }
            val cm = ctx.getSystemService(ConnectivityManager::class.java)
            val online = cm?.activeNetwork != null
            sendLine("N ${if (online) 1 else 0}")
        } catch (_: Exception) {
        }
    }

    private fun sendLine(line: String) {
        val fd = socketFd
        if (fd < 0) return
        val bytes = (line + "\n").toByteArray(StandardCharsets.UTF_8)
        synchronized(writeLock) {
            if (socketFd >= 0) {
                NativeBridge.nativeWriteSocket(socketFd, bytes)
            }
        }
    }

    private fun drainKernelOutput() {
        try {
            stdoutPfd?.use { pfd ->
                BufferedReader(InputStreamReader(FileInputStream(pfd.fileDescriptor), StandardCharsets.UTF_8)).use { br ->
                    while (true) {
                        val line = br.readLine() ?: break
                        Log.i(RuntimeEnvironment.TAG, line)
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun unescapeText(s: String): String {
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length) {
                i++
                if (s[i] == 'n') sb.append('\n') else sb.append(s[i])
            } else {
                sb.append(s[i])
            }
            i++
        }
        return sb.toString()
    }

    private fun resolveTheme(themeMode: Int, isSystemNight: Boolean): String = when (themeMode) {
        1 -> "light"
        2 -> "dark"
        else -> if (isSystemNight) "dark" else "light"
    }

    private fun computeGuestGeometry(
        settings: DisplaySettings,
        surfaceW: Int,
        surfaceH: Int,
        densityDpi: Int
    ): Triple<Int, Int, Int> {
        val baseW = surfaceW.coerceIn(640, 3840)
        val baseH = surfaceH.coerceIn(400, 2160)
        var targetW: Int
        var targetH: Int
        if (settings.renderResScale == 0) {
            targetW = settings.customWidth
            targetH = settings.customHeight
        } else {
            val scale = settings.renderResScale.coerceIn(25, 100) / 100f
            targetW = (baseW * scale).roundToInt()
            targetH = (baseH * scale).roundToInt()
            val aspect = DisplaySettings.SHAPES.getOrElse(settings.shapeIndex) { 0 to 0 }
            if (aspect.first > 0 && aspect.second > 0) {
                val wantRatio = aspect.first.toFloat() / aspect.second.toFloat()
                if (targetW.toFloat() / targetH > wantRatio) {
                    targetW = (targetH * wantRatio).roundToInt()
                } else {
                    targetH = (targetW / wantRatio).roundToInt()
                }
            }
        }
        targetW = (targetW.coerceIn(640, 3840) and -2)
        targetH = (targetH.coerceIn(400, 2160) and -2)

        val dpi = if (settings.scalePercent == 0) {
            val autoDpi = (densityDpi * (targetW.toFloat() / baseW) * 0.5f).roundToInt()
            autoDpi.coerceIn(96, 480)
        } else {
            (96 * settings.scalePercent / 100).coerceIn(96, 480)
        }
        return Triple(targetW, targetH, dpi)
    }

    companion object {
        private val sSeq = AtomicInteger(0)
    }
}
