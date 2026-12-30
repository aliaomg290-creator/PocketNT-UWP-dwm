package com.example.pocketnt.runtime

import android.view.Surface

object NativeBridge {
    @Volatile
    var isLoaded: Boolean = false
        private set

    init {
        isLoaded = try {
            System.loadLibrary("pntjni")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    @JvmStatic
    external fun nativeSpawnProcess(
        exePath: String,
        args: Array<String>,
        env: Array<String>,
        stdinFd: Int
    ): IntArray?

    @JvmStatic
    external fun nativeKillProcess(pid: Int, sig: Int): Int

    @JvmStatic
    external fun nativeWaitProcess(pid: Int, noHang: Boolean): Int

    @JvmStatic
    external fun nativeConnectAbstractSocket(name: String): Int

    @JvmStatic
    external fun nativeWriteSocket(fd: Int, data: ByteArray): Boolean

    @JvmStatic
    external fun nativeReadSocketChunk(fd: Int, outFd: IntArray): ByteArray?

    @JvmStatic
    external fun nativeCloseFd(fd: Int)

    @JvmStatic
    external fun nativeMapFrameBuffer(fd: Int, totalBytes: Long): Long

    @JvmStatic
    external fun nativeUnmapFrameBuffer(ptr: Long, totalBytes: Long)

    @JvmStatic
    external fun nativeBlitToSurface(
        ptr: Long,
        offsetBytes: Int,
        srcW: Int,
        srcH: Int,
        srcStride: Int,
        surface: Surface
    ): Boolean
}
